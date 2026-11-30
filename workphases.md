# StudyTimer App — Audit & Fix Work Phases

This file tracks all issues identified in the codebase audit, grouped into 6 sequential phases. Update checkboxes (`[x]`) and add verification notes as each item is completed and tested.

---

## Phase 1: Critical Crashes, Failing Tests & Data-Loss Prevention
*Goal: Fix active test failures, foreground service crashes, and data-wiping bugs.*

- [x] **1.1 Fix 3 failing tests in `TodayFocusRatchetTest`**
  - Files: `app/src/main/java/com/madeby/JAI/StatsEngine.kt` (`sanitizeAndHealHistoricalTotals`, `reconcileDayTotals` around lines 385–422), `app/src/test/java/com/madeby/JAI/TodayFocusRatchetTest.kt`
  - Issue: Keeps `storedFocus` / `storedBreak` when `focusSum == 0L` / `breakSum == 0L` instead of reconciling to `0` when timeline is empty.
  - Verify: `.\gradlew.bat testDebugUnitTest --no-daemon` passed (`BUILD SUCCESSFUL`).
- [x] **1.2 Fix `ForegroundServiceDidNotStartInTimeException` on cold `ACTION_STOP`**
  - File: `app/src/main/java/com/madeby/JAI/TimerService.kt` (lines 190–203, 389–398)
  - Issue: `onStartCommand()` handles `ACTION_STOP` / `ACTION_STOP_SILENT` and returns `START_NOT_STICKY` without calling `startForeground()`, crashing if invoked via `startForegroundService()` (e.g., from `StudyWidgetProvider.kt:179-187`).
- [x] **1.3 Stop cancelling end-of-session cloud sync & backup in `TimerService.handleStop()`**
  - File: `app/src/main/java/com/madeby/JAI/TimerService.kt` (lines 651–748, 1870)
  - Issue: `serviceScope.launch` for leaderboard sync, backup, and `CloudSyncManager.syncDataToCloud()` is immediately followed by `stopSelf()`, which triggers `onDestroy()` -> `serviceScope.cancel()`.
- [x] **1.4 Fix `reconcileStartupState()` self-disabling after one run**
  - File: `app/src/main/java/com/madeby/JAI/TimerService.kt` (lines 147, 163–164, 1822)
  - Issue: Reads `"timer_state"` before `"timerState"` and writes `"timer_state" = "IDLE"`, while `saveState()` only writes `"timerState"`.
- [x] **1.5 Fix `CloudSyncManager.restoreDataFromCloud()` wiping local data before JSON parse + add sync lock**
  - File: `app/src/main/java/com/madeby/JAI/CloudSyncManager.kt` (lines 1120–1166)
  - Issue: Clears `StudyTimerPrefs`, `studytimer_subject_tags`, and `studytimer_exam_countdowns` before parsing `prefsStr` / `subjectTagsStr`. Also lacks a mutex across concurrent `syncDataToCloud`, `mergeCloudAndLocalData`, and `restoreDataFromCloud`.
- [x] **1.6 Fix stale `hasLocalData` check in `LoginActivity`**
  - File: `app/src/main/java/com/madeby/JAI/LoginActivity.kt` (lines 257, 265, 289)
  - Issue: Captures `hasLocalData` before `AuthManager.resetLocalUserData(this)` and uses the stale boolean to choose merge instead of restore.
- [x] **1.7 Fix unreachable auto-restore in `BackupManager`**
  - Files: `app/src/main/java/com/madeby/JAI/SplashActivity.kt` (line 34), `app/src/main/java/com/madeby/JAI/BackupManager.kt` (lines 230, 503), `app/src/main/java/com/madeby/JAI/MainActivity.kt` (line 1001)
  - Issue: `SplashActivity` calls `verifyAppVersionAndMigrate()` which writes `last_run_version_code` to `StudyTimerPrefs`, making `sharedPrefs.all.isNotEmpty()` always true when `triggerAutoRestoreIfPresent()` runs.
- [x] **1.8 Fix `MainActivity` delayed dialog `BadTokenException` & `onResume()` coroutine leak**
  - Files: `app/src/main/java/com/madeby/JAI/MainActivity.kt` (lines 3871, 3980–3995), `app/src/main/java/com/madeby/JAI/SystemDialogHelper.kt` (lines 124–127)
  - Issue: `onStart()` `postDelayed` runnables aren't removed in `onStop()`/`onDestroy()`; `showBatteryOptimizationDialog()` doesn't check `isFinishing || isDestroyed`; `onResume()` creates an unmanaged `CoroutineScope(Dispatchers.IO)` instead of `lifecycleScope`.

