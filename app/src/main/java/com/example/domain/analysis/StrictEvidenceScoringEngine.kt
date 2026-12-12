package com.example.domain.analysis

import com.example.domain.config.SignaloraFeatureFlags
import com.example.domain.model.CapitalProtectionConfig
import com.example.domain.model.CapitalProtectionStatus
import com.example.domain.model.CostAndSizeEstimate
import com.example.domain.model.DataFreshness
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.EvidenceCategoryScore
import com.example.domain.model.EvidenceScoreBreakdown
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketRegimeType
import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.OrderFlowTelemetry
import com.example.domain.model.SignalConfirmationStage
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.domain.model.TradeActionType
import com.example.domain.time.IndianMarketClock
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 1. Computes Capital Protection Risk Locks (daily loss cap, max trades/day, consecutive losses, emergency stop).
 * 2. Estimates statutory Indian charges (Brokerage, STT, Exchange Txn, SEBI fee, Stamp, GST) & slippage.
 * 3. Computes strict 0-100 Evidence Quality Score (requiring >= 99/100 for ENTER WINDOW).
 */
object StrictEvidenceScoringEngine {

    fun evaluateCapitalProtectionStatus(
        config: CapitalProtectionConfig,
        records: List<SignalRecordDoc>,
        manualTradesTodayCount: Int = 0,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): CapitalProtectionStatus {
        val safeCapital = config.capitalInr.coerceAtLeast(1_000.0)
        val todayRecords = records.filter { IndianMarketClock.isTodayIst(it.generatedAtIst, nowEpochMillis) }
        val tradesToday = max(todayRecords.size, manualTradesTodayCount)

        var realizedLossInr = 0.0
        var slStreak = 0
        for (rec in todayRecords) {
            val st = rec.statusEnum()
            if (st == SignalStatus.STOP_LOSS_HIT) {
                slStreak++
                val riskInr = safeCapital * (rec.plannedRiskPct ?: config.riskPerTradePct) / 100.0
                realizedLossInr += riskInr
            } else if (st.isSuccessOutcome()) {
                slStreak = 0
            }
        }

        val dailyLossPct = (realizedLossInr / safeCapital) * 100.0
        val maxAllowedRiskInr = (safeCapital * config.riskPerTradePct) / 100.0
        val maxPositionValueInr = (safeCapital * config.maxPositionSizePct) / 100.0

        val lockReason = when {
            config.emergencyStopActive -> "EMERGENCY STOP ACTIVE — All new setups paused until reset in Guardian Settings."
            dailyLossPct >= config.maxDailyLossPct ->
                "RISK LOCK: Daily loss limit reached (${fmt(dailyLossPct)}% / ${fmt(config.maxDailyLossPct)}%)."
            slStreak >= config.maxConsecutiveLosses ->
                "RISK LOCK: $slStreak consecutive losses reached (cap ${config.maxConsecutiveLosses}). No revenge or martingale entries."
            tradesToday >= config.maxTradesPerDay ->
                "RISK LOCK: Max trades/day reached ($tradesToday / ${config.maxTradesPerDay})."
            else -> null
        }

        val summary = lockReason ?: "Protected: Max risk ₹${fmt0(maxAllowedRiskInr)}/trade • Daily loss ${fmt(dailyLossPct)}%/${fmt(config.maxDailyLossPct)}% • Trades $tradesToday/${config.maxTradesPerDay}."

        return CapitalProtectionStatus(
            config = config,
            isRiskLocked = lockReason != null,
            lockReason = lockReason,
            dailyLossUsedPct = round2(dailyLossPct),
            dailyLossUsedInr = round2(realizedLossInr),
            tradesTakenToday = tradesToday,
            consecutiveLosses = slStreak,
            maxAllowedRiskPerTradeInr = round2(maxAllowedRiskInr),
            maxPositionValueInr = round2(maxPositionValueInr),
            safeguardSummary = summary
        )
    }

