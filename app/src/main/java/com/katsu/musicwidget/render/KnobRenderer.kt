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
        val ridge: Int,
        val indicator: Int,
        val shadow: Int,
    ) {
        companion object {
            val LIGHT = Style(
                track = 0x30221A12, arc = 0xFF1C1A18.toInt(), arcActive = 0xFFFF6A00.toInt(),
                faceLight = 0xFFF4F1EC.toInt(), faceDark = 0xFFD2CBC3.toInt(),
                knurl = 0xFFCFC8BF.toInt(), knurlShade = 0xFF948B81.toInt(), ridge = 0xFF6E655C.toInt(),
                indicator = 0xFF2A2622.toInt(), shadow = 0x7A3C2A19,
            )
            val DARK = Style(
                track = 0x40FFFFFF, arc = 0xFFE6E4E0.toInt(), arcActive = 0xFFFF6A00.toInt(),
                faceLight = 0xFF4A4A4E.toInt(), faceDark = 0xFF2E2E31.toInt(),
                knurl = 0xFF3A3A3D.toInt(), knurlShade = 0xFF1A1A1C.toInt(), ridge = 0xFF0E0E0F.toInt(),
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
        val knobR = size * 0.32f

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
        p.strokeWidth = arcW * 1.1f
        if (f > 0.001f) canvas.drawArc(arcRect, START_ANGLE, SWEEP * f, false, p)
        // start dot (the "zero" mark) and level tick marks at min/max
        p.style = Paint.Style.FILL
        p.color = if (active) style.arcActive else style.arc
        val sa = Math.toRadians(START_ANGLE.toDouble())
        canvas.drawCircle(c + arcR * cos(sa).toFloat(), c + arcR * sin(sa).toFloat(), arcW * 1.6f, p)

        // --- speaker glyph at the end of the arc (max volume side) ---------------
        drawSpeaker(canvas, size * 0.875f, size * 0.905f, size * 0.03f, style.arc)

        // --- shadow: wide soft + tight contact --------------------------------
        val depth = size * 0.045f
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.shadow
            maskFilter = BlurMaskFilter(size * 0.06f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawCircle(c + size * 0.012f, c + depth + size * 0.05f, knobR * 0.98f, shadow)
        shadow.maskFilter = BlurMaskFilter(size * 0.015f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawCircle(c, c + depth + size * 0.012f, knobR, shadow)

        // --- cylinder side wall with knurling -----------------------------------
        val side = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(c - knobR, 0f, c + knobR, 0f,
                intArrayOf(style.knurlShade, style.knurl, style.knurlShade), floatArrayOf(0f, 0.38f, 1f), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(c, c + depth, knobR, side)
        canvas.drawRect(c - knobR, c, c + knobR, c + depth, side)
        val rotation = START_ANGLE + SWEEP * f
        val ridge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (size * 0.006f).coerceAtLeast(1f)
            color = style.ridge
        }
        val ridges = 72
        for (i in 0 until ridges) {
            val a = Math.toRadians((rotation + i * 360f / ridges).toDouble())
            val ca = cos(a).toFloat(); val sa2 = sin(a).toFloat()
            if (sa2 < -0.15f) continue // hidden behind the face
            ridge.alpha = (90 + 140 * sa2.coerceAtLeast(0f)).toInt()
            val x = c + ca * knobR * 0.995f
            canvas.drawLine(x, c + sa2 * knobR * 0.99f, x, c + depth + sa2 * knobR * 0.99f, ridge)
        }

        // --- top face -------------------------------------------------------------
        val face = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(c - knobR * 0.35f, c - knobR * 0.45f, knobR * 1.6f,
                style.faceLight, style.faceDark, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(c, c, knobR, face)
        // serrated rim seen from above
        ridge.strokeWidth = (size * 0.005f).coerceAtLeast(1f)
        for (i in 0 until ridges) {
            val a = Math.toRadians((rotation + i * 360f / ridges).toDouble())
            val ca = cos(a).toFloat(); val sa2 = sin(a).toFloat()
            ridge.alpha = (60 + 70 * ((sa2 + 1f) / 2f)).toInt()
            canvas.drawLine(c + ca * knobR * 0.93f, c + sa2 * knobR * 0.93f, c + ca * knobR, c + sa2 * knobR, ridge)
        }
        val faceR = knobR * 0.9f
        // shallow dish
        val dish = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, c - faceR, 0f, c + faceR,
                Color.argb(26, 0, 0, 0), Color.argb(40, 255, 255, 255), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(c, c, faceR * 0.97f, dish)
        // rim highlight
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (size * 0.008f).coerceAtLeast(1f)
            shader = LinearGradient(0f, c - knobR, 0f, c + knobR,
                Color.argb(190, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(c, c, knobR * 0.995f, rim)

        // --- indicator dot ------------------------------------------------------
        val ia = Math.toRadians(rotation.toDouble())
        val ir = faceR * 0.7f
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
