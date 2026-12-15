package com.example.domain.model

import com.example.data.market.InstrumentMasterBreakdown

enum class TradeActionType(val label: String, val isLongDirection: Boolean, val isIntradayShortOnly: Boolean = false) {
    BUY_CE("BUY CE", true),
    BUY_PE("BUY PE", true),
    SELL_CE("SELL CE", false),
    SELL_PE("SELL PE", false),
    BUY_FUTURES("BUY FUTURES", true),
    SELL_FUTURES("SELL FUTURES", false),
    BUY_EQUITY("BUY EQUITY", true),
    SELL_EQUITY("SELL EQUITY (INTRADAY SHORT ONLY)", false, isIntradayShortOnly = true),
    NO_TRADE("NO TRADE – WAIT FOR CONFIRMATION", true)
}

enum class MarketRegimeType(val label: String, val description: String) {
    STRONG_UPTREND("STRONG UPTREND", "Directional bullish trend with EMA/ADX/structure alignment"),
    STRONG_DOWNTREND("STRONG DOWNTREND", "Directional bearish trend with lower-high structure"),
    SIDEWAYS_CHOP("SIDEWAYS / CHOP", "Low ADX or overlapping candles; directional options/breakouts penalized"),
    BREAKOUT_EXPANSION("BREAKOUT EXPANSION", "Range expansion with volume confirmation above resistance or below support"),
    REVERSAL_ZONE("REVERSAL ZONE", "Exhaustion or sweep near key S/R with momentum shift"),
    HIGH_VOLATILITY_INSTABILITY("HIGH VOLATILITY / INSTABILITY", "ATR/VIX spike requiring tightened sizing or pause"),
    LOW_LIQUIDITY_SESSION("LOW LIQUIDITY SESSION", "Thin volume or wide spreads unsuitable for strict entries"),
    EVENT_RISK_PAUSE("EVENT RISK PAUSE", "Macro/RBI/Budget/corporate event shield active"),
    DATA_UNAVAILABLE("DATA UNAVAILABLE", "Insufficient verified market feed candles or stale timestamps")
}

enum class SignalConfirmationStage(val label: String) {
    WAIT("WAIT"),
    SETUP_DETECTED("SETUP DETECTED"),
    ENTER_WINDOW("ENTER WINDOW"),
    REJECT("REJECT"),
    EXPIRED("EXPIRED"),
    NO_TRADE("NO TRADE – WAIT FOR CONFIRMATION"),
    DATA_UNAVAILABLE("DATA UNAVAILABLE"),
    WAIT_EVENT_RISK("WAIT — EVENT RISK"),
    MISSED_ENTRY("MISSED ENTRY")
}

enum class FeedConnectionStatus(val label: String) {
    LIVE("LIVE CONNECTED"),
    CONNECTING("CONNECTING"),
    RECONNECTING("RECONNECTING"),
    DELAYED("DELAYED"),
    OFFLINE("OFFLINE"),
    STALE_OPTION_CHAIN("STALE DATA"),
    FEED_DISCONNECTED("LIVE DATA NOT CONNECTED"),
    DATA_PROVIDER_NOT_CONFIGURED("LIVE DATA NOT CONNECTED"),
    AUTHENTICATION_FAILED("AUTH FAILED"),
    TOKEN_EXPIRED("TOKEN EXPIRED"),
    MARKET_CLOSED("MARKET CLOSED")
}

/**
 * Operating mode for SIGNALORA AI:
 * FREE FIRST (default, zero mandatory broker API setup) -> FUTURE PAID REAL-TIME DATA (Owner-verified credentials only).
 */
enum class SignaloraOperatingMode(val label: String, val description: String) {
    FREE_MODE(
        label = "FREE MODE",
        description = "Official TradingView widgets (visualization only), Manual Market Snapshot, OHLCV CSV, Option Chain CSV, and Historical 5-Minute Backtesting."
    ),
    FUTURE_REAL_TIME_MODE(
        label = "FUTURE REAL-TIME MODE",
        description = "Optional future authorized NSE/BSE real-time market-data adapter (standby until configured by Owner)."
    )
}

