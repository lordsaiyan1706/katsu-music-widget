package com.katsu.musicwidget.render

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.LruCache
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Converts album artwork into the monochrome, dithered "pixel display" look:
 * downsample → luminance with auto-contrast → Floyd–Steinberg 1-bit dither →
 * nearest-neighbour upscale. Results are cached per (key, size).
 */
object DitherArt {

    private const val LIT = 0xFFE6E6E6.toInt()
    private const val DARK = 0xFF0F0F0F.toInt()

    private val cache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    /**
     * Cheap content signature: metadata bitmaps are re-created on every read, so
     * identity can't be used as a cache key. 25 sampled pixels + size is plenty.
     */
    fun signature(b: Bitmap): Int {
        var h = 31 * b.width + b.height
        for (y in 0 until 5) for (x in 0 until 5) {
            h = 31 * h + b.getPixel((b.width - 1) * x / 4, (b.height - 1) * y / 4)
        }
        return h
    }

    /**
     * @param grid  dither resolution (pixels per side of the "LCD")
     * @param outPx output side in device pixels (rounded up to a multiple of grid)
     */
    fun dither(source: Bitmap, key: String, grid: Int, outPx: Int): Bitmap {
        val cacheKey = "$key@$grid/$outPx"
        cache.get(cacheKey)?.let { return it }

        // 1. centre-crop to square and downsample with filtering
        val side = min(source.width, source.height)
        val small = Bitmap.createBitmap(grid, grid, Bitmap.Config.ARGB_8888)
        Canvas(small).drawBitmap(
            source,
            Rect((source.width - side) / 2, (source.height - side) / 2,
                (source.width + side) / 2, (source.height + side) / 2),
            Rect(0, 0, grid, grid),
            Paint(Paint.FILTER_BITMAP_FLAG)
        )
        val px = IntArray(grid * grid)
        small.getPixels(px, 0, grid, 0, 0, grid, grid)
        small.recycle()

        // 2. luminance + auto-contrast (2nd–98th percentile stretch)
        val lum = FloatArray(px.size) { i ->
            val c = px[i]
            val a = Color.alpha(c) / 255f
            (0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)) / 255f * a
        }
        val sorted = lum.sortedArray()
        val lo = sorted[(sorted.size * 0.02f).toInt()]
        val hi = sorted[((sorted.size - 1) * 0.98f).toInt()]
        val range = max(hi - lo, 0.15f)
        for (i in lum.indices) {
            val v = ((lum[i] - lo) / range).coerceIn(0f, 1f)
            lum[i] = Math.pow(v.toDouble(), 0.9).toFloat()
        }

