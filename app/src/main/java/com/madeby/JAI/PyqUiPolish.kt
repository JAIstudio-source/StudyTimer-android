package com.madeby.JAI

import android.annotation.SuppressLint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Shared layout & UI polish helpers for PYQ dialogs (press scale 0.96 / 150ms,
 * circular icon buttons, and concentric segmented controls).
 */
internal object PyqUiPolish {

    private val easeOut = DecelerateInterpolator()

    @SuppressLint("ClickableViewAccessibility")
    fun attachPressScale(view: View, scale: Float = 0.96f, durationMs: Long = 150L) {
        view.setOnTouchListener { v, event ->
            if (!v.isEnabled) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate().scaleX(scale).scaleY(scale)
                        .setDuration(durationMs).setInterpolator(easeOut).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(durationMs).setInterpolator(easeOut).start()
                }
            }
            false
        }
    }

    fun makeCircleIconButton(
        host: MainActivity,
        symbol: String,
        tint: Int,
        bgColor: Int,
        strokeColor: Int,
        contentDesc: String,
        marginStartDp: Int = 8,
        onClick: () -> Unit
    ): TextView {
        fun dp(v: Int): Int = host.dp(v)
        return TextView(host).apply {
            text = symbol
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            contentDescription = contentDesc
            setTextColor(tint)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bgColor)
                setStroke(dp(1), strokeColor)
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                marginStart = dp(marginStartDp)
            }
            isClickable = true
            isFocusable = true
            attachPressScale(this)
            setOnClickListener { onClick() }
        }
    }

    fun makeCircleDrawableButton(
        host: MainActivity,
        iconRes: Int,
        tint: Int,
        bgColor: Int,
        strokeColor: Int,
        contentDesc: String,
        iconSizeDp: Int = 18,
        marginStartDp: Int = 8,
        onClick: () -> Unit
    ): FrameLayout {
        fun dp(v: Int): Int = host.dp(v)
        return FrameLayout(host).apply {
            contentDescription = contentDesc
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bgColor)
                setStroke(dp(1), strokeColor)
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                marginStart = dp(marginStartDp)
            }
            isClickable = true
            isFocusable = true
            attachPressScale(this)
            addView(ImageView(host).apply {
                setImageResource(iconRes)
                setColorFilter(tint)
                layoutParams = FrameLayout.LayoutParams(dp(iconSizeDp), dp(iconSizeDp), Gravity.CENTER)
            })
            setOnClickListener { onClick() }
        }
    }
}
