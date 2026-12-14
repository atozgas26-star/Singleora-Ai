package com.example.domain.analysis

import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.Exchange
import com.example.domain.model.FeedConnectionDashboardState
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.FuturesContract
import com.example.domain.model.GreeksSource
import com.example.domain.model.MarketQuote
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.domain.model.OptionGreeksSnapshot
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.TechnicalIndicators
import com.example.domain.time.IndianMarketClock
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class FnoSignalAction(val label: String) {
    BUY_CE("BUY CE"),
    BUY_PE("BUY PE"),
    SELL_CE("SELL CE"),
    SELL_PE("SELL PE"),
    NO_TRADE("NO TRADE"),
    FEED_NOT_CONNECTED("FEED NOT CONNECTED");

    val isActionable: Boolean
        get() = this == BUY_CE || this == BUY_PE || this == SELL_CE || this == SELL_PE

    val isBullishView: Boolean
        get() = this == BUY_CE || this == SELL_PE

    val isBearishView: Boolean
        get() = this == BUY_PE || this == SELL_CE

    val isOptionSell: Boolean
        get() = this == SELL_CE || this == SELL_PE
}

enum class StrikeMoneynessTag(val label: String) {
    ITM("ITM"),
    ATM("ATM"),
    OTM("OTM")
}

data class ConfirmationPillarCheck(
    val name: String,
    val passed: Boolean,
    val detail: String
)

data class CeVsPeAnalytics(
    val underlyingSymbol: String,
    val displayName: String,
    val spotPrice: Double?,
    val expiryDateIst: String,
    val totalCallOi: Long,
    val totalPutOi: Long,
    val totalCallChangeOi: Long,
    val totalPutChangeOi: Long,
    val totalCallVolume: Long,
    val totalPutVolume: Long,
    val pcr: Double?,
    val pcrBias: String,
    val maxCallOiStrike: Double?,
    val maxPutOiStrike: Double?,
    val dominantCallActivity: String,
    val dominantPutActivity: String,
    val oiBuildupInterpretation: String,
    val avgCallIv: Double?,
    val avgPutIv: Double?,
    val ivSkewPct: Double?,
    val atmStrike: Double?,
    val atmCallGreeks: OptionGreeksSnapshot?,
    val atmPutGreeks: OptionGreeksSnapshot?,
    val greeksSource: GreeksSource,
    val vwapLevel: Double?,
    val supportLevel: Double?,
    val resistanceLevel: Double?,
    val trendLabel: String,
    val momentumLabel: String,
    val liquiditySummary: String,
    val institutionalActivityNote: String,
    val dataFreshness: DataFreshness,
    val hasLiveOptionChain: Boolean
)

data class SingleBestFnoSignal(
    val action: FnoSignalAction,
    val underlyingSymbol: String,
    val displayName: String,
    val exchange: Exchange,
    val isIndexUnderlying: Boolean,
    val optionType: OptionContractType,
    val strikePrice: Double?,
    val expiryDateIst: String?,
    val lotSize: Int?,
    val entryPrice: Double?,
    val stopLoss: Double?,
    val target1: Double?,
    val target2: Double?,
    val target3: Double?,
    val riskReward: Double?,
    val confidenceScore: Int,
    val generatedAtIst: String,
    val signalValidityIst: String,
    val detailedReasoning: String,
    val confirmationPillars: List<ConfirmationPillarCheck>,
    val allSevenPillarsConfirmed: Boolean,
    val greeksSnapshot: OptionGreeksSnapshot?,
    val openInterest: Long?,
    val changeInOi: Long?,
    val volume: Long?,
    val impliedVolatility: Double?,
    val bidAskSpreadPct: Double?,
    val freshness: DataFreshness,
    val feedConnected: Boolean,
    val feedStatusMessage: String,
    val evaluatedInstrumentsCount: Int,
    val manualExecutionOnly: Boolean = true
) {
    val contractHeadline: String
        get() = when {
            action == FnoSignalAction.FEED_NOT_CONNECTED -> "FEED NOT CONNECTED"
            action == FnoSignalAction.NO_TRADE -> "NO TRADE — WAIT FOR 7-PILLAR CONFIRMATION"
            strikePrice != null && optionType != OptionContractType.NONE ->
                "${action.label} $underlyingSymbol ${strikePrice.toInt()} ${optionType.label}"
            else -> "${action.label} $underlyingSymbol"
        }
}

data class FnoDashboardBundle(
    val selectedSymbol: String,
    val ceVsPeAnalytics: CeVsPeAnalytics,
    val singleBestSignal: SingleBestFnoSignal,
    val strikeMoneynessMap: Map<Double, Pair<StrikeMoneynessTag, StrikeMoneynessTag>>,
    val atmStrike: Double?,
    val feedConnected: Boolean,
    val feedWarningMessage: String?,
    val evaluatedAtIst: String
)

/**
 * Advanced F&O Option Chain Analysis & Single Best Trade Signal Engine.
 *
 * Covers NIFTY, BANKNIFTY, FINNIFTY, MIDCPNIFTY, SENSEX, BANKEX, and individual NSE F&O stocks & futures.
 *
 * Rules:
 * 1. Never fabricates live prices, OI, IV, bid/ask, or option-chain values.
 * 2. When the live licensed/authorized broker feed is not connected, returns FEED NOT CONNECTED.
 * 3. Evaluates all 7 confirmation pillars (Option Chain, Price Action, Volume & OI, Market Trend,
 *    Momentum, Risk/Reward, Liquidity & Spread) and requires FULL agreement before emitting a signal.
 * 4. Selects strictly ONE Single Best F&O Signal (BUY CE / BUY PE / SELL CE / SELL PE where risk-controlled)
 *    across all supported F&O instruments — never publishes competing trades.
 * 5. Research & signals only; strictly zero automatic orders or guaranteed-profit claims.
 */
object FnoOptionChainSignalEngine {

    private const val INDEX_MIN_VOLUME = 5_000L
    private const val INDEX_MIN_OI = 10_000L
    private const val STOCK_MIN_VOLUME = 1_500L
    private const val STOCK_MIN_OI = 5_000L
    private const val MAX_BID_ASK_SPREAD_PCT = 3.5
    private const val MAX_OPTION_IV_BUY = 68.0
    private const val MIN_OPTION_IV_SELL = 22.0
    private const val MAX_OPTION_IV_SELL = 58.0
    private const val MAX_INDIA_VIX = 30.0

