package com.example.domain.analysis

import com.example.data.market.DhanAuthState
import com.example.data.market.DhanProfileVerification
import com.example.data.market.DhanWebSocketManager
import com.example.data.market.InstrumentMasterSyncReport
import com.example.data.market.WebSocketFeedMetrics
import com.example.data.market.WebSocketFeedState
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
 * DhanHQ Feed Health Monitor.
 *
 * Aggregates REST API health, WebSocket health, Data API subscription verification,
 * token expiration status, instrument master sync status, feed latency, last update age,
 * reconnection history, and error logs into an honest, transparent health report.
 */
object FeedHealthMonitor {

    fun buildReport(
        isNetworkOnline: Boolean,
        isConnectionConfigured: Boolean,
        profileVerification: DhanProfileVerification?,
        telemetry: ProviderTelemetry,
        webSocketMetrics: WebSocketFeedMetrics,
        instrumentSyncReport: InstrumentMasterSyncReport,
        quotes: List<MarketQuote>,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): FeedHealthReport {
        val combinedErr = listOfNotNull(webSocketMetrics.lastError, telemetry.lastError)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val hasTokenExpired = profileVerification?.authState == DhanAuthState.TOKEN_EXPIRED ||
            combinedErr.any { it.contains("TOKEN_EXPIRED", true) || it.contains("DH-901", true) || it.contains("HTTP 401", true) }

        val hasAuthFailed = profileVerification?.authState == DhanAuthState.INVALID_TOKEN ||
            webSocketMetrics.state == WebSocketFeedState.AUTH_FAILED ||
            combinedErr.any { it.contains("AUTHENTICATION_FAILED", true) || it.contains("HTTP 403", true) }

        val hasDataPlanInactive = profileVerification?.authState == DhanAuthState.AUTHENTICATED_DATA_PLAN_INACTIVE ||
            combinedErr.any { it.contains("DATA_API_SUBSCRIPTION_REQUIRED", true) || it.contains("806") }

        val latestReceiptMs = listOfNotNull(
            webSocketMetrics.lastTickEpochMs,
            quotes.mapNotNull { it.localReceiptEpochMs }.maxOrNull()
        ).maxOrNull()

        val lastUpdateAgeSec = latestReceiptMs?.let { ((nowEpochMillis - it) / 1000L).coerceAtLeast(0L) }
            ?: telemetry.lastUpdateAgeSec

        val realTimeQuoteCount = quotes.count { it.freshness == DataFreshness.REAL_TIME && it.lastPrice != null }
        val isHealthyLive = isNetworkOnline &&
            isConnectionConfigured &&
            !hasTokenExpired &&
            !hasAuthFailed &&
            !hasDataPlanInactive &&
            (webSocketMetrics.state == WebSocketFeedState.LIVE_CONNECTED && webSocketMetrics.ticksReceivedCount > 0L || realTimeQuoteCount > 0)

        val overallStatus = when {
            !isNetworkOnline -> FeedConnectionStatus.OFFLINE
            !isConnectionConfigured -> FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED
            hasTokenExpired -> FeedConnectionStatus.TOKEN_EXPIRED
            hasAuthFailed || hasDataPlanInactive -> FeedConnectionStatus.AUTHENTICATION_FAILED
            webSocketMetrics.state == WebSocketFeedState.CONNECTING -> FeedConnectionStatus.CONNECTING
            webSocketMetrics.state == WebSocketFeedState.RECONNECTING -> FeedConnectionStatus.RECONNECTING
            isHealthyLive -> FeedConnectionStatus.LIVE
            else -> FeedConnectionStatus.OFFLINE
        }

        val restHealth = when {
            !isNetworkOnline -> "OFFLINE (No Internet)"
            !isConnectionConfigured -> "CONNECTION NOT CONFIGURED"
            hasTokenExpired -> "TOKEN EXPIRED"
            hasDataPlanInactive -> "DATA API PLAN INACTIVE"
            telemetry.restApiHealth != "Not checked" -> telemetry.restApiHealth
            telemetry.providerReachable == true -> "HEALTHY (${telemetry.lastLatencyMs}ms)"
            telemetry.providerReachable == false -> "UNREACHABLE"
            else -> "Standby (Run Test Connection)"
        }

        val wsHealth = when {
            !isNetworkOnline -> "OFFLINE (No Internet)"
            !isConnectionConfigured -> "CONNECTION NOT CONFIGURED"
            webSocketMetrics.state == WebSocketFeedState.LIVE_CONNECTED ->
                "LIVE CONNECTED (${webSocketMetrics.ticksReceivedCount} updates • ${DhanWebSocketManager.DELIVERY_CADENCE_NOTE})"
            webSocketMetrics.state == WebSocketFeedState.RECONNECTING ->
                "RECONNECTING (Attempt #${webSocketMetrics.reconnectAttemptCount})"
            webSocketMetrics.state == WebSocketFeedState.AUTH_FAILED ->
                if (hasTokenExpired) "TOKEN EXPIRED" else "AUTH FAILED"
            else -> webSocketMetrics.state.label
        }

        val dataApiStatus = when {
            !isConnectionConfigured -> "Not configured (Dhan Data API required separately from Trading API)"
            profileVerification != null -> profileVerification.dataPlanStatus
            else -> telemetry.subscriptionPermissionsStatus
        }

        val tokenStatus = when {
            !isConnectionConfigured -> "Not configured"
            hasTokenExpired -> "EXPIRED — Refresh in Owner Control Centre"
            profileVerification != null -> profileVerification.tokenValidity
            else -> telemetry.tokenValidityStatus
        }

        val masterStatus = when {
            instrumentSyncReport.success ->
                "SYNCED (${instrumentSyncReport.totalRecords} contracts • ${instrumentSyncReport.syncedAtIst})"
            instrumentSyncReport.errorMessage != null ->
                "SYNC FAILED (${instrumentSyncReport.errorMessage})"
            else ->
                "Core IDs loaded • Run Refresh Instruments for full NSE/BSE F&O master"
        }

        val lastUpdateIst = latestReceiptMs?.let { IndianMarketClock.formatIstShort(it) }
            ?: telemetry.lastUpdatedIst

        return FeedHealthReport(
            overallStatus = overallStatus,
            restApiHealth = restHealth,
            webSocketHealth = wsHealth,
            dataApiSubscriptionStatus = dataApiStatus,
            tokenExpirationStatus = tokenStatus,
            instrumentMasterStatus = masterStatus,
            feedLatencyMs = maxOf(telemetry.lastLatencyMs, webSocketMetrics.lastLatencyMs),
            lastUpdateAgeSec = lastUpdateAgeSec,
            lastSuccessfulUpdateIst = lastUpdateIst,
            deliveryNote = DhanWebSocketManager.DELIVERY_CADENCE_NOTE,
            reconnectionHistory = telemetry.reconnectionHistory,
            errorLogs = combinedErr,
            isHealthyForLiveTradingResearch = isHealthyLive
        )
    }
}
