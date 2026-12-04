# StudyTimer Refactoring & Stability Audit (`extraction.md`)

> Persistent roadmap for splitting oversized files, removing hidden coupling, and eliminating recurring bugs.
> Last audited: 2026-12-03

---

## 1. Completed Milestones

- [x] **Unified Focus-Time Contract (`FocusTimeProvider.kt` + `LeaderboardManager.kt`)**
  - Extracted pure, unit-testable `computeTodayFocusSeconds`, `computeVerifiedFocusSeconds`, and `computePeriodDateKeys` into `FocusTimeProvider.kt`.
  - Updated `LeaderboardManager.getRealTimerFocusSecondsForPeriod` and `getLocalOnlyTimerFocusSecondsForDate` to share `FocusTimeProvider` instead of duplicating calendar loops and in-flight math.
  - Added tests: `FocusTimeProviderTest.kt` and `TimerInsightLeaderboardFlowTest.kt` (covers timer -> break -> pause -> mid-session cloud backup/restore -> timer -> pause -> final save across 5 subject switches).
- [x] **Decoupled `TimerService.kt` (1,986 -> 1,881 lines)**
  - Extracted session finalization, leaderboard sync, and backup/cloud-sync coordination into `TimerSessionSyncHelper.kt`.
  - Extracted inactivity/auto-pause notifications into `TimerNotificationHelper.kt`.
- [x] **Split `StatsPanelBuilder.kt` (2,036 -> 1,633 lines)**
  - Extracted fullscreen heatmap & streak freeze dialog into `StatsHeatmapAndStreakHelper.kt`.
- [x] **Split `LeaderboardPanelBuilder.kt` (1,952 -> 1,444 lines)**
  - Extracted student profile & head-to-head comparison dialogs into `LeaderboardDialogsHelper.kt`.
- [x] **Split `PlannerPanelBuilder.kt` (7,382 -> ~3,990 lines)**
  - Extracted class timetable / lecture schedule persistence and dialogs into `PlannerLectureScheduleHelper.kt`.
  - Extracted feedback report and app guide dialogs into `PlannerSupportDialogsHelper.kt`.
  - Extracted goal detail card, merge dialog, archived goal menu, and history delete into `PlannerGoalActionsHelper.kt`.
  - Extracted add/edit study goal and add chapter dialogs into `PlannerGoalFormHelper.kt`.
- [x] **Fixed Today's Focus Card Flashing on Tab Switch (`StatsPanelBuilder.kt`)**
  - Updated `renderOverviewTabContent()` to read `FocusTimeProvider.getTodayFocusSeconds(host)` and live `todayBreak` directly instead of stale cached `snap.todayFocus` / `snap.todayBreak`.

---

## 2. Systemic Stability Risks Found in Audit

Fixing these alongside file splits is what stops bugs from coming back:

### A. `StudyTimerPrefs` SharedPreferences Sprawl (45+ files)
Over 45 files directly call `getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)` (including `DeveloperToolsHelper.kt` 33x, `MainActivity.kt` 30x, `TimerService.kt` 26x, `PlannerPanelBuilder.kt` 22x, `LeaderboardManager.kt` 12x, `BackupManager.kt` 9x).
- **Risk:** Key typos, inconsistent defaults, concurrent `.apply()` overwrites, and no single owner per domain.
- **Fix:** Group keys behind typed repository/store objects (e.g., `TimerPrefsStore`, `PlannerPrefsStore`, `SyncPrefsStore`) instead of raw string keys scattered across UI builders.

