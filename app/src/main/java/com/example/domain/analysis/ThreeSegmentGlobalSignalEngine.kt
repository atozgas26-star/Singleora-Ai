package com.example.domain.analysis

import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.DataFreshness
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.Exchange
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.domain.model.OptionGreeksSnapshot
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalType
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class TradingSegmentEngine(val label: String, val shortLabel: String) {
    EQUITY_STOCKS("Equity Stocks (NSE / BSE)", "Equity Stocks"),
    STOCK_OPTIONS("Stock Options F&O", "Stock Options"),
    INDEX_OPTIONS("Index Options F&O", "Index Options")
}

enum class SegmentDecisionType(val label: String) {
    BUY("BUY"),
    SELL("SELL"),
    BUY_CE("BUY CE"),
    BUY_PE("BUY PE"),
    NO_TRADE("NO TRADE");

    val isActionable: Boolean
        get() = this != NO_TRADE

    val isBullish: Boolean
        get() = this == BUY || this == BUY_CE

    val isBearish: Boolean
        get() = this == SELL || this == BUY_PE
}

data class RiskGuardianVerdict(
    val passed: Boolean,
    val dataFreshnessOk: Boolean,
    val exchangeEligible: Boolean,
    val expiryAndLotValid: Boolean,
    val liquidityAndSpreadOk: Boolean,
    val riskRewardOk: Boolean,
    val volatilitySafe: Boolean,
    val dataComplete: Boolean,
    val blockingReasons: List<String> = emptyList()
)

data class SegmentResearchDecision(
    val engine: TradingSegmentEngine,
    val decision: SegmentDecisionType,
    val symbol: String,
    val displayName: String,
    val exchange: Exchange,
    val underlyingSymbol: String = symbol,
    val optionType: OptionContractType = OptionContractType.NONE,
    val strikePrice: Double? = null,
    val expiryDateIst: String? = null,
    val lotSize: Int? = null,
    val entryPrice: Double? = null,
    val entryRangeLow: Double? = null,
    val entryRangeHigh: Double? = null,
    val stopLoss: Double? = null,
    val target1: Double? = null,
    val target2: Double? = null,
    val riskReward: Double? = null,
    val confidenceScore: Int = 0,
    val marketDirection: String = "NEUTRAL",
    val reasoning: String,
    val signalTimestampIst: String,
    val signalValidityIst: String,
    val freshness: DataFreshness = DataFreshness.UNAVAILABLE,
    val qualityScore: Double = 0.0,
    val openInterest: Long? = null,
    val changeInOi: Long? = null,
    val volume: Long? = null,
    val impliedVolatility: Double? = null,
    val bidAskSpreadPct: Double? = null,
    val greeks: OptionGreeksSnapshot? = null,
    val marketBreadthSummary: String? = null,
    val riskGuardian: RiskGuardianVerdict
) {
    val contractHeadline: String
        get() = when {
            !decision.isActionable -> "NO TRADE — $displayName"
            optionType != OptionContractType.NONE && strikePrice != null ->
                "${decision.label} $underlyingSymbol ${strikePrice.toInt()} ${optionType.label}"
            else -> "${decision.label} $symbol (${exchange.name})"
        }
}

data class RejectedCandidateSummary(
    val engine: TradingSegmentEngine,
    val symbol: String,
    val displayName: String,
    val candidateDecision: SegmentDecisionType,
    val confidenceScore: Int,
    val riskReward: Double?,
    val qualityScore: Double,
    val rejectionReason: String
)

data class GlobalBestSignalReport(
    val globalBest: SegmentResearchDecision,
    val hasQualifiedGlobalTrade: Boolean,
    val selectionRationale: String,
    val equityBest: SegmentResearchDecision,
    val stockOptionsBest: SegmentResearchDecision,
    val indexOptionsBest: SegmentResearchDecision,
    val allIndexEvaluations: List<SegmentResearchDecision>,
    val rejectedCandidates: List<RejectedCandidateSummary>,
    val marketBreadthSummary: String,
    val generatedAtIst: String,
    val manualExecutionOnly: Boolean = true
)

/**
 * Three Independent AI Market Research Engines + Central Global Best Signal AI + AI Risk Guardian.
 *
 * - Engine A: Equity Stocks (NSE & BSE) -> BUY / SELL / NO TRADE
 * - Engine B: Stock Options F&O (NSE & BSE eligible stocks) -> BUY CE / BUY PE / NO TRADE
 * - Engine C: Index Options F&O (NIFTY, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX, BANKEX) -> BUY CE / BUY PE / NO TRADE
 * - Global Best Signal AI: Independently compares A, B, and C, enforces Risk Guardian & anti-contradiction rules,
 *   and selects at most ONE strongest qualified overall opportunity (or explicit NO TRADE).
 *
 * Strictly manual research & signal generation only — never executes broker orders, never fabricates live data,
 * and never promises profits or zero losses.
 */
object ThreeSegmentGlobalSignalEngine {

    private const val EQUITY_MIN_VOLUME = 20_000L
    private const val STOCK_OPT_MIN_VOLUME = 1_500L
    private const val STOCK_OPT_MIN_OI = 5_000L
    private const val INDEX_OPT_MIN_VOLUME = 5_000L
    private const val INDEX_OPT_MIN_OI = 10_000L
    private const val MAX_SPREAD_PCT = 3.5
    private const val MAX_EQUITY_ATR_PCT = 5.5
    private const val MAX_OPTION_IV_PCT = 75.0
    private const val MAX_INDIA_VIX = 32.0

