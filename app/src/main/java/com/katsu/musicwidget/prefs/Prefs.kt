package com.katsu.musicwidget.prefs

import android.content.Context
import android.content.SharedPreferences

/** User preferences, persisted in SharedPreferences. */
class Prefs(context: Context) {

    enum class ThemeMode { LIGHT, DARK, SYSTEM }

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("music_widget_prefs", Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(sp.getString(KEY_THEME, null) ?: "") }.getOrDefault(ThemeMode.LIGHT)
        set(value) = sp.edit().putString(KEY_THEME, value.name).apply()

    var haptics: Boolean
        get() = sp.getBoolean(KEY_HAPTICS, true)
        set(value) = sp.edit().putBoolean(KEY_HAPTICS, value).apply()

    /** Loop the pixel equalizer while playing (launcher-side frame animation). */
    var animatedEq: Boolean
        get() = sp.getBoolean(KEY_EQ, true)
        set(value) = sp.edit().putBoolean(KEY_EQ, value).apply()

    /** Volume steps per knob tap (1–3). */
    var volumeSteps: Int
        get() = sp.getInt(KEY_STEPS, 1).coerceIn(1, 3)
        set(value) = sp.edit().putInt(KEY_STEPS, value.coerceIn(1, 3)).apply()

    /** Also show the system volume panel when the knob is tapped. */
    var showSystemVolumeUi: Boolean
        get() = sp.getBoolean(KEY_SYS_UI, false)
        set(value) = sp.edit().putBoolean(KEY_SYS_UI, value).apply()

    /** Matte grain texture on the enclosure (Android 12+). */
    var grain: Boolean
        get() = sp.getBoolean(KEY_GRAIN, true)
        set(value) = sp.edit().putBoolean(KEY_GRAIN, value).apply()

    /**
     * Keep app-local favourites for players that expose no like action. Off by default:
     * without it the heart is disabled for such players rather than showing a made-up state.
     */
    var localFavouritesEnabled: Boolean
        get() = sp.getBoolean(KEY_LOCAL_FAVS, false)
        set(value) = sp.edit().putBoolean(KEY_LOCAL_FAVS, value).apply()

    /** Local favourites, for players that expose no "like" action of their own. */
    fun localFavourites(): Set<String> = sp.getStringSet(KEY_FAVS, emptySet()) ?: emptySet()

    fun isLocalFavourite(key: String) = key in localFavourites()

    fun toggleLocalFavourite(key: String): Boolean {
        val set = localFavourites().toMutableSet()
        val now = if (!set.remove(key)) { set.add(key); true } else false
        sp.edit().putStringSet(KEY_FAVS, set).apply()
        return now
    }

    fun registerListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.registerOnSharedPreferenceChangeListener(l)
    fun unregisterListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.unregisterOnSharedPreferenceChangeListener(l)

    companion object {
        private const val KEY_THEME = "theme_mode"
        private const val KEY_HAPTICS = "haptics"
        private const val KEY_EQ = "animated_eq"
        private const val KEY_STEPS = "volume_steps"
        private const val KEY_SYS_UI = "system_volume_ui"
        private const val KEY_GRAIN = "grain"
        private const val KEY_FAVS = "local_favourites"
        private const val KEY_LOCAL_FAVS = "local_favourites_enabled"
    }
}