---

## Phase 2: Timer Accuracy, Midnight Rollover, Alarms & Widgets
*Goal: Make timing, alarms, notifications, and home-screen widgets reliable.*

- [x] **2.1 Switch timer delta calculation from wall-clock to monotonic `SystemClock.elapsedRealtime()`**
  - File: `app/src/main/java/com/madeby/JAI/TimerService.kt` (lines 31–36, 1041–1048, 1290)
  - Note: Monotonic `lastElapsedSecs` now drives in-process tick deltas (immune to NTP/timezone jumps); `lastTimestamp` remains in prefs for cross-process/reboot recovery. (Note: dedicated `AlarmManager` Doze completion wakeups were not added yet.)
  - Verify: `.\gradlew.bat testDebugUnitTest --no-daemon` passed (`BUILD SUCCESSFUL`).
- [x] **2.2 Fix midnight rollover deductions & offline `IDLE` timestamp**
  - File: `app/src/main/java/com/madeby/JAI/TimerService.kt` (lines 1632–1731)
  - Issue: `handleMidnightRollover()` now deducts `rolloverGap` from `focusRemainingSecs`/`breakRemainingSecs`, adds to `continuousStudySecs`, and records to `SubjectTagManager`/`PlannerHistoryManager`; offline rollover logs `IDLE` at `23:59:59.999` of `prevDay`.
- [x] **2.3 Reschedule recurring per-goal reminders in `GoalReminderReceiver`**
  - File: `app/src/main/java/com/madeby/JAI/GoalReminderReceiver.kt` (lines 33–38), `GoalReminderScheduler.kt` (lines 53–81, 119)
  - Issue: `ACTION_GOAL_ITEM_REMIND` now calls `GoalReminderScheduler.rescheduleAllGoalReminders(context)`; extracted `scheduleAlarmSafe()` using `setAndAllowWhileIdle(...)` on M+ fallback.
- [x] **2.4 Fix `LectureScheduleReceiver` background FGS crash & overnight/early-wakeup edge cases**
  - Files: `app/src/main/java/com/madeby/JAI/LectureScheduleReceiver.kt` (lines 22–84), `app/src/main/java/com/madeby/JAI/LectureScheduleScheduler.kt` (lines 79–81, 102–116)
  - Issue: Calls `startForegroundService()` from `BOOT_COMPLETED` and inexact alarms on Android 12+/14+ without exact alarm permission; `10_000L` ms window can skip today's lecture; `startMins until endMins` fails for overnight schedules.
- [x] **2.5 Fix `StudyWidgetProvider` Pause-vs-Break mismatch & light widget text color**
  - File: `app/src/main/java/com/madeby/JAI/StudyWidgetProvider.kt` (lines 84, 104–109, 170)
  - Issue: `"⏸ PAUSE"` sends `ACTION_TOGGLE` (transitions `STUDYING -> BREAK` instead of `PAUSED`); `LECTURE_ENDED` shows `"▶ START FOCUS"`; `IDLE` status text is hardcoded `0x88FFFFFF` on light widgets.
- [x] **2.6 Fix notification `PendingIntent` `requestCode = 5` collision & triple-overlapping audio**
  - File: `app/src/main/java/com/madeby/JAI/TimerService.kt` (lines 870–891, 1155–1201, 1340)
  - Issue: `postLectureStartedNotification` and `postBreakEndedNotification` both use `requestCode = 5`; completion triggers `playCompletionChime`, `RingtoneManager`, and notification `.setSound()` simultaneously.

---

## Phase 3: Battery Drain, Performance & Main-Thread Relief
*Goal: Eliminate excessive CPU, Binder IPC, disk I/O, and memory churn.*

- [x] **3.1 Fix `PrefsSafe.kt` `SharedPreferences.all` map-copying on every read**
  - File: `app/src/main/java/com/madeby/JAI/PrefsSafe.kt` (lines 5–50)
  - Issue: `all[key]` allocates and copies the entire `StudyTimerPrefs` map on every `safeInt`/`safeLong`/`safeString` call (called ~16x/sec in `MainActivity.updateRunnable`).
