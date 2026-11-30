package com.madeby.JAI

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView

/**
 * Reusable themed wheel time picker dialog replacing Android's default clock-dial TimePickerDialog.
 */
object WheelTimePickerDialog {

    fun show(
        context: Context,
        initialHour24: Int,
        initialMinute: Int,
        is24Hour: Boolean? = null,
        title: String = "Select Time",
        onTimeSelected: (hourOfDay: Int, minute: Int) -> Unit
    ) {
        val themeCoordinator = ThemeCoordinator(context).apply { applyThemeCoordinates() }
        val isDark = themeCoordinator.isDarkMode()
        val use24Hour = is24Hour ?: TimeFormat.is24Hour(context)

        val themedCtx = ContextThemeWrapper(
            context,
            if (isDark) android.R.style.Theme_Material_Dialog else android.R.style.Theme_Material_Light_Dialog
        )

        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val dialog = Dialog(context).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
        }

        fun tinted(c: Int, alpha: Int): Int =
            Color.argb(alpha.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

        val dialogSurfaceColor = if (isDark) 0xFF12131A.toInt() else 0xFFFFFFFF.toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(dialogSurfaceColor)
                setStroke(
                    dp(1),
                    tinted(themeCoordinator.textColor, if (isDark) 28 else 22)
                )
            }
        }

        val titleView = TextView(context).apply {
            text = title
            textSize = 17f
            typeface = themeCoordinator.getAppTypeface(isBold = true)
            setTextColor(themeCoordinator.textColor)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, 0, 0, dp(14))
        }
        root.addView(titleView)

        val clampedHour = initialHour24.coerceIn(0, 23)
        val clampedMinute = initialMinute.coerceIn(0, 59)

        val wheelFrame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val selectionHighlight = View(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(44),
                Gravity.CENTER
            )
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(tinted(themeCoordinator.primaryColor, if (isDark) 34 else 24))
                setStroke(dp(1), tinted(themeCoordinator.primaryColor, 70))
            }
        }
        wheelFrame.addView(selectionHighlight)

        val wheelsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        fun styleNumberPicker(np: NumberPicker) {
            np.descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                np.textColor = themeCoordinator.textColor
                np.textSize = 20f * density
                np.selectionDividerHeight = 0
            } else {
                for (i in 0 until np.childCount) {
                    val child = np.getChildAt(i)
                    if (child is EditText) {
                        child.setTextColor(themeCoordinator.textColor)
                        child.textSize = 20f
                    }
                }
            }
        }

        val hourPicker = NumberPicker(themedCtx).apply {
            if (use24Hour) {
                minValue = 0
                maxValue = 23
                value = clampedHour
                setFormatter { String.format("%02d", it) }
            } else {
                minValue = 1
                maxValue = 12
                val h12 = clampedHour % 12
                value = if (h12 == 0) 12 else h12
                setFormatter { String.format("%02d", it) }
            }
            wrapSelectorWheel = true
            layoutParams = LinearLayout.LayoutParams(dp(74), dp(164))
            styleNumberPicker(this)
        }

        val colonView = TextView(context).apply {
            text = ":"
            textSize = 22f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(themeCoordinator.textColor)
            gravity = Gravity.CENTER
            setPadding(dp(4), 0, dp(4), dp(2))
        }

        val minutePicker = NumberPicker(themedCtx).apply {
            minValue = 0
            maxValue = 59
            value = clampedMinute
            setFormatter { String.format("%02d", it) }
            wrapSelectorWheel = true
            layoutParams = LinearLayout.LayoutParams(dp(74), dp(164))
            styleNumberPicker(this)
        }

        wheelsRow.addView(hourPicker)
        wheelsRow.addView(colonView)
        wheelsRow.addView(minutePicker)

        var amPmPicker: NumberPicker? = null
        if (!use24Hour) {
            val ap = NumberPicker(themedCtx).apply {
                minValue = 0
                maxValue = 1
                displayedValues = arrayOf("AM", "PM")
                value = if (clampedHour >= 12) 1 else 0
                wrapSelectorWheel = false
                layoutParams = LinearLayout.LayoutParams(dp(72), dp(164)).apply {
                    marginStart = dp(10)
                }
                styleNumberPicker(this)
            }
            amPmPicker = ap
            wheelsRow.addView(ap)
        }

        wheelFrame.addView(wheelsRow)
        root.addView(wheelFrame)

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(14), 0, 0)
        }

        val cancelBtn = Button(context).apply {
            text = "Cancel"
            isAllCaps = false
            textSize = 14f
            typeface = themeCoordinator.getAppTypeface(isBold = true)
            setTextColor(tinted(themeCoordinator.textColor, 180))
            background = null
            setOnClickListener { dialog.dismiss() }
        }

        val confirmBtn = Button(context).apply {
            text = "Set"
            isAllCaps = false
            textSize = 14f
            typeface = themeCoordinator.getAppTypeface(isBold = true)
            setTextColor(ThemeCoordinator.getContrastColor(themeCoordinator.primaryColor))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(themeCoordinator.primaryColor)
            }
            setPadding(dp(20), dp(8), dp(20), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(40)
            ).apply {
                marginStart = dp(8)
            }
            setOnClickListener {
                val finalHour24 = if (use24Hour) {
                    hourPicker.value
                } else {
                    val h12 = hourPicker.value % 12
                    val isPm = (amPmPicker?.value ?: 0) == 1
                    if (isPm) h12 + 12 else h12
                }
                val finalMin = minutePicker.value
                dialog.dismiss()
                onTimeSelected(finalHour24, finalMin)
            }
        }

        btnRow.addView(cancelBtn)
        btnRow.addView(confirmBtn)
        root.addView(btnRow)

        dialog.setContentView(root)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        val width = (context.resources.displayMetrics.widthPixels * 0.88f).toInt().coerceAtMost(dp(340))
        dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
