package com.example.domain.analysis

import com.example.data.market.OptionChainRepository
import com.example.domain.model.DataFreshness
import com.example.domain.model.MarketQuote
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionContractType
import com.example.domain.model.TechnicalIndicators
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class SignalDirectionBias(val label: String) {
    BULLISH("BULLISH"),
    BEARISH("BEARISH"),
    NEUTRAL("NEUTRAL")
}

data class FactorContribution(
    val factorName: String,
    val score: Int,
    val maxScore: Int,
    val bias: SignalDirectionBias,
    val summary: String,
    val dataAvailable: Boolean = true
)

data class MultiFactorAnalysisResult(
    val symbol: String,
    val directionBias: SignalDirectionBias,
    val totalConfidenceScore: Int, // 0..100 explainable weighted composite (never guaranteed accuracy)
    val priceAction: FactorContribution,
    val optionsIntelligence: FactorContribution,
    val volumeIntelligence: FactorContribution,
    val marketStructure: FactorContribution,
    val orderFlowProxy: FactorContribution,
    val indicators: TechnicalIndicators?,
    val volatilityRegime: String,
    val trendStrengthLabel: String,
    val vwapRelationLabel: String,
    val breakoutStateLabel: String,
    val invalidationConditions: List<String>,
    val missingDataReasons: List<String>
) {
    val allFactors: List<FactorContribution>
        get() = listOf(priceAction, optionsIntelligence, volumeIntelligence, marketStructure, orderFlowProxy)
}

/**
 * Multi-Factor AI Market Analysis Engine (Research Only).
 *
 * Implements 5 transparent analytical modules strictly from verified DhanHQ data:
 * A. Price Action (trend structure, HH/LL, S/R levels, breakout/breakdown, VWAP relation)
 * B. Options Intelligence (PCR, strike-wise OI concentration, OI change, IV movement, ATM option strength)
 * C. Volume Intelligence (RVOL, volume expansion, price-volume confirmation, unusual activity)
 * D. Market Structure (trend strength ADX, volatility regime ATR%, momentum RSI/MACD, range/reversal)
 * E. Market Participation & Order-Flow Proxy (bid/ask imbalance, buy/sell qty imbalance, market depth imbalance)
 *    — explicitly labeled as a proxy; NEVER claims detection of individual institutional orders.
 *
 * Non-negotiable rules:
 * - Never fabricates indicators when candles/quotes are missing.
 * - Never advertises guaranteed accuracy or 99% win rates.
 * - Never assumes broker account balance.
 */
object SignalAnalysisEngine {

