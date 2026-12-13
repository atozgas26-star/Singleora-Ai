package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.model.MarketQuote
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalType
import com.example.ui.components.SignalBadge
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.SignaloraMonoLarge
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import com.example.ui.viewmodel.UiState
import com.example.ui.components.TerminalAmbientBackground
import java.util.Locale

@Composable
fun PortfolioScreen(
    viewModel: SignaloraViewModel,
    onOpenSymbol: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val historyState by viewModel.signalHistoryState.collectAsStateWithLifecycle()
    val quotes by viewModel.marketQuotes.collectAsStateWithLifecycle()
    val dailyRisk by viewModel.dailyRiskStatus.collectAsStateWithLifecycle()
    val trackingFilter by viewModel.selectedTrackingModeFilter.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    val records = (historyState as? UiState.Success)?.data.orEmpty()
    val quoteMap = remember(quotes) { quotes.associateBy { it.instrument.symbol } }
    val activeRecords = remember(records) { records.filter { !it.statusEnum().isTerminal() } }
    val closedRecords = remember(records) { records.filter { it.statusEnum().isTerminal() } }

    val summary = remember(activeRecords, closedRecords, quoteMap) {
        computePaperPortfolioSummary(activeRecords, closedRecords, quoteMap)
    }

    val holdingsList = remember(records) {
        records.filter {
            it.segment.contains("Delivery", ignoreCase = true) ||
                (!it.statusEnum().isTerminal() && it.optionType == "NONE" && it.timeframe in listOf("1D", "1W"))
        }
    }
    val positionsList = remember(records) {
        records.filter {
            !it.segment.contains("Delivery", ignoreCase = true) ||
                it.optionType != "NONE" ||
                it.timeframe !in listOf("1D", "1W")
        }
    }

    TerminalAmbientBackground(contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 880.dp).fillMaxSize()) {
            // Paper-Tracking Portfolio Summary Header
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .border(1.2.dp, ext.royalIndigo.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .testTag("portfolio_summary_card")
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Brush.horizontalGradient(listOf(ext.royalIndigo, ext.electricBlue)))
                    )
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("PAPER-TRACKING PORTFOLIO", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                        Surface(color = ext.warningContainer, shape = RoundedCornerShape(6.dp)) {
                            Text("NO BROKER LINK", style = MaterialTheme.typography.labelSmall, color = ext.warning, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        PortfolioMetricBlock(
                            label = "Invested (Paper)",
                            value = "₹${fmtComma(summary.investedValue)}",
                            modifier = Modifier.weight(1f)
                        )
                        PortfolioMetricBlock(
                            label = "Current Value",
                            value = "₹${fmtComma(summary.currentValue)}",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        PortfolioMetricBlock(
                            label = "Unrealized P&L",
                            value = fmtSignedInr(summary.unrealizedPnl),
                            valueColor = if (summary.unrealizedPnl >= 0) ext.buy else ext.sell,
                            modifier = Modifier.weight(1f)
                        )
                        PortfolioMetricBlock(
                            label = "Realized P&L",
                            value = fmtSignedInr(summary.realizedPnl),
                            valueColor = if (summary.realizedPnl >= 0) ext.buy else ext.sell,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    val progress = (dailyRisk.usedDailyRiskPct / dailyRisk.maxDailyRiskPct.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = if (dailyRisk.isDailyCapReached) ext.sell else ext.buy
                    )
                    Text(
                        text = if (summary.unpricedOpenCount > 0) {
                            "${summary.unpricedOpenCount} open signal(s) awaiting live/delayed quote (excluded from unrealized P&L) • Signals-only paper analytics."
                        } else {
                            "Paper-tracking analytics only — derived from signal records & live/delayed quotes without broker execution."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (summary.unpricedOpenCount > 0) ext.warning else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                }
            }

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Holdings (${holdingsList.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Positions (${positionsList.size})") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Performance") })
            }

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) },
                label = "portfolio_tab_transition"
            ) { tabIdx ->
                when (tabIdx) {
                    0 -> PortfolioRecordsList(
                        records = holdingsList,
                        quoteMap = quoteMap,
                        emptyText = "No paper-tracked delivery/swing holdings recorded yet. Save signals from Charts or Research to track them here.",
                        onOpenSymbol = onOpenSymbol
                    )
                    1 -> PortfolioRecordsList(
                        records = positionsList,
                        quoteMap = quoteMap,
                        emptyText = "No paper-tracked intraday or F&O positions recorded yet.",
                        onOpenSymbol = onOpenSymbol
                    )
                    else -> PerformanceTab(
                        viewModel = viewModel,
                        records = records,
                        selectedMode = trackingFilter
                    )
                }
            }
        }
    }
}

