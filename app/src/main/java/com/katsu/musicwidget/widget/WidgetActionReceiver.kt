package com.katsu.musicwidget.widget

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.katsu.musicwidget.audio.Haptics
import com.katsu.musicwidget.audio.Volume
import com.katsu.musicwidget.media.MediaSessions
import com.katsu.musicwidget.media.NowPlaying
import com.katsu.musicwidget.media.PlayerCommands
import com.katsu.musicwidget.prefs.Prefs

/** Handles taps on widget controls. */
class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        when (intent.action) {
            ACTION_PLAY_PAUSE -> {
                Haptics.tick(context, strong = true)
                val before = MediaSessions.snapshot(context)
                PlayerCommands.playPause(context)
                // Optimistic flip so the orange cap reacts instantly; the session callback confirms.
                if (before.hasSession) WidgetUpdater.updateAll(context, before.copy(isPlaying = !before.isPlaying))
                WidgetUpdater.requestFullUpdate(context, 450, pending)
            }
            ACTION_NEXT -> { Haptics.tick(context); PlayerCommands.next(context); WidgetUpdater.requestFullUpdate(context, 400, pending) }
            ACTION_PREV -> { Haptics.tick(context); PlayerCommands.previous(context); WidgetUpdater.requestFullUpdate(context, 400, pending) }
            ACTION_LIKE -> {
                Haptics.tick(context)
                val now = PlayerCommands.toggleLike(context)
                if (now != null) {
                    val s = MediaSessions.snapshot(context)
                    WidgetUpdater.updateAll(context, s.copy(like = if (now) NowPlaying.Toggle.ON else NowPlaying.Toggle.OFF))
                }
                WidgetUpdater.requestFullUpdate(context, 500, pending)
            }
            ACTION_SHUFFLE -> { Haptics.tick(context); PlayerCommands.toggleShuffle(context); WidgetUpdater.requestFullUpdate(context, 350, pending) }
            ACTION_REPEAT -> { Haptics.tick(context); PlayerCommands.cycleRepeat(context); WidgetUpdater.requestFullUpdate(context, 350, pending) }
            ACTION_VOL_DOWN, ACTION_VOL_UP -> {
                val prefs = Prefs(context)
                val dir = if (intent.action == ACTION_VOL_UP) 1 else -1
                val after = Volume.adjust(context, dir * prefs.volumeSteps, prefs.showSystemVolumeUi)
                Haptics.tick(context)
                WidgetUpdater.animateKnob(context, after.fraction, pending)
            }
            else -> pending.finish()
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.katsu.musicwidget.PLAY_PAUSE"
        const val ACTION_NEXT = "com.katsu.musicwidget.NEXT"
        const val ACTION_PREV = "com.katsu.musicwidget.PREV"
        const val ACTION_LIKE = "com.katsu.musicwidget.LIKE"
        const val ACTION_SHUFFLE = "com.katsu.musicwidget.SHUFFLE"
        const val ACTION_REPEAT = "com.katsu.musicwidget.REPEAT"
        const val ACTION_VOL_DOWN = "com.katsu.musicwidget.VOL_DOWN"
        const val ACTION_VOL_UP = "com.katsu.musicwidget.VOL_UP"

        private val ALL = listOf(ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREV, ACTION_LIKE, ACTION_SHUFFLE, ACTION_REPEAT, ACTION_VOL_DOWN, ACTION_VOL_UP)

        fun pendingIntent(context: Context, action: String): PendingIntent =
            PendingIntent.getBroadcast(
                context, ALL.indexOf(action) + 1,
                Intent(context, WidgetActionReceiver::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
