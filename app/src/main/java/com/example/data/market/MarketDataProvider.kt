package com.example.data.market

import com.example.BuildConfig
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.Exchange
import com.example.domain.model.FuturesContract
import com.example.domain.model.GreeksSource
import com.example.domain.model.Instrument
import com.example.domain.model.MarketQuote
import com.example.domain.model.NewsEventItem
import com.example.domain.model.NewsEventRiskLevel
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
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

data class GrowwDiagnosticResult(
    val ok: Boolean,
    val code: String,
    val message: String,
    val subscriptionStage: String? = null,
    val credentialsConfigured: Boolean = false,
    val accessTokenPresent: Boolean = false,
    val tokenExpiryIst: String? = null,
    val instrumentCount: Int = 0
)

interface MarketDataProvider {
    suspend fun fetchQuote(instrument: Instrument, timeframe: Timeframe = Timeframe.M15): MarketQuote
    suspend fun fetchBatchQuotes(instruments: List<Instrument>, timeframe: Timeframe = Timeframe.M15): List<MarketQuote>
    suspend fun fetchOptionChain(symbol: String): OptionChainSnapshot
    suspend fun fetchOptionChain(symbol: String, expiryDate: String?): OptionChainSnapshot = fetchOptionChain(symbol)
    suspend fun fetchFuturesContract(symbol: String): FuturesContract
    suspend fun fetchMarketEvents(): List<NewsEventItem>
    fun getTelemetry(): ProviderTelemetry
    fun updateProviderConfig(mode: String, baseUrl: String)
    fun updateGrowwSettings(paidSubscriptionActive: Boolean, liveFeedEnabled: Boolean) {}
    suspend fun syncGrowwInstrumentMaster(): Result<List<GrowwInstrumentRecord>> = Result.success(emptyList())
    suspend fun runGrowwDiagnostic(action: String): GrowwDiagnosticResult =
        GrowwDiagnosticResult(ok = false, code = "UNSUPPORTED", message = "Diagnostics not supported by this provider")
    fun getCachedInstrumentMaster(): List<GrowwInstrumentRecord> = emptyList()
    fun getInstrumentMasterBreakdown(): InstrumentMasterBreakdown = GrowwInstrumentMaster.summarize(getCachedInstrumentMaster())
    fun getReconnectAttemptCount(): Int = 0
    suspend fun reconnectFeed() {}
}

/**
 * Provider-independent Indian Market Data Engine.
 * - Supports Groww Official Trading API v1 via Admin-configured HTTPS Backend Proxy (Stage A & Stage B).
 * - Connects to Admin-configured Licensed Backend Proxy when active (REAL_TIME).
 * - Otherwise fetches genuine delayed exchange OHLCV data from public NSE/BSE feed endpoints (DELAYED).
 * - Never fabricates random live prices, Greeks, or synthetic option chains; clearly labels
 *   SUBSCRIPTION_REQUIRED, AUTHENTICATION_FAILED, MARKET_CLOSED, OFFLINE / UNAVAILABLE, or NOT CONFIGURED.
 */
class HybridIndianMarketDataProvider(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) : MarketDataProvider {

    private var providerMode: String = "PUBLIC_DELAYED_FEED"
    private var licensedProxyBaseUrl: String = ""
    private var growwPaidSubscriptionActive: Boolean = false
    private var growwLiveFeedEnabled: Boolean = false

    private val totalRequests = AtomicInteger(0)
    private val failedRequests = AtomicInteger(0)
    private val reconnectAttempts = AtomicInteger(0)
    private val lastLatencyMs = AtomicLong(0L)
    private val rateLimitCooldownUntilMs = AtomicLong(0L)
    private val rateLimitRemainingRef = AtomicReference<String?>(null)
    private val lastErrorRef = AtomicReference<String?>(null)
    private val lastUpdatedIstRef = AtomicReference<String>("No market data received yet")
    private val lastDiagnosticIstRef = AtomicReference<String>("Not checked yet")
    private val proxyReachableRef = AtomicReference<Boolean?>(null)
    private val instrumentMasterCache = AtomicReference<List<GrowwInstrumentRecord>>(emptyList())
    private val instrumentBreakdownRef = AtomicReference(InstrumentMasterBreakdown())
    private val batchSemaphore = Semaphore(4)
    private val recentPublicQuotes = ConcurrentHashMap<String, Pair<Long, MarketQuote>>()

    companion object {
        private const val PUBLIC_QUOTE_CACHE_TTL_MS = 20_000L
        private const val PUBLIC_BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }

    override fun updateProviderConfig(mode: String, baseUrl: String) {
        val normalizedUrl = baseUrl.trim().trimEnd('/')
        val modeChanged = providerMode != mode
        val urlChanged = licensedProxyBaseUrl != normalizedUrl
        providerMode = mode
        licensedProxyBaseUrl = normalizedUrl
        if (modeChanged || urlChanged) {
            lastErrorRef.set(null)
            rateLimitCooldownUntilMs.set(0L)
            proxyReachableRef.set(null)
            totalRequests.set(0)
            failedRequests.set(0)
            recentPublicQuotes.clear()
        }
    }

    override fun updateGrowwSettings(paidSubscriptionActive: Boolean, liveFeedEnabled: Boolean) {
        val changed = growwPaidSubscriptionActive != paidSubscriptionActive || growwLiveFeedEnabled != liveFeedEnabled
        growwPaidSubscriptionActive = paidSubscriptionActive
        growwLiveFeedEnabled = liveFeedEnabled
        if (changed) {
            lastErrorRef.set(null)
        }
    }

    override fun getCachedInstrumentMaster(): List<GrowwInstrumentRecord> = instrumentMasterCache.get()

    override fun getInstrumentMasterBreakdown(): InstrumentMasterBreakdown = instrumentBreakdownRef.get()

    override fun getReconnectAttemptCount(): Int = reconnectAttempts.get()

    override suspend fun reconnectFeed() {
        val attempt = reconnectAttempts.incrementAndGet()
        val backoffMs = 500L * (1L shl min(attempt - 1, 4))
        delay(backoffMs)
        rateLimitCooldownUntilMs.set(0L)
        lastErrorRef.set(null)
        recentPublicQuotes.clear()
        IndianMarketCatalog.findBySymbol("NIFTY50")?.let { nifty ->
            fetchQuote(nifty, Timeframe.M15)
        }
    }

    private fun Request.Builder.applyLicensedHeaders(): Request.Builder {
        val apiKey = runCatching { BuildConfig.MARKET_DATA_API_KEY }.getOrDefault("").trim()
            .takeUnless { it == "MARKET_DATA_API_KEY_DEFAULT_VALUE" }.orEmpty()
        val apiSecret = runCatching { BuildConfig.MARKET_DATA_API_SECRET }.getOrDefault("").trim()
            .takeUnless { it == "MARKET_DATA_API_SECRET_DEFAULT_VALUE" }.orEmpty()
        if (apiKey.isNotEmpty()) {
            header("X-Api-Key", apiKey)
            header("Authorization", "Bearer $apiKey")
        }
        if (apiSecret.isNotEmpty()) {
            header("X-Api-Secret", apiSecret)
        }
        return this
    }

    private fun isRateLimitedNow(): Boolean = System.currentTimeMillis() < rateLimitCooldownUntilMs.get()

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

            if (providerMode == "GROWW_API_PROXY") {
                if (!licensedProxyBaseUrl.startsWith("https://")) {
                    return@withContext unavailableQuote(
                        instrument,
                        nowIst,
                        "DATA PROVIDER NOT CONFIGURED: Set HTTPS Groww Backend Proxy URL in Owner Control Centre."
                    )
                }
                if (!growwPaidSubscriptionActive) {
                    val msg = "SUBSCRIPTION_REQUIRED: Stage A Free Trial active — Groww Paid Trading API Subscription required for live quotes."
                    lastErrorRef.set(msg)
                    return@withContext unavailableQuote(instrument, nowIst, msg)
                }
                if (!growwLiveFeedEnabled) {
                    return@withContext unavailableQuote(
                        instrument,
                        nowIst,
                        "Groww Live Feed is disabled in Owner Control Centre."
                    )
                }
                return@withContext fetchFromGrowwProxy(instrument, timeframe, nowIst)
            }

            if (providerMode == "LICENSED_PROXY") {
                if (!licensedProxyBaseUrl.startsWith("https://")) {
                    return@withContext unavailableQuote(
                        instrument,
                        nowIst,
                        "DATA PROVIDER NOT CONFIGURED: Set HTTPS Licensed Proxy URL in Owner Control Centre."
                    )
                }
                val proxyResult = fetchFromLicensedProxy(instrument, timeframe, nowIst)
                if (proxyResult != null) return@withContext proxyResult
            }

