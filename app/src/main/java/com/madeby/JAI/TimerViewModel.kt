package com.madeby.JAI

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch



data class TimerUiState(
    val state: TimerState = TimerState.IDLE,
    val mode: String = "STOPWATCH",
    val focusCountdownSecs: Long = 1500L,
    val focusRemainingSecs: Long = 0L,
    val accumulatedStudy: Long = 0L,
    val currentBreakSeconds: Long = 0L,
    val prePauseState: TimerState = TimerState.STUDYING
)

/**
 * Bridges SharedPreferences state written by [TimerService] into reactive [StateFlow] for UI consumers.
 *
 * **State Architecture Note**:
 * [TimerService] acts as the authoritative engine for active session timing, state transitions,
 * and background persistence. The mutator methods in this ViewModel provide optimistic UI updates
 * and persist direct UI overrides to [SharedPreferences], while [preferenceChangeListener] ensures
 * service-driven changes are immediately propagated back to [uiState].
 */
class TimerViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(TimerUiState())
    val uiState: StateFlow<TimerUiState> = _uiState.asStateFlow()

    private val preferenceChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
        when (key) {
            "accumulatedStudy" -> {
                val prev = _uiState.value.accumulatedStudy
                val next = sharedPreferences.safeLong(key, 0L)
                _uiState.value = _uiState.value.copy(accumulatedStudy = next)
                if (next / 60L != prev / 60L) {
                    StudyWidgetProvider.refresh(getApplication())
                }
            }
            "currentBreakSeconds" -> _uiState.value = _uiState.value.copy(currentBreakSeconds = sharedPreferences.safeLong(key, 0L))
            "timerMode", "timer_mode" -> _uiState.value = _uiState.value.copy(mode = sharedPreferences.safeString("timer_mode", sharedPreferences.safeString("timerMode", "STOPWATCH")) ?: "STOPWATCH")
            "focusCountdownSecs", "focus_countdown_secs" -> _uiState.value = _uiState.value.copy(focusCountdownSecs = if (sharedPreferences.contains("focus_countdown_secs")) sharedPreferences.safeLong("focus_countdown_secs", 1500L) else sharedPreferences.safeLong("focusCountdownSecs", 1500L))
            "focus_remaining_secs", "focusRemainingSecs" -> _uiState.value = _uiState.value.copy(focusRemainingSecs = if (sharedPreferences.contains("focus_remaining_secs")) sharedPreferences.safeLong("focus_remaining_secs", 0L) else sharedPreferences.safeLong("focusRemainingSecs", 0L))
            "timerState" -> {
                val stateStr = sharedPreferences.safeString(key, "IDLE") ?: "IDLE"
                _uiState.value = _uiState.value.copy(state = runCatching { TimerState.valueOf(stateStr) }.getOrDefault(TimerState.IDLE))
                StudyWidgetProvider.refresh(getApplication())
            }
            "pre_pause_state", "prePauseState" -> {
                val stateStr = sharedPreferences.safeString("pre_pause_state", sharedPreferences.safeString("prePauseState", "STUDYING")) ?: "STUDYING"
                val stateEnum = runCatching { TimerState.valueOf(stateStr) }.getOrDefault(TimerState.STUDYING)
                _uiState.value = _uiState.value.copy(prePauseState = stateEnum)
            }
        }
    }

    init {
        // Load initial state from SharedPreferences safely
        val initialStateStr = prefs.safeString("timerState", "IDLE") ?: "IDLE"
        val initialPrePauseStr = prefs.safeString("pre_pause_state", prefs.safeString("prePauseState", "STUDYING")) ?: "STUDYING"
        _uiState.value = _uiState.value.copy(
            state = runCatching { TimerState.valueOf(initialStateStr) }.getOrDefault(TimerState.IDLE),
            prePauseState = runCatching { TimerState.valueOf(initialPrePauseStr) }.getOrDefault(TimerState.STUDYING),
            accumulatedStudy = prefs.safeLong("accumulatedStudy", 0L),
            currentBreakSeconds = prefs.safeLong("currentBreakSeconds", 0L),
            mode = prefs.safeString("timer_mode", prefs.safeString("timerMode", "STOPWATCH")) ?: "STOPWATCH",
            focusCountdownSecs = if (prefs.contains("focus_countdown_secs")) prefs.safeLong("focus_countdown_secs", 1500L) else prefs.safeLong("focusCountdownSecs", 1500L),
            focusRemainingSecs = if (prefs.contains("focus_remaining_secs")) prefs.safeLong("focus_remaining_secs", 0L) else prefs.safeLong("focusRemainingSecs", 0L)
        )
        prefs.registerOnSharedPreferenceChangeListener(preferenceChangeListener)
    }

    override fun onCleared() {
        super.onCleared()
        prefs.unregisterOnSharedPreferenceChangeListener(preferenceChangeListener)
    }

    fun setTimerMode(mode: String) {
        _uiState.value = _uiState.value.copy(mode = mode)
        prefs.edit().putString("timer_mode", mode).putString("timerMode", mode).apply()
    }

    fun setTimerState(state: TimerState) {
        _uiState.value = _uiState.value.copy(state = state)
        prefs.edit().putString("timerState", state.name).apply()
    }

    fun setPrePauseState(prePause: TimerState) {
        _uiState.value = _uiState.value.copy(prePauseState = prePause)
        prefs.edit().putString("pre_pause_state", prePause.name).putString("prePauseState", prePause.name).apply()
    }

    fun updateFocusRemaining(secs: Long) {
        _uiState.value = _uiState.value.copy(focusRemainingSecs = secs)
    }

    fun resetRunningSessionAccumulators() {
        _uiState.value = _uiState.value.copy(
            accumulatedStudy = 0L,
            currentBreakSeconds = 0L
        )
        prefs.edit()
            .putLong("accumulatedStudy", 0L)
            .putLong("currentBreakSeconds", 0L)
            .apply()
    }
    
    fun pause(prePause: TimerState) {
        _uiState.value = _uiState.value.copy(
            state = TimerState.PAUSED,
            prePauseState = prePause
        )
        prefs.edit()
            .putString("timerState", TimerState.PAUSED.name)
            .putString("pre_pause_state", prePause.name)
            .putString("prePauseState", prePause.name)
            .apply()
    }
}
