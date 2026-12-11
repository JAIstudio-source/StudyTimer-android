package com.madeby.JAI

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Announcement / broadcast payload dispatched to users.
 * Supports informational updates, warnings, maintenance alerts, and critical error notices.
 */
data class BroadcastMessage(
    val id: String,
    val title: String,
    val message: String,
    val type: String = "info", // "info", "warning", "error", "maintenance"
    val canDismiss: Boolean = true,
    val actionUrl: String? = null,
    val actionText: String? = null,
    val minVersionCode: Int = 0,
    val maxVersionCode: Int = Int.MAX_VALUE
)

/**
 * Manifest information parsed from version.json / Supabase.
 */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val url: String,
    val apkUrl: String?,
    val releaseNotes: String?,
    val minSupportedVersionCode: Int = 0,
    val forceUpdate: Boolean = false,
    val broadcast: BroadcastMessage? = null
) {
    val hasReleaseNotes: Boolean get() = !releaseNotes.isNullOrBlank()

    /**
     * Determines whether the current installed version is blocked from proceeding
     * without installing this mandatory update.
     */
    fun isHardBlocked(currentVersion: Long): Boolean =
        versionCode > currentVersion && (forceUpdate || currentVersion < minSupportedVersionCode)
}

object UpdateChecker {

    private const val MANIFEST_URL = "https://raw.githubusercontent.com/JAIstudio-source/StudyTimer/main/version.json"
    private const val FALLBACK_URL = "https://studytimer.site/?download=true"
    private val TRUSTED_HOSTS = setOf(
        "github.com",
        "raw.githubusercontent.com",
        "studytimer.site",
        "jaistudio-source.github.io"
    )

    fun isTrustedExternalUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            val parsed = URL(rawUrl.trim())
            if (!parsed.protocol.equals("https", ignoreCase = true)) return false
            val host = parsed.host.lowercase()
            TRUSTED_HOSTS.any { host == it || host.endsWith(".$it") }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun check(context: Context? = null): UpdateInfo? = withContext(Dispatchers.IO) {
        val userId = context?.let { AuthManager.getUserId(it)?.trim()?.takeIf { id -> id.isNotBlank() } }
        runCatching { fetch(userId) }.getOrNull()
    }

    fun check(context: Context, onResult: (UpdateInfo?) -> Unit) {
        CoroutineScope(Dispatchers.IO).launch {
            val userId = AuthManager.getUserId(context)?.trim()?.takeIf { it.isNotBlank() }
            val result = runCatching { fetch(userId) }.getOrNull()
            withContext(Dispatchers.Main) {
                onResult(result)
            }
        }
    }

    fun parseUpdateInfo(body: String): UpdateInfo? {
        return runCatching {
            val json = JSONObject(body)
            val versionCode = json.optInt("versionCode", -1)
            val versionName = json.optString("versionName", "")
            val rawUrl = json.optString("url", "").ifBlank { FALLBACK_URL }
            val url = if (isTrustedExternalUrl(rawUrl)) rawUrl else FALLBACK_URL
            val rawApkUrl = json.optString("apkUrl", "").ifBlank { null }
            val apkUrl = rawApkUrl?.takeIf { isTrustedExternalUrl(it) }
            val releaseNotes = if (json.has("releaseNotes") && !json.isNull("releaseNotes")) {
                json.optString("releaseNotes").ifBlank { null }
            } else null
            val minSupportedVersionCode = json.optInt("minSupportedVersionCode", 0)
            val forceUpdate = json.optBoolean("forceUpdate", false)

            var broadcast: BroadcastMessage? = null
            if (json.has("broadcast") && !json.isNull("broadcast")) {
                val bObj = json.optJSONObject("broadcast")
                if (bObj != null) {
                    val bId = bObj.optString("id", "").trim()
                    val msg = bObj.optString("message", "")
                    if (bId.isNotEmpty() && msg.isNotBlank()) {
                        val rawActionUrl = bObj.optString("actionUrl", "").ifBlank { null }
                        broadcast = BroadcastMessage(
                            id = bId,
                            title = bObj.optString("title", "Announcement"),
                            message = msg,
                            type = bObj.optString("type", "info"),
                            canDismiss = bObj.optBoolean("canDismiss", true),
                            actionUrl = rawActionUrl?.takeIf { isTrustedExternalUrl(it) },
                            actionText = bObj.optString("actionText", "").ifBlank { null },
                            minVersionCode = bObj.optInt("minVersionCode", 0),
                            maxVersionCode = bObj.optInt("maxVersionCode", Int.MAX_VALUE)
                        )
                    }
                }
            }

            if (versionCode <= 0) return null
            UpdateInfo(
                versionCode = versionCode,
                versionName = versionName,
                url = url,
                apkUrl = apkUrl,
                releaseNotes = releaseNotes,
                minSupportedVersionCode = minSupportedVersionCode,
                forceUpdate = forceUpdate,
                broadcast = broadcast
            )
        }.getOrNull()
    }

