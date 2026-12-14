package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firebase.AppCheckTokenStatus
import com.example.domain.model.CapitalProtectionConfig
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.RbacTier
import com.example.domain.security.AuthSecurityManager
import com.example.domain.time.IndianMarketClock
import com.example.domain.validation.InstitutionalFeedBadgeKind
import com.example.domain.validation.SettingsSecurityValidators
import com.example.ui.auth.PasswordPolicyChecklistCard
import com.example.ui.components.InstitutionalSectionCard
import com.example.ui.components.InstitutionalStatusBadge
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import com.example.ui.viewmodel.UiState

@Composable
fun SettingsSubpageContainer(
    section: SettingsSectionId,
    viewModel: SignaloraViewModel,
    onBack: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onOpenConnectionDashboard: () -> Unit,
    onSignOut: () -> Unit,
    onLogoutAllDevices: () -> Unit = onSignOut
) {
    val ext = LocalSignaloraColors.current
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("settings_subpage_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Settings Hub")
                }
                Column {
                    Text("${section.number}. ${section.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(section.subtitle, style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
                }
            }
        }
        HorizontalDivider(color = ext.cardBorder)

        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("settings_subpage_body"),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (section) {
                SettingsSectionId.ACCOUNT_OWNER -> item {
                    AccountOwnerSubpage(viewModel, onOpenAdminPanel, onSignOut, onLogoutAllDevices)
                }
                SettingsSectionId.MARKET_DATA_PROVIDER -> item { MarketDataProviderSubpage(viewModel, onOpenAdminPanel) }
                SettingsSectionId.API_CREDENTIALS -> item { ApiCredentialsSubpage(viewModel) }
                SettingsSectionId.AI_PREFERENCES -> item { AiPreferencesSubpage(viewModel, onBack) }
                SettingsSectionId.RISK_MANAGEMENT -> item { RiskManagementSubpage(viewModel, onBack) }
                SettingsSectionId.TRADING_INSTRUMENTS -> item { TradingInstrumentsSubpage(viewModel, onBack) }
                SettingsSectionId.NOTIFICATIONS_ALERTS -> item { NotificationsAlertsSubpage(viewModel, onBack) }
                SettingsSectionId.APPEARANCE -> item { AppearanceSubpage(viewModel) }
                SettingsSectionId.LANGUAGE -> item { LanguageSubpage(viewModel, onBack) }
                SettingsSectionId.SECURITY_PRIVACY -> item {
                    SecurityPrivacySubpage(viewModel, onBack, onLogoutAllDevices)
                }
                SettingsSectionId.SYSTEM_HEALTH_LOGS -> item { SystemHealthLogsSubpage(viewModel, onOpenConnectionDashboard) }
                SettingsSectionId.ABOUT_SIGNALORA -> item { AboutSignaloraSubpage(viewModel) }
            }
        }
    }
}

