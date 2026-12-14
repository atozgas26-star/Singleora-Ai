package com.example.domain.analysis

import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.AutomaticScanOutcome
import com.example.domain.model.AutomaticScanStatus
import com.example.domain.model.DailyRiskStatus
import com.example.domain.model.DashboardOptionStatus
import com.example.domain.model.DataFreshness
import com.example.domain.model.DetectedSignalError
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.NextBestOptionInsight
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
import com.example.domain.model.ValidationErrorCode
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

    const val EXACT_NO_TRADE_MESSAGE = "NO TRADE – NO SAFE SETUP FOUND."

    const val OPTIONS_RISK_WARNING =
        "Options Trading Risk Disclosure: Index Options (CE/PE) carry high volatility and rapid time-decay (theta) risk that can result in substantial capital loss. Signalora AI emits analytical signals & EXIT alerts only — zero automatic broker orders."

    /**
     * Computes Daily Loss Protection status in IST:
     * - Default max planned risk per signal: 0.5%
     * - Default max cumulative daily planned risk: 1.0%
     * - Never uses martingale or loss-recovery sizing.
     */
    fun computeDailyRiskStatus(
        records: List<SignalRecordDoc>,
        userCapitalInr: Double = 100_000.0,
        maxRiskPerSignalPct: Double = 0.5,
        maxDailyRiskPct: Double = 1.0,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): DailyRiskStatus {
        val safeCapital = userCapitalInr.coerceAtLeast(1_000.0)
        val perSigPct = maxRiskPerSignalPct.coerceIn(0.1, 10.0)
        val dailyCapPct = maxDailyRiskPct.coerceIn(perSigPct, 25.0)
        val todayRecords = records.filter { rec ->
            IndianMarketClock.isTodayIst(rec.generatedAtIst, nowEpochMillis)
        }
        val usedRiskPct = todayRecords.sumOf { rec ->
            rec.plannedRiskPct ?: perSigPct
        }
        val slHitsToday = todayRecords.count { it.statusEnum() == SignalStatus.STOP_LOSS_HIT }
        val maxPerInr = (safeCapital * perSigPct) / 100.0
        val maxDailyInr = (safeCapital * dailyCapPct) / 100.0
        val usedInr = (safeCapital * usedRiskPct) / 100.0
        val remainingPct = max(0.0, dailyCapPct - usedRiskPct)
        val capReached = usedRiskPct >= dailyCapPct || slHitsToday >= 2 || remainingPct < (perSigPct * 0.5)

        val notice = if (capReached) {
            "Daily Risk Cap reached (${fmt(usedRiskPct)}% / ${fmt(dailyCapPct)}% used, $slHitsToday SL hits today). New signals paused to protect capital (no martingale)."
        } else {
            "Capital Safeguard active (Risk guideline, not a profit guarantee): max ${fmt(perSigPct)}% (₹${round2(maxPerInr)}) per signal, ${fmt(dailyCapPct)}% (₹${round2(maxDailyInr)}) daily limit."
        }

        return DailyRiskStatus(
            userCapitalInr = safeCapital,
            maxRiskPerSignalPct = round2(perSigPct),
            maxDailyRiskPct = round2(dailyCapPct),
            maxRiskPerSignalInr = round2(maxPerInr),
            maxDailyRiskInr = round2(maxDailyInr),
            usedDailyRiskPct = round2(usedRiskPct),
            usedDailyRiskInr = round2(usedInr),
            remainingDailyRiskPct = round2(remainingPct),
            signalsTakenTodayCount = todayRecords.size,
            stopLossHitsTodayCount = slHitsToday,
            isDailyCapReached = capReached,
            safeguardNotice = notice
        )
    }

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
     * Capital-protection-focused One Best Signal orchestrator:
     * - Automatically pauses when data validation, News/Event Shield, or Daily Loss Cap fails.
     * - Runs AI Risk Guardian + 16-Point Pre-Publish Error Detector on every candidate.
     * - Blocks martingale / loss-recovery re-entries on symbols that hit Stop-Loss today.
     * - Enforces 1 best validated opportunity at a time when singleBestSignalOnly is enabled.
     * - Applies Public Release & SEBI/Legal Compliance Gate.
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
        maxRiskPerTradePct: Double = 0.5,
        noTradeOnStaleData: Boolean = true,
        legalComplianceVerified: Boolean = false,
        sebiApprovalActive: Boolean = false,
        providerMode: String = "PUBLIC_DELAYED_FEED",
        nowEpochMillis: Long = System.currentTimeMillis(),
        maxDailyRiskPct: Double = 1.0,
        usedDailyRiskPct: Double = 0.0,
        eventShieldStatus: EventShieldStatus? = null,
        higherTimeframeQuotesBySymbol: Map<String, MarketQuote> = emptyMap(),
        optionEvaluations: List<IndexOptionEvaluation> = emptyList(),
        onValidationErrors: ((List<DetectedSignalError>) -> Unit)? = null
    ): AutomaticScanOutcome {
        val legalGatePending = !legalComplianceVerified || !sebiApprovalActive

        if (enginePaused) {
            return AutomaticScanOutcome(
                status = AutomaticScanStatus.PAUSED_BY_ADMIN,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "$EXACT_NO_TRADE_MESSAGE Engine paused by Owner Control Centre. Existing active positions remain monitored.",
                isAutoPausedByProtection = false,
                isLegalGatePending = legalGatePending
            )
        }

        if (eventShieldStatus != null && eventShieldStatus.isPausedForNewSignals) {
            return AutomaticScanOutcome(
                status = AutomaticScanStatus.AUTO_PAUSED_DATA_RISK,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "$EXACT_NO_TRADE_MESSAGE News & Event Shield paused new entries: ${eventShieldStatus.summary}",
                isAutoPausedByProtection = true,
                isLegalGatePending = legalGatePending
            )
        }

        if (usedDailyRiskPct >= maxDailyRiskPct) {
            return AutomaticScanOutcome(
                status = AutomaticScanStatus.AUTO_PAUSED_DATA_RISK,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "$EXACT_NO_TRADE_MESSAGE Daily Loss Protection limit reached (${fmt(usedDailyRiskPct)}% / ${fmt(maxDailyRiskPct)}%).",
                isAutoPausedByProtection = true,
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
                noTradeReason = "$EXACT_NO_TRADE_MESSAGE Market data feed validation failed or all quotes are unavailable.",
                isAutoPausedByProtection = true,
                isLegalGatePending = legalGatePending
            )
        }

        if (singleBestSignalOnly && activeOpenSignalsCount > 0) {
            return AutomaticScanOutcome(
                status = AutomaticScanStatus.NO_TRADE,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "$EXACT_NO_TRADE_MESSAGE 1 active trade already open ($activeOpenSignalsCount active). Existing EXIT/SL/Target alerts continue.",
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

        val quoteBySymbol = quotes.associateBy { it.instrument.symbol }
        val maxSlBandPct = max(maxRiskPerTradePct * 10.0, 2.5)
        val collectedErrors = mutableListOf<DetectedSignalError>()
        optionEvaluations.forEach { collectedErrors.addAll(it.detectedErrors) }

        val safeCombined = (optionSignals + rawStocks)
            .filter { sig ->
                // No martingale / no immediate loss recovery on recently stopped-out symbols
                val notStoppedRecently = !recentStopLossSymbols.contains(sig.instrument.symbol) &&
                    !recentStopLossSymbols.contains(sig.tradingSymbol)
                if (!notStoppedRecently) return@filter false

                // Equity/spot stop-loss distance check against capital protection band
                if (sig.optionType == OptionContractType.NONE && sig.entryLow > 0.0) {
                    val midEntry = (sig.entryLow + sig.entryHigh) / 2.0
                    val slDistPct = (abs(midEntry - sig.stopLoss) / midEntry) * 100.0
                    if (slDistPct > maxSlBandPct) return@filter false
                }

                // AI Risk Guardian & 16-Point Error Detector pre-publish gate
                if (sig.optionType == OptionContractType.NONE) {
                    val spotQuote = quoteBySymbol[sig.instrument.symbol]
                    val htfQuote = higherTimeframeQuotesBySymbol[sig.instrument.symbol]
                    val audit = SignalValidationEngine.validateBeforePublish(
                        signal = sig,
                        spotQuote = spotQuote,
                        higherTimeframeQuote = htfQuote,
                        existingActiveSymbols = existingActiveSymbols,
                        minConfidenceThreshold = minConfidenceThreshold,
                        minRiskReward = minRiskReward,
                        noTradeOnStaleData = noTradeOnStaleData,
                        enforceSessionGate = true,
                        nowEpochMillis = nowEpochMillis
                    )
                    if (!audit.passed) {
                        collectedErrors.addAll(audit.detectedErrors)
                        return@filter false
                    }
                }
                true
            }
            .sortedByDescending { (it.confidenceScore * 100.0) + (it.riskReward * 15.0) }

        if (collectedErrors.isNotEmpty()) {
            onValidationErrors?.invoke(collectedErrors.distinctBy { "${it.symbol}:${it.code}" })
        }

        if (safeCombined.isEmpty()) {
            return AutomaticScanOutcome(
                status = AutomaticScanStatus.NO_TRADE,
                bestOpportunity = null,
                candidateSignals = emptyList(),
                noTradeReason = "$EXACT_NO_TRADE_MESSAGE Guardian filters (Conf >= $minConfidenceThreshold%, R:R >= $minRiskReward:1, liquidity, volatility & anti-martingale) found no qualified setup.",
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
                noTradeReason = "LEGAL COMPLIANCE GATE PENDING: Public signal distribution withheld until legal compliance, SEBI rules ($providerMode), Privacy Policy, Terms & security checks are verified.",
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
     * Automatically evaluates Indian Index Options (NIFTY50, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX)
     * comparing CE vs PE, ITM/ATM/OTM strikes, expiry, volume, OI, Change in OI, IV, PCR, bid/ask spread,
     * liquidity, index trend, support/resistance, and runs 16-Point Pre-Publish Error Detection.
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
        nowEpochMillis: Long = System.currentTimeMillis(),
        existingActiveSymbols: Set<String> = emptySet(),
        enforceSessionGate: Boolean = true
    ): IndexOptionEvaluation {
        val symbol = indexQuote.instrument.symbol
        val spot = indexQuote.lastPrice
        val step = IndianMarketCatalog.strikeStepFor(symbol, spot)
        val atmStrike = spot?.let { ((it / step).roundToInt() * step).toDouble() }
        val calculatedExpiry = IndianMarketClock.getNextExpiryIst(symbol, nowEpochMillis)
        val expiryIst = optionChain?.expiryDateIst?.takeIf { it.isNotBlank() && !it.startsWith("Next Weekly") }
            ?: calculatedExpiry
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)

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
                isLiveContractValidated = false,
                detectedErrors = listOf(
                    DetectedSignalError(
                        symbol = symbol,
                        code = ValidationErrorCode.MISSING_DATA,
                        severity = "ERROR",
                        message = "Spot price or OHLC history (<15 candles) missing for $symbol.",
                        timestampIst = nowIst
                    )
                )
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

        if (ind.rsi14 in 52.0..72.0 && ind.macdHistogram > 0) {
            ceScore += 2
            reasons.add("RSI ${fmt(ind.rsi14)} & MACD+")
        } else if (ind.rsi14 in 28.0..48.0 && ind.macdHistogram < 0) {
            peScore += 2
            reasons.add("RSI ${fmt(ind.rsi14)} & MACD-")
        }

        // Factor Support / Resistance positioning
        if (spot > ind.pivot && spot > ind.support1) ceScore += 1
        if (spot < ind.pivot && spot < ind.resistance1) peScore += 1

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
            OptionContractType.CE -> "BULLISH -> $symbol ${targetStrike?.toInt() ?: ""} CE (${preferredMoneyness.label}) | S1=${fmt(ind.support1)} R1=${fmt(ind.resistance1)} | ${reasons.joinToString("; ")}"
            OptionContractType.PE -> "BEARISH -> $symbol ${targetStrike?.toInt() ?: ""} PE (${preferredMoneyness.label}) | S1=${fmt(ind.support1)} R1=${fmt(ind.resistance1)} | ${reasons.joinToString("; ")}"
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
                isLiveContractValidated = false,
                selectedPcr = optionChain?.pcr,
                supportLevel = ind.support1,
                resistanceLevel = ind.resistance1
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
                rejectionOrDemoReason = "Confidence ($confidence%) below configured threshold ($minConfidenceThreshold%).",
                isLiveContractValidated = false,
                selectedPcr = optionChain?.pcr,
                supportLevel = ind.support1,
                resistanceLevel = ind.resistance1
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
                rejectionOrDemoReason = "LIVE OPTION CHAIN REQUIRED (Feed Not Connected): Real strike premium, OI, Change in OI, IV & Bid/Ask spread require an authorized NSE/BSE live market-data provider. Option prices are never fabricated.",
                isLiveContractValidated = false,
                selectedPcr = optionChain?.pcr,
                supportLevel = ind.support1,
                resistanceLevel = ind.resistance1,
                detectedErrors = listOf(
                    DetectedSignalError(
                        symbol = symbol,
                        code = ValidationErrorCode.STALE_OPTION_CHAIN,
                        severity = "WARNING",
                        message = "Live REAL_TIME option chain missing for $symbol; CE/PE contract withheld.",
                        timestampIst = nowIst
                    )
                )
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
                    isLiveContractValidated = false,
                    selectedPcr = optionChain.pcr,
                    supportLevel = ind.support1,
                    resistanceLevel = ind.resistance1,
                    detectedErrors = listOf(
                        DetectedSignalError(
                            symbol = symbol,
                            code = ValidationErrorCode.HIGH_VOLATILITY,
                            severity = "WARNING",
                            message = "India VIX ${fmt(vix)} > 32.0 limit for $symbol.",
                            timestampIst = nowIst
                        )
                    )
                )
            }
        }

        // Compare ITM / ATM / OTM strikes matching liquidity, spread, Change in OI, and closeness to preferred moneyness
        val scoredStrike = findBestOptionStrike(
            strikes = optionChain.strikes,
            spotPrice = spot,
            step = step,
            preferredTargetStrike = targetStrike ?: spot,
            optionType = recommendedType,
            minVolume = minOptionVolume,
            minOi = minOptionOi,
            maxSpreadPct = maxBidAskSpreadPct
        )

        if (scoredStrike == null) {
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
                rejectionOrDemoReason = "Liquidity/Spread Filter Rejected Contract: No strike met Vol>=$minOptionVolume, OI>=$minOptionOi, and Spread<=$maxBidAskSpreadPct%.",
                isLiveContractValidated = false,
                selectedPcr = optionChain.pcr,
                supportLevel = ind.support1,
                resistanceLevel = ind.resistance1,
                detectedErrors = listOf(
                    DetectedSignalError(
                        symbol = symbol,
                        code = ValidationErrorCode.LOW_LIQUIDITY,
                        severity = "WARNING",
                        message = "No liquid strike for $symbol ${recommendedType.label} with spread <= $maxBidAskSpreadPct%.",
                        timestampIst = nowIst
                    )
                )
            )
        }

        val matchingStrike = scoredStrike.first
        val chosenMoneyness = atmStrike?.let { atm ->
            when (recommendedType) {
                OptionContractType.CE -> when {
                    matchingStrike.strikePrice < atm -> StrikeMoneyness.ITM
                    matchingStrike.strikePrice > atm -> StrikeMoneyness.OTM
                    else -> StrikeMoneyness.ATM
                }
                OptionContractType.PE -> when {
                    matchingStrike.strikePrice > atm -> StrikeMoneyness.ITM
                    matchingStrike.strikePrice < atm -> StrikeMoneyness.OTM
                    else -> StrikeMoneyness.ATM
                }
                OptionContractType.NONE -> preferredMoneyness
            }
        } ?: preferredMoneyness

        val ltp = if (recommendedType == OptionContractType.CE) matchingStrike.callLtp!! else matchingStrike.putLtp!!
        val optVolume = if (recommendedType == OptionContractType.CE) matchingStrike.callVolume else matchingStrike.putVolume
        val optOi = if (recommendedType == OptionContractType.CE) matchingStrike.callOi else matchingStrike.putOi
        val optChangeOi = if (recommendedType == OptionContractType.CE) matchingStrike.callChangeOi else matchingStrike.putChangeOi
        val optIv = if (recommendedType == OptionContractType.CE) matchingStrike.callIv else matchingStrike.putIv
        val optBid = if (recommendedType == OptionContractType.CE) matchingStrike.callBid else matchingStrike.putBid
        val optAsk = if (recommendedType == OptionContractType.CE) matchingStrike.callAsk else matchingStrike.putAsk
        val spreadPct = if (optBid != null && optAsk != null && optBid > 0.0) {
            round2(((optAsk - optBid) / ((optBid + optAsk) / 2.0)) * 100.0)
        } else null

        val entryLow = round2(max(1.0, ltp * 0.97))
        val entryHigh = round2(ltp * 1.03)
        val stopLoss = round2(max(0.5, ltp * 0.72))
        val t1 = round2(ltp * 1.42)
        val t2 = round2(ltp * 1.75)
        val t3 = round2(ltp * 2.15)
        val risk = max(0.5, ltp - stopLoss)
        val rr = round2((t1 - ltp) / risk)

        val generatedIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val expiresIst = IndianMarketClock.calculateSignalExpiryIst(Timeframe.M15, nowEpochMillis)
        val contractSymbol = "${symbol}_${matchingStrike.strikePrice.toInt()}_${recommendedType.label}"

        val candidateSignal = TradingSignal(
            id = "OPT_${contractSymbol}_${nowEpochMillis / 60000}",
            instrument = indexQuote.instrument.copy(segment = MarketSegment.INDEX_OPTIONS),
            signalType = if (confidence >= 78) SignalType.STRONG_BUY else SignalType.BUY,
            signalKind = SignalKind.NEW_ENTRY,
            optionType = recommendedType,
            strikePrice = matchingStrike.strikePrice,
            expiryDateIst = expiryIst,
            moneyness = chosenMoneyness,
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
            technicalExplanation = "Auto-selected $contractSymbol (${chosenMoneyness.label}): Spot ${fmt(spot)}, " +
                "OI=${optOi ?: "N/A"}, ChgOI=${optChangeOi ?: "N/A"}, Vol=${optVolume ?: "N/A"}, IV=${optIv?.let { fmt(it) } ?: "N/A"}%, " +
                "PCR=${optionChain.pcr?.let { fmt(it) } ?: "N/A"}, Spread=${spreadPct?.let { "$it%" } ?: "N/A"}. ${reasons.joinToString("; ")}.",
            riskDisclosure = OPTIONS_RISK_WARNING,
            status = SignalStatus.ACTIVE,
            trackingMode = TrackingMode.LIVE_SIGNAL,
            isDemoPreview = false
        )

        val audit = SignalValidationEngine.validateBeforePublish(
            signal = candidateSignal,
            spotQuote = indexQuote,
            optionChain = optionChain,
            matchedStrike = matchingStrike,
            existingActiveSymbols = existingActiveSymbols,
            minConfidenceThreshold = minConfidenceThreshold,
            minRiskReward = minRiskReward,
            minOptionVolume = minOptionVolume,
            minOptionOi = minOptionOi,
            maxBidAskSpreadPct = maxBidAskSpreadPct,
            noTradeOnStaleData = true,
            enforceSessionGate = enforceSessionGate,
            nowEpochMillis = nowEpochMillis
        )

        if (!audit.passed) {
            return IndexOptionEvaluation(
                indexSymbol = symbol,
                spotPrice = spot,
                recommendedOptionType = recommendedType,
                suggestedMoneyness = chosenMoneyness,
                suggestedStrike = matchingStrike.strikePrice,
                expiryDateIst = expiryIst,
                confidenceScore = confidence,
                validatedSignal = null,
                spotBiasSummary = biasSummary,
                rejectionOrDemoReason = audit.summary,
                isLiveContractValidated = false,
                selectedVolume = optVolume,
                selectedOi = optOi,
                selectedChangeInOi = optChangeOi,
                selectedIv = optIv,
                selectedPcr = optionChain.pcr,
                selectedSpreadPct = spreadPct,
                supportLevel = ind.support1,
                resistanceLevel = ind.resistance1,
                contractScore = 0.0,
                detectedErrors = audit.detectedErrors
            )
        }

        val totalScore = (confidence * 10.0) + (rr * 25.0) + scoredStrike.second
        return IndexOptionEvaluation(
            indexSymbol = symbol,
            spotPrice = spot,
            recommendedOptionType = recommendedType,
            suggestedMoneyness = chosenMoneyness,
            suggestedStrike = matchingStrike.strikePrice,
            expiryDateIst = expiryIst,
            confidenceScore = confidence,
            validatedSignal = candidateSignal,
            spotBiasSummary = biasSummary,
            rejectionOrDemoReason = null,
            isLiveContractValidated = true,
            selectedVolume = optVolume,
            selectedOi = optOi,
            selectedChangeInOi = optChangeOi,
            selectedIv = optIv,
            selectedPcr = optionChain.pcr,
            selectedSpreadPct = spreadPct,
            supportLevel = ind.support1,
            resistanceLevel = ind.resistance1,
            contractScore = round2(totalScore),
            detectedErrors = emptyList()
        )
    }

    /**
     * Compares all 5 supported indices (NIFTY50, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX)
     * and returns the single highest-ranked Next Best Index Option Insight with exact status.
     */
    fun buildNextBestOptionInsight(
        evaluations: List<IndexOptionEvaluation>,
        isScanning: Boolean = false,
        enginePaused: Boolean = false,
        eventShieldStatus: EventShieldStatus? = null,
        dailyRiskStatus: DailyRiskStatus? = null,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): NextBestOptionInsight {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val nseStatus = IndianMarketClock.getMarketStatus(MarketSegment.INDEX_OPTIONS, nowEpochMillis)

        if (isScanning) {
            return NextBestOptionInsight(
                status = DashboardOptionStatus.SCANNING,
                indexName = "ALL 6 INDICES",
                optionType = OptionContractType.NONE,
                strikePrice = null,
                expiryDateIst = IndianMarketClock.getNextExpiryIst("NIFTY50", nowEpochMillis),
                entryLow = null,
                entryHigh = null,
                stopLoss = null,
                target1 = null,
                target2 = null,
                target3 = null,
                riskReward = null,
                confidenceScore = 0,
                validityIst = "Evaluating...",
                creationTimeIst = nowIst,
                marketDataTimestampIst = nowIst,
                statusReason = "Scanning NIFTY, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX & BANKEX option chains...",
                validatedSignal = null,
                selectedEvaluation = null
            )
        }

        val bestValidated = evaluations
            .filter { it.isLiveContractValidated && it.validatedSignal != null }
            .maxByOrNull { it.contractScore }

        val topDirectional = evaluations
            .filter { it.recommendedOptionType != OptionContractType.NONE }
            .maxByOrNull { it.confidenceScore }
            ?: evaluations.firstOrNull()

        if (enginePaused || eventShieldStatus?.isPausedForNewSignals == true || dailyRiskStatus?.isDailyCapReached == true) {
            val reason = when {
                enginePaused -> "$EXACT_NO_TRADE_MESSAGE Engine paused in Owner Control Centre."
                eventShieldStatus?.isPausedForNewSignals == true -> "$EXACT_NO_TRADE_MESSAGE ${eventShieldStatus.summary}"
                else -> "$EXACT_NO_TRADE_MESSAGE ${dailyRiskStatus?.safeguardNotice ?: "Daily risk cap reached."}"
            }
            return NextBestOptionInsight(
                status = DashboardOptionStatus.RISK_REJECTED,
                indexName = topDirectional?.indexSymbol ?: "NIFTY50",
                optionType = topDirectional?.recommendedOptionType ?: OptionContractType.NONE,
                strikePrice = topDirectional?.suggestedStrike,
                expiryDateIst = topDirectional?.expiryDateIst ?: IndianMarketClock.getNextExpiryIst("NIFTY50", nowEpochMillis),
                entryLow = null,
                entryHigh = null,
                stopLoss = null,
                target1 = null,
                target2 = null,
                target3 = null,
                riskReward = null,
                confidenceScore = topDirectional?.confidenceScore ?: 0,
                validityIst = "Paused",
                creationTimeIst = nowIst,
                marketDataTimestampIst = nowIst,
                statusReason = reason,
                validatedSignal = null,
                selectedEvaluation = topDirectional
            )
        }

        if (bestValidated != null && bestValidated.validatedSignal != null) {
            val sig = bestValidated.validatedSignal
            return NextBestOptionInsight(
                status = DashboardOptionStatus.SIGNAL_READY,
                indexName = bestValidated.indexSymbol,
                optionType = sig.optionType,
                strikePrice = sig.strikePrice,
                expiryDateIst = sig.expiryDateIst ?: bestValidated.expiryDateIst,
                entryLow = sig.entryLow,
                entryHigh = sig.entryHigh,
                stopLoss = sig.stopLoss,
                target1 = sig.target1,
                target2 = sig.target2,
                target3 = sig.target3,
                riskReward = sig.riskReward,
                confidenceScore = sig.confidenceScore,
                validityIst = sig.expiresAtIst,
                creationTimeIst = sig.generatedAtIst,
                marketDataTimestampIst = sig.marketDataTimestampIst,
                statusReason = "AI Risk Guardian verified across 6 Indian indices (${bestValidated.spotBiasSummary}).",
                validatedSignal = sig,
                selectedEvaluation = bestValidated
            )
        }

        val allErrors = evaluations.flatMap { it.detectedErrors }
        val status = when {
            nseStatus != MarketStatus.MARKET_OPEN && nseStatus != MarketStatus.SPECIAL_SESSION ->
                DashboardOptionStatus.MARKET_CLOSED
            allErrors.any {
                it.code == ValidationErrorCode.MISSING_DATA ||
                    it.code == ValidationErrorCode.STALE_OPTION_CHAIN ||
                    it.code == ValidationErrorCode.INCORRECT_IST_TIMESTAMP
            } -> DashboardOptionStatus.DATA_ERROR
            allErrors.any {
                it.code == ValidationErrorCode.POOR_RISK_REWARD ||
                    it.code == ValidationErrorCode.LOW_LIQUIDITY ||
                    it.code == ValidationErrorCode.EXCESSIVE_BID_ASK_SPREAD ||
                    it.code == ValidationErrorCode.HIGH_VOLATILITY
            } -> DashboardOptionStatus.RISK_REJECTED
            else -> DashboardOptionStatus.NO_TRADE
        }

        val reasonText = topDirectional?.rejectionOrDemoReason
            ?: if (status == DashboardOptionStatus.MARKET_CLOSED) {
                "Exchange ${nseStatus.label} in IST. Monitoring continues automatically for next open session."
            } else {
                EXACT_NO_TRADE_MESSAGE
            }

        return NextBestOptionInsight(
            status = status,
            indexName = topDirectional?.indexSymbol ?: "NIFTY50",
            optionType = topDirectional?.recommendedOptionType ?: OptionContractType.NONE,
            strikePrice = topDirectional?.suggestedStrike,
            expiryDateIst = topDirectional?.expiryDateIst ?: IndianMarketClock.getNextExpiryIst("NIFTY50", nowEpochMillis),
            entryLow = null,
            entryHigh = null,
            stopLoss = null,
            target1 = null,
            target2 = null,
            target3 = null,
            riskReward = null,
            confidenceScore = topDirectional?.confidenceScore ?: 0,
            validityIst = "No Active Entry",
            creationTimeIst = nowIst,
            marketDataTimestampIst = nowIst,
            statusReason = reasonText,
            validatedSignal = null,
            selectedEvaluation = topDirectional
        )
    }

    private fun findBestOptionStrike(
        strikes: List<OptionChainStrike>,
        spotPrice: Double,
        step: Int,
        preferredTargetStrike: Double,
        optionType: OptionContractType,
        minVolume: Long,
        minOi: Long,
        maxSpreadPct: Double
    ): Pair<OptionChainStrike, Double>? {
        val candidateBand = max(step * 4.0, spotPrice * 0.025)
        return strikes
            .asSequence()
            .filter { abs(it.strikePrice - spotPrice) <= candidateBand }
            .mapNotNull { st ->
                val ltp = if (optionType == OptionContractType.CE) st.callLtp else st.putLtp
                val vol = if (optionType == OptionContractType.CE) st.callVolume else st.putVolume
                val oi = if (optionType == OptionContractType.CE) st.callOi else st.putOi
                val chgOi = if (optionType == OptionContractType.CE) st.callChangeOi else st.putChangeOi
                val bid = if (optionType == OptionContractType.CE) st.callBid else st.putBid
                val ask = if (optionType == OptionContractType.CE) st.callAsk else st.putAsk

                val validPrice = ltp != null && ltp >= 5.0
                val validVol = (vol ?: 0L) >= minVolume
                val validOi = (oi ?: 0L) >= minOi
                val spreadPct = if (bid != null && ask != null && bid > 0.0 && ask >= bid) {
                    val mid = (bid + ask) / 2.0
                    ((ask - bid) / mid) * 100.0
                } else {
                    Double.MAX_VALUE
                }
                if (!validPrice || !validVol || !validOi || spreadPct > maxSpreadPct) {
                    null
                } else {
                    // Higher liquidity, tighter spread, positive OI buildup, and closeness to ATM/preferred strike
                    val distPenalty = abs(st.strikePrice - preferredTargetStrike) / max(1, step).toDouble() * 8.0
                    val spreadPenalty = spreadPct * 5.0
                    val liqBonus = ((vol ?: 0L).coerceAtMost(500_000L) / 25_000.0) + ((oi ?: 0L).coerceAtMost(1_000_000L) / 50_000.0)
                    val oiBuildupBonus = if ((chgOi ?: 0L) > 0L) 6.0 else 0.0
                    st to (liqBonus + oiBuildupBonus - distPenalty - spreadPenalty)
                }
            }
            .maxByOrNull { it.second }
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
