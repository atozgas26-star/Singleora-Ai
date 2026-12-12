package com.example.domain.analysis

import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.DataFreshness
import com.example.domain.model.DetectedSignalError
import com.example.domain.model.GuardianAuditReport
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketStatus
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.domain.model.SignalType
import com.example.domain.model.TradingSignal
import com.example.domain.model.ValidationErrorCode
import com.example.domain.time.IndianMarketClock
import kotlin.math.abs

/**
 * AI Risk Guardian + 16-Point Pre-Publish Automatic Error Detector.
 * Validates every stock and index option signal before publication and records exact errors.
 * Never approves stale, illiquid, contradictory, duplicate, or invalid signals.
 */
object SignalValidationEngine {

    fun validateBeforePublish(
        signal: TradingSignal,
        spotQuote: MarketQuote?,
        higherTimeframeQuote: MarketQuote? = null,
        optionChain: OptionChainSnapshot? = null,
        matchedStrike: OptionChainStrike? = null,
        existingActiveSymbols: Set<String> = emptySet(),
        minConfidenceThreshold: Int = 65,
        minRiskReward: Double = 1.5,
        minOptionVolume: Long = 5000L,
        minOptionOi: Long = 10000L,
        maxBidAskSpreadPct: Double = 3.5,
        noTradeOnStaleData: Boolean = true,
        enforceSessionGate: Boolean = true,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): GuardianAuditReport {
        val errors = mutableListOf<DetectedSignalError>()
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val symbol = signal.tradingSymbol
        var passedChecks = 0
        val totalChecks = 16

        // 1. Missing Data check
        val hasSpotData = spotQuote != null && spotQuote.lastPrice != null && spotQuote.lastPrice > 0.0 && spotQuote.candles.size >= 15
        if (!hasSpotData) {
            errors.add(err(symbol, ValidationErrorCode.MISSING_DATA, "CRITICAL", "Missing verified spot price or minimum 15 OHLC candles.", nowIst))
        } else {
            passedChecks++
        }

        // 2. Market Data Freshness & Option Chain freshness
        val isOption = signal.optionType != OptionContractType.NONE
        val staleSpot = noTradeOnStaleData && (
            signal.freshness == DataFreshness.UNAVAILABLE ||
                (spotQuote?.freshness == DataFreshness.UNAVAILABLE)
            )
        val staleOptionChain = isOption && (
            optionChain == null ||
                optionChain.freshness != DataFreshness.REAL_TIME ||
                optionChain.strikes.isEmpty()
            )
        if (staleSpot || staleOptionChain) {
            val detail = if (staleOptionChain) {
                "Option chain is missing, stale, or not REAL_TIME for $symbol."
            } else {
                "Market data freshness is UNAVAILABLE for $symbol."
            }
            errors.add(err(symbol, ValidationErrorCode.STALE_OPTION_CHAIN, "ERROR", detail, nowIst))
        } else {
            passedChecks++
        }

        // 3. Strike validity check (options)
        if (isOption) {
            val strike = signal.strikePrice
            val spot = spotQuote?.lastPrice ?: 0.0
            val step = IndianMarketCatalog.strikeStepFor(signal.instrument.symbol, spotQuote?.lastPrice)
            val invalidStrike = strike == null || strike <= 0.0 ||
                (step > 0 && abs(strike % step) > 0.01) ||
                (spot > 0.0 && abs(strike - spot) / spot > 0.12)
            if (invalidStrike) {
                errors.add(err(symbol, ValidationErrorCode.INCORRECT_STRIKE, "ERROR", "Invalid strike $strike for ${signal.instrument.symbol} (step $step, spot $spot).", nowIst))
            } else {
                passedChecks++
            }
        } else {
            passedChecks++
        }

        // 4. Expiry validity check
        if (isOption) {
            val expiryStr = signal.expiryDateIst
            val invalidExpiry = expiryStr.isNullOrBlank()
            if (invalidExpiry) {
                errors.add(err(symbol, ValidationErrorCode.INCORRECT_EXPIRY, "ERROR", "Option expiry timestamp is missing or malformed.", nowIst))
            } else {
                passedChecks++
            }
        } else {
            passedChecks++
        }

        // 5. CE/PE alignment with Spot Trend (supports CE/PE BUY and CE/PE SELL)
        val isShortSide = signal.signalType == SignalType.SELL || signal.signalType == SignalType.STRONG_SELL
        if (isOption) {
            val ind = signal.indicators
            val ceBearishConflict = !isShortSide && signal.optionType == OptionContractType.CE && !ind.supertrendBullish && ind.ema9 < ind.ema20 && ind.macdHistogram < 0
            val peBullishConflict = !isShortSide && signal.optionType == OptionContractType.PE && ind.supertrendBullish && ind.ema9 > ind.ema20 && ind.macdHistogram > 0
            val ceSellConflict = isShortSide && signal.optionType == OptionContractType.CE && ind.supertrendBullish && ind.ema9 > ind.ema20 && ind.macdHistogram > 0
            val peSellConflict = isShortSide && signal.optionType == OptionContractType.PE && !ind.supertrendBullish && ind.ema9 < ind.ema20 && ind.macdHistogram < 0
            if (ceBearishConflict || peBullishConflict || ceSellConflict || peSellConflict) {
                errors.add(err(symbol, ValidationErrorCode.WRONG_CE_PE_DIRECTION, "ERROR", "${signal.optionType.label} (${signal.signalType.label}) contradicts spot Supertrend/EMA/MACD alignment.", nowIst))
            } else {
                passedChecks++
            }
        } else {
            passedChecks++
        }

        // 6. Entry price range check
        if (signal.entryLow <= 0.0 || signal.entryHigh < signal.entryLow) {
            errors.add(err(symbol, ValidationErrorCode.INVALID_ENTRY_PRICE, "CRITICAL", "Invalid entry range ${signal.entryLow}..${signal.entryHigh}.", nowIst))
        } else {
            passedChecks++
        }

        // 7. Stop-loss validity check (side & minimum distance)
        val isLongTrade = !isShortSide && (isOption || signal.signalType == SignalType.BUY || signal.signalType == SignalType.STRONG_BUY)
        val invalidSl = when {
            signal.stopLoss <= 0.0 -> true
            isLongTrade -> signal.stopLoss >= signal.entryLow
            isShortSide -> signal.stopLoss <= signal.entryHigh
            else -> false
        }
        if (invalidSl) {
            errors.add(err(symbol, ValidationErrorCode.INCORRECT_STOP_LOSS, "CRITICAL", "Stop-loss ${signal.stopLoss} is on the invalid side of entry ${signal.entryLow}..${signal.entryHigh}.", nowIst))
        } else {
            passedChecks++
        }

        // 8. Realistic Targets & target ordering check
        val midEntry = ((signal.entryLow + signal.entryHigh) / 2.0).coerceAtLeast(0.05)
        val badTargets = if (isLongTrade) {
            signal.target1 <= signal.entryHigh || signal.target2 <= signal.target1 || signal.target3 <= signal.target2 ||
                ((signal.target3 - midEntry) / midEntry > 3.5 && !isOption)
        } else if (isShortSide) {
            signal.target1 >= signal.entryLow || signal.target2 >= signal.target1 || signal.target3 >= signal.target2 || signal.target3 <= 0.0
        } else {
            false
        }
        if (badTargets) {
            errors.add(err(symbol, ValidationErrorCode.UNREALISTIC_TARGETS, "ERROR", "Targets T1=${signal.target1}, T2=${signal.target2}, T3=${signal.target3} fail ordering or realism bounds.", nowIst))
        } else {
            passedChecks++
        }

        // 9. Risk/Reward threshold check
        val slDist = abs(midEntry - signal.stopLoss).coerceAtLeast(0.01)
        val t1Dist = abs(signal.target1 - midEntry)
        val computedRr = t1Dist / slDist
        if (signal.riskReward < minRiskReward || computedRr < (minRiskReward - 0.1)) {
            errors.add(err(symbol, ValidationErrorCode.POOR_RISK_REWARD, "WARNING", "Risk/Reward ${signal.riskReward}:1 below minimum $minRiskReward:1.", nowIst))
        } else {
            passedChecks++
        }

        // 10. Liquidity & Volume check
        val lowLiquidity = if (isOption && matchedStrike != null) {
            val vol = if (signal.optionType == OptionContractType.CE) matchedStrike.callVolume else matchedStrike.putVolume
            val oi = if (signal.optionType == OptionContractType.CE) matchedStrike.callOi else matchedStrike.putOi
            (vol ?: 0L) < minOptionVolume || (oi ?: 0L) < minOptionOi
        } else {
            (spotQuote?.volume ?: 0L) <= 0L && !signal.instrument.isIndex
        }
        if (lowLiquidity) {
            errors.add(err(symbol, ValidationErrorCode.LOW_LIQUIDITY, "WARNING", "Liquidity/Volume/OI below minimum safe filter for $symbol.", nowIst))
        } else {
            passedChecks++
        }

        // 11. Bid/Ask spread check (options)
        val excessiveSpread = if (isOption && matchedStrike != null) {
            val bid = if (signal.optionType == OptionContractType.CE) matchedStrike.callBid else matchedStrike.putBid
            val ask = if (signal.optionType == OptionContractType.CE) matchedStrike.callAsk else matchedStrike.putAsk
            if (bid == null || ask == null || bid <= 0.0 || ask < bid) {
                true
            } else {
                val mid = (bid + ask) / 2.0
                (((ask - bid) / mid) * 100.0) > maxBidAskSpreadPct
            }
        } else false
        if (excessiveSpread) {
            errors.add(err(symbol, ValidationErrorCode.EXCESSIVE_BID_ASK_SPREAD, "WARNING", "Bid/Ask spread exceeds $maxBidAskSpreadPct% liquidity cap.", nowIst))
        } else {
            passedChecks++
        }

        // 12. Indicator Coherence & Multi-Timeframe Confirmation + Entry Quality
        val ind = signal.indicators
        val indicatorConflict = (signal.confidenceScore < minConfidenceThreshold) ||
            (isLongTrade && !ind.supertrendBullish && ind.rsi14 < 40.0 && ind.macdHistogram < 0) ||
            (!isLongTrade && signal.signalType != SignalType.HOLD && ind.supertrendBullish && ind.rsi14 > 60.0 && ind.macdHistogram > 0)
        val mtfConflict = if (higherTimeframeQuote != null && higherTimeframeQuote.candles.size >= 15 && higherTimeframeQuote.lastPrice != null) {
            val htfInd = TechnicalIndicatorEngine.analyzeAll(higherTimeframeQuote.candles)
            (isLongTrade && !htfInd.supertrendBullish && higherTimeframeQuote.lastPrice < htfInd.ema20) ||
                (!isLongTrade && htfInd.supertrendBullish && higherTimeframeQuote.lastPrice > htfInd.ema20)
        } else false
        if (indicatorConflict || mtfConflict) {
            val code = if (mtfConflict) ValidationErrorCode.MTF_CONFLICT else ValidationErrorCode.CONFLICTING_INDICATORS
            errors.add(err(symbol, code, "WARNING", "Conflicting indicators or higher-timeframe trend opposition (Confidence=${signal.confidenceScore}%).", nowIst))
        } else {
            passedChecks++
        }

        // 13. Duplicate signal check
        val dedup1 = signal.tradingSymbol
        val dedup2 = "${signal.instrument.symbol}_${signal.timeframe.label}"
        if (existingActiveSymbols.contains(dedup1) || existingActiveSymbols.contains(dedup2)) {
            errors.add(err(symbol, ValidationErrorCode.DUPLICATE_SIGNAL, "WARNING", "Active signal already tracked for $symbol; duplicate withheld.", nowIst))
        } else {
            passedChecks++
        }

        // 14. Contract / Signal Expiry check
        val signalExpired = IndianMarketClock.isIstTimestampExpired(signal.expiresAtIst, nowEpochMillis)
        val contractExpired = !signal.expiryDateIst.isNullOrBlank() && IndianMarketClock.isIstTimestampExpired(signal.expiryDateIst, nowEpochMillis)
        if (signalExpired || contractExpired) {
            errors.add(err(symbol, ValidationErrorCode.EXPIRED_CONTRACT, "ERROR", "Contract or signal expiry (${signal.expiryDateIst ?: signal.expiresAtIst}) already elapsed.", nowIst))
        } else {
            passedChecks++
        }

        // 15. Exchange Holiday / Closed session check
        if (enforceSessionGate && signal.timeframe.isIntraday) {
            val marketStatus = IndianMarketClock.getMarketStatus(signal.instrument.segment, nowEpochMillis)
            if (marketStatus != MarketStatus.MARKET_OPEN && marketStatus != MarketStatus.SPECIAL_SESSION) {
                errors.add(err(symbol, ValidationErrorCode.EXCHANGE_HOLIDAY_OR_CLOSED, "WARNING", "Intraday signal blocked while exchange status is ${marketStatus.label}.", nowIst))
            } else {
                passedChecks++
            }
        } else {
            passedChecks++
        }

        // 16. IST Timestamp & Volatility / Entry Quality Guardian check
        val genEpoch = IndianMarketClock.parseIstShortToEpochMillis(signal.generatedAtIst)
        val badIstTs = genEpoch == null || genEpoch > (nowEpochMillis + 120_000L)
        val spotPrice = spotQuote?.lastPrice ?: midEntry
        val atrPct = if (spotPrice > 0.0) (ind.atr14 / spotPrice) * 100.0 else 0.0
        val highVix = optionChain?.indiaVix?.let { it > 32.0 } ?: false
        val overExtendedEntry = !isOption && ind.atr14 > 0.0 && abs(spotPrice - ind.ema20) > (ind.atr14 * 4.5)
        when {
            badIstTs -> errors.add(err(symbol, ValidationErrorCode.INCORRECT_IST_TIMESTAMP, "ERROR", "Invalid or future IST timestamp '${signal.generatedAtIst}'.", nowIst))
            atrPct > 8.0 || highVix -> errors.add(err(symbol, ValidationErrorCode.HIGH_VOLATILITY, "WARNING", "Excessive volatility detected (ATR=${"%.2f".format(atrPct)}%, VIX=${optionChain?.indiaVix ?: "N/A"}).", nowIst))
            overExtendedEntry -> errors.add(err(symbol, ValidationErrorCode.POOR_ENTRY_QUALITY, "WARNING", "Spot price overextended >4.5x ATR from EMA20; poor entry quality.", nowIst))
            else -> passedChecks++
        }

        val passed = errors.isEmpty()
        val summary = if (passed) {
            "AI Risk Guardian Approved ($passedChecks/$totalChecks checks passed)"
        } else {
            "Guardian Rejected (${errors.size} issue${if (errors.size > 1) "s" else ""}: ${errors.first().code.title})"
        }

        return GuardianAuditReport(
            passed = passed,
            checksPassedCount = passedChecks,
            checksTotalCount = totalChecks,
            summary = summary,
            detectedErrors = errors
        )
    }

    private fun err(
        symbol: String,
        code: ValidationErrorCode,
        severity: String,
        message: String,
        timestampIst: String
    ) = DetectedSignalError(
        symbol = symbol,
        code = code,
        severity = severity,
        message = message,
        timestampIst = timestampIst
    )
}
