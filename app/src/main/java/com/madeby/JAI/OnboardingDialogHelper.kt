package com.madeby.JAI

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Premium Full-Screen FTUX Onboarding Wizard.
 * 
 * Clean white background and crisp obsidian/black typography,
 * minimal inputs (Name -> Focus Area -> Target & Timer Mode),
 * zero extra text and zero visual clutter (Anti-UI-Slop compliant).
 */
object OnboardingDialogHelper {

    fun showOnboardingIfNeeded(activity: MainActivity) {
        val prefs = activity.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("has_completed_onboarding_v2", false)) {
            return
        }

        val dialog = Dialog(activity, R.style.FullScreenOnboardingDialogTheme)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(false)

        val theme = activity.themeCoordinator
        val isDark = theme.isDarkMode()
        val canvasBg = if (isDark) 0xFF000000.toInt() else Color.WHITE
        val primary = theme.primaryColor

        val window = dialog.window
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        window?.setBackgroundDrawable(ColorDrawable(canvasBg))
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        // Ensure status bar & navigation bar icons match theme
        if (window != null) {
            window.statusBarColor = canvasBg
            window.navigationBarColor = canvasBg
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.isAppearanceLightStatusBars = !isDark
            insetsController.isAppearanceLightNavigationBars = !isDark
        }

        fun dp(v: Int): Int = activity.dp(v)

        // Adaptive Canvas & Typography
        val textPrimary = if (isDark) 0xFFFFFFFF.toInt() else 0xFF0F172A.toInt()
        val textSecondary = if (isDark) 0xFFCBD5E1.toInt() else 0xFF475569.toInt()
        val textMuted = if (isDark) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
        val tileBgNormal = if (isDark) 0xFF12141E.toInt() else 0xFFF8FAFC.toInt()
        val tileBorderNormal = if (isDark) 0xFF262A38.toInt() else 0xFFCBD5E1.toInt()
        val chipBgNormal = if (isDark) 0xFF181B26.toInt() else Color.WHITE
        val tileBgSelected = Color.argb(if (isDark) 38 else 22, Color.red(primary), Color.green(primary), Color.blue(primary))
        val tileBorderSelected = primary
        val onPrimaryText = ThemeCoordinator.getContrastColor(primary)

        var currentStep = 1
        var lastRenderedStep = 0
        var stepBeforeLogin = 3
        var skippedSetup = false
        var enteredName = ""
        var selectedFocus = "Competitive Exams"
        var expandedCategoryName: String? = null
        var justExpandedCategory: String? = null
        var dropdownScrollY = 0
        var selectedDailyHours = 4
        var selectedTimerMode = "COUNTDOWN"

