package com.madeby.JAI

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Reactive state manager for Planner goals.
 * Emits live updates whenever goals are added, deleted, edited, or checked,
 * so the UI immediately updates in real-time without requiring tab switches or app restarts.
 */
object PlannerStateManager {

    fun interface GoalChangeListener {
        fun onGoalsChanged()
    }

    private val listeners = CopyOnWriteArrayList<GoalChangeListener>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun addListener(listener: GoalChangeListener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener)
        }
    }

    fun removeListener(listener: GoalChangeListener) {
        listeners.remove(listener)
    }

    fun notifyGoalsChanged() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            for (listener in listeners) {
                try {
                    listener.onGoalsChanged()
                } catch (_: Exception) {}
            }
        } else {
            mainHandler.post {
                for (listener in listeners) {
                    try {
                        listener.onGoalsChanged()
                    } catch (_: Exception) {}
                }
            }
        }
    }

    /** Parses `session_goals_json` into deduplicated [SessionGoal] instances. */
    fun parseGoalsJson(jsonStr: String): List<SessionGoal> {
        return try {
            val array = JSONArray(jsonStr)
            val list = mutableListOf<SessionGoal>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val subId = if (obj.has("subjectId") && !obj.isNull("subjectId")) obj.optString("subjectId").takeIf { it.isNotEmpty() } else null
                val subTopic = if (obj.has("subTopic") && !obj.isNull("subTopic")) obj.optString("subTopic").takeIf { it.isNotEmpty() } else null
                val daysList = mutableListOf<Int>()
                val daysArr = obj.optJSONArray("scheduledDays")
                if (daysArr != null) {
                    for (d in 0 until daysArr.length()) {
                        daysList.add(daysArr.getInt(d))
                    }
                }
                list.add(
                    SessionGoal(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        title = obj.optString("title", ""),
                        note = obj.optString("note", ""),
                        targetMinutes = obj.optInt("targetMinutes", 0),
                        completed = obj.optBoolean("completed", false),
                        checkedAt = obj.optLong("checkedAt", 0L),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        subjectId = subId,
                        reminderEnabled = obj.optBoolean("reminderEnabled", false),
                        reminderHour = obj.optInt("reminderHour", 20),
                        reminderMinute = obj.optInt("reminderMinute", 0),
                        subTopic = subTopic,
                        scheduledDays = daysList
                    )
                )
            }
            list.distinctBy { it.id }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Serializes [goals] into the `session_goals_json` storage format. */
    fun serializeGoalsJson(goals: List<SessionGoal>): String {
        val array = JSONArray()
        for (goal in goals) {
            val obj = JSONObject().apply {
                put("id", goal.id)
                put("title", goal.title)
                put("note", goal.note)
                put("targetMinutes", goal.targetMinutes)
                put("completed", goal.completed)
                put("checkedAt", goal.checkedAt)
                put("createdAt", goal.createdAt)
                if (goal.subjectId != null) put("subjectId", goal.subjectId)
                put("reminderEnabled", goal.reminderEnabled)
                put("reminderHour", goal.reminderHour)
                put("reminderMinute", goal.reminderMinute)
                if (goal.subTopic != null) put("subTopic", goal.subTopic)
                if (goal.scheduledDays.isNotEmpty()) {
                    val daysArr = JSONArray()
                    goal.scheduledDays.forEach { daysArr.put(it) }
                    put("scheduledDays", daysArr)
                }
            }
            array.put(obj)
        }
        return array.toString()
    }
}
