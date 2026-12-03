package com.madeby.JAI

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * End-to-end flow test covering:
 *   timer (with 5 subject switches) -> break -> pause -> cloud backup/restore in the middle -> timer -> pause -> final save
 *
 * Verifies that Timer state, Insight (FocusTimeProvider + parseDayBlocks + per-subject totals),
 * and Leaderboard (FocusTimeProvider.computeVerifiedFocusSeconds) stay 100% consistent at every step.
 */
class TimerInsightLeaderboardFlowTest {

    @Test
    fun `timer break pause mid-cloud-backup timer pause save with 5 subject switches keeps all totals in sync`() {
        val dayStartMs = 1_700_000_000_000L
        var clockMs = dayStartMs + 3_600_000L // +1h into the day
        var idSeq = 1
        fun nextId() = "evt-${idSeq++}"

        val timeline = mutableListOf<TimelineEntry>()
        var committedTodaySecs = 0L
        var accumulatedStudySecs = 0L
        var currentBreakSecs = 0L
        var timerState = "IDLE"

        fun insightFocusSeconds(): Long =
            FocusTimeProvider.computeTodayFocusSeconds(committedTodaySecs, timerState, accumulatedStudySecs)

        fun leaderboardFocusSeconds(nowMs: Long): Long {
            val parsed = parseDayBlocks(timeline)
            val closedRealSecs = parsed.sessions
                .filter { !it.manual && it.startMs >= dayStartMs }
                .sumOf { it.secs }
            return FocusTimeProvider.computeVerifiedFocusSeconds(
                realSessionSumSecs = closedRealSecs,
                isToday = true,
                timerState = timerState,
                openFocusStartMs = parsed.openFocusStart,
                openFocusManual = parsed.openFocusManual,
                dayStartMs = dayStartMs,
                nowMs = nowMs
            )
        }

        // 1. Some timer with first 3 subject switches:
        //    Subject 1: Math (300s) -> Subject 2: Physics (300s) -> Subject 3: Chemistry (300s) = 900s
        timerState = "STUDYING"
        timeline.add(TimelineEntry(clockMs, "STUDYING", id = nextId(), subId = "math", subName = "Math", subColor = "#3B82F6"))
        clockMs += 300_000L
        accumulatedStudySecs += 300L

        timeline.add(TimelineEntry(clockMs, "STUDYING", id = nextId(), subId = "phys", subName = "Physics", subColor = "#8B5CF6"))
        clockMs += 300_000L
        accumulatedStudySecs += 300L

        timeline.add(TimelineEntry(clockMs, "STUDYING", id = nextId(), subId = "chem", subName = "Chemistry", subColor = "#10B981"))
        clockMs += 300_000L
        accumulatedStudySecs += 300L

        assertEquals(900L, insightFocusSeconds())
        assertEquals(900L, leaderboardFocusSeconds(clockMs))

        // 2. Break: 5 minutes (300s)
        timerState = "BREAK"
        timeline.add(TimelineEntry(clockMs, "BREAK", id = nextId()))
        clockMs += 300_000L
        currentBreakSecs += 300L

        val afterBreakParsed = parseDayBlocks(timeline)
        assertEquals(3, afterBreakParsed.sessions.size)
        assertEquals(900L, afterBreakParsed.sessions.sumOf { it.secs })
        assertNull(afterBreakParsed.openFocusStart)
        assertEquals(900L, insightFocusSeconds())
        assertEquals(900L, leaderboardFocusSeconds(clockMs))

        // 3. Pause: 2 minutes (120s) — TimerService records IDLE on pause
        timerState = "PAUSED"
        timeline.add(TimelineEntry(clockMs, "IDLE", id = nextId()))
        clockMs += 120_000L

        assertEquals(900L, insightFocusSeconds())
        assertEquals(900L, leaderboardFocusSeconds(clockMs))

        // 4. Cloud backup & restore/merge in the middle of the session
        val backedUpJson = timelineToJsonString(timeline)
        val restoredFromCloud = parseTimelineJson(backedUpJson)
        val mergedMidSession = TimelineLogger.mergeAndDeduplicate(timeline, restoredFromCloud)
        timeline.clear()
        timeline.addAll(mergedMidSession)

        val afterBackupParsed = parseDayBlocks(timeline)
        assertEquals(3, afterBackupParsed.sessions.size)
        assertEquals(900L, afterBackupParsed.sessions.sumOf { it.secs })
        assertEquals(300L, afterBackupParsed.breaks.sumOf { it.secs })
        assertEquals(900L, insightFocusSeconds())
        assertEquals(900L, leaderboardFocusSeconds(clockMs))

        // 5. Timer again with 2 more subject switches (5 subjects total):
        //    Subject 4: Biology (360s) -> Subject 5: English (240s) = 600s (total 1500s)
        timerState = "STUDYING"
        timeline.add(TimelineEntry(clockMs, "STUDYING", id = nextId(), subId = "bio", subName = "Biology", subColor = "#F59E0B"))
        clockMs += 360_000L
        accumulatedStudySecs += 360L

        timeline.add(TimelineEntry(clockMs, "STUDYING", id = nextId(), subId = "eng", subName = "English", subColor = "#EC4899"))
        clockMs += 240_000L
        accumulatedStudySecs += 240L

        assertEquals(1500L, insightFocusSeconds())
        assertEquals(1500L, leaderboardFocusSeconds(clockMs))

        // 6. Pause again: 1 minute (60s)
        timerState = "PAUSED"
        timeline.add(TimelineEntry(clockMs, "IDLE", id = nextId()))
        clockMs += 60_000L

        assertEquals(1500L, insightFocusSeconds())
        assertEquals(1500L, leaderboardFocusSeconds(clockMs))

        // 7. Finally save (stop & finalize)
        committedTodaySecs += accumulatedStudySecs
        accumulatedStudySecs = 0L
        val savedBreakSecs = currentBreakSecs
        currentBreakSecs = 0L
        timerState = "IDLE"

        val finalParsed = parseDayBlocks(timeline)
        val perSubjectSecs = finalParsed.sessions.groupBy { it.subjectId }.mapValues { (_, blocks) -> blocks.sumOf { it.secs } }

        assertEquals(5, finalParsed.sessions.size)
        assertEquals(5, perSubjectSecs.size)
        assertEquals(300L, perSubjectSecs["math"])
        assertEquals(300L, perSubjectSecs["phys"])
        assertEquals(300L, perSubjectSecs["chem"])
        assertEquals(360L, perSubjectSecs["bio"])
        assertEquals(240L, perSubjectSecs["eng"])
        assertEquals(1500L, finalParsed.sessions.sumOf { it.secs })
        assertEquals(300L, finalParsed.breaks.sumOf { it.secs })
        assertEquals(300L, savedBreakSecs)
        assertEquals(1500L, insightFocusSeconds())
        assertEquals(1500L, leaderboardFocusSeconds(clockMs))
    }
}
