package com.madeby.JAI

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Shared UI sizing, color manipulation, ripple/drawable, section label, and divider helpers.
 */
internal object UiStyleUtils {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun dpF(context: Context, value: Float): Float =
        value * context.resources.displayMetrics.density

    fun tintedColor(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    fun lightenColor(color: Int, amount: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[2] = (hsv[2] + (1f - hsv[2]) * amount).coerceIn(0f, 1f)
        hsv[1] = (hsv[1] * (1f - amount * 0.45f)).coerceIn(0f, 1f)
        return Color.HSVToColor(hsv)
    }

    fun darkenColor(color: Int, amount: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[2] = (hsv[2] * (1f - amount)).coerceIn(0f, 1f)
        return Color.HSVToColor(hsv)
    }

    fun rippleBackground(themeCoordinator: ThemeCoordinator, color: Int): Drawable {
        if (themeCoordinator.isBubbleStyle()) {
            return themeCoordinator.createButtonBackground(color)
        }
        val shape = themeCoordinator.createGlowGradient(color, 80f)
        return RippleDrawable(
            ColorStateList.valueOf(Color.argb(90, 255, 255, 255)),
            shape,
            shape
        )
    }

    fun createSectionLabel(
        context: Context,
        title: String,
        textColor: Int,
        textSizeSp: Float = 14f,
        topPaddingDp: Int = 16,
        endPaddingDp: Int = 0,
        bottomPaddingDp: Int = 8
    ): TextView {
        return TextView(context).apply {
            text = title
            setTextColor(textColor)
            textSize = textSizeSp
            letterSpacing = 0.15f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setPadding(dp(context, 6), dp(context, topPaddingDp), dp(context, endPaddingDp), dp(context, bottomPaddingDp))
        }
    }

    fun createDivider(
        context: Context,
        color: Int,
        heightPx: Int = 1,
        horizontalMarginPx: Int = 28,
        useDrawableBackground: Boolean = false
    ): View {
        return View(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx).apply {
                if (horizontalMarginPx != 0) {
                    setMargins(horizontalMarginPx, 0, horizontalMarginPx, 0)
                }
            }
            if (useDrawableBackground) {
                background = GradientDrawable().apply { setColor(color) }
            } else {
                setBackgroundColor(color)
            }
        }
    }
}