        // 3. Floyd–Steinberg error diffusion (serpentine)
        val bits = BooleanArray(px.size)
        for (y in 0 until grid) {
            val ltr = y % 2 == 0
            var x = if (ltr) 0 else grid - 1
            while (if (ltr) x < grid else x >= 0) {
                val i = y * grid + x
                val old = lum[i]
                val on = old >= 0.5f
                bits[i] = on
                val err = old - if (on) 1f else 0f
                val dir = if (ltr) 1 else -1
                fun push(dx: Int, dy: Int, w: Float) {
                    val nx = x + dx * dir; val ny = y + dy
                    if (nx in 0 until grid && ny < grid) lum[ny * grid + nx] += err * w
                }
                push(1, 0, 7 / 16f); push(-1, 1, 3 / 16f); push(0, 1, 5 / 16f); push(1, 1, 1 / 16f)
                x += dir
            }
        }
        val out = expand(bits, grid, outPx)
        cache.put(cacheKey, out)
        return out
    }

    /** Nearest-neighbour upscale of a 1-bit grid to a crisp ARGB bitmap. */
    private fun expand(bits: BooleanArray, grid: Int, outPx: Int): Bitmap {
        val scale = max(1, (outPx + grid - 1) / grid)
        val size = grid * scale
        val row = IntArray(size)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until grid) {
            for (x in 0 until grid) {
                val c = if (bits[y * grid + x]) LIT else DARK
                for (k in 0 until scale) row[x * scale + k] = c
            }
            for (k in 0 until scale) bmp.setPixels(row, 0, size, 0, y * scale + k, size, 1)
        }
        return bmp
    }

    /**
     * Pixel-art placeholder for tracks without artwork: a dithered vinyl record.
     * Drawn procedurally in greyscale and pushed through the same dither path so
     * it is indistinguishable in style from real artwork.
     */
    fun placeholder(grid: Int, outPx: Int, variant: Int = 0): Bitmap {
        val key = "placeholder-$variant"
        cache.get("$key@$grid/$outPx")?.let { return it }
        val s = 256
        val src = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(src)
        c.drawColor(Color.rgb(18, 18, 18))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = s * 0.5f; val cy = s * 0.5f
        if (variant == 1) {
            // "setup needed": a pixel padlock
            p.color = Color.rgb(230, 230, 230)
            p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.07f
            c.drawArc(cx - s * 0.16f, s * 0.2f, cx + s * 0.16f, s * 0.52f, 180f, 180f, false, p)
            p.style = Paint.Style.FILL
            c.drawRoundRect(cx - s * 0.25f, s * 0.42f, cx + s * 0.25f, s * 0.78f, s * 0.04f, s * 0.04f, p)
            p.color = Color.rgb(18, 18, 18)
            c.drawCircle(cx, s * 0.58f, s * 0.04f, p)
            c.drawRect(cx - s * 0.015f, s * 0.58f, cx + s * 0.015f, s * 0.67f, p)
        } else {
            // vinyl: radial sheen, grooves, label, spindle
            p.shader = RadialGradient(cx - s * 0.12f, cy - s * 0.12f, s * 0.48f,
                intArrayOf(Color.rgb(120, 120, 120), Color.rgb(40, 40, 40), Color.rgb(25, 25, 25)),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, s * 0.44f, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f
            var r = s * 0.42f
            var k = 0
            while (r > s * 0.18f) {
                p.color = if (k % 2 == 0) Color.rgb(10, 10, 10) else Color.rgb(90, 90, 90)
                c.drawCircle(cx, cy, r, p)
                r -= s * 0.028f; k++
            }
            p.style = Paint.Style.FILL
            p.color = Color.rgb(235, 235, 235)
            c.drawCircle(cx, cy, s * 0.15f, p)
            p.color = Color.rgb(150, 150, 150)
            c.drawCircle(cx, cy, s * 0.09f, p)
            p.color = Color.rgb(10, 10, 10)
            c.drawCircle(cx, cy, s * 0.025f, p)
        }
        val out = dither(src, key, grid, outPx)
        src.recycle()
        return out
    }

    /**
     * The source player's icon as a tiny monochrome pixel badge (the "app glyph" in the
     * top-right of the display). Uses the themed monochrome layer when available.
     */
    fun sourceBadge(context: Context, packageName: String, outPx: Int): Bitmap? {
        val key = "badge-$packageName@$outPx"
        cache.get(key)?.let { return it }
        val drawable: Drawable = try {
            context.packageManager.getApplicationIcon(packageName)
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        val grid = 16
        val monochrome = if (Build.VERSION.SDK_INT >= 33 && drawable is AdaptiveIconDrawable) drawable.monochrome else null
        val src = Bitmap.createBitmap(grid * 4, grid * 4, Bitmap.Config.ARGB_8888)
        val c = Canvas(src)
        if (monochrome != null) {
            // Monochrome layers are drawn on a 108dp canvas with a 72dp safe zone.
            val inset = (src.width * 0.18f).roundToInt()
            monochrome.setBounds(-inset, -inset, src.width + inset, src.height + inset)
            monochrome.setTint(Color.WHITE)
            monochrome.draw(c)
        } else {
            drawable.setBounds(0, 0, src.width, src.height)
            drawable.draw(c)
        }
        val small = Bitmap.createScaledBitmap(src, grid, grid, true)
        src.recycle()
        val px = IntArray(grid * grid)
        small.getPixels(px, 0, grid, 0, 0, grid, grid)
        small.recycle()
        val bits = BooleanArray(px.size) { i ->
            val col = px[i]
            val a = Color.alpha(col)
            if (monochrome != null) a > 110
            else a > 110 && (0.2126f * Color.red(col) + 0.7152f * Color.green(col) + 0.0722f * Color.blue(col)) > 70f
        }
        val scale = max(1, outPx / grid)
        val size = grid * scale
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until grid) for (x in 0 until grid) {
            if (!bits[y * grid + x]) continue
            for (dy in 0 until scale) for (dx in 0 until scale) bmp.setPixel(x * scale + dx, y * scale + dy, LIT)
        }
        cache.put(key, bmp)
        return bmp
    }
}
