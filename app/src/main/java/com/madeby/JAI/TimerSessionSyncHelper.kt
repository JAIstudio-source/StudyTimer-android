package com.madeby.JAI

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Coordinates session persistence, leaderboard progress/presence syncs, and backup/cloud sync
 * on behalf of [TimerService], keeping [TimerService] focused on timer ticks and lifecycle.
 */
internal object TimerSessionSyncHelper {

    private const val TAG = "TimerSessionSyncHelper"
    private const val PREFS_NAME = "StudyTimerPrefs"

    fun syncPresence(
        context: Context,
        scope: CoroutineScope,
        isStudying: Boolean,
        subName: String = "",
        subColor: String = "#3b82f6"
    ) {
        val appCtx = context.applicationContext
        scope.launch {
            LeaderboardManager.updateStudyPresence(appCtx, isStudying, subName, subColor)
        }
    }

    fun syncProgress(
        context: Context,
        scope: CoroutineScope,
        deltaSecs: Int,
        isStudying: Boolean,
        subName: String,
        subColor: String,
        studyDate: String? = null
    ) {
        if (deltaSecs <= 0) return
        val appCtx = context.applicationContext
        scope.launch {
            if (studyDate != null) {
                LeaderboardManager.syncStudyProgress(
                    appCtx, deltaSecs, isStudying = isStudying, subName, subColor, studyDate = studyDate
                )
            } else {
                LeaderboardManager.syncStudyProgress(
                    appCtx, deltaSecs, isStudying = isStudying, subName, subColor
                )
            }
        }
    }

    fun runBackupAndCloudSync(
        context: Context,
        scope: CoroutineScope,
        forceCloud: Boolean,
        logTag: String = TAG
    ) {
        val appCtx = context.applicationContext
        scope.launch(Dispatchers.IO) {
            try {
                val backupMgr = BackupManager(appCtx)
                backupMgr.markDataModified()
                backupMgr.runSilentAutoBackup()
                if (AuthManager.isLoggedIn(appCtx)) {
                    CloudSyncManager.syncDataToCloud(appCtx, force = forceCloud)
                }
            } catch (e: Exception) {
                Log.w(logTag, "Auto-sync non-fatal exception", e)
            }
        }
    }

    /**
     * Finalizes a completed or stopped study/break session:
     * - Commits focus/break totals (excluding micro-sessions unless [preserveMicroSession] is true)
     * - Ensures today's daily goal snapshot exists
     * - Resets transient session keys
     * - Syncs remaining leaderboard delta (or clears presence)
     * - Triggers post-stop backup and cloud sync
     */
    fun finalizeSession(
        context: Context,
        serviceScope: CoroutineScope,
        postStopSyncScope: CoroutineScope,
        timerMode: String,
        accumulatedStudy: Long,
        currentBreakSeconds: Long,
        lastLeaderboardSyncStudySecs: Long,
        completed: Boolean = false,
        alreadyFinalized: Boolean = false,
        preserveMicroSession: Boolean = false
    ) {
        val appCtx = context.applicationContext
        val isMicroSession = !preserveMicroSession && accumulatedStudy < 60L
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val sharedPrefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedFocus = sharedPrefs.getLong("${todayStr}_focus_total", 0L)
        val savedBreak = sharedPrefs.getLong("${todayStr}_break_total", 0L)

        if (!isMicroSession) {
            AppAnalytics.trackSessionEnd(appCtx, timerMode, accumulatedStudy, completed = completed)
        }

        val remainingSecs = if (!isMicroSession && accumulatedStudy > lastLeaderboardSyncStudySecs) {
            (accumulatedStudy - lastLeaderboardSyncStudySecs).toInt()
        } else {
            0
        }
        val currentSub = SubjectTagManager.getSelectedSubject(appCtx)
        serviceScope.launch {
            if (remainingSecs > 0) {
                LeaderboardManager.syncStudyProgress(
                    appCtx, remainingSecs, isStudying = false, currentSub.name, currentSub.colorHex
                )
            } else {
                LeaderboardManager.updateStudyPresence(appCtx, false)
            }
        }

        sharedPrefs.edit().apply {
            if (!alreadyFinalized && !isMicroSession) {
                putLong("${todayStr}_focus_total", savedFocus + accumulatedStudy)
                if (!sharedPrefs.contains("first_study_session_date")) {
                    putString("first_study_session_date", todayStr)
                }
                putLong("${todayStr}_break_total", savedBreak + currentBreakSeconds)
            }
            if (!sharedPrefs.contains("${todayStr}_goal_secs")) {
                GoalHistoryManager.setDailyGoal(appCtx, StatsEngine.getDailyGoalSecs(sharedPrefs), forDateStr = todayStr)
            }
            putLong("focus_remaining_secs", 0L)
            putLong("break_countdown_secs", 0L)
            putLong("break_remaining_secs", 0L)
            putBoolean("lecture_mode_enabled", false)
            remove("active_lecture_subject_id")
            putLong("last_leaderboard_sync_study_secs", 0L)
            putLong("session_start_timestamp_ms", 0L)
            putLong("last_data_modified_timestamp", System.currentTimeMillis())
            apply()
        }

        if (sharedPrefs.getBoolean("pomo_grace_realloc_pending", false)) {
            val origSubId = sharedPrefs.getString("pomo_grace_orig_subject_id", null)
                ?: SubjectTagManager.getSelectedSubject(appCtx).id
            SubjectTagManager.finalizePomoGraceReallocation(appCtx, origSubId)
        }

        runBackupAndCloudSync(appCtx, postStopSyncScope, forceCloud = true, logTag = "TimerService")
    }
}
