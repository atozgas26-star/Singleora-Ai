package com.example.domain.analysis

import com.example.domain.model.DataQualityStatus
import com.example.domain.model.Instrument
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionContractType
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import com.example.domain.validation.DataQualityEngine
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class FiveMinuteSignalAction(val label: String) {
    STRONG_BUY("STRONG BUY"),
    BUY("BUY"),
    WAIT("WAIT"),
    SELL("SELL"),
    STRONG_SELL("STRONG SELL")
}

enum class FiveMinuteSignalLifecycle(val label: String) {
    NEW("NEW"),
    ACTIVE("ACTIVE"),
    TARGET_1_HIT("TARGET 1 HIT"),
    TARGET_2_HIT("TARGET 2 HIT"),
    STOP_LOSS_HIT("STOP LOSS HIT"),
    EXPIRED("EXPIRED"),
    INVALIDATED("INVALIDATED")
}

data class FiveMinuteEngineConfig(
    val scanIntervalMinutes: Int = 5,
    val signalCooldownMinutes: Int = 15,
    val minVolumeThreshold: Long = 1_000L,
    val minRiskReward: Double = 1.5,
    val minConfidenceScore: Int = 65,
    val strongSignalThreshold: Int = 82,
    val maxActiveSignals: Int = 10,
    val defaultExpiryMinutes: Long = 60L,
    val strategyId: String = "SIGNALORA_5M_V1"
)

data class SignalScoreComponents(
    val trendPoints: Int,         // 0..25
    val momentumPoints: Int,      // 0..20
    val volumePoints: Int,        // 0..15
    val priceActionPoints: Int,   // 0..15
    val volatilityPoints: Int,    // 0..10
    val riskRewardPoints: Int     // 0..15
) {
    val totalScore: Int
        get() = (trendPoints + momentumPoints + volumePoints + priceActionPoints + volatilityPoints + riskRewardPoints)
            .coerceIn(0, 100)
}

data class FiveMinuteSignal(
    val id: String,
    val deduplicationKey: String,
    val strategyId: String,
    val instrument: Instrument,
    val segmentLabel: String,
    val timeframe: Timeframe,
    val action: FiveMinuteSignalAction,
    val lifecycle: FiveMinuteSignalLifecycle,
    val optionType: OptionContractType = OptionContractType.NONE,
    val strikePrice: Double? = null,
    val expiryDateIst: String? = null,
    val optionContractLtp: Double? = null,
    val entryPrice: Double?,
    val stopLoss: Double?,
    val target1: Double?,
    val target2: Double?,
    val target3: Double?,
    val riskRewardRatio: Double?,
    val scoreComponents: SignalScoreComponents,
    val ruleConfirmationScore: Int,
    val indicatorSnapshot: StrictIndicatorSnapshot,
    val dataQualityStatus: DataQualityStatus,
    val dataSource: String,
    val candleTimestampEpochSec: Long,
    val candleTimestampIst: String,
    val generatedAtEpochMs: Long,
    val generatedAtIst: String,
    val expiresAtEpochMs: Long,
    val expiresAtIst: String,
    val explanation: String,
    val waitOrRejectionReason: String?,
    val optionChainSummary: OptionChainAnalysisSummary? = null,
    val scoreDisclaimer: String = "Rule Confirmation Score ($ruleConfirmationScore/100) reflects deterministic technical confluence only — NOT probability of profit. Signals only; no broker order execution."
)

/**
 * Deterministic 100-Point Rule-Based Automatic 5-Minute Signal Engine.
 *
 * Scoring breakdown (100 points total):
 * - Trend confirmation:      25 pts (EMA 9/21/50/200, Supertrend, ADX)
 * - Momentum confirmation:   20 pts (RSI 14, MACD 12/26/9, Stochastic RSI, Momentum)
 * - Volume confirmation:     15 pts (Volume MA, RVOL, Volume Breakout, Intraday VWAP)
 * - Price action:            15 pts (Breakout/Breakdown, Support/Resistance, Candlestick patterns)
 * - Volatility confirmation: 10 pts (ATR 14, Bollinger Bands, Volatility Expansion)
 * - Risk/Reward quality:     15 pts (Deterministic ATR/Structure SL & Targets R:R)
 *
 * Hard safety rules:
 * - STALE / INVALID / UNAVAILABLE data ALWAYS returns WAIT with exact reason.
 * - Insufficient candles for core indicators ALWAYS returns WAIT (never fabricates indicators).
 * - Conflicting directional confirmations ALWAYS return WAIT.
 * - Deduplication prevents re-emitting identical `(candleTimestamp, symbol, direction, strategyId)` signals.
 * - Option signals strictly require a verified actual option contract LTP (never uses underlying spot price as option LTP).
 */
