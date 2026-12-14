package com.example.ui.screens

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.analysis.FiveMinuteSignal
import com.example.domain.analysis.FiveMinuteSignalAction
import com.example.domain.model.OptionContractType
import com.example.domain.model.Timeframe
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

enum class MasterScannerCategory(val label: String) {
    INDEX("Index"),
    STOCK("Stock"),
    EQUITY("Equity"),
    FNO("F&O"),
    CE("CE"),
    PE("PE"),
    BREAKOUT("Breakout"),
    VOLUME("Volume"),
    MOMENTUM("Momentum")
}

@Composable
fun MultiScannerCenterScreen(
    signals: List<FiveMinuteSignal>,
    onRunFiveMinuteScanNow: () -> Unit,
    onSimulatePaperTrade: (FiveMinuteSignal) -> Unit,
    onOpenDataStatus: () -> Unit,
    onBack: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf(MasterScannerCategory.INDEX) }
    var sortByScore by remember { mutableStateOf(true) }

    val filtered = remember(signals, selectedCategory, sortByScore) {
        val base = signals.filter { sig ->
            when (selectedCategory) {
                MasterScannerCategory.INDEX -> sig.instrument.isIndex
                MasterScannerCategory.STOCK -> !sig.instrument.isIndex
                MasterScannerCategory.EQUITY -> !sig.instrument.isIndex && !sig.instrument.segment.supportsOptions
                MasterScannerCategory.FNO -> sig.instrument.isFnoEligible || sig.instrument.segment.supportsOptions || sig.instrument.segment.supportsFutures
                MasterScannerCategory.CE -> sig.optionType == OptionContractType.CE
                MasterScannerCategory.PE -> sig.optionType == OptionContractType.PE
                MasterScannerCategory.BREAKOUT -> sig.indicatorSnapshot.breakoutDetected || sig.indicatorSnapshot.breakdownDetected
                MasterScannerCategory.VOLUME -> sig.indicatorSnapshot.volumeBreakout == true || (sig.indicatorSnapshot.relativeVolume ?: 0.0) >= 1.2
                MasterScannerCategory.MOMENTUM -> (sig.indicatorSnapshot.rsi14 ?: 50.0).let { it >= 58.0 || it <= 42.0 }
            }
        }
        if (sortByScore) base.sortedByDescending { it.ruleConfirmationScore }
        else base.sortedBy { it.instrument.symbol }
    }

    val ext = com.example.ui.theme.LocalSignaloraColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("multi_scanner_center_screen"),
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
                    Text("AI 9-Engine Market Scanner", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                    Text("Scans ONLY validated Manual, CSV, Historical, or Verified Live Data", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.testTag("scanner_center_back_btn")) { Text("Back") }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MasterScannerCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) },
                        modifier = Modifier.testTag("scanner_cat_${cat.name.lowercase()}")
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onRunFiveMinuteScanNow,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalIndigo, contentColor = PureWhite)
                ) {
                    Text("Run 5-Min Scan")
                }
                OutlinedButton(
                    onClick = { sortByScore = !sortByScore },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (sortByScore) "Sort: Score" else "Sort: Symbol")
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("No validated signals matched '${selectedCategory.label}' scanner.", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    Text(
                        "Free Mode never fabricates fake scan hits. Import an OHLCV CSV or Manual Snapshot in Data Status, or activate a verified Real-Time Provider in Owner Control Centre.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(onClick = onOpenDataStatus) { Text("Open Data Status & CSV Importer") }
                }
            }
        } else {
            items(filtered, key = { it.deduplicationKey }) { sig ->
                FiveMinuteSignalCardView(sig = sig, onSimulatePaperTrade = onSimulatePaperTrade)
            }
        }
    }
}

