package com.madeby.JAI

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object CloudSyncManager {
    private const val TAG = "CloudSyncManager"
    private val syncMutex = Mutex()

    private val TRANSIENT_SYNC_KEYS = setOf(
        "accumulatedStudy",
        "currentBreakSeconds",
        "lastTimestamp",
        "timerState",
        "pre_pause_state",
        "prePauseState",
        "focus_remaining_secs",
        "break_remaining_secs",
        "break_countdown_secs",
        "active_session_date_str",
        "streak_last_calculated",
        "pomo_overtime_alerted",
        "pomo_grace_realloc_pending",
        "pending_inactivity_check",
        // Study Room keys (feature deferred/disabled in v1)
        "active_room_json",
        "last_joined_room_json",
        "user_created_rooms_json",
        "dev_mock_active",
        "dev_mock_rooms_json",
        "timeline_logs"
    )

    data class CloudRecordMetadata(
        val userId: String,
        val updatedAt: Long,
        val lastModifiedTimestamp: Long,
        val schemaVersion: Int,
        val userName: String,
        val profileImageUri: String
    )

    sealed class SyncCheckResult {
        object UpToDate : SyncCheckResult()
        object Success : SyncCheckResult()
        data class Conflict(val localTimestamp: Long, val cloudTimestamp: Long, val cloudRecord: JSONObject) : SyncCheckResult()
        object NotLoggedIn : SyncCheckResult()
        data class Error(val message: String) : SyncCheckResult()
    }

    data class SyncResult(
        val isSuccess: Boolean,
        val errorMessage: String? = null,
        val isUnauthenticated: Boolean = false
    )

    fun pruneLargePrefsData(prefsJson: JSONObject, maxAllowedLen: Int = 45000) {
        CloudSyncMergeEngine.pruneLargePrefsData(prefsJson, maxAllowedLen)
    }

    fun resolveAuthToken(context: Context, anonKey: String): String {
        return CloudSyncApiClient.resolveAuthToken(context, anonKey)
    }

    /**
     * Lightweight check that fetches only timestamp columns (~60 bytes) instead of the full
     * prefs_data blob, so routine foreground sync checks avoid unnecessary egress.
     * Returns max(last_modified_timestamp, updated_at), or null if no direct user_id row exists.
     */
    suspend fun fetchRemoteTimestampOnly(context: Context): Long? = withContext(Dispatchers.IO) {
        CloudSyncApiClient.fetchRemoteTimestampOnly(context)
    }

    suspend fun fetchRemoteMetadata(context: Context): Pair<CloudRecordMetadata?, JSONObject?> = withContext(Dispatchers.IO) {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)

        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isNullOrBlank()) {
            return@withContext Pair(null, null)
        }

        try {
            val record = CloudSyncApiClient.fetchSyncRecordWithEmailFallback(
                context = context,
                supabaseUrl = supabaseUrl,
                anonKey = anonKey,
                userId = userId,
                timeoutMs = 8000
            )
            if (record != null) {
                val updatedAt = record.optLong("updated_at", 0L)
                val schemaVer = record.optInt("schema_version", 1)
                val lastMod = record.optLong("last_modified_timestamp", updatedAt)
                val uName = record.optString("user_name", "")
                val pImg = record.optString("profile_image_uri", "")
                val meta = CloudRecordMetadata(
                    userId = userId,
                    updatedAt = updatedAt,
                    lastModifiedTimestamp = if (lastMod > 0L) lastMod else updatedAt,
                    schemaVersion = schemaVer,
                    userName = uName,
                    profileImageUri = pImg
                )
                ProfileManager.updateFromCloudRecord(context, record)
                applyAdminOverridesFromRecord(context, record)
                applyAdminUserControls(context, record)
                return@withContext Pair(meta, record)
            }
        } catch (e: Exception) {
            Log.e(TAG, "fetchRemoteMetadata error", e)
        }
        Pair(null, null)
    }

    suspend fun syncWithConflictCheck(context: Context): SyncCheckResult = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val userId = AuthManager.getUserId(context)
            if (userId.isNullOrBlank()) return@withContext SyncCheckResult.NotLoggedIn

            val localTs = BackupManager(context).getLastModifiedTimestamp()
            val (remoteMeta, rawRecord) = fetchRemoteMetadata(context)

            if (remoteMeta != null && rawRecord != null) {
                val cloudTs = maxOf(remoteMeta.lastModifiedTimestamp, remoteMeta.updatedAt)
                if (CloudSyncMergeEngine.isConflictDetected(localTs, cloudTs)) {
                    Log.w(TAG, "Cloud timestamp ($cloudTs) is newer than local ($localTs) by >${CloudSyncMergeEngine.CLOUD_CONFLICT_SKEW_TOLERANCE_MS}ms. Conflict detected.")
                    return@withContext SyncCheckResult.Conflict(localTs, cloudTs, rawRecord)
                }
            }

            val success = syncDataToCloudDetailedUnlocked(context, force = true).isSuccess
            if (success) SyncCheckResult.Success else SyncCheckResult.Error("Sync failed")
        }
    }

    suspend fun syncDataToCloudDetailed(context: Context, force: Boolean = true): SyncResult = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            syncDataToCloudDetailedUnlocked(context, force)
        }
    }

    private fun syncDataToCloudDetailedUnlocked(context: Context, force: Boolean = true): SyncResult {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)
        val isLoggedIn = AuthManager.isLoggedIn(context)

        if (!isLoggedIn || userId.isNullOrBlank()) {
            Log.w(TAG, "Cloud sync skipped: User is not signed in to a cloud account.")
            return SyncResult(isSuccess = false, errorMessage = "Please sign in with your Google account first.", isUnauthenticated = true)
        }

        if (supabaseUrl.isBlank() || anonKey.isBlank()) {
            Log.e(TAG, "Cloud sync failed: Missing Supabase URL or Anon Key in configuration.")
            return SyncResult(isSuccess = false, errorMessage = "Cloud configuration credentials missing.", isUnauthenticated = false)
        }

        if (RemoteConfigManager.isCloudSyncDisabled(context)) {
            Log.w(TAG, "Cloud sync paused by remote config.")
            return SyncResult(isSuccess = false, errorMessage = "Cloud sync is temporarily paused for maintenance.", isUnauthenticated = false)
        }

        return try {
            val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val lastSync = sharedPrefs.getLong("last_cloud_sync_timestamp", 0L)
            val lastMod = BackupManager(context).getLastModifiedTimestamp()
            val now = System.currentTimeMillis()

            if (!force && lastSync > 0L && lastMod <= lastSync && (now - lastSync) < 180_000L) {
                Log.d(TAG, "Skipping cloud sync: No data changes detected since last sync.")
                return SyncResult(isSuccess = true)
            }

            try {
                StatsEngine(context).recalculateStreak()
            } catch (e: Exception) {
                Log.w(TAG, "Non-fatal streak recalculation error before cloud sync", e)
            }

            val prefsJson = serializePrefsToJson(sharedPrefs, excludedKeys = TRANSIENT_SYNC_KEYS)
            AuthManager.getUserName(context)?.let { prefsJson.put("auth_user_name", it) }
            AuthManager.getProfileImageUri(context)?.let { prefsJson.put("auth_profile_image_uri", it) }

            val entries = TimelineLogger.load(context)
            val timelineArr = JSONArray()
            for (e in entries) {
                val obj = JSONObject()
                obj.put("t", e.timestamp)
                obj.put("s", e.state)
                e.id?.let { obj.put("id", it) }
                e.subId?.let { obj.put("subId", it) }
                e.subName?.let { obj.put("subName", it) }
                e.subColor?.let { obj.put("subColor", it) }
                timelineArr.put(obj)
            }
            val timelineJsonStr = timelineArr.toString()

            val subjectPrefs = context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE)
            val subjectPrefsJson = serializePrefsToJson(subjectPrefs, excludedKeys = emptySet())
            prefsJson.put("__subject_tags_data__", subjectPrefsJson.toString())

            val examPrefs = context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE)
            val examJsonStr = examPrefs.getString("exams_list_json", "[]") ?: "[]"
            prefsJson.put("__exam_countdowns_data__", examJsonStr)

            val isModerationPending = ProfileManager.getProfile(context).moderationStatus == ModerationStatus.PENDING_APPROVAL
            val userName = ProfileManager.getPublicDisplayName(context).trim().take(50)
            val userEmail = (AuthManager.getUserEmail(context) ?: "").trim().take(100)
            val profileImg = ProfileManager.getPublicAvatarUrl(context).trim().take(300)
            val localLastMod = BackupManager(context).getLastModifiedTimestamp()

            CloudSyncMergeEngine.pruneLargePrefsData(prefsJson, maxAllowedLen = 47000)

            val payload = JSONObject().apply {
                put("user_id", userId)
                if (!isModerationPending) {
                    put("user_name", userName)
                    put("profile_image_uri", profileImg)
                }
                put("user_email", userEmail)
                put("prefs_data", prefsJson.toString())
                put("timeline_data", timelineJsonStr)
                put("updated_at", maxOf(localLastMod, now))
            }

            val payloadString = payload.toString()
            if (payloadString.length > 5 * 1024 * 1024) {
                Log.w(TAG, "Cloud sync payload exceeds 5MB safety limit (${payloadString.length} bytes), skipping upload.")
                return SyncResult(isSuccess = false, errorMessage = "Cloud backup payload exceeds 5MB safety limit.")
            }
            Log.d(TAG, "Outgoing Cloud Sync Payload (${payloadString.length} bytes, prefs_data=${payload.getString("prefs_data").length} chars): timeline_entries=${entries.size}, updated_at=${maxOf(localLastMod, now)}")

            val upsertResult = CloudSyncApiClient.upsertUserSyncPayload(
                context = context,
                supabaseUrl = supabaseUrl,
                anonKey = anonKey,
                userId = userId,
                payload = payload,
                prefsJson = prefsJson,
                timelineArr = timelineArr
            )

            if (upsertResult.code in 200..299) {
                val lastSyncTime = System.currentTimeMillis()
                sharedPrefs.edit().putLong("last_cloud_sync_timestamp", lastSyncTime).apply()
                Log.i(TAG, "Cloud sync successfully completed for user: $userId at $lastSyncTime")
                syncLeaderboardAfterUpload(context, supabaseUrl, anonKey, userId, userName)
                SyncResult(isSuccess = true)
            } else {
                val fullErr = CloudSyncMergeEngine.parseServerErrorMessage(
                    responseBody = upsertResult.responseBody,
                    httpCode = upsertResult.code,
                    usedAnonKey = upsertResult.usedAnonKey
                )
                Log.w(TAG, "$fullErr. Raw response: ${upsertResult.responseBody}")
                SyncResult(isSuccess = false, errorMessage = fullErr)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to sync data to cloud with exception", e)
            SyncResult(isSuccess = false, errorMessage = "Network error: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    private fun serializePrefsToJson(prefs: SharedPreferences, excludedKeys: Set<String>): JSONObject {
        val json = JSONObject()
        for ((key, value) in prefs.all) {
            if (key in excludedKeys || value == null) continue
            when (value) {
                is Boolean -> json.put(key, value)
                is Int -> json.put(key, value)
                is Long -> json.put(key, value)
                is Float -> json.put(key, value.toDouble())
                is Double -> json.put(key, value)
                is Set<*> -> {
                    val arr = JSONArray()
                    for (item in value) {
                        if (item != null) arr.put(item.toString())
                    }
                    json.put(key, arr)
                }
                else -> json.put(key, value.toString())
            }
        }
        return json
    }

    private fun syncLeaderboardAfterUpload(
        context: Context,
        supabaseUrl: String,
        anonKey: String,
        userId: String,
        userName: String
    ) {
        if (!LeaderboardManager.isParticipating(context)) {
            Log.d(TAG, "Leaderboard auto-update skipped: user opted out of participation")
            return
        }
        try {
            val todayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            var effectiveSecs = LeaderboardManager.getRealTimerFocusSecondsForDate(context, todayKeyFmt).toInt()
            val remote = LeaderboardManager.fetchRemoteDailyTotal(context, userId, todayKeyFmt)
            effectiveSecs = LeaderboardManager.reconcileRemoteLeaderboardState(context, todayKeyFmt, remote, effectiveSecs)

            val publicAvatar = ProfileManager.getPublicAvatarUrl(context)
                .ifBlank { userName.firstOrNull()?.uppercaseChar()?.toString() ?: "S" }
            val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val nowIso = isoFmt.format(Date())

            val sp = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val timerState = sp.getString("timerState", "IDLE") ?: "IDLE"
            val shareLive = LeaderboardManager.isLiveStatusSharingEnabled(context)
            val isActivelyStudying = (timerState == "STUDYING") && shareLive
            val activeSub = if (isActivelyStudying) {
                val lectureSubId = if (sp.getBoolean("lecture_mode_enabled", false)) {
                    sp.getString("active_lecture_subject_id", null)
                } else {
                    null
                }
                if (!lectureSubId.isNullOrBlank()) {
                    SubjectTagManager.resolveSubject(context, lectureSubId)
                } else {
                    SubjectTagManager.getSelectedSubject(context)
                }
            } else {
                null
            }

            val lbPayload = JSONObject().apply {
                put("user_id", userId)
                put("user_name", if (userName.isNotBlank()) userName else "Student")
                put("avatar_url", publicAvatar)
                put("study_date", todayKeyFmt)
                put("total_seconds", effectiveSecs)
                put("is_studying", isActivelyStudying)
                put("current_subject", activeSub?.name?.trim()?.take(40) ?: "")
                put("subject_color", activeSub?.colorHex?.trim()?.take(10) ?: "#3b82f6")
                put("last_active_at", nowIso)
                put("updated_at", nowIso)
            }
            CloudSyncApiClient.upsertLeaderboardDailyTotal(supabaseUrl, anonKey, userId, effectiveSecs, lbPayload)
        } catch (lbEx: Exception) {
            Log.w(TAG, "Leaderboard auto-update non-fatal exception", lbEx)
        }
    }

    suspend fun syncDataToCloud(context: Context, force: Boolean = true): Boolean {
        return syncDataToCloudDetailed(context, force).isSuccess
    }

    suspend fun mergeCloudAndLocalData(context: Context, cloudRecord: JSONObject): Boolean = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            try {
                // 1. Merge Timeline Entries
                val cloudTimelineStr = cloudRecord.optString("timeline_data")
                val localTimeline = TimelineLogger.load(context)
                if (cloudTimelineStr.isNotEmpty()) {
                    val cloudEntries = parseTimelineJson(cloudTimelineStr)
                    val mergedTimeline = TimelineLogger.mergeAndDeduplicate(localTimeline, cloudEntries)
                    TimelineLogger.importRaw(context, timelineToJsonString(mergedTimeline))
                }

                // 2. Merge Preferences
                val cloudPrefsStr = cloudRecord.optString("prefs_data")
                if (cloudPrefsStr.isNotEmpty()) {
                    mergeCloudPreferences(context, cloudRecord, cloudPrefsStr)
                }

                // 3. Merge Subject Tags
                val subjectTagsStr = CloudSyncMergeEngine.extractEmbeddedField(
                    cloudRecord = cloudRecord,
                    directColumnKey = "subject_tags_data",
                    embeddedPrefsKey = "__subject_tags_data__",
                    cloudPrefsStr = cloudPrefsStr,
                    onError = { e -> Log.w(TAG, "Failed to parse embedded __subject_tags_data__", e) }
                )
                if (subjectTagsStr.isNotEmpty()) {
                    mergeSubjectTags(context, subjectTagsStr)
                }

                // 4. Merge Exam Countdowns
                val cloudExamsStr = CloudSyncMergeEngine.extractEmbeddedField(
                    cloudRecord = cloudRecord,
                    directColumnKey = "exam_countdowns_data",
                    embeddedPrefsKey = "__exam_countdowns_data__",
                    cloudPrefsStr = cloudPrefsStr,
                    onError = { e -> Log.w(TAG, "Failed to parse embedded __exam_countdowns_data__", e) }
                )
                if (cloudExamsStr.isNotEmpty() && cloudExamsStr != "[]") {
                    val examPrefs = context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE)
                    val localExamsStr = examPrefs.getString("exams_list_json", "[]") ?: "[]"
                    val mergedExams = CloudSyncMergeEngine.mergeJsonArrayById(localExamsStr, cloudExamsStr) { e ->
                        Log.w(TAG, "Failed to merge exam_countdowns_data", e)
                    }
                    if (mergedExams != null) {
                        examPrefs.edit().putString("exams_list_json", mergedExams).apply()
                    }
                }

                // 5. Mark modified and push merged result to cloud
                BackupManager(context).markDataModified()
                syncDataToCloudDetailedUnlocked(context, force = true)
                BackupManager(context).runSilentAutoBackup()
                true
            } catch (e: Exception) {
                Log.e(TAG, "Merge failed", e)
                false
            }
        }
    }

    private fun mergeCloudPreferences(context: Context, cloudRecord: JSONObject, cloudPrefsStr: String) {
        val cloudPrefs = JSONObject(cloudPrefsStr)
        val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val editor = sharedPrefs.edit()
        val keys = cloudPrefs.keys()
        val timelineEntries = TimelineLogger.load(context)
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayStr = sdf.format(Date())
        val localTimerState = sharedPrefs.safeString("timerState", "IDLE") ?: "IDLE"
        val localAccumulatedStudy = sharedPrefs.safeLong("accumulatedStudy", 0L)
        val localCurrentBreak = sharedPrefs.safeLong("currentBreakSeconds", 0L)
        val hasActiveLocalSession = localTimerState != "IDLE" || localAccumulatedStudy > 0L || localCurrentBreak > 0L
        val timelineDates = timelineEntries.map { sdf.format(Date(it.timestamp)) }.toSet()
        var pendingCloudGoal: Long? = null

        while (keys.hasNext()) {
            val k = keys.next()
            when {
                k == "timerState" -> if (!hasActiveLocalSession) editor.putString(k, "IDLE")
                k == "pre_pause_state" || k == "prePauseState" -> if (!hasActiveLocalSession) editor.putString("pre_pause_state", "STUDYING")
                k in listOf("accumulatedStudy", "currentBreakSeconds", "lastTimestamp", "focus_remaining_secs", "__subject_tags_data__", "__exam_countdowns_data__", "__user_profile__") -> Unit
                k.endsWith("_focus_total") || k.endsWith("_break_total") -> {
                    val isFocus = k.endsWith("_focus_total")
                    val dateStr = if (isFocus) k.removeSuffix("_focus_total") else k.removeSuffix("_break_total")
                    if (dateStr == todayStr && hasActiveLocalSession) {
                        // Never overwrite today's committed total from closed timeline blocks while an active
                        // session (STUDYING, BREAK, or PAUSED) still holds pre-break/pre-pause time in accumulatedStudy.
                        continue
                    }
                    val localVal = sharedPrefs.safeLong(k, 0L)
                    val cloudVal = cloudPrefs.optLong(k, 0L)
                    val prefVal = maxOf(localVal, cloudVal)
                    val (sessions, breaks) = if (timelineDates.contains(dateStr)) {
                        StatsEngine(context).dayBlocks(dateStr, timelineEntries)
                    } else {
                        emptyList<BlockInfo>() to emptyList<BlockInfo>()
                    }
                    val hasClosedBlock = if (isFocus) sessions.any { !it.running } else breaks.any { !it.running }
                    if (hasClosedBlock) {
                        val derivedVal = if (isFocus) sessions.filter { !it.running }.sumOf { it.secs } else breaks.filter { !it.running }.sumOf { it.secs }
                        editor.putLong(k, derivedVal)
                    } else {
                        editor.putLong(k, prefVal)
                    }
                }
                k == "session_goals_json" -> {
                    val localGoals = sharedPrefs.safeString("session_goals_json", "[]") ?: "[]"
                    val cloudGoals = cloudPrefs.optString("session_goals_json", "[]")
                    val merged = CloudSyncMergeEngine.mergeJsonArrayById(localGoals, cloudGoals) { e ->
                        Log.w(TAG, "Failed to merge session_goals_json", e)
                    }
                    if (merged != null) editor.putString("session_goals_json", merged)
                }
                k.endsWith("_planner_snapshot") -> {
                    if (!sharedPrefs.contains(k) || sharedPrefs.safeString(k, "[]") == "[]") {
                        editor.putString(k, cloudPrefs.optString(k, "[]"))
                    }
                }
                k == "daily_goal_history_json" -> {
                    val localHist = sharedPrefs.safeString("daily_goal_history_json", "[]") ?: "[]"
                    val cloudHist = cloudPrefs.optString("daily_goal_history_json", "[]")
                    if (cloudHist.isNotBlank() && cloudHist != "[]") {
                        editor.putString("daily_goal_history_json", GoalHistoryManager.mergeCloudHistory(localHist, cloudHist))
                    }
                }
                k == "daily_goal_durations_json" -> {
                    val localDur = sharedPrefs.safeString("daily_goal_durations_json", "{}") ?: "{}"
                    val cloudDur = cloudPrefs.optString("daily_goal_durations_json", "{}")
                    val merged = CloudSyncMergeEngine.mergeNestedMaxLongMaps(localDur, cloudDur) { e ->
                        Log.w(TAG, "Failed to merge daily_goal_durations_json", e)
                    }
                    if (merged != null) editor.putString("daily_goal_durations_json", merged)
                }
                k == "daily_goal_secs" -> {
                    val localGoal = sharedPrefs.safeLong("daily_goal_secs", 0L)
                    val cloudGoal = cloudPrefs.optLong("daily_goal_secs", 0L)
                    if (cloudGoal > 0L && (localGoal <= 0L || cloudGoal > localGoal)) {
                        pendingCloudGoal = cloudGoal
                    }
                }
                !sharedPrefs.contains(k) -> {
                    applyTypedCloudPref(editor, sharedPrefs, k, cloudPrefs.get(k))
                }
            }
        }
        editor.apply()
        if (pendingCloudGoal != null) {
            GoalHistoryManager.setDailyGoal(context, pendingCloudGoal)
        }

        try {
            val pObj = JSONObject(cloudPrefsStr)
            var profileObj: JSONObject? = pObj.optJSONObject("__user_profile__")
            if (profileObj == null && pObj.has("__user_profile__")) {
                val rawProfileStr = pObj.optString("__user_profile__", "")
                if (rawProfileStr.isNotBlank() && rawProfileStr != "null") {
                    profileObj = JSONObject(rawProfileStr)
                }
            }
            if (profileObj != null) {
                ProfileManager.updateFromCloudJson(context, profileObj)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse __user_profile__ during cloud merge", e)
        }

        ProfileManager.updateFromCloudRecord(context, cloudRecord)
        applyAdminOverridesFromRecord(context, cloudRecord)
        applyAdminUserControls(context, cloudRecord)
        val cloudName = if (cloudRecord.has("user_name") && cloudRecord.optString("user_name").isNotBlank() && cloudRecord.optString("user_name") != "Student") {
            cloudRecord.optString("user_name")
        } else {
            ProfileManager.getEffectiveDisplayName(context)
        }
        if (cloudName.isNotBlank() && cloudName != "Student" && cloudName != "null") {
            AuthManager.updateUserName(context, cloudName.trim().take(50))
        }
    }

    private fun applyAdminUserControls(context: Context, record: JSONObject) {
        try {
            val resetAt = record.optLong("admin_streak_reset_at", 0L)
            if (resetAt > 0L) {
                val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                val lastApplied = prefs.getLong("__last_admin_streak_reset_at__", 0L)
                if (resetAt > lastApplied) {
                    prefs.edit()
                        .putInt("current_streak", 0)
                        .putLong("__last_admin_streak_reset_at__", resetAt)
                        .apply()
                }
            }

            val forceLogoutBefore = record.optLong("force_logout_before", 0L)
            if (forceLogoutBefore > 0L && AuthManager.isLoggedIn(context) && !AuthManager.isGuest(context)) {
                val loginTs = AuthManager.getLoginTimestamp(context)
                if (loginTs == 0L || forceLogoutBefore > loginTs) {
                    Log.w(TAG, "Force logout triggered by admin (force_logout_before=$forceLogoutBefore, loginTs=$loginTs)")
                    AuthManager.logout(context, createSafetySnapshot = true)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Non-fatal: failed to apply admin user controls", e)
        }
    }

    private fun applyAdminOverridesFromRecord(context: Context, record: JSONObject) {
        try {
            val raw = record.opt("admin_subject_overrides") ?: return
            val obj = when (raw) {
                is JSONObject -> raw
                is String -> if (raw.isNotBlank() && raw != "null" && raw != "{}") JSONObject(raw) else null
                else -> null
            } ?: return
            SubjectTagManager.applyAdminSubjectOverrides(context, obj)
        } catch (e: Exception) {
            Log.w(TAG, "Non-fatal: failed to apply admin_subject_overrides", e)
        }
    }

    private fun applyTypedCloudPref(
        editor: SharedPreferences.Editor,
        sharedPrefs: SharedPreferences,
        key: String,
        value: Any
    ) {
        when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is Number -> {
                val existing = sharedPrefs.all[key]
                when {
                    existing is Int || key in SyncPrefSchema.INT_PREF_KEYS || key.startsWith("submissions_count_") ->
                        editor.putInt(key, value.toInt())
                    existing is Float || key in SyncPrefSchema.FLOAT_PREF_KEYS || value is Double || value is Float ->
                        editor.putFloat(key, value.toFloat())
                    existing is Long -> editor.putLong(key, value.toLong())
                    key in SyncPrefSchema.STRING_PREF_KEYS -> editor.putString(key, value.toString())
                    else -> editor.putLong(key, value.toLong())
                }
            }
            is String -> {
                if (key in SyncPrefSchema.STRING_SET_PREF_KEYS) {
                    editor.putStringSet(key, CloudSyncMergeEngine.parseHiddenSubjects(value))
                } else {
                    editor.putString(key, value)
                }
            }
            is JSONArray -> {
                if (key in SyncPrefSchema.STRING_SET_PREF_KEYS) {
                    editor.putStringSet(key, CloudSyncMergeEngine.parseHiddenSubjects(value))
                } else {
                    editor.putString(key, value.toString())
                }
            }
            is JSONObject -> editor.putString(key, value.toString())
        }
    }

    private fun mergeSubjectTags(context: Context, subjectTagsStr: String) {
        val subPrefs = context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE)
        val subEditor = subPrefs.edit()
        val cloudSubObj = JSONObject(subjectTagsStr)

        val wasSeededOnly = subPrefs.getBoolean("subjects_seeded_by_onboarding", false)
        val cloudHasSubjects = cloudSubObj.has("custom_subjects_json") || cloudSubObj.has("hidden_subjects_set")
        val replaceSeededWithCloud = wasSeededOnly && cloudHasSubjects

        if (cloudSubObj.has("custom_subjects_json")) {
            val localCustom = if (replaceSeededWithCloud) "[]" else (subPrefs.getString("custom_subjects_json", "[]") ?: "[]")
            val cloudCustom = cloudSubObj.optString("custom_subjects_json", "[]")
            val merged = CloudSyncMergeEngine.mergeJsonArrayById(localCustom, cloudCustom) { e ->
                Log.w(TAG, "Failed to merge custom_subjects_json", e)
            }
            if (merged != null) subEditor.putString("custom_subjects_json", merged)
        }

        if (cloudSubObj.has("hidden_subjects_set")) {
            val localHidden = if (replaceSeededWithCloud) {
                emptySet()
            } else {
                try {
                    subPrefs.getStringSet("hidden_subjects_set", emptySet()) ?: emptySet()
                } catch (e: ClassCastException) {
                    Log.w(TAG, "hidden_subjects_set stored as String instead of StringSet; recovering", e)
                    val raw = runCatching { subPrefs.getString("hidden_subjects_set", null) }.getOrNull()
                    AppBlockerManager.parseStringSet(raw)
                }
            }
            val mergedHidden = HashSet(localHidden)
            mergedHidden.addAll(CloudSyncMergeEngine.parseHiddenSubjects(cloudSubObj.get("hidden_subjects_set")))
            subEditor.putStringSet("hidden_subjects_set", mergedHidden)
        }
        if (replaceSeededWithCloud) {
            subEditor.putBoolean("subjects_seeded_by_onboarding", false)
        }

        for (durKey in listOf("subject_durations_json", "daily_subject_durations_json", "daily_subject_break_durations_json")) {
            if (cloudSubObj.has(durKey)) {
                val localDurStr = subPrefs.getString(durKey, "{}") ?: "{}"
                val cloudDurStr = cloudSubObj.optString(durKey, "{}")
                val merged = CloudSyncMergeEngine.mergeMixedDurationMaps(localDurStr, cloudDurStr) { e ->
                    Log.w(TAG, "Failed to merge $durKey", e)
                }
                if (merged != null) subEditor.putString(durKey, merged)
            }
        }

        if (cloudSubObj.has("subject_subtopics_json")) {
            val localSubTopicsStr = subPrefs.getString("subject_subtopics_json", "{}") ?: "{}"
            val cloudSubTopicsStr = cloudSubObj.optString("subject_subtopics_json", "{}")
            val merged = CloudSyncMergeEngine.mergeSubjectSubtopics(localSubTopicsStr, cloudSubTopicsStr) { e ->
                Log.w(TAG, "Failed to merge subject_subtopics_json", e)
            }
            if (merged != null) subEditor.putString("subject_subtopics_json", merged)
        }

        if (cloudSubObj.has("subject_subtopic_study_time_json")) {
            val localTotalsStr = subPrefs.getString("subject_subtopic_study_time_json", "{}") ?: "{}"
            val cloudTotalsStr = cloudSubObj.optString("subject_subtopic_study_time_json", "{}")
            val merged = CloudSyncMergeEngine.mergeNestedMaxLongMaps(localTotalsStr, cloudTotalsStr) { e ->
                Log.w(TAG, "Failed to merge subject_subtopic_study_time_json", e)
            }
            if (merged != null) subEditor.putString("subject_subtopic_study_time_json", merged)
        }

        if (cloudSubObj.has("daily_subtopic_durations_json")) {
            val localDailyStr = subPrefs.getString("daily_subtopic_durations_json", "{}") ?: "{}"
            val cloudDailyStr = cloudSubObj.optString("daily_subtopic_durations_json", "{}")
            val merged = CloudSyncMergeEngine.mergeDailySubtopicDurations(localDailyStr, cloudDailyStr) { e ->
                Log.w(TAG, "Failed to merge daily_subtopic_durations_json", e)
            }
            if (merged != null) subEditor.putString("daily_subtopic_durations_json", merged)
        }

        subEditor.commit()
        SubjectTagManager.invalidateCache()
    }

    suspend fun restoreDataFromCloud(context: Context): Boolean = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            restoreDataFromCloudUnlocked(context)
        }
    }

    private fun restoreDataFromCloudUnlocked(context: Context): Boolean {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)

        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isNullOrBlank()) {
            return false
        }

        try {
            BackupManager(context).createPreAuthSafetySnapshot("pre_restore")
            val record = CloudSyncApiClient.fetchSyncRecordWithEmailFallback(
                context = context,
                supabaseUrl = supabaseUrl,
                anonKey = anonKey,
                userId = userId,
                timeoutMs = 10000
            ) ?: return false

            val prefsStr = record.optString("prefs_data")
            val timelineStr = record.optString("timeline_data")
            val recordUserName = record.optString("user_name")
            val recordProfileImg = record.optString("profile_image_uri")

            var finalUserName = recordUserName
            if (finalUserName.isBlank() || finalUserName == "Student" || finalUserName == "null") {
                try {
                    val pObj = JSONObject(prefsStr)
                    val profileObj = pObj.optJSONObject("__user_profile__")
                    if (profileObj != null) {
                        ProfileManager.updateFromCloudJson(context, profileObj)
                    }
                    val customName = profileObj?.optString("displayName", "") ?: ""
                    if (customName.isNotBlank() && customName != "null") {
                        finalUserName = customName
                    } else {
                        val authName = pObj.optString("auth_user_name", "")
                        if (authName.isNotBlank()) finalUserName = authName
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to extract fallback displayName from prefs_data", e)
                }
            }

            // Parse cloud JSON before clearing local preferences so malformed data never wipes local state
            val prefsObj = if (prefsStr.isNotEmpty()) JSONObject(prefsStr) else null
            val subjectTagsStr = CloudSyncMergeEngine.extractEmbeddedField(
                cloudRecord = record,
                directColumnKey = "subject_tags_data",
                embeddedPrefsKey = "__subject_tags_data__",
                cloudPrefsStr = prefsStr,
                onError = { e -> Log.w(TAG, "Failed to read embedded subject_tags_data on restore", e) }
            )
            val subjectTagsObj = if (subjectTagsStr.isNotEmpty()) JSONObject(subjectTagsStr) else null
            val cloudExamsStr = CloudSyncMergeEngine.extractEmbeddedField(
                cloudRecord = record,
                directColumnKey = "exam_countdowns_data",
                embeddedPrefsKey = "__exam_countdowns_data__",
                cloudPrefsStr = prefsStr,
                onError = { e -> Log.w(TAG, "Failed to read embedded exam_countdowns_data on restore", e) }
            )

            if (prefsObj == null && subjectTagsObj == null && timelineStr.isEmpty() && cloudExamsStr.isEmpty()) {
                return false
            }

            BackupManager(context).createPreAuthSafetySnapshot("pre_cloud_restore")

            if (finalUserName.isNotBlank() && finalUserName != "null") {
                AuthManager.updateUserName(context, finalUserName.trim().take(50))
            }
            if (recordProfileImg.isNotEmpty()) {
                AuthManager.saveProfileImageUri(context, recordProfileImg)
            }

            val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            if (prefsObj != null) {
                sharedPrefs.edit().clear().commit()
                restoreMainPrefs(context, sharedPrefs, prefsObj)
            }
            val subPrefs = context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE)
            if (subjectTagsObj != null) {
                subPrefs.edit().clear().commit()
                restoreSubjectTags(subPrefs, subjectTagsObj)
            }
            val examPrefs = context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE)
            if (cloudExamsStr.isNotEmpty() && cloudExamsStr != "[]") {
                examPrefs.edit().clear().commit()
                examPrefs.edit().putString("exams_list_json", cloudExamsStr).commit()
            }

            ProfileManager.updateFromCloudRecord(context, record)
            val effectiveAvatar = ProfileManager.getEffectiveAvatarUrl(context)
            if (effectiveAvatar.startsWith("http://") || effectiveAvatar.startsWith("https://")) {
                CoroutineScope(Dispatchers.IO).launch {
                    LocalAvatarManager.downloadAndSaveRemoteAvatar(context, effectiveAvatar)
                }
            }

            applyAdminOverridesFromRecord(context, record)
            applyAdminUserControls(context, record)

            if (timelineStr.isNotEmpty()) {
                TimelineLogger.importRaw(context, timelineStr)
            }

            StatsEngine(context).sanitizeAndHealHistoricalTotals()
            BackupManager(context).runSilentAutoBackup()
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore data from cloud", e)
        }
        return false
    }

    private fun restoreMainPrefs(context: Context, sharedPrefs: SharedPreferences, prefsObj: JSONObject) {
        val editor = sharedPrefs.edit()
        val keys = prefsObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            when (k) {
                "timerState" -> editor.putString(k, "IDLE")
                "pre_pause_state", "prePauseState" -> editor.putString("pre_pause_state", "STUDYING")
                "accumulatedStudy", "currentBreakSeconds", "lastTimestamp", "focus_remaining_secs" -> {
                    editor.putLong(k, 0L)
                }
                else -> {
                    val v = prefsObj.get(k)
                    when (v) {
                        is String -> {
                            if (k in SyncPrefSchema.STRING_SET_PREF_KEYS) {
                                val set = CloudSyncMergeEngine.parseHiddenSubjects(v)
                                editor.putStringSet(k, set)
                            } else {
                                editor.putString(k, v)
                            }
                        }
                        is JSONArray -> {
                            if (k in SyncPrefSchema.STRING_SET_PREF_KEYS) {
                                val set = CloudSyncMergeEngine.parseHiddenSubjects(v)
                                editor.putStringSet(k, set)
                            } else {
                                editor.putString(k, v.toString())
                            }
                        }
                        else -> applyTypedCloudPref(editor, sharedPrefs, k, v)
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
        val cloudName = prefsObj.optString("auth_user_name")
        if (cloudName.isNotEmpty()) {
            AuthManager.updateUserName(context, cloudName)
        }
        val cloudImg = prefsObj.optString("auth_profile_image_uri")
        if (cloudImg.isNotEmpty()) {
            AuthManager.saveProfileImageUri(context, cloudImg)
        }
        editor.commit()
        val restoredGoal = StatsEngine.getDailyGoalSecs(sharedPrefs)
        GoalHistoryManager.setDailyGoal(context, restoredGoal)

        try {
            val profileObj = prefsObj.optJSONObject("__user_profile__")
            if (profileObj != null) {
                ProfileManager.updateFromCloudJson(context, profileObj)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to restore __user_profile__ from cloud prefs", e)
        }
    }

    private fun restoreSubjectTags(subPrefs: SharedPreferences, subjectTagsObj: JSONObject) {
        val subEditor = subPrefs.edit()
        subEditor.clear()
        val subKeys = subjectTagsObj.keys()
        while (subKeys.hasNext()) {
            val k = subKeys.next()
            when (val v = subjectTagsObj.get(k)) {
                is Boolean -> subEditor.putBoolean(k, v)
                is JSONArray -> {
                    val set = HashSet<String>()
                    for (i in 0 until v.length()) {
                        set.add(v.getString(i))
                    }
                    subEditor.remove(k).putStringSet(k, set)
                }
                is String -> {
                    if (k == "hidden_subjects_set") {
                        subEditor.remove(k).putStringSet(k, CloudSyncMergeEngine.parseHiddenSubjects(v))
                    } else {
                        subEditor.putString(k, v)
                    }
                }
                is Number -> subEditor.putLong(k, v.toLong())
            }
        }
        subEditor.commit()
        SubjectTagManager.invalidateCache()
    }

    suspend fun deleteUserCloudData(context: Context): Boolean = withContext(Dispatchers.IO) {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)

        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isNullOrBlank()) {
            return@withContext true
        }

        var deletedSync = false
        try {
            BackupManager(context).createPreAuthSafetySnapshot("pre_cloud_delete")
            deletedSync = CloudSyncApiClient.deleteUserSyncRecord(context, supabaseUrl, anonKey, userId)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete user_sync_data", e)
        }

        deletedSync
    }
}
