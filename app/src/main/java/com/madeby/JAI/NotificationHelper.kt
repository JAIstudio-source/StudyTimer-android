package com.madeby.JAI

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

object NotificationHelper {

    const val CHANNEL_TIMER = "study_timer_channels"
    const val CHANNEL_COMPLETION = "study_timer_completion_v4"
    const val CHANNEL_GOAL_REMINDER = "goal_reminders_v4"
    const val CHANNEL_LECTURE = "lecture_schedule_v1"
    const val CHANNEL_FESTIVALS = "festivals_v1"
    const val CHANNEL_INACTIVITY = "study_inactivity_v1"
    const val CHANNEL_MILESTONES = "milestones_v1"

    // Legacy channel IDs that previously caused duplicate entries in system notification settings.
    // They are explicitly deleted on startup so user settings stay clean.
    private val LEGACY_CHANNELS_TO_DELETE = listOf(
        "study_timer_channel",
        "study_timer_completion",
        "study_timer_goal_reminder",
        "study_timer_completion_v3",
        "goal_reminders_v3"
    )

    const val NOTIFICATION_ID_TIMER = 1001
    const val NOTIFICATION_ID_COMPLETION = 1002
    const val NOTIFICATION_ID_INACTIVITY_CHECK = 1005
    const val NOTIFICATION_ID_AUTO_PAUSED = 1006
    const val NOTIFICATION_ID_GOAL_REMINDER = 1007
    const val NOTIFICATION_ID_LECTURE = 1008
    const val NOTIFICATION_ID_FESTIVAL = 1009
    const val NOTIFICATION_ID_MILESTONE = 1010
    const val NOTIFICATION_ID_LEADERBOARD_RANK = 1011

    /**
     * Initializes all app notification channels (Android O+) and cleans up legacy duplicates.
     */
    fun createAllNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        // Step 0: Remove legacy duplicate channels from system settings
        LEGACY_CHANNELS_TO_DELETE.forEach { legacyId ->
            try {
                nm.deleteNotificationChannel(legacyId)
            } catch (_: Exception) {}
        }

        // 1. Ongoing Timer Channel (Tray & Status Bar)
        if (nm.getNotificationChannel(CHANNEL_TIMER) == null) {
            val timerChannel = NotificationChannel(
                CHANNEL_TIMER,
                context.getString(R.string.channel_control_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.channel_control_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(timerChannel)
        }

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .build()

        val soundChannels = listOf(
            Triple(CHANNEL_COMPLETION, R.string.channel_completion_name to R.string.channel_completion_desc, false),
            Triple(CHANNEL_GOAL_REMINDER, R.string.goal_channel_name to R.string.goal_channel_desc, true),
            Triple(CHANNEL_LECTURE, R.string.channel_lecture_name to R.string.channel_lecture_desc, true),
            Triple(CHANNEL_INACTIVITY, R.string.channel_inactivity_name to R.string.channel_inactivity_desc, true),
            Triple(CHANNEL_MILESTONES, R.string.channel_milestones_name to R.string.channel_milestones_desc, true),
            Triple(CHANNEL_FESTIVALS, R.string.channel_festivals_name to R.string.channel_festivals_desc, true)
        )

        for ((channelId, resPair, vibrate) in soundChannels) {
            if (nm.getNotificationChannel(channelId) == null) {
                val channel = NotificationChannel(
                    channelId,
                    context.getString(resPair.first),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(resPair.second)
                    enableVibration(vibrate)
                    setSound(soundUri, audioAttributes)
                    setShowBadge(true)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    fun showLeaderboardRankNotification(context: Context, rank: Int) {
        if (rank !in 1..3) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        createAllNotificationChannels(context)

        val openPending = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_LEADERBOARD_RANK,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (rank == 1) {
            "🏆 You're #1 on Today's Leaderboard!"
        } else {
            "🥉 You're in the Top 3 Today!"
        }
        val body = if (rank == 1) {
            "You just took the top spot today. Keep the focus going!"
        } else {
            "You're currently #$rank on today's leaderboard. Great consistency!"
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_MILESTONES)
            .setSmallIcon(R.drawable.ic_flame)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID_LEADERBOARD_RANK, notif)
    }
}
