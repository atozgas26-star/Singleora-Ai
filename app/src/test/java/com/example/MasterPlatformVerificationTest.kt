package com.example

import com.example.data.market.FreeModeMarketDataImporter
import com.example.data.market.HybridIndianMarketDataProvider
import com.example.data.market.IndependentProviderConfig
import com.example.data.market.IndianMarketCatalog
import com.example.data.market.LiveMarketTick
import com.example.data.market.ManualMarketSnapshotInput
import com.example.data.market.OrderExecutionGuard
import com.example.data.market.TrueDataFutureAdapter
import com.example.domain.analysis.BacktestConfig
import com.example.domain.analysis.FiveMinuteBacktestEngine
import com.example.domain.analysis.FiveMinuteCandleBuilder
import com.example.domain.analysis.FiveMinuteEngineConfig
import com.example.domain.analysis.FiveMinuteSignalAction
import com.example.domain.analysis.FiveMinuteSignalEngine
import com.example.domain.analysis.FiveMinuteSignalLifecycle
import com.example.domain.analysis.PaperTradeStatus
import com.example.domain.analysis.PaperTradingEngine
import com.example.domain.analysis.SignalCsvExporter
import com.example.domain.analysis.SignalHistoryFilter
import com.example.domain.analysis.TechnicalIndicatorEngine
import com.example.domain.model.DataFreshness
import com.example.domain.model.DataQualityStatus
import com.example.domain.model.Exchange
import com.example.domain.model.GreeksSource
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.MarketQuote
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionContractType
import com.example.domain.model.RbacTier
import com.example.domain.model.Timeframe
import com.example.domain.time.IndianMarketClock
import com.example.domain.validation.DataQualityEngine
import com.example.notifications.NotificationPreferences
import com.example.notifications.SignalAlertEventType
import com.example.notifications.SignalAlertPolicyEngine
import com.example.ui.components.TradingViewWidgetFactory
import com.example.ui.components.TradingViewWidgetType
import com.example.ui.viewmodel.SignaloraViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MasterPlatformVerificationTest {

    @Before
    fun resetImporter() {
        FreeModeMarketDataImporter.clearAll()
    }

    // 1. Existing login & Owner RBAC preserved
    @Test
    fun test01_existingOwnerRbacPreserved() {
        val tier = SignaloraViewModel.computeRbacTier(
            profile = null,
            adminDoc = null,
            authIdentity = "atozgas26@gmail.com" to true
        )
        assertEquals(RbacTier.OWNER, tier)
        val nonOwner = SignaloraViewModel.computeRbacTier(
            profile = null,
            adminDoc = null,
            authIdentity = "guest@example.com" to true
        )
        assertEquals(RbacTier.NON_OWNER, nonOwner)
    }

    // 2. Provider defaults to FREE_MODE with zero mandatory broker API keys
    @Test
    fun test02_freeModeDefaultRequiresNoApiKeys() = runBlocking {
        assertEquals(IndependentMarketProvider.FREE_MODE, IndependentMarketProvider.DEFAULT_PRIMARY)
        assertFalse(IndependentMarketProvider.FREE_MODE.requiresCredentials)
        val provider = HybridIndianMarketDataProvider()
        val diag = provider.testProviderConnection(isNetworkOnline = true)
        assertTrue(diag.ok)
        assertEquals("FREE_MODE_READY", diag.code)
    }

    // 3. All 6 official TradingView widgets generate official scripts & strict URL allowlist
    @Test
    fun test03_allSixOfficialTradingViewWidgetsConfiguredSafely() {
        assertEquals(6, TradingViewWidgetType.entries.size)
        TradingViewWidgetType.entries.forEach { type ->
            val html = TradingViewWidgetFactory.buildWidgetHtml(type, "NSE:NIFTY", "5")
            assertTrue(html.contains("https://s3.tradingview.com/external-embedding/"))
            assertTrue(TradingViewWidgetFactory.isAllowedTradingViewUrl(type.scriptUrl))
        }
        assertTrue(TradingViewWidgetFactory.isAllowedTradingViewUrl("https://www.tradingview-widget.com/embed-widget/advanced-chart/"))
        assertTrue(TradingViewWidgetFactory.isAllowedTradingViewUrl("https://s.tradingview-widget.com/static/bundles/embed.js"))
        assertFalse(TradingViewWidgetFactory.isAllowedTradingViewUrl("https://evil.example.com/inject.js"))
        assertFalse(TradingViewWidgetFactory.isAllowedTradingViewUrl("javascript:alert(1)"))
    }

    // 4. Unsupported TradingView symbols handled gracefully
    @Test
    fun test04_unsupportedTradingViewSymbolsHandledGracefully() {
        val optRes = TradingViewWidgetFactory.resolveSymbol("NIFTY24500CE")
        assertFalse(optRes.isSupported)
        assertEquals("NSE:NIFTY", optRes.resolvedSymbol)

        val badRes = TradingViewWidgetFactory.resolveSymbol("BAD<SCRIPT>$")
        assertFalse(badRes.isSupported)
        assertEquals("NSE:NIFTY", badRes.resolvedSymbol)

        val validRes = TradingViewWidgetFactory.resolveSymbol("RELIANCE")
        assertTrue(validRes.isSupported)
        assertEquals("NSE:RELIANCE", validRes.resolvedSymbol)
    }

    // 5. Manual Market Snapshot input validates and tags MANUAL_INPUT (never live)
    @Test
    fun test05_manualMarketSnapshotValidatedAsManualInput() {
        val nowSec = System.currentTimeMillis() / 1000L
        val res = FreeModeMarketDataImporter.importManualSnapshot(
            ManualMarketSnapshotInput(
                symbol = "RELIANCE",
                exchange = Exchange.NSE,
                open = 2900.0,
                high = 2940.0,
                low = 2890.0,
                close = 2932.0,
                ltp = 2932.0,
                volume = 125_000L,
                timestampEpochSec = nowSec - 60L,
                timeframe = Timeframe.M5,
                dataSource = "Manual NSE Snapshot"
            )
        )
        assertTrue(res.success)
        assertEquals(DataQualityStatus.MANUAL_INPUT, res.record.status)
        assertFalse(res.record.isLiveVerified)
        assertEquals(2932.0, res.record.payload?.lastPrice ?: 0.0, 0.01)
    }

    // 6. OHLCV CSV import validates ascending candles and tags HISTORICAL
    @Test
    fun test06_ohlcvCsvImportValidatesAndTagsHistorical() {
        val csv = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate()
        val res = FreeModeMarketDataImporter.importOhlcvCsv(
            symbol = "NIFTY50",
            csvContent = csv
        )
        assertTrue(res.success)
        assertEquals(65, res.rowsImported)
        assertEquals(DataQualityStatus.HISTORICAL, res.record.status)
        assertFalse(res.record.isLiveVerified)
    }

    // 7. Invalid CSV data rejected (missing fields, negative prices, impossible OHLC, duplicates, wrong order)
    @Test
    fun test07_invalidCsvDataStrictlyRejected() {
        val badCsv = """
            Timestamp,Open,High,Low,Close,Volume
            1775792700,100,90,95,98,1000
            1775792700,100,105,95,102,1000
            1775792400,-5,105,95,102,1000
            1775793000,100,105
        """.trimIndent()
        val res = FreeModeMarketDataImporter.importOhlcvCsv("RELIANCE", csvContent = badCsv)
        assertFalse(res.success)
        assertEquals(DataQualityStatus.INVALID, res.record.status)
        assertNull(res.record.payload)
        assertTrue(res.errors.size >= 3)
    }

    // 8. 5-minute completed candle construction excludes incomplete current bar
    @Test
    fun test08_fiveMinuteCandleConstructionExcludesIncompleteBar() {
        val baseBucket = 1775792700L // aligned to 300s
        val ticks = listOf(
            LiveMarketTick(symbol = "NIFTY50", ltp = 24500.0, exchangeTimestampEpochSec = baseBucket + 10, receivedAtEpochMs = baseBucket * 1000L, volume = 1000L),
            LiveMarketTick(symbol = "NIFTY50", ltp = 24530.0, exchangeTimestampEpochSec = baseBucket + 120, receivedAtEpochMs = baseBucket * 1000L, volume = 2500L),
            LiveMarketTick(symbol = "NIFTY50", ltp = 24495.0, exchangeTimestampEpochSec = baseBucket + 250, receivedAtEpochMs = baseBucket * 1000L, volume = 4000L),
            // Second bucket (incomplete relative to refNow = baseBucket + 420)
            LiveMarketTick(symbol = "NIFTY50", ltp = 24540.0, exchangeTimestampEpochSec = baseBucket + 350, receivedAtEpochMs = baseBucket * 1000L, volume = 5000L)
        )
        val built = FiveMinuteCandleBuilder.buildFromTicks(ticks, referenceNowEpochSec = baseBucket + 420L)
        assertEquals(1, built.completedCandles.size)
        assertNotNull(built.activeIncompleteCandle)
        assertEquals(24500.0, built.completedCandles[0].open, 0.01)
        assertEquals(24530.0, built.completedCandles[0].high, 0.01)
        assertEquals(24495.0, built.completedCandles[0].low, 0.01)
        assertEquals(24495.0, built.completedCandles[0].close, 0.01)
    }

    // 9. Deterministic indicators compute accurately and return null when insufficient candles
    @Test
    fun test09_strictIndicatorsDeterministicAndNullWhenInsufficient() {
        val shortCandles = (0 until 10).map { i ->
            OhlcCandle(1775792700L + i * 300L, 100.0 + i, 102.0 + i, 99.0 + i, 101.0 + i, 1000L)
        }
        val shortSnap = TechnicalIndicatorEngine.computeStrictIndicators(shortCandles, isIntraday = true)
        assertNotNull(shortSnap.ema9)
        assertNull(shortSnap.ema21)
        assertNull(shortSnap.ema50)
        assertNull(shortSnap.ema200)
        assertNull(shortSnap.rsi14)
        assertNull(shortSnap.macdLine)
        assertNotNull(shortSnap.intradayVwap)

        // Daily (non-intraday) MUST return null for Intraday VWAP
        val dailySnap = TechnicalIndicatorEngine.computeStrictIndicators(shortCandles, isIntraday = false)
        assertNull(dailySnap.intradayVwap)

        // 65-bar series populates EMA9, EMA21, EMA50, RSI14, MACD, StochRSI, ATR14, BB, VolumeMA, RVOL
        val fullCsv = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate()
        val imported = FreeModeMarketDataImporter.importOhlcvCsv("NIFTY50", csvContent = fullCsv)
        val fullSnap = TechnicalIndicatorEngine.computeStrictIndicators(imported.record.payload!!.candles, isIntraday = true)
        assertNotNull(fullSnap.ema9)
        assertNotNull(fullSnap.ema21)
        assertNotNull(fullSnap.ema50)
        assertNull(fullSnap.ema200) // < 200 bars -> strictly null!
        assertNotNull(fullSnap.rsi14)
        assertNotNull(fullSnap.macdHistogram)
        assertNotNull(fullSnap.stochRsi)
        assertNotNull(fullSnap.atr14)
        assertNotNull(fullSnap.relativeVolume)
    }

    // 10. Deterministic 100-point signal engine scoring & disclaimer
    @Test
    fun test10_hundredPointDeterministicSignalEngine() {
        val imported = FreeModeMarketDataImporter.importOhlcvCsv(
            "RELIANCE",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 2850.0)
        )
        val quote = imported.record.payload!!
        val sig1 = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = quote.instrument,
            completedCandles = quote.candles,
            dataQualityStatus = DataQualityStatus.HISTORICAL,
            dataSource = "CSV Test",
            config = FiveMinuteEngineConfig(minConfidenceScore = 55)
        )
        val sig2 = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = quote.instrument,
            completedCandles = quote.candles,
            dataQualityStatus = DataQualityStatus.HISTORICAL,
            dataSource = "CSV Test",
            config = FiveMinuteEngineConfig(minConfidenceScore = 55)
        )
        assertEquals(sig1.ruleConfirmationScore, sig2.ruleConfirmationScore)
        assertEquals(sig1.action, sig2.action)
        assertTrue(sig1.action == FiveMinuteSignalAction.BUY || sig1.action == FiveMinuteSignalAction.STRONG_BUY)
        assertTrue(sig1.scoreDisclaimer.contains("NOT probability of profit"))
        assertTrue(sig1.ruleConfirmationScore in 0..100)
    }

    // 11. Stale, invalid, and unavailable data strictly block live BUY/SELL -> WAIT
    @Test
    fun test11_staleInvalidUnavailableDataBlockSignals() {
        val imported = FreeModeMarketDataImporter.importOhlcvCsv(
            "RELIANCE",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 2850.0)
        )
        val quote = imported.record.payload!!
        listOf(DataQualityStatus.STALE, DataQualityStatus.INVALID, DataQualityStatus.UNAVAILABLE).forEach { badStatus ->
            val sig = FiveMinuteSignalEngine.evaluateCompletedCandles(
                instrument = quote.instrument,
                completedCandles = quote.candles,
                dataQualityStatus = badStatus,
                dataSource = "Test Feed"
            )
            assertEquals(FiveMinuteSignalAction.WAIT, sig.action)
            assertNull(sig.entryPrice)
            assertTrue(sig.waitOrRejectionReason.orEmpty().contains(badStatus.label))
        }

        // DataQualityEngine marks old live quote STALE
        val staleQuote = MarketQuote(
            instrument = quote.instrument,
            lastPrice = 2900.0,
            open = 2890.0,
            high = 2910.0,
            low = 2885.0,
            previousClose = 2880.0,
            volume = 50_000L,
            changePercent = 0.7,
            exchangeTimestampEpochSec = 1_700_000_000L,
            exchangeTimestampIst = "Old",
            fetchedAtIst = "Now",
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "Test Live"
        )
        val eval = DataQualityEngine.evaluateQuote(staleQuote, "Test Live", nowEpochMs = 1_700_000_000_000L + 60_000L)
        assertEquals(DataQualityStatus.STALE, eval.status)
    }

    // 12. Duplicate signal prevention suppresses identical candle+symbol+direction+strategy
    @Test
    fun test12_duplicateSignalPreventionWorks() {
        val imported = FreeModeMarketDataImporter.importOhlcvCsv(
            "RELIANCE",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 2850.0)
        )
        val quote = imported.record.payload!!
        val cfg = FiveMinuteEngineConfig(minConfidenceScore = 55)
        val first = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = quote.instrument,
            completedCandles = quote.candles,
            dataQualityStatus = DataQualityStatus.HISTORICAL,
            dataSource = "CSV",
            config = cfg
        )
        assertNotEquals(FiveMinuteSignalAction.WAIT, first.action)

        val duplicate = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = quote.instrument,
            completedCandles = quote.candles,
            dataQualityStatus = DataQualityStatus.HISTORICAL,
            dataSource = "CSV",
            config = cfg,
            existingDeduplicationKeys = setOf(first.deduplicationKey)
        )
        assertEquals(FiveMinuteSignalAction.WAIT, duplicate.action)
        assertTrue(duplicate.waitOrRejectionReason.orEmpty().contains("Duplicate"))
    }

    // 13. Signal lifecycle expiry works deterministically
    @Test
    fun test13_signalExpiryLifecycleTransitions() {
        val imported = FreeModeMarketDataImporter.importOhlcvCsv(
            "RELIANCE",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 2850.0)
        )
        val quote = imported.record.payload!!
        val startMs = 1775800000000L
        val sig = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = quote.instrument,
            completedCandles = quote.candles,
            dataQualityStatus = DataQualityStatus.HISTORICAL,
            dataSource = "CSV",
            config = FiveMinuteEngineConfig(minConfidenceScore = 55, defaultExpiryMinutes = 60L),
            nowEpochMs = startMs
        )
        val expired = FiveMinuteSignalEngine.updateSignalLifecycle(
            signal = sig,
            latestPrice = sig.entryPrice,
            nowEpochMs = startMs + 61 * 60_000L
        )
        assertEquals(FiveMinuteSignalLifecycle.EXPIRED, expired.lifecycle)
    }

    // 14. Option chain CSV validation + option signals strictly use actual option contract LTP
    @Test
    fun test14_optionChainCsvValidationAndActualContractLtp() {
        val optCsv = FreeModeMarketDataImporter.buildSampleOptionChainCsvTemplate(atmStrike = 24500)
        val chainRes = FreeModeMarketDataImporter.importOptionChainCsv("NIFTY50", 24510.0, optCsv)
        assertTrue(chainRes.success)
        val chain = chainRes.record.payload!!
        assertEquals(9, chain.strikes.size)
        assertNotNull(chain.pcr)
        assertNotNull(chain.maxPainStrike)
        assertEquals(GreeksSource.UNAVAILABLE, chain.greeksSource) // Greeks not in CSV -> NOT fabricated!

        val niftyCandles = FreeModeMarketDataImporter.importOhlcvCsv(
            "NIFTY50",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 24200.0)
        ).record.payload!!

        val optSignal = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = niftyCandles.instrument,
            completedCandles = niftyCandles.candles,
            dataQualityStatus = DataQualityStatus.HISTORICAL,
            dataSource = "Option CSV + OHLCV CSV",
            config = FiveMinuteEngineConfig(minConfidenceScore = 55),
            optionChain = chain
        )
        assertNotEquals(FiveMinuteSignalAction.WAIT, optSignal.action)
        assertEquals(OptionContractType.CE, optSignal.optionType)
        val contractLtp = requireNotNull(optSignal.optionContractLtp)
        val entryPrice = requireNotNull(optSignal.entryPrice)
        // Entry MUST be option contract LTP (~145), NEVER underlying spot (~24500)!
        assertEquals(contractLtp, entryPrice, 0.01)
        assertTrue(entryPrice < 1000.0)
    }

    // 15. Paper trading virtual balance, P&L, target/SL tracking & simulated labeling
    @Test
    fun test15_paperTradingVirtualSimulationWorks() {
        val imported = FreeModeMarketDataImporter.importOhlcvCsv(
            "RELIANCE",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 2850.0)
        ).record.payload!!
        val sig = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = imported.instrument,
            completedCandles = imported.candles,
            dataQualityStatus = DataQualityStatus.HISTORICAL,
            dataSource = "CSV",
            config = FiveMinuteEngineConfig(minConfidenceScore = 55)
        )
        val trade = PaperTradingEngine.createSimulatedTradeFromSignal(sig, quantity = 10)!!
        assertTrue(trade.isSimulated)
        val hitT1 = PaperTradingEngine.markToMarket(trade, latestPrice = trade.target1 + 2.0)
        assertEquals(PaperTradeStatus.TARGET_1_HIT, hitT1.status)
        assertTrue(hitT1.unrealizedOrRealizedPnlInr > 0.0)
        val summary = PaperTradingEngine.summarize(listOf(hitT1))
        assertEquals(100.0, summary.winRatePct, 0.01)
        assertTrue(summary.currentVirtualBalanceInr > PaperTradingEngine.DEFAULT_VIRTUAL_CAPITAL_INR)
        assertTrue(summary.modeBanner.contains("SIMULATED"))
    }

    // 16. Signal history filtering, deduplication & formula-safe CSV export
    @Test
    fun test16_signalHistoryFilteringAndCsvExport() {
        val imported = FreeModeMarketDataImporter.importOhlcvCsv(
            "RELIANCE",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 2850.0)
        ).record.payload!!
        val sig = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = imported.instrument,
            completedCandles = imported.candles,
            dataQualityStatus = DataQualityStatus.HISTORICAL,
            dataSource = "CSV",
            config = FiveMinuteEngineConfig(minConfidenceScore = 55)
        )
        val deduped = SignalCsvExporter.deduplicateHistory(listOf(sig, sig))
        assertEquals(1, deduped.size)
        val filtered = SignalCsvExporter.filterHistory(deduped, SignalHistoryFilter(symbolQuery = "RELIANCE"))
        assertEquals(1, filtered.size)
        val csv = SignalCsvExporter.exportToCsv(filtered)
        assertTrue(csv.contains("\"Signal ID\""))
        assertTrue(csv.contains("\"RELIANCE\""))
        // Verify spreadsheet formula injection neutralization
        assertEquals("\"'=CMD()\"", SignalCsvExporter.escapeCsvCell("=CMD()"))
    }

    // 17. Notifications enforce 11 event types, IST quiet hours, valid signal gate, and dedup
    @Test
    fun test17_notificationsQuietHoursDedupAndValidSignalGate() {
        assertEquals(11, SignalAlertEventType.entries.size)
        val imported = FreeModeMarketDataImporter.importOhlcvCsv(
            "RELIANCE",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 2850.0)
        ).record.payload!!
        val sig = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = imported.instrument,
            completedCandles = imported.candles,
            dataQualityStatus = DataQualityStatus.HISTORICAL,
            dataSource = "CSV",
            config = FiveMinuteEngineConfig(minConfidenceScore = 55)
        )
        // Daytime 11:00 IST (2026-04-10 05:30 UTC = 11:00 IST)
        val daytimeIstMs = IndianMarketClock.parseIstShortToEpochMillis("10 Apr 2026, 11:00 IST")!!
        val prefs = NotificationPreferences(enabled = true, quietHoursEnabled = true, quietStartHourIst = 22, quietEndHourIst = 8)
        val delivered = SignalAlertPolicyEngine.evaluateSignalAlert(sig, prefs, emptySet(), daytimeIstMs)
        assertTrue(delivered.shouldDeliver)

        // Duplicate suppressed
        val dup = SignalAlertPolicyEngine.evaluateSignalAlert(sig, prefs, setOf(delivered.deduplicationKey), daytimeIstMs)
        assertFalse(dup.shouldDeliver)

        // Quiet hours 23:30 IST suppressed
        val nightIstMs = IndianMarketClock.parseIstShortToEpochMillis("10 Apr 2026, 23:30 IST")!!
        val quietBlocked = SignalAlertPolicyEngine.evaluateSignalAlert(sig, prefs, emptySet(), nightIstMs)
        assertFalse(quietBlocked.shouldDeliver)
    }

    // 18. TrueData Future Real-Time Adapter strictly requires Owner credentials & subscription verification
    @Test
    fun test18_trueDataFutureAdapterGatedBehindVerification() {
        val adapter = TrueDataFutureAdapter()
        val unconfigured = adapter.verifyEligibility(IndependentProviderConfig(providerId = "TRUEDATA_FUTURE"))
        assertFalse(unconfigured.canActivateLiveMode)
        assertFalse(unconfigured.credentialsPresent)
        assertTrue(unconfigured.statusMessage.contains("separate from Workspace plan"))
    }

    // 19. Historical 5-minute backtester runs with zero look-ahead bias & clear disclaimer
    @Test
    fun test19_fiveMinuteBacktesterZeroLookAheadAndStats() {
        val imported = FreeModeMarketDataImporter.importOhlcvCsv(
            "NIFTY50",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 24200.0)
        ).record.payload!!
        val report = FiveMinuteBacktestEngine.runBacktest(
            instrument = imported.instrument,
            historicalCandles = imported.candles,
            config = BacktestConfig(brokerageAndTaxesPct = 0.05, slippagePct = 0.05)
        )
        assertEquals(65, report.sampleSizeCandles)
        assertTrue(report.disclaimer.contains("Zero look-ahead bias"))
        report.trades.forEach { t ->
            assertTrue("Entry candle must strictly follow signal candle (no look-ahead)", t.entryCandleTs > t.signalCandleTs)
        }
    }

    // 20. Zero broker order execution permanently enforced
    @Test
    fun test20_zeroBrokerOrderExecutionEnforced() {
        val forbiddenPaths = listOf(
            "https://api.dhan.co/v2/orders",
            "https://api.dhan.co/v2/super/orders",
            "https://api.dhan.co/v2/forever/orders",
            "https://push.truedata.in/placeOrder"
        )
        forbiddenPaths.forEach { url ->
            var blocked = false
            try {
                OrderExecutionGuard.assertReadOnlyMarketDataPath(url)
            } catch (_: SecurityException) {
                blocked = true
            }
            assertTrue("Order execution URL MUST be blocked: $url", blocked)
        }
        assertNotNull(IndianMarketCatalog.findBySymbol("NIFTY50"))
    }
}
