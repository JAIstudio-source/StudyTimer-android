package com.madeby.JAI

import android.app.DatePickerDialog
import android.app.Dialog
import android.app.TimePickerDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Exam countdown section & add/edit/details modals extracted from [CalendarTimeline].
 */
internal class ExamCountdownSectionHelper(private val host: MainActivity) {

    fun buildExamCountdownSection(content: LinearLayout) {
        with(host) {
            val exams = ExamCountdownManager.getExams(this)

            val sectionContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(16), 0, dp(14))
                }
            }

            // Header Row
            val headerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), 0, dp(4), dp(10))
            }

            val titleText = TextView(this).apply {
                text = "Upcoming Exams"
                setTextColor(themeCoordinator.textColor)
                textSize = 15.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val addBtn = TextView(this).apply {
                text = "+ Add Exam"
                setTextColor(Color.WHITE)
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(themeCoordinator.primaryColor)
                }
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    showAddEditExamModal(null)
                }
            }

            headerRow.addView(titleText)
            headerRow.addView(addBtn)
            sectionContainer.addView(headerRow)

            if (exams.isEmpty()) {
                AppGuideHelper.maybeShowExamCountdownNudge(host) {
                    showAddEditExamModal(null)
                }
                // Empty state card
                val emptyCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = themeCoordinator.createCardBackground()
                    setPadding(dp(20), dp(22), dp(20), dp(22))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    setOnClickListener {
                        showAddEditExamModal(null)
                    }
                }

                val emptyTitle = TextView(this).apply {
                    text = "No Upcoming Exams"
                    setTextColor(themeCoordinator.textColor)
                    textSize = 14f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    gravity = Gravity.CENTER
                }
                val emptySub = TextView(this).apply {
                    text = "Track your exam dates with live countdowns."
                    setTextColor(themeCoordinator.textColor)
                    alpha = 0.6f
                    textSize = 12f
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, dp(12))
                }
                val emptyAction = TextView(this).apply {
                    text = "Set Exam Date"
                    setTextColor(themeCoordinator.primaryColor)
                    textSize = 12.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 35), 12f)
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                }

                emptyCard.addView(emptyTitle)
                emptyCard.addView(emptySub)
                emptyCard.addView(emptyAction)
                sectionContainer.addView(emptyCard)
            } else {
                // List of exam countdown preview cards
                for (exam in exams) {
                    val allSubjects = SubjectTagManager.getAllSubjects(this)
                    val linkedSubject = allSubjects.find { it.id == exam.subjectId }
                    val examColor = if (exam.colorHex != null) {
                        try { Color.parseColor(exam.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                    } else if (linkedSubject != null) {
                        try { Color.parseColor(linkedSubject.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                    } else {
                        themeCoordinator.primaryColor
                    }

                    val breakdown = ExamCountdownManager.getCountdownBreakdown(exam.targetTimestampMs)
                    val isUrgent = breakdown.totalDays in 0..3 && !breakdown.isPast

                    val examCard = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = if (isUrgent) {
                            GradientDrawable().apply {
                                cornerRadius = dp(16).toFloat()
                                val baseBg = if (themeCoordinator.isDarkMode()) 0xFF181A24.toInt() else 0xFFF8FAFC.toInt()
                                setColor(baseBg)
                                setStroke(dp(2), Color.argb(180, 245, 158, 11))
                            }
                        } else {
                            themeCoordinator.createCardBackground()
                        }
                        setPadding(dp(16), dp(14), dp(16), dp(14))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, 0, 0, dp(10))
                        }
                        if (isUrgent) {
                            post {
                                animate()
                                    .alpha(0.85f)
                                    .setDuration(1000)
                                    .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
                                    .withEndAction {
                                        animate().alpha(1.0f).setDuration(1000).start()
                                    }
                                    .start()
                            }
                        }
                        setOnClickListener {
                            showExamDetailsModal(exam)
                        }
                    }

                    // Top Row: Title + Subject Tag Pill
                    val topRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    }

                    val titleView = TextView(this).apply {
                        text = exam.title
                        setTextColor(themeCoordinator.textColor)
                        textSize = 15f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }

                    topRow.addView(titleView)
                    val hasCustomSubject = linkedSubject != null && !linkedSubject.name.equals("General", ignoreCase = true)
                    if (hasCustomSubject) {
                        val subjectTagPill = TextView(this).apply {
                            text = linkedSubject!!.name
                            setTextColor(examColor)
                            textSize = 11.5f
                            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                            background = themeCoordinator.createGlassChip(tintedColor(examColor, 35), 10f)
                            setPadding(dp(10), dp(4), dp(10), dp(4))
                        }
                        topRow.addView(subjectTagPill)
                    }
                    examCard.addView(topRow)

                    // Main Big Countdown Section (High prominence & instant clarity)
                    val countdownContainer = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, dp(10), 0, dp(8))
                    }

                    val mainCountdownText = TextView(this).apply {
                        tag = "exam_main_countdown_${exam.id}"
                        text = breakdown.mainHeadline
                        setTextColor(if (breakdown.isPast) Color.parseColor("#94A3B8") else examColor)
                        textSize = 21f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    }

                    val readableSubText = TextView(this).apply {
                        tag = "exam_sub_countdown_${exam.id}"
                        text = if (breakdown.readableSubtitle.isNotBlank()) breakdown.readableSubtitle else "Scheduled event"
                        setTextColor(themeCoordinator.textColor)
                        alpha = 0.7f
                        textSize = 12f
                        setPadding(0, dp(2), 0, 0)
                    }

                    countdownContainer.addView(mainCountdownText)
                    countdownContainer.addView(readableSubText)
                    examCard.addView(countdownContainer)

                    // Bottom Row: Target Date & Action hint
                    val bottomRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(4), 0, 0)
                    }

                    val dateFmt = try {
                        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(exam.targetDateStr)
                        SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault()).format(parsed ?: Date())
                    } catch (_: Exception) {
                        exam.targetDateStr
                    }

                    val dateText = TextView(this).apply {
                        text = "Exam Date: $dateFmt"
                        setTextColor(themeCoordinator.textColor)
                        alpha = 0.6f
                        textSize = 11.5f
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }

                    val tapHint = TextView(this).apply {
                        text = "Details"
                        setTextColor(themeCoordinator.primaryColor)
                        textSize = 11.5f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_chevron_right, themeCoordinator.primaryColor, sizeDp = 13, padDp = 2)
                    }

                    bottomRow.addView(dateText)
                    bottomRow.addView(tapHint)
                    examCard.addView(bottomRow)

                    sectionContainer.addView(examCard)
                }
            }

            content.addView(sectionContainer)
        }
    }

    fun showExamDetailsModal(exam: ExamCountdown) {
        val activity = host
        val themeCoordinator = activity.themeCoordinator
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val dp = { v: Int -> (v * activity.resources.displayMetrics.density).toInt() }

        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(28f)
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }

        val allSubjects = SubjectTagManager.getAllSubjects(activity)
        val linkedSubject = allSubjects.find { it.id == exam.subjectId }
        val examColor = if (exam.colorHex != null) {
            try { Color.parseColor(exam.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
        } else if (linkedSubject != null) {
            try { Color.parseColor(linkedSubject.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
        } else {
            themeCoordinator.primaryColor
        }

        val breakdown = ExamCountdownManager.getCountdownBreakdown(exam.targetTimestampMs)

        // 1. Header (Title + Close Button)
        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }

        val titleView = TextView(activity).apply {
            text = exam.title
            setTextColor(Color.WHITE)
            textSize = 17.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeBtn = TextView(activity).apply {
            text = "✕"
            textSize = 16f
            setTextColor(themeCoordinator.textColor)
            alpha = 0.6f
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener { dialog.dismiss() }
        }

        headerRow.addView(titleView)
        headerRow.addView(closeBtn)
        root.addView(headerRow)

        // 2. Info Row (Subject pill with dot + Target date & time)
        val infoRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = themeCoordinator.createGlassChip(host.tintedColor(themeCoordinator.textColor, 18), 12f)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(14))
            }
        }

        val subjectDotColor = linkedSubject?.let {
            try { Color.parseColor(it.colorHex) } catch (_: Exception) { examColor }
        } ?: Color.parseColor("#94A3B8")

        val dotView = View(activity).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(subjectDotColor)
            }
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                setMargins(0, 0, dp(7), 0)
            }
        }

        val subjectNameView = TextView(activity).apply {
            text = linkedSubject?.name ?: "General Study"
            setTextColor(themeCoordinator.textColor)
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val dateDisplay = try {
            val sdf = SimpleDateFormat("dd MMM yyyy · hh:mm a", Locale.getDefault())
            sdf.format(Date(exam.targetTimestampMs))
        } catch (_: Exception) {
            exam.targetDateStr
        }

        val dateText = TextView(activity).apply {
            text = dateDisplay
            setTextColor(host.tintedColor(themeCoordinator.textColor, 180))
            textSize = 11.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        infoRow.addView(dotView)
        infoRow.addView(subjectNameView)
        infoRow.addView(dateText)
        root.addView(infoRow)

        // 3. Countdown Metrics Row
        if (!breakdown.isPast && !breakdown.isToday) {
            val metricsRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, dp(6))
                }
            }

            fun createMetricPill(value: String, label: String): View {
                return LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = themeCoordinator.createGlassChip(host.tintedColor(examColor, 34), 14f)
                    setPadding(dp(6), dp(10), dp(6), dp(10))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(dp(3), 0, dp(3), 0)
                    }

                    addView(TextView(activity).apply {
                        text = value
                        setTextColor(Color.WHITE)
                        textSize = 18f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        gravity = Gravity.CENTER
                    })

                    addView(TextView(activity).apply {
                        text = label
                        setTextColor(host.tintedColor(themeCoordinator.textColor, 170))
                        textSize = 9.5f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        gravity = Gravity.CENTER
                        setPadding(0, dp(2), 0, 0)
                    })
                }
            }

            if (breakdown.monthsPart > 0) {
                metricsRow.addView(createMetricPill(breakdown.monthsPart.toString(), "MONTHS"))
            }
            metricsRow.addView(createMetricPill(breakdown.daysPart.toString(), "DAYS"))
            metricsRow.addView(createMetricPill(breakdown.hoursPart.toString(), "HOURS"))
            metricsRow.addView(createMetricPill(breakdown.minsPart.toString(), "MINS"))
            root.addView(metricsRow)

            val totalRemainingText = TextView(activity).apply {
                val weeksStr = String.format(Locale.US, "%.1f", breakdown.totalWeeks)
                text = "${breakdown.totalDays} Total Days Remaining · $weeksStr Weeks"
                setTextColor(host.tintedColor(themeCoordinator.textColor, 160))
                textSize = 11.5f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(12))
            }
            root.addView(totalRemainingText)
        } else if (breakdown.isToday) {
            val todayBanner = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = themeCoordinator.createGlassChip(Color.parseColor("#10B981"), 14f)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, dp(14))
                }

                addView(TextView(activity).apply {
                    text = "Exam Is Today"
                    setTextColor(Color.parseColor("#10B981"))
                    textSize = 15f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    gravity = Gravity.CENTER
                })

                addView(TextView(activity).apply {
                    text = "Stay calm, stay focused, and do your best."
                    setTextColor(themeCoordinator.textColor)
                    alpha = 0.8f
                    textSize = 11.5f
                    gravity = Gravity.CENTER
                    setPadding(0, dp(2), 0, 0)
                })
            }
            root.addView(todayBanner)
        } else {
            val passedBanner = TextView(activity).apply {
                text = "Exam passed ${breakdown.daysAgo} days ago"
                setTextColor(if (themeCoordinator.isDarkMode()) 0xFF94A3B8.toInt() else 0xFF475569.toInt())
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(14))
            }
            root.addView(passedBanner)
        }

        // 4. Study Preparation Progress Card
        val subDurations = SubjectTagManager.getSubjectDurations(activity)
        val loggedSecs = if (linkedSubject != null) (subDurations[linkedSubject.id] ?: 0L) else 0L
        val hoursLogged = loggedSecs / 3600
        val minsLogged = (loggedSecs % 3600) / 60

        val prepCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createGlassChip(host.tintedColor(themeCoordinator.textColor, 14), 12f)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(12))
            }

            addView(TextView(activity).apply {
                text = "PREPARATION PROGRESS"
                setTextColor(themeCoordinator.primaryColor)
                textSize = 10f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                letterSpacing = 0.05f
            })

            val prepDetail = if (linkedSubject != null) {
                if (loggedSecs > 0) {
                    "${hoursLogged}h ${minsLogged}m studied for ${linkedSubject.name} so far"
                } else {
                    "No study sessions logged yet for ${linkedSubject.name}"
                }
            } else {
                "General study · Link a subject to track dedicated hours"
            }

            addView(TextView(activity).apply {
                text = prepDetail
                setTextColor(themeCoordinator.textColor)
                textSize = 12.5f
                setPadding(0, dp(3), 0, 0)
            })
        }
        root.addView(prepCard)

        // 5. Notes / Syllabus Card
        if (!exam.notes.isNullOrBlank()) {
            val notesCard = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createGlassChip(host.tintedColor(themeCoordinator.textColor, 14), 12f)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, dp(14))
                }

                addView(TextView(activity).apply {
                    text = "SYLLABUS & REVISION NOTES"
                    setTextColor(themeCoordinator.primaryColor)
                    textSize = 10f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    letterSpacing = 0.05f
                })

                addView(TextView(activity).apply {
                    text = exam.notes
                    setTextColor(themeCoordinator.textColor)
                    textSize = 12.5f
                    setPadding(0, dp(4), 0, 0)
                })
            }
            root.addView(notesCard)
        }

        // 6. Primary Action: Start Studying
        val startStudyBtn = Button(activity).apply {
            text = "START STUDYING FOR THIS EXAM"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(examColor)
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)).apply {
                setMargins(0, 0, 0, dp(10))
            }
            setOnClickListener {
                if (linkedSubject != null) {
                    SubjectTagManager.setSelectedSubject(activity, linkedSubject.id)
                    SubjectTagManager.setSelectedSubTopic(activity, linkedSubject.id, null)
                } else {
                    SubjectTagManager.setSelectedSubject(activity, "general")
                    SubjectTagManager.setSelectedSubTopic(activity, "general", null)
                }
                dialog.dismiss()
                activity.navigateToPanel(AppPanel.FOCUS)
                AppToast.show(activity, "Focus set to ${linkedSubject?.name ?: exam.title}")
            }
        }
        root.addView(startStudyBtn)

        // 7. Secondary Action Row: Edit Details / Delete
        val actionRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        val editBtn = Button(activity).apply {
            text = "Edit Details"
            setTextColor(themeCoordinator.textColor)
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = themeCoordinator.createGlassChip(host.tintedColor(themeCoordinator.primaryColor, 40), 12f)
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                setMargins(0, 0, dp(6), 0)
            }
            setOnClickListener {
                dialog.dismiss()
                showAddEditExamModal(exam)
            }
        }

        val deleteBtn = Button(activity).apply {
            text = "Delete"
            setTextColor(Color.parseColor("#EF4444"))
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = themeCoordinator.createGlassChip(host.tintedColor(Color.parseColor("#EF4444"), 45), 12f)
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                setMargins(dp(6), 0, 0, 0)
            }
            setOnClickListener {
                DeveloperToolsHelper.showThemedConfirmDialog(
                    activity = activity,
                    themeCoordinator = themeCoordinator,
                    title = "Delete Exam Countdown?",
                    message = "Are you sure you want to delete '${exam.title}'?",
                    confirmText = "DELETE EXAM",
                    isDestructive = true
                ) {
                    ExamCountdownManager.deleteExam(activity, exam.id)
                    dialog.dismiss()
                    activity.tabPageCache.remove(activity.statsTabKey(AppStatsTab.TIMELINE))
                    activity.refreshStatsPanel()
                    activity.navigateToPanel(AppPanel.STATS)
                    AppToast.show(activity, "Exam countdown removed")
                }
            }
        }

        actionRow.addView(editBtn)
        actionRow.addView(deleteBtn)
        root.addView(actionRow)

        scroll.addView(root)
        dialog.setContentView(scroll)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            val width = (activity.resources.displayMetrics.widthPixels * 0.90f).toInt()
            setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    fun showAddEditExamModal(existing: ExamCountdown?) {
        val activity = host
        val themeCoordinator = activity.themeCoordinator
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val dp = { v: Int -> (v * activity.resources.displayMetrics.density).toInt() }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(28f)
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }

        // Title Bar with Close Button
        val titleBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(14))
        }

        val titleView = TextView(activity).apply {
            text = if (existing != null) "Edit Exam Countdown" else "Add Exam Countdown"
            setTextColor(themeCoordinator.primaryColor)
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeBtn = TextView(activity).apply {
            text = "✕"
            textSize = 16f
            setTextColor(themeCoordinator.textColor)
            alpha = 0.6f
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener { dialog.dismiss() }
        }

        titleBar.addView(titleView)
        titleBar.addView(closeBtn)
        root.addView(titleBar)

        // 1. Exam Name
        val titleInput = EditText(activity).apply {
            hint = "Exam Name (e.g. Mathematics Final)"
            setText(existing?.title ?: "")
            setTextColor(themeCoordinator.textColor)
            setHintTextColor(host.tintedColor(themeCoordinator.textColor, 90))
            background = themeCoordinator.createGlassChip(host.tintedColor(themeCoordinator.textColor, 25), 12f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            textSize = 13.5f
            isSingleLine = true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(12))
            }
        }
        root.addView(titleInput)

        // 2. Exam Date
        val cal = Calendar.getInstance()
        if (existing != null) {
            cal.timeInMillis = existing.targetTimestampMs
        } else {
            cal.add(Calendar.DAY_OF_YEAR, 7) // default 1 week ahead
            cal.set(Calendar.HOUR_OF_DAY, 9)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
        }

        val sdf = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.getDefault())

        val dateBtn = TextView(activity).apply {
            text = "Exam Date: ${sdf.format(cal.time)}"
            setTextColor(themeCoordinator.textColor)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_unfold_more, host.tintedColor(themeCoordinator.textColor, 180), sizeDp = 15, padDp = 6)
            background = themeCoordinator.createGlassChip(host.tintedColor(themeCoordinator.primaryColor, 45), 12f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(12))
            }
            setOnClickListener {
                DatePickerDialog(
                    activity,
                    R.style.AmoledPickerDialogTheme,
                    { _, year, month, dayOfMonth ->
                        cal.set(Calendar.YEAR, year)
                        cal.set(Calendar.MONTH, month)
                        cal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                        text = "Exam Date: ${sdf.format(cal.time)}"
                    },
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH),
                    cal.get(Calendar.DAY_OF_MONTH)
                ).show()
            }
        }
        root.addView(dateBtn)

        // 3. Subject Selector
        val allSubjects = SubjectTagManager.getAllSubjects(activity)
        var selectedSubject: SubjectTag? = allSubjects.find { it.id == existing?.subjectId }

        val subjectBtn = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = themeCoordinator.createGlassChip(host.tintedColor(themeCoordinator.textColor, 25), 12f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(12))
            }
        }

        val subjectDot = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply {
                setMargins(0, 0, dp(8), 0)
            }
        }

        val subjectText = TextView(activity).apply {
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val arrowText = ThemeCoordinator.createIconView(
            activity,
            R.drawable.ic_unfold_more,
            host.tintedColor(themeCoordinator.textColor, 180),
            sizeDp = 15
        )

        fun updateSubjectUI() {
            val dotColor = selectedSubject?.let {
                try { Color.parseColor(it.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
            } ?: Color.parseColor("#94A3B8")

            subjectDot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(dotColor)
            }
            subjectText.text = "Subject: ${selectedSubject?.name ?: "General / No Subject"}"
        }

        updateSubjectUI()

        subjectBtn.addView(subjectDot)
        subjectBtn.addView(subjectText)
        subjectBtn.addView(arrowText)

        subjectBtn.setOnClickListener {
            DeveloperToolsHelper.showThemedSubjectPickerModal(
                activity = activity,
                themeCoordinator = themeCoordinator,
                title = "Link to Subject Tag",
                includeGeneral = true,
                includeCreateOption = false,
                onSelected = { sub ->
                    selectedSubject = sub
                    updateSubjectUI()
                }
            )
        }
        root.addView(subjectBtn)

        // 4. Notes / Syllabus
        val notesInput = EditText(activity).apply {
            hint = "Notes / Syllabus (optional)"
            setText(existing?.notes ?: "")
            setTextColor(themeCoordinator.textColor)
            setHintTextColor(host.tintedColor(themeCoordinator.textColor, 90))
            background = themeCoordinator.createGlassChip(host.tintedColor(themeCoordinator.textColor, 25), 12f)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            textSize = 12.5f
            maxLines = 3
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(16))
            }
        }
        root.addView(notesInput)

        // 5. Save Button
        val saveBtn = Button(activity).apply {
            text = if (existing != null) "SAVE CHANGES" else "START COUNTDOWN"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(themeCoordinator.primaryColor)
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48))
            setOnClickListener {
                val enteredTitle = titleInput.text.toString().trim()
                if (enteredTitle.isEmpty()) {
                    AppToast.show(activity, "Please enter an exam title")
                    return@setOnClickListener
                }

                val targetMs = cal.timeInMillis
                val notesText = notesInput.text.toString().trim()
                val colorHex = selectedSubject?.colorHex

                if (existing != null) {
                    val sdfIso = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    val updated = existing.copy(
                        title = enteredTitle,
                        targetDateStr = sdfIso.format(Date(targetMs)),
                        targetTimestampMs = targetMs,
                        subjectId = selectedSubject?.id,
                        colorHex = colorHex,
                        notes = notesText.ifEmpty { null }
                    )
                    ExamCountdownManager.updateExam(activity, updated)
                    AppToast.show(activity, "Exam countdown updated")
                } else {
                    ExamCountdownManager.addExam(
                        context = activity,
                        title = enteredTitle,
                        targetTimestampMs = targetMs,
                        subjectId = selectedSubject?.id,
                        colorHex = colorHex,
                        notes = notesText
                    )
                    AppToast.show(activity, "Exam countdown created")
                }

                dialog.dismiss()
                activity.tabPageCache.remove(activity.statsTabKey(AppStatsTab.TIMELINE))
                activity.refreshStatsPanel()
                activity.navigateToPanel(AppPanel.STATS)
            }
        }
        root.addView(saveBtn)

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            val width = (activity.resources.displayMetrics.widthPixels * 0.90f).toInt()
            setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }
}
