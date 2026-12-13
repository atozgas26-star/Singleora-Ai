package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.Exchange
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.MarketSegment
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.domain.model.ScannerPreset
import com.example.domain.model.ScannerResult
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.SignalBadge
import com.example.ui.components.TerminalAmbientBackground
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import com.example.ui.viewmodel.UiState
import java.util.Locale
import kotlin.math.abs

@Composable
fun ScannerAndDerivativesScreen(
    viewModel: SignaloraViewModel,
    initialTab: Int = 0,
    onOpenSymbol: (String) -> Unit,
    onNavigateAiAssistant: () -> Unit = {},
    onNavigateHistory: () -> Unit = {}
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    val ext = LocalSignaloraColors.current

    TerminalAmbientBackground(contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 880.dp).fillMaxSize()) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                contentColor = ext.electricBlue
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Scanner", fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium) },
                    modifier = Modifier.testTag("markets_scanner_tab")
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Option Chain", fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium) },
                    modifier = Modifier.testTag("markets_option_chain_tab")
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("AI Analytics", fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Medium) },
                    modifier = Modifier.testTag("markets_ai_analytics_tab")
                )
            }

            when (selectedTab) {
                0 -> StockScannerTab(viewModel = viewModel, onOpenSymbol = onOpenSymbol)
                1 -> DerivativesAnalysisTab(
                    viewModel = viewModel,
                    onNavigateAiAssistant = onNavigateAiAssistant
                )
                else -> AiAnalyticsScreenTab(
                    viewModel = viewModel,
                    onOpenSymbol = onOpenSymbol,
                    onNavigateHistory = onNavigateHistory
                )
            }
        }
    }
}

@Composable
private fun StockScannerTab(
    viewModel: SignaloraViewModel,
    onOpenSymbol: (String) -> Unit
) {
    val filter by viewModel.scannerFilter.collectAsStateWithLifecycle()
    val allResults by viewModel.scannerResults.collectAsStateWithLifecycle()
    val filtered = remember(allResults, filter) {
        viewModel.filteredScannerResults(allResults, filter)
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = filter.query,
                    onValueChange = { q -> viewModel.updateScannerFilter { it.copy(query = q) } },
                    placeholder = { Text("Search NSE/BSE, NIFTY 50, NEXT 50, sector...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).testTag("scanner_search_input")
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { viewModel.updateScannerFilter { it.copy(sortDescendingByChange = !it.sortDescendingByChange) } }) {
                    Icon(Icons.Default.SwapVert, contentDescription = "Toggle Sort Order")
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filter.exchangeFilter == null,
                        onClick = { viewModel.updateScannerFilter { it.copy(exchangeFilter = null) } },
                        label = { Text("NSE & BSE") }
                    )
                }
                items(Exchange.entries) { ex ->
                    FilterChip(
                        selected = filter.exchangeFilter == ex,
                        onClick = { viewModel.updateScannerFilter { it.copy(exchangeFilter = ex) } },
                        label = { Text(ex.label) }
                    )
                }
                items(MarketSegment.entries) { seg ->
                    FilterChip(
                        selected = filter.segmentFilter == seg,
                        onClick = {
                            viewModel.updateScannerFilter {
                                it.copy(segmentFilter = if (it.segmentFilter == seg) null else seg)
                            }
                        },
                        label = { Text(seg.displayName) }
                    )
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ScannerPreset.entries) { preset ->
                    FilterChip(
                        selected = filter.preset == preset,
                        onClick = { viewModel.updateScannerFilter { it.copy(preset = preset) } },
                        label = { Text(preset.label) }
                    )
                }
            }
        }

        item {
            Text(
                text = "${filtered.size} instruments matched across NSE & BSE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(filtered, key = { it.quote.instrument.symbol }) { item ->
            ScannerResultCard(item = item, onClick = { onOpenSymbol(item.quote.instrument.symbol) })
        }
    }
}

