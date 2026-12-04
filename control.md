# StudyTimer — Complete Controls & Navigation Reference

A complete guide to every tab, screen, gesture, button, dialog, widget, and notification control in **StudyTimer**.

---

## 1. Global Navigation & Persistent Controls

### Bottom Navigation Bar (`StudyBottomNavBar`)
Floating pill bar at the bottom of the screen with 4 main tabs:
1. **Focus** — Main study timer, subject/chapter selector, timer mode, and session controls.
2. **Planner** — Daily study goals, habit checklist, drag-to-reorder cards, and Weekly Goal Tracker.
3. **Insights** — Overview analytics, Today's Focus, Subject Pie Chart, Heatmap, Timeline & History, and Exam Countdowns.
4. **Community** — Global Leaderboard (Today / This Week / This Month) and live study presence.

### Universal Top Header (`UniversalHeaderHelper`)
Shown at the top of main screens:
* **Left — Profile & Streak Pill** *(Avatar + Display Name + Streak badge)*: Tap to open **Settings → Student Profile** (`AppSettingsTab.PROFILE`).
* **Center — Tab Title**: Displays `PLANNER`, `INSIGHTS`, or `COMMUNITY` on their respective tabs.
* **Right — Context Action + Settings Gear (`⚙️`)**:
  * **Context Action** *(when applicable)*: Overflow `⋮` menu on Planner, etc.
  * **Settings Gear (`⚙️`)**: Opens the **Settings Hub**.

---

## 2. Focus Tab (`FocusPanelBuilder`)

### Top Session Pills Row
* **Subject Pill** *(colored dot + Subject Name + chevron)*:
  * **Tap (when idle):** Opens **Select Study Subject** (`SubjectDialogHelper.showSubjectPickerDialog`).
  * **Tap (while running):** Prompts *"Active Session Running"* → **"Change Anyway"** saves and ends the current segment, opens the subject picker, and auto-starts the timer once a subject is picked (or defaults to **All Chapters** if Back/outside is tapped).
  * **Long-press a subject card inside the picker:** Opens subject options (edit, rename, delete, targets).
* **Chapters Pill** *(shows active chapter or `Chapters`)*:
  * **Tap (when idle):** Opens **Select Chapter** (`showSubTopicPickerDialog`) to pick a specific chapter, **All Chapters**, add a new chapter (`+ Add`), or delete chapters (`✕`).
  * **Tap (while running):** Prompts *"Active Session Running"* → **"Switch Chapter"** saves and ends the previous chapter's session, opens the chapter list, and auto-starts counting for the newly chosen chapter.
* **Linked Goal Pill** *(shown when studying a Planner goal)*:
  * Displays the linked goal title with a **`✕`** button to unlink the goal from the active session.
* **Timer Mode Pill** *(e.g., `Pomodoro`, `Subject Wise`, `Class Schedule`)*:
  * **Tap (when idle):** Opens `TimerModeBottomSheet` to switch between **Pomodoro / Countdown** (25/5 or custom work/break intervals) and **Class Schedule** (lecture timetable).
  * **Tap (while running):** Locked during active study to prevent mode corruption.
* **Class Schedule Pill / Action** *(in `LECTURE` mode)*: Opens `showLectureScheduleManagerDialog()` to manage scheduled classes.

### Center Timer Display & Gestures
* **Portrait Mode:**
  * **Single Tap** on the timer ring/clock area: Toggles **Portrait Fullscreen / Zen Mode** (hides top pills, header, and bottom nav).
  * **Double Tap** on the timer ring/clock area: **Pause** (if studying/on break) or **Resume** (if paused).
* **Landscape Mode (Desk Clock):**
  * Rotating the phone to landscape automatically switches to an immersive full-screen desk clock with a daily quote and Today's Focus dock.
  * **Single Tap** on the center clock area: Toggles visibility of the bottom 3-button control bar.
  * **Double Tap** on the center clock area: **Pause** or **Resume**.

### Primary Action Buttons
* **Start / Resume (`mainBtn`)**:
  * In **IDLE**: Starts the study session (`TimerService.ACTION_TOGGLE`).
  * In **PAUSED**: Resumes studying.
  * In **STUDYING** *(Pomodoro/Countdown)*: Opens **Break Duration Dialog** (`showBreakDurationDialog`) unless Freedom Mode is enabled.
