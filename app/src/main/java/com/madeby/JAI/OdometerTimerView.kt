package com.madeby.JAI

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.ceil
import kotlin.math.max

/**
 * Single-line odometer timer display that smoothly rolls changed digits vertically
 * while keeping colons, labels, and digit widths rock-steady (tabular).
 */
class OdometerTimerView(context: Context) : View(context) {

    private data class Slot(
        var currentChar: Char,
        var oldChar: Char,
        var progress: Float, // 1f = settled on currentChar, 0f..1f = animating from oldChar -> currentChar
        var direction: Int   // +1 = roll up (old exits top, new enters bottom), -1 = roll down
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        fontFeatureSettings = "tnum"
    }
    private val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        fontFeatureSettings = "tnum"
    }

    private var slots: MutableList<Slot> = mutableListOf()
    private var animator: ValueAnimator? = null
    private var cachedDigitAdvance: Float = 0f
    private var cachedMeasureKey: String = ""

    var gravity: Int = Gravity.CENTER
    var isSingleLine: Boolean = true
    var maxLines: Int = 1

    var textSize: Float = 64f
        set(value) {
            if (field != value) {
                field = value
                paint.textSize = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    value,
                    resources.displayMetrics
                )
                cachedMeasureKey = ""
                requestLayout()
                invalidate()
            }
        }

    var typeface: Typeface?
        get() = paint.typeface
        set(value) {
            if (paint.typeface != value) {
                paint.typeface = value
                cachedMeasureKey = ""
                requestLayout()
                invalidate()
            }
        }

    var fontFeatureSettings: String?
        get() = paint.fontFeatureSettings
        set(value) {
            paint.fontFeatureSettings = value ?: "tnum"
            cachedMeasureKey = ""
            requestLayout()
            invalidate()
        }

    var text: CharSequence = ""
        set(value) {
            val next = value.toString()
            if (field.toString() == next && slots.size == next.length) return
            val prev = field.toString()
            field = next
            applyTextTransition(prev, next)
        }

    init {
        paint.textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            textSize,
            resources.displayMetrics
        )
    }

    fun setTextColor(color: Int) {
        if (paint.color != color) {
            paint.color = color
            invalidate()
        }
    }

    fun setShadowLayer(radius: Float, dx: Float, dy: Float, shadowColor: Int) {
        paint.setShadowLayer(radius, dx, dy, shadowColor)
        invalidate()
    }

    private fun animatorsEnabled(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ValueAnimator.areAnimatorsEnabled()
            } else {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                ) > 0f
            }
        } catch (_: Exception) {
            true
        }
    }

    private fun applyTextTransition(prev: String, next: String) {
        val canAnimate = prev.isNotEmpty() &&
            prev.length == next.length &&
            animatorsEnabled() &&
            isAttachedToWindow

        if (!canAnimate) {
            animator?.cancel()
            slots = next.map { Slot(it, it, 1f, 1) }.toMutableList()
            requestLayout()
            invalidate()
            return
        }

        // Preserve any non-changing slots, animate only characters that changed.
        val newSlots = ArrayList<Slot>(next.length)
        var anyAnimated = false
        for (i in next.indices) {
            val oldCh = prev[i]
            val newCh = next[i]
            if (oldCh == newCh) {
                newSlots.add(Slot(newCh, newCh, 1f, 1))
            } else {
                val dir = computeRollDirection(oldCh, newCh)
                newSlots.add(Slot(newCh, oldCh, 0f, dir))
                anyAnimated = true
            }
        }
        slots = newSlots

        if (!anyAnimated) {
            invalidate()
            return
        }

        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 210L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { va ->
                val p = va.animatedValue as Float
                for (s in slots) {
                    if (s.progress < 1f) s.progress = p
                }
                invalidate()
            }
            start()
        }
        invalidate()
    }

    private fun computeRollDirection(oldCh: Char, newCh: Char): Int {
        if (oldCh in '0'..'9' && newCh in '0'..'9') {
            val o = oldCh - '0'
            val n = newCh - '0'
            if (o == 9 && n == 0) return 1
            if (o == 0 && n == 9) return -1
            return if (n > o) 1 else -1
        }
        return 1
    }

    private fun ensureDigitAdvance(targetPaint: Paint): Float {
        if (targetPaint === paint) {
            val key = "${paint.textSize}:${paint.typeface?.hashCode() ?: 0}:${paint.fontFeatureSettings}"
            if (key == cachedMeasureKey && cachedDigitAdvance > 0f) return cachedDigitAdvance
            cachedMeasureKey = key
            var maxW = 0f
            for (d in '0'..'9') {
                val w = targetPaint.measureText(d.toString())
                if (w > maxW) maxW = w
            }
            cachedDigitAdvance = maxW
            return maxW
        }
        var maxW = 0f
        for (d in '0'..'9') {
            val w = targetPaint.measureText(d.toString())
            if (w > maxW) maxW = w
        }
        return maxW
    }

    private fun measureTextAdvance(textStr: String, targetPaint: Paint): Float {
        if (textStr.isEmpty()) return 0f
        val digitW = ensureDigitAdvance(targetPaint)
        var total = 0f
        for (ch in textStr) {
            total += if (ch in '0'..'9') digitW else targetPaint.measureText(ch.toString())
        }
        return total
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val fm = paint.fontMetrics
        val textH = ceil((fm.descent - fm.ascent).toDouble()).toInt()
        val desiredH = max(1, textH + paddingTop + paddingBottom)
        val desiredW = max(1, ceil(measureTextAdvance(text.toString(), paint).toDouble()).toInt() + paddingLeft + paddingRight)

        val measuredW = resolveSize(desiredW, widthMeasureSpec)
        val measuredH = resolveSize(desiredH, heightMeasureSpec)
        setMeasuredDimension(measuredW, measuredH)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val str = text.toString()
        if (str.isEmpty() || slots.isEmpty()) return

        val availW = (width - paddingLeft - paddingRight).toFloat().coerceAtLeast(1f)
        val availH = (height - paddingTop - paddingBottom).toFloat().coerceAtLeast(1f)

        drawPaint.set(paint)
        val rawW = measureTextAdvance(str, drawPaint)
        if (rawW > availW && rawW > 0f) {
            drawPaint.textSize = drawPaint.textSize * (availW / rawW) * 0.98f
        }

        val fm = drawPaint.fontMetrics
        val lineHeight = (fm.descent - fm.ascent).coerceAtLeast(1f)
        val digitW = ensureDigitAdvance(drawPaint)
        val totalW = measureTextAdvance(str, drawPaint)

        val contentLeft = paddingLeft.toFloat()
        val contentTop = paddingTop.toFloat()
        val startX = when (gravity and Gravity.HORIZONTAL_GRAVITY_MASK) {
            Gravity.START, Gravity.LEFT -> contentLeft
            Gravity.END, Gravity.RIGHT -> contentLeft + availW - totalW
            else -> contentLeft + (availW - totalW) / 2f
        }
        val baselineY = contentTop + (availH - (fm.descent + fm.ascent)) / 2f

        val clipTop = (baselineY + fm.ascent - lineHeight * 0.08f).coerceAtLeast(0f)
        val clipBottom = (baselineY + fm.descent + lineHeight * 0.08f).coerceAtMost(height.toFloat())

        canvas.save()
        canvas.clipRect(contentLeft, clipTop, (width - paddingRight).toFloat(), clipBottom)

        val baseAlpha = paint.alpha
        var cursorX = startX
        val rollDist = lineHeight * 0.85f

        for (i in slots.indices) {
            val slot = slots[i]
            val ch = slot.currentChar
            val slotW = if (ch in '0'..'9') digitW else drawPaint.measureText(ch.toString())
            val centerX = cursorX + slotW / 2f

            if (slot.progress >= 0.999f || slot.oldChar == slot.currentChar) {
                drawPaint.alpha = baseAlpha
                canvas.drawText(ch.toString(), centerX, baselineY, drawPaint)
            } else {
                val p = slot.progress.coerceIn(0f, 1f)
                val dir = slot.direction
                // Outgoing character
                val oldOffsetY = -dir * rollDist * p
                val oldAlpha = (baseAlpha * (1f - p)).toInt().coerceIn(0, 255)
                if (oldAlpha > 0) {
                    drawPaint.alpha = oldAlpha
                    canvas.drawText(slot.oldChar.toString(), centerX, baselineY + oldOffsetY, drawPaint)
                }
                // Incoming character
                val newOffsetY = dir * rollDist * (1f - p)
                val newAlpha = (baseAlpha * p).toInt().coerceIn(0, 255)
                if (newAlpha > 0) {
                    drawPaint.alpha = newAlpha
                    canvas.drawText(ch.toString(), centerX, baselineY + newOffsetY, drawPaint)
                }
            }
            cursorX += slotW
        }

        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator?.cancel()
        animator = null
    }
}
