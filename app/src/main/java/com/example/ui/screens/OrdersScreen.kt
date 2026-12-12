package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.ManualReviewedTradeRecord
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.ui.components.SignalBadge
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import com.example.ui.viewmodel.UiState
import java.util.Locale

@Composable
fun OrdersScreen(
    viewModel: SignaloraViewModel,
    onOpenSymbol: (String) -> Unit,
    onOpenPortfolio: () -> Unit = {}
) {
    val historyState by viewModel.signalHistoryState.collectAsStateWithLifecycle()
    val alerts by viewModel.alerts.collectAsStateWithLifecycle()
    val manualReviewed by viewModel.manualReviewedTrades.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    var selectedFilter by remember { mutableIntStateOf(0) }
    val filters = listOf("All Signals", "Reviewed Trades", "Active", "Closed", "Alerts & Exits")

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 880.dp).fillMaxSize()) {
            // Explicit No-Broker-Execution Notice
            Surface(
                color = ext.warningContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .border(1.dp, ext.warning.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .testTag("orders_no_broker_banner")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "TRADE REVIEW & PAPER LOGS ONLY",
                            style = MaterialTheme.typography.labelMedium,
                            color = ext.warning,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Paper Portfolio ›",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.electricBlue,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable(onClick = onOpenPortfolio)
                        )
                    }
                    Text(
                        text = "Signalora AI never places, routes, or simulates exchange-executed broker orders. Records separate Manual Reviewed Trades, Paper Signals, and Exit Alerts cleanly.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filters.size) { idx ->
                    FilterChip(
                        selected = selectedFilter == idx,
                        onClick = { selectedFilter = idx },
                        label = { Text(filters[idx]) }
                    )
                }
            }

            AnimatedContent(
                targetState = selectedFilter,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) },
                label = "orders_filter_transition"
            ) { filterIdx ->
                when (filterIdx) {
                    1 -> LazyColumn(
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                    if (manualReviewed.isEmpty()) {
                        item {
                            Text(
                                text = "No reviewed manual trades logged yet. Tap 'Review Trade' on an opportunity to log your decision or manual entry/exit price.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        items(manualReviewed, key = { it.id }) { rec ->
                            ManualReviewedTradeCard(rec = rec, onOpenSymbol = { onOpenSymbol(rec.symbol) })
                        }
                    }
                }

                4 -> LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (alerts.isEmpty()) {
                        item {
                            Text(
                                text = "No exit alerts or price alerts logged yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    } else {
                        items(alerts, key = { it.id }) { al ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                                    .clickable { onOpenSymbol(al.symbol) }
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("${al.symbol} (${al.exchange}) • ${al.alertType}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(al.message, style = MaterialTheme.typography.bodySmall)
                                    Text("IST: ${al.triggeredAtIst}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                else -> {
                    when (val state = historyState) {
                        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        is UiState.Error -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                            Text(state.message, color = MaterialTheme.colorScheme.error)
                        }
                        is UiState.Success -> {
                            val filtered = remember(state.data, selectedFilter) {
                                when (selectedFilter) {
                                    2 -> state.data.filter { !it.statusEnum().isTerminal() }
                                    3 -> state.data.filter { it.statusEnum().isTerminal() }
                                    else -> state.data
                                }
                            }
                            if (filtered.isEmpty()) {
                                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "No paper-tracking or signal activity in this category yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(filtered, key = { it.id }) { rec ->
                                        OrderSignalActivityCard(
                                            rec = rec,
                                            onOpenSymbol = { onOpenSymbol(rec.symbol) },
                                            onUpdateStatus = { st -> viewModel.updateSignalStatus(rec.id, st) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun ManualReviewedTradeCard(
    rec: ManualReviewedTradeRecord,
    onOpenSymbol: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenSymbol)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${rec.actionLabel} • ${rec.tradingSymbol}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Evidence ${rec.evidenceScore}/100", style = SignaloraMonoSmall, color = ext.electricBlue)
            }
            Text(
                text = "Planned Entry ₹${rec.plannedEntry} | SL ₹${rec.plannedStopLoss} | T1 ₹${rec.plannedTarget1}",
                style = SignaloraMonoSmall
            )
            if (rec.actualManualEntryPrice != null || rec.actualManualExitPrice != null || rec.actualQuantity != null) {
                Text(
                    text = "Manual Log — Entry: ${rec.actualManualEntryPrice?.let { "₹$it" } ?: "—"} | Exit: ${rec.actualManualExitPrice?.let { "₹$it" } ?: "—"} | Qty: ${rec.actualQuantity ?: "—"}",
                    style = SignaloraMonoSmall,
                    color = ext.buy
                )
            }
            Text("Reviewed IST: ${rec.reviewedAtIst} • ${rec.notes}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OrderSignalActivityCard(
    rec: SignalRecordDoc,
    onOpenSymbol: () -> Unit,
    onUpdateStatus: (SignalStatus) -> Unit
) {
    val ext = LocalSignaloraColors.current
    val st = rec.statusEnum()
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenSymbol)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${rec.symbol} (${rec.exchange}) • ${rec.timeframe}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("${rec.trackingModeEnum().label} • ${st.label}", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
                }
                SignalBadge(rec.signalTypeEnum())
            }
            Text("Entry ₹${rec.entryLow}–${rec.entryHigh} | SL ₹${rec.stopLoss} | T1 ₹${rec.target1} | T2 ₹${rec.target2} | T3 ₹${rec.target3}", style = SignaloraMonoSmall)
            Text("Generated IST: ${rec.generatedAtIst} | Valid Until: ${rec.expiresAtIst}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            rec.outcomePrice?.let { op ->
                Text(
                    text = "Outcome: ₹${String.format(Locale.US, "%.2f", op)} (${rec.outcomeTimestampIst ?: ""}) ${rec.exitReason ?: ""}",
                    style = SignaloraMonoSmall,
                    color = if (st.isSuccessOutcome()) ext.buy else ext.sell
                )
            }
            if (!st.isTerminal()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onUpdateStatus(SignalStatus.TARGET_3_HIT) }) {
                        Icon(Icons.Default.Check, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Target Hit")
                    }
                    OutlinedButton(onClick = { onUpdateStatus(SignalStatus.STOP_LOSS_HIT) }) {
                        Text("SL Hit", color = ext.sell)
                    }
                    OutlinedButton(onClick = { onUpdateStatus(SignalStatus.EXPIRED) }) {
                        Text("Expired")
                    }
                }
            }
        }
    }
}