object FiveMinuteSignalEngine {

    const val MIN_REQUIRED_CANDLES = 35

    fun buildDeduplicationKey(
        candleTimestampEpochSec: Long,
        symbol: String,
        action: FiveMinuteSignalAction,
        strategyId: String
    ): String = "${candleTimestampEpochSec}_${symbol.trim().uppercase(Locale.US)}_${action.name}_${strategyId.trim().uppercase(Locale.US)}"

    fun evaluateCompletedCandles(
        instrument: Instrument,
        completedCandles: List<OhlcCandle>,
        dataQualityStatus: DataQualityStatus,
        dataSource: String,
        timeframe: Timeframe = Timeframe.M5,
        config: FiveMinuteEngineConfig = FiveMinuteEngineConfig(),
        existingDeduplicationKeys: Set<String> = emptySet(),
        lastSymbolSignalEpochMs: Long? = null,
        activeSignalsCount: Int = 0,
        optionChain: OptionChainSnapshot? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ): FiveMinuteSignal {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMs)
        val latestCandle = completedCandles.lastOrNull()
        val candleTs = latestCandle?.timestampEpochSec ?: (nowEpochMs / 1000L)
        val candleIst = IndianMarketClock.formatIstShort(candleTs * 1000L)
        val expiresMs = nowEpochMs + config.defaultExpiryMinutes * 60_000L
        val expiresIst = IndianMarketClock.formatIstShort(expiresMs)

        val strict = TechnicalIndicatorEngine.computeStrictIndicators(
            candles = completedCandles,
            isIntraday = timeframe.isIntraday
        )
        val computedOptionSummary = AutomaticMarketAnalysisEngine.analyzeOptionChain(
            snapshot = optionChain,
            status = dataQualityStatus
        )

        fun waitSignal(reason: String, scores: SignalScoreComponents = SignalScoreComponents(0, 0, 0, 0, 0, 0)): FiveMinuteSignal {
            val dedup = buildDeduplicationKey(candleTs, instrument.symbol, FiveMinuteSignalAction.WAIT, config.strategyId)
            return FiveMinuteSignal(
                id = "sig_${instrument.symbol}_${candleTs}_WAIT",
                deduplicationKey = dedup,
                strategyId = config.strategyId,
                instrument = instrument,
                segmentLabel = instrument.segment.displayName,
                timeframe = timeframe,
                action = FiveMinuteSignalAction.WAIT,
                lifecycle = FiveMinuteSignalLifecycle.NEW,
                entryPrice = null,
                stopLoss = null,
                target1 = null,
                target2 = null,
                target3 = null,
                riskRewardRatio = null,
                scoreComponents = scores,
                ruleConfirmationScore = scores.totalScore,
                indicatorSnapshot = strict,
                dataQualityStatus = dataQualityStatus,
                dataSource = dataSource,
                candleTimestampEpochSec = candleTs,
                candleTimestampIst = candleIst,
                generatedAtEpochMs = nowEpochMs,
                generatedAtIst = nowIst,
                expiresAtEpochMs = expiresMs,
                expiresAtIst = expiresIst,
                explanation = "WAIT: $reason",
                waitOrRejectionReason = reason,
                optionChainSummary = computedOptionSummary
            )
        }

        // 1. Strict Data Quality Gate
        if (!dataQualityStatus.allowsLiveTradingSignal && !dataQualityStatus.allowsHistoricalOrManualAnalysis) {
            return waitSignal("Data quality status is ${dataQualityStatus.label}. Actionable BUY/SELL signals are strictly blocked.")
        }