/**
 * Centralized 7-state Data Quality & Freshness classification.
 * Every market record tracks source, exchange, instrumentId, timestamps in Asia/Kolkata, data age, and validation status.
 * STALE, INVALID, and UNAVAILABLE strictly block BUY/SELL signal generation and force WAIT with exact reason.
 */
enum class DataQualityStatus(
    val label: String,
    val allowsLiveTradingSignal: Boolean,
    val allowsHistoricalOrManualAnalysis: Boolean
) {
    REAL_TIME_VERIFIED("REAL_TIME_VERIFIED", allowsLiveTradingSignal = true, allowsHistoricalOrManualAnalysis = true),
    DELAYED("DELAYED", allowsLiveTradingSignal = false, allowsHistoricalOrManualAnalysis = true),
    MANUAL_INPUT("MANUAL_INPUT", allowsLiveTradingSignal = false, allowsHistoricalOrManualAnalysis = true),
    HISTORICAL("HISTORICAL", allowsLiveTradingSignal = false, allowsHistoricalOrManualAnalysis = true),
    STALE("STALE", allowsLiveTradingSignal = false, allowsHistoricalOrManualAnalysis = false),
    UNAVAILABLE("UNAVAILABLE", allowsLiveTradingSignal = false, allowsHistoricalOrManualAnalysis = false),
    INVALID("INVALID", allowsLiveTradingSignal = false, allowsHistoricalOrManualAnalysis = false)
}

data class ValidatedMarketRecord<T>(
    val payload: T?,
    val source: String,
    val exchange: String,
    val instrumentId: String,
    val exchangeTimestampEpochSec: Long?,
    val receivedTimestampEpochMs: Long,
    val timezone: String = "Asia/Kolkata",
    val dataAgeSec: Long?,
    val status: DataQualityStatus,
    val validationReason: String
) {
    val canGenerateActionableSignal: Boolean
        get() = payload != null && (status.allowsLiveTradingSignal || status.allowsHistoricalOrManualAnalysis)

    val isLiveVerified: Boolean
        get() = payload != null && status == DataQualityStatus.REAL_TIME_VERIFIED
}

/**
 * Provider-independent Market Data modes.
 * FREE_MODE is the default primary mode (zero broker API credentials or WebSockets required).
 * TRUEDATA_FUTURE is an optional future real-time adapter (standby).
 * Groww, Upstox, and DhanHQ are permanently removed. Order execution APIs are strictly prohibited.
 */
