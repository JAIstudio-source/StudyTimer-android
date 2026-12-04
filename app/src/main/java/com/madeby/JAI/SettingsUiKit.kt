package com.madeby.JAI

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.switchmaterial.SwitchMaterial

/**
 * Shared UI building blocks (section labels, dividers, cards, rows, action chips)
 * used by [SettingsPanelBuilder] and its extracted tab helpers.
 */
internal class SettingsUiKit(
    val host: MainActivity,
    val builder: SettingsPanelBuilder,
    val isBrightSurface: Boolean
) {
    private val themeCoordinator get() = host.themeCoordinator
    private fun dp(v: Int): Int = UiStyleUtils.dp(host, v)
    private fun tintedColor(color: Int, alpha: Int): Int = UiStyleUtils.tintedColor(color, alpha)

    fun createSectionLabel(title: String): TextView =
        UiStyleUtils.createSectionLabel(
            context = host,
            title = title,
            textColor = if (isBrightSurface) 0xFF334155.toInt() else themeCoordinator.primaryColor,
            textSizeSp = 12f,
            topPaddingDp = 18,
            endPaddingDp = 6,
            bottomPaddingDp = 8
        )

    fun createDivider(): View =
        UiStyleUtils.createDivider(
            context = host,
            color = if (themeCoordinator.isDarkMode()) {
                Color.parseColor("#22232B")
            } else {
                tintedColor(themeCoordinator.textColor, 25)
            },
            heightPx = dp(1),
            horizontalMarginPx = 0,
            useDrawableBackground = true
        )

    fun createSettingsCard(): LinearLayout {
        return LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = themeCoordinator.createCardBackground(20f)
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
    }

    fun createSettingsRow(
        icon: String,
        title: String,
        subtitle: String,
        trailingView: View? = null
    ): LinearLayout {
        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            val outVal = android.util.TypedValue()
            host.theme.resolveAttribute(android.R.attr.selectableItemBackground, outVal, true)
            setBackgroundResource(outVal.resourceId)
        }
        if (icon.isNotEmpty()) {
            row.addView(TextView(host).apply {
                text = icon
                textSize = 20f
                setPadding(0, 0, dp(14), 0)
            })
        }
        val textCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(host).apply {
            text = title
            setTextColor(themeCoordinator.textColor)
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        if (subtitle.isNotBlank()) {
            textCol.addView(TextView(host).apply {
                text = subtitle
                setTextColor(themeCoordinator.textColor)
                alpha = 0.65f
                textSize = 12f
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(textCol)
        if (trailingView != null) {
            if (trailingView is SwitchMaterial) {
                trailingView.background = null
                trailingView.isFocusable = false
                trailingView.defaultFocusHighlightEnabled = false
                if (trailingView.contentDescription.isNullOrEmpty()) {
                    trailingView.contentDescription = "$title toggle"
                }
                row.background = null
                row.isFocusable = false
                row.defaultFocusHighlightEnabled = false
                row.setOnClickListener {
                    trailingView.toggle()
                }
            }
            row.addView(trailingView)
        }
        return row
    }

    fun createActionChip(text: String): TextView {
        return TextView(host).apply {
            this.text = text
            setTextColor(themeCoordinator.primaryColor)
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = themeCoordinator.createGlassChip(tintedColor(themeCoordinator.primaryColor, 38), 12f)
            setPadding(dp(11), dp(5), dp(11), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(10), 0, 0, 0)
            }
        }
    }

    fun createSettingsRowWithView(
        customIconView: View,
        title: String,
        subtitle: String,
        trailingView: View? = null
    ): LinearLayout {
        val row = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            val outVal = android.util.TypedValue()
            host.theme.resolveAttribute(android.R.attr.selectableItemBackground, outVal, true)
            setBackgroundResource(outVal.resourceId)
        }
        row.addView(customIconView)
        val textCol = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(host).apply {
            text = title
            setTextColor(themeCoordinator.textColor)
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        if (subtitle.isNotBlank()) {
            textCol.addView(TextView(host).apply {
                text = subtitle
                setTextColor(themeCoordinator.textColor)
                alpha = 0.65f
                textSize = 12f
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(textCol)
        if (trailingView != null) {
            if (trailingView is SwitchMaterial) {
                trailingView.background = null
                trailingView.isFocusable = false
                trailingView.defaultFocusHighlightEnabled = false
                if (trailingView.contentDescription.isNullOrEmpty()) {
                    trailingView.contentDescription = "$title toggle"
                }
                row.background = null
                row.isFocusable = false
                row.defaultFocusHighlightEnabled = false
                row.setOnClickListener {
                    trailingView.toggle()
                }
            }
            row.addView(trailingView)
        }
        return row
    }
}
