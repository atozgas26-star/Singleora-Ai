package com.example.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.analysis.AutomaticSignalEngine
import com.example.domain.model.AutomaticScanOutcome
import com.example.domain.model.DailyRiskStatus
import com.example.domain.model.DashboardOptionStatus
import com.example.domain.model.DataFreshness
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.MarketQuote
import com.example.domain.model.NewsEventRiskLevel
import com.example.domain.model.NextBestOptionInsight
import com.example.domain.model.OptionContractType
import com.example.domain.model.TradingSignal
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.IstClockBanner
import com.example.ui.components.SignalBadge
import com.example.ui.components.SignaloraTopHeader
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalIndigo
import com.example.ui.theme.SignaloraMonoLarge
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.viewmodel.SignaloraViewModel
import com.example.ui.viewmodel.UiState
import java.util.Locale

@Composable
fun HomeDashboardScreen(
    viewModel: SignaloraViewModel,
    onOpenSymbol: (String) -> Unit,
    onNavigateOptions: () -> Unit,
    onNavigateOptionsFor: (String) -> Unit = { onNavigateOptions() },
    onNavigateSearch: () -> Unit = {},
    onNavigateProfile: () -> Unit = {},
    onNavigateResearch: () -> Unit = {},
    onNavigateWatchlist: () -> Unit = {},
    onNavigateAiAssistant: () -> Unit,
    onNavigateVisualStudio: () -> Unit,
    onNavigateHistory: () -> Unit,
    onNavigateAlerts: () -> Unit,
    onNavigateScanner: () -> Unit
) {
    val istClock by viewModel.istClockText.collectAsStateWithLifecycle()
    val marketStatus by viewModel.marketStatus.collectAsStateWithLifecycle()
    val quotes by viewModel.marketQuotes.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshingMarket.collectAsStateWithLifecycle()
    val autoSignals by viewModel.autoStockSignals.collectAsStateWithLifecycle()
    val autoScanOutcome by viewModel.autoScanOutcome.collectAsStateWithLifecycle()
    val optionEvals by viewModel.indexOptionEvaluations.collectAsStateWithLifecycle()
    val lastAutoScanIst by viewModel.lastAutoScanIst.collectAsStateWithLifecycle()
    val systemConfig by viewModel.systemConfig.collectAsStateWithLifecycle()
    val telemetry by viewModel.providerTelemetry.collectAsStateWithLifecycle()
    val watchlistsState by viewModel.watchlistsState.collectAsStateWithLifecycle()
    val alerts by viewModel.alerts.collectAsStateWithLifecycle()
    val nextBestOption by viewModel.nextBestOptionInsight.collectAsStateWithLifecycle()
    val dailyRisk by viewModel.dailyRiskStatus.collectAsStateWithLifecycle()
    val eventShield by viewModel.eventShieldStatus.collectAsStateWithLifecycle()
    val isOwnerVerified by viewModel.isOwnerVerified.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    val unreadAlerts = alerts.count { !it.readFlag }
    val benchmarkQuotes = IndianMarketCatalog.defaultBenchmarks.mapNotNull { sym ->
        quotes.firstOrNull { it.instrument.symbol == sym }
    }
    val watchlists = (watchlistsState as? UiState.Success)?.data.orEmpty()
    val equityQuotes = remember(quotes) {
        quotes.filter { !it.instrument.isIndex && it.lastPrice != null && it.changePercent != null }
    }
    val topGainers = remember(equityQuotes) {
        equityQuotes.sortedByDescending { it.changePercent ?: Double.NEGATIVE_INFINITY }.take(5)
    }
    val topLosers = remember(equityQuotes) {
        equityQuotes.sortedBy { it.changePercent ?: Double.POSITIVE_INFINITY }.take(5)
    }
    val mostActive = remember(equityQuotes) {
        equityQuotes.sortedByDescending { it.volume ?: 0L }.take(5)
    }
    var moversTab by remember { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 880.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Stoxkart-style Top Header (Logo, Search, Bell, Profile)
            item {
                SignaloraTopHeader(
                    subtitle = "100% FREE • NSE / BSE / F&O SIGNALS",
                    unreadAlerts = unreadAlerts,
                    onRefresh = { viewModel.refreshMarketData() },
                    onSearch = onNavigateSearch,
                    onAlerts = onNavigateAlerts,
                    onProfile = onNavigateProfile
                )
            }

            if (isRefreshing) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            // 2. IST Market Clock Strip
            item {
                IstClockBanner(istClock = istClock, marketStatus = marketStatus)
            }

            // 3. Indices & Market Movement Cards (NIFTY 50, BANK NIFTY, SENSEX, FINNIFTY, MIDCPNIFTY)
            item {
                SectionHeaderRow(
                    title = "MARKET INDICES",
                    actionLabel = "All Charts",
                    onAction = { onOpenSymbol("NIFTY50") }
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (benchmarkQuotes.isEmpty()) {
                        items(IndianMarketCatalog.defaultBenchmarks) { sym ->
                            val inst = IndianMarketCatalog.findBySymbol(sym)!!
                            SignaloraIndexCard(
                                quote = MarketQuote(
                                    instrument = inst,
                                    lastPrice = null,
                                    open = null,
                                    high = null,
                                    low = null,
                                    previousClose = null,
                                    volume = null,
                                    changePercent = null,
                                    exchangeTimestampEpochSec = null,
                                    exchangeTimestampIst = "Syncing...",
                                    fetchedAtIst = istClock,
                                    freshness = DataFreshness.UNAVAILABLE,
                                    sourceLabel = "Syncing"
                                ),
                                onClick = { onOpenSymbol(sym) }
                            )
                        }
                    } else {
                        items(benchmarkQuotes, key = { it.instrument.symbol }) { q ->
                            SignaloraIndexCard(quote = q, onClick = { onOpenSymbol(q.instrument.symbol) })
                        }
                    }
                }
            }

            // 4. F&O and Stocks Quick Navigation Strip (Stoxkart-style icon grid)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        QuickNavPill(
                            label = "F&O Chain",
                            icon = Icons.Default.CandlestickChart,
                            onClick = onNavigateOptions,
                            modifier = Modifier.weight(1f).testTag("home_options_tile")
                        )
                        QuickNavPill(
                            label = "Stocks",
                            icon = Icons.Default.Radar,
                            onClick = onNavigateScanner,
                            modifier = Modifier.weight(1f)
                        )
                        QuickNavPill(
                            label = "AI Desk",
                            icon = Icons.Default.AutoAwesome,
                            onClick = onNavigateAiAssistant,
                            modifier = Modifier.weight(1f).testTag("home_ai_assistant_tile")
                        )
                        QuickNavPill(
                            label = "Studio",
                            icon = Icons.Default.Brush,
                            onClick = onNavigateVisualStudio,
                            modifier = Modifier.weight(1f).testTag("home_visual_studio_tile")
                        )
                    }
                }
            }

            // 5. Market Overview + Capital Protection + Event Shield Compact Card
            item {
                MarketOverviewCompactCard(
                    niftyQuote = benchmarkQuotes.firstOrNull { it.instrument.symbol == "NIFTY50" },
                    autoScanOutcome = autoScanOutcome,
                    eventShield = eventShield,
                    dailyRisk = dailyRisk,
                    lastScanIst = lastAutoScanIst,
                    isEnginePaused = systemConfig.signalEnginePaused,
                    isPrivateTestingBlocked = systemConfig.privateOwnerTestingMode && !isOwnerVerified,
                    isLicensedFeed = telemetry.providerMode == "LICENSED_PROXY" && telemetry.endpointConfigured,
                    isLegalReady = systemConfig.legalComplianceVerified &&
                        systemConfig.sebiApprovalActive &&
                        systemConfig.privacyPolicyReviewed &&
                        systemConfig.termsReviewed &&
                        systemConfig.securityTested,
                    onViewHistory = onNavigateHistory
                )
            }

            // 6. Research Recommendations Preview (Single Best Stock + Option)
            item {
                SectionHeaderRow(
                    title = "RESEARCH • SINGLE BEST PICK",
                    actionLabel = "Open Research",
                    onAction = onNavigateResearch
                )
                Spacer(Modifier.height(6.dp))
                ResearchPreviewCard(
                    insight = nextBestOption,
                    outcome = autoScanOutcome,
                    fallbackSignal = autoSignals.firstOrNull(),
                    onOpenResearch = onNavigateResearch,
                    onInspectSymbol = { sym -> onOpenSymbol(sym) }
                )
            }

            // 7. Watchlist Preview Card
            item {
                SectionHeaderRow(
                    title = "WATCHLIST PREVIEW",
                    actionLabel = "All Lists",
                    onAction = onNavigateWatchlist
                )
                Spacer(Modifier.height(6.dp))
                WatchlistPreviewCard(
                    watchlists = watchlists,
                    quotes = quotes,
                    onOpenSymbol = onOpenSymbol,
                    onOpenWatchlist = onNavigateWatchlist
                )
            }

            // 8. Top Gainers, Top Losers & Most Active Stocks (Tabbed Stoxkart Movers Card)
            item {
                SectionHeaderRow(
                    title = "MARKET MOVERS (NSE / BSE)",
                    actionLabel = "Full Scanner",
                    onAction = onNavigateScanner
                )
                Spacer(Modifier.height(6.dp))
                MarketMoversCard(
                    selectedTab = moversTab,
                    onSelectTab = { moversTab = it },
                    gainers = topGainers,
                    losers = topLosers,
                    mostActive = mostActive,
                    onOpenSymbol = onOpenSymbol
                )
            }

            // 9. Option Chain 5-Index Shortcuts (NIFTY, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX)
            item {
                SectionHeaderRow(
                    title = "OPTION CHAIN SHORTCUTS",
                    actionLabel = "Option Chain",
                    onAction = onNavigateOptions
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val evalMap = optionEvals.associateBy { it.indexSymbol }
                    items(IndianMarketCatalog.optionIndices) { idxSym ->
                        OptionChainShortcutCard(
                            indexSymbol = idxSym,
                            eval = evalMap[idxSym],
                            onClick = { onNavigateOptionsFor(idxSym) }
                        )
                    }
                }
            }

            // 10. Event Shield & Signals-Only Compliance Footer
            item {
                EventShieldCompactCard(eventShield = eventShield)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Signals & paper-tracking analytics only — zero broker order execution, zero customer funds, zero guaranteed profits. Live actionable publishing requires legal compliance & licensed data.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "$actionLabel ›",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = ext.electricBlue,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onAction)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SignaloraIndexCard(quote: MarketQuote, onClick: () -> Unit) {
    val ext = LocalSignaloraColors.current
    val chg = quote.changePercent
    val chgColor = when {
        chg == null -> ext.hold
        chg >= 0 -> ext.buy
        else -> ext.sell
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .width(172.dp)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = quote.instrument.symbol,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                DataFreshnessChip(freshness = quote.freshness)
            }
            Text(
                text = quote.lastPrice?.let { String.format(Locale.US, "%,.2f", it) } ?: "UNAVAILABLE",
                style = SignaloraMonoLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = chg?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.2f", it)}% • ${quote.instrument.exchange.name}" }
                    ?: "${quote.instrument.exchange.name} • Offline",
                style = SignaloraMonoSmall,
                color = chgColor,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun QuickNavPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(ext.royalIndigo.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = ext.royalIndigo, modifier = Modifier.size(22.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MarketOverviewCompactCard(
    niftyQuote: MarketQuote?,
    autoScanOutcome: AutomaticScanOutcome,
    eventShield: EventShieldStatus,
    dailyRisk: DailyRiskStatus,
    lastScanIst: String,
    isEnginePaused: Boolean,
    isPrivateTestingBlocked: Boolean,
    isLicensedFeed: Boolean,
    isLegalReady: Boolean,
    onViewHistory: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val breadthText = when {
        niftyQuote?.changePercent == null -> "Awaiting live/delayed NSE feed"
        niftyQuote.changePercent > 0.35 -> "Bullish Market Breadth (+${fmt(niftyQuote.changePercent)}%)"
        niftyQuote.changePercent < -0.35 -> "Bearish Market Pressure (${fmt(niftyQuote.changePercent)}%)"
        else -> "Range-Bound Consolidation (${fmt(niftyQuote.changePercent)}%)"
    }
    val riskProgress = (dailyRisk.usedDailyRiskPct / dailyRisk.maxDailyRiskPct.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
    val badgeText = when {
        isPrivateTestingBlocked -> "PRIVATE OWNER TESTING"
        isEnginePaused -> "ENGINE PAUSED"
        autoScanOutcome.isAutoPausedByProtection -> autoScanOutcome.status.label
        !isLegalReady -> "COMPLIANCE GATE PENDING"
        isLicensedFeed -> "LICENSED LIVE ENGINE"
        else -> "DELAYED PUBLIC FEED"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .testTag("daily_loss_protection_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(RoyalIndigo, ElectricBlue)))
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "MARKET OVERVIEW & ENGINE",
                            style = MaterialTheme.typography.labelSmall,
                            color = PureWhite.copy(alpha = 0.85f),
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            color = PureWhite.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = PureWhite,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = breadthText,
                        style = MaterialTheme.typography.titleMedium,
                        color = PureWhite,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = lastScanIst,
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite.copy(alpha = 0.88f)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Daily Risk Cap (${fmt(dailyRisk.usedDailyRiskPct)}% / ${fmt(dailyRisk.maxDailyRiskPct)}%)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (dailyRisk.isDailyCapReached) ext.sell else ext.buy
                    )
                    Text(
                        text = "Cap ₹${String.format(Locale.US, "%,.0f", dailyRisk.userCapitalInr)}",
                        style = SignaloraMonoSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { riskProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (dailyRisk.isDailyCapReached) ext.sell else ext.buy
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "SL Hits Today: ${dailyRisk.stopLossHitsTodayCount} • Event Shield: ${eventShield.riskLevel.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Performance ›",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.electricBlue,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onViewHistory).padding(2.dp).testTag("home_history_tile")
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun ResearchPreviewCard(
    insight: NextBestOptionInsight,
    outcome: AutomaticScanOutcome,
    fallbackSignal: TradingSignal?,
    onOpenResearch: () -> Unit,
    onInspectSymbol: (String) -> Unit
) {
    val ext = LocalSignaloraColors.current
    val activeSignal = outcome.bestOpportunity ?: fallbackSignal ?: insight.validatedSignal

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .testTag("next_best_option_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (activeSignal != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "VALIDATED BEST OPPORTUNITY",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.electricBlue,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = activeSignal.actionHeadline(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${activeSignal.instrument.segment.displayName} • ${activeSignal.timeframe.label} • Conf ${activeSignal.confidenceScore}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SignalBadge(activeSignal.signalType)
                }
                Text(
                    text = "Entry ₹${activeSignal.entryLow}–₹${activeSignal.entryHigh}  |  SL ₹${activeSignal.stopLoss}  |  T1 ₹${activeSignal.target1}  |  R:R 1:${activeSignal.riskReward}",
                    style = SignaloraMonoSmall,
                    color = ext.buy,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onInspectSymbol(activeSignal.instrument.symbol) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Open Chart")
                    }
                    OutlinedButton(
                        onClick = onOpenResearch,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("open_12_point_breakdown_button")
                    ) {
                        Text("View Research")
                    }
                }
            } else {
                val isError = outcome.isAutoPausedByProtection || insight.status == DashboardOptionStatus.RISK_REJECTED
                Surface(
                    color = if (isError) ext.sellContainer else ext.warningContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("home_no_trade_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isError) ext.sell else ext.warning
                        )
                        Text(
                            text = outcome.noTradeReason ?: insight.statusReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                OutlinedButton(
                    onClick = onOpenResearch,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("open_12_point_breakdown_button")
                ) {
                    Text("Inspect Equity, Derivative & Option Breakdown")
                }
            }
        }
    }
}

@Composable
private fun WatchlistPreviewCard(
    watchlists: List<com.example.domain.model.WatchlistDoc>,
    quotes: List<MarketQuote>,
    onOpenSymbol: (String) -> Unit,
    onOpenWatchlist: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val firstList = watchlists.firstOrNull()
    val symbolsToShow = firstList?.symbols?.take(4).orEmpty()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (symbolsToShow.isEmpty()) {
                Text(
                    text = "No symbols pinned to your watchlist yet. Add NSE/BSE stocks or indices in the Watchlist tab.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onOpenWatchlist,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Create Watchlist")
                }
            } else {
                Text(
                    text = "${firstList?.name ?: "Watchlist"} (${firstList?.symbols?.size ?: 0} symbols)",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.electricBlue,
                    fontWeight = FontWeight.Bold
                )
                symbolsToShow.forEachIndexed { idx, sym ->
                    val q = quotes.firstOrNull { it.instrument.symbol == sym }
                    CompactQuoteRow(
                        symbol = sym,
                        subtitle = q?.instrument?.exchange?.name ?: "NSE",
                        lastPrice = q?.lastPrice,
                        changePercent = q?.changePercent,
                        onClick = { onOpenSymbol(sym) }
                    )
                    if (idx < symbolsToShow.lastIndex) {
                        HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MarketMoversCard(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    gainers: List<MarketQuote>,
    losers: List<MarketQuote>,
    mostActive: List<MarketQuote>,
    onOpenSymbol: (String) -> Unit
) {
    val ext = LocalSignaloraColors.current
    val tabs = listOf("Top Gainers", "Top Losers", "Most Active")
    val rows = when (selectedTab) {
        0 -> gainers
        1 -> losers
        else -> mostActive
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tabs.forEachIndexed { idx, title ->
                    val selected = selectedTab == idx
                    Surface(
                        color = if (selected) ext.royalIndigo else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectTab(idx) }
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) PureWhite else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                        )
                    }
                }
            }

            if (rows.isEmpty()) {
                Text(
                    text = "Awaiting live or delayed NSE/BSE quotes to rank movers...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                rows.forEachIndexed { idx, q ->
                    val volLabel = if (selectedTab == 2 && q.volume != null) {
                        "${q.instrument.exchange.name} • Vol ${formatCompactVol(q.volume)}"
                    } else {
                        "${q.instrument.exchange.name} • ${q.instrument.sector}"
                    }
                    CompactQuoteRow(
                        symbol = q.instrument.symbol,
                        subtitle = volLabel,
                        lastPrice = q.lastPrice,
                        changePercent = q.changePercent,
                        onClick = { onOpenSymbol(q.instrument.symbol) }
                    )
                    if (idx < rows.lastIndex) {
                        HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactQuoteRow(
    symbol: String,
    subtitle: String,
    lastPrice: Double?,
    changePercent: Double?,
    onClick: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val chgColor = when {
        changePercent == null -> ext.hold
        changePercent >= 0 -> ext.buy
        else -> ext.sell
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ShowChart,
                contentDescription = null,
                tint = chgColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text(symbol, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = lastPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "UNAVAILABLE",
                style = SignaloraMonoSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = changePercent?.let { "${if (it >= 0) "+" else ""}${fmt(it)}%" } ?: "—",
                style = SignaloraMonoSmall,
                color = chgColor,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun OptionChainShortcutCard(
    indexSymbol: String,
    eval: IndexOptionEvaluation?,
    onClick: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val badgeColor = when (eval?.recommendedOptionType) {
        OptionContractType.CE -> ext.buy
        OptionContractType.PE -> ext.sell
        else -> ext.hold
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .width(164.dp)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(indexSymbol, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = when (eval?.recommendedOptionType) {
                        OptionContractType.CE -> "CE BIAS"
                        OptionContractType.PE -> "PE BIAS"
                        else -> "SCAN"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = eval?.suggestedStrike?.let { "ATM ~${it.toInt()} (${eval.suggestedMoneyness.label})" } ?: "Open Option Chain",
                style = SignaloraMonoSmall
            )
            Text(
                text = if (eval?.isLiveContractValidated == true) "LIVE CHAIN" else "CHAIN / DEMO",
                style = MaterialTheme.typography.labelSmall,
                color = if (eval?.isLiveContractValidated == true) ext.buy else ext.electricBlue
            )
        }
    }
}

@Composable
private fun EventShieldCompactCard(eventShield: EventShieldStatus) {
    val ext = LocalSignaloraColors.current
    val (bg, fg) = when (eventShield.riskLevel) {
        NewsEventRiskLevel.HIGH_PAUSE -> ext.sellContainer to ext.sell
        NewsEventRiskLevel.ELEVATED -> ext.warningContainer to ext.warning
        NewsEventRiskLevel.NORMAL -> ext.buyContainer to ext.buy
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("event_shield_banner")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Default.Shield, contentDescription = null, tint = fg)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "NEWS & EVENT SHIELD • ${eventShield.riskLevel.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    fontWeight = FontWeight.Bold
                )
                Text(eventShield.summary, style = MaterialTheme.typography.bodySmall)
                Text(
                    text = eventShield.feedStatusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatCompactVol(vol: Long): String = when {
    vol >= 10_000_000L -> String.format(Locale.US, "%.2fCr", vol / 10_000_000.0)
    vol >= 100_000L -> String.format(Locale.US, "%.2fL", vol / 100_000.0)
    vol >= 1_000L -> String.format(Locale.US, "%.1fK", vol / 1_000.0)
    else -> "$vol"
}

private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
