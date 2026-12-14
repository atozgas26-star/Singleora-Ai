package com.example.domain.analysis

import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.BuildupType
import com.example.domain.model.CapitalProtectionConfig
import com.example.domain.model.CapitalProtectionStatus
import com.example.domain.model.CostOfCarryState
import com.example.domain.model.DataFreshness
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.EvidenceScoreBreakdown
import com.example.domain.model.FeedConnectionDashboardState
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.FuturesContract
import com.example.domain.model.FuturesIntelligenceReport
import com.example.domain.model.IndexOptionEvaluation
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketRegimeType
import com.example.domain.model.MarketSegment
import com.example.domain.model.NextBestTradeOpportunity
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionContractType
import com.example.domain.model.OptionGreeksSnapshot
import com.example.domain.model.OrderFlowTelemetry
import com.example.domain.model.SignalConfirmationStage
import com.example.domain.model.Timeframe
import com.example.domain.model.TradeActionType
import com.example.domain.model.TradingSignal
import com.example.domain.time.IndianMarketClock
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Evaluates Futures Intelligence (Index & Stock Futures), Stock Options (F&O Equities),
 * and selects the single highest-ranked Opportunity across all supported Indian markets.
 */
object FuturesAndOptionsIntelligenceEngine {

    fun analyzeFuturesContract(
        contract: FuturesContract?,
        spotQuote: MarketQuote?
    ): FuturesIntelligenceReport {
        val sym = spotQuote?.instrument?.symbol ?: contract?.symbol?.removeSuffix("-FUT") ?: "NIFTY50"
        val inst = IndianMarketCatalog.findBySymbol(sym)
        val spot = contract?.spotPrice ?: spotQuote?.lastPrice
        val futPx = contract?.contractPrice
        val basis = if (spot != null && futPx != null) round2(futPx - spot) else contract?.basis
        val basisPct = if (spot != null && spot > 0.0 && basis != null) round2((basis / spot) * 100.0) else null

        val carryState = when {
            basisPct == null -> CostOfCarryState.UNAVAILABLE
            basisPct > 0.10 -> CostOfCarryState.CONTANGO
            basisPct < -0.10 -> CostOfCarryState.BACKWARDATION
            else -> CostOfCarryState.FAIR_VALUE
        }

        val rolloverRisk = when {
            contract == null || contract.freshness != DataFreshness.REAL_TIME -> "Rollover status unavailable without live futures contract feed"
            contract.expiryIst.contains(IndianMarketClock.formatIstShort(System.currentTimeMillis()).substringBefore(",")) ->
                "EXPIRY DAY ROLLOVER RISK — Avoid new near-month futures"
            else -> "Normal rollover window (${contract.expiryIst})"
        }

        val oiSummary = when (contract?.buildup) {
            BuildupType.LONG_BUILDUP -> "Price rising + OI rising -> Institutional Long Buildup"
            BuildupType.SHORT_BUILDUP -> "Price falling + OI rising -> Short Buildup pressure"
            BuildupType.SHORT_COVERING -> "Price rising + OI falling -> Short Covering rally"
            BuildupType.LONG_UNWINDING -> "Price falling + OI falling -> Long Unwinding"
            else -> if (contract?.freshness == DataFreshness.REAL_TIME) "Neutral OI flow" else "OI interpretation unavailable (Live F&O feed required)"
        }

        return FuturesIntelligenceReport(
            symbol = sym,
            exchange = inst?.exchange ?: com.example.domain.model.Exchange.NSE,
            isIndexFutures = inst?.isIndex ?: true,
            spotPrice = spot,
            futuresPrice = futPx,
            basis = basis,
            basisPct = basisPct,
            costOfCarryState = carryState,
            openInterest = contract?.openInterest,
            changeInOi = contract?.changeInOi,
            volume = contract?.volume,
            buildup = contract?.buildup ?: BuildupType.NEUTRAL,
            rolloverRiskLabel = rolloverRisk,
            oiPriceSummary = oiSummary,
            contractLotSize = contract?.contractLotSize,
            expiryIst = contract?.expiryIst ?: "Monthly Expiry (Last Thu 15:30 IST)",
            freshness = contract?.freshness ?: DataFreshness.UNAVAILABLE,
            isVerifiedLive = contract?.freshness == DataFreshness.REAL_TIME && futPx != null && contract.openInterest != null,
            statusMessage = contract?.statusMessage ?: "Futures feed unavailable."
        )
    }

