package com.madeby.JAI

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * Builds and posts timer foreground & alert notifications (ongoing timer, inactivity check-in, auto-pause)
 * on behalf of [TimerService].
 */
internal object TimerNotificationHelper {

    private var cachedLectureBitmap: Bitmap? = null
    private var cachedFlameBitmap: Bitmap? = null

    fun getCachedLargeIconBitmap(context: Context, isStudying: Boolean): Bitmap? {
        return if (isStudying) {
            if (cachedLectureBitmap == null || cachedLectureBitmap?.isRecycled == true) {
                cachedLectureBitmap = runCatching {
                    BitmapFactory.decodeResource(context.resources, R.drawable.ic_lecture_logo)
                }.getOrNull()
            }
            cachedLectureBitmap
        } else {
            if (cachedFlameBitmap == null || cachedFlameBitmap?.isRecycled == true) {
                cachedFlameBitmap = runCatching {
                    BitmapFactory.decodeResource(context.resources, R.drawable.ic_flame)
                }.getOrNull()
            }
            cachedFlameBitmap
        }
    }

    fun buildForegroundNotification(
        context: Context,
        channelId: String,
        currentTimerState: TimerState,
        timerMode: String,
        lectureModeEnabled: Boolean,
        focusRemainingSecs: Long,
        breakRemainingSecs: Long,
        accumulatedStudy: Long,
        currentBreakSeconds: Long,
        openAppPendingIntent: PendingIntent?,
        togglePendingIntent: PendingIntent?,
        stopPendingIntent: PendingIntent?,
        formatTime: (Long) -> String
    ): Notification {
        val activeSub = try {
            SubjectTagManager.getSelectedSubject(context)
        } catch (_: Exception) {
            null
        }
        val subDisplayName = if (activeSub != null && activeSub.name.isNotBlank() && activeSub.id != "general") {
            activeSub.name.trim()
        } else {
            ""
        }

        val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val title = when (currentTimerState) {
            TimerState.STUDYING -> {
                if (timerMode == "COUNTDOWN" && focusRemainingSecs < 0L) {
                    if (subDisplayName.isNotEmpty()) "Overtime Focus • $subDisplayName" else "Overtime Focus"
                } else if (timerMode == "LECTURE" && lectureModeEnabled) {
                    val lid = sharedPrefs.getString("active_lecture_subject_id", null)
                    val subName = if (lid != null) SubjectTagManager.resolveSubject(context, lid).name else ""
                    if (subName.isNotBlank()) "Class: $subName" else "Class in Session"
                } else {
                    if (subDisplayName.isNotEmpty()) subDisplayName else context.getString(R.string.notif_title_studying)
                }
            }
            TimerState.BREAK -> {
                if (subDisplayName.isNotEmpty()) "Break • $subDisplayName" else context.getString(R.string.notif_title_break)
            }
            TimerState.PAUSED -> {
                if (subDisplayName.isNotEmpty()) "Paused • $subDisplayName" else context.getString(R.string.notif_title_paused)
            }
            TimerState.LECTURE_ENDED -> "Class Ended"
            TimerState.IDLE -> "Class Schedule Ready"
        }

        val content = when (currentTimerState) {
            TimerState.IDLE -> "Waiting for next scheduled class..."
            TimerState.LECTURE_ENDED -> "Tap to take a break or extend your session"
            else -> {
                val isCountdownMode = timerMode == "COUNTDOWN" || (timerMode == "LECTURE" && lectureModeEnabled)
                if (currentTimerState == TimerState.STUDYING || currentTimerState == TimerState.PAUSED) {
                    if (isCountdownMode) {
                        if (focusRemainingSecs < 0L) {
                            "+${formatTime(-focusRemainingSecs)} Overtime • Break: ${formatTime(currentBreakSeconds)}"
                        } else {
                            context.getString(R.string.notif_content_countdown, formatTime(focusRemainingSecs), formatTime(currentBreakSeconds))
                        }
                    } else {
                        context.getString(R.string.notif_content_stopwatch, formatTime(accumulatedStudy), formatTime(currentBreakSeconds))
                    }
                } else {
                    if (timerMode == "COUNTDOWN" && breakRemainingSecs > 0L) {
                        context.getString(R.string.notif_content_break_countdown, formatTime(breakRemainingSecs), formatTime(accumulatedStudy))
                    } else {
                        context.getString(R.string.notif_content_break_stopwatch, formatTime(currentBreakSeconds), formatTime(accumulatedStudy))
                    }
                }
            }
        }

        val actionText = when (currentTimerState) {
            TimerState.STUDYING -> context.getString(R.string.notif_action_switch_to_break)
            TimerState.BREAK -> context.getString(R.string.notif_action_resume_focus)
            else -> context.getString(R.string.notif_action_resume)
        }

        val primaryColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && sharedPrefs.getBoolean("dynamic_color", false)) {
            context.getColor(android.R.color.system_accent1_500)
        } else {
            sharedPrefs.safeInt("customPrimary", 0xFFA78BFA.toInt())
        }

        val largeIconBm = getCachedLargeIconBitmap(context, currentTimerState == TimerState.STUDYING)
        val builder = NotificationCompat.Builder(context, channelId)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_small_app_logo)
            .apply {
                if (largeIconBm != null) setLargeIcon(largeIconBm)
            }
            .setOngoing(true)
            .setContentIntent(openAppPendingIntent)
            .setColor(primaryColor)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (currentTimerState != TimerState.IDLE) {
            builder.addAction(android.R.drawable.ic_media_next, actionText, togglePendingIntent)
            builder.addAction(R.drawable.ic_clock, context.getString(R.string.notif_action_end_session), stopPendingIntent)
        }

        return builder.build()
    }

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
