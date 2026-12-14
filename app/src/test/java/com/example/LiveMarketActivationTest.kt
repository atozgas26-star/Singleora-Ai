package com.example

import com.example.data.market.ExchangeInstrumentMaster
import com.example.data.market.HybridIndianMarketDataProvider
import com.example.data.market.IndependentMarketWebSocketClient
import com.example.data.market.IndependentProviderConfig
import com.example.data.market.IndianMarketCatalog
import com.example.data.market.WebSocketFeedMetrics
import com.example.data.market.WebSocketFeedState
import com.example.domain.analysis.FnoOptionChainSignalEngine
import com.example.domain.analysis.FnoSignalAction
import com.example.domain.analysis.LiveDataValidationEngine
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.GreeksSource
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.domain.model.ProviderTelemetry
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
    fun `IndependentProviderConfig enforces authorized endpoints and credentials before live streaming`() {
        val unconfigured = IndependentProviderConfig(
            providerId = IndependentMarketProvider.UPSTOX_LIVE.id,
            restBaseUrl = "",
            webSocketUrl = "",
            apiKey = "",
            accessToken = ""
        )
        assertFalse(unconfigured.isReadyForLiveStreaming)

        val missingCreds = IndependentProviderConfig(
            providerId = IndependentMarketProvider.DHAN_HQ_LIVE.id,
            restBaseUrl = "https://api.dhan.co",
            webSocketUrl = "wss://api-feed.dhan.co",
            apiKey = "",
            accessToken = ""
        )
        assertFalse(missingCreds.isReadyForLiveStreaming)

        val ready = IndependentProviderConfig(
            providerId = IndependentMarketProvider.KITE_CONNECT_LIVE.id,
            restBaseUrl = "https://api.kite.trade",
            webSocketUrl = "wss://ws.kite.trade",
            apiKey = "owner_key_masked",
            accessToken = "owner_token_masked"
        )
        assertTrue(ready.isReadyForLiveStreaming)
        assertTrue(ready.hasValidRestEndpoint)
        assertTrue(ready.hasValidWebSocketEndpoint)
        assertTrue(ready.hasCredentials)

        // Legacy or unknown IDs safely normalize to Public Delayed Spot Feed
        assertEquals(IndependentMarketProvider.PUBLIC_DELAYED_FEED, IndependentMarketProvider.fromId("UNKNOWN_OLD_ID"))
        assertEquals(IndependentMarketProvider.TRUEDATA_LIVE, IndependentMarketProvider.fromId("truedata_live"))
    }

    @Test
    fun `WebSocket client parses genuine ticks, blocks stale ticks, and suppresses duplicates`() {
        val wsClient = IndependentMarketWebSocketClient(staleThresholdSec = 180L)
        val nowMs = istEpoch(2026, Calendar.MAY, 12, 11, 15)
        val nowSec = nowMs / 1000L

        val validSpotJson = """
            {
              "symbol": "NIFTY50",
              "ltp": 24350.5,
              "open": 24210.0,
              "high": 24365.0,
              "low": 24190.0,
              "close": 24200.0,
              "volume": 485000,
              "timestampEpochSec": ${nowSec - 2}
            }
        """.trimIndent()

        // 1. Fresh genuine tick accepted
        val first = wsClient.ingestRawJsonMessage(validSpotJson, nowEpochMs = nowMs)
        assertEquals(1, first.size)
        assertEquals("NIFTY50", first.first().symbol)
        assertEquals(24350.5, first.first().ltp, 0.01)
        assertEquals(1L, wsClient.metrics.value.ticksReceivedCount)
        assertEquals(0L, wsClient.metrics.value.duplicateTicksBlockedCount)
        assertEquals(0L, wsClient.metrics.value.staleTicksBlockedCount)

        // 2. Identical duplicate tick blocked automatically
        val duplicate = wsClient.ingestRawJsonMessage(validSpotJson, nowEpochMs = nowMs)
        assertTrue(duplicate.isEmpty())
        assertEquals(1L, wsClient.metrics.value.ticksReceivedCount)
        assertEquals(1L, wsClient.metrics.value.duplicateTicksBlockedCount)

        // 3. Stale tick (>180s old) blocked automatically
        val staleJson = """
            {
              "symbol": "BANKNIFTY",
              "ltp": 51800.0,
              "volume": 250000,
              "timestampEpochSec": ${nowSec - 300}
            }
        """.trimIndent()
        val stale = wsClient.ingestRawJsonMessage(staleJson, nowEpochMs = nowMs)
        assertTrue(stale.isEmpty())
        assertEquals(1L, wsClient.metrics.value.staleTicksBlockedCount)

        // 4. Option chain tick with CE strike, OI, IV & Greeks accepted
        val optionTickJson = """
            {
              "symbol": "NIFTY50",
              "optionType": "CE",
              "strike": 24350.0,
              "ltp": 154.25,
              "bid": 153.8,
              "ask": 154.6,
              "bidQty": 4200,
              "askQty": 3900,
              "volume": 125000,
              "oi": 540000,
              "changeInOi": 85000,
              "iv": 14.2,
              "delta": 0.52,
              "gamma": 0.0013,
              "theta": -11.4,
              "vega": 9.2,
              "timestampEpochSec": ${nowSec - 1}
            }
        """.trimIndent()
        val optTicks = wsClient.ingestRawJsonMessage(optionTickJson, nowEpochMs = nowMs)
        assertEquals(1, optTicks.size)
        val optTick = optTicks.first()
        assertEquals(OptionContractType.CE, optTick.optionType)
        assertEquals(24350.0, optTick.strikePrice!!, 0.01)
        assertEquals(0.52, optTick.delta!!, 0.001)
        assertEquals(540000L, optTick.oi)
    }

    @Test
    fun `live tick updates MarketQuote and OptionChainSnapshot with automatic PCR and Max Pain recalculation`() {
        val wsClient = IndependentMarketWebSocketClient()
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
            sourceLabel = "Upstox Authorized Feed"
        )
        val spotTick = wsClient.ingestRawJsonMessage(
            """{"symbol":"NIFTY50","ltp":24360.0,"volume":340000,"timestampEpochSec":$nowSec}""",
            nowEpochMs = nowMs
        ).first()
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
            statusMessage = "LIVE",
            exchangeTimestampEpochSec = nowSec - 10
        )

        val peTick = wsClient.ingestRawJsonMessage(
            """{"symbol":"NIFTY50","optionType":"PE","strike":24300.0,"ltp":122.5,"oi":450000,"changeInOi":95000,"iv":14.9,"delta":-0.44,"timestampEpochSec":$nowSec}""",
            nowEpochMs = nowMs
        ).first()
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
        val baseTelemetry = ProviderTelemetry(
            providerMode = IndependentMarketProvider.UPSTOX_LIVE.id,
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
            providerMode = IndependentMarketProvider.UPSTOX_LIVE.id,
            endpointConfigured = true,
            telemetry = baseTelemetry,
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = openIst,
            isNetworkOnline = false
        )
        assertEquals(FeedConnectionStatus.OFFLINE, offline.connectionStatus)

        // 2. WebSocket connecting -> CONNECTING
        val connecting = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.UPSTOX_LIVE.id,
            endpointConfigured = true,
            telemetry = baseTelemetry,
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = openIst,
            webSocketMetrics = WebSocketFeedMetrics(state = WebSocketFeedState.CONNECTING)
        )
        assertEquals(FeedConnectionStatus.CONNECTING, connecting.connectionStatus)

        // 3. WebSocket reconnecting -> RECONNECTING
        val reconnecting = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.UPSTOX_LIVE.id,
            endpointConfigured = true,
            telemetry = baseTelemetry,
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 2,
            nowEpochMillis = openIst,
            webSocketMetrics = WebSocketFeedMetrics(state = WebSocketFeedState.RECONNECTING, reconnectAttemptCount = 2)
        )
        assertEquals(FeedConnectionStatus.RECONNECTING, reconnecting.connectionStatus)

        // 4. WebSocket genuinely LIVE_CONNECTED -> LIVE CONNECTED
        val live = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.UPSTOX_LIVE.id,
            endpointConfigured = true,
            telemetry = baseTelemetry,
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = openIst,
            webSocketMetrics = WebSocketFeedMetrics(state = WebSocketFeedState.LIVE_CONNECTED, ticksReceivedCount = 12L)
        )
        assertEquals(FeedConnectionStatus.LIVE, live.connectionStatus)
        assertEquals("LIVE CONNECTED", live.connectionStatus.label)

        // 5. After-hours -> MARKET CLOSED
        val closed = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.PUBLIC_DELAYED_FEED.id,
            endpointConfigured = false,
            telemetry = baseTelemetry.copy(providerMode = IndependentMarketProvider.PUBLIC_DELAYED_FEED.id),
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
            providerMode = IndependentMarketProvider.UPSTOX_LIVE.id,
            endpointConfigured = true,
            telemetry = ProviderTelemetry(
                providerMode = IndependentMarketProvider.UPSTOX_LIVE.id,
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
}
