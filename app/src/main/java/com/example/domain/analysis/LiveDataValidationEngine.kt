package com.example.domain.analysis

import com.example.data.market.InstrumentMasterBreakdown
import com.example.data.market.WebSocketFeedMetrics
import com.example.data.market.WebSocketFeedState
import com.example.domain.model.DataFreshness
import com.example.domain.model.FeedConnectionDashboardState
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.FuturesContract
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.LiveProviderDiagnosticsState
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.ProviderTelemetry
import com.example.domain.time.IndianMarketClock

/**
 * Validates exchange timestamps, stale quotes/option chains, internet connectivity,
 * WebSocket stream health, provider authentication errors, and IST market sessions.
 * Never fabricates LIVE CONNECTED status when the stream is disconnected, delayed, or unconfigured.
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
        isNetworkOnline: Boolean = true,
        isLiveServiceRunning: Boolean = false,
        webSocketMetrics: WebSocketFeedMetrics = WebSocketFeedMetrics(),
        instrumentMasterCount: Int = 0,
        instrumentBreakdown: InstrumentMasterBreakdown = InstrumentMasterBreakdown(),
        diagnosticsState: LiveProviderDiagnosticsState? = null
    ): FeedConnectionDashboardState {
        val provider = IndependentMarketProvider.fromId(providerMode)
        val isAuthorizedProvider = provider.supportsLiveWebSocket
        val marketStatus = IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, nowEpochMillis)
        val isExchangeClosed = marketStatus == MarketStatus.MARKET_CLOSED || marketStatus == MarketStatus.HOLIDAY
        val validQuotes = quotes.count { it.freshness != DataFreshness.UNAVAILABLE && it.lastPrice != null }
        val realTimeQuotes = quotes.count { it.freshness == DataFreshness.REAL_TIME && it.lastPrice != null }
        val unavailableQuotes = quotes.count { it.freshness == DataFreshness.UNAVAILABLE || it.lastPrice == null }

        val errors = mutableListOf<String>()
        val rawLastError = (webSocketMetrics.lastError ?: telemetry.lastError)?.trim().orEmpty()
        val isMinorTicker404WithValidQuotes = !isAuthorizedProvider && validQuotes > 0 &&
            rawLastError.contains("404", ignoreCase = true)
        if (!isNetworkOnline) {
            errors.add("Device offline — awaiting internet connectivity for automatic recovery.")
        }
        if (rawLastError.isNotBlank() &&
            !rawLastError.contains("NOT CONFIGURED", ignoreCase = true) &&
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
        val hasAuthFailure = isAuthorizedProvider && (
            webSocketMetrics.state == WebSocketFeedState.AUTH_FAILED ||
                errMsgUpper.contains("AUTHENTICATION_FAILED") ||
                errMsgUpper.contains("HTTP 401") ||
                errMsgUpper.contains("HTTP 403")
            )

        val status = when {
            !isNetworkOnline -> FeedConnectionStatus.OFFLINE
            isAuthorizedProvider && !endpointConfigured -> FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED
            hasAuthFailure -> FeedConnectionStatus.AUTHENTICATION_FAILED
            webSocketMetrics.state == WebSocketFeedState.CONNECTING -> FeedConnectionStatus.CONNECTING
            webSocketMetrics.state == WebSocketFeedState.RECONNECTING -> FeedConnectionStatus.RECONNECTING
            staleChains > 0 -> {
                errors.add("$staleChains option chain snapshot(s) exceeded ${LIVE_STALENESS_THRESHOLD_SEC}s freshness window. Signals blocked.")
                FeedConnectionStatus.STALE_OPTION_CHAIN
            }
            webSocketMetrics.state == WebSocketFeedState.LIVE_CONNECTED -> FeedConnectionStatus.LIVE
            isAuthorizedProvider && endpointConfigured && (activeContracts > 0 || realTimeQuotes > 0) && staleQuotes == 0 -> {
                FeedConnectionStatus.LIVE
            }
            isExchangeClosed && validQuotes > 0 -> FeedConnectionStatus.MARKET_CLOSED
            validQuotes > 0 -> FeedConnectionStatus.DELAYED
            isExchangeClosed -> FeedConnectionStatus.MARKET_CLOSED
            telemetry.totalRequests > 0 && telemetry.failedRequests >= telemetry.totalRequests -> FeedConnectionStatus.OFFLINE
            else -> FeedConnectionStatus.OFFLINE
        }

        val providerName = when {
            isAuthorizedProvider && !endpointConfigured -> "${provider.displayName} (Not Configured)"
            else -> provider.displayName
        }

        val ocStatus = when {
            !isNetworkOnline -> "OFFLINE (No Internet Connection)"
            status == FeedConnectionStatus.AUTHENTICATION_FAILED -> "AUTH FAILED (Verify API Credentials)"
            isAuthorizedProvider && !endpointConfigured -> "NOT CONFIGURED (Enter REST/WebSocket URLs)"
            activeContracts > 0 && staleChains == 0 -> "LIVE ($activeContracts active contracts)"
            staleChains > 0 -> "STALE DATA (Signals Automatically Blocked)"
            isExchangeClosed -> "MARKET CLOSED (${marketStatus.label} in IST)"
            else -> "SPOT ONLY — Configure Authorized Live Provider for Option Chain"
        }

        val latestQuoteTs = quotes
            .filter { it.freshness != DataFreshness.UNAVAILABLE && it.lastPrice != null }
            .mapNotNull { it.exchangeTimestampEpochSec }
            .maxOrNull()
        val hasReceivedMarketData = validQuotes > 0 || activeContracts > 0 || futuresReady > 0 || webSocketMetrics.ticksReceivedCount > 0L
        val dataTsIst = latestQuoteTs?.let { IndianMarketClock.formatIstShort(it * 1000L) }
            ?: if (hasReceivedMarketData) telemetry.lastUpdatedIst else "No market data received yet"
        val marketDataIst = if (hasReceivedMarketData) telemetry.lastUpdatedIst else "No market data received yet"

        val lastDiagIst = diagnosticsState?.lastCheckedIst
            ?.takeIf { it.isNotBlank() && it != "Not checked yet" }
            ?: telemetry.lastDiagnosticIst

        val providerHealthStatus = when {
            !isNetworkOnline -> "OFFLINE (No Internet)"
            !isAuthorizedProvider -> if (validQuotes > 0) "DELAYED SPOT ACTIVE (${telemetry.lastLatencyMs} ms)" else "Public Delayed Feed Standby"
            !endpointConfigured -> "NOT CONFIGURED (Set Provider REST / WebSocket URLs)"
            webSocketMetrics.state == WebSocketFeedState.LIVE_CONNECTED -> "LIVE WEBSOCKET (${telemetry.lastLatencyMs} ms)"
            telemetry.providerReachable == true -> "REACHABLE (${telemetry.lastLatencyMs} ms)"
            telemetry.providerReachable == false -> "UNREACHABLE / ERROR"
            telemetry.totalRequests > 0 && telemetry.failedRequests < telemetry.totalRequests -> "REACHABLE (${telemetry.lastLatencyMs} ms)"
            else -> "Configured (Run Test Connection or Start Live)"
        }

        val providerAuthStatus = when {
            !isAuthorizedProvider -> "Public Delayed (No Auth Required)"
            hasAuthFailure -> "AUTH FAILED"
            diagnosticsState != null && diagnosticsState.authStatus != "Not authenticated" -> diagnosticsState.authStatus
            !endpointConfigured -> "Credentials Not Configured"
            else -> "Pending Connection Test"
        }

        val lastTickIst = webSocketMetrics.lastTickIst.takeIf { webSocketMetrics.ticksReceivedCount > 0L }
            ?: if (validQuotes > 0) dataTsIst else "No live ticks received yet"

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
            reconnectAttemptCount = maxOf(reconnectAttempts, webSocketMetrics.reconnectAttemptCount),
            rateLimitRemaining = telemetry.rateLimitRemaining,
            lastLatencyMs = maxOf(telemetry.lastLatencyMs, webSocketMetrics.lastLatencyMs),
            feedErrors = errors.distinct(),
            liveFeedEnabled = isLiveServiceRunning,
            instrumentMasterCount = maxOf(instrumentMasterCount, instrumentBreakdown.total),
            unavailableSymbolsCount = unavailableQuotes,
            validQuotesCount = validQuotes,
            lastMarketDataIst = marketDataIst,
            lastReceivedTickIst = lastTickIst,
            lastDiagnosticIst = lastDiagIst,
            providerHealthStatus = providerHealthStatus,
            providerAuthStatus = providerAuthStatus,
            websocketStatus = telemetry.transportModeLabel,
            ticksReceivedCount = webSocketMetrics.ticksReceivedCount,
            duplicateTicksBlockedCount = webSocketMetrics.duplicateTicksBlockedCount,
            staleTicksBlockedCount = webSocketMetrics.staleTicksBlockedCount,
            missingTickAlertsCount = webSocketMetrics.missingTickAlertsCount,
            instrumentBreakdown = instrumentBreakdown
        )
    }
}
