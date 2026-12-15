package com.example.notifications

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Handles remote Firebase Cloud Messaging alerts for Signals, Exits, and System Risk Pauses.
 */
class SignaloraMessagingService : FirebaseMessagingService() {

    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.i(TAG, "FCM registration token refreshed (length=${token.length}).")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: message.data["title"] ?: "Signalora AI Alert"
        val body = message.notification?.body ?: message.data["body"] ?: return
        val category = message.data["category"]?.uppercase().orEmpty()

        val channel = when (category) {
            "EXIT", "TARGET", "STOP_LOSS", "EXPIRED" -> SignalAlertChannel.EXIT_AND_TARGETS
            "NO_TRADE", "PAUSE", "PROVIDER_ERROR" -> SignalAlertChannel.SYSTEM_AND_PAUSES
            else -> SignalAlertChannel.VALIDATED_SIGNALS
        }

        val dispatcher = AndroidSignalNotificationDispatcher(applicationContext)
        val notifId = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        dispatcher.notifyAlert(channel, title, body, notifId)
    }

    companion object {
        private const val TAG = "SignaloraFCM"
    }
}
