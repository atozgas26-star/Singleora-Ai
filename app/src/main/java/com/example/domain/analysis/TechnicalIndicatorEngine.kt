package com.example.domain.analysis

import com.example.domain.model.OhlcCandle
import com.example.domain.model.TechnicalIndicators
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Deterministic technical analysis engine.
 * All indicators are mathematically computed from verified OHLCV candle series.
 */
object TechnicalIndicatorEngine {

    fun calculateSma(values: List<Double>, period: Int): Double {
        if (values.isEmpty()) return 0.0
        val slice = values.takeLast(min(period, values.size))
        return slice.average()
    }

    fun calculateEmaSeries(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        if (period <= 1) return values
        val k = 2.0 / (period + 1.0)
        val result = MutableList(values.size) { 0.0 }
        val seedCount = min(period, values.size)
        var ema = values.take(seedCount).average()
        for (i in 0 until seedCount) {
            result[i] = ema
        }
        for (i in seedCount until values.size) {
            ema = (values[i] - ema) * k + ema
            result[i] = ema
        }
        return result
    }

    fun calculateEma(values: List<Double>, period: Int): Double {
        return calculateEmaSeries(values, period).lastOrNull() ?: 0.0
    }

    fun calculateRsi(closes: List<Double>, period: Int = 14): Double {
        if (closes.size <= period) {
            if (closes.size < 2) return 50.0
            var gains = 0.0
            var losses = 0.0
            for (i in 1 until closes.size) {
                val diff = closes[i] - closes[i - 1]
                if (diff > 0) gains += diff else losses -= diff
            }
            if (losses == 0.0) return if (gains > 0.0) 100.0 else 50.0
            val rs = gains / losses
            return 100.0 - (100.0 / (1.0 + rs))
        }
        var avgGain = 0.0
        var avgLoss = 0.0
        for (i in 1..period) {
            val change = closes[i] - closes[i - 1]
            if (change > 0) avgGain += change else avgLoss -= change
        }
        avgGain /= period
        avgLoss /= period
        for (i in (period + 1) until closes.size) {
            val change = closes[i] - closes[i - 1]
            val gain = if (change > 0) change else 0.0
            val loss = if (change < 0) -change else 0.0
            avgGain = ((avgGain * (period - 1)) + gain) / period
            avgLoss = ((avgLoss * (period - 1)) + loss) / period
        }
        if (avgLoss == 0.0) return if (avgGain > 0.0) 100.0 else 50.0
        val rs = avgGain / avgLoss
        return (100.0 - (100.0 / (1.0 + rs))).coerceIn(0.0, 100.0)
    }

    fun calculateRsiSeries(closes: List<Double>, period: Int = 14): List<Double> {
        if (closes.isEmpty()) return emptyList()
        if (closes.size < 2) return List(closes.size) { 50.0 }
        val series = MutableList(closes.size) { 50.0 }
        val window = min(period, closes.size - 1)
        var avgGain = 0.0
        var avgLoss = 0.0
        for (i in 1..window) {
            val change = closes[i] - closes[i - 1]
            if (change > 0) avgGain += change else avgLoss -= change
        }
        avgGain /= window
        avgLoss /= window
        val firstRsi = if (avgLoss == 0.0) (if (avgGain > 0.0) 100.0 else 50.0) else (100.0 - (100.0 / (1.0 + avgGain / avgLoss)))
        for (i in 0..window) series[i] = firstRsi.coerceIn(0.0, 100.0)
        for (i in (window + 1) until closes.size) {
            val change = closes[i] - closes[i - 1]
            val gain = if (change > 0) change else 0.0
            val loss = if (change < 0) -change else 0.0
            avgGain = ((avgGain * (window - 1)) + gain) / window
            avgLoss = ((avgLoss * (window - 1)) + loss) / window
            series[i] = if (avgLoss == 0.0) {
                if (avgGain > 0.0) 100.0 else 50.0
            } else {
                (100.0 - (100.0 / (1.0 + avgGain / avgLoss))).coerceIn(0.0, 100.0)
            }
        }
        return series
    }

    data class MacdResult(val line: Double, val signal: Double, val histogram: Double)