    fun analyzeInstrument(
        quote: MarketQuote,
        optionChain: OptionChainSnapshot? = null,
        optionChainRepository: OptionChainRepository? = null
    ): MultiFactorAnalysisResult {
        val missing = mutableListOf<String>()
        val ltp = quote.lastPrice
        if (quote.freshness != DataFreshness.REAL_TIME || ltp == null || ltp <= 0.0) {
            missing.add("Real-time DhanHQ quote unavailable for ${quote.instrument.symbol}")
        }
        val candles = quote.candles
        if (candles.size < 15) {
            missing.add("Insufficient verified OHLC candles (${candles.size} < 15 required)")
        }

        if (missing.isNotEmpty() || ltp == null) {
            val emptyFactor = { name: String, max: Int ->
                FactorContribution(name, 0, max, SignalDirectionBias.NEUTRAL, "Unavailable — awaiting verified DhanHQ data", false)
            }
            return MultiFactorAnalysisResult(
                symbol = quote.instrument.symbol,
                directionBias = SignalDirectionBias.NEUTRAL,
                totalConfidenceScore = 0,
                priceAction = emptyFactor("Price Action & VWAP", 25),
                optionsIntelligence = emptyFactor("Options Intelligence", 25),
                volumeIntelligence = emptyFactor("Volume Intelligence", 20),
                marketStructure = emptyFactor("Market Structure", 15),
                orderFlowProxy = emptyFactor("Market Participation & Order-Flow Proxy", 15),
                indicators = null,
                volatilityRegime = "Unavailable",
                trendStrengthLabel = "Unavailable",
                vwapRelationLabel = "Unavailable",
                breakoutStateLabel = "Unavailable",
                invalidationConditions = listOf("Verified real-time DhanHQ market data required before signal evaluation."),
                missingDataReasons = missing
            )
        }

        val indicators = TechnicalIndicatorEngine.analyzeAll(candles)

        // --- MODULE A: PRICE ACTION (Max 25 pts) ---
        val recent = candles.takeLast(6)
        val higherHighs = recent.size >= 4 && recent.last().high > recent[recent.size - 3].high
        val higherLows = recent.size >= 4 && recent.last().low > recent[recent.size - 3].low
        val lowerHighs = recent.size >= 4 && recent.last().high < recent[recent.size - 3].high
        val lowerLows = recent.size >= 4 && recent.last().low < recent[recent.size - 3].low

        val vwapRef = quote.averageTradedPrice?.takeIf { it > 0.0 } ?: indicators.vwap
        val aboveVwap = ltp > vwapRef
        val breakoutUp = ltp > indicators.resistance1 * 0.999
        val breakdownDown = ltp < indicators.support1 * 1.001

        val paBullPts = (if (higherHighs && higherLows) 8 else 0) +
            (if (aboveVwap) 7 else 0) +
            (if (indicators.ema9 > indicators.ema20) 5 else 0) +
            (if (breakoutUp || indicators.supertrendBullish) 5 else 0)
        val paBearPts = (if (lowerHighs && lowerLows) 8 else 0) +
            (if (!aboveVwap) 7 else 0) +
            (if (indicators.ema9 < indicators.ema20) 5 else 0) +
            (if (breakdownDown || !indicators.supertrendBullish) 5 else 0)

        val paBias = when {
            paBullPts >= paBearPts + 5 -> SignalDirectionBias.BULLISH
            paBearPts >= paBullPts + 5 -> SignalDirectionBias.BEARISH
            else -> SignalDirectionBias.NEUTRAL
        }
        val paScore = max(paBullPts, paBearPts).coerceIn(0, 25)
        val vwapLabel = if (aboveVwap) "Above VWAP (₹${round2(vwapRef)})" else "Below VWAP (₹${round2(vwapRef)})"
        val breakoutLabel = when {
            breakoutUp -> "Breakout above R1 (₹${round2(indicators.resistance1)})"
            breakdownDown -> "Breakdown below S1 (₹${round2(indicators.support1)})"
            else -> "Inside S1 (₹${round2(indicators.support1)}) – R1 (₹${round2(indicators.resistance1)})"
        }
        val paFactor = FactorContribution(
            factorName = "Price Action & VWAP",
            score = paScore,
            maxScore = 25,
            bias = paBias,
            summary = "${indicators.trendSummary} • $vwapLabel • $breakoutLabel"
        )

        // --- MODULE B: OPTIONS INTELLIGENCE (Max 25 pts) ---
        val ocFactor = evaluateOptionsIntelligence(optionChain, optionChainRepository, paBias)

        // --- MODULE C: VOLUME INTELLIGENCE (Max 20 pts) ---
        val rvol = indicators.volumeRatio
        val lastCandle = candles.last()
        val bullCandle = lastCandle.close >= lastCandle.open
        val volScore = when {
            rvol >= 1.8 -> 20
            rvol >= 1.35 -> 16
            rvol >= 1.05 -> 11
            rvol >= 0.8 -> 6
            else -> 2
        }
        val volBias = when {
            rvol < 0.9 -> SignalDirectionBias.NEUTRAL
            bullCandle -> SignalDirectionBias.BULLISH
            else -> SignalDirectionBias.BEARISH
        }
        val volFactor = FactorContribution(
            factorName = "Volume Intelligence",
            score = volScore,
            maxScore = 20,
            bias = volBias,
            summary = "RVOL ${round2(rvol)}x • ${
                when {
                    rvol >= 1.6 -> "Unusual volume expansion confirming move"
                    rvol >= 1.2 -> "Healthy volume confirmation"
                    else -> "Subdued relative volume"
                }
            }"
        )

