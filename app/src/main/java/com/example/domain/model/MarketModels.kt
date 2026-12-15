package com.example.domain.model

enum class Exchange(val label: String) {
    NSE("NSE"),
    BSE("BSE")
}

enum class MarketSegment(
    val displayName: String,
    val isIntradayOnly: Boolean,
    val supportsOptions: Boolean = false,
    val supportsFutures: Boolean = false
) {
    EQUITY_DELIVERY("Equity Delivery", false),
    EQUITY_INTRADAY("Equity Intraday", true),
    STOCK_FUTURES("Stock Futures", false, supportsFutures = true),
    STOCK_OPTIONS("Stock Options", false, supportsOptions = true),
    INDEX_FUTURES("Index Futures", false, supportsFutures = true),
    INDEX_OPTIONS("Index Options", false, supportsOptions = true),
    CURRENCY_DERIVATIVES("Currency Derivatives", false, supportsOptions = true, supportsFutures = true),
    COMMODITY_DERIVATIVES("Commodity Derivatives", false, supportsOptions = true, supportsFutures = true)
}

enum class SegmentAvailabilityStatus(val label: String) {
    LIVE_LICENSED("Live Licensed"),
    DELAYED_PUBLIC("Delayed Public Feed"),
    PENDING_LICENSED_FEED("Requires Licensed F&O Feed")
}

enum class Timeframe(
    val label: String,
    val apiInterval: String,
    val apiRange: String,
    val isIntraday: Boolean,
    val expiryMinutes: Long
) {
    M1("1m", "1m", "1d", true, 30L),
    M3("3m", "5m", "1d", true, 45L),
    M5("5m", "5m", "5d", true, 60L),
    M15("15m", "15m", "5d", true, 120L),
    M30("30m", "30m", "1mo", true, 180L),
    H1("1h", "60m", "1mo", true, 300L),
    H4("4h", "60m", "3mo", true, 720L),
    DAILY("1D", "1d", "1y", false, 1440L * 5),
    WEEKLY("1W", "1wk", "2y", false, 1440L * 14)
}

enum class DataFreshness(val label: String, val badgeText: String) {
    REAL_TIME("Real-Time (Licensed)", "LIVE"),
    DELAYED("Delayed Public Feed", "DELAYED"),
    HISTORICAL_EOD("End-of-Day / Historical", "EOD"),
    UNAVAILABLE("Market Data Unavailable", "OFFLINE")
}

enum class MarketStatus(val label: String) {
    PRE_OPEN("PRE-OPEN"),
    MARKET_OPEN("MARKET OPEN"),
    MARKET_CLOSING("MARKET CLOSING"),
    MARKET_CLOSED("MARKET CLOSED"),
    HOLIDAY("HOLIDAY"),
    SPECIAL_SESSION("SPECIAL SESSION")
}

enum class SignalType(val label: String) {
    STRONG_BUY("STRONG BUY"),
    BUY("BUY"),
    HOLD("HOLD"),
    SELL("SELL"),
    STRONG_SELL("STRONG SELL")
}

enum class OptionContractType(val label: String) {
    NONE(""),
    CE("CE"),
    PE("PE")
}

enum class StrikeMoneyness(val label: String) {
    ATM("ATM"),
    ITM("ITM"),
    OTM("OTM")
}

enum class SignalKind(val label: String) {
    NEW_ENTRY("NEW ENTRY SIGNAL"),
    EXIT_ALERT("EXIT ALERT ONLY")
}

enum class SignalStatus(val label: String) {
    ACTIVE("Active"),
    TARGET_1_HIT("Target 1 Hit"),
    TARGET_2_HIT("Target 2 Hit"),
    TARGET_3_HIT("Target 3 Hit"),
    TARGET_ACHIEVED("Target Achieved"),
    STOP_LOSS_HIT("Stop-Loss Hit"),
    EXIT_ALERT("Exit Alert Triggered"),
    EXPIRED("Expired"),
    INVALIDATED("Invalidated"),
    CANCELLED("Cancelled");

    fun isTerminal(): Boolean = this in setOf(
        TARGET_3_HIT, TARGET_ACHIEVED, STOP_LOSS_HIT, EXIT_ALERT, EXPIRED, INVALIDATED, CANCELLED
    )

    fun isSuccessOutcome(): Boolean = this in setOf(
        TARGET_1_HIT, TARGET_2_HIT, TARGET_3_HIT, TARGET_ACHIEVED
    )
}

