package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.market.IndianMarketCatalog
import com.example.domain.analysis.AutomaticExitUpdate
import com.example.domain.analysis.CeVsPeAnalytics
import com.example.domain.analysis.FnoDashboardBundle
import com.example.domain.analysis.SingleBestFnoSignal
import com.example.domain.analysis.StrikeMoneynessTag
import com.example.domain.analysis.TechnicalIndicatorEngine
import com.example.domain.model.DataFreshness
import com.example.domain.model.FeedConnectionDashboardState
import com.example.domain.model.FuturesContract
import com.example.domain.model.FuturesIntelligenceReport
import com.example.domain.model.MarketQuote
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.SignalRecordDoc
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.DataSourceTimestampStrip
import com.example.ui.components.FinancialCandlestickChart
import com.example.ui.components.TerminalGlassCard
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoMedium
import com.example.ui.theme.SignaloraMonoSmall
import java.util.Locale
import kotlin.math.abs

/**
 * Full Institutional CE / STRIKE / PE Option Chain Terminal View with:
 * - Index & NSE F&O stock switcher
 * - Expiry selector
 * - Strike search + ALL/ITM/ATM/OTM filters
 * - Side-by-side CE/PE OI, Change OI, Volume, IV%, Bid/Ask Price & Qty, LTP, ATM highlighting, ITM/OTM tags
 * - Honest FEED NOT CONNECTED state when live feed is unavailable
 * - Futures contract summary
 */
