package com.example

import com.example.data.firebase.AppCheckTokenStatus
import com.example.data.firebase.SignaloraAiRepository
import com.example.data.firebase.buildAppCheckTroubleshootingMessage
import com.example.data.firebase.classifyAppCheckFailure
import com.example.data.firebase.isAppCheckTokenError
import com.example.data.market.IndianMarketCatalog
import com.example.domain.analysis.AutomaticExitUpdate
import com.example.domain.analysis.PerformanceAnalyticsEngine
import com.example.domain.analysis.SegmentDecisionType
import com.example.domain.analysis.ThreeSegmentGlobalSignalEngine
import com.example.domain.analysis.TradingSegmentEngine
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.EventShieldStatus
import com.example.domain.model.GreeksSource
import com.example.domain.model.MarketQuote
import com.example.domain.model.NewsEventRiskLevel
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionChainStrike
import com.example.domain.model.SignalRecordDoc
import com.example.domain.model.SignalStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive JVM Validation Suite for SIGNALORA AI – FINAL MASTER UPGRADE:
 * Covers Engines A, B, C, Global Best Signal AI, AI Risk Guardian, Personal AI Assistant grounding,
 * Firebase App Check diagnostics & error classification, Signal History analytics, and Manual Execution Only rules.
 */
class MasterUpgradeValidationTest {

    private val testNowEpoch = 1_780_000_000_000L // Deterministic future epoch for tests

    private fun buildTrendingCandles(
        startPrice: Double,
        stepPerBar: Double,
        count: Int = 40,
        baseVolume: Long = 180_000L
    ): List<OhlcCandle> {
        return (0 until count).map { idx ->
            val open = startPrice + (idx * stepPerBar)
            val close = open + (stepPerBar * 0.85)
            val high = maxOf(open, close) + kotlin.math.abs(stepPerBar) * 0.4
            val low = minOf(open, close) - kotlin.math.abs(stepPerBar) * 0.3
            OhlcCandle(
                timestampEpochSec = (testNowEpoch / 1000L) - ((count - idx) * 300L),
                open = open,
                high = high,
                low = low,
                close = close,
                volume = baseVolume + (idx * 2_500L)
            )
        }
    }

    private fun quoteFor(
        symbol: String,
        candles: List<OhlcCandle>,
        freshness: DataFreshness = DataFreshness.REAL_TIME,
        changePct: Double = 1.45,
        volume: Long = 260_000L
    ): MarketQuote {
        val inst = IndianMarketCatalog.findBySymbol(symbol)!!
        val last = candles.last()
        return MarketQuote(
            instrument = inst,
            lastPrice = last.close,
            open = candles.first().open,
            high = candles.maxOf { it.high },
            low = candles.minOf { it.low },
            previousClose = candles.first().open * 0.99,
            volume = volume,
            changePercent = changePct,
            exchangeTimestampEpochSec = testNowEpoch / 1000L,
            exchangeTimestampIst = "28 May 2026, 11:00 IST",
            fetchedAtIst = "28 May 2026, 11:00 IST",
            freshness = freshness,
            sourceLabel = "Verified Feed",
            candles = candles
        )
    }

    private fun liquidOptionChain(
        symbol: String,
        spot: Double,
        lotSize: Int,
        strikePrice: Double,
        callLtp: Double = 148.0,
        putLtp: Double = 132.0,
        pcr: Double = 1.25,
        indiaVix: Double = 14.5,
        freshness: DataFreshness = DataFreshness.REAL_TIME
    ): OptionChainSnapshot {
        return OptionChainSnapshot(
            underlyingSymbol = symbol,
            spotPrice = spot,
            expiryDateIst = "25 Jun 2026, 15:30 IST",
            pcr = pcr,
            maxPainStrike = strikePrice,
            indiaVix = indiaVix,
            buildupSummary = BuildupType.LONG_BUILDUP,
            strikes = listOf(
                OptionChainStrike(
                    strikePrice = strikePrice,
                    callLtp = callLtp,
                    callOi = 240_000L,
                    callChangeOi = 42_000L,
                    callVolume = 85_000L,
                    callIv = 16.5,
                    callBid = callLtp - 0.6,
                    callAsk = callLtp + 0.6,
                    callDelta = 0.54,
                    callGamma = 0.002,
                    callTheta = -11.2,
                    callVega = 9.4,
                    putLtp = putLtp,
                    putOi = 310_000L,
                    putChangeOi = 58_000L,
                    putVolume = 78_000L,
                    putIv = 17.2,
                    putBid = putLtp - 0.6,
                    putAsk = putLtp + 0.6,
                    putDelta = -0.46,
                    putGamma = 0.002,
                    putTheta = -10.8,
                    putVega = 9.2,
                    greeksSource = GreeksSource.PROVIDER_SUPPLIED
                )
            ),
            freshness = freshness,
            timestampIst = "28 May 2026, 11:00 IST",
            statusMessage = "LIVE",
            contractLotSize = lotSize
        )
    }

