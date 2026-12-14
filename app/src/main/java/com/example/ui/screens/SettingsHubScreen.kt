package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.RbacTier
import com.example.domain.validation.InstitutionalFeedBadgeKind
import com.example.domain.validation.SettingsSecurityValidators
import com.example.ui.components.InstitutionalStatusBadge
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.viewmodel.SignaloraViewModel
import com.example.ui.viewmodel.UiState

enum class SettingsSectionId(
    val number: Int,
    val title: String,
    val subtitle: String,
    val keywords: String,
    val icon: ImageVector,
    val ownerRestricted: Boolean = false
) {
    ACCOUNT_OWNER(1, "Account & Owner Access", "Password security, session expiry, RBAC tier & logout", "account profile owner password reset change remember me logout devices role uid rbac sign out", Icons.Default.AdminPanelSettings),
    MARKET_DATA_PROVIDER(2, "DhanHQ Live Data Provider", "Configure DhanHQ V2 feed, Start/Stop & Reconnect", "dhan dhanhq market data provider live feed websocket rest option chain start stop", Icons.Default.Router, ownerRestricted = true),
    API_CREDENTIALS(3, "API Credentials & WebSocket", "Authorized REST/WSS endpoints, API key & connection test", "api credentials key token rest websocket url tls", Icons.Default.Lock, ownerRestricted = true),
    AI_PREFERENCES(4, "AI Signal Preferences", "Confidence filter, horizon & CE/PE/Equity/Futures scope", "ai signal confidence horizon ce pe options", Icons.Default.AutoAwesome),
    RISK_MANAGEMENT(5, "Risk Management", "Capital baseline, daily loss cap, slippage & emergency stop", "risk capital protection stop loss emergency slippage", Icons.Default.Shield),
    TRADING_INSTRUMENTS(6, "Trading Instruments (NSE/BSE)", "Exchange scope (NSE/BSE) & enabled market segments", "nse bse instruments nifty banknifty sensex equity options futures", Icons.Default.CandlestickChart),
    NOTIFICATIONS_ALERTS(7, "Notifications & Alerts", "BUY/SELL/CE/PE/SL/Target/EXIT & market session alerts", "notifications alerts bell sl target exit", Icons.Default.Notifications),
    APPEARANCE(8, "Appearance (Light/Dark)", "Royal Indigo Dark, Bright Light or System theme", "appearance theme dark light system royal indigo", Icons.Default.DarkMode),
    LANGUAGE(9, "Language", "Display language & regional formatting", "language english hindi regional ist", Icons.Default.Language),
    SECURITY_PRIVACY(10, "Security & Privacy", "Secret masking, confirmation prompts & auto-execution lock", "security privacy masking confirmation auto trade lock", Icons.Default.Security),
    SYSTEM_HEALTH_LOGS(11, "System Health & Feed Logs", "Feed status, staleness logs & configuration history", "system health feed logs staleness history audit", Icons.Default.HealthAndSafety),
    ABOUT_SIGNALORA(12, "About SIGNALORA AI", "Version info, legal compliance gate & zero-guarantee policy", "about version legal sebi compliance disclosures", Icons.Default.Info)
}

