package com.example.domain.analysis

import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.AutomaticScanOutcome
import com.example.domain.model.AutomaticScanStatus
import com.example.domain.model.DataFreshness
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.domain.model.SignalKind
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.domain.model.SignalType
import com.example.domain.model.StrikeMoneyness
import com.example.domain.model.TechnicalIndicators
import com.example.domain.model.Timeframe
import com.example.domain.model.TrackingMode
import com.example.domain.model.TradingSignal
import com.example.domain.time.IndianMarketClock
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class AutomaticExitUpdate(
    val recordId: String,
    val symbol: String,
    val exchange: String,
    val newStatus: SignalStatus,
    val outcomePrice: Double,
    val exitReason: String,
    val timestampIst: String
)

/**
 * Automatic Signal Generation, Index Options CE/PE Selector, and Exit Monitor Engine.
 * Strictly SIGNALS ONLY — zero automatic order execution or broker integration.
 */
object AutomaticSignalEngine {

    const val OPTIONS_RISK_WARNING =
        "Options Trading Risk Disclosure: Index Options (CE/PE) carry high volatility and rapid time-decay (theta) risk that can result in substantial capital loss. Signalora AI emits analytical signals & EXIT alerts only — zero automatic broker orders."

    /**
     * Automatically scans all eligible quotes across NSE & BSE, validates thresholds,
     * prevents duplicate symbol+timeframe emissions, and returns actionable signals.
     */
    fun runAutomaticStockScan(
        quotes: List<MarketQuote>,
        timeframe: Timeframe,
        minConfidenceThreshold: Int,
        minRiskReward: Double,
        existingActiveSymbols: Set<String>,
        enginePaused: Boolean,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): List<TradingSignal> {
        if (enginePaused) return emptyList()

        val generated = mutableListOf<TradingSignal>()
        val seenKeys = existingActiveSymbols.toMutableSet()

        for (quote in quotes) {
            if (quote.instrument.isIndex) continue
            val dedupKey = "${quote.instrument.symbol}_${timeframe.label}"
            if (seenKeys.contains(dedupKey)) continue

            val res = SignalGeneratorEngine.evaluateSignal(
                quote = quote,
                timeframe = timeframe,
                minConfidenceThreshold = minConfidenceThreshold,
                minRiskReward = minRiskReward,
                enforceSessionGate = true,
                nowEpochMillis = nowEpochMillis
            )
            if (res is SignalGeneratorEngine.SignalGenerationResult.Generated) {
                val sig = res.signal
                if (sig.signalType != SignalType.HOLD) {
                    generated.add(sig)
                    seenKeys.add(dedupKey)
                }
            }
        }
        return generated.sortedByDescending { it.confidenceScore }
    }

