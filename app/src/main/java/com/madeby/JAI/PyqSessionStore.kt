package com.madeby.JAI

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class PyqQuestionLap(
    val questionNumber: Int,
    val durationSecs: Long
)

data class PyqSessionRecord(
    val id: String,
    val title: String,
    val subjectId: String,
    val subjectName: String,
    val subjectColorHex: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val dateStr: String,
    val totalDurationSecs: Long,
    val laps: List<PyqQuestionLap>,
    val correctCount: Int = -1,
    val incorrectCount: Int = 0,
    val skippedCount: Int = 0,
    val examId: String = "",
    val chapterFile: String = "",
    val wrongQuestionIds: List<String> = emptyList()
) {
    val questionCount: Int get() = laps.size

    val hasScoreData: Boolean get() = correctCount >= 0

    val attemptedCount: Int get() = (correctCount.coerceAtLeast(0)) + incorrectCount.coerceAtLeast(0)

    val accuracyPercent: Int
        get() = if (attemptedCount > 0) ((correctCount * 100.0) / attemptedCount).toInt() else 0

    val avgSecsPerQuestion: Long
        get() = if (laps.isEmpty()) 0L else (laps.sumOf { it.durationSecs } / laps.size)

    val fastestLap: PyqQuestionLap?
        get() = laps.minByOrNull { it.durationSecs }

    val slowestLap: PyqQuestionLap?
        get() = laps.maxByOrNull { it.durationSecs }
}

data class PyqOverviewStats(
    val sessionCount: Int,
    val totalQuestions: Int,
    val totalDurationSecs: Long,
    val overallAvgSecs: Long,
    val bestSessionAvgSecs: Long
)

/**
 * Local persistence and analytics for Question Practice (PYQ) timer sessions.
 */
object PyqSessionStore {
    private const val PREFS_NAME = "StudyTimerPrefs"
    internal const val KEY_SESSIONS_JSON = "pyq_sessions_json"
    private const val MAX_STORED_SESSIONS = 500

