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
    /**
     * Manual correction only, in dp with a tenth-of-a-dp step. The capsule's
     * resting place and size are calibrated automatically from the display
     * cutout and the status bar height (see the engine); these two offsets
     * merely nudge that automatic result when a phone reports its cutout
     * imprecisely. Zero is the automatic calibration untouched.
     */
    val calibrationOffsetXDp: Float = 0f,
    val calibrationOffsetYDp: Float = 0f,
    // Legacy manual capsule size. Kept persisted so an older build still
    // reads its settings, but the engine no longer uses either value: the
    // size comes from the cutout and status bar, and Settings offers only
    // the offset correction above.
    val capsuleWidthDp: Float = DEFAULT_CAPSULE_WIDTH_DP,
    val capsuleHeightDp: Float = DEFAULT_CAPSULE_HEIGHT_DP,
    /** Teardrop cutout shape instead of a plain capsule. */
    val cutoutShape: Boolean = false,
    /** Expand and collapse animation: length and spring elasticity. */
    val animationDurationMs: Int = DEFAULT_ANIMATION_DURATION_MS,
    val animationElasticity: Float = DEFAULT_ANIMATION_ELASTICITY,
    /** No spring at all: the island changes form at once. */
    val reduceAnimation: Boolean = false,
) {
    companion object {
        const val DEFAULT_OFFSET_DP = 0
        const val DEFAULT_CAPSULE_WIDTH_DP = 190f
        const val DEFAULT_CAPSULE_HEIGHT_DP = 34f
        const val DEFAULT_ANIMATION_DURATION_MS = 420
        const val DEFAULT_ANIMATION_ELASTICITY = 0.55f
    }
}

/**
 * The island's own preferences, kept apart from
 * [AppSettings][com.lilybloom.music.data.settings.AppSettings] so this feature
 * carries its state with it and no shared settings file has to grow for it.
 *
 * Nothing here gates anything: with the island off, or its accessibility
 * service not enabled, every other part of the app behaves exactly as before.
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
            var calibrationReset = false
            if (prefs.getInt(KEY_DESIGN_REV, 0) < DESIGN_REV) {
                // Calibration became automatic (cutout rect plus status bar
                // height), with the manual offsets demoted to a small
                // correction. An offset saved under the old scheme was the
                // whole alignment, so keeping it would apply the alignment
                // twice; it starts again from the automatic result.
                calibrationReset = true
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
                    .putFloat(KEY_CAL_OFFSET_X, 0f)
                    .putFloat(KEY_CAL_OFFSET_Y, 0f)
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
                calibrationOffsetXDp = if (calibrationReset) {
                    0f
                } else {
                    prefs.getFloat(KEY_CAL_OFFSET_X, 0f)
                }.coerceIn(MIN_CAL_OFFSET_X, MAX_CAL_OFFSET_X),
                calibrationOffsetYDp = if (calibrationReset) {
                    0f
                } else {
                    prefs.getFloat(KEY_CAL_OFFSET_Y, 0f)
                }.coerceIn(MIN_CAL_OFFSET_Y, MAX_CAL_OFFSET_Y),
                capsuleWidthDp = prefs.getFloat(
                    KEY_CAPSULE_WIDTH,
                    DynamicIslandSettings.DEFAULT_CAPSULE_WIDTH_DP,
                ).coerceIn(MIN_CAPSULE_WIDTH, MAX_CAPSULE_WIDTH),
                capsuleHeightDp = prefs.getFloat(
                    KEY_CAPSULE_HEIGHT,
                    DynamicIslandSettings.DEFAULT_CAPSULE_HEIGHT_DP,
                ).coerceIn(MIN_CAPSULE_HEIGHT, MAX_CAPSULE_HEIGHT),
                cutoutShape = prefs.getBoolean(KEY_CUTOUT_SHAPE, false),
                animationDurationMs = prefs.getInt(
                    KEY_ANIMATION_DURATION,
                    DynamicIslandSettings.DEFAULT_ANIMATION_DURATION_MS,
                ).coerceIn(MIN_ANIMATION_DURATION_MS, MAX_ANIMATION_DURATION_MS),
                animationElasticity = prefs.getFloat(
                    KEY_ANIMATION_ELASTICITY,
                    DynamicIslandSettings.DEFAULT_ANIMATION_ELASTICITY,
                ).coerceIn(0f, 1f),
                reduceAnimation = prefs.getBoolean(KEY_REDUCE_ANIMATION, false),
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
                calibrationOffsetXDp = it.calibrationOffsetXDp
                    .coerceIn(MIN_CAL_OFFSET_X, MAX_CAL_OFFSET_X),
                calibrationOffsetYDp = it.calibrationOffsetYDp
                    .coerceIn(MIN_CAL_OFFSET_Y, MAX_CAL_OFFSET_Y),
                capsuleWidthDp = it.capsuleWidthDp
                    .coerceIn(MIN_CAPSULE_WIDTH, MAX_CAPSULE_WIDTH),
                capsuleHeightDp = it.capsuleHeightDp
                    .coerceIn(MIN_CAPSULE_HEIGHT, MAX_CAPSULE_HEIGHT),
                animationDurationMs = it.animationDurationMs
                    .coerceIn(MIN_ANIMATION_DURATION_MS, MAX_ANIMATION_DURATION_MS),
                animationElasticity = it.animationElasticity.coerceIn(0f, 1f),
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
            .putFloat(KEY_CAL_OFFSET_X, next.calibrationOffsetXDp)
            .putFloat(KEY_CAL_OFFSET_Y, next.calibrationOffsetYDp)
            .putFloat(KEY_CAPSULE_WIDTH, next.capsuleWidthDp)
            .putFloat(KEY_CAPSULE_HEIGHT, next.capsuleHeightDp)
            .putBoolean(KEY_CUTOUT_SHAPE, next.cutoutShape)
            .putInt(KEY_ANIMATION_DURATION, next.animationDurationMs)
            .putFloat(KEY_ANIMATION_ELASTICITY, next.animationElasticity)
            .putBoolean(KEY_REDUCE_ANIMATION, next.reduceAnimation)
            .apply()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    const val MIN_SIZE = 0.85f
    const val MAX_SIZE = 1.30f
    const val MAX_OFFSET_DP = 160
    const val MIN_CAL_OFFSET_X = -32f
    const val MAX_CAL_OFFSET_X = 32f
    const val MIN_CAL_OFFSET_Y = -20f
    const val MAX_CAL_OFFSET_Y = 20f
    const val MIN_CAPSULE_WIDTH = 110f
    const val MAX_CAPSULE_WIDTH = 320f
    const val MIN_CAPSULE_HEIGHT = 24f
    const val MAX_CAPSULE_HEIGHT = 56f
    const val MIN_ANIMATION_DURATION_MS = 150
    const val MAX_ANIMATION_DURATION_MS = 900

    private const val DESIGN_REV = 4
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
    private const val KEY_CAL_OFFSET_X = "calibration_offset_x_dp"
    private const val KEY_CAL_OFFSET_Y = "calibration_offset_y_dp"
    private const val KEY_CAPSULE_WIDTH = "capsule_width_dp"
    private const val KEY_CAPSULE_HEIGHT = "capsule_height_dp"
    private const val KEY_CUTOUT_SHAPE = "cutout_shape"
    private const val KEY_ANIMATION_DURATION = "animation_duration_ms"
    private const val KEY_ANIMATION_ELASTICITY = "animation_elasticity"
    private const val KEY_REDUCE_ANIMATION = "reduce_animation"
}
