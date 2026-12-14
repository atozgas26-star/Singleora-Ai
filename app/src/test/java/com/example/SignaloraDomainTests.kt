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
            val p = 1200.0 + i * 3.5
            OhlcCandle(1760000000L + i * 86400L, p - 6.0, p + 12.0, p - 12.0, p, 100_000L + (if (i == 35) 350_000L else i * 1000L))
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
        assertTrue(staleOutcome.isAutoPausedByProtection)
        assertTrue(staleOutcome.noTradeReason!!.contains(AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE))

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
            providerMode = "DHAN",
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

        val evalTime = istEpoch(2026, Calendar.MAY, 12, 11, 30)

        // 1. Without option chain -> blocks live signal with null validatedSignal (no fabricated premiums, no demo mode)
        val noChainEval = AutomaticSignalEngine.evaluateIndexOption(bullSpotQuote, null, StrikeMoneyness.ATM, nowEpochMillis = evalTime)
        assertEquals(OptionContractType.CE, noChainEval.recommendedOptionType)
        assertNull(noChainEval.validatedSignal)
        assertFalse(noChainEval.isLiveContractValidated)
        assertTrue(noChainEval.rejectionOrDemoReason!!.contains("LIVE OPTION CHAIN REQUIRED"))
        assertFalse(noChainEval.rejectionOrDemoReason.contains("DEMO MODE", ignoreCase = true))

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
        val rejectedLiquidity = AutomaticSignalEngine.evaluateIndexOption(bullSpotQuote, illiquidChain, StrikeMoneyness.ATM, maxBidAskSpreadPct = 3.5, nowEpochMillis = evalTime)
        assertNull(rejectedLiquidity.validatedSignal)
        assertTrue(rejectedLiquidity.rejectionOrDemoReason!!.contains("Liquidity/Spread"))

        // 3. With tight liquid option chain -> emits BUY NIFTY50 25200 CE
        val liquidChain = illiquidChain.copy(
            strikes = listOf(
                OptionChainStrike(25200.0, 150.0, 145000L, 25000L, 180000L, 14.2, 149.5, 150.5, 95.0, 40000L, -2000L, 50000L, 15.1, 94.5, 95.5)
            )
        )
        val validEval = AutomaticSignalEngine.evaluateIndexOption(bullSpotQuote, liquidChain, StrikeMoneyness.ATM, minConfidenceThreshold = 60, minRiskReward = 1.2, nowEpochMillis = evalTime)
        assertTrue(validEval.rejectionOrDemoReason ?: "valid", validEval.isLiveContractValidated)
        assertNotNull(validEval.validatedSignal)
        assertEquals(OptionContractType.CE, validEval.validatedSignal!!.optionType)
        assertTrue(validEval.validatedSignal.actionHeadline().contains("BUY NIFTY50 25200 CE"))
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
    fun `performance analytics separates live vs paper tracking, computes monthly and category breakdowns, and deducts cost and slippage`() {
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
        assertEquals(1, paperReport.stopLossHitCount)
        assertEquals(0.87, paperReport.netAveragePnlPercent, 0.05)
        assertEquals(2, paperReport.breakdownByMonthIst["May 2026"])
        assertTrue(paperReport.maxDrawdownPercent > 2.0)

        // Detailed category breakdowns preserve losing signals & compute win/hit rates
        assertEquals(2, paperReport.byInstrumentDetailed.size)
        val tcsStats = paperReport.byInstrumentDetailed.first { it.key == "TCS" }
        assertEquals(1, tcsStats.losses)
        assertEquals(0.0, tcsStats.winRatePercent, 0.01)
        val deliveryStats = paperReport.bySegmentDetailed.first { it.key == "Equity Delivery" }
        assertEquals(2, deliveryStats.total)
        assertEquals(50.0, deliveryStats.winRatePercent, 0.01)
        assertEquals(1, paperReport.byTimeframeDetailed.size)

        val liveReport = PerformanceAnalyticsEngine.computeReport(records, TrackingMode.LIVE_SIGNAL)
        assertEquals(1, liveReport.totalSignals)
        assertEquals(100.0, liveReport.winRatePercent, 0.01)
        assertEquals("15m", liveReport.byTimeframeDetailed.first().key)
    }

    @Test
    fun `market data parser reads DhanHQ quote, candles, and option chain JSON without inventing missing values`() {
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val provider = HybridIndianMarketDataProvider()

        val validDhanQuote = """
            {
              "status": "success",
              "data": {
                "IDX_I": {
                  "13": {
                    "last_price": 24350.50,
                    "volume": 15000000,
                    "last_trade_time": 1778580000,
                    "ohlc": {
                      "open": 24250.00,
                      "high": 24390.00,
                      "low": 24210.00,
                      "close": 24200.00
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val parsed = com.example.data.market.DhanMarketDataService
            .parseDhanQuoteResponse(nifty, "IDX_I", "13", validDhanQuote, "12 May 2026, 15:30 IST")
        assertNotNull(parsed)
        assertEquals(24350.50, parsed!!.lastPrice!!, 0.01)
        assertEquals(DataFreshness.REAL_TIME, parsed.freshness)
        assertTrue(parsed.exchangeTimestampIst.endsWith("IST"))

        val candlesJson = """
            {
              "open": [24250.0, 24280.0, 24310.0],
              "high": [24290.0, 24320.0, 24390.0],
              "low": [24210.0, 24270.0, 24305.0],
              "close": [24280.0, 24310.0, 24350.5],
              "volume": [4000000, 5000000, 6000000],
              "timestamp": [1778576400, 1778577300, 1778578200]
            }
        """.trimIndent()
        val parsedCandles = com.example.data.market.DhanMarketDataService.parseDhanCandlesResponse(candlesJson)
        assertEquals(3, parsedCandles.size)

        val emptyDhanQuote = com.example.data.market.DhanMarketDataService
            .parseDhanQuoteResponse(nifty, "IDX_I", "13", """{"data":{}}""", "12 May 2026, 15:30 IST")
        assertNull(emptyDhanQuote)

        val optionJson = """
            {
              "data": {
                "last_price": 24350.5,
                "oc": {
                  "24350.000000": {
                    "ce": {
                      "last_price": 148.0,
                      "oi": 120000,
                      "previous_oi": 102000,
                      "volume": 95000,
                      "implied_volatility": 13.5,
                      "top_bid_price": 147.5,
                      "top_ask_price": 148.5
                    },
                    "pe": {
                      "last_price": 112.0,
                      "oi": 145000,
                      "previous_oi": 121000,
                      "volume": 110000,
                      "implied_volatility": 14.1,
                      "top_bid_price": 111.5,
                      "top_ask_price": 112.5
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val parsedOc = com.example.data.market.DhanMarketDataService.parseDhanOptionChainResponse(
            symbol = "NIFTY50",
            expiryDate = "2026-05-14",
            fallbackSpot = null,
            jsonBody = optionJson,
            nowIst = "12 May 2026, 14:25 IST"
        )
        assertEquals(DataFreshness.REAL_TIME, parsedOc.freshness)
        assertEquals(1.21, parsedOc.pcr!!, 0.02)
        assertEquals(1, parsedOc.strikes.size)
        assertEquals(148.0, parsedOc.strikes.first().callLtp!!, 0.01)
    }

    @Test
    fun `signal validation engine enforces all 16 pre-publish checks and Risk Guardian rules`() {
        val openTime = istEpoch(2026, Calendar.MAY, 12, 11, 0)
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val bullCandles = (1..30).map { i ->
            val p = 25000.0 + i * 15.0
            OhlcCandle(1760000000L + i * 900L, p - 5.0, p + 8.0, p - 8.0, p, 300_000L + i * 4000L)
        }
        val bearCandles = (1..30).map { i ->
            val p = 25600.0 - i * 15.0
            OhlcCandle(1760000000L + i * 900L, p + 5.0, p + 8.0, p - 8.0, p, 300_000L + i * 4000L)
        }
        val bullInd = TechnicalIndicatorEngine.analyzeAll(bullCandles)
        val bearInd = TechnicalIndicatorEngine.analyzeAll(bearCandles)

        val validQuote = MarketQuote(
            instrument = nifty,
            lastPrice = 25450.0,
            open = 25010.0,
            high = 25460.0,
            low = 25000.0,
            previousClose = 25000.0,
            volume = 4_500_000L,
            changePercent = 1.8,
            exchangeTimestampEpochSec = openTime / 1000L,
            exchangeTimestampIst = "12 May 2026, 10:55 IST",
            fetchedAtIst = "12 May 2026, 11:00 IST",
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "Licensed",
            candles = bullCandles
        )
        val goodStrike = OptionChainStrike(
            strikePrice = 25450.0,
            callLtp = 150.0,
            callOi = 200_000L,
            callChangeOi = 35_000L,
            callVolume = 150_000L,
            callIv = 14.0,
            callBid = 149.5,
            callAsk = 150.5,
            putLtp = 110.0,
            putOi = 180_000L,
            putChangeOi = 10_000L,
            putVolume = 90_000L,
            putIv = 14.5,
            putBid = 109.5,
            putAsk = 110.5
        )
        val validChain = OptionChainSnapshot(
            underlyingSymbol = "NIFTY50",
            spotPrice = 25450.0,
            expiryDateIst = "14 May 2026, 15:30 IST",
            pcr = 1.25,
            maxPainStrike = 25400.0,
            indiaVix = 14.2,
            buildupSummary = BuildupType.LONG_BUILDUP,
            strikes = listOf(goodStrike),
            freshness = DataFreshness.REAL_TIME,
            timestampIst = "12 May 2026, 10:58 IST",
            statusMessage = "Connected"
        )
        val validOptionSignal = com.example.domain.model.TradingSignal(
            id = "OPT_TEST_1",
            instrument = nifty.copy(segment = MarketSegment.INDEX_OPTIONS),
            signalType = SignalType.BUY,
            optionType = OptionContractType.CE,
            strikePrice = 25450.0,
            expiryDateIst = "14 May 2026, 15:30 IST",
            moneyness = StrikeMoneyness.ATM,
            tradingSymbol = "NIFTY50_25450_CE",
            entryLow = 146.0,
            entryHigh = 154.0,
            stopLoss = 110.0,
            target1 = 215.0,
            target2 = 260.0,
            target3 = 310.0,
            riskReward = 1.62,
            confidenceScore = 80,
            timeframe = Timeframe.M15,
            generatedAtIst = "12 May 2026, 11:00 IST",
            expiresAtIst = "12 May 2026, 12:30 IST",
            marketDataTimestampIst = "12 May 2026, 10:58 IST",
            freshness = DataFreshness.REAL_TIME,
            indicators = bullInd,
            technicalExplanation = "Valid CE setup",
            riskDisclosure = AutomaticSignalEngine.OPTIONS_RISK_WARNING
        )

        // Passing audit (16/16)
        val passAudit = com.example.domain.analysis.SignalValidationEngine.validateBeforePublish(
            signal = validOptionSignal,
            spotQuote = validQuote,
            optionChain = validChain,
            matchedStrike = goodStrike,
            nowEpochMillis = openTime
        )
        assertTrue(passAudit.summary + ": " + passAudit.detectedErrors.joinToString { "${it.code}:${it.message}" }, passAudit.passed)
        assertEquals(16, passAudit.checksPassedCount)
        assertTrue(passAudit.detectedErrors.isEmpty())

        // Missing data + Stale option chain
        val missingAudit = com.example.domain.analysis.SignalValidationEngine.validateBeforePublish(
            signal = validOptionSignal,
            spotQuote = null,
            optionChain = validChain.copy(freshness = DataFreshness.DELAYED),
            matchedStrike = goodStrike,
            nowEpochMillis = openTime
        )
        assertFalse(missingAudit.passed)
        assertTrue(missingAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.MISSING_DATA })
        assertTrue(missingAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.STALE_OPTION_CHAIN })

        // Invalid strike, missing expiry, wrong CE/PE vs bearish indicators
        val badContractAudit = com.example.domain.analysis.SignalValidationEngine.validateBeforePublish(
            signal = validOptionSignal.copy(strikePrice = 25413.0, expiryDateIst = "", indicators = bearInd),
            spotQuote = validQuote,
            optionChain = validChain,
            matchedStrike = goodStrike,
            nowEpochMillis = openTime
        )
        assertTrue(badContractAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.INCORRECT_STRIKE })
        assertTrue(badContractAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.INCORRECT_EXPIRY })
        assertTrue(badContractAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.WRONG_CE_PE_DIRECTION })

        // Invalid entry, invalid SL, unrealistic targets, poor R:R
        val badLevelsAudit = com.example.domain.analysis.SignalValidationEngine.validateBeforePublish(
            signal = validOptionSignal.copy(entryLow = 160.0, entryHigh = 150.0, stopLoss = 170.0, target1 = 155.0, target2 = 150.0, target3 = 140.0, riskReward = 0.8),
            spotQuote = validQuote,
            optionChain = validChain,
            matchedStrike = goodStrike,
            nowEpochMillis = openTime
        )
        assertTrue(badLevelsAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.INVALID_ENTRY_PRICE })
        assertTrue(badLevelsAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.INCORRECT_STOP_LOSS })
        assertTrue(badLevelsAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.UNREALISTIC_TARGETS })
        assertTrue(badLevelsAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.POOR_RISK_REWARD })

        // Low liquidity & excessive bid/ask spread
        val illiquidStrike = goodStrike.copy(callVolume = 100L, callOi = 500L, callBid = 100.0, callAsk = 160.0)
        val liqAudit = com.example.domain.analysis.SignalValidationEngine.validateBeforePublish(
            signal = validOptionSignal,
            spotQuote = validQuote,
            optionChain = validChain,
            matchedStrike = illiquidStrike,
            nowEpochMillis = openTime
        )
        assertTrue(liqAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.LOW_LIQUIDITY })
        assertTrue(liqAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.EXCESSIVE_BID_ASK_SPREAD })

        // Duplicate, expired contract, MTF conflict, holiday, invalid IST timestamp, high volatility
        val htfBearQuote = validQuote.copy(lastPrice = 25000.0, candles = bearCandles)
        val holidayTime = istEpoch(2026, Calendar.JANUARY, 26, 11, 0)
        val multiAudit = com.example.domain.analysis.SignalValidationEngine.validateBeforePublish(
            signal = validOptionSignal.copy(
                generatedAtIst = "INVALID_DATE",
                expiresAtIst = "26 Jan 2026, 10:00 IST"
            ),
            spotQuote = validQuote,
            higherTimeframeQuote = htfBearQuote,
            optionChain = validChain,
            matchedStrike = goodStrike,
            existingActiveSymbols = setOf("NIFTY50_25450_CE"),
            nowEpochMillis = holidayTime
        )
        assertTrue(multiAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.DUPLICATE_SIGNAL })
        assertTrue(multiAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.EXPIRED_CONTRACT })
        assertTrue(multiAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.MTF_CONFLICT })
        assertTrue(multiAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.EXCHANGE_HOLIDAY_OR_CLOSED })
        assertTrue(multiAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.INCORRECT_IST_TIMESTAMP })

        val vixAudit = com.example.domain.analysis.SignalValidationEngine.validateBeforePublish(
            signal = validOptionSignal,
            spotQuote = validQuote,
            optionChain = validChain.copy(indiaVix = 36.0),
            matchedStrike = goodStrike,
            nowEpochMillis = openTime
        )
        assertTrue(vixAudit.detectedErrors.any { it.code == com.example.domain.model.ValidationErrorCode.HIGH_VOLATILITY })
    }

    @Test
    fun `next best option insight ranks 5 indices and emits all required dashboard states`() {
        val openTime = istEpoch(2026, Calendar.MAY, 12, 11, 0)
        val closedTime = istEpoch(2026, Calendar.MAY, 12, 20, 0)

        // SCANNING
        val scanning = AutomaticSignalEngine.buildNextBestOptionInsight(emptyList(), isScanning = true, nowEpochMillis = openTime)
        assertEquals(com.example.domain.model.DashboardOptionStatus.SCANNING, scanning.status)

        // MARKET_CLOSED
        val closed = AutomaticSignalEngine.buildNextBestOptionInsight(emptyList(), isScanning = false, nowEpochMillis = closedTime)
        assertEquals(com.example.domain.model.DashboardOptionStatus.MARKET_CLOSED, closed.status)

        // DATA_ERROR
        val dataErrEval = com.example.domain.model.IndexOptionEvaluation(
            indexSymbol = "NIFTY50",
            spotPrice = 25000.0,
            recommendedOptionType = OptionContractType.CE,
            suggestedMoneyness = StrikeMoneyness.ATM,
            suggestedStrike = 25000.0,
            expiryDateIst = "14 May 2026, 15:30 IST",
            confidenceScore = 75,
            validatedSignal = null,
            spotBiasSummary = "Bullish",
            rejectionOrDemoReason = "Missing option chain",
            isLiveContractValidated = false,
            detectedErrors = listOf(
                com.example.domain.model.DetectedSignalError("NIFTY50", com.example.domain.model.ValidationErrorCode.STALE_OPTION_CHAIN, "WARNING", "Missing chain", "12 May 2026, 11:00 IST")
            )
        )
        val dataErr = AutomaticSignalEngine.buildNextBestOptionInsight(listOf(dataErrEval), nowEpochMillis = openTime)
        assertEquals(com.example.domain.model.DashboardOptionStatus.DATA_ERROR, dataErr.status)

        // RISK_REJECTED
        val riskRejEval = dataErrEval.copy(
            detectedErrors = listOf(
                com.example.domain.model.DetectedSignalError("BANKNIFTY", com.example.domain.model.ValidationErrorCode.EXCESSIVE_BID_ASK_SPREAD, "WARNING", "Wide spread", "12 May 2026, 11:00 IST")
            )
        )
        val riskRej = AutomaticSignalEngine.buildNextBestOptionInsight(listOf(riskRejEval), nowEpochMillis = openTime)
        assertEquals(com.example.domain.model.DashboardOptionStatus.RISK_REJECTED, riskRej.status)

        // NO_TRADE
        val neutralEval = dataErrEval.copy(recommendedOptionType = OptionContractType.NONE, detectedErrors = emptyList(), rejectionOrDemoReason = "Mixed")
        val noTrade = AutomaticSignalEngine.buildNextBestOptionInsight(listOf(neutralEval), nowEpochMillis = openTime)
        assertEquals(com.example.domain.model.DashboardOptionStatus.NO_TRADE, noTrade.status)

        // SIGNAL_READY ranking highest contractScore across 5 indices
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val sensex = IndianMarketCatalog.findBySymbol("SENSEX")!!
        val dummyInd = TechnicalIndicatorEngine.analyzeAll((1..20).map { i -> OhlcCandle(i * 60L, 100.0 + i, 102.0 + i, 99.0 + i, 101.0 + i, 10000L) })
        val sigNifty = com.example.domain.model.TradingSignal("s1", nifty, SignalType.BUY, optionType = OptionContractType.CE, strikePrice = 25000.0, expiryDateIst = "14 May 2026, 15:30 IST", tradingSymbol = "NIFTY50_25000_CE", entryLow = 100.0, entryHigh = 105.0, stopLoss = 75.0, target1 = 150.0, target2 = 180.0, target3 = 220.0, riskReward = 1.8, confidenceScore = 76, timeframe = Timeframe.M15, generatedAtIst = "12 May 2026, 11:00 IST", expiresAtIst = "12 May 2026, 12:30 IST", marketDataTimestampIst = "12 May 2026, 10:59 IST", freshness = DataFreshness.REAL_TIME, indicators = dummyInd, technicalExplanation = "Ok", riskDisclosure = "Ok")
        val sigSensex = sigNifty.copy(id = "s2", instrument = sensex, strikePrice = 81000.0, tradingSymbol = "SENSEX_81000_PE", optionType = OptionContractType.PE, confidenceScore = 88)

        val evalNifty = dataErrEval.copy(indexSymbol = "NIFTY50", validatedSignal = sigNifty, isLiveContractValidated = true, contractScore = 820.0, detectedErrors = emptyList())
        val evalSensex = dataErrEval.copy(indexSymbol = "SENSEX", recommendedOptionType = OptionContractType.PE, suggestedStrike = 81000.0, validatedSignal = sigSensex, isLiveContractValidated = true, contractScore = 945.0, detectedErrors = emptyList())
        val ready = AutomaticSignalEngine.buildNextBestOptionInsight(listOf(evalNifty, evalSensex), nowEpochMillis = openTime)
        assertEquals(com.example.domain.model.DashboardOptionStatus.SIGNAL_READY, ready.status)
        assertEquals("SENSEX", ready.indexName)
        assertEquals(OptionContractType.PE, ready.optionType)
        assertEquals(81000.0, ready.strikePrice!!, 0.01)
    }

    @Test
    fun `daily risk status enforces 0_5 pct per signal, 1_0 pct daily cap, and 2 stop-loss pause`() {
        val now = istEpoch(2026, Calendar.MAY, 12, 13, 0)
        val oneRecord = listOf(
            SignalRecordDoc(
                id = "d1",
                symbol = "NIFTY50",
                generatedAtIst = "12 May 2026, 10:30 IST",
                plannedRiskPct = 0.5,
                status = SignalStatus.TARGET_1_HIT.name
            )
        )
        val halfUsed = AutomaticSignalEngine.computeDailyRiskStatus(oneRecord, userCapitalInr = 200_000.0, nowEpochMillis = now)
        assertEquals(1000.0, halfUsed.maxRiskPerSignalInr, 0.01)
        assertEquals(2000.0, halfUsed.maxDailyRiskInr, 0.01)
        assertEquals(0.5, halfUsed.usedDailyRiskPct, 0.01)
        assertFalse(halfUsed.isDailyCapReached)

        val twoRecords = oneRecord + SignalRecordDoc(
            id = "d2",
            symbol = "BANKNIFTY",
            generatedAtIst = "12 May 2026, 11:30 IST",
            plannedRiskPct = 0.5,
            status = SignalStatus.ACTIVE.name
        )
        val capReached = AutomaticSignalEngine.computeDailyRiskStatus(twoRecords, userCapitalInr = 200_000.0, nowEpochMillis = now)
        assertTrue(capReached.isDailyCapReached)
        assertEquals(0.0, capReached.remainingDailyRiskPct, 0.01)

        val twoSlHits = listOf(
            SignalRecordDoc(id = "s1", generatedAtIst = "12 May 2026, 10:00 IST", plannedRiskPct = 0.25, status = SignalStatus.STOP_LOSS_HIT.name),
            SignalRecordDoc(id = "s2", generatedAtIst = "12 May 2026, 10:45 IST", plannedRiskPct = 0.25, status = SignalStatus.STOP_LOSS_HIT.name)
        )
        val slCapReached = AutomaticSignalEngine.computeDailyRiskStatus(twoSlHits, userCapitalInr = 100_000.0, nowEpochMillis = now)
        assertTrue(slCapReached.isDailyCapReached)
        assertEquals(2, slCapReached.stopLossHitsTodayCount)
    }

    @Test
    fun `news event shield pauses on holidays, volatility spikes, high VIX, or owner override without fake headlines`() {
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val calmQuote = MarketQuote(nifty, 25000.0, 24950.0, 25050.0, 24920.0, 24940.0, 100000L, 0.24, 1760000000L, "11 May 2026, 11:00 IST", "11 May 2026, 11:00 IST", DataFreshness.DELAYED, "Public")

        // Calm Monday with empty authorizedEvents -> NORMAL, zero fake headlines
        val monday = istEpoch(2026, Calendar.MAY, 11, 11, 0)
        val calmStatus = com.example.domain.analysis.NewsEventShieldEngine.evaluateEventRisk(
            benchmarkQuotes = listOf(calmQuote),
            indiaVix = 14.0,
            authorizedEvents = emptyList(),
            nowEpochMillis = monday
        )
        assertEquals(com.example.domain.model.NewsEventRiskLevel.NORMAL, calmStatus.riskLevel)
        assertFalse(calmStatus.isPausedForNewSignals)
        assertTrue(calmStatus.activeEvents.isEmpty())
        assertTrue(calmStatus.feedStatusLabel.contains("zero fake headlines"))

        // Republic Day holiday -> HIGH_PAUSE
        val holiday = istEpoch(2026, Calendar.JANUARY, 26, 11, 0)
        val holidayStatus = com.example.domain.analysis.NewsEventShieldEngine.evaluateEventRisk(listOf(calmQuote), nowEpochMillis = holiday)
        assertTrue(holidayStatus.isPausedForNewSignals)
        assertEquals(com.example.domain.model.NewsEventRiskLevel.HIGH_PAUSE, holidayStatus.riskLevel)

        // Union Budget (Feb 1) or Expiry Thursday -> ELEVATED
        val unionBudgetDay = istEpoch(2026, Calendar.FEBRUARY, 1, 11, 0)
        val budgetStatus = com.example.domain.analysis.NewsEventShieldEngine.evaluateEventRisk(listOf(calmQuote), nowEpochMillis = unionBudgetDay)
        assertEquals(com.example.domain.model.NewsEventRiskLevel.ELEVATED, budgetStatus.riskLevel)
        assertTrue(budgetStatus.activeEvents.any { it.category == "UNION_BUDGET" })

        // Unusual >2.8% spot volatility -> HIGH_PAUSE
        val volatileQuote = calmQuote.copy(changePercent = -3.2)
        val volStatus = com.example.domain.analysis.NewsEventShieldEngine.evaluateEventRisk(listOf(volatileQuote), nowEpochMillis = monday)
        assertTrue(volStatus.isPausedForNewSignals)

        // India VIX >= 30 -> HIGH_PAUSE
        val vixStatus = com.example.domain.analysis.NewsEventShieldEngine.evaluateEventRisk(listOf(calmQuote), indiaVix = 31.5, nowEpochMillis = monday)
        assertTrue(vixStatus.isPausedForNewSignals)

        // Owner override force pause -> HIGH_PAUSE
        val ownerPaused = com.example.domain.analysis.NewsEventShieldEngine.evaluateEventRisk(listOf(calmQuote), forcePauseByOwner = true, nowEpochMillis = monday)
        assertTrue(ownerPaused.isPausedForNewSignals)
    }

    @Test
    fun `option signal explainer produces 12 layered points and prints DATA UNAVAILABLE for missing fields`() {
        val now = istEpoch(2026, Calendar.MAY, 12, 11, 15)
        val insight = com.example.domain.model.NextBestOptionInsight(
            status = com.example.domain.model.DashboardOptionStatus.DATA_ERROR,
            indexName = "NIFTY50",
            optionType = OptionContractType.NONE,
            strikePrice = null,
            expiryDateIst = "",
            entryLow = null,
            entryHigh = null,
            stopLoss = null,
            target1 = null,
            target2 = null,
            target3 = null,
            riskReward = null,
            confidenceScore = 0,
            validityIst = "No Active Entry",
            creationTimeIst = "12 May 2026, 11:15 IST",
            marketDataTimestampIst = "12 May 2026, 11:15 IST",
            statusReason = "Live option chain missing.",
            validatedSignal = null,
            selectedEvaluation = null
        )

        val explanation = com.example.domain.analysis.OptionSignalExplainer.buildTwelvePointExplanation(
            insight = insight,
            evaluation = null,
            spotQuote = null,
            eventShieldStatus = null,
            nowEpochMillis = now
        )
        assertEquals(12, explanation.points.size)
        assertTrue(explanation.points.any { it.layer == com.example.domain.model.ExplanationLayer.VERIFIED_DATA })
        assertTrue(explanation.points.any { it.layer == com.example.domain.model.ExplanationLayer.MATHEMATICS })
        assertTrue(explanation.points.any { it.layer == com.example.domain.model.ExplanationLayer.AI_INTERPRETATION })
        assertTrue(explanation.points[6].detail.contains(com.example.domain.analysis.OptionSignalExplainer.UNAVAILABLE))
        assertTrue(explanation.points[7].detail.contains(com.example.domain.analysis.OptionSignalExplainer.UNAVAILABLE))
        assertTrue(explanation.points[11].detail.contains(AutomaticSignalEngine.EXACT_NO_TRADE_MESSAGE))
    }

    @Test
    fun `IST expiry calculator resolves NIFTY Thursday, SENSEX Tuesday, and shifts back on holidays`() {
        // Tuesday 12 May 2026, 11:00 IST -> NIFTY50 Thursday 14 May 2026, SENSEX today 12 May 2026
        val tuesdayMorning = istEpoch(2026, Calendar.MAY, 12, 11, 0)
        assertEquals("14 May 2026, 15:30 IST", IndianMarketClock.getNextExpiryIst("NIFTY50", tuesdayMorning))
        assertEquals("12 May 2026, 15:30 IST", IndianMarketClock.getNextExpiryIst("SENSEX", tuesdayMorning))

        // Thursday 26 Mar 2026 is Shri Ram Navami holiday -> NIFTY50 expiry from Wed 25 Mar afternoon or Mon 23 Mar shifts back to Wed 25 Mar 2026
        val mondayBeforeHoliday = istEpoch(2026, Calendar.MARCH, 23, 11, 0)
        assertEquals("25 Mar 2026, 15:30 IST", IndianMarketClock.getNextExpiryIst("NIFTY50", mondayBeforeHoliday))
    }

    @Test
    fun `chart series calculators emit aligned RSI, MACD, and Supertrend sequences`() {
        val candles = (1..35).map { idx ->
            val p = 1000.0 + idx * 8.0
            OhlcCandle(
                timestampEpochSec = 1760000000L + idx * 300L,
                open = p - 3.0,
                high = p + 6.0,
                low = p - 5.0,
                close = p,
                volume = 80_000L + idx * 1500L
            )
        }
        val closes = candles.map { it.close }
        val rsiSeries = TechnicalIndicatorEngine.calculateRsiSeries(closes, 14)
        val macdSeries = TechnicalIndicatorEngine.calculateMacdSeries(closes)
        val stSeries = TechnicalIndicatorEngine.calculateSupertrendSeries(candles)

        assertEquals(candles.size, rsiSeries.size)
        assertEquals(candles.size, macdSeries.size)
        assertEquals(candles.size, stSeries.size)
        assertTrue(rsiSeries.all { it in 0.0..100.0 })
        assertTrue(rsiSeries.last() > 65.0)
        assertTrue(macdSeries.last().line > 0.0)
        assertTrue(stSeries.last().bullish)
    }
}
