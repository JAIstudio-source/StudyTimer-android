package com.madeby.JAI

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import java.util.Calendar

fun parseTimeToMinutes(timeStr: String): Int? {
    val parts = timeStr.trim().split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    return h * 60 + m
}

fun loadLectureSchedulesFromJson(jsonStr: String): List<LectureScheduleItem> {
    val list = ArrayList<LectureScheduleItem>()
    try {
        val array = JSONArray(jsonStr)
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            list.add(
                LectureScheduleItem(
                    id = obj.optString("id", java.util.UUID.randomUUID().toString()),
                    title = obj.getString("title"),
                    startTime = obj.getString("startTime"),
                    endTime = obj.getString("endTime"),
                    enabled = obj.optBoolean("enabled", true),
                    subjectId = obj.optString("subjectId", "general")
                )
            )
        }
    } catch (_: Exception) {}
    return list
}

object LectureScheduleScheduler {

    private const val REQUEST_CODE = 4001
    private const val REQUEST_CODE_PRE_REMIND = 4002
    const val PRE_REMIND_MINUTES = 5

    /**
     * Schedules AlarmManager alarms for the earliest upcoming enabled lecture:
     * 1. A pre-class reminder [PRE_REMIND_MINUTES] minutes before start.
     * 2. The exact class start alarm.
     */
    fun scheduleAll(context: Context) {
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val jsonStr = prefs.getString("lecture_schedules_json", "[]") ?: "[]"
        val items = loadLectureSchedulesFromJson(jsonStr).filter { it.enabled }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        if (items.isEmpty()) {
            cancelAll(context)
            return
        }

        NotificationHelper.createAllNotificationChannels(context)

        val nowMs = System.currentTimeMillis()
        var earliestStartMs: Long? = null
        var earliestPreMs: Long? = null

        for (item in items) {
            val startMins = parseTimeToMinutes(item.startTime) ?: continue
            val h = startMins / 60
            val m = startMins % 60

            val startCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, h)
                set(Calendar.MINUTE, m)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMs) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            val startTrigger = startCal.timeInMillis
            if (earliestStartMs == null || startTrigger < earliestStartMs) {
                earliestStartMs = startTrigger
            }

            val preCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, h)
                set(Calendar.MINUTE, m)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.MINUTE, -PRE_REMIND_MINUTES)
                if (timeInMillis <= nowMs) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            val preTrigger = preCal.timeInMillis
            if (earliestPreMs == null || preTrigger < earliestPreMs) {
                earliestPreMs = preTrigger
            }
        }

        earliestStartMs?.let {
            scheduleAlarm(context, alarmManager, REQUEST_CODE, LectureScheduleReceiver.ACTION_LECTURE_START, it)
        }
        earliestPreMs?.let {
            scheduleAlarm(context, alarmManager, REQUEST_CODE_PRE_REMIND, LectureScheduleReceiver.ACTION_LECTURE_PRE_REMIND, it)
        }
    }

    private fun scheduleAlarm(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        action: String,
        targetMs: Long
    ) {
        val intent = Intent(context, LectureScheduleReceiver::class.java).apply {
            this.action = action
        }
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val exact = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.M -> false
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> alarmManager.canScheduleExactAlarms()
            else -> true
        }

        try {
            if (exact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, targetMs, pending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, targetMs, pending)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, targetMs, pending)
            }
        } catch (_: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, targetMs, pending)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, targetMs, pending)
            }
        }
    }

    fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val targets = listOf(
            REQUEST_CODE to LectureScheduleReceiver.ACTION_LECTURE_START,
            REQUEST_CODE_PRE_REMIND to LectureScheduleReceiver.ACTION_LECTURE_PRE_REMIND
        )
        for ((code, action) in targets) {
            val intent = Intent(context, LectureScheduleReceiver::class.java).apply {
                this.action = action
            }
            val pending = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.cancel(pending)
        }
    }
}