enum class IndependentMarketProvider(
    val id: String,
    val displayName: String,
    val supportsLiveFeed: Boolean,
    val supportsOptionChain: Boolean,
    val defaultRestBaseUrl: String = "",
    val isSecondaryFallback: Boolean = false,
    val requiresCredentials: Boolean = false
) {
    FREE_MODE(
        id = "FREE_MODE",
        displayName = "Free Mode (TradingView Widgets + Manual/CSV/Historical)",
        supportsLiveFeed = false,
        supportsOptionChain = true,
        defaultRestBaseUrl = "",
        isSecondaryFallback = false,
        requiresCredentials = false
    ),
    TRUEDATA_FUTURE(
        id = "TRUEDATA_FUTURE",
        displayName = "TrueData Market Data API (Future Adapter)",
        supportsLiveFeed = true,
        supportsOptionChain = true,
        defaultRestBaseUrl = "https://history.truedata.in",
        isSecondaryFallback = false,
        requiresCredentials = true
    );

    companion object {
        val DEFAULT_PRIMARY: IndependentMarketProvider = FREE_MODE

        val primaryRealTimeProviders: List<IndependentMarketProvider>
            get() = listOf(FREE_MODE, TRUEDATA_FUTURE)

        fun fromId(raw: String?): IndependentMarketProvider {
            val cleaned = raw?.trim().orEmpty()
            return when {
                cleaned.equals("TRUEDATA_FUTURE", ignoreCase = true) || cleaned.equals("TRUEDATA", ignoreCase = true) -> TRUEDATA_FUTURE
                else -> DEFAULT_PRIMARY
            }
        }

        fun isAuthorizedLiveProvider(raw: String?): Boolean =
            fromId(raw).supportsLiveFeed

        /**
         * Validates the configured `MARKET_DATA_PROVIDER` environment value without inventing
         * providers or allowing removed broker integrations (Groww, DhanHQ, Upstox).
         */
        fun inspectEnvironmentConfig(rawValue: String?): EnvironmentProviderConfigStatus {
            val cleaned = rawValue?.trim().orEmpty()
            return when {
                cleaned.isEmpty() -> EnvironmentProviderConfigStatus(
                    configuredRawValue = "",
                    resolvedProvider = FREE_MODE,
                    isExplicitlyConfigured = false,
                    configurationWarning = "MARKET_DATA_PROVIDER is not configured. Set MARKET_DATA_PROVIDER=FREE_MODE in Secrets / .env to use official TradingView widgets and Manual/CSV analysis. Live automated market data remains disabled."
                )
                cleaned.equals(FREE_MODE.id, ignoreCase = true) -> EnvironmentProviderConfigStatus(
                    configuredRawValue = FREE_MODE.id,
                    resolvedProvider = FREE_MODE,
                    isExplicitlyConfigured = true,
                    configurationWarning = null
                )
                cleaned.equals(TRUEDATA_FUTURE.id, ignoreCase = true) || cleaned.equals("TRUEDATA", ignoreCase = true) -> EnvironmentProviderConfigStatus(
                    configuredRawValue = cleaned.uppercase(),
                    resolvedProvider = TRUEDATA_FUTURE,
                    isExplicitlyConfigured = true,
                    configurationWarning = "MARKET_DATA_PROVIDER=$cleaned is a standby placeholder adapter with no active live feed transport. Live signals remain blocked; set MARKET_DATA_PROVIDER=FREE_MODE for Free Mode."
                )
                else -> EnvironmentProviderConfigStatus(
                    configuredRawValue = cleaned,
                    resolvedProvider = FREE_MODE,
                    isExplicitlyConfigured = false,
                    configurationWarning = "Unsupported MARKET_DATA_PROVIDER value '$cleaned'. Supported value: FREE_MODE (or standby TRUEDATA_FUTURE). Live automated market data remains disabled."
                )
            }
        }
    }
}

data class EnvironmentProviderConfigStatus(
    val configuredRawValue: String,
    val resolvedProvider: IndependentMarketProvider,
    val isExplicitlyConfigured: Boolean,
    val configurationWarning: String?
)

data class FeedHealthLogEntry(
    val id: String,
    val timestampIst: String,
    val status: FeedConnectionStatus,
    val providerName: String,
    val message: String
)

data class LiveProviderDiagnosticsState(
    val providerSelected: String = IndependentMarketProvider.DEFAULT_PRIMARY.id,
    val liveStreamEnabled: Boolean = false,
    val credentialsStatus: String = "No broker API credentials required (Free Mode)",
    val authStatus: String = "Free Mode Ready",
    val subscriptionPermissionStatus: String = "Free Mode: TradingView Widgets + Manual/CSV/Historical",
    val tokenExpirationStatus: String = "Not required in Free Mode",
    val restEndpointStatus: String = "Free Mode (Local CSV & Manual Snapshots)",
    val webSocketEndpointStatus: String = "Disabled (Free Mode)",
    val instrumentMasterCount: Int = 0,
    val instrumentBreakdown: InstrumentMasterBreakdown = InstrumentMasterBreakdown(),
    val lastDiagnosticMessage: String = "FREE MODE ACTIVE: Official TradingView widgets, Manual Snapshot, OHLCV CSV, and Option Chain CSV ready.",
    val lastCheckedIst: String = "Not checked yet",
    val isRunningCheck: Boolean = false
)

data class OptionGreeksSnapshot(
    val delta: Double?,
    val gamma: Double?,
    val theta: Double?,
    val vega: Double?,
    val iv: Double?,
    val rho: Double? = null,
    val source: GreeksSource = GreeksSource.UNAVAILABLE
)

data class EvidenceCategoryScore(
    val category: String,
    val score: Int,
    val maxScore: Int,
    val statusNote: String
)

data class EvidenceScoreBreakdown(
    val totalScore: Int,
    val thresholdForEnter: Int,
    val categories: List<EvidenceCategoryScore>,
    val passedChecks: List<String>,
    val failedChecks: List<String>,
    val missingInformation: List<String>,
    val rejectionReasons: List<String>,
    val explanationNote: String
)

