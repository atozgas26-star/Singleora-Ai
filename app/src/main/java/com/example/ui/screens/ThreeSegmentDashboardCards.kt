package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.analysis.AutomaticExitUpdate
import com.example.domain.analysis.GlobalBestSignalReport
import com.example.domain.analysis.SegmentDecisionType
import com.example.domain.analysis.SegmentResearchDecision
import com.example.domain.model.NextBestTradeOpportunity
import com.example.domain.model.OptionContractType
import com.example.domain.model.TradeActionType
import com.example.ui.components.DataFreshnessChip
import com.example.ui.theme.HighlightCyan
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoSmall
import java.util.Locale

@Composable
private fun decisionColors(decision: SegmentDecisionType): Pair<Color, Color> {
    val ext = LocalSignaloraColors.current
    return when (decision) {
        SegmentDecisionType.BUY, SegmentDecisionType.BUY_CE -> ext.buy to ext.buyContainer
        SegmentDecisionType.SELL, SegmentDecisionType.BUY_PE -> ext.sell to ext.sellContainer
        SegmentDecisionType.NO_TRADE -> ext.hold to ext.holdContainer
    }
}

@Composable
private fun DecisionStatusPill(
    decision: SegmentDecisionType,
    modifier: Modifier = Modifier
) {
    val (fg, bg) = decisionColors(decision)
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier.border(1.dp, fg.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = decision.label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun GlobalBestSignalHeroCard(
    report: GlobalBestSignalReport,
    matchedOpportunity: NextBestTradeOpportunity?,
    activeExitAlerts: List<AutomaticExitUpdate>,
    onInspectSymbol: (String) -> Unit,
    onAskAiAssistant: () -> Unit,
    onReviewTrade: (NextBestTradeOpportunity) -> Unit,
    onViewHistory: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val winner = report.globalBest
    val (fg, _) = decisionColors(winner.decision)
    var showRejected by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, if (report.hasQualifiedGlobalTrade) fg.copy(alpha = 0.65f) else ext.royalIndigo.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
            .testTag("next_best_option_card")
    ) {
        Column(modifier = Modifier.testTag("home_global_best_signal_card")) {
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
                            text = "GLOBAL BEST SIGNAL AI",
                            style = MaterialTheme.typography.labelMedium,
                            color = PureWhite,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "1 Strongest Qualified Setup Across All 3 Engines • Manual Execution Only",
                            style = MaterialTheme.typography.labelSmall,
                            color = HighlightCyan.copy(alpha = 0.92f)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    DataFreshnessChip(freshness = winner.freshness)
                }
            }

            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            Icon(Icons.Default.Warning, contentDescription = "Active Exit Alert", tint = ext.sell, modifier = Modifier.size(20.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "EXIT / INVALIDATED • ${latestExit.symbol} (${latestExit.newStatus.label})",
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
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Inspect Exit", tint = ext.sell)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DecisionStatusPill(decision = winner.decision)
                    Surface(
                        color = ext.royalIndigoContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = if (report.hasQualifiedGlobalTrade) "${winner.engine.shortLabel} • ${winner.confidenceScore}%" else "AI RISK GUARDIAN",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.electricBlue,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = winner.contractHeadline,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )

                if (report.hasQualifiedGlobalTrade) {
                    LinearProgressIndicator(
                        progress = { (winner.confidenceScore / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = fg
                    )
                    CompactLevelsGrid(decision = winner)
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (report.hasQualifiedGlobalTrade) "WHY THIS BEAT REJECTED CANDIDATES" else "RISK GUARDIAN EXPLANATION",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = ext.electricBlue
                        )
                        Text(
                            text = report.selectionRationale,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${report.marketBreadthSummary} • Updated ${report.generatedAtIst}",
                            style = SignaloraMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Expandable Rejected Opportunities drawer
                if (report.rejectedCandidates.isNotEmpty()) {
                    Surface(
                        onClick = { showRejected = !showRejected },
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .border(1.dp, ext.cardBorder, RoundedCornerShape(10.dp))
                            .testTag("home_rejected_opportunities_toggle")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Rejected Opportunities (${report.rejectedCandidates.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = if (showRejected) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Toggle Rejected Opportunities"
                            )
                        }
                    }

                    AnimatedVisibility(visible = showRejected) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            report.rejectedCandidates.take(6).forEach { rej ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "[${rej.engine.shortLabel}] ${rej.displayName}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "${rej.candidateDecision.label} • ${rej.confidenceScore}%",
                                                style = SignaloraMonoSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = rej.rejectionReason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Manual Execution Only Controls
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (matchedOpportunity != null && matchedOpportunity.actionType != TradeActionType.NO_TRADE) {
                        Button(
                            onClick = { onReviewTrade(matchedOpportunity) },
                            colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("hero_review_trade_button")
                        ) {
                            Text("Manual Review", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = onAskAiAssistant,
                            colors = ButtonDefaults.buttonColors(containerColor = ext.royalIndigo, contentColor = PureWhite),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("hero_ask_ai_button")
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Ask AI Assistant", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (report.hasQualifiedGlobalTrade) {
                        OutlinedButton(
                            onClick = { onInspectSymbol(winner.underlyingSymbol) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Chart")
                        }
                    }
                    OutlinedButton(
                        onClick = onViewHistory,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("History")
                    }
                }
            }
        }
    }
}

@Composable
fun EquityStocksEngineCard(
    decision: SegmentResearchDecision,
    onInspectSymbol: (String) -> Unit,
    onOpenScanner: () -> Unit
) {
    SegmentEngineCardShell(
        engineTitle = "ENGINE A • EQUITY STOCKS",
        engineSubtitle = "NSE & BSE Listed Stocks • BUY / SELL / NO TRADE",
        icon = Icons.AutoMirrored.Filled.ShowChart,
        decision = decision,
        testTag = "home_engine_equity_card",
        primaryActionLabel = if (decision.decision.isActionable) "Open ${decision.symbol}" else "Open Equity Scanner",
        onPrimaryAction = {
            if (decision.decision.isActionable) onInspectSymbol(decision.symbol) else onOpenScanner()
        }
    )
}

@Composable
fun StockOptionsEngineCard(
    decision: SegmentResearchDecision,
    onOpenStockOptions: (String) -> Unit
) {
    SegmentEngineCardShell(
        engineTitle = "ENGINE B • STOCK OPTIONS F&O",
        engineSubtitle = "Eligible NSE & BSE Stock Derivatives • BUY CE / BUY PE / NO TRADE",
        icon = Icons.Default.CandlestickChart,
        decision = decision,
        testTag = "home_engine_stock_options_card",
        primaryActionLabel = "Inspect F&O Chain",
        onPrimaryAction = {
            val target = if (decision.underlyingSymbol == "STOCK_FNO") "RELIANCE" else decision.underlyingSymbol
            onOpenStockOptions(target)
        }
    )
}

@Composable
fun IndexOptionsEngineCard(
    bestDecision: SegmentResearchDecision,
    allIndices: List<SegmentResearchDecision>,
    onOpenIndexOptions: (String) -> Unit
) {
    val ext = LocalSignaloraColors.current
    var selectedIdxSymbol by remember(bestDecision.underlyingSymbol) {
        mutableStateOf(
            allIndices.firstOrNull { it.underlyingSymbol == bestDecision.underlyingSymbol }?.underlyingSymbol
                ?: allIndices.firstOrNull()?.underlyingSymbol
                ?: "NIFTY50"
        )
    }
    val active = allIndices.firstOrNull { it.underlyingSymbol == selectedIdxSymbol } ?: bestDecision
    val (fg, _) = decisionColors(active.decision)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            .testTag("home_engine_index_options_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(ext.royalIndigoContainer, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Insights, contentDescription = "Index Options Engine", tint = ext.electricBlue, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("ENGINE C • INDEX OPTIONS F&O", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                        Text("NIFTY • BANKNIFTY • FINNIFTY • MIDCPNIFTY • SENSEX • BANKEX", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                DecisionStatusPill(decision = active.decision)
            }

            if (allIndices.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(allIndices, key = { it.underlyingSymbol }) { item ->
                        val itemSelected = item.underlyingSymbol == active.underlyingSymbol
                        FilterChip(
                            selected = itemSelected,
                            onClick = { selectedIdxSymbol = item.underlyingSymbol },
                            label = {
                                Text(
                                    text = "${item.displayName.substringBefore(" ")} • ${item.decision.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (itemSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        )
                    }
                }
            }

            SegmentDecisionDetailsBody(decision = active)

            OutlinedButton(
                onClick = { onOpenIndexOptions(active.underlyingSymbol) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("home_open_index_chain_button")
            ) {
                Text("Open ${active.displayName.substringBefore(" ")} Option Chain", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SegmentEngineCardShell(
    engineTitle: String,
    engineSubtitle: String,
    icon: ImageVector,
    decision: SegmentResearchDecision,
    testTag: String,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    val (fg, _) = decisionColors(decision.decision)

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
            .testTag(testTag)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(ext.royalIndigoContainer, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = engineTitle, tint = ext.electricBlue, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(engineTitle, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                        Text(engineSubtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(8.dp))
                DecisionStatusPill(decision = decision.decision)
            }

            SegmentDecisionDetailsBody(decision = decision)

            OutlinedButton(
                onClick = onPrimaryAction,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(primaryActionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SegmentDecisionDetailsBody(decision: SegmentResearchDecision) {
    val ext = LocalSignaloraColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = decision.contractHeadline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${decision.marketDirection} • ${decision.confidenceScore}%",
                style = SignaloraMonoSmall,
                color = ext.electricBlue,
                fontWeight = FontWeight.Bold
            )
        }

        if (decision.decision.isActionable) {
            CompactLevelsGrid(decision = decision)
        }

        Text(
            text = decision.reasoning,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Time: ${decision.signalTimestampIst}",
                style = SignaloraMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Valid: ${decision.signalValidityIst}",
                style = SignaloraMonoSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CompactLevelsGrid(decision: SegmentResearchDecision) {
    val ext = LocalSignaloraColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricCell("ENTRY", decision.entryPrice?.let { "₹${fmt2(it)}" } ?: "N/A", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                MetricCell("STOP LOSS", decision.stopLoss?.let { "₹${fmt2(it)}" } ?: "N/A", ext.sell, Modifier.weight(1f))
                MetricCell("TARGET 1 / 2", listOfNotNull(decision.target1, decision.target2).joinToString(" / ") { "₹${fmt2(it)}" }.ifBlank { "N/A" }, ext.buy, Modifier.weight(1.3f))
            }
            HorizontalDivider(color = ext.cardBorder)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MetricCell("R:R", decision.riskReward?.let { "1:${fmt2(it)}" } ?: "N/A", ext.electricBlue, Modifier.weight(1f))
                if (decision.optionType != OptionContractType.NONE) {
                    MetricCell("LOT / EXPIRY", "${decision.lotSize ?: "N/A"} • ${decision.expiryDateIst ?: "N/A"}", MaterialTheme.colorScheme.onSurface, Modifier.weight(1.5f))
                } else {
                    MetricCell("EXCHANGE", decision.exchange.name, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                }
                MetricCell("CONFIDENCE", "${decision.confidenceScore}%", ext.buy, Modifier.weight(0.8f))
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = SignaloraMonoSmall, color = valueColor, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun InstitutionalNavigationCards(
    onOpenAiAssistant: () -> Unit,
    onOpenSignalHistory: () -> Unit,
    onOpenOwnerSettings: () -> Unit
) {
    val ext = LocalSignaloraColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        QuickPortalTile(
            title = "AI Assistant",
            subtitle = "3-Segment Research",
            icon = Icons.Default.AutoAwesome,
            tint = ext.electricBlue,
            testTag = "home_ai_assistant_card",
            onClick = onOpenAiAssistant,
            modifier = Modifier.weight(1f)
        )
        QuickPortalTile(
            title = "Signal History",
            subtitle = "Win Rate & Log",
            icon = Icons.Default.History,
            tint = ext.buy,
            testTag = "home_signal_history_card",
            onClick = onOpenSignalHistory,
            modifier = Modifier.weight(1f)
        )
        QuickPortalTile(
            title = "Owner Settings",
            subtitle = "Risk & Security",
            icon = Icons.Default.AdminPanelSettings,
            tint = ext.royalIndigo,
            testTag = "home_owner_settings_card",
            onClick = onOpenOwnerSettings,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun QuickPortalTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 1.dp,
        modifier = modifier
            .heightIn(min = 84.dp)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(22.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
