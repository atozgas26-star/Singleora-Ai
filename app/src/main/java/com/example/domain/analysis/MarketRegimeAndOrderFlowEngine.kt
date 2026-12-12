package com.example.domain.analysis

import com.example.domain.model.DataFreshness
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.FuturesContract
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketRegimeType
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OrderFlowTelemetry
import com.example.domain.model.TechnicalIndicators
import java.util.Locale
import kotlin.math.abs

data class PriceActionAssessment(
    val scoreOutOf10: Int,
    val structureSummary: String,
    val hasBreakoutAcceptance: Boolean,
    val hasLiquidityTrapRisk: Boolean,
    val multiTimeframeAligned: Boolean
)

/**
 * Classifies the active Indian market regime (9 distinct states), evaluates non-redundant
 * price-action structure, and surfaces genuine Level-2 order flow ONLY when supplied by feed.
 */
object MarketRegimeAndOrderFlowEngine {

    fun detectRegime(
        quote: MarketQuote?,
        indicators: TechnicalIndicators?,
        optionChain: OptionChainSnapshot?,
        eventShield: EventShieldStatus?
    ): MarketRegimeType {
        if (eventShield?.isPausedForNewSignals == true) return MarketRegimeType.EVENT_RISK_PAUSE
        if (quote == null || quote.freshness == DataFreshness.UNAVAILABLE || quote.lastPrice == null || indicators == null) {
            return MarketRegimeType.DATA_UNAVAILABLE
        }
        val spot = quote.lastPrice
        val atrPct = if (spot > 0.0) (indicators.atr14 / spot) * 100.0 else 0.0
        val vix = optionChain?.indiaVix

        if ((vix != null && vix > 26.0) || atrPct > 4.2) {
            return MarketRegimeType.HIGH_VOLATILITY_INSTABILITY
        }
        if ((quote.volume ?: 0L) in 1L..25_000L && !quote.instrument.isIndex) {
            return MarketRegimeType.LOW_LIQUIDITY_SESSION
        }

        val nearResistance = abs(spot - indicators.resistance1) <= indicators.atr14 * 0.65
        val nearSupport = abs(spot - indicators.support1) <= indicators.atr14 * 0.65
        if ((nearResistance && indicators.rsi14 >= 68.0) || (nearSupport && indicators.rsi14 <= 32.0)) {
            return MarketRegimeType.REVERSAL_ZONE
        }

        val bbWidthPct = if (indicators.bollingerMiddle > 0.0) {
            ((indicators.bollingerUpper - indicators.bollingerLower) / indicators.bollingerMiddle) * 100.0
        } else 0.0
        if (bbWidthPct > 3.2 && indicators.volumeRatio >= 1.35 &&
            (spot > indicators.resistance1 || spot < indicators.support1)
        ) {
            return MarketRegimeType.BREAKOUT_EXPANSION
        }

        if (indicators.adx14 >= 24.0 && indicators.supertrendBullish && spot > indicators.ema20 && indicators.ema9 > indicators.ema20) {
            return MarketRegimeType.STRONG_UPTREND
        }
        if (indicators.adx14 >= 24.0 && !indicators.supertrendBullish && spot < indicators.ema20 && indicators.ema9 < indicators.ema20) {
            return MarketRegimeType.STRONG_DOWNTREND
        }
        return MarketRegimeType.SIDEWAYS_CHOP
    }

