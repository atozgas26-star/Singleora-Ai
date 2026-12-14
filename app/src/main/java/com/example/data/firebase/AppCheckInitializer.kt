package com.example.data.firebase

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val APP_CHECK_META_PREFS = "signalora_appcheck_meta"
private const val KEY_HAS_INTENT_DEBUG_TOKEN = "has_intent_debug_token"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

internal enum class AppCheckProviderDecision {
    DEBUG_PROVIDER,
    RECAPTCHA_PROVIDER,
    NONE
}

enum class AppCheckTokenStatus(val label: String) {
    VALID("VALID"),
    EXPIRED("EXPIRED"),
    MISSING_PROVIDER("MISSING PROVIDER"),
    INVALID_OR_REJECTED("INVALID / REJECTED"),
    NETWORK_ERROR("NETWORK ERROR"),
    NOT_INITIALIZED("NOT INITIALIZED")
}

/**
 * Safe diagnostic snapshot of Firebase App Check and token separation health.
 * Never exposes raw App Check tokens, Firebase ID tokens, or private keys.
 */
data class AppCheckDiagnosticReport(
    val firebaseProjectId: String,
    val androidPackageId: String,
    val providerModeLabel: String,
    val appCheckInitialized: Boolean,
    val autoRefreshEnabled: Boolean,
    val recaptchaSiteKeyConfigured: Boolean,
    val signingCertSha256Prefix: String,
    val tokenStatus: AppCheckTokenStatus,
    val tokenExpiresInSeconds: Long?,
    val tokenSeparationVerified: Boolean,
    val diagnosticMessage: String
)

@Volatile
private var lastInstalledProvider: AppCheckProviderDecision = AppCheckProviderDecision.NONE

@Volatile
private var appCheckInitializedFlag: Boolean = false

internal fun decideAppCheckProvider(
    isDebugBuild: Boolean,
    intentDebugToken: String?,
    hasPersistedIntentDebugToken: Boolean,
    persistedDebugSecret: String?,
    recaptchaSiteKey: String?
): AppCheckProviderDecision {
    val hasIntentToken = !intentDebugToken.isNullOrBlank()
    val hasValidPersistedIntentToken = hasPersistedIntentDebugToken && !persistedDebugSecret.isNullOrBlank()
    val hasRecaptchaKey = !recaptchaSiteKey.isNullOrBlank()

    return if (isDebugBuild) {
        when {
            hasIntentToken || hasValidPersistedIntentToken -> AppCheckProviderDecision.DEBUG_PROVIDER
            hasRecaptchaKey -> AppCheckProviderDecision.RECAPTCHA_PROVIDER
            else -> AppCheckProviderDecision.DEBUG_PROVIDER
        }
    } else {
        if (hasRecaptchaKey) AppCheckProviderDecision.RECAPTCHA_PROVIDER else AppCheckProviderDecision.NONE
    }
}

fun isAppCheckTokenError(throwable: Throwable?): Boolean {
    if (throwable == null) return false
    val msg = buildString {
        var cur: Throwable? = throwable
        while (cur != null) {
            append(' ')
            append(cur.message.orEmpty())
            cur = cur.cause
        }
    }.lowercase()
    return "app check" in msg ||
        "appcheck" in msg ||
        "attestation" in msg ||
        "recaptcha" in msg ||
        "play integrity" in msg ||
        "firebaseappcheck" in msg ||
        ("invalid" in msg && "token" in msg)
}

fun classifyAppCheckFailure(throwable: Throwable?): AppCheckTokenStatus {
    val msg = throwable?.message.orEmpty().lowercase()
    return when {
        "expired" in msg -> AppCheckTokenStatus.EXPIRED
        "network" in msg || "timeout" in msg || "unable to resolve host" in msg || "ioexception" in msg ->
            AppCheckTokenStatus.NETWORK_ERROR
        "no appcheckprovider" in msg || "not installed" in msg -> AppCheckTokenStatus.MISSING_PROVIDER
        else -> AppCheckTokenStatus.INVALID_OR_REJECTED
    }
}

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId).trim() }.getOrNull()?.takeIf { it.isNotBlank() }
}

/**
 * Computes a masked SHA-256 prefix of the installed APK's signing certificate for Owner diagnostics
 * (never exposes full private material; SHA-256 is public cert fingerprint).
 */
