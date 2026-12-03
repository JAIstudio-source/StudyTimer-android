package com.madeby.JAI

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Unified, single source of truth for focus time calculations across the application.
 * Ensures Today's Focus Card, Insights Pie Chart, and Leaderboard display identical,
 * perfectly synchronized minute counts without drifting.
 */
object FocusTimeProvider {

    private const val PREFS_NAME = "StudyTimerPrefs"
    private const val MAX_IN_FLIGHT_MS = 14400_000L

    fun getTodayKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    /**
     * Pure calculation for Today's total focus time in seconds.
     * Combines committed focus total for today and any active in-flight study session.
     */
    internal fun computeTodayFocusSeconds(
        committedTodaySecs: Long,
        timerState: String,
        accumulatedStudySecs: Long
    ): Long {
        val runningStudy = if (timerState != "IDLE") {
            accumulatedStudySecs.coerceAtLeast(0L)
        } else {
            0L
        }
        return (committedTodaySecs.coerceAtLeast(0L) + runningStudy).coerceAtLeast(0L)
    }

    /**
     * Pure calculation of verified (non-manual) timer focus seconds for a single date.
     * Shared by Leaderboard calculations to keep in-flight and bonus rules consistent and testable.
     */
    internal fun computeVerifiedFocusSeconds(
        realSessionSumSecs: Long,
        isToday: Boolean,
        timerState: String,
        openFocusStartMs: Long?,
        openFocusManual: Boolean,
        dayStartMs: Long,
        nowMs: Long,
        adminBonusSecs: Long = 0L,
        devBonusSecs: Long = 0L,
        includeBonus: Boolean = true
    ): Long {
        val inFlightStudy = if (isToday && timerState == "STUDYING" && openFocusStartMs != null && !openFocusManual) {
            val effectiveStart = maxOf(openFocusStartMs, dayStartMs)
            val gapMs = (nowMs - effectiveStart).coerceAtLeast(0L)
            minOf(gapMs, MAX_IN_FLIGHT_MS) / 1000L
        } else {
            0L
        }
        val bonus = if (includeBonus) {
            maxOf(adminBonusSecs.coerceAtLeast(0L), devBonusSecs.coerceAtLeast(0L))
        } else {
            0L
        }
        return (realSessionSumSecs.coerceAtLeast(0L) + inFlightStudy + bonus).coerceAtLeast(0L)
    }

    /**
     * Returns all "yyyy-MM-dd" date keys from the start of [period] through [nowMillis] inclusive.
     */
    internal fun computePeriodDateKeys(
        period: LeaderboardPeriod,
        nowMillis: Long = System.currentTimeMillis()
    ): List<String> {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val startCal = when (period) {
            LeaderboardPeriod.DAILY -> Calendar.getInstance().apply {
                timeInMillis = now.timeInMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            LeaderboardPeriod.WEEKLY -> WeekHelper.mondayOf(now)
            LeaderboardPeriod.MONTHLY -> Calendar.getInstance().apply {
                timeInMillis = now.timeInMillis
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }
        val keys = ArrayList<String>()
        val scanCal = Calendar.getInstance().apply { timeInMillis = startCal.timeInMillis }
        while (!scanCal.after(now)) {
            keys.add(sdf.format(scanCal.time))
            scanCal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return keys
    }

    /**
     * Centralized calculation for Today's total focus time in seconds.
     * Combines committed focus total for today and any active in-flight study session.
     */
    fun getTodayFocusSeconds(context: Context): Long {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val todayStr = getTodayKey()
        val committedToday = sp.getLong("${todayStr}_focus_total", 0L)
        val timerStateStr = sp.getString("timerState", "IDLE") ?: "IDLE"
        val accumulated = sp.getLong("accumulatedStudy", 0L)
        return computeTodayFocusSeconds(committedToday, timerStateStr, accumulated)
    }

    /**
     * Calculates total focus seconds for any given date.
     * If dateStr is today, includes active in-flight study seconds.
     */
    fun getFocusSecondsForDate(context: Context, dateStr: String): Long {
        val todayStr = getTodayKey()
        if (dateStr == todayStr) {
            return getTodayFocusSeconds(context)
        }
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return sp.getLong("${dateStr}_focus_total", 0L).coerceAtLeast(0L)
    }

    /**
     * Calculates the real focus seconds across a leaderboard period (DAILY, WEEKLY, MONTHLY).
     */
    fun getFocusSecondsForPeriod(context: Context, period: LeaderboardPeriod): Long {
        return computePeriodDateKeys(period).sumOf { dateStr ->
            getFocusSecondsForDate(context, dateStr)
        }
    }
}
