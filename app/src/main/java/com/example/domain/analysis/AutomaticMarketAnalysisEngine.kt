package com.example.domain.analysis

import com.example.data.market.IndianMarketCatalog
import com.example.domain.model.BuildupType
import com.example.domain.model.DataQualityStatus
import com.example.domain.model.MarketQuote
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionContractType
import com.example.domain.model.Timeframe
import com.example.domain.model.ValidatedMarketRecord
import com.example.domain.time.IndianMarketClock
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class FieldAvailabilityStatus(val label: String) {
    LIVE_VERIFIED("LIVE VERIFIED"),
    DELAYED("DELAYED"),
    IMPORTED_VERIFIED("IMPORTED (FREE MODE)"),
    UNAVAILABLE("UNAVAILABLE")
}

data class OptionChainAnalysisSummary(
    val underlyingSymbol: String,
    val expiryDateIst: String,
    val strikesCount: Int,
    val atmStrike: Double?,
    val atmCallLtp: Double?,
    val atmPutLtp: Double?,
    val totalCallOi: Long?,
    val totalPutOi: Long?,
    val netCallChangeOi: Long?,
    val netPutChangeOi: Long?,
    val pcr: Double?,
    val maxPainStrike: Double?,
    val atmCallIv: Double?,
    val atmPutIv: Double?,
    val buildupSummary: BuildupType,
    val oiBiasLabel: String,
    val dataQualityStatus: DataQualityStatus
)

data class IndicatorAvailabilityItem(
    val name: String,
    val category: String,
    val availability: FieldAvailabilityStatus,
    val valueSummary: String,
    val detailNote: String
)

data class DataFieldAvailability(
    val fieldName: String,
    val availability: FieldAvailabilityStatus,
    val sourceDetail: String
)

data class InstrumentCoverageSummary(
    val nifty50Verified: Boolean,
    val bankNiftyVerified: Boolean,
    val nseEquitiesVerifiedCount: Int,
    val nseEquitiesTotalCount: Int,
    val optionChainsVerifiedCount: Int,
    val equityOptionChainsVerifiedCount: Int
)

data class BestAutomaticOpportunity(
    val action: FiveMinuteSignalAction,
    val isActionable: Boolean,
    val symbol: String,
    val instrumentName: String,
    val exchangeLabel: String,
    val segmentLabel: String,
    val timeframe: Timeframe,
    val optionType: OptionContractType = OptionContractType.NONE,
    val strikePrice: Double? = null,
    val expiryDateIst: String? = null,
    val entryPrice: Double? = null,
    val stopLoss: Double? = null,
    val target1: Double? = null,
    val target2: Double? = null,
    val target3: Double? = null,
    val riskRewardRatio: Double? = null,
    val confidenceScore: Int = 0,
    val signalTimestampIst: String,
    val candleTimestampIst: String,
    val dataSource: String,
    val dataQualityStatus: DataQualityStatus,
    val explanation: String,
    val waitReason: String?,
    val indicatorSnapshot: StrictIndicatorSnapshot? = null,
    val optionChainSummary: OptionChainAnalysisSummary? = null,
    val sourceSignal: FiveMinuteSignal? = null
) {
    fun displayHeadline(): String {
        if (!isActionable) return "WAIT — NO VERIFIED OPPORTUNITY"
        val optSuffix = if (optionType != OptionContractType.NONE && strikePrice != null) {
            " ${strikePrice.toInt()} ${optionType.label}"
        } else ""
        return "${action.label} $symbol$optSuffix"
    }
}

data class AutomaticMarketAnalysisReport(
    val operatingModeLabel: String,
    val activeTimeframe: Timeframe,
    val autoRefreshIntervalMinutes: Int,
    val evaluatedAtIst: String,
    val evaluatedInstrumentsCount: Int,
    val verifiedInstrumentsCount: Int,
    val buyCount: Int,
    val sellCount: Int,
    val waitCount: Int,
    val bestOpportunity: BestAutomaticOpportunity,
    val coverage: InstrumentCoverageSummary,
    val indicatorAvailability: List<IndicatorAvailabilityItem>,
    val marketDataAvailability: List<DataFieldAvailability>
)