    fun evaluateGlobalBestSignal(
        quotes: List<MarketQuote>,
        optionChainsBySymbol: Map<String, OptionChainSnapshot>,
        activeRecords: List<SignalRecordDoc>,
        eventShield: EventShieldStatus?,
        enginePaused: Boolean,
        dailyRiskCapReached: Boolean,
        minConfidenceThreshold: Int = 65,
        minRiskReward: Double = 1.5,
        requireRealTimeEquities: Boolean = false,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): GlobalBestSignalReport {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val breadth = computeMarketBreadth(quotes)
        val activeNonTerminal = activeRecords.filter { !it.statusEnum().isTerminal() }

        // Run all three independent market engines
        val (equityBest, equityRejected) = analyzeEquityStocks(
            quotes = quotes,
            activeRecords = activeNonTerminal,
            minConfidence = minConfidenceThreshold,
            minRiskReward = minRiskReward,
            requireRealTime = requireRealTimeEquities,
            nowEpochMillis = nowEpochMillis
        )

        val (stockOptBest, stockOptRejected) = analyzeStockOptions(
            quotes = quotes,
            optionChainsBySymbol = optionChainsBySymbol,
            activeRecords = activeNonTerminal,
            eventShield = eventShield,
            minConfidence = minConfidenceThreshold,
            minRiskReward = minRiskReward,
            nowEpochMillis = nowEpochMillis
        )

        val (indexOptBest, allIndices, indexOptRejected) = analyzeIndexOptions(
            quotes = quotes,
            optionChainsBySymbol = optionChainsBySymbol,
            activeRecords = activeNonTerminal,
            eventShield = eventShield,
            breadthSummary = breadth.summary,
            breadthBullishBias = breadth.bullishRatio,
            minConfidence = minConfidenceThreshold,
            minRiskReward = minRiskReward,
            nowEpochMillis = nowEpochMillis
        )

        val allRejected = (equityRejected + stockOptRejected + indexOptRejected).toMutableList()

        // Global Risk Guardian halt checks (Engine paused, High-impact event, Daily Risk Cap)
        if (enginePaused || eventShield?.isPausedForNewSignals == true || dailyRiskCapReached) {
            val haltReason = when {
                enginePaused -> "Signal Engine is paused by Owner Settings. Active signals remain monitored."
                eventShield?.isPausedForNewSignals == true -> "AI Risk Guardian Event Shield active: ${eventShield.summary}"
                else -> "AI Risk Guardian Daily Risk Cap reached. Standing aside to preserve capital."
            }
            val haltedGlobal = buildNoTradeDecision(
                engine = TradingSegmentEngine.INDEX_OPTIONS,
                symbol = "GLOBAL",
                displayName = "Global Best Signal",
                exchange = Exchange.NSE,
                reasoning = haltReason,
                nowIst = nowIst,
                freshness = quotes.firstOrNull()?.freshness ?: DataFreshness.UNAVAILABLE,
                blockingReasons = listOf(haltReason),
                breadthSummary = breadth.summary
            )
            return GlobalBestSignalReport(
                globalBest = haltedGlobal,
                hasQualifiedGlobalTrade = false,
                selectionRationale = "NO TRADE — $haltReason",
                equityBest = equityBest,
                stockOptionsBest = stockOptBest,
                indexOptionsBest = indexOptBest,
                allIndexEvaluations = allIndices,
                rejectedCandidates = allRejected.sortedByDescending { it.qualityScore }.take(15),
                marketBreadthSummary = breadth.summary,
                generatedAtIst = nowIst
            )
        }

        // Gather qualified candidates from all three independent engines
        val qualifiedAcrossSegments = listOf(equityBest, stockOptBest, indexOptBest)
            .filter { cand ->
                cand.decision.isActionable &&
                    cand.riskGuardian.passed &&
                    !IndianMarketClock.isIstTimestampExpired(cand.signalValidityIst, nowEpochMillis) &&
                    !hasContradictoryActivePosition(cand, activeNonTerminal)
            }
            .sortedWith(
                compareByDescending<SegmentResearchDecision> { it.qualityScore }
                    .thenByDescending { it.confidenceScore }
                    .thenByDescending { it.riskReward ?: 0.0 }
            )

        if (qualifiedAcrossSegments.isEmpty()) {
            val topReasons = listOf(equityBest, stockOptBest, indexOptBest)
                .map { "${it.engine.shortLabel}: ${it.riskGuardian.blockingReasons.firstOrNull() ?: it.reasoning}" }
            val noTradeGlobal = buildNoTradeDecision(
                engine = TradingSegmentEngine.INDEX_OPTIONS,
                symbol = "GLOBAL",
                displayName = "Global Best Signal",
                exchange = Exchange.NSE,
                reasoning = "All 3 independent engines evaluated. No setup passed AI Risk Guardian freshness, liquidity, R:R, and volatility checks.",
                nowIst = nowIst,
                freshness = quotes.firstOrNull { it.freshness != DataFreshness.UNAVAILABLE }?.freshness ?: DataFreshness.UNAVAILABLE,
                blockingReasons = topReasons,
                breadthSummary = breadth.summary
            )
            return GlobalBestSignalReport(
                globalBest = noTradeGlobal,
                hasQualifiedGlobalTrade = false,
                selectionRationale = "NO TRADE — None of the 3 engines cleared AI Risk Guardian validation. " + topReasons.joinToString(" | "),
                equityBest = equityBest,
                stockOptionsBest = stockOptBest,
                indexOptionsBest = indexOptBest,
                allIndexEvaluations = allIndices,
                rejectedCandidates = allRejected.sortedByDescending { it.qualityScore }.take(15),
                marketBreadthSummary = breadth.summary,
                generatedAtIst = nowIst
            )
        }

        val winner = qualifiedAcrossSegments.first()
        val runnersUp = qualifiedAcrossSegments.drop(1)
        runnersUp.forEach { loser ->
            allRejected.add(
                0,
                RejectedCandidateSummary(
                    engine = loser.engine,
                    symbol = loser.symbol,
                    displayName = loser.displayName,
                    candidateDecision = loser.decision,
                    confidenceScore = loser.confidenceScore,
                    riskReward = loser.riskReward,
                    qualityScore = loser.qualityScore,
                    rejectionReason = "Outranked by ${winner.engine.shortLabel} (${winner.contractHeadline}, Quality ${fmt(winner.qualityScore)} vs ${fmt(loser.qualityScore)}, Conf ${winner.confidenceScore}% vs ${loser.confidenceScore}%, R:R 1:${fmt(winner.riskReward ?: 0.0)} vs 1:${fmt(loser.riskReward ?: 0.0)})."
                )
            )
        }

        val comparisonParts = mutableListOf<String>()
        comparisonParts.add(
            "Selected ${winner.contractHeadline} (${winner.engine.shortLabel}) with Quality ${fmt(winner.qualityScore)}, Confidence ${winner.confidenceScore}%, and R:R 1:${fmt(winner.riskReward ?: 0.0)}."
        )
        if (runnersUp.isNotEmpty()) {
            val beatText = runnersUp.joinToString("; ") { r ->
                "${r.engine.shortLabel} ${r.contractHeadline} (Quality ${fmt(r.qualityScore)}, Conf ${r.confidenceScore}%, R:R 1:${fmt(r.riskReward ?: 0.0)})"
            }
            comparisonParts.add("Stronger risk-adjusted score & liquidity than qualified alternatives: $beatText.")
        }
        val nonQualifiedSegments = listOf(equityBest, stockOptBest, indexOptBest)
            .filter { !it.decision.isActionable }
        if (nonQualifiedSegments.isNotEmpty()) {
            val withheld = nonQualifiedSegments.joinToString("; ") { s ->
                "${s.engine.shortLabel} stayed NO TRADE (${s.riskGuardian.blockingReasons.firstOrNull() ?: "conditions unverified"})"
            }
            comparisonParts.add("Other segments stood aside: $withheld.")
        }
        comparisonParts.add("Manual execution only — Owner confirms every trade.")

        return GlobalBestSignalReport(
            globalBest = winner,
            hasQualifiedGlobalTrade = true,
            selectionRationale = comparisonParts.joinToString(" "),
            equityBest = equityBest,
            stockOptionsBest = stockOptBest,
            indexOptionsBest = indexOptBest,
            allIndexEvaluations = allIndices,
            rejectedCandidates = allRejected.distinctBy { "${it.engine.name}:${it.symbol}:${it.candidateDecision.name}" }
                .sortedByDescending { it.qualityScore }
                .take(15),
            marketBreadthSummary = breadth.summary,
            generatedAtIst = nowIst
        )
    }

