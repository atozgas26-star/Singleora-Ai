package com.example.notifications

import com.example.domain.analysis.FiveMinuteSignal
import com.example.domain.analysis.FiveMinuteSignalAction
import com.example.domain.analysis.FiveMinuteSignalLifecycle
import com.example.domain.model.DataQualityStatus
import com.example.domain.time.IndianMarketClock
import java.util.Calendar

enum class SignalAlertEventType(val label: String) {
    NEW_BUY_SIGNAL("New BUY Signal"),
    NEW_SELL_SIGNAL("New SELL Signal"),
    STRONG_BUY_SIGNAL("STRONG BUY Signal"),
    STRONG_SELL_SIGNAL("STRONG SELL Signal"),
    TARGET_1_HIT("Target 1 Hit"),
    TARGET_2_HIT("Target 2 Hit"),
    STOP_LOSS_HIT("Stop Loss Hit"),
    SIGNAL_EXPIRED("Signal Expired"),
    SIGNAL_INVALIDATED("Signal Invalidated"),
    DATA_FEED_DISCONNECTED("Data Feed Disconnected"),
    DATA_FEED_RESTORED("Data Feed Restored")
}

data class NotificationPreferences(
    val enabled: Boolean = true,
    val quietHoursEnabled: Boolean = true,
    val quietStartHourIst: Int = 22,
    val quietEndHourIst: Int = 8,
    val enabledEvents: Set<SignalAlertEventType> = SignalAlertEventType.entries.toSet()
)

data class SmartAlertDecision(
    val shouldDeliver: Boolean,
    val eventType: SignalAlertEventType?,
    val deduplicationKey: String,
    val title: String,
    val body: String,
    val blockedReason: String? = null
)

/**
 * Smart Notification Policy Engine.
 *
 * Guarantees:
 * - Covers all 11 required signal & data-feed alert events.
 * - Triggers ONLY on validated non-WAIT signals (blocks STALE / INVALID / UNAVAILABLE / WAIT).
 * - Enforces Asia/Kolkata quiet hours.
 * - Prevents duplicate alert floods using deterministic event deduplication keys.
 */
object SignalAlertPolicyEngine {

    fun isInQuietHoursIst(
        nowEpochMs: Long,
        prefs: NotificationPreferences
    ): Boolean {
        if (!prefs.quietHoursEnabled) return false
        val cal = IndianMarketClock.nowCalendarIst(nowEpochMs)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val start = prefs.quietStartHourIst.coerceIn(0, 23)
        val end = prefs.quietEndHourIst.coerceIn(0, 23)
        return if (start < end) {
            hour in start until end
        } else {
            // Overnight window e.g. 22:00 -> 08:00 IST
            hour >= start || hour < end
        }
    }

    fun evaluateSignalAlert(
        signal: FiveMinuteSignal,
        prefs: NotificationPreferences,
        alreadyDeliveredKeys: Set<String>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): SmartAlertDecision {
        if (!prefs.enabled) {
            return SmartAlertDecision(false, null, "", "", "", "Notifications disabled by user.")
        }
        if (signal.action == FiveMinuteSignalAction.WAIT) {
            return SmartAlertDecision(false, null, "", "", "", "WAIT state never triggers a BUY/SELL alert.")
        }
        if (signal.dataQualityStatus in setOf(DataQualityStatus.STALE, DataQualityStatus.INVALID, DataQualityStatus.UNAVAILABLE)) {
            return SmartAlertDecision(false, null, "", "", "", "Blocked: invalid/stale/unavailable data (${signal.dataQualityStatus.label}).")
        }

        val eventType = when (signal.lifecycle) {
            FiveMinuteSignalLifecycle.TARGET_1_HIT -> SignalAlertEventType.TARGET_1_HIT
            FiveMinuteSignalLifecycle.TARGET_2_HIT -> SignalAlertEventType.TARGET_2_HIT
            FiveMinuteSignalLifecycle.STOP_LOSS_HIT -> SignalAlertEventType.STOP_LOSS_HIT
            FiveMinuteSignalLifecycle.EXPIRED -> SignalAlertEventType.SIGNAL_EXPIRED
            FiveMinuteSignalLifecycle.INVALIDATED -> SignalAlertEventType.SIGNAL_INVALIDATED
            FiveMinuteSignalLifecycle.NEW, FiveMinuteSignalLifecycle.ACTIVE -> when (signal.action) {
                FiveMinuteSignalAction.STRONG_BUY -> SignalAlertEventType.STRONG_BUY_SIGNAL
                FiveMinuteSignalAction.BUY -> SignalAlertEventType.NEW_BUY_SIGNAL
                FiveMinuteSignalAction.STRONG_SELL -> SignalAlertEventType.STRONG_SELL_SIGNAL
                FiveMinuteSignalAction.SELL -> SignalAlertEventType.NEW_SELL_SIGNAL
                FiveMinuteSignalAction.WAIT -> return SmartAlertDecision(false, null, "", "", "", "WAIT")
            }
        }

        if (eventType !in prefs.enabledEvents) {
            return SmartAlertDecision(false, eventType, "", "", "", "Alert type ${eventType.label} disabled in preferences.")
        }

        val alertKey = "${signal.deduplicationKey}_${eventType.name}"
        if (alertKey in alreadyDeliveredKeys) {
            return SmartAlertDecision(false, eventType, alertKey, "", "", "Duplicate alert suppressed ($alertKey).")
        }

        if (isInQuietHoursIst(nowEpochMs, prefs)) {
            return SmartAlertDecision(false, eventType, alertKey, "", "", "Suppressed during IST quiet hours (${prefs.quietStartHourIst}:00–${prefs.quietEndHourIst}:00 IST).")
        }

        val title = "${eventType.label}: ${signal.instrument.symbol} (${signal.timeframe.label})"
        val body = "${signal.action.label} @ ${signal.entryPrice ?: "-"} | SL ${signal.stopLoss ?: "-"} | T1 ${signal.target1 ?: "-"} | Score ${signal.ruleConfirmationScore}/100 [${signal.dataQualityStatus.label}]"
        return SmartAlertDecision(
            shouldDeliver = true,
            eventType = eventType,
            deduplicationKey = alertKey,
            title = title,
            body = body
        )
    }

    fun evaluateFeedStatusAlert(
        isDisconnected: Boolean,
        providerName: String,
        detail: String,
        prefs: NotificationPreferences,
        alreadyDeliveredKeys: Set<String>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): SmartAlertDecision {
        val eventType = if (isDisconnected) {
            SignalAlertEventType.DATA_FEED_DISCONNECTED
        } else {
            SignalAlertEventType.DATA_FEED_RESTORED
        }
        val bucketMin = nowEpochMs / 60_000L
        val key = "FEED_${eventType.name}_${providerName}_${bucketMin / 5}"
        if (!prefs.enabled || eventType !in prefs.enabledEvents) {
            return SmartAlertDecision(false, eventType, key, "", "", "Feed alert disabled.")
        }
        if (key in alreadyDeliveredKeys) {
            return SmartAlertDecision(false, eventType, key, "", "", "Duplicate feed alert suppressed.")
        }
        if (isInQuietHoursIst(nowEpochMs, prefs)) {
            return SmartAlertDecision(false, eventType, key, "", "", "Suppressed during IST quiet hours.")
        }
        return SmartAlertDecision(
            shouldDeliver = true,
            eventType = eventType,
            deduplicationKey = key,
            title = "${eventType.label}: $providerName",
            body = detail
        )
    }
}