@Composable
private fun OwnerOnlyLockBanner(rbacTier: RbacTier) {
    val ext = LocalSignaloraColors.current
    if (!rbacTier.canManageAdminsAndSystemConfig) {
        Surface(
            color = ext.sellContainer,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().testTag("settings_owner_locked_banner")
        ) {
            Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = ext.sell)
                Text(
                    text = "Owner Access Required: Non-Owner accounts cannot edit market data provider selection or API credentials.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.sell
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountOwnerSubpage(
    viewModel: SignaloraViewModel,
    onOpenAdminPanel: () -> Unit,
    onSignOut: () -> Unit,
    onLogoutAllDevices: () -> Unit
) {
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val rbacTier by viewModel.rbacTier.collectAsStateWithLifecycle()
    val authUser by viewModel.authSessionUser.collectAsStateWithLifecycle()
    val localPrefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val isUpdatingPassword by viewModel.isUpdatingPassword.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    val profile = (profileState as? UiState.Success)?.data
    var displayName by remember(profile?.displayName) { mutableStateOf(profile?.displayName ?: "") }
    var nameError by remember { mutableStateOf<String?>(null) }

    // Password change / linking state (cleared immediately after success; never persisted locally)
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmNewPassword by remember { mutableStateOf("") }
    var showCurrentPwd by remember { mutableStateOf(false) }
    var showNewPwd by remember { mutableStateOf(false) }
    var showLogoutAllConfirm by remember { mutableStateOf(false) }

    val hasPasswordProvider = authUser?.hasPasswordProvider == true
    val activeEmail = authUser?.email?.ifBlank { null } ?: profile?.email.orEmpty()
    val passwordPolicy = remember(newPassword, activeEmail) {
        AuthSecurityManager.validatePasswordPolicy(newPassword, activeEmail)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InstitutionalSectionCard(
            title = "ACCOUNT & OWNER ACCESS",
            badge = {
                InstitutionalStatusBadge(
                    kind = if (rbacTier == RbacTier.OWNER) InstitutionalFeedBadgeKind.LIVE else InstitutionalFeedBadgeKind.INFO,
                    customLabel = rbacTier.name
                )
            }
        ) {
            Text("Email: ${activeEmail.ifBlank { "Authenticated Account" }}", style = MaterialTheme.typography.bodySmall)
            Text("UID: ${profile?.userId?.let { SettingsSecurityValidators.maskSecretForDisplay(it, "UID") } ?: "Active"}", style = SignaloraMonoSmall)
            Text("RBAC Tier: ${rbacTier.label}", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
            val providersText = buildList {
                if (authUser?.hasPasswordProvider == true) add("Email & Password")
                if (authUser?.hasGoogleProvider == true) add("Google")
            }.ifEmpty { listOf("Firebase Auth") }.joinToString(" + ")
            Text("Auth Providers: $providersText", style = SignaloraMonoSmall)

            if (authUser != null && !authUser!!.isEmailVerified) {
                Surface(
                    color = ext.warningContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Email verification pending — verify your inbox to unlock full Owner/Admin Firestore rules.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.warning
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { viewModel.sendAccountEmailVerification() }) {
                                Text("Send Verification Email")
                            }
                            TextButton(onClick = { viewModel.refreshAuthSessionIdentity() }) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Refresh")
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = {
                    displayName = it
                    nameError = if (it.trim().length in 2..60) null else "Name must be 2-60 characters."
                },
                isError = nameError != null,
                supportingText = nameError?.let { msg -> { Text(msg, color = ext.sell) } },
                label = { Text("Display Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { viewModel.updateUserDisplayName(displayName) },
                    enabled = nameError == null && displayName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                    modifier = Modifier.weight(1f)
                ) { Text("Save Name") }
                OutlinedButton(onClick = { displayName = profile?.displayName ?: "" }) { Text("Cancel") }
            }
            if (rbacTier.canViewControlCentre) {
                Button(
                    onClick = onOpenAdminPanel,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.electricBlue, contentColor = PureWhite),
                    modifier = Modifier.fillMaxWidth().testTag("account_open_owner_control_centre")
                ) { Text("Open Owner Control Centre") }
            }
        }

        // Password Security Card (Change Password or Link Password to Google Account)
        InstitutionalSectionCard(
            title = if (hasPasswordProvider) "CHANGE ACCOUNT PASSWORD" else "ENABLE PASSWORD LOGIN",
            subtitle = if (hasPasswordProvider) {
                "Re-authenticates your current password before updating via Firebase Auth"
            } else {
                "Attach a strong password to your existing account without resetting data"
            },
            badge = {
                InstitutionalStatusBadge(
                    kind = if (hasPasswordProvider) InstitutionalFeedBadgeKind.LIVE else InstitutionalFeedBadgeKind.INFO,
                    customLabel = if (hasPasswordProvider) "PASSWORD ON" else "LINK PASSWORD"
                )
            }
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().testTag("account_password_security_card")
            ) {
                if (hasPasswordProvider) {
                    OutlinedTextField(
                        value = currentPassword,
                        onValueChange = { currentPassword = it },
                        label = { Text("Current Password") },
                        visualTransformation = if (showCurrentPwd) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showCurrentPwd = !showCurrentPwd }) {
                                Icon(
                                    imageVector = if (showCurrentPwd) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showCurrentPwd) "Hide current password" else "Show current password"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("change_password_current_input")
                    )
                }

                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    label = { Text(if (hasPasswordProvider) "New Password" else "Create Account Password") },
                    visualTransformation = if (showNewPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showNewPwd = !showNewPwd }) {
                            Icon(
                                imageVector = if (showNewPwd) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showNewPwd) "Hide new password" else "Show new password"
                            )
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("change_password_new_input")
                )

                if (newPassword.isNotEmpty()) {
                    PasswordPolicyChecklistCard(validation = passwordPolicy)
                }

                OutlinedTextField(
                    value = confirmNewPassword,
                    onValueChange = { confirmNewPassword = it },
                    label = { Text("Confirm Password") },
                    visualTransformation = if (showNewPwd) VisualTransformation.None else PasswordVisualTransformation(),
                    isError = confirmNewPassword.isNotEmpty() && confirmNewPassword != newPassword,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("change_password_confirm_input")
                )

                Button(
                    onClick = {
                        if (hasPasswordProvider) {
                            viewModel.changeAccountPassword(
                                currentPassword = currentPassword,
                                newPassword = newPassword,
                                confirmNewPassword = confirmNewPassword,
                                onSuccess = {
                                    currentPassword = ""
                                    newPassword = ""
                                    confirmNewPassword = ""
                                }
                            )
                        } else {
                            viewModel.linkEmailPasswordAccount(
                                newPassword = newPassword,
                                confirmNewPassword = confirmNewPassword,
                                onSuccess = {
                                    newPassword = ""
                                    confirmNewPassword = ""
                                }
                            )
                        }
                    },
                    enabled = !isUpdatingPassword && passwordPolicy.isValid && confirmNewPassword == newPassword &&
                        (!hasPasswordProvider || currentPassword.isNotBlank()),
                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                    modifier = Modifier.fillMaxWidth().testTag("change_password_submit_button")
                ) {
                    Icon(Icons.Default.Key, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            isUpdatingPassword -> "Updating Password..."
                            hasPasswordProvider -> "Update Password Securely"
                            else -> "Set Account Password"
                        }
                    )
                }

                OutlinedButton(
                    onClick = { viewModel.sendAccountPasswordResetEmail() },
                    modifier = Modifier.fillMaxWidth().testTag("send_password_reset_link_button")
                ) {
                    Text("Send Secure Password Reset Link")
                }
            }
        }

        // Session Controls & Logout from All Devices
        InstitutionalSectionCard(
            title = "SESSION SECURITY & EXPIRATION",
            subtitle = "Automatic session expiration, Remember Me & remote device logout"
        ) {
            val startedLabel = if (localPrefs.sessionStartedAtEpochMs > 0L) {
                IndianMarketClock.formatIstShort(localPrefs.sessionStartedAtEpochMs)
            } else "Active Session"
            Text("Session Started: $startedLabel • Auto-Expiry: ${localPrefs.sessionExpiryHours}h", style = SignaloraMonoSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Remember Me on This Device", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "When off, app requires re-login after reopening or 30m inactivity.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = localPrefs.rememberMeEnabled,
                    onCheckedChange = { viewModel.updateRememberMeSetting(it) },
                    modifier = Modifier.testTag("account_remember_me_switch")
                )
            }
            Text("Automatic Session Expiration Window", style = MaterialTheme.typography.labelSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1L to "1 Hour", 8L to "8 Hours", 24L to "24 Hours", 168L to "7 Days").forEach { (hrs, label) ->
                    FilterChip(
                        selected = localPrefs.sessionExpiryHours == hrs,
                        onClick = { viewModel.updateSessionExpiryHours(hrs) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("session_expiry_chip_${hrs}h")
                    )
                }
            }
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth().testTag("secure_logout_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Secure Logout (This Device)")
            }
            Button(
                onClick = { showLogoutAllConfirm = true },
                colors = ButtonDefaults.buttonColors(containerColor = ext.sell, contentColor = PureWhite),
                modifier = Modifier.fillMaxWidth().testTag("logout_all_devices_button")
            ) {
                Icon(Icons.Default.Devices, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Logout from All Devices")
            }
        }
    }

    if (showLogoutAllConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutAllConfirm = false },
            title = { Text("Logout from All Devices?") },
            text = {
                Text("This immediately revokes all active SIGNALORA AI sessions across every signed-in device and requires fresh authentication.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutAllConfirm = false
                        onLogoutAllDevices()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.sell, contentColor = PureWhite),
                    modifier = Modifier.testTag("confirm_logout_all_devices_button")
                ) { Text("Revoke & Logout All") }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutAllConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketDataProviderSubpage(
    viewModel: SignaloraViewModel,
    onOpenAdminPanel: () -> Unit
) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val feedState by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val isLiveRunning by viewModel.isLiveServiceRunning.collectAsStateWithLifecycle()
    val rbacTier by viewModel.rbacTier.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    val canEdit = rbacTier.canManageAdminsAndSystemConfig

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OwnerOnlyLockBanner(rbacTier)
        InstitutionalSectionCard(
            title = "INDEPENDENT LIVE MARKET DATA PROVIDER",
            subtitle = "Authorized NSE/BSE WebSocket & REST market feed — zero fabricated ticks",
            badge = { InstitutionalStatusBadge(feedStatus = feedState.connectionStatus) }
        ) {
            val activeProvider = SignaloraViewModel.resolveEffectiveProviderMode(prefs.selectedMarketProvider)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                IndependentMarketProvider.primaryRealTimeProviders.forEach { provider ->
                    FilterChip(
                        selected = activeProvider == provider.id,
                        enabled = canEdit,
                        onClick = { viewModel.setSelectedMarketProvider(provider.id) },
                        label = { Text(provider.displayName.substringBefore(" (")) }
                    )
                }
            }
            Text("Status: ${feedState.connectionStatus.label} • Freshness: ${feedState.dataFreshnessLabel}", style = SignaloraMonoSmall)
            Text("Permissions: ${feedState.subscriptionPermissionsLabel}", style = SignaloraMonoSmall)
            Text("Last Tick IST: ${feedState.lastReceivedTickIst} • Latency: ${if (feedState.lastLatencyMs > 0L) "${feedState.lastLatencyMs} ms" else "-- ms"}", style = SignaloraMonoSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { viewModel.startLiveFeed(isAutoStartup = false) },
                    enabled = rbacTier.canOperateDiagnostics,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.buy, contentColor = PureWhite),
                    modifier = Modifier.weight(1f).testTag("settings_start_live_button")
                ) { Text("Start Live") }
                OutlinedButton(
                    onClick = { viewModel.stopLiveFeed() },
                    enabled = rbacTier.canOperateDiagnostics,
                    modifier = Modifier.weight(1f).testTag("settings_stop_live_button")
                ) { Text("Stop Live", color = ext.sell) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { viewModel.reconnectMarketFeed() },
                    enabled = rbacTier.canOperateDiagnostics,
                    modifier = Modifier.weight(1f).testTag("settings_reconnect_feed_button")
                ) { Text("Reconnect") }
                Button(
                    onClick = { viewModel.testProviderConnection() },
                    enabled = rbacTier.canOperateDiagnostics,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                    modifier = Modifier.weight(1f)
                ) { Text("Test Connection") }
            }
            OutlinedButton(onClick = onOpenAdminPanel, modifier = Modifier.fillMaxWidth()) {
                Text("Open Owner Control Centre")
            }
        }
    }
}