@Composable
private fun PortfolioMetricBlock(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = SignaloraMonoLarge, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
private fun PortfolioRecordsList(
    records: List<SignalRecordDoc>,
    quoteMap: Map<String, MarketQuote>,
    emptyText: String,
    onOpenSymbol: (String) -> Unit
) {
    val ext = LocalSignaloraColors.current
    if (records.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(emptyText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(records, key = { it.id }) { rec ->
            val entryMid = (rec.entryLow + rec.entryHigh) / 2.0
            val ltp = quoteMap[rec.symbol]?.lastPrice
            val isSell = rec.signalTypeEnum() in setOf(SignalType.SELL, SignalType.STRONG_SELL)
            val status = rec.statusEnum()
            val pnl = when {
                status.isTerminal() && rec.outcomePrice != null -> if (isSell) entryMid - rec.outcomePrice else rec.outcomePrice - entryMid
                ltp != null -> if (isSell) entryMid - ltp else ltp - entryMid
                else -> null
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                    .clickable { onOpenSymbol(rec.symbol) }
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${rec.symbol} (${rec.exchange})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("${rec.segment} • ${rec.timeframe} • ${status.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SignalBadge(rec.signalTypeEnum())
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Entry ₹${fmt2(entryMid)}", style = SignaloraMonoSmall)
                        Text("LTP ${ltp?.let { "₹${fmt2(it)}" } ?: "N/A"}", style = SignaloraMonoSmall)
                        Text(
                            text = pnl?.let { "P&L ${fmtSignedInr(it)}" } ?: "P&L —",
                            style = SignaloraMonoSmall,
                            color = if ((pnl ?: 0.0) >= 0) ext.buy else ext.sell,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text("SL ₹${fmt2(rec.stopLoss)} • T1 ₹${fmt2(rec.target1)} • Generated: ${rec.generatedAtIst}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private data class PaperPortfolioSummary(
    val investedValue: Double,
    val currentValue: Double,
    val unrealizedPnl: Double,
    val realizedPnl: Double,
    val unpricedOpenCount: Int = 0
)

private fun computePaperPortfolioSummary(
    active: List<SignalRecordDoc>,
    closed: List<SignalRecordDoc>,
    quoteMap: Map<String, MarketQuote>
): PaperPortfolioSummary {
    var invested = 0.0
    var current = 0.0
    var unpricedOpen = 0
    for (rec in active) {
        val entryMid = (rec.entryLow + rec.entryHigh) / 2.0
        val ltp = quoteMap[rec.symbol]?.lastPrice
        if (ltp == null) {
            unpricedOpen += 1
            continue
        }
        val isSell = rec.signalTypeEnum() in setOf(SignalType.SELL, SignalType.STRONG_SELL)
        invested += entryMid
        current += if (isSell) entryMid + (entryMid - ltp) else ltp
    }
    val unrealized = current - invested

    var realized = 0.0
    for (rec in closed) {
        val entryMid = (rec.entryLow + rec.entryHigh) / 2.0
        val exitPx = rec.outcomePrice ?: when (rec.statusEnum()) {
            com.example.domain.model.SignalStatus.TARGET_1_HIT -> rec.target1
            com.example.domain.model.SignalStatus.TARGET_2_HIT -> rec.target2
            com.example.domain.model.SignalStatus.TARGET_3_HIT,
            com.example.domain.model.SignalStatus.TARGET_ACHIEVED -> rec.target3
            com.example.domain.model.SignalStatus.STOP_LOSS_HIT -> rec.stopLoss
            else -> continue
        }
        val isSell = rec.signalTypeEnum() in setOf(SignalType.SELL, SignalType.STRONG_SELL)
        realized += if (isSell) entryMid - exitPx else exitPx - entryMid
    }
    return PaperPortfolioSummary(invested, current, unrealized, realized, unpricedOpen)
}

private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
private fun fmtComma(v: Double): String = String.format(Locale.US, "%,.2f", v)
private fun fmtSignedInr(v: Double): String = "${if (v >= 0) "+" else "-"}₹${String.format(Locale.US, "%,.2f", kotlin.math.abs(v))}"
