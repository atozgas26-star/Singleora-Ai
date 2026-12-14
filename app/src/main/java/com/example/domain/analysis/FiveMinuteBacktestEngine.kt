package com.example.domain.analysis

import com.example.domain.model.DataQualityStatus
import com.example.domain.model.Instrument
import com.example.domain.model.OhlcCandle
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class BacktestConfig(
    val brokerageAndTaxesPct: Double = 0.05,
    val slippagePct: Double = 0.05,
    val maxHoldBars: Int = 12,
    val engineConfig: FiveMinuteEngineConfig = FiveMinuteEngineConfig(
        signalCooldownMinutes = 5,
        minConfidenceScore = 60,
        maxActiveSignals = 50
    )
)

data class BacktestTradeRecord(
    val signalCandleTs: Long,
    val entryCandleTs: Long,
    val exitCandleTs: Long,
    val action: FiveMinuteSignalAction,
    val entryPrice: Double,
    val exitPrice: Double,
    val stopLoss: Double,
    val target1: Double,
    val exitReason: String,
    val netReturnPct: Double,
    val realizedR: Double,
    val monthKey: String
)

data class MonthlyBacktestStat(
    val monthKey: String,
    val trades: Int,
    val wins: Int,
    val winRatePct: Double,
    val netReturnPct: Double
)

data class FiveMinuteBacktestReport(
    val symbol: String,
    val sampleSizeCandles: Int,
    val totalTrades: Int,
    val wins: Int,
    val losses: Int,
    val winRatePct: Double,
    val averageRiskReward: Double,
    val maxDrawdownPct: Double,
    val profitFactor: Double,
    val totalNetReturnPct: Double,
    val monthlyStats: List<MonthlyBacktestStat>,
    val trades: List<BacktestTradeRecord>,
    val disclaimer: String = "HISTORICAL SIMULATION ONLY: Past backtest performance using historical candles does NOT predict or guarantee future market returns. Zero look-ahead bias enforced (signal at bar i enters at bar i+1 open)."
)

/**
 * Zero-Look-Ahead Historical 5-Minute Backtesting Engine.
 *
 * Strictly evaluates candle `i` using ONLY `candles[0..i]`. If BUY/SELL is triggered on completed
 * bar `i`, simulated execution occurs on bar `i + 1` open adjusted for configurable slippage and
 * brokerage/transaction costs.
 */
object FiveMinuteBacktestEngine {