    /**
     * Capital-protection-focused Free Signal App Mode orchestrator:
     * - Automatically pauses (NO TRADE) when data validation or risk thresholds fail.
     * - Blocks martingale / loss-recovery re-entries on symbols that hit Stop-Loss today.
     * - Enforces 1 best validated opportunity at a time when singleBestSignalOnly is enabled.
     * - Applies the mandatory Indian securities-law & SEBI authorization compliance gate.
     */
    fun runProtectedFreeModeScan(
        quotes: List<MarketQuote>,
        optionSignals: List<TradingSignal>,
        timeframe: Timeframe,
        minConfidenceThreshold: Int,
        minRiskReward: Double,
        existingActiveSymbols: Set<String>,
        activeOpenSignalsCount: Int,
        recentStopLossSymbols: Set<String>,
        enginePaused: Boolean,
        singleBestSignalOnly: Boolean = true,
        maxRiskPerTradePct: Double = 1.5,
        noTradeOnStaleData: Boolean = true,
        legalComplianceVerified: Boolean = false,
        sebiApprovalActive: Boolean = false,
        providerMode: String = "PUBLIC_DELAYED_FEED",
        nowEpochMillis: Long = System.currentTimeMillis()
    ): AutomaticScanOutcome {
        val legalGatePending = !legalComplianceVerified || !sebiApprovalActive

        if (enginePaused) {
            return AutomaticScanOutcome(
                status = AutomaticScanStatus.PAUSED_BY_ADMIN,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "NO TRADE: Signal engine is paused by Super Admin. Existing active records remain monitored.",
                isAutoPausedByProtection = false,
                isLegalGatePending = legalGatePending
            )
        }

        val validQuotesCount = quotes.count {
            it.freshness != DataFreshness.UNAVAILABLE && it.lastPrice != null && it.candles.size >= 15
        }
        if (noTradeOnStaleData && (quotes.isEmpty() || validQuotesCount == 0)) {
            return AutomaticScanOutcome(
                status = AutomaticScanStatus.AUTO_PAUSED_DATA_RISK,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "AUTO-PAUSED (NO TRADE): Market data feed validation failed or all quotes are unavailable. Signal generation halted to protect capital.",
                isAutoPausedByProtection = true,
                isLegalGatePending = legalGatePending
            )
        }

        if (singleBestSignalOnly && activeOpenSignalsCount > 0) {
            return AutomaticScanOutcome(
                status = AutomaticScanStatus.NO_TRADE,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "NO TRADE: Capital protection limits active trades to 1 validated opportunity at a time ($activeOpenSignalsCount open signal currently tracked; no martingale or loss-recovery).",
                isAutoPausedByProtection = true,
                isLegalGatePending = legalGatePending
            )
        }

        val rawStocks = runAutomaticStockScan(
            quotes = quotes,
            timeframe = timeframe,
            minConfidenceThreshold = minConfidenceThreshold,
            minRiskReward = minRiskReward,
            existingActiveSymbols = existingActiveSymbols,
            enginePaused = false,
            nowEpochMillis = nowEpochMillis
        )

        val maxSlBandPct = (maxRiskPerTradePct * 3.5).coerceAtLeast(1.0)
        val safeCombined = (optionSignals + rawStocks)
            .filter { sig ->
                // No martingale / no immediate loss recovery on recently stopped-out symbols
                val notStoppedRecently = !recentStopLossSymbols.contains(sig.instrument.symbol) &&
                    !recentStopLossSymbols.contains(sig.tradingSymbol)
                if (!notStoppedRecently) return@filter false

                // Equity/spot stop-loss distance check against capital protection limit
                if (sig.optionType == OptionContractType.NONE && sig.entryLow > 0.0) {
                    val midEntry = (sig.entryLow + sig.entryHigh) / 2.0
                    val slDistPct = (abs(midEntry - sig.stopLoss) / midEntry) * 100.0
                    slDistPct <= maxSlBandPct
                } else {
                    true
                }
            }
            .sortedByDescending { (it.confidenceScore * 100.0) + (it.riskReward * 10.0) }

        if (safeCombined.isEmpty()) {
            return AutomaticScanOutcome(
                status = AutomaticScanStatus.NO_TRADE,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "NO TRADE: No NSE/BSE stock or Index Option (CE/PE) satisfied Confidence >= $minConfidenceThreshold%, R:R >= $minRiskReward:1, SL risk cap (${fmt(maxSlBandPct)}%), and anti-martingale filters.",
                isAutoPausedByProtection = false,
                isLegalGatePending = legalGatePending
            )
        }

        val best = safeCombined.first()
        val selected = if (singleBestSignalOnly) listOf(best) else safeCombined

        if (legalGatePending) {
            val previewBest = best.copy(
                trackingMode = TrackingMode.PAPER_TRACKED,
                isDemoPreview = true
            )
            return AutomaticScanOutcome(
                status = AutomaticScanStatus.LEGAL_GATE_PENDING,
                bestOpportunity = previewBest,
                candidateSignals = selected.map { it.copy(trackingMode = TrackingMode.PAPER_TRACKED, isDemoPreview = true) },
                noTradeReason = "LEGAL COMPLIANCE GATE PENDING: Live actionable recommendations are withheld until Indian securities-law review, applicable SEBI authorization, and licensed data ($providerMode) are verified.",
                isAutoPausedByProtection = false,
                isLegalGatePending = true
            )
        }

        return AutomaticScanOutcome(
            status = AutomaticScanStatus.SIGNAL_READY,
            bestOpportunity = best,
            candidateSignals = selected,
            noTradeReason = null,
            isAutoPausedByProtection = false,
            isLegalGatePending = false
        )
    }

