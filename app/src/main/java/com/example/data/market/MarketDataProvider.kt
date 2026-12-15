package com.example.data.market

import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.FuturesContract
import com.example.domain.model.GreeksSource
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.Instrument
import com.example.domain.model.MarketQuote
import com.example.domain.model.NewsEventItem
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Market-Data Provider Configuration (Free-First Architecture).
 * DhanHQ, Groww, Upstox, and WebSocket credential stores have been permanently removed.
 */
data class IndependentProviderConfig(
    val providerId: String = IndependentMarketProvider.DEFAULT_PRIMARY.id,
    val restBaseUrl: String = "",
    val webSocketUrl: String = "",
    val apiKey: String = "",
    val accessToken: String = "",
    val clientId: String = ""
) {
    val provider: IndependentMarketProvider
        get() = IndependentMarketProvider.fromId(providerId)

    val hasValidRestEndpoint: Boolean
        get() = restBaseUrl.trim().startsWith("https://", ignoreCase = true)

    val hasCredentials: Boolean
        get() = apiKey.trim().isNotEmpty() && accessToken.trim().isNotEmpty()
}

data class ProviderConnectionTestResult(
    val ok: Boolean,
    val code: String,
    val message: String,
    val latencyMs: Long = 0L,
    val authenticated: Boolean = false,
    val instrumentCount: Int = 0,
    val subscriptionPermissions: String = "Free Mode (TradingView Widgets + Manual/CSV/Historical)",
    val tokenValidityStatus: String = "Not Required",
    val hasActiveDataApiSubscription: Boolean = false
)

interface MarketDataProvider {
    suspend fun fetchQuote(instrument: Instrument, timeframe: Timeframe = Timeframe.M15): MarketQuote
    suspend fun fetchBatchQuotes(instruments: List<Instrument>, timeframe: Timeframe = Timeframe.M15): List<MarketQuote>
    suspend fun fetchOptionChain(symbol: String): OptionChainSnapshot
    suspend fun fetchOptionChain(symbol: String, expiryDate: String?): OptionChainSnapshot = fetchOptionChain(symbol)
    suspend fun fetchFuturesContract(symbol: String): FuturesContract
    suspend fun fetchMarketEvents(): List<NewsEventItem>
    fun getTelemetry(): ProviderTelemetry
    fun updateProviderConfig(config: IndependentProviderConfig)
    fun updateProviderConfig(mode: String, baseUrl: String) {
        updateProviderConfig(
            IndependentProviderConfig(
                providerId = IndependentMarketProvider.fromId(mode).id,
                restBaseUrl = baseUrl.trim().trimEnd('/')
            )
        )
    }
    suspend fun testProviderConnection(isNetworkOnline: Boolean = true): ProviderConnectionTestResult =
        ProviderConnectionTestResult(ok = true, code = "FREE_MODE_READY", message = "Free Mode ready")
    fun getCachedInstrumentMaster(): List<ExchangeInstrumentRecord> = emptyList()
    fun getInstrumentMasterBreakdown(): InstrumentMasterBreakdown = ExchangeInstrumentMaster.summarize(getCachedInstrumentMaster())
    fun isConnectionConfigured(): Boolean = false
}

/**
 * Free-First Indian Market Data Provider.
 *
 * Non-negotiable rules:
 * - Serves validated user-imported Manual Market Snapshots, OHLCV CSVs, and Option Chain CSVs in Free Mode.
 * - Zero DhanHQ, Groww, Upstox, or WebSocket broker credential integrations.
 * - Never fabricates live prices, candles, indicators, OI, IV, Greeks, or signals.
 * - Never places, modifies, cancels, or executes broker trading orders.
 */
