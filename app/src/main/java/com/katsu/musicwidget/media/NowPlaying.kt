package com.katsu.musicwidget.media

import android.app.PendingIntent
import android.graphics.Bitmap
import android.os.SystemClock

/** Immutable snapshot of the current playback, as rendered by the widgets. */
data class NowPlaying(
    val access: Access,
    val packageName: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val art: Bitmap? = null,
    val isPlaying: Boolean = false,
    /** Position at [positionUpdateElapsed] (elapsedRealtime). */
    val positionMs: Long = 0L,
    val positionUpdateElapsed: Long = SystemClock.elapsedRealtime(),
    val speed: Float = 1f,
    val durationMs: Long = 0L,
    val like: Toggle = Toggle.UNSUPPORTED,
    val shuffle: Toggle = Toggle.UNSUPPORTED,
    val repeat: Repeat = Repeat.UNSUPPORTED,
    val sessionActivity: PendingIntent? = null,
    /** Where media audio is going (tiny output indicator). */
    val route: com.katsu.musicwidget.audio.AudioRoute = com.katsu.musicwidget.audio.AudioRoute.SPEAKER,
) {
    enum class Access { GRANTED, MISSING }
    enum class Toggle { ON, OFF, UNKNOWN, UNSUPPORTED }
    enum class Repeat { OFF, ONE, ALL, UNKNOWN, UNSUPPORTED }

    val hasSession get() = packageName != null && (title != null || artist != null)

    /** Stable key for the current track (art cache, local favourites). */
    val trackKey: String get() = "${packageName.orEmpty()}|${title.orEmpty()}|${artist.orEmpty()}"

    /** Position extrapolated to now. */
    fun currentPositionMs(now: Long = SystemClock.elapsedRealtime()): Long {
        val p = if (isPlaying) positionMs + ((now - positionUpdateElapsed) * speed).toLong() else positionMs
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }

    fun progressPermille(now: Long = SystemClock.elapsedRealtime()): Int =
        if (durationMs <= 0) 0 else (currentPositionMs(now) * 1000 / durationMs).toInt().coerceIn(0, 1000)

    companion object {
        val NO_ACCESS = NowPlaying(Access.MISSING)
        val IDLE = NowPlaying(Access.GRANTED)
    }
}