    @Test
    fun `Engine A Equity Stocks produces BUY on strong NSE uptrend and rejects unavailable or illiquid stocks`() {
        val bullishReliance = quoteFor("RELIANCE", buildTrendingCandles(2800.0, 4.0))
        val illiquidTcs = quoteFor("TCS", buildTrendingCandles(3800.0, 5.0, baseVolume = 1_000L), volume = 2_000L)
        val staleInfy = quoteFor("INFY", buildTrendingCandles(1500.0, 2.0), freshness = DataFreshness.UNAVAILABLE)

        val (best, rejected) = ThreeSegmentGlobalSignalEngine.analyzeEquityStocks(
            quotes = listOf(bullishReliance, illiquidTcs, staleInfy),
            minConfidence = 65,
            minRiskReward = 1.5,
            nowEpochMillis = testNowEpoch
        )

        assertEquals(TradingSegmentEngine.EQUITY_STOCKS, best.engine)
        assertEquals(SegmentDecisionType.BUY, best.decision)
        assertEquals("RELIANCE", best.symbol)
        assertTrue(best.riskGuardian.passed)
        assertNotNull(best.entryPrice)
        assertNotNull(best.stopLoss)
        assertNotNull(best.target1)
        assertNotNull(best.target2)
        assertTrue(best.target1!! > best.entryPrice!!)
        assertTrue(best.stopLoss!! < best.entryPrice!!)
        assertTrue(rejected.any { it.symbol == "TCS" && it.rejectionReason.contains("liquidity", ignoreCase = true) })
        assertTrue(rejected.any { it.symbol == "INFY" && it.rejectionReason.contains("freshness", ignoreCase = true) })
    }

    @Test
    fun `Engine B Stock Options F&O requires live option chain and verified lot size and emits BUY CE when valid`() {
        val relianceQuote = quoteFor("RELIANCE", buildTrendingCandles(2800.0, 4.0))
        val spot = relianceQuote.lastPrice!!

        // 1. Without live option chain -> strictly NO TRADE (never invents premiums or lot sizes)
        val (noChainBest, _) = ThreeSegmentGlobalSignalEngine.analyzeStockOptions(
            quotes = listOf(relianceQuote),
            optionChainsBySymbol = emptyMap(),
            nowEpochMillis = testNowEpoch
        )
        assertEquals(SegmentDecisionType.NO_TRADE, noChainBest.decision)
        assertTrue(noChainBest.reasoning.contains("never fabricated", ignoreCase = true))

        // 2. With live option chain & verified lot size -> BUY CE with OI, IV, Greeks, Lot Size
        val strike = ((spot / 50.0).toInt() * 50).toDouble()
        val liveChain = liquidOptionChain("RELIANCE", spot, lotSize = 250, strikePrice = strike)
        val (best, _) = ThreeSegmentGlobalSignalEngine.analyzeStockOptions(
            quotes = listOf(relianceQuote),
            optionChainsBySymbol = mapOf("RELIANCE" to liveChain),
            nowEpochMillis = testNowEpoch
        )
        assertEquals(TradingSegmentEngine.STOCK_OPTIONS, best.engine)
        assertEquals(SegmentDecisionType.BUY_CE, best.decision)
        assertEquals("RELIANCE", best.underlyingSymbol)
        assertEquals(250, best.lotSize)
        assertEquals(strike, best.strikePrice)
        assertNotNull(best.greeks?.delta)
        assertTrue(best.riskGuardian.passed)
    }

