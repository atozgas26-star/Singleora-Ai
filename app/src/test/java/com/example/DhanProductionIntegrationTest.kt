package com.example

import com.example.data.market.DhanAuthState
import com.example.data.market.DhanMarketDataService
import com.example.data.market.DhanProfileVerification
import com.example.data.market.DhanWebSocketManager
import com.example.data.market.IndianMarketCatalog
import com.example.data.market.InstrumentMasterRepository
import com.example.data.market.OptionChainRepository
import com.example.data.market.OrderExecutionGuard
import com.example.data.market.WebSocketFeedMetrics
import com.example.data.market.WebSocketFeedState
import com.example.domain.analysis.BestSignalAction
import com.example.domain.analysis.BestSignalSelector
import com.example.domain.analysis.FeedHealthMonitor
import com.example.domain.analysis.LiveDataValidationEngine
import com.example.domain.analysis.SignalAnalysisEngine
import com.example.domain.analysis.SignalDirectionBias
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.GreeksSource
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.MarketQuote
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import com.example.domain.validation.DataValidationFailureType
import com.example.domain.validation.MarketDataValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Calendar
import java.util.TimeZone

/**
 * SIGNALORA AI — Complete 16-Scenario Production Verification Suite for DhanHQ API V2.
 *
 * Covers every mandatory test:
 * 1. Valid token
 * 2. Invalid token
 * 3. Expired token
 * 4. WebSocket connection (official URL, batched subscribe, binary Ticker/Quote/Full decoding)
 * 5. WebSocket reconnection (exponential backoff 1s..30s + disconnect codes 805/806/807-809)
 * 6. REST connection (/profile, /marketfeed/quote, /optionchain, /optionchain/expirylist, /charts/intraday)
 * 7. Live LTP validation
 * 8. Option-chain validation (PCR, Max Pain, OI buildup, expiry validation)
 * 9. Greeks validation (bounds sanity, zero fabrication when missing)
 * 10. Instrument mapping validation (official Dhan CSV + verified security IDs + unknown rejection)
 * 11. Market closed (weekend & after-hours IST -> NO TRADE)
 * 12. Stale feed (>180s exchange timestamp -> STALE_DATA -> NO TRADE)
 * 13. Missing data (empty quotes/candles/option chain -> NO TRADE / WAIT)
 * 14. No-trade condition (neutral/conflicting indicators -> WAIT / NO TRADE)
 * 15. Signal calculation (valid live Dhan data -> strictly ONE best actionable signal with Entry/SL/T1/T2/R:R)
 * 16. Order execution prohibition (all Dhan order paths hard-blocked with SecurityException)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DhanProductionIntegrationTest {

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

    private fun bullishCandles(startPrice: Double = 24200.0, step: Double = 9.0, count: Int = 35): List<OhlcCandle> {
        var price = startPrice
        return (1..count).map { idx ->
            val open = price
            price += if (idx % 5 == 0 && idx < count) -step * 0.4 else step
            val high = maxOf(open, price) + step * 0.35
            val low = minOf(open, price) - step * 0.25
            OhlcCandle(
                timestampEpochSec = 1760000000L + idx * 900L,
                open = open,
                high = high,
                low = low,
                close = price,
                volume = 220_000L + if (idx >= count - 3) 420_000L else idx * 6_000L
            )
        }
    }

    private fun sidewaysCandles(center: Double = 24300.0, count: Int = 35): List<OhlcCandle> {
        return (1..count).map { idx ->
            val close = if (idx % 2 == 0) center + 3.0 else center - 3.0
            OhlcCandle(
                timestampEpochSec = 1760000000L + idx * 900L,
                open = center,
                high = center + 8.0,
                low = center - 8.0,
                close = close,
                volume = 120_000L
            )
        }
    }

    // 1. Valid token test
    @Test
    fun `01_validToken_authenticatesWithActiveDataApiSubscription`() {
        val nowMs = istEpoch(2026, Calendar.MAY, 12, 11, 0)
        val profileJson = """
            {
              "dhanClientId": "1100045678",
              "tokenValidity": "2026-05-13 09:00:00",
              "activeSegment": "Equity, Derivative",
              "dataPlan": "Active",
              "dataValidity": "2026-12-31"
            }
        """.trimIndent()
        val verification = DhanMarketDataService.parseDhanProfileResponse(
            httpCode = 200,
            body = profileJson,
            latencyMs = 44L,
            nowEpochMs = nowMs
        )
        assertTrue(verification.ok)
        assertEquals(DhanAuthState.AUTHENTICATED_DATA_ACTIVE, verification.authState)
        assertTrue(verification.hasActiveDataApiSubscription)
        assertEquals("1100045678", verification.dhanClientId)
        assertEquals("LIVE_AUTHENTICATED", verification.code)
    }

    // 2. Invalid token test (and Trading API without active Data API subscription)
    @Test
    fun `02_invalidToken_andInactiveDataApiSubscription_areRejectedHonestly`() {
        val invalid = DhanMarketDataService.parseDhanProfileResponse(
            httpCode = 403,
            body = """{"errorCode":"DH-902","errorMessage":"Invalid client credentials"}""",
            latencyMs = 31L
        )
        assertFalse(invalid.ok)
        assertEquals(DhanAuthState.INVALID_TOKEN, invalid.authState)
        assertEquals("AUTHENTICATION_FAILED", invalid.code)
        assertFalse(invalid.hasActiveDataApiSubscription)

        // Trading API active but Dhan Data API plan Inactive MUST NOT pass
        val nowMs = istEpoch(2026, Calendar.MAY, 12, 11, 0)
        val noDataPlan = DhanMarketDataService.parseDhanProfileResponse(
            httpCode = 200,
            body = """
                {
                  "dhanClientId": "1100045678",
                  "tokenValidity": "2026-05-13 09:00:00",
                  "activeSegment": "Equity",
                  "dataPlan": "Inactive"
                }
            """.trimIndent(),
            latencyMs = 38L,
            nowEpochMs = nowMs
        )
        assertFalse(noDataPlan.ok)
        assertEquals(DhanAuthState.AUTHENTICATED_DATA_PLAN_INACTIVE, noDataPlan.authState)
        assertEquals("DATA_API_SUBSCRIPTION_REQUIRED", noDataPlan.code)
        assertFalse(noDataPlan.hasActiveDataApiSubscription)
    }

    // 3. Expired token test
    @Test
    fun `03_expiredToken_detectedFromHttp401AndPastTokenValidity_andSurfacedAsTokenExpired`() {
        val nowMs = istEpoch(2026, Calendar.MAY, 12, 11, 0)

        val err401 = DhanMarketDataService.parseDhanProfileResponse(
            httpCode = 401,
            body = """{"errorCode":"DH-901","errorMessage":"Access token expired"}""",
            latencyMs = 29L,
            nowEpochMs = nowMs
        )
        assertFalse(err401.ok)
        assertEquals(DhanAuthState.TOKEN_EXPIRED, err401.authState)
        assertEquals("TOKEN_EXPIRED", err401.code)

        val pastValidity = DhanMarketDataService.parseDhanProfileResponse(
            httpCode = 200,
            body = """
                {
                  "dhanClientId": "1100045678",
                  "tokenValidity": "2026-05-12 08:00:00",
                  "dataPlan": "Active"
                }
            """.trimIndent(),
            latencyMs = 35L,
            nowEpochMs = nowMs
        )
        assertFalse(pastValidity.ok)
        assertEquals(DhanAuthState.TOKEN_EXPIRED, pastValidity.authState)

        val dashboard = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = IndependentMarketProvider.DHAN_HQ_LIVE.id,
            endpointConfigured = true,
            telemetry = ProviderTelemetry(
                providerMode = "DHAN",
                endpointConfigured = true,
                totalRequests = 1,
                failedRequests = 1,
                lastLatencyMs = 29L,
                rateLimitRemaining = "N/A",
                lastUpdatedIst = IndianMarketClock.formatIstShort(nowMs),
                connectionStatus = "TOKEN EXPIRED",
                lastError = "TOKEN_EXPIRED (HTTP 401)"
            ),
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = nowMs
        )
        assertEquals(FeedConnectionStatus.TOKEN_EXPIRED, dashboard.connectionStatus)
    }

    // 4. WebSocket connection test (URL, batched subscribe frames, official little-endian binary packet decoding)
    @Test
    fun `04_webSocketConnection_buildsOfficialSubscribeFramesAndDecodesBinaryTickerAndFullPackets`() {
        val master = InstrumentMasterRepository()
        val manager = DhanWebSocketManager(instrumentMasterRepository = master)
        val nowMs = istEpoch(2026, Calendar.MAY, 12, 11, 20)
        val nowSec = (nowMs / 1000L).toInt()

        val frames = DhanWebSocketManager.buildSubscribeFrames(
            symbols = listOf("NIFTY50", "BANKNIFTY", "FINNIFTY", "SENSEX", "RELIANCE"),
            instrumentMasterRepository = master,
            requestCode = DhanWebSocketManager.DHAN_REQUEST_SUBSCRIBE_FULL
        )
        assertEquals(1, frames.size)
        assertTrue(frames.first().contains("\"RequestCode\":21"))
        assertTrue(frames.first().contains("\"SecurityId\":\"13\""))
        assertTrue(frames.first().contains("\"SecurityId\":\"25\""))

        // Build official DhanHQ V2 little-endian Ticker packet (Code 2, 16 bytes):
        // [0]=2 (code), [1..2]=16 (len), [3]=0 (IDX_I), [4..7]=13 (NIFTY50), [8..11]=24485.25f (LTP), [12..15]=LTT
        val tickerBuf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .put(2.toByte())
            .putShort(16.toShort())
            .put(0.toByte())
            .putInt(13)
            .putFloat(24485.25f)
            .putInt(nowSec - 1)
            .array()

        val decoded = manager.ingestDhanBinaryPacket(tickerBuf, nowEpochMs = nowMs)
        assertNotNull(decoded)
        assertEquals("NIFTY50", decoded!!.symbol)
        assertEquals(24485.25, decoded.ltp, 0.05)
        assertEquals((nowSec - 1).toLong(), decoded.exchangeTimestampEpochSec)

        // Build official DhanHQ V2 little-endian Full packet (Code 8, 62+ bytes) for BANKNIFTY (25)
        val fullBuf = ByteBuffer.allocate(162).order(ByteOrder.LITTLE_ENDIAN)
            .put(8.toByte())
            .putShort(162.toShort())
            .put(0.toByte())
            .putInt(25)
            .putFloat(51920.5f) // LTP @8
            .putShort(15.toShort()) // LTQ @12
            .putInt(nowSec - 1) // LTT @14
            .putFloat(51810.0f) // ATP @18
            .putInt(950_000) // Volume @22
            .putInt(420_000) // Total Sell Qty @26
            .putInt(580_000) // Total Buy Qty @30
            .putInt(125_000) // OI @34
            .putInt(130_000) // Day High OI @38
            .putInt(110_000) // Day Low OI @42
            .putFloat(51700.0f) // Open @46
            .putFloat(51650.0f) // Close @50
            .putFloat(51980.0f) // High @54
            .putFloat(51620.0f) // Low @58
            // Depth level 1 (20 bytes starting @62): bidQty(4), askQty(4), bidOrd(2), askOrd(2), bidPrice(4), askPrice(4)
            .putInt(2400)
            .putInt(1800)
            .putShort(12.toShort())
            .putShort(9.toShort())
            .putFloat(51919.5f)
            .putFloat(51921.0f)
            .array()

        val fullDecoded = manager.ingestDhanBinaryPacket(fullBuf, nowEpochMs = nowMs)
        assertNotNull(fullDecoded)
        assertEquals("BANKNIFTY", fullDecoded!!.symbol)
        assertEquals(51920.5, fullDecoded.ltp, 0.05)
        assertEquals(580_000L, fullDecoded.buyQuantity)
        assertEquals(420_000L, fullDecoded.sellQuantity)
        assertEquals(51919.5, fullDecoded.bid!!, 0.05)
        assertEquals(51921.0, fullDecoded.ask!!, 0.05)
    }

    // 5. WebSocket reconnection test
    @Test
    fun `05_webSocketReconnection_computesExponentialBackoffAndDecodesDisconnectCodes`() {
        assertEquals(1L, DhanWebSocketManager.computeBackoffSeconds(1))
        assertEquals(2L, DhanWebSocketManager.computeBackoffSeconds(2))
        assertEquals(4L, DhanWebSocketManager.computeBackoffSeconds(3))
        assertEquals(8L, DhanWebSocketManager.computeBackoffSeconds(4))
        assertEquals(16L, DhanWebSocketManager.computeBackoffSeconds(5))
        assertEquals(30L, DhanWebSocketManager.computeBackoffSeconds(6))
        assertEquals(30L, DhanWebSocketManager.computeBackoffSeconds(10))

        // Disconnect packet code 50 with reason 807 (token expired) marks AUTH_FAILED / TOKEN_EXPIRED
        val manager = DhanWebSocketManager()
        val discBuf = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN)
            .put(50.toByte())
            .putShort(10.toShort())
            .put(0.toByte())
            .putInt(0)
            .putShort(807.toShort())
            .array()
        val discTick = manager.ingestDhanBinaryPacket(discBuf)
        assertNull(discTick)
        assertEquals(WebSocketFeedState.AUTH_FAILED, manager.connectionState.value)
        assertTrue(manager.metrics.value.lastError.orEmpty().contains("TOKEN_EXPIRED"))
    }

    // 6. REST connection & response parsing test
    @Test
    fun `06_restConnection_unconfiguredReturnsConnectionNotConfiguredAndParsersDecodeOfficialPayloads`() {
        val service = DhanMarketDataService()
        val unconfigured = service.verifyProfileAndSubscription(
            restBaseUrl = DhanMarketDataService.OFFICIAL_DHAN_REST_URL,
            clientId = "",
            accessToken = ""
        )
        assertFalse(unconfigured.ok)
        assertEquals(DhanAuthState.NOT_CONFIGURED, unconfigured.authState)
        assertEquals("CONNECTION_NOT_CONFIGURED", unconfigured.code)

        val expiries = DhanMarketDataService.parseDhanExpiryListResponse(
            """{"data":["2026-05-28","2026-05-21","2026-06-25"]}"""
        )
        assertEquals(listOf("2026-05-21", "2026-05-28", "2026-06-25"), expiries)

        val candles = DhanMarketDataService.parseDhanCandlesResponse(
            """{"open":[100.0,101.0],"high":[102.0,103.0],"low":[99.0,100.5],"close":[101.0,102.5],"volume":[1000,1500],"timestamp":[1760000000,1760000900]}"""
        )
        assertEquals(2, candles.size)
        assertEquals(102.5, candles.last().close, 0.01)
    }

    // 7. Live LTP validation test
    @Test
    fun `07_liveLtpValidation_acceptsValidQuoteAndRejectsZeroInvertedAndMissingTimestamp`() {
        val openMs = istEpoch(2026, Calendar.MAY, 12, 11, 25)
        val openSec = openMs / 1000L
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!

        val validQuote = MarketQuote(
            instrument = nifty,
            lastPrice = 24450.0,
            open = 24300.0,
            high = 24480.0,
            low = 24280.0,
            previousClose = 24290.0,
            volume = 850_000L,
            changePercent = 0.66,
            exchangeTimestampEpochSec = openSec - 3,
            exchangeTimestampIst = IndianMarketClock.formatIstShort(openMs),
            fetchedAtIst = IndianMarketClock.formatIstShort(openMs),
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "DhanHQ API v2 (NSE)",
            bestBidPrice = 24449.5,
            bestAskPrice = 24450.5
        )
        assertTrue(MarketDataValidator.validateLiveQuote(validQuote, openMs).isEmpty())

        val invalidZero = validQuote.copy(lastPrice = 0.0)
        assertTrue(MarketDataValidator.validateLiveQuote(invalidZero, openMs).any { it.type == DataValidationFailureType.INCONSISTENT_PRICES })

        val invertedOhlc = validQuote.copy(high = 24100.0, low = 24300.0)
        assertTrue(MarketDataValidator.validateLiveQuote(invertedOhlc, openMs).any { it.type == DataValidationFailureType.INCONSISTENT_PRICES })

        val invertedDepth = validQuote.copy(bestBidPrice = 24460.0, bestAskPrice = 24450.0)
        assertTrue(MarketDataValidator.validateLiveQuote(invertedDepth, openMs).any { it.type == DataValidationFailureType.INCONSISTENT_PRICES })

        val missingTs = validQuote.copy(exchangeTimestampEpochSec = null)
        assertTrue(MarketDataValidator.validateLiveQuote(missingTs, openMs).any { it.type == DataValidationFailureType.STALE_DATA })
    }

    // 8. Option-chain validation test
    @Test
    fun `08_optionChainValidation_computesPcrMaxPainBuildupAndRejectsInvalidExpiry`() {
        val openMs = istEpoch(2026, Calendar.MAY, 12, 11, 25)
        val openSec = openMs / 1000L
        val nowIst = IndianMarketClock.formatIstShort(openMs)

        val ocJson = """
            {
              "data": {
                "last_price": 24400.0,
                "oc": {
                  "24350": {
                    "ce": {"last_price": 180.0, "oi": 150000, "previous_oi": 140000, "volume": 65000, "implied_volatility": 14.0, "top_bid_price": 179.5, "top_ask_price": 180.5, "greeks": {"delta": 0.62, "gamma": 0.0011, "theta": -10.5, "vega": 8.5}},
                    "pe": {"last_price": 95.0, "oi": 420000, "previous_oi": 310000, "volume": 120000, "implied_volatility": 14.8, "top_bid_price": 94.5, "top_ask_price": 95.5, "greeks": {"delta": -0.38, "gamma": 0.0011, "theta": -9.8, "vega": 8.4}}
                  },
                  "24400": {
                    "ce": {"last_price": 140.0, "oi": 240000, "previous_oi": 225000, "volume": 95000, "implied_volatility": 14.2, "top_bid_price": 139.5, "top_ask_price": 140.5, "greeks": {"delta": 0.52, "gamma": 0.0013, "theta": -11.4, "vega": 9.1}},
                    "pe": {"last_price": 132.0, "oi": 360000, "previous_oi": 280000, "volume": 115000, "implied_volatility": 14.9, "top_bid_price": 131.5, "top_ask_price": 132.5, "greeks": {"delta": -0.48, "gamma": 0.0013, "theta": -11.0, "vega": 9.0}}
                  }
                }
              }
            }
        """.trimIndent()

        val chain = DhanMarketDataService.parseDhanOptionChainResponse(
            symbol = "NIFTY50",
            expiryDate = "2026-05-28",
            fallbackSpot = 24400.0,
            jsonBody = ocJson,
            nowIst = nowIst,
            nowEpochSec = openSec
        )
        assertTrue(MarketDataValidator.validateOptionChain(chain, openMs).isEmpty())

        val ocRepo = OptionChainRepository(DhanMarketDataService(), InstrumentMasterRepository())
        val summary = ocRepo.computeAnalyticsSummary(chain)
        assertTrue(summary.isDataComplete)
        assertNotNull(summary.pcr)
        assertTrue(summary.pcr!! > 1.5)
        assertNotNull(summary.maxPainStrike)
        assertEquals(24400.0, summary.highestCallOiStrike!!, 0.01)
        assertEquals(24350.0, summary.highestPutOiStrike!!, 0.01)
        assertEquals(BuildupType.LONG_BUILDUP, chain.buildupSummary)

        val expiredChain = chain.copy(expiryDateIst = "2025-01-01")
        assertTrue(MarketDataValidator.validateOptionChain(expiredChain, openMs).any { it.type == DataValidationFailureType.INVALID_EXPIRY })
    }

    // 9. Greeks validation test
    @Test
    fun `09_greeksValidation_acceptsValidGreeksRejectsOutOfBoundsAndNeverFabricatesMissing`() {
        val validStrike = OptionChainStrike(
            strikePrice = 24400.0,
            callLtp = 140.0, callOi = 200_000L, callChangeOi = 15_000L, callVolume = 90_000L,
            callIv = 14.2, callBid = 139.5, callAsk = 140.5,
            putLtp = 130.0, putOi = 250_000L, putChangeOi = 25_000L, putVolume = 85_000L,
            putIv = 14.8, putBid = 129.5, putAsk = 130.5,
            callDelta = 0.52, callGamma = 0.0013, callTheta = -11.2, callVega = 9.0,
            putDelta = -0.48, putGamma = 0.0013, putTheta = -10.9, putVega = 9.0,
            greeksSource = GreeksSource.PROVIDER_SUPPLIED
        )
        assertTrue(MarketDataValidator.validateGreeks(validStrike).isEmpty())

        val brokenGreeks = validStrike.copy(callDelta = 1.8, putDelta = 0.4, callGamma = -0.01, callVega = -2.0)
        val greekIssues = MarketDataValidator.validateGreeks(brokenGreeks)
        assertTrue(greekIssues.size >= 4)

        // Missing Greeks in Dhan payload stay null with GreeksSource.UNAVAILABLE (never fabricated)
        val noGreeksChain = DhanMarketDataService.parseDhanOptionChainResponse(
            symbol = "NIFTY50",
            expiryDate = "2026-05-28",
            fallbackSpot = 24400.0,
            jsonBody = """{"data":{"last_price":24400.0,"oc":{"24400":{"ce":{"last_price":140.0,"oi":10000},"pe":{"last_price":130.0,"oi":12000}}}}}""",
            nowIst = "12 May 2026, 11:25 IST"
        )
        assertEquals(GreeksSource.UNAVAILABLE, noGreeksChain.greeksSource)
        assertNull(noGreeksChain.strikes.first().callDelta)
        assertNull(noGreeksChain.strikes.first().putDelta)
    }

    // 10. Instrument mapping validation test
    @Test
    fun `10_instrumentMappingValidation_mapsOfficialDhanIdsParsesCsvAndRejectsUnmappedSymbol`() {
        val repo = InstrumentMasterRepository()
        assertNull(MarketDataValidator.validateInstrumentMapping("NIFTY50", repo))
        assertNull(MarketDataValidator.validateInstrumentMapping("BANKNIFTY", repo))
        assertEquals(13, repo.resolveBySymbol("NIFTY50")?.securityId)
        assertEquals(25, repo.resolveBySymbol("BANKNIFTY")?.securityId)

        val unknownIssue = MarketDataValidator.validateInstrumentMapping("NON_EXISTENT_TICKER_XYZ", repo)
        assertNotNull(unknownIssue)
        assertEquals(DataValidationFailureType.INSTRUMENT_MAPPING_FAILED, unknownIssue!!.type)

        val sampleDhanCsv = """
            SEM_EXM_EXCH_ID,SEM_SEGMENT,SEM_SMST_SECURITY_ID,SEM_INSTRUMENT_NAME,SEM_TRADING_SYMBOL,SEM_CUSTOM_SYMBOL,SEM_LOT_UNITS,SEM_TICK_SIZE,SEM_EXPIRY_DATE,SEM_STRIKE_PRICE,SEM_OPTION_TYPE
            NSE,D,54321,OPTIDX,NIFTY-May2026-24400-CE,NIFTY 24400 CE,75,0.05,2026-05-28,24400,CE
            NSE,E,2885,EQUITY,RELIANCE-EQ,RELIANCE,1,0.05,,0,XX
        """.trimIndent()
        val syncReport = repo.ingestCsv(sampleDhanCsv)
        assertEquals(2, syncReport.totalRecords)
        assertEquals(75, repo.getVerifiedLotSize("NIFTY50"))
        assertTrue(repo.getAvailableExpiries("NIFTY50").contains("2026-05-28"))
    }

    // 11. Market closed test
    @Test
    fun `11_marketClosed_blocksActionableSignalsAndForcesNoTrade`() {
        val saturdayMs = istEpoch(2026, Calendar.MAY, 9, 11, 30)
        val master = InstrumentMasterRepository()
        val report = MarketDataValidator.runFullValidation(
            isNetworkOnline = true,
            isConnectionConfigured = true,
            profileVerification = DhanProfileVerification(true, DhanAuthState.AUTHENTICATED_DATA_ACTIVE, "LIVE_AUTHENTICATED", "OK", 30L, hasActiveDataApiSubscription = true),
            telemetry = ProviderTelemetry("DHAN", true, 1, 0, 30L, "LIVE", IndianMarketClock.formatIstShort(saturdayMs), "CONNECTED", null),
            webSocketMetrics = WebSocketFeedMetrics(state = WebSocketFeedState.LIVE_CONNECTED, ticksReceivedCount = 5L),
            quotes = emptyList(),
            optionChains = emptyMap(),
            instrumentMasterRepository = master,
            nowEpochMillis = saturdayMs
        )
        assertFalse(report.isValidForActionableSignals)
        assertTrue(report.blockingIssues.any { it.type == DataValidationFailureType.MARKET_CLOSED })

        val best = BestSignalSelector.selectBestOpportunity(
            validationReport = report,
            quotes = emptyList(),
            optionChains = emptyMap(),
            nowEpochMillis = saturdayMs
        )
        assertEquals(BestSignalAction.NO_TRADE, best.action)
    }

    // 12. Stale feed test
    @Test
    fun `12_staleFeed_blocksSignalsWhenExchangeTimestampExceeds180Seconds`() {
        val openMs = istEpoch(2026, Calendar.MAY, 12, 11, 30)
        val openSec = openMs / 1000L
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val staleQuote = MarketQuote(
            instrument = nifty,
            lastPrice = 24400.0,
            open = 24300.0,
            high = 24450.0,
            low = 24290.0,
            previousClose = 24300.0,
            volume = 400_000L,
            changePercent = 0.41,
            exchangeTimestampEpochSec = openSec - 320L,
            exchangeTimestampIst = IndianMarketClock.formatIstShort((openSec - 320L) * 1000L),
            fetchedAtIst = IndianMarketClock.formatIstShort(openMs),
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "DhanHQ API v2 (NSE)",
            candles = bullishCandles()
        )
        val master = InstrumentMasterRepository()
        val report = MarketDataValidator.runFullValidation(
            isNetworkOnline = true,
            isConnectionConfigured = true,
            profileVerification = DhanProfileVerification(true, DhanAuthState.AUTHENTICATED_DATA_ACTIVE, "LIVE_AUTHENTICATED", "OK", 30L, hasActiveDataApiSubscription = true),
            telemetry = ProviderTelemetry("DHAN", true, 2, 0, 30L, "LIVE", IndianMarketClock.formatIstShort(openMs), "CONNECTED", null),
            webSocketMetrics = WebSocketFeedMetrics(state = WebSocketFeedState.LIVE_CONNECTED, ticksReceivedCount = 10L),
            quotes = listOf(staleQuote),
            optionChains = emptyMap(),
            instrumentMasterRepository = master,
            nowEpochMillis = openMs
        )
        assertFalse(report.isValidForActionableSignals)
        assertTrue(report.blockingIssues.any { it.type == DataValidationFailureType.STALE_DATA })

        val best = BestSignalSelector.selectBestOpportunity(
            validationReport = report,
            quotes = listOf(staleQuote),
            optionChains = emptyMap(),
            nowEpochMillis = openMs
        )
        assertEquals(BestSignalAction.NO_TRADE, best.action)
    }

    // 13. Missing data test
    @Test
    fun `13_missingData_neverFabricatesIndicatorsOrActionableSignals`() {
        val openMs = istEpoch(2026, Calendar.MAY, 12, 11, 30)
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val emptyQuote = MarketQuote(
            instrument = nifty,
            lastPrice = null,
            open = null,
            high = null,
            low = null,
            previousClose = null,
            volume = null,
            changePercent = null,
            exchangeTimestampEpochSec = null,
            exchangeTimestampIst = "Unavailable",
            fetchedAtIst = IndianMarketClock.formatIstShort(openMs),
            freshness = DataFreshness.UNAVAILABLE,
            sourceLabel = "DhanHQ API v2",
            candles = emptyList()
        )
        val analysis = SignalAnalysisEngine.analyzeInstrument(emptyQuote, null)
        assertEquals(SignalDirectionBias.NEUTRAL, analysis.directionBias)
        assertEquals(0, analysis.totalConfidenceScore)
        assertNull(analysis.indicators)
        assertTrue(analysis.missingDataReasons.isNotEmpty())
    }

    // 14. No-trade condition test
    @Test
    fun `14_noTradeCondition_returnsWaitOrNoTradeOnSidewaysLowConvictionMarket`() {
        val openMs = istEpoch(2026, Calendar.MAY, 12, 11, 30)
        val openSec = openMs / 1000L
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val candles = sidewaysCandles(24300.0)
        val quote = MarketQuote(
            instrument = nifty,
            lastPrice = 24300.0,
            open = 24300.0,
            high = 24308.0,
            low = 24292.0,
            previousClose = 24300.0,
            volume = 120_000L,
            changePercent = 0.0,
            exchangeTimestampEpochSec = openSec - 2,
            exchangeTimestampIst = IndianMarketClock.formatIstShort(openMs),
            fetchedAtIst = IndianMarketClock.formatIstShort(openMs),
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "DhanHQ API v2 (NSE)",
            candles = candles,
            averageTradedPrice = 24300.0,
            buyQuantity = 100_000L,
            sellQuantity = 100_000L
        )
        val validReport = MarketDataValidator.runFullValidation(
            isNetworkOnline = true,
            isConnectionConfigured = true,
            profileVerification = DhanProfileVerification(true, DhanAuthState.AUTHENTICATED_DATA_ACTIVE, "LIVE_AUTHENTICATED", "OK", 25L, hasActiveDataApiSubscription = true),
            telemetry = ProviderTelemetry("DHAN", true, 5, 0, 25L, "LIVE", IndianMarketClock.formatIstShort(openMs), "CONNECTED", null),
            webSocketMetrics = WebSocketFeedMetrics(state = WebSocketFeedState.LIVE_CONNECTED, ticksReceivedCount = 20L),
            quotes = listOf(quote),
            optionChains = emptyMap(),
            instrumentMasterRepository = InstrumentMasterRepository(),
            nowEpochMillis = openMs
        )
        assertTrue(validReport.isValidForActionableSignals)

        val best = BestSignalSelector.selectBestOpportunity(
            validationReport = validReport,
            quotes = listOf(quote),
            optionChains = emptyMap(),
            nowEpochMillis = openMs
        )
        assertFalse(best.action.isActionable)
        assertTrue(best.action == BestSignalAction.WAIT || best.action == BestSignalAction.NO_TRADE)
    }

    // 15. Signal calculation test (5-factor analysis + strictly ONE best BUY CE opportunity)
    @Test
    fun `15_signalCalculation_computesAllFiveFactorsAndSelectsSingleBestActionableSignal`() {
        val openMs = istEpoch(2026, Calendar.MAY, 12, 11, 30)
        val openSec = openMs / 1000L
        val nowIst = IndianMarketClock.formatIstShort(openMs)
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val candles = bullishCandles(24200.0, step = 10.0, count = 35)
        val spot = candles.last().close

        val quote = MarketQuote(
            instrument = nifty,
            lastPrice = spot,
            open = candles.first().open,
            high = spot + 5.0,
            low = candles.first().low,
            previousClose = 24180.0,
            volume = 1_450_000L,
            changePercent = 1.25,
            exchangeTimestampEpochSec = openSec - 1,
            exchangeTimestampIst = nowIst,
            fetchedAtIst = nowIst,
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "DhanHQ API v2 (NSE)",
            candles = candles,
            averageTradedPrice = spot - 60.0,
            buyQuantity = 820_000L,
            sellQuantity = 380_000L,
            bestBidPrice = spot - 0.5,
            bestBidQty = 4500L,
            bestAskPrice = spot + 0.5,
            bestAskQty = 2100L
        )

        val atm = kotlin.math.round(spot / 50.0) * 50.0
        val chain = OptionChainSnapshot(
            underlyingSymbol = "NIFTY50",
            spotPrice = spot,
            expiryDateIst = "2026-05-28",
            pcr = 1.55,
            maxPainStrike = atm,
            indiaVix = 13.5,
            buildupSummary = BuildupType.LONG_BUILDUP,
            strikes = listOf(
                OptionChainStrike(
                    strikePrice = atm,
                    callLtp = 152.0, callOi = 240_000L, callChangeOi = 30_000L, callVolume = 160_000L,
                    callIv = 14.2, callBid = 151.5, callAsk = 152.5,
                    putLtp = 118.0, putOi = 410_000L, putChangeOi = 145_000L, putVolume = 185_000L,
                    putIv = 15.1, putBid = 117.5, putAsk = 118.5,
                    callDelta = 0.54, callGamma = 0.0013, callTheta = -11.0, callVega = 9.2,
                    putDelta = -0.46, putGamma = 0.0013, putTheta = -10.5, putVega = 9.1,
                    callBidQty = 5200L, callAskQty = 3100L, putBidQty = 4800L, putAskQty = 4100L,
                    greeksSource = GreeksSource.PROVIDER_SUPPLIED
                )
            ),
            freshness = DataFreshness.REAL_TIME,
            timestampIst = nowIst,
            statusMessage = "Connected to DhanHQ API v2 Option Chain",
            exchangeTimestampEpochSec = openSec - 2,
            contractLotSize = 75,
            activeContractsCount = 2,
            greeksSource = GreeksSource.PROVIDER_SUPPLIED
        )

        val analysis = SignalAnalysisEngine.analyzeInstrument(quote, chain)
        assertEquals(SignalDirectionBias.BULLISH, analysis.directionBias)
        assertEquals(5, analysis.allFactors.size)
        assertTrue("Expected composite confidence >= 68, got ${analysis.totalConfidenceScore}", analysis.totalConfidenceScore >= 68)
        // Order-flow module explicitly labeled as proxy, never claiming institutional order detection
        assertTrue(analysis.orderFlowProxy.factorName.contains("Proxy", ignoreCase = true))

        val validReport = MarketDataValidator.runFullValidation(
            isNetworkOnline = true,
            isConnectionConfigured = true,
            profileVerification = DhanProfileVerification(true, DhanAuthState.AUTHENTICATED_DATA_ACTIVE, "LIVE_AUTHENTICATED", "OK", 25L, hasActiveDataApiSubscription = true),
            telemetry = ProviderTelemetry("DHAN", true, 5, 0, 25L, "LIVE", nowIst, "CONNECTED", null),
            webSocketMetrics = WebSocketFeedMetrics(state = WebSocketFeedState.LIVE_CONNECTED, ticksReceivedCount = 25L),
            quotes = listOf(quote),
            optionChains = mapOf("NIFTY50" to chain),
            instrumentMasterRepository = InstrumentMasterRepository(),
            nowEpochMillis = openMs
        )
        assertTrue(validReport.isValidForActionableSignals)

        val best = BestSignalSelector.selectBestOpportunity(
            validationReport = validReport,
            quotes = listOf(quote),
            optionChains = mapOf("NIFTY50" to chain),
            timeframe = Timeframe.M15,
            nowEpochMillis = openMs
        )
        assertEquals(BestSignalAction.BUY_CE, best.action)
        assertEquals("NIFTY50", best.instrumentSymbol)
        assertEquals(atm, best.strikePrice!!, 0.01)
        assertNotNull(best.entryZoneLow)
        assertNotNull(best.entryZoneHigh)
        assertNotNull(best.stopLoss)
        assertNotNull(best.target1)
        assertNotNull(best.target2)
        assertTrue(best.stopLoss!! < best.entryZoneLow!!)
        assertTrue(best.target1!! > best.entryZoneHigh!!)
        assertTrue(best.target2!! > best.target1)
        assertTrue((best.riskRewardRatio ?: 0.0) >= 1.5)

        // FeedHealthMonitor reports event-based ~1s cadence transparently
        val masterRepo = InstrumentMasterRepository()
        val health = FeedHealthMonitor.buildReport(
            isNetworkOnline = true,
            isConnectionConfigured = true,
            profileVerification = DhanProfileVerification(true, DhanAuthState.AUTHENTICATED_DATA_ACTIVE, "LIVE_AUTHENTICATED", "OK", 25L, hasActiveDataApiSubscription = true),
            telemetry = ProviderTelemetry("DHAN", true, 5, 0, 25L, "LIVE", nowIst, "CONNECTED", null),
            webSocketMetrics = WebSocketFeedMetrics(state = WebSocketFeedState.LIVE_CONNECTED, ticksReceivedCount = 25L, lastTickEpochMs = openMs - 1000L),
            instrumentSyncReport = masterRepo.getLastSyncReport(),
            quotes = listOf(quote),
            nowEpochMillis = openMs
        )
        assertTrue(health.deliveryNote.contains("~1s"))
        assertTrue(health.isHealthyForLiveTradingResearch)
    }

    // 16. Order execution prohibition test
    @Test
    fun `16_orderExecutionProhibition_permanentlyDisablesAndBlocksAllDhanOrderEndpoints`() {
        assertFalse(OrderExecutionGuard.isOrderExecutionEnabled())
        assertTrue(OrderExecutionGuard.attemptPlaceOrderBlocked().isFailure)

        val blockedPaths = listOf(
            "https://api.dhan.co/v2/orders",
            "https://api.dhan.co/v2/super/orders",
            "https://api.dhan.co/v2/forever/orders",
            "https://api.dhan.co/v2/edis/form",
            "https://api.dhan.co/v2/killswitch",
            "https://api.dhan.co/v2/positions/convert",
            "https://api.dhan.co/v2/sliceorder",
            "https://api.dhan.co/v2/tradebook"
        )
        blockedPaths.forEach { path ->
            var blocked = false
            try {
                OrderExecutionGuard.assertReadOnlyMarketDataPath(path)
            } catch (_: SecurityException) {
                blocked = true
            }
            assertTrue("Expected SecurityException for prohibited path $path", blocked)
        }

        // Read-only market data paths are allowed
        OrderExecutionGuard.assertReadOnlyMarketDataPath("https://api.dhan.co/v2/profile")
        OrderExecutionGuard.assertReadOnlyMarketDataPath("https://api.dhan.co/v2/marketfeed/quote")
        OrderExecutionGuard.assertReadOnlyMarketDataPath("https://api.dhan.co/v2/optionchain")
        OrderExecutionGuard.assertReadOnlyMarketDataPath("https://api.dhan.co/v2/charts/intraday")
    }
}
