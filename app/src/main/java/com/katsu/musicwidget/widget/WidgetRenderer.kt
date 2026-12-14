package com.katsu.musicwidget.widget

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.katsu.musicwidget.R
import com.katsu.musicwidget.audio.Volume
import com.katsu.musicwidget.design.WidgetTheme
import com.katsu.musicwidget.media.NowPlaying
import com.katsu.musicwidget.prefs.Prefs
import com.katsu.musicwidget.render.DitherArt
import com.katsu.musicwidget.render.EnclosureRenderer
import com.katsu.musicwidget.render.KnobRenderer
import com.katsu.musicwidget.render.PixelFont
import com.katsu.musicwidget.ui.MainActivity
import com.katsu.musicwidget.ui.VolumeActivity
import kotlin.math.roundToInt

/**
 * Builds the RemoteViews for one widget instance from a [NowPlaying] snapshot.
 *
 * Structure and static chrome come from XML (vector / layer-list drawables);
 * everything that needs pixel-exact output (pixel font, dithered art, the knob)
 * is rendered to bitmaps sized for the measured slots of this instance.
 */
object WidgetRenderer {

    private const val LABEL_COLOR = 0xFFBDBDBD.toInt()

    class Request(
        val context: Context,
        val size: WidgetSize,
        val dims: WidgetDims,
        val np: NowPlaying,
        val theme: WidgetTheme,
        val volume: Volume.Level,
        val prefs: Prefs,
    )

    /** The result keeps the knob slot so knob-only animation frames can be rendered later. */
    class Result(val views: RemoteViews, val knobPx: Int)

    fun build(r: Request): Result {
        val ctx = r.context
        val density = ctx.resources.displayMetrics.density
        val scale = r.dims.scale(r.size)
        val wPx = r.dims.widthPx(density)
        val hPx = r.dims.heightPx(density)

        val skeleton = { btnScale: Float, artCap: Int, dots: Dots ->
            // Skeleton with placeholder bitmaps of the right heights.
            base(r, btnScale, artCap, dots).also { rv ->
                if (r.size.hasText) {
                    rv.setImageViewBitmap(R.id.title, stub(dots.title * (7 * r.size.titleLines + (r.size.titleLines - 1))))
                    rv.setImageViewBitmap(R.id.artist, stub(dots.artist * 7))
                }
                if (r.size.hasNowLabel) rv.setImageViewBitmap(R.id.now_label, stub(dots.label * 7))
                rv.setImageViewResource(R.id.art, R.drawable.art_measure)
            }
        }
        // Pass 1: display size and whether the buttons fit. The pixel font is then sized from the
        // display itself, so text keeps the reference proportions however the widget is resized.
        // Pass 2 measures the final arrangement (artwork capped, buttons shrunk to fit).
        val key = "${r.size}:$wPx:$hPx:$scale"
        val pre = WidgetMetrics.measure(ctx, "$key:pre", wPx, hPx) { skeleton(scale, 0, Dots(2, 2, 2)) }
        val dots = dotsFor(r.size, pre, density)
        val artCap = (pre.display * r.size.artMaxFraction).roundToInt().coerceAtLeast(1)
        val btnScale = if (Build.VERSION.SDK_INT >= 31) scale * (pre.transportFit * 0.98f).coerceAtMost(1f) else scale
        val slots = WidgetMetrics.measure(ctx, "$key:$artCap:$btnScale:$dots", wPx, hPx) { skeleton(btnScale, artCap, dots) }

        val rv = base(r, btnScale, artCap, dots)
        content(r, rv, slots, dots.title, dots.artist, dots.label)
        rv.setImageViewBitmap(
            R.id.chrome,
            EnclosureRenderer.render(wPx, hPx, density, r.theme.chrome, r.theme.dark, r.size.tabWidthDp, r.size.tabEndDp, r.prefs.grain),
        )
        if (r.size.hasKnob && slots.knob > 0) {
            rv.setImageViewBitmap(R.id.knob, KnobRenderer.render(slots.knob, r.volume.fraction, r.theme.knob, active = false))
        }
        return Result(rv, slots.knob)
    }

    data class Dots(val title: Int, val artist: Int, val label: Int)