    fun buildDashboardBundle(
        selectedSymbol: String,
        quotes: List<MarketQuote>,
        optionChains: Map<String, OptionChainSnapshot>,
        futuresMap: Map<String, FuturesContract>,
        feedState: FeedConnectionDashboardState,
        activeRecords: List<SignalRecordDoc>,
        eventShield: EventShieldStatus?,
        enginePaused: Boolean,
        dailyRiskCapReached: Boolean,
        allowOptionSellingStrategies: Boolean = true,
        minConfidence: Int = 65,
        minRiskReward: Double = 1.5,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): FnoDashboardBundle {
        val quoteBySymbol = quotes.associateBy { it.instrument.symbol }
        val selectedChain = optionChains[selectedSymbol]
        val selectedQuote = quoteBySymbol[selectedSymbol]
        val selectedFutures = futuresMap[selectedSymbol]

        val analytics = analyzeCeVsPe(
            symbol = selectedSymbol,
            quote = selectedQuote,
            chain = selectedChain,
            futures = selectedFutures
        )

        val singleBest = selectSingleBestFnoSignal(
            quotes = quotes,
            optionChains = optionChains,
            futuresMap = futuresMap,
            feedState = feedState,
            activeRecords = activeRecords,
            eventShield = eventShield,
            enginePaused = enginePaused,
            dailyRiskCapReached = dailyRiskCapReached,
            allowOptionSellingStrategies = allowOptionSellingStrategies,
            minConfidence = minConfidence,
            minRiskReward = minRiskReward,
            nowEpochMillis = nowEpochMillis
        )

        val atmStrike = findAtmStrike(selectedChain?.strikes.orEmpty(), selectedChain?.spotPrice ?: selectedQuote?.lastPrice)
        val moneynessMap = selectedChain?.strikes.orEmpty().associate { strike ->
            strike.strikePrice to classifyStrikeMoneyness(strike.strikePrice, atmStrike)
        }

        val feedWarning = buildFeedWarningMessage(feedState, selectedChain, singleBest.feedConnected)

        return FnoDashboardBundle(
            selectedSymbol = selectedSymbol,
            ceVsPeAnalytics = analytics,
            singleBestSignal = singleBest,
            strikeMoneynessMap = moneynessMap,
            atmStrike = atmStrike,
            feedConnected = singleBest.feedConnected,
            feedWarningMessage = feedWarning,
            evaluatedAtIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        )
    }

    /**
     * Classifies Call (first) and Put (second) moneyness relative to ATM strike.
     * For Calls: strike < ATM -> ITM, strike == ATM -> ATM, strike > ATM -> OTM.
     * For Puts:  strike > ATM -> ITM, strike == ATM -> ATM, strike < ATM -> OTM.
     */
    fun classifyStrikeMoneyness(
        strikePrice: Double,
        atmStrike: Double?
    ): Pair<StrikeMoneynessTag, StrikeMoneynessTag> {
        if (atmStrike == null) return StrikeMoneynessTag.OTM to StrikeMoneynessTag.OTM
        val tolerance = max(0.01, atmStrike * 0.0002)
        return when {
            abs(strikePrice - atmStrike) <= tolerance -> StrikeMoneynessTag.ATM to StrikeMoneynessTag.ATM
            strikePrice < atmStrike -> StrikeMoneynessTag.ITM to StrikeMoneynessTag.OTM
            else -> StrikeMoneynessTag.OTM to StrikeMoneynessTag.ITM
        }
    }

    fun analyzeCeVsPe(
        symbol: String,
        quote: MarketQuote?,
        chain: OptionChainSnapshot?,
        futures: FuturesContract?
    ): CeVsPeAnalytics {
        val instrument = quote?.instrument ?: IndianMarketCatalog.findBySymbol(symbol)
        val displayName = instrument?.name ?: symbol
        val spot = chain?.spotPrice ?: quote?.lastPrice
        val strikes = chain?.strikes.orEmpty()
        val hasLiveChain = chain != null &&
            chain.freshness == DataFreshness.REAL_TIME &&
            strikes.isNotEmpty()

        val totalCallOi = strikes.sumOf { it.callOi ?: 0L }
        val totalPutOi = strikes.sumOf { it.putOi ?: 0L }
        val totalCallChangeOi = strikes.sumOf { it.callChangeOi ?: 0L }
        val totalPutChangeOi = strikes.sumOf { it.putChangeOi ?: 0L }
        val totalCallVol = strikes.sumOf { it.callVolume ?: 0L }
        val totalPutVol = strikes.sumOf { it.putVolume ?: 0L }

        val computedPcr = chain?.pcr ?: if (totalCallOi > 0L) {
            round2(totalPutOi.toDouble() / totalCallOi.toDouble())
        } else null

        val pcrBias = when {
            computedPcr == null -> "Unavailable (Feed Not Connected)"
            computedPcr >= 1.20 -> "Bullish Put Writing Support (PCR ${fmt2(computedPcr)})"
            computedPcr <= 0.80 -> "Bearish Call Writing Pressure (PCR ${fmt2(computedPcr)})"
            else -> "Balanced / Range-Bound (PCR ${fmt2(computedPcr)})"
        }

        val maxCallOiStrike = strikes.maxByOrNull { it.callOi ?: 0L }
            ?.takeIf { (it.callOi ?: 0L) > 0L }?.strikePrice
        val maxPutOiStrike = strikes.maxByOrNull { it.putOi ?: 0L }
            ?.takeIf { (it.putOi ?: 0L) > 0L }?.strikePrice

        val indicators = if (quote != null && quote.candles.size >= 15) {
            TechnicalIndicatorEngine.analyzeAll(quote.candles)
        } else null

        val priceChangePct = quote?.changePercent ?: 0.0
        val dominantCallActivity = classifyOptionSideActivity(
            isCall = true,
            totalChangeOi = totalCallChangeOi,
            spotChangePct = priceChangePct,
            hasLiveChain = hasLiveChain
        )
        val dominantPutActivity = classifyOptionSideActivity(
            isCall = false,
            totalChangeOi = totalPutChangeOi,
            spotChangePct = priceChangePct,
            hasLiveChain = hasLiveChain
        )

        val oiBuildupInterpretation = buildOverallBuildupSummary(
            hasLiveChain = hasLiveChain,
            spotChangePct = priceChangePct,
            totalCallChangeOi = totalCallChangeOi,
            totalPutChangeOi = totalPutChangeOi,
            futures = futures,
            chainBuildup = chain?.buildupSummary
        )

        val callIvs = strikes.mapNotNull { it.callIv?.takeIf { iv -> iv > 0.0 } }
        val putIvs = strikes.mapNotNull { it.putIv?.takeIf { iv -> iv > 0.0 } }
        val avgCallIv = callIvs.takeIf { it.isNotEmpty() }?.average()?.let { round2(it) }
        val avgPutIv = putIvs.takeIf { it.isNotEmpty() }?.average()?.let { round2(it) }
        val ivSkewPct = if (avgPutIv != null && avgCallIv != null) round2(avgPutIv - avgCallIv) else null

        val atmStrikeObj = findAtmStrikeObj(strikes, spot)
        val atmCallGreeks = atmStrikeObj?.let { st ->
            if (st.callDelta != null || st.callGamma != null || st.callTheta != null || st.callVega != null) {
                OptionGreeksSnapshot(
                    delta = st.callDelta,
                    gamma = st.callGamma,
                    theta = st.callTheta,
                    vega = st.callVega,
                    iv = st.callIv,
                    rho = st.callRho,
                    source = st.greeksSource
                )
            } else null
        }
        val atmPutGreeks = atmStrikeObj?.let { st ->
            if (st.putDelta != null || st.putGamma != null || st.putTheta != null || st.putVega != null) {
                OptionGreeksSnapshot(
                    delta = st.putDelta,
                    gamma = st.putGamma,
                    theta = st.putTheta,
                    vega = st.putVega,
                    iv = st.putIv,
                    rho = st.putRho,
                    source = st.greeksSource
                )
            } else null
        }

        val supportLevel = maxPutOiStrike ?: indicators?.support1
        val resistanceLevel = maxCallOiStrike ?: indicators?.resistance1
        val trendLabel = when {
            indicators == null -> "Unavailable (Insufficient Candles)"
            indicators.supertrendBullish && indicators.ema9 >= indicators.ema20 ->
                "Bullish Trend (EMA9 > EMA20, Supertrend UP, ADX ${fmt1(indicators.adx14)})"
            !indicators.supertrendBullish && indicators.ema9 <= indicators.ema20 ->
                "Bearish Trend (EMA9 < EMA20, Supertrend DOWN, ADX ${fmt1(indicators.adx14)})"
            else -> "Sideways / Transition (ADX ${fmt1(indicators.adx14)})"
        }
        val momentumLabel = when {
            indicators == null -> "Unavailable"
            indicators.rsi14 >= 60.0 && indicators.macdHistogram > 0 ->
                "Strong Bullish Momentum (RSI ${fmt1(indicators.rsi14)}, MACD+)"
            indicators.rsi14 <= 40.0 && indicators.macdHistogram < 0 ->
                "Strong Bearish Momentum (RSI ${fmt1(indicators.rsi14)}, MACD-)"
            else -> "Neutral / Mixed Momentum (RSI ${fmt1(indicators.rsi14)}, Vol ${fmt1(indicators.volumeRatio)}x)"
        }

        val liquiditySummary = buildLiquiditySummary(atmStrikeObj, hasLiveChain)
        val institutionalNote = buildInstitutionalActivityNote(
            hasLiveChain = hasLiveChain,
            totalCallChangeOi = totalCallChangeOi,
            totalPutChangeOi = totalPutChangeOi,
            totalCallVol = totalCallVol,
            totalPutVol = totalPutVol,
            futures = futures
        )

        return CeVsPeAnalytics(
            underlyingSymbol = symbol,
            displayName = displayName,
            spotPrice = spot,
            expiryDateIst = chain?.expiryDateIst ?: "UNAVAILABLE",
            totalCallOi = totalCallOi,
            totalPutOi = totalPutOi,
            totalCallChangeOi = totalCallChangeOi,
            totalPutChangeOi = totalPutChangeOi,
            totalCallVolume = totalCallVol,
            totalPutVolume = totalPutVol,
            pcr = computedPcr,
            pcrBias = pcrBias,
            maxCallOiStrike = maxCallOiStrike,
            maxPutOiStrike = maxPutOiStrike,
            dominantCallActivity = dominantCallActivity,
            dominantPutActivity = dominantPutActivity,
            oiBuildupInterpretation = oiBuildupInterpretation,
            avgCallIv = avgCallIv,
            avgPutIv = avgPutIv,
            ivSkewPct = ivSkewPct,
            atmStrike = atmStrikeObj?.strikePrice,
            atmCallGreeks = atmCallGreeks,
            atmPutGreeks = atmPutGreeks,
            greeksSource = chain?.greeksSource ?: GreeksSource.UNAVAILABLE,
            vwapLevel = indicators?.vwap?.let { round2(it) },
            supportLevel = supportLevel?.let { round2(it) },
            resistanceLevel = resistanceLevel?.let { round2(it) },
            trendLabel = trendLabel,
            momentumLabel = momentumLabel,
            liquiditySummary = liquiditySummary,
            institutionalActivityNote = institutionalNote,
            dataFreshness = chain?.freshness ?: quote?.freshness ?: DataFreshness.UNAVAILABLE,
            hasLiveOptionChain = hasLiveChain
        )
    }