@Composable
private fun ScannerResultCard(item: ScannerResult, onClick: () -> Unit) {
    val ext = LocalSignaloraColors.current
    val q = item.quote
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${q.instrument.symbol} (${q.instrument.exchange.name})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("${q.instrument.name} • ${q.instrument.indexGroup} • ${q.instrument.segment.displayName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (item.signal != null) SignalBadge(item.signal.signalType) else DataFreshnessChip(q.freshness)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(q.lastPrice?.let { "₹${String.format(Locale.US, "%.2f", it)}" } ?: "UNAVAILABLE", style = SignaloraMonoSmall, fontWeight = FontWeight.Bold)
                val chg = q.changePercent
                Text(
                    text = chg?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.2f", it)}%" } ?: "—",
                    style = SignaloraMonoSmall,
                    color = if ((chg ?: 0.0) >= 0) ext.buy else ext.sell
                )
                Text(
                    text = item.indicators?.let { "RSI ${String.format(Locale.US, "%.1f", it.rsi14)} • Vol ${String.format(Locale.US, "%.1f", it.volumeRatio)}x" } ?: "No Candles",
                    style = SignaloraMonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item.signal?.let { s ->
                Text("Entry ₹${s.entryLow}–${s.entryHigh} | SL ₹${s.stopLoss} | T1 ₹${s.target1} (R:R ${s.riskReward}:1)", style = SignaloraMonoSmall, color = ext.buy)
            }

            if (item.matchedTags.isNotEmpty()) {
                Text(item.matchedTags.take(4).joinToString(" • ") { it.label }, style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
            }
        }
    }
}

@Composable
private fun DerivativesAnalysisTab(
    viewModel: SignaloraViewModel,
    onNavigateAiAssistant: () -> Unit
) {
    val selectedSym by viewModel.selectedDerivativesSymbol.collectAsStateWithLifecycle()
    val selectedExpiry by viewModel.selectedOptionExpiry.collectAsStateWithLifecycle()
    val feedState by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val optionChain by viewModel.optionChain.collectAsStateWithLifecycle()
    val futures by viewModel.futuresContract.collectAsStateWithLifecycle()
    val futuresReports by viewModel.futuresReports.collectAsStateWithLifecycle()
    val fnoBundle by viewModel.fnoDashboardBundle.collectAsStateWithLifecycle()

    OptionChainTerminalView(
        selectedSymbol = selectedSym,
        selectedExpiry = selectedExpiry,
        bundle = fnoBundle,
        optionChain = optionChain,
        futures = futures,
        futuresReport = futuresReports[selectedSym],
        feedState = feedState,
        onSelectUnderlying = { sym -> viewModel.loadDerivatives(sym) },
        onSelectExpiry = { exp -> viewModel.selectOptionChainExpiry(exp) },
        onReconnectFeed = { viewModel.reconnectMarketFeed() },
        onSaveSingleBestSignal = { sig -> viewModel.saveSingleBestFnoSignalToHistory(sig) },
        onAskAiAssistant = onNavigateAiAssistant
    )
}

@Composable
private fun AiAnalyticsScreenTab(
    viewModel: SignaloraViewModel,
    onOpenSymbol: (String) -> Unit,
    onNavigateHistory: () -> Unit
) {
    val selectedSym by viewModel.selectedDerivativesSymbol.collectAsStateWithLifecycle()
    val fnoBundle by viewModel.fnoDashboardBundle.collectAsStateWithLifecycle()
    val quotes by viewModel.marketQuotes.collectAsStateWithLifecycle()
    val feedState by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val historyState by viewModel.signalHistoryState.collectAsStateWithLifecycle()
    val exitAlerts by viewModel.autoExitAlerts.collectAsStateWithLifecycle()

    val selectedQuote = remember(quotes, selectedSym) {
        quotes.firstOrNull { it.instrument.symbol == selectedSym }
    }
    val recentSignals = (historyState as? UiState.Success)?.data.orEmpty()

    AiOptionAnalyticsView(
        selectedSymbol = selectedSym,
        bundle = fnoBundle,
        selectedQuote = selectedQuote,
        feedState = feedState,
        recentSignals = recentSignals,
        exitAlerts = exitAlerts,
        onSelectUnderlying = { sym -> viewModel.loadDerivatives(sym) },
        onOpenSignalHistory = onNavigateHistory,
        onOpenFullChart = onOpenSymbol
    )
}

@Composable
private fun ChainHeaderCell(label: String, widthDp: Int) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(widthDp.dp)
    )
}

