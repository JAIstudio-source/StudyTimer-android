package com.madeby.JAI

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Smoke UI test verifying that Espresso launches [MainActivity] on a real device,
 * renders the primary Focus screen, and navigates across all panels without crashing.
 */
@RunWith(AndroidJUnit4::class)
class StudyTimerUiSmokeTest {

    @Before
    fun prepareCleanUiState() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("has_completed_onboarding_v2", true)
            .putBoolean("onboarding_completed", true)
            .putBoolean("has_seen_onboarding", true)
            .putInt("battery_opt_opens", 0)
            .putString("timerState", "IDLE")
            .commit()
    }

    @Test
    fun mainActivity_launchesAndNavigatesAllPanelsCleanly() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.navigateToPanel(AppPanel.FOCUS)
            }
            onView(androidx.test.espresso.matcher.ViewMatchers.isRoot()).check(matches(isDisplayed()))

            scenario.onActivity { activity ->
                activity.navigateToPanel(AppPanel.PLANNER)
                activity.navigateToPanel(AppPanel.STATS)
                activity.navigateToPanel(AppPanel.COMMUNITY)
                activity.navigateToPanel(AppPanel.SETTINGS)
                activity.navigateToPanel(AppPanel.FOCUS)
            }
            onView(androidx.test.espresso.matcher.ViewMatchers.isRoot()).check(matches(isDisplayed()))
        }
    }
}
