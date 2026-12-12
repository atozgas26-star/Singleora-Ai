package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

enum class SignalAlertChannel(
    val channelId: String,
    val title: String,
    val descriptionText: String
) {
    VALIDATED_SIGNALS(
        channelId = "signalora_signals",
        title = "Validated Trading Signals",
        descriptionText = "Alerts for new validated BUY, SELL, and Index Option (CE/PE) signals."
    ),
    EXIT_AND_TARGETS(
        channelId = "signalora_exits",
        title = "Targets, Stop-Loss & EXIT Alerts",
        descriptionText = "Urgent notifications for Target 1/2/3, Stop-Loss hits, EXIT reversals, and signal expiry."
    ),
    SYSTEM_AND_PAUSES(
        channelId = "signalora_system",
        title = "Risk Pauses, NO TRADE & Provider Health",
        descriptionText = "Notifications when News & Event Shield, Daily Risk Cap, or Provider failure pauses scanning."
    )
}

interface SignalNotificationDispatcher {
    fun notifyAlert(channel: SignalAlertChannel, title: String, body: String, notificationId: Int)
}

class AndroidSignalNotificationDispatcher(
    private val context: Context
) : SignalNotificationDispatcher {

    init {
        ensureChannelsCreated(context)
    }

    override fun notifyAlert(
        channel: SignalAlertChannel,
        title: String,
        body: String,
        notificationId: Int
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannelsCreated(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val priority = if (channel == SignalAlertChannel.EXIT_AND_TARGETS || channel == SignalAlertChannel.VALIDATED_SIGNALS) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }

        val notification = NotificationCompat.Builder(context, channel.channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently by user; safely ignore notification dispatch.
        }
    }

    companion object {
        fun hasNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun ensureChannelsCreated(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            SignalAlertChannel.entries.forEach { ch ->
                val importance = if (ch == SignalAlertChannel.SYSTEM_AND_PAUSES) {
                    NotificationManager.IMPORTANCE_DEFAULT
                } else {
                    NotificationManager.IMPORTANCE_HIGH
                }
                val channel = NotificationChannel(ch.channelId, ch.title, importance).apply {
                    description = ch.descriptionText
                }
                mgr.createNotificationChannel(channel)
            }
        }
    }
}