    /**
     * Evaluates all supported F&O instruments (Indices + NSE F&O stocks) using the 7-pillar confirmation matrix
     * and returns strictly ONE Single Best F&O Signal (BUY CE / BUY PE / SELL CE / SELL PE),
     * or NO TRADE, or FEED NOT CONNECTED when a live authorized derivatives feed is absent.
     */
    fun selectSingleBestFnoSignal(
        quotes: List<MarketQuote>,
        optionChains: Map<String, OptionChainSnapshot>,
        futuresMap: Map<String, FuturesContract>,
        feedState: FeedConnectionDashboardState,
        activeRecords: List<SignalRecordDoc>,
        eventShield: EventShieldStatus?,
        enginePaused: Boolean,
        dailyRiskCapReached: Boolean,
        allowOptionSellingStrategies: Boolean = true,
        minConfidence: Int = 65,
        minRiskReward: Double = 1.5,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): SingleBestFnoSignal {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMillis)
        val expiryValidityIst = IndianMarketClock.formatIstShort(nowEpochMillis + 90L * 60L * 1000L)

        // 1. Strict Live Feed Gate — NEVER fabricate or emit simulated live signals when feed is disconnected or stale
        val liveChains = optionChains.filter { (_, chain) ->
            chain.freshness == DataFreshness.REAL_TIME &&
                chain.strikes.isNotEmpty() &&
                chain.spotPrice != null &&
                chain.spotPrice > 0.0 &&
                !LiveDataValidationEngine.isOptionChainStale(chain, nowEpochMillis)
        }

        val feedBlockedStatus = feedState.connectionStatus in setOf(
            FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED,
            FeedConnectionStatus.FEED_DISCONNECTED,
            FeedConnectionStatus.OFFLINE,
            FeedConnectionStatus.CONNECTING,
            FeedConnectionStatus.RECONNECTING,
            FeedConnectionStatus.STALE_OPTION_CHAIN,
            FeedConnectionStatus.AUTHENTICATION_FAILED,
            FeedConnectionStatus.TOKEN_EXPIRED
        )

        if (feedBlockedStatus || liveChains.isEmpty()) {
            val permissionReason = when (feedState.connectionStatus) {
                FeedConnectionStatus.OFFLINE ->
                    "FEED NOT CONNECTED — Device is offline. Live DhanHQ F&O option chain will resume automatically once internet returns."
                FeedConnectionStatus.CONNECTING, FeedConnectionStatus.RECONNECTING ->
                    "FEED NOT CONNECTED — ${feedState.connectionStatus.label} to DhanHQ live stream. Waiting for fresh updates before evaluating signals."
                FeedConnectionStatus.STALE_OPTION_CHAIN ->
                    "STALE DATA BLOCK — Option chain timestamps exceeded freshness limits. Signals are automatically blocked to protect capital."
                FeedConnectionStatus.TOKEN_EXPIRED ->
                    "TOKEN EXPIRED — DhanHQ access token expired. Refresh token in Owner Control Centre to resume live analysis."
                FeedConnectionStatus.AUTHENTICATION_FAILED ->
                    "FEED NOT CONNECTED — DhanHQ authentication failed or Data API subscription is inactive. Verify credentials in Owner Control Centre."
                FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED ->
                    "CONNECTION NOT CONFIGURED — Configure DhanHQ Data API credentials or your secure Dhan backend relay in Owner Control Centre."
                FeedConnectionStatus.MARKET_CLOSED ->
                    "MARKET CLOSED — Indian F&O markets are closed. Live signals wait until the next NSE/BSE session (09:15–15:30 IST)."
                else ->
                    "FEED NOT CONNECTED — Live DhanHQ NSE/BSE F&O option-chain feed is unavailable. Signalora AI never fabricates live prices."
            }
            return SingleBestFnoSignal(
                action = FnoSignalAction.FEED_NOT_CONNECTED,
                underlyingSymbol = "NIFTY50",
                displayName = "F&O Option Chain Feed Offline",
                exchange = Exchange.NSE,
                isIndexUnderlying = true,
                optionType = OptionContractType.NONE,
                strikePrice = null,
                expiryDateIst = null,
                lotSize = null,
                entryPrice = null,
                stopLoss = null,
                target1 = null,
                target2 = null,
                target3 = null,
                riskReward = null,
                confidenceScore = 0,
                generatedAtIst = nowIst,
                signalValidityIst = "Awaiting Live Feed Connection",
                detailedReasoning = permissionReason,
                confirmationPillars = defaultUnconnectedPillars(),
                allSevenPillarsConfirmed = false,
                greeksSnapshot = null,
                openInterest = null,
                changeInOi = null,
                volume = null,
                impliedVolatility = null,
                bidAskSpreadPct = null,
                freshness = DataFreshness.UNAVAILABLE,
                feedConnected = false,
                feedStatusMessage = permissionReason,
                evaluatedInstrumentsCount = 0
            )
        }

