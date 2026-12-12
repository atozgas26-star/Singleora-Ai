package com.example.domain.analysis

import com.example.domain.model.DataFreshness
import com.example.domain.model.FeedConnectionDashboardState
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.FuturesContract
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.ProviderTelemetry
import com.example.domain.time.IndianMarketClock

/**
 * Validates exchange timestamps, stale quotes/option chains, missing contract fields,
 * and builds the live Connection Dashboard telemetry state. Never fabricates prices.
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
        if (quote.freshness == DataFreshness.UNAVAILABLE || quote.lastPrice == null) return true
        if (quote.freshness != DataFreshness.REAL_TIME) return false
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
        nowEpochMillis: Long = System.currentTimeMillis()
    ): FeedConnectionDashboardState {
        val marketStatus = IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, nowEpochMillis)
        val errors = mutableListOf<String>()
        telemetry.lastError?.takeIf { it.isNotBlank() }?.let { errors.add(it) }

        val activeContracts = optionChains.values.sumOf { ch ->
            if (ch.freshness == DataFreshness.REAL_TIME && ch.strikes.isNotEmpty()) ch.activeContractsCount else 0
        }
        val futuresReady = futuresMap.values.count {
            it.freshness == DataFreshness.REAL_TIME && it.contractPrice != null
        }
        val staleChains = optionChains.values.count { ch ->
            ch.freshness == DataFreshness.REAL_TIME && isOptionChainStale(ch, nowEpochMillis)
        }
        val validQuotes = quotes.count { it.freshness != DataFreshness.UNAVAILABLE && it.lastPrice != null }

        val status = when {
            providerMode == "LICENSED_PROXY" && !endpointConfigured -> {
                errors.add("Licensed proxy HTTPS endpoint URL not configured in Owner Control Centre.")
                FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED
            }
            providerMode == "OFFLINE_REFERENCE" -> {
                FeedConnectionStatus.DEMO_MODE
            }
            telemetry.totalRequests > 0 && telemetry.failedRequests >= telemetry.totalRequests -> {
                FeedConnectionStatus.FEED_DISCONNECTED
            }
            staleChains > 0 -> {
                errors.add("$staleChains option chain snapshot(s) exceeded ${LIVE_STALENESS_THRESHOLD_SEC}s freshness window.")
                FeedConnectionStatus.STALE_OPTION_CHAIN
            }
            providerMode == "LICENSED_PROXY" && endpointConfigured && activeContracts > 0 -> {
                FeedConnectionStatus.LIVE
            }
            validQuotes > 0 -> {
                FeedConnectionStatus.DELAYED
            }
            else -> FeedConnectionStatus.FEED_DISCONNECTED
        }

        val providerName = when (providerMode) {
            "LICENSED_PROXY" -> if (endpointConfigured) "Authorized Licensed Exchange Proxy" else "Licensed Feed (Not Configured)"
            "OFFLINE_REFERENCE" -> "Offline Safety Reference"
            else -> "Public Delayed NSE/BSE Feed (Spot Only)"
        }

        val ocStatus = when {
            providerMode == "LICENSED_PROXY" && !endpointConfigured -> "DATA PROVIDER NOT CONFIGURED"
            activeContracts > 0 && staleChains == 0 -> "REAL-TIME CHAIN CONNECTED ($activeContracts contracts)"
            staleChains > 0 -> "STALE_OPTION_CHAIN"
            else -> "DEMO MODE — Option Chain Feed Disconnected (Never Fabricated)"
        }

        val latestQuoteTs = quotes.mapNotNull { it.exchangeTimestampEpochSec }.maxOrNull()
        val dataTsIst = latestQuoteTs?.let { IndianMarketClock.formatIstShort(it * 1000L) }
            ?: telemetry.lastUpdatedIst

        return FeedConnectionDashboardState(
            providerName = providerName,
            connectionStatus = status,
            lastSuccessfulUpdateIst = telemetry.lastUpdatedIst,
            dataTimestampIst = dataTsIst,
            marketStatus = marketStatus,
            optionChainStatus = ocStatus,
            activeContractsCount = activeContracts,
            futuresFeedsReadyCount = futuresReady,
            staleSymbolsCount = staleChains + quotes.count { isQuoteStaleDuringOpenMarket(it, nowEpochMillis) },
            reconnectAttemptCount = reconnectAttempts,
            rateLimitRemaining = telemetry.rateLimitRemaining,
            lastLatencyMs = telemetry.lastLatencyMs,
            feedErrors = errors.distinct()
        )
    }
}
