package com.katsu.musicwidget.widget

import android.content.Context
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import com.katsu.musicwidget.R

/**
 * Measures a widget layout at the exact size the launcher gives it, by
 * inflating the same RemoteViews locally. This tells us how many pixels the
 * title / artist / artwork / knob slots really have, so the pixel-font and
 * dithered bitmaps can be rendered 1:1 for that size (no blurry scaling,
 * correct ellipsizing) on any launcher and density.
 */
object WidgetMetrics {

    data class Slots(
        val title: Int,
        val artist: Int,
        val label: Int,
        val art: Int,
        val knob: Int,
        val badge: Int,
        /** Inner width of the display panel. */
        val display: Int,
        /** Inner height of the display panel. */
        val displayHeight: Int = 0,
        /** Available / required width of the transport row (< 1 means the buttons overflow). */
        val transportFit: Float = 1f,
    )

    private val cache = LruCache<String, Slots>(24)

    fun measure(context: Context, key: String, widthPx: Int, heightPx: Int, skeleton: () -> RemoteViews): Slots {
        cache.get(key)?.let { return it }
        val slots = try {
            val parent = FrameLayout(context)
            val view = skeleton().apply(context, parent)
            parent.addView(view, ViewGroup.LayoutParams(widthPx, heightPx))
            parent.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
            )
            parent.layout(0, 0, widthPx, heightPx)
            fun w(id: Int) = view.findViewById<View>(id)?.let { it.width - it.paddingLeft - it.paddingRight } ?: 0
            fun h(id: Int) = view.findViewById<View>(id)?.let { it.height - it.paddingTop - it.paddingBottom } ?: 0
            Slots(
                title = w(R.id.title),
                artist = w(R.id.artist),
                label = w(R.id.now_label),
                art = minOf(h(R.id.art).takeIf { it > 0 } ?: Int.MAX_VALUE, w(R.id.art).takeIf { it > 0 } ?: Int.MAX_VALUE)
                    .let { if (it == Int.MAX_VALUE) 0 else it },
                knob = minOf(w(R.id.knob), h(R.id.knob)),
                badge = h(R.id.source_icon),
                display = w(R.id.display),
                displayHeight = h(R.id.display),
                transportFit = transportFit(view.findViewById(R.id.transport)),
            )
        } catch (e: Exception) {
            // Should never happen; fall back to a conservative guess so the widget still renders.
            val d = context.resources.displayMetrics.density
            Slots((90 * d).toInt(), (90 * d).toInt(), (80 * d).toInt(), (40 * d).toInt(), (56 * d).toInt(), (10 * d).toInt(), (150 * d).toInt())
        }
        cache.put(key, slots)
        return slots
    }

    private fun transportFit(row: ViewGroup?): Float {
        if (row == null) return 1f
        val need = requiredWidth(row)
        return if (need <= 0) 1f else (row.width.toFloat() / need).coerceAtMost(1f)
    }

    /** Width the row's fixed-size buttons ask for (nested groups summed, since they get squeezed). */
    private fun requiredWidth(group: ViewGroup): Int {
        var need = group.paddingLeft + group.paddingRight
        for (i in 0 until group.childCount) {
            val c = group.getChildAt(i)
            if (c.visibility == View.GONE) continue
            val lp = c.layoutParams as? ViewGroup.MarginLayoutParams
            val own = when (c) {
                // Stacked twins (the play / favourite state flippers) overlap: take the widest.
                is android.widget.FrameLayout -> (0 until c.childCount).maxOfOrNull { j ->
                    c.getChildAt(j).let { k -> if (k is ViewGroup) requiredWidth(k) else k.measuredWidth }
                } ?: 0
                is ViewGroup -> requiredWidth(c)
                else -> c.measuredWidth
            }
            need += own + (lp?.leftMargin ?: 0) + (lp?.rightMargin ?: 0)
        }
        return need
    }

    fun clear() = cache.evictAll()
}
