package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.analysis.BestOpportunitySignal
import com.example.domain.analysis.BestSignalAction
import com.example.domain.model.MarketQuote
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.TerminalGlassCard
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoLarge
import com.example.ui.theme.SignaloraMonoMedium
import com.example.ui.theme.SignaloraMonoSmall
import java.util.Locale

@Composable
fun SignaloraBestOpportunityCard(
    signal: BestOpportunitySignal,
    onViewFullAnalysis: () -> Unit,
    onOpenSymbol: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    var showFullBreakdown by remember { mutableStateOf(false) }

    val accentColor = when (signal.action) {
        BestSignalAction.BUY_CE, BestSignalAction.BUY_STOCK, BestSignalAction.BUY_FUTURES -> ext.buy
        BestSignalAction.BUY_PE -> ext.sell
        BestSignalAction.WAIT -> ext.warning
        BestSignalAction.NO_TRADE -> ext.electricBlue
    }

    TerminalGlassCard(
        accentColor = accentColor,
        cornerRadius = 20.dp,
        contentPadding = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("signalora_best_opportunity_card")
    ) {
        // Header Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(ext.heroGradientStart, accentColor.copy(alpha = if (ext.isDark) 0.35f else 0.85f))
                    )
                )
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SIGNALORA AI BEST OPPORTUNITY",
                        style = MaterialTheme.typography.labelMedium,
                        color = PureWhite,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "DhanHQ API v2 Multi-Factor Research • No Order Execution",
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite.copy(alpha = 0.82f)
                    )
                }
                DataFreshnessChip(freshness = signal.dataFreshness)
            }
        }

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = signal.displayHeadline(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val meta = buildString {
                        append(signal.instrumentName)
                        signal.expiryDate?.takeIf { it.isNotBlank() }?.let { append(" • Expiry: $it") }
                        signal.underlyingPrice?.let { append(" • Spot: ₹${fmt(it)}") }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = accentColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                ) {
                    Text(
                        text = signal.action.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = accentColor,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (signal.action.isActionable) {
                // Entry Zone, Stop Loss, Target 1, Target 2
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OpportunityMetricCell(
                        label = "ENTRY ZONE",
                        value = if (signal.entryZoneLow != null && signal.entryZoneHigh != null) {
                            "₹${fmt(signal.entryZoneLow)}–₹${fmt(signal.entryZoneHigh)}"
                        } else "—",
                        color = ext.electricBlue,
                        modifier = Modifier.weight(1f)
                    )
                    OpportunityMetricCell(
                        label = "STOP LOSS",
                        value = signal.stopLoss?.let { "₹${fmt(it)}" } ?: "—",
                        color = ext.sell,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OpportunityMetricCell(
                        label = "TARGET 1",
                        value = signal.target1?.let { "₹${fmt(it)}" } ?: "—",
                        color = ext.buy,
                        modifier = Modifier.weight(1f)
                    )
                    OpportunityMetricCell(
                        label = "TARGET 2",
                        value = signal.target2?.let { "₹${fmt(it)}" } ?: "—",
                        color = ext.buy,
                        modifier = Modifier.weight(1f)
                    )
                    OpportunityMetricCell(
                        label = "R:R RATIO",
                        value = signal.riskRewardRatio?.let { "1 : ${fmt(it)}" } ?: "—",
                        color = ext.optionsPurple,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Explainable AI Confidence Bar
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "EXPLAINABLE AI CONFIDENCE (NOT GUARANTEED)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${signal.confidenceScore}%",
                            style = SignaloraMonoMedium,
                            color = accentColor,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (signal.confidenceScore / 100f).coerceIn(0f, 1f) },
                        color = accentColor,
                        trackColor = ext.elevatedSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }

                // Multi-Factor Confirmations
                Surface(
                    color = ext.elevatedSurface.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Market Structure: ${signal.marketStructureSummary}", style = MaterialTheme.typography.bodySmall)
                        Text("Options Confirmation: ${signal.optionsConfirmationSummary}", style = MaterialTheme.typography.bodySmall)
                        Text("Volume Confirmation: ${signal.volumeConfirmationSummary}", style = MaterialTheme.typography.bodySmall)
                        Text("Order-Flow Proxy: ${signal.orderFlowProxySummary}", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = "Generated: ${signal.generationTimeIst} • Expires: ${signal.signalExpiryIst}",
                            style = SignaloraMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Honest WAIT / NO TRADE state
                Surface(
                    color = accentColor.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${signal.action.label} — RESEARCH SAFETY GATE ACTIVE",
                            style = MaterialTheme.typography.labelMedium,
                            color = accentColor,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = signal.statusReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Evaluated ${signal.candidatesEvaluated} instruments at ${signal.generationTimeIst}",
                            style = SignaloraMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showFullBreakdown) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = ext.cardBorder)
                    if (signal.factorBreakdown.isNotEmpty()) {
                        Text(
                            text = "FACTOR CONTRIBUTION BREAKDOWN",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.electricBlue,
                            fontWeight = FontWeight.Bold
                        )
                        signal.factorBreakdown.forEach { factor ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(factor.factorName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                Text(
                                    text = "${factor.score}/${factor.maxScore} (${factor.bias.label})",
                                    style = SignaloraMonoSmall,
                                    color = if (factor.dataAvailable) ext.buy else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Text(
                        text = "Risk Note: ${signal.volatilityRiskNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.warning
                    )
                    if (signal.invalidationConditions.isNotEmpty()) {
                        Text(
                            text = "Invalidation Conditions:",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.sell,
                            fontWeight = FontWeight.Bold
                        )
                        signal.invalidationConditions.forEach { cond ->
                            Text("• $cond", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        showFullBreakdown = !showFullBreakdown
                        onViewFullAnalysis()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.electricBlue, contentColor = PureWhite),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("best_opportunity_view_analysis_btn")
                ) {
                    Icon(
                        imageVector = if (showFullBreakdown) Icons.Default.ExpandLess else Icons.Default.Analytics,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (showFullBreakdown) "HIDE FACTOR BREAKDOWN" else "VIEW FULL ANALYSIS", fontWeight = FontWeight.Bold)
                }
                if (signal.action.isActionable && signal.instrumentSymbol != "NO_TRADE") {
                    OutlinedButton(
                        onClick = { onOpenSymbol(signal.instrumentSymbol) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Chart")
                    }
                }
            }
        }
    }
}

@Composable
fun MarketBreadthSummaryStrip(
    quotes: List<MarketQuote>,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    val validEquities = quotes.filter { !it.instrument.isIndex && it.lastPrice != null && it.changePercent != null }
    val advancers = validEquities.count { (it.changePercent ?: 0.0) > 0.0 }
    val decliners = validEquities.count { (it.changePercent ?: 0.0) < 0.0 }
    val unchanged = validEquities.size - advancers - decliners
    val trendLabel = when {
        validEquities.isEmpty() -> "AWAITING VERIFIED DHAN FEED"
        advancers >= decliners * 1.4 -> "BROAD BULLISH BREADTH"
        decliners >= advancers * 1.4 -> "BROAD BEARISH BREADTH"
        else -> "MIXED / RANGE-BOUND BREADTH"
    }
    val trendColor = when {
        validEquities.isEmpty() -> MaterialTheme.colorScheme.onSurfaceVariant
        advancers >= decliners * 1.4 -> ext.buy
        decliners >= advancers * 1.4 -> ext.sell
        else -> ext.warning
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
            .testTag("market_breadth_strip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("MARKET BREADTH & TREND", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                Text(trendLabel, style = MaterialTheme.typography.labelMedium, color = trendColor, fontWeight = FontWeight.ExtraBold)
            }
            Text(
                text = if (validEquities.isEmpty()) "Adv — / Dec —" else "Adv $advancers • Dec $decliners • Flat $unchanged",
                style = SignaloraMonoSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun OpportunityMetricCell(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    Column(
        modifier = modifier
            .background(ext.elevatedSurface.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
            .border(1.dp, color.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = SignaloraMonoMedium, color = color, fontWeight = FontWeight.ExtraBold)
    }
}

private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