/**
 * Automatic Market Analysis & Best Single Opportunity Engine.
 *
 * Non-negotiable data integrity rules:
 * - Uses ONLY verified market data (authorized live feed when configured, or validated user-imported
 *   OHLCV CSV / Manual Snapshot / Option Chain CSV in FREE_MODE).
 * - NEVER fabricates prices, candles, option chains, OI, Change in OI, or IV.
 * - Clearly distinguishes LIVE_VERIFIED, DELAYED, IMPORTED_VERIFIED (Historical/Manual), and UNAVAILABLE.
 * - NEVER generates actionable BUY or SELL signals from missing, stale, or invalid data.
 */
object AutomaticMarketAnalysisEngine {

    const val DEFAULT_AUTO_REFRESH_INTERVAL_MINUTES = 5
    const val DEFAULT_AUTO_REFRESH_INTERVAL_SEC = 300L

    fun analyzeOptionChain(
        snapshot: OptionChainSnapshot?,
        status: DataQualityStatus
    ): OptionChainAnalysisSummary? {
        if (snapshot == null || snapshot.strikes.isEmpty()) return null
        if (status == DataQualityStatus.UNAVAILABLE || status == DataQualityStatus.INVALID) return null

        val strikes = snapshot.strikes
        val callOis = strikes.mapNotNull { it.callOi }
        val putOis = strikes.mapNotNull { it.putOi }
        val totalCallOi = callOis.takeIf { it.isNotEmpty() }?.sum()
        val totalPutOi = putOis.takeIf { it.isNotEmpty() }?.sum()

        val callChgOis = strikes.mapNotNull { it.callChangeOi }
        val putChgOis = strikes.mapNotNull { it.putChangeOi }
        val netCallChangeOi = callChgOis.takeIf { it.isNotEmpty() }?.sum()
        val netPutChangeOi = putChgOis.takeIf { it.isNotEmpty() }?.sum()

        val spot = snapshot.spotPrice
        val atmStrikeObj = if (spot != null && spot > 0.0) {
            strikes.minByOrNull { abs(it.strikePrice - spot) }
        } else {
            strikes[strikes.size / 2]
        }

        val pcr = snapshot.pcr ?: if (totalCallOi != null && totalCallOi > 0L && totalPutOi != null && totalPutOi > 0L) {
            ((totalPutOi.toDouble() / totalCallOi.toDouble()) * 100.0).roundToInt() / 100.0
        } else null

        val oiBiasLabel = when {
            pcr == null && netCallChangeOi == null && netPutChangeOi == null -> "UNAVAILABLE"
            (pcr != null && pcr >= 1.15) || (netPutChangeOi != null && netCallChangeOi != null && netPutChangeOi > netCallChangeOi) ->
                "BULLISH OI SUPPORT"
            (pcr != null && pcr <= 0.85) || (netCallChangeOi != null && netPutChangeOi != null && netCallChangeOi > netPutChangeOi) ->
                "BEARISH OI RESISTANCE"
            else -> "NEUTRAL / BALANCED OI"
        }

        return OptionChainAnalysisSummary(
            underlyingSymbol = snapshot.underlyingSymbol,
            expiryDateIst = snapshot.expiryDateIst,
            strikesCount = strikes.size,
            atmStrike = atmStrikeObj?.strikePrice,
            atmCallLtp = atmStrikeObj?.callLtp,
            atmPutLtp = atmStrikeObj?.putLtp,
            totalCallOi = totalCallOi,
            totalPutOi = totalPutOi,
            netCallChangeOi = netCallChangeOi,
            netPutChangeOi = netPutChangeOi,
            pcr = pcr,
            maxPainStrike = snapshot.maxPainStrike,
            atmCallIv = atmStrikeObj?.callIv,
            atmPutIv = atmStrikeObj?.putIv,
            buildupSummary = snapshot.buildupSummary,
            oiBiasLabel = oiBiasLabel,
            dataQualityStatus = status
        )
    }

