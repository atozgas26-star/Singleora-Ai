package com.example.data.market

import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.GreeksSource
import com.example.domain.model.Instrument
import com.example.domain.model.MarketQuote
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Hard compile-time and runtime safeguard enforcing research-only operation.
 * SIGNALORA AI must NEVER place, modify, cancel, or execute broker trading orders.
 */
object OrderExecutionGuard {
    private val PROHIBITED_DHAN_PATHS = listOf(
        "/orders",
        "/super/orders",
        "/forever",
        "/edis",
        "/killswitch",
        "/positions/convert",
        "/sliceorder",
        "/tradebook",
        "/placeorder",
        "/modifyorder",
        "/cancelorder",
        "/execute"
    )

    fun assertReadOnlyMarketDataPath(urlOrPath: String) {
        val lower = urlOrPath.lowercase(Locale.US)
        for (blocked in PROHIBITED_DHAN_PATHS) {
            if (lower.contains(blocked)) {
                throw SecurityException(
                    "ORDER EXECUTION PROHIBITED: SIGNALORA AI is strictly a research-only application. Blocked endpoint '$blocked'."
                )
            }
        }
    }

    fun isOrderExecutionEnabled(): Boolean = false

    fun attemptPlaceOrderBlocked(): Result<Nothing> = Result.failure(
        UnsupportedOperationException(
            "ORDER EXECUTION PERMANENTLY DISABLED: SIGNALORA AI generates market research signals only and never executes broker orders."
        )
    )
}

enum class DhanAuthState {
    NOT_CONFIGURED,
    AUTHENTICATED_DATA_ACTIVE,
    AUTHENTICATED_DATA_PLAN_INACTIVE,
    INVALID_TOKEN,
    TOKEN_EXPIRED,
    RATE_LIMITED,
    UNREACHABLE
}

data class DhanProfileVerification(
    val ok: Boolean,
    val authState: DhanAuthState,
    val code: String,
    val message: String,
    val latencyMs: Long,
    val dhanClientId: String? = null,
    val tokenValidity: String = "Unknown",
    val dataPlanStatus: String = "Not verified",
    val activeSegments: String = "",
    val hasActiveDataApiSubscription: Boolean = false
)

/**
 * Official DhanHQ API V2 Market-Data Service (REST).
 *
 * Strictly implements read-only market-data endpoints per https://docs.dhanhq.co/docs/api/dhanhq-api:
 * - GET  /profile                (verify token validity & Data API subscription separately from Trading API)
 * - POST /marketfeed/quote       (live market snapshot: LTP, LTT, OHLC, prev close, volume, ATP, buy/sell qty, OI, depth)
 * - POST /optionchain            (option chain: strikes, CE/PE LTP, OI, prev OI, volume, IV, Greeks, bid/ask)
 * - POST /optionchain/expirylist (exchange-authoritative contract expiries)
 * - POST /charts/intraday        (intraday OHLC candles)
 * - POST /charts/historical      (daily historical OHLC candles)
 *
 * Also supports Owner's secure server-side HTTPS backend relay (keeping Dhan credentials on the server).
 * NEVER invokes order APIs, NEVER fabricates prices, NEVER assumes Trading API includes Data API.
 */
