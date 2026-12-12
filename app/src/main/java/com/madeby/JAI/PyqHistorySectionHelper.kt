package com.madeby.JAI

import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Self-contained PYQ Practice History & Analytics section.
 * Currently embedded inside Insights -> Timeline & History, and structured so it can
 * be moved to its own dedicated Insights subtab in one line later.
 */
object PyqHistorySectionHelper {

    private const val PREVIEW_LIMIT = 5
    private const val OVERVIEW_PREVIEW_LIMIT = 2

    fun build(host: MainActivity, container: ViewGroup) {
        val wrapper = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = host.dp(14)
            }
        }
        renderInto(host, wrapper)
        container.addView(wrapper)
    }

    /**
     * Compact PYQ summary & recent history card for the bottom of Insights -> Overview.
     */
    fun buildOverviewSection(host: MainActivity, container: ViewGroup) {
        val wrapper = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = host.dp(4)
                bottomMargin = host.dp(12)
            }
        }
        renderOverviewInto(host, wrapper)
        container.addView(wrapper)
    }

    fun showAllSessionsDialog(host: MainActivity) {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val theme = host.themeCoordinator
        val isDark = theme.isDarkMode()
        val primary = theme.primaryColor
        val textColor = theme.textColor
        val subColor = if (isDark) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val sheetBg = if (isDark) 0xFF0F111A.toInt() else 0xFFFFFFFF.toInt()

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = host.dp(24).toFloat()
                setColor(sheetBg)
                setStroke(host.dp(1), if (isDark) 0x33FFFFFF.toInt() else 0x40CBD5E1.toInt())
            }
            setPadding(host.dp(18), host.dp(18), host.dp(18), host.dp(18))
        }

        val headerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, host.dp(12))
        }
        headerRow.addView(TextView(host).apply {
            text = "All PYQ Practice Sessions"
            textSize = 17f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(textColor)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        headerRow.addView(TextView(host).apply {
            text = "✕"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(subColor)
            setPadding(host.dp(10), host.dp(4), host.dp(4), host.dp(4))
            setOnClickListener { dialog.dismiss() }
        })
        root.addView(headerRow)

        val scroll = ScrollView(host).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (host.resources.displayMetrics.heightPixels * 0.56f).toInt()
            )
        }
        val listHolder = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listHolder)
        root.addView(scroll)

        root.addView(TextView(host).apply {
            text = "+ Practice Chapter"
            textSize = 13.5f
            typeface = theme.getAppTypeface(isBold = true)
            gravity = Gravity.CENTER
            setTextColor(ThemeCoordinator.getContrastColor(primary))
            background = GradientDrawable().apply {
                cornerRadius = host.dp(14).toFloat()
                setColor(primary)
            }
            setPadding(host.dp(14), host.dp(12), host.dp(14), host.dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = host.dp(12)
            }
            isClickable = true
            isFocusable = true
            PyqUiPolish.attachPressScale(this)
            setOnClickListener {
                dialog.dismiss()
                PyqPracticeBrowserHelper.show(host)
            }
        })

        fun reloadAll() {
            listHolder.removeAllViews()
            renderInto(host, listHolder, maxItems = Int.MAX_VALUE, showTitleHeader = false)
            FontStyleManager.applyRecursively(root)
        }
        reloadAll()

        dialog.setContentView(root)
        dialog.window?.let { win ->
            win.setBackgroundDrawableResource(android.R.color.transparent)
            val width = (host.resources.displayMetrics.widthPixels * 0.92f).toInt()
            win.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    private fun renderInto(
        host: MainActivity,
        wrapper: LinearLayout,
        maxItems: Int = PREVIEW_LIMIT,
        showTitleHeader: Boolean = true
    ) {
        wrapper.removeAllViews()
        val theme = host.themeCoordinator
        val isDark = theme.isDarkMode()
        val primary = theme.primaryColor
        val textColor = theme.textColor
        val subColor = if (isDark) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val cardBg = if (isDark) 0xFF151823.toInt() else 0xFFFFFFFF.toInt()
        val innerBg = if (isDark) 0xFF1D2130.toInt() else 0xFFF8FAFC.toInt()
        val strokeColor = if (isDark) 0xFF262A38.toInt() else 0xFFE2E8F0.toInt()

        fun dp(v: Int): Int = host.dp(v)

        val sessions = PyqSessionStore.loadSessions(host)
        val overview = PyqSessionStore.computeOverviewStats(sessions)

        val card = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(cardBg)
                setStroke(dp(1), strokeColor)
            }
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        if (showTitleHeader) {
            val topRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(10))
            }
            topRow.addView(TextView(host).apply {
                text = "PYQ PRACTICE SESSIONS"
                textSize = 11.5f
                letterSpacing = 0.12f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(primary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            topRow.addView(TextView(host).apply {
                text = "Practice →"
                textSize = 12f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(primary)
                setPadding(dp(8), 0, if (sessions.size > PREVIEW_LIMIT) dp(10) else 0, 0)
                setOnClickListener { PyqPracticeBrowserHelper.show(host) }
            })
            if (sessions.size > PREVIEW_LIMIT) {
                topRow.addView(TextView(host).apply {
                    text = "View All (${sessions.size})"
                    textSize = 12f
                    typeface = theme.getAppTypeface(isBold = true)
                    setTextColor(primary)
                    setOnClickListener { showAllSessionsDialog(host) }
                })
            }
            card.addView(topRow)
        }

        if (sessions.isEmpty()) {
            card.addView(TextView(host).apply {
                text = "No PYQ practice sessions yet"
                textSize = 14.5f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(textColor)
            })
            card.addView(TextView(host).apply {
                text = "Switch Timer Mode to Question Practice to time each question and review your pace here."
                textSize = 12.5f
                setTextColor(subColor)
                setPadding(0, dp(4), 0, 0)
            })
            wrapper.addView(card)
            FontStyleManager.applyRecursively(wrapper)
            return
        }

        // Aggregate summary strip
        val statsRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        fun makeStatPill(label: String, value: String): LinearLayout {
            return LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(innerBg)
                    setStroke(dp(1), strokeColor)
                }
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
                addView(TextView(host).apply {
                    text = label
                    textSize = 10.5f
                    setTextColor(subColor)
                })
                addView(TextView(host).apply {
                    text = value
                    textSize = 14.5f
                    typeface = theme.getAppTypeface(isBold = true)
                    fontFeatureSettings = "tnum"
                    setTextColor(textColor)
                })
            }
        }
        statsRow.addView(makeStatPill("Sessions", "${overview.sessionCount}"))
        statsRow.addView(makeStatPill("Questions", "${overview.totalQuestions}"))
        statsRow.addView(makeStatPill("Avg / Que", PyqSessionStore.formatClock(overview.overallAvgSecs)))
        card.addView(statsRow)

        // Session rows
        val visible = sessions.take(maxItems)
        for (record in visible) {
            card.addView(
                buildSessionRow(
                    host = host,
                    record = record,
                    primary = primary,
                    textColor = textColor,
                    subColor = subColor,
                    innerBg = innerBg,
                    strokeColor = strokeColor
                ) {
                    renderInto(host, wrapper, maxItems, showTitleHeader)
                }
            )
        }

        wrapper.addView(card)
        FontStyleManager.applyRecursively(wrapper)
    }

    private fun renderOverviewInto(host: MainActivity, wrapper: LinearLayout) {
        wrapper.removeAllViews()
        val theme = host.themeCoordinator
        val isDark = theme.isDarkMode()
        val primary = theme.primaryColor
        val textColor = theme.textColor
        val subColor = if (isDark) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val innerBg = if (isDark) 0xFF1D2130.toInt() else 0xFFF8FAFC.toInt()
        val strokeColor = if (isDark) 0xFF262A38.toInt() else 0xFFE2E8F0.toInt()
        fun dp(v: Int): Int = host.dp(v)

        val sessions = PyqSessionStore.loadSessions(host)
        if (sessions.isEmpty()) {
            val slimCard = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = theme.createCardBackground()
                setPadding(dp(16), dp(12), dp(16), dp(12))
                isClickable = true
                isFocusable = true
                setOnClickListener { PyqPracticeBrowserHelper.show(host) }
            }
            val textCol = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(host).apply {
                text = "PYQ Practice"
                textSize = 13.5f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(textColor)
            })
            textCol.addView(TextView(host).apply {
                text = "Time each question in Question Practice mode"
                textSize = 11f
                setTextColor(subColor)
                setPadding(0, dp(1), 0, 0)
            })
            slimCard.addView(textCol)
            slimCard.addView(TextView(host).apply {
                text = "Try →"
                textSize = 12f
                typeface = theme.getAppTypeface(isBold = true)
                setTextColor(primary)
                setPadding(dp(10), dp(6), dp(4), dp(6))
            })
            wrapper.addView(slimCard)
            FontStyleManager.applyRecursively(wrapper)
            return
        }

        val overview = PyqSessionStore.computeOverviewStats(sessions)
        val card = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = theme.createCardBackground()
            setPadding(dp(16), dp(14), dp(16), dp(12))
        }

        val topRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        topRow.addView(TextView(host).apply {
            text = "PYQ PRACTICE"
            textSize = 11f
            letterSpacing = 0.16f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(primary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        topRow.addView(TextView(host).apply {
            text = "View All"
            textSize = 11.5f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(ThemeCoordinator.getContrastColor(primary))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(primary)
            }
            setPaddingRelative(dp(12), dp(6), dp(12), dp(6))
            isClickable = true
            isFocusable = true
            PyqUiPolish.attachPressScale(this)
            setOnClickListener { showAllSessionsDialog(host) }
        })
        card.addView(topRow)

        val statsRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        fun makeStatPill(label: String, value: String): LinearLayout {
            return LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(innerBg)
                    setStroke(dp(1), strokeColor)
                }
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
                addView(TextView(host).apply {
                    text = label
                    textSize = 10.5f
                    setTextColor(subColor)
                })
                addView(TextView(host).apply {
                    text = value
                    textSize = 14.5f
                    typeface = theme.getAppTypeface(isBold = true)
                    fontFeatureSettings = "tnum"
                    setTextColor(textColor)
                })
            }
        }
        statsRow.addView(makeStatPill("Questions", "${overview.totalQuestions}"))
        statsRow.addView(makeStatPill("Avg / Que", PyqSessionStore.formatClock(overview.overallAvgSecs)))
        statsRow.addView(makeStatPill("Best Pace", PyqSessionStore.formatClock(overview.bestSessionAvgSecs)))
        card.addView(statsRow)

        for (record in sessions.take(OVERVIEW_PREVIEW_LIMIT)) {
            card.addView(
                buildSessionRow(
                    host = host,
                    record = record,
                    primary = primary,
                    textColor = textColor,
                    subColor = subColor,
                    innerBg = innerBg,
                    strokeColor = strokeColor
                ) {
                    renderOverviewInto(host, wrapper)
                }
            )
        }

        wrapper.addView(card)
        FontStyleManager.applyRecursively(wrapper)
    }

    private fun buildSessionRow(
        host: MainActivity,
        record: PyqSessionRecord,
        primary: Int,
        textColor: Int,
        subColor: Int,
        innerBg: Int,
        strokeColor: Int,
        onRefresh: () -> Unit
    ): LinearLayout {
        val theme = host.themeCoordinator
        fun dp(v: Int): Int = host.dp(v)
        val dateFmt = SimpleDateFormat("MMM d • h:mm a", Locale.US)

        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(innerBg)
                setStroke(dp(1), strokeColor)
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(7)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                PyqReportDialogHelper.show(
                    activity = host,
                    initialRecord = record,
                    showAllSessionsButton = false
                ) {
                    onRefresh()
                }
            }
        }

        val dotColor = try {
            Color.parseColor(record.subjectColorHex)
        } catch (_: Exception) {
            primary
        }
        row.addView(View(host).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(dotColor)
            }
            layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply {
                marginEnd = dp(10)
            }
        })

        val infoCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        infoCol.addView(TextView(host).apply {
            text = record.title
            textSize = 14f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(textColor)
            maxLines = 1
        })
        infoCol.addView(TextView(host).apply {
            text = "${record.subjectName} • ${dateFmt.format(Date(record.endedAtMs))}"
            textSize = 11.5f
            setTextColor(subColor)
            maxLines = 1
        })
        row.addView(infoCol)

        val metricsCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(dp(8), 0, 0, 0)
        }
        metricsCol.addView(TextView(host).apply {
            text = "${record.questionCount} Qs • ${PyqSessionStore.formatCompact(record.totalDurationSecs)}"
            textSize = 12.5f
            typeface = theme.getAppTypeface(isBold = true)
            fontFeatureSettings = "tnum"
            setTextColor(textColor)
        })
        val avgLabel = "Avg ${PyqSessionStore.formatClock(record.avgSecsPerQuestion)}/q"
        metricsCol.addView(TextView(host).apply {
            text = if (record.hasScoreData) {
                "${record.correctCount}/${record.questionCount} (${record.accuracyPercent}%) • $avgLabel"
            } else {
                avgLabel
            }
            textSize = 11f
            fontFeatureSettings = "tnum"
            setTextColor(primary)
        })
        row.addView(metricsCol)

        return row
    }
}
