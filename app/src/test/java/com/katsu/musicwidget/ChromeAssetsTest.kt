package com.katsu.musicwidget

import android.graphics.Bitmap
import com.katsu.musicwidget.render.EnclosureRenderer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Exports the enclosure parts from EnclosureRenderer at xxxhdpi (4 px/dp) into
 * app/build/chrome. tools/make_chrome.py turns them into the 9-patch and part
 * drawables the widgets use. Keeps one source of truth for the body's look.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ChromeAssetsTest {
    private val out = File("build/chrome").apply { mkdirs() }
    private fun save(b: Bitmap, name: String) = FileOutputStream(File(out, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    @Test fun export() {
        val d = 4f
        for ((name, pal, dark) in listOf(Triple("light", EnclosureRenderer.Palette.LIGHT, false), Triple("dark", EnclosureRenderer.Palette.DARK, true))) {
            // 120 x 132 dp body sample: big enough for fixed corners + a stretch band.
            save(EnclosureRenderer.render((120 * d).toInt(), (132 * d).toInt(), d, pal, dark, 0f, 0f, grain = false, led = false, screws = false), "body_$name")
            save(EnclosureRenderer.renderScrew((9 * d).toInt(), d, pal), "screw_$name")
        }
        save(EnclosureRenderer.renderLed((9 * d).toInt(), d, on = true), "led_on")
        save(EnclosureRenderer.renderLed((9 * d).toInt(), d, on = false), "led_off")
        save(EnclosureRenderer.renderTab((34 * d).toInt(), (14 * d).toInt(), d), "tab")
    }
}