    /**
     * Automatically evaluates Indian Index Options (NIFTY, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX)
     * and decides CE BUY vs PE BUY vs HOLD with strict liquidity & spread validation.
     * Never fabricates option premiums when live option chain data is unavailable.
     */
    fun evaluateIndexOption(
        indexQuote: MarketQuote,
        optionChain: OptionChainSnapshot?,
        preferredMoneyness: StrikeMoneyness = StrikeMoneyness.ATM,
        minOptionVolume: Long = 5000L,
        minOptionOi: Long = 10000L,
        maxBidAskSpreadPct: Double = 3.5,
        minConfidenceThreshold: Int = 65,
        minRiskReward: Double = 1.5,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): IndexOptionEvaluation {
        val symbol = indexQuote.instrument.symbol
        val spot = indexQuote.lastPrice
        val step = IndianMarketCatalog.strikeStepFor(symbol)
        val atmStrike = spot?.let { ((it / step).roundToInt() * step).toDouble() }
        val expiryIst = optionChain?.expiryDateIst ?: "Next Weekly Expiry (Thu 15:30 IST)"

        if (spot == null || indexQuote.candles.size < 15) {
            return IndexOptionEvaluation(
                indexSymbol = symbol,
                spotPrice = spot,
                recommendedOptionType = OptionContractType.NONE,
                suggestedMoneyness = preferredMoneyness,
                suggestedStrike = atmStrike,
                expiryDateIst = expiryIst,
                confidenceScore = 0,
                validatedSignal = null,
                spotBiasSummary = "Spot candles unavailable for $symbol.",
                rejectionOrDemoReason = "Insufficient spot index data to compute CE/PE trend direction.",
                isLiveContractValidated = false
            )
        }

        val ind = TechnicalIndicatorEngine.analyzeAll(indexQuote.candles)
        var ceScore = 0
        var peScore = 0
        val reasons = mutableListOf<String>()

        if (ind.supertrendBullish) {
            ceScore += 2
            reasons.add("Supertrend Bullish (${fmt(ind.supertrendValue)})")
        } else {
            peScore += 2
            reasons.add("Supertrend Bearish (${fmt(ind.supertrendValue)})")
        }

        if (spot > ind.ema20 && ind.ema9 > ind.ema20) {
            ceScore += 2
            reasons.add("EMA9 > EMA20 above spot")
        } else if (spot < ind.ema20 && ind.ema9 < ind.ema20) {
            peScore += 2
            reasons.add("EMA9 < EMA20 below spot")
        }

        if (spot > ind.vwap) ceScore += 1 else peScore += 1

        if (ind.rsi14 in 54.0..72.0 && ind.macdHistogram > 0) {
            ceScore += 2
            reasons.add("RSI ${fmt(ind.rsi14)} & MACD positive")
        } else if (ind.rsi14 in 28.0..46.0 && ind.macdHistogram < 0) {
            peScore += 2
            reasons.add("RSI ${fmt(ind.rsi14)} & MACD negative")
        }

        // Factor PCR & OI when licensed chain exists
        optionChain?.pcr?.let { pcr ->
            when {
                pcr >= 1.15 -> {
                    ceScore += 2
                    reasons.add("Bullish PCR (${fmt(pcr)})")
                }
                pcr <= 0.80 -> {
                    peScore += 2
                    reasons.add("Bearish PCR (${fmt(pcr)})")
                }
                else -> {}
            }
        }

        val recommendedType = when {
            ceScore - peScore >= 2 -> OptionContractType.CE
            peScore - ceScore >= 2 -> OptionContractType.PE
            else -> OptionContractType.NONE
        }

        val deltaScore = abs(ceScore - peScore)
        val confidence = (52 + deltaScore * 6).coerceIn(45, 92)

        val targetStrike = atmStrike?.let { atm ->
            when (recommendedType) {
                OptionContractType.CE -> when (preferredMoneyness) {
                    StrikeMoneyness.ATM -> atm
                    StrikeMoneyness.ITM -> atm - step
                    StrikeMoneyness.OTM -> atm + step
                }
                OptionContractType.PE -> when (preferredMoneyness) {
                    StrikeMoneyness.ATM -> atm
                    StrikeMoneyness.ITM -> atm + step
                    StrikeMoneyness.OTM -> atm - step
                }
                OptionContractType.NONE -> atm
            }
        }

        val biasSummary = when (recommendedType) {
            OptionContractType.CE -> "BULLISH -> Favors $symbol ${targetStrike?.toInt() ?: ""} CE (${preferredMoneyness.label}) | ${reasons.joinToString("; ")}"
            OptionContractType.PE -> "BEARISH -> Favors $symbol ${targetStrike?.toInt() ?: ""} PE (${preferredMoneyness.label}) | ${reasons.joinToString("; ")}"
            OptionContractType.NONE -> "NEUTRAL / MIXED -> No clear CE/PE edge (${reasons.joinToString("; ")})"
        }

        if (recommendedType == OptionContractType.NONE) {
            return IndexOptionEvaluation(
                indexSymbol = symbol,
                spotPrice = spot,
                recommendedOptionType = OptionContractType.NONE,
                suggestedMoneyness = preferredMoneyness,
                suggestedStrike = targetStrike,
                expiryDateIst = expiryIst,
                confidenceScore = confidence,
                validatedSignal = null,
                spotBiasSummary = biasSummary,
                rejectionOrDemoReason = "Index momentum is mixed; CE/PE entry withheld to avoid whipsaw.",
                isLiveContractValidated = false
            )
        }

        if (confidence < minConfidenceThreshold) {
            return IndexOptionEvaluation(
                indexSymbol = symbol,
                spotPrice = spot,
                recommendedOptionType = recommendedType,
                suggestedMoneyness = preferredMoneyness,
                suggestedStrike = targetStrike,
                expiryDateIst = expiryIst,
                confidenceScore = confidence,
                validatedSignal = null,
                spotBiasSummary = biasSummary,
                rejectionOrDemoReason = "Confidence ($confidence%) is below minimum configured threshold ($minConfidenceThreshold%).",
                isLiveContractValidated = false
            )
        }

        // Strict verification: Do NOT emit live option contract signals without an actual REAL_TIME Option Chain
        if (optionChain == null || optionChain.freshness != DataFreshness.REAL_TIME || optionChain.strikes.isEmpty()) {
            return IndexOptionEvaluation(
                indexSymbol = symbol,
                spotPrice = spot,
                recommendedOptionType = recommendedType,
                suggestedMoneyness = preferredMoneyness,
                suggestedStrike = targetStrike,
                expiryDateIst = expiryIst,
                confidenceScore = confidence,
                validatedSignal = null,
                spotBiasSummary = biasSummary,
                rejectionOrDemoReason = "DEMO MODE (Option Chain Feed Not Connected): Real strike premium, OI, IV & Bid/Ask spread require a licensed NSE/BSE proxy in Super Admin. Option premiums are never fabricated.",
                isLiveContractValidated = false
            )
        }

        // India VIX risk check
        optionChain.indiaVix?.let { vix ->
            if (vix > 32.0) {
                return IndexOptionEvaluation(
                    indexSymbol = symbol,
                    spotPrice = spot,
                    recommendedOptionType = recommendedType,
                    suggestedMoneyness = preferredMoneyness,
                    suggestedStrike = targetStrike,
                    expiryDateIst = expiryIst,
                    confidenceScore = confidence,
                    validatedSignal = null,
                    spotBiasSummary = biasSummary,
                    rejectionOrDemoReason = "Extreme volatility: India VIX (${fmt(vix)}) exceeds 32.0 safety cap.",
                    isLiveContractValidated = false
                )
            }
        }

        val matchingStrike = findSuitableOptionStrike(
            strikes = optionChain.strikes,
            targetStrike = targetStrike ?: spot,
            optionType = recommendedType,
            minVolume = minOptionVolume,
            minOi = minOptionOi,
            maxSpreadPct = maxBidAskSpreadPct
        )

        if (matchingStrike == null) {
            return IndexOptionEvaluation(
                indexSymbol = symbol,
                spotPrice = spot,
                recommendedOptionType = recommendedType,
                suggestedMoneyness = preferredMoneyness,
                suggestedStrike = targetStrike,
                expiryDateIst = expiryIst,
                confidenceScore = confidence,
                validatedSignal = null,
                spotBiasSummary = biasSummary,
                rejectionOrDemoReason = "Liquidity/Spread Filter Rejected Contract: No strike near ${targetStrike?.toInt()} met Vol>=$minOptionVolume, OI>=$minOptionOi, and Spread<=$maxBidAskSpreadPct%.",
                isLiveContractValidated = false
            )
        }

        val ltp = if (recommendedType == OptionContractType.CE) matchingStrike.callLtp!! else matchingStrike.putLtp!!
        val optVolume = if (recommendedType == OptionContractType.CE) matchingStrike.callVolume else matchingStrike.putVolume
        val optOi = if (recommendedType == OptionContractType.CE) matchingStrike.callOi else matchingStrike.putOi
        val optIv = if (recommendedType == OptionContractType.CE) matchingStrike.callIv else matchingStrike.putIv

        val entryLow = round2(max(1.0, ltp * 0.97))
        val entryHigh = round2(ltp * 1.03)
        val stopLoss = round2(max(0.5, ltp * 0.72))
        val t1 = round2(ltp * 1.42)
        val t2 = round2(ltp * 1.75)
        val t3 = round2(ltp * 2.15)
        val risk = max(0.5, ltp - stopLoss)
        val rr = round2((t1 - ltp) / risk)

        if (rr < minRiskReward) {
            return IndexOptionEvaluation(
                indexSymbol = symbol,
                spotPrice = spot,
                recommendedOptionType = recommendedType,
                suggestedMoneyness = preferredMoneyness,
                suggestedStrike = matchingStrike.strikePrice,
                expiryDateIst = expiryIst,
                confidenceScore = confidence,
                validatedSignal = null,
                spotBiasSummary = biasSummary,
                rejectionOrDemoReason = "Option Risk/Reward ($rr:1) below minimum ($minRiskReward:1).",
                isLiveContractValidated = false
            )
        }

        val generatedIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val expiresIst = IndianMarketClock.calculateSignalExpiryIst(Timeframe.M15, nowEpochMillis)
        val contractSymbol = "${symbol}_${matchingStrike.strikePrice.toInt()}_${recommendedType.label}"

        val validated = TradingSignal(
            id = "OPT_${contractSymbol}_${nowEpochMillis / 60000}",
            instrument = indexQuote.instrument.copy(segment = MarketSegment.INDEX_OPTIONS),
            signalType = if (confidence >= 78) SignalType.STRONG_BUY else SignalType.BUY,
            signalKind = SignalKind.NEW_ENTRY,
            optionType = recommendedType,
            strikePrice = matchingStrike.strikePrice,
            expiryDateIst = expiryIst,
            moneyness = preferredMoneyness,
            tradingSymbol = contractSymbol,
            entryLow = entryLow,
            entryHigh = entryHigh,
            stopLoss = stopLoss,
            target1 = t1,
            target2 = t2,
            target3 = t3,
            riskReward = rr,
            confidenceScore = confidence,
            timeframe = Timeframe.M15,
            generatedAtIst = generatedIst,
            expiresAtIst = expiresIst,
            marketDataTimestampIst = optionChain.timestampIst,
            freshness = optionChain.freshness,
            indicators = ind,
            technicalExplanation = "Auto-selected $contractSymbol (${preferredMoneyness.label}): Spot ${fmt(spot)}, " +
                "OI=${optOi ?: "N/A"}, Vol=${optVolume ?: "N/A"}, IV=${optIv?.let { fmt(it) } ?: "N/A"}%, " +
                "PCR=${optionChain.pcr?.let { fmt(it) } ?: "N/A"}. ${reasons.joinToString("; ")}.",
            riskDisclosure = OPTIONS_RISK_WARNING,
            status = SignalStatus.ACTIVE,
            trackingMode = TrackingMode.LIVE_SIGNAL,
            isDemoPreview = false
        )

        return IndexOptionEvaluation(
            indexSymbol = symbol,
            spotPrice = spot,
            recommendedOptionType = recommendedType,
            suggestedMoneyness = preferredMoneyness,
            suggestedStrike = matchingStrike.strikePrice,
            expiryDateIst = expiryIst,
            confidenceScore = confidence,
            validatedSignal = validated,
            spotBiasSummary = biasSummary,
            rejectionOrDemoReason = null,
            isLiveContractValidated = true
        )
    }