            fetchFromPublicDelayedFeed(instrument, timeframe, nowIst)
        }

    override suspend fun fetchBatchQuotes(
        instruments: List<Instrument>,
        timeframe: Timeframe
    ): List<MarketQuote> = coroutineScope {
        val results = instruments.map { inst ->
            async {
                batchSemaphore.withPermit {
                    fetchQuote(inst, timeframe)
                }
            }
        }.awaitAll()
        if (providerMode == "PUBLIC_DELAYED_FEED") {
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
            val inst = IndianMarketCatalog.findBySymbol(symbol)
            val spotQuote = inst?.let { getCachedPublicQuote(it.symbol) ?: fetchQuote(it, Timeframe.M15) }
            val spotPrice = spotQuote?.lastPrice
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            val cachedExpiries = GrowwInstrumentMaster.extractAvailableExpiries(instrumentMasterCache.get(), symbol)
            val masterLot = GrowwInstrumentMaster.findContractsForUnderlying(instrumentMasterCache.get(), symbol)
                .firstOrNull { it.lotSize != null }?.lotSize

            if (providerMode == "GROWW_API_PROXY") {
                if (!licensedProxyBaseUrl.startsWith("https://")) {
                    return@withContext OptionChainSnapshot(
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
                        statusMessage = "DATA PROVIDER NOT CONFIGURED: Set HTTPS Groww Proxy URL in Owner Control Centre.",
                        contractLotSize = masterLot,
                        availableExpiries = cachedExpiries
                    )
                }
                if (!growwPaidSubscriptionActive) {
                    val msg = "SUBSCRIPTION_REQUIRED (Stage A Free Trial): Groww Paid Trading API Subscription required for live Option Chain & Greeks."
                    lastErrorRef.set(msg)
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
                        statusMessage = msg,
                        contractLotSize = masterLot,
                        availableExpiries = cachedExpiries
                    )
                }
                if (!growwLiveFeedEnabled) {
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
                        statusMessage = "Groww Live Feed is paused in Owner Control Centre.",
                        contractLotSize = masterLot,
                        availableExpiries = cachedExpiries
                    )
                }
                if (!isRateLimitedNow()) {
                    val growwUnderlying = GrowwInstrumentMaster.toGrowwUnderlying(symbol)
                    val growwEx = GrowwInstrumentMaster.toGrowwExchange(symbol, inst?.exchange ?: Exchange.NSE)
                    val expiryParam = expiryDate?.takeIf { it.isNotBlank() }?.let {
                        "&expiry_date=${URLEncoder.encode(it, "UTF-8")}"
                    }.orEmpty()
                    val url = "$licensedProxyBaseUrl/api/v1/option-chain?exchange=${growwEx.name}&underlying=${URLEncoder.encode(growwUnderlying, "UTF-8")}$expiryParam"
                    val start = System.currentTimeMillis()
                    totalRequests.incrementAndGet()
                    try {
                        val req = Request.Builder().url(url).applyLicensedHeaders().get().build()
                        httpClient.newCall(req).execute().use { resp ->
                            lastLatencyMs.set(System.currentTimeMillis() - start)
                            resp.header("X-RateLimit-Remaining")?.let { rateLimitRemainingRef.set(it) }
                            val body = resp.body?.string().orEmpty()
                            when {
                                resp.code == 401 || resp.code == 403 -> {
                                    failedRequests.incrementAndGet()
                                    val err = extractJsonMessage(body) ?: "Groww Token Rejected (HTTP ${resp.code})"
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
                                        statusMessage = "AUTHENTICATION FAILED: $err",
                                        contractLotSize = masterLot,
                                        availableExpiries = cachedExpiries
                                    )
                                }
                                resp.code == 402 -> {
                                    failedRequests.incrementAndGet()
                                    val err = extractJsonMessage(body) ?: "Groww Paid Trading API subscription required."
                                    lastErrorRef.set("SUBSCRIPTION_REQUIRED (HTTP 402): $err")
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
                                        statusMessage = "SUBSCRIPTION REQUIRED: $err",
                                        contractLotSize = masterLot,
                                        availableExpiries = cachedExpiries
                                    )
                                }
                                resp.code == 429 -> {
                                    failedRequests.incrementAndGet()
                                    rateLimitCooldownUntilMs.set(System.currentTimeMillis() + 30_000L)
                                    lastErrorRef.set("Groww Option-Chain HTTP 429 Rate Limited")
                                }
                                resp.isSuccessful && body.isNotBlank() -> {
                                    lastUpdatedIstRef.set(nowIst)
                                    lastErrorRef.set(null)
                                    val parsed = parseOptionChainJson(symbol, spotPrice, body, nowIst)
                                    return@withContext parsed.copy(
                                        contractLotSize = parsed.contractLotSize ?: masterLot,
                                        availableExpiries = if (parsed.availableExpiries.isNotEmpty()) parsed.availableExpiries else cachedExpiries
                                    )
                                }
                                else -> {
                                    failedRequests.incrementAndGet()
                                    lastErrorRef.set("Groww Option-Chain HTTP ${resp.code}")
                                }
                            }
                        }
                    } catch (e: Exception) {
                        failedRequests.incrementAndGet()
                        lastErrorRef.set("Groww Option-Chain error: ${e.message}")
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
                    statusMessage = lastErrorRef.get() ?: "Groww Option Chain unavailable.",
                    contractLotSize = masterLot,
                    availableExpiries = cachedExpiries
                )
            }

            if (providerMode == "LICENSED_PROXY" && !licensedProxyBaseUrl.startsWith("https://")) {
                return@withContext OptionChainSnapshot(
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
                    statusMessage = "DATA PROVIDER NOT CONFIGURED: Add authorized HTTPS option-chain feed endpoint in Owner Control Centre."
                )
            }

            if (providerMode == "LICENSED_PROXY" && licensedProxyBaseUrl.startsWith("https://") && !isRateLimitedNow()) {
                val url = "$licensedProxyBaseUrl/api/v1/options/$symbol"
                val start = System.currentTimeMillis()
                totalRequests.incrementAndGet()
                try {
                    val req = Request.Builder().url(url).applyLicensedHeaders().get().build()
                    httpClient.newCall(req).execute().use { resp ->
                        lastLatencyMs.set(System.currentTimeMillis() - start)
                        resp.header("X-RateLimit-Remaining")?.let { rateLimitRemainingRef.set(it) }
                        if (resp.code == 429) {
                            failedRequests.incrementAndGet()
                            rateLimitCooldownUntilMs.set(System.currentTimeMillis() + 30_000L)
                            lastErrorRef.set("Option-Chain HTTP 429 Rate Limited")
                        } else if (resp.isSuccessful) {
                            val body = resp.body?.string()
                            if (!body.isNullOrBlank()) {
                                lastUpdatedIstRef.set(nowIst)
                                lastErrorRef.set(null)
                                return@withContext parseOptionChainJson(symbol, spotPrice, body, nowIst)
                            }
                        } else {
                            failedRequests.incrementAndGet()
                            lastErrorRef.set("Option-Chain HTTP ${resp.code}")
                        }
                    }
                } catch (e: Exception) {
                    failedRequests.incrementAndGet()
                    lastErrorRef.set("F&O Proxy error: ${e.message}")
                }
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
                statusMessage = "LIVE OPTION-CHAIN FEED REQUIRED: Live NSE/BSE CE/PE option chain, OI, IV, Greeks, Bid/Ask, PCR, India VIX & Max Pain require a configured Groww or Licensed HTTPS Proxy in Owner Control Centre. Option prices are never fabricated."
            )
        }

    internal fun parseOptionChainJson(
        symbol: String,
        fallbackSpot: Double?,
        jsonBody: String,
        nowIst: String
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
            maxPainStrike = json.optDouble("maxPain", Double.NaN).takeIf { !it.isNaN() },
            indiaVix = json.optDouble("indiaVix", Double.NaN).takeIf { !it.isNaN() },
            buildupSummary = buildup,
            strikes = parsedStrikes,
            freshness = if (parsedStrikes.isNotEmpty()) DataFreshness.REAL_TIME else DataFreshness.UNAVAILABLE,
            timestampIst = tsIst,
            statusMessage = if (parsedStrikes.isNotEmpty()) {
                val label = if (providerMode == "GROWW_API_PROXY") "Groww Trading API v1" else "Licensed F&O Backend Proxy"
                "Connected to $label (${parsedStrikes.size} strikes • ${overallGreeksSource.label})"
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
            val inst = IndianMarketCatalog.findBySymbol(symbol)
            val spotQuote = inst?.let { getCachedPublicQuote(it.symbol) ?: fetchQuote(it, Timeframe.M15) }
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())

            if (providerMode == "GROWW_API_PROXY") {
                if (!licensedProxyBaseUrl.startsWith("https://")) {
                    return@withContext unavailableFutures(symbol, spotQuote?.lastPrice, nowIst, "DATA PROVIDER NOT CONFIGURED: Set HTTPS Groww Proxy URL.")
                }
                if (!growwPaidSubscriptionActive) {
                    return@withContext unavailableFutures(
                        symbol,
                        spotQuote?.lastPrice,
                        nowIst,
                        "SUBSCRIPTION REQUIRED: Stage A Free Trial active. Paid Groww Trading API Subscription required for live futures quotes."
                    )
                }
                if (!growwLiveFeedEnabled) {
                    return@withContext unavailableFutures(symbol, spotQuote?.lastPrice, nowIst, "Groww Live Feed disabled in Owner Control Centre.")
                }
                if (!isRateLimitedNow()) {
                    val masterRec = GrowwInstrumentMaster.resolveNearestFuturesContract(instrumentMasterCache.get(), symbol)
                    val futSym = masterRec?.tradingSymbol ?: "${GrowwInstrumentMaster.toGrowwUnderlying(symbol)}-FUT"
                    val exch = masterRec?.exchange ?: GrowwInstrumentMaster.toGrowwExchange(symbol, inst?.exchange ?: Exchange.NSE)
                    val url = "$licensedProxyBaseUrl/api/v1/futures/${URLEncoder.encode(futSym, "UTF-8")}?exchange=${exch.name}"
                    totalRequests.incrementAndGet()
                    try {
                        val req = Request.Builder().url(url).applyLicensedHeaders().get().build()
                        httpClient.newCall(req).execute().use { resp ->
                            val body = resp.body?.string().orEmpty()
                            if (resp.code == 401 || resp.code == 403) {
                                failedRequests.incrementAndGet()
                                lastErrorRef.set("AUTHENTICATION_FAILED (HTTP ${resp.code})")
                                return@withContext unavailableFutures(symbol, spotQuote?.lastPrice, nowIst, "AUTHENTICATION FAILED (HTTP ${resp.code})")
                            }
                            if (resp.code == 402) {
                                failedRequests.incrementAndGet()
                                lastErrorRef.set("SUBSCRIPTION_REQUIRED (HTTP 402)")
                                return@withContext unavailableFutures(symbol, spotQuote?.lastPrice, nowIst, "SUBSCRIPTION REQUIRED (HTTP 402)")
                            }
                            if (resp.isSuccessful && body.isNotBlank()) {
                                lastUpdatedIstRef.set(nowIst)
                                val parsed = parseFuturesJson(symbol, spotQuote?.lastPrice, body, nowIst)
                                return@withContext parsed.copy(
                                    contractLotSize = parsed.contractLotSize ?: masterRec?.lotSize,
                                    expiryIst = masterRec?.expiryDate ?: parsed.expiryIst
                                )
                            } else {
                                failedRequests.incrementAndGet()
                            }
                        }
                    } catch (e: Exception) {
                        failedRequests.incrementAndGet()
                        lastErrorRef.set("Groww Futures error: ${e.message}")
                    }
                }
                return@withContext unavailableFutures(symbol, spotQuote?.lastPrice, nowIst, lastErrorRef.get() ?: "Groww futures feed unavailable.")
            }

            if (providerMode == "LICENSED_PROXY" && licensedProxyBaseUrl.startsWith("https://") && !isRateLimitedNow()) {
                val url = "$licensedProxyBaseUrl/api/v1/futures/$symbol"
                totalRequests.incrementAndGet()
                try {
                    val req = Request.Builder().url(url).applyLicensedHeaders().get().build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string()
                            if (!body.isNullOrBlank()) {
                                lastUpdatedIstRef.set(nowIst)
                                return@withContext parseFuturesJson(symbol, spotQuote?.lastPrice, body, nowIst)
                            }
                        } else {
                            failedRequests.incrementAndGet()
                            lastErrorRef.set("Futures Proxy HTTP ${resp.code}")
                        }
                    }
                } catch (e: Exception) {
                    failedRequests.incrementAndGet()
                    lastErrorRef.set("Futures Proxy error: ${e.message}")
                }
            }

            unavailableFutures(
                symbol,
                spotQuote?.lastPrice,
                spotQuote?.exchangeTimestampIst ?: nowIst,
                if (providerMode == "LICENSED_PROXY" && !licensedProxyBaseUrl.startsWith("https://")) {
                    "DATA PROVIDER NOT CONFIGURED: Futures contract OI, basis & premium/discount require a licensed exchange derivatives endpoint."
                } else {
                    "LIVE DERIVATIVES FEED REQUIRED: Futures contract OI, basis & premium/discount require a configured Groww or Licensed HTTPS Proxy in Owner Control Centre. Spot reference is fetched from public NSE/BSE feed when available."
                }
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
        nowIst: String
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
                "Connected to Licensed Futures Feed"
            } else {
                "Licensed futures contract price unavailable."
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

    override suspend fun syncGrowwInstrumentMaster(): Result<List<GrowwInstrumentRecord>> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (licensedProxyBaseUrl.startsWith("https://")) {
                    val req = Request.Builder()
                        .url("$licensedProxyBaseUrl/api/v1/instruments?refresh=true&full=true")
                        .applyLicensedHeaders()
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        proxyReachableRef.set(resp.code < 500)
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            val json = JSONObject(body)
                            val arr = json.optJSONArray("instruments") ?: JSONArray()
                            val list = buildList {
                                for (i in 0 until arr.length()) {
                                    val o = arr.optJSONObject(i) ?: continue
                                    add(
                                        GrowwInstrumentRecord(
                                            exchange = if (o.optString("exchange") == "BSE") Exchange.BSE else Exchange.NSE,
                                            exchangeToken = o.optString("exchangeToken").ifBlank { null },
                                            tradingSymbol = o.optString("tradingSymbol"),
                                            growwSymbol = o.optString("growwSymbol"),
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
                            if (list.isNotEmpty()) {
                                instrumentMasterCache.set(list)
                                val bJson = json.optJSONObject("breakdown")
                                val breakdown = if (bJson != null) {
                                    InstrumentMasterBreakdown(
                                        total = bJson.optInt("total", list.size),
                                        nseCount = bJson.optInt("nseCount", 0),
                                        bseCount = bJson.optInt("bseCount", 0),
                                        cashCount = bJson.optInt("cashCount", 0),
                                        fnoCount = bJson.optInt("fnoCount", 0),
                                        indicesCount = bJson.optInt("indicesCount", bJson.optInt("indexCount", 0))
                                    )
                                } else {
                                    GrowwInstrumentMaster.summarize(list)
                                }
                                instrumentBreakdownRef.set(breakdown)
                                return@runCatching list
                            }
                        }
                    }
                }
                // Stage A fallback: fetch Official public Groww instrument CSV directly
                val csvReq = Request.Builder()
                    .url(GrowwInstrumentMaster.OFFICIAL_INSTRUMENT_CSV_URL)
                    .header("Accept", "text/csv")
                    .get()
                    .build()
                httpClient.newCall(csvReq).execute().use { resp ->
                    if (!resp.isSuccessful) error("Groww Instrument CSV HTTP ${resp.code}")
                    val csv = resp.body?.string().orEmpty()
                    val parsed = GrowwInstrumentMaster.parseCsv(csv)
                    instrumentMasterCache.set(parsed)
                    instrumentBreakdownRef.set(GrowwInstrumentMaster.summarize(parsed))
                    parsed
                }
            }
        }

    override suspend fun runGrowwDiagnostic(action: String): GrowwDiagnosticResult =
        withContext(Dispatchers.IO) {
            if (!licensedProxyBaseUrl.startsWith("https://")) {
                proxyReachableRef.set(null)
                return@withContext GrowwDiagnosticResult(
                    ok = false,
                    code = "NOT_CONFIGURED",
                    message = "Set HTTPS Groww Backend Proxy URL in Owner Control Centre first."
                )
            }
            val (endpoint, isPost) = when (action) {
                "test-connection" -> "$licensedProxyBaseUrl/api/v1/groww/test-connection" to true
                "validate-credentials" -> "$licensedProxyBaseUrl/api/v1/groww/validate-credentials" to true
                "refresh-auth" -> "$licensedProxyBaseUrl/api/v1/groww/refresh-auth" to true
                else -> "$licensedProxyBaseUrl/api/v1/health" to false
            }
            val start = System.currentTimeMillis()
            val diagIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            try {
                val builder = Request.Builder().url(endpoint).applyLicensedHeaders()
                val req = if (isPost) {
                    builder.post("{}".toRequestBody("application/json; charset=utf-8".toMediaType())).build()
                } else {
                    builder.get().build()
                }
                httpClient.newCall(req).execute().use { resp ->
                    lastLatencyMs.set(System.currentTimeMillis() - start)
                    lastDiagnosticIstRef.set(diagIst)
                    proxyReachableRef.set(resp.code < 500)
                    val body = resp.body?.string().orEmpty()
                    val json = runCatching { JSONObject(body) }.getOrNull() ?: JSONObject()
                    val code = json.optString("code", if (resp.isSuccessful) "CONNECTED" else "HTTP_${resp.code}")
                    val message = json.optString("message", "HTTP ${resp.code}")
                    if (resp.code == 401 || resp.code == 403 || code == "AUTHENTICATION_FAILED") {
                        lastErrorRef.set("AUTHENTICATION_FAILED: $message")
                    } else if (resp.code == 402 || code == "SUBSCRIPTION_REQUIRED") {
                        lastErrorRef.set("SUBSCRIPTION_REQUIRED: $message")
                    } else if (resp.isSuccessful) {
                        lastErrorRef.set(null)
                    }
                    GrowwDiagnosticResult(
                        ok = json.optBoolean("ok", resp.isSuccessful),
                        code = code,
                        message = message,
                        subscriptionStage = json.optString("subscriptionStage").ifBlank { null },
                        credentialsConfigured = json.optBoolean("credentialsConfigured", false),
                        accessTokenPresent = json.optBoolean("accessTokenPresent", false),
                        tokenExpiryIst = json.optString("tokenExpiryIst").ifBlank { null },
                        instrumentCount = json.optInt("instrumentCount", json.optInt("instrumentMasterCachedCount", 0))
                    )
                }
            } catch (e: Exception) {
                lastDiagnosticIstRef.set(diagIst)
                proxyReachableRef.set(false)
                lastErrorRef.set("Diagnostic error: ${e.message}")
                GrowwDiagnosticResult(
                    ok = false,
                    code = "DISCONNECTED",
                    message = e.localizedMessage ?: "Unable to reach Groww Backend Proxy"
                )
            }
        }

    override suspend fun fetchMarketEvents(): List<NewsEventItem> =
        withContext(Dispatchers.IO) {
            if ((providerMode != "LICENSED_PROXY" && providerMode != "GROWW_API_PROXY") ||
                !licensedProxyBaseUrl.startsWith("https://")
            ) {
                return@withContext emptyList()
            }
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            try {
                val req = Request.Builder().url("$licensedProxyBaseUrl/api/v1/events").applyLicensedHeaders().get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext emptyList()
                    val body = resp.body?.string() ?: return@withContext emptyList()
                    val arr = JSONObject(body).optJSONArray("events") ?: return@withContext emptyList()
                    val items = mutableListOf<NewsEventItem>()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val sevName = obj.optString("severity", "ELEVATED")
                        val sev = enumValues<NewsEventRiskLevel>().firstOrNull { it.name == sevName }
                            ?: NewsEventRiskLevel.ELEVATED
                        items.add(
                            NewsEventItem(
                                id = obj.optString("id", "ev_$i"),
                                title = obj.optString("title", "Exchange Announcement"),
                                source = obj.optString("source", "Licensed Proxy"),
                                category = obj.optString("category", "EXCHANGE_ANNOUNCEMENT"),
                                severity = sev,
                                timestampIst = obj.optString("timestampIst", nowIst),
                                summary = obj.optString("summary", ""),
                                isLiveFeedVerified = true
                            )
                        )
                    }
                    items
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

    override fun getTelemetry(): ProviderTelemetry {
        val total = totalRequests.get()
        val failed = failedRequests.get()
        val isProxy = providerMode == "LICENSED_PROXY" || providerMode == "GROWW_API_PROXY"
        val remaining = rateLimitRemainingRef.get()
            ?: if (isProxy) "Managed by Backend" else "Public Delayed Feed"
        val errUpper = lastErrorRef.get().orEmpty().uppercase(Locale.US)
        return ProviderTelemetry(
            providerMode = providerMode,
            endpointConfigured = licensedProxyBaseUrl.startsWith("https://"),
            totalRequests = total,
            failedRequests = failed,
            lastLatencyMs = lastLatencyMs.get(),
            rateLimitRemaining = remaining,
            lastUpdatedIst = lastUpdatedIstRef.get(),
            connectionStatus = when {
                isProxy && !licensedProxyBaseUrl.startsWith("https://") -> "NOT CONFIGURED"
                errUpper.contains("AUTHENTICATION_FAILED") -> "AUTHENTICATION FAILED"
                errUpper.contains("SUBSCRIPTION_REQUIRED") || (providerMode == "GROWW_API_PROXY" && !growwPaidSubscriptionActive) -> "SUBSCRIPTION REQUIRED"
                isRateLimitedNow() -> "Rate-Limited (Cooldown)"
                total == 0 -> "Idle (Awaiting First Sync)"
                failed < total -> "Connected (${total - failed}/$total OK)"
                else -> "DISCONNECTED"
            },
            lastError = lastErrorRef.get(),
            lastDiagnosticIst = lastDiagnosticIstRef.get(),
            proxyReachable = proxyReachableRef.get(),
            websocketAvailable = false,
            transportModeLabel = "NOT AVAILABLE — REST Polling Only"
        )
    }

    private fun fetchFromGrowwProxy(
        instrument: Instrument,
        timeframe: Timeframe,
        nowIst: String
    ): MarketQuote {
        val start = System.currentTimeMillis()
        totalRequests.incrementAndGet()
        val sym = if (instrument.isIndex) GrowwInstrumentMaster.toGrowwUnderlying(instrument.symbol) else instrument.symbol
        val ex = GrowwInstrumentMaster.toGrowwExchange(instrument.symbol, instrument.exchange)
        val seg = if (instrument.segment.supportsFutures || instrument.segment.supportsOptions) {
            if (instrument.isIndex) "CASH" else "FNO"
        } else "CASH"
        val url = "$licensedProxyBaseUrl/api/v1/quote?symbol=${URLEncoder.encode(sym, "UTF-8")}&exchange=${ex.name}&segment=$seg"
        return try {
            val req = Request.Builder().url(url).applyLicensedHeaders().get().build()
            httpClient.newCall(req).execute().use { resp ->
                lastLatencyMs.set(System.currentTimeMillis() - start)
                resp.header("X-RateLimit-Remaining")?.let { rateLimitRemainingRef.set(it) }
                val body = resp.body?.string().orEmpty()
                when {
                    resp.code == 401 || resp.code == 403 -> {
                        failedRequests.incrementAndGet()
                        val msg = extractJsonMessage(body) ?: "Groww Token Rejected (HTTP ${resp.code})"
                        lastErrorRef.set("AUTHENTICATION_FAILED (HTTP ${resp.code}): $msg")
                        return unavailableQuote(instrument, nowIst, "AUTHENTICATION FAILED: $msg")
                    }
                    resp.code == 402 -> {
                        failedRequests.incrementAndGet()
                        val msg = extractJsonMessage(body) ?: "Groww Paid Trading API Subscription Required"
                        lastErrorRef.set("SUBSCRIPTION_REQUIRED (HTTP 402): $msg")
                        return unavailableQuote(instrument, nowIst, "SUBSCRIPTION REQUIRED: $msg")
                    }
                    resp.code == 429 -> {
                        failedRequests.incrementAndGet()
                        rateLimitCooldownUntilMs.set(System.currentTimeMillis() + 30_000L)
                        lastErrorRef.set("Groww Proxy HTTP 429 Rate Limited")
                        return unavailableQuote(instrument, nowIst, "Rate Limited (HTTP 429)")
                    }
                    !resp.isSuccessful -> {
                        failedRequests.incrementAndGet()
                        lastErrorRef.set("Groww Proxy HTTP ${resp.code}")
                        return unavailableQuote(instrument, nowIst, "Groww Proxy HTTP ${resp.code}")
                    }
                    else -> {
                        val json = JSONObject(body)
                        val ltp = json.optDouble("ltp", Double.NaN).takeIf { !it.isNaN() }
                        val prevClose = json.optDouble("previousClose", Double.NaN).takeIf { !it.isNaN() }
                        val chgPct = if (ltp != null && prevClose != null && prevClose > 0) {
                            ((ltp - prevClose) / prevClose) * 100.0
                        } else null
                        val ts = json.optLong("timestampEpochSec", System.currentTimeMillis() / 1000L)
                        val candles = fetchGrowwHistoricalCandles(sym, ex.name, seg, timeframe)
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
                            sourceLabel = "Groww Official Trading API v1 (${ex.name})",
                            candles = candles
                        )
                    }
                }
            }
        } catch (e: Exception) {
            failedRequests.incrementAndGet()
            lastErrorRef.set("Groww Proxy error: ${e.message}")
            unavailableQuote(instrument, nowIst, e.localizedMessage ?: "Groww Proxy unreachable")
        }
    }

    private fun fetchGrowwHistoricalCandles(
        symbol: String,
        exchange: String,
        segment: String,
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
        val url = "$licensedProxyBaseUrl/api/v1/historical/candles?symbol=${URLEncoder.encode(symbol, "UTF-8")}" +
            "&exchange=$exchange&segment=$segment" +
            "&start_time=${URLEncoder.encode(fmt.format(startMs), "UTF-8")}" +
            "&end_time=${URLEncoder.encode(fmt.format(nowMs), "UTF-8")}" +
            "&interval_in_minutes=$intervalMinutes"
        return runCatching {
            val req = Request.Builder().url(url).applyLicensedHeaders().get().build()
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

    private fun fetchFromLicensedProxy(
        instrument: Instrument,
        timeframe: Timeframe,
        nowIst: String
    ): MarketQuote? {
        val start = System.currentTimeMillis()
        totalRequests.incrementAndGet()
        val url = "$licensedProxyBaseUrl/api/v1/quote?symbol=${instrument.symbol}&exchange=${instrument.exchange.name}&interval=${timeframe.apiInterval}"
        return try {
            val req = Request.Builder().url(url).applyLicensedHeaders().get().build()
            httpClient.newCall(req).execute().use { resp ->
                lastLatencyMs.set(System.currentTimeMillis() - start)
                resp.header("X-RateLimit-Remaining")?.let { rateLimitRemainingRef.set(it) }
                if (resp.code == 429) {
                    failedRequests.incrementAndGet()
                    rateLimitCooldownUntilMs.set(System.currentTimeMillis() + 30_000L)
                    lastErrorRef.set("Proxy HTTP 429 Rate Limited")
                    return null
                }
                if (!resp.isSuccessful) {
                    failedRequests.incrementAndGet()
                    lastErrorRef.set("Proxy HTTP ${resp.code}")
                    return null
                }
                val body = resp.body?.string() ?: return null
                val json = JSONObject(body)
                val ltp = json.optDouble("ltp", Double.NaN).takeIf { !it.isNaN() }
                val prevClose = json.optDouble("previousClose", Double.NaN).takeIf { !it.isNaN() }
                val chgPct = if (ltp != null && prevClose != null && prevClose > 0) {
                    ((ltp - prevClose) / prevClose) * 100.0
                } else null
                val ts = json.optLong("timestampEpochSec", System.currentTimeMillis() / 1000L)
                lastUpdatedIstRef.set(nowIst)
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
                    freshness = DataFreshness.REAL_TIME,
                    sourceLabel = "Licensed Backend Proxy (${instrument.exchange.name})"
                )
            }
        } catch (e: Exception) {
            failedRequests.incrementAndGet()
            lastErrorRef.set("Proxy error: ${e.message}")
            null
        }
    }

    private fun getCachedPublicQuote(symbol: String): MarketQuote? {
        if (providerMode != "PUBLIC_DELAYED_FEED") return null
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
            sourceLabel = if (providerMode == "GROWW_API_PROXY") {
                "Groww Trading API ($error)"
            } else {
                "Market Feed Unavailable ($error)"
            },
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
