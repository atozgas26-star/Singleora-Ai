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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.domain.model.CapitalProtectionStatus
import com.example.domain.model.DailyRiskStatus
import com.example.domain.model.DashboardOptionStatus
import com.example.domain.model.DataFreshness
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.FeedConnectionDashboardState
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.MarketQuote
import com.example.domain.model.NewsEventRiskLevel
import com.example.domain.model.NextBestOptionInsight
import com.example.domain.model.NextBestTradeOpportunity
import com.example.domain.model.OptionContractType
import com.example.domain.model.SignalConfirmationStage
import com.example.domain.model.TradeActionType
import com.example.domain.model.TradingSignal
import com.example.ui.components.ConfirmationStageChip
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.EvidenceScoreChip
import com.example.ui.components.IstClockBanner
import com.example.ui.components.SignalBadge
import com.example.ui.components.SignaloraTopHeader
import com.example.ui.components.TradeActionChip
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.HighlightCyan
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
    onNavigateScanner: () -> Unit,
    onNavigatePortfolio: () -> Unit = {},
    onNavigateConnectionDashboard: () -> Unit = {},
    onNavigateCapitalGuardian: () -> Unit = {},
    onOpenTradeReview: (NextBestTradeOpportunity) -> Unit = {}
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
    val nextBestTradeOpportunity by viewModel.nextBestTradeOpportunity.collectAsStateWithLifecycle()
    val capitalProtection by viewModel.capitalProtectionStatus.collectAsStateWithLifecycle()
    val feedConnection by viewModel.feedConnectionState.collectAsStateWithLifecycle()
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
            // 1. Official Brand Top Header
            item {
                SignaloraTopHeader(
                    subtitle = "ADVANCED MARKET INTELLIGENCE",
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

            // 2. IST Clock & Feed Health Strip
            item {
                IstClockBanner(istClock = istClock, marketStatus = marketStatus)
                Spacer(Modifier.height(6.dp))
                ConnectionHealthMiniStrip(
                    feedState = feedConnection,
                    onClick = onNavigateConnectionDashboard
                )
            }

            // 3. Indices & Market Overview Strip (NIFTY50, BANKNIFTY, FINNIFTY, SENSEX, BANKEX, MIDCPNIFTY)
            item {
                SectionHeaderRow(
                    title = "MARKET INDICES (NSE / BSE)",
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

            // 4. Primary Hero Card: NEXT BEST OPPORTUNITY (Consistent 99/100 Strict Evidence Decision Card)
            item {
                NextBestOpportunityHeroCard(
                    opportunity = nextBestTradeOpportunity,
                    fallbackInsight = nextBestOption,
                    fallbackOutcome = autoScanOutcome,
                    fallbackSignal = autoSignals.firstOrNull(),
                    onReviewTrade = { opp -> onOpenTradeReview(opp) },
                    onOpenResearch = onNavigateResearch,
                    onOpenConnectionDashboard = onNavigateConnectionDashboard,
                    onInspectSymbol = onOpenSymbol
                )
            }

            // 5. 8-Card Quick Access Grid (2 rows x 4 columns)
            item {
                SectionHeaderRow(
                    title = "QUICK ACCESS WORKSPACE",
                    actionLabel = "Scanner",
                    onAction = onNavigateScanner
                )
                Spacer(Modifier.height(6.dp))
                QuickAccessEightCardGrid(
                    onMarketAnalysis = { onOpenSymbol("NIFTY50") },
                    onOptionChain = onNavigateOptions,
                    onStockOptions = { onNavigateOptionsFor("RELIANCE") },
                    onFuturesAnalysis = { onNavigateOptionsFor("BANKNIFTY") },
                    onEquityScanner = onNavigateScanner,
                    onPortfolioTracker = onNavigatePortfolio,
                    onHistoryBacktest = onNavigateResearch,
                    onRiskFeedHealth = onNavigateConnectionDashboard,
                    onAiAssistant = onNavigateAiAssistant,
                    onVisualStudio = onNavigateVisualStudio
                )
            }

            // 6. Capital Protection Guardian Panel (RISK LOCK + Emergency Stop)
            item {
                CapitalProtectionHomePanel(
                    protection = capitalProtection,
                    dailyRisk = dailyRisk,
                    onToggleEmergencyStop = { viewModel.toggleEmergencyStop() },
                    onOpenGuardianSettings = onNavigateCapitalGuardian,
                    onViewHistory = onNavigateHistory
                )
            }

            // 7. Market Overview & Smart Auto Scan Telemetry
            item {
                MarketOverviewCompactCard(
                    niftyQuote = benchmarkQuotes.firstOrNull { it.instrument.symbol == "NIFTY50" },
                    autoScanOutcome = autoScanOutcome,
                    eventShield = eventShield,
                    dailyRisk = dailyRisk,
                    lastScanIst = lastAutoScanIst,
                    isEnginePaused = systemConfig.signalEnginePaused,
                    isPrivateTestingBlocked = systemConfig.privateOwnerTestingMode && !isOwnerVerified,
                    isLicensedFeed = feedConnection.connectionStatus == FeedConnectionStatus.LIVE ||
                        (telemetry.providerMode == "LICENSED_PROXY" && telemetry.endpointConfigured),
                    isLegalReady = systemConfig.legalComplianceVerified &&
                        systemConfig.sebiApprovalActive &&
                        systemConfig.privacyPolicyReviewed &&
                        systemConfig.termsReviewed &&
                        systemConfig.securityTested,
                    onViewHistory = onNavigateHistory
                )
            }

            // 8. Watchlist Preview Card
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

            // 9. Top Gainers, Top Losers & Most Active Stocks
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

            // 10. Option Chain 6-Index Shortcuts (NIFTY, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX, BANKEX)
            item {
                SectionHeaderRow(
                    title = "OPTION CHAIN SHORTCUTS (6 INDICES)",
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
                            connectionStatus = feedConnection.connectionStatus,
                            onClick = { onNavigateOptionsFor(idxSym) }
                        )
                    }
                }
            }

            // 11. Event Shield & Private Decision-Support Notice
            item {
                EventShieldCompactCard(eventShield = eventShield)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Private Decision-Support System • Signals & manual review only — zero broker order execution, zero customer funds, zero profit guarantees.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ConnectionHealthMiniStrip(
    feedState: FeedConnectionDashboardState,
    onClick: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val (bg, fg) = when (feedState.connectionStatus) {
        FeedConnectionStatus.LIVE -> ext.buyContainer to ext.buy
        FeedConnectionStatus.DELAYED -> ext.warningContainer to ext.warning
        FeedConnectionStatus.MARKET_CLOSED -> ext.electricBlue.copy(alpha = 0.16f) to ext.electricBlue
        else -> ext.sellContainer to ext.sell
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("home_feed_health_strip")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Router, contentDescription = "Feed Health", tint = fg, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${feedState.providerName} • ${feedState.activeContractsCount} live option contracts",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
                Text(
                    text = feedState.connectionStatus.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun NextBestOpportunityHeroCard(
    opportunity: NextBestTradeOpportunity?,
    fallbackInsight: NextBestOptionInsight,
    fallbackOutcome: AutomaticScanOutcome,
    fallbackSignal: TradingSignal?,
    onReviewTrade: (NextBestTradeOpportunity) -> Unit,
    onOpenResearch: () -> Unit,
    onOpenConnectionDashboard: () -> Unit,
    onInspectSymbol: (String) -> Unit
) {
    val ext = LocalSignaloraColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, ext.royalIndigo.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
            .testTag("next_best_option_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NEXT BEST OPPORTUNITY",
                    style = MaterialTheme.typography.labelMedium,
                    color = HighlightCyan,
                    fontWeight = FontWeight.Bold
                )
                if (opportunity != null) {
                    ConfirmationStageChip(opportunity.confirmationStage)
                }
            }

            if (opportunity != null && opportunity.actionType != TradeActionType.NO_TRADE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TradeActionChip(opportunity.actionType)
                    EvidenceScoreChip(
                        score = opportunity.evidenceBreakdown.totalScore,
                        threshold = opportunity.evidenceBreakdown.thresholdForEnter
                    )
                }
                Text(
                    text = opportunity.displayTitle,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${opportunity.exchange.name} • ${opportunity.segment.displayName} • ${opportunity.timeframe.label} • Regime: ${opportunity.regime.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val progress = (opportunity.evidenceBreakdown.totalScore / 100f).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = if (opportunity.evidenceBreakdown.totalScore >= 99) ext.buy else HighlightCyan
                )
                Text(
                    text = "Evidence Quality ${opportunity.evidenceBreakdown.totalScore}/100 (99/100 required for ENTER WINDOW • Not win probability)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Entry: ${opportunity.entryZoneLow?.let { "₹$it–₹${opportunity.entryZoneHigh}" } ?: "N/A"}  |  SL: ${opportunity.stopLoss?.let { "₹$it" } ?: "N/A"}  |  T1: ${opportunity.target1?.let { "₹$it" } ?: "N/A"}",
                            style = SignaloraMonoSmall,
                            color = ext.buy,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Net R:R 1:${opportunity.netRiskReward ?: 0.0}  •  Qty: ${opportunity.suggestedQuantity ?: "Blocked"}  •  Charges ₹${opportunity.estimatedChargesAndSlippageInr ?: "N/A"}",
                            style = SignaloraMonoSmall
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onReviewTrade(opportunity) },
                        colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("hero_review_trade_button")
                    ) {
                        Text("Review Trade")
                    }
                    OutlinedButton(
                        onClick = { onInspectSymbol(opportunity.instrumentSymbol) },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Chart")
                    }
                    OutlinedButton(
                        onClick = onOpenResearch,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("open_12_point_breakdown_button")
                    ) {
                        Text("Breakdown")
                    }
                }
            } else if (fallbackOutcome.bestOpportunity != null || fallbackSignal != null || fallbackInsight.validatedSignal != null) {
                val sig = fallbackOutcome.bestOpportunity ?: fallbackSignal ?: fallbackInsight.validatedSignal!!
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(sig.actionHeadline(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    SignalBadge(sig.signalType)
                }
                Text(
                    text = "Entry ₹${sig.entryLow}–₹${sig.entryHigh} | SL ₹${sig.stopLoss} | T1 ₹${sig.target1} | R:R 1:${sig.riskReward}",
                    style = SignaloraMonoSmall,
                    color = ext.buy
                )
                OutlinedButton(
                    onClick = onOpenResearch,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("open_12_point_breakdown_button")
                ) {
                    Text("Inspect Research Breakdown")
                }
            } else {
                val stage = opportunity?.confirmationStage ?: SignalConfirmationStage.NO_TRADE
                val isError = stage == SignalConfirmationStage.REJECT ||
                    stage == SignalConfirmationStage.WAIT_EVENT_RISK ||
                    stage == SignalConfirmationStage.DATA_UNAVAILABLE ||
                    fallbackOutcome.isAutoPausedByProtection ||
                    fallbackInsight.status == DashboardOptionStatus.RISK_REJECTED
                Surface(
                    color = if (isError) ext.sellContainer else ext.warningContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("home_no_trade_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = opportunity?.statusHeadline ?: AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isError) ext.sell else ext.warning
                        )
                        Text(
                            text = opportunity?.statusExplanation ?: fallbackOutcome.noTradeReason ?: fallbackInsight.statusReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onOpenResearch,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("open_12_point_breakdown_button")
                    ) {
                        Text("Inspect Breakdown")
                    }
                    OutlinedButton(
                        onClick = onOpenConnectionDashboard,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Feed Health")
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAccessEightCardGrid(
    onMarketAnalysis: () -> Unit,
    onOptionChain: () -> Unit,
    onStockOptions: () -> Unit,
    onFuturesAnalysis: () -> Unit,
    onEquityScanner: () -> Unit,
    onPortfolioTracker: () -> Unit,
    onHistoryBacktest: () -> Unit,
    onRiskFeedHealth: () -> Unit,
    onAiAssistant: () -> Unit,
    onVisualStudio: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                QuickNavPill("Market Chart", Icons.Default.Insights, onMarketAnalysis, Modifier.weight(1f))
                QuickNavPill("Option Chain", Icons.Default.CandlestickChart, onOptionChain, Modifier.weight(1f).testTag("home_options_tile"))
                QuickNavPill("Stock Options", Icons.AutoMirrored.Filled.TrendingUp, onStockOptions, Modifier.weight(1f))
                QuickNavPill("Futures", Icons.Default.Analytics, onFuturesAnalysis, Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                QuickNavPill("Scanner", Icons.Default.Radar, onEquityScanner, Modifier.weight(1f))
                QuickNavPill("Portfolio", Icons.Default.AccountBalanceWallet, onPortfolioTracker, Modifier.weight(1f))
                QuickNavPill("Backtest", Icons.Default.History, onHistoryBacktest, Modifier.weight(1f))
                QuickNavPill("Feed Health", Icons.Default.HealthAndSafety, onRiskFeedHealth, Modifier.weight(1f))
            }
            HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.5f))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onAiAssistant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).testTag("home_ai_assistant_tile")
                ) {
                    Text("AI Research Desk", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onVisualStudio,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).testTag("home_visual_studio_tile")
                ) {
                    Text("Visual Studio", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun CapitalProtectionHomePanel(
    protection: CapitalProtectionStatus,
    dailyRisk: DailyRiskStatus,
    onToggleEmergencyStop: () -> Unit,
    onOpenGuardianSettings: () -> Unit,
    onViewHistory: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .testTag("daily_loss_protection_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = if (protection.isRiskLocked) ext.sell else ext.buy, modifier = Modifier.size(18.dp))
                    Text("CAPITAL PROTECTION GUARDIAN", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                Surface(
                    color = if (protection.isRiskLocked) ext.sellContainer else ext.buyContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (protection.isRiskLocked) "RISK LOCK" else "PROTECTED",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (protection.isRiskLocked) ext.sell else ext.buy,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Text(protection.safeguardSummary, style = MaterialTheme.typography.bodySmall)
            val riskProgress = (dailyRisk.usedDailyRiskPct / dailyRisk.maxDailyRiskPct.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { riskProgress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = if (protection.isRiskLocked || dailyRisk.isDailyCapReached) ext.sell else ext.buy
            )
            Text(
                text = "Capital ₹${String.format(Locale.US, "%,.0f", protection.config.capitalInr)} • Max Risk/Trade ₹${String.format(Locale.US, "%,.0f", protection.maxAllowedRiskPerTradeInr)} • Streak ${protection.consecutiveLosses}/${protection.config.maxConsecutiveLosses}",
                style = SignaloraMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onToggleEmergencyStop, modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (protection.config.emergencyStopActive) "Release Stop" else "Emergency Stop",
                        color = if (protection.config.emergencyStopActive) ext.buy else ext.sell
                    )
                }
                OutlinedButton(onClick = onOpenGuardianSettings, modifier = Modifier.weight(1f)) {
                    Text("Rules")
                }
                OutlinedButton(onClick = onViewHistory, modifier = Modifier.testTag("home_history_tile")) {
                    Text("Logs")
                }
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
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(ext.royalIndigo.copy(alpha = 0.14f), RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = ext.electricBlue, modifier = Modifier.size(20.dp))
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
    val badgeText = when {
        isPrivateTestingBlocked -> "PRIVATE OWNER MODE"
        isEnginePaused -> "ENGINE PAUSED"
        autoScanOutcome.isAutoPausedByProtection -> autoScanOutcome.status.label
        !isLegalReady -> "COMPLIANCE PENDING"
        isLicensedFeed -> "LICENSED LIVE ENGINE"
        else -> "DELAYED PUBLIC FEED"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            text = "SMART AUTO SCAN • MARKET BREADTH",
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

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SL Hits Today: ${dailyRisk.stopLossHitsTodayCount} • Event Shield: ${eventShield.riskLevel.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "History ›",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.electricBlue,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onViewHistory).padding(2.dp)
                )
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
                    text = "No symbols pinned to your watchlist yet. Add NSE/BSE stocks or indices in Watchlists.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onOpenWatchlist,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Open Watchlists")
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
    connectionStatus: FeedConnectionStatus,
    onClick: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val badgeColor = when (eval?.recommendedOptionType) {
        OptionContractType.CE -> ext.buy
        OptionContractType.PE -> ext.sell
        else -> ext.hold
    }
    val (chainStatusLabel, chainStatusColor) = when {
        eval?.isLiveContractValidated == true -> "LIVE CHAIN" to ext.buy
        connectionStatus == FeedConnectionStatus.SUBSCRIPTION_REQUIRED -> "SUBSCRIPTION REQ" to ext.sell
        connectionStatus == FeedConnectionStatus.AUTHENTICATION_FAILED -> "AUTH FAILED" to ext.sell
        connectionStatus == FeedConnectionStatus.MARKET_CLOSED -> "MARKET CLOSED" to ext.electricBlue
        connectionStatus == FeedConnectionStatus.FEED_DISCONNECTED -> "FEED DISCONNECTED" to ext.sell
        connectionStatus == FeedConnectionStatus.STALE_OPTION_CHAIN -> "STALE CHAIN" to ext.warning
        else -> "CHAIN / DEMO" to ext.electricBlue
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
                text = chainStatusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = chainStatusColor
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
