package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.domain.model.AdminRoleDoc
import com.example.domain.model.AuditLogDoc
import com.example.domain.model.DetectedSignalError
import com.example.domain.model.ErrorLogDoc
import com.example.domain.model.FeedHealthLogEntry
import com.example.domain.model.RbacTier
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.validation.ConfigHistoryEntry
import com.example.ui.components.InstitutionalSectionCard
import com.example.ui.components.InstitutionalStatusBadge
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoSmall

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminUsersRbacTab(
    rbacTier: RbacTier,
    admins: List<AdminRoleDoc>,
    users: List<UserProfile>,
    onUpsertAdmin: (uid: String, email: String, name: String, role: String, status: String) -> Unit,
    onUpdateUserRole: (uid: String, role: String) -> Unit
) {
    val ext = LocalSignaloraColors.current
    val canManageRoles = rbacTier.canManageAdminsAndSystemConfig
    var newAdminUid by remember { mutableStateOf("") }
    var newAdminEmail by remember { mutableStateOf("") }
    var newAdminName by remember { mutableStateOf("") }
    var newAdminRole by remember { mutableStateOf("ADMIN") }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            InstitutionalSectionCard(
                title = "STAFF & ADMIN ROLE ASSIGNMENT",
                subtitle = "Owner-only UID RBAC management (zero anonymous access)"
            ) {
                OutlinedTextField(
                    value = newAdminUid,
                    onValueChange = { newAdminUid = it },
                    enabled = canManageRoles,
                    label = { Text("Target User UID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newAdminEmail,
                    onValueChange = { newAdminEmail = it },
                    enabled = canManageRoles,
                    label = { Text("User Email") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newAdminName,
                    onValueChange = { newAdminName = it },
                    enabled = canManageRoles,
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("STAFF", "ADMIN", "SUPER_ADMIN").forEach { r ->
                        FilterChip(
                            selected = newAdminRole == r,
                            enabled = canManageRoles,
                            onClick = { newAdminRole = r },
                            label = { Text(r) }
                        )
                    }
                }
                Button(
                    onClick = {
                        if (newAdminUid.isNotBlank() && newAdminEmail.isNotBlank()) {
                            onUpsertAdmin(
                                newAdminUid.trim(),
                                newAdminEmail.trim(),
                                newAdminName.ifBlank { "Ops Member" },
                                newAdminRole,
                                "ACTIVE"
                            )
                        }
                    },
                    enabled = canManageRoles,
                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                    modifier = Modifier.fillMaxWidth().testTag("assign_admin_role_button")
                ) {
                    Text("Assign Active Role")
                }
            }
        }

        itemsIndexed(admins, key = { idx, adm -> "adm_${idx}_${adm.id.ifBlank { adm.uid }}" }) { _, adm ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${adm.displayName} (${adm.role})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("${adm.email} • ${adm.status}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(
                        enabled = canManageRoles,
                        onClick = {
                            val nextStatus = if (adm.status == "ACTIVE") "DISABLED" else "ACTIVE"
                            onUpsertAdmin(adm.uid, adm.email, adm.displayName, adm.role, nextStatus)
                        }
                    ) { Text(if (adm.status == "ACTIVE") "Disable" else "Enable") }
                }
            }
        }

        item {
            Text(
                text = "REGISTERED USERS — FREE EQUAL ACCESS (${users.size})",
                style = MaterialTheme.typography.labelMedium,
                color = ext.electricBlue,
                fontWeight = FontWeight.Bold
            )
        }
        itemsIndexed(users, key = { idx, u -> "usr_${idx}_${u.id.ifBlank { u.userId }}" }) { _, u ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${u.displayName} • ${u.role}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("${u.email} • FREE ACCESS", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (u.roleEnum() == UserRole.FREE_USER) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                enabled = canManageRoles,
                                onClick = { onUpdateUserRole(u.userId, UserRole.STAFF.name) }
                            ) { Text("Staff") }
                            OutlinedButton(
                                enabled = canManageRoles,
                                onClick = { onUpdateUserRole(u.userId, UserRole.ADMIN.name) }
                            ) { Text("Admin") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminAuditAndHistoryTab(
    configHistory: List<ConfigHistoryEntry>,
    auditLogs: List<AuditLogDoc>
) {
    val ext = LocalSignaloraColors.current
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(
                text = "CONFIGURATION CHANGE HISTORY (${configHistory.size})",
                style = MaterialTheme.typography.labelMedium,
                color = ext.electricBlue,
                fontWeight = FontWeight.Bold
            )
        }
        if (configHistory.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                ) {
                    Text("No configuration edits logged yet.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp))
                }
            }
        } else {
            itemsIndexed(configHistory, key = { idx, entry -> "cfg_${idx}_${entry.id}" }) { _, entry ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${entry.section} • ${entry.timestampIst}", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                        Text(entry.summary, style = MaterialTheme.typography.bodySmall)
                        Text("Actor: ${entry.actorEmail}", style = SignaloraMonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            Text(
                text = "FIRESTORE AUDIT TRAIL (${auditLogs.size})",
                style = MaterialTheme.typography.labelMedium,
                color = ext.royalIndigo,
                fontWeight = FontWeight.Bold
            )
        }
        itemsIndexed(auditLogs, key = { idx, log -> "aud_${idx}_${log.id}" }) { _, log ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("[${log.category}] ${log.action}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("${log.actorEmail} -> ${log.targetPath}", style = SignaloraMonoSmall)
                    Text(log.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun AdminFeedErrorsTab(
    localErrors: List<DetectedSignalError>,
    errorLogs: List<ErrorLogDoc>,
    feedHealthLogs: List<FeedHealthLogEntry>
) {
    val ext = LocalSignaloraColors.current
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (feedHealthLogs.isNotEmpty()) {
            item {
                Text(
                    text = "FEED & STALENESS TRANSITION LOGS (${feedHealthLogs.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.electricBlue,
                    fontWeight = FontWeight.Bold
                )
            }
            itemsIndexed(feedHealthLogs.take(20), key = { idx, log -> "fh_${idx}_${log.id}" }) { _, log ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(log.providerName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            InstitutionalStatusBadge(feedStatus = log.status)
                        }
                        Text(log.message, style = MaterialTheme.typography.bodySmall)
                        Text("IST: ${log.timestampIst}", style = SignaloraMonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (localErrors.isNotEmpty()) {
            item {
                Text(
                    text = "LIVE GUARDIAN REJECTIONS (${localErrors.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.warning,
                    fontWeight = FontWeight.Bold
                )
            }
            itemsIndexed(localErrors, key = { idx, err -> "loc_${idx}_${err.symbol}_${err.code.code}" }) { _, err ->
                Surface(color = ext.sellContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("[${err.severity}] ${err.symbol} • ${err.code.code}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ext.sell)
                        Text(err.message, style = MaterialTheme.typography.bodySmall)
                        Text("IST: ${err.timestampIst}", style = SignaloraMonoSmall)
                    }
                }
            }
        }

        item {
            Text(
                text = "IMMUTABLE OWNER ERROR LOGS (${errorLogs.size})",
                style = MaterialTheme.typography.labelMedium,
                color = ext.electricBlue,
                fontWeight = FontWeight.Bold
            )
        }
        if (errorLogs.isEmpty() && localErrors.isEmpty() && feedHealthLogs.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                ) {
                    Text("No pre-publish errors or provider failures recorded yet.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp))
                }
            }
        } else {
            itemsIndexed(errorLogs, key = { idx, log -> "err_${idx}_${log.id}" }) { _, log ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                ) {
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
