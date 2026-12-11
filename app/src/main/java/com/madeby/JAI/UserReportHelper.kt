package com.madeby.JAI

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Submits user abuse/cheat reports to Supabase `user_reports`.
 */
object UserReportHelper {
    private const val TAG = "UserReportHelper"

    suspend fun submitReport(
        context: Context,
        reportedUserId: String,
        reportedName: String,
        contextLabel: String,
        reason: String
    ): Boolean = withContext(Dispatchers.IO) {
        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return@withContext false

        val reporterId = AuthManager.getUserId(context)?.trim()?.takeIf { it.isNotBlank() } ?: "guest"
        val cleanReason = reason.trim().take(200)
        if (reportedUserId.isBlank() || cleanReason.isBlank()) return@withContext false

        var conn: HttpURLConnection? = null
        try {
            val url = URL("$supabaseUrl/rest/v1/user_reports")
            val authToken = CloudSyncApiClient.resolveAuthToken(context, anonKey)
            val body = JSONObject().apply {
                put("reporter_id", reporterId)
                put("reported_user_id", reportedUserId.trim())
                put("reported_name", reportedName.trim().take(50))
                put("context", contextLabel.trim().take(40))
                put("reason", cleanReason)
            }.toString()

            conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $authToken")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Prefer", "return=minimal")
            conn.connectTimeout = 6000
            conn.readTimeout = 6000
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            return@withContext code in 200..299
        } catch (e: Exception) {
            Log.w(TAG, "Failed to submit user report", e)
            return@withContext false
        } finally {
            conn?.disconnect()
        }
    }
}