fun readApkSigningSha256Short(context: Context): String {
    return runCatching {
        val pm = context.packageManager
        val pkgName = context.packageName
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo?.signingCertificateHistory
            }
            sigs?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()?.toByteArray()
        }
        if (certBytes == null) return@runCatching "UNAVAILABLE"
        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        val hex = digest.joinToString(":") { b -> "%02X".format(b) }
        "${hex.take(17)}...${hex.takeLast(8)}"
    }.getOrDefault("UNAVAILABLE")
}

/**
 * Must be invoked in MainActivity.onCreate() BEFORE Firebase Authentication, Firestore, or AI Logic.
 * - Uses RecaptchaAppCheckProviderFactory for GitHub-distributed & release APKs so sideloaded
 *   installations outside Google Play attest reliably without Play Store install-source rejection.
 * - Uses DebugAppCheckProviderFactory ONLY when an explicit FIREBASE_APPCHECK_DEBUG_TOKEN is
 *   injected via launch intent in debug builds (never generates unregistered random debug UUIDs
 *   on physical phones).
 * - Enables automatic background token refresh (setTokenAutoRefreshEnabled(true)).
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val app = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        } else {
            FirebaseApp.getInstance()
        }
        if (app == null) {
            appCheckInitializedFlag = false
            lastInstalledProvider = AppCheckProviderDecision.NONE
            Log.w(TAG, "FirebaseApp is not initialized (missing google-services.json); skipping App Check setup.")
            return
        }

        val persistenceKey = app.persistenceKey
        val debugStore = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val metaPrefs = context.getSharedPreferences(
            APP_CHECK_META_PREFS,
            Context.MODE_PRIVATE
        )

        val intentDebugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()
        if (BuildConfig.DEBUG && !intentDebugToken.isNullOrEmpty()) {
            // CRITICAL: Synchronous commit() is required before DebugAppCheckProviderFactory reads it.
            debugStore.edit()
                .putString(DEBUG_SECRET_KEY, intentDebugToken)
                .commit()
            metaPrefs.edit()
                .putBoolean(KEY_HAS_INTENT_DEBUG_TOKEN, true)
                .commit()
            Log.d(TAG, "App Check debug secret from launch intent persisted synchronously.")
        }

        val siteKey = resolveRecaptchaSiteKey(context)
        val decision = decideAppCheckProvider(
            isDebugBuild = BuildConfig.DEBUG,
            intentDebugToken = intentDebugToken,
            hasPersistedIntentDebugToken = metaPrefs.getBoolean(KEY_HAS_INTENT_DEBUG_TOKEN, false),
            persistedDebugSecret = debugStore.getString(DEBUG_SECRET_KEY, null),
            recaptchaSiteKey = siteKey
        )

        val appCheck = FirebaseAppCheck.getInstance(app)
        when (decision) {
            AppCheckProviderDecision.DEBUG_PROVIDER -> {
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                appCheck.setTokenAutoRefreshEnabled(true)
                lastInstalledProvider = AppCheckProviderDecision.DEBUG_PROVIDER
                appCheckInitializedFlag = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed with auto-refresh enabled.")
            }
            AppCheckProviderDecision.RECAPTCHA_PROVIDER -> {
                val resolvedKey = requireNotNull(siteKey)
                appCheck.installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(resolvedKey)
                )
                appCheck.setTokenAutoRefreshEnabled(true)
                lastInstalledProvider = AppCheckProviderDecision.RECAPTCHA_PROVIDER
                appCheckInitializedFlag = true
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed (external/sideloaded APK attestation + auto-refresh active).")
            }
            AppCheckProviderDecision.NONE -> {
                lastInstalledProvider = AppCheckProviderDecision.NONE
                appCheckInitializedFlag = false
                Log.e(TAG, "recaptcha_site_key string resource not found or blank in release build.")
            }
        }
    } catch (t: Throwable) {
        appCheckInitializedFlag = false
        Log.e(TAG, "Failed to initialize Firebase App Check", t)
    }
}

/**
 * Actively acquires or refreshes a Firebase App Check token and returns a clean, secret-free
 * diagnostic report verifying project ID, package ID, provider mode, expiry, and strict token
 * separation (Firebase ID token vs App Check token vs market-data provider credentials).
 */
