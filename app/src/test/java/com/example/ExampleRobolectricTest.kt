package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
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
    fun `trading badges, IST clock banner, and OHLC candlestick chart render cleanly`() {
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
                Column {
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
                        showSupportResistance = true
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("12 May 2026, 10:30:00 IST").assertIsDisplayed()
        composeTestRule.onNodeWithText("MARKET OPEN").assertIsDisplayed()
        composeTestRule.onNodeWithText("STRONG BUY").assertIsDisplayed()
        composeTestRule.onNodeWithText("DELAYED").assertIsDisplayed()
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
