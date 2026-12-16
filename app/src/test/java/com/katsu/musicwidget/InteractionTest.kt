package com.katsu.musicwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ViewFlipper
import com.katsu.musicwidget.audio.AudioRoute
import com.katsu.musicwidget.audio.Volume
import com.katsu.musicwidget.design.WidgetTheme
import com.katsu.musicwidget.media.NowPlaying
import com.katsu.musicwidget.prefs.Prefs
import com.katsu.musicwidget.render.VolumeReadout
import com.katsu.musicwidget.widget.Ticker
import com.katsu.musicwidget.widget.WidgetDims
import com.katsu.musicwidget.widget.WidgetRenderer
import com.katsu.musicwidget.widget.WidgetSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class InteractionTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val outDir = File(System.getProperty("previews.dir") ?: "build/previews").apply { mkdirs() }

    private fun np(title: String = "Blinding Lights", playing: Boolean = true, like: NowPlaying.Toggle = NowPlaying.Toggle.OFF) = NowPlaying(
        access = NowPlaying.Access.GRANTED, packageName = "com.example.player",
        title = title, artist = "The Weeknd", isPlaying = playing, durationMs = 200_000, positionMs = 60_000,
        like = like, route = AudioRoute.BLUETOOTH,
    )

    private fun inflate(size: WidgetSize, state: NowPlaying, mem: WidgetRenderer.ArtMemory = WidgetRenderer.ArtMemory(), existing: View? = null): View {
        val dims = WidgetDims.default(size)
        val result = WidgetRenderer.build(WidgetRenderer.Request(context, size, dims, state, WidgetTheme.LIGHT, Volume.Level(9, 0, 15), Prefs(context), mem))
        val d = context.resources.displayMetrics.density
        val w = (dims.widthDp * d).roundToInt(); val h = (dims.heightDp * d).roundToInt()
        if (existing != null) { result.views.reapply(context, existing); return existing }
        val parent = FrameLayout(context)
        val v = result.views.apply(context, parent)
        parent.addView(v, FrameLayout.LayoutParams(w, h))
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        return v
    }

    @Suppress("DiscouragedApi")
    private fun frame(v: View, name: String, i: Int): Bitmap =
        (v.findViewById<ImageView>(context.resources.getIdentifier("${name}_f$i", "id", context.packageName)).drawable as BitmapDrawable).bitmap

    private val longTitle = "A Very Long Song Title That Definitely Does Not Fit The Display"

    @Test fun longTitleScrollsOnlyWhilePlaying() {
        val playing = inflate(WidgetSize.S4x1, np(longTitle))
        val flipper = playing.findViewById<ViewFlipper>(R.id.title)
        assertEquals(Ticker.SCROLL_INTERVAL_MS, flipper.flipInterval)
        assertFalse(frame(playing, "title", 0).sameAs(frame(playing, "title", Ticker.FRAMES - 1)))

        val paused = inflate(WidgetSize.S4x1, np(longTitle, playing = false))
        assertEquals(Ticker.STILL_INTERVAL_MS, paused.findViewById<ViewFlipper>(R.id.title).flipInterval)
        assertTrue(frame(paused, "title", 0).sameAs(frame(paused, "title", Ticker.FRAMES - 1)))
    }

    @Test fun shortTitleNeverScrolls() {
        val v = inflate(WidgetSize.S4x2, np("Loser"))
        assertEquals(Ticker.STILL_INTERVAL_MS, v.findViewById<ViewFlipper>(R.id.title).flipInterval)
    }

    @Test fun playCapFollowsPlaybackState() {
        assertEquals(1, inflate(WidgetSize.S2x2, np(playing = true)).findViewById<ViewFlipper>(R.id.play_flipper).displayedChild)
        assertEquals(0, inflate(WidgetSize.S2x2, np(playing = false)).findViewById<ViewFlipper>(R.id.play_flipper).displayedChild)
    }

    @Test fun favouriteIsDisabledWithoutPlayerSupport() {
        val v = inflate(WidgetSize.S2x2, np(like = NowPlaying.Toggle.UNSUPPORTED))
        assertFalse(v.findViewById<View>(R.id.btn_like).isEnabled)
        assertEquals(0, v.findViewById<ViewFlipper>(R.id.like_flipper).displayedChild)
        val liked = inflate(WidgetSize.S2x2, np(like = NowPlaying.Toggle.ON))
        assertEquals(1, liked.findViewById<ViewFlipper>(R.id.like_flipper).displayedChild)
        assertTrue(liked.findViewById<View>(R.id.btn_like).isEnabled)
    }

    /**
     * Regression (flicker): Android re-sends the full RemoteViews on every partial update and
     * ViewAnimator restarts its in-animation on each setDisplayedChild, so flippers must not
     * animate at all.
     */
    @Test fun flippersHaveNoAnimations() {
        val v = inflate(WidgetSize.S4x2, np())
        for (id in intArrayOf(R.id.art_flipper, R.id.play_flipper, R.id.like_flipper, R.id.title, R.id.artist)) {
            val f = v.findViewById<ViewFlipper>(id)
            assertEquals(null, f.inAnimation)
            assertEquals(null, f.outAnimation)
        }
    }

    /** Regression: re-sending the same views (every progress tick) must not restart the marquee. */
    @Test fun resendKeepsMarqueePosition() {
        val mem = WidgetRenderer.ArtMemory()
        val v = inflate(WidgetSize.S4x1, np(longTitle), mem)
        v.findViewById<ViewFlipper>(R.id.title).displayedChild = 12
        inflate(WidgetSize.S4x1, np(longTitle), mem, existing = v)
        assertEquals(12, v.findViewById<ViewFlipper>(R.id.title).displayedChild)
    }

    @Test fun artworkUpdatesInPlaceOnTrackChange() {
        val mem = WidgetRenderer.ArtMemory()
        val v = inflate(WidgetSize.S4x2, np("Track one"), mem)
        inflate(WidgetSize.S4x2, np("Track two"), mem, existing = v)
        assertEquals(0, v.findViewById<ViewFlipper>(R.id.art_flipper).displayedChild)
        assertEquals("placeholder:" + np("Track two").trackKey, mem.key)
    }

    /** Regression: a fresh inflate must not play the flippers' fade-in (seen as flicker on device). */
    @Test fun freshInflateDoesNotAnimate() {
        val v = inflate(WidgetSize.S2x2, np(playing = true, like = NowPlaying.Toggle.ON))
        for (id in intArrayOf(R.id.art, R.id.art_b, R.id.btn_play, R.id.btn_play_on, R.id.btn_like, R.id.btn_like_on)) {
            assertEquals("animation on ${context.resources.getResourceEntryName(id)}", null, v.findViewById<View>(id).animation)
        }
    }

    /** Regression: an unchanged snapshot (only position reports) must not rebuild the widget. */
    @Test fun unchangedSnapshotSkipsFullUpdate() {
        val awm = org.robolectric.Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(context))
        awm.createWidget(com.katsu.musicwidget.widget.Widget2x2Provider::class.java, R.layout.widget_2x2)
        val u = com.katsu.musicwidget.widget.WidgetUpdater
        u.updateAll(context, force = true)
        val n = u.fullRenders
        repeat(5) { u.updateAll(context, force = false) }
        assertEquals("idle reports must not re-render", n, u.fullRenders)
        u.updateAll(context, force = true)
        assertEquals(n + 1, u.fullRenders)
    }

    @Test fun renderVolumeReadoutAndTicker() {
        val v = inflate(WidgetSize.S4x2, np(longTitle))
        val display = v.findViewById<View>(R.id.display)
        WidgetRenderer.volumeOverlayFrame(context, WidgetSize.S4x2,
            VolumeReadout.render(display.width - display.paddingLeft - display.paddingRight,
                display.height - display.paddingTop - display.paddingBottom, 0.6f, context.resources.displayMetrics.densityDpi)
        ).reapply(context, v)
        snapshot(v, "state_4x2_volume_readout")
        val t = inflate(WidgetSize.S2x1, np(longTitle))
        t.findViewById<ViewFlipper>(R.id.title).displayedChild = 18 // mid-scroll frame
        snapshot(t, "state_2x1_marquee_midscroll")
    }

    private fun snapshot(v: View, name: String) {
        // Re-layout: the views a partial update or a flip reveals were never measured.
        v.measure(View.MeasureSpec.makeMeasureSpec(v.width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(v.height, View.MeasureSpec.EXACTLY))
        v.layout(v.left, v.top, v.right, v.bottom)
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        FileOutputStream(File(outDir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