    fun buildReport(
        operatingModeLabel: String,
        activeTimeframe: Timeframe,
        signals: List<FiveMinuteSignal>,
        validatedQuoteRecords: List<ValidatedMarketRecord<MarketQuote>>,
        validatedOptionChains: Map<String, ValidatedMarketRecord<OptionChainSnapshot>>,
        isLiveFeedConnected: Boolean,
        nowEpochMs: Long = System.currentTimeMillis()
    ): AutomaticMarketAnalysisReport {
        val nowIst = IndianMarketClock.formatIstShort(nowEpochMs)
        val validQuotes = validatedQuoteRecords.filter {
            it.payload != null &&
                it.status != DataQualityStatus.UNAVAILABLE &&
                it.status != DataQualityStatus.INVALID &&
                it.status != DataQualityStatus.STALE
        }
        val validChains = validatedOptionChains.filterValues {
            it.payload != null &&
                it.status != DataQualityStatus.UNAVAILABLE &&
                it.status != DataQualityStatus.INVALID &&
                it.status != DataQualityStatus.STALE
        }

        val niftyVerified = validQuotes.any { it.instrumentId.equals("NIFTY50", ignoreCase = true) }
        val bankNiftyVerified = validQuotes.any { it.instrumentId.equals("BANKNIFTY", ignoreCase = true) }
        val allNseEquities = IndianMarketCatalog.instruments.filter { !it.isIndex && it.exchange.name == "NSE" }
        val nseEquitiesVerified = validQuotes.count { rec ->
            val inst = rec.payload?.instrument
            inst != null && !inst.isIndex && inst.exchange.name == "NSE"
        }
        val equityOptionChainsVerified = validChains.keys.count { sym ->
            val inst = IndianMarketCatalog.findBySymbol(sym)
            inst != null && !inst.isIndex
        }

        val coverage = InstrumentCoverageSummary(
            nifty50Verified = niftyVerified,
            bankNiftyVerified = bankNiftyVerified,
            nseEquitiesVerifiedCount = nseEquitiesVerified,
            nseEquitiesTotalCount = allNseEquities.size,
            optionChainsVerifiedCount = validChains.size,
            equityOptionChainsVerifiedCount = equityOptionChainsVerified
        )

        val buyCount = signals.count {
            it.action == FiveMinuteSignalAction.BUY || it.action == FiveMinuteSignalAction.STRONG_BUY
        }
        val sellCount = signals.count {
            it.action == FiveMinuteSignalAction.SELL || it.action == FiveMinuteSignalAction.STRONG_SELL
        }
        val waitCount = signals.count { it.action == FiveMinuteSignalAction.WAIT }

        // Select ONE Best Single Opportunity strictly from verified, non-stale, non-invalid signals
        val actionableSignals = signals.filter { sig ->
            sig.action != FiveMinuteSignalAction.WAIT &&
                sig.dataQualityStatus != DataQualityStatus.STALE &&
                sig.dataQualityStatus != DataQualityStatus.UNAVAILABLE &&
                sig.dataQualityStatus != DataQualityStatus.INVALID &&
                sig.entryPrice != null &&
                sig.stopLoss != null &&
                sig.target1 != null
        }

        val topSignal = actionableSignals.sortedWith(
            compareByDescending<FiveMinuteSignal> { freshnessPriority(it.dataQualityStatus) }
                .thenByDescending { it.ruleConfirmationScore }
                .thenByDescending { it.riskRewardRatio ?: 0.0 }
                .thenByDescending { if (it.optionType != OptionContractType.NONE) 1 else 0 }
        ).firstOrNull()

        val bestOpportunity = if (topSignal != null) {
            BestAutomaticOpportunity(
                action = topSignal.action,
                isActionable = true,
                symbol = topSignal.instrument.symbol,
                instrumentName = topSignal.instrument.name,
                exchangeLabel = topSignal.instrument.exchange.label,
                segmentLabel = topSignal.segmentLabel,
                timeframe = topSignal.timeframe,
                optionType = topSignal.optionType,
                strikePrice = topSignal.strikePrice,
                expiryDateIst = topSignal.expiryDateIst,
                entryPrice = topSignal.entryPrice,
                stopLoss = topSignal.stopLoss,
                target1 = topSignal.target1,
                target2 = topSignal.target2,
                target3 = topSignal.target3,
                riskRewardRatio = topSignal.riskRewardRatio,
                confidenceScore = topSignal.ruleConfirmationScore,
                signalTimestampIst = topSignal.generatedAtIst,
                candleTimestampIst = topSignal.candleTimestampIst,
                dataSource = topSignal.dataSource,
                dataQualityStatus = topSignal.dataQualityStatus,
                explanation = topSignal.explanation,
                waitReason = null,
                indicatorSnapshot = topSignal.indicatorSnapshot,
                optionChainSummary = topSignal.optionChainSummary,
                sourceSignal = topSignal
            )
        } else {
            val latestWait = signals.firstOrNull()
            val reason = when {
                validQuotes.isEmpty() && !isLiveFeedConnected ->
                    "LIVE DATA NOT CONNECTED — No verified ${activeTimeframe.label} market data loaded in FREE MODE. Import validated OHLCV CSV / Manual Snapshot / Option Chain CSV in Data & CSV to generate verified signals."
                latestWait?.waitOrRejectionReason != null ->
                    latestWait.waitOrRejectionReason
                else ->
                    "WAIT — No instrument satisfied multi-indicator confluence and risk/reward criteria on ${activeTimeframe.label}."
            }
            BestAutomaticOpportunity(
                action = FiveMinuteSignalAction.WAIT,
                isActionable = false,
                symbol = latestWait?.instrument?.symbol ?: "WAIT",
                instrumentName = latestWait?.instrument?.name ?: "Awaiting Verified Market Data",
                exchangeLabel = latestWait?.instrument?.exchange?.label ?: "NSE",
                segmentLabel = latestWait?.segmentLabel ?: "Signals Only",
                timeframe = activeTimeframe,
                signalTimestampIst = nowIst,
                candleTimestampIst = latestWait?.candleTimestampIst ?: "Unavailable",
                dataSource = latestWait?.dataSource ?: "FREE MODE (No Verified Data Loaded)",
                dataQualityStatus = latestWait?.dataQualityStatus ?: DataQualityStatus.UNAVAILABLE,
                explanation = "WAIT: $reason",
                waitReason = reason,
                indicatorSnapshot = latestWait?.indicatorSnapshot,
                optionChainSummary = latestWait?.optionChainSummary,
                sourceSignal = latestWait
            )
        }

        // Build honest Indicator Availability Matrix based on the best signal or latest verified dataset
        val referenceSignal = topSignal ?: signals.firstOrNull()
        val referenceChainRec = topSignal?.instrument?.symbol?.let { validChains[it] }
            ?: validChains.values.firstOrNull()
        val referenceChainSummary = referenceSignal?.optionChainSummary
            ?: referenceChainRec?.let { analyzeOptionChain(it.payload, it.status) }
        val refQuoteStatus = referenceSignal?.dataQualityStatus
            ?: validQuotes.firstOrNull()?.status
            ?: DataQualityStatus.UNAVAILABLE
        val indicatorMatrix = buildIndicatorAvailabilityMatrix(
            snapshot = referenceSignal?.indicatorSnapshot,
            quoteStatus = refQuoteStatus,
            optionSummary = referenceChainSummary,
            isLiveFeedConnected = isLiveFeedConnected
        )

        val dataFields = buildMarketDataAvailability(
            validQuotes = validQuotes,
            validChains = validChains,
            isLiveFeedConnected = isLiveFeedConnected
        )

        return AutomaticMarketAnalysisReport(
            operatingModeLabel = operatingModeLabel,
            activeTimeframe = activeTimeframe,
            autoRefreshIntervalMinutes = DEFAULT_AUTO_REFRESH_INTERVAL_MINUTES,
            evaluatedAtIst = nowIst,
            evaluatedInstrumentsCount = signals.size,
            verifiedInstrumentsCount = validQuotes.size,
            buyCount = buyCount,
            sellCount = sellCount,
            waitCount = waitCount,
            bestOpportunity = bestOpportunity,
            coverage = coverage,
            indicatorAvailability = indicatorMatrix,
            marketDataAvailability = dataFields
        )
    }