    fun selectNextBestOpportunity(
        quotes: List<MarketQuote>,
        optionEvaluations: List<IndexOptionEvaluation>,
        optionChains: Map<String, OptionChainSnapshot>,
        futuresMap: Map<String, FuturesContract>,
        candidateSignals: List<TradingSignal>,
        eventShield: EventShieldStatus,
        protectionStatus: CapitalProtectionStatus,
        feedState: FeedConnectionDashboardState,
        activeOpenSignalsCount: Int,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): NextBestTradeOpportunity {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val config = protectionStatus.config
        val quoteMap = quotes.associateBy { it.instrument.symbol }

        // 1. Feed Disconnect / Offline / Connecting / Stale / Provider Not Configured / Auth Failed / Capital Lock / Active Position Gates
        if (feedState.connectionStatus == FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED ||
            feedState.connectionStatus == FeedConnectionStatus.FEED_DISCONNECTED ||
            feedState.connectionStatus == FeedConnectionStatus.OFFLINE ||
            feedState.connectionStatus == FeedConnectionStatus.CONNECTING ||
            feedState.connectionStatus == FeedConnectionStatus.RECONNECTING ||
            feedState.connectionStatus == FeedConnectionStatus.STALE_OPTION_CHAIN ||
            feedState.connectionStatus == FeedConnectionStatus.AUTHENTICATION_FAILED
        ) {
            return buildHoldOpportunity(
                stage = SignalConfirmationStage.DATA_UNAVAILABLE,
                headline = feedState.connectionStatus.label,
                explanation = feedState.feedErrors.firstOrNull()
                    ?: "Market data feed unavailable (${feedState.connectionStatus.label}). Live setups withheld to protect capital.",
                freshness = DataFreshness.UNAVAILABLE,
                nowIst = nowIst
            )
        }

        if (protectionStatus.isRiskLocked) {
            return buildHoldOpportunity(
                stage = SignalConfirmationStage.REJECT,
                headline = "WAIT — CAPITAL GUARDIAN RISK LOCK",
                explanation = protectionStatus.lockReason ?: protectionStatus.safeguardSummary,
                freshness = quotes.firstOrNull()?.freshness ?: DataFreshness.UNAVAILABLE,
                nowIst = nowIst
            )
        }

        if (eventShield.isPausedForNewSignals) {
            return buildHoldOpportunity(
                stage = SignalConfirmationStage.WAIT_EVENT_RISK,
                headline = "WAIT — EVENT RISK",
                explanation = eventShield.summary,
                freshness = quotes.firstOrNull()?.freshness ?: DataFreshness.DELAYED,
                nowIst = nowIst
            )
        }

        if (activeOpenSignalsCount >= 1) {
            return buildHoldOpportunity(
                stage = SignalConfirmationStage.NO_TRADE,
                headline = "WAIT — 1 ACTIVE POSITION ALREADY OPEN",
                explanation = "Capital discipline limits active recommendations to 1 best trade at a time. Existing EXIT & SL/Target tracking continues.",
                freshness = quotes.firstOrNull()?.freshness ?: DataFreshness.DELAYED,
                nowIst = nowIst
            )
        }

        // 2. Score all candidate signals across Options, Futures, and Equities
        val evaluated = mutableListOf<NextBestTradeOpportunity>()
        for (sig in candidateSignals) {
            val quote = quoteMap[sig.instrument.symbol] ?: continue
            val isOption = sig.optionType != OptionContractType.NONE
            val chain = if (isOption) optionChains[sig.instrument.symbol] else null
            val matchedStrike = if (isOption && chain != null) {
                chain.strikes.firstOrNull { it.strikePrice == sig.strikePrice }
            } else null
            val fut = futuresMap[sig.instrument.symbol]
            val futReport = if (fut != null && (sig.instrument.segment.supportsFutures || fut.freshness == DataFreshness.REAL_TIME)) {
                analyzeFuturesContract(fut, quote)
            } else null

            val action = when {
                sig.optionType == OptionContractType.CE -> TradeActionType.BUY_CE
                sig.optionType == OptionContractType.PE -> TradeActionType.BUY_PE
                sig.instrument.segment.supportsFutures && sig.signalType.name.contains("BUY") -> TradeActionType.BUY_FUTURES
                sig.instrument.segment.supportsFutures && sig.signalType.name.contains("SELL") -> TradeActionType.SELL_FUTURES
                sig.signalType.name.contains("SELL") -> TradeActionType.SELL_EQUITY
                else -> TradeActionType.BUY_EQUITY
            }

            val spreadPct = if (isOption && matchedStrike != null) {
                val bid = if (sig.optionType == OptionContractType.CE) matchedStrike.callBid else matchedStrike.putBid
                val ask = if (sig.optionType == OptionContractType.CE) matchedStrike.callAsk else matchedStrike.putAsk
                if (bid != null && ask != null && bid > 0.0 && ask >= bid) {
                    round2(((ask - bid) / ((bid + ask) / 2.0)) * 100.0)
                } else null
            } else null

            val verifiedLot = when {
                isOption -> IndianMarketCatalog.verifiedLotSizeOrNull(chain?.contractLotSize)
                sig.instrument.segment.supportsFutures -> IndianMarketCatalog.verifiedLotSizeOrNull(fut?.contractLotSize)
                else -> 1
            }

            val entryMid = (sig.entryLow + sig.entryHigh) / 2.0
            val maxEntry = if (action.isLongDirection) {
                round2(sig.entryHigh * 1.015)
            } else {
                round2(sig.entryLow * 0.985)
            }

            val currentPx = if (isOption && matchedStrike != null) {
                if (sig.optionType == OptionContractType.CE) matchedStrike.callLtp else matchedStrike.putLtp
            } else quote.lastPrice

            val isMissed = MarketRegimeAndOrderFlowEngine.checkMissedEntry(
                currentPrice = currentPx,
                entryLow = sig.entryLow,
                entryHigh = sig.entryHigh,
                maxAcceptableEntry = maxEntry,
                isLongDirection = action.isLongDirection
            )

            val costEst = StrictEvidenceScoringEngine.computeStatutoryChargesAndSize(
                segment = sig.instrument.segment,
                isLong = action.isLongDirection,
                entryPrice = entryMid,
                stopLoss = sig.stopLoss,
                target1 = sig.target1,
                verifiedLotSize = verifiedLot,
                config = config
            )

            val regime = MarketRegimeAndOrderFlowEngine.detectRegime(quote, sig.indicators, chain, eventShield)
            val pa = MarketRegimeAndOrderFlowEngine.evaluatePriceActionQuality(
                candles = quote.candles,
                indicators = sig.indicators,
                isBullishSetup = action.isLongDirection,
                higherTimeframeQuote = null
            )
            val orderFlow = MarketRegimeAndOrderFlowEngine.evaluateOrderFlow(
                spotPrice = quote.lastPrice,
                vwap = sig.indicators.vwap,
                strike = matchedStrike,
                isCall = sig.optionType == OptionContractType.CE,
                futures = fut
            )

            val volOrOi = if (isOption && matchedStrike != null) {
                if (sig.optionType == OptionContractType.CE) matchedStrike.callVolume else matchedStrike.putVolume
            } else quote.volume

            val expiryValid = sig.expiryDateIst.isNullOrBlank() ||
                !IndianMarketClock.isIstTimestampExpired(sig.expiryDateIst, nowEpochMillis)

            val (rawStage, breakdown) = StrictEvidenceScoringEngine.scoreCandidate(
                actionType = action,
                quote = quote,
                pa = pa,
                regime = regime,
                orderFlow = orderFlow,
                eventShield = eventShield,
                costEstimate = costEst,
                spreadPct = spreadPct,
                minLiquidityVolume = config.minLiquidityVolume,
                maxSpreadPct = config.maxSpreadPct,
                volumeOrOiVerified = volOrOi,
                expiryValid = expiryValid,
                isRiskLocked = protectionStatus.isRiskLocked,
                nowEpochMillis = nowEpochMillis
            )

            val finalStage = if (isMissed && rawStage in setOf(SignalConfirmationStage.ENTER_WINDOW, SignalConfirmationStage.SETUP_DETECTED)) {
                SignalConfirmationStage.MISSED_ENTRY
            } else rawStage

            val greeks = if (isOption && matchedStrike != null) {
                if (sig.optionType == OptionContractType.CE) {
                    OptionGreeksSnapshot(
                        delta = matchedStrike.callDelta,
                        gamma = matchedStrike.callGamma,
                        theta = matchedStrike.callTheta,
                        vega = matchedStrike.callVega,
                        iv = matchedStrike.callIv,
                        rho = matchedStrike.callRho,
                        source = matchedStrike.greeksSource
                    )
                } else {
                    OptionGreeksSnapshot(
                        delta = matchedStrike.putDelta,
                        gamma = matchedStrike.putGamma,
                        theta = matchedStrike.putTheta,
                        vega = matchedStrike.putVega,
                        iv = matchedStrike.putIv,
                        rho = matchedStrike.putRho,
                        source = matchedStrike.greeksSource
                    )
                }
            } else null

            val expEpoch = IndianMarketClock.parseIstShortToEpochMillis(sig.expiresAtIst)
            val countdownSec = if (expEpoch != null) max(0L, (expEpoch - nowEpochMillis) / 1000L) else 0L

            evaluated.add(
                NextBestTradeOpportunity(
                    actionType = action,
                    confirmationStage = finalStage,
                    displayTitle = sig.actionHeadline(),
                    instrumentSymbol = sig.instrument.symbol,
                    tradingSymbol = sig.tradingSymbol,
                    exchange = sig.instrument.exchange,
                    segment = sig.instrument.segment,
                    timeframe = sig.timeframe,
                    regime = regime,
                    evidenceBreakdown = breakdown,
                    entryZoneLow = sig.entryLow,
                    entryZoneHigh = sig.entryHigh,
                    maxAcceptableEntry = maxEntry,
                    currentMarketPrice = currentPx,
                    stopLoss = sig.stopLoss,
                    target1 = sig.target1,
                    target2 = sig.target2,
                    target3 = sig.target3,
                    verifiedLotSize = verifiedLot,
                    suggestedQuantity = costEst.suggestedQuantity,
                    maxLossInr = costEst.maxLossInr,
                    grossRewardInr = costEst.grossRewardInr,
                    netRewardAfterCostsInr = costEst.netRewardAfterCostsInr,
                    estimatedChargesAndSlippageInr = costEst.estimatedChargesAndSlippageInr,
                    netRiskReward = costEst.netRiskRewardRatio,
                    invalidationRule = "Invalidate immediately if LTP crosses SL ₹${sig.stopLoss} or ${if (action.isLongDirection) "breaks below Supertrend/S1" else "reclaims Supertrend/R1"}.",
                    setupTimestampIst = sig.generatedAtIst,
                    triggerTimestampIst = if (finalStage == SignalConfirmationStage.ENTER_WINDOW) nowIst else null,
                    marketDataTimestampIst = sig.marketDataTimestampIst,
                    expiresAtIst = sig.expiresAtIst,
                    expiryCountdownSeconds = countdownSec,
                    isMissedEntry = isMissed,
                    dataFreshness = sig.freshness,
                    linkedSignal = sig,
                    optionGreeks = greeks,
                    futuresReport = futReport,
                    orderFlow = orderFlow,
                    shortSellingNote = if (action.isIntradayShortOnly) "INTRADAY SHORT ONLY (MIS) — Delivery shorting prohibited in Indian equities." else null,
                    statusHeadline = "${finalStage.label} • ${sig.actionHeadline()}",
                    statusExplanation = if (isMissed) {
                        "MISSED ENTRY: Market moved beyond max entry ₹$maxEntry. Original entry zone preserved (never chased)."
                    } else {
                        sig.technicalExplanation
                    }
                )
            )
        }

        // Rank: ENTER_WINDOW > SETUP_DETECTED > WAIT, and highest evidence score
        val best = evaluated
            .sortedWith(
                compareByDescending<NextBestTradeOpportunity> {
                    when (it.confirmationStage) {
                        SignalConfirmationStage.ENTER_WINDOW -> 4
                        SignalConfirmationStage.SETUP_DETECTED -> 3
                        SignalConfirmationStage.WAIT -> 2
                        SignalConfirmationStage.MISSED_ENTRY -> 1
                        else -> 0
                    }
                }.thenByDescending { it.evidenceBreakdown.totalScore }
                    .thenByDescending { it.netRiskReward ?: 0.0 }
            )
            .firstOrNull()

        return best ?: buildHoldOpportunity(
            stage = SignalConfirmationStage.NO_TRADE,
            headline = AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE,
            explanation = optionEvaluations.firstOrNull { it.rejectionOrDemoReason != null }?.rejectionOrDemoReason
                ?: "No Indian Equity, Futures, or Index/Stock Option setup satisfies strict safety & 99/100 evidence checks right now.",
            freshness = quotes.firstOrNull()?.freshness ?: DataFreshness.DELAYED,
            nowIst = nowIst
        )
    }

