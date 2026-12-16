package com.katsu.musicwidget.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import com.katsu.musicwidget.audio.Volume
import com.katsu.musicwidget.widget.WidgetUpdater

/**
 * The notification listener is how Android grants access to other apps' media
 * sessions. We do not read notifications; we only use the granted access to:
 *  - follow active media sessions and their metadata / playback state,
 *  - push widget updates when they change,
 *  - tick progress bars while playing *and* the screen is on,
 *  - follow media volume so the knobs rotate when hardware keys are used.
 */
class MediaListenerService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private val controllers = ArrayList<MediaController>()
    private var screenOn = true
    private var connected = false

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        attach(list.orEmpty())
        WidgetUpdater.requestFullUpdate(this)
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = WidgetUpdater.requestFullUpdate(this@MediaListenerService, 120)
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            WidgetUpdater.requestFullUpdate(this@MediaListenerService, 120)
            handler.postDelayed({ restartTicker() }, 200)
        }
        override fun onSessionDestroyed() {
            attach(MediaSessions.controllers(this@MediaListenerService))
            WidgetUpdater.requestFullUpdate(this@MediaListenerService)
        }
        override fun onExtrasChanged(extras: android.os.Bundle?) = WidgetUpdater.requestFullUpdate(this@MediaListenerService, 200)
        override fun onSessionEvent(event: String, extras: android.os.Bundle?) = WidgetUpdater.requestFullUpdate(this@MediaListenerService, 200)
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action != Intent.ACTION_SCREEN_OFF
            if (screenOn) {
                // Catch up immediately after the screen wakes.
                WidgetUpdater.requestFullUpdate(context, 0, force = true)
            }
            restartTicker()
        }
    }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onVolumeMaybeChanged()
    }

    private val volumeObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = onVolumeMaybeChanged()
    }

    /** Headphones / Bluetooth connect or disconnect: refresh the output indicator. */
    private val deviceCallback = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>?) =
            WidgetUpdater.requestFullUpdate(this@MediaListenerService, 400)
        override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>?) =
            WidgetUpdater.requestFullUpdate(this@MediaListenerService, 400)
    }

    private var tickerRunning = false

    private val ticker = object : Runnable {
        override fun run() {
            val np = WidgetUpdater.lastSnapshot
            if (!connected || !screenOn || !np.isPlaying || np.durationMs <= 0) { tickerRunning = false; return }
            WidgetUpdater.updateProgress(this@MediaListenerService)
            // Android re-sends the whole widget on every partial update, so tick sparingly:
            // about one progress segment per tick, between 2 and 10 s. The time readout is a
            // Chronometer and stays exact regardless.
            val interval = (np.durationMs / 120).coerceIn(2000L, 10000L)
            handler.postDelayed(this, interval)
        }
    }

    override fun onListenerConnected() {
        connected = true
        screenOn = getSystemService(PowerManager::class.java)?.isInteractive ?: true
        val msm = getSystemService(MediaSessionManager::class.java)
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, MediaSessions.listenerComponent(this), handler)
        } catch (_: SecurityException) { }
        attach(MediaSessions.controllers(this))

        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_USER_PRESENT)
        })
        val volFilter = IntentFilter(VOLUME_CHANGED_ACTION)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(volumeReceiver, volFilter, RECEIVER_EXPORTED)
        else registerReceiver(volumeReceiver, volFilter)
        contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volumeObserver)
        getSystemService(android.media.AudioManager::class.java)?.registerAudioDeviceCallback(deviceCallback, handler)

        WidgetUpdater.requestFullUpdate(this, 0, force = true)
        restartTicker()
    }

    override fun onListenerDisconnected() {
        connected = false
        handler.removeCallbacks(ticker)
        tickerRunning = false
        runCatching { getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsListener) }
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { unregisterReceiver(volumeReceiver) }
        runCatching { contentResolver.unregisterContentObserver(volumeObserver) }
        runCatching { getSystemService(android.media.AudioManager::class.java)?.unregisterAudioDeviceCallback(deviceCallback) }
        detachAll()
        WidgetUpdater.requestFullUpdate(this, force = true)
        // Ask the system to bind us again (e.g. after an app update). Ignored if access was revoked.
        runCatching { requestRebind(MediaSessions.listenerComponent(this)) }
    }

    /** Dark mode toggled: "System" themed widgets must re-render. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        WidgetUpdater.onLayoutChanged()
        WidgetUpdater.requestFullUpdate(this, 0, force = true)
    }

    private fun attach(list: List<MediaController>) {
        detachAll()
        list.forEach { c ->
            c.registerCallback(callback, handler)
            controllers += c
        }
        MediaSessions.pruneCompat(list)
        // Warm compat controllers so shuffle/repeat state is available on the next render.
        list.firstOrNull()?.let { MediaSessions.compat(this, it) }
    }

    private fun detachAll() {
        controllers.forEach { runCatching { it.unregisterCallback(callback) } }
        controllers.clear()
    }

    /**
     * Start the progress ticker if it isn't already running. Players report playback state
     * many times a second, so this must not reset a running ticker, or it would never fire.
     */
    private fun restartTicker() {
        if (!connected || !screenOn || !WidgetUpdater.hasProgressWidgets(this)) {
            handler.removeCallbacks(ticker); tickerRunning = false; return
        }
        if (tickerRunning) return
        tickerRunning = true
        handler.postDelayed(ticker, 1000)
    }

    private fun onVolumeMaybeChanged() {
        if (!WidgetUpdater.hasAnyWidgets(this)) return
        WidgetUpdater.animateKnob(this, Volume.level(this).fraction)
    }

    companion object {
        /** Sticky-ish system broadcast sent on every stream volume change (not in the public SDK). */
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"

        fun ensureBound(context: Context) {
            if (MediaSessions.hasAccess(context)) {
                runCatching { requestRebind(MediaSessions.listenerComponent(context)) }
            }
        }
    }
}
