package com.example.data.market

import com.example.BuildConfig
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.FuturesContract
import com.example.domain.model.GreeksSource
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.Instrument
import com.example.domain.model.MarketQuote
import com.example.domain.model.NewsEventItem
import com.example.domain.model.NewsEventRiskLevel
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
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * DhanHQ API V2 Market-Data Provider Configuration.
 * Supports:
 * 1) Official DhanHQ API V2 (`https://api.dhan.co/v2` & `wss://api-feed.dhan.co`) with Owner-encrypted Client ID + Access Token.
 * 2) Owner's Secure Server-Side Dhan Backend Relay (`backendRestUrl` / `backendWsUrl`) keeping Dhan secrets exclusively server-side.
 */
data class IndependentProviderConfig(
    val providerId: String = IndependentMarketProvider.DEFAULT_PRIMARY.id,
    val restBaseUrl: String = IndependentMarketProvider.DHAN_HQ_LIVE.defaultRestBaseUrl,
    val webSocketUrl: String = IndependentMarketProvider.DHAN_HQ_LIVE.defaultWebSocketUrl,
    val apiKey: String = "",
    val accessToken: String = "",
    val clientId: String = "",
    val backendRestUrl: String = "",
    val backendWsUrl: String = ""
) {
    val provider: IndependentMarketProvider
        get() = IndependentMarketProvider.fromId(providerId)

    val usesSecureBackend: Boolean
        get() = backendRestUrl.trim().startsWith("https://", ignoreCase = true) ||
            backendWsUrl.trim().startsWith("wss://", ignoreCase = true) ||
            provider == IndependentMarketProvider.DHAN_SECURE_BACKEND

    val effectiveRestBaseUrl: String
        get() = when {
            backendRestUrl.trim().startsWith("https://", ignoreCase = true) -> backendRestUrl.trim().trimEnd('/')
            restBaseUrl.trim().startsWith("https://", ignoreCase = true) -> restBaseUrl.trim().trimEnd('/')
            else -> IndependentMarketProvider.DHAN_HQ_LIVE.defaultRestBaseUrl
        }

    val effectiveWebSocketUrl: String
        get() = when {
            backendWsUrl.trim().startsWith("wss://", ignoreCase = true) -> backendWsUrl.trim()
            webSocketUrl.trim().startsWith("wss://", ignoreCase = true) -> webSocketUrl.trim()
            else -> IndependentMarketProvider.DHAN_HQ_LIVE.defaultWebSocketUrl
        }

    val hasValidRestEndpoint: Boolean
        get() = effectiveRestBaseUrl.startsWith("https://", ignoreCase = true)

    val hasValidWebSocketEndpoint: Boolean
        get() = effectiveWebSocketUrl.startsWith("wss://", ignoreCase = true)

    val hasCredentials: Boolean
        get() = (clientId.trim().isNotEmpty() && accessToken.trim().isNotEmpty()) || usesSecureBackend

    val isReadyForLiveStreaming: Boolean
        get() = (hasValidRestEndpoint || hasValidWebSocketEndpoint) && hasCredentials
}

