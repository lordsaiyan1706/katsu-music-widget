package com.katsu.musicwidget.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.roundToInt

/** The temporary "VOL nn%" screen shown on the display while the knob turns. */
object VolumeReadout {

    private const val LIT = 0xFFE6E6E6.toInt()
    private const val DIM = 0xFF3A3A3A.toInt()
    private const val ACCENT = 0xFFFF6A00.toInt()

    fun render(widthPx: Int, heightPx: Int, fraction: Float, densityDpi: Int): Bitmap {
        val w = widthPx.coerceAtLeast(8)
        val h = heightPx.coerceAtLeast(8)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { density = densityDpi }
        val c = Canvas(bmp)
        val pct = (fraction.coerceIn(0f, 1f) * 100).roundToInt()
        // Big percentage sized to the display, small label above, segmented level bar below.
        val big = (h / 4.2f / 7f).toInt().coerceAtLeast(1).coerceAtMost((w / 6f / 6f).toInt().coerceAtLeast(1))
        val small = (big / 2).coerceAtLeast(1)
        val label = PixelFont.render("VOLUME", small, w, 1, 0xFF9A9A9A.toInt())
        val value = PixelFont.render("$pct%", big, w, 1, LIT)
        val barH = (big * 2).coerceAtLeast(2)
        val gap = big * 2
        val total = label.height + gap / 2 + value.height + gap + barH
        var y = ((h - total) / 2f).coerceAtLeast(0f)
        c.drawBitmap(label, (w - label.width) / 2f, y, null); y += label.height + gap / 2
        c.drawBitmap(value, (w - value.width) / 2f, y, null); y += value.height + gap
        val segs = 20
        val barW = (w * 0.78f)
        val segW = barW / segs
        val x0 = (w - barW) / 2f
        val p = Paint()
        val lit = (fraction * segs).roundToInt()
        for (i in 0 until segs) {
            p.color = when {
                i >= lit -> DIM
                i == lit - 1 -> ACCENT // the "needle"
                else -> LIT
            }
            c.drawRect(x0 + i * segW, y, x0 + (i + 1) * segW - big.coerceAtLeast(1), y + barH, p)
        }
        label.recycle(); value.recycle()
        return bmp
    }
}
