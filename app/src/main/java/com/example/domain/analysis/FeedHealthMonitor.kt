package com.example.domain.analysis

import com.example.data.market.InstrumentMasterSyncReport
import com.example.domain.model.DataFreshness
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.MarketQuote
import com.example.domain.model.ProviderTelemetry
import com.example.domain.time.IndianMarketClock

data class FeedHealthReport(
    val overallStatus: FeedConnectionStatus,
    val restApiHealth: String,
    val webSocketHealth: String,
    val dataApiSubscriptionStatus: String,
    val tokenExpirationStatus: String,
    val instrumentMasterStatus: String,
    val feedLatencyMs: Long,
    val lastUpdateAgeSec: Long?,
    val lastSuccessfulUpdateIst: String,
    val deliveryNote: String,
    val reconnectionHistory: List<String>,
    val errorLogs: List<String>,
    val isHealthyForLiveTradingResearch: Boolean
)

/**
 * Signalora AI Market Data Health Monitor.
 *
 * Aggregates Free-First Mode dataset status, instrument master status, latency,
 * update age, and error logs into an honest, transparent health report.
 */
object FeedHealthMonitor {

    fun buildReport(
        isNetworkOnline: Boolean,
        isConnectionConfigured: Boolean,
        telemetry: ProviderTelemetry,
        instrumentSyncReport: InstrumentMasterSyncReport,
        quotes: List<MarketQuote>,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): FeedHealthReport {
        val combinedErr = listOfNotNull(telemetry.lastError)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val latestReceiptMs = quotes.mapNotNull { it.localReceiptEpochMs }.maxOrNull()
        val lastUpdateAgeSec = latestReceiptMs?.let { ((nowEpochMillis - it) / 1000L).coerceAtLeast(0L) }
            ?: telemetry.lastUpdateAgeSec

        val realTimeQuoteCount = quotes.count { it.freshness == DataFreshness.REAL_TIME && it.lastPrice != null }
        val isHealthyLive = isNetworkOnline && isConnectionConfigured && realTimeQuoteCount > 0

        val overallStatus = when {
            !isNetworkOnline -> FeedConnectionStatus.OFFLINE
            !isConnectionConfigured -> FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED
            isHealthyLive -> FeedConnectionStatus.LIVE
            else -> FeedConnectionStatus.OFFLINE
        }

        val restHealth = when {
            !isNetworkOnline -> "OFFLINE (No Internet)"
            !isConnectionConfigured -> "FREE MODE — MANUAL / CSV / WIDGETS"
            telemetry.restApiHealth != "Not checked" -> telemetry.restApiHealth
            telemetry.providerReachable == true -> "HEALTHY (${telemetry.lastLatencyMs}ms)"
            telemetry.providerReachable == false -> "UNREACHABLE"
            else -> "Free Mode Ready"
        }

        val dataApiStatus = when {
            !isConnectionConfigured -> "Free Mode Active (No Broker API Key Required)"
            else -> telemetry.subscriptionPermissionsStatus
        }

        val tokenStatus = when {
            !isConnectionConfigured -> "Not Required (Free Mode)"
            else -> telemetry.tokenValidityStatus
        }

        val masterStatus = when {
            instrumentSyncReport.success ->
                "LOADED (${instrumentSyncReport.totalRecords} contracts • ${instrumentSyncReport.syncedAtIst})"
            instrumentSyncReport.errorMessage != null ->
                "ERROR (${instrumentSyncReport.errorMessage})"
            else ->
                "Core NSE/BSE Index & Equity Catalog Loaded"
        }

        val lastUpdateIst = latestReceiptMs?.let { IndianMarketClock.formatIstShort(it) }
            ?: telemetry.lastUpdatedIst

        return FeedHealthReport(
            overallStatus = overallStatus,
            restApiHealth = restHealth,
            webSocketHealth = "Disabled (Free Mode)",
            dataApiSubscriptionStatus = dataApiStatus,
            tokenExpirationStatus = tokenStatus,
            instrumentMasterStatus = masterStatus,
            feedLatencyMs = telemetry.lastLatencyMs,
            lastUpdateAgeSec = lastUpdateAgeSec,
            lastSuccessfulUpdateIst = lastUpdateIst,
            deliveryNote = LiveDataValidationEngine.FREE_MODE_DELIVERY_NOTE,
            reconnectionHistory = telemetry.reconnectionHistory,
            errorLogs = combinedErr,
            isHealthyForLiveTradingResearch = isHealthyLive
        )
    }
}