@Composable
fun SettingsHubScreen(
    viewModel: SignaloraViewModel,
    onBack: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onOpenConnectionDashboard: () -> Unit,
    onSignOut: () -> Unit,
    onLogoutAllDevices: () -> Unit = onSignOut
) {
    val prefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val systemConfig by viewModel.systemConfig.collectAsStateWithLifecycle()
    val feedState by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val rbacTier by viewModel.rbacTier.collectAsStateWithLifecycle()
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val cpStatus by viewModel.capitalProtectionStatus.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    var searchQuery by remember { mutableStateOf("") }
    var activeSection by remember { mutableStateOf<SettingsSectionId?>(null) }
    var showResetAllConfirm by remember { mutableStateOf(false) }

    BackHandler(enabled = activeSection != null) {
        activeSection = null
    }

    val filteredSections = remember(searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) SettingsSectionId.entries
        else SettingsSectionId.entries.filter { sec ->
            sec.title.contains(q, ignoreCase = true) ||
                sec.subtitle.contains(q, ignoreCase = true) ||
                sec.keywords.contains(q, ignoreCase = true)
        }
    }

    val restCheck = SettingsSecurityValidators.validateProviderRestUrl(prefs.providerRestBaseUrl, allowBlank = false)
    val wsCheck = SettingsSecurityValidators.validateProviderWebSocketUrl(prefs.providerWebSocketUrl, allowBlank = false)
    val hasCredentials = prefs.providerApiKey.isNotBlank() || prefs.providerAccessToken.isNotBlank()
    val profile = (profileState as? UiState.Success)?.data

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        AnimatedContent(
            targetState = activeSection,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "settings_hub_nav",
            modifier = Modifier.widthIn(max = 880.dp).fillMaxSize()
        ) { section ->
            if (section == null) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().testTag("settings_hub_list"),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ext.royalIndigo.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Brush.horizontalGradient(listOf(ext.heroGradientStart.copy(alpha = 0.22f), MaterialTheme.colorScheme.surface)))
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    IconButton(onClick = onBack) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                    }
                                    Column {
                                        Text("SETTINGS HUB", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                                        Text(
                                            text = "12 Organized Controls • ${rbacTier.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.electricBlue
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = { showResetAllConfirm = true },
                                    modifier = Modifier.testTag("settings_reset_all_button")
                                ) {
                                    Icon(Icons.Default.Restore, contentDescription = null, tint = ext.sell, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reset", color = ext.sell)
                                }
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search settings (Provider, API, WebSocket, Risk, Theme, NSE)...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search Settings") },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear Search")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("settings_search_input")
                        )
                    }

                    item {
                        Surface(
                            color = ext.royalIndigoContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = ext.electricBlue, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Signals Only • Auto Broker Execution Permanently Disabled • Zero Profit Guarantees",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (filteredSections.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("No matching settings found", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("Try searching for Provider, API, WebSocket, Theme, Risk, or Alerts.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    } else {
                        items(filteredSections, key = { it.name }) { sec ->
                            val (statusKind, statusLabel) = when (sec) {
                                SettingsSectionId.ACCOUNT_OWNER ->
                                    (if (rbacTier == RbacTier.OWNER) InstitutionalFeedBadgeKind.LIVE else InstitutionalFeedBadgeKind.INFO) to rbacTier.name
                                SettingsSectionId.MARKET_DATA_PROVIDER ->
                                    SettingsSecurityValidators.mapFeedStatusToInstitutionalBadge(feedState.connectionStatus) to feedState.connectionStatus.label
                                SettingsSectionId.API_CREDENTIALS -> when {
                                    !hasCredentials && prefs.providerRestBaseUrl.isBlank() && prefs.providerWebSocketUrl.isBlank() ->
                                        InstitutionalFeedBadgeKind.NOT_CONFIGURED to "NOT CONFIGURED"
                                    hasCredentials && (restCheck.isValid || wsCheck.isValid) ->
                                        InstitutionalFeedBadgeKind.LIVE to "CONFIGURED"
                                    else ->
                                        InstitutionalFeedBadgeKind.ERROR to "INCOMPLETE"
                                }
                                SettingsSectionId.AI_PREFERENCES ->
                                    InstitutionalFeedBadgeKind.LIVE to "${prefs.aiSignalMinConfidence}% MIN"
                                SettingsSectionId.RISK_MANAGEMENT ->
                                    (if (cpStatus.isRiskLocked) InstitutionalFeedBadgeKind.ERROR else InstitutionalFeedBadgeKind.LIVE) to
                                        (if (cpStatus.isRiskLocked) "LOCKED" else "PROTECTED")
                                SettingsSectionId.TRADING_INSTRUMENTS ->
                                    InstitutionalFeedBadgeKind.LIVE to prefs.enabledExchanges.joinToString("/")
                                SettingsSectionId.NOTIFICATIONS_ALERTS ->
                                    InstitutionalFeedBadgeKind.LIVE to if (profile?.notificationsEnabled != false) "ON" else "MUTED"
                                SettingsSectionId.APPEARANCE ->
                                    InstitutionalFeedBadgeKind.INFO to prefs.themeMode.name
                                SettingsSectionId.LANGUAGE ->
                                    InstitutionalFeedBadgeKind.INFO to prefs.preferredLanguage.substringBefore(" ")
                                SettingsSectionId.SECURITY_PRIVACY ->
                                    (if (prefs.maskSensitiveValuesInUi) InstitutionalFeedBadgeKind.LIVE else InstitutionalFeedBadgeKind.NOT_CONFIGURED) to
                                        if (prefs.maskSensitiveValuesInUi) "MASKED" else "STANDARD"
                                SettingsSectionId.SYSTEM_HEALTH_LOGS ->
                                    SettingsSecurityValidators.mapFeedStatusToInstitutionalBadge(feedState.connectionStatus) to
                                        when {
                                            feedState.feedErrors.isNotEmpty() -> "${feedState.feedErrors.size} ERR"
                                            feedState.staleSymbolsCount > 0 -> "${feedState.staleSymbolsCount} STALE"
                                            feedState.connectionStatus == FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED -> "SETUP"
                                            else -> "HEALTHY"
                                        }
                                SettingsSectionId.ABOUT_SIGNALORA ->
                                    (if (systemConfig.legalComplianceVerified && systemConfig.sebiApprovalActive) InstitutionalFeedBadgeKind.LIVE else InstitutionalFeedBadgeKind.NOT_CONFIGURED) to "v${com.example.BuildConfig.VERSION_NAME}"
                            }

                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { activeSection = sec }
                                    .testTag("settings_section_${sec.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(ext.royalIndigoContainer, RoundedCornerShape(11.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(sec.icon, contentDescription = sec.title, tint = ext.electricBlue, modifier = Modifier.size(21.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = "${sec.number}. ${sec.title}",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (sec.ownerRestricted && rbacTier != RbacTier.OWNER) {
                                                Icon(Icons.Default.Lock, contentDescription = "Owner Protected", tint = ext.warning, modifier = Modifier.size(14.dp))
                                            }
                                        }
                                        Text(
                                            text = sec.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    InstitutionalStatusBadge(kind = statusKind, customLabel = statusLabel)
                                }
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(4.dp))
                        if (rbacTier.canViewControlCentre) {
                            Button(
                                onClick = onOpenAdminPanel,
                                colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Default.AdminPanelSettings, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Open Full Owner Control Centre")
                            }
                        }
                    }
                }
            } else {
                SettingsSubpageContainer(
                    section = section,
                    viewModel = viewModel,
                    onBack = { activeSection = null },
                    onOpenAdminPanel = onOpenAdminPanel,
                    onOpenConnectionDashboard = onOpenConnectionDashboard,
                    onSignOut = onSignOut,
                    onLogoutAllDevices = onLogoutAllDevices
                )
            }
        }
    }

    if (showResetAllConfirm) {
        AlertDialog(
            onDismissRequest = { showResetAllConfirm = false },
            icon = { Icon(Icons.Default.Restore, contentDescription = null, tint = ext.sell) },
            title = { Text("Reset All Personal Settings?") },
            text = { Text("Resets theme, language, AI signal filters, instrument preferences, notification toggles, and risk limits to safe defaults.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetAllConfirm = false
                        viewModel.resetUserSettingsToDefault()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.sell, contentColor = PureWhite)
                ) { Text("Reset Defaults") }
            },
            dismissButton = {
                TextButton(onClick = { showResetAllConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