        // --- MODULE D: MARKET STRUCTURE (Max 15 pts) ---
        val atrPct = if (ltp > 0.0) (indicators.atr14 / ltp) * 100.0 else 0.0
        val volRegime = when {
            atrPct > 2.2 -> "High Volatility (ATR ${round2(atrPct)}%)"
            atrPct >= 0.45 -> "Balanced Volatility (ATR ${round2(atrPct)}%)"
            else -> "Compressed / Low Volatility (ATR ${round2(atrPct)}%)"
        }
        val trendStrength = when {
            indicators.adx14 >= 28.0 -> "Strong Trend (ADX ${round2(indicators.adx14)})"
            indicators.adx14 >= 18.0 -> "Developing Trend (ADX ${round2(indicators.adx14)})"
            else -> "Range / Sideways (ADX ${round2(indicators.adx14)})"
        }
        val structBias = when {
            indicators.rsi14 >= 55.0 && indicators.macdHistogram > 0.0 -> SignalDirectionBias.BULLISH
            indicators.rsi14 <= 45.0 && indicators.macdHistogram < 0.0 -> SignalDirectionBias.BEARISH
            else -> SignalDirectionBias.NEUTRAL
        }
        val structScore = ((if (indicators.adx14 >= 20.0) 6 else 2) +
            (if (structBias != SignalDirectionBias.NEUTRAL) 5 else 1) +
            (if (atrPct in 0.35..2.2) 4 else 1)).coerceIn(0, 15)
        val structFactor = FactorContribution(
            factorName = "Market Structure",
            score = structScore,
            maxScore = 15,
            bias = structBias,
            summary = "$trendStrength • RSI ${round2(indicators.rsi14)} • $volRegime"
        )

        // --- MODULE E: MARKET PARTICIPATION & ORDER-FLOW PROXY (Max 15 pts) ---
        val orderFlowFactor = evaluateOrderFlowProxy(quote)

        // --- DIRECTIONAL ALIGNMENT & EXPLAINABLE CONFIDENCE ---
        val factors = listOf(paFactor, ocFactor, volFactor, structFactor, orderFlowFactor)
        val bullWeight = factors.filter { it.bias == SignalDirectionBias.BULLISH }.sumOf { it.score }
        val bearWeight = factors.filter { it.bias == SignalDirectionBias.BEARISH }.sumOf { it.score }

        val overallBias = when {
            bullWeight >= bearWeight + 12 && paBias != SignalDirectionBias.BEARISH -> SignalDirectionBias.BULLISH
            bearWeight >= bullWeight + 12 && paBias != SignalDirectionBias.BULLISH -> SignalDirectionBias.BEARISH
            else -> SignalDirectionBias.NEUTRAL
        }

        // Only aligned factors add positive weight; opposing factors penalize confidence honestly
        val alignedScore = when (overallBias) {
            SignalDirectionBias.BULLISH -> bullWeight - (bearWeight / 2)
            SignalDirectionBias.BEARISH -> bearWeight - (bullWeight / 2)
            SignalDirectionBias.NEUTRAL -> 0
        }
        // Normalize when option chain isn't applicable (e.g., cash equity without option chain)
        val availableMax = factors.filter { it.dataAvailable }.sumOf { it.maxScore }.coerceAtLeast(1)
        val normalizedConfidence = if (overallBias == SignalDirectionBias.NEUTRAL) {
            0
        } else {
            ((alignedScore.toDouble() / availableMax.toDouble()) * 100.0).roundToInt().coerceIn(0, 92)
        }