* **Pause (`pauseBtn`)**: Pauses an active `STUDYING` or `BREAK` session (can be hidden via *Settings → Timer & Focus*).
* **Finish (`stopBtn` — `HoldRingButton`)**:
  * **Press & Hold (~500ms+)** until the ring fills: Ends and saves the current session (`handleStopSession()`).
  * **Quick tap (<500ms):** Shows *"Hold to finish session"* toast and shakes gently to prevent accidental session stops.

### Other Focus Controls & Hands-Free Modes
* **Flip-to-Focus (`FlipToFocusManager`):** When enabled in *Settings → Timer & Focus*, placing the phone face-down on a desk starts studying, and picking it up pauses.
* **Ambient Study Sounds (`AmbientSoundBottomSheet`):** Choose rain, fireplace, ocean waves, or soft bells; pauses/resumes automatically with the timer.
* **App Blocker (`AppBlockerManager`):**
  * **Standard Mode** *(Overlay + Usage Access)*: Blocks only selected distracting apps while the study timer runs.
  * **Focus Lock Mode** *(Overlay only)*: Locks screen to StudyTimer if you leave the app during an active session.

---

## 3. Planner Tab (`PlannerPanelBuilder`)

### Header & Top Controls
* **Header Overflow (`⋮`)**: Opens Planner quick options (e.g., Planner settings, history/help).
* **Weekly Goal Tracker Card / Button**: Opens `showPlannerMatrixDialog()` — a multi-day matrix (`14 Days` / `30 Days` / `All Time`) with **Fullscreen** toggle, horizontal date scrolling, vertical goal scrolling, and tap-any-cell detail view.
* **Filter Tabs**: `All` | `Remaining` | `Done` (with counts).
* **Sort Chip**: Switch between `DEFAULT` (manual drag order) and `TIME_ASC` (shortest target first).
* **Floating Action Button (`+`)**: Opens `showAddSessionGoalDialog()` to create a new study goal with title, optional note, target minutes, scheduled days of the week, and linked Subject/Chapter.

### Goal Card Controls (Per Row)
* **Left — Checkbox (`44dp × 44dp`)**: Tap to mark a goal done/undone with completion animation.
* **Middle — Goal Card Body**:
  * **Tap or Long-Press:** Opens **Goal Action Menu** (`showGoalActionMenu`: Edit, Toggle Complete, Delete, View History).
* **Right — Progress Chip & Quick Start (`▶`)**:
  * **Play Button (`▶`)**: Immediately starts a Focus timer session linked to that goal (and its subject/chapter).
* **Far Right — Drag Handle (`⠿`, dedicated drag-only zone)**:
  * **Touch & Drag Vertically:** Smoothly slides the card across any number of goals in the list (with haptic ticks, auto-scroll near the top/bottom edges of the screen, and zero menu popups). Releasing saves the new manual order.
* **Other Days Section**: Collapsible *"Scheduled for Other Days"* drawer below today's goals.

---

## 4. Insights Tab (`StatsPanelBuilder` & `CalendarTimeline`)

Top segmented switcher toggles between **Overview** and **Timeline & History**:

### Sub-Tab A: Overview (`AppStatsTab.OVERVIEW`)
* **Today's Focus Hero Card**:
  * Live Today's Focus total (`Xh Ym`), daily target progress ring, remaining/over-goal badge, and today's break total.
  * **Streak Chip (`🔥 Xd streak`)**: Tap to open **Streak Freeze** (`showStreakFreezeDialog`, up to 2 freezes/month).
* **Subject Breakdown Pie Chart (`SubjectPieChartView`)**:
  * Switch periods (**Today** / **This Week** / **This Month**).
  * Tap chart/card to open **Pie Chart Details Modal** (`showPieChartDetailsModal`) with per-subject & per-chapter breakdown.
* **Weekly / Daily Bar Graphs & Trend Cards**: Tap day or month rows for detailed breakdowns (`showDayDialog`, `showMonthDialog`).
* **Study Heatmap (`HeatmapView`)**: Full-year daily consistency grid; tap to view full heatmap (`AppPanel.HEATMAP`).
* **Share / Export Scorecard (`StudyScorecardExportHelper`)**: Generate and share a visual daily/weekly study summary card.

### Sub-Tab B: Timeline & History (`AppStatsTab.TIMELINE`)
* **Exam Countdowns (`CalendarTimeline`)**:
  * **Add Exam** button / empty-state card: Add or edit exam dates (`showAddEditExamModal`) for a live countdown banner.
  * Tap an exam card to see months/days/hours/minutes remaining and linked subject preparation progress.
