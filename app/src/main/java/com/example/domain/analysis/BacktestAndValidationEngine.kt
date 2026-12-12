package com.example.domain.analysis

import com.example.domain.model.MarketQuote
import com.example.domain.model.Timeframe
import com.example.domain.model.WalkForwardBacktestReport
import com.example.domain.time.IndianMarketClock
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Deterministic Historical Candle Walk-Forward & Out-of-Sample Validation Engine.
 * Clearly isolated from live signals, paper trades, and manual actual trades.
 * Never fabricates results when historical candle count is < 40 bars.
 */
object BacktestAndValidationEngine {

    const val MIN_CANDLES_FOR_WALK_FORWARD = 40

    fun runWalkForwardBacktest(
        quote: MarketQuote,
        timeframe: Timeframe = Timeframe.DAILY,
        costAndSlippageRoundTripPct: Double = 0.25,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): WalkForwardBacktestReport {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val candles = quote.candles
        if (candles.size < MIN_CANDLES_FOR_WALK_FORWARD) {
            return WalkForwardBacktestReport(
                symbol = quote.instrument.symbol,
                segmentLabel = quote.instrument.segment.displayName,
                timeframeLabel = timeframe.label,
                candleCountAnalyzed = candles.size,
                totalSignalsTested = 0,
                inSampleCount = 0,
                outOfSampleCount = 0,
                wins = 0,
                losses = 0,
                winRatePct = 0.0,
                expectancyR = 0.0,
                profitFactor = 0.0,
                maxDrawdownPct = 0.0,
                maxConsecutiveLosses = 0,
                avgRiskReward = 0.0,
                totalNetReturnPct = 0.0,
                costsAndSlippageAssumedPct = costAndSlippageRoundTripPct,
                methodologySummary = "Insufficient verified historical candles (${candles.size}/$MIN_CANDLES_FOR_WALK_FORWARD required) for walk-forward split.",
                isInsufficientHistory = true,
                evaluatedAtIst = nowIst
            )
        }

        val splitIndex = (candles.size * 0.60).roundToInt().coerceIn(20, candles.size - 10)
        var inSampleTrades = 0
        var outSampleTrades = 0
        var wins = 0
        var losses = 0
        var grossProfitPct = 0.0
        var grossLossPct = 0.0
        var sumRMultiple = 0.0
        var sumPlannedRr = 0.0
        var equityCurve = 100.0
        var peakEquity = 100.0
        var maxDrawdownPct = 0.0
        var currentLossStreak = 0
        var maxLossStreak = 0

        var sumMfePct = 0.0
        var sumMaePct = 0.0
        var sumHoldBars = 0

        var idx = 20
        while (idx < candles.size - 3) {
            val window = candles.subList(0, idx + 1)
            val ind = TechnicalIndicatorEngine.analyzeAll(window)
            val entry = candles[idx].close
            if (entry <= 0.0 || ind.atr14 <= 0.0) {
                idx++
                continue
            }

            val bullishSetup = ind.supertrendBullish && entry > ind.ema20 && ind.rsi14 in 52.0..70.0 && ind.macdHistogram > 0
            val bearishSetup = !ind.supertrendBullish && entry < ind.ema20 && ind.rsi14 in 30.0..48.0 && ind.macdHistogram < 0

            if (!bullishSetup && !bearishSetup) {
                idx++
                continue
            }

            val isLong = bullishSetup
            val slDist = max(entry * 0.005, ind.atr14 * 1.4)
            val sl = if (isLong) entry - slDist else entry + slDist
            val target = if (isLong) entry + (slDist * 1.8) else entry - (slDist * 1.8)
            val plannedRr = abs(target - entry) / slDist
            sumPlannedRr += plannedRr

            var exitPx = candles[minOf(candles.lastIndex, idx + 5)].close
            var resolvedAt = minOf(candles.lastIndex, idx + 5)
            var tradeMfePct = 0.0
            var tradeMaePct = 0.0

            // Forward bar-by-bar evaluation (conservative: Stop-Loss checked BEFORE target if both hit in same candle)
            for (fwd in (idx + 1)..minOf(candles.lastIndex, idx + 8)) {
                val bar = candles[fwd]
                if (isLong) {
                    val fav = ((bar.high - entry) / entry) * 100.0
                    val adv = ((entry - bar.low) / entry) * 100.0
                    if (fav > tradeMfePct) tradeMfePct = fav
                    if (adv > tradeMaePct) tradeMaePct = adv
                    if (bar.low <= sl) {
                        exitPx = sl
                        resolvedAt = fwd
                        break
                    }
                    if (bar.high >= target) {
                        exitPx = target
                        resolvedAt = fwd
                        break
                    }
                } else {
                    val fav = ((entry - bar.low) / entry) * 100.0
                    val adv = ((bar.high - entry) / entry) * 100.0
                    if (fav > tradeMfePct) tradeMfePct = fav
                    if (adv > tradeMaePct) tradeMaePct = adv
                    if (bar.high >= sl) {
                        exitPx = sl
                        resolvedAt = fwd
                        break
                    }
                    if (bar.low <= target) {
                        exitPx = target
                        resolvedAt = fwd
                        break
                    }
                }
            }

            sumMfePct += max(0.0, tradeMfePct)
            sumMaePct += max(0.0, tradeMaePct)
            sumHoldBars += max(1, resolvedAt - idx)

            val rawPct = if (isLong) ((exitPx - entry) / entry) * 100.0 else ((entry - exitPx) / entry) * 100.0
            val netPct = rawPct - costAndSlippageRoundTripPct
            val rMultiple = netPct / ((slDist / entry) * 100.0).coerceAtLeast(0.1)
            sumRMultiple += rMultiple

            if (idx < splitIndex) inSampleTrades++ else outSampleTrades++

            if (netPct > 0.0) {
                wins++
                grossProfitPct += netPct
                currentLossStreak = 0
            } else {
                losses++
                grossLossPct += abs(netPct)
                currentLossStreak++
                if (currentLossStreak > maxLossStreak) maxLossStreak = currentLossStreak
            }

            equityCurve *= (1.0 + netPct / 100.0)
            if (equityCurve > peakEquity) peakEquity = equityCurve
            val dd = ((peakEquity - equityCurve) / peakEquity) * 100.0
            if (dd > maxDrawdownPct) maxDrawdownPct = dd

            idx = resolvedAt + 1
        }

        val total = wins + losses
        val winRate = if (total > 0) (wins.toDouble() / total) * 100.0 else 0.0
        val expectancy = if (total > 0) sumRMultiple / total else 0.0
        val profitFactor = if (grossLossPct > 0.0) grossProfitPct / grossLossPct else if (grossProfitPct > 0.0) 9.99 else 0.0
        val netReturnPct = equityCurve - 100.0
        val avgMfe = if (total > 0) sumMfePct / total else 0.0
        val avgMae = if (total > 0) sumMaePct / total else 0.0
        val avgHold = if (total > 0) sumHoldBars.toDouble() / total else 0.0

        return WalkForwardBacktestReport(
            symbol = quote.instrument.symbol,
            segmentLabel = quote.instrument.segment.displayName,
            timeframeLabel = timeframe.label,
            candleCountAnalyzed = candles.size,
            totalSignalsTested = total,
            inSampleCount = inSampleTrades,
            outOfSampleCount = outSampleTrades,
            wins = wins,
            losses = losses,
            winRatePct = round2(winRate),
            expectancyR = round2(expectancy),
            profitFactor = round2(profitFactor.coerceAtMost(99.9)),
            maxDrawdownPct = round2(maxDrawdownPct),
            maxConsecutiveLosses = maxLossStreak,
            avgRiskReward = if (total > 0) round2(sumPlannedRr / total) else 0.0,
            totalNetReturnPct = round2(netReturnPct),
            costsAndSlippageAssumedPct = costAndSlippageRoundTripPct,
            methodologySummary = "Simulated 60% In-Sample ($inSampleTrades trades) / 40% Out-of-Sample ($outSampleTrades trades) walk-forward on ${candles.size} fetched OHLC bars. Conservative SL-first tie-break & ${costAndSlippageRoundTripPct}% brokerage/STT/slippage applied. Separate from live & paper records.",
            isInsufficientHistory = false,
            evaluatedAtIst = nowIst,
            maxFavorableExcursionPct = round2(avgMfe),
            maxAdverseExcursionPct = round2(avgMae),
            avgHoldBars = round2(avgHold)
        )
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
