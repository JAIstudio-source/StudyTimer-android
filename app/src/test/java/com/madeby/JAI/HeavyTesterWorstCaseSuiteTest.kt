package com.madeby.JAI

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Heavy-tester worst-case verification suite covering extreme payloads, corrupted JSON,
 * clock skew, multi-day offline rollovers, and high-volume timeline/cloud merge invariants.
 */
class HeavyTesterWorstCaseSuiteTest {

    @Test
    fun heavyCloudPrune_500SnapshotsAnd100KBPayload_neverDropsProtectedKeys() {
        val prefs = JSONObject()
        prefs.put("auth_user_name", "Heavy Tester")
        prefs.put("auth_profile_image_uri", "https://example.com/avatar.png")
        prefs.put("__subject_tags_data__", "{\"subjects\":[\"Math\",\"Physics\"]}")
        prefs.put("__exam_countdowns_data__", "[{\"id\":\"e1\",\"name\":\"Finals\"}]")
        prefs.put("selected_subject_id", "math_101")
        prefs.put("daily_goal_minutes", 360)
        prefs.put("daily_goal_secs", 21600L)
        prefs.put("session_goals_json", "[{\"id\":\"g1\",\"title\":\"Test\"}]")
        prefs.put("daily_goal_history_json", "[{\"date\":\"2026-12-03\",\"secs\":3600}]")
        prefs.put("daily_goal_durations_json", "{\"2026-12-03\":{\"g1\":1800}}")
        prefs.put("current_streak", 42)
        prefs.put("last_study_date", "2026-12-03")
        prefs.put("last_modified_timestamp", 1796342400000L)

        // Add 500 planner snapshots + large bloat keys (~120KB total)
        for (i in 1..500) {
            val year = 2025 + (i / 365)
            val month = ((i % 12) + 1)
            val day = ((i % 28) + 1)
            val key = String.format("%04d-%02d-%02d_planner_snapshot", year, month, day)
            prefs.put(key, "payload_${i}_" + "A".repeat(180))
        }
        prefs.put("timeline_logs", "T".repeat(15_000))
        prefs.put("dev_mock_rooms_json", "R".repeat(10_000))
        prefs.put("custom_large_non_protected_blob", "B".repeat(25_000))

        CloudSyncMergeEngine.pruneLargePrefsData(prefs, maxAllowedLen = 24_000)

        assertTrue(
            "Pruned prefs (${prefs.toString().length} chars) must stay under 24,000",
            prefs.toString().length <= 24_000
        )
        for (protectedKey in CloudSyncMergeEngine.PROTECTED_PREFS_KEYS) {
            assertTrue("Protected key missing after heavy prune: $protectedKey", prefs.has(protectedKey))
        }
    }

    @Test
    fun heavyTimelinePrune_5000Entries_keepsNewestValidJsonUnderLimit() {
        val arr = JSONArray()
        for (i in 1..5000) {
            arr.put(
                JSONObject()
                    .put("t", 1_700_000_000_000L + i * 60_000L)
                    .put("s", if (i % 3 == 0) "BREAK" else "STUDYING")
                    .put("subId", "sub_${i % 10}")
                    .put("subName", "Subject ${i % 10}")
            )
        }

        val prunedStr = CloudSyncMergeEngine.pruneTimelineToMaxChars(arr, maxAllowedLen = 20_000)
        assertTrue(prunedStr.length <= 20_000)

        val prunedArr = JSONArray(prunedStr)
        assertTrue(prunedArr.length() > 50)
        val lastEntry = prunedArr.getJSONObject(prunedArr.length() - 1)
        assertEquals(1_700_000_000_000L + 5000L * 60_000L, lastEntry.getLong("t"))

        // Verify strictly ascending timestamps preserved
        for (i in 1 until prunedArr.length()) {
            assertTrue(
                prunedArr.getJSONObject(i).getLong("t") > prunedArr.getJSONObject(i - 1).getLong("t")
            )
        }
    }

