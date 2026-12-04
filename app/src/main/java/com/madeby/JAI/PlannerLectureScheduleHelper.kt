package com.madeby.JAI

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.switchmaterial.SwitchMaterial
import java.util.Locale
import java.util.UUID

/**
 * Class timetable / lecture schedule persistence and dialogs extracted from [PlannerPanelBuilder].
 */
internal class PlannerLectureScheduleHelper(private val host: MainActivity) {

    private val themeCoordinator get() = host.themeCoordinator
    private fun dp(v: Int): Int = host.dp(v)
    private fun tintedColor(color: Int, alpha: Int): Int = host.tintedColor(color, alpha)
    private fun rippleBackground(color: Int) = host.rippleBackground(color)

    fun loadLectureSchedulesFromJson(jsonStr: String): List<LectureScheduleItem> {
        return try {
            val array = org.json.JSONArray(jsonStr)
            val list = mutableListOf<LectureScheduleItem>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    LectureScheduleItem(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        title = obj.optString("title", "Lecture"),
                        startTime = obj.optString("startTime", "09:00"),
                        endTime = obj.optString("endTime", "10:00"),
                        enabled = obj.optBoolean("enabled", true),
                        subjectId = obj.optString("subjectId", "general")
                    )
                )
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveLectureSchedulesToJson(items: List<LectureScheduleItem>) {
        val array = org.json.JSONArray()
        for (item in items) {
            val obj = org.json.JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("startTime", item.startTime)
                put("endTime", item.endTime)
                put("enabled", item.enabled)
                put("subjectId", item.subjectId)
            }
            array.put(obj)
        }
        val prefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val hasEnabled = items.any { it.enabled }
        prefs.edit()
            .putString("lecture_schedules_json", array.toString())
            .apply()

        if (hasEnabled) {
            LectureScheduleScheduler.scheduleAll(host)
        } else {
            LectureScheduleScheduler.cancelAll(host)
        }
    }

    fun showLectureScheduleManagerDialog() {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val contentWidth = (host.resources.displayMetrics.widthPixels * 0.82).toInt()
        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(24f)
            setPadding(dp(20), dp(20), dp(20), dp(18))
        }