        // 2. Minimum Candle & Core Indicator Gate
        if (latestCandle == null || completedCandles.size < MIN_REQUIRED_CANDLES) {
            return waitSignal(
                "Insufficient completed candles (${completedCandles.size}/$MIN_REQUIRED_CANDLES required for EMA/RSI/MACD/ATR confirmation)."
            )
        }
        val (candleValid, candleErr) = DataQualityEngine.isValidCandle(latestCandle)
        if (!candleValid) {
            return waitSignal("Latest candle failed validation: $candleErr")
        }

        // 3. Volume minimum gate (if volume is present on equity/F&O)
        if (!instrument.isIndex && latestCandle.volume in 1 until config.minVolumeThreshold) {
            return waitSignal("Volume (${latestCandle.volume}) below configured minimum (${config.minVolumeThreshold}).")
        }

        // 4. Max active signals & cooldown gates
        if (activeSignalsCount >= config.maxActiveSignals) {
            return waitSignal("Max active signals cap reached ($activeSignalsCount/${config.maxActiveSignals}).")
        }
        if (lastSymbolSignalEpochMs != null) {
            val elapsedMin = (nowEpochMs - lastSymbolSignalEpochMs) / 60_000L
            if (elapsedMin in 0 until config.signalCooldownMinutes) {
                return waitSignal("Signal cooldown active for ${instrument.symbol} (${elapsedMin}/${config.signalCooldownMinutes} min).")
            }
        }

        // Require non-null core deterministic indicators
        val ema9 = strict.ema9
        val ema21 = strict.ema21
        val rsi14 = strict.rsi14
        val macdHist = strict.macdHistogram
        val atr14 = strict.atr14
        val supertrendBull = strict.supertrendBullish

        if (ema9 == null || ema21 == null || rsi14 == null || macdHist == null || atr14 == null || supertrendBull == null) {
            return waitSignal("Core deterministic indicators incomplete due to insufficient historical bars.")
        }

        val price = latestCandle.close

        // Directional voting across pillars
        var bullTrend = 0
        var bearTrend = 0
        if (ema9 > ema21) bullTrend += 9 else if (ema9 < ema21) bearTrend += 9
        strict.ema50?.let { e50 ->
            if (price > e50 && ema21 > e50) bullTrend += 6
            else if (price < e50 && ema21 < e50) bearTrend += 6
        }
        strict.ema200?.let { e200 ->
            if (price > e200) bullTrend += 3 else if (price < e200) bearTrend += 3
        }
        if (supertrendBull) bullTrend += 5 else bearTrend += 5
        strict.adx14?.let { adx ->
            if (adx >= 20.0) {
                if (bullTrend > bearTrend) bullTrend += 2 else if (bearTrend > bullTrend) bearTrend += 2
            }
        }
        bullTrend = bullTrend.coerceAtMost(25)
        bearTrend = bearTrend.coerceAtMost(25)

        var bullMom = 0
        var bearMom = 0
        if (rsi14 in 52.0..76.0) bullMom += 7 else if (rsi14 in 24.0..48.0) bearMom += 7
        if (macdHist > 0.0) bullMom += 6 else if (macdHist < 0.0) bearMom += 6
        strict.stochRsi?.let { srsi ->
            if (srsi in 45.0..85.0) bullMom += 4 else if (srsi in 15.0..55.0) bearMom += 4
        }
        strict.momentum10?.let { mom ->
            if (mom > 0.0) bullMom += 3 else if (mom < 0.0) bearMom += 3
        }
        bullMom = bullMom.coerceAtMost(20)
        bearMom = bearMom.coerceAtMost(20)

        val isBullishCandidate = bullTrend >= bearTrend
        val isBearishCandidate = bearTrend > bullTrend

        // Detect sharp conflict between trend and momentum -> strict WAIT
        if (isBullishCandidate && (bullTrend < 12 || bearMom > bullMom + 4)) {
            return waitSignal("Conflicting trend vs momentum indicators (Bull Trend $bullTrend/25 vs Bear Momentum $bearMom/20).")
        }
        if (isBearishCandidate && (bearTrend < 12 || bullMom > bearMom + 4)) {
            return waitSignal("Conflicting trend vs momentum indicators (Bear Trend $bearTrend/25 vs Bull Momentum $bullMom/20).")
        }

