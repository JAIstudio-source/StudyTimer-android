package com.madeby.JAI

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fetches and caches server-side kill switches from Supabase `app_remote_config`.
 */
object RemoteConfigManager {
    private const val TAG = "RemoteConfigManager"
    private const val PREFS_NAME = "StudyTimerPrefs"
    private const val KEY_LAST_SYNC = "__remote_config_last_sync_ms__"
    private const val SYNC_COOLDOWN_MS = 10 * 60 * 1000L

    private const val KEY_MAINTENANCE = "__rc_maintenance_mode__"
    private const val KEY_DISABLE_LEADERBOARD = "__rc_disable_leaderboard__"
    private const val KEY_DISABLE_CLOUD_SYNC = "__rc_disable_cloud_sync__"

    @Volatile private var maintenanceMode = false
    @Volatile private var disableLeaderboard = false
    @Volatile private var disableCloudSync = false

    fun loadCached(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            maintenanceMode = prefs.getBoolean(KEY_MAINTENANCE, false)
            disableLeaderboard = prefs.getBoolean(KEY_DISABLE_LEADERBOARD, false)
            disableCloudSync = prefs.getBoolean(KEY_DISABLE_CLOUD_SYNC, false)
        } catch (_: Exception) {}
    }

    fun isMaintenanceMode(context: Context): Boolean {
        loadCached(context)
        return maintenanceMode
    }

    fun isLeaderboardDisabled(context: Context): Boolean {
        loadCached(context)
        return maintenanceMode || disableLeaderboard
    }

    fun isCloudSyncDisabled(context: Context): Boolean {
        loadCached(context)
        return maintenanceMode || disableCloudSync
    }

    suspend fun sync(context: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        loadCached(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = prefs.getLong(KEY_LAST_SYNC, 0L)
        if (!force && (now - last) < SYNC_COOLDOWN_MS) return@withContext

        val supabaseUrl = BuildConfig.SUPABASE_URL
        val anonKey = BuildConfig.SUPABASE_ANON_KEY
        if (supabaseUrl.isBlank() || anonKey.isBlank()) return@withContext

        var conn: HttpURLConnection? = null
        try {
            val url = URL("$supabaseUrl/rest/v1/app_remote_config?select=key,value")
            conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("apikey", anonKey)
            conn.setRequestProperty("Authorization", "Bearer $anonKey")
            conn.setRequestProperty("Accept", "application/json")
            conn.connectTimeout = 5000
            conn.readTimeout = 5000

            if (conn.responseCode in 200..299) {
                val resp = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val arr = JSONArray(resp)
                val editor = prefs.edit().putLong(KEY_LAST_SYNC, now)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val key = obj.optString("key", "")
                    val rawVal = obj.opt("value")
                    val boolVal = when (rawVal) {
                        is Boolean -> rawVal
                        is String -> rawVal.equals("true", ignoreCase = true)
                        else -> false
                    }
                    when (key) {
                        "maintenance_mode" -> editor.putBoolean(KEY_MAINTENANCE, boolVal)
                        "disable_leaderboard" -> editor.putBoolean(KEY_DISABLE_LEADERBOARD, boolVal)
                        "disable_cloud_sync" -> editor.putBoolean(KEY_DISABLE_CLOUD_SYNC, boolVal)
                    }
                }
                editor.apply()
                loadCached(context)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Non-fatal: failed to sync app_remote_config", e)
        } finally {
            conn?.disconnect()
        }
    }
}
