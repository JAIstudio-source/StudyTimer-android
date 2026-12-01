package com.madeby.JAI

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class GoalReminderReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_DAILY_REMIND = "com.madeby.JAI.ACTION_DAILY_REMIND"
        const val ACTION_GOAL_ITEM_REMIND = "com.madeby.JAI.ACTION_GOAL_ITEM_REMIND"
        const val EXTRA_GOAL_ID = "extra_goal_id"
        const val EXTRA_GOAL_TITLE = "extra_goal_title"
        private const val NOTIFICATION_ID = NotificationHelper.NOTIFICATION_ID_GOAL_REMINDER
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val appCtx = context.applicationContext
        val action = intent.action
        val goalId = intent.getStringExtra(EXTRA_GOAL_ID) ?: ""
        val goalTitle = intent.getStringExtra(EXTRA_GOAL_TITLE) ?: "Study Goal"
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                NotificationHelper.createAllNotificationChannels(appCtx)
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED -> {
                        GoalReminderScheduler.schedule(appCtx)
                        GoalReminderScheduler.rescheduleAllGoalReminders(appCtx)
                    }
                    ACTION_DAILY_REMIND -> {
                        maybeShowReminder(appCtx)
                        GoalReminderScheduler.schedule(appCtx)
                    }
                    ACTION_GOAL_ITEM_REMIND -> {
                        showGoalItemReminder(appCtx, goalId, goalTitle)
                        GoalReminderScheduler.rescheduleAllGoalReminders(appCtx)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showGoalItemReminder(context: Context, goalId: String, goalTitle: String) {
        if (goalId.isBlank()) return
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val jsonStr = prefs.getString("session_goals_json", "[]") ?: "[]"
        try {
            val array = org.json.JSONArray(jsonStr)
            var isCompleted = false
            var isScheduledToday = true
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                if (obj.optString("id") == goalId) {
                    if (obj.optBoolean("completed", false)) {
                        isCompleted = true
                    }
                    val daysArr = obj.optJSONArray("scheduledDays")
                    if (daysArr != null && daysArr.length() in 1..6) {
                        val days = mutableListOf<Int>()
                        for (d in 0 until daysArr.length()) days.add(daysArr.getInt(d))
                        isScheduledToday = PlannerHistoryManager.isGoalScheduledOnDay(days, Calendar.getInstance())
                    }
                    break
                }
            }
            if (isCompleted || !isScheduledToday) return
        } catch (e: Exception) {
            android.util.Log.w("GoalReminderReceiver", "Failed to parse session_goals_json for goal $goalId", e)
            return
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val notifId = 40000 + (goalId.hashCode() and 0x7FFFFFFF) % 100000
        val openPending = PendingIntent.getActivity(
            context, notifId, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val notification = NotificationCompat.Builder(context, GoalReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_flame)
            .setContentTitle("Study Goal Reminder")
            .setContentText("Time to focus on: $goalTitle")
            .setAutoCancel(true)
            .setSound(soundUri)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(notifId, notification)
    }

    private fun maybeShowReminder(context: Context) {
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val focus = prefs.getLong("${todayStr}_focus_total", 0L) + prefs.getLong("accumulatedStudy", 0L)
        val goal = prefs.getLong("${todayStr}_goal_secs", prefs.getLong("daily_goal_secs", 2700L))
        if (focus >= goal) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val notification = NotificationCompat.Builder(context, GoalReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_flame)
            .setContentTitle(context.getString(R.string.goal_reminder_title))
            .setContentText(context.getString(R.string.goal_reminder_text, focus / 3600, (focus % 3600) / 60, context.getString(R.string.duration_h_m, goal / 3600, (goal % 3600) / 60)))
            .setAutoCancel(true)
            .setSound(soundUri)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, notification)
    }
}