    /** Font pixel sizes from the measured display: cap height ∝ display height, capped by width. */
    private fun dotsFor(size: WidgetSize, m: WidgetMetrics.Slots, density: Float): Dots {
        if (!size.hasText) return Dots(1, 1, 1)
        val byHeight = m.displayHeight * size.titleCap / 7f
        // Pass-1 artwork is uncapped, so estimate the text column from the display instead.
        val textWidth = m.display * (1f - size.artMaxFraction) - 8f * density
        val byWidth = textWidth / (PixelFont.ADVANCE * size.minTitleChars)
        val byStack = (m.displayHeight - size.stackFixedDp * density) / size.stackRows
        val title = minOf(byHeight, byWidth, byStack, 3.2f * density).toInt().coerceAtLeast(1)
        return Dots(
            title = title,
            artist = (title * 0.8f).roundToInt().coerceAtLeast(1),
            label = (title * 0.75f).roundToInt().coerceAtLeast(1),
        )
    }

    /** A knob-only partial update (animation frame). */
    fun knobFrame(context: Context, size: WidgetSize, knobPx: Int, fraction: Float, theme: WidgetTheme, active: Boolean): RemoteViews =
        RemoteViews(context.packageName, size.layout).apply {
            setImageViewBitmap(R.id.knob, KnobRenderer.render(knobPx, fraction, theme.knob, active))
        }

    /** A progress-only partial update. */
    fun progressFrame(context: Context, size: WidgetSize, np: NowPlaying): RemoteViews =
        RemoteViews(context.packageName, size.layout).apply {
            setProgressBar(R.id.progress, 1000, np.progressPermille(), false)
        }

    // ------------------------------------------------------------------ chrome + state