### B. Unmanaged `CoroutineScope(...)` Leaks (19 files)
Fire-and-forget `CoroutineScope(Dispatchers.IO)` / `CoroutineScope(Dispatchers.Main)` instances are created inline without lifecycle cancellation in `SettingsPanelBuilder.kt` (13x), `DeveloperToolsHelper.kt` (9x), `PlannerPanelBuilder.kt` (6x), `LeaderboardPanelBuilder.kt` (5x), `MainActivity.kt` (4x), `DayTimelineDialogHelper.kt` (3x), `LeaderboardDialogsHelper.kt` (2x), etc.
- **Risk:** `WindowLeaked` crashes, updates to detached views, and duplicate network requests when a user closes a dialog or switches tabs mid-request.
- **Fix:** Pass `host.lifecycleScope` (or a cancellable scope tied to `Dialog.setOnDismissListener` / `OnAttachStateChangeListener`) instead of creating unowned `CoroutineScope(...)`.

### C. `MainActivity` God-Host Coupling (16 classes)
16 builder/helper classes require `host: MainActivity` (and `GoalHistoryManager.kt` casts `context as? MainActivity`), routing `dp()`, `tintedColor()`, `rippleBackground()`, `showConfirmDialog()`, and navigation through `MainActivity.kt` (4,547 lines, 198 functions).
- **Risk:** Cannot unit-test UI/state helpers independently; changes in `MainActivity` ripple into 16 files.
- **Fix:** Extract `UiThemeUtils` (dp/color/ripple helpers) and `PanelNavigator` / callback interfaces so helpers depend on `Context` + focused interfaces instead of `MainActivity`.

### D. Silent Exception Swallowing (`catch (_: Exception)`)
Critical persistence and sync files swallow exceptions silently without logging:
- `SubjectTagManager.kt` (32x), `CloudSyncManager.kt` (22x), `SubjectDialogHelper.kt` (20x), `StudyAudioManager.kt` (15x), `WallpaperManager.kt` (14x), `PlannerPanelBuilder.kt` (13x), `BackupManager.kt` (12x), `TimelineLogger.kt` (6x).
- **Risk:** Corrupted JSON, failed file writes, or network/auth errors fail invisibly and surface later as missing data or wrong totals.
- **Fix:** Log non-trivial catches via `Log.w(TAG, ...)` / `CrashReporter` and surface user-actionable errors on sync/backup failures.

---

## 3. File Extraction Roadmap (Prioritized)

### Priority 1 — `PlannerPanelBuilder.kt` (Remaining ~3,990 lines)
- [x] Extract `showFeedbackReportDialog` + `showAppGuideDialog` (~648 lines) -> `PlannerSupportDialogsHelper.kt`
- [x] Extract `showAddSessionGoalDialog` + `showEditSessionGoalDialog` + `promptAddSubTopicDialog` + `showDeletePlannerGoalMatrixDialog` (~1,400 lines) -> `PlannerGoalFormHelper.kt` / `PlannerGoalActionsHelper.kt`
- [x] Extract `showGoalDetailFloatingCard` + `showMergeGoalDialog` + `showArchivedGoalActionMenu` (~720 lines) -> `PlannerGoalActionsHelper.kt`
- [ ] Separate planner goal JSON/persistence & weekly matrix rendering from `PlannerPanelBuilder.kt` into `PlannerGoalsRepository.kt` (with unit tests).

### Priority 2 — `SettingsPanelBuilder.kt` (4,543 -> ~2,540 lines)
- [x] Created `SettingsUiKit.kt` for shared section labels, dividers, cards, rows, and chips.
- [x] Extracted Profile tab (~1,031 lines) -> `SettingsProfileTabHelper.kt` (using `host.lifecycleScope` instead of unmanaged `CoroutineScope`).
- [x] Extracted Theme & Appearance tab (~971 lines) -> `SettingsThemeTabHelper.kt`.
- [ ] Remaining smaller tabs (`TIMER`, `PLANNER`, `COMMUNITY`, `CLOUD`, `ANALYTICS`) if needed later.