    private fun buildHoldOpportunity(
        stage: SignalConfirmationStage,
        headline: String,
        explanation: String,
        freshness: DataFreshness,
        nowIst: String
    ): NextBestTradeOpportunity {
        return NextBestTradeOpportunity(
            actionType = TradeActionType.NO_TRADE,
            confirmationStage = stage,
            displayTitle = headline,
            instrumentSymbol = "NIFTY50",
            tradingSymbol = "NO_TRADE",
            exchange = com.example.domain.model.Exchange.NSE,
            segment = MarketSegment.INDEX_OPTIONS,
            timeframe = Timeframe.M15,
            regime = if (stage == SignalConfirmationStage.DATA_UNAVAILABLE) MarketRegimeType.DATA_UNAVAILABLE else MarketRegimeType.SIDEWAYS_CHOP,
            evidenceBreakdown = EvidenceScoreBreakdown(
                totalScore = 0,
                thresholdForEnter = 99,
                categories = emptyList(),
                passedChecks = emptyList(),
                failedChecks = listOf(headline),
                missingInformation = if (stage == SignalConfirmationStage.DATA_UNAVAILABLE) listOf(explanation) else emptyList(),
                rejectionReasons = listOf(explanation),
                explanationNote = "Strict 99/100 Evidence Gate prevents marginal or unsafe setups."
            ),
            entryZoneLow = null,
            entryZoneHigh = null,
            maxAcceptableEntry = null,
            currentMarketPrice = null,
            stopLoss = null,
            target1 = null,
            target2 = null,
            target3 = null,
            verifiedLotSize = null,
            suggestedQuantity = null,
            maxLossInr = null,
            grossRewardInr = null,
            netRewardAfterCostsInr = null,
            estimatedChargesAndSlippageInr = null,
            netRiskReward = null,
            invalidationRule = "No active trade setup.",
            setupTimestampIst = nowIst,
            triggerTimestampIst = null,
            marketDataTimestampIst = nowIst,
            expiresAtIst = nowIst,
            expiryCountdownSeconds = 0L,
            isMissedEntry = false,
            dataFreshness = freshness,
            linkedSignal = null,
            orderFlow = OrderFlowTelemetry(
                isAvailable = false,
                statusLabel = "ORDER FLOW DATA UNAVAILABLE",
                bidQty = null,
                askQty = null,
                imbalanceRatio = null,
                aggressiveDelta = null,
                volumeDelta = null,
                vwapDistancePct = null,
                liquiditySweepDetected = false,
                absorptionZoneLabel = null,
                interpretation = "Order flow inactive while standing aside."
            ),
            statusHeadline = headline,
            statusExplanation = explanation
        )
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
