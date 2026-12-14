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
    /** Title cap height as a share of the display's inner height (pixel font scales with the display). */
    val titleCap: Float,
    /** The title font shrinks if fewer than this many characters would fit on a line. */
    val minTitleChars: Int,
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
    /**
     * Vertical budget of the display's text stack: its height in title-font pixels
     * (label + title lines + artist + time readout) plus fixed gaps in dp.
     */
    val stackRows: Float = 21f,
    val stackFixedDp: Float = 14f,
    /** Orange slider tab: width and distance from the right edge (dp). */
    val tabWidthDp: Float = 30f,
    val tabEndDp: Float = 26f,
) {
    S1x1(
        R.layout.widget_1x1, "1×1", 104f, 118f,
        titleCap = 0.1f, minTitleChars = 8, titleLines = 1,
        hasText = false, hasKnob = false, hasNowLabel = false, hasEq = true, hasLike = false,
        hasShuffleRepeat = false, hasProgress = false, hasGrille = false,
        buttons = mapOf(R.id.btn_prev to (25f to 25f), R.id.btn_play to (29f to 29f), R.id.btn_next to (25f to 25f)),
        artMaxFraction = 0.8f, tabWidthDp = 22f, tabEndDp = 16f,
    ),
    S2x1(
        R.layout.widget_2x1, "2×1", 220f, 112f,
        titleCap = 0.15f, minTitleChars = 13, titleLines = 1,
        hasText = true, hasKnob = true, hasNowLabel = false, hasEq = false, hasLike = true,
        hasShuffleRepeat = false, hasProgress = true, hasGrille = true,
        buttons = mapOf(R.id.btn_prev to (27f to 27f), R.id.btn_play to (32f to 32f), R.id.btn_next to (27f to 27f), R.id.btn_like to (27f to 27f)),
        artMaxFraction = 0.34f, tabEndDp = 24f, stackRows = 19.5f, stackFixedDp = 7f,
    ),
    S2x2(
        R.layout.widget_2x2, "2×2", 206f, 196f,
        titleCap = 0.088f, minTitleChars = 10, titleLines = 2,
        hasText = true, hasKnob = true, hasNowLabel = true, hasEq = false, hasLike = true,
        hasShuffleRepeat = false, hasProgress = true, hasGrille = true,
        buttons = mapOf(R.id.btn_prev to (30f to 30f), R.id.btn_play to (35f to 35f), R.id.btn_next to (30f to 30f), R.id.btn_like to (30f to 30f)),
        stackRows = 34.5f, stackFixedDp = 20f,
    ),
    S4x1(
        R.layout.widget_4x1, "4×1", 360f, 86f,
        titleCap = 0.16f, minTitleChars = 15, titleLines = 1,
        hasText = true, hasKnob = false, hasNowLabel = false, hasEq = false, hasLike = true,
        hasShuffleRepeat = false, hasProgress = true, hasGrille = true,
        buttons = mapOf(R.id.btn_prev to (29f to 29f), R.id.btn_play to (34f to 34f), R.id.btn_next to (29f to 29f), R.id.btn_like to (29f to 29f)),
        artMaxFraction = 0.3f, tabEndDp = 34f, stackRows = 13f, stackFixedDp = 6f,
    ),
    S4x2(
        R.layout.widget_4x2, "4×2", 380f, 196f,
        titleCap = 0.11f, minTitleChars = 14, titleLines = 2,
        hasText = true, hasKnob = true, hasNowLabel = true, hasEq = true, hasLike = true,
        hasShuffleRepeat = true, hasProgress = true, hasGrille = true,
        buttons = mapOf(
            R.id.btn_prev to (36f to 36f), R.id.btn_play to (41f to 41f), R.id.btn_next to (36f to 36f),
            R.id.btn_like to (36f to 36f), R.id.btn_shuffle to (46f to 36f), R.id.btn_repeat to (46f to 36f),
        ),
        artMaxFraction = 0.4f, tabWidthDp = 34f, tabEndDp = 34f, stackRows = 34.5f, stackFixedDp = 20f,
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
