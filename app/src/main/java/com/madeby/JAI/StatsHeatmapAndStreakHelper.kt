package com.madeby.JAI

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Fullscreen heatmap panel and streak freeze dialog extracted from [StatsPanelBuilder].
 */
internal class StatsHeatmapAndStreakHelper(private val host: MainActivity) {

    private val themeCoordinator get() = host.themeCoordinator
    private val panelContainer get() = host.panelContainer
    private fun dp(v: Int): Int = host.dp(v)

    fun buildHeatmapFullscreenPanel(
        heatmapData: Map<String, Long>,
        resolveSubjectGoalFor: (subjectId: String, dateStr: String) -> Long
    ) {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(4), 0, dp(4), 0)
        }

        val headerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(4), 0, dp(4), dp(6))
            }
        }
        val headerCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerCol.addView(TextView(host).apply {
            text = host.getString(R.string.heatmap_fullscreen_title)
            setTextColor(themeCoordinator.primaryColor)
            textSize = 13f
            letterSpacing = 0.16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        headerCol.addView(TextView(host).apply {
            text = host.getString(R.string.heatmap_hint)
            setTextColor(themeCoordinator.textColor)
            alpha = 0.72f
            textSize = 12f
            setPadding(0, dp(3), 0, 0)
        })
        headerRow.addView(headerCol)
        headerRow.addView(TextView(host).apply {
            text = host.getString(R.string.btn_done)
            setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(18), dp(8), dp(18), dp(8))
            background = themeCoordinator.createButtonBackground(themeCoordinator.primaryColor)
            setOnClickListener { host.navigateToPanel(AppPanel.STATS) }
        })
        root.addView(headerRow)

        val allSubjects = SubjectTagManager.getAllSubjects(host)
        var activeHeatmapSubjectId: String? = null

        val heatmapView = HeatmapView(host).apply {
            forcedCellSize = dp(32).toFloat()
            setData(heatmapData, themeCoordinator.primaryColor, themeCoordinator.textColor, { host.resolveGoalFor(it) })
            onDayTap = { dateStr ->
                val d = try { sdf.parse(dateStr) } catch (_: Exception) { null }
                val lbl = if (d != null) SimpleDateFormat("dd MMM, yyyy", Locale.getDefault()).format(d) else dateStr
                host.showDayDialog(dateStr, lbl)
            }
        }

        val subjectScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(4), 0, dp(4), dp(6))
            }
        }
        val subjectRow = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }

        val heatmapCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground()
            setPadding(dp(14), dp(10), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val legendContainer = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }

        fun updateLegendColors(activeColor: Int) {
            legendContainer.removeAllViews()
            legendContainer.addView(TextView(host).apply {
                text = host.getString(R.string.legend_less)
                setTextColor(themeCoordinator.textColor)
                alpha = 0.6f
                textSize = 10f
            })
            val isDark = themeCoordinator.isDarkMode()
            legendContainer.addView(View(host).apply {
                layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply { setMargins(dp(5), 0, dp(5), 0) }
                background = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    if (isDark) {
                        setColor(0xFF1E2638.toInt())
                        setStroke(dp(1), 0xFF2D374D.toInt())
                    } else {
                        setColor(0xFFE2E8F0.toInt())
                        setStroke(dp(1), 0xFFCBD5E1.toInt())
                    }
                }
            })
            val r = Color.red(activeColor)
            val g = Color.green(activeColor)
            val b = Color.blue(activeColor)
            val alphas = if (isDark) intArrayOf(95, 150, 205, 255) else intArrayOf(110, 160, 210, 255)
            for (a in alphas) {
                legendContainer.addView(View(host).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(12), dp(12)).apply { setMargins(dp(4), 0, dp(4), 0) }
                    background = GradientDrawable().apply {
                        cornerRadius = dp(3).toFloat()
                        setColor(Color.argb(a, r, g, b))
                        setStroke(dp(1), Color.argb(70, r, g, b))
                    }
                })
            }
            legendContainer.addView(TextView(host).apply {
                text = host.getString(R.string.legend_more)
                setTextColor(themeCoordinator.textColor)
                alpha = 0.6f
                textSize = 10f
            })
        }

        fun refreshHeatmapFilterChips() {
            subjectRow.removeAllViews()
            val isAll = activeHeatmapSubjectId == null
            val allChip = TextView(host).apply {
                text = "All Subjects"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (isAll) ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor) else themeCoordinator.textColor)
                background = if (isAll) {
                    themeCoordinator.createButtonBackground(themeCoordinator.primaryColor)
                } else {
                    themeCoordinator.createGlassChip(host.tintedColor(themeCoordinator.textColor, 30), 12f)
                }
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, dp(6), 0)
                }
                setOnClickListener {
                    activeHeatmapSubjectId = null
                    refreshHeatmapFilterChips()
                    heatmapView.setData(heatmapData, themeCoordinator.primaryColor, themeCoordinator.textColor, { host.resolveGoalFor(it) })
                    updateLegendColors(themeCoordinator.primaryColor)
                }
            }
            subjectRow.addView(allChip)

            for (sub in allSubjects) {
                val isSel = activeHeatmapSubjectId == sub.id
                val subCol = try { Color.parseColor(sub.colorHex) } catch (_: Exception) { themeCoordinator.primaryColor }
                val chip = TextView(host).apply {
                    text = sub.name
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(if (isSel) ThemeCoordinator.getContrastColor(subCol) else themeCoordinator.textColor)
                    background = if (isSel) {
                        themeCoordinator.createButtonBackground(subCol)
                    } else {
                        themeCoordinator.createGlassChip(host.tintedColor(themeCoordinator.textColor, 30), 12f)
                    }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, dp(6), 0)
                    }
                    setOnClickListener {
                        activeHeatmapSubjectId = sub.id
                        refreshHeatmapFilterChips()
                        val filteredData = SubjectTagManager.getSubjectHeatmapData(host, sub.id)
                        heatmapView.setData(filteredData, subCol, themeCoordinator.textColor, { resolveSubjectGoalFor(sub.id, it) })
                        updateLegendColors(subCol)
                    }
                }
                subjectRow.addView(chip)
            }
        }
        refreshHeatmapFilterChips()
        subjectScroll.addView(subjectRow)
        root.addView(subjectScroll)

        val heatmapScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        heatmapScroll.addView(heatmapView)
        heatmapScroll.post { heatmapScroll.scrollTo(heatmapView.getTodayScrollX(heatmapScroll.width), 0) }

        heatmapCard.addView(heatmapScroll)
        updateLegendColors(themeCoordinator.primaryColor)
        heatmapCard.addView(legendContainer)
        root.addView(heatmapCard)

        panelContainer.addView(root)
    }

    fun showStreakFreezeDialog() {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        val isDark = themeCoordinator.isDarkMode()
        val primary = themeCoordinator.primaryColor
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val today = Date()
        val todayStr = sdf.format(today)
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yesterdayStr = sdf.format(cal.time)
        val monthKey = todayStr.substring(0, 7)

        val availableFreezes = StreakCalculator.getAvailableFreezesThisMonth(host, today)
        val frozenDates = StreakCalculator.getFrozenDates(host)
        val frozenThisMonth = StreakCalculator.getUsedFreezesForMonth(host, monthKey)

        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(28f)
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }

        val headerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
        }
        headerRow.addView(TextView(host).apply {
            text = "\u2744 STREAK FREEZE"
            textSize = 11.5f
            letterSpacing = 0.12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (isDark) 0xFF38BDF8.toInt() else 0xFF0284C7.toInt())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        content.addView(headerRow)

        content.addView(TextView(host).apply {
            text = "Streak Protection"
            textSize = 20f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
            setPadding(0, dp(2), 0, dp(4))
        })

        content.addView(TextView(host).apply {
            text = "Protect your study streak on rest or sick days."
            textSize = 13f
            setTextColor(themeCoordinator.textColor)
            alpha = 0.7f
            setPadding(0, 0, 0, dp(14))
        })

        val statusCard = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = if (isDark) {
                GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(0x1F38BDF8.toInt())
                    setStroke(dp(1), 0x3338BDF8.toInt())
                }
            } else {
                GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(0xFFF0F9FF.toInt())
                    setStroke(dp(1), 0xFFBAE6FD.toInt())
                }
            }
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(14))
            }
        }
        statusCard.addView(TextView(host).apply {
            text = "Available This Month"
            textSize = 13f
            setTextColor(themeCoordinator.textColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        statusCard.addView(TextView(host).apply {
            text = "$availableFreezes of ${StreakCalculator.MAX_FREEZES_PER_MONTH} Left"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(if (isDark) 0xFF38BDF8.toInt() else 0xFF0284C7.toInt())
        })
        content.addView(statusCard)

        if (availableFreezes > 0) {
            val yesterdayFrozen = frozenDates.contains(yesterdayStr)
            if (!yesterdayFrozen) {
                val freezeYesterdayColor = if (isDark) 0xFF0284C7.toInt() else 0xFF0369A1.toInt()
                val freezeYesterdayBtn = TextView(host).apply {
                    text = "\u2744 Protect Yesterday ($yesterdayStr)"
                    textSize = 13f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(ThemeCoordinator.getContrastColor(freezeYesterdayColor))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(freezeYesterdayColor)
                    }
                    gravity = Gravity.CENTER
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, 0, dp(8))
                    }
                    setOnClickListener {
                        it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        StreakCalculator.applyStreakFreeze(host, yesterdayStr)
                        host.statsEngine.recalculateStreak()
                        AppToast.show(host, "\u2744 Yesterday protected! Streak preserved.")
                        dialog.dismiss()
                        host.navigateToPanel(AppPanel.STATS)
                    }
                }
                content.addView(freezeYesterdayBtn)
            }

            val todayFrozen = frozenDates.contains(todayStr)
            if (!todayFrozen) {
                val todayBg = if (isDark) 0x2238BDF8.toInt() else 0xFFE0F2FE.toInt()
                val todayStroke = if (isDark) 0x6638BDF8.toInt() else 0xFF0284C7.toInt()
                val todayTextColor = if (isDark) 0xFF38BDF8.toInt() else 0xFF0284C7.toInt()
                val freezeTodayBtn = TextView(host).apply {
                    text = "\u2744 Freeze Today as Rest Day"
                    textSize = 13f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(todayTextColor)
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(todayBg)
                        setStroke(dp(1), todayStroke)
                    }
                    gravity = Gravity.CENTER
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, 0, dp(12))
                    }
                    setOnClickListener {
                        it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        StreakCalculator.applyStreakFreeze(host, todayStr)
                        host.statsEngine.recalculateStreak()
                        AppToast.show(host, "\u2744 Today set as rest day! Streak preserved.")
                        dialog.dismiss()
                        host.navigateToPanel(AppPanel.STATS)
                    }
                }
                content.addView(freezeTodayBtn)
            }
        }

        if (frozenThisMonth.isNotEmpty()) {
            content.addView(TextView(host).apply {
                text = "PROTECTED DATES"
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (isDark) 0x88FFFFFF.toInt() else 0xFF64748B.toInt())
                setPadding(0, dp(4), 0, dp(6))
            })
            val chipsRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, dp(14))
            }
            for (fDate in frozenThisMonth) {
                chipsRow.addView(TextView(host).apply {
                    text = fDate
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setTextColor(if (isDark) 0xFF38BDF8.toInt() else 0xFF0284C7.toInt())
                    background = if (isDark) {
                        themeCoordinator.createGlassChip(0x2238BDF8.toInt(), 12f)
                    } else {
                        GradientDrawable().apply {
                            cornerRadius = dp(12).toFloat()
                            setColor(0xFFF0F9FF.toInt())
                            setStroke(dp(1), 0xFFBAE6FD.toInt())
                        }
                    }
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, dp(6), 0)
                    }
                })
            }
            content.addView(chipsRow)
        }

        val closeBtn = TextView(host).apply {
            text = "Done"
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(ThemeCoordinator.getContrastColor(primary))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(primary)
            }
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
            setOnClickListener { dialog.dismiss() }
        }
        content.addView(closeBtn)

        dialog.setContentView(content)
        dialog.window?.let { win ->
            win.setLayout(
                (host.resources.displayMetrics.widthPixels * 0.90f).toInt(),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            win.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        }
        dialog.show()
    }
}
