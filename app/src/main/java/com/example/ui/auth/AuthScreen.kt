package com.example.ui.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.firebase.FirebaseAuthGateway
import com.example.data.firebase.SignaloraAuthGateway
import com.example.data.firebase.buildAppCheckTroubleshootingMessage
import com.example.data.firebase.isAppCheckTokenError
import com.example.data.firebase.readApkSigningSha256Short
import com.example.data.local.LocalAppPreferences
import com.example.data.local.PreferencesRepository
import com.example.domain.security.AuthSecurityManager
import com.example.domain.security.PasswordValidationResult
import com.example.domain.time.IndianMarketClock
import com.example.ui.theme.BuyGreen
import com.example.ui.theme.CharcoalBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.LocalSignaloraColors
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RoyalIndigo
import com.example.ui.theme.SellRed
import com.example.ui.theme.SignaloraMonoSmall
import com.example.ui.theme.WarningAmber
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@SuppressLint("DiscouragedApi")
private fun resolveDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier(
        "default_web_client_id",
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return try {
        context.getString(resId).takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}

/**
 * Exchanges a Google ID token for a Firebase Auth session while strictly separating
 * Firebase ID tokens from Firebase App Check tokens. If Firebase rejects due to an
 * expired or stale App Check token, performs one secure force-refresh via FirebaseAppCheck
 * and retries signInWithCredential without ever bypassing production enforcement.
 */
private suspend fun signInWithGoogleIdTokenResilient(
    context: Context,
    googleIdToken: String
) {
    val credential = GoogleAuthProvider.getCredential(googleIdToken, null)
    runCatching { FirebaseAppCheck.getInstance().getAppCheckToken(false).await() }
    try {
        Firebase.auth.signInWithCredential(credential).await()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (!isAppCheckTokenError(e)) throw e
        Log.w("Auth", "Sign-in rejected with App Check error; forcing one secure App Check token refresh.")
        val refreshAttempt = runCatching {
            FirebaseAppCheck.getInstance().getAppCheckToken(true).await()
        }
        if (refreshAttempt.isFailure) {
            val app = runCatching { FirebaseApp.getInstance() }.getOrNull()
            throw IllegalStateException(
                buildAppCheckTroubleshootingMessage(
                    projectId = app?.options?.projectId ?: "UNCONFIGURED",
                    packageId = context.packageName,
                    providerLabel = "reCAPTCHA Enterprise / App Check",
                    shaShort = readApkSigningSha256Short(context),
                    cause = refreshAttempt.exceptionOrNull()?.localizedMessage ?: e.localizedMessage
                ),
                e
            )
        }
        try {
            Firebase.auth.signInWithCredential(credential).await()
        } catch (retryEx: Exception) {
            if (isAppCheckTokenError(retryEx)) {
                val app = runCatching { FirebaseApp.getInstance() }.getOrNull()
                throw IllegalStateException(
                    buildAppCheckTroubleshootingMessage(
                        projectId = app?.options?.projectId ?: "UNCONFIGURED",
                        packageId = context.packageName,
                        providerLabel = "reCAPTCHA Enterprise / App Check",
                        shaShort = readApkSigningSha256Short(context),
                        cause = retryEx.localizedMessage
                    ),
                    retryEx
                )
            }
            throw retryEx
        }
    }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
): Job? {
    if (FirebaseApp.getApps(context).isEmpty()) {
        onUnauthenticated()
        return null
    }
    if (runCatching { Firebase.auth.currentUser }.getOrNull() != null) {
        onAuthSuccess()
        return null
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return null
    }
    val clientId = resolveDefaultWebClientId(context) ?: run {
        onUnauthenticated()
        return null
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    return scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                signInWithGoogleIdTokenResilient(context, token)
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: (email: String) -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context.")
        return
    }
    if (FirebaseApp.getApps(context).isEmpty()) {
        onAuthError("Firebase is not configured in this build (missing google-services.json).")
        return
    }
    val clientId = resolveDefaultWebClientId(context) ?: run {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val primaryRequest = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = try {
                credentialManager.getCredential(activity, primaryRequest).credential
            } catch (e: GetCredentialCancellationException) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (primaryEx: GetCredentialException) {
                Log.w("Auth", "Primary GetSignInWithGoogleOption failed (${primaryEx::class.simpleName}): ${primaryEx.message}")
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                credentialManager.getCredential(activity, fallbackRequest).credential
            }

            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                signInWithGoogleIdTokenResilient(context, token)
                val email = runCatching { Firebase.auth.currentUser?.email.orEmpty() }.getOrDefault("")
                onAuthSuccess(email)
            } else {
                onAuthError("Unexpected credential type returned.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            Log.e("Auth", "No Google credentials available", e)
            onAuthError("No Google account available on this device or Play Services OAuth verification failed. Please add/sign in to a Google account in Android Settings.")
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Google Sign-In failed. Check Google Play Services and internet connection.")
        }
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    preferencesRepository: PreferencesRepository? = null,
    preserveRememberedEmail: Boolean = true,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                runCatching {
                    preferencesRepository?.clearLocalSessionOnLogout(preserveRememberedEmail = preserveRememberedEmail)
                }
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                runCatching { Firebase.auth.signOut() }
                onSignOutComplete()
            }
        }
    }
}

