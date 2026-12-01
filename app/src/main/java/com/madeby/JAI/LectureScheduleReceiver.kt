package com.madeby.JAI

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class LectureScheduleReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_LECTURE_START = "com.madeby.JAI.ACTION_LECTURE_START"
        const val ACTION_LECTURE_PRE_REMIND = "com.madeby.JAI.ACTION_LECTURE_PRE_REMIND"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        val action = intent.action
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED -> {
                        maybeNotifyPreLecture(appCtx)
                        maybeNotifyLecture(appCtx)
                        LectureScheduleScheduler.scheduleAll(appCtx)
                    }
                    ACTION_LECTURE_PRE_REMIND -> {
                        maybeNotifyPreLecture(appCtx)
                        LectureScheduleScheduler.scheduleAll(appCtx)
                    }
                    ACTION_LECTURE_START -> {
                        maybeNotifyLecture(appCtx)
                        LectureScheduleScheduler.scheduleAll(appCtx)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun maybeNotifyPreLecture(context: Context) {
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val jsonStr = prefs.getString("lecture_schedules_json", "[]") ?: "[]"
        val items = loadLectureSchedulesFromJson(jsonStr).filter { it.enabled }
        if (items.isEmpty()) return

        val cal = Calendar.getInstance()
        val currentMins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

        for (item in items) {
            val startMins = parseTimeToMinutes(item.startTime) ?: continue
            val minsUntilStart = if (startMins >= currentMins) {
                startMins - currentMins
            } else {
                24 * 60 - currentMins + startMins
            }
            if (minsUntilStart !in 1..(LectureScheduleScheduler.PRE_REMIND_MINUTES + 1)) continue

            val targetCal = (cal.clone() as Calendar).apply {
                if (startMins < currentMins) add(Calendar.DAY_OF_YEAR, 1)
            }
            val targetDateStr = dateFmt.format(targetCal.time)
            val skipKey = "skipped_lecture_${targetDateStr}_${item.title}_${item.startTime}"
            if (prefs.getBoolean(skipKey, false)) continue

            val preNotifyKey = "lecture_pre_notified_${targetDateStr}_${item.title}_${item.startTime}"
            if (prefs.getBoolean(preNotifyKey, false)) continue

            prefs.edit().putBoolean(preNotifyKey, true).apply()
            val displayMins = minsUntilStart.coerceAtMost(LectureScheduleScheduler.PRE_REMIND_MINUTES)
            postPreLectureNotification(context, item, displayMins)
        }
    }

    private fun postPreLectureNotification(context: Context, item: LectureScheduleItem, minsUntilStart: Int) {
        NotificationHelper.createAllNotificationChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val notifId = 5100 + ((item.title + item.startTime).hashCode() and 0x7FFF)
        val openPending = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val minLabel = if (minsUntilStart == 1) "1 min" else "$minsUntilStart min"
        val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_LECTURE)
            .setSmallIcon(R.drawable.ic_small_app_logo)
            .setContentTitle("🎓 Class in $minLabel: ${item.title}")
            .setContentText("${item.title} (${item.startTime} – ${item.endTime}) starts soon. Get ready!")
            .setAutoCancel(true)
            .setSound(soundUri)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
            .setContentIntent(openPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(notifId, notification)
    }

    private fun maybeNotifyLecture(context: Context) {
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val jsonStr = prefs.getString("lecture_schedules_json", "[]") ?: "[]"
        val items = loadLectureSchedulesFromJson(jsonStr).filter { it.enabled }
        if (items.isEmpty()) return

        val cal = Calendar.getInstance()
        val currentMins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val currentSecs = cal.get(Calendar.SECOND)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

        // Check if TimerService is already running an active lecture
        val timerState = prefs.getString("timerState", TimerState.IDLE.name)
        val timerMode = prefs.getString("timer_mode", "SUBJECT")
        val lectureModeEnabled = prefs.getBoolean("lecture_mode_enabled", false)
        val isAlreadyRunningLecture = (timerState == TimerState.STUDYING.name || timerState == TimerState.PAUSED.name) &&
                timerMode == "LECTURE" && lectureModeEnabled

        for (item in items) {
            val startMins = parseTimeToMinutes(item.startTime) ?: continue
            val endMins = parseTimeToMinutes(item.endTime) ?: continue

            // Allow match if current time is within [startMins, endMins), including overnight schedules
            val inSession = if (endMins >= startMins) {
                currentMins in startMins until endMins
            } else {
                currentMins >= startMins || currentMins < endMins
            }
            if (inSession) {
                val skipKey = "skipped_lecture_${todayStr}_${item.title}_${item.startTime}"
                if (prefs.getBoolean(skipKey, false)) continue

                val switchKey = "lecture_switch_asked_${todayStr}_${item.title}_${item.startTime}"
                if (prefs.getBoolean(switchKey, false)) continue

                val diffMins = if (endMins >= currentMins) (endMins - currentMins) else (24 * 60 - currentMins + endMins)
                val remainingSecs = (diffMins * 60 - currentSecs).toLong().coerceAtLeast(1L)
                if (remainingSecs <= 30L) continue

                val isIdleOrEnded = timerState == TimerState.IDLE.name || timerState == TimerState.LECTURE_ENDED.name || timerState == null
                if (isIdleOrEnded) {
                    // Auto-start scheduled lecture immediately if no active timer is running;
                    // on Android 12+ background FGS starts may be restricted, so fall back to notification.
                    prefs.edit()
                        .putBoolean(switchKey, true)
                        .putBoolean("pending_switch_to_lecture", false)
                        .putString("pending_lecture_skip_key", skipKey)
                        .apply()
                    val serviceIntent = Intent(context, TimerService::class.java).apply {
                        action = TimerService.ACTION_START_LECTURE
                        putExtra(TimerService.EXTRA_LECTURE_TITLE, item.title)
                        putExtra(TimerService.EXTRA_LECTURE_SUBJECT_ID, item.subjectId)
                        putExtra(TimerService.EXTRA_LECTURE_REMAINING_SECS, remainingSecs)
                    }
                    try {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            context.startForegroundService(serviceIntent)
                        } else {
                            context.startService(serviceIntent)
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("LectureScheduleReceiver", "Background FGS start restricted, falling back to notification", e)
                        postLectureNotification(context, item, remainingSecs)
                    }
                } else if (!isAlreadyRunningLecture) {
                    // A different study session is actively running: prompt to switch without abruptly killing it
                    prefs.edit()
                        .putBoolean("pending_switch_to_lecture", true)
                        .putBoolean(switchKey, true)
                        .putString("pending_lecture_title", item.title)
                        .putString("pending_lecture_start", item.startTime)
                        .putString("pending_lecture_end", item.endTime)
                        .putLong("pending_lecture_remaining_secs", remainingSecs)
                        .putString("pending_lecture_skip_key", skipKey)
                        .putString("pending_lecture_subject_id", item.subjectId)
                        .apply()
                    postLectureNotification(context, item, remainingSecs)
                }
                break
            }
        }
    }

    private fun postLectureNotification(context: Context, item: LectureScheduleItem, remainingSecs: Long) {
        NotificationHelper.createAllNotificationChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(TimerService.EXTRA_SWITCH_TO_LECTURE, true)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            5001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remainingMins = (remainingSecs / 60).coerceAtLeast(1)
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val notification = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_LECTURE)
            .setSmallIcon(R.drawable.ic_small_app_logo)
            .setContentTitle("🎓 Class Starting: ${item.title}")
            .setContentText("Class (${item.startTime} – ${item.endTime}) is now in session (~$remainingMins min left). Tap to begin.")
            .setAutoCancel(true)
            .setSound(soundUri)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
            .setContentIntent(openPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.notify(NotificationHelper.NOTIFICATION_ID_LECTURE, notification)
    }
}