@Composable
fun OptionChainTerminalView(
    selectedSymbol: String,
    selectedExpiry: String?,
    bundle: FnoDashboardBundle,
    optionChain: OptionChainSnapshot?,
    futures: FuturesContract?,
    futuresReport: FuturesIntelligenceReport?,
    feedState: FeedConnectionDashboardState,
    onSelectUnderlying: (String) -> Unit,
    onSelectExpiry: (String?) -> Unit,
    onReconnectFeed: () -> Unit,
    onSaveSingleBestSignal: (SingleBestFnoSignal) -> Unit,
    onAskAiAssistant: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    var strikeFilter by remember { mutableStateOf("ALL") }
    var showGreeksColumns by remember { mutableStateOf(true) }
    var strikeSearchQuery by remember { mutableStateOf("") }
    val fnoSymbols = remember {
        (IndianMarketCatalog.optionIndices + IndianMarketCatalog.fnoEquityUnderlyings).distinct()
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.testTag("fno_option_chain_list")
    ) {
        // 1. Underlying Switcher Strip (NIFTY, BANKNIFTY, FINNIFTY, SENSEX, MIDCPNIFTY, BANKEX + NSE F&O Stocks)
        item(key = "underlying_switcher") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "F&O OPTION CHAIN (CE / PE) • NSE & BSE",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.electricBlue,
                    fontWeight = FontWeight.ExtraBold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(fnoSymbols, key = { it }) { sym ->
                        FilterChip(
                            selected = selectedSymbol == sym,
                            onClick = { onSelectUnderlying(sym) },
                            label = { Text(sym, fontWeight = if (selectedSymbol == sym) FontWeight.Bold else FontWeight.Medium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ext.electricBlue,
                                selectedLabelColor = PureWhite
                            ),
                            modifier = Modifier.testTag("fno_sym_$sym")
                        )
                    }
                }
            }
        }

        // 2. Feed Health, Latency & Data Freshness Strip
        item(key = "feed_health") {
            val tickOrSync = if (feedState.ticksReceivedCount > 0) {
                "Tick ${feedState.lastReceivedTickIst} • ${feedState.lastLatencyMs} ms"
            } else {
                "${optionChain?.timestampIst ?: bundle.evaluatedAtIst} • ${feedState.lastLatencyMs} ms"
            }
            DataSourceTimestampStrip(
                sourceLabel = "${feedState.providerName} (${feedState.connectionStatus.label})",
                timestampIst = tickOrSync,
                statusColor = if (bundle.feedConnected) ext.buy else ext.warning,
                isLive = bundle.feedConnected,
                modifier = Modifier.testTag("fno_feed_health_banner")
            )
        }

        // 3. Single Best F&O Signal Summary Card
        item(key = "single_best_signal") {
            FnoSingleSignalHeroCard(
                signal = bundle.singleBestSignal,
                dataSourceLabel = feedState.providerName,
                onSaveSignalToHistory = onSaveSingleBestSignal,
                onOpenOptionChain = { sym -> onSelectUnderlying(sym) },
                onAskAiAssistant = onAskAiAssistant,
                onReconnectFeed = onReconnectFeed
            )
        }

        // 4. Full CE / STRIKE / PE Option Chain Table Card
        item(key = "option_chain_table") {
            val oc = optionChain
            val strikes = oc?.strikes.orEmpty()
            val atmStrike = bundle.atmStrike
            val filteredStrikes = remember(strikes, atmStrike, strikeFilter, strikeSearchQuery) {
                val byQuery = if (strikeSearchQuery.isBlank()) {
                    strikes
                } else {
                    val q = strikeSearchQuery.trim()
                    strikes.filter { it.strikePrice.toInt().toString().contains(q) }
                }
                when (strikeFilter) {
                    "ATM" -> if (atmStrike == null) byQuery.take(7) else {
                        val idx = byQuery.indexOfFirst { abs(it.strikePrice - atmStrike) < 1.0 }.coerceAtLeast(0)
                        val from = (idx - 3).coerceAtLeast(0)
                        val to = (idx + 4).coerceAtMost(byQuery.size)
                        byQuery.subList(from, to)
                    }
                    "ITM" -> if (atmStrike == null) byQuery else byQuery.filter { it.strikePrice <= atmStrike }
                    "OTM" -> if (atmStrike == null) byQuery else byQuery.filter { it.strikePrice >= atmStrike }
                    else -> byQuery
                }.take(24)
            }
            val hScroll = rememberScrollState()

            TerminalGlassCard(
                accentColor = ext.optionsPurple,
                cornerRadius = 18.dp,
                contentPadding = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("option_chain_card")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "OPTION CHAIN • ${oc?.underlyingSymbol ?: selectedSymbol}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "Expiry: ${oc?.expiryDateIst ?: "UNAVAILABLE"} • ${oc?.timestampIst ?: bundle.evaluatedAtIst}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DataFreshnessChip(oc?.freshness ?: DataFreshness.UNAVAILABLE)
                    }

                    // Spot / PCR / Max Pain / VIX / Lot Summary Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(ext.elevatedSurface.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        CompactStat("SPOT", oc?.spotPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "N/A", ext.electricBlue)
                        CompactStat("PCR", bundle.ceVsPeAnalytics.pcr?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A", ext.optionsPurple)
                        CompactStat("MAX PAIN", oc?.maxPainStrike?.toInt()?.toString() ?: "N/A", ext.cyan)
                        CompactStat("LOT", oc?.contractLotSize?.toString() ?: "N/A", MaterialTheme.colorScheme.onSurface)
                    }

                    // Expiry Selector Chips
                    oc?.takeIf { it.availableExpiries.isNotEmpty() }?.let { chain ->
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(chain.availableExpiries) { exp ->
                                val active = (selectedExpiry ?: chain.expiryDateIst) == exp
                                FilterChip(
                                    selected = active,
                                    onClick = { onSelectExpiry(exp) },
                                    label = { Text(exp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ext.optionsPurple,
                                        selectedLabelColor = PureWhite
                                    )
                                )
                            }
                        }
                    }

                    // Strike Search Box + ITM/ATM/OTM Filter Chips + Greeks Source Badge
                    OutlinedTextField(
                        value = strikeSearchQuery,
                        onValueChange = { strikeSearchQuery = it },
                        placeholder = { Text("Search strike price (e.g. 24500, 52000)...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search strike") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("option_chain_strike_search")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(listOf("ALL", "ITM", "ATM", "OTM")) { mode ->
                                FilterChip(
                                    selected = strikeFilter == mode,
                                    onClick = { strikeFilter = mode },
                                    label = { Text(mode) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ext.electricBlue,
                                        selectedLabelColor = PureWhite
                                    )
                                )
                            }
                            item(key = "toggle_greeks_cols") {
                                FilterChip(
                                    selected = showGreeksColumns,
                                    onClick = { showGreeksColumns = !showGreeksColumns },
                                    label = { Text("Greeks") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ext.optionsPurple,
                                        selectedLabelColor = PureWhite
                                    ),
                                    modifier = Modifier.testTag("option_chain_greeks_toggle")
                                )
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Surface(
                            color = ext.optionsPurpleContainer,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .border(1.dp, ext.optionsPurple.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .testTag("option_greeks_source_badge")
                        ) {
                            Text(
                                text = "Greeks: ${(oc?.greeksSource ?: bundle.ceVsPeAnalytics.greeksSource).label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.optionsPurple,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Side-by-Side CE | STRIKE | PE Table OR Honest FEED NOT CONNECTED state
                    if (strikes.isEmpty()) {
                        Surface(
                            color = ext.warningContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ext.warning.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.CloudOff, contentDescription = null, tint = ext.warning, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "LIVE DATA NOT CONNECTED — OPTION CHAIN UNAVAILABLE",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = ext.warning
                                    )
                                }
                                Text(
                                    text = oc?.statusMessage
                                        ?: "LIVE DATA NOT CONNECTED. In FREE MODE, import a validated CE/PE Option Chain CSV in Data & CSV. Signalora AI never fabricates option-chain strikes or prices.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                OutlinedButton(
                                    onClick = onReconnectFeed,
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Refresh Status")
                                }
                            }
                        }
                    } else {
                        // CE / PE Side Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("◄ CALLS (CE)", style = MaterialTheme.typography.labelSmall, color = ext.buy, fontWeight = FontWeight.ExtraBold)
                            Text("STRIKE (ATM ★)", style = MaterialTheme.typography.labelSmall, color = ext.electricBlue, fontWeight = FontWeight.ExtraBold)
                            Text("PUTS (PE) ►", style = MaterialTheme.typography.labelSmall, color = ext.sell, fontWeight = FontWeight.ExtraBold)
                        }

                        Column(modifier = Modifier.horizontalScroll(hScroll)) {
                            Row(
                                modifier = Modifier
                                    .background(ext.elevatedSurface, RoundedCornerShape(8.dp))
                                    .padding(vertical = 7.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TableHeaderCell("CE TAG", 48)
                                if (showGreeksColumns) {
                                    TableHeaderCell("CE Δ", 48)
                                    TableHeaderCell("CE Γ", 54)
                                    TableHeaderCell("CE Θ", 52)
                                    TableHeaderCell("CE ν", 48)
                                }
                                TableHeaderCell("CE VOL", 64)
                                TableHeaderCell("CE OI", 66)
                                TableHeaderCell("CHG OI", 64)
                                TableHeaderCell("IV%", 50)
                                TableHeaderCell("BID/ASK (QTY)", 106)
                                TableHeaderCell("CE LTP", 66)
                                TableHeaderCell("STRIKE", 84)
                                TableHeaderCell("PE LTP", 66)
                                TableHeaderCell("BID/ASK (QTY)", 106)
                                TableHeaderCell("IV%", 50)
                                TableHeaderCell("CHG OI", 64)
                                TableHeaderCell("PE OI", 66)
                                TableHeaderCell("PE VOL", 64)
                                if (showGreeksColumns) {
                                    TableHeaderCell("PE Δ", 48)
                                    TableHeaderCell("PE Γ", 54)
                                    TableHeaderCell("PE Θ", 52)
                                    TableHeaderCell("PE ν", 48)
                                }
                                TableHeaderCell("PE TAG", 48)
                            }
                            HorizontalDivider(color = ext.cardBorder)
                            filteredStrikes.forEach { st ->
                                val isAtm = atmStrike != null && abs(st.strikePrice - atmStrike) < 1.0
                                val (ceTag, peTag) = bundle.strikeMoneynessMap[st.strikePrice]
                                    ?: (StrikeMoneynessTag.OTM to StrikeMoneynessTag.OTM)
                                OptionChainTerminalRow(
                                    strike = st,
                                    isAtm = isAtm,
                                    ceTag = ceTag,
                                    peTag = peTag,
                                    showGreeksColumns = showGreeksColumns
                                )
                                HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.42f))
                            }
                        }
                    }
                }
            }
        }

        // 5. Futures Contract Intelligence Card
        futures?.let { fut ->
            item(key = "futures_card") {
                TerminalGlassCard(
                    accentColor = ext.electricBlue,
                    cornerRadius = 16.dp,
                    contentPadding = 14.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("EQUITY / INDEX FUTURES • ${fut.symbol}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            DataFreshnessChip(fut.freshness)
                        }
                        Text(
                            text = "Futures: ${fut.contractPrice?.let { "₹${fmt2(it)}" } ?: "N/A"}  |  Spot: ${fut.spotPrice?.let { "₹${fmt2(it)}" } ?: "N/A"}  |  Basis: ${fut.basis?.let { fmt2(it) } ?: "N/A"} (${futuresReport?.basisPct?.let { "${fmt2(it)}%" } ?: "N/A"})",
                            style = SignaloraMonoSmall
                        )
                        Text(
                            text = "OI: ${fmtCompact(fut.openInterest)}  •  Chg OI: ${fmtSigned(fut.changeInOi)}  •  Vol: ${fmtCompact(fut.volume)}  •  Lot: ${fut.contractLotSize ?: "N/A"}",
                            style = SignaloraMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${futuresReport?.oiPriceSummary ?: fut.buildup.label} • ${futuresReport?.costOfCarryState?.label ?: fut.expiryIst}",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.electricBlue
                        )
                    }
                }
            }
        }
    }
}