        val topRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(host).apply {
            text = "\uD83C\uDF93 Class Timetable"
            setTextColor(themeCoordinator.primaryColor)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val addBtn = TextView(host).apply {
            text = "+ Add Class"
            setTextColor(themeCoordinator.primaryColor)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 110), 12f)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener {
                dialog.dismiss()
                showAddLectureScheduleDialog()
            }
        }
        topRow.addView(addBtn)
        content.addView(topRow)

        val prefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val items = loadLectureSchedulesFromJson(prefs.getString("lecture_schedules_json", "[]") ?: "[]")

        fun formatScheduleTime(timeStr: String): String {
            val parts = timeStr.trim().split(":")
            if (parts.size == 2) {
                val h = parts[0].toIntOrNull() ?: 0
                val m = parts[1].toIntOrNull() ?: 0
                return TimeFormat.formatHourMinute(host, h, m)
            }
            return timeStr
        }

        if (items.isEmpty()) {
            content.addView(TextView(host).apply {
                text = "No scheduled classes yet.\nTap '+ Add Class' to set start and end times."
                setTextColor(themeCoordinator.textColor)
                alpha = 0.6f
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, dp(24), 0, dp(24))
            })
        } else {
            val listContainer = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(12), 0, dp(12))
            }
            for (item in items) {
                val row = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = themeCoordinator.createCardBackground()
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, 0, dp(8)) }
                }
                val textCol = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                SubjectTagManager.resolveSubject(host, item.subjectId)
                textCol.addView(TextView(host).apply {
                    text = item.title
                    setTextColor(themeCoordinator.textColor)
                    textSize = 15f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                })
                textCol.addView(TextView(host).apply {
                    text = "${formatScheduleTime(item.startTime)} - ${formatScheduleTime(item.endTime)}"
                    setTextColor(themeCoordinator.primaryColor)
                    textSize = 13f
                    typeface = Typeface.MONOSPACE
                })
                row.addView(textCol)

                val toggleSwitch = SwitchMaterial(host).apply {
                    isChecked = item.enabled
                    scaleX = 0.75f
                    scaleY = 0.75f
                    setOnCheckedChangeListener { _, isChecked ->
                        val updated = items.map { if (it.id == item.id) it.copy(enabled = isChecked) else it }
                        saveLectureSchedulesToJson(updated)
                    }
                }
                row.addView(toggleSwitch)

                row.addView(TextView(host).apply {
                    text = "\u270F\uFE0F"
                    textSize = 14f
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    setOnClickListener {
                        dialog.dismiss()
                        showAddLectureScheduleDialog(editItem = item)
                    }
                })

                row.addView(TextView(host).apply {
                    text = "\u2715"
                    setTextColor(themeCoordinator.textColor)
                    alpha = 0.5f
                    textSize = 16f
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    setOnClickListener {
                        host.showConfirmDialog(
                            "Delete Class?",
                            "Are you sure you want to remove '${item.title}' from your timetable?"
                        ) {
                            val updated = items.filter { it.id != item.id }
                            saveLectureSchedulesToJson(updated)
                            dialog.dismiss()
                            showLectureScheduleManagerDialog()
                        }
                    }
                })
                listContainer.addView(row)
            }
            content.addView(listContainer)
        }

        content.addView(Button(host).apply {
            text = "Close"
            setTextColor(themeCoordinator.textColor)
            background = null
            setOnClickListener { dialog.dismiss() }
        })
        dialog.setContentView(content)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(contentWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    fun showAddLectureScheduleDialog(editItem: LectureScheduleItem? = null) {
        try {
            val dialog = Dialog(host)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

            val contentWidth = (host.resources.displayMetrics.widthPixels * 0.75).toInt()
            val content = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createDialogBackground(24f)
                setPadding(dp(20), dp(18), dp(20), dp(18))
            }

            content.addView(TextView(host).apply {
                text = if (editItem != null) "Edit Class Schedule" else "Add Class Schedule"
                setTextColor(themeCoordinator.primaryColor)
                textSize = 17f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(0, 0, 0, dp(14))
            })

            val titleInput = android.widget.EditText(host).apply {
                hint = "Class Title (e.g. Physics 101)"
                if (editItem != null) setText(editItem.title)
                filters = arrayOf(android.text.InputFilter.LengthFilter(100))
                setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
                setTextColor(themeCoordinator.textColor)
                textSize = 14f
                background = themeCoordinator.createCardBackground()
                setPadding(dp(14), dp(11), dp(14), dp(11))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(14)) }
            }
            content.addView(titleInput)

            fun parseIsPm(time24: String?): Boolean {
                if (time24.isNullOrBlank()) return false
                val parts = time24.split(":")
                if (parts.size == 2) {
                    val h = parts[0].toIntOrNull() ?: 0
                    return h >= 12
                }
                return false
            }

            var startIsPm = parseIsPm(editItem?.startTime)
            var endIsPm = parseIsPm(editItem?.endTime)

            fun createTimeInputGroup(initTime24: String?): Triple<LinearLayout, android.widget.EditText, android.widget.EditText> {
                val group = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }

                var hInit = ""
                var mInit = ""
                if (!initTime24.isNullOrBlank()) {
                    val parts = initTime24.split(":")
                    if (parts.size == 2) {
                        val h24 = parts[0].toIntOrNull() ?: 0
                        val h12 = if (h24 % 12 == 0) 12 else h24 % 12
                        hInit = String.format(Locale.US, "%02d", h12)
                        mInit = parts[1]
                    }
                }

                val hourEdit = android.widget.EditText(host).apply {
                    hint = "10"
                    if (hInit.isNotBlank()) setText(hInit)
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER
                    filters = arrayOf(android.text.InputFilter.LengthFilter(2))
                    setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
                    setTextColor(themeCoordinator.textColor)
                    textSize = 15f
                    typeface = Typeface.MONOSPACE
                    gravity = Gravity.CENTER
                    background = themeCoordinator.createCardBackground()
                    setPadding(dp(8), dp(9), dp(8), dp(9))
                    layoutParams = LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT)
                }

                val colonLabel = TextView(host).apply {
                    text = ":"
                    setTextColor(themeCoordinator.primaryColor)
                    textSize = 18f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setPadding(dp(4), 0, dp(4), 0)
                }

                val minEdit = android.widget.EditText(host).apply {
                    hint = "00"
                    if (mInit.isNotBlank()) setText(mInit)
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER
                    filters = arrayOf(android.text.InputFilter.LengthFilter(2))
                    setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
                    setTextColor(themeCoordinator.textColor)
                    textSize = 15f
                    typeface = Typeface.MONOSPACE
                    gravity = Gravity.CENTER
                    background = themeCoordinator.createCardBackground()
                    setPadding(dp(8), dp(9), dp(8), dp(9))
                    layoutParams = LinearLayout.LayoutParams(dp(48), LinearLayout.LayoutParams.WRAP_CONTENT)
                }

                hourEdit.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) {
                        if (s?.length == 2) {
                            minEdit.requestFocus()
                        }
                    }
                })

                group.addView(hourEdit)
                group.addView(colonLabel)
                group.addView(minEdit)
                return Triple(group, hourEdit, minEdit)
            }

            content.addView(TextView(host).apply {
                text = "Start Time"
                setTextColor(themeCoordinator.textColor)
                textSize = 12f
                setPadding(0, 0, 0, dp(4))
            })
            val startRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(12)) }
            }
            val (startGroup, startHEdit, startMEdit) = createTimeInputGroup(editItem?.startTime)
            startRow.addView(startGroup)

            val startAmBtn = TextView(host).apply {
                text = "AM"
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(dp(14), dp(9), dp(14), dp(9))
            }
            val startPmBtn = TextView(host).apply {
                text = "PM"
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(dp(14), dp(9), dp(14), dp(9))
            }
            val activeToggleTextColor: Int = ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor)
            startAmBtn.setOnClickListener {
                startIsPm = false
                startAmBtn.setTextColor(activeToggleTextColor)
                startAmBtn.background = rippleBackground(themeCoordinator.primaryColor)
                startPmBtn.setTextColor(themeCoordinator.textColor)
                startPmBtn.background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 10f)
            }
            startPmBtn.setOnClickListener {
                startIsPm = true
                startPmBtn.setTextColor(activeToggleTextColor)
                startPmBtn.background = rippleBackground(themeCoordinator.primaryColor)
                startAmBtn.setTextColor(themeCoordinator.textColor)
                startAmBtn.background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 10f)
            }

            startAmBtn.setTextColor(if (!startIsPm) activeToggleTextColor else themeCoordinator.textColor)
            startAmBtn.background = if (!startIsPm) {
                rippleBackground(themeCoordinator.primaryColor)
            } else {
                themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 10f)
            }
            startPmBtn.setTextColor(if (startIsPm) activeToggleTextColor else themeCoordinator.textColor)
            startPmBtn.background = if (startIsPm) {
                rippleBackground(themeCoordinator.primaryColor)
            } else {
                themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 10f)
            }

            val startToggleRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(14), 0, 0, 0) }
            }
            startToggleRow.addView(startAmBtn)
            startToggleRow.addView(startPmBtn)
            startRow.addView(startToggleRow)
            content.addView(startRow)

            content.addView(TextView(host).apply {
                text = "End Time"
                setTextColor(themeCoordinator.textColor)
                textSize = 12f
                setPadding(0, 0, 0, dp(4))
            })
            val endRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(12)) }
            }
            val (endGroup, endHEdit, endMEdit) = createTimeInputGroup(editItem?.endTime)
            endRow.addView(endGroup)

            val endAmBtn = TextView(host).apply {
                text = "AM"
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(dp(14), dp(9), dp(14), dp(9))
            }
            val endPmBtn = TextView(host).apply {
                text = "PM"
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(dp(14), dp(9), dp(14), dp(9))
            }
            endAmBtn.setOnClickListener {
                endIsPm = false
                endAmBtn.setTextColor(activeToggleTextColor)
                endAmBtn.background = rippleBackground(themeCoordinator.primaryColor)
                endPmBtn.setTextColor(themeCoordinator.textColor)
                endPmBtn.background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 10f)
            }
            endPmBtn.setOnClickListener {
                endIsPm = true
                endPmBtn.setTextColor(activeToggleTextColor)
                endPmBtn.background = rippleBackground(themeCoordinator.primaryColor)
                endAmBtn.setTextColor(themeCoordinator.textColor)
                endAmBtn.background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 10f)
            }

            endAmBtn.setTextColor(if (!endIsPm) activeToggleTextColor else themeCoordinator.textColor)
            endAmBtn.background = if (!endIsPm) {
                rippleBackground(themeCoordinator.primaryColor)
            } else {
                themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 10f)
            }
            endPmBtn.setTextColor(if (endIsPm) activeToggleTextColor else themeCoordinator.textColor)
            endPmBtn.background = if (endIsPm) {
                rippleBackground(themeCoordinator.primaryColor)
            } else {
                themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 10f)
            }

            val endToggleRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(14), 0, 0, 0) }
            }
            endToggleRow.addView(endAmBtn)
            endToggleRow.addView(endPmBtn)
            endRow.addView(endToggleRow)
            content.addView(endRow)

            content.addView(TextView(host).apply {
                text = "Subject Tag"
                setTextColor(themeCoordinator.textColor)
                textSize = 12f
                setPadding(0, 0, 0, dp(4))
            })

            val availableSubjects = SubjectTagManager.getAllSubjects(host).toMutableList()
            val initSubId = editItem?.subjectId ?: SubjectTagManager.getSelectedSubject(host).id
            var chosenSubId = initSubId

            val subjectRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(14)) }
            }

            val subjectSelectBtn = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = themeCoordinator.createCardBackground()
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val curInit = availableSubjects.find { it.id == chosenSubId }
                ?: availableSubjects.firstOrNull()
                ?: SubjectTagManager.DEFAULT_SUBJECTS[0]
            val subjectLabelTv = TextView(host).apply {
                text = curInit.name
                setTextColor(themeCoordinator.textColor)
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setSingleLine(true)
                ellipsize = android.text.TextUtils.TruncateAt.END
            }

            val subjectArrowTv = ThemeCoordinator.createIconView(
                host, R.drawable.ic_unfold_more, themeCoordinator.primaryColor, sizeDp = 15
            ).apply {
                (layoutParams as? LinearLayout.LayoutParams)?.marginStart = dp(4)
            }

            subjectSelectBtn.addView(subjectLabelTv)
            subjectSelectBtn.addView(subjectArrowTv)

            val addQuickSubBtn = TextView(host).apply {
                text = "+ Add"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(themeCoordinator.primaryColor)
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 40), 10f)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(dp(8), 0, 0, 0)
                }
            }

            fun updateSubjectLabel() {
                val cur = availableSubjects.find { it.id == chosenSubId }
                    ?: availableSubjects.firstOrNull()
                    ?: SubjectTagManager.DEFAULT_SUBJECTS[0]
                subjectLabelTv.text = cur.name
            }

            fun openSubjectPickerMenu() {
                val subDialog = Dialog(host)
                subDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
                val dialogLayout = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    background = themeCoordinator.createDialogBackground(20f)
                    setPadding(dp(18), dp(18), dp(18), dp(16))
                }
                dialogLayout.addView(TextView(host).apply {
                    text = "Select Subject"
                    setTextColor(themeCoordinator.textColor)
                    textSize = 16f
                    typeface = host.themeCoordinator.getAppTypeface(isBold = true)
                    setPadding(0, 0, 0, dp(12))
                })

                val scroll = ScrollView(host).apply {
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                    isVerticalScrollBarEnabled = false
                }
                val itemsList = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                }

                for (s in availableSubjects) {
                    val isCur = s.id == chosenSubId
                    val item = LinearLayout(host).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = if (isCur) {
                            themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 12f)
                        } else {
                            rippleBackground(tintedColor(themeCoordinator.textColor, 15))
                        }
                        setPadding(dp(14), dp(10), dp(14), dp(10))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, 0, 0, dp(6))
                        }
                        isClickable = true
                        setOnClickListener {
                            chosenSubId = s.id
                            updateSubjectLabel()
                            subDialog.dismiss()
                        }
                    }
                    val itemSubColor = try { Color.parseColor(s.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                    item.addView(View(host).apply {
                        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(itemSubColor) }
                        layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { setMargins(0, 0, dp(10), 0) }
                    })
                    item.addView(TextView(host).apply {
                        text = s.name
                        setTextColor(if (isCur) Color.WHITE else themeCoordinator.textColor)
                        textSize = 14f
                        typeface = host.themeCoordinator.getAppTypeface(isBold = isCur)
                    })
                    itemsList.addView(item)
                }

                val addRow = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 35), 12f)
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, dp(4), 0, dp(6))
                    }
                    isClickable = true
                    setOnClickListener {
                        subDialog.dismiss()
                        host.showAddCustomSubjectDialog { newSub ->
                            availableSubjects.clear()
                            availableSubjects.addAll(SubjectTagManager.getAllSubjects(host))
                            chosenSubId = newSub.id
                            updateSubjectLabel()
                        }
                    }
                }
                addRow.addView(TextView(host).apply {
                    text = "＋ Add New Subject..."
                    setTextColor(themeCoordinator.primaryColor)
                    textSize = 14f
                    typeface = host.themeCoordinator.getAppTypeface(isBold = true)
                })
                itemsList.addView(addRow)
                scroll.addView(itemsList)
                dialogLayout.addView(scroll)

                subDialog.setContentView(dialogLayout)
                subDialog.window?.apply {
                    setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
                    setLayout(
                        (host.resources.displayMetrics.widthPixels * 0.85f).toInt(),
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                subDialog.show()
            }

            subjectSelectBtn.setOnClickListener { openSubjectPickerMenu() }
            addQuickSubBtn.setOnClickListener {
                host.showAddCustomSubjectDialog { newSub ->
                    availableSubjects.clear()
                    availableSubjects.addAll(SubjectTagManager.getAllSubjects(host))
                    chosenSubId = newSub.id
                    updateSubjectLabel()
                }
            }

            subjectRow.addView(subjectSelectBtn)
            subjectRow.addView(addQuickSubBtn)
            content.addView(subjectRow)

            fun convertTo24h(hEdit: android.widget.EditText, mEdit: android.widget.EditText, isPm: Boolean): String {
                val rawH = hEdit.text.toString().trim().toIntOrNull() ?: return ""
                val rawM = mEdit.text.toString().trim().toIntOrNull() ?: 0
                val h12 = rawH.coerceIn(1, 12)
                val m = rawM.coerceIn(0, 59)
                val h24 = when {
                    isPm && h12 < 12 -> h12 + 12
                    !isPm && h12 == 12 -> 0
                    else -> h12
                }
                return String.format(Locale.US, "%02d:%02d", h24, m)
            }

            val btnRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, dp(10), 0, 0)
            }
            btnRow.addView(Button(host).apply {
                text = "Cancel"
                setTextColor(themeCoordinator.textColor)
                background = null
                setOnClickListener {
                    dialog.dismiss()
                    showLectureScheduleManagerDialog()
                }
            })
            btnRow.addView(Button(host).apply {
                text = if (editItem != null) "Update Class" else "Save Class"
                setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
                background = rippleBackground(themeCoordinator.primaryColor)
                setOnClickListener {
                    val titleText = titleInput.text.toString().trim().take(100)
                    val startText = convertTo24h(startHEdit, startMEdit, startIsPm)
                    val endText = convertTo24h(endHEdit, endMEdit, endIsPm)
                    val selectedSubjectId = chosenSubId

                    if (titleText.isBlank() || startText.isBlank() || endText.isBlank()) {
                        AppToast.show(host, "Please fill all fields")
                        return@setOnClickListener
                    }
                    val sM = parseTimeToMinutes(startText)
                    val eM = parseTimeToMinutes(endText)
                    if (sM == null || eM == null || eM <= sM) {
                        AppToast.show(host, "End time must be after start time")
                        return@setOnClickListener
                    }

                    val currentSchedules = loadLectureSchedulesFromJson(
                        host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                            .getString("lecture_schedules_json", "[]") ?: "[]"
                    ).toMutableList()
                    if (editItem != null) {
                        val idx = currentSchedules.indexOfFirst { it.id == editItem.id }
                        if (idx != -1) {
                            currentSchedules[idx] = editItem.copy(
                                title = titleText,
                                startTime = startText,
                                endTime = endText,
                                subjectId = selectedSubjectId
                            )
                        }
                    } else {
                        currentSchedules.add(
                            LectureScheduleItem(
                                title = titleText,
                                startTime = startText,
                                endTime = endText,
                                subjectId = selectedSubjectId
                            )
                        )
                    }
                    saveLectureSchedulesToJson(currentSchedules)
                    LectureScheduleScheduler.scheduleAll(host)
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        val am = host.getSystemService(Context.ALARM_SERVICE) as? android.app.AlarmManager
                        if (am != null && !am.canScheduleExactAlarms()) {
                            host.showCustomDialog(
                                badge = "EXACT ALARMS",
                                title = "Allow Alarms & Reminders",
                                message = "To start scheduled classes on time in the background, please allow Alarms & reminders for StudyTimer.",
                                positiveText = "OPEN SETTINGS",
                                onPositive = {
                                    try {
                                        val intent = android.content.Intent(
                                            android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM
                                        ).apply {
                                            data = android.net.Uri.parse("package:${host.packageName}")
                                        }
                                        host.startActivity(intent)
                                    } catch (_: Exception) {}
                                },
                                negativeText = "LATER"
                            )
                        }
                    }
                    dialog.dismiss()
                    showLectureScheduleManagerDialog()
                }
            })
            content.addView(btnRow)

            dialog.setContentView(content)
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.show()
            dialog.window?.setLayout(contentWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        } catch (e: Exception) {
            android.util.Log.e("StudyTimer", "Error in showAddLectureScheduleDialog", e)
        }
    }
}
