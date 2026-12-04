package com.madeby.JAI

import android.app.DatePickerDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Subject breakdown & pie-chart slice analytics modals extracted from [SubjectDialogHelper].
 */
internal class SubjectAnalyticsDialogHelper(private val host: MainActivity) {

    private val themeCoordinator get() = host.themeCoordinator

    private fun dp(v: Int): Int = UiStyleUtils.dp(host, v)
    private fun tintedColor(color: Int, alpha: Int): Int = UiStyleUtils.tintedColor(color, alpha)

    fun showPieChartDetailsModal(
        initialDateKey: String = SubjectTagManager.getTodayKey(),
        initialPeriod: SubjectTagManager.SubjectStatsPeriod = SubjectTagManager.SubjectStatsPeriod.TODAY
    ) {
        val dialog = Dialog(host, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setDecorFitsSystemWindows(false)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            statusBarColor = Color.TRANSPARENT
            navigationBarColor = Color.TRANSPARENT
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            decorView.setPadding(0, 0, 0, 0)
            try {
                val isLight = themeCoordinator.activeBgMode == "LIGHT"
                val decor = peekDecorView() ?: decorView
                androidx.core.view.WindowCompat.getInsetsController(this, decor).let { controller ->
                    controller.isAppearanceLightStatusBars = isLight
                    controller.isAppearanceLightNavigationBars = isLight
                }
            } catch (_: Exception) {}
        }

        var currentPeriod = initialPeriod
        var currentDateKey = initialDateKey
        var currentWeekMonday = WeekHelper.mondayOf(Calendar.getInstance())
        var currentMonthCal = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1) }

        val sdfKey = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val sdfDisplay = SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault())
        val sdfWeekFmt = SimpleDateFormat("dd MMM", Locale.getDefault())
        val sdfMonthFmt = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        val todayKey = SubjectTagManager.getTodayKey()

        val rootContainer = WallpaperManager.buildWallpaperContainer(host, themeCoordinator)

        val rootLayout = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(16), host.getStatusBarHeight() + dp(4), dp(16), dp(16))
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        rootContainer.addView(rootLayout)

        val headerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }

        headerRow.addView(TextView(host).apply {
            text = "Subject Breakdown"
            setTextColor(themeCoordinator.textColor)
            textSize = 20f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        val closeBtn = TextView(host).apply {
            text = "Close"
            setTextColor(themeCoordinator.primaryColor)
            textSize = 14f
            gravity = Gravity.CENTER
            minHeight = dp(44)
            minWidth = dp(64)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 110), 20f)
            setOnClickListener { dialog.dismiss() }
        }
        headerRow.addView(closeBtn)
        rootLayout.addView(headerRow)

        val periodTabsScroll = HorizontalScrollView(host).apply {
            isFillViewport = true
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(12)) }
        }
        val periodTabsRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        periodTabsScroll.addView(periodTabsRow)
        rootLayout.addView(periodTabsScroll)

        val dateNavRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(14))
        }

        val prevBtn = android.widget.ImageView(host).apply {
            setImageResource(R.drawable.ic_chevron_right)
            rotation = 180f
            setColorFilter(themeCoordinator.primaryColor)
            scaleType = android.widget.ImageView.ScaleType.CENTER
            minimumWidth = dp(48)
            minimumHeight = dp(44)
            contentDescription = "Previous date"
            isClickable = true
            isFocusable = true
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 50), 16f)
        }

        val dateTitleBtn = TextView(host).apply {
            gravity = Gravity.CENTER
            minHeight = dp(44)
            setTextColor(themeCoordinator.textColor)
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 25), 16f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(8), 0, dp(8), 0) }
        }

        val nextBtn = android.widget.ImageView(host).apply {
            setImageResource(R.drawable.ic_chevron_right)
            setColorFilter(themeCoordinator.primaryColor)
            scaleType = android.widget.ImageView.ScaleType.CENTER
            minimumWidth = dp(48)
            minimumHeight = dp(44)
            contentDescription = "Next date"
            isClickable = true
            isFocusable = true
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 50), 16f)
        }

        dateNavRow.addView(prevBtn)
        dateNavRow.addView(dateTitleBtn)
        dateNavRow.addView(nextBtn)
        rootLayout.addView(dateNavRow)

        val scrollView = ScrollView(host).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val scrollContent = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(24))
        }
        scrollView.addView(scrollContent)
        rootLayout.addView(scrollView)

        fun updateDateView() {
            when (currentPeriod) {
                SubjectTagManager.SubjectStatsPeriod.TODAY -> {
                    val parsedDate = try { sdfKey.parse(currentDateKey) } catch (_: Exception) { Date() } ?: Date()
                    val formattedTitle = if (currentDateKey == todayKey) "Today (${sdfDisplay.format(parsedDate)})" else sdfDisplay.format(parsedDate)
                    dateTitleBtn.text = formattedTitle
                    val isToday = (currentDateKey == todayKey)
                    prevBtn.visibility = View.VISIBLE
                    nextBtn.visibility = View.VISIBLE
                    nextBtn.alpha = if (isToday) 0.3f else 1.0f
                    nextBtn.isEnabled = !isToday
                }
                SubjectTagManager.SubjectStatsPeriod.WEEK -> {
                    val wCal = currentWeekMonday.clone() as Calendar
                    val startStr = sdfWeekFmt.format(wCal.time)
                    wCal.add(Calendar.DAY_OF_YEAR, 6)
                    val endStr = "${sdfWeekFmt.format(wCal.time)} ${wCal.get(Calendar.YEAR)}"
                    dateTitleBtn.text = "Week of $startStr – $endStr"

                    val isCurrentWeek = WeekHelper.mondayOf(Calendar.getInstance()).timeInMillis <= currentWeekMonday.timeInMillis
                    prevBtn.visibility = View.VISIBLE
                    nextBtn.visibility = View.VISIBLE
                    nextBtn.alpha = if (isCurrentWeek) 0.3f else 1.0f
                    nextBtn.isEnabled = !isCurrentWeek
                }
                SubjectTagManager.SubjectStatsPeriod.MONTH -> {
                    dateTitleBtn.text = sdfMonthFmt.format(currentMonthCal.time)
                    val nowCal = Calendar.getInstance()
                    val isCurrentMonth = (nowCal.get(Calendar.YEAR) == currentMonthCal.get(Calendar.YEAR) && nowCal.get(Calendar.MONTH) <= currentMonthCal.get(Calendar.MONTH))
                    prevBtn.visibility = View.VISIBLE
                    nextBtn.visibility = View.VISIBLE
                    nextBtn.alpha = if (isCurrentMonth) 0.3f else 1.0f
                    nextBtn.isEnabled = !isCurrentMonth
                }
                SubjectTagManager.SubjectStatsPeriod.ALL_TIME -> {
                    dateTitleBtn.text = "All-Time Study History"
                    prevBtn.visibility = View.GONE
                    nextBtn.visibility = View.GONE
                }
            }

            scrollContent.removeAllViews()

            val topChartCard = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createCardBackground()
                setPadding(dp(16), dp(16), dp(16), dp(16))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(16)) }
            }

            val statsEngine = StatsEngine(host)
            val subjectMap: Map<String, Pair<SubjectTag, Long>> = when (currentPeriod) {
                SubjectTagManager.SubjectStatsPeriod.TODAY -> {
                    val (daySessions, _) = statsEngine.dayBlocks(currentDateKey)
                    val map = LinkedHashMap<String, Pair<SubjectTag, Long>>()
                    for (s in daySessions) {
                        val subId = s.subjectId ?: "general"
                        val subj = SubjectTagManager.resolveSubject(host, subId, s.subjectName ?: "General", s.subjectColor)
                        val currentSecs = map[subj.id]?.second ?: 0L
                        map[subj.id] = subj to (currentSecs + s.secs)
                    }
                    if (map.isEmpty()) {
                        val legacy = SubjectTagManager.getSubjectDurationsForDate(host, currentDateKey)
                        for ((subId, secs) in legacy) {
                            val subj = SubjectTagManager.resolveSubject(host, subId)
                            val currentSecs = map[subj.id]?.second ?: 0L
                            map[subj.id] = subj to (currentSecs + secs)
                        }
                    }
                    val todayFocusSecs = FocusTimeProvider.getTodayFocusSeconds(host)
                    val sumRecorded = map.values.sumOf { it.second }
                    if (todayFocusSecs > sumRecorded) {
                        val diff = todayFocusSecs - sumRecorded
                        val prefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                        val timerState = prefs.getString("timerState", "IDLE") ?: "IDLE"
                        val isRunning = (timerState == "STUDYING" || timerState == "PAUSED")
                        if (isRunning) {
                            val activeSub = SubjectTagManager.getSelectedSubject(host)
                            val currentSecs = map[activeSub.id]?.second ?: 0L
                            map[activeSub.id] = activeSub to (currentSecs + diff)
                        } else if (map.isNotEmpty()) {
                            val targetSub = map.values.maxByOrNull { it.second }?.first ?: SubjectTagManager.resolveSubject(host, "general", "General Study", "#6366F1")
                            val curr = map[targetSub.id]?.second ?: 0L
                            map[targetSub.id] = targetSub to (curr + diff)
                        } else {
                            val genSub = SubjectTagManager.resolveSubject(host, "general", "General Study", "#6366F1")
                            map[genSub.id] = genSub to diff
                        }
                    }
                    map
                }
                SubjectTagManager.SubjectStatsPeriod.WEEK -> {
                    statsEngine.getSubjectBreakdownForDates(SubjectTagManager.getDatesForWeek(currentWeekMonday))
                }
                SubjectTagManager.SubjectStatsPeriod.MONTH -> {
                    statsEngine.getSubjectBreakdownForDates(SubjectTagManager.getDatesForMonth(currentMonthCal.get(Calendar.YEAR), currentMonthCal.get(Calendar.MONTH)))
                }
                SubjectTagManager.SubjectStatsPeriod.ALL_TIME -> {
                    statsEngine.getAllTimeSubjectBreakdown()
                }
            }

            val totalSecsAllModal = subjectMap.values.sumOf { it.second }
            val activeSubjectsSorted = subjectMap.values
                .filter { it.second > 0L }
                .sortedByDescending { it.second }

            val sharedPrefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val isDonut = sharedPrefs.safeBoolean("use_donut_chart", true)
            val largePieView = SubjectPieChartView(host).apply {
                primaryColor = themeCoordinator.primaryColor
                textColor = themeCoordinator.textColor
                isDonutMode = isDonut
                boxColor = if (themeCoordinator.isDarkMode()) 0xFF111625.toInt() else 0xFFFFFFFF.toInt()
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(340))
                onSliceSelectedListener = { slice, _ ->
                    if (slice != null && (slice.label == "Others" || slice.bundledSlices.isNotEmpty())) {
                        showOthersBreakdownDialog(slice, totalSecsAllModal.toDouble())
                    }
                }
            }

            val slicesList = ArrayList<SubjectPieChartView.PieSlice>()
            for ((subj, secs) in activeSubjectsSorted) {
                slicesList.add(SubjectPieChartView.PieSlice(subj.name, "", secs.toDouble(), subj.colorHex))
            }

            if (slicesList.isNotEmpty()) {
                largePieView.setData(slicesList)
                topChartCard.addView(largePieView)
            } else {
                topChartCard.addView(TextView(host).apply {
                    text = "No subject activity recorded for this period"
                    setTextColor(themeCoordinator.textColor)
                    textSize = 15f
                    gravity = Gravity.CENTER
                    setPadding(0, dp(30), 0, dp(30))
                })
            }

            scrollContent.addView(topChartCard)

            val (daySessions, _) = if (currentPeriod == SubjectTagManager.SubjectStatsPeriod.TODAY) statsEngine.dayBlocks(currentDateKey) else emptyList<BlockInfo>() to emptyList<BlockInfo>()
            val subjectBreakDurations = if (currentPeriod == SubjectTagManager.SubjectStatsPeriod.TODAY) SubjectTagManager.getSubjectBreakDurationsForDate(host, currentDateKey) else emptyMap()

            if (slicesList.isEmpty()) {
                val emptyCard = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    background = themeCoordinator.createCardBackground()
                    setPadding(dp(20), dp(24), dp(20), dp(24))
                    gravity = Gravity.CENTER
                }
                emptyCard.addView(TextView(host).apply {
                    text = "No Subject Sessions"
                    setTextColor(themeCoordinator.textColor)
                    textSize = 15f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                })
                emptyCard.addView(TextView(host).apply {
                    text = "No study time with subject tags recorded for this period."
                    setTextColor(themeCoordinator.textColor)
                    alpha = 0.6f
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, 0)
                })
                scrollContent.addView(emptyCard)
            } else {
                for (subjPair in activeSubjectsSorted) {
                    val (subj, secs) = subjPair
                    val subjColor = try { Color.parseColor(subj.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }

                    val subjCard = LinearLayout(host).apply {
                        orientation = LinearLayout.VERTICAL
                        background = themeCoordinator.createCardBackground()
                        setPadding(dp(18), dp(16), dp(18), dp(16))
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(12)) }
                    }

                    val headerRowSubj = LinearLayout(host).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }

                    val colorCircle = FrameLayout(host).apply {
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(subjColor) }
                        layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply { setMargins(0, 0, dp(10), 0) }
                    }

                    headerRowSubj.addView(colorCircle)
                    headerRowSubj.addView(TextView(host).apply {
                        text = subj.name
                        setTextColor(themeCoordinator.textColor)
                        textSize = 17f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })

                    val pct = if (totalSecsAllModal > 0) ((secs.toDouble() / totalSecsAllModal.toDouble()) * 100).toInt() else 0
                    headerRowSubj.addView(TextView(host).apply {
                        text = "$pct% Share"
                        setTextColor(themeCoordinator.primaryColor)
                        textSize = 13f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    })

                    subjCard.addView(headerRowSubj)

                    if (subj.weeklyTargetHours > 0f) {
                        val targetSecs = (subj.weeklyTargetHours * 3600f).toLong()
                        val weekSecs = if (currentPeriod == SubjectTagManager.SubjectStatsPeriod.WEEK) {
                            secs
                        } else {
                            val thisWeekDates = SubjectTagManager.getDatesForWeek(WeekHelper.mondayOf(Calendar.getInstance()))
                            val weekMap = statsEngine.getSubjectBreakdownForDates(thisWeekDates)
                            weekMap[subj.id]?.second ?: 0L
                        }
                        val quotaPct = ((weekSecs.toDouble() / targetSecs.toDouble()) * 100.0).toInt()
                        val isReached = quotaPct >= 100

                        val quotaTag = TextView(host).apply {
                            text = if (isReached) {
                                "This Week's Goal: Target Reached! ${String.format(Locale.US, "%.1f", weekSecs / 3600f)}h / ${String.format(Locale.US, "%.1f", subj.weeklyTargetHours)}h ($quotaPct%)"
                            } else {
                                "This Week's Goal: ${String.format(Locale.US, "%.1f", weekSecs / 3600f)}h / ${String.format(Locale.US, "%.1f", subj.weeklyTargetHours)}h ($quotaPct%)"
                            }
                            setTextColor(if (isReached) Color.parseColor("#10B981") else themeCoordinator.primaryColor)
                            textSize = 12f
                            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                            setPadding(0, dp(6), 0, 0)
                        }
                        subjCard.addView(quotaTag)
                    }

                    if (subj.subTopics.isNotEmpty()) {
                        val studyTotals = when (currentPeriod) {
                            SubjectTagManager.SubjectStatsPeriod.TODAY -> {
                                SubjectTagManager.getDailySubTopicDurations(host, subj.id, currentDateKey)
                            }
                            SubjectTagManager.SubjectStatsPeriod.WEEK -> {
                                val weekDates = SubjectTagManager.getDatesForWeek(currentWeekMonday)
                                val agg = mutableMapOf<String, Long>()
                                for (d in weekDates) {
                                    val dMap = SubjectTagManager.getDailySubTopicDurations(host, subj.id, d)
                                    for ((t, s) in dMap) agg[t] = (agg[t] ?: 0L) + s
                                }
                                agg
                            }
                            SubjectTagManager.SubjectStatsPeriod.MONTH -> {
                                val monthDates = SubjectTagManager.getDatesForMonth(currentMonthCal.get(Calendar.YEAR), currentMonthCal.get(Calendar.MONTH))
                                val agg = mutableMapOf<String, Long>()
                                for (d in monthDates) {
                                    val dMap = SubjectTagManager.getDailySubTopicDurations(host, subj.id, d)
                                    for ((t, s) in dMap) agg[t] = (agg[t] ?: 0L) + s
                                }
                                agg
                            }
                            SubjectTagManager.SubjectStatsPeriod.ALL_TIME -> {
                                SubjectTagManager.getSubTopicStudyTotals(host, subj.id)
                            }
                        }
                        val chaptersWithTime = subj.subTopics.map { topic ->
                            val tSecs = studyTotals[topic] ?: 0L
                            if (tSecs > 0L) {
                                val tm = tSecs / 60L
                                val ts = tSecs % 60L
                                val tStr = if (tm > 0) "${tm}m" else "${ts}s"
                                "$topic ($tStr)"
                            } else {
                                topic
                            }
                        }
                        val subTopicsLabel = TextView(host).apply {
                            text = "Chapters / Topics: " + chaptersWithTime.joinToString(", ")
                            setTextColor(themeCoordinator.textColor)
                            alpha = 0.7f
                            textSize = 12f
                            setPadding(0, dp(4), 0, 0)
                        }
                        subjCard.addView(subTopicsLabel)
                    }

                    val hrs = secs / 3600L
                    val mins = (secs % 3600L) / 60L
                    val focusTimeStr = if (hrs > 0) "${hrs}h ${mins}m" else "${mins}m"

                    val bSecs = subjectBreakDurations[subj.id] ?: 0L
                    val bHrs = bSecs / 3600L
                    val bMins = (bSecs % 3600L) / 60L
                    val breakTimeStr = if (bHrs > 0) "${bHrs}h ${bMins}m" else "${bMins}m"

                    val timingStr = if (currentPeriod == SubjectTagManager.SubjectStatsPeriod.TODAY) {
                        val matchedSessions = daySessions.filter {
                            (it.subjectId != null && it.subjectId == subj.id) ||
                                (it.subjectId == null && subj.id == "general")
                        }
                        val validMatchedSessions = matchedSessions.filter { it.secs >= 60L }
                        if (validMatchedSessions.isNotEmpty()) {
                            val firstMs = validMatchedSessions.minOf { it.startMs }
                            val lastMs = validMatchedSessions.maxOf { it.endMs }
                            "${TimeFormat.formatWallClock(host, firstMs)} \u2013 ${TimeFormat.formatWallClock(host, lastMs)}"
                        } else "N/A"
                    } else {
                        "Period Total"
                    }

                    val detailsText = TextView(host).apply {
                        text = if (currentPeriod == SubjectTagManager.SubjectStatsPeriod.TODAY) {
                            "Study Duration: $focusTimeStr\nBreak Duration: $breakTimeStr\nTime Window: $timingStr"
                        } else {
                            "Total Study Time: $focusTimeStr"
                        }
                        setTextColor(themeCoordinator.textColor)
                        alpha = 0.75f
                        textSize = 13.5f
                        setLineSpacing(dp(4).toFloat(), 1.1f)
                        setPadding(0, dp(10), 0, 0)
                    }
                    subjCard.addView(detailsText)

                    scrollContent.addView(subjCard)
                }
            }
        }

        fun renderPeriodTabs() {
            periodTabsRow.removeAllViews()
            val periods = SubjectTagManager.SubjectStatsPeriod.values()
            for (p in periods) {
                val isSelected = (p == currentPeriod)
                val tabBtn = TextView(host).apply {
                    text = p.displayName
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (isSelected) Color.WHITE else themeCoordinator.textColor)
                    setPadding(dp(14), dp(7), dp(14), dp(7))
                    background = if (isSelected) {
                        GradientDrawable().apply {
                            cornerRadius = dp(16).toFloat()
                            setColor(themeCoordinator.primaryColor)
                        }
                    } else {
                        themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 25), 16f)
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, dp(8), 0) }
                    setOnClickListener {
                        if (currentPeriod != p) {
                            HapticFeedbackHelper.performMicroHapticTick(host, this)
                            currentPeriod = p
                            renderPeriodTabs()
                            updateDateView()
                        }
                    }
                }
                periodTabsRow.addView(tabBtn)
            }
        }
        renderPeriodTabs()

        prevBtn.setOnClickListener {
            when (currentPeriod) {
                SubjectTagManager.SubjectStatsPeriod.TODAY -> {
                    val cal = Calendar.getInstance().apply { time = try { sdfKey.parse(currentDateKey) } catch (_: Exception) { Date() } ?: Date() }
                    cal.add(Calendar.DAY_OF_YEAR, -1)
                    currentDateKey = sdfKey.format(cal.time)
                }
                SubjectTagManager.SubjectStatsPeriod.WEEK -> {
                    currentWeekMonday.add(Calendar.WEEK_OF_YEAR, -1)
                }
                SubjectTagManager.SubjectStatsPeriod.MONTH -> {
                    currentMonthCal.add(Calendar.MONTH, -1)
                }
                SubjectTagManager.SubjectStatsPeriod.ALL_TIME -> {}
            }
            updateDateView()
        }

        nextBtn.setOnClickListener {
            when (currentPeriod) {
                SubjectTagManager.SubjectStatsPeriod.TODAY -> {
                    val cal = Calendar.getInstance().apply { time = try { sdfKey.parse(currentDateKey) } catch (_: Exception) { Date() } ?: Date() }
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                    val newKey = sdfKey.format(cal.time)
                    if (newKey <= todayKey) {
                        currentDateKey = newKey
                    }
                }
                SubjectTagManager.SubjectStatsPeriod.WEEK -> {
                    val nextW = currentWeekMonday.clone() as Calendar
                    nextW.add(Calendar.WEEK_OF_YEAR, 1)
                    if (nextW.timeInMillis <= WeekHelper.mondayOf(Calendar.getInstance()).timeInMillis) {
                        currentWeekMonday = nextW
                    }
                }
                SubjectTagManager.SubjectStatsPeriod.MONTH -> {
                    val nowCal = Calendar.getInstance()
                    val nextM = currentMonthCal.clone() as Calendar
                    nextM.add(Calendar.MONTH, 1)
                    if (nextM.get(Calendar.YEAR) < nowCal.get(Calendar.YEAR) || (nextM.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR) && nextM.get(Calendar.MONTH) <= nowCal.get(Calendar.MONTH))) {
                        currentMonthCal = nextM
                    }
                }
                SubjectTagManager.SubjectStatsPeriod.ALL_TIME -> {}
            }
            updateDateView()
        }

        dateTitleBtn.setOnClickListener {
            if (currentPeriod == SubjectTagManager.SubjectStatsPeriod.TODAY) {
                val cal = Calendar.getInstance().apply { time = try { sdfKey.parse(currentDateKey) } catch (_: Exception) { Date() } ?: Date() }
                DatePickerDialog(host, { _, y: Int, m: Int, d: Int ->
                    val selCal = Calendar.getInstance().apply {
                        set(Calendar.YEAR, y)
                        set(Calendar.MONTH, m)
                        set(Calendar.DAY_OF_MONTH, d)
                    }
                    val selKey = sdfKey.format(selCal.time)
                    if (selKey <= todayKey) {
                        currentDateKey = selKey
                        updateDateView()
                    }
                }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
            }
        }

        updateDateView()
        dialog.setContentView(rootContainer)
        dialog.setOnShowListener {
            dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            dialog.window?.decorView?.setPadding(0, 0, 0, 0)
        }
        dialog.setOnDismissListener {
            for (i in 0 until rootContainer.childCount) {
                (rootContainer.getChildAt(i) as? LiveWallpaperView)?.release()
            }
        }
        dialog.show()
    }

    fun showOthersBreakdownDialog(othersSlice: SubjectPieChartView.PieSlice, totalVal: Double) {
        try {
            val dialog = Dialog(host)
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

            val container = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createDialogBackground(28f)
                setPadding(dp(22), dp(20), dp(22), dp(20))
                layoutParams = LinearLayout.LayoutParams(
                    (host.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(440)),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val headerRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(10))
            }
            headerRow.addView(TextView(host).apply {
                text = "📂 Others Breakdown"
                setTextColor(themeCoordinator.textColor)
                textSize = 18f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            val closeBtn = TextView(host).apply {
                text = "✕"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.6f
                textSize = 18f
                setPadding(dp(8), dp(4), dp(8), dp(4))
                setOnClickListener { dialog.dismiss() }
            }
            headerRow.addView(closeBtn)
            container.addView(headerRow)

            val bundled = othersSlice.bundledSlices.sortedByDescending { it.value }
            val othersTotalSecs = othersSlice.value.toLong()
            val overallPct = if (totalVal > 0) Math.round((othersSlice.value / totalVal) * 100).toInt() else 0

            val totalFormatted = formatShortDur(othersTotalSecs, showHoursAndMinutes = true)

            val summaryCard = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 30), 14f)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(14)) }
            }
            summaryCard.addView(TextView(host).apply {
                text = "${bundled.size} bundled subjects • $totalFormatted ($overallPct% of total study time)"
                setTextColor(themeCoordinator.primaryColor)
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            container.addView(summaryCard)

            val scrollView = ScrollView(host).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(260))
            }
            val listContainer = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }

            for (item in bundled) {
                val itemSecs = item.value.toLong()
                val itemDurStr = formatShortDur(itemSecs, showHoursAndMinutes = true)
                val pctOfTotal = if (totalVal > 0) ((item.value / totalVal) * 100).toInt() else 0
                val itemColor = try { Color.parseColor(item.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }

                val rowCard = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        setColor(tintedColor(themeCoordinator.textColor, 15))
                        cornerRadius = dp(12).toFloat()
                    }
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(8)) }
                }

                val rowTop = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val colorCircle = View(host).apply {
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(itemColor) }
                    layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply { setMargins(0, 0, dp(8), 0) }
                }
                rowTop.addView(colorCircle)

                rowTop.addView(TextView(host).apply {
                    text = item.label
                    setTextColor(themeCoordinator.textColor)
                    textSize = 14.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })

                rowTop.addView(TextView(host).apply {
                    text = "$itemDurStr ($pctOfTotal%)"
                    setTextColor(themeCoordinator.primaryColor)
                    textSize = 13.5f
                    typeface = Typeface.MONOSPACE
                })
                rowCard.addView(rowTop)

                val barTrack = View(host).apply {
                    val barWidthPct = if (othersSlice.value > 0) (item.value / othersSlice.value).toFloat() else 0f
                    background = GradientDrawable().apply {
                        setColor(tintedColor(itemColor, 80))
                        cornerRadius = dp(4).toFloat()
                    }
                    layoutParams = LinearLayout.LayoutParams((host.resources.displayMetrics.widthPixels * 0.70f * barWidthPct).toInt().coerceAtLeast(dp(12)), dp(5)).apply { setMargins(0, dp(8), 0, 0) }
                }
                rowCard.addView(barTrack)

                listContainer.addView(rowCard)
            }

            scrollView.addView(listContainer)
            container.addView(scrollView)

            dialog.setContentView(container)
            dialog.show()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun showSubjectSliceBreakdownDialog(
        slice: SubjectPieChartView.PieSlice,
        totalVal: Double,
        period: SubjectTagManager.SubjectStatsPeriod
    ) {
        try {
            val dialog = Dialog(host)
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

            val container = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createDialogBackground(28f)
                setPadding(dp(22), dp(20), dp(22), dp(20))
                layoutParams = LinearLayout.LayoutParams(
                    (host.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(440)),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val headerRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(10))
            }
            val sliceColor = try { Color.parseColor(slice.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
            val colorCircle = FrameLayout(host).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(sliceColor) }
                layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply { setMargins(0, 0, dp(8), 0) }
            }
            headerRow.addView(colorCircle)
            headerRow.addView(TextView(host).apply {
                text = slice.label
                setTextColor(themeCoordinator.textColor)
                textSize = 18f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            val closeBtn = TextView(host).apply {
                text = "✕"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.6f
                textSize = 18f
                setPadding(dp(8), dp(4), dp(8), dp(4))
                setOnClickListener { dialog.dismiss() }
            }
            headerRow.addView(closeBtn)
            container.addView(headerRow)

            val totalSecs = slice.value.toLong()
            val overallPct = if (totalVal > 0) Math.round((slice.value / totalVal) * 100).toInt() else 0
            val totalFormatted = formatShortDur(totalSecs, showHoursAndMinutes = false)

            val summaryCard = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createGlassChip(tintedColor(sliceColor, 35), 14f)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(14)) }
            }
            summaryCard.addView(TextView(host).apply {
                text = "$totalFormatted ($overallPct% of ${period.displayName.lowercase()} study time)"
                setTextColor(sliceColor)
                textSize = 14f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            summaryCard.addView(TextView(host).apply {
                text = "Active Tracking Period: ${period.displayName}"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.65f
                textSize = 11.5f
                setPadding(0, dp(2), 0, 0)
            })
            container.addView(summaryCard)

            val analyticsBtn = TextView(host).apply {
                text = "Open Full Subject Analytics"
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                val analyticsTextColor = ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor)
                setTextColor(analyticsTextColor)
                ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_chevron_right, analyticsTextColor, sizeDp = 15, padDp = 4)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(themeCoordinator.primaryColor)
                }
                setPadding(dp(16), dp(10), dp(16), dp(10))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(4), 0, 0)
                }
                setOnClickListener {
                    dialog.dismiss()
                    showPieChartDetailsModal(initialPeriod = period)
                }
            }
            container.addView(analyticsBtn)

            dialog.setContentView(container)
            dialog.show()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun formatShortDur(secs: Long, showHoursAndMinutes: Boolean): String {
        val h = secs / 3600
        val m = (secs % 3600) / 60
        return when {
            h > 0 && (showHoursAndMinutes || m > 0) -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            m > 0 -> "${m}m"
            else -> "<1m"
        }
    }
}