    fun evaluatePriceActionQuality(
        candles: List<OhlcCandle>,
        indicators: TechnicalIndicators,
        isBullishSetup: Boolean,
        higherTimeframeQuote: MarketQuote?
    ): PriceActionAssessment {
        if (candles.size < 15) {
            return PriceActionAssessment(
                scoreOutOf10 = 0,
                structureSummary = "Insufficient candle history for price-action structure",
                hasBreakoutAcceptance = false,
                hasLiquidityTrapRisk = true,
                multiTimeframeAligned = false
            )
        }
        val recent = candles.takeLast(12)
        val last = recent.last()
        val prevRangeHigh = recent.dropLast(1).maxOf { it.high }
        val prevRangeLow = recent.dropLast(1).minOf { it.low }
        val body = abs(last.close - last.open)
        val totalRange = (last.high - last.low).coerceAtLeast(0.01)
        val upperWick = last.high - maxOf(last.open, last.close)
        val lowerWick = minOf(last.open, last.close) - last.low

        // Trap detection: long wick rejection against breakout direction (liquidity sweep / trap)
        val hasTrap = if (isBullishSetup) {
            last.high > prevRangeHigh && last.close < prevRangeHigh && (upperWick / totalRange) > 0.45
        } else {
            last.low < prevRangeLow && last.close > prevRangeLow && (lowerWick / totalRange) > 0.45
        }

        val breakoutAcceptance = if (isBullishSetup) {
            last.close > prevRangeHigh && (body / totalRange) >= 0.40 && last.close > indicators.vwap
        } else {
            last.close < prevRangeLow && (body / totalRange) >= 0.40 && last.close < indicators.vwap
        }

        val mtfAligned = if (higherTimeframeQuote != null && higherTimeframeQuote.candles.size >= 15 && higherTimeframeQuote.lastPrice != null) {
            val htf = TechnicalIndicatorEngine.analyzeAll(higherTimeframeQuote.candles)
            if (isBullishSetup) htf.supertrendBullish && higherTimeframeQuote.lastPrice >= htf.ema20
            else !htf.supertrendBullish && higherTimeframeQuote.lastPrice <= htf.ema20
        } else true // When higher TF equals daily/only available, do not fabricate divergence

        var pts = 5
        if (breakoutAcceptance) pts += 3
        if (!hasTrap) pts += 1 else pts -= 3
        if (mtfAligned) pts += 1 else pts -= 2

        val summary = buildString {
            append(if (breakoutAcceptance) "Confirmed structural acceptance" else "Within prior range / pullback")
            if (hasTrap) append(" • Liquidity sweep trap risk detected")
            if (!mtfAligned) append(" • Higher-TF opposing bias")
        }

        return PriceActionAssessment(
            scoreOutOf10 = pts.coerceIn(0, 10),
            structureSummary = summary,
            hasBreakoutAcceptance = breakoutAcceptance,
            hasLiquidityTrapRisk = hasTrap,
            multiTimeframeAligned = mtfAligned
        )
    }

    fun evaluateOrderFlow(
        spotPrice: Double?,
        vwap: Double?,
        strike: OptionChainStrike? = null,
        isCall: Boolean = true,
        futures: FuturesContract? = null
    ): OrderFlowTelemetry {
        val bidQty = when {
            strike != null -> if (isCall) strike.callBidQty else strike.putBidQty
            futures != null -> futures.bidQty
            else -> null
        }
        val askQty = when {
            strike != null -> if (isCall) strike.callAskQty else strike.putAskQty
            futures != null -> futures.askQty
            else -> null
        }
        val vwapDistPct = if (spotPrice != null && vwap != null && vwap > 0.0) {
            ((spotPrice - vwap) / vwap) * 100.0
        } else null

        if (bidQty == null || askQty == null || bidQty <= 0L || askQty <= 0L) {
            return OrderFlowTelemetry(
                isAvailable = false,
                statusLabel = "ORDER FLOW DATA UNAVAILABLE",
                bidQty = bidQty,
                askQty = askQty,
                imbalanceRatio = null,
                aggressiveDelta = null,
                volumeDelta = null,
                vwapDistancePct = vwapDistPct,
                liquiditySweepDetected = false,
                absorptionZoneLabel = null,
                interpretation = "Level-2 order book / aggressive tick delta not supplied by current feed. Never fabricated."
            )
        }

        val total = (bidQty + askQty).toDouble().coerceAtLeast(1.0)
        val imbalance = bidQty.toDouble() / askQty.toDouble().coerceAtLeast(1.0)
        val delta = bidQty - askQty
        val aggressiveDeltaPct = (delta.toDouble() / total) * 100.0
        val absorption = when {
            imbalance >= 1.65 -> "Bid Absorption / Buyer Depth Dominance (${String.format(Locale.US, "%.2f", imbalance)}x)"
            imbalance <= 0.60 -> "Ask Absorption / Seller Supply Wall (${String.format(Locale.US, "%.2f", imbalance)}x)"
            else -> "Balanced Book (${String.format(Locale.US, "%.2f", imbalance)}x)"
        }

        return OrderFlowTelemetry(
            isAvailable = true,
            statusLabel = "LIVE ORDER FLOW VERIFIED",
            bidQty = bidQty,
            askQty = askQty,
            imbalanceRatio = imbalance,
            aggressiveDelta = aggressiveDeltaPct,
            volumeDelta = delta,
            vwapDistancePct = vwapDistPct,
            liquiditySweepDetected = false,
            absorptionZoneLabel = absorption,
            interpretation = "$absorption | Net Book Delta: ${if (delta >= 0) "+" else ""}$delta qty"
        )
    }

    fun checkMissedEntry(
        currentPrice: Double?,
        entryLow: Double?,
        entryHigh: Double?,
        maxAcceptableEntry: Double?,
        isLongDirection: Boolean
    ): Boolean {
        if (currentPrice == null || entryLow == null || entryHigh == null || maxAcceptableEntry == null) return false
        return if (isLongDirection) {
            currentPrice > maxAcceptableEntry
        } else {
            currentPrice < maxAcceptableEntry
        }
    }
}
