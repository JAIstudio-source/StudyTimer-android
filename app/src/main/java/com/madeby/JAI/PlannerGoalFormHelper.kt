package com.madeby.JAI

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.switchmaterial.SwitchMaterial
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Add/Edit Study Goal and Add Chapter dialogs extracted from [PlannerPanelBuilder].
 */
internal class PlannerGoalFormHelper(private val host: MainActivity) {

    private val themeCoordinator get() = host.themeCoordinator
    private fun dp(v: Int): Int = host.dp(v)
    private fun tintedColor(color: Int, alpha: Int): Int = host.tintedColor(color, alpha)
    private fun rippleBackground(color: Int) = host.rippleBackground(color)
    private fun resolvePlannerColors() = host.resolvePlannerColors()
    private fun loadSessionGoalsFromJson(jsonStr: String) = host.loadSessionGoalsFromJson(jsonStr)
    private fun saveSessionGoalsToJson(goals: List<SessionGoal>) = host.saveSessionGoalsToJson(goals)
    private fun refreshStatsPanel() = host.refreshStatsPanel()
    private fun showConfirmDialog(title: String, message: String, onConfirm: () -> Unit) =
        host.showConfirmDialog(title, message, onConfirm = onConfirm)

    private fun formatReminderTime(h: Int, m: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, h)
            set(Calendar.MINUTE, m)
        }
        return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(cal.time)
    }

    private fun promptAddSubTopicDialog(subjectId: String, onAdded: (String) -> Unit) {
        val input = android.widget.EditText(host).apply {
            hint = "Chapter / Sub-Topic name"
            setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
            setTextColor(themeCoordinator.textColor)
            textSize = 14f
            background = themeCoordinator.createCardBackground()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(10), 0, dp(14))
            }
        }
        val dialog = Dialog(host).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
        }
        val container = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(22f)
            setPadding(dp(20), dp(18), dp(20), dp(18))
        }
        container.addView(TextView(host).apply {
            text = "Add Chapter"
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.primaryColor)
        })
        container.addView(input)
        val btnRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        btnRow.addView(Button(host).apply {
            text = "Cancel"
            background = null
            setTextColor(themeCoordinator.textColor)
            setOnClickListener { dialog.dismiss() }
        })
        btnRow.addView(Button(host).apply {
            text = "Add"
            background = rippleBackground(themeCoordinator.primaryColor)
            setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
            setOnClickListener {
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    if (SubjectTagManager.addSubTopic(host, subjectId, name)) {
                        onAdded(name)
                        dialog.dismiss()
                    } else {
                        AppToast.show(host, "Chapter already exists")
                    }
                }
            }
        })
        container.addView(btnRow)
        dialog.setContentView(container)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (host.resources.displayMetrics.widthPixels * 0.85f).toInt(),
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }

    fun showAddSessionGoalDialog() {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(24f)
            setPadding(dp(22), dp(22), dp(22), dp(20))
        }

        content.addView(TextView(host).apply {
            text = "New Study Goal"
            setTextColor(themeCoordinator.primaryColor)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })

        val scrollContainer = ScrollView(host).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                setMargins(0, dp(10), 0, dp(10))
            }
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }

        val inputsBox = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
        }

        val titleInput = android.widget.EditText(host).apply {
            hint = "Goal name (e.g. Math practice, Physics)"
            setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
            setTextColor(themeCoordinator.textColor)
            textSize = 14f
            background = themeCoordinator.createCardBackground()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(6), 0, dp(10)) }
        }
        inputsBox.addView(titleInput)

        val noteInput = android.widget.EditText(host).apply {
            hint = "Notes (optional)"
            setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
            setTextColor(themeCoordinator.textColor)
            textSize = 14f
            minLines = 2
            maxLines = 5
            background = themeCoordinator.createCardBackground()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(10)) }
        }
        inputsBox.addView(noteInput)

        val durationInput = android.widget.EditText(host).apply {
            hint = "Target time in minutes (or select below)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
            setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
            setTextColor(themeCoordinator.textColor)
            textSize = 14f
            background = themeCoordinator.createCardBackground()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(6)) }
        }

        val durationPresets = listOf(15, 25, 45, 60, 90, 120)
        val presetScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(12))
            }
        }
        val presetRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        for (m in durationPresets) {
            presetRow.addView(TextView(host).apply {
                text = "${m}m"
                textSize = 11.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(themeCoordinator.textColor)
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 40), 10f)
                setPadding(dp(10), dp(5), dp(10), dp(5))
                setOnClickListener {
                    it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                    durationInput.setText(m.toString())
                    durationInput.setSelection(durationInput.text.length)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(6), 0)
                }
            })
        }
        presetScroll.addView(presetRow)

        inputsBox.addView(durationInput)
        inputsBox.addView(presetScroll)

        val moreOptionsHeader = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(10))
            isClickable = true
        }
        val moreOptionsToggleText = TextView(host).apply {
            text = "More Options (Subjects, Days, Reminders)"
            textSize = 12.5f
            typeface = host.themeCoordinator.getAppTypeface(isBold = true)
            setTextColor(themeCoordinator.primaryColor)
        }
        val moreOptionsArrow = ThemeCoordinator.createIconView(
            host, R.drawable.ic_chevron_down, themeCoordinator.primaryColor, sizeDp = 16
        ).apply {
            (layoutParams as? LinearLayout.LayoutParams)?.marginStart = dp(4)
        }
        moreOptionsHeader.addView(moreOptionsToggleText)
        moreOptionsHeader.addView(moreOptionsArrow)
        inputsBox.addView(moreOptionsHeader)

        val moreOptionsContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        inputsBox.addView(moreOptionsContainer)

        var isMoreOptionsExpanded = false
        moreOptionsHeader.setOnClickListener {
            isMoreOptionsExpanded = !isMoreOptionsExpanded
            moreOptionsContainer.visibility = if (isMoreOptionsExpanded) View.VISIBLE else View.GONE
            moreOptionsToggleText.text = if (isMoreOptionsExpanded) "Fewer Options" else "More Options (Subjects, Days, Reminders)"
            moreOptionsArrow.rotation = if (isMoreOptionsExpanded) 180f else 0f
        }

        var subjectEnabled = false
        var selectedSubjectId: String? = null
        var selectedSubTopic: String? = null
        val allSubjects = SubjectTagManager.getAllSubjects(host)

        val subjectCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        val subjectHeaderRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val subjectTextCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        subjectTextCol.addView(TextView(host).apply {
            text = "Subject & Topic"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
        })
        subjectTextCol.addView(TextView(host).apply {
            text = "Tag with a specific subject or chapter"
            textSize = 11f
            setTextColor(tintedColor(themeCoordinator.textColor, 140))
        })
        subjectHeaderRow.addView(subjectTextCol)

        val subjectSwitch = SwitchMaterial(host).apply {
            isChecked = false
        }
        subjectHeaderRow.addView(subjectSwitch)
        subjectCard.addView(subjectHeaderRow)

        val subjectContentContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }

        val subjectChipScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        val subjectChipRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val subTopicSection = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(12))
            }
        }
        subTopicSection.addView(TextView(host).apply {
            text = "Chapter / Sub-Topic (optional)"
            setTextColor(themeCoordinator.textColor)
            alpha = 0.8f
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(6))
        })

        val subTopicChipScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
        }
        val subTopicChipRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        subTopicChipScroll.addView(subTopicChipRow)
        subTopicSection.addView(subTopicChipScroll)

        fun refreshSubTopicChips() {
            val subId = selectedSubjectId
            if (subId == null || subId == "all") {
                subTopicSection.visibility = View.GONE
                selectedSubTopic = null
                return
            }
            subTopicSection.visibility = View.VISIBLE
            subTopicChipRow.removeAllViews()

            val isAllChapters = selectedSubTopic.isNullOrBlank()
            subTopicChipRow.addView(TextView(host).apply {
                text = "All Chapters"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (isAllChapters) Color.WHITE else themeCoordinator.textColor)
                background = if (isAllChapters) {
                    themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 12f)
                } else {
                    themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                }
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    selectedSubTopic = null
                    refreshSubTopicChips()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            })

            val subTopics = SubjectTagManager.getSubTopics(host, subId)
            for (st in subTopics) {
                val isSelected = selectedSubTopic == st
                subTopicChipRow.addView(TextView(host).apply {
                    text = st
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(if (isSelected) Color.WHITE else themeCoordinator.textColor)
                    background = if (isSelected) {
                        themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 12f)
                    } else {
                        themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setOnClickListener {
                        selectedSubTopic = st
                        refreshSubTopicChips()
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, dp(8), 0)
                    }
                })
            }

            subTopicChipRow.addView(TextView(host).apply {
                text = "+ Add Chapter"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(themeCoordinator.primaryColor)
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 35), 12f)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    promptAddSubTopicDialog(subId) { newName ->
                        selectedSubTopic = newName
                        refreshSubTopicChips()
                    }
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            })
        }

        fun refreshSubjectChips() {
            subjectChipRow.removeAllViews()

            val isAllSelected = selectedSubjectId == null || selectedSubjectId == "all"
            subjectChipRow.addView(TextView(host).apply {
                text = "All Subjects"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (isAllSelected) Color.WHITE else themeCoordinator.textColor)
                background = if (isAllSelected) {
                    themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 12f)
                } else {
                    themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                }
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    selectedSubjectId = null
                    selectedSubTopic = null
                    refreshSubjectChips()
                    refreshSubTopicChips()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            })

            for (sub in allSubjects) {
                val isSelected = selectedSubjectId == sub.id
                val subColor = try { Color.parseColor(sub.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                subjectChipRow.addView(TextView(host).apply {
                    text = sub.name
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(if (isSelected) Color.WHITE else themeCoordinator.textColor)
                    background = if (isSelected) {
                        themeCoordinator.createGlassChip(subColor, 12f)
                    } else {
                        themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setOnClickListener {
                        selectedSubjectId = sub.id
                        selectedSubTopic = null
                        refreshSubjectChips()
                        refreshSubTopicChips()
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, dp(8), 0)
                    }
                })
            }
        }
        refreshSubjectChips()
        subjectChipScroll.addView(subjectChipRow)
        subjectContentContainer.addView(subjectChipScroll)
        subjectContentContainer.addView(subTopicSection)
        subjectCard.addView(subjectContentContainer)
        moreOptionsContainer.addView(subjectCard)

        subjectSwitch.setOnCheckedChangeListener { _, isChecked ->
            subjectEnabled = isChecked
            if (isChecked && (selectedSubjectId == null || selectedSubjectId == "all")) {
                selectedSubjectId = SubjectTagManager.getSelectedSubject(host).id
                refreshSubjectChips()
                refreshSubTopicChips()
            }
            subjectContentContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        var scheduleEnabled = false
        val selectedDays = mutableSetOf<Int>()
        val scheduleDaysList = listOf(
            1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun"
        )

        val scheduleCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        val scheduleHeaderRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val scheduleTextCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        scheduleTextCol.addView(TextView(host).apply {
            text = "Scheduled Days"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
        })
        scheduleTextCol.addView(TextView(host).apply {
            text = "Choose active study days (otherwise every day)"
            textSize = 11f
            setTextColor(tintedColor(themeCoordinator.textColor, 140))
        })
        scheduleHeaderRow.addView(scheduleTextCol)

        val scheduleSwitch = SwitchMaterial(host).apply {
            isChecked = false
        }
        scheduleHeaderRow.addView(scheduleSwitch)
        scheduleCard.addView(scheduleHeaderRow)

        val scheduleContentContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }

        val scheduleChipScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(4))
            }
        }
        val scheduleChipRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        scheduleChipScroll.addView(scheduleChipRow)

        fun refreshScheduleChips() {
            scheduleChipRow.removeAllViews()

            val isEveryDay = selectedDays.isEmpty() || selectedDays.size == 7
            scheduleChipRow.addView(TextView(host).apply {
                text = "Every Day"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (isEveryDay) Color.WHITE else themeCoordinator.textColor)
                background = if (isEveryDay) {
                    themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 12f)
                } else {
                    themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                }
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    selectedDays.clear()
                    refreshScheduleChips()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            })

            for ((dayInt, dayLabel) in scheduleDaysList) {
                val isSelected = !isEveryDay && selectedDays.contains(dayInt)
                scheduleChipRow.addView(TextView(host).apply {
                    text = dayLabel
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(if (isSelected) Color.WHITE else themeCoordinator.textColor)
                    background = if (isSelected) {
                        themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 12f)
                    } else {
                        themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setOnClickListener {
                        if (isEveryDay) {
                            selectedDays.clear()
                            selectedDays.add(dayInt)
                        } else {
                            if (selectedDays.contains(dayInt)) {
                                selectedDays.remove(dayInt)
                            } else {
                                selectedDays.add(dayInt)
                            }
                        }
                        refreshScheduleChips()
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, dp(8), 0)
                    }
                })
            }
        }
        refreshScheduleChips()
        scheduleContentContainer.addView(scheduleChipScroll)
        scheduleCard.addView(scheduleContentContainer)
        moreOptionsContainer.addView(scheduleCard)

        scheduleSwitch.setOnCheckedChangeListener { _, isChecked ->
            scheduleEnabled = isChecked
            scheduleContentContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        var reminderEnabled = false
        var reminderHour = 20
        var reminderMinute = 0

        val reminderCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(14))
            }
        }

        val reminderHeaderRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val reminderTextCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        reminderTextCol.addView(TextView(host).apply {
            text = "Reminder"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
        })
        reminderTextCol.addView(TextView(host).apply {
            text = "Get notified when it's time to study"
            textSize = 11f
            setTextColor(tintedColor(themeCoordinator.textColor, 140))
        })
        reminderHeaderRow.addView(reminderTextCol)

        val reminderSwitch = SwitchMaterial(host).apply {
            isChecked = false
        }
        reminderHeaderRow.addView(reminderSwitch)
        reminderCard.addView(reminderHeaderRow)

        val timePickerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, dp(2))
        }

        val timePill = TextView(host).apply {
            text = formatReminderTime(reminderHour, reminderMinute)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.primaryColor)
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 40), 12f)
            val clockIcon = androidx.core.content.ContextCompat.getDrawable(host, R.drawable.ic_clock)?.mutate()?.apply {
                setTint(themeCoordinator.primaryColor)
                setBounds(0, 0, dp(15), dp(15))
            }
            setCompoundDrawables(clockIcon, null, null, null)
            compoundDrawablePadding = dp(6)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            isClickable = true
            setOnClickListener {
                WheelTimePickerDialog.show(
                    context = host,
                    initialHour24 = reminderHour,
                    initialMinute = reminderMinute,
                    title = "Alert Time"
                ) { hourOfDay, minute ->
                    reminderHour = hourOfDay
                    reminderMinute = minute
                    text = formatReminderTime(reminderHour, reminderMinute)
                }
            }
        }
        timePickerRow.addView(TextView(host).apply {
            text = "Alert at: "
            textSize = 12f
            setTextColor(tintedColor(themeCoordinator.textColor, 180))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        timePickerRow.addView(timePill)
        reminderCard.addView(timePickerRow)

        reminderSwitch.setOnCheckedChangeListener { _, isChecked ->
            reminderEnabled = isChecked
            timePickerRow.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        moreOptionsContainer.addView(reminderCard)

        scrollContainer.addView(inputsBox)
        content.addView(scrollContainer)

        val btnRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        btnRow.addView(Button(host).apply {
            text = "Cancel"
            setTextColor(themeCoordinator.textColor)
            background = null
            setOnClickListener { dialog.dismiss() }
        })
        btnRow.addView(Button(host).apply {
            text = "Save Goal"
            setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
            background = rippleBackground(themeCoordinator.primaryColor)
            setOnClickListener {
                val titleText = titleInput.text.toString().trim()
                if (titleText.isNotBlank()) {
                    val noteText = noteInput.text.toString().trim()
                    val rawMins = durationInput.text.toString().toIntOrNull() ?: 0
                    val targetMins = rawMins.coerceAtMost(1440)
                    val currentGoals = loadSessionGoalsFromJson(
                        host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                            .getString("session_goals_json", "[]") ?: "[]"
                    ).toMutableList()
                    val scheduledList = if (scheduleEnabled && selectedDays.isNotEmpty() && selectedDays.size < 7) {
                        selectedDays.sorted()
                    } else {
                        emptyList()
                    }
                    val newGoal = PlannerGoal(
                        title = titleText,
                        note = noteText,
                        targetMinutes = targetMins,
                        subjectId = if (subjectEnabled) selectedSubjectId else null,
                        subTopic = if (subjectEnabled) selectedSubTopic else null,
                        scheduledDays = scheduledList,
                        reminderEnabled = reminderEnabled,
                        reminderHour = reminderHour,
                        reminderMinute = reminderMinute
                    )
                    currentGoals.add(newGoal)
                    saveSessionGoalsToJson(currentGoals)
                    if (reminderEnabled) {
                        GoalReminderScheduler.scheduleGoalReminder(host, newGoal)
                    }
                    refreshStatsPanel()
                }
                dialog.dismiss()
            }
        })
        content.addView(btnRow)

        dialog.setContentView(content)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (host.resources.displayMetrics.widthPixels * 0.90f).toInt(),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        dialog.show()
    }

    fun showEditSessionGoalDialog(goal: PlannerGoal) {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val (plannerPrimary, _) = resolvePlannerColors()

        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(28f)
            setPadding(dp(22), dp(22), dp(22), dp(20))
        }

        content.addView(TextView(host).apply {
            text = "Edit Goal"
            setTextColor(plannerPrimary)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })

        val scrollContainer = ScrollView(host).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                setMargins(0, dp(10), 0, dp(10))
            }
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }

        val inputsBox = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
        }

        val titleInput = android.widget.EditText(host).apply {
            hint = "Goal name"
            setText(goal.title)
            setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
            setTextColor(themeCoordinator.textColor)
            textSize = 14f
            background = themeCoordinator.createCardBackground()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(6), 0, dp(10)) }
        }
        inputsBox.addView(titleInput)

        val noteInput = android.widget.EditText(host).apply {
            hint = "Notes (optional)"
            setText(goal.note)
            setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
            setTextColor(themeCoordinator.textColor)
            textSize = 14f
            minLines = 2
            maxLines = 5
            background = themeCoordinator.createCardBackground()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(10)) }
        }
        inputsBox.addView(noteInput)

        val durationInput = android.widget.EditText(host).apply {
            hint = "Target time in minutes (or select below)"
            setText(if (goal.targetMinutes > 0) goal.targetMinutes.toString() else "")
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
            setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
            setTextColor(themeCoordinator.textColor)
            textSize = 14f
            background = themeCoordinator.createCardBackground()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(6)) }
        }
        inputsBox.addView(durationInput)

        val durationPresets = listOf(15, 25, 45, 60, 90, 120)
        val presetScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(12))
            }
        }
        val presetRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        for (m in durationPresets) {
            presetRow.addView(TextView(host).apply {
                text = "${m}m"
                textSize = 11.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(themeCoordinator.textColor)
                background = themeCoordinator.createGlassChip(tintedColor(plannerPrimary, 40), 10f)
                setPadding(dp(10), dp(5), dp(10), dp(5))
                setOnClickListener {
                    it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                    durationInput.setText(m.toString())
                    durationInput.setSelection(durationInput.text.length)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(6), 0)
                }
            })
        }
        presetScroll.addView(presetRow)
        inputsBox.addView(presetScroll)

        val hasInitialSubject = !goal.subjectId.isNullOrBlank() && goal.subjectId != "all"
        var subjectEnabled = hasInitialSubject
        var selectedSubjectId: String? = goal.subjectId
        var selectedSubTopic: String? = goal.subTopic
        val allSubjects = SubjectTagManager.getAllSubjects(host)

        val subjectCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        val subjectHeaderRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val subjectTextCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        subjectTextCol.addView(TextView(host).apply {
            text = "Subject & Topic"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
        })
        subjectTextCol.addView(TextView(host).apply {
            text = "Tag with a specific subject or chapter"
            textSize = 11f
            setTextColor(tintedColor(themeCoordinator.textColor, 140))
        })
        subjectHeaderRow.addView(subjectTextCol)

        val subjectSwitch = SwitchMaterial(host).apply {
            isChecked = hasInitialSubject
        }
        subjectHeaderRow.addView(subjectSwitch)
        subjectCard.addView(subjectHeaderRow)

        val subjectContentContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (hasInitialSubject) View.VISIBLE else View.GONE
            setPadding(0, dp(8), 0, 0)
        }

        val subjectChipScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        val subjectChipRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val subTopicSection = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (selectedSubjectId != null && selectedSubjectId != "all") View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(12))
            }
        }
        subTopicSection.addView(TextView(host).apply {
            text = "Chapter / Sub-Topic (optional)"
            setTextColor(themeCoordinator.textColor)
            alpha = 0.8f
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(6))
        })

        val subTopicChipScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
        }
        val subTopicChipRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        subTopicChipScroll.addView(subTopicChipRow)
        subTopicSection.addView(subTopicChipScroll)

        fun refreshSubTopicChips() {
            val subId = selectedSubjectId
            if (subId == null || subId == "all") {
                subTopicSection.visibility = View.GONE
                selectedSubTopic = null
                return
            }
            subTopicSection.visibility = View.VISIBLE
            subTopicChipRow.removeAllViews()

            val isAllChapters = selectedSubTopic.isNullOrBlank()
            subTopicChipRow.addView(TextView(host).apply {
                text = "All Chapters"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (isAllChapters) Color.WHITE else themeCoordinator.textColor)
                background = if (isAllChapters) {
                    themeCoordinator.createGlassChip(plannerPrimary, 12f)
                } else {
                    themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                }
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    selectedSubTopic = null
                    refreshSubTopicChips()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            })

            val subTopics = SubjectTagManager.getSubTopics(host, subId)
            for (st in subTopics) {
                val isSelected = selectedSubTopic == st
                subTopicChipRow.addView(TextView(host).apply {
                    text = st
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(if (isSelected) Color.WHITE else themeCoordinator.textColor)
                    background = if (isSelected) {
                        themeCoordinator.createGlassChip(plannerPrimary, 12f)
                    } else {
                        themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setOnClickListener {
                        selectedSubTopic = st
                        refreshSubTopicChips()
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, dp(8), 0)
                    }
                })
            }

            subTopicChipRow.addView(TextView(host).apply {
                text = "+ Add Chapter"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(plannerPrimary)
                background = themeCoordinator.createGlassChip(tintedColor(plannerPrimary, 35), 12f)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    promptAddSubTopicDialog(subId) { newName ->
                        selectedSubTopic = newName
                        refreshSubTopicChips()
                    }
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            })
        }

        fun refreshSubjectChips() {
            subjectChipRow.removeAllViews()

            val isAllSelected = selectedSubjectId == null || selectedSubjectId == "all"
            subjectChipRow.addView(TextView(host).apply {
                text = "All Subjects"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (isAllSelected) Color.WHITE else themeCoordinator.textColor)
                background = if (isAllSelected) {
                    themeCoordinator.createGlassChip(plannerPrimary, 12f)
                } else {
                    themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                }
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    selectedSubjectId = null
                    selectedSubTopic = null
                    refreshSubjectChips()
                    refreshSubTopicChips()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            })

            for (sub in allSubjects) {
                val isSelected = selectedSubjectId == sub.id
                val subColor = try { Color.parseColor(sub.colorHex) } catch (_: Exception) { plannerPrimary }
                subjectChipRow.addView(TextView(host).apply {
                    text = sub.name
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(if (isSelected) Color.WHITE else themeCoordinator.textColor)
                    background = if (isSelected) {
                        themeCoordinator.createGlassChip(subColor, 12f)
                    } else {
                        themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setOnClickListener {
                        selectedSubjectId = sub.id
                        selectedSubTopic = null
                        refreshSubjectChips()
                        refreshSubTopicChips()
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, dp(8), 0)
                    }
                })
            }
        }
        refreshSubjectChips()
        refreshSubTopicChips()
        subjectChipScroll.addView(subjectChipRow)
        subjectContentContainer.addView(subjectChipScroll)
        subjectContentContainer.addView(subTopicSection)
        subjectCard.addView(subjectContentContainer)
        inputsBox.addView(subjectCard)

        subjectSwitch.setOnCheckedChangeListener { _, isChecked ->
            subjectEnabled = isChecked
            if (isChecked && (selectedSubjectId == null || selectedSubjectId == "all")) {
                selectedSubjectId = SubjectTagManager.getSelectedSubject(host).id
                refreshSubjectChips()
                refreshSubTopicChips()
            }
            subjectContentContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        val hasInitialSchedule = goal.scheduledDays.isNotEmpty() && goal.scheduledDays.size < 7
        var scheduleEnabled = hasInitialSchedule
        val selectedDays = goal.scheduledDays.toMutableSet()
        val scheduleDaysList = listOf(
            1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun"
        )

        val scheduleCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        val scheduleHeaderRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val scheduleTextCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        scheduleTextCol.addView(TextView(host).apply {
            text = "Scheduled Days"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
        })
        scheduleTextCol.addView(TextView(host).apply {
            text = "Choose active study days (otherwise every day)"
            textSize = 11f
            setTextColor(tintedColor(themeCoordinator.textColor, 140))
        })
        scheduleHeaderRow.addView(scheduleTextCol)

        val scheduleSwitch = SwitchMaterial(host).apply {
            isChecked = hasInitialSchedule
        }
        scheduleHeaderRow.addView(scheduleSwitch)
        scheduleCard.addView(scheduleHeaderRow)

        val scheduleContentContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (hasInitialSchedule) View.VISIBLE else View.GONE
            setPadding(0, dp(8), 0, 0)
        }

        val scheduleChipScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(4))
            }
        }
        val scheduleChipRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
        scheduleChipScroll.addView(scheduleChipRow)

        fun refreshScheduleChips() {
            scheduleChipRow.removeAllViews()

            val isEveryDay = selectedDays.isEmpty() || selectedDays.size == 7
            scheduleChipRow.addView(TextView(host).apply {
                text = "Every Day"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (isEveryDay) Color.WHITE else themeCoordinator.textColor)
                background = if (isEveryDay) {
                    themeCoordinator.createGlassChip(plannerPrimary, 12f)
                } else {
                    themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                }
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    selectedDays.clear()
                    refreshScheduleChips()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(8), 0)
                }
            })

            for ((dayInt, dayLabel) in scheduleDaysList) {
                val isSelected = !isEveryDay && selectedDays.contains(dayInt)
                scheduleChipRow.addView(TextView(host).apply {
                    text = dayLabel
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(if (isSelected) Color.WHITE else themeCoordinator.textColor)
                    background = if (isSelected) {
                        themeCoordinator.createGlassChip(plannerPrimary, 12f)
                    } else {
                        themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setOnClickListener {
                        if (isEveryDay) {
                            selectedDays.clear()
                            selectedDays.add(dayInt)
                        } else {
                            if (selectedDays.contains(dayInt)) {
                                selectedDays.remove(dayInt)
                            } else {
                                selectedDays.add(dayInt)
                            }
                        }
                        refreshScheduleChips()
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, dp(8), 0)
                    }
                })
            }
        }
        refreshScheduleChips()
        scheduleContentContainer.addView(scheduleChipScroll)
        scheduleCard.addView(scheduleContentContainer)
        inputsBox.addView(scheduleCard)

        scheduleSwitch.setOnCheckedChangeListener { _, isChecked ->
            scheduleEnabled = isChecked
            scheduleContentContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        var reminderEnabled = goal.reminderEnabled
        var reminderHour = goal.reminderHour
        var reminderMinute = goal.reminderMinute

        val reminderCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(14))
            }
        }

        val reminderHeaderRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val reminderTextCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        reminderTextCol.addView(TextView(host).apply {
            text = "Reminder"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
        })
        reminderTextCol.addView(TextView(host).apply {
            text = "Get notified when it's time to study"
            textSize = 11f
            setTextColor(tintedColor(themeCoordinator.textColor, 140))
        })
        reminderHeaderRow.addView(reminderTextCol)

        val reminderSwitch = SwitchMaterial(host).apply {
            isChecked = reminderEnabled
        }
        reminderHeaderRow.addView(reminderSwitch)
        reminderCard.addView(reminderHeaderRow)

        val timePickerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = if (reminderEnabled) View.VISIBLE else View.GONE
            setPadding(0, dp(8), 0, dp(2))
        }

        val timePill = TextView(host).apply {
            text = formatReminderTime(reminderHour, reminderMinute)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(plannerPrimary)
            background = themeCoordinator.createGlassChip(tintedColor(plannerPrimary, 40), 12f)
            val clockIcon = androidx.core.content.ContextCompat.getDrawable(host, R.drawable.ic_clock)?.mutate()?.apply {
                setTint(plannerPrimary)
                setBounds(0, 0, dp(15), dp(15))
            }
            setCompoundDrawables(clockIcon, null, null, null)
            compoundDrawablePadding = dp(6)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            isClickable = true
            setOnClickListener {
                WheelTimePickerDialog.show(
                    context = host,
                    initialHour24 = reminderHour,
                    initialMinute = reminderMinute,
                    title = "Alert Time"
                ) { hourOfDay, minute ->
                    reminderHour = hourOfDay
                    reminderMinute = minute
                    text = formatReminderTime(reminderHour, reminderMinute)
                }
            }
        }
        timePickerRow.addView(TextView(host).apply {
            text = "Alert at: "
            textSize = 12f
            setTextColor(tintedColor(themeCoordinator.textColor, 180))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        timePickerRow.addView(timePill)
        reminderCard.addView(timePickerRow)

        reminderSwitch.setOnCheckedChangeListener { _, isChecked ->
            reminderEnabled = isChecked
            timePickerRow.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        inputsBox.addView(reminderCard)

        scrollContainer.addView(inputsBox)
        content.addView(scrollContainer)

        val btnRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        btnRow.addView(Button(host).apply {
            text = "Delete"
            setTextColor(Color.parseColor("#EF4444"))
            background = null
            setOnClickListener {
                dialog.dismiss()
                showConfirmDialog(
                    title = "Delete Goal?",
                    message = "Are you sure you want to remove '${goal.title}' from your planner?"
                ) {
                    val currentGoals = loadSessionGoalsFromJson(
                        host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                            .getString("session_goals_json", "[]") ?: "[]"
                    ).toMutableList()
                    val updated = currentGoals.filter { it.id != goal.id }
                    saveSessionGoalsToJson(updated)
                    GoalReminderScheduler.cancelGoalReminder(host, goal.id)
                    PlannerHistoryManager.snapshotToday(host, updated)
                    refreshStatsPanel()
                }
            }
        })

        btnRow.addView(View(host).apply { layoutParams = LinearLayout.LayoutParams(0, 0, 1f) })

        btnRow.addView(Button(host).apply {
            text = "Cancel"
            setTextColor(themeCoordinator.textColor)
            background = null
            setOnClickListener { dialog.dismiss() }
        })
        btnRow.addView(Button(host).apply {
            text = "Save Changes"
            setTextColor(ThemeCoordinator.getContrastColor(plannerPrimary))
            background = rippleBackground(plannerPrimary)
            setOnClickListener {
                val newTitle = titleInput.text.toString().trim()
                if (newTitle.isNotBlank()) {
                    val newNote = noteInput.text.toString().trim()
                    val rawMins = durationInput.text.toString().toIntOrNull() ?: 0
                    val newTargetMins = rawMins.coerceAtMost(1440)

                    val currentGoals = loadSessionGoalsFromJson(
                        host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                            .getString("session_goals_json", "[]") ?: "[]"
                    ).toMutableList()
                    val idx = currentGoals.indexOfFirst { it.id == goal.id }
                    if (idx >= 0) {
                        val oldG = currentGoals[idx]
                        val scheduledList = if (scheduleEnabled && selectedDays.isNotEmpty() && selectedDays.size < 7) {
                            selectedDays.sorted()
                        } else {
                            emptyList()
                        }
                        val updatedGoal = PlannerGoal(
                            id = oldG.id,
                            title = newTitle,
                            note = newNote,
                            targetMinutes = newTargetMins,
                            completed = oldG.completed,
                            checkedAt = oldG.checkedAt,
                            createdAt = oldG.createdAt,
                            subjectId = if (subjectEnabled) selectedSubjectId else null,
                            subTopic = if (subjectEnabled) selectedSubTopic else null,
                            scheduledDays = scheduledList,
                            reminderEnabled = reminderEnabled,
                            reminderHour = reminderHour,
                            reminderMinute = reminderMinute
                        )
                        currentGoals[idx] = updatedGoal
                        saveSessionGoalsToJson(currentGoals)
                        if (reminderEnabled && !oldG.completed) {
                            GoalReminderScheduler.scheduleGoalReminder(host, updatedGoal)
                        } else {
                            GoalReminderScheduler.cancelGoalReminder(host, oldG.id)
                        }
                        refreshStatsPanel()
                    }
                }
                dialog.dismiss()
            }
        })
        content.addView(btnRow)

        dialog.setContentView(content)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (host.resources.displayMetrics.widthPixels * 0.90f).toInt(),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        dialog.show()
    }
}
