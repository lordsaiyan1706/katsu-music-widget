package com.katsu.musicwidget.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.SparseIntArray
import android.view.animation.DecelerateInterpolator
import com.katsu.musicwidget.audio.Volume
import com.katsu.musicwidget.design.WidgetTheme
import com.katsu.musicwidget.media.MediaSessions
import com.katsu.musicwidget.media.NowPlaying
import com.katsu.musicwidget.prefs.Prefs
import com.katsu.musicwidget.render.DitherArt

/**
 * Central place that pushes RemoteViews to every placed widget.
 *
 * - Full updates are debounced and coalesced; one media snapshot serves all instances.
 * - Progress ticks and knob animation frames use partiallyUpdateAppWidget so only
 *   the changed view is sent across to the launcher.
 * All calls are expected on the main thread.
 */
object WidgetUpdater {

    private const val TAG = "MusicWidget"
    private val main = Handler(Looper.getMainLooper())

    /** Last rendered snapshot (used by the progress ticker). */
    @Volatile var lastSnapshot: NowPlaying = NowPlaying.IDLE
        private set

    /** Knob slot size per widget id, from the last full render. */
    private val knobPx = SparseIntArray()
    private val idSize = HashMap<Int, WidgetSize>()
    /** Display panel size per widget id (for the volume readout). */
    private val displaySize = HashMap<Int, Pair<Int, Int>>()
    /** Artwork shown per widget id (for the dissolve between tracks). */
    private val artMemory = HashMap<Int, WidgetRenderer.ArtMemory>()

    /** The volume fraction currently drawn on the knobs. */
    private var shownVolume = -1f
    private var knobAnimToken = 0L

    private var pendingFull: Runnable? = null
    private val pendingResults = ArrayList<BroadcastReceiver.PendingResult>()

    fun manager(context: Context): AppWidgetManager = AppWidgetManager.getInstance(context)

    fun ids(context: Context, size: WidgetSize): IntArray =
        manager(context).getAppWidgetIds(ComponentName(context, size.providerClass))

    fun hasAnyWidgets(context: Context) = WidgetSize.entries.any { ids(context, it).isNotEmpty() }

    fun hasProgressWidgets(context: Context) = WidgetSize.entries.any { it.hasProgress && ids(context, it).isNotEmpty() }

    /**
     * Debounced full refresh of every widget. If [pending] is given (from a
     * receiver's goAsync), it is finished once the refresh has run.
     */
    private var pendingForce = false

    /**
     * Debounced refresh of every widget. Unless [force]d, it is skipped when nothing
     * visible changed: players report playback state many times a second, and a full
     * update makes some launchers rebuild the whole widget. Progress is handled by the
     * cheap partial ticker instead. Force it for theme / settings / layout changes.
     */
    fun requestFullUpdate(
        context: Context, delayMs: Long = 80, pending: BroadcastReceiver.PendingResult? = null, force: Boolean = false,
    ) {
        val app = context.applicationContext
        pending?.let { pendingResults += it }
        pendingFull?.let { main.removeCallbacks(it) }
        pendingForce = pendingForce || force
        val r = Runnable {
            pendingFull = null
            val forced = pendingForce
            pendingForce = false
            try { updateAll(app, force = forced) } catch (e: Exception) { Log.w(TAG, "update failed", e) }
            pendingResults.forEach { runCatching { it.finish() } }
            pendingResults.clear()
        }
        pendingFull = r
        main.postDelayed(r, delayMs)
    }

    /** Render every widget now; with [force] false, only if something visible changed. */
    fun updateAll(context: Context, override: NowPlaying? = null, force: Boolean = true) {
        val np = override ?: MediaSessions.snapshot(context)
        if (!force && override == null && looksTheSame(lastSnapshot, np)) {
            lastSnapshot = np          // keep the position fresh for the progress ticker
            updateProgress(context)
            return
        }
        lastSnapshot = np
        for (size in WidgetSize.entries) {
            val ids = ids(context, size)
            if (ids.isNotEmpty()) update(context, size, ids, np)
        }
    }

    /** Same track, artwork, states and route, and the position hasn't jumped (no seek). */
    private fun looksTheSame(a: NowPlaying, b: NowPlaying): Boolean {
        fun key(n: NowPlaying) = n.copy(art = null, positionMs = 0, positionUpdateElapsed = 0, sessionActivity = null)
        if (key(a) != key(b)) return false
        if (a.art?.let(DitherArt::signature) != b.art?.let(DitherArt::signature)) return false
        val now = SystemClock.elapsedRealtime()
        return kotlin.math.abs(a.currentPositionMs(now) - b.currentPositionMs(now)) < 1500
    }

    /** Number of full widget renders so far (tests check that idle reports don't cause any). */
    @androidx.annotation.VisibleForTesting
    var fullRenders = 0
        private set

