package com.example.domain.analysis

import com.example.data.market.InstrumentMasterBreakdown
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
 * Validates exchange timestamps, stale quotes/option chains, internet connectivity,
 * Free-First Mode datasets, and IST market sessions.
 *
 * Non-negotiable rules:
 * - Never claims LIVE CONNECTED unless authenticated with fresh verified real-time exchange data.
 * - Never fabricates prices or falls back to delayed/demo data masquerading as live.
 * - Clearly surfaces Free Mode, Data Provider Not Configured, Stale Data, Market Closed, or Offline.
 */
object LiveDataValidationEngine {

    const val LIVE_STALENESS_THRESHOLD_SEC = MarketDataValidator.LIVE_STALENESS_THRESHOLD_SEC
    const val FREE_MODE_DELIVERY_NOTE =
        "Free-First Mode: Official TradingView Widgets + Manual Snapshot / OHLCV CSV / Option Chain CSV + 5-Min Backtesting (Signals Only)"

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
        instrumentMasterCount: Int = 0,
        instrumentBreakdown: InstrumentMasterBreakdown = InstrumentMasterBreakdown(),
        diagnosticsState: LiveProviderDiagnosticsState? = null,
        configuredEnvironmentProvider: String? = null
    ): FeedConnectionDashboardState {
        val envConfigStatus = configuredEnvironmentProvider?.let {
            IndependentMarketProvider.inspectEnvironmentConfig(it)
        }
        val effectiveModeId = if (envConfigStatus != null && !envConfigStatus.isExplicitlyConfigured) {
            IndependentMarketProvider.FREE_MODE.id
        } else {
            providerMode
        }
        val provider = IndependentMarketProvider.fromId(effectiveModeId)
        val isFreeMode = provider == IndependentMarketProvider.FREE_MODE
        val isTrueDataFuture = provider == IndependentMarketProvider.TRUEDATA_FUTURE
        val marketStatus = IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, nowEpochMillis)
        val isExchangeClosed = marketStatus == MarketStatus.MARKET_CLOSED || marketStatus == MarketStatus.HOLIDAY
        val validQuotes = quotes.count { it.freshness == DataFreshness.REAL_TIME && it.lastPrice != null }
        val unavailableQuotes = quotes.count { it.freshness != DataFreshness.REAL_TIME || it.lastPrice == null }

        val errors = mutableListOf<String>()
        val configWarning = envConfigStatus?.configurationWarning
        if (configWarning != null && envConfigStatus.isExplicitlyConfigured.not()) {
            errors.add(configWarning)
        }
        val rawLastError = telemetry.lastError?.trim().orEmpty()
        if (!isNetworkOnline) {
            errors.add("Device offline — awaiting internet connectivity.")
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

        val latestQuoteTs = quotes
            .filter { it.freshness == DataFreshness.REAL_TIME && it.lastPrice != null }
            .mapNotNull { it.exchangeTimestampEpochSec?.takeIf { ts -> ts > 0L } }
            .maxOrNull()
        val latestExchangeTsSec = listOfNotNull(
            telemetry.lastExchangeTimestampEpochSec?.takeIf { it > 0L },
            latestQuoteTs
        ).maxOrNull()

        val hasVerifiedRealTimeSnapshot = endpointConfigured &&
            (activeContracts > 0 || validQuotes > 0) &&
            latestExchangeTsSec != null &&
            staleQuotes == 0 &&
            staleChains == 0

        val status = when {
            !isNetworkOnline -> FeedConnectionStatus.OFFLINE
            !endpointConfigured -> FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED
            staleChains > 0 || staleQuotes > 0 -> {
                if (staleChains > 0) {
                    errors.add("$staleChains option chain snapshot(s) exceeded ${LIVE_STALENESS_THRESHOLD_SEC}s freshness window. Signals blocked.")
                }
                if (staleQuotes > 0) {
                    errors.add("$staleQuotes quote(s) exceeded ${LIVE_STALENESS_THRESHOLD_SEC}s exchange timestamp window.")
                }
                FeedConnectionStatus.STALE_OPTION_CHAIN
            }
            hasVerifiedRealTimeSnapshot -> FeedConnectionStatus.LIVE
            isExchangeClosed -> FeedConnectionStatus.MARKET_CLOSED
            else -> FeedConnectionStatus.OFFLINE
        }

        val providerName = when {
            isFreeMode -> provider.displayName
            !endpointConfigured -> "${provider.displayName} — Standby"
            else -> provider.displayName
        }

        val hasImportedOptionChain = optionChains.values.any { it.strikes.isNotEmpty() }
        val ocStatus = when {
            !isNetworkOnline -> "OFFLINE (No Internet Connection)"
            isFreeMode -> if (hasImportedOptionChain) "FREE MODE — USER OPTION CHAIN CSV LOADED" else "FREE MODE — IMPORT OPTION CHAIN CSV"
            !endpointConfigured -> if (isTrueDataFuture) "TRUEDATA ADAPTER STANDBY (Subscription Required)" else "FREE MODE — MANUAL / CSV"
            activeContracts > 0 && staleChains == 0 -> "VERIFIED OPTION CHAIN ($activeContracts contracts)"
            staleChains > 0 -> "STALE DATA (Signals Automatically Blocked)"
            isExchangeClosed -> "MARKET CLOSED (${marketStatus.label} in IST)"
            else -> "AWAITING VERIFIED OPTION CHAIN"
        }

        val hasReceivedMarketData = validQuotes > 0 || activeContracts > 0 || futuresReady > 0
        val exchangeTsIst = latestExchangeTsSec?.let { IndianMarketClock.formatIstShort(it * 1000L) }
            ?: if (isFreeMode) "Free Mode (TradingView Widgets + Manual/CSV)" else "No verified exchange timestamp"
        val dataTsIst = latestExchangeTsSec?.let { IndianMarketClock.formatIstShort(it * 1000L) }
            ?: if (hasReceivedMarketData) telemetry.lastUpdatedIst else if (isFreeMode) "Free Mode Ready" else "No market data received yet"
        val marketDataIst = if (hasReceivedMarketData) telemetry.lastUpdatedIst else if (isFreeMode) "Free Mode (Manual/CSV/Widgets)" else "No market data received yet"

        val lastDiagIst = diagnosticsState?.lastCheckedIst
            ?.takeIf { it.isNotBlank() && it != "Not checked yet" }
            ?: telemetry.lastDiagnosticIst

        val providerHealthStatus = when {
            !isNetworkOnline -> "OFFLINE (No Internet)"
            isFreeMode -> "FREE MODE ACTIVE (Zero Broker Keys)"
            !endpointConfigured -> if (isTrueDataFuture) "TRUEDATA ADAPTER STANDBY" else "NOT CONFIGURED"
            telemetry.providerReachable == true -> "PROVIDER HEALTHY (${telemetry.lastLatencyMs} ms)"
            telemetry.providerReachable == false -> "UNREACHABLE / ERROR"
            else -> "Standby"
        }

        val providerAuthStatus = when {
            isFreeMode -> "Not Required (Free Mode)"
            !endpointConfigured -> "Subscription Required (Future Adapter)"
            diagnosticsState != null && diagnosticsState.authStatus != "Not authenticated" -> diagnosticsState.authStatus
            else -> "Standby"
        }

        val subscriptionPermissionsLabel = when {
            isFreeMode -> "Free Mode: Official TradingView Widgets + Manual/CSV/Historical"
            !endpointConfigured -> "Authorized Market Data Plan Required"
            diagnosticsState != null -> diagnosticsState.subscriptionPermissionStatus
            else -> telemetry.subscriptionPermissionsStatus
        }

        val tokenExpiryStatus = when {
            isFreeMode -> "Not Required (Free Mode)"
            else -> telemetry.tokenValidityStatus
        }

        val dataFreshnessLabel = when {
            isFreeMode -> "FREE MODE — WIDGETS / MANUAL / CSV"
            status == FeedConnectionStatus.LIVE -> "REAL-TIME VERIFIED SNAPSHOT"
            status == FeedConnectionStatus.STALE_OPTION_CHAIN -> "STALE (>${LIVE_STALENESS_THRESHOLD_SEC}s) — SIGNALS BLOCKED"
            status == FeedConnectionStatus.DELAYED -> "DELAYED — LIVE SIGNALS BLOCKED"
            status == FeedConnectionStatus.MARKET_CLOSED -> "MARKET CLOSED (${marketStatus.label})"
            status == FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED -> "STANDBY — FREE MODE ACTIVE"
            else -> "OFFLINE — NO LIVE DATA"
        }

        val lastTickIst = when {
            isFreeMode -> "Free Mode (TradingView Widgets + Manual/CSV)"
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
            reconnectAttemptCount = reconnectAttempts,
            rateLimitRemaining = telemetry.rateLimitRemaining,
            lastLatencyMs = telemetry.lastLatencyMs,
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
            ticksReceivedCount = 0L,
            duplicateTicksBlockedCount = 0L,
            staleTicksBlockedCount = 0L,
            missingTickAlertsCount = 0,
            instrumentBreakdown = instrumentBreakdown,
            dataFreshnessLabel = dataFreshnessLabel,
            subscriptionPermissionsLabel = subscriptionPermissionsLabel,
            exchangeTimestampIst = exchangeTsIst,
            isAuthorizedRealTimeProvider = !isFreeMode,
            isPrimaryFeedConfigured = endpointConfigured,
            tokenExpirationStatus = tokenExpiryStatus,
            restHealthStatus = telemetry.restApiHealth,
            webSocketHealthStatus = "Disabled (Free Mode)",
            lastUpdateAgeSec = telemetry.lastUpdateAgeSec,
            reconnectionHistory = telemetry.reconnectionHistory,
            deliveryNote = FREE_MODE_DELIVERY_NOTE,
            configurationWarning = configWarning
        )
    }
}
