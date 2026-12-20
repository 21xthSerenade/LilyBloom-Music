package com.lilybloom.music.lockscreen

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The ambient lock-screen player's switch, in its own preferences file
 * the way the Dynamic Island keeps its own — nothing here needs a
 * permission, and switching it off only hides the entry points (the
 * widgets' ambient buttons) and stops [AmbientActivity] from opening.
 * Playback, the lock-screen media card and the widgets are untouched
 * either way: there is no gate on any of them. The optional
 * notification access for the icon row is separate, in Settings.
 *
 * On by default: the player only ever appears when the listener asks
 * for it from a widget, so the switch is there to remove the button,
 * not to unlock the feature.
 */
object AmbientPreferences {

    private const val PREFS_NAME = "lilybloom_ambient"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LYRIC_MODE = "lyric_mode"

    private val _enabled = MutableStateFlow(true)

    /** Observed by a settings toggle; read directly by the widget. */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun isEnabled(context: Context): Boolean {
        val value = prefs(context).getBoolean(KEY_ENABLED, true)
        _enabled.value = value
        return value
    }

    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()
        _enabled.value = value
    }

    /**
     * Which words the ambient lyric window shows — original,
     * romanized or translated — kept across openings and tracks, so
     * the globe is set once rather than tapped on every lock.
     */
    fun lyricMode(context: Context): AmbientLyricMode =
        runCatching {
            AmbientLyricMode.valueOf(
                prefs(context).getString(KEY_LYRIC_MODE, null)
                    ?: AmbientLyricMode.ORIGINAL.name,
            )
        }.getOrDefault(AmbientLyricMode.ORIGINAL)

    fun setLyricMode(context: Context, mode: AmbientLyricMode) {
        prefs(context).edit().putString(KEY_LYRIC_MODE, mode.name).apply()
    }

    /** Watched by [AmbientLockWatcher] so toggling ambient re-arms it. */
    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