    private fun base(r: Request, scale: Float, artCap: Int, dots: Dots): RemoteViews {
        val ctx = r.context
        val t = r.theme
        val np = r.np
        val rv = RemoteViews(ctx.packageName, r.size.layout)

        if (artCap > 0) {
            rv.setInt(R.id.art, "setMaxWidth", artCap)
            rv.setInt(R.id.art, "setMaxHeight", artCap)
        }

        // Enclosure chrome bitmap is set in build(); the XML fallback only shows before the first update.
        rv.setImageViewResource(R.id.chrome, t.enclosure)
        rv.setInt(R.id.logo, "setColorFilter", t.logo)
        if (r.size.hasGrille) rv.setInt(R.id.grille, "setColorFilter", t.grille)
        if (r.size != WidgetSize.S1x1) rv.setTextColor(R.id.brand, t.label)

        // Tactile buttons (scaled to the instance size on Android 12+)
        if (Build.VERSION.SDK_INT >= 31) {
            for ((id, wh) in r.size.buttons) {
                rv.setViewLayoutWidth(id, wh.first * scale, TypedValue.COMPLEX_UNIT_DIP)
                rv.setViewLayoutHeight(id, wh.second * scale, TypedValue.COMPLEX_UNIT_DIP)
                // Glyph sits on the cap face, which is centred above the view centre (room for the shadow).
                val hPx = wh.second * scale * ctx.resources.displayMetrics.density
                val side = (hPx * (if (wh.first > wh.second) 0.3f else 0.31f)).roundToInt()
                rv.setViewPadding(id, side, (hPx * 0.25f).roundToInt(), side, (hPx * 0.35f).roundToInt())
            }
        }
        for (id in listOf(R.id.btn_prev, R.id.btn_next)) {
            rv.setInt(id, "setBackgroundResource", t.buttonRound)
            rv.setInt(id, "setColorFilter", t.icon)
        }
        // Play: orange when playing (active playback), neutral cap with ▶ when paused.
        if (np.isPlaying) {
            rv.setInt(R.id.btn_play, "setBackgroundResource", R.drawable.btn_round_accent)
            rv.setImageViewResource(R.id.btn_play, R.drawable.ic_play_pause_btn)
            rv.setInt(R.id.btn_play, "setColorFilter", 0xFFFFFFFF.toInt())
        } else {
            rv.setInt(R.id.btn_play, "setBackgroundResource", t.buttonRound)
            rv.setImageViewResource(R.id.btn_play, R.drawable.ic_play_btn)
            rv.setInt(R.id.btn_play, "setColorFilter", t.icon)
        }
        if (r.size.hasLike) {
            rv.setInt(R.id.btn_like, "setBackgroundResource", t.buttonSquare)
            val liked = np.like == NowPlaying.Toggle.ON
            rv.setImageViewResource(R.id.btn_like, if (liked) R.drawable.ic_heart_filled_btn else R.drawable.ic_heart_btn)
            rv.setInt(R.id.btn_like, "setColorFilter", if (liked) WidgetTheme.ACCENT else t.icon)
            rv.setInt(R.id.btn_like, "setImageAlpha", if (np.hasSession) 255 else 110)
        }
        if (r.size.hasShuffleRepeat) {
            rv.setInt(R.id.btn_shuffle, "setBackgroundResource", t.segmentLeft)
            rv.setInt(R.id.btn_repeat, "setBackgroundResource", t.segmentRight)
            rv.setInt(R.id.btn_shuffle, "setColorFilter", if (np.shuffle == NowPlaying.Toggle.ON) WidgetTheme.ACCENT else t.icon)
            rv.setInt(R.id.btn_shuffle, "setImageAlpha", if (np.shuffle == NowPlaying.Toggle.UNSUPPORTED) 90 else 255)
            rv.setImageViewResource(R.id.btn_repeat, if (np.repeat == NowPlaying.Repeat.ONE) R.drawable.ic_repeat_one_btn else R.drawable.ic_repeat_btn)
            val repeatOn = np.repeat == NowPlaying.Repeat.ONE || np.repeat == NowPlaying.Repeat.ALL
            rv.setInt(R.id.btn_repeat, "setColorFilter", if (repeatOn) WidgetTheme.ACCENT else t.icon)
            rv.setInt(R.id.btn_repeat, "setImageAlpha", if (np.repeat == NowPlaying.Repeat.UNSUPPORTED) 90 else 255)
        }

        // Equalizer: launcher-animated while playing, static otherwise.
        if (r.size.hasEq) {
            val animate = np.isPlaying && r.prefs.animatedEq
            rv.setViewVisibility(R.id.eq_anim, if (animate) View.VISIBLE else View.GONE)
            rv.setViewVisibility(R.id.eq_static, if (animate) View.GONE else View.VISIBLE)
            rv.setImageViewResource(R.id.eq_static, if (np.isPlaying) R.drawable.eq_static else R.drawable.eq_idle)
        }

        // Progress + time (Chronometer ticks in the launcher)
        if (r.size.hasProgress) {
            val showTime = np.hasSession && np.durationMs > 0
            rv.setViewVisibility(R.id.progress_row, if (np.hasSession) View.VISIBLE else View.INVISIBLE)
            rv.setViewVisibility(R.id.time_row, if (showTime) View.VISIBLE else View.GONE)
            rv.setProgressBar(R.id.progress, 1000, np.progressPermille(), false)
            if (r.size.hasText) {
                val ts = dots.artist * 7 * (if (r.size == WidgetSize.S4x1 || r.size == WidgetSize.S2x1) 1.25f else 1.5f)
                rv.setTextViewTextSize(R.id.time_elapsed, TypedValue.COMPLEX_UNIT_PX, ts)
                rv.setTextViewTextSize(R.id.time_total, TypedValue.COMPLEX_UNIT_PX, ts)
            }
            if (showTime) {
                val base = SystemClock.elapsedRealtime() - np.currentPositionMs()
                rv.setChronometer(R.id.time_elapsed, base, null, np.isPlaying)
                rv.setTextViewText(R.id.time_total, " / " + formatTime(np.durationMs, pad = np.durationMs < 600_000))
            }
        }

        clicks(r, rv)
        return rv
    }

