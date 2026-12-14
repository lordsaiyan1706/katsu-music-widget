package com.katsu.musicwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import org.robolectric.RuntimeEnvironment
import com.katsu.musicwidget.audio.Volume
import com.katsu.musicwidget.design.WidgetTheme
import com.katsu.musicwidget.media.NowPlaying
import com.katsu.musicwidget.prefs.Prefs
import com.katsu.musicwidget.widget.WidgetDims
import com.katsu.musicwidget.widget.WidgetRenderer
import com.katsu.musicwidget.widget.WidgetSize
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Renders every widget size through the real RemoteViews pipeline (inflate →
 * apply → measure → draw) with Robolectric's native graphics, and writes PNGs
 * to docs/previews. Run with: ./gradlew testDebugUnitTest
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class WidgetRenderTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val outDir = File(System.getProperty("previews.dir") ?: "build/previews").apply { mkdirs() }

    private fun sampleArt(): Bitmap {
        // Synthetic artwork (sunset + palm silhouette) so no third-party images are needed.
        val s = 300
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, s.toFloat(), Color.rgb(250, 190, 120), Color.rgb(40, 20, 60), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), p)
        p.shader = null
        p.color = Color.rgb(255, 230, 170)
        c.drawCircle(s * 0.5f, s * 0.62f, s * 0.26f, p)
        p.color = Color.rgb(40, 20, 60)
        var y = s * 0.55f
        while (y < s * 0.9f) { c.drawRect(0f, y, s.toFloat(), y + s * 0.018f, p); y += s * 0.045f }
        p.color = Color.rgb(10, 10, 10)
        c.drawRect(0f, s * 0.82f, s.toFloat(), s.toFloat(), p)
        val trunk = Path().apply {
            moveTo(s * 0.70f, s.toFloat()); quadTo(s * 0.64f, s * 0.6f, s * 0.76f, s * 0.28f)
            lineTo(s * 0.79f, s * 0.29f); quadTo(s * 0.69f, s * 0.6f, s * 0.76f, s.toFloat()); close()
        }
        c.drawPath(trunk, p)
        for (k in 0 until 6) {
            c.save(); c.rotate(-150f + k * 52f, s * 0.775f, s * 0.285f)
            c.drawOval(s * 0.775f, s * 0.265f, s * 1.02f, s * 0.31f, p); c.restore()
        }
        return b
    }

    private fun np(playing: Boolean = true) = NowPlaying(
        access = NowPlaying.Access.GRANTED,
        packageName = "com.example.player",
        title = "Blinding Lights",
        artist = "The Weeknd",
        art = sampleArt(),
        isPlaying = playing,
        positionMs = 134_000,
        positionUpdateElapsed = android.os.SystemClock.elapsedRealtime(),
        durationMs = 200_000,
        like = NowPlaying.Toggle.OFF,
        shuffle = NowPlaying.Toggle.ON,
        repeat = NowPlaying.Repeat.OFF,
    )

    private fun render(size: WidgetSize, dims: WidgetDims, state: NowPlaying, theme: WidgetTheme, name: String): Bitmap {
        val prefs = Prefs(context)
        val result = WidgetRenderer.build(
            WidgetRenderer.Request(context, size, dims, state, theme, Volume.Level(9, 0, 15), prefs)
        )
        val d = context.resources.displayMetrics.density
        val w = (dims.widthDp * d).roundToInt()
        val h = (dims.heightDp * d).roundToInt()
        val parent = FrameLayout(context)
        val v = result.views.apply(context, parent)
        parent.addView(v, FrameLayout.LayoutParams(w, h))
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        parent.draw(Canvas(bmp))
        FileOutputStream(File(outDir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bmp
    }

    @Test fun renderAllSizesLight() {
        for (size in WidgetSize.entries) {
            val bmp = render(size, WidgetDims.default(size), np(), WidgetTheme.LIGHT, "widget_${size.label.replace("×", "x")}_light")
            assertTrue(bmp.width > 0)
        }
    }

    @Test fun renderAllSizesDark() {
        for (size in WidgetSize.entries) {
            render(size, WidgetDims.default(size), np(playing = false), WidgetTheme.DARK, "widget_${size.label.replace("×", "x")}_dark")
        }
    }

    @Test fun renderStates() {
        render(WidgetSize.S2x2, WidgetDims.default(WidgetSize.S2x2), NowPlaying.NO_ACCESS, WidgetTheme.LIGHT, "state_2x2_no_access")
        render(WidgetSize.S2x2, WidgetDims.default(WidgetSize.S2x2), NowPlaying.IDLE, WidgetTheme.LIGHT, "state_2x2_idle")
        render(WidgetSize.S4x2, WidgetDims.default(WidgetSize.S4x2), np().copy(art = null, title = "Ünïcödé — a much longer title than fits", like = NowPlaying.Toggle.ON, repeat = NowPlaying.Repeat.ONE), WidgetTheme.LIGHT, "state_4x2_long_noart")
        // Typical phone cell sizes (Pixel-like 5-column grid) and a large tablet size.
        render(WidgetSize.S2x2, WidgetDims(170f, 230f), np(), WidgetTheme.LIGHT, "resize_2x2_phone")
        render(WidgetSize.S4x2, WidgetDims(340f, 230f), np(), WidgetTheme.LIGHT, "resize_4x2_phone")
        render(WidgetSize.S1x1, WidgetDims(80f, 100f), np(), WidgetTheme.LIGHT, "resize_1x1_phone")
        render(WidgetSize.S2x1, WidgetDims(170f, 100f), np(), WidgetTheme.LIGHT, "resize_2x1_phone")
        render(WidgetSize.S4x1, WidgetDims(340f, 90f), np(), WidgetTheme.LIGHT, "resize_4x1_phone")
        render(WidgetSize.S4x2, WidgetDims(520f, 260f), np(), WidgetTheme.LIGHT, "resize_4x2_tablet")
        // 2x1 stretched across four columns (as placed on a real phone)
        render(WidgetSize.S2x1, WidgetDims(370f, 165f), np(), WidgetTheme.LIGHT, "resize_2x1_wide")
    }
}
