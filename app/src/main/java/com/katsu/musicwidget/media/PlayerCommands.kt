package com.katsu.musicwidget.media

import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.os.SystemClock
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import com.katsu.musicwidget.prefs.Prefs

/**
 * Sends transport commands to the current session. Each command degrades
 * gracefully: custom actions → standard transport controls / compat → a
 * system media-key event (works even without notification access) → an
 * app-local fallback (favourites).
 */
object PlayerCommands {

    fun playPause(context: Context) {
        val c = MediaSessions.current(context)
        when {
            c == null -> mediaKey(context, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            MediaSessions.isPlaying(c) -> c.transportControls.pause()
            else -> c.transportControls.play()
        }
    }

    fun next(context: Context) {
        MediaSessions.current(context)?.transportControls?.skipToNext() ?: mediaKey(context, KeyEvent.KEYCODE_MEDIA_NEXT)
    }

    fun previous(context: Context) {
        MediaSessions.current(context)?.transportControls?.skipToPrevious() ?: mediaKey(context, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    fun seekTo(context: Context, positionMs: Long) {
        MediaSessions.current(context)?.transportControls?.seekTo(positionMs)
    }

    /** Returns the new like state if known. */
    fun toggleLike(context: Context): Boolean? {
        val c = MediaSessions.current(context) ?: return null
        MediaSessions.customAction(c, listOf("like", "favorite", "favourite", "heart", "thumbs_up", "thumb_up", "love", "library", "save"))?.let {
            c.transportControls.sendCustomAction(it, null)
            return null
        }
        val type = c.ratingType
        if (type == Rating.RATING_HEART || type == Rating.RATING_THUMB_UP_DOWN) {
            val r = c.metadata?.getRating(MediaMetadata.METADATA_KEY_USER_RATING)
            val on = r != null && r.isRated && (if (type == Rating.RATING_HEART) r.hasHeart() else r.isThumbUp)
            val next = !on
            c.transportControls.setRating(
                if (type == Rating.RATING_HEART) Rating.newHeartRating(next) else Rating.newThumbRating(next)
            )
            return next
        }
        val prefs = Prefs(context)
        if (!prefs.localFavouritesEnabled) return null // unsupported by this player: do nothing
        val snap = MediaSessions.snapshot(context)
        if (!snap.hasSession) return null
        return prefs.toggleLocalFavourite(snap.trackKey)
    }

    fun toggleShuffle(context: Context) {
        val c = MediaSessions.current(context) ?: return
        val compat = MediaSessions.compat(context, c)
        val mode = compat?.takeIf { it.isSessionReady }?.shuffleMode ?: PlaybackStateCompat.SHUFFLE_MODE_INVALID
        if (mode != PlaybackStateCompat.SHUFFLE_MODE_INVALID && compat != null) {
            compat.transportControls.setShuffleMode(
                if (mode == PlaybackStateCompat.SHUFFLE_MODE_NONE) PlaybackStateCompat.SHUFFLE_MODE_ALL
                else PlaybackStateCompat.SHUFFLE_MODE_NONE
            )
            return
        }
        MediaSessions.customAction(c, listOf("shuffle"))?.let { c.transportControls.sendCustomAction(it, null); return }
        // Unknown state: ask a compat session to turn shuffle on.
        compat?.transportControls?.setShuffleMode(PlaybackStateCompat.SHUFFLE_MODE_ALL)
    }

    fun cycleRepeat(context: Context) {
        val c = MediaSessions.current(context) ?: return
        val compat = MediaSessions.compat(context, c)
        val mode = compat?.takeIf { it.isSessionReady }?.repeatMode ?: PlaybackStateCompat.REPEAT_MODE_INVALID
        if (mode != PlaybackStateCompat.REPEAT_MODE_INVALID && compat != null) {
            compat.transportControls.setRepeatMode(
                when (mode) {
                    PlaybackStateCompat.REPEAT_MODE_NONE -> PlaybackStateCompat.REPEAT_MODE_ALL
                    PlaybackStateCompat.REPEAT_MODE_ALL, PlaybackStateCompat.REPEAT_MODE_GROUP -> PlaybackStateCompat.REPEAT_MODE_ONE
                    else -> PlaybackStateCompat.REPEAT_MODE_NONE
                }
            )
            return
        }
        MediaSessions.customAction(c, listOf("repeat", "loop"))?.let { c.transportControls.sendCustomAction(it, null); return }
        compat?.transportControls?.setRepeatMode(PlaybackStateCompat.REPEAT_MODE_ALL)
    }

    /** System-wide media key: reaches the most recent media session without any permission. */
    private fun mediaKey(context: Context, keyCode: Int) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        val t = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, keyCode, 0))
    }

    @Suppress("unused")
    private fun MediaController.describe() = "$packageName:${playbackState?.state}"
}