    private fun findSuitableOptionStrike(
        strikes: List<OptionChainStrike>,
        targetStrike: Double,
        optionType: OptionContractType,
        minVolume: Long,
        minOi: Long,
        maxSpreadPct: Double
    ): OptionChainStrike? {
        return strikes
            .filter { st ->
                val ltp = if (optionType == OptionContractType.CE) st.callLtp else st.putLtp
                val vol = if (optionType == OptionContractType.CE) st.callVolume else st.putVolume
                val oi = if (optionType == OptionContractType.CE) st.callOi else st.putOi
                val bid = if (optionType == OptionContractType.CE) st.callBid else st.putBid
                val ask = if (optionType == OptionContractType.CE) st.callAsk else st.putAsk

                val validPrice = ltp != null && ltp >= 5.0
                val validVol = (vol ?: 0L) >= minVolume
                val validOi = (oi ?: 0L) >= minOi
                val validSpread = if (bid != null && ask != null && bid > 0.0 && ask >= bid) {
                    val mid = (bid + ask) / 2.0
                    (((ask - bid) / mid) * 100.0) <= maxSpreadPct
                } else {
                    false
                }
                validPrice && validVol && validOi && validSpread
            }
            .minByOrNull { abs(it.strikePrice - targetStrike) }
    }