private enum class AuthTabMode { SIGN_IN, CREATE_ACCOUNT }

@Composable
fun AuthScreen(
    onAuthSuccess: (email: String, rememberMe: Boolean) -> Unit,
    initialNotice: String? = null,
    allowSilentGoogleAutoSignIn: Boolean = false,
    preferencesRepository: PreferencesRepository? = null,
    initialPrefs: LocalAppPreferences? = null,
    onAuthAttemptStarted: () -> Unit = {},
    onAuthAttemptFinished: () -> Unit = {},
    authGateway: SignaloraAuthGateway? = null,
    nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val resolvedPrefsRepo = remember(context, preferencesRepository) {
        preferencesRepository ?: PreferencesRepository(context.applicationContext)
    }
    val resolvedAuthGateway = remember(context, authGateway) {
        authGateway ?: FirebaseAuthGateway(context.applicationContext)
    }
    val ext = LocalSignaloraColors.current

    val localPrefs by remember(resolvedPrefsRepo) {
        resolvedPrefsRepo.preferencesFlow
    }.collectAsStateWithLifecycle(initialValue = initialPrefs ?: LocalAppPreferences())

    var authMode by remember { mutableStateOf(AuthTabMode.SIGN_IN) }
    var emailInput by remember { mutableStateOf(initialPrefs?.rememberedEmail.orEmpty()) }
    var hasAppliedRememberedEmail by remember { mutableStateOf(!initialPrefs?.rememberedEmail.isNullOrBlank()) }
    var passwordInput by remember { mutableStateOf("") }
    var confirmPasswordInput by remember { mutableStateOf("") }
    var displayNameInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    var rememberMeChecked by remember { mutableStateOf(initialPrefs?.rememberMeEnabled ?: true) }
    var hasInitializedRememberMe by remember { mutableStateOf(initialPrefs != null) }

    // Mirror persisted lockout state locally so immediate UI updates & tests work deterministically
    var localFailedAttempts by remember { mutableIntStateOf(initialPrefs?.failedLoginAttempts ?: 0) }
    var localLockoutUntilMs by remember { mutableLongStateOf(initialPrefs?.lockoutUntilEpochMs ?: 0L) }
    var tickerNowMs by remember { mutableLongStateOf(nowProvider()) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoNotice by remember(initialNotice) { mutableStateOf(initialNotice) }
    var autoSignInJob by remember { mutableStateOf<Job?>(null) }

    // Forgot Password Modal state
    var showForgotPasswordDialog by remember { mutableStateOf(false) }
    var resetEmailInput by remember { mutableStateOf("") }
    var resetErrorMessage by remember { mutableStateOf<String?>(null) }
    var resetSentConfirmation by remember { mutableStateOf(false) }
    var isSendingReset by remember { mutableStateOf(false) }

    // Sync persisted preferences once real DataStore values emit
    LaunchedEffect(localPrefs.rememberedEmail, localPrefs.rememberMeEnabled, localPrefs.failedLoginAttempts, localPrefs.lockoutUntilEpochMs) {
        if (!hasAppliedRememberedEmail && localPrefs.rememberedEmail.isNotBlank()) {
            emailInput = localPrefs.rememberedEmail
            hasAppliedRememberedEmail = true
        }
        if (!hasInitializedRememberMe) {
            rememberMeChecked = localPrefs.rememberMeEnabled
            hasInitializedRememberMe = true
        }
        if (localPrefs.failedLoginAttempts > localFailedAttempts) {
            localFailedAttempts = localPrefs.failedLoginAttempts
        }
        if (localPrefs.lockoutUntilEpochMs > localLockoutUntilMs) {
            localLockoutUntilMs = localPrefs.lockoutUntilEpochMs
        }
    }

    val lockoutState = remember(localFailedAttempts, localLockoutUntilMs, tickerNowMs) {
        AuthSecurityManager.evaluateLockout(
            failedAttempts = localFailedAttempts,
            lockoutUntilEpochMs = localLockoutUntilMs,
            nowEpochMs = tickerNowMs
        )
    }

    // Live countdown tick while locked out
    LaunchedEffect(lockoutState.isLocked, localLockoutUntilMs) {
        while (localLockoutUntilMs > nowProvider()) {
            tickerNowMs = nowProvider()
            delay(1000L)
        }
        tickerNowMs = nowProvider()
    }

    // Only attempt silent Google auto-sign-in when Remember Me is active and NOT after explicit logout
    LaunchedEffect(allowSilentGoogleAutoSignIn) {
        if (!allowSilentGoogleAutoSignIn) return@LaunchedEffect
        withFrameNanos { }
        delay(450L)
        if (!localPrefs.rememberMeEnabled) return@LaunchedEffect
        autoSignInJob = attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {
                val signedEmail = runCatching { Firebase.auth.currentUser?.email.orEmpty() }.getOrDefault("")
                scope.launch {
                    resolvedPrefsRepo.recordSuccessfulLogin(signedEmail, rememberMe = true, nowEpochMs = nowProvider())
                    onAuthSuccess(signedEmail, true)
                }
            },
            onUnauthenticated = {},
            scope = scope
        )
    }

    val passwordValidation = remember(passwordInput, emailInput) {
        AuthSecurityManager.validatePasswordPolicy(passwordInput, emailInput)
    }

    fun submitEmailPasswordAuth() {
        autoSignInJob?.cancel()
        autoSignInJob = null
        errorMessage = null
        infoNotice = null

        val nowMs = nowProvider()
        tickerNowMs = nowMs
        val currentLockout = AuthSecurityManager.evaluateLockout(localFailedAttempts, localLockoutUntilMs, nowMs)
        if (currentLockout.isLocked) {
            errorMessage = "Login temporarily locked after repeated failed attempts. Retry in ${AuthSecurityManager.formatCountdown(currentLockout.remainingSeconds)}."
            return
        }

        val idCheck = AuthSecurityManager.normalizeAndValidateIdentifier(emailInput)
        if (!idCheck.isValid) {
            errorMessage = idCheck.errorMessage
            return
        }

        if (authMode == AuthTabMode.SIGN_IN) {
            if (passwordInput.length < AuthSecurityManager.MIN_PASSWORD_LENGTH) {
                errorMessage = "Password must be at least ${AuthSecurityManager.MIN_PASSWORD_LENGTH} characters."
                return
            }
        } else {
            if (!passwordValidation.isValid) {
                errorMessage = passwordValidation.primaryError
                return
            }
            if (confirmPasswordInput != passwordInput) {
                errorMessage = "Confirm Password must match Password."
                return
            }
        }

        isLoading = true
        onAuthAttemptStarted()
        scope.launch {
            val result = if (authMode == AuthTabMode.SIGN_IN) {
                resolvedAuthGateway.signInWithEmailAndPassword(idCheck.normalizedEmail, passwordInput)
            } else {
                resolvedAuthGateway.createAccountWithEmailAndPassword(
                    email = idCheck.normalizedEmail,
                    password = passwordInput,
                    displayName = displayNameInput
                )
            }
            isLoading = false
            result.onSuccess { sessionUser ->
                localFailedAttempts = 0
                localLockoutUntilMs = 0L
                resolvedPrefsRepo.recordSuccessfulLogin(
                    email = sessionUser.email.ifBlank { idCheck.normalizedEmail },
                    rememberMe = rememberMeChecked,
                    nowEpochMs = nowProvider()
                )
                passwordInput = ""
                confirmPasswordInput = ""
                onAuthSuccess(sessionUser.email.ifBlank { idCheck.normalizedEmail }, rememberMeChecked)
            }.onFailure { err ->
                onAuthAttemptFinished()
                val failNow = nowProvider()
                val causeCode = (err.cause as? com.google.firebase.auth.FirebaseAuthException)?.errorCode
                val shouldCountForLockout = authMode == AuthTabMode.SIGN_IN &&
                    AuthSecurityManager.isCredentialRejectionError(causeCode, err.message)
                val updatedLockout = if (shouldCountForLockout) {
                    val (nextAttempts, nextUntil) = AuthSecurityManager.computeNextLockout(localFailedAttempts, failNow)
                    localFailedAttempts = nextAttempts
                    localLockoutUntilMs = nextUntil
                    tickerNowMs = failNow
                    runCatching { resolvedPrefsRepo.recordFailedLoginAttempt(failNow) }
                        .getOrElse { AuthSecurityManager.evaluateLockout(nextAttempts, nextUntil, failNow) }
                } else {
                    null
                }
                errorMessage = if (updatedLockout?.isLocked == true) {
                    "Too many failed attempts (${updatedLockout.failedAttempts}). Login locked for ${AuthSecurityManager.formatCountdown(updatedLockout.remainingSeconds)}."
                } else {
                    val remainingHint = if (updatedLockout != null && updatedLockout.failedAttempts >= 2) {
                        " (${updatedLockout.attemptsRemainingBeforeLockout} attempt(s) remaining before temporary lockout)"
                    } else ""
                    (err.message ?: "Authentication failed. Check your credentials.") + remainingHint
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(CharcoalBg, RoyalIndigo.copy(alpha = 0.28f), CharcoalBg)
                )
            )
            .systemBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Live IST Status Pill
            Surface(
                shape = RoundedCornerShape(50),
                color = ElectricBlue.copy(alpha = 0.14f),
                modifier = Modifier.border(1.dp, ElectricBlue.copy(alpha = 0.4f), RoundedCornerShape(50))
            ) {
                Text(
                    text = "NSE • BSE • ${IndianMarketClock.formatIstShort(nowProvider())}",
                    style = SignaloraMonoSmall,
                    color = ElectricBlue,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            // SIGNALORA AI Logo & Brand Identity
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(id = R.drawable.img_signalora_icon_1796987029014),
                    contentDescription = "SIGNALORA AI Logo",
                    modifier = Modifier
                        .size(74.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .border(1.5.dp, ElectricBlue.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                        .testTag("auth_brand_logo"),
                    contentScale = ContentScale.Crop
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "SIGNALORA AI",
                    style = MaterialTheme.typography.headlineMedium,
                    color = PureWhite,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = stringResource(R.string.brand_tagline),
                    style = MaterialTheme.typography.labelLarge,
                    color = ElectricBlue
                )
            }

            // Security / Session Expiration Notice Banner
            infoNotice?.takeIf { it.isNotBlank() }?.let { noticeText ->
                Surface(
                    color = WarningAmber.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, WarningAmber.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .testTag("auth_notice_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(20.dp))
                        Text(
                            text = noticeText,
                            style = MaterialTheme.typography.bodySmall,
                            color = PureWhite
                        )
                    }
                }
            }

            // Institutional Glass Login Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ext.cardBorder, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Sign In / Create Account Segmented Selector
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AuthModePill(
                            label = stringResource(R.string.auth_sign_in_title),
                            selected = authMode == AuthTabMode.SIGN_IN,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("auth_mode_sign_in"),
                            onClick = {
                                authMode = AuthTabMode.SIGN_IN
                                errorMessage = null
                            }
                        )
                        AuthModePill(
                            label = stringResource(R.string.auth_create_account_title),
                            selected = authMode == AuthTabMode.CREATE_ACCOUNT,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("auth_mode_create_account"),
                            onClick = {
                                authMode = AuthTabMode.CREATE_ACCOUNT
                                errorMessage = null
                            }
                        )
                    }

                    // Temporary Lockout Banner
                    if (lockoutState.isLocked) {
                        Surface(
                            color = SellRed.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, SellRed.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                .testTag("auth_lockout_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.LockClock, contentDescription = "Account temporarily locked", tint = SellRed)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Temporary Login Lockout Active",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = SellRed,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Retry in ${AuthSecurityManager.formatCountdown(lockoutState.remainingSeconds)} or reset your password securely.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    if (authMode == AuthTabMode.CREATE_ACCOUNT) {
                        OutlinedTextField(
                            value = displayNameInput,
                            onValueChange = { displayNameInput = it.take(60) },
                            label = { Text(stringResource(R.string.auth_display_name_label)) },
                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_display_name_input")
                        )
                    }

                    // Email / Username Input
                    OutlinedTextField(
                        value = emailInput,
                        onValueChange = {
                            emailInput = it
                            errorMessage = null
                        },
                        label = { Text(stringResource(R.string.auth_email_label)) },
                        placeholder = { Text("owner@domain.com") },
                        leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            focusedLabelColor = ElectricBlue
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_email_input")
                    )

                    // Password Input with Show / Hide Toggle
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = {
                            passwordInput = it
                            errorMessage = null
                        },
                        label = { Text(stringResource(R.string.auth_password_label)) },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(
                                onClick = { passwordVisible = !passwordVisible },
                                modifier = Modifier.testTag("auth_toggle_password_visibility")
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (passwordVisible) {
                                        stringResource(R.string.auth_hide_password)
                                    } else {
                                        stringResource(R.string.auth_show_password)
                                    }
                                )
                            }
                        },
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = if (authMode == AuthTabMode.SIGN_IN) ImeAction.Done else ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (authMode == AuthTabMode.SIGN_IN && !isLoading && !lockoutState.isLocked) {
                                    submitEmailPasswordAuth()
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            focusedLabelColor = ElectricBlue
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_password_input")
                    )

                    if (authMode == AuthTabMode.CREATE_ACCOUNT) {
                        OutlinedTextField(
                            value = confirmPasswordInput,
                            onValueChange = {
                                confirmPasswordInput = it
                                errorMessage = null
                            },
                            label = { Text(stringResource(R.string.auth_confirm_password_label)) },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { confirmPasswordVisible = !confirmPasswordVisible },
                                    modifier = Modifier.testTag("auth_toggle_confirm_password_visibility")
                                ) {
                                    Icon(
                                        imageVector = if (confirmPasswordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (confirmPasswordVisible) {
                                            stringResource(R.string.auth_hide_password)
                                        } else {
                                            stringResource(R.string.auth_show_password)
                                        }
                                    )
                                }
                            },
                            visualTransformation = if (confirmPasswordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            isError = confirmPasswordInput.isNotEmpty() && confirmPasswordInput != passwordInput,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_confirm_password_input")
                        )

                        PasswordPolicyChecklistCard(validation = passwordValidation)
                    }

                    // Remember Me + Forgot Password Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { rememberMeChecked = !rememberMeChecked }
                                .padding(end = 6.dp)
                        ) {
                            Checkbox(
                                checked = rememberMeChecked,
                                onCheckedChange = { rememberMeChecked = it },
                                colors = CheckboxDefaults.colors(checkedColor = ElectricBlue),
                                modifier = Modifier.testTag("auth_remember_me_checkbox")
                            )
                            Text(
                                text = stringResource(R.string.auth_remember_me),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (authMode == AuthTabMode.SIGN_IN) {
                            TextButton(
                                onClick = {
                                    resetEmailInput = emailInput.trim()
                                    resetErrorMessage = null
                                    resetSentConfirmation = false
                                    showForgotPasswordDialog = true
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("auth_forgot_password_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.auth_forgot_password),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ElectricBlue
                                )
                            }
                        }
                    }

                    // Error Banner
                    errorMessage?.let { currentError ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_error_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = currentError,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    // Primary Login / Register Button
                    Button(
                        onClick = { submitEmailPasswordAuth() },
                        enabled = !isLoading && !lockoutState.isLocked,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricBlue,
                            contentColor = PureWhite
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("auth_login_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = PureWhite,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (authMode == AuthTabMode.SIGN_IN) {
                                    stringResource(R.string.auth_login_cta)
                                } else {
                                    stringResource(R.string.auth_register_cta)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Divider
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HorizontalDivider(modifier = Modifier.weight(1f), color = ext.cardBorder)
                        Text(
                            text = "OR CONTINUE WITH",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider(modifier = Modifier.weight(1f), color = ext.cardBorder)
                    }

                    // Preserved Google Sign-In Button (Credential Manager)
                    OutlinedButton(
                        onClick = {
                            autoSignInJob?.cancel()
                            autoSignInJob = null
                            errorMessage = null
                            infoNotice = null
                            isLoading = true
                            onAuthAttemptStarted()
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = { googleEmail ->
                                    isLoading = false
                                    localFailedAttempts = 0
                                    localLockoutUntilMs = 0L
                                    scope.launch {
                                        resolvedPrefsRepo.recordSuccessfulLogin(
                                            email = googleEmail,
                                            rememberMe = rememberMeChecked,
                                            nowEpochMs = nowProvider()
                                        )
                                        onAuthSuccess(googleEmail, rememberMeChecked)
                                    }
                                },
                                onAuthError = { msg ->
                                    isLoading = false
                                    onAuthAttemptFinished()
                                    errorMessage = msg
                                },
                                scope = scope,
                                onAuthCancelled = {
                                    isLoading = false
                                    onAuthAttemptFinished()
                                }
                            )
                        },
                        enabled = !isLoading,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("google_sign_in_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .background(PureWhite, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("G", color = RoyalIndigo, fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.sign_in_google),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Security Architecture Note & Risk Disclosure
            Text(
                text = "Protected by Firebase Authentication, encrypted session tokens, automatic session expiration & zero hardcoded credentials.",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricBlue.copy(alpha = 0.9f),
                textAlign = TextAlign.Center
            )

            Text(
                text = stringResource(R.string.risk_disclosure_short),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }

    // Forgot Password Secure Reset Dialog
    if (showForgotPasswordDialog) {
        AlertDialog(
            onDismissRequest = { if (!isSendingReset) showForgotPasswordDialog = false },
            modifier = Modifier.testTag("auth_forgot_password_dialog"),
            title = {
                Text(
                    text = stringResource(R.string.auth_reset_password_title),
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (resetSentConfirmation) {
                        Surface(
                            color = BuyGreen.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_reset_confirmation")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = BuyGreen)
                                Text(
                                    text = stringResource(R.string.auth_reset_confirmation),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.auth_reset_password_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = resetEmailInput,
                            onValueChange = {
                                resetEmailInput = it
                                resetErrorMessage = null
                            },
                            label = { Text(stringResource(R.string.auth_email_label)) },
                            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                            isError = resetErrorMessage != null,
                            supportingText = resetErrorMessage?.let { msg ->
                                { Text(msg, color = MaterialTheme.colorScheme.error) }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_reset_email_input")
                        )
                    }
                }
            },
            confirmButton = {
                if (resetSentConfirmation) {
                    Button(
                        onClick = { showForgotPasswordDialog = false },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
                        modifier = Modifier.testTag("auth_reset_done_button")
                    ) {
                        Text("Back to Login")
                    }
                } else {
                    Button(
                        onClick = {
                            val check = AuthSecurityManager.normalizeAndValidateIdentifier(resetEmailInput)
                            if (!check.isValid) {
                                resetErrorMessage = check.errorMessage
                                return@Button
                            }
                            isSendingReset = true
                            resetErrorMessage = null
                            scope.launch {
                                val res = resolvedAuthGateway.sendPasswordResetEmail(check.normalizedEmail)
                                isSendingReset = false
                                res.onSuccess {
                                    resetSentConfirmation = true
                                }.onFailure { err ->
                                    resetErrorMessage = err.message ?: "Unable to send password reset email right now."
                                }
                            }
                        },
                        enabled = !isSendingReset,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
                        modifier = Modifier.testTag("auth_send_reset_button")
                    ) {
                        Text(if (isSendingReset) "Sending..." else stringResource(R.string.auth_reset_send_link))
                    }
                }
            },
            dismissButton = {
                if (!resetSentConfirmation) {
                    TextButton(
                        onClick = { showForgotPasswordDialog = false },
                        enabled = !isSendingReset
                    ) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

@Composable
private fun AuthModePill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) ElectricBlue else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) PureWhite else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun PasswordPolicyChecklistCard(
    validation: PasswordValidationResult,
    modifier: Modifier = Modifier
) {
    val barColor = when {
        validation.isValid -> BuyGreen
        validation.strengthScore >= 50 -> WarningAmber
        else -> SellRed
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("password_policy_checklist")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Password Strength: ${validation.strengthLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = barColor
                )
                Text(
                    text = "${validation.strengthScore}%",
                    style = SignaloraMonoSmall,
                    color = barColor
                )
            }
            LinearProgressIndicator(
                progress = { (validation.strengthScore / 100f).coerceIn(0f, 1f) },
                color = barColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
            )
            validation.criteria.forEach { criterion ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (criterion.satisfied) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (criterion.satisfied) BuyGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = criterion.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (criterion.satisfied) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
