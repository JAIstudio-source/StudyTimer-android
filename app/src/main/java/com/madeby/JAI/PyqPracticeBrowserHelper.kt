package com.madeby.JAI

import android.app.Dialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Multi-exam, chapter-wise & difficulty-filtered PYQ browser backed by PyqBankRepository.
 */
object PyqPracticeBrowserHelper {

    fun show(host: MainActivity, initialExam: PyqExam = PyqExam.JEE_MAIN) {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val theme = host.themeCoordinator
        val isDark = theme.isDarkMode()
        val primary = theme.primaryColor
        val textColor = theme.textColor
        val subColor = if (isDark) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val sheetBg = if (isDark) 0xFF0F111A.toInt() else 0xFFFFFFFF.toInt()
        val cardBg = if (isDark) 0xFF171A24.toInt() else 0xFFF8FAFC.toInt()
        val elevatedBg = if (isDark) 0xFF1E2230.toInt() else 0xFFF1F5F9.toInt()
        val strokeColor = if (isDark) 0xFF262A38.toInt() else 0xFFE2E8F0.toInt()

        fun dp(v: Int): Int = host.dp(v)

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(sheetBg)
                setStroke(dp(1), if (isDark) 0x33FFFFFF.toInt() else 0x40CBD5E1.toInt())
            }
            setPadding(dp(18), dp(16), dp(18), dp(18))
        }

        // Header
        val headerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(14))
        }
        val titleCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val examBadgeTv = TextView(host).apply {
            text = initialExam.badge + " PYQ BANK"
            textSize = 11f
            letterSpacing = 0.14f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(primary)
        }
        titleCol.addView(examBadgeTv)
        val headerTitleTv = TextView(host).apply {
            text = "Practice by Chapter & Difficulty"
            textSize = 17f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(textColor)
        }
        titleCol.addView(headerTitleTv)
        val headerSubTv = TextView(host).apply {
            text = initialExam.subtitle
            textSize = 11.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(subColor)
            setPadding(0, dp(2), 0, 0)
        }
        titleCol.addView(headerSubTv)
        headerRow.addView(titleCol)

        var selectedExam = initialExam
        var currentIndex: PyqBankIndex? = null
        var selectedSubjectId = ""
        var searchQuery = ""

        lateinit var loadIndex: (Boolean) -> Unit

        val refreshBtn = PyqUiPolish.makeCircleDrawableButton(
            host = host,
            iconRes = R.drawable.ic_refresh,
            tint = primary,
            bgColor = elevatedBg,
            strokeColor = strokeColor,
            contentDesc = "Refresh PYQ bank",
            iconSizeDp = 18
        ) { loadIndex(true) }
        headerRow.addView(refreshBtn)
        headerRow.addView(
            PyqUiPolish.makeCircleIconButton(
                host = host,
                symbol = "✕",
                tint = subColor,
                bgColor = elevatedBg,
                strokeColor = strokeColor,
                contentDesc = "Close"
            ) { dialog.dismiss() }
        )
        root.addView(headerRow)

        // Exam Category Selector (Segmented Pill Bar)
        val examBar = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(elevatedBg)
                setStroke(dp(1), strokeColor)
            }
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }
        root.addView(examBar)

        // Subject Category Tabs (Horizontal Scroll for 3-4+ subjects)
        val subjectScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPaddingRelative(0, 0, dp(16), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(40)
            ).apply {
                bottomMargin = dp(10)
            }
        }
        val subjectTabsRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        subjectScroll.addView(subjectTabsRow)
        root.addView(subjectScroll)

        // Search Box
        val searchBox = EditText(host).apply {
            hint = "Search chapters..."
            setHintTextColor(subColor)
            setTextColor(textColor)
            textSize = 13.5f
            isSingleLine = true
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(cardBg)
                setStroke(dp(1), strokeColor)
            }
            setPaddingRelative(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
        }
        root.addView(searchBox)

        // Fixed-height content stage so switching exams never resizes or shakes the dialog
        val contentStage = FrameLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (host.resources.displayMetrics.heightPixels * 0.50f).toInt()
            )
        }

        val loadingBar = ProgressBar(host).apply {
            layoutParams = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER)
        }
        contentStage.addView(loadingBar)

        val errorTv = TextView(host).apply {
            visibility = View.GONE
            textSize = 13f
            setTextColor(0xFFEF4444.toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(if (isDark) 0x22EF4444 else 0x14EF4444)
                setStroke(dp(1), 0x44EF4444)
            }
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ).apply {
                topMargin = dp(8)
            }
        }
        contentStage.addView(errorTv)

        val scroll = ScrollView(host).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        val listHolder = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listHolder)
        contentStage.addView(scroll)
        root.addView(contentStage)

        fun renderExamTabs() {
            examBar.removeAllViews()
            for (exam in PyqExam.values()) {
                val active = exam == selectedExam
                examBar.addView(TextView(host).apply {
                    text = exam.title
                    textSize = 12.5f
                    typeface = theme.getAppTypeface(isBold = active)
                    gravity = Gravity.CENTER
                    setTextColor(if (active) ThemeCoordinator.getContrastColor(primary) else subColor)
                    background = if (active) {
                        GradientDrawable().apply {
                            cornerRadius = dp(10).toFloat()
                            setColor(primary)
                        }
                    } else null
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        if (selectedExam != exam) {
                            selectedExam = exam
                            selectedSubjectId = ""
                            searchQuery = ""
                            searchBox.setText("")
                            examBadgeTv.text = "${exam.badge} PYQ BANK"
                            headerSubTv.text = exam.subtitle
                            renderExamTabs()
                            loadIndex(false)
                        }
                    }
                })
            }
        }

        fun renderChapters() {
            val idx = currentIndex ?: return
            subjectTabsRow.removeAllViews()
            listHolder.removeAllViews()

            headerSubTv.text = "${selectedExam.subtitle}  •  ${idx.totalQuestions} Qs"

            if (idx.subjects.isNotEmpty() && idx.subjects.none { it.id == selectedSubjectId }) {
                selectedSubjectId = idx.subjects.first().id
            }

            for (subj in idx.subjects) {
                val active = subj.id == selectedSubjectId
                val pill = TextView(host).apply {
                    text = "${subj.name} (${subj.total})"
                    textSize = 12.5f
                    typeface = theme.getAppTypeface(isBold = true)
                    gravity = Gravity.CENTER
                    setTextColor(if (active) ThemeCoordinator.getContrastColor(primary) else textColor)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(if (active) primary else cardBg)
                        if (!active) setStroke(dp(1), strokeColor)
                    }
                    setPadding(dp(14), dp(8), dp(14), dp(8))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = dp(8)
                    }
                    setOnClickListener {
                        selectedSubjectId = subj.id
                        renderChapters()
                    }
                }
                subjectTabsRow.addView(pill)
            }

            val subject = idx.subjects.firstOrNull { it.id == selectedSubjectId } ?: idx.subjects.firstOrNull()
            if (subject == null) return

            val filtered = if (searchQuery.isBlank()) {
                subject.chapters
            } else {
                val q = searchQuery.trim().lowercase()
                subject.chapters.filter { it.name.lowercase().contains(q) }
            }

            if (filtered.isEmpty()) {
                listHolder.addView(TextView(host).apply {
                    text = "No chapters match \"$searchQuery\""
                    textSize = 13.5f
                    gravity = Gravity.CENTER
                    setTextColor(subColor)
                    setPadding(dp(8), dp(24), dp(8), dp(24))
                })
                return
            }

            for (ch in filtered) {
                val cached = PyqBankRepository.isChapterCached(host, ch.file, selectedExam.id)
                val row = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(cardBg)
                        setStroke(dp(1), strokeColor)
                    }
                    setPaddingRelative(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(8)
                    }
                    isClickable = true
                    isFocusable = true
                    PyqUiPolish.attachPressScale(this, scale = 0.98f)
                    setOnClickListener {
                        showChapterSetupDialog(host, selectedExam, subject.name, ch) {
                            dialog.dismiss()
                        }
                    }
                }

                val leftCol = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val topLine = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                topLine.addView(TextView(host).apply {
                    text = ch.name
                    textSize = 14.5f
                    typeface = theme.getAppTypeface(isBold = true)
                    setTextColor(textColor)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                if (cached) {
                    topLine.addView(TextView(host).apply {
                        text = "Offline ✓"
                        textSize = 10.5f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(0xFF10B981.toInt())
                        background = GradientDrawable().apply {
                            cornerRadius = dp(8).toFloat()
                            setColor(if (isDark) 0x2210B981 else 0x1410B981)
                        }
                        setPadding(dp(7), dp(2), dp(7), dp(2))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            marginStart = dp(6)
                        }
                    })
                }
                leftCol.addView(topLine)

                val metaLine = TextView(host).apply {
                    text = "${ch.total} Qs  •  Easy ${ch.easy}  •  Med ${ch.medium}  •  Hard ${ch.hard}"
                    textSize = 12f
                    setTextColor(subColor)
                    setPadding(0, dp(4), 0, 0)
                }
                leftCol.addView(metaLine)
                row.addView(leftCol)

                row.addView(TextView(host).apply {
                    text = "›"
                    textSize = 20f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(subColor)
                    setPadding(dp(10), 0, 0, 0)
                })

                listHolder.addView(row)
            }
            FontStyleManager.applyRecursively(root)
        }

        loadIndex = { forceRefresh ->
            loadingBar.visibility = View.VISIBLE
            errorTv.visibility = View.GONE
            scroll.visibility = View.INVISIBLE
            subjectScroll.visibility = View.INVISIBLE
            val targetExam = selectedExam
            host.lifecycleScope.launch {
                val res = PyqBankRepository.fetchIndex(host, forceRefresh = forceRefresh, examId = targetExam.id)
                if (selectedExam != targetExam) return@launch
                loadingBar.visibility = View.GONE
                res.onSuccess { idx ->
                    currentIndex = idx
                    subjectScroll.visibility = View.VISIBLE
                    scroll.visibility = View.VISIBLE
                    renderChapters()
                }.onFailure { err ->
                    errorTv.text = "Could not load ${targetExam.title} PYQ bank (${err.message ?: "network error"}).\nMake sure pyq-bank/${targetExam.id}/index.json is uploaded to Supabase Storage."
                    errorTv.visibility = View.VISIBLE
                }
            }
        }

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString() ?: ""
                renderChapters()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        renderExamTabs()
        FontStyleManager.applyRecursively(root)
        dialog.setContentView(root)
        dialog.window?.let { win ->
            win.setBackgroundDrawableResource(android.R.color.transparent)
            val width = (host.resources.displayMetrics.widthPixels * 0.94f).toInt()
            win.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
        loadIndex(false)
    }

    private fun showChapterSetupDialog(
        host: MainActivity,
        exam: PyqExam,
        subjectName: String,
        chapter: PyqBankChapter,
        onStarted: () -> Unit
    ) {
        val theme = host.themeCoordinator
        val isDark = theme.isDarkMode()
        val primary = theme.primaryColor
        val textColor = theme.textColor
        val subColor = if (isDark) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val cardBg = if (isDark) 0xFF171A24.toInt() else 0xFFF8FAFC.toInt()
        val strokeColor = if (isDark) 0xFF262A38.toInt() else 0xFFE2E8F0.toInt()

        fun dp(v: Int): Int = host.dp(v)

        val dlg = Dialog(host)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(if (isDark) 0xFF0F111A.toInt() else 0xFFFFFFFF.toInt())
                setStroke(dp(1), strokeColor)
            }
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }

        root.addView(TextView(host).apply {
            text = "${exam.badge}  •  ${subjectName.uppercase()}"
            textSize = 11f
            letterSpacing = 0.14f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(primary)
        })
        root.addView(TextView(host).apply {
            text = chapter.name
            textSize = 18f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(textColor)
            setPadding(0, dp(2), 0, dp(12))
        })

        var selectedDiff = "all"
        var selectedType = "all"
        var selectedCount = 10
        var isCustomCount = false
        var instantFeedback = true

        fun makeChipRow(
            label: String,
            options: List<Pair<String, String>>,
            selectedKeyProvider: () -> String,
            onSelect: (String) -> Unit
        ) {
            root.addView(TextView(host).apply {
                text = label
                textSize = 12f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(subColor)
                setPadding(0, dp(14), 0, dp(6))
            })
            val row = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
            fun redraw() {
                row.removeAllViews()
                val cur = selectedKeyProvider()
                options.forEachIndexed { index, (key, title) ->
                    val active = key == cur
                    val isLast = index == options.lastIndex
                    row.addView(TextView(host).apply {
                        text = title
                        textSize = 12f
                        typeface = theme.getAppTypeface(isBold = true)
                        gravity = Gravity.CENTER
                        setTextColor(if (active) ThemeCoordinator.getContrastColor(primary) else textColor)
                        background = GradientDrawable().apply {
                            cornerRadius = dp(10).toFloat()
                            setColor(if (active) primary else cardBg)
                            if (!active) setStroke(dp(1), strokeColor)
                        }
                        setPadding(dp(8), dp(9), dp(8), dp(9))
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (!isLast) marginEnd = dp(8)
                        }
                        PyqUiPolish.attachPressScale(this)
                        setOnClickListener {
                            onSelect(key)
                            redraw()
                        }
                    })
                }
            }
            redraw()
            root.addView(row)
        }

        val diffOptions = mutableListOf("all" to "All (${chapter.total})")
        if (chapter.easy > 0) diffOptions.add("easy" to "Easy (${chapter.easy})")
        if (chapter.medium > 0) diffOptions.add("medium" to "Med (${chapter.medium})")
        if (chapter.hard > 0) diffOptions.add("hard" to "Hard (${chapter.hard})")

        makeChipRow("Difficulty", diffOptions, { selectedDiff }) { selectedDiff = it }
        if (exam == PyqExam.CA_FOUNDATION) {
            makeChipRow(
                "Question Type",
                listOf("all" to "All", "mcq" to "MCQ", "descriptive" to "Descriptive"),
                { selectedType }
            ) { selectedType = it }
        }
        lateinit var customCountRow: LinearLayout
        lateinit var customCountInput: EditText

        makeChipRow(
            "Questions",
            listOf("10" to "10 Qs", "20" to "20 Qs", "9999" to "All", "custom" to "Custom"),
            { if (isCustomCount) "custom" else selectedCount.toString() }
        ) { key ->
            if (key == "custom") {
                isCustomCount = true
                customCountRow.visibility = View.VISIBLE
                customCountInput.requestFocus()
                customCountInput.setSelection(customCountInput.text.length)
            } else {
                isCustomCount = false
                customCountRow.visibility = View.GONE
                selectedCount = key.toIntOrNull() ?: 10
            }
        }

        customCountInput = EditText(host).apply {
            hint = "Enter count (1–${chapter.total})"
            setText("15")
            setHintTextColor(subColor)
            setTextColor(textColor)
            textSize = 13.5f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_DONE
            filters = arrayOf(InputFilter.LengthFilter(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(cardBg)
                setStroke(dp(1), strokeColor)
            }
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        customCountRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
            addView(customCountInput)
            addView(TextView(host).apply {
                text = "questions (max ${chapter.total})"
                textSize = 12f
                typeface = theme.getAppTypeface(isBold = false)
                setTextColor(subColor)
                setPadding(dp(10), 0, 0, 0)
            })
        }
        root.addView(customCountRow)
        makeChipRow(
            "Feedback Mode",
            listOf("instant" to "Instant Solution", "test" to "Test Mode"),
            { if (instantFeedback) "instant" else "test" }
        ) { instantFeedback = (it == "instant") }

        val startBtn = Button(host).apply {
            text = "Start PYQ Practice"
            textSize = 14.5f
            isAllCaps = false
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(ThemeCoordinator.getContrastColor(primary))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(primary)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply {
                topMargin = dp(20)
            }
            PyqUiPolish.attachPressScale(this)
            setOnClickListener {
                val effectiveCount = if (isCustomCount) {
                    val parsed = customCountInput.text?.toString()?.trim()?.toIntOrNull()
                    if (parsed == null || parsed <= 0) {
                        AppToast.show(host, "Enter a valid number of questions (at least 1)")
                        customCountInput.requestFocus()
                        return@setOnClickListener
                    }
                    parsed
                } else {
                    selectedCount
                }
                isEnabled = false
                text = "Loading Chapter..."
                host.lifecycleScope.launch {
                    val res = PyqBankRepository.fetchChapterQuestions(host, chapter.file, examId = exam.id)
                    res.onSuccess { allQs ->
                        val filtered = allQs
                            .filter { selectedDiff == "all" || it.difficulty.equals(selectedDiff, ignoreCase = true) }
                            .filter { !(it.type.equals("single_correct", ignoreCase = true) && it.opts.size < 4) }
                            .filter {
                                when (selectedType) {
                                    "mcq" -> it.type.equals("single_correct", ignoreCase = true) || (!it.type.equals("numerical", ignoreCase = true) && !it.type.equals("descriptive", ignoreCase = true) && it.opts.isNotEmpty())
                                    "descriptive" -> it.type.equals("descriptive", ignoreCase = true)
                                    else -> true
                                }
                            }
                            .shuffled()
                            .take(effectiveCount)
                        if (filtered.isEmpty()) {
                            AppToast.show(host, "No questions found for selected filter")
                            isEnabled = true
                            text = "Start PYQ Practice"
                            return@onSuccess
                        }
                        dlg.dismiss()
                        onStarted()
                        PyqPracticeSessionHelper.show(
                            host = host,
                            subjectName = subjectName,
                            chapterName = chapter.name,
                            questions = filtered,
                            instantFeedback = instantFeedback,
                            examId = exam.id,
                            chapterFile = chapter.file
                        )
                    }.onFailure { err ->
                        isEnabled = true
                        text = "Start PYQ Practice"
                        DialogFactory.showInfoDialog(
                            context = host,
                            themeCoordinator = theme,
                            title = "Download Failed",
                            message = err.message ?: "Unable to download chapter questions."
                        )
                    }
                }
            }
        }
        root.addView(startBtn)

        FontStyleManager.applyRecursively(root)
        dlg.setContentView(root)
        dlg.window?.let { win ->
            win.setBackgroundDrawableResource(android.R.color.transparent)
            val width = (host.resources.displayMetrics.widthPixels * 0.90f).toInt()
            win.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dlg.show()
    }
}
