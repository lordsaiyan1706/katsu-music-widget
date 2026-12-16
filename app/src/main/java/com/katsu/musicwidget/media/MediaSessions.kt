package com.katsu.musicwidget.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationManagerCompat
import com.katsu.musicwidget.prefs.Prefs

/**
 * Access to other apps' media sessions.
 *
 * Android only lets an app enumerate and control third-party sessions via
 * [MediaSessionManager.getActiveSessions] when it holds an enabled
 * NotificationListenerService ([MediaListenerService]). The user grants this
 * once in Settings → Notification access. Without it we can still send media
 * key events (play/pause/next/prev) to whatever session is active.
 */
object MediaSessions {

    private val compatCache = HashMap<MediaSession.Token, MediaControllerCompat>()

    fun listenerComponent(context: Context) = ComponentName(context, MediaListenerService::class.java)

    fun hasAccess(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** All active sessions in priority order, or empty without access. */
    fun controllers(context: Context): List<MediaController> {
        if (!hasAccess(context)) return emptyList()
        val msm = context.getSystemService(MediaSessionManager::class.java) ?: return emptyList()
        return try {
            msm.getActiveSessions(listenerComponent(context))
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    /** The session the widget should show: a playing one first, else the top-priority one. */
    fun current(context: Context): MediaController? {
        val all = controllers(context)
        return all.firstOrNull { it.playbackState?.isActivelyPlaying() == true } ?: all.firstOrNull()
    }

    private fun PlaybackState.isActivelyPlaying() = when (state) {
        PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING,
        PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING,
        PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
        PlaybackState.STATE_CONNECTING -> true
        else -> false
    }

    fun isPlaying(c: MediaController?) = c?.playbackState?.isActivelyPlaying() == true

    /** Compat wrapper (shuffle / repeat live there). Kept alive so its extra binder can connect. */
    fun compat(context: Context, controller: MediaController): MediaControllerCompat? = synchronized(compatCache) {
        compatCache.getOrPut(controller.sessionToken) {
            try {
                MediaControllerCompat(context.applicationContext, MediaSessionCompat.Token.fromToken(controller.sessionToken))
            } catch (_: Exception) {
                return null
            }
        }
    }

    fun pruneCompat(live: Collection<MediaController>) = synchronized(compatCache) {
        val tokens = live.map { it.sessionToken }.toSet()
        compatCache.keys.retainAll(tokens)
    }

    /** Build an immutable snapshot of the current playback. */
    fun snapshot(context: Context): NowPlaying {
        if (!hasAccess(context)) return NowPlaying.NO_ACCESS
        val c = current(context) ?: return NowPlaying.IDLE
        val md = c.metadata
        val st = c.playbackState
        val title = md?.text(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = md?.text(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.text(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        val compat = compat(context, c)
        val prefs = Prefs(context)
        val base = NowPlaying(
            access = NowPlaying.Access.GRANTED,
            packageName = c.packageName,
            title = title,
            artist = artist,
            album = md?.text(MediaMetadata.METADATA_KEY_ALBUM),
            art = md?.let { artwork(context, it) },
            isPlaying = isPlaying(c),
            positionMs = st?.position ?: 0L,
            positionUpdateElapsed = st?.lastPositionUpdateTime?.takeIf { it > 0 } ?: android.os.SystemClock.elapsedRealtime(),
            speed = st?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0) ?: 0L,
            sessionActivity = c.sessionActivity,
            route = com.katsu.musicwidget.audio.AudioRoute.current(context, c),
        )
        return base.copy(
            like = likeState(c, base, prefs),
            shuffle = shuffleState(c, compat),
            repeat = repeatState(c, compat),
        )
    }

    private fun MediaMetadata.text(key: String): String? =
        getText(key)?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    private fun artwork(context: Context, md: MediaMetadata): Bitmap? {
        for (k in arrayOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)) {
            md.getBitmap(k)?.let { return it }
        }
        for (k in arrayOf(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)) {
            val uri = md.getString(k)?.let(Uri::parse) ?: continue
            if (uri.scheme != "content" && uri.scheme != "android.resource" && uri.scheme != "file") continue
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeStream(input, null, opts)?.let { return it }
                }
            } catch (_: Exception) { /* not readable by us: fall through */ }
        }
        return null
    }

    // ---------------------------------------------------------------- capabilities

    private val LIKE_WORDS = listOf("like", "favorite", "favourite", "heart", "thumbs_up", "thumb_up", "love", "library", "save")
    private val UNLIKE_HINTS = listOf("remove", "unlike", "unfavo", "unsave", "dislike", "liked")

    fun customAction(c: MediaController, words: List<String>): PlaybackState.CustomAction? =
        c.playbackState?.customActions?.firstOrNull { a ->
            val hay = (a.action + " " + a.name).lowercase()
            words.any { hay.contains(it) } && !hay.contains("thumbs_down") && !hay.contains("thumb_down")
        }

    private fun likeState(c: MediaController, np: NowPlaying, prefs: Prefs): NowPlaying.Toggle {
        customAction(c, LIKE_WORDS)?.let { a ->
            val hay = (a.action + " " + a.name).lowercase()
            return if (UNLIKE_HINTS.any { hay.contains(it) }) NowPlaying.Toggle.ON else NowPlaying.Toggle.OFF
        }
        val ratingType = c.ratingType
        if (ratingType == Rating.RATING_HEART || ratingType == Rating.RATING_THUMB_UP_DOWN) {
            val r = c.metadata?.getRating(MediaMetadata.METADATA_KEY_USER_RATING)
            val on = when {
                r == null || !r.isRated -> false
                ratingType == Rating.RATING_HEART -> r.hasHeart()
                else -> r.isThumbUp
            }
            return if (on) NowPlaying.Toggle.ON else NowPlaying.Toggle.OFF
        }
        // The player has no favourite of its own. Only show a state if the user opted
        // into app-local favourites; otherwise the heart is disabled (no fake state).
        if (!prefs.localFavouritesEnabled) return NowPlaying.Toggle.UNSUPPORTED
        return if (prefs.isLocalFavourite(np.trackKey)) NowPlaying.Toggle.ON else NowPlaying.Toggle.OFF
    }

    private fun shuffleState(c: MediaController, compat: MediaControllerCompat?): NowPlaying.Toggle {
        val mode = compat?.takeIf { it.isSessionReady }?.shuffleMode ?: PlaybackStateCompat.SHUFFLE_MODE_INVALID
        if (mode != PlaybackStateCompat.SHUFFLE_MODE_INVALID) {
            return if (mode == PlaybackStateCompat.SHUFFLE_MODE_NONE) NowPlaying.Toggle.OFF else NowPlaying.Toggle.ON
        }
        if (customAction(c, listOf("shuffle")) != null) return NowPlaying.Toggle.UNKNOWN
        // Compat sessions accept the shuffle command even before the extra binder is ready.
        return if (compat != null) NowPlaying.Toggle.UNKNOWN else NowPlaying.Toggle.UNSUPPORTED
    }

    private fun repeatState(c: MediaController, compat: MediaControllerCompat?): NowPlaying.Repeat {
        val mode = compat?.takeIf { it.isSessionReady }?.repeatMode ?: PlaybackStateCompat.REPEAT_MODE_INVALID
        return when (mode) {
            PlaybackStateCompat.REPEAT_MODE_NONE -> NowPlaying.Repeat.OFF
            PlaybackStateCompat.REPEAT_MODE_ONE -> NowPlaying.Repeat.ONE
            PlaybackStateCompat.REPEAT_MODE_ALL, PlaybackStateCompat.REPEAT_MODE_GROUP -> NowPlaying.Repeat.ALL
            else -> if (customAction(c, listOf("repeat", "loop")) != null || compat != null) NowPlaying.Repeat.UNKNOWN
            else NowPlaying.Repeat.UNSUPPORTED
        }
    }
}
