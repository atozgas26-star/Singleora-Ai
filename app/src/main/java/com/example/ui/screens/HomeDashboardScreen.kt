package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.AutomaticScanStatus
import com.example.domain.model.DataFreshness
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.OptionContractType
import com.example.domain.model.SegmentAvailabilityStatus
import com.example.domain.model.SignalType
import com.example.domain.model.TradingSignal
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.IstClockBanner
import com.example.ui.components.SignalBadge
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
    val signalHistoryState by viewModel.signalHistoryState.collectAsStateWithLifecycle()
    val alerts by viewModel.alerts.collectAsStateWithLifecycle()
    val ext = LocalSignaloraColors.current

    val unreadAlerts = alerts.count { !it.readFlag }
    val benchmarkQuotes = IndianMarketCatalog.defaultBenchmarks.mapNotNull { sym ->
        quotes.firstOrNull { it.instrument.symbol == sym }
    }
    val allHistory = (signalHistoryState as? UiState.Success)?.data.orEmpty()
    val activeRecordsCount = allHistory.count { it.status == "ACTIVE" || it.status == "TARGET_1_HIT" || it.status == "TARGET_2_HIT" }
    val strongBuyCount = autoSignals.count { it.signalType == SignalType.STRONG_BUY }
    val strongSellCount = autoSignals.count { it.signalType == SignalType.STRONG_SELL }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Brand Header + Engine Status Pill
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Image(
                            painter = painterResource(id = R.drawable.img_signalora_icon_1796987029014),
                            contentDescription = "Signalora AI Brand Icon",
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "SIGNALORA AI",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "100% FREE • SIGNALS ONLY • CAPITAL PROTECTION",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.electricBlue
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { viewModel.refreshMarketData() },
                            modifier = Modifier.testTag("refresh_market_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh Market Data")
                        }
                        IconButton(
                            onClick = onNavigateAlerts,
                            modifier = Modifier.testTag("alerts_bell_button")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (unreadAlerts > 0) {
                                        Badge { Text("$unreadAlerts") }
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Notifications, contentDescription = "Alerts and Notifications")
                            }
                        }
                    }
                }
            }

            if (isRefreshing) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            // Live IST Clock & Exchange Status
            item {
                IstClockBanner(istClock = istClock, marketStatus = marketStatus)
            }

            // Engine Mode, Legal Compliance Gate & Honest Feed Disclosure Banner
            item {
                val enginePaused = systemConfig.signalEnginePaused
                val isLicensed = telemetry.providerMode == "LICENSED_PROXY" && telemetry.endpointConfigured
                val legalReady = systemConfig.legalComplianceVerified && systemConfig.sebiApprovalActive
                Surface(
                    color = when {
                        enginePaused || autoScanOutcome.isAutoPausedByProtection -> ext.sellContainer
                        isLicensed && legalReady -> ext.buyContainer
                        else -> ext.warningContainer
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = when {
                                enginePaused -> "ENGINE STATUS: PAUSED BY ADMIN (NO TRADE)"
                                autoScanOutcome.isAutoPausedByProtection -> "CAPITAL PROTECTION: ${autoScanOutcome.status.label}"
                                !legalReady -> "COMPLIANCE GATE PENDING • NON-ACTIONABLE PREVIEW"
                                isLicensed -> "100% FREE AUTO ENGINE • LICENSED REAL-TIME FEED"
                                else -> "100% FREE AUTO ENGINE • PUBLIC DELAYED FEED"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                enginePaused || autoScanOutcome.isAutoPausedByProtection -> ext.sell
                                isLicensed && legalReady -> ext.buy
                                else -> ext.warning
                            }
                        )
                        Text(
                            text = if (legalReady && isLicensed) {
                                lastAutoScanIst
                            } else {
                                "$lastAutoScanIst. Live actionable recommendations require Indian securities-law verification, applicable SEBI authorization, and licensed market data. Signalora AI does not claim SEBI registration unless verified."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Major Indian Indices Strip (NIFTY 50, BANK NIFTY, SENSEX, FINNIFTY, MIDCPNIFTY)
            item {
                Text(
                    text = "INDIAN MARKET INDICES",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (benchmarkQuotes.isEmpty()) {
                        items(IndianMarketCatalog.defaultBenchmarks) { sym ->
                            val inst = IndianMarketCatalog.findBySymbol(sym)!!
                            IndexBenchmarkCard(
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
                            IndexBenchmarkCard(quote = q, onClick = { onOpenSymbol(q.instrument.symbol) })
                        }
                    }
                }
            }

            // Market Direction & Automatic Signals Summary Card
            item {
                val nifty = benchmarkQuotes.firstOrNull { it.instrument.symbol == "NIFTY50" }
                val dirText = when {
                    nifty?.changePercent == null -> "Awaiting live/delayed exchange feed"
                    nifty.changePercent > 0.35 -> "Bullish Breadth (+${String.format(Locale.US, "%.2f", nifty.changePercent)}%)"
                    nifty.changePercent < -0.35 -> "Bearish Pressure (${String.format(Locale.US, "%.2f", nifty.changePercent)}%)"
                    else -> "Range-Bound / Consolidating (${String.format(Locale.US, "%.2f", nifty.changePercent)}%)"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.horizontalGradient(listOf(RoyalIndigo, ElectricBlue.copy(alpha = 0.85f))))
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("CAPITAL-PROTECTED ENGINE SUMMARY (FREE)", style = MaterialTheme.typography.labelSmall, color = PureWhite.copy(alpha = 0.8f))
                        Text(dirText, style = MaterialTheme.typography.titleMedium, color = PureWhite, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${autoScanOutcome.status.label} • ${if (systemConfig.singleBestSignalOnly) "Max 1 Best Opportunity" else "${autoSignals.size} Signals"} • Strong BUY: $strongBuyCount • Strong SELL: $strongSellCount • $activeRecordsCount Open",
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite.copy(alpha = 0.92f)
                        )
                    }
                }
            }

            // Automatic Index Options CE/PE Spotlight
            if (optionEvals.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("INDEX OPTIONS CE / PE SPOTLIGHT", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "Open Options Engine",
                            style = MaterialTheme.typography.labelMedium,
                            color = ext.electricBlue,
                            modifier = Modifier.clickable(onClick = onNavigateOptions).padding(4.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(optionEvals, key = { it.indexSymbol }) { eval ->
                            OptionSpotlightCard(eval = eval, onClick = onNavigateOptions)
                        }
                    }
                }
            }

            // Segment Live Availability Matrix
            item {
                Text("INDIAN MARKET SEGMENTS STATUS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MarketSegment.entries) { seg ->
                        val status = IndianMarketCatalog.getSegmentAvailability(seg, systemConfig.providerMode)
                        val color = when (status) {
                            SegmentAvailabilityStatus.LIVE_LICENSED -> ext.buy
                            SegmentAvailabilityStatus.DELAYED_PUBLIC -> ext.electricBlue
                            SegmentAvailabilityStatus.PENDING_LICENSED_FEED -> ext.warning
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(seg.displayName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Text(status.label, style = MaterialTheme.typography.labelSmall, color = color)
                            }
                        }
                    }
                }
            }

            // Quick Actions Grid (Options, AI Assistant, Visual Studio 1K/2K/4K, History)
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile("Options CE/PE", Icons.Default.BarChart, onNavigateOptions, Modifier.weight(1f).testTag("home_options_tile"))
                    QuickActionTile("AI Assistant", Icons.Default.AutoAwesome, onNavigateAiAssistant, Modifier.weight(1f).testTag("home_ai_assistant_tile"))
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile("Visual Studio", Icons.Default.Brush, onNavigateVisualStudio, Modifier.weight(1f).testTag("home_visual_studio_tile"))
                    QuickActionTile("History & P&L", Icons.Default.History, onNavigateHistory, Modifier.weight(1f).testTag("home_history_tile"))
                }
            }

            // Top Auto-Generated Opportunity or Explicit NO TRADE State
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (systemConfig.singleBestSignalOnly) "BEST VALIDATED OPPORTUNITY (CAPITAL PROTECTED)" else "AUTO-GENERATED STOCK SIGNALS",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Scanner",
                        style = MaterialTheme.typography.labelMedium,
                        color = ext.electricBlue,
                        modifier = Modifier.clickable(onClick = onNavigateScanner).padding(4.dp)
                    )
                }
            }

            if (autoScanOutcome.noTradeReason != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (autoScanOutcome.isAutoPausedByProtection) ext.sellContainer else ext.warningContainer
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("home_no_trade_card")
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = autoScanOutcome.status.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (autoScanOutcome.isAutoPausedByProtection) ext.sell else ext.warning
                            )
                            Text(
                                text = autoScanOutcome.noTradeReason!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (autoSignals.isNotEmpty()) {
                items(autoSignals.take(6), key = { it.id }) { sig ->
                    AutoSignalSummaryCard(signal = sig, onClick = { onOpenSymbol(sig.instrument.symbol) })
                }
            }

            item {
                Text(
                    text = "Disclaimer: 100% free analytical signals only—zero automatic broker orders, zero customer funds, zero martingale/loss-recovery, and zero guaranteed profits. Live actionable publishing requires legal compliance & licensed data.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun IndexBenchmarkCard(quote: MarketQuote, onClick: () -> Unit) {
    val ext = LocalSignaloraColors.current
    val chg = quote.changePercent
    val chgColor = when {
        chg == null -> ext.hold
        chg >= 0 -> ext.buy
        else -> ext.sell
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .width(178.dp)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(quote.instrument.symbol, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                DataFreshnessChip(freshness = quote.freshness)
            }
            Spacer(Modifier.height(8.dp))
            Text(quote.lastPrice?.let { "₹${String.format(Locale.US, "%,.2f", it)}" } ?: "UNAVAILABLE", style = SignaloraMonoLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                text = chg?.let { "${if (it >= 0) "+" else ""}${String.format(Locale.US, "%.2f", it)}% • ${quote.instrument.exchange.name}" } ?: "${quote.instrument.exchange.name} • Offline",
                style = SignaloraMonoSmall,
                color = chgColor
            )
        }
    }
}

@Composable
private fun OptionSpotlightCard(eval: IndexOptionEvaluation, onClick: () -> Unit) {
    val ext = LocalSignaloraColors.current
    val badgeColor = when (eval.recommendedOptionType) {
        OptionContractType.CE -> ext.buy
        OptionContractType.PE -> ext.sell
        OptionContractType.NONE -> ext.hold
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .width(210.dp)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(eval.indexSymbol, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = if (eval.recommendedOptionType == OptionContractType.NONE) "HOLD" else "${eval.recommendedOptionType.label} BIAS",
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = if (eval.validatedSignal != null) {
                    eval.validatedSignal.actionHeadline()
                } else {
                    "Strike ~${eval.suggestedStrike?.toInt() ?: "N/A"} (${eval.suggestedMoneyness.label}) • ${eval.confidenceScore}%"
                },
                style = SignaloraMonoSmall
            )
            Text(
                text = if (eval.isLiveContractValidated) "LIVE VALIDATED" else "DEMO MODE (Spot Bias Only)",
                style = MaterialTheme.typography.labelSmall,
                color = if (eval.isLiveContractValidated) ext.buy else ext.warning
            )
        }
    }
}

@Composable
private fun QuickActionTile(title: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ext = LocalSignaloraColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp)).clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(34.dp).background(ext.electricBlue.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = ext.electricBlue, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AutoSignalSummaryCard(signal: TradingSignal, onClick: () -> Unit) {
    val ext = LocalSignaloraColors.current
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp)).clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(signal.actionHeadline(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${signal.instrument.exchange.name} • ${signal.instrument.segment.displayName} • ${signal.timeframe.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SignalBadge(signalType = signal.signalType)
            }
            Text("Entry ₹${signal.entryLow}–₹${signal.entryHigh} | SL ₹${signal.stopLoss} | T1 ₹${signal.target1}", style = SignaloraMonoSmall, color = ext.buy)
            Text("R:R ${signal.riskReward}:1 • Conf ${signal.confidenceScore}% • IST ${signal.generatedAtIst}", style = SignaloraMonoSmall, color = ext.electricBlue)
        }
    }
}