        val directionBull = isBullishCandidate
        val trendPoints = if (directionBull) bullTrend else bearTrend
        val momentumPoints = if (directionBull) bullMom else bearMom

        // Volume confirmation (15 pts)
        var volumePoints = 0
        val rvol = strict.relativeVolume
        if (rvol != null) {
            volumePoints += when {
                rvol >= 1.5 -> 9
                rvol >= 1.15 -> 6
                rvol >= 0.9 -> 3
                else -> 0
            }
        }
        if (strict.volumeBreakout == true) volumePoints += 3
        strict.intradayVwap?.let { vwap ->
            if ((directionBull && price >= vwap) || (!directionBull && price <= vwap)) {
                volumePoints += 3
            }
        }
        volumePoints = volumePoints.coerceAtMost(15)

        // Price action confirmation (15 pts)
        var priceActionPoints = 0
        if (directionBull) {
            if (strict.breakoutDetected) priceActionPoints += 7
            strict.pivot?.let { if (price > it) priceActionPoints += 4 }
            if (strict.candlestickPatterns.any { it.contains("Bullish", true) || it.contains("Hammer", true) }) {
                priceActionPoints += 4
            } else if (latestCandle.close > latestCandle.open) {
                priceActionPoints += 2
            }
        } else {
            if (strict.breakdownDetected) priceActionPoints += 7
            strict.pivot?.let { if (price < it) priceActionPoints += 4 }
            if (strict.candlestickPatterns.any { it.contains("Bearish", true) || it.contains("Shooting", true) }) {
                priceActionPoints += 4
            } else if (latestCandle.close < latestCandle.open) {
                priceActionPoints += 2
            }
        }
        priceActionPoints = priceActionPoints.coerceAtMost(15)

        // Volatility confirmation (10 pts)
        var volatilityPoints = 0
        val atrPct = if (price > 0.0) (atr14 / price) * 100.0 else 0.0
        if (atrPct in 0.08..2.8) volatilityPoints += 5
        if (strict.volatilityExpansion == true) volatilityPoints += 3
        val bbUpper = strict.bollingerUpper
        val bbLower = strict.bollingerLower
        if (bbUpper != null && bbLower != null) {
            val mid = strict.bollingerMiddle ?: price
            if ((directionBull && price >= mid) || (!directionBull && price <= mid)) {
                volatilityPoints += 2
            }
        }
        volatilityPoints = volatilityPoints.coerceAtMost(10)

        // Risk/Reward calculation (15 pts)
        val riskUnit = max(atr14 * 1.15, price * 0.0025)
        val stopLoss: Double
        val t1: Double
        val t2: Double
        val t3: Double
        if (directionBull) {
            stopLoss = round2(max(0.05, price - riskUnit))
            t1 = round2(price + riskUnit * 1.5)
            t2 = round2(price + riskUnit * 2.2)
            t3 = round2(price + riskUnit * 3.0)
        } else {
            stopLoss = round2(price + riskUnit)
            t1 = round2(max(0.05, price - riskUnit * 1.5))
            t2 = round2(max(0.05, price - riskUnit * 2.2))
            t3 = round2(max(0.05, price - riskUnit * 3.0))
        }
        val riskDist = abs(price - stopLoss).coerceAtLeast(0.05)
        val rewardDist = abs(t2 - price)
        val rr = round2(rewardDist / riskDist)

        if (rr < config.minRiskReward) {
            return waitSignal("Risk/Reward ratio (${rr}:1) below configured minimum (${config.minRiskReward}:1).")
        }

        val riskRewardPoints = when {
            rr >= 2.2 -> 15
            rr >= 1.8 -> 12
            rr >= 1.5 -> 9
            else -> 4
        }

        val scoreBreakdown = SignalScoreComponents(
            trendPoints = trendPoints,
            momentumPoints = momentumPoints,
            volumePoints = volumePoints,
            priceActionPoints = priceActionPoints,
            volatilityPoints = volatilityPoints,
            riskRewardPoints = riskRewardPoints
        )
        val totalScore = scoreBreakdown.totalScore

