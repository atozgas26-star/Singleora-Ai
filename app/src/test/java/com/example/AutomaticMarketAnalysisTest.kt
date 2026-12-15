package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesRepository
import com.example.data.market.FreeModeMarketDataImporter
import com.example.data.market.IndianMarketCatalog
import com.example.data.market.OrderExecutionGuard
import com.example.domain.analysis.AutomaticMarketAnalysisEngine
import com.example.domain.analysis.FieldAvailabilityStatus
import com.example.domain.analysis.FiveMinuteEngineConfig
import com.example.domain.analysis.FiveMinuteSignalAction
import com.example.domain.analysis.FiveMinuteSignalEngine
import com.example.domain.model.DataQualityStatus
import com.example.domain.model.OptionContractType
import com.example.domain.model.Timeframe
import kotlinx.coroutines.flow.first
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutomaticMarketAnalysisTest {

    @Before
    fun setUp() {
        FreeModeMarketDataImporter.clearAll()
    }

    @Test
    fun test01_timeframeDefaultsTo5mAndPersistsAcrossRestart() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo1 = PreferencesRepository(context)
        repo1.resetUserSettingsToDefault()

        val initial = repo1.preferencesFlow.first()
        assertEquals(Timeframe.M5, initial.selectedTimeframe)

        repo1.setSelectedTimeframe(Timeframe.M15)

        // Simulate app restart with fresh repository instance against same DataStore
        val repo2 = PreferencesRepository(context)
        val restored = repo2.preferencesFlow.first()
        assertEquals(Timeframe.M15, restored.selectedTimeframe)

        // Reset restores 5-minute default
        repo2.resetUserSettingsToDefault()
        assertEquals(Timeframe.M5, repo2.preferencesFlow.first().selectedTimeframe)
    }

    @Test
    fun test02_missingDataProducesHonestWaitAndUnavailableIndicators() {
        val report = AutomaticMarketAnalysisEngine.buildReport(
            operatingModeLabel = "FREE MODE",
            activeTimeframe = Timeframe.M5,
            signals = emptyList(),
            validatedQuoteRecords = emptyList(),
            validatedOptionChains = emptyMap(),
            isLiveFeedConnected = false
        )

        assertEquals(FiveMinuteSignalAction.WAIT, report.bestOpportunity.action)
        assertFalse(report.bestOpportunity.isActionable)
        assertNull(report.bestOpportunity.entryPrice)
        assertNull(report.bestOpportunity.stopLoss)
        assertNull(report.bestOpportunity.target1)
        assertEquals(DataQualityStatus.UNAVAILABLE, report.bestOpportunity.dataQualityStatus)
        assertEquals(10, report.indicatorAvailability.size)
        assertTrue(report.indicatorAvailability.all { it.availability == FieldAvailabilityStatus.UNAVAILABLE })
        assertTrue(report.marketDataAvailability.all { it.availability == FieldAvailabilityStatus.UNAVAILABLE })
    }

    @Test
    fun test03_staleAndInvalidDataStrictlyBlockedFromActionableSignals() {
        val imported = FreeModeMarketDataImporter.importOhlcvCsv(
            symbol = "NIFTY50",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 24200.0)
        ).record.payload!!

        val staleSig = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = imported.instrument,
            completedCandles = imported.candles,
            dataQualityStatus = DataQualityStatus.STALE,
            dataSource = "Stale Feed",
            config = FiveMinuteEngineConfig(minConfidenceScore = 50)
        )
        assertEquals(FiveMinuteSignalAction.WAIT, staleSig.action)
        assertNull(staleSig.entryPrice)

        val invalidSig = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = imported.instrument,
            completedCandles = imported.candles,
            dataQualityStatus = DataQualityStatus.INVALID,
            dataSource = "Corrupt Feed",
            config = FiveMinuteEngineConfig(minConfidenceScore = 50)
        )
        assertEquals(FiveMinuteSignalAction.WAIT, invalidSig.action)

        val report = AutomaticMarketAnalysisEngine.buildReport(
            operatingModeLabel = "FREE MODE",
            activeTimeframe = Timeframe.M5,
            signals = listOf(staleSig, invalidSig),
            validatedQuoteRecords = emptyList(),
            validatedOptionChains = emptyMap(),
            isLiveFeedConnected = false
        )
        assertFalse(report.bestOpportunity.isActionable)
        assertEquals(FiveMinuteSignalAction.WAIT, report.bestOpportunity.action)
    }

    @Test
    fun test04_equityOptionsCePeAndOptionChainOiChgOiIvAnalysis() {
        val relianceCsv = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 2850.0)
        val quoteRec = FreeModeMarketDataImporter.importOhlcvCsv(
            symbol = "RELIANCE",
            csvContent = relianceCsv
        ).record
        val quote = requireNotNull(quoteRec.payload)

        val optionCsv = FreeModeMarketDataImporter.buildSampleOptionChainCsvTemplate(atmStrike = 2900)
        val chainRec = FreeModeMarketDataImporter.importOptionChainCsv(
            underlyingSymbol = "RELIANCE",
            spotPrice = quote.lastPrice,
            csvContent = optionCsv
        ).record
        val chain = requireNotNull(chainRec.payload)

        val sig = FiveMinuteSignalEngine.evaluateCompletedCandles(
            instrument = quote.instrument,
            completedCandles = quote.candles,
            dataQualityStatus = quoteRec.status,
            dataSource = "RELIANCE OHLCV + Option Chain CSV",
            timeframe = Timeframe.M5,
            config = FiveMinuteEngineConfig(minConfidenceScore = 55),
            optionChain = chain
        )

        assertNotEquals(FiveMinuteSignalAction.WAIT, sig.action)
        assertEquals(OptionContractType.CE, sig.optionType)
        val optSummary = requireNotNull(sig.optionChainSummary)
        assertNotNull(optSummary.totalCallOi)
        assertNotNull(optSummary.totalPutOi)
        assertNotNull(optSummary.netCallChangeOi)
        assertNotNull(optSummary.netPutChangeOi)
        assertNotNull(optSummary.pcr)
        assertNotNull(optSummary.atmCallIv)
        assertNotNull(optSummary.atmPutIv)
        // Entry must be verified option premium, NOT equity spot (~2900)
        val entry = requireNotNull(sig.entryPrice)
        assertTrue("Equity option entry must be contract LTP, not spot: $entry", entry < 500.0)
        assertNotNull(sig.stopLoss)
        assertNotNull(sig.target1)
        assertTrue((sig.riskRewardRatio ?: 0.0) >= 1.5)
    }

    @Test
    fun test05_bestSingleOpportunityRanksNiftyBankNiftyAndNseEquitiesWithAvailabilityMatrix() {
        val niftyRec = FreeModeMarketDataImporter.importOhlcvCsv(
            symbol = "NIFTY50",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 24200.0)
        ).record
        val bankNiftyRec = FreeModeMarketDataImporter.importOhlcvCsv(
            symbol = "BANKNIFTY",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 51500.0)
        ).record
        val tcsRec = FreeModeMarketDataImporter.importOhlcvCsv(
            symbol = "TCS",
            csvContent = FreeModeMarketDataImporter.buildSampleHistorical5mCsvTemplate(basePrice = 3900.0)
        ).record
        val niftyChainRec = FreeModeMarketDataImporter.importOptionChainCsv(
            underlyingSymbol = "NIFTY50",
            spotPrice = niftyRec.payload?.lastPrice,
            csvContent = FreeModeMarketDataImporter.buildSampleOptionChainCsvTemplate(atmStrike = 24500)
        ).record

        val niftyPayload = requireNotNull(niftyRec.payload)
        val bankNiftyPayload = requireNotNull(bankNiftyRec.payload)
        val tcsPayload = requireNotNull(tcsRec.payload)
        val cfg = FiveMinuteEngineConfig(minConfidenceScore = 55)
        val signals = listOf(
            FiveMinuteSignalEngine.evaluateCompletedCandles(
                instrument = niftyPayload.instrument,
                completedCandles = niftyPayload.candles,
                dataQualityStatus = niftyRec.status,
                dataSource = niftyRec.source,
                config = cfg,
                optionChain = niftyChainRec.payload
            ),
            FiveMinuteSignalEngine.evaluateCompletedCandles(
                instrument = bankNiftyPayload.instrument,
                completedCandles = bankNiftyPayload.candles,
                dataQualityStatus = bankNiftyRec.status,
                dataSource = bankNiftyRec.source,
                config = cfg
            ),
            FiveMinuteSignalEngine.evaluateCompletedCandles(
                instrument = tcsPayload.instrument,
                completedCandles = tcsPayload.candles,
                dataQualityStatus = tcsRec.status,
                dataSource = tcsRec.source,
                config = cfg
            )
        )

        val report = AutomaticMarketAnalysisEngine.buildReport(
            operatingModeLabel = "FREE MODE",
            activeTimeframe = Timeframe.M5,
            signals = signals,
            validatedQuoteRecords = listOf(niftyRec, bankNiftyRec, tcsRec),
            validatedOptionChains = mapOf("NIFTY50" to niftyChainRec),
            isLiveFeedConnected = false
        )

        assertTrue(report.coverage.nifty50Verified)
        assertTrue(report.coverage.bankNiftyVerified)
        assertEquals(1, report.coverage.nseEquitiesVerifiedCount)
        assertEquals(1, report.coverage.optionChainsVerifiedCount)
        assertTrue(report.bestOpportunity.isActionable)
        assertNotNull(report.bestOpportunity.entryPrice)
        assertNotNull(report.bestOpportunity.stopLoss)
        assertNotNull(report.bestOpportunity.target1)
        assertNotNull(report.bestOpportunity.riskRewardRatio)
        assertTrue(report.bestOpportunity.confidenceScore >= 55)
        assertEquals(DataQualityStatus.HISTORICAL, report.bestOpportunity.dataQualityStatus)

        // Live feed must still be reported honestly as UNAVAILABLE in FREE_MODE
        val liveField = report.marketDataAvailability.first { it.fieldName.contains("Real-Time") }
        assertEquals(FieldAvailabilityStatus.UNAVAILABLE, liveField.availability)

        // OHLCV + Option Chain indicators must be marked IMPORTED_VERIFIED (never LIVE_VERIFIED)
        val rsiItem = report.indicatorAvailability.first { it.name.contains("RSI") }
        val oiItem = report.indicatorAvailability.first { it.name.contains("Open Interest") }
        assertEquals(FieldAvailabilityStatus.IMPORTED_VERIFIED, rsiItem.availability)
        assertEquals(FieldAvailabilityStatus.IMPORTED_VERIFIED, oiItem.availability)

        // Confirm Free Mode + No Broker/Auto-Trading preserved
        assertEquals("FREE_MODE", BuildConfig.MARKET_DATA_PROVIDER)
        assertFalse(OrderExecutionGuard.isOrderExecutionEnabled())
        assertTrue(IndianMarketCatalog.findBySymbol("NIFTY50") != null)
        assertTrue(IndianMarketCatalog.findBySymbol("BANKNIFTY") != null)
    }
}