    fun calculateMacdSeries(
        closes: List<Double>,
        fast: Int = 12,
        slow: Int = 26,
        signalPeriod: Int = 9
    ): List<MacdResult> {
        if (closes.isEmpty()) return emptyList()
        if (closes.size < 2) return List(closes.size) { MacdResult(0.0, 0.0, 0.0) }
        val emaFast = calculateEmaSeries(closes, fast)
        val emaSlow = calculateEmaSeries(closes, slow)
        val macdLineSeries = emaFast.indices.map { i -> emaFast[i] - emaSlow[i] }
        val signalSeries = calculateEmaSeries(macdLineSeries, signalPeriod)
        return macdLineSeries.indices.map { i ->
            val l = macdLineSeries[i]
            val s = signalSeries[i]
            MacdResult(l, s, l - s)
        }
    }

    fun calculateMacd(closes: List<Double>, fast: Int = 12, slow: Int = 26, signalPeriod: Int = 9): MacdResult {
        if (closes.size < 2) return MacdResult(0.0, 0.0, 0.0)
        return calculateMacdSeries(closes, fast, slow, signalPeriod).last()
    }

    fun calculateVwap(candles: List<OhlcCandle>): Double {
        if (candles.isEmpty()) return 0.0
        var cumTpVol = 0.0
        var cumVol = 0.0
        val recent = candles.takeLast(min(60, candles.size))
        for (c in recent) {
            val tp = (c.high + c.low + c.close) / 3.0
            val vol = max(1L, c.volume).toDouble()
            cumTpVol += tp * vol
            cumVol += vol
        }
        return if (cumVol > 0.0) cumTpVol / cumVol else recent.last().close
    }

    fun calculateAtr(candles: List<OhlcCandle>, period: Int = 14): Double {
        if (candles.isEmpty()) return 0.0
        if (candles.size == 1) return candles[0].high - candles[0].low
        val trs = mutableListOf<Double>()
        for (i in 1 until candles.size) {
            val curr = candles[i]
            val prevClose = candles[i - 1].close
            val tr = maxOf(
                curr.high - curr.low,
                abs(curr.high - prevClose),
                abs(curr.low - prevClose)
            )
            trs.add(tr)
        }
        if (trs.size <= period) return trs.average()
        var atr = trs.take(period).average()
        for (i in period until trs.size) {
            atr = ((atr * (period - 1)) + trs[i]) / period
        }
        return atr
    }

    data class BollingerResult(val upper: Double, val middle: Double, val lower: Double)

    fun calculateBollingerBands(closes: List<Double>, period: Int = 20, stdMult: Double = 2.0): BollingerResult {
        if (closes.isEmpty()) return BollingerResult(0.0, 0.0, 0.0)
        val window = closes.takeLast(min(period, closes.size))
        val mean = window.average()
        val variance = window.sumOf { (it - mean) * (it - mean) } / window.size
        val std = sqrt(variance)
        return BollingerResult(
            upper = mean + stdMult * std,
            middle = mean,
            lower = mean - stdMult * std
        )
    }

    data class SupertrendResult(val value: Double, val bullish: Boolean)

    fun calculateSupertrendSeries(
        candles: List<OhlcCandle>,
        period: Int = 10,
        multiplier: Double = 3.0
    ): List<SupertrendResult> {
        if (candles.isEmpty()) return emptyList()
        if (candles.size < 3) {
            return candles.map { SupertrendResult(it.low, it.close >= it.open) }
        }
        val atrSeries = DoubleArray(candles.size)
        atrSeries[0] = candles[0].high - candles[0].low
        var trSum = 0.0
        for (i in 1 until candles.size) {
            val curr = candles[i]
            val prevClose = candles[i - 1].close
            val tr = maxOf(
                curr.high - curr.low,
                abs(curr.high - prevClose),
                abs(curr.low - prevClose)
            )
            if (i <= period) {
                trSum += tr
                atrSeries[i] = trSum / i
            } else {
                atrSeries[i] = ((atrSeries[i - 1] * (period - 1)) + tr) / period
            }
        }

        val out = MutableList(candles.size) { SupertrendResult(candles[0].low, true) }
        var finalUpper = candles[0].high
        var finalLower = candles[0].low
        var isBullish = true
        for (i in 1 until candles.size) {
            val atr = atrSeries[i]
            val hl2 = (candles[i].high + candles[i].low) / 2.0
            val basicUpper = hl2 + multiplier * atr
            val basicLower = hl2 - multiplier * atr
            val prevClose = candles[i - 1].close
            if (i == 1) {
                finalUpper = basicUpper
                finalLower = basicLower
            } else {
                finalUpper = if (basicUpper < finalUpper || prevClose > finalUpper) basicUpper else finalUpper
                finalLower = if (basicLower > finalLower || prevClose < finalLower) basicLower else finalLower
            }
            val close = candles[i].close
            isBullish = if (isBullish) {
                close >= finalLower
            } else {
                close > finalUpper
            }
            out[i] = SupertrendResult(if (isBullish) finalLower else finalUpper, isBullish)
        }
        return out
    }

