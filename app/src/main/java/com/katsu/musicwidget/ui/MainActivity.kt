package com.katsu.musicwidget.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.katsu.musicwidget.R
import com.katsu.musicwidget.audio.Volume
import com.katsu.musicwidget.design.WidgetTheme
import com.katsu.musicwidget.media.MediaListenerService
import com.katsu.musicwidget.media.MediaSessions
import com.katsu.musicwidget.prefs.Prefs
import com.katsu.musicwidget.widget.WidgetDims
import com.katsu.musicwidget.widget.WidgetRenderer
import com.katsu.musicwidget.widget.WidgetSize
import com.katsu.musicwidget.widget.WidgetUpdater
import kotlin.math.roundToInt

/**
 * Setup + settings: grants media access, shows live previews of all five widgets
 * (the exact RemoteViews the launcher gets, and they are fully interactive),
 * pins widgets, and holds the preferences.
 */
class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private val previewHosts = LinkedHashMap<WidgetSize, FrameLayout>()

    private val refresher = object : Runnable {
        override fun run() {
            renderPreviews()
            handler.postDelayed(this, 2000)
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        syncControls()
        renderPreviews()
        WidgetUpdater.requestFullUpdate(this, 50, force = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        buildPreviewSlots()

        findViewById<View>(R.id.access_button).setOnClickListener { openAccessSettings() }
        mapOf(R.id.theme_light to Prefs.ThemeMode.LIGHT, R.id.theme_dark to Prefs.ThemeMode.DARK, R.id.theme_system to Prefs.ThemeMode.SYSTEM)
            .forEach { (id, mode) -> findViewById<View>(id).setOnClickListener { prefs.themeMode = mode } }
        mapOf(R.id.step_1 to 1, R.id.step_2 to 2, R.id.step_3 to 3)
            .forEach { (id, n) -> findViewById<View>(id).setOnClickListener { prefs.volumeSteps = n } }
        switch(R.id.sw_grain, { prefs.grain }) { prefs.grain = it }
        switch(R.id.sw_eq, { prefs.animatedEq }) { prefs.animatedEq = it }
        switch(R.id.sw_haptics, { prefs.haptics }) { prefs.haptics = it }
        switch(R.id.sw_sysui, { prefs.showSystemVolumeUi }) { prefs.showSystemVolumeUi = it }
        switch(R.id.sw_localfavs, { prefs.localFavouritesEnabled }) { prefs.localFavouritesEnabled = it }
        findViewById<View>(R.id.open_knob).setOnClickListener { startActivity(Intent(this, VolumeActivity::class.java)) }
        syncControls()
    }

    override fun onResume() {
        super.onResume()
        prefs.registerListener(prefListener)
        MediaListenerService.ensureBound(this)
        syncControls()
        handler.post(refresher)
        WidgetUpdater.requestFullUpdate(this, 100, force = true)
    }

    override fun onPause() {
        super.onPause()
        prefs.unregisterListener(prefListener)
        handler.removeCallbacks(refresher)
    }

    private fun switch(id: Int, get: () -> Boolean, set: (Boolean) -> Unit) {
        findViewById<Switch>(id).apply {
            isChecked = get()
            setOnCheckedChangeListener { _, v -> if (v != get()) set(v) }
        }
    }

    private fun syncControls() {
        val granted = MediaSessions.hasAccess(this)
        findViewById<TextView>(R.id.access_title).text = if (granted) "● Media access on" else "○ Media access needed"
        findViewById<TextView>(R.id.access_body).text = if (granted)
            "Widgets follow whatever is playing: Spotify, YouTube Music, podcasts, local players and more."
        else
            "To show the track and control other players, Android requires notification access for music widget™. " +
                "It is only used to reach media sessions; notifications are never read."
        findViewById<View>(R.id.access_button).apply {
            isSelected = true
            visibility = if (granted) View.GONE else View.VISIBLE
        }

        val mode = prefs.themeMode
        findViewById<View>(R.id.theme_light).isSelected = mode == Prefs.ThemeMode.LIGHT
        findViewById<View>(R.id.theme_dark).isSelected = mode == Prefs.ThemeMode.DARK
        findViewById<View>(R.id.theme_system).isSelected = mode == Prefs.ThemeMode.SYSTEM
        val steps = prefs.volumeSteps
        findViewById<View>(R.id.step_1).isSelected = steps == 1
        findViewById<View>(R.id.step_2).isSelected = steps == 2
        findViewById<View>(R.id.step_3).isSelected = steps == 3

        val favs = prefs.localFavourites().map { it.split('|').let { p -> "${p.getOrNull(1).orEmpty()} — ${p.getOrNull(2).orEmpty()}" } }.sorted()
        findViewById<TextView>(R.id.favourites).text =
            when {
                favs.isNotEmpty() -> favs.joinToString("\n")
                prefs.localFavouritesEnabled -> "None yet. Tap ♡ on a widget when your player has no like button of its own."
                else -> "Off. When a player has no favourite action, the widget's ♡ stays disabled instead of showing a state the player doesn't have."
            }
    }

    private fun openAccessSettings() {
        val component = MediaSessions.listenerComponent(this)
        val intent = if (Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
        } else {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }
        runCatching { startActivity(intent) }.onFailure { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    // ------------------------------------------------------------------ previews

    private fun buildPreviewSlots() {
        val container = findViewById<LinearLayout>(R.id.previews)
        val density = resources.displayMetrics.density
        val maxW = resources.displayMetrics.widthPixels / density - 40f
        val order = listOf(WidgetSize.S2x2, WidgetSize.S4x2, WidgetSize.S2x1, WidgetSize.S4x1, WidgetSize.S1x1)
        for (size in order) {
            val k = minOf(1f, maxW / size.designWidthDp)
            val wDp = size.designWidthDp * k
            val hDp = size.designHeightDp * k
            val host = FrameLayout(this).apply { tag = WidgetDims(wDp, hDp) }
            container.addView(host, LinearLayout.LayoutParams((wDp * density).roundToInt(), (hDp * density).roundToInt()).apply {
                gravity = Gravity.START
                topMargin = (12 * density).roundToInt()
            })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply {
                text = "${size.label}  ${labelFor(size)}"
                typeface = android.graphics.Typeface.MONOSPACE
                textSize = 12f
                setTextColor(getColor(R.color.mw_text_secondary))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (AppWidgetManager.getInstance(this).isRequestPinAppWidgetSupported) {
                row.addView(TextView(this, null, 0, R.style.MW_Chip).apply {
                    text = "+ Add"
                    setOnClickListener {
                        AppWidgetManager.getInstance(this@MainActivity)
                            .requestPinAppWidget(ComponentName(this@MainActivity, size.providerClass), null, null)
                    }
                }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (32 * density).roundToInt()))
            }
            container.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (6 * density).roundToInt()
                bottomMargin = (8 * density).roundToInt()
            })
            previewHosts[size] = host
        }
    }

    private fun labelFor(size: WidgetSize) = getString(
        when (size) {
            WidgetSize.S1x1 -> R.string.widget_1x1_label
            WidgetSize.S2x1 -> R.string.widget_2x1_label
            WidgetSize.S2x2 -> R.string.widget_2x2_label
            WidgetSize.S4x1 -> R.string.widget_4x1_label
            WidgetSize.S4x2 -> R.string.widget_4x2_label
        }
    )

    private fun renderPreviews() {
        val np = MediaSessions.snapshot(this)
        val theme = WidgetTheme.resolve(this, prefs)
        val volume = Volume.level(this)
        for ((size, host) in previewHosts) {
            val dims = host.tag as WidgetDims
            val result = WidgetRenderer.build(WidgetRenderer.Request(this, size, dims, np, theme, volume, prefs))
            host.removeAllViews()
            host.addView(result.views.apply(this, host))
        }
    }
}