@Composable
private fun OptionChainStrikeRow(strike: OptionChainStrike, isAtm: Boolean) {
    val ext = LocalSignaloraColors.current
    val rowBg = if (isAtm) ext.electricBlue.copy(alpha = 0.08f) else androidx.compose.ui.graphics.Color.Transparent
    Row(
        modifier = Modifier
            .background(rowBg)
            .padding(vertical = 6.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChainValueCell(fmtCompact(strike.callVolume), 68)
        ChainValueCell(fmtCompact(strike.callOi), 72, color = ext.buy)
        ChainValueCell(fmtSignedCompact(strike.callChangeOi), 68)
        ChainValueCell(strike.callIv?.let { String.format(Locale.US, "%.1f", it) } ?: "-", 52)
        ChainValueCell(fmtBidAsk(strike.callBid, strike.callAsk), 88)
        ChainValueCell(strike.callLtp?.let { String.format(Locale.US, "%.1f", it) } ?: "-", 68, bold = true)
        ChainValueCell(
            text = if (isAtm) "${strike.strikePrice.toInt()}*" else "${strike.strikePrice.toInt()}",
            widthDp = 78,
            color = ext.royalIndigo,
            bold = true
        )
        ChainValueCell(strike.putLtp?.let { String.format(Locale.US, "%.1f", it) } ?: "-", 68, bold = true)
        ChainValueCell(fmtBidAsk(strike.putBid, strike.putAsk), 88)
        ChainValueCell(strike.putIv?.let { String.format(Locale.US, "%.1f", it) } ?: "-", 52)
        ChainValueCell(fmtSignedCompact(strike.putChangeOi), 68)
        ChainValueCell(fmtCompact(strike.putOi), 72, color = ext.sell)
        ChainValueCell(fmtCompact(strike.putVolume), 68)
    }
}

@Composable
private fun ChainValueCell(
    text: String,
    widthDp: Int,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    bold: Boolean = false
) {
    Text(
        text = text,
        style = SignaloraMonoSmall,
        color = color,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(widthDp.dp)
    )
}

@Composable
private fun IndexOptionEvaluationCard(
    eval: IndexOptionEvaluation,
    onSelectIndex: () -> Unit,
    onSaveValidated: (com.example.domain.model.TradingSignal) -> Unit
) {
    val ext = LocalSignaloraColors.current
    val dirColor = when (eval.recommendedOptionType) {
        OptionContractType.CE -> ext.buy
        OptionContractType.PE -> ext.sell
        OptionContractType.NONE -> ext.hold
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onSelectIndex)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${eval.indexSymbol} • ${eval.suggestedMoneyness.label} Strike ${eval.suggestedStrike?.toInt() ?: "N/A"}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Surface(color = dirColor.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = if (eval.recommendedOptionType == OptionContractType.NONE) "HOLD" else "BUY ${eval.recommendedOptionType.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = dirColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
            Text(eval.spotBiasSummary, style = MaterialTheme.typography.bodySmall)
            Text(
                text = "Exp: ${eval.expiryDateIst} • S1: ${eval.supportLevel?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A"} • R1: ${eval.resistanceLevel?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A"}",
                style = SignaloraMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "OI: ${eval.selectedOi ?: "N/A"} • ChgOI: ${eval.selectedChangeInOi ?: "N/A"} • Vol: ${eval.selectedVolume ?: "N/A"} • IV: ${eval.selectedIv?.let { "$it%" } ?: "N/A"} • PCR: ${eval.selectedPcr ?: "N/A"} • Spread: ${eval.selectedSpreadPct?.let { "$it%" } ?: "N/A"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val validated = eval.validatedSignal
            if (validated != null) {
                Text(
                    text = "${validated.actionHeadline()} | Entry ₹${validated.entryLow}-${validated.entryHigh} | SL ₹${validated.stopLoss} | T1 ₹${validated.target1} | R:R ${validated.riskReward}:1",
                    style = SignaloraMonoSmall,
                    color = ext.buy
                )
                OutlinedButton(onClick = { onSaveValidated(validated) }) {
                    Text("Save Option Signal to History")
                }
            } else if (eval.rejectionOrDemoReason != null) {
                Surface(color = ext.warningContainer, shape = RoundedCornerShape(8.dp)) {
                    Text(eval.rejectionOrDemoReason, style = MaterialTheme.typography.labelSmall, color = ext.warning, modifier = Modifier.padding(8.dp))
                }
            }
            if (eval.detectedErrors.isNotEmpty()) {
                Text(
                    text = "Detector Flags: ${eval.detectedErrors.joinToString { "${it.code.code}: ${it.message}" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.sell
                )
            }
        }
    }
}

private fun fmtCompact(v: Long?): String = when {
    v == null -> "-"
    abs(v) >= 100_000L -> String.format(Locale.US, "%.1fL", v / 100_000.0)
    abs(v) >= 1_000L -> String.format(Locale.US, "%.1fK", v / 1_000.0)
    else -> "$v"
}

private fun fmtSignedCompact(v: Long?): String = when {
    v == null -> "-"
    v > 0L -> "+${fmtCompact(v)}"
    else -> fmtCompact(v)
}

private fun fmtBidAsk(bid: Double?, ask: Double?): String =
    if (bid != null && ask != null) "${String.format(Locale.US, "%.1f", bid)}/${String.format(Locale.US, "%.1f", ask)}" else "-/-"
