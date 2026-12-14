package com.example.domain.validation

import com.example.data.market.DhanAuthState
import com.example.data.market.DhanProfileVerification
import com.example.data.market.InstrumentMasterRepository
import com.example.data.market.OrderExecutionGuard
import com.example.data.market.WebSocketFeedMetrics
import com.example.data.market.WebSocketFeedState
import com.example.domain.model.DataFreshness
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.ProviderTelemetry
import com.example.domain.time.IndianMarketClock
import java.text.SimpleDateFormat
import java.util.Locale

enum class DataValidationFailureType(val code: String, val label: String) {
    CONNECTION_NOT_CONFIGURED("CONNECTION_NOT_CONFIGURED", "Connection Not Configured"),
    WEBSOCKET_DISCONNECTED("WEBSOCKET_DISCONNECTED", "WebSocket Disconnected"),
    TOKEN_EXPIRED("TOKEN_EXPIRED", "DhanHQ Access Token Expired"),
    DATA_API_INACTIVE("DATA_API_INACTIVE", "Dhan Data API Subscription Inactive"),
    STALE_DATA("STALE_DATA", "Stale Market Data"),
    INSTRUMENT_MAPPING_FAILED("INSTRUMENT_MAPPING_FAILED", "Instrument Mapping Failed"),
    MISSING_OPTION_CHAIN("MISSING_OPTION_CHAIN", "Missing Option Chain"),
    INVALID_EXPIRY("INVALID_EXPIRY", "Invalid Contract Expiry"),
    INCONSISTENT_PRICES("INCONSISTENT_PRICES", "Inconsistent Prices / Greeks"),
    REST_API_FAILURE("REST_API_FAILURE", "REST API Failure"),
    MARKET_CLOSED("MARKET_CLOSED", "Market Closed"),
    EXCHANGE_HOLIDAY("EXCHANGE_HOLIDAY", "Exchange Holiday")
}

data class ValidationIssue(
    val type: DataValidationFailureType,
    val severity: String, // "BLOCKING" or "WARNING"
    val message: String,
    val symbol: String? = null
)

data class MarketDataValidationReport(
    val isValidForActionableSignals: Boolean,
    val isOrderExecutionDisabled: Boolean = !OrderExecutionGuard.isOrderExecutionEnabled(),
    val marketStatus: MarketStatus,
    val issues: List<ValidationIssue>,
    val validatedAtIst: String,
    val summary: String
) {
    val blockingIssues: List<ValidationIssue>
        get() = issues.filter { it.severity == "BLOCKING" }

    val primaryBlockingReason: String?
        get() = blockingIssues.firstOrNull()?.message
}

/**
 * Strict Market Data Integrity Validator for DhanHQ API V2.
 *
 * Explicitly validates:
 * 1. Live LTP & quote consistency (LTP > 0, high >= low, ask >= bid, verified exchange timestamp).
 * 2. Option-chain completeness & strike/expiry validity.
 * 3. Option Greeks range sanity (delta in [-1, 1], gamma >= 0, vega >= 0, IV > 0).
 * 4. Official Dhan instrument security ID mapping.
 * 5. All 10 failure conditions: WebSocket disconnected, Token expired, Stale data,
 *    Instrument mapping failed, Missing option chain, Invalid expiry, Inconsistent prices,
 *    REST API failure, Market closed, and Exchange holiday.
 *
 * If ANY blocking condition fails, actionable BUY/SELL signals MUST be blocked (WAIT or NO TRADE).
 */
object MarketDataValidator {

    const val LIVE_STALENESS_THRESHOLD_SEC = 180L

