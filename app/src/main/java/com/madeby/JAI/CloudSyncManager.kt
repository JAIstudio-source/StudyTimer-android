package com.madeby.JAI

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CloudSyncManager {
    private const val CLOUD_CONFLICT_SKEW_TOLERANCE_MS = 60_000L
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

    private val PROTECTED_PREFS_KEYS = setOf(
        "auth_user_name",
        "auth_profile_image_uri",
        "__subject_tags_data__",
        "__exam_countdowns_data__",
        "selected_subject_id",
        "daily_goal_minutes",
        "current_streak",
        "last_study_date",
        "last_modified_timestamp"
    )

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

    private fun pruneTimelineToMaxChars(timelineArr: JSONArray, maxAllowedLen: Int): String {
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

    private val refreshLock = Any()

    private fun isUsableSupabaseJwt(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        val parts = token.split(".")
        if (parts.size != 3) return false
        return try {
            val payloadBytes = android.util.Base64.decode(
                parts[1],
                android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP
            )
            val json = JSONObject(String(payloadBytes, Charsets.UTF_8))
            val iss = json.optString("iss", "")
            if (iss.contains("google", ignoreCase = true) || iss.contains("accounts.google.com", ignoreCase = true)) {
                false
            } else {
                val exp = json.optLong("exp", 0L)
                !(exp > 0L && (System.currentTimeMillis() / 1000L) >= (exp - 30L))
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun refreshAccessToken(context: Context, supabaseUrl: String, anonKey: String): String? {
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return null
        synchronized(refreshLock) {
            // Re-check in case another thread already refreshed the token while we waited
            val current = AuthManager.getAccessToken(context)?.trim()
            if (isUsableSupabaseJwt(current)) return current

            val refreshToken = AuthManager.getRefreshToken(context) ?: return null
            var conn: HttpURLConnection? = null
            return try {
                val url = URL("$supabaseUrl/auth/v1/token?grant_type=refresh_token")
                conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("apikey", anonKey)
                conn.setRequestProperty("Content-Type", "application/json")
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                conn.doOutput = true

                val body = JSONObject().put("refresh_token", refreshToken).toString()
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

                val code = conn.responseCode
                if (code in 200..299) {
                    val resp = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(resp)
                    val newAccess = json.optString("access_token").trim()
                    val newRefresh = json.optString("refresh_token").takeIf { it.isNotBlank() }
                    if (newAccess.isNotBlank()) {
                        AuthManager.saveTokens(context, newAccess, newRefresh)
                        Log.d("CloudSyncManager", "Successfully refreshed Supabase access token.")
                        newAccess
                    } else {
                        null
                    }
                } else {
                    Log.w("CloudSyncManager", "Supabase token refresh failed with HTTP $code")
                    null
                }
            } catch (e: Exception) {
                Log.w("CloudSyncManager", "Supabase token refresh error", e)
                null
            } finally {
                conn?.disconnect()
            }
        }
    }

    fun resolveAuthToken(context: Context, anonKey: String): String {
        val token = AuthManager.getAccessToken(context)?.trim()
        if (isUsableSupabaseJwt(token)) return token!!
        return refreshAccessToken(context, BuildConfig.SUPABASE_URL, anonKey) ?: anonKey
    }

    sealed class SyncCheckResult {
        object UpToDate : SyncCheckResult()
        object Success : SyncCheckResult()
        data class Conflict(val localTimestamp: Long, val cloudTimestamp: Long, val cloudRecord: JSONObject) : SyncCheckResult()
        object NotLoggedIn : SyncCheckResult()
        data class Error(val message: String) : SyncCheckResult()
    }

    /**
     * Lightweight check that fetches only timestamp columns (~60 bytes) instead of the full
     * prefs_data blob, so routine foreground sync checks avoid unnecessary egress.
     * Returns max(last_modified_timestamp, updated_at), or null if no direct user_id row exists.
     */
    suspend fun fetchRemoteTimestampOnly(context: Context): Long? = withContext(Dispatchers.IO) {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)
        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isNullOrBlank()) return@withContext null

        var conn: HttpURLConnection? = null
        try {
            var authToken = resolveAuthToken(context, anonKey)
            val encodedUserId = java.net.URLEncoder.encode(userId, "UTF-8")
            val url = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=eq.$encodedUserId&order=updated_at.desc&limit=1&select=updated_at,last_modified_timestamp")
            conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $authToken")
            conn.setRequestProperty("Accept", "application/json")
            conn.connectTimeout = 6000
            conn.readTimeout = 6000

            var code = conn.responseCode
            if (code == 401 && authToken != anonKey) {
                conn.disconnect()
                authToken = anonKey
                conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.setRequestProperty("apikey", anonKey)
                conn.setRequestProperty("Authorization", "Bearer $anonKey")
                conn.setRequestProperty("Accept", "application/json")
                conn.connectTimeout = 6000
                conn.readTimeout = 6000
                code = conn.responseCode
            }
            if (code !in 200..299) return@withContext null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            if (body.isBlank()) return@withContext null
            val arr = org.json.JSONArray(body)
            if (arr.length() == 0) return@withContext null
            val row = arr.getJSONObject(0)
            val updatedAt = row.optLong("updated_at", 0L)
            val lastMod = row.optLong("last_modified_timestamp", updatedAt)
            maxOf(if (lastMod > 0L) lastMod else updatedAt, updatedAt)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun fetchRemoteMetadata(context: Context): Pair<CloudRecordMetadata?, JSONObject?> = withContext(Dispatchers.IO) {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)

        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isNullOrBlank()) {
            return@withContext Pair(null, null)
        }

        try {
            var authToken = resolveAuthToken(context, anonKey)
            val encodedUserId = java.net.URLEncoder.encode(userId, "UTF-8")
            var queryParams = "user_id=eq.$encodedUserId&order=updated_at.desc&select=*"
            var url = URL("$supabaseUrl/rest/v1/user_sync_data?$queryParams")
            var conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $authToken")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.connectTimeout = 8000
            conn.readTimeout = 8000

            var code = conn.responseCode
            // Retry with anonKey if user token received 401
            if (code == 401 && authToken != anonKey) {
                Log.w("CloudSyncManager", "fetchRemoteMetadata received HTTP 401. Retrying with anonKey...")
                authToken = anonKey
                conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.setRequestProperty("apikey", anonKey)
                conn.setRequestProperty("Authorization", "Bearer $anonKey")
                conn.setRequestProperty("Content-Type", "application/json")
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                code = conn.responseCode
            }
            var responseStr = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else ""
            var jsonArray = if (responseStr.isNotEmpty()) org.json.JSONArray(responseStr) else org.json.JSONArray()

            // If not found by user_id, fallback to search by user_email to seamlessly link previous accounts
            val userEmail = AuthManager.getUserEmail(context)
            if (jsonArray.length() == 0 && !userEmail.isNullOrBlank() && userEmail != userId) {
                val encodedEmail = java.net.URLEncoder.encode(userEmail, "UTF-8")
                val fallbackParams = "or=(user_id.eq.$encodedEmail,user_email.eq.$encodedEmail)&order=updated_at.desc&select=*"
                val fallbackUrl = URL("$supabaseUrl/rest/v1/user_sync_data?$fallbackParams")
                val fallbackConn = fallbackUrl.openConnection() as HttpURLConnection
                fallbackConn.requestMethod = "GET"
                fallbackConn.setRequestProperty("apikey", anonKey)
                fallbackConn.setRequestProperty("Authorization", "Bearer $authToken")
                fallbackConn.setRequestProperty("Content-Type", "application/json")
                fallbackConn.connectTimeout = 8000
                fallbackConn.readTimeout = 8000
                if (fallbackConn.responseCode in 200..299) {
                    val fallbackStr = fallbackConn.inputStream.bufferedReader().use { it.readText() }
                    if (fallbackStr.isNotEmpty()) {
                        jsonArray = org.json.JSONArray(fallbackStr)
                    }
                }
            }

            if (jsonArray.length() > 0) {
                val record = jsonArray.getJSONObject(0)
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
                return@withContext Pair(meta, record)
            }
        } catch (e: Exception) {
            Log.e("CloudSyncManager", "fetchRemoteMetadata error", e)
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
                // If cloud is newer beyond clock skew tolerance (60s), raise a conflict
                if (cloudTs > localTs + CLOUD_CONFLICT_SKEW_TOLERANCE_MS) {
                    Log.w("CloudSyncManager", "Cloud timestamp ($cloudTs) is newer than local ($localTs) by >${CLOUD_CONFLICT_SKEW_TOLERANCE_MS}ms. Conflict detected.")
                    return@withContext SyncCheckResult.Conflict(localTs, cloudTs, rawRecord)
                }
            }

            val success = syncDataToCloudDetailedUnlocked(context, force = true).isSuccess
            if (success) SyncCheckResult.Success else SyncCheckResult.Error("Sync failed")
        }
    }

    data class SyncResult(
        val isSuccess: Boolean,
        val errorMessage: String? = null,
        val isUnauthenticated: Boolean = false
    )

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
            Log.w("CloudSyncManager", "Cloud sync skipped: User is not signed in to a cloud account.")
            return SyncResult(isSuccess = false, errorMessage = "Please sign in with your Google account first.", isUnauthenticated = true)
        }

        if (supabaseUrl.isBlank() || anonKey.isBlank()) {
            Log.e("CloudSyncManager", "Cloud sync failed: Missing Supabase URL or Anon Key in configuration.")
            return SyncResult(isSuccess = false, errorMessage = "Cloud configuration credentials missing.", isUnauthenticated = false)
        }

        return try {
            val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val lastSync = sharedPrefs.getLong("last_cloud_sync_timestamp", 0L)
            val lastMod = BackupManager(context).getLastModifiedTimestamp()
            val now = System.currentTimeMillis()

            // Server Load Optimization: If not a forced sync and local data hasn't changed since last sync, skip upload
            if (!force && lastSync > 0L && lastMod <= lastSync && (now - lastSync) < 180_000L) {
                Log.d("CloudSyncManager", "Skipping cloud sync: No data changes detected since last sync.")
                return SyncResult(isSuccess = true)
            }

            try {
                StatsEngine(context).recalculateStreak()
            } catch (_: Exception) {}

            val prefsJson = JSONObject()
            for ((key, value) in sharedPrefs.all) {
                if (key in TRANSIENT_SYNC_KEYS) continue
                if (value != null) {
                    when (value) {
                        is Boolean -> prefsJson.put(key, value)
                        is Int -> prefsJson.put(key, value)
                        is Long -> prefsJson.put(key, value)
                        is Float -> prefsJson.put(key, value.toDouble())
                        is Double -> prefsJson.put(key, value)
                        is Set<*> -> {
                            val arr = JSONArray()
                            for (item in value) {
                                if (item != null) arr.put(item.toString())
                            }
                            prefsJson.put(key, arr)
                        }
                        else -> prefsJson.put(key, value.toString())
                    }
                }
            }
            AuthManager.getUserName(context)?.let { prefsJson.put("auth_user_name", it) }
            AuthManager.getProfileImageUri(context)?.let { prefsJson.put("auth_profile_image_uri", it) }

            val entries = TimelineLogger.load(context)
            val timelineArr = org.json.JSONArray()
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
            val subjectPrefsJson = JSONObject()
            for ((key, value) in subjectPrefs.all) {
                if (value != null) {
                    when (value) {
                        is Boolean -> subjectPrefsJson.put(key, value)
                        is Int -> subjectPrefsJson.put(key, value)
                        is Long -> subjectPrefsJson.put(key, value)
                        is Float -> subjectPrefsJson.put(key, value.toDouble())
                        is Double -> subjectPrefsJson.put(key, value)
                        is Set<*> -> {
                            val arr = JSONArray()
                            for (item in value) {
                                if (item != null) arr.put(item.toString())
                            }
                            subjectPrefsJson.put(key, arr)
                        }
                        else -> subjectPrefsJson.put(key, value.toString())
                    }
                }
            }

            // Embed subject tags directly into prefs_data to ensure complete backup under schema
            prefsJson.put("__subject_tags_data__", subjectPrefsJson.toString())

            // Embed exam countdowns directly into prefs_data
            val examPrefs = context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE)
            val examJsonStr = examPrefs.getString("exams_list_json", "[]") ?: "[]"
            prefsJson.put("__exam_countdowns_data__", examJsonStr)

            var userName: String = ProfileManager.getEffectiveDisplayName(context).trim().take(50)
            val userEmail: String = (AuthManager.getUserEmail(context) ?: "").trim().take(100)
            val profileImg: String = ProfileManager.getEffectiveAvatarUrl(context).trim().take(300)
            val localLastMod = BackupManager(context).getLastModifiedTimestamp()

            // Keep prefs_data safely under check_payload_size limit (50,000 chars)
            pruneLargePrefsData(prefsJson, maxAllowedLen = 47000)

            // Exact schema columns: user_id, user_name, user_email, profile_image_uri, prefs_data, timeline_data, updated_at
            val payload = JSONObject()
            payload.put("user_id", userId)
            payload.put("user_name", userName)
            payload.put("user_email", userEmail)
            payload.put("profile_image_uri", profileImg)
            payload.put("prefs_data", prefsJson.toString())
            payload.put("timeline_data", timelineJsonStr)
            payload.put("updated_at", maxOf(localLastMod, now))

            var payloadString = payload.toString()
            if (payloadString.length > 5 * 1024 * 1024) {
                Log.w("CloudSyncManager", "Cloud sync payload exceeds 5MB safety limit (${payloadString.length} bytes), skipping upload.")
                return SyncResult(isSuccess = false, errorMessage = "Cloud backup payload exceeds 5MB safety limit.")
            }
            Log.d("CloudSyncManager", "Outgoing Cloud Sync Payload (${payloadString.length} bytes, prefs_data=${payload.getString("prefs_data").length} chars): timeline_entries=${entries.size}, updated_at=${maxOf(localLastMod, now)}")

            // Try Upsert POST
            var authToken = resolveAuthToken(context, anonKey)
            var url = URL("$supabaseUrl/rest/v1/user_sync_data?on_conflict=user_id")
            var conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $authToken")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Prefer", "resolution=merge-duplicates")
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.doOutput = true

            conn.outputStream.use { os ->
                os.write(payloadString.toByteArray(Charsets.UTF_8))
            }

            var code = conn.responseCode
            // HTTP 401 recovery: If user bearer token was rejected by Supabase, seamlessly retry with anonKey
            if (code == 401 && authToken != anonKey) {
                Log.w("CloudSyncManager", "Cloud sync POST received HTTP 401 with bearer token. Retrying cleanly with anonKey...")
                authToken = anonKey
                conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("apikey", anonKey)
                conn.setRequestProperty("Authorization", "Bearer $anonKey")
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("Prefer", "resolution=merge-duplicates")
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                conn.doOutput = true
                conn.outputStream.use { os ->
                    os.write(payloadString.toByteArray(Charsets.UTF_8))
                }
                code = conn.responseCode
            }
            var responseBody = try {
                if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            } catch (_: Exception) { "" }
            Log.d("CloudSyncManager", "Cloud sync POST response code: $code, response: $responseBody")

            // Auto-recovery for check_payload_size constraint: prune prefs & timeline and retry
            if (code == 400 && responseBody.contains("check_payload_size")) {
                Log.w("CloudSyncManager", "POST violated check_payload_size constraint (prefs=${payload.optString("prefs_data").length}, timeline=${payload.optString("timeline_data").length}). Pruning and retrying...")
                pruneLargePrefsData(prefsJson, maxAllowedLen = 24000)
                val prunedTimeline = pruneTimelineToMaxChars(timelineArr, maxAllowedLen = 20000)
                payload.put("prefs_data", prefsJson.toString())
                payload.put("timeline_data", prunedTimeline)
                payloadString = payload.toString()
                Log.d("CloudSyncManager", "Retrying POST with pruned payload (prefs=${payload.optString("prefs_data").length}, timeline=${prunedTimeline.length})")
                conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("apikey", anonKey)
                conn.setRequestProperty("Authorization", "Bearer $authToken")
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setRequestProperty("Prefer", "resolution=merge-duplicates")
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                conn.doOutput = true
                conn.outputStream.use { os ->
                    os.write(payloadString.toByteArray(Charsets.UTF_8))
                }
                code = conn.responseCode
                responseBody = try {
                    if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                    else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                } catch (_: Exception) { "" }
                Log.d("CloudSyncManager", "Pruned POST retry response code: $code, response: $responseBody")
            }

            // Fallback to PATCH if 403 or 409
            if (code !in 200..299) {
                val encodedUserId = java.net.URLEncoder.encode(userId, "UTF-8")
                url = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=eq.$encodedUserId")
                conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "PATCH"
                conn.setRequestProperty("apikey", anonKey)
                conn.setRequestProperty("Authorization", "Bearer $authToken")
                conn.setRequestProperty("Content-Type", "application/json")
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                conn.doOutput = true
                conn.outputStream.use { os ->
                    os.write(payloadString.toByteArray(Charsets.UTF_8))
                }
                code = conn.responseCode
                if (code == 401 && authToken != anonKey) {
                    Log.w("CloudSyncManager", "Cloud sync PATCH received HTTP 401 with bearer token. Retrying with anonKey...")
                    authToken = anonKey
                    conn = url.openConnection() as HttpURLConnection
                    conn.requestMethod = "PATCH"
                    conn.setRequestProperty("apikey", anonKey)
                    conn.setRequestProperty("Authorization", "Bearer $anonKey")
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.connectTimeout = 10000
                    conn.readTimeout = 10000
                    conn.doOutput = true
                    conn.outputStream.use { os ->
                        os.write(payloadString.toByteArray(Charsets.UTF_8))
                    }
                    code = conn.responseCode
                }
                val patchResponseBody = try {
                    if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                    else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                } catch (_: Exception) { "" }
                if (patchResponseBody.isNotBlank()) responseBody = patchResponseBody
                Log.d("CloudSyncManager", "Cloud sync PATCH fallback response code: $code, response: $patchResponseBody")
            }

            conn.disconnect()

            val success = code in 200..299
            if (success) {
                val lastSyncTime = System.currentTimeMillis()
                context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                    .edit()
                    .putLong("last_cloud_sync_timestamp", lastSyncTime)
                    .apply()
                Log.i("CloudSyncManager", "Cloud sync successfully completed for user: $userId at $lastSyncTime")

                // Auto-sync today's verified real study time to public.daily_leaderboard only if participating
                if (LeaderboardManager.isParticipating(context)) {
                    try {
                        val todayKeyFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                        var effectiveSecs = LeaderboardManager.getRealTimerFocusSecondsForDate(context, todayKeyFmt).toInt()
                        val remoteSecs = LeaderboardManager.fetchRemoteDailyTotalSeconds(context, userId, todayKeyFmt)
                        if (remoteSecs != null && remoteSecs > effectiveSecs) {
                            LeaderboardManager.reconcileRemoteAdminBonus(context, todayKeyFmt, remoteSecs)
                            effectiveSecs = LeaderboardManager.getRealTimerFocusSecondsForDate(context, todayKeyFmt).toInt()
                        }
                        
                        val publicAvatar = ProfileManager.getPublicAvatarUrl(context).ifBlank { userName.firstOrNull()?.uppercaseChar()?.toString() ?: "S" }
                        val isoFmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                            timeZone = java.util.TimeZone.getTimeZone("UTC")
                        }
                        val nowIso = isoFmt.format(java.util.Date())

                        val lbPayload = JSONObject().apply {
                            put("user_id", userId)
                            put("user_name", if (userName.isNotBlank()) userName else "Student")
                            put("avatar_url", publicAvatar)
                            put("study_date", todayKeyFmt)
                            put("total_seconds", effectiveSecs)
                            put("is_studying", false)
                            put("current_subject", "")
                            put("subject_color", "#3b82f6")
                            put("last_active_at", nowIso)
                            put("updated_at", nowIso)
                        }

                        val lbUrl = URL("$supabaseUrl/rest/v1/daily_leaderboard?on_conflict=user_id,study_date")
                        val lbConn = lbUrl.openConnection() as HttpURLConnection
                        try {
                            lbConn.requestMethod = "POST"
                            lbConn.setRequestProperty("apikey", anonKey)
                            lbConn.setRequestProperty("Authorization", "Bearer $anonKey")
                            lbConn.setRequestProperty("Content-Type", "application/json")
                            lbConn.setRequestProperty("Prefer", "resolution=merge-duplicates")
                            lbConn.connectTimeout = 8000
                            lbConn.readTimeout = 8000
                            lbConn.doOutput = true
                            lbConn.outputStream.use { os ->
                                os.write(lbPayload.toString().toByteArray(Charsets.UTF_8))
                            }
                            val lbCode = lbConn.responseCode
                            Log.d("CloudSyncManager", "Leaderboard auto-update HTTP status: $lbCode for user $userId ($effectiveSecs seconds)")
                        } finally {
                            lbConn.disconnect()
                        }
                    } catch (lbEx: Exception) {
                        Log.w("CloudSyncManager", "Leaderboard auto-update non-fatal exception", lbEx)
                    }
                } else {
                    Log.d("CloudSyncManager", "Leaderboard auto-update skipped: user opted out of participation")
                }

                SyncResult(isSuccess = true)
            } else {
                val serverMsg = try {
                    if (responseBody.isNotBlank()) {
                        val errObj = JSONObject(responseBody)
                        val m = errObj.optString("message", "")
                        val d = errObj.optString("details", "")
                        val h = errObj.optString("hint", "")
                        listOf(m, d, h).filter { it.isNotBlank() && it != "null" }.joinToString(" - ")
                    } else ""
                } catch (_: Exception) { "" }

                val fullErr = if ((code == 401 || code == 403) &&
                    authToken == anonKey &&
                    responseBody.contains("row-level security", ignoreCase = true)
                ) {
                    "Cloud sync session expired. Please sign out and sign in again to refresh your session."
                } else if (serverMsg.isNotBlank()) {
                    "Cloud sync failed: $serverMsg (Server HTTP $code)"
                } else {
                    "Cloud sync failed (Server HTTP $code)"
                }
                Log.w("CloudSyncManager", "$fullErr. Raw response: $responseBody")
                return SyncResult(isSuccess = false, errorMessage = fullErr)
            }
        } catch (e: Exception) {
            Log.e("CloudSyncManager", "Failed to sync data to cloud with exception", e)
            return SyncResult(isSuccess = false, errorMessage = "Network error: ${e.localizedMessage ?: "Unknown error"}")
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

            // 2. Merge Preferences (Keep max of totals, merge keys, merge planner goals & snapshots)
            val cloudPrefsStr = cloudRecord.optString("prefs_data")
            if (cloudPrefsStr.isNotEmpty()) {
                val cloudPrefs = JSONObject(cloudPrefsStr)
                val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                val editor = sharedPrefs.edit()
                val keys = cloudPrefs.keys()
                val intPrefKeys = SyncPrefSchema.INT_PREF_KEYS
                val stringPrefKeys = SyncPrefSchema.STRING_PREF_KEYS
                val floatPrefKeys = SyncPrefSchema.FLOAT_PREF_KEYS
                val timelineEntries = TimelineLogger.load(context)
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val timelineDates = timelineEntries.map { sdf.format(Date(it.timestamp)) }.toSet()
                var pendingCloudGoal: Long? = null

                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k == "timerState") {
                        editor.putString(k, "IDLE")
                    } else if (k == "pre_pause_state" || k == "prePauseState") {
                        editor.putString("pre_pause_state", "STUDYING")
                    } else if (k in listOf("accumulatedStudy", "currentBreakSeconds", "lastTimestamp", "focus_remaining_secs", "__subject_tags_data__", "__exam_countdowns_data__", "__user_profile__")) {
                        // Keep current local in-flight session values and internal embedding keys (handled separately below)
                    } else if (k.endsWith("_focus_total") || k.endsWith("_break_total")) {
                        val localVal = sharedPrefs.safeLong(k, 0L)
                        val cloudVal = cloudPrefs.optLong(k, 0L)
                        val prefVal = maxOf(localVal, cloudVal)
                        val isFocus = k.endsWith("_focus_total")
                        val dateStr = if (isFocus) k.removeSuffix("_focus_total") else k.removeSuffix("_break_total")

                        val (sessions, breaks) = if (timelineDates.contains(dateStr)) {
                            StatsEngine(context).dayBlocks(dateStr, timelineEntries)
                        } else {
                            emptyList<BlockInfo>() to emptyList<BlockInfo>()
                        }
                        val hasClosedBlock = if (isFocus) {
                            sessions.any { !it.running }
                        } else {
                            breaks.any { !it.running }
                        }

                        if (hasClosedBlock) {
                            val derivedVal = if (isFocus) {
                                sessions.filter { !it.running }.sumOf { it.secs }
                            } else {
                                breaks.filter { !it.running }.sumOf { it.secs }
                            }
                            editor.putLong(k, derivedVal)
                        } else {
                            editor.putLong(k, prefVal)
                        }
                    } else if (k == "session_goals_json") {
                        val localGoals = sharedPrefs.safeString("session_goals_json", "[]") ?: "[]"
                        val cloudGoals = cloudPrefs.optString("session_goals_json", "[]")
                        if ((localGoals == "[]" || localGoals.isBlank()) && cloudGoals != "[]" && cloudGoals.isNotBlank()) {
                            editor.putString("session_goals_json", cloudGoals)
                        } else if (localGoals != "[]" && cloudGoals != "[]" && cloudGoals.isNotBlank()) {
                            try {
                                val localArr = JSONArray(localGoals)
                                val cloudArr = JSONArray(cloudGoals)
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
                                editor.putString("session_goals_json", mergedArr.toString())
                            } catch (_: Exception) {}
                        }
                    } else if (k.endsWith("_planner_snapshot")) {
                        if (!sharedPrefs.contains(k) || sharedPrefs.safeString(k, "[]") == "[]") {
                            editor.putString(k, cloudPrefs.optString(k, "[]"))
                        }
                    } else if (k == "daily_goal_history_json") {
                        val localHist = sharedPrefs.safeString("daily_goal_history_json", "[]") ?: "[]"
                        val cloudHist = cloudPrefs.optString("daily_goal_history_json", "[]")
                        if (cloudHist.isNotBlank() && cloudHist != "[]") {
                            val merged = GoalHistoryManager.mergeCloudHistory(localHist, cloudHist)
                            editor.putString("daily_goal_history_json", merged)
                        }
                    } else if (k == "daily_goal_durations_json") {
                        val localDur = sharedPrefs.safeString("daily_goal_durations_json", "{}") ?: "{}"
                        val cloudDur = cloudPrefs.optString("daily_goal_durations_json", "{}")
                        if (cloudDur.isNotBlank() && cloudDur != "{}") {
                            try {
                                val localJson = JSONObject(localDur)
                                val cloudJson = JSONObject(cloudDur)
                                val dKeys = cloudJson.keys()
                                while (dKeys.hasNext()) {
                                    val dayKey = dKeys.next()
                                    val cloudDayObj = cloudJson.optJSONObject(dayKey)
                                    if (cloudDayObj != null) {
                                        val localDayObj = localJson.optJSONObject(dayKey) ?: JSONObject()
                                        val gKeys = cloudDayObj.keys()
                                        while (gKeys.hasNext()) {
                                            val gId = gKeys.next()
                                            val maxSecs = maxOf(localDayObj.optLong(gId, 0L), cloudDayObj.optLong(gId, 0L))
                                            localDayObj.put(gId, maxSecs)
                                        }
                                        localJson.put(dayKey, localDayObj)
                                    }
                                }
                                editor.putString("daily_goal_durations_json", localJson.toString())
                            } catch (_: Exception) {}
                        }
                    } else if (k == "daily_goal_secs") {
                        val localGoal = sharedPrefs.safeLong("daily_goal_secs", 0L)
                        val cloudGoal = cloudPrefs.optLong("daily_goal_secs", 0L)
                        if (cloudGoal > 0L && (localGoal <= 0L || cloudGoal > localGoal)) {
                            pendingCloudGoal = cloudGoal
                        }
                    } else if (!sharedPrefs.contains(k)) {
                        val v = cloudPrefs.get(k)
                        when (v) {
                            is Boolean -> editor.putBoolean(k, v)
                            is Number -> {
                                val existing = sharedPrefs.all[k]
                                if (existing is Int || k in intPrefKeys || k.startsWith("submissions_count_")) {
                                    editor.putInt(k, v.toInt())
                                } else if (existing is Float || k in floatPrefKeys || v is Double || v is Float) {
                                    editor.putFloat(k, v.toFloat())
                                } else if (existing is Long) {
                                    editor.putLong(k, v.toLong())
                                } else if (k in stringPrefKeys) {
                                    editor.putString(k, v.toString())
                                } else {
                                    editor.putLong(k, v.toLong())
                                }
                            }
                            is String -> editor.putString(k, v)
                            is JSONArray -> editor.putString(k, v.toString())
                            is JSONObject -> editor.putString(k, v.toString())
                        }
                    }
                }
                editor.apply()
                if (pendingCloudGoal != null) {
                    GoalHistoryManager.setDailyGoal(context, pendingCloudGoal)
                }

                // Synchronize custom Display Name and Profile from cloud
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
                } catch (_: Exception) {}

                ProfileManager.updateFromCloudRecord(context, cloudRecord)

                val cloudName = if (cloudRecord.has("user_name") && cloudRecord.optString("user_name").isNotBlank() && cloudRecord.optString("user_name") != "Student") {
                    cloudRecord.optString("user_name")
                } else {
                    ProfileManager.getEffectiveDisplayName(context)
                }

                if (cloudName.isNotBlank() && cloudName != "Student" && cloudName != "null") {
                    AuthManager.updateUserName(context, cloudName.trim().take(50))
                }
            }

            // 3. Merge Subject Tags
            val subjectTagsStr = if (cloudRecord.has("subject_tags_data") && cloudRecord.optString("subject_tags_data").isNotEmpty()) {
                cloudRecord.optString("subject_tags_data")
            } else if (cloudPrefsStr.isNotEmpty()) {
                try {
                    val pObj = JSONObject(cloudPrefsStr)
                    pObj.optString("__subject_tags_data__", "")
                } catch (_: Exception) { "" }
            } else ""

            if (subjectTagsStr.isNotEmpty()) {
                val subPrefs = context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE)
                val subEditor = subPrefs.edit()
                val cloudSubObj = JSONObject(subjectTagsStr)

                val wasSeededOnly = subPrefs.getBoolean("subjects_seeded_by_onboarding", false)
                val cloudHasSubjects = cloudSubObj.has("custom_subjects_json") || cloudSubObj.has("hidden_subjects_set")
                val replaceSeededWithCloud = wasSeededOnly && cloudHasSubjects

                // Merge custom subjects (or replace temporary onboarding defaults with cloud data)
                if (cloudSubObj.has("custom_subjects_json")) {
                    val localCustom = if (replaceSeededWithCloud) "[]" else (subPrefs.getString("custom_subjects_json", "[]") ?: "[]")
                    val cloudCustom = cloudSubObj.optString("custom_subjects_json", "[]")
                    if (localCustom == "[]" || localCustom.isBlank()) {
                        subEditor.putString("custom_subjects_json", cloudCustom)
                    } else if (cloudCustom != "[]" && cloudCustom.isNotBlank()) {
                        try {
                            val localArr = JSONArray(localCustom)
                            val cloudArr = JSONArray(cloudCustom)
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
                            subEditor.putString("custom_subjects_json", mergedArr.toString())
                        } catch (_: Exception) {}
                    }
                }

                // Merge hidden subjects (or replace temporary onboarding defaults with cloud data)
                if (cloudSubObj.has("hidden_subjects_set")) {
                    val localHidden = if (replaceSeededWithCloud) {
                        emptySet()
                    } else {
                        try {
                            subPrefs.getStringSet("hidden_subjects_set", emptySet()) ?: emptySet()
                        } catch (_: ClassCastException) {
                            val raw = runCatching { subPrefs.getString("hidden_subjects_set", null) }.getOrNull()
                            AppBlockerManager.parseStringSet(raw)
                        }
                    }
                    val mergedHidden = HashSet(localHidden)
                    val rawCloudHidden = cloudSubObj.get("hidden_subjects_set")
                    when (rawCloudHidden) {
                        is JSONArray -> {
                            for (i in 0 until rawCloudHidden.length()) {
                                mergedHidden.add(rawCloudHidden.getString(i))
                            }
                        }
                        is String -> {
                            val cleaned = rawCloudHidden.trim().removeSurrounding("[", "]")
                            cleaned.split(",").map { it.trim().removeSurrounding("\"") }.filter { it.isNotEmpty() }.forEach { mergedHidden.add(it) }
                        }
                    }
                    subEditor.putStringSet("hidden_subjects_set", mergedHidden)
                }
                if (replaceSeededWithCloud) {
                    subEditor.putBoolean("subjects_seeded_by_onboarding", false)
                }

                // Merge durations maps
                for (durKey in listOf("subject_durations_json", "daily_subject_durations_json", "daily_subject_break_durations_json")) {
                    if (cloudSubObj.has(durKey)) {
                        val localDurStr = subPrefs.getString(durKey, "{}") ?: "{}"
                        val cloudDurStr = cloudSubObj.optString(durKey, "{}")
                        try {
                            val localJson = JSONObject(localDurStr)
                            val cloudJson = JSONObject(cloudDurStr)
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
                            subEditor.putString(durKey, localJson.toString())
                        } catch (_: Exception) {}
                    }
                }

                // Merge subject subtopics (chapters)
                if (cloudSubObj.has("subject_subtopics_json")) {
                    val localSubTopicsStr = subPrefs.getString("subject_subtopics_json", "{}") ?: "{}"
                    val cloudSubTopicsStr = cloudSubObj.optString("subject_subtopics_json", "{}")
                    try {
                        val localJson = JSONObject(localSubTopicsStr)
                        val cloudJson = JSONObject(cloudSubTopicsStr)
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
                        subEditor.putString("subject_subtopics_json", localJson.toString())
                    } catch (_: Exception) {}
                }

                // Merge subtopic study totals
                if (cloudSubObj.has("subject_subtopic_study_time_json")) {
                    val localTotalsStr = subPrefs.getString("subject_subtopic_study_time_json", "{}") ?: "{}"
                    val cloudTotalsStr = cloudSubObj.optString("subject_subtopic_study_time_json", "{}")
                    try {
                        val localJson = JSONObject(localTotalsStr)
                        val cloudJson = JSONObject(cloudTotalsStr)
                        val sKeys = cloudJson.keys()
                        while (sKeys.hasNext()) {
                            val sId = sKeys.next()
                            val cObj = cloudJson.optJSONObject(sId)
                            if (cObj != null) {
                                val lObj = localJson.optJSONObject(sId) ?: JSONObject()
                                val tKeys = cObj.keys()
                                while (tKeys.hasNext()) {
                                    val topic = tKeys.next()
                                    val maxSecs = maxOf(lObj.optLong(topic, 0L), cObj.optLong(topic, 0L))
                                    lObj.put(topic, maxSecs)
                                }
                                localJson.put(sId, lObj)
                            }
                        }
                        subEditor.putString("subject_subtopic_study_time_json", localJson.toString())
                    } catch (_: Exception) {}
                }

                // Merge daily subtopic durations
                if (cloudSubObj.has("daily_subtopic_durations_json")) {
                    val localDailyStr = subPrefs.getString("daily_subtopic_durations_json", "{}") ?: "{}"
                    val cloudDailyStr = cloudSubObj.optString("daily_subtopic_durations_json", "{}")
                    try {
                        val localJson = JSONObject(localDailyStr)
                        val cloudJson = JSONObject(cloudDailyStr)
                        val dKeys = cloudJson.keys()
                        while (dKeys.hasNext()) {
                            val dateKey = dKeys.next()
                            val cDayObj = cloudJson.optJSONObject(dateKey)
                            if (cDayObj != null) {
                                val lDayObj = localJson.optJSONObject(dateKey) ?: JSONObject()
                                val sKeys = cDayObj.keys()
                                while (sKeys.hasNext()) {
                                    val sId = sKeys.next()
                                    val cSubObj = cDayObj.optJSONObject(sId)
                                    if (cSubObj != null) {
                                        val lSubObj = lDayObj.optJSONObject(sId) ?: JSONObject()
                                        val tKeys = cSubObj.keys()
                                        while (tKeys.hasNext()) {
                                            val topic = tKeys.next()
                                            val maxSecs = maxOf(lSubObj.optLong(topic, 0L), cSubObj.optLong(topic, 0L))
                                            lSubObj.put(topic, maxSecs)
                                        }
                                        lDayObj.put(sId, lSubObj)
                                    }
                                }
                                localJson.put(dateKey, lDayObj)
                            }
                        }
                        subEditor.putString("daily_subtopic_durations_json", localJson.toString())
                    } catch (_: Exception) {}
                }
                subEditor.commit()
                SubjectTagManager.invalidateCache()
            }

            // 4. Merge Exam Countdowns
            val cloudExamsStr = if (cloudRecord.has("exam_countdowns_data") && cloudRecord.optString("exam_countdowns_data").isNotEmpty()) {
                cloudRecord.optString("exam_countdowns_data")
            } else if (cloudPrefsStr.isNotEmpty()) {
                try {
                    val pObj = JSONObject(cloudPrefsStr)
                    pObj.optString("__exam_countdowns_data__", "")
                } catch (_: Exception) { "" }
            } else ""

            if (cloudExamsStr.isNotEmpty() && cloudExamsStr != "[]") {
                val examPrefs = context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE)
                val localExamsStr = examPrefs.getString("exams_list_json", "[]") ?: "[]"
                try {
                    val localArr = JSONArray(localExamsStr)
                    val cloudArr = JSONArray(cloudExamsStr)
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
                    examPrefs.edit().putString("exams_list_json", mergedArr.toString()).apply()
                } catch (_: Exception) {}
            }

            // 5. Mark modified and push merged result to cloud
            BackupManager(context).markDataModified()
            syncDataToCloudDetailedUnlocked(context, force = true)
            BackupManager(context).runSilentAutoBackup()
            true
        } catch (e: Exception) {
            Log.e("CloudSyncManager", "Merge failed", e)
            false
        }
        }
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
            // Save an emergency local safety snapshot before altering local storage
            BackupManager(context).createPreAuthSafetySnapshot("pre_restore")

            var authToken = resolveAuthToken(context, anonKey)
            val encodedUserId = java.net.URLEncoder.encode(userId, "UTF-8")
            val queryParams = "user_id=eq.$encodedUserId&order=updated_at.desc&select=*"
            var url = URL("$supabaseUrl/rest/v1/user_sync_data?$queryParams")
            var conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $authToken")
            conn.setRequestProperty("Content-Type", "application/json")

            var code = conn.responseCode
            if (code == 401 && authToken != anonKey) {
                conn.disconnect()
                Log.w("CloudSyncManager", "Restore GET received HTTP 401 with bearer token. Retrying cleanly with anonKey...")
                authToken = anonKey
                conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                conn.setRequestProperty("apikey", anonKey)
                conn.setRequestProperty("Authorization", "Bearer $anonKey")
                conn.setRequestProperty("Content-Type", "application/json")
                code = conn.responseCode
            }
            Log.d("CloudSyncManager", "Restore GET response code: $code")

            var responseStr = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else ""
            var jsonArray = if (responseStr.isNotEmpty()) org.json.JSONArray(responseStr) else org.json.JSONArray()

            // If not found by user_id, fallback to search by user_email
            val userEmail = AuthManager.getUserEmail(context)
            if (jsonArray.length() == 0 && !userEmail.isNullOrBlank() && userEmail != userId) {
                val encodedEmail = java.net.URLEncoder.encode(userEmail, "UTF-8")
                val fallbackParams = "or=(user_id.eq.$encodedEmail,user_email.eq.$encodedEmail)&order=updated_at.desc&select=*"
                val fallbackUrl = URL("$supabaseUrl/rest/v1/user_sync_data?$fallbackParams")
                val fallbackConn = fallbackUrl.openConnection() as HttpURLConnection
                fallbackConn.requestMethod = "GET"
                fallbackConn.setRequestProperty("apikey", anonKey)
                fallbackConn.setRequestProperty("Authorization", "Bearer $authToken")
                fallbackConn.setRequestProperty("Content-Type", "application/json")
                fallbackConn.connectTimeout = 8000
                fallbackConn.readTimeout = 8000
                if (fallbackConn.responseCode in 200..299) {
                    val fallbackStr = fallbackConn.inputStream.bufferedReader().use { it.readText() }
                    if (fallbackStr.isNotEmpty()) {
                        jsonArray = org.json.JSONArray(fallbackStr)
                    }
                }
            }

            if (jsonArray.length() > 0) {
                val record = jsonArray.getJSONObject(0)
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
                    } catch (_: Exception) {}
                }

                // Parse cloud JSON before clearing local preferences so malformed data never wipes local state
                val prefsObj = if (prefsStr.isNotEmpty()) JSONObject(prefsStr) else null
                val subjectTagsStr = if (record.has("subject_tags_data") && record.optString("subject_tags_data").isNotEmpty()) {
                    record.optString("subject_tags_data")
                } else if (prefsObj != null) {
                    prefsObj.optString("__subject_tags_data__", "")
                } else ""
                val subjectTagsObj = if (subjectTagsStr.isNotEmpty()) JSONObject(subjectTagsStr) else null

                if (finalUserName.isNotBlank() && finalUserName != "null") {
                    AuthManager.updateUserName(context, finalUserName.trim().take(50))
                }
                if (recordProfileImg.isNotEmpty()) {
                    AuthManager.saveProfileImageUri(context, recordProfileImg)
                }

                // Cleanly clear existing local preferences and tags before restoring to avoid mixing with previous user
                val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                sharedPrefs.edit().clear().commit()
                val subPrefs = context.getSharedPreferences("studytimer_subject_tags", Context.MODE_PRIVATE)
                subPrefs.edit().clear().commit()
                val examPrefs = context.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE)
                examPrefs.edit().clear().commit()

                if (prefsObj != null) {
                    val editor = sharedPrefs.edit()
                    val keys = prefsObj.keys()
                    val intPrefKeys = SyncPrefSchema.INT_PREF_KEYS
                    val stringPrefKeys = SyncPrefSchema.STRING_PREF_KEYS
                    val floatPrefKeys = SyncPrefSchema.FLOAT_PREF_KEYS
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
                                    is Boolean -> editor.putBoolean(k, v)
                                    is Number -> {
                                        val existing = sharedPrefs.all[k]
                                        if (existing is Int || k in intPrefKeys || k.startsWith("submissions_count_")) {
                                            editor.putInt(k, v.toInt())
                                        } else if (existing is Float || k in floatPrefKeys || v is Double || v is Float) {
                                            editor.putFloat(k, v.toFloat())
                                        } else if (existing is Long) {
                                            editor.putLong(k, v.toLong())
                                        } else if (k in stringPrefKeys) {
                                            editor.putString(k, v.toString())
                                        } else {
                                            editor.putLong(k, v.toLong())
                                        }
                                    }
                                    is String -> {
                                        if (k == "streak_frozen_dates") {
                                            val set = mutableSetOf<String>()
                                            runCatching {
                                                val arr = JSONArray(v)
                                                for (i in 0 until arr.length()) {
                                                    val s = arr.optString(i)
                                                    if (s.isNotBlank()) set.add(s)
                                                }
                                            }.onFailure {
                                                v.trim('[', ']').split(',').forEach { part ->
                                                    val clean = part.trim()
                                                    if (clean.isNotBlank()) set.add(clean)
                                                }
                                            }
                                            editor.putStringSet(k, set)
                                        } else {
                                            editor.putString(k, v)
                                        }
                                    }
                                    is JSONArray -> {
                                        if (k == "streak_frozen_dates") {
                                            val set = mutableSetOf<String>()
                                            for (i in 0 until v.length()) {
                                                val s = v.optString(i)
                                                if (s.isNotBlank()) set.add(s)
                                            }
                                            editor.putStringSet(k, set)
                                        } else {
                                            editor.putString(k, v.toString())
                                        }
                                    }
                                    is JSONObject -> editor.putString(k, v.toString())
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

                    // Synchronize and restore User Profile from restored prefs JSON
                    try {
                        val profileObj = prefsObj.optJSONObject("__user_profile__")
                        if (profileObj != null) {
                            ProfileManager.updateFromCloudJson(context, profileObj)
                        }
                    } catch (_: Exception) {}
                }

                // Restore from Supabase record and download remote avatar if present
                ProfileManager.updateFromCloudRecord(context, record)
                val effectiveAvatar = ProfileManager.getEffectiveAvatarUrl(context)
                if (effectiveAvatar.startsWith("http://") || effectiveAvatar.startsWith("https://")) {
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                        LocalAvatarManager.downloadAndSaveRemoteAvatar(context, effectiveAvatar)
                    }
                }

                if (subjectTagsObj != null) {
                    val subEditor = subPrefs.edit()
                    subEditor.clear()
                    val subObj = subjectTagsObj
                    val subKeys = subObj.keys()
                    while (subKeys.hasNext()) {
                        val k = subKeys.next()
                        val v = subObj.get(k)
                        when (v) {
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
                                        subEditor.remove(k).putStringSet(k, set)
                                    } catch (_: Exception) {
                                        subEditor.remove(k).putStringSet(k, emptySet())
                                    }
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

                val cloudExamsStr = if (record.has("exam_countdowns_data") && record.optString("exam_countdowns_data").isNotEmpty()) {
                    record.optString("exam_countdowns_data")
                } else if (prefsStr.isNotEmpty()) {
                    try {
                        val pObj = JSONObject(prefsStr)
                        pObj.optString("__exam_countdowns_data__", "")
                    } catch (_: Exception) { "" }
                } else ""

                if (cloudExamsStr.isNotEmpty() && cloudExamsStr != "[]") {
                    examPrefs.edit().putString("exams_list_json", cloudExamsStr).commit()
                }

                if (timelineStr.isNotEmpty()) {
                    TimelineLogger.importRaw(context, timelineStr)
                }

                StatsEngine(context).sanitizeAndHealHistoricalTotals()
                BackupManager(context).runSilentAutoBackup()
                return true
            }
        } catch (e: Exception) {
            Log.e("CloudSyncManager", "Failed to restore data from cloud", e)
        }
        return false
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
            val encodedUserId = java.net.URLEncoder.encode(userId, "UTF-8")
            val url = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=eq.$encodedUserId")
            val conn = url.openConnection() as HttpURLConnection
            try {
                conn.requestMethod = "DELETE"
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                val authToken = resolveAuthToken(context, anonKey)
                conn.setRequestProperty("apikey", anonKey)
                conn.setRequestProperty("Authorization", "Bearer $authToken")
                deletedSync = conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            Log.e("CloudSyncManager", "Failed to delete user_sync_data", e)
        }

        deletedSync
    }
}
