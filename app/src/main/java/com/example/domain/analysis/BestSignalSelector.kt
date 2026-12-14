package com.example.domain.analysis

import com.example.data.market.OptionChainRepository
import com.example.domain.model.DataFreshness
import com.example.domain.model.FuturesContract
import com.example.domain.model.MarketQuote
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionContractType
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import com.example.domain.validation.MarketDataValidationReport
import com.example.domain.validation.MarketDataValidator
import kotlin.math.abs
import kotlin.math.roundToInt

enum class BestSignalAction(val label: String, val isActionable: Boolean) {
    BUY_CE("BUY CE", true),
    BUY_PE("BUY PE", true),
    BUY_STOCK("BUY STOCK", true),
    BUY_FUTURES("BUY FUTURES", true),
    WAIT("WAIT", false),
    NO_TRADE("NO TRADE", false)
}

/**
 * Single highest-conviction research opportunity across Index F&O, Stock F&O, Futures, and Equities.
 *
 * Strictly research-only — NO ORDER EXECUTION.
 * Output is NEVER fabricated: if data validation fails, market is closed, feed is stale,
 * token is expired, or multi-factor confidence is below threshold, returns WAIT or NO_TRADE.
 */
data class BestOpportunitySignal(
    val action: BestSignalAction,
    val instrumentName: String,
    val instrumentSymbol: String,
    val instrumentType: String, // "INDEX_OPTION", "STOCK_OPTION", "FUTURES", "EQUITY", "NONE"
    val strikePrice: Double? = null,
    val optionType: OptionContractType = OptionContractType.NONE,
    val expiryDate: String? = null,
    val entryZoneLow: Double? = null,
    val entryZoneHigh: Double? = null,
    val stopLoss: Double? = null,
    val target1: Double? = null,
    val target2: Double? = null,
    val riskRewardRatio: Double? = null,
    val generationTimeIst: String,
    val signalExpiryIst: String,
    val underlyingPrice: Double? = null,
    val optionPremium: Double? = null,
    val dataFreshness: DataFreshness,
    val technicalConfirmationSummary: String,
    val optionsConfirmationSummary: String,
    val volumeConfirmationSummary: String,
    val marketStructureSummary: String,
    val orderFlowProxySummary: String,
    val confidenceScore: Int, // 0..100 explainable weighted composite
    val factorBreakdown: List<FactorContribution>,
    val invalidationConditions: List<String>,
    val volatilityRiskNote: String,
    val statusReason: String,
    val candidatesEvaluated: Int = 0
) {
    fun displayHeadline(): String = when (action) {
        BestSignalAction.BUY_CE, BestSignalAction.BUY_PE -> {
            val strikeStr = strikePrice?.toInt()?.toString().orEmpty()
            "${action.label} $instrumentSymbol $strikeStr".trim()
        }
        BestSignalAction.BUY_STOCK, BestSignalAction.BUY_FUTURES ->
            "${action.label} $instrumentSymbol"
        BestSignalAction.WAIT -> "WAIT — MONITOR MARKET STRUCTURE"
        BestSignalAction.NO_TRADE -> "NO TRADE"
    }
}

/**
 * Single Best Signal Selector across Index Options, Stock Options, Futures, and Equities.
 *
 * Enforces:
 * - Zero actionable signals if [MarketDataValidationReport] has ANY blocking failure.
 * - Strictly ONE highest-conviction opportunity (no competing conflicting recommendations).
 * - Minimum confidence threshold (68/100) and minimum Risk:Reward (>= 1.5) for actionable signals.
 */
object BestSignalSelector {

    const val MIN_ACTIONABLE_CONFIDENCE = 68
    const val MIN_RISK_REWARD = 1.5