    private fun buildIndicatorAvailabilityMatrix(
        snapshot: StrictIndicatorSnapshot?,
        quoteStatus: DataQualityStatus,
        optionSummary: OptionChainAnalysisSummary?,
        isLiveFeedConnected: Boolean
    ): List<IndicatorAvailabilityItem> {
        val quoteAvail = toAvailabilityStatus(quoteStatus)
        val optAvail = optionSummary?.let { toAvailabilityStatus(it.dataQualityStatus) }
            ?: FieldAvailabilityStatus.UNAVAILABLE
        val missingOhlcHint = if (isLiveFeedConnected) {
            "Requires sufficient verified candles"
        } else {
            "Import OHLCV CSV (35+ bars) in Data & CSV"
        }
        val missingChainHint = if (isLiveFeedConnected) {
            "Option chain feed unavailable for instrument"
        } else {
            "Import Option Chain CSV in Data & CSV"
        }

        val ema9 = snapshot?.ema9
        val ema21 = snapshot?.ema21
        val stBull = snapshot?.supertrendBullish
        val trendAvailable = ema9 != null && ema21 != null && stBull != null
        val trendValue = if (ema9 != null && ema21 != null && stBull != null) {
            val dir = if (ema9 > ema21 && stBull) {
                "BULLISH"
            } else if (ema9 < ema21 && !stBull) {
                "BEARISH"
            } else "MIXED"
            val adxPart = snapshot.adx14?.let { " • ADX ${fmt(it)}" } ?: ""
            "$dir$adxPart"
        } else "UNAVAILABLE"

        val emaAvailable = ema9 != null && ema21 != null
        val emaValue = if (ema9 != null && ema21 != null) {
            buildString {
                append("9: ${fmt(ema9)} | 21: ${fmt(ema21)}")
                snapshot.ema50?.let { append(" | 50: ${fmt(it)}") }
            }
        } else "UNAVAILABLE"

        return listOf(
            IndicatorAvailabilityItem(
                name = "Trend Detection",
                category = "OHLCV",
                availability = if (trendAvailable) quoteAvail else FieldAvailabilityStatus.UNAVAILABLE,
                valueSummary = trendValue,
                detailNote = if (trendAvailable) "EMA 9/21 + Supertrend + ADX" else missingOhlcHint
            ),
            IndicatorAvailabilityItem(
                name = "RSI (14)",
                category = "OHLCV",
                availability = if (snapshot?.rsi14 != null) quoteAvail else FieldAvailabilityStatus.UNAVAILABLE,
                valueSummary = snapshot?.rsi14?.let { fmt(it) } ?: "UNAVAILABLE",
                detailNote = if (snapshot?.rsi14 != null) "Wilder 14-period RSI" else "Needs 15+ verified candles"
            ),
            IndicatorAvailabilityItem(
                name = "MACD (12,26,9)",
                category = "OHLCV",
                availability = if (snapshot?.macdHistogram != null) quoteAvail else FieldAvailabilityStatus.UNAVAILABLE,
                valueSummary = snapshot?.macdHistogram?.let {
                    "Line ${fmt(snapshot.macdLine ?: 0.0)} | Hist ${fmt(it)}"
                } ?: "UNAVAILABLE",
                detailNote = if (snapshot?.macdHistogram != null) "Deterministic EMA 12/26/9" else "Needs 35+ verified candles"
            ),
            IndicatorAvailabilityItem(
                name = "VWAP (Intraday)",
                category = "OHLCV",
                availability = if (snapshot?.intradayVwap != null) quoteAvail else FieldAvailabilityStatus.UNAVAILABLE,
                valueSummary = snapshot?.intradayVwap?.let { "₹${fmt(it)}" } ?: "UNAVAILABLE",
                detailNote = if (snapshot?.intradayVwap != null) "Intraday volume-weighted price" else "Requires intraday candles + positive volume"
            ),
            IndicatorAvailabilityItem(
                name = "EMA (9/21/50/200)",
                category = "OHLCV",
                availability = if (emaAvailable) quoteAvail else FieldAvailabilityStatus.UNAVAILABLE,
                valueSummary = emaValue,
                detailNote = if (emaAvailable) "Multi-horizon moving averages" else "Needs 21+ verified candles"
            ),
            IndicatorAvailabilityItem(
                name = "Volume & RVOL",
                category = "OHLCV",
                availability = if (snapshot?.relativeVolume != null) quoteAvail else FieldAvailabilityStatus.UNAVAILABLE,
                valueSummary = snapshot?.relativeVolume?.let {
                    "RVOL ${fmt(it)}x${if (snapshot.volumeBreakout == true) " (Breakout)" else ""}"
                } ?: "UNAVAILABLE",
                detailNote = if (snapshot?.relativeVolume != null) "20-bar volume MA ratio" else "Requires 20+ candles with volume > 0"
            ),
            IndicatorAvailabilityItem(
                name = "Open Interest (OI)",
                category = "OPTIONS",
                availability = if (optionSummary?.totalCallOi != null || optionSummary?.totalPutOi != null) optAvail else FieldAvailabilityStatus.UNAVAILABLE,
                valueSummary = if (optionSummary?.totalCallOi != null || optionSummary?.totalPutOi != null) {
                    "CE ${formatCompactOi(optionSummary.totalCallOi)} | PE ${formatCompactOi(optionSummary.totalPutOi)}"
                } else "UNAVAILABLE",
                detailNote = if (optionSummary?.totalCallOi != null) optionSummary.oiBiasLabel else missingChainHint
            ),
            IndicatorAvailabilityItem(
                name = "Change in OI",
                category = "OPTIONS",
                availability = if (optionSummary?.netCallChangeOi != null || optionSummary?.netPutChangeOi != null) optAvail else FieldAvailabilityStatus.UNAVAILABLE,
                valueSummary = if (optionSummary?.netCallChangeOi != null || optionSummary?.netPutChangeOi != null) {
                    "CE ${formatSignedCompactOi(optionSummary.netCallChangeOi)} | PE ${formatSignedCompactOi(optionSummary.netPutChangeOi)}"
                } else "UNAVAILABLE",
                detailNote = if (optionSummary?.netCallChangeOi != null) "Net strike OI delta" else missingChainHint
            ),
            IndicatorAvailabilityItem(
                name = "Implied Volatility (IV)",
                category = "OPTIONS",
                availability = if (optionSummary?.atmCallIv != null || optionSummary?.atmPutIv != null) optAvail else FieldAvailabilityStatus.UNAVAILABLE,
                valueSummary = if (optionSummary?.atmCallIv != null || optionSummary?.atmPutIv != null) {
                    "ATM CE ${optionSummary.atmCallIv?.let { "${fmt(it)}%" } ?: "N/A"} | PE ${optionSummary.atmPutIv?.let { "${fmt(it)}%" } ?: "N/A"}"
                } else "UNAVAILABLE",
                detailNote = if (optionSummary?.atmCallIv != null) "Verified ATM strike IV" else missingChainHint
            ),
            IndicatorAvailabilityItem(
                name = "Option Chain Analysis",
                category = "OPTIONS",
                availability = if (optionSummary != null) optAvail else FieldAvailabilityStatus.UNAVAILABLE,
                valueSummary = optionSummary?.let {
                    "PCR ${it.pcr?.let { p -> fmt(p) } ?: "N/A"} | MaxPain ${it.maxPainStrike?.toInt() ?: "N/A"}"
                } ?: "UNAVAILABLE",
                detailNote = optionSummary?.let { "${it.underlyingSymbol} (${it.strikesCount} strikes, ${it.expiryDateIst})" } ?: missingChainHint
            )
        )
    }

