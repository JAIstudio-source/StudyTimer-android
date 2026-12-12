package com.madeby.JAI

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Student profile and head-to-head comparison dialogs extracted from [LeaderboardPanelBuilder].
 */
internal class LeaderboardDialogsHelper(
    private val host: MainActivity,
    private val createAvatarView: (entry: LeaderboardEntry?, sizePx: Int, accentColor: Int) -> View,
    private val formatStatusLabel: (entry: LeaderboardEntry) -> String
) {
    private val density get() = host.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density).toInt()

    fun showStudentProfileDialog(
        entry: LeaderboardEntry,
        currentEntries: List<LeaderboardEntry>,
        selectedPeriod: LeaderboardPeriod
    ) {
        val dialog = android.app.Dialog(host)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        val isCurrent = LeaderboardManager.isCurrentUser(entry, host)
        val dialogRoot = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = host.themeCoordinator.createDialogBackground(26f)
            setPadding(dp(22), dp(22), dp(22), dp(20))
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val avatarBox = FrameLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(72)).apply {
                setMargins(0, 0, 0, dp(12))
            }
        }
        val avatarView = createAvatarView(entry, dp(72), host.themeCoordinator.primaryColor)
        avatarBox.addView(avatarView)
        dialogRoot.addView(avatarBox)

        dialogRoot.addView(TextView(host).apply {
            text = if (isCurrent) "${entry.userName} (You)" else entry.userName
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(4))
        })

        val targetExam = if (isCurrent) {
            ProfileManager.getProfile(host).targetExam.ifBlank { "Self-Study" }
        } else {
            entry.examTarget.ifBlank { "Self-Study" }
        }

        val trackPill = TextView(host).apply {
            text = targetExam
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.primaryColor)
            background = host.themeCoordinator.createGlassChip(
                host.tintedColor(host.themeCoordinator.primaryColor, 35),
                12f
            )
            setPadding(dp(12), dp(4), dp(12), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        dialogRoot.addView(trackPill)

        val bioText = if (isCurrent) {
            ProfileManager.getProfile(host).bio
        } else {
            entry.bio
        }
        val mottoView = TextView(host).apply {
            text = if (bioText.isNotBlank()) "\"$bioText\"" else ""
            textSize = 12.5f
            alpha = 0.8f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
            visibility = if (bioText.isNotBlank()) View.VISIBLE else View.GONE
        }
        dialogRoot.addView(mottoView)

        if (!isCurrent && entry.userId.isNotBlank()) {
            CoroutineScope(Dispatchers.IO).launch {
                val pubProfile = LeaderboardManager.fetchUserProfile(host, entry.userId)
                if (pubProfile != null) {
                    withContext(Dispatchers.Main) {
                        if (pubProfile.targetExam.isNotBlank()) {
                            trackPill.text = pubProfile.targetExam
                        }
                        if (pubProfile.bio.isNotBlank()) {
                            mottoView.text = "\"${pubProfile.bio}\""
                            mottoView.visibility = View.VISIBLE
                        }
                    }
                }
            }
        }

        val statsCard = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 4f
            background = host.themeCoordinator.createGlassChip(
                host.tintedColor(host.themeCoordinator.textColor, 20),
                14f
            )
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(16))
            }
        }

        val colRank = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        colRank.addView(TextView(host).apply {
            text = "RANK"
            textSize = 10f
            alpha = 0.6f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        colRank.addView(TextView(host).apply {
            text = "#${entry.rank}"
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.primaryColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        statsCard.addView(colRank)

        val colTime = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        colTime.addView(TextView(host).apply {
            text = "STUDY TIME"
            textSize = 10f
            alpha = 0.6f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        colTime.addView(TextView(host).apply {
            text = LeaderboardManager.formatDuration(entry.totalSeconds)
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        statsCard.addView(colTime)

        var effectiveStreak = if (isCurrent) {
            host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE).safeInt("current_streak", 0)
        } else {
            entry.streakDays
        }

        val colStreak = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        colStreak.addView(TextView(host).apply {
            text = "STREAK"
            textSize = 10f
            alpha = 0.6f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        val streakRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val streakFlameIcon = ImageView(host).apply {
            setImageResource(R.drawable.ic_flame)
            setColorFilter(Color.parseColor("#F59E0B"))
            layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply {
                marginEnd = dp(3)
            }
            visibility = if (effectiveStreak > 0) View.VISIBLE else View.GONE
        }
        streakRow.addView(streakFlameIcon)
        val streakValText = TextView(host).apply {
            text = if (effectiveStreak > 0) "${effectiveStreak}d" else "--"
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (effectiveStreak > 0) Color.parseColor("#F59E0B") else host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            isSingleLine = true
            maxLines = 1
        }
        streakRow.addView(streakValText)
        colStreak.addView(streakRow)
        statsCard.addView(colStreak)

        val colStatus = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        colStatus.addView(TextView(host).apply {
            text = "STATUS"
            textSize = 10f
            alpha = 0.6f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        colStatus.addView(TextView(host).apply {
            text = formatStatusLabel(entry)
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (entry.isStudying) Color.parseColor("#10B981") else host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            isSingleLine = true
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        statsCard.addView(colStatus)
        dialogRoot.addView(statsCard)

        if (!isCurrent && entry.userId.isNotBlank()) {
            CoroutineScope(Dispatchers.IO).launch {
                val pubProfile = LeaderboardManager.fetchUserProfile(host, entry.userId)
                if (pubProfile != null && pubProfile.streakDays > 0) {
                    withContext(Dispatchers.Main) {
                        effectiveStreak = pubProfile.streakDays
                        streakFlameIcon.visibility = if (effectiveStreak > 0) View.VISIBLE else View.GONE
                        streakValText.text = if (effectiveStreak > 0) "${effectiveStreak}d" else "--"
                        streakValText.setTextColor(
                            if (effectiveStreak > 0) Color.parseColor("#F59E0B") else host.themeCoordinator.textColor
                        )
                    }
                }
            }
        }

        if (!isCurrent) {
            val compareBtn = Button(host).apply {
                text = "Compare Head-to-Head"
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = host.themeCoordinator.createButtonBackground(host.themeCoordinator.primaryColor)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)).apply {
                    setMargins(0, 0, 0, dp(12))
                }
                setOnClickListener {
                    dialog.dismiss()
                    showComparisonDialog(entry, currentEntries, selectedPeriod)
                }
            }
            dialogRoot.addView(compareBtn)
        }

        val closeBtn = Button(host).apply {
            text = "Close"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = host.themeCoordinator.createButtonBackground(
                if (isCurrent) host.themeCoordinator.primaryColor else Color.parseColor("#334155")
            )
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42))
            setOnClickListener { dialog.dismiss() }
        }
        dialogRoot.addView(closeBtn)

        if (!isCurrent && entry.userId.isNotBlank()) {
            dialogRoot.addView(TextView(host).apply {
                text = "Report User"
                textSize = 12f
                alpha = 0.65f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#EF4444"))
                setPadding(dp(8), dp(10), dp(8), dp(2))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    val (eligible, msg) = UserReportHelper.checkReportEligibility(host, entry.userId)
                    if (!eligible) {
                        AppToast.show(host, msg ?: "Cannot report right now")
                        return@setOnClickListener
                    }
                    dialog.dismiss()
                    showReportReasonDialog(entry)
                }
            })
        }

        dialog.setContentView(dialogRoot)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setLayout(
                (host.resources.displayMetrics.widthPixels * 0.88f).toInt(),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        dialog.show()
    }

    private fun showReportReasonDialog(entry: LeaderboardEntry) {
        val reasons = listOf("Inappropriate Name", "Inappropriate Photo", "Cheating / Fake Hours", "Spam")
        val dialog = android.app.Dialog(host)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = host.themeCoordinator.createDialogBackground(26f)
            setPadding(dp(20), dp(20), dp(20), dp(18))
        }

        root.addView(TextView(host).apply {
            text = "Report ${entry.userName}"
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            setPadding(0, 0, 0, dp(4))
        })

        root.addView(TextView(host).apply {
            text = "Select a reason for reporting this profile."
            textSize = 12.5f
            alpha = 0.65f
            setTextColor(host.themeCoordinator.textColor)
            setPadding(0, 0, 0, dp(14))
        })

        var selectedReason: String? = null
        val reasonViews = mutableListOf<Pair<String, TextView>>()
        lateinit var reportBtn: Button

        fun refreshSelectionUI() {
            val hasSelection = selectedReason != null
            reportBtn.isEnabled = hasSelection
            reportBtn.alpha = if (hasSelection) 1f else 0.45f
            for ((r, tv) in reasonViews) {
                val isSelected = (r == selectedReason)
                tv.typeface = Typeface.create("sans-serif-medium", if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                tv.setTextColor(if (isSelected) Color.parseColor("#EF4444") else host.themeCoordinator.textColor)
                tv.background = if (isSelected) {
                    android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(0x22EF4444)
                        setStroke((1.5f * host.resources.displayMetrics.density).toInt(), Color.parseColor("#EF4444"))
                    }
                } else {
                    host.themeCoordinator.createGlassChip(
                        host.tintedColor(host.themeCoordinator.textColor, 22),
                        12f
                    )
                }
            }
        }

        for (reason in reasons) {
            val reasonView = TextView(host).apply {
                text = reason
                textSize = 14f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(host.themeCoordinator.textColor)
                background = host.themeCoordinator.createGlassChip(
                    host.tintedColor(host.themeCoordinator.textColor, 22),
                    12f
                )
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(8))
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedReason = reason
                    refreshSelectionUI()
                }
            }
            reasonViews.add(reason to reasonView)
            root.addView(reasonView)
        }

        val btnRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(8), 0, 0)
            }
        }

        btnRow.addView(Button(host).apply {
            text = "Cancel"
            setTextColor(host.themeCoordinator.textColor)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = host.themeCoordinator.createGlassChip(
                host.tintedColor(host.themeCoordinator.textColor, 28),
                12f
            )
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                marginEnd = dp(8)
            }
            setOnClickListener { dialog.dismiss() }
        })

        reportBtn = Button(host).apply {
            text = "Report"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = host.themeCoordinator.createButtonBackground(Color.parseColor("#EF4444"))
            isEnabled = false
            alpha = 0.45f
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f)
            setOnClickListener {
                val chosen = selectedReason ?: return@setOnClickListener
                dialog.dismiss()
                CoroutineScope(Dispatchers.IO).launch {
                    val result = UserReportHelper.submitReport(
                        context = host,
                        reportedUserId = entry.userId,
                        reportedName = entry.userName,
                        contextLabel = "leaderboard",
                        reason = chosen
                    )
                    withContext(Dispatchers.Main) {
                        AppToast.show(host, result.message)
                    }
                }
            }
        }
        btnRow.addView(reportBtn)
        root.addView(btnRow)

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setLayout(
                (host.resources.displayMetrics.widthPixels * 0.88f).toInt(),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        dialog.show()
    }

    fun showComparisonDialog(
        entry: LeaderboardEntry,
        currentEntries: List<LeaderboardEntry>,
        selectedPeriod: LeaderboardPeriod
    ) {
        val dialog = android.app.Dialog(host)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        val isParticipating = LeaderboardManager.isParticipating(host)
        val myEntry = if (isParticipating) {
            currentEntries.find { LeaderboardManager.isCurrentUser(it, host) }
        } else {
            null
        }
        val periodRealSecs = LeaderboardManager.getRealTimerFocusSecondsForPeriod(host, selectedPeriod).toInt()
        val myTime: Int = myEntry?.totalSeconds ?: periodRealSecs
        val myRankText: String = when {
            !isParticipating -> "Unranked"
            myEntry != null && myEntry.rank > 0 -> "#${myEntry.rank}"
            else -> "--"
        }

        val targetTime: Int = entry.totalSeconds
        val targetRankText: String = if (entry.rank > 0) "#${entry.rank}" else "--"

        val diffSeconds: Int = myTime - targetTime
        val diffFormatted = LeaderboardManager.formatDuration(kotlin.math.abs(diffSeconds))
        val isAhead = diffSeconds >= 0

        val periodTag = when (selectedPeriod) {
            LeaderboardPeriod.DAILY -> "TODAY"
            LeaderboardPeriod.WEEKLY -> "THIS WEEK"
            LeaderboardPeriod.MONTHLY -> "THIS MONTH"
        }

        val periodTitle = when (selectedPeriod) {
            LeaderboardPeriod.DAILY -> "Today's Head-to-Head"
            LeaderboardPeriod.WEEKLY -> "Weekly Head-to-Head"
            LeaderboardPeriod.MONTHLY -> "Monthly Head-to-Head"
        }

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = host.themeCoordinator.createDialogBackground(24f)
            setPadding(dp(18), dp(20), dp(18), dp(18))
            gravity = Gravity.CENTER_HORIZONTAL
        }

        root.addView(TextView(host).apply {
            text = periodTag
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(host.themeCoordinator.primaryColor)
            background = host.themeCoordinator.createGlassChip(
                host.tintedColor(host.themeCoordinator.primaryColor, 35),
                10f
            )
            setPadding(dp(12), dp(4), dp(12), dp(4))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(6))
            }
        })

        root.addView(TextView(host).apply {
            text = periodTitle
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(16))
        })

        val cardsRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(16))
            }
        }

        val youCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = host.themeCoordinator.createGlassChip(
                host.tintedColor(host.themeCoordinator.primaryColor, 30),
                16f
            )
            setPadding(dp(12), dp(16), dp(12), dp(16))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        youCard.addView(createAvatarView(myEntry, dp(48), host.themeCoordinator.primaryColor))
        youCard.addView(TextView(host).apply {
            text = "You"
            textSize = 14f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.primaryColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(2))
        })
        youCard.addView(TextView(host).apply {
            text = myRankText
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
        })
        youCard.addView(TextView(host).apply {
            text = LeaderboardManager.formatDuration(myTime)
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            alpha = 0.95f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })
        cardsRow.addView(youCard)

        cardsRow.addView(TextView(host).apply {
            text = "VS"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(host.themeCoordinator.primaryColor)
            }
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                setMargins(dp(6), 0, dp(6), 0)
            }
        })

        val targetCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = host.themeCoordinator.createGlassChip(
                host.tintedColor(host.themeCoordinator.textColor, 18),
                16f
            )
            setPadding(dp(12), dp(16), dp(12), dp(16))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        targetCard.addView(createAvatarView(entry, dp(48), Color.parseColor("#F59E0B")))
        targetCard.addView(TextView(host).apply {
            text = entry.userName
            textSize = 14f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(2))
        })
        targetCard.addView(TextView(host).apply {
            text = targetRankText
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.parseColor("#F59E0B"))
            gravity = Gravity.CENTER
        })
        targetCard.addView(TextView(host).apply {
            text = LeaderboardManager.formatDuration(targetTime)
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            alpha = 0.95f
            setTextColor(host.themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })
        cardsRow.addView(targetCard)
        root.addView(cardsRow)

        val diffChipText = when {
            diffSeconds == 0 -> "You and ${entry.userName} are tied"
            isAhead -> "You are +$diffFormatted ahead"
            else -> "You are -$diffFormatted behind"
        }

        root.addView(TextView(host).apply {
            text = diffChipText
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(
                when {
                    diffSeconds == 0 -> host.themeCoordinator.primaryColor
                    isAhead -> Color.parseColor("#10B981")
                    else -> Color.parseColor("#EF4444")
                }
            )
            background = host.themeCoordinator.createGlassChip(
                when {
                    diffSeconds == 0 -> host.tintedColor(host.themeCoordinator.primaryColor, 30)
                    isAhead -> Color.argb(35, 16, 185, 129)
                    else -> Color.argb(35, 239, 68, 68)
                },
                14f
            )
            setPadding(dp(14), dp(12), dp(14), dp(12))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(16))
            }
        })

        root.addView(Button(host).apply {
            text = "Close"
            setTextColor(Color.WHITE)
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = host.themeCoordinator.createButtonBackground(host.themeCoordinator.primaryColor)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(42))
            setOnClickListener { dialog.dismiss() }
        })

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            setLayout(
                (host.resources.displayMetrics.widthPixels * 0.88f).toInt(),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.scaleX = 0.85f
        root.scaleY = 0.85f
        root.alpha = 0f
        dialog.show()
        root.animate()
            .scaleX(1.0f)
            .scaleY(1.0f)
            .alpha(1.0f)
            .setDuration(220)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.4f))
            .start()
    }
}