    fun selectBestOpportunity(
        validationReport: MarketDataValidationReport,
        quotes: List<MarketQuote>,
        optionChains: Map<String, OptionChainSnapshot>,
        futuresMap: Map<String, FuturesContract> = emptyMap(),
        optionChainRepository: OptionChainRepository? = null,
        timeframe: Timeframe = Timeframe.M15,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): BestOpportunitySignal {
        val genIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val expIst = IndianMarketClock.formatIstShort(nowEpochMillis + timeframe.expiryMinutes * 60_000L)

        // HARD SAFETY GATE: Never emit BUY/SELL if DhanHQ validation failed (closed, stale, expired, unconfigured, missing)
        if (!validationReport.isValidForActionableSignals) {
            return noTradeSignal(
                action = BestSignalAction.NO_TRADE,
                reason = validationReport.primaryBlockingReason ?: validationReport.summary,
                genIst = genIst,
                expIst = expIst,
                candidatesEvaluated = quotes.size,
                invalidationConditions = validationReport.blockingIssues.map { it.message }
            )
        }

        val liveQuotes = quotes.filter { q ->
            MarketDataValidator.validateLiveQuote(q, nowEpochMillis).isEmpty() && q.candles.size >= 15
        }
        if (liveQuotes.isEmpty()) {
            return noTradeSignal(
                action = BestSignalAction.WAIT,
                reason = "Awaiting sufficient verified real-time DhanHQ OHLC candles across instruments.",
                genIst = genIst,
                expIst = expIst,
                candidatesEvaluated = quotes.size
            )
        }

        val scoredCandidates = mutableListOf<BestOpportunitySignal>()

        for (quote in liveQuotes) {
            val symbol = quote.instrument.symbol
            val chain = optionChains[symbol]?.takeIf {
                MarketDataValidator.validateOptionChain(it, nowEpochMillis).isEmpty()
            }
            val analysis = SignalAnalysisEngine.analyzeInstrument(
                quote = quote,
                optionChain = chain,
                optionChainRepository = optionChainRepository
            )
            if (analysis.directionBias == SignalDirectionBias.NEUTRAL ||
                analysis.totalConfidenceScore < MIN_ACTIONABLE_CONFIDENCE ||
                analysis.indicators == null
            ) {
                continue
            }

            // 1. Option Candidate (Index or Stock F&O when verified Dhan option chain exists)
            if (chain != null && quote.instrument.isFnoEligible) {
                buildOptionCandidate(quote, chain, analysis, genIst, expIst)?.let { candidate ->
                    if ((candidate.riskRewardRatio ?: 0.0) >= MIN_RISK_REWARD) {
                        scoredCandidates.add(candidate)
                    }
                }
            }

            // 2. Futures Candidate (when verified Dhan futures contract exists & bullish alignment)
            val fut = futuresMap[symbol]?.takeIf {
                it.freshness == DataFreshness.REAL_TIME && (it.contractPrice ?: 0.0) > 0.0
            }
            if (fut != null && analysis.directionBias == SignalDirectionBias.BULLISH) {
                val futPrice = fut.contractPrice!!
                val plan = SignalAnalysisEngine.computeRiskLevels(
                    entryPrice = futPrice,
                    atr = analysis.indicators.atr14,
                    isLong = true,
                    isOptionPremium = false
                )
                if (plan.riskRewardRatio >= MIN_RISK_REWARD) {
                    scoredCandidates.add(
                        BestOpportunitySignal(
                            action = BestSignalAction.BUY_FUTURES,
                            instrumentName = "${quote.instrument.name} Futures",
                            instrumentSymbol = symbol,
                            instrumentType = "FUTURES",
                            expiryDate = fut.expiryIst,
                            entryZoneLow = plan.entryLow,
                            entryZoneHigh = plan.entryHigh,
                            stopLoss = plan.stopLoss,
                            target1 = plan.target1,
                            target2 = plan.target2,
                            riskRewardRatio = plan.riskRewardRatio,
                            generationTimeIst = genIst,
                            signalExpiryIst = expIst,
                            underlyingPrice = quote.lastPrice,
                            dataFreshness = DataFreshness.REAL_TIME,
                            technicalConfirmationSummary = analysis.priceAction.summary,
                            optionsConfirmationSummary = analysis.optionsIntelligence.summary,
                            volumeConfirmationSummary = analysis.volumeIntelligence.summary,
                            marketStructureSummary = analysis.marketStructure.summary,
                            orderFlowProxySummary = analysis.orderFlowProxy.summary,
                            confidenceScore = analysis.totalConfidenceScore,
                            factorBreakdown = analysis.allFactors,
                            invalidationConditions = analysis.invalidationConditions,
                            volatilityRiskNote = plan.volatilityRiskEstimate,
                            statusReason = "Multi-factor DhanHQ Futures confirmation (${analysis.totalConfidenceScore}% explainable score)."
                        )
                    )
                }
            }

            // 3. Equity Candidate (Cash NSE/BSE stock, bullish long setup)
            if (!quote.instrument.isIndex && analysis.directionBias == SignalDirectionBias.BULLISH) {
                val ltp = quote.lastPrice!!
                val plan = SignalAnalysisEngine.computeRiskLevels(
                    entryPrice = ltp,
                    atr = analysis.indicators.atr14,
                    isLong = true,
                    isOptionPremium = false
                )
                if (plan.riskRewardRatio >= MIN_RISK_REWARD) {
                    scoredCandidates.add(
                        BestOpportunitySignal(
                            action = BestSignalAction.BUY_STOCK,
                            instrumentName = quote.instrument.name,
                            instrumentSymbol = symbol,
                            instrumentType = "EQUITY",
                            entryZoneLow = plan.entryLow,
                            entryZoneHigh = plan.entryHigh,
                            stopLoss = plan.stopLoss,
                            target1 = plan.target1,
                            target2 = plan.target2,
                            riskRewardRatio = plan.riskRewardRatio,
                            generationTimeIst = genIst,
                            signalExpiryIst = expIst,
                            underlyingPrice = ltp,
                            dataFreshness = DataFreshness.REAL_TIME,
                            technicalConfirmationSummary = analysis.priceAction.summary,
                            optionsConfirmationSummary = analysis.optionsIntelligence.summary,
                            volumeConfirmationSummary = analysis.volumeIntelligence.summary,
                            marketStructureSummary = analysis.marketStructure.summary,
                            orderFlowProxySummary = analysis.orderFlowProxy.summary,
                            confidenceScore = analysis.totalConfidenceScore,
                            factorBreakdown = analysis.allFactors,
                            invalidationConditions = analysis.invalidationConditions,
                            volatilityRiskNote = plan.volatilityRiskEstimate,
                            statusReason = "Multi-factor DhanHQ Equity confirmation (${analysis.totalConfidenceScore}% explainable score)."
                        )
                    )
                }
            }
        }

        val winner = scoredCandidates
            .sortedWith(
                compareByDescending<BestOpportunitySignal> { it.confidenceScore }
                    .thenByDescending { it.riskRewardRatio ?: 0.0 }
                    .thenByDescending { if (it.instrumentType.contains("OPTION")) 1 else 0 }
            )
            .firstOrNull()

        return winner?.copy(candidatesEvaluated = liveQuotes.size) ?: noTradeSignal(
            action = BestSignalAction.WAIT,
            reason = "No instrument met >=$MIN_ACTIONABLE_CONFIDENCE% multi-factor alignment and >=${MIN_RISK_REWARD} R:R across ${liveQuotes.size} verified instruments.",
            genIst = genIst,
            expIst = expIst,
            candidatesEvaluated = liveQuotes.size
        )
    }