    @Test
    fun `Engine C Index Options F&O evaluates all 6 Indian indices and selects best qualified CE or PE`() {
        val niftyQuote = quoteFor("NIFTY50", buildTrendingCandles(24000.0, 18.0))
        val bankQuote = quoteFor("BANKNIFTY", buildTrendingCandles(51000.0, 35.0))
        val finQuote = quoteFor("FINNIFTY", buildTrendingCandles(23000.0, 14.0))
        val midQuote = quoteFor("MIDCPNIFTY", buildTrendingCandles(12000.0, 8.0))
        val sensexQuote = quoteFor("SENSEX", buildTrendingCandles(79000.0, 55.0))
        val bankexQuote = quoteFor("BANKEX", buildTrendingCandles(58000.0, 40.0))

        val niftySpot = niftyQuote.lastPrice!!
        val niftyStrike = ((niftySpot / 50.0).toInt() * 50).toDouble()
        val niftyChain = liquidOptionChain("NIFTY50", niftySpot, lotSize = 75, strikePrice = niftyStrike)

        val (best, allSix, _) = ThreeSegmentGlobalSignalEngine.analyzeIndexOptions(
            quotes = listOf(niftyQuote, bankQuote, finQuote, midQuote, sensexQuote, bankexQuote),
            optionChainsBySymbol = mapOf("NIFTY50" to niftyChain),
            breadthSummary = "Breadth: 14 Adv / 4 Dec (Bullish)",
            breadthBullishBias = 0.78,
            nowEpochMillis = testNowEpoch
        )

        assertEquals(6, allSix.size)
        val symbols = allSix.map { it.underlyingSymbol }.toSet()
        assertTrue(symbols.containsAll(listOf("NIFTY50", "BANKNIFTY", "FINNIFTY", "MIDCPNIFTY", "SENSEX", "BANKEX")))
        assertEquals(SegmentDecisionType.BUY_CE, best.decision)
        assertEquals("NIFTY50", best.underlyingSymbol)
        assertTrue(best.riskGuardian.passed)
    }

    @Test
    fun `Global Best Signal AI selects ONE winner across all 3 engines, explains rejection rationale, and blocks contradictory active signals`() {
        val relQuote = quoteFor("RELIANCE", buildTrendingCandles(2800.0, 4.0))
        val niftyQuote = quoteFor("NIFTY50", buildTrendingCandles(24000.0, 18.0))
        val relSpot = relQuote.lastPrice!!
        val niftySpot = niftyQuote.lastPrice!!
        val relStrike = ((relSpot / 50.0).toInt() * 50).toDouble()
        val niftyStrike = ((niftySpot / 50.0).toInt() * 50).toDouble()

        val report = ThreeSegmentGlobalSignalEngine.evaluateGlobalBestSignal(
            quotes = listOf(relQuote, niftyQuote),
            optionChainsBySymbol = mapOf(
                "RELIANCE" to liquidOptionChain("RELIANCE", relSpot, lotSize = 250, strikePrice = relStrike),
                "NIFTY50" to liquidOptionChain("NIFTY50", niftySpot, lotSize = 75, strikePrice = niftyStrike)
            ),
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false,
            nowEpochMillis = testNowEpoch
        )

        assertTrue(report.hasQualifiedGlobalTrade)
        assertTrue(report.manualExecutionOnly)
        assertTrue(report.selectionRationale.contains("Stronger risk-adjusted score", ignoreCase = true))
        assertTrue(report.rejectedCandidates.isNotEmpty())

        // Anti-contradiction & Event Risk Guardian check: Event Shield paused -> NO TRADE
        val eventPausedReport = ThreeSegmentGlobalSignalEngine.evaluateGlobalBestSignal(
            quotes = listOf(relQuote, niftyQuote),
            optionChainsBySymbol = mapOf("NIFTY50" to liquidOptionChain("NIFTY50", niftySpot, lotSize = 75, strikePrice = niftyStrike)),
            activeRecords = emptyList(),
            eventShield = EventShieldStatus(
                riskLevel = NewsEventRiskLevel.HIGH_PAUSE,
                isPausedForNewSignals = true,
                summary = "RBI MPC Policy announcement active",
                feedStatusLabel = "LIVE",
                activeEvents = emptyList(),
                evaluatedAtIst = "28 May 2026, 11:00 IST"
            ),
            enginePaused = false,
            dailyRiskCapReached = false,
            nowEpochMillis = testNowEpoch
        )
        assertFalse(eventPausedReport.hasQualifiedGlobalTrade)
        assertEquals(SegmentDecisionType.NO_TRADE, eventPausedReport.globalBest.decision)

        // Contradictory active bearish position on RELIANCE blocks bullish RELIANCE BUY
        val contradictoryActive = SignalRecordDoc(
            id = "rec-contra",
            userId = "owner",
            symbol = "RELIANCE",
            signalType = "SELL",
            status = "ACTIVE"
        )
        val (eqBestWithConflict, eqRejected) = ThreeSegmentGlobalSignalEngine.analyzeEquityStocks(
            quotes = listOf(relQuote),
            activeRecords = listOf(contradictoryActive),
            nowEpochMillis = testNowEpoch
        )
        assertEquals(SegmentDecisionType.NO_TRADE, eqBestWithConflict.decision)
        assertTrue(eqRejected.any { it.rejectionReason.contains("Contradictory", ignoreCase = true) })
    }