        if (totalScore < config.minConfidenceScore) {
            return waitSignal(
                reason = "Rule confirmation score ($totalScore/100) below minimum threshold (${config.minConfidenceScore}/100).",
                scores = scoreBreakdown
            )
        }

        val action = when {
            directionBull && totalScore >= config.strongSignalThreshold -> FiveMinuteSignalAction.STRONG_BUY
            directionBull -> FiveMinuteSignalAction.BUY
            !directionBull && totalScore >= config.strongSignalThreshold -> FiveMinuteSignalAction.STRONG_SELL
            else -> FiveMinuteSignalAction.SELL
        }

        // Deduplication gate
        val dedupKey = buildDeduplicationKey(candleTs, instrument.symbol, action, config.strategyId)
        if (dedupKey in existingDeduplicationKeys) {
            return waitSignal(
                reason = "Duplicate signal suppressed for key $dedupKey (already emitted on this 5-minute candle).",
                scores = scoreBreakdown
            )
        }

        // Option contract mapping: strictly use ACTUAL option contract LTP — NEVER underlying spot price!
        var optionType = OptionContractType.NONE
        var strikePrice: Double? = null
        var expiryIst: String? = null
        var optionLtp: Double? = null
        var finalEntry = round2(price)
        var finalSl = stopLoss
        var finalT1 = t1
        var finalT2 = t2
        var finalT3 = t3

        if ((instrument.segment.supportsOptions || instrument.isFnoEligible) && optionChain != null && optionChain.strikes.isNotEmpty()) {
            val wantedType = if (directionBull) OptionContractType.CE else OptionContractType.PE
            val spot = optionChain.spotPrice ?: price
            val atmStrike = optionChain.strikes.minByOrNull { abs(it.strikePrice - spot) }
            val actualContractLtp = if (wantedType == OptionContractType.CE) atmStrike?.callLtp else atmStrike?.putLtp
            if (atmStrike != null && actualContractLtp != null && actualContractLtp > 0.0) {
                optionType = wantedType
                strikePrice = atmStrike.strikePrice
                expiryIst = optionChain.expiryDateIst
                optionLtp = round2(actualContractLtp)
                val optRisk = max(actualContractLtp * 0.16, 2.0)
                finalEntry = round2(actualContractLtp)
                finalSl = round2(max(0.05, actualContractLtp - optRisk))
                finalT1 = round2(actualContractLtp + optRisk * 1.5)
                finalT2 = round2(actualContractLtp + optRisk * 2.2)
                finalT3 = round2(actualContractLtp + optRisk * 3.0)
            } else {
                return waitSignal(
                    reason = "Option contract LTP unavailable for ATM ${wantedType.label}. Underlying spot is NEVER substituted as option LTP.",
                    scores = scoreBreakdown
                )
            }
        }

        val summary = buildString {
            append("${action.label} ${instrument.symbol}")
            if (optionType != OptionContractType.NONE && strikePrice != null) {
                append(" ${strikePrice.toInt()} ${optionType.label}")
            }
            append(" | Score $totalScore/100 ")
            append("(Trend $trendPoints/25, Mom $momentumPoints/20, Vol $volumePoints/15, PA $priceActionPoints/15, Volat $volatilityPoints/10, R:R $riskRewardPoints/15). ")
            append("EMA9=${round2(ema9)}, EMA21=${round2(ema21)}, RSI14=${round2(rsi14)}, MACD Hist=${round2(macdHist)}, ATR14=${round2(atr14)}")
            strict.intradayVwap?.let { append(", VWAP=${round2(it)}") }
            computedOptionSummary?.let { oc ->
                oc.pcr?.let { append(" | Option Chain PCR=${round2(it)}") }
                if (oc.totalCallOi != null || oc.totalPutOi != null) {
                    append(", OI=${oc.oiBiasLabel}")
                }
                if (oc.atmCallIv != null || oc.atmPutIv != null) {
                    append(", ATM IV CE=${oc.atmCallIv?.let { round2(it) } ?: "N/A"}%/PE=${oc.atmPutIv?.let { round2(it) } ?: "N/A"}%")
                }
            }
            append(".")
        }

