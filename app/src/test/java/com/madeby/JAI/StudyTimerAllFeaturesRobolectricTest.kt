package com.madeby.JAI

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Comprehensive Robolectric UI & feature coverage suite exercising every major and minor
 * feature in StudyTimer on the JVM without an emulator or physical device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudyTimerAllFeaturesRobolectricTest {

    private lateinit var ctx: Context

    @Before
    fun setupCleanState() {
        ctx = ApplicationProvider.getApplicationContext()
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("has_completed_onboarding_v2", true)
            .putBoolean("onboarding_completed", true)
            .putBoolean("has_seen_onboarding", true)
            .putBoolean("notif_perm_do_not_ask_again", true)
            .putInt("battery_opt_opens", 0)
            .putString("timerState", "IDLE")
            .putString("timer_mode", "STOPWATCH")
            .putString("timerMode", "STOPWATCH")
            .putLong("${todayStr}_focus_total", 3600L)
            .putLong("${todayStr}_break_total", 300L)
            .putLong("daily_goal_secs", 7200L)
            .putLong("study_interval_minutes", 25L)
            .putLong("break_interval_minutes", 5L)
            .putBoolean("pomodoro_freedom_mode", false)
            .commit()

        // Seed 1 goal and 1 exam so Planner & Timeline render populated cards
        val goalsArr = JSONArray().put(
            JSONObject()
                .put("id", "goal_1")
                .put("title", "Finish Calculus Ch.3")
                .put("targetSecs", 3600L)
                .put("completed", false)
                .put("date", todayStr)
        )
        ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .edit()
            .putString("session_goals_json", goalsArr.toString())
            .commit()

        val examsArr = JSONArray().put(
            JSONObject()
                .put("id", "exam_1")
                .put("name", "Midterm Exam")
                .put("targetDateMillis", System.currentTimeMillis() + 7L * 86_400_000L)
                .put("colorHex", "#6366F1")
        )
        ctx.getSharedPreferences("studytimer_exam_countdowns", Context.MODE_PRIVATE)
            .edit()
            .putString("exams_list_json", examsArr.toString())
            .commit()
    }

    @Test
    fun focusSheets_timerModeAmbientSoundChimeAndBreakDialogs_openCleanly() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        TimerModeBottomSheet.show(activity) {}
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(ShadowDialog.getShownDialogs().isNotEmpty())
        ShadowDialog.getLatestDialog()?.dismiss()

        AmbientSoundBottomSheet.show(activity) {}
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(ShadowDialog.getLatestDialog() != null)
        ShadowDialog.getLatestDialog()?.dismiss()

        ChimePickerBottomSheet.show(activity) {}
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(ShadowDialog.getLatestDialog() != null)
        ShadowDialog.getLatestDialog()?.dismiss()

        activity.showBreakDurationDialog()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(ShadowDialog.getLatestDialog() != null)
        ShadowDialog.getLatestDialog()?.dismiss()

        controller.pause().stop().destroy()
    }

    @Test
    fun zenModeAndThemeVisualStyles_darkLightAndBubble_renderCleanly() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        activity.isZenModeActive = true
        activity.updateVisualStyles()
        activity.isZenModeActive = false
        activity.updateVisualStyles()

        val prefs = ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        for (bgMode in listOf("OLED", "LIGHT")) {
            prefs.edit().putString("activeBgMode", bgMode).commit()
            activity.themeCoordinator.activeBgMode = bgMode
            activity.updateVisualStyles()
            activity.navigateToPanel(AppPanel.FOCUS)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertTrue(activity.panelContainer.childCount > 0)
        }

        controller.pause().stop().destroy()
    }

    @Test
    fun subjectDialogsAndPieChartDetailsModal_openAcrossAllPeriods() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val subjectHelper = SubjectDialogHelper(activity)

        subjectHelper.showSubjectPickerDialog(allowActiveSwitch = true)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowDialog.getLatestDialog()?.dismiss()

        subjectHelper.showManageSubjectsDialog()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowDialog.getLatestDialog()?.dismiss()

        subjectHelper.showAddCustomSubjectDialog()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowDialog.getLatestDialog()?.dismiss()

        for (period in SubjectTagManager.SubjectStatsPeriod.values()) {
            subjectHelper.showPieChartDetailsModal(initialPeriod = period)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertTrue(ShadowDialog.getLatestDialog() != null)
            ShadowDialog.getLatestDialog()?.dismiss()
        }

        controller.pause().stop().destroy()
    }

    @Test
    fun plannerStatsHeatmapTimelineAndExportDialogs_renderWithPopulatedData() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        // Planner + live updater
        activity.navigateToPanel(AppPanel.PLANNER)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        activity.updateStatsLiveViews()
        assertTrue(activity.panelContainer.childCount > 0)

        // Insights Overview across 7D / 30D / ALL + live updater
        val prefs = ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        for (daysFilter in listOf(7, 30, -1)) {
            activity.selectedDaysFilter = daysFilter
            prefs.edit().putInt("selected_days_filter", daysFilter).commit()
            activity.currentStatsTab = AppStatsTab.OVERVIEW
            activity.navigateToPanel(AppPanel.STATS)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            activity.updateStatsLiveViews()
            assertTrue(activity.panelContainer.childCount > 0)
        }

        // Timeline + Exam Countdowns
        activity.currentStatsTab = AppStatsTab.TIMELINE
        activity.navigateToPanel(AppPanel.STATS)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(activity.panelContainer.childCount > 0)

        // Heatmap Fullscreen
        activity.navigateToPanel(AppPanel.HEATMAP)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(AppPanel.HEATMAP, activity.currentPanel)
        assertTrue(activity.panelContainer.childCount > 0)

        // Streak Freeze & Scorecard Export Dialogs
        val statsBuilder = StatsPanelBuilder(activity)
        statsBuilder.showStreakFreezeDialog()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowDialog.getLatestDialog()?.dismiss()

        val snap = activity.computeStatsSnapshot()
        StudyScorecardExportHelper(activity).showExportDialog(snap)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertTrue(ShadowDialog.getLatestDialog() != null)
        ShadowDialog.getLatestDialog()?.dismiss()

        controller.pause().stop().destroy()
    }

    @Test
    fun settingsAppBlockerAppGuideBatteryAndCommunity_openCleanly() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        // App Blocker Sheet
        AppBlockerSettingsSheet.show(activity)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowDialog.getLatestDialog()?.dismiss()

        // App Guide & Battery Optimization Dialogs
        activity.showAppGuideDialog()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowDialog.getLatestDialog()?.dismiss()

        activity.showBatteryOptimizationDialog()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        ShadowDialog.getLatestDialog()?.dismiss()

        // Community / Leaderboard (opted out and opted in)
        val prefs = ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        for (optIn in listOf(false, true)) {
            prefs.edit().putBoolean("leaderboard_participating", optIn).commit()
            activity.navigateToPanel(AppPanel.COMMUNITY)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertEquals(AppPanel.COMMUNITY, activity.currentPanel)
            assertTrue(activity.panelContainer.childCount > 0)
        }

        // All Settings Tabs
        for (tab in AppSettingsTab.values()) {
            activity.currentSettingsTab = tab
            activity.navigateToPanel(AppPanel.SETTINGS)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertTrue(activity.panelContainer.childCount > 0)
        }

        controller.pause().stop().destroy()
    }
}
