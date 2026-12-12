package com.madeby.JAI

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.atomic.AtomicLong

object LeaderboardManager {
    private const val TAG = "LeaderboardManager"
    private const val CACHE_TTL_MS = 120_000L // 2 minutes in-memory TTL
    private const val MIN_FETCH_COOLDOWN_MS = 45_000L // 45s cooldown even for forceRefresh
    private const val PROFILE_CACHE_TTL_MS = 1_800_000L // 30 minutes profile cache TTL
    private val userProfileCacheTimestamps = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val writeMutex = Mutex()
    private val latestPresenceSeq = AtomicLong(0L)
    const val MAX_DAILY_LEADERBOARD_SECONDS = 86400 // 24 Hours physical day limit (>16h is only an admin warning, not capped)

    private data class CacheRecord(
        val timestamp: Long,
        val entries: List<LeaderboardEntry>
    )

    private val cache = mutableMapOf<LeaderboardPeriod, CacheRecord>()

    fun clearCache() {
        synchronized(cache) {
            cache.clear()
        }
    }

    fun getCachedEntries(period: LeaderboardPeriod): List<LeaderboardEntry>? {
        synchronized(cache) {
            return cache[period]?.entries
        }
    }

    suspend fun fetchLeaderboard(
        context: Context,
        period: LeaderboardPeriod,
        forceRefresh: Boolean = false
    ): Result<List<LeaderboardEntry>> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        synchronized(cache) {
            val cached = cache[period]
            val cooldown = if (forceRefresh) MIN_FETCH_COOLDOWN_MS else CACHE_TTL_MS
            if (cached != null && (now - cached.timestamp) < cooldown) {
                return@withContext Result.success(cached.entries)
            }
        }

        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY

        if (supabaseUrl.isBlank() || anonKey.isBlank()) {
            return@withContext Result.failure(Exception("Supabase credentials are not configured."))
        }

        try {
            val rpcName = when (period) {
                LeaderboardPeriod.DAILY -> "get_daily_leaderboard"
                LeaderboardPeriod.WEEKLY -> "get_weekly_leaderboard"
                LeaderboardPeriod.MONTHLY -> "get_monthly_leaderboard"
            }

            val url = URL("$supabaseUrl/rest/v1/rpc/$rpcName")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $anonKey")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Connection", "Keep-Alive")
            conn.setRequestProperty("Accept-Encoding", "gzip, deflate")
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.doOutput = true

            val (startStr, endStr) = getPeriodDateRange(period)
            val body = JSONObject().apply {
                when (period) {
                    LeaderboardPeriod.DAILY -> {
                        put("p_date", startStr)
                        put("p_limit", 50)
                    }
                    LeaderboardPeriod.WEEKLY -> {
                        put("p_start_date", startStr)
                        put("p_end_date", endStr)
                        put("p_limit", 50)
                    }
                    LeaderboardPeriod.MONTHLY -> {
                        put("p_start_date", startStr)
                        put("p_end_date", endStr)
                        put("p_limit", 50)
                    }
                }
            }

