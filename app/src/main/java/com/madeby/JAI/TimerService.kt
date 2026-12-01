package com.madeby.JAI

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*

class TimerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val NOTIFICATION_ID = NotificationHelper.NOTIFICATION_ID_TIMER
    private val CHANNEL_ID = NotificationHelper.CHANNEL_TIMER
    private val COMPLETION_CHANNEL_ID = NotificationHelper.CHANNEL_COMPLETION
    private val COMPLETION_NOTIFICATION_ID = NotificationHelper.NOTIFICATION_ID_COMPLETION

    private var currentTimerState = TimerState.IDLE
    private var lastElapsedSecs: Long = 0L
    private var lastTimestamp: Long = 0L
        set(value) {
            field = value
            lastElapsedSecs = if (value > 0L) android.os.SystemClock.elapsedRealtime() / 1000L else 0L
        }
    private var accumulatedStudy: Long = 0
    private var currentBreakSeconds: Long = 0

    private var timerMode: String = "STOPWATCH"
    private var focusCountdownSecs: Long = 1500L
    private var focusRemainingSecs: Long = 0L
    private var breakCountdownSecs: Long = 300L
    private var breakRemainingSecs: Long = 0L
    private var prePauseState: TimerState = TimerState.STUDYING

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var timerRunnable: Runnable

    private var foregroundStarted = false
    private var cachedTogglePendingIntent: PendingIntent? = null
    private var cachedOpenAppPendingIntent: PendingIntent? = null
    private var cachedStopPendingIntent: PendingIntent? = null

    private var lecturePromptTimestamp: Long = 0L
    private var lectureModeEnabled: Boolean = false
    @Volatile
    private var lastLeaderboardSyncStudySecs: Long = 0L
    private var lastPeriodicCloudSyncStudySecs: Long = 0L
    @Volatile
    private var isLeaderboardSyncInFlight: Boolean = false
    private var sessionStartTimestampMs: Long = 0L

    // Anti-Cheat & Continuous Study Tracking
    private var continuousStudySecs: Long = 0L
    private var isPendingActivityConfirmation: Boolean = false
    private var activityConfirmationPromptTime: Long = 0L
    private var activeSessionDateStr: String? = null

    // Fast Foreground App Blocker Monitor (120ms polling during study session)
    private var blockerMonitorJob: Job? = null

    private fun startBlockerMonitorIfNeeded() {
        if (blockerMonitorJob?.isActive == true) return
        if (currentTimerState != TimerState.STUDYING) return
        if (!AppBlockerManager.isEnabled(this)) return

        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager

        blockerMonitorJob = serviceScope.launch(Dispatchers.IO) {
            while (isActive && currentTimerState == TimerState.STUDYING && AppBlockerManager.isEnabled(this@TimerService)) {
                // Screen-Off Power Suspension: when screen is turned off or locked,
                // suspend aggressive polling to save ~90% battery.
                if (powerManager?.isInteractive == false) {
                    delay(1000L)
                    continue
                }

                val isSelfInForeground = try {
                    AppBlockerManager.checkForegroundApp(this@TimerService)
                } catch (_: Exception) {
                    false
                }

                // Adaptive Polling:
                // When StudyTimer is active in the foreground, 1000ms avoids idle CPU wakeups.
                // When user switches away or exits, 500ms catches distraction promptly without 10x/sec drain.
                val nextDelay = if (isSelfInForeground) 1000L else 500L
                delay(nextDelay)
            }
        }
    }

    private fun stopBlockerMonitor() {
        blockerMonitorJob?.cancel()
        blockerMonitorJob = null
        BlockerOverlayWindowManager.hide(this)
    }

    companion object {
        private val postStopSyncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        const val ACTION_TOGGLE = "com.madeby.JAI.ACTION_TOGGLE"
        const val ACTION_STOP = "com.madeby.JAI.ACTION_STOP"
        const val ACTION_STOP_SILENT = "com.madeby.JAI.ACTION_STOP_SILENT"
        const val ACTION_PAUSE = "com.madeby.JAI.ACTION_PAUSE"
        const val ACTION_EXTEND_LECTURE = "com.madeby.JAI.ACTION_EXTEND_LECTURE"
        const val ACTION_START_BREAK = "com.madeby.JAI.ACTION_START_BREAK"
        const val ACTION_RELOAD_STATE = "com.madeby.JAI.ACTION_RELOAD_STATE"
        const val ACTION_CONFIRM_ACTIVITY = "com.madeby.JAI.ACTION_CONFIRM_ACTIVITY"
        const val ACTION_START_LECTURE = "com.madeby.JAI.ACTION_START_LECTURE"
        const val ACTION_DEV_START_OR_JUMP = "com.madeby.JAI.ACTION_DEV_START_OR_JUMP"
        const val ACTION_DEV_TRIGGER_INACTIVITY = "com.madeby.JAI.ACTION_DEV_TRIGGER_INACTIVITY"
        const val EXTRA_DEV_MODE = "DEV_MODE"
        const val EXTRA_DEV_ELAPSED_SECS = "DEV_ELAPSED_SECS"
        const val EXTRA_DEV_TOTAL_SECS = "DEV_TOTAL_SECS"
        const val EXTRA_DEV_REMAINING_SECS = "DEV_REMAINING_SECS"
        const val EXTRA_LECTURE_TITLE = "LECTURE_TITLE"
        const val EXTRA_LECTURE_SUBJECT_ID = "LECTURE_SUBJECT_ID"
        const val EXTRA_LECTURE_REMAINING_SECS = "LECTURE_REMAINING_SECS"
        
        // 3.5 Hours Continuous Uninterrupted Study Limit
        const val CONTINUOUS_STUDY_LIMIT_SECS = 12600L 
        // 5 Minutes Confirmation Grace Window
        const val INACTIVITY_CONFIRMATION_WINDOW_SECS = 300L 
        const val INACTIVITY_CHECK_NOTIFICATION_ID = 1005

        // Sent to MainActivity so it can show the "switch to lecture" dialog
        const val EXTRA_SWITCH_TO_LECTURE = "SWITCH_TO_LECTURE_REQUEST"

        // If the gap since the last tick exceeds this, the process was almost
        // certainly killed and restarted by START_STICKY; don't count the dead time.
        private const val MAX_ACCEPTABLE_GAP_SECS = 600L

        private fun closeOpenTimelineAt(context: Context, timestampSecs: Long) {
            val entries = TimelineLogger.load(context)
            val lastEntry = entries.lastOrNull()
            if (lastEntry != null && (lastEntry.state == "STUDYING" || lastEntry.state == "BREAK")) {
                val idleMs = if (timestampSecs > 0L) maxOf(lastEntry.timestamp + 1000L, timestampSecs * 1000L) else lastEntry.timestamp + 1000L
                TimelineLogger.recordRaw(context, "IDLE", timestamp = idleMs)
            }
        }

        @JvmStatic
        fun reconcileStartupState(context: Context): Boolean {
            val sharedPrefs = context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            var lastTimestamp = sharedPrefs.safeLong("lastTimestamp", 0L)

            // Auto-correct old backups/prefs that stored lastTimestamp in milliseconds
            if (lastTimestamp > 100_000_000_000L) {
                lastTimestamp /= 1000L
                sharedPrefs.edit().putLong("lastTimestamp", lastTimestamp).apply()
            }

            val activeSessionDateStr = sharedPrefs.safeString("active_session_date_str", sharedPrefs.safeString("activeSessionDateStr", null))
            val timerStateStr = sharedPrefs.safeString("timerState", null)
                ?: sharedPrefs.safeString("timer_state", "IDLE")
                ?: "IDLE"

            if (timerStateStr == "STUDYING" || timerStateStr == "BREAK") {
                if (lastTimestamp <= 0L) return false
                val nowSecs = System.currentTimeMillis() / 1000L
                val gapSecs = nowSecs - lastTimestamp
                if (gapSecs <= MAX_ACCEPTABLE_GAP_SECS) {
                    return false
                }

                closeOpenTimelineAt(context, lastTimestamp)
                sharedPrefs.edit()
                    .putString("timerState", "IDLE")
                    .putString("timer_state", "IDLE")
                    .putLong("accumulatedStudy", 0L)
                    .putLong("currentBreakSeconds", 0L)
                    .apply()

                val targetDate = activeSessionDateStr?.takeIf { it.isNotBlank() }
                    ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(lastTimestamp * 1000L))
                StatsEngine(context).reconcileDayTotals(targetDate)
                return true
            } else {
                // If prefs say IDLE/PAUSED (e.g. after a crash or prior auto-pause), ensure no open STUDYING/BREAK entry remains in TimelineLogger
                val entries = TimelineLogger.load(context)
                val lastEntry = entries.lastOrNull()
                if (lastEntry != null && (lastEntry.state == "STUDYING" || lastEntry.state == "BREAK")) {
                    closeOpenTimelineAt(context, lastTimestamp)
                    val targetDate = activeSessionDateStr?.takeIf { it.isNotBlank() }
                        ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(lastEntry.timestamp))
                    StatsEngine(context).reconcileDayTotals(targetDate)
                    return true
                }
            }
            return false
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        reconcileStartupState(this)
        loadSavedState()
        startBackgroundLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        reconcileStartupState(this)
        loadSavedState()
        if (action == ACTION_STOP || action == ACTION_STOP_SILENT) {
            if (!foregroundStarted) {
                updateForegroundNotification()
            }
            val sharedPrefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val extraStudy = intent.getLongExtra("EXTRA_STUDY_SECS", 0L)
            val extraBreak = intent.getLongExtra("EXTRA_BREAK_SECS", 0L)
            val alreadyFinalized = intent.getBooleanExtra("EXTRA_ALREADY_FINALIZED", false)
            accumulatedStudy = maxOf(accumulatedStudy, extraStudy, sharedPrefs.safeLong("accumulatedStudy", 0L))
            currentBreakSeconds = maxOf(currentBreakSeconds, extraBreak, sharedPrefs.safeLong("currentBreakSeconds", 0L))
            if (action == ACTION_STOP) {
                handleStop(alreadyFinalized = alreadyFinalized)
            } else {
                handleStopSilent(alreadyFinalized = alreadyFinalized)
            }
            return START_NOT_STICKY
        }
        when (action) {
            ACTION_START_LECTURE -> {
                val title = intent.getStringExtra(EXTRA_LECTURE_TITLE) ?: "Class"
                val subId = intent.getStringExtra(EXTRA_LECTURE_SUBJECT_ID) ?: ""
                val remainingSecs = intent.getLongExtra(EXTRA_LECTURE_REMAINING_SECS, 3600L).coerceAtLeast(1L)
                handleStartLecture(title, subId, remainingSecs)
                return START_STICKY
            }
        }
        updateForegroundNotification()
        when (intent?.action) {
            ACTION_TOGGLE -> handleToggle()
            ACTION_PAUSE -> handlePause()
            ACTION_EXTEND_LECTURE -> {
                val extendSecs = intent.getLongExtra("EXTEND_SECS", 300L)
                handleExtendLecture(extendSecs)
            }
            ACTION_START_BREAK -> {
                val breakSecs = intent.getLongExtra("BREAK_SECS", 300L)
                handleStartBreak(breakSecs)
            }
            ACTION_CONFIRM_ACTIVITY -> handleConfirmActivity()
            ACTION_DEV_START_OR_JUMP -> if (BuildConfig.DEBUG) handleDevStartOrJump(intent)
            ACTION_DEV_TRIGGER_INACTIVITY -> if (BuildConfig.DEBUG && currentTimerState == TimerState.STUDYING) {
                continuousStudySecs = CONTINUOUS_STUDY_LIMIT_SECS
                saveState()
            }
            ACTION_RELOAD_STATE -> {
                loadSavedState()
                updateForegroundNotification()
                StudyWidgetProvider.refresh(this)
                if (currentTimerState == TimerState.STUDYING || currentTimerState == TimerState.BREAK) {
                    startBackgroundLoop()
                }
            }
        }
        return START_STICKY
    }

    private var cachedLectureBitmap: android.graphics.Bitmap? = null
    private var cachedFlameBitmap: android.graphics.Bitmap? = null

    private fun getCachedLargeIconBitmap(isStudying: Boolean): android.graphics.Bitmap? {
        return if (isStudying) {
            if (cachedLectureBitmap == null || cachedLectureBitmap?.isRecycled == true) {
                cachedLectureBitmap = runCatching { android.graphics.BitmapFactory.decodeResource(resources, R.drawable.ic_lecture_logo) }.getOrNull()
            }
            cachedLectureBitmap
        } else {
            if (cachedFlameBitmap == null || cachedFlameBitmap?.isRecycled == true) {
                cachedFlameBitmap = runCatching { android.graphics.BitmapFactory.decodeResource(resources, R.drawable.ic_flame) }.getOrNull()
            }
            cachedFlameBitmap
        }
    }

    private fun updateForegroundNotification() {
        if (cachedTogglePendingIntent == null) {
            val toggleIntent = Intent(this, TimerService::class.java).apply {
                action = ACTION_TOGGLE
            }
            cachedTogglePendingIntent = PendingIntent.getService(
                this, 0, toggleIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        if (cachedOpenAppPendingIntent == null) {
            val openAppIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            cachedOpenAppPendingIntent = PendingIntent.getActivity(
                this, 1, openAppIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        if (cachedStopPendingIntent == null) {
            val stopIntent = Intent(this, TimerService::class.java).apply { action = ACTION_STOP }
            cachedStopPendingIntent = PendingIntent.getService(
                this, 3, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val activeSub = try {
            SubjectTagManager.getSelectedSubject(this)
        } catch (_: Exception) {
            null
        }
        val subDisplayName = if (activeSub != null && activeSub.name.isNotBlank() && activeSub.id != "general") {
            activeSub.name.trim()
        } else {
            ""
        }

        val title = when (currentTimerState) {
            TimerState.STUDYING -> {
                if (timerMode == "COUNTDOWN" && focusRemainingSecs < 0L) {
                    if (subDisplayName.isNotEmpty()) "Overtime Focus • $subDisplayName" else "Overtime Focus"
                } else if (timerMode == "LECTURE" && lectureModeEnabled) {
                    val lid = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).getString("active_lecture_subject_id", null)
                    val subName = if (lid != null) SubjectTagManager.resolveSubject(this, lid).name else ""
                    if (subName.isNotBlank()) "Class: $subName" else "Class in Session"
                } else {
                    if (subDisplayName.isNotEmpty()) subDisplayName else getString(R.string.notif_title_studying)
                }
            }
            TimerState.BREAK -> {
                if (subDisplayName.isNotEmpty()) "Break • $subDisplayName" else getString(R.string.notif_title_break)
            }
            TimerState.PAUSED -> {
                if (subDisplayName.isNotEmpty()) "Paused • $subDisplayName" else getString(R.string.notif_title_paused)
            }
            TimerState.LECTURE_ENDED -> "Class Ended"
            TimerState.IDLE -> "Class Schedule Ready"
        }
        val content = when (currentTimerState) {
            TimerState.IDLE -> "Waiting for next scheduled class..."
            TimerState.LECTURE_ENDED -> "Tap to take a break or extend your session"
            else -> {
                val isCountdownMode = timerMode == "COUNTDOWN" || (timerMode == "LECTURE" && lectureModeEnabled)
                if (currentTimerState == TimerState.STUDYING) {
                    if (isCountdownMode) {
                        if (focusRemainingSecs < 0L) {
                            "+${formatTime(-focusRemainingSecs)} Overtime • Break: ${formatTime(currentBreakSeconds)}"
                        } else {
                            getString(R.string.notif_content_countdown, formatTime(focusRemainingSecs), formatTime(currentBreakSeconds))
                        }
                    } else {
                        getString(R.string.notif_content_stopwatch, formatTime(accumulatedStudy), formatTime(currentBreakSeconds))
                    }
                } else if (currentTimerState == TimerState.BREAK) {
                    if (timerMode == "COUNTDOWN" && breakRemainingSecs > 0L) {
                        getString(R.string.notif_content_break_countdown, formatTime(breakRemainingSecs), formatTime(accumulatedStudy))
                    } else {
                        getString(R.string.notif_content_break_stopwatch, formatTime(currentBreakSeconds), formatTime(accumulatedStudy))
                    }
                } else {
                    if (isCountdownMode) {
                        if (focusRemainingSecs < 0L) {
                            "+${formatTime(-focusRemainingSecs)} Overtime • Break: ${formatTime(currentBreakSeconds)}"
                        } else {
                            getString(R.string.notif_content_countdown, formatTime(focusRemainingSecs), formatTime(currentBreakSeconds))
                        }
                    } else {
                        getString(R.string.notif_content_stopwatch, formatTime(accumulatedStudy), formatTime(currentBreakSeconds))
                    }
                }
            }
        }
        val actionText = when (currentTimerState) {
            TimerState.STUDYING -> getString(R.string.notif_action_switch_to_break)
            TimerState.BREAK -> getString(R.string.notif_action_resume_focus)
            else -> getString(R.string.notif_action_resume)
        }

        val sharedPrefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val primaryColor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && sharedPrefs.getBoolean("dynamic_color", false)) {
            getColor(android.R.color.system_accent1_500)
        } else {
            sharedPrefs.safeInt("customPrimary", 0xFFA78BFA.toInt())
        }

        val largeIconBm = getCachedLargeIconBitmap(currentTimerState == TimerState.STUDYING)

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_small_app_logo)
            .apply {
                if (largeIconBm != null) setLargeIcon(largeIconBm)
            }
            .setOngoing(true)
            .setContentIntent(cachedOpenAppPendingIntent)
            .setColor(primaryColor)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        if (currentTimerState != TimerState.IDLE) {
            builder.addAction(android.R.drawable.ic_media_next, actionText, cachedTogglePendingIntent)
            builder.addAction(R.drawable.ic_clock, getString(R.string.notif_action_end_session), cachedStopPendingIntent)
        }

        val notification = builder.build()

        if (foregroundStarted) {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, notification)
        } else {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                foregroundStarted = true
            } catch (e: Exception) {
                android.util.Log.e("TimerService", "Failed to startForeground: ${e.message}", e)
            }
        }
    }

    private fun handleToggle() {
        val now = System.currentTimeMillis() / 1000
        when (currentTimerState) {
            TimerState.IDLE -> {
                currentTimerState = TimerState.STUDYING
                accumulatedStudy = 0L
                currentBreakSeconds = 0L
                continuousStudySecs = 0L
                lastLeaderboardSyncStudySecs = 0L
                lastPeriodicCloudSyncStudySecs = 0L
                sessionStartTimestampMs = System.currentTimeMillis()
                isPendingActivityConfirmation = false
                activityConfirmationPromptTime = 0L
                cancelInactivityCheckNotification()
                val prefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                val savedRemaining = prefs.getLong("focus_remaining_secs", 0L)
                val pomodoroConfiguredSecs = prefs.safeLong("study_interval_minutes", 25L) * 60L
                when {
                    timerMode == "COUNTDOWN" -> {
                        focusCountdownSecs = pomodoroConfiguredSecs
                        focusRemainingSecs = if (savedRemaining > 0L) savedRemaining else pomodoroConfiguredSecs
                        breakCountdownSecs = prefs.safeLong("break_interval_minutes", 5L) * 60L
                        breakRemainingSecs = prefs.getLong("break_remaining_secs", 0L)
                        lectureModeEnabled = false
                        prefs.edit().putBoolean("pomo_overtime_alerted", false).apply()
                    }
                    timerMode == "LECTURE" -> {
                        // Starting a normal timer session while in lecture mode:
                        // Starts a normal STOPWATCH session (count up)! Scheduled classes auto-start or start via timetable.
                        focusRemainingSecs = 0L
                        focusCountdownSecs = 0L
                        breakRemainingSecs = 0L
                        breakCountdownSecs = 0L
                        lectureModeEnabled = false
                        prefs.edit()
                            .putBoolean("lecture_mode_enabled", false)
                            .putLong("focus_remaining_secs", 0L)
                            .putLong("focus_countdown_secs", 0L)
                            .remove("active_lecture_subject_id")
                            .apply()
                    }
                    else -> {
                        // STOPWATCH or manual start
                        focusRemainingSecs = 0L
                        focusCountdownSecs = 0L
                        breakRemainingSecs = 0L
                        breakCountdownSecs = 0L
                        lectureModeEnabled = false
                    }
                }
                AppAnalytics.trackSessionStart(this, timerMode)
            }
            TimerState.STUDYING -> {
                currentTimerState = TimerState.BREAK
                continuousStudySecs = 0L
                isPendingActivityConfirmation = false
                activityConfirmationPromptTime = 0L
                cancelInactivityCheckNotification()
                val prefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                if (timerMode == "LECTURE" || lectureModeEnabled) {
                    // Save remaining focus countdown if lecture is ongoing
                    prefs.edit().putLong("focus_remaining_secs", focusRemainingSecs).apply()
                } else if (timerMode == "COUNTDOWN") {
                    if (focusRemainingSecs <= 0L) {
                        val pomoCount = prefs.safeInt("pomo_completed_count", 0) + 1
                        val longBreakInterval = prefs.safeInt("pomo_long_break_interval", 4)
                        val longBreakMins = prefs.safeLong("pomo_long_break_duration_mins", 15L)
                        val shortBreakMins = prefs.safeLong("break_interval_minutes", 5L)
                        val configuredBreakSecs = (if (pomoCount % longBreakInterval == 0) longBreakMins else shortBreakMins) * 60L
                        breakCountdownSecs = configuredBreakSecs
                        breakRemainingSecs = configuredBreakSecs
                        val pomodoroConfiguredSecs = prefs.safeLong("study_interval_minutes", 25L) * 60L
                        focusCountdownSecs = pomodoroConfiguredSecs
                        focusRemainingSecs = pomodoroConfiguredSecs
                        prefs.edit()
                            .putInt("pomo_completed_count", pomoCount)
                            .putBoolean("pomo_overtime_alerted", false)
                            .putLong("focus_remaining_secs", pomodoroConfiguredSecs)
                            .putLong("break_countdown_secs", configuredBreakSecs)
                            .putLong("break_remaining_secs", configuredBreakSecs)
                            .apply()
                    } else {
                        // Save remaining focus countdown so switching back to focus resumes where left off
                        prefs.edit().putLong("focus_remaining_secs", focusRemainingSecs).apply()
                    }
                } else {
                    // STOPWATCH mode: breaks are completely manual count-up
                    breakRemainingSecs = 0L
                    breakCountdownSecs = 0L
                    prefs.edit().putLong("break_remaining_secs", 0L).putLong("break_countdown_secs", 0L).apply()
                }
                AppAnalytics.trackFeatureUsage(this, "switched_to_break")
                android.util.Log.d("TimerService", "handleToggle: STUDYING → BREAK (mode=$timerMode)")
            }
            TimerState.LECTURE_ENDED -> {
                continuousStudySecs = 0L
                isPendingActivityConfirmation = false
                activityConfirmationPromptTime = 0L
                cancelInactivityCheckNotification()
                currentTimerState = TimerState.BREAK
                val prefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                breakCountdownSecs = prefs.safeLong("break_interval_minutes", 5L) * 60L
                breakRemainingSecs = breakCountdownSecs
                (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(COMPLETION_NOTIFICATION_ID)
                android.util.Log.d("TimerService", "handleToggle: LECTURE_ENDED → BREAK")
            }
            TimerState.BREAK -> {
                currentTimerState = TimerState.STUDYING
                continuousStudySecs = 0L
                isPendingActivityConfirmation = false
                activityConfirmationPromptTime = 0L
                cancelInactivityCheckNotification()
                val prefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                val savedRemaining = prefs.getLong("focus_remaining_secs", 0L)
                if (timerMode == "COUNTDOWN") {
                    val pomodoroConfiguredSecs = prefs.safeLong("study_interval_minutes", 25L) * 60L
                    focusCountdownSecs = pomodoroConfiguredSecs
                    focusRemainingSecs = if (savedRemaining > 0L) savedRemaining else if (focusRemainingSecs > 0L) focusRemainingSecs else pomodoroConfiguredSecs
                    breakRemainingSecs = 0L
                    breakCountdownSecs = 0L
                } else if (timerMode == "LECTURE") {
                    if (lectureModeEnabled && focusRemainingSecs > 0L) {
                        // Resuming an ongoing lecture countdown
                    } else if (savedRemaining > 0L) {
                        focusRemainingSecs = savedRemaining
                        lectureModeEnabled = true
                    } else {
                        focusRemainingSecs = 0L
                        lectureModeEnabled = false
                    }
                } else {
                    // STOPWATCH mode
                    focusRemainingSecs = 0L
                    breakRemainingSecs = 0L
                    breakCountdownSecs = 0L
                }
                AppAnalytics.trackFeatureUsage(this, "resumed_from_break")
            }
            TimerState.PAUSED -> {
                currentTimerState = if (prePauseState == TimerState.BREAK) TimerState.BREAK else TimerState.STUDYING
                AppAnalytics.trackSessionResume(this)
            }
        }

        lastTimestamp = now
        if (currentTimerState == TimerState.STUDYING) {
            val sp = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val sub = if (timerMode == "LECTURE" && lectureModeEnabled) {
                val lid = sp.getString("active_lecture_subject_id", null)
                if (lid != null) SubjectTagManager.resolveSubject(this, lid)
                else SubjectTagManager.getSelectedSubject(this)
            } else {
                SubjectTagManager.getSelectedSubject(this)
            }

            TimelineLogger.record(this, currentTimerState, subId = sub.id, subName = sub.name, subColor = sub.colorHex)
            syncPresence(true, sub.name, sub.colorHex)
            StudyAudioManager.resumeAmbient(this)
        } else {
            TimelineLogger.record(this, currentTimerState)
            syncPresence(false)
            StudyAudioManager.pauseAmbient()
        }
        saveState()
        updateForegroundNotification()
        StudyWidgetProvider.refresh(this)
        startBackgroundLoop()
    }

    private fun syncPresence(isStudying: Boolean, subName: String = "", subColor: String = "#3b82f6") {
        serviceScope.launch {
            LeaderboardManager.updateStudyPresence(this@TimerService, isStudying, subName, subColor)
        }
    }

    private fun handlePause() {
        if (currentTimerState != TimerState.STUDYING && currentTimerState != TimerState.BREAK) return
        stopBlockerMonitor()
        StudyAudioManager.pauseAmbient()
        prePauseState = currentTimerState
        currentTimerState = TimerState.PAUSED
        lastTimestamp = System.currentTimeMillis() / 1000
        AppAnalytics.trackSessionPause(this)
        TimelineLogger.record(this, TimerState.IDLE)
        if (accumulatedStudy > lastLeaderboardSyncStudySecs) {
            val chunk = (accumulatedStudy - lastLeaderboardSyncStudySecs).toInt()
            lastLeaderboardSyncStudySecs = accumulatedStudy
            val sub = SubjectTagManager.getSelectedSubject(this)
            serviceScope.launch {
                LeaderboardManager.syncStudyProgress(this@TimerService, chunk, isStudying = false, sub.name, sub.colorHex)
            }
        } else {
            syncPresence(false)
        }
        saveState()
        updateForegroundNotification()
        StudyWidgetProvider.refresh(this)
    }

    private fun finalizeSessionStats(completed: Boolean = false, alreadyFinalized: Boolean = false, preserveMicroSession: Boolean = false) {
        val isMicroSession = !preserveMicroSession && accumulatedStudy < 60L
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val sharedPrefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val savedFocus = sharedPrefs.getLong("${todayStr}_focus_total", 0L)
        val savedBreak = sharedPrefs.getLong("${todayStr}_break_total", 0L)

        if (!isMicroSession) {
            AppAnalytics.trackSessionEnd(this, timerMode, accumulatedStudy, completed = completed)
        }

        val remainingSecs = if (!isMicroSession && accumulatedStudy > lastLeaderboardSyncStudySecs) (accumulatedStudy - lastLeaderboardSyncStudySecs).toInt() else 0
        lastLeaderboardSyncStudySecs = 0L
        lastPeriodicCloudSyncStudySecs = 0L
        val currentSub = SubjectTagManager.getSelectedSubject(this)
        serviceScope.launch {
            if (remainingSecs > 0) {
                LeaderboardManager.syncStudyProgress(this@TimerService, remainingSecs, isStudying = false, currentSub.name, currentSub.colorHex)
            } else {
                LeaderboardManager.updateStudyPresence(this@TimerService, false)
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
                GoalHistoryManager.setDailyGoal(this@TimerService, StatsEngine.getDailyGoalSecs(sharedPrefs), forDateStr = todayStr)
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

        val stopPrefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        if (stopPrefs.getBoolean("pomo_grace_realloc_pending", false)) {
            val origSubId = stopPrefs.getString("pomo_grace_orig_subject_id", null) ?: SubjectTagManager.getSelectedSubject(this).id
            SubjectTagManager.finalizePomoGraceReallocation(this, origSubId)
        }

        val appCtx = applicationContext
        postStopSyncScope.launch {
            try {
                val backupMgr = BackupManager(appCtx)
                backupMgr.markDataModified()
                backupMgr.runSilentAutoBackup()
                if (AuthManager.isLoggedIn(appCtx)) {
                    CloudSyncManager.syncDataToCloud(appCtx, force = true)
                }
            } catch (e: Exception) {
                Log.w("TimerService", "Auto-sync after session finalize non-fatal exception", e)
            }
        }
    }

    private fun handleStop(completed: Boolean = false, alreadyFinalized: Boolean = false) {
        stopBlockerMonitor()
        StudyAudioManager.stopAmbient()
        val isMicroSession = accumulatedStudy < 60L
        val startTs = sessionStartTimestampMs
        sessionStartTimestampMs = 0L
        currentTimerState = TimerState.IDLE
        if (isMicroSession && startTs > 0L) {
            TimelineLogger.removeEntriesSince(this, startTs)
        } else {
            TimelineLogger.record(this, TimerState.IDLE)
        }
        finalizeSessionStats(completed, alreadyFinalized)

        lastTimestamp = 0L
        accumulatedStudy = 0L
        currentBreakSeconds = 0L
        focusRemainingSecs = 0L
        breakCountdownSecs = 0L
        breakRemainingSecs = 0L
        lectureModeEnabled = false
        continuousStudySecs = 0L
        isPendingActivityConfirmation = false
        activityConfirmationPromptTime = 0L
        cancelInactivityCheckNotification()
        val stopPrefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        stopPrefs.edit()
            .putBoolean("pomo_overtime_alerted", false)
            .remove("active_planner_goal_id")
            .remove("active_planner_goal_title")
            .remove("active_planner_goal_subject_id")
            .remove("active_planner_goal_subtopic")
            .remove("active_planner_goal_target_mins")
            .apply()
        saveState()

        stopForeground(STOP_FOREGROUND_REMOVE)
        foregroundStarted = false
        stopSelf()
        StudyWidgetProvider.refresh(this)
    }

    private fun handleStopSilent(alreadyFinalized: Boolean = false) {
        stopBlockerMonitor()
        StudyAudioManager.stopAmbient()
        val isMicroSession = accumulatedStudy < 60L
        val startTs = sessionStartTimestampMs
        sessionStartTimestampMs = 0L
        currentTimerState = TimerState.IDLE
        // Silent stop is used when switching subjects/chapters mid-session:
        // preserve the previous subject's timeline block so its time is never orphaned onto another subject.
        TimelineLogger.record(this, TimerState.IDLE)
        finalizeSessionStats(completed = false, alreadyFinalized = alreadyFinalized, preserveMicroSession = true)

        lastTimestamp = 0L
        accumulatedStudy = 0L
        currentBreakSeconds = 0L
        focusRemainingSecs = 0L
        breakCountdownSecs = 0L
        breakRemainingSecs = 0L
        lectureModeEnabled = false
        continuousStudySecs = 0L
        isPendingActivityConfirmation = false
        activityConfirmationPromptTime = 0L
        cancelInactivityCheckNotification()
        val stopSilentPrefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        stopSilentPrefs.edit()
            .putLong("focus_remaining_secs", 0L)
            .putLong("break_countdown_secs", 0L)
            .putLong("break_remaining_secs", 0L)
            .putBoolean("lecture_mode_enabled", false)
            .putBoolean("pomo_overtime_alerted", false)
            .remove("active_lecture_subject_id")
            .remove("active_planner_goal_id")
            .remove("active_planner_goal_title")
            .remove("active_planner_goal_subject_id")
            .remove("active_planner_goal_subtopic")
            .remove("active_planner_goal_target_mins")
            .apply()
        saveState()

        stopForeground(STOP_FOREGROUND_REMOVE)
        foregroundStarted = false
        stopSelf()
        StudyWidgetProvider.refresh(this)
    }

    private fun triggerVibrationPattern(pattern: LongArray) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager
                vibratorManager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
            }

            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val attrs = android.media.AudioAttributes.Builder()
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                        .build()
                    vibrator.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1), attrs)
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, -1)
                }
            }
        } catch (_: Exception) {}
    }

    private fun triggerVibration() {
        if (StudyAudioManager.isVibrateEnabled(this)) {
            triggerVibrationPattern(longArrayOf(0, 600))
        }
        StudyAudioManager.playCompletionChime(this)
    }

    // Single 600ms pulse intentionally matches standard alert; kept without triple vibration per user constraint
    private fun triggerInactivityVibration() {
        if (StudyAudioManager.isVibrateEnabled(this)) {
            triggerVibrationPattern(longArrayOf(0, 600))
        }
    }

    private fun triggerBreakEndVibration() {
        if (StudyAudioManager.isVibrateEnabled(this)) {
            triggerVibrationPattern(longArrayOf(0, 500))
        }
        StudyAudioManager.playCompletionChime(this)
    }

    private var cachedLectureJson: String? = null
    private var cachedEnabledLectures: List<LectureScheduleItem> = emptyList()

    private fun checkScheduledLectures(nowSecs: Long) {
        val sharedPrefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val jsonStr = sharedPrefs.getString("lecture_schedules_json", "[]") ?: "[]"
        if (jsonStr != cachedLectureJson) {
            cachedLectureJson = jsonStr
            cachedEnabledLectures = if (jsonStr == "[]") emptyList() else loadLectureSchedulesFromJson(jsonStr).filter { it.enabled }
        }
        val items = cachedEnabledLectures
        if (items.isEmpty()) return

        val cal = Calendar.getInstance().apply { timeInMillis = nowSecs * 1000 }
        val currentMins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val currentSecs = cal.get(Calendar.SECOND)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)

        for (item in items) {
            val startMins = parseTimeToMinutes(item.startTime) ?: continue
            val endMins = parseTimeToMinutes(item.endTime) ?: continue

            val inSession = if (endMins >= startMins) {
                currentMins in startMins until endMins
            } else {
                currentMins >= startMins || currentMins < endMins
            }
            if (inSession) {
                val skipKey = "skipped_lecture_${todayStr}_${item.title}_${item.startTime}"
                if (sharedPrefs.getBoolean(skipKey, false)) continue

                val diffMins = if (endMins >= currentMins) (endMins - currentMins) else (24 * 60 - currentMins + endMins)
                val remainingSecs = (diffMins * 60 - currentSecs).toLong().coerceAtLeast(1L)

                when (currentTimerState) {
                    TimerState.IDLE, TimerState.LECTURE_ENDED -> {
                        val switchKey = "lecture_switch_asked_${todayStr}_${item.title}_${item.startTime}"
                        if (!sharedPrefs.getBoolean(switchKey, false)) {
                            if (currentTimerState == TimerState.LECTURE_ENDED) {
                                finalizeSessionStats(completed = true)
                            }
                            sharedPrefs.edit()
                                .putBoolean(switchKey, true)
                                .putString("pending_lecture_skip_key", skipKey)
                                .putBoolean("pending_switch_to_lecture", false)
                                .apply()
                            handleStartLecture(item.title, item.subjectId, remainingSecs)
                        }
                    }
                    TimerState.STUDYING -> {
                        if (timerMode == "LECTURE" && lectureModeEnabled) {
                            // Active lecture countdown is currently running
                        } else {
                            // User is manually studying in stopwatch/custom mode — ask them to switch via dialog
                            val switchKey = "lecture_switch_asked_${todayStr}_${item.title}_${item.startTime}"
                            if (!sharedPrefs.getBoolean(switchKey, false)) {
                                sharedPrefs.edit()
                                    .putBoolean("pending_switch_to_lecture", true)
                                    .putBoolean(switchKey, true)
                                    .putString("pending_lecture_title", item.title)
                                    .putString("pending_lecture_start", item.startTime)
                                    .putString("pending_lecture_end", item.endTime)
                                    .putLong("pending_lecture_remaining_secs", remainingSecs)
                                    .putString("pending_lecture_skip_key", skipKey)
                                    .putString("pending_lecture_subject_id", item.subjectId)
                                    .apply()
                                postLectureStartedNotification(item.title)
                            }
                        }
                    }
                    else -> {}
                }
                break
            } else if (currentMins >= endMins && currentTimerState == TimerState.STUDYING
                && timerMode == "LECTURE" && lectureModeEnabled && focusRemainingSecs <= 0L && focusCountdownSecs > 0L) {

                currentTimerState = TimerState.LECTURE_ENDED
                lectureModeEnabled = false
                lecturePromptTimestamp = nowSecs
                focusRemainingSecs = 0L
                continuousStudySecs = 0L
                isPendingActivityConfirmation = false
                activityConfirmationPromptTime = 0L
                cancelInactivityCheckNotification()
                lastTimestamp = nowSecs
                lastElapsedSecs = android.os.SystemClock.elapsedRealtime() / 1000L
                triggerVibration()
                TimelineLogger.record(this, TimerState.LECTURE_ENDED)
                saveState()
                updateForegroundNotification()
                StudyWidgetProvider.refresh(this)
                break
            }
        }
    }

    private fun postLectureStartedNotification(lectureTitle: String) {
        ensureCompletionChannel()
        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_SWITCH_TO_LECTURE, true)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 6, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val notification = NotificationCompat.Builder(this, COMPLETION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_small_app_logo)
            .setContentTitle("Class Starting")
            .setContentText("Class '$lectureTitle' has started. Tap to switch timer.")
            .setAutoCancel(true)
            .setSound(soundUri)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
            .setContentIntent(openPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(COMPLETION_NOTIFICATION_ID, notification)
    }

    private fun handleExtendLecture(extendSecs: Long) {
        val now = System.currentTimeMillis() / 1000
        currentTimerState = TimerState.STUDYING
        timerMode = "LECTURE"
        lectureModeEnabled = true
        focusCountdownSecs = extendSecs
        focusRemainingSecs = extendSecs
        lecturePromptTimestamp = 0L
        lastTimestamp = now
        val sp = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        sp.edit()
            .putString("timer_mode", "LECTURE")
            .putString("timerState", TimerState.STUDYING.name)
            .putBoolean("lecture_mode_enabled", true)
            .putLong("focus_countdown_secs", extendSecs)
            .putLong("focus_remaining_secs", extendSecs)
            .putLong("lastTimestamp", now)
            .apply()
        val lid = sp.getString("active_lecture_subject_id", null)
        val sub = if (lid != null) SubjectTagManager.resolveSubject(this, lid) else SubjectTagManager.getSelectedSubject(this)
        TimelineLogger.record(this, TimerState.STUDYING, subId = sub.id, subName = sub.name, subColor = sub.colorHex)
        syncPresence(true, sub.name, sub.colorHex)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(COMPLETION_NOTIFICATION_ID)
        saveState()
        updateForegroundNotification()
        StudyWidgetProvider.refresh(this)

        startBackgroundLoop()
    }

    private fun handleStartLecture(title: String, subId: String, remainingSecs: Long) {
        android.util.Log.i("TimerService", "handleStartLecture: starting '$title' ($remainingSecs s remaining)")
        val now = System.currentTimeMillis() / 1000
        currentTimerState = TimerState.STUDYING
        timerMode = "LECTURE"
        lectureModeEnabled = true
        focusCountdownSecs = remainingSecs
        focusRemainingSecs = remainingSecs
        accumulatedStudy = 0L
        currentBreakSeconds = 0L
        continuousStudySecs = 0L
        sessionStartTimestampMs = System.currentTimeMillis()
        isPendingActivityConfirmation = false
        activityConfirmationPromptTime = 0L
        cancelInactivityCheckNotification()
        lecturePromptTimestamp = 0L
        lastTimestamp = now

        val prefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString("timer_mode", "LECTURE")
            .putBoolean("lecture_mode_enabled", true)
            .putLong("focus_countdown_secs", remainingSecs)
            .putLong("focus_remaining_secs", remainingSecs)
            .putString("timerState", TimerState.STUDYING.name)
            .putLong("accumulatedStudy", 0L)
            .putLong("currentBreakSeconds", 0L)
            .putLong("lastTimestamp", now)
            .putBoolean("pending_switch_to_lecture", false)
            .remove("pending_lecture_title")

        val effectiveSubId = if (subId.isNotBlank()) subId else prefs.getString("active_lecture_subject_id", null) ?: SubjectTagManager.getSelectedSubject(this).id
        editor.putString("active_lecture_subject_id", effectiveSubId)
        SubjectTagManager.setSelectedSubject(this, effectiveSubId)
        editor.apply()

        val sub = SubjectTagManager.resolveSubject(this, effectiveSubId)
        TimelineLogger.record(this, TimerState.STUDYING, subId = sub.id, subName = sub.name, subColor = sub.colorHex)
        syncPresence(true, sub.name, sub.colorHex)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(COMPLETION_NOTIFICATION_ID)

        triggerBreakEndVibration() // 1 single vibration pulse (500ms)

        saveState()
        updateForegroundNotification()
        StudyWidgetProvider.refresh(this)
        startBackgroundLoop()
    }

    private fun handleStartBreak(breakSecs: Long = 300L) {
        val now = System.currentTimeMillis() / 1000
        currentTimerState = TimerState.BREAK
        continuousStudySecs = 0L
        isPendingActivityConfirmation = false
        activityConfirmationPromptTime = 0L
        cancelInactivityCheckNotification()
        syncPresence(false)
        val prefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        if (focusRemainingSecs <= 0L) {
            focusRemainingSecs = prefs.getLong("focus_remaining_secs", 0L)
        }
        if (timerMode == "COUNTDOWN") {
            breakCountdownSecs = breakSecs
            breakRemainingSecs = breakSecs
        } else {
            breakCountdownSecs = 0L
            breakRemainingSecs = 0L
        }
        lecturePromptTimestamp = 0L
        lastTimestamp = now
        TimelineLogger.record(this, TimerState.BREAK)
        saveState()
        updateForegroundNotification()
        StudyWidgetProvider.refresh(this)

        startBackgroundLoop()
    }

    private fun startBackgroundLoop() {
        if (::timerRunnable.isInitialized) {
            handler.removeCallbacks(timerRunnable)
        }
        timerRunnable = Runnable {
            val now = System.currentTimeMillis() / 1000
            val currentDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            if (activeSessionDateStr == null) {
                activeSessionDateStr = currentDateStr
            } else if (activeSessionDateStr != currentDateStr) {
                handleMidnightRollover(currentDateStr, now)
            }

            checkScheduledLectures(now)
            if (currentTimerState == TimerState.LECTURE_ENDED) {
                if (lecturePromptTimestamp > 0L && (now - lecturePromptTimestamp) >= 60L) {
                    android.util.Log.i("TimerService", "Lecture ended prompt timed out after 60s. Finishing session.")
                    handleStop(completed = true)
                }
            } else if ((currentTimerState == TimerState.STUDYING || currentTimerState == TimerState.BREAK) && lastTimestamp > 0L) {
                val nowElapsed = android.os.SystemClock.elapsedRealtime() / 1000L
                val rawGap = if (lastElapsedSecs > 0L) (nowElapsed - lastElapsedSecs) else (now - lastTimestamp)
                if (rawGap > MAX_ACCEPTABLE_GAP_SECS) {
                    android.util.Log.w("TimerService", "Giant time gap of ${rawGap}s detected (>10m). Resetting timer state to PAUSED to prevent 12h inflation.")
                    closeOpenTimelineAt(this, lastTimestamp)
                    prePauseState = currentTimerState
                    currentTimerState = TimerState.PAUSED
                    lastTimestamp = now
                    lastElapsedSecs = nowElapsed
                    continuousStudySecs = 0L
                    saveState()
                    updateForegroundNotification()
                    StudyWidgetProvider.refresh(this)
                } else if (rawGap > 0L) {
                    val gap = rawGap
                    when (currentTimerState) {
                        TimerState.STUDYING -> {
                            accumulatedStudy += gap
                            continuousStudySecs += gap

                            // Optional App Blocker Fast Background Monitor (120ms polling)
                            if (AppBlockerManager.isEnabled(this@TimerService)) {
                                startBlockerMonitorIfNeeded()
                            } else {
                                stopBlockerMonitor()
                            }

                            // Anti-Cheat: 3.5 Hours Continuous Study Inactivity Check-in
                            if (!isPendingActivityConfirmation && continuousStudySecs >= CONTINUOUS_STUDY_LIMIT_SECS) {
                                isPendingActivityConfirmation = true
                                activityConfirmationPromptTime = now
                                val sp = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                                sp.edit()
                                    .putBoolean("pending_inactivity_check", true)
                                    .putLong("inactivity_prompt_timestamp", now)
                                    .putLong("activity_confirmation_prompt_time", now)
                                    .apply()
                                postInactivityCheckNotification()
                                triggerInactivityVibration()
                            }

                            // Anti-Cheat: Auto-pause if unconfirmed after 5 minutes (300s)
                            if (isPendingActivityConfirmation && (now - activityConfirmationPromptTime) >= INACTIVITY_CONFIRMATION_WINDOW_SECS) {
                                android.util.Log.w("TimerService", "Inactivity confirmation expired after 3.5h continuous study. Auto-pausing timer.")
                                prePauseState = TimerState.STUDYING
                                currentTimerState = TimerState.PAUSED
                                isPendingActivityConfirmation = false
                                continuousStudySecs = 0L
                                activityConfirmationPromptTime = 0L
                                cancelInactivityCheckNotification()
                                val sp = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                                sp.edit()
                                    .putBoolean("pending_inactivity_check", false)
                                    .putLong("inactivity_prompt_timestamp", 0L)
                                    .putLong("activity_confirmation_prompt_time", 0L)
                                    .apply()
                                saveState()
                                updateForegroundNotification()
                                postAutoPausedNotification()
                                StudyWidgetProvider.refresh(this@TimerService)
                                TimelineLogger.record(this@TimerService, TimerState.IDLE)
                                syncPresence(false)
                            }

                            val sp = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                            val isPomoGracePending = (timerMode == "COUNTDOWN") && sp.getBoolean("pomo_grace_realloc_pending", false)
                            if (isPomoGracePending) {
                                val promptStartTime = sp.getLong("pomo_prompt_start_time", 0L)
                                val elapsedSincePrompt = if (promptStartTime > 0L) (now - promptStartTime) else 0L
                                val origSubId = sp.getString("pomo_grace_orig_subject_id", null) ?: SubjectTagManager.getSelectedSubject(this@TimerService).id

                                if (elapsedSincePrompt >= 60L) {
                                    SubjectTagManager.finalizePomoGraceReallocation(this@TimerService, origSubId)
                                    SubjectTagManager.recordSubjectStudyTime(this@TimerService, origSubId, gap)
                                } else {
                                    SubjectTagManager.recordSubjectStudyTime(this@TimerService, "general", gap)
                                    val curGrace = sp.getLong("pomo_grace_seconds", 0L) + gap
                                    sp.edit().putLong("pomo_grace_seconds", curGrace).apply()
                                }
                            } else {
                                val activeSubjId = if (timerMode == "LECTURE" && lectureModeEnabled) {
                                    sp.getString("active_lecture_subject_id", null) ?: SubjectTagManager.getSelectedSubject(this@TimerService).id
                                } else {
                                    SubjectTagManager.getSelectedSubject(this@TimerService).id
                                }
                                val activeSubTopic = sp.getString("active_planner_goal_subtopic", null)?.takeIf { it.isNotBlank() }
                                    ?: SubjectTagManager.getSelectedSubTopic(this@TimerService, activeSubjId)
                                SubjectTagManager.recordSubjectStudyTime(this@TimerService, activeSubjId, gap, subTopic = activeSubTopic)

                                val activeGoalId = sp.getString("active_planner_goal_id", null)
                                if (!activeGoalId.isNullOrBlank()) {
                                    PlannerHistoryManager.recordGoalStudyTime(this@TimerService, activeGoalId, gap)
                                }
                            }

                            if (!isLeaderboardSyncInFlight && accumulatedStudy - lastLeaderboardSyncStudySecs >= 60L) {
                                val targetSyncSecs = accumulatedStudy
                                val chunk = (targetSyncSecs - lastLeaderboardSyncStudySecs).toInt()
                                isLeaderboardSyncInFlight = true
                                val sub = if (timerMode == "LECTURE" && lectureModeEnabled) {
                                    val lid = sp.getString("active_lecture_subject_id", null)
                                    if (lid != null) SubjectTagManager.resolveSubject(this@TimerService, lid) else SubjectTagManager.getSelectedSubject(this@TimerService)
                                } else {
                                    SubjectTagManager.getSelectedSubject(this@TimerService)
                                }
                                val appCtx = applicationContext
                                serviceScope.launch {
                                    try {
                                        val synced = LeaderboardManager.syncStudyProgress(appCtx, chunk, isStudying = true, sub.name, sub.colorHex)
                                        if (synced) {
                                            withContext(Dispatchers.Main) {
                                                if (currentTimerState == TimerState.STUDYING) {
                                                    lastLeaderboardSyncStudySecs = maxOf(lastLeaderboardSyncStudySecs, targetSyncSecs)
                                                }
                                            }
                                        }
                                    } finally {
                                        isLeaderboardSyncInFlight = false
                                    }
                                }
                            }
                            if (accumulatedStudy > 0L && accumulatedStudy - lastPeriodicCloudSyncStudySecs >= 900L) {
                                lastPeriodicCloudSyncStudySecs = accumulatedStudy
                                serviceScope.launch {
                                    CloudSyncManager.syncDataToCloud(this@TimerService, force = false)
                                }
                            }
                            if (timerMode == "COUNTDOWN" || (timerMode == "LECTURE" && lectureModeEnabled)) {
                                focusRemainingSecs -= gap
                                if (focusRemainingSecs <= 0L) {
                                    if (timerMode == "LECTURE" || lectureModeEnabled) {
                                        triggerVibration()
                                        AppAnalytics.trackSessionEnd(this@TimerService, timerMode, accumulatedStudy, completed = true)
                                        currentTimerState = TimerState.LECTURE_ENDED
                                        lectureModeEnabled = false
                                        getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).edit()
                                            .putBoolean("lecture_mode_enabled", false)
                                            .apply()
                                        lecturePromptTimestamp = now
                                        focusRemainingSecs = 0L
                                        continuousStudySecs = 0L
                                        isPendingActivityConfirmation = false
                                        activityConfirmationPromptTime = 0L
                                        cancelInactivityCheckNotification()
                                        lastTimestamp = now
                                        lastElapsedSecs = android.os.SystemClock.elapsedRealtime() / 1000L
                                        TimelineLogger.record(this, TimerState.LECTURE_ENDED)
                                        saveState()
                                        updateForegroundNotification()
                                        StudyWidgetProvider.refresh(this)
                                    } else {
                                        // COUNTDOWN (Pomodoro) mode ended
                                        val isFreedomMode = sp.getBoolean("pomodoro_freedom_mode", false)
                                        val isOvertimeEnabled = sp.getBoolean("pomodoro_overtime_enabled", true)
                                        if (isFreedomMode) {
                                            // Freedom Mode: continuous focus without break transitions or session caps
                                            triggerVibration()
                                            AppAnalytics.trackSessionEnd(this@TimerService, timerMode, accumulatedStudy, completed = true)
                                            val fullInterval = sp.getLong("focus_countdown_secs", focusCountdownSecs).coerceAtLeast(60L)
                                            focusRemainingSecs = fullInterval
                                            sp.edit().putLong("focus_remaining_secs", focusRemainingSecs).apply()
                                            saveState()
                                            updateForegroundNotification()
                                            postCountdownComplete()
                                            StudyWidgetProvider.refresh(this)
                                        } else if (isOvertimeEnabled) {
                                            // Overtime Flow: Countdown completed, keep timer running without interrupting deep focus
                                            val alreadyAlerted = sp.getBoolean("pomo_overtime_alerted", false)
                                            if (!alreadyAlerted) {
                                                sp.edit().putBoolean("pomo_overtime_alerted", true).apply()
                                                triggerVibration()
                                                AppAnalytics.trackSessionEnd(this@TimerService, timerMode, accumulatedStudy, completed = true)
                                                postCountdownComplete()
                                            }
                                            saveState()
                                            updateForegroundNotification()
                                            StudyWidgetProvider.refresh(this)
                                        } else {
                                            triggerVibration()
                                            AppAnalytics.trackSessionEnd(this@TimerService, timerMode, accumulatedStudy, completed = true)
                                            val autoBreak = sp.getBoolean("pomodoro_auto_break", true)
                                            sp.edit().putLong("focus_remaining_secs", 0L).apply()
                                            continuousStudySecs = 0L
                                            isPendingActivityConfirmation = false
                                            activityConfirmationPromptTime = 0L
                                            cancelInactivityCheckNotification()
                                            if (autoBreak) {
                                                currentTimerState = TimerState.BREAK
                                                focusRemainingSecs = 0L
                                                val pomoCount = sp.safeInt("pomo_completed_count", 0) + 1
                                                sp.edit().putInt("pomo_completed_count", pomoCount).apply()
                                                val longBreakInterval = sp.safeInt("pomo_long_break_interval", 4)
                                                val longBreakMins = sp.safeLong("pomo_long_break_duration_mins", 15L)
                                                val shortBreakMins = sp.safeLong("break_interval_minutes", 5L)
                                                val configuredBreakSecs = (if (pomoCount % longBreakInterval == 0) longBreakMins else shortBreakMins) * 60L
                                                breakCountdownSecs = configuredBreakSecs
                                                breakRemainingSecs = configuredBreakSecs
                                                lastTimestamp = now
                                                TimelineLogger.record(this, TimerState.BREAK)
                                                saveState()
                                                updateForegroundNotification()
                                                postCountdownComplete()
                                                StudyWidgetProvider.refresh(this)
                                            } else {
                                                handleStop(completed = true)
                                                postCountdownComplete()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        TimerState.BREAK -> {
                            stopBlockerMonitor()
                            currentBreakSeconds += gap
                            val sp = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                            val activeSubjId = if (timerMode == "LECTURE" && lectureModeEnabled) {
                                sp.getString("active_lecture_subject_id", null) ?: SubjectTagManager.getSelectedSubject(this@TimerService).id
                            } else {
                                SubjectTagManager.getSelectedSubject(this@TimerService).id
                            }
                            SubjectTagManager.recordSubjectBreakTime(this@TimerService, activeSubjId, gap)

                            // Only auto-stop break if in COUNTDOWN mode with an active break countdown
                            if (timerMode == "COUNTDOWN" && breakRemainingSecs > 0L) {
                                breakRemainingSecs -= gap
                                if (breakRemainingSecs <= 0L) {
                                    triggerBreakEndVibration()
                                    val autoStartFocus = sp.getBoolean("pomo_auto_start_focus", true)
                                    if (autoStartFocus) {
                                        currentTimerState = TimerState.STUDYING
                                        val pomodoroConfiguredSecs = sp.safeLong("study_interval_minutes", 25L) * 60L
                                        focusCountdownSecs = pomodoroConfiguredSecs
                                        focusRemainingSecs = pomodoroConfiguredSecs
                                        breakRemainingSecs = 0L
                                        breakCountdownSecs = 0L
                                        lastTimestamp = now
                                        val sub = SubjectTagManager.getSelectedSubject(this)
                                        TimelineLogger.record(this, TimerState.STUDYING, subId = sub.id, subName = sub.name, subColor = sub.colorHex)
                                        sp.edit()
                                            .putBoolean("pomo_prompt_subject_change", true)
                                            .putBoolean("pomo_grace_realloc_pending", true)
                                            .putString("pomo_grace_orig_subject_id", sub.id)
                                            .putLong("pomo_grace_seconds", 0L)
                                            .putLong("pomo_prompt_start_time", now)
                                            .apply()
                                        saveState()
                                        updateForegroundNotification()
                                        postBreakEndedNotification(sub.name)
                                        StudyWidgetProvider.refresh(this)
                                    } else {
                                        handleStop(completed = true)
                                        postCountdownComplete()
                                    }
                                }
                            }
                        }
                        else -> {}
                    }
                    lastTimestamp = now
                    lastElapsedSecs = nowElapsed
                    saveState()
                    updateForegroundNotification()
                    maybeFireGoalReached()
                }
            }
            handler.postDelayed(timerRunnable, 1000)
        }
        handler.post(timerRunnable)
    }

    private fun postCountdownComplete() {
        val isLecture = timerMode == "LECTURE" || lectureModeEnabled || currentTimerState == TimerState.LECTURE_ENDED
        if (isLecture) {
            // For lectures, updateForegroundNotification() already displays "Class Ended" with actions.
            // Avoid posting a duplicate completion notification.
            return
        }
        ensureCompletionChannel()
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 4, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val titleText = getString(R.string.notif_complete_title)
        val contentText = getString(R.string.notif_complete_text)

        val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val chimeAlreadyPlayed = StudyAudioManager.isChimeEnabled(this)
        val builder = NotificationCompat.Builder(this, COMPLETION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_flame)
            .setContentTitle(titleText)
            .setContentText(contentText)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (chimeAlreadyPlayed) {
            builder.setSilent(true)
        } else {
            builder.setSound(soundUri).setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
        }
        val notification = builder.build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(COMPLETION_NOTIFICATION_ID, notification)
    }

    private fun postBreakEndedNotification(subjectName: String) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("EXTRA_PROMPT_CHANGE_SUBJECT", true)
        }
        val openPending = PendingIntent.getActivity(
            this, 5, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val chimeAlreadyPlayed = StudyAudioManager.isChimeEnabled(this)
        val builder = NotificationCompat.Builder(this, COMPLETION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_flame)
            .setContentTitle("Break Ended · Next Session Started")
            .setContentText("Studying $subjectName. Tap to keep or switch subjects.")
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (chimeAlreadyPlayed) {
            builder.setSilent(true)
        } else {
            builder.setSound(soundUri).setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
        }
        val notification = builder.build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(COMPLETION_NOTIFICATION_ID, notification)
    }

    private fun handleConfirmActivity() {
        isPendingActivityConfirmation = false
        continuousStudySecs = 0L
        activityConfirmationPromptTime = 0L
        cancelInactivityCheckNotification()
        val prefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean("pending_inactivity_check", false)
            .putLong("inactivity_prompt_timestamp", 0L)
            .putLong("activity_confirmation_prompt_time", 0L)
            .apply()
        saveState()
    }

    private fun handleDevStartOrJump(intent: Intent) {
        if (!BuildConfig.DEBUG) return
        val mode = intent.getStringExtra(EXTRA_DEV_MODE) ?: timerMode
        val elapsedSecs = intent.getLongExtra(EXTRA_DEV_ELAPSED_SECS, 0L).coerceAtLeast(0L)
        val totalSecs = intent.getLongExtra(EXTRA_DEV_TOTAL_SECS, 25 * 60L).coerceAtLeast(1L)
        val explicitRemaining = intent.getLongExtra(EXTRA_DEV_REMAINING_SECS, -1L)

        val nowMs = System.currentTimeMillis()
        val nowSecs = nowMs / 1000L
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val prefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val wasIdle = (currentTimerState == TimerState.IDLE)

        activeSessionDateStr = todayStr
        lastTimestamp = nowSecs
        continuousStudySecs = 0L
        isPendingActivityConfirmation = false
        activityConfirmationPromptTime = 0L
        cancelInactivityCheckNotification()

        when (mode) {
            "BREAK" -> {
                currentTimerState = TimerState.BREAK
                currentBreakSeconds = elapsedSecs
                breakCountdownSecs = totalSecs
                breakRemainingSecs = if (explicitRemaining >= 0L) explicitRemaining else (totalSecs - elapsedSecs).coerceAtLeast(0L)
                prefs.edit()
                    .putLong("currentBreakSeconds", currentBreakSeconds)
                    .putLong("break_countdown_secs", breakCountdownSecs)
                    .putLong("break_remaining_secs", breakRemainingSecs)
                    .apply()
            }
            "COUNTDOWN" -> {
                timerMode = "COUNTDOWN"
                currentTimerState = TimerState.STUDYING
                lectureModeEnabled = false
                focusCountdownSecs = totalSecs
                focusRemainingSecs = if (explicitRemaining >= 0L) explicitRemaining else (totalSecs - elapsedSecs)
                accumulatedStudy = elapsedSecs
                sessionStartTimestampMs = nowMs - (elapsedSecs * 1000L)
                prefs.edit()
                    .putString("timer_mode", "COUNTDOWN")
                    .putString("timerMode", "COUNTDOWN")
                    .putLong("study_interval_minutes", (totalSecs / 60L).coerceAtLeast(1L))
                    .putBoolean("pomo_overtime_alerted", focusRemainingSecs < 0L)
                    .putBoolean("lecture_mode_enabled", false)
                    .apply()
            }
            "LECTURE" -> {
                timerMode = "LECTURE"
                currentTimerState = TimerState.STUDYING
                lectureModeEnabled = true
                focusCountdownSecs = totalSecs
                focusRemainingSecs = if (explicitRemaining >= 0L) explicitRemaining else (totalSecs - elapsedSecs).coerceAtLeast(1L)
                accumulatedStudy = elapsedSecs
                sessionStartTimestampMs = nowMs - (elapsedSecs * 1000L)
                prefs.edit()
                    .putString("timer_mode", "LECTURE")
                    .putString("timerMode", "LECTURE")
                    .putBoolean("lecture_mode_enabled", true)
                    .putLong("focus_countdown_secs", focusCountdownSecs)
                    .putLong("focus_remaining_secs", focusRemainingSecs)
                    .apply()
            }
            else -> {
                // STOPWATCH
                timerMode = "STOPWATCH"
                currentTimerState = TimerState.STUDYING
                lectureModeEnabled = false
                focusCountdownSecs = 0L
                focusRemainingSecs = 0L
                breakCountdownSecs = 0L
                breakRemainingSecs = 0L
                accumulatedStudy = elapsedSecs
                sessionStartTimestampMs = nowMs - (elapsedSecs * 1000L)
                prefs.edit()
                    .putString("timer_mode", "STOPWATCH")
                    .putString("timerMode", "STOPWATCH")
                    .putBoolean("lecture_mode_enabled", false)
                    .apply()
            }
        }

        if (wasIdle) {
            val activeSub = runCatching { SubjectTagManager.getSelectedSubject(this) }.getOrNull()
            TimelineLogger.recordRaw(
                context = this,
                state = if (currentTimerState == TimerState.BREAK) "BREAK" else "MANUAL_FOCUS",
                timestamp = sessionStartTimestampMs.takeIf { it > 0L } ?: nowMs,
                subId = activeSub?.id,
                subName = activeSub?.name,
                subColor = activeSub?.colorHex
            )
        }

        saveState()
        updateForegroundNotification()
        startBackgroundLoop()
        StudyWidgetProvider.refresh(this)
    }

    private fun postInactivityCheckNotification() {
        ensureCompletionChannel()
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 10, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val confirmIntent = Intent(this, TimerService::class.java).apply {
            action = ACTION_CONFIRM_ACTIVITY
        }
        val confirmPending = PendingIntent.getService(
            this, 11, confirmIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val notification = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_INACTIVITY)
            .setSmallIcon(R.drawable.ic_flame)
            .setContentTitle("Are you still studying?")
            .setContentText("3.5 hours continuous study reached. Tap below to confirm you are active.")
            .setAutoCancel(true)
            .setSound(soundUri)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .addAction(R.drawable.ic_flame, "I'm Still Studying", confirmPending)
            .build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(INACTIVITY_CHECK_NOTIFICATION_ID, notification)
    }

    private fun cancelInactivityCheckNotification() {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(INACTIVITY_CHECK_NOTIFICATION_ID)
    }

    private fun postAutoPausedNotification(message: String = "Study timer paused after 3.5h continuous session without activity check-in.") {
        ensureCompletionChannel()
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 12, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val notification = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_INACTIVITY)
            .setSmallIcon(R.drawable.ic_small_app_logo)
            .setContentTitle("Timer Auto-Paused")
            .setContentText(message)
            .setAutoCancel(true)
            .setSound(soundUri)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NotificationHelper.NOTIFICATION_ID_AUTO_PAUSED, notification)
    }

    private fun ensureCompletionChannel() {
        NotificationHelper.createAllNotificationChannels(this)
    }

    private fun maybeFireGoalReached() {
        val prefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (prefs.getString("goal_pinged_date", null) == todayStr) return
        val focus = prefs.getLong("${todayStr}_focus_total", 0L) + accumulatedStudy
        val goal = prefs.getLong("${todayStr}_goal_secs", StatsEngine.getDailyGoalSecs(prefs))
        if (focus < goal) return
        prefs.edit().putString("goal_pinged_date", todayStr).apply()

        GoalReminderScheduler.ensureChannel(this)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 2, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val soundUri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
        val notification = androidx.core.app.NotificationCompat.Builder(this, GoalReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_flame)
            .setContentTitle(getString(R.string.notif_goal_title))
            .setContentText(getString(R.string.notif_goal_text, goal / 3600, (goal % 3600) / 60))
            .setAutoCancel(true)
            .setSound(soundUri)
            .setDefaults(androidx.core.app.NotificationCompat.DEFAULT_SOUND or androidx.core.app.NotificationCompat.DEFAULT_LIGHTS)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .setCategory(androidx.core.app.NotificationCompat.CATEGORY_EVENT)
            .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .build()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(3002, notification)
    }

    private fun handleMidnightRollover(newDateStr: String, now: Long) {
        val prevDayStr = activeSessionDateStr ?: return
        android.util.Log.d("TimerService", "handleMidnightRollover: prevDay=$prevDayStr, newDate=$newDateStr, state=$currentTimerState, accumulatedStudy=$accumulatedStudy")

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val midnightMs = cal.timeInMillis
        val midnightSecs = midnightMs / 1000L

        val sp = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val prevFocus = sp.getLong("${prevDayStr}_focus_total", 0L)
        val prevBreak = sp.getLong("${prevDayStr}_break_total", 0L)

        val preMidnightGap = if (lastTimestamp > 0L && lastTimestamp < midnightSecs) {
            (midnightSecs - lastTimestamp).coerceIn(0L, MAX_ACCEPTABLE_GAP_SECS)
        } else 0L

        val studyForPrevDay = if (currentTimerState == TimerState.STUDYING) {
            accumulatedStudy + preMidnightGap
        } else {
            accumulatedStudy
        }
        val breakForPrevDay = if (currentTimerState == TimerState.BREAK) {
            currentBreakSeconds + preMidnightGap
        } else {
            currentBreakSeconds
        }

        // 1. Commit pre-midnight time to previous day's record
        sp.edit()
            .putLong("${prevDayStr}_focus_total", prevFocus + studyForPrevDay)
            .putLong("${prevDayStr}_break_total", prevBreak + breakForPrevDay)
            .apply()

        // 2. Terminate previous day's timeline session block at 23:59:59.999
        TimelineLogger.recordRaw(this, "IDLE", timestamp = midnightMs - 1L)

        // 3. Start fresh timeline session block at 00:00:00.000 for today if still active
        val currentSub = if (timerMode == "LECTURE" && lectureModeEnabled) {
            val lid = sp.getString("active_lecture_subject_id", null)
            if (lid != null) SubjectTagManager.resolveSubject(this, lid) else SubjectTagManager.getSelectedSubject(this)
        } else {
            SubjectTagManager.getSelectedSubject(this)
        }
        if (currentTimerState == TimerState.STUDYING) {
            TimelineLogger.recordRaw(
                this,
                "STUDYING",
                timestamp = midnightMs,
                subId = currentSub.id,
                subName = currentSub.name,
                subColor = currentSub.colorHex
            )
        } else if (currentTimerState == TimerState.BREAK) {
            TimelineLogger.recordRaw(this, "BREAK", timestamp = midnightMs)
        }

        // 4. Sync previous day's remaining study chunk to Leaderboard
        if (studyForPrevDay > lastLeaderboardSyncStudySecs) {
            val chunk = (studyForPrevDay - lastLeaderboardSyncStudySecs).toInt().coerceIn(0, MAX_ACCEPTABLE_GAP_SECS.toInt())
            serviceScope.launch {
                LeaderboardManager.syncStudyProgress(this@TimerService, chunk, isStudying = false, currentSub.name, currentSub.colorHex, studyDate = prevDayStr)
            }
        }

        // 5. Post-midnight remainder (time elapsed on the new day so far)
        val postMidnightGap = if (now > midnightSecs) (now - midnightSecs).coerceIn(0L, MAX_ACCEPTABLE_GAP_SECS) else 0L
        val rolloverGap = preMidnightGap + postMidnightGap
        if (rolloverGap > 0L) {
            if (currentTimerState == TimerState.STUDYING) {
                continuousStudySecs += rolloverGap
                if (timerMode == "COUNTDOWN" || (timerMode == "LECTURE" && lectureModeEnabled)) {
                    focusRemainingSecs = (focusRemainingSecs - rolloverGap).coerceAtLeast(0L)
                }
                val activeSubjId = if (timerMode == "LECTURE" && lectureModeEnabled) {
                    sp.getString("active_lecture_subject_id", null) ?: currentSub.id
                } else {
                    currentSub.id
                }
                val activeSubTopic = sp.getString("active_planner_goal_subtopic", null)?.takeIf { it.isNotBlank() }
                    ?: SubjectTagManager.getSelectedSubTopic(this, activeSubjId)
                SubjectTagManager.recordSubjectStudyTime(this, activeSubjId, rolloverGap, subTopic = activeSubTopic)
                val activeGoalId = sp.getString("active_planner_goal_id", null)
                if (!activeGoalId.isNullOrBlank()) {
                    PlannerHistoryManager.recordGoalStudyTime(this, activeGoalId, rolloverGap)
                }
            } else if (currentTimerState == TimerState.BREAK && timerMode == "COUNTDOWN") {
                breakRemainingSecs = (breakRemainingSecs - rolloverGap).coerceAtLeast(0L)
            }
        }

        accumulatedStudy = if (currentTimerState == TimerState.STUDYING) postMidnightGap else 0L
        currentBreakSeconds = if (currentTimerState == TimerState.BREAK) postMidnightGap else 0L
        lastLeaderboardSyncStudySecs = 0L
        lastPeriodicCloudSyncStudySecs = 0L
        lastTimestamp = now
        lastElapsedSecs = android.os.SystemClock.elapsedRealtime() / 1000L
        activeSessionDateStr = newDateStr

        // 6. Ensure new day's goal exists preserving user settings
        val configuredGoal = StatsEngine.getDailyGoalSecs(sp)
        if (!sp.contains("${newDateStr}_goal_secs") || sp.getLong("${newDateStr}_goal_secs", 0L) <= 0L) {
            GoalHistoryManager.setDailyGoal(this, configuredGoal, forDateStr = newDateStr)
        }

        serviceScope.launch(Dispatchers.IO) {
            try {
                val backupMgr = BackupManager(this@TimerService)
                backupMgr.markDataModified()
                backupMgr.runSilentAutoBackup()
                if (AuthManager.isLoggedIn(this@TimerService)) {
                    CloudSyncManager.syncDataToCloud(this@TimerService, force = true)
                }
            } catch (e: Exception) {
                Log.w("TimerService", "Auto-sync at midnight rollover non-fatal exception", e)
            }
        }

        saveState()
        updateForegroundNotification()
        StudyWidgetProvider.refresh(this)
    }

    private fun loadSavedState() {
        val sharedPrefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        currentTimerState = runCatching { TimerState.valueOf(sharedPrefs.safeString("timerState", "IDLE") ?: "IDLE") }.getOrDefault(TimerState.IDLE)
        lastTimestamp = sharedPrefs.safeLong("lastTimestamp", 0L)
        lastElapsedSecs = 0L
        if (lastTimestamp > 100_000_000_000L) {
            lastTimestamp /= 1000L
            sharedPrefs.edit().putLong("lastTimestamp", lastTimestamp).apply()
        }
        accumulatedStudy = sharedPrefs.safeLong("accumulatedStudy", 0L)
        currentBreakSeconds = sharedPrefs.safeLong("currentBreakSeconds", 0L)
        lastLeaderboardSyncStudySecs = sharedPrefs.safeLong("last_leaderboard_sync_study_secs", 0L)
        sessionStartTimestampMs = sharedPrefs.safeLong("session_start_timestamp_ms", 0L)
        activeSessionDateStr = sharedPrefs.safeString("active_session_date_str", SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
        timerMode = sharedPrefs.safeString("timer_mode", sharedPrefs.safeString("timerMode", "STOPWATCH")) ?: "STOPWATCH"

        val nowSecs = System.currentTimeMillis() / 1000L
        val currentDateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        if (activeSessionDateStr != null && activeSessionDateStr != currentDateStr) {
            val prevDay = activeSessionDateStr!!
            android.util.Log.d("TimerService", "loadSavedState: Offline date rollover detected from $prevDay to $currentDateStr")
            if (accumulatedStudy > 0L || currentBreakSeconds > 0L) {
                val prevFocus = sharedPrefs.getLong("${prevDay}_focus_total", 0L)
                val prevBreak = sharedPrefs.getLong("${prevDay}_break_total", 0L)
                sharedPrefs.edit()
                    .putLong("${prevDay}_focus_total", prevFocus + accumulatedStudy)
                    .putLong("${prevDay}_break_total", prevBreak + currentBreakSeconds)
                    .apply()
                val prevDayEndMs = runCatching {
                    val prevDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(prevDay)
                    if (prevDate != null) {
                        Calendar.getInstance().apply {
                            time = prevDate
                            set(Calendar.HOUR_OF_DAY, 23)
                            set(Calendar.MINUTE, 59)
                            set(Calendar.SECOND, 59)
                            set(Calendar.MILLISECOND, 999)
                        }.timeInMillis
                    } else null
                }.getOrNull() ?: (System.currentTimeMillis() - 1000L)
                TimelineLogger.recordRaw(this, "IDLE", timestamp = prevDayEndMs)
            }
            if (currentTimerState == TimerState.PAUSED) {
                accumulatedStudy = 0L
                currentBreakSeconds = 0L
                lastTimestamp = 0L
                lastLeaderboardSyncStudySecs = 0L
                lastPeriodicCloudSyncStudySecs = 0L
                continuousStudySecs = 0L
                isPendingActivityConfirmation = false
            } else if (currentTimerState != TimerState.STUDYING && currentTimerState != TimerState.BREAK) {
                accumulatedStudy = 0L
                currentBreakSeconds = 0L
                lastTimestamp = 0L
                lastLeaderboardSyncStudySecs = 0L
                lastPeriodicCloudSyncStudySecs = 0L
                currentTimerState = TimerState.IDLE
                continuousStudySecs = 0L
                isPendingActivityConfirmation = false
            } else {
                val gap = nowSecs - lastTimestamp
                if (gap > MAX_ACCEPTABLE_GAP_SECS) {
                    closeOpenTimelineAt(this, lastTimestamp)
                    accumulatedStudy = 0L
                    currentBreakSeconds = 0L
                    lastTimestamp = 0L
                    lastLeaderboardSyncStudySecs = 0L
                    currentTimerState = TimerState.IDLE
                    continuousStudySecs = 0L
                    isPendingActivityConfirmation = false
                } else {
                    accumulatedStudy = 0L
                    currentBreakSeconds = 0L
                    lastLeaderboardSyncStudySecs = 0L
                    lastTimestamp = nowSecs
                    val currentSub = SubjectTagManager.getSelectedSubject(this)
                    if (currentTimerState == TimerState.STUDYING) {
                        TimelineLogger.recordRaw(
                            this,
                            "STUDYING",
                            subId = currentSub.id,
                            subName = currentSub.name,
                            subColor = currentSub.colorHex
                        )
                    } else if (currentTimerState == TimerState.BREAK) {
                        TimelineLogger.recordRaw(this, "BREAK")
                    }
                }
            }
            activeSessionDateStr = currentDateStr
            saveState()
        }

        // Self-heal corrupted 0-second PAUSED session to clean IDLE
        if (currentTimerState == TimerState.PAUSED && accumulatedStudy == 0L && currentBreakSeconds == 0L) {
            android.util.Log.w("TimerService", "loadSavedState: Zero-second PAUSED state detected. Resetting to IDLE.")
            currentTimerState = TimerState.IDLE
            lastTimestamp = 0L
            saveState()
        }

        // Only pause if active running session (STUDYING or BREAK). A PAUSED session is already paused.
        if (lastTimestamp > 0L && (nowSecs - lastTimestamp) > MAX_ACCEPTABLE_GAP_SECS && (currentTimerState == TimerState.STUDYING || currentTimerState == TimerState.BREAK)) {
            android.util.Log.w("TimerService", "loadSavedState: Stale active timer state detected with gap of ${nowSecs - lastTimestamp}s. Resetting state to PAUSED to prevent 12h inflation.")
            closeOpenTimelineAt(this, lastTimestamp)
            prePauseState = currentTimerState
            currentTimerState = TimerState.PAUSED
            lastTimestamp = nowSecs
            continuousStudySecs = 0L
            saveState()
            postAutoPausedNotification("Timer auto-paused after prolonged background gap.")
        }

        val pomodoroConfiguredSecs = sharedPrefs.safeLong("study_interval_minutes", 25L) * 60L
        focusCountdownSecs = if (timerMode == "LECTURE") {
            sharedPrefs.safeLong("focus_countdown_secs", pomodoroConfiguredSecs)
        } else {
            pomodoroConfiguredSecs
        }
        focusRemainingSecs = sharedPrefs.safeLong("focus_remaining_secs", 0L)
        breakCountdownSecs = sharedPrefs.safeLong("break_countdown_secs", 300L)
        breakRemainingSecs = sharedPrefs.safeLong("break_remaining_secs", 0L)
        lectureModeEnabled = sharedPrefs.safeBoolean("lecture_mode_enabled", false)
        lecturePromptTimestamp = sharedPrefs.safeLong("lecture_prompt_timestamp", 0L)
        val rawPrePause = sharedPrefs.safeString("pre_pause_state", sharedPrefs.safeString("prePauseState", "STUDYING")) ?: "STUDYING"
        prePauseState = runCatching { TimerState.valueOf(rawPrePause) }.getOrDefault(TimerState.STUDYING)
        if (prePauseState != TimerState.STUDYING && prePauseState != TimerState.BREAK) {
            prePauseState = TimerState.STUDYING
        }
        continuousStudySecs = sharedPrefs.safeLong("continuous_study_secs", 0L)
        isPendingActivityConfirmation = sharedPrefs.safeBoolean("is_pending_activity_confirmation", false)
        activityConfirmationPromptTime = sharedPrefs.getLong("activity_confirmation_prompt_time", 0L)

        // Clean up any stale lecture state so the service always starts from a known-good state.
        // checkScheduledLectures() will re-enable lectureModeEnabled within 1 second if a class is ongoing.
        if (timerMode == "LECTURE") {
            when (currentTimerState) {
                TimerState.LECTURE_ENDED -> {
                    // Previous lecture ended — reset to IDLE so user starts fresh
                    android.util.Log.d("TimerService", "loadSavedState: clearing stale LECTURE_ENDED → IDLE")
                    currentTimerState = TimerState.IDLE
                    lectureModeEnabled = false
                    focusRemainingSecs = 0L
                    lastTimestamp = 0L
                }
                TimerState.STUDYING -> {
                    if (lectureModeEnabled && focusRemainingSecs <= 0L) {
                        // Lecture countdown already expired — reset to IDLE
                        android.util.Log.d("TimerService", "loadSavedState: clearing stale STUDYING/expired → IDLE")
                        closeOpenTimelineAt(this, lastTimestamp)
                        currentTimerState = TimerState.IDLE
                        lectureModeEnabled = false
                        lastTimestamp = 0L
                    }
                }
                TimerState.BREAK -> {
                    if (lectureModeEnabled) {
                        // Auto-break after lecture — clear lecture flag so next start is clean stopwatch
                        android.util.Log.d("TimerService", "loadSavedState: clearing stale BREAK lectureModeEnabled")
                        lectureModeEnabled = false
                    }
                }
                else -> {}
            }
        }
        if (currentTimerState != TimerState.STUDYING) {
            continuousStudySecs = 0L
            isPendingActivityConfirmation = false
            activityConfirmationPromptTime = 0L
            cancelInactivityCheckNotification()
        }
        android.util.Log.d("TimerService", "loadSavedState: state=$currentTimerState mode=$timerMode lectureEnabled=$lectureModeEnabled focusRemaining=$focusRemainingSecs continuousStudySecs=$continuousStudySecs")
    }

    private fun saveState() {
        val prefs = getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val modeToSave = if (currentTimerState == TimerState.IDLE) {
            prefs.getString("timer_mode", timerMode) ?: timerMode
        } else {
            timerMode
        }
        prefs.edit().apply {
            putString("timerState", currentTimerState.name)
            putString("timer_mode", modeToSave)
            putLong("lastTimestamp", lastTimestamp)
            putLong("accumulatedStudy", accumulatedStudy)
            putLong("currentBreakSeconds", currentBreakSeconds)
            putLong("last_leaderboard_sync_study_secs", lastLeaderboardSyncStudySecs)
            putLong("session_start_timestamp_ms", sessionStartTimestampMs)
            putString("active_session_date_str", activeSessionDateStr ?: SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
            putLong("focus_countdown_secs", focusCountdownSecs)
            putLong("focus_remaining_secs", focusRemainingSecs)
            putLong("break_countdown_secs", breakCountdownSecs)
            putLong("break_remaining_secs", breakRemainingSecs)
            putBoolean("lecture_mode_enabled", lectureModeEnabled)
            putLong("lecture_prompt_timestamp", lecturePromptTimestamp)
            putString("pre_pause_state", prePauseState.name)
            putLong("continuous_study_secs", continuousStudySecs)
            putBoolean("is_pending_activity_confirmation", isPendingActivityConfirmation)
            putLong("activity_confirmation_prompt_time", activityConfirmationPromptTime)
            apply()
        }
    }


    /**
     * Formats total seconds into HH:MM:SS format specifically for ongoing notification tray text.
     * Note: Kept local to TimerService rather than using TimeFormat.formatDuration() which outputs "Xh Xm".
     */
    private fun formatTime(totalSeconds: Long): String {
        val hrs = totalSeconds / 3600
        val mins = (totalSeconds % 3600) / 60
        val secs = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    }

    private fun createNotificationChannel() {
        NotificationHelper.createAllNotificationChannels(this)
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveState()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        saveState()
        stopBlockerMonitor()
        StudyAudioManager.stopAmbient()
        handler.removeCallbacks(timerRunnable)
        serviceScope.cancel()
        foregroundStarted = false
        super.onDestroy()
    }
}