    fun validateLiveQuote(
        quote: MarketQuote?,
        nowEpochMillis: Long = System.currentTimeMillis(),
        enforceOpenMarketFreshness: Boolean = true
    ): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        if (quote == null) {
            issues.add(ValidationIssue(DataValidationFailureType.REST_API_FAILURE, "BLOCKING", "Missing market quote snapshot."))
            return issues
        }
        val sym = quote.instrument.symbol
        if (quote.freshness != DataFreshness.REAL_TIME) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.STALE_DATA,
                    "BLOCKING",
                    "$sym quote freshness is ${quote.freshness.label} (REAL_TIME required).",
                    sym
                )
            )
        }
        val ltp = quote.lastPrice
        if (ltp == null || ltp.isNaN() || ltp.isInfinite() || ltp <= 0.0) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.INCONSISTENT_PRICES,
                    "BLOCKING",
                    "$sym has invalid or missing LTP.",
                    sym
                )
            )
        }
        if (quote.high != null && quote.low != null && quote.high < quote.low) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.INCONSISTENT_PRICES,
                    "BLOCKING",
                    "$sym inconsistent OHLC: high (${quote.high}) < low (${quote.low}).",
                    sym
                )
            )
        }
        if (quote.bestBidPrice != null && quote.bestAskPrice != null && quote.bestAskPrice < quote.bestBidPrice) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.INCONSISTENT_PRICES,
                    "BLOCKING",
                    "$sym inverted order book: ask (${quote.bestAskPrice}) < bid (${quote.bestBidPrice}).",
                    sym
                )
            )
        }
        val ts = quote.exchangeTimestampEpochSec
        if (ts == null || ts <= 0L) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.STALE_DATA,
                    "BLOCKING",
                    "$sym missing verified exchange timestamp.",
                    sym
                )
            )
        } else if (enforceOpenMarketFreshness) {
            val status = IndianMarketClock.getMarketStatus(quote.instrument.segment, nowEpochMillis)
            val isOpen = status == MarketStatus.MARKET_OPEN || status == MarketStatus.SPECIAL_SESSION
            val ageSec = (nowEpochMillis / 1000L) - ts
            if (isOpen && ageSec > LIVE_STALENESS_THRESHOLD_SEC) {
                issues.add(
                    ValidationIssue(
                        DataValidationFailureType.STALE_DATA,
                        "BLOCKING",
                        "$sym quote stale (${ageSec}s old > ${LIVE_STALENESS_THRESHOLD_SEC}s limit).",
                        sym
                    )
                )
            } else if (ageSec < -60L) {
                issues.add(
                    ValidationIssue(
                        DataValidationFailureType.INCONSISTENT_PRICES,
                        "BLOCKING",
                        "$sym exchange timestamp is in the future (${-ageSec}s ahead).",
                        sym
                    )
                )
            }
        }
        return issues
    }

    fun validateOptionChain(
        chain: OptionChainSnapshot?,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        if (chain == null) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.MISSING_OPTION_CHAIN,
                    "BLOCKING",
                    "Option chain snapshot is missing."
                )
            )
            return issues
        }
        val sym = chain.underlyingSymbol
        if (chain.freshness != DataFreshness.REAL_TIME || chain.strikes.isEmpty()) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.MISSING_OPTION_CHAIN,
                    "BLOCKING",
                    "$sym option chain unavailable or empty (${chain.statusMessage}).",
                    sym
                )
            )
        }
        if (chain.spotPrice == null || chain.spotPrice <= 0.0) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.INCONSISTENT_PRICES,
                    "BLOCKING",
                    "$sym option chain missing valid underlying spot price.",
                    sym
                )
            )
        }
        if (!isValidExpiryDate(chain.expiryDateIst, nowEpochMillis)) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.INVALID_EXPIRY,
                    "BLOCKING",
                    "$sym option chain expiry '${chain.expiryDateIst}' is missing, malformed, or expired.",
                    sym
                )
            )
        }
        val ts = chain.exchangeTimestampEpochSec
        if (ts == null || ts <= 0L) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.STALE_DATA,
                    "BLOCKING",
                    "$sym option chain missing verified exchange timestamp.",
                    sym
                )
            )
        } else {
            val status = IndianMarketClock.getMarketStatus(MarketSegment.INDEX_OPTIONS, nowEpochMillis)
            val ageSec = (nowEpochMillis / 1000L) - ts
            if ((status == MarketStatus.MARKET_OPEN || status == MarketStatus.SPECIAL_SESSION) &&
                ageSec > LIVE_STALENESS_THRESHOLD_SEC
            ) {
                issues.add(
                    ValidationIssue(
                        DataValidationFailureType.STALE_DATA,
                        "BLOCKING",
                        "$sym option chain stale (${ageSec}s old > ${LIVE_STALENESS_THRESHOLD_SEC}s limit).",
                        sym
                    )
                )
            }
        }

        // Validate strike prices & bid/ask consistency
        val invalidStrike = chain.strikes.firstOrNull { st ->
            st.strikePrice <= 0.0 ||
                (st.callBid != null && st.callAsk != null && st.callAsk < st.callBid) ||
                (st.putBid != null && st.putAsk != null && st.putAsk < st.putBid)
        }
        if (invalidStrike != null) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.INCONSISTENT_PRICES,
                    "BLOCKING",
                    "$sym strike ${invalidStrike.strikePrice} has inverted bid/ask or non-positive strike price.",
                    sym
                )
            )
        }
        return issues
    }

    /**
     * Validates option Greeks sanity for a given strike (Delta in [-1, 1], Gamma >= 0, Vega >= 0, IV > 0).
     */
    fun validateGreeks(strike: OptionChainStrike): List<ValidationIssue> {
        val issues = mutableListOf<ValidationIssue>()
        fun checkDelta(d: Double?, label: String) {
            if (d != null && (d.isNaN() || d < -1.05 || d > 1.05)) {
                issues.add(
                    ValidationIssue(
                        DataValidationFailureType.INCONSISTENT_PRICES,
                        "BLOCKING",
                        "Strike ${strike.strikePrice} $label Delta ($d) outside valid [-1.0, 1.0] bounds."
                    )
                )
            }
        }
        fun checkNonNegative(v: Double?, label: String) {
            if (v != null && (v.isNaN() || v < 0.0)) {
                issues.add(
                    ValidationIssue(
                        DataValidationFailureType.INCONSISTENT_PRICES,
                        "BLOCKING",
                        "Strike ${strike.strikePrice} $label ($v) cannot be negative."
                    )
                )
            }
        }
        checkDelta(strike.callDelta, "CE")
        checkDelta(strike.putDelta, "PE")
        if (strike.callDelta != null && strike.callDelta < -0.05) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.INCONSISTENT_PRICES,
                    "BLOCKING",
                    "Strike ${strike.strikePrice} CE Delta (${strike.callDelta}) must be >= 0."
                )
            )
        }
        if (strike.putDelta != null && strike.putDelta > 0.05) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.INCONSISTENT_PRICES,
                    "BLOCKING",
                    "Strike ${strike.strikePrice} PE Delta (${strike.putDelta}) must be <= 0."
                )
            )
        }
        checkNonNegative(strike.callGamma, "CE Gamma")
        checkNonNegative(strike.putGamma, "PE Gamma")
        checkNonNegative(strike.callVega, "CE Vega")
        checkNonNegative(strike.putVega, "PE Vega")
        if (strike.callIv != null && strike.callIv <= 0.0) {
            issues.add(ValidationIssue(DataValidationFailureType.INCONSISTENT_PRICES, "BLOCKING", "CE IV must be > 0."))
        }
        if (strike.putIv != null && strike.putIv <= 0.0) {
            issues.add(ValidationIssue(DataValidationFailureType.INCONSISTENT_PRICES, "BLOCKING", "PE IV must be > 0."))
        }
        return issues
    }

    fun validateInstrumentMapping(
        symbol: String,
        instrumentMasterRepository: InstrumentMasterRepository
    ): ValidationIssue? {
        val mapping = instrumentMasterRepository.resolveBySymbol(symbol)
        if (mapping == null || mapping.securityId <= 0 || mapping.exchangeSegment.isBlank()) {
            return ValidationIssue(
                DataValidationFailureType.INSTRUMENT_MAPPING_FAILED,
                "BLOCKING",
                "Instrument mapping failed for '$symbol': no verified Dhan Security ID found.",
                symbol
            )
        }
        return null
    }

    fun isValidExpiryDate(expiryStr: String?, nowEpochMillis: Long = System.currentTimeMillis()): Boolean {
        if (expiryStr.isNullOrBlank()) return false
        val cleaned = expiryStr.trim()
        if (cleaned.equals("UNAVAILABLE", ignoreCase = true) || cleaned.equals("NA", ignoreCase = true)) {
            return false
        }
        val patterns = listOf("yyyy-MM-dd", "dd MMM yyyy", "dd-MM-yyyy")
        val parsedMs = patterns.firstNotNullOfOrNull { pattern ->
            runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = IndianMarketClock.IST_TIMEZONE
                    isLenient = false
                }.parse(cleaned)?.time
            }.getOrNull()
        } ?: return false

        // Contract expires at end of its IST trading day (15:30 IST + 8.5h buffer = +24h from 00:00)
        return (parsedMs + 86_400_000L) >= nowEpochMillis
    }

    /**
     * Runs full 10-point production validation across Dhan authentication, WebSocket, REST,
     * market hours/holidays, instrument mappings, quotes, and option chains.
     */
    fun runFullValidation(
        isNetworkOnline: Boolean,
        isConnectionConfigured: Boolean,
        profileVerification: DhanProfileVerification?,
        telemetry: ProviderTelemetry,
        webSocketMetrics: WebSocketFeedMetrics,
        quotes: List<MarketQuote>,
        optionChains: Map<String, OptionChainSnapshot>,
        instrumentMasterRepository: InstrumentMasterRepository,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): MarketDataValidationReport {
        val issues = mutableListOf<ValidationIssue>()
        val marketStatus = IndianMarketClock.getMarketStatus(MarketSegment.INDEX_OPTIONS, nowEpochMillis)
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)

        // 1. Exchange holiday / Market closed checks
        when (marketStatus) {
            MarketStatus.HOLIDAY -> issues.add(
                ValidationIssue(
                    DataValidationFailureType.EXCHANGE_HOLIDAY,
                    "BLOCKING",
                    "NSE/BSE Exchange Holiday (${IndianMarketClock.getHolidayName(nowEpochMillis) ?: "Holiday"}). Live signals disabled."
                )
            )
            MarketStatus.MARKET_CLOSED -> issues.add(
                ValidationIssue(
                    DataValidationFailureType.MARKET_CLOSED,
                    "BLOCKING",
                    "Indian Market Closed (IST). Live BUY/SELL signals disabled until market opens."
                )
            )
            MarketStatus.PRE_OPEN -> issues.add(
                ValidationIssue(
                    DataValidationFailureType.MARKET_CLOSED,
                    "BLOCKING",
                    "Pre-Open session (09:00–09:15 IST). Wait for 09:15 IST regular open."
                )
            )
            else -> Unit
        }

        // 2. Configuration & Network
        if (!isConnectionConfigured) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.CONNECTION_NOT_CONFIGURED,
                    "BLOCKING",
                    "CONNECTION NOT CONFIGURED: Set DhanHQ Data API credentials or secure Dhan backend in Owner Control Centre."
                )
            )
        }
        if (!isNetworkOnline) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.REST_API_FAILURE,
                    "BLOCKING",
                    "Device offline — no internet connection to DhanHQ."
                )
            )
        }

        // 3. Token Expiration & Data API Subscription
        val combinedErr = listOfNotNull(webSocketMetrics.lastError, telemetry.lastError).joinToString(" ").uppercase(Locale.US)
        if (profileVerification?.authState == DhanAuthState.TOKEN_EXPIRED ||
            combinedErr.contains("TOKEN_EXPIRED") ||
            combinedErr.contains("DH-901") ||
            combinedErr.contains("HTTP 401")
        ) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.TOKEN_EXPIRED,
                    "BLOCKING",
                    "DhanHQ access token expired or rejected. Refresh token in Owner Control Centre."
                )
            )
        } else if (profileVerification?.authState == DhanAuthState.AUTHENTICATED_DATA_PLAN_INACTIVE ||
            combinedErr.contains("DATA_API_SUBSCRIPTION_REQUIRED") ||
            combinedErr.contains("806")
        ) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.DATA_API_INACTIVE,
                    "BLOCKING",
                    "DhanHQ Data API subscription inactive. Trading API alone does not include Market Data API."
                )
            )
        } else if (profileVerification?.authState == DhanAuthState.INVALID_TOKEN) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.TOKEN_EXPIRED,
                    "BLOCKING",
                    profileVerification.message
                )
            )
        }

        // 4. WebSocket connection health
        if (isConnectionConfigured && webSocketMetrics.state != WebSocketFeedState.LIVE_CONNECTED) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.WEBSOCKET_DISCONNECTED,
                    if (quotes.none { it.freshness == DataFreshness.REAL_TIME && it.lastPrice != null }) "BLOCKING" else "WARNING",
                    "DhanHQ WebSocket feed is ${webSocketMetrics.state.label}."
                )
            )
        }

        // 5. REST health
        if (telemetry.totalRequests > 0 && telemetry.failedRequests >= telemetry.totalRequests) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.REST_API_FAILURE,
                    "BLOCKING",
                    telemetry.lastError ?: "DhanHQ REST market-data requests failed."
                )
            )
        }

        // 6. Core Instrument Mapping check
        listOf("NIFTY50", "BANKNIFTY", "FINNIFTY").forEach { sym ->
            validateInstrumentMapping(sym, instrumentMasterRepository)?.let { issues.add(it) }
        }

        // 7. Quotes check
        val liveQuotes = quotes.filter { it.freshness == DataFreshness.REAL_TIME && it.lastPrice != null }
        if (liveQuotes.isEmpty()) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.REST_API_FAILURE,
                    "BLOCKING",
                    "No verified real-time DhanHQ market quotes available."
                )
            )
        } else {
            liveQuotes.forEach { q ->
                issues.addAll(validateLiveQuote(q, nowEpochMillis, enforceOpenMarketFreshness = true))
            }
        }

        // 8. Option-Chain checks (warning if none loaded yet, blocking if loaded chains are corrupt/stale)
        if (optionChains.isEmpty()) {
            issues.add(
                ValidationIssue(
                    DataValidationFailureType.MISSING_OPTION_CHAIN,
                    "WARNING",
                    "No live DhanHQ Option Chain snapshots loaded yet."
                )
            )
        } else {
            optionChains.values.forEach { ch ->
                if (ch.freshness == DataFreshness.REAL_TIME) {
                    issues.addAll(validateOptionChain(ch, nowEpochMillis))
                }
            }
        }

        val blocking = issues.filter { it.severity == "BLOCKING" }
        val isValid = blocking.isEmpty()
        val summary = if (isValid) {
            "PASS: Verified DhanHQ live market data, valid token, open market, and consistent prices."
        } else {
            "BLOCKED (${blocking.size} issue${if (blocking.size == 1) "" else "s"}): ${blocking.first().message}"
        }

        return MarketDataValidationReport(
            isValidForActionableSignals = isValid,
            isOrderExecutionDisabled = !OrderExecutionGuard.isOrderExecutionEnabled(),
            marketStatus = marketStatus,
            issues = issues,
            validatedAtIst = nowIst,
            summary = summary
        )
    }
}
