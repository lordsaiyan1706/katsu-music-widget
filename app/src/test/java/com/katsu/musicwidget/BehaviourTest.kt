package com.katsu.musicwidget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioManager
import android.view.View
import com.katsu.musicwidget.render.KnobRenderer
import com.katsu.musicwidget.ui.MainActivity
import com.katsu.musicwidget.ui.VolumeActivity
import com.katsu.musicwidget.widget.Widget2x2Provider
import com.katsu.musicwidget.widget.Widget4x2Provider
import com.katsu.musicwidget.widget.WidgetActionReceiver
import com.katsu.musicwidget.widget.WidgetRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class BehaviourTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val outDir = File(System.getProperty("previews.dir") ?: "build/previews").apply { mkdirs() }

    private fun snapshot(view: View, name: String) {
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (view.background == null) canvas.drawColor(context.getColor(R.color.mw_body))
        view.draw(canvas)
        FileOutputStream(File(outDir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun placedWidgetRendersSetupStateWithoutAccess() {
        val awm = shadowOf(android.appwidget.AppWidgetManager.getInstance(context))
        val id = awm.createWidget(Widget2x2Provider::class.java, R.layout.widget_2x2)
        val view = awm.getViewFor(id)
        assertNotNull(view.findViewById(R.id.knob))
        assertNotNull(view.findViewById(R.id.btn_play))
    }

    @Test fun knobTapChangesMediaVolumeByConfiguredSteps() {
        val am = context.getSystemService(AudioManager::class.java)
        val shadowAm = shadowOf(am)
        shadowAm.setStreamMaxVolume(15)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 7, 0)
        shadowOf(android.appwidget.AppWidgetManager.getInstance(context)).createWidget(Widget4x2Provider::class.java, R.layout.widget_4x2)

        WidgetActionReceiver().onReceive(context, Intent(WidgetActionReceiver.ACTION_VOL_UP))
        assertEquals(8, am.getStreamVolume(AudioManager.STREAM_MUSIC))

        com.katsu.musicwidget.prefs.Prefs(context).volumeSteps = 3
        WidgetActionReceiver().onReceive(context, Intent(WidgetActionReceiver.ACTION_VOL_DOWN))
        assertEquals(5, am.getStreamVolume(AudioManager.STREAM_MUSIC))
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
    }

    @Test fun knobAngleMapping() {
        assertEquals(0f, KnobRenderer.fractionForAngle(135f)!!, 0.001f)
        assertEquals(1f, KnobRenderer.fractionForAngle(45f)!!, 0.001f)
        assertEquals(0.5f, KnobRenderer.fractionForAngle(270f)!!, 0.001f)
        assertNull(KnobRenderer.fractionForAngle(90f)) // dead zone at the bottom
    }

    @Test fun timeFormatMatchesChronometer() {
        assertEquals("03:20", WidgetRenderer.formatTime(200_000))
        assertEquals("1:02:03", WidgetRenderer.formatTime(3_723_000))
    }

    @Test fun mainActivityRenders() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        val root = activity.window.decorView
        assertTrue(root.width > 0)
        val content = activity.findViewById<View>(R.id.content)
        snapshot(content, "app_main")
    }

    @Test fun volumeActivityRenders() {
        val activity = Robolectric.buildActivity(VolumeActivity::class.java).setup().get()
        val panel = activity.findViewById<View>(R.id.panel)
        assertTrue(panel.width > 0)
        snapshot(panel, "app_volume_knob")
    }
}