enum class TrackingMode(val label: String) {
    LIVE_SIGNAL("Actual Live Signal"),
    PAPER_TRACKED("Paper-Tracked"),
    BACKTESTED("Backtested")
}

enum class MarketCapCategory(val label: String) {
    INDEX("Index"),
    LARGE_CAP("Large Cap"),
    MID_CAP("Mid Cap"),
    SMALL_CAP("Small Cap"),
    DERIVATIVE("Derivative")
}

data class Instrument(
    val symbol: String,
    val name: String,
    val exchange: Exchange,
    val segment: MarketSegment,
    val sector: String,
    val marketCap: MarketCapCategory,
    val feedTicker: String,
    val isIndex: Boolean = false,
    val isFnoEligible: Boolean = false,
    val indexGroup: String = "NSE500"
)

data class OhlcCandle(
    val timestampEpochSec: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Long
)

data class MarketQuote(
    val instrument: Instrument,
    val lastPrice: Double?,
    val open: Double?,
    val high: Double?,
    val low: Double?,
    val previousClose: Double?,
    val volume: Long?,
    val changePercent: Double?,
    val exchangeTimestampEpochSec: Long?,
    val exchangeTimestampIst: String,
    val fetchedAtIst: String,
    val freshness: DataFreshness,
    val sourceLabel: String,
    val candles: List<OhlcCandle> = emptyList(),
    val errorMessage: String? = null,
    val averageTradedPrice: Double? = null,
    val buyQuantity: Long? = null,
    val sellQuantity: Long? = null,
    val openInterest: Long? = null,
    val bestBidPrice: Double? = null,
    val bestBidQty: Long? = null,
    val bestAskPrice: Double? = null,
    val bestAskQty: Long? = null,
    val localReceiptEpochMs: Long? = null
)

data class TechnicalIndicators(
    val rsi14: Double,
    val macdLine: Double,
    val macdSignal: Double,
    val macdHistogram: Double,
    val ema9: Double,
    val ema20: Double,
    val ema50: Double,
    val ema200: Double,
    val sma20: Double,
    val sma50: Double,
    val vwap: Double,
    val supertrendValue: Double,
    val supertrendBullish: Boolean,
    val bollingerUpper: Double,
    val bollingerMiddle: Double,
    val bollingerLower: Double,
    val atr14: Double,
    val adx14: Double,
    val plusDi: Double,
    val minusDi: Double,
    val support1: Double,
    val support2: Double,
    val resistance1: Double,
    val resistance2: Double,
    val pivot: Double,
    val fib382: Double,
    val fib500: Double,
    val fib618: Double,
    val volumeRatio: Double,
    val candlestickPatterns: List<String>,
    val trendSummary: String
)

data class TradingSignal(
    val id: String,
    val instrument: Instrument,
    val signalType: SignalType,
    val signalKind: SignalKind = SignalKind.NEW_ENTRY,
    val optionType: OptionContractType = OptionContractType.NONE,
    val strikePrice: Double? = null,
    val expiryDateIst: String? = null,
    val moneyness: StrikeMoneyness? = null,
    val tradingSymbol: String = instrument.symbol,
    val entryLow: Double,
    val entryHigh: Double,
    val stopLoss: Double,
    val target1: Double,
    val target2: Double,
    val target3: Double,
    val riskReward: Double,
    val confidenceScore: Int,
    val timeframe: Timeframe,
    val generatedAtIst: String,
    val expiresAtIst: String,
    val marketDataTimestampIst: String,
    val freshness: DataFreshness,
    val indicators: TechnicalIndicators,
    val technicalExplanation: String,
    val aiInterpretation: String? = null,
    val riskDisclosure: String,
    val status: SignalStatus = SignalStatus.ACTIVE,
    val trackingMode: TrackingMode = TrackingMode.PAPER_TRACKED,
    val isDemoPreview: Boolean = false
) {
    fun actionHeadline(): String {
        return when {
            signalKind == SignalKind.EXIT_ALERT -> "EXIT ALERT: ${instrument.symbol}"
            optionType != OptionContractType.NONE ->
                "BUY ${instrument.symbol} ${strikePrice?.toInt() ?: ""} ${optionType.label}".trim()
            else -> "${signalType.label} ${instrument.symbol}"
        }
    }
}

