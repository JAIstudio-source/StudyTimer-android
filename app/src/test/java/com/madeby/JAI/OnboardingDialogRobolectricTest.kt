package com.madeby.JAI

import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OnboardingDialogRobolectricTest {

    private fun launchFreshActivity(): MainActivity {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putBoolean("has_completed_onboarding_v2", false)
            .commit()
        context.getSharedPreferences("studytimer_auth_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()

        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        return activity
    }

    private fun findByContentDescription(root: View, desc: String): View? {
        if (desc == root.contentDescription?.toString()) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findByContentDescription(root.getChildAt(i), desc)
                if (found != null) return found
            }
        }
        return null
    }

    private fun findButtonByText(root: View, text: String): Button? {
        if (root is Button && root.text?.toString() == text) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findButtonByText(root.getChildAt(i), text)
                if (found != null) return found
            }
        }
        return null
    }

    private fun findClickableWithText(root: View, substring: String): View? {
        if (root is TextView && root.text?.toString()?.contains(substring, ignoreCase = true) == true) {
            var cur: View? = root
            while (cur != null) {
                if (cur.isClickable) return cur
                cur = cur.parent as? View
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findClickableWithText(root.getChildAt(i), substring)
                if (found != null) return found
            }
        }
        return null
    }

    @Test
    fun step1_hidesBackButton_andSkipJumpsToLoginScreenWithoutLoop() {
        val activity = launchFreshActivity()
        val dialog = ShadowDialog.getLatestDialog()
        assertNotNull("Expected onboarding dialog to be shown", dialog)
        assertTrue(dialog!!.isShowing)

        val root = dialog.window!!.decorView
        val backBtn = findByContentDescription(root, "Onboarding back")
        val skipBtn = findByContentDescription(root, "Skip onboarding")

        assertNotNull("Back button should exist in layout", backBtn)
        assertEquals("Back button must be hidden on step 1", View.GONE, backBtn!!.visibility)
        assertNotNull("Skip button should exist in top bar", skipBtn)
        assertEquals("Skip button must be visible on step 1", View.VISIBLE, skipBtn!!.visibility)

        // Tapping Skip jumps directly to Step 4 (Login screen)
        skipBtn.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertTrue("Dialog should remain open on Step 4 Login screen", dialog.isShowing)
        assertEquals("Skip button should be hidden on Step 4", View.GONE, skipBtn.visibility)
        assertEquals("Back button should be visible on Step 4", View.VISIBLE, backBtn.visibility)
        assertNotNull("Google sign-in button should appear", findByContentDescription(root, "Onboarding Google sign in"))
        assertNotNull("Guest button should appear", findByContentDescription(root, "Onboarding continue as guest"))

        // Back from skipped Step 4 returns to Step 1 (where user skipped from)
        backBtn.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals("Back button must be hidden again on Step 1", View.GONE, backBtn.visibility)
        assertEquals("Skip button must be visible again on Step 1", View.VISIBLE, skipBtn.visibility)
    }

    @Test
    fun stepNavigation_backButtonAndSystemBackStepBackwardCleanly() {
        launchFreshActivity()
        val dialog = ShadowDialog.getLatestDialog()!!
        val root = dialog.window!!.decorView

        // Step 1 -> Step 2
        findButtonByText(root, "Continue →")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        val backBtn = findByContentDescription(root, "Onboarding back")!!
        assertEquals(View.VISIBLE, backBtn.visibility)
        backBtn.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertEquals(View.GONE, backBtn.visibility)

        // Step 1 -> Step 2 -> Step 3 -> Step 4
        findButtonByText(root, "Continue →")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        findButtonByText(root, "Continue →")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        findButtonByText(root, "Continue →")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertNotNull("Step 4 should show Google Sign-In", findByContentDescription(root, "Onboarding Google sign in"))

        // System Back key on Step 4 steps back to Step 3
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertTrue("Dialog should remain open on Step 3 after Back key", dialog.isShowing)
        assertNotNull("Step 3 should show Continue →", findButtonByText(root, "Continue →"))
    }

    @Test
    fun finishAsGuestWithPomodoroMode_appliesNameAndInitializesCountdown() {
        val activity = launchFreshActivity()
        val dialog = ShadowDialog.getLatestDialog()!!
        val root = dialog.window!!.decorView

        val nameInput = root.findViewWithTag<EditText>("name_input")
        assertNotNull(nameInput)
        nameInput.setText("Aarav")

        // Step 1 -> Step 2 -> Step 3 -> Step 4
        findButtonByText(root, "Continue →")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        findButtonByText(root, "Continue →")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        val pomodoroOption = findClickableWithText(root, "Pomodoro")
        assertNotNull("Expected Pomodoro option on Step 3", pomodoroOption)
        pomodoroOption!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        findButtonByText(root, "Continue →")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        val guestBtn = findByContentDescription(root, "Onboarding continue as guest")
        assertNotNull("Expected Guest button on Step 4", guestBtn)
        guestBtn!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        assertFalse(dialog.isShowing)
        val prefs = activity.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        assertTrue(prefs.getBoolean("has_completed_onboarding_v2", false))
        assertTrue(AuthManager.isGuest(activity))
        assertEquals("Aarav", prefs.getString("custom_display_name", null))
        assertEquals("COUNTDOWN", prefs.getString("timer_mode", null))
        assertTrue("focusCountdownSecs should be initialized > 0", activity.focusCountdownSecs > 0L)
        assertEquals(activity.focusCountdownSecs, activity.focusRemainingSecs)
        assertEquals(activity.focusCountdownSecs, prefs.getLong("focus_countdown_secs", 0L))
        assertEquals(activity.focusRemainingSecs, prefs.getLong("focus_remaining_secs", 0L))
    }

    @Test
    fun googleSignInFromOnboarding_keepsGoalAndTimerConfig_andSkipsName() {
        val activity = launchFreshActivity()
        val dialog = ShadowDialog.getLatestDialog()!!
        val root = dialog.window!!.decorView

        val nameInput = root.findViewWithTag<EditText>("name_input")
        nameInput.setText("ShouldBeSkipped")

        // Step 1 -> Step 2 -> Step 3
        findButtonByText(root, "Continue →")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        findButtonByText(root, "Continue →")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        findButtonByText(root, "8h")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        findClickableWithText(root, "Pomodoro")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        // Step 3 -> Step 4
        findButtonByText(root, "Continue →")!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        val googleBtn = findByContentDescription(root, "Onboarding Google sign in")
        assertNotNull(googleBtn)
        googleBtn!!.performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()

        val prefs = activity.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        assertNotEquals("ShouldBeSkipped", prefs.getString("custom_display_name", null))
        assertEquals("COUNTDOWN", prefs.getString("timer_mode", null))

        val launchedIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertNotNull("Expected LoginActivity to be launched", launchedIntent)
        assertEquals(LoginActivity::class.java.name, launchedIntent.component?.className)
        assertTrue(launchedIntent.getBooleanExtra("from_onboarding", false))
        assertTrue(launchedIntent.getBooleanExtra("auto_google", false))
        assertTrue(launchedIntent.getBooleanExtra("onboarding_keep_config", false))
        assertEquals(8, launchedIntent.getIntExtra("onboarding_daily_hours", 0))
        assertEquals("COUNTDOWN", launchedIntent.getStringExtra("onboarding_timer_mode"))
    }
}
