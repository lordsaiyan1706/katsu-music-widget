package com.katsu.musicwidget.render

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import kotlin.random.Random

/**
 * Draws the device body. At build time (see ChromeAssetsTest + tools/make_chrome.py)
 * this produces the stretchable 9-patch enclosure and the screw / LED / tab images
 * the widgets use, so the launcher scales the body to its real size and no large
 * bitmap travels with every update. The body has: soft ambient + contact shadow, the
 * orange slider tab, a thick plastic bevel along the bottom edge, the matte face
 * with a gentle top light, fine grain, a highlight rim and four screws.
 *
 * Layer-list drawables can't blur, so this is what gives the widgets their
 * physical, toy-like depth. Results are cached per size/theme.
 */
object EnclosureRenderer {

    /** Face rectangle insets in dp (must match the widget layouts' enclosure margins). */
    const val INSET_SIDE = 6f
    const val INSET_TOP = 8f
    const val INSET_BOTTOM = 15f
    /** Visible bevel thickness below the face, in dp (part of INSET_BOTTOM). */
    const val BEVEL = 5.5f
    const val RADIUS = 20f

    data class Palette(
        val faceTop: Int, val faceBottom: Int,
        val bevelTop: Int, val bevelBottom: Int,
        val rim: Int, val edgeLine: Int,
        val shadow: Int, val shadowAlpha: Float,
        val grainAlpha: Int,
        val screwOuter: Int, val screwInner: Int, val screwSlot: Int,
    ) {
        companion object {
            val LIGHT = Palette(
                faceTop = Color.rgb(238, 233, 226), faceBottom = Color.rgb(225, 219, 211),
                bevelTop = Color.rgb(196, 188, 178), bevelBottom = Color.rgb(162, 153, 143),
                rim = Color.argb(200, 255, 255, 255), edgeLine = Color.argb(40, 60, 40, 20),
                shadow = Color.rgb(60, 42, 25), shadowAlpha = 0.42f, grainAlpha = 22,
                screwOuter = Color.rgb(52, 47, 42), screwInner = Color.rgb(132, 125, 117), screwSlot = Color.rgb(36, 32, 28),
            )
            val DARK = Palette(
                faceTop = Color.rgb(60, 60, 63), faceBottom = Color.rgb(45, 45, 48),
                bevelTop = Color.rgb(30, 30, 32), bevelBottom = Color.rgb(18, 18, 19),
                rim = Color.argb(70, 255, 255, 255), edgeLine = Color.argb(90, 0, 0, 0),
                shadow = Color.rgb(0, 0, 0), shadowAlpha = 0.7f, grainAlpha = 16,
                screwOuter = Color.rgb(20, 20, 22), screwInner = Color.rgb(98, 98, 102), screwSlot = Color.rgb(14, 14, 15),
            )
        }
    }

    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private val grainTile: Bitmap by lazy {
        val s = 96
        val r = Random(11)
        val px = IntArray(s * s) {
            if (r.nextBoolean()) Color.argb(r.nextInt(255), 0, 0, 0) else Color.argb(r.nextInt(255), 255, 255, 255)
        }
        Bitmap.createBitmap(px, s, s, Bitmap.Config.ARGB_8888)
    }

    /**
     * @param tabWidthDp / tabEndDp  orange tab size and distance from the right edge (0 = none)
     */
    fun render(
        widthPx: Int, heightPx: Int, density: Float, palette: Palette, dark: Boolean,
        tabWidthDp: Float, tabEndDp: Float, grain: Boolean, led: Boolean = false, screws: Boolean = true,
    ): Bitmap {
        val key = "$widthPx:$heightPx:$density:$dark:$tabWidthDp:$tabEndDp:$grain:$led:$screws"
        cache.get(key)?.let { return it }
        val bmp = Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        bmp.density = (density * 160).toInt()
        draw(Canvas(bmp), widthPx.toFloat(), heightPx.toFloat(), density, palette, tabWidthDp, tabEndDp, grain, led, screws)
        cache.put(key, bmp)
        return bmp
    }

