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
    private const val PREFS_NAME = "StudyTimerReportPrefs"
    private const val COOLDOWN_MS = 24L * 60L * 60L * 1000L

    data class ReportResult(val success: Boolean, val message: String)

    fun checkReportEligibility(context: Context, reportedUserId: String): Pair<Boolean, String?> {
        if (!AuthManager.isLoggedIn(context)) {
            return false to "Please sign in to report a user"
        }
        val reporterId = AuthManager.getUserId(context)?.trim().orEmpty()
        val targetId = reportedUserId.trim()
        if (reporterId.isBlank() || targetId.isBlank()) {
            return false to "Unable to report this user"
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastReportedAt = prefs.getLong(cooldownKey(reporterId, targetId), 0L)
        val elapsed = System.currentTimeMillis() - lastReportedAt
        if (lastReportedAt > 0L && elapsed in 0 until COOLDOWN_MS) {
            return false to "You can only report this user once every 24 hours"
        }
        return true to null
    }

    private fun cooldownKey(reporterId: String, reportedUserId: String): String {
        return "report_ts_${reporterId}_$reportedUserId"
    }

    suspend fun submitReport(
        context: Context,
        reportedUserId: String,
        reportedName: String,
        contextLabel: String,
        reason: String
    ): ReportResult = withContext(Dispatchers.IO) {
        val (eligible, errorMsg) = checkReportEligibility(context, reportedUserId)
        if (!eligible) {
            return@withContext ReportResult(false, errorMsg ?: "Cannot submit report")
        }

        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || anonKey.isBlank()) {
            return@withContext ReportResult(false, "Could not submit report. Try again later.")
        }

        val reporterId = AuthManager.getUserId(context)?.trim().orEmpty()
        val targetId = reportedUserId.trim()
        val cleanReason = reason.trim().take(200)
        if (reporterId.isBlank() || targetId.isBlank() || cleanReason.isBlank()) {
            return@withContext ReportResult(false, "Please select a valid reason")
        }

        var conn: HttpURLConnection? = null
        try {
            val url = URL("$supabaseUrl/rest/v1/user_reports")
            val authToken = CloudSyncApiClient.resolveAuthToken(context, anonKey)
            val body = JSONObject().apply {
                put("reporter_id", reporterId)
                put("reported_user_id", targetId)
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
            if (code in 200..299) {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putLong(cooldownKey(reporterId, targetId), System.currentTimeMillis())
                    .apply()
                return@withContext ReportResult(true, "Report submitted. Thank you.")
            }
            return@withContext ReportResult(false, "Could not submit report. Try again later.")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to submit user report", e)
            return@withContext ReportResult(false, "Could not submit report. Try again later.")
        } finally {
            conn?.disconnect()
        }
    }
}
