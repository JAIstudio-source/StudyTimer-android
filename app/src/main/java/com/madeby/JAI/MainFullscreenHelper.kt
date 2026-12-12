package com.madeby.JAI

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout

/**
 * Portrait and landscape fullscreen / zen mode and system-bar visibility controller
 * extracted from [MainActivity].
 */
internal class MainFullscreenHelper(private val host: MainActivity) {

    private var lastFullscreenToggleTime = 0L
    private val autoFullscreenHandler = Handler(Looper.getMainLooper())
    private val autoFullscreenRunnable = Runnable {
        if (!host.isDestroyed && !host.isFinishing && host.currentPanel == AppPanel.FOCUS
            && (host.currentTimerState == TimerState.STUDYING || host.currentTimerState == TimerState.BREAK)
            && !host.isPortraitFullscreenActive && !host.isLandscapeMode()
        ) {
            enterPortraitFullscreenMode()
        }
    }

    fun toggleLandscapeControls() {
        if (!host.isLandscapeMode()) return
        val sharedPrefs = host.appPrefs
        val isLandscapeEnabled = sharedPrefs.getBoolean(
            "is_landscape_mode_enabled",
            sharedPrefs.getBoolean("true_fullscreen_landscape", true)
        )
        if (!isLandscapeEnabled) return
        if (!host.hasControlActionContainer()) return

        if (host.currentTimerState == TimerState.IDLE) {
            host.controlActionContainer.visibility = View.VISIBLE
            host.controlActionContainer.alpha = 1f
            host.landscapeDockView?.visibility = View.VISIBLE
            host.landscapeDockView?.alpha = 1f
            host.landscapeHeaderView?.visibility = View.VISIBLE
            host.landscapeHeaderView?.alpha = 1f
            host.isZenModeActive = false
            return
        }

        val animDuration = 200L
        if (host.controlActionContainer.visibility == View.VISIBLE && host.controlActionContainer.alpha > 0.5f) {
            host.isZenModeActive = true
            host.controlActionContainer.animate()
                .alpha(0f)
                .setDuration(animDuration)
                .withEndAction { host.controlActionContainer.visibility = View.GONE }
                .start()
            host.landscapeDockView?.animate()
                ?.alpha(0f)
                ?.setDuration(animDuration)
                ?.withEndAction { host.landscapeDockView?.visibility = View.GONE }
                ?.start()
            host.landscapeHeaderView?.animate()
                ?.alpha(0f)
                ?.setDuration(animDuration)
                ?.withEndAction { host.landscapeHeaderView?.visibility = View.GONE }
                ?.start()
            host.landscapeSubjectPillView?.animate()
                ?.alpha(0f)
                ?.setDuration(animDuration)
                ?.withEndAction { host.landscapeSubjectPillView?.visibility = View.GONE }
                ?.start()
            if (host.hasStatusBadgeContainer()) {
                host.statusBadgeContainer.animate().alpha(0f).setDuration(animDuration).start()
            }
        } else {
            host.isZenModeActive = false
            host.controlActionContainer.visibility = View.VISIBLE
            host.controlActionContainer.alpha = 0f
            host.controlActionContainer.animate().alpha(1f).setDuration(animDuration).start()
            host.landscapeDockView?.visibility = View.VISIBLE
            host.landscapeDockView?.alpha = 0f
            host.landscapeDockView?.animate()?.alpha(1f)?.setDuration(animDuration)?.start()
            host.landscapeHeaderView?.visibility = View.VISIBLE
            host.landscapeHeaderView?.alpha = 0f
            host.landscapeHeaderView?.animate()?.alpha(1f)?.setDuration(animDuration)?.start()
            host.landscapeSubjectPillView?.visibility = View.VISIBLE
            host.landscapeSubjectPillView?.alpha = 0f
            host.landscapeSubjectPillView?.animate()?.alpha(1f)?.setDuration(animDuration)?.start()
            if (host.hasStatusBadgeContainer()) {
                host.statusBadgeContainer.animate().alpha(1f).setDuration(animDuration).start()
            }
        }
    }

