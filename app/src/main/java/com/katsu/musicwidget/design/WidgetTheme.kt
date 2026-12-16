package com.katsu.musicwidget.design

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import com.katsu.musicwidget.R
import com.katsu.musicwidget.prefs.Prefs
import com.katsu.musicwidget.render.EnclosureRenderer
import com.katsu.musicwidget.render.KnobRenderer

/**
 * Resolved visual theme for a widget render: which enclosure / button drawables
 * to use and which tints to apply. Light = cream body; dark = charcoal body,
 * same layout. Accent and display are shared.
 */
data class WidgetTheme(
    val dark: Boolean,
    @DrawableRes val enclosure: Int,
    @DrawableRes val screw: Int,
    @DrawableRes val buttonRound: Int,
    @DrawableRes val buttonSquare: Int,
    @DrawableRes val segmentLeft: Int,
    @DrawableRes val segmentRight: Int,
    @ColorInt val icon: Int,
    @ColorInt val label: Int,
    @ColorInt val grille: Int,
    @ColorInt val logo: Int,
    val knob: KnobRenderer.Style,
    val chrome: EnclosureRenderer.Palette,
) {
    companion object {
        const val ACCENT = 0xFFFF6A00.toInt()
        const val PIXEL = 0xFFE6E6E6.toInt()
        const val PIXEL_DIM = 0xFF9A9A9A.toInt()

        val LIGHT = WidgetTheme(
            dark = false,
            enclosure = R.drawable.enclosure_light,
            screw = R.drawable.screw_light,
            buttonRound = R.drawable.btn_round_light,
            buttonSquare = R.drawable.btn_square_light,
            segmentLeft = R.drawable.btn_seg_left_light,
            segmentRight = R.drawable.btn_seg_right_light,
            icon = 0xFF1E1B18.toInt(),
            label = 0xFF2A2622.toInt(),
            grille = 0xFF141210.toInt(),
            logo = 0xFF161616.toInt(),
            knob = KnobRenderer.Style.LIGHT,
            chrome = EnclosureRenderer.Palette.LIGHT,
        )
        val DARK = WidgetTheme(
            dark = true,
            enclosure = R.drawable.enclosure_dark,
            screw = R.drawable.screw_dark,
            buttonRound = R.drawable.btn_round_dark,
            buttonSquare = R.drawable.btn_square_dark,
            segmentLeft = R.drawable.btn_seg_left_dark,
            segmentRight = R.drawable.btn_seg_right_dark,
            icon = 0xFFE6E4E0.toInt(),
            label = 0xFFD8D6D2.toInt(),
            grille = 0xFF0C0C0D.toInt(),
            logo = 0xFFE6E4E0.toInt(),
            knob = KnobRenderer.Style.DARK,
            chrome = EnclosureRenderer.Palette.DARK,
        )

        fun resolve(context: Context, prefs: Prefs = Prefs(context)): WidgetTheme = when (prefs.themeMode) {
            Prefs.ThemeMode.LIGHT -> LIGHT
            Prefs.ThemeMode.DARK -> DARK
            Prefs.ThemeMode.SYSTEM -> {
                val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                if (night == Configuration.UI_MODE_NIGHT_YES) DARK else LIGHT
            }
        }
    }
}
