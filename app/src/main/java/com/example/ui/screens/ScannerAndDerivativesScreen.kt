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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.Exchange
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.MarketSegment
import com.example.domain.model.OptionContractType
import com.example.domain.model.ScannerPreset
import com.example.domain.model.ScannerResult
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.SignalBadge
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import java.util.Locale

@Composable
fun ScannerAndDerivativesScreen(
    viewModel: SignaloraViewModel,
    initialTab: Int = 0,
    onOpenSymbol: (String) -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 840.dp).fillMaxSize()) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Stock Scanner") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Options CE/PE & F&O") })
            }

            if (selectedTab == 0) {
                StockScannerTab(viewModel = viewModel, onOpenSymbol = onOpenSymbol)
            } else {
                DerivativesAnalysisTab(viewModel = viewModel)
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
        contentPadding = PaddingValues(16.dp),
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
                    shape = RoundedCornerShape(14.dp),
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
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
private fun DerivativesAnalysisTab(viewModel: SignaloraViewModel) {
    val selectedSym by viewModel.selectedDerivativesSymbol.collectAsStateWithLifecycle()
    val optionChain by viewModel.optionChain.collectAsStateWithLifecycle()
    val futures by viewModel.futuresContract.collectAsStateWithLifecycle()
    val optionEvals by viewModel.indexOptionEvaluations.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    val fnoSymbols = IndianMarketCatalog.optionIndices + listOf("RELIANCE", "SBIN", "HDFCBANK", "ICICIBANK", "USDINR", "GOLD")

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("AUTOMATIC INDEX OPTIONS CE / PE ENGINE (FREE ACCESS)", style = MaterialTheme.typography.labelMedium, color = ext.electricBlue)
            Text(
                text = "Evaluates NIFTY, BANK NIFTY, FINNIFTY, MIDCPNIFTY & SENSEX with liquidity, spread, OI, PCR, India VIX & capital-protection filters. Shows NO TRADE / DEMO MODE unless live chain & legal gate are verified.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(optionEvals, key = { it.indexSymbol }) { eval ->
            IndexOptionEvaluationCard(
                eval = eval,
                onSelectIndex = { viewModel.loadDerivatives(eval.indexSymbol) },
                onSaveValidated = { sig -> viewModel.recordSignalManually(sig) }
            )
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("SELECT DERIVATIVE CONTRACT", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(fnoSymbols) { sym ->
                    FilterChip(selected = selectedSym == sym, onClick = { viewModel.loadDerivatives(sym) }, label = { Text(sym) })
                }
            }
        }

        futures?.let { fut ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("FUTURES ANALYSIS • ${fut.symbol}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            DataFreshnessChip(fut.freshness)
                        }
                        Text("Spot Reference: ${fut.spotPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "UNAVAILABLE"}", style = SignaloraMonoSmall)
                        Text("Contract Price: ${fut.contractPrice?.let { "₹$it" } ?: "UNAVAILABLE"}  |  Basis: ${fut.basis ?: "N/A"}  |  OI: ${fut.openInterest ?: "N/A"}", style = SignaloraMonoSmall)
                        Text("Buildup: ${fut.buildup.label}  •  Expiry: ${fut.expiryIst}", style = MaterialTheme.typography.bodySmall)
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                            Text(fut.statusMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
            }
        }

        optionChain?.let { oc ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("OPTIONS CHAIN • ${oc.underlyingSymbol}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            DataFreshnessChip(oc.freshness)
                        }
                        Text(
                            text = "Spot: ${oc.spotPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "UNAVAILABLE"}  |  PCR: ${oc.pcr ?: "N/A"}  |  Max Pain: ${oc.maxPainStrike ?: "N/A"}  |  VIX: ${oc.indiaVix ?: "N/A"}",
                            style = SignaloraMonoSmall
                        )
                        Text("Expiry: ${oc.expiryDateIst} • Timestamp: ${oc.timestampIst}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        if (oc.strikes.isEmpty()) {
                            Surface(color = ext.warningContainer, shape = RoundedCornerShape(10.dp)) {
                                Text(oc.statusMessage, style = MaterialTheme.typography.bodySmall, color = ext.warning, modifier = Modifier.padding(12.dp))
                            }
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("CE OI", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text("CE LTP", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text("STRIKE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text("PE LTP", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                Text("PE OI", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            HorizontalDivider()
                            oc.strikes.take(12).forEach { st ->
                                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${st.callOi ?: "-"}", style = SignaloraMonoSmall, color = ext.buy)
                                    Text("${st.callLtp ?: "-"}", style = SignaloraMonoSmall, fontWeight = FontWeight.Bold)
                                    Text("${st.strikePrice.toInt()}", style = SignaloraMonoSmall, color = ext.electricBlue)
                                    Text("${st.putLtp ?: "-"}", style = SignaloraMonoSmall, fontWeight = FontWeight.Bold)
                                    Text("${st.putOi ?: "-"}", style = SignaloraMonoSmall, color = ext.sell)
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
        }
    }
}
