package com.madeby.JAI

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Interactive Chapter PYQ Practice session runner with per-question timer,
 * KaTeX rendering, cached WebP diagrams, instant/test feedback, and PYQ History saving.
 */
object PyqPracticeSessionHelper {

    internal fun isNumericalCorrect(enteredRaw: String?, expectedRaw: String?): Boolean {
        val entered = enteredRaw?.trim().orEmpty()
        val expected = expectedRaw?.trim().orEmpty()
        if (entered.isEmpty() || expected.isEmpty()) return false
        if (entered.equals(expected, ignoreCase = true)) return true
        val eNum = entered.toDoubleOrNull()
        val xNum = expected.toDoubleOrNull()
        return eNum != null && xNum != null && kotlin.math.abs(eNum - xNum) <= 0.01
    }

    fun show(
        host: MainActivity,
        subjectName: String,
        chapterName: String,
        questions: List<PyqBankQuestion>,
        instantFeedback: Boolean,
        examId: String = PyqBankRepository.DEFAULT_EXAM_ID,
        chapterFile: String = ""
    ) {
        if (questions.isEmpty()) return

        val dialog = Dialog(host, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val theme = host.themeCoordinator
        val isDark = theme.isDarkMode()
        val primary = theme.primaryColor
        val textColor = theme.textColor
        val subColor = if (isDark) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val bgColor = if (isDark) 0xFF0B0D14.toInt() else 0xFFF8FAFC.toInt()
        val cardBg = if (isDark) 0xFF151823.toInt() else 0xFFFFFFFF.toInt()
        val strokeColor = if (isDark) 0xFF262A38.toInt() else 0xFFE2E8F0.toInt()

        fun dp(v: Int): Int = host.dp(v)

        var currentIndex = 0
        var isPaused = false
        var totalElapsedSecs = 0L
        var renderGeneration = 0
        val sessionStartedAtMs = System.currentTimeMillis()
        val questionElapsedMap = mutableMapOf<Int, Long>()
        val visitedQuestions = mutableSetOf(0)
        val selectedAnswers = mutableMapOf<Int, Int?>()
        val enteredNumericalAnswers = mutableMapOf<Int, String>()
        val checkedQuestions = mutableSetOf<Int>()

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(
                dp(16) + sysBars.left,
                dp(12) + sysBars.top,
                dp(16) + sysBars.right,
                dp(12) + sysBars.bottom
            )
            insets
        }

        // 1. Top Header Bar
        val topBar = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }

        val progressCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val qCounterTv = TextView(host).apply {
            textSize = 14f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(primary)
        }
        val chapterTv = TextView(host).apply {
            text = "$subjectName • $chapterName"
            textSize = 12f
            setTextColor(subColor)
            maxLines = 1
        }
        progressCol.addView(qCounterTv)
        progressCol.addView(chapterTv)
        topBar.addView(progressCol)

