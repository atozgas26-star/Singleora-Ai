package com.example.data.market

import com.example.BuildConfig
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.FuturesContract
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
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min
import kotlin.math.roundToInt

interface MarketDataProvider {
    suspend fun fetchQuote(instrument: Instrument, timeframe: Timeframe = Timeframe.M15): MarketQuote
    suspend fun fetchBatchQuotes(instruments: List<Instrument>, timeframe: Timeframe = Timeframe.M15): List<MarketQuote>
    suspend fun fetchOptionChain(symbol: String): OptionChainSnapshot
    suspend fun fetchFuturesContract(symbol: String): FuturesContract
    suspend fun fetchMarketEvents(): List<NewsEventItem>
    fun getTelemetry(): ProviderTelemetry
    fun updateProviderConfig(mode: String, baseUrl: String)
    fun getReconnectAttemptCount(): Int = 0
    suspend fun reconnectFeed() {}
}

/**
 * Provider-independent Indian Market Data Engine.
 * - Connects to Admin-configured Licensed Backend Proxy when active (REAL_TIME).
 * - Otherwise fetches genuine delayed exchange OHLCV data from public NSE/BSE feed endpoints (DELAYED).
 * - Never fabricates random live prices or synthetic option chains; clearly labels DEMO / UNAVAILABLE / DATA PROVIDER NOT CONFIGURED.
 */
class HybridIndianMarketDataProvider(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) : MarketDataProvider {

    private var providerMode: String = "PUBLIC_DELAYED_FEED"
    private var licensedProxyBaseUrl: String = ""

    private val totalRequests = AtomicInteger(0)
    private val failedRequests = AtomicInteger(0)
    private val reconnectAttempts = AtomicInteger(0)
    private val lastLatencyMs = AtomicLong(0L)
    private val rateLimitCooldownUntilMs = AtomicLong(0L)
    private val rateLimitRemainingRef = AtomicReference<String?>(null)
    private val lastErrorRef = AtomicReference<String?>(null)
    private val lastUpdatedIstRef = AtomicReference<String>("Not fetched yet")

    override fun updateProviderConfig(mode: String, baseUrl: String) {
        providerMode = mode
        licensedProxyBaseUrl = baseUrl.trim().trimEnd('/')
    }

    override fun getReconnectAttemptCount(): Int = reconnectAttempts.get()