@Composable
fun IndexAndStockFnoHubScreen(
    isIndexMode: Boolean,
    signals: List<FiveMinuteSignal>,
    onSelectTimeframe: (Timeframe) -> Unit,
    selectedTimeframe: Timeframe,
    onRunFiveMinuteScanNow: () -> Unit,
    onSimulatePaperTrade: (FiveMinuteSignal) -> Unit,
    onOpenOptionChain: (String) -> Unit,
    onOpenDataStatus: () -> Unit,
    onBack: () -> Unit
) {
    val indices = listOf("NIFTY50", "BANKNIFTY", "FINNIFTY", "MIDCPNIFTY")
    val timeframes = listOf(Timeframe.M5, Timeframe.M15, Timeframe.M30, Timeframe.H1, Timeframe.DAILY)
    var selectedIndex by remember { mutableStateOf("NIFTY50") }
    var stockFilter by remember { mutableStateOf("ALL") }

    val relevant = remember(signals, isIndexMode, selectedIndex, stockFilter) {
        signals.filter { sig ->
            if (isIndexMode) {
                sig.instrument.symbol.equals(selectedIndex, ignoreCase = true) || sig.instrument.isIndex
            } else {
                !sig.instrument.isIndex && when (stockFilter) {
                    "BULLISH" -> sig.action == FiveMinuteSignalAction.BUY || sig.action == FiveMinuteSignalAction.STRONG_BUY
                    "BEARISH" -> sig.action == FiveMinuteSignalAction.SELL || sig.action == FiveMinuteSignalAction.STRONG_SELL
                    "VOLUME" -> (sig.indicatorSnapshot.relativeVolume ?: 0.0) >= 1.2
                    "BREAKOUT" -> sig.indicatorSnapshot.breakoutDetected || sig.indicatorSnapshot.breakdownDetected
                    else -> true
                }
            }
        }
    }

    val ext = com.example.ui.theme.LocalSignaloraColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag(if (isIndexMode) "index_fno_hub_screen" else "stock_fno_hub_screen"),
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
                    Text(
                        text = if (isIndexMode) "Index F&O Intelligence" else "Stock F&O Scanner",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isIndexMode) "NIFTY 50 • BANKNIFTY • FINNIFTY • MIDCPNIFTY (5m Default)"
                        else "NSE Stock F&O Setups • Bullish/Bearish/Volume/Breakout",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = onBack) { Text("Back") }
            }
        }

        if (isIndexMode) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    indices.forEach { idx ->
                        FilterChip(
                            selected = selectedIndex == idx,
                            onClick = { selectedIndex = idx },
                            label = { Text(idx) }
                        )
                    }
                }
            }
        } else {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("ALL", "BULLISH", "BEARISH", "VOLUME", "BREAKOUT").forEach { f ->
                        FilterChip(
                            selected = stockFilter == f,
                            onClick = { stockFilter = f },
                            label = { Text(f) }
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                timeframes.forEach { tf ->
                    FilterChip(
                        selected = selectedTimeframe == tf,
                        onClick = { onSelectTimeframe(tf) },
                        label = { Text(tf.label) }
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onRunFiveMinuteScanNow,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalIndigo, contentColor = PureWhite)
                ) {
                    Text("Evaluate ${selectedTimeframe.label} Signals")
                }
                OutlinedButton(
                    onClick = { onOpenOptionChain(selectedIndex) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Option Chain")
                }
            }
        }

        if (relevant.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("WAIT — No validated F&O candles loaded for this view.", color = WarningAmber, fontWeight = FontWeight.Bold)
                    Text(
                        "Import 5-minute OHLCV CSV + Option Chain CSV in Data Status to run deterministic CE/PE/WAIT evaluation (option signals always use actual contract LTP, never underlying spot).",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(onClick = onOpenDataStatus) { Text("Import CSV / Manual Data") }
                }
            }
        } else {
            items(relevant, key = { it.deduplicationKey }) { sig ->
                FiveMinuteSignalCardView(sig = sig, onSimulatePaperTrade = onSimulatePaperTrade)
            }
        }
    }
}

@Composable
fun FiveMinuteSignalCardView(
    sig: FiveMinuteSignal,
    onSimulatePaperTrade: (FiveMinuteSignal) -> Unit
) {
    val accent = when (sig.action) {
        FiveMinuteSignalAction.STRONG_BUY, FiveMinuteSignalAction.BUY -> BuyGreen
        FiveMinuteSignalAction.STRONG_SELL, FiveMinuteSignalAction.SELL -> SellRed
        FiveMinuteSignalAction.WAIT -> WarningAmber
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = buildString {
                    append("${sig.action.label} • ${sig.instrument.symbol}")
                    if (sig.strikePrice != null && sig.optionType != OptionContractType.NONE) {
                        append(" ${sig.strikePrice.toInt()} ${sig.optionType.label}")
                    }
                },
                style = MaterialTheme.typography.titleSmall,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${sig.ruleConfirmationScore}/100 (${sig.lifecycle.label})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = "${sig.segmentLabel} • ${sig.timeframe.label} • ${sig.dataQualityStatus.label} • ${sig.candleTimestampIst}",
            style = MaterialTheme.typography.labelSmall,
            color = ElectricBlue
        )
        if (sig.entryPrice != null) {
            Text(
                text = "Entry: ${sig.entryPrice} | SL: ${sig.stopLoss} | T1: ${sig.target1} | T2: ${sig.target2} | T3: ${sig.target3} | R:R ${sig.riskRewardRatio}:1",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "100-Pt Breakdown: Trend ${sig.scoreComponents.trendPoints}/25 • Mom ${sig.scoreComponents.momentumPoints}/20 • Vol ${sig.scoreComponents.volumePoints}/15 • PA ${sig.scoreComponents.priceActionPoints}/15 • Volat ${sig.scoreComponents.volatilityPoints}/10 • R:R ${sig.scoreComponents.riskRewardPoints}/15",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = sig.waitOrRejectionReason ?: sig.explanation,
            style = MaterialTheme.typography.bodySmall,
            color = if (sig.action == FiveMinuteSignalAction.WAIT) WarningAmber else MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = sig.scoreDisclaimer,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (sig.action != FiveMinuteSignalAction.WAIT && sig.entryPrice != null) {
            OutlinedButton(onClick = { onSimulatePaperTrade(sig) }) {
                Text("Simulate Paper Trade (Virtual)")
            }
        }
    }
}