    fun computeStatutoryChargesAndSize(
        segment: MarketSegment,
        isLong: Boolean,
        entryPrice: Double,
        stopLoss: Double,
        target1: Double,
        verifiedLotSize: Int?,
        config: CapitalProtectionConfig
    ): CostAndSizeEstimate {
        val isDerivative = segment.supportsOptions || segment.supportsFutures
        if (isDerivative && (verifiedLotSize == null || verifiedLotSize <= 0)) {
            return CostAndSizeEstimate(
                verifiedLotSize = null,
                suggestedQuantity = null,
                maxLossInr = null,
                grossRewardInr = null,
                estimatedChargesAndSlippageInr = null,
                netRewardAfterCostsInr = null,
                netRiskRewardRatio = 0.0,
                sizingWarning = "Contract lot size unavailable from exchange master — quantity sizing blocked."
            )
        }

        val riskPerUnit = abs(entryPrice - stopLoss).coerceAtLeast(0.05)
        val maxRiskBudgetInr = (config.capitalInr * config.riskPerTradePct) / 100.0
        val maxPositionValueInr = (config.capitalInr * config.maxPositionSizePct) / 100.0

        val qty = if (isDerivative) {
            val lot = verifiedLotSize!!
            val maxQtyByRisk = floor(maxRiskBudgetInr / riskPerUnit).toInt()
            val maxQtyByCap = floor(maxPositionValueInr / entryPrice.coerceAtLeast(1.0)).toInt()
            val usableQty = minOf(maxQtyByRisk, maxQtyByCap)
            val lots = (usableQty / lot).coerceAtLeast(0)
            if (lots <= 0) 0 else lots * lot
        } else {
            val maxQtyByRisk = floor(maxRiskBudgetInr / riskPerUnit).toInt()
            val maxQtyByCap = floor(maxPositionValueInr / entryPrice.coerceAtLeast(1.0)).toInt()
            minOf(maxQtyByRisk, maxQtyByCap).coerceAtLeast(0)
        }

        if (qty <= 0) {
            return CostAndSizeEstimate(
                verifiedLotSize = verifiedLotSize,
                suggestedQuantity = 0,
                maxLossInr = 0.0,
                grossRewardInr = 0.0,
                estimatedChargesAndSlippageInr = null,
                netRewardAfterCostsInr = null,
                netRiskRewardRatio = 0.0,
                sizingWarning = "Position requires >1 lot/share to fit within max risk ₹${fmt0(maxRiskBudgetInr)} or max allocation ₹${fmt0(maxPositionValueInr)}."
            )
        }

        val buyVal = if (isLong) entryPrice * qty else target1 * qty
        val sellVal = if (isLong) target1 * qty else entryPrice * qty
        val turnover = buyVal + sellVal

        val brokerage = config.brokeragePerOrderInr * 2.0
        val stt = when {
            segment == MarketSegment.EQUITY_DELIVERY -> turnover * 0.001
            segment == MarketSegment.EQUITY_INTRADAY -> sellVal * 0.00025
            segment.supportsOptions -> sellVal * 0.001
            else -> sellVal * 0.0002
        }
        val exchFee = when {
            segment.supportsOptions -> turnover * 0.0003503
            segment.supportsFutures -> turnover * 0.0000188
            else -> turnover * 0.0000297
        }
        val sebiFee = turnover * 0.000001
        val stampDuty = buyVal * when {
            segment == MarketSegment.EQUITY_DELIVERY -> 0.00015
            segment.supportsFutures -> 0.00002
            else -> 0.00003
        }
        val gst = (brokerage + exchFee + sebiFee) * 0.18
        val slippageInr = (entryPrice * qty) * (config.slippagePct / 100.0) * 2.0
        val totalCost = brokerage + stt + exchFee + sebiFee + stampDuty + gst + slippageInr

        val grossReward = abs(target1 - entryPrice) * qty
        val maxLoss = (riskPerUnit * qty) + totalCost
        val netReward = grossReward - totalCost
        val netRr = if (maxLoss > 0.0) netReward / maxLoss else 0.0

        return CostAndSizeEstimate(
            verifiedLotSize = verifiedLotSize,
            suggestedQuantity = qty,
            maxLossInr = round2(maxLoss),
            grossRewardInr = round2(grossReward),
            estimatedChargesAndSlippageInr = round2(totalCost),
            netRewardAfterCostsInr = round2(netReward),
            netRiskRewardRatio = round2(netRr),
            sizingWarning = null
        )
    }

