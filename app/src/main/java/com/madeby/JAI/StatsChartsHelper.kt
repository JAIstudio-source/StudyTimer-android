package com.madeby.JAI

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Focus trend bar chart & subject breakdown pie chart cards extracted from [StatsPanelBuilder].
 */
internal class StatsChartsHelper(
    private val host: MainActivity
) {

    private val themeCoordinator get() = host.themeCoordinator
    private val sharedPrefs get() = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
    private val statsEngine get() = StatsEngine(host)

    private fun dp(v: Int): Int = UiStyleUtils.dp(host, v)
    private fun tintedColor(color: Int, alpha: Int): Int = UiStyleUtils.tintedColor(color, alpha)

    fun populateFocusTrendChartCard(
        chartCard: LinearLayout,
        snap: StatsSnapshot,
        todayStr: String,
        sdf: SimpleDateFormat
    ): () -> Unit {
        val chipRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 0)
        }
        val filterLabels = listOf(host.getString(R.string.filter_7d), host.getString(R.string.filter_30d), host.getString(R.string.filter_all))
        val filterValues = listOf(7, 30, -1)
        val chipViews = ArrayList<TextView>()

        val chartContainer = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }

        lateinit var buildChartFn: (Int) -> Unit

        fun refreshChipStyles() {
            for (idx in filterValues.indices) {
                val isActive = host.selectedDaysFilter == filterValues[idx]
                val chip = chipViews.getOrNull(idx) ?: continue
                chip.setTextColor(if (isActive) themeCoordinator.primaryColor else themeCoordinator.textColor)
                chip.alpha = if (isActive) 1f else 0.65f
                chip.typeface = themeCoordinator.getAppTypeface(isBold = isActive)
                chip.background = if (isActive) themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 110), 20f) else null
            }
        }

        for (idx in filterLabels.indices) {
            val isActive = host.selectedDaysFilter == filterValues[idx]
            val chip = TextView(host).apply {
                text = filterLabels[idx]
                textSize = 12.5f
                setPadding(dp(14), dp(6), dp(14), dp(6))
                setTextColor(if (isActive) themeCoordinator.primaryColor else themeCoordinator.textColor)
                alpha = if (isActive) 1f else 0.65f
                typeface = themeCoordinator.getAppTypeface(isBold = isActive)
                background = if (isActive) themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 110), 20f) else null
                setOnClickListener {
                    if (host.selectedDaysFilter != filterValues[idx]) {
                        host.selectedDaysFilter = filterValues[idx]
                        sharedPrefs.edit().putInt("selected_days_filter", host.selectedDaysFilter).apply()
                        refreshChipStyles()
                        buildChartFn(host.selectedDaysFilter)
                    }
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, dp(6), 0) }
            }
            chipViews.add(chip)
            chipRow.addView(chip)
        }

        val chartHeaderRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        chartHeaderRow.addView(TextView(host).apply {
            text = "FOCUS TREND"
            setTextColor(themeCoordinator.primaryColor)
            textSize = 11f
            letterSpacing = 0.18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        chartHeaderRow.addView(chipRow)
        chartCard.addView(chartHeaderRow)

        chartCard.addView(TextView(host).apply {
            text = "Daily target: ${host.formatGoalLabel(host.dailyGoalSecs())} \u00B7 Tap any day to inspect"
            setTextColor(themeCoordinator.textColor)
            alpha = 0.55f
            textSize = 11.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(2), 0, dp(2), dp(10))
        })

        chartCard.addView(chartContainer)

        fun buildChart(daysLimit: Int) {
            chartContainer.removeAllViews()

            if (daysLimit == 7) {
                val displaySdf = SimpleDateFormat("dd MMM", Locale.getDefault())
                val weekdayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                val cal = Calendar.getInstance()
                val mondayOffset = WeekHelper.mondayOffset(cal)
                val weekData = ArrayList<Pair<String, String>>()
                var maxScaleFound = 1L

                for (i in 0..6) {
                    val c = Calendar.getInstance(); c.add(Calendar.DAY_OF_YEAR, -mondayOffset + i)
                    val dStr = sdf.format(c.time)
                    weekData.add(Pair(dStr, "${weekdayNames[i]} ${displaySdf.format(c.time)}"))
                    val f = snap.dayFocus[dStr] ?: 0L
                    val g = host.resolveGoalFor(dStr)
                    if (f > maxScaleFound) maxScaleFound = f
                    if (g > maxScaleFound) maxScaleFound = g
                }
                val scale = if (maxScaleFound <= 0L) 3600L else Math.ceil(maxScaleFound.toDouble() / 3600.0).toLong() * 3600L

                for ((dStr, label) in weekData) {
                    val f = snap.dayFocus[dStr] ?: 0L
                    val isToday = dStr == todayStr
                    val dayGoalSecs = host.resolveGoalFor(dStr)
                    val dayGoalRatio = (dayGoalSecs.toFloat() / scale.toFloat()).coerceIn(0f, 1f)
                    val row = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3), 0, dp(3)) }
                    row.addView(TextView(host).apply {
                        text = label
                        setTextColor(if (isToday) themeCoordinator.primaryColor else themeCoordinator.textColor)
                        textSize = 13f
                        typeface = Typeface.create("sans-serif-medium", if (isToday) Typeface.BOLD else Typeface.NORMAL)
                        layoutParams = LinearLayout.LayoutParams(dp(110), LinearLayout.LayoutParams.WRAP_CONTENT)
                    })
                    row.addView(host.BarTrackView(
                        ratio = if (scale > 0L) f.toFloat() / scale.toFloat() else 0f,
                        goalRatio = dayGoalRatio,
                        trackColor = tintedColor(themeCoordinator.textColor, 26),
                        fillStart = themeCoordinator.primaryColor,
                        fillEnd = host.darkenColor(themeCoordinator.primaryColor, 0.15f),
                        isToday = isToday,
                        barHeight = dp(16)
                    ).apply { layoutParams = LinearLayout.LayoutParams(0, dp(16), 1f).apply { setMargins(dp(6), 0, dp(8), 0) } })
                    row.addView(TextView(host).apply {
                        text = host.getString(R.string.duration_h_m, f / 3600, (f % 3600) / 60)
                        setTextColor(if (isToday) themeCoordinator.primaryColor else themeCoordinator.textColor)
                        textSize = 13f
                        typeface = Typeface.MONOSPACE
                        alpha = if (isToday) 1f else 0.85f
                    })
                    row.setOnClickListener { host.showDayDialog(dStr, label) }
                    chartContainer.addView(row)
                }
            } else if (daysLimit == 30) {
                val labelSdf = SimpleDateFormat("d MMM", Locale.getDefault())
                val todayCal = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }

                val earliestActiveDate = snap.dayFocus.filter { it.value > 0L }.keys.minOrNull()
                val storedFirstDate = sharedPrefs.getString("first_study_session_date", null)
                val effectiveFirstDateStr = when {
                    earliestActiveDate != null && storedFirstDate != null -> if (earliestActiveDate < storedFirstDate) earliestActiveDate else storedFirstDate
                    earliestActiveDate != null -> earliestActiveDate
                    else -> storedFirstDate
                }

                if (effectiveFirstDateStr != null && storedFirstDate != effectiveFirstDateStr) {
                    sharedPrefs.edit().putString("first_study_session_date", effectiveFirstDateStr).apply()
                }

                val firstSessionCal = if (effectiveFirstDateStr != null) {
                    try {
                        val d = sdf.parse(effectiveFirstDateStr)
                        if (d != null) {
                            Calendar.getInstance().apply {
                                time = d
                                set(Calendar.HOUR_OF_DAY, 0)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }
                        } else null
                    } catch (_: Exception) { null }
                } else null

                val baseFirstCal = firstSessionCal ?: (todayCal.clone() as Calendar)
                val diffDays = (((todayCal.timeInMillis - baseFirstCal.timeInMillis) / (24 * 60 * 60 * 1000L)).toInt()).coerceAtLeast(0)

                val startDateCal = if (diffDays < 30) {
                    baseFirstCal.clone() as Calendar
                } else {
                    (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -29) }
                }

                val thirtyDaysList = ArrayList<Calendar>()
                for (offset in 0 until 30) {
                    val c = startDateCal.clone() as Calendar
                    c.add(Calendar.DAY_OF_YEAR, offset)
                    thirtyDaysList.add(c)
                }

                var maxScaleFound = 1L
                for (c in thirtyDaysList) {
                    val dStr = sdf.format(c.time)
                    val f = snap.dayFocus[dStr] ?: 0L
                    val g = host.resolveGoalFor(dStr)
                    if (f > maxScaleFound) maxScaleFound = f
                    if (g > maxScaleFound) maxScaleFound = g
                }
                val scale = if (maxScaleFound <= 0L) 3600L else Math.ceil(maxScaleFound.toDouble() / 3600.0).toLong() * 3600L

                for (idx in thirtyDaysList.indices) {
                    val c = thirtyDaysList[idx]
                    val dStr = sdf.format(c.time)
                    val isToday = dStr == todayStr
                    val isFuture = c.timeInMillis > todayCal.timeInMillis
                    val f = if (isFuture) 0L else (snap.dayFocus[dStr] ?: 0L)
                    val dayGoalSecs = host.resolveGoalFor(dStr)
                    val dayGoalRatio = if (isFuture) -1f else (dayGoalSecs.toFloat() / scale.toFloat()).coerceIn(0f, 1f)
                    val row = LinearLayout(host).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(2), 0, dp(2))
                        if (isFuture) alpha = 0.4f
                    }
                    row.addView(TextView(host).apply {
                        text = labelSdf.format(c.time)
                        setTextColor(if (isToday) themeCoordinator.primaryColor else themeCoordinator.textColor)
                        textSize = 12f
                        typeface = Typeface.create("sans-serif-medium", if (isToday) Typeface.BOLD else Typeface.NORMAL)
                        layoutParams = LinearLayout.LayoutParams(dp(55), LinearLayout.LayoutParams.WRAP_CONTENT)
                    })
                    row.addView(host.BarTrackView(
                        ratio = if (scale > 0L && !isFuture) f.toFloat() / scale.toFloat() else 0f,
                        goalRatio = dayGoalRatio,
                        trackColor = tintedColor(themeCoordinator.textColor, 26),
                        fillStart = themeCoordinator.primaryColor,
                        fillEnd = host.darkenColor(themeCoordinator.primaryColor, 0.15f),
                        isToday = isToday,
                        barHeight = dp(13)
                    ).apply { layoutParams = LinearLayout.LayoutParams(0, dp(13), 1f).apply { setMargins(dp(4), 0, dp(6), 0) } })
                    row.addView(TextView(host).apply {
                        text = if (isFuture) "--" else host.getString(R.string.duration_h_m, f / 3600, (f % 3600) / 60)
                        setTextColor(if (isToday) themeCoordinator.primaryColor else themeCoordinator.textColor)
                        textSize = 12f
                        typeface = Typeface.MONOSPACE
                        alpha = if (isToday) 1f else if (isFuture) 0.5f else 0.85f
                    })
                    if (!isFuture) {
                        row.setOnClickListener { host.showDayDialog(dStr, labelSdf.format(c.time)) }
                    } else {
                        row.setOnClickListener {
                            AppToast.show(host, "Day ${idx + 1} of your 30-day challenge! Complete previous days to reach it.")
                        }
                    }
                    chartContainer.addView(row)
                }
            } else {
                var maxM = 1L
                for (mb in snap.monthBuckets) if (mb.focus > maxM) maxM = mb.focus
                val scale = if (maxM <= 0L) 3600L else Math.ceil(maxM.toDouble() / 3600.0).toLong() * 3600L

                for (mb in snap.monthBuckets) {
                    val mSecs = mb.focus
                    val row = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3), 0, dp(3)) }
                    row.addView(TextView(host).apply { text = mb.label; setTextColor(themeCoordinator.textColor); textSize = 13f; layoutParams = LinearLayout.LayoutParams(dp(75), LinearLayout.LayoutParams.WRAP_CONTENT) })
                    row.addView(host.BarTrackView(
                        ratio = if (scale > 0L) mSecs.toFloat() / scale.toFloat() else 0f,
                        goalRatio = -1f,
                        trackColor = tintedColor(themeCoordinator.textColor, 26),
                        fillStart = themeCoordinator.primaryColor,
                        fillEnd = host.darkenColor(themeCoordinator.primaryColor, 0.15f),
                        isToday = false,
                        barHeight = dp(14)
                    ).apply { layoutParams = LinearLayout.LayoutParams(0, dp(14), 1f).apply { setMargins(dp(6), 0, dp(8), 0) } })
                    row.addView(TextView(host).apply { text = host.getString(R.string.duration_h_m, mSecs / 3600, (mSecs % 3600) / 60); setTextColor(themeCoordinator.textColor); textSize = 13f; typeface = Typeface.MONOSPACE; alpha = 0.85f })
                    row.setOnClickListener { host.showMonthDialog(mb.label, mSecs, mb.breakSecs) }
                    chartContainer.addView(row)
                }
            }
        }

        buildChartFn = { buildChart(it) }
        buildChart(host.selectedDaysFilter)
        return { buildChart(host.selectedDaysFilter) }
    }

    fun buildSubjectBreakdownPieCard(todayStr: String): LinearLayout {
        val pieCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, dp(14)) }
        }

        val pieHeaderRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }

        pieHeaderRow.addView(TextView(host).apply {
            text = "SUBJECT BREAKDOWN"
            setTextColor(themeCoordinator.primaryColor)
            textSize = 11f
            letterSpacing = 0.18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        val tapDetailsBtn = TextView(host).apply {
            text = "View Details >"
            setTextColor(if (themeCoordinator.isDarkMode()) Color.WHITE else 0xFF0F172A.toInt())
            textSize = 11.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            minHeight = 0
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = if (themeCoordinator.isDarkMode()) {
                themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 14f)
            } else {
                GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(0xFFF1F5F9.toInt())
                    setStroke(dp(1), 0xFFCBD5E1.toInt())
                }
            }
            setOnClickListener { host.showPieChartDetailsModal(initialPeriod = StatsPanelBuilder.activePiePeriod) }
        }

        pieHeaderRow.addView(tapDetailsBtn)
        pieCard.addView(pieHeaderRow)

        val pieContentContainer = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        pieCard.addView(pieContentContainer)
        populatePieChartContent(pieContentContainer, todayStr)
        return pieCard
    }

    private fun populatePieChartContent(container: LinearLayout, todayStr: String) {
        container.removeAllViews()

        val subjectMap = when (StatsPanelBuilder.activePiePeriod) {
            SubjectTagManager.SubjectStatsPeriod.TODAY -> {
                val (allDaySessions, _) = host.dayBlocks(todayStr)
                val map = LinkedHashMap<String, Pair<SubjectTag, Long>>()
                for (s in allDaySessions) {
                    val subId = s.subjectId ?: "general"
                    val subj = SubjectTagManager.resolveSubject(host, subId, s.subjectName, s.subjectColor)
                    val currentSecs = map[subj.id]?.second ?: 0L
                    map[subj.id] = subj to (currentSecs + s.secs)
                }
                if (map.isEmpty()) {
                    val legacy = SubjectTagManager.getSubjectDurationsForDate(host, todayStr)
                    for ((subId, secs) in legacy) {
                        val subj = SubjectTagManager.resolveSubject(host, subId)
                        val currentSecs = map[subj.id]?.second ?: 0L
                        map[subj.id] = subj to (currentSecs + secs)
                    }
                }
                val prefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                val timerState = prefs.getString("timerState", "IDLE") ?: "IDLE"
                val todayFocusSecs = FocusTimeProvider.getTodayFocusSeconds(host)
                val sumRecorded = map.values.sumOf { it.second }
                if (todayFocusSecs > sumRecorded) {
                    val diff = todayFocusSecs - sumRecorded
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
                statsEngine.getSubjectBreakdownForDates(SubjectTagManager.getDatesForWeek())
            }
            SubjectTagManager.SubjectStatsPeriod.MONTH -> {
                val cal = Calendar.getInstance()
                statsEngine.getSubjectBreakdownForDates(SubjectTagManager.getDatesForMonth(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH)))
            }
            SubjectTagManager.SubjectStatsPeriod.ALL_TIME -> {
                statsEngine.getAllTimeSubjectBreakdown()
            }
        }

        val totalSecsAll = subjectMap.values.sumOf { it.second }
        val sortedSubjects = subjectMap.values
            .filter { it.second > 0L }
            .sortedByDescending { it.second }

        if (sortedSubjects.isEmpty() || totalSecsAll < 60L) {
            val emptyBox = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(24), 0, dp(24))
            }
            emptyBox.addView(TextView(host).apply {
                text = "No Study Time (${StatsPanelBuilder.activePiePeriod.displayName})"
                setTextColor(themeCoordinator.textColor)
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
            })
            emptyBox.addView(TextView(host).apply {
                text = "Study sessions tagged with subjects will automatically show here."
                setTextColor(themeCoordinator.textColor)
                alpha = 0.55f
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            })
            container.addView(emptyBox)
        } else {
            val slicesList = ArrayList<SubjectPieChartView.PieSlice>()
            for ((subj, secs) in sortedSubjects) {
                slicesList.add(SubjectPieChartView.PieSlice(subj.name, "", secs.toDouble(), subj.colorHex))
            }

            val isDonut = sharedPrefs.safeBoolean("use_donut_chart", true)
            val pieView = SubjectPieChartView(host).apply {
                tag = "overview_pie_chart"
                primaryColor = themeCoordinator.primaryColor
                textColor = themeCoordinator.textColor
                isDonutMode = isDonut
                boxColor = if (themeCoordinator.isDarkMode()) 0xFF111625.toInt() else 0xFFFFFFFF.toInt()
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(340))
            }
            pieView.setData(slicesList, preserveSelection = true)
            container.addView(pieView)
        }
    }
}
