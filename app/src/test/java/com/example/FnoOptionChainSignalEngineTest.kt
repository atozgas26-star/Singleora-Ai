package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.example.data.market.IndianMarketCatalog
import com.example.domain.analysis.FnoOptionChainSignalEngine
import com.example.domain.analysis.FnoSignalAction
import com.example.domain.analysis.StrikeMoneynessTag
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.FeedConnectionDashboardState
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.GreeksSource
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketStatus
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.ui.screens.AiOptionAnalyticsView
import com.example.ui.screens.FnoSingleSignalHeroCard
import com.example.ui.screens.OptionChainTerminalView
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.SignaloraTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FnoOptionChainSignalEngineTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun liveFeedState(status: FeedConnectionStatus = FeedConnectionStatus.LIVE): FeedConnectionDashboardState =
        FeedConnectionDashboardState(
            providerName = "Upstox Authorized Feed (NSE/BSE)",
            connectionStatus = status,
            lastSuccessfulUpdateIst = "12 May 2026, 11:15 IST",
            dataTimestampIst = "12 May 2026, 11:15 IST",
            marketStatus = MarketStatus.MARKET_OPEN,
            optionChainStatus = if (status == FeedConnectionStatus.LIVE) "CONNECTED" else "DISCONNECTED",
            activeContractsCount = 40,
            futuresFeedsReadyCount = 6,
            staleSymbolsCount = 0,
            reconnectAttemptCount = 0,
            rateLimitRemaining = "240/min",
            lastLatencyMs = 45L,
            feedErrors = emptyList()
        )

    private fun bullishCandles(startPrice: Double, step: Double = 6.0): List<OhlcCandle> {
        var price = startPrice
        return (1..35).map { idx ->
            val delta = if (idx % 3 == 0) -step * 0.9 else step
            val open = price
            price += delta
            val high = maxOf(open, price) + step * 0.35
            val low = minOf(open, price) - step * 0.35
            OhlcCandle(
                timestampEpochSec = 1760000000L + idx * 300L,
                open = open,
                high = high,
                low = low,
                close = price,
                volume = 150_000L + idx * 4_000L
            )
        }
    }

    private fun sidewaysCandles(centerPrice: Double): List<OhlcCandle> =
        (1..35).map { idx ->
            val drift = if (idx % 2 == 0) 4.0 else -4.0
            val close = centerPrice + drift
            OhlcCandle(
                timestampEpochSec = 1760000000L + idx * 300L,
                open = centerPrice,
                high = centerPrice + 8.0,
                low = centerPrice - 8.0,
                close = close,
                volume = 90_000L
            )
        }

    private fun buildBullishOptionChain(
        symbol: String,
        spot: Double,
        step: Double = 50.0,
        lotSize: Int = 75,
        wideSpread: Boolean = false
    ): OptionChainSnapshot {
        val atm = kotlin.math.round(spot / step) * step
        val strikes = listOf(atm - step, atm, atm + step).map { k ->
            val isAtm = k == atm
            val ceLtp = if (k < atm) 210.0 else if (isAtm) 150.0 else 95.0
            val spreadHalf = if (wideSpread) 8.0 else 0.75
            OptionChainStrike(
                strikePrice = k,
                callLtp = ceLtp,
                callOi = if (k > atm) 420_000L else 180_000L,
                callChangeOi = 25_000L,
                callVolume = 85_000L,
                callIv = 14.5,
                callBid = ceLtp - spreadHalf,
                callAsk = ceLtp + spreadHalf,
                putLtp = if (k > atm) 205.0 else if (isAtm) 142.0 else 88.0,
                putOi = if (k < atm) 480_000L else 260_000L,
                putChangeOi = 140_000L,
                putVolume = 110_000L,
                putIv = 15.8,
                putBid = 141.0,
                putAsk = 142.5,
                callDelta = 0.54,
                callGamma = 0.0014,
                callTheta = -11.2,
                callVega = 9.4,
                putDelta = -0.46,
                putGamma = 0.0014,
                putTheta = -10.8,
                putVega = 9.3,
                callBidQty = 4_500L,
                callAskQty = 4_800L,
                putBidQty = 5_200L,
                putAskQty = 4_900L,
                greeksSource = GreeksSource.PROVIDER_SUPPLIED
            )
        }
        return OptionChainSnapshot(
            underlyingSymbol = symbol,
            spotPrice = spot,
            expiryDateIst = "2026-05-28",
            pcr = 1.64,
            maxPainStrike = atm,
            indiaVix = 13.8,
            buildupSummary = BuildupType.LONG_BUILDUP,
            strikes = strikes,
            freshness = DataFreshness.REAL_TIME,
            timestampIst = "12 May 2026, 11:15 IST",
            statusMessage = "LIVE",
            contractLotSize = lotSize,
            availableExpiries = listOf("2026-05-28", "2026-06-04"),
            greeksSource = GreeksSource.PROVIDER_SUPPLIED
        )
    }

    @Test
    fun `returns FEED NOT CONNECTED when live feed is unavailable instead of simulating signals`() {
        val bundle = FnoOptionChainSignalEngine.buildDashboardBundle(
            selectedSymbol = "NIFTY50",
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            feedState = liveFeedState(FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED),
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false
        )

        assertFalse(bundle.feedConnected)
        assertEquals(FnoSignalAction.FEED_NOT_CONNECTED, bundle.singleBestSignal.action)
        assertTrue(bundle.singleBestSignal.contractHeadline.contains("FEED NOT CONNECTED"))
    }

    @Test
    fun `selects strictly ONE single best BUY CE signal with T1 T2 T3 and all 7 confirmation pillars passing`() {
        val niftyInst = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val bankInst = IndianMarketCatalog.findBySymbol("BANKNIFTY")!!
        val niftyCandles = bullishCandles(24200.0, 8.0)
        val bankCandles = bullishCandles(51500.0, 15.0)
        val niftySpot = niftyCandles.last().close
        val bankSpot = bankCandles.last().close

        val quotes = listOf(
            MarketQuote(
                instrument = niftyInst,
                lastPrice = niftySpot,
                open = niftySpot - 95.0,
                high = niftySpot + 10.0,
                low = niftySpot - 105.0,
                previousClose = niftySpot - 110.0,
                volume = 450_000L,
                changePercent = 0.85,
                exchangeTimestampEpochSec = 1760015000L,
                exchangeTimestampIst = "12 May 2026, 11:15 IST",
                fetchedAtIst = "12 May 2026, 11:15 IST",
                freshness = DataFreshness.REAL_TIME,
                sourceLabel = "Upstox Authorized Feed",
                candles = niftyCandles
            ),
            MarketQuote(
                instrument = bankInst,
                lastPrice = bankSpot,
                open = bankSpot - 180.0,
                high = bankSpot + 20.0,
                low = bankSpot - 190.0,
                previousClose = bankSpot - 210.0,
                volume = 350_000L,
                changePercent = 0.72,
                exchangeTimestampEpochSec = 1760015000L,
                exchangeTimestampIst = "12 May 2026, 11:15 IST",
                fetchedAtIst = "12 May 2026, 11:15 IST",
                freshness = DataFreshness.REAL_TIME,
                sourceLabel = "Upstox Authorized Feed",
                candles = bankCandles
            )
        )
        val chains = mapOf(
            "NIFTY50" to buildBullishOptionChain("NIFTY50", niftySpot, step = 50.0, lotSize = 75),
            "BANKNIFTY" to buildBullishOptionChain("BANKNIFTY", bankSpot, step = 100.0, lotSize = 30)
        )

        val bundle = FnoOptionChainSignalEngine.buildDashboardBundle(
            selectedSymbol = "NIFTY50",
            quotes = quotes,
            optionChains = chains,
            futuresMap = emptyMap(),
            feedState = liveFeedState(FeedConnectionStatus.LIVE),
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false
        )

        val sig = bundle.singleBestSignal
        assertTrue(sig.feedConnected)
        assertEquals(FnoSignalAction.BUY_CE, sig.action)
        assertEquals(OptionContractType.CE, sig.optionType)
        assertTrue(sig.allSevenPillarsConfirmed)
        assertEquals(7, sig.confirmationPillars.count { it.passed })
        assertNotNull(sig.entryPrice)
        assertNotNull(sig.stopLoss)
        assertNotNull(sig.target1)
        assertNotNull(sig.target2)
        assertNotNull(sig.target3)
        assertTrue(sig.stopLoss!! < sig.entryPrice!!)
        assertTrue(sig.target1!! > sig.entryPrice)
        assertTrue(sig.target2!! > sig.target1)
        assertTrue(sig.target3!! > sig.target2)
        assertEquals(2, sig.evaluatedInstrumentsCount)

        // Verify ITM / ATM / OTM classification for NIFTY option chain
        val atm = bundle.atmStrike!!
        val (atmCe, atmPe) = FnoOptionChainSignalEngine.classifyStrikeMoneyness(atm, atm)
        assertEquals(StrikeMoneynessTag.ATM, atmCe)
        assertEquals(StrikeMoneynessTag.ATM, atmPe)
        val (belowCe, belowPe) = FnoOptionChainSignalEngine.classifyStrikeMoneyness(atm - 50.0, atm)
        assertEquals(StrikeMoneynessTag.ITM, belowCe)
        assertEquals(StrikeMoneynessTag.OTM, belowPe)
        val (aboveCe, abovePe) = FnoOptionChainSignalEngine.classifyStrikeMoneyness(atm + 50.0, atm)
        assertEquals(StrikeMoneynessTag.OTM, aboveCe)
        assertEquals(StrikeMoneynessTag.ITM, abovePe)
    }

    @Test
    fun `returns NO TRADE when liquidity bid ask spread pillar fails`() {
        val niftyInst = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val candles = bullishCandles(24200.0, 8.0)
        val spot = candles.last().close
        val quote = MarketQuote(
            instrument = niftyInst,
            lastPrice = spot,
            open = spot - 90.0,
            high = spot + 10.0,
            low = spot - 100.0,
            previousClose = spot - 105.0,
            volume = 400_000L,
            changePercent = 0.80,
            exchangeTimestampEpochSec = 1760015000L,
            exchangeTimestampIst = "12 May 2026, 11:15 IST",
            fetchedAtIst = "12 May 2026, 11:15 IST",
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "Upstox Authorized Feed",
            candles = candles
        )
        val wideSpreadChain = buildBullishOptionChain("NIFTY50", spot, wideSpread = true)

        val bundle = FnoOptionChainSignalEngine.buildDashboardBundle(
            selectedSymbol = "NIFTY50",
            quotes = listOf(quote),
            optionChains = mapOf("NIFTY50" to wideSpreadChain),
            futuresMap = emptyMap(),
            feedState = liveFeedState(FeedConnectionStatus.LIVE),
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false
        )

        assertEquals(FnoSignalAction.NO_TRADE, bundle.singleBestSignal.action)
        assertFalse(bundle.singleBestSignal.allSevenPillarsConfirmed)
        assertTrue(bundle.singleBestSignal.confirmationPillars.any { it.name == "Liquidity & Spread" && !it.passed })
    }

    @Test
    fun `supports controlled SELL CE option writing when high IV range-bound call writing passes all 7 pillars`() {
        val finInst = IndianMarketCatalog.findBySymbol("FINNIFTY")!!
        val candles = sidewaysCandles(23500.0)
        val spot = candles.last().close
        val quote = MarketQuote(
            instrument = finInst,
            lastPrice = spot,
            open = 23500.0,
            high = 23520.0,
            low = 23480.0,
            previousClose = 23540.0,
            volume = 200_000L,
            changePercent = -0.18,
            exchangeTimestampEpochSec = 1760015000L,
            exchangeTimestampIst = "12 May 2026, 11:15 IST",
            fetchedAtIst = "12 May 2026, 11:15 IST",
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "Upstox Authorized Feed",
            candles = candles
        )
        val strikes = listOf(23400.0, 23500.0, 23600.0).map { k ->
            OptionChainStrike(
                strikePrice = k,
                callLtp = if (k == 23600.0) 115.0 else 160.0,
                callOi = if (k == 23600.0) 480_000L else 180_000L,
                callChangeOi = if (k == 23600.0) 190_000L else 60_000L,
                callVolume = 95_000L,
                callIv = 26.5,
                callBid = if (k == 23600.0) 114.5 else 159.0,
                callAsk = if (k == 23600.0) 115.5 else 160.5,
                putLtp = 110.0,
                putOi = 140_000L,
                putChangeOi = 20_000L,
                putVolume = 40_000L,
                putIv = 24.0,
                putBid = 109.5,
                putAsk = 110.5,
                callDelta = 0.35,
                callGamma = 0.0012,
                callTheta = -14.5,
                callVega = 8.9,
                greeksSource = GreeksSource.PROVIDER_SUPPLIED
            )
        }
        val chain = OptionChainSnapshot(
            underlyingSymbol = "FINNIFTY",
            spotPrice = spot,
            expiryDateIst = "2026-05-26",
            pcr = 0.58,
            maxPainStrike = 23500.0,
            indiaVix = 16.5,
            buildupSummary = BuildupType.SHORT_BUILDUP,
            strikes = strikes,
            freshness = DataFreshness.REAL_TIME,
            timestampIst = "12 May 2026, 11:15 IST",
            statusMessage = "LIVE",
            contractLotSize = 65,
            greeksSource = GreeksSource.PROVIDER_SUPPLIED
        )

        val bundle = FnoOptionChainSignalEngine.buildDashboardBundle(
            selectedSymbol = "FINNIFTY",
            quotes = listOf(quote),
            optionChains = mapOf("FINNIFTY" to chain),
            futuresMap = emptyMap(),
            feedState = liveFeedState(FeedConnectionStatus.LIVE),
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false,
            allowOptionSellingStrategies = true
        )

        assertEquals(FnoSignalAction.SELL_CE, bundle.singleBestSignal.action)
        assertTrue(bundle.singleBestSignal.allSevenPillarsConfirmed)
        assertTrue(bundle.singleBestSignal.stopLoss!! > bundle.singleBestSignal.entryPrice!!)
        assertTrue(bundle.singleBestSignal.target1!! < bundle.singleBestSignal.entryPrice)
    }

    @Test
    fun `OptionChainTerminalView and AiOptionAnalyticsView render institutional dark navy components cleanly`() {
        val niftyInst = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val candles = bullishCandles(24200.0, 8.0)
        val spot = candles.last().close
        val quote = MarketQuote(
            instrument = niftyInst,
            lastPrice = spot,
            open = spot - 95.0,
            high = spot + 10.0,
            low = spot - 105.0,
            previousClose = spot - 110.0,
            volume = 450_000L,
            changePercent = 0.85,
            exchangeTimestampEpochSec = 1760015000L,
            exchangeTimestampIst = "12 May 2026, 11:15 IST",
            fetchedAtIst = "12 May 2026, 11:15 IST",
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "Upstox Authorized Feed",
            candles = candles
        )
        val chain = buildBullishOptionChain("NIFTY50", spot)
        val feed = liveFeedState(FeedConnectionStatus.LIVE)
        val bundle = FnoOptionChainSignalEngine.buildDashboardBundle(
            selectedSymbol = "NIFTY50",
            quotes = listOf(quote),
            optionChains = mapOf("NIFTY50" to chain),
            futuresMap = emptyMap(),
            feedState = feed,
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false
        )

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                OptionChainTerminalView(
                    selectedSymbol = "NIFTY50",
                    selectedExpiry = "2026-05-28",
                    bundle = bundle,
                    optionChain = chain,
                    futures = null,
                    futuresReport = null,
                    feedState = feed,
                    onSelectUnderlying = {},
                    onSelectExpiry = {},
                    onReconnectFeed = {},
                    onSaveSingleBestSignal = {},
                    onAskAiAssistant = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("fno_feed_health_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fno_single_best_signal_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fno_option_chain_list")
            .performScrollToNode(hasTestTag("option_chain_card"))
        composeTestRule.onNodeWithTag("option_chain_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("option_chain_strike_search").assertIsDisplayed()
        composeTestRule.onNodeWithTag("option_greeks_source_badge").assertIsDisplayed()
    }

    @Test
    fun `AiOptionAnalyticsView renders PCR dashboard, OI buildup, IV, Greeks, trend chart and history tracking`() {
        val niftyInst = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val candles = bullishCandles(24200.0, 8.0)
        val spot = candles.last().close
        val quote = MarketQuote(
            instrument = niftyInst,
            lastPrice = spot,
            open = spot - 95.0,
            high = spot + 10.0,
            low = spot - 105.0,
            previousClose = spot - 110.0,
            volume = 450_000L,
            changePercent = 0.85,
            exchangeTimestampEpochSec = 1760015000L,
            exchangeTimestampIst = "12 May 2026, 11:15 IST",
            fetchedAtIst = "12 May 2026, 11:15 IST",
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "Upstox Authorized Feed",
            candles = candles
        )
        val chain = buildBullishOptionChain("NIFTY50", spot)
        val feed = liveFeedState(FeedConnectionStatus.LIVE)
        val bundle = FnoOptionChainSignalEngine.buildDashboardBundle(
            selectedSymbol = "NIFTY50",
            quotes = listOf(quote),
            optionChains = mapOf("NIFTY50" to chain),
            futuresMap = emptyMap(),
            feedState = feed,
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false
        )

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                AiOptionAnalyticsView(
                    selectedSymbol = "NIFTY50",
                    bundle = bundle,
                    selectedQuote = quote,
                    feedState = feed,
                    recentSignals = emptyList(),
                    exitAlerts = emptyList(),
                    onSelectUnderlying = {},
                    onOpenSignalHistory = {},
                    onOpenFullChart = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("fno_ce_pe_analytics_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fno_ai_analytics_list")
            .performScrollToNode(hasTestTag("fno_live_trend_chart_card"))
        composeTestRule.onNodeWithTag("fno_live_trend_chart_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fno_ai_analytics_list")
            .performScrollToNode(hasTestTag("fno_signal_tracking_card"))
        composeTestRule.onNodeWithTag("fno_signal_tracking_card").assertIsDisplayed()
    }
}
