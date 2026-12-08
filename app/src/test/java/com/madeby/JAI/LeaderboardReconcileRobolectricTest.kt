package com.madeby.JAI

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LeaderboardReconcileRobolectricTest {

    @Test
    fun reconcileRemoteLeaderboardState_ignoresNonAdminSpikeAndClearsStaleBonus() {
        val context = RuntimeEnvironment.getApplication()
        val dateStr = "2026-12-05"
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        prefs.edit().clear().putLong("admin_leaderboard_bonus_secs_$dateStr", 60902L).commit()

        val result = LeaderboardManager.reconcileRemoteLeaderboardState(
            context = context,
            dateStr = dateStr,
            remote = LeaderboardManager.RemoteDailyTotal(totalSeconds = 86400, isAdminAdjusted = false),
            localVerifiedSecs = 28174
        )

        assertEquals(0, result)
        assertEquals(0L, prefs.getLong("admin_leaderboard_bonus_secs_$dateStr", 0L))
    }

    @Test
    fun reconcileRemoteLeaderboardState_adoptsAdminAdjustedBonusOnlyWhenFlagIsTrue() {
        val context = RuntimeEnvironment.getApplication()
        val dateStr = "2026-12-05"
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val result = LeaderboardManager.reconcileRemoteLeaderboardState(
            context = context,
            dateStr = dateStr,
            remote = LeaderboardManager.RemoteDailyTotal(totalSeconds = 36000, isAdminAdjusted = true),
            localVerifiedSecs = 10000
        )

        assertEquals(36000, result)
        assertEquals(36000L, prefs.getLong("admin_leaderboard_bonus_secs_$dateStr", 0L))
    }
}
