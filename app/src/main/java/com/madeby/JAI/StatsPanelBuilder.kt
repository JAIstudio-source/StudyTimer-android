package com.madeby.JAI

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

class StatsPanelBuilder(private val host: MainActivity) {

    companion object {
        var activePiePeriod: SubjectTagManager.SubjectStatsPeriod = SubjectTagManager.SubjectStatsPeriod.TODAY
    }

    private val chartsHelper by lazy { StatsChartsHelper(host) }

    private val sharedPrefs get() = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
    private val themeCoordinator get() = host.themeCoordinator
    private val statsEngine get() = host.statsEngine
    private val dateKeyFmt get() = host.dateKeyFmt
    private val cachedTodayStr get() = host.cachedTodayStr
    private var statsSnapshotCache
        get() = host.statsSnapshotCache
        set(value) { host.statsSnapshotCache = value }
    private var statsSnapshotGen
        get() = host.statsSnapshotGen
        set(value) { host.statsSnapshotGen = value }
    private var statsDirty
        get() = host.statsDirty
        set(value) { host.statsDirty = value }
    private var currentStatsTab
        get() = host.currentStatsTab
        set(value) { host.currentStatsTab = value }
    private val tabPageCache get() = host.tabPageCache
    private val panelContainer get() = host.panelContainer

    private var hasPlayedStatsEntranceAnimation
        get() = host.hasPlayedStatsEntranceAnimation
        set(value) { host.hasPlayedStatsEntranceAnimation = value }
    private var selectedDaysFilter
        get() = host.selectedDaysFilter
        set(value) { host.selectedDaysFilter = value }
    private var currentTimerState
        get() = host.currentTimerState
        set(value) { host.currentTimerState = value }
    private var accumulatedStudy
        get() = host.accumulatedStudy
        set(value) { host.accumulatedStudy = value }
    private val currentPanel get() = host.currentPanel
    private fun statsTabKey(t: AppStatsTab): String = host.statsTabKey(t)
    private fun dailyGoalSecs(): Long = host.dailyGoalSecs()
    private fun formatGoalLabel(secs: Long): String = host.formatGoalLabel(secs)
    private fun darkenColor(color: Int, amount: Float): Int = host.darkenColor(color, amount)
    private fun lightenColor(color: Int, amount: Float): Int = host.lightenColor(color, amount)
    private fun showDayDialog(dateStr: String, label: String) = host.showDayDialog(dateStr, label)
    private fun showMonthDialog(mName: String, focusSecs: Long, breakSecs: Long) = host.showMonthDialog(mName, focusSecs, breakSecs)
    private fun showPieChartDetailsModal(
        initialDateKey: String = SubjectTagManager.getTodayKey(),
        initialPeriod: SubjectTagManager.SubjectStatsPeriod = SubjectTagManager.SubjectStatsPeriod.TODAY
    ) = host.showPieChartDetailsModal(initialDateKey, initialPeriod)
    private fun dayBlocks(dateStr: String): Pair<List<BlockInfo>, List<BlockInfo>> = host.dayBlocks(dateStr)
    private fun focusBlockLabels(): Array<String> = host.focusBlockLabels()
    private fun focusBlockStartLabels(): Array<String> = host.focusBlockStartLabels()
    private fun focusBlockRangeLabel(b: Int): String = host.focusBlockRangeLabel(b)

    private fun dp(v: Int): Int = host.dp(v)
    private fun dp(v: Float): Int = host.dp(v.toInt())
    private fun tintedColor(color: Int, alpha: Int): Int = host.tintedColor(color, alpha)
    private fun rippleBackground(color: Int) = host.rippleBackground(color)
    private fun computeStatsSnapshot() = host.computeStatsSnapshot()
    private fun resolvePlannerColors() = host.resolvePlannerColors()
    private fun resolveGoalFor(dateStr: String) = host.resolveGoalFor(dateStr)
    private fun loadSessionGoalsFromJson(jsonStr: String) = host.loadSessionGoalsFromJson(jsonStr)
    private fun saveSessionGoalsToJson(goals: List<SessionGoal>) = host.saveSessionGoalsToJson(goals)
    private fun getStatusBarHeight() = host.getStatusBarHeight()
    private fun navigateToPanel(panel: AppPanel) = host.navigateToPanel(panel)
    private fun showSubjectPickerDialog() = host.showSubjectPickerDialog()
    private fun showAddCustomSubjectDialog(onCreated: ((SubjectTag) -> Unit)? = null) = host.showAddCustomSubjectDialog(onCreated)

