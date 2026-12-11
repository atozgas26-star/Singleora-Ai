package com.example.domain.analysis

import com.example.domain.model.DataFreshness
import com.example.domain.model.MarketQuote
import com.example.domain.model.OptionContractType
import com.example.domain.model.ScannerPreset
import com.example.domain.model.SignalType
import com.example.domain.model.TechnicalIndicators
import com.example.domain.model.Timeframe
import com.example.domain.model.TrackingMode
import com.example.domain.model.TradingSignal
import com.example.domain.time.IndianMarketClock
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Deterministic AI-assisted Signal Generation Engine.
 * Enforces IST session gates, stale-data rejection, volatility filters, and R:R controls.
 * Never fabricates prices or guarantees profits.
 */
object SignalGeneratorEngine {

    const val MANDATORY_RISK_DISCLOSURE =
        "Disclosure: Equities and F&O derivatives carry market risk. Signalora AI is a 100% free analytical tool " +
            "(signals only—zero guaranteed returns, zero martingale/loss-recovery, and zero automatic broker order execution). " +
            "Actionable live distribution requires verified Indian securities-law compliance & licensed data."

    sealed class SignalGenerationResult {
        data class Generated(val signal: TradingSignal) : SignalGenerationResult()
        data class Rejected(val reason: String) : SignalGenerationResult()
    }

