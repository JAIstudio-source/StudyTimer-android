package com.madeby.JAI

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Feedback report and App Guide dialogs extracted from [PlannerPanelBuilder].
 */
internal class PlannerSupportDialogsHelper(private val host: MainActivity) {

    private val themeCoordinator get() = host.themeCoordinator
    private fun dp(v: Int): Int = host.dp(v)
    private fun tintedColor(color: Int, alpha: Int): Int = host.tintedColor(color, alpha)

    fun showFeedbackReportDialog() {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground(24f)
            setPadding(dp(22), dp(20), dp(22), dp(20))
        }

        content.addView(TextView(host).apply {
            text = "Report a Problem & Feedback"
            setTextColor(themeCoordinator.textColor)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(4))
        })

        content.addView(TextView(host).apply {
            text = "Help us improve StudyTimer! Report bugs, suggest features, or share thoughts."
            setTextColor(themeCoordinator.textColor)
            alpha = 0.65f
            textSize = 12.5f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(14))
        })

        val categories = listOf("Bug Report", "Feature Request", "General Feedback")
        var selectedCategory = "Bug Report"

        val chipContainer = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(14))
        }

        val chipViews = ArrayList<TextView>()
        fun updateChipStyles() {
            chipViews.forEachIndexed { index, chip ->
                val isSelected = categories[index] == selectedCategory
                chip.setTextColor(if (isSelected) Color.WHITE else themeCoordinator.textColor)
                chip.background = if (isSelected) {
                    themeCoordinator.createGlassChip(themeCoordinator.primaryColor, 18f)
                } else {
                    themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 25), 18f)
                }
            }
        }

        categories.forEach { cat ->
            val chip = TextView(host).apply {
                text = when (cat) {
                    "Bug Report" -> "Bug"
                    "Feature Request" -> "Feature"
                    else -> "Feedback"
                }
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(3), 0, dp(3), 0)
                }
                setOnClickListener {
                    selectedCategory = cat
                    updateChipStyles()
                }
            }
            chipViews.add(chip)
            chipContainer.addView(chip)
        }
        updateChipStyles()
        content.addView(chipContainer)

        val inputField = android.widget.EditText(host).apply {
            hint = "Describe what happened or what you'd like to see (max 2,000 chars)..."
            setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
            setTextColor(themeCoordinator.textColor)
            textSize = 13.5f
            filters = arrayOf(android.text.InputFilter.LengthFilter(2000))
            gravity = Gravity.TOP or Gravity.START
            minLines = 4
            maxLines = 7
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(if (themeCoordinator.isDarkMode()) 0xFF141414.toInt() else tintedColor(themeCoordinator.textColor, 18))
                setStroke(dp(1), tintedColor(themeCoordinator.textColor, 35))
            }
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(12))
            }
        }
        content.addView(inputField)

        val contactField = android.widget.EditText(host).apply {
            hint = "Your email for reply (optional)..."
            val userEmail = AuthManager.getUserEmail(host)
            if (!userEmail.isNullOrBlank()) setText(userEmail)
            setHintTextColor(tintedColor(themeCoordinator.textColor, 100))
            setTextColor(themeCoordinator.textColor)
            textSize = 13f
            isSingleLine = true
            filters = arrayOf(android.text.InputFilter.LengthFilter(100))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(if (themeCoordinator.isDarkMode()) 0xFF141414.toInt() else tintedColor(themeCoordinator.textColor, 18))
                setStroke(dp(1), tintedColor(themeCoordinator.textColor, 35))
            }
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        content.addView(contactField)

        var includeDiagnostics = true
        val toggleRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(12))
            isClickable = true
            isFocusable = true
        }

        val checkIcon = TextView(host).apply {
            text = "✓"
            textSize = 15f
            setTextColor(themeCoordinator.primaryColor)
            setPadding(0, 0, dp(8), 0)
        }
        toggleRow.addView(checkIcon)

        toggleRow.addView(TextView(host).apply {
            text = "Include anonymous diagnostic info\n(App version, OS, Device model, Sync state)"
            setTextColor(themeCoordinator.textColor)
            alpha = 0.8f
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })

        toggleRow.setOnClickListener {
            includeDiagnostics = !includeDiagnostics
            checkIcon.text = if (includeDiagnostics) "✓" else "○"
        }
        content.addView(toggleRow)

        val feedbackPrefs = host.getSharedPreferences("studytimer_feedback_prefs", Context.MODE_PRIVATE)
        val cooldownMs = 5 * 60 * 1000L
        val lastSubmissionEpoch = feedbackPrefs.getLong("last_feedback_submission_epoch", 0L)
        val isDevBypass = BuildConfig.DEBUG || host.isDevModeUnlocked

        val cooldownWarningText = TextView(host).apply {
            setTextColor(0xFFFF7043.toInt())
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(6))
            visibility = View.GONE
        }

        val urgentEmailBtn = TextView(host).apply {
            text = "Need urgent help? [Email studytimer737@gmail.com]"
            setTextColor(themeCoordinator.primaryColor)
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            setOnClickListener {
                val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("mailto:studytimer737@gmail.com")
                    putExtra(Intent.EXTRA_SUBJECT, "[StudyTimer Urgent Help]")
                }
                try {
                    host.startActivity(Intent.createChooser(emailIntent, "Email Support..."))
                } catch (_: Exception) {
                    val clipboard = host.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Support Email", "studytimer737@gmail.com"))
                    AppToast.show(host, "Email copied to clipboard: studytimer737@gmail.com", Toast.LENGTH_LONG)
                }
            }
        }

        val sendBtn = Button(host).apply {
            text = "Submit Report"
            setTextColor(Color.WHITE)
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = themeCoordinator.createButtonBackground(themeCoordinator.primaryColor)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)).apply {
                setMargins(0, dp(4), 0, dp(6))
            }
        }

        val countdownHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val countdownRunnable = object : Runnable {
            override fun run() {
                val now = System.currentTimeMillis()
                val elapsed = now - lastSubmissionEpoch
                val remaining = cooldownMs - elapsed

                if (!isDevBypass && remaining > 0) {
                    val mins = (remaining / 1000) / 60
                    val secs = (remaining / 1000) % 60
                    sendBtn.isEnabled = false
                    sendBtn.alpha = 0.5f
                    cooldownWarningText.visibility = View.VISIBLE
                    cooldownWarningText.text = "⏳ You recently sent a report. Please wait ${mins}m ${secs}s before submitting another."
                    urgentEmailBtn.visibility = View.VISIBLE
                    countdownHandler.postDelayed(this, 1000)
                } else {
                    sendBtn.isEnabled = true
                    sendBtn.alpha = 1.0f
                    cooldownWarningText.visibility = View.GONE
                    urgentEmailBtn.visibility = View.GONE
                }
            }
        }

        countdownHandler.post(countdownRunnable)
        dialog.setOnDismissListener {
            countdownHandler.removeCallbacks(countdownRunnable)
        }

        sendBtn.setOnClickListener {
            val now = System.currentTimeMillis()
            val elapsed = now - lastSubmissionEpoch
            val remaining = cooldownMs - elapsed

            if (!isDevBypass && remaining > 0) {
                val mins = (remaining / 1000) / 60
                val secs = (remaining / 1000) % 60
                AppToast.show(host, "Please wait ${mins}m ${secs}s before submitting another report.")
                return@setOnClickListener
            }

            val todayDateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val dailyCount = feedbackPrefs.safeInt("submissions_count_$todayDateKey", 0)
            if (!isDevBypass && dailyCount >= 10) {
                AppToast.show(host, "Daily submission limit reached (10/day). Please try again tomorrow.", Toast.LENGTH_LONG)
                return@setOnClickListener
            }

            val userFeedbackText = inputField.text.toString().trim().take(2000)
            if (userFeedbackText.length < 5) {
                AppToast.show(host, "Please enter at least 5 characters.")
                return@setOnClickListener
            }

            val userContactText = contactField.text.toString().trim().take(100)
            sendBtn.isEnabled = false
            sendBtn.text = "⏳ Submitting..."

            val isBatteryOptIgnored = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val pm = host.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
                    pm?.isIgnoringBatteryOptimizations(host.packageName) ?: false
                } else true
            } catch (_: Exception) { false }

            val notifsEnabled = try {
                androidx.core.app.NotificationManagerCompat.from(host).areNotificationsEnabled()
            } catch (_: Exception) { true }

            val prefs = host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
            val currentTimerState = prefs.safeString("timerState", "IDLE") ?: "IDLE"
            val selectedSub = try { SubjectTagManager.getSelectedSubject(host).name } catch (_: Exception) { "General" }
            val dm = host.resources.displayMetrics
            val freeRamMb = Runtime.getRuntime().freeMemory() / (1024 * 1024)
            val maxRamMb = Runtime.getRuntime().maxMemory() / (1024 * 1024)
            val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val todayFocusSecs = prefs.safeLong("${todayStr}_focus_total", 0L)

            val diagJson = org.json.JSONObject().apply {
                put("app_version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                put("android_os", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                put("device", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
                put("brand", Build.BRAND)
                put("timer_mode", host.timerMode)
                put("timer_state", currentTimerState)
                put("active_subject", selectedSub)
                put("sync_status", if (AuthManager.isLoggedIn(host)) "ONLINE_SYNCED" else "GUEST_OFFLINE")
                put("notifications_enabled", notifsEnabled)
                put("battery_opt_ignored", isBatteryOptIgnored)
                put("leaderboard_participating", LeaderboardManager.isParticipating(host))
                put("live_status_sharing", LeaderboardManager.isLiveStatusSharingEnabled(host))
                put("today_focus_secs", todayFocusSecs)
                put("screen_resolution", "${dm.widthPixels}x${dm.heightPixels} (${dm.densityDpi}dpi)")
                put("memory_mb", "$freeRamMb / $maxRamMb MB")
                put("timestamp_epoch", System.currentTimeMillis() / 1000)
            }

            val typeEnum = when (selectedCategory) {
                "Bug Report" -> "BUG_REPORT"
                "Feature Request" -> "FEATURE_REQUEST"
                else -> "GENERAL_FEEDBACK"
            }

            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                var isSuccess = false
                var errorMessage = ""
                var statusCode: Int

                val supabaseUrl = BuildConfig.SUPABASE_URL
                val supabaseAnonKey = BuildConfig.SUPABASE_ANON_KEY

                val targetEndpoint = if (supabaseUrl.isNotBlank()) {
                    "$supabaseUrl/rest/v1/feedback_reports"
                } else ""

                val payload = org.json.JSONObject().apply {
                    put("type", typeEnum)
                    put("status", "NEW")
                    if (userContactText.isNotBlank()) put("user_contact", userContactText)
                    put("message", userFeedbackText)
                    put("diagnostics", if (includeDiagnostics) diagJson else org.json.JSONObject())
                }

                if (targetEndpoint.isNotBlank()) {
                    try {
                        val url = java.net.URL(targetEndpoint)
                        val conn = url.openConnection() as java.net.HttpURLConnection
                        conn.requestMethod = "POST"
                        conn.setRequestProperty("apikey", supabaseAnonKey)
                        conn.setRequestProperty("Authorization", "Bearer $supabaseAnonKey")
                        conn.setRequestProperty("Content-Type", "application/json")
                        conn.setRequestProperty("Prefer", "return=representation")
                        conn.connectTimeout = 10000
                        conn.readTimeout = 10000
                        conn.doOutput = true

                        conn.outputStream.use { os ->
                            os.write(payload.toString().toByteArray(Charsets.UTF_8))
                        }

                        statusCode = conn.responseCode
                        val responseBody = try {
                            if (statusCode in 200..299) {
                                conn.inputStream.bufferedReader().use { it.readText() }
                            } else {
                                conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "No error body"
                            }
                        } catch (_: Exception) { "Could not read response" }

                        if (statusCode in 200..299) {
                            isSuccess = true
                        } else {
                            errorMessage = "Server HTTP $statusCode: $responseBody"
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("FeedbackSubmission", "Network error during feedback post", e)
                        errorMessage = e.localizedMessage ?: "Network connection error"
                    }
                } else {
                    errorMessage = "No backend endpoint configured."
                }

                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    if (host.isFinishing || host.isDestroyed || !dialog.isShowing) return@withContext
                    if (isSuccess) {
                        feedbackPrefs.edit()
                            .putLong("last_feedback_submission_epoch", System.currentTimeMillis())
                            .putInt("submissions_count_$todayDateKey", dailyCount + 1)
                            .apply()
                        AppToast.show(host, "Report submitted successfully! Thank you for your feedback.", Toast.LENGTH_LONG)
                        dialog.dismiss()
                    } else {
                        sendBtn.isEnabled = true
                        sendBtn.text = "Submit Report"
                        android.util.Log.w("FeedbackSubmission", "HTTP Failed: $errorMessage. Triggering email fallback.")

                        val devEmail = "studytimer737@gmail.com"
                        val emailSubject = "[StudyTimer Feedback - $selectedCategory] v${BuildConfig.VERSION_NAME}"
                        val diagnosticBlock = if (includeDiagnostics) {
                            """

                            -------------------------------------
                            Diagnostic Info (Helps us fix bugs faster):
                            • App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})
                            • Android Version: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})
                            • Device: ${Build.MANUFACTURER} ${Build.MODEL}
                            • Timer Mode Active: ${host.timerMode}
                            • Sync Status: ${if (AuthManager.isLoggedIn(host)) "Online" else "Guest"}
                            -------------------------------------
                            """.trimIndent()
                        } else ""

                        val emailBody = "$userFeedbackText\n$diagnosticBlock"

                        val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
                            data = Uri.parse("mailto:")
                            putExtra(Intent.EXTRA_EMAIL, arrayOf(devEmail))
                            putExtra(Intent.EXTRA_SUBJECT, emailSubject)
                            putExtra(Intent.EXTRA_TEXT, emailBody)
                        }

                        try {
                            AppToast.show(host, "Opening email client to send your feedback...", Toast.LENGTH_LONG)
                            host.startActivity(Intent.createChooser(emailIntent, "Send Feedback via Email..."))
                            dialog.dismiss()
                        } catch (_: Exception) {
                            val clipboard = host.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("StudyTimer Feedback", "To: $devEmail\nSubject: $emailSubject\n\n$emailBody"))
                            AppToast.show(host, "Feedback copied to clipboard! Please email to studytimer737@gmail.com", Toast.LENGTH_LONG)
                            dialog.dismiss()
                        }
                    }
                }
            }
        }

        content.addView(sendBtn)
        content.addView(cooldownWarningText)
        content.addView(urgentEmailBtn)

        val dismissRow = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(6), 0, 0)
        }
        dismissRow.addView(TextView(host).apply {
            text = "Close"
            setTextColor(tintedColor(themeCoordinator.textColor, 170))
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.textColor, 25), 14f)
            isClickable = true
            isFocusable = true
            setOnClickListener { dialog.dismiss() }
        })
        content.addView(dismissRow)

        dialog.setContentView(content)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout((host.resources.displayMetrics.widthPixels * 0.92f).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }

    fun showAppGuideDialog() {
        val dialog = Dialog(host)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground(24f)
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }

        content.addView(TextView(host).apply {
            text = "StudyTimer — How to Use Summary"
            setTextColor(themeCoordinator.textColor)
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(14))
        })

        val scrollView = ScrollView(host).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        val list = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun createGuideCard(sectionNumber: String, sectionTitle: String, bullets: List<Pair<String, String>>) {
            val card = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (themeCoordinator.isDarkMode()) 0x18FFFFFF.toInt() else tintedColor(themeCoordinator.primaryColor, 15))
                    setStroke(dp(1), if (themeCoordinator.isDarkMode()) 0x22FFFFFF.toInt() else tintedColor(themeCoordinator.primaryColor, 40))
                }
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(14))
                }
            }

            val headerRow = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(10))
            }
            headerRow.addView(TextView(host).apply {
                text = "$sectionNumber. $sectionTitle"
                setTextColor(themeCoordinator.primaryColor)
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            card.addView(headerRow)

            for ((itemTitle, itemDesc) in bullets) {
                val itemRow = LinearLayout(host).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(3), 0, dp(3))
                }
                itemRow.addView(TextView(host).apply {
                    text = "• "
                    setTextColor(themeCoordinator.primaryColor)
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, 0, dp(4), 0)
                })
                itemRow.addView(TextView(host).apply {
                    val fullSpannable = android.text.SpannableStringBuilder()
                    val boldSpan = android.text.style.StyleSpan(Typeface.BOLD)
                    val titleFormatted = "$itemTitle: "
                    fullSpannable.append(titleFormatted)
                    fullSpannable.setSpan(boldSpan, 0, titleFormatted.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    fullSpannable.append(itemDesc)
                    text = fullSpannable
                    setTextColor(themeCoordinator.textColor)
                    textSize = 12.5f
                    setLineSpacing(0f, 1.15f)
                    alpha = 0.9f
                })
                card.addView(itemRow)
            }

            list.addView(card)
        }

        createGuideCard(
            "1",
            "Timer Modes & Focus Flow",
            listOf(
                "Subject-Wise Timer" to "Tag each session with subjects, custom color badges & icons to track detailed subject breakdowns.",
                "Pomodoro & Interval Mode" to "Focus intervals with automatic short/long breaks and dynamic contrast timer display.",
                "Custom Countdown" to "Set targeted hours and minutes for timed study sprints, practice tests, and revision blocks.",
                "Stopwatch Mode" to "Open-ended count-up timer with precision lap recordings for flexible study.",
                "Finish Session" to "Long-press safety control: hold to complete and save your session."
            )
        )

        createGuideCard(
            "2",
            "Planner, Goals & Study History",
            listOf(
                "Daily Habit Checklist" to "Create daily study goals, link subjects, set target minutes, and reorder via hold-and-drag.",
                "Weekly Goal History & Calendar" to "Tap any goal to inspect its monthly study calendar or view your full weekly completion history.",
                "Yesterday's Goals Logger" to "Easily retroactively log or adjust completed tasks and habits from the previous day anytime."
            )
        )

        createGuideCard(
            "3",
            "Insights, Heatmap & Calendar",
            listOf(
                "Daily & Weekly Analytics" to "Comprehensive overview of total focus hours, subject distribution pie chart, and daily study rhythms.",
                "Activity Heatmap" to "6-month visual consistency grid highlighting your daily study intensity and habit trends.",
                "Interactive Calendar" to "Explore day-by-day session timelines, individual logs, and goal achievement checkmarks."
            )
        )

        createGuideCard(
            "4",
            "Themes, Display & Widgets",
            listOf(
                "Curated Theme Palettes" to "Sleek Dark, OLED True Black, and High-Contrast Light theme with custom vibrant accents.",
                "Fullscreen Digital Clock" to "Distraction-free full-screen clock with immersive status and navigation bar integration.",
                "Home Screen Widgets" to "Track your daily study progress and launch focus sessions directly from your home screen."
            )
        )

        createGuideCard(
            "5",
            "Offline Privacy & Cloud Backup",
            listOf(
                "100% Offline-First" to "Fast local database ensures all your study logs, streak records, and habits remain strictly private on device.",
                "Google Cloud Sync" to "Optional cloud backup to safely preserve, sync, and restore records across your devices seamlessly.",
                "100% Free & Open" to "Zero advertisements, no subscription paywalls, and fully unlocked features."
            )
        )

        scrollView.addView(list)
        content.addView(scrollView)

        content.addView(Button(host).apply {
            text = "GOT IT! LET'S STUDY"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(themeCoordinator.primaryColor)
            }
            setOnClickListener {
                host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                    .edit().putBoolean("has_seen_app_guide", true).apply()
                dialog.dismiss()
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)).apply {
                setMargins(0, dp(14), 0, 0)
            }
        })

        dialog.setOnDismissListener {
            host.getSharedPreferences("StudyTimerPrefs", Context.MODE_PRIVATE)
                .edit().putBoolean("has_seen_app_guide", true).apply()
        }
        dialog.setContentView(content)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (host.resources.displayMetrics.widthPixels * 0.92f).toInt(),
                (host.resources.displayMetrics.heightPixels * 0.80f).toInt()
            )
        }
        dialog.show()
    }
}