        // 2. Global Safety Gates (Engine Pause, Event Shield, Daily Risk Cap)
        if (enginePaused || dailyRiskCapReached || eventShield?.isPausedForNewSignals == true) {
            val blockReason = when {
                enginePaused -> "Signal Engine is paused by Owner Risk Controls. No new F&O signal published."
                dailyRiskCapReached -> "Daily Risk Cap reached. Capital protection locked new F&O trade signals."
                else -> "News & Event Shield active (${eventShield?.summary ?: "High Event Risk"}). New F&O signals paused."
            }
            return noTradeSignal(
                reason = blockReason,
                pillars = listOf(
                    ConfirmationPillarCheck("Option Chain", false, "Paused by risk/event gate"),
                    ConfirmationPillarCheck("Price Action", false, "Paused by risk/event gate"),
                    ConfirmationPillarCheck("Volume & OI", false, "Paused by risk/event gate"),
                    ConfirmationPillarCheck("Market Trend", false, "Paused by risk/event gate"),
                    ConfirmationPillarCheck("Momentum", false, "Paused by risk/event gate"),
                    ConfirmationPillarCheck("Risk / Reward", false, blockReason),
                    ConfirmationPillarCheck("Liquidity & Spread", false, "Paused by risk/event gate")
                ),
                nowIst = nowIst,
                evaluatedCount = liveChains.size
            )
        }

        val quoteBySymbol = quotes.associateBy { it.instrument.symbol }
        val activeSymbols = activeRecords
            .filter { !it.statusEnum().isTerminal() }
            .map { it.symbol.uppercase() }
            .toSet()

        val supportedOrder = (IndianMarketCatalog.optionIndices + IndianMarketCatalog.fnoEquityUnderlyings).distinct()
        val evaluatedCandidates = mutableListOf<EvaluatedFnoCandidate>()
        var closestRejected: EvaluatedFnoCandidate? = null

        for (symbol in supportedOrder) {
            val chain = liveChains[symbol] ?: continue
            val quote = quoteBySymbol[symbol] ?: continue
            if (quote.candles.size < 15) continue

            // Prevent contradictory / duplicate active signal on same underlying
            if (activeSymbols.any { it.startsWith(symbol.uppercase()) }) {
                continue
            }

            // VIX spike protection
            if ((chain.indiaVix ?: 0.0) > MAX_INDIA_VIX) {
                continue
            }

            val indicators = TechnicalIndicatorEngine.analyzeAll(quote.candles)
            val futures = futuresMap[symbol]
            val analytics = analyzeCeVsPe(symbol, quote, chain, futures)

            val candidate = evaluateSingleInstrumentCandidate(
                quote = quote,
                chain = chain,
                indicators = indicators,
                analytics = analytics,
                allowOptionSellingStrategies = allowOptionSellingStrategies,
                minConfidence = minConfidence,
                minRiskReward = minRiskReward,
                nowIst = nowIst,
                validityIst = expiryValidityIst,
                evaluatedCount = liveChains.size
            ) ?: continue

            if (candidate.signal.allSevenPillarsConfirmed && candidate.signal.confidenceScore >= minConfidence) {
                evaluatedCandidates.add(candidate)
            } else {
                if (closestRejected == null || candidate.compositeScore > closestRejected.compositeScore) {
                    closestRejected = candidate
                }
            }
        }

        // 3. Select strictly ONE Single Best F&O Opportunity across all evaluated instruments
        val winner = evaluatedCandidates.maxByOrNull { it.compositeScore }
        if (winner != null) {
            val comparisonNote = if (evaluatedCandidates.size > 1) {
                " Selected as the SINGLE BEST F&O opportunity out of ${evaluatedCandidates.size} confirmed candidates across ${liveChains.size} live F&O instruments."
            } else {
                " Selected as the sole confirmed F&O opportunity across ${liveChains.size} live F&O instruments."
            }
            return winner.signal.copy(
                detailedReasoning = winner.signal.detailedReasoning + comparisonNote,
                evaluatedInstrumentsCount = liveChains.size
            )
        }

        // 4. Insufficient confirmation -> NO TRADE with transparent 7-pillar breakdown
        if (closestRejected != null) {
            val failedNames = closestRejected.signal.confirmationPillars.filter { !it.passed }.joinToString(", ") { it.name }
            return closestRejected.signal.copy(
                action = FnoSignalAction.NO_TRADE,
                allSevenPillarsConfirmed = false,
                detailedReasoning = "NO TRADE across ${liveChains.size} live F&O instruments. Closest candidate (${closestRejected.signal.underlyingSymbol} ${closestRejected.signal.strikePrice?.toInt() ?: ""} ${closestRejected.signal.optionType.label}) failed confirmation pillars: $failedNames. Signalora AI requires full 7-pillar agreement before publishing a trade.",
                evaluatedInstrumentsCount = liveChains.size
            )
        }