    fun build(target: android.view.ViewGroup = host.panelContainer) {
        val renderTab = currentStatsTab
        val statsRoot = FrameLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
        }

        val snap = statsSnapshotCache ?: computeStatsSnapshot().also {
            statsSnapshotCache = it
            statsSnapshotGen++
            statsDirty = false
        }

        renderStatsContent(statsRoot, snap, renderTab)
        FontStyleManager.applyRecursively(statsRoot)
        target.addView(statsRoot)
        host.window.decorView.postDelayed({
            if (!host.isFinishing && !host.isDestroyed) {
                StreakRescueDialog.maybeShow(host)
            }
        }, 300L)
    }

    private fun buildHeatmapData(): Map<String, Long> = statsEngine.buildHeatmapData()

    internal fun resolveSubjectGoalFor(subjectId: String, dateStr: String): Long {
        // 1. Check historical snapshot for the specific date
        val snapshots = PlannerHistoryManager.loadDaySnapshot(host, dateStr)
        val snapshotSubGoals = snapshots.filter { it.subjectId == subjectId && it.targetMinutes > 0 }
        if (snapshotSubGoals.isNotEmpty()) {
            val totalMins = snapshotSubGoals.sumOf { it.targetMinutes }
            if (totalMins > 0) return totalMins * 60L
        }

        // 2. Check active planner goals
        val prefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val activeGoals = loadSessionGoalsFromJson(prefs.getString("session_goals_json", "[]") ?: "[]")
        val activeSubGoals = activeGoals.filter {
            it.subjectId == subjectId && it.targetMinutes > 0 &&
            PlannerHistoryManager.isGoalScheduledOnDay(it.scheduledDays, Calendar.getInstance())
        }
        if (activeSubGoals.isNotEmpty()) {
            val totalMins = activeSubGoals.sumOf { it.targetMinutes }
            if (totalMins > 0) return totalMins * 60L
        }

        // 3. Baseline fallback if no subject goal is set in planner: 1 hour 30 minutes (90m = 5400s)
        return 90L * 60L
    }

    private val heatmapAndStreakHelper by lazy { StatsHeatmapAndStreakHelper(host) }

    internal fun buildHeatmapFullscreenPanel() {
        val heatmapData = statsSnapshotCache?.heatmapData ?: buildHeatmapData()
        heatmapAndStreakHelper.buildHeatmapFullscreenPanel(heatmapData, ::resolveSubjectGoalFor)
    }

    internal fun showStreakFreezeDialog() {
        heatmapAndStreakHelper.showStreakFreezeDialog()
    }


    internal fun renderStatsContent(statsRoot: FrameLayout, snap: StatsSnapshot, tab: AppStatsTab = currentStatsTab) {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayStr = sdf.format(Date())

        val savedScrollY = (statsRoot.getChildAt(0) as? LinearLayout)?.let { col ->
            (col.getChildAt(1) as? ScrollView)?.scrollY
        } ?: 0

        statsRoot.removeAllViews()
        statsRoot.setBackgroundColor(Color.TRANSPARENT)

        val mainColumn = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }

        // 1. Universal Top Header (Profile + Streak on left, Settings Gear on right)
        val header = UniversalHeaderHelper.createHeader(host, title = "INSIGHTS")
        mainColumn.addView(header)

        // 2. Insights Subtab Segment Control (Overview vs Timeline & History)
        val isWallpaperActive = WallpaperManager.getWallpaperType(host) != "NONE"
        val isBrightUnder = WallpaperManager.isBackgroundUnderTimerBright(host)
        val isDarkWallpaper = isWallpaperActive && !isBrightUnder

        val tabSegment = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = if (isDarkWallpaper) {
                GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(0x331E293B.toInt())
                    setStroke(dp(1), 0x44475569.toInt())
                }
            } else {
                themeCoordinator.createCardBackground(20f)
            }
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(14), dp(2), dp(14), dp(8))
            }
        }

        fun makeTabBtn(title: String, targetTab: AppStatsTab): TextView {
            val isSelected = (tab == targetTab)
            return TextView(host).apply {
                text = title
                textSize = 12.5f
                gravity = Gravity.CENTER
                typeface = themeCoordinator.getAppTypeface(isBold = isSelected)
                setTextColor(
                    when {
                        isSelected -> ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor)
                        isDarkWallpaper -> Color.argb(225, 255, 255, 255)
                        else -> themeCoordinator.textColor
                    }
                )
                alpha = if (isSelected) 1f else 0.78f
                background = if (isSelected) {
                    GradientDrawable().apply {
                        cornerRadius = dp(16).toFloat()
                        setColor(themeCoordinator.primaryColor)
                    }
                } else null
                setPadding(dp(16), dp(7), dp(16), dp(7))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    if (tab != targetTab) {
                        it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        host.currentStatsTab = targetTab
                        renderStatsContent(statsRoot, snap, targetTab)
                    }
                }
            }
        }

        tabSegment.addView(makeTabBtn("Overview", AppStatsTab.OVERVIEW))
        tabSegment.addView(makeTabBtn("Timeline & History", AppStatsTab.TIMELINE))
        mainColumn.addView(tabSegment)

        val scroll = ScrollView(host).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            setBackgroundColor(Color.TRANSPARENT)
        }
        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(4), dp(4), dp(4), dp(84))
        }
        scroll.addView(content)

        if (tab == AppStatsTab.TIMELINE) {
            CalendarTimeline(host).build(content, snap, todayStr)
            HighlightsSectionHelper.build(host, content, snap)
        } else {
            renderOverviewTabContent(content, snap)
        }

        mainColumn.addView(scroll)
        statsRoot.addView(mainColumn)
        if (savedScrollY > 0) {
            scroll.post { scroll.scrollTo(0, savedScrollY) }
        }
        FontStyleManager.applyRecursively(statsRoot)
    }

    internal fun renderOverviewTabContent(content: LinearLayout, snap: StatsSnapshot) {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayStr = sdf.format(Date())

        val todayFocus = FocusTimeProvider.getTodayFocusSeconds(host)
        val todayBreak = sharedPrefs.getLong("${todayStr}_break_total", 0L) + host.currentBreakSeconds
        val todayH = todayFocus / 3600
        val todayM = (todayFocus % 3600) / 60
        val todayBH = todayBreak / 3600
        val todayBM = (todayBreak % 3600) / 60
        val streak = snap.streak
        CelebrationEngine.showPendingStreakIfNeeded(host)
        AppGuideHelper.maybeShowStreakFreezeNudge(host, streak)
        AppGuideHelper.maybeShowWeeklyShareNudge(host, snap.thisWeek)

        val avg7 = snap.avg7
        val avgH = avg7 / 3600
        val avgM = (avg7 % 3600) / 60

        val chartCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(8)) }
        }

        val heroCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(2), 0, dp(8)) }
            if (!hasPlayedStatsEntranceAnimation) {
                hasPlayedStatsEntranceAnimation = true
                alpha = 0f
                translationY = dp(16).toFloat()
                animate().alpha(1f).translationY(0f).setDuration(280).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
        }

        val heroGoalSecs = snap.heroGoalSecs
        val heroGoalPctRaw = if (heroGoalSecs > 0) todayFocus.toFloat() / heroGoalSecs.toFloat() * 100f else 0f
        val heroGoalPct = heroGoalPctRaw.coerceIn(0f, 100f)
        val goalReached = todayFocus >= heroGoalSecs && heroGoalSecs > 0
        val goalRingColor = if (goalReached) 0xFF43D36E.toInt() else themeCoordinator.primaryColor

        // Top Header with Label & Streak Chip
        val heroTopRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        heroTopRow.addView(TextView(host).apply {
            text = "Today's Focus"
            isAllCaps = true
            setTextColor(themeCoordinator.primaryColor)
            textSize = 12f
            letterSpacing = 0.14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        heroTopRow.addView(LinearLayout(host).apply { layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })

        val streakChip = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = 0
            contentDescription = "$streak day streak. Tap for streak freeze options."
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                val streakBg = if (themeCoordinator.isDarkMode()) {
                    0xFF1E212D.toInt()
                } else {
                    0xFFEDF0F5.toInt()
                }
                setColor(streakBg)
                setStroke(dp(1), tintedColor(themeCoordinator.primaryColor, if (themeCoordinator.isDarkMode()) 60 else 90))
            }
            setPadding(dp(9), dp(4), dp(9), dp(4))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                showStreakFreezeDialog()
            }
        }
        val streakFlameColor = StreakUpAnimationDialog.getStreakTier(streak).primaryColor
        streakChip.addView(ImageView(host).apply {
            setImageResource(R.drawable.ic_flame)
            setColorFilter(streakFlameColor)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(12), dp(12))
        })
        streakChip.addView(TextView(host).apply {
            text = "${streak}d streak"
            setTextColor(themeCoordinator.textColor)
            textSize = 11f
            fontFeatureSettings = "tnum"
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(4), 0, 0, 0)
        })

        heroTopRow.addView(streakChip)
        heroCard.addView(heroTopRow)

        // Main Counter paired with Circular Progress Ring
        val heroCenterRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }

        val counterCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val timeRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
        timeRow.addView(TextView(host).apply {
            tag = "overview_today_focus_time"
            text = host.getString(R.string.duration_h_m, todayH, todayM)
            setTextColor(themeCoordinator.textColor)
            textSize = 32f
            fontFeatureSettings = "tnum"
            letterSpacing = -0.03f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })

        counterCol.addView(timeRow)

        val targetSubtext = TextView(host).apply {
            tag = "overview_target_subtext"
            text = "Target: ${formatGoalLabel(heroGoalSecs)} \u00B7 ${(heroGoalPctRaw).toInt()}% completed"
            setTextColor(themeCoordinator.textColor)
            alpha = 0.7f
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dp(3), 0, 0)
        }
        counterCol.addView(targetSubtext)
        heroCenterRow.addView(counterCol)

        // Circular Progress Ring
        val ringSize = dp(64)
        val goalRingWrap = FrameLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(ringSize, ringSize)
        }
        goalRingWrap.addView(host.SegmentRing(
            listOf(heroGoalPct / 100f to goalRingColor),
            if (themeCoordinator.isDarkMode()) 0xFF1E212D.toInt() else 0xFFE2E8F0.toInt(),
            dp(7),
            Pair(goalRingColor, lightenColor(goalRingColor, 0.25f)),
            animate = !hasPlayedStatsEntranceAnimation
        ).apply {
            tag = "overview_segment_ring"
        }, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        goalRingWrap.addView(TextView(host).apply {
            tag = "overview_ring_center_text"
            text = if (goalReached) "\u2713" else "${heroGoalPctRaw.toInt()}%"
            gravity = Gravity.CENTER
            setTextColor(goalRingColor)
            textSize = if (goalReached) 18f else 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        })
        heroCenterRow.addView(goalRingWrap)
        heroCard.addView(heroCenterRow)

        // Inline Badges Row: [ðŸŽ¯ Goal Reached!] | [â˜• 0m break] | [ðŸ“Š 7D Avg: ...]
        val inlineBadgesRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, 0)
        }

        fun createPillBadge(emoji: String, textStr: String, isGreenAccent: Boolean = false, viewTag: String? = null): LinearLayout {
            return LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    if (isGreenAccent) {
                        val badgeBg = if (themeCoordinator.isDarkMode()) 0x2443D36E.toInt() else 0x1A43D36E.toInt()
                        setColor(badgeBg)
                        setStroke(dp(1), 0x8843D36E.toInt())
                    } else {
                        val badgeBg = if (themeCoordinator.isDarkMode()) {
                            0xFF181A24.toInt()
                        } else {
                            0xFFEDF0F5.toInt()
                        }
                        val strokeCol = if (themeCoordinator.isDarkMode()) 0xFF282A36.toInt() else 0xFFCBD5E1.toInt()
                        setColor(badgeBg)
                        setStroke(dp(1), strokeCol)
                    }
                }
                setPadding(dp(10), dp(5), dp(10), dp(5))
                if (emoji.isNotBlank()) {
                    addView(TextView(host).apply {
                        text = emoji
                        textSize = 11.5f
                        setPadding(0, 0, dp(4), 0)
                    })
                }
                addView(TextView(host).apply {
                    if (viewTag != null) tag = viewTag
                    text = textStr
                    setTextColor(if (isGreenAccent) 0xFF43D36E.toInt() else themeCoordinator.textColor)
                    alpha = if (isGreenAccent) 1f else 0.9f
                    textSize = 11.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                })
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, dp(6), 0)
                }
            }
        }

        val remainingSecs = (heroGoalSecs - todayFocus).coerceAtLeast(0L)
        val overSecs = (todayFocus - heroGoalSecs).coerceAtLeast(0L)
        val overM = overSecs / 60L
        val remainingLabel = when {
            goalReached && overM > 0L -> "+${formatGoalLabel(overSecs)} over goal"
            goalReached -> "Goal Reached!"
            else -> "${formatGoalLabel(remainingSecs)} left"
        }
        val breakLabel = if (todayBH > 0) "${todayBH}h ${todayBM}m break" else "${todayBM}m break"
        inlineBadgesRow.addView(createPillBadge("", remainingLabel, isGreenAccent = goalReached, viewTag = "overview_remaining_badge"))
        inlineBadgesRow.addView(createPillBadge("", breakLabel, viewTag = "overview_break_badge"))
        inlineBadgesRow.addView(createPillBadge("", "${avgH}h ${avgM}m daily avg"))
        heroCard.addView(inlineBadgesRow)

        val rebuildChart = chartsHelper.populateFocusTrendChartCard(chartCard, snap, todayStr, sdf)
        val pieCard = chartsHelper.buildSubjectBreakdownPieCard(todayStr)

        val hasAnySessions = snap.hasAnySessions
        if (!hasAnySessions) {
                content.addView(LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = themeCoordinator.createCardBackground()
                    setPadding(dp(20), dp(28), dp(20), dp(28))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(4), 0, dp(8)) }
                    addView(FrameLayout(host).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(tintedColor(themeCoordinator.primaryColor, 28))
                        }
                        addView(ThemeCoordinator.createIconView(
                            host,
                            R.drawable.ic_book,
                            themeCoordinator.primaryColor,
                            sizeDp = 30
                        ).apply {
                            layoutParams = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER)
                        })
                    })
                    addView(TextView(host).apply {
                        text = host.getString(R.string.no_sessions_yet)
                        setTextColor(themeCoordinator.textColor)
                        textSize = 16f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        gravity = Gravity.CENTER
                        setPadding(0, dp(10), 0, 0)
                    })
                    addView(TextView(host).apply {
                        text = host.getString(R.string.insights_empty_hint)
                        setTextColor(themeCoordinator.textColor)
                        alpha = 0.5f
                        textSize = 12f
                        gravity = Gravity.CENTER
                        setPadding(0, dp(4), 0, 0)
                    })
                    addView(TextView(host).apply {
                        text = "Explore App Features"
                        textSize = 12.5f
                        typeface = themeCoordinator.getAppTypeface(isBold = true)
                        setTextColor(themeCoordinator.primaryColor)
                        ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_chevron_right, themeCoordinator.primaryColor, sizeDp = 14, padDp = 4)
                        background = GradientDrawable().apply {
                            cornerRadius = dp(14).toFloat()
                            setColor(tintedColor(themeCoordinator.primaryColor, 26))
                            setStroke(dp(1), tintedColor(themeCoordinator.primaryColor, 90))
                        }
                        setPadding(dp(14), dp(7), dp(12), dp(7))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, dp(14), 0, 0)
                        }
                        setOnClickListener {
                            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            host.showAppGuideDialog()
                        }
                    })
                })
            } else {
            (heroCard.parent as? android.view.ViewGroup)?.removeView(heroCard)
            (pieCard.parent as? android.view.ViewGroup)?.removeView(pieCard)
            (chartCard.parent as? android.view.ViewGroup)?.removeView(chartCard)

            content.addView(heroCard)

            if (snap.showPieChart) {
                content.addView(pieCard)
            }
            content.addView(chartCard)
            rebuildChart()

            val showHeatmap = snap.showHeatmap

            if (showHeatmap) {
                val heatmapData = snap.heatmapData

                val heatmapCard = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    background = themeCoordinator.createCardBackground()
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(8)) }
                }
                val heatmapHeaderRow = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                }
                val heatmapHeaderCol = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                heatmapHeaderCol.addView(TextView(host).apply {
                    text = "CONSISTENCY"
                    setTextColor(themeCoordinator.primaryColor)
                    textSize = 11f
                    letterSpacing = 0.18f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                })
                heatmapHeaderCol.addView(TextView(host).apply {
                    text = "Past 6 months activity \u00B7 Tap any day for details"
                    setTextColor(themeCoordinator.textColor)
                    alpha = 0.55f
                    textSize = 11f
                    setPadding(0, dp(2), 0, 0)
                })
                heatmapHeaderRow.addView(heatmapHeaderCol)
                heatmapHeaderRow.addView(TextView(host).apply {
                    text = host.getString(R.string.btn_fullscreen)
                    setTextColor(if (themeCoordinator.isDarkMode()) themeCoordinator.primaryColor else 0xFF0F172A.toInt())
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(18).toFloat()
                        if (themeCoordinator.isDarkMode()) {
                            setStroke(dp(1).toInt(), tintedColor(themeCoordinator.primaryColor, 180))
                            setColor(tintedColor(themeCoordinator.primaryColor, 25))
                        } else {
                            setStroke(dp(1).toInt(), 0xFFCBD5E1.toInt())
                            setColor(0xFFF1F5F9.toInt())
                        }
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setOnClickListener { navigateToPanel(AppPanel.HEATMAP) }
                })
                heatmapCard.addView(heatmapHeaderRow)
                val heatmapScroll = HorizontalScrollView(host).apply {
                    isHorizontalScrollBarEnabled = false
                    isVerticalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    isFillViewport = true
                }
                val overviewHeatmapView = HeatmapView(host).apply {
                    setData(heatmapData, themeCoordinator.primaryColor, themeCoordinator.textColor, { resolveGoalFor(it) })
                    onDayTap = { dateStr ->
                        val d = try { sdf.parse(dateStr) } catch (_: Exception) { null }
                        val lbl = if (d != null) SimpleDateFormat("dd MMM, yyyy", Locale.getDefault()).format(d) else dateStr
                        host.showDayDialog(dateStr, lbl)
                    }
                }
                heatmapScroll.addView(overviewHeatmapView)
                heatmapScroll.post { heatmapScroll.scrollTo(overviewHeatmapView.getTodayScrollX(heatmapScroll.width), 0) }
                heatmapCard.addView(heatmapScroll)

                val legendRow = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(8), 0, 0)
                }
                legendRow.addView(TextView(host).apply { text = host.getString(R.string.legend_less); setTextColor(themeCoordinator.textColor); alpha = 0.6f; textSize = 10f })
                
                legendRow.addView(View(host).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply { setMargins(dp(4), 0, dp(4), 0) }
                    background = GradientDrawable().apply {
                        cornerRadius = dp(3).toFloat()
                        if (themeCoordinator.isDarkMode()) {
                            setColor(Color.argb(20, 255, 255, 255))
                        } else {
                            setColor(0xFFF1F5F9.toInt())
                            setStroke(dp(1), 0xFFCBD5E1.toInt())
                        }
                    }
                })

                fun addLegendLevel(alphaDark: Int, alphaLight: Int) {
                    legendRow.addView(View(host).apply {
                        layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply { setMargins(dp(4), 0, dp(4), 0) }
                        val a = if (themeCoordinator.isDarkMode()) alphaDark else alphaLight
                        background = GradientDrawable().apply { cornerRadius = dp(3).toFloat(); setColor(Color.argb(a, Color.red(themeCoordinator.primaryColor), Color.green(themeCoordinator.primaryColor), Color.blue(themeCoordinator.primaryColor))) }
                    })
                }
                addLegendLevel(35, 75); addLegendLevel(75, 135); addLegendLevel(135, 195); addLegendLevel(200, 255)
                legendRow.addView(TextView(host).apply { text = host.getString(R.string.legend_more); setTextColor(themeCoordinator.textColor); alpha = 0.6f; textSize = 10f })
                heatmapCard.addView(legendRow)

                content.addView(heatmapCard)
            }

            // Compact PYQ Practice & History card placed above Study Report Card
            PyqHistorySectionHelper.buildOverviewSection(host, content)

            // Study Report Card placed below PYQ Practice
            val exportCard = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = themeCoordinator.createCardBackground()
                setPadding(dp(16), dp(13), dp(16), dp(13))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(4), 0, dp(10))
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    host.showStudyScorecardExportDialog()
                }
            }
            exportCard.addView(ImageView(host).apply {
                setImageResource(R.drawable.ic_book)
                setColorFilter(themeCoordinator.primaryColor)
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                    setMargins(0, 0, dp(12), 0)
                }
            })
            val exportTextCol = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            exportTextCol.addView(TextView(host).apply {
                text = "Study Report Card"
                setTextColor(themeCoordinator.textColor)
                textSize = 13.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            exportTextCol.addView(TextView(host).apply {
                text = "Export study certificate & scorecard"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.55f
                textSize = 11f
                setPadding(0, dp(1), 0, 0)
            })
            exportCard.addView(exportTextCol)
            exportCard.addView(TextView(host).apply {
                text = "Export"
                textSize = 11.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(themeCoordinator.primaryColor)
                }
                val exportTextColor = ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor)
                setTextColor(exportTextColor)
                ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_chevron_right, exportTextColor, sizeDp = 13, padDp = 3)
                setPadding(dp(12), dp(6), dp(12), dp(6))
            })
            content.addView(exportCard)
        }
        if (!hasAnySessions) {
            // Compact PYQ Practice & History card at the bottom when no study sessions exist yet
            PyqHistorySectionHelper.buildOverviewSection(host, content)
        }
    }

    internal fun invalidateStatsCache() {
        statsDirty = true
        statsSnapshotGen++
        statsSnapshotCache = null
        tabPageCache.clear()
    }

    internal fun refreshStatsPanel() {
        invalidateStatsCache()
        if (host.currentPanel == AppPanel.STATS) {
            val statsRoot = host.panelContainer.getChildAt(0) as? FrameLayout
            if (statsRoot != null) {
                val snap = computeStatsSnapshot()
                renderStatsContent(statsRoot, snap, currentStatsTab)
                return
            }
            host.navigateToPanel(AppPanel.STATS)
        } else if (host.currentPanel == AppPanel.PLANNER) {
            host.buildPlannerPanel()
        }
    }

    internal fun checkAndResetGoalsForNewDay() {
        val todayStr = dateKeyFmt.format(Date())
        val lastResetDate = sharedPrefs.getString("last_planner_reset_date", "") ?: ""

        if (lastResetDate != todayStr) {
            val goals = loadSessionGoalsFromJson(sharedPrefs.getString("session_goals_json", "[]") ?: "[]")
            if (goals.isNotEmpty()) {
                val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
                val yesterdayStr = dateKeyFmt.format(yesterdayCal.time)
                val priorDate = if (lastResetDate.isNotBlank() && lastResetDate < todayStr) lastResetDate else yesterdayStr
                // Snapshot the prior day with its final completion/deficit states
                PlannerHistoryManager.snapshotForDate(host, priorDate, goals)
                if (priorDate != yesterdayStr) {
                    PlannerHistoryManager.snapshotForDate(host, yesterdayStr, goals)
                }
                // Reset daily completion for the new day
                val resetGoals = goals.map { it.copy(completed = false, checkedAt = 0L) }
                saveSessionGoalsToJson(resetGoals)
                PlannerHistoryManager.snapshotToday(host, resetGoals)
            }
            sharedPrefs.edit().putString("last_planner_reset_date", todayStr).apply()
            refreshStatsPanel()
        }
    }
}
