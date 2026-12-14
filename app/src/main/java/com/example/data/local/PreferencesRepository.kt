package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.CapitalProtectionConfig
import com.example.domain.model.IndependentMarketProvider
import com.example.domain.model.ManualReviewedTradeRecord
import com.example.domain.security.AuthSecurityManager
import com.example.domain.security.LockoutState
import com.example.domain.validation.ConfigHistoryEntry
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.signaloraDataStore by preferencesDataStore(name = "signalora_prefs")

data class LocalAppPreferences(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val hasSeenOnboarding: Boolean = false,
    val savedScannerPreset: String = "ALL",
    val userCapitalInr: Double = 100_000.0,
    val alertBuySignals: Boolean = true,
    val alertSellSignals: Boolean = true,
    val alertCeBuySignals: Boolean = true,
    val alertPeBuySignals: Boolean = true,
    val alertTargetHit: Boolean = true,
    val alertStopLoss: Boolean = true,
    val alertExitSignals: Boolean = true,
    val alertExpiredSignals: Boolean = true,
    val alertMarketSession: Boolean = true,
    val alertSystemPause: Boolean = true,
    val alertNoTradeUpdates: Boolean = true,
    val capitalProtectionConfig: CapitalProtectionConfig = CapitalProtectionConfig(),
    val manualReviewedTrades: List<ManualReviewedTradeRecord> = emptyList(),
    val selectedMarketProvider: String = IndependentMarketProvider.DEFAULT_PRIMARY.id,
    val liveFeedAutoStartEnabled: Boolean = true,
    val providerRestBaseUrl: String = "",
    val providerWebSocketUrl: String = "",
    val providerApiKey: String = "",
    val providerAccessToken: String = "",
    val providerClientId: String = "",
    val preferredLanguage: String = "English (India)",
    val aiSignalMinConfidence: Int = 65,
    val aiPreferredHorizon: String = "Intraday & Swing",
    val aiIncludeIndexOptions: Boolean = true,
    val aiIncludeEquities: Boolean = true,
    val aiIncludeFutures: Boolean = true,
    val enabledExchanges: Set<String> = setOf("NSE", "BSE"),
    val enabledSegments: Set<String> = setOf("EQUITY", "INDEX_OPTIONS", "FUTURES"),
    val requireSessionLockOnSensitiveActions: Boolean = true,
    val maskSensitiveValuesInUi: Boolean = true,
    val configHistory: List<ConfigHistoryEntry> = emptyList(),
    // Secure session & login lockout metadata (NEVER stores plaintext passwords or tokens)
    val rememberMeEnabled: Boolean = true,
    val rememberedEmail: String = "",
    val sessionStartedAtEpochMs: Long = 0L,
    val sessionLastActiveAtEpochMs: Long = 0L,
    val sessionExpiryHours: Long = AuthSecurityManager.DEFAULT_SESSION_EXPIRY_HOURS,
    val failedLoginAttempts: Int = 0,
    val lockoutUntilEpochMs: Long = 0L
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HAS_SEEN_ONBOARDING = booleanPreferencesKey("has_seen_onboarding")
        val SAVED_SCANNER_PRESET = stringPreferencesKey("saved_scanner_preset")
        val USER_CAPITAL_INR = doublePreferencesKey("user_capital_inr")
        val ALERT_BUY = booleanPreferencesKey("alert_buy_signals")
        val ALERT_SELL = booleanPreferencesKey("alert_sell_signals")
        val ALERT_CE_BUY = booleanPreferencesKey("alert_ce_buy_signals")
        val ALERT_PE_BUY = booleanPreferencesKey("alert_pe_buy_signals")
        val ALERT_TARGET = booleanPreferencesKey("alert_target_hit")
        val ALERT_SL = booleanPreferencesKey("alert_stop_loss")
        val ALERT_EXIT = booleanPreferencesKey("alert_exit_signals")
        val ALERT_EXPIRED = booleanPreferencesKey("alert_expired_signals")
        val ALERT_SESSION = booleanPreferencesKey("alert_market_session")
        val ALERT_SYSTEM_PAUSE = booleanPreferencesKey("alert_system_pause")
        val ALERT_NO_TRADE = booleanPreferencesKey("alert_no_trade_updates")

        // Capital Protection Guardian keys
        val CP_RISK_PER_TRADE_PCT = doublePreferencesKey("cp_risk_per_trade_pct")
        val CP_MAX_DAILY_LOSS_PCT = doublePreferencesKey("cp_max_daily_loss_pct")
        val CP_MAX_TRADES_PER_DAY = intPreferencesKey("cp_max_trades_per_day")
        val CP_MAX_CONSECUTIVE_LOSSES = intPreferencesKey("cp_max_consecutive_losses")
        val CP_MAX_POSITION_SIZE_PCT = doublePreferencesKey("cp_max_position_size_pct")
        val CP_MIN_LIQUIDITY_VOLUME = longPreferencesKey("cp_min_liquidity_volume")
        val CP_MAX_SPREAD_PCT = doublePreferencesKey("cp_max_spread_pct")
        val CP_SLIPPAGE_PCT = doublePreferencesKey("cp_slippage_pct")
        val CP_BROKERAGE_INR = doublePreferencesKey("cp_brokerage_inr")
        val CP_EMERGENCY_STOP = booleanPreferencesKey("cp_emergency_stop")

        val MANUAL_REVIEWED_TRADES_JSON = stringPreferencesKey("manual_reviewed_trades_json")

        // Independent Live Market Data Provider keys
        val SELECTED_MARKET_PROVIDER = stringPreferencesKey("selected_market_provider")
        val LIVE_FEED_AUTO_START = booleanPreferencesKey("live_feed_auto_start_enabled")
        val PROVIDER_REST_BASE_URL = stringPreferencesKey("provider_rest_base_url")
        val PROVIDER_WS_URL = stringPreferencesKey("provider_websocket_url")
        val PROVIDER_API_KEY = stringPreferencesKey("provider_api_key")
        val PROVIDER_ACCESS_TOKEN = stringPreferencesKey("provider_access_token")
        val PROVIDER_CLIENT_ID = stringPreferencesKey("provider_client_id")

        // Settings Hub keys
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val AI_MIN_CONFIDENCE = intPreferencesKey("ai_min_confidence")
        val AI_PREFERRED_HORIZON = stringPreferencesKey("ai_preferred_horizon")
        val AI_INCLUDE_INDEX_OPTIONS = booleanPreferencesKey("ai_include_index_options")
        val AI_INCLUDE_EQUITIES = booleanPreferencesKey("ai_include_equities")
        val AI_INCLUDE_FUTURES = booleanPreferencesKey("ai_include_futures")
        val ENABLED_EXCHANGES = stringPreferencesKey("enabled_exchanges")
        val ENABLED_SEGMENTS = stringPreferencesKey("enabled_segments")
        val REQUIRE_SENSITIVE_CONFIRM = booleanPreferencesKey("require_sensitive_confirm")
        val MASK_SENSITIVE_VALUES = booleanPreferencesKey("mask_sensitive_values")
        val CONFIG_HISTORY_JSON = stringPreferencesKey("config_history_json")

        // Secure Session & Lockout keys (metadata only — never stores passwords)
        val AUTH_REMEMBER_ME = booleanPreferencesKey("auth_remember_me_enabled")
        val AUTH_REMEMBERED_EMAIL = stringPreferencesKey("auth_remembered_email")
        val AUTH_SESSION_STARTED_AT = longPreferencesKey("auth_session_started_at_ms")
        val AUTH_SESSION_LAST_ACTIVE_AT = longPreferencesKey("auth_session_last_active_at_ms")
        val AUTH_SESSION_EXPIRY_HOURS = longPreferencesKey("auth_session_expiry_hours")
        val AUTH_FAILED_ATTEMPTS = intPreferencesKey("auth_failed_login_attempts")
        val AUTH_LOCKOUT_UNTIL_MS = longPreferencesKey("auth_lockout_until_epoch_ms")
    }

    val preferencesFlow: Flow<LocalAppPreferences> = context.signaloraDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: AppThemeMode.DARK.name
        val theme = enumValues<AppThemeMode>().firstOrNull { it.name == themeStr } ?: AppThemeMode.DARK
        val capital = (prefs[Keys.USER_CAPITAL_INR] ?: 100_000.0).coerceIn(1_000.0, 100_000_000.0)
        val cp = CapitalProtectionConfig(
            capitalInr = capital,
            riskPerTradePct = (prefs[Keys.CP_RISK_PER_TRADE_PCT] ?: 0.5).coerceIn(0.1, 5.0),
            maxDailyLossPct = (prefs[Keys.CP_MAX_DAILY_LOSS_PCT] ?: 1.5).coerceIn(0.2, 10.0),
            maxTradesPerDay = (prefs[Keys.CP_MAX_TRADES_PER_DAY] ?: 3).coerceIn(1, 20),
            maxConsecutiveLosses = (prefs[Keys.CP_MAX_CONSECUTIVE_LOSSES] ?: 2).coerceIn(1, 10),
            maxPositionSizePct = (prefs[Keys.CP_MAX_POSITION_SIZE_PCT] ?: 25.0).coerceIn(5.0, 100.0),
            minLiquidityVolume = (prefs[Keys.CP_MIN_LIQUIDITY_VOLUME] ?: 5_000L).coerceAtLeast(100L),
            maxSpreadPct = (prefs[Keys.CP_MAX_SPREAD_PCT] ?: 3.5).coerceIn(0.2, 15.0),
            slippagePct = (prefs[Keys.CP_SLIPPAGE_PCT] ?: 0.15).coerceIn(0.0, 3.0),
            brokeragePerOrderInr = (prefs[Keys.CP_BROKERAGE_INR] ?: 20.0).coerceIn(0.0, 500.0),
            emergencyStopActive = prefs[Keys.CP_EMERGENCY_STOP] ?: false
        )
        val reviewedTrades = decodeManualTrades(prefs[Keys.MANUAL_REVIEWED_TRADES_JSON])
        val exchSet = prefs[Keys.ENABLED_EXCHANGES]
            ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }?.toSet()
            ?.takeIf { it.isNotEmpty() } ?: setOf("NSE", "BSE")
        val segSet = prefs[Keys.ENABLED_SEGMENTS]
            ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }?.toSet()
            ?.takeIf { it.isNotEmpty() } ?: setOf("EQUITY", "INDEX_OPTIONS", "FUTURES")

        // Default to authorized real-time NSE/BSE provider (never Public Delayed as primary).
        // If legacy devices had no provider or retired IDs stored, migrate cleanly to DEFAULT_PRIMARY.
        val rawStoredProvider = prefs[Keys.SELECTED_MARKET_PROVIDER]
        val normalizedProvider = if (rawStoredProvider.isNullOrBlank()) {
            IndependentMarketProvider.DEFAULT_PRIMARY.id
        } else {
            IndependentMarketProvider.fromId(rawStoredProvider).id
        }

        LocalAppPreferences(
            themeMode = theme,
            hasSeenOnboarding = prefs[Keys.HAS_SEEN_ONBOARDING] ?: false,
            savedScannerPreset = prefs[Keys.SAVED_SCANNER_PRESET] ?: "ALL",
            userCapitalInr = capital,
            alertBuySignals = prefs[Keys.ALERT_BUY] ?: true,
            alertSellSignals = prefs[Keys.ALERT_SELL] ?: true,
            alertCeBuySignals = prefs[Keys.ALERT_CE_BUY] ?: true,
            alertPeBuySignals = prefs[Keys.ALERT_PE_BUY] ?: true,
            alertTargetHit = prefs[Keys.ALERT_TARGET] ?: true,
            alertStopLoss = prefs[Keys.ALERT_SL] ?: true,
            alertExitSignals = prefs[Keys.ALERT_EXIT] ?: true,
            alertExpiredSignals = prefs[Keys.ALERT_EXPIRED] ?: true,
            alertMarketSession = prefs[Keys.ALERT_SESSION] ?: true,
            alertSystemPause = prefs[Keys.ALERT_SYSTEM_PAUSE] ?: true,
            alertNoTradeUpdates = prefs[Keys.ALERT_NO_TRADE] ?: true,
            capitalProtectionConfig = cp,
            manualReviewedTrades = reviewedTrades,
            selectedMarketProvider = normalizedProvider,
            liveFeedAutoStartEnabled = prefs[Keys.LIVE_FEED_AUTO_START] ?: true,
            providerRestBaseUrl = prefs[Keys.PROVIDER_REST_BASE_URL].orEmpty().trim(),
            providerWebSocketUrl = prefs[Keys.PROVIDER_WS_URL].orEmpty().trim(),
            providerApiKey = prefs[Keys.PROVIDER_API_KEY].orEmpty().trim(),
            providerAccessToken = prefs[Keys.PROVIDER_ACCESS_TOKEN].orEmpty().trim(),
            providerClientId = prefs[Keys.PROVIDER_CLIENT_ID].orEmpty().trim(),
            preferredLanguage = prefs[Keys.PREFERRED_LANGUAGE] ?: "English (India)",
            aiSignalMinConfidence = (prefs[Keys.AI_MIN_CONFIDENCE] ?: 65).coerceIn(40, 95),
            aiPreferredHorizon = prefs[Keys.AI_PREFERRED_HORIZON] ?: "Intraday & Swing",
            aiIncludeIndexOptions = prefs[Keys.AI_INCLUDE_INDEX_OPTIONS] ?: true,
            aiIncludeEquities = prefs[Keys.AI_INCLUDE_EQUITIES] ?: true,
            aiIncludeFutures = prefs[Keys.AI_INCLUDE_FUTURES] ?: true,
            enabledExchanges = exchSet,
            enabledSegments = segSet,
            requireSessionLockOnSensitiveActions = prefs[Keys.REQUIRE_SENSITIVE_CONFIRM] ?: true,
            maskSensitiveValuesInUi = prefs[Keys.MASK_SENSITIVE_VALUES] ?: true,
            configHistory = decodeConfigHistory(prefs[Keys.CONFIG_HISTORY_JSON]),
            rememberMeEnabled = prefs[Keys.AUTH_REMEMBER_ME] ?: true,
            rememberedEmail = prefs[Keys.AUTH_REMEMBERED_EMAIL].orEmpty().trim(),
            sessionStartedAtEpochMs = prefs[Keys.AUTH_SESSION_STARTED_AT] ?: 0L,
            sessionLastActiveAtEpochMs = prefs[Keys.AUTH_SESSION_LAST_ACTIVE_AT] ?: 0L,
            sessionExpiryHours = (prefs[Keys.AUTH_SESSION_EXPIRY_HOURS] ?: AuthSecurityManager.DEFAULT_SESSION_EXPIRY_HOURS)
                .coerceIn(1L, 168L),
            failedLoginAttempts = (prefs[Keys.AUTH_FAILED_ATTEMPTS] ?: 0).coerceAtLeast(0),
            lockoutUntilEpochMs = (prefs[Keys.AUTH_LOCKOUT_UNTIL_MS] ?: 0L).coerceAtLeast(0L)
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.signaloraDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setOnboardingSeen(seen: Boolean) {
        context.signaloraDataStore.edit { it[Keys.HAS_SEEN_ONBOARDING] = seen }
    }

    suspend fun setSavedScannerPreset(preset: String) {
        context.signaloraDataStore.edit { it[Keys.SAVED_SCANNER_PRESET] = preset }
    }

    suspend fun setUserCapitalInr(capitalInr: Double) {
        context.signaloraDataStore.edit {
            it[Keys.USER_CAPITAL_INR] = capitalInr.coerceIn(1_000.0, 100_000_000.0)
        }
    }

    suspend fun saveCapitalProtectionConfig(config: CapitalProtectionConfig) {
        context.signaloraDataStore.edit {
            it[Keys.USER_CAPITAL_INR] = config.capitalInr.coerceIn(1_000.0, 100_000_000.0)
            it[Keys.CP_RISK_PER_TRADE_PCT] = config.riskPerTradePct.coerceIn(0.1, 5.0)
            it[Keys.CP_MAX_DAILY_LOSS_PCT] = config.maxDailyLossPct.coerceIn(0.2, 10.0)
            it[Keys.CP_MAX_TRADES_PER_DAY] = config.maxTradesPerDay.coerceIn(1, 20)
            it[Keys.CP_MAX_CONSECUTIVE_LOSSES] = config.maxConsecutiveLosses.coerceIn(1, 10)
            it[Keys.CP_MAX_POSITION_SIZE_PCT] = config.maxPositionSizePct.coerceIn(5.0, 100.0)
            it[Keys.CP_MIN_LIQUIDITY_VOLUME] = config.minLiquidityVolume.coerceAtLeast(100L)
            it[Keys.CP_MAX_SPREAD_PCT] = config.maxSpreadPct.coerceIn(0.2, 15.0)
            it[Keys.CP_SLIPPAGE_PCT] = config.slippagePct.coerceIn(0.0, 3.0)
            it[Keys.CP_BROKERAGE_INR] = config.brokeragePerOrderInr.coerceIn(0.0, 500.0)
            it[Keys.CP_EMERGENCY_STOP] = config.emergencyStopActive
        }
    }

    suspend fun setEmergencyStop(active: Boolean) {
        context.signaloraDataStore.edit {
            it[Keys.CP_EMERGENCY_STOP] = active
        }
    }

    suspend fun setSelectedMarketProvider(providerId: String) {
        val validId = IndependentMarketProvider.fromId(providerId).id
        context.signaloraDataStore.edit {
            it[Keys.SELECTED_MARKET_PROVIDER] = validId
        }
    }

    suspend fun setLiveFeedAutoStartEnabled(enabled: Boolean) {
        context.signaloraDataStore.edit {
            it[Keys.LIVE_FEED_AUTO_START] = enabled
        }
    }

    suspend fun saveProviderCredentials(
        restBaseUrl: String,
        webSocketUrl: String,
        apiKey: String,
        accessToken: String,
        clientId: String
    ) {
        context.signaloraDataStore.edit {
            it[Keys.PROVIDER_REST_BASE_URL] = restBaseUrl.trim().trimEnd('/')
            it[Keys.PROVIDER_WS_URL] = webSocketUrl.trim()
            it[Keys.PROVIDER_API_KEY] = apiKey.trim()
            it[Keys.PROVIDER_ACCESS_TOKEN] = accessToken.trim()
            it[Keys.PROVIDER_CLIENT_ID] = clientId.trim()
        }
    }

    suspend fun clearProviderCredentials() {
        context.signaloraDataStore.edit {
            it[Keys.PROVIDER_REST_BASE_URL] = ""
            it[Keys.PROVIDER_WS_URL] = ""
            it[Keys.PROVIDER_API_KEY] = ""
            it[Keys.PROVIDER_ACCESS_TOKEN] = ""
            it[Keys.PROVIDER_CLIENT_ID] = ""
        }
    }

    suspend fun setPreferredLanguage(language: String) {
        context.signaloraDataStore.edit {
            it[Keys.PREFERRED_LANGUAGE] = language.trim().ifBlank { "English (India)" }
        }
    }

    suspend fun saveAiSignalPreferences(
        minConfidence: Int,
        horizon: String,
        includeIndexOptions: Boolean,
        includeEquities: Boolean,
        includeFutures: Boolean
    ) {
        context.signaloraDataStore.edit {
            it[Keys.AI_MIN_CONFIDENCE] = minConfidence.coerceIn(40, 95)
            it[Keys.AI_PREFERRED_HORIZON] = horizon.trim().ifBlank { "Intraday & Swing" }
            it[Keys.AI_INCLUDE_INDEX_OPTIONS] = includeIndexOptions
            it[Keys.AI_INCLUDE_EQUITIES] = includeEquities
            it[Keys.AI_INCLUDE_FUTURES] = includeFutures
        }
    }

    suspend fun saveTradingInstrumentsPrefs(
        exchanges: Set<String>,
        segments: Set<String>
    ) {
        context.signaloraDataStore.edit {
            it[Keys.ENABLED_EXCHANGES] = exchanges.ifEmpty { setOf("NSE") }.joinToString(",")
            it[Keys.ENABLED_SEGMENTS] = segments.ifEmpty { setOf("EQUITY") }.joinToString(",")
        }
    }

    suspend fun saveSecurityPrivacyPrefs(
        requireConfirm: Boolean,
        maskSensitiveValues: Boolean
    ) {
        context.signaloraDataStore.edit {
            it[Keys.REQUIRE_SENSITIVE_CONFIRM] = requireConfirm
            it[Keys.MASK_SENSITIVE_VALUES] = maskSensitiveValues
        }
    }

    suspend fun appendConfigHistory(entry: ConfigHistoryEntry) {
        context.signaloraDataStore.edit { prefs ->
            val current = decodeConfigHistory(prefs[Keys.CONFIG_HISTORY_JSON]).toMutableList()
            current.add(0, entry)
            prefs[Keys.CONFIG_HISTORY_JSON] = encodeConfigHistory(current.take(60))
        }
    }

    suspend fun recordSuccessfulLogin(
        email: String,
        rememberMe: Boolean,
        nowEpochMs: Long = System.currentTimeMillis()
    ) {
        val cleanedEmail = email.trim().lowercase().take(200)
        context.signaloraDataStore.edit {
            it[Keys.AUTH_REMEMBER_ME] = rememberMe
            it[Keys.AUTH_REMEMBERED_EMAIL] = if (rememberMe) cleanedEmail else ""
            it[Keys.AUTH_SESSION_STARTED_AT] = nowEpochMs
            it[Keys.AUTH_SESSION_LAST_ACTIVE_AT] = nowEpochMs
            it[Keys.AUTH_FAILED_ATTEMPTS] = 0
            it[Keys.AUTH_LOCKOUT_UNTIL_MS] = 0L
        }
    }

    suspend fun recordFailedLoginAttempt(
        nowEpochMs: Long = System.currentTimeMillis()
    ): LockoutState {
        var result = AuthSecurityManager.evaluateLockout(0, 0L, nowEpochMs)
        context.signaloraDataStore.edit { prefs ->
            val currentAttempts = (prefs[Keys.AUTH_FAILED_ATTEMPTS] ?: 0).coerceAtLeast(0)
            val (nextAttempts, lockoutUntil) = AuthSecurityManager.computeNextLockout(currentAttempts, nowEpochMs)
            prefs[Keys.AUTH_FAILED_ATTEMPTS] = nextAttempts
            prefs[Keys.AUTH_LOCKOUT_UNTIL_MS] = lockoutUntil
            result = AuthSecurityManager.evaluateLockout(nextAttempts, lockoutUntil, nowEpochMs)
        }
        return result
    }

    suspend fun clearFailedLoginAttempts() {
        context.signaloraDataStore.edit {
            it[Keys.AUTH_FAILED_ATTEMPTS] = 0
            it[Keys.AUTH_LOCKOUT_UNTIL_MS] = 0L
        }
    }

    suspend fun touchSessionActivity(nowEpochMs: Long = System.currentTimeMillis()) {
        context.signaloraDataStore.edit {
            if ((it[Keys.AUTH_SESSION_STARTED_AT] ?: 0L) == 0L) {
                it[Keys.AUTH_SESSION_STARTED_AT] = nowEpochMs
            }
            it[Keys.AUTH_SESSION_LAST_ACTIVE_AT] = nowEpochMs
        }
    }

    suspend fun updateSessionExpiryHours(hours: Long) {
        context.signaloraDataStore.edit {
            it[Keys.AUTH_SESSION_EXPIRY_HOURS] = hours.coerceIn(1L, 168L)
        }
    }

    suspend fun updateRememberMePreference(enabled: Boolean, email: String = "") {
        context.signaloraDataStore.edit {
            it[Keys.AUTH_REMEMBER_ME] = enabled
            if (!enabled) {
                it[Keys.AUTH_REMEMBERED_EMAIL] = ""
            } else if (email.isNotBlank()) {
                it[Keys.AUTH_REMEMBERED_EMAIL] = email.trim().lowercase().take(200)
            }
        }
    }

    suspend fun clearLocalSessionOnLogout(preserveRememberedEmail: Boolean = true) {
        context.signaloraDataStore.edit {
            it[Keys.AUTH_SESSION_STARTED_AT] = 0L
            it[Keys.AUTH_SESSION_LAST_ACTIVE_AT] = 0L
            if (!preserveRememberedEmail) {
                it[Keys.AUTH_REMEMBER_ME] = false
                it[Keys.AUTH_REMEMBERED_EMAIL] = ""
            }
        }
    }

    suspend fun resetUserSettingsToDefault() {
        val defaults = LocalAppPreferences()
        val defCp = defaults.capitalProtectionConfig
        context.signaloraDataStore.edit {
            it[Keys.THEME_MODE] = defaults.themeMode.name
            it[Keys.USER_CAPITAL_INR] = defCp.capitalInr
            it[Keys.CP_RISK_PER_TRADE_PCT] = defCp.riskPerTradePct
            it[Keys.CP_MAX_DAILY_LOSS_PCT] = defCp.maxDailyLossPct
            it[Keys.CP_MAX_TRADES_PER_DAY] = defCp.maxTradesPerDay
            it[Keys.CP_MAX_CONSECUTIVE_LOSSES] = defCp.maxConsecutiveLosses
            it[Keys.CP_MAX_POSITION_SIZE_PCT] = defCp.maxPositionSizePct
            it[Keys.CP_MIN_LIQUIDITY_VOLUME] = defCp.minLiquidityVolume
            it[Keys.CP_MAX_SPREAD_PCT] = defCp.maxSpreadPct
            it[Keys.CP_SLIPPAGE_PCT] = defCp.slippagePct
            it[Keys.CP_BROKERAGE_INR] = defCp.brokeragePerOrderInr
            it[Keys.CP_EMERGENCY_STOP] = false
            it[Keys.ALERT_BUY] = true
            it[Keys.ALERT_SELL] = true
            it[Keys.ALERT_CE_BUY] = true
            it[Keys.ALERT_PE_BUY] = true
            it[Keys.ALERT_TARGET] = true
            it[Keys.ALERT_SL] = true
            it[Keys.ALERT_EXIT] = true
            it[Keys.ALERT_EXPIRED] = true
            it[Keys.ALERT_SESSION] = true
            it[Keys.ALERT_SYSTEM_PAUSE] = true
            it[Keys.ALERT_NO_TRADE] = true
            it[Keys.PREFERRED_LANGUAGE] = defaults.preferredLanguage
            it[Keys.AI_MIN_CONFIDENCE] = defaults.aiSignalMinConfidence
            it[Keys.AI_PREFERRED_HORIZON] = defaults.aiPreferredHorizon
            it[Keys.AI_INCLUDE_INDEX_OPTIONS] = true
            it[Keys.AI_INCLUDE_EQUITIES] = true
            it[Keys.AI_INCLUDE_FUTURES] = true
            it[Keys.ENABLED_EXCHANGES] = defaults.enabledExchanges.joinToString(",")
            it[Keys.ENABLED_SEGMENTS] = defaults.enabledSegments.joinToString(",")
            it[Keys.REQUIRE_SENSITIVE_CONFIRM] = true
            it[Keys.MASK_SENSITIVE_VALUES] = true
        }
    }

    suspend fun addOrUpdateManualReviewedTrade(record: ManualReviewedTradeRecord) {
        context.signaloraDataStore.edit { prefs ->
            val current = decodeManualTrades(prefs[Keys.MANUAL_REVIEWED_TRADES_JSON]).toMutableList()
            val idx = current.indexOfFirst { it.id == record.id }
            if (idx >= 0) {
                current[idx] = record
            } else {
                current.add(0, record)
            }
            prefs[Keys.MANUAL_REVIEWED_TRADES_JSON] = encodeManualTrades(current.take(200))
        }
    }

    suspend fun updateNotificationPrefs(
        buy: Boolean,
        sell: Boolean,
        ceBuy: Boolean,
        peBuy: Boolean,
        target: Boolean,
        sl: Boolean,
        exit: Boolean,
        expired: Boolean,
        session: Boolean,
        systemPause: Boolean = true,
        noTrade: Boolean = true
    ) {
        context.signaloraDataStore.edit {
            it[Keys.ALERT_BUY] = buy
            it[Keys.ALERT_SELL] = sell
            it[Keys.ALERT_CE_BUY] = ceBuy
            it[Keys.ALERT_PE_BUY] = peBuy
            it[Keys.ALERT_TARGET] = target
            it[Keys.ALERT_SL] = sl
            it[Keys.ALERT_EXIT] = exit
            it[Keys.ALERT_EXPIRED] = expired
            it[Keys.ALERT_SESSION] = session
            it[Keys.ALERT_SYSTEM_PAUSE] = systemPause
            it[Keys.ALERT_NO_TRADE] = noTrade
        }
    }

    private fun decodeManualTrades(jsonStr: String?): List<ManualReviewedTradeRecord> {
        if (jsonStr.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(jsonStr)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        ManualReviewedTradeRecord(
                            id = obj.optString("id", "tr_$i"),
                            symbol = obj.optString("symbol", ""),
                            tradingSymbol = obj.optString("tradingSymbol", ""),
                            actionLabel = obj.optString("actionLabel", ""),
                            plannedEntry = obj.optDouble("plannedEntry", 0.0),
                            plannedStopLoss = obj.optDouble("plannedStopLoss", 0.0),
                            plannedTarget1 = obj.optDouble("plannedTarget1", 0.0),
                            evidenceScore = obj.optInt("evidenceScore", 0),
                            reviewedAtIst = obj.optString("reviewedAtIst", ""),
                            actualManualEntryPrice = obj.optDouble("actualManualEntryPrice", Double.NaN).takeIf { !it.isNaN() },
                            actualManualExitPrice = obj.optDouble("actualManualExitPrice", Double.NaN).takeIf { !it.isNaN() },
                            actualQuantity = obj.optInt("actualQuantity", -1).takeIf { it > 0 },
                            notes = obj.optString("notes", "Reviewed in Signalora AI (No broker execution)")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeManualTrades(records: List<ManualReviewedTradeRecord>): String {
        val arr = JSONArray()
        records.forEach { rec ->
            val obj = JSONObject()
                .put("id", rec.id)
                .put("symbol", rec.symbol)
                .put("tradingSymbol", rec.tradingSymbol)
                .put("actionLabel", rec.actionLabel)
                .put("plannedEntry", rec.plannedEntry)
                .put("plannedStopLoss", rec.plannedStopLoss)
                .put("plannedTarget1", rec.plannedTarget1)
                .put("evidenceScore", rec.evidenceScore)
                .put("reviewedAtIst", rec.reviewedAtIst)
                .put("notes", rec.notes)
            rec.actualManualEntryPrice?.let { obj.put("actualManualEntryPrice", it) }
            rec.actualManualExitPrice?.let { obj.put("actualManualExitPrice", it) }
            rec.actualQuantity?.let { obj.put("actualQuantity", it) }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeConfigHistory(jsonStr: String?): List<ConfigHistoryEntry> {
        if (jsonStr.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(jsonStr)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        ConfigHistoryEntry(
                            id = obj.optString("id", "cfg_$i"),
                            timestampIst = obj.optString("timestampIst", ""),
                            section = obj.optString("section", "Settings"),
                            actorEmail = obj.optString("actorEmail", "Trader"),
                            summary = obj.optString("summary", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeConfigHistory(entries: List<ConfigHistoryEntry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("timestampIst", e.timestampIst)
                    .put("section", e.section)
                    .put("actorEmail", e.actorEmail)
                    .put("summary", e.summary)
            )
        }
        return arr.toString()
    }
}
