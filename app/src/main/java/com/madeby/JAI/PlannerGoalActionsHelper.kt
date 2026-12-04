package com.madeby.JAI

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.launch

internal data class MatrixGoalItem(
    val id: String,
    val title: String,
    val note: String = "",
    val targetMinutes: Int = 0,
    val isDeleted: Boolean = false,
    val subjectId: String? = null,
    val subTopic: String? = null,
    val scheduledDays: List<Int> = emptyList(),
    val createdAt: Long = 0L
)

/**
 * Goal detail card, merge dialog, archived goal action menu, and history delete dialog
 * extracted from [PlannerPanelBuilder].
 */
internal class PlannerGoalActionsHelper(
    private val host: MainActivity,
    private val showGoalHistoryDialog: (SessionGoal) -> Unit
) {
    private val themeCoordinator get() = host.themeCoordinator
    private fun dp(v: Int): Int = host.dp(v)
    private fun tintedColor(color: Int, alpha: Int): Int = host.tintedColor(color, alpha)
    private fun resolvePlannerColors() = host.resolvePlannerColors()
    private fun loadSessionGoalsFromJson(jsonStr: String) = host.loadSessionGoalsFromJson(jsonStr)
    private fun saveSessionGoalsToJson(goals: List<SessionGoal>) = host.saveSessionGoalsToJson(goals)
    private fun createDivider() = host.createDivider()

    fun showGoalDetailFloatingCard(item: Any, onRefresh: (() -> Unit)? = null) {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val (plannerPrimary, plannerSecondary) = resolvePlannerColors()

        val itemId: String
        val itemTitle: String
        val itemNote: String
        val itemTargetMins: Int
        val itemIsDeleted: Boolean
        val itemSubjectId: String?
        val itemSubTopic: String?
        val itemScheduledDays: List<Int>
        val itemCreatedAt: Long

        when (item) {
            is MatrixGoalItem -> {
                itemId = item.id
                itemTitle = item.title
                itemNote = item.note
                itemTargetMins = item.targetMinutes
                itemIsDeleted = item.isDeleted
                itemSubjectId = item.subjectId
                itemSubTopic = item.subTopic
                itemScheduledDays = item.scheduledDays
                itemCreatedAt = item.createdAt
            }
            is PlannerGoal -> {
                itemId = item.id
                itemTitle = item.title
                itemNote = item.note
                itemTargetMins = item.targetMinutes
                itemIsDeleted = false
                itemSubjectId = item.subjectId
                itemSubTopic = item.subTopic
                itemScheduledDays = item.scheduledDays
                itemCreatedAt = item.createdAt
            }
            else -> {
                itemId = runCatching { item.javaClass.getDeclaredField("id").apply { isAccessible = true }.get(item) as String }.getOrNull()
                    ?: runCatching { item.javaClass.getMethod("getId").invoke(item) as String }.getOrNull() ?: ""
                itemTitle = runCatching { item.javaClass.getDeclaredField("title").apply { isAccessible = true }.get(item) as String }.getOrNull()
                    ?: runCatching { item.javaClass.getMethod("getTitle").invoke(item) as String }.getOrNull() ?: ""
                itemNote = runCatching { item.javaClass.getDeclaredField("note").apply { isAccessible = true }.get(item) as String }.getOrNull()
                    ?: runCatching { item.javaClass.getMethod("getNote").invoke(item) as String }.getOrNull() ?: ""
                itemTargetMins = runCatching { item.javaClass.getDeclaredField("targetMinutes").apply { isAccessible = true }.get(item) as Int }.getOrNull()
                    ?: runCatching { item.javaClass.getMethod("getTargetMinutes").invoke(item) as Int }.getOrNull() ?: 0
                itemIsDeleted = runCatching { item.javaClass.getDeclaredField("isDeleted").apply { isAccessible = true }.get(item) as Boolean }.getOrNull()
                    ?: runCatching { item.javaClass.getMethod("isDeleted").invoke(item) as Boolean }.getOrNull() ?: false
                itemSubjectId = null
                itemSubTopic = null
                itemScheduledDays = emptyList()
                itemCreatedAt = 0L
            }
        }

        val goalsJson = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            .getString("session_goals_json", "[]") ?: "[]"
        val goalsList = loadSessionGoalsFromJson(goalsJson)
        val activeGoal = goalsList.find { it.id == itemId }
        val noteText = if (activeGoal != null && activeGoal.note.isNotBlank()) activeGoal.note else itemNote
        val targetMins = if (activeGoal != null && activeGoal.targetMinutes > 0) activeGoal.targetMinutes else itemTargetMins

        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(28f)
            setPadding(dp(22), dp(22), dp(22), dp(20))
        }

        content.addView(TextView(host).apply {
            text = if (itemIsDeleted) "ARCHIVED GOAL" else "GOAL DETAILS"
            setTextColor(if (itemIsDeleted) 0xFFF59E0B.toInt() else plannerSecondary)
            textSize = 11f
            letterSpacing = 0.15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })

        val maxCardBodyHeight = dp(240)
        val bodyScroll = ScrollView(host).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(4), 0, dp(4))
            }
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }

        val bodyBox = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
        }

        bodyBox.addView(TextView(host).apply {
            text = if (itemTitle.isNotBlank()) itemTitle else "Untitled Goal"
            setTextColor(plannerPrimary)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
        })

        if (itemIsDeleted) {
            bodyBox.addView(TextView(host).apply {
                text = "Archived from planner • Past history & completions preserved"
                setTextColor(if (themeCoordinator.isDarkMode()) 0xFF94A3B8.toInt() else 0xFF64748B.toInt())
                textSize = 12f
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                setPadding(0, 0, 0, dp(6))
            })
        }

        if (targetMins > 0) {
            bodyBox.addView(TextView(host).apply {
                text = "Target: $targetMins min / day"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.85f
                textSize = 13f
                setPadding(0, 0, 0, dp(6))
            })
        }

        if (noteText.isNotBlank()) {
            bodyBox.addView(createDivider())
            bodyBox.addView(TextView(host).apply {
                text = "NOTES"
                setTextColor(tintedColor(themeCoordinator.textColor, 140))
                textSize = 10f
                letterSpacing = 0.12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(0, dp(10), 0, dp(4))
            })

            bodyBox.addView(TextView(host).apply {
                text = noteText
                setTextColor(if (themeCoordinator.isDarkMode()) themeCoordinator.textColor else 0xFF0F172A.toInt())
                textSize = 14f
                setLineSpacing(dp(3).toFloat(), 1.1f)
                background = if (themeCoordinator.isDarkMode()) {
                    themeCoordinator.createGlassChip(Color.argb(30, 255, 255, 255), 14f)
                } else {
                    GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(0xFFF8FAFC.toInt())
                        setStroke(dp(1), 0xFFCBD5E1.toInt())
                    }
                }
                setPadding(dp(14), dp(10), dp(14), dp(10))
            })
        }

        bodyScroll.addView(bodyBox)
        bodyScroll.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                bodyScroll.viewTreeObserver.removeOnGlobalLayoutListener(this)
                if (bodyScroll.height > maxCardBodyHeight) {
                    bodyScroll.layoutParams = (bodyScroll.layoutParams as LinearLayout.LayoutParams).apply {
                        height = maxCardBodyHeight
                    }
                }
            }
        })
        content.addView(bodyScroll)

        val buttonRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }

        val isDark = themeCoordinator.isDarkMode()
        if (itemIsDeleted) {
            buttonRow.addView(TextView(host).apply {
                text = "Merge Progress"
                setTextColor(Color.WHITE)
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(plannerPrimary)
                }
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(10), dp(10), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 1.25f).apply {
                    rightMargin = dp(6)
                }
                setOnClickListener {
                    dialog.dismiss()
                    showMergeGoalDialog(itemId, itemTitle) {
                        onRefresh?.invoke()
                    }
                }
            })

            buttonRow.addView(TextView(host).apply {
                text = "Restore"
                setTextColor(if (isDark) Color.WHITE else 0xFF0F172A.toInt())
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = if (isDark) {
                    themeCoordinator.createGlassChip(Color.argb(45, 56, 189, 248), 20f)
                } else {
                    GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(0xFFE0F2FE.toInt())
                        setStroke(dp(1), 0xFF38BDF8.toInt())
                    }
                }
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(10), dp(8), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 0.95f).apply {
                    rightMargin = dp(6)
                }
                setOnClickListener {
                    dialog.dismiss()
                    val restored = PlannerHistoryManager.restoreArchivedGoal(
                        context = host,
                        archivedGoalId = itemId,
                        title = itemTitle,
                        note = itemNote,
                        targetMinutes = itemTargetMins,
                        subjectId = itemSubjectId,
                        subTopic = itemSubTopic,
                        scheduledDays = itemScheduledDays,
                        createdAt = itemCreatedAt
                    )
                    if (restored) {
                        AppToast.show(host, "Restored '$itemTitle' to active planner")
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            CloudSyncManager.syncDataToCloud(host)
                        }
                        onRefresh?.invoke()
                    } else {
                        AppToast.show(host, "Goal is already active in planner")
                    }
                }
            })

            buttonRow.addView(TextView(host).apply {
                text = "Close"
                setTextColor(if (isDark) Color.WHITE else 0xFF0F172A.toInt())
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = if (isDark) {
                    themeCoordinator.createGlassChip(Color.argb(35, 255, 255, 255), 20f)
                } else {
                    GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(0xFFF1F5F9.toInt())
                        setStroke(dp(1), 0xFFCBD5E1.toInt())
                    }
                }
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(10), dp(8), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 0.8f)
                setOnClickListener { dialog.dismiss() }
            })
            content.addView(buttonRow)

            content.addView(TextView(host).apply {
                text = "Permanently Delete History"
                setTextColor(0xFFEF4444.toInt())
                textSize = 11.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, dp(2))
                setOnClickListener {
                    dialog.dismiss()
                    showDeletePlannerGoalMatrixDialog(itemId, itemTitle) {
                        onRefresh?.invoke()
                    }
                }
            })
        } else {
            if (activeGoal != null) {
                buttonRow.addView(TextView(host).apply {
                    text = "Goal History"
                    setTextColor(Color.WHITE)
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(plannerPrimary)
                    }
                    gravity = Gravity.CENTER
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(0, 0, dp(8), 0) }
                    setOnClickListener {
                        dialog.dismiss()
                        showGoalHistoryDialog(activeGoal)
                    }
                })
            }

            buttonRow.addView(TextView(host).apply {
                text = "Close"
                setTextColor(if (isDark) Color.WHITE else 0xFF0F172A.toInt())
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = if (isDark) {
                    themeCoordinator.createGlassChip(if (activeGoal != null) Color.argb(40, 255, 255, 255) else plannerPrimary, 20f)
                } else {
                    GradientDrawable().apply {
                        cornerRadius = dp(20).toFloat()
                        setColor(0xFFF1F5F9.toInt())
                        setStroke(dp(1), 0xFFCBD5E1.toInt())
                    }
                }
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    if (activeGoal != null) 0 else LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(44),
                    1f
                )
                setOnClickListener { dialog.dismiss() }
            })
            content.addView(buttonRow)
        }

        dialog.setContentView(content)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (host.resources.displayMetrics.widthPixels * 0.88f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }

    fun showMergeGoalDialog(
        fromGoalId: String,
        fromGoalTitle: String,
        onSuccess: () -> Unit
    ) {
        val isDark = themeCoordinator.isDarkMode()
        val (plannerPrimary, plannerSecondary) = resolvePlannerColors()
        val textColor = themeCoordinator.textColor

        val prefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val goalsJson = prefs.getString("session_goals_json", "[]") ?: "[]"
        val activeGoals = loadSessionGoalsFromJson(goalsJson).filterNot { it.id == fromGoalId }

        if (activeGoals.isEmpty()) {
            DialogFactory.showInfoDialog(
                context = host,
                themeCoordinator = themeCoordinator,
                title = "No Active Goals Found",
                message = "There are no active goals currently in your planner. Please create an active goal first before merging past history."
            )
            return
        }

        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(28f)
            setPadding(dp(22), dp(20), dp(22), dp(18))
        }

        content.addView(TextView(host).apply {
            text = "MERGE GOAL HISTORY"
            setTextColor(plannerSecondary)
            textSize = 11f
            letterSpacing = 0.15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })

        content.addView(TextView(host).apply {
            text = "Merge '$fromGoalTitle' into..."
            setTextColor(plannerPrimary)
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
        })

        content.addView(TextView(host).apply {
            text = "Select an active goal below. All past completed days, checkmarks, and tracked study hours will combine seamlessly into it."
            setTextColor(tintedColor(textColor, if (isDark) 180 else 160))
            textSize = 12.5f
            setLineSpacing(dp(2).toFloat(), 1.05f)
            setPadding(0, 0, 0, dp(14))
        })

        val listScroll = ScrollView(host).apply {
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(220)
            )
        }

        val listContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
        }

        for (active in activeGoals) {
            val sub = if (!active.subjectId.isNullOrBlank() && active.subjectId != "all") {
                SubjectTagManager.resolveSubject(host, active.subjectId)
            } else null

            val subColor = sub?.let { runCatching { Color.parseColor(it.colorHex) }.getOrNull() } ?: plannerPrimary

            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val rowMask = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(Color.WHITE)
                }
                val rowContent = if (isDark) {
                    themeCoordinator.createGlassChip(Color.argb(25, 255, 255, 255), 14f)
                } else {
                    GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(0xFFF8FAFC.toInt())
                        setStroke(dp(1), 0xFFE2E8F0.toInt())
                    }
                }
                background = RippleDrawable(
                    ColorStateList.valueOf(tintedColor(plannerPrimary, 40)),
                    rowContent,
                    rowMask
                )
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
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    DialogFactory.showConfirmationDialog(
                        context = host,
                        themeCoordinator = themeCoordinator,
                        title = "Confirm Merge?",
                        message = "Merge all history from '$fromGoalTitle' into '${active.title}'?\n\nThis will combine all past checkmarks, study records, and streaks into '${active.title}'. '$fromGoalTitle' will be removed from your archived list.",
                        positiveText = "Merge History",
                        negativeText = "Cancel",
                        onConfirm = {
                            PlannerHistoryManager.mergeGoalHistory(
                                context = host,
                                fromGoalId = fromGoalId,
                                toGoalId = active.id,
                                toGoalTitle = active.title
                            )
                            AppToast.show(host, "Merged '$fromGoalTitle' into '${active.title}'")
                            dialog.dismiss()
                            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                                CloudSyncManager.syncDataToCloud(host)
                            }
                            onSuccess()
                        }
                    )
                }
            }

            val iconPill = FrameLayout(host).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    rightMargin = dp(10)
                }
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(tintedColor(subColor, if (isDark) 40 else 25))
                }
            }
            iconPill.addView(ImageView(host).apply {
                setImageResource(R.drawable.ic_merge)
                imageTintList = ColorStateList.valueOf(subColor)
                layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
            })
            row.addView(iconPill)

            val textCol = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(host).apply {
                text = active.title
                setTextColor(if (isDark) themeCoordinator.textColor else 0xFF0F172A.toInt())
                textSize = 14f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            val detailDesc = StringBuilder()
            if (active.targetMinutes > 0) detailDesc.append("${active.targetMinutes}m daily target")
            if (sub != null) {
                if (detailDesc.isNotEmpty()) detailDesc.append(" • ")
                detailDesc.append(sub.name)
            }
            if (detailDesc.isNotEmpty()) {
                textCol.addView(TextView(host).apply {
                    text = detailDesc.toString()
                    setTextColor(tintedColor(textColor, if (isDark) 140 else 150))
                    textSize = 11f
                    typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                })
            }
            row.addView(textCol)
            listContainer.addView(row)
        }
        listScroll.addView(listContainer)
        content.addView(listScroll)

        content.addView(TextView(host).apply {
            text = "Cancel"
            setTextColor(tintedColor(textColor, if (isDark) 180 else 160))
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
                topMargin = dp(8)
            }
            setOnClickListener { dialog.dismiss() }
        })

        dialog.setContentView(content)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((host.resources.displayMetrics.widthPixels * 0.92f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    fun showArchivedGoalActionMenu(item: MatrixGoalItem, onRefresh: () -> Unit) {
        val isDark = themeCoordinator.isDarkMode()
        val (plannerPrimary, plannerSecondary) = resolvePlannerColors()
        val textColor = themeCoordinator.textColor

        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(26f)
            setPadding(dp(20), dp(18), dp(20), dp(16))
        }

        content.addView(TextView(host).apply {
            text = "ARCHIVED GOAL OPTIONS"
            setTextColor(plannerSecondary)
            textSize = 11f
            letterSpacing = 0.15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })

        content.addView(TextView(host).apply {
            text = item.title
            setTextColor(plannerPrimary)
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(14))
        })

        fun createOptionRow(iconRes: Int, iconTint: Int, title: String, subtitle: String, onClick: () -> Unit): View {
            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val rowMask = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.WHITE)
                }
                val rowContent = if (isDark) {
                    themeCoordinator.createGlassChip(Color.argb(25, 255, 255, 255), 12f)
                } else {
                    GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(0xFFF8FAFC.toInt())
                        setStroke(dp(1), 0xFFE2E8F0.toInt())
                    }
                }
                background = RippleDrawable(
                    ColorStateList.valueOf(tintedColor(iconTint, 40)),
                    rowContent,
                    rowMask
                )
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
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    dialog.dismiss()
                    onClick()
                }
            }

            val iconPill = FrameLayout(host).apply {
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    rightMargin = dp(10)
                }
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(tintedColor(iconTint, if (isDark) 40 else 25))
                }
            }
            iconPill.addView(ImageView(host).apply {
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(iconTint)
                layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
            })
            row.addView(iconPill)

            val textCol = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(host).apply {
                text = title
                setTextColor(textColor)
                textSize = 13.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            textCol.addView(TextView(host).apply {
                text = subtitle
                setTextColor(tintedColor(textColor, if (isDark) 140 else 160))
                textSize = 11f
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            })
            row.addView(textCol)

            return row
        }

        content.addView(createOptionRow(
            R.drawable.ic_merge,
            plannerPrimary,
            "Merge into Active Goal",
            "Combine this goal's past history with another active goal"
        ) {
            showMergeGoalDialog(item.id, item.title, onRefresh)
        })

        val restoreColor = if (isDark) 0xFF38BDF8.toInt() else 0xFF0284C7.toInt()
        content.addView(createOptionRow(
            R.drawable.ic_restore,
            restoreColor,
            "Restore to Planner",
            "Re-activate this goal into your daily planner"
        ) {
            DialogFactory.showConfirmationDialog(
                context = host,
                themeCoordinator = themeCoordinator,
                title = "Restore Goal to Planner?",
                message = "Restore '${item.title}' back to your active daily planner with all of its existing progress intact?",
                positiveText = "Restore",
                negativeText = "Cancel",
                onConfirm = {
                    val restored = PlannerHistoryManager.restoreArchivedGoal(
                        context = host,
                        archivedGoalId = item.id,
                        title = item.title,
                        note = item.note,
                        targetMinutes = item.targetMinutes,
                        subjectId = item.subjectId,
                        subTopic = item.subTopic,
                        scheduledDays = item.scheduledDays,
                        createdAt = item.createdAt
                    )
                    if (restored) {
                        AppToast.show(host, "Restored '${item.title}' to active planner")
                        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            CloudSyncManager.syncDataToCloud(host)
                        }
                        onRefresh()
                    } else {
                        AppToast.show(host, "Goal is already active in planner")
                    }
                }
            )
        })

        content.addView(createOptionRow(
            R.drawable.ic_trash,
            0xFFEF4444.toInt(),
            "Delete from History",
            "Permanently erase all past records of this goal"
        ) {
            showDeletePlannerGoalMatrixDialog(item.id, item.title, onRefresh)
        })

        content.addView(TextView(host).apply {
            text = "Cancel"
            setTextColor(tintedColor(textColor, if (isDark) 180 else 160))
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
                topMargin = dp(4)
            }
            setOnClickListener { dialog.dismiss() }
        })

        dialog.setContentView(content)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((host.resources.displayMetrics.widthPixels * 0.90f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    fun showDeletePlannerGoalMatrixDialog(goalId: String, goalTitle: String, onDeleted: () -> Unit) {
        DialogFactory.showConfirmationDialog(
            context = host,
            themeCoordinator = themeCoordinator,
            title = "Delete Goal from History?",
            message = "Goal: $goalTitle\n\nWould you like to keep or delete this goal from your weekly history tracker?",
            positiveText = "Delete",
            negativeText = "Keep",
            isDestructive = true,
            onConfirm = {
                val prefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                val activeJson = prefs.getString("session_goals_json", "[]") ?: "[]"
                val activeList = loadSessionGoalsFromJson(activeJson).filterNot { it.id == goalId }
                saveSessionGoalsToJson(activeList)

                PlannerHistoryManager.deleteGoalHistory(host, goalId)

                AppToast.show(host, "Deleted '$goalTitle' from history tracker")
                onDeleted()
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    CloudSyncManager.syncDataToCloud(host)
                }
            }
        )
    }
}