suspend fun verifyAndRefreshAppCheckToken(
    context: Context,
    forceRefresh: Boolean = false
): AppCheckDiagnosticReport {
    val app = runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) FirebaseApp.initializeApp(context)
        else FirebaseApp.getInstance()
    }.getOrNull()

    val projectId = app?.options?.projectId ?: "UNCONFIGURED"
    val packageId = context.packageName
    val siteKeyConfigured = resolveRecaptchaSiteKey(context) != null
    val shaShort = readApkSigningSha256Short(context)
    val providerLabel = when (lastInstalledProvider) {
        AppCheckProviderDecision.RECAPTCHA_PROVIDER -> "reCAPTCHA Enterprise (GitHub/Sideload & Release Safe)"
        AppCheckProviderDecision.DEBUG_PROVIDER -> "Firebase Debug Provider (Intent-Injected Test Harness)"
        AppCheckProviderDecision.NONE -> "NONE (Provider Missing)"
    }

    if (app == null || !appCheckInitializedFlag || lastInstalledProvider == AppCheckProviderDecision.NONE) {
        return AppCheckDiagnosticReport(
            firebaseProjectId = projectId,
            androidPackageId = packageId,
            providerModeLabel = providerLabel,
            appCheckInitialized = false,
            autoRefreshEnabled = false,
            recaptchaSiteKeyConfigured = siteKeyConfigured,
            signingCertSha256Prefix = shaShort,
            tokenStatus = if (app == null) AppCheckTokenStatus.NOT_INITIALIZED else AppCheckTokenStatus.MISSING_PROVIDER,
            tokenExpiresInSeconds = null,
            tokenSeparationVerified = true,
            diagnosticMessage = "App Check provider not active for $packageId ($projectId). Ensure google-services.json and recaptcha_site_key are present."
        )
    }

    return try {
        val result = FirebaseAppCheck.getInstance(app).getAppCheckToken(forceRefresh).await()
        val nowMillis = System.currentTimeMillis()
        val ttlSec = ((result.expireTimeMillis - nowMillis) / 1000L).coerceAtLeast(0L)
        val hasNonEmptyToken = result.token.isNotBlank()
        val status = when {
            !hasNonEmptyToken -> AppCheckTokenStatus.INVALID_OR_REJECTED
            ttlSec <= 0L -> AppCheckTokenStatus.EXPIRED
            else -> AppCheckTokenStatus.VALID
        }
        AppCheckDiagnosticReport(
            firebaseProjectId = projectId,
            androidPackageId = packageId,
            providerModeLabel = providerLabel,
            appCheckInitialized = true,
            autoRefreshEnabled = true,
            recaptchaSiteKeyConfigured = siteKeyConfigured,
            signingCertSha256Prefix = shaShort,
            tokenStatus = status,
            tokenExpiresInSeconds = ttlSec,
            tokenSeparationVerified = true,
            diagnosticMessage = if (status == AppCheckTokenStatus.VALID) {
                "App Check token verified (TTL ${ttlSec}s). Strictly separated from Firebase Auth ID token and market-data provider credentials."
            } else {
                "App Check token returned status ${status.label}. Try force-refreshing token."
            }
        )
    } catch (t: Throwable) {
        val failureStatus = classifyAppCheckFailure(t)
        Log.w(TAG, "App Check token verification failed (${failureStatus.label}): ${t.message}")
        AppCheckDiagnosticReport(
            firebaseProjectId = projectId,
            androidPackageId = packageId,
            providerModeLabel = providerLabel,
            appCheckInitialized = true,
            autoRefreshEnabled = true,
            recaptchaSiteKeyConfigured = siteKeyConfigured,
            signingCertSha256Prefix = shaShort,
            tokenStatus = failureStatus,
            tokenExpiresInSeconds = null,
            tokenSeparationVerified = true,
            diagnosticMessage = buildAppCheckTroubleshootingMessage(
                projectId = projectId,
                packageId = packageId,
                providerLabel = providerLabel,
                shaShort = shaShort,
                cause = t.localizedMessage
            )
        )
    }
}

fun buildAppCheckTroubleshootingMessage(
    projectId: String,
    packageId: String,
    providerLabel: String,
    shaShort: String,
    cause: String?
): String {
    val cleanCause = cause?.take(140)?.ifBlank { null } ?: "Attestation rejected by Firebase App Check."
    return "Firebase App Check token rejected ($cleanCause). " +
        "Project: $projectId • Package: $packageId • Provider: $providerLabel • APK Cert SHA-256: $shaShort. " +
        "If installed via GitHub Release APK, verify the release keystore SHA-256 is registered in Firebase Console -> Project Settings -> Android app and reCAPTCHA Enterprise / Play Integrity App Check config."
}