    fun runBacktest(
        instrument: Instrument,
        historicalCandles: List<OhlcCandle>,
        config: BacktestConfig = BacktestConfig()
    ): FiveMinuteBacktestReport {
        val fiveMin = FiveMinuteCandleBuilder.buildFromCandles(historicalCandles).completedCandles
        if (fiveMin.size < FiveMinuteSignalEngine.MIN_REQUIRED_CANDLES + 2) {
            return FiveMinuteBacktestReport(
                symbol = instrument.symbol,
                sampleSizeCandles = fiveMin.size,
                totalTrades = 0,
                wins = 0,
                losses = 0,
                winRatePct = 0.0,
                averageRiskReward = 0.0,
                maxDrawdownPct = 0.0,
                profitFactor = 0.0,
                totalNetReturnPct = 0.0,
                monthlyStats = emptyList(),
                trades = emptyList()
            )
        }

        val trades = mutableListOf<BacktestTradeRecord>()
        val emittedKeys = HashSet<String>()
        var i = FiveMinuteSignalEngine.MIN_REQUIRED_CANDLES

        while (i < fiveMin.size - 1) {
            // Strict slice 0..i — zero look-ahead bias!
            val historySlice = fiveMin.subList(0, i + 1)
            val signal = FiveMinuteSignalEngine.evaluateCompletedCandles(
                instrument = instrument,
                completedCandles = historySlice,
                dataQualityStatus = DataQualityStatus.HISTORICAL,
                dataSource = "Historical 5m Backtest",
                timeframe = Timeframe.M5,
                config = config.engineConfig,
                existingDeduplicationKeys = emittedKeys,
                nowEpochMs = historySlice.last().timestampEpochSec * 1000L
            )

            if (signal.action == FiveMinuteSignalAction.WAIT || signal.stopLoss == null || signal.target1 == null) {
                i++
                continue
            }

            emittedKeys += signal.deduplicationKey
            val isLong = signal.action == FiveMinuteSignalAction.BUY || signal.action == FiveMinuteSignalAction.STRONG_BUY
            val entryBar = fiveMin[i + 1]
            val slipFactor = config.slippagePct / 100.0
            val entryPrice = if (isLong) entryBar.open * (1.0 + slipFactor) else entryBar.open * (1.0 - slipFactor)
            val slDist = abs((signal.entryPrice ?: entryPrice) - signal.stopLoss).coerceAtLeast(entryPrice * 0.0025)
            val stopLoss = if (isLong) entryPrice - slDist else entryPrice + slDist
            val target1 = if (isLong) entryPrice + slDist * 1.5 else entryPrice - slDist * 1.5

            var exitIdx = minOf(i + config.maxHoldBars, fiveMin.lastIndex)
            var exitPrice = fiveMin[exitIdx].close
            var exitReason = "Time Exit"

            for (j in (i + 1)..exitIdx) {
                val bar = fiveMin[j]
                if (isLong) {
                    if (bar.low <= stopLoss) {
                        exitIdx = j
                        exitPrice = stopLoss * (1.0 - slipFactor)
                        exitReason = "Stop Loss Hit"
                        break
                    }
                    if (bar.high >= target1) {
                        exitIdx = j
                        exitPrice = target1 * (1.0 - slipFactor)
                        exitReason = "Target 1 Hit"
                        break
                    }
                } else {
                    if (bar.high >= stopLoss) {
                        exitIdx = j
                        exitPrice = stopLoss * (1.0 + slipFactor)
                        exitReason = "Stop Loss Hit"
                        break
                    }
                    if (bar.low <= target1) {
                        exitIdx = j
                        exitPrice = target1 * (1.0 + slipFactor)
                        exitReason = "Target 1 Hit"
                        break
                    }
                }
            }

            val grossReturnPct = if (isLong) {
                ((exitPrice - entryPrice) / entryPrice) * 100.0
            } else {
                ((entryPrice - exitPrice) / entryPrice) * 100.0
            }
            val netReturnPct = round2(grossReturnPct - config.brokerageAndTaxesPct)
            val realizedR = round2(
                if (isLong) (exitPrice - entryPrice) / slDist else (entryPrice - exitPrice) / slDist
            )
            val monthKey = IndianMarketClock.formatIstDateKey(entryBar.timestampEpochSec * 1000L).take(7)

            trades += BacktestTradeRecord(
                signalCandleTs = fiveMin[i].timestampEpochSec,
                entryCandleTs = entryBar.timestampEpochSec,
                exitCandleTs = fiveMin[exitIdx].timestampEpochSec,
                action = signal.action,
                entryPrice = round2(entryPrice),
                exitPrice = round2(exitPrice),
                stopLoss = round2(stopLoss),
                target1 = round2(target1),
                exitReason = exitReason,
                netReturnPct = netReturnPct,
                realizedR = realizedR,
                monthKey = monthKey
            )

            // Resume scanning after trade exit to avoid overlapping positions
            i = exitIdx + 1
        }

        val total = trades.size
        val wins = trades.count { it.netReturnPct > 0.0 }
        val losses = total - wins
        val winRate = if (total > 0) round2((wins.toDouble() / total.toDouble()) * 100.0) else 0.0
        val grossProfit = trades.filter { it.netReturnPct > 0.0 }.sumOf { it.netReturnPct }
        val grossLoss = abs(trades.filter { it.netReturnPct < 0.0 }.sumOf { it.netReturnPct })
        val profitFactor = when {
            grossLoss > 0.0 -> round2(grossProfit / grossLoss)
            grossProfit > 0.0 -> 99.0
            else -> 0.0
        }
        val avgWin = trades.filter { it.realizedR > 0.0 }.map { it.realizedR }.average().takeIf { !it.isNaN() } ?: 0.0
        val avgLoss = abs(trades.filter { it.realizedR < 0.0 }.map { it.realizedR }.average().takeIf { !it.isNaN() } ?: 1.0)
        val avgRr = if (avgLoss > 0.0) round2(avgWin / avgLoss) else round2(avgWin)

        var equity = 100.0
        var peak = 100.0
        var maxDd = 0.0
        for (t in trades) {
            equity *= (1.0 + t.netReturnPct / 100.0)
            peak = max(peak, equity)
            val dd = if (peak > 0.0) ((peak - equity) / peak) * 100.0 else 0.0
            maxDd = max(maxDd, dd)
        }

        val monthlyStats = trades.groupBy { it.monthKey }.toSortedMap().map { (month, list) ->
            val mWins = list.count { it.netReturnPct > 0.0 }
            MonthlyBacktestStat(
                monthKey = month,
                trades = list.size,
                wins = mWins,
                winRatePct = round2((mWins.toDouble() / list.size.toDouble()) * 100.0),
                netReturnPct = round2(list.sumOf { it.netReturnPct })
            )
        }

        return FiveMinuteBacktestReport(
            symbol = instrument.symbol,
            sampleSizeCandles = fiveMin.size,
            totalTrades = total,
            wins = wins,
            losses = losses,
            winRatePct = winRate,
            averageRiskReward = avgRr,
            maxDrawdownPct = round2(maxDd),
            profitFactor = profitFactor,
            totalNetReturnPct = round2(trades.sumOf { it.netReturnPct }),
            monthlyStats = monthlyStats,
            trades = trades
        )
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