    private fun draw(c: Canvas, w: Float, h: Float, d: Float, p: Palette, tabW: Float, tabEnd: Float, grain: Boolean, led: Boolean, screws: Boolean) {
        val l = INSET_SIDE * d
        val t = INSET_TOP * d
        val r = w - INSET_SIDE * d
        val faceBottom = h - INSET_BOTTOM * d
        val bodyBottom = faceBottom + BEVEL * d
        val rad = RADIUS * d
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // 1. Shadows: wide ambient + tight contact, warm-tinted.
        fun shadow(dy: Float, blur: Float, alpha: Float, inset: Float) {
            paint.reset(); paint.isAntiAlias = true
            paint.color = Color.argb((255 * alpha).toInt(), Color.red(p.shadow), Color.green(p.shadow), Color.blue(p.shadow))
            paint.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            c.drawRoundRect(l + inset, t + dy, r - inset, bodyBottom + dy, rad, rad, paint)
        }
        shadow(6f * d, 7f * d, p.shadowAlpha * 0.8f, 2.5f * d)
        shadow(2.2f * d, 2.2f * d, p.shadowAlpha * 0.75f, 1.5f * d)
        paint.maskFilter = null

        // 2. Orange slider tab, tucked behind the top edge.
        if (tabW > 0f) {
            val tr = r - tabEnd * d
            val tl = tr - tabW * d
            val tt = t - 6.5f * d
            paint.reset(); paint.isAntiAlias = true
            paint.shader = LinearGradient(0f, tt, 0f, t + 4 * d,
                intArrayOf(Color.rgb(255, 150, 80), Color.rgb(255, 106, 0), Color.rgb(214, 80, 0)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            c.drawRoundRect(tl, tt, tr, t + 6 * d, 3.5f * d, 3.5f * d, paint)
            paint.shader = null
            paint.color = Color.argb(110, 255, 255, 255)
            c.drawRoundRect(tl + 2 * d, tt + 0.8f * d, tr - 2 * d, tt + 1.8f * d, d, d, paint)
        }

        // 3. Bevel (the plastic's side wall, visible along the bottom).
        paint.reset(); paint.isAntiAlias = true
        paint.shader = LinearGradient(0f, faceBottom - rad, 0f, bodyBottom, p.bevelTop, p.bevelBottom, Shader.TileMode.CLAMP)
        c.drawRoundRect(l, t, r, bodyBottom, rad, rad, paint)

        // 4. Face.
        val face = RectF(l, t, r, faceBottom)
        val facePath = Path().apply { addRoundRect(face, rad, rad, Path.Direction.CW) }
        paint.shader = LinearGradient(0f, t, 0f, faceBottom, p.faceTop, p.faceBottom, Shader.TileMode.CLAMP)
        c.drawPath(facePath, paint)
        // soft studio light from the top-left
        paint.shader = RadialGradient(l + (r - l) * 0.25f, t, maxOf(r - l, faceBottom - t) * 0.9f,
            Color.argb(if (p.grainAlpha > 20) 70 else 25, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        c.drawPath(facePath, paint)
        // darker falloff toward the bottom edge (curvature into the bevel)
        paint.shader = LinearGradient(0f, faceBottom - 10 * d, 0f, faceBottom,
            Color.argb(0, 0, 0, 0), Color.argb(28, 40, 25, 10), Shader.TileMode.CLAMP)
        c.drawPath(facePath, paint)
        paint.shader = null

        // 5. Grain.
        if (grain) {
            c.save(); c.clipPath(facePath)
            paint.shader = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            paint.alpha = p.grainAlpha
            c.drawRect(face, paint)
            c.restore()
            paint.shader = null; paint.alpha = 255
        }

        // 6. Rims: bright top highlight, dark seam where face meets bevel.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.1f * d
        paint.shader = LinearGradient(0f, t, 0f, t + rad * 1.5f, p.rim, Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(l + 0.6f * d, t + 0.6f * d, r - 0.6f * d, faceBottom - 0.6f * d), rad, rad, paint)
        paint.shader = LinearGradient(0f, faceBottom - rad, 0f, faceBottom, Color.argb(0, 0, 0, 0), p.edgeLine, Shader.TileMode.CLAMP)
        paint.strokeWidth = 0.9f * d
        c.drawRoundRect(face, rad, rad, paint)
        paint.shader = null
        paint.style = Paint.Style.FILL

        // 7. Status LED, left of the slider tab: a recessed lens, lit orange while playing.
        if (tabW > 0f) {
            val lx = r - tabEnd * d - tabW * d - 7f * d
            val ly = t + 5f * d
            val lr = 1.5f * d
            val lp = Paint(Paint.ANTI_ALIAS_FLAG)
            lp.color = Color.argb(110, 255, 255, 255)
            c.drawCircle(lx, ly + 0.45f * d, lr + 0.7f * d, lp)       // lower lip highlight
            lp.color = Color.argb(160, 30, 22, 14)
            c.drawCircle(lx, ly, lr + 0.6f * d, lp)                    // bezel
            if (led) {
                lp.color = Color.argb(70, 255, 106, 0)
                lp.maskFilter = BlurMaskFilter(2.4f * d, BlurMaskFilter.Blur.NORMAL)
                c.drawCircle(lx, ly, lr * 1.6f, lp)                    // faint glow, kept tight
                lp.maskFilter = null
                lp.shader = RadialGradient(lx - lr * 0.3f, ly - lr * 0.3f, lr * 1.3f,
                    Color.rgb(255, 196, 140), Color.rgb(255, 106, 0), Shader.TileMode.CLAMP)
            } else {
                lp.shader = RadialGradient(lx - lr * 0.3f, ly - lr * 0.3f, lr * 1.3f,
                    Color.rgb(120, 104, 92), Color.rgb(58, 48, 40), Shader.TileMode.CLAMP)
            }
            c.drawCircle(lx, ly, lr, lp)
        }

        // 8. Screws.
        val si = 9f * d
        if (screws) for ((sx, sy) in listOf(l + si to t + si, r - si to t + si, l + si to faceBottom - si, r - si to faceBottom - si)) {
            screw(c, sx, sy, 3.3f * d, p)
        }
    }

    private fun screw(c: Canvas, x: Float, y: Float, rad: Float, p: Palette) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // countersink: light lip below, dark above
        paint.color = Color.argb(120, 255, 255, 255)
        c.drawCircle(x, y + rad * 0.18f, rad * 1.12f, paint)
        paint.color = p.screwOuter
        c.drawCircle(x, y, rad, paint)
        paint.shader = RadialGradient(x - rad * 0.3f, y - rad * 0.35f, rad * 0.9f,
            Color.rgb(200, 194, 186), p.screwInner, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, rad * 0.68f, paint)
        paint.shader = null
        paint.color = p.screwSlot
        paint.strokeWidth = rad * 0.26f
        paint.strokeCap = Paint.Cap.ROUND
        val k = rad * 0.42f
        c.drawLine(x - k, y - k, x + k, y + k, paint)
        c.drawLine(x + k, y - k, x - k, y + k, paint)
    }

    // ------------------------------------------------------------------ separate parts (asset export)

    /** One screw with its countersink, centred in a square of [sizePx]. */
    fun renderScrew(sizePx: Int, density: Float, palette: Palette): Bitmap =
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).also {
            screw(Canvas(it), sizePx / 2f, sizePx / 2f, 3.3f * density, palette)
        }

    /** The status LED lens (with its glow when [on]), centred in a square of [sizePx]. */
    fun renderLed(sizePx: Int, density: Float, on: Boolean): Bitmap =
        Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b)
            val lx = sizePx / 2f; val ly = sizePx / 2f; val d = density; val lr = 1.5f * d
            val lp = Paint(Paint.ANTI_ALIAS_FLAG)
            lp.color = Color.argb(110, 255, 255, 255); c.drawCircle(lx, ly + 0.45f * d, lr + 0.7f * d, lp)
            lp.color = Color.argb(160, 30, 22, 14); c.drawCircle(lx, ly, lr + 0.6f * d, lp)
            if (on) {
                lp.color = Color.argb(70, 255, 106, 0)
                lp.maskFilter = BlurMaskFilter(2.4f * d, BlurMaskFilter.Blur.NORMAL)
                c.drawCircle(lx, ly, lr * 1.6f, lp)
                lp.maskFilter = null
                lp.shader = RadialGradient(lx - lr * 0.3f, ly - lr * 0.3f, lr * 1.3f, Color.rgb(255, 196, 140), Color.rgb(255, 106, 0), Shader.TileMode.CLAMP)
            } else {
                lp.shader = RadialGradient(lx - lr * 0.3f, ly - lr * 0.3f, lr * 1.3f, Color.rgb(120, 104, 92), Color.rgb(58, 48, 40), Shader.TileMode.CLAMP)
            }
            c.drawCircle(lx, ly, lr, lp)
        }

    /** The orange slider tab, [wPx] x [hPx] (its lower part hides behind the body). */
    fun renderTab(wPx: Int, hPx: Int, density: Float): Bitmap =
        Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b); val d = density
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, 0f, 0f, hPx.toFloat(),
                intArrayOf(Color.rgb(255, 150, 80), Color.rgb(255, 106, 0), Color.rgb(214, 80, 0)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            c.drawRoundRect(0f, 0f, wPx.toFloat(), hPx.toFloat() + 4 * d, 3.5f * d, 3.5f * d, p)
            p.shader = null
            p.color = Color.argb(110, 255, 255, 255)
            c.drawRoundRect(2 * d, 0.8f * d, wPx - 2 * d, 1.8f * d, d, d, p)
        }
}
