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
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class SubjectDialogHelper(private val host: MainActivity) {

    private val themeCoordinator get() = host.themeCoordinator
    private val analyticsHelper by lazy { SubjectAnalyticsDialogHelper(host) }

    private fun dp(v: Int): Int = UiStyleUtils.dp(host, v)
    private fun tintedColor(color: Int, alpha: Int): Int = UiStyleUtils.tintedColor(color, alpha)

    fun showSubjectPickerDialog(allowActiveSwitch: Boolean = false, autoStartOnSelect: Boolean = false) {
        val isBreak = host.currentTimerState == TimerState.BREAK
        if (!allowActiveSwitch && !isBreak && host.currentTimerState != TimerState.IDLE) {
            DeveloperToolsHelper.showThemedConfirmDialog(
                activity = host,
                themeCoordinator = themeCoordinator,
                title = "⏱️ Active Session Running",
                message = "Changing the subject while the timer is running can sometimes cause errors. It is recommended to change it while no session is active.\n\nTapping \"Change Anyway\" will reset your timer (saving your current session), open the subject menu, and automatically start the timer once you pick a subject.",
                confirmText = "Change Anyway",
                isDestructive = false,
                onCancel = {}
            ) {
                host.handleStopSession(silent = true)
                showSubjectPickerDialog(allowActiveSwitch = true, autoStartOnSelect = true)
            }
            return
        }
        try {
            val dialog = Dialog(host)
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

            var selectionMade = false
            dialog.setOnDismissListener {
                if (!selectionMade && host.appPrefs.getBoolean("pomo_grace_realloc_pending", false)) {
                    val origSubId = host.appPrefs.getString("pomo_grace_orig_subject_id", null) ?: SubjectTagManager.getSelectedSubject(host).id
                    SubjectTagManager.finalizePomoGraceReallocation(host, origSubId)
                    host.invalidateStatsCache()
                }
            }

            val container = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createDialogBackground(28f)
                setPadding(dp(22), dp(22), dp(22), dp(24))
                layoutParams = LinearLayout.LayoutParams(
                    (host.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(420)),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val title = TextView(host).apply {
                text = "Select Study Subject"
                textSize = 18f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(themeCoordinator.textColor)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(4))
            }
            container.addView(title)

            val subtitle = TextView(host).apply {
                text = "Tap to select • Long press for options"
                textSize = 12f
                setTextColor(themeCoordinator.textColor)
                alpha = if (themeCoordinator.isDarkMode()) 0.65f else 0.72f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(14))
            }
            container.addView(subtitle)

            val maxScrollHeight = (host.resources.displayMetrics.heightPixels * 0.42f).toInt()
            val scrollContainer = object : ScrollView(host) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val customHeightSpec = View.MeasureSpec.makeMeasureSpec(maxScrollHeight, View.MeasureSpec.AT_MOST)
                    super.onMeasure(widthMeasureSpec, customHeightSpec)
                }
            }.apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val subjectsListContainer = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val currentSelectedSubj = SubjectTagManager.getSelectedSubject(host)
            val subjectsList = SubjectTagManager.getAllSubjects(host)

            fun isLightColor(color: Int): Boolean {
                val r = Color.red(color) / 255.0
                val g = Color.green(color) / 255.0
                val b = Color.blue(color) / 255.0
                val lum = 0.299 * r + 0.587 * g + 0.114 * b
                return lum > 0.65
            }

            fun createSubjectCard(subj: SubjectTag, isSelected: Boolean): View {
                val baseColor = try { Color.parseColor(subj.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                val contentTextColor = if (isLightColor(baseColor)) 0xFF0F172A.toInt() else Color.WHITE
                return Button(host).apply {
                    text = if (isSelected) "✓ ${subj.name}" else subj.name
                    textSize = 12.5f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    isAllCaps = false
                    typeface = themeCoordinator.getAppTypeface(isBold = true)
                    setTextColor(contentTextColor)
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                    background = GradientDrawable().apply {
                        setColor(baseColor)
                        cornerRadius = dp(14).toFloat()
                        if (isSelected) {
                            setStroke(dp(2), if (isLightColor(baseColor)) 0xFF0F172A.toInt() else Color.WHITE)
                        }
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
                    setOnClickListener {
                        selectionMade = true
                        val wasGracePending = host.appPrefs.getBoolean("pomo_grace_realloc_pending", false)
                        if (wasGracePending) {
                            SubjectTagManager.finalizePomoGraceReallocation(host, subj.id)
                        }
                        SubjectTagManager.setSelectedSubject(host, subj.id)
                        SubjectTagManager.setSelectedSubTopic(host, subj.id, null)
                        if (host.currentTimerState != TimerState.IDLE) {
                            TimelineLogger.record(host, host.currentTimerState, subId = subj.id, subName = subj.name, subColor = subj.colorHex)
                            if (host.currentTimerState == TimerState.STUDYING) {
                                TimerSessionSyncHelper.syncPresence(host, host.lifecycleScope, true, subj.name, subj.colorHex)
                            }
                            StudyWidgetProvider.refresh(host)
                            host.invalidateStatsCache()
                        }
                        val subTopics = SubjectTagManager.getSubTopics(host, subj.id)
                        dialog.dismiss()
                        if (subTopics.isNotEmpty()) {
                            host.navigateToPanel(AppPanel.FOCUS)
                            showSubTopicPickerDialog(subj, autoStartOnSelect = autoStartOnSelect) {
                                host.navigateToPanel(AppPanel.FOCUS)
                            }
                        } else {
                            host.navigateToPanel(AppPanel.FOCUS)
                            AppToast.show(host, "Subject selected: ${subj.name}")
                            if (autoStartOnSelect && host.currentTimerState == TimerState.IDLE) {
                                host.handleStateToggle()
                            }
                        }
                    }
                    setOnLongClickListener {
                        dialog.dismiss()
                        showSubjectOptionsModal(subj)
                        true
                    }
                }
            }

            // Render subjects in pairs (2 blocks per row)
            for (i in subjectsList.indices step 2) {
                val row = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, dp(3), 0, dp(3))
                    }
                }

                val subj1 = subjectsList[i]
                val card1 = createSubjectCard(subj1, subj1.id == currentSelectedSubj.id)
                (card1.layoutParams as LinearLayout.LayoutParams).apply {
                    if (i + 1 < subjectsList.size) setMargins(0, 0, dp(4), 0)
                }
                row.addView(card1)

                if (i + 1 < subjectsList.size) {
                    val subj2 = subjectsList[i + 1]
                    val card2 = createSubjectCard(subj2, subj2.id == currentSelectedSubj.id)
                    (card2.layoutParams as LinearLayout.LayoutParams).apply {
                        setMargins(dp(4), 0, 0, 0)
                    }
                    row.addView(card2)
                } else {
                    // Empty space holder to keep 2-column balanced
                    row.addView(View(host).apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                            setMargins(dp(4), 0, 0, 0)
                        }
                    })
                }

                subjectsListContainer.addView(row)
            }

            scrollContainer.addView(subjectsListContainer)
            container.addView(scrollContainer)

            val bottomActionRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(14), 0, 0)
                }
            }

            val addBtn = TextView(host).apply {
                text = "+ Add Subject"
                textSize = 12.5f
                gravity = Gravity.CENTER
                isSingleLine = true
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(themeCoordinator.primaryColor)
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 40), 14f)
                minimumHeight = dp(48)
                setPadding(dp(8), dp(10), dp(8), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(4)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog.dismiss()
                    showAddCustomSubjectDialog()
                }
            }
            bottomActionRow.addView(addBtn)

            val manageBtn = TextView(host).apply {
                text = "Manage"
                textSize = 12.5f
                gravity = Gravity.CENTER
                isSingleLine = true
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(themeCoordinator.textColor)
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 14f)
                minimumHeight = dp(48)
                setPadding(dp(8), dp(10), dp(8), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(4)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    dialog.dismiss()
                    showManageSubjectsDialog()
                }
            }
            bottomActionRow.addView(manageBtn)

            container.addView(bottomActionRow)

            dialog.setContentView(container)
            dialog.show()
        } catch (_: Exception) {}
    }

    fun showManageSubjectsDialog() {
        try {
            val dialog = Dialog(host)
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

            val container = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createDialogBackground(26f)
                setPadding(dp(20), dp(20), dp(20), dp(18))
                layoutParams = LinearLayout.LayoutParams(
                    (host.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(400)),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val title = TextView(host).apply {
                text = "Manage Subjects"
                textSize = 17f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(themeCoordinator.textColor)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(4))
            }
            container.addView(title)

            val subtitle = TextView(host).apply {
                text = "Edit name, color, chapters, or remove subjects"
                textSize = 12f
                setTextColor(themeCoordinator.textColor)
                alpha = 0.55f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(12))
            }
            container.addView(subtitle)

            val scrollContainer = ScrollView(host).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                    setMargins(0, 0, 0, dp(10))
                }
            }

            val listContainer = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
            }

            val subjectsList = SubjectTagManager.getAllSubjects(host)
            for (subj in subjectsList) {
                val row = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 18), 12f)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, dp(3), 0, dp(3))
                    }
                }

                val baseColor = try { Color.parseColor(subj.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                val colorDot = View(host).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(baseColor)
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply {
                        rightMargin = dp(10)
                    }
                }
                row.addView(colorDot)

                val nameView = TextView(host).apply {
                    text = subj.name
                    textSize = 13.5f
                    typeface = themeCoordinator.getAppTypeface(isBold = true)
                    setTextColor(themeCoordinator.textColor)
                    setSingleLine(true)
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                row.addView(nameView)

                val editBtn = TextView(host).apply {
                    text = "Edit"
                    textSize = 12.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(themeCoordinator.primaryColor)
                    setPadding(dp(10), dp(4), dp(8), dp(4))
                    setOnClickListener {
                        dialog.dismiss()
                        showEditSubjectDialog(subj) {
                            showManageSubjectsDialog()
                        }
                    }
                }
                row.addView(editBtn)

                val deleteBtn = TextView(host).apply {
                    text = "Delete"
                    textSize = 12.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(Color.parseColor("#EF4444"))
                    setPadding(dp(8), dp(4), dp(4), dp(4))
                    setOnClickListener {
                        dialog.dismiss()
                        showDeleteSubjectConfirmDialog(subj)
                    }
                }
                row.addView(deleteBtn)

                listContainer.addView(row)
            }

            scrollContainer.addView(listContainer)
            container.addView(scrollContainer)

            val closeBtn = Button(host).apply {
                text = "Done"
                textSize = 13.5f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(themeCoordinator.textColor)
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 14f)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
                    setMargins(0, dp(6), 0, 0)
                }
                setOnClickListener {
                    dialog.dismiss()
                    showSubjectPickerDialog()
                }
            }
            container.addView(closeBtn)

            dialog.setContentView(container)
            dialog.show()
        } catch (_: Exception) {}
    }

    fun showSubjectOptionsModal(subj: SubjectTag) {
        try {
            val dialog = Dialog(host)
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

            val parsedColor = try {
                Color.parseColor(subj.colorHex)
            } catch (e: Exception) {
                themeCoordinator.primaryColor
            }

            val container = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createDialogBackground(26f)
                setPadding(dp(22), dp(20), dp(22), dp(20))
                layoutParams = LinearLayout.LayoutParams(
                    (host.resources.displayMetrics.widthPixels * 0.88f).toInt().coerceAtMost(dp(360)),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            // Top Header: Subject indicator dot + Subject Title + Close button
            val headerRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(18))
                }
            }

            val colorDot = View(host).apply {
                val dotSize = dp(12)
                layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                    setMargins(0, 0, dp(10), 0)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(parsedColor)
                }
            }
            headerRow.addView(colorDot)

            val titleView = TextView(host).apply {
                text = subj.name
                textSize = 17.5f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(themeCoordinator.textColor)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            headerRow.addView(titleView)

            val closeBtn = TextView(host).apply {
                text = "✕"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(tintedColor(themeCoordinator.textColor, 150))
                gravity = Gravity.CENTER
                val pad = dp(6)
                setPadding(pad, pad, pad, pad)
                setOnClickListener {
                    HapticFeedbackHelper.performMicroHaptic(host, this)
                    dialog.dismiss()
                }
            }
            headerRow.addView(closeBtn)
            container.addView(headerRow)

            // Reusable modern action row builder
            fun createActionRow(
                titleText: String,
                subtitleText: String,
                isDestructive: Boolean = false,
                onClick: () -> Unit
            ): LinearLayout {
                return LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    val normalBg = if (isDestructive) {
                        themeCoordinator.createGlassChip(tintedColor(0xFFEF4444.toInt(), 22), 14f)
                    } else {
                        themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 18), 14f)
                    }
                    background = normalBg
                    setPadding(dp(16), dp(13), dp(14), dp(13))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, 0, dp(10))
                    }

                    val textCol = LinearLayout(host).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }

                    val titleTv = TextView(host).apply {
                        text = titleText
                        textSize = 14.5f
                        typeface = themeCoordinator.getAppTypeface(isBold = true)
                        setTextColor(if (isDestructive) 0xFFEF4444.toInt() else themeCoordinator.textColor)
                    }
                    textCol.addView(titleTv)

                    val subTv = TextView(host).apply {
                        text = subtitleText
                        textSize = 11.5f
                        typeface = themeCoordinator.getAppTypeface(isBold = false)
                        setTextColor(if (isDestructive) tintedColor(0xFFEF4444.toInt(), 160) else tintedColor(themeCoordinator.textColor, 120))
                        setPadding(0, dp(1), 0, 0)
                    }
                    textCol.addView(subTv)
                    addView(textCol)

                    val chevron = ThemeCoordinator.createIconView(
                        host,
                        R.drawable.ic_chevron_right,
                        if (isDestructive) tintedColor(0xFFEF4444.toInt(), 170) else tintedColor(themeCoordinator.textColor, 140),
                        sizeDp = 16
                    ).apply {
                        (layoutParams as? LinearLayout.LayoutParams)?.apply {
                            marginStart = dp(6)
                            marginEnd = dp(2)
                        }
                    }
                    addView(chevron)

                    setOnClickListener {
                        HapticFeedbackHelper.performMicroHaptic(host, this)
                        dialog.dismiss()
                        onClick()
                    }
                }
            }

            // 1. Chapters Row
            val chapterCount = subj.subTopics.size
            val chapterSub = if (chapterCount == 0) "No chapters added" else "$chapterCount chapter${if (chapterCount == 1) "" else "s"} configured"
            val chaptersRow = createActionRow(
                titleText = "Chapters",
                subtitleText = chapterSub
            ) {
                showSubTopicPickerDialog(subj)
            }
            container.addView(chaptersRow)

            // 2. Edit Subject Row
            val goalSub = if (subj.weeklyTargetHours != null && subj.weeklyTargetHours > 0) {
                "Goal: ${subj.weeklyTargetHours}h/week"
            } else {
                "Change name, color or weekly goal"
            }
            val editRow = createActionRow(
                titleText = "Edit Subject",
                subtitleText = goalSub
            ) {
                showEditSubjectDialog(subj) {
                    showSubjectPickerDialog()
                }
            }
            container.addView(editRow)

            // 3. Delete Subject Row (if not general)
            if (subj.id != "general") {
                val deleteRow = createActionRow(
                    titleText = "Delete Subject",
                    subtitleText = "Remove subject from picker",
                    isDestructive = true
                ) {
                    showDeleteSubjectConfirmDialog(subj)
                }
                container.addView(deleteRow)
            }

            dialog.setContentView(container)
            dialog.show()
        } catch (e: Exception) {}
    }

    fun showSubTopicPickerDialog(
        subj: SubjectTag,
        allowActiveSwitch: Boolean = false,
        autoStartOnSelect: Boolean = false,
        onSelected: ((String?) -> Unit)? = null
    ) {
        val isBreak = host.currentTimerState == TimerState.BREAK
        if (!allowActiveSwitch && !isBreak && host.currentTimerState != TimerState.IDLE) {
            DeveloperToolsHelper.showThemedConfirmDialog(
                activity = host,
                themeCoordinator = themeCoordinator,
                title = "⏱️ Active Session Running",
                message = "Switching chapters mid-session will end and save your current chapter session, open the chapter list, and automatically start counting for the new chapter once you pick it.",
                confirmText = "Switch Chapter",
                isDestructive = false,
                onCancel = {}
            ) {
                host.handleStopSession(silent = true)
                showSubTopicPickerDialog(subj, allowActiveSwitch = true, autoStartOnSelect = true, onSelected = onSelected)
            }
            return
        }
        try {
            val dialog = Dialog(host)
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            var chapterSelectionHandled = false
            dialog.setOnDismissListener {
                if (!chapterSelectionHandled) {
                    SubjectTagManager.setSelectedSubTopic(host, subj.id, null)
                    onSelected?.invoke(null)
                    host.buildCurrentPanel()
                    AppToast.show(host, "Studying: ${subj.name} • All Chapters")
                    if (autoStartOnSelect && host.currentTimerState == TimerState.IDLE) {
                        host.handleStateToggle()
                    }
                }
            }

            val parsedColor = try {
                Color.parseColor(subj.colorHex)
            } catch (e: Exception) {
                themeCoordinator.primaryColor
            }

            val container = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createDialogBackground(26f)
                setPadding(dp(22), dp(20), dp(22), dp(20))
                layoutParams = LinearLayout.LayoutParams(
                    (host.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(380)),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            // Top Header: Subject Color Dot + Subject Name & Subtitle + Close Button
            val headerRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(16))
                }
            }

            val colorDot = View(host).apply {
                val dotSize = dp(12)
                layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                    setMargins(0, 0, dp(10), 0)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(parsedColor)
                }
            }
            headerRow.addView(colorDot)

            val titleCol = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val titleTv = TextView(host).apply {
                text = subj.name
                textSize = 17f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(themeCoordinator.textColor)
            }
            titleCol.addView(titleTv)

            val subtitleTv = TextView(host).apply {
                text = "Select Chapter"
                textSize = 11.5f
                typeface = themeCoordinator.getAppTypeface(isBold = false)
                setTextColor(tintedColor(themeCoordinator.textColor, 130))
                setPadding(0, dp(1), 0, 0)
            }
            titleCol.addView(subtitleTv)
            headerRow.addView(titleCol)

            val closeBtn = TextView(host).apply {
                text = "✕"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(tintedColor(themeCoordinator.textColor, 150))
                gravity = Gravity.CENTER
                val pad = dp(6)
                setPadding(pad, pad, pad, pad)
                setOnClickListener {
                    HapticFeedbackHelper.performMicroHaptic(host, this)
                    dialog.dismiss()
                }
            }
            headerRow.addView(closeBtn)
            container.addView(headerRow)

            var currentSubTopic = SubjectTagManager.getSelectedSubTopic(host, subj.id)
            val allTopics = SubjectTagManager.getSubTopics(host, subj.id).toMutableList()
            val studyTotals = SubjectTagManager.getSubTopicStudyTotals(host, subj.id)

            val listScroll = ScrollView(host).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(240).coerceAtMost((host.resources.displayMetrics.heightPixels * 0.36f).toInt())
                )
            }
            val topicsContainer = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            }

            fun formatTopicDuration(secs: Long): String {
                if (secs <= 0L) return ""
                val h = secs / 3600
                val m = (secs % 3600) / 60
                val s = secs % 60
                return when {
                    h > 0 -> "${h}h ${m}m"
                    m > 0 -> "${m}m"
                    else -> "${s}s"
                }
            }

            fun populateTopicRows() {
                topicsContainer.removeAllViews()

                // Row for All Chapters
                val isAllSelected = currentSubTopic.isNullOrBlank()
                val allRow = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = if (isAllSelected) {
                        GradientDrawable().apply {
                            cornerRadius = dp(12).toFloat()
                            setColor(parsedColor)
                        }
                    } else {
                        themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 12f)
                    }
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, 0, dp(6))
                    }
                    setOnClickListener {
                        chapterSelectionHandled = true
                        HapticFeedbackHelper.performMicroHaptic(host, this)
                        SubjectTagManager.setSelectedSubTopic(host, subj.id, null)
                        dialog.dismiss()
                        onSelected?.invoke(null)
                        host.buildCurrentPanel()
                        AppToast.show(host, "Studying: ${subj.name} • All Chapters")
                        if (autoStartOnSelect && host.currentTimerState == TimerState.IDLE) {
                            host.handleStateToggle()
                        }
                    }
                }

                allRow.addView(TextView(host).apply {
                    text = if (isAllSelected) "✓  All Chapters" else "All Chapters"
                    textSize = 13.5f
                    typeface = themeCoordinator.getAppTypeface(isBold = isAllSelected)
                    setTextColor(if (isAllSelected) Color.WHITE else themeCoordinator.textColor)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                topicsContainer.addView(allRow)

                if (allTopics.isEmpty()) {
                    val emptyCard = LinearLayout(host).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(16), dp(22), dp(16), dp(22))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, dp(6), 0, dp(6))
                        }
                    }
                    val emptyEmoji = TextView(host).apply {
                        text = "📖"
                        textSize = 26f
                        gravity = Gravity.CENTER
                        setPadding(0, 0, 0, dp(4))
                    }
                    emptyCard.addView(emptyEmoji)

                    val emptyTitle = TextView(host).apply {
                        text = "No chapters added yet"
                        textSize = 13.5f
                        typeface = themeCoordinator.getAppTypeface(isBold = true)
                        setTextColor(themeCoordinator.textColor)
                        gravity = Gravity.CENTER
                    }
                    emptyCard.addView(emptyTitle)

                    val emptySub = TextView(host).apply {
                        text = "Add chapters or topics below to track study sessions in detail."
                        textSize = 11.5f
                        typeface = themeCoordinator.getAppTypeface(isBold = false)
                        setTextColor(tintedColor(themeCoordinator.textColor, 135))
                        gravity = Gravity.CENTER
                        setPadding(dp(12), dp(3), dp(12), 0)
                    }
                    emptyCard.addView(emptySub)
                    topicsContainer.addView(emptyCard)
                }

                for (topic in allTopics) {
                    val isSelected = topic.equals(currentSubTopic, ignoreCase = true)
                    val durSecs = studyTotals[topic] ?: 0L
                    val durText = formatTopicDuration(durSecs)

                    val row = LinearLayout(host).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = if (isSelected) {
                            GradientDrawable().apply {
                                cornerRadius = dp(12).toFloat()
                                setColor(parsedColor)
                            }
                        } else {
                            themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 12f)
                        }
                        setPadding(dp(14), dp(10), dp(10), dp(10))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, 0, 0, dp(6))
                        }
                        setOnClickListener {
                            chapterSelectionHandled = true
                            HapticFeedbackHelper.performMicroHaptic(host, this)
                            SubjectTagManager.setSelectedSubTopic(host, subj.id, topic)
                            dialog.dismiss()
                            onSelected?.invoke(topic)
                            host.buildCurrentPanel()
                            AppToast.show(host, "Studying: ${subj.name} • $topic")
                            if (autoStartOnSelect && host.currentTimerState == TimerState.IDLE) {
                                host.handleStateToggle()
                            }
                        }
                    }

                    row.addView(TextView(host).apply {
                        text = if (isSelected) "✓  $topic" else topic
                        textSize = 13.5f
                        typeface = themeCoordinator.getAppTypeface(isBold = isSelected)
                        setTextColor(if (isSelected) Color.WHITE else themeCoordinator.textColor)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })

                    if (durText.isNotEmpty()) {
                        row.addView(TextView(host).apply {
                            text = durText
                            textSize = 11.5f
                            typeface = themeCoordinator.getAppTypeface(isBold = false)
                            setTextColor(if (isSelected) Color.WHITE else tintedColor(themeCoordinator.textColor, 150))
                            setPadding(dp(6), 0, dp(6), 0)
                        })
                    }

                    // Delete button with explicit circular touch target
                    val delBtn = TextView(host).apply {
                        text = "✕"
                        textSize = 12f
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        setTextColor(if (isSelected) Color.WHITE else 0xFFEF4444.toInt())
                        val p = dp(8)
                        setPadding(p, p, p, p)
                        layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
                        setOnClickListener {
                            HapticFeedbackHelper.performMicroHaptic(host, this)
                            SubjectTagManager.removeSubTopic(host, subj.id, topic)
                            allTopics.remove(topic)
                            if (topic.equals(currentSubTopic, ignoreCase = true)) {
                                currentSubTopic = null
                                SubjectTagManager.setSelectedSubTopic(host, subj.id, null)
                                onSelected?.invoke(null)
                                host.buildCurrentPanel()
                                AppToast.show(host, "Studying: ${subj.name} • All Chapters")
                            }
                            populateTopicRows()
                        }
                    }
                    row.addView(delBtn)

                    topicsContainer.addView(row)
                }
            }

            populateTopicRows()
            listScroll.addView(topicsContainer)
            container.addView(listScroll)

            // Add new Chapter Row
            val addRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, 0)
            }

            val input = EditText(host).apply {
                hint = "New chapter name..."
                setHintTextColor(tintedColor(themeCoordinator.textColor, 120))
                setTextColor(themeCoordinator.textColor)
                textSize = 13f
                maxLines = 1
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 22), 12f)
                setPadding(dp(14), dp(11), dp(14), dp(11))
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            }

            fun handleAddChapter() {
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    if (SubjectTagManager.addSubTopic(host, subj.id, name)) {
                        HapticFeedbackHelper.performMicroHaptic(host, input)
                        allTopics.add(name)
                        input.setText("")
                        populateTopicRows()
                    } else {
                        AppToast.show(host, "Chapter already exists")
                    }
                }
            }

            input.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                    handleAddChapter()
                    true
                } else false
            }

            val addBtn = TextView(host).apply {
                text = "+ Add"
                textSize = 13f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(ThemeCoordinator.getContrastColor(parsedColor))
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(parsedColor)
                }
                layoutParams = LinearLayout.LayoutParams(dp(76), dp(44))
                setOnClickListener {
                    handleAddChapter()
                }
            }

            addRow.addView(input)
            addRow.addView(addBtn)
            container.addView(addRow)

            dialog.setContentView(container)
            dialog.show()
        } catch (e: Exception) {}
    }

    fun showEditSubjectDialog(subj: SubjectTag, onUpdated: (() -> Unit)? = null) {
        try {
            val dialog = Dialog(host)
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

            val container = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createDialogBackground(26f)
                setPadding(dp(22), dp(22), dp(22), dp(20))
                layoutParams = LinearLayout.LayoutParams(
                    (host.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(380)),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            // Top Header: Title + Close Icon
            val headerRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(14))
                }
            }

            val title = TextView(host).apply {
                text = "Edit Subject"
                textSize = 17.5f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(themeCoordinator.textColor)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            headerRow.addView(title)

            val closeBtn = TextView(host).apply {
                text = "✕"
                textSize = 15f
                setTextColor(tintedColor(themeCoordinator.textColor, 140))
                setPadding(dp(8), dp(4), dp(8), dp(4))
                isClickable = true
                isFocusable = true
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 12f)
                setOnClickListener { dialog.dismiss() }
            }
            headerRow.addView(closeBtn)
            container.addView(headerRow)

            var selectedColorHex = subj.colorHex

            fun isLightColor(color: Int): Boolean {
                val r = Color.red(color) / 255.0
                val g = Color.green(color) / 255.0
                val b = Color.blue(color) / 255.0
                return (0.299 * r + 0.587 * g + 0.114 * b) > 0.65
            }

            // Live Subject Preview Badge at Top
            val previewCardBox = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 18), 16f)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(14))
                }
            }

            val previewLabel = TextView(host).apply {
                text = "PREVIEW"
                textSize = 10f
                letterSpacing = 0.08f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(tintedColor(themeCoordinator.textColor, 120))
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(6))
            }
            previewCardBox.addView(previewLabel)

            val previewPill = TextView(host).apply {
                text = subj.name
                textSize = 13.5f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                val cInt = try { Color.parseColor(selectedColorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                setTextColor(if (isLightColor(cInt)) 0xFF0F172A.toInt() else Color.WHITE)
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(cInt)
                }
                setPadding(dp(18), dp(7), dp(18), dp(7))
                gravity = Gravity.CENTER
            }
            previewCardBox.addView(previewPill)
            container.addView(previewCardBox)

            // Subject Name
            val nameHeader = TextView(host).apply {
                text = "Subject Name"
                textSize = 12f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(tintedColor(themeCoordinator.textColor, 160))
                setPadding(dp(2), 0, 0, dp(6))
            }
            container.addView(nameHeader)

            val input = android.widget.EditText(host).apply {
                setText(subj.name)
                hint = "Subject Name (max 25 chars)"
                setHintTextColor(tintedColor(themeCoordinator.textColor, 120))
                setTextColor(themeCoordinator.textColor)
                textSize = 14f
                filters = arrayOf(android.text.InputFilter.LengthFilter(25))
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 28), 12f)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                minHeight = dp(46)
            }
            container.addView(input)

            // Subject Color (2-Row Curated Grid)
            val colorHeader = TextView(host).apply {
                text = "Subject Color"
                textSize = 12f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(tintedColor(themeCoordinator.textColor, 160))
                setPadding(dp(2), dp(14), 0, dp(6))
            }
            container.addView(colorHeader)

            val presetColors = listOf(
                "#6366F1", "#3B82F6", "#06B6D4", "#10B981", "#84CC16",
                "#EAB308", "#F97316", "#EF4444", "#EC4899", "#A855F7",
                "#8B5CF6", "#14B8A6", "#0EA5E9", "#64748B"
            )

            val swatchViews = ArrayList<FrameLayout>()

            fun updatePreviewBadge() {
                val enteredName = input.text.toString().trim()
                previewPill.text = if (enteredName.isNotEmpty()) enteredName else "Subject"
                val col = try { Color.parseColor(selectedColorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                (previewPill.background as? GradientDrawable)?.setColor(col)
                previewPill.setTextColor(if (isLightColor(col)) 0xFF0F172A.toInt() else Color.WHITE)
            }

            fun refreshSubjectSwatchBorders() {
                for ((idx, fLayout) in swatchViews.withIndex()) {
                    val hex = presetColors[idx]
                    val isMatch = hex.equals(selectedColorHex, true)
                    (fLayout.background as? GradientDrawable)?.setStroke(dp(2), if (isMatch) Color.WHITE else Color.TRANSPARENT)
                    val checkmarkView = fLayout.getChildAt(0) as? TextView
                    checkmarkView?.visibility = if (isMatch) View.VISIBLE else View.GONE
                }
                updatePreviewBadge()
            }

            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updatePreviewBadge()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })

            val swatchesScroll = android.widget.HorizontalScrollView(host).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                setPadding(0, 0, dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val paletteRowsContainer = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
            }
            val row1 = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
            val row2 = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(8), 0, 0)
                }
            }

            val half = (presetColors.size + 1) / 2
            for ((idx, hex) in presetColors.withIndex()) {
                val swatchCol = try { Color.parseColor(hex) } catch (_: Exception) { themeCoordinator.primaryColor }
                val swatchFrame = FrameLayout(host).apply {
                    contentDescription = "Color $hex"
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply { setMargins(0, 0, dp(8), 0) }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(swatchCol)
                        setStroke(dp(2), if (hex.equals(selectedColorHex, true)) Color.WHITE else Color.TRANSPARENT)
                    }
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        selectedColorHex = hex
                        refreshSubjectSwatchBorders()
                    }
                }
                val checkMark = TextView(host).apply {
                    text = "✓"
                    textSize = 12f
                    typeface = themeCoordinator.getAppTypeface(isBold = true)
                    setTextColor(if (isLightColor(swatchCol)) 0xFF0F172A.toInt() else Color.WHITE)
                    gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                    visibility = if (hex.equals(selectedColorHex, true)) View.VISIBLE else View.GONE
                }
                swatchFrame.addView(checkMark)
                swatchViews.add(swatchFrame)

                if (idx < half) {
                    row1.addView(swatchFrame)
                } else {
                    row2.addView(swatchFrame)
                }
            }
            paletteRowsContainer.addView(row1)
            paletteRowsContainer.addView(row2)
            swatchesScroll.addView(paletteRowsContainer)
            container.addView(swatchesScroll)

            // Weekly Target Section with Quick Presets
            val weeklyHeader = TextView(host).apply {
                text = "Weekly Goal Target (Hours / Week)"
                setTextColor(tintedColor(themeCoordinator.textColor, 160))
                textSize = 12f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setPadding(dp(2), dp(14), 0, dp(6))
            }
            container.addView(weeklyHeader)

            val currentWeeklyTarget = SubjectTagManager.getWeeklyTargetHours(host, subj.id)
            val weeklyInput = android.widget.EditText(host).apply {
                setText(if (currentWeeklyTarget > 0f) "${currentWeeklyTarget.toInt()}" else "")
                hint = "e.g. 10 (Optional target in hours)"
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setHintTextColor(tintedColor(themeCoordinator.textColor, 110))
                setTextColor(themeCoordinator.textColor)
                textSize = 14f
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 28), 12f)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                minHeight = dp(44)
            }
            container.addView(weeklyInput)

            // Quick Preset Target Chips (5h, 10h, 15h, 20h, Clear)
            val presetChipsRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(6), 0, dp(4))
            }
            val presets = listOf("5h" to "5", "10h" to "10", "15h" to "15", "20h" to "20", "None" to "")
            for ((pLabel, pVal) in presets) {
                val pChip = TextView(host).apply {
                    text = pLabel
                    textSize = 11.5f
                    typeface = themeCoordinator.getAppTypeface(isBold = true)
                    setTextColor(themeCoordinator.primaryColor)
                    background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 35), 10f)
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, dp(6), 0)
                    }
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        weeklyInput.setText(pVal)
                    }
                }
                presetChipsRow.addView(pChip)
            }
            container.addView(presetChipsRow)

            // Chapters & Sub-Topics
            val topicsHeader = TextView(host).apply {
                text = "Chapters & Sub-Topics"
                setTextColor(tintedColor(themeCoordinator.textColor, 160))
                textSize = 12f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setPadding(dp(2), dp(14), 0, dp(6))
            }
            container.addView(topicsHeader)

            val topicsChipsLayout = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(2), 0, dp(6))
            }

            val currentSubTopics = SubjectTagManager.getSubTopics(host, subj.id).toMutableList()
            fun renderTopicChips() {
                topicsChipsLayout.removeAllViews()
                if (currentSubTopics.isEmpty()) {
                    topicsChipsLayout.addView(TextView(host).apply {
                        text = "No chapters added yet"
                        textSize = 12f
                        setTextColor(tintedColor(themeCoordinator.textColor, 100))
                        setPadding(dp(2), 0, 0, dp(4))
                    })
                    return
                }

                // Wrap in rows of chips
                var curRow = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, 0, dp(4))
                    }
                }
                topicsChipsLayout.addView(curRow)

                var itemsInCurRow = 0
                for (t in currentSubTopics) {
                    if (itemsInCurRow >= 2) {
                        curRow = LinearLayout(host).apply {
                            orientation = LinearLayout.HORIZONTAL
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply {
                                setMargins(0, 0, 0, dp(4))
                            }
                        }
                        topicsChipsLayout.addView(curRow)
                        itemsInCurRow = 0
                    }

                    val chip = LinearLayout(host).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 25), 10f)
                        setPadding(dp(10), dp(5), dp(8), dp(5))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, 0, dp(6), 0)
                        }
                    }
                    chip.addView(TextView(host).apply {
                        text = t
                        textSize = 12f
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        maxWidth = dp(120)
                        setTextColor(themeCoordinator.textColor)
                    })
                    chip.addView(TextView(host).apply {
                        text = " ✕"
                        textSize = 11f
                        setTextColor(if (themeCoordinator.isDarkMode()) 0xFFEF4444.toInt() else 0xFFDC2626.toInt())
                        setPadding(dp(4), 0, dp(2), 0)
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            currentSubTopics.remove(t)
                            SubjectTagManager.removeSubTopic(host, subj.id, t)
                            renderTopicChips()
                        }
                    })
                    curRow.addView(chip)
                    itemsInCurRow++
                }
            }
            renderTopicChips()
            container.addView(topicsChipsLayout)

            val addTopicRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, dp(8))
            }
            val newTopicInput = android.widget.EditText(host).apply {
                hint = "+ Add chapter or topic"
                setHintTextColor(tintedColor(themeCoordinator.textColor, 110))
                setTextColor(themeCoordinator.textColor)
                textSize = 13f
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 10f)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            }
            val addTopicBtn = TextView(host).apply {
                text = "Add"
                textSize = 12.5f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(themeCoordinator.primaryColor)
                }
                setPadding(dp(14), dp(8), dp(14), dp(8))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val tName = newTopicInput.text.toString().trim()
                    if (tName.isNotEmpty()) {
                        if (SubjectTagManager.addSubTopic(host, subj.id, tName)) {
                            currentSubTopics.add(tName)
                            newTopicInput.setText("")
                            renderTopicChips()
                        }
                    }
                }
            }
            addTopicRow.addView(newTopicInput)
            addTopicRow.addView(addTopicBtn)
            container.addView(addTopicRow)

            // Dual Action Row: Cancel + Save Changes
            val actionRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(18), 0, 0)
                }
            }

            val cancelBtn = Button(host).apply {
                text = "Cancel"
                textSize = 13.5f
                isAllCaps = false
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(themeCoordinator.textColor)
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 25), 14f)
                layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                    setMargins(0, 0, dp(6), 0)
                }
                setOnClickListener { dialog.dismiss() }
            }
            actionRow.addView(cancelBtn)

            val saveBtn = Button(host).apply {
                text = "Save Changes"
                textSize = 13.5f
                isAllCaps = false
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
                background = GradientDrawable().apply {
                    setColor(themeCoordinator.primaryColor)
                    cornerRadius = dp(14).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(46), 1.5f).apply {
                    setMargins(dp(6), 0, 0, 0)
                }
                setOnClickListener {
                    val name = input.text.toString().trim()
                    if (name.isEmpty()) {
                        AppToast.show(host, "Please enter a subject name")
                        return@setOnClickListener
                    }
                    val check = ProfanityFilter.checkSubjectName(name)
                    if (!check.isClean) {
                        AppToast.show(host, check.reason ?: "Subject name contains inappropriate words")
                        return@setOnClickListener
                    }
                    val weeklyHours = weeklyInput.text.toString().trim().toFloatOrNull() ?: 0f
                    SubjectTagManager.setWeeklyTargetHours(host, subj.id, weeklyHours)

                    val updatedSubj = subj.copy(
                        name = check.sanitizedText,
                        iconEmoji = "",
                        colorHex = selectedColorHex,
                        subTopics = currentSubTopics,
                        weeklyTargetHours = weeklyHours
                    )
                    SubjectTagManager.updateSubject(host, updatedSubj)
                    dialog.dismiss()
                    AppToast.show(host, "Subject updated across history")
                    host.navigateToPanel(AppPanel.FOCUS)
                    onUpdated?.invoke()
                }
            }
            actionRow.addView(saveBtn)
            container.addView(actionRow)

            val dialogScroll = android.widget.ScrollView(host).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                addView(container)
            }
            dialog.setContentView(dialogScroll)
            dialog.window?.setLayout(
                (host.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(380)),
                (host.resources.displayMetrics.heightPixels * 0.85f).toInt()
            )
            dialog.show()
        } catch (e: Exception) {}
    }

    fun showDeleteSubjectConfirmDialog(subj: SubjectTag) {
        try {
            DialogFactory.showConfirmationDialog(
                context = host,
                themeCoordinator = themeCoordinator,
                title = "Delete '${subj.name}' Subject?",
                message = "Are you sure you want to remove '${subj.name}'? Existing recorded stats for this subject will remain saved.",
                positiveText = "Delete",
                negativeText = "Cancel",
                isDestructive = true,
                onConfirm = {
                    SubjectTagManager.removeSubject(host, subj.id)
                    host.navigateToPanel(AppPanel.FOCUS)
                    showSubjectPickerDialog()
                }
            )
        } catch (_: Exception) {}
    }

    fun showAddCustomSubjectDialog(onSubjectCreated: ((SubjectTag) -> Unit)? = null) {
        try {
            val dialog = Dialog(host)
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

            val container = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createDialogBackground(26f)
                setPadding(dp(22), dp(22), dp(22), dp(20))
                layoutParams = LinearLayout.LayoutParams(
                    (host.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(380)),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            // Top Header: Title + Close Icon
            val headerRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(14))
                }
            }

            val title = TextView(host).apply {
                text = "Add New Subject"
                textSize = 17.5f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(themeCoordinator.textColor)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            headerRow.addView(title)

            val closeBtn = TextView(host).apply {
                text = "✕"
                textSize = 15f
                setTextColor(tintedColor(themeCoordinator.textColor, 140))
                setPadding(dp(8), dp(4), dp(8), dp(4))
                isClickable = true
                isFocusable = true
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 12f)
                setOnClickListener { dialog.dismiss() }
            }
            headerRow.addView(closeBtn)
            container.addView(headerRow)

            // State variables
            var selectedColorHex = SubjectTagManager.generateUniqueColor(host)

            fun isLightColor(color: Int): Boolean {
                val r = Color.red(color) / 255.0
                val g = Color.green(color) / 255.0
                val b = Color.blue(color) / 255.0
                return (0.299 * r + 0.587 * g + 0.114 * b) > 0.65
            }

            // --- 1. LIVE SUBJECT PREVIEW CARD AT TOP ---
            val previewCardBox = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 18), 16f)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(16))
                }
            }

            val previewLabel = TextView(host).apply {
                text = "PREVIEW"
                textSize = 10.5f
                letterSpacing = 0.08f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(tintedColor(themeCoordinator.textColor, 120))
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(8))
            }
            previewCardBox.addView(previewLabel)

            val previewPill = TextView(host).apply {
                text = "New Subject"
                textSize = 13.5f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                val cInt = try { Color.parseColor(selectedColorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                setTextColor(if (isLightColor(cInt)) 0xFF0F172A.toInt() else Color.WHITE)
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(cInt)
                }
                setPadding(dp(18), dp(8), dp(18), dp(8))
                gravity = Gravity.CENTER
            }
            previewCardBox.addView(previewPill)
            container.addView(previewCardBox)

            // --- 2. SUBJECT NAME INPUT FIELD ---
            val inputHeader = TextView(host).apply {
                text = "Subject Name"
                textSize = 12f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(tintedColor(themeCoordinator.textColor, 160))
                setPadding(dp(2), 0, 0, dp(6))
            }
            container.addView(inputHeader)

            val input = android.widget.EditText(host).apply {
                hint = "e.g. Physics, Calculus, Coding"
                setHintTextColor(tintedColor(themeCoordinator.textColor, 110))
                setTextColor(themeCoordinator.textColor)
                textSize = 14f
                filters = arrayOf(android.text.InputFilter.LengthFilter(25))
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 28), 12f)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                minHeight = dp(46)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(16))
                }
            }
            container.addView(input)

            // --- 3. CURATED COLOR PALETTE SELECTION ---
            val colorHeader = TextView(host).apply {
                text = "Subject Color"
                textSize = 12f
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(tintedColor(themeCoordinator.textColor, 160))
                setPadding(dp(2), 0, 0, dp(8))
            }
            container.addView(colorHeader)

            val presetColors = listOf(
                "#6366F1", "#3B82F6", "#06B6D4", "#10B981", "#84CC16",
                "#EAB308", "#F97316", "#EF4444", "#EC4899", "#A855F7",
                "#8B5CF6", "#14B8A6", "#0EA5E9", "#64748B"
            )

            // Make sure the initially selected color is included or matched
            if (!presetColors.any { it.equals(selectedColorHex, true) }) {
                selectedColorHex = presetColors[0]
            }

            val swatchViews = ArrayList<FrameLayout>()

            fun updatePreviewBadge() {
                val enteredName = input.text.toString().trim()
                previewPill.text = if (enteredName.isNotEmpty()) enteredName else "New Subject"
                val col = try { Color.parseColor(selectedColorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                (previewPill.background as? GradientDrawable)?.setColor(col)
                previewPill.setTextColor(if (isLightColor(col)) 0xFF0F172A.toInt() else Color.WHITE)
            }

            fun refreshSubjectSwatchSelection() {
                for ((idx, fLayout) in swatchViews.withIndex()) {
                    val hex = presetColors[idx]
                    val isMatch = hex.equals(selectedColorHex, true)
                    val outerRing = fLayout.background as? GradientDrawable
                    outerRing?.setStroke(dp(2), if (isMatch) Color.WHITE else Color.TRANSPARENT)
                    val checkmarkView = fLayout.getChildAt(0) as? TextView
                    checkmarkView?.visibility = if (isMatch) View.VISIBLE else View.GONE
                }
                updatePreviewBadge()
            }

            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updatePreviewBadge()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })

            // 2-row horizontal scroller for clean touch targets
            val swatchesScroll = android.widget.HorizontalScrollView(host).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                setPadding(0, 0, dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val paletteRowsContainer = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
            }

            val row1 = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
            val row2 = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(8), 0, 0)
                }
            }

            val half = (presetColors.size + 1) / 2
            for ((idx, hex) in presetColors.withIndex()) {
                val swatchCol = try { Color.parseColor(hex) } catch (_: Exception) { themeCoordinator.primaryColor }
                val swatchFrame = FrameLayout(host).apply {
                    contentDescription = "Color $hex"
                    layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                        setMargins(0, 0, dp(10), 0)
                    }
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(swatchCol)
                        setStroke(dp(2), if (hex.equals(selectedColorHex, true)) Color.WHITE else Color.TRANSPARENT)
                    }
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        selectedColorHex = hex
                        refreshSubjectSwatchSelection()
                    }
                }

                val checkMark = TextView(host).apply {
                    text = "✓"
                    textSize = 13f
                    typeface = themeCoordinator.getAppTypeface(isBold = true)
                    setTextColor(if (isLightColor(swatchCol)) 0xFF0F172A.toInt() else Color.WHITE)
                    gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                    visibility = if (hex.equals(selectedColorHex, true)) View.VISIBLE else View.GONE
                }
                swatchFrame.addView(checkMark)
                swatchViews.add(swatchFrame)

                if (idx < half) {
                    row1.addView(swatchFrame)
                } else {
                    row2.addView(swatchFrame)
                }
            }

            paletteRowsContainer.addView(row1)
            paletteRowsContainer.addView(row2)
            swatchesScroll.addView(paletteRowsContainer)
            container.addView(swatchesScroll)

            // --- 4. ACTION BUTTONS: Cancel + Create Subject ---
            val actionRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(18), 0, 0)
                }
            }

            val cancelBtn = Button(host).apply {
                text = "Cancel"
                textSize = 13.5f
                isAllCaps = false
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(themeCoordinator.textColor)
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 25), 14f)
                layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                    setMargins(0, 0, dp(6), 0)
                }
                setOnClickListener { dialog.dismiss() }
            }
            actionRow.addView(cancelBtn)

            val saveBtn = Button(host).apply {
                text = "Create Subject"
                textSize = 13.5f
                isAllCaps = false
                typeface = themeCoordinator.getAppTypeface(isBold = true)
                setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
                background = GradientDrawable().apply {
                    setColor(themeCoordinator.primaryColor)
                    cornerRadius = dp(14).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(46), 1.5f).apply {
                    setMargins(dp(6), 0, 0, 0)
                }
                setOnClickListener {
                    val name = input.text.toString().trim()
                    if (name.isEmpty()) {
                        AppToast.show(host, "Please enter a subject name")
                        return@setOnClickListener
                    }
                    val check = ProfanityFilter.checkSubjectName(name)
                    if (!check.isClean) {
                        AppToast.show(host, check.reason ?: "Subject name contains inappropriate words")
                        return@setOnClickListener
                    }
                    // Save custom subject with empty emoji so typography stays clean
                    val created = SubjectTagManager.addCustomSubject(host, check.sanitizedText, "", selectedColorHex)
                    dialog.dismiss()
                    host.navigateToPanel(AppPanel.FOCUS)
                    onSubjectCreated?.invoke(created)
                }
            }
            actionRow.addView(saveBtn)
            container.addView(actionRow)

            refreshSubjectSwatchSelection()

            dialog.setContentView(container)
            dialog.window?.setLayout(
                (host.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(380)),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            dialog.show()
        } catch (_: Exception) {}
    }

    fun showPieChartDetailsModal(
        initialDateKey: String = SubjectTagManager.getTodayKey(),
        initialPeriod: SubjectTagManager.SubjectStatsPeriod = SubjectTagManager.SubjectStatsPeriod.TODAY
    ) = analyticsHelper.showPieChartDetailsModal(initialDateKey, initialPeriod)

    fun showCustomEmojiInputDialog(initialEmoji: String, onEmojiSelected: (String) -> Unit) {
        try {
            val dialog = Dialog(host)
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

            val container = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createDialogBackground(24f)
                setPadding(dp(22), dp(20), dp(22), dp(20))
                layoutParams = LinearLayout.LayoutParams(
                    (host.resources.displayMetrics.widthPixels * 0.85f).toInt().coerceAtMost(dp(360)),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }

            val title = TextView(host).apply {
                text = "Add Custom Emoji"
                setTextColor(themeCoordinator.textColor)
                textSize = 17f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(0, 0, 0, dp(6))
            }
            container.addView(title)

            val subtitle = TextView(host).apply {
                text = "Type or paste an emoji to use for this subject:"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.7f
                textSize = 12.5f
                setPadding(0, 0, 0, dp(14))
            }
            container.addView(subtitle)

            val input = android.widget.EditText(host).apply {
                setText(if (initialEmoji.isNotBlank() && initialEmoji.length <= 4) initialEmoji else "")
                hint = "e.g. 🚀 🎮 🧬 ⚡"
                setHintTextColor(tintedColor(themeCoordinator.textColor, 80))
                setTextColor(themeCoordinator.textColor)
                textSize = 24f
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(tintedColor(themeCoordinator.textColor, 18))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(2), tintedColor(themeCoordinator.primaryColor, 90))
                }
                setPadding(dp(12), dp(12), dp(12), dp(12))
            }
            container.addView(input)

            val btnRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, dp(18), 0, 0)
            }

            val cancelBtn = TextView(host).apply {
                text = "Cancel"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.7f
                textSize = 14f
                setPadding(dp(14), dp(8), dp(14), dp(8))
                setOnClickListener { dialog.dismiss() }
            }
            val setBtn = TextView(host).apply {
                text = "Set Emoji"
                textSize = 14f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(themeCoordinator.primaryColor)
                }
                setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
                setPadding(dp(16), dp(8), dp(16), dp(8))
                setOnClickListener {
                    val emojiStr = input.text.toString().trim()
                    if (emojiStr.isNotEmpty()) {
                        onEmojiSelected(emojiStr)
                        dialog.dismiss()
                    } else {
                        AppToast.show(host, "Please enter an emoji")
                    }
                }
            }

            btnRow.addView(cancelBtn)
            btnRow.addView(setBtn)
            container.addView(btnRow)

            dialog.setContentView(container)
            dialog.show()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun showOthersBreakdownDialog(othersSlice: SubjectPieChartView.PieSlice, totalVal: Double) =
        analyticsHelper.showOthersBreakdownDialog(othersSlice, totalVal)

    fun showSubjectSliceBreakdownDialog(
        slice: SubjectPieChartView.PieSlice,
        totalVal: Double,
        period: SubjectTagManager.SubjectStatsPeriod
    ) = analyticsHelper.showSubjectSliceBreakdownDialog(slice, totalVal, period)

    private var pomoSubjectPromptShowing = false

    fun checkPomoSubjectPrompt() {
        if (host.isFinishing || host.isDestroyed || pomoSubjectPromptShowing) return
        val prefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val hasFlag = prefs.getBoolean("pomo_prompt_subject_change", false)
        val hasIntentExtra = host.intent?.getBooleanExtra("EXTRA_PROMPT_CHANGE_SUBJECT", false) == true
        if (!hasFlag && !hasIntentExtra) return

        prefs.edit().putBoolean("pomo_prompt_subject_change", false).apply()
        host.intent?.removeExtra("EXTRA_PROMPT_CHANGE_SUBJECT")

        val origSubId = prefs.getString("pomo_grace_orig_subject_id", null) ?: SubjectTagManager.getSelectedSubject(host).id
        val curSub = SubjectTagManager.resolveSubject(host, origSubId)
        val pomoCount = prefs.safeInt("pomo_completed_count", 0) + 1

        val startTime = prefs.getLong("pomo_prompt_start_time", System.currentTimeMillis() / 1000)
        val now = System.currentTimeMillis() / 1000
        val elapsed = (now - startTime).coerceAtLeast(0L)
        val totalTimeout = 60L
        val remainingSecs = (totalTimeout - elapsed).coerceAtLeast(0L)

        if (remainingSecs <= 0L) {
            SubjectTagManager.finalizePomoGraceReallocation(host, origSubId)
            host.invalidateStatsCache()
            return
        }

        pomoSubjectPromptShowing = true
        val dialog = Dialog(host)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        var dismissedByAction = false
        var countDownTimer: android.os.CountDownTimer? = null

        dialog.setOnDismissListener {
            countDownTimer?.cancel()
            pomoSubjectPromptShowing = false
            if (!dismissedByAction) {
                if (prefs.getBoolean("pomo_grace_realloc_pending", false)) {
                    SubjectTagManager.finalizePomoGraceReallocation(host, origSubId)
                    host.invalidateStatsCache()
                }
            }
        }

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(20))
            background = themeCoordinator.createDialogBackground(28f)
        }

        root.addView(TextView(host).apply {
            text = "🍅 Break Finished"
            setTextColor(themeCoordinator.primaryColor)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })

        root.addView(TextView(host).apply {
            text = "Next Pomodoro session (#$pomoCount) has started.\n\nCurrent subject: ${curSub.name}\n\nWould you like to keep this subject or switch to another?"
            setTextColor(themeCoordinator.textColor)
            alpha = 0.85f
            textSize = 13.5f
            setPadding(0, dp(10), 0, dp(18))
        })

        val btnRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val keepBtn = Button(host).apply {
            text = "Keep (${curSub.name}) (${remainingSecs}s)"
            setTextColor(themeCoordinator.textColor)
            background = null
            setOnClickListener {
                dismissedByAction = true
                dialog.dismiss()
                SubjectTagManager.finalizePomoGraceReallocation(host, origSubId)
                host.invalidateStatsCache()
            }
        }
        btnRow.addView(keepBtn)

        val switchBtn = Button(host).apply {
            text = "Change Subject"
            setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(themeCoordinator.primaryColor)
            }
            setOnClickListener {
                dismissedByAction = true
                dialog.dismiss()
                showSubjectPickerDialog(allowActiveSwitch = true)
            }
        }
        btnRow.addView(switchBtn)
        root.addView(btnRow)

        dialog.setContentView(root)
        dialog.show()
        val width = (host.resources.displayMetrics.widthPixels * 0.90f).toInt().coerceAtMost(dp(380))
        dialog.window?.setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)

        countDownTimer = object : android.os.CountDownTimer(remainingSecs * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secLeft = (millisUntilFinished / 1000L).coerceAtLeast(1L)
                keepBtn.text = "Keep (${curSub.name}) (${secLeft}s)"
            }

            override fun onFinish() {
                if (dialog.isShowing) {
                    dialog.dismiss()
                }
            }
        }.start()
    }
}
