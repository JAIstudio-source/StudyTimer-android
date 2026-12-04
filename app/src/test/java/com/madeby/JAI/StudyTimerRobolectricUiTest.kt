package com.madeby.JAI

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.switchmaterial.SwitchMaterial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * Fast JVM UI test suite powered by Robolectric — runs without an emulator or phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudyTimerRobolectricUiTest {

    private lateinit var ctx: Context

    @Before
    fun setupCleanPrefs() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("has_completed_onboarding_v2", true)
            .putBoolean("onboarding_completed", true)
            .putBoolean("has_seen_onboarding", true)
            .putBoolean("notif_perm_do_not_ask_again", true)
            .putInt("battery_opt_opens", 0)
            .putLong("last_run_version_code", BuildConfig.VERSION_CODE.toLong())
            .putString("activeBgMode", "OLED")
            .putString("timerState", "IDLE")
            .putString("timer_mode", "COUNTDOWN")
            .putString("timerMode", "COUNTDOWN")
            .putLong("study_interval_minutes", 120L)
            .putLong("focus_countdown_secs", 120L * 60L)
            .putLong("focus_remaining_secs", 120L * 60L)
            .putBoolean("pomodoro_freedom_mode", false)
            .commit()
    }

    @Test
    fun pomodoroFreedomMode_allowsExceeding2HoursImmediatelyWithoutBackNavigation() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        activity.timerMode = "COUNTDOWN"
        activity.currentSettingsTab = AppSettingsTab.TIMER
        activity.navigateToPanel(AppPanel.SETTINGS)
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        val root = activity.panelContainer
        val freedomSwitch = findViewByContentDesc(root, "Extended Study Freedom Mode") as? SwitchMaterial
        assertNotNull("Extended Study Freedom Mode switch should be rendered", freedomSwitch)

        // Toggle Freedom mode ON without pressing Back
        freedomSwitch!!.performClick()
        ShadowLooper.shadowMainLooper().idle()

        // Find the refreshed '+' stepper button and dispatch ACTION_DOWN + ACTION_UP
        val increaseBtn = findViewByContentDesc(activity.panelContainer, "Study Duration increase")
        assertNotNull(
            "Study Duration increase button should be rendered (panel=${activity.currentPanel}, tab=${activity.currentSettingsTab}, mode=${activity.timerMode}, children=${activity.panelContainer.childCount})",
            increaseBtn
        )

        val now = SystemClock.uptimeMillis()
        increaseBtn!!.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 5f, 5f, 0))
        increaseBtn.dispatchTouchEvent(MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, 5f, 5f, 0))
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        val prefs = ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        assertTrue(prefs.getBoolean("pomodoro_freedom_mode", false))
        assertEquals(125L, prefs.getLong("study_interval_minutes", 0L))

        val label2h5m = findTextViewWithText(activity.panelContainer, "2h 5m")
        assertNotNull("UI should immediately display 2h 5m without Back navigation", label2h5m)

        controller.pause().stop().destroy()
    }

    @Test
    fun settingsPanel_cyclesAllTabsWithoutCrash() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        for (tab in AppSettingsTab.values()) {
            activity.currentSettingsTab = tab
            activity.navigateToPanel(AppPanel.SETTINGS)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertTrue("Settings panel should render children for $tab", activity.panelContainer.childCount > 0)
        }

        controller.pause().stop().destroy()
    }

    @Test
    fun allPrimaryPanels_renderCleanlyWithoutCrash() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()

        for (panel in listOf(AppPanel.FOCUS, AppPanel.PLANNER, AppPanel.STATS, AppPanel.COMMUNITY, AppPanel.SETTINGS)) {
            activity.navigateToPanel(panel)
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
            assertEquals(panel, activity.currentPanel)
            assertTrue("Panel $panel should render views", activity.panelContainer.childCount > 0)
        }

        controller.pause().stop().destroy()
    }

    private fun findViewByContentDesc(root: View, desc: String): View? {
        if (root.contentDescription?.toString() == desc) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findViewByContentDesc(root.getChildAt(i), desc)
                if (found != null) return found
            }
        }
        return null
    }

    private fun findTextViewWithText(root: View, target: String): TextView? {
        if (root is TextView && root.text?.toString() == target) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findTextViewWithText(root.getChildAt(i), target)
                if (found != null) return found
            }
        }
        return null
    }
}