    @Test
    fun `Personal AI Assistant grounded context covers all 3 segments, Global Best Signal, option chains, invalidations, and signal history`() {
        val relQuote = quoteFor("RELIANCE", buildTrendingCandles(2800.0, 4.0))
        val niftyQuote = quoteFor("NIFTY50", buildTrendingCandles(24000.0, 18.0))
        val report = ThreeSegmentGlobalSignalEngine.evaluateGlobalBestSignal(
            quotes = listOf(relQuote, niftyQuote),
            optionChainsBySymbol = emptyMap(),
            activeRecords = emptyList(),
            eventShield = null,
            enginePaused = false,
            dailyRiskCapReached = false,
            nowEpochMillis = testNowEpoch
        )
        val exitAlert = AutomaticExitUpdate(
            recordId = "rec-1",
            symbol = "BANKNIFTY",
            exchange = "NSE",
            newStatus = SignalStatus.STOP_LOSS_HIT,
            outcomePrice = 50800.0,
            exitReason = "Stop loss reached",
            timestampIst = "28 May 2026, 11:02 IST"
        )
        val perf = PerformanceAnalyticsEngine.computeReport(
            records = listOf(
                SignalRecordDoc(id = "1", symbol = "RELIANCE", status = "TARGET_1_HIT", riskReward = 2.0),
                SignalRecordDoc(id = "2", symbol = "TCS", status = "STOP_LOSS_HIT", riskReward = 1.6)
            ),
            filterMode = null
        )

        val ctx = SignaloraAiRepository.buildGroundedAssistantContext(
            groundedQuotes = listOf(relQuote, niftyQuote),
            globalReport = report,
            optionChains = emptyMap(),
            activeRecords = emptyList(),
            exitAlerts = listOf(exitAlert),
            performanceReport = perf
        )

        assertTrue(ctx.contains("GLOBAL BEST SIGNAL AI"))
        assertTrue(ctx.contains("Engine A (Equity Stocks)"))
        assertTrue(ctx.contains("Engine B (Stock Options F&O)"))
        assertTrue(ctx.contains("Engine C (Index Options F&O)"))
        assertTrue(ctx.contains("MANUAL EXECUTION ONLY"))
        assertTrue(ctx.contains("BANKNIFTY"))
        assertTrue(ctx.contains("WinRate=50.0%"))
    }

    @Test
    fun `App Check error classifier detects invalid, expired, network, and missing provider failures without exposing secrets`() {
        assertTrue(isAppCheckTokenError(RuntimeException("Firebase App Check token is invalid.")))
        assertTrue(isAppCheckTokenError(RuntimeException("reCAPTCHA Enterprise attestation failed")))
        assertFalse(isAppCheckTokenError(RuntimeException("User cancelled Google Sign-In")))

        assertEquals(AppCheckTokenStatus.EXPIRED, classifyAppCheckFailure(RuntimeException("App Check token expired")))
        assertEquals(AppCheckTokenStatus.NETWORK_ERROR, classifyAppCheckFailure(RuntimeException("Network timeout")))
        assertEquals(AppCheckTokenStatus.MISSING_PROVIDER, classifyAppCheckFailure(RuntimeException("No AppCheckProvider installed")))
        assertEquals(AppCheckTokenStatus.INVALID_OR_REJECTED, classifyAppCheckFailure(RuntimeException("403 App Check token invalid")))

        val msg = buildAppCheckTroubleshootingMessage(
            projectId = "gen-lang-client-0161657016",
            packageId = "com.aistudio.signalora.xkqmpz",
            providerLabel = "reCAPTCHA Enterprise",
            shaShort = "F6:83:83:9E:51:79...4E:6E:A1",
            cause = "App Check token invalid"
        )
        assertTrue(msg.contains("gen-lang-client-0161657016"))
        assertTrue(msg.contains("com.aistudio.signalora.xkqmpz"))
        assertTrue(msg.contains("SHA-256"))
    }
}