data class ProviderConnectionTestResult(
    val ok: Boolean,
    val code: String,
    val message: String,
    val latencyMs: Long = 0L,
    val authenticated: Boolean = false,
    val webSocketConfigured: Boolean = false,
    val instrumentCount: Int = 0,
    val subscriptionPermissions: String = "Dhan Data API not verified",
    val tokenValidityStatus: String = "Not verified",
    val hasActiveDataApiSubscription: Boolean = false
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
        val isCustomBackend = baseUrl.startsWith("https://", ignoreCase = true) &&
            !baseUrl.contains("api.dhan.co", ignoreCase = true)
        updateProviderConfig(
            IndependentProviderConfig(
                providerId = if (isCustomBackend) IndependentMarketProvider.DHAN_SECURE_BACKEND.id else IndependentMarketProvider.fromId(mode).id,
                restBaseUrl = if (isCustomBackend) IndependentMarketProvider.DHAN_HQ_LIVE.defaultRestBaseUrl else baseUrl,
                backendRestUrl = if (isCustomBackend) baseUrl else ""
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
    fun getReconnectionHistory(): List<String> = emptyList()
    fun getLastProfileVerification(): DhanProfileVerification? = null
    fun isConnectionConfigured(): Boolean = false
}

/**
 * DhanHQ API V2 Exclusive Indian Market Data Provider.
 *
 * Non-negotiable production rules:
 * - DhanHQ API V2 (`https://api.dhan.co/v2` + `wss://api-feed.dhan.co`) or Owner's secure Dhan backend relay ONLY.
 * - Zero Groww, Upstox, Kite, TrueData, or offline/public delayed demo market data fallbacks.
 * - Never fabricates live prices, never labels delayed/cached data as LIVE, never places or executes orders.
 * - Explicitly distinguishes Trading API from Dhan Data API subscription.
 */
class HybridIndianMarketDataProvider(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build(),
    val instrumentMasterRepository: InstrumentMasterRepository = InstrumentMasterRepository(httpClient),
    val dhanMarketDataService: DhanMarketDataService = DhanMarketDataService(httpClient, instrumentMasterRepository),
    val optionChainRepository: OptionChainRepository = OptionChainRepository(dhanMarketDataService, instrumentMasterRepository),
    val trueDataFutureAdapter: TrueDataFutureAdapter = TrueDataFutureAdapter(),
    internal val webSocketClient: IndependentMarketWebSocketClient = IndependentMarketWebSocketClient(
        instrumentMasterRepository = instrumentMasterRepository
    )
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
    private val lastUpdatedIstRef = AtomicReference("No market data received yet")
    private val lastDiagnosticIstRef = AtomicReference("Not checked yet")
    private val providerReachableRef = AtomicReference<Boolean?>(null)
    private val subscriptionPermissionsRef = AtomicReference("Dhan Data API not verified")
    private val tokenValidityRef = AtomicReference("Not verified")
    private val restApiHealthRef = AtomicReference("Not checked")
    private val lastExchangeTsSecRef = AtomicReference<Long?>(null)
    private val lastSuccessfulReceiptMsRef = AtomicReference<Long?>(null)
    private val lastProfileVerificationRef = AtomicReference<DhanProfileVerification?>(null)
    private val batchSemaphore = Semaphore(4)

    companion object {
        private const val RATE_LIMIT_COOLDOWN_MS = 30_000L

        /**
         * Merges a verified incoming Dhan WebSocket update into an existing [MarketQuote] without fabricating candles.
         */
        fun applyLiveTickToQuote(existing: MarketQuote, tick: LiveMarketTick): MarketQuote {
            val ltp = tick.ltp.takeIf { !it.isNaN() && !it.isInfinite() && it > 0.0 } ?: return existing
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
                errorMessage = null,
                averageTradedPrice = tick.averageTradedPrice ?: existing.averageTradedPrice,
                buyQuantity = tick.buyQuantity ?: existing.buyQuantity,
                sellQuantity = tick.sellQuantity ?: existing.sellQuantity,
                openInterest = tick.oi ?: existing.openInterest,
                bestBidPrice = tick.bid ?: existing.bestBidPrice,
                bestBidQty = tick.bidQty ?: existing.bestBidQty,
                bestAskPrice = tick.ask ?: existing.bestAskPrice,
                bestAskQty = tick.askQty ?: existing.bestAskQty,
                localReceiptEpochMs = tick.receivedAtEpochMs
            )
        }

        /**
         * Merges a verified incoming option-contract or underlying-spot update into an [OptionChainSnapshot],
         * dynamically recalculating PCR and Max Pain from updated OI values.
         */
        fun applyLiveTickToOptionChain(
            chain: OptionChainSnapshot,
            tick: LiveMarketTick
        ): OptionChainSnapshot {
            val tickIst = IndianMarketClock.formatIstShort(tick.exchangeTimestampEpochSec * 1000L)

            if (tick.optionType == OptionContractType.NONE &&
                tick.symbol.equals(chain.underlyingSymbol, ignoreCase = true)
            ) {
                return chain.copy(
                    spotPrice = tick.ltp,
                    exchangeTimestampEpochSec = tick.exchangeTimestampEpochSec,
                    timestampIst = tickIst
                )
            }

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
         * Deterministic Maximum Pain strike computation from verified OI values.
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
            restBaseUrl = config.restBaseUrl.trim().trimEnd('/').ifBlank { IndependentMarketProvider.DHAN_HQ_LIVE.defaultRestBaseUrl },
            webSocketUrl = config.webSocketUrl.trim().ifBlank { IndependentMarketProvider.DHAN_HQ_LIVE.defaultWebSocketUrl },
            apiKey = config.apiKey.trim(),
            accessToken = config.accessToken.trim(),
            clientId = config.clientId.trim(),
            backendRestUrl = config.backendRestUrl.trim().trimEnd('/'),
            backendWsUrl = config.backendWsUrl.trim()
        )
        val previous = configRef.getAndSet(normalized)
        if (previous != normalized) {
            lastErrorRef.set(null)
            rateLimitCooldownUntilMs.set(0L)
            providerReachableRef.set(null)
            lastProfileVerificationRef.set(null)
            totalRequests.set(0)
            failedRequests.set(0)
        }
    }

    private fun resolveRestBaseUrl(cfg: IndependentProviderConfig): String {
        if (cfg.backendRestUrl.startsWith("https://", ignoreCase = true)) return cfg.backendRestUrl
        val buildBackendRest = runCatching { BuildConfig.MARKET_DATA_BACKEND_REST_URL }.getOrDefault("").trim()
            .takeUnless { it.isBlank() || it == "MARKET_DATA_BACKEND_REST_URL_DEFAULT_VALUE" }
        if (!buildBackendRest.isNullOrBlank() && buildBackendRest.startsWith("https://", ignoreCase = true)) {
            return buildBackendRest.trimEnd('/')
        }
        if (cfg.restBaseUrl.startsWith("https://", ignoreCase = true)) return cfg.restBaseUrl
        val fromBuild = runCatching { BuildConfig.MARKET_DATA_REST_URL }.getOrDefault("").trim()
            .takeUnless { it.isBlank() || it == "MARKET_DATA_REST_URL_DEFAULT_VALUE" }
        return (fromBuild ?: DhanMarketDataService.OFFICIAL_DHAN_REST_URL).trimEnd('/')
    }

    private fun resolveWebSocketUrl(cfg: IndependentProviderConfig): String {
        if (cfg.backendWsUrl.startsWith("wss://", ignoreCase = true)) return cfg.backendWsUrl
        val buildBackendWs = runCatching { BuildConfig.MARKET_DATA_BACKEND_WS_URL }.getOrDefault("").trim()
            .takeUnless { it.isBlank() || it == "MARKET_DATA_BACKEND_WS_URL_DEFAULT_VALUE" }
        if (!buildBackendWs.isNullOrBlank() && buildBackendWs.startsWith("wss://", ignoreCase = true)) {
            return buildBackendWs
        }
        if (cfg.webSocketUrl.startsWith("wss://", ignoreCase = true)) return cfg.webSocketUrl
        val fromBuild = runCatching { BuildConfig.MARKET_DATA_WS_URL }.getOrDefault("").trim()
            .takeUnless { it.isBlank() || it == "MARKET_DATA_WS_URL_DEFAULT_VALUE" }
        return fromBuild ?: DhanWebSocketManager.OFFICIAL_DHAN_WSS_URL
    }

    private fun resolveClientId(cfg: IndependentProviderConfig): String {
        if (cfg.clientId.isNotBlank()) return cfg.clientId
        return runCatching { BuildConfig.MARKET_DATA_CLIENT_ID }.getOrDefault("").trim()
            .takeUnless { it == "MARKET_DATA_CLIENT_ID_DEFAULT_VALUE" }.orEmpty()
    }

    private fun resolveAccessToken(cfg: IndependentProviderConfig): String {
        if (cfg.accessToken.isNotBlank()) return cfg.accessToken
        return runCatching { BuildConfig.MARKET_DATA_ACCESS_TOKEN }.getOrDefault("").trim()
            .takeUnless { it == "MARKET_DATA_ACCESS_TOKEN_DEFAULT_VALUE" }.orEmpty()
    }

    override fun isConnectionConfigured(): Boolean {
        val cfg = configRef.get()
        if (cfg.provider == IndependentMarketProvider.FREE_MODE) return false
        if (cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE) {
            return trueDataFutureAdapter.verifyEligibility(cfg).canActivateLiveMode
        }
        val restUrl = resolveRestBaseUrl(cfg)
        val wsUrl = resolveWebSocketUrl(cfg)
        val isBackend = !DhanMarketDataService.isOfficialDhanRestHost(restUrl) && restUrl.startsWith("https://", ignoreCase = true)
        val isBackendWs = !DhanWebSocketManager.isOfficialDhanWsHost(wsUrl) && wsUrl.startsWith("wss://", ignoreCase = true)
        if (isBackend || isBackendWs) return true
        return resolveClientId(cfg).isNotBlank() && resolveAccessToken(cfg).isNotBlank()
    }

    override fun startLiveStream(symbols: Set<String>) {
        val cfg = configRef.get()
        if (!isConnectionConfigured()) {
            webSocketClient.disconnect("Connection not configured")
            return
        }
        val wsUrl = resolveWebSocketUrl(cfg)
        val token = resolveAccessToken(cfg)
        val clientId = resolveClientId(cfg)
        webSocketClient.connect(
            config = WebSocketFeedConfig(
                providerId = cfg.providerId,
                webSocketUrl = wsUrl,
                accessToken = token,
                clientId = clientId
            ),
            symbols = symbols
        )
    }

    override fun stopLiveStream() {
        webSocketClient.disconnect("Stopped by Owner")
    }

    override fun getCachedInstrumentMaster(): List<ExchangeInstrumentRecord> =
        instrumentMasterRepository.getCachedRecords()

    override fun getInstrumentMasterBreakdown(): InstrumentMasterBreakdown =
        instrumentMasterRepository.getBreakdown()

    override fun getReconnectAttemptCount(): Int =
        max(reconnectAttempts.get(), webSocketClient.metrics.value.reconnectAttemptCount)

    override fun getReconnectionHistory(): List<String> =
        webSocketClient.getReconnectionHistory()

    override fun getLastProfileVerification(): DhanProfileVerification? =
        lastProfileVerificationRef.get()

    override suspend fun reconnectFeed() {
        val attempt = reconnectAttempts.incrementAndGet()
        val backoffMs = DhanWebSocketManager.computeBackoffSeconds(attempt) * 1000L
        delay(min(backoffMs, 4_000L))
        rateLimitCooldownUntilMs.set(0L)
        lastErrorRef.set(null)
        if (isConnectionConfigured()) {
            webSocketClient.triggerReconnect()
            IndianMarketCatalog.findBySymbol("NIFTY50")?.let { nifty ->
                fetchQuote(nifty, Timeframe.M15)
            }
        }
    }

    private fun isRateLimitedNow(): Boolean = System.currentTimeMillis() < rateLimitCooldownUntilMs.get()

    override suspend fun testProviderConnection(isNetworkOnline: Boolean): ProviderConnectionTestResult =
        withContext(Dispatchers.IO) {
            val diagIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            lastDiagnosticIstRef.set(diagIst)

            if (!isNetworkOnline) {
                providerReachableRef.set(false)
                restApiHealthRef.set("OFFLINE (No Internet)")
                lastErrorRef.set("OFFLINE: No active internet connection.")
                return@withContext ProviderConnectionTestResult(
                    ok = false,
                    code = "OFFLINE",
                    message = "Device is offline. Restore internet connectivity and retry."
                )
            }

            val cfg = configRef.get()
            if (cfg.provider == IndependentMarketProvider.FREE_MODE) {
                providerReachableRef.set(true)
                restApiHealthRef.set("FREE MODE READY")
                tokenValidityRef.set("No API key required (Free Mode)")
                subscriptionPermissionsRef.set("Free Mode: TradingView Widgets + Manual/CSV/Historical Analysis")
                lastErrorRef.set(null)
                return@withContext ProviderConnectionTestResult(
                    ok = true,
                    code = "FREE_MODE_READY",
                    message = "FREE MODE ACTIVE: Official TradingView visualization widgets, Manual Market Snapshot, OHLCV CSV, Option Chain CSV, and 5-Min Historical Backtester are ready with zero broker API keys required.",
                    latencyMs = 1L,
                    authenticated = true,
                    webSocketConfigured = false,
                    instrumentCount = instrumentMasterRepository.getCachedRecords().size,
                    subscriptionPermissions = "Free Mode (Visualization + Manual/CSV/Historical)",
                    tokenValidityStatus = "Not Required in Free Mode",
                    hasActiveDataApiSubscription = false
                )
            }

            if (cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE) {
                val verification = trueDataFutureAdapter.verifyEligibility(cfg)
                providerReachableRef.set(null)
                restApiHealthRef.set("TRUEDATA ADAPTER STANDBY")
                tokenValidityRef.set(if (verification.credentialsPresent) "Credentials Stored (Unverified)" else "Not configured")
                subscriptionPermissionsRef.set("TrueData API subscription not verified")
                lastErrorRef.set(verification.statusMessage)
                return@withContext ProviderConnectionTestResult(
                    ok = verification.canActivateLiveMode,
                    code = if (verification.canActivateLiveMode) "TRUEDATA_VERIFIED" else "TRUEDATA_SUBSCRIPTION_REQUIRED",
                    message = verification.statusMessage,
                    latencyMs = 1L,
                    authenticated = verification.canActivateLiveMode,
                    webSocketConfigured = cfg.webSocketUrl.startsWith("wss://", ignoreCase = true),
                    instrumentCount = instrumentMasterRepository.getCachedRecords().size,
                    subscriptionPermissions = if (verification.subscriptionActive) "Active TrueData API" else "TrueData Market Data API Required",
                    tokenValidityStatus = if (verification.credentialsPresent) "Awaiting Verification" else "Not Configured",
                    hasActiveDataApiSubscription = verification.subscriptionActive
                )
            }

            val effectiveRest = resolveRestBaseUrl(cfg)
            val effectiveWs = resolveWebSocketUrl(cfg)
            val clientId = resolveClientId(cfg)
            val accessToken = resolveAccessToken(cfg)
            val hasWs = effectiveWs.startsWith("wss://", ignoreCase = true)

            if (!isConnectionConfigured()) {
                providerReachableRef.set(null)
                restApiHealthRef.set("CONNECTION NOT CONFIGURED")
                tokenValidityRef.set("Not configured")
                subscriptionPermissionsRef.set("Dhan Data API credentials / secure backend required")
                lastErrorRef.set("CONNECTION NOT CONFIGURED: Configure Dhan Client ID & Access Token (or secure Dhan HTTPS backend) in Owner Control Centre.")
                return@withContext ProviderConnectionTestResult(
                    ok = false,
                    code = "CONNECTION_NOT_CONFIGURED",
                    message = "CONNECTION NOT CONFIGURED: Configure DhanHQ Data API credentials or your secure Dhan backend relay in Owner Control Centre.",
                    webSocketConfigured = hasWs,
                    subscriptionPermissions = "Not Configured",
                    tokenValidityStatus = "Not Configured"
                )
            }

            val profile = dhanMarketDataService.verifyProfileAndSubscription(
                restBaseUrl = effectiveRest,
                clientId = clientId,
                accessToken = accessToken
            )
            lastProfileVerificationRef.set(profile)
            lastLatencyMs.set(profile.latencyMs)
            tokenValidityRef.set(profile.tokenValidity)
            subscriptionPermissionsRef.set(profile.dataPlanStatus)

            when (profile.authState) {
                DhanAuthState.AUTHENTICATED_DATA_ACTIVE -> {
                    providerReachableRef.set(true)
                    restApiHealthRef.set("HEALTHY (${profile.latencyMs}ms)")
                    lastErrorRef.set(null)
                }
                DhanAuthState.AUTHENTICATED_DATA_PLAN_INACTIVE -> {
                    providerReachableRef.set(true)
                    restApiHealthRef.set("DATA API PLAN INACTIVE")
                    lastErrorRef.set(profile.message)
                }
                DhanAuthState.TOKEN_EXPIRED -> {
                    providerReachableRef.set(true)
                    restApiHealthRef.set("TOKEN EXPIRED")
                    lastErrorRef.set("TOKEN_EXPIRED: ${profile.message}")
                }
                DhanAuthState.INVALID_TOKEN -> {
                    providerReachableRef.set(true)
                    restApiHealthRef.set("AUTH FAILED")
                    lastErrorRef.set("AUTHENTICATION_FAILED: ${profile.message}")
                }
                DhanAuthState.RATE_LIMITED -> {
                    providerReachableRef.set(true)
                    restApiHealthRef.set("RATE LIMITED (HTTP 429)")
                    rateLimitCooldownUntilMs.set(System.currentTimeMillis() + RATE_LIMIT_COOLDOWN_MS)
                    lastErrorRef.set(profile.message)
                }
                else -> {
                    providerReachableRef.set(false)
                    restApiHealthRef.set("UNREACHABLE")
                    lastErrorRef.set(profile.message)
                }
            }

            ProviderConnectionTestResult(
                ok = profile.ok,
                code = profile.code,
                message = profile.message,
                latencyMs = profile.latencyMs,
                authenticated = profile.authState == DhanAuthState.AUTHENTICATED_DATA_ACTIVE ||
                    profile.authState == DhanAuthState.AUTHENTICATED_DATA_PLAN_INACTIVE,
                webSocketConfigured = hasWs,
                instrumentCount = instrumentMasterRepository.getCachedRecords().size,
                subscriptionPermissions = profile.dataPlanStatus,
                tokenValidityStatus = profile.tokenValidity,
                hasActiveDataApiSubscription = profile.hasActiveDataApiSubscription
            )
        }

    override suspend fun fetchQuote(instrument: Instrument, timeframe: Timeframe): MarketQuote =
        withContext(Dispatchers.IO) {
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())

            if (isRateLimitedNow()) {
                return@withContext unavailableQuote(
                    instrument,
                    nowIst,
                    "DhanHQ rate limit cooldown active (HTTP 429). Backing off automatically."
                )
            }

            val cfg = configRef.get()
            if (cfg.provider == IndependentMarketProvider.FREE_MODE) {
                val imported = FreeModeMarketDataImporter.getValidatedQuote(instrument.symbol)
                if (imported?.payload != null && imported.canGenerateActionableSignal) {
                    lastUpdatedIstRef.set(nowIst)
                    lastErrorRef.set(null)
                    return@withContext imported.payload
                }
                return@withContext unavailableQuote(
                    instrument,
                    nowIst,
                    "FREE MODE: No manual snapshot or OHLCV CSV imported for ${instrument.symbol}. View TradingView live charts or import CSV/Manual data in Data Status."
                ).copy(sourceLabel = "Free Mode (Awaiting Manual/CSV Import)")
            }

            if (cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE) {
                val td = trueDataFutureAdapter.fetchValidatedQuote(instrument, timeframe, cfg)
                return@withContext unavailableQuote(instrument, nowIst, td.validationReason)
                    .copy(sourceLabel = "TrueData Future Adapter (Unverified)")
            }

            if (!isConnectionConfigured()) {
                return@withContext unavailableQuote(
                    instrument,
                    nowIst,
                    "CONNECTION NOT CONFIGURED: Configure DhanHQ Data API credentials or secure Dhan backend in Owner Control Centre."
                )
            }

            val effectiveRest = resolveRestBaseUrl(cfg)
            val clientId = resolveClientId(cfg)
            val accessToken = resolveAccessToken(cfg)
            val start = System.currentTimeMillis()
            totalRequests.incrementAndGet()

            val (quote, err) = dhanMarketDataService.fetchMarketQuote(
                restBaseUrl = effectiveRest,
                clientId = clientId,
                accessToken = accessToken,
                instrument = instrument,
                nowIst = nowIst
            )
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            lastLatencyMs.set(latency)

            if (quote == null) {
                failedRequests.incrementAndGet()
                val errMsg = err ?: "DhanHQ quote unavailable for ${instrument.symbol}."
                if (errMsg.contains("429") || errMsg.contains("RATE_LIMITED", ignoreCase = true)) {
                    rateLimitCooldownUntilMs.set(System.currentTimeMillis() + RATE_LIMIT_COOLDOWN_MS)
                }
                if (errMsg.contains("TOKEN_EXPIRED", ignoreCase = true) || errMsg.contains("401")) {
                    tokenValidityRef.set("EXPIRED / INVALID")
                    restApiHealthRef.set("TOKEN EXPIRED")
                } else if (errMsg.contains("403") || errMsg.contains("DATA_API_SUBSCRIPTION", ignoreCase = true)) {
                    subscriptionPermissionsRef.set("DATA API SUBSCRIPTION REQUIRED")
                    restApiHealthRef.set("DATA API REQUIRED")
                } else {
                    restApiHealthRef.set("ERROR")
                }
                lastErrorRef.set(errMsg)
                return@withContext unavailableQuote(instrument, nowIst, errMsg)
            }

            val candles = dhanMarketDataService.fetchCandles(
                restBaseUrl = effectiveRest,
                clientId = clientId,
                accessToken = accessToken,
                instrument = instrument,
                timeframe = timeframe
            )
            providerReachableRef.set(true)
            restApiHealthRef.set("HEALTHY (${latency}ms)")
            lastUpdatedIstRef.set(nowIst)
            lastSuccessfulReceiptMsRef.set(System.currentTimeMillis())
            quote.exchangeTimestampEpochSec?.let { lastExchangeTsSecRef.set(it) }
            lastErrorRef.set(null)

            quote.copy(candles = candles)
        }

    override suspend fun fetchBatchQuotes(
        instruments: List<Instrument>,
        timeframe: Timeframe
    ): List<MarketQuote> = coroutineScope {
        instruments.map { inst ->
            async {
                batchSemaphore.withPermit {
                    fetchQuote(inst, timeframe)
                }
            }
        }.awaitAll()
    }

    override suspend fun fetchOptionChain(symbol: String): OptionChainSnapshot =
        fetchOptionChain(symbol, null)

    override suspend fun fetchOptionChain(symbol: String, expiryDate: String?): OptionChainSnapshot =
        withContext(Dispatchers.IO) {
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            val cachedExpiries = instrumentMasterRepository.getAvailableExpiries(symbol)
            val verifiedLot = instrumentMasterRepository.getVerifiedLotSize(symbol)

            val cfg = configRef.get()
            if (cfg.provider == IndependentMarketProvider.FREE_MODE) {
                val importedChain = FreeModeMarketDataImporter.getValidatedOptionChain(symbol)
                if (importedChain?.payload != null && importedChain.canGenerateActionableSignal) {
                    lastUpdatedIstRef.set(nowIst)
                    lastErrorRef.set(null)
                    return@withContext importedChain.payload
                }
                return@withContext unavailableOptionChain(
                    symbol = symbol,
                    expiryDate = expiryDate ?: cachedExpiries.firstOrNull() ?: "Upload Option Chain CSV",
                    nowIst = nowIst,
                    reason = "FREE MODE: Upload a validated Option Chain CSV in Data Status or Option Chain screen for $symbol analysis (never fabricated).",
                    lotSize = verifiedLot,
                    expiries = cachedExpiries
                )
            }

            if (cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE) {
                val td = trueDataFutureAdapter.fetchValidatedOptionChain(symbol, expiryDate, cfg)
                return@withContext unavailableOptionChain(
                    symbol = symbol,
                    expiryDate = expiryDate ?: cachedExpiries.firstOrNull() ?: "UNAVAILABLE",
                    nowIst = nowIst,
                    reason = td.validationReason,
                    lotSize = verifiedLot,
                    expiries = cachedExpiries
                )
            }

            if (!isConnectionConfigured()) {
                return@withContext unavailableOptionChain(
                    symbol = symbol,
                    expiryDate = expiryDate ?: cachedExpiries.firstOrNull() ?: "UNAVAILABLE",
                    nowIst = nowIst,
                    reason = "CONNECTION NOT CONFIGURED: Configure DhanHQ Data API credentials or secure Dhan backend.",
                    lotSize = verifiedLot,
                    expiries = cachedExpiries
                )
            }

            if (isRateLimitedNow()) {
                return@withContext unavailableOptionChain(
                    symbol = symbol,
                    expiryDate = expiryDate ?: cachedExpiries.firstOrNull() ?: "UNAVAILABLE",
                    nowIst = nowIst,
                    reason = "DhanHQ rate limit cooldown active (HTTP 429).",
                    lotSize = verifiedLot,
                    expiries = cachedExpiries
                )
            }

            val effectiveRest = resolveRestBaseUrl(cfg)
            val clientId = resolveClientId(cfg)
            val accessToken = resolveAccessToken(cfg)
            val start = System.currentTimeMillis()
            totalRequests.incrementAndGet()

            val (snapshot, err) = optionChainRepository.fetchOptionChain(
                restBaseUrl = effectiveRest,
                clientId = clientId,
                accessToken = accessToken,
                symbol = symbol,
                expiryDate = expiryDate,
                fallbackSpot = null,
                nowIst = nowIst
            )
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            lastLatencyMs.set(latency)

            if (snapshot != null && snapshot.strikes.isNotEmpty()) {
                providerReachableRef.set(true)
                restApiHealthRef.set("HEALTHY (${latency}ms)")
                lastUpdatedIstRef.set(nowIst)
                lastSuccessfulReceiptMsRef.set(System.currentTimeMillis())
                snapshot.exchangeTimestampEpochSec?.let { lastExchangeTsSecRef.set(it) }
                lastErrorRef.set(null)
                return@withContext snapshot
            }

            failedRequests.incrementAndGet()
            val errMsg = err ?: "DhanHQ Option Chain unavailable for $symbol."
            if (errMsg.contains("429") || errMsg.contains("RATE_LIMITED", ignoreCase = true)) {
                rateLimitCooldownUntilMs.set(System.currentTimeMillis() + RATE_LIMIT_COOLDOWN_MS)
            }
            if (errMsg.contains("TOKEN_EXPIRED", ignoreCase = true) || errMsg.contains("401")) {
                tokenValidityRef.set("EXPIRED / INVALID")
            }
            lastErrorRef.set(errMsg)
            unavailableOptionChain(
                symbol = symbol,
                expiryDate = expiryDate ?: cachedExpiries.firstOrNull() ?: "UNAVAILABLE",
                nowIst = nowIst,
                reason = errMsg,
                lotSize = verifiedLot,
                expiries = cachedExpiries
            )
        }

    override suspend fun fetchFuturesContract(symbol: String): FuturesContract =
        withContext(Dispatchers.IO) {
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            val spotInst = IndianMarketCatalog.findBySymbol(symbol)
            val nearestFut = instrumentMasterRepository.resolveNearestFutures(symbol)
            val expiryLabel = nearestFut?.expiryDate ?: "UNAVAILABLE"

            val cfg = configRef.get()
            if (cfg.provider == IndependentMarketProvider.FREE_MODE) {
                return@withContext FuturesContract(
                    symbol = symbol,
                    expiryIst = expiryLabel,
                    contractPrice = null,
                    spotPrice = FreeModeMarketDataImporter.getValidatedQuote(symbol)?.payload?.lastPrice,
                    basis = null,
                    openInterest = null,
                    volume = null,
                    buildup = BuildupType.NEUTRAL,
                    freshness = DataFreshness.UNAVAILABLE,
                    timestampIst = nowIst,
                    statusMessage = "FREE MODE: Futures live chain requires an authorized Real-Time provider (TrueData or DhanHQ). Use TradingView widgets or CSV import in Free Mode.",
                    contractLotSize = nearestFut?.lotSize
                )
            }
            if (cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE) {
                val tdCheck = trueDataFutureAdapter.verifyEligibility(cfg)
                return@withContext FuturesContract(
                    symbol = symbol,
                    expiryIst = expiryLabel,
                    contractPrice = null,
                    spotPrice = null,
                    basis = null,
                    openInterest = null,
                    volume = null,
                    buildup = BuildupType.NEUTRAL,
                    freshness = DataFreshness.UNAVAILABLE,
                    timestampIst = nowIst,
                    statusMessage = tdCheck.statusMessage,
                    contractLotSize = nearestFut?.lotSize
                )
            }

            if (!isConnectionConfigured()) {
                return@withContext FuturesContract(
                    symbol = symbol,
                    expiryIst = expiryLabel,
                    contractPrice = null,
                    spotPrice = null,
                    basis = null,
                    openInterest = null,
                    volume = null,
                    buildup = BuildupType.NEUTRAL,
                    freshness = DataFreshness.UNAVAILABLE,
                    timestampIst = nowIst,
                    statusMessage = "CONNECTION NOT CONFIGURED: Configure DhanHQ Data API credentials for live Futures.",
                    contractLotSize = nearestFut?.lotSize
                )
            }

            if (nearestFut == null) {
                return@withContext FuturesContract(
                    symbol = symbol,
                    expiryIst = "UNAVAILABLE",
                    contractPrice = null,
                    spotPrice = null,
                    basis = null,
                    openInterest = null,
                    volume = null,
                    buildup = BuildupType.NEUTRAL,
                    freshness = DataFreshness.UNAVAILABLE,
                    timestampIst = nowIst,
                    statusMessage = "INSTRUMENT_MAPPING_FAILED: Run Refresh Instruments to load official Dhan Futures contracts for $symbol."
                )
            }

            val effectiveRest = resolveRestBaseUrl(cfg)
            val clientId = resolveClientId(cfg)
            val accessToken = resolveAccessToken(cfg)
            val futInstrument = Instrument(
                symbol = nearestFut.appSymbol,
                name = "$symbol Futures ($expiryLabel)",
                exchange = nearestFut.exchange,
                segment = spotInst?.segment ?: com.example.domain.model.MarketSegment.INDEX_FUTURES,
                sector = spotInst?.sector ?: "Derivatives",
                marketCap = com.example.domain.model.MarketCapCategory.DERIVATIVE,
                feedTicker = "${nearestFut.exchangeSegment}:${nearestFut.securityId}",
                isFnoEligible = true
            )

            val (futQuote, err) = dhanMarketDataService.fetchMarketQuote(
                restBaseUrl = effectiveRest,
                clientId = clientId,
                accessToken = accessToken,
                instrument = futInstrument,
                nowIst = nowIst
            )
            val spotQuote = spotInst?.let { fetchQuote(it, Timeframe.M15) }
            val futPrice = futQuote?.lastPrice
            val spotPrice = spotQuote?.lastPrice
            val basis = if (futPrice != null && spotPrice != null) ((futPrice - spotPrice) * 100.0).roundToInt() / 100.0 else null

            if (futQuote == null || futPrice == null) {
                return@withContext FuturesContract(
                    symbol = symbol,
                    expiryIst = expiryLabel,
                    contractPrice = null,
                    spotPrice = spotPrice,
                    basis = null,
                    openInterest = null,
                    volume = null,
                    buildup = BuildupType.NEUTRAL,
                    freshness = DataFreshness.UNAVAILABLE,
                    timestampIst = nowIst,
                    statusMessage = err ?: "DhanHQ Futures quote unavailable for ${nearestFut.appSymbol}.",
                    contractLotSize = nearestFut.lotSize
                )
            }

            val pct = futQuote.changePercent ?: 0.0
            val buildup = when {
                pct > 0.2 -> BuildupType.LONG_BUILDUP
                pct < -0.2 -> BuildupType.SHORT_BUILDUP
                else -> BuildupType.NEUTRAL
            }

            FuturesContract(
                symbol = symbol,
                expiryIst = expiryLabel,
                contractPrice = futPrice,
                spotPrice = spotPrice,
                basis = basis,
                openInterest = futQuote.openInterest,
                volume = futQuote.volume,
                buildup = buildup,
                freshness = futQuote.freshness,
                timestampIst = futQuote.exchangeTimestampIst,
                statusMessage = "DhanHQ API v2 Futures (${nearestFut.appSymbol})",
                exchangeTimestampEpochSec = futQuote.exchangeTimestampEpochSec,
                contractLotSize = nearestFut.lotSize,
                bidPrice = futQuote.bestBidPrice,
                askPrice = futQuote.bestAskPrice,
                bidQty = futQuote.bestBidQty,
                askQty = futQuote.bestAskQty
            )
        }

    override suspend fun fetchMarketEvents(): List<NewsEventItem> = withContext(Dispatchers.IO) {
        val cfg = configRef.get()
        val effectiveRest = resolveRestBaseUrl(cfg)
        // Only fetch macro events if the Owner's secure backend exposes /api/v1/events
        if (DhanMarketDataService.isOfficialDhanRestHost(effectiveRest) || !effectiveRest.startsWith("https://", ignoreCase = true)) {
            return@withContext emptyList()
        }
        val url = "$effectiveRest/api/v1/events"
        OrderExecutionGuard.assertReadOnlyMarketDataPath(url)
        val token = resolveAccessToken(cfg)
        return@withContext runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .apply { if (token.isNotBlank()) header("Authorization", "Bearer $token") }
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("events") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val sev = when (obj.optString("severity", "NORMAL").uppercase()) {
                            "HIGH_PAUSE", "HIGH" -> NewsEventRiskLevel.HIGH_PAUSE
                            "ELEVATED", "MEDIUM" -> NewsEventRiskLevel.ELEVATED
                            else -> NewsEventRiskLevel.NORMAL
                        }
                        add(
                            NewsEventItem(
                                id = obj.optString("id", "evt_$i"),
                                title = obj.optString("title", "Market Event"),
                                source = obj.optString("source", "Secure Dhan Backend"),
                                category = obj.optString("category", "Macro"),
                                severity = sev,
                                timestampIst = obj.optString("timestampIst", IndianMarketClock.formatIstShort(System.currentTimeMillis())),
                                summary = obj.optString("summary", ""),
                                isLiveFeedVerified = true
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    override suspend fun syncExchangeInstrumentMaster(): Result<List<ExchangeInstrumentRecord>> =
        withContext(Dispatchers.IO) {
            val cfg = configRef.get()
            val restUrl = resolveRestBaseUrl(cfg)
            val backendUrl = restUrl.takeUnless { DhanMarketDataService.isOfficialDhanRestHost(it) }
            instrumentMasterRepository.syncFromOfficialOrBackend(
                backendRestUrl = backendUrl,
                accessToken = resolveAccessToken(cfg),
                clientId = resolveClientId(cfg)
            ).map { instrumentMasterRepository.getCachedRecords() }
        }

    override fun getTelemetry(): ProviderTelemetry {
        val cfg = configRef.get()
        val configured = isConnectionConfigured()
        val ws = webSocketClient.metrics.value
        val wsUrl = resolveWebSocketUrl(cfg)
        val wsAvailable = configured && wsUrl.startsWith("wss://", ignoreCase = true)

        val latestReceiptMs = listOfNotNull(ws.lastTickEpochMs, lastSuccessfulReceiptMsRef.get()).maxOrNull()
        val ageSec = latestReceiptMs?.let { ((System.currentTimeMillis() - it) / 1000L).coerceAtLeast(0L) }

        val isFreeMode = cfg.provider == IndependentMarketProvider.FREE_MODE
        val isTrueDataFuture = cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE

        val transportLabel = when {
            isFreeMode -> "FREE MODE — TradingView Widgets + Manual/CSV/Historical"
            isTrueDataFuture && !configured -> "TRUEDATA FUTURE ADAPTER — Awaiting Verified Credentials & Subscription"
            !configured -> "CONNECTION NOT CONFIGURED"
            ws.state == WebSocketFeedState.LIVE_CONNECTED ->
                "DhanHQ WSS LIVE (${DhanWebSocketManager.DELIVERY_CADENCE_NOTE}, ${ws.ticksReceivedCount} updates)"
            ws.state == WebSocketFeedState.CONNECTING -> "DhanHQ WSS CONNECTING"
            ws.state == WebSocketFeedState.RECONNECTING -> "DhanHQ WSS RECONNECTING (#${ws.reconnectAttemptCount})"
            ws.state == WebSocketFeedState.AUTH_FAILED -> "DhanHQ WSS AUTH FAILED / TOKEN EXPIRED"
            wsAvailable -> "DhanHQ WSS READY (${DhanWebSocketManager.DELIVERY_CADENCE_NOTE})"
            else -> "DhanHQ REST ONLY"
        }

        val connectionStatus = when {
            isFreeMode -> "FREE MODE ACTIVE"
            isTrueDataFuture && !configured -> "FUTURE REAL-TIME STANDBY"
            !configured -> "CONNECTION NOT CONFIGURED"
            ws.state == WebSocketFeedState.LIVE_CONNECTED -> "LIVE CONNECTED"
            ws.state == WebSocketFeedState.AUTH_FAILED -> "TOKEN EXPIRED / AUTH FAILED"
            ws.state == WebSocketFeedState.RECONNECTING -> "RECONNECTING"
            ws.state == WebSocketFeedState.CONNECTING -> "CONNECTING"
            isRateLimitedNow() -> "RATE LIMITED"
            providerReachableRef.get() == true -> "DHAN REST READY"
            else -> "OFFLINE"
        }

        return ProviderTelemetry(
            providerMode = cfg.provider.id,
            endpointConfigured = configured,
            totalRequests = totalRequests.get(),
            failedRequests = failedRequests.get(),
            lastLatencyMs = max(lastLatencyMs.get(), ws.lastLatencyMs),
            rateLimitRemaining = rateLimitRemainingRef.get() ?: if (isRateLimitedNow()) "0 (Cooldown)" else "OK",
            lastUpdatedIst = lastUpdatedIstRef.get(),
            connectionStatus = connectionStatus,
            lastError = ws.lastError ?: lastErrorRef.get(),
            lastDiagnosticIst = lastDiagnosticIstRef.get(),
            providerReachable = providerReachableRef.get(),
            websocketAvailable = wsAvailable,
            webSocketState = ws.state.label,
            transportModeLabel = transportLabel,
            ticksReceivedCount = ws.ticksReceivedCount,
            duplicateTicksBlockedCount = ws.duplicateTicksBlockedCount,
            staleTicksBlockedCount = ws.staleTicksBlockedCount,
            missingTickAlertsCount = ws.missingTickAlertsCount,
            lastTickIst = ws.lastTickIst,
            subscriptionPermissionsStatus = subscriptionPermissionsRef.get(),
            lastExchangeTimestampEpochSec = ws.lastExchangeTimestampEpochSec ?: lastExchangeTsSecRef.get(),
            tokenValidityStatus = tokenValidityRef.get(),
            restApiHealth = restApiHealthRef.get(),
            webSocketHealth = ws.state.label,
            lastUpdateAgeSec = ageSec,
            reconnectionHistory = webSocketClient.getReconnectionHistory()
        )
    }

    private fun unavailableQuote(instrument: Instrument, nowIst: String, errorMsg: String): MarketQuote =
        MarketQuote(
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
            sourceLabel = "DhanHQ API v2 (Unavailable)",
            candles = emptyList(),
            errorMessage = errorMsg
        )

    private fun unavailableOptionChain(
        symbol: String,
        expiryDate: String,
        nowIst: String,
        reason: String,
        lotSize: Int?,
        expiries: List<String>
    ): OptionChainSnapshot = OptionChainSnapshot(
        underlyingSymbol = symbol,
        spotPrice = null,
        expiryDateIst = expiryDate,
        pcr = null,
        maxPainStrike = null,
        indiaVix = null,
        buildupSummary = BuildupType.NEUTRAL,
        strikes = emptyList(),
        freshness = DataFreshness.UNAVAILABLE,
        timestampIst = nowIst,
        statusMessage = reason,
        contractLotSize = lotSize,
        availableExpiries = expiries,
        greeksSource = GreeksSource.UNAVAILABLE
    )
}
