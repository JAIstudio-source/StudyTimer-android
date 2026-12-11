package com.madeby.JAI

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SubjectTag(
    val id: String,
    val name: String,
    val iconEmoji: String,
    val colorHex: String,
    val isCustom: Boolean = false,
    val subTopics: List<String> = emptyList(),
    val weeklyTargetHours: Float = 0f
)

object SubjectTagManager {

    private const val PREFS_NAME = "studytimer_subject_tags"
    private const val KEY_SELECTED_SUBJECT = "selected_subject_id"
    private const val KEY_CUSTOM_SUBJECTS_JSON = "custom_subjects_json"
    private const val KEY_HIDDEN_SUBJECTS = "hidden_subjects_set"
    private const val KEY_SUBJECT_DURATIONS = "subject_durations_json"
    private const val KEY_SUBJECTS_SEEDED_BY_ONBOARDING = "subjects_seeded_by_onboarding"
    private const val KEY_SUBJECT_SUBTOPICS_JSON = "subject_subtopics_json"
    private const val KEY_SUBJECT_WEEKLY_TARGETS_JSON = "subject_weekly_targets_json"

    val DEFAULT_SUBJECTS = listOf(
        SubjectTag("general", "General", "", "#6366F1"),
        SubjectTag("math", "Math", "", "#10B981"),
        SubjectTag("coding", "Coding", "", "#3B82F6"),
        SubjectTag("physics", "Physics", "", "#8B5CF6"),
        SubjectTag("history", "History", "", "#F59E0B"),
        SubjectTag("science", "Science", "", "#EC4899")
    )

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun getHiddenSubjects(prefs: SharedPreferences): Set<String> {
        return try {
            prefs.getStringSet(KEY_HIDDEN_SUBJECTS, emptySet()) ?: emptySet()
        } catch (_: ClassCastException) {
            // Fallback if stored as JSON String or string representation during login/sync
            val raw = prefs.getString(KEY_HIDDEN_SUBJECTS, null)
            if (!raw.isNullOrEmpty()) {
                val parsed = parseStringSetFromJson(raw)
                try {
                    prefs.edit().remove(KEY_HIDDEN_SUBJECTS).putStringSet(KEY_HIDDEN_SUBJECTS, parsed).apply()
                } catch (_: Exception) {}
                parsed
            } else {
                emptySet()
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    private fun parseStringSetFromJson(jsonString: String): Set<String> {
        val set = HashSet<String>()
        try {
            val trimmed = jsonString.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    set.add(arr.getString(i))
                }
            } else if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    set.add(keys.next())
                }
            } else {
                val cleaned = trimmed.removeSurrounding("[", "]")
                cleaned.split(",").map { it.trim().removeSurrounding("\"") }.filter { it.isNotEmpty() }.forEach { set.add(it) }
            }
        } catch (_: Exception) {}
        return set
    }

    private const val KEY_SUBJECT_OVERRIDES_JSON = "subject_overrides_json"

    fun getSubjectOverrides(context: Context): Map<String, JSONObject> {
        val map = HashMap<String, JSONObject>()
        val raw = getPrefs(context).getString(KEY_SUBJECT_OVERRIDES_JSON, "{}") ?: "{}"
        try {
            val json = JSONObject(raw)
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = json.getJSONObject(k)
            }
        } catch (_: Exception) {}
        return map
    }

    private fun saveSubjectOverride(context: Context, subjectId: String, name: String, emoji: String, colorHex: String) {
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_SUBJECT_OVERRIDES_JSON, "{}") ?: "{}"
        try {
            val json = JSONObject(raw)
            val obj = JSONObject().apply {
                put("name", name)
                put("iconEmoji", emoji)
                put("colorHex", colorHex)
            }
            json.put(subjectId, obj)
            prefs.edit().putString(KEY_SUBJECT_OVERRIDES_JSON, json.toString()).apply()
            invalidateCache()
        } catch (_: Exception) {}
    }

    @Volatile
    private var cachedSubjects: List<SubjectTag>? = null

    fun invalidateCache() {
        cachedSubjects = null
    }

    fun getAllSubjects(context: Context): List<SubjectTag> {
        cachedSubjects?.let { return it }
        synchronized(this) {
            cachedSubjects?.let { return it }
            val hiddenSet = getHiddenSubjects(getPrefs(context))
            val overrides = getSubjectOverrides(context)
            val list = ArrayList<SubjectTag>()

            for (d in DEFAULT_SUBJECTS) {
                if (!hiddenSet.contains(d.id)) {
                    val ov = overrides[d.id]
                    if (ov != null) {
                        list.add(
                            SubjectTag(
                                id = d.id,
                                name = ov.optString("name", d.name),
                                iconEmoji = ov.optString("iconEmoji", d.iconEmoji),
                                colorHex = ov.optString("colorHex", d.colorHex),
                                isCustom = false,
                                subTopics = getSubTopics(context, d.id),
                                weeklyTargetHours = getWeeklyTargetHours(context, d.id)
                            )
                        )
                    } else {
                        list.add(
                            d.copy(
                                subTopics = getSubTopics(context, d.id),
                                weeklyTargetHours = getWeeklyTargetHours(context, d.id)
                            )
                        )
                    }
                }
            }

            val customJson = getPrefs(context).getString(KEY_CUSTOM_SUBJECTS_JSON, "[]") ?: "[]"
            try {
                val arr = JSONArray(customJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.getString("id")
                    if (!hiddenSet.contains(id)) {
                        val ov = overrides[id]
                        list.add(
                            SubjectTag(
                                id = id,
                                name = ov?.optString("name") ?: obj.getString("name"),
                                iconEmoji = ov?.optString("iconEmoji") ?: obj.optString("iconEmoji", ""),
                                colorHex = ov?.optString("colorHex") ?: obj.optString("colorHex", "#6366F1"),
                                isCustom = true,
                                subTopics = getSubTopics(context, id),
                                weeklyTargetHours = getWeeklyTargetHours(context, id)
                            )
                        )
                    }
                }
            } catch (_: Exception) {}

            if (list.isEmpty()) {
                list.add(DEFAULT_SUBJECTS[0])
            }
            val distinctList = list.distinctBy { it.id }
            cachedSubjects = distinctList
            return distinctList
        }
    }

    fun getSubTopics(context: Context, subjectId: String): List<String> {
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_SUBJECT_SUBTOPICS_JSON, "{}") ?: "{}"
        return try {
            val json = JSONObject(raw)
            val arr = json.optJSONArray(subjectId) ?: return emptyList()
            val list = mutableListOf<String>()
            val seen = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "").trim()
                if (item.isNotEmpty() && seen.add(item.lowercase(Locale.ROOT))) {
                    list.add(item)
                }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addSubTopic(context: Context, subjectId: String, subTopic: String): Boolean {
        val clean = subTopic.trim()
        if (clean.isEmpty()) return false
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_SUBJECT_SUBTOPICS_JSON, "{}") ?: "{}"
        try {
            val json = JSONObject(raw)
            val arr = json.optJSONArray(subjectId) ?: JSONArray()
            for (i in 0 until arr.length()) {
                if (arr.optString(i).equals(clean, ignoreCase = true)) return false
            }
            arr.put(clean)
            json.put(subjectId, arr)
            prefs.edit().putString(KEY_SUBJECT_SUBTOPICS_JSON, json.toString()).apply()
            invalidateCache()
            return true
        } catch (_: Exception) {
            return false
        }
    }

    fun removeSubTopic(context: Context, subjectId: String, subTopic: String) {
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_SUBJECT_SUBTOPICS_JSON, "{}") ?: "{}"
        try {
            val json = JSONObject(raw)
            val arr = json.optJSONArray(subjectId) ?: return
            val newArr = JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.optString(i)
                if (!item.equals(subTopic, ignoreCase = true)) {
                    newArr.put(item)
                }
            }
            json.put(subjectId, newArr)
            prefs.edit().putString(KEY_SUBJECT_SUBTOPICS_JSON, json.toString()).apply()
            invalidateCache()
        } catch (_: Exception) {}
    }

    private const val KEY_SELECTED_SUBTOPIC_JSON = "subject_selected_subtopic_json"
    private const val KEY_SUBTOPIC_STUDY_TIME_JSON = "subject_subtopic_study_time_json"

    fun getSelectedSubTopic(context: Context, subjectId: String): String? {
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_SELECTED_SUBTOPIC_JSON, "{}") ?: "{}"
        return try {
            val json = JSONObject(raw)
            val st = json.optString(subjectId, "").trim()
            if (st.isNotEmpty()) st else null
        } catch (_: Exception) {
            null
        }
    }

    fun setSelectedSubTopic(context: Context, subjectId: String, subTopic: String?) {
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_SELECTED_SUBTOPIC_JSON, "{}") ?: "{}"
        try {
            val json = JSONObject(raw)
            if (subTopic.isNullOrBlank()) {
                json.remove(subjectId)
            } else {
                json.put(subjectId, subTopic.trim())
            }
            prefs.edit().putString(KEY_SELECTED_SUBTOPIC_JSON, json.toString()).apply()
        } catch (_: Exception) {}
    }

    fun recordSubTopicStudyTime(context: Context, subjectId: String, subTopic: String, seconds: Long) {
        if (seconds <= 0L || subTopic.isBlank()) return
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_SUBTOPIC_STUDY_TIME_JSON, "{}") ?: "{}"
        try {
            val json = JSONObject(raw)
            val subObj = json.optJSONObject(subjectId) ?: JSONObject()
            val cleanTopic = subTopic.trim()
            val cur = subObj.optLong(cleanTopic, 0L)
            subObj.put(cleanTopic, cur + seconds)
            json.put(subjectId, subObj)
            prefs.edit().putString(KEY_SUBTOPIC_STUDY_TIME_JSON, json.toString()).apply()
        } catch (_: Exception) {}
    }

    private const val KEY_DAILY_SUBTOPIC_DURATIONS = "daily_subtopic_durations_json"

    fun recordDailySubTopicStudyTime(context: Context, subjectId: String, subTopic: String, seconds: Long, dateKey: String = getTodayKey()) {
        if (seconds <= 0L || subTopic.isBlank()) return
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_DAILY_SUBTOPIC_DURATIONS, "{}") ?: "{}"
        try {
            val json = JSONObject(raw)
            val dayObj = json.optJSONObject(dateKey) ?: JSONObject()
            val subObj = dayObj.optJSONObject(subjectId) ?: JSONObject()
            val cleanTopic = subTopic.trim()
            val cur = subObj.optLong(cleanTopic, 0L)
            subObj.put(cleanTopic, cur + seconds)
            dayObj.put(subjectId, subObj)
            json.put(dateKey, dayObj)
            prefs.edit().putString(KEY_DAILY_SUBTOPIC_DURATIONS, json.toString()).apply()
        } catch (_: Exception) {}
    }

    fun getDailySubTopicDurations(context: Context, subjectId: String, dateKey: String = getTodayKey()): Map<String, Long> {
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_DAILY_SUBTOPIC_DURATIONS, "{}") ?: "{}"
        val result = mutableMapOf<String, Long>()
        try {
            val json = JSONObject(raw)
            val dayObj = json.optJSONObject(dateKey) ?: return emptyMap()
            val subObj = dayObj.optJSONObject(subjectId) ?: return emptyMap()
            val keys = subObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                result[k] = subObj.optLong(k, 0L)
            }
        } catch (_: Exception) {}
        return result
    }

    fun getSubTopicStudyTotals(context: Context, subjectId: String): Map<String, Long> {
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_SUBTOPIC_STUDY_TIME_JSON, "{}") ?: "{}"
        val result = mutableMapOf<String, Long>()
        try {
            val json = JSONObject(raw)
            val subObj = json.optJSONObject(subjectId) ?: return emptyMap()
            val keys = subObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                result[k] = subObj.optLong(k, 0L)
            }
        } catch (_: Exception) {}
        return result
    }

    fun getWeeklyTargetHours(context: Context, subjectId: String): Float {
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_SUBJECT_WEEKLY_TARGETS_JSON, "{}") ?: "{}"
        return try {
            val json = JSONObject(raw)
            json.optDouble(subjectId, 0.0).toFloat()
        } catch (_: Exception) {
            0f
        }
    }

    fun setWeeklyTargetHours(context: Context, subjectId: String, hours: Float) {
        val prefs = getPrefs(context)
        val raw = prefs.getString(KEY_SUBJECT_WEEKLY_TARGETS_JSON, "{}") ?: "{}"
        try {
            val json = JSONObject(raw)
            json.put(subjectId, hours.toDouble())
            prefs.edit().putString(KEY_SUBJECT_WEEKLY_TARGETS_JSON, json.toString()).apply()
            invalidateCache()
        } catch (_: Exception) {}
    }

    enum class SubjectStatsPeriod(val displayName: String) {
        TODAY("Today"),
        WEEK("This Week"),
        MONTH("This Month"),
        ALL_TIME("All Time")
    }

    fun getDatesForWeek(weekMonday: java.util.Calendar = WeekHelper.mondayOf(java.util.Calendar.getInstance())): List<String> {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val list = ArrayList<String>()
        val cal = weekMonday.clone() as java.util.Calendar
        for (i in 0..6) {
            list.add(sdf.format(cal.time))
            cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
        }
        return list
    }

    fun getDatesForMonth(year: Int, month: Int): List<String> {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val list = ArrayList<String>()
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.YEAR, year)
            set(java.util.Calendar.MONTH, month)
            set(java.util.Calendar.DAY_OF_MONTH, 1)
        }
        val maxDay = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
        for (d in 1..maxDay) {
            cal.set(java.util.Calendar.DAY_OF_MONTH, d)
            list.add(sdf.format(cal.time))
        }
        return list
    }

    fun getSelectedSubject(context: Context): SubjectTag {
        val all = getAllSubjects(context)
        val id = getPrefs(context).getString(KEY_SELECTED_SUBJECT, "general") ?: "general"
        return all.find { it.id == id } ?: all[0]
    }

    fun setSelectedSubject(context: Context, subjectId: String) {
        getPrefs(context).edit().putString(KEY_SELECTED_SUBJECT, subjectId).apply()
    }

    val COLOR_PALETTE = listOf(
        "#EC4899", "#F97316", "#06B6D4", "#14B8A6", "#EAB308",
        "#8B5CF6", "#EF4444", "#3B82F6", "#10B981", "#A855F7",
        "#6366F1", "#F43F5E", "#84CC16", "#E11D48", "#0284C7",
        "#7C3AED", "#D97706", "#059669", "#DB2777", "#2563EB"
    )

    fun generateUniqueColor(context: Context): String {
        val existing = getAllSubjects(context)
        val usedColors = existing.map { it.colorHex.uppercase(Locale.US) }.toSet()

        for (c in COLOR_PALETTE) {
            if (!usedColors.contains(c.uppercase(Locale.US))) {
                return c
            }
        }

        val count = usedColors.size
        val hue = (count * 137.508f) % 360f
        val colorInt = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.78f, 0.62f))
        return String.format("#%06X", 0xFFFFFF and colorInt)
    }

    private fun getAllCustomSubjectsRaw(context: Context): List<SubjectTag> {
        val list = ArrayList<SubjectTag>()
        val customJson = getPrefs(context).getString(KEY_CUSTOM_SUBJECTS_JSON, "[]") ?: "[]"
        try {
            val arr = JSONArray(customJson)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    SubjectTag(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        iconEmoji = obj.optString("iconEmoji", ""),
                        colorHex = obj.optString("colorHex", "#6366F1"),
                        isCustom = true
                    )
                )
            }
        } catch (_: Exception) {}
        return list
    }

    fun resolveSubject(context: Context, subjectId: String?, subjectName: String? = null, subjectColor: String? = null): SubjectTag {
        val all = getAllSubjects(context)
        if (subjectId != null) {
            all.find { it.id == subjectId }?.let { return it }
            DEFAULT_SUBJECTS.find { it.id == subjectId }?.let { return it }
            getAllCustomSubjectsRaw(context).find { it.id == subjectId }?.let { return it }
        }
        if (!subjectName.isNullOrBlank()) {
            all.find { it.name.equals(subjectName, ignoreCase = true) }?.let { return it }
            DEFAULT_SUBJECTS.find { it.name.equals(subjectName, ignoreCase = true) }?.let { return it }
            getAllCustomSubjectsRaw(context).find { it.name.equals(subjectName, ignoreCase = true) }?.let { return it }
        }
        return SubjectTag(
            id = subjectId ?: "custom_${subjectName ?: "general"}",
            name = subjectName ?: "General",
            iconEmoji = "",
            colorHex = subjectColor ?: "#6366F1"
        )
    }

    fun addCustomSubject(context: Context, name: String, emoji: String = "", colorHex: String? = null): SubjectTag {
        val check = ProfanityFilter.checkSubjectName(name)
        val cleanName = if (check.isClean) check.sanitizedText else "Subject"
        val prefs = getPrefs(context)
        val hiddenSet = HashSet(getHiddenSubjects(prefs))

        val existing = (getAllSubjects(context) + getAllCustomSubjectsRaw(context)).find { it.name.equals(cleanName, ignoreCase = true) }
        if (existing != null) {
            if (hiddenSet.contains(existing.id)) {
                hiddenSet.remove(existing.id)
                prefs.edit().remove(KEY_HIDDEN_SUBJECTS).putStringSet(KEY_HIDDEN_SUBJECTS, hiddenSet).apply()
            }
            val updated = existing.copy(
                iconEmoji = emoji,
                colorHex = colorHex?.takeIf { it.isNotBlank() } ?: existing.colorHex
            )
            updateSubject(context, updated)
            return updated
        }

        val id = "custom_" + java.util.UUID.randomUUID().toString()
        val finalColor = colorHex?.takeIf { it.isNotBlank() } ?: generateUniqueColor(context)
        val newSub = SubjectTag(id, cleanName, emoji, finalColor, isCustom = true)
        val customJson = prefs.getString(KEY_CUSTOM_SUBJECTS_JSON, "[]") ?: "[]"
        try {
            val arr = JSONArray(customJson)
            val obj = JSONObject().apply {
                put("id", newSub.id)
                put("name", newSub.name)
                put("iconEmoji", newSub.iconEmoji)
                put("colorHex", newSub.colorHex)
            }
            arr.put(obj)
            prefs.edit().putString(KEY_CUSTOM_SUBJECTS_JSON, arr.toString()).apply()
            invalidateCache()
            runCatching { BackupManager(context).markDataModified() }
        } catch (_: Exception) {}
        return newSub
    }

    fun updateSubject(context: Context, updated: SubjectTag) {
        val check = ProfanityFilter.checkSubjectName(updated.name)
        val cleanName = if (check.isClean) check.sanitizedText else "Subject"
        val safeUpdated = updated.copy(name = cleanName)
        val prefs = getPrefs(context)
        
        // 1. Save subject override for both default and custom subjects
        saveSubjectOverride(context, safeUpdated.id, safeUpdated.name, safeUpdated.iconEmoji, safeUpdated.colorHex)

        if (safeUpdated.isCustom) {
            val customJson = prefs.getString(KEY_CUSTOM_SUBJECTS_JSON, "[]") ?: "[]"
            try {
                val arr = JSONArray(customJson)
                val newArr = JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    if (obj.getString("id") == safeUpdated.id) {
                        val newObj = JSONObject().apply {
                            put("id", safeUpdated.id)
                            put("name", safeUpdated.name)
                            put("iconEmoji", safeUpdated.iconEmoji)
                            put("colorHex", safeUpdated.colorHex)
                        }
                        newArr.put(newObj)
                    } else {
                        newArr.put(obj)
                    }
                }
                prefs.edit().putString(KEY_CUSTOM_SUBJECTS_JSON, newArr.toString()).apply()
            } catch (_: Exception) {}
        }

        // 2. Update timeline entry logs so past historical logs immediately reflect the new name & color!
        TimelineLogger.updateSubjectMetadata(context, safeUpdated.id, safeUpdated.name, safeUpdated.colorHex)
        runCatching { BackupManager(context).markDataModified() }
    }

    fun removeSubject(context: Context, subjectId: String) {
        if (subjectId == "general") return // Keep General as fallback

        val prefs = getPrefs(context)
        val hiddenSet = HashSet(getHiddenSubjects(prefs))
        hiddenSet.add(subjectId)
        prefs.edit().remove(KEY_HIDDEN_SUBJECTS).putStringSet(KEY_HIDDEN_SUBJECTS, hiddenSet).apply()

        // Also clean custom JSON if it was custom
        val customJson = prefs.getString(KEY_CUSTOM_SUBJECTS_JSON, "[]") ?: "[]"
        try {
            val arr = JSONArray(customJson)
            val newArr = JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                if (obj.getString("id") != subjectId) {
                    newArr.put(obj)
                }
            }
            prefs.edit().putString(KEY_CUSTOM_SUBJECTS_JSON, newArr.toString()).apply()
            invalidateCache()
        } catch (_: Exception) {}

        reassignSubjectDurationsToGeneral(context, subjectId)

        if (getSelectedSubject(context).id == subjectId || prefs.getString(KEY_SELECTED_SUBJECT, "general") == subjectId) {
            setSelectedSubject(context, "general")
        }
        runCatching { BackupManager(context).markDataModified() }
    }

    private fun reassignSubjectDurationsToGeneral(context: Context, deletedSubjectId: String) {
        val prefs = getPrefs(context)
        try {
            val jsonStr = prefs.getString(KEY_SUBJECT_DURATIONS, "{}") ?: "{}"
            val globalJson = JSONObject(jsonStr)
            val deletedSecs = globalJson.optLong(deletedSubjectId, 0L)
            if (deletedSecs > 0L) {
                val genSecs = globalJson.optLong("general", 0L)
                globalJson.put("general", genSecs + deletedSecs)
                globalJson.remove(deletedSubjectId)
                prefs.edit().putString(KEY_SUBJECT_DURATIONS, globalJson.toString()).apply()
            }

            val dailyStr = prefs.getString(KEY_DAILY_SUBJECT_DURATIONS, "{}") ?: "{}"
            val dailyJson = JSONObject(dailyStr)
            val keys = dailyJson.keys()
            var modified = false
            while (keys.hasNext()) {
                val dKey = keys.next()
                val dayObj = dailyJson.optJSONObject(dKey)
                if (dayObj != null && dayObj.has(deletedSubjectId)) {
                    val dSecs = dayObj.optLong(deletedSubjectId, 0L)
                    val genSecs = dayObj.optLong("general", 0L)
                    dayObj.put("general", genSecs + dSecs)
                    dayObj.remove(deletedSubjectId)
                    modified = true
                }
            }
            if (modified) {
                prefs.edit().putString(KEY_DAILY_SUBJECT_DURATIONS, dailyJson.toString()).apply()
            }
        } catch (_: Exception) {}
    }

    private const val KEY_DAILY_SUBJECT_DURATIONS = "daily_subject_durations_json"
    private const val KEY_SUBJECT_BREAK_DURATIONS = "subject_break_durations_json"
    private const val KEY_DAILY_SUBJECT_BREAK_DURATIONS = "daily_subject_break_durations_json"

    fun getTodayKey(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    fun adjustSubjectStudyTime(context: Context, subjectId: String, deltaSecs: Long, dateKey: String = getTodayKey()) {
        if (deltaSecs == 0L) return
        val prefs = getPrefs(context)
        
        // 1. Update Global Total
        val jsonStr = prefs.getString(KEY_SUBJECT_DURATIONS, "{}") ?: "{}"
        try {
            val json = JSONObject(jsonStr)
            val current = json.optLong(subjectId, 0L)
            val updated = (current + deltaSecs).coerceAtLeast(0L)
            json.put(subjectId, updated)
            prefs.edit().putString(KEY_SUBJECT_DURATIONS, json.toString()).apply()
        } catch (_: Exception) {}

        // 2. Update Daily Map
        val dailyStr = prefs.getString(KEY_DAILY_SUBJECT_DURATIONS, "{}") ?: "{}"
        try {
            val dailyJson = JSONObject(dailyStr)
            val dayObj = dailyJson.optJSONObject(dateKey) ?: JSONObject()
            val curDaySecs = dayObj.optLong(subjectId, 0L)
            val updatedDay = (curDaySecs + deltaSecs).coerceAtLeast(0L)
            dayObj.put(subjectId, updatedDay)
            dailyJson.put(dateKey, dayObj)
            prefs.edit().putString(KEY_DAILY_SUBJECT_DURATIONS, dailyJson.toString()).apply()
        } catch (_: Exception) {}
    }

    fun recordSubjectStudyTime(context: Context, subjectId: String, durationSecs: Long, dateKey: String = getTodayKey(), subTopic: String? = null) {
        if (durationSecs == 0L) return
        adjustSubjectStudyTime(context, subjectId, durationSecs, dateKey)
        val st = subTopic ?: getSelectedSubTopic(context, subjectId)
        if (!st.isNullOrBlank()) {
            recordSubTopicStudyTime(context, subjectId, st, durationSecs)
            recordDailySubTopicStudyTime(context, subjectId, st, durationSecs, dateKey)
        }
    }

    fun finalizePomoGraceReallocation(context: Context, targetSubjectId: String) {
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val isPending = prefs.getBoolean("pomo_grace_realloc_pending", false)
        if (!isPending) return

        val graceSecs = prefs.getLong("pomo_grace_seconds", 0L)

        prefs.edit()
            .putBoolean("pomo_grace_realloc_pending", false)
            .putBoolean("pomo_prompt_subject_change", false)
            .putLong("pomo_grace_seconds", 0L)
            .putLong("pomo_prompt_start_time", 0L)
            .remove("pomo_grace_orig_subject_id")
            .apply()

        if (graceSecs > 0L && targetSubjectId != "general") {
            // Deduct the grace period seconds accumulated under "general" and allocate them to the target subject
            adjustSubjectStudyTime(context, "general", -graceSecs)
            adjustSubjectStudyTime(context, targetSubjectId, graceSecs)
        }
    }

    fun recordSubjectBreakTime(context: Context, subjectId: String, durationSecs: Long, dateKey: String = getTodayKey()) {
        if (durationSecs <= 0) return
        val prefs = getPrefs(context)

        val jsonStr = prefs.getString(KEY_SUBJECT_BREAK_DURATIONS, "{}") ?: "{}"
        try {
            val json = JSONObject(jsonStr)
            val current = json.optLong(subjectId, 0L)
            json.put(subjectId, current + durationSecs)
            prefs.edit().putString(KEY_SUBJECT_BREAK_DURATIONS, json.toString()).apply()
        } catch (_: Exception) {}

        val dailyStr = prefs.getString(KEY_DAILY_SUBJECT_BREAK_DURATIONS, "{}") ?: "{}"
        try {
            val dailyJson = JSONObject(dailyStr)
            val dayObj = dailyJson.optJSONObject(dateKey) ?: JSONObject()
            val curDaySecs = dayObj.optLong(subjectId, 0L)
            dayObj.put(subjectId, curDaySecs + durationSecs)
            dailyJson.put(dateKey, dayObj)
            prefs.edit().putString(KEY_DAILY_SUBJECT_BREAK_DURATIONS, dailyJson.toString()).apply()
        } catch (_: Exception) {}
    }

    fun getSubjectBreakDurationsForDate(context: Context, dateKey: String): Map<String, Long> {
        val map = HashMap<String, Long>()
        val prefs = getPrefs(context)
        val dailyStr = prefs.getString(KEY_DAILY_SUBJECT_BREAK_DURATIONS, "{}") ?: "{}"
        try {
            val dailyJson = JSONObject(dailyStr)
            val dayObj = dailyJson.optJSONObject(dateKey)
            if (dayObj != null) {
                val keys = dayObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    map[k] = dayObj.optLong(k, 0L)
                }
            }
        } catch (_: Exception) {}
        return map
    }

    fun getSubjectDurations(context: Context): Map<String, Long> {
        val map = HashMap<String, Long>()
        val jsonStr = getPrefs(context).getString(KEY_SUBJECT_DURATIONS, "{}") ?: "{}"
        try {
            val json = JSONObject(jsonStr)
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = json.optLong(k, 0L)
            }
        } catch (_: Exception) {}

        return map
    }

    fun getSubjectDurationsForDate(context: Context, dateKey: String): Map<String, Long> {
        val map = HashMap<String, Long>()
        val prefs = getPrefs(context)
        val dailyStr = prefs.getString(KEY_DAILY_SUBJECT_DURATIONS, "{}") ?: "{}"
        try {
            val dailyJson = JSONObject(dailyStr)
            val dayObj = dailyJson.optJSONObject(dateKey)
            if (dayObj != null) {
                val keys = dayObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    map[k] = dayObj.optLong(k, 0L)
                }
            }
        } catch (_: Exception) {}

        return map
    }

    fun clearTodaySubjectDurations(context: Context, dateKey: String = getTodayKey()) {
        val prefs = getPrefs(context)
        val todayMap = getSubjectDurationsForDate(context, dateKey)

        if (todayMap.isNotEmpty()) {
            val jsonStr = prefs.getString(KEY_SUBJECT_DURATIONS, "{}") ?: "{}"
            try {
                val json = JSONObject(jsonStr)
                for ((subId, secs) in todayMap) {
                    val current = json.optLong(subId, 0L)
                    val updated = (current - secs).coerceAtLeast(0L)
                    if (updated == 0L) {
                        json.remove(subId)
                    } else {
                        json.put(subId, updated)
                    }
                }
                prefs.edit().putString(KEY_SUBJECT_DURATIONS, json.toString()).apply()
            } catch (_: Exception) {}
        }

        val dailyStr = prefs.getString(KEY_DAILY_SUBJECT_DURATIONS, "{}") ?: "{}"
        try {
            val dailyJson = JSONObject(dailyStr)
            dailyJson.remove(dateKey)
            prefs.edit().putString(KEY_DAILY_SUBJECT_DURATIONS, dailyJson.toString()).apply()
        } catch (_: Exception) {}
    }

    fun getSubjectHeatmapData(context: Context, subjectId: String): Map<String, Long> {
        val map = HashMap<String, Long>()
        val prefs = getPrefs(context)
        val dailyStr = prefs.getString(KEY_DAILY_SUBJECT_DURATIONS, "{}") ?: "{}"
        try {
            val dailyJson = JSONObject(dailyStr)
            val keys = dailyJson.keys()
            while (keys.hasNext()) {
                val dateKey = keys.next()
                val dayObj = dailyJson.optJSONObject(dateKey)
                if (dayObj != null) {
                    val secs = dayObj.optLong(subjectId, 0L)
                    if (secs > 0L) {
                        map[dateKey] = secs
                    }
                }
            }
        } catch (_: Exception) {}
        return map
    }

    /**
     * Seeds exam-specific default subjects ONLY for fresh first-time users (no existing custom
     * subjects and no recorded study durations). Restored/logged-in cloud data takes precedence.
     */
    fun seedDefaultSubjectsForExam(context: Context, examSelection: String) {
        val prefs = getPrefs(context)
        val existingCustom = prefs.getString(KEY_CUSTOM_SUBJECTS_JSON, "[]") ?: "[]"
        val existingDurations = prefs.getString(KEY_SUBJECT_DURATIONS, "{}") ?: "{}"
        if (existingCustom != "[]" && existingCustom.isNotBlank()) return
        if (existingDurations != "{}" && existingDurations.isNotBlank()) return

        val subjectsForExam = getRecommendedSubjectsForExam(examSelection)
        if (subjectsForExam.isEmpty()) return

        val palette = listOf("#10B981", "#3B82F6", "#8B5CF6", "#F59E0B", "#EC4899", "#06B6D4")
        val arr = JSONArray()
        subjectsForExam.forEachIndexed { idx, name ->
            val cleanId = "exam_${name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_')}"
            val obj = JSONObject().apply {
                put("id", cleanId)
                put("name", name)
                put("iconEmoji", "")
                put("colorHex", palette[idx % palette.size])
            }
            arr.put(obj)
        }

        val hiddenDefaults = setOf("math", "coding", "physics", "history", "science")
        prefs.edit()
            .putStringSet(KEY_HIDDEN_SUBJECTS, hiddenDefaults)
            .putString(KEY_CUSTOM_SUBJECTS_JSON, arr.toString())
            .putBoolean(KEY_SUBJECTS_SEEDED_BY_ONBOARDING, true)
            .apply()
        cachedSubjects = null
    }

    private fun getRecommendedSubjectsForExam(examSelection: String): List<String> {
        val sel = examSelection.trim()
        return when {
            sel.contains("JEE", ignoreCase = true) ||
                sel.contains("BITSAT", ignoreCase = true) ||
                sel.contains("VITEEE", ignoreCase = true) ||
                sel.contains("KCET", ignoreCase = true) ||
                sel.contains("WBJEE", ignoreCase = true) ||
                sel.contains("COMEDK", ignoreCase = true) ||
                sel.contains("MHT-CET", ignoreCase = true) -> listOf("Physics", "Chemistry", "Mathematics")

            sel.contains("GATE", ignoreCase = true) -> listOf("Core Subject", "Engineering Math", "General Aptitude")
            sel.contains("CSIR NET", ignoreCase = true) ||
                sel.contains("ISRO", ignoreCase = true) ||
                sel.contains("BARC", ignoreCase = true) -> listOf("Core Subject", "General Aptitude", "PYQs & Practice")

            sel.contains("NEET PG", ignoreCase = true) ||
                sel.contains("INI-CET", ignoreCase = true) ||
                sel.contains("FMGE", ignoreCase = true) -> listOf("Pre-Clinical", "Para-Clinical", "Clinical", "MCQs & PYQs")

            sel.contains("NEET", ignoreCase = true) ||
                sel.contains("AIIMS Nursing", ignoreCase = true) -> listOf("Biology", "Physics", "Chemistry")

            sel.contains("UPSC CSE", ignoreCase = true) ||
                sel.contains("State PSC", ignoreCase = true) -> listOf("Polity & GS", "History", "Geography", "Economy", "Current Affairs")

            sel.contains("NDA", ignoreCase = true) ||
                sel.contains("CDS", ignoreCase = true) ||
                sel.contains("CAPF", ignoreCase = true) ||
                sel.contains("AFCAT", ignoreCase = true) ||
                sel.contains("Agniveer", ignoreCase = true) -> listOf("Mathematics", "General Ability", "English", "Current Affairs")

            sel.contains("SSC", ignoreCase = true) ||
                sel.contains("RRB", ignoreCase = true) ||
                sel.contains("IBPS", ignoreCase = true) ||
                sel.contains("SBI", ignoreCase = true) ||
                sel.contains("RBI", ignoreCase = true) ||
                sel.contains("NABARD", ignoreCase = true) ||
                sel.contains("SEBI", ignoreCase = true) ||
                sel.contains("LIC", ignoreCase = true) -> listOf("Quantitative Aptitude", "Reasoning", "English", "General Awareness")

            sel.contains("CAT", ignoreCase = true) ||
                sel.contains("XAT", ignoreCase = true) -> listOf("VARC", "DILR", "Quantitative Aptitude")

            sel.contains("CA (", ignoreCase = true) -> listOf("Accounting", "Law & Audit", "Taxation", "Finance & Costing")
            sel.contains("CS / CMA", ignoreCase = true) -> listOf("Company Law", "Accounting", "Taxation", "Management")

            sel.contains("CLAT", ignoreCase = true) ||
                sel.contains("AILET", ignoreCase = true) -> listOf("Legal Reasoning", "Logical Reasoning", "English", "Current Affairs")

            sel.contains("CUET", ignoreCase = true) -> listOf("Domain Subjects", "General Test", "English")
            sel.contains("UGC NET", ignoreCase = true) -> listOf("Paper 1 (General)", "Paper 2 (Core Subject)")
            sel.contains("CTET", ignoreCase = true) ||
                sel.contains("KVS", ignoreCase = true) ||
                sel.contains("DSSSB", ignoreCase = true) -> listOf("Pedagogy", "Language", "Mathematics", "EVS & GS")

            sel.contains("NIFT", ignoreCase = true) ||
                sel.contains("NID", ignoreCase = true) ||
                sel.contains("UCEED", ignoreCase = true) -> listOf("Design & Sketching", "General Ability", "Logical Reasoning")

            sel.contains("GRE", ignoreCase = true) ||
                sel.contains("GMAT", ignoreCase = true) -> listOf("Quantitative", "Verbal", "Analytical Writing")

            sel.contains("IELTS", ignoreCase = true) ||
                sel.contains("TOEFL", ignoreCase = true) ||
                sel.contains("SAT", ignoreCase = true) -> listOf("Reading", "Writing", "Listening & Speaking")

            sel.contains("CBSE", ignoreCase = true) ||
                sel.contains("ICSE", ignoreCase = true) ||
                sel.contains("State Board", ignoreCase = true) ||
                sel.contains("Class 6", ignoreCase = true) ||
                sel.contains("Olympiads", ignoreCase = true) ||
                sel.equals("School & Board Exams", ignoreCase = true) -> listOf("Mathematics", "Science", "English", "Social Studies")

            sel.contains("B.Tech", ignoreCase = true) ||
                sel.contains("B.E.", ignoreCase = true) -> listOf("Core Engineering", "Mathematics", "Programming", "Labs & Projects")

            sel.contains("MBBS", ignoreCase = true) -> listOf("Anatomy & Physiology", "Pathology & Pharma", "Clinical", "MCQs")
            sel.contains("B.Sc", ignoreCase = true) -> listOf("Major Subject", "Allied Subject", "Lab & Research")
            sel.contains("B.Com", ignoreCase = true) ||
                sel.contains("BBA", ignoreCase = true) -> listOf("Accounting", "Finance", "Economics", "Management")

            sel.contains("B.A", ignoreCase = true) ||
                sel.contains("Humanities", ignoreCase = true) -> listOf("History", "Political Science", "Economics", "Literature")

            sel.contains("LLB", ignoreCase = true) -> listOf("Constitutional Law", "Criminal Law", "Civil & Contracts", "Case Reading")

            sel.contains("DSA", ignoreCase = true) -> listOf("DSA", "System Design", "Core CS")
            sel.contains("Web / App", ignoreCase = true) -> listOf("Frontend", "Backend", "Projects")
            sel.contains("AI / ML", ignoreCase = true) -> listOf("Python & Math", "Machine Learning", "Projects")
            sel.contains("Cloud", ignoreCase = true) ||
                sel.contains("DevOps", ignoreCase = true) -> listOf("Linux & Networking", "Cloud & DevOps", "Security")
            sel.equals("Programming & Tech", ignoreCase = true) -> listOf("DSA", "Development", "Core CS")

            sel.contains("Languages", ignoreCase = true) -> listOf("Reading", "Vocabulary", "Speaking & Listening")
            sel.contains("Skill Building", ignoreCase = true) ||
                sel.equals("Self-Study", ignoreCase = true) -> listOf("Practice", "Projects", "Reading")

            else -> emptyList()
        }
    }

    /**
     * Applies admin-pushed subject renames from `user_sync_data.admin_subject_overrides`
     * and blocks the old subject name locally so the user cannot reuse it anywhere.
     */
    fun applyAdminSubjectOverrides(context: Context, overridesObj: JSONObject?): Boolean {
        if (overridesObj == null || overridesObj.length() == 0) return false
        var changed = false
        val allSubjects = getAllSubjects(context) + getAllCustomSubjectsRaw(context)
        val keys = overridesObj.keys()
        while (keys.hasNext()) {
            val targetKey = keys.next().trim()
            val newName = overridesObj.optString(targetKey, "").trim().take(25)
            if (targetKey.isBlank() || newName.isBlank()) continue

            if (!targetKey.startsWith("custom_")) {
                ProfanityFilter.addLocalBlockedTerm(context, targetKey)
            }

            val matches = allSubjects.filter {
                it.id == targetKey || it.name.equals(targetKey, ignoreCase = true)
            }
            for (subj in matches) {
                if (!subj.name.equals(newName, ignoreCase = true)) {
                    ProfanityFilter.addLocalBlockedTerm(context, subj.name)
                    updateSubject(context, subj.copy(name = newName))
                    changed = true
                }
            }
        }
        return changed
    }
}