        val invalidations = buildList {
            if (overallBias == SignalDirectionBias.BULLISH) {
                add("Close below VWAP (₹${round2(vwapRef)}) or Support S1 (₹${round2(indicators.support1)})")
                if (optionChain?.pcr != null) add("PCR breakdown below 0.85 or heavy Call OI writing at ATM")
            } else if (overallBias == SignalDirectionBias.BEARISH) {
                add("Close above VWAP (₹${round2(vwapRef)}) or Resistance R1 (₹${round2(indicators.resistance1)})")
                if (optionChain?.pcr != null) add("PCR surge above 1.15 or Put OI buildup defending ATM")
            } else {
                add("Conflicting multi-factor structure — wait for directional alignment")
            }
            add("Any DhanHQ feed disconnection, token expiration, or stale timestamp (>180s)")
        }

        return MultiFactorAnalysisResult(
            symbol = quote.instrument.symbol,
            directionBias = overallBias,
            totalConfidenceScore = normalizedConfidence,
            priceAction = paFactor,
            optionsIntelligence = ocFactor,
            volumeIntelligence = volFactor,
            marketStructure = structFactor,
            orderFlowProxy = orderFlowFactor,
            indicators = indicators,
            volatilityRegime = volRegime,
            trendStrengthLabel = trendStrength,
            vwapRelationLabel = vwapLabel,
            breakoutStateLabel = breakoutLabel,
            invalidationConditions = invalidations,
            missingDataReasons = emptyList()
        )
    }

    private fun evaluateOptionsIntelligence(
        chain: OptionChainSnapshot?,
        repo: OptionChainRepository?,
        priceBias: SignalDirectionBias
    ): FactorContribution {
        if (chain == null || chain.freshness != DataFreshness.REAL_TIME || chain.strikes.isEmpty()) {
            return FactorContribution(
                factorName = "Options Intelligence",
                score = 0,
                maxScore = 25,
                bias = SignalDirectionBias.NEUTRAL,
                summary = "Option chain not available for this instrument",
                dataAvailable = false
            )
        }
        val summary = repo?.computeAnalyticsSummary(chain)
        val pcr = chain.pcr
        val pcrBull = pcr != null && pcr >= 1.05
        val pcrBear = pcr != null && pcr <= 0.85
        val oiLabel = summary?.oiBuildupLabel ?: chain.buildupSummary.label
        val oiBull = oiLabel.contains("Bullish", true) || oiLabel.contains("Long Buildup", true) || oiLabel.contains("Short Covering", true)
        val oiBear = oiLabel.contains("Bearish", true) || oiLabel.contains("Short Buildup", true) || oiLabel.contains("Long Unwinding", true)

        val bullPts = (if (pcrBull) 10 else 0) + (if (oiBull) 10 else 0) + (if (priceBias == SignalDirectionBias.BULLISH && (pcrBull || oiBull)) 5 else 0)
        val bearPts = (if (pcrBear) 10 else 0) + (if (oiBear) 10 else 0) + (if (priceBias == SignalDirectionBias.BEARISH && (pcrBear || oiBear)) 5 else 0)

        val bias = when {
            bullPts >= bearPts + 5 -> SignalDirectionBias.BULLISH
            bearPts >= bullPts + 5 -> SignalDirectionBias.BEARISH
            else -> SignalDirectionBias.NEUTRAL
        }
        val score = max(bullPts, bearPts).coerceIn(0, 25)
        val pcrTxt = pcr?.let { "PCR ${round2(it)}" } ?: "PCR N/A"
        val ivTxt = summary?.ivMovementLabel ?: "IV N/A"
        return FactorContribution(
            factorName = "Options Intelligence",
            score = score,
            maxScore = 25,
            bias = bias,
            summary = "$pcrTxt • $oiLabel • $ivTxt",
            dataAvailable = true
        )
    }

    /**
     * Market Participation & Order-Flow Proxy (explicitly labeled as proxy; never claims individual institutional order detection).
     */
    private fun evaluateOrderFlowProxy(quote: MarketQuote): FactorContribution {
        val buyQ = quote.buyQuantity ?: quote.bestBidQty
        val sellQ = quote.sellQuantity ?: quote.bestAskQty
        if (buyQ == null || sellQ == null || (buyQ == 0L && sellQ == 0L)) {
            return FactorContribution(
                factorName = "Market Participation & Order-Flow Proxy",
                score = 0,
                maxScore = 15,
                bias = SignalDirectionBias.NEUTRAL,
                summary = "Depth / Buy-Sell quantity proxy unavailable in current snapshot",
                dataAvailable = false
            )
        }
        val total = (buyQ + sellQ).coerceAtLeast(1L).toDouble()
        val buyRatio = buyQ.toDouble() / total
        val sellRatio = sellQ.toDouble() / total
        val spreadOk = quote.bestBidPrice == null || quote.bestAskPrice == null ||
            quote.bestBidPrice <= 0.0 || ((quote.bestAskPrice - quote.bestBidPrice) / quote.bestBidPrice) <= 0.015

        val bias = when {
            buyRatio >= 0.57 -> SignalDirectionBias.BULLISH
            sellRatio >= 0.57 -> SignalDirectionBias.BEARISH
            else -> SignalDirectionBias.NEUTRAL
        }
        val imbalanceStrength = abs(buyRatio - 0.5) * 2.0 // 0..1
        val rawScore = (imbalanceStrength * 12.0).roundToInt() + (if (spreadOk) 3 else 0)
        val score = if (bias == SignalDirectionBias.NEUTRAL) 3 else rawScore.coerceIn(0, 15)

        return FactorContribution(
            factorName = "Market Participation & Order-Flow Proxy",
            score = score,
            maxScore = 15,
            bias = bias,
            summary = "Order-book proxy: Buy ${(buyRatio * 100).roundToInt()}% vs Sell ${(sellRatio * 100).roundToInt()}% (${if (spreadOk) "tight spread" else "wide spread"})",
            dataAvailable = true
        )
    }

    /**
     * Volatility-adjusted Risk / Reward & Level calculation from verified LTP + ATR (or option premium).
     * Never assumes user broker balance.
     */
    fun computeRiskLevels(
        entryPrice: Double,
        atr: Double,
        isLong: Boolean,
        isOptionPremium: Boolean = false
    ): RiskLevelPlan {
        val safeAtr = if (isOptionPremium) {
            max(entryPrice * 0.14, 2.0)
        } else {
            max(atr * 1.15, entryPrice * 0.004)
        }
        val entryLow = round2(entryPrice * if (isOptionPremium) 0.99 else 0.9985)
        val entryHigh = round2(entryPrice * if (isOptionPremium) 1.01 else 1.0015)

        val sl = if (isLong) round2(max(0.5, entryPrice - safeAtr)) else round2(entryPrice + safeAtr)
        val riskDist = abs(entryPrice - sl).coerceAtLeast(0.5)
        val t1 = if (isLong) round2(entryPrice + riskDist * 1.6) else round2(max(0.5, entryPrice - riskDist * 1.6))
        val t2 = if (isLong) round2(entryPrice + riskDist * 2.6) else round2(max(0.5, entryPrice - riskDist * 2.6))
        val rr = ((abs(t1 - entryPrice) / riskDist) * 100.0).roundToInt() / 100.0

        val slPct = ((riskDist / entryPrice) * 100.0 * 100.0).roundToInt() / 100.0
        val volRiskNote = when {
            slPct > 18.0 -> "High premium volatility ($slPct% SL distance) — reduce position size"
            slPct > 2.0 && !isOptionPremium -> "Elevated volatility ($slPct% SL distance)"
            else -> "Volatility-adjusted SL ($slPct% distance • position sizing left to trader)"
        }

        return RiskLevelPlan(
            entryLow = entryLow,
            entryHigh = entryHigh,
            stopLoss = sl,
            target1 = t1,
            target2 = t2,
            riskRewardRatio = rr,
            stopLossDistancePct = slPct,
            volatilityRiskEstimate = volRiskNote
        )
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}

data class RiskLevelPlan(
    val entryLow: Double,
    val entryHigh: Double,
    val stopLoss: Double,
    val target1: Double,
    val target2: Double,
    val riskRewardRatio: Double,
    val stopLossDistancePct: Double,
    val volatilityRiskEstimate: String
)
