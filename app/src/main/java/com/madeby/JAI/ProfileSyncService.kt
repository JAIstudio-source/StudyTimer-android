package com.madeby.JAI

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL

object ProfileSyncService {
    private const val TAG = "ProfileSyncService"

    sealed class SubmissionResult {
        data class Success(val isAutoApproved: Boolean, val message: String) : SubmissionResult()
        data class RejectedLocally(val reason: String) : SubmissionResult()
        data class NetworkError(val message: String) : SubmissionResult()
    }

    @Volatile
    private var lastSubmitTimestamp = 0L
    private const val SUBMIT_COOLDOWN_MS = 15_000L
    private const val MAX_EDITS_PER_DAY = 2
    private const val PREFS_NAME = "StudyTimerPrefs"
    private const val KEY_RATE_DATE = "__profile_edit_rate_date__"

    private fun todayKey(): String {
        return java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
    }

    private fun getDailyCount(context: Context, field: String): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = todayKey()
        val savedDate = prefs.getString(KEY_RATE_DATE, null)
        if (savedDate != today) {
            prefs.edit()
                .putString(KEY_RATE_DATE, today)
                .putInt("__profile_edit_count_name__", 0)
                .putInt("__profile_edit_count_bio__", 0)
                .putInt("__profile_edit_count_image__", 0)
                .apply()
            return 0
        }
        return prefs.getInt("__profile_edit_count_${field}__", 0)
    }

    fun canEditFieldToday(context: Context, field: String): Boolean {
        return getDailyCount(context, field) < MAX_EDITS_PER_DAY
    }

    private fun incrementDailyCounts(context: Context, name: Boolean, bio: Boolean, image: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val today = todayKey()
        val n = getDailyCount(context, "name") + if (name) 1 else 0
        val b = getDailyCount(context, "bio") + if (bio) 1 else 0
        val i = getDailyCount(context, "image") + if (image) 1 else 0
        prefs.edit()
            .putString(KEY_RATE_DATE, today)
            .putInt("__profile_edit_count_name__", n)
            .putInt("__profile_edit_count_bio__", b)
            .putInt("__profile_edit_count_image__", i)
            .apply()
    }

    suspend fun submitProfile(
        context: Context,
        displayName: String,
        bio: String,
        targetExam: String,
        dailyGoalMinutes: Int,
        avatarPresetId: String,
        avatarUrl: String,
        bypassCooldown: Boolean = false
    ): SubmissionResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val elapsed = now - lastSubmitTimestamp
        if (!bypassCooldown && elapsed < SUBMIT_COOLDOWN_MS) {
            val waitSecs = ((SUBMIT_COOLDOWN_MS - elapsed) / 1000L).coerceAtLeast(1L)
            return@withContext SubmissionResult.NetworkError("Please wait $waitSecs seconds before submitting another profile update.")
        }

        // Step 1: Pre-sanitization profanity check (0 API calls)
        val nameCheck = ProfanityFilter.checkName(displayName)
        if (!nameCheck.isClean) {
            return@withContext SubmissionResult.RejectedLocally(
                nameCheck.reason ?: "Display name contains prohibited or inappropriate words."
            )
        }
        if (bio.isNotBlank() && ProfanityFilter.hasProfanity(bio)) {
            return@withContext SubmissionResult.RejectedLocally(
                "Motto contains inappropriate or prohibited words 🛡️"
            )
        }

        lastSubmitTimestamp = now

        val currentProfile = ProfileManager.getProfile(context)
        val trimmedName = displayName.trim()
        val trimmedBio = bio.trim().take(150)
        val preservedApprovedName = currentProfile.lastApprovedDisplayName?.takeIf { it.isNotBlank() } ?: currentProfile.displayName
        val preservedApprovedBio = currentProfile.lastApprovedBio ?: currentProfile.bio
        val preservedApprovedAvatar = currentProfile.lastApprovedAvatar ?: currentProfile.avatarUrl

        val isNameChanged = trimmedName.isNotBlank() && trimmedName != preservedApprovedName.trim()
        val isBioChanged = trimmedBio.isNotBlank() && trimmedBio != preservedApprovedBio.trim()
        val isPhotoPending = LocalAvatarManager.isAvatarPendingUpload(context)
        val isPhotoChanged = isPhotoPending && LocalAvatarManager.hasCustomAvatar(context)

        val rawUserId = AuthManager.getUserId(context)
        val isLoggedIn = AuthManager.isLoggedIn(context) && !AuthManager.isGuest(context) && !rawUserId.isNullOrBlank()

        if (isLoggedIn) {
            if (isPhotoChanged && !canEditFieldToday(context, "image")) {
                LocalAvatarManager.markAvatarPendingUpload(context, false)
                return@withContext SubmissionResult.NetworkError("You can update your profile photo up to $MAX_EDITS_PER_DAY times per day. Try again tomorrow.")
            }
            if (isNameChanged && !canEditFieldToday(context, "name")) {
                return@withContext SubmissionResult.NetworkError("You can update your display name up to $MAX_EDITS_PER_DAY times per day. Try again tomorrow.")
            }
            if (isBioChanged && !canEditFieldToday(context, "bio")) {
                return@withContext SubmissionResult.NetworkError("You can update your motto up to $MAX_EDITS_PER_DAY times per day. Try again tomorrow.")
            }
        }
        val userId = if (!rawUserId.isNullOrBlank()) {
            rawUserId
        } else {
            val androidId = try {
                android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID)
            } catch (_: Exception) { null }
            "guest_${androidId ?: System.currentTimeMillis().toString()}"
        }

        var uploadedPublicPhotoUrl: String? = null
        val avatarFile = if (isPhotoChanged) LocalAvatarManager.getAvatarFile(context) else null

        // Step 2: If photo was changed AND user is authenticated, upload compressed image to Supabase Storage
        if (isLoggedIn && isPhotoChanged && avatarFile != null && avatarFile.exists() && avatarFile.length() > 0) {
            try {
                uploadedPublicPhotoUrl = uploadAvatarToSupabaseStorage(userId, avatarFile)
            } catch (e: Exception) {
                Log.w(TAG, "Supabase storage upload notice: ${e.message}")
            }
        }

        val fallbackPresetEmoji = LocalAvatarManager.resolvePresetToEmoji(avatarPresetId)
        val candidateAvatar = if (avatarUrl.isNotBlank() && (avatarUrl.startsWith("http://") || avatarUrl.startsWith("https://"))) {
            avatarUrl
        } else {
            currentProfile.avatarUrl
        }
        val effectivePublicAvatar = uploadedPublicPhotoUrl ?: if (candidateAvatar.isNotBlank() && (candidateAvatar.startsWith("http://") || candidateAvatar.startsWith("https://"))) {
            candidateAvatar
        } else {
            fallbackPresetEmoji
        }

        val requiresModeration = isLoggedIn && (isNameChanged || isBioChanged || isPhotoChanged)
        val newStatus = if (requiresModeration) ModerationStatus.PENDING_APPROVAL else ModerationStatus.APPROVED
        val pendingName = if (isLoggedIn && isNameChanged) trimmedName else null

        val updatedProfile = currentProfile.copy(
            displayName = trimmedName,
            lastApprovedDisplayName = if (requiresModeration) preservedApprovedName else trimmedName,
            pendingDisplayName = pendingName,
            bio = trimmedBio,
            lastApprovedBio = if (requiresModeration) preservedApprovedBio else trimmedBio,
            targetExam = targetExam.trim().take(40),
            dailyGoalMinutes = dailyGoalMinutes.coerceIn(15, 960),
            avatarPresetId = avatarPresetId,
            avatarUrl = effectivePublicAvatar,
            lastApprovedAvatar = if (requiresModeration) preservedApprovedAvatar else effectivePublicAvatar,
            moderationStatus = newStatus,
            rejectionReason = if (isLoggedIn && (isNameChanged || isBioChanged)) null else currentProfile.rejectionReason,
            updatedAt = System.currentTimeMillis()
        )

        // Save locally first
        ProfileManager.saveProfile(context, updatedProfile)

        // Clear photo pending flag since we processed it
        LocalAvatarManager.markAvatarPendingUpload(context, false)

        // Step 3: Push to Supabase Cloud user_sync_data (if logged in)
        if (isLoggedIn) {
            try {
                val supabaseUrl = BuildConfig.SUPABASE_URL
                val anonKey = BuildConfig.SUPABASE_ANON_KEY

                if (supabaseUrl.isNotBlank() && anonKey.isNotBlank()) {
                    val changedFields = JSONArray().apply {
                        if (isNameChanged) put("name")
                        if (isBioChanged) put("bio")
                        if (isPhotoChanged) put("image")
                    }

                    val pendingJson = JSONObject().apply {
                        put("changed_fields", changedFields)
                        put("display_name", trimmedName)
                        put("displayName", trimmedName)
                        put("last_approved_name", preservedApprovedName)
                        put("mood", trimmedBio)
                        put("bio", trimmedBio)
                        put("last_approved_bio", preservedApprovedBio)
                        put("exam_target", targetExam.trim())
                        put("targetExam", targetExam.trim())
                        put("avatar_preset", avatarPresetId)
                        put("avatarPreset", avatarPresetId)
                        put("avatar_url", effectivePublicAvatar)
                        put("avatarUrl", effectivePublicAvatar)
                        put("last_approved_avatar", preservedApprovedAvatar)
                        put("photo_changed", isPhotoChanged)
                        put("submitted_at", System.currentTimeMillis())
                    }

                    val patchObj = JSONObject().apply {
                        if (requiresModeration) {
                            put("profile_status", "pending")
                            put("pending_profile_json", pendingJson.toString())
                        } else {
                            put("profile_status", "approved")
                            put("user_name", trimmedName)
                            put("profile_image_uri", effectivePublicAvatar)
                            put("pending_profile_json", JSONObject.NULL)
                        }
                        put("updated_at", System.currentTimeMillis())
                    }

                    val encodedUserId = java.net.URLEncoder.encode(rawUserId, "UTF-8")
                    val url = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=eq.$encodedUserId")
                    var authToken = CloudSyncApiClient.resolveAuthToken(context, anonKey)
                    val patchBodyStr = patchObj.toString()

                    var code = -1
                    try {
                        var conn = (url.openConnection() as HttpURLConnection).apply {
                            requestMethod = "PATCH"
                            setRequestProperty("apikey", anonKey)
                            setRequestProperty("Authorization", "Bearer $authToken")
                            setRequestProperty("Content-Type", "application/json")
                            connectTimeout = 8000
                            readTimeout = 8000
                            doOutput = true
                            outputStream.use { os -> os.write(patchBodyStr.toByteArray(Charsets.UTF_8)) }
                        }

                        try {
                            code = conn.responseCode
                        } finally {
                            conn.disconnect()
                        }
                        if (code == 401 && authToken != anonKey) {
                            conn = (url.openConnection() as HttpURLConnection).apply {
                                requestMethod = "PATCH"
                                setRequestProperty("apikey", anonKey)
                                setRequestProperty("Authorization", "Bearer $anonKey")
                                setRequestProperty("Content-Type", "application/json")
                                connectTimeout = 8000
                                readTimeout = 8000
                                doOutput = true
                                outputStream.use { os -> os.write(patchBodyStr.toByteArray(Charsets.UTF_8)) }
                            }
                            try {
                                code = conn.responseCode
                            } finally {
                                conn.disconnect()
                            }
                        }
                    } catch (e: Exception) {
                        lastSubmitTimestamp = 0L
                        Log.e(TAG, "Error syncing profile to Supabase user_sync_data", e)
                        return@withContext SubmissionResult.NetworkError("Failed to sync profile. Check your connection and try again.")
                    }
                    Log.d(TAG, "Profile update PATCH response code: $code")
                    if (code !in 200..299) {
                        lastSubmitTimestamp = 0L
                        return@withContext SubmissionResult.NetworkError("Profile sync failed (HTTP $code). Please try again.")
                    }

                    // Only trigger full cloud sync when no moderation is pending so we never
                    // race with moderate-profile and overwrite user_name / profile_image_uri.
                    if (!requiresModeration) {
                        CloudSyncManager.syncDataToCloud(context, force = true)
                    }
                }
            } catch (e: Exception) {
                lastSubmitTimestamp = 0L
                Log.e(TAG, "Error syncing profile to Supabase user_sync_data", e)
                return@withContext SubmissionResult.NetworkError("Failed to sync profile. Check your connection and try again.")
            }
        }

        // Step 4: Backend Supabase Edge Function handles Gemini moderation on changed_fields
        // and falls back to Telegram only when uncertain or rate-limited.
        if (isLoggedIn && (isNameChanged || isBioChanged || isPhotoChanged)) {
            incrementDailyCounts(context, isNameChanged, isBioChanged, isPhotoChanged)
        }
        val successMsg = "✓ Profile updated."

        return@withContext SubmissionResult.Success(
            isAutoApproved = !isLoggedIn || (!isNameChanged && !isPhotoChanged),
            message = successMsg
        )
    }

    suspend fun refreshProfileStatus(context: Context): UserProfile = withContext(Dispatchers.IO) {
        val current = ProfileManager.getProfile(context)
        // Guard: If not pending moderation, skip network request entirely to save server load
        if (current.moderationStatus != ModerationStatus.PENDING_APPROVAL) {
            return@withContext current
        }

        val rawUserId = AuthManager.getUserId(context)
        if (rawUserId.isNullOrBlank()) return@withContext current

        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return@withContext current

        var conn: HttpURLConnection? = null
        var fallbackConn: HttpURLConnection? = null
        try {
            val userToken = AuthManager.getAccessToken(context)?.takeIf { it.count { c -> c == '.' } == 2 }
            val authToken = userToken ?: anonKey
            val encodedUserId = java.net.URLEncoder.encode(rawUserId, "UTF-8")
            // Fetch status, username, image, and pending json to correctly reconcile upon moderator approval
            val url = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=eq.$encodedUserId&select=profile_status,user_name,profile_image_uri,pending_profile_json,updated_at")
            conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $authToken")
            conn.connectTimeout = 6000
            conn.readTimeout = 6000

            var code = conn.responseCode
            if (code == 401 && authToken != anonKey) {
                conn.disconnect()
                conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.setRequestProperty("apikey", anonKey)
                conn.setRequestProperty("Authorization", "Bearer $anonKey")
                conn.connectTimeout = 6000
                conn.readTimeout = 6000
                code = conn.responseCode
            }

            val responseStr = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else ""
            var arr = if (responseStr.isNotEmpty()) JSONArray(responseStr) else JSONArray()

            // Fallback: If not found by user_id, search by user_email
            val userEmail = AuthManager.getUserEmail(context)
            if (arr.length() == 0 && !userEmail.isNullOrBlank() && userEmail != rawUserId) {
                val encodedEmail = java.net.URLEncoder.encode(userEmail, "UTF-8")
                val fallbackUrl = URL("$supabaseUrl/rest/v1/user_sync_data?or=(user_id.eq.$encodedEmail,user_email.eq.$encodedEmail)&select=profile_status,user_name,profile_image_uri,pending_profile_json,updated_at")
                fallbackConn = fallbackUrl.openConnection() as HttpURLConnection
                fallbackConn.requestMethod = "GET"
                fallbackConn.setRequestProperty("apikey", anonKey)
                fallbackConn.setRequestProperty("Authorization", "Bearer $authToken")
                fallbackConn.connectTimeout = 6000
                fallbackConn.readTimeout = 6000
                if (fallbackConn.responseCode in 200..299) {
                    val fallbackStr = fallbackConn.inputStream.bufferedReader().use { it.readText() }
                    if (fallbackStr.isNotEmpty()) {
                        arr = JSONArray(fallbackStr)
                    }
                }
            }

            if (arr.length() > 0) {
                val record = arr.getJSONObject(0)
                val changed = ProfileManager.updateFromCloudRecord(context, record)
                Log.d(TAG, "Profile status successfully refreshed from Supabase: status=${record.optString("profile_status")}, changed=$changed")
                val updated = ProfileManager.getProfile(context)
                if (!LocalAvatarManager.hasCustomAvatar(context) &&
                    (updated.avatarUrl.startsWith("http://") || updated.avatarUrl.startsWith("https://"))
                ) {
                    LocalAvatarManager.downloadAndSaveRemoteAvatar(context, updated.avatarUrl)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to refresh profile status from cloud: ${e.message}")
        } finally {
            conn?.disconnect()
            fallbackConn?.disconnect()
        }

        return@withContext ProfileManager.getProfile(context)
    }

    /**
     * Silently polls Supabase briefly after a profile edit so the app picks up
     * Edge Function auto-approval/rejection within seconds without leaving the app.
     */
    suspend fun awaitModerationResult(
        context: Context,
        onResolved: suspend (UserProfile) -> Unit
    ) = withContext(Dispatchers.IO) {
        val backoffMs = longArrayOf(2000L, 3000L, 4000L)
        for (waitMs in backoffMs) {
            if (ProfileManager.getProfile(context).moderationStatus != ModerationStatus.PENDING_APPROVAL) {
                break
            }
            delay(waitMs)
            val updated = refreshProfileStatus(context)
            if (updated.moderationStatus != ModerationStatus.PENDING_APPROVAL) {
                if (updated.moderationStatus == ModerationStatus.REJECTED) {
                    ProfileManager.acknowledgeRejection(context)
                } else if (updated.moderationStatus == ModerationStatus.APPROVED) {
                    CloudSyncManager.syncDataToCloud(context, force = true)
                }
                LeaderboardManager.clearCache()
                onResolved(ProfileManager.getProfile(context))
                return@withContext
            }
        }
    }

    internal fun uploadAvatarToSupabaseStorage(userId: String, file: File): String? {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return null

        val fileName = "user_${userId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}_${System.currentTimeMillis()}.jpg"
        val uploadUrl = URL("$supabaseUrl/storage/v1/object/avatars/$fileName")
        val conn = uploadUrl.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $anonKey")
            conn.setRequestProperty("Content-Type", "image/jpeg")
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.doOutput = true

            FileInputStream(file).use { fis ->
                conn.outputStream.use { os ->
                    fis.copyTo(os)
                }
            }

            val code = conn.responseCode
            if (code in 200..299) {
                val publicUrl = "$supabaseUrl/storage/v1/object/public/avatars/$fileName"
                Log.i(TAG, "Successfully uploaded avatar to Supabase Storage: $publicUrl")
                return publicUrl
            } else {
                Log.w(TAG, "Supabase storage upload failed with HTTP $code")
                return null
            }
        } finally {
            conn.disconnect()
        }
    }
}