- [x] **3.2 Throttle `StudyWidgetProvider.refresh()` & move `TimerService` per-second JSON/stats writes off main thread**
  - Files: `app/src/main/java/com/madeby/JAI/TimerViewModel.kt` (lines 43–46), `app/src/main/java/com/madeby/JAI/TimerService.kt` (lines 1021–1298), `app/src/main/java/com/madeby/JAI/SubjectTagManager.kt` (lines 629–664)
  - Issue: Every-second `accumulatedStudy` change triggers full widget + bitmap redraws; `TimerService.timerRunnable` parses/writes multiple JSON strings and rebuilds notifications every second on `Looper.getMainLooper()`.
- [x] **3.3 Reduce App Blocker polling frequency & cache system essential packages**
  - Files: `app/src/main/java/com/madeby/JAI/TimerService.kt` (lines 71–92), `app/src/main/java/com/madeby/JAI/AppBlockerManager.kt` (lines 271–298, 457–517)
  - Issue: Polls `UsageStatsManager.queryEvents()` and `PackageManager`/`TelecomManager` every 100ms–300ms throughout study sessions.
- [x] **3.4 Move blocking backup/export file I/O off the main thread**
  - Files: `app/src/main/java/com/madeby/JAI/AccountDialogHelper.kt` (lines 303–381), `app/src/main/java/com/madeby/JAI/MainActivity.kt` (line 629), `app/src/main/java/com/madeby/JAI/SplashActivity.kt` (line 34)
- [x] **3.5 Fix `WallpaperManager` OOMs & `LiveWallpaperView` leaks/allocations**
  - Files: `app/src/main/java/com/madeby/JAI/WallpaperManager.kt` (lines 185–245, 452–464, 511–555), `app/src/main/java/com/madeby/JAI/MainActivity.kt` (line 454), `app/src/main/java/com/madeby/JAI/LiveWallpaperView.kt` (lines 187–218, 374–477)
  - Issue: No `inSampleSize` downsampling or OOM catch on custom wallpapers; `LiveWallpaperView` leaks `FileInputStream`/`MediaPlayer` on error and allocates `Gradient` objects per frame in `onDraw()`.

---

## Phase 4: App Blocker, Sensors, Audio & UX Polish
*Goal: Fix everyday user-facing quirks and edge cases.*

- [x] **4.1 Fix Focus Lock trapping user on "Grant Usage Access" + stale `cachedBlockedPackages`**
  - Files: `app/src/main/java/com/madeby/JAI/AppBlockerSettingsSheet.kt` (lines 454–464, 998–1045), `app/src/main/java/com/madeby/JAI/AppBlockerManager.kt` (lines 143, 173–187, 345–361), `app/src/main/java/com/madeby/JAI/BlockerOverlayWindowManager.kt` (lines 68–136, 371–380)
  - Issue: Leaving `MainActivity` to grant Usage Access triggers Focus Lock over Settings; first-time `loadInstalledApps()` doesn't update `cachedBlockedPackages`; `addView` failure leaves stale refs; fallback `startActivity` lacks `try/catch`.
- [x] **4.2 Fix `FlipToFocusManager.stop()` state lockup & screen-off auto-pause**
  - Files: `app/src/main/java/com/madeby/JAI/FlipToFocusManager.kt` (lines 89–131, 193–197), `app/src/main/java/com/madeby/JAI/MainActivity.kt` (line 3899)
  - Issue: `stop()` doesn't reset `targetPendingState = null`; `isRegistered = true` even when all sensors are null; `onPause()` stops sensors and breaks face-up auto-pause.
- [x] **4.3 Fix `StudyAudioManager` `AudioFocus`, `MediaPlayer` leaks & IDLE preview**
  - Files: `app/src/main/java/com/madeby/JAI/StudyAudioManager.kt` (lines 165–348), `app/src/main/java/com/madeby/JAI/AmbientSoundBottomSheet.kt` (lines 181–187)
  - Issue: Never requests `AudioFocus`; calls `setAudioAttributes` after `MediaPlayer.create()`; lacks `OnErrorListener` and `release()` on error; IDLE preview loops indefinitely.
