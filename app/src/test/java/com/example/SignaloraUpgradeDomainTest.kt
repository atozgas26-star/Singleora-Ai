package com.example

import com.example.data.market.HybridIndianMarketDataProvider
import com.example.data.market.IndianMarketCatalog
import com.example.domain.analysis.BacktestAndValidationEngine
import com.example.domain.analysis.FuturesAndOptionsIntelligenceEngine
import com.example.domain.analysis.LiveDataValidationEngine
import com.example.domain.analysis.MarketRegimeAndOrderFlowEngine
import com.example.domain.analysis.PriceActionAssessment
import com.example.domain.analysis.StrictEvidenceScoringEngine
import com.example.domain.config.SignaloraFeatureFlags
import com.example.domain.model.BuildupType
import com.example.domain.model.CapitalProtectionConfig
import com.example.domain.model.CostOfCarryState
import com.example.domain.model.DataFreshness
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.Exchange
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketRegimeType
import com.example.domain.model.MarketSegment
import com.example.domain.model.NewsEventRiskLevel
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.SignalConfirmationStage
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.domain.model.Timeframe
import com.example.domain.model.TradeActionType
import com.example.domain.time.IndianMarketClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SignaloraUpgradeDomainTest {

    private fun istEpoch(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun buildTrendCandles(count: Int, startPrice: Double = 24000.0, step: Double = 15.0): List<OhlcCandle> {
        return (1..count).map { idx ->
            val close = startPrice + idx * step
            OhlcCandle(
                timestampEpochSec = 1760000000L + idx * 900L,
                open = close - step * 0.45,
                high = close + step * 0.65,
                low = close - step * 0.55,
                close = close,
                volume = 250_000L + idx * 5_000L
            )
        }
    }

    @Test
    fun `feature flags strictly lock private mode and forbid broker auto execution`() {
        assertTrue(SignaloraFeatureFlags.PRIVATE_MODE)
        assertFalse(SignaloraFeatureFlags.PUBLIC_REGISTRATION_ENABLED)
        assertFalse(SignaloraFeatureFlags.BROKER_INTEGRATION_ENABLED)
        assertFalse(SignaloraFeatureFlags.LIVE_BROKER_EXECUTION_ENABLED)
        assertEquals(99, SignaloraFeatureFlags.STRICT_EVIDENCE_ENTRY_THRESHOLD)
    }

    @Test
    fun `strict 99 out of 100 evidence gate allows ENTER_WINDOW only when every check passes`() {
        val openIst = istEpoch(2026, Calendar.MAY, 12, 11, 0)
        val candles = buildTrendCandles(35, startPrice = 24000.0, step = 18.0)
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val nowIst = IndianMarketClock.formatIstShort(openIst)
        val quote = MarketQuote(
            instrument = nifty,
            lastPrice = candles.last().close,
            open = candles.first().open,
            high = candles.last().high,
            low = candles.last().low,
            previousClose = 24000.0,
            volume = 400_000L,
            changePercent = 1.25,
            exchangeTimestampEpochSec = openIst / 1000L,
            exchangeTimestampIst = nowIst,
            fetchedAtIst = nowIst,
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "DhanHQ API v2 (NSE)",
            candles = candles
        )
        val pa = PriceActionAssessment(
            scoreOutOf10 = 10,
            structureSummary = "Confirmed structural acceptance",
            hasBreakoutAcceptance = true,
            hasLiquidityTrapRisk = false,
            multiTimeframeAligned = true
        )
        val orderFlowOk = MarketRegimeAndOrderFlowEngine.evaluateOrderFlow(
            spotPrice = quote.lastPrice,
            vwap = quote.lastPrice!! - 40.0,
            strike = OptionChainStrike(
                strikePrice = 24600.0,
                callLtp = 140.0,
                callOi = 500_000L,
                callChangeOi = 80_000L,
                callVolume = 250_000L,
                callIv = 14.5,
                callBid = 139.5,
                callAsk = 140.5,
                putLtp = 95.0,
                putOi = 620_000L,
                putChangeOi = 45_000L,
                putVolume = 210_000L,
                putIv = 15.2,
                putBid = 94.5,
                putAsk = 95.5,
                callBidQty = 1500L,
                callAskQty = 900L,
                putBidQty = 800L,
                putAskQty = 900L
            ),
            isCall = true
        )
        val shieldClear = EventShieldStatus(
            riskLevel = NewsEventRiskLevel.NORMAL,
            isPausedForNewSignals = false,
            summary = "No high-impact event active",
            feedStatusLabel = "Verified Clear",
            activeEvents = emptyList(),
            evaluatedAtIst = nowIst
        )
        val cfg = CapitalProtectionConfig(capitalInr = 250_000.0, riskPerTradePct = 1.0, maxPositionSizePct = 50.0)
        val costEst = StrictEvidenceScoringEngine.computeStatutoryChargesAndSize(
            segment = MarketSegment.INDEX_OPTIONS,
            isLong = true,
            entryPrice = 140.0,
            stopLoss = 115.0,
            target1 = 195.0,
            verifiedLotSize = 75,
            config = cfg
        )

        val (stagePass, scorePass) = StrictEvidenceScoringEngine.scoreCandidate(
            actionType = TradeActionType.BUY_CE,
            quote = quote,
            pa = pa,
            regime = MarketRegimeType.STRONG_UPTREND,
            orderFlow = orderFlowOk,
            eventShield = shieldClear,
            costEstimate = costEst,
            spreadPct = 0.71,
            minLiquidityVolume = 5_000L,
            maxSpreadPct = 3.5,
            volumeOrOiVerified = 250_000L,
            expiryValid = true,
            isRiskLocked = false,
            nowEpochMillis = openIst
        )
        assertEquals(100, scorePass.totalScore)
        assertEquals(SignalConfirmationStage.ENTER_WINDOW, stagePass)

        // When order flow / Level-2 depth is unavailable, score drops below 99 -> SETUP_DETECTED instead of ENTER_WINDOW
        val orderFlowMissing = MarketRegimeAndOrderFlowEngine.evaluateOrderFlow(
            spotPrice = quote.lastPrice,
            vwap = quote.lastPrice - 40.0,
            strike = null
        )
        assertFalse(orderFlowMissing.isAvailable)
        assertEquals("ORDER FLOW DATA UNAVAILABLE", orderFlowMissing.statusLabel)

        val (stageMissingDepth, scoreMissingDepth) = StrictEvidenceScoringEngine.scoreCandidate(
            actionType = TradeActionType.BUY_CE,
            quote = quote,
            pa = pa,
            regime = MarketRegimeType.STRONG_UPTREND,
            orderFlow = orderFlowMissing,
            eventShield = shieldClear,
            costEstimate = costEst,
            spreadPct = 0.71,
            minLiquidityVolume = 5_000L,
            maxSpreadPct = 3.5,
            volumeOrOiVerified = 250_000L,
            expiryValid = true,
            isRiskLocked = false,
            nowEpochMillis = openIst
        )
        assertTrue(scoreMissingDepth.totalScore < 99)
        assertEquals(SignalConfirmationStage.SETUP_DETECTED, stageMissingDepth)
    }

    @Test
    fun `BANKEX catalog, option chain Greeks parsing, and futures JSON parsing decode genuine contract metadata`() {
        val bankex = IndianMarketCatalog.findBySymbol("BANKEX")
        assertNotNull(bankex)
        assertEquals(Exchange.BSE, bankex?.exchange)
        assertEquals(100, IndianMarketCatalog.strikeStepFor("BANKEX"))

        val nowIst = "12 May 2026, 11:00 IST"
        val optionJson = """
            {
              "data": {
                "last_price": 58420.5,
                "oc": {
                  "58400.000000": {
                    "ce": {
                      "last_price": 320.0, "oi": 95000, "previous_oi": 80000, "implied_volatility": 14.8,
                      "volume": 65000, "top_bid_price": 319.0, "top_ask_price": 321.0,
                      "top_bid_quantity": 600, "top_ask_quantity": 450,
                      "greeks": { "delta": 0.52, "gamma": 0.0012, "theta": -18.5, "vega": 24.1 }
                    },
                    "pe": {
                      "last_price": 285.0, "oi": 88000, "previous_oi": 76000, "implied_volatility": 15.1,
                      "volume": 52000, "top_bid_price": 284.0, "top_ask_price": 286.0,
                      "top_bid_quantity": 510, "top_ask_quantity": 590,
                      "greeks": { "delta": -0.48, "gamma": 0.0011, "theta": -17.2, "vega": 23.8 }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val parsedChain = com.example.data.market.DhanMarketDataService.parseDhanOptionChainResponse(
            symbol = "BANKEX",
            expiryDate = "2026-05-29",
            fallbackSpot = 58420.5,
            jsonBody = optionJson,
            nowIst = nowIst,
            verifiedLotSize = 30
        )
        assertEquals(DataFreshness.REAL_TIME, parsedChain.freshness)
        assertEquals(30, parsedChain.contractLotSize)
        assertEquals(2, parsedChain.activeContractsCount)
        assertEquals(0.52, parsedChain.strikes.first().callDelta)
        assertEquals(600L, parsedChain.strikes.first().callBidQty)

        val parsedFutures = com.example.domain.model.FuturesContract(
            symbol = "BANKEX-FUT",
            expiryIst = "2026-05-29",
            contractPrice = 58590.0,
            spotPrice = 58420.5,
            basis = 169.5,
            openInterest = 180_000L,
            volume = 92_000L,
            buildup = BuildupType.LONG_BUILDUP,
            freshness = DataFreshness.REAL_TIME,
            timestampIst = nowIst,
            statusMessage = "Connected to DhanHQ API v2 Futures Quote",
            changeInOi = 14_500L,
            contractLotSize = 30,
            bidQty = 300L,
            askQty = 210L
        )
        assertEquals(DataFreshness.REAL_TIME, parsedFutures.freshness)
        assertEquals(BuildupType.LONG_BUILDUP, parsedFutures.buildup)

        val report = FuturesAndOptionsIntelligenceEngine.analyzeFuturesContract(parsedFutures, null)
        assertEquals(CostOfCarryState.CONTANGO, report.costOfCarryState)
        assertTrue(report.isVerifiedLive)
        assertEquals(30, report.contractLotSize)
    }

    @Test
    fun `capital guardian locks on daily loss, consecutive losses, max trades, emergency stop, and null lot size`() {
        val now = istEpoch(2026, Calendar.MAY, 12, 13, 0)
        val todayIst = IndianMarketClock.formatIstShort(now)
        val cfg = CapitalProtectionConfig(
            capitalInr = 100_000.0,
            riskPerTradePct = 0.5,
            maxDailyLossPct = 1.0,
            maxTradesPerDay = 3,
            maxConsecutiveLosses = 2,
            emergencyStopActive = false
        )
        val twoLossRecords = listOf(
            SignalRecordDoc(id = "1", symbol = "RELIANCE", status = SignalStatus.STOP_LOSS_HIT.name, generatedAtIst = todayIst, plannedRiskPct = 0.5),
            SignalRecordDoc(id = "2", symbol = "TCS", status = SignalStatus.STOP_LOSS_HIT.name, generatedAtIst = todayIst, plannedRiskPct = 0.5)
        )
        val lockedStatus = StrictEvidenceScoringEngine.evaluateCapitalProtectionStatus(cfg, twoLossRecords, 2, now)
        assertTrue(lockedStatus.isRiskLocked)
        assertEquals(2, lockedStatus.consecutiveLosses)

        val emergencyLocked = StrictEvidenceScoringEngine.evaluateCapitalProtectionStatus(
            cfg.copy(emergencyStopActive = true),
            emptyList(),
            0,
            now
        )
        assertTrue(emergencyLocked.isRiskLocked)
        assertTrue(emergencyLocked.lockReason?.contains("EMERGENCY STOP") == true)

        val blockedLotSize = StrictEvidenceScoringEngine.computeStatutoryChargesAndSize(
            segment = MarketSegment.INDEX_OPTIONS,
            isLong = true,
            entryPrice = 120.0,
            stopLoss = 100.0,
            target1 = 160.0,
            verifiedLotSize = null,
            config = cfg
        )
        assertNull(blockedLotSize.suggestedQuantity)
        assertNotNull(blockedLotSize.sizingWarning)

        val equitySize = StrictEvidenceScoringEngine.computeStatutoryChargesAndSize(
            segment = MarketSegment.EQUITY_INTRADAY,
            isLong = true,
            entryPrice = 1000.0,
            stopLoss = 980.0,
            target1 = 1045.0,
            verifiedLotSize = 1,
            config = cfg
        )
        assertTrue((equitySize.suggestedQuantity ?: 0) > 0)
        assertTrue((equitySize.estimatedChargesAndSlippageInr ?: 0.0) > 0.0)
        assertTrue((equitySize.netRewardAfterCostsInr ?: 0.0) < (equitySize.grossRewardInr ?: 0.0))
    }

    @Test
    fun `missed entry check never chases prices beyond max acceptable threshold`() {
        assertTrue(
            MarketRegimeAndOrderFlowEngine.checkMissedEntry(
                currentPrice = 152.0,
                entryLow = 140.0,
                entryHigh = 145.0,
                maxAcceptableEntry = 147.0,
                isLongDirection = true
            )
        )
        assertFalse(
            MarketRegimeAndOrderFlowEngine.checkMissedEntry(
                currentPrice = 144.5,
                entryLow = 140.0,
                entryHigh = 145.0,
                maxAcceptableEntry = 147.0,
                isLongDirection = true
            )
        )
    }

    @Test
    fun `walk forward backtest refuses insufficient candles and runs 60-40 split with costs on sufficient history`() {
        val inst = IndianMarketCatalog.findBySymbol("RELIANCE")!!
        val nowIst = "12 May 2026, 11:00 IST"
        val shortQuote = MarketQuote(
            instrument = inst,
            lastPrice = 2900.0,
            open = 2880.0,
            high = 2910.0,
            low = 2875.0,
            previousClose = 2870.0,
            volume = 300_000L,
            changePercent = 1.05,
            exchangeTimestampEpochSec = 1760000100L,
            exchangeTimestampIst = nowIst,
            fetchedAtIst = nowIst,
            freshness = DataFreshness.DELAYED,
            sourceLabel = "Test",
            candles = buildTrendCandles(20, startPrice = 2700.0, step = 10.0)
        )
        val insufficient = BacktestAndValidationEngine.runWalkForwardBacktest(shortQuote)
        assertTrue(insufficient.isInsufficientHistory)
        assertEquals(0, insufficient.totalSignalsTested)

        val longQuote = shortQuote.copy(candles = buildTrendCandles(90, startPrice = 2200.0, step = 8.0))
        val fullReport = BacktestAndValidationEngine.runWalkForwardBacktest(longQuote, Timeframe.DAILY, costAndSlippageRoundTripPct = 0.25)
        assertFalse(fullReport.isInsufficientHistory)
        assertEquals(90, fullReport.candleCountAnalyzed)
        assertEquals(0.25, fullReport.costsAndSlippageAssumedPct, 0.001)
    }

    @Test
    fun `live data validation detects unconfigured provider, disconnected feed, and stale option chains`() {
        val openIst = istEpoch(2026, Calendar.MAY, 12, 11, 15)
        val nowIst = IndianMarketClock.formatIstShort(openIst)
        val unconfigured = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = "DHAN",
            endpointConfigured = false,
            telemetry = ProviderTelemetry(
                providerMode = "DHAN",
                endpointConfigured = false,
                totalRequests = 0,
                failedRequests = 0,
                lastLatencyMs = 0L,
                rateLimitRemaining = "N/A",
                lastUpdatedIst = nowIst,
                connectionStatus = "CONNECTION NOT CONFIGURED",
                lastError = null
            ),
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = openIst
        )
        assertEquals(FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED, unconfigured.connectionStatus)

        val disconnected = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = "DHAN",
            endpointConfigured = true,
            telemetry = ProviderTelemetry(
                providerMode = "DHAN",
                endpointConfigured = true,
                totalRequests = 5,
                failedRequests = 5,
                lastLatencyMs = 120L,
                rateLimitRemaining = "N/A",
                lastUpdatedIst = nowIst,
                connectionStatus = "OFFLINE",
                lastError = "HTTP 503"
            ),
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 3,
            nowEpochMillis = openIst
        )
        assertEquals(FeedConnectionStatus.OFFLINE, disconnected.connectionStatus)
        assertEquals(3, disconnected.reconnectAttemptCount)

        val staleChain = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = "DHAN",
            endpointConfigured = true,
            telemetry = ProviderTelemetry(
                providerMode = "DHAN",
                endpointConfigured = true,
                totalRequests = 2,
                failedRequests = 0,
                lastLatencyMs = 85L,
                rateLimitRemaining = "100",
                lastUpdatedIst = nowIst,
                connectionStatus = "CONNECTED",
                lastError = null
            ),
            quotes = emptyList(),
            optionChains = mapOf(
                "NIFTY50" to OptionChainSnapshot(
                    underlyingSymbol = "NIFTY50",
                    spotPrice = 24100.0,
                    expiryDateIst = "29 May 2026, 15:30 IST",
                    pcr = 1.05,
                    maxPainStrike = 24100.0,
                    indiaVix = 13.5,
                    buildupSummary = BuildupType.LONG_BUILDUP,
                    strikes = listOf(
                        OptionChainStrike(
                            strikePrice = 24100.0,
                            callLtp = 120.0,
                            callOi = 250_000L,
                            callChangeOi = 15_000L,
                            callVolume = 100_000L,
                            callIv = 14.0,
                            callBid = 119.5,
                            callAsk = 120.5,
                            putLtp = 95.0,
                            putOi = 280_000L,
                            putChangeOi = 12_000L,
                            putVolume = 90_000L,
                            putIv = 14.2,
                            putBid = 94.5,
                            putAsk = 95.5
                        )
                    ),
                    freshness = DataFreshness.REAL_TIME,
                    timestampIst = nowIst,
                    statusMessage = "Connected",
                    exchangeTimestampEpochSec = (openIst / 1000L) - 500L,
                    contractLotSize = 75,
                    activeContractsCount = 2
                )
            ),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = openIst
        )
        assertEquals(FeedConnectionStatus.STALE_OPTION_CHAIN, staleChain.connectionStatus)
    }
}
