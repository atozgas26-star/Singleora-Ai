package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firebase.SignaloraRepository
import com.example.domain.config.SignaloraFeatureFlags
import com.example.domain.model.CapitalProtectionConfig
import com.example.domain.model.CapitalProtectionStatus
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.NextBestTradeOpportunity
import com.example.domain.model.SignalConfirmationStage
import com.example.domain.validation.InstitutionalFeedBadgeKind
import com.example.domain.validation.SettingsSecurityValidators
import com.example.ui.components.ConfirmationStageChip
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.EvidenceScoreChip
import com.example.ui.components.InstitutionalSectionCard
import com.example.ui.components.InstitutionalStatusBadge
import com.example.ui.components.TradeActionChip
import com.example.ui.theme.HighlightCyan
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import java.util.Locale

@Composable
fun TradeReviewScreen(
    opportunity: NextBestTradeOpportunity?,
    protectionStatus: CapitalProtectionStatus,
    onBack: () -> Unit,
    onConfirmReview: (actualEntry: Double?, actualExit: Double?, actualQty: Int?, notes: String) -> Unit
) {
    val ext = LocalSignaloraColors.current
    var actualEntryInput by remember(opportunity?.tradingSymbol) { mutableStateOf("") }
    var actualExitInput by remember(opportunity?.tradingSymbol) { mutableStateOf("") }
    var actualQtyInput by remember(opportunity?.tradingSymbol) {
        mutableStateOf(opportunity?.suggestedQuantity?.toString() ?: "")
    }
    var reviewNotes by remember(opportunity?.tradingSymbol) { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 880.dp).fillMaxSize().testTag("trade_review_list"),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Column {
                            Text("TRADE REVIEW & CONFIRM", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Decision Support Only • Zero Broker Execution", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
                        }
                    }
                    opportunity?.let { EvidenceScoreChip(it.evidenceBreakdown.totalScore) }
                }
            }

            if (opportunity == null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("No Trade Setup Selected", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Return to Home or Analytics to pick an evaluated opportunity to review.", style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = onBack) { Text("Back to Dashboard") }
                        }
                    }
                }
                return@LazyColumn
            }

            // No-broker-execution safety banner
            item {
                Surface(
                    color = ext.warningContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("trade_review_disclaimer")
                ) {
                    Text(
                        text = "NO BROKER ORDER EXECUTION: Signalora AI logs your pre-trade decision review and optional manual broker entry/exit prices locally. Always verify live quotes and execute orders yourself on your registered Indian broker.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Core Opportunity Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().border(1.5.dp, ext.royalIndigo.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TradeActionChip(opportunity.actionType)
                            ConfirmationStageChip(opportunity.confirmationStage)
                        }
                        Text(opportunity.displayTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${opportunity.instrumentSymbol} • ${opportunity.exchange.name} • ${opportunity.segment.displayName} • ${opportunity.timeframe.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            DataFreshnessChip(opportunity.dataFreshness)
                            Text("Regime: ${opportunity.regime.label}", style = MaterialTheme.typography.labelSmall, color = HighlightCyan)
                        }
                        opportunity.shortSellingNote?.let { note ->
                            Surface(color = ext.sellContainer, shape = RoundedCornerShape(8.dp)) {
                                Text(note, style = MaterialTheme.typography.labelSmall, color = ext.sell, modifier = Modifier.padding(8.dp))
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Entry Zone: ${opportunity.entryZoneLow?.let { "₹$it – ₹${opportunity.entryZoneHigh}" } ?: "NONE (Stand Aside)"}",
                                    style = SignaloraMonoSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Max Acceptable Entry: ${opportunity.maxAcceptableEntry?.let { "₹$it" } ?: "N/A"} | Current: ${opportunity.currentMarketPrice?.let { "₹$it" } ?: "N/A"}",
                                    style = SignaloraMonoSmall
                                )
                                Text(
                                    text = "Stop-Loss: ${opportunity.stopLoss?.let { "₹$it" } ?: "N/A"}  |  T1: ${opportunity.target1?.let { "₹$it" } ?: "N/A"}  |  T2: ${opportunity.target2?.let { "₹$it" } ?: "N/A"}  |  T3: ${opportunity.target3?.let { "₹$it" } ?: "N/A"}",
                                    style = SignaloraMonoSmall
                                )
                                Text("Invalidation Rule: ${opportunity.invalidationRule}", style = MaterialTheme.typography.bodySmall, color = ext.sell)
                                Text(
                                    text = "Setup IST: ${opportunity.setupTimestampIst} • Valid Until: ${opportunity.expiresAtIst} (${opportunity.expiryCountdownSeconds / 60}m left)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Capital Sizing & Indian Statutory Charges
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("CAPITAL GUARDIAN SIZING & STATUTORY CHARGES", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                        Text(protectionStatus.safeguardSummary, style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = "Lot Size: ${opportunity.verifiedLotSize ?: "Unavailable"} | Suggested Qty: ${opportunity.suggestedQuantity ?: "Blocked"}",
                            style = SignaloraMonoSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Max Risk (w/ Charges): ₹${opportunity.maxLossInr ?: "N/A"} | Gross Reward: ₹${opportunity.grossRewardInr ?: "N/A"}",
                            style = SignaloraMonoSmall
                        )
                        Text(
                            text = "Est. Brokerage/STT/Exch/Stamp/GST/Slippage: ₹${opportunity.estimatedChargesAndSlippageInr ?: "N/A"} | Net Reward: ₹${opportunity.netRewardAfterCostsInr ?: "N/A"} (Net R:R 1:${opportunity.netRiskReward ?: 0.0})",
                            style = SignaloraMonoSmall,
                            color = ext.buy
                        )
                    }
                }
            }

            // Evidence Score 13-Category Breakdown
            item {
                val eb = opportunity.evidenceBreakdown
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("99/100 STRICT EVIDENCE QUALITY BREAKDOWN", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                        LinearProgressIndicator(
                            progress = { (eb.totalScore / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = if (eb.totalScore >= eb.thresholdForEnter) ext.buy else ext.warning
                        )
                        Text(eb.explanationNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        eb.categories.forEach { cat ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(cat.category, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Text("${cat.score}/${cat.maxScore} (${cat.statusNote})", style = SignaloraMonoSmall, color = if (cat.score == cat.maxScore) ext.buy else ext.warning)
                            }
                        }

                        if (eb.missingInformation.isNotEmpty()) {
                            HorizontalDivider(color = ext.cardBorder)
                            Text("Missing Feeds / Unverified Info:", style = MaterialTheme.typography.labelSmall, color = ext.warning, fontWeight = FontWeight.Bold)
                            eb.missingInformation.forEach { m -> Text("• $m", style = MaterialTheme.typography.bodySmall) }
                        }
                        if (eb.rejectionReasons.isNotEmpty()) {
                            HorizontalDivider(color = ext.cardBorder)
                            Text("Guardian Rejections:", style = MaterialTheme.typography.labelSmall, color = ext.sell, fontWeight = FontWeight.Bold)
                            eb.rejectionReasons.forEach { r -> Text("• $r", style = MaterialTheme.typography.bodySmall, color = ext.sell) }
                        }
                    }
                }
            }

            // Order Flow, Greeks & Futures Context
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("ORDER FLOW, GREEKS & FUTURES CONTEXT", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                        Text("Order Flow: ${opportunity.orderFlow.statusLabel} — ${opportunity.orderFlow.interpretation}", style = MaterialTheme.typography.bodySmall)
                        opportunity.optionGreeks?.let { g ->
                            Text(
                                text = "Greeks [${g.source.label}]: Δ=${g.delta ?: "N/A"} | Γ=${g.gamma ?: "N/A"} | Θ=${g.theta ?: "N/A"} | ν=${g.vega ?: "N/A"} | ρ=${g.rho ?: "N/A"} | IV=${g.iv ?: "N/A"}%",
                                style = SignaloraMonoSmall
                            )
                        }
                        opportunity.futuresReport?.let { fr ->
                            Text(
                                text = "Futures ${fr.symbol}: Basis=${fr.basis ?: "N/A"} (${fr.costOfCarryState.label}) • ${fr.oiPriceSummary} • ${fr.rolloverRiskLabel}",
                                style = SignaloraMonoSmall
                            )
                        }
                    }
                }
            }

            // Manual Execution Log + REVIEW & CONFIRM CTA
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("LOG REVIEW & OPTIONAL MANUAL EXECUTION", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = actualEntryInput,
                                onValueChange = { actualEntryInput = it },
                                label = { Text("Actual Entry ₹ (Opt.)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = actualExitInput,
                                onValueChange = { actualExitInput = it },
                                label = { Text("Actual Exit ₹ (Opt.)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = actualQtyInput,
                            onValueChange = { actualQtyInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Quantity Traded (Optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = reviewNotes,
                            onValueChange = { reviewNotes = it },
                            label = { Text("Trade Decision Notes (Optional)") },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                onConfirmReview(
                                    actualEntryInput.toDoubleOrNull(),
                                    actualExitInput.toDoubleOrNull(),
                                    actualQtyInput.toIntOrNull(),
                                    reviewNotes
                                )
                            },
                            enabled = !protectionStatus.isRiskLocked && opportunity.confirmationStage != SignalConfirmationStage.DATA_UNAVAILABLE,
                            colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("trade_review_confirm_button")
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("REVIEW & CONFIRM (LOG DECISION ONLY)")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConnectionDashboardScreen(
    viewModel: SignaloraViewModel,
    onBack: () -> Unit,
    onOpenAdminPanel: () -> Unit
) {
    val state by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val isLiveRunning by viewModel.isLiveServiceRunning.collectAsStateWithLifecycle()
    val isOnline by viewModel.isNetworkOnline.collectAsStateWithLifecycle()
    val maskedCredentials by viewModel.maskedCredentialSummary.collectAsStateWithLifecycle()
    val rbacTier by viewModel.rbacTier.collectAsStateWithLifecycle()
    val feedHealthLogs by viewModel.feedHealthLogs.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshingMarket.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    val restCheck = SettingsSecurityValidators.validateProviderRestUrl(prefs.providerRestBaseUrl, allowBlank = false)
    val wsCheck = SettingsSecurityValidators.validateProviderWebSocketUrl(prefs.providerWebSocketUrl, allowBlank = false)

    val (badgeBg, badgeFg) = when (state.connectionStatus) {
        FeedConnectionStatus.LIVE -> ext.buyContainer to ext.buy
        FeedConnectionStatus.CONNECTING -> ext.electricBlue.copy(alpha = 0.16f) to ext.electricBlue
        FeedConnectionStatus.RECONNECTING,
        FeedConnectionStatus.DELAYED,
        FeedConnectionStatus.STALE_OPTION_CHAIN -> ext.warningContainer to ext.warning
        FeedConnectionStatus.MARKET_CLOSED -> ext.electricBlue.copy(alpha = 0.16f) to ext.electricBlue
        else -> ext.sellContainer to ext.sell
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 880.dp).fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Column {
                            Text("LIVE FEED HEALTH & TELEMETRY", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("NSE • BSE • Real-Time WebSocket & Feed Protection", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        InstitutionalStatusBadge(feedStatus = state.connectionStatus)
                        Surface(color = badgeBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.testTag("connection_status_badge")) {
                            Text(
                                text = state.connectionStatus.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeFg,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (isRefreshing || state.connectionStatus == FeedConnectionStatus.CONNECTING || state.connectionStatus == FeedConnectionStatus.RECONNECTING) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            if (state.connectionStatus != FeedConnectionStatus.LIVE) {
                item {
                    val calloutBg = when (state.connectionStatus) {
                        FeedConnectionStatus.MARKET_CLOSED,
                        FeedConnectionStatus.CONNECTING -> ext.electricBlue.copy(alpha = 0.12f)
                        FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED,
                        FeedConnectionStatus.DELAYED,
                        FeedConnectionStatus.RECONNECTING -> ext.warningContainer
                        else -> ext.sellContainer
                    }
                    val calloutFg = when (state.connectionStatus) {
                        FeedConnectionStatus.MARKET_CLOSED,
                        FeedConnectionStatus.CONNECTING -> ext.electricBlue
                        FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED,
                        FeedConnectionStatus.DELAYED,
                        FeedConnectionStatus.RECONNECTING -> ext.warning
                        else -> ext.sell
                    }
                    val calloutBody = when (state.connectionStatus) {
                        FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED ->
                            "CONNECTION NOT CONFIGURED: Configure your DhanHQ API v2 Client ID & Access Token (or secure Dhan HTTPS/WSS backend) in Owner Control Centre to activate live NSE/BSE feeds & Option Chain."
                        FeedConnectionStatus.TOKEN_EXPIRED ->
                            "TOKEN EXPIRED: Your DhanHQ access token expired or was rejected (HTTP 401 / DH-901). Use Refresh Token in Owner Control Centre."
                        FeedConnectionStatus.AUTHENTICATION_FAILED ->
                            "AUTHENTICATION / DATA API REQUIRED: DhanHQ rejected credentials or your Data API subscription is inactive. Trading API alone does not include Dhan Market Data API."
                        FeedConnectionStatus.MARKET_CLOSED ->
                            "MARKET CLOSED: Indian exchanges (NSE/BSE) are closed right now. Live AI trade signals wait until the next trading session (09:15–15:30 IST)."
                        FeedConnectionStatus.OFFLINE,
                        FeedConnectionStatus.FEED_DISCONNECTED ->
                            "OFFLINE: Network or DhanHQ live market feed is disconnected. Automatic exponential backoff will reconnect when connectivity returns."
                        FeedConnectionStatus.CONNECTING ->
                            "CONNECTING: Authenticating DhanHQ API v2 and awaiting verified real-time exchange updates..."
                        FeedConnectionStatus.RECONNECTING ->
                            "RECONNECTING: Recovering DhanHQ WebSocket stream with automatic exponential backoff (attempt #${state.reconnectAttemptCount})."
                        FeedConnectionStatus.STALE_OPTION_CHAIN ->
                            "STALE DATA PROTECTION ACTIVE: Incoming DhanHQ updates or option-chain exchange timestamps exceeded freshness thresholds. Signals are automatically blocked."
                        FeedConnectionStatus.DELAYED ->
                            "DELAYED DATA BLOCKED: Delayed feeds are never labeled LIVE and cannot generate actionable trading signals."
                        FeedConnectionStatus.LIVE -> ""
                    }
                    Surface(color = calloutBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = calloutBody,
                                style = MaterialTheme.typography.bodySmall,
                                color = calloutFg,
                                fontWeight = FontWeight.SemiBold
                            )
                            if ((state.connectionStatus == FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED ||
                                    state.connectionStatus == FeedConnectionStatus.DELAYED) &&
                                rbacTier.canOperateDiagnostics
                            ) {
                                Button(
                                    onClick = onOpenAdminPanel,
                                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                    modifier = Modifier.fillMaxWidth().testTag("feed_configure_authorized_provider_button")
                                ) {
                                    Text("Configure Authorized Real-Time Provider")
                                }
                            }
                        }
                    }
                }
            }

            // Section 1: Live Status Summary
            item {
                InstitutionalSectionCard(
                    title = "1. LIVE CONNECTION & PROVIDER STATUS",
                    badge = { InstitutionalStatusBadge(feedStatus = state.connectionStatus) }
                ) {
                    TelemetryRow("Actual Feed Status", state.connectionStatus.label)
                    TelemetryRow("Data Source", state.providerName)
                    TelemetryRow("Feed Cadence", state.deliveryNote)
                    TelemetryRow("Data Freshness", state.dataFreshnessLabel)
                    TelemetryRow("Dhan Data API Status", state.subscriptionPermissionsLabel)
                    TelemetryRow("Token Expiration", state.tokenExpirationStatus)
                    TelemetryRow("REST API Health", state.restHealthStatus)
                    TelemetryRow("WebSocket Health", state.webSocketHealthStatus)
                    TelemetryRow("Exchange Timestamp", state.exchangeTimestampIst)
                    TelemetryRow("Last Update Time", state.lastReceivedTickIst)
                    TelemetryRow("Last Update Age", state.lastUpdateAgeSec?.let { "${it}s ago" } ?: "--")
                    TelemetryRow("Feed Latency", if (state.lastLatencyMs > 0L) "${state.lastLatencyMs} ms" else "-- ms")
                    TelemetryRow("Market Session", state.marketStatus.label)
                    TelemetryRow("Device Network", if (isOnline) "ONLINE" else "OFFLINE")
                    TelemetryRow("Live Service", if (isLiveRunning) "ACTIVE (Auto-Start Ready)" else "STOPPED BY OWNER")
                    TelemetryRow("Last Synchronization", state.lastMarketDataIst)
                }
            }

            // Section 2: Authorized Endpoints & Authentication
            item {
                InstitutionalSectionCard(
                    title = "2. DHANHQ V2 ENDPOINTS & AUTHENTICATION",
                    badge = {
                        InstitutionalStatusBadge(
                            kind = when {
                                restCheck.isValid || wsCheck.isValid -> InstitutionalFeedBadgeKind.LIVE
                                prefs.providerRestBaseUrl.isBlank() && prefs.providerWebSocketUrl.isBlank() -> InstitutionalFeedBadgeKind.NOT_CONFIGURED
                                else -> InstitutionalFeedBadgeKind.ERROR
                            },
                            customLabel = when {
                                restCheck.isValid && wsCheck.isValid -> "REST + WSS"
                                restCheck.isValid -> "REST ONLY"
                                wsCheck.isValid -> "WSS ONLY"
                                else -> "DEFAULT DHAN"
                            }
                        )
                    }
                ) {
                    TelemetryRow("Credentials (Encrypted)", maskedCredentials)
                    TelemetryRow("Dhan Auth Status", state.providerAuthStatus)
                    TelemetryRow("Provider Health", "${state.providerHealthStatus} • Diag: ${state.lastDiagnosticIst}")
                    TelemetryRow("REST Endpoint", prefs.providerRestBaseUrl.ifBlank { "https://api.dhan.co/v2" })
                    TelemetryRow("WebSocket Endpoint", prefs.providerWebSocketUrl.ifBlank { "wss://api-feed.dhan.co" })
                    TelemetryRow("WebSocket Stream", state.websocketStatus)
                    if (state.reconnectionHistory.isNotEmpty()) {
                        HorizontalDivider(color = ext.cardBorder)
                        Text("Recent Reconnection History:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        state.reconnectionHistory.take(4).forEach { entry ->
                            Text("• $entry", style = SignaloraMonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Section 3: Instrument Master, Option Chain & Automatic Feed Protection
            item {
                val bd = state.instrumentBreakdown
                val instrumentSummary = if (bd.total > 0) {
                    "${state.instrumentMasterCount} total (NSE ${bd.nseCount} / BSE ${bd.bseCount} • Cash ${bd.cashCount} / F&O ${bd.fnoCount} / Idx ${bd.indicesCount})"
                } else {
                    "${state.instrumentMasterCount} contracts"
                }
                InstitutionalSectionCard(
                    title = "3. AUTOMATIC FEED PROTECTION & COVERAGE",
                    badge = {
                        InstitutionalStatusBadge(
                            kind = if (state.staleTicksBlockedCount > 0 || state.missingTickAlertsCount > 0) {
                                InstitutionalFeedBadgeKind.ERROR
                            } else if (state.ticksReceivedCount > 0 || state.validQuotesCount > 0) {
                                InstitutionalFeedBadgeKind.LIVE
                            } else {
                                InstitutionalFeedBadgeKind.OFFLINE
                            },
                            customLabel = "${state.ticksReceivedCount} TICKS"
                        )
                    }
                ) {
                    TelemetryRow("Instrument Master", instrumentSummary)
                    TelemetryRow("Option-Chain Status", "${state.optionChainStatus} (${state.activeContractsCount} contracts)")
                    TelemetryRow("Futures Feeds Ready", "${state.futuresFeedsReadyCount}")
                    TelemetryRow("Quotes Integrity", "${state.validQuotesCount} valid • ${state.staleSymbolsCount} stale • ${state.unavailableSymbolsCount} unavailable")
                    TelemetryRow("Live Ticks Accepted", "${state.ticksReceivedCount}")
                    TelemetryRow("Duplicate Ticks Blocked", "${state.duplicateTicksBlockedCount}")
                    TelemetryRow("Stale Ticks Blocked", "${state.staleTicksBlockedCount}")
                    TelemetryRow("Missing-Tick Alerts", "${state.missingTickAlertsCount}")
                    TelemetryRow("Reconnect Attempts", "${state.reconnectAttemptCount}")
                }
            }

            // Section 4: Feed Errors & Live Controls
            item {
                val hasFeedIssues = state.feedErrors.isNotEmpty() || state.staleSymbolsCount > 0
                InstitutionalSectionCard(
                    title = "4. FEED ERRORS & STREAM CONTROLS",
                    badge = {
                        InstitutionalStatusBadge(
                            kind = if (hasFeedIssues) InstitutionalFeedBadgeKind.ERROR else InstitutionalFeedBadgeKind.LIVE,
                            customLabel = if (hasFeedIssues) "${state.feedErrors.size} ISSUES" else "CLEAN"
                        )
                    }
                ) {
                    if (state.feedErrors.isEmpty()) {
                        Text(
                            text = "Zero active feed or staleness errors reported.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.buy
                        )
                    } else {
                        state.feedErrors.forEach { err ->
                            Text("• $err", style = MaterialTheme.typography.bodySmall, color = ext.sell)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { viewModel.startLiveFeed(isAutoStartup = false) },
                            colors = ButtonDefaults.buttonColors(containerColor = ext.buy, contentColor = PureWhite),
                            modifier = Modifier.weight(1f).testTag("feed_start_live_button")
                        ) { Text("Start Live") }
                        OutlinedButton(
                            onClick = { viewModel.stopLiveFeed() },
                            modifier = Modifier.weight(1f).testTag("feed_stop_live_button")
                        ) { Text("Stop Live", color = ext.sell) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { viewModel.reconnectMarketFeed() },
                            colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                            modifier = Modifier.weight(1f).testTag("reconnect_feed_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Reconnect")
                        }
                        if (rbacTier.canOperateDiagnostics) {
                            OutlinedButton(
                                onClick = { viewModel.testProviderConnection() },
                                modifier = Modifier.weight(1f).testTag("feed_test_connection_button")
                            ) {
                                Text("Test Connection")
                            }
                        } else {
                            OutlinedButton(onClick = onOpenAdminPanel, modifier = Modifier.weight(1f)) {
                                Text("Owner Controls")
                            }
                        }
                    }
                    if (rbacTier.canOperateDiagnostics) {
                        OutlinedButton(onClick = onOpenAdminPanel, modifier = Modifier.fillMaxWidth()) {
                            Text("Open Owner Control Centre")
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        .testTag("feed_health_logs_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("FEED HEALTH TRANSITION LOGS (${feedHealthLogs.size})", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                        if (feedHealthLogs.isEmpty()) {
                            Text("No feed transitions logged in this session yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            feedHealthLogs.take(12).forEach { entry ->
                                Text(
                                    text = "[${entry.timestampIst}] ${entry.status.label} • ${entry.providerName}: ${entry.message}",
                                    style = SignaloraMonoSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.46f))
        Text(value, style = SignaloraMonoSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(0.54f))
    }
}

@Composable
fun CapitalGuardianSettingsScreen(
    viewModel: SignaloraViewModel,
    onBack: () -> Unit
) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val status by viewModel.capitalProtectionStatus.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    val cfg = prefs.capitalProtectionConfig

    var capital by remember(cfg) { mutableStateOf(cfg.capitalInr.toLong().toString()) }
    var riskTrade by remember(cfg) { mutableStateOf(cfg.riskPerTradePct.toString()) }
    var dailyLoss by remember(cfg) { mutableStateOf(cfg.maxDailyLossPct.toString()) }
    var maxTrades by remember(cfg) { mutableStateOf(cfg.maxTradesPerDay.toString()) }
    var maxConsec by remember(cfg) { mutableStateOf(cfg.maxConsecutiveLosses.toString()) }
    var maxPosPct by remember(cfg) { mutableStateOf(cfg.maxPositionSizePct.toString()) }
    var minLiq by remember(cfg) { mutableStateOf(cfg.minLiquidityVolume.toString()) }
    var maxSpread by remember(cfg) { mutableStateOf(cfg.maxSpreadPct.toString()) }
    var slippage by remember(cfg) { mutableStateOf(cfg.slippagePct.toString()) }
    var brokerage by remember(cfg) { mutableStateOf(cfg.brokeragePerOrderInr.toString()) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Column {
                        Text("CAPITAL PROTECTION GUARDIAN", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Hard Stop Risk Locks & Realistic Cost Model", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
                    }
                }
            }

            item {
                Surface(
                    color = if (status.isRiskLocked) ext.sellContainer else ext.buyContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (status.isRiskLocked) "STATUS: RISK LOCK ACTIVE" else "STATUS: GUARDIAN PROTECTED",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (status.isRiskLocked) ext.sell else ext.buy,
                            fontWeight = FontWeight.Bold
                        )
                        Text(status.safeguardSummary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("EMERGENCY STOP LOCK", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ext.sell)
                                Text("Immediately blocks all new trade setups while keeping exit alerts active.", style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(
                                checked = cfg.emergencyStopActive,
                                onCheckedChange = { viewModel.toggleEmergencyStop() },
                                modifier = Modifier.testTag("emergency_stop_switch")
                            )
                        }
                        HorizontalDivider(color = ext.cardBorder)
                        OutlinedTextField(value = capital, onValueChange = { capital = it.filter { ch -> ch.isDigit() } }, label = { Text("Trading Capital (INR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = riskTrade, onValueChange = { riskTrade = it }, label = { Text("Risk/Trade %") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = dailyLoss, onValueChange = { dailyLoss = it }, label = { Text("Max Daily Loss %") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = maxTrades, onValueChange = { maxTrades = it.filter { ch -> ch.isDigit() } }, label = { Text("Max Trades/Day") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = maxConsec, onValueChange = { maxConsec = it.filter { ch -> ch.isDigit() } }, label = { Text("Max Loss Streak") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = maxPosPct, onValueChange = { maxPosPct = it }, label = { Text("Max Position %") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = minLiq, onValueChange = { minLiq = it.filter { ch -> ch.isDigit() } }, label = { Text("Min Liquidity Vol") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = maxSpread, onValueChange = { maxSpread = it }, label = { Text("Max Spread %") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = slippage, onValueChange = { slippage = it }, label = { Text("Slippage %") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = brokerage, onValueChange = { brokerage = it }, label = { Text("Brokerage ₹/Order") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Button(
                            onClick = {
                                viewModel.updateCapitalProtectionConfig(
                                    CapitalProtectionConfig(
                                        capitalInr = (capital.toDoubleOrNull() ?: cfg.capitalInr).coerceIn(1_000.0, 100_000_000.0),
                                        riskPerTradePct = (riskTrade.toDoubleOrNull() ?: cfg.riskPerTradePct).coerceIn(0.1, 5.0),
                                        maxDailyLossPct = (dailyLoss.toDoubleOrNull() ?: cfg.maxDailyLossPct).coerceIn(0.2, 10.0),
                                        maxTradesPerDay = (maxTrades.toIntOrNull() ?: cfg.maxTradesPerDay).coerceIn(1, 20),
                                        maxConsecutiveLosses = (maxConsec.toIntOrNull() ?: cfg.maxConsecutiveLosses).coerceIn(1, 10),
                                        maxPositionSizePct = (maxPosPct.toDoubleOrNull() ?: cfg.maxPositionSizePct).coerceIn(5.0, 100.0),
                                        minLiquidityVolume = (minLiq.toLongOrNull() ?: cfg.minLiquidityVolume).coerceAtLeast(100L),
                                        maxSpreadPct = (maxSpread.toDoubleOrNull() ?: cfg.maxSpreadPct).coerceIn(0.2, 15.0),
                                        slippagePct = (slippage.toDoubleOrNull() ?: cfg.slippagePct).coerceIn(0.0, 3.0),
                                        brokeragePerOrderInr = (brokerage.toDoubleOrNull() ?: cfg.brokeragePerOrderInr).coerceIn(0.0, 500.0),
                                        emergencyStopActive = cfg.emergencyStopActive
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                            modifier = Modifier.fillMaxWidth().testTag("save_capital_guardian_button")
                        ) {
                            Text("Save Capital Protection Rules")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MoreHubScreen(
    viewModel: SignaloraViewModel,
    onNavigateWatchlist: () -> Unit,
    onNavigatePortfolio: () -> Unit,
    onNavigateConnectionDashboard: () -> Unit,
    onNavigateCapitalGuardian: () -> Unit,
    onNavigateScanner: () -> Unit,
    onNavigateDerivatives: () -> Unit,
    onNavigateAlerts: () -> Unit,
    onNavigateAiAssistant: () -> Unit,
    onNavigateVisualStudio: () -> Unit,
    onNavigateProfile: () -> Unit,
    onNavigateAdminPanel: () -> Unit,
    onNavigateSettings: () -> Unit = onNavigateProfile
) {
    val feedState by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val cpStatus by viewModel.capitalProtectionStatus.collectAsStateWithLifecycle()
    val rbacTier by viewModel.rbacTier.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    val itemsList = buildList {
        add(Triple("Settings Hub (12 Sections)", "Searchable settings, themes, risk, provider & security", Icons.Default.Settings to onNavigateSettings))
        add(Triple("Live Feed Connection Dashboard", "Status: ${feedState.connectionStatus.label} • ${feedState.activeContractsCount} contracts", Icons.Default.Router to onNavigateConnectionDashboard))
        add(Triple("Capital Protection Guardian", cpStatus.safeguardSummary, Icons.Default.Security to onNavigateCapitalGuardian))
        add(Triple("Watchlists (NSE / BSE)", "Custom symbol lists & live/delayed quotes", Icons.Default.Bookmark to onNavigateWatchlist))
        add(Triple("Paper Portfolio Tracker", "Paper-tracked holdings, P&L & performance", Icons.Default.AccountBalanceWallet to onNavigatePortfolio))
        add(Triple("Stock Scanner (NSE / BSE)", "Filter by NIFTY, F&O, breakout & momentum", Icons.Default.Radar to onNavigateScanner))
        add(Triple("Option Chain & Futures Intelligence", "6 Indices + Stock Options, Greeks & Basis", Icons.Default.CandlestickChart to onNavigateDerivatives))
        add(Triple("Alerts & IST Notifications", "Price targets, SL hits & EXIT alerts", Icons.Default.Notifications to onNavigateAlerts))
        add(Triple("Signalora AI Assistant", "Grounded market & technical research chat", Icons.Default.AutoAwesome to onNavigateAiAssistant))
        add(Triple("AI Visual Studio", "Create market visual charts & reports", Icons.Default.Brush to onNavigateVisualStudio))
        add(Triple("Legacy Profile & Disclosures", "Quick risk acknowledgement & account controls", Icons.Default.Person to onNavigateProfile))
        if (rbacTier.canViewControlCentre) {
            add(Triple("Owner Control Centre", "${rbacTier.label} • ${SignaloraRepository.BOOTSTRAPPED_SUPER_ADMIN_EMAIL}", Icons.Default.AdminPanelSettings to onNavigateAdminPanel))
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 880.dp).fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Surface(
                    color = ext.royalIndigo.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.royalIndigo.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = HighlightCyan)
                            Text("PRIVATE OWNER SYSTEM • SIGNALORA AI", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "Private Mode: ${SignaloraFeatureFlags.PRIVATE_MODE} • Zero Public Registration • Zero Broker Auto-Execution",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(itemsList) { (title, subtitle, iconAndAction) ->
                val (icon, action) = iconAndAction
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                        .clickable(onClick = action)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(icon, contentDescription = title, tint = ext.electricBlue, modifier = Modifier.size(24.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