    fun applyTrueFullscreenMode() {
        val sharedPrefs = host.appPrefs
        val isLandscapeEnabled = sharedPrefs.getBoolean(
            "is_landscape_mode_enabled",
            sharedPrefs.getBoolean("true_fullscreen_landscape", true)
        )
        val isLandscape = host.isLandscapeMode()

        if (!isLandscape) {
            host.isZenModeActive = false
            if (!host.isPortraitFullscreenActive) {
                host.panelContainer.setOnClickListener(null)
            }
            return
        }

        if (isLandscapeEnabled) {
            if (host.hasStudyBottomNavBar()) {
                host.studyBottomNavBar.animate().cancel()
                host.studyBottomNavBar.visibility = View.GONE
            }
            host.isZenModeActive = false
            if (host.hasNavHeader()) host.navHeader.visibility = View.GONE
            if (host.hasControlActionContainer()) {
                host.controlActionContainer.visibility = View.VISIBLE
                host.controlActionContainer.alpha = 1f
            }
            host.landscapeDockView?.visibility = View.VISIBLE
            host.landscapeDockView?.alpha = 1f
            host.landscapeHeaderView?.visibility = View.VISIBLE
            host.landscapeHeaderView?.alpha = 1f
            host.landscapeSubjectPillView?.visibility = View.VISIBLE
            host.landscapeSubjectPillView?.alpha = 1f
            if (host.hasStatusBadgeContainer()) {
                host.statusBadgeContainer.visibility = View.VISIBLE
                host.statusBadgeContainer.alpha = 1f
            }

            host.panelContainer.setOnClickListener { toggleLandscapeControls() }
            host.rootLayout.setOnClickListener { toggleLandscapeControls() }
        } else {
            host.isZenModeActive = false
            host.panelContainer.setOnClickListener(null)
            host.rootLayout.setOnClickListener(null)
        }
    }

    fun applyImmersiveModeForLandscape() {
        val sharedPrefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val isLandscapeEnabled = sharedPrefs.getBoolean(
            "is_landscape_mode_enabled",
            sharedPrefs.getBoolean("true_fullscreen_landscape", true)
        )
        val isLandscape = host.isLandscapeMode()
        if (host.hasStudyBottomNavBar()) {
            host.studyBottomNavBar.visibility = if (isLandscape || host.currentPanel == AppPanel.SETTINGS || host.currentPanel == AppPanel.HEATMAP) {
                View.GONE
            } else {
                View.VISIBLE
            }
        }
        if (!isLandscape) {
            showSystemUI()
            return
        }
        if (isLandscapeEnabled) {
            hideSystemUI()
        } else {
            showSystemUI()
        }
    }

    fun scheduleAutoFullscreen(delayMs: Long = 6000L) {
        autoFullscreenHandler.removeCallbacks(autoFullscreenRunnable)
        if (host.currentPanel == AppPanel.FOCUS &&
            (host.currentTimerState == TimerState.STUDYING || host.currentTimerState == TimerState.BREAK) &&
            !host.isPortraitFullscreenActive
        ) {
            autoFullscreenHandler.postDelayed(autoFullscreenRunnable, delayMs)
        }
    }

    fun cancelAutoFullscreen() {
        autoFullscreenHandler.removeCallbacks(autoFullscreenRunnable)
    }

