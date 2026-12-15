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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.analysis.AutomaticSignalEngine
import com.example.domain.model.OptionContractType
import com.example.domain.model.Timeframe
import com.example.domain.model.TradingSignal
import com.example.domain.model.WalkForwardBacktestReport
import com.example.ui.components.SignalBadge
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import com.example.ui.viewmodel.UiState
import java.util.Locale

@Composable
fun ResearchScreen(
    viewModel: SignaloraViewModel,
    onOpenSymbol: (String) -> Unit,
    onOpenOptionChain: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val autoScanOutcome by viewModel.autoScanOutcome.collectAsStateWithLifecycle()
    val autoSignals by viewModel.autoStockSignals.collectAsStateWithLifecycle()
    val nextBestOption by viewModel.nextBestOptionInsight.collectAsStateWithLifecycle()
    val twelvePointExplanation by viewModel.twelvePointOptionExplanation.collectAsStateWithLifecycle()
    val isExplainingOptionAi by viewModel.isExplainingOptionAi.collectAsStateWithLifecycle()
    val aiExplanations by viewModel.aiSignalExplanations.collectAsStateWithLifecycle()
    val historyState by viewModel.signalHistoryState.collectAsStateWithLifecycle()
    val lastAutoScanIst by viewModel.lastAutoScanIst.collectAsStateWithLifecycle()
    val backtestReport by viewModel.walkForwardBacktestReport.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    val bestEquitySignal = remember(autoScanOutcome, autoSignals) {
        val primary = autoScanOutcome.bestOpportunity ?: autoSignals.firstOrNull()
        primary?.takeIf { it.optionType == OptionContractType.NONE }
    }
    val bestDerivativeSignal = remember(nextBestOption, autoScanOutcome, autoSignals) {
        nextBestOption.validatedSignal
            ?: (autoScanOutcome.bestOpportunity ?: autoSignals.firstOrNull())?.takeIf { it.optionType != OptionContractType.NONE }
    }

    var backtestSymbol by remember { mutableStateOf("NIFTY50") }
    var backtestTimeframe by remember { mutableStateOf(Timeframe.M5) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 880.dp).fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ANALYTICS & RESEARCH", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(lastAutoScanIst, style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
                }
                IconButton(onClick = { viewModel.refreshMarketData() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Rescan NSE and BSE")
                }
            }

            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Equity") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Derivative") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Backtest") }, modifier = Modifier.testTag("analytics_backtest_tab"))
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Closed") })
            }

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                label = "research_tab_transition"
            ) { tabIdx ->
                when (tabIdx) {
                    0 -> LazyColumn(
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                    item {
                        if (bestEquitySignal != null) {
                            SingleBestRecommendationCard(
                                categoryTitle = "SINGLE BEST EQUITY RESEARCH PICK",
                                signal = bestEquitySignal,
                                aiExplanationState = aiExplanations[bestEquitySignal.id] ?: UiState.Success(""),
                                onExplainWithAi = { viewModel.explainSpecificSignalWithAi(bestEquitySignal) },
                                onSaveRecord = { viewModel.recordSignalManually(bestEquitySignal) },
                                onOpenChart = { onOpenSymbol(bestEquitySignal.instrument.symbol) }
                            )
                        } else {
                            NoTradeResearchCard(
                                title = AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE,
                                reason = autoScanOutcome.noTradeReason
                                    ?: "No NSE/BSE Equity setup currently passes all AI Risk Guardian checks.",
                                isError = autoScanOutcome.isAutoPausedByProtection
                            )
                        }
                    }
                }

                1 -> LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        if (bestDerivativeSignal != null) {
                            SingleBestRecommendationCard(
                                categoryTitle = "SINGLE BEST DERIVATIVE PICK",
                                signal = bestDerivativeSignal,
                                aiExplanationState = aiExplanations[bestDerivativeSignal.id] ?: UiState.Success(""),
                                onExplainWithAi = { viewModel.explainSpecificSignalWithAi(bestDerivativeSignal) },
                                onSaveRecord = { viewModel.recordSignalManually(bestDerivativeSignal) },
                                onOpenChart = { onOpenSymbol(bestDerivativeSignal.instrument.symbol) }
                            )
                        } else {
                            NoTradeResearchCard(
                                title = AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE,
                                reason = nextBestOption.statusReason,
                                isError = nextBestOption.status.name.contains("ERROR") || nextBestOption.status.name.contains("REJECTED")
                            )
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = onOpenOptionChain,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.CandlestickChart, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Open Option Chain & Futures (NIFTY, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX, BANKEX)")
                        }
                    }
                    item {
                        TwelvePointOptionExplanationCard(
                            explanation = twelvePointExplanation,
                            isLoadingAi = isExplainingOptionAi,
                            onRefreshAiNarrative = { viewModel.explainNextBestOptionWithAi() }
                        )
                    }
                }

                2 -> LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Surface(
                            color = ext.warningContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("backtest_isolation_banner")
                        ) {
                            Text(
                                text = "SIMULATED WALK-FORWARD BACKTEST: Uses 60% In-Sample / 40% Out-of-Sample historical fetched OHLC bars with SL-first tie-breaking and statutory brokerage/STT/slippage deductions. Strictly separated from Live Signals, Paper Trades, and Manual Trades.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.warning,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("NIFTY50", "BANKNIFTY", "SENSEX", "RELIANCE", "HDFCBANK", "TCS")) { sym ->
                                FilterChip(
                                    selected = backtestSymbol == sym,
                                    onClick = { backtestSymbol = sym },
                                    label = { Text(sym) }
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(Timeframe.M5, Timeframe.M15, Timeframe.H1, Timeframe.DAILY, Timeframe.WEEKLY)) { tf ->
                                FilterChip(
                                    selected = backtestTimeframe == tf,
                                    onClick = { backtestTimeframe = tf },
                                    label = { Text(tf.label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { viewModel.runWalkForwardBacktest(backtestSymbol, backtestTimeframe) },
                            colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                            modifier = Modifier.fillMaxWidth().testTag("run_walk_forward_backtest_button")
                        ) {
                            Text("Run Walk-Forward Backtest ($backtestSymbol • ${backtestTimeframe.label})")
                        }
                    }
                    item {
                        WalkForwardBacktestReportCard(report = backtestReport)
                    }
                }

                else -> {
                    when (val state = historyState) {
                        is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        is UiState.Error -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                            Text(state.message, color = MaterialTheme.colorScheme.error)
                        }
                        is UiState.Success -> {
                            val closed = remember(state.data) {
                                state.data.filter { it.statusEnum().isTerminal() }
                            }
                            if (closed.isEmpty()) {
                                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "No closed signals yet. Completed Target hits, Stop-Loss hits, Exits, and Expired signals remain permanently archived here.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                val wins = closed.count { it.statusEnum().isSuccessOutcome() }
                                val losses = closed.count { it.statusEnum().name == "STOP_LOSS_HIT" }
                                LazyColumn(
                                    contentPadding = PaddingValues(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    item {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "CLOSED RESEARCH ARCHIVE (${closed.size} Total • $wins Target Hits • $losses Stop-Loss Hits • Losses are never deleted)",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                    items(closed, key = { it.id }) { rec ->
                                        val st = rec.statusEnum()
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Text("${rec.symbol} • ${rec.timeframe} • ${st.label}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                    SignalBadge(rec.signalTypeEnum())
                                                }
                                                Text("Entry ₹${rec.entryLow}-${rec.entryHigh} | SL ₹${rec.stopLoss} | T1 ₹${rec.target1} | R:R 1:${rec.riskReward}", style = SignaloraMonoSmall)
                                                Text("Generated: ${rec.generatedAtIst} • Closed: ${rec.outcomeTimestampIst ?: rec.expiresAtIst}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                rec.outcomePrice?.let { op ->
                                                    Text(
                                                        text = "Outcome Price: ₹${String.format(Locale.US, "%.2f", op)} ${rec.exitReason ?: ""}",
                                                        style = SignaloraMonoSmall,
                                                        color = if (st.isSuccessOutcome()) ext.buy else ext.sell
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
        }
    }
}

@Composable
private fun WalkForwardBacktestReportCard(report: WalkForwardBacktestReport?) {
    val ext = LocalSignaloraColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp)).testTag("walk_forward_backtest_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (report == null) {
                Text("Select an Indian instrument and tap Run Walk-Forward Backtest to evaluate out-of-sample performance.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("${report.symbol} (${report.timeframeLabel}) • ${report.candleCountAnalyzed} bars", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (report.isInsufficientHistory) {
                    Text(report.methodologySummary, style = MaterialTheme.typography.bodySmall, color = ext.warning)
                } else {
                    Text(
                        text = "Trades: ${report.totalSignalsTested} (IS ${report.inSampleCount} / OOS ${report.outOfSampleCount}) • Wins: ${report.wins} • Losses: ${report.losses}",
                        style = SignaloraMonoSmall
                    )
                    Text(
                        text = "Win Rate: ${report.winRatePct}% | Expectancy: ${report.expectancyR}R | Profit Factor: ${report.profitFactor}",
                        style = SignaloraMonoSmall,
                        color = if (report.totalNetReturnPct >= 0) ext.buy else ext.sell,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Max Drawdown: ${report.maxDrawdownPct}% | Max Loss Streak: ${report.maxConsecutiveLosses} | Avg R:R 1:${report.avgRiskReward}",
                        style = SignaloraMonoSmall
                    )
                    Text(
                        text = "MFE: +${report.maxFavorableExcursionPct}% | MAE: ${report.maxAdverseExcursionPct}% | Avg Hold: ${report.avgHoldBars} bars",
                        style = SignaloraMonoSmall
                    )
                    Text(
                        text = "Net Simulated Return (after ${report.costsAndSlippageAssumedPct}% costs): ${report.totalNetReturnPct}%",
                        style = SignaloraMonoSmall,
                        color = if (report.totalNetReturnPct >= 0) ext.buy else ext.sell
                    )
                    Text(report.methodologySummary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SingleBestRecommendationCard(
    categoryTitle: String,
    signal: TradingSignal,
    aiExplanationState: UiState<String>,
    onExplainWithAi: () -> Unit,
    onSaveRecord: () -> Unit,
    onOpenChart: () -> Unit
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
            .border(1.5.dp, ext.royalIndigo.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .testTag("research_single_best_card")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(ext.heroGradientStart, ext.heroGradientEnd)))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = categoryTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = PureWhite,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(signal.actionHeadline(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("${signal.instrument.name} • ${signal.instrument.exchange.name} • ${signal.instrument.segment.displayName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SignalBadge(signal.signalType)
                }

                if (signal.strikePrice != null && signal.expiryDateIst != null) {
                    Text("Contract: ${signal.strikePrice.toInt()} ${signal.optionType.label} (${signal.moneyness?.label ?: "ATM"}) • Expiry ${signal.expiryDateIst}", style = SignaloraMonoSmall, fontWeight = FontWeight.Bold)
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
                    text = "Risk / Reward: 1:${signal.riskReward}  |  Confidence: ${signal.confidenceScore}%  |  Timeframe: ${signal.timeframe.label}",
                    style = SignaloraMonoSmall,
                    color = ext.electricBlue
                )

                Text("AI & TECHNICAL EXPLANATION", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue, fontWeight = FontWeight.Bold)
                Text(signal.technicalExplanation, style = MaterialTheme.typography.bodySmall)
                signal.aiInterpretation?.let { interp ->
                    Text(interp, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onExplainWithAi, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("AI Explain")
                    }
                    OutlinedButton(onClick = onSaveRecord, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("Paper Track")
                    }
                    OutlinedButton(onClick = onOpenChart, shape = RoundedCornerShape(10.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Chart")
                    }
                }

                when (aiExplanationState) {
                    is UiState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Generating Gemini research breakdown...", style = MaterialTheme.typography.bodySmall)
                    }
                    is UiState.Success -> if (aiExplanationState.data.isNotBlank()) {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                            Text(aiExplanationState.data, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                        }
                    }
                    is UiState.Error -> Text(aiExplanationState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Text(signal.riskDisclosure, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NoTradeResearchCard(
    title: String,
    reason: String,
    isError: Boolean
) {
    val ext = LocalSignaloraColors.current
    Surface(
        color = if (isError) ext.sellContainer else ext.warningContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("research_no_trade_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (isError) ext.sell else ext.warning,
                fontWeight = FontWeight.Bold
            )
            Text(reason, style = MaterialTheme.typography.bodySmall)
        }
    }
}
