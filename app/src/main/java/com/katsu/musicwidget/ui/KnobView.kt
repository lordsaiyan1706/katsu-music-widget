package com.katsu.musicwidget.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.katsu.musicwidget.render.KnobRenderer
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Full rotary encoder for the in-app volume panel. Drag around the knob to turn it
 * (relative rotation, so grabbing it never makes the value jump); each detent emits
 * a haptic tick and reports a new step through [onStepChanged].
 */
class KnobView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    var style: KnobRenderer.Style = KnobRenderer.Style.LIGHT
        set(value) { field = value; invalidate() }

    /** Number of discrete steps (e.g. max media volume index − min). */
    var steps: Int = 15
    var onStepChanged: ((Int) -> Unit)? = null

    private var fraction = 0f
    private var active = false
    private var lastAngle = 0f
    private var lastStep = -1
    private var animator: ValueAnimator? = null

    val step: Int get() = (fraction * steps).roundToInt()

    /** Animate to a step set from outside (e.g. hardware volume keys). */
    fun setStep(step: Int, animate: Boolean = true) {
        val target = if (steps == 0) 0f else step.toFloat() / steps
        lastStep = step
        animator?.cancel()
        if (!animate) { fraction = target; invalidate(); return }
        animator = ValueAnimator.ofFloat(fraction, target).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener { fraction = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val s = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) w else minOf(w, h)
        setMeasuredDimension(s, s)
    }

    override fun onDraw(canvas: Canvas) {
        KnobRenderer.draw(canvas, width.toFloat(), fraction, style, active)
    }

    private fun angleOf(e: MotionEvent): Float =
        Math.toDegrees(atan2((e.y - height / 2f).toDouble(), (e.x - width / 2f).toDouble())).toFloat()

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                animator?.cancel()
                lastAngle = angleOf(e)
                active = true
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val a = angleOf(e)
                var delta = a - lastAngle
                if (delta > 180f) delta -= 360f
                if (delta < -180f) delta += 360f
                lastAngle = a
                fraction = (fraction + delta / KnobRenderer.SWEEP).coerceIn(0f, 1f)
                val s = step
                if (s != lastStep) {
                    lastStep = s
                    performHapticFeedback(
                        if (s == 0 || s == steps) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK
                    )
                    onStepChanged?.invoke(s)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                active = false
                setStep(step) // snap to the detent
                performClick()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean = super.performClick()
}
