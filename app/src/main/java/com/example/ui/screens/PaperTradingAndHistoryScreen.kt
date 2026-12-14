package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.analysis.FiveMinuteSignal
import com.example.domain.analysis.PaperPortfolioSummary
import com.example.domain.analysis.PaperTradeRecord
import com.example.domain.analysis.PaperTradeStatus
import com.example.domain.analysis.SignalCsvExporter
import com.example.domain.analysis.SignalHistoryFilter
import com.example.ui.theme.BuyGreen
import com.example.ui.theme.CharcoalBg
import com.example.ui.theme.CharcoalBorder
import com.example.ui.theme.CharcoalSurfaceElevated
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HoldGrey
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalIndigo
import com.example.ui.theme.SellRed
import com.example.ui.theme.WarningAmber

@Composable
fun PaperTradingScreen(
    summary: PaperPortfolioSummary,
    trades: List<PaperTradeRecord>,
    onClosePaperTrade: (tradeId: String, exitPrice: Double) -> Unit,
    onBack: () -> Unit
) {
    val ext = com.example.ui.theme.LocalSignaloraColors.current
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("paper_trading_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Paper Trading (Simulated)", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                    Text("Virtual Balance Only • Zero Real Broker Execution", style = MaterialTheme.typography.bodySmall, color = WarningAmber)
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.testTag("paper_back_btn")) { Text("Back") }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, WarningAmber.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(summary.modeBanner, style = MaterialTheme.typography.labelSmall, color = WarningAmber, fontWeight = FontWeight.Bold)
                Text("Virtual Balance: ₹${"%,.2f".format(summary.currentVirtualBalanceInr)}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Text(
                    "Open Virtual P&L: ₹${"%,.2f".format(summary.openUnrealizedPnlInr)} | Closed Virtual P&L: ₹${"%,.2f".format(summary.closedRealizedPnlInr)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (summary.closedRealizedPnlInr + summary.openUnrealizedPnlInr >= 0) BuyGreen else SellRed
                )
                Text(
                    "Win Rate: ${summary.winRatePct}% (${summary.wins}W/${summary.losses}L) • Avg R:R ${summary.averageRiskReward}:1 • Max DD ${summary.maxDrawdownPct}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = ElectricBlue
                )
            }
        }

        if (summary.dailyStats.isNotEmpty() || summary.weeklyStats.isNotEmpty() || summary.monthlyStats.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Daily / Weekly / Monthly Simulated Stats", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    summary.dailyStats.take(3).forEach {
                        Text("Daily ${it.periodLabel}: ${it.closedTrades} trades | Win ${it.winRatePct}% | P&L ₹${it.netPnlInr}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                    summary.weeklyStats.take(2).forEach {
                        Text("Weekly ${it.periodLabel}: ${it.closedTrades} trades | Win ${it.winRatePct}% | P&L ₹${it.netPnlInr}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                    summary.monthlyStats.take(2).forEach {
                        Text("Monthly ${it.periodLabel}: ${it.closedTrades} trades | Win ${it.winRatePct}% | P&L ₹${it.netPnlInr}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        if (trades.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        .padding(16.dp)
                ) {
                    Text("No simulated paper trades yet.", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Generate a validated BUY/SELL signal in Signal Centre or Data Status, then tap 'Simulate Paper Trade' to track virtual P&L here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(trades, key = { it.id }) { trade ->
                val pnlColor = if (trade.unrealizedOrRealizedPnlInr >= 0) BuyGreen else SellRed
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${trade.direction} ${trade.symbol} (Qty ${trade.quantity})", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        Text(trade.status.label, color = WarningAmber, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("Entry ₹${trade.entryPrice} • SL ₹${trade.stopLoss} • T1 ₹${trade.target1} • T2 ₹${trade.target2}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Text("Simulated P&L: ₹${trade.unrealizedOrRealizedPnlInr} (${trade.realizedR}R)", color = pnlColor, fontWeight = FontWeight.SemiBold)
                    if (trade.status == PaperTradeStatus.OPEN) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onClosePaperTrade(trade.id, trade.target1) }) {
                                Text("Sim Close @ T1")
                            }
                            OutlinedButton(onClick = { onClosePaperTrade(trade.id, trade.stopLoss) }) {
                                Text("Sim Close @ SL")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SignalHistoryCenterScreen(
    historySignals: List<FiveMinuteSignal>,
    onSimulatePaperTrade: (FiveMinuteSignal) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var symbolQuery by remember { mutableStateOf("") }
    var directionFilter by remember { mutableStateOf("ALL") }
    var timeframeFilter by remember { mutableStateOf("ALL") }
    var dateFilter by remember { mutableStateOf("") }
    var exportFeedback by remember { mutableStateOf<String?>(null) }

    val filtered = remember(historySignals, symbolQuery, directionFilter, timeframeFilter, dateFilter) {
        SignalCsvExporter.filterHistory(
            signals = historySignals,
            filter = SignalHistoryFilter(
                symbolQuery = symbolQuery,
                directionFilter = directionFilter,
                timeframeFilter = timeframeFilter,
                dateKeyFilter = dateFilter
            )
        )
    }

    val ext = com.example.ui.theme.LocalSignaloraColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("signal_history_center_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Permanent Signal History", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                    Text("Deduplicated • Filterable • RFC-4180 CSV Export", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.testTag("history_back_btn")) { Text("Back") }
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = symbolQuery, onValueChange = { symbolQuery = it }, label = { Text("Instrument") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dateFilter, onValueChange = { dateFilter = it }, label = { Text("Date (yyyy-MM-dd)") }, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("ALL", "STRONG BUY", "BUY", "SELL", "WAIT").forEach { dir ->
                        FilterChip(
                            selected = directionFilter == dir,
                            onClick = { directionFilter = dir },
                            label = { Text(dir, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("ALL", "5m", "15m", "30m", "1h", "1D").forEach { tf ->
                        FilterChip(
                            selected = timeframeFilter == tf,
                            onClick = { timeframeFilter = tf },
                            label = { Text(tf, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                Button(
                    onClick = {
                        val csv = SignalCsvExporter.exportToCsv(filtered)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_SUBJECT, "SIGNALORA AI Signal History CSV")
                            putExtra(Intent.EXTRA_TEXT, csv)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(shareIntent, "Export Signal History CSV"))
                        }
                        exportFeedback = "Prepared CSV export for ${filtered.size} deduplicated signal record(s)."
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_signal_history_csv_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalIndigo)
                ) {
                    Text("Export Filtered History to CSV (${filtered.size})")
                }
                exportFeedback?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = BuyGreen)
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Text(
                    "No matching 5-minute signal history records yet. Run analysis on validated Manual/CSV/Live data to populate permanent history.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(8.dp)
                )
            }
        } else {
            items(filtered, key = { it.deduplicationKey }) { sig ->
                val accent = when {
                    sig.action.name.contains("BUY") -> BuyGreen
                    sig.action.name.contains("SELL") -> SellRed
                    else -> WarningAmber
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${sig.action.label} ${sig.instrument.symbol} (${sig.timeframe.label})", color = accent, fontWeight = FontWeight.Bold)
                        Text("${sig.ruleConfirmationScore}/100 • ${sig.lifecycle.label}", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("Source: ${sig.dataSource} [${sig.dataQualityStatus.label}] • ${sig.generatedAtIst}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    if (sig.entryPrice != null) {
                        Text("Entry ${sig.entryPrice} | SL ${sig.stopLoss} | T1 ${sig.target1} | T2 ${sig.target2} | R:R ${sig.riskRewardRatio}:1", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { onSimulatePaperTrade(sig) }) {
                            Text("Simulate Paper Trade (Virtual)")
                        }
                    } else {
                        Text(sig.waitOrRejectionReason ?: sig.explanation, color = WarningAmber, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
