package com.madeby.JAI

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import java.util.Calendar
import java.util.Date

/**
 * Live 1-second UI updater for Planner goal rows, Insights Overview (Today's Focus card + Pie Chart),
 * and Exam Countdowns extracted from [MainActivity].
 */
internal class MainStatsLiveUpdater(private val host: MainActivity) {

    private val themeCoordinator get() = host.themeCoordinator
    private fun dp(v: Float): Int = UiStyleUtils.dp(host, v)
    private fun tintedColor(color: Int, alpha: Int): Int = UiStyleUtils.tintedColor(color, alpha)

    fun updateStatsLiveViews() {
        if (host.currentPanel != AppPanel.STATS && host.currentPanel != AppPanel.PLANNER) return
        val statsContainer = host.panelContainer
        val snap = host.computeStatsSnapshot()
        val todayStr = host.cachedTodayStr.ifEmpty { host.dateKeyFmt.format(Date()) }

        if (host.currentPanel == AppPanel.PLANNER || host.currentStatsTab == AppStatsTab.PLANNER) {
            val dailySubjectDurations = SubjectTagManager.getSubjectDurationsForDate(host, todayStr)
            val dailyGoalDurations = PlannerHistoryManager.getDailyGoalDurations(host, todayStr)
            val dailySubTopicDurations = mutableMapOf<String, Map<String, Long>>()
            val goalsJson = host.appPrefs.getString("session_goals_json", "[]") ?: "[]"
            val goalsList = host.loadSessionGoalsFromJson(goalsJson)
            val todayCal = Calendar.getInstance()
            val scheduledTodayGoals = goalsList.filter { PlannerHistoryManager.isGoalScheduledOnDay(it.scheduledDays, todayCal) }

            for (g in scheduledTodayGoals) {
                val subId = g.subjectId
                if (!subId.isNullOrBlank() && subId != "all" && !dailySubTopicDurations.containsKey(subId)) {
                    dailySubTopicDurations[subId] = SubjectTagManager.getDailySubTopicDurations(host, subId, todayStr)
                }
            }
            val progressMap = PlannerHistoryManager.calculateGoalProgress(
                scheduledTodayGoals, snap.todayFocus, dailySubjectDurations, dailyGoalDurations, dailySubTopicDurations
            )

            val trulyAchievedIds = mutableSetOf<String>()
            for (goal in scheduledTodayGoals) {
                val prog = progressMap[goal.id]
                val targetMins = goal.targetMinutes
                val actualMins = prog?.actualMinutes ?: 0
                if (goal.completed || (targetMins > 0 && actualMins >= targetMins)) {
                    trulyAchievedIds.add(goal.id)
                }
            }
            val completedCount = scheduledTodayGoals.count { trulyAchievedIds.contains(it.id) }
            val totalCount = scheduledTodayGoals.size
            val progressPct = if (totalCount > 0) (completedCount * 100) / totalCount else 0

            val (plannerPrimary, _) = host.resolvePlannerColors()
            val isGoalReached = progressPct >= 100 && totalCount > 0
            val lineProgressColor = if (isGoalReached) 0xFF43D36E.toInt() else plannerPrimary

            (statsContainer.findViewWithTag<TextView>("planner_completed_text"))?.let {
                it.text = "$completedCount of $totalCount completed"
            }
            (statsContainer.findViewWithTag<TextView>("planner_pct_text"))?.let {
                it.text = "$progressPct%"
                it.setTextColor(lineProgressColor)
            }
            (statsContainer.findViewWithTag<ProgressBar>("planner_progress_bar"))?.let {
                it.progress = progressPct
                it.progressTintList = android.content.res.ColorStateList.valueOf(lineProgressColor)
            }

            val activeCount = (totalCount - completedCount).coerceAtLeast(0)
            (statsContainer.findViewWithTag<TextView>("filter_tab_ALL"))?.text = "All ($totalCount)"
            (statsContainer.findViewWithTag<TextView>("filter_tab_ACTIVE"))?.text = "Remaining ($activeCount)"
            (statsContainer.findViewWithTag<TextView>("filter_tab_DONE"))?.text = "Done ($completedCount)"

            val greenColor = 0xFF22C55E.toInt()
            val greyColor = if (themeCoordinator.isDarkMode()) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
            val greyBgColor = if (themeCoordinator.isDarkMode()) 0xFF475569.toInt() else 0xFF64748B.toInt()

            for (goal in goalsList) {
                val isScheduledToday = PlannerHistoryManager.isGoalScheduledOnDay(goal.scheduledDays, todayCal)
                val targetMins = goal.targetMinutes
                val prog = progressMap[goal.id]
                val actualMins = prog?.actualMinutes ?: 0

                if (!isScheduledToday) {
                    (statsContainer.findViewWithTag<TextView>("goal_chip_${goal.id}"))?.let { chip ->
                        val shouldShow = targetMins > 0
                        chip.visibility = if (shouldShow) View.VISIBLE else View.GONE
                        chip.text = if (targetMins > 0) "${targetMins}m" else ""
                        chip.setTextColor(tintedColor(themeCoordinator.textColor, 70))
                        chip.background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 25), 8f)
                    }
                    (statsContainer.findViewWithTag<TextView>("goal_check_${goal.id}"))?.let { checkBtn ->
                        checkBtn.text = "—"
                        checkBtn.textSize = 12f
                        checkBtn.setTextColor(tintedColor(themeCoordinator.textColor, 80))
                        checkBtn.background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.TRANSPARENT)
                            setStroke(dp(1.8f), tintedColor(themeCoordinator.textColor, 70))
                        }
                    }
                    (statsContainer.findViewWithTag<View>("goal_action_${goal.id}"))?.let { actionCta ->
                        actionCta.visibility = View.GONE
                    }
                    (statsContainer.findViewWithTag<TextView>("goal_title_${goal.id}"))?.let { titleTv ->
                        titleTv.setTextColor(themeCoordinator.textColor)
                        titleTv.paintFlags = titleTv.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
                    }
                } else if (targetMins > 0) {
                    val isDone = actualMins >= targetMins
                    val remainingMins = (targetMins - actualMins).coerceAtLeast(0)
                    val remText = if (actualMins > 0) "${actualMins}/${targetMins}m · ${remainingMins}m left" else "${remainingMins}m left"
                    val isChecked = isDone || goal.completed
                    val progressText = if (isDone) "${actualMins}/${targetMins}m" else remText

                    val chipColor = when {
                        isDone -> greenColor
                        goal.completed -> greyColor
                        else -> plannerPrimary
                    }
                    val checkBadgeColor = when {
                        isDone -> greenColor
                        goal.completed -> greyBgColor
                        else -> Color.TRANSPARENT
                    }
                    val strokeColor = when {
                        isDone -> greenColor
                        goal.completed -> greyBgColor
                        else -> plannerPrimary
                    }

                    (statsContainer.findViewWithTag<TextView>("goal_chip_${goal.id}"))?.let { chip ->
                        val shouldShow = if (isChecked) true else (targetMins > 0 || actualMins > 0)
                        chip.visibility = if (shouldShow) View.VISIBLE else View.GONE
                        chip.text = progressText
                        chip.setTextColor(chipColor)
                        chip.background = themeCoordinator.createGlassChip(tintedColor(chipColor, 50), 8f)
                    }

                    (statsContainer.findViewWithTag<TextView>("goal_check_${goal.id}"))?.let { checkBtn ->
                        checkBtn.text = if (isChecked) "✓" else ""
                        checkBtn.textSize = 12f
                        checkBtn.setTextColor(Color.WHITE)
                        checkBtn.background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(checkBadgeColor)
                            setStroke(dp(1.8f), strokeColor)
                        }
                    }

                    (statsContainer.findViewWithTag<TextView>("goal_title_${goal.id}"))?.let { titleTv ->
                        titleTv.setTextColor(if (isChecked) tintedColor(themeCoordinator.textColor, 120) else themeCoordinator.textColor)
                        if (isChecked) {
                            titleTv.paintFlags = titleTv.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                        } else {
                            titleTv.paintFlags = titleTv.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
                        }
                    }

                    (statsContainer.findViewWithTag<View>("goal_action_${goal.id}"))?.let { actionCta ->
                        actionCta.visibility = if (!isChecked) View.VISIBLE else View.GONE
                    }

                    (statsContainer.findViewWithTag<ProgressBar>("goal_minibar_${goal.id}"))?.let { bar ->
                        val pct = ((actualMins * 100) / targetMins).coerceIn(0, 100)
                        bar.progress = pct
                        val barColor = when {
                            isDone -> greenColor
                            goal.completed -> greyColor
                            else -> plannerPrimary
                        }
                        bar.progressTintList = android.content.res.ColorStateList.valueOf(barColor)
                    }
                } else {
                    val isChecked = goal.completed
                    val progressText = if (isChecked) "Done" else ""
                    val chipColor = if (isChecked) greenColor else plannerPrimary

                    (statsContainer.findViewWithTag<TextView>("goal_chip_${goal.id}"))?.let { chip ->
                        chip.visibility = if (isChecked) View.VISIBLE else View.GONE
                        chip.text = progressText
                        chip.setTextColor(chipColor)
                        chip.background = themeCoordinator.createGlassChip(tintedColor(chipColor, 50), 8f)
                    }

                    (statsContainer.findViewWithTag<TextView>("goal_check_${goal.id}"))?.let { checkBtn ->
                        checkBtn.text = if (isChecked) "✓" else ""
                        checkBtn.textSize = 12f
                        checkBtn.setTextColor(Color.WHITE)
                        val checkColor = if (isChecked) chipColor else Color.TRANSPARENT
                        val strokeColor = if (isChecked) chipColor else plannerPrimary
                        checkBtn.background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(checkColor)
                            setStroke(dp(1.8f), strokeColor)
                        }
                    }

                    (statsContainer.findViewWithTag<TextView>("goal_title_${goal.id}"))?.let { titleTv ->
                        titleTv.setTextColor(if (isChecked) tintedColor(themeCoordinator.textColor, 120) else themeCoordinator.textColor)
                        if (isChecked) {
                            titleTv.paintFlags = titleTv.paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                        } else {
                            titleTv.paintFlags = titleTv.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG.inv()
                        }
                    }

                    (statsContainer.findViewWithTag<View>("goal_action_${goal.id}"))?.let { actionCta ->
                        actionCta.visibility = if (!isChecked) View.VISIBLE else View.GONE
                    }
                }
            }
        }

        if (host.currentPanel == AppPanel.STATS && host.currentStatsTab == AppStatsTab.OVERVIEW) {
            val todayFocus = FocusTimeProvider.getTodayFocusSeconds(host)
            val todayH = todayFocus / 3600
            val todayM = (todayFocus % 3600) / 60
            val todayBH = snap.todayBreak / 3600
            val todayBM = (snap.todayBreak % 3600) / 60
            val heroGoalSecs = snap.heroGoalSecs
            val heroGoalPctRaw = if (heroGoalSecs > 0) todayFocus.toFloat() / heroGoalSecs.toFloat() * 100f else 0f
            val goalReached = todayFocus >= heroGoalSecs && heroGoalSecs > 0

            (statsContainer.findViewWithTag<TextView>("overview_today_focus_time"))?.let {
                it.text = host.getString(R.string.duration_h_m, todayH, todayM)
            }
            (statsContainer.findViewWithTag<TextView>("overview_target_subtext"))?.let {
                it.text = "Target: ${host.formatGoalLabel(heroGoalSecs)} · ${(heroGoalPctRaw).toInt()}% completed"
            }
            (statsContainer.findViewWithTag<TextView>("overview_ring_center_text"))?.let {
                it.text = if (goalReached) "✓" else "${heroGoalPctRaw.toInt()}%"
            }
            val remainingSecs = (heroGoalSecs - todayFocus).coerceAtLeast(0L)
            val overSecs = (todayFocus - heroGoalSecs).coerceAtLeast(0L)
            val overM = overSecs / 60L
            val remainingLabel = when {
                goalReached && overM > 0L -> "+${host.formatGoalLabel(overSecs)} over goal"
                goalReached -> "Goal Reached!"
                else -> "${host.formatGoalLabel(remainingSecs)} left"
            }
            (statsContainer.findViewWithTag<TextView>("overview_remaining_badge"))?.let {
                it.text = remainingLabel
            }
            val breakLabel = if (todayBH > 0) "${todayBH}h ${todayBM}m break" else "${todayBM}m break"
            (statsContainer.findViewWithTag<TextView>("overview_break_badge"))?.let {
                it.text = breakLabel
            }
            (statsContainer.findViewWithTag<SubjectPieChartView>("overview_pie_chart"))?.let { pieChart ->
                if (StatsPanelBuilder.activePiePeriod == SubjectTagManager.SubjectStatsPeriod.TODAY) {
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
                    val isRunning = (host.currentTimerState == TimerState.STUDYING || host.currentTimerState == TimerState.PAUSED)
                    val todayFocusSecs = FocusTimeProvider.getTodayFocusSeconds(host)
                    val sumRecorded = map.values.sumOf { it.second }
                    if (todayFocusSecs > sumRecorded) {
                        val diff = todayFocusSecs - sumRecorded
                        if (isRunning) {
                            val activeSub = SubjectTagManager.getSelectedSubject(host)
                            val currentSecs = map[activeSub.id]?.second ?: 0L
                            map[activeSub.id] = activeSub to (currentSecs + diff)
                        } else if (map.isNotEmpty()) {
                            val targetSub = map.values.maxByOrNull { it.second }?.first
                                ?: SubjectTagManager.resolveSubject(host, "general", "General Study", "#6366F1")
                            val curr = map[targetSub.id]?.second ?: 0L
                            map[targetSub.id] = targetSub to (curr + diff)
                        } else {
                            val genSub = SubjectTagManager.resolveSubject(host, "general", "General Study", "#6366F1")
                            map[genSub.id] = genSub to diff
                        }
                    }
                    val sortedSubjects = map.values.filter { it.second > 0L }.sortedByDescending { it.second }
                    if (sortedSubjects.isNotEmpty()) {
                        val slicesList = ArrayList<SubjectPieChartView.PieSlice>()
                        for ((subj, secs) in sortedSubjects) {
                            slicesList.add(SubjectPieChartView.PieSlice(subj.name, "", secs.toDouble(), subj.colorHex))
                        }
                        pieChart.setData(slicesList, preserveSelection = true)
                    }
                }
            }
        }

        if (host.currentPanel == AppPanel.STATS && host.currentStatsTab == AppStatsTab.TIMELINE) {
            val exams = ExamCountdownManager.getExams(host)
            for (exam in exams) {
                val breakdown = ExamCountdownManager.getCountdownBreakdown(exam.targetTimestampMs)
                (statsContainer.findViewWithTag<TextView>("exam_main_countdown_${exam.id}"))?.let {
                    it.text = breakdown.mainHeadline
                }
                (statsContainer.findViewWithTag<TextView>("exam_sub_countdown_${exam.id}"))?.let {
                    it.text = if (breakdown.readableSubtitle.isNotBlank()) breakdown.readableSubtitle else "Scheduled event"
                }
            }
        }
    }
}
