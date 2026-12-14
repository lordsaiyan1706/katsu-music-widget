package com.katsu.musicwidget.render

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws the rotary volume encoder: a soft-shadowed knurled knob with a
 * position indicator, surrounded by a thin 270° volume arc.
 *
 * Shared by the home-screen widget (as a bitmap) and by [com.katsu.musicwidget.ui.KnobView].
 */
object KnobRenderer {

    const val START_ANGLE = 135f   // 0° = 3 o'clock, clockwise; 135° = bottom-left
    const val SWEEP = 270f

    data class Style(
        val track: Int,
        val arc: Int,
        val arcActive: Int,
        val faceLight: Int,
        val faceDark: Int,
        val knurl: Int,
        val knurlShade: Int,
        val indicator: Int,
        val shadow: Int,
    ) {
        companion object {
            val LIGHT = Style(
                track = 0x40222222, arc = 0xFF2A2A2A.toInt(), arcActive = 0xFFFF6A00.toInt(),
                faceLight = 0xFFFBFAF7.toInt(), faceDark = 0xFFDCD8D1.toInt(),
                knurl = 0xFFE4E0DA.toInt(), knurlShade = 0xFFC3BEB6.toInt(),
                indicator = 0xFF2A2A2A.toInt(), shadow = 0x55000000,
            )
            val DARK = Style(
                track = 0x40FFFFFF, arc = 0xFFE6E4E0.toInt(), arcActive = 0xFFFF6A00.toInt(),
                faceLight = 0xFF4A4A4E.toInt(), faceDark = 0xFF2E2E31.toInt(),
                knurl = 0xFF3A3A3D.toInt(), knurlShade = 0xFF202022.toInt(),
                indicator = 0xFFFF6A00.toInt(), shadow = 0x99000000.toInt(),
            )
        }
    }

    /** Render to a new square bitmap of [sizePx]. [fraction] is 0..1 volume. */
    fun render(sizePx: Int, fraction: Float, style: Style, active: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp), sizePx.toFloat(), fraction, style, active)
        return bmp
    }

    fun draw(canvas: Canvas, size: Float, fraction: Float, style: Style, active: Boolean) {
        val f = fraction.coerceIn(0f, 1f)
        val c = size / 2f
        val arcR = size * 0.445f
        val arcW = (size * 0.022f).coerceAtLeast(1.5f)
        val knobR = size * 0.335f

        // --- volume arc -------------------------------------------------------
        val arcRect = RectF(c - arcR, c - arcR, c + arcR, c + arcR)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = arcW
            strokeCap = Paint.Cap.ROUND
            color = style.track
        }
        canvas.drawArc(arcRect, START_ANGLE, SWEEP, false, p)
        p.color = if (active) style.arcActive else style.arc
        p.strokeWidth = arcW * 1.25f
        if (f > 0.001f) canvas.drawArc(arcRect, START_ANGLE, SWEEP * f, false, p)
        // start dot (the "zero" mark) and level tick marks at min/max
        p.style = Paint.Style.FILL
        p.color = if (active) style.arcActive else style.arc
        val sa = Math.toRadians(START_ANGLE.toDouble())
        canvas.drawCircle(c + arcR * cos(sa).toFloat(), c + arcR * sin(sa).toFloat(), arcW * 1.6f, p)

        // --- speaker glyph at the end of the arc (max volume side) ---------------
        drawSpeaker(canvas, size * 0.875f, size * 0.905f, size * 0.03f, style.arc)

        // --- drop shadow --------------------------------------------------------
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.shadow
            maskFilter = BlurMaskFilter(size * 0.05f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawCircle(c + size * 0.01f, c + size * 0.035f, knobR, shadow)

        // --- knurled skirt ------------------------------------------------------
        val skirt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, c - knobR, 0f, c + knobR, style.knurl, style.knurlShade, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(c, c, knobR, skirt)
        val ridge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (size * 0.006f).coerceAtLeast(1f)
            color = style.knurlShade
        }
        val ridges = 60
        val rotation = START_ANGLE + SWEEP * f
        for (i in 0 until ridges) {
            val a = Math.toRadians((rotation + i * 360f / ridges).toDouble())
            val ca = cos(a).toFloat(); val sa2 = sin(a).toFloat()
            // Ridges are darker on the lower half (light comes from the top).
            ridge.alpha = (110 + 110 * sa2.coerceAtLeast(0f)).toInt()
            canvas.drawLine(c + ca * knobR * 0.9f, c + sa2 * knobR * 0.9f, c + ca * knobR * 0.995f, c + sa2 * knobR * 0.995f, ridge)
        }

        // --- top face -----------------------------------------------------------
        val faceR = knobR * 0.86f
        val face = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(c - faceR * 0.35f, c - faceR * 0.45f, faceR * 1.5f,
                style.faceLight, style.faceDark, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(c, c, faceR, face)
        // subtle concentric machining rings
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (size * 0.004f).coerceAtLeast(0.75f)
            color = Color.argb(14, 0, 0, 0)
        }
        var rr = faceR * 0.92f
        while (rr > faceR * 0.2f) { canvas.drawCircle(c, c, rr, ring); rr -= faceR * 0.09f }
        // rim highlight
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (size * 0.008f).coerceAtLeast(1f)
            shader = LinearGradient(0f, c - faceR, 0f, c + faceR,
                Color.argb(170, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(c, c, faceR, rim)

        // --- indicator dot ------------------------------------------------------
        val ia = Math.toRadians(rotation.toDouble())
        val ir = faceR * 0.72f
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (active) style.arcActive else style.indicator }
        canvas.drawCircle(c + ir * cos(ia).toFloat(), c + ir * sin(ia).toFloat(), size * 0.024f, dot)
    }

    private fun drawSpeaker(canvas: Canvas, cx: Float, cy: Float, u: Float, color: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val body = android.graphics.Path().apply {
            moveTo(cx - 1.6f * u, cy - 0.55f * u)
            lineTo(cx - 0.75f * u, cy - 0.55f * u)
            lineTo(cx + 0.25f * u, cy - 1.35f * u)
            lineTo(cx + 0.25f * u, cy + 1.35f * u)
            lineTo(cx - 0.75f * u, cy + 0.55f * u)
            lineTo(cx - 1.6f * u, cy + 0.55f * u)
            close()
        }
        canvas.drawPath(body, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = (u * 0.38f).coerceAtLeast(1f)
        p.strokeCap = Paint.Cap.ROUND
        canvas.drawArc(RectF(cx - 0.4f * u, cy - 0.85f * u, cx + 1.3f * u, cy + 0.85f * u), -55f, 110f, false, p)
        canvas.drawArc(RectF(cx - 0.6f * u, cy - 1.6f * u, cx + 2.1f * u, cy + 1.6f * u), -55f, 110f, false, p)
    }

    /** Map a touch angle (degrees, 0 = 3 o'clock, clockwise) to a 0..1 fraction, or null in the dead zone. */
    fun fractionForAngle(angleDeg: Float): Float? {
        var a = (angleDeg - START_ANGLE) % 360f
        if (a < 0) a += 360f
        return if (a <= SWEEP) a / SWEEP else null
    }
}