    fun calculateSupertrend(candles: List<OhlcCandle>, period: Int = 10, multiplier: Double = 3.0): SupertrendResult {
        if (candles.isEmpty()) return SupertrendResult(0.0, true)
        return calculateSupertrendSeries(candles, period, multiplier).last()
    }

    data class AdxResult(val adx: Double, val plusDi: Double, val minusDi: Double)

    fun calculateAdx(candles: List<OhlcCandle>, period: Int = 14): AdxResult {
        if (candles.size < period + 2) return AdxResult(20.0, 20.0, 20.0)
        val plusDm = mutableListOf<Double>()
        val minusDm = mutableListOf<Double>()
        val trList = mutableListOf<Double>()
        for (i in 1 until candles.size) {
            val upMove = candles[i].high - candles[i - 1].high
            val downMove = candles[i - 1].low - candles[i].low
            plusDm.add(if (upMove > downMove && upMove > 0) upMove else 0.0)
            minusDm.add(if (downMove > upMove && downMove > 0) downMove else 0.0)
            trList.add(
                maxOf(
                    candles[i].high - candles[i].low,
                    abs(candles[i].high - candles[i - 1].close),
                    abs(candles[i].low - candles[i - 1].close)
                )
            )
        }
        var smoothTr = trList.take(period).sum()
        var smoothPlus = plusDm.take(period).sum()
        var smoothMinus = minusDm.take(period).sum()
        val dxList = mutableListOf<Double>()
        var lastPlusDi = 0.0
        var lastMinusDi = 0.0
        for (i in period until trList.size) {
            smoothTr = smoothTr - (smoothTr / period) + trList[i]
            smoothPlus = smoothPlus - (smoothPlus / period) + plusDm[i]
            smoothMinus = smoothMinus - (smoothMinus / period) + minusDm[i]
            if (smoothTr > 0) {
                lastPlusDi = 100.0 * (smoothPlus / smoothTr)
                lastMinusDi = 100.0 * (smoothMinus / smoothTr)
                val sumDi = lastPlusDi + lastMinusDi
                if (sumDi > 0) {
                    dxList.add(100.0 * abs(lastPlusDi - lastMinusDi) / sumDi)
                }
            }
        }
        val adx = if (dxList.isEmpty()) 20.0 else dxList.takeLast(period).average()
        return AdxResult(adx.coerceIn(0.0, 100.0), lastPlusDi, lastMinusDi)
    }

    fun detectCandlestickPatterns(candles: List<OhlcCandle>): List<String> {
        if (candles.size < 2) return emptyList()
        val patterns = mutableListOf<String>()
        val curr = candles.last()
        val prev = candles[candles.size - 2]
        val body = abs(curr.close - curr.open)
        val range = max(0.0001, curr.high - curr.low)
        val upperWick = curr.high - max(curr.open, curr.close)
        val lowerWick = min(curr.open, curr.close) - curr.low

        if (body / range < 0.12) {
            patterns.add("Doji (Indecision)")
        }
        if (lowerWick > body * 2.0 && upperWick < body * 0.6 && curr.close >= curr.open) {
            patterns.add("Bullish Hammer")
        }
        if (upperWick > body * 2.0 && lowerWick < body * 0.6 && curr.close <= curr.open) {
            patterns.add("Shooting Star")
        }
        val prevBull = prev.close > prev.open
        val prevBear = prev.close < prev.open
        val currBull = curr.close > curr.open
        val currBear = curr.close < curr.open
        if (prevBear && currBull && curr.open <= prev.close && curr.close >= prev.open) {
            patterns.add("Bullish Engulfing")
        }
        if (prevBull && currBear && curr.open >= prev.close && curr.close <= prev.open) {
            patterns.add("Bearish Engulfing")
        }
        return patterns
    }

