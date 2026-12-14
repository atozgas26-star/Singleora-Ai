package com.example.data.market

import com.example.BuildConfig
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.Exchange
import com.example.domain.model.FuturesContract
import com.example.domain.model.GreeksSource
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.Instrument
import com.example.domain.model.MarketQuote
import com.example.domain.model.NewsEventItem
import com.example.domain.model.NewsEventRiskLevel
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class IndependentProviderConfig(
    val providerId: String = IndependentMarketProvider.PUBLIC_DELAYED_FEED.id,
    val restBaseUrl: String = "",
    val webSocketUrl: String = "",
    val apiKey: String = "",
    val accessToken: String = "",
    val clientId: String = ""
) {
    val provider: IndependentMarketProvider
        get() = IndependentMarketProvider.fromId(providerId)

    val hasValidRestEndpoint: Boolean
        get() = restBaseUrl.trim().startsWith("https://")

    val hasValidWebSocketEndpoint: Boolean
        get() = webSocketUrl.trim().startsWith("wss://")

    val hasCredentials: Boolean
        get() = accessToken.trim().isNotEmpty() || apiKey.trim().isNotEmpty()

    val isReadyForLiveStreaming: Boolean
        get() = provider.supportsLiveWebSocket && (hasValidRestEndpoint || hasValidWebSocketEndpoint) && hasCredentials
}

data class ProviderConnectionTestResult(
    val ok: Boolean,
    val code: String,
    val message: String,
    val latencyMs: Long = 0L,
    val authenticated: Boolean = false,
    val webSocketConfigured: Boolean = false,
    val instrumentCount: Int = 0
)

interface MarketDataProvider {
    val liveTickFlow: SharedFlow<LiveMarketTick>
    val webSocketMetrics: StateFlow<WebSocketFeedMetrics>

    suspend fun fetchQuote(instrument: Instrument, timeframe: Timeframe = Timeframe.M15): MarketQuote
    suspend fun fetchBatchQuotes(instruments: List<Instrument>, timeframe: Timeframe = Timeframe.M15): List<MarketQuote>
    suspend fun fetchOptionChain(symbol: String): OptionChainSnapshot
    suspend fun fetchOptionChain(symbol: String, expiryDate: String?): OptionChainSnapshot = fetchOptionChain(symbol)
    suspend fun fetchFuturesContract(symbol: String): FuturesContract
    suspend fun fetchMarketEvents(): List<NewsEventItem>
    fun getTelemetry(): ProviderTelemetry
    fun updateProviderConfig(config: IndependentProviderConfig)
    fun updateProviderConfig(mode: String, baseUrl: String) {
        updateProviderConfig(
            IndependentProviderConfig(
                providerId = IndependentMarketProvider.fromId(mode).id,
                restBaseUrl = baseUrl
            )
        )
    }
    fun startLiveStream(symbols: Set<String>) {}
    fun stopLiveStream() {}
    suspend fun reconnectFeed() {}
    suspend fun testProviderConnection(isNetworkOnline: Boolean = true): ProviderConnectionTestResult =
        ProviderConnectionTestResult(ok = false, code = "UNSUPPORTED", message = "Connection test unsupported")
    suspend fun syncExchangeInstrumentMaster(): Result<List<ExchangeInstrumentRecord>> = Result.success(emptyList())
    fun getCachedInstrumentMaster(): List<ExchangeInstrumentRecord> = emptyList()
    fun getInstrumentMasterBreakdown(): InstrumentMasterBreakdown = ExchangeInstrumentMaster.summarize(getCachedInstrumentMaster())
    fun getReconnectAttemptCount(): Int = 0
}

/**
 * Independent, Provider-Agnostic Indian Market Data Engine.
 * - Connects to Owner-configured authorized NSE/BSE REST + WebSocket market-data providers.
 * - Supports automatic authentication headers, WebSocket tick streaming, automatic reconnect,
 *   duplicate/stale tick protection, latency measurement, and initial REST snapshots.
 * - Falls back to public delayed NSE/BSE spot quotes when Public Delayed Spot Feed is selected.
 * - Strictly never invents endpoints, credentials, live prices, Greeks, or synthetic option chains.
 */
