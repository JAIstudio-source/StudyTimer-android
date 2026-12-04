package com.madeby.JAI

import android.content.Context
import android.net.Uri
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BackupManager(private val context: Context) {

    companion object {
        private const val TAG = "BackupManager"
    }

    private fun getBackupFile(): File = File(context.filesDir, "study_timer_backup.dat")

    private fun putTimeline(json: JSONObject) {
        json.put("focus_timeline", timelineToJsonString(TimelineLogger.load(context)))
    }

    private fun restoreTimeline(importedJsonObject: JSONObject) {
        val raw = if (importedJsonObject.has("focus_timeline")) importedJsonObject.optString("focus_timeline").takeIf { it.isNotEmpty() } else null
        TimelineLogger.importRaw(context, raw)
    }

    private fun putSubjectTags(json: JSONObject) {
        try {
            val subjectPrefs = context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE)
            val subjectJson = JSONObject()
            for ((key, value) in subjectPrefs.all) {
                if (value != null) {
                    when (value) {
                        is Boolean -> subjectJson.put(key, value)
                        is Int -> subjectJson.put(key, value)
                        is Long -> subjectJson.put(key, value)
                        is Float -> subjectJson.put(key, value.toDouble())
                        is Double -> subjectJson.put(key, value)
                        is Set<*> -> {
                            val arr = JSONArray()
                            for (item in value) {
                                if (item != null) arr.put(item.toString())
                            }
                            subjectJson.put(key, arr)
                        }
                        else -> subjectJson.put(key, value.toString())
                    }
                }
            }
            json.put("subject_tags_data", subjectJson)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to serialize subject tags into backup JSON", e)
        }
    }

    private fun restoreSubjectTags(importedJsonObject: JSONObject) {
        try {
            val subjectJsonObj = importedJsonObject.optJSONObject("subject_tags_data")
                ?: runCatching {
                    val raw = importedJsonObject.optString("__subject_tags_data__", "")
                    if (raw.isNotEmpty()) JSONObject(raw) else null
                }.getOrNull()
                ?: runCatching {
                    val raw = importedJsonObject.optString("subject_tags_data", "")
                    if (raw.isNotEmpty()) JSONObject(raw) else null
                }.getOrNull()

            if (subjectJsonObj != null) {
                val subPrefs = context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE)
                val subEditor = subPrefs.edit()
                subEditor.clear()
                val subKeys = subjectJsonObj.keys()
                while (subKeys.hasNext()) {
                    val k = subKeys.next()
                    val v = subjectJsonObj.get(k)
                    when (v) {
                        is Boolean -> subEditor.putBoolean(k, v)
                        is JSONArray -> {
                            val set = HashSet<String>()
                            for (i in 0 until v.length()) {
                                set.add(v.getString(i))
                            }
                            subEditor.putStringSet(k, set)
                        }
                        is String -> {
                            if (k == "hidden_subjects_set") {
                                val set = HashSet<String>()
                                try {
                                    val trimmed = v.trim()
                                    if (trimmed.startsWith("[")) {
                                        val arr = JSONArray(trimmed)
                                        for (i in 0 until arr.length()) {
                                            set.add(arr.getString(i))
                                        }
                                    } else {
                                        val cleaned = trimmed.removeSurrounding("[", "]")
                                        cleaned.split(",").map { it.trim().removeSurrounding("\"") }.filter { it.isNotEmpty() }.forEach { set.add(it) }
                                    }
                                    subEditor.putStringSet(k, set)
                                } catch (e: Exception) {
                                    Log.w(TAG, "Failed to parse hidden_subjects_set; resetting to empty", e)
                                    subEditor.putStringSet(k, emptySet())
                                }
                            } else {
                                subEditor.putString(k, v)
                            }
                        }
                        is Number -> subEditor.putLong(k, v.toLong())
                    }
                }
                subEditor.putBoolean("subjects_seeded_by_onboarding", false)
                subEditor.commit()
                SubjectTagManager.invalidateCache()
            } else {
                val subPrefs = context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE)
                if (subPrefs.getBoolean("subjects_seeded_by_onboarding", false)) {
                    subPrefs.edit().putBoolean("subjects_seeded_by_onboarding", false).commit()
                }
                SubjectTagManager.invalidateCache()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore subject tags from backup JSON", e)
        }
    }

    private fun putExamCountdowns(json: JSONObject) {
        try {
            val examPrefs = context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE)
            val raw = examPrefs.getString("exams_list_json", "[]") ?: "[]"
            json.put("exam_countdowns_json", raw)
            json.put("__exam_countdowns_data__", raw)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to serialize exam countdowns into backup JSON", e)
        }
    }

    private fun restoreExamCountdowns(importedJsonObject: JSONObject) {
        try {
            val raw = if (importedJsonObject.has("exam_countdowns_json")) {
                importedJsonObject.optString("exam_countdowns_json")
            } else if (importedJsonObject.has("__exam_countdowns_data__")) {
                importedJsonObject.optString("__exam_countdowns_data__")
            } else {
                ""
            }
            if (raw.isNotEmpty()) {
                val examPrefs = context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE)
                examPrefs.edit().putString("exams_list_json", raw).commit()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to restore exam countdowns from backup JSON", e)
        }
    }

    private fun getSafetyBackupsDir(): File {
        val dir = File(context.filesDir, "safety_backups")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun getPreAuthSafetyFile(): File = File(context.filesDir, "pre_auth_safety_snapshot.dat")

    fun hasLocalStudyData(): Boolean {
        try {
            val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val hasStudyKeys = sharedPrefs.all.keys.any { it.endsWith("_focus_total") && sharedPrefs.safeLong(it, 0L) > 0L }
            val accumulated = sharedPrefs.getLong("accumulatedStudy", 0L) > 0L
            val timelineEntries = TimelineLogger.load(context)
            return hasStudyKeys || accumulated || timelineEntries.isNotEmpty()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to inspect local study data", e)
            return false
        }
    }

    private fun putSharedPrefsIntoJson(
        sharedPrefs: android.content.SharedPreferences,
        json: JSONObject,
        excludedKeys: Set<String> = emptySet(),
        excludedPrefixes: List<String> = emptyList()
    ) {
        for ((key, value) in sharedPrefs.all) {
            if (key in excludedKeys || excludedPrefixes.any { key.startsWith(it) }) continue
            if (value is Set<*>) {
                json.put(key, org.json.JSONArray(value.toList()))
            } else {
                json.put(key, value)
            }
        }
    }

    fun createPreAuthSafetySnapshot(tag: String = "pre_auth"): File? {
        return try {
            val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val json = JSONObject()
            putSharedPrefsIntoJson(sharedPrefs, json)
            putTimeline(json)
            putSubjectTags(json)
            putExamCountdowns(json)
            val now = System.currentTimeMillis()
            json.put("schema_version", 2)
            json.put("snapshot_tag", tag)
            json.put("backup_created_at", now)
            json.put("last_modified_timestamp", getLastModifiedTimestamp())

            val jsonStr = json.toString()

            // 1. Write current pre-auth safety snapshot
            val safetyFile = getPreAuthSafetyFile()
            safetyFile.writeText(jsonStr)

            // 2. Also save into rolling safety_backups directory
            val backupsDir = getSafetyBackupsDir()
            val timestampedFile = File(backupsDir, "safety_backup_${tag}_${now}.dat")
            timestampedFile.writeText(jsonStr)

            // Prune safety backups older than 30 days, while ALWAYS keeping the most recent files
            val thirtyDaysAgo = now - (30L * 24 * 60 * 60 * 1000L)
            val files = backupsDir.listFiles { f -> f.name.startsWith("safety_backup_") && f.name.endsWith(".dat") }
            if (files != null && files.isNotEmpty()) {
                files.sortBy { it.lastModified() }
                // Always keep at least the 3 newest snapshots regardless of age
                val filesToConsider = files.dropLast(3)
                for (f in filesToConsider) {
                    if (f.lastModified() < thirtyDaysAgo || files.size > 20) {
                        f.delete()
                    }
                }
            }
            safetyFile
        } catch (e: Exception) {
            android.util.Log.e("BackupManager", "Failed to create pre-auth safety snapshot", e)
            null
        }
    }

    fun runSilentAutoBackup() {
        try {
            val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val json = JSONObject()
            putSharedPrefsIntoJson(sharedPrefs, json)
            putTimeline(json)
            putSubjectTags(json)
            putExamCountdowns(json)
            val targetFile = getBackupFile()
            val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
            tmpFile.writeText(json.toString())
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Silent auto-backup failed", e)
        }
    }

    fun triggerAutoRestoreIfPresent() {
        val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        if (hasLocalStudyData()) return

        try {
            val file = getBackupFile()
            if (!file.exists()) return

            val jsonString = file.readText()
            val importedJsonObject = JSONObject(jsonString)
            val editor = sharedPrefs.edit()
            sanitizeAndBuildPreferences(importedJsonObject, editor)
            editor.apply()
            restoreTimeline(importedJsonObject)
            restoreSubjectTags(importedJsonObject)
            restoreExamCountdowns(importedJsonObject)
        } catch (e: Exception) {
            Log.w(TAG, "Auto-restore from local backup file failed", e)
        }
    }

    data class BackupMetadata(
        val schemaVersion: Int,
        val backupCreatedAt: Long,
        val lastModifiedTimestamp: Long,
        val entryCount: Int,
        val subjectCount: Int = 0,
        val goalCount: Int = 0
    )

    fun getLastModifiedTimestamp(): Long {
        val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val prefTs = sharedPrefs.getLong("last_data_modified_timestamp", 0L)
        val timelineLastTs = TimelineLogger.load(context).maxOfOrNull { it.timestamp } ?: 0L
        return maxOf(prefTs, timelineLastTs)
    }

    fun markDataModified() {
        val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        sharedPrefs.edit().putLong("last_data_modified_timestamp", System.currentTimeMillis()).apply()
    }

    fun inspectBackupMetadata(uri: Uri): BackupMetadata? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val jsonString = BufferedReader(InputStreamReader(stream)).readText()
                val json = JSONObject(jsonString)
                val schemaVer = json.optInt("schema_version", 1)
                val createdAt = json.optLong("backup_created_at", 0L)
                val lastMod = json.optLong("last_modified_timestamp", createdAt)
                val timelineRaw = json.optString("focus_timeline", "")
                val entryCount = if (timelineRaw.isNotEmpty()) parseTimelineJson(timelineRaw).size else 0

                val goalCount = runCatching {
                    val raw = json.opt("session_goals_json")
                    when (raw) {
                        is JSONArray -> raw.length()
                        is String -> if (raw.isNotBlank()) JSONArray(raw).length() else 0
                        else -> 0
                    }
                }.getOrDefault(0)

                val subjectCount = runCatching {
                    val subObj = json.optJSONObject("subject_tags_data")
                    val raw = subObj?.opt("custom_subjects_json") ?: json.opt("custom_subjects_json")
                    when (raw) {
                        is JSONArray -> raw.length()
                        is String -> if (raw.isNotBlank()) JSONArray(raw).length() else 0
                        else -> 0
                    }
                }.getOrDefault(0)

                BackupMetadata(
                    schemaVersion = schemaVer,
                    backupCreatedAt = if (createdAt > 0L) createdAt else System.currentTimeMillis(),
                    lastModifiedTimestamp = if (lastMod > 0L) lastMod else createdAt,
                    entryCount = entryCount,
                    subjectCount = subjectCount,
                    goalCount = goalCount
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to inspect backup metadata for $uri", e)
            null
        }
    }

    fun exportDataToJSON(uri: Uri): Boolean {
        try {
            val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val json = JSONObject()
            val excludedExportKeys = setOf("active_room_json", "last_joined_room_json", "user_created_rooms_json", "dev_mock_active", "dev_mock_rooms_json")
            putSharedPrefsIntoJson(sharedPrefs, json, excludedExportKeys, listOf("dev_mock_members_"))
            putTimeline(json)
            putSubjectTags(json)
            putExamCountdowns(json)
            val now = System.currentTimeMillis()
            val lastMod = getLastModifiedTimestamp()
            json.put("schema_version", 2)
            json.put("backup_created_at", now)
            json.put("last_modified_timestamp", maxOf(lastMod, now))

            val outputStream = context.contentResolver.openOutputStream(uri, "w")
                ?: return false
            outputStream.use { stream ->
                stream.write(json.toString().toByteArray(Charsets.UTF_8))
                stream.flush()
            }
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to export backup JSON to $uri", e)
        }
        return false
    }

    fun importDataFromJSON(uri: Uri, allowCloudSync: Boolean = true): Boolean {
        val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                val jsonString = BufferedReader(InputStreamReader(inputStream)).readText()
                val importedJsonObject = JSONObject(jsonString)
                val editor = sharedPrefs.edit()
                editor.clear()
                sanitizeAndBuildPreferences(importedJsonObject, editor)

                val importedLastMod = importedJsonObject.optLong("last_modified_timestamp",
                    importedJsonObject.optLong("backup_created_at", System.currentTimeMillis()))
                editor.putLong("last_data_modified_timestamp", importedLastMod)

                val committed = editor.commit() // Synchronous commit to ensure immediate UI update
                restoreTimeline(importedJsonObject)
                restoreSubjectTags(importedJsonObject)
                restoreExamCountdowns(importedJsonObject)
                val importedGoalSecs = StatsEngine.getDailyGoalSecs(sharedPrefs)
                GoalHistoryManager.setDailyGoal(context, importedGoalSecs)
                StatsEngine(context).sanitizeAndHealHistoricalTotals()
                runSilentAutoBackup()

                if (allowCloudSync && AuthManager.isLoggedIn(context)) {
                    // Safe async sync check handled by caller or background worker
                    CoroutineScope(Dispatchers.IO).launch {
                        val res = CloudSyncManager.syncWithConflictCheck(context)
                        if (res is CloudSyncManager.SyncCheckResult.Conflict) {
                            android.util.Log.w("BackupManager", "Post-import cloud sync skipped due to newer cloud data (cloudTs=${res.cloudTimestamp}, localTs=${res.localTimestamp})")
                        }
                    }
                }

                return committed
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to import backup JSON from $uri", e)
        }
        return false
    }

    private val intPrefKeys get() = SyncPrefSchema.INT_PREF_KEYS
    private val stringPrefKeys get() = SyncPrefSchema.STRING_PREF_KEYS
    private val stringSetPrefKeys get() = SyncPrefSchema.STRING_SET_PREF_KEYS

    private fun sanitizeAndBuildPreferences(sourceJson: JSONObject, editor: android.content.SharedPreferences.Editor) {
        val keys = sourceJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            when (key) {
                "timerState" -> editor.putString(key, "IDLE")
                "pre_pause_state", "prePauseState" -> editor.putString("pre_pause_state", "STUDYING")
                "focus_timeline", "subject_tags_data", "__subject_tags_data__", "exam_countdowns_json", "__exam_countdowns_data__" -> {
                    // Restored via separate stores (TimelineLogger, SubjectTagManager, ExamCountdownManager), not StudyTimerPrefs.
                }
                "accumulatedStudy", "currentBreakSeconds", "lastTimestamp", "focus_remaining_secs", "streak_last_calculated" -> {
                    // Never resurrect an in-flight session from a backup; streak is recomputed on next stats open.
                }
                "active_room_json", "last_joined_room_json", "user_created_rooms_json", "dev_mock_active", "dev_mock_rooms_json" -> {
                    // Study Room keys ignored while feature is disabled/deferred
                }
                else -> {
                    if (key in stringSetPrefKeys) {
                        val set = HashSet<String>()
                        when (val rawVal = sourceJson.get(key)) {
                            is JSONArray -> {
                                for (i in 0 until rawVal.length()) {
                                    val s = rawVal.optString(i)
                                    if (s.isNotBlank()) set.add(s)
                                }
                            }
                            is String -> {
                                val trimmed = rawVal.trim()
                                if (trimmed.startsWith("[")) {
                                    runCatching {
                                        val arr = JSONArray(trimmed)
                                        for (i in 0 until arr.length()) {
                                            val s = arr.optString(i)
                                            if (s.isNotBlank()) set.add(s)
                                        }
                                    }
                                } else {
                                    trimmed.removeSurrounding("[", "]")
                                        .split(",")
                                        .map { it.trim().removeSurrounding("\"").removeSurrounding("'") }
                                        .filter { it.isNotEmpty() }
                                        .forEach { set.add(it) }
                                }
                            }
                        }
                        editor.remove(key)
                        editor.putStringSet(key, set)
                    } else {
                        when (val value = sourceJson.get(key)) {
                            is Number -> {
                                if (key in intPrefKeys) {
                                    editor.putInt(key, value.toInt())
                                } else if (key in SyncPrefSchema.FLOAT_PREF_KEYS || value is Double || value is Float) {
                                    editor.putFloat(key, value.toFloat())
                                } else if (key in stringPrefKeys) {
                                    editor.putString(key, value.toString())
                                } else {
                                    editor.putLong(key, value.toLong())
                                }
                            }
                            is String -> editor.putString(key, value)
                            is Boolean -> editor.putBoolean(key, value)
                            is JSONArray -> editor.putString(key, value.toString())
                            is JSONObject -> editor.putString(key, value.toString())
                        }
                    }
                }
            }
        }
        editor.putString("timerState", "IDLE")
        editor.putString("pre_pause_state", "STUDYING")
        editor.putLong("accumulatedStudy", 0L)
        editor.putLong("currentBreakSeconds", 0L)
        editor.putLong("lastTimestamp", 0L)
        editor.putLong("focus_remaining_secs", 0L)
    }

    enum class AppInstallState {
        FIRST_INSTALL,
        APP_UPDATE,
        SAME_VERSION
    }

    /**
     * Verifies whether the app is on a fresh installation, an update from a previous version,
     * or a normal app start. Ensures data integrity and prevents duplicate backup entries.
     */
    fun verifyAppVersionAndMigrate(): AppInstallState {
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val currentVersionCode = try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pInfo)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read package version code; defaulting to 1", e)
            1L
        }

        val lastRunVersion = prefs.safeLong("last_run_version_code", -1L)

        val installState = when {
            lastRunVersion == -1L -> AppInstallState.FIRST_INSTALL
            lastRunVersion < currentVersionCode -> AppInstallState.APP_UPDATE
            else -> AppInstallState.SAME_VERSION
        }

        if (installState == AppInstallState.APP_UPDATE) {
            // Perform non-destructive migration & reconciliation on update only when timer is IDLE
            val isTimerActive = (prefs.safeString("timerState", "IDLE") ?: "IDLE") != "IDLE" || prefs.safeLong("accumulatedStudy", 0L) > 0L
            val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            if (!isTimerActive) {
                TimelineLogger.reconcileSubjectDurationsFromTimeline(context, todayStr)
                StatsEngine(context).reconcileDayTotals(todayStr)
            }
        }

        prefs.edit().putLong("last_run_version_code", currentVersionCode).apply()
        return installState
    }
}