    fun scoreCandidate(
        actionType: TradeActionType,
        quote: MarketQuote,
        pa: PriceActionAssessment,
        regime: MarketRegimeType,
        orderFlow: OrderFlowTelemetry,
        eventShield: EventShieldStatus,
        costEstimate: CostAndSizeEstimate,
        spreadPct: Double?,
        minLiquidityVolume: Long,
        maxSpreadPct: Double,
        volumeOrOiVerified: Long?,
        expiryValid: Boolean,
        isRiskLocked: Boolean,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Pair<SignalConfirmationStage, EvidenceScoreBreakdown> {
        val categories = mutableListOf<EvidenceCategoryScore>()
        val passed = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val missing = mutableListOf<String>()
        val rejections = mutableListOf<String>()

        val ind = if (quote.candles.size >= 15) TechnicalIndicatorEngine.analyzeAll(quote.candles) else null
        val isLong = actionType.isLongDirection

        // 1. Trend Alignment & MTF (10)
        val trendPts = if (ind != null && quote.lastPrice != null) {
            val aligned = if (isLong) {
                ind.supertrendBullish && quote.lastPrice > ind.ema20 && ind.adx14 >= 20.0
            } else {
                !ind.supertrendBullish && quote.lastPrice < ind.ema20 && ind.adx14 >= 20.0
            }
            if (aligned && pa.multiTimeframeAligned) {
                passed.add("Trend & Higher-TF Structure Aligned (ADX ${fmt(ind.adx14)})")
                10
            } else if (aligned) {
                failed.add("Higher timeframe alignment unconfirmed")
                7
            } else {
                failed.add("Weak or opposing trend alignment")
                4
            }
        } else {
            missing.add("Insufficient OHLC candles for trend calculation")
            0
        }
        categories.add(EvidenceCategoryScore("Trend & MTF Alignment", trendPts, 10, if (trendPts >= 9) "Verified" else "Partial/Weak"))

        // 2. Price Action & Structure (10)
        categories.add(EvidenceCategoryScore("Price Action & Structure", pa.scoreOutOf10, 10, pa.structureSummary))
        if (pa.scoreOutOf10 >= 9 && !pa.hasLiquidityTrapRisk) passed.add(pa.structureSummary)
        else failed.add(pa.structureSummary)

        // 3. Volume & Liquidity (10)
        val volVal = volumeOrOiVerified ?: quote.volume ?: 0L
        val liqPts = when {
            volVal >= minLiquidityVolume * 2 -> {
                passed.add("Strong liquidity (${volVal} vol/OI)")
                10
            }
            volVal >= minLiquidityVolume -> 8
            volVal > 0L -> {
                failed.add("Liquidity below minimum threshold ($volVal < $minLiquidityVolume)")
                4
            }
            else -> {
                missing.add("Volume/liquidity unavailable")
                0
            }
        }
        categories.add(EvidenceCategoryScore("Volume & Liquidity", liqPts, 10, "Vol/OI: $volVal"))

        // 4. Derivatives Flow / Institutional Alignment (10)
        val flowPts = when {
            !quote.instrument.segment.supportsOptions && !quote.instrument.segment.supportsFutures -> {
                if (ind != null && ind.volumeRatio >= 1.25) 10 else 8
            }
            quote.freshness == DataFreshness.REAL_TIME && volVal >= minLiquidityVolume -> {
                passed.add("Live derivatives liquidity verified")
                10
            }
            else -> {
                missing.add("Live licensed F&O chain required for derivatives flow score")
                0
            }
        }
        categories.add(EvidenceCategoryScore("Derivatives & Flow", flowPts, 10, quote.freshness.badgeText))

        // 5. Volatility & Regime Stability (8)
        val regimePts = when (regime) {
            MarketRegimeType.STRONG_UPTREND,
            MarketRegimeType.STRONG_DOWNTREND,
            MarketRegimeType.BREAKOUT_EXPANSION -> {
                passed.add("Regime favorable: ${regime.label}")
                8
            }
            MarketRegimeType.REVERSAL_ZONE -> 6
            else -> {
                failed.add("Regime unfavorable: ${regime.label}")
                2
            }
        }
        categories.add(EvidenceCategoryScore("Volatility & Regime", regimePts, 8, regime.label))

        // 6. News & Event Shield (8)
        val eventPts = if (eventShield.isPausedForNewSignals) {
            rejections.add("Event Shield paused new signals: ${eventShield.summary}")
            0
        } else {
            passed.add("News & Event Shield clear (${eventShield.riskLevel.name})")
            8
        }
        categories.add(EvidenceCategoryScore("News & Event Shield", eventPts, 8, eventShield.riskLevel.name))

        // 7. Spread & Slippage Realism (8)
        val spreadPts = when {
            spreadPct == null && (quote.instrument.segment.supportsOptions || quote.instrument.segment.supportsFutures) -> {
                missing.add("Bid/Ask spread unavailable from derivatives feed")
                0
            }
            spreadPct != null && spreadPct > maxSpreadPct -> {
                rejections.add("Bid/Ask spread ${fmt(spreadPct)}% exceeds max ${fmt(maxSpreadPct)}%")
                2
            }
            else -> {
                passed.add("Spread & slippage within conservative limits")
                8
            }
        }
        categories.add(EvidenceCategoryScore("Spread & Slippage", spreadPts, 8, spreadPct?.let { "${fmt(it)}%" } ?: "Spot Slippage Modelled"))

        // 8. Risk/Reward Net of Statutory Charges (8)
        val rrPts = when {
            costEstimate.netRiskRewardRatio >= 1.5 -> {
                passed.add("Net R:R after brokerage/STT/slippage = 1:${costEstimate.netRiskRewardRatio}")
                8
            }
            costEstimate.netRiskRewardRatio >= 1.1 -> {
                failed.add("Net R:R (1:${costEstimate.netRiskRewardRatio}) below strict 1:1.5 floor")
                4
            }
            else -> {
                rejections.add("Net R:R after costs insufficient (1:${costEstimate.netRiskRewardRatio})")
                1
            }
        }
        categories.add(EvidenceCategoryScore("Net Risk / Reward", rrPts, 8, "1:${costEstimate.netRiskRewardRatio}"))

        // 9. Data Freshness & Integrity (8)
        val freshPts = when (quote.freshness) {
            DataFreshness.REAL_TIME -> {
                passed.add("Real-Time licensed quote verified")
                8
            }
            DataFreshness.DELAYED -> {
                failed.add("Delayed feed — strictly ineligible for 99/100 live ENTER WINDOW")
                6
            }
            else -> {
                missing.add("Market feed unavailable or stale")
                0
            }
        }
        categories.add(EvidenceCategoryScore("Data Freshness", freshPts, 8, quote.freshness.badgeText))

        // 10. Contract Expiry & Lot Safety (6)
        val lotAndExpiryOk = expiryValid && (
            (!quote.instrument.segment.supportsOptions && !quote.instrument.segment.supportsFutures) ||
                (costEstimate.verifiedLotSize != null && (costEstimate.suggestedQuantity ?: 0) > 0)
            )
        val contractPts = if (lotAndExpiryOk) {
            passed.add("Contract expiry & lot sizing verified")
            6
        } else {
            costEstimate.sizingWarning?.let { rejections.add(it) }
                ?: rejections.add("Expiry or contract lot safety check failed")
            0
        }
        categories.add(EvidenceCategoryScore("Expiry & Lot Safety", contractPts, 6, if (lotAndExpiryOk) "Verified" else "Blocked"))

        // 11. Order Flow Confirmation (5)
        val ofPts = if (orderFlow.isAvailable) {
            passed.add(orderFlow.statusLabel)
            5
        } else {
            missing.add("Order flow / Level-2 depth unavailable")
            3
        }
        categories.add(EvidenceCategoryScore("Order Flow Depth", ofPts, 5, orderFlow.statusLabel))

        // 12. Market Session Timing Quality (5)
        val marketStatus = IndianMarketClock.getMarketStatus(quote.instrument.segment, nowEpochMillis)
        val sessionPts = if (marketStatus == MarketStatus.MARKET_OPEN || marketStatus == MarketStatus.SPECIAL_SESSION) {
            passed.add("Exchange Open (${marketStatus.label})")
            5
        } else {
            failed.add("Exchange session ${marketStatus.label} in IST")
            2
        }
        categories.add(EvidenceCategoryScore("Session Timing", sessionPts, 5, marketStatus.label))

        // 13. Capital Protection Guardian Alignment (4)
        val capPts = if (!isRiskLocked) {
            passed.add("Capital Protection Guardian unlocked")
            4
        } else {
            rejections.add("Capital Protection RISK LOCK triggered")
            0
        }
        categories.add(EvidenceCategoryScore("Capital Guardian", capPts, 4, if (isRiskLocked) "LOCKED" else "CLEAR"))

        val total = categories.sumOf { it.score }.coerceIn(0, 100)

        val stage = when {
            eventShield.isPausedForNewSignals -> SignalConfirmationStage.WAIT_EVENT_RISK
            quote.freshness == DataFreshness.UNAVAILABLE -> SignalConfirmationStage.DATA_UNAVAILABLE
            isRiskLocked || rejections.isNotEmpty() -> SignalConfirmationStage.REJECT
            total >= SignaloraFeatureFlags.STRICT_EVIDENCE_ENTRY_THRESHOLD && failed.isEmpty() && missing.isEmpty() ->
                SignalConfirmationStage.ENTER_WINDOW
            total >= SignaloraFeatureFlags.SETUP_DETECTED_THRESHOLD ->
                SignalConfirmationStage.SETUP_DETECTED
            else -> SignalConfirmationStage.WAIT
        }

        val breakdown = EvidenceScoreBreakdown(
            totalScore = total,
            thresholdForEnter = SignaloraFeatureFlags.STRICT_EVIDENCE_ENTRY_THRESHOLD,
            categories = categories,
            passedChecks = passed,
            failedChecks = failed,
            missingInformation = missing,
            rejectionReasons = rejections,
            explanationNote = "Evidence Quality Score ($total/100) measures structural, liquidity & risk verification — NOT a win-probability or profit guarantee."
        )
        return stage to breakdown
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun fmt0(v: Double): String = String.format(Locale.US, "%,.0f", v)
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
