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
import androidx.compose.material.icons.filled.Stop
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.IndependentMarketProvider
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
    val diag by viewModel.liveProviderDiagnostics.collectAsStateWithLifecycle()
    val isLiveRunning by viewModel.isLiveServiceRunning.collectAsStateWithLifecycle()
    val isNetworkOnline by viewModel.isNetworkOnline.collectAsStateWithLifecycle()
    val feedState by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val admins by viewModel.adminsList.collectAsStateWithLifecycle()
    val users by viewModel.allUsersList.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogsList.collectAsStateWithLifecycle()
    val errorLogs by viewModel.errorLogsList.collectAsStateWithLifecycle()
    val localErrors by viewModel.lastDetectedErrors.collectAsStateWithLifecycle()
    val feedHealthLogs by viewModel.feedHealthLogs.collectAsStateWithLifecycle()
    val configHistory by viewModel.configHistory.collectAsStateWithLifecycle()
    val maskedCredentials by viewModel.maskedCredentialSummary.collectAsStateWithLifecycle()
    val dataValidationReport by viewModel.dataValidationReport.collectAsStateWithLifecycle()
    val feedHealthReport by viewModel.feedHealthReport.collectAsStateWithLifecycle()
    val rbacTier by viewModel.rbacTier.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    var tab by remember { mutableIntStateOf(0) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showRefreshTokenDialog by remember { mutableStateOf(false) }
    var refreshTokenInput by remember { mutableStateOf("") }

    var selectedProviderId by remember(prefs.selectedMarketProvider) {
        mutableStateOf(SignaloraViewModel.resolveEffectiveProviderMode(prefs.selectedMarketProvider))
    }
    var restBaseUrl by remember(prefs.providerRestBaseUrl) {
        mutableStateOf(prefs.providerRestBaseUrl.ifBlank { IndependentMarketProvider.DHAN_HQ_LIVE.defaultRestBaseUrl })
    }
    var wsUrl by remember(prefs.providerWebSocketUrl) {
        mutableStateOf(prefs.providerWebSocketUrl.ifBlank { IndependentMarketProvider.DHAN_HQ_LIVE.defaultWebSocketUrl })
    }
    var apiKey by remember { mutableStateOf("") }
    // Never pre-populate raw access token into UI state after saving!
    var accessToken by remember { mutableStateOf("") }
    var clientId by remember(prefs.providerClientId) { mutableStateOf(prefs.providerClientId) }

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

    val restValidation = remember(restBaseUrl) {
        SettingsSecurityValidators.validateProviderRestUrl(restBaseUrl, allowBlank = true)
    }
    val wsValidation = remember(wsUrl) {
        SettingsSecurityValidators.validateProviderWebSocketUrl(wsUrl, allowBlank = true)
    }
    val isLiveProviderConfigured = feedState.isPrimaryFeedConfigured ||
        (selectedProviderId == IndependentMarketProvider.DHAN_SECURE_BACKEND.id && restValidation.isValid && restBaseUrl.isNotBlank() && !restBaseUrl.contains("api.dhan.co", true)) ||
        (clientId.isNotBlank() && accessToken.isNotBlank())

    fun resetLocalEditsToSaved() {
        selectedProviderId = SignaloraViewModel.resolveEffectiveProviderMode(prefs.selectedMarketProvider)
        restBaseUrl = prefs.providerRestBaseUrl
        wsUrl = prefs.providerWebSocketUrl
        apiKey = prefs.providerApiKey
        accessToken = prefs.providerAccessToken
        clientId = prefs.providerClientId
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
                                    text = "INSTITUTIONAL SAFETY: Auto broker execution is permanently disabled. Live status is shown ONLY when an authorized NSE/BSE feed is genuinely connected and ticking.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    // 1. LIVE STREAM CONTROLS & DATA PROVIDER SELECTION
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.2.dp, ext.royalIndigo.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                .testTag("owner_live_control_card")
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "1. LIVE MARKET STREAM & DATA PROVIDER",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.electricBlue,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    InstitutionalStatusBadge(feedStatus = feedState.connectionStatus)
                                }

                                // Start Live / Stop Live / Reconnect primary controls
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = { viewModel.startLiveFeed(isAutoStartup = false) },
                                        enabled = rbacTier.canOperateDiagnostics,
                                        colors = ButtonDefaults.buttonColors(containerColor = ext.buy, contentColor = PureWhite),
                                        modifier = Modifier.weight(1f).testTag("owner_start_live_btn")
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Start Live")
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.stopLiveFeed() },
                                        enabled = rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("owner_stop_live_btn")
                                    ) {
                                        Icon(Icons.Default.Stop, contentDescription = null, tint = ext.sell)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Stop Live", color = ext.sell)
                                    }
                                    OutlinedButton(
                                        onClick = { viewModel.reconnectMarketFeed() },
                                        enabled = rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("owner_reconnect_btn")
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = null)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reconnect")
                                    }
                                }

                                Text("Operating Mode & Market Data Provider (Free-First → Future Real-Time)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    IndependentMarketProvider.entries.forEach { provider ->
                                        FilterChip(
                                            selected = selectedProviderId == provider.id,
                                            enabled = rbacTier.canOperateDiagnostics,
                                            onClick = {
                                                selectedProviderId = provider.id
                                                if (provider.defaultRestBaseUrl.isNotBlank()) {
                                                    restBaseUrl = provider.defaultRestBaseUrl
                                                }
                                                if (provider.defaultWebSocketUrl.isNotBlank()) {
                                                    wsUrl = provider.defaultWebSocketUrl
                                                }
                                                viewModel.setSelectedMarketProvider(provider.id)
                                                val nextMode = if (provider == IndependentMarketProvider.FREE_MODE) {
                                                    com.example.domain.model.SignaloraOperatingMode.FREE_MODE
                                                } else {
                                                    com.example.domain.model.SignaloraOperatingMode.FUTURE_REAL_TIME_MODE
                                                }
                                                viewModel.selectOperatingMode(nextMode)
                                            },
                                            label = { Text(provider.displayName) },
                                            modifier = Modifier.testTag("provider_chip_${provider.id.lowercase()}")
                                        )
                                    }
                                }
                                Text(
                                    text = "FREE MODE (default) works immediately with Official TradingView Widgets, Manual Snapshots, OHLCV/Option Chain CSV, and 5-Min Backtesting. Future Real-Time Mode (TrueData API or DhanHQ API v2) activates ONLY after valid Owner credentials, active Data API subscription, and permissions are verified. Zero order execution.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (diag.isRunningCheck) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }

                                HorizontalDivider(color = ext.cardBorder)
                                Text("Dhan API Connection: ${feedState.connectionStatus.label} • Network: ${if (isNetworkOnline) "ONLINE" else "OFFLINE"}", style = SignaloraMonoSmall)
                                Text("Data API Subscription: ${feedHealthReport.dataApiSubscriptionStatus}", style = SignaloraMonoSmall)
                                Text("Token Expiration: ${feedHealthReport.tokenExpirationStatus}", style = SignaloraMonoSmall)
                                Text("REST API Health: ${feedHealthReport.restApiHealth}", style = SignaloraMonoSmall)
                                Text("WebSocket Health: ${feedHealthReport.webSocketHealth}", style = SignaloraMonoSmall)
                                Text("Instrument Master: ${feedHealthReport.instrumentMasterStatus}", style = SignaloraMonoSmall)
                                Text("Data Validation: ${dataValidationReport.summary}", style = MaterialTheme.typography.bodySmall, color = if (dataValidationReport.isValidForActionableSignals) ext.buy else ext.warning)
                                Text("Last Diagnostic (${diag.lastCheckedIst}): ${diag.lastDiagnosticMessage}", style = MaterialTheme.typography.bodySmall, color = ext.electricBlue)

                                // Required 5 Owner Control Centre Diagnostic & Operations Buttons
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = { viewModel.testProviderConnection() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                        modifier = Modifier.weight(1f).testTag("owner_test_connection_btn")
                                    ) { Text("TEST CONNECTION") }
                                    OutlinedButton(
                                        onClick = { showRefreshTokenDialog = true },
                                        enabled = rbacTier.canManageAdminsAndSystemConfig,
                                        modifier = Modifier.weight(1f).testTag("owner_refresh_token_btn")
                                    ) { Text("REFRESH TOKEN") }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        onClick = { viewModel.reconnectMarketFeed() },
                                        enabled = rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("owner_reconnect_feed_btn")
                                    ) { Text("RECONNECT FEED") }
                                    OutlinedButton(
                                        onClick = { viewModel.syncExchangeInstrumentMaster() },
                                        enabled = !diag.isRunningCheck && rbacTier.canOperateDiagnostics,
                                        modifier = Modifier.weight(1f).testTag("owner_sync_master_btn")
                                    ) { Text("REFRESH INSTRUMENTS") }
                                }
                                OutlinedButton(
                                    onClick = { viewModel.runFullDataValidation() },
                                    enabled = rbacTier.canOperateDiagnostics,
                                    modifier = Modifier.fillMaxWidth().testTag("owner_run_validation_btn")
                                ) { Text("RUN DATA VALIDATION") }
                            }
                        }
                    }

                    // 2. CONFIGURE API CREDENTIALS & ENDPOINTS
                    item {
                        val canManageConfig = rbacTier.canManageAdminsAndSystemConfig
                        InstitutionalSectionCard(
                            title = "2. CONFIGURE API CREDENTIALS & ENDPOINTS",
                            subtitle = "Authorized TLS https:// REST & wss:// WebSocket endpoints — stored privately on Owner device",
                            badge = {
                                InstitutionalStatusBadge(
                                    kind = when {
                                        isLiveProviderConfigured -> InstitutionalFeedBadgeKind.LIVE
                                        restBaseUrl.isBlank() && wsUrl.isBlank() -> InstitutionalFeedBadgeKind.NOT_CONFIGURED
                                        else -> InstitutionalFeedBadgeKind.ERROR
                                    },
                                    customLabel = when {
                                        isLiveProviderConfigured -> "READY"
                                        restBaseUrl.isBlank() && wsUrl.isBlank() -> "NOT SET"
                                        else -> "CHECK INPUT"
                                    }
                                )
                            }
                        ) {
                            Text("Vault Status (AES-256-GCM): $maskedCredentials", style = SignaloraMonoSmall)
                            Text("Auth Status: ${diag.authStatus} • Token: ${diag.tokenExpirationStatus}", style = SignaloraMonoSmall)
                            OutlinedTextField(
                                value = restBaseUrl,
                                onValueChange = { restBaseUrl = it },
                                enabled = canManageConfig,
                                isError = restBaseUrl.isNotBlank() && !restValidation.isValid,
                                supportingText = {
                                    val err = restValidation.errorMessage
                                    Text(
                                        text = err ?: "Official: https://api.dhan.co/v2 OR your Secure Dhan Backend HTTPS URL",
                                        color = if (err != null) ext.sell else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                label = { Text("DhanHQ / Secure Backend REST URL (https://)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("owner_rest_url_input")
                            )
                            OutlinedTextField(
                                value = wsUrl,
                                onValueChange = { wsUrl = it },
                                enabled = canManageConfig,
                                isError = wsUrl.isNotBlank() && !wsValidation.isValid,
                                supportingText = {
                                    val err = wsValidation.errorMessage
                                    Text(
                                        text = err ?: "Official: wss://api-feed.dhan.co OR your Secure Dhan Backend WSS URL",
                                        color = if (err != null) ext.sell else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                label = { Text("DhanHQ / Secure Backend WebSocket URL (wss://)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("owner_ws_url_input")
                            )
                            OutlinedTextField(
                                value = clientId,
                                onValueChange = { clientId = it },
                                enabled = canManageConfig,
                                label = { Text("Dhan Client ID (Encrypted at Rest)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("owner_client_id_input")
                            )
                            OutlinedTextField(
                                value = accessToken,
                                onValueChange = { accessToken = it },
                                enabled = canManageConfig,
                                visualTransformation = PasswordVisualTransformation(),
                                label = { Text("Dhan Access Token (Hidden After Save — Leave Blank to Keep)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("owner_access_token_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        viewModel.saveProviderCredentialsAsOwner(
                                            restBaseUrl = restBaseUrl,
                                            webSocketUrl = wsUrl,
                                            apiKey = "",
                                            accessToken = accessToken,
                                            clientId = clientId
                                        )
                                        // Clear raw token from UI memory immediately after save
                                        accessToken = ""
                                    },
                                    enabled = canManageConfig && restValidation.isValid && wsValidation.isValid,
                                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                    modifier = Modifier.weight(1f).testTag("save_and_test_provider_button")
                                ) {
                                    Text("Encrypt, Save & Test")
                                }
                                OutlinedButton(
                                    onClick = {
                                        viewModel.clearProviderCredentialsAsOwner()
                                        restBaseUrl = IndependentMarketProvider.DHAN_HQ_LIVE.defaultRestBaseUrl
                                        wsUrl = IndependentMarketProvider.DHAN_HQ_LIVE.defaultWebSocketUrl
                                        apiKey = ""
                                        accessToken = ""
                                        clientId = ""
                                    },
                                    enabled = canManageConfig
                                ) {
                                    Text("Clear Vault", color = ext.sell)
                                }
                            }
                        }
                    }

                    // 3. VIEW FEED HEALTH & AUTOMATIC FEED PROTECTION
                    item {
                        InstitutionalSectionCard(
                            title = "3. FEED HEALTH & AUTOMATIC FEED PROTECTION",
                            subtitle = "Stale-tick blocking, duplicate suppression, missing-tick alerts & latency",
                            badge = { InstitutionalStatusBadge(feedStatus = feedState.connectionStatus) }
                        ) {
                            Text("Actual Feed Status: ${feedState.connectionStatus.label}", style = SignaloraMonoSmall, fontWeight = FontWeight.Bold)
                            Text("Last Received Tick: ${feedState.lastReceivedTickIst}", style = SignaloraMonoSmall)
                            Text("Last Synchronization: ${feedState.lastMarketDataIst}", style = SignaloraMonoSmall)
                            Text("Market Session: ${feedState.marketStatus.label} • Feed Latency: ${feedState.lastLatencyMs} ms", style = SignaloraMonoSmall)
                            Text("Ticks Accepted: ${feedState.ticksReceivedCount} • Duplicates Blocked: ${feedState.duplicateTicksBlockedCount}", style = SignaloraMonoSmall)
                            Text("Stale Ticks Blocked: ${feedState.staleTicksBlockedCount} • Missing-Tick Alerts: ${feedState.missingTickAlertsCount}", style = SignaloraMonoSmall)
                            Text("Quotes Integrity: ${feedState.validQuotesCount} valid • ${feedState.staleSymbolsCount} stale • ${feedState.unavailableSymbolsCount} unavailable", style = SignaloraMonoSmall)
                            Text("Requests: ${telemetry.totalRequests} | Failures: ${telemetry.failedRequests} | Users: ${users.size}", style = SignaloraMonoSmall)
                            telemetry.lastError?.let {
                                Text("Last Provider Error: $it", style = MaterialTheme.typography.bodySmall, color = ext.sell)
                            }
                            if (feedState.feedErrors.isNotEmpty()) {
                                HorizontalDivider(color = ext.cardBorder)
                                feedState.feedErrors.take(4).forEach { err ->
                                    Text("• $err", style = MaterialTheme.typography.bodySmall, color = ext.sell)
                                }
                            }
                            if (feedHealthLogs.isNotEmpty()) {
                                HorizontalDivider(color = ext.cardBorder)
                                feedHealthLogs.take(4).forEach { entry ->
                                    Text(
                                        text = "[${entry.timestampIst}] ${entry.status.label}: ${entry.message}",
                                        style = SignaloraMonoSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // 4. INSTRUMENT MASTER & MARKET COVERAGE
                    item {
                        val bd = feedState.instrumentBreakdown
                        InstitutionalSectionCard(
                            title = "4. INSTRUMENT MASTER & SEGMENT COVERAGE",
                            subtitle = "NSE/BSE equities, indices, futures & option chain coverage",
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
                                val status = IndianMarketCatalog.getSegmentAvailability(seg, selectedProviderId, isLiveProviderConfigured)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(seg.displayName, style = MaterialTheme.typography.bodySmall)
                                    Text(status.label, style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
                                }
                            }
                        }
                    }

                    // 5. GLOBAL SIGNAL ENGINE KILL-SWITCH & REFRESH CONTROLS
                    item {
                        InstitutionalSectionCard(
                            title = "5. GLOBAL AI SIGNAL ENGINE SAFETY CONTROLS",
                            subtitle = "Emergency kill-switch, validated restart & snapshot synchronization",
                            badge = {
                                InstitutionalStatusBadge(
                                    kind = if (systemConfig.signalEnginePaused) InstitutionalFeedBadgeKind.ERROR else InstitutionalFeedBadgeKind.LIVE,
                                    customLabel = if (systemConfig.signalEnginePaused) "PAUSED" else "ACTIVE"
                                )
                            }
                        ) {
                            Text("Last Scan: ${systemConfig.lastScanAtIst} | Scanned: ${systemConfig.instrumentsScannedCount}", style = SignaloraMonoSmall)
                            Text("Signals Generated: ${systemConfig.signalsGeneratedCount} | Guardian Rejected: ${systemConfig.rejectedSignalsCount}", style = SignaloraMonoSmall)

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
                                Text("Refresh Market Snapshot & Re-Verify")
                            }
                        }
                    }

                    // 6. CAPITAL PROTECTION, RISK BOUNDS & COMPLIANCE GATE
                    item {
                        val canManageConfig = rbacTier.canManageAdminsAndSystemConfig
                        InstitutionalSectionCard(
                            title = "6. CAPITAL PROTECTION, RISK BOUNDS & COMPLIANCE GATE",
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
                                    viewModel.saveSystemConfigAsSuperAdmin(
                                        systemConfig.copy(
                                            providerMode = IndependentMarketProvider.DHAN_HQ_LIVE.id,
                                            providerBaseUrl = IndependentMarketProvider.DHAN_HQ_LIVE.defaultRestBaseUrl,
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
                Text("This clears saved market provider API credentials and custom endpoints, stops the live WebSocket stream, resets to the default authorized NSE/BSE provider awaiting credentials, and enables Private Owner Testing Mode.")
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

    if (showRefreshTokenDialog) {
        AlertDialog(
            onDismissRequest = {
                showRefreshTokenDialog = false
                refreshTokenInput = ""
            },
            icon = { Icon(Icons.Default.Refresh, contentDescription = null, tint = ext.electricBlue) },
            title = { Text("Refresh DhanHQ Access Token") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste your new DhanHQ API V2 Access Token. It is encrypted via Android Keystore AES-256-GCM and never displayed again after saving.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = refreshTokenInput,
                        onValueChange = { refreshTokenInput = it },
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("New DhanHQ Access Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("refresh_token_dialog_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val token = refreshTokenInput
                        refreshTokenInput = ""
                        showRefreshTokenDialog = false
                        viewModel.refreshDhanTokenAsOwner(token)
                    },
                    enabled = refreshTokenInput.trim().length >= 10,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite)
                ) { Text("Save & Reconnect") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRefreshTokenDialog = false
                    refreshTokenInput = ""
                }) { Text("Cancel") }
            }
        )
    }
}
