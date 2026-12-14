package com.example.data.firebase

import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.domain.model.TradingSignal
import kotlinx.coroutines.flow.Flow
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Honest Signal Performance Analytics computed strictly from recorded immutable outcomes.
 * Never fabricates historical win rates or mutates past signal entries.
 */
data class RecordedSignalPerformanceSummary(
    val totalSignals: Int = 0,
    val closedSignals: Int = 0,
    val activeSignals: Int = 0,
    val winningSignals: Int = 0,
    val losingSignals: Int = 0,
    val winPercentage: Double = 0.0,
    val averageRiskReward: Double = 0.0,
    val maxDrawdownR: Double = 0.0,
    val targetAchievementPct: Double = 0.0,
    val stopLossAchievementPct: Double = 0.0,
    val hasRecordedOutcomes: Boolean = false
)

/**
 * Signal History & Outcome Analytics Repository.
 *
 * Wraps [SignaloraRepository] for Firestore persistence while enforcing immutability of
 * historical entry/SL/target levels and computing real outcome analytics exclusively from
 * recorded signal history.
 */
class SignalHistoryRepository(
    private val firestoreRepository: SignaloraRepository
) {
    fun observeHistory(userId: String): Flow<List<SignalRecordDoc>> =
        firestoreRepository.observeSignalRecords(userId)

    suspend fun recordImmutableSignal(
        userId: String,
        signal: TradingSignal,
        aiInterpretation: String? = null,
        plannedRiskPct: Double? = null,
        validationSummary: String? = null
    ): Result<String> = firestoreRepository.saveGeneratedSignal(
        userId = userId,
        signal = signal,
        aiInterpretation = aiInterpretation,
        plannedRiskPct = plannedRiskPct,
        validationSummary = validationSummary
    )

    companion object {
        /**
         * Computes transparent, verifiable outcome analytics strictly from recorded [SignalRecordDoc] entries.
         * Never invents backfilled win rates when no closed outcomes exist.
         */
        fun computePerformanceSummary(records: List<SignalRecordDoc>): RecordedSignalPerformanceSummary {
            if (records.isEmpty()) {
                return RecordedSignalPerformanceSummary(hasRecordedOutcomes = false)
            }
            val active = records.count { it.status == SignalStatus.ACTIVE.name }
            val winningStatuses = setOf(
                SignalStatus.TARGET_1_HIT.name,
                SignalStatus.TARGET_2_HIT.name,
                SignalStatus.TARGET_3_HIT.name,
                SignalStatus.TARGET_ACHIEVED.name
            )
            val losingStatuses = setOf(SignalStatus.STOP_LOSS_HIT.name)

            val wins = records.count { it.status in winningStatuses }
            val losses = records.count { it.status in losingStatuses }
            val closed = wins + losses

            val winPct = if (closed > 0) ((wins.toDouble() / closed.toDouble()) * 1000.0).roundToInt() / 10.0 else 0.0
            val avgRr = if (records.isNotEmpty()) {
                (records.map { it.riskReward }.average() * 100.0).roundToInt() / 100.0
            } else 0.0

            val targetPct = if (closed > 0) ((wins.toDouble() / closed.toDouble()) * 1000.0).roundToInt() / 10.0 else 0.0
            val slPct = if (closed > 0) ((losses.toDouble() / closed.toDouble()) * 1000.0).roundToInt() / 10.0 else 0.0

            // Equity-curve R-multiple drawdown strictly from chronological closed outcomes
            val chronological = records.sortedBy { it.createdAt?.seconds ?: 0L }
            var equityR = 0.0
            var peakR = 0.0
            var maxDdR = 0.0
            for (rec in chronological) {
                when (rec.status) {
                    in winningStatuses -> equityR += rec.riskReward.coerceAtLeast(1.0)
                    in losingStatuses -> equityR -= 1.0
                    else -> continue
                }
                if (equityR > peakR) peakR = equityR
                maxDdR = max(maxDdR, peakR - equityR)
            }

            return RecordedSignalPerformanceSummary(
                totalSignals = records.size,
                closedSignals = closed,
                activeSignals = active,
                winningSignals = wins,
                losingSignals = losses,
                winPercentage = winPct,
                averageRiskReward = avgRr,
                maxDrawdownR = (maxDdR * 100.0).roundToInt() / 100.0,
                targetAchievementPct = targetPct,
                stopLossAchievementPct = slPct,
                hasRecordedOutcomes = closed > 0
            )
        }
    }
}