data class OrderFlowTelemetry(
    val isAvailable: Boolean,
    val statusLabel: String,
    val bidQty: Long?,
    val askQty: Long?,
    val imbalanceRatio: Double?,
    val aggressiveDelta: Double?,
    val volumeDelta: Long?,
    val vwapDistancePct: Double?,
    val liquiditySweepDetected: Boolean,
    val absorptionZoneLabel: String?,
    val interpretation: String
)

enum class CostOfCarryState(val label: String) {
    CONTANGO("Contango (Futures Premium)"),
    BACKWARDATION("Backwardation (Futures Discount)"),
    FAIR_VALUE("Near Fair Value"),
    UNAVAILABLE("UNAVAILABLE")
}

data class FuturesIntelligenceReport(
    val symbol: String,
    val exchange: Exchange,
    val isIndexFutures: Boolean,
    val spotPrice: Double?,
    val futuresPrice: Double?,
    val basis: Double?,
    val basisPct: Double?,
    val costOfCarryState: CostOfCarryState,
    val openInterest: Long?,
    val changeInOi: Long?,
    val volume: Long?,
    val buildup: BuildupType,
    val rolloverRiskLabel: String,
    val oiPriceSummary: String,
    val contractLotSize: Int?,
    val expiryIst: String,
    val freshness: DataFreshness,
    val isVerifiedLive: Boolean,
    val statusMessage: String
)

data class FeedConnectionDashboardState(
    val providerName: String,
    val connectionStatus: FeedConnectionStatus,
    val lastSuccessfulUpdateIst: String,
    val dataTimestampIst: String,
    val marketStatus: MarketStatus,
    val optionChainStatus: String,
    val activeContractsCount: Int,
    val futuresFeedsReadyCount: Int,
    val staleSymbolsCount: Int,
    val reconnectAttemptCount: Int,
    val rateLimitRemaining: String,
    val lastLatencyMs: Long,
    val feedErrors: List<String>,
    val liveFeedEnabled: Boolean = false,
    val instrumentMasterCount: Int = 0,
    val unavailableSymbolsCount: Int = 0,
    val validQuotesCount: Int = 0,
    val lastMarketDataIst: String = "Free Mode (Manual/CSV/Widgets)",
    val lastReceivedTickIst: String = "Free Mode (TradingView Widgets + Manual/CSV)",
    val lastDiagnosticIst: String = "Not checked yet",
    val providerHealthStatus: String = "FREE MODE ACTIVE",
    val providerAuthStatus: String = "Not Required (Free Mode)",
    val websocketStatus: String = "Disabled (Free Mode)",
    val ticksReceivedCount: Long = 0L,
    val duplicateTicksBlockedCount: Long = 0L,
    val staleTicksBlockedCount: Long = 0L,
    val missingTickAlertsCount: Long = 0L,
    val instrumentBreakdown: InstrumentMasterBreakdown = InstrumentMasterBreakdown(),
    val dataFreshnessLabel: String = "FREE MODE — WIDGETS / MANUAL / CSV",
    val subscriptionPermissionsLabel: String = "Free Mode: TradingView Widgets + Manual/CSV/Historical",
    val exchangeTimestampIst: String = "Free Mode (No live broker feed)",
    val isAuthorizedRealTimeProvider: Boolean = false,
    val isPrimaryFeedConfigured: Boolean = false,
    val tokenExpirationStatus: String = "Not Required (Free Mode)",
    val restHealthStatus: String = "FREE MODE READY",
    val webSocketHealthStatus: String = "Disabled (Free Mode)",
    val lastUpdateAgeSec: Long? = null,
    val reconnectionHistory: List<String> = emptyList(),
    val deliveryNote: String = "Free Mode: Official TradingView widgets + user-validated Manual/CSV data",
    val configurationWarning: String? = null
)

data class CapitalProtectionConfig(
    val capitalInr: Double = 100_000.0,
    val riskPerTradePct: Double = 0.5,
    val maxDailyLossPct: Double = 1.5,
    val maxTradesPerDay: Int = 3,
    val maxConsecutiveLosses: Int = 2,
    val maxPositionSizePct: Double = 25.0,
    val minLiquidityVolume: Long = 5_000L,
    val maxSpreadPct: Double = 3.5,
    val slippagePct: Double = 0.15,
    val brokeragePerOrderInr: Double = 20.0,
    val emergencyStopActive: Boolean = false
)