class DhanMarketDataService(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build(),
    private val instrumentMasterRepository: InstrumentMasterRepository = InstrumentMasterRepository()
) {
    companion object {
        const val OFFICIAL_DHAN_REST_URL = "https://api.dhan.co/v2"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun isOfficialDhanRestHost(baseUrl: String): Boolean =
            baseUrl.lowercase(Locale.US).contains("api.dhan.co")

        fun parseEpochSeconds(raw: Any?): Long? {
            when (raw) {
                is Number -> {
                    val v = raw.toLong()
                    if (v <= 0L) return null
                    return if (v > 10_000_000_000L) v / 1000L else v
                }
                is String -> {
                    val trimmed = raw.trim()
                    if (trimmed.isEmpty()) return null
                    trimmed.toLongOrNull()?.let { v ->
                        if (v <= 0L) return null
                        return if (v > 10_000_000_000L) v / 1000L else v
                    }
                    val formats = listOf(
                        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                        "yyyy-MM-dd'T'HH:mm:ssXXX",
                        "yyyy-MM-dd HH:mm:ss",
                        "dd/MM/yyyy HH:mm:ss",
                        "dd/MM/yyyy HH:mm"
                    )
                    for (pattern in formats) {
                        val parsed = runCatching {
                            SimpleDateFormat(pattern, Locale.US).apply {
                                timeZone = TimeZone.getTimeZone("Asia/Kolkata")
                            }.parse(trimmed)?.time
                        }.getOrNull()
                        if (parsed != null && parsed > 0L) return parsed / 1000L
                    }
                }
            }
            return null
        }

        fun isTokenValidityExpired(tokenValidity: String?, nowEpochMs: Long = System.currentTimeMillis()): Boolean {
            if (tokenValidity.isNullOrBlank()) return false
            val tsSec = parseEpochSeconds(tokenValidity) ?: return false
            return (tsSec * 1000L) < nowEpochMs
        }

        /**
         * Parses DhanHQ `/profile` JSON payload and distinguishes:
         * - Valid token with Active Data API plan (`dataPlan == "Active"`)
         * - Valid token where Data API subscription is INACTIVE (Trading API alone does NOT grant Data API)
         * - Expired `tokenValidity` timestamp
         */
        fun parseDhanProfileResponse(
            httpCode: Int,
            body: String,
            latencyMs: Long,
            nowEpochMs: Long = System.currentTimeMillis()
        ): DhanProfileVerification {
            val json = runCatching { JSONObject(body) }.getOrNull()
            val errCode = json?.optString("errorCode", "").orEmpty().uppercase(Locale.US)
            val errMsg = json?.optString("errorMessage", "").orEmpty()
                .ifBlank { json?.optString("internalErrorMessage", "").orEmpty() }

            if (httpCode == 401 || errCode == "DH-901" || errMsg.contains("expired", ignoreCase = true)) {
                val isExpired = errMsg.contains("expired", ignoreCase = true) || errCode == "DH-901"
                return DhanProfileVerification(
                    ok = false,
                    authState = if (isExpired) DhanAuthState.TOKEN_EXPIRED else DhanAuthState.INVALID_TOKEN,
                    code = if (isExpired) "TOKEN_EXPIRED" else "INVALID_TOKEN",
                    message = if (isExpired) {
                        "DhanHQ access token expired or invalid ($errCode HTTP $httpCode). Refresh token in Owner Control Centre."
                    } else {
                        "DhanHQ rejected credentials (HTTP $httpCode): ${errMsg.ifBlank { "Invalid access token or client ID" }}."
                    },
                    latencyMs = latencyMs,
                    tokenValidity = if (isExpired) "EXPIRED" else "INVALID",
                    dataPlanStatus = "Authentication Failed"
                )
            }
            if (httpCode == 403 || errCode == "DH-902") {
                return DhanProfileVerification(
                    ok = false,
                    authState = DhanAuthState.INVALID_TOKEN,
                    code = "AUTHENTICATION_FAILED",
                    message = "DhanHQ access denied (HTTP $httpCode $errCode): Verify Dhan Data API permissions.",
                    latencyMs = latencyMs,
                    tokenValidity = "REJECTED",
                    dataPlanStatus = "Access Denied"
                )
            }
            if (httpCode == 429 || errCode == "DH-904") {
                return DhanProfileVerification(
                    ok = false,
                    authState = DhanAuthState.RATE_LIMITED,
                    code = "RATE_LIMITED",
                    message = "DhanHQ rate limit exceeded (HTTP 429 / DH-904). Backing off automatically.",
                    latencyMs = latencyMs,
                    dataPlanStatus = "Rate Limited"
                )
            }
            if (httpCode !in 200..299 || json == null) {
                return DhanProfileVerification(
                    ok = false,
                    authState = DhanAuthState.UNREACHABLE,
                    code = "HTTP_$httpCode",
                    message = "DhanHQ API error (HTTP $httpCode): ${errMsg.ifBlank { body.take(120) }}",
                    latencyMs = latencyMs,
                    dataPlanStatus = "HTTP $httpCode Error"
                )
            }

            val clientId = json.optString("dhanClientId", "").ifBlank { null }
            val tokenValidity = json.optString("tokenValidity", "").ifBlank { "Active" }
            val activeSegment = json.optString("activeSegment", "").ifBlank { "NSE/BSE" }
            val dataPlan = json.optString("dataPlan", "").ifBlank { "Inactive" }
            val dataValidity = json.optString("dataValidity", "")

            if (isTokenValidityExpired(tokenValidity, nowEpochMs)) {
                return DhanProfileVerification(
                    ok = false,
                    authState = DhanAuthState.TOKEN_EXPIRED,
                    code = "TOKEN_EXPIRED",
                    message = "DhanHQ token validity expired ($tokenValidity). Generate a fresh token.",
                    latencyMs = latencyMs,
                    dhanClientId = clientId,
                    tokenValidity = "EXPIRED ($tokenValidity)",
                    dataPlanStatus = "Data API: $dataPlan",
                    activeSegments = activeSegment,
                    hasActiveDataApiSubscription = false
                )
            }

            val dataActive = dataPlan.equals("Active", ignoreCase = true) ||
                dataPlan.equals("Subscribed", ignoreCase = true) ||
                dataPlan.equals("Live", ignoreCase = true)

            if (!dataActive) {
                return DhanProfileVerification(
                    ok = false,
                    authState = DhanAuthState.AUTHENTICATED_DATA_PLAN_INACTIVE,
                    code = "DATA_API_SUBSCRIPTION_REQUIRED",
                    message = "DhanHQ authenticated, but Data API subscription is '$dataPlan'. Trading API alone does not include Dhan Market Data API.",
                    latencyMs = latencyMs,
                    dhanClientId = clientId,
                    tokenValidity = "Valid until $tokenValidity",
                    dataPlanStatus = "DATA API INACTIVE ($dataPlan) — Subscription Required",
                    activeSegments = activeSegment,
                    hasActiveDataApiSubscription = false
                )
            }

            val planLabel = buildString {
                append("Data API Active ($activeSegment)")
                if (dataValidity.isNotBlank()) append(" • Valid: $dataValidity")
            }
            return DhanProfileVerification(
                ok = true,
                authState = DhanAuthState.AUTHENTICATED_DATA_ACTIVE,
                code = "LIVE_AUTHENTICATED",
                message = "DhanHQ API v2 authenticated • $planLabel (${latencyMs}ms).",
                latencyMs = latencyMs,
                dhanClientId = clientId,
                tokenValidity = "Valid until $tokenValidity",
                dataPlanStatus = planLabel,
                activeSegments = activeSegment,
                hasActiveDataApiSubscription = true
            )
        }

        /**
         * Parses official DhanHQ V2 `POST /marketfeed/quote` JSON response.
         * Extracts LTP, LTT, OHLC, prev close, volume, average traded price, buy/sell qty, OI, and top bid/ask depth.
         */
        fun parseDhanQuoteResponse(
            instrument: Instrument,
            segment: String,
            securityId: String,
            jsonBody: String,
            nowIst: String,
            localReceiptEpochMs: Long = System.currentTimeMillis()
        ): MarketQuote? {
            val root = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
            val segObj = root.optJSONObject("data")?.optJSONObject(segment) ?: return null
            val item = segObj.optJSONObject(securityId) ?: return null

            val ltp = item.optDouble("last_price", Double.NaN).takeIf { !it.isNaN() && it > 0.0 } ?: return null
            val ohlc = item.optJSONObject("ohlc")
            val open = ohlc?.optDouble("open", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 }
            val high = ohlc?.optDouble("high", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 }
            val low = ohlc?.optDouble("low", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 }
            val prevClose = ohlc?.optDouble("close", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 }
            val volume = item.optLong("volume", -1L).takeIf { it >= 0L }
            val avgPrice = item.optDouble("average_price", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            val buyQty = item.optLong("buy_quantity", -1L).takeIf { it >= 0L }
            val sellQty = item.optLong("sell_quantity", -1L).takeIf { it >= 0L }
            val oi = item.optLong("oi", -1L).takeIf { it >= 0L }

            val depth = item.optJSONObject("depth")
            val topBuy = depth?.optJSONArray("buy")?.optJSONObject(0)
            val topSell = depth?.optJSONArray("sell")?.optJSONObject(0)
            val bidPrice = topBuy?.optDouble("price", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 }
            val bidQty = topBuy?.optLong("quantity", -1L)?.takeIf { it >= 0L }
            val askPrice = topSell?.optDouble("price", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 }
            val askQty = topSell?.optLong("quantity", -1L)?.takeIf { it >= 0L }

            val tsSec = parseEpochSeconds(item.opt("last_trade_time"))
                ?: parseEpochSeconds(item.opt("timestamp"))
            val chgPct = if (prevClose != null) {
                (((ltp - prevClose) / prevClose) * 10000.0).roundToInt() / 100.0
            } else null

            return MarketQuote(
                instrument = instrument,
                lastPrice = ltp,
                open = open,
                high = high,
                low = low,
                previousClose = prevClose,
                volume = volume,
                changePercent = chgPct,
                exchangeTimestampEpochSec = tsSec,
                exchangeTimestampIst = tsSec?.let { IndianMarketClock.formatIstShort(it * 1000L) } ?: "Exchange timestamp unavailable",
                fetchedAtIst = nowIst,
                freshness = if (tsSec != null && tsSec > 0L) DataFreshness.REAL_TIME else DataFreshness.UNAVAILABLE,
                sourceLabel = "DhanHQ API v2 (${instrument.exchange.name})",
                averageTradedPrice = avgPrice,
                buyQuantity = buyQty,
                sellQuantity = sellQty,
                openInterest = oi,
                bestBidPrice = bidPrice,
                bestBidQty = bidQty,
                bestAskPrice = askPrice,
                bestAskQty = askQty,
                localReceiptEpochMs = localReceiptEpochMs
            )
        }

        /**
         * Parses official DhanHQ V2 `POST /optionchain` JSON response.
         * Never fabricates missing Greeks, OI changes, or strikes.
         */
        fun parseDhanOptionChainResponse(
            symbol: String,
            expiryDate: String?,
            fallbackSpot: Double?,
            jsonBody: String,
            nowIst: String,
            availableExpiries: List<String> = emptyList(),
            verifiedLotSize: Int? = null,
            nowEpochSec: Long = System.currentTimeMillis() / 1000L
        ): OptionChainSnapshot {
            val root = runCatching { JSONObject(jsonBody) }.getOrNull() ?: JSONObject()
            val data = root.optJSONObject("data") ?: JSONObject()
            val spot = data.optDouble("last_price", fallbackSpot ?: Double.NaN)
                .takeIf { !it.isNaN() && it > 0.0 }
            val oc = data.optJSONObject("oc") ?: JSONObject()
            val strikes = mutableListOf<OptionChainStrike>()
            var totalCallOi = 0L
            var totalPutOi = 0L
            var totalCallChgOi = 0L
            var totalPutChgOi = 0L
            var anyGreeks = false

            oc.keys().forEach { strikeKey ->
                val strike = strikeKey.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return@forEach
                val row = oc.optJSONObject(strikeKey) ?: return@forEach
                val ce = row.optJSONObject("ce")
                val pe = row.optJSONObject("pe")
                val ceG = ce?.optJSONObject("greeks")
                val peG = pe?.optJSONObject("greeks")

                val callOi = ce?.optLong("oi", -1L)?.takeIf { it >= 0L }
                val callPrevOi = ce?.optLong("previous_oi", -1L)?.takeIf { it >= 0L }
                val callChgOi = if (callOi != null && callPrevOi != null) callOi - callPrevOi else null

                val putOi = pe?.optLong("oi", -1L)?.takeIf { it >= 0L }
                val putPrevOi = pe?.optLong("previous_oi", -1L)?.takeIf { it >= 0L }
                val putChgOi = if (putOi != null && putPrevOi != null) putOi - putPrevOi else null

                totalCallOi += callOi ?: 0L
                totalPutOi += putOi ?: 0L
                totalCallChgOi += callChgOi ?: 0L
                totalPutChgOi += putChgOi ?: 0L

                val cDelta = ceG?.optDouble("delta", Double.NaN)?.takeIf { !it.isNaN() }
                val pDelta = peG?.optDouble("delta", Double.NaN)?.takeIf { !it.isNaN() }
                val hasRowGreeks = cDelta != null || pDelta != null
                if (hasRowGreeks) anyGreeks = true

                strikes.add(
                    OptionChainStrike(
                        strikePrice = strike,
                        callLtp = ce?.optDouble("last_price", Double.NaN)?.takeIf { !it.isNaN() && it >= 0.0 },
                        callOi = callOi,
                        callChangeOi = callChgOi,
                        callVolume = ce?.optLong("volume", -1L)?.takeIf { it >= 0L },
                        callIv = ce?.optDouble("implied_volatility", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 },
                        callBid = ce?.optDouble("top_bid_price", Double.NaN)?.takeIf { !it.isNaN() && it >= 0.0 },
                        callAsk = ce?.optDouble("top_ask_price", Double.NaN)?.takeIf { !it.isNaN() && it >= 0.0 },
                        putLtp = pe?.optDouble("last_price", Double.NaN)?.takeIf { !it.isNaN() && it >= 0.0 },
                        putOi = putOi,
                        putChangeOi = putChgOi,
                        putVolume = pe?.optLong("volume", -1L)?.takeIf { it >= 0L },
                        putIv = pe?.optDouble("implied_volatility", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 },
                        putBid = pe?.optDouble("top_bid_price", Double.NaN)?.takeIf { !it.isNaN() && it >= 0.0 },
                        putAsk = pe?.optDouble("top_ask_price", Double.NaN)?.takeIf { !it.isNaN() && it >= 0.0 },
                        callDelta = cDelta,
                        callGamma = ceG?.optDouble("gamma", Double.NaN)?.takeIf { !it.isNaN() },
                        callTheta = ceG?.optDouble("theta", Double.NaN)?.takeIf { !it.isNaN() },
                        callVega = ceG?.optDouble("vega", Double.NaN)?.takeIf { !it.isNaN() },
                        putDelta = pDelta,
                        putGamma = peG?.optDouble("gamma", Double.NaN)?.takeIf { !it.isNaN() },
                        putTheta = peG?.optDouble("theta", Double.NaN)?.takeIf { !it.isNaN() },
                        putVega = peG?.optDouble("vega", Double.NaN)?.takeIf { !it.isNaN() },
                        callBidQty = ce?.optLong("top_bid_quantity", -1L)?.takeIf { it >= 0L },
                        callAskQty = ce?.optLong("top_ask_quantity", -1L)?.takeIf { it >= 0L },
                        putBidQty = pe?.optLong("top_bid_quantity", -1L)?.takeIf { it >= 0L },
                        putAskQty = pe?.optLong("top_ask_quantity", -1L)?.takeIf { it >= 0L },
                        greeksSource = if (hasRowGreeks) GreeksSource.PROVIDER_SUPPLIED else GreeksSource.UNAVAILABLE
                    )
                )
            }

            val sorted = strikes.sortedBy { it.strikePrice }
            val pcr = if (totalCallOi > 0L && totalPutOi > 0L) {
                ((totalPutOi.toDouble() / totalCallOi.toDouble()) * 100.0).roundToInt() / 100.0
            } else null

            val buildup = when {
                totalPutChgOi > totalCallChgOi && totalPutChgOi > 0L -> BuildupType.LONG_BUILDUP
                totalCallChgOi > totalPutChgOi && totalCallChgOi > 0L -> BuildupType.SHORT_BUILDUP
                totalCallChgOi < 0L && totalPutChgOi >= 0L -> BuildupType.SHORT_COVERING
                totalPutChgOi < 0L && totalCallChgOi >= 0L -> BuildupType.LONG_UNWINDING
                else -> BuildupType.NEUTRAL
            }

            val resolvedExpiry = expiryDate?.takeIf { it.isNotBlank() }
                ?: availableExpiries.firstOrNull()
                ?: ""

            return OptionChainSnapshot(
                underlyingSymbol = symbol,
                spotPrice = spot,
                expiryDateIst = resolvedExpiry.ifBlank { "UNAVAILABLE" },
                pcr = pcr,
                maxPainStrike = HybridIndianMarketDataProvider.calculateMaxPainStrike(sorted),
                indiaVix = null,
                buildupSummary = buildup,
                strikes = sorted,
                freshness = if (sorted.isNotEmpty() && spot != null) DataFreshness.REAL_TIME else DataFreshness.UNAVAILABLE,
                timestampIst = nowIst,
                statusMessage = if (sorted.isNotEmpty()) {
                    "Connected to DhanHQ API v2 Option Chain (${sorted.size} strikes)"
                } else {
                    "DhanHQ returned no active option strikes for $symbol."
                },
                exchangeTimestampEpochSec = if (sorted.isNotEmpty()) nowEpochSec else null,
                contractLotSize = verifiedLotSize,
                activeContractsCount = sorted.size * 2,
                availableExpiries = availableExpiries,
                greeksSource = if (anyGreeks) GreeksSource.PROVIDER_SUPPLIED else GreeksSource.UNAVAILABLE
            )
        }

        /**
         * Parses official DhanHQ V2 `/charts/intraday` or `/charts/historical` OHLC arrays.
         */
        fun parseDhanCandlesResponse(jsonBody: String): List<OhlcCandle> {
            val root = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return emptyList()
            val opens = root.optJSONArray("open") ?: return emptyList()
            val highs = root.optJSONArray("high") ?: return emptyList()
            val lows = root.optJSONArray("low") ?: return emptyList()
            val closes = root.optJSONArray("close") ?: return emptyList()
            val volumes = root.optJSONArray("volume")
            val timestamps = root.optJSONArray("timestamp") ?: return emptyList()

            val count = minOf(opens.length(), highs.length(), lows.length(), closes.length(), timestamps.length())
            val out = ArrayList<OhlcCandle>(count)
            for (i in 0 until count) {
                val o = opens.optDouble(i, Double.NaN)
                val h = highs.optDouble(i, Double.NaN)
                val l = lows.optDouble(i, Double.NaN)
                val c = closes.optDouble(i, Double.NaN)
                val ts = timestamps.optLong(i, 0L)
                val v = volumes?.optLong(i, 0L) ?: 0L
                if (o.isNaN() || h.isNaN() || l.isNaN() || c.isNaN() || c <= 0.0 || ts <= 0L) continue
                out.add(OhlcCandle(ts, o, h, l, c, v.coerceAtLeast(0L)))
            }
            return out
        }

        fun parseDhanExpiryListResponse(jsonBody: String): List<String> {
            val arr = runCatching { JSONObject(jsonBody).optJSONArray("data") }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    arr.optString(i).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }.distinct().sorted()
        }
    }

    fun verifyProfileAndSubscription(
        restBaseUrl: String,
        clientId: String,
        accessToken: String
    ): DhanProfileVerification {
        val base = restBaseUrl.trim().trimEnd('/')
        if (!base.startsWith("https://", ignoreCase = true)) {
            return DhanProfileVerification(
                ok = false,
                authState = DhanAuthState.NOT_CONFIGURED,
                code = "CONNECTION_NOT_CONFIGURED",
                message = "DhanHQ REST endpoint not configured. Use https://api.dhan.co/v2 or your secure HTTPS backend.",
                latencyMs = 0L
            )
        }
        val isOfficial = isOfficialDhanRestHost(base)
        if (isOfficial && (clientId.isBlank() || accessToken.isBlank())) {
            return DhanProfileVerification(
                ok = false,
                authState = DhanAuthState.NOT_CONFIGURED,
                code = "CONNECTION_NOT_CONFIGURED",
                message = "CONNECTION NOT CONFIGURED: Configure Dhan Client ID & Access Token (or a secure Dhan HTTPS backend) in Owner Control Centre.",
                latencyMs = 0L
            )
        }

        val url = if (isOfficial) "$base/profile" else "$base/api/v1/health"
        OrderExecutionGuard.assertReadOnlyMarketDataPath(url)

        val start = System.currentTimeMillis()
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .apply {
                if (accessToken.isNotBlank()) header("access-token", accessToken)
                if (clientId.isNotBlank()) header("client-id", clientId)
                if (!isOfficial && accessToken.isNotBlank()) header("Authorization", "Bearer $accessToken")
            }
            .get()
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                parseDhanProfileResponse(resp.code, body, latency)
            }
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            DhanProfileVerification(
                ok = false,
                authState = DhanAuthState.UNREACHABLE,
                code = "UNREACHABLE",
                message = e.localizedMessage ?: "Unable to connect to DhanHQ REST service",
                latencyMs = latency,
                dataPlanStatus = "Provider Unreachable"
            )
        }
    }

    fun fetchMarketQuote(
        restBaseUrl: String,
        clientId: String,
        accessToken: String,
        instrument: Instrument,
        nowIst: String
    ): Pair<MarketQuote?, String?> {
        val base = restBaseUrl.trim().trimEnd('/')
        val mapping = instrumentMasterRepository.resolveBySymbol(instrument.symbol)
            ?: return null to "INSTRUMENT_MAPPING_FAILED: Official Dhan security ID not mapped for ${instrument.symbol}. Run Refresh Instruments."

        val isOfficial = isOfficialDhanRestHost(base)
        val url = if (isOfficial) "$base/marketfeed/quote" else "$base/api/v1/dhan/quote"
        OrderExecutionGuard.assertReadOnlyMarketDataPath(url)

        val payload = JSONObject()
            .put(mapping.exchangeSegment, JSONArray().put(mapping.securityId))
            .toString()

        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .apply {
                if (accessToken.isNotBlank()) header("access-token", accessToken)
                if (clientId.isNotBlank()) header("client-id", clientId)
                if (!isOfficial && accessToken.isNotBlank()) header("Authorization", "Bearer $accessToken")
            }
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                when {
                    resp.code == 401 -> null to "TOKEN_EXPIRED (HTTP 401): DhanHQ access token invalid or expired."
                    resp.code == 403 -> null to "DATA_API_SUBSCRIPTION_REQUIRED (HTTP 403): Verify active Dhan Data API plan."
                    resp.code == 429 -> null to "RATE_LIMITED (HTTP 429): DhanHQ API rate limit active."
                    !resp.isSuccessful || body.isBlank() -> null to "DhanHQ Quote HTTP ${resp.code}"
                    else -> {
                        val parsed = parseDhanQuoteResponse(
                            instrument = instrument,
                            segment = mapping.exchangeSegment,
                            securityId = mapping.securityId.toString(),
                            jsonBody = body,
                            nowIst = nowIst
                        )
                        if (parsed != null) parsed to null else null to "DhanHQ quote payload missing valid LTP for ${instrument.symbol}"
                    }
                }
            }
        }.getOrElse { null to "DhanHQ REST error: ${it.localizedMessage}" }
    }

    fun fetchExpiryList(
        restBaseUrl: String,
        clientId: String,
        accessToken: String,
        symbol: String
    ): Pair<List<String>, String?> {
        val base = restBaseUrl.trim().trimEnd('/')
        val mapping = instrumentMasterRepository.resolveBySymbol(symbol)
            ?: return emptyList<String>() to "INSTRUMENT_MAPPING_FAILED: Dhan underlying not mapped for $symbol."

        val isOfficial = isOfficialDhanRestHost(base)
        val url = if (isOfficial) "$base/optionchain/expirylist" else "$base/api/v1/dhan/optionchain/expirylist"
        OrderExecutionGuard.assertReadOnlyMarketDataPath(url)

        val payload = JSONObject()
            .put("UnderlyingScrip", mapping.securityId)
            .put("UnderlyingSeg", mapping.exchangeSegment)
            .toString()

        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .apply {
                if (accessToken.isNotBlank()) header("access-token", accessToken)
                if (clientId.isNotBlank()) header("client-id", clientId)
                if (!isOfficial && accessToken.isNotBlank()) header("Authorization", "Bearer $accessToken")
            }
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful || body.isBlank()) {
                    return@use emptyList<String>() to "DhanHQ Expiry List HTTP ${resp.code}"
                }
                parseDhanExpiryListResponse(body) to null
            }
        }.getOrElse { emptyList<String>() to "DhanHQ Expiry List error: ${it.localizedMessage}" }
    }

    fun fetchOptionChain(
        restBaseUrl: String,
        clientId: String,
        accessToken: String,
        symbol: String,
        expiryDate: String?,
        fallbackSpot: Double?,
        nowIst: String
    ): Pair<OptionChainSnapshot?, String?> {
        val base = restBaseUrl.trim().trimEnd('/')
        val mapping = instrumentMasterRepository.resolveBySymbol(symbol)
            ?: return null to "INSTRUMENT_MAPPING_FAILED: Dhan option-chain underlying not mapped for $symbol."

        val (expiries, _) = fetchExpiryList(base, clientId, accessToken, symbol)
        val masterExpiries = instrumentMasterRepository.getAvailableExpiries(symbol)
        val combinedExpiries = (expiries + masterExpiries).distinct().sorted()
        val effectiveExpiry = expiryDate?.takeIf { it.isNotBlank() } ?: combinedExpiries.firstOrNull()
            ?: return null to "INVALID_EXPIRY: No verified exchange contract expiry available from DhanHQ for $symbol."

        val isOfficial = isOfficialDhanRestHost(base)
        val url = if (isOfficial) "$base/optionchain" else "$base/api/v1/dhan/optionchain"
        OrderExecutionGuard.assertReadOnlyMarketDataPath(url)

        val payload = JSONObject()
            .put("UnderlyingScrip", mapping.securityId)
            .put("UnderlyingSeg", mapping.exchangeSegment)
            .put("Expiry", effectiveExpiry)
            .toString()

        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .apply {
                if (accessToken.isNotBlank()) header("access-token", accessToken)
                if (clientId.isNotBlank()) header("client-id", clientId)
                if (!isOfficial && accessToken.isNotBlank()) header("Authorization", "Bearer $accessToken")
            }
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                when {
                    resp.code == 401 -> null to "TOKEN_EXPIRED (HTTP 401): DhanHQ Option Chain token invalid or expired."
                    resp.code == 403 -> null to "DATA_API_SUBSCRIPTION_REQUIRED (HTTP 403): Dhan Data API required for Option Chain."
                    resp.code == 429 -> null to "RATE_LIMITED (HTTP 429): DhanHQ Option Chain rate limit."
                    !resp.isSuccessful || body.isBlank() -> null to "DhanHQ Option Chain HTTP ${resp.code}"
                    else -> {
                        val verifiedLot = instrumentMasterRepository.getVerifiedLotSize(symbol)
                        parseDhanOptionChainResponse(
                            symbol = symbol,
                            expiryDate = effectiveExpiry,
                            fallbackSpot = fallbackSpot,
                            jsonBody = body,
                            nowIst = nowIst,
                            availableExpiries = combinedExpiries,
                            verifiedLotSize = verifiedLot
                        ) to null
                    }
                }
            }
        }.getOrElse { null to "DhanHQ Option Chain error: ${it.localizedMessage}" }
    }

    fun fetchCandles(
        restBaseUrl: String,
        clientId: String,
        accessToken: String,
        instrument: Instrument,
        timeframe: Timeframe
    ): List<OhlcCandle> {
        val base = restBaseUrl.trim().trimEnd('/')
        val mapping = instrumentMasterRepository.resolveBySymbol(instrument.symbol) ?: return emptyList()
        val isOfficial = isOfficialDhanRestHost(base)
        val isIntraday = timeframe.isIntraday
        val url = when {
            isOfficial && isIntraday -> "$base/charts/intraday"
            isOfficial -> "$base/charts/historical"
            isIntraday -> "$base/api/v1/dhan/charts/intraday"
            else -> "$base/api/v1/dhan/charts/historical"
        }
        OrderExecutionGuard.assertReadOnlyMarketDataPath(url)

        val nowMs = System.currentTimeMillis()
        val istFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = IndianMarketClock.IST_TIMEZONE
        }
        val toDate = istFmt.format(Date(nowMs))
        val lookbackDays = if (isIntraday) 5L else 180L
        val fromDate = istFmt.format(Date(nowMs - lookbackDays * 86_400_000L))

        val payload = JSONObject()
            .put("securityId", mapping.securityId.toString())
            .put("exchangeSegment", mapping.exchangeSegment)
            .put("instrument", mapping.instrumentType)
            .put("fromDate", fromDate)
            .put("toDate", toDate)
            .apply {
                if (isIntraday) {
                    val intervalMin = when (timeframe) {
                        Timeframe.M1 -> "1"
                        Timeframe.M3, Timeframe.M5 -> "5"
                        Timeframe.M15 -> "15"
                        Timeframe.M30 -> "25"
                        else -> "60"
                    }
                    put("interval", intervalMin)
                }
            }
            .toString()

        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .apply {
                if (accessToken.isNotBlank()) header("access-token", accessToken)
                if (clientId.isNotBlank()) header("client-id", clientId)
                if (!isOfficial && accessToken.isNotBlank()) header("Authorization", "Bearer $accessToken")
            }
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                parseDhanCandlesResponse(resp.body?.string().orEmpty())
            }
        }.getOrDefault(emptyList())
    }
}
