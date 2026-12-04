package com.madeby.JAI

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Verifies that manually added time (`MANUAL_FOCUS` / `*_focus_manual`) and
 * admin-verified leaderboard bonuses (`admin_leaderboard_bonus_secs_<date>`)
 * stay strictly scoped to their own day across midnight rollover in both Insights
 * ([StatsEngine] / [FocusTimeProvider]) and Leaderboard ([LeaderboardManager]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManualAndAdminRolloverTest {

    private lateinit var ctx: Context
    private val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private lateinit var yesterdayStr: String
    private lateinit var todayStr: String
    private var midnightMs: Long = 0L

    @Before
    fun setup() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("studytimer_timeline", Context.MODE_PRIVATE).edit().clear().commit()

        val todayCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        midnightMs = todayCal.timeInMillis
        todayStr = sdf.format(todayCal.time)

        val yestCal = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        yesterdayStr = sdf.format(yestCal.time)
    }

    @Test
    fun manualFocusAndMidnightRollover_insightsIncludesManual_leaderboardExcludesManual_andTodayStaysClean() {
        val yestBaseMs = midnightMs - 3_600_000L * 4 // 20:00 yesterday
        val entries = listOf(
            // 1. Yesterday 30m real timer session (20:00 -> 20:30)
            TimelineEntry(timestamp = yestBaseMs, state = "STUDYING", id = "r1"),
            TimelineEntry(timestamp = yestBaseMs + 1_800_000L, state = "IDLE", id = "r1_end"),
            // 2. Yesterday 20m manual focus session (21:00 -> 21:20)
            TimelineEntry(timestamp = yestBaseMs + 3_600_000L, state = "MANUAL_FOCUS", id = "m1"),
            TimelineEntry(timestamp = yestBaseMs + 4_800_000L, state = "IDLE", id = "m1_end"),
            // 3. Cross-midnight real session: 23:55 yesterday -> 00:05 today (5m yesterday + 5m today)
            TimelineEntry(timestamp = midnightMs - 300_000L, state = "STUDYING", id = "cross_yest"),
            TimelineEntry(timestamp = midnightMs - 1L, state = "IDLE", id = "cross_yest_end"),
            TimelineEntry(timestamp = midnightMs, state = "STUDYING", id = "cross_today"),
            TimelineEntry(timestamp = midnightMs + 300_000L, state = "IDLE", id = "cross_today_end")
        )
        TimelineLogger.importRaw(ctx, timelineToJsonString(entries))

        val prefs = ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("timerState", "IDLE")
            .putLong("${yesterdayStr}_focus_total", 1800L + 1200L + 300L)
            .putLong("${todayStr}_focus_total", 300L)
            .commit()

        val engine = StatsEngine(ctx)
        val (yestSessions, _) = engine.dayBlocks(yesterdayStr)
        val (todaySessions, _) = engine.dayBlocks(todayStr)

        // Insights includes real + manual + pre-midnight rollover (midnightMs - 1L truncates 299,999ms -> 299s)
        assertEquals(3299L, yestSessions.sumOf { it.secs })
        // Insights today includes only post-midnight rollover (no manual bleed)
        assertEquals(300L, todaySessions.sumOf { it.secs })

        // Leaderboard excludes manual time on yesterday (1800 + 299 = 2099s) and today stays 300s
        assertEquals(2099L, LeaderboardManager.getRealTimerFocusSecondsForDate(ctx, yesterdayStr))
        assertEquals(300L, LeaderboardManager.getRealTimerFocusSecondsForDate(ctx, todayStr))
        assertEquals(300L, FocusTimeProvider.getTodayFocusSeconds(ctx))
    }

    @Test
    fun adminVerifiedBonusOnYesterday_doesNotLeakIntoTodayOrCorruptInsightsAfterRollover() {
        val yestBaseMs = midnightMs - 3_600_000L * 2 // 22:00 yesterday
        val entries = listOf(
            TimelineEntry(timestamp = yestBaseMs, state = "STUDYING", id = "y1"),
            TimelineEntry(timestamp = yestBaseMs + 1_800_000L, state = "IDLE", id = "y1_end"),
            TimelineEntry(timestamp = midnightMs, state = "STUDYING", id = "t1"),
            TimelineEntry(timestamp = midnightMs + 600_000L, state = "IDLE", id = "t1_end")
        )
        TimelineLogger.importRaw(ctx, timelineToJsonString(entries))

        val prefs = ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("timerState", "IDLE")
            .putLong("${yesterdayStr}_focus_total", 1800L)
            .putLong("${todayStr}_focus_total", 600L)
            .commit()

        // Admin verifies +15m (900s) bonus specifically for yesterday
        LeaderboardManager.setAdminLeaderboardBonus(ctx, yesterdayStr, 900L)

        // Yesterday's Leaderboard includes the 900s admin bonus (1800 + 900 = 2700s)
        assertEquals(2700L, LeaderboardManager.getRealTimerFocusSecondsForDate(ctx, yesterdayStr))
        // Raw real timer seconds excludes admin bonus
        assertEquals(1800L, LeaderboardManager.getRawRealTimerFocusSecondsForDate(ctx, yesterdayStr))

        // Today's Leaderboard & Today's Insights must remain strictly 600s (no bonus leak across rollover)
        assertEquals(600L, LeaderboardManager.getRealTimerFocusSecondsForDate(ctx, todayStr))
        assertEquals(600L, FocusTimeProvider.getTodayFocusSeconds(ctx))

        val engine = StatsEngine(ctx)
        assertEquals(1800L, engine.dayBlocks(yesterdayStr).first.sumOf { it.secs })
        assertEquals(600L, engine.dayBlocks(todayStr).first.sumOf { it.secs })
    }

    @Test
    fun manualPrefAdjustmentWithoutTimelineEntry_doesNotLeakAcrossRollover() {
        val yestBaseMs = midnightMs - 3_600_000L * 3
        val entries = listOf(
            TimelineEntry(timestamp = yestBaseMs, state = "STUDYING", id = "y_real"),
            TimelineEntry(timestamp = yestBaseMs + 1_200_000L, state = "IDLE", id = "y_real_end"),
            TimelineEntry(timestamp = midnightMs, state = "STUDYING", id = "t_real"),
            TimelineEntry(timestamp = midnightMs + 420_000L, state = "IDLE", id = "t_real_end")
        )
        TimelineLogger.importRaw(ctx, timelineToJsonString(entries))

        val prefs = ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putString("timerState", "IDLE")
            .putLong("${yesterdayStr}_focus_manual", 600L) // +10m manual adjustment on yesterday
            .putLong("${yesterdayStr}_focus_total", 1200L + 600L)
            .putLong("${todayStr}_focus_total", 420L)
            .commit()

        val engine = StatsEngine(ctx)
        assertEquals(1800L, engine.dayBlocks(yesterdayStr).first.sumOf { it.secs })
        assertEquals(420L, engine.dayBlocks(todayStr).first.sumOf { it.secs })

        // Leaderboard keeps yesterday at 1200s (excluding manual) and today at 420s
        assertEquals(1200L, LeaderboardManager.getRealTimerFocusSecondsForDate(ctx, yesterdayStr))
        assertEquals(420L, LeaderboardManager.getRealTimerFocusSecondsForDate(ctx, todayStr))
    }

    @Test
    fun authManagerGetUserId_neverFallsBackToEmail() {
        AuthManager.saveUserSession(ctx, email = "dup@example.com", name = "Dup User", token = "tok", userId = null)
        assertEquals(null, AuthManager.getUserId(ctx))

        AuthManager.saveUserSession(ctx, email = "dup@example.com", name = "Dup User", token = "tok", userId = "uuid-123")
        assertEquals("uuid-123", AuthManager.getUserId(ctx))
    }

    @Test
    fun reconcileRemoteAdminBonus_allowsAbove16HoursAndCapsAt24Hours() {
        // 18 hours (64,800s) is preserved without a 16h cap
        LeaderboardManager.reconcileRemoteAdminBonus(
            ctx,
            todayStr,
            remoteTotalSecs = 64_800
        )
        assertEquals(64_800L, LeaderboardManager.getRealTimerFocusSecondsForDate(ctx, todayStr))

        // Above 24 hours (90,000s) is clamped to 86,400s (24h physical day limit)
        LeaderboardManager.reconcileRemoteAdminBonus(
            ctx,
            todayStr,
            remoteTotalSecs = 90_000
        )
        assertEquals(86_400L, LeaderboardManager.getRealTimerFocusSecondsForDate(ctx, todayStr))
    }

    @Test
    fun staleUnclosedStudyingGapOver4Hours_doesNotCreditPhantom4Hours() {
        val startMs = midnightMs + 3_600_000L // 1 AM
        val tenHoursLaterMs = startMs + 10L * 3_600_000L // 11 AM (stale unclosed crash)
        val entries = listOf(
            TimelineEntry(timestamp = startMs, state = "STUDYING", id = "crashed"),
            TimelineEntry(timestamp = tenHoursLaterMs, state = "STUDYING", id = "resumed"),
            TimelineEntry(timestamp = tenHoursLaterMs + 1_800_000L, state = "IDLE", id = "ended") // 30m real session
        )
        val parsed = parseDayBlocks(entries)
        assertEquals(1800L, parsed.sessions.sumOf { it.secs })
    }
}
