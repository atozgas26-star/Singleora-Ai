package com.example

import com.example.data.market.ExchangeInstrumentMaster
import com.example.data.market.FreeModeMarketDataImporter
import com.example.data.market.HybridIndianMarketDataProvider
import com.example.data.market.IndependentProviderConfig
import com.example.data.market.IndianMarketCatalog
import com.example.data.market.LiveMarketTick
import com.example.data.market.OrderExecutionGuard
import com.example.domain.analysis.FnoOptionChainSignalEngine
import com.example.domain.analysis.FnoSignalAction
import com.example.domain.analysis.LiveDataValidationEngine
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.Exchange
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.GreeksSource
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveMarketActivationTest {

    private fun istEpoch(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        cal.set(year, monthZeroBased, day, hour, minute, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    @Test
    fun `IndependentMarketProvider removes DhanHQ permanently and defaults to FREE_MODE`() {
        assertEquals(IndependentMarketProvider.FREE_MODE, IndependentMarketProvider.DEFAULT_PRIMARY)
        assertEquals(IndependentMarketProvider.FREE_MODE, IndependentMarketProvider.fromId("DHAN"))
        assertEquals(IndependentMarketProvider.FREE_MODE, IndependentMarketProvider.fromId("DHAN_HQ_LIVE"))
        assertEquals(IndependentMarketProvider.FREE_MODE, IndependentMarketProvider.fromId("DHAN_SECURE_BACKEND"))
        assertEquals(IndependentMarketProvider.FREE_MODE, IndependentMarketProvider.fromId("UNKNOWN_OLD_ID"))
        assertEquals(IndependentMarketProvider.TRUEDATA_FUTURE, IndependentMarketProvider.fromId("TRUEDATA_FUTURE"))
        assertTrue(IndependentMarketProvider.entries.none { it.id.contains("DHAN", ignoreCase = true) })
        assertTrue(IndependentMarketProvider.entries.none { it.displayName.contains("Dhan", ignoreCase = true) })

        val defaultCfg = IndependentProviderConfig()
        assertEquals(IndependentMarketProvider.FREE_MODE, defaultCfg.provider)
        assertFalse(defaultCfg.hasCredentials)
        assertFalse(defaultCfg.hasValidRestEndpoint)
    }

    @Test
    fun `incoming market sample updates MarketQuote and OptionChainSnapshot with automatic PCR and Max Pain recalculation`() {
        val nowMs = istEpoch(2026, Calendar.MAY, 12, 11, 20)
        val nowSec = nowMs / 1000L
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!

        val baseQuote = MarketQuote(
            instrument = nifty,
            lastPrice = 24300.0,
            open = 24250.0,
            high = 24320.0,
            low = 24210.0,
            previousClose = 24200.0,
            volume = 300_000L,
            changePercent = 0.41,
            exchangeTimestampEpochSec = nowSec - 15,
            exchangeTimestampIst = IndianMarketClock.formatIstShort((nowSec - 15) * 1000L),
            fetchedAtIst = IndianMarketClock.formatIstShort((nowSec - 15) * 1000L),
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "Validated Snapshot (NSE)"
        )
        val spotTick = LiveMarketTick(
            symbol = "NIFTY50",
            ltp = 24360.0,
            volume = 340_000L,
            exchangeTimestampEpochSec = nowSec
        )
        val updatedQuote = HybridIndianMarketDataProvider.applyLiveTickToQuote(baseQuote, spotTick)
        assertEquals(24360.0, updatedQuote.lastPrice!!, 0.01)
        assertEquals(24360.0, updatedQuote.high!!, 0.01)
        assertEquals(DataFreshness.REAL_TIME, updatedQuote.freshness)

        val baseChain = OptionChainSnapshot(
            underlyingSymbol = "NIFTY50",
            spotPrice = 24300.0,
            expiryDateIst = "2026-05-28",
            pcr = 1.0,
            maxPainStrike = 24300.0,
            indiaVix = 13.5,
            buildupSummary = BuildupType.NEUTRAL,
            strikes = listOf(
                OptionChainStrike(
                    strikePrice = 24300.0,
                    callLtp = 140.0, callOi = 200_000L, callChangeOi = 10_000L, callVolume = 50_000L,
                    callIv = 14.0, callBid = 139.5, callAsk = 140.5,
                    putLtp = 130.0, putOi = 300_000L, putChangeOi = 40_000L, putVolume = 60_000L,
                    putIv = 14.5, putBid = 129.5, putAsk = 130.5,
                    greeksSource = GreeksSource.PROVIDER_SUPPLIED
                ),
                OptionChainStrike(
                    strikePrice = 24400.0,
                    callLtp = 90.0, callOi = 250_000L, callChangeOi = 15_000L, callVolume = 40_000L,
                    callIv = 13.8, callBid = 89.5, callAsk = 90.5,
                    putLtp = 185.0, putOi = 150_000L, putChangeOi = 10_000L, putVolume = 35_000L,
                    putIv = 14.8, putBid = 184.5, putAsk = 185.5,
                    greeksSource = GreeksSource.PROVIDER_SUPPLIED
                )
            ),
            freshness = DataFreshness.REAL_TIME,
            timestampIst = IndianMarketClock.formatIstShort((nowSec - 10) * 1000L),
            statusMessage = "VERIFIED",
            exchangeTimestampEpochSec = nowSec - 10
        )

        val peTick = LiveMarketTick(
            symbol = "NIFTY50",
            optionType = OptionContractType.PE,
            strikePrice = 24300.0,
            ltp = 122.5,
            oi = 450_000L,
            changeOi = 95_000L,
            iv = 14.9,
            delta = -0.44,
            exchangeTimestampEpochSec = nowSec
        )
        val updatedChain = HybridIndianMarketDataProvider.applyLiveTickToOptionChain(baseChain, peTick)
        val strike24300 = updatedChain.strikes.first { it.strikePrice == 24300.0 }
        assertEquals(122.5, strike24300.putLtp!!, 0.01)
        assertEquals(450_000L, strike24300.putOi)
        assertEquals(-0.44, strike24300.putDelta!!, 0.001)
        // Total PE OI = 450k + 150k = 600k; Total CE OI = 200k + 250k = 450k -> PCR = 1.333...
        assertEquals(600_000.0 / 450_000.0, updatedChain.pcr!!, 0.01)
        assertNotNull(updatedChain.maxPainStrike)
    }

    @Test
    fun `LiveDataValidationEngine reports honest status states and never fakes LIVE CONNECTED`() {
        val openIst = istEpoch(2026, Calendar.MAY, 12, 11, 30)
        val closedIst = istEpoch(2026, Calendar.MAY, 12, 18, 30)
        val openSec = openIst / 1000L
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val baseTelemetry = ProviderTelemetry(
            providerMode = IndependentMarketProvider.TRUEDATA_FUTURE.id,
            endpointConfigured = true,
            totalRequests = 1,
            failedRequests = 0,
            lastLatencyMs = 42L,
            rateLimitRemaining = "LIVE",
            lastUpdatedIst = IndianMarketClock.formatIstShort(openIst),
            connectionStatus = "CONNECTED",
            lastError = null
        )

        // 1. Offline device -> OFFLINE (never LIVE)
        val offline = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.FREE_MODE.id,
            endpointConfigured = false,
            telemetry = baseTelemetry,
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = openIst,
            isNetworkOnline = false
        )
        assertEquals(FeedConnectionStatus.OFFLINE, offline.connectionStatus)

        // 2. Unconfigured / Free Mode -> DATA_PROVIDER_NOT_CONFIGURED (never fakes LIVE)
        val freeModeState = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.FREE_MODE.id,
            endpointConfigured = false,
            telemetry = baseTelemetry.copy(providerMode = IndependentMarketProvider.FREE_MODE.id, endpointConfigured = false),
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = openIst
        )
        assertEquals(FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED, freeModeState.connectionStatus)
        assertTrue(freeModeState.dataFreshnessLabel.contains("FREE MODE"))

        // 3. Verified fresh real-time quote -> LIVE
        val freshQuote = MarketQuote(
            instrument = nifty,
            lastPrice = 24350.0,
            open = 24300.0,
            high = 24380.0,
            low = 24290.0,
            previousClose = 24280.0,
            volume = 400_000L,
            changePercent = 0.29,
            exchangeTimestampEpochSec = openSec - 5,
            exchangeTimestampIst = IndianMarketClock.formatIstShort(openIst - 5_000L),
            fetchedAtIst = IndianMarketClock.formatIstShort(openIst),
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "Verified Feed"
        )
        val live = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.TRUEDATA_FUTURE.id,
            endpointConfigured = true,
            telemetry = baseTelemetry,
            quotes = listOf(freshQuote),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = openIst
        )
        assertEquals(FeedConnectionStatus.LIVE, live.connectionStatus)
        assertEquals("LIVE CONNECTED", live.connectionStatus.label)

        // 4. After-hours -> MARKET CLOSED
        val closed = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.TRUEDATA_FUTURE.id,
            endpointConfigured = true,
            telemetry = baseTelemetry,
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = closedIst
        )
        assertEquals(FeedConnectionStatus.MARKET_CLOSED, closed.connectionStatus)
    }

    @Test
    fun `stale option chain automatically blocks F&O AI signal generation`() {
        val openIst = istEpoch(2026, Calendar.MAY, 12, 11, 30)
        val staleFeedState = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.TRUEDATA_FUTURE.id,
            endpointConfigured = true,
            telemetry = ProviderTelemetry(
                providerMode = IndependentMarketProvider.TRUEDATA_FUTURE.id,
                endpointConfigured = true,
                totalRequests = 1,
                failedRequests = 0,
                lastLatencyMs = 60L,
                rateLimitRemaining = "LIVE",
                lastUpdatedIst = IndianMarketClock.formatIstShort(openIst),
                connectionStatus = "CONNECTED",
                lastError = null
            ),
            quotes = emptyList(),
            optionChains = mapOf(
                "NIFTY50" to OptionChainSnapshot(
                    underlyingSymbol = "NIFTY50",
                    spotPrice = 24300.0,
                    expiryDateIst = "2026-05-28",
                    pcr = 1.4,
                    maxPainStrike = 24300.0,
                    indiaVix = 13.5,
                    buildupSummary = BuildupType.LONG_BUILDUP,
                    strikes = listOf(
                        OptionChainStrike(
                            strikePrice = 24300.0,
                            callLtp = 140.0, callOi = 200_000L, callChangeOi = 10_000L, callVolume = 80_000L,
                            callIv = 14.0, callBid = 139.5, callAsk = 140.5,
                            putLtp = 130.0, putOi = 280_000L, putChangeOi = 50_000L, putVolume = 90_000L,
                            putIv = 14.5, putBid = 129.5, putAsk = 130.5
                        )
                    ),
                    freshness = DataFreshness.REAL_TIME,
                    timestampIst = IndianMarketClock.formatIstShort(openIst - 400_000L),
                    statusMessage = "STALE",
                    exchangeTimestampEpochSec = (openIst / 1000L) - 400L,
                    activeContractsCount = 2
                )
            ),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = openIst
        )
        assertEquals(FeedConnectionStatus.STALE_OPTION_CHAIN, staleFeedState.connectionStatus)

        val bundle = FnoOptionChainSignalEngine.buildDashboardBundle(
            selectedSymbol = "NIFTY50",
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            feedState = staleFeedState,
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false,
            nowEpochMillis = openIst
        )
        assertFalse(bundle.feedConnected)
        assertEquals(FnoSignalAction.FEED_NOT_CONNECTED, bundle.singleBestSignal.action)
    }

    @Test
    fun `ExchangeInstrumentMaster and IndianMarketCatalog cover NIFTY, BANKNIFTY, FINNIFTY, SENSEX, NSE and BSE`() {
        val coreSymbols = listOf("NIFTY50", "BANKNIFTY", "FINNIFTY", "SENSEX", "RELIANCE", "TCS", "HDFCBANK")
        coreSymbols.forEach { sym ->
            assertNotNull("Expected instrument $sym in IndianMarketCatalog", IndianMarketCatalog.findBySymbol(sym))
        }
        assertTrue(IndianMarketCatalog.instruments.any { it.exchange.name == "NSE" })
        assertTrue(IndianMarketCatalog.instruments.any { it.exchange.name == "BSE" })
        assertTrue(IndianMarketCatalog.instruments.any { it.segment == MarketSegment.INDEX_OPTIONS })

        val csv = """
            exchange,segment,trading_symbol,name,lot_size,tick_size
            NSE,FNO,NIFTY28MAY24300CE,NIFTY 50,75,0.05
            BSE,CASH,RELIANCE,Reliance Industries,1,0.05
        """.trimIndent()
        val parsed = ExchangeInstrumentMaster.parseCsv(csv)
        val breakdown = ExchangeInstrumentMaster.summarize(parsed)
        assertEquals(2, breakdown.total)
        assertEquals(1, breakdown.nseCount)
        assertEquals(1, breakdown.bseCount)
        assertEquals(1, breakdown.fnoCount)
        assertEquals(1, breakdown.cashCount)
    }

    @Test
    fun `MARKET_DATA_PROVIDER inspection validates FREE_MODE, flags TRUEDATA_FUTURE standby, and warns when blank or unsupported`() {
        val freeCfg = IndependentMarketProvider.inspectEnvironmentConfig("FREE_MODE")
        assertTrue(freeCfg.isExplicitlyConfigured)
        assertEquals(IndependentMarketProvider.FREE_MODE, freeCfg.resolvedProvider)
        assertEquals(null, freeCfg.configurationWarning)

        val blankCfg = IndependentMarketProvider.inspectEnvironmentConfig("")
        assertFalse(blankCfg.isExplicitlyConfigured)
        assertEquals(IndependentMarketProvider.FREE_MODE, blankCfg.resolvedProvider)
        assertNotNull(blankCfg.configurationWarning)
        assertTrue(blankCfg.configurationWarning!!.contains("MARKET_DATA_PROVIDER=FREE_MODE"))

        val removedBrokerCfg = IndependentMarketProvider.inspectEnvironmentConfig("DHAN")
        assertFalse(removedBrokerCfg.isExplicitlyConfigured)
        assertEquals(IndependentMarketProvider.FREE_MODE, removedBrokerCfg.resolvedProvider)
        assertNotNull(removedBrokerCfg.configurationWarning)

        val standbyCfg = IndependentMarketProvider.inspectEnvironmentConfig("TRUEDATA_FUTURE")
        assertTrue(standbyCfg.isExplicitlyConfigured)
        assertEquals(IndependentMarketProvider.TRUEDATA_FUTURE, standbyCfg.resolvedProvider)
        assertNotNull(standbyCfg.configurationWarning)

        val openIst = istEpoch(2026, Calendar.MAY, 12, 11, 0)
        val unconfiguredState = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.FREE_MODE.id,
            endpointConfigured = false,
            telemetry = ProviderTelemetry(
                providerMode = IndependentMarketProvider.FREE_MODE.id,
                endpointConfigured = false,
                totalRequests = 0,
                failedRequests = 0,
                lastLatencyMs = 0L,
                rateLimitRemaining = "N/A",
                lastUpdatedIst = "Never",
                connectionStatus = "NOT CONFIGURED",
                lastError = null
            ),
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = openIst,
            configuredEnvironmentProvider = ""
        )
        assertEquals(FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED, unconfiguredState.connectionStatus)
        assertEquals("LIVE DATA NOT CONNECTED", unconfiguredState.connectionStatus.label)
        assertNotNull(unconfiguredState.configurationWarning)
        assertTrue(unconfiguredState.feedErrors.any { it.contains("MARKET_DATA_PROVIDER is not configured") })
    }

    @Test
    fun `FREE_MODE end-to-end verification covers 5m signals, NIFTY BANKNIFTY NSE BSE, CE PE option chain, AI grounding, and disabled broker execution`() {
        assertEquals("FREE_MODE", BuildConfig.MARKET_DATA_PROVIDER)
        assertEquals("LIVE DATA NOT CONNECTED", FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED.label)

        // Broker order execution permanently disabled
        assertFalse(OrderExecutionGuard.isOrderExecutionEnabled())
        assertTrue(OrderExecutionGuard.attemptPlaceOrderBlocked().isFailure)

        // NIFTY, BANKNIFTY, NSE & BSE equity support
        assertNotNull(IndianMarketCatalog.findBySymbol("NIFTY50"))
        assertNotNull(IndianMarketCatalog.findBySymbol("BANKNIFTY"))
        assertTrue(IndianMarketCatalog.instruments.any { it.exchange == Exchange.NSE && !it.isIndex })
        assertTrue(IndianMarketCatalog.instruments.any { it.exchange == Exchange.BSE && !it.isIndex })

        // 5-minute BUY/SELL/WAIT generation from verified imported OHLCV CSV (no fabricated prices)
        val baseSec = 1778557500L
        val csvRows = buildString {
            appendLine("Timestamp,Open,High,Low,Close,Volume")
            for (i in 0 until 45) {
                val ts = baseSec + i * 300L
                val open = 24000.0 + i * 12.0
                val close = open + 10.0
                val high = close + 4.0
                val low = open - 3.0
                val vol = 50_000L + i * 2_500L
                appendLine("$ts,$open,$high,$low,$close,$vol")
            }
        }
        val imported = FreeModeMarketDataImporter.importOhlcvCsv(
            symbol = "NIFTY50",
            timeframe = Timeframe.M5,
            csvContent = csvRows,
            sourceName = "Verified NSE 5m CSV",
            nowEpochMs = (baseSec + 46 * 300L) * 1000L
        )
        assertTrue(imported.success)
        val quote = imported.record.payload!!
        assertEquals(45, quote.candles.size)

        // CE/PE option chain CSV parsing
        val ocCsv = """
            Strike,CE_LTP,PE_LTP,CE_OI,PE_OI,CE_CHG_OI,PE_CHG_OI,CE_VOL,PE_VOL,CE_IV,PE_IV,Expiry
            24500,152.5,118.0,185000,240000,22000,38000,98000,124000,13.4,14.2,2026-05-28
        """.trimIndent()
        val ocImport = FreeModeMarketDataImporter.importOptionChainCsv(
            underlyingSymbol = "NIFTY50",
            spotPrice = quote.lastPrice,
            csvContent = ocCsv,
            nowEpochMs = (baseSec + 46 * 300L) * 1000L
        )
        assertTrue(ocImport.success)
        val chain = ocImport.record.payload!!
        assertEquals(1, chain.strikes.size)
        assertNotNull(chain.pcr)

        val fiveMinSig = com.example.domain.analysis.FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = quote.instrument,
            completedCandles = quote.candles,
            dataQualityStatus = imported.record.status,
            dataSource = imported.record.source,
            timeframe = Timeframe.M5,
            optionChain = chain,
            nowEpochMs = (baseSec + 46 * 300L) * 1000L
        )
        assertEquals(Timeframe.M5, fiveMinSig.timeframe)
        assertEquals("Verified NSE 5m CSV", fiveMinSig.dataSource)
        assertTrue(fiveMinSig.candleTimestampIst.endsWith("IST"))

        // Grounded AI Assistant context includes Free Mode 5m signal & option chain
        val aiContext = com.example.data.firebase.SignaloraAiRepository.buildGroundedAssistantContext(
            groundedQuotes = listOf(quote),
            optionChains = mapOf("NIFTY50" to chain),
            fiveMinuteSignals = listOf(fiveMinSig)
        )
        assertTrue(aiContext.contains("FREE MODE"))
        assertTrue(aiContext.contains("5-MINUTE FREE MODE SIGNALS"))
        assertTrue(aiContext.contains("NIFTY50"))
        assertTrue(aiContext.contains("Verified NSE 5m CSV"))
    }
}
