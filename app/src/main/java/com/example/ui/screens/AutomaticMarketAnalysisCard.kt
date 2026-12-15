package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.analysis.AutomaticMarketAnalysisReport
import com.example.domain.analysis.FieldAvailabilityStatus
import com.example.domain.analysis.FiveMinuteSignalAction
import com.example.domain.model.DataQualityStatus
import com.example.domain.model.Timeframe
import com.example.ui.components.TerminalGlassCard
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SignaloraMonoLarge
import com.example.ui.theme.SignaloraMonoMedium
import com.example.ui.theme.SignaloraMonoSmall
import java.util.Locale

@Composable
fun AutomaticMarketAnalysisDashboardCard(
    report: AutomaticMarketAnalysisReport,
    countdownSec: Long,
    onSelectTimeframe: (Timeframe) -> Unit,
    onRunScanNow: () -> Unit,
    onOpenDataImport: () -> Unit,
    onOpenSymbol: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    var showAvailabilityMatrix by remember { mutableStateOf(false) }

    val opp = report.bestOpportunity
    val actionAccent = when (opp.action) {
        FiveMinuteSignalAction.BUY, FiveMinuteSignalAction.STRONG_BUY -> ext.buy
        FiveMinuteSignalAction.SELL, FiveMinuteSignalAction.STRONG_SELL -> ext.sell
        FiveMinuteSignalAction.WAIT -> ext.warning
    }
    val qualityBadgeColor = when (opp.dataQualityStatus) {
        DataQualityStatus.REAL_TIME_VERIFIED -> ext.buy
        DataQualityStatus.DELAYED -> ext.warning
        DataQualityStatus.MANUAL_INPUT, DataQualityStatus.HISTORICAL -> ext.electricBlue
        else -> ext.sell
    }
    val qualityBadgeText = when (opp.dataQualityStatus) {
        DataQualityStatus.REAL_TIME_VERIFIED -> "LIVE VERIFIED"
        DataQualityStatus.DELAYED -> "DELAYED (NOT LIVE)"
        DataQualityStatus.MANUAL_INPUT -> "MANUAL INPUT (FREE MODE)"
        DataQualityStatus.HISTORICAL -> "HISTORICAL CSV (FREE MODE)"
        DataQualityStatus.STALE -> "STALE DATA BLOCKED"
        DataQualityStatus.INVALID -> "INVALID DATA REJECTED"
        DataQualityStatus.UNAVAILABLE -> "LIVE DATA NOT CONNECTED"
    }

    val mins = (countdownSec / 60L).coerceAtLeast(0L)
    val secs = (countdownSec % 60L).coerceAtLeast(0L)
    val countdownLabel = String.format(Locale.US, "%02d:%02d", mins, secs)

    TerminalGlassCard(
        accentColor = actionAccent,
        cornerRadius = 20.dp,
        contentPadding = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("automatic_market_analysis_card")
    ) {
        // Institutional Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(ext.heroGradientStart, actionAccent.copy(alpha = if (ext.isDark) 0.38f else 0.85f))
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
                        text = "BEST SINGLE OPPORTUNITY • ${report.activeTimeframe.label.uppercase(Locale.US)} AUTO ENGINE",
                        style = MaterialTheme.typography.labelMedium,
                        color = PureWhite,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = "Auto-refresh timer",
                            tint = PureWhite.copy(alpha = 0.85f),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${report.operatingModeLabel} • Next ${report.autoRefreshIntervalMinutes}m auto-scan in $countdownLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = PureWhite.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = onRunScanNow,
                    shape = RoundedCornerShape(8.dp),
                    color = PureWhite.copy(alpha = 0.16f),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("auto_analysis_scan_now_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Run analysis now",
                            tint = PureWhite,
                            modifier = Modifier.size(14.dp)
                        )
                        Text("Scan", style = MaterialTheme.typography.labelSmall, color = PureWhite, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Persisted Timeframe Selector (Default 5m, preserved after restart)
            val analysisTimeframes = listOf(
                Timeframe.M1,
                Timeframe.M5,
                Timeframe.M15,
                Timeframe.H1,
                Timeframe.DAILY
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "ANALYSIS TIMEFRAME (SAVED ACROSS RESTARTS • DEFAULT 5M)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Bold
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(analysisTimeframes, key = { it.name }) { tf ->
                        val selected = report.activeTimeframe == tf
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectTimeframe(tf) },
                            label = {
                                Text(
                                    text = tf.label,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ext.electricBlue,
                                selectedLabelColor = PureWhite
                            ),
                            modifier = Modifier.testTag("auto_tf_chip_${tf.name.lowercase(Locale.US)}")
                        )
                    }
                }
            }

            // Data Integrity Status Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = qualityBadgeColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .border(1.dp, qualityBadgeColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .testTag("auto_analysis_data_status_badge")
                ) {
                    Text(
                        text = qualityBadgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = qualityBadgeColor,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "Evaluated: ${report.evaluatedAtIst}",
                    style = SignaloraMonoSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Best Single Opportunity Headline & Action Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = opp.displayHeadline(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${opp.instrumentName} • ${opp.exchangeLabel} • ${opp.segmentLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = actionAccent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .border(1.dp, actionAccent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                        .testTag("auto_best_opportunity_action_pill")
                ) {
                    Text(
                        text = opp.action.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = actionAccent,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            if (opp.isActionable) {
                // Entry / Stop Loss / Target / R:R Grid
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutoMetricTile("ENTRY", opp.entryPrice?.let { "₹${fmt2(it)}" } ?: "—", ext.electricBlue, Modifier.weight(1f))
                    AutoMetricTile("STOP LOSS", opp.stopLoss?.let { "₹${fmt2(it)}" } ?: "—", ext.sell, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutoMetricTile("TARGET 1", opp.target1?.let { "₹${fmt2(it)}" } ?: "—", ext.buy, Modifier.weight(1f))
                    AutoMetricTile("TARGET 2", opp.target2?.let { "₹${fmt2(it)}" } ?: "—", ext.buy, Modifier.weight(1f))
                    AutoMetricTile("RISK / REWARD", opp.riskRewardRatio?.let { "1 : ${fmt2(it)}" } ?: "—", ext.optionsPurple, Modifier.weight(1f))
                }

                // Confidence Meter
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "RULE CONFIRMATION CONFIDENCE (SIGNALS ONLY)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${opp.confidenceScore}/100",
                            style = SignaloraMonoMedium,
                            color = actionAccent,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (opp.confidenceScore / 100f).coerceIn(0f, 1f) },
                        color = actionAccent,
                        trackColor = ext.elevatedSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }

                // Signal Metadata & Option Chain Summary (if verified)
                Surface(
                    color = ext.elevatedSurface.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Signal Time: ${opp.signalTimestampIst} • Candle: ${opp.candleTimestampIst}",
                            style = SignaloraMonoSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Source: ${opp.dataSource}",
                            style = SignaloraMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = opp.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        opp.optionChainSummary?.let { oc ->
                            HorizontalDivider(color = ext.cardBorder, modifier = Modifier.padding(vertical = 2.dp))
                            Text(
                                text = "Option Chain (${oc.expiryDateIst}): PCR ${oc.pcr?.let { fmt2(it) } ?: "N/A"} • MaxPain ${oc.maxPainStrike?.toInt() ?: "N/A"} • ${oc.oiBiasLabel}",
                                style = SignaloraMonoSmall,
                                color = ext.optionsPurple
                            )
                        }
                    }
                }
            } else {
                // Honest WAIT / Missing Data Safety Box
                Surface(
                    color = actionAccent.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, actionAccent.copy(alpha = 0.38f), RoundedCornerShape(12.dp))
                        .testTag("auto_best_opportunity_wait_panel")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "WAIT — DATA INTEGRITY GATE ACTIVE",
                            style = MaterialTheme.typography.labelMedium,
                            color = actionAccent,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = opp.waitReason ?: opp.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Source: ${opp.dataSource} • Timestamp: ${opp.signalTimestampIst}",
                            style = SignaloraMonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Instrument Coverage Strip (NIFTY 50, BANK NIFTY, NSE Equities, Options CE/PE)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CoverageMiniChip("NIFTY 50", if (report.coverage.nifty50Verified) "VERIFIED" else "NO DATA", report.coverage.nifty50Verified, Modifier.weight(1f))
                CoverageMiniChip("BANKNIFTY", if (report.coverage.bankNiftyVerified) "VERIFIED" else "NO DATA", report.coverage.bankNiftyVerified, Modifier.weight(1f))
                CoverageMiniChip("NSE STOCKS", "${report.coverage.nseEquitiesVerifiedCount}/${report.coverage.nseEquitiesTotalCount}", report.coverage.nseEquitiesVerifiedCount > 0, Modifier.weight(1f))
                CoverageMiniChip("OPTIONS", "${report.coverage.optionChainsVerifiedCount} CHAIN", report.coverage.optionChainsVerifiedCount > 0, Modifier.weight(1f))
            }

            // Expandable Indicator & Market-Data Availability Matrix
            AnimatedVisibility(visible = showAvailabilityMatrix) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = ext.cardBorder)
                    Text(
                        text = "INDICATOR AVAILABILITY & VALUES (NEVER FABRICATED)",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.electricBlue,
                        fontWeight = FontWeight.ExtraBold
                    )
                    report.indicatorAvailability.forEach { ind ->
                        val chipColor = availabilityColor(ind.availability, ext.buy, ext.warning, ext.electricBlue, ext.sell)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ext.elevatedSurface.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ind.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text(ind.detailNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = ind.valueSummary,
                                    style = SignaloraMonoSmall,
                                    color = if (ind.availability == FieldAvailabilityStatus.UNAVAILABLE) ext.sell else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = ind.availability.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = chipColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = ext.cardBorder)
                    Text(
                        text = "MARKET-DATA FIELD STATUS",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.optionsPurple,
                        fontWeight = FontWeight.ExtraBold
                    )
                    report.marketDataAvailability.forEach { field ->
                        val chipColor = availabilityColor(field.availability, ext.buy, ext.warning, ext.electricBlue, ext.sell)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(field.fieldName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text(field.sourceDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = field.availability.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = chipColor,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Action Buttons Row (48dp minimum touch targets)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showAvailabilityMatrix = !showAvailabilityMatrix },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.electricBlue, contentColor = PureWhite),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("auto_analysis_toggle_matrix_btn")
                ) {
                    Icon(
                        imageVector = if (showAvailabilityMatrix) Icons.Default.ExpandLess else Icons.Default.Analytics,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (showAvailabilityMatrix) "HIDE INDICATORS" else "INDICATORS & DATA STATUS",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (opp.isActionable && opp.symbol != "WAIT") {
                    OutlinedButton(
                        onClick = { onOpenSymbol(opp.symbol) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Inspect")
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenDataImport,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("auto_analysis_import_data_btn")
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import CSV")
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    Column(
        modifier = modifier
            .background(ext.elevatedSurface.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
            .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = SignaloraMonoLarge, color = accent, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CoverageMiniChip(
    title: String,
    status: String,
    verified: Boolean,
    modifier: Modifier = Modifier
) {
    val ext = LocalSignaloraColors.current
    val fg = if (verified) ext.buy else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .background(if (verified) ext.buyContainer.copy(alpha = 0.5f) else ext.elevatedSurface.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
            .border(1.dp, if (verified) ext.buy.copy(alpha = 0.35f) else ext.cardBorder, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(status, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun availabilityColor(
    status: FieldAvailabilityStatus,
    liveColor: Color,
    delayedColor: Color,
    importedColor: Color,
    unavailableColor: Color
): Color = when (status) {
    FieldAvailabilityStatus.LIVE_VERIFIED -> liveColor
    FieldAvailabilityStatus.DELAYED -> delayedColor
    FieldAvailabilityStatus.IMPORTED_VERIFIED -> importedColor
    FieldAvailabilityStatus.UNAVAILABLE -> unavailableColor
}

private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
