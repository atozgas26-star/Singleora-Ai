package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.market.IndianMarketCatalog
import com.example.domain.analysis.AutomaticExitUpdate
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
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionContractType
import com.example.domain.model.SignalConfirmationStage
import com.example.domain.model.SignalType
import com.example.domain.model.TradeActionType
import com.example.domain.model.TradingSignal
import com.example.ui.components.ConfirmationStageChip
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.EvidenceScoreChip
import com.example.ui.components.InstitutionalStatusBadge
import com.example.ui.components.IstClockBanner
import com.example.ui.components.SignalBadge
import com.example.ui.components.SignaloraTopHeader
import com.example.ui.components.TerminalAmbientBackground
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
    scrollToTopTrigger: Int = 0,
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
    onOpenTradeReview: (NextBestTradeOpportunity) -> Unit = {},
    onNavigateMarketOverview: () -> Unit = {},
    onNavigateLiveCharts: () -> Unit = {},
    onNavigateMultiScanner: () -> Unit = {},
    onNavigateIndexFno: () -> Unit = {},
    onNavigateStockFno: () -> Unit = {},
    onNavigatePaperTrading: () -> Unit = {},
    onNavigateSignalHistoryCenter: () -> Unit = {},
    onNavigateDataStatus: () -> Unit = {},
    onNavigateOwnerControl: () -> Unit = {}
) {
    val istClock by viewModel.istClockText.collectAsStateWithLifecycle()
    val marketStatus by viewModel.marketStatus.collectAsStateWithLifecycle()
    val quotes by viewModel.marketQuotes.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshingMarket.collectAsStateWithLifecycle()
    val globalBestReport by viewModel.globalBestSignalReport.collectAsStateWithLifecycle()
    val fnoBundle by viewModel.fnoDashboardBundle.collectAsStateWithLifecycle()
    val feedState by viewModel.feedConnectionState.collectAsStateWithLifecycle()
    val watchlistsState by viewModel.watchlistsState.collectAsStateWithLifecycle()
    val alerts by viewModel.alerts.collectAsStateWithLifecycle()
    val nextBestTradeOpportunity by viewModel.nextBestTradeOpportunity.collectAsStateWithLifecycle()
    val bestOpportunitySignal by viewModel.bestOpportunitySignal.collectAsStateWithLifecycle()
    val autoExits by viewModel.autoExitAlerts.collectAsStateWithLifecycle()
    val operatingMode by viewModel.operatingMode.collectAsStateWithLifecycle()
    val dataQualityStatus by viewModel.dataQualityStatus.collectAsStateWithLifecycle()
    val fiveMinuteSignals by viewModel.fiveMinuteSignals.collectAsStateWithLifecycle()
    val lastFiveMinAnalysisIst by viewModel.lastFiveMinuteAnalysisIst.collectAsStateWithLifecycle()
    val automaticAnalysisReport by viewModel.automaticAnalysisReport.collectAsStateWithLifecycle()
    val autoAnalysisCountdownSec by viewModel.autoAnalysisCountdownSec.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) {
            listState.animateScrollToItem(0)
        }
    }

    val unreadAlerts = alerts.count { !it.readFlag }
    val benchmarkBySymbol = remember(quotes, istClock) {
        IndianMarketCatalog.defaultBenchmarks.associateWith { sym ->
            quotes.firstOrNull { it.instrument.symbol == sym } ?: placeholderQuote(sym, istClock)
        }
    }
    val niftyQuote = benchmarkBySymbol["NIFTY50"] ?: placeholderQuote("NIFTY50", istClock)
    val bankNiftyQuote = benchmarkBySymbol["BANKNIFTY"] ?: placeholderQuote("BANKNIFTY", istClock)
    val finNiftyQuote = benchmarkBySymbol["FINNIFTY"] ?: placeholderQuote("FINNIFTY", istClock)
    val secondaryBenchmarks = remember(benchmarkBySymbol) {
        IndianMarketCatalog.defaultBenchmarks
            .filter { it !in setOf("NIFTY50", "BANKNIFTY", "FINNIFTY") }
            .mapNotNull { benchmarkBySymbol[it] }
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

    TerminalAmbientBackground(contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = 880.dp)
                .fillMaxSize()
                .testTag("home_dashboard_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Official SIGNALORA AI Brand Top Header
            item(key = "header") {
                SignaloraTopHeader(
                    subtitle = "INSTITUTIONAL AI TRADING TERMINAL",
                    unreadAlerts = unreadAlerts,
                    onRefresh = { viewModel.refreshMarketData() },
                    onSearch = onNavigateSearch,
                    onAlerts = onNavigateAlerts,
                    onProfile = onNavigateProfile
                )
            }

            if (isRefreshing) {
                item(key = "refresh_bar") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = ElectricBlue
                    )
                }
            }

            // 2. Live Market Status, IST Clock & Honest Feed Telemetry Strip
            item(key = "live_market_status") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IstClockBanner(istClock = istClock, marketStatus = marketStatus)
                    HomeLiveStatusStrip(
                        feedState = feedState,
                        onOpenFeedHealth = onNavigateConnectionDashboard
                    )
                }
            }

            // 2A. Automatic 5-Minute Market Analysis & Best Single Opportunity Dashboard
            item(key = "automatic_market_analysis_hero") {
                AutomaticMarketAnalysisDashboardCard(
                    report = automaticAnalysisReport,
                    countdownSec = autoAnalysisCountdownSec,
                    onSelectTimeframe = { tf -> viewModel.selectAnalysisTimeframe(tf) },
                    onRunScanNow = { viewModel.runFiveMinuteSignalScanNow() },
                    onOpenDataImport = onNavigateDataStatus,
                    onOpenSymbol = onOpenSymbol
                )
            }

            // 2B. Free-First 5-Minute Engine Overview & 12-Module Terminal Navigation Hub
            item(key = "master_12_module_hub") {
                val buyCount = fiveMinuteSignals.count {
                    it.action == com.example.domain.analysis.FiveMinuteSignalAction.BUY ||
                        it.action == com.example.domain.analysis.FiveMinuteSignalAction.STRONG_BUY
                }
                val sellCount = fiveMinuteSignals.count {
                    it.action == com.example.domain.analysis.FiveMinuteSignalAction.SELL ||
                        it.action == com.example.domain.analysis.FiveMinuteSignalAction.STRONG_SELL
                }
                val waitCount = fiveMinuteSignals.count {
                    it.action == com.example.domain.analysis.FiveMinuteSignalAction.WAIT
                }
                val extColors = LocalSignaloraColors.current

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, RoyalIndigo.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .padding(14.dp)
                        .testTag("master_terminal_hub_card"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = ElectricBlue.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.testTag("home_free_mode_badge")
                                ) {
                                    Text(
                                        text = operatingMode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = ElectricBlue,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = "5m SIGNALS ONLY • NO AUTO-TRADING",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Data: ${dataQualityStatus.label} • Last 5m Scan: $lastFiveMinAnalysisIst",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.runFiveMinuteSignalScanNow() },
                            modifier = Modifier.testTag("run_5m_scan_dashboard_btn"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Run 5m Scan", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(extColors.buyContainer)
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("BUY: $buyCount", color = extColors.buy, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(extColors.sellContainer)
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("SELL: $sellCount", color = extColors.sell, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(extColors.warningContainer)
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("WAIT: $waitCount", color = extColors.warning, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }

                    val latestFiveMin = fiveMinuteSignals.firstOrNull()
                    if (latestFiveMin != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("home_latest_5m_signal_summary")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Latest 5m: ${latestFiveMin.action.label} • ${latestFiveMin.instrument.symbol} (${latestFiveMin.instrument.exchange.name}) • Score ${latestFiveMin.ruleConfirmationScore}/100",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Source: ${latestFiveMin.dataSource} (${latestFiveMin.dataQualityStatus.label}) • Candle: ${latestFiveMin.candleTimestampIst}",
                                    style = SignaloraMonoSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    val modules = listOf(
                        "Market Overview" to onNavigateMarketOverview,
                        "TradingView Charts" to onNavigateLiveCharts,
                        "AI Assistant" to onNavigateAiAssistant,
                        "Visual Studio" to onNavigateVisualStudio,
                        "AI Scanner (9)" to onNavigateMultiScanner,
                        "Index F&O" to onNavigateIndexFno,
                        "Stock F&O" to onNavigateStockFno,
                        "Option Chain" to onNavigateOptions,
                        "Paper Trading" to onNavigatePaperTrading,
                        "Signal History" to onNavigateSignalHistoryCenter,
                        "Data & CSV" to onNavigateDataStatus,
                        "Owner Control" to onNavigateOwnerControl
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(modules, key = { it.first }) { (title, action) ->
                                Surface(
                                    onClick = action,
                                    shape = RoundedCornerShape(10.dp),
                                    color = RoyalIndigo.copy(alpha = if (extColors.isDark) 0.24f else 0.12f),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f)),
                                    modifier = Modifier.testTag("hub_btn_${title.lowercase(Locale.US).replace(" ", "_")}")
                                ) {
                                    Text(
                                        text = title,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                    )
                                }
                        }
                    }
                }
            }

            // 3. Institutional Index Spotlight: NIFTY 50, BANKNIFTY & FINNIFTY + Secondary Indices
            item(key = "indices_spotlight") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeaderRow(
                        title = if (feedState.connectionStatus == FeedConnectionStatus.LIVE) {
                            "LIVE MARKET • NIFTY • BANKNIFTY • FINNIFTY"
                        } else {
                            "MARKET SNAPSHOT • NIFTY • BANKNIFTY • FINNIFTY"
                        },
                        actionLabel = "Option Chain",
                        onAction = onNavigateOptions
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SpotlightIndexCard(
                            quote = niftyQuote,
                            displayName = "NIFTY 50",
                            onClick = { onNavigateOptionsFor("NIFTY50") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_nifty50_card")
                        )
                        SpotlightIndexCard(
                            quote = bankNiftyQuote,
                            displayName = "BANKNIFTY",
                            onClick = { onNavigateOptionsFor("BANKNIFTY") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_banknifty_card")
                        )
                    }
                    SpotlightIndexCard(
                        quote = finNiftyQuote,
                        displayName = "FINNIFTY",
                        onClick = { onNavigateOptionsFor("FINNIFTY") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_finnifty_card")
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(secondaryBenchmarks, key = { it.instrument.symbol }) { q ->
                            CompactBenchmarkChipCard(
                                quote = q,
                                onClick = { onNavigateOptionsFor(q.instrument.symbol) }
                            )
                        }
                    }
                    MarketBreadthSummaryStrip(quotes = quotes)
                }
            }

            // 4. Prominent SIGNALORA AI BEST OPPORTUNITY (Multi-Factor Research Engine)
            item(key = "best_opportunity") {
                SignaloraBestOpportunityCard(
                    signal = bestOpportunitySignal,
                    onViewFullAnalysis = {},
                    onOpenSymbol = onOpenSymbol
                )
            }

            // 4b. Prominent AI SINGLE TRADE SIGNAL (F&O 7-Pillar Confirmation)
            item(key = "ai_single_trade_signal") {
                FnoSingleSignalHeroCard(
                    signal = fnoBundle.singleBestSignal,
                    dataSourceLabel = feedState.providerName,
                    onSaveSignalToHistory = { sig -> viewModel.saveSingleBestFnoSignalToHistory(sig) },
                    onOpenOptionChain = onNavigateOptionsFor,
                    onAskAiAssistant = onNavigateAiAssistant,
                    onReconnectFeed = { viewModel.reconnectMarketFeed() }
                )
            }

            // 5. Central GLOBAL BEST SIGNAL AI (Cross-Segment Summary: Equity / Stock F&O / Index F&O)
            item(key = "global_best_signal") {
                GlobalBestSignalHeroCard(
                    report = globalBestReport,
                    matchedOpportunity = nextBestTradeOpportunity,
                    activeExitAlerts = autoExits,
                    onInspectSymbol = onOpenSymbol,
                    onAskAiAssistant = onNavigateAiAssistant,
                    onReviewTrade = onOpenTradeReview,
                    onViewHistory = onNavigateHistory
                )
            }

            // 5. Three Independent AI Market Engines (Equity Stocks, Stock Options F&O, Index Options F&O)
            item(key = "three_engines_header") {
                SectionHeaderRow(
                    title = "THREE INDEPENDENT AI ENGINES",
                    actionLabel = "Analytics",
                    onAction = onNavigateResearch
                )
            }

            item(key = "engine_equity_stocks") {
                EquityStocksEngineCard(
                    decision = globalBestReport.equityBest,
                    onInspectSymbol = onOpenSymbol,
                    onOpenScanner = onNavigateScanner
                )
            }

            item(key = "engine_stock_options") {
                StockOptionsEngineCard(
                    decision = globalBestReport.stockOptionsBest,
                    onOpenStockOptions = onNavigateOptionsFor
                )
            }

            item(key = "engine_index_options") {
                IndexOptionsEngineCard(
                    bestDecision = globalBestReport.indexOptionsBest,
                    allIndices = globalBestReport.allIndexEvaluations,
                    onOpenIndexOptions = onNavigateOptionsFor
                )
            }

            // 6. Direct Institutional Navigation: AI Assistant, Signal History, Owner Settings
            item(key = "institutional_portals") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeaderRow(
                        title = "AI WORKSPACE & HISTORY",
                        actionLabel = "Watchlist",
                        onAction = onNavigateWatchlist
                    )
                    InstitutionalNavigationCards(
                        onOpenAiAssistant = onNavigateAiAssistant,
                        onOpenSignalHistory = onNavigateHistory,
                        onOpenOwnerSettings = onNavigateProfile
                    )
                }
            }

            // 7. Watchlist Preview
            item(key = "watchlist_preview") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeaderRow(
                        title = "WATCHLIST PREVIEW",
                        actionLabel = "All Lists",
                        onAction = onNavigateWatchlist
                    )
                    WatchlistPreviewCard(
                        watchlists = watchlists,
                        quotes = quotes,
                        onOpenSymbol = onOpenSymbol,
                        onOpenWatchlist = onNavigateWatchlist
                    )
                }
            }

            // 8. Market Movers (NSE / BSE)
            item(key = "market_movers") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeaderRow(
                        title = "MARKET MOVERS (NSE / BSE)",
                        actionLabel = "Scanner",
                        onAction = onNavigateScanner
                    )
                    MarketMoversCard(
                        selectedTab = moversTab,
                        onSelectTab = { moversTab = it },
                        gainers = topGainers,
                        losers = topLosers,
                        mostActive = mostActive,
                        onOpenSymbol = onOpenSymbol
                    )
                }
            }

            // 9. Manual Execution Only Footer
            item(key = "manual_execution_footer") {
                Text(
                    text = "SIGNALORA AI • Research & signal generation only — manual execution only, zero automated broker orders, zero guaranteed profits.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp)
                )
            }
        }
    }
}

