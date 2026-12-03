package com.madeby.JAI

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class FocusTimeProviderTest {

    @Test
    fun `computeTodayFocusSeconds ignores accumulated when IDLE`() {
        assertEquals(1200L, FocusTimeProvider.computeTodayFocusSeconds(1200L, "IDLE", 300L))
    }

    @Test
    fun `computeTodayFocusSeconds adds accumulated when STUDYING or PAUSED`() {
        assertEquals(1500L, FocusTimeProvider.computeTodayFocusSeconds(1200L, "STUDYING", 300L))
        assertEquals(1500L, FocusTimeProvider.computeTodayFocusSeconds(1200L, "PAUSED", 300L))
    }

    @Test
    fun `computeTodayFocusSeconds clamps negative inputs`() {
        assertEquals(0L, FocusTimeProvider.computeTodayFocusSeconds(-50L, "STUDYING", -10L))
    }

    @Test
    fun `computePeriodDateKeys returns expected range for daily weekly monthly`() {
        // Wednesday, 2026-12-09 12:00:00
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 9, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis

        val daily = FocusTimeProvider.computePeriodDateKeys(LeaderboardPeriod.DAILY, nowMs)
        assertEquals(listOf("2026-12-09"), daily)

        val weekly = FocusTimeProvider.computePeriodDateKeys(LeaderboardPeriod.WEEKLY, nowMs)
        assertEquals(listOf("2026-12-07", "2026-12-08", "2026-12-09"), weekly)

        val monthly = FocusTimeProvider.computePeriodDateKeys(LeaderboardPeriod.MONTHLY, nowMs)
        assertEquals(9, monthly.size)
        assertEquals("2026-12-01", monthly.first())
        assertEquals("2026-12-09", monthly.last())
    }

    @Test
    fun `computeVerifiedFocusSeconds includes in-flight study capped at 4h and excludes manual`() {
        val dayStart = 1_000_000L
        val now = dayStart + 600_000L // +10m

        val active = FocusTimeProvider.computeVerifiedFocusSeconds(
            realSessionSumSecs = 1800L,
            isToday = true,
            timerState = "STUDYING",
            openFocusStartMs = dayStart + 300_000L, // 5m ago
            openFocusManual = false,
            dayStartMs = dayStart,
            nowMs = now
        )
        assertEquals(2100L, active)

        val manualOpen = FocusTimeProvider.computeVerifiedFocusSeconds(
            realSessionSumSecs = 1800L,
            isToday = true,
            timerState = "STUDYING",
            openFocusStartMs = dayStart + 300_000L,
            openFocusManual = true,
            dayStartMs = dayStart,
            nowMs = now
        )
        assertEquals(1800L, manualOpen)

        val capped = FocusTimeProvider.computeVerifiedFocusSeconds(
            realSessionSumSecs = 0L,
            isToday = true,
            timerState = "STUDYING",
            openFocusStartMs = dayStart,
            openFocusManual = false,
            dayStartMs = dayStart,
            nowMs = dayStart + 20_000_000L // > 4h
        )
        assertEquals(14400L, capped)
    }

    @Test
    fun `computeVerifiedFocusSeconds applies max bonus only when includeBonus is true`() {
        val withBonus = FocusTimeProvider.computeVerifiedFocusSeconds(
            realSessionSumSecs = 1000L,
            isToday = false,
            timerState = "IDLE",
            openFocusStartMs = null,
            openFocusManual = false,
            dayStartMs = 0L,
            nowMs = 1000L,
            adminBonusSecs = 200L,
            devBonusSecs = 500L,
            includeBonus = true
        )
        assertEquals(1500L, withBonus)

        val withoutBonus = FocusTimeProvider.computeVerifiedFocusSeconds(
            realSessionSumSecs = 1000L,
            isToday = false,
            timerState = "IDLE",
            openFocusStartMs = null,
            openFocusManual = false,
            dayStartMs = 0L,
            nowMs = 1000L,
            adminBonusSecs = 200L,
            devBonusSecs = 500L,
            includeBonus = false
        )
        assertEquals(1000L, withoutBonus)
    }
}
