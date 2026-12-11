package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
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
                AuthScreen(onAuthSuccess = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("SIGNALORA AI").assertIsDisplayed()
        composeTestRule.onNodeWithText("Smart Signals. Smarter Trading.").assertIsDisplayed()
        composeTestRule.onNodeWithText("100% Free • Deterministic TA + AI Signals")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Capital Protection & Compliance Gate")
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
    fun `stoxkart top header and 5-tab bottom navigation render required trading tabs`() {
        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.LIGHT) {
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
        composeTestRule.onNodeWithTag("header_search_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("alerts_bell_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("header_profile_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Home").assertIsDisplayed()
        composeTestRule.onNodeWithText("Watchlist").assertIsDisplayed()
        composeTestRule.onNodeWithText("Portfolio").assertIsDisplayed()
        composeTestRule.onNodeWithText("Orders").assertIsDisplayed()
        composeTestRule.onNodeWithText("Research").assertIsDisplayed()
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
}

