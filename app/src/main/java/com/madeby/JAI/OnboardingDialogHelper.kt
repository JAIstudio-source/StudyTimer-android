package com.madeby.JAI

import android.animation.ArgbEvaluator
import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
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
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.transition.AutoTransition
import androidx.transition.TransitionManager
import com.google.android.material.button.MaterialButton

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
        fun dpF(v: Float): Float = v * activity.resources.displayMetrics.density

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
        var dropdownScrollY = 0
        var selectedDailyHours = 4
        var selectedTimerMode = "COUNTDOWN"

        val easeOutInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)
        val springBackInterpolator = OvershootInterpolator(1.6f)

        fun animatorsEnabled(): Boolean {
            return try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    ValueAnimator.areAnimatorsEnabled()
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

        fun performLightHaptic(view: View) {
            try {
                view.performHapticFeedback(
                    HapticFeedbackConstants.CLOCK_TICK,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                )
            } catch (_: Exception) {
            }
        }

        fun attachPressSpring(view: View, scaleDown: Float = 0.96f) {
            view.setOnTouchListener { v, event ->
                if (!animatorsEnabled() || !v.isEnabled) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(scaleDown)
                            .scaleY(scaleDown)
                            .setDuration(110L)
                            .setInterpolator(easeOutInterpolator)
                            .start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(150L)
                            .setInterpolator(easeOutInterpolator)
                            .start()
                    }
                }
                false
            }
        }

        fun createRadioIndicator(isSelected: Boolean): ImageView {
            return ImageView(activity).apply {
                val size = dp(22)
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginStart = dp(10)
                }
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                if (isSelected) {
                    setImageResource(R.drawable.ic_check_circle)
                    setColorFilter(primary)
                    background = null
                } else {
                    setImageDrawable(null)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke(dp(2), if (isDark) 0xFF475569.toInt() else 0xFFCBD5E1.toInt())
                    }
                }
            }
        }

        fun updateRadioIndicator(indicator: ImageView, isSelected: Boolean) {
            if (isSelected) {
                indicator.background = null
                indicator.setImageResource(R.drawable.ic_check_circle)
                indicator.setColorFilter(primary)
            } else {
                indicator.setImageDrawable(null)
                indicator.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(2), if (isDark) 0xFF475569.toInt() else 0xFFCBD5E1.toInt())
                }
            }
        }

        fun applySelectionAccessibility(view: View, selected: Boolean, expanded: Boolean? = null) {
            view.isSelected = selected
            val stateLabel = buildString {
                append(if (selected) "Selected" else "Not selected")
                if (expanded != null) {
                    append(", ")
                    append(if (expanded) "Expanded" else "Collapsed")
                }
            }
            ViewCompat.setStateDescription(view, stateLabel)
        }

        fun animateEntrance(view: View, delayMs: Long, dyDp: Int = 14) {
            if (!animatorsEnabled()) {
                view.alpha = 1f
                view.translationY = 0f
                return
            }
            view.alpha = 0f
            view.translationY = dp(dyDp).toFloat()
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(280L)
                .setInterpolator(easeOutInterpolator)
                .start()
        }

        val inactivePillColor = if (isDark) 0xFF1F2433.toInt() else 0xFFE2E8F0.toInt()

        // Root container with subtle top-radial atmospheric glow
        val ambientCanvasDrawable = object : Drawable() {
            private val bgPaint = Paint().apply { color = canvasBg }
            private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            private var lastW = -1
            private var lastH = -1

            override fun draw(canvas: Canvas) {
                val b = bounds
                canvas.drawRect(b, bgPaint)
                val w = b.width()
                val h = b.height()
                if (w > 0 && h > 0) {
                    if (w != lastW || h != lastH) {
                        lastW = w
                        lastH = h
                        val glowColor = Color.argb(
                            if (isDark) 28 else 18,
                            Color.red(primary),
                            Color.green(primary),
                            Color.blue(primary)
                        )
                        glowPaint.shader = RadialGradient(
                            w * 0.5f,
                            -h * 0.06f,
                            w * 0.95f,
                            intArrayOf(glowColor, Color.TRANSPARENT),
                            floatArrayOf(0f, 1f),
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawRect(b, glowPaint)
                }
            }

            override fun setAlpha(alpha: Int) {}
            override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
        }

        val rootLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = ambientCanvasDrawable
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
                marginEnd = dp(10)
            }
            contentDescription = null
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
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
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(textSecondary)
            letterSpacing = 0.06f
            setPadding(0, 0, dp(4), 0)
        }

        var goToLoginStepFn: (() -> Unit)? = null
        var finalizeOnboardingFn: (() -> Unit)? = null

        val skipTopBtn = TextView(activity).apply {
            text = "Skip"
            contentDescription = "Skip onboarding"
            textSize = 13.5f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(primary)
            gravity = Gravity.CENTER
            minWidth = dp(48)
            minHeight = dp(48)
            setPadding(dp(12), 0, dp(8), 0)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                performLightHaptic(this)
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
        val pillColors = IntArray(4) { i -> if (i == 0) primary else inactivePillColor }
        for (i in 1..4) {
            val pill = View(activity).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat()
                    setColor(pillColors[i - 1])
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
                val targetColor = if (stepNum <= currentStep) primary else inactivePillColor
                val startColor = pillColors[index]
                val gd = pill.background as? GradientDrawable
                if (startColor != targetColor && animatorsEnabled()) {
                    ValueAnimator.ofObject(ArgbEvaluator(), startColor, targetColor).apply {
                        duration = 260L
                        interpolator = easeOutInterpolator
                        addUpdateListener { anim ->
                            val c = anim.animatedValue as Int
                            pillColors[index] = c
                            gd?.setColor(c)
                        }
                        start()
                    }
                } else {
                    pillColors[index] = targetColor
                    gd?.setColor(targetColor)
                }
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

        val secondaryBtn = MaterialButton(dialog.context).apply {
            text = "Back"
            contentDescription = "Onboarding back"
            isAllCaps = false
            textSize = 14.5f
            typeface = theme.getAppTypeface(isBold = false)
            setTextColor(textSecondary)
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            strokeColor = ColorStateList.valueOf(tileBorderNormal)
            strokeWidth = dp(1)
            cornerRadius = dp(16)
            elevation = 0f
            stateListAnimator = null
            insetTop = 0
            insetBottom = 0
            rippleColor = ColorStateList.valueOf(if (isDark) 0x20FFFFFF else 0x120F172A)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(52)
            ).apply {
                marginEnd = dp(12)
            }
            attachPressSpring(this, 0.96f)
            setOnClickListener {
                performLightHaptic(this)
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

        val primaryBtn = MaterialButton(dialog.context).apply {
            text = "Continue"
            isAllCaps = false
            textSize = 15.5f
            typeface = theme.getAppTypeface(isBold = true)
            setTextColor(onPrimaryText)
            backgroundTintList = ColorStateList.valueOf(primary)
            cornerRadius = dp(16)
            elevation = dp(2).toFloat()
            insetTop = 0
            insetBottom = 0
            icon = ContextCompat.getDrawable(activity, R.drawable.ic_chevron_right)
            iconTint = ColorStateList.valueOf(onPrimaryText)
            iconSize = dp(18)
            iconPadding = dp(6)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_END
            rippleColor = ColorStateList.valueOf(0x28FFFFFF)
            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f)
            attachPressSpring(this, 0.96f)
        }

        bottomBar.addView(secondaryBtn)
        bottomBar.addView(primaryBtn)

        fun renderStep() {
            val prevStep = lastRenderedStep
            val isStepChange = prevStep != 0 && prevStep != currentStep
            lastRenderedStep = currentStep
            updateProgress()
            scrollView.scrollTo(0, 0)
            contentContainer.animate().cancel()
            contentContainer.removeAllViews()

            if (isStepChange && animatorsEnabled()) {
                TransitionManager.beginDelayedTransition(
                    bottomBar,
                    AutoTransition().apply {
                        duration = 200L
                        interpolator = easeOutInterpolator
                    }
                )
            }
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
                    // STEP 1: WELCOME & NAME (Clean editorial typography + signature underline input)
                    val isInitialOpen = (prevStep == 0)

                    val header = TextView(activity).apply {
                        text = "Welcome to StudyTimer"
                        textSize = 28f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(textPrimary)
                        letterSpacing = -0.025f
                        setPadding(0, dp(24), 0, 0)
                    }
                    val subtitle = TextView(activity).apply {
                        text = "What should we call you?"
                        textSize = 15.5f
                        typeface = theme.getAppTypeface(isBold = false)
                        setTextColor(textSecondary)
                        setPadding(0, dp(6), 0, dp(32))
                    }
                    contentContainer.addView(header)
                    contentContainer.addView(subtitle)

                    val underlineView = View(activity).apply {
                        setBackgroundColor(tileBorderNormal)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(1)
                        )
                    }

                    val nameInputBox = EditText(activity).apply {
                        id = View.generateViewId()
                        tag = "name_input"
                        contentDescription = "Your name"
                        setText(enteredName)
                        hint = "Your name"
                        setHintTextColor(textMuted)
                        setTextColor(textPrimary)
                        textSize = 20f
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                        typeface = theme.getAppTypeface(isBold = false)
                        setSingleLine(true)
                        maxLines = 1
                        imeOptions = EditorInfo.IME_ACTION_DONE
                        background = null
                        setPadding(0, dp(12), 0, dp(12))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                        addTextChangedListener(object : android.text.TextWatcher {
                            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                            override fun afterTextChanged(s: android.text.Editable?) {
                                enteredName = s?.toString()?.trim() ?: ""
                            }
                        })
                        setOnFocusChangeListener { _, hasFocus ->
                            underlineView.setBackgroundColor(if (hasFocus) primary else tileBorderNormal)
                            val lp = underlineView.layoutParams
                            lp.height = if (hasFocus) dp(2) else dp(1)
                            underlineView.layoutParams = lp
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
                    contentContainer.addView(underlineView)

                    if (isInitialOpen) {
                        animateEntrance(header, 0L, dyDp = 12)
                        animateEntrance(subtitle, 50L, dyDp = 12)
                        animateEntrance(nameInputBox, 100L, dyDp = 14)
                        animateEntrance(underlineView, 100L, dyDp = 14)
                        animateEntrance(bottomBar, 160L, dyDp = 10)
                    } else {
                        animateEntrance(header, 0L, dyDp = 8)
                        animateEntrance(subtitle, 30L, dyDp = 8)
                        animateEntrance(nameInputBox, 60L, dyDp = 10)
                        animateEntrance(underlineView, 60L, dyDp = 10)
                    }

                    primaryBtn.text = "Continue"
                }
                2 -> {
                    // STEP 2: FOCUS AREA (Vector icon badges + smooth accordion + in-place selection)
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
                    animateEntrance(header, 0L, dyDp = 10)
                    animateEntrance(subtitle, 40L, dyDp = 10)

                    data class CategoryCardRef(
                        val cat: ExamCategory,
                        val card: LinearLayout,
                        val topRow: LinearLayout,
                        val badgeBg: GradientDrawable,
                        val badgeIcon: ImageView,
                        val titleTv: TextView,
                        val capTv: TextView,
                        val chevronIv: ImageView?,
                        val indicator: ImageView,
                        val expandPanel: LinearLayout?
                    )

                    val categoryIcons = listOf(
                        R.drawable.ic_target,
                        R.drawable.ic_book,
                        R.drawable.ic_trophy_placeholder,
                        R.drawable.ic_insights,
                        R.drawable.ic_clock,
                        R.drawable.ic_flame
                    )
                    val cardRefs = mutableListOf<CategoryCardRef>()

                    fun refreshCategoryCards() {
                        for (ref in cardRefs) {
                            val isDirectSel = ref.cat.name.equals(selectedFocus, ignoreCase = true)
                            val selectedSubInCat = ref.cat.subGroups.flatMap { it.second }.firstOrNull {
                                it.equals(selectedFocus, ignoreCase = true)
                            }
                            val isSel = selectedSubInCat != null || (isDirectSel && ref.cat.subGroups.isEmpty())
                            val isExp = (expandedCategoryName == ref.cat.name)

                            (ref.card.background as? GradientDrawable)?.apply {
                                setColor(if (isSel) tileBgSelected else tileBgNormal)
                                setStroke(if (isSel) dp(2) else dp(1), if (isSel) tileBorderSelected else tileBorderNormal)
                            }
                            ref.badgeBg.setColor(
                                Color.argb(
                                    if (isSel) (if (isDark) 60 else 36) else (if (isDark) 28 else 18),
                                    Color.red(primary),
                                    Color.green(primary),
                                    Color.blue(primary)
                                )
                            )
                            ref.badgeIcon.setColorFilter(if (isSel) primary else textSecondary)
                            ref.titleTv.typeface = theme.getAppTypeface(isBold = isSel)
                            ref.capTv.text = if (selectedSubInCat != null) "Selected: $selectedSubInCat" else ref.cat.description
                            ref.capTv.typeface = Typeface.create("sans-serif", if (selectedSubInCat != null) Typeface.BOLD else Typeface.NORMAL)
                            ref.capTv.setTextColor(if (selectedSubInCat != null) primary else if (isSel) textPrimary else textSecondary)

                            ref.chevronIv?.let { chev ->
                                chev.setColorFilter(if (isSel || isExp) primary else textSecondary)
                                val targetRot = if (isExp) 180f else 0f
                                if (animatorsEnabled()) {
                                    chev.animate().rotation(targetRot).setDuration(220L).setInterpolator(easeOutInterpolator).start()
                                } else {
                                    chev.rotation = targetRot
                                }
                            }

                            updateRadioIndicator(ref.indicator, isSel)
                            applySelectionAccessibility(
                                ref.topRow,
                                isSel,
                                if (ref.cat.subGroups.isNotEmpty()) isExp else null
                            )

                            ref.expandPanel?.visibility = if (isExp) View.VISIBLE else View.GONE
                        }
                    }

                    ExamCatalog.categories.forEachIndexed { catIdx, cat ->
                        val isDirectSelected = cat.name.equals(selectedFocus, ignoreCase = true)
                        val selectedSubInCat = cat.subGroups.flatMap { it.second }.firstOrNull {
                            it.equals(selectedFocus, ignoreCase = true)
                        }
                        val isSelected = selectedSubInCat != null || (isDirectSelected && cat.subGroups.isEmpty())
                        val isExpanded = (expandedCategoryName == cat.name)

                        val cardContainer = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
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
                        }

                        val topRow = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            isClickable = true
                            isFocusable = true
                        }
                        attachPressSpring(topRow, 0.96f)
                        applySelectionAccessibility(
                            topRow,
                            isSelected,
                            if (cat.subGroups.isNotEmpty()) isExpanded else null
                        )

                        val badgeBg = GradientDrawable().apply {
                            cornerRadius = dp(12).toFloat()
                            setColor(
                                Color.argb(
                                    if (isSelected) (if (isDark) 60 else 36) else (if (isDark) 28 else 18),
                                    Color.red(primary),
                                    Color.green(primary),
                                    Color.blue(primary)
                                )
                            )
                        }
                        val iconBadge = FrameLayout(activity).apply {
                            background = badgeBg
                            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                                marginEnd = dp(12)
                            }
                        }
                        val iconRes = categoryIcons[catIdx % categoryIcons.size]
                        val badgeIcon = ThemeCoordinator.createIconView(
                            activity,
                            iconRes,
                            if (isSelected) primary else textSecondary,
                            sizeDp = 20
                        ).apply {
                            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20)).apply {
                                gravity = Gravity.CENTER
                            }
                        }
                        iconBadge.addView(badgeIcon)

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

                        val chevronIv = if (cat.subGroups.isNotEmpty()) {
                            ThemeCoordinator.createIconView(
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
                        } else null

                        val indicator = createRadioIndicator(isSelected)

                        topRow.addView(iconBadge)
                        topRow.addView(textCol)
                        if (chevronIv != null) topRow.addView(chevronIv)
                        topRow.addView(indicator)
                        cardContainer.addView(topRow)

                        var expandPanel: LinearLayout? = null
                        if (cat.subGroups.isNotEmpty()) {
                            expandPanel = LinearLayout(activity).apply {
                                orientation = LinearLayout.VERTICAL
                                visibility = if (isExpanded) View.VISIBLE else View.GONE
                            }

                            val divider = View(activity).apply {
                                setBackgroundColor(if (isDark) 0xFF262A38.toInt() else 0xFFE2E8F0.toInt())
                                layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    1
                                ).apply {
                                    setMargins(0, dp(12), 0, dp(10))
                                }
                            }
                            expandPanel.addView(divider)

                            val subMenuContainer = LinearLayout(activity).apply {
                                orientation = LinearLayout.VERTICAL
                                layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                                )
                            }

                            val examChips = mutableListOf<Pair<String, TextView>>()
                            for ((groupTitle, exams) in cat.subGroups) {
                                val groupHeader = TextView(activity).apply {
                                    text = groupTitle.uppercase(java.util.Locale.US)
                                    textSize = 12f
                                    letterSpacing = 0.05f
                                    typeface = theme.getAppTypeface(isBold = true)
                                    setTextColor(textSecondary)
                                    setPadding(0, dp(4), 0, dp(6))
                                }
                                subMenuContainer.addView(groupHeader)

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
                                        setPadding(dp(10), dp(9), dp(10), dp(9))
                                        background = GradientDrawable().apply {
                                            cornerRadius = dp(10).toFloat()
                                            setColor(if (isExamSel) primary else chipBgNormal)
                                            setStroke(dp(1), if (isExamSel) primary else tileBorderNormal)
                                        }
                                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                                            if (i % 2 == 0) marginEnd = dp(6)
                                        }
                                        attachPressSpring(this, 0.96f)
                                        applySelectionAccessibility(this, isExamSel)
                                        setOnClickListener {
                                            performLightHaptic(this)
                                            selectedFocus = examName
                                            for ((name, c) in examChips) {
                                                val sel = name.equals(selectedFocus, ignoreCase = true)
                                                c.typeface = theme.getAppTypeface(isBold = sel)
                                                c.setTextColor(if (sel) onPrimaryText else textPrimary)
                                                (c.background as? GradientDrawable)?.apply {
                                                    setColor(if (sel) primary else chipBgNormal)
                                                    setStroke(dp(1), if (sel) primary else tileBorderNormal)
                                                }
                                                applySelectionAccessibility(c, sel)
                                            }
                                            refreshCategoryCards()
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
                            expandPanel.addView(subMenuContainer)
                            cardContainer.addView(expandPanel)
                        }

                        topRow.setOnClickListener {
                            performLightHaptic(it)
                            if (cat.subGroups.isEmpty()) {
                                selectedFocus = cat.name
                                expandedCategoryName = null
                                if (animatorsEnabled()) {
                                    TransitionManager.beginDelayedTransition(
                                        contentContainer,
                                        AutoTransition().apply {
                                            duration = 200L
                                            interpolator = easeOutInterpolator
                                        }
                                    )
                                }
                                refreshCategoryCards()
                            } else {
                                val nextExpanded = if (expandedCategoryName == cat.name) null else cat.name
                                dropdownScrollY = 0
                                expandedCategoryName = nextExpanded
                                if (animatorsEnabled()) {
                                    TransitionManager.beginDelayedTransition(
                                        contentContainer,
                                        AutoTransition().apply {
                                            duration = 220L
                                            interpolator = easeOutInterpolator
                                        }
                                    )
                                }
                                refreshCategoryCards()
                            }
                        }

                        cardRefs.add(
                            CategoryCardRef(
                                cat = cat,
                                card = cardContainer,
                                topRow = topRow,
                                badgeBg = badgeBg,
                                badgeIcon = badgeIcon,
                                titleTv = titleTv,
                                capTv = capTv,
                                chevronIv = chevronIv,
                                indicator = indicator,
                                expandPanel = expandPanel
                            )
                        )
                        contentContainer.addView(cardContainer)
                        animateEntrance(cardContainer, (80L + catIdx * 35L).coerceAtMost(260L), dyDp = 12)
                    }

                    primaryBtn.text = "Continue"
                }
                3 -> {
                    // STEP 3: COMMITMENT & TIMER STYLE (Sliding segmented selector + live readout + vector mode cards)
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
                    animateEntrance(header, 0L, dyDp = 10)
                    animateEntrance(subtitle, 40L, dyDp = 10)

                    // Daily Target Header + Live Commitment Readout
                    val goalHeaderRow = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, 0, 0, dp(10))
                        }
                    }

                    val goalSectionHeader = TextView(activity).apply {
                        text = "DAILY STUDY TARGET"
                        textSize = 12f
                        letterSpacing = 0.06f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(primary)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }

                    val commitmentReadout = TextView(activity).apply {
                        textSize = 12.5f
                        typeface = theme.getAppTypeface(isBold = false)
                        setTextColor(textSecondary)
                    }
                    fun updateCommitmentText(animatePop: Boolean) {
                        val weekly = selectedDailyHours * 7
                        val sessions = (selectedDailyHours * 60) / 25
                        commitmentReadout.text = "${selectedDailyHours}h/day · ${weekly}h/wk · ~${sessions} sessions"
                        if (animatePop && animatorsEnabled()) {
                            commitmentReadout.animate().cancel()
                            commitmentReadout.scaleX = 0.94f
                            commitmentReadout.scaleY = 0.94f
                            commitmentReadout.animate()
                                .scaleX(1f)
                                .scaleY(1f)
                                .setDuration(180L)
                                .setInterpolator(springBackInterpolator)
                                .start()
                        }
                    }
                    updateCommitmentText(animatePop = false)

                    goalHeaderRow.addView(goalSectionHeader)
                    goalHeaderRow.addView(commitmentReadout)
                    contentContainer.addView(goalHeaderRow)
                    animateEntrance(goalHeaderRow, 70L, dyDp = 10)

                    // Segmented Track with Sliding Thumb
                    val targets = listOf(
                        1 to "1h",
                        2 to "2h",
                        4 to "4h",
                        6 to "6h",
                        8 to "8h"
                    )

                    val trackPadding = dp(4)
                    val segmentedTrack = FrameLayout(activity).apply {
                        setPadding(trackPadding, trackPadding, trackPadding, trackPadding)
                        background = GradientDrawable().apply {
                            cornerRadius = dp(16).toFloat()
                            setColor(tileBgNormal)
                            setStroke(dp(1), tileBorderNormal)
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(54)
                        ).apply {
                            setMargins(0, 0, 0, dp(26))
                        }
                    }

                    val slidingThumb = View(activity).apply {
                        background = GradientDrawable().apply {
                            cornerRadius = dp(12).toFloat()
                            setColor(primary)
                        }
                        layoutParams = FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT)
                    }
                    segmentedTrack.addView(slidingThumb)

                    val buttonsRow = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    }
                    segmentedTrack.addView(buttonsRow)

                    val hourButtons = mutableListOf<Pair<Int, Button>>()
                    var lastTrackWidth = -1
                    val thumbSlideInterpolator = OvershootInterpolator(1.05f)

                    fun positionThumb(animate: Boolean) {
                        val idx = targets.indexOfFirst { it.first == selectedDailyHours }.coerceAtLeast(0)
                        val usableW = segmentedTrack.width - trackPadding * 2
                        if (usableW <= 0) return
                        val slotW = usableW.toFloat() / targets.size
                        val targetX = idx * slotW
                        if (animate && animatorsEnabled()) {
                            slidingThumb.animate().cancel()
                            slidingThumb.animate()
                                .translationX(targetX)
                                .setDuration(240L)
                                .setInterpolator(thumbSlideInterpolator)
                                .start()
                        } else {
                            slidingThumb.animate().cancel()
                            slidingThumb.translationX = targetX
                        }
                    }

                    fun refreshHourButtons() {
                        for ((hrs, btn) in hourButtons) {
                            val sel = (hrs == selectedDailyHours)
                            btn.setTextColor(if (sel) onPrimaryText else textSecondary)
                            applySelectionAccessibility(btn, sel)
                        }
                    }

                    for ((hrs, label) in targets) {
                        val isSelected = (hrs == selectedDailyHours)
                        val chip = Button(activity).apply {
                            text = label
                            isAllCaps = false
                            textSize = 14.5f
                            typeface = theme.getAppTypeface(isBold = true)
                            setTextColor(if (isSelected) onPrimaryText else textSecondary)
                            background = null
                            stateListAnimator = null
                            setPadding(0, 0, 0, 0)
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                            applySelectionAccessibility(this, isSelected)
                            setOnClickListener {
                                if (selectedDailyHours == hrs) return@setOnClickListener
                                performLightHaptic(this)
                                selectedDailyHours = hrs
                                refreshHourButtons()
                                positionThumb(animate = true)
                                updateCommitmentText(animatePop = true)
                            }
                        }
                        hourButtons.add(hrs to chip)
                        buttonsRow.addView(chip)
                    }
                    segmentedTrack.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                        val usableW = segmentedTrack.width - trackPadding * 2
                        if (usableW > 0 && usableW != lastTrackWidth) {
                            lastTrackWidth = usableW
                            val slotW = (usableW.toFloat() / targets.size).toInt()
                            val lp = slidingThumb.layoutParams as FrameLayout.LayoutParams
                            if (lp.width != slotW) {
                                lp.width = slotW
                                slidingThumb.layoutParams = lp
                            }
                            positionThumb(animate = false)
                        }
                    }
                    contentContainer.addView(segmentedTrack)
                    animateEntrance(segmentedTrack, 100L, dyDp = 12)

                    // Timer Mode Selector
                    val timerSectionHeader = TextView(activity).apply {
                        text = "DEFAULT TIMER MODE"
                        textSize = 12f
                        letterSpacing = 0.06f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(primary)
                        setPadding(0, 0, 0, dp(10))
                    }
                    contentContainer.addView(timerSectionHeader)
                    animateEntrance(timerSectionHeader, 140L, dyDp = 10)

                    data class TimerModeCardRef(
                        val modeKey: String,
                        val card: LinearLayout,
                        val badgeBg: GradientDrawable,
                        val badgeIcon: ImageView,
                        val titleTv: TextView,
                        val capTv: TextView,
                        val indicator: ImageView
                    )

                    val timerModes = listOf(
                        Triple(
                            "COUNTDOWN",
                            R.drawable.ic_clock,
                            Pair("Pomodoro Technique (25/5)", "Structured focus intervals with automatic resting breaks")
                        ),
                        Triple(
                            "STOPWATCH",
                            R.drawable.ic_play_arrow,
                            Pair("Stopwatch (Count-Up)", "Continuous flow timer for open-ended deep sessions")
                        )
                    )

                    val modeRefs = mutableListOf<TimerModeCardRef>()
                    fun refreshModeCards() {
                        for (ref in modeRefs) {
                            val sel = (ref.modeKey == selectedTimerMode)
                            (ref.card.background as? GradientDrawable)?.apply {
                                setColor(if (sel) tileBgSelected else tileBgNormal)
                                setStroke(if (sel) dp(2) else dp(1), if (sel) tileBorderSelected else tileBorderNormal)
                            }
                            ref.badgeBg.setColor(
                                Color.argb(
                                    if (sel) (if (isDark) 60 else 36) else (if (isDark) 28 else 18),
                                    Color.red(primary),
                                    Color.green(primary),
                                    Color.blue(primary)
                                )
                            )
                            ref.badgeIcon.setColorFilter(if (sel) primary else textSecondary)
                            ref.titleTv.typeface = theme.getAppTypeface(isBold = sel)
                            ref.capTv.setTextColor(if (sel) textPrimary else textSecondary)
                            updateRadioIndicator(ref.indicator, sel)
                            applySelectionAccessibility(ref.card, sel)
                        }
                    }

                    timerModes.forEachIndexed { idx, (modeKey, iconRes, pair) ->
                        val (title, desc) = pair
                        val isSelected = (modeKey == selectedTimerMode)

                        val card = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            isClickable = true
                            isFocusable = true
                            setPadding(dp(16), dp(15), dp(16), dp(15))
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
                        }
                        attachPressSpring(card, 0.96f)
                        applySelectionAccessibility(card, isSelected)

                        val badgeBg = GradientDrawable().apply {
                            cornerRadius = dp(12).toFloat()
                            setColor(
                                Color.argb(
                                    if (isSelected) (if (isDark) 60 else 36) else (if (isDark) 28 else 18),
                                    Color.red(primary),
                                    Color.green(primary),
                                    Color.blue(primary)
                                )
                            )
                        }
                        val iconBadge = FrameLayout(activity).apply {
                            background = badgeBg
                            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
                                marginEnd = dp(12)
                            }
                        }
                        val badgeIcon = ThemeCoordinator.createIconView(
                            activity,
                            iconRes,
                            if (isSelected) primary else textSecondary,
                            sizeDp = 20
                        ).apply {
                            layoutParams = FrameLayout.LayoutParams(dp(20), dp(20)).apply {
                                gravity = Gravity.CENTER
                            }
                        }
                        iconBadge.addView(badgeIcon)

                        val textCol = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        }
                        val titleTv = TextView(activity).apply {
                            text = title
                            textSize = 15f
                            typeface = theme.getAppTypeface(isBold = isSelected)
                            setTextColor(textPrimary)
                        }
                        val capTv = TextView(activity).apply {
                            text = desc
                            textSize = 12.5f
                            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                            setTextColor(if (isSelected) textPrimary else textSecondary)
                            setPadding(0, dp(2), 0, 0)
                        }
                        textCol.addView(titleTv)
                        textCol.addView(capTv)

                        val indicator = createRadioIndicator(isSelected)

                        card.addView(iconBadge)
                        card.addView(textCol)
                        card.addView(indicator)

                        card.setOnClickListener {
                            performLightHaptic(it)
                            selectedTimerMode = modeKey
                            refreshModeCards()
                        }

                        modeRefs.add(TimerModeCardRef(modeKey, card, badgeBg, badgeIcon, titleTv, capTv, indicator))
                        contentContainer.addView(card)
                        animateEntrance(card, 170L + idx * 45L, dyDp = 12)
                    }

                    primaryBtn.text = "Continue"
                }
                4 -> {
                    // STEP 4: SAVE & SYNC (Focus Plan Summary Card + Google Login vs Guest Local)
                    val header = TextView(activity).apply {
                        text = "Save your progress"
                        textSize = 26f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(textPrimary)
                        letterSpacing = -0.02f
                    }
                    val subtitle = TextView(activity).apply {
                        text = "Back up your focus sessions, streaks, and daily plan."
                        textSize = 15.5f
                        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                        setTextColor(textSecondary)
                        setPadding(0, dp(6), 0, dp(22))
                    }
                    contentContainer.addView(header)
                    contentContainer.addView(subtitle)
                    animateEntrance(header, 0L, dyDp = 10)
                    animateEntrance(subtitle, 40L, dyDp = 10)

                    // Option A: Quiet Hairline Receipt (no tinted box, no badge)
                    val hairlineColor = if (isDark) 0xFF1F2433.toInt() else 0xFFE2E8F0.toInt()
                    val receiptContainer = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(0, dp(4), 0, dp(28))
                        }
                    }

                    fun addHairline() {
                        receiptContainer.addView(View(activity).apply {
                            setBackgroundColor(hairlineColor)
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                dp(1)
                            )
                        })
                    }

                    fun addReceiptRow(label: String, value: String) {
                        receiptContainer.addView(LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(0, dp(13), 0, dp(13))
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            )
                            addView(TextView(activity).apply {
                                text = label
                                textSize = 14f
                                typeface = theme.getAppTypeface(isBold = false)
                                setTextColor(textSecondary)
                                layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.WRAP_CONTENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                                ).apply {
                                    marginEnd = dp(12)
                                }
                            })
                            addView(TextView(activity).apply {
                                text = value
                                textSize = 14.5f
                                typeface = theme.getAppTypeface(isBold = true)
                                setTextColor(textPrimary)
                                gravity = Gravity.END
                                maxLines = 2
                                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                            })
                        })
                    }

                    val modeLabel = if (selectedTimerMode == "COUNTDOWN") "Pomodoro (25/5)" else "Stopwatch"
                    addHairline()
                    addReceiptRow("Focus", selectedFocus)
                    addHairline()
                    addReceiptRow("Daily target", "${selectedDailyHours}h / day")
                    addHairline()
                    addReceiptRow("Default timer", modeLabel)
                    addHairline()

                    contentContainer.addView(receiptContainer)
                    animateEntrance(receiptContainer, 80L, dyDp = 12)

                    val googleBtn = MaterialButton(dialog.context).apply {
                        text = "Continue with Google"
                        contentDescription = "Onboarding Google sign in"
                        isAllCaps = false
                        textSize = 15.5f
                        typeface = theme.getAppTypeface(isBold = true)
                        setTextColor(if (isDark) textPrimary else 0xFF1F1F1F.toInt())
                        backgroundTintList = ColorStateList.valueOf(if (isDark) chipBgNormal else Color.WHITE)
                        strokeColor = ColorStateList.valueOf(
                            if (isDark) tileBorderNormal else 0xFFDADCE0.toInt()
                        )
                        strokeWidth = dp(1)
                        cornerRadius = dp(26)
                        elevation = dp(1).toFloat()
                        rippleColor = ColorStateList.valueOf(if (isDark) 0x20FFFFFF else 0x140F172A)
                        icon = ContextCompat.getDrawable(activity, R.drawable.ic_google_logo)
                        iconTint = null
                        iconSize = dp(20)
                        iconPadding = dp(12)
                        iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                        insetTop = 0
                        insetBottom = 0
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(52)
                        ).apply {
                            setMargins(0, 0, 0, dp(12))
                        }
                    }
                    attachPressSpring(googleBtn, 0.96f)

                    val guestBtn = MaterialButton(dialog.context).apply {
                        text = "Continue as Guest"
                        contentDescription = "Onboarding continue as guest"
                        isAllCaps = false
                        textSize = 14.5f
                        typeface = theme.getAppTypeface(isBold = false)
                        setTextColor(textPrimary)
                        backgroundTintList = ColorStateList.valueOf(tileBgNormal)
                        strokeColor = ColorStateList.valueOf(tileBorderNormal)
                        strokeWidth = dp(1)
                        cornerRadius = dp(26)
                        elevation = 0f
                        rippleColor = ColorStateList.valueOf(if (isDark) 0x20FFFFFF else 0x100F172A)
                        insetTop = 0
                        insetBottom = 0
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(52)
                        ).apply {
                            setMargins(0, 0, 0, dp(20))
                        }
                    }
                    attachPressSpring(guestBtn, 0.96f)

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
                        performLightHaptic(it)
                        AuthManager.setGuestMode(activity)
                        finalizeOnboardingFn?.invoke()
                    }

                    contentContainer.addView(googleBtn)
                    contentContainer.addView(guestBtn)
                    contentContainer.addView(legalNotice)

                    animateEntrance(googleBtn, 130L, dyDp = 12)
                    animateEntrance(guestBtn, 175L, dyDp = 12)
                    animateEntrance(legalNotice, 210L, dyDp = 8)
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
