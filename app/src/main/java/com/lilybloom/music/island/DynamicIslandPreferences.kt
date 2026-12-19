package com.lilybloom.music.island

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How the island presents itself while a track plays.
 *
 * [PILL] is LilyBloom's own capsule: cover, title and a small equaliser
 * mark, expanding into the full card on tap. [LYRICS] trades the title for
 * the line being sung, so the words are readable without expanding.
 * [COMPACT] is the smallest form: cover and transport only.
 */
enum class DynamicIslandPreset { PILL, LYRICS, COMPACT }

/**
 * The island's surface colour. [MONO] is the default: a pure AMOLED black
 * pill with white text in light and dark mode alike, the way the island was
 * designed. [THEME] follows the app's light/dark choice; the rest are fixed
 * tints the listener picks, each readable on both a light and a dark screen
 * behind it.
 */
enum class DynamicIslandColor { THEME, LILY, VIOLET, ROSE, AMBER, MONO }

/** Where on the screen the island rests. */
enum class DynamicIslandPosition { TOP_CENTER, TOP_LEFT, TOP_RIGHT, BOTTOM_CENTER }

/** Everything the listener can adjust about the island, in one snapshot. */
data class DynamicIslandSettings(
    val enabled: Boolean = false,
    val preset: DynamicIslandPreset = DynamicIslandPreset.PILL,
    val color: DynamicIslandColor = DynamicIslandColor.MONO,
    /** Multiplier on the preset's base size, 0.85 to 1.30. */
    val sizeScale: Float = 1.0f,
    val position: DynamicIslandPosition = DynamicIslandPosition.TOP_CENTER,
    /**
     * Distance in dp from the chosen edge. The default rests the pill on the
     * status bar's own line, centred between the clock and the status icons;
     * the slider and a drag exist so a punch-hole camera can be cleared.
     */
    val edgeOffsetDp: Int = DEFAULT_OFFSET_DP,
    val showLyrics: Boolean = true,
) {
    companion object {
        const val DEFAULT_OFFSET_DP = 0
    }
}

/**
 * The island's own preferences, kept apart from
 * [AppSettings][com.lilybloom.music.data.settings.AppSettings] so this feature
 * carries its state with it and no shared settings file has to grow for it.
 *
 * Nothing here gates anything: with the island off, or its overlay permission
 * refused, every other part of the app behaves exactly as before.
 */
object DynamicIslandPreferences {

    private const val PREFS_NAME = "lilybloom_dynamic_island"

    private val _settings = MutableStateFlow(DynamicIslandSettings())
    val settings: StateFlow<DynamicIslandSettings> = _settings.asStateFlow()

    @Volatile
    private var loaded = false

    /** Reads the saved values once per process; later calls are no-ops. */
    fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = prefs(context)
            var color = prefs.getString(KEY_COLOR, null)
                ?.let { runCatching { DynamicIslandColor.valueOf(it) }.getOrNull() }
                ?: DynamicIslandColor.MONO
            var edgeOffsetDp = prefs.getInt(KEY_OFFSET, DynamicIslandSettings.DEFAULT_OFFSET_DP)
                .coerceIn(0, MAX_OFFSET_DP)
            if (prefs.getInt(KEY_DESIGN_REV, 0) < DESIGN_REV) {
                // The island's design was locked after its first build: a
                // black pill resting on the status bar's own line. A saved
                // value that is still an old default (theme colour, 36dp or
                // 2dp below the edge) was never a choice, so it moves to the
                // new default, flush with the bar; anything the listener
                // actually picked stays picked.
                if (!prefs.contains(KEY_DESIGN_REV) && color == DynamicIslandColor.THEME) {
                    color = DynamicIslandColor.MONO
                }
                if (edgeOffsetDp == LEGACY_DEFAULT_OFFSET_DP ||
                    edgeOffsetDp == PREVIOUS_DEFAULT_OFFSET_DP
                ) {
                    edgeOffsetDp = DynamicIslandSettings.DEFAULT_OFFSET_DP
                }
                prefs.edit()
                    .putInt(KEY_DESIGN_REV, DESIGN_REV)
                    .putString(KEY_COLOR, color.name)
                    .putInt(KEY_OFFSET, edgeOffsetDp)
                    .apply()
            }
            _settings.value = DynamicIslandSettings(
                enabled = prefs.getBoolean(KEY_ENABLED, false),
                preset = prefs.getString(KEY_PRESET, null)
                    ?.let { runCatching { DynamicIslandPreset.valueOf(it) }.getOrNull() }
                    ?: DynamicIslandPreset.PILL,
                color = color,
                sizeScale = prefs.getFloat(KEY_SIZE, 1.0f).coerceIn(MIN_SIZE, MAX_SIZE),
                position = prefs.getString(KEY_POSITION, null)
                    ?.let { runCatching { DynamicIslandPosition.valueOf(it) }.getOrNull() }
                    ?: DynamicIslandPosition.TOP_CENTER,
                edgeOffsetDp = edgeOffsetDp,
                showLyrics = prefs.getBoolean(KEY_LYRICS, true),
            )
            loaded = true
        }
    }

    /** Applies [transform], publishes the result and persists it. */
    fun update(context: Context, transform: (DynamicIslandSettings) -> DynamicIslandSettings) {
        load(context)
        val next = transform(_settings.value).let {
            it.copy(
                sizeScale = it.sizeScale.coerceIn(MIN_SIZE, MAX_SIZE),
                edgeOffsetDp = it.edgeOffsetDp.coerceIn(0, MAX_OFFSET_DP),
            )
        }
        _settings.value = next
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, next.enabled)
            .putString(KEY_PRESET, next.preset.name)
            .putString(KEY_COLOR, next.color.name)
            .putFloat(KEY_SIZE, next.sizeScale)
            .putString(KEY_POSITION, next.position.name)
            .putInt(KEY_OFFSET, next.edgeOffsetDp)
            .putBoolean(KEY_LYRICS, next.showLyrics)
            .apply()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    const val MIN_SIZE = 0.85f
    const val MAX_SIZE = 1.30f
    const val MAX_OFFSET_DP = 160

    private const val DESIGN_REV = 3
    private const val LEGACY_DEFAULT_OFFSET_DP = 36
    private const val PREVIOUS_DEFAULT_OFFSET_DP = 2

    private const val KEY_DESIGN_REV = "design_rev"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PRESET = "preset"
    private const val KEY_COLOR = "color"
    private const val KEY_SIZE = "size_scale"
    private const val KEY_POSITION = "position"
    private const val KEY_OFFSET = "edge_offset_dp"
    private const val KEY_LYRICS = "show_lyrics"
}
