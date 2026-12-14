package com.katsu.musicwidget.widget

import androidx.annotation.LayoutRes
import com.katsu.musicwidget.R

/**
 * The five widget form factors. Each declares its layout, the size it was
 * designed at (used to scale tactile controls on Android 12+), which features
 * it shows, and the pixel-font sizes for its display.
 */
enum class WidgetSize(
    @LayoutRes val layout: Int,
    val label: String,
    val designWidthDp: Float,
    val designHeightDp: Float,
    /** Size of one font pixel in dp. */
    val titleDotDp: Float,
    val artistDotDp: Float,
    val labelDotDp: Float,
    val titleLines: Int,
    val hasText: Boolean,
    val hasKnob: Boolean,
    val hasNowLabel: Boolean,
    val hasEq: Boolean,
    val hasLike: Boolean,
    val hasShuffleRepeat: Boolean,
    val hasProgress: Boolean,
    val hasGrille: Boolean,
    /** Tactile buttons and their design sizes (dp): id to (width, height). */
    val buttons: Map<Int, Pair<Float, Float>>,
    /** Artwork never takes more than this share of the display width. */
    val artMaxFraction: Float = 0.42f,
) {
    S1x1(
        R.layout.widget_1x1, "1×1", 104f, 118f,
        titleDotDp = 1f, artistDotDp = 1f, labelDotDp = 1f, titleLines = 1,
        hasText = false, hasKnob = false, hasNowLabel = false, hasEq = true, hasLike = false,
        hasShuffleRepeat = false, hasProgress = false, hasGrille = false,
        buttons = mapOf(R.id.btn_prev to (21f to 21f), R.id.btn_play to (24f to 24f), R.id.btn_next to (21f to 21f)),
        artMaxFraction = 0.8f,
    ),
    S2x1(
        R.layout.widget_2x1, "2×1", 220f, 112f,
        titleDotDp = 0.72f, artistDotDp = 0.62f, labelDotDp = 0.6f, titleLines = 1,
        hasText = true, hasKnob = true, hasNowLabel = false, hasEq = false, hasLike = true,
        hasShuffleRepeat = false, hasProgress = true, hasGrille = true,
        buttons = mapOf(R.id.btn_prev to (25f to 25f), R.id.btn_play to (29f to 29f), R.id.btn_next to (25f to 25f), R.id.btn_like to (25f to 25f)),
        artMaxFraction = 0.34f,
    ),
    S2x2(
        R.layout.widget_2x2, "2×2", 206f, 196f,
        titleDotDp = 0.78f, artistDotDp = 0.66f, labelDotDp = 0.6f, titleLines = 2,
        hasText = true, hasKnob = true, hasNowLabel = true, hasEq = false, hasLike = true,
        hasShuffleRepeat = false, hasProgress = true, hasGrille = true,
        buttons = mapOf(R.id.btn_prev to (25f to 25f), R.id.btn_play to (29f to 29f), R.id.btn_next to (25f to 25f), R.id.btn_like to (25f to 25f)),
    ),
    S4x1(
        R.layout.widget_4x1, "4×1", 360f, 86f,
        titleDotDp = 0.78f, artistDotDp = 0.66f, labelDotDp = 0.6f, titleLines = 1,
        hasText = true, hasKnob = false, hasNowLabel = false, hasEq = false, hasLike = true,
        hasShuffleRepeat = false, hasProgress = true, hasGrille = true,
        buttons = mapOf(R.id.btn_prev to (24f to 24f), R.id.btn_play to (28f to 28f), R.id.btn_next to (24f to 24f), R.id.btn_like to (24f to 24f)),
        artMaxFraction = 0.3f,
    ),
    S4x2(
        R.layout.widget_4x2, "4×2", 380f, 196f,
        titleDotDp = 0.95f, artistDotDp = 0.72f, labelDotDp = 0.62f, titleLines = 2,
        hasText = true, hasKnob = true, hasNowLabel = true, hasEq = true, hasLike = true,
        hasShuffleRepeat = true, hasProgress = true, hasGrille = true,
        buttons = mapOf(
            R.id.btn_prev to (30f to 30f), R.id.btn_play to (34f to 34f), R.id.btn_next to (30f to 30f),
            R.id.btn_like to (30f to 30f), R.id.btn_shuffle to (38f to 30f), R.id.btn_repeat to (38f to 30f),
        ),
        artMaxFraction = 0.4f,
    );

    val providerClass: Class<out MusicWidgetProvider>
        get() = when (this) {
            S1x1 -> Widget1x1Provider::class.java
            S2x1 -> Widget2x1Provider::class.java
            S2x2 -> Widget2x2Provider::class.java
            S4x1 -> Widget4x1Provider::class.java
            S4x2 -> Widget4x2Provider::class.java
        }
}
