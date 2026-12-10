package com.madeby.JAI

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Coordinates live per-question lap timing for PYQ_PRACTICE mode.
 * Derives current question elapsed time from TimerService's accumulated study seconds
 * so pause/resume, backgrounding, and process restarts stay completely drift-free.
 */
object PyqTimerCoordinator {
    const val MODE_PYQ = "PYQ_PRACTICE"

    private const val PREFS_NAME = "StudyTimerPrefs"
    private const val KEY_ACTIVE_LAPS = "pyq_active_laps_json"
    private const val KEY_QUESTION_NUM = "pyq_question_number"
    private const val KEY_QUESTION_START_SECS = "pyq_question_start_study_secs"
    private const val KEY_SESSION_START_MS = "pyq_session_start_ms"
    private const val KEY_TARGET_PACE_SECS = "pyq_target_pace_secs"

    private const val MIN_TRAILING_QUESTION_SECS = 3L

    fun isPyqMode(timerMode: String?): Boolean = timerMode == MODE_PYQ

    fun getTargetPaceSecs(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_TARGET_PACE_SECS, 0L).coerceAtLeast(0L)
    }

    fun setTargetPaceSecs(context: Context, secs: Long) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_TARGET_PACE_SECS, secs.coerceAtLeast(0L)).apply()
    }

    fun formatPaceShort(secs: Long): String {
        if (secs <= 0L) return "Off"
        val m = secs / 60L
        val s = secs % 60L
        return when {
            m == 0L -> "${s}s"
            s == 0L -> "${m}m"
            else -> "${m}m ${s}s"
        }
    }

    fun isPyqMode(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mode = prefs.getString("timer_mode", "COUNTDOWN") ?: "COUNTDOWN"
        return isPyqMode(mode)
    }

    fun ensureSessionInitialized(context: Context, currentAccumulatedStudySecs: Long) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getLong(KEY_SESSION_START_MS, 0L) == 0L) {
            prefs.edit()
                .putLong(KEY_SESSION_START_MS, System.currentTimeMillis())
                .putInt(KEY_QUESTION_NUM, 1)
                .putLong(KEY_QUESTION_START_SECS, currentAccumulatedStudySecs.coerceAtLeast(0L))
                .putString(KEY_ACTIVE_LAPS, "[]")
                .apply()
        }
    }

    fun getCurrentQuestionNumber(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_QUESTION_NUM, 1).coerceAtLeast(1)
    }

    fun getCurrentQuestionElapsedSecs(context: Context, totalAccumulatedStudySecs: Long): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val startSecs = prefs.getLong(KEY_QUESTION_START_SECS, 0L)
        return (totalAccumulatedStudySecs - startSecs).coerceAtLeast(0L)
    }

    fun getCompletedLaps(context: Context): List<PyqQuestionLap> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ACTIVE_LAPS, "[]") ?: "[]"
        val out = mutableListOf<PyqQuestionLap>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                out.add(
                    PyqQuestionLap(
                        questionNumber = obj.optInt("q", i + 1),
                        durationSecs = obj.optLong("secs", 0L).coerceAtLeast(0L)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun getLiveAverageSecs(context: Context): Long {
        val laps = getCompletedLaps(context)
        if (laps.isEmpty()) return 0L
        return laps.sumOf { it.durationSecs } / laps.size
    }

    /**
     * Records the current question's elapsed time as a completed lap and resets
     * the question sub-timer to 0 for the next question. Returns the new question number.
     */
    fun recordNextQuestion(context: Context, totalAccumulatedStudySecs: Long): Int {
        ensureSessionInitialized(context, 0L)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val currentQ = prefs.getInt(KEY_QUESTION_NUM, 1).coerceAtLeast(1)
        val startSecs = prefs.getLong(KEY_QUESTION_START_SECS, 0L)
        val lapDuration = (totalAccumulatedStudySecs - startSecs).coerceAtLeast(0L)

        val laps = getCompletedLaps(context).toMutableList()
        laps.add(PyqQuestionLap(questionNumber = currentQ, durationSecs = lapDuration))

        val nextQ = currentQ + 1
        prefs.edit()
            .putString(KEY_ACTIVE_LAPS, serializeActiveLaps(laps))
            .putInt(KEY_QUESTION_NUM, nextQ)
            .putLong(KEY_QUESTION_START_SECS, totalAccumulatedStudySecs.coerceAtLeast(0L))
            .apply()
        return nextQ
    }

    /**
     * Finalizes the active PYQ session on stop/finish, saves it to PyqSessionStore,
     * clears active state, and returns the saved record (or null if nothing meaningful was logged).
     */
    fun finalizeSession(
        context: Context,
        totalStudySecs: Long,
        subjectId: String,
        subjectName: String,
        subjectColorHex: String
    ): PyqSessionRecord? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val sessionStartMs = prefs.getLong(KEY_SESSION_START_MS, 0L)
        val currentQ = prefs.getInt(KEY_QUESTION_NUM, 1).coerceAtLeast(1)
        val startSecs = prefs.getLong(KEY_QUESTION_START_SECS, 0L)
        val laps = getCompletedLaps(context).toMutableList()

        val trailingSecs = (totalStudySecs - startSecs).coerceAtLeast(0L)
        if (trailingSecs >= MIN_TRAILING_QUESTION_SECS || (laps.isEmpty() && totalStudySecs > 0L)) {
            laps.add(PyqQuestionLap(questionNumber = currentQ, durationSecs = trailingSecs))
        }

        clearActiveState(context)

        if (laps.isEmpty()) return null

        val record = PyqSessionStore.createSessionRecord(
            subjectId = subjectId,
            subjectName = subjectName,
            subjectColorHex = subjectColorHex,
            startedAtMs = sessionStartMs,
            endedAtMs = System.currentTimeMillis(),
            totalDurationSecs = totalStudySecs,
            laps = laps
        )
        PyqSessionStore.saveSession(context, record)
        return record
    }

    fun clearActiveState(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_ACTIVE_LAPS)
            .remove(KEY_QUESTION_NUM)
            .remove(KEY_QUESTION_START_SECS)
            .remove(KEY_SESSION_START_MS)
            .apply()
    }

    private fun serializeActiveLaps(laps: List<PyqQuestionLap>): String {
        val arr = JSONArray()
        for (lap in laps) {
            arr.put(JSONObject().apply {
                put("q", lap.questionNumber)
                put("secs", lap.durationSecs)
            })
        }
        return arr.toString()
    }
}
