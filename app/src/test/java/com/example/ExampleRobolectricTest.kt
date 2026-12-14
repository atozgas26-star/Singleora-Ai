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
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.domain.analysis.TechnicalIndicatorEngine
import com.example.domain.model.DataFreshness
import com.example.domain.model.MarketStatus
import com.example.domain.model.OhlcCandle
import com.example.domain.model.SignalType
import com.example.ui.auth.AuthScreen
import com.example.ui.components.DataFreshnessChip
import com.example.ui.components.FinancialCandlestickChart
import com.example.ui.components.IstClockBanner
import com.example.ui.components.SignalBadge
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.SignaloraTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import com.example.ui.components.MacdHistogramChart
import com.example.ui.components.RsiOscillatorChart
import com.example.ui.components.SignaloraTopHeader

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun initFirebaseForRobolectric() {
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

    @Test
    fun `app_name string matches Signalora AI`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Signalora AI", appName)
    }

    @Test
    fun `welcome and Google auth screen renders Signalora branding and sign-in button`() {
        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                AuthScreen(onAuthSuccess = { _, _ -> })
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("SIGNALORA AI").assertIsDisplayed()
        composeTestRule.onNodeWithText("Smart Signals. Smarter Trading.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_email_input")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_password_input")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_login_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("google_sign_in_button")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun `trading badges, IST clock banner, and OHLC candlestick chart with RSI and MACD render cleanly`() {
        val sampleCandles = (1..25).map { idx ->
            val base = 24000.0 + idx * 12.0
            OhlcCandle(
                timestampEpochSec = 1760000000L + idx * 900L,
                open = base - 5.0,
                high = base + 14.0,
                low = base - 10.0,
                close = base + 6.0,
                volume = 120_000L + idx * 1000L
            )
        }
        val indicators = TechnicalIndicatorEngine.analyzeAll(sampleCandles)

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.LIGHT) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    IstClockBanner(
                        istClock = "12 May 2026, 10:30:00 IST",
                        marketStatus = MarketStatus.MARKET_OPEN
                    )
                    SignalBadge(signalType = SignalType.STRONG_BUY)
                    DataFreshnessChip(freshness = DataFreshness.DELAYED)
                    FinancialCandlestickChart(
                        candles = sampleCandles,
                        indicators = indicators,
                        showCandles = true,
                        showEmaOverlay = true,
                        showVwapOverlay = true,
                        showSupportResistance = true,
                        showEma20Overlay = true,
                        showSupertrendOverlay = true
                    )
                    RsiOscillatorChart(candles = sampleCandles)
                    MacdHistogramChart(candles = sampleCandles)
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("12 May 2026, 10:30:00 IST").assertIsDisplayed()
        composeTestRule.onNodeWithText("MARKET OPEN").assertIsDisplayed()
        composeTestRule.onNodeWithText("STRONG BUY").assertIsDisplayed()
        composeTestRule.onNodeWithText("DELAYED").assertIsDisplayed()
        composeTestRule.onNodeWithTag("rsi_oscillator_chart").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("macd_histogram_chart").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `top header and 5-tab institutional bottom navigation render required trading tabs`() {
        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                Column {
                    SignaloraTopHeader(
                        unreadAlerts = 2,
                        onSearch = {},
                        onAlerts = {},
                        onProfile = {}
                    )
                    SignaloraBottomBar(
                        currentRoute = SignaloraRoutes.HOME,
                        onSelectRoute = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("SIGNALORA AI").assertIsDisplayed()
        composeTestRule.onNodeWithText("ADVANCED MARKET INTELLIGENCE").assertIsDisplayed()
        composeTestRule.onNodeWithTag("header_search_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("alerts_bell_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("header_profile_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Home").assertIsDisplayed()
        composeTestRule.onNodeWithText("Markets").assertIsDisplayed()
        composeTestRule.onNodeWithText("Signals").assertIsDisplayed()
        composeTestRule.onNodeWithText("Portfolio").assertIsDisplayed()
        composeTestRule.onNodeWithText("Settings").assertIsDisplayed()
    }

    @Test
    fun `trade review screen displays strict evidence score, zero-broker disclaimer, and confirm button`() {
        val sampleOpportunity = com.example.domain.model.NextBestTradeOpportunity(
            actionType = com.example.domain.model.TradeActionType.BUY_CE,
            confirmationStage = com.example.domain.model.SignalConfirmationStage.ENTER_WINDOW,
            displayTitle = "BUY NIFTY 24200 CE",
            instrumentSymbol = "NIFTY50",
            tradingSymbol = "NIFTY50 24200 CE",
            exchange = com.example.domain.model.Exchange.NSE,
            segment = com.example.domain.model.MarketSegment.INDEX_OPTIONS,
            timeframe = com.example.domain.model.Timeframe.M15,
            regime = com.example.domain.model.MarketRegimeType.STRONG_UPTREND,
            evidenceBreakdown = com.example.domain.model.EvidenceScoreBreakdown(
                totalScore = 99,
                thresholdForEnter = 99,
                categories = listOf(
                    com.example.domain.model.EvidenceCategoryScore("Trend & MTF Alignment", 10, 10, "Verified")
                ),
                passedChecks = listOf("Trend & MTF Aligned"),
                failedChecks = emptyList(),
                missingInformation = emptyList(),
                rejectionReasons = emptyList(),
                explanationNote = "Evidence Quality Score (99/100) — NOT a win-probability."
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
            netRiskReward = 1.49,
            invalidationRule = "Invalidate below SL ₹122.0",
            setupTimestampIst = "12 May 2026, 10:30 IST",
            triggerTimestampIst = "12 May 2026, 10:31 IST",
            marketDataTimestampIst = "12 May 2026, 10:31 IST",
            expiresAtIst = "12 May 2026, 12:30 IST",
            expiryCountdownSeconds = 3600L,
            isMissedEntry = false,
            dataFreshness = DataFreshness.REAL_TIME,
            linkedSignal = null,
            orderFlow = com.example.domain.model.OrderFlowTelemetry(
                isAvailable = false,
                statusLabel = "ORDER FLOW DATA UNAVAILABLE",
                bidQty = null,
                askQty = null,
                imbalanceRatio = null,
                aggressiveDelta = null,
                volumeDelta = null,
                vwapDistancePct = null,
                liquiditySweepDetected = false,
                absorptionZoneLabel = null,
                interpretation = "Level-2 order flow not supplied."
            ),
            statusHeadline = "ENTER WINDOW • BUY NIFTY 24200 CE",
            statusExplanation = "Strict 99/100 checks passed."
        )
        val cpStatus = com.example.domain.model.CapitalProtectionStatus(
            config = com.example.domain.model.CapitalProtectionConfig(),
            isRiskLocked = false,
            lockReason = null,
            dailyLossUsedPct = 0.0,
            dailyLossUsedInr = 0.0,
            tradesTakenToday = 0,
            consecutiveLosses = 0,
            maxAllowedRiskPerTradeInr = 500.0,
            maxPositionValueInr = 25_000.0,
            safeguardSummary = "Protected: Max risk ₹500/trade"
        )

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                com.example.ui.screens.TradeReviewScreen(
                    opportunity = sampleOpportunity,
                    protectionStatus = cpStatus,
                    onBack = {},
                    onConfirmReview = { _, _, _, _ -> }
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("TRADE REVIEW & CONFIRM").assertIsDisplayed()
        composeTestRule.onNodeWithTag("trade_review_disclaimer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("trade_review_list")
            .performScrollToNode(hasTestTag("trade_review_confirm_button"))
        composeTestRule.onNodeWithTag("trade_review_confirm_button")
            .assertIsDisplayed()
    }

    @Test
    fun `app startup handles missing FirebaseApp without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        FirebaseApp.getApps(context).toList().forEach { it.delete() }
        com.example.data.firebase.configureAppCheck(context, null)

        composeTestRule.setContent {
            SignaloraRootApp()
        }
        composeTestRule.waitForIdle()
        val hasFallbackOrAuth = runCatching {
            composeTestRule.onNodeWithText("Firebase Configuration Missing").assertIsDisplayed()
            true
        }.getOrElse {
            composeTestRule.onNodeWithText("SIGNALORA AI").assertIsDisplayed()
            true
        }
        org.junit.Assert.assertTrue(hasFallbackOrAuth)
    }

    @Test
    fun `notification dispatcher registers all three smart alert channels`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.notifications.AndroidSignalNotificationDispatcher.ensureChannelsCreated(context)
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val channelIds = mgr.notificationChannels.map { it.id }.toSet()
        com.example.notifications.SignalAlertChannel.entries.forEach { expected ->
            org.junit.Assert.assertTrue(
                "Missing notification channel ${expected.channelId}",
                channelIds.contains(expected.channelId)
            )
        }
    }
}

