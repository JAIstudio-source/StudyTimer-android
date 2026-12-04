package com.madeby.JAI

import org.junit.Assert.assertEquals
import org.junit.Test

class MidnightRolloverCalculatorTest {

    @Test
    fun computeRollover_studyingAcrossMidnight_splitsPreAndPostMidnight() {
        val midnightSecs = 1_700_006_400L
        val lastTimestamp = midnightSecs - 45L
        val nowSecs = midnightSecs + 30L

        val res = MidnightRolloverCalculator.computeRollover(
            timerState = TimerState.STUDYING,
            accumulatedStudy = 1200L,
            currentBreakSeconds = 300L,
            lastTimestamp = lastTimestamp,
            lastLeaderboardSyncStudySecs = 1000L,
            nowSecs = nowSecs,
            midnightSecs = midnightSecs,
            maxAcceptableGapSecs = 14_400L
        )

        assertEquals(45L, res.preMidnightGap)
        assertEquals(30L, res.postMidnightGap)
        assertEquals(75L, res.rolloverGap)
        assertEquals(1245L, res.studyForPrevDay)
        assertEquals(300L, res.breakForPrevDay)
        assertEquals(245, res.leaderboardChunk)
        assertEquals(30L, res.newAccumulatedStudy)
        assertEquals(0L, res.newBreakSeconds)
    }

    @Test
    fun computeRollover_breakAcrossMidnight_attributesGapToBreak() {
        val midnightSecs = 1_700_006_400L
        val res = MidnightRolloverCalculator.computeRollover(
            timerState = TimerState.BREAK,
            accumulatedStudy = 600L,
            currentBreakSeconds = 120L,
            lastTimestamp = midnightSecs - 20L,
            lastLeaderboardSyncStudySecs = 600L,
            nowSecs = midnightSecs + 15L,
            midnightSecs = midnightSecs,
            maxAcceptableGapSecs = 14_400L
        )

        assertEquals(600L, res.studyForPrevDay)
        assertEquals(140L, res.breakForPrevDay)
        assertEquals(0, res.leaderboardChunk)
        assertEquals(0L, res.newAccumulatedStudy)
        assertEquals(15L, res.newBreakSeconds)
    }

    @Test
    fun computeRollover_pausedAcrossMidnight_doesNotAddGap() {
        val midnightSecs = 1_700_006_400L
        val res = MidnightRolloverCalculator.computeRollover(
            timerState = TimerState.PAUSED,
            accumulatedStudy = 900L,
            currentBreakSeconds = 180L,
            lastTimestamp = midnightSecs - 600L,
            lastLeaderboardSyncStudySecs = 500L,
            nowSecs = midnightSecs + 600L,
            midnightSecs = midnightSecs,
            maxAcceptableGapSecs = 14_400L
        )

        assertEquals(900L, res.studyForPrevDay)
        assertEquals(180L, res.breakForPrevDay)
        assertEquals(400, res.leaderboardChunk)
        assertEquals(0L, res.newAccumulatedStudy)
        assertEquals(0L, res.newBreakSeconds)
    }

    @Test
    fun computeRollover_clampsExcessiveGaps() {
        val midnightSecs = 1_700_006_400L
        val res = MidnightRolloverCalculator.computeRollover(
            timerState = TimerState.STUDYING,
            accumulatedStudy = 100L,
            currentBreakSeconds = 0L,
            lastTimestamp = midnightSecs - 50_000L,
            lastLeaderboardSyncStudySecs = 0L,
            nowSecs = midnightSecs + 50_000L,
            midnightSecs = midnightSecs,
            maxAcceptableGapSecs = 3600L
        )

        assertEquals(3600L, res.preMidnightGap)
        assertEquals(3600L, res.postMidnightGap)
        assertEquals(7200L, res.rolloverGap)
        assertEquals(3700L, res.studyForPrevDay)
        assertEquals(3600, res.leaderboardChunk)
        assertEquals(3600L, res.newAccumulatedStudy)
    }
}
