package com.katsu.musicwidget.audio

import android.content.Context
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Build
import com.katsu.musicwidget.media.MediaSessions

/**
 * Media volume, local or remote. When the current session plays remotely
 * (e.g. casting), the session's own volume is used instead of STREAM_MUSIC.
 */
object Volume {

    data class Level(val current: Int, val min: Int, val max: Int) {
        val fraction: Float get() = if (max <= min) 0f else (current - min).toFloat() / (max - min)
    }

    private fun remote(context: Context): MediaController? =
        MediaSessions.current(context)?.takeIf {
            it.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE &&
                it.playbackState?.state == PlaybackState.STATE_PLAYING
        }

    fun level(context: Context): Level {
        remote(context)?.playbackInfo?.let { return Level(it.currentVolume, 0, it.maxVolume) }
        val am = context.getSystemService(AudioManager::class.java)
        val min = if (Build.VERSION.SDK_INT >= 28) am.getStreamMinVolume(AudioManager.STREAM_MUSIC) else 0
        return Level(am.getStreamVolume(AudioManager.STREAM_MUSIC), min, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
    }

    fun isFixed(context: Context) = context.getSystemService(AudioManager::class.java).isVolumeFixed

    /** Adjust by [steps] (negative = down). Returns the new level. */
    fun adjust(context: Context, steps: Int, showUi: Boolean = false): Level {
        val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0
        val r = remote(context)
        if (r != null) {
            val dir = if (steps > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
            repeat(kotlin.math.abs(steps)) { r.adjustVolume(dir, flags) }
            return level(context)
        }
        val am = context.getSystemService(AudioManager::class.java)
        val now = level(context)
        val target = (now.current + steps).coerceIn(now.min, now.max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, flags)
        return level(context)
    }

    /** Set to an absolute index (used by the draggable knob). */
    fun set(context: Context, index: Int) {
        val r = remote(context)
        if (r != null) { r.setVolumeTo(index, 0); return }
        val am = context.getSystemService(AudioManager::class.java)
        val l = level(context)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, index.coerceIn(l.min, l.max), 0)
    }
}
