package com.katsu.musicwidget.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.widget.ImageView
import com.katsu.musicwidget.R
import com.katsu.musicwidget.audio.Haptics
import com.katsu.musicwidget.audio.Volume
import com.katsu.musicwidget.design.WidgetTheme
import com.katsu.musicwidget.render.PixelFont
import com.katsu.musicwidget.widget.WidgetUpdater

/**
 * The "expanded" knob: a small translucent panel opened from the centre of a
 * widget's knob, offering the continuous drag interaction that home-screen
 * widgets cannot receive.
 */
class VolumeActivity : Activity() {

    private lateinit var knob: KnobView
    private lateinit var readout: ImageView
    private var level = Volume.Level(0, 0, 15)

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val l = Volume.level(context)
            if (l.current - l.min != knob.step) {
                level = l
                knob.setStep(l.current - l.min)
                showReadout()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_volume)
        window.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
        val theme = WidgetTheme.resolve(this)
        findViewById<android.view.View>(R.id.panel).setBackgroundResource(theme.enclosure)
        findViewById<ImageView>(R.id.logo).setColorFilter(theme.logo)
        findViewById<ImageView>(R.id.grille).setColorFilter(theme.grille)
        findViewById<android.widget.TextView>(R.id.brand).setTextColor(theme.label)
        findViewById<android.widget.TextView>(R.id.hint).setTextColor(theme.label)
        readout = findViewById(R.id.readout)

        level = Volume.level(this)
        knob = findViewById(R.id.knob)
        knob.style = theme.knob
        knob.steps = (level.max - level.min).coerceAtLeast(1)
        knob.setStep(level.current - level.min, animate = false)
        knob.onStepChanged = { s ->
            Volume.set(this, level.min + s)
            level = level.copy(current = level.min + s)
            showReadout()
        }
        fun bump(d: Int) {
            level = Volume.adjust(this, d)
            knob.setStep(level.current - level.min)
            Haptics.tick(this)
            showReadout()
        }
        findViewById<ImageView>(R.id.vol_down).apply {
            setBackgroundResource(theme.buttonRound); setColorFilter(theme.icon); setOnClickListener { bump(-1) }
        }
        findViewById<ImageView>(R.id.vol_up).apply {
            setBackgroundResource(theme.buttonRound); setColorFilter(theme.icon); setOnClickListener { bump(1) }
        }
        findViewById<android.view.View>(R.id.scrim).setOnClickListener { finish() }
        showReadout()
    }

    private fun showReadout() {
        val pct = (level.fraction * 100).toInt()
        val d = (resources.displayMetrics.density * 2.2f).toInt().coerceAtLeast(2)
        readout.setImageBitmap(
            PixelFont.render("VOL ${pct.toString().padStart(3, ' ')}%", d, (resources.displayMetrics.widthPixels), 1, 0xFFE6E6E6.toInt())
        )
    }

    override fun onStart() {
        super.onStart()
        val f = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(volumeReceiver, f, RECEIVER_EXPORTED) else registerReceiver(volumeReceiver, f)
    }

    override fun onStop() {
        super.onStop()
        runCatching { unregisterReceiver(volumeReceiver) }
        // Bring widget knobs in line with the final value.
        WidgetUpdater.animateKnob(this, Volume.level(this).fraction)
    }
}