- [x] **4.4 Fix `fontScale` accessibility, `AppAnalytics` offline loss & `TimelineJson` corruption**
  - Files: `app/src/main/java/com/madeby/JAI/StudyTimerApp.kt` (line 10), `app/src/main/java/com/madeby/JAI/AppAnalytics.kt` (lines 38, 258, 327–350), `app/src/main/java/com/madeby/JAI/TimelineJson.kt` (line 143)

---

## Phase 5: Security & Privacy Hardening
*Goal: Protect secrets, user accounts, and update integrity.*

- [x] **5.1 Remove client-side secrets & cleartext dev IP from release builds**
  - Files: `app/build.gradle.kts` (lines 64–67), `app/src/main/java/com/madeby/JAI/ProfileSyncService.kt` (lines 19–20, 355, 408), `app/src/main/java/com/madeby/JAI/DeveloperToolsHelper.kt` (lines 4420–4432), `app/src/main/res/xml/network_security_config.xml` (lines 10–15)
  - Issue: `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`, default `DEV_ADMIN_PASSKEY` (`"JAI#Admin7370"`), and `10.73.183.7` cleartext allowance are compiled into release builds. Gate `DeveloperToolsHelper` behind `BuildConfig.DEBUG`.
- [x] **5.2 Harden Auth, Cloud Sync & PostgREST queries**
  - Files: `app/src/main/java/com/madeby/JAI/CloudSyncManager.kt` (lines 75–97, 1050–1059, 1335–1341), `app/src/main/java/com/madeby/JAI/LoginActivity.kt` (lines 69–71, 360–472), `app/src/main/java/com/madeby/JAI/LeaderboardManager.kt` (lines 251–424), `app/src/main/java/com/madeby/JAI/AuthManager.kt`
  - Issue: `anonKey` fallback bypasses user JWTs; `LoginActivity` lacks `state`/PKCE & JWT signature verification and logs in on failed exchange; `LeaderboardManager` doesn't URL-encode query params; `AuthManager` stores tokens in plaintext `SharedPreferences`.
- [x] **5.3 Harden `UpdateChecker` & HTTP connections**
  - Files: `app/src/main/java/com/madeby/JAI/UpdateChecker.kt` (lines 34–118), `app/src/main/java/com/madeby/JAI/SystemDialogHelper.kt` (lines 226–232, 426–427, 574)
  - Issue: No `https://` / domain allowlist or SHA-256 verification on `apkUrl` / `actionUrl`; blank `broadcast.id` generates timestamp ID; `isHardBlocked` triggers even when `versionCode <= currentVersion`; missing HTTP timeouts & `disconnect()`.

---

## Phase 6: Architecture & Maintainability Cleanup
*Goal: Eliminate vibe-coded duplication and god classes so bugs don't return.*

- [x] **6.1 Consolidate duplicated `HttpURLConnection` boilerplate into one shared HTTP client**
  - Added `HttpClient.kt` (`request`, `supabaseHeaders` with 10s timeouts and `disconnect()`) and migrated `TermsConsentManager.kt`, `CrashReporter.kt`, and `AppAnalytics.kt`.
- [x] **6.2 Unify dual/mismatched `SharedPreferences` keys** (`last_seen_broadcast_id`/`dismissed_broadcast_id`, `update_dismissed_version`/`skipped_update_version`, and extracted `SyncPrefSchema.kt` shared across `CloudSyncManager.kt` and `BackupManager.kt`)
- [x] **6.3 Eliminate `MainActivity`'s 500ms redundant `SharedPreferences` write-back loop** (guarded `currentTimerState`, `timerMode`, and `prePauseState` setters in `MainActivity.kt` so unchanged ticks don't call `prefs.edit().apply()`)
- [x] **6.4 Deduplicate `NotificationHelper` channel creation & re-enable release Lint**
  - Deduplicated 6 identical notification channel blocks in `NotificationHelper.kt` into a single loop.
  - Note: Full file-splitting of `PlannerPanelBuilder.kt` (7,361L), `SettingsPanelBuilder.kt` (4,554L), and `MainActivity.kt` (4,489L) can be done incrementally as features are touched.
- [x] **6.5 Re-enabled `lint { checkReleaseBuilds = true; abortOnError = false }` in `app/build.gradle.kts`** and verified all unit tests pass (`.\gradlew.bat testDebugUnitTest --no-daemon`).