    @Test
    fun corruptedAndMalformedCloudPayloads_neverCrashAndReportErrorsCleanly() {
        val badPayloads = listOf("{broken", "[1,2,3", "", "null", "{\"a\": \"unterminated")

        for (bad in badPayloads) {
            if (bad.isNotBlank()) {
                var errorCount = 0
                val arrMerge = CloudSyncMergeEngine.mergeJsonArrayById("[{\"id\":\"1\"}]", bad) { errorCount++ }
                assertNull(arrMerge)
                assertTrue("Expected error callback for bad array JSON: $bad", errorCount > 0)

                val nestedMerge = CloudSyncMergeEngine.mergeNestedMaxLongMaps("{}", bad) { errorCount++ }
                assertNull(nestedMerge)

                val mixedMerge = CloudSyncMergeEngine.mergeMixedDurationMaps("{}", bad) { errorCount++ }
                assertNull(mixedMerge)

                val subtopicMerge = CloudSyncMergeEngine.mergeSubjectSubtopics("{}", bad) { errorCount++ }
                assertNull(subtopicMerge)

                val dailySubMerge = CloudSyncMergeEngine.mergeDailySubtopicDurations("{}", bad) { errorCount++ }
                assertNull(dailySubMerge)
            }
        }

        // Server error parser under non-JSON HTML 502 / 503 responses
        val htmlErr = CloudSyncMergeEngine.parseServerErrorMessage("<html><body>502 Bad Gateway</body></html>", 502, false)
        assertEquals("Cloud sync failed (Server HTTP 502)", htmlErr)

        val rlsErr = CloudSyncMergeEngine.parseServerErrorMessage("new row violates ROW-LEVEL SECURITY policy", 403, true)
        assertTrue(rlsErr.contains("session expired", ignoreCase = true))
    }

    @Test
    fun heavyUnicodeAndLegacyHiddenSubjectsParsing_handlesAllFormats() {
        val unicodeSet = CloudSyncMergeEngine.parseHiddenSubjects("[\"📐 Math\", \"🧪 Chemistry\", \"\", \"   \"]")
        assertEquals(setOf("📐 Math", "🧪 Chemistry"), unicodeSet)

        val legacyCsv = CloudSyncMergeEngine.parseHiddenSubjects("[\"sub_a\", \"sub_b\", sub_c]")
        assertEquals(setOf("sub_a", "sub_b", "sub_c"), legacyCsv)

        assertTrue(CloudSyncMergeEngine.parseHiddenSubjects(null).isEmpty())
        assertTrue(CloudSyncMergeEngine.parseHiddenSubjects(12345).isEmpty())
    }

    @Test
    fun clockSkewAndExtremeTimestamps_conflictAndRolloverRemainSafe() {
        // Clock skew: cloud timestamp equal to local + tolerance is NOT a conflict
        assertFalse(CloudSyncMergeEngine.isConflictDetected(Long.MAX_VALUE - 100_000L, Long.MAX_VALUE - 40_000L))
        assertFalse(CloudSyncMergeEngine.isConflictDetected(0L, 60_000L))
        assertTrue(CloudSyncMergeEngine.isConflictDetected(0L, 60_001L))

        // Backwards clock skew during midnight rollover: nowSecs < midnightSecs & lastTimestamp > midnightSecs
        val midnightSecs = 1_700_006_400L
        val skewed = MidnightRolloverCalculator.computeRollover(
            timerState = TimerState.STUDYING,
            accumulatedStudy = 500L,
            currentBreakSeconds = 100L,
            lastTimestamp = midnightSecs + 300L,
            lastLeaderboardSyncStudySecs = 9999L, // already synced more
            nowSecs = midnightSecs - 120L,
            midnightSecs = midnightSecs,
            maxAcceptableGapSecs = 14_400L
        )

        assertEquals(0L, skewed.preMidnightGap)
        assertEquals(0L, skewed.postMidnightGap)
        assertEquals(0L, skewed.rolloverGap)
        assertEquals(500L, skewed.studyForPrevDay)
        assertEquals(100L, skewed.breakForPrevDay)
        assertEquals(0, skewed.leaderboardChunk)
        assertEquals(0L, skewed.newAccumulatedStudy)
        assertEquals(0L, skewed.newBreakSeconds)
    }

