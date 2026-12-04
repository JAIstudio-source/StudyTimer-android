package com.madeby.JAI

/**
 * Pure-Kotlin midnight rollover math extracted from [TimerService] for unit testing.
 */
internal object MidnightRolloverCalculator {

    data class RolloverResult(
        val preMidnightGap: Long,
        val postMidnightGap: Long,
        val rolloverGap: Long,
        val studyForPrevDay: Long,
        val breakForPrevDay: Long,
        val leaderboardChunk: Int,
        val newAccumulatedStudy: Long,
        val newBreakSeconds: Long
    )

    fun computeRollover(
        timerState: TimerState,
        accumulatedStudy: Long,
        currentBreakSeconds: Long,
        lastTimestamp: Long,
        lastLeaderboardSyncStudySecs: Long,
        nowSecs: Long,
        midnightSecs: Long,
        maxAcceptableGapSecs: Long
    ): RolloverResult {
        val preMidnightGap = if (lastTimestamp > 0L && lastTimestamp < midnightSecs) {
            (midnightSecs - lastTimestamp).coerceIn(0L, maxAcceptableGapSecs)
        } else {
            0L
        }

        val studyForPrevDay = if (timerState == TimerState.STUDYING) {
            accumulatedStudy + preMidnightGap
        } else {
            accumulatedStudy
        }
        val breakForPrevDay = if (timerState == TimerState.BREAK) {
            currentBreakSeconds + preMidnightGap
        } else {
            currentBreakSeconds
        }

        val leaderboardChunk = if (studyForPrevDay > lastLeaderboardSyncStudySecs) {
            (studyForPrevDay - lastLeaderboardSyncStudySecs).toInt().coerceIn(0, maxAcceptableGapSecs.toInt())
        } else {
            0
        }

        val postMidnightGap = if (nowSecs > midnightSecs) {
            (nowSecs - midnightSecs).coerceIn(0L, maxAcceptableGapSecs)
        } else {
            0L
        }
        val rolloverGap = preMidnightGap + postMidnightGap

        return RolloverResult(
            preMidnightGap = preMidnightGap,
            postMidnightGap = postMidnightGap,
            rolloverGap = rolloverGap,
            studyForPrevDay = studyForPrevDay,
            breakForPrevDay = breakForPrevDay,
            leaderboardChunk = leaderboardChunk,
            newAccumulatedStudy = if (timerState == TimerState.STUDYING) postMidnightGap else 0L,
            newBreakSeconds = if (timerState == TimerState.BREAK) postMidnightGap else 0L
        )
    }
}
