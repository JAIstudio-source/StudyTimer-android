package com.madeby.JAI

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONObject

enum class ModerationStatus {
    APPROVED,
    PENDING_APPROVAL,
    REJECTED,
    NONE
}

data class UserProfile(
    val displayName: String = "Student",
    val lastApprovedDisplayName: String? = null,
    val pendingDisplayName: String? = null,
    val bio: String = "",
    val lastApprovedBio: String? = null,
    val targetExam: String = "Self-Study",
    val dailyGoalMinutes: Int = 120,
    val avatarUrl: String = "",
    val lastApprovedAvatar: String? = null,
    val avatarPresetId: String = "avatar_default",
    val moderationStatus: ModerationStatus = ModerationStatus.APPROVED,
    val rejectionReason: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

data class ExamCategory(
    val emoji: String,
    val name: String,
    val description: String,
    val subGroups: List<Pair<String, List<String>>> = emptyList()
)

object ExamCatalog {
    val categories: List<ExamCategory> = listOf(
        ExamCategory(
            emoji = "🎯",
            name = "Competitive Exams",
            description = "UPSC, JEE, NEET, GATE, SSC, Banking, CAT & more",
            subGroups = listOf(
                "Engineering & Science" to listOf(
                    "JEE Main & Advanced",
                    "GATE",
                    "BITSAT",
                    "VITEEE / SRMJEEE / MHT-CET",
                    "KCET / WBJEE / COMEDK",
                    "CSIR NET",
                    "ISRO / BARC"
                ),
                "Medical & Healthcare" to listOf(
                    "NEET UG",
                    "NEET PG / INI-CET",
                    "AIIMS Nursing / Paramedical",
                    "FMGE"
                ),
                "Civil Services & Defence" to listOf(
                    "UPSC CSE (IAS / IPS)",
                    "State PSC (PCS)",
                    "UPSC NDA / CDS / CAPF",
                    "AFCAT / Agniveer"
                ),
                "SSC & Railways" to listOf(
                    "SSC CGL / CHSL / MTS",
                    "SSC GD / CPO / Stenographer",
                    "RRB NTPC / Group D / ALP"
                ),
                "Banking & Insurance" to listOf(
                    "IBPS PO / Clerk",
                    "SBI PO / Clerk",
                    "RBI Grade B / Assistant",
                    "NABARD / SEBI",
                    "LIC AAO / ADO"
                ),
                "Management & Commerce" to listOf(
                    "CAT / XAT / SNAP / NMAT",
                    "CA (Foundation / Inter / Final)",
                    "CS / CMA"
                ),
                "Law, Teaching & University" to listOf(
                    "CLAT / AILET",
                    "CUET UG / PG",
                    "UGC NET",
                    "CTET / TET / KVS / DSSSB",
                    "NIFT / NID / UCEED"
                ),
                "Abroad & Global" to listOf(
                    "GRE / GMAT",
                    "IELTS / TOEFL / SAT"
                ),
                "Other" to listOf(
                    "Other Competitive Exam"
                )
            )
        ),
        ExamCategory(
            emoji = "📖",
            name = "School & Board Exams",
            description = "CBSE, ICSE, State Boards, Class 6–12 & Olympiads",
            subGroups = listOf(
                "Boards & School" to listOf(
                    "CBSE Board (Class 10 / 12)",
                    "ICSE / ISC Board",
                    "State Board (Class 10 / 12)",
                    "Class 6–9 Foundation",
                    "Olympiads / NTSE / KVPY"
                )
            )
        ),
        ExamCategory(
            emoji = "🎓",
            name = "College & University",
            description = "Degree coursework, semester finals, lab & thesis",
            subGroups = listOf(
                "Degrees & Streams" to listOf(
                    "B.Tech / B.E. Engineering",
                    "MBBS / Medical",
                    "B.Sc / M.Sc",
                    "B.Com / M.Com / BBA / MBA",
                    "B.A / M.A / Humanities",
                    "LLB / Law"
                )
            )
        ),
        ExamCategory(
            emoji = "💻",
            name = "Programming & Tech",
            description = "Coding practice, personal projects & software skills",
            subGroups = listOf(
                "Tech Tracks" to listOf(
                    "DSA & Coding Interviews",
                    "Web / App Development",
                    "AI / ML & Data Science",
                    "Cloud / DevOps / Cybersecurity"
                )
            )
        ),
        ExamCategory(
            emoji = "⚡",
            name = "Self-Study",
            description = "Deep reading, languages, writing & skill building",
            subGroups = listOf(
                "Personal Mastery" to listOf(
                    "Languages & Reading",
                    "Skill Building & Hobbies"
                )
            )
        )
    )

    fun findCategoryForSelection(selection: String): ExamCategory? {
        return categories.firstOrNull { cat ->
            cat.name.equals(selection, ignoreCase = true) ||
                cat.subGroups.any { (_, items) -> items.any { it.equals(selection, ignoreCase = true) } }
        }
    }
}

object ProfileManager {
    private const val PREFS_NAME = "StudyTimerPrefs"
    private const val KEY_PROFILE_JSON = "__user_profile__"
    private const val KEY_REJECTION_ACKNOWLEDGED = "profile_rejection_acknowledged"
    private const val KEY_PENDING_REJECTION_NOTICE = "__pending_rejection_notice__"
    private const val KEY_LAST_NOTIFIED_SUBMIT_TS = "__last_notified_rejection_submit_ts__"
    private const val TAG = "ProfileManager"

    fun consumePendingRejectionNotice(context: Context): String? {
        val prefs = getPrefs(context)
        val msg = prefs.getString(KEY_PENDING_REJECTION_NOTICE, null)?.trim()
        if (!msg.isNullOrBlank()) {
            prefs.edit().remove(KEY_PENDING_REJECTION_NOTICE).apply()
            return msg
        }
        return null
    }

    fun isRejectionAcknowledged(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_REJECTION_ACKNOWLEDGED, false)
    }

    fun acknowledgeRejection(context: Context) {
        getPrefs(context).edit().putBoolean(KEY_REJECTION_ACKNOWLEDGED, true).apply()
        val current = getProfile(context)
        if (current.moderationStatus == ModerationStatus.REJECTED || current.rejectionReason != null) {
            val updated = current.copy(
                moderationStatus = ModerationStatus.APPROVED,
                rejectionReason = null,
                updatedAt = System.currentTimeMillis()
            )
            saveProfile(context, updated)
        }
    }

    fun resetRejectionAcknowledgment(context: Context) {
        getPrefs(context).edit().putBoolean(KEY_REJECTION_ACKNOWLEDGED, false).apply()
    }

    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getProfile(context: Context): UserProfile {
        val prefs = getPrefs(context)
        val rawJson = prefs.getString(KEY_PROFILE_JSON, null)
        val authName = AuthManager.getUserName(context) ?: "Student"
        val customName = prefs.getString("custom_display_name", null)
        val defaultName = if (!customName.isNullOrBlank() && customName != "Student") customName else authName

        if (rawJson.isNullOrBlank()) {
            return UserProfile(
                displayName = defaultName,
                lastApprovedDisplayName = defaultName,
                avatarUrl = AuthManager.getProfileImageUri(context) ?: "",
                lastApprovedAvatar = AuthManager.getProfileImageUri(context) ?: ""
            )
        }

        return try {
            val json = JSONObject(rawJson)
            val statusStr = json.optString("moderationStatus", json.optString("displayNameStatus", "APPROVED"))
            val status = when (statusStr.uppercase()) {
                "PENDING", "PENDING_APPROVAL" -> ModerationStatus.PENDING_APPROVAL
                "REJECTED" -> if (isRejectionAcknowledged(context)) ModerationStatus.APPROVED else ModerationStatus.REJECTED
                "NONE" -> ModerationStatus.NONE
                else -> ModerationStatus.APPROVED
            }

            val savedDisplayName = json.optString("displayName", defaultName)
            val savedLastApproved = if (json.has("lastApprovedDisplayName") && !json.isNull("lastApprovedDisplayName")) {
                json.getString("lastApprovedDisplayName")
            } else {
                savedDisplayName
            }

            val savedAvatar = json.optString("avatarUrl", AuthManager.getProfileImageUri(context) ?: "")
            val savedLastAvatar = if (json.has("lastApprovedAvatar") && !json.isNull("lastApprovedAvatar")) {
                json.getString("lastApprovedAvatar")
            } else {
                savedAvatar
            }

            val savedBio = json.optString("bio", "")
            val savedLastBio = if (json.has("lastApprovedBio") && !json.isNull("lastApprovedBio")) {
                json.getString("lastApprovedBio")
            } else {
                savedBio
            }

            UserProfile(
                displayName = savedDisplayName,
                lastApprovedDisplayName = savedLastApproved,
                pendingDisplayName = if (json.has("pendingDisplayName") && !json.isNull("pendingDisplayName")) json.getString("pendingDisplayName") else null,
                bio = savedBio,
                lastApprovedBio = savedLastBio,
                targetExam = json.optString("targetExam", "Self-Study"),
                dailyGoalMinutes = json.optInt("dailyGoalMinutes", 120),
                avatarUrl = savedAvatar,
                lastApprovedAvatar = savedLastAvatar,
                avatarPresetId = json.optString("avatarPresetId", "avatar_default"),
                moderationStatus = status,
                rejectionReason = if (json.has("rejectionReason") && !json.isNull("rejectionReason")) json.getString("rejectionReason") else null,
                updatedAt = json.optLong("updatedAt", System.currentTimeMillis())
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing UserProfile JSON", e)
            UserProfile(displayName = defaultName, lastApprovedDisplayName = defaultName)
        }
    }

    fun saveProfile(context: Context, profile: UserProfile) {
        val effectiveLastApproved = profile.lastApprovedDisplayName ?: profile.displayName
        val effectiveLastBio = profile.lastApprovedBio ?: profile.bio
        val effectiveLastAvatar = profile.lastApprovedAvatar ?: profile.avatarUrl

        val json = JSONObject().apply {
            put("displayName", profile.displayName)
            put("lastApprovedDisplayName", effectiveLastApproved)
            put("pendingDisplayName", profile.pendingDisplayName ?: JSONObject.NULL)
            put("bio", profile.bio)
            put("lastApprovedBio", effectiveLastBio)
            put("targetExam", profile.targetExam)
            put("dailyGoalMinutes", profile.dailyGoalMinutes)
            put("avatarUrl", profile.avatarUrl)
            put("lastApprovedAvatar", effectiveLastAvatar)
            put("avatarPresetId", profile.avatarPresetId)
            put("moderationStatus", profile.moderationStatus.name)
            put("rejectionReason", profile.rejectionReason ?: JSONObject.NULL)
            put("updatedAt", profile.updatedAt)
        }

        getPrefs(context).edit().apply {
            putString(KEY_PROFILE_JSON, json.toString())
            putString("custom_display_name", profile.displayName)
            apply()
        }

        // Keep AuthManager aligned with active approved name
        if (profile.moderationStatus == ModerationStatus.APPROVED && profile.displayName.isNotBlank()) {
            AuthManager.updateUserName(context, profile.displayName)
        }

        BackupManager(context).markDataModified()
    }

    fun getEffectiveDisplayName(context: Context): String {
        val profile = getProfile(context)
        return if (profile.displayName.isNotBlank() && profile.displayName != "Student") {
            profile.displayName
        } else {
            AuthManager.getUserName(context) ?: "Student"
        }
    }

    /**
     * Returns the display name safe for public leaderboards / cloud user_name.
     * While a name edit is pending backend review, keeps the last approved name live.
     */
    fun getPublicDisplayName(context: Context): String {
        val profile = getProfile(context)
        if (profile.moderationStatus == ModerationStatus.PENDING_APPROVAL) {
            val approved = profile.lastApprovedDisplayName?.trim()
            if (!approved.isNullOrBlank() && approved != "Student") {
                return approved
            }
            return AuthManager.getUserName(context)?.takeIf { it.isNotBlank() } ?: "Student"
        }
        return getEffectiveDisplayName(context)
    }

    fun getPublicAvatarUrl(context: Context): String {
        val profile = getProfile(context)
        val candidate = if (profile.moderationStatus == ModerationStatus.PENDING_APPROVAL) {
            profile.lastApprovedAvatar?.trim() ?: ""
        } else {
            profile.avatarUrl.trim()
        }
        if (candidate.isNotBlank() && (candidate.startsWith("http://") || candidate.startsWith("https://") || candidate.startsWith("data:"))) {
            return candidate
        }
        val authUri = AuthManager.getProfileImageUri(context)?.trim() ?: ""
        if (authUri.startsWith("http://") || authUri.startsWith("https://")) {
            return authUri
        }
        return ""
    }

    fun getEffectiveAvatarUrl(context: Context): String {
        val profile = getProfile(context)
        val custom = profile.avatarUrl.trim()
        if (custom.isNotBlank() && (custom.startsWith("http://") || custom.startsWith("https://") || custom.startsWith("data:"))) {
            return custom
        }
        val authUri = AuthManager.getProfileImageUri(context)?.trim() ?: ""
        if (authUri.startsWith("http://") || authUri.startsWith("https://")) {
            return authUri
        }
        if (LocalAvatarManager.hasCustomAvatar(context)) {
            return LocalAvatarManager.getAvatarFile(context).absolutePath
        }
        return ""
    }

    fun updateFromCloudRecord(context: Context, cloudRecord: JSONObject): Boolean {
        return try {
            val statusStr = cloudRecord.optString("profile_status", "").trim().lowercase()
            val current = getProfile(context)
            val cloudUserName = cloudRecord.optString("user_name", "").trim()
            val cloudImageUri = cloudRecord.optString("profile_image_uri", "").trim()
            val pendingJsonStr = cloudRecord.optString("pending_profile_json", "").trim()
            val pendingJson = if (pendingJsonStr.isNotBlank() && pendingJsonStr != "null") {
                try { JSONObject(pendingJsonStr) } catch (_: Exception) { null }
            } else null

            val pendingNameFromCloud = pendingJson?.optString("displayName", pendingJson.optString("display_name", ""))?.trim()
            val pendingBioFromCloud = pendingJson?.optString("bio", pendingJson.optString("mood", ""))?.trim()
            val pendingExamFromCloud = pendingJson?.optString("targetExam", pendingJson.optString("exam_target", ""))?.trim()
            val pendingAvatarFromCloud = pendingJson?.optString("avatarUrl", pendingJson.optString("avatar_url", ""))?.trim()
            val moderatedDecisions = pendingJson?.optJSONObject("moderated_decisions")
            val submittedAt = pendingJson?.optLong("submitted_at", 0L) ?: 0L

            val newStatus = when (statusStr) {
                "approved" -> ModerationStatus.APPROVED
                "rejected" -> ModerationStatus.REJECTED
                "pending" -> ModerationStatus.PENDING_APPROVAL
                else -> current.moderationStatus
            }

            val finalDisplayName = when (newStatus) {
                ModerationStatus.APPROVED -> {
                    when {
                        !pendingNameFromCloud.isNullOrBlank() && pendingNameFromCloud != "Student" -> pendingNameFromCloud
                        !current.pendingDisplayName.isNullOrBlank() -> current.pendingDisplayName
                        cloudUserName.isNotBlank() && cloudUserName != "Student" && cloudUserName != "null" -> cloudUserName
                        else -> current.displayName
                    }
                }
                ModerationStatus.REJECTED -> {
                    // Strictly revert to last approved display name
                    current.lastApprovedDisplayName ?: (if (cloudUserName.isNotBlank() && cloudUserName != "Student") cloudUserName else "Student")
                }
                ModerationStatus.PENDING_APPROVAL -> {
                    current.displayName.ifBlank { current.lastApprovedDisplayName ?: "Student" }
                }
                else -> current.displayName
            }

            val finalAvatar = when (newStatus) {
                ModerationStatus.APPROVED -> {
                    when {
                        !pendingAvatarFromCloud.isNullOrBlank() && pendingAvatarFromCloud != "null" -> pendingAvatarFromCloud
                        cloudImageUri.isNotBlank() && cloudImageUri != "null" -> cloudImageUri
                        else -> current.avatarUrl
                    }
                }
                ModerationStatus.REJECTED -> {
                    current.lastApprovedAvatar ?: cloudImageUri.takeIf { it.isNotBlank() && it != "null" } ?: ""
                }
                ModerationStatus.PENDING_APPROVAL -> {
                    when {
                        current.avatarUrl.isNotBlank() -> current.avatarUrl
                        !pendingAvatarFromCloud.isNullOrBlank() && pendingAvatarFromCloud != "null" -> pendingAvatarFromCloud
                        cloudImageUri.isNotBlank() && cloudImageUri != "null" -> cloudImageUri
                        else -> ""
                    }
                }
                else -> {
                    if (cloudImageUri.isNotBlank() && cloudImageUri != "null") cloudImageUri else current.avatarUrl
                }
            }

            val finalBio = when (newStatus) {
                ModerationStatus.APPROVED -> {
                    if (pendingJson != null && (pendingJson.has("bio") || pendingJson.has("mood"))) {
                        pendingBioFromCloud ?: ""
                    } else {
                        current.bio
                    }
                }
                ModerationStatus.REJECTED -> current.lastApprovedBio ?: ""
                else -> current.bio
            }

            val nameRejected = moderatedDecisions?.optString("name") == "reject" ||
                (newStatus == ModerationStatus.REJECTED && current.pendingDisplayName != null)
            val bioRejected = moderatedDecisions?.optString("bio") == "reject"
            val imageRejected = moderatedDecisions?.optString("image") == "reject" ||
                (newStatus == ModerationStatus.REJECTED && current.avatarUrl != finalAvatar)

            if (imageRejected) {
                LocalAvatarManager.markAvatarPendingUpload(context, false)
                LocalAvatarManager.deleteAvatar(context)
                if (finalAvatar.startsWith("http://") || finalAvatar.startsWith("https://")) {
                    AuthManager.saveProfileImageUri(context, finalAvatar)
                }
            }

            if ((nameRejected || bioRejected || imageRejected) && current.moderationStatus == ModerationStatus.PENDING_APPROVAL) {
                val prefs = getPrefs(context)
                val lastNotifiedTs = prefs.getLong(KEY_LAST_NOTIFIED_SUBMIT_TS, 0L)
                if (submittedAt == 0L || submittedAt != lastNotifiedTs) {
                    val parts = mutableListOf<String>()
                    if (nameRejected) parts.add("display name")
                    if (bioRejected) parts.add("motto")
                    if (imageRejected) parts.add("profile photo")
                    val joined = when (parts.size) {
                        1 -> parts[0]
                        2 -> "${parts[0]} and ${parts[1]}"
                        else -> "${parts[0]}, ${parts[1]}, and ${parts[2]}"
                    }
                    val verb = if (parts.size == 1) "was" else "were"
                    val notice = "Your $joined didn't follow our community guidelines, so your previous $joined $verb kept."
                    prefs.edit()
                        .putString(KEY_PENDING_REJECTION_NOTICE, notice)
                        .putLong(KEY_LAST_NOTIFIED_SUBMIT_TS, submittedAt)
                        .apply()
                }
            }

            val resolvedStatus = if (newStatus == ModerationStatus.REJECTED) ModerationStatus.APPROVED else newStatus

            val updated = current.copy(
                displayName = finalDisplayName,
                lastApprovedDisplayName = if (resolvedStatus == ModerationStatus.APPROVED) finalDisplayName else current.lastApprovedDisplayName,
                pendingDisplayName = if (resolvedStatus == ModerationStatus.APPROVED) null else (current.pendingDisplayName ?: pendingNameFromCloud),
                bio = finalBio,
                lastApprovedBio = if (resolvedStatus == ModerationStatus.APPROVED) finalBio else current.lastApprovedBio,
                targetExam = if (resolvedStatus == ModerationStatus.APPROVED && !pendingExamFromCloud.isNullOrBlank()) pendingExamFromCloud else current.targetExam,
                avatarUrl = finalAvatar,
                lastApprovedAvatar = if (resolvedStatus == ModerationStatus.APPROVED && finalAvatar.isNotBlank()) finalAvatar else (current.lastApprovedAvatar ?: cloudImageUri.takeIf { it.isNotBlank() && it != "null" }),
                moderationStatus = resolvedStatus,
                rejectionReason = null,
                updatedAt = System.currentTimeMillis()
            )

            saveProfile(context, updated)

            if (resolvedStatus == ModerationStatus.APPROVED && finalDisplayName.isNotBlank() && finalDisplayName != "Student") {
                AuthManager.updateUserName(context, finalDisplayName)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update profile from cloud record", e)
            false
        }
    }

    fun updateFromCloudJson(context: Context, profileJsonObj: JSONObject): Boolean {
        return try {
            val statusStr = profileJsonObj.optString("moderationStatus", profileJsonObj.optString("profileStatus", profileJsonObj.optString("displayNameStatus", "APPROVED")))
            val status = when (statusStr.uppercase()) {
                "PENDING", "PENDING_APPROVAL" -> ModerationStatus.PENDING_APPROVAL
                "REJECTED" -> if (isRejectionAcknowledged(context)) ModerationStatus.APPROVED else ModerationStatus.REJECTED
                "NONE" -> ModerationStatus.NONE
                else -> ModerationStatus.APPROVED
            }

            val current = getProfile(context)
            val incomingName = profileJsonObj.optString("displayName", profileJsonObj.optString("display_name", "")).trim()
            val cloudLastApproved = if (profileJsonObj.has("lastApprovedDisplayName") && !profileJsonObj.isNull("lastApprovedDisplayName")) {
                profileJsonObj.getString("lastApprovedDisplayName")
            } else {
                current.lastApprovedDisplayName
            }

            val finalName = when (status) {
                ModerationStatus.APPROVED -> {
                    if (incomingName.isNotBlank() && incomingName != "Student" && incomingName != "null") {
                        incomingName
                    } else {
                        current.pendingDisplayName ?: current.displayName
                    }
                }
                ModerationStatus.REJECTED -> {
                    // Strictly revert to last approved display name
                    cloudLastApproved ?: current.lastApprovedDisplayName ?: "Student"
                }
                ModerationStatus.PENDING_APPROVAL -> {
                    current.displayName.ifBlank { current.lastApprovedDisplayName ?: "Student" }
                }
                else -> {
                    if (incomingName.isNotBlank() && incomingName != "null") incomingName else current.displayName
                }
            }

            val incomingAvatar = profileJsonObj.optString("avatarUrl", profileJsonObj.optString("avatar_url", profileJsonObj.optString("avatarPreset", ""))).trim()

            val updated = current.copy(
                displayName = finalName,
                lastApprovedDisplayName = if (status == ModerationStatus.APPROVED) finalName else cloudLastApproved,
                pendingDisplayName = if (status == ModerationStatus.APPROVED || status == ModerationStatus.REJECTED) null else (if (profileJsonObj.has("pendingDisplayName") && !profileJsonObj.isNull("pendingDisplayName")) profileJsonObj.getString("pendingDisplayName") else current.pendingDisplayName),
                bio = if (status == ModerationStatus.REJECTED) "" else profileJsonObj.optString("bio", profileJsonObj.optString("mood", current.bio)).ifBlank { current.bio },
                targetExam = profileJsonObj.optString("targetExam", profileJsonObj.optString("exam_target", current.targetExam)).ifBlank { current.targetExam },
                dailyGoalMinutes = profileJsonObj.optInt("dailyGoalMinutes", current.dailyGoalMinutes).coerceAtLeast(15),
                avatarUrl = if (status == ModerationStatus.REJECTED) (current.lastApprovedAvatar ?: current.avatarUrl) else (if (incomingAvatar.isNotBlank()) incomingAvatar else current.avatarUrl),
                moderationStatus = status,
                rejectionReason = if (status == ModerationStatus.REJECTED) "Your recent profile edit was rejected by moderators. Reverted to previous approved profile." else null,
                updatedAt = profileJsonObj.optLong("updatedAt", System.currentTimeMillis())
            )

            saveProfile(context, updated)

            if (status == ModerationStatus.APPROVED && finalName.isNotBlank() && finalName != "Student") {
                AuthManager.updateUserName(context, finalName)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update profile from cloud JSON", e)
            false
        }
    }

    fun saveDraftForm(context: Context, name: String?, bio: String?, exam: String?) {
        getPrefs(context).edit().apply {
            if (name != null) {
                val trimmed = name.trim()
                if (trimmed.isEmpty()) {
                    remove("__draft_profile_name__")
                } else {
                    putString("__draft_profile_name__", trimmed)
                }
            }
            if (bio != null) putString("__draft_profile_bio__", bio)
            if (exam != null) putString("__draft_profile_exam__", exam)
            apply()
        }
    }

    fun getDraftName(context: Context): String? {
        val raw = getPrefs(context).getString("__draft_profile_name__", null)
        return raw?.trim()?.takeIf { it.isNotBlank() }
    }

    fun getDraftBio(context: Context): String? = getPrefs(context).getString("__draft_profile_bio__", null)
    fun getDraftExam(context: Context): String? = getPrefs(context).getString("__draft_profile_exam__", null)

    fun clearDraftForm(context: Context) {
        getPrefs(context).edit().apply {
            remove("__draft_profile_name__")
            remove("__draft_profile_bio__")
            remove("__draft_profile_exam__")
            apply()
        }
    }

    fun cancelPendingApproval(context: Context) {
        val current = getProfile(context)
        val updated = current.copy(
            moderationStatus = ModerationStatus.APPROVED,
            pendingDisplayName = null,
            rejectionReason = null,
            updatedAt = System.currentTimeMillis()
        )
        saveProfile(context, updated)
        clearDraftForm(context)
    }
}
