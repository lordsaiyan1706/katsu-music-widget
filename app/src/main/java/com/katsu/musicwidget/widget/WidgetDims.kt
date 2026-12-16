package com.katsu.musicwidget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import kotlin.math.roundToInt

/** The on-screen size of one widget instance, in dp, as reported by the launcher. */
data class WidgetDims(val widthDp: Float, val heightDp: Float) {

    fun widthPx(density: Float) = (widthDp * density).roundToInt()
    fun heightPx(density: Float) = (heightDp * density).roundToInt()

    /** Uniform scale for tactile controls relative to the design size. */
    fun scale(size: WidgetSize): Float =
        minOf(widthDp / size.designWidthDp, heightDp / size.designHeightDp).coerceIn(0.72f, 1.5f)

    companion object {
        /** Typical portrait cell sizes, used when a launcher reports nothing. */
        fun default(size: WidgetSize) = WidgetDims(size.designWidthDp, size.designHeightDp)

        fun of(manager: AppWidgetManager, id: Int, size: WidgetSize, context: Context? = null): WidgetDims =
            from(manager.getAppWidgetOptions(id), size).let { if (context != null) sane(it, context) else it }

        /**
         * Some launchers report sizes in pixels instead of dp. A widget can't be wider or
         * taller than the screen, so a value beyond it is treated as pixels.
         */
        fun sane(d: WidgetDims, context: Context): WidgetDims {
            val m = context.resources.displayMetrics
            val maxW = maxOf(m.widthPixels, m.heightPixels) / m.density * 1.05f
            return if (d.widthDp > maxW || d.heightDp > maxW) WidgetDims(d.widthDp / m.density, d.heightDp / m.density) else d
        }

        fun from(options: Bundle?, size: WidgetSize): WidgetDims {
            if (options == null) return default(size)
            if (Build.VERSION.SDK_INT >= 31) {
                @Suppress("DEPRECATION")
                val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                // Prefer the portrait size: the narrowest reported width.
                sizes?.minByOrNull { it.width }?.let { if (it.width > 0 && it.height > 0) return WidgetDims(it.width, it.height) }
            }
            // Pre-12 contract: portrait = minWidth × maxHeight.
            val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            return if (w > 0 && h > 0) WidgetDims(w.toFloat(), h.toFloat()) else default(size)
        }
    }
}