        val easeOutInterpolator = android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f)
        fun animatorsEnabled(): Boolean {
            return try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    android.animation.ValueAnimator.areAnimatorsEnabled()
                } else {
                    android.provider.Settings.Global.getFloat(
                        activity.contentResolver,
                        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f
                    ) > 0f
                }
            } catch (_: Exception) {
                true
            }
        }

        // Root container with clean white background
        val rootLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(canvasBg)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Top App Bar / Progress Navigation Bar
        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Brand mark in top bar
        val brandRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val miniLogo = ImageView(activity).apply {
            setImageResource(R.drawable.ic_logo_transparent)
            setColorFilter(primary)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                setMargins(0, 0, dp(10), 0)
            }
            contentDescription = "StudyTimer Logo"
        }
        val brandName = TextView(activity).apply {
            text = "StudyTimer"
            textSize = 15f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(textPrimary)
            letterSpacing = -0.01f
        }
        brandRow.addView(miniLogo)
        brandRow.addView(brandName)

        val topRightRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val stepCounter = TextView(activity).apply {
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textSecondary)
            letterSpacing = 0.08f
        }

        var goToLoginStepFn: (() -> Unit)? = null
        var finalizeOnboardingFn: (() -> Unit)? = null

        val skipTopBtn = TextView(activity).apply {
            text = "Skip"
            contentDescription = "Skip onboarding"
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(primary)
            setPadding(dp(12), dp(6), dp(4), dp(6))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(windowToken, 0)
                goToLoginStepFn?.invoke()
            }
        }

        topRightRow.addView(stepCounter)
        topRightRow.addView(skipTopBtn)

        topBar.addView(brandRow)
        topBar.addView(topRightRow)

        // Progress line track (4 smooth pills)
        val progressTrack = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(24), dp(4), dp(24), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val stepPills = mutableListOf<View>()
        for (i in 1..4) {
            val pill = View(activity).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    setColor(if (i == 1) primary else 0xFFE2E8F0.toInt())
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(4), 1f).apply {
                    setMargins(if (i > 1) dp(8) else 0, 0, 0, 0)
                }
            }
            stepPills.add(pill)
            progressTrack.addView(pill)
        }

        fun updateProgress() {
            stepCounter.text = "STEP $currentStep OF 4"
            stepPills.forEachIndexed { index, pill ->
                val stepNum = index + 1
                (pill.background as? GradientDrawable)?.setColor(
                    if (stepNum <= currentStep) primary else 0xFFE2E8F0.toInt()
                )
            }
        }

        // Scrollable content area
        val scrollView = ScrollView(activity).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val contentContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(20))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        scrollView.addView(contentContainer)

        // Bottom Action Bar [ Back / Skip ] and [ Continue / Get Started ]
        val bottomBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(24))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        var renderCurrentStepFn: (() -> Unit)? = null

        val secondaryBtn = Button(activity).apply {
            text = "Back"
            contentDescription = "Onboarding back"
            isAllCaps = false
            textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(textSecondary)
            background = RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x18000000.toInt()),
                null,
                null
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(52)
            ).apply {
                setMargins(0, 0, dp(14), 0)
            }
            setOnClickListener {
                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(windowToken, 0)

                if (currentStep == 4) {
                    currentStep = stepBeforeLogin.coerceIn(1, 3)
                    renderCurrentStepFn?.invoke()
                } else if (currentStep > 1) {
                    currentStep--
                    renderCurrentStepFn?.invoke()
                }
            }
        }

        val primaryBtn = Button(activity).apply {
            text = "Continue"
            isAllCaps = false
            textSize = 15f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(0xFFFFFFFF.toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(primary)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f)
        }

        bottomBar.addView(secondaryBtn)
        bottomBar.addView(primaryBtn)

        fun createCardTile(
            emojiIcon: String,
            titleText: String,
            captionText: String,
            isSelected: Boolean,
            onClick: () -> Unit
        ): LinearLayout {
            return LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                isClickable = true
                isFocusable = true
                setPadding(dp(16), dp(14), dp(16), dp(14))

                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (isSelected) tileBgSelected else tileBgNormal)
                    setStroke(if (isSelected) dp(2) else dp(1), if (isSelected) tileBorderSelected else tileBorderNormal)
                }

                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(10))
                }

                val iconTv = TextView(activity).apply {
                    text = emojiIcon
                    textSize = 20f
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                        setMargins(0, 0, dp(12), 0)
                    }
                }

                val textCol = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val titleTv = TextView(activity).apply {
                    text = titleText
                    textSize = 15f
                    typeface = theme.getAppTypeface(isBold = isSelected)
                    setTextColor(textPrimary)
                }
                textCol.addView(titleTv)

                if (captionText.isNotBlank()) {
                    val capTv = TextView(activity).apply {
                        text = captionText
                        textSize = 12.5f
                        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                        setTextColor(if (isSelected) textPrimary else textSecondary)
                        setPadding(0, dp(2), 0, 0)
                    }
                    textCol.addView(capTv)
                }

                val indicator = View(activity).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        if (isSelected) {
                            setColor(primary)
                        } else {
                            setColor(Color.TRANSPARENT)
                            setStroke(dp(2), 0xFFCBD5E1.toInt())
                        }
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                        setMargins(dp(10), 0, 0, 0)
                    }
                }

                addView(iconTv)
                addView(textCol)
                addView(indicator)

                setOnClickListener { onClick() }
            }
        }

        fun renderStep() {
            val prevStep = lastRenderedStep
            val isStepChange = prevStep != 0 && prevStep != currentStep
            lastRenderedStep = currentStep
            updateProgress()
            scrollView.scrollTo(0, 0)
            contentContainer.animate().cancel()
            contentContainer.removeAllViews()

            secondaryBtn.visibility = if (currentStep > 1) View.VISIBLE else View.GONE
            secondaryBtn.text = "Back"
            skipTopBtn.visibility = if (currentStep < 4) View.VISIBLE else View.GONE
            primaryBtn.visibility = if (currentStep < 4) View.VISIBLE else View.GONE

            if (isStepChange) {
                contentContainer.alpha = 0f
                if (animatorsEnabled()) {
                    val dir = if (currentStep > prevStep) 1f else -1f
                    contentContainer.translationX = dir * dp(20).toFloat()
                    contentContainer.animate()
                        .alpha(1f)
                        .translationX(0f)
                        .setDuration(260L)
                        .setInterpolator(easeOutInterpolator)
                        .start()
                } else {
                    contentContainer.translationX = 0f
                    contentContainer.animate()
                        .alpha(1f)
                        .setDuration(150L)
                        .start()
                }
            } else {
                contentContainer.alpha = 1f
                contentContainer.translationX = 0f
            }

            when (currentStep) {
                1 -> {
                    // STEP 1: WELCOME & NAME (Clean, premium, no extra text)
                    val header = TextView(activity).apply {
                        text = "Welcome to StudyTimer"
                        textSize = 28f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(textPrimary)
                        letterSpacing = -0.02f
                    }
                    val subtitle = TextView(activity).apply {
                        text = "What should we call you?"
                        textSize = 16f
                        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                        setTextColor(textSecondary)
                        setPadding(0, dp(6), 0, dp(32))
                    }
                    contentContainer.addView(header)
                    contentContainer.addView(subtitle)

                    val nameInputBox = EditText(activity).apply {
                        tag = "name_input"
                        setText(enteredName)
                        hint = "Your name"
                        setHintTextColor(textMuted)
                        setTextColor(textPrimary)
                        textSize = 17f
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                        typeface = theme.getAppTypeface(isBold = false)
                        setSingleLine(true)
                        maxLines = 1
                        imeOptions = EditorInfo.IME_ACTION_DONE
                        setPadding(dp(18), dp(16), dp(18), dp(16))
                        background = GradientDrawable().apply {
                            cornerRadius = dp(16).toFloat()
                            setColor(tileBgNormal)
                            setStroke(dp(1), tileBorderNormal)
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(56)
                        )
                        addTextChangedListener(object : android.text.TextWatcher {
                            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                            override fun afterTextChanged(s: android.text.Editable?) {
                                enteredName = s?.toString()?.trim() ?: ""
                            }
                        })
                        setOnFocusChangeListener { _, hasFocus ->
                            (background as? GradientDrawable)?.apply {
                                setStroke(if (hasFocus) dp(2) else dp(1), if (hasFocus) primary else tileBorderNormal)
                                setColor(if (hasFocus) chipBgNormal else tileBgNormal)
                            }
                        }
                        setOnEditorActionListener { _, actionId, _ ->
                            if (actionId == EditorInfo.IME_ACTION_DONE) {
                                enteredName = text.toString().trim()
                                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                                imm?.hideSoftInputFromWindow(windowToken, 0)
                                clearFocus()
                                true
                            } else false
                        }
                    }
                    contentContainer.addView(nameInputBox)

                    primaryBtn.text = "Continue →"
                }
                2 -> {
                    // STEP 2: FOCUS AREA
                    val header = TextView(activity).apply {
                        text = "What is your main focus?"
                        textSize = 26f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(textPrimary)
                        letterSpacing = -0.02f
                    }
                    val subtitle = TextView(activity).apply {
                        text = "Choose a category and pick your specific exam or track."
                        textSize = 15f
                        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                        setTextColor(textSecondary)
                        setPadding(0, dp(6), 0, dp(20))
                    }
                    contentContainer.addView(header)
                    contentContainer.addView(subtitle)

                    for (cat in ExamCatalog.categories) {
                        val isDirectSelected = cat.name.equals(selectedFocus, ignoreCase = true)
                        val selectedSubInCat = cat.subGroups.flatMap { it.second }.firstOrNull {
                            it.equals(selectedFocus, ignoreCase = true)
                        }
                        val isSelected = selectedSubInCat != null || (isDirectSelected && cat.subGroups.isEmpty())
                        val isExpanded = (expandedCategoryName == cat.name)

                        // Single card container with neutral border & surface (no colored shade/border)
                        val cardContainer = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(16), dp(14), dp(16), dp(14))
                            background = GradientDrawable().apply {
                                cornerRadius = dp(16).toFloat()
                                setColor(tileBgNormal)
                                setStroke(dp(1), tileBorderNormal)
                            }
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply {
                                setMargins(0, 0, 0, dp(10))
                            }
                        }

                        val topRow = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                if (cat.subGroups.isEmpty()) {
                                    selectedFocus = cat.name
                                    expandedCategoryName = null
                                    renderStep()
                                } else {
                                    val nextExpanded = if (expandedCategoryName == cat.name) null else cat.name
                                    dropdownScrollY = 0
                                    expandedCategoryName = nextExpanded
                                    justExpandedCategory = nextExpanded
                                    renderStep()
                                    justExpandedCategory = null
                                }
                            }
                        }

                        val iconTv = TextView(activity).apply {
                            text = cat.emoji
                            textSize = 20f
                            gravity = Gravity.CENTER
                            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                                setMargins(0, 0, dp(12), 0)
                            }
                        }

                        val textCol = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        }

                        val titleTv = TextView(activity).apply {
                            text = cat.name
                            textSize = 15f
                            typeface = theme.getAppTypeface(isBold = isSelected)
                            setTextColor(textPrimary)
                        }
                        textCol.addView(titleTv)

                        val capTv = TextView(activity).apply {
                            text = if (selectedSubInCat != null) "Selected: $selectedSubInCat" else cat.description
                            textSize = 12.5f
                            typeface = Typeface.create("sans-serif", if (selectedSubInCat != null) Typeface.BOLD else Typeface.NORMAL)
                            setTextColor(if (selectedSubInCat != null) primary else if (isSelected) textPrimary else textSecondary)
                            setPadding(0, dp(2), 0, 0)
                        }
                        textCol.addView(capTv)

                        val chevronIv = ThemeCoordinator.createIconView(
                            activity,
                            R.drawable.ic_chevron_down,
                            if (isSelected) primary else textSecondary,
                            sizeDp = 18
                        ).apply {
                            rotation = if (isExpanded) 180f else 0f
                            (layoutParams as? LinearLayout.LayoutParams)?.apply {
                                marginStart = dp(6)
                                marginEnd = dp(4)
                            }
                        }

                        val indicator = View(activity).apply {
                            background = GradientDrawable().apply {
                                shape = GradientDrawable.OVAL
                                if (isSelected) {
                                    setColor(primary)
                                } else {
                                    setColor(Color.TRANSPARENT)
                                    setStroke(dp(2), 0xFFCBD5E1.toInt())
                                }
                            }
                            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                                setMargins(dp(6), 0, 0, 0)
                            }
                        }

                        topRow.addView(iconTv)
                        topRow.addView(textCol)
                        if (cat.subGroups.isNotEmpty()) topRow.addView(chevronIv)
                        topRow.addView(indicator)
                        cardContainer.addView(topRow)

                        if (isExpanded && cat.subGroups.isNotEmpty()) {
                            val divider = View(activity).apply {
                                setBackgroundColor(0xFFE2E8F0.toInt())
                                layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    1
                                ).apply {
                                    setMargins(0, dp(12), 0, dp(10))
                                }
                            }
                            cardContainer.addView(divider)

                            val maxDropdownHeight = dp(195)
                            val dropdownScroll = object : ScrollView(activity) {
                                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                                    val capped = View.MeasureSpec.makeMeasureSpec(maxDropdownHeight, View.MeasureSpec.AT_MOST)
                                    super.onMeasure(widthMeasureSpec, capped)
                                }
                            }.apply {
                                isVerticalScrollBarEnabled = true
                                isNestedScrollingEnabled = true
                                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                                setOnTouchListener { v, event ->
                                    if (event.action == android.view.MotionEvent.ACTION_DOWN || event.action == android.view.MotionEvent.ACTION_MOVE) {
                                        v.parent?.requestDisallowInterceptTouchEvent(true)
                                    }
                                    false
                                }
                                layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                                )
                            }

                            val subMenuContainer = LinearLayout(activity).apply {
                                orientation = LinearLayout.VERTICAL
                                layoutParams = FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    FrameLayout.LayoutParams.WRAP_CONTENT
                                )
                                if (justExpandedCategory == cat.name) {
                                    alpha = 0f
                                    animate()
                                        .alpha(1f)
                                        .setDuration(if (animatorsEnabled()) 180L else 120L)
                                        .setInterpolator(easeOutInterpolator)
                                        .start()
                                }
                            }

                            val examChips = mutableListOf<Pair<String, TextView>>()
                            for ((groupTitle, exams) in cat.subGroups) {
                                val groupHeader = TextView(activity).apply {
                                    text = groupTitle.uppercase(java.util.Locale.US)
                                    textSize = 10.5f
                                    letterSpacing = 0.06f
                                    typeface = theme.getAppTypeface(isBold = true)
                                    setTextColor(textSecondary)
                                    setPadding(0, dp(4), 0, dp(6))
                                }
                                subMenuContainer.addView(groupHeader)

                                // Wrap chips into rows of 2 for clean dropdown layout inside the card
                                var currentRow: LinearLayout? = null
                                for (i in exams.indices) {
                                    if (i % 2 == 0) {
                                        currentRow = LinearLayout(activity).apply {
                                            orientation = LinearLayout.HORIZONTAL
                                            layoutParams = LinearLayout.LayoutParams(
                                                LinearLayout.LayoutParams.MATCH_PARENT,
                                                LinearLayout.LayoutParams.WRAP_CONTENT
                                            ).apply {
                                                setMargins(0, 0, 0, dp(6))
                                            }
                                        }
                                        subMenuContainer.addView(currentRow)
                                    }
                                    val examName = exams[i]
                                    val isExamSel = examName.equals(selectedFocus, ignoreCase = true)
                                    val chip = TextView(activity).apply {
                                        text = examName
                                        textSize = 12f
                                        typeface = theme.getAppTypeface(isBold = isExamSel)
                                        setTextColor(if (isExamSel) onPrimaryText else textPrimary)
                                        gravity = Gravity.CENTER
                                        maxLines = 2
                                        ellipsize = android.text.TextUtils.TruncateAt.END
                                        setPadding(dp(10), dp(8), dp(10), dp(8))
                                        background = GradientDrawable().apply {
                                            cornerRadius = dp(8).toFloat()
                                            setColor(if (isExamSel) primary else chipBgNormal)
                                            setStroke(dp(1), if (isExamSel) primary else tileBorderNormal)
                                        }
                                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                                            if (i % 2 == 0) marginEnd = dp(6)
                                        }
                                        setOnClickListener {
                                            selectedFocus = examName
                                            for ((name, c) in examChips) {
                                                val sel = name.equals(selectedFocus, ignoreCase = true)
                                                c.typeface = theme.getAppTypeface(isBold = sel)
                                                c.setTextColor(if (sel) onPrimaryText else textPrimary)
                                                (c.background as? GradientDrawable)?.apply {
                                                    setColor(if (sel) primary else chipBgNormal)
                                                    setStroke(dp(1), if (sel) primary else tileBorderNormal)
                                                }
                                            }
                                            titleTv.typeface = theme.getAppTypeface(isBold = true)
                                            capTv.text = "Selected: $examName"
                                            capTv.typeface = Typeface.create("sans-serif", Typeface.BOLD)
                                            capTv.setTextColor(primary)
                                            chevronIv.setColorFilter(primary)
                                            (indicator.background as? GradientDrawable)?.apply {
                                                setColor(primary)
                                                setStroke(0, Color.TRANSPARENT)
                                            }
                                        }
                                    }
                                    examChips.add(examName to chip)
                                    currentRow?.addView(chip)
                                    if (i == exams.lastIndex && exams.size % 2 == 1) {
                                        currentRow?.addView(View(activity).apply {
                                            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                                        })
                                    }
                                }
                            }
                            dropdownScroll.addView(subMenuContainer)
                            if (dropdownScrollY > 0) {
                                val targetY = dropdownScrollY
                                dropdownScroll.post { dropdownScroll.scrollTo(0, targetY) }
                            }
                            cardContainer.addView(dropdownScroll)
                        }

                        contentContainer.addView(cardContainer)
                    }

                    primaryBtn.text = "Continue →"
                }
                3 -> {
                    // STEP 3: COMMITMENT & TIMER STYLE
                    val header = TextView(activity).apply {
                        text = "Target & Timer Style"
                        textSize = 26f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(textPrimary)
                        letterSpacing = -0.02f
                    }
                    val subtitle = TextView(activity).apply {
                        text = "Set your daily target and default timer mode."
                        textSize = 15f
                        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                        setTextColor(textSecondary)
                        setPadding(0, dp(6), 0, dp(20))
                    }
                    contentContainer.addView(header)
                    contentContainer.addView(subtitle)

                    // Daily Target Selector
                    val goalSectionHeader = TextView(activity).apply {
                        text = "Daily Study Target"
                        isAllCaps = true
                        textSize = 12f
                        letterSpacing = 0.08f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(primary)
                        setPadding(0, 0, 0, dp(10))
                    }
                    contentContainer.addView(goalSectionHeader)

                    val targetHoursRow = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, 0, 0, dp(24))
                        }
                    }

                    val targets = listOf(
                        1 to "1h",
                        2 to "2h",
                        4 to "4h",
                        6 to "6h",
                        8 to "8h"
                    )

                    for ((hrs, label) in targets) {
                        val isSelected = (hrs == selectedDailyHours)
                        val chip = Button(activity).apply {
                            text = label
                            isAllCaps = false
                            textSize = 14.5f
                            typeface = theme.getAppTypeface(isBold = isSelected)
                            setTextColor(if (isSelected) onPrimaryText else textSecondary)
                            background = GradientDrawable().apply {
                                cornerRadius = dp(14).toFloat()
                                if (isSelected) {
                                    setColor(primary)
                                } else {
                                    setColor(tileBgNormal)
                                    setStroke(dp(1), tileBorderNormal)
                                }
                            }
                            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                                setMargins(dp(3), 0, dp(3), 0)
                            }
                            setOnClickListener {
                                selectedDailyHours = hrs
                                renderStep()
                            }
                        }
                        targetHoursRow.addView(chip)
                    }
                    contentContainer.addView(targetHoursRow)

                    // Timer Mode Selector
                    val timerSectionHeader = TextView(activity).apply {
                        text = "DEFAULT TIMER MODE"
                        textSize = 11.5f
                        letterSpacing = 0.08f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(primary)
                        setPadding(0, 0, 0, dp(10))
                    }
                    contentContainer.addView(timerSectionHeader)

                    val timerModes = listOf(
                        Triple(
                            "COUNTDOWN",
                            "⏱️",
                            Pair("Pomodoro Technique (25/5)", "Structured focus intervals with automatic resting breaks")
                        ),
                        Triple(
                            "STOPWATCH",
                            "⏳",
                            Pair("Stopwatch (Count-Up)", "Continuous flow timer for open-ended deep sessions")
                        )
                    )

                    for ((modeKey, emoji, pair) in timerModes) {
                        val (title, desc) = pair
                        val isSelected = (modeKey == selectedTimerMode)
                        val tile = createCardTile(emoji, title, desc, isSelected) {
                            selectedTimerMode = modeKey
                            renderStep()
                        }
                        contentContainer.addView(tile)
                    }

                    primaryBtn.text = "Continue →"
                }
                4 -> {
                    // STEP 4: SAVE & SYNC (Google Login vs Guest Local)
                    val header = TextView(activity).apply {
                        text = "Never lose your study time"
                        textSize = 26f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(textPrimary)
                        letterSpacing = -0.02f
                    }
                    val subtitle = TextView(activity).apply {
                        text = "Sign in with Google to back up your sessions, streaks, and goals across devices — or keep everything stored locally on this device."
                        textSize = 14.5f
                        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                        setTextColor(textSecondary)
                        setLineSpacing(dp(3).toFloat(), 1f)
                        setPadding(0, dp(8), 0, dp(22))
                    }
                    contentContainer.addView(header)
                    contentContainer.addView(subtitle)

                    // Value proposition card
                    val benefitsCard = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(18), dp(16), dp(18), dp(16))
                        background = GradientDrawable().apply {
                            cornerRadius = dp(18).toFloat()
                            setColor(tileBgNormal)
                            setStroke(dp(1), tileBorderNormal)
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, 0, 0, dp(24))
                        }
                    }

                    val benefits = listOf(
                        "☁️" to ("Automatic Cloud Backup" to "Restore your study history anytime you switch phones or reinstall"),
                        "🏆" to ("Leaderboard & Streaks" to "Sync your verified focus hours and compete with peers"),
                        "⚡" to ("Instant Setup" to "Your selected goal and timer style stay ready right away")
                    )

                    benefits.forEachIndexed { idx, (icon, pair) ->
                        val row = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            if (idx > 0) setPadding(0, dp(14), 0, 0)
                        }
                        val iconTv = TextView(activity).apply {
                            text = icon
                            textSize = 20f
                            gravity = Gravity.CENTER
                            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                                setMargins(0, 0, dp(12), 0)
                            }
                        }
                        val col = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        }
                        col.addView(TextView(activity).apply {
                            text = pair.first
                            textSize = 14.5f
                            typeface = theme.getAppTypeface(isBold = true)
                            setTextColor(textPrimary)
                        })
                        col.addView(TextView(activity).apply {
                            text = pair.second
                            textSize = 12.5f
                            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                            setTextColor(textSecondary)
                            setPadding(0, dp(2), 0, 0)
                        })
                        row.addView(iconTv)
                        row.addView(col)
                        benefitsCard.addView(row)
                    }
                    contentContainer.addView(benefitsCard)

                    val googleBtn = Button(activity).apply {
                        text = "Continue with Google"
                        contentDescription = "Onboarding Google sign in"
                        isAllCaps = false
                        textSize = 15.5f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(onPrimaryText)
                        background = GradientDrawable().apply {
                            cornerRadius = dp(16).toFloat()
                            setColor(primary)
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(54)
                        ).apply {
                            setMargins(0, 0, 0, dp(12))
                        }
                    }

                    val guestBtn = Button(activity).apply {
                        text = "Continue as Guest (Keep Data Local)"
                        contentDescription = "Onboarding continue as guest"
                        isAllCaps = false
                        textSize = 14.5f
                        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                        setTextColor(textPrimary)
                        background = GradientDrawable().apply {
                            cornerRadius = dp(16).toFloat()
                            setColor(tileBgNormal)
                            setStroke(dp(1), tileBorderNormal)
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(52)
                        ).apply {
                            setMargins(0, 0, 0, dp(16))
                        }
                    }

                    val legalNotice = TextView(activity).apply {
                        textSize = 12f
                        setTextColor(textSecondary)
                        gravity = Gravity.CENTER
                        setPadding(dp(8), dp(4), dp(8), dp(8))
                        val fullText = "By continuing, you agree to our Terms of Service and Privacy Policy."
                        val spannable = SpannableStringBuilder(fullText)
                        fun linkSpan(label: String, url: String) {
                            val start = fullText.indexOf(label)
                            if (start >= 0) {
                                spannable.setSpan(object : ClickableSpan() {
                                    override fun onClick(widget: View) {
                                        try {
                                            androidx.browser.customtabs.CustomTabsIntent.Builder()
                                                .setShowTitle(true)
                                                .build()
                                                .launchUrl(activity, Uri.parse(url))
                                        } catch (_: Exception) {
                                            try {
                                                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            } catch (_: Exception) {
                                                AppToast.show(activity, "Could not open browser")
                                            }
                                        }
                                    }

                                    override fun updateDrawState(ds: TextPaint) {
                                        super.updateDrawState(ds)
                                        ds.color = primary
                                        ds.isUnderlineText = true
                                    }
                                }, start, start + label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                        }
                        linkSpan("Terms of Service", "https://studytimer.site/terms.html")
                        linkSpan("Privacy Policy", "https://studytimer.site/privacy.html")
                        text = spannable
                        movementMethod = LinkMovementMethod.getInstance()
                        highlightColor = Color.TRANSPARENT
                    }

                    googleBtn.setOnClickListener {
                        googleBtn.isEnabled = false
                        guestBtn.isEnabled = false
                        val keepConfig = !skippedSetup
                        if (keepConfig) {
                            // Keep user's selected timer & goal config locally; skip enteredName so Google/cloud name is used
                            val goalSecs = (selectedDailyHours * 3600L).coerceAtLeast(1800L)
                            GoalHistoryManager.setDailyGoal(activity, goalSecs)
                            val currentProfile = ProfileManager.getProfile(activity)
                            ProfileManager.saveProfile(
                                activity,
                                currentProfile.copy(
                                    targetExam = selectedFocus,
                                    dailyGoalMinutes = selectedDailyHours * 60,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            activity.timerMode = selectedTimerMode
                            val edit = prefs.edit()
                                .putString("user_target_focus", selectedFocus)
                                .putString("target_exam", selectedFocus)
                                .putString("timer_mode", selectedTimerMode)
                                .putString("timerMode", selectedTimerMode)
                            if (selectedTimerMode == "STOPWATCH" && activity.currentTimerState == TimerState.IDLE) {
                                activity.focusRemainingSecs = 0L
                            } else if (selectedTimerMode == "COUNTDOWN" && activity.currentTimerState == TimerState.IDLE) {
                                val studyMins = prefs.safeLong("study_interval_minutes", 25L)
                                val countdownSecs = studyMins * 60L
                                activity.focusCountdownSecs = countdownSecs
                                activity.focusRemainingSecs = countdownSecs
                                edit.putLong("focus_countdown_secs", countdownSecs)
                                    .putLong("focus_remaining_secs", countdownSecs)
                            }
                            edit.apply()
                            SubjectTagManager.seedDefaultSubjectsForExam(activity, selectedFocus)
                        }

                        activity.launchOnboardingGoogleSignIn(
                            keepConfig = keepConfig,
                            focus = selectedFocus,
                            dailyHours = selectedDailyHours,
                            timerMode = selectedTimerMode
                        ) { success ->
                            googleBtn.isEnabled = true
                            guestBtn.isEnabled = true
                            if (success) {
                                prefs.edit().putBoolean("has_completed_onboarding_v2", true).apply()
                                dialog.dismiss()
                                activity.buildCurrentPanel()
                            }
                        }
                    }

                    guestBtn.setOnClickListener {
                        AuthManager.setGuestMode(activity)
                        finalizeOnboardingFn?.invoke()
                    }

                    contentContainer.addView(googleBtn)
                    contentContainer.addView(guestBtn)
                    contentContainer.addView(legalNotice)
                }
            }
        }
        renderCurrentStepFn = { renderStep() }

        fun finalizeGuestOnboarding() {
            val typed = contentContainer.findViewWithTag<EditText>("name_input")?.text?.toString()?.trim()
            if (!typed.isNullOrBlank()) {
                enteredName = typed
            }
            val goalSecs = (selectedDailyHours * 3600L).coerceAtLeast(1800L)
            GoalHistoryManager.setDailyGoal(activity, goalSecs)

            val validName = if (enteredName.isNotBlank()) enteredName.trim() else "Student"
            val currentProfile = ProfileManager.getProfile(activity)
            val newProfile = currentProfile.copy(
                displayName = validName,
                lastApprovedDisplayName = validName,
                targetExam = selectedFocus,
                dailyGoalMinutes = selectedDailyHours * 60,
                updatedAt = System.currentTimeMillis()
            )
            ProfileManager.saveProfile(activity, newProfile)

            activity.timerMode = selectedTimerMode
            val edit = prefs.edit()
                .putString("custom_display_name", validName)
                .putString("user_target_focus", selectedFocus)
                .putString("target_exam", selectedFocus)
                .putString("timer_mode", selectedTimerMode)
                .putString("timerMode", selectedTimerMode)
                .putBoolean("has_completed_onboarding_v2", true)

            if (selectedTimerMode == "STOPWATCH" && activity.currentTimerState == TimerState.IDLE) {
                activity.focusRemainingSecs = 0L
            } else if (selectedTimerMode == "COUNTDOWN" && activity.currentTimerState == TimerState.IDLE) {
                val studyMins = prefs.safeLong("study_interval_minutes", 25L)
                val countdownSecs = studyMins * 60L
                activity.focusCountdownSecs = countdownSecs
                activity.focusRemainingSecs = countdownSecs
                edit.putLong("focus_countdown_secs", countdownSecs)
                    .putLong("focus_remaining_secs", countdownSecs)
            }
            edit.apply()

            SubjectTagManager.seedDefaultSubjectsForExam(activity, selectedFocus)

            dialog.dismiss()
            activity.buildCurrentPanel()
            val welcomeMsg = if (enteredName.isNotBlank()) "Welcome, ${enteredName.trim()}! Tap Start to begin your first session." else "Welcome to StudyTimer! Tap Start to begin."
            AppToast.show(activity, welcomeMsg)
        }
        finalizeOnboardingFn = { finalizeGuestOnboarding() }
        goToLoginStepFn = {
            if (currentStep == 1) {
                val typed = contentContainer.findViewWithTag<EditText>("name_input")?.text?.toString()?.trim()
                if (!typed.isNullOrBlank()) {
                    enteredName = typed
                }
            }
            stepBeforeLogin = currentStep.coerceIn(1, 3)
            skippedSetup = true
            currentStep = 4
            renderStep()
        }

        primaryBtn.setOnClickListener {
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(rootLayout.windowToken, 0)

            if (currentStep == 1) {
                val typed = contentContainer.findViewWithTag<EditText>("name_input")?.text?.toString()?.trim()
                if (!typed.isNullOrBlank()) {
                    enteredName = typed
                }
                currentStep = 2
                renderStep()
            } else if (currentStep == 2) {
                currentStep = 3
                renderStep()
            } else if (currentStep == 3) {
                stepBeforeLogin = 3
                skippedSetup = false
                currentStep = 4
                renderStep()
            }
        }

        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                if (currentStep == 4) {
                    currentStep = stepBeforeLogin.coerceIn(1, 3)
                    renderStep()
                } else if (currentStep > 1) {
                    currentStep--
                    renderStep()
                }
                true
            } else {
                false
            }
        }

        rootLayout.addView(topBar)
        rootLayout.addView(progressTrack)
        rootLayout.addView(scrollView)
        rootLayout.addView(bottomBar)

        // Window Inset handling for edge-to-edge
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            val statusBars = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            topBar.setPadding(dp(24), statusBars.top + dp(14), dp(24), dp(10))
            bottomBar.setPadding(dp(24), dp(10), dp(24), navBars.bottom + dp(16))
            insets
        }

        dialog.setContentView(rootLayout)
        renderStep()
        dialog.show()
    }
}