    private val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun loadSessions(context: Context): List<PyqSessionRecord> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SESSIONS_JSON, "[]") ?: "[]"
        return parseSessions(raw).sortedByDescending { it.endedAtMs }
    }

    fun saveSession(context: Context, record: PyqSessionRecord) {
        val existing = loadSessions(context).toMutableList()
        existing.removeAll { it.id == record.id }
        existing.add(0, record)
        val trimmed = if (existing.size > MAX_STORED_SESSIONS) {
            existing.take(MAX_STORED_SESSIONS)
        } else {
            existing
        }
        persistSessions(context, trimmed)
    }

    fun renameSession(context: Context, sessionId: String, newTitle: String): PyqSessionRecord? {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return null
        val list = loadSessions(context).toMutableList()
        val idx = list.indexOfFirst { it.id == sessionId }
        if (idx < 0) return null
        val updated = list[idx].copy(title = clean)
        list[idx] = updated
        persistSessions(context, list)
        return updated
    }

    fun deleteSession(context: Context, sessionId: String) {
        val list = loadSessions(context).filterNot { it.id == sessionId }
        persistSessions(context, list)
    }

    fun computeOverviewStats(sessions: List<PyqSessionRecord>): PyqOverviewStats {
        if (sessions.isEmpty()) {
            return PyqOverviewStats(0, 0, 0L, 0L, 0L)
        }
        val totalQ = sessions.sumOf { it.questionCount }
        val totalLapSecs = sessions.sumOf { s -> s.laps.sumOf { it.durationSecs } }
        val totalDur = sessions.sumOf { it.totalDurationSecs }
        val overallAvg = if (totalQ > 0) totalLapSecs / totalQ else 0L
        val bestAvg = sessions
            .filter { it.questionCount > 0 }
            .minOfOrNull { it.avgSecsPerQuestion } ?: 0L
        return PyqOverviewStats(
            sessionCount = sessions.size,
            totalQuestions = totalQ,
            totalDurationSecs = totalDur,
            overallAvgSecs = overallAvg,
            bestSessionAvgSecs = bestAvg
        )
    }

    fun createSessionRecord(
        subjectId: String,
        subjectName: String,
        subjectColorHex: String,
        startedAtMs: Long,
        endedAtMs: Long,
        totalDurationSecs: Long,
        laps: List<PyqQuestionLap>,
        customTitle: String? = null,
        correctCount: Int = -1,
        incorrectCount: Int = 0,
        skippedCount: Int = 0,
        examId: String = "",
        chapterFile: String = "",
        wrongQuestionIds: List<String> = emptyList()
    ): PyqSessionRecord {
        val safeStart = if (startedAtMs > 0L) startedAtMs else endedAtMs - (totalDurationSecs * 1000L)
        val dateStr = dateFmt.format(Date(endedAtMs))
        val cleanSubject = subjectName.ifBlank { "General" }
        val title = customTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "PYQ • $cleanSubject"
        return PyqSessionRecord(
            id = UUID.randomUUID().toString(),
            title = title,
            subjectId = subjectId,
            subjectName = cleanSubject,
            subjectColorHex = subjectColorHex.ifBlank { "#3B82F6" },
            startedAtMs = safeStart,
            endedAtMs = endedAtMs,
            dateStr = dateStr,
            totalDurationSecs = totalDurationSecs.coerceAtLeast(laps.sumOf { it.durationSecs }),
            laps = laps,
            correctCount = correctCount,
            incorrectCount = incorrectCount,
            skippedCount = skippedCount,
            examId = examId,
            chapterFile = chapterFile,
            wrongQuestionIds = wrongQuestionIds
        )
    }

    fun formatClock(totalSecs: Long): String {
        val s = totalSecs.coerceAtLeast(0L)
        val hrs = s / 3600L
        val mins = (s % 3600L) / 60L
        val secs = s % 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatCompact(totalSecs: Long): String {
        val s = totalSecs.coerceAtLeast(0L)
        val hrs = s / 3600L
        val mins = (s % 3600L) / 60L
        val secs = s % 60L
        return when {
            hrs > 0L -> String.format(Locale.US, "%dh %02dm", hrs, mins)
            mins > 0L -> String.format(Locale.US, "%dm %02ds", mins, secs)
            else -> "${secs}s"
        }
    }

    internal fun parseSessions(raw: String): List<PyqSessionRecord> {
        val out = mutableListOf<PyqSessionRecord>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val lapsArr = obj.optJSONArray("laps") ?: JSONArray()
                val laps = mutableListOf<PyqQuestionLap>()
                for (j in 0 until lapsArr.length()) {
                    val lObj = lapsArr.optJSONObject(j) ?: continue
                    laps.add(
                        PyqQuestionLap(
                            questionNumber = lObj.optInt("q", j + 1),
                            durationSecs = lObj.optLong("secs", 0L).coerceAtLeast(0L)
                        )
                    )
                }
                val wrongIdsArr = obj.optJSONArray("wrongQuestionIds")
                val wrongIds = mutableListOf<String>()
                if (wrongIdsArr != null) {
                    for (k in 0 until wrongIdsArr.length()) {
                        val qid = wrongIdsArr.optString(k, "").trim()
                        if (qid.isNotEmpty()) wrongIds.add(qid)
                    }
                }
                out.add(
                    PyqSessionRecord(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        title = obj.optString("title", "PYQ Practice"),
                        subjectId = obj.optString("subjectId", ""),
                        subjectName = obj.optString("subjectName", "General"),
                        subjectColorHex = obj.optString("subjectColorHex", "#3B82F6"),
                        startedAtMs = obj.optLong("startedAtMs", 0L),
                        endedAtMs = obj.optLong("endedAtMs", 0L),
                        dateStr = obj.optString("dateStr", ""),
                        totalDurationSecs = obj.optLong("totalDurationSecs", 0L).coerceAtLeast(0L),
                        laps = laps,
                        correctCount = obj.optInt("correctCount", -1),
                        incorrectCount = obj.optInt("incorrectCount", 0),
                        skippedCount = obj.optInt("skippedCount", 0),
                        examId = obj.optString("examId", ""),
                        chapterFile = obj.optString("chapterFile", ""),
                        wrongQuestionIds = wrongIds
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    internal fun serializeSessions(sessions: List<PyqSessionRecord>): String {
        val arr = JSONArray()
        for (s in sessions) {
            val lapsArr = JSONArray()
            for (lap in s.laps) {
                lapsArr.put(JSONObject().apply {
                    put("q", lap.questionNumber)
                    put("secs", lap.durationSecs)
                })
            }
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("title", s.title)
                put("subjectId", s.subjectId)
                put("subjectName", s.subjectName)
                put("subjectColorHex", s.subjectColorHex)
                put("startedAtMs", s.startedAtMs)
                put("endedAtMs", s.endedAtMs)
                put("dateStr", s.dateStr)
                put("totalDurationSecs", s.totalDurationSecs)
                put("laps", lapsArr)
                if (s.correctCount >= 0) {
                    put("correctCount", s.correctCount)
                    put("incorrectCount", s.incorrectCount)
                    put("skippedCount", s.skippedCount)
                }
                if (s.examId.isNotEmpty()) put("examId", s.examId)
                if (s.chapterFile.isNotEmpty()) put("chapterFile", s.chapterFile)
                if (s.wrongQuestionIds.isNotEmpty()) {
                    put("wrongQuestionIds", JSONArray(s.wrongQuestionIds))
                }
            })
        }
        return arr.toString()
    }

    private fun persistSessions(context: Context, sessions: List<PyqSessionRecord>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_SESSIONS_JSON, serializeSessions(sessions)).apply()
    }
}