        return FiveMinuteSignal(
            id = "sig_${instrument.symbol}_${candleTs}_${action.name}",
            deduplicationKey = dedupKey,
            strategyId = config.strategyId,
            instrument = instrument,
            segmentLabel = if (optionType != OptionContractType.NONE && !instrument.isIndex) {
                "NSE Equity Options (${optionType.label})"
            } else {
                instrument.segment.displayName
            },
            timeframe = timeframe,
            action = action,
            lifecycle = FiveMinuteSignalLifecycle.NEW,
            optionType = optionType,
            strikePrice = strikePrice,
            expiryDateIst = expiryIst,
            optionContractLtp = optionLtp,
            entryPrice = finalEntry,
            stopLoss = finalSl,
            target1 = finalT1,
            target2 = finalT2,
            target3 = finalT3,
            riskRewardRatio = rr,
            scoreComponents = scoreBreakdown,
            ruleConfirmationScore = totalScore,
            indicatorSnapshot = strict,
            dataQualityStatus = dataQualityStatus,
            dataSource = dataSource,
            candleTimestampEpochSec = candleTs,
            candleTimestampIst = candleIst,
            generatedAtEpochMs = nowEpochMs,
            generatedAtIst = nowIst,
            expiresAtEpochMs = expiresMs,
            expiresAtIst = expiresIst,
            explanation = summary,
            waitOrRejectionReason = null,
            optionChainSummary = computedOptionSummary
        )
    }

    /**
     * Deterministic lifecycle update based on latest verified price & timestamp.
     */
    fun updateSignalLifecycle(
        signal: FiveMinuteSignal,
        latestPrice: Double?,
        nowEpochMs: Long,
        isDataInvalidated: Boolean = false
    ): FiveMinuteSignal {
        if (signal.action == FiveMinuteSignalAction.WAIT) return signal
        if (signal.lifecycle in setOf(
                FiveMinuteSignalLifecycle.TARGET_2_HIT,
                FiveMinuteSignalLifecycle.STOP_LOSS_HIT,
                FiveMinuteSignalLifecycle.EXPIRED,
                FiveMinuteSignalLifecycle.INVALIDATED
            )
        ) {
            return signal
        }
        if (isDataInvalidated) {
            return signal.copy(lifecycle = FiveMinuteSignalLifecycle.INVALIDATED)
        }
        if (nowEpochMs >= signal.expiresAtEpochMs) {
            return signal.copy(lifecycle = FiveMinuteSignalLifecycle.EXPIRED)
        }
        val price = latestPrice ?: return signal
        val sl = signal.stopLoss ?: return signal
        val t1 = signal.target1 ?: return signal
        val t2 = signal.target2 ?: return signal

        val isLong = signal.optionType != OptionContractType.NONE ||
            signal.action == FiveMinuteSignalAction.BUY ||
            signal.action == FiveMinuteSignalAction.STRONG_BUY

        val nextLifecycle = if (isLong) {
            when {
                price <= sl -> FiveMinuteSignalLifecycle.STOP_LOSS_HIT
                price >= t2 -> FiveMinuteSignalLifecycle.TARGET_2_HIT
                price >= t1 -> FiveMinuteSignalLifecycle.TARGET_1_HIT
                signal.lifecycle == FiveMinuteSignalLifecycle.NEW -> FiveMinuteSignalLifecycle.ACTIVE
                else -> signal.lifecycle
            }
        } else {
            when {
                price >= sl -> FiveMinuteSignalLifecycle.STOP_LOSS_HIT
                price <= t2 -> FiveMinuteSignalLifecycle.TARGET_2_HIT
                price <= t1 -> FiveMinuteSignalLifecycle.TARGET_1_HIT
                signal.lifecycle == FiveMinuteSignalLifecycle.NEW -> FiveMinuteSignalLifecycle.ACTIVE
                else -> signal.lifecycle
            }
        }
        return signal.copy(lifecycle = nextLifecycle)
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