    /**
     * Automatically monitors open signal records against latest verified quotes and technicals,
     * emitting immutable status updates & EXIT alerts without broker order execution.
     */
    fun evaluateActiveRecordOutcomes(
        records: List<SignalRecordDoc>,
        latestQuotesBySymbol: Map<String, MarketQuote>,
        indicatorsBySymbol: Map<String, TechnicalIndicators>,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): List<AutomaticExitUpdate> {
        val updates = mutableListOf<AutomaticExitUpdate>()
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)

        for (rec in records) {
            val status = rec.statusEnum()
            if (status.isTerminal()) continue

            val quote = latestQuotesBySymbol[rec.symbol]
            val price = quote?.lastPrice
            val isBuy = rec.signalTypeEnum() == SignalType.BUY || rec.signalTypeEnum() == SignalType.STRONG_BUY
            val isSell = rec.signalTypeEnum() == SignalType.SELL || rec.signalTypeEnum() == SignalType.STRONG_SELL

            if (price != null && (isBuy || isSell)) {
                val barHigh = quote.high ?: price
                val barLow = quote.low ?: price

                // 1. Check Stop-Loss Hit
                val slHit = if (isBuy) barLow <= rec.stopLoss || price <= rec.stopLoss else barHigh >= rec.stopLoss || price >= rec.stopLoss
                if (slHit) {
                    updates.add(
                        AutomaticExitUpdate(
                            recordId = rec.id,
                            symbol = rec.symbol,
                            exchange = rec.exchange,
                            newStatus = SignalStatus.STOP_LOSS_HIT,
                            outcomePrice = price,
                            exitReason = "EXIT Alert: Stop-Loss level ₹${rec.stopLoss} reached at ₹${fmt(price)} (Signal Only — review on your broker).",
                            timestampIst = nowIst
                        )
                    )
                    continue
                }

                // 2. Check Target 3 -> Target 2 -> Target 1 progression
                val t3Hit = if (isBuy) barHigh >= rec.target3 || price >= rec.target3 else barLow <= rec.target3 || price <= rec.target3
                val t2Hit = if (isBuy) barHigh >= rec.target2 || price >= rec.target2 else barLow <= rec.target2 || price <= rec.target2
                val t1Hit = if (isBuy) barHigh >= rec.target1 || price >= rec.target1 else barLow <= rec.target1 || price <= rec.target1

                when {
                    t3Hit -> {
                        updates.add(
                            AutomaticExitUpdate(
                                recordId = rec.id,
                                symbol = rec.symbol,
                                exchange = rec.exchange,
                                newStatus = SignalStatus.TARGET_3_HIT,
                                outcomePrice = price,
                                exitReason = "Target 3 Achieved at ₹${fmt(price)}! Full target reached.",
                                timestampIst = nowIst
                            )
                        )
                        continue
                    }
                    t2Hit && status != SignalStatus.TARGET_2_HIT -> {
                        updates.add(
                            AutomaticExitUpdate(
                                recordId = rec.id,
                                symbol = rec.symbol,
                                exchange = rec.exchange,
                                newStatus = SignalStatus.TARGET_2_HIT,
                                outcomePrice = price,
                                exitReason = "Target 2 Reached at ₹${fmt(price)} — trail SL toward Entry.",
                                timestampIst = nowIst
                            )
                        )
                        continue
                    }
                    t1Hit && status == SignalStatus.ACTIVE -> {
                        updates.add(
                            AutomaticExitUpdate(
                                recordId = rec.id,
                                symbol = rec.symbol,
                                exchange = rec.exchange,
                                newStatus = SignalStatus.TARGET_1_HIT,
                                outcomePrice = price,
                                exitReason = "Target 1 Reached at ₹${fmt(price)} — partial booking / trail SL zone.",
                                timestampIst = nowIst
                            )
                        )
                        continue
                    }
                }

                // 3. Check Technical Reversal EXIT Alert
                val ind = indicatorsBySymbol[rec.symbol]
                if (ind != null) {
                    val reversedAgainstTrade = (isBuy && !ind.supertrendBullish && ind.ema9 < ind.ema20) ||
                        (isSell && ind.supertrendBullish && ind.ema9 > ind.ema20)
                    if (reversedAgainstTrade) {
                        updates.add(
                            AutomaticExitUpdate(
                                recordId = rec.id,
                                symbol = rec.symbol,
                                exchange = rec.exchange,
                                newStatus = SignalStatus.EXIT_ALERT,
                                outcomePrice = price,
                                exitReason = "EXIT Alert: Supertrend & EMA9/20 reversed against trade at ₹${fmt(price)}. Signalora does not execute broker orders.",
                                timestampIst = nowIst
                            )
                        )
                        continue
                    }
                }
            }

            // 4. Check IST Signal Expiry
            if (IndianMarketClock.isIstTimestampExpired(rec.expiresAtIst, nowEpochMillis)) {
                updates.add(
                    AutomaticExitUpdate(
                        recordId = rec.id,
                        symbol = rec.symbol,
                        exchange = rec.exchange,
                        newStatus = SignalStatus.EXPIRED,
                        outcomePrice = price ?: rec.entryLow,
                        exitReason = "Signal expired at ${rec.expiresAtIst}.",
                        timestampIst = nowIst
                    )
                )
            }
        }
        return updates
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
