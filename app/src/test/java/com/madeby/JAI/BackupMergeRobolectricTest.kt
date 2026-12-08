package com.madeby.JAI

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackupMergeRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        TimelineLogger.invalidate()
        TimelineLogger.importRaw(context, null)
        context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun mergeDataFromJsonObject_preservesLegacyV1ExportWithoutTimelineAndKeepsNewerLocalData() {
        // Seed newer local data (e.g. 2026-12-08)
        val localPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        localPrefs.edit()
            .putLong("2026-12-08_focus_total", 3600L)
            .putString("timerState", "IDLE")
            .commit()
        val cal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 8, 9, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        TimelineLogger.recordRaw(context, "STUDYING", timestamp = cal.timeInMillis)
        TimelineLogger.recordRaw(context, "IDLE", timestamp = cal.timeInMillis + 3_600_000L)

        context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE).edit()
            .putString("custom_subjects_json", """[{"id":"sub_new","name":"Biology","colorHex":"#10B981"}]""")
            .commit()
        context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE).edit()
            .putString("exams_list_json", """[{"id":"ex_new","title":"Final Exam","targetTimestampMs":1800000000000}]""")
            .commit()

        // Legacy v1 export JSON: no schema_version, no focus_timeline for 2025-10-01, JSONArray top-level subjects & exams
        val oldExport = JSONObject().apply {
            put("2025-10-01_focus_total", 7200L)
            put("2025-10-01_break_total", 600L)
            put("custom_subjects_json", JSONArray().apply {
                put(JSONObject().put("id", "sub_old").put("name", "Physics").put("colorHex", "#3B82F6"))
            })
            put("exam_countdowns_json", JSONArray().apply {
                put(JSONObject().put("id", "ex_old").put("title", "Mock Test").put("targetTimestampMs", 1760000000000L))
            })
        }

        val ok = BackupManager(context).mergeDataFromJsonObject(oldExport, allowCloudSync = false)
        assertTrue(ok)

        assertEquals(7200L, localPrefs.getLong("2025-10-01_focus_total", 0L))
        assertEquals(600L, localPrefs.getLong("2025-10-01_break_total", 0L))
        assertEquals(3600L, localPrefs.getLong("2026-12-08_focus_total", 0L))

        val mergedSubjects = context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE)
            .getString("custom_subjects_json", "[]") ?: "[]"
        assertTrue(mergedSubjects.contains("sub_new"))
        assertTrue(mergedSubjects.contains("sub_old"))

        val mergedExams = context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE)
            .getString("exams_list_json", "[]") ?: "[]"
        assertTrue(mergedExams.contains("ex_new"))
        assertTrue(mergedExams.contains("ex_old"))
    }
}
