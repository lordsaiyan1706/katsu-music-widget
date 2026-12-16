package com.katsu.musicwidget.widget

import android.content.Context
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.katsu.musicwidget.render.PixelFont
import kotlin.math.roundToInt

/**
 * Marquee for the pixel display. RemoteViews can't scroll or animate text, so a
 * line that doesn't fit is rendered once as a strip and cut into [FRAMES]
 * windows (dwell at the start, scroll, dwell at the end). The windows go into the
 * frames of a ViewFlipper that the launcher flips on its own: the app isn't woken
 * up while text scrolls. Scroll steps are whole font pixels, like an LED ticker.
 *
 * Frames are ALPHA_8 (1 byte/px) and tinted with a colour filter, which keeps the
 * RemoteViews bitmap payload small.
 */
object Ticker {

    const val FRAMES = 28
    private const val DWELL_START = 6
    private const val DWELL_END = 4
    const val SCROLL_INTERVAL_MS = 130
    const val STILL_INTERVAL_MS = 3_600_000

    private val idCache = HashMap<String, IntArray>()

    @Suppress("DiscouragedApi")
    private fun frameIds(context: Context, name: String): IntArray = idCache.getOrPut(name) {
        IntArray(FRAMES) { i -> context.resources.getIdentifier("${name}_f$i", "id", context.packageName) }
    }

    /** First frame id, for measuring passes. */
    fun firstFrame(context: Context, name: String) = frameIds(context, name)[0]

    /**
     * @param name    "title" or "artist" (the flipper id; frames are `<name>_f0..`)
     * @param scroll  allow scrolling (only while playing)
     * @return true if the text scrolls
     */
    fun apply(
        context: Context, rv: RemoteViews, flipperId: Int, name: String,
        text: String, dot: Int, widthPx: Int, maxLines: Int, color: Int, scroll: Boolean,
    ): Boolean {
        val dpi = context.resources.displayMetrics.densityDpi
        val ids = frameIds(context, name)
        val w = widthPx.coerceAtLeast(dot * PixelFont.ADVANCE)
        val scrolling = scroll && !PixelFont.fits(text, dot, w, maxLines)
        val frames: List<Bitmap> = if (!scrolling) {
            val still = alpha(PixelFont.render(text, dot, w, maxLines, densityDpi = dpi), dpi)
            List(FRAMES) { still }
        } else {
            val strip = PixelFont.renderStrip(text, dot, densityDpi = dpi)
            val overflow = (strip.width - w).coerceAtLeast(0)
            val steps = FRAMES - DWELL_START - DWELL_END
            val windows = (0 until steps).map { k ->
                // Snap to whole font pixels so glyphs move like a dot-matrix ticker.
                val x = ((overflow * k / (steps - 1f)) / dot).roundToInt() * dot
                alpha(Bitmap.createBitmap(strip, x.coerceIn(0, overflow), 0, minOf(w, strip.width), strip.height), dpi)
            }
            List(DWELL_START) { windows.first() } + windows + List(DWELL_END) { windows.last() }
        }
        frames.forEachIndexed { i, b ->
            rv.setImageViewBitmap(ids[i], b)
            rv.setInt(ids[i], "setColorFilter", color)
        }
        // No setDisplayedChild: Android re-sends the widget's full RemoteViews on every partial
        // update, and resetting the frame there would restart the scroll every progress tick.
        // A freshly inflated flipper starts at frame 0 anyway.
        rv.setInt(flipperId, "setFlipInterval", if (scrolling) SCROLL_INTERVAL_MS else STILL_INTERVAL_MS)
        return scrolling
    }

    private fun alpha(b: Bitmap, dpi: Int): Bitmap = b.extractAlpha().also { it.density = dpi }
}
