package com.example.domain.analysis

import com.example.data.market.DhanWebSocketManager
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
import com.example.domain.validation.MarketDataValidator

/**
 * Validates DhanHQ API V2 exchange timestamps, stale quotes/option chains, internet connectivity,
 * WebSocket stream health, token expiration, Data API subscription status, and IST market sessions.
 *
 * Non-negotiable rules:
 * - Never claims LIVE CONNECTED unless authenticated with fresh verified Dhan exchange data.
 * - Never falls back to delayed/demo public feeds.
 * - Clearly surfaces CONNECTION NOT CONFIGURED, TOKEN EXPIRED, AUTH FAILED, STALE DATA, MARKET CLOSED, or OFFLINE.
 */
object LiveDataValidationEngine {

    const val LIVE_STALENESS_THRESHOLD_SEC = MarketDataValidator.LIVE_STALENESS_THRESHOLD_SEC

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
        val marketStatus = IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, nowEpochMillis)
        val isExchangeClosed = marketStatus == MarketStatus.MARKET_CLOSED || marketStatus == MarketStatus.HOLIDAY
        val validQuotes = quotes.count { it.freshness == DataFreshness.REAL_TIME && it.lastPrice != null }
        val unavailableQuotes = quotes.count { it.freshness != DataFreshness.REAL_TIME || it.lastPrice == null }

        val errors = mutableListOf<String>()
        val rawLastError = (webSocketMetrics.lastError ?: telemetry.lastError)?.trim().orEmpty()
        if (!isNetworkOnline) {
            errors.add("Device offline — awaiting internet connectivity for automatic DhanHQ recovery.")
        }
        if (rawLastError.isNotBlank() && !rawLastError.contains("CONNECTION NOT CONFIGURED", ignoreCase = true)) {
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
        val hasTokenExpired = errMsgUpper.contains("TOKEN_EXPIRED") ||
            errMsgUpper.contains("DH-901") ||
            errMsgUpper.contains("HTTP 401") ||
            telemetry.tokenValidityStatus.contains("EXPIRED", ignoreCase = true)

        val hasAuthFailure = !hasTokenExpired && (
            webSocketMetrics.state == WebSocketFeedState.AUTH_FAILED ||
                errMsgUpper.contains("AUTHENTICATION_FAILED") ||
                errMsgUpper.contains("DATA_API_SUBSCRIPTION_REQUIRED") ||
                errMsgUpper.contains("HTTP 403")
            )

        val latestQuoteTs = quotes
            .filter { it.freshness == DataFreshness.REAL_TIME && it.lastPrice != null }
            .mapNotNull { it.exchangeTimestampEpochSec?.takeIf { ts -> ts > 0L } }
            .maxOrNull()
        val latestExchangeTsSec = listOfNotNull(
            webSocketMetrics.lastExchangeTimestampEpochSec?.takeIf { it > 0L },
            telemetry.lastExchangeTimestampEpochSec?.takeIf { it > 0L },
            latestQuoteTs
        ).maxOrNull()

        val hasVerifiedLiveUpdate = endpointConfigured &&
            webSocketMetrics.state == WebSocketFeedState.LIVE_CONNECTED &&
            webSocketMetrics.ticksReceivedCount > 0L &&
            staleChains == 0 &&
            staleQuotes == 0

        val hasVerifiedRealTimeSnapshot = endpointConfigured &&
            (activeContracts > 0 || validQuotes > 0) &&
            latestExchangeTsSec != null &&
            staleQuotes == 0 &&
            staleChains == 0

        val isFreeMode = provider == IndependentMarketProvider.FREE_MODE
        val isTrueDataFuture = provider == IndependentMarketProvider.TRUEDATA_FUTURE
        val status = when {
            !isNetworkOnline -> FeedConnectionStatus.OFFLINE
            !endpointConfigured -> FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED
            hasTokenExpired -> FeedConnectionStatus.TOKEN_EXPIRED
            hasAuthFailure -> FeedConnectionStatus.AUTHENTICATION_FAILED
            webSocketMetrics.state == WebSocketFeedState.CONNECTING -> FeedConnectionStatus.CONNECTING
            webSocketMetrics.state == WebSocketFeedState.RECONNECTING -> FeedConnectionStatus.RECONNECTING
            staleChains > 0 || staleQuotes > 0 -> {
                if (staleChains > 0) {
                    errors.add("$staleChains option chain snapshot(s) exceeded ${LIVE_STALENESS_THRESHOLD_SEC}s freshness window. Signals blocked.")
                }
                if (staleQuotes > 0) {
                    errors.add("$staleQuotes Dhan quote(s) exceeded ${LIVE_STALENESS_THRESHOLD_SEC}s exchange timestamp window.")
                }
                FeedConnectionStatus.STALE_OPTION_CHAIN
            }
            hasVerifiedLiveUpdate -> FeedConnectionStatus.LIVE
            hasVerifiedRealTimeSnapshot -> FeedConnectionStatus.LIVE
            webSocketMetrics.state == WebSocketFeedState.LIVE_CONNECTED ->
                if (isExchangeClosed) FeedConnectionStatus.MARKET_CLOSED else FeedConnectionStatus.CONNECTING
            isExchangeClosed -> FeedConnectionStatus.MARKET_CLOSED
            else -> FeedConnectionStatus.OFFLINE
        }

        val providerName = when {
            isFreeMode -> provider.displayName
            !endpointConfigured -> "${provider.displayName} — Connection Not Configured"
            else -> provider.displayName
        }

        val hasImportedOptionChain = optionChains.values.any { it.strikes.isNotEmpty() }
        val ocStatus = when {
            !isNetworkOnline -> "OFFLINE (No Internet Connection)"
            isFreeMode -> if (hasImportedOptionChain) "FREE MODE — USER OPTION CHAIN CSV LOADED" else "FREE MODE — IMPORT OPTION CHAIN CSV"
            !endpointConfigured -> if (isTrueDataFuture) "TRUEDATA ADAPTER STANDBY (Subscription Required)" else "CONNECTION NOT CONFIGURED (Owner Setup Required)"
            status == FeedConnectionStatus.TOKEN_EXPIRED -> "TOKEN EXPIRED (Refresh in Owner Control Centre)"
            status == FeedConnectionStatus.AUTHENTICATION_FAILED -> "AUTH FAILED / DATA API SUBSCRIPTION REQUIRED"
            activeContracts > 0 && staleChains == 0 -> "LIVE DHAN OPTION CHAIN ($activeContracts contracts)"
            staleChains > 0 -> "STALE DATA (Signals Automatically Blocked)"
            isExchangeClosed -> "MARKET CLOSED (${marketStatus.label} in IST)"
            else -> "AWAITING VERIFIED DHAN OPTION CHAIN"
        }

        val hasReceivedMarketData = validQuotes > 0 || activeContracts > 0 || futuresReady > 0 || webSocketMetrics.ticksReceivedCount > 0L
        val exchangeTsIst = latestExchangeTsSec?.let { IndianMarketClock.formatIstShort(it * 1000L) }
            ?: if (isFreeMode) "Free Mode (No live exchange stream)" else "No verified exchange timestamp"
        val dataTsIst = latestExchangeTsSec?.let { IndianMarketClock.formatIstShort(it * 1000L) }
            ?: if (hasReceivedMarketData) telemetry.lastUpdatedIst else if (isFreeMode) "Free Mode Ready" else "No market data received yet"
        val marketDataIst = if (hasReceivedMarketData) telemetry.lastUpdatedIst else if (isFreeMode) "Free Mode (Manual/CSV/Widgets)" else "No market data received yet"

        val lastDiagIst = diagnosticsState?.lastCheckedIst
            ?.takeIf { it.isNotBlank() && it != "Not checked yet" }
            ?: telemetry.lastDiagnosticIst

        val providerHealthStatus = when {
            !isNetworkOnline -> "OFFLINE (No Internet)"
            isFreeMode -> "FREE MODE ACTIVE (No Broker Key Required)"
            !endpointConfigured -> if (isTrueDataFuture) "TRUEDATA ADAPTER STANDBY" else "CONNECTION NOT CONFIGURED"
            hasTokenExpired -> "TOKEN EXPIRED"
            hasAuthFailure -> "AUTH FAILED / DATA API REQUIRED"
            hasVerifiedLiveUpdate -> "DHAN WSS LIVE (${maxOf(telemetry.lastLatencyMs, webSocketMetrics.lastLatencyMs)} ms)"
            webSocketMetrics.state == WebSocketFeedState.LIVE_CONNECTED -> "DHAN WSS OPEN (Awaiting First Update)"
            telemetry.providerReachable == true -> "DHAN REST HEALTHY (${telemetry.lastLatencyMs} ms)"
            telemetry.providerReachable == false -> "UNREACHABLE / ERROR"
            else -> "Configured (Run Test Connection)"
        }

        val providerAuthStatus = when {
            isFreeMode -> "Not Required (Free Mode)"
            !endpointConfigured -> if (isTrueDataFuture) "TrueData Credentials & API Plan Required" else "Credentials / Secure Backend Required"
            hasTokenExpired -> "TOKEN EXPIRED"
            hasAuthFailure -> "AUTH FAILED"
            diagnosticsState != null && diagnosticsState.authStatus != "Not authenticated" -> diagnosticsState.authStatus
            else -> "Pending Connection Test"
        }

        val subscriptionPermissionsLabel = when {
            isFreeMode -> "Free Mode: TradingView Widgets + Manual/CSV/Historical"
            !endpointConfigured -> if (isTrueDataFuture) "TrueData Market Data API Plan Required" else "Dhan Data API Credentials / Secure Backend Required"
            hasTokenExpired -> "TOKEN EXPIRED — Refresh Access Token"
            hasAuthFailure -> "Verify Active Dhan Data API Subscription"
            diagnosticsState != null && diagnosticsState.subscriptionPermissionStatus != "Dhan Data API subscription not verified" ->
                diagnosticsState.subscriptionPermissionStatus
            telemetry.subscriptionPermissionsStatus != "Dhan Data API not verified" ->
                telemetry.subscriptionPermissionsStatus
            else -> "Pending Verification (Trading API != Data API)"
        }

        val tokenExpiryStatus = when {
            isFreeMode -> "Not Required (Free Mode)"
            !endpointConfigured -> "Not configured"
            hasTokenExpired -> "EXPIRED"
            diagnosticsState != null && diagnosticsState.tokenExpirationStatus != "Unknown (Run Test Connection)" ->
                diagnosticsState.tokenExpirationStatus
            else -> telemetry.tokenValidityStatus
        }

        val dataFreshnessLabel = when {
            isFreeMode -> "FREE MODE — WIDGETS / MANUAL / CSV"
            status == FeedConnectionStatus.LIVE -> if (webSocketMetrics.ticksReceivedCount > 0L) {
                "REAL-TIME VERIFIED (DHAN LIVE ~1s)"
            } else {
                "REAL-TIME VERIFIED (DHAN SNAPSHOT)"
            }
            status == FeedConnectionStatus.CONNECTING -> "CONNECTING TO REAL-TIME FEED..."
            status == FeedConnectionStatus.RECONNECTING -> "RECONNECTING TO REAL-TIME FEED..."
            status == FeedConnectionStatus.STALE_OPTION_CHAIN -> "STALE (>${LIVE_STALENESS_THRESHOLD_SEC}s) — SIGNALS BLOCKED"
            status == FeedConnectionStatus.DELAYED -> "DELAYED — LIVE SIGNALS BLOCKED"
            status == FeedConnectionStatus.MARKET_CLOSED -> "MARKET CLOSED (${marketStatus.label})"
            status == FeedConnectionStatus.TOKEN_EXPIRED -> "TOKEN EXPIRED — SIGNALS BLOCKED"
            status == FeedConnectionStatus.AUTHENTICATION_FAILED -> "AUTH FAILED — DATA API REQUIRED"
            status == FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED -> "CONNECTION NOT CONFIGURED"
            else -> "OFFLINE — NO LIVE DATA"
        }

        val lastTickIst = when {
            isFreeMode -> "Free Mode (TradingView Widgets + Manual/CSV)"
            webSocketMetrics.ticksReceivedCount > 0L -> webSocketMetrics.lastTickIst
            hasVerifiedRealTimeSnapshot -> exchangeTsIst
            else -> "No live updates received yet"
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
            instrumentBreakdown = instrumentBreakdown,
            dataFreshnessLabel = dataFreshnessLabel,
            subscriptionPermissionsLabel = subscriptionPermissionsLabel,
            exchangeTimestampIst = exchangeTsIst,
            isAuthorizedRealTimeProvider = !isFreeMode,
            isPrimaryFeedConfigured = endpointConfigured,
            tokenExpirationStatus = tokenExpiryStatus,
            restHealthStatus = telemetry.restApiHealth,
            webSocketHealthStatus = telemetry.webSocketHealth,
            lastUpdateAgeSec = telemetry.lastUpdateAgeSec,
            reconnectionHistory = telemetry.reconnectionHistory,
            deliveryNote = DhanWebSocketManager.DELIVERY_CADENCE_NOTE
        )
    }
}