enum class ScannerPreset(val label: String) {
    ALL("All"),
    STRONG_BUY("Strong BUY"),
    STRONG_SELL("Strong SELL"),
    BREAKOUT("Breakout"),
    BREAKDOWN("Breakdown"),
    HIGH_VOLUME("High Volume"),
    MOMENTUM("Momentum"),
    RSI_OVERSOLD("RSI Oversold"),
    RSI_OVERBOUGHT("RSI Overbought"),
    SUPERTREND_BUY("Supertrend BUY"),
    SUPERTREND_SELL("Supertrend SELL"),
    EMA_CROSSOVER("EMA Crossover"),
    VWAP_BREAKOUT("VWAP Breakout"),
    UNUSUAL_VOLUME("Unusual Volume"),
    TREND_REVERSAL("Trend Reversal"),
    INDEX_OPTIONS_CE("Index Options CE"),
    INDEX_OPTIONS_PE("Index Options PE")
}

data class ScannerResult(
    val quote: MarketQuote,
    val indicators: TechnicalIndicators?,
    val signal: TradingSignal?,
    val matchedTags: List<ScannerPreset>
)

enum class BuildupType(val label: String) {
    LONG_BUILDUP("Long Buildup"),
    SHORT_BUILDUP("Short Buildup"),
    SHORT_COVERING("Short Covering"),
    LONG_UNWINDING("Long Unwinding"),
    NEUTRAL("Neutral")
}

enum class GreeksSource(val label: String) {
    PROVIDER_SUPPLIED("Provider Greeks"),
    CALCULATED_ESTIMATE("Calculated Estimate"),
    UNAVAILABLE("Unavailable")
}

data class OptionChainStrike(
    val strikePrice: Double,
    val callLtp: Double?,
    val callOi: Long?,
    val callChangeOi: Long?,
    val callVolume: Long?,
    val callIv: Double?,
    val callBid: Double?,
    val callAsk: Double?,
    val putLtp: Double?,
    val putOi: Long?,
    val putChangeOi: Long?,
    val putVolume: Long?,
    val putIv: Double?,
    val putBid: Double?,
    val putAsk: Double?,
    val callDelta: Double? = null,
    val callGamma: Double? = null,
    val callTheta: Double? = null,
    val callVega: Double? = null,
    val putDelta: Double? = null,
    val putGamma: Double? = null,
    val putTheta: Double? = null,
    val putVega: Double? = null,
    val callBidQty: Long? = null,
    val callAskQty: Long? = null,
    val putBidQty: Long? = null,
    val putAskQty: Long? = null,
    val callRho: Double? = null,
    val putRho: Double? = null,
    val greeksSource: GreeksSource = GreeksSource.UNAVAILABLE
)

data class OptionChainSnapshot(
    val underlyingSymbol: String,
    val spotPrice: Double?,
    val expiryDateIst: String,
    val pcr: Double?,
    val maxPainStrike: Double?,
    val indiaVix: Double?,
    val buildupSummary: BuildupType,
    val strikes: List<OptionChainStrike>,
    val freshness: DataFreshness,
    val timestampIst: String,
    val statusMessage: String,
    val exchangeTimestampEpochSec: Long? = null,
    val contractLotSize: Int? = null,
    val tickSize: Double? = null,
    val activeContractsCount: Int = strikes.size * 2,
    val availableExpiries: List<String> = emptyList(),
    val greeksSource: GreeksSource = GreeksSource.UNAVAILABLE
)

data class FuturesContract(
    val symbol: String,
    val expiryIst: String,
    val contractPrice: Double?,
    val spotPrice: Double?,
    val basis: Double?,
    val openInterest: Long?,
    val volume: Long?,
    val buildup: BuildupType,
    val freshness: DataFreshness,
    val timestampIst: String,
    val statusMessage: String,
    val changeInOi: Long? = null,
    val exchangeTimestampEpochSec: Long? = null,
    val contractLotSize: Int? = null,
    val bidPrice: Double? = null,
    val askPrice: Double? = null,
    val bidQty: Long? = null,
    val askQty: Long? = null
)

