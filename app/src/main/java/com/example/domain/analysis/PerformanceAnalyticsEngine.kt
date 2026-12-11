package com.example.domain.analysis

import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.domain.model.TrackingMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class PerformanceReport(
    val trackingMode: TrackingMode?,
    val totalSignals: Int,
    val activeSignals: Int,
    val targetAchievedCount: Int,
    val stopLossHitCount: Int,
    val exitOrExpiredCount: Int,
    val winRatePercent: Double,
    val targetHitPercent: Double,
    val stopLossPercent: Double,
    val averageRiskReward: Double,
    val netAveragePnlPercent: Double,
    val averageTrackedMovePercent: Double,
    val maxDrawdownPercent: Double,
    val transactionAndSlippageAssumptionPct: Double,
    val breakdownBySegment: Map<String, Int>,
    val breakdownByIndexOrSymbol: Map<String, Int>,
    val breakdownByTimeframe: Map<String, Int>,
    val breakdownByMonthIst: Map<String, Int>
)

/**
 * Computes transparent performance reports from immutable signal records.
 * Clearly distinguishes Live, Paper-Tracked, and Backtested signals and deducts
 * brokerage/STT/slippage assumptions. Never fabricates win rates or profits.
 */
object PerformanceAnalyticsEngine {

    const val DEFAULT_COST_AND_SLIPPAGE_PCT = 0.13 // ~0.08% STT/brokerage/taxes + 0.05% slippage

    fun computeReport(
        records: List<SignalRecordDoc>,
        filterMode: TrackingMode? = null,
        costAndSlippagePct: Double = DEFAULT_COST_AND_SLIPPAGE_PCT
    ): PerformanceReport {
        val scoped = if (filterMode != null) {
            records.filter { it.trackingModeEnum() == filterMode }
        } else {
            records
        }

        val active = scoped.count { it.statusEnum() == SignalStatus.ACTIVE }
        val wins = scoped.filter { it.statusEnum().isSuccessOutcome() }
        val losses = scoped.filter { it.statusEnum() == SignalStatus.STOP_LOSS_HIT }
        val others = scoped.count {
            it.statusEnum() in setOf(
                SignalStatus.EXIT_ALERT,
                SignalStatus.EXPIRED,
                SignalStatus.INVALIDATED,
                SignalStatus.CANCELLED
            )
        }

        val closedCount = wins.size + losses.size
        val winRate = if (closedCount > 0) (wins.size.toDouble() / closedCount) * 100.0 else 0.0
        val targetHitPct = if (scoped.isNotEmpty()) (wins.size.toDouble() / scoped.size) * 100.0 else 0.0
        val slPct = if (scoped.isNotEmpty()) (losses.size.toDouble() / scoped.size) * 100.0 else 0.0
        val avgRr = if (scoped.isNotEmpty()) scoped.map { it.riskReward }.average() else 0.0

        val pnlList = mutableListOf<Double>()
        val trackedMoveList = mutableListOf<Double>()
        var equity = 100.0
        var peak = 100.0
        var maxDd = 0.0

        for (rec in scoped) {
            val midEntry = ((rec.entryLow + rec.entryHigh) / 2.0).coerceAtLeast(0.05)
            val outcomePrice = rec.outcomePrice
            val grossReturnPct = when {
                outcomePrice != null && outcomePrice > 0.0 -> {
                    val rawMove = abs(outcomePrice - midEntry) / midEntry * 100.0
                    trackedMoveList.add(rawMove)
                    if (rec.statusEnum().isSuccessOutcome()) rawMove else -rawMove
                }
                rec.statusEnum() == SignalStatus.TARGET_3_HIT -> {
                    val m = abs(rec.target3 - midEntry) / midEntry * 100.0
                    trackedMoveList.add(m); m
                }
                rec.statusEnum() == SignalStatus.TARGET_2_HIT -> {
                    val m = abs(rec.target2 - midEntry) / midEntry * 100.0
                    trackedMoveList.add(m); m
                }
                rec.statusEnum() == SignalStatus.TARGET_1_HIT || rec.statusEnum() == SignalStatus.TARGET_ACHIEVED -> {
                    val m = abs(rec.target1 - midEntry) / midEntry * 100.0
                    trackedMoveList.add(m); m
                }
                rec.statusEnum() == SignalStatus.STOP_LOSS_HIT -> {
                    val m = abs(midEntry - rec.stopLoss) / midEntry * 100.0
                    trackedMoveList.add(m); -m
                }
                else -> continue
            }
            val netReturnPct = grossReturnPct - costAndSlippagePct
            pnlList.add(netReturnPct)
            equity *= (1.0 + netReturnPct / 100.0)
            peak = max(peak, equity)
            val dd = if (peak > 0) ((peak - equity) / peak) * 100.0 else 0.0
            maxDd = max(maxDd, dd)
        }

        val avgPnl = if (pnlList.isNotEmpty()) pnlList.average() else 0.0
        val avgMove = if (trackedMoveList.isNotEmpty()) trackedMoveList.average() else 0.0

        val monthlyBreakdown = scoped.groupingBy { rec ->
            // Format "dd MMM yyyy, HH:mm IST" -> "MMM yyyy"
            val parts = rec.generatedAtIst.trim().split(" ")
            if (parts.size >= 3) "${parts[1]} ${parts[2].trimEnd(',')}" else "Unknown"
        }.eachCount()

        return PerformanceReport(
            trackingMode = filterMode,
            totalSignals = scoped.size,
            activeSignals = active,
            targetAchievedCount = wins.size,
            stopLossHitCount = losses.size,
            exitOrExpiredCount = others,
            winRatePercent = round2(winRate),
            targetHitPercent = round2(targetHitPct),
            stopLossPercent = round2(slPct),
            averageRiskReward = round2(avgRr),
            netAveragePnlPercent = round2(avgPnl),
            averageTrackedMovePercent = round2(avgMove),
            maxDrawdownPercent = round2(maxDd),
            transactionAndSlippageAssumptionPct = costAndSlippagePct,
            breakdownBySegment = scoped.groupingBy { it.segment }.eachCount(),
            breakdownByIndexOrSymbol = scoped.groupingBy { it.symbol }.eachCount(),
            breakdownByTimeframe = scoped.groupingBy { it.timeframe }.eachCount(),
            breakdownByMonthIst = monthlyBreakdown
        )
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
