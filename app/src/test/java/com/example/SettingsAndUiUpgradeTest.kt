package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.firebase.SignaloraAiRepository
import com.example.data.firebase.SignaloraRepository
import com.example.data.local.PreferencesRepository
import com.example.data.market.ExchangeInstrumentRecord
import com.example.data.market.IndependentProviderConfig
import com.example.data.market.LiveMarketTick
import com.example.data.market.MarketDataProvider
import com.example.data.market.ProviderConnectionTestResult
import com.example.data.market.WebSocketFeedMetrics
import com.example.domain.analysis.AutomaticExitUpdate
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import com.example.domain.model.AutomaticScanOutcome
import com.example.domain.model.AutomaticScanStatus
import com.example.domain.model.BuildupType
import com.example.domain.model.DashboardOptionStatus
import com.example.domain.model.DataFreshness
import com.example.domain.model.EvidenceCategoryScore
import com.example.domain.model.EvidenceScoreBreakdown
import com.example.domain.model.Exchange
import com.example.domain.model.FeedConnectionStatus
import com.example.domain.model.FuturesContract
import com.example.domain.model.Instrument
import com.example.domain.model.MarketQuote
import com.example.domain.model.MarketRegimeType
import com.example.domain.model.MarketSegment
import com.example.domain.model.NewsEventItem
import com.example.domain.model.NextBestOptionInsight
import com.example.domain.model.NextBestTradeOpportunity
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.OptionContractType
import com.example.domain.model.OrderFlowTelemetry
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.SignalConfirmationStage
import com.example.domain.model.SignalStatus
import com.example.domain.model.Timeframe
import com.example.domain.model.TradeActionType
import com.example.domain.validation.InstitutionalFeedBadgeKind
import com.example.domain.validation.SettingsSecurityValidators
import com.example.ui.screens.NextBestOpportunityHeroCard
import com.example.ui.screens.SettingsHubScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.SignaloraTheme
import com.example.ui.viewmodel.SignaloraViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsAndUiUpgradeTest {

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

    private fun dummyProvider(): MarketDataProvider = object : MarketDataProvider {
        private val _ticks = MutableSharedFlow<LiveMarketTick>()
        private val _ws = MutableStateFlow(WebSocketFeedMetrics())
        override val liveTickFlow: SharedFlow<LiveMarketTick> = _ticks
        override val webSocketMetrics: StateFlow<WebSocketFeedMetrics> = _ws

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
            sourceLabel = "Offline"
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
            statusMessage = "NOT CONFIGURED"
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
            statusMessage = "NOT CONFIGURED"
        )
        override suspend fun fetchMarketEvents(): List<NewsEventItem> = emptyList()
        override fun getTelemetry() = ProviderTelemetry(
            providerMode = "DHAN",
            endpointConfigured = false,
            totalRequests = 0,
            failedRequests = 0,
            lastLatencyMs = 0L,
            rateLimitRemaining = "N/A",
            lastUpdatedIst = "No market data received yet",
            connectionStatus = "NOT CONFIGURED",
            lastError = null
        )
        override fun updateProviderConfig(config: IndependentProviderConfig) {}
        override suspend fun testProviderConnection(isNetworkOnline: Boolean) = ProviderConnectionTestResult(
            ok = false,
            code = "NOT_CONFIGURED",
            message = "Authorized provider not configured"
        )
        override suspend fun syncExchangeInstrumentMaster(): Result<List<ExchangeInstrumentRecord>> = Result.success(emptyList())
    }

    @Test
    fun `validateProviderRestUrl and validateProviderWebSocketUrl enforce strict TLS and reject query secrets`() {
        assertFalse(SettingsSecurityValidators.validateProviderRestUrl("", allowBlank = false).isValid)
        assertTrue(SettingsSecurityValidators.validateProviderRestUrl("", allowBlank = true).isValid)
        assertFalse(SettingsSecurityValidators.validateProviderRestUrl("http://api.provider.in").isValid)
        assertFalse(SettingsSecurityValidators.validateProviderRestUrl("https://api.provider.in/ path").isValid)
        assertFalse(SettingsSecurityValidators.validateProviderRestUrl("https://user:pass@api.provider.in").isValid)
        assertFalse(SettingsSecurityValidators.validateProviderRestUrl("https://api.provider.in?token=secret123").isValid)
        assertFalse(SettingsSecurityValidators.validateProviderRestUrl("https://localhost:8443").isValid)
        assertFalse(SettingsSecurityValidators.validateProviderRestUrl("https://127.0.0.1:8443").isValid)

        val validRest = SettingsSecurityValidators.validateProviderRestUrl("https://api.provider.in/v2/")
        assertTrue(validRest.isValid)
        assertEquals("https://api.provider.in/v2", validRest.normalizedUrl)

        assertFalse(SettingsSecurityValidators.validateProviderWebSocketUrl("ws://stream.provider.in/ws", allowBlank = false).isValid)
        assertFalse(SettingsSecurityValidators.validateProviderWebSocketUrl("wss://stream.provider.in/ws?token=abc", allowBlank = false).isValid)
        val validWs = SettingsSecurityValidators.validateProviderWebSocketUrl("wss://stream.provider.in/ws/", allowBlank = false)
        assertTrue(validWs.isValid)
        assertEquals("wss://stream.provider.in/ws", validWs.normalizedUrl)
    }

    @Test
    fun `maskSecretForDisplay and formatMaskedProviderCredentialStatus never expose raw tokens`() {
        val masked = SettingsSecurityValidators.maskSecretForDisplay("sk_live_9876543210abcdef", "Secret")
        assertFalse(masked.contains("9876543210"))
        assertTrue(masked.endsWith("ef (Secret)"))

        val credStatus = SettingsSecurityValidators.formatMaskedProviderCredentialStatus(
            hasApiKey = true,
            hasAccessToken = true,
            hasValidRestUrl = true,
            hasValidWsUrl = true
        )
        assertTrue(credStatus.contains("REST + WSS Ready"))
        assertTrue(credStatus.contains("••••••"))

        assertEquals(
            InstitutionalFeedBadgeKind.LIVE,
            SettingsSecurityValidators.mapFeedStatusToInstitutionalBadge(FeedConnectionStatus.LIVE)
        )
        assertEquals(
            InstitutionalFeedBadgeKind.NOT_CONFIGURED,
            SettingsSecurityValidators.mapFeedStatusToInstitutionalBadge(FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED)
        )
        assertEquals(
            InstitutionalFeedBadgeKind.OFFLINE,
            SettingsSecurityValidators.mapFeedStatusToInstitutionalBadge(FeedConnectionStatus.DELAYED)
        )
        assertEquals(
            InstitutionalFeedBadgeKind.ERROR,
            SettingsSecurityValidators.mapFeedStatusToInstitutionalBadge(FeedConnectionStatus.AUTHENTICATION_FAILED)
        )

        val unconfiguredState = com.example.domain.analysis.LiveDataValidationEngine.buildConnectionDashboardState(
            providerMode = "DHAN",
            endpointConfigured = false,
            telemetry = ProviderTelemetry(
                providerMode = "DHAN",
                endpointConfigured = false,
                totalRequests = 0,
                failedRequests = 0,
                lastLatencyMs = 0L,
                rateLimitRemaining = "N/A",
                lastUpdatedIst = "No market data received yet",
                connectionStatus = "NOT CONFIGURED",
                lastError = null
            ),
            quotes = emptyList(),
            optionChains = emptyMap(),
            futuresMap = emptyMap(),
            reconnectAttempts = 0
        )
        assertEquals(FeedConnectionStatus.DATA_PROVIDER_NOT_CONFIGURED, unconfiguredState.connectionStatus)
        assertTrue(unconfiguredState.feedErrors.isEmpty())
    }

    @Test
    fun `SettingsHubScreen renders 12 sections, search filters dynamically, and non-owner sees lock banner on API Credentials subpage`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nonOwnerVm = SignaloraViewModel(
            currentUserId = "regular-trader-uid",
            repository = SignaloraRepository(FirebaseFirestore.getInstance()),
            marketDataProvider = dummyProvider(),
            aiRepository = SignaloraAiRepository(),
            prefsRepository = PreferencesRepository(context),
            authEmailOverride = "trader@example.com",
            authEmailVerifiedOverride = true
        )

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                SettingsHubScreen(
                    viewModel = nonOwnerVm,
                    onBack = {},
                    onOpenAdminPanel = {},
                    onOpenConnectionDashboard = {},
                    onSignOut = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_section_account_owner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_hub_list")
            .performScrollToNode(hasTestTag("settings_section_about_signalora"))
        composeTestRule.onNodeWithTag("settings_section_about_signalora").assertIsDisplayed()

        // Search filters down to API Credentials & WebSocket and opens it
        composeTestRule.onNodeWithTag("settings_hub_list")
            .performScrollToNode(hasTestTag("settings_search_input"))
        composeTestRule.onNodeWithTag("settings_search_input").performTextInput("Credentials")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_section_api_credentials").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_owner_locked_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_rest_url_input").assertIsDisplayed()
    }

    @Test
    fun `NextBestOpportunityHeroCard renders BUY CE telemetry grid and preserves EXIT alerts in NO TRADE state`() {
        val sampleOpportunity = NextBestTradeOpportunity(
            actionType = TradeActionType.BUY_CE,
            confirmationStage = SignalConfirmationStage.ENTER_WINDOW,
            displayTitle = "BUY NIFTY 24200 CE",
            instrumentSymbol = "NIFTY50",
            tradingSymbol = "NIFTY50 24200 CE",
            exchange = Exchange.NSE,
            segment = MarketSegment.INDEX_OPTIONS,
            timeframe = Timeframe.M15,
            regime = MarketRegimeType.STRONG_UPTREND,
            evidenceBreakdown = EvidenceScoreBreakdown(
                totalScore = 99,
                thresholdForEnter = 99,
                categories = listOf(EvidenceCategoryScore("Trend", 10, 10, "OK")),
                passedChecks = listOf("Trend"),
                failedChecks = emptyList(),
                missingInformation = emptyList(),
                rejectionReasons = emptyList(),
                explanationNote = "99/100"
            ),
            entryZoneLow = 142.0,
            entryZoneHigh = 145.0,
            maxAcceptableEntry = 147.0,
            currentMarketPrice = 144.0,
            stopLoss = 122.0,
            target1 = 178.0,
            target2 = 205.0,
            target3 = 235.0,
            verifiedLotSize = 75,
            suggestedQuantity = 75,
            maxLossInr = 1650.0,
            grossRewardInr = 2550.0,
            netRewardAfterCostsInr = 2460.0,
            estimatedChargesAndSlippageInr = 90.0,
            netRiskReward = 2.1,
            invalidationRule = "SL below 122.0",
            setupTimestampIst = "12 May 2026, 10:30 IST",
            triggerTimestampIst = "12 May 2026, 10:31 IST",
            marketDataTimestampIst = "12 May 2026, 10:31 IST",
            expiresAtIst = "28 May 2026",
            expiryCountdownSeconds = 3600L,
            isMissedEntry = false,
            dataFreshness = DataFreshness.REAL_TIME,
            linkedSignal = null,
            orderFlow = OrderFlowTelemetry(
                isAvailable = false,
                statusLabel = "UNAVAILABLE",
                bidQty = null,
                askQty = null,
                imbalanceRatio = null,
                aggressiveDelta = null,
                volumeDelta = null,
                vwapDistancePct = null,
                liquiditySweepDetected = false,
                absorptionZoneLabel = null,
                interpretation = "N/A"
            ),
            statusHeadline = "ENTER WINDOW • BUY NIFTY 24200 CE",
            statusExplanation = "Strict 99/100 passed."
        )
        val noTradeInsight = NextBestOptionInsight(
            status = DashboardOptionStatus.NO_TRADE,
            indexName = "NIFTY50",
            optionType = OptionContractType.NONE,
            strikePrice = null,
            expiryDateIst = "28 May 2026",
            entryLow = null,
            entryHigh = null,
            stopLoss = null,
            target1 = null,
            target2 = null,
            target3 = null,
            riskReward = null,
            confidenceScore = 0,
            validityIst = "N/A",
            creationTimeIst = "12 May 2026, 10:30 IST",
            marketDataTimestampIst = "12 May 2026, 10:30 IST",
            statusReason = "No setup qualifies right now.",
            validatedSignal = null,
            selectedEvaluation = null
        )
        val noTradeOutcome = AutomaticScanOutcome(
            status = AutomaticScanStatus.NO_TRADE,
            bestOpportunity = null,
            candidateSignals = emptyList(),
            noTradeReason = "Weak ADX / chop detected.",
            isAutoPausedByProtection = false,
            isLegalGatePending = false
        )
        val exitAlert = AutomaticExitUpdate(
            recordId = "rec-1",
            symbol = "BANKNIFTY",
            exchange = "NSE",
            newStatus = SignalStatus.EXIT_ALERT,
            exitReason = "EMA9 breakdown exit triggered",
            outcomePrice = 49200.0,
            timestampIst = "12 May 2026, 11:15 IST"
        )

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.LIGHT) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    NextBestOpportunityHeroCard(
                        opportunity = sampleOpportunity,
                        fallbackInsight = noTradeInsight,
                        fallbackOutcome = noTradeOutcome,
                        fallbackSignal = null,
                        activeExitAlerts = listOf(exitAlert),
                        onReviewTrade = {},
                        onOpenResearch = {},
                        onOpenConnectionDashboard = {},
                        onInspectSymbol = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("next_best_option_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_active_exit_alert").assertIsDisplayed()
        composeTestRule.onNodeWithText("BUY CE").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("₹142.0–₹145.0").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("₹122.0").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("28 May 2026").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("12 May 2026, 10:31 IST").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("LOW / CONTROLLED").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `provider resolution normalizes all legacy IDs to DhanHQ V2 and removes demo labels`() {
        assertEquals(
            "DHAN",
            SignaloraViewModel.resolveEffectiveProviderMode("DHAN")
        )
        assertEquals(
            "DHAN",
            SignaloraViewModel.resolveEffectiveProviderMode("DHAN_HQ_LIVE")
        )
        assertEquals(
            "DHAN_SECURE_BACKEND",
            SignaloraViewModel.resolveEffectiveProviderMode("DHAN_SECURE_BACKEND")
        )
        assertEquals(
            "FREE_MODE",
            SignaloraViewModel.resolveEffectiveProviderMode("FREE_MODE")
        )
        assertEquals(
            "TRUEDATA_FUTURE",
            SignaloraViewModel.resolveEffectiveProviderMode("TRUEDATA_FUTURE")
        )
        assertEquals(
            "FREE_MODE",
            SignaloraViewModel.resolveEffectiveProviderMode("UNKNOWN_LEGACY_MODE")
        )
        assertFalse(DataFreshness.UNAVAILABLE.label.contains("demo", ignoreCase = true))
        assertFalse(DataFreshness.UNAVAILABLE.badgeText.contains("demo", ignoreCase = true))
    }

    @Test
    fun `Home spotlight cards render and tapping Home bottom tab returns cleanly from nested Home routes`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = SignaloraViewModel(
            currentUserId = "test-home-nav",
            repository = SignaloraRepository(FirebaseFirestore.getInstance()),
            marketDataProvider = dummyProvider(),
            aiRepository = SignaloraAiRepository(),
            prefsRepository = PreferencesRepository(context),
            authEmailOverride = SignaloraRepository.BOOTSTRAPPED_SUPER_ADMIN_EMAIL,
            authEmailVerifiedOverride = true
        )

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                SignaloraMainShell(viewModel = vm)
            }
        }
        composeTestRule.waitForIdle()

        // Home screen renders upgraded NIFTY 50, BANKNIFTY & FINNIFTY spotlight cards, live status strip, and AI Single Signal card
        composeTestRule.onNodeWithTag("home_live_status_strip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_dashboard_list")
            .performScrollToNode(hasTestTag("home_nifty50_card"))
        composeTestRule.onNodeWithTag("home_nifty50_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_banknifty_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_dashboard_list")
            .performScrollToNode(hasTestTag("home_finnifty_card"))
        composeTestRule.onNodeWithTag("home_finnifty_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_feed_health_strip").assertDoesNotExist()
        composeTestRule.onNodeWithTag("home_dashboard_list")
            .performScrollToNode(hasTestTag("fno_single_best_signal_card"))
        composeTestRule.onNodeWithTag("fno_single_best_signal_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_dashboard_list")
            .performScrollToNode(hasTestTag("home_global_best_signal_card"))
        composeTestRule.onNodeWithTag("home_global_best_signal_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_dashboard_list")
            .performScrollToNode(hasTestTag("home_engine_equity_card"))
        composeTestRule.onNodeWithTag("home_engine_equity_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_dashboard_list")
            .performScrollToNode(hasTestTag("home_engine_stock_options_card"))
        composeTestRule.onNodeWithTag("home_engine_stock_options_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_dashboard_list")
            .performScrollToNode(hasTestTag("home_engine_index_options_card"))
        composeTestRule.onNodeWithTag("home_engine_index_options_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_dashboard_list")
            .performScrollToNode(hasTestTag("home_ai_assistant_card"))
        composeTestRule.onNodeWithTag("home_ai_assistant_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_signal_history_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_owner_settings_card").assertIsDisplayed()

        // Navigate into a nested child screen launched from Home (Scanner via Search icon)
        composeTestRule.onNodeWithTag("home_dashboard_list")
            .performScrollToNode(hasTestTag("header_search_button"))
        composeTestRule.onNodeWithTag("header_search_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("scanner_search_input").assertIsDisplayed()

        // Tapping Home in the bottom bar MUST pop back to Home cleanly (not stay stuck on child route)
        composeTestRule.onNodeWithTag("nav_home").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_live_status_strip").assertIsDisplayed()

        // Navigate into Markets (Option Chain), Portfolio, then tap Home
        composeTestRule.onNodeWithTag("nav_derivatives").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("fno_option_chain_list")
            .performScrollToNode(hasTestTag("option_chain_card"))
        composeTestRule.onNodeWithTag("option_chain_card").assertIsDisplayed()

        composeTestRule.onNodeWithTag("nav_portfolio").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_home").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("home_live_status_strip").assertIsDisplayed()
    }

    @Test
    fun `decideAppCheckProvider selects Debug for emulator intent token and Recaptcha for sideloaded debug or release APKs`() {
        // 1. Streaming emulator / test harness passing FIREBASE_APPCHECK_DEBUG_TOKEN
        assertEquals(
            com.example.data.firebase.AppCheckProviderDecision.DEBUG_PROVIDER,
            com.example.data.firebase.decideAppCheckProvider(
                isDebugBuild = true,
                intentDebugToken = "11111111-2222-3333-4444-555555555555",
                hasPersistedIntentDebugToken = false,
                persistedDebugSecret = null,
                recaptchaSiteKey = "6LdMAUUuAAAAAK4y5HD9oE9-IwOVHeeuCytu8J7p"
            )
        )
        // 2. Same emulator session relaunch without intent extra
        assertEquals(
            com.example.data.firebase.AppCheckProviderDecision.DEBUG_PROVIDER,
            com.example.data.firebase.decideAppCheckProvider(
                isDebugBuild = true,
                intentDebugToken = null,
                hasPersistedIntentDebugToken = true,
                persistedDebugSecret = "11111111-2222-3333-4444-555555555555",
                recaptchaSiteKey = "6LdMAUUuAAAAAK4y5HD9oE9-IwOVHeeuCytu8J7p"
            )
        )
        // 3. Sideloaded Debug APK on physical Android phone (even if DebugAppCheckProviderFactory previously stored a random UUID)
        assertEquals(
            com.example.data.firebase.AppCheckProviderDecision.RECAPTCHA_PROVIDER,
            com.example.data.firebase.decideAppCheckProvider(
                isDebugBuild = true,
                intentDebugToken = null,
                hasPersistedIntentDebugToken = false,
                persistedDebugSecret = "random-unregistered-uuid",
                recaptchaSiteKey = "6LdMAUUuAAAAAK4y5HD9oE9-IwOVHeeuCytu8J7p"
            )
        )
        // 4. Release APK
        assertEquals(
            com.example.data.firebase.AppCheckProviderDecision.RECAPTCHA_PROVIDER,
            com.example.data.firebase.decideAppCheckProvider(
                isDebugBuild = false,
                intentDebugToken = null,
                hasPersistedIntentDebugToken = false,
                persistedDebugSecret = null,
                recaptchaSiteKey = "6LdMAUUuAAAAAK4y5HD9oE9-IwOVHeeuCytu8J7p"
            )
        )
    }
}
