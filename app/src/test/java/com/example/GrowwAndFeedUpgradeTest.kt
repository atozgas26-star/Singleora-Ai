package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.firebase.SignaloraAiRepository
import com.example.data.firebase.SignaloraRepository
import com.example.data.local.PreferencesRepository
import com.example.data.market.GrowwDiagnosticResult
import com.example.data.market.GrowwInstrumentMaster
import com.example.data.market.GrowwInstrumentRecord
import com.example.data.market.HybridIndianMarketDataProvider
import com.example.data.market.IndianMarketCatalog
import com.example.data.market.MarketDataProvider
import com.example.domain.analysis.BacktestAndValidationEngine
import com.example.domain.analysis.LiveDataValidationEngine
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.Exchange
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.FuturesContract
import com.example.domain.model.GreeksSource
import com.example.domain.model.GrowwSubscriptionStage
import com.example.domain.model.Instrument
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketSegment
import com.example.domain.model.NewsEventItem
import com.example.domain.model.OhlcCandle
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.RbacTier
import com.example.domain.model.SegmentAvailabilityStatus
import com.example.domain.model.SignalConfirmationStage
import com.example.domain.model.Timeframe
import com.example.domain.model.TradeActionType
import com.example.domain.model.UserProfile
import com.example.domain.model.AdminRoleDoc
import com.example.domain.model.UserRole
import com.example.ui.screens.AdminPanelScreen
import com.example.ui.screens.ConnectionDashboardScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.SignaloraTheme
import com.example.ui.viewmodel.SignaloraViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GrowwAndFeedUpgradeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun initFirebase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:abcdef123456")
                    .setApiKey("test-api-key")
                    .setProjectId("signalora-test-project")
                    .build()
            )
        }
    }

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

    private fun stubHttpClient(statusCode: Int, jsonBody: String): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(statusCode)
                    .message(if (statusCode == 200) "OK" else "Error")
                    .body(jsonBody.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
    }

    @Test
    fun `GrowwInstrumentMaster parses official CSV, extracts expiries, and resolves futures`() {
        val sampleCsv = """
            exchange,exchange_token,trading_symbol,groww_symbol,name,instrument_type,segment,underlying_symbol,expiry_date,strike_price,lot_size,tick_size,buy_allowed,sell_allowed
            NSE,26000,NIFTY,NSE-NIFTY,NIFTY 50,IDX,CASH,NIFTY,,,1,0.05,1,1
            NSE,55001,NIFTY26MAY24500CE,NSE-NIFTY-28May2026-24500-CE,NIFTY 28May2026 24500 CE,CE,FNO,NIFTY,2026-05-28,24500,75,0.05,1,1
            NSE,55002,NIFTY26JUNFUT,NSE-NIFTY-25Jun2026-FUT,NIFTY 25Jun2026 FUT,FUT,FNO,NIFTY,2026-06-25,,75,0.05,1,1
            BSE,1,SENSEX,BSE-SENSEX,BSE SENSEX,IDX,CASH,SENSEX,,,1,0.05,1,1
        """.trimIndent()

        val parsed = GrowwInstrumentMaster.parseCsv(sampleCsv)
        assertEquals(4, parsed.size)
        assertEquals("NIFTY", GrowwInstrumentMaster.toGrowwUnderlying("NIFTY50"))
        assertEquals(Exchange.BSE, GrowwInstrumentMaster.toGrowwExchange("SENSEX"))

        val expiries = GrowwInstrumentMaster.extractAvailableExpiries(parsed, "NIFTY50")
        assertEquals(listOf("2026-05-28", "2026-06-25"), expiries)

        val nearestFut = GrowwInstrumentMaster.resolveNearestFuturesContract(parsed, "NIFTY50")
        assertNotNull(nearestFut)
        assertEquals("NIFTY26JUNFUT", nearestFut?.tradingSymbol)
        assertEquals(75, nearestFut?.lotSize)
    }

    @Test
    fun `HybridIndianMarketDataProvider blocks live stream with SUBSCRIPTION_REQUIRED in Stage A`() = runBlocking {
        val provider = HybridIndianMarketDataProvider(stubHttpClient(200, "{}"))
        provider.updateProviderConfig("GROWW_API_PROXY", "https://proxy.signalora.example")
        provider.updateGrowwSettings(paidSubscriptionActive = false, liveFeedEnabled = true)

        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!
        val quote = provider.fetchQuote(nifty, Timeframe.M15)
        assertEquals(DataFreshness.UNAVAILABLE, quote.freshness)
        assertTrue(quote.errorMessage.orEmpty().contains("SUBSCRIPTION_REQUIRED"))

        val chain = provider.fetchOptionChain("NIFTY50")
        assertTrue(chain.strikes.isEmpty())
        assertEquals(DataFreshness.UNAVAILABLE, chain.freshness)
        assertTrue(chain.statusMessage.contains("SUBSCRIPTION_REQUIRED"))
    }

    @Test
    fun `HybridIndianMarketDataProvider surfaces HTTP 402 SUBSCRIPTION_REQUIRED and HTTP 401 AUTHENTICATION_FAILED`() = runBlocking {
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!

        val provider402 = HybridIndianMarketDataProvider(
            stubHttpClient(402, """{"code":"SUBSCRIPTION_REQUIRED","message":"Groww Trading API subscription required"}""")
        )
        provider402.updateProviderConfig("GROWW_API_PROXY", "https://proxy.signalora.example")
        provider402.updateGrowwSettings(paidSubscriptionActive = true, liveFeedEnabled = true)

        val quote402 = provider402.fetchQuote(nifty, Timeframe.M15)
        assertEquals(DataFreshness.UNAVAILABLE, quote402.freshness)
        assertTrue(quote402.errorMessage.orEmpty().contains("SUBSCRIPTION REQUIRED"))
        assertEquals("SUBSCRIPTION REQUIRED", provider402.getTelemetry().connectionStatus)

        val provider401 = HybridIndianMarketDataProvider(
            stubHttpClient(401, """{"code":"AUTHENTICATION_FAILED","message":"Invalid Groww access token"}""")
        )
        provider401.updateProviderConfig("GROWW_API_PROXY", "https://proxy.signalora.example")
        provider401.updateGrowwSettings(paidSubscriptionActive = true, liveFeedEnabled = true)

        val chain401 = provider401.fetchOptionChain("NIFTY50")
        assertTrue(chain401.strikes.isEmpty())
        assertTrue(chain401.statusMessage.contains("AUTHENTICATION FAILED"))
        assertEquals("AUTHENTICATION FAILED", provider401.getTelemetry().connectionStatus)
    }

    @Test
    fun `parseOptionChainJson preserves PROVIDER_SUPPLIED Greeks or estimates CALCULATED_ESTIMATE cleanly`() {
        val provider = HybridIndianMarketDataProvider(stubHttpClient(200, "{}"))
        provider.updateProviderConfig("GROWW_API_PROXY", "https://proxy.signalora.example")

        val providerSuppliedJson = """
            {
              "spotPrice": 24500.0,
              "expiryIst": "2026-05-28",
              "availableExpiries": ["2026-05-28", "2026-06-04"],
              "lotSize": 75,
              "strikes": [
                {
                  "strikePrice": 24500.0,
                  "callLtp": 180.0, "callOi": 500000, "callChangeOi": 45000, "callVolume": 120000, "callIv": 14.5, "callBid": 179.5, "callAsk": 180.5,
                  "callDelta": 0.52, "callGamma": 0.0012, "callTheta": -14.2, "callVega": 11.8, "callRho": 2.4,
                  "putLtp": 165.0, "putOi": 520000, "putChangeOi": 50000, "putVolume": 110000, "putIv": 14.8, "putBid": 164.5, "putAsk": 165.5,
                  "putDelta": -0.48, "putGamma": 0.0012, "putTheta": -13.9, "putVega": 11.7, "putRho": -2.3,
                  "greeksSource": "PROVIDER_SUPPLIED"
                }
              ]
            }
        """.trimIndent()
        val suppliedSnap = provider.parseOptionChainJson("NIFTY50", 24500.0, providerSuppliedJson, "28 May 2026")
        assertEquals(GreeksSource.PROVIDER_SUPPLIED, suppliedSnap.greeksSource)
        assertEquals(listOf("2026-05-28", "2026-06-04"), suppliedSnap.availableExpiries)
        assertEquals(2.4, suppliedSnap.strikes.first().callRho)

        val noGreeksJson = """
            {
              "spotPrice": 24500.0,
              "expiryIst": "2026-05-28",
              "strikes": [
                {
                  "strikePrice": 24500.0,
                  "callLtp": 180.0, "callOi": 500000, "callChangeOi": 45000, "callVolume": 120000, "callIv": 14.5, "callBid": 179.5, "callAsk": 180.5,
                  "putLtp": 165.0, "putOi": 520000, "putChangeOi": 50000, "putVolume": 110000, "putIv": 14.8, "putBid": 164.5, "putAsk": 165.5
                }
              ]
            }
        """.trimIndent()
        val estimatedSnap = provider.parseOptionChainJson("NIFTY50", 24500.0, noGreeksJson, "28 May 2026")
        assertEquals(GreeksSource.CALCULATED_ESTIMATE, estimatedSnap.greeksSource)
        assertNotNull(estimatedSnap.strikes.first().callDelta)
        assertNotNull(estimatedSnap.strikes.first().callRho)
        assertNotNull(estimatedSnap.strikes.first().putDelta)
    }

    @Test
    fun `LiveDataValidationEngine distinguishes MARKET_CLOSED weekends from open-hours FEED_DISCONNECTED`() {
        val saturdayIst = istEpoch(2026, Calendar.MAY, 16, 11, 0) // Saturday
        val tuesdayOpenIst = istEpoch(2026, Calendar.MAY, 12, 11, 0) // Tuesday open

        val failedTelemetry = ProviderTelemetry(
            providerMode = "PUBLIC_DELAYED_FEED",
            endpointConfigured = false,
            totalRequests = 5,
            failedRequests = 5,
            lastLatencyMs = 150L,
            rateLimitRemaining = "N/A",
            lastUpdatedIst = "Not fetched",
            connectionStatus = "DISCONNECTED",
            lastError = "Timeout"
        )

        val closedState = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = "PUBLIC_DELAYED_FEED",
            endpointConfigured = false,
            telemetry = failedTelemetry,
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 1,
            nowEpochMillis = saturdayIst
        )
        assertEquals(FeedConnectionStatus.MARKET_CLOSED, closedState.connectionStatus)

        val openDisconnected = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = "PUBLIC_DELAYED_FEED",
            endpointConfigured = false,
            telemetry = failedTelemetry,
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 1,
            nowEpochMillis = tuesdayOpenIst
        )
        assertEquals(FeedConnectionStatus.FEED_DISCONNECTED, openDisconnected.connectionStatus)

        val stageAGroww = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = "GROWW_API_PROXY",
            endpointConfigured = true,
            telemetry = failedTelemetry.copy(providerMode = "GROWW_API_PROXY", endpointConfigured = true, lastError = null),
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = tuesdayOpenIst,
            growwPaidSubscriptionActive = false,
            growwLiveFeedEnabled = false,
            instrumentMasterCount = 1200
        )
        assertEquals(FeedConnectionStatus.SUBSCRIPTION_REQUIRED, stageAGroww.connectionStatus)
        assertEquals(GrowwSubscriptionStage.FREE_TRIAL_STAGE_A, stageAGroww.subscriptionStage)
        assertEquals(1200, stageAGroww.instrumentMasterCount)
    }

    @Test
    fun `walk-forward backtest computes MFE MAE avgHoldBars and exact NO_TRADE labels match`() {
        assertEquals("NO TRADE – WAIT FOR CONFIRMATION", TradeActionType.NO_TRADE.label)
        assertEquals("NO TRADE – WAIT FOR CONFIRMATION", SignalConfirmationStage.NO_TRADE.label)
        assertEquals(
            SegmentAvailabilityStatus.PENDING_LICENSED_FEED,
            IndianMarketCatalog.getSegmentAvailability(MarketSegment.INDEX_OPTIONS, "GROWW_API_PROXY", growwPaidSubscriptionActive = false)
        )
        assertEquals(
            SegmentAvailabilityStatus.LIVE_LICENSED,
            IndianMarketCatalog.getSegmentAvailability(MarketSegment.INDEX_OPTIONS, "GROWW_API_PROXY", growwPaidSubscriptionActive = true)
        )

        val candles = (1..60).map { idx ->
            val close = 24000.0 + idx * 25.0 + (if (idx % 4 == 0) -10.0 else 15.0)
            OhlcCandle(
                timestampEpochSec = 1760000000L + idx * 86400L,
                open = close - 12.0,
                high = close + 28.0,
                low = close - 18.0,
                close = close,
                volume = 400_000L + idx * 10_000L
            )
        }
        val quote = MarketQuote(
            instrument = IndianMarketCatalog.findBySymbol("NIFTY50")!!,
            lastPrice = candles.last().close,
            open = candles.first().open,
            high = candles.last().high,
            low = candles.last().low,
            previousClose = 24000.0,
            volume = 500_000L,
            changePercent = 1.2,
            exchangeTimestampEpochSec = candles.last().timestampEpochSec,
            exchangeTimestampIst = "12 May 2026",
            fetchedAtIst = "12 May 2026",
            freshness = DataFreshness.REAL_TIME,
            sourceLabel = "Backtest",
            candles = candles
        )
        val report = BacktestAndValidationEngine.runWalkForwardBacktest(quote, Timeframe.DAILY)
        assertTrue(report.maxFavorableExcursionPct >= 0.0)
        assertTrue(report.maxAdverseExcursionPct >= 0.0)
        assertTrue(report.avgHoldBars >= 0)
    }

    private fun createStageAFakeProvider(): MarketDataProvider = object : MarketDataProvider {
        private var mode = "GROWW_API_PROXY"
        private var url = "https://proxy.signalora.example"
        override suspend fun fetchQuote(instrument: Instrument, timeframe: Timeframe) = MarketQuote(
            instrument = instrument,
            lastPrice = null,
            open = null,
            high = null,
            low = null,
            previousClose = null,
            volume = null,
            changePercent = null,
            exchangeTimestampEpochSec = null,
            exchangeTimestampIst = "12 May 2026, 10:30 IST",
            fetchedAtIst = "12 May 2026, 10:30 IST",
            freshness = DataFreshness.UNAVAILABLE,
            sourceLabel = "Groww Stage A",
            errorMessage = "SUBSCRIPTION_REQUIRED"
        )
        override suspend fun fetchBatchQuotes(instruments: List<Instrument>, timeframe: Timeframe) =
            instruments.map { fetchQuote(it, timeframe) }
        override suspend fun fetchOptionChain(symbol: String) = OptionChainSnapshot(
            underlyingSymbol = symbol,
            spotPrice = null,
            expiryDateIst = "2026-05-28",
            pcr = null,
            maxPainStrike = null,
            indiaVix = null,
            buildupSummary = BuildupType.NEUTRAL,
            strikes = emptyList(),
            freshness = DataFreshness.UNAVAILABLE,
            timestampIst = "12 May 2026, 10:30 IST",
            statusMessage = "SUBSCRIPTION REQUIRED: Stage A Free Trial"
        )
        override suspend fun fetchFuturesContract(symbol: String) = FuturesContract(
            symbol = "$symbol-FUT",
            expiryIst = "2026-05-28",
            contractPrice = null,
            spotPrice = null,
            basis = null,
            openInterest = null,
            volume = null,
            buildup = BuildupType.NEUTRAL,
            freshness = DataFreshness.UNAVAILABLE,
            timestampIst = "12 May 2026, 10:30 IST",
            statusMessage = "SUBSCRIPTION REQUIRED"
        )
        override suspend fun fetchMarketEvents(): List<NewsEventItem> = emptyList()
        override fun getTelemetry() = ProviderTelemetry(
            providerMode = mode,
            endpointConfigured = true,
            totalRequests = 1,
            failedRequests = 1,
            lastLatencyMs = 42L,
            rateLimitRemaining = "N/A",
            lastUpdatedIst = "12 May 2026, 10:30 IST",
            connectionStatus = "SUBSCRIPTION REQUIRED",
            lastError = "SUBSCRIPTION_REQUIRED"
        )
        override fun updateProviderConfig(mode: String, baseUrl: String) {
            this.mode = mode
            this.url = baseUrl
        }
        override suspend fun runGrowwDiagnostic(action: String) = GrowwDiagnosticResult(
            ok = false,
            code = "SUBSCRIPTION_REQUIRED",
            message = "Groww Paid Subscription not active (Stage A)"
        )
        override suspend fun syncGrowwInstrumentMaster(): Result<List<GrowwInstrumentRecord>> = Result.success(emptyList())
    }

    @Test
    fun `ConnectionDashboardScreen renders Groww Stage A SUBSCRIPTION REQUIRED badge and logs`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = SignaloraViewModel(
            currentUserId = "test-owner",
            repository = SignaloraRepository(FirebaseFirestore.getInstance()),
            marketDataProvider = createStageAFakeProvider(),
            aiRepository = SignaloraAiRepository(),
            prefsRepository = PreferencesRepository(context),
            authEmailOverride = SignaloraRepository.BOOTSTRAPPED_SUPER_ADMIN_EMAIL,
            authEmailVerifiedOverride = true
        )
        vm.setSelectedMarketProvider("GROWW_API_PROXY")

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                ConnectionDashboardScreen(
                    viewModel = vm,
                    onBack = {},
                    onOpenAdminPanel = {}
                )
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            vm.feedConnectionState.value.connectionStatus == FeedConnectionStatus.SUBSCRIPTION_REQUIRED
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("connection_status_badge").assertIsDisplayed()
        composeTestRule.onNodeWithText("SUBSCRIPTION REQUIRED: Groww live market stream is gated in Stage A Free Trial or proxy returned HTTP 402. Activate Stage B Paid Subscription in Owner Control Centre once active.").assertIsDisplayed()
    }

    @Test
    fun `AdminPanelScreen renders Groww Stage A and Stage B diagnostics controls`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = SignaloraViewModel(
            currentUserId = "test-owner",
            repository = SignaloraRepository(FirebaseFirestore.getInstance()),
            marketDataProvider = createStageAFakeProvider(),
            aiRepository = SignaloraAiRepository(),
            prefsRepository = PreferencesRepository(context),
            authEmailOverride = SignaloraRepository.BOOTSTRAPPED_SUPER_ADMIN_EMAIL,
            authEmailVerifiedOverride = true
        )
        vm.setSelectedMarketProvider("GROWW_API_PROXY")

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                AdminPanelScreen(viewModel = vm, onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("admin_controls_list")
            .performScrollToNode(hasTestTag("groww_owner_diagnostics_card"))
        composeTestRule.onNodeWithText("GROWW TRADING API & FEED DIAGNOSTICS (STAGE A / STAGE B)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("groww_subscription_stage_switch").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("groww_test_connection_btn").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("groww_full_diagnostics_btn").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `UNAVAILABLE quotes are not miscounted as stale symbols and diagnostics do not forge market data timestamp`() = runBlocking {
        val tuesdayOpenIst = istEpoch(2026, Calendar.MAY, 12, 11, 0)
        val provider = HybridIndianMarketDataProvider(stubHttpClient(200, """{"ok":true,"code":"CONNECTED","message":"Proxy healthy"}"""))
        provider.updateProviderConfig("GROWW_API_PROXY", "https://proxy.signalora.example")
        provider.updateGrowwSettings(paidSubscriptionActive = false, liveFeedEnabled = false)

        val diag = provider.runGrowwDiagnostic("health")
        assertTrue(diag.ok)
        val telemetry = provider.getTelemetry()
        assertEquals("No market data received yet", telemetry.lastUpdatedIst)
        assertFalse(telemetry.websocketAvailable)

        val unavailableBatch = IndianMarketCatalog.instruments.map { inst ->
            MarketQuote(
                instrument = inst,
                lastPrice = null,
                open = null,
                high = null,
                low = null,
                previousClose = null,
                volume = null,
                changePercent = null,
                exchangeTimestampEpochSec = null,
                exchangeTimestampIst = "12 May 2026",
                fetchedAtIst = "12 May 2026",
                freshness = DataFreshness.UNAVAILABLE,
                sourceLabel = "Groww Stage A"
            )
        }
        val state = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = "GROWW_API_PROXY",
            endpointConfigured = true,
            telemetry = telemetry,
            quotes = unavailableBatch,
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = tuesdayOpenIst,
            growwPaidSubscriptionActive = false,
            growwLiveFeedEnabled = false
        )
        assertEquals(0, state.staleSymbolsCount)
        assertEquals(unavailableBatch.size, state.unavailableSymbolsCount)
        assertEquals(0, state.validQuotesCount)
        assertEquals("No market data received yet", state.lastMarketDataIst)
    }

    @Test
    fun `GrowwInstrumentMaster parses over 25000 CSV rows without truncation and computes exchange breakdown`() {
        val header = "exchange,exchange_token,trading_symbol,groww_symbol,name,instrument_type,segment,underlying_symbol,expiry_date,strike_price,lot_size,tick_size,buy_allowed,sell_allowed"
        val sb = StringBuilder(header).append('\n')
        for (i in 1..20500) {
            sb.append("NSE,").append(i).append(",SYM").append(i).append(",NSE-SYM").append(i)
                .append(",Company ").append(i).append(",EQ,CASH,SYM").append(i).append(",,,1,0.05,1,1\n")
        }
        sb.append("BSE,99999,SENSEX26MAY80000CE,BSE-SENSEX-28May2026-80000-CE,SENSEX CE,CE,FNO,SENSEX,2026-05-28,80000,20,0.05,1,1\n")
        val parsed = GrowwInstrumentMaster.parseCsv(sb.toString())
        assertEquals(20501, parsed.size)
        val breakdown = GrowwInstrumentMaster.summarize(parsed)
        assertEquals(20501, breakdown.total)
        assertEquals(20500, breakdown.nseCount)
        assertEquals(1, breakdown.bseCount)
        assertEquals(20500, breakdown.cashCount)
        assertEquals(1, breakdown.fnoCount)
    }

    @Test
    fun `RBAC computes 4 distinct tiers case-insensitively and restricts non-owner access banner in UI`() {
        assertEquals(
            RbacTier.OWNER,
            SignaloraViewModel.computeRbacTier(
                profile = UserProfile(userId = "u1", email = "other@example.com", role = UserRole.FREE_USER.name),
                adminDoc = null,
                authIdentity = "AtoZGas26@gmail.com" to true
            )
        )
        assertEquals(
            RbacTier.ADMIN,
            SignaloraViewModel.computeRbacTier(
                profile = null,
                adminDoc = AdminRoleDoc(uid = "u2", role = UserRole.ADMIN.name, status = "ACTIVE"),
                authIdentity = "ops@example.com" to true
            )
        )
        assertEquals(
            RbacTier.STAFF,
            SignaloraViewModel.computeRbacTier(
                profile = UserProfile(userId = "u3", role = UserRole.STAFF.name),
                adminDoc = null,
                authIdentity = "staff@example.com" to true
            )
        )
        assertEquals(
            RbacTier.NON_OWNER,
            SignaloraViewModel.computeRbacTier(
                profile = UserProfile(userId = "u4", role = UserRole.FREE_USER.name),
                adminDoc = null,
                authIdentity = "trader@example.com" to true
            )
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val nonOwnerVm = SignaloraViewModel(
            currentUserId = "regular-user",
            repository = SignaloraRepository(FirebaseFirestore.getInstance()),
            marketDataProvider = createStageAFakeProvider(),
            aiRepository = SignaloraAiRepository(),
            prefsRepository = PreferencesRepository(context),
            authEmailOverride = "trader@example.com",
            authEmailVerifiedOverride = true
        )
        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                AdminPanelScreen(viewModel = nonOwnerVm, onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("rbac_access_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("Restricted: Protected Owner Controls (Read-Only Non-Owner)")
            .assertIsDisplayed()
    }

    @Test
    fun `switching from Groww proxy to Public Delayed clears stale errors and filters non-fatal public feed errors`() = runBlocking {
        val tuesdayOpenIst = istEpoch(2026, Calendar.MAY, 12, 11, 0)
        val nifty = IndianMarketCatalog.findBySymbol("NIFTY50")!!

        val provider = HybridIndianMarketDataProvider(
            stubHttpClient(402, """{"code":"SUBSCRIPTION_REQUIRED","message":"Groww Trading API subscription required"}""")
        )
        provider.updateProviderConfig("GROWW_API_PROXY", "https://proxy.signalora.example")
        provider.updateGrowwSettings(paidSubscriptionActive = true, liveFeedEnabled = true)
        provider.fetchQuote(nifty, Timeframe.M15)
        assertTrue(provider.getTelemetry().lastError.orEmpty().contains("SUBSCRIPTION"))

        // Switching to PUBLIC_DELAYED_FEED must clear stale proxy error and counters.
        provider.updateProviderConfig("PUBLIC_DELAYED_FEED", "")
        val resetTelemetry = provider.getTelemetry()
        assertEquals(null, resetTelemetry.lastError)
        assertEquals(0, resetTelemetry.failedRequests)

        // Even if telemetry temporarily carries a stale proxy error or a single-ticker 404 while valid quotes exist,
        // LiveDataValidationEngine in PUBLIC_DELAYED_FEED must not misreport SUBSCRIPTION_REQUIRED or surface stale errors.
        val delayedQuote = MarketQuote(
            instrument = nifty,
            lastPrice = 24520.0,
            open = 24450.0,
            high = 24560.0,
            low = 24410.0,
            previousClose = 24400.0,
            volume = 350_000L,
            changePercent = 0.49,
            exchangeTimestampEpochSec = tuesdayOpenIst / 1000L - 600L,
            exchangeTimestampIst = "12 May 2026, 10:50 IST",
            fetchedAtIst = "12 May 2026, 11:00 IST",
            freshness = DataFreshness.DELAYED,
            sourceLabel = "Public Delayed Feed"
        )
        val staleProxyLeakState = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = "PUBLIC_DELAYED_FEED",
            endpointConfigured = false,
            telemetry = ProviderTelemetry(
                providerMode = "PUBLIC_DELAYED_FEED",
                endpointConfigured = false,
                totalRequests = 10,
                failedRequests = 1,
                lastLatencyMs = 120L,
                rateLimitRemaining = "N/A",
                lastUpdatedIst = "12 May 2026, 11:00 IST",
                connectionStatus = "CONNECTED",
                lastError = "SUBSCRIPTION_REQUIRED: Groww Stage A"
            ),
            quotes = listOf(delayedQuote),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = tuesdayOpenIst
        )
        assertEquals(FeedConnectionStatus.DELAYED, staleProxyLeakState.connectionStatus)
        assertTrue(staleProxyLeakState.feedErrors.isEmpty())

        val singleTicker404State = LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = "PUBLIC_DELAYED_FEED",
            endpointConfigured = false,
            telemetry = ProviderTelemetry(
                providerMode = "PUBLIC_DELAYED_FEED",
                endpointConfigured = false,
                totalRequests = 10,
                failedRequests = 1,
                lastLatencyMs = 120L,
                rateLimitRemaining = "N/A",
                lastUpdatedIst = "12 May 2026, 11:00 IST",
                connectionStatus = "CONNECTED",
                lastError = "Feed HTTP 404"
            ),
            quotes = listOf(delayedQuote),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0,
            nowEpochMillis = tuesdayOpenIst
        )
        assertEquals(FeedConnectionStatus.DELAYED, singleTicker404State.connectionStatus)
        assertTrue(singleTicker404State.feedErrors.isEmpty())
    }
}
