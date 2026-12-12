package com.example.domain.analysis

import com.example.data.market.InstrumentMasterBreakdown
import com.example.domain.model.DataFreshness
import com.example.domain.model.FeedConnectionDashboardState
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.FuturesContract
import com.example.domain.model.GrowwDiagnosticsState
import com.example.domain.model.GrowwSubscriptionStage
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.ProviderTelemetry
import com.example.domain.time.IndianMarketClock

/**
 * Validates exchange timestamps, stale quotes/option chains, subscription/authentication errors,
 * and market-closed weekends/holidays without misreporting closed sessions or unavailable quotes as stale.
 */
object LiveDataValidationEngine {

    const val LIVE_STALENESS_THRESHOLD_SEC = 180L

    fun isOptionChainStale(
        chain: OptionChainSnapshot?,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (chain == null) return true
        if (chain.freshness == DataFreshness.UNAVAILABLE) return true
        if (chain.strikes.isEmpty() || chain.spotPrice == null) return true
        val marketStatus = IndianMarketClock.getMarketStatus(MarketSegment.INDEX_OPTIONS, nowEpochMillis)
        val tsEpoch = chain.exchangeTimestampEpochSec
        if ((marketStatus == MarketStatus.MARKET_OPEN || marketStatus == MarketStatus.SPECIAL_SESSION) &&
            tsEpoch != null && tsEpoch > 0L
        ) {
            val ageSec = (nowEpochMillis / 1000L) - tsEpoch
            if (ageSec > LIVE_STALENESS_THRESHOLD_SEC) return true
        }
        return false
    }

    fun hasValidContracts(chain: OptionChainSnapshot?): Boolean {
        if (chain == null || chain.strikes.isEmpty()) return false
        return chain.strikes.any { st ->
            (st.callLtp != null && st.callLtp > 0.0 && st.callBid != null && st.callAsk != null && st.callAsk >= st.callBid) ||
                (st.putLtp != null && st.putLtp > 0.0 && st.putBid != null && st.putAsk != null && st.putAsk >= st.putBid)
        }
    }

