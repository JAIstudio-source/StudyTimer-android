package com.madeby.JAI

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PyqSessionStoreTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun recordNextQuestionAndFinalize_savesAllLapsAndAnalytics() {
        PyqTimerCoordinator.ensureSessionInitialized(context, 0L)
        assertEquals(1, PyqTimerCoordinator.getCurrentQuestionNumber(context))
        assertEquals(42L, PyqTimerCoordinator.getCurrentQuestionElapsedSecs(context, 42L))

        val q2 = PyqTimerCoordinator.recordNextQuestion(context, 42L)
        assertEquals(2, q2)
        assertEquals(0L, PyqTimerCoordinator.getCurrentQuestionElapsedSecs(context, 42L))

        val q3 = PyqTimerCoordinator.recordNextQuestion(context, 102L)
        assertEquals(3, q3)

        // Trailing question has 18s (>= 3s), so it should be included as Q3
        val saved = PyqTimerCoordinator.finalizeSession(
            context = context,
            totalStudySecs = 120L,
            subjectId = "phy",
            subjectName = "Physics",
            subjectColorHex = "#3B82F6"
        )
        assertNotNull(saved)
        assertEquals(3, saved!!.questionCount)
        assertEquals(listOf(42L, 60L, 18L), saved.laps.map { it.durationSecs })
        assertEquals(40L, saved.avgSecsPerQuestion)
        assertEquals(18L, saved.fastestLap?.durationSecs)
        assertEquals(60L, saved.slowestLap?.durationSecs)

        val loaded = PyqSessionStore.loadSessions(context)
        assertEquals(1, loaded.size)
        assertEquals(saved.id, loaded.first().id)

        val overview = PyqSessionStore.computeOverviewStats(loaded)
        assertEquals(1, overview.sessionCount)
        assertEquals(3, overview.totalQuestions)
        assertEquals(40L, overview.overallAvgSecs)
    }

    @Test
    fun finalizeSession_discardsShortTrailingLapWhenPreviousLapsExist() {
        PyqTimerCoordinator.ensureSessionInitialized(context, 0L)
        PyqTimerCoordinator.recordNextQuestion(context, 50L)

        // Only 2s elapsed on Q2 (< 3s threshold), should not create a 2s trailing Q2
        val saved = PyqTimerCoordinator.finalizeSession(
            context = context,
            totalStudySecs = 52L,
            subjectId = "math",
            subjectName = "Math",
            subjectColorHex = "#10B981"
        )
        assertNotNull(saved)
        assertEquals(1, saved!!.questionCount)
        assertEquals(50L, saved.laps.first().durationSecs)
    }

    @Test
    fun finalizeSession_zeroSecondsReturnsNull() {
        PyqTimerCoordinator.ensureSessionInitialized(context, 0L)
        val saved = PyqTimerCoordinator.finalizeSession(
            context = context,
            totalStudySecs = 0L,
            subjectId = "",
            subjectName = "General",
            subjectColorHex = "#3B82F6"
        )
        assertNull(saved)
        assertTrue(PyqSessionStore.loadSessions(context).isEmpty())
    }

    @Test
    fun renameAndDeleteSession_persistsChanges() {
        val record = PyqSessionStore.createSessionRecord(
            subjectId = "chem",
            subjectName = "Chemistry",
            subjectColorHex = "#8B5CF6",
            startedAtMs = 1000L,
            endedAtMs = 61000L,
            totalDurationSecs = 60L,
            laps = listOf(PyqQuestionLap(1, 25L), PyqQuestionLap(2, 35L))
        )
        PyqSessionStore.saveSession(context, record)

        val renamed = PyqSessionStore.renameSession(context, record.id, "JEE Org Chem 2023")
        assertNotNull(renamed)
        assertEquals("JEE Org Chem 2023", PyqSessionStore.loadSessions(context).first().title)

        PyqSessionStore.deleteSession(context, record.id)
        assertTrue(PyqSessionStore.loadSessions(context).isEmpty())
    }
}