    fun togglePortraitFullscreenMode() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastFullscreenToggleTime < 350L) return
        lastFullscreenToggleTime = now

        if (host.isLandscapeMode()) return
        if (host.currentPanel != AppPanel.FOCUS) return
        if (host.isPortraitFullscreenActive) {
            exitPortraitFullscreenMode()
        } else {
            enterPortraitFullscreenMode()
        }
    }

    fun enterPortraitFullscreenMode() {
        if (host.isPortraitFullscreenActive) return
        host.isPortraitFullscreenActive = true
        cancelAutoFullscreen()
        hideSystemUI()

        val fadeViews = listOfNotNull(
            if (host.hasNavHeader()) host.navHeader else null,
            host.modeOptionsPill,
            if (host.hasStatusBadgeContainer()) host.statusBadgeContainer else null,
            host.extraControlsContainer,
            host.gestureHintView,
            if (host.hasControlActionContainer()) host.controlActionContainer else null,
            host.statsFloatingIcon
        )

        for (v in fadeViews) {
            v.animate().alpha(0f).setDuration(400).withEndAction {
                if (host.isPortraitFullscreenActive) v.visibility = View.INVISIBLE
            }.start()
        }

        if (host.hasStudyBottomNavBar()) {
            host.studyBottomNavBar.setBarVisibility(false, animated = true)
        }

        applyPortraitFullscreenLayout()
        host.panelContainer.setOnClickListener {
            if (host.isPortraitFullscreenActive) exitPortraitFullscreenMode()
        }
        host.rootLayout.setOnClickListener {
            if (host.isPortraitFullscreenActive) exitPortraitFullscreenMode()
        }
        host.performMicroHaptic(host.window.decorView)
    }

    fun exitPortraitFullscreenMode() {
        if (!host.isPortraitFullscreenActive) return
        host.isPortraitFullscreenActive = false
        showSystemUI()
        val sharedPrefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val isLandscape = host.isLandscapeMode()
        if (!isLandscape) {
            val revealViews = mutableListOf<View>()
            if (host.hasNavHeader()) { host.navHeader.visibility = View.VISIBLE; revealViews.add(host.navHeader) }
            host.modeOptionsPill?.let { it.visibility = View.VISIBLE; revealViews.add(it) }
            host.panelContainer.findViewWithTag<View>("mode_pill")?.let { pill ->
                pill.visibility = if (host.currentTimerState == TimerState.IDLE) View.VISIBLE else View.GONE
            }
            if (host.hasStatusBadgeContainer()) { host.statusBadgeContainer.visibility = View.VISIBLE; revealViews.add(host.statusBadgeContainer) }
            host.extraControlsContainer?.let { it.visibility = View.VISIBLE; revealViews.add(it) }
            val isHintDismissed = sharedPrefs.getBoolean("gesture_hint_dismissed", false)
            if (!isHintDismissed && host.currentTimerState == TimerState.IDLE) {
                host.gestureHintView?.let { it.visibility = View.VISIBLE; revealViews.add(it) }
            }
            if (host.hasControlActionContainer()) { host.controlActionContainer.visibility = View.VISIBLE; revealViews.add(host.controlActionContainer) }
            host.statsFloatingIcon?.let { it.visibility = View.VISIBLE; revealViews.add(it) }

            for (v in revealViews) {
                v.animate().alpha(1f).setDuration(350).start()
            }

            if (host.hasStudyBottomNavBar() && host.currentPanel != AppPanel.SETTINGS && host.currentPanel != AppPanel.HEATMAP) {
                host.studyBottomNavBar.setBarVisibility(true, animated = true)
            }

            applyPortraitFullscreenLayout()
            host.panelContainer.setOnClickListener(null)
            host.rootLayout.setOnClickListener(null)
            host.performMicroHaptic(host.window.decorView)

            if (host.currentTimerState == TimerState.STUDYING || host.currentTimerState == TimerState.BREAK) {
                scheduleAutoFullscreen(7000L)
            }
        } else {
            if (host.hasStudyBottomNavBar()) {
                host.studyBottomNavBar.animate().cancel()
                host.studyBottomNavBar.visibility = View.GONE
            }
        }
    }

    fun applyPortraitFullscreenLayout() {
        val isLandscape = host.isLandscapeMode()
        if (isLandscape) return
        if (!host.hasTimerDisplays()) return
        val isBreaking = host.currentTimerState == TimerState.BREAK ||
            (host.currentTimerState == TimerState.PAUSED && host.prePauseState == TimerState.BREAK)
        val sharedPrefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val timerMode = sharedPrefs.getString("timer_mode", "STOPWATCH") ?: "STOPWATCH"
        val hasRing = (timerMode == "COUNTDOWN")

        if (host.hasTimerRing()) {
            host.timerRing.visibility = if (hasRing) View.VISIBLE else View.GONE
            host.timerRing.isFullscreen = (host.isPortraitFullscreenActive && hasRing)
        }

        host.studyTimerDisplay.translationY = 0f
        host.breakTimerDisplay.translationY = 0f
        if (host.hasTimerRing()) host.timerRing.translationY = 0f

        if (!isLandscape && host.isPortraitFullscreenActive) {
            val activeText = if (isBreaking) host.breakTimerDisplay.text.toString() else host.studyTimerDisplay.text.toString()
            val fullscreenTextSize = when {
                hasRing && activeText.length <= 5 -> 76f
                hasRing -> 64f
                activeText.length <= 5 -> 86f
                else -> 78f
            }

            if (isBreaking) {
                host.breakTimerDisplay.visibility = View.VISIBLE
                host.breakTimerDisplay.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                host.breakTimerDisplay.textSize = fullscreenTextSize
                host.breakTimerDisplay.setPadding(0, 0, 0, 0)

                host.studyTimerDisplay.visibility = if (host.currentTimerState == TimerState.PAUSED) View.VISIBLE else View.INVISIBLE
                if (host.currentTimerState == TimerState.PAUSED) {
                    host.studyTimerDisplay.layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    )
                    host.studyTimerDisplay.textSize = 22f
                    host.studyTimerDisplay.setPadding(0, 0, 0, 44)
                }
            } else {
                host.studyTimerDisplay.visibility = View.VISIBLE
                host.studyTimerDisplay.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                host.studyTimerDisplay.textSize = fullscreenTextSize
                host.studyTimerDisplay.setPadding(0, 0, 0, 0)

                host.breakTimerDisplay.visibility = if (host.currentTimerState == TimerState.PAUSED) View.VISIBLE else View.INVISIBLE
                if (host.currentTimerState == TimerState.PAUSED) {
                    host.breakTimerDisplay.layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    )
                    host.breakTimerDisplay.textSize = 22f
                    host.breakTimerDisplay.setPadding(0, 0, 0, 44)
                }
            }
        } else if (!isLandscape) {
            host.studyTimerDisplay.visibility = View.VISIBLE
            val showBreak = isBreaking || (host.currentBreakSeconds > 0L && host.currentTimerState == TimerState.PAUSED && timerMode != "COUNTDOWN")
            host.breakTimerDisplay.visibility = if (showBreak) View.VISIBLE else View.GONE
            val regularTextSize = if (hasRing) 64f else 78f
            val smallSubTextSize = 22f

            if (isBreaking) {
                host.breakTimerDisplay.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                host.breakTimerDisplay.textSize = regularTextSize
                host.breakTimerDisplay.setPadding(0, 0, 0, 5)

                host.studyTimerDisplay.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                )
                host.studyTimerDisplay.textSize = smallSubTextSize
                host.studyTimerDisplay.setPadding(0, 0, 0, 44)
            } else {
                host.studyTimerDisplay.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                host.studyTimerDisplay.textSize = regularTextSize
                host.studyTimerDisplay.setPadding(0, 0, 0, 5)

                host.breakTimerDisplay.layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                )
                host.breakTimerDisplay.textSize = smallSubTextSize
                host.breakTimerDisplay.setPadding(0, 0, 0, 44)
            }
        }
    }

    fun hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            host.window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            host.window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                )
        }
        host.updateStatusBarIcons()
    }

    fun showSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            host.window.insetsController?.let { controller ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_DEFAULT
                } else {
                    @Suppress("DEPRECATION")
                    controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_BARS_BY_TOUCH
                }
                controller.show(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
            }
        } else {
            @Suppress("DEPRECATION")
            host.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE
        }
        host.updateStatusBarIcons()
    }
}
