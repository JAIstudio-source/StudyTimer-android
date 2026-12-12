package com.madeby.JAI

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Student Profile settings tab extracted from [SettingsPanelBuilder].
 */
internal class SettingsProfileTabHelper(private val ui: SettingsUiKit) {

    private val host get() = ui.host
    private val themeCoordinator get() = host.themeCoordinator
    private fun dp(v: Int): Int = host.dp(v)
    private fun tintedColor(color: Int, alpha: Int): Int = host.tintedColor(color, alpha)

    fun render(layout: LinearLayout) {
        val sharedPrefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
        val isGoogleAuth = AuthManager.isLoggedIn(host)
        val userName = ProfileManager.getEffectiveDisplayName(host)
            .ifBlank { AuthManager.getUserName(host) ?: if (isGoogleAuth) "Google Account User" else "Guest Learner" }
        val userEmail = AuthManager.getUserEmail(host) ?: "Offline / Not Signed In"
        val avatarInitials = userName.take(1).uppercase(Locale.ROOT).ifEmpty { "G" }
        val currentProfile = ProfileManager.getProfile(host)

        val draftName = ProfileManager.getDraftName(host)
        val draftBio = ProfileManager.getDraftBio(host)
        val draftExam = ProfileManager.getDraftExam(host)
        var selectedExam = draftExam ?: currentProfile.targetExam.ifBlank { "Self-Study" }
        val hasActiveDraft = draftName != null || draftBio != null || draftExam != null

        var editNameFieldRef: EditText? = null
        var editBioFieldRef: EditText? = null
        var editProfileBtnRef: Button? = null
        var editDetailsLabelRef: View? = null
        var editDetailsCardRef: View? = null

        layout.addView(ui.createSectionLabel("PUBLIC IDENTITY"))
        val identityCard = ui.createSettingsCard()
        val identityContent = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(22), dp(20), dp(20))
        }

        val avatarWrapper = FrameLayout(host).apply {
            layoutParams = LinearLayout.LayoutParams(dp(88), dp(88)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, 0, 0, dp(12))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                if (isGoogleAuth && !ProfileSyncService.canEditFieldToday(host, "image")) {
                    AppToast.show(host, "You can update your profile photo up to 2 times per day.", Toast.LENGTH_LONG)
                    return@setOnClickListener
                }
                ProfileManager.saveDraftForm(
                    host,
                    editNameFieldRef?.text?.toString(),
                    editBioFieldRef?.text?.toString(),
                    selectedExam
                )
                host.pickProfileAvatar()
            }
        }

        val avatarBigCircle = TextView(host).apply {
            text = avatarInitials
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(LocalAvatarManager.getGoogleAvatarColor(userName))
            }
            layoutParams = FrameLayout.LayoutParams(dp(88), dp(88), Gravity.CENTER)
        }
        avatarWrapper.addView(avatarBigCircle)

        val avatarLargeImg = ImageView(host).apply {
            layoutParams = FrameLayout.LayoutParams(dp(88), dp(88), Gravity.CENTER)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), themeCoordinator.primaryColor)
            }
            visibility = View.GONE
        }
        avatarWrapper.addView(avatarLargeImg)

        val customAvatarLarge = LocalAvatarManager.getCircularAvatarBitmap(host, dp(88))
        if (customAvatarLarge != null) {
            avatarLargeImg.setImageBitmap(customAvatarLarge)
            avatarLargeImg.visibility = View.VISIBLE
            avatarBigCircle.visibility = View.GONE
        } else {
            val remoteUrl = ProfileManager.getEffectiveAvatarUrl(host)
            if (remoteUrl.startsWith("http://") || remoteUrl.startsWith("https://")) {
                host.lifecycleScope.launch(Dispatchers.IO) {
                    val bitmap = LocalAvatarManager.getCircularBitmapFromUrl(host, remoteUrl, dp(88))
                    if (bitmap != null) {
                        LocalAvatarManager.downloadAndSaveRemoteAvatar(host, remoteUrl)
                        withContext(Dispatchers.Main) {
                            if (!host.isFinishing && !host.isDestroyed) {
                                avatarLargeImg.setImageBitmap(bitmap)
                                avatarLargeImg.visibility = View.VISIBLE
                                avatarBigCircle.visibility = View.GONE
                            }
                        }
                    }
                }
            }
        }

        avatarWrapper.addView(TextView(host).apply {
            text = "\uD83D\uDCF7"
            textSize = 12f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (themeCoordinator.isDarkMode()) 0xFF1E293B.toInt() else 0xFFF1F5F9.toInt())
                setStroke(dp(2), themeCoordinator.bgColor)
            }
            layoutParams = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM or Gravity.END)
        })
        identityContent.addView(avatarWrapper)

        identityContent.addView(TextView(host).apply {
            text = userName
            setTextColor(themeCoordinator.textColor)
            textSize = 20f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
        })

        if (isGoogleAuth && userEmail.isNotBlank()) {
            identityContent.addView(TextView(host).apply {
                text = userEmail
                setTextColor(themeCoordinator.textColor)
                alpha = 0.55f
                textSize = 12.5f
                gravity = Gravity.CENTER
                setPadding(0, dp(2), 0, 0)
            })
        }

        val trackLabel = currentProfile.targetExam.ifBlank { "Self-Study" }
        identityContent.addView(TextView(host).apply {
            text = trackLabel
            setTextColor(themeCoordinator.primaryColor)
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 24), 12f)
            setPadding(dp(12), dp(5), dp(12), dp(5))
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(10), 0, 0)
            }
        })

        if (currentProfile.bio.isNotBlank()) {
            identityContent.addView(TextView(host).apply {
                text = "\u201C${currentProfile.bio}\u201D"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.78f
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.ITALIC)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(10), dp(16), 0)
            })
        }

        if (isGoogleAuth) {
            val editProfileBtn = Button(host).apply {
                text = "Edit Profile"
                setTextColor(Color.WHITE)
                textSize = 13.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = themeCoordinator.createButtonBackground(themeCoordinator.primaryColor)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(44)
                ).apply {
                    setMargins(0, dp(16), 0, 0)
                }
                visibility = if (hasActiveDraft) View.GONE else View.VISIBLE
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    it.visibility = View.GONE
                    editDetailsLabelRef?.visibility = View.VISIBLE
                    editDetailsCardRef?.visibility = View.VISIBLE
                }
            }
            editProfileBtnRef = editProfileBtn
            identityContent.addView(editProfileBtn)
        }

        identityCard.addView(identityContent)
        layout.addView(identityCard)

        if (!isGoogleAuth) {
            val signInCard = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = themeCoordinator.createGlassChip(tintedColor(Color.parseColor("#4285F4"), 35), 16f)
                setPadding(dp(18), dp(16), dp(18), dp(16))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(12), 0, dp(4))
                }
            }
            signInCard.addView(TextView(host).apply {
                text = "Sign In with Google"
                setTextColor(themeCoordinator.textColor)
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            signInCard.addView(TextView(host).apply {
                text = "Sign in to save your study logs to cloud, preserve your streaks, and join the global student leaderboard."
                setTextColor(themeCoordinator.textColor)
                alpha = 0.70f
                textSize = 12.5f
                setPadding(0, dp(4), 0, dp(14))
            })
            signInCard.addView(Button(host).apply {
                text = "Sign in with Google"
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.parseColor("#4285F4"))
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46))
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    host.startActivity(Intent(host, LoginActivity::class.java))
                }
            })
            layout.addView(signInCard)
        } else {
            if (currentProfile.moderationStatus == ModerationStatus.REJECTED) {
                ProfileManager.acknowledgeRejection(host)
            } else if (currentProfile.moderationStatus == ModerationStatus.PENDING_APPROVAL) {
                host.lifecycleScope.launch(Dispatchers.IO) {
                    val updated = ProfileSyncService.refreshProfileStatus(host)
                    if (updated.moderationStatus != ModerationStatus.PENDING_APPROVAL) {
                        if (updated.moderationStatus == ModerationStatus.REJECTED) {
                            ProfileManager.acknowledgeRejection(host)
                        } else if (updated.moderationStatus == ModerationStatus.APPROVED) {
                            CloudSyncManager.syncDataToCloud(host, force = true)
                        }
                        withContext(Dispatchers.Main) {
                            if (!host.isFinishing && !host.isDestroyed) {
                                host.tabPageCache.remove(host.settingsTabKey(AppSettingsTab.PROFILE))
                                if (host.currentPanel == AppPanel.SETTINGS) {
                                    host.refreshSettingsPanelPreservingScroll()
                                }
                            }
                        }
                    }
                }
            }

            val editDetailsLabel = ui.createSectionLabel("EDIT DETAILS").apply {
                visibility = if (hasActiveDraft) View.VISIBLE else View.GONE
            }
            editDetailsLabelRef = editDetailsLabel
            layout.addView(editDetailsLabel)
            val editDetailsCard = ui.createSettingsCard().apply {
                visibility = if (hasActiveDraft) View.VISIBLE else View.GONE
            }
            editDetailsCardRef = editDetailsCard
            val editContent = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(18), dp(18), dp(18))
            }

            editContent.addView(TextView(host).apply {
                text = "Display Name"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.75f
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(dp(2), 0, 0, dp(6))
            })

            val existingRealName = currentProfile.pendingDisplayName?.takeIf { it.isNotBlank() }
                ?: currentProfile.displayName.takeIf { it.isNotBlank() && it != "Student" }
                ?: AuthManager.getUserName(host)?.takeIf { it.isNotBlank() }
                ?: "Student"
            val initialName = draftName?.takeIf { it.isNotBlank() } ?: existingRealName

            val editNameField = EditText(host).apply {
                hint = "e.g. Alex_Studies"
                setText(initialName)
                setTextColor(themeCoordinator.textColor)
                setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
                textSize = 14f
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                setPadding(dp(14), dp(11), dp(14), dp(11))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(14))
                }
                setSingleLine(true)
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) {
                        val trimmed = s?.toString()?.trim()
                        ProfileManager.saveDraftForm(host, if (trimmed.isNullOrBlank()) "" else trimmed, null, null)
                    }
                })
            }
            editNameFieldRef = editNameField
            editContent.addView(editNameField)

            editContent.addView(TextView(host).apply {
                text = "Focus Track"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.75f
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(dp(2), 0, 0, dp(6))
            })

            var expandedProfileCat: String? = null
            var profileDropdownScrollY = 0
            val chipsScroll = HorizontalScrollView(host).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(8))
                }
            }
            val chipsLayout = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            chipsScroll.addView(chipsLayout)
            editContent.addView(chipsScroll)

            val maxProfileDropdownH = dp(180)
            val subExamDropdownScroll = object : ScrollView(host) {
                override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                    val capped = View.MeasureSpec.makeMeasureSpec(maxProfileDropdownH, View.MeasureSpec.AT_MOST)
                    super.onMeasure(widthMeasureSpec, capped)
                }
            }.apply {
                visibility = View.GONE
                isVerticalScrollBarEnabled = true
                isNestedScrollingEnabled = true
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 16), 12f)
                setPadding(dp(12), dp(10), dp(12), dp(8))
                setOnTouchListener { v, event ->
                    if (event.action == android.view.MotionEvent.ACTION_DOWN ||
                        event.action == android.view.MotionEvent.ACTION_MOVE
                    ) {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    false
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(14))
                }
            }
            val subExamDropdownContainer = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            }
            subExamDropdownScroll.addView(subExamDropdownContainer)
            editContent.addView(subExamDropdownScroll)

            lateinit var refreshProfileExamUI: () -> Unit
            refreshProfileExamUI = {
                chipsLayout.removeAllViews()
                subExamDropdownContainer.removeAllViews()

                val onPrimaryText = ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor)
                for (cat in ExamCatalog.categories) {
                    val hasSubMatch = cat.subGroups.any { (_, items) -> items.any { it.equals(selectedExam, ignoreCase = true) } }
                    val isSelected = cat.name.equals(selectedExam, ignoreCase = true) || hasSubMatch
                    val chip = TextView(host).apply {
                        text = cat.name
                        textSize = 12f
                        typeface = themeCoordinator.getAppTypeface(isBold = isSelected)
                        val chipTextColor = if (isSelected) onPrimaryText else themeCoordinator.textColor
                        setTextColor(chipTextColor)
                        if (cat.subGroups.isNotEmpty()) {
                            ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_chevron_down, chipTextColor, sizeDp = 13, padDp = 4)
                        } else {
                            setCompoundDrawablesRelative(null, null, null, null)
                        }
                        background = if (isSelected) {
                            themeCoordinator.createButtonBackground(themeCoordinator.primaryColor)
                        } else {
                            themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 25), 10f)
                        }
                        setPadding(dp(12), dp(6), dp(12), dp(6))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            marginEnd = dp(8)
                        }
                        setOnClickListener {
                            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            if (!hasSubMatch) {
                                selectedExam = cat.name
                                ProfileManager.saveDraftForm(host, null, null, cat.name)
                            }
                            profileDropdownScrollY = 0
                            expandedProfileCat = if (expandedProfileCat == cat.name) null else cat.name
                            refreshProfileExamUI()
                        }
                    }
                    chipsLayout.addView(chip)
                }

                val activeCat = ExamCatalog.categories.firstOrNull { it.name == expandedProfileCat }
                if (activeCat != null && activeCat.subGroups.isNotEmpty()) {
                    subExamDropdownScroll.visibility = View.VISIBLE
                    for ((groupTitle, exams) in activeCat.subGroups) {
                        subExamDropdownContainer.addView(TextView(host).apply {
                            text = groupTitle.uppercase(Locale.US)
                            textSize = 12f
                            letterSpacing = 0.06f
                            typeface = themeCoordinator.getAppTypeface(isBold = true)
                            setTextColor(tintedColor(themeCoordinator.textColor, 175))
                            setPadding(0, dp(4), 0, dp(5))
                        })

                        var row: LinearLayout? = null
                        for (i in exams.indices) {
                            if (i % 2 == 0) {
                                row = LinearLayout(host).apply {
                                    orientation = LinearLayout.HORIZONTAL
                                    layoutParams = LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT,
                                        LinearLayout.LayoutParams.WRAP_CONTENT
                                    ).apply {
                                        setMargins(0, 0, 0, dp(6))
                                    }
                                }
                                subExamDropdownContainer.addView(row)
                            }
                            val examName = exams[i]
                            val isExamSel = examName.equals(selectedExam, ignoreCase = true)
                            row?.addView(TextView(host).apply {
                                text = examName
                                textSize = 12f
                                typeface = themeCoordinator.getAppTypeface(isBold = isExamSel)
                                setTextColor(if (isExamSel) onPrimaryText else themeCoordinator.textColor)
                                gravity = Gravity.CENTER
                                maxLines = 2
                                ellipsize = android.text.TextUtils.TruncateAt.END
                                background = if (isExamSel) {
                                    themeCoordinator.createButtonBackground(themeCoordinator.primaryColor)
                                } else {
                                    themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 22), 10f)
                                }
                                setPadding(dp(8), dp(6), dp(8), dp(6))
                                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                                    if (i % 2 == 0) marginEnd = dp(6)
                                }
                                setOnClickListener {
                                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    profileDropdownScrollY = subExamDropdownScroll.scrollY
                                    selectedExam = examName
                                    ProfileManager.saveDraftForm(host, null, null, examName)
                                    refreshProfileExamUI()
                                }
                            })
                            if (i == exams.lastIndex && exams.size % 2 == 1) {
                                row?.addView(View(host).apply {
                                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                                })
                            }
                        }
                    }
                    if (profileDropdownScrollY > 0) {
                        val targetY = profileDropdownScrollY
                        subExamDropdownScroll.post { subExamDropdownScroll.scrollTo(0, targetY) }
                    }
                } else {
                    subExamDropdownScroll.visibility = View.GONE
                }
            }
            refreshProfileExamUI()

            editContent.addView(TextView(host).apply {
                text = "Bio & Motto"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.75f
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(dp(2), 0, 0, dp(6))
            })

            val editBioField = EditText(host).apply {
                hint = "Add a brief bio or study goal…"
                setText(draftBio ?: currentProfile.bio)
                setTextColor(themeCoordinator.textColor)
                setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
                textSize = 13.5f
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(16))
                }
                maxLines = 2
                addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) {
                        ProfileManager.saveDraftForm(host, null, s?.toString(), null)
                    }
                })
            }
            editBioFieldRef = editBioField
            editContent.addView(editBioField)

            editContent.addView(TextView(host).apply {
                text = "Country & Region"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.75f
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setPadding(dp(2), 0, 0, dp(6))
            })

            val profileRegion = CountryDetector.getRegionInfo(host)
            val profileOverride = sharedPrefs.getString(CountryDetector.KEY_USER_OVERRIDE_COUNTRY_ISO, null)
            val countryDisplay = if (profileOverride.equals("ALL", ignoreCase = true) ||
                profileOverride.equals("GLOBAL", ignoreCase = true)
            ) {
                "Worldwide / Other"
            } else if (CountryDetector.isUserOverrideActive(host)) {
                profileRegion.countryName
            } else {
                "${profileRegion.countryName} (Default)"
            }

            val countryFieldRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 30), 12f)
                setPadding(dp(14), dp(11), dp(14), dp(11))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(18))
                }
                isClickable = true
                isFocusable = true
                val outVal = android.util.TypedValue()
                host.theme.resolveAttribute(android.R.attr.selectableItemBackground, outVal, true)
                foreground = host.getDrawable(outVal.resourceId)
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    ui.builder.showCountryPickerDialog {
                        AppAnalytics.onRegionUpdated(host)
                        host.tabPageCache.remove(host.settingsTabKey(AppSettingsTab.PROFILE))
                        host.navigateToPanel(AppPanel.SETTINGS)
                    }
                }
            }

            val countryTextCol = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            countryTextCol.addView(TextView(host).apply {
                text = countryDisplay
                setTextColor(themeCoordinator.textColor)
                textSize = 14f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            countryFieldRow.addView(countryTextCol)
            countryFieldRow.addView(TextView(host).apply {
                text = "Change"
                setTextColor(themeCoordinator.primaryColor)
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_chevron_right, themeCoordinator.primaryColor, sizeDp = 14, padDp = 2)
            })
            editContent.addView(countryFieldRow)

            val btnActionRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46))
            }

            btnActionRow.addView(Button(host).apply {
                text = "Cancel"
                setTextColor(themeCoordinator.textColor)
                alpha = 0.85f
                textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 25), 12f)
                layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                    setMargins(0, 0, dp(10), 0)
                }
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    ProfileManager.clearDraftForm(host)
                    editNameField.setText(existingRealName)
                    editBioField.setText(currentProfile.bio)
                    editDetailsLabelRef?.visibility = View.GONE
                    editDetailsCardRef?.visibility = View.GONE
                    editProfileBtnRef?.visibility = View.VISIBLE
                }
            })

            btnActionRow.addView(Button(host).apply {
                text = "Save Changes"
                setTextColor(Color.WHITE)
                textSize = 13.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                background = themeCoordinator.createButtonBackground(themeCoordinator.primaryColor)
                layoutParams = LinearLayout.LayoutParams(0, dp(46), 1.6f)
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    val inputName = editNameField.text.toString().trim()
                    val inputBio = editBioField.text.toString().trim()

                    if (inputName.isBlank()) {
                        AppToast.show(host, "Please enter a valid display name.")
                        return@setOnClickListener
                    }

                    val check = ProfanityFilter.checkName(inputName)
                    if (!check.isClean) {
                        DialogFactory.showInfoDialog(
                            context = host,
                            themeCoordinator = themeCoordinator,
                            title = "Inappropriate Name",
                            message = check.reason ?: "Display name contains prohibited words."
                        )
                        return@setOnClickListener
                    }

                    if (inputBio.isNotBlank() && ProfanityFilter.hasProfanity(inputBio)) {
                        DialogFactory.showInfoDialog(
                            context = host,
                            themeCoordinator = themeCoordinator,
                            title = "Inappropriate Motto",
                            message = "Motto contains inappropriate or prohibited words."
                        )
                        return@setOnClickListener
                    }

                    val saveBtn = this@apply
                    saveBtn.isEnabled = false
                    saveBtn.text = "Saving..."

                    host.lifecycleScope.launch(Dispatchers.Main) {
                        val result = ProfileSyncService.submitProfile(
                            context = host,
                            displayName = inputName,
                            bio = inputBio,
                            targetExam = selectedExam,
                            dailyGoalMinutes = currentProfile.dailyGoalMinutes,
                            avatarPresetId = "",
                            avatarUrl = currentProfile.avatarUrl
                        )

                        if (host.isFinishing || host.isDestroyed) return@launch

                        saveBtn.isEnabled = true
                        saveBtn.text = "Save Changes"

                        when (result) {
                            is ProfileSyncService.SubmissionResult.Success -> {
                                ProfileManager.clearDraftForm(host)
                                AppToast.show(host, result.message, Toast.LENGTH_SHORT)
                                host.tabPageCache.remove(host.settingsTabKey(AppSettingsTab.PROFILE))
                                host.navigateToPanel(AppPanel.SETTINGS)
                                if (ProfileManager.getProfile(host).moderationStatus == ModerationStatus.PENDING_APPROVAL) {
                                    host.lifecycleScope.launch(Dispatchers.IO) {
                                        ProfileSyncService.awaitModerationResult(host) {
                                            withContext(Dispatchers.Main) {
                                                if (!host.isFinishing && !host.isDestroyed) {
                                                    host.tabPageCache.remove(host.settingsTabKey(AppSettingsTab.PROFILE))
                                                    if (host.currentPanel == AppPanel.SETTINGS) {
                                                        host.refreshSettingsPanelPreservingScroll()
                                                    } else if (host.currentPanel == AppPanel.COMMUNITY || host.currentPanel == AppPanel.LEADERBOARD) {
                                                        host.buildCurrentPanel()
                                                    }
                                                    host.showPendingProfileRejectionNoticeIfAny()
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            is ProfileSyncService.SubmissionResult.RejectedLocally -> {
                                DialogFactory.showInfoDialog(
                                    context = host,
                                    themeCoordinator = themeCoordinator,
                                    title = "Name Not Allowed",
                                    message = result.reason
                                )
                            }
                            is ProfileSyncService.SubmissionResult.NetworkError -> {
                                AppToast.show(host, result.message, Toast.LENGTH_LONG)
                                host.tabPageCache.remove(host.settingsTabKey(AppSettingsTab.PROFILE))
                                host.navigateToPanel(AppPanel.SETTINGS)
                            }
                        }
                    }
                }
            })
            editContent.addView(btnActionRow)
            editDetailsCard.addView(editContent)
            layout.addView(editDetailsCard)
        }

        layout.addView(ui.createSectionLabel("ACCOUNT & DATA"))
        val accountActionsCard = ui.createSettingsCard().apply {
            val actionsLayout = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
            }

            val cloudNavRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(12))
                isClickable = true
                isFocusable = true
                val outVal = android.util.TypedValue()
                host.theme.resolveAttribute(android.R.attr.selectableItemBackground, outVal, true)
                setBackgroundResource(outVal.resourceId)
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    host.currentSettingsTab = AppSettingsTab.CLOUD
                    host.navigateToPanel(AppPanel.SETTINGS)
                }
            }
            cloudNavRow.addView(TextView(host).apply {
                text = "\u2601"
                textSize = 20f
                setTextColor(themeCoordinator.primaryColor)
                setPadding(0, 0, dp(12), 0)
            })

            val syncCol = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            syncCol.addView(TextView(host).apply {
                text = "Cloud & Backup Settings"
                setTextColor(themeCoordinator.textColor)
                textSize = 14.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            syncCol.addView(TextView(host).apply {
                text = if (isGoogleAuth) {
                    "Connected \u00B7 Manage backups, export & import"
                } else {
                    "Offline \u00B7 Sign in to back up study sessions"
                }
                setTextColor(themeCoordinator.textColor)
                alpha = 0.60f
                textSize = 11.5f
                setPadding(0, dp(2), 0, 0)
            })
            cloudNavRow.addView(syncCol)
            cloudNavRow.addView(TextView(host).apply {
                text = "Manage"
                setTextColor(themeCoordinator.primaryColor)
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                ThemeCoordinator.setTrailingIcon(this, R.drawable.ic_chevron_right, themeCoordinator.primaryColor, sizeDp = 14, padDp = 2)
                background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 35), 12f)
                setPadding(dp(10), dp(5), dp(10), dp(5))
            })
            actionsLayout.addView(cloudNavRow)

            if (isGoogleAuth) {
                actionsLayout.addView(ui.createDivider())
                actionsLayout.addView(Button(host).apply {
                    text = "Sign Out"
                    setTextColor(Color.parseColor("#EF4444"))
                    textSize = 13.5f
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    background = themeCoordinator.createGlassChip(tintedColor(Color.parseColor("#EF4444"), 35), 12f)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
                        setMargins(0, dp(10), 0, dp(8))
                    }
                    setOnClickListener {
                        it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        host.showSignOutConfirmDialog()
                    }
                })
            }

            actionsLayout.addView(ui.createDivider())

            actionsLayout.addView(TextView(host).apply {
                text = "Delete Account & Clear Cloud Data"
                setTextColor(Color.parseColor("#EF4444"))
                alpha = 0.85f
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(4))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    host.showDeleteAccountDialog()
                }
            })

            addView(actionsLayout)
        }
        layout.addView(accountActionsCard)
    }
}
