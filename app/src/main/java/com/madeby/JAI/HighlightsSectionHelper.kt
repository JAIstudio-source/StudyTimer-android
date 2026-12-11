package com.madeby.JAI

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Self-contained Highlights & All-Time Study section for Insights -> Timeline & History.
 */
object HighlightsSectionHelper {

    fun build(host: MainActivity, content: LinearLayout, snap: StatsSnapshot) {
        if (!snap.hasAnySessions) return

        val themeCoordinator = host.themeCoordinator
        val sharedPrefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        fun dp(v: Int): Int = host.dp(v)

        val sectionContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(4), 0, dp(16))
            }
        }

        val highlightsHeaderRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        highlightsHeaderRow.addView(TextView(host).apply {
            text = "HIGHLIGHTS"
            setTextColor(themeCoordinator.primaryColor)
            textSize = 11f
            letterSpacing = 0.18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        highlightsHeaderRow.addView(TextView(host).apply {
            text = "Customize"
            setTextColor(themeCoordinator.primaryColor)
            alpha = 0.85f
            textSize = 11.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            ThemeCoordinator.setTrailingIcon(
                this,
                R.drawable.ic_chevron_right,
                themeCoordinator.primaryColor,
                sizeDp = 13,
                padDp = 2
            )
            setPadding(dp(8), dp(4), dp(4), dp(4))
            setOnClickListener {
                host.showCustomizeHighlightsDialog()
            }
        })
        sectionContainer.addView(highlightsHeaderRow)

        val highlightItems = ArrayList<View>()

        fun createGridMetricCard(
            iconRes: Int,
            color: Int,
            tag: String,
            value: String,
            subtext: String,
            badgeText: String? = null,
            badgeColor: Int = 0xFFF59E0B.toInt(),
            onTap: (() -> Unit)? = null
        ): LinearLayout {
            return LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createCardBackground(18f)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                if (onTap != null) {
                    setOnClickListener { onTap() }
                }

                val topRow = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val iconBox = FrameLayout(host).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setColor(host.tintedColor(color, 35))
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
                }
                iconBox.addView(ImageView(host).apply {
                    setImageResource(iconRes)
                    setColorFilter(color)
                    layoutParams = FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER)
                })
                topRow.addView(iconBox)

                topRow.addView(TextView(host).apply {
                    text = tag
                    setTextColor(color)
                    textSize = 10f
                    letterSpacing = 0.12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setPadding(dp(8), 0, 0, 0)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })

                if (!badgeText.isNullOrBlank()) {
                    topRow.addView(TextView(host).apply {
                        text = badgeText
                        setTextColor(badgeColor)
                        textSize = 9.5f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        background = themeCoordinator.createGlassChip(host.tintedColor(badgeColor, 40), 6f)
                        setPadding(dp(6), dp(2), dp(6), dp(2))
                    })
                }

                addView(topRow)

                addView(TextView(host).apply {
                    text = value
                    setTextColor(themeCoordinator.textColor)
                    textSize = 14.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setPadding(0, dp(8), 0, 0)
                })

                if (subtext.isNotBlank()) {
                    addView(TextView(host).apply {
                        text = subtext
                        setTextColor(themeCoordinator.textColor)
                        alpha = 0.5f
                        textSize = 11f
                        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                        setPadding(0, dp(2), 0, 0)
                    })
                }
            }
        }

        val allAvailableKeys = listOf(
            "WEEKLY_TREND",
            "ACTIVE_DAYS",
            "BEST_DAY",
            "RECORD_WEEK",
            "GOAL_SUCCESS",
            "AVG_SESSION"
        )
        val pinnedPrefsJson = sharedPrefs.getString("pinned_highlights_order", null)
        val pinnedKeys = if (!pinnedPrefsJson.isNullOrBlank()) {
            try {
                val arr = org.json.JSONArray(pinnedPrefsJson)
                val list = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val k = arr.getString(i)
                    if (allAvailableKeys.contains(k) && !list.contains(k)) list.add(k)
                }
                if (list.size >= 2) list else listOf("WEEKLY_TREND", "ACTIVE_DAYS", "BEST_DAY", "RECORD_WEEK")
            } catch (_: Exception) {
                listOf("WEEKLY_TREND", "ACTIVE_DAYS", "BEST_DAY", "RECORD_WEEK")
            }
        } else {
            listOf("WEEKLY_TREND", "ACTIVE_DAYS", "BEST_DAY", "RECORD_WEEK")
        }

        val longestStreak = snap.longestStreak
        val activeDays = snap.activeDays
        val bestWeekSecs = snap.bestWeekSecs
        val bestWeekLabel = snap.bestWeekLabel
        val thisWeek = snap.thisWeek
        val prevWeek = snap.prevWeek
        val goalHits = snap.goalHits

        for (k in pinnedKeys) {
            when (k) {
                "WEEKLY_TREND" -> {
                    val trendDiff = if (prevWeek > 0L) {
                        ((thisWeek - prevWeek).toFloat() / prevWeek.toFloat() * 100f).toInt()
                    } else if (thisWeek > 0L) {
                        100
                    } else {
                        0
                    }
                    val trendVal = when {
                        trendDiff > 0 -> "+${trendDiff}% vs last week"
                        trendDiff < 0 -> "${trendDiff}% vs last week"
                        else -> "Same as last week"
                    }
                    val isRecord = thisWeek > 0L && thisWeek >= bestWeekSecs && bestWeekSecs > 0L
                    val badge = if (isRecord) "Personal Best" else null
                    highlightItems.add(
                        createGridMetricCard(
                            R.drawable.ic_trending,
                            themeCoordinator.primaryColor,
                            "WEEKLY TREND",
                            trendVal,
                            "${thisWeek / 3600}h ${(thisWeek % 3600) / 60}m studied",
                            badgeText = badge,
                            badgeColor = 0xFFF59E0B.toInt(),
                            onTap = { host.showWeeklyTrendDetailDialog(thisWeek, prevWeek, snap) }
                        )
                    )
                }
                "ACTIVE_DAYS" -> {
                    val streakVal = snap.streak
                    val streakMilestone = when {
                        streakVal >= 100 -> "100d Club"
                        streakVal >= 30 -> "30d Streak"
                        streakVal >= 14 -> "14d Streak"
                        streakVal >= 7 -> "7d Streak"
                        streakVal >= 3 -> "3d Streak"
                        else -> null
                    }
                    highlightItems.add(
                        createGridMetricCard(
                            R.drawable.ic_book,
                            themeCoordinator.secondaryColor,
                            "ACTIVE DAYS",
                            "$activeDays day${if (activeDays == 1) "" else "s"}",
                            "Days with study sessions",
                            badgeText = streakMilestone,
                            badgeColor = 0xFF10B981.toInt(),
                            onTap = { host.showActiveDaysDetailDialog(activeDays, longestStreak, streakVal, snap) }
                        )
                    )
                }
                "BEST_DAY" -> {
                    val bestDayVal = if (snap.bestDaySecs > 0L) snap.bestDayLabel else "No best day yet"
                    val bestDaySub = if (snap.bestDaySecs > 0L) {
                        "${snap.bestDaySecs / 3600}h ${(snap.bestDaySecs % 3600) / 60}m studied"
                    } else {
                        "Keep studying"
                    }
                    val powerDay = if (snap.bestDaySecs >= 3600L * 3) "Power Day" else null
                    highlightItems.add(
                        createGridMetricCard(
                            R.drawable.ic_trending,
                            themeCoordinator.primaryColor,
                            "BEST DAY",
                            bestDayVal,
                            bestDaySub,
                            badgeText = powerDay,
                            badgeColor = 0xFF3B82F6.toInt(),
                            onTap = { host.showBestDayDetailDialog(snap.bestDayLabel, snap.bestDaySecs, snap) }
                        )
                    )
                }
                "RECORD_WEEK" -> {
                    val recordVal = if (bestWeekSecs > 0L) "Week of $bestWeekLabel" else "No best week yet"
                    val recordSub = if (bestWeekSecs > 0L) {
                        "${bestWeekSecs / 3600}h ${(bestWeekSecs % 3600) / 60}m"
                    } else {
                        "Keep studying"
                    }
                    val isNewBest = thisWeek > 0L && thisWeek == bestWeekSecs
                    val badge = if (isNewBest) "New Record!" else null
                    highlightItems.add(
                        createGridMetricCard(
                            R.drawable.ic_medal,
                            themeCoordinator.secondaryColor,
                            "BEST WEEK",
                            recordVal,
                            recordSub,
                            badgeText = badge,
                            badgeColor = 0xFFF59E0B.toInt(),
                            onTap = { host.showRecordWeekDetailDialog(bestWeekLabel, bestWeekSecs, longestStreak, snap) }
                        )
                    )
                }
                "GOAL_SUCCESS" -> {
                    val rateText = if (goalHits > 0) "$goalHits days hit" else "No goals hit"
                    highlightItems.add(
                        createGridMetricCard(
                            R.drawable.ic_check_circle,
                            themeCoordinator.primaryColor,
                            "GOAL SUCCESS",
                            rateText,
                            "Daily target reached",
                            badgeText = if (goalHits >= 10) "High Focus" else null,
                            badgeColor = 0xFF10B981.toInt(),
                            onTap = { host.showGoalSuccessDetailDialog(snap) }
                        )
                    )
                }
                "AVG_SESSION" -> {
                    var totalSessionCount = 0
                    var totalDuration = 0L
                    val entries = TimelineLogger.load(host)
                    val dateSdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    val allDates = entries
                        .mapNotNull { if (it.timestamp > 0L) dateSdf.format(Date(it.timestamp)) else null }
                        .distinct()
                    for (dStr in allDates) {
                        val (sessions, _) = host.dayBlocks(dStr)
                        for (s in sessions) {
                            if (s.secs >= 60L) {
                                totalSessionCount++
                                totalDuration += s.secs
                            }
                        }
                    }
                    val avgMins = if (totalSessionCount > 0) ((totalDuration / totalSessionCount) / 60).toInt() else 0
                    val avgVal = if (avgMins > 0) "${avgMins}m average" else "No sessions"
                    highlightItems.add(
                        createGridMetricCard(
                            R.drawable.ic_clock,
                            themeCoordinator.secondaryColor,
                            "AVG SESSION",
                            avgVal,
                            if (totalSessionCount > 0) "$totalSessionCount total sessions" else "Start a session",
                            badgeText = if (avgMins >= 45) "Deep Work" else null,
                            badgeColor = 0xFFA78BFA.toInt(),
                            onTap = { host.showAvgSessionDetailDialog(snap) }
                        )
                    )
                }
            }
        }

        val highlightsGrid = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        for (i in 0 until highlightItems.size step 2) {
            val gridRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(8))
                }
            }
            gridRow.addView(highlightItems[i])
            if (i + 1 < highlightItems.size) {
                val spacer = View(host).apply { layoutParams = LinearLayout.LayoutParams(dp(8), dp(1)) }
                gridRow.addView(spacer)
                gridRow.addView(highlightItems[i + 1])
            } else {
                val emptySpacer = View(host).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 0, 1f).apply { setMargins(dp(8), 0, 0, 0) }
                }
                gridRow.addView(emptySpacer)
            }
            highlightsGrid.addView(gridRow)
        }
        sectionContainer.addView(highlightsGrid)

        val totalLifeFocus = snap.totalLifeFocus
        val totalLifeBreak = snap.totalLifeBreak

        val lifetimeCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(4), 0, dp(8))
            }
        }

        val lifetimeTopRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, 0, 0, dp(4))
        }

        val focusCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        focusCol.addView(TextView(host).apply {
            text = host.getString(R.string.lifetime_focus)
            setTextColor(themeCoordinator.primaryColor)
            alpha = 0.75f
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        focusCol.addView(TextView(host).apply {
            text = host.getString(R.string.duration_h_m, totalLifeFocus / 3600, (totalLifeFocus % 3600) / 60)
            setTextColor(themeCoordinator.primaryColor)
            textSize = 24f
            fontFeatureSettings = "tnum"
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, dp(2), 0, 0)
        })
        lifetimeTopRow.addView(focusCol)

        val breakCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        breakCol.addView(TextView(host).apply {
            text = host.getString(R.string.lifetime_breaks)
            setTextColor(themeCoordinator.secondaryColor)
            alpha = 0.75f
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        breakCol.addView(TextView(host).apply {
            text = host.getString(R.string.duration_h_m, totalLifeBreak / 3600, (totalLifeBreak % 3600) / 60)
            setTextColor(themeCoordinator.secondaryColor)
            textSize = 24f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, dp(2), 0, 0)
        })
        lifetimeTopRow.addView(breakCol)

        lifetimeCard.addView(lifetimeTopRow)
        sectionContainer.addView(lifetimeCard)
        content.addView(sectionContainer)
    }
}