        return noTradeSignal(
            reason = "NO TRADE — Evaluated ${liveChains.size} live F&O instruments. No contract satisfied all 7 confirmation pillars (Option Chain, Price Action, Volume & OI, Market Trend, Momentum, Risk/Reward, Liquidity).",
            pillars = defaultNoSetupPillars(),
            nowIst = nowIst,
            evaluatedCount = liveChains.size
        )
    }

    private data class EvaluatedFnoCandidate(
        val signal: SingleBestFnoSignal,
        val compositeScore: Double
    )

    private fun evaluateSingleInstrumentCandidate(
        quote: MarketQuote,
        chain: OptionChainSnapshot,
        indicators: TechnicalIndicators,
        analytics: CeVsPeAnalytics,
        allowOptionSellingStrategies: Boolean,
        minConfidence: Int,
        minRiskReward: Double,
        nowIst: String,
        validityIst: String,
        evaluatedCount: Int
    ): EvaluatedFnoCandidate? {
        val spot = chain.spotPrice ?: quote.lastPrice ?: return null
        val isIndex = quote.instrument.isIndex
        val minVol = if (isIndex) INDEX_MIN_VOLUME else STOCK_MIN_VOLUME
        val minOi = if (isIndex) INDEX_MIN_OI else STOCK_MIN_OI

        // Determine candidate strategy direction from technical + option-chain structure
        val bullishTrend = indicators.supertrendBullish && indicators.ema9 >= indicators.ema20 && spot >= indicators.vwap
        val bearishTrend = !indicators.supertrendBullish && indicators.ema9 <= indicators.ema20 && spot <= indicators.vwap
        val bullishMomentum = indicators.rsi14 in 52.0..76.0 && indicators.macdHistogram > 0.0 && indicators.adx14 >= 18.0
        val bearishMomentum = indicators.rsi14 in 24.0..48.0 && indicators.macdHistogram < 0.0 && indicators.adx14 >= 18.0

        val putWritingDominant = analytics.totalPutChangeOi > analytics.totalCallChangeOi && (analytics.pcr ?: 1.0) >= 1.05
        val callWritingDominant = analytics.totalCallChangeOi > analytics.totalPutChangeOi && (analytics.pcr ?: 1.0) <= 0.95

        val rangeBoundHighIv = allowOptionSellingStrategies &&
            indicators.adx14 < 22.0 &&
            indicators.rsi14 in 38.0..62.0 &&
            ((analytics.avgCallIv ?: 0.0) >= MIN_OPTION_IV_SELL || (analytics.avgPutIv ?: 0.0) >= MIN_OPTION_IV_SELL)

        val candidateAction: FnoSignalAction = when {
            bullishTrend && (bullishMomentum || putWritingDominant) -> FnoSignalAction.BUY_CE
            bearishTrend && (bearishMomentum || callWritingDominant) -> FnoSignalAction.BUY_PE
            rangeBoundHighIv && callWritingDominant && analytics.maxCallOiStrike != null && spot < analytics.maxCallOiStrike ->
                FnoSignalAction.SELL_CE
            rangeBoundHighIv && putWritingDominant && analytics.maxPutOiStrike != null && spot > analytics.maxPutOiStrike ->
                FnoSignalAction.SELL_PE
            spot >= indicators.vwap -> FnoSignalAction.BUY_CE
            else -> FnoSignalAction.BUY_PE
        }

        val optionType = when (candidateAction) {
            FnoSignalAction.BUY_CE, FnoSignalAction.SELL_CE -> OptionContractType.CE
            FnoSignalAction.BUY_PE, FnoSignalAction.SELL_PE -> OptionContractType.PE
            else -> OptionContractType.NONE
        }

        val selectedStrike = pickBestStrikeForAction(
            strikes = chain.strikes,
            spot = spot,
            action = candidateAction,
            maxCallOiStrike = analytics.maxCallOiStrike,
            maxPutOiStrike = analytics.maxPutOiStrike
        ) ?: return null

        val isCall = optionType == OptionContractType.CE
        val ltp = if (isCall) selectedStrike.callLtp else selectedStrike.putLtp
        val oi = if (isCall) selectedStrike.callOi else selectedStrike.putOi
        val chgOi = if (isCall) selectedStrike.callChangeOi else selectedStrike.putChangeOi
        val volume = if (isCall) selectedStrike.callVolume else selectedStrike.putVolume
        val iv = if (isCall) selectedStrike.callIv else selectedStrike.putIv
        val bid = if (isCall) selectedStrike.callBid else selectedStrike.putBid
        val ask = if (isCall) selectedStrike.callAsk else selectedStrike.putAsk
        val bidQty = if (isCall) selectedStrike.callBidQty else selectedStrike.putBidQty
        val askQty = if (isCall) selectedStrike.callAskQty else selectedStrike.putAskQty

        val entry = ltp?.takeIf { it > 0.0 } ?: return null
        val spreadPct = if (bid != null && ask != null && bid > 0.0 && ask >= bid) {
            round2(((ask - bid) / entry) * 100.0)
        } else null

        val greeks = if (isCall) {
            OptionGreeksSnapshot(
                delta = selectedStrike.callDelta,
                gamma = selectedStrike.callGamma,
                theta = selectedStrike.callTheta,
                vega = selectedStrike.callVega,
                iv = selectedStrike.callIv,
                rho = selectedStrike.callRho,
                source = selectedStrike.greeksSource
            )
        } else {
            OptionGreeksSnapshot(
                delta = selectedStrike.putDelta,
                gamma = selectedStrike.putGamma,
                theta = selectedStrike.putTheta,
                vega = selectedStrike.putVega,
                iv = selectedStrike.putIv,
                rho = selectedStrike.putRho,
                source = selectedStrike.greeksSource
            )
        }

        // Compute SL, T1, T2, T3 based on buying vs defined-risk writing
        val isSell = candidateAction.isOptionSell
        val riskPct = if (isSell) 0.25 else 0.18
        val riskDistance = max(1.0, round2(entry * riskPct))
        val stopLoss: Double
        val target1: Double
        val target2: Double
        val target3: Double

        if (isSell) {
            stopLoss = round2(entry + riskDistance)
            target1 = round2(max(0.5, entry - riskDistance * 1.5))
            target2 = round2(max(0.5, entry - riskDistance * 2.1))
            target3 = round2(max(0.5, entry - riskDistance * 2.7))
        } else {
            stopLoss = round2(max(0.5, entry - riskDistance))
            target1 = round2(entry + riskDistance * 1.6)
            target2 = round2(entry + riskDistance * 2.4)
            target3 = round2(entry + riskDistance * 3.2)
        }

        val actualRisk = abs(entry - stopLoss)
        val rewardT1 = abs(target1 - entry)
        val riskReward = if (actualRisk > 0.0) round2(rewardT1 / actualRisk) else 0.0

        // --- 7-PILLAR CONFIRMATION MATRIX ---
        val pillar1OptionChainPass = when (candidateAction) {
            FnoSignalAction.BUY_CE -> putWritingDominant && (iv ?: 25.0) <= MAX_OPTION_IV_BUY
            FnoSignalAction.BUY_PE -> callWritingDominant && (iv ?: 25.0) <= MAX_OPTION_IV_BUY
            FnoSignalAction.SELL_CE -> callWritingDominant && (iv ?: 0.0) in MIN_OPTION_IV_SELL..MAX_OPTION_IV_SELL
            FnoSignalAction.SELL_PE -> putWritingDominant && (iv ?: 0.0) in MIN_OPTION_IV_SELL..MAX_OPTION_IV_SELL
            else -> false
        }
        val pillar1Detail = when (candidateAction) {
            FnoSignalAction.BUY_CE -> "PCR ${analytics.pcr ?: "N/A"}, Put ChgOI ${fmtSigned(analytics.totalPutChangeOi)} vs Call ChgOI ${fmtSigned(analytics.totalCallChangeOi)}, IV ${iv?.let { "${fmt1(it)}%" } ?: "N/A"}"
            FnoSignalAction.BUY_PE -> "PCR ${analytics.pcr ?: "N/A"}, Call ChgOI ${fmtSigned(analytics.totalCallChangeOi)} vs Put ChgOI ${fmtSigned(analytics.totalPutChangeOi)}, IV ${iv?.let { "${fmt1(it)}%" } ?: "N/A"}"
            FnoSignalAction.SELL_CE -> "Call writing resistance at ${analytics.maxCallOiStrike?.toInt() ?: "N/A"}, IV ${iv?.let { "${fmt1(it)}%" } ?: "N/A"} suitable for defined-risk theta capture"
            FnoSignalAction.SELL_PE -> "Put writing support at ${analytics.maxPutOiStrike?.toInt() ?: "N/A"}, IV ${iv?.let { "${fmt1(it)}%" } ?: "N/A"} suitable for defined-risk theta capture"
            else -> "Unavailable"
        }

        val pillar2PriceActionPass = when (candidateAction) {
            FnoSignalAction.BUY_CE -> spot >= indicators.vwap && (analytics.maxCallOiStrike == null || spot < analytics.maxCallOiStrike * 1.002)
            FnoSignalAction.BUY_PE -> spot <= indicators.vwap && (analytics.maxPutOiStrike == null || spot > analytics.maxPutOiStrike * 0.998)
            FnoSignalAction.SELL_CE -> analytics.maxCallOiStrike != null && spot < analytics.maxCallOiStrike
            FnoSignalAction.SELL_PE -> analytics.maxPutOiStrike != null && spot > analytics.maxPutOiStrike
            else -> false
        }
        val pillar2Detail = "Spot ₹${fmt2(spot)} vs VWAP ₹${fmt2(indicators.vwap)}, S1 ₹${fmt1(analytics.supportLevel ?: indicators.support1)}, R1 ₹${fmt1(analytics.resistanceLevel ?: indicators.resistance1)}"

        val pillar3VolumeOiPass = (volume ?: 0L) >= minVol && (oi ?: 0L) >= minOi && (chgOi ?: 0L) > 0L
        val pillar3Detail = "Strike Vol ${fmtCompact(volume)} (min ${fmtCompact(minVol)}), OI ${fmtCompact(oi)} (min ${fmtCompact(minOi)}), ChgOI ${fmtSigned(chgOi)}"

        val pillar4TrendPass = when (candidateAction) {
            FnoSignalAction.BUY_CE -> bullishTrend
            FnoSignalAction.BUY_PE -> bearishTrend
            FnoSignalAction.SELL_CE -> !bullishTrend && indicators.adx14 < 24.0
            FnoSignalAction.SELL_PE -> !bearishTrend && indicators.adx14 < 24.0
            else -> false
        }
        val pillar4Detail = analytics.trendLabel

        val pillar5MomentumPass = when (candidateAction) {
            FnoSignalAction.BUY_CE -> bullishMomentum
            FnoSignalAction.BUY_PE -> bearishMomentum
            FnoSignalAction.SELL_CE -> indicators.rsi14 in 36.0..60.0 && indicators.macdHistogram <= 0.5
            FnoSignalAction.SELL_PE -> indicators.rsi14 in 40.0..64.0 && indicators.macdHistogram >= -0.5
            else -> false
        }
        val pillar5Detail = "RSI ${fmt1(indicators.rsi14)}, MACD Hist ${fmt2(indicators.macdHistogram)}, ADX ${fmt1(indicators.adx14)}"

        val pillar6RiskRewardPass = riskReward >= minRiskReward &&
            (if (isSell) stopLoss > entry && target1 < entry && target2 < target1 && target3 < target2
            else stopLoss < entry && target1 > entry && target2 > target1 && target3 > target2)
        val pillar6Detail = "R:R ${fmt2(riskReward)}:1 (min ${fmt2(minRiskReward)}:1), Entry ₹${fmt2(entry)}, SL ₹${fmt2(stopLoss)}, T1/T2/T3 ₹${fmt2(target1)}/₹${fmt2(target2)}/₹${fmt2(target3)}"

        val depthNote = if (bidQty != null && askQty != null) " (Depth ${fmtCompact(bidQty)}/${fmtCompact(askQty)})" else ""
        val pillar7LiquidityPass = spreadPct != null && spreadPct <= MAX_BID_ASK_SPREAD_PCT
        val pillar7Detail = if (spreadPct != null) {
            "Bid/Ask ₹${fmt2(bid ?: 0.0)}/₹${fmt2(ask ?: 0.0)} (Spread ${fmt2(spreadPct)}% <= $MAX_BID_ASK_SPREAD_PCT%)$depthNote"
        } else {
            "Bid/Ask quotes unavailable — cannot confirm execution liquidity"
        }

        val pillars = listOf(
            ConfirmationPillarCheck("Option Chain", pillar1OptionChainPass, pillar1Detail),
            ConfirmationPillarCheck("Price Action", pillar2PriceActionPass, pillar2Detail),
            ConfirmationPillarCheck("Volume & OI", pillar3VolumeOiPass, pillar3Detail),
            ConfirmationPillarCheck("Market Trend", pillar4TrendPass, pillar4Detail),
            ConfirmationPillarCheck("Momentum", pillar5MomentumPass, pillar5Detail),
            ConfirmationPillarCheck("Risk / Reward", pillar6RiskRewardPass, pillar6Detail),
            ConfirmationPillarCheck("Liquidity & Spread", pillar7LiquidityPass, pillar7Detail)
        )

        val passedCount = pillars.count { it.passed }
        val allConfirmed = passedCount == 7

        // Confidence scoring anchored strictly in verified confirmation pillars & quantitative metrics
        val baseScore = passedCount * 10
        val liquidityBonus = if (spreadPct != null && spreadPct <= 1.2) 8 else if (spreadPct != null && spreadPct <= 2.2) 4 else 0
        val oiBonus = if ((oi ?: 0L) >= minOi * 3 && (volume ?: 0L) >= minVol * 2) 8 else if ((oi ?: 0L) >= minOi) 4 else 0
        val rrBonus = if (riskReward >= 1.8) 6 else if (riskReward >= minRiskReward) 3 else 0
        val trendStrengthBonus = if (indicators.adx14 >= 25.0 || (isSell && indicators.adx14 < 18.0)) 6 else 2
        val confidence = (baseScore + liquidityBonus + oiBonus + rrBonus + trendStrengthBonus).coerceIn(10, 96)

        val greeksSummaryText = if (greeks.delta != null) {
            "Greeks (${greeks.source.label}): Δ=${fmt2(greeks.delta)}, Γ=${greeks.gamma?.let { fmt4(it) } ?: "N/A"}, Θ=${greeks.theta?.let { fmt2(it) } ?: "N/A"}, ν=${greeks.vega?.let { fmt2(it) } ?: "N/A"}."
        } else {
            "Greeks unavailable from provider."
        }

        val reasoning = buildString {
            append("${candidateAction.label} ${quote.instrument.symbol} ${selectedStrike.strikePrice.toInt()} ${optionType.label} (Exp ${chain.expiryDateIst}). ")
            append("Option chain shows ${analytics.oiBuildupInterpretation} with PCR ${analytics.pcr ?: "N/A"} ")
            append("(Max PE OI support: ${analytics.maxPutOiStrike?.toInt() ?: "N/A"}, Max CE OI resistance: ${analytics.maxCallOiStrike?.toInt() ?: "N/A"}). ")
            append("Spot ₹${fmt2(spot)} vs VWAP ₹${fmt2(indicators.vwap)}, ${analytics.trendLabel}. ")
            append("Strike OI ${fmtCompact(oi)} (Chg ${fmtSigned(chgOi)}), Vol ${fmtCompact(volume)}, IV ${iv?.let { "${fmt1(it)}%" } ?: "N/A"}, Spread ${spreadPct?.let { "${fmt2(it)}%" } ?: "N/A"}. ")
            append(greeksSummaryText)
            if (isSell) {
                append(" Defined-risk option writing setup requires strict SL ₹${fmt2(stopLoss)} and manual margin verification.")
            }
        }

        val signal = SingleBestFnoSignal(
            action = if (allConfirmed && confidence >= minConfidence) candidateAction else FnoSignalAction.NO_TRADE,
            underlyingSymbol = quote.instrument.symbol,
            displayName = quote.instrument.name,
            exchange = quote.instrument.exchange,
            isIndexUnderlying = isIndex,
            optionType = optionType,
            strikePrice = selectedStrike.strikePrice,
            expiryDateIst = chain.expiryDateIst,
            lotSize = IndianMarketCatalog.verifiedLotSizeOrNull(chain.contractLotSize),
            entryPrice = entry,
            stopLoss = stopLoss,
            target1 = target1,
            target2 = target2,
            target3 = target3,
            riskReward = riskReward,
            confidenceScore = confidence,
            generatedAtIst = nowIst,
            signalValidityIst = validityIst,
            detailedReasoning = reasoning,
            confirmationPillars = pillars,
            allSevenPillarsConfirmed = allConfirmed,
            greeksSnapshot = greeks.takeIf { it.delta != null || it.theta != null },
            openInterest = oi,
            changeInOi = chgOi,
            volume = volume,
            impliedVolatility = iv,
            bidAskSpreadPct = spreadPct,
            freshness = chain.freshness,
            feedConnected = true,
            feedStatusMessage = "Live Real-Time F&O Feed Connected (${chain.timestampIst})",
            evaluatedInstrumentsCount = evaluatedCount
        )

        val compositeScore = (passedCount * 100.0) + confidence + (riskReward * 8.0) - (spreadPct ?: 5.0) * 4.0 +
            (if (isIndex) 3.0 else 0.0) // mild tie-breaker toward tighter index liquidity
        return EvaluatedFnoCandidate(signal = signal, compositeScore = compositeScore)
    }

    private fun pickBestStrikeForAction(
        strikes: List<OptionChainStrike>,
        spot: Double,
        action: FnoSignalAction,
        maxCallOiStrike: Double?,
        maxPutOiStrike: Double?
    ): OptionChainStrike? {
        if (strikes.isEmpty()) return null
        return when (action) {
            FnoSignalAction.BUY_CE -> {
                // Prefer ATM or 1-step ITM/OTM call with valid LTP & highest liquidity
                val nearStrikes = strikes.sortedBy { abs(it.strikePrice - spot) }.take(3)
                nearStrikes
                    .filter { (it.callLtp ?: 0.0) > 0.0 }
                    .maxByOrNull { (it.callVolume ?: 0L) + (it.callOi ?: 0L) / 2L }
                    ?: nearStrikes.firstOrNull()
            }
            FnoSignalAction.BUY_PE -> {
                val nearStrikes = strikes.sortedBy { abs(it.strikePrice - spot) }.take(3)
                nearStrikes
                    .filter { (it.putLtp ?: 0.0) > 0.0 }
                    .maxByOrNull { (it.putVolume ?: 0L) + (it.putOi ?: 0L) / 2L }
                    ?: nearStrikes.firstOrNull()
            }
            FnoSignalAction.SELL_CE -> {
                // OTM Call writing at or near Max Call OI resistance above spot
                val target = maxCallOiStrike ?: (spot * 1.01)
                strikes.filter { it.strikePrice > spot && (it.callLtp ?: 0.0) > 0.0 }
                    .minByOrNull { abs(it.strikePrice - target) }
                    ?: strikes.minByOrNull { abs(it.strikePrice - spot) }
            }
            FnoSignalAction.SELL_PE -> {
                // OTM Put writing at or near Max Put OI support below spot
                val target = maxPutOiStrike ?: (spot * 0.99)
                strikes.filter { it.strikePrice < spot && (it.putLtp ?: 0.0) > 0.0 }
                    .minByOrNull { abs(it.strikePrice - target) }
                    ?: strikes.minByOrNull { abs(it.strikePrice - spot) }
            }
            else -> strikes.minByOrNull { abs(it.strikePrice - spot) }
        }
    }

    private fun classifyOptionSideActivity(
        isCall: Boolean,
        totalChangeOi: Long,
        spotChangePct: Double,
        hasLiveChain: Boolean
    ): String {
        if (!hasLiveChain) return "Unavailable (Feed Not Connected)"
        return if (isCall) {
            when {
                totalChangeOi > 0L && spotChangePct < -0.15 -> "Call Writing (Resistance Buildup)"
                totalChangeOi > 0L && spotChangePct > 0.15 -> "Call Long Buildup"
                totalChangeOi < 0L && spotChangePct > 0.15 -> "Call Short Covering (Bullish Squeeze)"
                totalChangeOi < 0L && spotChangePct < -0.15 -> "Call Long Unwinding"
                else -> "Balanced Call OI Activity"
            }
        } else {
            when {
                totalChangeOi > 0L && spotChangePct > 0.15 -> "Put Writing (Support Buildup)"
                totalChangeOi > 0L && spotChangePct < -0.15 -> "Put Long Buildup"
                totalChangeOi < 0L && spotChangePct < -0.15 -> "Put Short Covering / Support Break"
                totalChangeOi < 0L && spotChangePct > 0.15 -> "Put Long Unwinding"
                else -> "Balanced Put OI Activity"
            }
        }
    }

    private fun buildOverallBuildupSummary(
        hasLiveChain: Boolean,
        spotChangePct: Double,
        totalCallChangeOi: Long,
        totalPutChangeOi: Long,
        futures: FuturesContract?,
        chainBuildup: BuildupType?
    ): String {
        if (!hasLiveChain) return "Unavailable — Connect live F&O feed for OI buildup analysis"
        val futLabel = futures?.takeIf { it.freshness == DataFreshness.REAL_TIME }?.buildup?.label
        val optSummary = when {
            spotChangePct > 0.15 && totalPutChangeOi > totalCallChangeOi && totalCallChangeOi < 0L ->
                "Short Covering + Put Writing (Bullish)"
            spotChangePct > 0.15 && totalPutChangeOi > totalCallChangeOi ->
                "Long Buildup & Put Writing Support"
            spotChangePct < -0.15 && totalCallChangeOi > totalPutChangeOi && totalPutChangeOi < 0L ->
                "Long Unwinding + Call Writing (Bearish)"
            spotChangePct < -0.15 && totalCallChangeOi > totalPutChangeOi ->
                "Short Buildup & Call Writing Resistance"
            else -> chainBuildup?.label ?: "Balanced OI Consolidation"
        }
        return if (futLabel != null && futLabel != "Neutral") "$optSummary • Futures: $futLabel" else optSummary
    }

    private fun buildLiquiditySummary(atmStrike: OptionChainStrike?, hasLiveChain: Boolean): String {
        if (!hasLiveChain || atmStrike == null) return "Unavailable (No live bid/ask quotes)"
        val ceSpread = if (atmStrike.callBid != null && atmStrike.callAsk != null && (atmStrike.callLtp ?: 0.0) > 0.0) {
            round2(((atmStrike.callAsk - atmStrike.callBid) / atmStrike.callLtp!!) * 100.0)
        } else null
        val peSpread = if (atmStrike.putBid != null && atmStrike.putAsk != null && (atmStrike.putLtp ?: 0.0) > 0.0) {
            round2(((atmStrike.putAsk - atmStrike.putBid) / atmStrike.putLtp!!) * 100.0)
        } else null
        return "ATM CE Spread: ${ceSpread?.let { "${fmt2(it)}%" } ?: "N/A"} | PE Spread: ${peSpread?.let { "${fmt2(it)}%" } ?: "N/A"} | ATM Vol: CE ${fmtCompact(atmStrike.callVolume)} / PE ${fmtCompact(atmStrike.putVolume)}"
    }

    private fun buildInstitutionalActivityNote(
        hasLiveChain: Boolean,
        totalCallChangeOi: Long,
        totalPutChangeOi: Long,
        totalCallVol: Long,
        totalPutVol: Long,
        futures: FuturesContract?
    ): String {
        if (!hasLiveChain) {
            return "Institutional FII/DII option flow unavailable — live exchange/licensed derivatives feed not connected."
        }
        val netOiDelta = totalPutChangeOi - totalCallChangeOi
        val futuresOiText = futures?.takeIf { it.freshness == DataFreshness.REAL_TIME && it.changeInOi != null }
            ?.let { " Futures ChgOI ${fmtSigned(it.changeInOi)}." } ?: ""
        return when {
            netOiDelta > 150_000L && totalPutVol + totalCallVol > 50_000L ->
                "Heavy net Put OI addition (${fmtSigned(netOiDelta)}) suggests institutional support building.$futuresOiText (Derived from live exchange OI only; official end-of-day FII/DII reports publish post-close.)"
            netOiDelta < -150_000L && totalPutVol + totalCallVol > 50_000L ->
                "Heavy net Call OI addition (${fmtSigned(abs(netOiDelta))}) suggests institutional overhead supply.$futuresOiText (Derived from live exchange OI only; official end-of-day FII/DII reports publish post-close.)"
            else ->
                "No extreme institutional OI skew detected on live chain.$futuresOiText Official FII/DII participant-wise OI publishes post-market."
        }
    }

    private fun buildFeedWarningMessage(
        feedState: FeedConnectionDashboardState,
        selectedChain: OptionChainSnapshot?,
        feedConnected: Boolean
    ): String? {
        return when {
            !feedConnected -> when (feedState.connectionStatus) {
                FeedConnectionStatus.OFFLINE ->
                    "OFFLINE — No active internet connection. Waiting for network recovery to reconnect live feed."
                FeedConnectionStatus.CONNECTING, FeedConnectionStatus.RECONNECTING ->
                    "${feedState.connectionStatus.label} — Establishing authorized real-time NSE/BSE WebSocket stream."
                FeedConnectionStatus.STALE_OPTION_CHAIN ->
                    "STALE DATA PROTECTION — Signals automatically blocked until fresh real-time option ticks arrive."
                FeedConnectionStatus.TOKEN_EXPIRED ->
                    "TOKEN EXPIRED — DhanHQ access token expired. Refresh token in Owner Control Centre."
                FeedConnectionStatus.AUTHENTICATION_FAILED ->
                    "AUTH FAILED — DhanHQ rejected credentials or Data API subscription is inactive. Verify in Owner Control Centre."
                FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED ->
                    "CONNECTION NOT CONFIGURED — Configure DhanHQ Data API credentials or secure Dhan backend in Owner Control Centre."
                else ->
                    "FEED NOT CONNECTED — Live DhanHQ option-chain feed is unavailable. Showing verified status without fabricated quotes."
            }
            selectedChain == null || selectedChain.strikes.isEmpty() ->
                "Selected instrument option chain is unavailable or delayed from feed."
            selectedChain.freshness == DataFreshness.DELAYED ->
                "DELAYED DATA WARNING — Option chain timestamps are delayed; real-time F&O trade signals require live quotes."
            selectedChain.freshness == DataFreshness.HISTORICAL_EOD ->
                "STALE / EOD DATA WARNING — Option chain data is historical/stale. Reconnect live feed before relying on levels."
            else -> null
        }
    }

    private fun findAtmStrike(strikes: List<OptionChainStrike>, spot: Double?): Double? =
        findAtmStrikeObj(strikes, spot)?.strikePrice

    private fun findAtmStrikeObj(strikes: List<OptionChainStrike>, spot: Double?): OptionChainStrike? {
        if (spot == null || strikes.isEmpty()) return null
        return strikes.minByOrNull { abs(it.strikePrice - spot) }
    }

    private fun noTradeSignal(
        reason: String,
        pillars: List<ConfirmationPillarCheck>,
        nowIst: String,
        evaluatedCount: Int
    ): SingleBestFnoSignal = SingleBestFnoSignal(
        action = FnoSignalAction.NO_TRADE,
        underlyingSymbol = "F&O UNIVERSE",
        displayName = "No Confirmed Single Trade",
        exchange = Exchange.NSE,
        isIndexUnderlying = true,
        optionType = OptionContractType.NONE,
        strikePrice = null,
        expiryDateIst = null,
        lotSize = null,
        entryPrice = null,
        stopLoss = null,
        target1 = null,
        target2 = null,
        target3 = null,
        riskReward = null,
        confidenceScore = 0,
        generatedAtIst = nowIst,
        signalValidityIst = "Monitoring Live Chain",
        detailedReasoning = reason,
        confirmationPillars = pillars,
        allSevenPillarsConfirmed = false,
        greeksSnapshot = null,
        openInterest = null,
        changeInOi = null,
        volume = null,
        impliedVolatility = null,
        bidAskSpreadPct = null,
        freshness = DataFreshness.REAL_TIME,
        feedConnected = true,
        feedStatusMessage = "Live Feed Active — Waiting for 7-Pillar Agreement",
        evaluatedInstrumentsCount = evaluatedCount
    )

    private fun defaultUnconnectedPillars(): List<ConfirmationPillarCheck> = listOf(
        ConfirmationPillarCheck("Option Chain", false, "Feed not connected"),
        ConfirmationPillarCheck("Price Action", false, "Awaiting live feed"),
        ConfirmationPillarCheck("Volume & OI", false, "Awaiting live OI/Volume"),
        ConfirmationPillarCheck("Market Trend", false, "Awaiting live feed"),
        ConfirmationPillarCheck("Momentum", false, "Awaiting live feed"),
        ConfirmationPillarCheck("Risk / Reward", false, "Cannot compute without live premium"),
        ConfirmationPillarCheck("Liquidity & Spread", false, "No live bid/ask quotes")
    )

    private fun defaultNoSetupPillars(): List<ConfirmationPillarCheck> = listOf(
        ConfirmationPillarCheck("Option Chain", false, "No dominant CE/PE alignment"),
        ConfirmationPillarCheck("Price Action", false, "Spot near chop/no clean VWAP bias"),
        ConfirmationPillarCheck("Volume & OI", false, "Below liquidity threshold"),
        ConfirmationPillarCheck("Market Trend", false, "Trend inconclusive"),
        ConfirmationPillarCheck("Momentum", false, "Momentum mixed"),
        ConfirmationPillarCheck("Risk / Reward", false, "R:R below minimum"),
        ConfirmationPillarCheck("Liquidity & Spread", false, "Tight spread confirmation pending")
    )

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun fmt4(v: Double): String = String.format(Locale.US, "%.4f", v)

    private fun fmtCompact(v: Long?): String = when {
        v == null -> "N/A"
        abs(v) >= 100_000L -> String.format(Locale.US, "%.1fL", v / 100_000.0)
        abs(v) >= 1_000L -> String.format(Locale.US, "%.1fK", v / 1_000.0)
        else -> "$v"
    }

    private fun fmtSigned(v: Long?): String = when {
        v == null -> "N/A"
        v > 0L -> "+${fmtCompact(v)}"
        else -> fmtCompact(v)
    }
}