/**
 * Purple-accented AI ANALYTICS Dashboard:
 * - PCR Dashboard
 * - OI Buildup Visualization (CE vs PE, Put Writing vs Call Writing, Long Buildup / Short Covering)
 * - IV Analysis (Call IV, Put IV, IV Skew, India VIX)
 * - Option Greeks (Delta, Gamma, Theta, Vega)
 * - Support & Resistance (Max PE OI / Max CE OI / VWAP / Technical S1/R1)
 * - Live Market Trend Chart (real fetched OHLC candles)
 * - Signal History & Entry/Exit Tracking
 */
@Composable
fun AiOptionAnalyticsView(
    selectedSymbol: String,
    bundle: FnoDashboardBundle,
    selectedQuote: MarketQuote?,
    feedState: FeedConnectionDashboardState,
    recentSignals: List<SignalRecordDoc>,
    exitAlerts: List<AutomaticExitUpdate>,
    onSelectUnderlying: (String) -> Unit,
    onOpenSignalHistory: () -> Unit,
    onOpenFullChart: (String) -> Unit
) {
    val ext = LocalSignaloraColors.current
    val analytics: CeVsPeAnalytics = bundle.ceVsPeAnalytics
    val fnoSymbols = remember {
        (IndianMarketCatalog.optionIndices + IndianMarketCatalog.fnoEquityUnderlyings.take(8)).distinct()
    }
    val indicators = remember(selectedQuote) {
        if (selectedQuote != null && selectedQuote.candles.size >= 15) {
            TechnicalIndicatorEngine.analyzeAll(selectedQuote.candles)
        } else null
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.testTag("fno_ai_analytics_list")
    ) {
        item(key = "analytics_switcher") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "AI OPTIONS ANALYTICS • CE vs PE INTELLIGENCE",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.optionsPurple,
                    fontWeight = FontWeight.ExtraBold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(fnoSymbols, key = { it }) { sym ->
                        FilterChip(
                            selected = selectedSymbol == sym,
                            onClick = { onSelectUnderlying(sym) },
                            label = { Text(sym) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ext.optionsPurple,
                                selectedLabelColor = PureWhite
                            )
                        )
                    }
                }
                DataSourceTimestampStrip(
                    sourceLabel = "${feedState.providerName} • ${analytics.underlyingSymbol}",
                    timestampIst = selectedQuote?.exchangeTimestampIst ?: bundle.evaluatedAtIst,
                    statusColor = if (analytics.hasLiveOptionChain) ext.optionsPurple else ext.warning,
                    isLive = analytics.hasLiveOptionChain
                )
            }
        }

        // 1. PCR Dashboard Card (Purple Glass)
        item(key = "pcr_dashboard") {
            val totalOi = (analytics.totalCallOi + analytics.totalPutOi).coerceAtLeast(1L)
            val putRatio = (analytics.totalPutOi.toFloat() / totalOi.toFloat()).coerceIn(0f, 1f)
            TerminalGlassCard(
                accentColor = ext.optionsPurple,
                cornerRadius = 18.dp,
                contentPadding = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fno_ce_pe_analytics_card")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("PCR DASHBOARD • ${analytics.underlyingSymbol}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = ext.optionsPurple)
                        Surface(
                            color = ext.optionsPurpleContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = analytics.pcr?.let { "PCR ${fmt2(it)}" } ?: "PCR N/A",
                                style = SignaloraMonoMedium,
                                color = ext.optionsPurple,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(analytics.pcrBias, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)

                    // Visual Put vs Call OI Ratio Bar
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("PUT OI: ${fmtCompact(analytics.totalPutOi)}", style = SignaloraMonoSmall, color = ext.buy, fontWeight = FontWeight.Bold)
                            Text("CALL OI: ${fmtCompact(analytics.totalCallOi)}", style = SignaloraMonoSmall, color = ext.sell, fontWeight = FontWeight.Bold)
                        }
                        LinearProgressIndicator(
                            progress = { if (analytics.hasLiveOptionChain) putRatio else 0.5f },
                            color = ext.buy,
                            trackColor = ext.sell.copy(alpha = 0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(9.dp)
                                .clip(RoundedCornerShape(5.dp))
                        )
                    }
                }
            }
        }

        // 2. OI Buildup Visualization & Institutional Flow Card
        item(key = "oi_buildup") {
            TerminalGlassCard(
                accentColor = ext.optionsPurple,
                cornerRadius = 18.dp,
                contentPadding = 14.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("OI BUILDUP & WRITING VISUALIZATION", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = ext.optionsPurple)
                    Text(analytics.oiBuildupInterpretation, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnalyticsStatTile(
                            title = "CALL SIDE (CE)",
                            primary = "ChgOI ${fmtSigned(analytics.totalCallChangeOi)}",
                            secondary = "${analytics.dominantCallActivity} • Vol ${fmtCompact(analytics.totalCallVolume)}",
                            accent = ext.sell,
                            modifier = Modifier.weight(1f)
                        )
                        AnalyticsStatTile(
                            title = "PUT SIDE (PE)",
                            primary = "ChgOI ${fmtSigned(analytics.totalPutChangeOi)}",
                            secondary = "${analytics.dominantPutActivity} • Vol ${fmtCompact(analytics.totalPutVolume)}",
                            accent = ext.buy,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Surface(
                        color = ext.elevatedSurface.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = analytics.institutionalActivityNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        // 3. IV Analysis & Option Greeks (Delta, Gamma, Theta, Vega)
        item(key = "iv_and_greeks") {
            TerminalGlassCard(
                accentColor = ext.optionsPurple,
                cornerRadius = 18.dp,
                contentPadding = 14.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("IV ANALYSIS & OPTION GREEKS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = ext.optionsPurple)
                        Text(analytics.greeksSource.label, style = MaterialTheme.typography.labelSmall, color = ext.cyan, fontWeight = FontWeight.Bold)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnalyticsStatTile(
                            title = "AVG CALL IV",
                            primary = analytics.avgCallIv?.let { "${fmt2(it)}%" } ?: "N/A",
                            secondary = "ATM Strike ${analytics.atmStrike?.toInt() ?: "N/A"}",
                            accent = ext.electricBlue,
                            modifier = Modifier.weight(1f)
                        )
                        AnalyticsStatTile(
                            title = "AVG PUT IV",
                            primary = analytics.avgPutIv?.let { "${fmt2(it)}%" } ?: "N/A",
                            secondary = "Skew ${analytics.ivSkewPct?.let { "${if (it >= 0) "+" else ""}${fmt2(it)}%" } ?: "N/A"}",
                            accent = ext.optionsPurple,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    val ceG = analytics.atmCallGreeks
                    val peG = analytics.atmPutGreeks
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnalyticsStatTile(
                            title = "ATM CE GREEKS",
                            primary = "Δ ${ceG?.delta?.let { fmt2(it) } ?: "N/A"}  Θ ${ceG?.theta?.let { fmt2(it) } ?: "N/A"}",
                            secondary = "Γ ${ceG?.gamma?.let { fmt4(it) } ?: "N/A"}  ν ${ceG?.vega?.let { fmt2(it) } ?: "N/A"}",
                            accent = ext.buy,
                            modifier = Modifier.weight(1f)
                        )
                        AnalyticsStatTile(
                            title = "ATM PE GREEKS",
                            primary = "Δ ${peG?.delta?.let { fmt2(it) } ?: "N/A"}  Θ ${peG?.theta?.let { fmt2(it) } ?: "N/A"}",
                            secondary = "Γ ${peG?.gamma?.let { fmt4(it) } ?: "N/A"}  ν ${peG?.vega?.let { fmt2(it) } ?: "N/A"}",
                            accent = ext.sell,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 4. Support & Resistance + VWAP + Market Trend & Momentum
        item(key = "sr_and_trend") {
            TerminalGlassCard(
                accentColor = ext.electricBlue,
                cornerRadius = 18.dp,
                contentPadding = 14.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("SUPPORT, RESISTANCE & MARKET TREND", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = ext.electricBlue)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnalyticsStatTile(
                            title = "SUPPORT (PE OI)",
                            primary = analytics.supportLevel?.let { "₹${fmt1(it)}" } ?: "N/A",
                            secondary = "Put Writing Floor",
                            accent = ext.buy,
                            modifier = Modifier.weight(1f)
                        )
                        AnalyticsStatTile(
                            title = "VWAP",
                            primary = analytics.vwapLevel?.let { "₹${fmt1(it)}" } ?: "N/A",
                            secondary = "Intraday Pivot",
                            accent = ext.electricBlue,
                            modifier = Modifier.weight(1f)
                        )
                        AnalyticsStatTile(
                            title = "RESISTANCE (CE OI)",
                            primary = analytics.resistanceLevel?.let { "₹${fmt1(it)}" } ?: "N/A",
                            secondary = "Call Writing Cap",
                            accent = ext.sell,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text("Trend: ${analytics.trendLabel}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Text("Momentum: ${analytics.momentumLabel}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Liquidity: ${analytics.liquiditySummary}", style = MaterialTheme.typography.labelSmall, color = ext.cyan)
                }
            }
        }

        // 5. Live Market Trend Chart (Real Fetched OHLC Candles)
        item(key = "live_trend_chart") {
            TerminalGlassCard(
                accentColor = ext.electricBlue,
                cornerRadius = 18.dp,
                contentPadding = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fno_live_trend_chart_card")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("MARKET TREND CHART (5m) • $selectedSymbol", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                        OutlinedButton(onClick = { onOpenFullChart(selectedSymbol) }) {
                            Text("Full Chart")
                        }
                    }
                    if (selectedQuote != null && selectedQuote.candles.size >= 5) {
                        FinancialCandlestickChart(
                            candles = selectedQuote.candles,
                            indicators = indicators,
                            showCandles = true,
                            showEmaOverlay = true,
                            showVwapOverlay = true,
                            showSupportResistance = true,
                            showEma20Overlay = true,
                            showSupertrendOverlay = true
                        )
                        Text(
                            text = "Chart Source: ${selectedQuote.sourceLabel} • Last bar: ${selectedQuote.exchangeTimestampIst}",
                            style = SignaloraMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Surface(
                            color = ext.elevatedSurface,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "OHLC trend candles unavailable for $selectedSymbol. Refresh market data when feed is connected.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // 6. Signal History & Entry/Exit Tracking Card
        item(key = "signal_tracking") {
            TerminalGlassCard(
                accentColor = ext.electricBlue,
                cornerRadius = 18.dp,
                contentPadding = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fno_signal_tracking_card")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ENTRY / EXIT TRACKING & HISTORY", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                        OutlinedButton(onClick = onOpenSignalHistory) {
                            Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("All History")
                        }
                    }
                    if (exitAlerts.isNotEmpty()) {
                        val latest = exitAlerts.first()
                        Surface(color = ext.sellContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "EXIT ALERT • ${latest.symbol}: ${latest.exitReason} (${latest.timestampIst})",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.sell,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    if (recentSignals.isEmpty()) {
                        Text(
                            text = "No manually recorded signals yet. Save a confirmed Single Best Signal to track Entry, Stop-Loss, and Targets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        recentSignals.take(4).forEach { rec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(ext.elevatedSurface.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${rec.symbol} • ${rec.signalType}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "Entry ₹${fmt2(rec.entryLow)} | SL ₹${fmt2(rec.stopLoss)} | T1 ₹${fmt2(rec.target1)}",
                                        style = SignaloraMonoSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = rec.status,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (rec.status.contains("TARGET")) ext.buy else if (rec.status.contains("STOP")) ext.sell else ext.electricBlue
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionChainTerminalRow(
    strike: OptionChainStrike,
    isAtm: Boolean,
    ceTag: StrikeMoneynessTag,
    peTag: StrikeMoneynessTag,
    showGreeksColumns: Boolean = true
) {
    val ext = LocalSignaloraColors.current
    val ceBg = when {
        isAtm -> ext.electricBlue.copy(alpha = 0.16f)
        ceTag == StrikeMoneynessTag.ITM -> ext.buy.copy(alpha = 0.06f)
        else -> Color.Transparent
    }
    val peBg = when {
        isAtm -> ext.electricBlue.copy(alpha = 0.16f)
        peTag == StrikeMoneynessTag.ITM -> ext.optionsPurple.copy(alpha = 0.08f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Calls (CE) Side
        Row(
            modifier = Modifier
                .background(ceBg, RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp))
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MoneynessMiniTag(ceTag, 48)
            if (showGreeksColumns) {
                CellText(strike.callDelta?.let { fmt2(it) } ?: "-", 48, color = ext.optionsPurple)
                CellText(strike.callGamma?.let { fmt4(it) } ?: "-", 54, color = ext.optionsPurple)
                CellText(strike.callTheta?.let { fmt1(it) } ?: "-", 52, color = ext.optionsPurple)
                CellText(strike.callVega?.let { fmt1(it) } ?: "-", 48, color = ext.optionsPurple)
            }
            CellText(fmtCompact(strike.callVolume), 64)
            CellText(fmtCompact(strike.callOi), 66, color = ext.buy)
            CellText(fmtSigned(strike.callChangeOi), 64, color = if ((strike.callChangeOi ?: 0L) >= 0L) ext.buy else ext.sell)
            CellText(strike.callIv?.let { fmt1(it) } ?: "-", 50)
            CellText(fmtBidAskWithQty(strike.callBid, strike.callAsk, strike.callBidQty, strike.callAskQty), 106)
            CellText(strike.callLtp?.let { fmt1(it) } ?: "-", 66, bold = true)
        }

        // Centered Strike Column (ATM Highlighted in Electric Blue)
        Box(
            modifier = Modifier
                .width(84.dp)
                .background(
                    if (isAtm) ext.electricBlue else ext.elevatedSurface,
                    RoundedCornerShape(6.dp)
                )
                .padding(vertical = 6.dp, horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isAtm) "${strike.strikePrice.toInt()} ATM" else "${strike.strikePrice.toInt()}",
                style = SignaloraMonoSmall,
                color = if (isAtm) PureWhite else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
        }

        // Puts (PE) Side
        Row(
            modifier = Modifier
                .background(peBg, RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp))
                .padding(vertical = 6.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CellText(strike.putLtp?.let { fmt1(it) } ?: "-", 66, bold = true)
            CellText(fmtBidAskWithQty(strike.putBid, strike.putAsk, strike.putBidQty, strike.putAskQty), 106)
            CellText(strike.putIv?.let { fmt1(it) } ?: "-", 50)
            CellText(fmtSigned(strike.putChangeOi), 64, color = if ((strike.putChangeOi ?: 0L) >= 0L) ext.buy else ext.sell)
            CellText(fmtCompact(strike.putOi), 66, color = ext.sell)
            CellText(fmtCompact(strike.putVolume), 64)
            if (showGreeksColumns) {
                CellText(strike.putDelta?.let { fmt2(it) } ?: "-", 48, color = ext.optionsPurple)
                CellText(strike.putGamma?.let { fmt4(it) } ?: "-", 54, color = ext.optionsPurple)
                CellText(strike.putTheta?.let { fmt1(it) } ?: "-", 52, color = ext.optionsPurple)
                CellText(strike.putVega?.let { fmt1(it) } ?: "-", 48, color = ext.optionsPurple)
            }
            MoneynessMiniTag(peTag, 48)
        }
    }
}

@Composable
private fun MoneynessMiniTag(tag: StrikeMoneynessTag, widthDp: Int) {
    val ext = LocalSignaloraColors.current
    val fg = when (tag) {
        StrikeMoneynessTag.ATM -> ext.electricBlue
        StrikeMoneynessTag.ITM -> ext.optionsPurple
        StrikeMoneynessTag.OTM -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = tag.label,
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        fontWeight = if (tag == StrikeMoneynessTag.ATM) FontWeight.ExtraBold else FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(widthDp.dp)
    )
}

@Composable
private fun TableHeaderCell(label: String, widthDp: Int) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(widthDp.dp)
    )
}

@Composable
private fun CellText(
    text: String,
    widthDp: Int,
    color: Color = MaterialTheme.colorScheme.onSurface,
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
private fun CompactStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = SignaloraMonoSmall, color = color, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun AnalyticsStatTile(
    title: String,
    primary: String,
    secondary: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    Column(
        modifier = modifier
            .background(ext.elevatedSurface.copy(alpha = 0.72f), RoundedCornerShape(12.dp))
            .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
        Text(primary, style = SignaloraMonoMedium, color = accent, fontWeight = FontWeight.ExtraBold)
        Text(secondary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
private fun fmt4(v: Double): String = String.format(Locale.US, "%.4f", v)

private fun fmtCompact(v: Long?): String = when {
    v == null -> "-"
    abs(v) >= 100_000L -> String.format(Locale.US, "%.1fL", v / 100_000.0)
    abs(v) >= 1_000L -> String.format(Locale.US, "%.1fK", v / 1_000.0)
    else -> "$v"
}

private fun fmtSigned(v: Long?): String = when {
    v == null -> "-"
    v > 0L -> "+${fmtCompact(v)}"
    else -> fmtCompact(v)
}

private fun fmtBidAskWithQty(bid: Double?, ask: Double?, bidQty: Long?, askQty: Long?): String {
    if (bid == null || ask == null) return "-/-"
    val pricePart = "${fmt1(bid)}/${fmt1(ask)}"
    return if (bidQty != null && askQty != null) {
        "$pricePart (${fmtCompact(bidQty)}/${fmtCompact(askQty)})"
    } else pricePart
}
