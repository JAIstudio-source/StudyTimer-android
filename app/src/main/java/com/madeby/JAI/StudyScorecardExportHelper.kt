package com.madeby.JAI

import android.app.Dialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class StudyScorecardExportHelper(private val host: MainActivity) {

    private val themeCoordinator get() = host.themeCoordinator
    private val chartsBuilder by lazy { ScorecardChartsAndPagesBuilder(host) }
    private fun dp(v: Int): Int = UiStyleUtils.dp(host, v)
    private fun dpF(v: Float): Float = UiStyleUtils.dpF(host, v)

    enum class TimeRange {
        TODAY,
        THIS_WEEK,
        THIS_MONTH
    }

    enum class ExportFormat {
        IMAGE_PNG,
        PDF_DOC
    }

    fun showExportDialog(snap: StatsSnapshot) {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        var selectedRange = TimeRange.THIS_WEEK
        var selectedFormat = ExportFormat.IMAGE_PNG
        var userNote = ""

        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createDialogBackground(26f)
            setPadding(dp(18), dp(18), dp(18), dp(16))
        }

        // Header: Title & Close
        val headerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val titleCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val dialogTitle = TextView(host).apply {
            text = "Weekly Report Card"
            setTextColor(themeCoordinator.textColor)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        titleCol.addView(dialogTitle)
        titleCol.addView(TextView(host).apply {
            text = "Clean black & white summary to save on device and share"
            setTextColor(themeCoordinator.textColor)
            alpha = 0.6f
            textSize = 11.5f
            setPadding(0, dp(2), 0, 0)
        })
        headerRow.addView(titleCol)

        val closeBtn = TextView(host).apply {
            text = "✕"
            textSize = 15f
            setTextColor(themeCoordinator.textColor)
            alpha = 0.55f
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener { dialog.dismiss() }
        }
        headerRow.addView(closeBtn)
        root.addView(headerRow)

        // Range selector tabs (Today, This Week, This Month)
        val rangeRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        val rangeChips = mutableListOf<TextView>()
        val ranges = listOf(
            Pair(TimeRange.TODAY, "Today"),
            Pair(TimeRange.THIS_WEEK, "This Week"),
            Pair(TimeRange.THIS_MONTH, "This Month")
        )

        // Format selector tabs (Image, PDF)
        val formatRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        val formatChips = mutableListOf<TextView>()
        val formats = listOf(
            Pair(ExportFormat.IMAGE_PNG, "📸 Save Image (PNG)"),
            Pair(ExportFormat.PDF_DOC, "📄 Save PDF Document")
        )

        // Note Input
        val noteInput = EditText(host).apply {
            hint = "Note to self (optional, e.g. Finished Chapter 4!)"
            setHintTextColor(0xFF94A3B8.toInt())
            setTextColor(themeCoordinator.textColor)
            textSize = 12.5f
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                val bg = if (themeCoordinator.isDarkMode()) 0xFF1E212D.toInt() else 0xFFF1F5F9.toInt()
                setColor(bg)
                setStroke(dp(1), if (themeCoordinator.isDarkMode()) 0x33FFFFFF.toInt() else 0xFFE2E8F0.toInt())
            }
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(12))
            }
            maxLines = 2
        }

        // Live Preview Container (Scrollable)
        val previewScroll = ScrollView(host).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (host.resources.displayMetrics.heightPixels * 0.44f).toInt()
            ).apply {
                setMargins(0, 0, 0, dp(14))
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(if (themeCoordinator.isDarkMode()) 0xFF0B0D14.toInt() else 0xFFE5E7EB.toInt())
                setStroke(dp(1), if (themeCoordinator.isDarkMode()) 0x33FFFFFF.toInt() else 0xFFCBD5E1.toInt())
            }
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        val cardHostContainer = FrameLayout(host).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        }
        previewScroll.addView(cardHostContainer)

        var currentCardView: View? = null

        fun updateCardPreview() {
            cardHostContainer.removeAllViews()
            val card = buildBlackWhiteCard(snap, selectedRange, userNote)
            currentCardView = card
            cardHostContainer.addView(card)
        }

        fun refreshRangeUI() {
            val currentRangeName = when (selectedRange) {
                TimeRange.TODAY -> "Daily Report"
                TimeRange.THIS_WEEK -> "Weekly Report"
                TimeRange.THIS_MONTH -> "Monthly Report"
            }
            dialogTitle.text = "$currentRangeName Card"

            for ((idx, rPair) in ranges.withIndex()) {
                val chip = rangeChips.getOrNull(idx) ?: continue
                val isSel = rPair.first == selectedRange
                chip.setTextColor(if (isSel) ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor) else themeCoordinator.textColor)
                chip.background = if (isSel) {
                    GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(themeCoordinator.primaryColor)
                    }
                } else {
                    GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(if (themeCoordinator.isDarkMode()) 0xFF1E212D.toInt() else 0xFFF1F5F9.toInt())
                        setStroke(dp(1), if (themeCoordinator.isDarkMode()) 0x26FFFFFF.toInt() else 0xFFCBD5E1.toInt())
                    }
                }
            }
        }

        for (rPair in ranges) {
            val chip = TextView(host).apply {
                text = rPair.second
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(7), dp(14), dp(7))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(2), 0, dp(2), 0)
                }
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    selectedRange = rPair.first
                    refreshRangeUI()
                    updateCardPreview()
                }
            }
            rangeChips.add(chip)
            rangeRow.addView(chip)
        }
        root.addView(rangeRow)

        fun refreshFormatUI() {
            for ((idx, fPair) in formats.withIndex()) {
                val chip = formatChips.getOrNull(idx) ?: continue
                val isSel = fPair.first == selectedFormat
                chip.setTextColor(if (isSel) 0xFFFFFFFF.toInt() else themeCoordinator.textColor)
                chip.background = if (isSel) {
                    GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(0xFF0F172A.toInt())
                        setStroke(dp(2), themeCoordinator.primaryColor)
                    }
                } else {
                    GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(if (themeCoordinator.isDarkMode()) 0xFF1E212D.toInt() else 0xFFF1F5F9.toInt())
                        setStroke(dp(1), if (themeCoordinator.isDarkMode()) 0x26FFFFFF.toInt() else 0xFFCBD5E1.toInt())
                    }
                }
            }
        }

        for (fPair in formats) {
            val chip = TextView(host).apply {
                text = fPair.second
                textSize = 11.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(2), 0, dp(2), 0)
                }
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    selectedFormat = fPair.first
                    refreshFormatUI()
                }
            }
            formatChips.add(chip)
            formatRow.addView(chip)
        }
        root.addView(formatRow)

        noteInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                userNote = s?.toString()?.trim() ?: ""
                updateCardPreview()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        root.addView(noteInput)
        root.addView(previewScroll)

        // Action Buttons
        val actionRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cancelBtn = Button(host).apply {
            text = "Cancel"
            setTextColor(themeCoordinator.textColor)
            alpha = 0.7f
            background = null
            setOnClickListener { dialog.dismiss() }
        }
        actionRow.addView(cancelBtn)

        val saveAndShareBtn = Button(host).apply {
            text = "💾 Save to Device & Share"
            setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(themeCoordinator.primaryColor)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                setMargins(dp(8), 0, 0, 0)
            }
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                val cardView = currentCardView ?: return@setOnClickListener
                saveToDeviceAndShare(cardView, selectedFormat, selectedRange, snap, userNote)
                dialog.dismiss()
            }
        }
        actionRow.addView(saveAndShareBtn)
        root.addView(actionRow)

        refreshRangeUI()
        refreshFormatUI()
        updateCardPreview()

        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (host.resources.displayMetrics.widthPixels * 0.94f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.show()
    }

    /**
     * Builds the clean black-and-white editorial scorecard view.
     * Features:
     * - Background: Pure white `#FFFFFF`
     * - Watermark: `ic_watermark_logo.png` (transparent background, light cyan outline)
     *   placed ON TOP of the content with subtle alpha so it is completely visible across the tables.
     * - Borders: Crisp 1.5dp black borders and internal grid lines
     * - Typography: Clean bold sans-serif headers + monospace numbers/durations
     */
    private fun buildBlackWhiteCard(
        snap: StatsSnapshot,
        range: TimeRange,
        note: String,
        isPdfPage1: Boolean = false
    ): View {
        val cardFrame = FrameLayout(host).apply {
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
            background = GradientDrawable().apply {
                setColor(0xFFFFFFFF.toInt())
                cornerRadius = dp(14).toFloat()
                setStroke(dp(2), 0xFF111827.toInt())
            }
        }

        // 1. Content Layer (Underneath the watermark)
        val cardContent = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(16))
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        }

        // --- TOP BRANDING (Real Round Corner Logo Image + Titles) ---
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
        val topTitle = TextView(host).apply {
            text = "STUDY TIMER APP"
            setTextColor(0xFF111827.toInt())
            textSize = 17f
            letterSpacing = 0.16f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val topSubtitle = TextView(host).apply {
            text = "Made By Team JAI"
            setTextColor(0xFF4B5563.toInt())
            textSize = 11f
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setPadding(0, dp(1), 0, 0)
        }
        brandTextCol.addView(topTitle)
        brandTextCol.addView(topSubtitle)
        brandRow.addView(brandTextCol)

        cardContent.addView(brandRow)

        // Solid Horizontal Divider
        cardContent.addView(View(host).apply {
            setBackgroundColor(0xFF111827.toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2)).apply {
                setMargins(0, 0, 0, dp(10))
            }
        })

        // --- REPORT TITLE ---
        val reportTitleText = when (range) {
            TimeRange.TODAY -> "SCORECARD SUMMARY • DAILY REPORT"
            TimeRange.THIS_WEEK -> "SCORECARD SUMMARY • WEEKLY REPORT"
            TimeRange.THIS_MONTH -> "SCORECARD SUMMARY • MONTHLY REPORT"
        }
        val reportTitle = TextView(host).apply {
            text = reportTitleText
            setTextColor(0xFF111827.toInt())
            textSize = 13.5f
            letterSpacing = 0.14f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
            setPadding(0, 0, 0, dp(10))
        }
        cardContent.addView(reportTitle)

        // --- STUDENT INFO & STREAK ROW ---
        val studentName = ProfileManager.getEffectiveDisplayName(host).ifBlank { "Student" }
        val streakCount = snap.streak

        val infoBox = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeBorderedBox(bgColor = 0xFFF8FAFC.toInt())
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        val studentCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        studentCol.addView(TextView(host).apply {
            text = "STUDENT: $studentName"
            setTextColor(0xFF111827.toInt())
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        studentCol.addView(TextView(host).apply {
            text = getDateLabelForRange(range)
            setTextColor(0xFF64748B.toInt())
            textSize = 10.5f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setPadding(0, dp(1), 0, 0)
        })
        infoBox.addView(studentCol)

        val streakBadge = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(0xFFF1F5F9.toInt())
                setStroke(dp(1), 0xFF111827.toInt())
            }
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        streakBadge.addView(ImageView(host).apply {
            setImageResource(R.drawable.ic_flame)
            setColorFilter(0xFF111827.toInt())
            layoutParams = LinearLayout.LayoutParams(dp(13), dp(13)).apply {
                marginEnd = dp(4)
            }
        })
        streakBadge.addView(TextView(host).apply {
            text = "${streakCount}d Streak"
            setTextColor(0xFF111827.toInt())
            textSize = 11.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        infoBox.addView(streakBadge)
        cardContent.addView(infoBox)

        // --- 2x2 SCORECARD TABLE GRID ---
        val statsGrid = buildScorecardGrid(snap, range)
        cardContent.addView(statsGrid)

        // --- GRAPH / CALENDAR / TIMELINE SECTION ---
        when (range) {
            TimeRange.THIS_WEEK -> {
                val weekGraphCard = buildWeeklyBarGraphView(snap)
                cardContent.addView(weekGraphCard)
                // Subject breakdown
                val subjectsCard = buildSubjectBreakdownView(range)
                cardContent.addView(subjectsCard)
            }
            TimeRange.TODAY -> {
                val dailyTimeline = buildDailyTimelineView()
                cardContent.addView(dailyTimeline)
                // Subject breakdown
                val subjectsCard = buildSubjectBreakdownView(range)
                cardContent.addView(subjectsCard)
            }
            TimeRange.THIS_MONTH -> {
                // Monthly Goal Status Calendar (as requested by user!)
                val monthCalendarView = buildMonthlyGoalCalendarView(snap)
                cardContent.addView(monthCalendarView)

                // For single image or Page 1 of PDF, add compact subjects preview
                if (!isPdfPage1) {
                    val subjectsCard = buildSubjectBreakdownView(range, maxItems = 4)
                    cardContent.addView(subjectsCard)
                }
            }
        }

        // --- OPTIONAL NOTE TO SELF ---
        if (note.isNotBlank()) {
            val noteCard = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = makeBorderedBox(bgColor = 0xFFF9FAFB.toInt())
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, dp(10), 0, 0)
                }
            }
            noteCard.addView(TextView(host).apply {
                text = "NOTE TO SELF"
                setTextColor(0xFF111827.toInt())
                textSize = 9.5f
                letterSpacing = 0.12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            noteCard.addView(TextView(host).apply {
                text = "\"$note\""
                setTextColor(0xFF1F2937.toInt())
                textSize = 12f
                typeface = Typeface.create("serif", Typeface.ITALIC)
                setPadding(0, dp(3), 0, 0)
            })
            cardContent.addView(noteCard)
        }

        // --- FOOTER ---
        cardContent.addView(View(host).apply {
            setBackgroundColor(0xFFE5E7EB.toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                setMargins(0, dp(12), 0, dp(8))
            }
        })

        val footerRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val footerPageText = if (isPdfPage1) "StudyTimer App • Page 1 of 2" else "StudyTimer App • Keep Going!"
        footerRow.addView(TextView(host).apply {
            text = footerPageText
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

    private fun buildMonthlyPdfPage2(snap: StatsSnapshot): View = chartsBuilder.buildMonthlyPdfPage2(snap)
    private fun buildScorecardGrid(snap: StatsSnapshot, range: TimeRange): View = chartsBuilder.buildScorecardGrid(snap, range)
    private fun buildMonthlyGoalCalendarView(snap: StatsSnapshot): View = chartsBuilder.buildMonthlyGoalCalendarView(snap)
    private fun buildWeeklyBarGraphView(snap: StatsSnapshot): View = chartsBuilder.buildWeeklyBarGraphView(snap)
    private fun buildDailyTimelineView(): View = chartsBuilder.buildDailyTimelineView()
    private fun buildMonthlyProgressView(snap: StatsSnapshot): View = chartsBuilder.buildMonthlyProgressView(snap)
    private fun buildSubjectBreakdownView(range: TimeRange, maxItems: Int = 10): View = chartsBuilder.buildSubjectBreakdownView(range, maxItems)
    private fun getTopSubjectForWeek(): String = chartsBuilder.getTopSubjectForWeek()
    private fun getTopSubjectForMonth(): String = chartsBuilder.getTopSubjectForMonth()
    private fun getDateLabelForRange(range: TimeRange): String = chartsBuilder.getDateLabelForRange(range)
    private fun formatHoursMins(seconds: Long): String = chartsBuilder.formatHoursMins(seconds)
    private fun makeBorderedBox(bgColor: Int = 0xFFFFFFFF.toInt()): GradientDrawable = chartsBuilder.makeBorderedBox(bgColor)

    private fun layoutViewForExport(view: View, targetW: Int): Int {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(targetW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val targetH = view.measuredHeight.coerceAtLeast(100)
        view.layout(0, 0, targetW, targetH)
        return targetH
    }

    /**
     * Saves the generated report (Image or PDF) permanently to device storage (Pictures / Downloads),
     * and then launches the Android Share Sheet.
     */
    private fun saveToDeviceAndShare(
        cardView: View,
        format: ExportFormat,
        range: TimeRange,
        snap: StatsSnapshot,
        userNote: String
    ) {
        try {
            val targetW = cardView.width.takeIf { it > 100 } ?: (host.resources.displayMetrics.widthPixels * 0.92f).toInt()
            val rangeSuffix = when (range) {
                TimeRange.TODAY -> "Daily"
                TimeRange.THIS_WEEK -> "Weekly"
                TimeRange.THIS_MONTH -> "Monthly"
            }
            val timeTag = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val reportName = when (range) {
                TimeRange.TODAY -> "Daily Report"
                TimeRange.THIS_WEEK -> "Weekly Report"
                TimeRange.THIS_MONTH -> "Monthly Report"
            }

            if (format == ExportFormat.IMAGE_PNG) {
                val measuredH = layoutViewForExport(cardView, targetW)
                val bitmap = Bitmap.createBitmap(targetW, measuredH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                cardView.draw(canvas)

                val fileName = "StudyReport_${rangeSuffix}_$timeTag.png"
                val savedUri = saveImageToDeviceStorage(bitmap, fileName)

                AppToast.show(host, "Saved to Pictures/StudyTimer! 📸")

                // Open Share Sheet
                val shareUri = savedUri ?: run {
                    val sharedDir = File(host.cacheDir, "shared").apply { mkdirs() }
                    val cacheFile = File(sharedDir, fileName)
                    FileOutputStream(cacheFile).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    FileProvider.getUriForFile(host, "${host.packageName}.fileprovider", cacheFile)
                }

                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    putExtra(Intent.EXTRA_SUBJECT, "StudyTimer — $reportName")
                    putExtra(Intent.EXTRA_TEXT, "Here is my $reportName from StudyTimer! 📚")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                host.startActivity(Intent.createChooser(shareIntent, "Share $reportName"))

            } else {
                // PDF Document (Single page for Daily/Weekly; 2 Pages for Monthly!)
                val pdfDocument = PdfDocument()
                val isMultiPageMonth = (range == TimeRange.THIS_MONTH)

                if (isMultiPageMonth) {
                    // Page 1: Overview + Monthly Goal Calendar
                    val page1View = buildBlackWhiteCard(snap, TimeRange.THIS_MONTH, userNote, isPdfPage1 = true)
                    val p1Height = layoutViewForExport(page1View, targetW)
                    val pageInfo1 = PdfDocument.PageInfo.Builder(targetW, p1Height, 1).create()
                    val page1 = pdfDocument.startPage(pageInfo1)
                    page1View.draw(page1.canvas)
                    pdfDocument.finishPage(page1)

                    // Page 2: Detailed Breakdown (Weekly Trend + Full Subjects + Consistency)
                    val page2View = buildMonthlyPdfPage2(snap)
                    val p2Height = layoutViewForExport(page2View, targetW)
                    val pageInfo2 = PdfDocument.PageInfo.Builder(targetW, p2Height, 2).create()
                    val page2 = pdfDocument.startPage(pageInfo2)
                    page2View.draw(page2.canvas)
                    pdfDocument.finishPage(page2)
                } else {
                    val measuredH = layoutViewForExport(cardView, targetW)
                    val pageInfo = PdfDocument.PageInfo.Builder(targetW, measuredH, 1).create()
                    val page = pdfDocument.startPage(pageInfo)
                    cardView.draw(page.canvas)
                    pdfDocument.finishPage(page)
                }

                val fileName = "StudyReport_${rangeSuffix}_$timeTag.pdf"
                val savedUri = savePdfToDeviceStorage(pdfDocument, fileName)

                AppToast.show(host, "Saved to Downloads/StudyTimer! 📄")

                val shareUri = savedUri ?: run {
                    val sharedDir = File(host.cacheDir, "shared").apply { mkdirs() }
                    val cacheFile = File(sharedDir, fileName)
                    FileOutputStream(cacheFile).use { pdfDocument.writeTo(it) }
                    FileProvider.getUriForFile(host, "${host.packageName}.fileprovider", cacheFile)
                }
                pdfDocument.close()

                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    putExtra(Intent.EXTRA_SUBJECT, "StudyTimer — $reportName (PDF)")
                    putExtra(Intent.EXTRA_TEXT, "Here is my official $reportName PDF from StudyTimer! 📄")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                host.startActivity(Intent.createChooser(shareIntent, "Share $reportName (PDF)"))
            }
        } catch (e: Exception) {
            AppToast.show(host, "Save failed: ${e.localizedMessage}")
        }
    }

    private fun saveImageToDeviceStorage(bitmap: Bitmap, filename: String): Uri? {
        val resolver = host.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/StudyTimer")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                contentValues.clear()
                contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
                return uri
            }
        } else {
            val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            val appDir = File(picturesDir, "StudyTimer").apply { mkdirs() }
            val file = File(appDir, filename)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            android.media.MediaScannerConnection.scanFile(host, arrayOf(file.absolutePath), arrayOf("image/png"), null)
            return FileProvider.getUriForFile(host, "${host.packageName}.fileprovider", file)
        }
        return null
    }

    private fun savePdfToDeviceStorage(pdfDoc: PdfDocument, filename: String): Uri? {
        val resolver = host.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/StudyTimer")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { out ->
                    pdfDoc.writeTo(out)
                }
                contentValues.clear()
                contentValues.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, contentValues, null, null)
                return uri
            }
        } else {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val appDir = File(downloadsDir, "StudyTimer").apply { mkdirs() }
            val file = File(appDir, filename)
            FileOutputStream(file).use { out ->
                pdfDoc.writeTo(out)
            }
            return FileProvider.getUriForFile(host, "${host.packageName}.fileprovider", file)
        }
        return null
    }
}
