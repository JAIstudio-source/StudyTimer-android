package com.madeby.JAI

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View

/**
 * Timer/action/nav visual styling & state-button configuration extracted from [MainActivity].
 */
internal class MainThemeStylingHelper(private val host: MainActivity) {

    private val themeCoordinator get() = host.themeCoordinator
    private fun dp(v: Int): Int = UiStyleUtils.dp(host, v)

    fun updateVisualStyles() {
        val isLandscapeOrientation = host.isLandscapeMode()
        val isPomoWhite = host.isPomodoroPureWhiteActive()
        if (host.currentPanel == AppPanel.FOCUS) {
            if (isPomoWhite) {
                host.rootLayout.setBackgroundColor(0xFFFFFFFF.toInt())
            } else {
                host.rootLayout.background = themeCoordinator.createBackgroundDrawable()
            }
        }

        if (host.hasStudyBottomNavBar()) {
            if (isLandscapeOrientation) {
                host.studyBottomNavBar.animate().cancel()
                host.studyBottomNavBar.visibility = View.GONE
            } else {
                host.studyBottomNavBar.applyTheme(themeCoordinator)
                host.studyBottomNavBar.setStudyingDim(host.currentTimerState == TimerState.STUDYING)
                val shouldHide = (host.currentPanel == AppPanel.SETTINGS ||
                    host.currentPanel == AppPanel.HEATMAP ||
                    host.isPortraitFullscreenActive)
                host.studyBottomNavBar.visibility = if (shouldHide) View.GONE else View.VISIBLE
            }
        }

        host.panelContainer.findViewWithTag<View>("mode_pill")?.let { pill ->
            pill.visibility = if (host.currentTimerState == TimerState.IDLE) View.VISIBLE else View.GONE
        }

        val selectedTf = FontStyleManager.getTypeface(host)
        val selectedBoldTf = FontStyleManager.getBoldTypeface(host)
        if (host.hasTimerDisplays()) {
            host.studyTimerDisplay.typeface = selectedTf
            host.breakTimerDisplay.typeface = selectedTf
        }
        if (host.hasActionButtons()) {
            host.mainBtn.typeface = selectedBoldTf
            host.pauseBtn.typeface = selectedBoldTf
            host.stopBtn.typeface = selectedBoldTf
        }
        if (host.hasStatusBadge()) host.statusBadge.typeface = selectedBoldTf
        FontStyleManager.applyRecursively(host.panelContainer)

        val isWallpaperActive = WallpaperManager.getWallpaperType(host) != "NONE"
        val isBrightUnderTimer = WallpaperManager.isBackgroundUnderTimerBright(host)
        val isBrightSurface = if (isWallpaperActive) isBrightUnderTimer else (isPomoWhite || !themeCoordinator.isDarkMode())
        val forceWhiteTimer = host.appPrefs.getBoolean("force_white_timer", false) && !isPomoWhite

        val timerColor = if (forceWhiteTimer) 0xFFFFFFFF.toInt() else if (isBrightSurface) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt()
        val dynamicBtnTextColor = if (isBrightSurface) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt()
        val landscapePrimaryBtnTextColor = if (isBrightSurface) 0xFFFFFFFF.toInt() else 0xFF0F172A.toInt()

        val getLandscapePrimaryBtnDrawable = {
            val fill = if (isBrightSurface) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt()
            val ripple = if (isBrightSurface) 0x33FFFFFF.toInt() else 0x33000000.toInt()
            val shape = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(fill)
            }
            RippleDrawable(ColorStateList.valueOf(ripple), shape, null)
        }