data class CapitalProtectionStatus(
    val config: CapitalProtectionConfig,
    val isRiskLocked: Boolean,
    val lockReason: String?,
    val dailyLossUsedPct: Double,
    val dailyLossUsedInr: Double,
    val tradesTakenToday: Int,
    val consecutiveLosses: Int,
    val maxAllowedRiskPerTradeInr: Double,
    val maxPositionValueInr: Double,
    val safeguardSummary: String
)

data class CostAndSizeEstimate(
    val verifiedLotSize: Int?,
    val suggestedQuantity: Int?,
    val maxLossInr: Double?,
    val grossRewardInr: Double?,
    val estimatedChargesAndSlippageInr: Double?,
    val netRewardAfterCostsInr: Double?,
    val netRiskRewardRatio: Double,
    val sizingWarning: String?
)

data class NextBestTradeOpportunity(
    val actionType: TradeActionType,
    val confirmationStage: SignalConfirmationStage,
    val displayTitle: String,
    val instrumentSymbol: String,
    val tradingSymbol: String,
    val exchange: Exchange,
    val segment: MarketSegment,
    val timeframe: Timeframe,
    val regime: MarketRegimeType,
    val evidenceBreakdown: EvidenceScoreBreakdown,
    val entryZoneLow: Double?,
    val entryZoneHigh: Double?,
    val maxAcceptableEntry: Double?,
    val currentMarketPrice: Double?,
    val stopLoss: Double?,
    val target1: Double?,
    val target2: Double?,
    val target3: Double?,
    val verifiedLotSize: Int?,
    val suggestedQuantity: Int?,
    val maxLossInr: Double?,
    val grossRewardInr: Double?,
    val netRewardAfterCostsInr: Double?,
    val estimatedChargesAndSlippageInr: Double?,
    val netRiskReward: Double?,
    val invalidationRule: String,
    val setupTimestampIst: String,
    val triggerTimestampIst: String?,
    val marketDataTimestampIst: String,
    val expiresAtIst: String,
    val expiryCountdownSeconds: Long,
    val isMissedEntry: Boolean,
    val dataFreshness: DataFreshness,
    val linkedSignal: TradingSignal?,
    val optionGreeks: OptionGreeksSnapshot? = null,
    val futuresReport: FuturesIntelligenceReport? = null,
    val orderFlow: OrderFlowTelemetry,
    val shortSellingNote: String? = null,
    val statusHeadline: String,
    val statusExplanation: String
)

data class WalkForwardBacktestReport(
    val symbol: String,
    val segmentLabel: String,
    val timeframeLabel: String,
    val candleCountAnalyzed: Int,
    val totalSignalsTested: Int,
    val inSampleCount: Int,
    val outOfSampleCount: Int,
    val wins: Int,
    val losses: Int,
    val winRatePct: Double,
    val expectancyR: Double,
    val profitFactor: Double,
    val maxDrawdownPct: Double,
    val maxConsecutiveLosses: Int,
    val avgRiskReward: Double,
    val totalNetReturnPct: Double,
    val costsAndSlippageAssumedPct: Double,
    val methodologySummary: String,
    val isInsufficientHistory: Boolean,
    val evaluatedAtIst: String,
    val maxFavorableExcursionPct: Double = 0.0,
    val maxAdverseExcursionPct: Double = 0.0,
    val avgHoldBars: Double = 0.0
)

data class ManualReviewedTradeRecord(
    val id: String,
    val symbol: String,
    val tradingSymbol: String,
    val actionLabel: String,
    val plannedEntry: Double,
    val plannedStopLoss: Double,
    val plannedTarget1: Double,
    val evidenceScore: Int,
    val reviewedAtIst: String,
    val actualManualEntryPrice: Double? = null,
    val actualManualExitPrice: Double? = null,
    val actualQuantity: Int? = null,
    val notes: String = "Reviewed in Signalora AI (No broker execution)"
)