data class IndexOptionEvaluation(
    val indexSymbol: String,
    val spotPrice: Double?,
    val recommendedOptionType: OptionContractType,
    val suggestedMoneyness: StrikeMoneyness,
    val suggestedStrike: Double?,
    val expiryDateIst: String,
    val confidenceScore: Int,
    val validatedSignal: TradingSignal?,
    val spotBiasSummary: String,
    val rejectionOrDemoReason: String?,
    val isLiveContractValidated: Boolean,
    val selectedVolume: Long? = null,
    val selectedOi: Long? = null,
    val selectedChangeInOi: Long? = null,
    val selectedIv: Double? = null,
    val selectedPcr: Double? = null,
    val selectedSpreadPct: Double? = null,
    val supportLevel: Double? = null,
    val resistanceLevel: Double? = null,
    val contractScore: Double = 0.0,
    val detectedErrors: List<DetectedSignalError> = emptyList()
)

data class ProviderTelemetry(
    val providerMode: String,
    val endpointConfigured: Boolean,
    val totalRequests: Int,
    val failedRequests: Int,
    val lastLatencyMs: Long,
    val rateLimitRemaining: String,
    val lastUpdatedIst: String,
    val connectionStatus: String,
    val lastError: String?,
    val lastDiagnosticIst: String = "Not checked yet",
    val providerReachable: Boolean? = null,
    val websocketAvailable: Boolean = false,
    val webSocketState: String = "DISABLED",
    val transportModeLabel: String = "FREE MODE — TradingView Widgets + Manual/CSV",
    val ticksReceivedCount: Long = 0L,
    val duplicateTicksBlockedCount: Long = 0L,
    val staleTicksBlockedCount: Long = 0L,
    val missingTickAlertsCount: Long = 0L,
    val lastTickIst: String = "Free Mode (Manual/CSV/Widgets)",
    val subscriptionPermissionsStatus: String = "Free Mode (No Broker API Required)",
    val lastExchangeTimestampEpochSec: Long? = null,
    val tokenValidityStatus: String = "Not Required",
    val restApiHealth: String = "FREE MODE READY",
    val webSocketHealth: String = "DISABLED",
    val lastUpdateAgeSec: Long? = null,
    val reconnectionHistory: List<String> = emptyList()
)

enum class AutomaticScanStatus(val label: String) {
    SIGNAL_READY("VALIDATED OPPORTUNITY"),
    NO_TRADE("NO TRADE"),
    AUTO_PAUSED_DATA_RISK("AUTO-PAUSED (DATA / RISK GATE)"),
    PAUSED_BY_ADMIN("PAUSED BY ADMIN"),
    LEGAL_GATE_PENDING("LEGAL COMPLIANCE GATE PENDING")
}

data class AutomaticScanOutcome(
    val status: AutomaticScanStatus,
    val bestOpportunity: TradingSignal?,
    val candidateSignals: List<TradingSignal>,
    val noTradeReason: String?,
    val isAutoPausedByProtection: Boolean,
    val isLegalGatePending: Boolean
)

enum class DashboardOptionStatus(val label: String) {
    SCANNING("SCANNING"),
    VALIDATING("VALIDATING"),
    SIGNAL_READY("SIGNAL READY"),
    NO_TRADE("NO TRADE"),
    DATA_ERROR("DATA ERROR"),
    RISK_REJECTED("RISK REJECTED"),
    MARKET_CLOSED("MARKET CLOSED")
}