    fun analyzeAll(candles: List<OhlcCandle>): TechnicalIndicators {
        require(candles.isNotEmpty()) { "Candles required for technical analysis" }
        val closes = candles.map { it.close }
        val last = candles.last()
        val rsi = calculateRsi(closes, 14)
        val macd = calculateMacd(closes)
        val ema9 = calculateEma(closes, 9)
        val ema20 = calculateEma(closes, 20)
        val ema50 = calculateEma(closes, 50)
        val ema200 = calculateEma(closes, 200)
        val sma20 = calculateSma(closes, 20)
        val sma50 = calculateSma(closes, 50)
        val vwap = calculateVwap(candles)
        val supertrend = calculateSupertrend(candles)
        val bb = calculateBollingerBands(closes)
        val atr = calculateAtr(candles, 14)
        val adx = calculateAdx(candles, 14)

        val lookback = candles.takeLast(min(30, candles.size))
        val swingHigh = lookback.maxOf { it.high }
        val swingLow = lookback.minOf { it.low }
        val pivot = (last.high + last.low + last.close) / 3.0
        val r1 = 2.0 * pivot - last.low
        val s1 = 2.0 * pivot - last.high
        val r2 = pivot + (last.high - last.low)
        val s2 = pivot - (last.high - last.low)

        val fibDiff = swingHigh - swingLow
        val fib382 = swingHigh - 0.382 * fibDiff
        val fib500 = swingHigh - 0.500 * fibDiff
        val fib618 = swingHigh - 0.618 * fibDiff

        val avgVol = candles.takeLast(min(20, candles.size)).map { max(1L, it.volume).toDouble() }.average()
        val volRatio = if (avgVol > 0) max(1L, last.volume).toDouble() / avgVol else 1.0
        val patterns = detectCandlestickPatterns(candles)

        val trend = when {
            last.close > ema20 && ema9 > ema20 && supertrend.bullish -> "Bullish Uptrend"
            last.close < ema20 && ema9 < ema20 && !supertrend.bullish -> "Bearish Downtrend"
            else -> "Sideways / Consolidation"
        }

        return TechnicalIndicators(
            rsi14 = rsi,
            macdLine = macd.line,
            macdSignal = macd.signal,
            macdHistogram = macd.histogram,
            ema9 = ema9,
            ema20 = ema20,
            ema50 = ema50,
            ema200 = ema200,
            sma20 = sma20,
            sma50 = sma50,
            vwap = vwap,
            supertrendValue = supertrend.value,
            supertrendBullish = supertrend.bullish,
            bollingerUpper = bb.upper,
            bollingerMiddle = bb.middle,
            bollingerLower = bb.lower,
            atr14 = atr,
            adx14 = adx.adx,
            plusDi = adx.plusDi,
            minusDi = adx.minusDi,
            support1 = s1,
            support2 = s2,
            resistance1 = r1,
            resistance2 = r2,
            pivot = pivot,
            fib382 = fib382,
            fib500 = fib500,
            fib618 = fib618,
            volumeRatio = volRatio,
            candlestickPatterns = patterns,
            trendSummary = trend
        )
    }

