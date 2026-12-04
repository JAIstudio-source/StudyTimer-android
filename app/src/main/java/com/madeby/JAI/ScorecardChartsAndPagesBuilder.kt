package com.madeby.JAI

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Printable scorecard chart, grid, calendar, and PDF page-2 builders extracted from [StudyScorecardExportHelper].
 */
internal class ScorecardChartsAndPagesBuilder(private val host: MainActivity) {

    private fun dp(v: Int): Int = UiStyleUtils.dp(host, v)
    private fun dpF(v: Float): Float = UiStyleUtils.dpF(host, v)

    /**
     * Builds Page 2 of the Monthly PDF Document (Detailed Breakdown).
     */
    fun buildMonthlyPdfPage2(snap: StatsSnapshot): View {
        val cardFrame = FrameLayout(host).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
            background = GradientDrawable().apply {
                setColor(0xFFFFFFFF.toInt())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(2), 0xFF111827.toInt())
            }
        }

        val cardContent = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(16))
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        }

        // Top Branding (Real Round Corner Logo Image + Titles)
        val brandRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        }

        val logoView = ImageView(host).apply {
            setImageResource(R.drawable.mylogo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                setMargins(0, 0, dp(12), 0)
            }
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(10).toFloat())
                }
            }
            clipToOutline = true
        }
        brandRow.addView(logoView)

        val brandTextCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brandTextCol.addView(TextView(host).apply {
            text = "STUDY TIMER APP"
            setTextColor(0xFF111827.toInt())
            textSize = 17f
            letterSpacing = 0.16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        brandTextCol.addView(TextView(host).apply {
            text = "Made By Team JAI"
            setTextColor(0xFF4B5563.toInt())
            textSize = 11f
            letterSpacing = 0.08f
            setPadding(0, dp(1), 0, 0)
        })
        brandRow.addView(brandTextCol)
        cardContent.addView(brandRow)
        cardContent.addView(View(host).apply {
            setBackgroundColor(0xFF111827.toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2)).apply {
                setMargins(0, 0, 0, dp(10))
            }
        })

        // Subtitle
        cardContent.addView(TextView(host).apply {
            text = "MONTHLY STUDY REPORT • DETAILED AUDIT (PAGE 2)"
            setTextColor(0xFF111827.toInt())
            textSize = 13.5f
            letterSpacing = 0.14f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
            setPadding(0, 0, 0, dp(12))
        })

        // 1. Week-by-Week Progress Bars
        val weekProgressCard = buildMonthlyProgressView(snap)
        cardContent.addView(weekProgressCard)

        // 2. Full Subject Breakdown Table
        val subjectsCard = buildSubjectBreakdownView(StudyScorecardExportHelper.TimeRange.THIS_MONTH, maxItems = 12)
        cardContent.addView(subjectsCard)

        // 3. Consistency & Habit Records
        val habitCard = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = makeBorderedBox()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, dp(10), 0, 0)
            }
        }
        habitCard.addView(TextView(host).apply {
            text = "CONSISTENCY & HABIT METRICS"
            setTextColor(0xFF111827.toInt())
            textSize = 10f
            letterSpacing = 0.12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        })

        fun addHabitRow(label: String, value: String) {
            val r = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(2), 0, dp(2))
            }
            r.addView(TextView(host).apply {
                text = label
                setTextColor(0xFF374151.toInt())
                textSize = 11.5f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            r.addView(TextView(host).apply {
                text = value
                setTextColor(0xFF111827.toInt())
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
            })
            habitCard.addView(r)
        }

        addHabitRow("Current Active Streak", "${snap.streak} Days")
        addHabitRow("All-Time Longest Streak", "${snap.longestStreak} Days")
        addHabitRow("Total Active Study Days", "${snap.activeDays} Days")
        addHabitRow("Daily Goals Met (All-Time)", "${snap.goalHits} Goals Won")
        cardContent.addView(habitCard)

        // Footer
        cardContent.addView(View(host).apply {
            setBackgroundColor(0xFFE5E7EB.toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                setMargins(0, dp(14), 0, dp(8))
            }
        })

        val footerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        footerRow.addView(TextView(host).apply {
            text = "StudyTimer App • Page 2 of 2"
            setTextColor(0xFF4B5563.toInt())
            textSize = 10f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val genTimeStr = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date())
        footerRow.addView(TextView(host).apply {
            text = "Generated $genTimeStr"
            setTextColor(0xFF9CA3AF.toInt())
            textSize = 9.5f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        })
        cardContent.addView(footerRow)
        cardFrame.addView(cardContent)
        return cardFrame
    }

    /**
     * Creates a 2x2 grid of boxes with solid black borders matching the reference image.
     */
    fun buildScorecardGrid(snap: StatsSnapshot, range: StudyScorecardExportHelper.TimeRange): View {
        val grid = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }

        fun makeBox(title: String, value: String): LinearLayout {
            return LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = makeBorderedBox()
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(host).apply {
                    text = title
                    setTextColor(0xFF4B5563.toInt())
                    textSize = 9.5f
                    letterSpacing = 0.08f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                })
                addView(TextView(host).apply {
                    text = value
                    setTextColor(0xFF111827.toInt())
                    textSize = 14.5f
                    typeface = Typeface.MONOSPACE
                    setPadding(0, dp(3), 0, 0)
                })
            }
        }

        when (range) {
            StudyScorecardExportHelper.TimeRange.TODAY -> {
                val todayFocus = snap.todayFocus
                val goalSecs = snap.heroGoalSecs.coerceAtLeast(host.dailyGoalSecs())
                val goalStatus = if (goalSecs > 0 && todayFocus >= goalSecs) {
                    "Achieved ✓"
                } else if (goalSecs > 0) {
                    "${(todayFocus.toFloat() / goalSecs.toFloat() * 100f).toInt()}% Done"
                } else {
                    "In Progress"
                }

                val (allSessions, _) = host.dayBlocks(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
                val sessions = allSessions.filter { it.secs >= 60L }
                val longestStretch = sessions.maxOfOrNull { it.secs } ?: 0L
                val longestStr = if (longestStretch > 0) "${longestStretch / 3600}h ${(longestStretch % 3600) / 60}m" else "0m"

                val row1 = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
                row1.addView(makeBox("TODAY'S GOAL STATUS", goalStatus).apply { layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { rightMargin = dp(6) } })
                row1.addView(makeBox("TIME STUDIED TODAY", formatHoursMins(todayFocus)))
                grid.addView(row1)

                val row2 = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(6)
                    }
                }
                row2.addView(makeBox("STUDY SESSIONS", "${sessions.size} Completed").apply { layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { rightMargin = dp(6) } })
                row2.addView(makeBox("LONGEST FOCUS", longestStr))
                grid.addView(row2)
            }
            StudyScorecardExportHelper.TimeRange.THIS_WEEK -> {
                val thisWeekFocus = snap.thisWeek
                val avgDaily = thisWeekFocus / 7L
                val topSubjectName = getTopSubjectForWeek()

                // Calculate how many days goal was achieved this week
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val mon = WeekHelper.mondayOf(Calendar.getInstance())
                var daysHit = 0
                for (i in 0..6) {
                    val c = mon.clone() as Calendar
                    c.add(Calendar.DAY_OF_YEAR, i)
                    val dKey = sdf.format(c.time)
                    val f = snap.dayFocus[dKey] ?: 0L
                    val g = host.resolveGoalFor(dKey)
                    if (g > 0 && f >= g) daysHit++
                }
                val goalStatusStr = if (daysHit > 0) "Achieved ($daysHit/7d)" else "In Progress"

                val row1 = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
                row1.addView(makeBox("WEEKLY GOAL STATUS", goalStatusStr).apply { layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { rightMargin = dp(6) } })
                row1.addView(makeBox("TIME STUDIED THIS WEEK", formatHoursMins(thisWeekFocus)))
                grid.addView(row1)

                val row2 = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(6)
                    }
                }
                row2.addView(makeBox("DAILY AVERAGE", "${formatHoursMins(avgDaily)} / day").apply { layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { rightMargin = dp(6) } })
                row2.addView(makeBox("TOP SUBJECT", topSubjectName))
                grid.addView(row2)
            }
            StudyScorecardExportHelper.TimeRange.THIS_MONTH -> {
                val cal = Calendar.getInstance()
                val year = cal.get(Calendar.YEAR)
                val month = cal.get(Calendar.MONTH)
                val monthDates = SubjectTagManager.getDatesForMonth(year, month)
                var monthTotalFocus = 0L
                var activeDaysCount = 0
                var goalsMetMonth = 0
                for (dKey in monthDates) {
                    val f = snap.dayFocus[dKey] ?: 0L
                    val g = host.resolveGoalFor(dKey)
                    if (f > 0) {
                        monthTotalFocus += f
                        activeDaysCount++
                    }
                    if (g > 0 && f >= g) goalsMetMonth++
                }
                val avgDailyMonth = if (monthDates.isNotEmpty()) monthTotalFocus / monthDates.size else 0L

                val row1 = LinearLayout(host).apply { orientation = LinearLayout.HORIZONTAL }
                row1.addView(makeBox("MONTHLY GOAL HITS", "$goalsMetMonth of ${monthDates.size} Days").apply { layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { rightMargin = dp(6) } })
                row1.addView(makeBox("TIME STUDIED THIS MONTH", formatHoursMins(monthTotalFocus)))
                grid.addView(row1)

                val row2 = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(6)
                    }
                }
                row2.addView(makeBox("DAILY AVERAGE", "${formatHoursMins(avgDailyMonth)} / day").apply { layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { rightMargin = dp(6) } })
                row2.addView(makeBox("TOP SUBJECT", getTopSubjectForMonth()))
                grid.addView(row2)
            }
        }

        return grid
    }

    /**
     * Builds the exact MONTHLY GOAL STATUS CALENDAR from the user's reference image!
     * Features:
     * - Black top header with white text: Mon Tue Wed Thu Fri Sat Sun
     * - Clean 7-column grid
     * - Each day has day number in a circle, and below it: ✓ (goal met) or ✕ (missed) or – (future)
     * - Compact layout so the single photo card remains balanced and not overly lengthy!
     */
    fun buildMonthlyGoalCalendarView(snap: StatsSnapshot): View {
        val container = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = makeBorderedBox()
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }

        // Section Title
        container.addView(TextView(host).apply {
            text = "MONTHLY GOAL STATUS CALENDAR"
            setTextColor(0xFF111827.toInt())
            textSize = 10f
            letterSpacing = 0.12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(10), dp(8), dp(10), dp(6))
        })

        // Calendar Header Banner (Solid Black with Mon-Sun)
        val headerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xFF111827.toInt())
            setPadding(0, dp(4), 0, dp(4))
        }
        val daysOfWeek = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        for (dayName in daysOfWeek) {
            headerRow.addView(TextView(host).apply {
                text = dayName
                setTextColor(Color.WHITE)
                textSize = 10.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        container.addView(headerRow)

        // Date calculations
        val cal = Calendar.getInstance()
        val currentYear = cal.get(Calendar.YEAR)
        val currentMonth = cal.get(Calendar.MONTH) // 0-based
        val todayDayOfMonth = cal.get(Calendar.DAY_OF_MONTH)

        val monthCal = Calendar.getInstance().apply {
            set(Calendar.YEAR, currentYear)
            set(Calendar.MONTH, currentMonth)
            set(Calendar.DAY_OF_MONTH, 1)
        }

        // Determine starting day of week (Monday = 0, Sunday = 6)
        val firstDow = monthCal.get(Calendar.DAY_OF_WEEK)
        val leadingEmpty = if (firstDow == Calendar.SUNDAY) 6 else firstDow - Calendar.MONDAY
        val daysInMonth = monthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val totalSlots = ((leadingEmpty + daysInMonth + 6) / 7) * 7

        val gridContainer = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }

        var slotIndex = 0
        while (slotIndex < totalSlots) {
            val weekRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }

            for (col in 0..6) {
                val dayNum = slotIndex - leadingEmpty + 1
                val isValidDay = dayNum in 1..daysInMonth

                val cell = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        setColor(0xFFFFFFFF.toInt())
                        setStroke(dp(1), 0xFFE2E8F0.toInt())
                    }
                    setPadding(0, dp(4), 0, dp(4))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                if (isValidDay) {
                    val dateKey = String.format(Locale.US, "%04d-%02d-%02d", currentYear, currentMonth + 1, dayNum)
                    val f = snap.dayFocus[dateKey] ?: 0L
                    val g = host.resolveGoalFor(dateKey)
                    val isToday = dayNum == todayDayOfMonth
                    val isFuture = dayNum > todayDayOfMonth
                    val isGoalMet = g > 0 && f >= g

                    // Circle with Day Number
                    val dayCircle = TextView(host).apply {
                        text = "$dayNum"
                        textSize = 10f
                        typeface = Typeface.create("sans-serif-medium", if (isToday) Typeface.BOLD else Typeface.NORMAL)
                        gravity = Gravity.CENTER
                        setTextColor(if (isGoalMet) Color.WHITE else 0xFF111827.toInt())
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            if (isGoalMet) {
                                setColor(0xFF111827.toInt())
                            } else {
                                setColor(Color.TRANSPARENT)
                                setStroke(dp(1), if (isToday) 0xFF111827.toInt() else 0xFF64748B.toInt())
                            }
                        }
                        layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
                    }
                    cell.addView(dayCircle)

                    // Indicator: ✓ / ✕ / –
                    val statusText = when {
                        isGoalMet -> "✓"
                        isFuture -> "–"
                        f > 0L -> "✓"
                        else -> "✕"
                    }
                    val statusColor = when (statusText) {
                        "✓" -> 0xFF16A34A.toInt()
                        "✕" -> 0xFFDC2626.toInt()
                        else -> 0xFF9CA3AF.toInt()
                    }
                    cell.addView(TextView(host).apply {
                        text = statusText
                        textSize = 11f
                        typeface = Typeface.create("sans-serif", Typeface.BOLD)
                        setTextColor(statusColor)
                        gravity = Gravity.CENTER
                        setPadding(0, dp(2), 0, 0)
                    })
                } else {
                    // Empty Cell
                    cell.addView(TextView(host).apply {
                        text = "–"
                        textSize = 10f
                        setTextColor(0xFFCBD5E1.toInt())
                        gravity = Gravity.CENTER
                        setPadding(0, dp(12), 0, dp(12))
                    })
                }

                weekRow.addView(cell)
                slotIndex++
            }
            gridContainer.addView(weekRow)
        }

        container.addView(gridContainer)
        return container
    }

    /**
     * Builds the exact 7-Day Bar Graph matching the app's BarTrackView, but in high-contrast black & white.
     */
    fun buildWeeklyBarGraphView(snap: StatsSnapshot): View {
        val container = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = makeBorderedBox()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }

        container.addView(TextView(host).apply {
            text = "THIS WEEK'S STUDY GRAPH"
            setTextColor(0xFF111827.toInt())
            textSize = 10f
            letterSpacing = 0.12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        })

        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val weekdayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val cal = Calendar.getInstance()
        val mondayOffset = WeekHelper.mondayOffset(cal)
        val todayStr = sdf.format(Date())

        var maxFocus = 1L
        val weekDaysList = ArrayList<Triple<String, String, Long>>()
        for (i in 0..6) {
            val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -mondayOffset + i) }
            val dStr = sdf.format(c.time)
            val f = snap.dayFocus[dStr] ?: 0L
            if (f > maxFocus) maxFocus = f
            val dayLabel = "${weekdayNames[i]} ${SimpleDateFormat("d MMM", Locale.getDefault()).format(c.time)}"
            weekDaysList.add(Triple(dStr, dayLabel, f))
        }

        val scale = if (maxFocus <= 0L) 3600L else Math.ceil(maxFocus.toDouble() / 3600.0).toLong() * 3600L

        for ((dStr, label, fSecs) in weekDaysList) {
            val isToday = dStr == todayStr
            val isPeak = fSecs == maxFocus && maxFocus > 0L
            val dayGoalSecs = host.resolveGoalFor(dStr)
            val dayGoalRatio = (dayGoalSecs.toFloat() / scale.toFloat()).coerceIn(0f, 1f)
            val barRatio = if (scale > 0L) fSecs.toFloat() / scale.toFloat() else 0f

            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, dp(2))
            }

            row.addView(TextView(host).apply {
                text = if (isToday) "$label • Today" else label
                setTextColor(if (isToday) 0xFF000000.toInt() else 0xFF374151.toInt())
                textSize = 11f
                typeface = Typeface.create("sans-serif-medium", if (isToday) Typeface.BOLD else Typeface.NORMAL)
                layoutParams = LinearLayout.LayoutParams(dp(95), LinearLayout.LayoutParams.WRAP_CONTENT)
            })

            // Black & White Bar Track View
            val barView = View(host).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(12), 1f).apply {
                    setMargins(dp(6), 0, dp(8), 0)
                }
                background = object : android.graphics.drawable.Drawable() {
                    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFE5E7EB.toInt()
                        style = Paint.Style.FILL
                    }
                    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (isToday) 0xFF000000.toInt() else 0xFF1F2937.toInt()
                        style = Paint.Style.FILL
                    }
                    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFF6B7280.toInt()
                        style = Paint.Style.STROKE
                        strokeWidth = dpF(1.5f)
                    }

                    override fun draw(canvas: Canvas) {
                        val b = bounds
                        val radius = b.height() / 2f
                        canvas.drawRoundRect(RectF(b), radius, radius, trackPaint)
                        val fillW = (b.width() * barRatio.coerceIn(0f, 1f))
                        if (fillW > 0) {
                            canvas.drawRoundRect(RectF(b.left.toFloat(), b.top.toFloat(), b.left + fillW, b.bottom.toFloat()), radius, radius, fillPaint)
                        }
                        if (dayGoalRatio > 0.05f && dayGoalRatio < 0.98f) {
                            val tickX = b.left + (b.width() * dayGoalRatio)
                            canvas.drawLine(tickX, b.top.toFloat(), tickX, b.bottom.toFloat(), tickPaint)
                        }
                    }

                    override fun setAlpha(alpha: Int) {}
                    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
                    @Deprecated("Deprecated in Java")
                    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
                }
            }
            row.addView(barView)

            val timeLabel = formatHoursMins(fSecs)
            val peakTag = if (isPeak) " ★" else ""
            row.addView(TextView(host).apply {
                text = "$timeLabel$peakTag"
                setTextColor(if (isPeak) 0xFF000000.toInt() else 0xFF374151.toInt())
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
            })

            container.addView(row)
        }

        return container
    }

    /**
     * Builds Today's study session list for the Daily card.
     */
    fun buildDailyTimelineView(): View {
        val container = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = makeBorderedBox()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }

        container.addView(TextView(host).apply {
            text = "TODAY'S STUDY SESSIONS"
            setTextColor(0xFF111827.toInt())
            textSize = 10f
            letterSpacing = 0.12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        })

        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val (sessions, _) = host.dayBlocks(todayStr)
        val validSessions = sessions.filter { it.secs >= 60L }

        if (validSessions.isEmpty()) {
            container.addView(TextView(host).apply {
                text = "No completed focus sessions logged yet today. Start the timer to fill this card!"
                setTextColor(0xFF6B7280.toInt())
                textSize = 11.5f
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                setPadding(0, dp(4), 0, dp(4))
            })
        } else {
            val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
            val maxRows = 8
            val displayedSessions = if (validSessions.size > maxRows) validSessions.take(maxRows) else validSessions
            for ((idx, s) in displayedSessions.withIndex()) {
                val subName = s.subjectName ?: "General Study"
                val startStr = if (s.startMs > 0) timeFmt.format(Date(s.startMs)) else "Session"
                val endStr = if (s.endMs > 0) timeFmt.format(Date(s.endMs)) else ""
                val intervalStr = if (endStr.isNotBlank()) "$startStr – $endStr" else startStr

                val row = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(2), 0, dp(2))
                }
                row.addView(TextView(host).apply {
                    text = "${idx + 1}. $subName ($intervalStr)"
                    setTextColor(0xFF1F2937.toInt())
                    textSize = 11f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(TextView(host).apply {
                    text = formatHoursMins(s.secs)
                    setTextColor(0xFF111827.toInt())
                    textSize = 11.5f
                    typeface = Typeface.MONOSPACE
                })
                container.addView(row)
            }
            if (validSessions.size > maxRows) {
                val extraCount = validSessions.size - maxRows
                val extraSecs = validSessions.drop(maxRows).sumOf { it.secs }
                val summaryRow = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(4), 0, dp(2))
                }
                summaryRow.addView(TextView(host).apply {
                    text = "+ $extraCount more sessions"
                    setTextColor(0xFF6B7280.toInt())
                    textSize = 10.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.ITALIC)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                summaryRow.addView(TextView(host).apply {
                    text = formatHoursMins(extraSecs)
                    setTextColor(0xFF4B5563.toInt())
                    textSize = 11f
                    typeface = Typeface.MONOSPACE
                })
                container.addView(summaryRow)
            }
        }

        return container
    }

    /**
     * Builds Monthly 4-week summary bars.
     */
    fun buildMonthlyProgressView(snap: StatsSnapshot): View {
        val container = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = makeBorderedBox()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }

        container.addView(TextView(host).apply {
            text = "MONTHLY WEEK-BY-WEEK PROGRESS"
            setTextColor(0xFF111827.toInt())
            textSize = 10f
            letterSpacing = 0.12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        })

        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH)
        val monthDates = SubjectTagManager.getDatesForMonth(year, month)

        val weekBuckets = mutableListOf<Pair<String, Long>>()
        var w1 = 0L; var w2 = 0L; var w3 = 0L; var w4 = 0L
        for ((idx, dKey) in monthDates.withIndex()) {
            val f = snap.dayFocus[dKey] ?: 0L
            when (idx) {
                in 0..6 -> w1 += f
                in 7..13 -> w2 += f
                in 14..20 -> w3 += f
                else -> w4 += f
            }
        }
        weekBuckets.add(Pair("Week 1 (Days 1–7)", w1))
        weekBuckets.add(Pair("Week 2 (Days 8–14)", w2))
        weekBuckets.add(Pair("Week 3 (Days 15–21)", w3))
        weekBuckets.add(Pair("Week 4 (Days 22+)", w4))

        val maxW = (weekBuckets.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(3600L)

        for ((lbl, wSecs) in weekBuckets) {
            val ratio = (wSecs.toFloat() / maxW.toFloat()).coerceIn(0f, 1f)
            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, dp(2))
            }
            row.addView(TextView(host).apply {
                text = lbl
                setTextColor(0xFF374151.toInt())
                textSize = 11f
                layoutParams = LinearLayout.LayoutParams(dp(110), LinearLayout.LayoutParams.WRAP_CONTENT)
            })
            val barView = View(host).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(12), 1f).apply { setMargins(dp(6), 0, dp(8), 0) }
                background = object : android.graphics.drawable.Drawable() {
                    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE5E7EB.toInt(); style = Paint.Style.FILL }
                    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF111827.toInt(); style = Paint.Style.FILL }
                    override fun draw(canvas: Canvas) {
                        val b = bounds
                        val radius = b.height() / 2f
                        canvas.drawRoundRect(RectF(b), radius, radius, trackPaint)
                        val fillW = b.width() * ratio
                        if (fillW > 0) canvas.drawRoundRect(RectF(b.left.toFloat(), b.top.toFloat(), b.left + fillW, b.bottom.toFloat()), radius, radius, fillPaint)
                    }
                    override fun setAlpha(alpha: Int) {}
                    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
                    @Deprecated("Deprecated in Java")
                    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
                }
            }
            row.addView(barView)
            row.addView(TextView(host).apply {
                text = formatHoursMins(wSecs)
                setTextColor(0xFF111827.toInt())
                textSize = 11.5f
                typeface = Typeface.MONOSPACE
            })
            container.addView(row)
        }

        return container
    }

    /**
     * Builds Subject-wise study time list with duration and percentages.
     */
    fun buildSubjectBreakdownView(range: StudyScorecardExportHelper.TimeRange, maxItems: Int = 10): View {
        val container = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = makeBorderedBox()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        container.addView(TextView(host).apply {
            text = "SUBJECT WISE STUDY TIME"
            setTextColor(0xFF111827.toInt())
            textSize = 10f
            letterSpacing = 0.12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        })

        val subjectMap = getSubjectsForRange(range)
        val allSubjects = SubjectTagManager.getAllSubjects(host)
        val subjectNameMap = allSubjects.associate { it.id to it.name }
        val totalSecs = subjectMap.values.sum().coerceAtLeast(1L)

        val sortedList = subjectMap.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
            .take(maxItems)

        if (sortedList.isEmpty()) {
            container.addView(TextView(host).apply {
                text = "• No subject data logged for this period"
                setTextColor(0xFF6B7280.toInt())
                textSize = 11.5f
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                setPadding(0, dp(2), 0, dp(2))
            })
        } else {
            for (entry in sortedList) {
                val name = subjectNameMap[entry.key] ?: entry.key.replaceFirstChar { it.uppercase() }
                val pct = ((entry.value.toFloat() / totalSecs.toFloat()) * 100f).toInt()
                val row = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(2), 0, dp(2))
                }
                row.addView(TextView(host).apply {
                    text = "• $name"
                    setTextColor(0xFF1F2937.toInt())
                    textSize = 11.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(TextView(host).apply {
                    text = "${formatHoursMins(entry.value)} ($pct%)"
                    setTextColor(0xFF111827.toInt())
                    textSize = 11.5f
                    typeface = Typeface.MONOSPACE
                })
                container.addView(row)
            }
        }

        return container
    }

    private fun getSubjectsForRange(range: StudyScorecardExportHelper.TimeRange): Map<String, Long> {
        val result = mutableMapOf<String, Long>()
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        when (range) {
            StudyScorecardExportHelper.TimeRange.TODAY -> {
                val todayStr = sdf.format(Date())
                result.putAll(SubjectTagManager.getSubjectDurationsForDate(host, todayStr))
            }
            StudyScorecardExportHelper.TimeRange.THIS_WEEK -> {
                val mon = WeekHelper.mondayOf(Calendar.getInstance())
                for (i in 0..6) {
                    val c = mon.clone() as Calendar
                    c.add(Calendar.DAY_OF_YEAR, i)
                    val map = SubjectTagManager.getSubjectDurationsForDate(host, sdf.format(c.time))
                    for ((k, v) in map) result[k] = (result[k] ?: 0L) + v
                }
            }
            StudyScorecardExportHelper.TimeRange.THIS_MONTH -> {
                val cal = Calendar.getInstance()
                val dates = SubjectTagManager.getDatesForMonth(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
                for (dStr in dates) {
                    val map = SubjectTagManager.getSubjectDurationsForDate(host, dStr)
                    for ((k, v) in map) result[k] = (result[k] ?: 0L) + v
                }
            }
        }
        return result
    }

    fun getTopSubjectForWeek(): String {
        val map = getSubjectsForRange(StudyScorecardExportHelper.TimeRange.THIS_WEEK)
        val top = map.maxByOrNull { it.value } ?: return "None"
        val all = SubjectTagManager.getAllSubjects(host)
        val name = all.find { it.id == top.key }?.name ?: top.key
        return "$name (${formatHoursMins(top.value)})"
    }

    fun getTopSubjectForMonth(): String {
        val map = getSubjectsForRange(StudyScorecardExportHelper.TimeRange.THIS_MONTH)
        val top = map.maxByOrNull { it.value } ?: return "None"
        val all = SubjectTagManager.getAllSubjects(host)
        val name = all.find { it.id == top.key }?.name ?: top.key
        return "$name (${formatHoursMins(top.value)})"
    }

    fun getDateLabelForRange(range: StudyScorecardExportHelper.TimeRange): String {
        val sdfDate = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        val cal = Calendar.getInstance()
        return when (range) {
            StudyScorecardExportHelper.TimeRange.TODAY -> "Date: ${sdfDate.format(Date())}"
            StudyScorecardExportHelper.TimeRange.THIS_WEEK -> {
                val mon = WeekHelper.mondayOf(cal)
                val sun = mon.clone() as Calendar
                sun.add(Calendar.DAY_OF_YEAR, 6)
                "Week: ${SimpleDateFormat("dd MMM", Locale.getDefault()).format(mon.time)} – ${sdfDate.format(sun.time)}"
            }
            StudyScorecardExportHelper.TimeRange.THIS_MONTH -> "Month: ${SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date())}"
        }
    }

    fun formatHoursMins(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }

    fun makeBorderedBox(bgColor: Int = 0xFFFFFFFF.toInt()): GradientDrawable {
        return GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), 0xFF111827.toInt())
        }
    }
}