    fun evaluateSignal(
        quote: MarketQuote,
        timeframe: Timeframe,
        minConfidenceThreshold: Int = 60,
        minRiskReward: Double = 1.4,
        enforceSessionGate: Boolean = true,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): SignalGenerationResult {
        if (quote.freshness == DataFreshness.UNAVAILABLE || quote.lastPrice == null || quote.candles.size < 15) {
            return SignalGenerationResult.Rejected(
                "Stale or unavailable market data for ${quote.instrument.symbol}. Cannot generate signal without verified OHLC candles."
            )
        }

        if (enforceSessionGate) {
            val (allowed, sessionMsg) = IndianMarketClock.canGenerateSignal(
                segment = quote.instrument.segment,
                timeframe = timeframe,
                epochMillis = nowEpochMillis
            )
            if (!allowed) {
                return SignalGenerationResult.Rejected(sessionMsg)
            }
        }

        val indicators = TechnicalIndicatorEngine.analyzeAll(quote.candles)
        val price = quote.lastPrice
        val atr = max(indicators.atr14, price * 0.004)

        // Volatility filter: reject extreme illiquid spikes (> 8% single-bar ATR)
        if ((atr / price) > 0.08) {
            return SignalGenerationResult.Rejected(
                "Volatility filter triggered for ${quote.instrument.symbol} (ATR ${formatNum(atr)} exceeds 8% safety band)."
            )
        }

        var bullishPoints = 0
        var bearishPoints = 0
        val reasons = mutableListOf<String>()

        // 1. EMA Alignment
        if (indicators.ema9 > indicators.ema20 && price > indicators.ema20) {
            bullishPoints += 2
            reasons.add("EMA9 (${formatNum(indicators.ema9)}) > EMA20 (${formatNum(indicators.ema20)})")
        } else if (indicators.ema9 < indicators.ema20 && price < indicators.ema20) {
            bearishPoints += 2
            reasons.add("EMA9 (${formatNum(indicators.ema9)}) < EMA20 (${formatNum(indicators.ema20)})")
        }

        if (price > indicators.ema50) bullishPoints += 1 else bearishPoints += 1

        // 2. Supertrend
        if (indicators.supertrendBullish) {
            bullishPoints += 2
            reasons.add("Supertrend BUY support at ${formatNum(indicators.supertrendValue)}")
        } else {
            bearishPoints += 2
            reasons.add("Supertrend SELL resistance at ${formatNum(indicators.supertrendValue)}")
        }

        // 3. VWAP positioning
        if (price > indicators.vwap) {
            bullishPoints += 1
            reasons.add("Trading above VWAP (${formatNum(indicators.vwap)})")
        } else {
            bearishPoints += 1
            reasons.add("Trading below VWAP (${formatNum(indicators.vwap)})")
        }

        // 4. RSI Momentum
        when {
            indicators.rsi14 in 52.0..68.0 -> {
                bullishPoints += 2
                reasons.add("RSI(14) bullish momentum at ${formatNum(indicators.rsi14)}")
            }
            indicators.rsi14 < 32.0 -> {
                bullishPoints += 1
                reasons.add("RSI(14) oversold reversal zone (${formatNum(indicators.rsi14)})")
            }
            indicators.rsi14 in 32.0..48.0 -> {
                bearishPoints += 2
                reasons.add("RSI(14) bearish zone at ${formatNum(indicators.rsi14)}")
            }
            indicators.rsi14 > 72.0 -> {
                bearishPoints += 1
                reasons.add("RSI(14) overbought exhaustion risk (${formatNum(indicators.rsi14)})")
            }
        }

        // 5. MACD Crossover / Histogram
        if (indicators.macdLine > indicators.macdSignal && indicators.macdHistogram > 0) {
            bullishPoints += 2
            reasons.add("MACD bullish (${formatNum(indicators.macdLine)} > ${formatNum(indicators.macdSignal)})")
        } else if (indicators.macdLine < indicators.macdSignal && indicators.macdHistogram < 0) {
            bearishPoints += 2
            reasons.add("MACD bearish (${formatNum(indicators.macdLine)} < ${formatNum(indicators.macdSignal)})")
        }

        // 6. ADX Trend Strength
        if (indicators.adx14 >= 22.0) {
            if (indicators.plusDi > indicators.minusDi) bullishPoints += 1 else bearishPoints += 1
            reasons.add("ADX(14) trend strength ${formatNum(indicators.adx14)}")
        }

        // 7. Volume Confirmation
        if (indicators.volumeRatio >= 1.25) {
            if (bullishPoints > bearishPoints) bullishPoints += 1 else bearishPoints += 1
            reasons.add("Volume confirmation ${formatNum(indicators.volumeRatio)}x 20-bar avg")
        }

        val netScore = bullishPoints - bearishPoints
        val rawConfidence = (50 + abs(netScore) * 5).coerceIn(45, 92)

        val signalType = when {
            netScore >= 6 -> SignalType.STRONG_BUY
            netScore >= 3 -> SignalType.BUY
            netScore <= -6 -> SignalType.STRONG_SELL
            netScore <= -3 -> SignalType.SELL
            else -> SignalType.HOLD
        }

        val entryLow = round2(price - atr * 0.20)
        val entryHigh = round2(price + atr * 0.20)

        val (stopLoss, t1, t2, t3) = when (signalType) {
            SignalType.STRONG_BUY, SignalType.BUY -> listOf(
                round2(max(0.05, price - atr * 1.5)),
                round2(price + atr * 2.25),
                round2(price + atr * 3.2),
                round2(price + atr * 4.5)
            )
            SignalType.STRONG_SELL, SignalType.SELL -> listOf(
                round2(price + atr * 1.5),
                round2(max(0.05, price - atr * 2.25)),
                round2(max(0.05, price - atr * 3.2)),
                round2(max(0.05, price - atr * 4.5))
            )
            SignalType.HOLD -> listOf(
                round2(max(0.05, price - atr * 1.4)),
                round2(price + atr * 1.6),
                round2(price + atr * 2.4),
                round2(price + atr * 3.2)
            )
        }

        val risk = abs(price - stopLoss).coerceAtLeast(0.05)
        val reward = abs(t1 - price)
        val riskReward = round2(reward / risk)

        if (signalType != SignalType.HOLD && rawConfidence < minConfidenceThreshold) {
            return SignalGenerationResult.Rejected(
                "Confidence score ($rawConfidence%) below configured threshold ($minConfidenceThreshold%). Returned HOLD / filtered."
            )
        }
        if (signalType != SignalType.HOLD && riskReward < minRiskReward) {
            return SignalGenerationResult.Rejected(
                "Risk/Reward ($riskReward:1) below minimum ($minRiskReward:1) filter."
            )
        }

        val patternNote = if (indicators.candlestickPatterns.isNotEmpty()) {
            " Patterns: ${indicators.candlestickPatterns.joinToString(", ")}."
        } else ""

        val generatedIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val expiresIst = IndianMarketClock.calculateSignalExpiryIst(timeframe, nowEpochMillis)

        return SignalGenerationResult.Generated(
            TradingSignal(
                id = "${quote.instrument.symbol}_${timeframe.label}_${nowEpochMillis / 60000}",
                instrument = quote.instrument,
                signalType = signalType,
                entryLow = entryLow,
                entryHigh = entryHigh,
                stopLoss = stopLoss,
                target1 = t1,
                target2 = t2,
                target3 = t3,
                riskReward = riskReward,
                confidenceScore = rawConfidence,
                timeframe = timeframe,
                generatedAtIst = generatedIst,
                expiresAtIst = expiresIst,
                marketDataTimestampIst = quote.exchangeTimestampIst,
                freshness = quote.freshness,
                indicators = indicators,
                technicalExplanation = "${indicators.trendSummary}: ${reasons.joinToString("; ")}.$patternNote",
                riskDisclosure = MANDATORY_RISK_DISCLOSURE,
                trackingMode = if (quote.freshness == DataFreshness.REAL_TIME) TrackingMode.LIVE_SIGNAL else TrackingMode.PAPER_TRACKED
            )
        )
    }

