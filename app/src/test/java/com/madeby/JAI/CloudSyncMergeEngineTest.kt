package com.madeby.JAI

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSyncMergeEngineTest {

    @Test
    fun isConflictDetected_respectsSkewTolerance() {
        val local = 1_000_000L
        assertFalse(CloudSyncMergeEngine.isConflictDetected(local, local + 59_999L))
        assertFalse(CloudSyncMergeEngine.isConflictDetected(local, local + 60_000L))
        assertTrue(CloudSyncMergeEngine.isConflictDetected(local, local + 60_001L))
    }

    @Test
    fun pruneLargePrefsData_dropsOldSnapshotsAndKeepsProtectedKeys() {
        val prefs = JSONObject()
        prefs.put("auth_user_name", "JAI")
        prefs.put("__subject_tags_data__", "{\"a\":1}")
        prefs.put("daily_goal_minutes", 120)
        // Add 20 planner snapshots with large payloads
        for (i in 1..20) {
            val day = String.format("2026-11-%02d_planner_snapshot", i)
            prefs.put(day, "x".repeat(400))
        }
        prefs.put("timeline_logs", "y".repeat(500))

        CloudSyncMergeEngine.pruneLargePrefsData(prefs, maxAllowedLen = 3000)

        assertTrue(prefs.toString().length <= 3000)
        assertEquals("JAI", prefs.getString("auth_user_name"))
        assertEquals("{\"a\":1}", prefs.getString("__subject_tags_data__"))
        assertEquals(120, prefs.getInt("daily_goal_minutes"))
    }

    @Test
    fun pruneTimelineToMaxChars_keepsNewestEntries() {
        val arr = JSONArray()
        for (i in 1..10) {
            arr.put(JSONObject().put("t", i * 1000L).put("s", "STUDYING"))
        }
        val prunedStr = CloudSyncMergeEngine.pruneTimelineToMaxChars(arr, maxAllowedLen = 90)
        val prunedArr = JSONArray(prunedStr)
        assertTrue(prunedStr.length <= 90)
        assertTrue(prunedArr.length() >= 1)
        assertEquals(10_000L, prunedArr.getJSONObject(prunedArr.length() - 1).getLong("t"))
    }

    @Test
    fun mergeJsonArrayById_keepsLocalAndAppendsMissingCloudItems() {
        val local = JSONArray()
            .put(JSONObject().put("id", "g1").put("title", "Local Title"))
            .toString()
        val cloud = JSONArray()
            .put(JSONObject().put("id", "g1").put("title", "Cloud Overwrite Attempt"))
            .put(JSONObject().put("id", "g2").put("title", "New Cloud Goal"))
            .toString()

        val mergedStr = CloudSyncMergeEngine.mergeJsonArrayById(local, cloud)
        assertNotNull(mergedStr)
        val merged = JSONArray(mergedStr)
        assertEquals(2, merged.length())
        assertEquals("Local Title", merged.getJSONObject(0).getString("title"))
        assertEquals("g2", merged.getJSONObject(1).getString("id"))
    }

    @Test
    fun mergeJsonArrayById_handlesInvalidJsonGracefullyAndInvokesCallback() {
        var captured: Exception? = null
        val result = CloudSyncMergeEngine.mergeJsonArrayById("[invalid", "[{\"id\":\"1\"}]") { e ->
            captured = e
        }
        assertNull(result)
        assertNotNull(captured)
    }

    @Test
    fun mergeNestedMaxLongMaps_takesMaxPerEntry() {
        val local = JSONObject()
            .put("2026-12-01", JSONObject().put("g1", 300L).put("g2", 100L))
            .toString()
        val cloud = JSONObject()
            .put("2026-12-01", JSONObject().put("g1", 120L).put("g2", 500L))
            .put("2026-12-02", JSONObject().put("g3", 450L))
            .toString()

        val merged = JSONObject(CloudSyncMergeEngine.mergeNestedMaxLongMaps(local, cloud)!!)
        assertEquals(300L, merged.getJSONObject("2026-12-01").getLong("g1"))
        assertEquals(500L, merged.getJSONObject("2026-12-01").getLong("g2"))
        assertEquals(450L, merged.getJSONObject("2026-12-02").getLong("g3"))
    }

    @Test
    fun mergeMixedDurationMaps_mergesFlatAndNestedMax() {
        val local = JSONObject()
            .put("math", 600L)
            .put("2026-12-01", JSONObject().put("math", 200L))
            .toString()
        val cloud = JSONObject()
            .put("math", 400L)
            .put("physics", 900L)
            .put("2026-12-01", JSONObject().put("math", 350L).put("physics", 150L))
            .toString()

        val merged = JSONObject(CloudSyncMergeEngine.mergeMixedDurationMaps(local, cloud)!!)
        assertEquals(600L, merged.getLong("math"))
        assertEquals(900L, merged.getLong("physics"))
        assertEquals(350L, merged.getJSONObject("2026-12-01").getLong("math"))
        assertEquals(150L, merged.getJSONObject("2026-12-01").getLong("physics"))
    }

    @Test
    fun mergeSubjectSubtopics_deduplicatesAndPreservesOrder() {
        val local = JSONObject().put("math", JSONArray().put("Algebra").put("Calculus")).toString()
        val cloud = JSONObject().put("math", JSONArray().put("Calculus").put("Geometry")).toString()

        val merged = JSONObject(CloudSyncMergeEngine.mergeSubjectSubtopics(local, cloud)!!)
        val arr = merged.getJSONArray("math")
        assertEquals(3, arr.length())
        assertEquals("Algebra", arr.getString(0))
        assertEquals("Calculus", arr.getString(1))
        assertEquals("Geometry", arr.getString(2))
    }

    @Test
    fun parseHiddenSubjects_supportsJsonArrayAndCommaString() {
        val fromArray = CloudSyncMergeEngine.parseHiddenSubjects(JSONArray().put("s1").put("s2"))
        assertEquals(setOf("s1", "s2"), fromArray)

        val fromJsonStr = CloudSyncMergeEngine.parseHiddenSubjects("[\"s1\", \"s3\"]")
        assertEquals(setOf("s1", "s3"), fromJsonStr)

        val fromLegacyStr = CloudSyncMergeEngine.parseHiddenSubjects("[s1, s4]")
        assertEquals(setOf("s1", "s4"), fromLegacyStr)
    }

    @Test
    fun parseServerErrorMessage_formatsRlsAndStructuredErrors() {
        val rlsMsg = CloudSyncMergeEngine.parseServerErrorMessage(
            responseBody = """{"message":"new row violates row-level security policy"}""",
            httpCode = 401,
            usedAnonKey = true
        )
        assertTrue(rlsMsg.contains("session expired", ignoreCase = true))

        val detailMsg = CloudSyncMergeEngine.parseServerErrorMessage(
            responseBody = """{"message":"Payload invalid","details":"Too large","hint":""}""",
            httpCode = 400,
            usedAnonKey = false
        )
        assertEquals("Cloud sync failed: Payload invalid - Too large (Server HTTP 400)", detailMsg)
    }

    @Test
    fun pruneLargePrefsData_preservesGoalAndHistoryKeys() {
        val prefs = JSONObject()
        prefs.put("session_goals_json", "[{\"id\":\"g1\",\"title\":\"Goal\"}]")
        prefs.put("daily_goal_history_json", "[{\"date\":\"2026-12-03\",\"secs\":3600}]")
        prefs.put("daily_goal_durations_json", "{\"2026-12-03\":{\"g1\":1800}}")
        prefs.put("daily_goal_secs", 7200L)
        prefs.put("huge_unprotected_key", "Z".repeat(30_000))

        CloudSyncMergeEngine.pruneLargePrefsData(prefs, maxAllowedLen = 24_000)

        assertTrue(prefs.has("session_goals_json"))
        assertTrue(prefs.has("daily_goal_history_json"))
        assertTrue(prefs.has("daily_goal_durations_json"))
        assertTrue(prefs.has("daily_goal_secs"))
        assertFalse(prefs.has("huge_unprotected_key"))
    }

    @Test
    fun leaderboardLivePresenceFresh_guardsStaleTimestamps() {
        val nowMs = 1_700_000_900_000L // 2023-11-14T22:28:20Z
        val freshIso = "2023-11-14T22:20:00.000Z" // 8m20s ago
        val staleIso = "2023-11-14T22:00:00.000Z" // 28m20s ago

        assertTrue(LeaderboardManager.isLivePresenceFresh(true, freshIso, nowMs = nowMs))
        assertFalse(LeaderboardManager.isLivePresenceFresh(true, staleIso, nowMs = nowMs))
        assertFalse(LeaderboardManager.isLivePresenceFresh(false, freshIso, nowMs = nowMs))
        assertTrue(LeaderboardManager.isLivePresenceFresh(true, "", nowMs = nowMs))
    }
}