* **Monthly Study History Calendar**:
  * **Left/Right Month Arrows (`<` / `>`)**: Browse previous/next months.
  * **Tap Any Day Cell**: Opens `DayTimelineDialogHelper` showing that day's timeline blocks, manual session entry, and edit/delete controls.

---

## 5. Community Tab (`LeaderboardPanelBuilder`)

* **Period Switcher**: **Today** | **This Week** | **This Month**.
* **Live Study Presence**: Shows who is currently studying and their active subject.
* **Leaderboard Rows**: Tap any student row to open their profile & head-to-head comparison dialog (`showStudentProfileDialog`).
* **Sign-In CTA (Guest mode)**: Prompts guest users to sign in with Google to appear on the leaderboard and sync verified study hours.

---

## 6. Settings Hub & Sub-Tabs (`SettingsPanelBuilder`)

Opened via the **Settings Gear (`⚙️`)** in the top-right header. Every sub-tab has an **All Settings** button (`minHeight = 44dp`) in the top-right to return to the Hub.

1. **Student Profile (`AppSettingsTab.PROFILE`)** *(also opened from top-left Profile Pill)*:
   * Edit display name, target exam, avatar crop/upload, and Google account sign-in/sign-out (`LoginActivity` / `AccountDialogHelper`).
2. **Timer & Focus (`AppSettingsTab.TIMER`)**:
   * **App Blocker Setup (`AppBlockerSettingsSheet`)**: Master toggle, Display Over Other Apps (Focus Lock), Usage Access (optional, unlocks All/Blocked/Allowed app search & toggles).
   * **Flip-to-Focus** toggle, **Show Pause Button** toggle, **Subject Tagging** toggle, **Timer Chimes & Ambient Sounds**, and Pomodoro/Break defaults.
3. **Goals & Reminders (`AppSettingsTab.PLANNER`)**:
   * Daily study goal target, goal reminder notifications (`GoalReminderScheduler`), and lecture schedule reminders (`LectureScheduleScheduler`).
4. **Insights & Stats (`AppSettingsTab.ANALYTICS`)**:
   * Toggle Subject Pie Chart visibility, Study Heatmap visibility, and chart display preferences.
5. **Leaderboard (`AppSettingsTab.COMMUNITY`)**:
   * Opt in/out of live study presence and leaderboard visibility.
6. **Theme & Appearance (`AppSettingsTab.THEME`)**:
   * Light / OLED Dark / Follow System Theme, Glass vs. Flat UI style, Primary & Secondary accent colors, Dynamic Color (Android 12+), Font Style (`FontStyleManager`), and **Wallpaper Gallery** (`WallpaperGalleryDialog`: static or animated Aurora/Cosmic/Rain/Amber live wallpapers & custom video).
7. **Cloud, Sync & Backups (`AppSettingsTab.CLOUD`)**:
   * Manual **Sync Now**, last sync status, local JSON backup/restore (`BackupManager`), and conflict resolution.
8. **App Guide (`AppGuideHelper.show`)**:
   * Filterable feature discovery catalog (`All`, `Focus`, `Habits`, `Progress`, `Style & Backup`) with 1-tap deep links.
9. **Developer Tools (`AppSettingsTab.DEVELOPER`)** *(gated behind admin passkey)*:
   * Seed mock streaks/sessions, test midnight rollover, simulate cloud conflicts, **Guide Nudges Testing** (reset flags & trigger all 17 nudges), and database inspection/wipe tools.

---

## 7. Home Screen Widgets & Ongoing Notification

### Home Screen Widgets
* **Study Timer Widget (`StudyWidgetProvider`)**: Shows current timer state, subject, and quick **Start Focus / Pause / Resume / Finish** buttons; tap header/root to open the app.
* **Tasks Widget (`TasksWidgetProvider`)**: Displays today's Planner goals with quick completion checkmarks.
* **Matrix Goal Widget (`MatrixGoalWidgetProvider`)**: Shows today's focus progress against your daily target.

### Ongoing Timer Notification (`TimerService`)
* **Primary Action**: **Switch to Break** (when studying) / **Resume Focus** (when on break) / **Resume** (when paused).
* **Secondary Action**: **End Session** (`ACTION_STOP`).
* **3.5-Hour Inactivity Check-in Notification**: Prompts **"I'm still studying"** (`ACTION_CONFIRM_ACTIVITY`) after 3.5h continuous focus; auto-pauses after 5 minutes if unconfirmed.