    private fun buildMarketDataAvailability(
        validQuotes: List<ValidatedMarketRecord<MarketQuote>>,
        validChains: Map<String, ValidatedMarketRecord<OptionChainSnapshot>>,
        isLiveFeedConnected: Boolean
    ): List<DataFieldAvailability> {
        val quoteStatus = validQuotes.firstOrNull()?.status ?: DataQualityStatus.UNAVAILABLE
        val chainStatus = validChains.values.firstOrNull()?.status ?: DataQualityStatus.UNAVAILABLE
        val hasVolume = validQuotes.any { q -> q.payload?.candles?.any { it.volume > 0L } == true }
        val hasOi = validChains.values.any { c -> c.payload?.strikes?.any { it.callOi != null || it.putOi != null } == true }
        val hasChgOi = validChains.values.any { c -> c.payload?.strikes?.any { it.callChangeOi != null || it.putChangeOi != null } == true }
        val hasIv = validChains.values.any { c -> c.payload?.strikes?.any { it.callIv != null || it.putIv != null } == true }

        return listOf(
            DataFieldAvailability(
                fieldName = "Real-Time Exchange Feed (NSE/BSE)",
                availability = if (isLiveFeedConnected) FieldAvailabilityStatus.LIVE_VERIFIED else FieldAvailabilityStatus.UNAVAILABLE,
                sourceDetail = if (isLiveFeedConnected) "Authorized real-time feed connected" else "LIVE DATA NOT CONNECTED (FREE_MODE active)"
            ),
            DataFieldAvailability(
                fieldName = "OHLCV Candles (NIFTY / BANKNIFTY / NSE Stocks)",
                availability = if (validQuotes.isNotEmpty()) toAvailabilityStatus(quoteStatus) else FieldAvailabilityStatus.UNAVAILABLE,
                sourceDetail = if (validQuotes.isNotEmpty()) "${validQuotes.size} validated dataset(s) loaded" else "Awaiting user OHLCV CSV or Manual Snapshot"
            ),
            DataFieldAvailability(
                fieldName = "Traded Volume",
                availability = if (hasVolume) toAvailabilityStatus(quoteStatus) else FieldAvailabilityStatus.UNAVAILABLE,
                sourceDetail = if (hasVolume) "Verified positive candle volume present" else "No verified volume bars loaded"
            ),
            DataFieldAvailability(
                fieldName = "Option Chain CE/PE Contracts",
                availability = if (validChains.isNotEmpty()) toAvailabilityStatus(chainStatus) else FieldAvailabilityStatus.UNAVAILABLE,
                sourceDetail = if (validChains.isNotEmpty()) "${validChains.size} validated chain(s) loaded" else "Awaiting user Option Chain CSV"
            ),
            DataFieldAvailability(
                fieldName = "Open Interest & Change in OI",
                availability = if (hasOi || hasChgOi) toAvailabilityStatus(chainStatus) else FieldAvailabilityStatus.UNAVAILABLE,
                sourceDetail = if (hasOi || hasChgOi) "Verified OI / Change in OI columns loaded" else "Requires Option Chain CSV or authorized F&O feed"
            ),
            DataFieldAvailability(
                fieldName = "Implied Volatility (IV)",
                availability = if (hasIv) toAvailabilityStatus(chainStatus) else FieldAvailabilityStatus.UNAVAILABLE,
                sourceDetail = if (hasIv) "Verified CE/PE IV columns loaded" else "Requires Option Chain CSV or authorized F&O feed"
            )
        )
    }

