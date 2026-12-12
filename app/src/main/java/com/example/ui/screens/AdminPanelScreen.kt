package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.GrowwSubscriptionStage
import com.example.domain.model.MarketSegment
import com.example.domain.model.RbacTier
import com.example.domain.model.StrikeMoneyness
import com.example.domain.validation.InstitutionalFeedBadgeKind
import com.example.domain.validation.SettingsSecurityValidators
import com.example.ui.components.InstitutionalSectionCard
import com.example.ui.components.InstitutionalStatusBadge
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
    val feedHealthLogs by viewModel.feedHealthLogs.collectAsStateWithLifecycle()
    val configHistory by viewModel.configHistory.collectAsStateWithLifecycle()
    val maskedCredentials by viewModel.maskedCredentialSummary.collectAsStateWithLifecycle()
    val rbacTier by viewModel.rbacTier.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    var tab by remember { mutableIntStateOf(0) }
    var showResetConfirm by remember { mutableStateOf(false) }

    var providerMode by remember(systemConfig, prefs.selectedMarketProvider) {
        val active = SignaloraViewModel.resolveEffectiveProviderMode(
            configProviderMode = systemConfig.providerMode,
            configProxyUrl = systemConfig.providerBaseUrl,
            selectedMarketProvider = prefs.selectedMarketProvider
        )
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

    val allowBlankProxy = providerMode == "PUBLIC_DELAYED_FEED"
    val proxyValidation = remember(proxyUrl, providerMode) {
        SettingsSecurityValidators.validateHttpsProxyUrl(proxyUrl, allowBlankForDisabled = allowBlankProxy)
    }

    fun resetLocalEditsToSaved() {
        providerMode = SignaloraViewModel.resolveEffectiveProviderMode(
            configProviderMode = systemConfig.providerMode,
            configProxyUrl = systemConfig.providerBaseUrl,
            selectedMarketProvider = prefs.selectedMarketProvider
        )
        proxyUrl = systemConfig.providerBaseUrl
        minConf = systemConfig.minConfidenceThreshold.toString()
        minRr = systemConfig.minRiskReward.toString()
        refreshSec = systemConfig.refreshIntervalSec.toString()
        autoScan = systemConfig.autoScanEnabled
        optionsAuto = systemConfig.indexOptionsAutoEnabled
        minVol = systemConfig.minOptionVolume.toString()
        minOi = systemConfig.minOptionOi.toString()
        maxSpread = systemConfig.maxBidAskSpreadPct.toString()
        moneyness = systemConfig.preferredMoneyness
        expiryMin = systemConfig.defaultSignalExpiryMin.toString()
        singleBestOnly = systemConfig.singleBestSignalOnly
        noTradeOnStale = systemConfig.noTradeOnStaleData
        maxRiskPct = systemConfig.maxRiskPerTradePct.toString()
        maxDailyRiskPct = systemConfig.maxDailyRiskPct.toString()
        privateOwnerTesting = systemConfig.privateOwnerTestingMode
        eventShieldEnabled = systemConfig.eventShieldEnabled
        eventShieldForcePause = systemConfig.eventShieldForcePause
        legalVerified = systemConfig.legalComplianceVerified
        sebiActive = systemConfig.sebiApprovalActive
        privacyReviewed = systemConfig.privacyPolicyReviewed
        termsReviewed = systemConfig.termsReviewed
        securityTested = systemConfig.securityTested
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 880.dp).fillMaxSize()) {
            // Institutional Royal Indigo Top Header
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(ext.heroGradientStart.copy(alpha = 0.22f), MaterialTheme.colorScheme.surface)))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "OWNER CONTROL CENTRE (PRIVATE)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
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
                    InstitutionalStatusBadge(feedStatus = feedState.connectionStatus)
                    Spacer(Modifier.width(6.dp))
                    TextButton(onClick = onBack) { Text("Done") }
                }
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
                    // Institutional Safety Banner
                    item {
                        Surface(
                            color = ext.royalIndigoContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.royalIndigo.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = ext.electricBlue)
                                Text(
                                    text = "INSTITUTIONAL SAFETY: Auto broker execution is permanently disabled. Live stream remains blocked until verified HTTPS Proxy & valid provider status are confirmed.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // SECTIONS 1, 3, 4, 5: Groww API, Auth Status, Subscription Status & Diagnostics Card
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.2.dp, ext.royalIndigo.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                .testTag("groww_owner_diagnostics_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "GROWW TRADING API & FEED DIAGNOSTICS (STAGE A / STAGE B)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.electricBlue,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    InstitutionalStatusBadge(feedStatus = feedState.connectionStatus)
                                }

                                // 1. Provider Configuration
                                Text("1. PROVIDER CONFIGURATION (GROWW API / LICENSED PROXY)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf(
                                        "GROWW_API_PROXY" to "Groww API",
                                        "LICENSED_PROXY" to "Licensed Proxy",
                                        "PUBLIC_DELAYED_FEED" to "Public Delayed"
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

                                // 3. API Authentication Status (Strictly Masked)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("3. API AUTHENTICATION STATUS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    InstitutionalStatusBadge(
                                        kind = when {
                                            diag.authStatus.contains("Active", true) || diag.authStatus.contains("Present", true) -> InstitutionalFeedBadgeKind.LIVE
                                            diag.authStatus.contains("FAILED", true) -> InstitutionalFeedBadgeKind.ERROR
                                            proxyValidation.isValid && !allowBlankProxy -> InstitutionalFeedBadgeKind.OFFLINE
                                            else -> InstitutionalFeedBadgeKind.NOT_CONFIGURED
                                        },
                                        customLabel = if (diag.authStatus.contains("Active", true)) "AUTH VERIFIED" else null
                                    )
                                }
                                Text("Credentials (Masked): $maskedCredentials", style = SignaloraMonoSmall)
                                Text("Auth Status: ${diag.authStatus}", style = SignaloraMonoSmall)
                                Text("Token Expiry: ${diag.tokenExpiryIst ?: "Unavailable"}", style = SignaloraMonoSmall)

                                HorizontalDivider(color = ext.cardBorder)

                                // 4. Groww Subscription Status
                                Text("4. GROWW SUBSCRIPTION STATUS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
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

                                // 5. Live Market Feed Connection
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("5. Live Market Feed Connection", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "Requires verified HTTPS Proxy URL + Groww/Licensed provider.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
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
                                Text("Last Diagnostic (${diag.lastCheckedIst}): ${diag.lastDiagnosticMessage}", style = MaterialTheme.typography.bodySmall, color = ext.electricBlue)

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { viewModel.testGrowwApiConnection() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("groww_test_connection_btn")
                                    ) { Text("Test Connection") }
                                    OutlinedButton(
                                        onClick = { viewModel.validateGrowwCredentials() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("groww_validate_creds_btn")
                                    ) { Text("Validate Creds") }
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
                                    ) { Text("Feed Health") }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { viewModel.syncGrowwInstrumentMaster() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("groww_sync_instruments_btn")
                                    ) { Text("Sync Master") }
                                    Button(
                                        onClick = { viewModel.runFullGrowwDiagnostics() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                        modifier = Modifier.weight(1f).testTag("groww_full_diagnostics_btn")
                                    ) { Text("Full Diagnostics") }
                                }
                            }
                        }
                    }

                    // SECTION 2: Backend HTTPS Proxy URL (Strict TLS Validation)
                    item {
                        val canManageConfig = rbacTier.canManageAdminsAndSystemConfig
                        InstitutionalSectionCard(
                            title = "2. BACKEND HTTPS PROXY URL",
                            subtitle = "TLS encrypted proxy gateway — never place API keys in URLs or client APK",
                            badge = {
                                InstitutionalStatusBadge(
                                    kind = when {
                                        proxyUrl.isBlank() -> InstitutionalFeedBadgeKind.NOT_CONFIGURED
                                        proxyValidation.isValid -> InstitutionalFeedBadgeKind.LIVE
                                        else -> InstitutionalFeedBadgeKind.ERROR
                                    },
                                    customLabel = when {
                                        proxyUrl.isBlank() -> "NOT CONFIGURED"
                                        proxyValidation.isValid -> "HTTPS VALID"
                                        else -> "INVALID URL"
                                    }
                                )
                            }
                        ) {
                            OutlinedTextField(
                                value = proxyUrl,
                                onValueChange = { proxyUrl = it },
                                enabled = canManageConfig,
                                isError = proxyUrl.isNotBlank() && !proxyValidation.isValid,
                                supportingText = {
                                    val err = proxyValidation.errorMessage
                                    Text(
                                        text = err ?: "Example: https://proxy.signalora.in (Credentials stored server-side only)",
                                        color = if (err != null) ext.sell else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                label = { Text("Licensed Backend Proxy HTTPS URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("owner_proxy_url_input")
                            )
                            if (providerMode in listOf("GROWW_API_PROXY", "LICENSED_PROXY") && proxyUrl.isBlank()) {
                                Surface(
                                    color = ext.warningContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "Proxy Setup Required: Enter your deployed HTTPS proxy URL below to connect Groww / Licensed live streams, or switch to Public Delayed for NSE/BSE spot quotes without a proxy.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.warning
                                        )
                                        if (rbacTier.canOperateDiagnostics) {
                                            OutlinedButton(
                                                onClick = {
                                                    providerMode = "PUBLIC_DELAYED_FEED"
                                                    viewModel.setSelectedMarketProvider("PUBLIC_DELAYED_FEED")
                                                },
                                                modifier = Modifier.testTag("owner_switch_public_delayed_button")
                                            ) {
                                                Text("Switch to Public Delayed Feed")
                                            }
                                        }
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { viewModel.saveBackendProxyUrlAsOwner(proxyUrl) },
                                    enabled = canManageConfig,
                                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                    modifier = Modifier.weight(1f).testTag("save_and_test_proxy_button")
                                ) {
                                    Text("Validate, Save & Test")
                                }
                                OutlinedButton(
                                    onClick = { proxyUrl = systemConfig.providerBaseUrl },
                                    enabled = canManageConfig
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }

                    // SECTION 6: Instrument Master & Option Chain
                    item {
                        val bd = feedState.instrumentBreakdown
                        InstitutionalSectionCard(
                            title = "6. INSTRUMENT MASTER & OPTION CHAIN",
                            subtitle = "Synced NSE/BSE equities, indices, futures & option strikes",
                            badge = {
                                InstitutionalStatusBadge(
                                    kind = if (feedState.activeContractsCount > 0) InstitutionalFeedBadgeKind.LIVE else InstitutionalFeedBadgeKind.NOT_CONFIGURED,
                                    customLabel = "${feedState.instrumentMasterCount} MASTER"
                                )
                            }
                        ) {
                            Text(
                                text = "Master Contracts: ${feedState.instrumentMasterCount} (NSE ${bd.nseCount} / BSE ${bd.bseCount} • Cash ${bd.cashCount} / F&O ${bd.fnoCount})",
                                style = SignaloraMonoSmall
                            )
                            Text(
                                text = "Option Chain Status: ${feedState.optionChainStatus} (${feedState.activeContractsCount} contracts • Futures Ready: ${feedState.futuresFeedsReadyCount})",
                                style = SignaloraMonoSmall
                            )
                            HorizontalDivider(color = ext.cardBorder)
                            MarketSegment.entries.forEach { seg ->
                                val status = IndianMarketCatalog.getSegmentAvailability(seg, providerMode, prefs.growwPaidSubscriptionActive)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(seg.displayName, style = MaterialTheme.typography.bodySmall)
                                    Text(status.label, style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
                                }
                            }
                        }
                    }

                    // SECTION 7: Feed Errors & Staleness Logs
                    item {
                        InstitutionalSectionCard(
                            title = "7. FEED ERRORS & STALENESS LOGS",
                            subtitle = "Real-time validation rejections, HTTP failures & stale quote counters",
                            badge = {
                                val hasErr = feedState.feedErrors.isNotEmpty() || feedState.staleSymbolsCount > 0
                                val awaitingProxy = feedState.connectionStatus == FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED
                                InstitutionalStatusBadge(
                                    kind = when {
                                        hasErr -> InstitutionalFeedBadgeKind.ERROR
                                        awaitingProxy -> InstitutionalFeedBadgeKind.NOT_CONFIGURED
                                        else -> InstitutionalFeedBadgeKind.LIVE
                                    },
                                    customLabel = when {
                                        feedState.feedErrors.isNotEmpty() -> "${feedState.feedErrors.size} ISSUES"
                                        feedState.staleSymbolsCount > 0 -> "${feedState.staleSymbolsCount} STALE"
                                        awaitingProxy -> "AWAITING PROXY"
                                        else -> "CLEAN"
                                    }
                                )
                            }
                        ) {
                            Text(
                                text = "Quotes: ${feedState.validQuotesCount} valid • ${feedState.staleSymbolsCount} stale • ${feedState.unavailableSymbolsCount} unavailable",
                                style = SignaloraMonoSmall
                            )
                            if (feedState.feedErrors.isEmpty()) {
                                Text(
                                    text = if (feedState.connectionStatus == FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED) {
                                        "No active feed errors or stale quotes. Configure your Backend HTTPS Proxy URL in Section 2 or select Public Delayed above."
                                    } else {
                                        "No active feed errors or stale quotes."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (feedState.connectionStatus == FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        ext.buy
                                    }
                                )
                            } else {
                                feedState.feedErrors.take(4).forEach { err ->
                                    Text("• $err", style = MaterialTheme.typography.bodySmall, color = ext.sell)
                                }
                            }
                            if (feedHealthLogs.isNotEmpty()) {
                                HorizontalDivider(color = ext.cardBorder)
                                feedHealthLogs.take(3).forEach { entry ->
                                    Text(
                                        text = "[${entry.timestampIst}] ${entry.status.label}: ${entry.message}",
                                        style = SignaloraMonoSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // SECTION 8: Connection Health & Last Verified Update + Global Engine Safety Controls
                    item {
                        InstitutionalSectionCard(
                            title = "8. CONNECTION HEALTH & LAST VERIFIED UPDATE",
                            subtitle = "Global signal engine kill-switch, latency telemetry & refresh controls",
                            badge = { InstitutionalStatusBadge(feedStatus = feedState.connectionStatus) }
                        ) {
                            Text("Provider: ${telemetry.connectionStatus} | Latency: ${telemetry.lastLatencyMs} ms", style = SignaloraMonoSmall)
                            Text("Requests: ${telemetry.totalRequests} | Failures: ${telemetry.failedRequests} | Users: ${users.size}", style = SignaloraMonoSmall)
                            Text("Last Market Data IST: ${feedState.lastMarketDataIst}", style = SignaloraMonoSmall)
                            Text("Last Scan: ${systemConfig.lastScanAtIst} | Scanned: ${systemConfig.instrumentsScannedCount}", style = SignaloraMonoSmall)
                            Text("Signals Generated: ${systemConfig.signalsGeneratedCount} | Guardian Rejected: ${systemConfig.rejectedSignalsCount}", style = SignaloraMonoSmall)
                            telemetry.lastError?.let {
                                Text("Last Provider Error: $it", style = MaterialTheme.typography.bodySmall, color = ext.sell)
                            }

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
                            OutlinedButton(
                                onClick = { viewModel.refreshMarketData() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Refresh Live Market Snapshot & Re-Verify")
                            }
                        }
                    }

                    // Capital Protection, Risk Bounds & Compliance Gate
                    item {
                        val canManageConfig = rbacTier.canManageAdminsAndSystemConfig
                        InstitutionalSectionCard(
                            title = "CAPITAL PROTECTION, RISK BOUNDS & COMPLIANCE GATE",
                            subtitle = "Signals-only compliance gates & Guardian thresholds"
                        ) {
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
                                OutlinedTextField(value = minRr, onValueChange = { minRr = it }, enabled = canManageConfig, label = { Text("Min R:R") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = maxRiskPct, onValueChange = { maxRiskPct = it }, enabled = canManageConfig, label = { Text("Signal Risk %") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = maxDailyRiskPct, onValueChange = { maxDailyRiskPct = it }, enabled = canManageConfig, label = { Text("Daily Risk %") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = refreshSec, onValueChange = { refreshSec = it }, enabled = canManageConfig, label = { Text("Scan (s)") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = expiryMin, onValueChange = { expiryMin = it }, enabled = canManageConfig, label = { Text("Expiry (m)") }, singleLine = true, modifier = Modifier.weight(1f))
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
                                    text = "PUBLIC RELEASE & LEGAL GATE: Disable Private Owner Testing Mode ONLY after verifying all 5 items below + Indian securities-law compliance.",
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
                                colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                modifier = Modifier.fillMaxWidth().testTag("save_owner_config_button")
                            ) { Text("Save Owner Control & Protection Configuration") }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { resetLocalEditsToSaved() },
                                    enabled = canManageConfig,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Cancel Edits")
                                }
                                OutlinedButton(
                                    onClick = { showResetConfirm = true },
                                    enabled = canManageConfig,
                                    modifier = Modifier.weight(1f).testTag("owner_reset_defaults_button")
                                ) {
                                    Icon(Icons.Default.Restore, contentDescription = null, tint = ext.sell)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reset Defaults", color = ext.sell)
                                }
                            }
                        }
                    }
                }

                1 -> AdminUsersRbacTab(
                    rbacTier = rbacTier,
                    admins = admins,
                    users = users,
                    onUpsertAdmin = { uid, email, name, role, status ->
                        viewModel.upsertAdmin(uid, email, name, role, status)
                    },
                    onUpdateUserRole = { uid, role ->
                        viewModel.updateUserRoleAsSuperAdmin(uid, role)
                    }
                )

                2 -> AdminAuditAndHistoryTab(
                    configHistory = configHistory,
                    auditLogs = auditLogs
                )

                3 -> AdminFeedErrorsTab(
                    localErrors = localErrors,
                    errorLogs = errorLogs,
                    feedHealthLogs = feedHealthLogs
                )
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = ext.sell) },
            title = { Text("Reset Owner Control Centre to Safe Defaults?") },
            text = {
                Text("This resets global provider mode to PUBLIC_DELAYED_FEED, clears Backend Proxy URL, disables live Groww stream, and enables Private Owner Testing Mode.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        viewModel.resetOwnerSystemConfigToDefault()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.sell, contentColor = PureWhite)
                ) { Text("Confirm Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