        val timerCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(dp(8), 0, dp(10), 0)
        }
        val qClockTv = TextView(host).apply {
            text = "00:00"
            textSize = 17f
            typeface = theme.getAppTypeface(isBold = true)
            fontFeatureSettings = "tnum"
            setTextColor(textColor)
        }
        val totalClockTv = TextView(host).apply {
            text = "Total 00:00"
            textSize = 11f
            fontFeatureSettings = "tnum"
            setTextColor(subColor)
        }
        timerCol.addView(qClockTv)
        timerCol.addView(totalClockTv)
        topBar.addView(timerCol)

        val finishTopBtn = TextView(host).apply {
            text = "Finish"
            textSize = 13f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(0xFFEF4444.toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0x1AEF4444)
                setStroke(dp(1), 0x44EF4444)
            }
            setPadding(dp(12), dp(7), dp(12), dp(7))
        }
        topBar.addView(finishTopBtn)
        root.addView(topBar)

        // 2. Scrollable Question + Options + Solution Area
        val scroll = ScrollView(host).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val bodyContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(bodyContainer)
        root.addView(scroll)

        // 3. Bottom Action Bar
        val bottomBar = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        val prevBtn = Button(host).apply {
            text = "Prev"
            textSize = 14f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(textColor)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(cardBg)
                setStroke(dp(1), strokeColor)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginEnd = dp(8)
            }
        }
        val pauseBtn = Button(host).apply {
            text = "Pause"
            textSize = 14f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(textColor)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(cardBg)
                setStroke(dp(1), strokeColor)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginEnd = dp(8)
            }
        }
        val nextBtn = Button(host).apply {
            text = "Next"
            textSize = 14f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(ThemeCoordinator.getContrastColor(primary))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(primary)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1.6f)
        }
        bottomBar.addView(prevBtn)
        bottomBar.addView(pauseBtn)
        bottomBar.addView(nextBtn)
        root.addView(bottomBar)

        // Live 1s timer handler
        val handler = Handler(Looper.getMainLooper())
        val tickRunnable = object : Runnable {
            override fun run() {
                if (!isPaused) {
                    totalElapsedSecs++
                    val nextQSecs = (questionElapsedMap[currentIndex] ?: 0L) + 1L
                    questionElapsedMap[currentIndex] = nextQSecs
                    qClockTv.text = PyqSessionStore.formatClock(nextQSecs)
                    totalClockTv.text = "Total ${PyqSessionStore.formatClock(totalElapsedSecs)}"
                }
                handler.postDelayed(this, 1000L)
            }
        }
        handler.postDelayed(tickRunnable, 1000L)
        fun destroyWebViewsIn(view: android.view.View) {
            when (view) {
                is android.webkit.WebView -> {
                    try {
                        view.stopLoading()
                        view.loadUrl("about:blank")
                        (view.parent as? android.view.ViewGroup)?.removeView(view)
                        view.destroy()
                    } catch (_: Exception) {}
                }
                is android.view.ViewGroup -> {
                    for (i in view.childCount - 1 downTo 0) {
                        destroyWebViewsIn(view.getChildAt(i))
                    }
                }
            }
        }

        dialog.setOnDismissListener {
            handler.removeCallbacks(tickRunnable)
            destroyWebViewsIn(bodyContainer)
        }

        fun appendRichBlock(container: LinearLayout, raw: String, relImages: List<String>, fontSize: Int = 15) {
            val hasRich = raw.contains('$') || raw.contains('\\') || raw.contains("[IMAGE]") ||
                raw.contains("**") || raw.contains("##") || raw.contains("`") ||
                raw.startsWith("|") || raw.contains("\n|") ||
                raw.startsWith("- ") || raw.contains("\n- ") ||
                relImages.isNotEmpty()
            if (!hasRich) {
                container.addView(TextView(host).apply {
                    text = raw
                    textSize = fontSize.toFloat()
                    setTextColor(textColor)
                    setLineSpacing(0f, 1.25f)
                })
                return
            }
            if (relImages.isEmpty()) {
                container.addView(PyqKatexWebViewHelper.createView(host, raw, isDark, fontSize))
                return
            }
            val holder = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            container.addView(holder)
            val expectedGen = renderGeneration
            host.lifecycleScope.launch {
                val uris = PyqBankRepository.ensureDiagramFiles(host, relImages, examId)
                if (expectedGen != renderGeneration || holder.parent == null) return@launch
                holder.removeAllViews()
                holder.addView(PyqKatexWebViewHelper.createView(host, raw, isDark, fontSize, uris))
            }
        }

        fun appendDiagrams(container: LinearLayout, relPaths: List<String>) {
            val maxImgWidthPx = (host.resources.displayMetrics.widthPixels * 0.80f).toInt()
            for (rel in relPaths) {
                val imgView = ImageView(host).apply {
                    adjustViewBounds = true
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    background = GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat()
                        setColor(0xFFFFFFFF.toInt())
                    }
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        topMargin = dp(8)
                        bottomMargin = dp(6)
                    }
                    maxWidth = maxImgWidthPx
                    maxHeight = dp(220)
                }
                container.addView(imgView)
                host.lifecycleScope.launch {
                    val bmp = PyqBankRepository.loadDiagramBitmap(host, rel, examId)
                    if (bmp != null) {
                        // Avoid blowing up tiny inline equation images into huge white boxes
                        val targetW = (bmp.width * host.resources.displayMetrics.density * 0.75f)
                            .toInt()
                            .coerceIn(dp(48), maxImgWidthPx)
                        val aspect = bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat()
                        val targetH = (targetW * aspect).toInt().coerceAtMost(dp(220))
                        imgView.layoutParams = LinearLayout.LayoutParams(
                            targetW + dp(16),
                            targetH + dp(16)
                        ).apply {
                            gravity = Gravity.CENTER_HORIZONTAL
                            topMargin = dp(8)
                            bottomMargin = dp(6)
                        }
                        imgView.setImageBitmap(bmp)
                    }
                }
            }
        }

        fun finalizeAndExit() {
            handler.removeCallbacks(tickRunnable)
            val recordedLaps = visitedQuestions.sorted().mapNotNull { idx ->
                val secs = questionElapsedMap[idx] ?: 0L
                if (secs >= 1L || idx == 0 && totalElapsedSecs > 0L) {
                    PyqQuestionLap(idx + 1, secs)
                } else {
                    null
                }
            }

            val matchedSubject = SubjectTagManager.getAllSubjects(host)
                .firstOrNull { it.name.equals(subjectName, ignoreCase = true) }
            val endedAtMs = System.currentTimeMillis()

            if (totalElapsedSecs >= 60L) {
                val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val sp = host.getSharedPreferences("StudyTimerPrefs", android.content.Context.MODE_PRIVATE)
                val curFocus = sp.getLong("${todayStr}_focus_total", 0L)
                sp.edit().putLong("${todayStr}_focus_total", curFocus + totalElapsedSecs).apply()
                val blockStartMs = (endedAtMs - (totalElapsedSecs * 1000L)).coerceAtLeast(0L)
                TimelineLogger.addBlock(
                    context = host,
                    startMs = blockStartMs,
                    endMs = endedAtMs,
                    state = TimerState.STUDYING.name,
                    subId = matchedSubject?.id,
                    subName = matchedSubject?.name ?: subjectName,
                    subColor = matchedSubject?.colorHex ?: "#3B82F6"
                )
                host.statsDirty = true
                host.tabPageCache.clear()
                host.invalidateStatsCache()
                host.recalculateStreak(todayExtra = totalElapsedSecs)
                CoroutineScope(Dispatchers.IO).launch {
                    if (AuthManager.isLoggedIn(host)) {
                        CloudSyncManager.syncDataToCloud(host)
                    }
                }
            }

            var correctCount = 0
            var incorrectCount = 0
            var skippedCount = 0
            val wrongQuestionIds = mutableListOf<String>()
            for (idx in questions.indices) {
                val qItem = questions[idx]
                val isDescriptive = qItem.type.equals("descriptive", ignoreCase = true)
                val isNumerical = qItem.type.equals("numerical", ignoreCase = true) || (!isDescriptive && qItem.opts.isEmpty())
                val attempted = when {
                    isDescriptive -> selectedAnswers[idx] != null
                    isNumerical -> !enteredNumericalAnswers[idx]?.trim().isNullOrEmpty()
                    else -> selectedAnswers[idx] != null
                }
                if (!attempted) {
                    skippedCount++
                    if (qItem.id.isNotBlank()) wrongQuestionIds.add(qItem.id)
                } else {
                    val isCorrect = when {
                        isDescriptive -> selectedAnswers[idx] == 1
                        isNumerical -> isNumericalCorrect(enteredNumericalAnswers[idx], qItem.numAns)
                        else -> qItem.ans != null && selectedAnswers[idx] == qItem.ans
                    }
                    if (isCorrect) {
                        correctCount++
                    } else {
                        incorrectCount++
                        if (qItem.id.isNotBlank()) wrongQuestionIds.add(qItem.id)
                    }
                }
            }

            val savedRecord = if (recordedLaps.isNotEmpty()) {
                val rec = PyqSessionStore.createSessionRecord(
                    subjectId = matchedSubject?.id ?: "",
                    subjectName = subjectName,
                    subjectColorHex = matchedSubject?.colorHex ?: "#3B82F6",
                    startedAtMs = sessionStartedAtMs,
                    endedAtMs = endedAtMs,
                    totalDurationSecs = totalElapsedSecs,
                    laps = recordedLaps,
                    customTitle = "PYQ • $chapterName",
                    correctCount = correctCount,
                    incorrectCount = incorrectCount,
                    skippedCount = skippedCount,
                    examId = examId,
                    chapterFile = chapterFile,
                    wrongQuestionIds = wrongQuestionIds
                )
                PyqSessionStore.saveSession(host, rec)
                rec
            } else {
                PyqSessionStore.createSessionRecord(
                    subjectId = matchedSubject?.id ?: "",
                    subjectName = subjectName,
                    subjectColorHex = matchedSubject?.colorHex ?: "#3B82F6",
                    startedAtMs = sessionStartedAtMs,
                    endedAtMs = endedAtMs,
                    totalDurationSecs = totalElapsedSecs,
                    laps = listOf(PyqQuestionLap(1, questionElapsedMap[0] ?: 0L)),
                    customTitle = "PYQ • $chapterName",
                    correctCount = correctCount,
                    incorrectCount = incorrectCount,
                    skippedCount = skippedCount,
                    examId = examId,
                    chapterFile = chapterFile,
                    wrongQuestionIds = wrongQuestionIds
                )
            }

            val reviewResult = PyqReviewResult(
                questions = questions,
                selectedAnswers = selectedAnswers.toMap(),
                enteredNumericalAnswers = enteredNumericalAnswers.toMap(),
                questionElapsedMap = questionElapsedMap.toMap(),
                instantFeedback = instantFeedback,
                examId = examId
            )

            dialog.dismiss()
            PyqReportDialogHelper.show(
                activity = host,
                initialRecord = savedRecord,
                reviewResult = reviewResult
            )
        }

        fun renderQuestion() {
            renderGeneration++
            destroyWebViewsIn(bodyContainer)
            bodyContainer.removeAllViews()
            scroll.scrollTo(0, 0)

            val q = questions[currentIndex]
            visitedQuestions.add(currentIndex)
            qCounterTv.text = "Question ${currentIndex + 1} of ${questions.size}"
            prevBtn.isEnabled = currentIndex > 0
            prevBtn.alpha = if (currentIndex > 0) 1f else 0.45f
            nextBtn.text = if (currentIndex == questions.lastIndex) "Finish" else "Next"

            // Prefetch current question's solution + next 3 questions' images in background
            val prefetchEnd = (currentIndex + 4).coerceAtMost(questions.size)
            val prefetchSlice = questions.subList(currentIndex, prefetchEnd)
            host.lifecycleScope.launch(Dispatchers.IO) {
                PyqBankRepository.prefetchQuestions(host, prefetchSlice, examId)
            }

            // Question Card
            val qCard = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(cardBg)
                    setStroke(dp(1), strokeColor)
                }
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(12)
                }
            }

            val metaRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(8))
            }
            val diffColor = when (q.difficulty.lowercase()) {
                "easy" -> 0xFF10B981.toInt()
                "hard" -> 0xFFEF4444.toInt()
                else -> 0xFFF59E0B.toInt()
            }
            metaRow.addView(TextView(host).apply {
                text = q.difficulty.uppercase()
                textSize = 10.5f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(diffColor)
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(Color.argb(28, Color.red(diffColor), Color.green(diffColor), Color.blue(diffColor)))
                }
                setPadding(dp(8), dp(3), dp(8), dp(3))
            })
            if (q.subtopic.isNotBlank()) {
                metaRow.addView(TextView(host).apply {
                    text = "  •  ${q.subtopic}"
                    textSize = 12f
                    setTextColor(subColor)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
            } else {
                metaRow.addView(View(host).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
            }
            metaRow.addView(TextView(host).apply {
                text = "Report"
                textSize = 11f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(subColor)
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(if (isDark) 0xFF1E2230.toInt() else 0xFFF1F5F9.toInt())
                    setStroke(dp(1), strokeColor)
                }
                setPaddingRelative(dp(8), dp(3), dp(8), dp(3))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(8)
                }
                isClickable = true
                isFocusable = true
                PyqUiPolish.attachPressScale(this)
                setOnClickListener {
                    PyqQuestionReportHelper.showReportDialog(
                        host = host,
                        examId = examId,
                        subjectName = subjectName,
                        chapterName = chapterName,
                        question = q
                    )
                }
            })
            qCard.addView(metaRow)
            appendRichBlock(qCard, q.q, q.qImgs, 15)
            bodyContainer.addView(qCard)

            val solutionContainer = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            fun showSolutionCard(forceRebuild: Boolean = false) {
                if (!instantFeedback || !checkedQuestions.contains(currentIndex)) return
                if (forceRebuild) solutionContainer.removeAllViews()
                if (solutionContainer.childCount > 0) return
                val isDescriptive = q.type.equals("descriptive", ignoreCase = true)
                val isNumerical = q.type.equals("numerical", ignoreCase = true) || (!isDescriptive && q.opts.isEmpty())
                val descChoice = if (isDescriptive) selectedAnswers[currentIndex] else null
                val isCorrect = when {
                    isDescriptive -> descChoice == 1
                    isNumerical -> isNumericalCorrect(enteredNumericalAnswers[currentIndex], q.numAns)
                    else -> selectedAnswers[currentIndex] == q.ans
                }
                val accentColor = when {
                    isDescriptive && descChoice == null -> primary
                    isDescriptive && descChoice == 0 -> 0xFFF59E0B.toInt()
                    isCorrect -> 0xFF10B981.toInt()
                    else -> 0xFFEF4444.toInt()
                }
                val solBgColor = when {
                    isDescriptive && descChoice == null -> cardBg
                    isDescriptive && descChoice == 0 -> if (isDark) 0xFF241D12.toInt() else 0xFFFFFBEB.toInt()
                    isCorrect -> if (isDark) 0xFF121C24.toInt() else 0xFFF0FDF4.toInt()
                    else -> if (isDark) 0xFF231419.toInt() else 0xFFFEF2F2.toInt()
                }
                val solCard = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        cornerRadius = dp(16).toFloat()
                        setColor(solBgColor)
                        setStroke(dp(1), Color.argb(72, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)))
                    }
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(6)
                        bottomMargin = dp(12)
                    }
                }
                val ansLabel = when {
                    isDescriptive -> when (descChoice) {
                        1 -> "Model Answer • Got it"
                        0 -> "Model Answer • Needs Review"
                        else -> "Model Answer"
                    }
                    q.ans != null -> {
                        val optLetter = listOf("A", "B", "C", "D").getOrElse(q.ans - 1) { q.ans.toString() }
                        if (isCorrect) "Correct! (Option $optLetter)" else "Incorrect — Correct Answer: Option $optLetter"
                    }
                    q.numAns != null -> {
                        val yours = enteredNumericalAnswers[currentIndex]?.trim().orEmpty()
                        if (isCorrect) "Correct! (${q.numAns})" else "Incorrect (You entered: $yours) — Correct Answer: ${q.numAns}"
                    }
                    else -> "Solution"
                }
                solCard.addView(TextView(host).apply {
                    text = ansLabel
                    textSize = 13f
                    typeface = theme.getAppTypeface(isBold = true)
                    setTextColor(accentColor)
                    setPadding(0, 0, 0, dp(6))
                })
                if (q.sol.isNotBlank() || q.solImgs.isNotEmpty()) {
                    appendRichBlock(solCard, q.sol, q.solImgs, 14)
                }
                solutionContainer.addView(solCard)
                FontStyleManager.applyRecursively(solutionContainer)
            }

            if (q.type.equals("descriptive", ignoreCase = true)) {
                val qIdxForDesc = currentIndex
                val alreadyRevealed = checkedQuestions.contains(qIdxForDesc)

                val selfCheckContainer = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    visibility = if (alreadyRevealed) View.VISIBLE else View.GONE
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(12)
                    }
                }

                val showAnsBtn = Button(host).apply {
                    text = "Show Model Answer"
                    textSize = 14f
                    isAllCaps = false
                    typeface = theme.getAppTypeface(isBold = true)
                    visibility = if (alreadyRevealed) View.GONE else View.VISIBLE
                    setTextColor(ThemeCoordinator.getContrastColor(primary))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(primary)
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(46)
                    ).apply {
                        bottomMargin = dp(10)
                    }
                    PyqUiPolish.attachPressScale(this)
                    setOnClickListener {
                        checkedQuestions.add(qIdxForDesc)
                        visibility = View.GONE
                        showSolutionCard()
                        selfCheckContainer.visibility = View.VISIBLE
                    }
                }
                bodyContainer.addView(showAnsBtn)

                val partRegex = Regex("(?m)(?:^|\\n)\\s*(\\(?(?:i{1,3}|iv|v|vi)\\)|\\d+\\.)\\s+")
                val partMatches = partRegex.findAll(q.sol).toList()
                if (partMatches.size >= 2 && !alreadyRevealed) {
                    val partsRow = LinearLayout(host).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(10) }
                    }
                    for (idx in partMatches.indices) {
                        val label = partMatches[idx].groupValues[1].trim()
                        val start = partMatches[idx].range.first
                        val end = if (idx + 1 < partMatches.size) partMatches[idx + 1].range.first else q.sol.length
                        val partText = q.sol.substring(start, end).trim()
                        partsRow.addView(Button(host).apply {
                            text = "Ans $label"
                            textSize = 11.5f
                            isAllCaps = false
                            setTextColor(primary)
                            background = GradientDrawable().apply {
                                cornerRadius = dp(10).toFloat()
                                setColor(cardBg)
                                setStroke(dp(1), strokeColor)
                            }
                            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                                if (idx + 1 < partMatches.size) marginEnd = dp(4)
                            }
                            setOnClickListener {
                                isEnabled = false
                                val card = LinearLayout(host).apply {
                                    orientation = LinearLayout.VERTICAL
                                    background = GradientDrawable().apply {
                                        cornerRadius = dp(12).toFloat()
                                        setColor(if (isDark) 0xFF151923.toInt() else 0xFFF8FAFC.toInt())
                                        setStroke(dp(1), strokeColor)
                                    }
                                    setPadding(dp(12), dp(10), dp(12), dp(10))
                                    layoutParams = LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT,
                                        LinearLayout.LayoutParams.WRAP_CONTENT
                                    ).apply { bottomMargin = dp(6) }
                                }
                                appendRichBlock(card, partText, emptyList(), 13)
                                solutionContainer.addView(card)
                            }
                        })
                    }
                    bodyContainer.addView(partsRow)
                }

                selfCheckContainer.addView(TextView(host).apply {
                    text = "SELF-CHECK AFTER REVIEWING"
                    textSize = 10.5f
                    letterSpacing = 0.12f
                    typeface = theme.getAppTypeface(isBold = true)
                    setTextColor(subColor)
                    setPadding(0, dp(2), 0, dp(8))
                })

                val descRow = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                lateinit var gotItBtn: Button
                lateinit var reviewBtn: Button

                fun refreshDescSelfCheckButtons() {
                    val choice = selectedAnswers[qIdxForDesc]
                    val gotItSelected = choice == 1
                    val reviewSelected = choice == 0

                    gotItBtn.setTextColor(if (gotItSelected) 0xFFFFFFFF.toInt() else 0xFF10B981.toInt())
                    gotItBtn.background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(if (gotItSelected) 0xFF10B981.toInt() else if (isDark) 0x1A10B981 else 0x1210B981)
                        setStroke(dp(if (gotItSelected) 0 else 1), 0x5510B981)
                    }

                    reviewBtn.setTextColor(if (reviewSelected) 0xFFFFFFFF.toInt() else 0xFFF59E0B.toInt())
                    reviewBtn.background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(if (reviewSelected) 0xFFF59E0B.toInt() else if (isDark) 0x1AF59E0B else 0x12F59E0B)
                        setStroke(dp(if (reviewSelected) 0 else 1), 0x55F59E0B)
                    }
                }

                gotItBtn = Button(host).apply {
                    text = "Got it ✓"
                    textSize = 13.5f
                    isAllCaps = false
                    typeface = theme.getAppTypeface(isBold = true)
                    layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(10) }
                    PyqUiPolish.attachPressScale(this)
                    setOnClickListener {
                        selectedAnswers[qIdxForDesc] = 1
                        checkedQuestions.add(qIdxForDesc)
                        try { it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } catch (_: Exception) {}
                        refreshDescSelfCheckButtons()
                        showSolutionCard(forceRebuild = true)
                    }
                }
                reviewBtn = Button(host).apply {
                    text = "Needs Review"
                    textSize = 13.5f
                    isAllCaps = false
                    typeface = theme.getAppTypeface(isBold = true)
                    layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f)
                    PyqUiPolish.attachPressScale(this)
                    setOnClickListener {
                        selectedAnswers[qIdxForDesc] = 0
                        checkedQuestions.add(qIdxForDesc)
                        try { it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } catch (_: Exception) {}
                        refreshDescSelfCheckButtons()
                        showSolutionCard(forceRebuild = true)
                    }
                }
                refreshDescSelfCheckButtons()
                descRow.addView(gotItBtn)
                descRow.addView(reviewBtn)
                selfCheckContainer.addView(descRow)

                bodyContainer.addView(solutionContainer)
                bodyContainer.addView(selfCheckContainer)
                showSolutionCard()
            } else if (!q.type.equals("numerical", ignoreCase = true) && q.opts.isNotEmpty()) {
                val labels = listOf("A", "B", "C", "D")
                val optionViews = mutableListOf<Triple<Int, LinearLayout, TextView>>()

                fun refreshOptionStyles() {
                    val isCheckedNow = checkedQuestions.contains(currentIndex)
                    val chosenNow = selectedAnswers[currentIndex]
                    for ((optNum, card, badgeTv) in optionViews) {
                        val isSelected = chosenNow == optNum
                        val isCorrectOpt = q.ans == optNum
                        val optBgColor = when {
                            instantFeedback && isCheckedNow && isCorrectOpt -> 0x2210B981
                            instantFeedback && isCheckedNow && isSelected && !isCorrectOpt -> 0x22EF4444
                            isSelected -> host.tintedColor(primary, if (isDark) 40 else 25)
                            else -> cardBg
                        }
                        val optStrokeColor = when {
                            instantFeedback && isCheckedNow && isCorrectOpt -> 0xFF10B981.toInt()
                            instantFeedback && isCheckedNow && isSelected && !isCorrectOpt -> 0xFFEF4444.toInt()
                            isSelected -> primary
                            else -> strokeColor
                        }
                        card.background = GradientDrawable().apply {
                            cornerRadius = dp(14).toFloat()
                            setColor(optBgColor)
                            setStroke(
                                dp(if (isSelected || (instantFeedback && isCheckedNow && isCorrectOpt)) 2 else 1),
                                optStrokeColor
                            )
                        }
                        badgeTv.setTextColor(if (isSelected) primary else textColor)
                    }
                }

                for (i in q.opts.indices) {
                    val optNum = i + 1
                    val optCard = object : LinearLayout(host) {
                        override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true
                    }.apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            bottomMargin = dp(8)
                        }
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            if (instantFeedback && checkedQuestions.contains(currentIndex)) return@setOnClickListener
                            selectedAnswers[currentIndex] = optNum
                            if (instantFeedback) checkedQuestions.add(currentIndex)
                            try { it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } catch (_: Exception) {}
                            refreshOptionStyles()
                            showSolutionCard()
                        }
                    }

                    val badgeTv = TextView(host).apply {
                        text = labels.getOrElse(i) { "$optNum" }
                        textSize = 13f
                        typeface = theme.getAppTypeface(isBold = true)
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(if (isDark) 0xFF232736.toInt() else 0xFFF1F5F9.toInt())
                        }
                        layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply {
                            marginEnd = dp(10)
                        }
                    }
                    optCard.addView(badgeTv)

                    val optTextHolder = LinearLayout(host).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    val relOptImgs = q.optImgs.getOrElse(i) { emptyList() }
                    appendRichBlock(optTextHolder, q.opts[i], relOptImgs, 14)
                    optCard.addView(optTextHolder)
                    optionViews.add(Triple(optNum, optCard, badgeTv))
                    bodyContainer.addView(optCard)
                }
                refreshOptionStyles()
            } else {
                // Numerical input card
                val numCard = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(cardBg)
                        setStroke(dp(1), strokeColor)
                    }
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(10)
                    }
                }
                val qIdxForInput = currentIndex
                val numInput = EditText(host).apply {
                    hint = "Enter numerical answer"
                    setText(enteredNumericalAnswers[qIdxForInput] ?: "")
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                        android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or
                        android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
                    setHintTextColor(subColor)
                    setTextColor(textColor)
                    isEnabled = !(instantFeedback && checkedQuestions.contains(qIdxForInput))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                        override fun afterTextChanged(s: Editable?) {
                            val txt = s?.toString()?.trim().orEmpty()
                            if (txt.isEmpty()) {
                                enteredNumericalAnswers.remove(qIdxForInput)
                            } else {
                                enteredNumericalAnswers[qIdxForInput] = txt
                            }
                        }
                    })
                }
                numCard.addView(numInput)
                if (instantFeedback) {
                    val checkBtn = Button(host).apply {
                        text = if (checkedQuestions.contains(qIdxForInput)) "Checked" else "Check"
                        textSize = 13f
                        isEnabled = !checkedQuestions.contains(qIdxForInput)
                        setTextColor(ThemeCoordinator.getContrastColor(primary))
                        background = GradientDrawable().apply {
                            cornerRadius = dp(10).toFloat()
                            setColor(primary)
                        }
                        setOnClickListener {
                            val entered = numInput.text?.toString()?.trim().orEmpty()
                            if (entered.isEmpty()) {
                                AppToast.show(host, "Enter a numerical answer first")
                                return@setOnClickListener
                            }
                            enteredNumericalAnswers[qIdxForInput] = entered
                            checkedQuestions.add(qIdxForInput)
                            numInput.isEnabled = false
                            isEnabled = false
                            text = "Checked"
                            showSolutionCard()
                        }
                    }
                    numCard.addView(checkBtn)
                }
                bodyContainer.addView(numCard)
            }

            if (!q.type.equals("descriptive", ignoreCase = true)) {
                bodyContainer.addView(solutionContainer)
                showSolutionCard()
            }

            FontStyleManager.applyRecursively(root)
        }

        prevBtn.setOnClickListener {
            if (currentIndex <= 0) return@setOnClickListener
            try { it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) } catch (_: Exception) {}
            currentIndex--
            qClockTv.text = PyqSessionStore.formatClock(questionElapsedMap[currentIndex] ?: 0L)
            renderQuestion()
        }

        pauseBtn.setOnClickListener {
            isPaused = !isPaused
            pauseBtn.text = if (isPaused) "Resume" else "Pause"
        }

        nextBtn.setOnClickListener {
            try { it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) } catch (_: Exception) {}
            if (currentIndex < questions.lastIndex) {
                currentIndex++
                qClockTv.text = PyqSessionStore.formatClock(questionElapsedMap[currentIndex] ?: 0L)
                renderQuestion()
            } else {
                finalizeAndExit()
            }
        }

        finishTopBtn.setOnClickListener {
            DialogFactory.showConfirmationDialog(
                context = host,
                themeCoordinator = theme,
                title = "Finish PYQ Practice?",
                message = "Save your progress and open the session report?",
                positiveText = "Finish",
                negativeText = "Continue"
            ) {
                finalizeAndExit()
            }
        }

        var isExitDialogShowing = false
        fun showExitPromptDialog() {
            if (isExitDialogShowing) return
            isExitDialogShowing = true

            val exitDialog = Dialog(host)
            exitDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            exitDialog.setOnDismissListener { isExitDialogShowing = false }

            val exitRoot = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = theme.createDialogBackground(24f)
                setPadding(dp(20), dp(20), dp(20), dp(18))
            }

            exitRoot.addView(TextView(host).apply {
                text = "Leave PYQ Practice?"
                textSize = 17f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(textColor)
                setPadding(0, 0, 0, dp(6))
            })

            exitRoot.addView(TextView(host).apply {
                text = "Your current progress isn't saved yet. Finish & save your session, or leave without saving?"
                textSize = 13f
                setTextColor(subColor)
                setPadding(0, 0, 0, dp(16))
            })

            exitRoot.addView(Button(host).apply {
                text = "Finish & Leave"
                setTextColor(theme.getContrastTextColorFor(primary))
                textSize = 13.5f
                typeface = theme.getAppTypeface(isBold = true)
                background = theme.createButtonBackground(primary)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(44)
                ).apply { setMargins(0, 0, 0, dp(8)) }
                setOnClickListener {
                    exitDialog.dismiss()
                    finalizeAndExit()
                }
            })

            exitRoot.addView(Button(host).apply {
                text = "Leave Without Saving"
                setTextColor(0xFFEF4444.toInt())
                textSize = 13.5f
                typeface = theme.getAppTypeface(isBold = true)
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(0x1AEF4444)
                    setStroke(dp(1), 0x66EF4444)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(42)
                ).apply { setMargins(0, 0, 0, dp(8)) }
                setOnClickListener {
                    exitDialog.dismiss()
                    dialog.dismiss()
                }
            })

            exitRoot.addView(Button(host).apply {
                text = "Continue Practice"
                setTextColor(textColor)
                textSize = 13f
                typeface = theme.getAppTypeface(isBold = true)
                background = theme.createGlassChip(host.tintedColor(textColor, 28), 14f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(42)
                )
                setOnClickListener { exitDialog.dismiss() }
            })

            exitDialog.setContentView(exitRoot)
            exitDialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setGravity(Gravity.CENTER)
                setLayout(
                    (host.resources.displayMetrics.widthPixels * 0.88f).toInt(),
                    WindowManager.LayoutParams.WRAP_CONTENT
                )
            }
            exitDialog.show()
        }

        dialog.setCancelable(false)
        dialog.setCanceledOnTouchOutside(false)
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK &&
                event.action == android.view.KeyEvent.ACTION_UP &&
                !event.isCanceled
            ) {
                showExitPromptDialog()
                true
            } else {
                keyCode == android.view.KeyEvent.KEYCODE_BACK
            }
        }

        renderQuestion()
        dialog.setContentView(root)
        dialog.window?.let { win ->
            WindowCompat.setDecorFitsSystemWindows(win, false)
            win.setBackgroundDrawable(ColorDrawable(bgColor))
            win.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            win.statusBarColor = bgColor
            win.navigationBarColor = bgColor
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                win.attributes = win.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        dialog.show()
    }
}
