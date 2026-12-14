package com.katsu.musicwidget.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.katsu.musicwidget.prefs.Prefs

/** Short detent "clicks" for knob steps and button presses (if enabled). */
object Haptics {

    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)

    fun tick(context: Context, strong: Boolean = false) {
        if (!Prefs(context).haptics) return
        val v = vibrator(context)?.takeIf { it.hasVibrator() } ?: return
        val effect = if (Build.VERSION.SDK_INT >= 29) {
            VibrationEffect.createPredefined(if (strong) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK)
        } else {
            VibrationEffect.createOneShot(if (strong) 18 else 8, if (strong) 180 else 90)
        }
        try { v.vibrate(effect) } catch (_: SecurityException) { }
    }
}
