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
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/**
 * Official DhanHQ API V2 Live Market Feed Manager (`wss://api-feed.dhan.co`).
 *
 * Implements:
 * - Official DhanHQ V2 WebSocket URL & authentication (`?version=2&token=...&clientId=...&authType=2`)
 *   OR Owner's secure server-side WSS backend relay (keeping Dhan credentials on the server).
 * - Official DhanHQ V2 subscribe (`RequestCode: 21` Full / `17` Quote, chunked up to 100 instruments)
 *   and unsubscribe (`RequestCode: 22`).
 * - Official DhanHQ V2 little-endian binary response packet parser:
 *   - Code 2: Ticker Packet (LTP + LTT)
 *   - Code 4: Quote Packet (LTP, LTQ, LTT, ATP, Volume, Buy/Sell Qty, OHLC)
 *   - Code 5: OI Data Packet
 *   - Code 6: Previous Close Packet
 *   - Code 8: Full Packet (Quote + OI + 5-level Market Depth Bid/Ask prices & quantities)
 *   - Code 50: Feed Disconnect Packet
 * - Normalized JSON message support for Owner's secure WSS backend.
 * - Automatic exponential backoff reconnection (1s -> 2s -> 4s -> 8s -> 16s -> 30s) with reconnection history.
 * - Heartbeat (`pingInterval = 20s`) & silence/stale watchdog.
 *
 * IMPORTANT: DhanHQ's WebSocket feed is event-based and delivers updates approximately second by second.
 * Never claims tick-by-tick delivery and never fabricates live prices.
 */
