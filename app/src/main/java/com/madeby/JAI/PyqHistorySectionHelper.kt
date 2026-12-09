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
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (host.resources.displayMetrics.heightPixels * 0.62f).toInt()
            )
        }
        val listHolder = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listHolder)
        root.addView(scroll)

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
        val dateFmt = SimpleDateFormat("MMM d • h:mm a", Locale.US)
        val visible = sessions.take(maxItems)
        for (record in visible) {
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
                        renderInto(host, wrapper, maxItems, showTitleHeader)
                    }
                }
            }

            val dotColor = try {
                Color.parseColor(record.subjectColorHex)
            } catch (_: Exception) {
                primary
            }
            val dot = View(host).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(dotColor)
                }
                layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply {
                    marginEnd = dp(10)
                }
            }
            row.addView(dot)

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
            metricsCol.addView(TextView(host).apply {
                text = "Avg ${PyqSessionStore.formatClock(record.avgSecsPerQuestion)}/q"
                textSize = 11f
                fontFeatureSettings = "tnum"
                setTextColor(primary)
            })
            row.addView(metricsCol)

            card.addView(row)
        }

        wrapper.addView(card)
        FontStyleManager.applyRecursively(wrapper)
    }
}