    private fun buildOptionCandidate(
        quote: MarketQuote,
        chain: OptionChainSnapshot,
        analysis: MultiFactorAnalysisResult,
        genIst: String,
        expIst: String
    ): BestOpportunitySignal? {
        val spot = chain.spotPrice ?: quote.lastPrice ?: return null
        val isBullish = analysis.directionBias == SignalDirectionBias.BULLISH
        val optType = if (isBullish) OptionContractType.CE else OptionContractType.PE
        val action = if (isBullish) BestSignalAction.BUY_CE else BestSignalAction.BUY_PE

        // Pick liquid ATM / nearest-ATM strike with valid LTP & non-inverted bid/ask
        val atmStrike = chain.strikes
            .filter { st ->
                val ltp = if (isBullish) st.callLtp else st.putLtp
                val bid = if (isBullish) st.callBid else st.putBid
                val ask = if (isBullish) st.callAsk else st.putAsk
                val greeksOk = MarketDataValidator.validateGreeks(st).isEmpty()
                ltp != null && ltp > 5.0 && greeksOk && (bid == null || ask == null || ask >= bid)
            }
            .minByOrNull { abs(it.strikePrice - spot) } ?: return null

        val premium = (if (isBullish) atmStrike.callLtp else atmStrike.putLtp) ?: return null
        val plan = SignalAnalysisEngine.computeRiskLevels(
            entryPrice = premium,
            atr = analysis.indicators?.atr14 ?: 0.0,
            isLong = true,
            isOptionPremium = true
        )

        return BestOpportunitySignal(
            action = action,
            instrumentName = quote.instrument.name,
            instrumentSymbol = quote.instrument.symbol,
            instrumentType = if (quote.instrument.isIndex) "INDEX_OPTION" else "STOCK_OPTION",
            strikePrice = atmStrike.strikePrice,
            optionType = optType,
            expiryDate = chain.expiryDateIst,
            entryZoneLow = plan.entryLow,
            entryZoneHigh = plan.entryHigh,
            stopLoss = plan.stopLoss,
            target1 = plan.target1,
            target2 = plan.target2,
            riskRewardRatio = plan.riskRewardRatio,
            generationTimeIst = genIst,
            signalExpiryIst = expIst,
            underlyingPrice = spot,
            optionPremium = ((premium * 100.0).roundToInt() / 100.0),
            dataFreshness = DataFreshness.REAL_TIME,
            technicalConfirmationSummary = analysis.priceAction.summary,
            optionsConfirmationSummary = analysis.optionsIntelligence.summary,
            volumeConfirmationSummary = analysis.volumeIntelligence.summary,
            marketStructureSummary = analysis.marketStructure.summary,
            orderFlowProxySummary = analysis.orderFlowProxy.summary,
            confidenceScore = analysis.totalConfidenceScore,
            factorBreakdown = analysis.allFactors,
            invalidationConditions = analysis.invalidationConditions,
            volatilityRiskNote = plan.volatilityRiskEstimate,
            statusReason = "Top multi-factor ${action.label} opportunity across verified DhanHQ feeds."
        )
    }

    private fun noTradeSignal(
        action: BestSignalAction,
        reason: String,
        genIst: String,
        expIst: String,
        candidatesEvaluated: Int,
        invalidationConditions: List<String> = listOf(reason)
    ): BestOpportunitySignal = BestOpportunitySignal(
        action = action,
        instrumentName = "SIGNALORA AI Research Gate",
        instrumentSymbol = "NO_TRADE",
        instrumentType = "NONE",
        generationTimeIst = genIst,
        signalExpiryIst = expIst,
        dataFreshness = DataFreshness.UNAVAILABLE,
        technicalConfirmationSummary = "No confirmed setup",
        optionsConfirmationSummary = "Awaiting verified live confirmation",
        volumeConfirmationSummary = "Awaiting verified volume confirmation",
        marketStructureSummary = "No actionable directional alignment",
        orderFlowProxySummary = "No verified order-book proxy imbalance",
        confidenceScore = 0,
        factorBreakdown = emptyList(),
        invalidationConditions = invalidationConditions,
        volatilityRiskNote = "Capital preservation active — no trade recommended",
        statusReason = reason,
        candidatesEvaluated = candidatesEvaluated
    )
}
