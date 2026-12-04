package com.madeby.JAI

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure-Kotlin merge, pruning, and conflict-detection logic for cloud sync.
 * Has no Android framework dependencies so it can be unit-tested on the JVM.
 */
internal object CloudSyncMergeEngine {

    const val CLOUD_CONFLICT_SKEW_TOLERANCE_MS = 60_000L

    val PROTECTED_PREFS_KEYS = setOf(
        "auth_user_name",
        "auth_profile_image_uri",
        "__subject_tags_data__",
        "__exam_countdowns_data__",
        "selected_subject_id",
        "daily_goal_minutes",
        "daily_goal_secs",
        "session_goals_json",
        "daily_goal_history_json",
        "daily_goal_durations_json",
        "current_streak",
        "last_study_date",
        "last_modified_timestamp"
    )

    fun isConflictDetected(
        localTimestamp: Long,
        cloudTimestamp: Long,
        skewToleranceMs: Long = CLOUD_CONFLICT_SKEW_TOLERANCE_MS
    ): Boolean = cloudTimestamp > localTimestamp + skewToleranceMs

    fun pruneLargePrefsData(prefsJson: JSONObject, maxAllowedLen: Int = 45000) {
        if (prefsJson.toString().length <= maxAllowedLen) return

        val snapshotKeys = mutableListOf<String>()
        val keys = prefsJson.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k.endsWith("_planner_snapshot") && k.removeSuffix("_planner_snapshot").matches(Regex("""^\d{4}-\d{2}-\d{2}$"""))) {
                snapshotKeys.add(k)
            }
        }
        snapshotKeys.sort()

        // Pass 1: Keep at least 14 recent planner snapshots if that's enough
        while (snapshotKeys.size > 14 && prefsJson.toString().length > maxAllowedLen) {
            prefsJson.remove(snapshotKeys.removeAt(0))
        }

        // Pass 2: Drop non-essential transient keys
        if (prefsJson.toString().length > maxAllowedLen) {
            prefsJson.remove("daily_break_today")
            prefsJson.remove("focus_time_today")
            prefsJson.remove("dev_mock_rooms_json")
            prefsJson.remove("user_created_rooms_json")
            prefsJson.remove("timeline_logs")
        }

        // Pass 3: Drop remaining older planner snapshots if still over limit
        while (snapshotKeys.isNotEmpty() && prefsJson.toString().length > maxAllowedLen) {
            prefsJson.remove(snapshotKeys.removeAt(0))
        }

        // Pass 4: Iteratively drop largest non-protected keys until under maxAllowedLen
        while (prefsJson.toString().length > maxAllowedLen) {
            var largestKey: String? = null
            var largestLen = -1
            val remainingKeys = prefsJson.keys()
            while (remainingKeys.hasNext()) {
                val k = remainingKeys.next()
                if (k in PROTECTED_PREFS_KEYS) continue
                val vLen = prefsJson.opt(k)?.toString()?.length ?: 0
                if (vLen > largestLen) {
                    largestLen = vLen
                    largestKey = k
                }
            }
            if (largestKey == null) break
            prefsJson.remove(largestKey)
        }
    }

    fun pruneTimelineToMaxChars(timelineArr: JSONArray, maxAllowedLen: Int): String {
        val full = timelineArr.toString()
        if (full.length <= maxAllowedLen) return full
        val trimmed = JSONArray()
        // Keep the newest entries (at the end of timelineArr) that fit within maxAllowedLen
        val kept = ArrayList<JSONObject>()
        var runningLen = 2 // "[]"
        for (i in timelineArr.length() - 1 downTo 0) {
            val obj = timelineArr.optJSONObject(i) ?: continue
            val itemLen = obj.toString().length + 1
            if (runningLen + itemLen > maxAllowedLen && kept.isNotEmpty()) break
            kept.add(obj)
            runningLen += itemLen
        }
        for (i in kept.size - 1 downTo 0) {
            trimmed.put(kept[i])
        }
        return trimmed.toString()
    }

    /**
     * Merges two JSON arrays of objects keyed by `"id"`, keeping all local items and appending
     * cloud items whose `"id"` is not already present locally.
     */
    fun mergeJsonArrayById(
        localJson: String,
        cloudJson: String,
        onError: ((Exception) -> Unit)? = null
    ): String? {
        if (cloudJson.isBlank() || cloudJson == "[]") return null
        if (localJson.isBlank() || localJson == "[]") return cloudJson
        return try {
            val localArr = JSONArray(localJson)
            val cloudArr = JSONArray(cloudJson)
            val seenIds = HashSet<String>()
            val mergedArr = JSONArray()
            for (i in 0 until localArr.length()) {
                val obj = localArr.getJSONObject(i)
                val id = obj.optString("id", "")
                if (id.isNotEmpty()) seenIds.add(id)
                mergedArr.put(obj)
            }
            for (i in 0 until cloudArr.length()) {
                val obj = cloudArr.getJSONObject(i)
                val id = obj.optString("id", "")
                if (id.isNotEmpty() && !seenIds.contains(id)) {
                    seenIds.add(id)
                    mergedArr.put(obj)
                }
            }
            mergedArr.toString()
        } catch (e: Exception) {
            onError?.invoke(e)
            null
        }
    }

    /** Merges nested `date -> { goalId -> seconds }` maps by taking `max(local, cloud)` per entry. */
    fun mergeNestedMaxLongMaps(
        localJsonStr: String,
        cloudJsonStr: String,
        onError: ((Exception) -> Unit)? = null
    ): String? {
        if (cloudJsonStr.isBlank() || cloudJsonStr == "{}") return null
        return try {
            val localJson = JSONObject(localJsonStr.ifBlank { "{}" })
            val cloudJson = JSONObject(cloudJsonStr)
            val outerKeys = cloudJson.keys()
            while (outerKeys.hasNext()) {
                val outerKey = outerKeys.next()
                val cloudNested = cloudJson.optJSONObject(outerKey) ?: continue
                val localNested = localJson.optJSONObject(outerKey) ?: JSONObject()
                val innerKeys = cloudNested.keys()
                while (innerKeys.hasNext()) {
                    val innerKey = innerKeys.next()
                    val maxSecs = maxOf(localNested.optLong(innerKey, 0L), cloudNested.optLong(innerKey, 0L))
                    localNested.put(innerKey, maxSecs)
                }
                localJson.put(outerKey, localNested)
            }
            localJson.toString()
        } catch (e: Exception) {
            onError?.invoke(e)
            null
        }
    }

    /** Merges mixed flat-or-nested duration maps (`subject_durations_json`, `daily_subject_durations_json`, etc.). */
    fun mergeMixedDurationMaps(
        localJsonStr: String,
        cloudJsonStr: String,
        onError: ((Exception) -> Unit)? = null
    ): String? {
        return try {
            val localJson = JSONObject(localJsonStr.ifBlank { "{}" })
            val cloudJson = JSONObject(cloudJsonStr.ifBlank { "{}" })
            val dKeys = cloudJson.keys()
            while (dKeys.hasNext()) {
                val k = dKeys.next()
                val cv = cloudJson.get(k)
                if (cv is JSONObject) {
                    val localNested = localJson.optJSONObject(k) ?: JSONObject()
                    val nestedKeys = cv.keys()
                    while (nestedKeys.hasNext()) {
                        val nk = nestedKeys.next()
                        val maxSecs = maxOf(localNested.optLong(nk, 0L), cv.optLong(nk, 0L))
                        localNested.put(nk, maxSecs)
                    }
                    localJson.put(k, localNested)
                } else if (cv is Number) {
                    val maxSecs = maxOf(localJson.optLong(k, 0L), cv.toLong())
                    localJson.put(k, maxSecs)
                }
            }
            localJson.toString()
        } catch (e: Exception) {
            onError?.invoke(e)
            null
        }
    }

    fun mergeSubjectSubtopics(
        localJsonStr: String,
        cloudJsonStr: String,
        onError: ((Exception) -> Unit)? = null
    ): String? {
        return try {
            val localJson = JSONObject(localJsonStr.ifBlank { "{}" })
            val cloudJson = JSONObject(cloudJsonStr.ifBlank { "{}" })
            val sKeys = cloudJson.keys()
            while (sKeys.hasNext()) {
                val sId = sKeys.next()
                val cArr = cloudJson.optJSONArray(sId) ?: JSONArray()
                val lArr = localJson.optJSONArray(sId) ?: JSONArray()
                val mergedSet = linkedSetOf<String>()
                for (i in 0 until lArr.length()) {
                    val t = lArr.optString(i, "").trim()
                    if (t.isNotEmpty()) mergedSet.add(t)
                }
                for (i in 0 until cArr.length()) {
                    val t = cArr.optString(i, "").trim()
                    if (t.isNotEmpty()) mergedSet.add(t)
                }
                val resArr = JSONArray()
                mergedSet.forEach { resArr.put(it) }
                localJson.put(sId, resArr)
            }
            localJson.toString()
        } catch (e: Exception) {
            onError?.invoke(e)
            null
        }
    }

    fun mergeDailySubtopicDurations(
        localJsonStr: String,
        cloudJsonStr: String,
        onError: ((Exception) -> Unit)? = null
    ): String? {
        return try {
            val localJson = JSONObject(localJsonStr.ifBlank { "{}" })
            val cloudJson = JSONObject(cloudJsonStr.ifBlank { "{}" })
            val dKeys = cloudJson.keys()
            while (dKeys.hasNext()) {
                val dateKey = dKeys.next()
                val cDayObj = cloudJson.optJSONObject(dateKey) ?: continue
                val lDayObj = localJson.optJSONObject(dateKey) ?: JSONObject()
                val sKeys = cDayObj.keys()
                while (sKeys.hasNext()) {
                    val sId = sKeys.next()
                    val cSubObj = cDayObj.optJSONObject(sId) ?: continue
                    val lSubObj = lDayObj.optJSONObject(sId) ?: JSONObject()
                    val tKeys = cSubObj.keys()
                    while (tKeys.hasNext()) {
                        val topic = tKeys.next()
                        val maxSecs = maxOf(lSubObj.optLong(topic, 0L), cSubObj.optLong(topic, 0L))
                        lSubObj.put(topic, maxSecs)
                    }
                    lDayObj.put(sId, lSubObj)
                }
                localJson.put(dateKey, lDayObj)
            }
            localJson.toString()
        } catch (e: Exception) {
            onError?.invoke(e)
            null
        }
    }

    fun parseHiddenSubjects(rawCloudHidden: Any?): Set<String> {
        val result = linkedSetOf<String>()
        when (rawCloudHidden) {
            is JSONArray -> {
                for (i in 0 until rawCloudHidden.length()) {
                    val item = rawCloudHidden.optString(i, "").trim()
                    if (item.isNotEmpty()) result.add(item)
                }
            }
            is String -> {
                val trimmed = rawCloudHidden.trim()
                if (trimmed.startsWith("[")) {
                    val parsed = runCatching { JSONArray(trimmed) }.getOrNull()
                    if (parsed != null) {
                        for (i in 0 until parsed.length()) {
                            val item = parsed.optString(i, "").trim()
                            if (item.isNotEmpty()) result.add(item)
                        }
                        return result
                    }
                }
                val cleaned = trimmed.removeSurrounding("[", "]")
                cleaned.split(",")
                    .map { it.trim().removeSurrounding("\"") }
                    .filter { it.isNotEmpty() }
                    .forEach { result.add(it) }
            }
        }
        return result
    }

    fun extractEmbeddedField(
        cloudRecord: JSONObject,
        directColumnKey: String,
        embeddedPrefsKey: String,
        cloudPrefsStr: String,
        onError: ((Exception) -> Unit)? = null
    ): String {
        if (cloudRecord.has(directColumnKey) && cloudRecord.optString(directColumnKey).isNotEmpty()) {
            return cloudRecord.optString(directColumnKey)
        }
        if (cloudPrefsStr.isEmpty()) return ""
        return try {
            JSONObject(cloudPrefsStr).optString(embeddedPrefsKey, "")
        } catch (e: Exception) {
            onError?.invoke(e)
            ""
        }
    }

    fun parseServerErrorMessage(
        responseBody: String,
        httpCode: Int,
        usedAnonKey: Boolean
    ): String {
        val serverMsg = try {
            if (responseBody.isNotBlank()) {
                val errObj = JSONObject(responseBody)
                val m = errObj.optString("message", "")
                val d = errObj.optString("details", "")
                val h = errObj.optString("hint", "")
                listOf(m, d, h).filter { it.isNotBlank() && it != "null" }.joinToString(" - ")
            } else {
                ""
            }
        } catch (_: Exception) {
            ""
        }

        return if ((httpCode == 401 || httpCode == 403) &&
            usedAnonKey &&
            responseBody.contains("row-level security", ignoreCase = true)
        ) {
            "Cloud sync session expired. Please sign out and sign in again to refresh your session."
        } else if (serverMsg.isNotBlank()) {
            "Cloud sync failed: $serverMsg (Server HTTP $httpCode)"
        } else {
            "Cloud sync failed (Server HTTP $httpCode)"
        }
    }
}
