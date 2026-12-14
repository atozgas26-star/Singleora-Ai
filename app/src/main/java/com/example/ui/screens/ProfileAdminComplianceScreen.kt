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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.firebase.SignaloraRepository
import com.example.domain.model.UserRole
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import com.example.ui.viewmodel.UiState

@Composable
fun ProfileScreen(
    viewModel: SignaloraViewModel,
    onOpenAdminPanel: () -> Unit,
    onSignOut: () -> Unit,
    onLogoutAllDevices: () -> Unit = onSignOut
) {
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val localPrefs by viewModel.localPreferences.collectAsStateWithLifecycle()
    val systemConfig by viewModel.systemConfig.collectAsStateWithLifecycle()
    val dailyRisk by viewModel.dailyRiskStatus.collectAsStateWithLifecycle()
    val rbacTier by viewModel.rbacTier.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    val profile = (profileState as? UiState.Success)?.data
    val canOpenControlCentre = rbacTier.canViewControlCentre

    var showLegalDialog by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var capitalInput by remember(localPrefs.userCapitalInr) { mutableStateOf(localPrefs.userCapitalInr.toLong().toString()) }

    val legalGateReady = systemConfig.legalComplianceVerified &&
        systemConfig.sebiApprovalActive &&
        systemConfig.privacyPolicyReviewed &&
        systemConfig.termsReviewed &&
        systemConfig.securityTested &&
        !systemConfig.privateOwnerTestingMode

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(profile?.displayName ?: "Authenticated Trader", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(profile?.email ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(color = ext.electricBlue.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                                Text("Role: ${rbacTier.name} (${profile?.role ?: "FREE_USER"})", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                            Surface(color = ext.buyContainer, shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    text = if (com.example.domain.config.SignaloraFeatureFlags.PRIVATE_MODE) "PRIVATE PERSONAL MODE" else "FREE PUBLIC ACCESS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.buy,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (canOpenControlCentre) {
                item {
                    Button(
                        onClick = onOpenAdminPanel,
                        colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("open_admin_panel_button")
                    ) {
                        Icon(Icons.Default.AdminPanelSettings, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Open Owner Control Centre")
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("PERSONAL CAPITAL RISK CALCULATOR (NO GUARANTEE)", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = capitalInput,
                                onValueChange = { capitalInput = it.filter { ch -> ch.isDigit() } },
                                label = { Text("Trading Capital (INR)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("capital_inr_input")
                            )
                            Button(onClick = {
                                val parsed = capitalInput.toDoubleOrNull() ?: 100_000.0
                                viewModel.setUserCapitalInr(parsed)
                            }) { Text("Save") }
                        }
                        Text(
                            text = "Max Per-Signal Risk (${dailyRisk.maxRiskPerSignalPct}%): ₹${dailyRisk.maxRiskPerSignalInr} | Max Daily Risk (${dailyRisk.maxDailyRiskPct}%): ₹${dailyRisk.maxDailyRiskInr}",
                            style = SignaloraMonoSmall,
                            color = ext.buy
                        )
                        Text(
                            text = "Used for risk protection caps only—never calculates guaranteed profits.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("APPEARANCE & RISK ACKNOWLEDGEMENT", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppThemeMode.entries.forEach { mode ->
                                FilterChip(selected = localPrefs.themeMode == mode, onClick = { viewModel.setThemeMode(mode) }, label = { Text(mode.name) })
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Acknowledge Market Risk & Signals-Only Mode", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Zero automatic broker orders, zero customer funds, zero profit guarantees.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = profile?.sebiRiskAcknowledged ?: false, onCheckedChange = { viewModel.acknowledgeSebiRisk(it) })
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Shield, contentDescription = "Free Access and Capital Protection", tint = ext.buy)
                            Spacer(Modifier.width(8.dp))
                            Text("100% FREE SIGNALORA & CAPITAL PROTECTION", style = MaterialTheme.typography.labelMedium, color = ext.buy)
                        }
                        Text(
                            text = "• Completely Free Access: No subscriptions, no paid VIP groups, no paid unlocks, and no payment gateway. Every user receives equal permitted features.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "• Capital Protection: ${if (systemConfig.singleBestSignalOnly) "1 best validated opportunity at a time" else "Multi-signal cap active"}, strict stop-loss (${systemConfig.maxRiskPerTradePct}% per signal / ${systemConfig.maxDailyRiskPct}% daily cap), automatic NO TRADE when unsuitable, and zero martingale or loss-recovery.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "• Transparent Outcomes: All signal outcomes—including stop-loss losses—are tracked in immutable IST history without fabricated win rates.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Gavel, contentDescription = "Legal and Regulatory Compliance", tint = ext.electricBlue)
                            Spacer(Modifier.width(8.dp))
                            Text("INDIAN SECURITIES-LAW GATE & DISCLOSURES", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                        }

                        Surface(
                            color = if (legalGateReady) ext.buyContainer else ext.warningContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (legalGateReady) {
                                    "LEGAL COMPLIANCE GATE: VERIFIED — Indian securities-law review & authorization active."
                                } else {
                                    "LEGAL COMPLIANCE GATE PENDING: Professional Indian securities-law advice (determining whether SEBI Research Analyst registration or other authorization applies, even for a free service) & licensed data verification are required before live actionable stock/option recommendations are published. Signalora AI does NOT claim SEBI registration or approval."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (legalGateReady) ext.buy else ext.warning,
                                modifier = Modifier.padding(10.dp)
                            )
                        }

                        listOf(
                            "Risk Disclosure & Signals-Only Policy",
                            "Indian Securities-Law & SEBI Compliance Gate",
                            "Grievance & Complaint Channels",
                            "Privacy & Zero-Trust Data Policy"
                        ).forEach { title ->
                            Text(
                                text = title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.electricBlue,
                                modifier = Modifier.fillMaxWidth().clickable { showLegalDialog = title }.padding(vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onSignOut, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).height(48.dp).testTag("sign_out_button")) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Sign Out")
                        }
                        OutlinedButton(onClick = { showDeleteConfirm = true }, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).height(48.dp)) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, tint = ext.sell)
                            Spacer(Modifier.width(6.dp))
                            Text("Delete Account", color = ext.sell)
                        }
                    }
                    OutlinedButton(
                        onClick = onLogoutAllDevices,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_logout_all_devices_button")
                    ) {
                        Icon(Icons.Default.Shield, contentDescription = null, tint = ext.sell)
                        Spacer(Modifier.width(6.dp))
                        Text("Logout from All Devices", color = ext.sell)
                    }
                }
            }
        }
    }

    showLegalDialog?.let { title ->
        AlertDialog(
            onDismissRequest = { showLegalDialog = null },
            title = { Text(title) },
            text = {
                Text(
                    when (title) {
                        "Risk Disclosure & Signals-Only Policy" ->
                            "Investments in Indian securities (NSE/BSE) and F&O derivatives carry high market risk. Signalora AI is 100% free, provides analytical signals only with zero automatic broker order execution, never collects customer funds or trading credentials, never uses martingale/loss-recovery, and makes zero guaranteed return claims."
                        "Indian Securities-Law & SEBI Compliance Gate" ->
                            "Before enabling live actionable stock or index option recommendations—even in a completely free app—operators must obtain professional Indian securities-law advice to determine whether SEBI Research Analyst (RA) registration or another authorization is required, and connect licensed NSE/BSE market data. Signalora AI does not claim SEBI registration or approval unless genuinely obtained."
                        "Grievance & Complaint Channels" ->
                            "Compliance & Grievance Officer Email: compliance@signalora.ai (IST Support Hours: 09:00–18:00 IST, Mon–Fri).\n\nPublic Regulatory Grievance Portals (for general investor awareness where applicable): SEBI SCORES (https://scores.sebi.gov.in) and SMART ODR (https://smartodr.in). Note: Listing these channels does not imply SEBI registration unless explicitly verified in the Compliance Gate."
                        else ->
                            "Signalora AI authenticates via Google Sign-In and isolates watchlists, alerts, and immutable signal history per UID under zero-trust Firestore rules. Market data API keys are never embedded in the client APK."
                    }
                )
            },
            confirmButton = { TextButton(onClick = { showLegalDialog = null }) { Text("Close") } }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Account Record?") },
            text = { Text("This permanently deletes your Firestore user profile record and signs you out.") },
            confirmButton = {
                Button(onClick = {
                    showDeleteConfirm = false
                    viewModel.deleteAccount(onSignOut)
                }, colors = ButtonDefaults.buttonColors(containerColor = ext.sell)) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }
}

