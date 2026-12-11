package com.madeby.JAI

import android.content.Context
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Supabase REST & Auth HTTP transport layer for [CloudSyncManager].
 */
internal object CloudSyncApiClient {

    private const val TAG = "CloudSyncApiClient"
    private val refreshLock = Any()

    data class UpsertResponse(
        val code: Int,
        val responseBody: String,
        val usedAnonKey: Boolean
    )

    fun isUsableSupabaseJwt(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        val parts = token.split(".")
        if (parts.size != 3) return false
        return try {
            val payloadBytes = Base64.decode(
                parts[1],
                Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
            )
            val json = JSONObject(String(payloadBytes, Charsets.UTF_8))
            val iss = json.optString("iss", "")
            if (iss.contains("google", ignoreCase = true) || iss.contains("accounts.google.com", ignoreCase = true)) {
                false
            } else {
                val exp = json.optLong("exp", 0L)
                !(exp > 0L && (System.currentTimeMillis() / 1000L) >= (exp - 30L))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decode JWT payload; treating token as unusable", e)
            false
        }
    }

    fun refreshAccessToken(context: Context, supabaseUrl: String, anonKey: String): String? {
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return null
        synchronized(refreshLock) {
            val current = AuthManager.getAccessToken(context)?.trim()
            if (isUsableSupabaseJwt(current)) return current

            val refreshToken = AuthManager.getRefreshToken(context) ?: return null
            var conn: HttpURLConnection? = null
            return try {
                val url = URL("$supabaseUrl/auth/v1/token?grant_type=refresh_token")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("apikey", anonKey)
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 10000
                    readTimeout = 10000
                    doOutput = true
                }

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
                        Log.d(TAG, "Successfully refreshed Supabase access token.")
                        newAccess
                    } else {
                        null
                    }
                } else {
                    Log.w(TAG, "Supabase token refresh failed with HTTP $code")
                    null
                }
            } catch (e: Exception) {
                Log.w(TAG, "Supabase token refresh error", e)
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

    private fun resolve401RetryToken(
        context: Context,
        supabaseUrl: String,
        anonKey: String,
        failedToken: String
    ): String {
        val refreshed = refreshAccessToken(context, supabaseUrl, anonKey)
        return if (!refreshed.isNullOrBlank() && refreshed != failedToken) refreshed else anonKey
    }

    fun fetchRemoteTimestampOnly(context: Context): Long? {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        val userId = AuthManager.getUserId(context)
        if (supabaseUrl.isBlank() || anonKey.isBlank() || userId.isNullOrBlank()) return null

        var conn: HttpURLConnection? = null
        return try {
            var authToken = resolveAuthToken(context, anonKey)
            val encodedUserId = URLEncoder.encode(userId, "UTF-8")
            val url = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=eq.$encodedUserId&order=updated_at.desc&limit=1&select=updated_at,last_modified_timestamp")
            conn = openGetConnection(url, anonKey, authToken, timeoutMs = 6000, acceptJson = true)

            var code = conn.responseCode
            if (code == 401 && authToken != anonKey) {
                conn.disconnect()
                authToken = resolve401RetryToken(context, supabaseUrl, anonKey, authToken)
                conn = openGetConnection(url, anonKey, authToken, timeoutMs = 6000, acceptJson = true)
                code = conn.responseCode
            }
            if (code !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            if (body.isBlank()) return null
            val arr = JSONArray(body)
            if (arr.length() == 0) return null
            val row = arr.getJSONObject(0)
            val updatedAt = row.optLong("updated_at", 0L)
            val lastMod = row.optLong("last_modified_timestamp", updatedAt)
            maxOf(if (lastMod > 0L) lastMod else updatedAt, updatedAt)
        } catch (e: Exception) {
            Log.w(TAG, "fetchRemoteTimestampOnly failed", e)
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun fetchSyncRecordWithEmailFallback(
        context: Context,
        supabaseUrl: String,
        anonKey: String,
        userId: String,
        timeoutMs: Int = 8000
    ): JSONObject? {
        var authToken = resolveAuthToken(context, anonKey)
        val encodedUserId = URLEncoder.encode(userId, "UTF-8")
        val url = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=eq.$encodedUserId&order=updated_at.desc&select=*")
        var conn = openGetConnection(url, anonKey, authToken, timeoutMs = timeoutMs, acceptJson = false)
        return try {
            var code = conn.responseCode
            if (code == 401 && authToken != anonKey) {
                conn.disconnect()
                Log.w(TAG, "Sync GET received HTTP 401 with bearer token. Refreshing/retrying...")
                authToken = resolve401RetryToken(context, supabaseUrl, anonKey, authToken)
                conn = openGetConnection(url, anonKey, authToken, timeoutMs = timeoutMs, acceptJson = false)
                code = conn.responseCode
            }
            val responseStr = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else ""
            var jsonArray = if (responseStr.isNotEmpty()) JSONArray(responseStr) else JSONArray()

            // Fallback to search by user_email to link previous accounts
            val userEmail = AuthManager.getUserEmail(context)
            if (jsonArray.length() == 0 && !userEmail.isNullOrBlank() && userEmail != userId) {
                val encodedEmail = URLEncoder.encode(userEmail, "UTF-8")
                val fallbackUrl = URL("$supabaseUrl/rest/v1/user_sync_data?or=(user_id.eq.$encodedEmail,user_email.eq.$encodedEmail)&order=updated_at.desc&select=*")
                val fallbackConn = openGetConnection(fallbackUrl, anonKey, authToken, timeoutMs = 8000, acceptJson = false)
                try {
                    if (fallbackConn.responseCode in 200..299) {
                        val fallbackStr = fallbackConn.inputStream.bufferedReader().use { it.readText() }
                        if (fallbackStr.isNotEmpty()) {
                            jsonArray = JSONArray(fallbackStr)
                        }
                    }
                } finally {
                    fallbackConn.disconnect()
                }
            }

            if (jsonArray.length() > 0) jsonArray.getJSONObject(0) else null
        } finally {
            conn.disconnect()
        }
    }

    fun upsertUserSyncPayload(
        context: Context,
        supabaseUrl: String,
        anonKey: String,
        userId: String,
        payload: JSONObject,
        prefsJson: JSONObject,
        timelineArr: JSONArray
    ): UpsertResponse {
        var authToken = resolveAuthToken(context, anonKey)
        val postUrl = URL("$supabaseUrl/rest/v1/user_sync_data?on_conflict=user_id")
        var payloadString = payload.toString()

        var conn = openWriteConnection(postUrl, "POST", anonKey, authToken, payloadString, preferMerge = true)
        var code = conn.responseCode

        if (code == 401 && authToken != anonKey) {
            conn.disconnect()
            Log.w(TAG, "Cloud sync POST received HTTP 401 with bearer token. Refreshing/retrying...")
            authToken = resolve401RetryToken(context, supabaseUrl, anonKey, authToken)
            conn = openWriteConnection(postUrl, "POST", anonKey, authToken, payloadString, preferMerge = true)
            code = conn.responseCode
        }
        var responseBody = readResponseBodySafe(conn, code)
        Log.d(TAG, "Cloud sync POST response code: $code, response: $responseBody")

        // Auto-recovery for check_payload_size constraint: prune prefs & timeline and retry
        if (code == 400 && responseBody.contains("check_payload_size")) {
            conn.disconnect()
            Log.w(TAG, "POST violated check_payload_size constraint (prefs=${payload.optString("prefs_data").length}, timeline=${payload.optString("timeline_data").length}). Pruning and retrying...")
            CloudSyncMergeEngine.pruneLargePrefsData(prefsJson, maxAllowedLen = 24000)
            val prunedTimeline = CloudSyncMergeEngine.pruneTimelineToMaxChars(timelineArr, maxAllowedLen = 20000)
            payload.put("prefs_data", prefsJson.toString())
            payload.put("timeline_data", prunedTimeline)
            payloadString = payload.toString()
            Log.d(TAG, "Retrying POST with pruned payload (prefs=${payload.optString("prefs_data").length}, timeline=${prunedTimeline.length})")
            conn = openWriteConnection(postUrl, "POST", anonKey, authToken, payloadString, preferMerge = true)
            code = conn.responseCode
            responseBody = readResponseBodySafe(conn, code)
            Log.d(TAG, "Pruned POST retry response code: $code, response: $responseBody")
        }

        // Fallback to PATCH if POST did not succeed
        if (code !in 200..299) {
            conn.disconnect()
            val encodedUserId = URLEncoder.encode(userId, "UTF-8")
            val patchUrl = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=eq.$encodedUserId")
            conn = openWriteConnection(patchUrl, "PATCH", anonKey, authToken, payloadString, preferMerge = false)
            code = conn.responseCode
            if (code == 401 && authToken != anonKey) {
                conn.disconnect()
                Log.w(TAG, "Cloud sync PATCH received HTTP 401 with bearer token. Refreshing/retrying...")
                authToken = resolve401RetryToken(context, supabaseUrl, anonKey, authToken)
                conn = openWriteConnection(patchUrl, "PATCH", anonKey, authToken, payloadString, preferMerge = false)
                code = conn.responseCode
            }
            val patchBody = readResponseBodySafe(conn, code)
            if (patchBody.isNotBlank()) responseBody = patchBody
            Log.d(TAG, "Cloud sync PATCH fallback response code: $code, response: $patchBody")
        }

        conn.disconnect()
        return UpsertResponse(code = code, responseBody = responseBody, usedAnonKey = (authToken == anonKey))
    }

    fun upsertLeaderboardDailyTotal(
        supabaseUrl: String,
        anonKey: String,
        userId: String,
        effectiveSecs: Int,
        lbPayload: JSONObject
    ) {
        val lbUrl = URL("$supabaseUrl/rest/v1/daily_leaderboard?on_conflict=user_id,study_date")
        val lbConn = openWriteConnection(lbUrl, "POST", anonKey, anonKey, lbPayload.toString(), preferMerge = true, timeoutMs = 8000)
        try {
            val lbCode = lbConn.responseCode
            Log.d(TAG, "Leaderboard auto-update HTTP status: $lbCode for user $userId ($effectiveSecs seconds)")
        } finally {
            lbConn.disconnect()
        }
    }

    fun deleteUserSyncRecord(
        context: Context,
        supabaseUrl: String,
        anonKey: String,
        userId: String
    ): Boolean {
        val encodedUserId = URLEncoder.encode(userId, "UTF-8")
        val url = URL("$supabaseUrl/rest/v1/user_sync_data?user_id=eq.$encodedUserId")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            connectTimeout = 10000
            readTimeout = 10000
            val authToken = resolveAuthToken(context, anonKey)
            setRequestProperty("apikey", anonKey)
            setRequestProperty("Authorization", "Bearer $authToken")
        }
        return try {
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    private fun openGetConnection(
        url: URL,
        anonKey: String,
        authToken: String,
        timeoutMs: Int,
        acceptJson: Boolean
    ): HttpURLConnection {
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("apikey", anonKey)
            setRequestProperty("Authorization", "Bearer $authToken")
            setRequestProperty(
                if (acceptJson) "Accept" else "Content-Type",
                "application/json"
            )
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
        }
    }

    private fun openWriteConnection(
        url: URL,
        method: String,
        anonKey: String,
        authToken: String,
        payloadString: String,
        preferMerge: Boolean,
        timeoutMs: Int = 10000
    ): HttpURLConnection {
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            setRequestProperty("apikey", anonKey)
            setRequestProperty("Authorization", "Bearer $authToken")
            setRequestProperty("Content-Type", "application/json")
            if (preferMerge) {
                setRequestProperty("Prefer", "resolution=merge-duplicates")
            }
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            doOutput = true
            outputStream.use { os ->
                os.write(payloadString.toByteArray(Charsets.UTF_8))
            }
        }
    }

    private fun readResponseBodySafe(conn: HttpURLConnection, code: Int): String {
        return try {
            if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read HTTP $code response body", e)
            ""
        }
    }
}