class HybridIndianMarketDataProvider(
    val instrumentMasterRepository: InstrumentMasterRepository = InstrumentMasterRepository(),
    val optionChainRepository: OptionChainRepository = OptionChainRepository(),
    val trueDataFutureAdapter: TrueDataFutureAdapter = TrueDataFutureAdapter()
) : MarketDataProvider {

    private val configRef = AtomicReference(IndependentProviderConfig())
    private val totalRequests = AtomicInteger(0)
    private val failedRequests = AtomicInteger(0)
    private val lastLatencyMs = AtomicLong(0L)
    private val lastErrorRef = AtomicReference<String?>(null)
    private val lastUpdatedIstRef = AtomicReference("Free Mode (Manual/CSV/Widgets)")
    private val lastDiagnosticIstRef = AtomicReference("Not checked yet")
    private val providerReachableRef = AtomicReference<Boolean?>(true)
    private val subscriptionPermissionsRef = AtomicReference("Free Mode: TradingView Widgets + Manual/CSV/Historical")
    private val restApiHealthRef = AtomicReference("FREE MODE READY")
    private val batchSemaphore = Semaphore(4)

    companion object {
        /**
         * Merges a verified incoming price sample into an existing [MarketQuote] without fabricating candles.
         */
        fun applyLiveTickToQuote(existing: MarketQuote, tick: LiveMarketTick): MarketQuote {
            val ltp = tick.ltp.takeIf { !it.isNaN() && !it.isInfinite() && it > 0.0 } ?: return existing
            val prevClose = tick.previousClose ?: existing.previousClose
            val chgPct = if (prevClose != null && prevClose > 0.0) {
                (((ltp - prevClose) / prevClose) * 100.0 * 100.0).roundToInt() / 100.0
            } else existing.changePercent
            val updatedHigh = max(existing.high ?: ltp, tick.high ?: ltp)
            val updatedLow = min(existing.low ?: ltp, tick.low ?: ltp)
            val updatedOpen = tick.open ?: existing.open ?: ltp
            val tickIst = IndianMarketClock.formatIstShort(tick.exchangeTimestampEpochSec * 1000L)
            val nowIst = IndianMarketClock.formatIstShort(tick.receivedAtEpochMs)

            val updatedCandles = if (existing.candles.isNotEmpty()) {
                val last = existing.candles.last()
                val replacedLast = last.copy(
                    high = max(last.high, ltp),
                    low = min(last.low, ltp),
                    close = ltp,
                    volume = max(last.volume, tick.volume ?: last.volume)
                )
                existing.candles.dropLast(1) + replacedLast
            } else {
                existing.candles
            }

            return existing.copy(
                lastPrice = ltp,
                open = updatedOpen,
                high = updatedHigh,
                low = updatedLow,
                previousClose = prevClose,
                volume = tick.volume ?: existing.volume,
                changePercent = chgPct,
                exchangeTimestampEpochSec = tick.exchangeTimestampEpochSec,
                exchangeTimestampIst = tickIst,
                fetchedAtIst = nowIst,
                freshness = DataFreshness.REAL_TIME,
                candles = updatedCandles,
                errorMessage = null,
                averageTradedPrice = tick.averageTradedPrice ?: existing.averageTradedPrice,
                buyQuantity = tick.buyQuantity ?: existing.buyQuantity,
                sellQuantity = tick.sellQuantity ?: existing.sellQuantity,
                openInterest = tick.oi ?: existing.openInterest,
                bestBidPrice = tick.bid ?: existing.bestBidPrice,
                bestBidQty = tick.bidQty ?: existing.bestBidQty,
                bestAskPrice = tick.ask ?: existing.bestAskPrice,
                bestAskQty = tick.askQty ?: existing.bestAskQty,
                localReceiptEpochMs = tick.receivedAtEpochMs
            )
        }

        /**
         * Merges an option-contract or underlying-spot update into an [OptionChainSnapshot],
         * dynamically recalculating PCR and Max Pain from updated OI values.
         */
        fun applyLiveTickToOptionChain(
            chain: OptionChainSnapshot,
            tick: LiveMarketTick
        ): OptionChainSnapshot {
            val tickIst = IndianMarketClock.formatIstShort(tick.exchangeTimestampEpochSec * 1000L)

            if (tick.optionType == OptionContractType.NONE &&
                tick.symbol.equals(chain.underlyingSymbol, ignoreCase = true)
            ) {
                return chain.copy(
                    spotPrice = tick.ltp,
                    exchangeTimestampEpochSec = tick.exchangeTimestampEpochSec,
                    timestampIst = tickIst
                )
            }

            val strikeTarget = tick.strikePrice ?: return chain
            val isUnderlyingMatch = tick.underlyingSymbol?.equals(chain.underlyingSymbol, ignoreCase = true) == true ||
                tick.symbol.startsWith(chain.underlyingSymbol, ignoreCase = true)
            if (!isUnderlyingMatch || tick.optionType == OptionContractType.NONE) return chain

            var matched = false
            val updatedStrikes = chain.strikes.map { st ->
                if (abs(st.strikePrice - strikeTarget) > 0.01) {
                    st
                } else {
                    matched = true
                    if (tick.optionType == OptionContractType.CE) {
                        st.copy(
                            callLtp = tick.ltp,
                            callOi = tick.oi ?: st.callOi,
                            callChangeOi = tick.changeOi ?: st.callChangeOi,
                            callVolume = tick.volume ?: st.callVolume,
                            callBid = tick.bid ?: st.callBid,
                            callAsk = tick.ask ?: st.callAsk,
                            callBidQty = tick.bidQty ?: st.callBidQty,
                            callAskQty = tick.askQty ?: st.callAskQty,
                            callIv = tick.iv ?: st.callIv,
                            callDelta = tick.delta ?: st.callDelta,
                            callGamma = tick.gamma ?: st.callGamma,
                            callTheta = tick.theta ?: st.callTheta,
                            callVega = tick.vega ?: st.callVega,
                            greeksSource = if (tick.delta != null) GreeksSource.PROVIDER_SUPPLIED else st.greeksSource
                        )
                    } else {
                        st.copy(
                            putLtp = tick.ltp,
                            putOi = tick.oi ?: st.putOi,
                            putChangeOi = tick.changeOi ?: st.putChangeOi,
                            putVolume = tick.volume ?: st.putVolume,
                            putBid = tick.bid ?: st.putBid,
                            putAsk = tick.ask ?: st.putAsk,
                            putBidQty = tick.bidQty ?: st.putBidQty,
                            putAskQty = tick.askQty ?: st.putAskQty,
                            putIv = tick.iv ?: st.putIv,
                            putDelta = tick.delta ?: st.putDelta,
                            putGamma = tick.gamma ?: st.putGamma,
                            putTheta = tick.theta ?: st.putTheta,
                            putVega = tick.vega ?: st.putVega,
                            greeksSource = if (tick.delta != null) GreeksSource.PROVIDER_SUPPLIED else st.greeksSource
                        )
                    }
                }
            }

            if (!matched) return chain

            val totalCallOi = updatedStrikes.sumOf { it.callOi ?: 0L }
            val totalPutOi = updatedStrikes.sumOf { it.putOi ?: 0L }
            val newPcr = if (totalCallOi > 0L && totalPutOi > 0L) {
                ((totalPutOi.toDouble() / totalCallOi.toDouble()) * 100.0).roundToInt() / 100.0
            } else chain.pcr

            val newMaxPain = calculateMaxPainStrike(updatedStrikes) ?: chain.maxPainStrike

            return chain.copy(
                strikes = updatedStrikes,
                pcr = newPcr,
                maxPainStrike = newMaxPain,
                freshness = DataFreshness.REAL_TIME,
                exchangeTimestampEpochSec = tick.exchangeTimestampEpochSec,
                timestampIst = tickIst
            )
        }

        /**
         * Deterministic Maximum Pain strike computation from verified OI values.
         */
        fun calculateMaxPainStrike(strikes: List<OptionChainStrike>): Double? {
            if (strikes.isEmpty()) return null
            val hasAnyOi = strikes.any { (it.callOi ?: 0L) > 0L || (it.putOi ?: 0L) > 0L }
            if (!hasAnyOi) return null

            var bestStrike: Double? = null
            var minPain = Double.MAX_VALUE
            for (candidate in strikes) {
                val expirySpot = candidate.strikePrice
                var totalPain = 0.0
                for (st in strikes) {
                    val callOi = (st.callOi ?: 0L).toDouble()
                    val putOi = (st.putOi ?: 0L).toDouble()
                    if (expirySpot > st.strikePrice && callOi > 0.0) {
                        totalPain += (expirySpot - st.strikePrice) * callOi
                    }
                    if (expirySpot < st.strikePrice && putOi > 0.0) {
                        totalPain += (st.strikePrice - expirySpot) * putOi
                    }
                }
                if (totalPain < minPain) {
                    minPain = totalPain
                    bestStrike = expirySpot
                }
            }
            return bestStrike
        }
    }

    override fun updateProviderConfig(config: IndependentProviderConfig) {
        val normalized = config.copy(
            providerId = IndependentMarketProvider.fromId(config.providerId).id,
            restBaseUrl = config.restBaseUrl.trim().trimEnd('/'),
            webSocketUrl = "",
            apiKey = "",
            accessToken = "",
            clientId = ""
        )
        configRef.set(normalized)
        lastErrorRef.set(null)
    }

    override fun isConnectionConfigured(): Boolean {
        val cfg = configRef.get()
        return if (cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE) {
            trueDataFutureAdapter.verifyEligibility(cfg).canActivateLiveMode
        } else {
            false
        }
    }

    override fun getCachedInstrumentMaster(): List<ExchangeInstrumentRecord> =
        instrumentMasterRepository.getCachedRecords()

    override fun getInstrumentMasterBreakdown(): InstrumentMasterBreakdown =
        instrumentMasterRepository.getBreakdown()

    override suspend fun testProviderConnection(isNetworkOnline: Boolean): ProviderConnectionTestResult =
        withContext(Dispatchers.IO) {
            val diagIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            lastDiagnosticIstRef.set(diagIst)

            if (!isNetworkOnline) {
                providerReachableRef.set(false)
                restApiHealthRef.set("OFFLINE (No Internet)")
                lastErrorRef.set("OFFLINE: No active internet connection.")
                return@withContext ProviderConnectionTestResult(
                    ok = false,
                    code = "OFFLINE",
                    message = "Device is offline. Restore internet connectivity for TradingView widgets."
                )
            }

            val cfg = configRef.get()
            if (cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE) {
                val verification = trueDataFutureAdapter.verifyEligibility(cfg)
                providerReachableRef.set(null)
                restApiHealthRef.set("FUTURE ADAPTER STANDBY")
                subscriptionPermissionsRef.set("TrueData Market Data API Required")
                lastErrorRef.set(verification.statusMessage)
                return@withContext ProviderConnectionTestResult(
                    ok = verification.canActivateLiveMode,
                    code = if (verification.canActivateLiveMode) "TRUEDATA_VERIFIED" else "TRUEDATA_SUBSCRIPTION_REQUIRED",
                    message = verification.statusMessage,
                    latencyMs = 1L,
                    authenticated = verification.canActivateLiveMode,
                    instrumentCount = instrumentMasterRepository.getCachedRecords().size,
                    subscriptionPermissions = "TrueData Market Data API Required",
                    tokenValidityStatus = "Not Configured",
                    hasActiveDataApiSubscription = verification.subscriptionActive
                )
            }

            providerReachableRef.set(true)
            restApiHealthRef.set("FREE MODE READY")
            subscriptionPermissionsRef.set("Free Mode: TradingView Widgets + Manual/CSV/Historical")
            lastErrorRef.set(null)
            ProviderConnectionTestResult(
                ok = true,
                code = "FREE_MODE_READY",
                message = "FREE MODE ACTIVE: Official TradingView visualization widgets, Manual Market Snapshot, OHLCV CSV, Option Chain CSV, and 5-Min Historical Backtester are ready with zero broker API keys required.",
                latencyMs = 1L,
                authenticated = true,
                instrumentCount = instrumentMasterRepository.getCachedRecords().size,
                subscriptionPermissions = "Free Mode (Visualization + Manual/CSV/Historical)",
                tokenValidityStatus = "Not Required in Free Mode",
                hasActiveDataApiSubscription = false
            )
        }

    override suspend fun fetchQuote(instrument: Instrument, timeframe: Timeframe): MarketQuote =
        withContext(Dispatchers.IO) {
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            totalRequests.incrementAndGet()
            val cfg = configRef.get()

            if (cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE) {
                val td = trueDataFutureAdapter.fetchValidatedQuote(instrument, timeframe, cfg)
                return@withContext unavailableQuote(instrument, nowIst, td.validationReason)
                    .copy(sourceLabel = "TrueData Future Adapter (Standby)")
            }

            val imported = FreeModeMarketDataImporter.getValidatedQuote(instrument.symbol)
            if (imported?.payload != null && imported.canGenerateActionableSignal) {
                lastUpdatedIstRef.set(nowIst)
                lastErrorRef.set(null)
                return@withContext imported.payload
            }

            unavailableQuote(
                instrument,
                nowIst,
                "FREE MODE: No manual snapshot or OHLCV CSV imported for ${instrument.symbol}. View TradingView live charts or import CSV/Manual data in Data Status."
            ).copy(sourceLabel = "Free Mode (Awaiting Manual/CSV Import)")
        }

    override suspend fun fetchBatchQuotes(
        instruments: List<Instrument>,
        timeframe: Timeframe
    ): List<MarketQuote> = coroutineScope {
        instruments.map { inst ->
            async {
                batchSemaphore.withPermit {
                    fetchQuote(inst, timeframe)
                }
            }
        }.awaitAll()
    }

    override suspend fun fetchOptionChain(symbol: String): OptionChainSnapshot =
        fetchOptionChain(symbol, null)

    override suspend fun fetchOptionChain(symbol: String, expiryDate: String?): OptionChainSnapshot =
        withContext(Dispatchers.IO) {
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            val cachedExpiries = instrumentMasterRepository.getAvailableExpiries(symbol)
            val verifiedLot = instrumentMasterRepository.getVerifiedLotSize(symbol)
            val cfg = configRef.get()

            if (cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE) {
                val td = trueDataFutureAdapter.fetchValidatedOptionChain(symbol, expiryDate, cfg)
                return@withContext unavailableOptionChain(
                    symbol = symbol,
                    expiryDate = expiryDate ?: cachedExpiries.firstOrNull() ?: "UNAVAILABLE",
                    nowIst = nowIst,
                    reason = td.validationReason,
                    lotSize = verifiedLot,
                    expiries = cachedExpiries
                )
            }

            val importedChain = FreeModeMarketDataImporter.getValidatedOptionChain(symbol)
            if (importedChain?.payload != null && importedChain.canGenerateActionableSignal) {
                optionChainRepository.storeSnapshot(importedChain.payload)
                lastUpdatedIstRef.set(nowIst)
                lastErrorRef.set(null)
                return@withContext importedChain.payload
            }

            unavailableOptionChain(
                symbol = symbol,
                expiryDate = expiryDate ?: cachedExpiries.firstOrNull() ?: "Upload Option Chain CSV",
                nowIst = nowIst,
                reason = "FREE MODE: Upload a validated Option Chain CSV in Data Status or Option Chain screen for $symbol analysis (never fabricated).",
                lotSize = verifiedLot,
                expiries = cachedExpiries
            )
        }

    override suspend fun fetchFuturesContract(symbol: String): FuturesContract =
        withContext(Dispatchers.IO) {
            val nowIst = IndianMarketClock.formatIstShort(System.currentTimeMillis())
            val nearestFut = instrumentMasterRepository.resolveNearestFutures(symbol)
            val expiryLabel = nearestFut?.expiryDate ?: "UNAVAILABLE"
            val cfg = configRef.get()

            if (cfg.provider == IndependentMarketProvider.TRUEDATA_FUTURE) {
                val tdCheck = trueDataFutureAdapter.verifyEligibility(cfg)
                return@withContext FuturesContract(
                    symbol = symbol,
                    expiryIst = expiryLabel,
                    contractPrice = null,
                    spotPrice = null,
                    basis = null,
                    openInterest = null,
                    volume = null,
                    buildup = BuildupType.NEUTRAL,
                    freshness = DataFreshness.UNAVAILABLE,
                    timestampIst = nowIst,
                    statusMessage = tdCheck.statusMessage,
                    contractLotSize = nearestFut?.lotSize
                )
            }

            FuturesContract(
                symbol = symbol,
                expiryIst = expiryLabel,
                contractPrice = null,
                spotPrice = FreeModeMarketDataImporter.getValidatedQuote(symbol)?.payload?.lastPrice,
                basis = null,
                openInterest = null,
                volume = null,
                buildup = BuildupType.NEUTRAL,
                freshness = DataFreshness.UNAVAILABLE,
                timestampIst = nowIst,
                statusMessage = "FREE MODE: View live index/stock charts via TradingView Widgets or import validated OHLCV/Option Chain CSV in Data Status.",
                contractLotSize = nearestFut?.lotSize
            )
        }

    override suspend fun fetchMarketEvents(): List<NewsEventItem> = emptyList()

    override fun getTelemetry(): ProviderTelemetry {
        val cfg = configRef.get()
        return ProviderTelemetry(
            providerMode = cfg.providerId,
            endpointConfigured = false,
            totalRequests = totalRequests.get(),
            failedRequests = failedRequests.get(),
            lastLatencyMs = lastLatencyMs.get(),
            rateLimitRemaining = "N/A (Free Mode)",
            lastUpdatedIst = lastUpdatedIstRef.get(),
            connectionStatus = if (cfg.provider == IndependentMarketProvider.FREE_MODE) "FREE MODE READY" else "FUTURE ADAPTER STANDBY",
            lastError = lastErrorRef.get(),
            lastDiagnosticIst = lastDiagnosticIstRef.get(),
            providerReachable = providerReachableRef.get(),
            websocketAvailable = false,
            webSocketState = "DISABLED",
            transportModeLabel = "FREE MODE — TradingView Widgets + Manual/CSV",
            ticksReceivedCount = 0L,
            duplicateTicksBlockedCount = 0L,
            staleTicksBlockedCount = 0L,
            missingTickAlertsCount = 0L,
            lastTickIst = "Free Mode (TradingView Widgets + Manual/CSV)",
            subscriptionPermissionsStatus = subscriptionPermissionsRef.get(),
            lastExchangeTimestampEpochSec = null,
            tokenValidityStatus = "Not Required",
            restApiHealth = restApiHealthRef.get(),
            webSocketHealth = "DISABLED",
            lastUpdateAgeSec = null,
            reconnectionHistory = emptyList()
        )
    }

    private fun unavailableQuote(instrument: Instrument, nowIst: String, reason: String): MarketQuote =
        MarketQuote(
            instrument = instrument,
            lastPrice = null,
            open = null,
            high = null,
            low = null,
            previousClose = null,
            volume = null,
            changePercent = null,
            exchangeTimestampEpochSec = null,
            exchangeTimestampIst = "Unavailable",
            fetchedAtIst = nowIst,
            freshness = DataFreshness.UNAVAILABLE,
            sourceLabel = "Free Mode (No Data Imported)",
            candles = emptyList(),
            errorMessage = reason
        )

    private fun unavailableOptionChain(
        symbol: String,
        expiryDate: String,
        nowIst: String,
        reason: String,
        lotSize: Int?,
        expiries: List<String>
    ): OptionChainSnapshot = OptionChainSnapshot(
        underlyingSymbol = symbol,
        spotPrice = null,
        expiryDateIst = expiryDate,
        pcr = null,
        maxPainStrike = null,
        indiaVix = null,
        buildupSummary = BuildupType.NEUTRAL,
        strikes = emptyList(),
        freshness = DataFreshness.UNAVAILABLE,
        timestampIst = nowIst,
        statusMessage = reason,
        exchangeTimestampEpochSec = null,
        contractLotSize = lotSize,
        activeContractsCount = 0,
        availableExpiries = expiries,
        greeksSource = GreeksSource.UNAVAILABLE
    )
}