### Priority 3 — `MainActivity.kt` (4,547 -> ~3,470 lines, 198 functions)
- [x] Extracted portrait/landscape fullscreen, zen mode, auto-fullscreen timer, and system-bar visibility controller -> `MainFullscreenHelper.kt` (~382 lines moved).
- [x] Extracted `updateStatsLiveViews()` -> `MainStatsLiveUpdater.kt` (~300 lines moved).
- [x] Extracted `updateVisualStyles()` -> `MainThemeStylingHelper.kt` (~402 lines moved).
- [x] Extracted shared `dp()`, `dpF()`, `lightenColor()`, `darkenColor()`, `tintedColor()`, `rippleBackground()`, `createSectionLabel()`, `createDivider()` -> `UiStyleUtils.kt` (delegated from `MainActivity.kt`, `SettingsUiKit.kt`, `MainStatsLiveUpdater.kt`, `MainThemeStylingHelper.kt`).

### Priority 4 — `CloudSyncManager.kt` (1,507 -> ~455 lines) & `SubjectDialogHelper.kt` (2,957 -> 2,098 lines)
- [x] Split `CloudSyncManager.kt` into pure-Kotlin merge/conflict resolution (`CloudSyncMergeEngine.kt` + unit tests in `CloudSyncMergeEngineTest.kt`) vs. Supabase HTTP transport (`CloudSyncApiClient.kt`).
- [x] Replaced silent `catch (_: Exception)` blocks in `CloudSyncManager.kt` and `BackupManager.kt` with structured error logging (`Log.w` / `Log.e`).
- [x] Split `SubjectDialogHelper.kt` into subject CRUD/picker vs. subject analytics/pie-chart modals (`SubjectAnalyticsDialogHelper.kt`).

### Priority 5 — Remaining Medium-Large Files
- [x] `StatsPanelBuilder.kt` (1,633 -> 1,212 lines): extracted `renderOverviewTabContent` focus-trend chart & subject breakdown pie chart cards into `StatsChartsHelper.kt`, removed unused `onNavigateToTimeline` parameter, and removed `!!` warning.
- [x] `TimerService.kt` (1,881 -> ~1,774 lines): extracted foreground notification builder + bitmap cache (`updateForegroundNotification`) into `TimerNotificationHelper.kt`, and extracted `handleMidnightRollover` pure math into `MidnightRolloverCalculator.kt` with unit tests in `MidnightRolloverCalculatorTest.kt`.
- [x] `LeaderboardPanelBuilder.kt` (1,444 -> 1,036 lines): extracted `buildLeaderboardSkeleton` and `buildPodiumView` / `buildPodiumPedestal` into `LeaderboardPodiumAndSkeletonHelper.kt`.
- [x] `StudyScorecardExportHelper.kt` (1,671 -> 785 lines): extracted chart, grid, goal-calendar, and PDF page-2 builders into `ScorecardChartsAndPagesBuilder.kt`.
- [x] `CalendarTimeline.kt` (1,377 -> 523 lines): extracted exam countdown section & add/edit/details modals into `ExamCountdownSectionHelper.kt`.
- [x] `AppBlockerSettingsSheet.kt` (1,123 -> 780 lines): extracted permission onboarding dialog & settings intent helper into `AppBlockerPermissionsDialogHelper.kt`.
- [ ] `DeveloperToolsHelper.kt` (5,397 lines) — lowest priority (debug/dev tools only).

---

## 4. Quick Wins / Cleanup Checklist
- [ ] Replace unmanaged `CoroutineScope(...)` calls in UI builders (`SettingsPanelBuilder`, `PlannerPanelBuilder`, `LeaderboardPanelBuilder`) with `lifecycleScope` or view-attached scopes.
- [ ] Fix compiler warnings in `TimerService.kt` (unused `isMicroSession`, `startTs`), `StatsPanelBuilder.kt` (unused `onNavigateToTimeline`, unnecessary `!!`), and `LeaderboardManager.kt` (unused `context` params).
- [ ] Remove/archive stray root scratch files if unused (`control.md`).
