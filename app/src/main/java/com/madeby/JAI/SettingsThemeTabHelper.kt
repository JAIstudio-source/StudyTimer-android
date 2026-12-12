package com.madeby.JAI

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * Theme & Appearance settings tab extracted from [SettingsPanelBuilder].
 */
internal class SettingsThemeTabHelper(private val ui: SettingsUiKit) {

    private val host get() = ui.host
    private val themeCoordinator get() = host.themeCoordinator
    private fun dp(v: Int): Int = host.dp(v)
    private fun dpF(v: Float): Float = v * host.resources.displayMetrics.density
    private fun tintedColor(color: Int, alpha: Int): Int = host.tintedColor(color, alpha)

    fun render(layout: LinearLayout, settingsScrollView: ScrollView) {
        val sharedPrefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        var isStudySelected = true

        var updateHeroRingAndPills: (() -> Unit)? = null
        var updateColorStudioDisplays: (() -> Unit)? = null
        var updateRingSegmentPills: (() -> Unit)? = null

        val heroPreviewCard = ui.createSettingsCard()
        val heroContent = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }

        val liveRingView = object : View(host) {
            private val trackPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = dpF(5.5f)
            }
            private val progressPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = dpF(5.5f)
                strokeCap = android.graphics.Paint.Cap.ROUND
            }
            private val timeTextPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            private val tagTextPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = dpF(9f)
                isFakeBoldText = true
                letterSpacing = 0.10f
            }
            private val ringBounds = android.graphics.RectF()

            override fun onDraw(canvas: android.graphics.Canvas) {
                super.onDraw(canvas)
                val w = width.toFloat()
                val h = height.toFloat()
                val pad = dpF(6f)
                ringBounds.set(pad, pad, w - pad, h - pad)

                val ringColor = if (isStudySelected) themeCoordinator.primaryColor else themeCoordinator.secondaryColor

                trackPaint.color = tintedColor(ringColor, 40)
                canvas.drawOval(ringBounds, trackPaint)

                progressPaint.color = ringColor
                canvas.drawArc(ringBounds, -90f, 260f, false, progressPaint)

                timeTextPaint.color = themeCoordinator.textColor
                timeTextPaint.textSize = dpF(14.5f)
                timeTextPaint.typeface = FontStyleManager.getTypeface(host, FontStyleManager.getSelectedFontId(host))
                val textY = (h / 2f) + dpF(1.5f)
                canvas.drawText(if (isStudySelected) "25:00" else "05:00", w / 2f, textY, timeTextPaint)

                tagTextPaint.color = tintedColor(themeCoordinator.textColor, 150)
                canvas.drawText(if (isStudySelected) "FOCUS" else "BREAK", w / 2f, textY + dpF(11.5f), tagTextPaint)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84)).apply {
                rightMargin = dp(16)
            }
        }
        heroContent.addView(liveRingView)

        val heroInfoCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val liveBadgeRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(5))
        }
        liveBadgeRow.addView(View(host).apply {
            layoutParams = LinearLayout.LayoutParams(dp(7), dp(7)).apply {
                rightMargin = dp(6)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#10B981"))
            }
        })
        liveBadgeRow.addView(TextView(host).apply {
            text = "LIVE PREVIEW"
            textSize = 11.5f
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(tintedColor(themeCoordinator.textColor, 175))
        })
        heroInfoCol.addView(liveBadgeRow)

        heroInfoCol.addView(TextView(host).apply {
            val modeStr = if (themeCoordinator.activeBgMode == "LIGHT") "Light" else "Dark (OLED)"
            val styleStr = if (themeCoordinator.isGlassStyle()) "Glass" else "Flat"
            text = "$modeStr \u2022 $styleStr"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
        })

        val colorPillsRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(7), 0, 0)
        }

        val studyPillDot = View(host).apply {
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(5) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(themeCoordinator.primaryColor)
            }
        }
        val studyPillTxt = TextView(host).apply {
            text = "Study"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.primaryColor)
        }
        val studyPill = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 60), 10f)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                rightMargin = dp(8)
            }
            addView(studyPillDot)
            addView(studyPillTxt)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (!isStudySelected) {
                    HapticFeedbackHelper.performMicroHaptic(host, it)
                    isStudySelected = true
                    updateHeroRingAndPills?.invoke()
                    updateRingSegmentPills?.invoke()
                    updateColorStudioDisplays?.invoke()
                }
            }
        }

        val breakPillDot = View(host).apply {
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(5) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(themeCoordinator.secondaryColor)
            }
        }
        val breakPillTxt = TextView(host).apply {
            text = "Break"
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.secondaryColor)
        }
        val breakPill = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.secondaryColor, 30), 10f)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            addView(breakPillDot)
            addView(breakPillTxt)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (isStudySelected) {
                    HapticFeedbackHelper.performMicroHaptic(host, it)
                    isStudySelected = false
                    updateHeroRingAndPills?.invoke()
                    updateRingSegmentPills?.invoke()
                    updateColorStudioDisplays?.invoke()
                }
            }
        }
        colorPillsRow.addView(studyPill)
        colorPillsRow.addView(breakPill)
        heroInfoCol.addView(colorPillsRow)

        heroContent.addView(heroInfoCol)
        heroPreviewCard.addView(heroContent)
        layout.addView(heroPreviewCard)

        updateHeroRingAndPills = {
            liveRingView.invalidate()
            (studyPillDot.background as? GradientDrawable)?.setColor(themeCoordinator.primaryColor)
            studyPillTxt.setTextColor(themeCoordinator.primaryColor)
            studyPill.background = if (isStudySelected) {
                themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 10f)
            } else {
                themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 35), 10f)
            }

            (breakPillDot.background as? GradientDrawable)?.setColor(themeCoordinator.secondaryColor)
            breakPillTxt.setTextColor(themeCoordinator.secondaryColor)
            breakPill.background = if (!isStudySelected) {
                themeCoordinator.createGlassChip(themeCoordinator.secondaryColor, 10f)
            } else {
                themeCoordinator.createGlassChip(tintedColor(themeCoordinator.secondaryColor, 35), 10f)
            }
        }

        layout.addView(ui.createSectionLabel("BACKGROUND & CARD STYLE"))
        val bgAndStyleCard = ui.createSettingsCard()
        val bgAndStyleContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        bgAndStyleContainer.addView(TextView(host).apply {
            text = "Background"
            textSize = 12f
            letterSpacing = 0.04f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(tintedColor(themeCoordinator.textColor, 180))
            setPadding(dp(2), 0, 0, dp(8))
        })

        val followSystem = sharedPrefs.getBoolean("follow_system_theme", false)
        val followSystemSwitch = SwitchMaterial(host).apply {
            isChecked = followSystem
            setOnCheckedChangeListener { _, isChecked ->
                HapticFeedbackHelper.performMicroHaptic(host, this)
                SettingsPanelBuilder.pendingSettingsScrollY = settingsScrollView.scrollY
                host.tabPageCache.clear()
                sharedPrefs.edit().putBoolean("follow_system_theme", isChecked).apply()
                themeCoordinator.applyThemeCoordinates()
                host.navigateToPanel(AppPanel.SETTINGS)
            }
        }
        bgAndStyleContainer.addView(
            ui.createSettingsRow(
                "",
                "Follow System Theme",
                "Automatically match device Dark / Light mode",
                followSystemSwitch
            ).apply {
                setPadding(dp(2), 0, 0, dp(10))
            }
        )

        val activeMode = themeCoordinator.activeBgMode
        data class BgOption(val key: String, val name: String, val surfaceColor: Int, val isSelected: Boolean)
        val bgOptions = listOf(
            BgOption("OLED", "Dark (OLED)", 0xFF000000.toInt(), activeMode != "LIGHT"),
            BgOption("LIGHT", "Light", 0xFFF8FAFC.toInt(), activeMode == "LIGHT")
        )
        val bgTilesRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        for ((i, opt) in bgOptions.withIndex()) {
            val tile = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(10), dp(8), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (i > 0) leftMargin = dp(8)
                }
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(opt.surfaceColor)
                    if (opt.isSelected) {
                        setStroke(dp(2), themeCoordinator.primaryColor)
                    } else {
                        setStroke(dp(1), if (opt.key == "LIGHT") 0xFFCBD5E1.toInt() else 0x2EFFFFFF)
                    }
                }
                isClickable = true
                isFocusable = true
            }

            tile.addView(View(host).apply {
                layoutParams = LinearLayout.LayoutParams(dp(13), dp(13)).apply {
                    rightMargin = dp(7)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    if (opt.key == "LIGHT") {
                        setColor(0xFFFFFFFF.toInt())
                        setStroke(dpF(1.2f).toInt(), 0xFF94A3B8.toInt())
                    } else {
                        setColor(0xFF121212.toInt())
                        setStroke(dpF(1.2f).toInt(), 0x33FFFFFF)
                    }
                }
            })

            tile.addView(TextView(host).apply {
                text = opt.name
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (opt.key == "LIGHT") 0xFF0F172A.toInt() else 0xFFFFFFFF.toInt())
            })

            tile.setOnClickListener {
                HapticFeedbackHelper.performMicroHaptic(host, it)
                SettingsPanelBuilder.pendingSettingsScrollY = settingsScrollView.scrollY
                host.tabPageCache.clear()
                sharedPrefs.edit()
                    .putBoolean("follow_system_theme", false)
                    .putString("activeBgMode", opt.key)
                    .apply()
                themeCoordinator.applyThemeCoordinates()
                host.navigateToPanel(AppPanel.SETTINGS)
            }
            bgTilesRow.addView(tile)
        }
        bgAndStyleContainer.addView(bgTilesRow)

        bgAndStyleContainer.addView(View(host).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                setMargins(0, dp(14), 0, dp(12))
            }
            setBackgroundColor(tintedColor(themeCoordinator.textColor, 25))
        })

        bgAndStyleContainer.addView(TextView(host).apply {
            text = "Card Style"
            textSize = 12f
            letterSpacing = 0.04f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(tintedColor(themeCoordinator.textColor, 180))
            setPadding(dp(2), 0, 0, dp(8))
        })

        val isGlass = themeCoordinator.isGlassStyle()
        val styleRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val styleOptions = listOf(
            Pair("GLASS", "\u2726 Glass"),
            Pair("CLASSIC", "\u25A0 Flat")
        )
        for ((idx, sOpt) in styleOptions.withIndex()) {
            val isSelected = (sOpt.first == "GLASS" && isGlass) || (sOpt.first == "CLASSIC" && !isGlass)
            styleRow.addView(TextView(host).apply {
                text = sOpt.second
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) leftMargin = dp(8)
                }
                if (isSelected) {
                    setTextColor(themeCoordinator.primaryColor)
                    background = themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 12f)
                } else {
                    setTextColor(themeCoordinator.textColor)
                    background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 12f)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    HapticFeedbackHelper.performMicroHaptic(host, it)
                    SettingsPanelBuilder.pendingSettingsScrollY = settingsScrollView.scrollY
                    host.tabPageCache.clear()
                    sharedPrefs.edit().putString("ui_style", sOpt.first).apply()
                    themeCoordinator.applyThemeCoordinates()
                    host.navigateToPanel(AppPanel.SETTINGS)
                }
            })
        }
        bgAndStyleContainer.addView(styleRow)
        bgAndStyleCard.addView(bgAndStyleContainer)
        layout.addView(bgAndStyleCard)

        val colorHeader = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(18), dp(6), dp(8))
        }
        colorHeader.addView(TextView(host).apply {
            text = "THEME COLORS"
            textSize = 12f
            letterSpacing = 0.12f
            setTextColor(themeCoordinator.primaryColor)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        colorHeader.addView(TextView(host).apply {
            text = "\uD83C\uDFB2 Shuffle Colors"
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = themeCoordinator.createButtonBackground(themeCoordinator.primaryColor)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            setOnClickListener { v ->
                val focusList = ThemeCoordinator.SOFT_FOCUS_PALETTE
                val breakList = ThemeCoordinator.SOFT_BREAK_PALETTE
                val randomFocusHex = focusList.random()
                var randomBreakHex = breakList.random()
                while (randomBreakHex.equals(randomFocusHex, ignoreCase = true) && breakList.size > 1) {
                    randomBreakHex = breakList.random()
                }
                val newFocus = Color.parseColor(randomFocusHex)
                val newBreak = Color.parseColor(randomBreakHex)

                val hsvFocus = FloatArray(3)
                val hsvBreak = FloatArray(3)
                Color.colorToHSV(newFocus, hsvFocus)
                Color.colorToHSV(newBreak, hsvBreak)

                sharedPrefs.edit()
                    .putInt("customPrimary", newFocus)
                    .putInt("customSecondary", newBreak)
                    .putInt("customHue", hsvFocus[0].toInt())
                    .putInt("customSecondaryHue", hsvBreak[0].toInt())
                    .apply()

                themeCoordinator.primaryColor = newFocus
                themeCoordinator.secondaryColor = newBreak
                host.updateVisualStyles()
                host.tabPageCache.clear()

                HapticFeedbackHelper.performMicroHaptic(host, v)
                updateRingSegmentPills?.invoke()
                updateColorStudioDisplays?.invoke()
                updateHeroRingAndPills?.invoke()
                AppToast.show(host, "Fresh theme colors applied!")
            }
        })
        layout.addView(colorHeader)

        val colorStudioCard = ui.createSettingsCard()
        val studioContainer = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(16))
        }

        val ringSegmentRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(14))
        }
        val studyTabPill = TextView(host)
        val breakTabPill = TextView(host)

        updateRingSegmentPills = {
            studyTabPill.apply {
                text = "\u23F1\uFE0F Study Ring"
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (isStudySelected) themeCoordinator.primaryColor else themeCoordinator.textColor)
                background = if (isStudySelected) {
                    themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 12f)
                } else {
                    themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 12f)
                }
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = dp(6)
                }
            }
            breakTabPill.apply {
                text = "\u2615 Break Ring"
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(if (!isStudySelected) themeCoordinator.secondaryColor else themeCoordinator.textColor)
                background = if (!isStudySelected) {
                    themeCoordinator.createGlassChip(themeCoordinator.secondaryColor, 12f)
                } else {
                    themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 20), 12f)
                }
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    leftMargin = dp(6)
                }
            }
        }
        updateRingSegmentPills?.invoke()
        ringSegmentRow.addView(studyTabPill)
        ringSegmentRow.addView(breakTabPill)
        studioContainer.addView(ringSegmentRow)

        val colorDetailRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(14))
        }
        val colorPreviewCircle = View(host).apply {
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                rightMargin = dp(12)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(themeCoordinator.primaryColor)
                setStroke(dp(2), Color.argb(120, 255, 255, 255))
            }
        }
        colorDetailRow.addView(colorPreviewCircle)

        val colorTextCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val colorTitleView = TextView(host).apply {
            text = "Study Focus Color"
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
        }
        val colorSubView = TextView(host).apply {
            val hex = String.format("#%06X", 0xFFFFFF and themeCoordinator.primaryColor)
            text = "Highlights study timer ring & primary buttons \u2022 $hex"
            textSize = 11.5f
            alpha = 0.65f
            setTextColor(themeCoordinator.textColor)
            setPadding(0, dp(2), 0, 0)
        }
        colorTextCol.addView(colorTitleView)
        colorTextCol.addView(colorSubView)
        colorDetailRow.addView(colorTextCol)
        studioContainer.addView(colorDetailRow)

        val swatchesScroll = HorizontalScrollView(host).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 0, 0, dp(12))
        }
        val swatchesContainer = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val swatchViewsList = ArrayList<View>()
        val hueSlider = android.widget.SeekBar(host)
        val hueReadout = TextView(host)

        updateColorStudioDisplays = {
            val targetColor = if (isStudySelected) themeCoordinator.primaryColor else themeCoordinator.secondaryColor
            val targetHex = String.format("#%06X", 0xFFFFFF and targetColor)
            (colorPreviewCircle.background as? GradientDrawable)?.setColor(targetColor)

            if (isStudySelected) {
                colorTitleView.text = "Study Focus Color"
                colorSubView.text = "Highlights study timer ring & primary buttons \u2022 $targetHex"
            } else {
                colorTitleView.text = "Break Rest Color"
                colorSubView.text = "Highlights rest timers & break status badges \u2022 $targetHex"
            }

            val paletteNow = if (isStudySelected) ThemeCoordinator.SOFT_FOCUS_PALETTE else ThemeCoordinator.SOFT_BREAK_PALETTE
            for ((idx, sv) in swatchViewsList.withIndex()) {
                if (idx < paletteNow.size) {
                    val hex = paletteNow[idx]
                    val sColor = Color.parseColor(hex)
                    val isMatch = targetHex.equals(hex, ignoreCase = true)
                    sv.background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(sColor)
                        setStroke(dp(if (isMatch) 3 else 1), if (isMatch) Color.WHITE else 0x33FFFFFF)
                    }
                }
            }

            val targetHsv = FloatArray(3)
            Color.colorToHSV(targetColor, targetHsv)
            hueSlider.progress = targetHsv[0].toInt()
            hueReadout.text = "${targetHsv[0].toInt()}\u00B0"
        }

        val currentPalette = ThemeCoordinator.SOFT_FOCUS_PALETTE
        for (hex in currentPalette) {
            val sColor = Color.parseColor(hex)
            val sv = View(host).apply {
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    rightMargin = dp(9)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(sColor)
                    val isMatch = String.format("#%06X", 0xFFFFFF and themeCoordinator.primaryColor).equals(hex, ignoreCase = true)
                    setStroke(dp(if (isMatch) 3 else 1), if (isMatch) Color.WHITE else 0x33FFFFFF)
                }
                setOnClickListener {
                    HapticFeedbackHelper.performMicroHaptic(host, it)
                    val paletteNow = if (isStudySelected) ThemeCoordinator.SOFT_FOCUS_PALETTE else ThemeCoordinator.SOFT_BREAK_PALETTE
                    val clickedHex = paletteNow[swatchViewsList.indexOf(this)]
                    val pickedColor = Color.parseColor(clickedHex)
                    if (isStudySelected) {
                        themeCoordinator.primaryColor = pickedColor
                        sharedPrefs.edit().putInt("customPrimary", pickedColor).apply()
                    } else {
                        themeCoordinator.secondaryColor = pickedColor
                        sharedPrefs.edit().putInt("customSecondary", pickedColor).apply()
                    }
                    host.updateVisualStyles()
                    host.tabPageCache.clear()
                    updateColorStudioDisplays?.invoke()
                    updateHeroRingAndPills?.invoke()
                }
            }
            swatchViewsList.add(sv)
            swatchesContainer.addView(sv)
        }
        swatchesScroll.addView(swatchesContainer)
        studioContainer.addView(swatchesScroll)

        val hueHeaderRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(6))
        }
        hueHeaderRow.addView(TextView(host).apply {
            text = "Fine-Tune Color Shade"
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(tintedColor(themeCoordinator.textColor, 180))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        hueReadout.apply {
            val hsv = FloatArray(3)
            Color.colorToHSV(themeCoordinator.primaryColor, hsv)
            text = "${hsv[0].toInt()}\u00B0"
            textSize = 12f
            setTextColor(themeCoordinator.textColor)
            alpha = 0.65f
        }
        hueHeaderRow.addView(hueReadout)
        studioContainer.addView(hueHeaderRow)

        val rainbowColors = intArrayOf(
            Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED
        )
        val rainbowTrack = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, rainbowColors).apply {
            cornerRadius = dp(3).toFloat()
        }

        val sliderContainer = FrameLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32))
        }
        sliderContainer.addView(View(host).apply {
            background = rainbowTrack
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(5)).apply {
                gravity = Gravity.CENTER_VERTICAL
                setMargins(dp(12), 0, dp(12), 0)
            }
        })

        hueSlider.apply {
            max = 360
            val hsv = FloatArray(3)
            Color.colorToHSV(themeCoordinator.primaryColor, hsv)
            progress = hsv[0].toInt()
            progressDrawable = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            splitTrack = false
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
            val thumbDrawable = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setSize(dp(18), dp(18))
                setColor(themeCoordinator.primaryColor)
                setStroke(dp(2), Color.WHITE)
            }
            thumb = thumbDrawable

            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, progressVal: Int, fromUser: Boolean) {
                    if (fromUser) {
                        hueReadout.text = "${progressVal}\u00B0"
                        val currentHsv = FloatArray(3)
                        val baseColor = if (isStudySelected) themeCoordinator.primaryColor else themeCoordinator.secondaryColor
                        Color.colorToHSV(baseColor, currentHsv)
                        currentHsv[0] = progressVal.toFloat()
                        if (currentHsv[1] < 0.35f) currentHsv[1] = 0.65f
                        if (currentHsv[2] < 0.70f) currentHsv[2] = 0.95f
                        val chosenColor = Color.HSVToColor(currentHsv)

                        thumbDrawable.setColor(chosenColor)
                        (colorPreviewCircle.background as? GradientDrawable)?.setColor(chosenColor)

                        if (isStudySelected) {
                            themeCoordinator.primaryColor = chosenColor
                            sharedPrefs.edit().putInt("customPrimary", chosenColor).apply()
                        } else {
                            themeCoordinator.secondaryColor = chosenColor
                            sharedPrefs.edit().putInt("customSecondary", chosenColor).apply()
                        }
                        host.updateVisualStyles()
                        host.tabPageCache.clear()
                        updateHeroRingAndPills?.invoke()
                    }
                }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {
                    updateColorStudioDisplays?.invoke()
                    updateHeroRingAndPills?.invoke()
                }
            })
        }
        sliderContainer.addView(hueSlider)
        studioContainer.addView(sliderContainer)

        studyTabPill.setOnClickListener {
            if (!isStudySelected) {
                HapticFeedbackHelper.performMicroHaptic(host, it)
                isStudySelected = true
                updateRingSegmentPills?.invoke()
                updateColorStudioDisplays?.invoke()
                updateHeroRingAndPills?.invoke()
            }
        }
        breakTabPill.setOnClickListener {
            if (isStudySelected) {
                HapticFeedbackHelper.performMicroHaptic(host, it)
                isStudySelected = false
                updateRingSegmentPills?.invoke()
                updateColorStudioDisplays?.invoke()
                updateHeroRingAndPills?.invoke()
            }
        }

        colorStudioCard.addView(studioContainer)
        layout.addView(colorStudioCard)

        layout.addView(ui.createSectionLabel("DISPLAY & WALLPAPER"))
        val displayCard = ui.createSettingsCard()

        val wallpaperType = WallpaperManager.getWallpaperType(host)

        val activePresetId = WallpaperManager.getActivePresetId(host)

        val currentTitle = when (wallpaperType) {
            WallpaperManager.TYPE_PRESET -> WallpaperManager.getPresetById(host, activePresetId)?.title ?: "Gradient Wallpaper"
            WallpaperManager.TYPE_STATIC -> "Custom Photo"
            WallpaperManager.TYPE_LIVE_AURORA -> "Aurora Wave (Live)"
            WallpaperManager.TYPE_LIVE_COSMIC -> "Cosmic Stars (Live)"
            WallpaperManager.TYPE_LIVE_LOFI_RAIN -> "Lofi Rain (Live)"
            WallpaperManager.TYPE_LIVE_VIDEO -> "Custom Video Loop"
            else -> "Solid Theme Background"
        }
        val isLiveWp = wallpaperType.startsWith("LIVE_") || wallpaperType == WallpaperManager.TYPE_LIVE_AURORA

        val wallpaperRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            isClickable = true
            isFocusable = true
        }

        val wpPreviewFrame = FrameLayout(host).apply {
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(10).toFloat())
                }
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0xFF1E293B.toInt())
                setStroke(dp(1), 0x33FFFFFF)
            }
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(42)).apply {
                rightMargin = dp(14)
            }
        }

        val wpImg = ImageView(host).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        when (wallpaperType) {
            WallpaperManager.TYPE_PRESET -> {
                val preset = WallpaperManager.getPresetById(host, activePresetId)
                val thumb = if (preset != null) WallpaperManager.loadPresetThumbnail(host, preset) else null
                if (thumb != null) wpImg.setImageBitmap(thumb) else wpImg.setBackgroundColor(0xFF1E293B.toInt())
            }
            WallpaperManager.TYPE_STATIC -> {
                val file = WallpaperManager.getCustomWallpaperFile(host)
                if (file.exists()) {
                    val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 }
                    val bm = android.graphics.BitmapFactory.decodeFile(file.absolutePath, opts)
                    if (bm != null) wpImg.setImageBitmap(bm)
                }
            }
            WallpaperManager.TYPE_LIVE_AURORA,
            WallpaperManager.TYPE_LIVE_COSMIC,
            WallpaperManager.TYPE_LIVE_LOFI_RAIN,
            WallpaperManager.TYPE_LIVE_VIDEO -> {
                val liveThumb = WallpaperManager.getLiveWallpaperThumbnail(host, wallpaperType)
                if (liveThumb != null) {
                    wpImg.setImageBitmap(liveThumb)
                } else {
                    val fallbackColor = when (wallpaperType) {
                        WallpaperManager.TYPE_LIVE_AURORA -> 0xFF065F46.toInt()
                        WallpaperManager.TYPE_LIVE_COSMIC -> 0xFF1E1B4B.toInt()
                        WallpaperManager.TYPE_LIVE_VIDEO -> 0xFF1E1E2E.toInt()
                        else -> 0xFF1E293B.toInt()
                    }
                    wpImg.setBackgroundColor(fallbackColor)
                }
            }
            else -> wpImg.setBackgroundColor(if (themeCoordinator.isDarkMode()) 0xFF121212.toInt() else 0xFFE2E8F0.toInt())
        }
        wpPreviewFrame.addView(wpImg)
        wallpaperRow.addView(wpPreviewFrame)

        val wpTextCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        wpTextCol.addView(TextView(host).apply {
            text = "Study Wallpaper"
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
        })
        wpTextCol.addView(TextView(host).apply {
            text = if (isLiveWp) "\u2728 Live Motion \u2022 $currentTitle" else "Active: $currentTitle"
            textSize = 12f
            setTextColor(tintedColor(themeCoordinator.textColor, 150))
            setPadding(0, dp(2), 0, 0)
        })
        wallpaperRow.addView(wpTextCol)

        wallpaperRow.addView(TextView(host).apply {
            text = "Change"
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.primaryColor)
            ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_chevron_right, themeCoordinator.primaryColor, sizeDp = 13, padDp = 2)
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 40), 10f)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        })

        wallpaperRow.setOnClickListener {
            HapticFeedbackHelper.performMicroHaptic(host, it)
            host.showWallpaperGalleryDialog()
        }
        displayCard.addView(wallpaperRow)
        displayCard.addView(ui.createDivider())

        val forceWhiteTimer = sharedPrefs.getBoolean("force_white_timer", false)
        val forceWhiteSwitch = SwitchMaterial(host).apply {
            isChecked = forceWhiteTimer
            setOnCheckedChangeListener { _, isChecked ->
                HapticFeedbackHelper.performMicroHaptic(host, this)
                sharedPrefs.edit().putBoolean("force_white_timer", isChecked).apply()
                host.tabPageCache.clear()
                host.updateVisualStyles()
            }
        }
        displayCard.addView(
            ui.createSettingsRow(
                "",
                "Force White Timer",
                "Keep timer digits white on dark wallpapers",
                forceWhiteSwitch
            )
        )
        displayCard.addView(ui.createDivider())

        val currentFontId = FontStyleManager.getSelectedFontId(host)
        val currentFontItem = FontStyleManager.FONT_OPTIONS.find { it.id == currentFontId } ?: FontStyleManager.FONT_OPTIONS[0]

        val fontBadge = TextView(host).apply {
            text = currentFontItem.displayName
            textSize = 12.5f
            typeface = FontStyleManager.getTypeface(host, currentFontItem.id)
            setTextColor(themeCoordinator.primaryColor)
            ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_chevron_right, themeCoordinator.primaryColor, sizeDp = 14, padDp = 2)
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 40), 12f)
            setPadding(dp(11), dp(5), dp(11), dp(5))
        }

        val fontRow = ui.createSettingsRow(
            "",
            "Timer & App Font",
            "Digits & headings: ${currentFontItem.displayName}",
            fontBadge
        )
        fontRow.setOnClickListener {
            HapticFeedbackHelper.performMicroHaptic(host, it)
            ui.builder.showFontSelectionDialog()
        }
        displayCard.addView(fontRow)
        displayCard.addView(ui.createDivider())

        val currentCountryIso = CountryDetector.detectCountryIso(host)
        val currentCountryName = CountryDetector.getCountryName(currentCountryIso)
        val isCountryCustom = CountryDetector.isUserOverrideActive(host)
        val themeCountryOverride = sharedPrefs.getString(CountryDetector.KEY_USER_OVERRIDE_COUNTRY_ISO, null)
        val countryDisplay = if (themeCountryOverride.equals("ALL", ignoreCase = true) ||
            themeCountryOverride.equals("GLOBAL", ignoreCase = true)
        ) {
            "Worldwide / Other"
        } else if (isCountryCustom) {
            currentCountryName
        } else {
            "$currentCountryName (Default)"
        }
        val countryBadge = TextView(host).apply {
            text = countryDisplay
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.primaryColor)
            ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_chevron_right, themeCoordinator.primaryColor, sizeDp = 14, padDp = 2)
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 40), 12f)
            setPadding(dp(11), dp(5), dp(11), dp(5))
        }
        val countryRow = ui.createSettingsRow(
            "",
            "Country & Region",
            countryDisplay,
            countryBadge
        )
        countryRow.setOnClickListener {
            HapticFeedbackHelper.performMicroHaptic(host, it)
            ui.builder.showCountryPickerDialog {
                AppAnalytics.onRegionUpdated(host)
                host.tabPageCache.clear()
                host.navigateToPanel(AppPanel.SETTINGS)
            }
        }
        displayCard.addView(countryRow)

        layout.addView(displayCard)
    }
}
