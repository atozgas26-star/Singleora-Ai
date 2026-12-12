package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.GrowwSubscriptionStage
import com.example.domain.model.MarketSegment
import com.example.domain.model.RbacTier
import com.example.domain.model.StrikeMoneyness
import com.example.domain.model.UserRole
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminPanelScreen(
    viewModel: SignaloraViewModel,
    onBack: () -> Unit
) {
    val telemetry by viewModel.providerTelemetry.collectAsStateWithLifecycle()
    val systemConfig by viewModel.systemConfig.collectAsStateWithLifecycle()
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val diag by viewModel.growwDiagnosticsState.collectAsStateWithLifecycle()
    val feedState by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val admins by viewModel.adminsList.collectAsStateWithLifecycle()
    val users by viewModel.allUsersList.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogsList.collectAsStateWithLifecycle()
    val errorLogs by viewModel.errorLogsList.collectAsStateWithLifecycle()
    val localErrors by viewModel.lastDetectedErrors.collectAsStateWithLifecycle()
    val rbacTier by viewModel.rbacTier.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    var tab by remember { mutableIntStateOf(0) }

    var providerMode by remember(systemConfig, prefs.selectedMarketProvider) {
        val active = if (prefs.selectedMarketProvider in listOf("GROWW_API_PROXY", "LICENSED_PROXY", "OFFLINE_REFERENCE")) {
            prefs.selectedMarketProvider
        } else {
            systemConfig.providerMode
        }
        mutableStateOf(active)
    }
    var proxyUrl by remember(systemConfig) { mutableStateOf(systemConfig.providerBaseUrl) }
    var minConf by remember(systemConfig) { mutableStateOf(systemConfig.minConfidenceThreshold.toString()) }
    var minRr by remember(systemConfig) { mutableStateOf(systemConfig.minRiskReward.toString()) }
    var refreshSec by remember(systemConfig) { mutableStateOf(systemConfig.refreshIntervalSec.toString()) }
    var autoScan by remember(systemConfig) { mutableStateOf(systemConfig.autoScanEnabled) }
    var optionsAuto by remember(systemConfig) { mutableStateOf(systemConfig.indexOptionsAutoEnabled) }
    var minVol by remember(systemConfig) { mutableStateOf(systemConfig.minOptionVolume.toString()) }
    var minOi by remember(systemConfig) { mutableStateOf(systemConfig.minOptionOi.toString()) }
    var maxSpread by remember(systemConfig) { mutableStateOf(systemConfig.maxBidAskSpreadPct.toString()) }
    var moneyness by remember(systemConfig) { mutableStateOf(systemConfig.preferredMoneyness) }
    var expiryMin by remember(systemConfig) { mutableStateOf(systemConfig.defaultSignalExpiryMin.toString()) }
    var singleBestOnly by remember(systemConfig) { mutableStateOf(systemConfig.singleBestSignalOnly) }
    var noTradeOnStale by remember(systemConfig) { mutableStateOf(systemConfig.noTradeOnStaleData) }
    var maxRiskPct by remember(systemConfig) { mutableStateOf(systemConfig.maxRiskPerTradePct.toString()) }
    var maxDailyRiskPct by remember(systemConfig) { mutableStateOf(systemConfig.maxDailyRiskPct.toString()) }
    var privateOwnerTesting by remember(systemConfig) { mutableStateOf(systemConfig.privateOwnerTestingMode) }
    var eventShieldEnabled by remember(systemConfig) { mutableStateOf(systemConfig.eventShieldEnabled) }
    var eventShieldForcePause by remember(systemConfig) { mutableStateOf(systemConfig.eventShieldForcePause) }
    var legalVerified by remember(systemConfig) { mutableStateOf(systemConfig.legalComplianceVerified) }
    var sebiActive by remember(systemConfig) { mutableStateOf(systemConfig.sebiApprovalActive) }
    var privacyReviewed by remember(systemConfig) { mutableStateOf(systemConfig.privacyPolicyReviewed) }
    var termsReviewed by remember(systemConfig) { mutableStateOf(systemConfig.termsReviewed) }
    var securityTested by remember(systemConfig) { mutableStateOf(systemConfig.securityTested) }

    var newAdminUid by remember { mutableStateOf("") }
    var newAdminEmail by remember { mutableStateOf("") }
    var newAdminName by remember { mutableStateOf("") }
    var newAdminRole by remember { mutableStateOf("ADMIN") }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 840.dp).fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("OWNER CONTROL CENTRE (PRIVATE)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val (accessText, accessColor) = when (rbacTier) {
                        RbacTier.OWNER -> "Verified Owner Access: atozgas26@gmail.com" to ext.buy
                        RbacTier.ADMIN -> "Admin Access: Engine & Diagnostics Controls" to ext.electricBlue
                        RbacTier.STAFF -> "Staff Access: Read-Only Control Centre" to ext.warning
                        RbacTier.NON_OWNER -> "Restricted: Protected Owner Controls (Read-Only Non-Owner)" to ext.sell
                    }
                    Text(
                        text = accessText,
                        style = MaterialTheme.typography.labelSmall,
                        color = accessColor,
                        modifier = Modifier.testTag("rbac_access_banner")
                    )
                }
                TextButton(onClick = onBack) { Text("Done") }
            }

            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Controls") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Users") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Audit") })
                Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Errors (${errorLogs.size + localErrors.size})") })
            }

            when (tab) {
                0 -> LazyColumn(
                    modifier = Modifier.testTag("admin_controls_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Telemetry, Emergency Shutdown & Validated Restart Card
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("SYSTEM TELEMETRY & EMERGENCY CONTROLS", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                                Text("Provider: ${telemetry.connectionStatus} | Latency: ${telemetry.lastLatencyMs} ms", style = SignaloraMonoSmall)
                                Text("Requests: ${telemetry.totalRequests} | Failures: ${telemetry.failedRequests} | Users: ${users.size}", style = SignaloraMonoSmall)
                                Text("Last Scan: ${systemConfig.lastScanAtIst} | Scanned: ${systemConfig.instrumentsScannedCount}", style = SignaloraMonoSmall)
                                Text("Signals Generated: ${systemConfig.signalsGeneratedCount} | Guardian Rejected: ${systemConfig.rejectedSignalsCount}", style = SignaloraMonoSmall)
                                telemetry.lastError?.let { Text("Last Provider Error: $it", style = MaterialTheme.typography.bodySmall, color = ext.sell) }

                                Button(
                                    onClick = { viewModel.toggleSignalEnginePaused() },
                                    enabled = rbacTier.canEditEngineControls,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (systemConfig.signalEnginePaused) ext.buy else ext.sell,
                                        contentColor = PureWhite
                                    ),
                                    modifier = Modifier.fillMaxWidth().testTag("toggle_signal_engine_pause_button")
                                ) {
                                    Icon(if (systemConfig.signalEnginePaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (systemConfig.signalEnginePaused) "Resume Automatic Signal Engine" else "Pause Signal Engine Globally")
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { viewModel.emergencyShutdownEngine() },
                                        enabled = rbacTier.canEditEngineControls,
                                        modifier = Modifier.weight(1f).testTag("emergency_shutdown_button")
                                    ) {
                                        Text("Emergency Shutdown", color = ext.sell)
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.restartEngineAfterValidation() },
                                        enabled = rbacTier.canEditEngineControls,
                                        modifier = Modifier.weight(1f).testTag("restart_after_validation_button")
                                    ) {
                                        Text("Restart (Validated)", color = ext.buy)
                                    }
                                }
                            }
                        }
                    }

                    // Groww Trading API (Stage A / Stage B) & Diagnostics Card
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                                .testTag("groww_owner_diagnostics_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("GROWW TRADING API & FEED DIAGNOSTICS (STAGE A / STAGE B)", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                                Text("Select Market Data Provider (Device + Owner Control):", style = MaterialTheme.typography.labelSmall)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf(
                                        "PUBLIC_DELAYED_FEED" to "Public",
                                        "GROWW_API_PROXY" to "Groww API",
                                        "LICENSED_PROXY" to "Proxy",
                                        "OFFLINE_REFERENCE" to "Offline"
                                    ).forEach { (modeKey, labelText) ->
                                        FilterChip(
                                            selected = providerMode == modeKey,
                                            enabled = rbacTier.canOperateDiagnostics,
                                            onClick = {
                                                providerMode = modeKey
                                                viewModel.setSelectedMarketProvider(modeKey)
                                            },
                                            label = { Text(labelText) }
                                        )
                                    }
                                }

                                HorizontalDivider(color = ext.cardBorder)

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Stage B Paid Subscription Active", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = if (prefs.growwPaidSubscriptionActive) {
                                                "Stage B enabled: live Groww proxy endpoints unlocked (requires valid backend token)."
                                            } else {
                                                "Stage A Free Trial: paid live quote/option-chain streams stay blocked with SUBSCRIPTION REQUIRED."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (prefs.growwPaidSubscriptionActive) ext.buy else ext.warning
                                        )
                                    }
                                    Switch(
                                        checked = prefs.growwPaidSubscriptionActive,
                                        enabled = rbacTier.canOperateDiagnostics,
                                        onCheckedChange = { viewModel.setGrowwSubscriptionActive(it) },
                                        modifier = Modifier.testTag("groww_subscription_stage_switch")
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Groww Live Feed Enabled", fontWeight = FontWeight.SemiBold)
                                        Text("Controls live polling when Stage B is active.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = prefs.growwLiveFeedEnabled,
                                        enabled = rbacTier.canOperateDiagnostics,
                                        onCheckedChange = { viewModel.setGrowwLiveFeedEnabled(it) },
                                        modifier = Modifier.testTag("groww_live_feed_switch")
                                    )
                                }

                                if (diag.subscriptionStage == GrowwSubscriptionStage.FREE_TRIAL_STAGE_A) {
                                    Surface(color = ext.warningContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "STAGE A NOTICE: Subscription not active yet — live quotes, option chains, and futures show SUBSCRIPTION REQUIRED without inventing prices.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.warning,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                }

                                if (diag.isRunningCheck) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }

                                Text("Subscription Stage: ${diag.subscriptionStage.label}", style = SignaloraMonoSmall)
                                Text("Feed Status: ${feedState.connectionStatus.label}", style = SignaloraMonoSmall)
                                Text("Credentials Status: ${diag.credentialsStatus}", style = SignaloraMonoSmall)
                                Text("Auth Status: ${diag.authStatus}", style = SignaloraMonoSmall)
                                Text("Token Expiry: ${diag.tokenExpiryIst ?: "Unavailable"}", style = SignaloraMonoSmall)
                                Text("Instrument Master Count: ${diag.instrumentMasterCount} contracts", style = SignaloraMonoSmall)
                                Text("Last Diagnostic (${diag.lastCheckedIst}): ${diag.lastDiagnosticMessage}", style = MaterialTheme.typography.bodySmall, color = ext.electricBlue)

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { viewModel.testGrowwApiConnection() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("groww_test_connection_btn")
                                    ) { Text("Test API Connection") }
                                    OutlinedButton(
                                        onClick = { viewModel.validateGrowwCredentials() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("groww_validate_creds_btn")
                                    ) { Text("Validate Credentials") }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { viewModel.refreshGrowwAuthentication() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("groww_refresh_auth_btn")
                                    ) { Text("Refresh Auth") }
                                    OutlinedButton(
                                        onClick = { viewModel.checkFeedHealthDiagnostics() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("groww_check_health_btn")
                                    ) { Text("Check Feed Health") }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { viewModel.syncGrowwInstrumentMaster() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("groww_sync_instruments_btn")
                                    ) { Text("Sync Instruments") }
                                    Button(
                                        onClick = { viewModel.runFullGrowwDiagnostics() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                        modifier = Modifier.weight(1f).testTag("groww_full_diagnostics_btn")
                                    ) { Text("Run Full Diagnostics") }
                                }
                            }
                        }
                    }

                    // Segment Live Status Matrix
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("SEGMENT FEED AVAILABILITY", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                                MarketSegment.entries.forEach { seg ->
                                    val status = IndianMarketCatalog.getSegmentAvailability(seg, providerMode, prefs.growwPaidSubscriptionActive)
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(seg.displayName, style = MaterialTheme.typography.bodySmall)
                                        Text(status.label, style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
                                    }
                                }
                            }
                        }
                    }

                    // Capital Protection, Legal Gate & Signal Thresholds
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                val canManageConfig = rbacTier.canManageAdminsAndSystemConfig
                                Text("CAPITAL PROTECTION & COMPLIANCE GATE", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                                OutlinedTextField(value = proxyUrl, onValueChange = { proxyUrl = it }, enabled = canManageConfig, label = { Text("Licensed Backend Proxy HTTPS URL (No Keys Here)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("One Best Opportunity at a Time", fontWeight = FontWeight.SemiBold)
                                        Text("Withholds new signals (NO TRADE) while an open position is active.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = singleBestOnly, enabled = canManageConfig, onCheckedChange = { singleBestOnly = it })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Auto-Pause on Stale/Offline Data", fontWeight = FontWeight.SemiBold)
                                        Text("Forces NO TRADE if quote verification fails.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = noTradeOnStale, enabled = canManageConfig, onCheckedChange = { noTradeOnStale = it })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Automatic Stock Scanner Enabled")
                                    Switch(checked = autoScan, enabled = canManageConfig, onCheckedChange = { autoScan = it })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Automatic Index Options CE/PE Enabled")
                                    Switch(checked = optionsAuto, enabled = canManageConfig, onCheckedChange = { optionsAuto = it })
                                }

                                Text("Option Strike Selection Rule", style = MaterialTheme.typography.labelSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StrikeMoneyness.entries.forEach { m ->
                                        FilterChip(selected = moneyness == m.name, enabled = canManageConfig, onClick = { moneyness = m.name }, label = { Text(m.label) })
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = minConf, onValueChange = { minConf = it }, enabled = canManageConfig, label = { Text("Min Conf (40-95)") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = minRr, onValueChange = { minRr = it }, enabled = canManageConfig, label = { Text("Min R:R (e.g. 1.5)") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = maxRiskPct, onValueChange = { maxRiskPct = it }, enabled = canManageConfig, label = { Text("Signal Risk %") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = maxDailyRiskPct, onValueChange = { maxDailyRiskPct = it }, enabled = canManageConfig, label = { Text("Daily Risk Cap %") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = refreshSec, onValueChange = { refreshSec = it }, enabled = canManageConfig, label = { Text("Scan Interval (s)") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = expiryMin, onValueChange = { expiryMin = it }, enabled = canManageConfig, label = { Text("Expiry (min)") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = minVol, onValueChange = { minVol = it }, enabled = canManageConfig, label = { Text("Min Opt Vol") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = minOi, onValueChange = { minOi = it }, enabled = canManageConfig, label = { Text("Min Opt OI") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = maxSpread, onValueChange = { maxSpread = it }, enabled = canManageConfig, label = { Text("Max Spread %") }, singleLine = true, modifier = Modifier.weight(1f))
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Private Owner Testing Mode (atozgas26@gmail.com only)", modifier = Modifier.weight(1f))
                                    Switch(checked = privateOwnerTesting, enabled = canManageConfig, onCheckedChange = { privateOwnerTesting = it })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("News & Event Shield Enabled", modifier = Modifier.weight(1f))
                                    Switch(checked = eventShieldEnabled, enabled = canManageConfig, onCheckedChange = { eventShieldEnabled = it })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Event Shield Force Pause (Manual Macro Override)", modifier = Modifier.weight(1f))
                                    Switch(checked = eventShieldForcePause, enabled = canManageConfig, onCheckedChange = { eventShieldForcePause = it })
                                }

                                Surface(color = ext.warningContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "PUBLIC RELEASE & LEGAL GATE: Disable Private Owner Testing Mode ONLY after verifying all 5 items below + Indian securities-law compliance (including SEBI RA rules if required).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.warning,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("1. Indian Securities-Law Review Verified", modifier = Modifier.weight(1f))
                                    Switch(checked = legalVerified, enabled = canManageConfig, onCheckedChange = { legalVerified = it })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("2. SEBI Registration / Authorization Active", modifier = Modifier.weight(1f))
                                    Switch(checked = sebiActive, enabled = canManageConfig, onCheckedChange = { sebiActive = it })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("3. Privacy Policy Reviewed & Published", modifier = Modifier.weight(1f))
                                    Switch(checked = privacyReviewed, enabled = canManageConfig, onCheckedChange = { privacyReviewed = it })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("4. Terms & Disclaimers Reviewed", modifier = Modifier.weight(1f))
                                    Switch(checked = termsReviewed, enabled = canManageConfig, onCheckedChange = { termsReviewed = it })
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("5. Zero-Trust Security & Rules Tested", modifier = Modifier.weight(1f))
                                    Switch(checked = securityTested, enabled = canManageConfig, onCheckedChange = { securityTested = it })
                                }

                                Button(
                                    onClick = {
                                        val firestoreProviderMode = if (providerMode == "GROWW_API_PROXY") {
                                            "LICENSED_PROXY"
                                        } else {
                                            providerMode
                                        }
                                        viewModel.saveSystemConfigAsSuperAdmin(
                                            systemConfig.copy(
                                                providerMode = firestoreProviderMode,
                                                providerBaseUrl = proxyUrl,
                                                refreshIntervalSec = (refreshSec.toLongOrNull() ?: 30L).coerceIn(5L, 3600L),
                                                minConfidenceThreshold = (minConf.toLongOrNull() ?: 65L).coerceIn(40L, 95L),
                                                minRiskReward = (minRr.toDoubleOrNull() ?: 1.5).coerceIn(1.0, 10.0),
                                                autoScanEnabled = autoScan,
                                                indexOptionsAutoEnabled = optionsAuto,
                                                minOptionVolume = (minVol.toLongOrNull() ?: 5000L).coerceAtLeast(0L),
                                                minOptionOi = (minOi.toLongOrNull() ?: 10000L).coerceAtLeast(0L),
                                                maxBidAskSpreadPct = (maxSpread.toDoubleOrNull() ?: 3.5).coerceIn(0.5, 25.0),
                                                preferredMoneyness = moneyness,
                                                defaultSignalExpiryMin = (expiryMin.toLongOrNull() ?: 180L).coerceIn(5L, 20160L),
                                                monthlyPriceInr = 0L,
                                                yearlyPriceInr = 0L,
                                                premiumPriceInr = 0L,
                                                singleBestSignalOnly = singleBestOnly,
                                                noTradeOnStaleData = noTradeOnStale,
                                                maxRiskPerTradePct = (maxRiskPct.toDoubleOrNull() ?: 0.5).coerceIn(0.25, 10.0),
                                                maxDailyRiskPct = (maxDailyRiskPct.toDoubleOrNull() ?: 1.0).coerceIn(0.25, 25.0),
                                                privateOwnerTestingMode = privateOwnerTesting,
                                                eventShieldEnabled = eventShieldEnabled,
                                                eventShieldForcePause = eventShieldForcePause,
                                                legalComplianceVerified = legalVerified,
                                                sebiApprovalActive = sebiActive,
                                                privacyPolicyReviewed = privacyReviewed,
                                                termsReviewed = termsReviewed,
                                                securityTested = securityTested
                                            )
                                        )
                                    },
                                    enabled = canManageConfig,
                                    modifier = Modifier.fillMaxWidth().testTag("save_owner_config_button")
                                ) { Text("Save Owner Control & Protection Configuration") }
                            }
                        }
                    }
                }

                1 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val canManageRoles = rbacTier.canManageAdminsAndSystemConfig
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("CREATE / EDIT STAFF & ADMIN ROLE", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                                OutlinedTextField(value = newAdminUid, onValueChange = { newAdminUid = it }, enabled = canManageRoles, label = { Text("Target User UID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = newAdminEmail, onValueChange = { newAdminEmail = it }, enabled = canManageRoles, label = { Text("User Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = newAdminName, onValueChange = { newAdminName = it }, enabled = canManageRoles, label = { Text("Display Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("STAFF", "ADMIN", "SUPER_ADMIN").forEach { r ->
                                        FilterChip(selected = newAdminRole == r, enabled = canManageRoles, onClick = { newAdminRole = r }, label = { Text(r) })
                                    }
                                }
                                Button(
                                    onClick = {
                                        if (newAdminUid.isNotBlank() && newAdminEmail.isNotBlank()) {
                                            viewModel.upsertAdmin(newAdminUid, newAdminEmail, newAdminName.ifBlank { "Ops Member" }, newAdminRole, "ACTIVE")
                                        }
                                    },
                                    enabled = canManageRoles,
                                    modifier = Modifier.fillMaxWidth().testTag("assign_admin_role_button")
                                ) { Text("Assign Active Role") }
                            }
                        }
                    }

                    items(admins, key = { it.uid }) { adm ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${adm.displayName} (${adm.role})", style = MaterialTheme.typography.titleSmall)
                                    Text("${adm.email} • ${adm.status}", style = MaterialTheme.typography.bodySmall)
                                }
                                OutlinedButton(
                                    enabled = canManageRoles,
                                    onClick = {
                                        val nextStatus = if (adm.status == "ACTIVE") "DISABLED" else "ACTIVE"
                                        viewModel.upsertAdmin(adm.uid, adm.email, adm.displayName, adm.role, nextStatus)
                                    }
                                ) { Text(if (adm.status == "ACTIVE") "Disable" else "Enable") }
                            }
                        }
                    }

                    item { Text("REGISTERED USERS — FREE EQUAL ACCESS (${users.size})", style = MaterialTheme.typography.labelMedium) }
                    items(users, key = { it.userId }) { u ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${u.displayName} • ${u.role}", style = MaterialTheme.typography.titleSmall)
                                    Text("${u.email} • FREE ACCESS", style = MaterialTheme.typography.bodySmall)
                                }
                                if (u.roleEnum() == UserRole.FREE_USER) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(
                                            enabled = canManageRoles,
                                            onClick = { viewModel.updateUserRoleAsSuperAdmin(u.userId, UserRole.STAFF.name) }
                                        ) {
                                            Text("Staff")
                                        }
                                        OutlinedButton(
                                            enabled = canManageRoles,
                                            onClick = { viewModel.updateUserRoleAsSuperAdmin(u.userId, UserRole.ADMIN.name) }
                                        ) {
                                            Text("Admin")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(auditLogs, key = { it.id }) { log ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("[${log.category}] ${log.action}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("${log.actorEmail} -> ${log.targetPath}", style = SignaloraMonoSmall)
                                Text(log.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                3 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (localErrors.isNotEmpty()) {
                        item { Text("LIVE SESSION GUARDIAN REJECTIONS (${localErrors.size})", style = MaterialTheme.typography.labelMedium, color = ext.warning) }
                        items(localErrors, key = { "${it.symbol}_${it.code.code}_${it.timestampIst}" }) { err ->
                            Card(colors = CardDefaults.cardColors(containerColor = ext.sellContainer), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("[${err.severity}] ${err.symbol} • ${err.code.code}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ext.sell)
                                    Text(err.message, style = MaterialTheme.typography.bodySmall)
                                    Text("IST: ${err.timestampIst}", style = SignaloraMonoSmall)
                                }
                            }
                        }
                    }
                    item { Text("IMMUTABLE OWNER ERROR LOGS (${errorLogs.size})", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue) }
                    if (errorLogs.isEmpty() && localErrors.isEmpty()) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Text("No pre-publish errors or provider failures recorded yet.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp))
                            }
                        }
                    } else {
                        items(errorLogs, key = { it.id }) { log ->
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("[${log.severity}] ${log.symbol} • ${log.errorCode}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ext.sell)
                                    Text("${log.source} • IST: ${log.timestampIst}", style = SignaloraMonoSmall)
                                    Text(log.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

