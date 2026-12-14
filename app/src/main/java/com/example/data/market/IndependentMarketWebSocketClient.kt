package com.example.data.market

import com.example.domain.model.OptionContractType
import com.example.domain.time.IndianMarketClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

enum class WebSocketFeedState(val label: String) {
    OFFLINE("OFFLINE"),
    CONNECTING("CONNECTING"),
    LIVE_CONNECTED("LIVE CONNECTED"),
    RECONNECTING("RECONNECTING"),
    AUTH_FAILED("AUTH FAILED")
}

data class LiveMarketTick(
    val symbol: String,
    val underlyingSymbol: String? = null,
    val strikePrice: Double? = null,
    val optionType: OptionContractType = OptionContractType.NONE,
    val expiryDateIst: String? = null,
    val ltp: Double,
    val open: Double? = null,
    val high: Double? = null,
    val low: Double? = null,
    val previousClose: Double? = null,
    val volume: Long? = null,
    val oi: Long? = null,
    val changeOi: Long? = null,
    val bid: Double? = null,
    val ask: Double? = null,
    val bidQty: Long? = null,
    val askQty: Long? = null,
    val iv: Double? = null,
    val delta: Double? = null,
    val gamma: Double? = null,
    val theta: Double? = null,
    val vega: Double? = null,
    val exchangeTimestampEpochSec: Long,
    val receivedAtEpochMs: Long = System.currentTimeMillis()
)

data class WebSocketFeedMetrics(
    val state: WebSocketFeedState = WebSocketFeedState.OFFLINE,
    val ticksReceivedCount: Long = 0L,
    val duplicateTicksBlockedCount: Long = 0L,
    val staleTicksBlockedCount: Long = 0L,
    val missingTickAlertsCount: Long = 0L,
    val lastTickEpochMs: Long? = null,
    val lastTickIst: String = "No ticks received yet",
    val lastLatencyMs: Long = 0L,
    val reconnectAttemptCount: Int = 0,
    val subscribedSymbolsCount: Int = 0,
    val lastError: String? = null
)

data class WebSocketFeedConfig(
    val providerId: String,
    val webSocketUrl: String,
    val apiKey: String = "",
    val accessToken: String = "",
    val clientId: String = ""
)

/**
 * Independent Real-Time NSE/BSE WebSocket Market Data Client with Automatic Feed Protection:
 * - Real OkHttp WebSocket streaming with provider authentication headers
 * - Duplicate tick suppression (prevents duplicate ticks with identical timestamp/LTP/volume/OI)
 * - Stale tick rejection (blocks stale ticks exceeding freshness threshold during open market)
 * - Missing-tick / silence watchdog
 * - Latency tracking (ms)
 * - Exponential backoff automatic reconnection (1s -> 2s -> 4s -> 8s -> 16s -> 30s)
 *
 * Strictly never invents endpoints, credentials, or simulated ticks.
 */
class IndependentMarketWebSocketClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Required for persistent WebSockets
        .pingInterval(20, TimeUnit.SECONDS)
        .build(),
    private val staleThresholdSec: Long = 180L,
    private val silenceWatchdogMs: Long = 25_000L
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionState = MutableStateFlow(WebSocketFeedState.OFFLINE)
    val connectionState: StateFlow<WebSocketFeedState> = _connectionState.asStateFlow()

    private val _metrics = MutableStateFlow(WebSocketFeedMetrics())
    val metrics: StateFlow<WebSocketFeedMetrics> = _metrics.asStateFlow()

    private val _tickFlow = MutableSharedFlow<LiveMarketTick>(extraBufferCapacity = 256)
    val tickFlow: SharedFlow<LiveMarketTick> = _tickFlow.asSharedFlow()

    @Volatile
    private var activeWebSocket: WebSocket? = null

    @Volatile
    private var activeConfig: WebSocketFeedConfig? = null

    @Volatile
    private var desiredSymbols: Set<String> = emptySet()

    @Volatile
    private var manuallyStopped: Boolean = true

    private var reconnectJob: Job? = null
    private var watchdogJob: Job? = null

    private val ticksReceived = AtomicLong(0L)
    private val duplicateTicksBlocked = AtomicLong(0L)
    private val staleTicksBlocked = AtomicLong(0L)
    private val missingTickAlerts = AtomicLong(0L)
    private val reconnectAttempts = AtomicInteger(0)
    private val lastTickSignatureByKey = ConcurrentHashMap<String, String>()

    fun connect(config: WebSocketFeedConfig, symbols: Collection<String>) {
        val url = config.webSocketUrl.trim()
        if (!url.startsWith("wss://", ignoreCase = true)) {
            updateState(
                state = WebSocketFeedState.OFFLINE,
                error = "WebSocket requires an authorized TLS wss:// endpoint."
            )
            return
        }
        manuallyStopped = false
        activeConfig = config
        desiredSymbols = symbols.map { it.trim().uppercase(Locale.US) }.filter { it.isNotBlank() }.toSet()
        reconnectJob?.cancel()
        openSocket(config, isReconnect = false)
    }

    fun subscribe(symbols: Collection<String>) {
        val normalized = symbols.map { it.trim().uppercase(Locale.US) }.filter { it.isNotBlank() }.toSet()
        if (normalized.isEmpty()) return
        desiredSymbols = desiredSymbols + normalized
        sendSubscribeFrame(activeWebSocket, normalized)
        publishMetrics()
    }

    fun unsubscribe(symbols: Collection<String>) {
        val normalized = symbols.map { it.trim().uppercase(Locale.US) }.filter { it.isNotBlank() }.toSet()
        if (normalized.isEmpty()) return
        desiredSymbols = desiredSymbols - normalized
        val ws = activeWebSocket ?: return
        val payload = JSONObject()
            .put("action", "unsubscribe")
            .put("instruments", JSONArray(normalized.toList()))
            .toString()
        ws.send(payload)
        publishMetrics()
    }

    fun disconnect(reason: String = "Stopped by Owner") {
        manuallyStopped = true
        reconnectJob?.cancel()
        watchdogJob?.cancel()
        runCatching { activeWebSocket?.close(1000, reason) }
        activeWebSocket = null
        updateState(WebSocketFeedState.OFFLINE, error = null)
    }

    fun triggerReconnect() {
        val cfg = activeConfig ?: return
        if (manuallyStopped) return
        reconnectJob?.cancel()
        runCatching { activeWebSocket?.close(1001, "Reconnecting") }
        activeWebSocket = null
        openSocket(cfg, isReconnect = true)
    }

    private fun openSocket(config: WebSocketFeedConfig, isReconnect: Boolean) {
        updateState(
            state = if (isReconnect) WebSocketFeedState.RECONNECTING else WebSocketFeedState.CONNECTING,
            error = null
        )

        val requestBuilder = Request.Builder().url(config.webSocketUrl.trim())
        val apiKey = config.apiKey.trim()
        val token = config.accessToken.trim()
        val clientId = config.clientId.trim()
        when (config.providerId.uppercase(Locale.US)) {
            "UPSTOX_LIVE" -> {
                requestBuilder.header("Api-Version", "2.0")
                if (token.isNotEmpty()) requestBuilder.header("Authorization", "Bearer $token")
                if (apiKey.isNotEmpty()) requestBuilder.header("X-API-Key", apiKey)
            }
            "DHAN_HQ_LIVE" -> {
                if (token.isNotEmpty()) requestBuilder.header("access-token", token)
                if (clientId.isNotEmpty()) requestBuilder.header("client-id", clientId)
                if (apiKey.isNotEmpty()) requestBuilder.header("X-API-Key", apiKey)
            }
            "KITE_CONNECT_LIVE" -> {
                requestBuilder.header("X-Kite-Version", "3")
                if (apiKey.isNotEmpty() && token.isNotEmpty()) {
                    requestBuilder.header("Authorization", "token $apiKey:$token")
                } else if (token.isNotEmpty()) {
                    requestBuilder.header("Authorization", "Bearer $token")
                }
            }
            "TRUEDATA_LIVE" -> {
                if (token.isNotEmpty()) requestBuilder.header("Authorization", "Bearer $token")
                if (apiKey.isNotEmpty()) requestBuilder.header("X-API-Key", apiKey)
            }
            else -> {
                if (token.isNotEmpty()) requestBuilder.header("Authorization", "Bearer $token")
                if (apiKey.isNotEmpty()) requestBuilder.header("X-API-Key", apiKey)
                if (clientId.isNotEmpty()) requestBuilder.header("X-Client-Id", clientId)
            }
        }
        requestBuilder.header("X-Market-Provider", config.providerId)

        runCatching { activeWebSocket?.cancel() }
        activeWebSocket = httpClient.newWebSocket(requestBuilder.build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                reconnectAttempts.set(0)
                updateState(WebSocketFeedState.LIVE_CONNECTED, error = null)
                if (desiredSymbols.isNotEmpty()) {
                    sendSubscribeFrame(webSocket, desiredSymbols)
                }
                startSilenceWatchdog()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                ingestRawJsonMessage(text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                watchdogJob?.cancel()
                if (!manuallyStopped) {
                    scheduleExponentialReconnect("WebSocket closed ($code: $reason)")
                } else {
                    updateState(WebSocketFeedState.OFFLINE, error = null)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                watchdogJob?.cancel()
                val httpCode = response?.code
                if (httpCode == 401 || httpCode == 403) {
                    updateState(
                        state = WebSocketFeedState.AUTH_FAILED,
                        error = "Provider authentication failed (HTTP $httpCode). Verify API key and access token."
                    )
                    return
                }
                if (!manuallyStopped) {
                    scheduleExponentialReconnect(t.localizedMessage ?: "WebSocket connection failed")
                } else {
                    updateState(WebSocketFeedState.OFFLINE, error = t.localizedMessage)
                }
            }
        })
    }

    private fun sendSubscribeFrame(webSocket: WebSocket?, symbols: Set<String>) {
        if (webSocket == null || symbols.isEmpty()) return
        val frame = JSONObject()
            .put("action", "subscribe")
            .put("mode", "full")
            .put("instruments", JSONArray(symbols.toList()))
            .toString()
        webSocket.send(frame)
    }

    private fun startSilenceWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive && !manuallyStopped && _connectionState.value == WebSocketFeedState.LIVE_CONNECTED) {
                delay(silenceWatchdogMs)
                val lastMs = _metrics.value.lastTickEpochMs
                val now = System.currentTimeMillis()
                if (lastMs != null && (now - lastMs) > silenceWatchdogMs) {
                    missingTickAlerts.incrementAndGet()
                    publishMetrics(error = "Missing ticks detected (${(now - lastMs) / 1000}s silence). Reconnecting stream...")
                    triggerReconnect()
                    break
                }
            }
        }
    }

    private fun scheduleExponentialReconnect(reason: String) {
        if (manuallyStopped) return
        val cfg = activeConfig ?: return
        val attempt = reconnectAttempts.incrementAndGet()
        val backoffSec = min(30L, 1L shl min(attempt - 1, 5))
        updateState(
            state = WebSocketFeedState.RECONNECTING,
            error = "$reason — Reconnect #$attempt in ${backoffSec}s"
        )
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(backoffSec * 1000L)
            if (!manuallyStopped) {
                openSocket(cfg, isReconnect = true)
            }
        }
    }

    /**
     * Parses incoming WebSocket JSON tick messages (single object or batch `ticks` array)
     * and applies Automatic Feed Protection:
     * 1. Rejects invalid/zero LTP
     * 2. Rejects stale timestamps exceeding [staleThresholdSec]
     * 3. Suppresses duplicate ticks with identical `(symbol, strike, optionType, ts, ltp, volume, oi)`
     * 4. Records genuine tick latency and emits validated [LiveMarketTick]
     */
    fun ingestRawJsonMessage(
        rawJson: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): List<LiveMarketTick> {
        val accepted = mutableListOf<LiveMarketTick>()
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val batch = root.optJSONArray("ticks") ?: root.optJSONArray("data")
        if (batch != null) {
            for (i in 0 until batch.length()) {
                val item = batch.optJSONObject(i) ?: continue
                processSingleTickObject(item, nowEpochMs)?.let { accepted.add(it) }
            }
        } else {
            processSingleTickObject(root, nowEpochMs)?.let { accepted.add(it) }
        }
        return accepted
    }

    private fun processSingleTickObject(obj: JSONObject, nowEpochMs: Long): LiveMarketTick? {
        val symbol = obj.optString("symbol", obj.optString("tradingSymbol", "")).trim().uppercase(Locale.US)
        if (symbol.isBlank()) return null

        val ltp = obj.optDouble("ltp", obj.optDouble("lastPrice", Double.NaN))
        if (ltp.isNaN() || ltp <= 0.0) return null

        val rawTs = obj.optLong("timestampEpochSec", obj.optLong("exchangeTimestamp", 0L))
        val tsSec = when {
            rawTs > 10_000_000_000L -> rawTs / 1000L // milliseconds supplied -> normalize to seconds
            rawTs > 0L -> rawTs
            else -> nowEpochMs / 1000L
        }

        // Automatic Feed Protection: Stale tick rejection
        val ageSec = (nowEpochMs / 1000L) - tsSec
        if (ageSec > staleThresholdSec) {
            staleTicksBlocked.incrementAndGet()
            publishMetrics(error = "Blocked stale tick for $symbol (${ageSec}s old > ${staleThresholdSec}s limit)")
            return null
        }

        val strike = obj.optDouble("strikePrice", obj.optDouble("strike", Double.NaN)).takeIf { !it.isNaN() && it > 0.0 }
        val optStr = obj.optString("optionType", "").trim().uppercase(Locale.US)
        val optionType = when (optStr) {
            "CE", "CALL" -> OptionContractType.CE
            "PE", "PUT" -> OptionContractType.PE
            else -> OptionContractType.NONE
        }
        val volume = obj.optLong("volume", -1L).takeIf { it >= 0L }
        val oi = obj.optLong("oi", obj.optLong("openInterest", -1L)).takeIf { it >= 0L }

        // Automatic Feed Protection: Duplicate tick suppression
        val dedupKey = "${symbol}_${strike ?: 0.0}_${optionType.name}"
        val signature = "$tsSec|$ltp|${volume ?: -1L}|${oi ?: -1L}"
        val prevSig = lastTickSignatureByKey.put(dedupKey, signature)
        if (prevSig == signature) {
            duplicateTicksBlocked.incrementAndGet()
            publishMetrics()
            return null
        }

        val latencyMs = (nowEpochMs - (tsSec * 1000L)).coerceIn(0L, 60_000L)
        val tick = LiveMarketTick(
            symbol = symbol,
            underlyingSymbol = obj.optString("underlying", obj.optString("underlyingSymbol", "")).trim().uppercase(Locale.US).ifBlank { null },
            strikePrice = strike,
            optionType = optionType,
            expiryDateIst = obj.optString("expiry", obj.optString("expiryDate", "")).trim().ifBlank { null },
            ltp = ltp,
            open = obj.optDouble("open", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            high = obj.optDouble("high", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            low = obj.optDouble("low", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            previousClose = obj.optDouble("previousClose", obj.optDouble("prevClose", Double.NaN)).takeIf { !it.isNaN() && it > 0.0 },
            volume = volume,
            oi = oi,
            changeOi = obj.optLong("changeOi", obj.optLong("changeInOi", Long.MIN_VALUE)).takeIf { it != Long.MIN_VALUE },
            bid = obj.optDouble("bid", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            ask = obj.optDouble("ask", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            bidQty = obj.optLong("bidQty", -1L).takeIf { it >= 0L },
            askQty = obj.optLong("askQty", -1L).takeIf { it >= 0L },
            iv = obj.optDouble("iv", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            delta = obj.optDouble("delta", Double.NaN).takeIf { !it.isNaN() },
            gamma = obj.optDouble("gamma", Double.NaN).takeIf { !it.isNaN() },
            theta = obj.optDouble("theta", Double.NaN).takeIf { !it.isNaN() },
            vega = obj.optDouble("vega", Double.NaN).takeIf { !it.isNaN() },
            exchangeTimestampEpochSec = tsSec,
            receivedAtEpochMs = nowEpochMs
        )

        ticksReceived.incrementAndGet()
        _metrics.value = WebSocketFeedMetrics(
            state = _connectionState.value,
            ticksReceivedCount = ticksReceived.get(),
            duplicateTicksBlockedCount = duplicateTicksBlocked.get(),
            staleTicksBlockedCount = staleTicksBlocked.get(),
            missingTickAlertsCount = missingTickAlerts.get(),
            lastTickEpochMs = nowEpochMs,
            lastTickIst = IndianMarketClock.formatIstShort(nowEpochMs),
            lastLatencyMs = latencyMs,
            reconnectAttemptCount = reconnectAttempts.get(),
            subscribedSymbolsCount = desiredSymbols.size,
            lastError = null
        )
        _tickFlow.tryEmit(tick)
        return tick
    }

    private fun updateState(state: WebSocketFeedState, error: String?) {
        _connectionState.value = state
        publishMetrics(error = error)
    }

    private fun publishMetrics(error: String? = _metrics.value.lastError) {
        _metrics.value = _metrics.value.copy(
            state = _connectionState.value,
            ticksReceivedCount = ticksReceived.get(),
            duplicateTicksBlockedCount = duplicateTicksBlocked.get(),
            staleTicksBlockedCount = staleTicksBlocked.get(),
            missingTickAlertsCount = missingTickAlerts.get(),
            reconnectAttemptCount = reconnectAttempts.get(),
            subscribedSymbolsCount = desiredSymbols.size,
            lastError = error
        )
    }
}