    private fun toAvailabilityStatus(status: DataQualityStatus): FieldAvailabilityStatus = when (status) {
        DataQualityStatus.REAL_TIME_VERIFIED -> FieldAvailabilityStatus.LIVE_VERIFIED
        DataQualityStatus.DELAYED -> FieldAvailabilityStatus.DELAYED
        DataQualityStatus.MANUAL_INPUT, DataQualityStatus.HISTORICAL -> FieldAvailabilityStatus.IMPORTED_VERIFIED
        DataQualityStatus.STALE, DataQualityStatus.UNAVAILABLE, DataQualityStatus.INVALID -> FieldAvailabilityStatus.UNAVAILABLE
    }

    private fun freshnessPriority(status: DataQualityStatus): Int = when (status) {
        DataQualityStatus.REAL_TIME_VERIFIED -> 4
        DataQualityStatus.MANUAL_INPUT -> 3
        DataQualityStatus.HISTORICAL -> 2
        DataQualityStatus.DELAYED -> 1
        else -> 0
    }

    private fun formatCompactOi(value: Long?): String {
        if (value == null) return "N/A"
        return when {
            abs(value) >= 1_000_000L -> String.format(Locale.US, "%.2fM", value / 1_000_000.0)
            abs(value) >= 1_000L -> String.format(Locale.US, "%.1fK", value / 1_000.0)
            else -> value.toString()
        }
    }

    private fun formatSignedCompactOi(value: Long?): String {
        if (value == null) return "N/A"
        val prefix = if (value > 0L) "+" else ""
        return "$prefix${formatCompactOi(value)}"
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