    fun update(context: Context, size: WidgetSize, ids: IntArray, snapshot: NowPlaying? = null) {
        if (ids.isEmpty()) return
        fullRenders++
        val np = snapshot ?: MediaSessions.snapshot(context).also { lastSnapshot = it }
        val prefs = Prefs(context)
        val theme = WidgetTheme.resolve(context, prefs)
        val volume = Volume.level(context)
        shownVolume = volume.fraction
        val mgr = manager(context)
        for (id in ids) {
            val mem = artMemory.getOrPut(id) { WidgetRenderer.ArtMemory() }
            val req = WidgetRenderer.Request(context, size, WidgetDims.of(mgr, id, size, context), np, theme, volume, prefs, mem)
            val result = WidgetRenderer.build(req)
            knobPx.put(id, result.knobPx)
            displaySize[id] = result.displayW to result.displayH
            idSize[id] = size
            mgr.updateAppWidget(id, result.views)
        }
    }

    /** Push the extrapolated playback position to progress bars. */
    fun updateProgress(context: Context) {
        val np = lastSnapshot
        if (!np.hasSession || np.durationMs <= 0) return
        val mgr = manager(context)
        for (size in WidgetSize.entries) {
            if (!size.hasProgress) continue
            val ids = ids(context, size)
            if (ids.isNotEmpty()) mgr.partiallyUpdateAppWidget(ids, WidgetRenderer.progressFrame(context, size, np))
        }
    }

    /**
     * Animate the knobs from the drawn volume to [to]: a few eased frames with
     * the arc lit orange and a "VOL nn%" readout over the display, then settle
     * back to the neutral arc and the now-playing screen.
     */
    fun animateKnob(context: Context, to: Float, pending: BroadcastReceiver.PendingResult? = null) {
        val app = context.applicationContext
        val from = if (shownVolume < 0f) to else shownVolume
        if (from == to && pending == null && shownVolume >= 0f) return
        val token = SystemClock.uptimeMillis().also { knobAnimToken = it }
        val theme = WidgetTheme.resolve(app)
        val mgr = manager(app)
        val targets = WidgetSize.entries.filter { it.hasKnob }.flatMap { s -> ids(app, s).map { it to s } }
        if (targets.isEmpty()) { pending?.finish(); return }
        if (targets.any { knobPx.get(it.first, 0) == 0 }) {
            // Process was restarted: no cached slot sizes yet, do a normal render.
            shownVolume = to
            requestFullUpdate(app, 0, pending, force = true)
            return
        }
        val frames = 6
        val interp = DecelerateInterpolator(1.6f)
        for (i in 1..frames) {
            main.postDelayed({
                if (knobAnimToken != token) return@postDelayed
                val f = from + (to - from) * interp.getInterpolation(i / frames.toFloat())
                shownVolume = f
                pushKnob(app, mgr, targets, f, theme, active = true, readout = true)
            }, i * 28L)
        }
        main.postDelayed({
            if (knobAnimToken == token) {
                shownVolume = to
                pushKnob(app, mgr, targets, to, theme, active = false, readout = true)
            }
        }, 900L)
        main.postDelayed({
            // Back to the now-playing screen, unless another turn started meanwhile.
            if (knobAnimToken == token) hideReadout(app, mgr, targets)
            pending?.finish()
        }, 1600L)
    }

    private fun pushKnob(
        ctx: Context, mgr: AppWidgetManager, targets: List<Pair<Int, WidgetSize>>,
        f: Float, theme: WidgetTheme, active: Boolean, readout: Boolean,
    ) {
        val dpi = ctx.resources.displayMetrics.densityDpi
        // Group by slot sizes so identical frames are rendered once.
        targets.groupBy { (id, s) -> Triple(s, knobPx.get(id, 0), displaySize[id]) }.forEach { (key, list) ->
            val (size, px, display) = key
            if (px <= 0) return@forEach
            val rv = WidgetRenderer.knobFrame(ctx, size, px, f, theme, active)
            if (readout && display != null && display.first > 0 && display.second > 0) {
                rv.setImageViewBitmap(com.katsu.musicwidget.R.id.vol_overlay,
                    com.katsu.musicwidget.render.VolumeReadout.render(display.first, display.second, f, dpi))
                rv.setViewVisibility(com.katsu.musicwidget.R.id.vol_overlay, android.view.View.VISIBLE)
            }
            mgr.partiallyUpdateAppWidget(list.map { it.first }.toIntArray(), rv)
        }
    }

    private fun hideReadout(ctx: Context, mgr: AppWidgetManager, targets: List<Pair<Int, WidgetSize>>) {
        targets.groupBy { it.second }.forEach { (size, list) ->
            mgr.partiallyUpdateAppWidget(list.map { it.first }.toIntArray(), WidgetRenderer.volumeOverlayFrame(ctx, size, null))
        }
    }

    fun forget(ids: IntArray) {
        ids.forEach { knobPx.delete(it); idSize.remove(it); displaySize.remove(it); artMemory.remove(it) }
    }

    fun onLayoutChanged() = WidgetMetrics.clear()
}
