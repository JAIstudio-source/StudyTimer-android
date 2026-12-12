package com.madeby.JAI

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class PyqReviewResult(
    val questions: List<PyqBankQuestion>,
    val selectedAnswers: Map<Int, Int?>,
    val enteredNumericalAnswers: Map<Int, String>,
    val questionElapsedMap: Map<Int, Long>,
    val instantFeedback: Boolean,
    val examId: String = PyqBankRepository.DEFAULT_EXAM_ID
)

/**
 * Displays a detailed per-question time & pace report for any PYQ practice session
 * (both immediately after finishing and when reopened from History).
 */
object PyqReportDialogHelper {

    fun show(
        activity: MainActivity,
        initialRecord: PyqSessionRecord,
        showAllSessionsButton: Boolean = true,
        reviewResult: PyqReviewResult? = null,
        onSessionMutated: () -> Unit = {}
    ) {
        var current = initialRecord
        var showAnswerReview = reviewResult != null
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val theme = activity.themeCoordinator
        val isDark = theme.isDarkMode()
        val primary = theme.primaryColor
        val textColor = theme.textColor
        val subColor = if (isDark) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val cardBg = if (isDark) 0xFF171A24.toInt() else 0xFFF8FAFC.toInt()
        val cardStroke = if (isDark) 0xFF262A38.toInt() else 0xFFE2E8F0.toInt()
        val elevatedBg = if (isDark) 0xFF1E2230.toInt() else 0xFFF1F5F9.toInt()
        val sheetBg = if (isDark) 0xFF0F111A.toInt() else 0xFFFFFFFF.toInt()

        fun dp(v: Int): Int = activity.dp(v)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(sheetBg)
                setStroke(dp(1), if (isDark) 0x33FFFFFF.toInt() else 0x40CBD5E1.toInt())
            }
            setPadding(dp(20), dp(18), dp(20), dp(20))
        }

        val contentHolder = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(contentHolder)

        fun renderContent() {
            contentHolder.removeAllViews()
            val avg = current.avgSecsPerQuestion
            val fastest = current.fastestLap
            val slowest = current.slowestLap
            val maxLapSecs = (slowest?.durationSecs ?: 1L).coerceAtLeast(1L)

            val subColorParsed = try {
                Color.parseColor(current.subjectColorHex)
            } catch (_: Exception) {
                primary
            }

            // 1. Header Row
            val headerRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(4))
            }

            val badge = TextView(activity).apply {
                text = when {
                    reviewResult == null -> "PYQ REPORT"
                    reviewResult.instantFeedback -> "PRACTICE RESULT"
                    else -> "TEST RESULT"
                }
                textSize = 11f
                letterSpacing = 0.14f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(primary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            headerRow.addView(badge)

            val deleteBtn = TextView(activity).apply {
                text = "Delete"
                textSize = 12f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(0xFFEF4444.toInt())
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(0x18EF4444)
                    setStroke(dp(1), 0x33EF4444)
                }
                setPaddingRelative(dp(10), dp(5), dp(10), dp(5))
                isClickable = true
                isFocusable = true
                PyqUiPolish.attachPressScale(this)
                setOnClickListener {
                    DialogFactory.showConfirmationDialog(
                        context = activity,
                        themeCoordinator = theme,
                        title = "Delete PYQ Session?",
                        message = "Remove \"${current.title}\" from your PYQ history?",
                        positiveText = "Delete",
                        negativeText = "Cancel",
                        isDestructive = true
                    ) {
                        PyqSessionStore.deleteSession(activity, current.id)
                        onSessionMutated()
                        dialog.dismiss()
                    }
                }
            }
            headerRow.addView(deleteBtn)

            headerRow.addView(
                PyqUiPolish.makeCircleIconButton(
                    host = activity,
                    symbol = "✕",
                    tint = subColor,
                    bgColor = elevatedBg,
                    strokeColor = cardStroke,
                    contentDesc = "Close",
                    marginStartDp = 10
                ) { dialog.dismiss() }
            )
            contentHolder.addView(headerRow)

            // 2. Title + Rename
            val titleRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
                isClickable = true
                isFocusable = true
                PyqUiPolish.attachPressScale(this, scale = 0.98f)
                setOnClickListener {
                    DialogFactory.showInputDialog(
                        context = activity,
                        themeCoordinator = theme,
                        title = "Rename PYQ Session",
                        initialText = current.title,
                        hint = "Session title",
                        positiveText = "Save",
                        negativeText = "Cancel"
                    ) { newTitle ->
                        val updated = PyqSessionStore.renameSession(activity, current.id, newTitle)
                        if (updated != null) {
                            current = updated
                            renderContent()
                            onSessionMutated()
                        }
                    }
                }
            }
            val titleTv = TextView(activity).apply {
                text = current.title
                textSize = 19f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(textColor)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val editHint = TextView(activity).apply {
                text = "Edit"
                textSize = 11.5f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(primary)
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(cardBg)
                    setStroke(dp(1), cardStroke)
                }
                setPaddingRelative(dp(9), dp(3), dp(9), dp(3))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(8)
                }
            }
            titleRow.addView(titleTv)
            titleRow.addView(editHint)
            contentHolder.addView(titleRow)

            // 3. Date & Subject Pill
            val dateFmt = SimpleDateFormat("EEE, MMM d • h:mm a", Locale.US)
            val metaRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(16))
            }
            val subjDot = View(activity).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(subColorParsed)
                }
                layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                    marginEnd = dp(6)
                }
            }
            val metaTv = TextView(activity).apply {
                text = "${current.subjectName} • ${dateFmt.format(Date(current.endedAtMs))}"
                textSize = 12.5f
                setTextColor(subColor)
            }
            metaRow.addView(subjDot)
            metaRow.addView(metaTv)
            contentHolder.addView(metaRow)

            // 4. Summary Metrics Grid (aligned flush to shared dialog margins)
            fun makeMetricCard(label: String, value: String, isLeading: Boolean = true): LinearLayout {
                return LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(cardBg)
                        setStroke(dp(1), cardStroke)
                    }
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (isLeading) marginEnd = dp(8)
                        bottomMargin = dp(8)
                    }
                    addView(TextView(activity).apply {
                        text = label
                        textSize = 11f
                        setTextColor(subColor)
                    })
                    addView(TextView(activity).apply {
                        text = value
                        textSize = 16f
                        typeface = theme.getAppTypeface(isBold = true)
                        fontFeatureSettings = "tnum"
                        setTextColor(textColor)
                        setPadding(0, dp(2), 0, 0)
                    })
                }
            }

            val row1 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val fastSlowText = if (fastest != null && slowest != null) {
                "${PyqSessionStore.formatClock(fastest.durationSecs)} / ${PyqSessionStore.formatClock(slowest.durationSecs)}"
            } else {
                "--"
            }

            if (reviewResult != null) {
                var correctCount = 0
                var incorrectCount = 0
                var unattemptedCount = 0
                for (idx in reviewResult.questions.indices) {
                    val q = reviewResult.questions[idx]
                    val isDescriptive = q.type.equals("descriptive", ignoreCase = true)
                    val isNumerical = q.type.equals("numerical", ignoreCase = true) || (!isDescriptive && q.opts.isEmpty())
                    val attempted = when {
                        isDescriptive -> reviewResult.selectedAnswers[idx] != null
                        isNumerical -> !reviewResult.enteredNumericalAnswers[idx]?.trim().isNullOrEmpty()
                        else -> reviewResult.selectedAnswers[idx] != null
                    }
                    if (!attempted) {
                        unattemptedCount++
                    } else {
                        val isCorrect = when {
                            isDescriptive -> reviewResult.selectedAnswers[idx] == 1
                            isNumerical -> PyqPracticeSessionHelper.isNumericalCorrect(
                                reviewResult.enteredNumericalAnswers[idx],
                                q.numAns
                            )
                            else -> q.ans != null && reviewResult.selectedAnswers[idx] == q.ans
                        }
                        if (isCorrect) correctCount++ else incorrectCount++
                    }
                }
                val totalQ = reviewResult.questions.size
                val attemptedCount = correctCount + incorrectCount
                val accuracyPct = if (attemptedCount > 0) {
                    ((correctCount * 100.0) / attemptedCount).roundToInt()
                } else 0

                row1.addView(makeMetricCard("Score", "$correctCount / $totalQ", isLeading = true))
                row1.addView(makeMetricCard("Accuracy", "$accuracyPct%", isLeading = false))
                contentHolder.addView(row1)

                val row2 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                row2.addView(makeMetricCard("Correct / Wrong / Skip", "$correctCount  •  $incorrectCount  •  $unattemptedCount", isLeading = true))
                row2.addView(makeMetricCard("Total Time", PyqSessionStore.formatCompact(current.totalDurationSecs), isLeading = false))
                contentHolder.addView(row2)

                val row3 = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, dp(8))
                }
                row3.addView(makeMetricCard("Avg / Question", PyqSessionStore.formatClock(avg), isLeading = true))
                row3.addView(makeMetricCard("Fastest / Slowest", fastSlowText, isLeading = false))
                contentHolder.addView(row3)

                if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                    val easeOut = android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f)
                    row1.alpha = 0f
                    row1.scaleX = 0.95f
                    row1.scaleY = 0.95f
                    row1.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(280L)
                        .setInterpolator(android.view.animation.OvershootInterpolator(1.2f))
                        .start()

                    listOf(row2, row3).forEachIndexed { idx, row ->
                        row.alpha = 0f
                        row.translationY = dp(8).toFloat()
                        row.animate()
                            .alpha(1f)
                            .translationY(0f)
                            .setStartDelay((idx + 1) * 40L)
                            .setDuration(200L)
                            .setInterpolator(easeOut)
                            .start()
                    }
                }

                // Concentric Segmented Tab Switcher: Answer Review | Time & Pace
                val tabRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(elevatedBg)
                        setStroke(dp(1), cardStroke)
                    }
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(12)
                    }
                }
                fun makeTabPill(label: String, active: Boolean, onClick: () -> Unit): TextView {
                    return TextView(activity).apply {
                        text = label
                        textSize = 12f
                        gravity = Gravity.CENTER
                        typeface = theme.getAppTypeface(isBold = active)
                        setTextColor(if (active) ThemeCoordinator.getContrastColor(primary) else subColor)
                        background = if (active) {
                            GradientDrawable().apply {
                                cornerRadius = dp(10).toFloat()
                                setColor(primary)
                            }
                        } else null
                        setPadding(dp(12), dp(8), dp(12), dp(8))
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        setOnClickListener { onClick() }
                    }
                }
                tabRow.addView(makeTabPill("Answer Review", showAnswerReview) {
                    if (!showAnswerReview) {
                        showAnswerReview = true
                        renderContent()
                    }
                })
                tabRow.addView(makeTabPill("Time & Pace", !showAnswerReview) {
                    if (showAnswerReview) {
                        showAnswerReview = false
                        renderContent()
                    }
                })
                contentHolder.addView(tabRow)
            } else if (current.hasScoreData) {
                val totalQ = (current.correctCount + current.incorrectCount + current.skippedCount).coerceAtLeast(current.questionCount)
                row1.addView(makeMetricCard("Score", "${current.correctCount} / $totalQ", isLeading = true))
                row1.addView(makeMetricCard("Accuracy", "${current.accuracyPercent}%", isLeading = false))
                contentHolder.addView(row1)

                val row2 = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                row2.addView(makeMetricCard("Correct / Wrong / Skip", "${current.correctCount}  •  ${current.incorrectCount}  •  ${current.skippedCount}", isLeading = true))
                row2.addView(makeMetricCard("Total Time", PyqSessionStore.formatCompact(current.totalDurationSecs), isLeading = false))
                contentHolder.addView(row2)

                val row3 = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, dp(8))
                }
                row3.addView(makeMetricCard("Avg / Question", PyqSessionStore.formatClock(avg), isLeading = true))
                row3.addView(makeMetricCard("Fastest / Slowest", fastSlowText, isLeading = false))
                contentHolder.addView(row3)

                // 5. Question Breakdown Header
                contentHolder.addView(TextView(activity).apply {
                    text = "QUESTION BREAKDOWN"
                    textSize = 11f
                    letterSpacing = 0.12f
                    typeface = theme.getAppTypeface(isBold = true)
                    setTextColor(subColor)
                    setPadding(0, dp(2), 0, dp(8))
                })
            } else {
                row1.addView(makeMetricCard("Questions", "${current.questionCount}", isLeading = true))
                row1.addView(makeMetricCard("Total Time", PyqSessionStore.formatCompact(current.totalDurationSecs), isLeading = false))
                contentHolder.addView(row1)

                val row2 = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, dp(8))
                }
                row2.addView(makeMetricCard("Avg / Question", PyqSessionStore.formatClock(avg), isLeading = true))
                row2.addView(makeMetricCard("Fastest / Slowest", fastSlowText, isLeading = false))
                contentHolder.addView(row2)

                // 5. Question Breakdown Header
                contentHolder.addView(TextView(activity).apply {
                    text = "QUESTION BREAKDOWN"
                    textSize = 11f
                    letterSpacing = 0.12f
                    typeface = theme.getAppTypeface(isBold = true)
                    setTextColor(subColor)
                    setPadding(0, dp(2), 0, dp(8))
                })
            }

            // 6. Scrollable Numbered List
            val scrollView = ScrollView(activity).apply {
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(if (reviewResult != null) 270 else 240)
                )
            }
            val listContainer = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
            }

            if (reviewResult != null && showAnswerReview) {
                val optLabels = listOf("A", "B", "C", "D")
                for (idx in reviewResult.questions.indices) {
                    val q = reviewResult.questions[idx]
                    val isDescriptive = q.type.equals("descriptive", ignoreCase = true)
                    val isNumerical = q.type.equals("numerical", ignoreCase = true) || (!isDescriptive && q.opts.isEmpty())
                    val answerSummaryLine: String
                    val attempted: Boolean
                    val isCorrect: Boolean
                    if (isDescriptive) {
                        val chosen = reviewResult.selectedAnswers[idx]
                        attempted = chosen != null
                        isCorrect = chosen == 1
                        answerSummaryLine = when (chosen) {
                            1 -> "Self-check: Got it"
                            0 -> "Self-check: Needs Review"
                            else -> "Self-check: Not marked"
                        }
                    } else if (isNumerical) {
                        val entered = reviewResult.enteredNumericalAnswers[idx]?.trim().orEmpty()
                        attempted = entered.isNotEmpty()
                        isCorrect = attempted && PyqPracticeSessionHelper.isNumericalCorrect(entered, q.numAns)
                        val userStr = if (attempted) entered else "Not attempted"
                        val correctStr = q.numAns ?: "--"
                        answerSummaryLine = "Your Answer: $userStr   •   Correct: $correctStr"
                    } else {
                        val chosen = reviewResult.selectedAnswers[idx]
                        attempted = chosen != null
                        isCorrect = attempted && q.ans != null && chosen == q.ans
                        val userStr = if (chosen != null) "Option ${optLabels.getOrElse(chosen - 1) { chosen.toString() }}" else "Not attempted"
                        val correctStr = if (q.ans != null) "Option ${optLabels.getOrElse(q.ans - 1) { q.ans.toString() }}" else "--"
                        answerSummaryLine = "Your Answer: $userStr   •   Correct: $correctStr"
                    }

                    val statusColor = when {
                        !attempted -> subColor
                        isCorrect -> 0xFF10B981.toInt()
                        isDescriptive -> 0xFFF59E0B.toInt()
                        else -> 0xFFEF4444.toInt()
                    }
                    val statusLabel = when {
                        !attempted -> "SKIPPED"
                        isDescriptive && isCorrect -> "GOT IT"
                        isDescriptive -> "REVIEW"
                        isCorrect -> "CORRECT"
                        else -> "INCORRECT"
                    }

                    val qCard = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        background = GradientDrawable().apply {
                            cornerRadius = dp(12).toFloat()
                            setColor(cardBg)
                            setStroke(dp(1), cardStroke)
                        }
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            bottomMargin = dp(8)
                        }
                    }

                    val topLine = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    topLine.addView(TextView(activity).apply {
                        text = "Q${idx + 1}"
                        textSize = 13.5f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(textColor)
                        layoutParams = LinearLayout.LayoutParams(dp(40), LinearLayout.LayoutParams.WRAP_CONTENT)
                    })
                    topLine.addView(TextView(activity).apply {
                        text = statusLabel
                        textSize = 10.5f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(statusColor)
                        background = GradientDrawable().apply {
                            cornerRadius = dp(6).toFloat()
                            setColor(Color.argb(26, Color.red(statusColor), Color.green(statusColor), Color.blue(statusColor)))
                        }
                        setPadding(dp(7), dp(2), dp(7), dp(2))
                    })
                    topLine.addView(View(activity).apply {
                        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                    })
                    topLine.addView(TextView(activity).apply {
                        text = PyqSessionStore.formatClock(reviewResult.questionElapsedMap[idx] ?: 0L)
                        textSize = 12f
                        fontFeatureSettings = "tnum"
                        setTextColor(subColor)
                    })
                    qCard.addView(topLine)

                    val previewText = PyqKatexWebViewHelper.toReadablePreview(q.q)
                    if (previewText.isNotEmpty()) {
                        qCard.addView(TextView(activity).apply {
                            text = previewText
                            textSize = 12.5f
                            setTextColor(textColor)
                            maxLines = 2
                            ellipsize = android.text.TextUtils.TruncateAt.END
                            setPadding(0, dp(5), 0, dp(4))
                        })
                    }

                    qCard.addView(TextView(activity).apply {
                        text = answerSummaryLine
                        textSize = 12f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(if (!attempted) subColor else statusColor)
                        setPadding(0, dp(2), 0, dp(2))
                    })

                    val actionRow = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(4), 0, dp(2))
                    }
                    val hasSol = q.sol.isNotBlank() || q.solImgs.isNotEmpty()
                    val solHolder = if (hasSol) {
                        LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            visibility = View.GONE
                            setPadding(0, dp(6), 0, 0)
                        }
                    } else null
                    if (hasSol && solHolder != null) {
                        var solLoaded = false
                        val toggleBtn = TextView(activity).apply {
                            text = "View Solution ▾"
                            textSize = 12f
                            typeface = theme.getAppTypeface(isBold = true)
                            setTextColor(primary)
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            setOnClickListener {
                                val showing = solHolder.visibility == View.VISIBLE
                                val animEnabled = android.animation.ValueAnimator.areAnimatorsEnabled()
                                val easeOut = android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f)
                                if (showing) {
                                    text = "View Solution ▾"
                                    if (animEnabled) {
                                        solHolder.animate().cancel()
                                        solHolder.animate()
                                            .alpha(0f)
                                            .translationY(-dp(4).toFloat())
                                            .setDuration(150L)
                                            .setInterpolator(easeOut)
                                            .withEndAction {
                                                solHolder.visibility = View.GONE
                                                solHolder.alpha = 1f
                                                solHolder.translationY = 0f
                                            }
                                            .start()
                                    } else {
                                        solHolder.visibility = View.GONE
                                    }
                                } else {
                                    solHolder.visibility = View.VISIBLE
                                    text = "Hide Solution ▴"
                                    if (animEnabled) {
                                        solHolder.animate().cancel()
                                        solHolder.alpha = 0f
                                        solHolder.translationY = -dp(6).toFloat()
                                        solHolder.animate()
                                            .alpha(1f)
                                            .translationY(0f)
                                            .setDuration(220L)
                                            .setInterpolator(easeOut)
                                            .start()
                                    }
                                    if (!solLoaded) {
                                        solLoaded = true
                                        if (q.solImgs.isEmpty()) {
                                            solHolder.addView(PyqKatexWebViewHelper.createView(activity, q.sol, isDark, 13))
                                        } else {
                                            activity.lifecycleScope.launch {
                                                val uris = PyqBankRepository.ensureDiagramFiles(activity, q.solImgs, reviewResult.examId)
                                                if (solHolder.parent != null) {
                                                    solHolder.removeAllViews()
                                                    solHolder.addView(PyqKatexWebViewHelper.createView(activity, q.sol, isDark, 13, uris))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        actionRow.addView(toggleBtn)
                    } else {
                        actionRow.addView(View(activity).apply {
                            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                        })
                    }
                    actionRow.addView(TextView(activity).apply {
                        text = "Report"
                        textSize = 11f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(subColor)
                        setPaddingRelative(dp(8), dp(2), 0, dp(2))
                        setOnClickListener {
                            PyqQuestionReportHelper.showReportDialog(
                                host = activity,
                                examId = reviewResult.examId,
                                subjectName = current.subjectName,
                                chapterName = current.title,
                                question = q
                            )
                        }
                    })
                    qCard.addView(actionRow)
                    if (solHolder != null) qCard.addView(solHolder)

                    listContainer.addView(qCard)
                }
            } else {
                for (lap in current.laps) {
                val delta = lap.durationSecs - avg
                val barColor = when {
                    avg > 0L && lap.durationSecs <= (avg * 0.85).toLong() -> 0xFF10B981.toInt()
                    avg > 0L && lap.durationSecs >= (avg * 1.35).toLong() -> 0xFFF59E0B.toInt()
                    else -> primary
                }

                val lapRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(cardBg)
                        setStroke(dp(1), cardStroke)
                    }
                    setPadding(dp(12), dp(9), dp(12), dp(9))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(6)
                    }
                }

                val topLine = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val qNumTv = TextView(activity).apply {
                    text = "Q${lap.questionNumber}"
                    textSize = 13.5f
                    typeface = theme.getAppTypeface(isBold = true)
                    setTextColor(textColor)
                    layoutParams = LinearLayout.LayoutParams(dp(46), LinearLayout.LayoutParams.WRAP_CONTENT)
                }
                val deltaText = when {
                    avg <= 0L -> ""
                    delta > 0L -> "+${delta}s vs avg"
                    delta < 0L -> "${delta}s vs avg"
                    else -> "on avg"
                }
                val deltaTv = TextView(activity).apply {
                    text = deltaText
                    textSize = 11.5f
                    setTextColor(
                        when {
                            delta > 0L && lap.durationSecs >= (avg * 1.35).toLong() -> 0xFFF59E0B.toInt()
                            delta < 0L -> 0xFF10B981.toInt()
                            else -> subColor
                        }
                    )
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val timeTv = TextView(activity).apply {
                    text = PyqSessionStore.formatClock(lap.durationSecs)
                    textSize = 14f
                    typeface = theme.getAppTypeface(isBold = true)
                    fontFeatureSettings = "tnum"
                    setTextColor(textColor)
                }
                topLine.addView(qNumTv)
                topLine.addView(deltaTv)
                topLine.addView(timeTv)
                lapRow.addView(topLine)

                // Relative pace bar
                val barBg = FrameLayout(activity).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(4).toFloat()
                        setColor(if (isDark) 0xFF262A38.toInt() else 0xFFE2E8F0.toInt())
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(4)
                    ).apply {
                        topMargin = dp(6)
                    }
                }
                val ratio = (lap.durationSecs.toFloat() / maxLapSecs.toFloat()).coerceIn(0.06f, 1f)
                val barFill = View(activity).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(4).toFloat()
                        setColor(barColor)
                    }
                    layoutParams = FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT)
                }
                barBg.addView(barFill)
                barBg.post {
                    val w = (barBg.width * ratio).toInt().coerceAtLeast(dp(6))
                    barFill.layoutParams = FrameLayout.LayoutParams(w, FrameLayout.LayoutParams.MATCH_PARENT)
                }
                lapRow.addView(barBg)

                listContainer.addView(lapRow)
                }
            }
            scrollView.addView(listContainer)
            contentHolder.addView(scrollView)

            val canRetryMistakes = current.wrongQuestionIds.isNotEmpty() && current.chapterFile.isNotBlank()
            if (canRetryMistakes) {
                val retryBtn = Button(activity).apply {
                    text = "Retry Mistakes (${current.wrongQuestionIds.size})"
                    textSize = 13.5f
                    isAllCaps = false
                    typeface = theme.getAppTypeface(isBold = true)
                    setTextColor(ThemeCoordinator.getContrastColor(primary))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(primary)
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(46)
                    ).apply {
                        topMargin = dp(14)
                    }
                    PyqUiPolish.attachPressScale(this)
                    setOnClickListener {
                        isEnabled = false
                        text = "Loading Mistakes..."
                        val examIdToLoad = current.examId.ifBlank { PyqBankRepository.DEFAULT_EXAM_ID }
                        val targetIds = current.wrongQuestionIds.toSet()
                        activity.lifecycleScope.launch {
                            val res = PyqBankRepository.fetchChapterQuestions(activity, current.chapterFile, examId = examIdToLoad)
                            res.onSuccess { allQs ->
                                val mistakeQs = allQs.filter { it.id in targetIds }
                                if (mistakeQs.isEmpty()) {
                                    AppToast.show(activity, "No matching mistake questions found")
                                    isEnabled = true
                                    text = "Retry Mistakes (${current.wrongQuestionIds.size})"
                                    return@onSuccess
                                }
                                dialog.dismiss()
                                val cleanChapter = current.title.removePrefix("PYQ • ").ifBlank { current.title }
                                PyqPracticeSessionHelper.show(
                                    host = activity,
                                    subjectName = current.subjectName,
                                    chapterName = cleanChapter,
                                    questions = mistakeQs,
                                    instantFeedback = true,
                                    examId = examIdToLoad,
                                    chapterFile = current.chapterFile
                                )
                            }.onFailure {
                                isEnabled = true
                                text = "Retry Mistakes (${current.wrongQuestionIds.size})"
                                AppToast.show(activity, "Could not load chapter questions")
                            }
                        }
                    }
                }
                contentHolder.addView(retryBtn)
            }

            // 7. Footer Buttons
            val footerRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(if (canRetryMistakes) 10 else 16), 0, 0)
            }
            if (showAllSessionsButton) {
                val allBtn = Button(activity).apply {
                    text = "All Sessions"
                    textSize = 13.5f
                    isAllCaps = false
                    typeface = theme.getAppTypeface(isBold = true)
                    setTextColor(textColor)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(cardBg)
                        setStroke(dp(1), cardStroke)
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        marginEnd = dp(10)
                    }
                    PyqUiPolish.attachPressScale(this)
                    setOnClickListener {
                        dialog.dismiss()
                        PyqHistorySectionHelper.showAllSessionsDialog(activity)
                    }
                }
                footerRow.addView(allBtn)
            }

            val doneBtn = Button(activity).apply {
                text = "Done"
                textSize = 13.5f
                isAllCaps = false
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(ThemeCoordinator.getContrastColor(primary))
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(primary)
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
                PyqUiPolish.attachPressScale(this)
                setOnClickListener { dialog.dismiss() }
            }
            footerRow.addView(doneBtn)
            contentHolder.addView(footerRow)

            FontStyleManager.applyRecursively(contentHolder)
        }

        renderContent()

        dialog.setContentView(root)
        dialog.window?.let { win ->
            win.setBackgroundDrawableResource(android.R.color.transparent)
            val width = (activity.resources.displayMetrics.widthPixels * 0.92f).toInt()
            win.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }
}