    private fun fetch(userId: String? = null): UpdateInfo? {
        val connection = URL(MANIFEST_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 10000
        connection.readTimeout = 10000
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", "application/json")
        var info: UpdateInfo? = null
        try {
            if (connection.responseCode == HttpURLConnection.HTTP_OK) {
                val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
                info = parseUpdateInfo(body)
            }
        } finally {
            connection.disconnect()
        }

        // Targeted user broadcast takes precedence over manifest/global broadcasts
        val sbBroadcast = fetchActiveSupabaseBroadcast(userId)
        if (info != null && sbBroadcast != null && (info.broadcast == null || !userId.isNullOrBlank())) {
            info = info.copy(broadcast = sbBroadcast)
        }
        return info
    }

    fun fetchActiveSupabaseBroadcast(userId: String? = null): BroadcastMessage? {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return null

        // 1. Check individual user-targeted broadcast first
        if (!userId.isNullOrBlank()) {
            val encodedId = java.net.URLEncoder.encode(userId, "UTF-8")
            val targeted = querySupabaseBroadcast(
                "$supabaseUrl/rest/v1/app_broadcasts?is_active=eq.true&target_user_id=eq.$encodedId&order=created_at.desc&limit=1",
                anonKey
            )
            if (targeted != null) return targeted
        }

        // 2. Fallback to global broadcast (target_user_id is null)
        return querySupabaseBroadcast(
            "$supabaseUrl/rest/v1/app_broadcasts?is_active=eq.true&target_user_id=is.null&order=created_at.desc&limit=1",
            anonKey
        )
    }

    private fun querySupabaseBroadcast(endpoint: String, anonKey: String): BroadcastMessage? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(endpoint).openConnection() as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.requestMethod = "GET"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $anonKey")
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            val array = JSONArray(body)
            if (array.length() == 0) return null
            val obj = array.getJSONObject(0)
            val msg = obj.optString("message", "")
            if (msg.isBlank()) return null
            val rawActionUrl = obj.optString("action_url", obj.optString("actionUrl", "")).ifBlank { null }
            BroadcastMessage(
                id = obj.optString("id", "sb_notice"),
                title = obj.optString("title", "Announcement"),
                message = msg,
                type = obj.optString("type", "info"),
                canDismiss = obj.optBoolean("can_dismiss", obj.optBoolean("canDismiss", true)),
                actionUrl = rawActionUrl?.takeIf { isTrustedExternalUrl(it) },
                actionText = obj.optString("action_text", obj.optString("actionText", "")).ifBlank { null },
                minVersionCode = obj.optInt("min_version_code", obj.optInt("minVersionCode", 0)),
                maxVersionCode = obj.optInt("max_version_code", obj.optInt("maxVersionCode", Int.MAX_VALUE))
            )
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