    fun isQuoteStaleDuringOpenMarket(
        quote: MarketQuote,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Boolean {
        // UNAVAILABLE quotes (e.g., Stage A Free Trial / paused / disconnected) are NOT stale live quotes.
        if (quote.freshness != DataFreshness.REAL_TIME || quote.lastPrice == null) return false
        val marketStatus = IndianMarketClock.getMarketStatus(quote.instrument.segment, nowEpochMillis)
        val ts = quote.exchangeTimestampEpochSec ?: return false
        return (marketStatus == MarketStatus.MARKET_OPEN || marketStatus == MarketStatus.SPECIAL_SESSION) &&
            ((nowEpochMillis / 1000L) - ts > LIVE_STALENESS_THRESHOLD_SEC)
    }

    fun buildConnectionDashboardState(
        providerMode: String,
        endpointConfigured: Boolean,
        telemetry: ProviderTelemetry,
        quotes: List<MarketQuote>,
        optionChains: Map<String, OptionChainSnapshot>,
        futuresMap: Map<String, FuturesContract>,
        reconnectAttempts: Int,
        nowEpochMillis: Long = System.currentTimeMillis(),
        growwPaidSubscriptionActive: Boolean = false,
        growwLiveFeedEnabled: Boolean = false,
        instrumentMasterCount: Int = 0,
        instrumentBreakdown: InstrumentMasterBreakdown = InstrumentMasterBreakdown(),
        diagnosticsState: GrowwDiagnosticsState? = null
    ): FeedConnectionDashboardState {
        val marketStatus = IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, nowEpochMillis)
        val isExchangeClosed = marketStatus == MarketStatus.MARKET_CLOSED || marketStatus == MarketStatus.HOLIDAY
        val isProxyMode = providerMode == "LICENSED_PROXY" || providerMode == "GROWW_API_PROXY"
        val validQuotes = quotes.count { it.freshness != DataFreshness.UNAVAILABLE && it.lastPrice != null }
        val unavailableQuotes = quotes.count { it.freshness == DataFreshness.UNAVAILABLE || it.lastPrice == null }

        val errors = mutableListOf<String>()
        val rawLastError = telemetry.lastError?.trim().orEmpty()
        val isStaleProxyErrorInPublicMode = !isProxyMode && (
            rawLastError.contains("SUBSCRIPTION_REQUIRED", ignoreCase = true) ||
                rawLastError.contains("AUTHENTICATION_FAILED", ignoreCase = true) ||
                rawLastError.contains("Groww", ignoreCase = true) ||
                rawLastError.contains("Proxy", ignoreCase = true)
            )
        val isMinorTicker404WithValidQuotes = !isProxyMode && validQuotes > 0 &&
            rawLastError.contains("404", ignoreCase = true)
        if (rawLastError.isNotBlank() &&
            !rawLastError.contains("NOT CONFIGURED", ignoreCase = true) &&
            !isStaleProxyErrorInPublicMode &&
            !isMinorTicker404WithValidQuotes
        ) {
            errors.add(rawLastError)
        }

        val activeContracts = optionChains.values.sumOf { ch ->
            if (ch.freshness == DataFreshness.REAL_TIME && ch.strikes.isNotEmpty()) ch.activeContractsCount else 0
        }
        val futuresReady = futuresMap.values.count {
            it.freshness == DataFreshness.REAL_TIME && it.contractPrice != null
        }
        val staleChains = optionChains.values.count { ch ->
            ch.freshness == DataFreshness.REAL_TIME && isOptionChainStale(ch, nowEpochMillis)
        }
        val staleQuotes = quotes.count { isQuoteStaleDuringOpenMarket(it, nowEpochMillis) }

        val errMsgUpper = rawLastError.uppercase()
        val hasAuthFailure = isProxyMode && (
            errMsgUpper.contains("AUTHENTICATION_FAILED") ||
                errMsgUpper.contains("HTTP 401") ||
                errMsgUpper.contains("HTTP 403")
            )
        val hasSubscriptionRequired = isProxyMode && (
            errMsgUpper.contains("SUBSCRIPTION_REQUIRED") ||
                errMsgUpper.contains("HTTP 402") ||
                (providerMode == "GROWW_API_PROXY" && !growwPaidSubscriptionActive)
            )

        val stage = if (growwPaidSubscriptionActive) {
            GrowwSubscriptionStage.PAID_ACTIVE_STAGE_B
        } else {
            GrowwSubscriptionStage.FREE_TRIAL_STAGE_A
        }

        val status = when {
            isProxyMode && !endpointConfigured -> {
                FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED
            }
            hasAuthFailure -> {
                FeedConnectionStatus.AUTHENTICATION_FAILED
            }
            hasSubscriptionRequired -> {
                errors.add("Stage A Free Trial active: Groww Paid Trading API Subscription required for live market stream.")
                FeedConnectionStatus.SUBSCRIPTION_REQUIRED
            }
            telemetry.totalRequests > 0 && telemetry.failedRequests >= telemetry.totalRequests -> {
                if (isExchangeClosed && validQuotes == 0) {
                    FeedConnectionStatus.MARKET_CLOSED
                } else {
                    FeedConnectionStatus.FEED_DISCONNECTED
                }
            }
            staleChains > 0 -> {
                errors.add("$staleChains option chain snapshot(s) exceeded ${LIVE_STALENESS_THRESHOLD_SEC}s freshness window.")
                FeedConnectionStatus.STALE_OPTION_CHAIN
            }
            isProxyMode && endpointConfigured && activeContracts > 0 -> {
                FeedConnectionStatus.LIVE
            }
            isExchangeClosed && validQuotes > 0 -> {
                FeedConnectionStatus.MARKET_CLOSED
            }
            validQuotes > 0 -> {
                FeedConnectionStatus.DELAYED
            }
            isExchangeClosed -> {
                FeedConnectionStatus.MARKET_CLOSED
            }
            else -> FeedConnectionStatus.FEED_DISCONNECTED
        }

        val providerName = when (providerMode) {
            "GROWW_API_PROXY" -> when {
                !endpointConfigured -> "Groww Official API (Proxy Not Configured)"
                !growwPaidSubscriptionActive -> "Groww Official API (Stage A Free Trial)"
                else -> "Groww Official Trading API v1 (HTTPS Proxy)"
            }
            "LICENSED_PROXY" -> if (endpointConfigured) "Authorized Licensed Exchange Proxy" else "Licensed Feed (Not Configured)"
            else -> "Public Delayed NSE/BSE Feed (Spot Only)"
        }

        val ocStatus = when {
            status == FeedConnectionStatus.SUBSCRIPTION_REQUIRED -> "SUBSCRIPTION REQUIRED (Groww Stage A Free Trial)"
            status == FeedConnectionStatus.AUTHENTICATION_FAILED -> "AUTHENTICATION FAILED (Check Groww Token)"
            isProxyMode && !endpointConfigured -> "NOT CONFIGURED"
            activeContracts > 0 && staleChains == 0 -> "CONNECTED ($activeContracts live option contracts)"
            staleChains > 0 -> "STALE OPTION CHAIN"
            isExchangeClosed -> "MARKET CLOSED (${marketStatus.label} in IST)"
            else -> "SPOT ONLY — Live Option Chain Unavailable (Never Fabricated)"
        }

        val latestQuoteTs = quotes
            .filter { it.freshness != DataFreshness.UNAVAILABLE && it.lastPrice != null }
            .mapNotNull { it.exchangeTimestampEpochSec }
            .maxOrNull()
        val hasReceivedMarketData = validQuotes > 0 || activeContracts > 0 || futuresReady > 0
        val dataTsIst = latestQuoteTs?.let { IndianMarketClock.formatIstShort(it * 1000L) }
            ?: if (hasReceivedMarketData) telemetry.lastUpdatedIst else "No market data received yet"
        val marketDataIst = if (hasReceivedMarketData) telemetry.lastUpdatedIst else "No market data received yet"

        val lastDiagIst = diagnosticsState?.lastCheckedIst
            ?.takeIf { it.isNotBlank() && it != "Not checked yet" }
            ?: telemetry.lastDiagnosticIst

        val proxyHealthStatus = when {
            !isProxyMode -> "Direct Public / Local Feed"
            !endpointConfigured -> "NOT CONFIGURED (Set HTTPS Proxy URL)"
            telemetry.proxyReachable == true -> "REACHABLE (${telemetry.lastLatencyMs} ms)"
            telemetry.proxyReachable == false -> "UNREACHABLE / ERROR"
            telemetry.totalRequests > 0 && telemetry.failedRequests < telemetry.totalRequests -> "REACHABLE (${telemetry.lastLatencyMs} ms)"
            else -> "Configured (Run Test Connection or Refresh)"
        }

        val providerAuthStatus = when {
            !isProxyMode -> "N/A ($providerName)"
            hasAuthFailure -> "AUTHENTICATION FAILED"
            diagnosticsState != null && diagnosticsState.authStatus != "Not verified" -> {
                val expirySuffix = diagnosticsState.tokenExpiryIst?.let { " • Exp: $it" }.orEmpty()
                "${diagnosticsState.authStatus}$expirySuffix"
            }
            !endpointConfigured -> "Proxy Not Configured"
            else -> "Not Verified Yet"
        }

        return FeedConnectionDashboardState(
            providerName = providerName,
            connectionStatus = status,
            lastSuccessfulUpdateIst = marketDataIst,
            dataTimestampIst = dataTsIst,
            marketStatus = marketStatus,
            optionChainStatus = ocStatus,
            activeContractsCount = activeContracts,
            futuresFeedsReadyCount = futuresReady,
            staleSymbolsCount = staleChains + staleQuotes,
            reconnectAttemptCount = reconnectAttempts,
            rateLimitRemaining = telemetry.rateLimitRemaining,
            lastLatencyMs = telemetry.lastLatencyMs,
            feedErrors = errors.distinct(),
            subscriptionStage = stage,
            liveFeedEnabled = growwLiveFeedEnabled,
            instrumentMasterCount = maxOf(instrumentMasterCount, instrumentBreakdown.total),
            unavailableSymbolsCount = unavailableQuotes,
            validQuotesCount = validQuotes,
            lastMarketDataIst = marketDataIst,
            lastDiagnosticIst = lastDiagIst,
            proxyHealthStatus = proxyHealthStatus,
            providerAuthStatus = providerAuthStatus,
            websocketStatus = telemetry.transportModeLabel,
            instrumentBreakdown = instrumentBreakdown
        )
    }
}
