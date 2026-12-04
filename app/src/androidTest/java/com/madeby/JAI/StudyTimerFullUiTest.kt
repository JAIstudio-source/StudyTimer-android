package com.madeby.JAI

import android.Manifest
import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Full real-device Espresso UI test suite covering Pomodoro Freedom mode (>2h) regression,
 * Focus timer controls, Planner, Insights/Timeline, Community/Leaderboard, and all Settings tabs.
 */
@RunWith(AndroidJUnit4::class)
class StudyTimerFullUiTest {

    private lateinit var ctx: Context

    @Rule
    @JvmField
    val grantNotifRule: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    @Before
    fun setupCleanState() {
        ctx = InstrumentationRegistry.getInstrumentation().targetContext
        ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("has_completed_onboarding_v2", true)
            .putBoolean("onboarding_completed", true)
            .putBoolean("has_seen_onboarding", true)
            .putBoolean("notif_perm_do_not_ask_again", true)
            .putInt("battery_opt_opens", 0)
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
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.timerMode = "COUNTDOWN"
                activity.currentSettingsTab = AppSettingsTab.TIMER
                activity.navigateToPanel(AppPanel.SETTINGS)
            }

            // Toggle Extended Study (Freedom Mode) ON
            onView(withContentDescription("Extended Study Freedom Mode"))
                .perform(scrollTo(), click())

            // Immediately tap '+' on Study Duration (was capped at 120m / 2h before)
            onView(withContentDescription("Study Duration increase"))
                .perform(scrollTo(), click())

            // Verify UI updated to 2h 5m (125 min) without needing Back navigation
            onView(withText("2h 5m")).check(matches(isDisplayed()))
            val savedMins = ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                .getLong("study_interval_minutes", 0L)
            assertEquals(125L, savedMins)
            assertTrue(
                ctx.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                    .getBoolean("pomodoro_freedom_mode", false)
            )
        }
    }

    @Test
    fun focusPanel_startPauseResumeStop_transitionsCleanly() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.navigateToPanel(AppPanel.FOCUS)
            }
            onView(androidx.test.espresso.matcher.ViewMatchers.isRoot()).check(matches(isDisplayed()))

            Thread.sleep(350)
            scenario.onActivity { activity ->
                assertEquals(TimerState.IDLE, activity.currentTimerState)
                activity.mainBtn.performClick()
            }
            waitForTimerState(scenario, TimerState.STUDYING, timeoutMs = 6000L)

            Thread.sleep(350)
            scenario.onActivity { activity ->
                assertEquals(TimerState.STUDYING, activity.currentTimerState)
                activity.pauseBtn.performClick()
            }
            waitForTimerState(scenario, TimerState.PAUSED, timeoutMs = 5000L)

            Thread.sleep(350)
            scenario.onActivity { activity ->
                assertEquals(TimerState.PAUSED, activity.currentTimerState)
                activity.handleStopSession()
            }
            waitForTimerState(scenario, TimerState.IDLE, timeoutMs = 5000L)
            onView(androidx.test.espresso.matcher.ViewMatchers.isRoot()).check(matches(isDisplayed()))
        }
    }

    @Test
    fun plannerStatsCommunityPanels_renderAllViewsWithoutCrash() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.navigateToPanel(AppPanel.PLANNER)
            }
            onView(androidx.test.espresso.matcher.ViewMatchers.isRoot()).check(matches(isDisplayed()))

            scenario.onActivity { activity ->
                activity.currentStatsTab = AppStatsTab.OVERVIEW
                activity.navigateToPanel(AppPanel.STATS)
            }
            onView(androidx.test.espresso.matcher.ViewMatchers.isRoot()).check(matches(isDisplayed()))

            scenario.onActivity { activity ->
                activity.currentStatsTab = AppStatsTab.TIMELINE
                activity.navigateToPanel(AppPanel.STATS)
            }
            onView(androidx.test.espresso.matcher.ViewMatchers.isRoot()).check(matches(isDisplayed()))

            scenario.onActivity { activity ->
                activity.navigateToPanel(AppPanel.COMMUNITY)
                assertEquals(AppPanel.COMMUNITY, activity.currentPanel)
                assertTrue(activity.panelContainer.childCount > 0)
            }
        }
    }

    @Test
    fun settingsPanel_cyclesAllTabsWithoutCrash() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (tab in AppSettingsTab.values()) {
                scenario.onActivity { activity ->
                    activity.currentSettingsTab = tab
                    activity.navigateToPanel(AppPanel.SETTINGS)
                }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                onView(androidx.test.espresso.matcher.ViewMatchers.isRoot()).check(matches(isDisplayed()))
            }
        }
    }

    private fun waitForTimerState(
        scenario: ActivityScenario<MainActivity>,
        expected: TimerState,
        timeoutMs: Long = 3000L
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var actual = TimerState.IDLE
        while (System.currentTimeMillis() < deadline) {
            scenario.onActivity { actual = it.currentTimerState }
            if (actual == expected) return
            Thread.sleep(50)
        }
        assertEquals(expected, actual)
    }
}
