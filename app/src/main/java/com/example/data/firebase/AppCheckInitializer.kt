package com.example.data.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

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

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId).trim() }.getOrNull()?.takeIf { it.isNotBlank() }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val app = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        } else {
            FirebaseApp.getInstance()
        }
        if (app == null) {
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

        when (decision) {
            AppCheckProviderDecision.DEBUG_PROVIDER -> {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            }
            AppCheckProviderDecision.RECAPTCHA_PROVIDER -> {
                val resolvedKey = requireNotNull(siteKey)
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(resolvedKey)
                )
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed (device attestation active).")
            }
            AppCheckProviderDecision.NONE -> {
                Log.e(TAG, "recaptcha_site_key string resource not found or blank in release build.")
            }
        }
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to initialize Firebase App Check", t)
    }
}
