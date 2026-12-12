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
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import java.util.Locale
import kotlin.math.abs

@Composable
fun ScannerAndDerivativesScreen(
    viewModel: SignaloraViewModel,
    initialTab: Int = 0,
    onOpenSymbol: (String) -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.widthIn(max = 880.dp).fillMaxSize()) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Stock Scanner") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Option Chain & F&O") })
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
private fun DerivativesAnalysisTab(viewModel: SignaloraViewModel) {
    val selectedSym by viewModel.selectedDerivativesSymbol.collectAsStateWithLifecycle()
    val selectedExpiry by viewModel.selectedOptionExpiry.collectAsStateWithLifecycle()
    val feedState by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val optionChain by viewModel.optionChain.collectAsStateWithLifecycle()
    val futures by viewModel.futuresContract.collectAsStateWithLifecycle()
    val futuresReports by viewModel.futuresReports.collectAsStateWithLifecycle()
    val optionEvals by viewModel.indexOptionEvaluations.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current
    var strikeFilter by remember { mutableStateOf("ALL") }

    val fnoSymbols = (IndianMarketCatalog.optionIndices + IndianMarketCatalog.fnoEquityUnderlyings + listOf("USDINR", "GOLD")).distinct()
    val selectedEval = optionEvals.firstOrNull { it.indexSymbol == selectedSym }
    val futuresReport = futuresReports[selectedSym]

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Index & Stock F&O Underlying Switcher
        item {
            Text(
                text = "OPTION CHAIN & CE/PE SELECTOR",
                style = MaterialTheme.typography.labelMedium,
                color = ext.electricBlue,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Supports NIFTY, BANK NIFTY, FINNIFTY, MIDCPNIFTY, SENSEX, BANKEX & F&O Stock Options. Compares CE vs PE with OI, Chg OI, IV, Greeks, Volume & Bid/Ask spread without fabricating quotes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(fnoSymbols) { sym ->
                    FilterChip(
                        selected = selectedSym == sym,
                        onClick = { viewModel.loadDerivatives(sym) },
                        label = { Text(sym) }
                    )
                }
            }
        }

        // 2. Selected Index CE vs PE Comparison Card
        selectedEval?.let { eval ->
            item {
                IndexOptionEvaluationCard(
                    eval = eval,
                    onSelectIndex = { viewModel.loadDerivatives(eval.indexSymbol) },
                    onSaveValidated = { sig -> viewModel.recordSignalManually(sig) }
                )
            }
        }

        // 3. Stoxkart-Style Option Chain T-Table
        optionChain?.let { oc ->
            item {
                val atmStrikeObj = remember(oc.strikes, oc.spotPrice) {
                    val spot = oc.spotPrice
                    if (spot == null || oc.strikes.isEmpty()) null
                    else oc.strikes.minByOrNull { abs(it.strikePrice - spot) }
                }
                val atmStrike = atmStrikeObj?.strikePrice
                val displayedStrikes = remember(oc.strikes, atmStrike, strikeFilter) {
                    when (strikeFilter) {
                        "ATM" -> if (atmStrike == null) oc.strikes.take(5) else {
                            val idx = oc.strikes.indexOfFirst { it.strikePrice == atmStrike }.coerceAtLeast(0)
                            val from = (idx - 2).coerceAtLeast(0)
                            val to = (idx + 3).coerceAtMost(oc.strikes.size)
                            oc.strikes.subList(from, to)
                        }
                        "ITM" -> if (atmStrike == null) oc.strikes else oc.strikes.filter { it.strikePrice <= atmStrike }
                        "OTM" -> if (atmStrike == null) oc.strikes else oc.strikes.filter { it.strikePrice >= atmStrike }
                        else -> oc.strikes
                    }.take(15)
                }
                val hScroll = rememberScrollState()

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                        .testTag("option_chain_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("OPTION CHAIN • ${oc.underlyingSymbol}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Expiry: ${oc.expiryDateIst} • ${oc.timestampIst}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            DataFreshnessChip(oc.freshness)
                        }
                        if (oc.availableExpiries.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(oc.availableExpiries) { exp ->
                                    val active = (selectedExpiry ?: oc.expiryDateIst) == exp
                                    FilterChip(
                                        selected = active,
                                        onClick = { viewModel.selectOptionChainExpiry(exp) },
                                        label = { Text(exp) }
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("ALL", "ITM", "ATM", "OTM").forEach { mode ->
                                    FilterChip(
                                        selected = strikeFilter == mode,
                                        onClick = { strikeFilter = mode },
                                        label = { Text(mode) }
                                    )
                                }
                            }
                            Surface(
                                color = ext.electricBlue.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.testTag("option_greeks_source_badge")
                            ) {
                                Text(
                                    text = "Greeks: ${oc.greeksSource.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.electricBlue,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Text(
                            text = "Spot: ${oc.spotPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "UNAVAILABLE"}  |  PCR: ${oc.pcr ?: "N/A"}  |  Max Pain: ${oc.maxPainStrike ?: "N/A"}  |  VIX: ${oc.indiaVix ?: "N/A"}  |  Lot: ${oc.contractLotSize ?: "N/A"}",
                            style = SignaloraMonoSmall
                        )
                        if (atmStrikeObj != null && (atmStrikeObj.callDelta != null || atmStrikeObj.putDelta != null)) {
                            Text(
                                text = "ATM Greeks (${atmStrikeObj.strikePrice.toInt()} • ${atmStrikeObj.greeksSource.label}): CE Δ=${atmStrikeObj.callDelta ?: "N/A"} Θ=${atmStrikeObj.callTheta ?: "N/A"} ρ=${atmStrikeObj.callRho ?: "N/A"} | PE Δ=${atmStrikeObj.putDelta ?: "N/A"} Θ=${atmStrikeObj.putTheta ?: "N/A"} ρ=${atmStrikeObj.putRho ?: "N/A"}",
                                style = SignaloraMonoSmall,
                                color = ext.electricBlue
                            )
                        }

                        if (oc.strikes.isEmpty()) {
                            val isBlockedSubOrAuth = oc.statusMessage.startsWith("SUBSCRIPTION REQUIRED") ||
                                oc.statusMessage.startsWith("AUTHENTICATION FAILED") ||
                                feedState.connectionStatus == FeedConnectionStatus.SUBSCRIPTION_REQUIRED ||
                                feedState.connectionStatus == FeedConnectionStatus.AUTHENTICATION_FAILED
                            Surface(
                                color = if (isBlockedSubOrAuth) ext.sellContainer else ext.warningContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = oc.statusMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isBlockedSubOrAuth) ext.sell else ext.warning,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        } else {
                            Column(modifier = Modifier.horizontalScroll(hScroll)) {
                                // Table Header
                                Row(
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                                        .padding(vertical = 6.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ChainHeaderCell("CE VOL", 68)
                                    ChainHeaderCell("CE OI", 72)
                                    ChainHeaderCell("CHG OI", 68)
                                    ChainHeaderCell("IV%", 52)
                                    ChainHeaderCell("BID/ASK", 88)
                                    ChainHeaderCell("CE LTP", 68)
                                    ChainHeaderCell("STRIKE", 78)
                                    ChainHeaderCell("PE LTP", 68)
                                    ChainHeaderCell("BID/ASK", 88)
                                    ChainHeaderCell("IV%", 52)
                                    ChainHeaderCell("CHG OI", 68)
                                    ChainHeaderCell("PE OI", 72)
                                    ChainHeaderCell("PE VOL", 68)
                                }
                                HorizontalDivider()
                                displayedStrikes.forEach { st ->
                                    val isAtm = atmStrike != null && st.strikePrice == atmStrike
                                    OptionChainStrikeRow(strike = st, isAtm = isAtm)
                                    HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.45f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Futures Intelligence & Contract Summary
        futures?.let { fut ->
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("FUTURES INTELLIGENCE • ${fut.symbol}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            DataFreshnessChip(fut.freshness)
                        }
                        Text("Spot Reference: ${fut.spotPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "UNAVAILABLE"}  |  Lot: ${fut.contractLotSize ?: "N/A"}", style = SignaloraMonoSmall)
                        Text(
                            text = "Contract Price: ${fut.contractPrice?.let { "₹$it" } ?: "UNAVAILABLE"}  |  Basis: ${fut.basis ?: "N/A"} (${futuresReport?.basisPct?.let { "$it%" } ?: "N/A"})  |  ${futuresReport?.costOfCarryState?.label ?: "UNAVAILABLE"}",
                            style = SignaloraMonoSmall
                        )
                        Text("OI: ${fut.openInterest ?: "N/A"}  •  Chg OI: ${fut.changeInOi ?: "N/A"}  •  ${futuresReport?.oiPriceSummary ?: fut.buildup.label}", style = MaterialTheme.typography.bodySmall)
                        Text("Rollover: ${futuresReport?.rolloverRiskLabel ?: fut.expiryIst}", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue)
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                            Text(fut.statusMessage, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
            }
        }

        // 5. All Supported Indices Comparison List
        if (optionEvals.isNotEmpty()) {
            item {
                Text("ALL SUPPORTED INDEX OPTIONS COMPARISON (6 INDICES)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(optionEvals, key = { it.indexSymbol }) { eval ->
                IndexOptionEvaluationCard(
                    eval = eval,
                    onSelectIndex = { viewModel.loadDerivatives(eval.indexSymbol) },
                    onSaveValidated = { sig -> viewModel.recordSignalManually(sig) }
                )
            }
        }
    }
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