class DhanWebSocketManager(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build(),
    private val instrumentMasterRepository: InstrumentMasterRepository = InstrumentMasterRepository(),
    private val staleThresholdSec: Long = 180L,
    private val silenceWatchdogMs: Long = 25_000L
) {
    companion object {
        const val OFFICIAL_DHAN_WSS_URL = "wss://api-feed.dhan.co"
        const val DHAN_REQUEST_SUBSCRIBE_TICKER = 15
        const val DHAN_REQUEST_SUBSCRIBE_QUOTE = 17
        const val DHAN_REQUEST_SUBSCRIBE_FULL = 21
        const val DHAN_REQUEST_UNSUBSCRIBE_FULL = 22
        const val DHAN_RESPONSE_TICKER = 2
        const val DHAN_RESPONSE_QUOTE = 4
        const val DHAN_RESPONSE_OI = 5
        const val DHAN_RESPONSE_PREV_CLOSE = 6
        const val DHAN_RESPONSE_FULL = 8
        const val DHAN_RESPONSE_DISCONNECT = 50
        const val MAX_INSTRUMENTS_PER_FRAME = 100
        const val DELIVERY_CADENCE_NOTE = "Event-based (~1s updates, not tick-by-tick)"

        fun isOfficialDhanWsHost(url: String): Boolean =
            url.lowercase(Locale.US).contains("api-feed.dhan.co")

        /**
         * Builds official DhanHQ API V2 subscribe JSON frame(s), batched at max 100 instruments per message.
         */
        fun buildSubscribeFrames(
            symbols: Collection<String>,
            instrumentMasterRepository: InstrumentMasterRepository,
            requestCode: Int = DHAN_REQUEST_SUBSCRIBE_FULL
        ): List<String> {
            val mapped = symbols.mapNotNull { sym -> instrumentMasterRepository.resolveBySymbol(sym) }
                .distinctBy { "${it.exchangeSegment}:${it.securityId}" }
            if (mapped.isEmpty()) return emptyList()
            return mapped.chunked(MAX_INSTRUMENTS_PER_FRAME).map { chunk ->
                val arr = JSONArray()
                chunk.forEach { ref ->
                    arr.put(
                        JSONObject()
                            .put("ExchangeSegment", ref.exchangeSegment)
                            .put("SecurityId", ref.securityId.toString())
                    )
                }
                JSONObject()
                    .put("RequestCode", requestCode)
                    .put("InstrumentCount", arr.length())
                    .put("InstrumentList", arr)
                    .toString()
            }
        }

        /**
         * Computes deterministic exponential backoff in seconds: 1s, 2s, 4s, 8s, 16s, capped at 30s.
         */
        fun computeBackoffSeconds(attemptNumber: Int): Long {
            val safeAttempt = attemptNumber.coerceAtLeast(1)
            return min(30L, 1L shl min(safeAttempt - 1, 5))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _connectionState = MutableStateFlow(WebSocketFeedState.OFFLINE)
    val connectionState: StateFlow<WebSocketFeedState> = _connectionState.asStateFlow()

    private val _metrics = MutableStateFlow(WebSocketFeedMetrics())
    val metrics: StateFlow<WebSocketFeedMetrics> = _metrics.asStateFlow()

    private val _tickFlow = MutableSharedFlow<LiveMarketTick>(extraBufferCapacity = 256)
    val tickFlow: SharedFlow<LiveMarketTick> = _tickFlow.asSharedFlow()

    private val reconnectionHistoryList = CopyOnWriteArrayList<String>()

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

    fun getReconnectionHistory(): List<String> = reconnectionHistoryList.toList()

    fun connect(config: WebSocketFeedConfig, symbols: Collection<String>) {
        val url = config.webSocketUrl.trim()
        if (!url.startsWith("wss://", ignoreCase = true)) {
            updateState(
                state = WebSocketFeedState.OFFLINE,
                error = "CONNECTION NOT CONFIGURED: DhanHQ WebSocket requires a TLS wss:// endpoint."
            )
            return
        }
        OrderExecutionGuard.assertReadOnlyMarketDataPath(url)

        val isOfficial = isOfficialDhanWsHost(url)
        if (isOfficial && (config.accessToken.isBlank() || config.clientId.isBlank())) {
            updateState(
                state = WebSocketFeedState.OFFLINE,
                error = "CONNECTION NOT CONFIGURED: Configure Dhan Client ID & Access Token (or secure WSS backend)."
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
        sendSubscribeFrames(activeWebSocket, normalized)
        publishMetrics()
    }

    fun unsubscribe(symbols: Collection<String>) {
        val normalized = symbols.map { it.trim().uppercase(Locale.US) }.filter { it.isNotBlank() }.toSet()
        if (normalized.isEmpty()) return
        desiredSymbols = desiredSymbols - normalized
        val ws = activeWebSocket ?: return
        val cfg = activeConfig
        if (cfg != null && isOfficialDhanWsHost(cfg.webSocketUrl)) {
            buildSubscribeFrames(normalized, instrumentMasterRepository, DHAN_REQUEST_UNSUBSCRIBE_FULL).forEach { frame ->
                ws.send(frame)
            }
        } else {
            val payload = JSONObject()
                .put("action", "unsubscribe")
                .put("instruments", JSONArray(normalized.toList()))
                .toString()
            ws.send(payload)
        }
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
        recordReconnectEvent("Manual/Watchdog reconnect initiated")
        openSocket(cfg, isReconnect = true)
    }

    internal fun buildAuthenticatedWebSocketUrl(config: WebSocketFeedConfig): String {
        val baseWsUrl = config.webSocketUrl.trim()
        val token = config.accessToken.trim()
        val clientId = config.clientId.trim()
        return if (isOfficialDhanWsHost(baseWsUrl) && !baseWsUrl.contains("?") && token.isNotEmpty() && clientId.isNotEmpty()) {
            val encToken = URLEncoder.encode(token, "UTF-8")
            val encClient = URLEncoder.encode(clientId, "UTF-8")
            "$baseWsUrl?version=2&token=$encToken&clientId=$encClient&authType=2"
        } else {
            baseWsUrl
        }
    }

    private fun openSocket(config: WebSocketFeedConfig, isReconnect: Boolean) {
        updateState(
            state = if (isReconnect) WebSocketFeedState.RECONNECTING else WebSocketFeedState.CONNECTING,
            error = null
        )

        val effectiveWsUrl = buildAuthenticatedWebSocketUrl(config)
        val requestBuilder = Request.Builder().url(effectiveWsUrl)
        val token = config.accessToken.trim()
        val clientId = config.clientId.trim()

        if (!isOfficialDhanWsHost(config.webSocketUrl)) {
            if (token.isNotEmpty()) requestBuilder.header("Authorization", "Bearer $token")
            if (clientId.isNotEmpty()) requestBuilder.header("X-Client-Id", clientId)
        } else {
            if (token.isNotEmpty()) requestBuilder.header("access-token", token)
            if (clientId.isNotEmpty()) requestBuilder.header("client-id", clientId)
        }
        requestBuilder.header("X-Market-Provider", "DHAN")

        runCatching { activeWebSocket?.cancel() }
        activeWebSocket = httpClient.newWebSocket(requestBuilder.build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (isReconnect) {
                    recordReconnectEvent("Reconnected to DhanHQ feed")
                }
                reconnectAttempts.set(0)
                updateState(WebSocketFeedState.LIVE_CONNECTED, error = null)
                if (desiredSymbols.isNotEmpty()) {
                    sendSubscribeFrames(webSocket, desiredSymbols)
                }
                startSilenceWatchdog()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                ingestRawJsonMessage(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                ingestDhanBinaryPacket(bytes.toByteArray())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                watchdogJob?.cancel()
                if (!manuallyStopped) {
                    scheduleExponentialReconnect("DhanHQ WebSocket closed ($code: $reason)")
                } else {
                    updateState(WebSocketFeedState.OFFLINE, error = null)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                watchdogJob?.cancel()
                val httpCode = response?.code
                if (httpCode == 401 || httpCode == 403) {
                    val isExpired = httpCode == 401
                    updateState(
                        state = WebSocketFeedState.AUTH_FAILED,
                        error = if (isExpired) {
                            "TOKEN_EXPIRED (HTTP 401): DhanHQ WebSocket rejected token. Refresh token in Owner Control Centre."
                        } else {
                            "DATA_API_SUBSCRIPTION_REQUIRED (HTTP 403): Verify active Dhan Data API subscription."
                        }
                    )
                    return
                }
                if (!manuallyStopped) {
                    scheduleExponentialReconnect(t.localizedMessage ?: "DhanHQ WebSocket connection failed")
                } else {
                    updateState(WebSocketFeedState.OFFLINE, error = t.localizedMessage)
                }
            }
        })
    }

    private fun sendSubscribeFrames(webSocket: WebSocket?, symbols: Set<String>) {
        if (webSocket == null || symbols.isEmpty()) return
        val cfg = activeConfig
        if (cfg != null && isOfficialDhanWsHost(cfg.webSocketUrl)) {
            buildSubscribeFrames(symbols, instrumentMasterRepository, DHAN_REQUEST_SUBSCRIBE_FULL).forEach { frame ->
                webSocket.send(frame)
            }
            return
        }
        val frame = JSONObject()
            .put("action", "subscribe")
            .put("provider", "DHAN")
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
                    publishMetrics(error = "DhanHQ feed silence detected (${(now - lastMs) / 1000}s). Reconnecting stream...")
                    triggerReconnect()
                    break
                }
            }
        }
    }

    internal fun scheduleExponentialReconnect(reason: String) {
        if (manuallyStopped) return
        val cfg = activeConfig ?: return
        val attempt = reconnectAttempts.incrementAndGet()
        val backoffSec = computeBackoffSeconds(attempt)
        recordReconnectEvent("Attempt #$attempt in ${backoffSec}s ($reason)")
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

    private fun recordReconnectEvent(event: String) {
        val ts = IndianMarketClock.formatIstShort(System.currentTimeMillis())
        reconnectionHistoryList.add(0, "[$ts] $event")
        while (reconnectionHistoryList.size > 25) {
            reconnectionHistoryList.removeAt(reconnectionHistoryList.lastIndex)
        }
    }

    /**
     * Parses official DhanHQ API V2 binary WebSocket packets (Little-Endian).
     * Header (8 bytes):
     * - byte 0: feedResponseCode (2=Ticker, 4=Quote, 5=OI, 6=PrevClose, 8=Full, 50=Disconnect)
     * - bytes 1..2: messageLength (int16)
     * - byte 3: exchangeSegmentCode
     * - bytes 4..7: securityId (int32)
     */
    fun ingestDhanBinaryPacket(
        bytes: ByteArray,
        nowEpochMs: Long = System.currentTimeMillis()
    ): LiveMarketTick? {
        if (bytes.size < 8) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val responseCode = buf.get().toInt() and 0xFF
        buf.short // message length
        buf.get() // exchange segment byte
        val securityId = buf.int

        if (responseCode == DHAN_RESPONSE_DISCONNECT) {
            val disconnectCode = if (buf.remaining() >= 2) buf.short.toInt() else 0
            val errMsg = when (disconnectCode) {
                805 -> "DhanHQ disconnect (805): Max WebSocket connections reached."
                806 -> "DATA_API_SUBSCRIPTION_REQUIRED (806): Subscribe to Dhan Data APIs."
                807, 808, 809 -> "TOKEN_EXPIRED ($disconnectCode): DhanHQ access token invalid or expired."
                else -> "DhanHQ feed disconnect code $disconnectCode."
            }
            if (disconnectCode in setOf(806, 807, 808, 809)) {
                updateState(WebSocketFeedState.AUTH_FAILED, error = errMsg)
            } else if (!manuallyStopped) {
                scheduleExponentialReconnect(errMsg)
            }
            return null
        }

        val mapping = instrumentMasterRepository.resolveBySecurityId(securityId) ?: return null
        val symbol = mapping.appSymbol

        return when (responseCode) {
            DHAN_RESPONSE_TICKER -> {
                if (buf.remaining() < 8) return null
                val ltp = buf.float.toDouble()
                val lttSec = buf.int.toLong()
                emitValidatedTick(
                    symbol = symbol,
                    mapping = mapping,
                    ltp = ltp,
                    tsSec = lttSec,
                    nowEpochMs = nowEpochMs
                )
            }
            DHAN_RESPONSE_QUOTE -> {
                if (buf.remaining() < 42) return null
                val ltp = buf.float.toDouble()
                buf.short // last traded qty
                val lttSec = buf.int.toLong()
                val atp = buf.float.toDouble().takeIf { it > 0.0 }
                val volume = buf.int.toLong().takeIf { it >= 0L }
                val sellQty = buf.int.toLong().takeIf { it >= 0L }
                val buyQty = buf.int.toLong().takeIf { it >= 0L }
                val open = buf.float.toDouble().takeIf { it > 0.0 }
                val close = buf.float.toDouble().takeIf { it > 0.0 }
                val high = buf.float.toDouble().takeIf { it > 0.0 }
                val low = buf.float.toDouble().takeIf { it > 0.0 }
                emitValidatedTick(
                    symbol = symbol,
                    mapping = mapping,
                    ltp = ltp,
                    tsSec = lttSec,
                    nowEpochMs = nowEpochMs,
                    open = open,
                    high = high,
                    low = low,
                    previousClose = close,
                    volume = volume,
                    averageTradedPrice = atp,
                    buyQty = buyQty,
                    sellQty = sellQty
                )
            }
            DHAN_RESPONSE_FULL -> {
                if (buf.remaining() < 54) return null
                val ltp = buf.float.toDouble()
                buf.short // ltq
                val lttSec = buf.int.toLong()
                val atp = buf.float.toDouble().takeIf { it > 0.0 }
                val volume = buf.int.toLong().takeIf { it >= 0L }
                val sellQty = buf.int.toLong().takeIf { it >= 0L }
                val buyQty = buf.int.toLong().takeIf { it >= 0L }
                val oi = buf.int.toLong().takeIf { it >= 0L }
                buf.int // highest OI
                buf.int // lowest OI
                val open = buf.float.toDouble().takeIf { it > 0.0 }
                val close = buf.float.toDouble().takeIf { it > 0.0 }
                val high = buf.float.toDouble().takeIf { it > 0.0 }
                val low = buf.float.toDouble().takeIf { it > 0.0 }
                // Top-of-book depth (20 bytes per level: bidQty(4), askQty(4), bidOrders(2), askOrders(2), bidPrice(4), askPrice(4))
                var bidQty: Long? = null
                var askQty: Long? = null
                var bidPrice: Double? = null
                var askPrice: Double? = null
                if (buf.remaining() >= 20) {
                    bidQty = buf.int.toLong().takeIf { it >= 0L }
                    askQty = buf.int.toLong().takeIf { it >= 0L }
                    buf.short // bid orders
                    buf.short // ask orders
                    bidPrice = buf.float.toDouble().takeIf { it > 0.0 }
                    askPrice = buf.float.toDouble().takeIf { it > 0.0 }
                }
                emitValidatedTick(
                    symbol = symbol,
                    mapping = mapping,
                    ltp = ltp,
                    tsSec = lttSec,
                    nowEpochMs = nowEpochMs,
                    open = open,
                    high = high,
                    low = low,
                    previousClose = close,
                    volume = volume,
                    oi = oi,
                    bid = bidPrice,
                    ask = askPrice,
                    bidQty = bidQty,
                    askQty = askQty,
                    averageTradedPrice = atp,
                    buyQty = buyQty,
                    sellQty = sellQty
                )
            }
            else -> null
        }
    }

    /**
     * Parses normalized JSON tick frames (from Owner's secure Dhan WSS backend relay).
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
                processJsonTickObject(item, nowEpochMs)?.let { accepted.add(it) }
            }
        } else {
            processJsonTickObject(root, nowEpochMs)?.let { accepted.add(it) }
        }
        return accepted
    }

    private fun processJsonTickObject(obj: JSONObject, nowEpochMs: Long): LiveMarketTick? {
        val symbol = obj.optString("symbol", obj.optString("tradingSymbol", "")).trim().uppercase(Locale.US)
        if (symbol.isBlank()) return null

        val ltp = obj.optDouble("ltp", obj.optDouble("lastPrice", Double.NaN))
        if (ltp.isNaN() || ltp <= 0.0) return null

        val rawTsAny = obj.opt("timestampEpochSec")
            ?: obj.opt("exchangeTimestamp")
            ?: obj.opt("ltt")
            ?: obj.opt("last_trade_time")
        val tsSec = DhanMarketDataService.parseEpochSeconds(rawTsAny)
        if (tsSec == null || tsSec <= 0L) {
            staleTicksBlocked.incrementAndGet()
            publishMetrics(error = "Blocked update for $symbol: missing verified exchange timestamp.")
            return null
        }

        val strike = obj.optDouble("strikePrice", obj.optDouble("strike", Double.NaN)).takeIf { !it.isNaN() && it > 0.0 }
        val optStr = obj.optString("optionType", "").trim().uppercase(Locale.US)
        val optionType = when (optStr) {
            "CE", "CALL" -> OptionContractType.CE
            "PE", "PUT" -> OptionContractType.PE
            else -> OptionContractType.NONE
        }
        val mapping = instrumentMasterRepository.resolveBySymbol(symbol)

        return emitValidatedTick(
            symbol = symbol,
            mapping = mapping,
            ltp = ltp,
            tsSec = tsSec,
            nowEpochMs = nowEpochMs,
            underlyingOverride = obj.optString("underlying", obj.optString("underlyingSymbol", "")).trim().uppercase(Locale.US).ifBlank { null },
            strikeOverride = strike,
            optionTypeOverride = optionType,
            expiryOverride = obj.optString("expiry", obj.optString("expiryDate", "")).trim().ifBlank { null },
            open = obj.optDouble("open", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            high = obj.optDouble("high", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            low = obj.optDouble("low", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
            previousClose = obj.optDouble("previousClose", obj.optDouble("prevClose", Double.NaN)).takeIf { !it.isNaN() && it > 0.0 },
            volume = obj.optLong("volume", -1L).takeIf { it >= 0L },
            oi = obj.optLong("oi", obj.optLong("openInterest", -1L)).takeIf { it >= 0L },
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
            averageTradedPrice = obj.optDouble("averagePrice", obj.optDouble("atp", Double.NaN)).takeIf { !it.isNaN() && it > 0.0 },
            buyQty = obj.optLong("buyQty", obj.optLong("buy_quantity", -1L)).takeIf { it >= 0L },
            sellQty = obj.optLong("sellQty", obj.optLong("sell_quantity", -1L)).takeIf { it >= 0L }
        )
    }

    private fun emitValidatedTick(
        symbol: String,
        mapping: DhanSecurityMapping?,
        ltp: Double,
        tsSec: Long,
        nowEpochMs: Long,
        underlyingOverride: String? = null,
        strikeOverride: Double? = null,
        optionTypeOverride: OptionContractType? = null,
        expiryOverride: String? = null,
        open: Double? = null,
        high: Double? = null,
        low: Double? = null,
        previousClose: Double? = null,
        volume: Long? = null,
        oi: Long? = null,
        changeOi: Long? = null,
        bid: Double? = null,
        ask: Double? = null,
        bidQty: Long? = null,
        askQty: Long? = null,
        iv: Double? = null,
        delta: Double? = null,
        gamma: Double? = null,
        theta: Double? = null,
        vega: Double? = null,
        averageTradedPrice: Double? = null,
        buyQty: Long? = null,
        sellQty: Long? = null
    ): LiveMarketTick? {
        if (ltp.isNaN() || ltp.isInfinite() || ltp <= 0.0) return null
        if (tsSec <= 0L) {
            staleTicksBlocked.incrementAndGet()
            publishMetrics(error = "Blocked update for $symbol: missing verified exchange timestamp.")
            return null
        }

        val nowSec = nowEpochMs / 1000L
        val ageSec = nowSec - tsSec
        if (ageSec > staleThresholdSec) {
            staleTicksBlocked.incrementAndGet()
            publishMetrics(error = "Blocked stale Dhan update for $symbol (${ageSec}s old > ${staleThresholdSec}s limit)")
            return null
        }
        if (ageSec < -60L) {
            staleTicksBlocked.incrementAndGet()
            publishMetrics(error = "Blocked future exchange timestamp for $symbol (${-ageSec}s ahead)")
            return null
        }

        val effectiveStrike = strikeOverride ?: mapping?.strikePrice
        val effectiveOptType = optionTypeOverride?.takeIf { it != OptionContractType.NONE }
            ?: mapping?.optionType ?: OptionContractType.NONE

        val dedupKey = "${symbol}_${effectiveStrike ?: 0.0}_${effectiveOptType.name}"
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
            underlyingSymbol = underlyingOverride ?: mapping?.underlyingSymbol,
            strikePrice = effectiveStrike,
            optionType = effectiveOptType,
            expiryDateIst = expiryOverride ?: mapping?.expiryDate,
            ltp = ltp,
            open = open,
            high = high,
            low = low,
            previousClose = previousClose,
            volume = volume,
            oi = oi,
            changeOi = changeOi,
            bid = bid,
            ask = ask,
            bidQty = bidQty,
            askQty = askQty,
            iv = iv,
            delta = delta,
            gamma = gamma,
            theta = theta,
            vega = vega,
            exchangeTimestampEpochSec = tsSec,
            receivedAtEpochMs = nowEpochMs,
            averageTradedPrice = averageTradedPrice,
            buyQuantity = buyQty,
            sellQuantity = sellQty
        )

        ticksReceived.incrementAndGet()
        _metrics.value = WebSocketFeedMetrics(
            state = _connectionState.value,
            ticksReceivedCount = ticksReceived.get(),
            duplicateTicksBlockedCount = duplicateTicksBlocked.get(),
            staleTicksBlockedCount = staleTicksBlocked.get(),
            missingTickAlertsCount = missingTickAlerts.get(),
            lastTickEpochMs = nowEpochMs,
            lastExchangeTimestampEpochSec = tsSec,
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
