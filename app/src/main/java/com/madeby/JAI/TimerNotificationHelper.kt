package com.madeby.JAI

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

/**
 * Builds and posts timer alert notifications (inactivity check-in, auto-pause)
 * on behalf of [TimerService].
 */
internal object TimerNotificationHelper {

    fun ensureChannels(context: Context) {
        NotificationHelper.createAllNotificationChannels(context)
    }

    fun postInactivityCheck(context: Context, notificationId: Int, confirmAction: String) {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context, 10, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val confirmIntent = Intent(context, TimerService::class.java).apply {
            action = confirmAction
        }
        val confirmPending = PendingIntent.getService(
            context, 11, confirmIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_INACTIVITY)
            .setSmallIcon(R.drawable.ic_flame)
            .setContentTitle("Are you still studying?")
            .setContentText("3.5 hours continuous study reached. Tap below to confirm you are active.")
            .setAutoCancel(true)
            .setSound(soundUri)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .addAction(R.drawable.ic_flame, "I'm Still Studying", confirmPending)
            .build()
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(notificationId, notification)
    }

    fun cancelInactivityCheck(context: Context, notificationId: Int) {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(notificationId)
    }

    fun postAutoPaused(
        context: Context,
        message: String = "Study timer paused after 3.5h continuous session without activity check-in."
    ) {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context, 12, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_INACTIVITY)
            .setSmallIcon(R.drawable.ic_small_app_logo)
            .setContentTitle("Timer Auto-Paused")
            .setContentText(message)
            .setAutoCancel(true)
            .setSound(soundUri)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .build()
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NotificationHelper.NOTIFICATION_ID_AUTO_PAUSED, notification)
    }
}