        val mainBtnTextColor = if (isPomoWhite) {
            0xFFFFFFFF.toInt()
        } else {
            ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor)
        }

        if (host.hasTimerDisplays()) {
            if (forceWhiteTimer && isBrightSurface) {
                host.studyTimerDisplay.setShadowLayer(4f, 0f, 1f, 0x55000000)
            } else {
                host.studyTimerDisplay.setShadowLayer(0f, 0f, 0f, 0)
            }
        }

        val applyStatusBadgePill: (String, Int?, Int?) -> Unit = { textValue, customTextColor, customBorderColor ->
            host.statusBadge.text = textValue
            if (isBrightSurface) {
                host.statusBadge.setTextColor(customTextColor ?: 0xFF0F172A.toInt())
                host.statusBadge.background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(0x140F172A.toInt())
                    setStroke(dp(1), customBorderColor ?: 0x260F172A.toInt())
                }
            } else {
                host.statusBadge.setTextColor(customTextColor ?: 0xFFFFFFFF.toInt())
                host.statusBadge.background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(0x1FFFFFFF.toInt())
                    setStroke(dp(1), customBorderColor ?: 0x33FFFFFF.toInt())
                }
            }
        }

        val applySecondaryBreakButton = {
            host.mainBtn.visibility = View.VISIBLE
            host.mainBtn.text = "Break"
            if (isPomoWhite) {
                host.mainBtn.setTextColor(0xFF0F172A.toInt())
                host.mainBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(0xFFF1F5F9.toInt())
                }
            } else {
                host.mainBtn.setTextColor(dynamicBtnTextColor)
                host.mainBtn.background = host.outlinedButtonBackground()
            }
        }

        val applyFinishButton = {
            host.stopBtn.visibility = View.VISIBLE
            host.stopBtn.text = "Finish"
            if (isPomoWhite) {
                host.stopBtn.ringColor = 0xFF000000.toInt()
                host.stopBtn.setTextColor(0xFF0F172A.toInt())
                host.stopBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(0xFFF1F5F9.toInt())
                }
            } else {
                host.stopBtn.ringColor = if (isBrightSurface) 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt()
                host.stopBtn.setTextColor(dynamicBtnTextColor)
                host.stopBtn.background = host.outlinedButtonBackground()
            }
        }

        val onBreakClick: () -> Unit = {
            val isFreedomMode = host.appPrefs.getBoolean("pomodoro_freedom_mode", false)
            if (host.timerMode == "COUNTDOWN" && !isFreedomMode) {
                host.appPrefs.edit()
                    .putLong("focus_remaining_secs", host.focusRemainingSecs)
                    .putLong("focusRemainingSecs", host.focusRemainingSecs)
                    .apply()
                host.showBreakDurationDialog()
            } else {
                host.handleStartBreakOnly(0L)
            }
        }

        when (host.currentTimerState) {
            TimerState.IDLE -> {
                val pyqTarget = if (PyqTimerCoordinator.isPyqMode(host.timerMode)) {
                    PyqTimerCoordinator.getTargetPaceSecs(host)
                } else 0L
                val idleBadge = if (pyqTarget > 0L) {
                    "PYQ • TARGET ${PyqTimerCoordinator.formatPaceShort(pyqTarget).uppercase()}"
                } else {
                    host.getString(R.string.ready_to_track)
                }
                applyStatusBadgePill(idleBadge, null, null)
                host.studyTimerDisplay.setTextColor(timerColor)
                if (!host.isZenModeActive) host.breakTimerDisplay.visibility = View.GONE
                host.pauseBtn.visibility = View.VISIBLE
                host.pauseBtn.text = "Start"
                if (isLandscapeOrientation) {
                    host.pauseBtn.setTextColor(landscapePrimaryBtnTextColor)
                    host.pauseBtn.background = getLandscapePrimaryBtnDrawable()
                } else if (host.timerMode == "COUNTDOWN" && isPomoWhite) {
                    host.pauseBtn.setTextColor(0xFFFFFFFF.toInt())
                    host.pauseBtn.background = GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(0xFF000000.toInt())
                    }
                } else {
                    host.pauseBtn.setTextColor(mainBtnTextColor)
                    host.pauseBtn.background = host.rippleBackground(themeCoordinator.primaryColor)
                }
                host.pauseBtn.setOnClickListener { host.handleStateToggle() }

                if (host.timerMode == "COUNTDOWN") {
                    applySecondaryBreakButton()
                    host.mainBtn.setOnClickListener { host.showBreakDurationDialog() }
                    host.stopBtn.visibility = View.GONE
                } else {
                    host.mainBtn.visibility = View.GONE
                    host.stopBtn.visibility = View.GONE
                }
            }
            TimerState.STUDYING -> {
                val isOvertime = host.timerMode == "COUNTDOWN" && host.focusRemainingSecs < 0L
                val isPyq = PyqTimerCoordinator.isPyqMode(host.timerMode)
                val pyqTarget = if (isPyq) PyqTimerCoordinator.getTargetPaceSecs(host) else 0L
                val pyqElapsed = if (isPyq && pyqTarget > 0L) {
                    PyqTimerCoordinator.getCurrentQuestionElapsedSecs(host, host.accumulatedStudy)
                } else 0L
                val pyqOvertime = isPyq && pyqTarget > 0L && pyqElapsed > pyqTarget
                val pyqWarning = isPyq && pyqTarget > 0L && !pyqOvertime && (pyqElapsed * 5L >= pyqTarget * 4L)
                val qNum = if (isPyq) PyqTimerCoordinator.getCurrentQuestionNumber(host) else 1
                val stateTitle = when {
                    host.timerMode == "LECTURE" -> "LECTURE IN PROGRESS"
                    pyqOvertime -> "Q${qNum} • OVERTIME"
                    isPyq && pyqTarget > 0L -> "Q${qNum} • TARGET ${PyqTimerCoordinator.formatPaceShort(pyqTarget).uppercase()}"
                    isPyq -> "Q${qNum} • PYQ"
                    isOvertime -> "OVERTIME"
                    else -> host.getString(R.string.learning_time)
                }
                when {
                    pyqOvertime -> {
                        val red = Color.parseColor("#EF4444")
                        applyStatusBadgePill(stateTitle, red, Color.argb(130, Color.red(red), Color.green(red), Color.blue(red)))
                    }
                    isOvertime || pyqWarning -> {
                        val amber = Color.parseColor("#F59E0B")
                        applyStatusBadgePill(stateTitle, amber, Color.argb(130, Color.red(amber), Color.green(amber), Color.blue(amber)))
                    }
                    else -> {
                        applyStatusBadgePill(stateTitle, null, null)
                    }
                }
                host.studyTimerDisplay.setTextColor(timerColor)
                host.breakTimerDisplay.setTextColor(if (isBrightSurface && !forceWhiteTimer) 0xFF475569.toInt() else 0xFFFFFFFF.toInt())
                if (!host.isZenModeActive) {
                    host.breakTimerDisplay.visibility = if (isLandscapeOrientation || host.timerMode == "COUNTDOWN") View.GONE else View.VISIBLE
                }

                host.pauseBtn.visibility = host.pauseButtonVisibility()
                host.pauseBtn.text = "Pause"
                host.pauseBtn.setOnClickListener { host.handlePause() }
                if (isLandscapeOrientation) {
                    host.pauseBtn.setTextColor(landscapePrimaryBtnTextColor)
                    host.pauseBtn.background = getLandscapePrimaryBtnDrawable()
                } else if (isPomoWhite) {
                    host.pauseBtn.setTextColor(0xFFFFFFFF.toInt())
                    host.pauseBtn.background = GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(0xFF0F172A.toInt())
                    }
                } else {
                    host.pauseBtn.setTextColor(mainBtnTextColor)
                    host.pauseBtn.background = host.rippleBackground(themeCoordinator.primaryColor)
                }

                applySecondaryBreakButton()
                if (isPyq) {
                    host.mainBtn.text = "Next Que"
                    host.mainBtn.setOnClickListener { host.handleNextQuestion() }
                } else {
                    host.mainBtn.setOnClickListener { onBreakClick() }
                }
                applyFinishButton()
            }
            TimerState.LECTURE_ENDED -> {
                val secColor = themeCoordinator.secondaryColor
                applyStatusBadgePill("LECTURE ENDED", secColor, Color.argb(120, Color.red(secColor), Color.green(secColor), Color.blue(secColor)))
                host.studyTimerDisplay.setTextColor(timerColor)
                if (!host.isZenModeActive) host.breakTimerDisplay.visibility = View.GONE
                host.pauseBtn.visibility = View.VISIBLE
                host.pauseBtn.text = "Break"
                host.pauseBtn.setTextColor(mainBtnTextColor)
                host.pauseBtn.background = host.rippleBackground(themeCoordinator.secondaryColor)
                host.pauseBtn.setOnClickListener { host.handleStateToggle() }
                host.mainBtn.visibility = View.GONE
                host.stopBtn.visibility = View.VISIBLE
                host.stopBtn.text = "Finish"
                host.stopBtn.ringColor = themeCoordinator.primaryColor
                host.checkAndShowLecturePrompt()
            }
            TimerState.BREAK -> {
                val sky = Color.parseColor("#38BDF8")
                val skyText = if (isBrightSurface) 0xFF0284C7.toInt() else sky
                val skyBorder = if (isBrightSurface) 0x660284C7.toInt() else Color.argb(120, Color.red(sky), Color.green(sky), Color.blue(sky))
                applyStatusBadgePill(host.getString(R.string.break_in_progress), skyText, skyBorder)
                if (isPomoWhite) {
                    host.studyTimerDisplay.setTextColor(0xFF64748B.toInt())
                    host.breakTimerDisplay.setTextColor(0xFF000000.toInt())
                } else {
                    host.studyTimerDisplay.setTextColor(if (isBrightSurface && !forceWhiteTimer) 0xFF64748B.toInt() else 0xFFFFFFFF.toInt())
                    host.breakTimerDisplay.setTextColor(themeCoordinator.secondaryColor)
                }
                if (!host.isZenModeActive) host.breakTimerDisplay.visibility = View.VISIBLE

                host.pauseBtn.visibility = View.VISIBLE
                host.pauseBtn.text = "Resume"
                if (isLandscapeOrientation) {
                    host.pauseBtn.setTextColor(landscapePrimaryBtnTextColor)
                    host.pauseBtn.background = getLandscapePrimaryBtnDrawable()
                } else if (isPomoWhite) {
                    host.pauseBtn.setTextColor(mainBtnTextColor)
                    host.pauseBtn.background = GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(0xFF000000.toInt())
                    }
                } else {
                    host.pauseBtn.setTextColor(mainBtnTextColor)
                    host.pauseBtn.background = host.rippleBackground(themeCoordinator.primaryColor)
                }
                host.pauseBtn.setOnClickListener { host.handleStateToggle() }

                host.mainBtn.visibility = host.pauseButtonVisibility()
                host.mainBtn.text = "Pause"
                host.mainBtn.setOnClickListener { host.handlePause() }
                if (isPomoWhite) {
                    host.mainBtn.setTextColor(0xFF0F172A.toInt())
                    host.mainBtn.background = GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(0xFFF1F5F9.toInt())
                    }
                } else {
                    host.mainBtn.setTextColor(dynamicBtnTextColor)
                    host.mainBtn.background = host.outlinedButtonBackground()
                }

                applyFinishButton()
            }
            TimerState.PAUSED -> {
                val pauseAmber = Color.parseColor("#FBBF24")
                val pauseText = if (isBrightSurface) 0xFFD97706.toInt() else pauseAmber
                val pauseBorder = if (isBrightSurface) 0x66D97706.toInt() else Color.argb(120, Color.red(pauseAmber), Color.green(pauseAmber), Color.blue(pauseAmber))
                applyStatusBadgePill(host.getString(R.string.paused), pauseText, pauseBorder)
                host.studyTimerDisplay.setTextColor(timerColor)
                host.breakTimerDisplay.setTextColor(if (isBrightSurface && !forceWhiteTimer) 0xFF475569.toInt() else 0xFFFFFFFF.toInt())
                if (!host.isZenModeActive) {
                    host.breakTimerDisplay.visibility = if (isLandscapeOrientation || (host.timerMode == "COUNTDOWN" && host.currentBreakSeconds == 0L)) View.GONE else View.VISIBLE
                }

                host.pauseBtn.visibility = View.VISIBLE
                host.pauseBtn.text = "Resume"
                if (isLandscapeOrientation) {
                    host.pauseBtn.setTextColor(landscapePrimaryBtnTextColor)
                    host.pauseBtn.background = getLandscapePrimaryBtnDrawable()
                } else if (isPomoWhite) {
                    host.pauseBtn.setTextColor(mainBtnTextColor)
                    host.pauseBtn.background = GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(0xFF000000.toInt())
                    }
                } else {
                    host.pauseBtn.setTextColor(mainBtnTextColor)
                    host.pauseBtn.background = host.rippleBackground(themeCoordinator.primaryColor)
                }
                host.pauseBtn.setOnClickListener { host.handleStateToggle() }

                if (PyqTimerCoordinator.isPyqMode(host.timerMode)) {
                    host.mainBtn.visibility = View.GONE
                } else {
                    applySecondaryBreakButton()
                    host.mainBtn.setOnClickListener { onBreakClick() }
                }
                applyFinishButton()
            }
        }
        if (isLandscapeOrientation) {
            host.applyLandscapeActionControlLayout()
            if (host.hasStatusBadge()) {
                host.statusBadge.background = null
                host.statusBadge.setPadding(0, 0, 0, 0)
            }
        } else if (host.hasControlActionContainer()) {
            host.applyPortraitActionControlLayout()
        }
        if (host.hasStudyBottomNavBar()) {
            host.studyBottomNavBar.applyTheme(themeCoordinator)
        }
        if (host.isPortraitFullscreenActive) {
            host.applyPortraitFullscreenLayout()
        }
        host.updateTimerRing(false)
        host.updateStatusBarIcons()
    }
}
