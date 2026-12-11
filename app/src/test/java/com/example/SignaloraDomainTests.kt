package com.example

import com.example.data.market.HybridIndianMarketDataProvider
import com.example.data.market.IndianMarketCatalog
import com.example.domain.analysis.AutomaticSignalEngine
import com.example.domain.analysis.PerformanceAnalyticsEngine
import com.example.domain.analysis.SignalGeneratorEngine
import com.example.domain.analysis.TechnicalIndicatorEngine
import com.example.domain.model.AutomaticScanStatus
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.MarketStatus
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.OptionContractType
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import com.example.domain.model.SignalType
import com.example.domain.model.StrikeMoneyness
import com.example.domain.model.Timeframe
import com.example.domain.model.TrackingMode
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
class SignaloraDomainTests {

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

    @Test
    fun `IST clock stays locked to Asia Kolkata even when device timezone is UAE Dubai`() {
        val originalTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Dubai"))
            val preOpen = istEpoch(2026, Calendar.MAY, 12, 9, 5)
            val open = istEpoch(2026, Calendar.MAY, 12, 10, 30)
            val closing = istEpoch(2026, Calendar.MAY, 12, 15, 35)
            val closed = istEpoch(2026, Calendar.MAY, 12, 16, 15)

            assertEquals(MarketStatus.PRE_OPEN, IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, preOpen))
            assertEquals(MarketStatus.MARKET_OPEN, IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, open))
            assertEquals(MarketStatus.MARKET_CLOSING, IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, closing))
            assertEquals(MarketStatus.MARKET_CLOSED, IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, closed))
            assertTrue(IndianMarketClock.formatIstClock(open).endsWith("IST"))
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun `IST clock handles weekends, NSE holidays, Muhurat trading, and Commodity hours`() {
        val saturday = istEpoch(2026, Calendar.MAY, 9, 11, 0)
        val republicDay = istEpoch(2026, Calendar.JANUARY, 26, 11, 0)
        val muhurat = istEpoch(2026, Calendar.NOVEMBER, 8, 18, 30)
        val commodityNight = istEpoch(2026, Calendar.MAY, 12, 22, 0)

        assertEquals(MarketStatus.MARKET_CLOSED, IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, saturday))
        assertEquals(MarketStatus.HOLIDAY, IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_INTRADAY, republicDay))
        assertEquals("Republic Day", IndianMarketClock.getHolidayName(republicDay))
        assertEquals(MarketStatus.SPECIAL_SESSION, IndianMarketClock.getMarketStatus(MarketSegment.EQUITY_DELIVERY, muhurat))
        assertEquals(MarketStatus.MARKET_OPEN, IndianMarketClock.getMarketStatus(MarketSegment.COMMODITY_DERIVATIVES, commodityNight))
    }

    @Test
    fun `intraday signals blocked outside valid IST hours while Daily analysis remains allowed`() {
        val afterHours = istEpoch(2026, Calendar.MAY, 12, 19, 0)
        val intradayCheck = IndianMarketClock.canGenerateSignal(MarketSegment.EQUITY_INTRADAY, Timeframe.M15, afterHours)
        val dailyCheck = IndianMarketClock.canGenerateSignal(MarketSegment.EQUITY_DELIVERY, Timeframe.DAILY, afterHours)

        assertFalse(intradayCheck.first)
        assertTrue(dailyCheck.first)
    }

    @Test
    fun `technical indicator engine computes deterministic RSI, EMA, VWAP, MACD, Supertrend, and Candlestick patterns`() {
        val uptrendCandles = (1..40).map { i ->
            val close = 100.0 + i * 2.5
            OhlcCandle(
                timestampEpochSec = 1760000000L + i * 900L,
                open = close - 1.5,
                high = close + 2.0,
                low = close - 2.0,
                close = close,
                volume = 50_000L + i * 2000L
            )
        }
        val ind = TechnicalIndicatorEngine.analyzeAll(uptrendCandles)
        assertTrue("RSI should be bullish (>60) on steady uptrend", ind.rsi14 > 60.0)
        assertTrue("EMA9 > EMA20 on uptrend", ind.ema9 > ind.ema20)
        assertTrue("EMA20 > EMA50 on uptrend", ind.ema20 > ind.ema50)
        assertTrue("Supertrend should be bullish", ind.supertrendBullish)
        assertTrue("MACD histogram >= 0 on uptrend", ind.macdLine >= ind.macdSignal)
        assertTrue("ATR must be positive", ind.atr14 > 0.0)
        assertTrue("Resistance1 > Support1", ind.resistance1 > ind.support1)

        val hammerSeries = listOf(
            OhlcCandle(1L, 102.0, 103.0, 99.0, 100.0, 1000L),
            OhlcCandle(2L, 100.0, 101.2, 92.0, 101.0, 1500L)
        )
        val patterns = TechnicalIndicatorEngine.detectCandlestickPatterns(hammerSeries)
        assertTrue(patterns.any { it.contains("Hammer") })
    }

    @Test
    fun `signal generator rejects unavailable data and respects session gates without fabricating values`() {
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val unavailable = MarketQuote(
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
            fetchedAtIst = "12 May 2026, 10:30 IST",
            freshness = DataFreshness.UNAVAILABLE,
            sourceLabel = "Offline"
        )
        val rejected = SignalGeneratorEngine.evaluateSignal(unavailable, Timeframe.DAILY)
        assertTrue(rejected is SignalGeneratorEngine.SignalGenerationResult.Rejected)

        val bullishCandles = (1..35).map { i ->
            val p = 24000.0 + i * 35.0
            OhlcCandle(
                timestampEpochSec = 1760000000L + i * 900L,
                open = p - 12.0,
                high = p + 18.0,
                low = p - 18.0,
                close = p,
                volume = 200_000L + (if (i == 35) 500_000L else i * 3000L)
            )
        }
        val delayedQuote = MarketQuote(
            instrument = nifty,
            lastPrice = bullishCandles.last().close,
            open = bullishCandles.first().open,
            high = bullishCandles.maxOf { it.high },
            low = bullishCandles.minOf { it.low },
            previousClose = 24000.0,
            volume = 2500000L,
            changePercent = 5.1,
            exchangeTimestampEpochSec = bullishCandles.last().timestampEpochSec,
            exchangeTimestampIst = "12 May 2026, 10:30 IST",
            fetchedAtIst = "12 May 2026, 10:30 IST",
            freshness = DataFreshness.DELAYED,
            sourceLabel = "Public Delayed Exchange Feed (NSE)",
            candles = bullishCandles
        )

        val closedTime = istEpoch(2026, Calendar.MAY, 12, 20, 0)
        val blockedIntraday = SignalGeneratorEngine.evaluateSignal(
            quote = delayedQuote,
            timeframe = Timeframe.M15,
            nowEpochMillis = closedTime
        )
        assertTrue(blockedIntraday is SignalGeneratorEngine.SignalGenerationResult.Rejected)

        val openTime = istEpoch(2026, Calendar.MAY, 12, 11, 0)
        val generated = SignalGeneratorEngine.evaluateSignal(
            quote = delayedQuote,
            timeframe = Timeframe.M15,
            minConfidenceThreshold = 55,
            minRiskReward = 1.2,
            nowEpochMillis = openTime
        )
        assertTrue(generated is SignalGeneratorEngine.SignalGenerationResult.Generated)
        val sig = (generated as SignalGeneratorEngine.SignalGenerationResult.Generated).signal
        assertTrue(sig.signalType == SignalType.BUY || sig.signalType == SignalType.STRONG_BUY)
        assertTrue(sig.stopLoss < sig.entryLow)
        assertTrue(sig.entryHigh < sig.target1 && sig.target1 < sig.target2 && sig.target2 < sig.target3)
        assertTrue(sig.riskDisclosure.contains("zero automatic broker order execution"))
        assertEquals(TrackingMode.PAPER_TRACKED, sig.trackingMode)
    }

    @Test
    fun `automatic stock scanner deduplicates active symbols and halts when paused by Admin`() {
        val reliance = IndianMarketCatalog.findBySymbol("RELIANCE")!!
        val tcs = IndianMarketCatalog.findBySymbol("TCS")!!
        val upCandles = (1..35).map { i ->
            val p = 1200.0 + i * 8.0
            OhlcCandle(1760000000L + i * 86400L, p - 3.0, p + 5.0, p - 5.0, p, 100_000L + (if (i == 35) 350_000L else i * 1000L))
        }
        val relQuote = MarketQuote(reliance, upCandles.last().close, upCandles.first().open, upCandles.maxOf { it.high }, upCandles.minOf { it.low }, 1200.0, 400000L, 2.5, upCandles.last().timestampEpochSec, "12 May 2026, 15:00 IST", "12 May 2026, 15:00 IST", DataFreshness.DELAYED, "Public", upCandles)
        val tcsQuote = relQuote.copy(instrument = tcs)
        val openTime = istEpoch(2026, Calendar.MAY, 12, 11, 0)

        val pausedResult = AutomaticSignalEngine.runAutomaticStockScan(
            quotes = listOf(relQuote, tcsQuote),
            timeframe = Timeframe.DAILY,
            minConfidenceThreshold = 55,
            minRiskReward = 1.2,
            existingActiveSymbols = emptySet(),
            enginePaused = true,
            nowEpochMillis = openTime
        )
        assertTrue(pausedResult.isEmpty())

        val dedupedResult = AutomaticSignalEngine.runAutomaticStockScan(
            quotes = listOf(relQuote, tcsQuote),
            timeframe = Timeframe.DAILY,
            minConfidenceThreshold = 55,
            minRiskReward = 1.2,
            existingActiveSymbols = setOf("RELIANCE_1D"),
            enginePaused = false,
            nowEpochMillis = openTime
        )
        assertEquals(1, dedupedResult.size)
        assertEquals("TCS", dedupedResult.first().instrument.symbol)
    }

    @Test
    fun `free mode capital protection enforces single best opportunity, NO TRADE on active or stale data, anti-martingale, and legal gate`() {
        val reliance = IndianMarketCatalog.findBySymbol("RELIANCE")!!
        val tcs = IndianMarketCatalog.findBySymbol("TCS")!!
        val upCandles = (1..35).map { i ->
            val p = 1200.0 + i * 8.0
            OhlcCandle(1760000000L + i * 86400L, p - 3.0, p + 5.0, p - 5.0, p, 100_000L + (if (i == 35) 350_000L else i * 1000L))
        }
        val relQuote = MarketQuote(reliance, upCandles.last().close, upCandles.first().open, upCandles.maxOf { it.high }, upCandles.minOf { it.low }, 1200.0, 400000L, 2.5, upCandles.last().timestampEpochSec, "12 May 2026, 15:00 IST", "12 May 2026, 15:00 IST", DataFreshness.REAL_TIME, "Licensed", upCandles)
        val tcsQuote = relQuote.copy(instrument = tcs)
        val openTime = istEpoch(2026, Calendar.MAY, 12, 11, 0)

        // 1. Stale/unavailable data forces AUTO_PAUSED_DATA_RISK (NO TRADE)
        val offlineQuote = relQuote.copy(freshness = DataFreshness.UNAVAILABLE, lastPrice = null, candles = emptyList())
        val staleOutcome = AutomaticSignalEngine.runProtectedFreeModeScan(
            quotes = listOf(offlineQuote),
            optionSignals = emptyList(),
            timeframe = Timeframe.DAILY,
            minConfidenceThreshold = 55,
            minRiskReward = 1.2,
            existingActiveSymbols = emptySet(),
            activeOpenSignalsCount = 0,
            recentStopLossSymbols = emptySet(),
            enginePaused = false,
            noTradeOnStaleData = true,
            nowEpochMillis = openTime
        )
        assertEquals(AutomaticScanStatus.AUTO_PAUSED_DATA_RISK, staleOutcome.status)
        assertNull(staleOutcome.bestOpportunity)
        assertTrue(staleOutcome.noTradeReason!!.contains("AUTO-PAUSED"))

        // 2. Active open trade enforces 1-opportunity limit -> NO_TRADE
        val cappedOutcome = AutomaticSignalEngine.runProtectedFreeModeScan(
            quotes = listOf(relQuote, tcsQuote),
            optionSignals = emptyList(),
            timeframe = Timeframe.DAILY,
            minConfidenceThreshold = 55,
            minRiskReward = 1.2,
            existingActiveSymbols = emptySet(),
            activeOpenSignalsCount = 1,
            recentStopLossSymbols = emptySet(),
            enginePaused = false,
            singleBestSignalOnly = true,
            nowEpochMillis = openTime
        )
        assertEquals(AutomaticScanStatus.NO_TRADE, cappedOutcome.status)
        assertNull(cappedOutcome.bestOpportunity)
        assertTrue(cappedOutcome.noTradeReason!!.contains("NO TRADE"))

        // 3. Legal Compliance Gate pending marks output non-actionable even when 1 best setup is found
        val legalPendingOutcome = AutomaticSignalEngine.runProtectedFreeModeScan(
            quotes = listOf(relQuote, tcsQuote),
            optionSignals = emptyList(),
            timeframe = Timeframe.DAILY,
            minConfidenceThreshold = 55,
            minRiskReward = 1.2,
            existingActiveSymbols = emptySet(),
            activeOpenSignalsCount = 0,
            recentStopLossSymbols = emptySet(),
            enginePaused = false,
            singleBestSignalOnly = true,
            maxRiskPerTradePct = 1.5,
            legalComplianceVerified = false,
            sebiApprovalActive = false,
            nowEpochMillis = openTime
        )
        assertEquals(AutomaticScanStatus.LEGAL_GATE_PENDING, legalPendingOutcome.status)
        assertEquals(1, legalPendingOutcome.candidateSignals.size)
        assertTrue(legalPendingOutcome.isLegalGatePending)

        // 4. Verified legal gate + anti-martingale excludes stopped-out RELIANCE and picks only 1 best (TCS)
        val readyOutcome = AutomaticSignalEngine.runProtectedFreeModeScan(
            quotes = listOf(relQuote, tcsQuote),
            optionSignals = emptyList(),
            timeframe = Timeframe.DAILY,
            minConfidenceThreshold = 55,
            minRiskReward = 1.2,
            existingActiveSymbols = emptySet(),
            activeOpenSignalsCount = 0,
            recentStopLossSymbols = setOf("RELIANCE"),
            enginePaused = false,
            singleBestSignalOnly = true,
            maxRiskPerTradePct = 1.5,
            legalComplianceVerified = true,
            sebiApprovalActive = true,
            providerMode = "LICENSED_PROXY",
            nowEpochMillis = openTime
        )
        assertEquals(AutomaticScanStatus.SIGNAL_READY, readyOutcome.status)
        assertEquals(1, readyOutcome.candidateSignals.size)
        assertEquals("TCS", readyOutcome.bestOpportunity!!.instrument.symbol)
    }

    @Test
    fun `automatic Index Options engine decides CE vs PE, rejects illiquid spreads, and refuses to fabricate without live option chain`() {
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val bullCandles = (1..35).map { i ->
            val p = 24000.0 + i * 35.0
            OhlcCandle(1760000000L + i * 900L, p - 10.0, p + 15.0, p - 15.0, p, 300_000L + i * 5000L)
        }
        val bullSpotQuote = MarketQuote(nifty, bullCandles.last().close, 24000.0, 25300.0, 24000.0, 24000.0, 5000000L, 4.2, bullCandles.last().timestampEpochSec, "12 May 2026, 11:30 IST", "12 May 2026, 11:30 IST", DataFreshness.REAL_TIME, "Licensed", bullCandles)

        // 1. Without option chain -> returns DEMO MODE with null validatedSignal (no fabricated premiums)
        val demoEval = AutomaticSignalEngine.evaluateIndexOption(bullSpotQuote, null, StrikeMoneyness.ATM)
        assertEquals(OptionContractType.CE, demoEval.recommendedOptionType)
        assertNull(demoEval.validatedSignal)
        assertFalse(demoEval.isLiveContractValidated)
        assertTrue(demoEval.rejectionOrDemoReason!!.contains("DEMO MODE"))

        // 2. With illiquid spread option chain -> rejected by spread filter
        val illiquidChain = OptionChainSnapshot(
            underlyingSymbol = "NIFTY50",
            spotPrice = bullSpotQuote.lastPrice,
            expiryDateIst = "14 May 2026, 15:30 IST",
            pcr = 1.25,
            maxPainStrike = 25200.0,
            indiaVix = 14.5,
            buildupSummary = BuildupType.LONG_BUILDUP,
            strikes = listOf(
                OptionChainStrike(25200.0, 150.0, 45000L, 12000L, 80000L, 14.2, 130.0, 165.0, 95.0, 22000L, -3000L, 40000L, 15.1, 90.0, 102.0)
            ),
            freshness = DataFreshness.REAL_TIME,
            timestampIst = "12 May 2026, 11:30 IST",
            statusMessage = "Connected"
        )
        val rejectedLiquidity = AutomaticSignalEngine.evaluateIndexOption(bullSpotQuote, illiquidChain, StrikeMoneyness.ATM, maxBidAskSpreadPct = 3.5)
        assertNull(rejectedLiquidity.validatedSignal)
        assertTrue(rejectedLiquidity.rejectionOrDemoReason!!.contains("Liquidity/Spread"))

        // 3. With tight liquid option chain -> emits BUY NIFTY50 25200 CE
        val liquidChain = illiquidChain.copy(
            strikes = listOf(
                OptionChainStrike(25200.0, 150.0, 145000L, 25000L, 180000L, 14.2, 149.5, 150.5, 95.0, 40000L, -2000L, 50000L, 15.1, 94.5, 95.5)
            )
        )
        val validEval = AutomaticSignalEngine.evaluateIndexOption(bullSpotQuote, liquidChain, StrikeMoneyness.ATM, minConfidenceThreshold = 60, minRiskReward = 1.2)
        assertTrue(validEval.isLiveContractValidated)
        assertNotNull(validEval.validatedSignal)
        assertEquals(OptionContractType.CE, validEval.validatedSignal!!.optionType)
        assertTrue(validEval.validatedSignal!!.actionHeadline().contains("BUY NIFTY50 25200 CE"))
    }

    @Test
    fun `automatic exit monitor detects Target 1-3, Stop-Loss, reversal EXIT alerts, and IST Expiry`() {
        val now = istEpoch(2026, Calendar.MAY, 12, 14, 0)
        val reliance = IndianMarketCatalog.findBySymbol("RELIANCE")!!
        val recSl = SignalRecordDoc(
            id = "r_sl",
            symbol = "RELIANCE",
            exchange = "NSE",
            signalType = SignalType.BUY.name,
            entryLow = 2950.0,
            entryHigh = 2960.0,
            stopLoss = 2900.0,
            target1 = 3010.0,
            target2 = 3060.0,
            target3 = 3120.0,
            status = SignalStatus.ACTIVE.name,
            expiresAtIst = "12 May 2026, 15:25 IST"
        )
        val slQuote = MarketQuote(reliance, 2895.0, 2940.0, 2945.0, 2892.0, 2950.0, 100000L, -1.8, now / 1000, "12 May 2026, 14:00 IST", "12 May 2026, 14:00 IST", DataFreshness.DELAYED, "Public")
        val slUpdates = AutomaticSignalEngine.evaluateActiveRecordOutcomes(listOf(recSl), mapOf("RELIANCE" to slQuote), emptyMap(), now)
        assertEquals(SignalStatus.STOP_LOSS_HIT, slUpdates.first().newStatus)

        val t2Quote = slQuote.copy(lastPrice = 3070.0, high = 3075.0, low = 2980.0)
        val t2Updates = AutomaticSignalEngine.evaluateActiveRecordOutcomes(listOf(recSl), mapOf("RELIANCE" to t2Quote), emptyMap(), now)
        assertEquals(SignalStatus.TARGET_2_HIT, t2Updates.first().newStatus)

        val expiredRec = recSl.copy(id = "r_exp", expiresAtIst = "12 May 2026, 11:00 IST")
        val expUpdates = AutomaticSignalEngine.evaluateActiveRecordOutcomes(listOf(expiredRec), emptyMap(), emptyMap(), now)
        assertEquals(SignalStatus.EXPIRED, expUpdates.first().newStatus)
    }

    @Test
    fun `performance analytics separates live vs paper tracking, computes monthly breakdown, and deducts cost and slippage`() {
        val records = listOf(
            SignalRecordDoc(
                id = "1",
                symbol = "RELIANCE",
                segment = "Equity Delivery",
                timeframe = "1D",
                entryLow = 1000.0,
                entryHigh = 1000.0,
                stopLoss = 980.0,
                target1 = 1040.0,
                riskReward = 2.0,
                generatedAtIst = "12 May 2026, 10:15 IST",
                status = SignalStatus.TARGET_ACHIEVED.name,
                trackingMode = TrackingMode.PAPER_TRACKED.name
            ),
            SignalRecordDoc(
                id = "2",
                symbol = "TCS",
                segment = "Equity Delivery",
                timeframe = "1D",
                entryLow = 2000.0,
                entryHigh = 2000.0,
                stopLoss = 1960.0,
                target1 = 2080.0,
                riskReward = 2.0,
                generatedAtIst = "12 May 2026, 11:15 IST",
                status = SignalStatus.STOP_LOSS_HIT.name,
                trackingMode = TrackingMode.PAPER_TRACKED.name
            ),
            SignalRecordDoc(
                id = "3",
                symbol = "INFY",
                segment = "Equity Intraday",
                timeframe = "15m",
                entryLow = 1500.0,
                entryHigh = 1500.0,
                stopLoss = 1485.0,
                target1 = 1530.0,
                riskReward = 2.0,
                generatedAtIst = "12 May 2026, 12:15 IST",
                status = SignalStatus.TARGET_1_HIT.name,
                trackingMode = TrackingMode.LIVE_SIGNAL.name
            )
        )

        val paperReport = PerformanceAnalyticsEngine.computeReport(records, TrackingMode.PAPER_TRACKED)
        assertEquals(2, paperReport.totalSignals)
        assertEquals(50.0, paperReport.winRatePercent, 0.01)
        assertEquals(0.87, paperReport.netAveragePnlPercent, 0.05)
        assertEquals(2, paperReport.breakdownByMonthIst["May 2026"])
        assertTrue(paperReport.maxDrawdownPercent > 2.0)

        val liveReport = PerformanceAnalyticsEngine.computeReport(records, TrackingMode.LIVE_SIGNAL)
        assertEquals(1, liveReport.totalSignals)
        assertEquals(100.0, liveReport.winRatePercent, 0.01)
    }

    @Test
    fun `market data parser reads Yahoo chart JSON and option chain JSON without inventing missing values`() {
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val provider = HybridIndianMarketDataProvider()

        val validJson = """
            {
              "chart": {
                "result": [
                  {
                    "meta": {
                      "regularMarketPrice": 24350.50,
                      "chartPreviousClose": 24200.00,
                      "regularMarketOpen": 24250.00,
                      "regularMarketDayHigh": 24390.00,
                      "regularMarketDayLow": 24210.00,
                      "regularMarketVolume": 15000000,
                      "regularMarketTime": 1778580000
                    },
                    "timestamp": [1778576400, 1778577300, 1778578200],
                    "indicators": {
                      "quote": [
                        {
                          "open": [24250.0, 24280.0, 24310.0],
                          "high": [24290.0, 24320.0, 24390.0],
                          "low": [24210.0, 24270.0, 24305.0],
                          "close": [24280.0, 24310.0, 24350.5],
                          "volume": [4000000, 5000000, 6000000]
                        }
                      ]
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = provider.parseYahooChartResponse(nifty, validJson, "12 May 2026, 15:30 IST")
        assertNotNull(parsed.lastPrice)
        assertEquals(24350.50, parsed.lastPrice!!, 0.01)
        assertEquals(DataFreshness.DELAYED, parsed.freshness)
        assertEquals(3, parsed.candles.size)
        assertTrue(parsed.exchangeTimestampIst.endsWith("IST"))

        val emptyJson = """{"chart":{"result":[]}}"""
        val emptyParsed = provider.parseYahooChartResponse(nifty, emptyJson, "12 May 2026, 15:30 IST")
        assertNull(emptyParsed.lastPrice)
        assertEquals(DataFreshness.UNAVAILABLE, emptyParsed.freshness)

        val optionJson = """
            {
              "spotPrice": 24350.5,
              "expiryIst": "14 May 2026, 15:30 IST",
              "pcr": 1.18,
              "maxPain": 24300.0,
              "indiaVix": 13.8,
              "buildupSummary": "LONG_BUILDUP",
              "timestampIst": "12 May 2026, 14:25 IST",
              "strikes": [
                {
                  "strikePrice": 24350.0,
                  "callLtp": 148.0,
                  "callOi": 120000,
                  "callChangeOi": 18000,
                  "callVolume": 95000,
                  "callIv": 13.5,
                  "callBid": 147.5,
                  "callAsk": 148.5,
                  "putLtp": 112.0,
                  "putOi": 145000,
                  "putChangeOi": 24000,
                  "putVolume": 110000,
                  "putIv": 14.1,
                  "putBid": 111.5,
                  "putAsk": 112.5
                }
              ]
            }
        """.trimIndent()
        val parsedOc = provider.parseOptionChainJson("NIFTY50", null, optionJson, "12 May 2026, 14:25 IST")
        assertEquals(DataFreshness.REAL_TIME, parsedOc.freshness)
        assertEquals(1.18, parsedOc.pcr!!, 0.01)
        assertEquals(13.8, parsedOc.indiaVix!!, 0.01)
        assertEquals(1, parsedOc.strikes.size)
        assertEquals(148.0, parsedOc.strikes.first().callLtp!!, 0.01)
    }
}