    /**
     * ENGINE A: EQUITY STOCKS (NSE & BSE listed stocks -> BUY / SELL / NO TRADE)
     */
    fun analyzeEquityStocks(
        quotes: List<MarketQuote>,
        activeRecords: List<SignalRecordDoc> = emptyList(),
        minConfidence: Int = 65,
        minRiskReward: Double = 1.5,
        requireRealTime: Boolean = false,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Pair<SegmentResearchDecision, List<RejectedCandidateSummary>> {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val validityIst = IndianMarketClock.calculateSignalExpiryIst(Timeframe.M15, nowEpochMillis)
        val equityQuotes = quotes.filter {
            !it.instrument.isIndex &&
                it.instrument.exchange in setOf(Exchange.NSE, Exchange.BSE) &&
                it.instrument.segment != MarketSegment.CURRENCY_DERIVATIVES &&
                it.instrument.segment != MarketSegment.COMMODITY_DERIVATIVES
        }

        val qualified = mutableListOf<SegmentResearchDecision>()
        val rejected = mutableListOf<RejectedCandidateSummary>()

        for (q in equityQuotes) {
            val ltp = q.lastPrice
            val isFreshEnough = when {
                q.freshness == DataFreshness.UNAVAILABLE -> false
                requireRealTime -> q.freshness == DataFreshness.REAL_TIME
                else -> q.freshness == DataFreshness.REAL_TIME || q.freshness == DataFreshness.DELAYED
            }
            val dataComplete = ltp != null && ltp > 0.0 && q.candles.size >= 15
            if (!isFreshEnough || !dataComplete) {
                rejected.add(
                    RejectedCandidateSummary(
                        engine = TradingSegmentEngine.EQUITY_STOCKS,
                        symbol = q.instrument.symbol,
                        displayName = q.instrument.name,
                        candidateDecision = SegmentDecisionType.NO_TRADE,
                        confidenceScore = 0,
                        riskReward = null,
                        qualityScore = 0.0,
                        rejectionReason = if (!isFreshEnough) "Data freshness check failed (${q.freshness.label})." else "Incomplete OHLC candle history (<15 bars)."
                    )
                )
                continue
            }

            val price = requireNotNull(ltp)
            val ind = TechnicalIndicatorEngine.analyzeAll(q.candles)
            val lastCandle = q.candles.last()
            val avgVol = q.candles.takeLast(15).map { it.volume }.average().takeIf { it > 0.0 } ?: 1.0
            val volRatio = (q.volume?.toDouble() ?: lastCandle.volume.toDouble()) / avgVol
            val atrPct = (ind.atr14 / price) * 100.0
            val shockBarPct = ((lastCandle.high - lastCandle.low) / price) * 100.0
            val volatilitySafe = atrPct <= MAX_EQUITY_ATR_PCT && shockBarPct <= 4.5
            val liquidityOk = (q.volume ?: lastCandle.volume) >= EQUITY_MIN_VOLUME

            var bullScore = 0
            var bearScore = 0
            val factors = mutableListOf<String>()

            // Trend & Structure
            if (ind.supertrendBullish) {
                bullScore += 2; factors.add("Supertrend Bullish")
            } else {
                bearScore += 2; factors.add("Supertrend Bearish")
            }
            if (price > ind.ema20 && ind.ema9 > ind.ema20) {
                bullScore += 2; factors.add("EMA9>EMA20 uptrend")
            } else if (price < ind.ema20 && ind.ema9 < ind.ema20) {
                bearScore += 2; factors.add("EMA9<EMA20 downtrend")
            }
            if (price > ind.ema50) bullScore += 1 else bearScore += 1

            // VWAP & Price Action
            if (price > ind.vwap) {
                bullScore += 1; factors.add("Above VWAP ₹${fmt(ind.vwap)}")
            } else {
                bearScore += 1; factors.add("Below VWAP ₹${fmt(ind.vwap)}")
            }
            if (lastCandle.close > lastCandle.open) bullScore += 1 else if (lastCandle.close < lastCandle.open) bearScore += 1

            // Momentum (RSI + MACD + ADX)
            if (ind.rsi14 in 52.0..72.0 && ind.macdHistogram > 0) {
                bullScore += 2; factors.add("RSI ${fmt(ind.rsi14)} & MACD+")
            } else if (ind.rsi14 in 28.0..48.0 && ind.macdHistogram < 0) {
                bearScore += 2; factors.add("RSI ${fmt(ind.rsi14)} & MACD-")
            }
            if (ind.adx14 >= 20.0) {
                if (bullScore > bearScore) bullScore += 1 else if (bearScore > bullScore) bearScore += 1
                factors.add("ADX ${fmt(ind.adx14)}")
            }

            // Support/Resistance + Volume confirmation
            if (price > ind.pivot && price > ind.support1) bullScore += 1
            if (price < ind.pivot && price < ind.resistance1) bearScore += 1
            if (volRatio >= 1.15) {
                if (bullScore > bearScore) bullScore += 1 else if (bearScore > bullScore) bearScore += 1
                factors.add("Vol ${fmt(volRatio)}x avg")
            }

            val edge = abs(bullScore - bearScore)
            val decision = when {
                bullScore - bearScore >= 3 -> SegmentDecisionType.BUY
                bearScore - bullScore >= 3 -> SegmentDecisionType.SELL
                else -> SegmentDecisionType.NO_TRADE
            }
            val direction = when {
                bullScore > bearScore -> "BULLISH"
                bearScore > bullScore -> "BEARISH"
                else -> "NEUTRAL"
            }
            val confidence = (52 + edge * 5 + if (volRatio >= 1.2) 4 else 0).coerceIn(40, 94)

            val atrBand = max(ind.atr14, price * 0.006)
            val entryLow = round2(price * 0.9985)
            val entryHigh = round2(price * 1.0015)
            val stopLoss = if (decision == SegmentDecisionType.SELL) round2(price + atrBand * 1.25) else round2(max(0.5, price - atrBand * 1.25))
            val riskUnit = max(0.5, abs(price - stopLoss))
            val t1 = if (decision == SegmentDecisionType.SELL) round2(max(0.5, price - riskUnit * 1.8)) else round2(price + riskUnit * 1.8)
            val t2 = if (decision == SegmentDecisionType.SELL) round2(max(0.5, price - riskUnit * 2.8)) else round2(price + riskUnit * 2.8)
            val rr = round2(abs(t1 - price) / riskUnit)

            val blocking = mutableListOf<String>()
            if (decision == SegmentDecisionType.NO_TRADE) blocking.add("Mixed price action / structure ($bullScore bull vs $bearScore bear)")
            if (!liquidityOk) blocking.add("Volume below ${EQUITY_MIN_VOLUME} liquidity floor")
            if (!volatilitySafe) blocking.add("Sudden volatility spike detected (ATR ${fmt(atrPct)}%, Bar ${fmt(shockBarPct)}%)")
            if (confidence < minConfidence) blocking.add("Confidence $confidence% below $minConfidence% threshold")
            if (rr < minRiskReward) blocking.add("R:R 1:${fmt(rr)} below 1:${fmt(minRiskReward)}")

            val verdict = RiskGuardianVerdict(
                passed = blocking.isEmpty(),
                dataFreshnessOk = isFreshEnough,
                exchangeEligible = true,
                expiryAndLotValid = true,
                liquidityAndSpreadOk = liquidityOk,
                riskRewardOk = rr >= minRiskReward,
                volatilitySafe = volatilitySafe,
                dataComplete = true,
                blockingReasons = blocking
            )

            val freshnessBonus = if (q.freshness == DataFreshness.REAL_TIME) 12.0 else 4.0
            val quality = if (verdict.passed) round2(confidence * 0.65 + rr * 14.0 + minOf(volRatio, 3.0) * 4.0 + freshnessBonus) else round2(confidence * 0.4)

            val candidate = SegmentResearchDecision(
                engine = TradingSegmentEngine.EQUITY_STOCKS,
                decision = if (verdict.passed) decision else SegmentDecisionType.NO_TRADE,
                symbol = q.instrument.symbol,
                displayName = q.instrument.name,
                exchange = q.instrument.exchange,
                underlyingSymbol = q.instrument.symbol,
                entryPrice = round2(price),
                entryRangeLow = entryLow,
                entryRangeHigh = entryHigh,
                stopLoss = stopLoss,
                target1 = t1,
                target2 = t2,
                riskReward = rr,
                confidenceScore = confidence,
                marketDirection = direction,
                reasoning = if (verdict.passed) {
                    "${q.instrument.exchange.name} Equity $direction structure: ${factors.joinToString(", ")}. S1=₹${fmt(ind.support1)}, R1=₹${fmt(ind.resistance1)}, R:R 1:${fmt(rr)}."
                } else {
                    blocking.joinToString("; ")
                },
                signalTimestampIst = nowIst,
                signalValidityIst = validityIst,
                freshness = q.freshness,
                qualityScore = quality,
                volume = q.volume ?: lastCandle.volume,
                riskGuardian = verdict
            )

            val hasConflict = hasContradictoryActivePosition(candidate, activeRecords)
            if (verdict.passed && !hasConflict) {
                qualified.add(candidate)
            } else {
                val reason = if (hasConflict) "Contradictory or duplicate active position already open for ${q.instrument.symbol}." else blocking.firstOrNull() ?: "Failed Risk Guardian"
                rejected.add(
                    RejectedCandidateSummary(
                        engine = TradingSegmentEngine.EQUITY_STOCKS,
                        symbol = q.instrument.symbol,
                        displayName = q.instrument.name,
                        candidateDecision = decision,
                        confidenceScore = confidence,
                        riskReward = rr,
                        qualityScore = quality,
                        rejectionReason = reason
                    )
                )
            }
        }

        val sortedQualified = qualified.sortedByDescending { it.qualityScore }
        val best = sortedQualified.firstOrNull() ?: buildNoTradeDecision(
            engine = TradingSegmentEngine.EQUITY_STOCKS,
            symbol = equityQuotes.firstOrNull()?.instrument?.symbol ?: "NSE/BSE",
            displayName = "NSE & BSE Equity Stocks",
            exchange = Exchange.NSE,
            reasoning = if (equityQuotes.isEmpty()) {
                "No live NSE/BSE equity quotes loaded yet."
            } else {
                "Evaluated ${equityQuotes.size} NSE/BSE stocks. None met confidence >= $minConfidence%, R:R >= 1:${fmt(minRiskReward)}, liquidity & volatility gates."
            },
            nowIst = nowIst,
            freshness = equityQuotes.firstOrNull { it.freshness != DataFreshness.UNAVAILABLE }?.freshness ?: DataFreshness.UNAVAILABLE,
            blockingReasons = listOf(rejected.firstOrNull()?.rejectionReason ?: "No qualified NSE/BSE equity setup right now.")
        )

        // Add runner-up equities to rejected list for Owner transparency
        sortedQualified.drop(1).forEach { runner ->
            rejected.add(
                RejectedCandidateSummary(
                    engine = TradingSegmentEngine.EQUITY_STOCKS,
                    symbol = runner.symbol,
                    displayName = runner.displayName,
                    candidateDecision = runner.decision,
                    confidenceScore = runner.confidenceScore,
                    riskReward = runner.riskReward,
                    qualityScore = runner.qualityScore,
                    rejectionReason = "Outranked in Equity Engine by ${best.symbol} (Quality ${fmt(best.qualityScore)} vs ${fmt(runner.qualityScore)})."
                )
            )
        }

        return best to rejected
    }

    /**
     * ENGINE B: STOCK OPTIONS F&O (Eligible NSE & BSE stock derivatives -> BUY CE / BUY PE / NO TRADE)
     * Never fabricates option premiums, OI, IV, Greeks, or lot sizes when live option chain is absent.
     */
    fun analyzeStockOptions(
        quotes: List<MarketQuote>,
        optionChainsBySymbol: Map<String, OptionChainSnapshot>,
        activeRecords: List<SignalRecordDoc> = emptyList(),
        eventShield: EventShieldStatus? = null,
        minConfidence: Int = 65,
        minRiskReward: Double = 1.5,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Pair<SegmentResearchDecision, List<RejectedCandidateSummary>> {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val validityIst = IndianMarketClock.calculateSignalExpiryIst(Timeframe.M15, nowEpochMillis)
        val quoteBySym = quotes.associateBy { it.instrument.symbol }

        val qualified = mutableListOf<SegmentResearchDecision>()
        val rejected = mutableListOf<RejectedCandidateSummary>()

        val eligibleUnderlyings = IndianMarketCatalog.fnoEquityUnderlyings
        for (sym in eligibleUnderlyings) {
            val inst = IndianMarketCatalog.findBySymbol(sym) ?: continue
            val q = quoteBySym[sym]
            val chain = optionChainsBySymbol[sym]
            val spot = chain?.spotPrice ?: q?.lastPrice

            if (q == null || spot == null || q.candles.size < 15) continue

            val ind = TechnicalIndicatorEngine.analyzeAll(q.candles)
            val bullish = ind.supertrendBullish && spot > ind.ema20 && ind.rsi14 >= 52.0 && ind.macdHistogram > 0
            val bearish = !ind.supertrendBullish && spot < ind.ema20 && ind.rsi14 <= 48.0 && ind.macdHistogram < 0
            val preferredType = when {
                bullish -> OptionContractType.CE
                bearish -> OptionContractType.PE
                else -> OptionContractType.NONE
            }

            // Strictly require verified REAL_TIME stock option chain & verified exchange lot size
            if (chain == null || chain.freshness != DataFreshness.REAL_TIME || chain.strikes.isEmpty()) {
                if (preferredType != OptionContractType.NONE) {
                    rejected.add(
                        RejectedCandidateSummary(
                            engine = TradingSegmentEngine.STOCK_OPTIONS,
                            symbol = sym,
                            displayName = inst.name,
                            candidateDecision = if (preferredType == OptionContractType.CE) SegmentDecisionType.BUY_CE else SegmentDecisionType.BUY_PE,
                            confidenceScore = 0,
                            riskReward = null,
                            qualityScore = 0.0,
                            rejectionReason = "Live NSE/BSE Stock Option chain unavailable for $sym; option premiums & OI are never invented."
                        )
                    )
                }
                continue
            }

            val lotSize = IndianMarketCatalog.verifiedLotSizeOrNull(chain.contractLotSize)
            val expiryExpired = chain.expiryDateIst.isBlank() || IndianMarketClock.isIstTimestampExpired(chain.expiryDateIst, nowEpochMillis)
            if (preferredType == OptionContractType.NONE) {
                rejected.add(
                    RejectedCandidateSummary(
                        engine = TradingSegmentEngine.STOCK_OPTIONS,
                        symbol = sym,
                        displayName = inst.name,
                        candidateDecision = SegmentDecisionType.NO_TRADE,
                        confidenceScore = 45,
                        riskReward = null,
                        qualityScore = 0.0,
                        rejectionReason = "Underlying $sym trend is neutral/mixed; option buying withheld to prevent theta decay."
                    )
                )
                continue
            }

            val step = IndianMarketCatalog.strikeStepFor(sym, spot)
            val atm = ((spot / step).roundToInt() * step).toDouble()
            val picked = pickBestOptionStrike(
                strikes = chain.strikes,
                spot = spot,
                step = step,
                targetStrike = atm,
                type = preferredType,
                minVol = STOCK_OPT_MIN_VOLUME,
                minOi = STOCK_OPT_MIN_OI,
                maxSpreadPct = MAX_SPREAD_PCT
            )

            val blocking = mutableListOf<String>()
            if (lotSize == null) blocking.add("Verified exchange F&O lot size missing for $sym")
            if (expiryExpired) blocking.add("Option contract expiry invalid or expired (${chain.expiryDateIst})")
            if (eventShield?.isPausedForNewSignals == true) blocking.add("Event volatility risk active")
            if (picked == null) blocking.add("No liquid $sym ${preferredType.label} strike passed Vol>=$STOCK_OPT_MIN_VOLUME, OI>=$STOCK_OPT_MIN_OI & Spread<=$MAX_SPREAD_PCT%")

            if (picked == null || blocking.isNotEmpty()) {
                rejected.add(
                    RejectedCandidateSummary(
                        engine = TradingSegmentEngine.STOCK_OPTIONS,
                        symbol = sym,
                        displayName = inst.name,
                        candidateDecision = if (preferredType == OptionContractType.CE) SegmentDecisionType.BUY_CE else SegmentDecisionType.BUY_PE,
                        confidenceScore = 50,
                        riskReward = null,
                        qualityScore = 0.0,
                        rejectionReason = blocking.joinToString("; ")
                    )
                )
                continue
            }

            val strike = picked.strike
            val ltp = picked.ltp
            val iv = picked.iv
            val volatilitySafe = (iv == null || iv <= MAX_OPTION_IV_PCT) && (chain.indiaVix == null || chain.indiaVix <= MAX_INDIA_VIX)
            val sl = round2(max(0.5, ltp * 0.75))
            val t1 = round2(ltp * 1.40)
            val t2 = round2(ltp * 1.75)
            val rr = round2((t1 - ltp) / max(0.5, ltp - sl))

            val pcrBoost = when {
                preferredType == OptionContractType.CE && (chain.pcr ?: 1.0) >= 1.1 -> 6
                preferredType == OptionContractType.PE && (chain.pcr ?: 1.0) <= 0.85 -> 6
                else -> 0
            }
            val oiBoost = if ((picked.changeOi ?: 0L) > 0L) 6 else 0
            val confidence = (64 + pcrBoost + oiBoost + if (picked.spreadPct <= 1.5) 6 else 0).coerceIn(50, 93)

            if (!volatilitySafe) blocking.add("Elevated IV (${iv?.let { fmt(it) } ?: "N/A"}%) exceeds $MAX_OPTION_IV_PCT% safety cap")
            if (confidence < minConfidence) blocking.add("Confidence $confidence% below $minConfidence%")
            if (rr < minRiskReward) blocking.add("R:R 1:${fmt(rr)} below 1:${fmt(minRiskReward)}")

            val verdict = RiskGuardianVerdict(
                passed = blocking.isEmpty(),
                dataFreshnessOk = true,
                exchangeEligible = inst.isFnoEligible,
                expiryAndLotValid = lotSize != null && !expiryExpired,
                liquidityAndSpreadOk = true,
                riskRewardOk = rr >= minRiskReward,
                volatilitySafe = volatilitySafe,
                dataComplete = true,
                blockingReasons = blocking
            )

            val decisionType = if (preferredType == OptionContractType.CE) SegmentDecisionType.BUY_CE else SegmentDecisionType.BUY_PE
            val quality = if (verdict.passed) {
                round2(confidence * 0.65 + rr * 15.0 + max(0.0, 12.0 - picked.spreadPct * 3.0) + if ((picked.changeOi ?: 0L) > 0L) 8.0 else 0.0)
            } else 0.0

            val candidate = SegmentResearchDecision(
                engine = TradingSegmentEngine.STOCK_OPTIONS,
                decision = if (verdict.passed) decisionType else SegmentDecisionType.NO_TRADE,
                symbol = "${sym}_${strike.strikePrice.toInt()}_${preferredType.label}",
                displayName = "${inst.name} ${strike.strikePrice.toInt()} ${preferredType.label}",
                exchange = inst.exchange,
                underlyingSymbol = sym,
                optionType = preferredType,
                strikePrice = strike.strikePrice,
                expiryDateIst = chain.expiryDateIst,
                lotSize = lotSize,
                entryPrice = round2(ltp),
                entryRangeLow = round2(max(0.5, ltp * 0.98)),
                entryRangeHigh = round2(ltp * 1.02),
                stopLoss = sl,
                target1 = t1,
                target2 = t2,
                riskReward = rr,
                confidenceScore = confidence,
                marketDirection = if (preferredType == OptionContractType.CE) "BULLISH" else "BEARISH",
                reasoning = "Underlying $sym ${if (preferredType == OptionContractType.CE) "bullish" else "bearish"} (Spot ₹${fmt(spot)}, VWAP ₹${fmt(ind.vwap)}, RSI ${fmt(ind.rsi14)}). " +
                    "Strike ${strike.strikePrice.toInt()} ${preferredType.label}: OI=${picked.oi}, ChgOI=${picked.changeOi ?: "N/A"}, Vol=${picked.volume}, IV=${iv?.let { "${fmt(it)}%" } ?: "N/A"}, " +
                    "Delta=${picked.greeks.delta?.let { fmt(it) } ?: "N/A"}, Spread=${fmt(picked.spreadPct)}%, Lot=$lotSize.",
                signalTimestampIst = nowIst,
                signalValidityIst = validityIst,
                freshness = chain.freshness,
                qualityScore = quality,
                openInterest = picked.oi,
                changeInOi = picked.changeOi,
                volume = picked.volume,
                impliedVolatility = iv,
                bidAskSpreadPct = picked.spreadPct,
                greeks = picked.greeks,
                riskGuardian = verdict
            )

            val hasConflict = hasContradictoryActivePosition(candidate, activeRecords)
            if (verdict.passed && !hasConflict) {
                qualified.add(candidate)
            } else {
                rejected.add(
                    RejectedCandidateSummary(
                        engine = TradingSegmentEngine.STOCK_OPTIONS,
                        symbol = candidate.symbol,
                        displayName = candidate.displayName,
                        candidateDecision = decisionType,
                        confidenceScore = confidence,
                        riskReward = rr,
                        qualityScore = quality,
                        rejectionReason = if (hasConflict) "Contradictory/duplicate active signal open on $sym." else blocking.joinToString("; ")
                    )
                )
            }
        }

        val sortedQualified = qualified.sortedByDescending { it.qualityScore }
        val best = sortedQualified.firstOrNull() ?: buildNoTradeDecision(
            engine = TradingSegmentEngine.STOCK_OPTIONS,
            symbol = "STOCK_FNO",
            displayName = "NSE / BSE Stock Options F&O",
            exchange = Exchange.NSE,
            reasoning = if (optionChainsBySymbol.keys.none { it in eligibleUnderlyings }) {
                "NO TRADE — Live F&O stock option chain feed not connected. Strike premiums, OI, IV, Greeks & lot sizes are never fabricated."
            } else {
                "NO TRADE — No eligible F&O stock option contract cleared liquidity, spread, IV, lot size, and R:R validation."
            },
            nowIst = nowIst,
            freshness = DataFreshness.UNAVAILABLE,
            blockingReasons = listOf(
                rejected.firstOrNull()?.rejectionReason
                    ?: "Live stock option chain & verified exchange lot size required for Stock Options F&O."
            )
        )

        sortedQualified.drop(1).forEach { runner ->
            rejected.add(
                RejectedCandidateSummary(
                    engine = TradingSegmentEngine.STOCK_OPTIONS,
                    symbol = runner.symbol,
                    displayName = runner.displayName,
                    candidateDecision = runner.decision,
                    confidenceScore = runner.confidenceScore,
                    riskReward = runner.riskReward,
                    qualityScore = runner.qualityScore,
                    rejectionReason = "Outranked in Stock Options Engine by ${best.displayName} (Quality ${fmt(best.qualityScore)} vs ${fmt(runner.qualityScore)})."
                )
            )
        }

        return best to rejected
    }

    /**
     * ENGINE C: INDEX OPTIONS F&O
     * Supports all 6 Indian indices: NIFTY50, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX, BANKEX.
     */
    fun analyzeIndexOptions(
        quotes: List<MarketQuote>,
        optionChainsBySymbol: Map<String, OptionChainSnapshot>,
        activeRecords: List<SignalRecordDoc> = emptyList(),
        eventShield: EventShieldStatus? = null,
        breadthSummary: String = "Breadth unavailable",
        breadthBullishBias: Double = 0.5,
        minConfidence: Int = 65,
        minRiskReward: Double = 1.5,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): Triple<SegmentResearchDecision, List<SegmentResearchDecision>, List<RejectedCandidateSummary>> {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val validityIst = IndianMarketClock.calculateSignalExpiryIst(Timeframe.M15, nowEpochMillis)
        val quoteBySym = quotes.associateBy { it.instrument.symbol }

        val allIndexDecisions = mutableListOf<SegmentResearchDecision>()
        val qualified = mutableListOf<SegmentResearchDecision>()
        val rejected = mutableListOf<RejectedCandidateSummary>()

        for (indexSym in IndianMarketCatalog.optionIndices) {
            val inst = IndianMarketCatalog.findBySymbol(indexSym) ?: continue
            val q = quoteBySym[indexSym]
            val chain = optionChainsBySymbol[indexSym]
            val spot = chain?.spotPrice ?: q?.lastPrice
            val expiryIst = chain?.expiryDateIst?.takeIf { it.isNotBlank() } ?: IndianMarketClock.getNextExpiryIst(indexSym, nowEpochMillis)

            if (q == null || spot == null || q.candles.size < 15) {
                val noData = buildNoTradeDecision(
                    engine = TradingSegmentEngine.INDEX_OPTIONS,
                    symbol = indexSym,
                    displayName = indexDisplayName(indexSym),
                    exchange = inst.exchange,
                    reasoning = "Spot candles unavailable for ${indexDisplayName(indexSym)} (${inst.exchange.name}).",
                    nowIst = nowIst,
                    freshness = q?.freshness ?: DataFreshness.UNAVAILABLE,
                    blockingReasons = listOf("Spot price or candle history unavailable for $indexSym"),
                    breadthSummary = breadthSummary,
                    expiryDateIst = expiryIst
                )
                allIndexDecisions.add(noData)
                continue
            }

            val ind = TechnicalIndicatorEngine.analyzeAll(q.candles)
            var ceScore = 0
            var peScore = 0
            val reasons = mutableListOf<String>()

            if (ind.supertrendBullish) {
                ceScore += 2; reasons.add("Supertrend Bullish")
            } else {
                peScore += 2; reasons.add("Supertrend Bearish")
            }
            if (spot > ind.ema20 && ind.ema9 > ind.ema20) {
                ceScore += 2; reasons.add("EMA9>EMA20")
            } else if (spot < ind.ema20 && ind.ema9 < ind.ema20) {
                peScore += 2; reasons.add("EMA9<EMA20")
            }
            if (spot > ind.vwap) {
                ceScore += 1; reasons.add("Above VWAP")
            } else {
                peScore += 1; reasons.add("Below VWAP")
            }
            if (ind.rsi14 in 52.0..72.0 && ind.macdHistogram > 0) {
                ceScore += 2; reasons.add("RSI ${fmt(ind.rsi14)} / MACD+")
            } else if (ind.rsi14 in 28.0..48.0 && ind.macdHistogram < 0) {
                peScore += 2; reasons.add("RSI ${fmt(ind.rsi14)} / MACD-")
            }
            if (spot > ind.pivot && spot > ind.support1) ceScore += 1
            if (spot < ind.pivot && spot < ind.resistance1) peScore += 1
            if (breadthBullishBias >= 0.60) {
                ceScore += 1; reasons.add("Positive breadth")
            } else if (breadthBullishBias <= 0.40) {
                peScore += 1; reasons.add("Negative breadth")
            }
            chain?.pcr?.let { pcr ->
                if (pcr >= 1.12) {
                    ceScore += 2; reasons.add("PCR ${fmt(pcr)}")
                } else if (pcr <= 0.82) {
                    peScore += 2; reasons.add("PCR ${fmt(pcr)}")
                }
            }

            val prefType = when {
                ceScore - peScore >= 2 -> OptionContractType.CE
                peScore - ceScore >= 2 -> OptionContractType.PE
                else -> OptionContractType.NONE
            }
            val direction = when (prefType) {
                OptionContractType.CE -> "BULLISH"
                OptionContractType.PE -> "BEARISH"
                OptionContractType.NONE -> "NEUTRAL"
            }
            val confidence = (54 + abs(ceScore - peScore) * 5).coerceIn(45, 94)

            if (prefType == OptionContractType.NONE) {
                val neutralDec = buildNoTradeDecision(
                    engine = TradingSegmentEngine.INDEX_OPTIONS,
                    symbol = indexSym,
                    displayName = indexDisplayName(indexSym),
                    exchange = inst.exchange,
                    reasoning = "${indexDisplayName(indexSym)} trend is neutral/choppy (S1=${fmt(ind.support1)}, R1=${fmt(ind.resistance1)}). Standing aside.",
                    nowIst = nowIst,
                    freshness = q.freshness,
                    blockingReasons = listOf("Mixed directional momentum for $indexSym"),
                    breadthSummary = breadthSummary,
                    expiryDateIst = expiryIst,
                    confidence = confidence
                )
                allIndexDecisions.add(neutralDec)
                continue
            }

            if (chain == null || chain.freshness != DataFreshness.REAL_TIME || chain.strikes.isEmpty()) {
                val missingReason = "Live ${indexDisplayName(indexSym)} option chain required for real CE/PE strike premium, OI, IV & Greeks (never fabricated)."
                val noChainDec = buildNoTradeDecision(
                    engine = TradingSegmentEngine.INDEX_OPTIONS,
                    symbol = indexSym,
                    displayName = indexDisplayName(indexSym),
                    exchange = inst.exchange,
                    reasoning = "Spot bias $direction (${reasons.joinToString(", ")}), but $missingReason",
                    nowIst = nowIst,
                    freshness = q.freshness,
                    blockingReasons = listOf(missingReason),
                    breadthSummary = breadthSummary,
                    expiryDateIst = expiryIst,
                    marketDirection = direction,
                    confidence = confidence
                )
                allIndexDecisions.add(noChainDec)
                rejected.add(
                    RejectedCandidateSummary(
                        engine = TradingSegmentEngine.INDEX_OPTIONS,
                        symbol = indexSym,
                        displayName = indexDisplayName(indexSym),
                        candidateDecision = if (prefType == OptionContractType.CE) SegmentDecisionType.BUY_CE else SegmentDecisionType.BUY_PE,
                        confidenceScore = confidence,
                        riskReward = null,
                        qualityScore = 0.0,
                        rejectionReason = missingReason
                    )
                )
                continue
            }

            val step = IndianMarketCatalog.strikeStepFor(indexSym, spot)
            val atm = ((spot / step).roundToInt() * step).toDouble()
            val picked = pickBestOptionStrike(
                strikes = chain.strikes,
                spot = spot,
                step = step,
                targetStrike = atm,
                type = prefType,
                minVol = INDEX_OPT_MIN_VOLUME,
                minOi = INDEX_OPT_MIN_OI,
                maxSpreadPct = MAX_SPREAD_PCT
            )
            val lotSize = IndianMarketCatalog.verifiedLotSizeOrNull(chain.contractLotSize)
            val expiryExpired = IndianMarketClock.isIstTimestampExpired(expiryIst, nowEpochMillis)

            val blocking = mutableListOf<String>()
            if (chain.indiaVix != null && chain.indiaVix > MAX_INDIA_VIX) blocking.add("India VIX ${fmt(chain.indiaVix)} exceeds $MAX_INDIA_VIX safety limit")
            if (expiryExpired) blocking.add("Contract expiry ($expiryIst) is expired")
            if (eventShield?.isPausedForNewSignals == true) blocking.add("Event Shield active")
            if (picked == null) blocking.add("No liquid $indexSym ${prefType.label} strike passed Vol>=$INDEX_OPT_MIN_VOLUME, OI>=$INDEX_OPT_MIN_OI & Spread<=$MAX_SPREAD_PCT%")
            if (confidence < minConfidence) blocking.add("Confidence $confidence% below $minConfidence%")

            if (picked == null) {
                val rejDec = buildNoTradeDecision(
                    engine = TradingSegmentEngine.INDEX_OPTIONS,
                    symbol = indexSym,
                    displayName = indexDisplayName(indexSym),
                    exchange = inst.exchange,
                    reasoning = blocking.joinToString("; "),
                    nowIst = nowIst,
                    freshness = chain.freshness,
                    blockingReasons = blocking,
                    breadthSummary = breadthSummary,
                    expiryDateIst = expiryIst,
                    marketDirection = direction,
                    confidence = confidence
                )
                allIndexDecisions.add(rejDec)
                rejected.add(
                    RejectedCandidateSummary(
                        engine = TradingSegmentEngine.INDEX_OPTIONS,
                        symbol = indexSym,
                        displayName = indexDisplayName(indexSym),
                        candidateDecision = if (prefType == OptionContractType.CE) SegmentDecisionType.BUY_CE else SegmentDecisionType.BUY_PE,
                        confidenceScore = confidence,
                        riskReward = null,
                        qualityScore = 0.0,
                        rejectionReason = blocking.joinToString("; ")
                    )
                )
                continue
            }

            val ltp = picked.ltp
            val sl = round2(max(1.0, ltp * 0.72))
            val t1 = round2(ltp * 1.42)
            val t2 = round2(ltp * 1.78)
            val rr = round2((t1 - ltp) / max(0.5, ltp - sl))
            val iv = picked.iv
            val volatilitySafe = (chain.indiaVix == null || chain.indiaVix <= MAX_INDIA_VIX) && (iv == null || iv <= MAX_OPTION_IV_PCT)
            if (!volatilitySafe && blocking.none { it.contains("VIX") }) blocking.add("Elevated Option IV (${iv?.let { fmt(it) } ?: "N/A"}%)")
            if (rr < minRiskReward) blocking.add("R:R 1:${fmt(rr)} below 1:${fmt(minRiskReward)}")

            val verdict = RiskGuardianVerdict(
                passed = blocking.isEmpty(),
                dataFreshnessOk = true,
                exchangeEligible = true,
                expiryAndLotValid = !expiryExpired,
                liquidityAndSpreadOk = true,
                riskRewardOk = rr >= minRiskReward,
                volatilitySafe = volatilitySafe,
                dataComplete = true,
                blockingReasons = blocking
            )

            val decisionType = if (prefType == OptionContractType.CE) SegmentDecisionType.BUY_CE else SegmentDecisionType.BUY_PE
            val quality = if (verdict.passed) {
                round2(confidence * 0.65 + rr * 16.0 + max(0.0, 14.0 - picked.spreadPct * 3.0) + if ((picked.changeOi ?: 0L) > 0L) 8.0 else 0.0)
            } else 0.0

            val candidate = SegmentResearchDecision(
                engine = TradingSegmentEngine.INDEX_OPTIONS,
                decision = if (verdict.passed) decisionType else SegmentDecisionType.NO_TRADE,
                symbol = "${indexSym}_${picked.strike.strikePrice.toInt()}_${prefType.label}",
                displayName = "${indexDisplayName(indexSym)} ${picked.strike.strikePrice.toInt()} ${prefType.label}",
                exchange = inst.exchange,
                underlyingSymbol = indexSym,
                optionType = prefType,
                strikePrice = picked.strike.strikePrice,
                expiryDateIst = expiryIst,
                lotSize = lotSize,
                entryPrice = round2(ltp),
                entryRangeLow = round2(max(1.0, ltp * 0.97)),
                entryRangeHigh = round2(ltp * 1.03),
                stopLoss = sl,
                target1 = t1,
                target2 = t2,
                riskReward = rr,
                confidenceScore = confidence,
                marketDirection = direction,
                reasoning = "${indexDisplayName(indexSym)} $direction (${reasons.joinToString(", ")}). " +
                    "S1=${fmt(ind.support1)}, R1=${fmt(ind.resistance1)} | OI=${picked.oi}, ChgOI=${picked.changeOi ?: "N/A"}, Vol=${picked.volume}, " +
                    "IV=${iv?.let { "${fmt(it)}%" } ?: "N/A"}, Delta=${picked.greeks.delta?.let { fmt(it) } ?: "N/A"}, Spread=${fmt(picked.spreadPct)}%. $breadthSummary.",
                signalTimestampIst = nowIst,
                signalValidityIst = validityIst,
                freshness = chain.freshness,
                qualityScore = quality,
                openInterest = picked.oi,
                changeInOi = picked.changeOi,
                volume = picked.volume,
                impliedVolatility = iv,
                bidAskSpreadPct = picked.spreadPct,
                greeks = picked.greeks,
                marketBreadthSummary = breadthSummary,
                riskGuardian = verdict
            )

            allIndexDecisions.add(candidate)
            val hasConflict = hasContradictoryActivePosition(candidate, activeRecords)
            if (verdict.passed && !hasConflict) {
                qualified.add(candidate)
            } else {
                rejected.add(
                    RejectedCandidateSummary(
                        engine = TradingSegmentEngine.INDEX_OPTIONS,
                        symbol = candidate.symbol,
                        displayName = candidate.displayName,
                        candidateDecision = decisionType,
                        confidenceScore = confidence,
                        riskReward = rr,
                        qualityScore = quality,
                        rejectionReason = if (hasConflict) "Contradictory/duplicate active signal open on $indexSym." else blocking.joinToString("; ")
                    )
                )
            }
        }

        val sortedQualified = qualified.sortedByDescending { it.qualityScore }
        val best = sortedQualified.firstOrNull()
            ?: allIndexDecisions.maxByOrNull { it.confidenceScore }
            ?: buildNoTradeDecision(
                engine = TradingSegmentEngine.INDEX_OPTIONS,
                symbol = "NIFTY50",
                displayName = "Index Options F&O (6 Indices)",
                exchange = Exchange.NSE,
                reasoning = "NO TRADE — Evaluating NIFTY, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX & BANKEX.",
                nowIst = nowIst,
                freshness = DataFreshness.UNAVAILABLE,
                blockingReasons = listOf("No index option contract passed live chain & liquidity checks."),
                breadthSummary = breadthSummary
            )

        sortedQualified.drop(1).forEach { runner ->
            rejected.add(
                RejectedCandidateSummary(
                    engine = TradingSegmentEngine.INDEX_OPTIONS,
                    symbol = runner.symbol,
                    displayName = runner.displayName,
                    candidateDecision = runner.decision,
                    confidenceScore = runner.confidenceScore,
                    riskReward = runner.riskReward,
                    qualityScore = runner.qualityScore,
                    rejectionReason = "Outranked in Index Options Engine by ${best.displayName} (Quality ${fmt(best.qualityScore)} vs ${fmt(runner.qualityScore)})."
                )
            )
        }

        return Triple(best, allIndexDecisions, rejected)
    }

    private data class PickedStrike(
        val strike: OptionChainStrike,
        val ltp: Double,
        val volume: Long,
        val oi: Long,
        val changeOi: Long?,
        val iv: Double?,
        val spreadPct: Double,
        val greeks: OptionGreeksSnapshot,
        val score: Double
    )

    private fun pickBestOptionStrike(
        strikes: List<OptionChainStrike>,
        spot: Double,
        step: Int,
        targetStrike: Double,
        type: OptionContractType,
        minVol: Long,
        minOi: Long,
        maxSpreadPct: Double
    ): PickedStrike? {
        val band = max(step * 4.0, spot * 0.03)
        return strikes.asSequence()
            .filter { abs(it.strikePrice - spot) <= band }
            .mapNotNull { st ->
                val isCall = type == OptionContractType.CE
                val ltp = if (isCall) st.callLtp else st.putLtp
                val vol = if (isCall) st.callVolume else st.putVolume
                val oi = if (isCall) st.callOi else st.putOi
                val chgOi = if (isCall) st.callChangeOi else st.putChangeOi
                val iv = if (isCall) st.callIv else st.putIv
                val bid = if (isCall) st.callBid else st.putBid
                val ask = if (isCall) st.callAsk else st.putAsk
                if (ltp == null || ltp < 2.0 || vol == null || vol < minVol || oi == null || oi < minOi) return@mapNotNull null
                if (bid == null || ask == null || bid <= 0.0 || ask < bid) return@mapNotNull null
                val spreadPct = round2(((ask - bid) / ((bid + ask) / 2.0)) * 100.0)
                if (spreadPct > maxSpreadPct) return@mapNotNull null

                val greeks = if (isCall) {
                    OptionGreeksSnapshot(st.callDelta, st.callGamma, st.callTheta, st.callVega, st.callIv, st.callRho, st.greeksSource)
                } else {
                    OptionGreeksSnapshot(st.putDelta, st.putGamma, st.putTheta, st.putVega, st.putIv, st.putRho, st.greeksSource)
                }
                val distPenalty = (abs(st.strikePrice - targetStrike) / max(1, step).toDouble()) * 8.0
                val score = (vol.coerceAtMost(500_000L) / 25_000.0) +
                    (oi.coerceAtMost(1_000_000L) / 50_000.0) +
                    (if ((chgOi ?: 0L) > 0L) 6.0 else 0.0) -
                    distPenalty - (spreadPct * 5.0)
                PickedStrike(st, ltp, vol, oi, chgOi, iv, spreadPct, greeks, score)
            }
            .maxByOrNull { it.score }
    }

    private fun hasContradictoryActivePosition(
        candidate: SegmentResearchDecision,
        activeRecords: List<SignalRecordDoc>
    ): Boolean {
        if (!candidate.decision.isActionable) return false
        return activeRecords.any { rec ->
            val sameUnderlying = rec.symbol.equals(candidate.underlyingSymbol, ignoreCase = true) ||
                rec.symbol.equals(candidate.symbol, ignoreCase = true) ||
                rec.symbol.startsWith(candidate.underlyingSymbol, ignoreCase = true)
            if (!sameUnderlying) return@any false
            val existingIsBullish = rec.signalTypeEnum() in setOf(SignalType.BUY, SignalType.STRONG_BUY) && rec.optionType != "PE"
            val existingIsBearish = rec.signalTypeEnum() in setOf(SignalType.SELL, SignalType.STRONG_SELL) || rec.optionType == "PE"
            val sameOptionContract = candidate.strikePrice != null &&
                rec.strikePrice == candidate.strikePrice &&
                rec.optionType.equals(candidate.optionType.label, ignoreCase = true)
            // Block either duplicate active position on the same underlying or opposite contradictory direction
            (candidate.decision.isBullish && existingIsBearish) ||
                (candidate.decision.isBearish && existingIsBullish) ||
                sameOptionContract ||
                rec.symbol.equals(candidate.symbol, ignoreCase = true)
        }
    }

    private data class BreadthResult(val summary: String, val bullishRatio: Double)

    private fun computeMarketBreadth(quotes: List<MarketQuote>): BreadthResult {
        val equities = quotes.filter { !it.instrument.isIndex && it.changePercent != null }
        if (equities.isEmpty()) return BreadthResult("Breadth: awaiting live equity quotes", 0.5)
        val advancers = equities.count { (it.changePercent ?: 0.0) > 0.0 }
        val decliners = equities.count { (it.changePercent ?: 0.0) < 0.0 }
        val ratio = advancers.toDouble() / max(1, equities.size).toDouble()
        val label = when {
            ratio >= 0.62 -> "Bullish"
            ratio <= 0.38 -> "Bearish"
            else -> "Balanced"
        }
        return BreadthResult("Breadth: $advancers Adv / $decliners Dec ($label)", ratio)
    }

    private fun indexDisplayName(sym: String): String = when (sym.uppercase()) {
        "NIFTY50" -> "NIFTY"
        else -> sym.uppercase()
    }

    private fun buildNoTradeDecision(
        engine: TradingSegmentEngine,
        symbol: String,
        displayName: String,
        exchange: Exchange,
        reasoning: String,
        nowIst: String,
        freshness: DataFreshness,
        blockingReasons: List<String>,
        breadthSummary: String? = null,
        expiryDateIst: String? = null,
        marketDirection: String = "NEUTRAL",
        confidence: Int = 0
    ): SegmentResearchDecision = SegmentResearchDecision(
        engine = engine,
        decision = SegmentDecisionType.NO_TRADE,
        symbol = symbol,
        displayName = displayName,
        exchange = exchange,
        underlyingSymbol = symbol,
        expiryDateIst = expiryDateIst,
        confidenceScore = confidence,
        marketDirection = marketDirection,
        reasoning = reasoning,
        signalTimestampIst = nowIst,
        signalValidityIst = "Standing Aside",
        freshness = freshness,
        qualityScore = 0.0,
        marketBreadthSummary = breadthSummary,
        riskGuardian = RiskGuardianVerdict(
            passed = false,
            dataFreshnessOk = freshness != DataFreshness.UNAVAILABLE,
            exchangeEligible = true,
            expiryAndLotValid = true,
            liquidityAndSpreadOk = false,
            riskRewardOk = false,
            volatilitySafe = true,
            dataComplete = freshness != DataFreshness.UNAVAILABLE,
            blockingReasons = blockingReasons
        )
    )

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
