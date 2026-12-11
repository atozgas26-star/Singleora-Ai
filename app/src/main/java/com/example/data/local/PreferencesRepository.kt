package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.signaloraDataStore by preferencesDataStore(name = "signalora_prefs")

data class LocalAppPreferences(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val hasSeenOnboarding: Boolean = false,
    val savedScannerPreset: String = "ALL",
    val alertBuySignals: Boolean = true,
    val alertSellSignals: Boolean = true,
    val alertCeBuySignals: Boolean = true,
    val alertPeBuySignals: Boolean = true,
    val alertTargetHit: Boolean = true,
    val alertStopLoss: Boolean = true,
    val alertExitSignals: Boolean = true,
    val alertExpiredSignals: Boolean = true,
    val alertMarketSession: Boolean = true
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HAS_SEEN_ONBOARDING = booleanPreferencesKey("has_seen_onboarding")
        val SAVED_SCANNER_PRESET = stringPreferencesKey("saved_scanner_preset")
        val ALERT_BUY = booleanPreferencesKey("alert_buy_signals")
        val ALERT_SELL = booleanPreferencesKey("alert_sell_signals")
        val ALERT_CE_BUY = booleanPreferencesKey("alert_ce_buy_signals")
        val ALERT_PE_BUY = booleanPreferencesKey("alert_pe_buy_signals")
        val ALERT_TARGET = booleanPreferencesKey("alert_target_hit")
        val ALERT_SL = booleanPreferencesKey("alert_stop_loss")
        val ALERT_EXIT = booleanPreferencesKey("alert_exit_signals")
        val ALERT_EXPIRED = booleanPreferencesKey("alert_expired_signals")
        val ALERT_SESSION = booleanPreferencesKey("alert_market_session")
    }

    val preferencesFlow: Flow<LocalAppPreferences> = context.signaloraDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: AppThemeMode.DARK.name
        val theme = enumValues<AppThemeMode>().firstOrNull { it.name == themeStr } ?: AppThemeMode.DARK
        LocalAppPreferences(
            themeMode = theme,
            hasSeenOnboarding = prefs[Keys.HAS_SEEN_ONBOARDING] ?: false,
            savedScannerPreset = prefs[Keys.SAVED_SCANNER_PRESET] ?: "ALL",
            alertBuySignals = prefs[Keys.ALERT_BUY] ?: true,
            alertSellSignals = prefs[Keys.ALERT_SELL] ?: true,
            alertCeBuySignals = prefs[Keys.ALERT_CE_BUY] ?: true,
            alertPeBuySignals = prefs[Keys.ALERT_PE_BUY] ?: true,
            alertTargetHit = prefs[Keys.ALERT_TARGET] ?: true,
            alertStopLoss = prefs[Keys.ALERT_SL] ?: true,
            alertExitSignals = prefs[Keys.ALERT_EXIT] ?: true,
            alertExpiredSignals = prefs[Keys.ALERT_EXPIRED] ?: true,
            alertMarketSession = prefs[Keys.ALERT_SESSION] ?: true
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

    suspend fun updateNotificationPrefs(
        buy: Boolean,
        sell: Boolean,
        ceBuy: Boolean,
        peBuy: Boolean,
        target: Boolean,
        sl: Boolean,
        exit: Boolean,
        expired: Boolean,
        session: Boolean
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
        }
    }
}