    override suspend fun reconnectFeed() {
        val attempt = reconnectAttempts.incrementAndGet()
        val backoffMs = 500L * (1L shl min(attempt - 1, 4))
        delay(backoffMs)
        rateLimitCooldownUntilMs.set(0L)
        lastErrorRef.set(null)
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

            if (providerMode == "OFFLINE_REFERENCE") {
                return@withContext unavailableQuote(
                    instrument,
                    nowIst,
                    "DEMO MODE: Provider paused in Offline Reference mode by Admin."
                )
            }

            if (isRateLimitedNow()) {
                return@withContext unavailableQuote(
                    instrument,
                    nowIst,
                    "Rate limit cooldown active (HTTP 429). Reconnecting automatically."
                )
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
        instruments.map { inst ->
            async { fetchQuote(inst, timeframe) }
        }.awaitAll()
    }

    override suspend fun fetchOptionChain(symbol: String): OptionChainSnapshot =
        withContext(Dispatchers.IO) {
            val inst = IndianMarketCatalog.findBySymbol(symbol)
            val spotQuote = inst?.let { fetchQuote(it, Timeframe.M15) }
            val spotPrice = spotQuote?.lastPrice
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())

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
                statusMessage = "DEMO MODE (No Licensed Option-Chain Provider): Live NSE/BSE CE/PE option chain, OI, IV, Greeks, Bid/Ask, PCR, India VIX & Max Pain require an authorized backend feed in Owner Control Centre. Option prices are never fabricated."
            )
        }

    internal fun parseOptionChainJson(
        symbol: String,
        fallbackSpot: Double?,
        jsonBody: String,
        nowIst: String
    ): OptionChainSnapshot {
        val json = JSONObject(jsonBody)
        val strikesArr = json.optJSONArray("strikes")
        val parsedStrikes = mutableListOf<OptionChainStrike>()
        if (strikesArr != null) {
            for (i in 0 until strikesArr.length()) {
                val item = strikesArr.optJSONObject(i) ?: continue
                val strike = item.optDouble("strikePrice", Double.NaN).takeIf { !it.isNaN() } ?: continue
                parsedStrikes.add(
                    OptionChainStrike(
                        strikePrice = strike,
                        callLtp = item.optDouble("callLtp", Double.NaN).takeIf { !it.isNaN() },
                        callOi = item.optLong("callOi", -1L).takeIf { it >= 0 },
                        callChangeOi = item.optLong("callChangeOi", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE },
                        callVolume = item.optLong("callVolume", -1L).takeIf { it >= 0 },
                        callIv = item.optDouble("callIv", Double.NaN).takeIf { !it.isNaN() },
                        callBid = item.optDouble("callBid", Double.NaN).takeIf { !it.isNaN() },
                        callAsk = item.optDouble("callAsk", Double.NaN).takeIf { !it.isNaN() },
                        putLtp = item.optDouble("putLtp", Double.NaN).takeIf { !it.isNaN() },
                        putOi = item.optLong("putOi", -1L).takeIf { it >= 0 },
                        putChangeOi = item.optLong("putChangeOi", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE },
                        putVolume = item.optLong("putVolume", -1L).takeIf { it >= 0 },
                        putIv = item.optDouble("putIv", Double.NaN).takeIf { !it.isNaN() },
                        putBid = item.optDouble("putBid", Double.NaN).takeIf { !it.isNaN() },
                        putAsk = item.optDouble("putAsk", Double.NaN).takeIf { !it.isNaN() },
                        callDelta = item.optDouble("callDelta", Double.NaN).takeIf { !it.isNaN() },
                        callGamma = item.optDouble("callGamma", Double.NaN).takeIf { !it.isNaN() },
                        callTheta = item.optDouble("callTheta", Double.NaN).takeIf { !it.isNaN() },
                        callVega = item.optDouble("callVega", Double.NaN).takeIf { !it.isNaN() },
                        putDelta = item.optDouble("putDelta", Double.NaN).takeIf { !it.isNaN() },
                        putGamma = item.optDouble("putGamma", Double.NaN).takeIf { !it.isNaN() },
                        putTheta = item.optDouble("putTheta", Double.NaN).takeIf { !it.isNaN() },
                        putVega = item.optDouble("putVega", Double.NaN).takeIf { !it.isNaN() },
                        callBidQty = item.optLong("callBidQty", -1L).takeIf { it >= 0 },
                        callAskQty = item.optLong("callAskQty", -1L).takeIf { it >= 0 },
                        putBidQty = item.optLong("putBidQty", -1L).takeIf { it >= 0 },
                        putAskQty = item.optLong("putAskQty", -1L).takeIf { it >= 0 }
                    )
                )
            }
        }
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

        return OptionChainSnapshot(
            underlyingSymbol = symbol,
            spotPrice = json.optDouble("spotPrice", fallbackSpot ?: Double.NaN).takeIf { !it.isNaN() },
            expiryDateIst = json.optString("expiryIst", IndianMarketClock.getNextExpiryIst(symbol)),
            pcr = json.optDouble("pcr", Double.NaN).takeIf { !it.isNaN() },
            maxPainStrike = json.optDouble("maxPain", Double.NaN).takeIf { !it.isNaN() },
            indiaVix = json.optDouble("indiaVix", Double.NaN).takeIf { !it.isNaN() },
            buildupSummary = buildup,
            strikes = parsedStrikes,
            freshness = if (parsedStrikes.isNotEmpty()) DataFreshness.REAL_TIME else DataFreshness.UNAVAILABLE,
            timestampIst = tsIst,
            statusMessage = if (parsedStrikes.isNotEmpty()) {
                "Connected to Licensed F&O Backend Proxy (${parsedStrikes.size} strikes)"
            } else {
                "Licensed proxy returned no active strikes for $symbol."
            },
            exchangeTimestampEpochSec = epochSec,
            contractLotSize = lotSize,
            tickSize = tickSize,
            activeContractsCount = parsedStrikes.size * 2
        )
    }

    override suspend fun fetchFuturesContract(symbol: String): FuturesContract =
        withContext(Dispatchers.IO) {
            val inst = IndianMarketCatalog.findBySymbol(symbol)
            val spotQuote = inst?.let { fetchQuote(it, Timeframe.M15) }
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())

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

            FuturesContract(
                symbol = "$symbol-FUT",
                expiryIst = "Monthly Expiry (Last Thu 15:30 IST)",
                contractPrice = null,
                spotPrice = spotQuote?.lastPrice,
                basis = null,
                openInterest = null,
                volume = spotQuote?.volume,
                buildup = BuildupType.NEUTRAL,
                freshness = DataFreshness.UNAVAILABLE,
                timestampIst = spotQuote?.exchangeTimestampIst ?: nowIst,
                statusMessage = if (providerMode == "LICENSED_PROXY" && !licensedProxyBaseUrl.startsWith("https://")) {
                    "DATA PROVIDER NOT CONFIGURED: Futures contract OI, basis & premium/discount require a licensed exchange derivatives endpoint."
                } else {
                    "DEMO MODE: Futures contract OI, basis & premium/discount require a licensed exchange derivatives feed. Spot reference is fetched from public feed when available."
                }
            )
        }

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
            changeInOi = json.optLong("changeInOi", Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE },
            exchangeTimestampEpochSec = epochSec,
            contractLotSize = lotSize,
            bidPrice = json.optDouble("bidPrice", Double.NaN).takeIf { !it.isNaN() },
            askPrice = json.optDouble("askPrice", Double.NaN).takeIf { !it.isNaN() },
            bidQty = json.optLong("bidQty", -1L).takeIf { it >= 0 },
            askQty = json.optLong("askQty", -1L).takeIf { it >= 0 }
        )
    }

    override suspend fun fetchMarketEvents(): List<NewsEventItem> =
        withContext(Dispatchers.IO) {
            if (providerMode != "LICENSED_PROXY" || !licensedProxyBaseUrl.startsWith("https://")) {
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
        val remaining = rateLimitRemainingRef.get()
            ?: if (providerMode == "LICENSED_PROXY") "Managed by Backend" else "Public Delayed Feed"
        return ProviderTelemetry(
            providerMode = providerMode,
            endpointConfigured = licensedProxyBaseUrl.startsWith("https://"),
            totalRequests = total,
            failedRequests = failed,
            lastLatencyMs = lastLatencyMs.get(),
            rateLimitRemaining = remaining,
            lastUpdatedIst = lastUpdatedIstRef.get(),
            connectionStatus = when {
                providerMode == "LICENSED_PROXY" && !licensedProxyBaseUrl.startsWith("https://") -> "Not Configured"
                isRateLimitedNow() -> "Rate-Limited (Cooldown)"
                total == 0 -> "Idle (Awaiting First Sync)"
                failed < total -> "Connected (${total - failed}/$total OK)"
                else -> "Degraded / Offline"
            },
            lastError = lastErrorRef.get()
        )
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

    private fun fetchFromPublicDelayedFeed(
        instrument: Instrument,
        timeframe: Timeframe,
        nowIst: String
    ): MarketQuote {
        val start = System.currentTimeMillis()
        totalRequests.incrementAndGet()
        val encodedTicker = java.net.URLEncoder.encode(instrument.feedTicker, "UTF-8")
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/$encodedTicker?interval=${timeframe.apiInterval}&range=${timeframe.apiRange}"

        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "SignaloraAI-Android/1.0")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                lastLatencyMs.set(System.currentTimeMillis() - start)
                if (!response.isSuccessful) {
                    failedRequests.incrementAndGet()
                    val msg = "Feed HTTP ${response.code}"
                    lastErrorRef.set(msg)
                    return unavailableQuote(instrument, nowIst, msg)
                }

                val body = response.body?.string()
                if (body.isNullOrBlank()) {
                    failedRequests.incrementAndGet()
                    return unavailableQuote(instrument, nowIst, "Empty response from market feed.")
                }

                val parsed = parseYahooChartResponse(instrument, body, nowIst)
                lastUpdatedIstRef.set(nowIst)
                lastErrorRef.set(null)
                parsed
            }
        } catch (e: Exception) {
            failedRequests.incrementAndGet()
            lastLatencyMs.set(System.currentTimeMillis() - start)
            val errMsg = e.localizedMessage ?: "Network unavailable"
            lastErrorRef.set(errMsg)
            unavailableQuote(instrument, nowIst, errMsg)
        }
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
            sourceLabel = "DEMO / OFFLINE (No Licensed/Live Connection)",
            candles = emptyList(),
            errorMessage = error
        )
    }
}
