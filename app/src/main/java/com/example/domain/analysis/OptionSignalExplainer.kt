package com.example.domain.analysis

import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.DashboardOptionStatus
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.ExplanationLayer
import com.example.domain.model.ExplanationPoint
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.MarketQuote
import com.example.domain.model.NextBestOptionInsight
import com.example.domain.model.OptionContractType
import com.example.domain.model.TwelvePointOptionExplanation
import com.example.domain.time.IndianMarketClock
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Generates a simple-language, 12-point structured Option Signal Breakdown separating:
 * - Verified Market Data
 * - Mathematical Calculations
 * - AI Interpretation
 * Strictly prints DATA UNAVAILABLE whenever any live market metric is absent.
 */
object OptionSignalExplainer {

    const val UNAVAILABLE = "DATA UNAVAILABLE"

    fun buildTwelvePointExplanation(
        insight: NextBestOptionInsight,
        evaluation: IndexOptionEvaluation?,
        spotQuote: MarketQuote?,
        eventShieldStatus: EventShieldStatus?,
        aiNarrativeOverlay: String? = null,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): TwelvePointOptionExplanation {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val spot = spotQuote?.lastPrice ?: evaluation?.spotPrice
        val spotStr = spot?.let { "₹${fmt(it)}" } ?: UNAVAILABLE
        val optTypeStr = if (insight.optionType != OptionContractType.NONE) insight.optionType.label else UNAVAILABLE
        val strikeStr = insight.strikePrice?.let { "${it.roundToInt()}" } ?: UNAVAILABLE
        val expiryStr = insight.expiryDateIst.ifBlank { UNAVAILABLE }

        val ind = if (spotQuote != null && spotQuote.candles.size >= 15) {
            TechnicalIndicatorEngine.analyzeAll(spotQuote.candles)
        } else {
            insight.validatedSignal?.indicators
        }

        val volumeStr = evaluation?.selectedVolume?.toString() ?: UNAVAILABLE
        val oiStr = evaluation?.selectedOi?.toString() ?: UNAVAILABLE
        val chgOiStr = evaluation?.selectedChangeInOi?.toString() ?: UNAVAILABLE
        val pcrStr = evaluation?.selectedPcr?.let { fmt(it) } ?: UNAVAILABLE
        val ivStr = evaluation?.selectedIv?.let { "${fmt(it)}%" } ?: UNAVAILABLE
        val spreadStr = evaluation?.selectedSpreadPct?.let { "${fmt(it)}%" } ?: UNAVAILABLE

        val entryStr = if (insight.entryLow != null && insight.entryHigh != null) {
            "₹${fmt(insight.entryLow)} – ₹${fmt(insight.entryHigh)}"
        } else UNAVAILABLE
        val slStr = insight.stopLoss?.let { "₹${fmt(it)}" } ?: UNAVAILABLE
        val targetsStr = if (insight.target1 != null && insight.target2 != null && insight.target3 != null) {
            "T1 ₹${fmt(insight.target1)}, T2 ₹${fmt(insight.target2)}, T3 ₹${fmt(insight.target3)}"
        } else UNAVAILABLE
        val rrStr = insight.riskReward?.let { "1:${fmt(it)}" } ?: UNAVAILABLE

        val points = listOf(
            ExplanationPoint(
                number = 1,
                title = "1. Index Selected & Comparison Scope",
                layer = ExplanationLayer.VERIFIED_DATA,
                detail = "Compared ${IndianMarketCatalog.optionIndices.joinToString(", ")}. Current lead index: ${insight.indexName} | Spot: $spotStr | Status: ${insight.status.label}."
            ),
            ExplanationPoint(
                number = 2,
                title = "2. Spot Trend & Market Structure",
                layer = ExplanationLayer.MATHEMATICS,
                detail = if (ind != null && spot != null) {
                    "Spot $spotStr vs EMA20 ₹${fmt(ind.ema20)}, VWAP ₹${fmt(ind.vwap)}, Supertrend ${if (ind.supertrendBullish) "BULLISH" else "BEARISH"} (₹${fmt(ind.supertrendValue)}). Summary: ${ind.trendSummary}."
                } else {
                    "Spot/Candles: $UNAVAILABLE — cannot verify EMA/VWAP/Supertrend trend."
                }
            ),
            ExplanationPoint(
                number = 3,
                title = "3. Support & Resistance Levels",
                layer = ExplanationLayer.MATHEMATICS,
                detail = if (ind != null) {
                    "Pivot ₹${fmt(ind.pivot)} | Support S1=₹${fmt(ind.support1)}, S2=₹${fmt(ind.support2)} | Resistance R1=₹${fmt(ind.resistance1)}, R2=₹${fmt(ind.resistance2)}."
                } else {
                    "Support/Resistance: $UNAVAILABLE."
                }
            ),
            ExplanationPoint(
                number = 4,
                title = "4. CE vs PE Direction Decision",
                layer = ExplanationLayer.AI_INTERPRETATION,
                detail = when (insight.optionType) {
                    OptionContractType.CE -> "CE BUY favored because spot holds bullish Supertrend/EMA/momentum alignment."
                    OptionContractType.PE -> "PE BUY favored because spot trades below bearish trend & momentum thresholds."
                    OptionContractType.NONE -> "Direction: $UNAVAILABLE / NEUTRAL — mixed indicators, no directional trade."
                }
            ),
            ExplanationPoint(
                number = 5,
                title = "5. Strike Price & Moneyness Choice",
                layer = ExplanationLayer.VERIFIED_DATA,
                detail = "Selected Strike: $strikeStr $optTypeStr (${evaluation?.suggestedMoneyness?.label ?: UNAVAILABLE}) vs Spot $spotStr."
            ),
            ExplanationPoint(
                number = 6,
                title = "6. Contract Expiry Schedule (IST)",
                layer = ExplanationLayer.VERIFIED_DATA,
                detail = "Authoritative IST Expiry: $expiryStr | Signal Validity: ${insight.validityIst}."
            ),
            ExplanationPoint(
                number = 7,
                title = "7. Option Liquidity, Volume & OI",
                layer = ExplanationLayer.VERIFIED_DATA,
                detail = "Volume: $volumeStr | Open Interest: $oiStr | Change in OI: $chgOiStr | PCR: $pcrStr."
            ),
            ExplanationPoint(
                number = 8,
                title = "8. Bid/Ask Spread & Implied Volatility",
                layer = ExplanationLayer.VERIFIED_DATA,
                detail = "Bid/Ask Spread: $spreadStr | Implied Volatility (IV): $ivStr. Live option premiums are never fabricated when feed is absent."
            ),
            ExplanationPoint(
                number = 9,
                title = "9. Entry Range, Stop-Loss & Risk/Reward",
                layer = ExplanationLayer.MATHEMATICS,
                detail = "Entry Zone: $entryStr | Stop-Loss: $slStr | Targets: $targetsStr | Risk/Reward: $rrStr."
            ),
            ExplanationPoint(
                number = 10,
                title = "10. Indicators, Momentum & Volume Ratios",
                layer = ExplanationLayer.MATHEMATICS,
                detail = if (ind != null) {
                    "RSI(14)=${fmt(ind.rsi14)}, MACD Hist=${fmt(ind.macdHistogram)}, ADX(14)=${fmt(ind.adx14)}, ATR(14)=₹${fmt(ind.atr14)}, Volume Ratio=${fmt(ind.volumeRatio)}x."
                } else {
                    "Calculated Indicators: $UNAVAILABLE."
                }
            ),
            ExplanationPoint(
                number = 11,
                title = "11. Clear Signal Invalidation & Exit Rule",
                layer = ExplanationLayer.AI_INTERPRETATION,
                detail = if (insight.status == DashboardOptionStatus.SIGNAL_READY && insight.stopLoss != null) {
                    "Setup invalidates immediately if option premium hits SL ₹${fmt(insight.stopLoss)} or spot breaks ${if (insight.optionType == OptionContractType.CE) "below S1 / Supertrend flips Bearish" else "above R1 / Supertrend flips Bullish"}. EXIT alerts only (no auto-trading)."
                } else {
                    "Current Gate: ${insight.statusReason}. Event Shield: ${eventShieldStatus?.riskLevel?.label ?: UNAVAILABLE}."
                }
            ),
            ExplanationPoint(
                number = 12,
                title = "12. Simple Language Summary & Risk Disclaimer",
                layer = ExplanationLayer.AI_INTERPRETATION,
                detail = buildString {
                    if (!aiNarrativeOverlay.isNullOrBlank()) {
                        append(aiNarrativeOverlay.trim())
                    } else if (insight.status == DashboardOptionStatus.SIGNAL_READY) {
                        append("Simple view: ${insight.indexName} $strikeStr $optTypeStr passed all 16 safety checks with ${insight.confidenceScore}% confidence. Always verify live broker quote before deciding; options carry rapid theta & capital risk.")
                    } else {
                        append("Simple view: ${AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE} Reason: ${insight.statusReason}")
                    }
                }
            )
        )

        val banner = if (insight.status == DashboardOptionStatus.SIGNAL_READY) {
            "Verified Data Timestamp: ${insight.marketDataTimestampIst} | Confidence: ${insight.confidenceScore}%"
        } else {
            "Strict Non-Fabrication Mode: Missing live chain fields display '$UNAVAILABLE'. Data TS: ${insight.marketDataTimestampIst}"
        }

        return TwelvePointOptionExplanation(
            contractTitle = "${insight.indexName} $strikeStr $optTypeStr".trim(),
            dataStatusBanner = banner,
            points = points,
            generatedAtIst = nowIst
        )
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