private fun placeholderQuote(symbol: String, istClock: String): MarketQuote {
    val inst = IndianMarketCatalog.findBySymbol(symbol) ?: IndianMarketCatalog.instruments.first()
    return MarketQuote(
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
    )
}

@Composable
private fun ConnectionHealthMiniStrip(
    feedState: FeedConnectionDashboardState,
    onClick: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val fg = when (feedState.connectionStatus) {
        FeedConnectionStatus.LIVE -> ext.buy
        FeedConnectionStatus.DELAYED -> ext.warning
        FeedConnectionStatus.MARKET_CLOSED -> ext.electricBlue
        else -> ext.sell
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, fg.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("home_feed_health_strip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(fg.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Router,
                        contentDescription = "Live Feed Health",
                        tint = fg,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = feedState.providerName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${feedState.validQuotesCount} quotes • ${feedState.activeContractsCount} live contracts • Tap for diagnostics",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                InstitutionalStatusBadge(feedStatus = feedState.connectionStatus)
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open Feed Connection Dashboard",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SpotlightIndexCard(
    quote: MarketQuote,
    displayName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    val chg = quote.changePercent
    val isUp = (chg ?: 0.0) >= 0.0
    val chgColor = when {
        chg == null -> ext.hold
        isUp -> ext.buy
        else -> ext.sell
    }
    val chgContainer = when {
        chg == null -> ext.holdContainer
        isUp -> ext.buyContainer
        else -> ext.sellContainer
    }

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier.border(1.dp, chgColor.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(ext.royalIndigo, chgColor)
                        )
                    )
            )
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    DataFreshnessChip(freshness = quote.freshness)
                }

                Text(
                    text = quote.lastPrice?.let { String.format(Locale.US, "%,.2f", it) } ?: "UNAVAILABLE",
                    style = SignaloraMonoLarge,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = chgContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        ) {
                            if (chg != null) {
                                Icon(
                                    imageVector = if (isUp) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown,
                                    contentDescription = null,
                                    tint = chgColor,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                            Text(
                                text = chg?.let { "${if (it >= 0) "+" else ""}${fmt(it)}%" } ?: "Offline",
                                style = SignaloraMonoSmall,
                                color = chgColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (quote.candles.size >= 4) {
                        MiniSparkline(
                            candles = quote.candles.takeLast(18),
                            strokeColor = chgColor,
                            modifier = Modifier
                                .width(54.dp)
                                .height(22.dp)
                        )
                    } else {
                        Text(
                            text = quote.instrument.exchange.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Text(
                    text = "${quote.sourceLabel} • ${quote.exchangeTimestampIst}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MiniSparkline(
    candles: List<OhlcCandle>,
    strokeColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (candles.size < 2) return@Canvas
        val closes = candles.map { it.close }
        val minVal = closes.minOrNull() ?: return@Canvas
        val maxVal = closes.maxOrNull() ?: return@Canvas
        val span = (maxVal - minVal).takeIf { it > 0.0001 } ?: 1.0
        val stepX = size.width / (closes.size - 1).coerceAtLeast(1)
        val path = Path()
        closes.forEachIndexed { idx, value ->
            val x = idx * stepX
            val normalizedY = ((value - minVal) / span).toFloat()
            val y = size.height - (normalizedY * (size.height - 4f)) - 2f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = strokeColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
        val lastY = size.height - (((closes.last() - minVal) / span).toFloat() * (size.height - 4f)) - 2f
        drawCircle(
            color = strokeColor,
            radius = 2.5.dp.toPx(),
            center = Offset(size.width, lastY)
        )
    }
}

@Composable
private fun CompactBenchmarkChipCard(
    quote: MarketQuote,
    onClick: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val chg = quote.changePercent
    val chgColor = when {
        chg == null -> ext.hold
        chg >= 0 -> ext.buy
        else -> ext.sell
    }
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
            .heightIn(min = 52.dp)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column {
                Text(
                    text = quote.instrument.symbol,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = quote.instrument.exchange.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = quote.lastPrice?.let { String.format(Locale.US, "%,.1f", it) } ?: "—",
                    style = SignaloraMonoSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = chg?.let { "${if (it >= 0) "+" else ""}${fmt(it)}%" } ?: "Offline",
                    style = SignaloraMonoSmall,
                    color = chgColor,
                    fontWeight = FontWeight.SemiBold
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
    activeExitAlerts: List<AutomaticExitUpdate> = emptyList(),
    onReviewTrade: (NextBestTradeOpportunity) -> Unit,
    onOpenResearch: () -> Unit,
    onOpenConnectionDashboard: () -> Unit,
    onInspectSymbol: (String) -> Unit
) {
    val ext = LocalSignaloraColors.current
    val activeOpportunity = opportunity?.takeIf { it.actionType != TradeActionType.NO_TRADE }
    val fallbackSig = fallbackOutcome.bestOpportunity ?: fallbackSignal ?: fallbackInsight.validatedSignal
    val cardModeKey = when {
        activeOpportunity != null -> "OPPORTUNITY_${activeOpportunity.actionType.name}_${activeOpportunity.tradingSymbol}"
        fallbackSig != null -> "FALLBACK_${fallbackSig.id}"
        else -> "NO_TRADE"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, ext.royalIndigo.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .testTag("next_best_option_card")
    ) {
        Column {
            // Institutional Royal Indigo gradient banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(ext.heroGradientStart, ext.heroGradientEnd)))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI SIGNAL ENGINE • ONE BEST SETUP",
                            style = MaterialTheme.typography.labelMedium,
                            color = PureWhite,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "BUY CE • BUY PE • BUY STOCK • EXIT • NO TRADE",
                            style = MaterialTheme.typography.labelSmall,
                            color = HighlightCyan.copy(alpha = 0.92f)
                        )
                    }
                    if (opportunity != null) {
                        Spacer(Modifier.width(8.dp))
                        ConfirmationStageChip(opportunity.confirmationStage)
                    }
                }
            }

            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Active EXIT Alert is always surfaced and clickable to open chart
                val latestExit = activeExitAlerts.firstOrNull()
                if (latestExit != null) {
                    Surface(
                        onClick = { onInspectSymbol(latestExit.symbol) },
                        color = ext.sellContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, ext.sell.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .testTag("home_active_exit_alert")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = "Active Exit Alert",
                                tint = ext.sell,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "EXIT • ${latestExit.symbol} (${latestExit.newStatus.label})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ext.sell,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${latestExit.exitReason} • ${latestExit.timestampIst}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Inspect Exit Symbol",
                                tint = ext.sell,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = cardModeKey,
                    transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) },
                    label = "ai_signal_hero_state"
                ) { _ ->
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (activeOpportunity != null) {
                            val actionDisplayBadge = when (activeOpportunity.actionType) {
                                TradeActionType.BUY_EQUITY -> "BUY STOCK"
                                else -> activeOpportunity.actionType.label
                            }
                            val riskLevelLabel = when {
                                activeOpportunity.evidenceBreakdown.totalScore >= 99 && (activeOpportunity.netRiskReward ?: 0.0) >= 2.0 -> "LOW / CONTROLLED"
                                activeOpportunity.evidenceBreakdown.totalScore >= 85 -> "MODERATE"
                                else -> "ELEVATED"
                            }
                            val riskColor = when (riskLevelLabel) {
                                "LOW / CONTROLLED" -> ext.buy
                                "MODERATE" -> ext.warning
                                else -> ext.sell
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    TradeActionChip(activeOpportunity.actionType)
                                    if (actionDisplayBadge != activeOpportunity.actionType.label) {
                                        Surface(
                                            color = ext.royalIndigoContainer,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = actionDisplayBadge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ext.royalIndigo,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                EvidenceScoreChip(
                                    score = activeOpportunity.evidenceBreakdown.totalScore,
                                    threshold = activeOpportunity.evidenceBreakdown.thresholdForEnter
                                )
                            }

                            Text(
                                text = activeOpportunity.displayTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "${activeOpportunity.exchange.name} • ${activeOpportunity.segment.displayName} • ${activeOpportunity.timeframe.label} • ${activeOpportunity.regime.label}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            val progress = (activeOpportunity.evidenceBreakdown.totalScore / 100f).coerceIn(0f, 1f)
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = if (activeOpportunity.evidenceBreakdown.totalScore >= 99) ext.buy else ext.electricBlue
                            )

                            SignalTelemetryGrid(
                                entryText = activeOpportunity.entryZoneLow?.let { "₹$it–₹${activeOpportunity.entryZoneHigh}" } ?: "N/A",
                                stopLossText = activeOpportunity.stopLoss?.let { "₹$it" } ?: "N/A",
                                targetsText = listOfNotNull(activeOpportunity.target1, activeOpportunity.target2, activeOpportunity.target3)
                                    .joinToString(" / ") { "₹$it" }.ifBlank { "N/A" },
                                expiryText = activeOpportunity.linkedSignal?.expiryDateIst ?: activeOpportunity.expiresAtIst,
                                timestampText = activeOpportunity.marketDataTimestampIst.ifBlank { activeOpportunity.setupTimestampIst },
                                riskLevelText = riskLevelLabel,
                                riskLevelColor = riskColor
                            )

                            Text(
                                text = "Net R:R 1:${activeOpportunity.netRiskReward ?: 0.0} • Qty: ${activeOpportunity.suggestedQuantity ?: "Blocked"} • Est. Charges ₹${activeOpportunity.estimatedChargesAndSlippageInr ?: "N/A"}",
                                style = SignaloraMonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { onReviewTrade(activeOpportunity) },
                                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("hero_review_trade_button")
                                ) {
                                    Text("Review Trade", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { onInspectSymbol(activeOpportunity.instrumentSymbol) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Text("Chart")
                                }
                                OutlinedButton(
                                    onClick = onOpenResearch,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("open_12_point_breakdown_button")
                                ) {
                                    Text("Breakdown")
                                }
                            }
                        } else if (fallbackSig != null) {
                            val actionTag = when {
                                fallbackSig.optionType == OptionContractType.CE -> "BUY CE"
                                fallbackSig.optionType == OptionContractType.PE -> "BUY PE"
                                fallbackSig.signalType in setOf(SignalType.BUY, SignalType.STRONG_BUY) -> "BUY STOCK"
                                else -> fallbackSig.signalType.label
                            }
                            val riskLabel = when {
                                fallbackSig.confidenceScore >= 80 && fallbackSig.riskReward >= 2.0 -> "CONTROLLED"
                                fallbackSig.confidenceScore >= 65 -> "MODERATE"
                                else -> "ELEVATED"
                            }
                            val riskColor = when (riskLabel) {
                                "CONTROLLED" -> ext.buy
                                "MODERATE" -> ext.warning
                                else -> ext.sell
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(color = ext.royalIndigoContainer, shape = RoundedCornerShape(8.dp)) {
                                    Text(
                                        text = actionTag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.royalIndigo,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                SignalBadge(fallbackSig.signalType)
                            }
                            Text(fallbackSig.actionHeadline(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                            SignalTelemetryGrid(
                                entryText = "₹${fallbackSig.entryLow}–₹${fallbackSig.entryHigh}",
                                stopLossText = "₹${fallbackSig.stopLoss}",
                                targetsText = "₹${fallbackSig.target1} / ₹${fallbackSig.target2} / ₹${fallbackSig.target3}",
                                expiryText = fallbackSig.expiryDateIst ?: fallbackSig.expiresAtIst,
                                timestampText = fallbackSig.generatedAtIst,
                                riskLevelText = riskLabel,
                                riskLevelColor = riskColor
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = { onInspectSymbol(fallbackSig.instrument.symbol) },
                                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                ) {
                                    Text("Inspect Chart", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onOpenResearch,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("open_12_point_breakdown_button")
                                ) {
                                    Text("Research")
                                }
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
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        (if (isError) ext.sell else ext.warning).copy(alpha = 0.3f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .testTag("home_no_trade_card")
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = opportunity?.statusHeadline ?: AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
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
                                Button(
                                    onClick = onOpenResearch,
                                    colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("open_12_point_breakdown_button")
                                ) {
                                    Text("Inspect Breakdown", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onOpenConnectionDashboard,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("hero_feed_health_button")
                                ) {
                                    Text("Feed Health")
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
fun SignalTelemetryGrid(
    entryText: String,
    stopLossText: String,
    targetsText: String,
    expiryText: String,
    timestampText: String,
    riskLevelText: String,
    riskLevelColor: Color
) {
    val ext = LocalSignaloraColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SignalTelemetryCell("ENTRY", entryText, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                SignalTelemetryCell("STOP LOSS", stopLossText, ext.sell, Modifier.weight(1f))
            }
            HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.5f))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SignalTelemetryCell("TARGETS", targetsText, ext.buy, Modifier.weight(1f))
                SignalTelemetryCell("EXPIRY / VALIDITY", expiryText, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            }
            HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.5f))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SignalTelemetryCell("TIMESTAMP (IST)", timestampText, ext.electricBlue, Modifier.weight(1f))
                SignalTelemetryCell("RISK LEVEL", riskLevelText, riskLevelColor, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SignalTelemetryCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = SignaloraMonoSmall,
            color = valueColor,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickAccessWorkspaceCard(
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
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickNavTile("Market Chart", Icons.Default.Insights, ext.electricBlue, onMarketAnalysis, Modifier.weight(1f).testTag("home_quick_chart"))
                QuickNavTile("Option Chain", Icons.Default.CandlestickChart, ext.optionsPurple, onOptionChain, Modifier.weight(1f).testTag("home_options_tile"))
                QuickNavTile("Index F&O", Icons.AutoMirrored.Filled.TrendingUp, ext.buy, onStockOptions, Modifier.weight(1f).testTag("home_quick_stock_options"))
                QuickNavTile("Futures", Icons.Default.Analytics, ext.cyan, onFuturesAnalysis, Modifier.weight(1f).testTag("home_quick_futures"))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickNavTile("Scanner", Icons.Default.Radar, ext.royalIndigo, onEquityScanner, Modifier.weight(1f).testTag("home_quick_scanner"))
                QuickNavTile("Portfolio", Icons.Default.AccountBalanceWallet, ext.buy, onPortfolioTracker, Modifier.weight(1f).testTag("home_quick_portfolio"))
                QuickNavTile("Backtest", Icons.Default.History, ext.warning, onHistoryBacktest, Modifier.weight(1f).testTag("home_quick_backtest"))
                QuickNavTile("Feed Health", Icons.Default.HealthAndSafety, ext.electricBlue, onRiskFeedHealth, Modifier.weight(1f).testTag("home_quick_feed_health"))
            }
            HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.55f))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = onAiAssistant,
                    color = ext.royalIndigoContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .border(1.dp, ext.royalIndigo.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .testTag("home_ai_assistant_tile")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "AI Research Desk",
                            tint = ext.royalIndigo,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "AI Research Desk",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    onClick = onVisualStudio,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                        .testTag("home_visual_studio_tile")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Palette,
                            contentDescription = "Visual Studio",
                            tint = ext.electricBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Visual Studio",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickNavTile(
    label: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.heightIn(min = 68.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(19.dp))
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
    val statusColor = if (protection.isRiskLocked) ext.sell else ext.buy
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, statusColor.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
            .testTag("daily_loss_protection_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .background(statusColor.copy(alpha = 0.14f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = statusColor, modifier = Modifier.size(17.dp))
                    }
                    Text("CAPITAL PROTECTION GUARDIAN", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
                }
                Surface(
                    color = if (protection.isRiskLocked) ext.sellContainer else ext.buyContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = if (protection.isRiskLocked) "RISK LOCK" else "PROTECTED",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            Text(protection.safeguardSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            val riskProgress = (dailyRisk.usedDailyRiskPct / dailyRisk.maxDailyRiskPct.coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { riskProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (protection.isRiskLocked || dailyRisk.isDailyCapReached) ext.sell else ext.buy
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GuardianStatPill(
                    label = "Capital",
                    value = "₹${String.format(Locale.US, "%,.0f", protection.config.capitalInr)}",
                    modifier = Modifier.weight(1f)
                )
                GuardianStatPill(
                    label = "Risk / Trade",
                    value = "₹${String.format(Locale.US, "%,.0f", protection.maxAllowedRiskPerTradeInr)}",
                    modifier = Modifier.weight(1f)
                )
                GuardianStatPill(
                    label = "Loss Streak",
                    value = "${protection.consecutiveLosses}/${protection.config.maxConsecutiveLosses}",
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onToggleEmergencyStop,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = if (protection.config.emergencyStopActive) "Release Stop" else "Emergency Stop",
                        color = if (protection.config.emergencyStopActive) ext.buy else ext.sell,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onOpenGuardianSettings,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Rules")
                }
                OutlinedButton(
                    onClick = onViewHistory,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("home_history_tile")
                ) {
                    Text("Logs")
                }
            }
        }
    }
}

@Composable
private fun GuardianStatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = SignaloraMonoSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            onClick = onAction,
            color = ext.electricBlue.copy(alpha = 0.1f),
            shape = RoundedCornerShape(50),
            modifier = Modifier.heightIn(min = 36.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = ext.electricBlue
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = actionLabel,
                    tint = ext.electricBlue,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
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
        onClick = onViewHistory,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
    ) {
        Column {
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
                            color = PureWhite.copy(alpha = 0.88f),
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            color = PureWhite.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = PureWhite,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = breadthText,
                        style = MaterialTheme.typography.titleMedium,
                        color = PureWhite,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = lastScanIst,
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite.copy(alpha = 0.88f)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SL Hits Today: ${dailyRisk.stopLossHitsTodayCount} • Event Shield: ${eventShield.riskLevel.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "History",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.electricBlue,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Signal History",
                        tint = ext.electricBlue,
                        modifier = Modifier.size(16.dp)
                    )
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
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (symbolsToShow.isEmpty()) {
                Text(
                    text = "No symbols pinned to your watchlist yet. Add NSE/BSE stocks or indices to track live swings here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onOpenWatchlist,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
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
                        HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.55f))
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
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tabs.forEachIndexed { idx, title ->
                    val selected = selectedTab == idx
                    Surface(
                        onClick = { onSelectTab(idx) },
                        color = if (selected) ext.royalIndigo else Color.Transparent,
                        shape = RoundedCornerShape(9.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) PureWhite else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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
                        HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.55f))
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
    val chgBg = when {
        changePercent == null -> ext.holdContainer
        changePercent >= 0 -> ext.buyContainer
        else -> ext.sellContainer
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(chgBg, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ShowChart,
                    contentDescription = null,
                    tint = chgColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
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
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = lastPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "UNAVAILABLE",
                style = SignaloraMonoSmall,
                fontWeight = FontWeight.Bold
            )
            Surface(color = chgBg, shape = RoundedCornerShape(6.dp)) {
                Text(
                    text = changePercent?.let { "${if (it >= 0) "+" else ""}${fmt(it)}%" } ?: "—",
                    style = SignaloraMonoSmall,
                    color = chgColor,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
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
    val (biasBg, biasFg) = when (eval?.recommendedOptionType) {
        OptionContractType.CE -> ext.buyContainer to ext.buy
        OptionContractType.PE -> ext.sellContainer to ext.sell
        else -> ext.holdContainer to ext.hold
    }
    val (chainStatusLabel, chainStatusColor) = when {
        eval?.isLiveContractValidated == true -> "LIVE CHAIN" to ext.buy
        connectionStatus == FeedConnectionStatus.CONNECTING -> "CONNECTING" to ext.electricBlue
        connectionStatus == FeedConnectionStatus.RECONNECTING -> "RECONNECTING" to ext.warning
        connectionStatus == FeedConnectionStatus.AUTHENTICATION_FAILED -> "AUTH FAILED" to ext.sell
        connectionStatus == FeedConnectionStatus.MARKET_CLOSED -> "MARKET CLOSED" to ext.electricBlue
        connectionStatus == FeedConnectionStatus.OFFLINE ||
            connectionStatus == FeedConnectionStatus.FEED_DISCONNECTED -> "OFFLINE" to ext.sell
        connectionStatus == FeedConnectionStatus.STALE_OPTION_CHAIN -> "STALE DATA" to ext.warning
        connectionStatus == FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED -> "SETUP REQUIRED" to ext.warning
        else -> "DELAYED SPOT" to ext.electricBlue
    }
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .width(172.dp)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(indexSymbol, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold)
                Surface(color = biasBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = when (eval?.recommendedOptionType) {
                            OptionContractType.CE -> "CE BIAS"
                            OptionContractType.PE -> "PE BIAS"
                            else -> "SCAN"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = biasFg,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = eval?.suggestedStrike?.let { "ATM ~${it.toInt()} (${eval.suggestedMoneyness.label})" } ?: "Open Option Chain",
                style = SignaloraMonoSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = chainStatusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = chainStatusColor,
                fontWeight = FontWeight.SemiBold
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
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, fg.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .testTag("event_shield_banner")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(fg.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "NEWS & EVENT SHIELD • ${eventShield.riskLevel.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = fg,
                    fontWeight = FontWeight.ExtraBold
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

@Composable
private fun HomeLiveStatusStrip(
    feedState: FeedConnectionDashboardState,
    onOpenFeedHealth: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val isLiveVerified = feedState.connectionStatus == FeedConnectionStatus.LIVE
    val accentColor = when (feedState.connectionStatus) {
        FeedConnectionStatus.LIVE -> ext.buy
        FeedConnectionStatus.CONNECTING,
        FeedConnectionStatus.RECONNECTING -> ext.electricBlue
        FeedConnectionStatus.DELAYED,
        FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED,
        FeedConnectionStatus.MARKET_CLOSED -> ext.warning
        FeedConnectionStatus.AUTHENTICATION_FAILED,
        FeedConnectionStatus.TOKEN_EXPIRED,
        FeedConnectionStatus.STALE_OPTION_CHAIN,
        FeedConnectionStatus.OFFLINE,
        FeedConnectionStatus.FEED_DISCONNECTED -> ext.sell
    }
    val latencyLabel = if (feedState.lastLatencyMs > 0L) "${feedState.lastLatencyMs} ms" else "-- ms"
    val lastTickDisplay = if (feedState.ticksReceivedCount > 0L) {
        "${feedState.lastReceivedTickIst} (${feedState.ticksReceivedCount} ticks)"
    } else {
        feedState.lastReceivedTickIst
    }

    Surface(
        onClick = onOpenFeedHealth,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isLiveVerified) 1.4.dp else 1.dp,
                color = if (isLiveVerified) ext.buy.copy(alpha = 0.55f) else accentColor.copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("home_live_status_strip")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            accentColor.copy(alpha = 0.11f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Row: Connection Status Badge + Latency Pill + Chevron
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(accentColor, CircleShape)
                    )
                    Text(
                        text = feedState.connectionStatus.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.testTag("home_feed_connection_status")
                    )
                    InstitutionalStatusBadge(feedStatus = feedState.connectionStatus)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = accentColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = latencyLabel,
                            style = SignaloraMonoSmall,
                            color = accentColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .testTag("home_feed_latency")
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Open Feed Health & Provider Controls",
                        tint = ext.electricBlue
                    )
                }
            }

            // Provider Name
            Text(
                text = feedState.providerName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("home_feed_provider_name")
            )

            feedState.configurationWarning?.let { warningText ->
                Surface(
                    color = ext.warningContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_provider_configuration_warning")
                ) {
                    Text(
                        text = warningText,
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }

            // Structured 2x2 Telemetry Grid: Market Timestamp, Feed Status & Data Freshness
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "MARKET TIMESTAMP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = lastTickDisplay,
                        style = SignaloraMonoSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("home_feed_last_tick")
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "DATA SOURCE STATUS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = feedState.dataFreshnessLabel,
                        style = SignaloraMonoSmall,
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("home_feed_freshness")
                    )
                }
            }

            HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.6f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${feedState.marketStatus.label} • 5m Signals Only • Broker Disabled",
                    style = SignaloraMonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (!isLiveVerified) {
                    Text(
                        text = "Data Status →",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.electricBlue,
                        fontWeight = FontWeight.Bold
                    )
                }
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
