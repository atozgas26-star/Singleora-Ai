package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.firebase.AuthSessionUser
import com.example.data.firebase.SignaloraAiRepository
import com.example.data.firebase.SignaloraAuthGateway
import com.example.data.firebase.SignaloraRepository
import com.example.data.local.PreferencesRepository
import com.example.data.market.ExchangeInstrumentRecord
import com.example.data.market.IndependentProviderConfig
import com.example.data.market.LiveMarketTick
import com.example.data.market.MarketDataProvider
import com.example.data.market.ProviderConnectionTestResult
import com.example.data.market.WebSocketFeedMetrics
import com.example.domain.model.BuildupType
import com.example.domain.model.DataFreshness
import com.example.domain.model.FuturesContract
import com.example.domain.model.Instrument
import com.example.domain.model.MarketQuote
import com.example.domain.model.NewsEventItem
import com.example.domain.model.OptionChainSnapshot
import com.example.domain.model.ProviderTelemetry
import com.example.domain.model.RbacTier
import com.example.domain.model.Timeframe
import com.example.domain.model.UserProfile
import com.example.domain.model.UserRole
import com.example.domain.security.AuthSecurityManager
import com.example.domain.security.SessionValidityStatus
import com.example.ui.auth.AuthScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.SignaloraTheme
import com.example.ui.viewmodel.SignaloraViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Comprehensive verification suite for SIGNALORA AI Secure Login & Password System:
 * 1. Correct password login
 * 2. Incorrect password rejection & temporary lockout
 * 3. Forgot Password flow (email verification + non-enumerating confirmation)
 * 4. Password policy & Password Change / Password Link
 * 5. Session persistence (Remember Me ON/OFF & automatic expiration)
 * 6. Secure Logout & Logout from All Devices
 * 7. Owner RBAC permissions (verified Owner vs Non-Owner)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthSecurityAndLoginTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeAuthGateway(
        private val validEmail: String = "owner.test@signalora.in",
        initialPassword: String = "Str0ng#Pass2026!",
        initialProviders: List<String> = listOf("password"),
        private val emailVerified: Boolean = true
    ) : SignaloraAuthGateway {
        private var currentPassword: String = initialPassword
        private var providers: MutableList<String> = initialProviders.toMutableList()
        private var signedInUser: AuthSessionUser? = null
        val resetEmailsRequested = mutableListOf<String>()
        var changePasswordCallCount = 0
        var linkPasswordCallCount = 0
        var signOutCallCount = 0

        fun seedSignedInUser(email: String = validEmail) {
            signedInUser = AuthSessionUser(
                uid = "uid_test_1",
                email = email,
                displayName = "Signalora Owner",
                isEmailVerified = emailVerified,
                providerIds = providers.toList()
            )
        }

        override fun currentSessionUser(): AuthSessionUser? = signedInUser

        override suspend fun signInWithEmailAndPassword(
            email: String,
            password: String
        ): Result<AuthSessionUser> {
            return if (email.equals(validEmail, ignoreCase = true) && password == currentPassword) {
                seedSignedInUser(email)
                Result.success(signedInUser!!)
            } else {
                Result.failure(
                    IllegalStateException(
                        AuthSecurityManager.mapAuthErrorToUserMessage("ERROR_INVALID_CREDENTIAL", null)
                    )
                )
            }
        }

        override suspend fun createAccountWithEmailAndPassword(
            email: String,
            password: String,
            displayName: String
        ): Result<AuthSessionUser> {
            currentPassword = password
            if (!providers.contains("password")) providers.add("password")
            seedSignedInUser(email)
            return Result.success(signedInUser!!)
        }

        override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
            resetEmailsRequested.add(email)
            return Result.success(Unit)
        }

        override suspend fun changePassword(
            currentPassword: String,
            newPassword: String
        ): Result<Unit> {
            changePasswordCallCount++
            if (currentPassword != this.currentPassword) {
                return Result.failure(IllegalStateException("Invalid current password."))
            }
            this.currentPassword = newPassword
            return Result.success(Unit)
        }

        override suspend fun linkEmailPasswordToCurrentUser(
            email: String,
            newPassword: String
        ): Result<Unit> {
            linkPasswordCallCount++
            this.currentPassword = newPassword
            if (!providers.contains("password")) providers.add("password")
            signedInUser = signedInUser?.copy(providerIds = providers.toList())
            return Result.success(Unit)
        }

        override suspend fun sendEmailVerification(): Result<Unit> = Result.success(Unit)

        override suspend fun reloadCurrentUser(): Result<AuthSessionUser?> = Result.success(signedInUser)

        override fun signOut() {
            signOutCallCount++
            signedInUser = null
        }
    }

    private fun dummyMarketProvider(): MarketDataProvider = object : MarketDataProvider {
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
            providerMode = "PUBLIC_DELAYED_FEED",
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

    @Before
    fun setup() {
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
        val prefs = PreferencesRepository(context)
        runBlocking {
            prefs.clearFailedLoginAttempts()
            prefs.clearLocalSessionOnLogout(preserveRememberedEmail = false)
        }
    }

    @Test
    fun passwordPolicy_enforcesLengthUpperLowerDigitSpecialAndNoSpaces() {
        assertFalse(AuthSecurityManager.validatePasswordPolicy("Ab1!").isValid)
        assertFalse(AuthSecurityManager.validatePasswordPolicy("lowercase1!").isValid)
        assertFalse(AuthSecurityManager.validatePasswordPolicy("UPPERCASE1!").isValid)
        assertFalse(AuthSecurityManager.validatePasswordPolicy("NoDigitsHere!").isValid)
        assertFalse(AuthSecurityManager.validatePasswordPolicy("NoSpecial123").isValid)
        assertFalse(AuthSecurityManager.validatePasswordPolicy("Has Space1!").isValid)
        assertFalse(AuthSecurityManager.validatePasswordPolicy("Trader123!@", "trader@signalora.in").isValid)

        val strong = AuthSecurityManager.validatePasswordPolicy("S1gnalora#2026!", "owner@domain.com")
        assertTrue(strong.isValid)
        assertTrue(strong.strengthScore >= 75)
        assertTrue(strong.criteria.all { it.satisfied })
    }

    @Test
    fun authScreen_correctPasswordLogin_succeedsAndPersistsSession() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesRepository(context)
        val fakeGateway = FakeAuthGateway(
            validEmail = "trader.valid@signalora.in",
            initialPassword = "Valid#Password9"
        )
        var loggedInEmail: String? = null
        var loggedInRememberMe: Boolean? = null

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                AuthScreen(
                    onAuthSuccess = { email, rememberMe ->
                        loggedInEmail = email
                        loggedInRememberMe = rememberMe
                    },
                    preferencesRepository = prefs,
                    authGateway = fakeGateway
                )
            }
        }

        composeTestRule.onNodeWithTag("auth_brand_logo").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_email_input").performScrollTo().performTextInput("trader.valid@signalora.in")
        composeTestRule.onNodeWithTag("auth_password_input").performScrollTo().performTextInput("Valid#Password9")
        composeTestRule.onNodeWithTag("auth_toggle_password_visibility").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("auth_login_button").performScrollTo().performClick()

        composeTestRule.waitUntil(timeoutMillis = 3_000L) { loggedInEmail != null }
        assertEquals("trader.valid@signalora.in", loggedInEmail)
        assertEquals(true, loggedInRememberMe)

        val savedPrefs = runBlocking { prefs.preferencesFlow.first() }
        assertEquals("trader.valid@signalora.in", savedPrefs.rememberedEmail)
        assertTrue(savedPrefs.sessionStartedAtEpochMs > 0L)
        assertEquals(0, savedPrefs.failedLoginAttempts)
    }

    @Test
    fun authScreen_incorrectPasswordRejection_locksOutAfterFiveFailures() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesRepository(context)
        val fakeGateway = FakeAuthGateway(
            validEmail = "trader.lock@signalora.in",
            initialPassword = "Correct#Password9"
        )
        var loginSucceeded = false
        val fixedNow = 1_750_000_000_000L

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                AuthScreen(
                    onAuthSuccess = { _, _ -> loginSucceeded = true },
                    preferencesRepository = prefs,
                    authGateway = fakeGateway,
                    nowProvider = { fixedNow }
                )
            }
        }

        composeTestRule.onNodeWithTag("auth_email_input").performScrollTo().performTextInput("trader.lock@signalora.in")
        composeTestRule.onNodeWithTag("auth_password_input").performScrollTo().performTextInput("Wrong#Password9")

        repeat(5) {
            composeTestRule.onNodeWithTag("auth_login_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
        }

        assertFalse(loginSucceeded)
        composeTestRule.onNodeWithTag("auth_error_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_lockout_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_login_button").assertIsNotEnabled()
    }

    @Test
    fun authScreen_forgotPasswordFlow_sendsResetLinkAndShowsNonEnumeratingConfirmation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesRepository(context)
        val fakeGateway = FakeAuthGateway()

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                AuthScreen(
                    onAuthSuccess = { _, _ -> },
                    preferencesRepository = prefs,
                    authGateway = fakeGateway
                )
            }
        }

        composeTestRule.onNodeWithTag("auth_forgot_password_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("auth_forgot_password_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_reset_email_input").performTextClearance()
        composeTestRule.onNodeWithTag("auth_reset_email_input").performTextInput("atozgas26@gmail.com")
        composeTestRule.onNodeWithTag("auth_send_reset_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 3_000L) {
            fakeGateway.resetEmailsRequested.contains("atozgas26@gmail.com")
        }
        composeTestRule.onNodeWithTag("auth_reset_confirmation").assertIsDisplayed()
        // Never exposes any existing password text
        composeTestRule.onNodeWithText("Str0ng#Pass2026!", substring = true).assertDoesNotExist()
    }

    @Test
    fun passwordChangeAndLinking_enforcesReauthAndPolicyInViewModel() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesRepository(context)
        val db = FirebaseFirestore.getInstance()
        val fakeGateway = FakeAuthGateway(
            validEmail = "atozgas26@gmail.com",
            initialPassword = "Old#Password2025",
            initialProviders = listOf("password", "google.com")
        ).also { it.seedSignedInUser("atozgas26@gmail.com") }

        val vm = SignaloraViewModel(
            currentUserId = "owner_uid_1",
            repository = SignaloraRepository(db),
            marketDataProvider = dummyMarketProvider(),
            aiRepository = SignaloraAiRepository(),
            prefsRepository = prefs,
            authEmailOverride = "atozgas26@gmail.com",
            authEmailVerifiedOverride = true,
            authGateway = fakeGateway
        )

        // Weak new password is rejected before hitting auth gateway
        vm.changeAccountPassword("Old#Password2025", "weak", "weak")
        assertEquals(0, fakeGateway.changePasswordCallCount)
        assertTrue(vm.feedbackMessage.value.orEmpty().contains("8 characters", ignoreCase = true))

        // Wrong current password rejected
        vm.changeAccountPassword("Wrong#Password99", "New#StrongPass2026", "New#StrongPass2026")
        awaitLooperCondition { vm.feedbackMessage.value.orEmpty().contains("Invalid current password", ignoreCase = true) }
        assertEquals(1, fakeGateway.changePasswordCallCount)
        assertTrue(vm.feedbackMessage.value.orEmpty().contains("Invalid current password", ignoreCase = true))

        // Valid current + strong new password succeeds
        var changed = false
        vm.changeAccountPassword(
            currentPassword = "Old#Password2025",
            newPassword = "New#StrongPass2026",
            confirmNewPassword = "New#StrongPass2026",
            onSuccess = { changed = true }
        )
        awaitLooperCondition { changed }
        assertTrue(changed)
        assertEquals(2, fakeGateway.changePasswordCallCount)

        // Login with new password succeeds, old password fails
        val oldLogin = runBlocking { fakeGateway.signInWithEmailAndPassword("atozgas26@gmail.com", "Old#Password2025") }
        val newLogin = runBlocking { fakeGateway.signInWithEmailAndPassword("atozgas26@gmail.com", "New#StrongPass2026") }
        assertTrue(oldLogin.isFailure)
        assertTrue(newLogin.isSuccess)
    }

    @Test
    fun sessionPersistence_rememberMeExpiryAndLogoutAllDevicesEnforced() {
        val now = 1_750_000_000_000L
        val oneHourAgo = now - (60L * 60L * 1000L)
        val twentyFiveHoursAgo = now - (25L * 60L * 60L * 1000L)
        val fortyMinsAgo = now - (40L * 60L * 1000L)

        // 1. Remember Me ON within 24h window -> VALID on cold restart
        assertEquals(
            SessionValidityStatus.VALID,
            AuthSecurityManager.evaluateSessionValidity(
                hasAuthenticatedInProcess = false,
                rememberMeEnabled = true,
                sessionStartedAtEpochMs = oneHourAgo,
                sessionLastActiveAtEpochMs = oneHourAgo,
                sessionRevokedAfterEpochMs = 0L,
                sessionExpiryHours = 24L,
                nowEpochMs = now
            )
        )

        // 2. Remember Me OFF on cold restart -> REQUIRES LOGIN
        assertEquals(
            SessionValidityStatus.REQUIRES_LOGIN_REMEMBER_ME_DISABLED,
            AuthSecurityManager.evaluateSessionValidity(
                hasAuthenticatedInProcess = false,
                rememberMeEnabled = false,
                sessionStartedAtEpochMs = oneHourAgo,
                sessionLastActiveAtEpochMs = now - 5_000L,
                sessionRevokedAfterEpochMs = 0L,
                sessionExpiryHours = 24L,
                nowEpochMs = now
            )
        )

        // 3. Automatic session expiration (> 24h) -> EXPIRED_ABSOLUTE
        assertEquals(
            SessionValidityStatus.EXPIRED_ABSOLUTE,
            AuthSecurityManager.evaluateSessionValidity(
                hasAuthenticatedInProcess = true,
                rememberMeEnabled = true,
                sessionStartedAtEpochMs = twentyFiveHoursAgo,
                sessionLastActiveAtEpochMs = now - 5_000L,
                sessionRevokedAfterEpochMs = 0L,
                sessionExpiryHours = 24L,
                nowEpochMs = now
            )
        )

        // 4. Remember Me OFF + 40m idle -> EXPIRED_IDLE
        assertEquals(
            SessionValidityStatus.EXPIRED_IDLE,
            AuthSecurityManager.evaluateSessionValidity(
                hasAuthenticatedInProcess = true,
                rememberMeEnabled = false,
                sessionStartedAtEpochMs = fortyMinsAgo,
                sessionLastActiveAtEpochMs = fortyMinsAgo,
                sessionRevokedAfterEpochMs = 0L,
                sessionExpiryHours = 24L,
                nowEpochMs = now
            )
        )

        // 5. Logout from All Devices (revoked timestamp newer than session start) -> REVOKED_ALL_DEVICES
        assertEquals(
            SessionValidityStatus.REVOKED_ALL_DEVICES,
            AuthSecurityManager.evaluateSessionValidity(
                hasAuthenticatedInProcess = true,
                rememberMeEnabled = true,
                sessionStartedAtEpochMs = oneHourAgo,
                sessionLastActiveAtEpochMs = now - 5_000L,
                sessionRevokedAfterEpochMs = now - 1_000L,
                sessionExpiryHours = 24L,
                nowEpochMs = now
            )
        )
    }

    @Test
    fun ownerPermissions_verifiedOwnerGrantedFullAccessAndNonOwnerBlocked() {
        val verifiedOwnerTier = SignaloraViewModel.computeRbacTier(
            profile = null,
            adminDoc = null,
            authIdentity = "atozgas26@gmail.com" to true
        )
        assertEquals(RbacTier.OWNER, verifiedOwnerTier)
        assertTrue(verifiedOwnerTier.canViewControlCentre)
        assertTrue(verifiedOwnerTier.canManageAdminsAndSystemConfig)
        assertTrue(verifiedOwnerTier.canEditEngineControls)

        // Unverified spoof of owner email must NOT get Owner privileges
        val unverifiedSpoofTier = SignaloraViewModel.computeRbacTier(
            profile = null,
            adminDoc = null,
            authIdentity = "atozgas26@gmail.com" to false
        )
        assertEquals(RbacTier.NON_OWNER, unverifiedSpoofTier)
        assertFalse(unverifiedSpoofTier.canViewControlCentre)

        // Regular trader blocked from Owner Control Centre
        val regularTraderTier = SignaloraViewModel.computeRbacTier(
            profile = UserProfile(userId = "u2", email = "regular@trader.in", role = UserRole.FREE_USER.name),
            adminDoc = null,
            authIdentity = "regular@trader.in" to true
        )
        assertEquals(RbacTier.NON_OWNER, regularTraderTier)
        assertFalse(regularTraderTier.canViewControlCentre)
        assertFalse(regularTraderTier.canManageAdminsAndSystemConfig)
    }

    @Test
    fun authScreen_googleSignInPreservedAlongsideEmailPassword() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesRepository(context)
        val fakeGateway = FakeAuthGateway()

        composeTestRule.setContent {
            SignaloraTheme(themeMode = AppThemeMode.DARK) {
                AuthScreen(
                    onAuthSuccess = { _, _ -> },
                    preferencesRepository = prefs,
                    authGateway = fakeGateway
                )
            }
        }

        composeTestRule.onNodeWithTag("auth_email_input").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_password_input").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_remember_me_checkbox").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_forgot_password_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("auth_login_button").performScrollTo().assertIsEnabled()
        composeTestRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun googleOwnerLinkingPasswordAndSecureLogout_clearsSessionCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesRepository(context)
        val db = FirebaseFirestore.getInstance()
        val fakeGateway = FakeAuthGateway(
            validEmail = "atozgas26@gmail.com",
            initialPassword = "",
            initialProviders = listOf("google.com")
        ).also { it.seedSignedInUser("atozgas26@gmail.com") }

        val vm = SignaloraViewModel(
            currentUserId = "owner_uid_link",
            repository = SignaloraRepository(db),
            marketDataProvider = dummyMarketProvider(),
            aiRepository = SignaloraAiRepository(),
            prefsRepository = prefs,
            authEmailOverride = "atozgas26@gmail.com",
            authEmailVerifiedOverride = true,
            authGateway = fakeGateway
        )

        var linked = false
        vm.linkEmailPasswordAccount("Owner#Secure2026!", "Owner#Secure2026!", onSuccess = { linked = true })
        awaitLooperCondition { linked }
        assertTrue(linked)
        assertEquals(1, fakeGateway.linkPasswordCallCount)
        assertTrue(vm.authSessionUser.value?.hasPasswordProvider == true)

        runBlocking {
            prefs.recordSuccessfulLogin("atozgas26@gmail.com", rememberMe = true, nowEpochMs = 1_750_000_000_000L)
        }
        vm.prepareForLocalLogout()
        awaitLooperCondition {
            runBlocking { prefs.preferencesFlow.first().sessionStartedAtEpochMs == 0L }
        }
        val afterLogout = runBlocking { prefs.preferencesFlow.first() }
        assertEquals(0L, afterLogout.sessionStartedAtEpochMs)
        assertEquals(0L, afterLogout.sessionLastActiveAtEpochMs)
    }

    @Test
    fun credentialRejectionClassifier_excludesNetworkAndConfigErrorsFromLockout() {
        // Genuine wrong-credential / throttle errors must count toward lockout
        assertTrue(AuthSecurityManager.isCredentialRejectionError("ERROR_INVALID_CREDENTIAL", null))
        assertTrue(AuthSecurityManager.isCredentialRejectionError("ERROR_WRONG_PASSWORD", null))
        assertTrue(AuthSecurityManager.isCredentialRejectionError("ERROR_USER_NOT_FOUND", null))
        assertTrue(AuthSecurityManager.isCredentialRejectionError("ERROR_INVALID_LOGIN_CREDENTIALS", null))
        assertTrue(AuthSecurityManager.isCredentialRejectionError("ERROR_TOO_MANY_REQUESTS", null))
        assertTrue(
            AuthSecurityManager.isCredentialRejectionError(
                null,
                "The supplied auth credential is incorrect, malformed or has expired."
            )
        )

        // Network outages, Firebase Console disabled provider, and App Check failures must NOT lock out the user
        assertFalse(AuthSecurityManager.isCredentialRejectionError("ERROR_NETWORK_REQUEST_FAILED", "A network error occurred"))
        assertFalse(AuthSecurityManager.isCredentialRejectionError("ERROR_OPERATION_NOT_ALLOWED", "Password sign-in is disabled"))
        assertFalse(AuthSecurityManager.isCredentialRejectionError(null, "App Check token is invalid"))
        assertFalse(AuthSecurityManager.isCredentialRejectionError(null, "Unable to resolve host"))
    }

    @Test
    fun remoteSessionRevocation_respectsClockSkewGraceWindow() {
        val now = 1_750_000_000_000L
        val sessionStart = now - 10_000L

        // Slight server/device clock skew (+2s) must NOT bounce a fresh re-login
        assertEquals(
            SessionValidityStatus.VALID,
            AuthSecurityManager.evaluateSessionValidity(
                hasAuthenticatedInProcess = true,
                rememberMeEnabled = true,
                sessionStartedAtEpochMs = sessionStart,
                sessionLastActiveAtEpochMs = now,
                sessionRevokedAfterEpochMs = sessionStart + 2_000L,
                sessionExpiryHours = 24L,
                nowEpochMs = now
            )
        )

        // Genuine revocation (> 5s after session start) must revoke the session
        assertEquals(
            SessionValidityStatus.REVOKED_ALL_DEVICES,
            AuthSecurityManager.evaluateSessionValidity(
                hasAuthenticatedInProcess = true,
                rememberMeEnabled = true,
                sessionStartedAtEpochMs = sessionStart,
                sessionLastActiveAtEpochMs = now,
                sessionRevokedAfterEpochMs = sessionStart + 10_000L,
                sessionExpiryHours = 24L,
                nowEpochMs = now
            )
        )
    }

    private fun awaitLooperCondition(timeoutMs: Long = 4_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
}
