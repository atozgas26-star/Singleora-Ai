package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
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
import com.example.domain.analysis.FnoSignalAction
import com.example.domain.analysis.SingleBestFnoSignal
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.DataSourceTimestampStrip
import com.example.ui.components.PulsingStatusDot
import com.example.ui.components.TerminalGlassCard
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoLarge
import com.example.ui.theme.SignaloraMonoMedium
import com.example.ui.theme.SignaloraMonoSmall
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FnoSingleSignalHeroCard(
    signal: SingleBestFnoSignal,
    dataSourceLabel: String,
    onSaveSignalToHistory: (SingleBestFnoSignal) -> Unit,
    onOpenOptionChain: (String) -> Unit,
    onAskAiAssistant: () -> Unit,
    onReconnectFeed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    var showSevenPillars by remember { mutableStateOf(!signal.action.isActionable) }

    val accentColor = when (signal.action) {
        FnoSignalAction.BUY_CE, FnoSignalAction.SELL_PE -> ext.buy
        FnoSignalAction.BUY_PE, FnoSignalAction.SELL_CE -> ext.sell
        FnoSignalAction.FEED_NOT_CONNECTED -> ext.warning
        FnoSignalAction.NO_TRADE -> ext.electricBlue
    }
    val actionBg = when (signal.action) {
        FnoSignalAction.BUY_CE, FnoSignalAction.SELL_PE -> ext.buyContainer
        FnoSignalAction.BUY_PE, FnoSignalAction.SELL_CE -> ext.sellContainer
        FnoSignalAction.FEED_NOT_CONNECTED -> ext.warningContainer
        FnoSignalAction.NO_TRADE -> ext.holdContainer
    }
    val animatedConfidence by animateFloatAsState(
        targetValue = (signal.confidenceScore / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 450),
        label = "fno_confidence_progress"
    )

    TerminalGlassCard(
        accentColor = accentColor,
        cornerRadius = 20.dp,
        contentPadding = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("fno_single_best_signal_card")
    ) {
        // Luminous Institutional Header Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            ext.heroGradientStart,
                            accentColor.copy(alpha = if (ext.isDark) 0.34f else 0.85f)
                        )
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PulsingStatusDot(color = if (signal.feedConnected) accentColor else ext.warning, isPulsing = signal.feedConnected)
                        Text(
                            text = "AI SINGLE TRADE SIGNAL • F&O ENGINE",
                            style = MaterialTheme.typography.labelMedium,
                            color = PureWhite,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Text(
                        text = "1 Best Setup • 7-Pillar Confirmation • Manual Execution Only",
                        style = MaterialTheme.typography.labelSmall,
                        color = PureWhite.copy(alpha = 0.82f)
                    )
                }
                Spacer(Modifier.width(8.dp))
                DataFreshnessChip(freshness = signal.freshness)
            }
        }

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Action Pill + Contract Headline
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = signal.contractHeadline,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val subtitleText = when (signal.action) {
                        FnoSignalAction.FEED_NOT_CONNECTED ->
                            "Authorized Live F&O Option Chain Required • Zero Simulated Trades"
                        FnoSignalAction.NO_TRADE ->
                            "Evaluated ${signal.evaluatedInstrumentsCount} F&O instruments • Waiting for full confirmation"
                        else -> buildString {
                            append("${signal.displayName} (${signal.exchange.name})")
                            signal.expiryDateIst?.let { append(" • Exp $it") }
                            signal.lotSize?.let { append(" • Lot $it") }
                        }
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = actionBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                ) {
                    Text(
                        text = signal.action.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            if (signal.action == FnoSignalAction.FEED_NOT_CONNECTED) {
                Surface(
                    color = ext.warningContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.warning.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .testTag("fno_feed_not_connected_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudOff,
                            contentDescription = "Feed not connected",
                            tint = ext.warning,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "FEED NOT CONNECTED",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = ext.warning
                            )
                            Text(
                                text = signal.feedStatusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            } else if (signal.action.isActionable) {
                // Entry, Stop-Loss (Red), Target 1, Target 2, Target 3 (Emerald Green)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SignalPriceTile(
                        label = "ENTRY",
                        value = signal.entryPrice?.let { "₹${fmt2(it)}" } ?: "—",
                        valueColor = ext.electricBlue,
                        modifier = Modifier.weight(1f)
                    )
                    SignalPriceTile(
                        label = "STOP LOSS",
                        value = signal.stopLoss?.let { "₹${fmt2(it)}" } ?: "—",
                        valueColor = ext.sell,
                        modifier = Modifier.weight(1f)
                    )
                    SignalPriceTile(
                        label = "RISK : REWARD",
                        value = signal.riskReward?.let { "1 : ${fmt2(it)}" } ?: "—",
                        valueColor = ext.optionsPurple,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SignalPriceTile(
                        label = "TARGET 1",
                        value = signal.target1?.let { "₹${fmt2(it)}" } ?: "—",
                        valueColor = ext.buy,
                        modifier = Modifier.weight(1f)
                    )
                    SignalPriceTile(
                        label = "TARGET 2",
                        value = signal.target2?.let { "₹${fmt2(it)}" } ?: "—",
                        valueColor = ext.buy,
                        modifier = Modifier.weight(1f)
                    )
                    SignalPriceTile(
                        label = "TARGET 3",
                        value = signal.target3?.let { "₹${fmt2(it)}" } ?: "—",
                        valueColor = ext.buy,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Confidence Meter + Expiry & Validity Timestamps
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AI CONFIRMATION CONFIDENCE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${signal.confidenceScore}%",
                            style = SignaloraMonoMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = accentColor
                        )
                    }
                    LinearProgressIndicator(
                        progress = { animatedConfidence },
                        color = accentColor,
                        trackColor = ext.elevatedSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Generated: ${signal.generatedAtIst}",
                            style = SignaloraMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Valid Till: ${signal.signalValidityIst}",
                            style = SignaloraMonoSmall,
                            color = ext.electricBlue
                        )
                    }
                }

                // Contract Telemetry Strip (OI, Chg OI, Vol, IV, Spread, Greeks)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    signal.openInterest?.let { MiniTelemetryChip("OI ${fmtCompact(it)}", ext.optionsPurple) }
                    signal.changeInOi?.let { MiniTelemetryChip("ChgOI ${fmtSigned(it)}", if (it >= 0) ext.buy else ext.sell) }
                    signal.volume?.let { MiniTelemetryChip("Vol ${fmtCompact(it)}", ext.electricBlue) }
                    signal.impliedVolatility?.let { MiniTelemetryChip("IV ${String.format(Locale.US, "%.1f", it)}%", ext.optionsPurple) }
                    signal.bidAskSpreadPct?.let { MiniTelemetryChip("Spread ${fmt2(it)}%", ext.cyan) }
                    signal.greeksSnapshot?.delta?.let { MiniTelemetryChip("Δ ${fmt2(it)}", ext.optionsPurple) }
                    signal.greeksSnapshot?.theta?.let { MiniTelemetryChip("Θ ${fmt2(it)}", ext.warning) }
                }
            } else {
                // Explicit NO TRADE State
                Surface(
                    color = ext.holdContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                        .testTag("fno_no_trade_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = "No Trade Protection",
                            tint = ext.electricBlue,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "NO TRADE — CAPITAL PRESERVATION ACTIVE",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = ext.electricBlue
                            )
                            Text(
                                text = signal.detailedReasoning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Detailed Entry Reasoning (when actionable)
            if (signal.action.isActionable) {
                Surface(
                    color = ext.elevatedSurface.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = signal.detailedReasoning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(11.dp)
                    )
                }
            }

            // 7-Pillar Confirmation Matrix Toggle
            val passedCount = signal.confirmationPillars.count { it.passed }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showSevenPillars = !showSevenPillars }
                    .padding(vertical = 4.dp, horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "7-PILLAR CONFIRMATION MATRIX ($passedCount/7 PASSED)",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (passedCount == 7) ext.buy else ext.optionsPurple
                )
                Icon(
                    imageVector = if (showSevenPillars) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = "Toggle confirmation pillars",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = showSevenPillars) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("fno_seven_pillars_list")
                ) {
                    signal.confirmationPillars.forEach { pillar ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = (if (pillar.passed) ext.buyContainer else ext.elevatedSurface).copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (pillar.passed) Icons.Default.CheckCircle else Icons.Default.Warning,
                                contentDescription = pillar.name,
                                tint = if (pillar.passed) ext.buy else ext.warning,
                                modifier = Modifier.size(16.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pillar.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (pillar.passed) ext.buy else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = pillar.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Data Source & IST Timestamp Provenance Strip
            DataSourceTimestampStrip(
                sourceLabel = dataSourceLabel,
                timestampIst = signal.generatedAtIst,
                statusColor = if (signal.feedConnected) ext.buy else ext.warning,
                isLive = signal.feedConnected
            )

            HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.55f))

            // Functional Manual Action Buttons (Zero Auto-Execution)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!signal.feedConnected) {
                    Button(
                        onClick = onReconnectFeed,
                        colors = ButtonDefaults.buttonColors(containerColor = ext.electricBlue, contentColor = PureWhite),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("fno_reconnect_feed_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reconnect Feed")
                    }
                } else if (signal.action.isActionable) {
                    Button(
                        onClick = { onSaveSignalToHistory(signal) },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = PureWhite),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("fno_save_signal_button")
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save to History")
                    }
                }

                OutlinedButton(
                    onClick = { onOpenOptionChain(signal.underlyingSymbol.takeIf { it != "F&O UNIVERSE" } ?: "NIFTY50") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("fno_open_chain_button")
                ) {
                    Icon(Icons.Default.CandlestickChart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Option Chain")
                }

                OutlinedButton(
                    onClick = onAskAiAssistant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("fno_ask_ai_button")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = "Ask AI Assistant", tint = ext.optionsPurple, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun SignalPriceTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    Column(
        modifier = modifier
            .background(ext.elevatedSurface.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
            .border(1.dp, valueColor.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = SignaloraMonoMedium,
            color = valueColor,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
private fun MiniTelemetryChip(label: String, accent: Color) {
    Surface(
        color = accent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = label,
            style = SignaloraMonoSmall,
            color = accent,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)

private fun fmtCompact(v: Long?): String = when {
    v == null -> "-"
    kotlin.math.abs(v) >= 100_000L -> String.format(Locale.US, "%.1fL", v / 100_000.0)
    kotlin.math.abs(v) >= 1_000L -> String.format(Locale.US, "%.1fK", v / 1_000.0)
    else -> "$v"
}

private fun fmtSigned(v: Long?): String = when {
    v == null -> "-"
    v > 0L -> "+${fmtCompact(v)}"
    else -> fmtCompact(v)
}