    @Test
    fun multiDayOfflineRollover_30ConsecutiveDaysSimulation_conservesTimeInvariants() {
        var accumulatedStudy = 1800L
        var accumulatedBreak = 0L
        var midnightSecs = 1_700_006_400L
        val maxGap = 14_400L

        for (day in 1..30) {
            val preGap = (day * 17L).coerceAtMost(maxGap)
            val postGap = (day * 23L).coerceAtMost(maxGap)
            val state = if (day % 4 == 0) TimerState.BREAK else TimerState.STUDYING

            val res = MidnightRolloverCalculator.computeRollover(
                timerState = state,
                accumulatedStudy = accumulatedStudy,
                currentBreakSeconds = accumulatedBreak,
                lastTimestamp = midnightSecs - preGap,
                lastLeaderboardSyncStudySecs = 0L,
                nowSecs = midnightSecs + postGap,
                midnightSecs = midnightSecs,
                maxAcceptableGapSecs = maxGap
            )

            assertEquals(preGap, res.preMidnightGap)
            assertEquals(postGap, res.postMidnightGap)
            assertEquals(preGap + postGap, res.rolloverGap)

            if (state == TimerState.STUDYING) {
                assertEquals(accumulatedStudy + preGap, res.studyForPrevDay)
                assertEquals(postGap, res.newAccumulatedStudy)
                assertEquals(0L, res.newBreakSeconds)
            } else {
                assertEquals(accumulatedBreak + preGap, res.breakForPrevDay)
                assertEquals(0L, res.newAccumulatedStudy)
                assertEquals(postGap, res.newBreakSeconds)
            }

            // Advance into next day with some additional study/break
            accumulatedStudy = res.newAccumulatedStudy + 600L
            accumulatedBreak = res.newBreakSeconds + 120L
            midnightSecs += 86_400L
        }
    }

    @Test
    fun highVolumeTimelineMergeAndDeduplicate_2000EventsAcross14Days_deterministicAndSorted() {
        val local = mutableListOf<TimelineEntry>()
        val cloud = mutableListOf<TimelineEntry>()
        val base = 1_700_000_000_000L

        for (i in 0 until 1000) {
            val ts = base + i * 30_000L
            val state = when (i % 4) {
                0 -> "STUDYING"
                1 -> "PAUSED"
                2 -> "BREAK"
                else -> "IDLE"
            }
            local.add(TimelineEntry(timestamp = ts, state = state, id = "loc_$i", subId = "s${i % 3}"))
            // Overlap 50% with cloud + add 500 unique cloud entries
            if (i % 2 == 0) {
                cloud.add(TimelineEntry(timestamp = ts, state = state, id = "loc_$i", subId = "s${i % 3}"))
            } else {
                cloud.add(TimelineEntry(timestamp = ts + 15_000L, state = state, id = "cld_$i", subId = "s${i % 5}"))
            }
        }

        val merged = TimelineLogger.mergeAndDeduplicate(local, cloud)
        assertTrue(merged.size >= 1500)
        for (i in 1 until merged.size) {
            assertTrue("Timeline must remain sorted", merged[i].timestamp >= merged[i - 1].timestamp)
        }

        // Round-trip via JSON serialization & parsing
        val jsonStr = timelineToJsonString(merged)
        val reparsed = parseTimelineJson(jsonStr)
        assertEquals(merged.size, reparsed.size)
        assertNotNull(reparsed.firstOrNull())
    }
}