class HybridIndianMarketDataProvider(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build(),
    internal val webSocketClient: IndependentMarketWebSocketClient = IndependentMarketWebSocketClient()
) : MarketDataProvider {

    override val liveTickFlow: SharedFlow<LiveMarketTick> = webSocketClient.tickFlow
    override val webSocketMetrics: StateFlow<WebSocketFeedMetrics> = webSocketClient.metrics

    private val configRef = AtomicReference(IndependentProviderConfig())
    private val totalRequests = AtomicInteger(0)
    private val failedRequests = AtomicInteger(0)
    private val reconnectAttempts = AtomicInteger(0)
    private val lastLatencyMs = AtomicLong(0L)
    private val rateLimitCooldownUntilMs = AtomicLong(0L)
    private val rateLimitRemainingRef = AtomicReference<String?>(null)
    private val lastErrorRef = AtomicReference<String?>(null)
    private val lastUpdatedIstRef = AtomicReference<String>("No market data received yet")
    private val lastDiagnosticIstRef = AtomicReference<String>("Not checked yet")
    private val providerReachableRef = AtomicReference<Boolean?>(null)
    private val instrumentMasterCache = AtomicReference<List<ExchangeInstrumentRecord>>(emptyList())
    private val instrumentBreakdownRef = AtomicReference(InstrumentMasterBreakdown())
    private val batchSemaphore = Semaphore(4)
    private val recentPublicQuotes = ConcurrentHashMap<String, Pair<Long, MarketQuote>>()

    companion object {
        private const val PUBLIC_QUOTE_CACHE_TTL_MS = 20_000L
        private const val PUBLIC_BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        /**
         * Merges a genuine incoming WebSocket tick into an existing [MarketQuote] without fabricating candles.
         */
        fun applyLiveTickToQuote(existing: MarketQuote, tick: LiveMarketTick): MarketQuote {
            val ltp = tick.ltp.takeIf { it > 0.0 } ?: return existing
            val prevClose = tick.previousClose ?: existing.previousClose
            val chgPct = if (prevClose != null && prevClose > 0.0) {
                (((ltp - prevClose) / prevClose) * 100.0 * 100.0).roundToInt() / 100.0
            } else existing.changePercent
            val updatedHigh = max(existing.high ?: ltp, tick.high ?: ltp)
            val updatedLow = min(existing.low ?: ltp, tick.low ?: ltp)
            val updatedOpen = tick.open ?: existing.open ?: ltp
            val tickIst = IndianMarketClock.formatIstShort(tick.exchangeTimestampEpochSec * 1000L)
            val nowIst = IndianMarketClock.formatIstShort(tick.receivedAtEpochMs)

            val updatedCandles = if (existing.candles.isNotEmpty()) {
                val last = existing.candles.last()
                val replacedLast = last.copy(
                    high = max(last.high, ltp),
                    low = min(last.low, ltp),
                    close = ltp,
                    volume = max(last.volume, tick.volume ?: last.volume)
                )
                existing.candles.dropLast(1) + replacedLast
            } else {
                existing.candles
            }

            return existing.copy(
                lastPrice = ltp,
                open = updatedOpen,
                high = updatedHigh,
                low = updatedLow,
                previousClose = prevClose,
                volume = tick.volume ?: existing.volume,
                changePercent = chgPct,
                exchangeTimestampEpochSec = tick.exchangeTimestampEpochSec,
                exchangeTimestampIst = tickIst,
                fetchedAtIst = nowIst,
                freshness = DataFreshness.REAL_TIME,
                candles = updatedCandles,
                errorMessage = null
            )
        }

        /**
         * Merges a genuine incoming option-contract or underlying-spot tick into an [OptionChainSnapshot],
         * dynamically recalculating PCR and Max Pain from updated OI values.
         */
        fun applyLiveTickToOptionChain(
            chain: OptionChainSnapshot,
            tick: LiveMarketTick
        ): OptionChainSnapshot {
            val tickIst = IndianMarketClock.formatIstShort(tick.exchangeTimestampEpochSec * 1000L)

            // Spot update for the underlying
            if (tick.optionType == OptionContractType.NONE &&
                tick.symbol.equals(chain.underlyingSymbol, ignoreCase = true)
            ) {
                return chain.copy(
                    spotPrice = tick.ltp,
                    exchangeTimestampEpochSec = tick.exchangeTimestampEpochSec,
                    timestampIst = tickIst
                )
            }

            // Option strike CE/PE tick update
            val strikeTarget = tick.strikePrice ?: return chain
            val isUnderlyingMatch = tick.underlyingSymbol?.equals(chain.underlyingSymbol, ignoreCase = true) == true ||
                tick.symbol.startsWith(chain.underlyingSymbol, ignoreCase = true)
            if (!isUnderlyingMatch || tick.optionType == OptionContractType.NONE) return chain

            var matched = false
            val updatedStrikes = chain.strikes.map { st ->
                if (abs(st.strikePrice - strikeTarget) > 0.01) {
                    st
                } else {
                    matched = true
                    if (tick.optionType == OptionContractType.CE) {
                        st.copy(
                            callLtp = tick.ltp,
                            callOi = tick.oi ?: st.callOi,
                            callChangeOi = tick.changeOi ?: st.callChangeOi,
                            callVolume = tick.volume ?: st.callVolume,
                            callBid = tick.bid ?: st.callBid,
                            callAsk = tick.ask ?: st.callAsk,
                            callBidQty = tick.bidQty ?: st.callBidQty,
                            callAskQty = tick.askQty ?: st.callAskQty,
                            callIv = tick.iv ?: st.callIv,
                            callDelta = tick.delta ?: st.callDelta,
                            callGamma = tick.gamma ?: st.callGamma,
                            callTheta = tick.theta ?: st.callTheta,
                            callVega = tick.vega ?: st.callVega,
                            greeksSource = if (tick.delta != null) GreeksSource.PROVIDER_SUPPLIED else st.greeksSource
                        )
                    } else {
                        st.copy(
                            putLtp = tick.ltp,
                            putOi = tick.oi ?: st.putOi,
                            putChangeOi = tick.changeOi ?: st.putChangeOi,
                            putVolume = tick.volume ?: st.putVolume,
                            putBid = tick.bid ?: st.putBid,
                            putAsk = tick.ask ?: st.putAsk,
                            putBidQty = tick.bidQty ?: st.putBidQty,
                            putAskQty = tick.askQty ?: st.putAskQty,
                            putIv = tick.iv ?: st.putIv,
                            putDelta = tick.delta ?: st.putDelta,
                            putGamma = tick.gamma ?: st.putGamma,
                            putTheta = tick.theta ?: st.putTheta,
                            putVega = tick.vega ?: st.putVega,
                            greeksSource = if (tick.delta != null) GreeksSource.PROVIDER_SUPPLIED else st.greeksSource
                        )
                    }
                }
            }

            if (!matched) return chain

            val totalCallOi = updatedStrikes.sumOf { it.callOi ?: 0L }
            val totalPutOi = updatedStrikes.sumOf { it.putOi ?: 0L }
            val newPcr = if (totalCallOi > 0L && totalPutOi > 0L) {
                ((totalPutOi.toDouble() / totalCallOi.toDouble()) * 100.0).roundToInt() / 100.0
            } else chain.pcr

            val newMaxPain = calculateMaxPainStrike(updatedStrikes) ?: chain.maxPainStrike

            return chain.copy(
                strikes = updatedStrikes,
                pcr = newPcr,
                maxPainStrike = newMaxPain,
                freshness = DataFreshness.REAL_TIME,
                exchangeTimestampEpochSec = tick.exchangeTimestampEpochSec,
                timestampIst = tickIst
            )
        }

        /**
         * Deterministic Maximum Pain strike computation: finds the strike minimizing total
         * aggregate option writer payout across all strikes with verified OI.
         */
        fun calculateMaxPainStrike(strikes: List<OptionChainStrike>): Double? {
            if (strikes.isEmpty()) return null
            val hasAnyOi = strikes.any { (it.callOi ?: 0L) > 0L || (it.putOi ?: 0L) > 0L }
            if (!hasAnyOi) return null

            var bestStrike: Double? = null
            var minPain = Double.MAX_VALUE
            for (candidate in strikes) {
                val expirySpot = candidate.strikePrice
                var totalPain = 0.0
                for (st in strikes) {
                    val callOi = (st.callOi ?: 0L).toDouble()
                    val putOi = (st.putOi ?: 0L).toDouble()
                    if (expirySpot > st.strikePrice && callOi > 0.0) {
                        totalPain += (expirySpot - st.strikePrice) * callOi
                    }
                    if (expirySpot < st.strikePrice && putOi > 0.0) {
                        totalPain += (st.strikePrice - expirySpot) * putOi
                    }
                }
                if (totalPain < minPain) {
                    minPain = totalPain
                    bestStrike = expirySpot
                }
            }
            return bestStrike
        }
    }

    override fun updateProviderConfig(config: IndependentProviderConfig) {
        val normalized = config.copy(
            providerId = IndependentMarketProvider.fromId(config.providerId).id,
            restBaseUrl = config.restBaseUrl.trim().trimEnd('/'),
            webSocketUrl = config.webSocketUrl.trim(),
            apiKey = config.apiKey.trim(),
            accessToken = config.accessToken.trim(),
            clientId = config.clientId.trim()
        )
        val previous = configRef.getAndSet(normalized)
        if (previous != normalized) {
            lastErrorRef.set(null)
            rateLimitCooldownUntilMs.set(0L)
            providerReachableRef.set(null)
            totalRequests.set(0)
            failedRequests.set(0)
            recentPublicQuotes.clear()
        }
    }

    override fun startLiveStream(symbols: Set<String>) {
        val cfg = configRef.get()
        if (!cfg.provider.supportsLiveWebSocket) {
            webSocketClient.disconnect()
            return
        }
        val effectiveApiKey = resolveApiKey(cfg)
        val effectiveToken = resolveAccessToken(cfg)
        if (!cfg.hasValidWebSocketEndpoint) {
            return
        }
        webSocketClient.connect(
            config = WebSocketFeedConfig(
                providerId = cfg.providerId,
                webSocketUrl = cfg.webSocketUrl,
                apiKey = effectiveApiKey,
                accessToken = effectiveToken,
                clientId = cfg.clientId
            ),
            symbols = symbols
        )
    }

    override fun stopLiveStream() {
        webSocketClient.disconnect()
    }

    override fun getCachedInstrumentMaster(): List<ExchangeInstrumentRecord> = instrumentMasterCache.get()

    override fun getInstrumentMasterBreakdown(): InstrumentMasterBreakdown = instrumentBreakdownRef.get()

    override fun getReconnectAttemptCount(): Int =
        max(reconnectAttempts.get(), webSocketClient.metrics.value.reconnectAttemptCount)

    override suspend fun reconnectFeed() {
        val attempt = reconnectAttempts.incrementAndGet()
        val backoffMs = 500L * (1L shl min(attempt - 1, 4))
        delay(backoffMs)
        rateLimitCooldownUntilMs.set(0L)
        lastErrorRef.set(null)
        recentPublicQuotes.clear()
        val cfg = configRef.get()
        if (cfg.provider.supportsLiveWebSocket && cfg.hasValidWebSocketEndpoint) {
            webSocketClient.triggerReconnect()
        }
        IndianMarketCatalog.findBySymbol("NIFTY50")?.let { nifty ->
            fetchQuote(nifty, Timeframe.M15)
        }
    }

    private fun resolveApiKey(cfg: IndependentProviderConfig): String {
        if (cfg.apiKey.isNotBlank()) return cfg.apiKey
        return runCatching { BuildConfig.MARKET_DATA_API_KEY }.getOrDefault("").trim()
            .takeUnless { it == "MARKET_DATA_API_KEY_DEFAULT_VALUE" }.orEmpty()
    }

    private fun resolveAccessToken(cfg: IndependentProviderConfig): String {
        if (cfg.accessToken.isNotBlank()) return cfg.accessToken
        return runCatching { BuildConfig.MARKET_DATA_API_SECRET }.getOrDefault("").trim()
            .takeUnless { it == "MARKET_DATA_API_SECRET_DEFAULT_VALUE" }.orEmpty()
    }

    private fun Request.Builder.applyProviderAuthHeaders(cfg: IndependentProviderConfig): Request.Builder {
        val apiKey = resolveApiKey(cfg)
        val token = resolveAccessToken(cfg)
        when (cfg.provider) {
            IndependentMarketProvider.UPSTOX_LIVE -> {
                header("Api-Version", "2.0")
                if (token.isNotEmpty()) header("Authorization", "Bearer $token")
                if (apiKey.isNotEmpty()) header("X-API-Key", apiKey)
            }
            IndependentMarketProvider.DHAN_HQ_LIVE -> {
                if (token.isNotEmpty()) header("access-token", token)
                if (cfg.clientId.isNotEmpty()) header("client-id", cfg.clientId)
                if (apiKey.isNotEmpty()) header("X-API-Key", apiKey)
            }
            IndependentMarketProvider.KITE_CONNECT_LIVE -> {
                header("X-Kite-Version", "3")
                if (apiKey.isNotEmpty() && token.isNotEmpty()) {
                    header("Authorization", "token $apiKey:$token")
                } else if (token.isNotEmpty()) {
                    header("Authorization", "Bearer $token")
                }
            }
            IndependentMarketProvider.TRUEDATA_LIVE -> {
                if (token.isNotEmpty()) header("Authorization", "Bearer $token")
                if (apiKey.isNotEmpty()) header("X-API-Key", apiKey)
            }
            IndependentMarketProvider.CUSTOM_AUTHORIZED_LIVE,
            IndependentMarketProvider.PUBLIC_DELAYED_FEED -> {
                if (token.isNotEmpty()) {
                    header("Authorization", "Bearer $token")
                    header("access-token", token)
                } else if (apiKey.isNotEmpty()) {
                    header("Authorization", "Bearer $apiKey")
                }
                if (apiKey.isNotEmpty()) header("X-API-Key", apiKey)
                if (cfg.clientId.isNotEmpty()) {
                    header("X-Client-Id", cfg.clientId)
                    header("client-id", cfg.clientId)
                }
            }
        }
        header("Accept", "application/json")
        return this
    }

    private fun isRateLimitedNow(): Boolean = System.currentTimeMillis() < rateLimitCooldownUntilMs.get()

    override suspend fun testProviderConnection(isNetworkOnline: Boolean): ProviderConnectionTestResult =
        withContext(Dispatchers.IO) {
            val diagIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            lastDiagnosticIstRef.set(diagIst)

            if (!isNetworkOnline) {
                providerReachableRef.set(false)
                lastErrorRef.set("OFFLINE: No active internet connection.")
                return@withContext ProviderConnectionTestResult(
                    ok = false,
                    code = "OFFLINE",
                    message = "Device is offline. Restore internet connectivity and retry."
                )
            }

            val cfg = configRef.get()
            if (!cfg.provider.supportsLiveWebSocket) {
                val start = System.currentTimeMillis()
                val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")
                val quote = nifty?.let { fetchFromPublicDelayedFeed(it, Timeframe.M15, diagIst) }
                val latency = System.currentTimeMillis() - start
                val spotPrice = quote?.lastPrice
                val reachable = spotPrice != null
                providerReachableRef.set(reachable)
                return@withContext ProviderConnectionTestResult(
                    ok = reachable,
                    code = if (reachable) "DELAYED_CONNECTED" else "DISCONNECTED",
                    message = if (spotPrice != null) {
                        "Public Delayed NSE/BSE Spot Feed reachable (${latency}ms). Spot NIFTY50: ₹$spotPrice. Configure an authorized live provider for real-time WebSocket ticks & Option Chain."
                    } else {
                        quote?.errorMessage ?: "Public delayed market feed currently unreachable."
                    },
                    latencyMs = latency,
                    authenticated = false,
                    webSocketConfigured = false,
                    instrumentCount = IndianMarketCatalog.instruments.size
                )
            }

            if (!cfg.hasValidRestEndpoint && !cfg.hasValidWebSocketEndpoint) {
                providerReachableRef.set(null)
                return@withContext ProviderConnectionTestResult(
                    ok = false,
                    code = "NOT_CONFIGURED",
                    message = "Configure your authorized ${cfg.provider.displayName} REST (https://) and WebSocket (wss://) URLs plus API credentials first."
                )
            }

            val hasAuth = resolveApiKey(cfg).isNotBlank() || resolveAccessToken(cfg).isNotBlank()
            if (!hasAuth) {
                providerReachableRef.set(false)
                lastErrorRef.set("AUTHENTICATION_FAILED: Missing API Key or Access Token.")
                return@withContext ProviderConnectionTestResult(
                    ok = false,
                    code = "AUTH_MISSING",
                    message = "Enter your authorized API Key or Access Token before testing ${cfg.provider.displayName}.",
                    webSocketConfigured = cfg.hasValidWebSocketEndpoint
                )
            }

            if (!cfg.hasValidRestEndpoint) {
                return@withContext ProviderConnectionTestResult(
                    ok = true,
                    code = "WS_READY",
                    message = "WebSocket endpoint configured (${cfg.webSocketUrl}). Start Live Feed to connect real-time stream.",
                    authenticated = true,
                    webSocketConfigured = true,
                    instrumentCount = instrumentMasterCache.get().size
                )
            }

            val start = System.currentTimeMillis()
            val healthUrl = "${cfg.restBaseUrl}/api/v1/health"
            try {
                val req = Request.Builder().url(healthUrl).applyProviderAuthHeaders(cfg).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    val latency = System.currentTimeMillis() - start
                    lastLatencyMs.set(latency)
                    val body = resp.body?.string().orEmpty()
                    val msg = extractJsonMessage(body)
                    when {
                        resp.code == 401 || resp.code == 403 -> {
                            providerReachableRef.set(true)
                            val err = "AUTHENTICATION_FAILED (HTTP ${resp.code}): ${msg ?: "Invalid API Key / Access Token"}"
                            lastErrorRef.set(err)
                            ProviderConnectionTestResult(
                                ok = false,
                                code = "AUTHENTICATION_FAILED",
                                message = err,
                                latencyMs = latency,
                                authenticated = false,
                                webSocketConfigured = cfg.hasValidWebSocketEndpoint
                            )
                        }
                        resp.isSuccessful -> {
                            providerReachableRef.set(true)
                            lastErrorRef.set(null)
                            ProviderConnectionTestResult(
                                ok = true,
                                code = "LIVE_AUTHENTICATED",
                                message = msg ?: "${cfg.provider.displayName} authenticated and reachable (${latency}ms).",
                                latencyMs = latency,
                                authenticated = true,
                                webSocketConfigured = cfg.hasValidWebSocketEndpoint,
                                instrumentCount = instrumentMasterCache.get().size
                            )
                        }
                        else -> {
                            providerReachableRef.set(resp.code < 500)
                            val err = "Provider HTTP ${resp.code}: ${msg ?: "Unexpected response"}"
                            lastErrorRef.set(err)
                            ProviderConnectionTestResult(
                                ok = false,
                                code = "HTTP_${resp.code}",
                                message = err,
                                latencyMs = latency,
                                authenticated = false,
                                webSocketConfigured = cfg.hasValidWebSocketEndpoint
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                val latency = System.currentTimeMillis() - start
                providerReachableRef.set(false)
                val err = e.localizedMessage ?: "Unable to reach ${cfg.provider.displayName}"
                lastErrorRef.set(err)
                ProviderConnectionTestResult(
                    ok = false,
                    code = "UNREACHABLE",
                    message = err,
                    latencyMs = latency,
                    authenticated = false,
                    webSocketConfigured = cfg.hasValidWebSocketEndpoint
                )
            }
        }

    override suspend fun fetchQuote(instrument: Instrument, timeframe: Timeframe): MarketQuote =
        withContext(Dispatchers.IO) {
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())

            if (isRateLimitedNow()) {
                return@withContext unavailableQuote(
                    instrument,
                    nowIst,
                    "Rate limit cooldown active (HTTP 429). Reconnecting automatically."
                )
            }

            val cfg = configRef.get()
            if (cfg.provider.supportsLiveWebSocket) {
                if (!cfg.hasValidRestEndpoint) {
                    return@withContext unavailableQuote(
                        instrument,
                        nowIst,
                        "NOT CONFIGURED: Enter authorized ${cfg.provider.displayName} REST (https://) URL & credentials in Owner Control Centre."
                    )
                }
                val liveResult = fetchFromAuthorizedProviderRest(cfg, instrument, timeframe, nowIst)
                if (liveResult != null) return@withContext liveResult
                return@withContext unavailableQuote(
                    instrument,
                    nowIst,
                    lastErrorRef.get() ?: "Authorized provider quote unavailable."
                )
            }

            fetchFromPublicDelayedFeed(instrument, timeframe, nowIst)
        }

    override suspend fun fetchBatchQuotes(
        instruments: List<Instrument>,
        timeframe: Timeframe
    ): List<MarketQuote> = coroutineScope {
        val cfg = configRef.get()
        val results = instruments.map { inst ->
            async {
                batchSemaphore.withPermit {
                    fetchQuote(inst, timeframe)
                }
            }
        }.awaitAll()
        if (!cfg.provider.supportsLiveWebSocket) {
            val anyValid = results.any { it.freshness != DataFreshness.UNAVAILABLE && it.lastPrice != null }
            if (anyValid && lastErrorRef.get()?.contains("429") != true) {
                lastErrorRef.set(null)
            }
        }
        results
    }

    override suspend fun fetchOptionChain(symbol: String): OptionChainSnapshot =
        fetchOptionChain(symbol, null)

    override suspend fun fetchOptionChain(symbol: String, expiryDate: String?): OptionChainSnapshot =
        withContext(Dispatchers.IO) {
            val cfg = configRef.get()
            val inst = IndianMarketCatalog.findBySymbol(symbol)
            val spotQuote = inst?.let { getCachedPublicQuote(it.symbol) ?: fetchQuote(it, Timeframe.M15) }
            val spotPrice = spotQuote?.lastPrice
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            val cachedExpiries = ExchangeInstrumentMaster.extractAvailableExpiries(instrumentMasterCache.get(), symbol)
            val masterLot = ExchangeInstrumentMaster.findContractsForUnderlying(instrumentMasterCache.get(), symbol)
                .firstOrNull { it.lotSize != null }?.lotSize

            if (cfg.provider.supportsLiveWebSocket) {
                if (!cfg.hasValidRestEndpoint) {
                    return@withContext OptionChainSnapshot(
                        underlyingSymbol = symbol,
                        spotPrice = spotPrice,
                        expiryDateIst = expiryDate ?: cachedExpiries.firstOrNull() ?: IndianMarketClock.getNextExpiryIst(symbol),
                        pcr = null,
                        maxPainStrike = null,
                        indiaVix = null,
                        buildupSummary = BuildupType.NEUTRAL,
                        strikes = emptyList(),
                        freshness = DataFreshness.UNAVAILABLE,
                        timestampIst = spotQuote?.exchangeTimestampIst ?: nowIst,
                        statusMessage = "NOT CONFIGURED: Configure authorized ${cfg.provider.displayName} REST & WebSocket credentials in Owner Control Centre.",
                        contractLotSize = masterLot,
                        availableExpiries = cachedExpiries
                    )
                }

                if (!isRateLimitedNow()) {
                    val underlying = ExchangeInstrumentMaster.toExchangeUnderlying(symbol)
                    val exch = ExchangeInstrumentMaster.toExchange(symbol, inst?.exchange ?: Exchange.NSE)
                    val expiryParam = expiryDate?.takeIf { it.isNotBlank() }?.let {
                        "&expiry_date=${URLEncoder.encode(it, "UTF-8")}"
                    }.orEmpty()
                    val url = "${cfg.restBaseUrl}/api/v1/option-chain?exchange=${exch.name}&underlying=${URLEncoder.encode(underlying, "UTF-8")}$expiryParam"
                    val start = System.currentTimeMillis()
                    totalRequests.incrementAndGet()
                    try {
                        val req = Request.Builder().url(url).applyProviderAuthHeaders(cfg).get().build()
                        httpClient.newCall(req).execute().use { resp ->
                            lastLatencyMs.set(System.currentTimeMillis() - start)
                            resp.header("X-RateLimit-Remaining")?.let { rateLimitRemainingRef.set(it) }
                            val body = resp.body?.string().orEmpty()
                            when {
                                resp.code == 401 || resp.code == 403 -> {
                                    failedRequests.incrementAndGet()
                                    val err = extractJsonMessage(body) ?: "Provider Token Rejected (HTTP ${resp.code})"
                                    lastErrorRef.set("AUTHENTICATION_FAILED (HTTP ${resp.code}): $err")
                                    return@withContext OptionChainSnapshot(
                                        underlyingSymbol = symbol,
                                        spotPrice = spotPrice,
                                        expiryDateIst = expiryDate ?: IndianMarketClock.getNextExpiryIst(symbol),
                                        pcr = null,
                                        maxPainStrike = null,
                                        indiaVix = null,
                                        buildupSummary = BuildupType.NEUTRAL,
                                        strikes = emptyList(),
                                        freshness = DataFreshness.UNAVAILABLE,
                                        timestampIst = nowIst,
                                        statusMessage = "AUTH FAILED: $err",
                                        contractLotSize = masterLot,
                                        availableExpiries = cachedExpiries
                                    )
                                }
                                resp.code == 429 -> {
                                    failedRequests.incrementAndGet()
                                    rateLimitCooldownUntilMs.set(System.currentTimeMillis() + 30_000L)
                                    lastErrorRef.set("Option-Chain HTTP 429 Rate Limited")
                                }
                                resp.isSuccessful && body.isNotBlank() -> {
                                    providerReachableRef.set(true)
                                    lastUpdatedIstRef.set(nowIst)
                                    lastErrorRef.set(null)
                                    val parsed = parseOptionChainJson(symbol, spotPrice, body, nowIst, cfg.provider.displayName)
                                    return@withContext parsed.copy(
                                        contractLotSize = parsed.contractLotSize ?: masterLot,
                                        availableExpiries = if (parsed.availableExpiries.isNotEmpty()) parsed.availableExpiries else cachedExpiries
                                    )
                                }
                                else -> {
                                    failedRequests.incrementAndGet()
                                    lastErrorRef.set("Option-Chain HTTP ${resp.code}")
                                }
                            }
                        }
                    } catch (e: Exception) {
                        failedRequests.incrementAndGet()
                        lastErrorRef.set("Option-Chain error: ${e.message}")
                    }
                }
                return@withContext OptionChainSnapshot(
                    underlyingSymbol = symbol,
                    spotPrice = spotPrice,
                    expiryDateIst = expiryDate ?: cachedExpiries.firstOrNull() ?: IndianMarketClock.getNextExpiryIst(symbol),
                    pcr = null,
                    maxPainStrike = null,
                    indiaVix = null,
                    buildupSummary = BuildupType.NEUTRAL,
                    strikes = emptyList(),
                    freshness = DataFreshness.UNAVAILABLE,
                    timestampIst = nowIst,
                    statusMessage = lastErrorRef.get() ?: "${cfg.provider.displayName} Option Chain unavailable.",
                    contractLotSize = masterLot,
                    availableExpiries = cachedExpiries
                )
            }

            OptionChainSnapshot(
                underlyingSymbol = symbol,
                spotPrice = spotPrice,
                expiryDateIst = IndianMarketClock.getNextExpiryIst(symbol),
                pcr = null,
                maxPainStrike = null,
                indiaVix = null,
                buildupSummary = BuildupType.NEUTRAL,
                strikes = emptyList(),
                freshness = DataFreshness.UNAVAILABLE,
                timestampIst = spotQuote?.exchangeTimestampIst ?: nowIst,
                statusMessage = "AUTHORIZED LIVE PROVIDER REQUIRED: Live NSE/BSE CE/PE option chain, OI, IV, Greeks, Bid/Ask, PCR & Max Pain require an Owner-configured authorized real-time provider in Owner Control Centre. Option prices are never fabricated."
            )
        }

    internal fun parseOptionChainJson(
        symbol: String,
        fallbackSpot: Double?,
        jsonBody: String,
        nowIst: String,
        providerDisplayName: String = "Authorized Live Market Feed"
    ): OptionChainSnapshot {
        val json = JSONObject(jsonBody)
        val spotPrice = json.optDouble("spotPrice", fallbackSpot ?: Double.NaN).takeIf { !it.isNaN() }
        val expiryStr = json.optString("expiryIst", IndianMarketClock.getNextExpiryIst(symbol))
        val strikesArr = json.optJSONArray("strikes")
        val parsedStrikes = mutableListOf<OptionChainStrike>()

        val expiriesArr = json.optJSONArray("availableExpiries")
        val availableExpiries = buildList {
            if (expiriesArr != null) {
                for (i in 0 until expiriesArr.length()) {
                    expiriesArr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }

        var totalCallOi = 0L
        var totalPutOi = 0L
        var anyProviderGreeks = false
        var anyCalculatedGreeks = false
        val approxTimeToExpiryYears = estimateYearsToExpiry(expiryStr)

        if (strikesArr != null) {
            for (i in 0 until strikesArr.length()) {
                val item = strikesArr.optJSONObject(i) ?: continue
                val strike = item.optDouble("strikePrice", Double.NaN).takeIf { !it.isNaN() } ?: continue

                val callLtp = item.optDouble("callLtp", Double.NaN).takeIf { !it.isNaN() }
                val callOi = item.optLong("callOi", -1L).takeIf { it >= 0 }
                val callChangeOi = item.optLong("callChangeOi", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
                val callVolume = item.optLong("callVolume", -1L).takeIf { it >= 0 }
                val callIv = item.optDouble("callIv", Double.NaN).takeIf { !it.isNaN() }
                val callBid = item.optDouble("callBid", Double.NaN).takeIf { !it.isNaN() }
                val callAsk = item.optDouble("callAsk", Double.NaN).takeIf { !it.isNaN() }

                val putLtp = item.optDouble("putLtp", Double.NaN).takeIf { !it.isNaN() }
                val putOi = item.optLong("putOi", -1L).takeIf { it >= 0 }
                val putChangeOi = item.optLong("putChangeOi", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
                val putVolume = item.optLong("putVolume", -1L).takeIf { it >= 0 }
                val putIv = item.optDouble("putIv", Double.NaN).takeIf { !it.isNaN() }
                val putBid = item.optDouble("putBid", Double.NaN).takeIf { !it.isNaN() }
                val putAsk = item.optDouble("putAsk", Double.NaN).takeIf { !it.isNaN() }

                totalCallOi += callOi ?: 0L
                totalPutOi += putOi ?: 0L

                var callDelta = item.optDouble("callDelta", Double.NaN).takeIf { !it.isNaN() }
                var callGamma = item.optDouble("callGamma", Double.NaN).takeIf { !it.isNaN() }
                var callTheta = item.optDouble("callTheta", Double.NaN).takeIf { !it.isNaN() }
                var callVega = item.optDouble("callVega", Double.NaN).takeIf { !it.isNaN() }
                var callRho = item.optDouble("callRho", Double.NaN).takeIf { !it.isNaN() }

                var putDelta = item.optDouble("putDelta", Double.NaN).takeIf { !it.isNaN() }
                var putGamma = item.optDouble("putGamma", Double.NaN).takeIf { !it.isNaN() }
                var putTheta = item.optDouble("putTheta", Double.NaN).takeIf { !it.isNaN() }
                var putVega = item.optDouble("putVega", Double.NaN).takeIf { !it.isNaN() }
                var putRho = item.optDouble("putRho", Double.NaN).takeIf { !it.isNaN() }

                val rawSource = item.optString("greeksSource", "")
                val hasProvider = callDelta != null || putDelta != null || callRho != null || putRho != null ||
                    rawSource == GreeksSource.PROVIDER_SUPPLIED.name

                val strikeGreeksSource = when {
                    hasProvider -> {
                        anyProviderGreeks = true
                        GreeksSource.PROVIDER_SUPPLIED
                    }
                    spotPrice != null && spotPrice > 0.0 &&
                        ((callLtp != null && callIv != null && callIv > 0.0) || (putLtp != null && putIv != null && putIv > 0.0)) -> {
                        if (callLtp != null && callIv != null && callIv > 0.0) {
                            val est = BlackScholesGreeksEstimator.estimate(
                                spot = spotPrice,
                                strike = strike,
                                timeYears = approxTimeToExpiryYears,
                                ivPercent = callIv,
                                isCall = true
                            )
                            callDelta = est.delta
                            callGamma = est.gamma
                            callTheta = est.theta
                            callVega = est.vega
                            callRho = est.rho
                        }
                        if (putLtp != null && putIv != null && putIv > 0.0) {
                            val est = BlackScholesGreeksEstimator.estimate(
                                spot = spotPrice,
                                strike = strike,
                                timeYears = approxTimeToExpiryYears,
                                ivPercent = putIv,
                                isCall = false
                            )
                            putDelta = est.delta
                            putGamma = est.gamma
                            putTheta = est.theta
                            putVega = est.vega
                            putRho = est.rho
                        }
                        anyCalculatedGreeks = true
                        GreeksSource.CALCULATED_ESTIMATE
                    }
                    else -> GreeksSource.UNAVAILABLE
                }

                parsedStrikes.add(
                    OptionChainStrike(
                        strikePrice = strike,
                        callLtp = callLtp,
                        callOi = callOi,
                        callChangeOi = callChangeOi,
                        callVolume = callVolume,
                        callIv = callIv,
                        callBid = callBid,
                        callAsk = callAsk,
                        putLtp = putLtp,
                        putOi = putOi,
                        putChangeOi = putChangeOi,
                        putVolume = putVolume,
                        putIv = putIv,
                        putBid = putBid,
                        putAsk = putAsk,
                        callDelta = callDelta,
                        callGamma = callGamma,
                        callTheta = callTheta,
                        callVega = callVega,
                        putDelta = putDelta,
                        putGamma = putGamma,
                        putTheta = putTheta,
                        putVega = putVega,
                        callBidQty = item.optLong("callBidQty", -1L).takeIf { it >= 0 },
                        callAskQty = item.optLong("callAskQty", -1L).takeIf { it >= 0 },
                        putBidQty = item.optLong("putBidQty", -1L).takeIf { it >= 0 },
                        putAskQty = item.optLong("putAskQty", -1L).takeIf { it >= 0 },
                        callRho = callRho,
                        putRho = putRho,
                        greeksSource = strikeGreeksSource
                    )
                )
            }
        }

        val computedPcr = if (totalCallOi > 0L && totalPutOi > 0L) {
            ((totalPutOi.toDouble() / totalCallOi.toDouble()) * 100.0).roundToInt() / 100.0
        } else null
        val computedMaxPain = calculateMaxPainStrike(parsedStrikes)

        val buildup = enumValues<BuildupType>()
            .firstOrNull { it.name == json.optString("buildupSummary", "NEUTRAL") }
            ?: BuildupType.NEUTRAL

        val epochSec = json.optLong("timestampEpochSec", 0L).takeIf { it > 0L }
        val lotSize = json.optInt("lotSize", -1).takeIf { it > 0 }
            ?: json.optInt("contractLotSize", -1).takeIf { it > 0 }
        val tickSize = json.optDouble("tickSize", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
        val tsIst = json.optString("timestampIst", "").ifBlank {
            epochSec?.let { IndianMarketClock.formatIstShort(it * 1000L) } ?: nowIst
        }
        val overallGreeksSource = when {
            anyProviderGreeks -> GreeksSource.PROVIDER_SUPPLIED
            anyCalculatedGreeks -> GreeksSource.CALCULATED_ESTIMATE
            else -> GreeksSource.UNAVAILABLE
        }

        return OptionChainSnapshot(
            underlyingSymbol = symbol,
            spotPrice = spotPrice,
            expiryDateIst = expiryStr,
            pcr = json.optDouble("pcr", Double.NaN).takeIf { !it.isNaN() } ?: computedPcr,
            maxPainStrike = json.optDouble("maxPain", Double.NaN).takeIf { !it.isNaN() } ?: computedMaxPain,
            indiaVix = json.optDouble("indiaVix", Double.NaN).takeIf { !it.isNaN() },
            buildupSummary = buildup,
            strikes = parsedStrikes,
            freshness = if (parsedStrikes.isNotEmpty()) DataFreshness.REAL_TIME else DataFreshness.UNAVAILABLE,
            timestampIst = tsIst,
            statusMessage = if (parsedStrikes.isNotEmpty()) {
                "Connected to $providerDisplayName (${parsedStrikes.size} strikes • ${overallGreeksSource.label})"
            } else {
                "Provider returned no active strikes for $symbol."
            },
            exchangeTimestampEpochSec = epochSec,
            contractLotSize = lotSize,
            tickSize = tickSize,
            activeContractsCount = parsedStrikes.size * 2,
            availableExpiries = availableExpiries,
            greeksSource = overallGreeksSource
        )
    }

    override suspend fun fetchFuturesContract(symbol: String): FuturesContract =
        withContext(Dispatchers.IO) {
            val cfg = configRef.get()
            val inst = IndianMarketCatalog.findBySymbol(symbol)
            val spotQuote = inst?.let { getCachedPublicQuote(it.symbol) ?: fetchQuote(it, Timeframe.M15) }
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())

            if (cfg.provider.supportsLiveWebSocket && cfg.hasValidRestEndpoint && !isRateLimitedNow()) {
                val masterRec = ExchangeInstrumentMaster.resolveNearestFuturesContract(instrumentMasterCache.get(), symbol)
                val futSym = masterRec?.tradingSymbol ?: "${ExchangeInstrumentMaster.toExchangeUnderlying(symbol)}-FUT"
                val exch = masterRec?.exchange ?: ExchangeInstrumentMaster.toExchange(symbol, inst?.exchange ?: Exchange.NSE)
                val url = "${cfg.restBaseUrl}/api/v1/futures/${URLEncoder.encode(futSym, "UTF-8")}?exchange=${exch.name}"
                totalRequests.incrementAndGet()
                try {
                    val req = Request.Builder().url(url).applyProviderAuthHeaders(cfg).get().build()
                    httpClient.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (resp.code == 401 || resp.code == 403) {
                            failedRequests.incrementAndGet()
                            lastErrorRef.set("AUTHENTICATION_FAILED (HTTP ${resp.code})")
                            return@withContext unavailableFutures(symbol, spotQuote?.lastPrice, nowIst, "AUTH FAILED (HTTP ${resp.code})")
                        }
                        if (resp.isSuccessful && body.isNotBlank()) {
                            lastUpdatedIstRef.set(nowIst)
                            val parsed = parseFuturesJson(symbol, spotQuote?.lastPrice, body, nowIst, cfg.provider.displayName)
                            return@withContext parsed.copy(
                                contractLotSize = parsed.contractLotSize ?: masterRec?.lotSize,
                                expiryIst = masterRec?.expiryDate ?: parsed.expiryIst
                            )
                        } else {
                            failedRequests.incrementAndGet()
                            lastErrorRef.set("Futures Feed HTTP ${resp.code}")
                        }
                    }
                } catch (e: Exception) {
                    failedRequests.incrementAndGet()
                    lastErrorRef.set("Futures feed error: ${e.message}")
                }
            }

            unavailableFutures(
                symbol,
                spotQuote?.lastPrice,
                spotQuote?.exchangeTimestampIst ?: nowIst,
                "LIVE DERIVATIVES FEED REQUIRED: Futures contract OI, basis & premium/discount require an Owner-configured authorized NSE/BSE live provider in Owner Control Centre."
            )
        }

    private fun unavailableFutures(
        symbol: String,
        spotPrice: Double?,
        tsIst: String,
        message: String
    ) = FuturesContract(
        symbol = "$symbol-FUT",
        expiryIst = "Monthly Expiry (Last Thu 15:30 IST)",
        contractPrice = null,
        spotPrice = spotPrice,
        basis = null,
        openInterest = null,
        volume = null,
        buildup = BuildupType.NEUTRAL,
        freshness = DataFreshness.UNAVAILABLE,
        timestampIst = tsIst,
        statusMessage = message
    )

    internal fun parseFuturesJson(
        symbol: String,
        fallbackSpot: Double?,
        jsonBody: String,
        nowIst: String,
        providerDisplayName: String = "Authorized Live Futures Feed"
    ): FuturesContract {
        val json = JSONObject(jsonBody)
        val spot = json.optDouble("spotPrice", fallbackSpot ?: Double.NaN).takeIf { !it.isNaN() }
        val futPrice = json.optDouble("contractPrice", Double.NaN).takeIf { !it.isNaN() }
            ?: json.optDouble("ltp", Double.NaN).takeIf { !it.isNaN() }
        val basis = json.optDouble("basis", Double.NaN).takeIf { !it.isNaN() }
            ?: if (spot != null && futPrice != null) ((futPrice - spot) * 100.0).roundToInt() / 100.0 else null
        val buildup = enumValues<BuildupType>()
            .firstOrNull { it.name == json.optString("buildup", "NEUTRAL") }
            ?: BuildupType.NEUTRAL
        val epochSec = json.optLong("timestampEpochSec", 0L).takeIf { it > 0L }
        val lotSize = json.optInt("lotSize", -1).takeIf { it > 0 }
            ?: json.optInt("contractLotSize", -1).takeIf { it > 0 }
        val tsIst = json.optString("timestampIst", "").ifBlank {
            epochSec?.let { IndianMarketClock.formatIstShort(it * 1000L) } ?: nowIst
        }

        return FuturesContract(
            symbol = json.optString("symbol", "$symbol-FUT"),
            expiryIst = json.optString("expiryIst", "Monthly Expiry (Last Thu 15:30 IST)"),
            contractPrice = futPrice,
            spotPrice = spot,
            basis = basis,
            openInterest = json.optLong("openInterest", -1L).takeIf { it >= 0 },
            volume = json.optLong("volume", -1L).takeIf { it >= 0 },
            buildup = buildup,
            freshness = if (futPrice != null) DataFreshness.REAL_TIME else DataFreshness.UNAVAILABLE,
            timestampIst = tsIst,
            statusMessage = if (futPrice != null) {
                "Connected to $providerDisplayName"
            } else {
                "Authorized futures contract price unavailable."
            },
            changeInOi = json.optLong("changeInOi", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE }
                ?: json.optLong("oiDayChange", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE },
            exchangeTimestampEpochSec = epochSec,
            contractLotSize = lotSize,
            bidPrice = json.optDouble("bidPrice", Double.NaN).takeIf { !it.isNaN() },
            askPrice = json.optDouble("askPrice", Double.NaN).takeIf { !it.isNaN() },
            bidQty = json.optLong("bidQty", -1L).takeIf { it >= 0 },
            askQty = json.optLong("askQty", -1L).takeIf { it >= 0 }
        )
    }

    override suspend fun syncExchangeInstrumentMaster(): Result<List<ExchangeInstrumentRecord>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cfg = configRef.get()
                if (!cfg.hasValidRestEndpoint) {
                    error("Configure an authorized provider REST endpoint (https://) to sync the live NSE/BSE F&O instrument master.")
                }
                val req = Request.Builder()
                    .url("${cfg.restBaseUrl}/api/v1/instruments?refresh=true")
                    .applyProviderAuthHeaders(cfg)
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    providerReachableRef.set(resp.code < 500)
                    if (!resp.isSuccessful) error("Instrument Master HTTP ${resp.code}")
                    val body = resp.body?.string().orEmpty()
                    val parsed = if (body.trimStart().startsWith("{") || body.trimStart().startsWith("[")) {
                        val json = JSONObject(body)
                        val arr = json.optJSONArray("instruments") ?: JSONArray()
                        buildList {
                            for (i in 0 until arr.length()) {
                                val o = arr.optJSONObject(i) ?: continue
                                add(
                                    ExchangeInstrumentRecord(
                                        exchange = if (o.optString("exchange") == "BSE") Exchange.BSE else Exchange.NSE,
                                        exchangeToken = o.optString("exchangeToken").ifBlank { null },
                                        tradingSymbol = o.optString("tradingSymbol"),
                                        providerSymbol = o.optString("providerSymbol", o.optString("tradingSymbol")),
                                        name = o.optString("name"),
                                        instrumentType = o.optString("instrumentType", "EQ"),
                                        segment = o.optString("segment", "CASH"),
                                        underlyingSymbol = o.optString("underlyingSymbol").ifBlank { null },
                                        expiryDate = o.optString("expiryDate").ifBlank { null },
                                        strikePrice = o.optDouble("strikePrice", Double.NaN).takeIf { !it.isNaN() },
                                        lotSize = o.optInt("lotSize", -1).takeIf { it > 0 },
                                        tickSize = o.optDouble("tickSize", Double.NaN).takeIf { !it.isNaN() },
                                        buyAllowed = o.optBoolean("buyAllowed", true),
                                        sellAllowed = o.optBoolean("sellAllowed", true)
                                    )
                                )
                            }
                        }
                    } else {
                        ExchangeInstrumentMaster.parseCsv(body)
                    }
                    instrumentMasterCache.set(parsed)
                    instrumentBreakdownRef.set(ExchangeInstrumentMaster.summarize(parsed))
                    parsed
                }
            }
        }

    override suspend fun fetchMarketEvents(): List<NewsEventItem> =
        withContext(Dispatchers.IO) {
            val cfg = configRef.get()
            if (!cfg.provider.supportsLiveWebSocket || !cfg.hasValidRestEndpoint) {
                return@withContext emptyList()
            }
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            try {
                val req = Request.Builder().url("${cfg.restBaseUrl}/api/v1/events").applyProviderAuthHeaders(cfg).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext emptyList()
                    val body = resp.body?.string() ?: return@withContext emptyList()
                    val arr = JSONObject(body).optJSONArray("events") ?: return@withContext emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val sevName = obj.optString("severity", "ELEVATED")
                            val sev = enumValues<NewsEventRiskLevel>().firstOrNull { it.name == sevName }
                                ?: NewsEventRiskLevel.ELEVATED
                            add(
                                NewsEventItem(
                                    id = obj.optString("id", "ev_$i"),
                                    title = obj.optString("title", "Exchange Announcement"),
                                    source = obj.optString("source", cfg.provider.displayName),
                                    category = obj.optString("category", "EXCHANGE_ANNOUNCEMENT"),
                                    severity = sev,
                                    timestampIst = obj.optString("timestampIst", nowIst),
                                    summary = obj.optString("summary", ""),
                                    isLiveFeedVerified = true
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

    override fun getTelemetry(): ProviderTelemetry {
        val cfg = configRef.get()
        val ws = webSocketClient.metrics.value
        val total = totalRequests.get()
        val failed = failedRequests.get()
        val isAuthorizedMode = cfg.provider.supportsLiveWebSocket
        val remaining = rateLimitRemainingRef.get()
            ?: if (isAuthorizedMode) "Managed by ${cfg.provider.displayName}" else "Public Delayed Feed"
        val errUpper = (ws.lastError ?: lastErrorRef.get()).orEmpty().uppercase(Locale.US)
        val effectiveLatency = if (ws.lastLatencyMs > 0L) ws.lastLatencyMs else lastLatencyMs.get()
        val transportLabel = when (ws.state) {
            WebSocketFeedState.LIVE_CONNECTED -> "WebSocket LIVE (${ws.subscribedSymbolsCount} instruments • ${ws.ticksReceivedCount} ticks)"
            WebSocketFeedState.CONNECTING -> "WebSocket CONNECTING..."
            WebSocketFeedState.RECONNECTING -> "WebSocket RECONNECTING (Attempt ${ws.reconnectAttemptCount})"
            WebSocketFeedState.AUTH_FAILED -> "WebSocket AUTH FAILED"
            WebSocketFeedState.OFFLINE -> when {
                !isAuthorizedMode -> "REST Polling Only (Public Delayed Spot)"
                cfg.hasValidWebSocketEndpoint -> "WebSocket Standby (Press Start Live)"
                else -> "WebSocket URL Not Configured"
            }
        }
        return ProviderTelemetry(
            providerMode = cfg.providerId,
            endpointConfigured = cfg.hasValidRestEndpoint || cfg.hasValidWebSocketEndpoint,
            totalRequests = total,
            failedRequests = failed,
            lastLatencyMs = effectiveLatency,
            rateLimitRemaining = remaining,
            lastUpdatedIst = lastUpdatedIstRef.get(),
            connectionStatus = when {
                ws.state == WebSocketFeedState.LIVE_CONNECTED -> "LIVE CONNECTED"
                ws.state == WebSocketFeedState.CONNECTING -> "CONNECTING"
                ws.state == WebSocketFeedState.RECONNECTING -> "RECONNECTING"
                ws.state == WebSocketFeedState.AUTH_FAILED || errUpper.contains("AUTHENTICATION_FAILED") -> "AUTH FAILED"
                isAuthorizedMode && !cfg.hasValidRestEndpoint && !cfg.hasValidWebSocketEndpoint -> "NOT CONFIGURED"
                isRateLimitedNow() -> "Rate-Limited (Cooldown)"
                total == 0 -> "Idle (Awaiting Sync)"
                failed < total -> "Connected (${total - failed}/$total OK)"
                else -> "OFFLINE"
            },
            lastError = ws.lastError ?: lastErrorRef.get(),
            lastDiagnosticIst = lastDiagnosticIstRef.get(),
            providerReachable = providerReachableRef.get(),
            websocketAvailable = ws.state == WebSocketFeedState.LIVE_CONNECTED,
            webSocketState = ws.state.name,
            transportModeLabel = transportLabel,
            ticksReceivedCount = ws.ticksReceivedCount,
            duplicateTicksBlockedCount = ws.duplicateTicksBlockedCount,
            staleTicksBlockedCount = ws.staleTicksBlockedCount,
            missingTickAlertsCount = ws.missingTickAlertsCount,
            lastTickIst = ws.lastTickIst
        )
    }

    private fun fetchFromAuthorizedProviderRest(
        cfg: IndependentProviderConfig,
        instrument: Instrument,
        timeframe: Timeframe,
        nowIst: String
    ): MarketQuote? {
        val start = System.currentTimeMillis()
        totalRequests.incrementAndGet()
        val sym = if (instrument.isIndex) ExchangeInstrumentMaster.toExchangeUnderlying(instrument.symbol) else instrument.symbol
        val ex = ExchangeInstrumentMaster.toExchange(instrument.symbol, instrument.exchange)
        val url = "${cfg.restBaseUrl}/api/v1/quote?symbol=${URLEncoder.encode(sym, "UTF-8")}&exchange=${ex.name}&interval=${timeframe.apiInterval}"
        return try {
            val req = Request.Builder().url(url).applyProviderAuthHeaders(cfg).get().build()
            httpClient.newCall(req).execute().use { resp ->
                lastLatencyMs.set(System.currentTimeMillis() - start)
                resp.header("X-RateLimit-Remaining")?.let { rateLimitRemainingRef.set(it) }
                val body = resp.body?.string().orEmpty()
                when {
                    resp.code == 401 || resp.code == 403 -> {
                        failedRequests.incrementAndGet()
                        val msg = extractJsonMessage(body) ?: "Provider Token Rejected (HTTP ${resp.code})"
                        lastErrorRef.set("AUTHENTICATION_FAILED (HTTP ${resp.code}): $msg")
                        null
                    }
                    resp.code == 429 -> {
                        failedRequests.incrementAndGet()
                        rateLimitCooldownUntilMs.set(System.currentTimeMillis() + 30_000L)
                        lastErrorRef.set("${cfg.provider.displayName} HTTP 429 Rate Limited")
                        null
                    }
                    !resp.isSuccessful || body.isBlank() -> {
                        failedRequests.incrementAndGet()
                        lastErrorRef.set("${cfg.provider.displayName} HTTP ${resp.code}")
                        null
                    }
                    else -> {
                        val json = JSONObject(body)
                        val ltp = json.optDouble("ltp", Double.NaN).takeIf { !it.isNaN() }
                        val prevClose = json.optDouble("previousClose", Double.NaN).takeIf { !it.isNaN() }
                        val chgPct = if (ltp != null && prevClose != null && prevClose > 0) {
                            ((ltp - prevClose) / prevClose) * 100.0
                        } else null
                        val ts = json.optLong("timestampEpochSec", System.currentTimeMillis() / 1000L)
                        val candles = fetchAuthorizedHistoricalCandles(cfg, sym, ex.name, timeframe)
                        providerReachableRef.set(true)
                        lastUpdatedIstRef.set(nowIst)
                        lastErrorRef.set(null)
                        MarketQuote(
                            instrument = instrument,
                            lastPrice = ltp,
                            open = json.optDouble("open", Double.NaN).takeIf { !it.isNaN() },
                            high = json.optDouble("high", Double.NaN).takeIf { !it.isNaN() },
                            low = json.optDouble("low", Double.NaN).takeIf { !it.isNaN() },
                            previousClose = prevClose,
                            volume = json.optLong("volume", 0L),
                            changePercent = chgPct?.let { (it * 100.0).roundToInt() / 100.0 },
                            exchangeTimestampEpochSec = ts,
                            exchangeTimestampIst = IndianMarketClock.formatIstShort(ts * 1000L),
                            fetchedAtIst = nowIst,
                            freshness = if (ltp != null) DataFreshness.REAL_TIME else DataFreshness.UNAVAILABLE,
                            sourceLabel = "${cfg.provider.displayName} (${ex.name})",
                            candles = candles
                        )
                    }
                }
            }
        } catch (e: Exception) {
            failedRequests.incrementAndGet()
            lastErrorRef.set("${cfg.provider.displayName} error: ${e.message}")
            null
        }
    }

    private fun fetchAuthorizedHistoricalCandles(
        cfg: IndependentProviderConfig,
        symbol: String,
        exchange: String,
        timeframe: Timeframe
    ): List<OhlcCandle> {
        val nowMs = System.currentTimeMillis()
        val lookbackDays = if (timeframe.isIntraday) 7L else 180L
        val startMs = nowMs - lookbackDays * 86_400_000L
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        val intervalMinutes = when (timeframe) {
            Timeframe.M1 -> 1
            Timeframe.M3, Timeframe.M5 -> 5
            Timeframe.M15 -> 15
            Timeframe.M30 -> 30
            Timeframe.H1, Timeframe.H4 -> 60
            Timeframe.DAILY, Timeframe.WEEKLY -> 1440
        }
        val url = "${cfg.restBaseUrl}/api/v1/historical/candles?symbol=${URLEncoder.encode(symbol, "UTF-8")}" +
            "&exchange=$exchange" +
            "&start_time=${URLEncoder.encode(fmt.format(startMs), "UTF-8")}" +
            "&end_time=${URLEncoder.encode(fmt.format(nowMs), "UTF-8")}" +
            "&interval_in_minutes=$intervalMinutes"
        return runCatching {
            val req = Request.Builder().url(url).applyProviderAuthHeaders(cfg).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("candles") ?: return@use emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val c = arr.optJSONObject(i) ?: continue
                        val close = c.optDouble("close", Double.NaN)
                        if (!close.isNaN() && close > 0.0) {
                            add(
                                OhlcCandle(
                                    timestampEpochSec = c.optLong("timestampEpochSec", 0L),
                                    open = c.optDouble("open", close),
                                    high = c.optDouble("high", close),
                                    low = c.optDouble("low", close),
                                    close = close,
                                    volume = c.optLong("volume", 0L)
                                )
                            )
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun getCachedPublicQuote(symbol: String): MarketQuote? {
        if (configRef.get().provider.supportsLiveWebSocket) return null
        val entry = recentPublicQuotes[symbol] ?: return null
        return if (System.currentTimeMillis() - entry.first <= PUBLIC_QUOTE_CACHE_TTL_MS) {
            entry.second
        } else {
            null
        }
    }

    private fun fetchFromPublicDelayedFeed(
        instrument: Instrument,
        timeframe: Timeframe,
        nowIst: String
    ): MarketQuote {
        val start = System.currentTimeMillis()
        totalRequests.incrementAndGet()
        val encodedTicker = URLEncoder.encode(instrument.feedTicker, "UTF-8")
        val hosts = listOf("query1.finance.yahoo.com", "query2.finance.yahoo.com")
        var lastFailureMsg = "Network unavailable"
        var sawHttp404 = false

        for (host in hosts) {
            val url = "https://$host/v8/finance/chart/$encodedTicker?interval=${timeframe.apiInterval}&range=${timeframe.apiRange}"
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", PUBLIC_BROWSER_UA)
                    .header("Accept", "application/json")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    lastLatencyMs.set(System.currentTimeMillis() - start)
                    if (response.code == 429) {
                        rateLimitCooldownUntilMs.set(System.currentTimeMillis() + 30_000L)
                        lastFailureMsg = "Public feed rate limit (HTTP 429). Retrying automatically."
                        lastErrorRef.set(lastFailureMsg)
                        failedRequests.incrementAndGet()
                        return unavailableQuote(instrument, nowIst, lastFailureMsg)
                    }
                    if (response.code == 404 || response.code == 422) {
                        sawHttp404 = true
                        lastFailureMsg = "Ticker unavailable on public feed (HTTP ${response.code})"
                        return@use
                    }
                    if (!response.isSuccessful) {
                        lastFailureMsg = "Feed HTTP ${response.code}"
                        return@use
                    }

                    val body = response.body?.string()
                    if (body.isNullOrBlank()) {
                        lastFailureMsg = "Empty response from market feed."
                        return@use
                    }

                    val parsed = parseYahooChartResponse(instrument, body, nowIst)
                    if (parsed.lastPrice != null) {
                        recentPublicQuotes[instrument.symbol] = System.currentTimeMillis() to parsed
                        lastUpdatedIstRef.set(nowIst)
                        providerReachableRef.set(true)
                        if (lastErrorRef.get()?.contains("429") != true) {
                            lastErrorRef.set(null)
                        }
                        return parsed
                    }
                    lastFailureMsg = parsed.errorMessage ?: "No price returned."
                }
            } catch (e: Exception) {
                lastLatencyMs.set(System.currentTimeMillis() - start)
                lastFailureMsg = e.localizedMessage ?: "Network unavailable"
            }
            if (sawHttp404) break
        }

        failedRequests.incrementAndGet()
        if (!sawHttp404) {
            lastErrorRef.set(lastFailureMsg)
        }
        return unavailableQuote(instrument, nowIst, lastFailureMsg)
    }

    internal fun parseYahooChartResponse(
        instrument: Instrument,
        jsonBody: String,
        fetchedAtIst: String
    ): MarketQuote {
        val root = JSONObject(jsonBody)
        val chart = root.optJSONObject("chart")
        val resultArr = chart?.optJSONArray("result")
        if (resultArr == null || resultArr.length() == 0) {
            return unavailableQuote(instrument, fetchedAtIst, "No exchange chart result returned.")
        }

        val result = resultArr.getJSONObject(0)
        val meta = result.optJSONObject("meta") ?: JSONObject()
        val timestamps = result.optJSONArray("timestamp")
        val indicators = result.optJSONObject("indicators")
        val quoteArr = indicators?.optJSONArray("quote")
        val quoteObj = quoteArr?.optJSONObject(0)

        val opens = quoteObj?.optJSONArray("open")
        val highs = quoteObj?.optJSONArray("high")
        val lows = quoteObj?.optJSONArray("low")
        val closes = quoteObj?.optJSONArray("close")
        val volumes = quoteObj?.optJSONArray("volume")

        val candles = mutableListOf<OhlcCandle>()
        if (timestamps != null && opens != null && highs != null && lows != null && closes != null) {
            for (i in 0 until timestamps.length()) {
                val o = opens.optDouble(i, Double.NaN)
                val h = highs.optDouble(i, Double.NaN)
                val l = lows.optDouble(i, Double.NaN)
                val c = closes.optDouble(i, Double.NaN)
                if (!o.isNaN() && !h.isNaN() && !l.isNaN() && !c.isNaN() && c > 0.0) {
                    val v = volumes?.optLong(i, 0L) ?: 0L
                    candles.add(
                        OhlcCandle(
                            timestampEpochSec = timestamps.getLong(i),
                            open = o,
                            high = h,
                            low = l,
                            close = c,
                            volume = v
                        )
                    )
                }
            }
        }

        val lastCandle = candles.lastOrNull()
        val ltp = meta.optDouble("regularMarketPrice", Double.NaN)
            .takeIf { !it.isNaN() && it > 0 } ?: lastCandle?.close
        val prevClose = meta.optDouble("chartPreviousClose", Double.NaN)
            .takeIf { !it.isNaN() && it > 0 }
            ?: meta.optDouble("previousClose", Double.NaN).takeIf { !it.isNaN() && it > 0 }
            ?: candles.firstOrNull()?.open

        val dayOpen = meta.optDouble("regularMarketOpen", Double.NaN)
            .takeIf { !it.isNaN() } ?: candles.firstOrNull()?.open
        val dayHigh = meta.optDouble("regularMarketDayHigh", Double.NaN)
            .takeIf { !it.isNaN() } ?: candles.maxOfOrNull { it.high }
        val dayLow = meta.optDouble("regularMarketDayLow", Double.NaN)
            .takeIf { !it.isNaN() } ?: candles.minOfOrNull { it.low }
        val regVol = meta.optLong("regularMarketVolume", -1L)
            .takeIf { it >= 0 } ?: candles.sumOf { it.volume }

        val chgPct = if (ltp != null && prevClose != null && prevClose > 0) {
            (((ltp - prevClose) / prevClose) * 100.0 * 100.0).roundToInt() / 100.0
        } else null

        val exchEpoch = meta.optLong("regularMarketTime", 0L).takeIf { it > 0 }
            ?: lastCandle?.timestampEpochSec
        val exchIst = if (exchEpoch != null) {
            IndianMarketClock.formatIstShort(exchEpoch * 1000L)
        } else fetchedAtIst

        return MarketQuote(
            instrument = instrument,
            lastPrice = ltp,
            open = dayOpen,
            high = dayHigh,
            low = dayLow,
            previousClose = prevClose,
            volume = regVol,
            changePercent = chgPct,
            exchangeTimestampEpochSec = exchEpoch,
            exchangeTimestampIst = exchIst,
            fetchedAtIst = fetchedAtIst,
            freshness = if (ltp != null) DataFreshness.DELAYED else DataFreshness.UNAVAILABLE,
            sourceLabel = "Public Delayed Exchange Feed (${instrument.exchange.name})",
            candles = candles
        )
    }

    private fun extractJsonMessage(body: String): String? =
        runCatching { JSONObject(body).optString("message").ifBlank { null } }.getOrNull()

    private fun estimateYearsToExpiry(expiryStr: String): Double {
        val isoPattern = Regex("""\d{4}-\d{2}-\d{2}""").find(expiryStr)?.value
        if (isoPattern != null) {
            val ms = runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("Asia/Kolkata")
                }.parse(isoPattern)?.time
            }.getOrNull()
            if (ms != null) {
                val diffDays = max(0.5, (ms - System.currentTimeMillis()) / 86_400_000.0)
                return (diffDays / 365.0).coerceIn(1.0 / 365.0, 1.0)
            }
        }
        return 7.0 / 365.0
    }

    private fun unavailableQuote(instrument: Instrument, nowIst: String, error: String): MarketQuote {
        val provider = configRef.get().provider
        return MarketQuote(
            instrument = instrument,
            lastPrice = null,
            open = null,
            high = null,
            low = null,
            previousClose = null,
            volume = null,
            changePercent = null,
            exchangeTimestampEpochSec = null,
            exchangeTimestampIst = "Unavailable",
            fetchedAtIst = nowIst,
            freshness = DataFreshness.UNAVAILABLE,
            sourceLabel = "${provider.displayName} ($error)",
            candles = emptyList(),
            errorMessage = error
        )
    }
}

/**
 * Deterministic Black-Scholes Greeks estimator used ONLY when provider returns verified LTP + IV > 0
 * without provider-supplied Greeks. Outputs are always labeled [GreeksSource.CALCULATED_ESTIMATE].
 */
internal object BlackScholesGreeksEstimator {
    data class Greeks(val delta: Double, val gamma: Double, val theta: Double, val vega: Double, val rho: Double)

    fun estimate(
        spot: Double,
        strike: Double,
        timeYears: Double,
        ivPercent: Double,
        isCall: Boolean,
        riskFreeRate: Double = 0.07
    ): Greeks {
        val s = max(1.0, spot)
        val k = max(1.0, strike)
        val t = max(1.0 / 365.0, timeYears)
        val sigma = max(0.01, ivPercent / 100.0)
        val sqrtT = sqrt(t)
        val d1 = (ln(s / k) + (riskFreeRate + 0.5 * sigma * sigma) * t) / (sigma * sqrtT)
        val d2 = d1 - sigma * sqrtT

        val nd1 = normCdf(d1)
        val nd2 = normCdf(d2)
        val pdfD1 = exp(-0.5 * d1 * d1) / sqrt(2.0 * PI)
        val expRt = exp(-riskFreeRate * t)

        val delta = if (isCall) nd1 else nd1 - 1.0
        val gamma = pdfD1 / (s * sigma * sqrtT)
        val vega = (s * pdfD1 * sqrtT) / 100.0
        val thetaAnnual = if (isCall) {
            -(s * pdfD1 * sigma) / (2.0 * sqrtT) - riskFreeRate * k * expRt * nd2
        } else {
            -(s * pdfD1 * sigma) / (2.0 * sqrtT) + riskFreeRate * k * expRt * normCdf(-d2)
        }
        val thetaDaily = thetaAnnual / 365.0
        val rho = if (isCall) {
            (k * t * expRt * nd2) / 100.0
        } else {
            -(k * t * expRt * normCdf(-d2)) / 100.0
        }

        return Greeks(
            delta = round4(delta),
            gamma = round4(gamma),
            theta = round2(thetaDaily),
            vega = round2(vega),
            rho = round4(rho)
        )
    }

    private fun normCdf(x: Double): Double {
        val a1 = 0.254829592
        val a2 = -0.284496736
        val a3 = 1.421413741
        val a4 = -1.453152027
        val a5 = 1.061405429
        val p = 0.3275911
        val sign = if (x < 0) -1.0 else 1.0
        val absX = abs(x) / sqrt(2.0)
        val t = 1.0 / (1.0 + p * absX)
        val y = 1.0 - (((((a5 * t + a4) * t) + a3) * t + a2) * t + a1) * t * exp(-absX * absX)
        return 0.5 * (1.0 + sign * y)
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    private fun round4(v: Double): Double = (v * 10_000.0).roundToInt() / 10_000.0
}