@Composable
private fun ApiCredentialsSubpage(viewModel: SignaloraViewModel) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val maskedCredentials by viewModel.maskedCredentialSummary.collectAsStateWithLifecycle()
    val rbacTier by viewModel.rbacTier.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    val canManage = rbacTier.canManageAdminsAndSystemConfig

    var restUrlInput by remember(prefs.providerRestBaseUrl) { mutableStateOf(prefs.providerRestBaseUrl) }
    var wsUrlInput by remember(prefs.providerWebSocketUrl) { mutableStateOf(prefs.providerWebSocketUrl) }
    var apiKeyInput by remember(prefs.providerApiKey) { mutableStateOf(prefs.providerApiKey) }
    var accessTokenInput by remember(prefs.providerAccessToken) { mutableStateOf(prefs.providerAccessToken) }
    var clientIdInput by remember(prefs.providerClientId) { mutableStateOf(prefs.providerClientId) }
    var showSaveConfirm by remember { mutableStateOf(false) }

    val restCheck = remember(restUrlInput) {
        SettingsSecurityValidators.validateProviderRestUrl(restUrlInput, allowBlank = true)
    }
    val wsCheck = remember(wsUrlInput) {
        SettingsSecurityValidators.validateProviderWebSocketUrl(wsUrlInput, allowBlank = true)
    }
    val hasValidEndpoint = (restUrlInput.isNotBlank() && restCheck.isValid) || (wsUrlInput.isNotBlank() && wsCheck.isValid)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OwnerOnlyLockBanner(rbacTier)
        InstitutionalSectionCard(
            title = "AUTHORIZED PROVIDER CREDENTIALS & ENDPOINTS",
            subtitle = "TLS encrypted https:// REST and wss:// WebSocket endpoints — stored privately on Owner device",
            badge = {
                InstitutionalStatusBadge(
                    kind = when {
                        restUrlInput.isBlank() && wsUrlInput.isBlank() -> InstitutionalFeedBadgeKind.NOT_CONFIGURED
                        restCheck.isValid && wsCheck.isValid && hasValidEndpoint -> InstitutionalFeedBadgeKind.LIVE
                        else -> InstitutionalFeedBadgeKind.ERROR
                    }
                )
            }
        ) {
            Text("Credential Policy: $maskedCredentials", style = SignaloraMonoSmall)
            OutlinedTextField(
                value = restUrlInput,
                onValueChange = { restUrlInput = it },
                enabled = canManage,
                isError = restUrlInput.isNotBlank() && !restCheck.isValid,
                supportingText = {
                    val err = restCheck.errorMessage
                    Text(err ?: "Authorized REST base URL (must start with https://)", color = if (err != null) ext.sell else MaterialTheme.colorScheme.onSurfaceVariant)
                },
                label = { Text("Provider REST API URL (https://)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("settings_rest_url_input")
            )
            OutlinedTextField(
                value = wsUrlInput,
                onValueChange = { wsUrlInput = it },
                enabled = canManage,
                isError = wsUrlInput.isNotBlank() && !wsCheck.isValid,
                supportingText = {
                    val err = wsCheck.errorMessage
                    Text(err ?: "Authorized WebSocket feed URL (must start with wss://)", color = if (err != null) ext.sell else MaterialTheme.colorScheme.onSurfaceVariant)
                },
                label = { Text("Provider WebSocket URL (wss://)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("settings_ws_url_input")
            )
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                enabled = canManage,
                visualTransformation = PasswordVisualTransformation(),
                label = { Text("API Key (Optional if Token-only)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("settings_api_key_input")
            )
            OutlinedTextField(
                value = accessTokenInput,
                onValueChange = { accessTokenInput = it },
                enabled = canManage,
                visualTransformation = PasswordVisualTransformation(),
                label = { Text("Access Token / Bearer Token") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("settings_access_token_input")
            )
            OutlinedTextField(
                value = clientIdInput,
                onValueChange = { clientIdInput = it },
                enabled = canManage,
                label = { Text("Client ID (Optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("settings_client_id_input")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { showSaveConfirm = true },
                    enabled = canManage && restCheck.isValid && wsCheck.isValid,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                    modifier = Modifier.weight(1f).testTag("settings_save_credentials_button")
                ) { Text("Save & Test") }
                OutlinedButton(
                    onClick = {
                        viewModel.clearProviderCredentialsAsOwner()
                        restUrlInput = ""
                        wsUrlInput = ""
                        apiKeyInput = ""
                        accessTokenInput = ""
                        clientIdInput = ""
                    },
                    enabled = canManage
                ) { Text("Clear", color = ext.sell) }
            }
        }
    }

    if (showSaveConfirm) {
        AlertDialog(
            onDismissRequest = { showSaveConfirm = false },
            title = { Text("Save Authorized Provider Credentials?") },
            text = { Text("Store TLS endpoints and masked credentials locally on this Owner device and run a live connection test?") },
            confirmButton = {
                Button(onClick = {
                    showSaveConfirm = false
                    viewModel.saveProviderCredentialsAsOwner(
                        restBaseUrl = restUrlInput,
                        webSocketUrl = wsUrlInput,
                        apiKey = apiKeyInput,
                        accessToken = accessTokenInput,
                        clientId = clientIdInput
                    )
                }) { Text("Confirm & Test") }
            },
            dismissButton = { TextButton(onClick = { showSaveConfirm = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiPreferencesSubpage(viewModel: SignaloraViewModel, onBack: () -> Unit) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    var minConf by remember(prefs.aiSignalMinConfidence) { mutableStateOf(prefs.aiSignalMinConfidence.toString()) }
    var horizon by remember(prefs.aiPreferredHorizon) { mutableStateOf(prefs.aiPreferredHorizon) }
    var incOptions by remember(prefs.aiIncludeIndexOptions) { mutableStateOf(prefs.aiIncludeIndexOptions) }
    var incEquity by remember(prefs.aiIncludeEquities) { mutableStateOf(prefs.aiIncludeEquities) }
    var incFutures by remember(prefs.aiIncludeFutures) { mutableStateOf(prefs.aiIncludeFutures) }
    val confErr = SettingsSecurityValidators.validateNumericRange("Min Confidence", minConf, 40.0, 95.0)

    InstitutionalSectionCard(title = "AI SIGNAL PREFERENCES", subtitle = "Zero guaranteed profits • Deterministic + AI confirmation") {
        OutlinedTextField(
            value = minConf,
            onValueChange = { minConf = it.filter { ch -> ch.isDigit() } },
            isError = confErr != null,
            supportingText = confErr?.let { msg -> { Text(msg, color = ext.sell) } },
            label = { Text("Minimum AI Confidence (40-95%)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text("Preferred Time Horizon", style = MaterialTheme.typography.labelSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Scalp & Intraday", "Intraday & Swing", "Swing Positional").forEach { h ->
                FilterChip(selected = horizon == h, onClick = { horizon = h }, label = { Text(h) })
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Include Index Options (CE / PE)"); Switch(checked = incOptions, onCheckedChange = { incOptions = it })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Include NSE / BSE Equities"); Switch(checked = incEquity, onCheckedChange = { incEquity = it })
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Include Index & Stock Futures"); Switch(checked = incFutures, onCheckedChange = { incFutures = it })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { viewModel.saveAiPreferences(minConf.toIntOrNull() ?: 65, horizon, incOptions, incEquity, incFutures) },
                enabled = confErr == null && (incOptions || incEquity || incFutures),
                colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                modifier = Modifier.weight(1f).testTag("settings_save_ai_button")
            ) { Text("Save") }
            OutlinedButton(onClick = onBack) { Text("Cancel") }
            TextButton(onClick = {
                minConf = "65"; horizon = "Intraday & Swing"; incOptions = true; incEquity = true; incFutures = true
            }) { Text("Reset") }
        }
    }
}

@Composable
private fun RiskManagementSubpage(viewModel: SignaloraViewModel, onBack: () -> Unit) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    val cfg = prefs.capitalProtectionConfig

    var capital by remember(cfg) { mutableStateOf(cfg.capitalInr.toLong().toString()) }
    var riskTrade by remember(cfg) { mutableStateOf(cfg.riskPerTradePct.toString()) }
    var dailyLoss by remember(cfg) { mutableStateOf(cfg.maxDailyLossPct.toString()) }
    var maxTrades by remember(cfg) { mutableStateOf(cfg.maxTradesPerDay.toString()) }
    var showConfirm by remember { mutableStateOf(false) }

    val capErr = SettingsSecurityValidators.validateNumericRange("Capital", capital, 1_000.0, 100_000_000.0)
    val riskErr = SettingsSecurityValidators.validateNumericRange("Risk/Trade %", riskTrade, 0.1, 5.0)
    val dailyErr = SettingsSecurityValidators.validateNumericRange("Daily Loss %", dailyLoss, 0.2, 10.0)
    val tradesErr = SettingsSecurityValidators.validateNumericRange("Max Trades/Day", maxTrades, 1.0, 20.0)
    val hasError = listOf(capErr, riskErr, dailyErr, tradesErr).any { it != null }

    InstitutionalSectionCard(
        title = "CAPITAL PROTECTION & RISK MANAGEMENT",
        subtitle = "Automatic broker order execution is permanently disabled."
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Emergency Stop Lock", fontWeight = FontWeight.Bold, color = ext.sell)
                Text("Blocks new entry setups while preserving EXIT alerts.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = cfg.emergencyStopActive, onCheckedChange = { viewModel.toggleEmergencyStop() })
        }
        OutlinedTextField(value = capital, onValueChange = { capital = it.filter { c -> c.isDigit() } }, isError = capErr != null, supportingText = capErr?.let { m -> { Text(m, color = ext.sell) } }, label = { Text("Trading Capital (INR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = riskTrade, onValueChange = { riskTrade = it }, isError = riskErr != null, label = { Text("Risk/Trade %") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = dailyLoss, onValueChange = { dailyLoss = it }, isError = dailyErr != null, label = { Text("Daily Loss %") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = maxTrades, onValueChange = { maxTrades = it.filter { c -> c.isDigit() } }, isError = tradesErr != null, label = { Text("Max/Day") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { showConfirm = true },
                enabled = !hasError,
                colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                modifier = Modifier.weight(1f)
            ) { Text("Save") }
            OutlinedButton(onClick = onBack) { Text("Cancel") }
            TextButton(onClick = {
                val def = CapitalProtectionConfig()
                capital = def.capitalInr.toLong().toString()
                riskTrade = def.riskPerTradePct.toString()
                dailyLoss = def.maxDailyLossPct.toString()
                maxTrades = def.maxTradesPerDay.toString()
            }) { Text("Reset") }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("Confirm Risk Protection Rules?") },
            text = { Text("Save Capital ₹$capital with max $riskTrade% risk per trade and $dailyLoss% daily stop?") },
            confirmButton = {
                Button(onClick = {
                    showConfirm = false
                    viewModel.updateCapitalProtectionConfig(
                        cfg.copy(
                            capitalInr = capital.toDoubleOrNull() ?: cfg.capitalInr,
                            riskPerTradePct = riskTrade.toDoubleOrNull() ?: cfg.riskPerTradePct,
                            maxDailyLossPct = dailyLoss.toDoubleOrNull() ?: cfg.maxDailyLossPct,
                            maxTradesPerDay = maxTrades.toIntOrNull() ?: cfg.maxTradesPerDay
                        )
                    )
                }) { Text("Save Rules") }
            },
            dismissButton = { TextButton(onClick = { showConfirm = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TradingInstrumentsSubpage(viewModel: SignaloraViewModel, onBack: () -> Unit) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    var exchanges by remember(prefs.enabledExchanges) { mutableStateOf(prefs.enabledExchanges) }
    var segments by remember(prefs.enabledSegments) { mutableStateOf(prefs.enabledSegments) }

    InstitutionalSectionCard(title = "TRADING INSTRUMENTS (NSE / BSE)", subtitle = "Filter enabled exchanges and derivative segments") {
        Text("Exchanges", style = MaterialTheme.typography.labelSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("NSE", "BSE").forEach { ex ->
                FilterChip(
                    selected = exchanges.contains(ex),
                    onClick = { exchanges = if (exchanges.contains(ex)) exchanges - ex else exchanges + ex },
                    label = { Text(ex) }
                )
            }
        }
        Text("Segments", style = MaterialTheme.typography.labelSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("EQUITY" to "Cash Equity", "INDEX_OPTIONS" to "Index Options (CE/PE)", "FUTURES" to "Futures").forEach { (key, label) ->
                FilterChip(
                    selected = segments.contains(key),
                    onClick = { segments = if (segments.contains(key)) segments - key else segments + key },
                    label = { Text(label) }
                )
            }
        }
        if (exchanges.isEmpty() || segments.isEmpty()) {
            Text("Select at least one exchange and one segment.", style = MaterialTheme.typography.labelSmall, color = ext.sell)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { viewModel.saveTradingInstrumentsPrefs(exchanges, segments) },
                enabled = exchanges.isNotEmpty() && segments.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                modifier = Modifier.weight(1f)
            ) { Text("Save") }
            OutlinedButton(onClick = onBack) { Text("Cancel") }
            TextButton(onClick = {
                exchanges = setOf("NSE", "BSE"); segments = setOf("EQUITY", "INDEX_OPTIONS", "FUTURES")
            }) { Text("Reset") }
        }
    }
}

@Composable
private fun NotificationsAlertsSubpage(viewModel: SignaloraViewModel, onBack: () -> Unit) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    var buy by remember(prefs) { mutableStateOf(prefs.alertBuySignals) }
    var sell by remember(prefs) { mutableStateOf(prefs.alertSellSignals) }
    var ce by remember(prefs) { mutableStateOf(prefs.alertCeBuySignals) }
    var pe by remember(prefs) { mutableStateOf(prefs.alertPeBuySignals) }
    var target by remember(prefs) { mutableStateOf(prefs.alertTargetHit) }
    var sl by remember(prefs) { mutableStateOf(prefs.alertStopLoss) }
    var exit by remember(prefs) { mutableStateOf(prefs.alertExitSignals) }
    var session by remember(prefs) { mutableStateOf(prefs.alertMarketSession) }

    InstitutionalSectionCard(title = "NOTIFICATIONS & SMART ALERTS", subtitle = "IST signal, EXIT & risk-protection push channels") {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("Equity BUY Signals"); Switch(buy, { buy = it }) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("Equity SELL Signals"); Switch(sell, { sell = it }) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("Option BUY CE Alerts"); Switch(ce, { ce = it }) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("Option BUY PE Alerts"); Switch(pe, { pe = it }) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("Target Hit Alerts"); Switch(target, { target = it }) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("Stop-Loss Alerts"); Switch(sl, { sl = it }) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("Urgent EXIT Alerts"); Switch(exit, { exit = it }) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("NSE/BSE Session Open & Close"); Switch(session, { session = it }) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    viewModel.updateNotificationPrefs(buy, sell, ce, pe, target, sl, exit, prefs.alertExpiredSignals, session)
                },
                colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                modifier = Modifier.weight(1f)
            ) { Text("Save Alerts") }
            OutlinedButton(onClick = onBack) { Text("Cancel") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceSubpage(viewModel: SignaloraViewModel) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    InstitutionalSectionCard(
        title = "APPEARANCE (ROYAL INDIGO LIGHT / DARK)",
        subtitle = "Applies smoothly across all SIGNALORA AI screens",
        badge = { InstitutionalStatusBadge(kind = InstitutionalFeedBadgeKind.INFO, customLabel = prefs.themeMode.name) }
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = prefs.themeMode == mode,
                    onClick = { viewModel.setThemeMode(mode) },
                    label = {
                        Text(
                            when (mode) {
                                AppThemeMode.DARK -> "Deep Navy Dark"
                                AppThemeMode.LIGHT -> "Bright Crisp Light"
                                AppThemeMode.SYSTEM -> "Follow System"
                            }
                        )
                    },
                    modifier = Modifier.testTag("theme_mode_chip_${mode.name.lowercase()}")
                )
            }
        }
        Text("Current active theme: ${prefs.themeMode.name}", style = SignaloraMonoSmall, color = ext.electricBlue)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageSubpage(viewModel: SignaloraViewModel, onBack: () -> Unit) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    var selectedLang by remember(prefs.preferredLanguage) { mutableStateOf(prefs.preferredLanguage) }
    InstitutionalSectionCard(title = "LANGUAGE & REGION", subtitle = "Market timestamps always enforce IST (Asia/Kolkata)") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("English (India)", "हिन्दी (Hindi)", "English (Global)").forEach { lang ->
                FilterChip(selected = selectedLang == lang, onClick = { selectedLang = lang }, label = { Text(lang) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { viewModel.saveLanguagePreference(selectedLang) },
                colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                modifier = Modifier.weight(1f)
            ) { Text("Save") }
            OutlinedButton(onClick = onBack) { Text("Cancel") }
        }
    }
}

@Composable
private fun SecurityPrivacySubpage(
    viewModel: SignaloraViewModel,
    onBack: () -> Unit,
    onLogoutAllDevices: () -> Unit = {}
) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val masked by viewModel.maskedCredentialSummary.collectAsStateWithLifecycle()
    val appCheckReport by viewModel.appCheckDiagnostic.collectAsStateWithLifecycle()
    val isCheckingAppCheck by viewModel.isCheckingAppCheck.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val ext = LocalSignaloraColors.current
    var confirmSensitive by remember(prefs.requireSessionLockOnSensitiveActions) { mutableStateOf(prefs.requireSessionLockOnSensitiveActions) }
    var maskSecrets by remember(prefs.maskSensitiveValuesInUi) { mutableStateOf(prefs.maskSensitiveValuesInUi) }
    var showRevokeConfirm by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InstitutionalSectionCard(
            title = "SECURITY, PRIVACY & CREDENTIAL MASKING",
            badge = { InstitutionalStatusBadge(kind = InstitutionalFeedBadgeKind.LIVE, customLabel = "ZERO-TRUST") }
        ) {
            Text("API Credentials: $masked", style = SignaloraMonoSmall)
            Text("Session Auto-Expiry: ${prefs.sessionExpiryHours}h • Remember Me: ${if (prefs.rememberMeEnabled) "ON" else "OFF"}", style = SignaloraMonoSmall)
            Text("Auto Broker Order Execution: PERMANENTLY DISABLED", style = SignaloraMonoSmall, color = ext.buy, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Mask Sensitive Tokens & IDs in UI", modifier = Modifier.weight(1f))
                Switch(maskSecrets, { maskSecrets = it })
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Require Confirmation Before Critical Resets", modifier = Modifier.weight(1f))
                Switch(confirmSensitive, { confirmSensitive = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { viewModel.saveSecurityPrivacyPrefs(confirmSensitive, maskSecrets) },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                    modifier = Modifier.weight(1f)
                ) { Text("Save Security") }
                OutlinedButton(onClick = onBack) { Text("Cancel") }
            }
            OutlinedButton(
                onClick = { showRevokeConfirm = true },
                modifier = Modifier.fillMaxWidth().testTag("security_logout_all_devices_button")
            ) {
                Icon(Icons.Default.Devices, contentDescription = null, tint = ext.sell)
                Spacer(Modifier.width(6.dp))
                Text("Logout from All Devices", color = ext.sell)
            }
        }
        if (showRevokeConfirm) {
            AlertDialog(
                onDismissRequest = { showRevokeConfirm = false },
                title = { Text("Logout from All Devices?") },
                text = { Text("Revokes all active sessions across all devices and requires signing in again.") },
                confirmButton = {
                    Button(
                        onClick = {
                            showRevokeConfirm = false
                            onLogoutAllDevices()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ext.sell, contentColor = PureWhite)
                    ) { Text("Logout All") }
                },
                dismissButton = { TextButton(onClick = { showRevokeConfirm = false }) { Text("Cancel") } }
            )
        }

        InstitutionalSectionCard(
            title = "FIREBASE APP CHECK & TOKEN SEPARATION",
            subtitle = "Production attestation & strict separation of Auth ID, App Check, and Market Provider tokens",
            badge = {
                val kind = when (appCheckReport?.tokenStatus) {
                    AppCheckTokenStatus.VALID -> InstitutionalFeedBadgeKind.LIVE
                    null -> InstitutionalFeedBadgeKind.INFO
                    else -> InstitutionalFeedBadgeKind.ERROR
                }
                InstitutionalStatusBadge(kind = kind, customLabel = appCheckReport?.tokenStatus?.label ?: "VERIFY")
            }
        ) {
            if (appCheckReport != null) {
                val r = appCheckReport!!
                Text("Firebase Project: ${r.firebaseProjectId}", style = SignaloraMonoSmall)
                Text("Android Package: ${r.androidPackageId}", style = SignaloraMonoSmall)
                Text("Provider Mode: ${r.providerModeLabel}", style = SignaloraMonoSmall)
                Text("APK Signing SHA-256: ${r.signingCertSha256Prefix}", style = SignaloraMonoSmall)
                Text("Auto-Refresh: ${if (r.autoRefreshEnabled) "ENABLED" else "DISABLED"} • Token Separation: ${if (r.tokenSeparationVerified) "VERIFIED" else "CHECK"}", style = SignaloraMonoSmall, color = ext.buy)
                Text(r.diagnosticMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    text = "App Check initializes before Firebase Auth using reCAPTCHA Enterprise for external/GitHub APKs. Tap Verify to inspect token status (raw tokens are never shown).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { viewModel.refreshAppCheckDiagnostics(context, forceRefresh = false) },
                    enabled = !isCheckingAppCheck,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                    modifier = Modifier.weight(1f).testTag("settings_verify_appcheck_button")
                ) { Text(if (isCheckingAppCheck) "Checking..." else "Verify Token") }
                OutlinedButton(
                    onClick = { viewModel.refreshAppCheckDiagnostics(context, forceRefresh = true) },
                    enabled = !isCheckingAppCheck,
                    modifier = Modifier.testTag("settings_force_refresh_appcheck_button")
                ) { Text("Force Refresh") }
            }
        }
    }
}

@Composable
private fun SystemHealthLogsSubpage(
    viewModel: SignaloraViewModel,
    onOpenConnectionDashboard: () -> Unit
) {
    val feedState by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val feedLogs by viewModel.feedHealthLogs.collectAsStateWithLifecycle()
    val configHistory by viewModel.configHistory.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InstitutionalSectionCard(
            title = "SYSTEM HEALTH & FEED DIAGNOSTICS",
            badge = { InstitutionalStatusBadge(feedStatus = feedState.connectionStatus) }
        ) {
            Text("Provider: ${feedState.providerName}", style = SignaloraMonoSmall)
            Text("Last Verified Update: ${feedState.lastMarketDataIst}", style = SignaloraMonoSmall)
            Text("Valid Quotes: ${feedState.validQuotesCount} • Stale: ${feedState.staleSymbolsCount} • Unavailable: ${feedState.unavailableSymbolsCount}", style = SignaloraMonoSmall)
            Button(
                onClick = onOpenConnectionDashboard,
                colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open Full Feed Dashboard") }
        }

        InstitutionalSectionCard(title = "CONFIGURATION CHANGE HISTORY (${configHistory.size})") {
            if (configHistory.isEmpty()) {
                Text("No configuration edits recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                configHistory.take(10).forEach { entry ->
                    Text("[${entry.timestampIst}] ${entry.section}: ${entry.summary}", style = SignaloraMonoSmall)
                }
            }
        }

        InstitutionalSectionCard(title = "RECENT FEED LOGS (${feedLogs.size})") {
            if (feedLogs.isEmpty()) {
                Text("No feed status transitions logged yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                feedLogs.take(8).forEach { log ->
                    Text("[${log.timestampIst}] ${log.status.label}: ${log.message}", style = SignaloraMonoSmall)
                }
            }
        }
    }
}

@Composable
private fun AboutSignaloraSubpage(viewModel: SignaloraViewModel) {
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val systemConfig by viewModel.systemConfig.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    val profile = (profileState as? UiState.Success)?.data
    val legalGateReady = systemConfig.legalComplianceVerified &&
        systemConfig.sebiApprovalActive &&
        systemConfig.privacyPolicyReviewed &&
        systemConfig.termsReviewed &&
        systemConfig.securityTested

    InstitutionalSectionCard(title = "ABOUT SIGNALORA AI", subtitle = "Version ${com.example.BuildConfig.VERSION_NAME} • Private Indian Market Intelligence") {
        Text("• Analytical Signals Only: BUY CE, BUY PE, BUY STOCK, EXIT, or NO TRADE.", style = MaterialTheme.typography.bodySmall)
        Text("• Zero Profit Guarantees: No promises of assured returns or loss-free trading.", style = MaterialTheme.typography.bodySmall)
        Text("• Zero Auto-Execution: Automatic broker order placement is permanently disabled.", style = MaterialTheme.typography.bodySmall)
        Text("• Compliance Status: ${if (legalGateReady) "VERIFIED" else "PENDING OWNER VERIFICATION"}", style = SignaloraMonoSmall, color = if (legalGateReady) ext.buy else ext.warning)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Acknowledge Market Risk Disclosure", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Switch(checked = profile?.sebiRiskAcknowledged ?: false, onCheckedChange = { viewModel.acknowledgeSebiRisk(it) })
        }
    }
}
