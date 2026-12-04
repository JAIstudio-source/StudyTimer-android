package com.madeby.JAI

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Permission onboarding dialog & settings intent helper extracted from [AppBlockerSettingsSheet].
 */
internal object AppBlockerPermissionsDialogHelper {

    /**
     * Student-friendly permission dialog with live auto-sync.
     * Simple language, no jargon, and auto-dismisses once both permissions are granted.
     */
    fun showPermissionsDialog(activity: MainActivity, onResult: (Boolean) -> Unit) {
        val theme = activity.themeCoordinator
        val (dialog, root) = DialogFactory.createBaseDialog(activity, theme)
        val isDark = theme.isDarkMode()
        val textColor = theme.textColor
        val primary = theme.primaryColor

        fun dp(v: Int): Int = activity.dp(v)

        var hasCompleted = false

        // Title
        root.addView(TextView(activity).apply {
            text = "App Permissions"
            setTextColor(textColor)
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })

        // Friendly subtitle
        root.addView(TextView(activity).apply {
            text = "StudyTimer needs two permissions to block distracting apps while your timer is running."
            setTextColor(textColor)
            alpha = 0.75f
            textSize = 12.5f
            setPadding(0, dp(6), 0, dp(14))
        })

        // Permission 1: Display Over Other Apps Card (First for easy setup)
        val overlayCard = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }
        val overlayTextLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val overlayTitle = TextView(activity).apply {
            text = "1. Display over apps"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textColor)
        }
        val overlaySubtitle = TextView(activity).apply {
            text = "To show the reminder over blocked apps"
            textSize = 11.5f
            setTextColor(if (isDark) 0x8AFFFFFF.toInt() else 0xFF64748B.toInt())
            setPadding(0, dp(1), 0, 0)
        }
        overlayTextLayout.addView(overlayTitle)
        overlayTextLayout.addView(overlaySubtitle)
        overlayCard.addView(overlayTextLayout)

        val overlayBtn = TextView(activity).apply {
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        overlayCard.addView(overlayBtn)
        root.addView(overlayCard)

        // Permission 2: Usage Access Card (Second; optional for Focus Lock)
        val usageCard = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(12)
            }
        }
        val usageTextLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val usageTitle = TextView(activity).apply {
            text = "2. Usage access"
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(textColor)
        }
        val usageSubtitle = TextView(activity).apply {
            text = "For blocking specific apps (optional for Focus Lock)"
            textSize = 11.5f
            setTextColor(if (isDark) 0x8AFFFFFF.toInt() else 0xFF64748B.toInt())
            setPadding(0, dp(1), 0, 0)
        }
        usageTextLayout.addView(usageTitle)
        usageTextLayout.addView(usageSubtitle)
        usageCard.addView(usageTextLayout)

        val usageBtn = TextView(activity).apply {
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        usageCard.addView(usageBtn)
        root.addView(usageCard)

        // Recommended note shown when only Display Over Apps is granted (Focus Lock fallback)
        val focusLockWarningCard = TextView(activity).apply {
            text = "Recommended: Grant Usage Access so allowed apps still work. Without it, Focus Lock will block all apps if you leave StudyTimer."
            textSize = 12f
            setTextColor(if (isDark) 0xE6FFFFFF.toInt() else 0xFF1E293B.toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.argb(if (isDark) 24 else 18, Color.red(primary), Color.green(primary), Color.blue(primary)))
                setStroke(dp(1), Color.argb(80, Color.red(primary), Color.green(primary), Color.blue(primary)))
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(14)
            }
            visibility = View.GONE
        }
        root.addView(focusLockWarningCard)

        // Bottom Action Row
        val btnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val cancelBtn = TextView(activity).apply {
            text = "Cancel"
            setTextColor(textColor)
            alpha = 0.7f
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            isClickable = true
            setOnClickListener {
                hasCompleted = true
                dialog.dismiss()
                onResult(false)
            }
        }
        btnRow.addView(cancelBtn)

        val spacer = View(activity).apply {
            layoutParams = LinearLayout.LayoutParams(0, 0, 1f)
        }
        btnRow.addView(spacer)

        val proceedBtn = TextView(activity).apply {
            text = "Done"
            setTextColor(ThemeCoordinator.getContrastColor(primary))
            textSize = 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(primary)
            }
            setPadding(dp(18), dp(8), dp(18), dp(8))
            isClickable = true
            setOnClickListener {
                if (AppBlockerManager.hasAllPermissions(activity)) {
                    hasCompleted = true
                    dialog.dismiss()
                    onResult(true)
                } else if (AppBlockerManager.hasOverlayPermission(activity)) {
                    hasCompleted = true
                    dialog.dismiss()
                    AppToast.show(activity, "Focus Lock enabled (no Usage Access)")
                    onResult(true)
                } else {
                    AppToast.show(activity, "Please grant Display over apps permission to proceed")
                }
            }
        }
        btnRow.addView(proceedBtn)
        root.addView(btnRow)

        // Live updater function
        fun updatePermissionsStatus() {
            if (hasCompleted) return
            val hasUsage = AppBlockerManager.hasUsageStatsPermission(activity)
            val hasOverlay = AppBlockerManager.hasOverlayPermission(activity)

            // 1. Usage UI
            if (hasUsage) {
                usageBtn.text = "✓ Granted"
                usageBtn.setTextColor(0xFF10B981.toInt())
                usageBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(0x2410B981.toInt())
                }
                usageBtn.setOnClickListener(null)
                usageCard.background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(if (isDark) 0x1410B981.toInt() else 0x0D10B981.toInt())
                    setStroke(dp(1), 0x3310B981.toInt())
                }
            } else {
                usageBtn.text = "Grant"
                usageBtn.setTextColor(primary)
                usageBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(if (isDark) 0x1FFFFFFF.toInt() else 0x14000000.toInt())
                }
                usageBtn.setOnClickListener {
                    openSettingsSafely(activity, Settings.ACTION_USAGE_ACCESS_SETTINGS)
                }
                usageCard.background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(if (isDark) 0x14FFFFFF.toInt() else 0xFFF1F5F9.toInt())
                    setStroke(dp(1), if (isDark) 0x22FFFFFF.toInt() else 0xFFE2E8F0.toInt())
                }
            }

            // 2. Overlay UI
            if (hasOverlay) {
                overlayBtn.text = "✓ Granted"
                overlayBtn.setTextColor(0xFF10B981.toInt())
                overlayBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(0x2410B981.toInt())
                }
                overlayBtn.setOnClickListener(null)
                overlayCard.background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(if (isDark) 0x1410B981.toInt() else 0x0D10B981.toInt())
                    setStroke(dp(1), 0x3310B981.toInt())
                }
            } else {
                overlayBtn.text = "Grant"
                overlayBtn.setTextColor(primary)
                overlayBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(if (isDark) 0x1FFFFFFF.toInt() else 0x14000000.toInt())
                }
                overlayBtn.setOnClickListener {
                    openSettingsSafely(activity, Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                }
                overlayCard.background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(if (isDark) 0x14FFFFFF.toInt() else 0xFFF1F5F9.toInt())
                    setStroke(dp(1), if (isDark) 0x22FFFFFF.toInt() else 0xFFE2E8F0.toInt())
                }
            }

            // 3. Auto-Proceed when both are granted; allow Focus Lock when only Overlay is granted
            focusLockWarningCard.visibility = if (!hasUsage && hasOverlay) View.VISIBLE else View.GONE
            if (hasUsage && hasOverlay) {
                hasCompleted = true
                HapticFeedbackHelper.performMicroHaptic(activity)
                proceedBtn.text = "Granted ✓"
                proceedBtn.setTextColor(Color.WHITE)
                proceedBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(0xFF10B981.toInt())
                }
                root.postDelayed({
                    if (dialog.isShowing) {
                        dialog.dismiss()
                        onResult(true)
                    }
                }, 350L)
            } else if (hasOverlay) {
                proceedBtn.text = "Continue with Focus Lock"
                proceedBtn.setTextColor(ThemeCoordinator.getContrastColor(primary))
                proceedBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(primary)
                }
            } else {
                proceedBtn.text = "Done"
                proceedBtn.setTextColor(ThemeCoordinator.getContrastColor(primary))
                proceedBtn.background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(primary)
                }
            }
        }

        // Initial setup
        updatePermissionsStatus()

        // 1. Lifecycle Observer for ON_RESUME
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                updatePermissionsStatus()
            }
        }
        activity.lifecycle.addObserver(lifecycleObserver)

        // 2. Window Focus Listener
        val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (hasFocus) {
                updatePermissionsStatus()
            }
        }
        dialog.window?.decorView?.viewTreeObserver?.addOnWindowFocusChangeListener(focusListener)

        // 3. Safe 350ms Polling fallback while dialog is visible
        val pollHandler = Handler(Looper.getMainLooper())
        val pollRunnable = object : Runnable {
            override fun run() {
                if (dialog.isShowing && !hasCompleted) {
                    updatePermissionsStatus()
                    pollHandler.postDelayed(this, 350L)
                }
            }
        }
        pollHandler.postDelayed(pollRunnable, 350L)

        dialog.setOnDismissListener {
            pollHandler.removeCallbacks(pollRunnable)
            activity.lifecycle.removeObserver(lifecycleObserver)
            try {
                dialog.window?.decorView?.viewTreeObserver?.removeOnWindowFocusChangeListener(focusListener)
            } catch (_: Exception) {}
        }

        dialog.show()
    }

    fun openSettingsSafely(activity: android.app.Activity, action: String) {
        AppBlockerManager.suppressFocusLockForPermissionGrant = true
        try {
            val intent = Intent(action).apply {
                data = Uri.parse("package:${activity.packageName}")
            }
            activity.startActivity(intent)
        } catch (_: Exception) {
            try {
                activity.startActivity(Intent(action))
            } catch (_: Exception) {
                AppBlockerManager.suppressFocusLockForPermissionGrant = false
                AppToast.show(activity, "Settings screen unavailable on this device.")
            }
        }
    }
}
