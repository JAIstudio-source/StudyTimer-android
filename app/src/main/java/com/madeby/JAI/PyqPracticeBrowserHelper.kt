package com.madeby.JAI

import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/**
 * Chapter-wise & difficulty-filtered PYQ browser backed by PyqBankRepository.
 */
object PyqPracticeBrowserHelper {

    fun show(host: MainActivity) {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val theme = host.themeCoordinator
        val isDark = theme.isDarkMode()
        val primary = theme.primaryColor
        val textColor = theme.textColor
        val subColor = if (isDark) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val sheetBg = if (isDark) 0xFF0F111A.toInt() else 0xFFFFFFFF.toInt()
        val cardBg = if (isDark) 0xFF171A24.toInt() else 0xFFF8FAFC.toInt()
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
            setPadding(0, 0, 0, dp(10))
        }
        val titleCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(host).apply {
            text = "JEE MAIN PYQ BANK"
            textSize = 11f
            letterSpacing = 0.14f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(primary)
        })
        titleCol.addView(TextView(host).apply {
            text = "Practice by Chapter & Difficulty"
            textSize = 17f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(textColor)
        })
        headerRow.addView(titleCol)

        val refreshBtn = TextView(host).apply {
            text = "↻"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(primary)
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        headerRow.addView(refreshBtn)

        headerRow.addView(TextView(host).apply {
            text = "✕"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(subColor)
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(headerRow)

        val subjectTabsRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        root.addView(subjectTabsRow)

        val searchBox = EditText(host).apply {
            hint = "Search chapters..."
            setHintTextColor(subColor)
            setTextColor(textColor)
            textSize = 14f
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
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
        root.addView(searchBox)

        val loadingBar = ProgressBar(host).apply {
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(24)
                bottomMargin = dp(24)
            }
        }
        root.addView(loadingBar)

        val errorTv = TextView(host).apply {
            visibility = View.GONE
            textSize = 13f
            setTextColor(0xFFEF4444.toInt())
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }
        root.addView(errorTv)

        val scroll = ScrollView(host).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (host.resources.displayMetrics.heightPixels * 0.56f).toInt()
            )
        }
        val listHolder = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listHolder)
        root.addView(scroll)

        var currentIndex: PyqBankIndex? = null
        var selectedSubjectId = "physics"
        var searchQuery = ""

        fun renderChapters() {
            val idx = currentIndex ?: return
            subjectTabsRow.removeAllViews()
            listHolder.removeAllViews()

            for (subj in idx.subjects) {
                val active = subj.id == selectedSubjectId
                val pill = TextView(host).apply {
                    text = "${subj.name} (${subj.total})"
                    textSize = 12f
                    typeface = theme.getAppTypeface(isBold = true)
                    gravity = Gravity.CENTER
                    setTextColor(if (active) ThemeCoordinator.getContrastColor(primary) else textColor)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(if (active) primary else cardBg)
                        if (!active) setStroke(dp(1), strokeColor)
                    }
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(dp(3), 0, dp(3), 0)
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
                    setTextColor(subColor)
                    setPadding(dp(8), dp(18), dp(8), dp(18))
                })
                return
            }

            for (ch in filtered) {
                val cached = PyqBankRepository.isChapterCached(host, ch.file)
                val row = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(cardBg)
                        setStroke(dp(1), strokeColor)
                    }
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(8)
                    }
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        showChapterSetupDialog(host, subject.name, ch) {
                            dialog.dismiss()
                        }
                    }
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
                        textSize = 11f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(0xFF10B981.toInt())
                        setPadding(dp(6), 0, 0, 0)
                    })
                }
                row.addView(topLine)

                val metaLine = TextView(host).apply {
                    text = "${ch.total} Qs  •  Easy ${ch.easy}  •  Med ${ch.medium}  •  Hard ${ch.hard}"
                    textSize = 12f
                    setTextColor(subColor)
                    setPadding(0, dp(4), 0, 0)
                }
                row.addView(metaLine)

                listHolder.addView(row)
            }
            FontStyleManager.applyRecursively(root)
        }

        fun loadIndex(forceRefresh: Boolean) {
            loadingBar.visibility = View.VISIBLE
            errorTv.visibility = View.GONE
            scroll.visibility = View.GONE
            host.lifecycleScope.launch {
                val res = PyqBankRepository.fetchIndex(host, forceRefresh = forceRefresh)
                loadingBar.visibility = View.GONE
                res.onSuccess { idx ->
                    currentIndex = idx
                    scroll.visibility = View.VISIBLE
                    renderChapters()
                }.onFailure { err ->
                    errorTv.text = "Could not load PYQ bank (${err.message ?: "network error"}). Make sure pyq-bank/jee_main/index.json is uploaded to Supabase Storage."
                    errorTv.visibility = View.VISIBLE
                }
            }
        }

        refreshBtn.setOnClickListener { loadIndex(forceRefresh = true) }

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString() ?: ""
                renderChapters()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dialog.setContentView(root)
        dialog.window?.let { win ->
            win.setBackgroundDrawableResource(android.R.color.transparent)
            val width = (host.resources.displayMetrics.widthPixels * 0.94f).toInt()
            win.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
        loadIndex(forceRefresh = false)
    }

    private fun showChapterSetupDialog(
        host: MainActivity,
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
            text = subjectName.uppercase()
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
        var selectedCount = 10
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
                setPadding(0, dp(6), 0, dp(6))
            })
            val row = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
            fun redraw() {
                row.removeAllViews()
                val cur = selectedKeyProvider()
                for ((key, title) in options) {
                    val active = key == cur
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
                        setPadding(dp(8), dp(8), dp(8), dp(8))
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            setMargins(dp(3), 0, dp(3), 0)
                        }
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
        makeChipRow(
            "Questions",
            listOf("10" to "10 Qs", "20" to "20 Qs", "9999" to "All"),
            { selectedCount.toString() }
        ) { selectedCount = it.toIntOrNull() ?: 10 }
        makeChipRow(
            "Feedback Mode",
            listOf("instant" to "Instant Solution", "test" to "Test Mode"),
            { if (instantFeedback) "instant" else "test" }
        ) { instantFeedback = (it == "instant") }

        val startBtn = Button(host).apply {
            text = "Start PYQ Practice"
            textSize = 14.5f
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
                topMargin = dp(18)
            }
            setOnClickListener {
                isEnabled = false
                text = "Loading Chapter..."
                host.lifecycleScope.launch {
                    val res = PyqBankRepository.fetchChapterQuestions(host, chapter.file)
                    res.onSuccess { allQs ->
                        val filtered = allQs
                            .filter { selectedDiff == "all" || it.difficulty.equals(selectedDiff, ignoreCase = true) }
                            .shuffled()
                            .take(selectedCount)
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
                            instantFeedback = instantFeedback
                        )
                    }.onFailure { err ->
                        isEnabled = true
                        text = "Start PYQ Practice"
                        AlertDialog.Builder(host)
                            .setTitle("Download Failed")
                            .setMessage(err.message ?: "Unable to download chapter questions.")
                            .setPositiveButton("OK", null)
                            .show()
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