    private fun content(r: Request, rv: RemoteViews, s: WidgetMetrics.Slots, titleDot: Int, artistDot: Int, labelDot: Int) {
        val ctx = r.context
        val np = r.np
        val dpi = ctx.resources.displayMetrics.densityDpi
        val (title, artist) = when {
            np.access == NowPlaying.Access.MISSING ->
                ctx.getString(R.string.state_no_access) to ctx.getString(R.string.state_no_access_sub)
            !np.hasSession ->
                ctx.getString(R.string.state_nothing) to ctx.getString(R.string.state_nothing_sub)
            else -> (np.title ?: np.album ?: "—") to (np.artist ?: ctx.getString(R.string.unknown_artist))
        }
        if (r.size.hasText) {
            val shownTitle = if (r.size == WidgetSize.S2x1 && np.hasSession) (if (np.isPlaying) "▶ " else "⏸ ") + title else title
            rv.setImageViewBitmap(R.id.title, PixelFont.render(shownTitle, titleDot, s.title, r.size.titleLines, WidgetTheme.PIXEL, densityDpi = dpi))
            rv.setImageViewBitmap(R.id.artist, PixelFont.render(artist, artistDot, s.artist, 1, 0xFFB8B8B8.toInt(), densityDpi = dpi))
        }
        if (r.size.hasNowLabel) {
            val label = when {
                np.access == NowPlaying.Access.MISSING -> "■ Setup"
                !np.hasSession -> "■ Idle"
                np.isPlaying -> "▶ " + ctx.getString(R.string.state_now_playing)
                else -> "⏸ " + ctx.getString(R.string.state_paused)
            }
            rv.setImageViewBitmap(R.id.now_label, PixelFont.render(label, labelDot, s.label, 1, LABEL_COLOR, densityDpi = dpi))
            val badge = np.packageName?.takeIf { s.badge > 0 }?.let { DitherArt.sourceBadge(ctx, it, s.badge) }
            if (badge != null) {
                rv.setImageViewBitmap(R.id.source_icon, badge)
                rv.setViewVisibility(R.id.source_icon, View.VISIBLE)
            } else {
                rv.setViewVisibility(R.id.source_icon, View.GONE)
            }
        }
        // Artwork: dithered at ~2 device px per LCD dot.
        val artPx = s.art.coerceIn(16, 320)
        val grid = (artPx / 2).coerceIn(28, 96)
        val art = when {
            np.access == NowPlaying.Access.MISSING -> DitherArt.placeholder(grid, artPx, variant = 1)
            np.art != null -> DitherArt.dither(np.art, np.trackKey + "#" + DitherArt.signature(np.art), grid, artPx)
            else -> DitherArt.placeholder(grid, artPx)
        }
        rv.setImageViewBitmap(R.id.art, art)
        rv.setContentDescription(R.id.display, if (np.hasSession) "$title — $artist" else title)
    }

    // ------------------------------------------------------------------ interaction

    private fun clicks(r: Request, rv: RemoteViews) {
        val ctx = r.context
        fun action(a: String) = WidgetActionReceiver.pendingIntent(ctx, a)
        rv.setOnClickPendingIntent(R.id.btn_play, action(WidgetActionReceiver.ACTION_PLAY_PAUSE))
        rv.setOnClickPendingIntent(R.id.btn_prev, action(WidgetActionReceiver.ACTION_PREV))
        rv.setOnClickPendingIntent(R.id.btn_next, action(WidgetActionReceiver.ACTION_NEXT))
        if (r.size.hasLike) rv.setOnClickPendingIntent(R.id.btn_like, action(WidgetActionReceiver.ACTION_LIKE))
        if (r.size.hasShuffleRepeat) {
            rv.setOnClickPendingIntent(R.id.btn_shuffle, action(WidgetActionReceiver.ACTION_SHUFFLE))
            rv.setOnClickPendingIntent(R.id.btn_repeat, action(WidgetActionReceiver.ACTION_REPEAT))
        }
        if (r.size.hasKnob) {
            rv.setOnClickPendingIntent(R.id.knob_down, action(WidgetActionReceiver.ACTION_VOL_DOWN))
            rv.setOnClickPendingIntent(R.id.knob_up, action(WidgetActionReceiver.ACTION_VOL_UP))
            rv.setOnClickPendingIntent(
                R.id.knob_center,
                PendingIntent.getActivity(
                    ctx, 40, Intent(ctx, VolumeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        }
        val open = openPlayerIntent(ctx, r.np)
        rv.setOnClickPendingIntent(R.id.display, open)
        rv.setOnClickPendingIntent(R.id.enclosure, open)
    }

    /** Tap outside the controls: open the playing app (or our setup screen). */
    private fun openPlayerIntent(ctx: Context, np: NowPlaying): PendingIntent {
        if (np.access == NowPlaying.Access.GRANTED) {
            np.sessionActivity?.let { return it }
            np.packageName?.let { pkg ->
                ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { launch ->
                    return PendingIntent.getActivity(ctx, 41, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                }
            }
        }
        return PendingIntent.getActivity(
            ctx, 42, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    // ------------------------------------------------------------------ utils

    private fun stub(heightPx: Int): Bitmap = Bitmap.createBitmap(1, heightPx.coerceAtLeast(1), Bitmap.Config.ALPHA_8)

    /** Matches the Chronometer's own format (MM:SS, H:MM:SS) so "02:14 / 03:20" lines up. */
    fun formatTime(ms: Long, pad: Boolean = true): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return when {
            h > 0 -> "%d:%02d:%02d".format(h, m, s)
            pad -> "%02d:%02d".format(m, s)
            else -> "%d:%02d".format(m, s)
        }
    }

    @Suppress("unused")
    private fun component(ctx: Context, size: WidgetSize) = ComponentName(ctx, size.providerClass)
}
