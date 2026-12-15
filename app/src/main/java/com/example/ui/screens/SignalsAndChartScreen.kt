package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.analysis.AutomaticExitUpdate
import com.example.domain.analysis.CategoryPerformanceStats
import com.example.domain.model.ExplanationLayer
import com.example.domain.model.PublishedSignalDoc
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.domain.model.Timeframe
import com.example.domain.model.TrackingMode
import com.example.domain.model.TradingSignal
import com.example.domain.model.TwelvePointOptionExplanation
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.FinancialCandlestickChart
import com.example.ui.components.MacdHistogramChart
import com.example.ui.components.RsiOscillatorChart
import com.example.ui.components.SignalBadge
import com.example.ui.components.TerminalAmbientBackground
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoLarge
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import com.example.ui.viewmodel.UiState
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SignalsAndChartScreen(
    viewModel: SignaloraViewModel,
    initialTab: Int = 0
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val selectedSymbol by viewModel.selectedSymbol.collectAsStateWithLifecycle()
    val selectedTimeframe by viewModel.selectedTimeframe.collectAsStateWithLifecycle()
    val detailQuote by viewModel.detailQuote.collectAsStateWithLifecycle()
    val detailIndicators by viewModel.detailIndicators.collectAsStateWithLifecycle()
    val generatedSignal by viewModel.generatedSignal.collectAsStateWithLifecycle()
    val autoSignals by viewModel.autoStockSignals.collectAsStateWithLifecycle()
    val autoScanOutcome by viewModel.autoScanOutcome.collectAsStateWithLifecycle()
    val autoExits by viewModel.autoExitAlerts.collectAsStateWithLifecycle()
    val lastAutoScanIst by viewModel.lastAutoScanIst.collectAsStateWithLifecycle()
    val signalNotice by viewModel.signalStatusNotice.collectAsStateWithLifecycle()
    val aiExplanations by viewModel.aiSignalExplanations.collectAsStateWithLifecycle()
    val historyState by viewModel.signalHistoryState.collectAsStateWithLifecycle()
    val publishedSignals by viewModel.publishedSignals.collectAsStateWithLifecycle()
    val trackingFilter by viewModel.selectedTrackingModeFilter.collectAsStateWithLifecycle()
    val twelvePointExplanation by viewModel.twelvePointOptionExplanation.collectAsStateWithLifecycle()
    val isExplainingOptionAi by viewModel.isExplainingOptionAi.collectAsStateWithLifecycle()

    var showCandles by remember { mutableStateOf(true) }
    var showEma by remember { mutableStateOf(true) }
    var showEma20 by remember { mutableStateOf(true) }
    var showVwap by remember { mutableStateOf(true) }
    var showSupertrend by remember { mutableStateOf(true) }
    var showSr by remember { mutableStateOf(true) }
    var showRsiPanel by remember { mutableStateOf(true) }
    var showMacdPanel by remember { mutableStateOf(true) }

    val ext = LocalSignaloraColors.current

    TerminalAmbientBackground(contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 880.dp).fillMaxSize()) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Stock Chart & TA") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("History") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Performance") })
            }

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                label = "signals_tab_transition"
            ) { tabIdx ->
                when (tabIdx) {
                    0 -> LazyColumn(
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                    // Instrument Picker
                    item {
                        Text("INSTRUMENT CHART & MULTI-TIMEFRAME TA", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(IndianMarketCatalog.instruments, key = { it.symbol }) { inst ->
                                FilterChip(
                                    selected = selectedSymbol == inst.symbol,
                                    onClick = { viewModel.loadInstrumentDetail(inst.symbol, selectedTimeframe) },
                                    label = { Text("${inst.symbol} (${inst.exchange.name})") }
                                )
                            }
                        }
                    }

                    // Quote Header
                    item {
                        val q = detailQuote
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text(q?.instrument?.name ?: selectedSymbol, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text("${q?.instrument?.exchange?.name ?: "NSE"} • ${q?.instrument?.segment?.displayName ?: ""} • ${q?.exchangeTimestampIst ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (q != null) DataFreshnessChip(q.freshness)
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                                    Text(q?.lastPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "UNAVAILABLE", style = SignaloraMonoLarge, fontWeight = FontWeight.Bold)
                                    val chg = q?.changePercent
                                    Text(
                                        text = chg?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.2f", it)}%" } ?: "—",
                                        style = SignaloraMonoSmall,
                                        color = if ((chg ?: 0.0) >= 0) ext.buy else ext.sell,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (q != null) {
                                    Spacer(Modifier.height(6.dp))
                                    Text("O: ${fmtOpt(q.open)}  H: ${fmtOpt(q.high)}  L: ${fmtOpt(q.low)}  Prev: ${fmtOpt(q.previousClose)}  Vol: ${q.volume ?: "N/A"}", style = SignaloraMonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    // Timeframe Bar (1m..1W)
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(Timeframe.entries) { tf ->
                                FilterChip(selected = selectedTimeframe == tf, onClick = { viewModel.loadInstrumentDetail(selectedSymbol, tf) }, label = { Text(tf.label) })
                            }
                        }
                    }

                    // Chart Overlays + Candlestick/Line + Volume + Supertrend + EMA + VWAP + S1/R1
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = showCandles, onClick = { showCandles = !showCandles }, label = { Text(if (showCandles) "Candlestick" else "Line") })
                            FilterChip(selected = showEma, onClick = { showEma = !showEma }, label = { Text("EMA 9") })
                            FilterChip(selected = showEma20, onClick = { showEma20 = !showEma20 }, label = { Text("EMA 20") })
                            FilterChip(selected = showVwap, onClick = { showVwap = !showVwap }, label = { Text("VWAP") })
                            FilterChip(selected = showSupertrend, onClick = { showSupertrend = !showSupertrend }, label = { Text("Supertrend") })
                            FilterChip(selected = showSr, onClick = { showSr = !showSr }, label = { Text("S1/R1") })
                            FilterChip(selected = showRsiPanel, onClick = { showRsiPanel = !showRsiPanel }, label = { Text("RSI") })
                            FilterChip(selected = showMacdPanel, onClick = { showMacdPanel = !showMacdPanel }, label = { Text("MACD") })
                        }
                        Spacer(Modifier.height(6.dp))
                        val chartCandles = detailQuote?.candles.orEmpty()
                        FinancialCandlestickChart(
                            candles = chartCandles,
                            indicators = detailIndicators,
                            showCandles = showCandles,
                            showEmaOverlay = showEma,
                            showVwapOverlay = showVwap,
                            showSupportResistance = showSr,
                            showEma20Overlay = showEma20,
                            showSupertrendOverlay = showSupertrend
                        )
                        if (showRsiPanel && chartCandles.size >= 3) {
                            Spacer(Modifier.height(8.dp))
                            RsiOscillatorChart(candles = chartCandles)
                        }
                        if (showMacdPanel && chartCandles.size >= 3) {
                            Spacer(Modifier.height(8.dp))
                            MacdHistogramChart(candles = chartCandles)
                        }
                    }

                    // Technical Indicator Readout
                    detailIndicators?.let { ind ->
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("DETERMINISTIC TECHNICAL INDICATORS", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                                    Text("Trend: ${ind.trendSummary} | Supertrend: ${if (ind.supertrendBullish) "BUY" else "SELL"} (₹${fmt(ind.supertrendValue)})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text("RSI(14): ${fmt(ind.rsi14)} • MACD: ${fmt(ind.macdLine)} / Sig ${fmt(ind.macdSignal)} • ADX(14): ${fmt(ind.adx14)}", style = SignaloraMonoSmall)
                                    Text("EMA9: ${fmt(ind.ema9)} • EMA20: ${fmt(ind.ema20)} • EMA50: ${fmt(ind.ema50)} • EMA200: ${fmt(ind.ema200)}", style = SignaloraMonoSmall)
                                    Text("VWAP: ${fmt(ind.vwap)} • BB: ${fmt(ind.bollingerLower)}–${fmt(ind.bollingerUpper)} • ATR: ${fmt(ind.atr14)}", style = SignaloraMonoSmall)
                                    Text("S1: ${fmt(ind.support1)} R1: ${fmt(ind.resistance1)} • Fib 38.2%: ${fmt(ind.fib382)} 61.8%: ${fmt(ind.fib618)}", style = SignaloraMonoSmall)
                                    if (ind.candlestickPatterns.isNotEmpty()) {
                                        Text("Candlestick Patterns: ${ind.candlestickPatterns.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = ext.warning)
                                    }
                                }
                            }
                        }
                    }

                    // Snapshot Signal & Explain Action
                    item {
                        signalNotice?.let { notice ->
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Text(notice, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                        }

                        Button(
                            onClick = { viewModel.generateAndRecordSignal() },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("generate_signal_button")
                        ) {
                            Icon(Icons.Default.Bolt, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Snapshot & Save Signal to IST Audit Log")
                        }
                    }

                    generatedSignal?.let { sig ->
                        item {
                            GeneratedSignalCard(
                                signal = sig,
                                aiExplanationState = aiExplanations[sig.id] ?: UiState.Success(""),
                                onExplainWithAi = { viewModel.explainSpecificSignalWithAi(sig) },
                                onSaveRecord = { viewModel.recordSignalManually(sig) }
                            )
                        }
                    }

                    // Exit Alerts + Auto Engine Context
                    if (autoExits.isNotEmpty()) {
                        item {
                            Text("AUTOMATIC EXIT & TARGET ALERTS (SIGNALS ONLY)", style = MaterialTheme.typography.labelMedium, color = ext.warning)
                        }
                        itemsIndexed(
                            items = autoExits.take(5),
                            key = { idx, exit -> "${exit.recordId}_${exit.newStatus.name}_${exit.timestampIst}_$idx" }
                        ) { _, exit ->
                            AutoExitAlertCard(exit)
                        }
                    }

                    item {
                        Column {
                            Text("CAPITAL-PROTECTED AUTOMATIC ENGINE", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                            Text(lastAutoScanIst, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    autoScanOutcome.noTradeReason?.let { reason ->
                        item {
                            Surface(
                                color = if (autoScanOutcome.isAutoPausedByProtection) ext.sellContainer else ext.warningContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("signals_no_trade_banner")
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = autoScanOutcome.status.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (autoScanOutcome.isAutoPausedByProtection) ext.sell else ext.warning
                                    )
                                    Text(reason, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    if (autoSignals.isNotEmpty()) {
                        items(autoSignals.take(6), key = { it.id }) { sig ->
                            GeneratedSignalCard(
                                signal = sig,
                                aiExplanationState = aiExplanations[sig.id] ?: UiState.Success(""),
                                onExplainWithAi = { viewModel.explainSpecificSignalWithAi(sig) },
                                onSaveRecord = { viewModel.recordSignalManually(sig) }
                            )
                        }
                    }

                    item {
                        TwelvePointOptionExplanationCard(
                            explanation = twelvePointExplanation,
                            isLoadingAi = isExplainingOptionAi,
                            onRefreshAiNarrative = { viewModel.explainNextBestOptionWithAi() }
                        )
                    }

                    if (publishedSignals.isNotEmpty()) {
                        item { Text("PUBLISHED CURATED SIGNALS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(publishedSignals, key = { it.id }) { pub -> PublishedSignalCard(pub) }
                    }
                }

                    1 -> SignalHistoryTab(historyState = historyState, onUpdateStatus = { id, status -> viewModel.updateSignalStatus(id, status) })

                    else -> {
                        val records = (historyState as? UiState.Success)?.data.orEmpty()
                        PerformanceTab(viewModel = viewModel, records = records, selectedMode = trackingFilter)
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoExitAlertCard(exit: AutomaticExitUpdate) {
    val ext = LocalSignaloraColors.current
    val isLossOrExit = exit.newStatus == SignalStatus.STOP_LOSS_HIT || exit.newStatus == SignalStatus.EXIT_ALERT
    Card(
        colors = CardDefaults.cardColors(containerColor = if (isLossOrExit) ext.sellContainer else ext.buyContainer),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("EXIT ALERT: ${exit.symbol} (${exit.exchange})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(exit.newStatus.label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
            Text(exit.exitReason, style = MaterialTheme.typography.bodySmall)
            Text("Outcome ₹${fmt(exit.outcomePrice)} • ${exit.timestampIst}", style = SignaloraMonoSmall)
        }
    }
}

@Composable
fun GeneratedSignalCard(
    signal: TradingSignal,
    aiExplanationState: UiState<String>,
    onExplainWithAi: () -> Unit,
    onSaveRecord: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val riskLabel = when {
        signal.confidenceScore >= 80 && signal.riskReward >= 2.0 -> "LOW / CONTROLLED"
        signal.confidenceScore >= 65 -> "MODERATE"
        else -> "ELEVATED"
    }
    val riskColor = when (riskLabel) {
        "LOW / CONTROLLED" -> ext.buy
        "MODERATE" -> ext.warning
        else -> ext.sell
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.2.dp, ext.royalIndigo.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${signal.signalKind.label} • ${signal.timeframe.label}", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                    Text(signal.actionHeadline(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (signal.strikePrice != null && signal.expiryDateIst != null) {
                        Text("Strike: ${signal.strikePrice.toInt()} ${signal.optionType.label} • Exp: ${signal.expiryDateIst}", style = SignaloraMonoSmall)
                    }
                }
                SignalBadge(signal.signalType)
            }

            SignalTelemetryGrid(
                entryText = "₹${signal.entryLow}–₹${signal.entryHigh}",
                stopLossText = "₹${signal.stopLoss}",
                targetsText = "₹${signal.target1} / ₹${signal.target2} / ₹${signal.target3}",
                expiryText = signal.expiryDateIst ?: signal.expiresAtIst,
                timestampText = signal.generatedAtIst,
                riskLevelText = riskLabel,
                riskLevelColor = riskColor
            )

            Text(
                text = "R:R ${signal.riskReward}:1 • Confidence ${signal.confidenceScore}% • ${signal.trackingMode.label}",
                style = SignaloraMonoSmall,
                color = ext.electricBlue
            )
            Text(signal.technicalExplanation, style = MaterialTheme.typography.bodySmall)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onExplainWithAi,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("explain_signal_ai_button")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Gemini Explain")
                }
                OutlinedButton(
                    onClick = onSaveRecord,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Text("Save Audit Log")
                }
            }

            when (aiExplanationState) {
                is UiState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Synthesizing AI technical explanation...", style = MaterialTheme.typography.bodySmall)
                }
                is UiState.Success -> if (aiExplanationState.data.isNotBlank()) {
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                        Text(aiExplanationState.data, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
                is UiState.Error -> Text("AI Explanation Error: ${aiExplanationState.message}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            Text(signal.riskDisclosure, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PublishedSignalCard(doc: PublishedSignalDoc) {
    val ext = LocalSignaloraColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${doc.symbol} • ${doc.exchange} • FREE ACCESS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                SignalBadge(doc.signalTypeEnum())
            }
            Text("Entry ₹${doc.entryLow}-${doc.entryHigh} | SL ₹${doc.stopLoss} | T1 ₹${doc.target1}", style = SignaloraMonoSmall)
            Text("IST: ${doc.generatedAtIst} | ${doc.technicalExplanation}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SignalHistoryTab(
    historyState: UiState<List<SignalRecordDoc>>,
    onUpdateStatus: (String, SignalStatus) -> Unit
) {
    val ext = LocalSignaloraColors.current
    when (historyState) {
        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is UiState.Error -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            Text(historyState.message, color = MaterialTheme.colorScheme.error)
        }
        is UiState.Success -> {
            val records = historyState.data
            if (records.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "No recorded signals yet. Automatic validated signals and manual snapshots appear in this immutable IST log.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Text("IMMUTABLE SIGNAL HISTORY (Losing signals cannot be deleted)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(records, key = { it.id }) { rec ->
                        val st = rec.statusEnum()
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${rec.symbol} • ${rec.timeframe} • ${rec.trackingModeEnum().label}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    SignalBadge(rec.signalTypeEnum())
                                }
                                Text("Status: ${st.label}  •  Generated: ${rec.generatedAtIst}", style = MaterialTheme.typography.bodySmall)
                                Text("Entry ₹${rec.entryLow}-${rec.entryHigh} | SL ₹${rec.stopLoss} | T1 ₹${rec.target1} | R:R ${rec.riskReward}:1", style = SignaloraMonoSmall)
                                rec.outcomePrice?.let { op ->
                                    Text("Outcome Price: ₹${fmt(op)} (${rec.outcomeTimestampIst ?: ""}) ${rec.exitReason ?: ""}", style = SignaloraMonoSmall, color = if (st.isSuccessOutcome()) ext.buy else ext.sell)
                                }
                                if (!st.isTerminal()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { onUpdateStatus(rec.id, SignalStatus.TARGET_3_HIT) }) {
                                            Icon(Icons.Default.Check, contentDescription = null)
                                            Spacer(Modifier.width(4.dp))
                                            Text("Target Hit")
                                        }
                                        OutlinedButton(onClick = { onUpdateStatus(rec.id, SignalStatus.STOP_LOSS_HIT) }) {
                                            Text("SL Hit", color = ext.sell)
                                        }
                                        OutlinedButton(onClick = { onUpdateStatus(rec.id, SignalStatus.EXPIRED) }) {
                                            Text("Expired")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PerformanceTab(
    viewModel: SignaloraViewModel,
    records: List<SignalRecordDoc>,
    selectedMode: TrackingMode?
) {
    val ext = LocalSignaloraColors.current
    val report = remember(records, selectedMode) { viewModel.computePerformance(records, selectedMode) }

    LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = selectedMode == null, onClick = { viewModel.setTrackingModeFilter(null) }, label = { Text("All Modes") })
                TrackingMode.entries.forEach { mode ->
                    FilterChip(selected = selectedMode == mode, onClick = { viewModel.setTrackingModeFilter(mode) }, label = { Text(mode.label) })
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("VERIFIED PERFORMANCE REPORT", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
                    Text("Total Signals: ${report.totalSignals} (Active: ${report.activeSignals}, Target Hits: ${report.targetAchievedCount}, SL Hits: ${report.stopLossHitCount}, Exit/Expired: ${report.exitOrExpiredCount})", style = MaterialTheme.typography.bodyMedium)
                    Text("Win Rate (Closed): ${report.winRatePercent}%  |  Target %: ${report.targetHitPercent}%  |  SL %: ${report.stopLossPercent}%", style = SignaloraMonoLarge, color = ext.buy)
                    Text("Avg Risk/Reward: ${report.averageRiskReward}:1  |  Avg Tracked Move: ${report.averageTrackedMovePercent}%", style = SignaloraMonoSmall)
                    Text("Net Avg P&L per Closed Signal: ${report.netAveragePnlPercent}%  |  Max Drawdown: ${report.maxDrawdownPercent}%", style = SignaloraMonoSmall, color = ext.sell)

                    if (report.breakdownByMonthIst.isNotEmpty()) {
                        Text("Monthly IST Breakdown: ${report.breakdownByMonthIst.entries.joinToString { "${it.key}: ${it.value}" }}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (report.breakdownBySegment.isNotEmpty()) {
                        Text("By Segment: ${report.breakdownBySegment.entries.joinToString { "${it.key}: ${it.value}" }}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (report.breakdownByIndexOrSymbol.isNotEmpty()) {
                        Text("Top Symbols: ${report.breakdownByIndexOrSymbol.entries.take(5).joinToString { "${it.key}: ${it.value}" }}", style = MaterialTheme.typography.bodySmall)
                    }

                    Text(
                        "Includes ${report.transactionAndSlippageAssumptionPct}% brokerage/STT/slippage assumption. Past or paper-tracked performance never guarantees future returns.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (report.byInstrumentDetailed.isNotEmpty()) {
            item { CategoryStatsCard("PERFORMANCE BY INSTRUMENT", report.byInstrumentDetailed) }
        }
        if (report.bySegmentDetailed.isNotEmpty()) {
            item { CategoryStatsCard("PERFORMANCE BY SEGMENT", report.bySegmentDetailed) }
        }
        if (report.byTimeframeDetailed.isNotEmpty()) {
            item { CategoryStatsCard("PERFORMANCE BY TIMEFRAME", report.byTimeframeDetailed) }
        }
    }
}

@Composable
fun TwelvePointOptionExplanationCard(
    explanation: TwelvePointOptionExplanation,
    isLoadingAi: Boolean,
    onRefreshAiNarrative: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    var expanded by remember { mutableStateOf(true) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .testTag("twelve_point_option_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("12-POINT OPTION SIGNAL EXPLANATION", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                    Text(explanation.contractTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Collapse" else "Expand")
                }
            }
            Text(explanation.dataStatusBanner, style = MaterialTheme.typography.labelSmall, color = ext.warning)

            if (expanded) {
                ExplanationLayer.entries.forEach { layer ->
                    val layerPoints = explanation.points.filter { it.layer == layer }
                    if (layerPoints.isNotEmpty()) {
                        val layerColor = when (layer) {
                            ExplanationLayer.VERIFIED_DATA -> ext.buy
                            ExplanationLayer.MATHEMATICS -> ext.electricBlue
                            ExplanationLayer.AI_INTERPRETATION -> ext.warning
                        }
                        Surface(
                            color = layerColor.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(layer.label.uppercase(Locale.US), style = MaterialTheme.typography.labelSmall, color = layerColor, fontWeight = FontWeight.Bold)
                                layerPoints.forEach { pt ->
                                    Text(pt.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text(pt.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onRefreshAiNarrative,
                enabled = !isLoadingAi,
                modifier = Modifier.fillMaxWidth().testTag("refresh_12_point_ai_button")
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (isLoadingAi) "Refreshing AI Narrative..." else "Refresh AI Interpretation (Point 12)")
            }
            Text("Generated IST: ${explanation.generatedAtIst}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CategoryStatsCard(
    title: String,
    items: List<CategoryPerformanceStats>
) {
    val ext = LocalSignaloraColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = ext.electricBlue, fontWeight = FontWeight.Bold)
            items.take(8).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(row.key, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(
                        text = "${row.total} sig | ${row.wins}W/${row.losses}L | Win ${row.winRatePercent}% | Tgt ${row.targetHitRatePercent}% | R:R ${row.avgRiskReward}",
                        style = SignaloraMonoSmall,
                        color = if (row.winRatePercent >= 50.0) ext.buy else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
private fun fmtOpt(v: Double?): String = v?.let { fmt(it) } ?: "N/A"