enum class ValidationErrorCode(val code: String, val title: String) {
    MISSING_DATA("MISSING_DATA", "Missing Market / Spot Data"),
    STALE_OPTION_CHAIN("STALE_OPTION_CHAIN", "Stale or Missing Option Chain"),
    INCORRECT_STRIKE("INCORRECT_STRIKE", "Incorrect Strike Step or Distance"),
    INCORRECT_EXPIRY("INCORRECT_EXPIRY", "Incorrect / Unaligned Expiry"),
    WRONG_CE_PE_DIRECTION("WRONG_CE_PE_DIRECTION", "Wrong CE/PE vs Spot Trend"),
    INVALID_ENTRY_PRICE("INVALID_ENTRY_PRICE", "Invalid Entry Range"),
    INCORRECT_STOP_LOSS("INCORRECT_STOP_LOSS", "Incorrect Stop-Loss Placement"),
    UNREALISTIC_TARGETS("UNREALISTIC_TARGETS", "Unrealistic Target Projection"),
    POOR_RISK_REWARD("POOR_RISK_REWARD", "Poor Risk/Reward Ratio"),
    LOW_LIQUIDITY("LOW_LIQUIDITY", "Low Volume or Open Interest"),
    EXCESSIVE_BID_ASK_SPREAD("EXCESSIVE_BID_ASK_SPREAD", "Excessive Bid/Ask Spread"),
    CONFLICTING_INDICATORS("CONFLICTING_INDICATORS", "Conflicting Technical Indicators"),
    DUPLICATE_SIGNAL("DUPLICATE_SIGNAL", "Duplicate Active Signal Blocked"),
    EXPIRED_CONTRACT("EXPIRED_CONTRACT", "Expired Contract / Timestamp"),
    EXCHANGE_HOLIDAY_OR_CLOSED("EXCHANGE_HOLIDAY_OR_CLOSED", "Exchange Closed / Holiday"),
    INCORRECT_IST_TIMESTAMP("INCORRECT_IST_TIMESTAMP", "Invalid or Future IST Timestamp"),
    HIGH_VOLATILITY("HIGH_VOLATILITY", "Excessive Volatility / VIX Spike"),
    POOR_ENTRY_QUALITY("POOR_ENTRY_QUALITY", "Poor Entry Extension vs VWAP/EMA"),
    EVENT_SHIELD_PAUSED("EVENT_SHIELD_PAUSED", "News & Event Shield Risk Pause"),
    DAILY_RISK_CAP_REACHED("DAILY_RISK_CAP_REACHED", "Daily Cumulative Risk Cap Reached"),
    MTF_CONFLICT("MTF_CONFLICT", "Multi-Timeframe Trend Conflict")
}

data class DetectedSignalError(
    val symbol: String,
    val code: ValidationErrorCode,
    val severity: String,
    val message: String,
    val timestampIst: String
)

data class GuardianAuditReport(
    val passed: Boolean,
    val checksPassedCount: Int,
    val checksTotalCount: Int,
    val summary: String,
    val detectedErrors: List<DetectedSignalError>
)

data class NextBestOptionInsight(
    val status: DashboardOptionStatus,
    val indexName: String,
    val optionType: OptionContractType,
    val strikePrice: Double?,
    val expiryDateIst: String,
    val entryLow: Double?,
    val entryHigh: Double?,
    val stopLoss: Double?,
    val target1: Double?,
    val target2: Double?,
    val target3: Double?,
    val riskReward: Double?,
    val confidenceScore: Int,
    val validityIst: String,
    val creationTimeIst: String,
    val marketDataTimestampIst: String,
    val statusReason: String,
    val validatedSignal: TradingSignal?,
    val selectedEvaluation: IndexOptionEvaluation?
)

enum class NewsEventRiskLevel(val label: String) {
    NORMAL("NORMAL — NO MAJOR EVENT BLOCK"),
    ELEVATED("ELEVATED — TIGHTENED FILTERS"),
    HIGH_PAUSE("HIGH EVENT RISK — NEW SIGNALS PAUSED")
}

data class NewsEventItem(
    val id: String,
    val title: String,
    val source: String,
    val category: String,
    val severity: NewsEventRiskLevel,
    val timestampIst: String,
    val summary: String,
    val isLiveFeedVerified: Boolean
)

data class EventShieldStatus(
    val riskLevel: NewsEventRiskLevel,
    val isPausedForNewSignals: Boolean,
    val summary: String,
    val feedStatusLabel: String,
    val activeEvents: List<NewsEventItem>,
    val evaluatedAtIst: String
)

data class DailyRiskStatus(
    val userCapitalInr: Double,
    val maxRiskPerSignalPct: Double,
    val maxDailyRiskPct: Double,
    val maxRiskPerSignalInr: Double,
    val maxDailyRiskInr: Double,
    val usedDailyRiskPct: Double,
    val usedDailyRiskInr: Double,
    val remainingDailyRiskPct: Double,
    val signalsTakenTodayCount: Int,
    val stopLossHitsTodayCount: Int,
    val isDailyCapReached: Boolean,
    val safeguardNotice: String
)

enum class ExplanationLayer(val label: String) {
    VERIFIED_DATA("Verified Market Data"),
    MATHEMATICS("Mathematical Calculation"),
    AI_INTERPRETATION("AI Interpretation")
}

data class ExplanationPoint(
    val number: Int,
    val title: String,
    val layer: ExplanationLayer,
    val detail: String
)

data class TwelvePointOptionExplanation(
    val contractTitle: String,
    val dataStatusBanner: String,
    val points: List<ExplanationPoint>,
    val generatedAtIst: String
)