    fun matchScannerPresets(
        quote: MarketQuote,
        indicators: TechnicalIndicators,
        signal: TradingSignal?
    ): List<ScannerPreset> {
        val price = quote.lastPrice ?: return emptyList()
        val matched = mutableListOf<ScannerPreset>()
        if (signal?.signalType == SignalType.STRONG_BUY) matched.add(ScannerPreset.STRONG_BUY)
        if (signal?.signalType == SignalType.STRONG_SELL) matched.add(ScannerPreset.STRONG_SELL)
        if (price > indicators.resistance1) matched.add(ScannerPreset.BREAKOUT)
        if (price < indicators.support1) matched.add(ScannerPreset.BREAKDOWN)
        if (indicators.volumeRatio >= 1.5) matched.add(ScannerPreset.HIGH_VOLUME)
        if (indicators.volumeRatio >= 2.2) matched.add(ScannerPreset.UNUSUAL_VOLUME)
        if (indicators.adx14 >= 25.0) matched.add(ScannerPreset.MOMENTUM)
        if (indicators.rsi14 <= 32.0) matched.add(ScannerPreset.RSI_OVERSOLD)
        if (indicators.rsi14 >= 68.0) matched.add(ScannerPreset.RSI_OVERBOUGHT)
        if (indicators.supertrendBullish) matched.add(ScannerPreset.SUPERTREND_BUY) else matched.add(ScannerPreset.SUPERTREND_SELL)
        if (indicators.ema9 > indicators.ema20 && price > indicators.ema9) matched.add(ScannerPreset.EMA_CROSSOVER)
        if (price > indicators.vwap && indicators.volumeRatio >= 1.1) matched.add(ScannerPreset.VWAP_BREAKOUT)
        if (indicators.candlestickPatterns.any { it.contains("Engulfing") || it.contains("Hammer") || it.contains("Shooting") }) {
            matched.add(ScannerPreset.TREND_REVERSAL)
        }
        if (signal?.optionType == OptionContractType.CE || (quote.instrument.isIndex && quote.instrument.isFnoEligible && indicators.supertrendBullish && price > indicators.ema20)) {
            matched.add(ScannerPreset.INDEX_OPTIONS_CE)
        }
        if (signal?.optionType == OptionContractType.PE || (quote.instrument.isIndex && quote.instrument.isFnoEligible && !indicators.supertrendBullish && price < indicators.ema20)) {
            matched.add(ScannerPreset.INDEX_OPTIONS_PE)
        }
        return matched
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    private fun formatNum(v: Double): String = String.format(Locale.US, "%.2f", v)
}