            conn.outputStream.use { os ->
                os.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            val code = conn.responseCode
            if (code in 200..299) {
                val encoding = conn.getHeaderField("Content-Encoding")
                val stream = if (encoding != null && encoding.contains("gzip", ignoreCase = true)) {
                    java.util.zip.GZIPInputStream(conn.inputStream)
                } else {
                    conn.inputStream
                }
                val responseStr = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val jsonArray = if (responseStr.isNotBlank()) JSONArray(responseStr) else JSONArray()
                val list = mutableListOf<LeaderboardEntry>()

                val seenUsers = mutableSetOf<String>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val userId = obj.optString("user_id", "")
                    val userName = obj.optString("user_name", "Student")
                    val avatarUrl = obj.optString("avatar_url", "")
                    val totalSecs = obj.optInt("total_seconds", 0)
                    val rawIsStudying = obj.optBoolean("is_studying", false)
                    val currentSubject = obj.optString("current_subject", "")
                    val subjectColor = obj.optString("subject_color", "#3b82f6")
                    val lastActiveAt = obj.optString("last_active_at", "")
                    val isStudying = isLivePresenceFresh(rawIsStudying, lastActiveAt, nowMs = now)

                    if (totalSecs <= 0 && !isStudying) {
                        continue // Skip zero-second inactive records
                    }

                    val dedupeKey = if (userId.isNotBlank()) userId.trim().lowercase() else userName.trim().lowercase()
                    if (!seenUsers.contains(dedupeKey)) {
                        seenUsers.add(dedupeKey)
                        list.add(
                            LeaderboardEntry(
                                rank = list.size + 1,
                                userId = userId,
                                userName = if (userName.isNotBlank()) userName else "Student",
                                avatarUrl = avatarUrl,
                                totalSeconds = totalSecs,
                                isStudying = isStudying,
                                currentSubject = currentSubject,
                                subjectColor = subjectColor,
                                lastActiveAt = lastActiveAt,
                                examTarget = obj.optString("exam_target", obj.optString("target_exam", "")),
                                bio = obj.optString("bio", obj.optString("mood", "")),
                                streakDays = obj.optInt("streak_days", obj.optInt("streak", obj.optInt("current_streak", 0)))
                            )
                        )
                    }
                }

                val enrichedList = enrichLeaderboardWithProfiles(supabaseUrl, anonKey, list)

                synchronized(cache) {
                    cache[period] = CacheRecord(now, enrichedList)
                }
                maybeNotifyDailyRankMilestone(context, period, enrichedList)
                Result.success(enrichedList)
            } else {
                val errBody = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                Log.w(TAG, "Fetch leaderboard ($period) failed: HTTP $code: $errBody")
                Result.failure(Exception("HTTP $code: $errBody"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching leaderboard ($period)", e)
            Result.failure(e)
        }
    }

    data class PublicUserProfile(
        val userId: String,
        val bio: String = "",
        val targetExam: String = "",
        val streakDays: Int = 0
    )

    private val userProfileCache = java.util.concurrent.ConcurrentHashMap<String, PublicUserProfile>()

    fun getCachedUserProfile(userId: String): PublicUserProfile? = userProfileCache[userId.trim()]

    private data class ParsedProfile(
        val bio: String,
        val examTarget: String,
        val streakDays: Int
    )

    private fun parseProfileData(prefsDataStr: String?, pendingJsonStr: String?): ParsedProfile {
        var bio = ""
        var examTarget = ""
        var streakDays = 0

        if (!pendingJsonStr.isNullOrBlank()) {
            try {
                val pj = JSONObject(pendingJsonStr)
                bio = pj.optString("bio", pj.optString("mood", "")).trim()
                examTarget = pj.optString("targetExam", pj.optString("exam_target", "")).trim()
                streakDays = pj.optInt("streakDays", pj.optInt("streak_days", pj.optInt("streak", 0)))
            } catch (_: Exception) {}
        }

        if (!prefsDataStr.isNullOrBlank()) {
            try {
                val prefs = JSONObject(prefsDataStr)
                val profStr = prefs.optString("__user_profile__", "")
                if (profStr.isNotBlank()) {
                    val prof = JSONObject(profStr)
                    if (bio.isBlank()) {
                        bio = prof.optString("bio", "").trim()
                    }
                    if (examTarget.isBlank()) {
                        examTarget = prof.optString("targetExam", "").trim()
                    }
                }
                if (streakDays == 0) {
                    streakDays = prefs.optInt("current_streak", prefs.optInt("streak_days", 0))
                }
            } catch (_: Exception) {}
        }

        return ParsedProfile(bio, examTarget, streakDays)
    }

    private fun enrichLeaderboardWithProfiles(supabaseUrl: String, anonKey: String, entries: List<LeaderboardEntry>): List<LeaderboardEntry> {
        if (entries.isEmpty()) return entries

        val now = System.currentTimeMillis()
        val neededUserIds = entries.mapNotNull { e ->
            val uid = e.userId.trim()
            if (uid.isNotBlank() && !uid.startsWith("guest_")) {
                val cachedAt = userProfileCacheTimestamps[uid] ?: 0L
                if ((now - cachedAt) >= PROFILE_CACHE_TTL_MS || !userProfileCache.containsKey(uid)) uid else null
            } else null
        }.distinct()

        if (neededUserIds.isEmpty()) {
            return entries.map { entry ->
                val cached = userProfileCache[entry.userId.trim()]
                if (cached != null) {
                    entry.copy(
                        bio = if (cached.bio.isNotBlank()) cached.bio else entry.bio,
                        examTarget = if (cached.targetExam.isNotBlank()) cached.targetExam else entry.examTarget,
                        streakDays = if (cached.streakDays > 0) cached.streakDays else entry.streakDays
                    )
                } else entry
            }
        }

        try {
            val idsParam = neededUserIds.joinToString(",") { java.net.URLEncoder.encode(it, "UTF-8") }
            val url = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=in.($idsParam)&select=user_id,prefs_data,pending_profile_json")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $anonKey")
            conn.setRequestProperty("Accept", "application/json")
            conn.connectTimeout = 4000
            conn.readTimeout = 4000

            if (conn.responseCode in 200..299) {
                neededUserIds.forEach { userProfileCacheTimestamps[it] = now }
                val respText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                if (respText.isNotBlank()) {
                    val arr = JSONArray(respText)
                    for (i in 0 until arr.length()) {
                        val row = arr.getJSONObject(i)
                        val uid = row.optString("user_id", "")
                        if (uid.isNotBlank()) {
                            val prefsData = row.optString("prefs_data", "")
                            val pendingJson = row.optString("pending_profile_json", "")
                            val parsed = parseProfileData(prefsData, pendingJson)
                            userProfileCache[uid] = PublicUserProfile(uid, parsed.bio, parsed.examTarget, parsed.streakDays)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Non-fatal: failed to batch enrich leaderboard profiles", e)
        }

        return entries.map { entry ->
            val cached = userProfileCache[entry.userId.trim()]
            if (cached != null) {
                entry.copy(
                    bio = if (cached.bio.isNotBlank()) cached.bio else entry.bio,
                    examTarget = if (cached.targetExam.isNotBlank()) cached.targetExam else entry.examTarget,
                    streakDays = if (cached.streakDays > 0) cached.streakDays else entry.streakDays
                )
            } else {
                entry
            }
        }
    }

    suspend fun fetchUserProfile(context: Context, userId: String): PublicUserProfile? = withContext(Dispatchers.IO) {
        val cleanId = userId.trim()
        if (cleanId.isBlank()) return@withContext null

        val now = System.currentTimeMillis()
        val cached = userProfileCache[cleanId]
        val cachedAt = userProfileCacheTimestamps[cleanId] ?: 0L
        if (cached != null && (now - cachedAt) < PROFILE_CACHE_TTL_MS && (cached.bio.isNotBlank() || cached.targetExam.isNotBlank())) {
            return@withContext cached
        }

        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return@withContext cached

        var conn: HttpURLConnection? = null
        try {
            val encodedId = java.net.URLEncoder.encode(cleanId, "UTF-8")
            val url = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=eq.$encodedId&select=user_id,prefs_data,pending_profile_json")
            conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $anonKey")
            conn.setRequestProperty("Accept", "application/json")
            conn.connectTimeout = 4000
            conn.readTimeout = 4000

            if (conn.responseCode in 200..299) {
                val respText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                if (respText.isNotBlank()) {
                    val arr = JSONArray(respText)
                    if (arr.length() > 0) {
                        val row = arr.getJSONObject(0)
                        val prefsData = row.optString("prefs_data", "")
                        val pendingJson = row.optString("pending_profile_json", "")
                        val (bio, exam, streakDays) = parseProfileData(prefsData, pendingJson)
                        val result = PublicUserProfile(cleanId, bio, exam, streakDays)
                        userProfileCache[cleanId] = result
                        userProfileCacheTimestamps[cleanId] = now
                        return@withContext result
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error fetching user profile for $cleanId", e)
        } finally {
            conn?.disconnect()
        }
        return@withContext cached
    }

    // Temporarily keep leaderboard active for all logged-in users until community reaches 100+ users.
    const val ALLOW_LEADERBOARD_PAUSE = false

    fun isParticipating(context: Context): Boolean {
        if (!ALLOW_LEADERBOARD_PAUSE) return true
        return context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .getBoolean("leaderboard_participate", true)
    }

    fun isLiveStatusSharingEnabled(context: Context): Boolean {
        return context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .getBoolean("leaderboard_share_live_status", true)
    }

    fun setParticipating(context: Context, enabled: Boolean) {
        val effective = if (!ALLOW_LEADERBOARD_PAUSE) true else enabled
        context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("leaderboard_participate", effective)
            .apply()
    }

    fun setLiveStatusSharingEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("leaderboard_share_live_status", enabled)
            .apply()
    }

    suspend fun removeTodayLeaderboardEntry(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!AuthManager.isLoggedIn(context)) return@withContext false
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isNullOrBlank()) {
            return@withContext false
        }

        var authToken = CloudSyncApiClient.resolveAuthToken(context, anonKey)

        // Also ensure presence RPC clears live state immediately
        try {
            val presenceUrl = URL("$supabaseUrl/rest/v1/rpc/update_study_presence")
            val pConn = presenceUrl.openConnection() as HttpURLConnection
            pConn.requestMethod = "POST"
            pConn.setRequestProperty("apikey", anonKey)
            pConn.setRequestProperty("Authorization", "Bearer $authToken")
            pConn.setRequestProperty("Content-Type", "application/json")
            pConn.connectTimeout = 5000
            pConn.readTimeout = 5000
            pConn.doOutput = true
            val pStreak = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).safeInt("current_streak", 0)
            val pBody = JSONObject().apply {
                put("p_user_id", userId)
                put("p_user_name", ProfileManager.getPublicDisplayName(context).trim().take(30))
                put("p_avatar_url", ProfileManager.getPublicAvatarUrl(context).take(250))
                put("p_is_studying", false)
                put("p_current_subject", "")
                put("p_subject_color", "#3b82f6")
                put("p_study_date", todayStr)
                put("p_streak_days", pStreak)
                put("p_streak", pStreak)
            }
            pConn.outputStream.use { it.write(pBody.toString().toByteArray(Charsets.UTF_8)) }
            pConn.responseCode
        } catch (_: Exception) {}

        try {
            val encodedUserId = java.net.URLEncoder.encode(userId, "UTF-8")
            val encodedDate = java.net.URLEncoder.encode(todayStr, "UTF-8")
            // Attempt 1: HTTP DELETE on daily_leaderboard for this user & today
            val delUrl = URL("$supabaseUrl/rest/v1/daily_leaderboard?user_id=eq.$encodedUserId&study_date=eq.$encodedDate")
            var delConn = delUrl.openConnection() as HttpURLConnection
            delConn.requestMethod = "DELETE"
            delConn.setRequestProperty("apikey", anonKey)
            delConn.setRequestProperty("Authorization", "Bearer $authToken")
            delConn.connectTimeout = 6000
            delConn.readTimeout = 6000
            var delCode = delConn.responseCode
            if (delCode == 401 && authToken != anonKey) {
                delConn.disconnect()
                authToken = anonKey
                delConn = delUrl.openConnection() as HttpURLConnection
                delConn.requestMethod = "DELETE"
                delConn.setRequestProperty("apikey", anonKey)
                delConn.setRequestProperty("Authorization", "Bearer $anonKey")
                delConn.connectTimeout = 6000
                delConn.readTimeout = 6000
                delCode = delConn.responseCode
            }
            if (delCode in 200..299) {
                clearCache()
                Log.i(TAG, "Removed today's leaderboard row for user $userId (HTTP $delCode)")
                return@withContext true
            }

            // Attempt 2: Fallback PATCH to zero out total_seconds if DELETE is blocked by RLS
            val patchUrl = URL("$supabaseUrl/rest/v1/daily_leaderboard?user_id=eq.$encodedUserId&study_date=eq.$encodedDate")
            val patchConn = patchUrl.openConnection() as HttpURLConnection
            patchConn.requestMethod = "PATCH"
            patchConn.setRequestProperty("apikey", anonKey)
            patchConn.setRequestProperty("Authorization", "Bearer $authToken")
            patchConn.setRequestProperty("Content-Type", "application/json")
            patchConn.connectTimeout = 6000
            patchConn.readTimeout = 6000
            patchConn.doOutput = true

            val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val nowIso = isoFmt.format(Date())
            val patchBody = JSONObject().apply {
                put("total_seconds", 0)
                put("is_studying", false)
                put("current_subject", "")
                put("updated_at", nowIso)
                put("last_active_at", nowIso)
            }
            patchConn.outputStream.use { it.write(patchBody.toString().toByteArray(Charsets.UTF_8)) }
            val patchCode = patchConn.responseCode
            if (patchCode in 200..299) {
                clearCache()
                Log.i(TAG, "Zeroed out today's leaderboard row for opted-out user $userId (HTTP $patchCode)")
                return@withContext true
            }
            false
        } catch (e: Exception) {
            Log.w(TAG, "Failed to remove/zero leaderboard entry for user $userId", e)
            false
        }
    }

    suspend fun updateStudyPresence(
        context: Context,
        isStudying: Boolean,
        subject: String = "",
        color: String = "#3b82f6"
    ): Boolean = withContext(Dispatchers.IO) {
        if (!AuthManager.isLoggedIn(context)) {
            return@withContext false // Gated: Guests do not publish presence
        }
        if (!isParticipating(context)) {
            return@withContext false // Gated: Leaderboard participation disabled
        }

        val shareLive = isLiveStatusSharingEnabled(context)
        if (!shareLive && isStudying) {
            return@withContext false // Gated: Live sharing disabled while studying
        }
        val effectiveIsStudying = if (shareLive) isStudying else false
        val effectiveSubject = if (shareLive && effectiveIsStudying) subject else ""
        val effectiveColor = if (shareLive && effectiveIsStudying) color else "#3b82f6"

        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)
        val userName = ProfileManager.getPublicDisplayName(context).trim().take(30)
        val avatarUrl = ProfileManager.getPublicAvatarUrl(context).take(250)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isNullOrBlank()) {
            return@withContext false
        }

        val mySeq = latestPresenceSeq.incrementAndGet()
        writeMutex.withLock {
            if (effectiveIsStudying && mySeq < latestPresenceSeq.get()) {
                return@withLock false
            }
            var conn: HttpURLConnection? = null
            try {
                val url = URL("$supabaseUrl/rest/v1/rpc/update_study_presence")
                var authToken = CloudSyncApiClient.resolveAuthToken(context, anonKey)
                val curStreak = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).safeInt("current_streak", 0)
                val bodyStr = JSONObject().apply {
                    put("p_user_id", userId)
                    put("p_user_name", userName)
                    put("p_avatar_url", avatarUrl)
                    put("p_is_studying", effectiveIsStudying)
                    put("p_current_subject", effectiveSubject.trim().take(40))
                    put("p_subject_color", effectiveColor.trim().take(10))
                    put("p_study_date", todayStr)
                    put("p_streak_days", curStreak)
                    put("p_streak", curStreak)
                }.toString()

                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("apikey", anonKey)
                    setRequestProperty("Authorization", "Bearer $authToken")
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 7000
                    readTimeout = 7000
                    doOutput = true
                    outputStream.use { os -> os.write(bodyStr.toByteArray(Charsets.UTF_8)) }
                }
                var code = conn.responseCode
                if (code == 401 && authToken != anonKey) {
                    conn.disconnect()
                    authToken = anonKey
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        setRequestProperty("apikey", anonKey)
                        setRequestProperty("Authorization", "Bearer $anonKey")
                        setRequestProperty("Content-Type", "application/json")
                        connectTimeout = 7000
                        readTimeout = 7000
                        doOutput = true
                        outputStream.use { os -> os.write(bodyStr.toByteArray(Charsets.UTF_8)) }
                    }
                    code = conn.responseCode
                }
                if (code in 200..299) {
                    true
                } else {
                    Log.w(TAG, "updateStudyPresence failed with code $code")
                    false
                }
            } catch (e: Exception) {
                Log.w(TAG, "updateStudyPresence non-fatal error", e)
                false
            } finally {
                conn?.disconnect()
            }
        }
    }

    suspend fun syncStudyProgress(
        context: Context,
        incrementalSeconds: Int,
        isStudying: Boolean,
        subject: String = "",
        color: String = "#3b82f6",
        studyDate: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!AuthManager.isLoggedIn(context)) {
            return@withContext false
        }
        if (!isParticipating(context)) {
            return@withContext false // Gated: Leaderboard participation disabled
        }

        val targetDateStr = studyDate ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val verifiedSecs = getRealTimerFocusSecondsForDate(context, targetDateStr).toInt()
        overrideLeaderboardDailyTotal(
            context,
            totalSeconds = verifiedSecs,
            isStudying = isStudying,
            subject = subject,
            color = color,
            forceOverride = true,
            studyDate = targetDateStr
        )
    }

    suspend fun recordStudySession(
        context: Context,
        durationSeconds: Int,
        subject: String = "",
        color: String = "#3b82f6",
        studyDate: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (!AuthManager.isLoggedIn(context) || durationSeconds <= 0) {
            return@withContext false // Gated: Only authenticated sessions are published
        }
        if (!isParticipating(context)) {
            return@withContext false // Gated: Leaderboard participation disabled
        }

        val shareLive = isLiveStatusSharingEnabled(context)
        val effectiveSubject = (if (shareLive) subject else "").trim().take(40)
        val effectiveColor = (if (shareLive) color else "#3b82f6").trim().take(10)
        val clampedDuration = durationSeconds.coerceIn(1, MAX_DAILY_LEADERBOARD_SECONDS)

        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)
        val userName = ProfileManager.getPublicDisplayName(context).trim().take(30)
        val avatarUrl = ProfileManager.getPublicAvatarUrl(context).take(250)
        val targetDateStr = studyDate ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isNullOrBlank()) {
            return@withContext false
        }

        try {
            val url = URL("$supabaseUrl/rest/v1/rpc/record_study_session_leaderboard")
            var authToken = CloudSyncApiClient.resolveAuthToken(context, anonKey)
            val curStreak = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).safeInt("current_streak", 0)
            val bodyStr = JSONObject().apply {
                put("p_user_id", userId)
                put("p_user_name", userName)
                put("p_avatar_url", avatarUrl)
                put("p_duration_seconds", clampedDuration)
                put("p_subject", effectiveSubject)
                put("p_subject_color", effectiveColor)
                put("p_study_date", targetDateStr)
                put("p_streak_days", curStreak)
                put("p_streak", curStreak)
            }.toString()

            var conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("apikey", anonKey)
                setRequestProperty("Authorization", "Bearer $authToken")
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 8000
                readTimeout = 8000
                doOutput = true
                outputStream.use { os -> os.write(bodyStr.toByteArray(Charsets.UTF_8)) }
            }

            var code = conn.responseCode
            if (code == 401 && authToken != anonKey) {
                conn.disconnect()
                authToken = anonKey
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("apikey", anonKey)
                    setRequestProperty("Authorization", "Bearer $anonKey")
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 8000
                    readTimeout = 8000
                    doOutput = true
                    outputStream.use { os -> os.write(bodyStr.toByteArray(Charsets.UTF_8)) }
                }
                code = conn.responseCode
            }
            conn.disconnect()
            if (code in 200..299) {
                clearCache()
                Log.i(TAG, "Recorded session of $durationSeconds seconds for $userName ($userId)")
                runCatching { fetchLeaderboard(context, LeaderboardPeriod.DAILY, forceRefresh = true) }
                true
            } else {
                Log.w(TAG, "recordStudySession failed with code $code")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "recordStudySession non-fatal error", e)
            false
        }
    }

    suspend fun overrideLeaderboardDailyTotal(
        context: Context,
        totalSeconds: Int,
        isStudying: Boolean = false,
        subject: String = "",
        color: String = "#3b82f6",
        forceOverride: Boolean = false,
        studyDate: String? = null,
        isAdminAdjusted: Boolean = false
    ): Boolean = withContext(Dispatchers.IO) {
        if (!AuthManager.isLoggedIn(context)) {
            return@withContext false
        }
        if (!isParticipating(context)) {
            return@withContext false // Gated: Leaderboard participation disabled
        }

        val shareLive = isLiveStatusSharingEnabled(context)
        val effectiveSubject = if (shareLive) subject else ""
        val effectiveColor = if (shareLive) color else "#3b82f6"
        val effectiveIsStudying = if (shareLive) isStudying else false

        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)
        val userName = ProfileManager.getPublicDisplayName(context).trim().take(30)
        val avatarUrl = ProfileManager.getPublicAvatarUrl(context).take(250)
        val targetDateStr = studyDate ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isNullOrBlank()) {
            return@withContext false
        }

        val mySeq = latestPresenceSeq.incrementAndGet()
        writeMutex.withLock {
            val resolvedIsStudying = effectiveIsStudying && mySeq >= latestPresenceSeq.get()
            val effectiveTotalSeconds = if (forceOverride) {
                totalSeconds
            } else {
                val remoteSecs = fetchRemoteDailyTotalSeconds(context, userId, targetDateStr) ?: 0
                maxOf(totalSeconds, remoteSecs)
            }

            var conn: HttpURLConnection? = null
            try {
                val url = URL("$supabaseUrl/rest/v1/daily_leaderboard?on_conflict=user_id,study_date")
                var authToken = CloudSyncApiClient.resolveAuthToken(context, anonKey)

                val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                val nowIso = isoFmt.format(Date())

                val bodyStr = JSONObject().apply {
                    put("user_id", userId)
                    put("user_name", userName)
                    put("avatar_url", avatarUrl)
                    put("study_date", targetDateStr)
                    put("total_seconds", effectiveTotalSeconds.coerceIn(0, MAX_DAILY_LEADERBOARD_SECONDS))
                    put("is_studying", resolvedIsStudying)
                    put("current_subject", effectiveSubject)
                    put("subject_color", effectiveColor)
                    if (isAdminAdjusted) {
                        put("is_admin_adjusted", true)
                    }
                    put("last_active_at", nowIso)
                    put("updated_at", nowIso)
                }.toString()

                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("apikey", anonKey)
                    setRequestProperty("Authorization", "Bearer $authToken")
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Prefer", "resolution=merge-duplicates")
                    connectTimeout = 7000
                    readTimeout = 7000
                    doOutput = true
                    outputStream.use { os -> os.write(bodyStr.toByteArray(Charsets.UTF_8)) }
                }

                var code = conn.responseCode
                if (code == 401 && authToken != anonKey) {
                    conn.disconnect()
                    authToken = anonKey
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        setRequestProperty("apikey", anonKey)
                        setRequestProperty("Authorization", "Bearer $anonKey")
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("Prefer", "resolution=merge-duplicates")
                        connectTimeout = 7000
                        readTimeout = 7000
                        doOutput = true
                        outputStream.use { os -> os.write(bodyStr.toByteArray(Charsets.UTF_8)) }
                    }
                    code = conn.responseCode
                }
                if (code in 200..299) {
                    clearCache()
                    true
                } else {
                    Log.w(TAG, "overrideLeaderboardDailyTotal failed with code $code")
                    false
                }
            } catch (e: Exception) {
                Log.e(TAG, "overrideLeaderboardDailyTotal non-fatal error", e)
                false
            } finally {
                conn?.disconnect()
            }
        }
    }

    internal const val LIVE_PRESENCE_STALE_MS = 15 * 60_000L

    /**
     * Returns true only when [isStudying] is true and [lastActiveAtIso] is either absent or within [maxStaleMs]
     * of [nowMs], preventing killed/crashed sessions from showing as perpetually studying.
     */
    internal fun isLivePresenceFresh(
        isStudying: Boolean,
        lastActiveAtIso: String,
        nowMs: Long = System.currentTimeMillis(),
        maxStaleMs: Long = LIVE_PRESENCE_STALE_MS
    ): Boolean {
        if (!isStudying) return false
        val trimmed = lastActiveAtIso.trim()
        if (trimmed.isEmpty()) return true
        val parsedMs = parseIsoTimestampMs(trimmed) ?: return true
        return (nowMs - parsedMs) <= maxStaleMs
    }

    private fun parseIsoTimestampMs(iso: String): Long? {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssX"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(iso)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    fun formatDuration(totalSeconds: Int): String {
        if (totalSeconds <= 0) return "0m"
        val hours = totalSeconds / 3600
        val mins = (totalSeconds % 3600) / 60
        val secs = totalSeconds % 60

        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}m"
            hours > 0 -> "${hours}h"
            mins > 0 -> "${mins}m"
            else -> "${secs}s"
        }
    }

    fun isCurrentUser(entry: LeaderboardEntry, context: Context): Boolean {
        val currentUserId = AuthManager.getUserId(context)?.trim()
        val currentEmail = AuthManager.getUserEmail(context)?.trim()

        if (!currentUserId.isNullOrBlank() && entry.userId.isNotBlank()) {
            return entry.userId.trim().equals(currentUserId, ignoreCase = true)
        }
        if (!currentEmail.isNullOrBlank() && entry.userId.isNotBlank()) {
            return entry.userId.trim().equals(currentEmail, ignoreCase = true)
        }
        // If entry has no user_id (legacy), fallback to comparing custom name (excluding default generic names)
        if (entry.userId.isBlank()) {
            val currentName = ProfileManager.getEffectiveDisplayName(context).trim()
            if (currentName.isNotBlank() && currentName != "Student" && currentName != "Guest") {
                return entry.userName.trim().equals(currentName, ignoreCase = true)
            }
        }
        return false
    }

    private fun maybeNotifyDailyRankMilestone(
        context: Context,
        period: LeaderboardPeriod,
        entries: List<LeaderboardEntry>
    ) {
        if (period != LeaderboardPeriod.DAILY) return
        if (!isParticipating(context)) return
        if (entries.size < 5) return

        val myEntry = entries.firstOrNull { isCurrentUser(it, context) } ?: return
        if (myEntry.totalSeconds < 1800) return
        if (myEntry.rank !in 1..3) return

        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val top1Key = "__notified_lb_top1_${today}__"
        val top3Key = "__notified_lb_top3_${today}__"

        if (myEntry.rank == 1) {
            if (!prefs.getBoolean(top1Key, false)) {
                prefs.edit().putBoolean(top1Key, true).putBoolean(top3Key, true).apply()
                NotificationHelper.showLeaderboardRankNotification(context, 1)
            }
        } else {
            if (!prefs.getBoolean(top3Key, false)) {
                prefs.edit().putBoolean(top3Key, true).apply()
                NotificationHelper.showLeaderboardRankNotification(context, myEntry.rank)
            }
        }
    }

    /**
     * Returns the strict start and end dates (yyyy-MM-dd) for the given leaderboard period:
     * - DAILY: Today to Today
     * - WEEKLY: Monday of current week to Today (resets every Monday at 00:00:00)
     * - MONTHLY: 1st of current month to Today (resets on 1st of every month)
     */
    fun getPeriodDateRange(period: LeaderboardPeriod): Pair<String, String> {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val now = Calendar.getInstance()
        val todayStr = sdf.format(now.time)

        return when (period) {
            LeaderboardPeriod.DAILY -> {
                Pair(todayStr, todayStr)
            }
            LeaderboardPeriod.WEEKLY -> {
                val mondayCal = WeekHelper.mondayOf(now)
                val mondayStr = sdf.format(mondayCal.time)
                Pair(mondayStr, todayStr)
            }
            LeaderboardPeriod.MONTHLY -> {
                val monthCal = Calendar.getInstance().apply {
                    timeInMillis = now.timeInMillis
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val firstDayStr = sdf.format(monthCal.time)
                Pair(firstDayStr, todayStr)
            }
        }
    }

    /**
     * Calculates the real, verified timer focus seconds for the selected leaderboard period:
     * - DAILY: Today
     * - WEEKLY: Monday to Today
     * - MONTHLY: 1st of month to Today
     */
    fun getRealTimerFocusSecondsForPeriod(context: Context, period: LeaderboardPeriod): Long {
        return FocusTimeProvider.computePeriodDateKeys(period)
            .sumOf { dStr -> getRealTimerFocusSecondsForDate(context, dStr) }
            .coerceAtLeast(0L)
    }

    data class RemoteDailyTotal(
        val totalSeconds: Int,
        val isAdminAdjusted: Boolean
    )

    /**
     * Fetches the current user's remote total_seconds and is_admin_adjusted flag for [dateStr]
     * from Supabase daily_leaderboard. Returns null if unavailable or no row exists yet.
     */
    fun fetchRemoteDailyTotal(context: Context, userId: String, dateStr: String): RemoteDailyTotal? {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isBlank()) return null
        return try {
            val encodedUserId = java.net.URLEncoder.encode(userId, "UTF-8")
            val encodedDate = java.net.URLEncoder.encode(dateStr, "UTF-8")
            val url = URL("$supabaseUrl/rest/v1/daily_leaderboard?user_id=eq.$encodedUserId&study_date=eq.$encodedDate&select=total_seconds,is_admin_adjusted&limit=1")
            var authToken = CloudSyncApiClient.resolveAuthToken(context, anonKey)
            var conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("apikey", anonKey)
                setRequestProperty("Authorization", "Bearer $authToken")
                connectTimeout = 5000
                readTimeout = 5000
            }
            var code = conn.responseCode
            if (code == 401 && authToken != anonKey) {
                conn.disconnect()
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("apikey", anonKey)
                    setRequestProperty("Authorization", "Bearer $anonKey")
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                code = conn.responseCode
            }
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val arr = org.json.JSONArray(body)
                if (arr.length() > 0) {
                    val row = arr.getJSONObject(0)
                    val secs = row.optInt("total_seconds", -1)
                    if (secs >= 0) {
                        RemoteDailyTotal(
                            totalSeconds = secs,
                            isAdminAdjusted = row.optBoolean("is_admin_adjusted", false)
                        )
                    } else {
                        null
                    }
                } else {
                    null
                }
            } else {
                conn.disconnect()
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Fetches the current user's remote total_seconds for [dateStr] from Supabase daily_leaderboard.
     * Returns null if unavailable or no row exists yet.
     */
    fun fetchRemoteDailyTotalSeconds(context: Context, userId: String, dateStr: String): Int? {
        return fetchRemoteDailyTotal(context, userId, dateStr)?.totalSeconds
    }

    /**
     * Reconciles local verified focus seconds with the remote [daily_leaderboard] row:
     * - Only adopts a higher remote total as an admin bonus when [remote.isAdminAdjusted] is true.
     * - If [remote.isAdminAdjusted] is false, clears any stale local admin bonus for [dateStr]
     *   so non-admin spikes cannot lock a user at 24h.
     */
    internal fun reconcileRemoteLeaderboardState(
        context: Context,
        dateStr: String,
        remote: RemoteDailyTotal?,
        localVerifiedSecs: Int = getRealTimerFocusSecondsForDate(context, dateStr).toInt()
    ): Int {
        if (remote == null) return localVerifiedSecs
        if (remote.isAdminAdjusted) {
            if (remote.totalSeconds > localVerifiedSecs) {
                reconcileRemoteAdminBonus(context, dateStr, remote.totalSeconds)
                return getRealTimerFocusSecondsForDate(context, dateStr).toInt()
            }
            return localVerifiedSecs
        }
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        if (prefs.getLong("admin_leaderboard_bonus_secs_$dateStr", 0L) > 0L) {
            clearAdminLeaderboardBonus(context, dateStr)
            return getRealTimerFocusSecondsForDate(context, dateStr).toInt()
        }
        return localVerifiedSecs
    }

    /**
     * Records an admin-matched bonus when Supabase has a higher total_seconds than local verified sessions,
     * so subsequent study sessions add on top of the admin-matched total instead of reverting it.
     */
    fun reconcileRemoteAdminBonus(
        context: Context,
        dateStr: String,
        remoteTotalSecs: Int,
        preIncrementLocalRealSecs: Long? = null
    ) {
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val localBase = preIncrementLocalRealSecs ?: getRawRealTimerFocusSecondsForDate(context, dateStr)
        val existingBonus = prefs.getLong("admin_leaderboard_bonus_secs_$dateStr", 0L)
        val cappedRemoteSecs = remoteTotalSecs.coerceIn(0, MAX_DAILY_LEADERBOARD_SECONDS).toLong()
        if (cappedRemoteSecs > localBase + existingBonus) {
            val newBonus = (cappedRemoteSecs - localBase).coerceAtLeast(0L)
            prefs.edit().putLong("admin_leaderboard_bonus_secs_$dateStr", newBonus).apply()
        }
    }

    fun setAdminLeaderboardBonus(context: Context, dateStr: String, bonusSecs: Long) {
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val clamped = bonusSecs.coerceAtLeast(0L)
        prefs.edit().apply {
            if (clamped > 0L) {
                putLong("admin_leaderboard_bonus_secs_$dateStr", clamped)
            } else {
                remove("admin_leaderboard_bonus_secs_$dateStr")
            }
            apply()
        }
    }

    fun clearAdminLeaderboardBonus(context: Context, dateStr: String) {
        context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .edit()
            .remove("admin_leaderboard_bonus_secs_$dateStr")
            .apply()
    }

    fun getRawRealTimerFocusSecondsForDate(context: Context, dateStr: String): Long {
        return getLocalOnlyTimerFocusSecondsForDate(context, dateStr, includeBonus = false).coerceAtLeast(0L)
    }

    private fun getLocalOnlyTimerFocusSecondsForDate(
        context: Context,
        dateStr: String,
        includeBonus: Boolean = true
    ): Long {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsed = runCatching { sdf.parse(dateStr) }.getOrNull() ?: Date()
        val startCal = Calendar.getInstance().apply {
            time = parsed
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayStartMs = startCal.timeInMillis
        startCal.add(Calendar.DAY_OF_YEAR, 1)
        val dayEndMs = startCal.timeInMillis - 1L

        val entries = TimelineLogger.load(context)
        val parsedAll = parseDayBlocks(entries)
        val daySessions = parsedAll.sessions.filter { it.startMs in dayStartMs..dayEndMs }

        // Sum only real timer sessions (non-manual)
        val realSessionSum = daySessions.filter { !it.manual }.sumOf { it.secs }

        val isToday = dateStr == sdf.format(Date())
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val timerState = prefs.getString("timerState", "IDLE") ?: "IDLE"
        return FocusTimeProvider.computeVerifiedFocusSeconds(
            realSessionSumSecs = realSessionSum,
            isToday = isToday,
            timerState = timerState,
            openFocusStartMs = parsedAll.openFocusStart,
            openFocusManual = parsedAll.openFocusManual,
            dayStartMs = dayStartMs,
            nowMs = System.currentTimeMillis(),
            adminBonusSecs = prefs.getLong("admin_leaderboard_bonus_secs_$dateStr", 0L),
            devBonusSecs = prefs.getLong("dev_leaderboard_bonus_secs_$dateStr", 0L),
            includeBonus = includeBonus
        )
    }

    /**
     * Calculates the real, verified timer focus seconds for a given date.
     * Manual adjustments added by standard users are excluded from this total.
     * Developer-authorized and admin-matched leaderboard additions are included.
     */
    fun getRealTimerFocusSecondsForDate(context: Context, dateStr: String): Long {
        return getLocalOnlyTimerFocusSecondsForDate(context, dateStr).coerceIn(0L, MAX_DAILY_LEADERBOARD_SECONDS.toLong())
    }

    @Volatile private var lastSyncedOfflineDate: String = ""
    @Volatile private var lastSyncedOfflineSecs: Int = -1
    @Volatile private var lastSyncedOfflineStudying: Boolean = false
    @Volatile private var lastSyncedOfflineAtMs: Long = 0L

    /**
     * Verifies all offline study logged in TimelineLogger and syncs the authentic verified
     * total to the daily_leaderboard table on Supabase, strictly filtering out any manual tampering.
     */
    suspend fun syncVerifiedOfflineStudy(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!AuthManager.isLoggedIn(context) || !isParticipating(context)) return@withContext false
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val userId = AuthManager.getUserId(context)
        var verifiedSecs = getRealTimerFocusSecondsForDate(context, todayStr).toInt()
        if (!userId.isNullOrBlank()) {
            val remote = fetchRemoteDailyTotal(context, userId, todayStr)
            verifiedSecs = reconcileRemoteLeaderboardState(context, todayStr, remote, verifiedSecs)
        }
        val prefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val timerState = prefs.getString("timerState", "IDLE") ?: "IDLE"
        val isStudying = (timerState == "STUDYING")
        val now = System.currentTimeMillis()
        if (todayStr == lastSyncedOfflineDate &&
            verifiedSecs == lastSyncedOfflineSecs &&
            isStudying == lastSyncedOfflineStudying &&
            (now - lastSyncedOfflineAtMs) < 300_000L
        ) {
            return@withContext true
        }
        val curSub = SubjectTagManager.getSelectedSubject(context)
        val ok = overrideLeaderboardDailyTotal(
            context,
            totalSeconds = verifiedSecs,
            isStudying = isStudying,
            subject = curSub.name,
            color = curSub.colorHex
        )
        if (ok) {
            lastSyncedOfflineDate = todayStr
            lastSyncedOfflineSecs = verifiedSecs
            lastSyncedOfflineStudying = isStudying
            lastSyncedOfflineAtMs = now
        }
        ok
    }
}