    /**
     * Strict deterministic indicator computation returning `null` for any indicator whose
     * minimum historical candle count is not satisfied. Never fabricates values.
     * Intraday VWAP is computed ONLY when `isIntraday == true` and valid positive volume exists.
     */
    fun computeStrictIndicators(
        candles: List<OhlcCandle>,
        isIntraday: Boolean = true
    ): StrictIndicatorSnapshot {
        if (candles.isEmpty()) {
            return StrictIndicatorSnapshot(candleCount = 0)
        }
        val closes = candles.map { it.close }
        val last = candles.last()

        val ema9 = if (closes.size >= 9) calculateEma(closes, 9) else null
        val ema21 = if (closes.size >= 21) calculateEma(closes, 21) else null
        val ema50 = if (closes.size >= 50) calculateEma(closes, 50) else null
        val ema200 = if (closes.size >= 200) calculateEma(closes, 200) else null

        val supertrend = if (candles.size >= 11) calculateSupertrend(candles) else null
        val adx = if (candles.size >= 28) calculateAdx(candles, 14) else null
        val rsi14 = if (closes.size >= 15) calculateRsi(closes, 14) else null
        val macd = if (closes.size >= 35) calculateMacd(closes) else null
        val stochRsi = if (closes.size >= 29) calculateStochasticRsi(closes, 14, 14) else null
        val momentum10 = if (closes.size >= 11) last.close - closes[closes.size - 11] else null

        val hasPositiveVolume = candles.any { it.volume > 0L }
        val volumeMa20 = if (candles.size >= 20 && hasPositiveVolume) {
            candles.takeLast(20).map { it.volume.toDouble() }.average()
        } else null
        val relativeVolume = if (volumeMa20 != null && volumeMa20 > 0.0) {
            last.volume.toDouble() / volumeMa20
        } else null
        val volumeBreakout = relativeVolume?.let { it >= 1.6 }

        val atr14 = if (candles.size >= 15) calculateAtr(candles, 14) else null
        val bb = if (closes.size >= 20) calculateBollingerBands(closes, 20, 2.0) else null
        val volatilityExpansion = if (candles.size >= 28 && atr14 != null) {
            val prevAtr = calculateAtr(candles.dropLast(5), 14)
            if (prevAtr > 0.0) (atr14 / prevAtr) >= 1.15 else null
        } else null

        val intradayVwap = if (isIntraday && hasPositiveVolume) {
            val totalVol = candles.sumOf { it.volume.toDouble() }
            if (totalVol > 0.0) {
                candles.sumOf { ((it.high + it.low + it.close) / 3.0) * it.volume.toDouble() } / totalVol
            } else null
        } else null

        val pivot = (last.high + last.low + last.close) / 3.0
        val r1 = 2.0 * pivot - last.low
        val s1 = 2.0 * pivot - last.high
        val lookback = candles.dropLast(1).takeLast(min(20, max(0, candles.size - 1)))
        val priorHigh = lookback.maxOfOrNull { it.high }
        val priorLow = lookback.minOfOrNull { it.low }
        val breakout = priorHigh != null && last.close > priorHigh
        val breakdown = priorLow != null && last.close < priorLow
        val patterns = if (candles.size >= 2) detectCandlestickPatterns(candles) else emptyList()

        return StrictIndicatorSnapshot(
            candleCount = candles.size,
            ema9 = ema9,
            ema21 = ema21,
            ema50 = ema50,
            ema200 = ema200,
            supertrendValue = supertrend?.value,
            supertrendBullish = supertrend?.bullish,
            adx14 = adx?.adx,
            rsi14 = rsi14,
            macdLine = macd?.line,
            macdSignal = macd?.signal,
            macdHistogram = macd?.histogram,
            stochRsi = stochRsi,
            momentum10 = momentum10,
            volumeMa20 = volumeMa20,
            relativeVolume = relativeVolume,
            volumeBreakout = volumeBreakout,
            atr14 = atr14,
            bollingerUpper = bb?.upper,
            bollingerMiddle = bb?.middle,
            bollingerLower = bb?.lower,
            volatilityExpansion = volatilityExpansion,
            intradayVwap = intradayVwap,
            pivot = pivot,
            support1 = s1,
            resistance1 = r1,
            breakoutDetected = breakout,
            breakdownDetected = breakdown,
            candlestickPatterns = patterns
        )
    }

    fun calculateStochasticRsi(closes: List<Double>, rsiPeriod: Int = 14, stochPeriod: Int = 14): Double? {
        if (closes.size < rsiPeriod + stochPeriod + 1) return null
        val rsiSeries = mutableListOf<Double>()
        for (end in (rsiPeriod + 1)..closes.size) {
            rsiSeries += calculateRsi(closes.subList(0, end), rsiPeriod)
        }
        if (rsiSeries.size < stochPeriod) return null
        val window = rsiSeries.takeLast(stochPeriod)
        val minRsi = window.minOrNull() ?: return null
        val maxRsi = window.maxOrNull() ?: return null
        val current = window.last()
        val span = maxRsi - minRsi
        return if (span <= 1e-9) 50.0 else ((current - minRsi) / span) * 100.0
    }
}

data class StrictIndicatorSnapshot(
    val candleCount: Int,
    val ema9: Double? = null,
    val ema21: Double? = null,
    val ema50: Double? = null,
    val ema200: Double? = null,
    val supertrendValue: Double? = null,
    val supertrendBullish: Boolean? = null,
    val adx14: Double? = null,
    val rsi14: Double? = null,
    val macdLine: Double? = null,
    val macdSignal: Double? = null,
    val macdHistogram: Double? = null,
    val stochRsi: Double? = null,
    val momentum10: Double? = null,
    val volumeMa20: Double? = null,
    val relativeVolume: Double? = null,
    val volumeBreakout: Boolean? = null,
    val atr14: Double? = null,
    val bollingerUpper: Double? = null,
    val bollingerMiddle: Double? = null,
    val bollingerLower: Double? = null,
    val volatilityExpansion: Boolean? = null,
    val intradayVwap: Double? = null,
    val pivot: Double? = null,
    val support1: Double? = null,
    val resistance1: Double? = null,
    val breakoutDetected: Boolean = false,
    val breakdownDetected: Boolean = false,
    val candlestickPatterns: List<String> = emptyList()
)

