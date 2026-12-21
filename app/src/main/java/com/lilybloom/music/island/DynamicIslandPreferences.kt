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
 * The island's surface colour presets. [MONO] is the default AMOLED black
 * pill with white text in light and dark mode alike. [THEME] follows the
 * app's light/dark choice; the rest are fixed tints, each readable on both
 * a light and a dark screen behind it, and [CUSTOM] is the listener's own
 * colour from the picker. The mini pill and the expanded card each carry
 * their own choice of these (see [IslandStateStyle]).
 */
enum class DynamicIslandColor {
    MONO, THEME, LILY, VIOLET, ROSE, AMBER,
    MIDNIGHT, OCEAN, FOREST, SUNSET, GRAPE, CANDY, SAND, SLATE, CRIMSON, TEAL,
    CUSTOM,
}

/** Where on the screen the island rests. */
enum class DynamicIslandPosition { TOP_CENTER, TOP_LEFT, TOP_RIGHT, BOTTOM_CENTER }

/**
 * Which window hosts the island. [AUTO] detects a built-in island style
 * system (see DynamicIslandHost) and prefers the plain system overlay path
 * there, falling back to the accessibility overlay elsewhere; the other
 * two are the listener's manual override.
 */
enum class DynamicIslandHostMode { AUTO, SYSTEM, ACCESSIBILITY }

/** The island's outline shape, chosen per state. */
enum class IslandShape { PILL, CUTOUT, ROUNDED }

/**
 * The expanded card's surface gradient. [AURORA] is how it ships:
 * soft radial colour blobs from the playing artwork's own palette
 * over the chosen surface colour, drifting slowly while the card is
 * open unless Reduce animation holds them still. [NONE] is the solid
 * surface. The named presets are fixed aurora palettes, and [CUSTOM]
 * is the listener's own two colours. The mini pill never takes a
 * gradient; it stays on its solid AMOLED colour preset.
 */
enum class IslandGradientPreset { NONE, AURORA, LILY, VIOLET, SUNSET, OCEAN, ROSE, CUSTOM }

/** Which way the expanded card's gradient falls. */
enum class IslandGradientDirection { DIAGONAL_DOWN, DIAGONAL_UP, HORIZONTAL, VERTICAL }

/**
 * The three colours one gradient preset draws with, as ARGB. [AURORA]
 * is the default and automatic: it uses the playing artwork's own
 * palette, and the brand aurora (teal, purple, pink, as on Home)
 * only until a cover lands. A cover with one or two strong colours
 * still gradates — its shades are derived rather than repeating the
 * single colour flat across the card. The named presets and [CUSTOM]
 * are the listener's explicit choices and never take artwork colours.
 * Only the expanded card ever draws these; the mini pill stays on
 * its solid AMOLED preset.
 */
fun IslandStateStyle.gradientColors(artworkPalette: List<Int>): List<Int> =
    when (gradientPreset) {
        IslandGradientPreset.NONE -> emptyList()
        IslandGradientPreset.AURORA -> when (val palette = artworkPalette.take(3)) {
            emptyList<Int>() ->
                listOf(0xFF39C5BB.toInt(), 0xFF7C4DFF.toInt(), 0xFFFF7AC6.toInt())
            else -> when (palette.size) {
                1 -> listOf(
                    blendArgb(palette[0], 0xFFFFFFFF.toInt()),
                    palette[0] or 0xFF000000.toInt(),
                    blendArgb(palette[0], 0xFF000000.toInt()),
                )
                2 -> listOf(
                    palette[0] or 0xFF000000.toInt(),
                    blendArgb(palette[0], palette[1]),
                    palette[1] or 0xFF000000.toInt(),
                )
                else -> palette.map { it or 0xFF000000.toInt() }
            }
        }
        IslandGradientPreset.LILY ->
            listOf(0xFF39C5BB.toInt(), 0xFF14B8A6.toInt(), 0xFF7FE3C3.toInt())
        IslandGradientPreset.VIOLET ->
            listOf(0xFF7C4DFF.toInt(), 0xFFA78BFA.toInt(), 0xFFEC4899.toInt())
        IslandGradientPreset.SUNSET ->
            listOf(0xFFF97316.toInt(), 0xFFEC4899.toInt(), 0xFFFACC15.toInt())
        IslandGradientPreset.OCEAN ->
            listOf(0xFF0EA5E9.toInt(), 0xFF22D3EE.toInt(), 0xFF2563EB.toInt())
        IslandGradientPreset.ROSE ->
            listOf(0xFFF43F5E.toInt(), 0xFFFB7185.toInt(), 0xFFA855F7.toInt())
        IslandGradientPreset.CUSTOM -> listOf(
            gradientCustomStartArgb or 0xFF000000.toInt(),
            blendArgb(gradientCustomStartArgb, gradientCustomEndArgb),
            gradientCustomEndArgb or 0xFF000000.toInt(),
        )
    }

private fun blendArgb(first: Int, second: Int): Int {
    fun channel(shift: Int): Int =
        (((first shr shift) and 0xFF) + ((second shr shift) and 0xFF)) / 2
    return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

/** How the waveform beside the artwork is drawn, chosen per state. */
enum class IslandWaveformStyle { BARS, DOTS, WAVE, LINE }

/** How the expanded card's progress is drawn. */
enum class IslandProgressStyle { THIN, THICK, DOTS, SEGMENTED }

/** What a tap on the capsule does. */
enum class IslandTapAction { EXPAND_COLLAPSE, PLAY_PAUSE, NEXT, PREVIOUS, OPEN_APP, NONE }

/** What dragging the island vertically does. */
enum class IslandDragAction { EXPAND_COLLAPSE, OPEN_SHADE, NONE }

/** What a horizontal flick on the island does. */
enum class IslandFlickAction { CHANGE_TRACK, EXPAND_COLLAPSE, PLAY_PAUSE, NONE }

/**
 * How long the island lingers after playback pauses or stops before it
 * leaves the screen on its own. A short pause keeps the capsule where it
 * was; a long one clears it away until music plays again, the
 * notification shade is pulled down, or LilyBloom is opened. [NEVER]
 * turns the clock off entirely: while a track is present the island
 * stays, paused or stopped, until the queue is cleared, the toggle is
 * turned off, or LilyBloom comes to the front.
 * One minute is the default: a pause long enough to be a stop
 * clears the capsule off the camera, and play, the shade, or
 * opening LilyBloom brings it straight back.
 */
enum class IslandIdleTimeout(val minutes: Int) {
    ONE_MINUTE(1),
    FIVE_MINUTES(5),
    FIFTEEN_MINUTES(15),
    THIRTY_MINUTES(30),
    NEVER(0),
}

/**
 * The lyric typeface, chosen per state. [IMPORTED] is the listener's own
 * TTF/OTF from the shared imported-fonts store
 * (filesDir/imported_fonts, SharedPreferences "imported_fonts",
 * key "selected_font_path"); when no imported font is selected it falls
 * back to [DEFAULT] and nothing is gated.
 */
enum class IslandLyricFont {
    DEFAULT, SERIF, MONOSPACE, CONDENSED, LIGHT, MEDIUM, BOLD, BLACK,
    CASUAL, CURSIVE, SF_PRO, CORMORANT, IMPORTED,
}

/**
 * Everything the listener can adjust about one island state: the mini pill
 * and the expanded card each have their own complete copy, persisted under
 * their own preference prefix, so styling one never moves the other.
 *
 * Width and height are adjustments in dp on top of the automatic
 * calibration (cutout rect plus status bar height for the pill, the
 * measured card for the expanded state), so zero keeps the precise
 * automatic size and the listener only nudges it. [radiusDp] below zero is
 * the shape's own automatic radius. Offsets are likewise corrections on
 * top of the calibrated resting place.
 */
data class IslandStateStyle(
    val color: DynamicIslandColor = DynamicIslandColor.MONO,
    /** The listener's own colour, ARGB, used when [color] is CUSTOM. */
    val customColorArgb: Int = 0xFF123B2A.toInt(),
    val widthAdjustDp: Float = 0f,
    val heightAdjustDp: Float = 0f,
    val radiusDp: Float = -1f,
    val offsetXDp: Float = 0f,
    val offsetYDp: Float = 0f,
    /** Surface opacity, 0.35 to 1. */
    val opacity: Float = 1f,
    /** Translucent liquid-glass surface with a bright rim. */
    val liquidGlass: Boolean = false,
    /** Aurora gradient over the expanded card; NONE keeps it solid.
     *  Only the expanded style's gradient is ever drawn. */
    val gradientPreset: IslandGradientPreset = IslandGradientPreset.NONE,
    val gradientDirection: IslandGradientDirection =
        IslandGradientDirection.DIAGONAL_DOWN,
    /** Gradient strength, 0 to 1; the default matches the Home aurora. */
    val gradientIntensity: Float = 0.6f,
    /** The listener's own gradient colours, ARGB, for CUSTOM. */
    val gradientCustomStartArgb: Int = 0xFF39C5BB.toInt(),
    val gradientCustomEndArgb: Int = 0xFF7C4DFF.toInt(),
    val shape: IslandShape = IslandShape.PILL,
    val showArtwork: Boolean = true,
    val showWaveform: Boolean = true,
    val waveformStyle: IslandWaveformStyle = IslandWaveformStyle.BARS,
    val showLyric: Boolean = true,
    val lyricFont: IslandLyricFont = IslandLyricFont.DEFAULT,
    val lyricFontSizeSp: Float = 16f,
    val showTitle: Boolean = true,
    val showArtist: Boolean = true,
    val showTransport: Boolean = true,
    val showProgress: Boolean = true,
    val progressStyle: IslandProgressStyle = IslandProgressStyle.THIN,
    /** Expand/collapse spring: length and elasticity for this state. */
    val animationDurationMs: Int = DynamicIslandSettings.DEFAULT_ANIMATION_DURATION_MS,
    val animationElasticity: Float = DynamicIslandSettings.DEFAULT_ANIMATION_ELASTICITY,
) {
    companion object {
        /**
         * The mini pill as it ships: AMOLED black, artwork and waveform
         * only. Lyric and title start off so no text sits over the camera
         * cutout the pill wraps; either can be turned on in Settings, and
         * that explicit choice is then preserved (see
         * [DynamicIslandPreferences]).
         */
        val MINI = IslandStateStyle(
            lyricFontSizeSp = 13f,
            showLyric = false,
            showTitle = false,
        )

        /**
         * The expanded card as it ships: AMOLED black under an
         * animated aurora taken from the playing artwork. The mini
         * pill above stays solid AMOLED with no gradient at all.
         */
        val EXPANDED = IslandStateStyle(
            gradientPreset = IslandGradientPreset.AURORA,
        )
    }
}

/** Everything the listener can adjust about the island, in one snapshot. */
data class DynamicIslandSettings(
    val enabled: Boolean = false,
    val preset: DynamicIslandPreset = DynamicIslandPreset.PILL,
    val hostMode: DynamicIslandHostMode = DynamicIslandHostMode.AUTO,
    /** The mini pill's own complete style. */
    val mini: IslandStateStyle = IslandStateStyle.MINI,
    /** The expanded card's own complete style. */
    val expanded: IslandStateStyle = IslandStateStyle.EXPANDED,
    val tapAction: IslandTapAction = IslandTapAction.EXPAND_COLLAPSE,
    val dragAction: IslandDragAction = IslandDragAction.EXPAND_COLLAPSE,
    val flickAction: IslandFlickAction = IslandFlickAction.CHANGE_TRACK,
    /** Idle auto-hide after a long pause or stop; see [IslandIdleTimeout]. */
    val idleTimeout: IslandIdleTimeout = IslandIdleTimeout.ONE_MINUTE,
    /** Multiplier on the automatic size, 0.85 to 1.30. */
    val sizeScale: Float = 1.0f,
    val position: DynamicIslandPosition = DynamicIslandPosition.TOP_CENTER,
    /**
     * Distance in dp from the chosen edge. The default rests the pill on the
     * status bar's own line, centred between the clock and the status icons;
     * the slider and a drag exist so a punch-hole camera can be cleared.
     */
    val edgeOffsetDp: Int = DEFAULT_OFFSET_DP,
    /**
     * Manual calibration correction only, in dp with a tenth-of-a-dp step.
     * The capsule's resting place and size are calibrated automatically from
     * the display cutout and the status bar height (see the engine); these
     * two offsets merely nudge that automatic result when a phone reports
     * its cutout imprecisely. Zero is the automatic calibration untouched.
     */
    val calibrationOffsetXDp: Float = 0f,
    val calibrationOffsetYDp: Float = 0f,
    /** No spring at all: the island changes form at once. */
    val reduceAnimation: Boolean = false,
    // Legacy single-style fields, kept persisted so an older build still
    // reads its settings. The engine reads the per-state styles above;
    // these mirror the expanded style on every save.
    val color: DynamicIslandColor = DynamicIslandColor.MONO,
    val showLyrics: Boolean = true,
    val capsuleWidthDp: Float = DEFAULT_CAPSULE_WIDTH_DP,
    val capsuleHeightDp: Float = DEFAULT_CAPSULE_HEIGHT_DP,
    val cutoutShape: Boolean = false,
    val animationDurationMs: Int = DEFAULT_ANIMATION_DURATION_MS,
    val animationElasticity: Float = DEFAULT_ANIMATION_ELASTICITY,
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
 * Nothing here gates anything: with the island off, or its host permission
 * not granted, every other part of the app behaves exactly as before.
 */
object DynamicIslandPreferences {

    private const val PREFS_NAME = "lilybloom_dynamic_island"

    private val _settings = MutableStateFlow(DynamicIslandSettings())
    val settings: StateFlow<DynamicIslandSettings> = _settings.asStateFlow()

    @Volatile
    private var loaded = false

    /**
     * Whether the listener has explicitly chosen the mini pill's lyric /
     * title visibility. Builds before the mini text default changed saved
     * every field on any settings change, so a saved value alone cannot
     * prove an explicit choice; from here on [update] records the marker
     * the moment either toggle actually moves, so a future default change
     * can tell a choice from a default. Existing saved values are kept
     * exactly as they are either way.
     */
    @Volatile
    private var miniTextExplicit = false

    /**
     * Whether the listener has explicitly chosen the idle timeout
     * and the expanded gradient since their defaults changed (one
     * minute, artwork aurora). Builds before the markers saved every
     * field on any settings change, so a saved five minutes or a
     * saved solid card cannot prove a choice; the one-time migration
     * in [load] moves those saved defaults to the new ones, and
     * [update] records the marker the moment either choice actually
     * moves, so it is preserved from then on.
     */
    @Volatile
    private var idleExplicit = false

    @Volatile
    private var gradientExplicit = false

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
            if (prefs.getInt(KEY_CALIBRATION_REV, 0) < CALIBRATION_REV) {
                // The automatic seat now derives the lens centre from the
                // cutout rect itself, including punch-hole rects that run
                // to the top edge. A manual offset saved to correct the
                // old flush-with-the-top seat would apply that correction
                // twice, so calibration starts again from automatic.
                calibrationReset = true
                prefs.edit()
                    .putInt(KEY_CALIBRATION_REV, CALIBRATION_REV)
                    .putFloat(KEY_CAL_OFFSET_X, 0f)
                    .putFloat(KEY_CAL_OFFSET_Y, 0f)
                    .apply()
            }
            if (prefs.getInt(KEY_DESIGN_REV, 0) < DESIGN_REV) {
                // Calibration became automatic (cutout rect plus status bar
                // height), with the manual offsets demoted to a small
                // correction. An offset saved under the old scheme was the
                // whole alignment, so keeping it would apply the alignment
                // twice; it starts again from the automatic result.
                calibrationReset = true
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
            // Mini lyric/title now ship off. A saved mini style is the
            // listener's existing look and is preserved untouched below;
            // only a pill with nothing saved takes the new default. The
            // legacy single-style lyric flag counts as saved only when it
            // is actually present, so a fresh install does not inherit
            // the old lyric-on default through it. The expanded card
            // keeps its lyric-on default.
            miniTextExplicit = prefs.getBoolean(KEY_MINI_TEXT_EXPLICIT, false)
            if (!prefs.contains(KEY_MINI_TEXT_REV)) {
                // First load since the default changed: a pill that
                // already has a saved style keeps it, and is marked as
                // chosen so no later migration second-guesses it. A pill
                // with nothing saved is a new user on the new default.
                miniTextExplicit = miniTextExplicit ||
                    prefs.contains(PREFIX_MINI + "show_lyric") ||
                    prefs.contains(PREFIX_MINI + "show_title")
                prefs.edit()
                    .putInt(KEY_MINI_TEXT_REV, MINI_TEXT_REV)
                    .putBoolean(KEY_MINI_TEXT_EXPLICIT, miniTextExplicit)
                    .apply()
            }
            val legacyShowLyrics = prefs.getBoolean(KEY_LYRICS, true)
            val legacyMiniShowLyrics = if (prefs.contains(KEY_LYRICS)) {
                legacyShowLyrics
            } else {
                false
            }
            val legacyDuration = prefs.getInt(
                KEY_ANIMATION_DURATION,
                DynamicIslandSettings.DEFAULT_ANIMATION_DURATION_MS,
            ).coerceIn(MIN_ANIMATION_DURATION_MS, MAX_ANIMATION_DURATION_MS)
            val legacyElasticity = prefs.getFloat(
                KEY_ANIMATION_ELASTICITY,
                DynamicIslandSettings.DEFAULT_ANIMATION_ELASTICITY,
            ).coerceIn(0f, 1f)
            val legacyShape = if (prefs.getBoolean(KEY_CUTOUT_SHAPE, false)) {
                IslandShape.CUTOUT
            } else {
                IslandShape.PILL
            }
            // Per-state styles: a state with no saved style of its own
            // inherits the old single style, so an upgrade keeps the look
            // the listener already chose on both states.
            val mini = loadStyle(
                prefs, PREFIX_MINI,
                IslandStateStyle.MINI.copy(
                    color = color,
                    shape = legacyShape,
                    showLyric = legacyMiniShowLyrics,
                    animationDurationMs = legacyDuration,
                    animationElasticity = legacyElasticity,
                ),
            )
            val expanded = loadStyle(
                prefs, PREFIX_EXPANDED,
                IslandStateStyle.EXPANDED.copy(
                    color = color,
                    shape = legacyShape,
                    showLyric = legacyShowLyrics,
                    animationDurationMs = legacyDuration,
                    animationElasticity = legacyElasticity,
                ),
            )
            // One-time default migration: idle hide ships at one
            // minute and the expanded card ships with the artwork
            // aurora. A saved value that is not the old default is a
            // real choice and is kept; the old default itself, saved
            // by builds that persisted every field, takes the new
            // default once.
            idleExplicit = prefs.getBoolean(KEY_IDLE_EXPLICIT, false)
            gradientExplicit = prefs.getBoolean(KEY_GRADIENT_EXPLICIT, false)
            var idleTimeout = enumPref(
                prefs, KEY_IDLE_TIMEOUT, IslandIdleTimeout.ONE_MINUTE,
            )
            var expandedStyle = expanded
            if (prefs.getInt(KEY_DEFAULTS_REV, 0) < DEFAULTS_REV) {
                if (idleTimeout == IslandIdleTimeout.FIVE_MINUTES) {
                    idleTimeout = IslandIdleTimeout.ONE_MINUTE
                } else if (prefs.contains(KEY_IDLE_TIMEOUT)) {
                    idleExplicit = true
                }
                // The gradient source ships as Automatic (artwork).
                // Until the source popup named that option, the only
                // picker was a row of unlabelled swatches, so a saved
                // preset, custom or solid card from those builds cannot
                // prove the listener ever found, let alone chose,
                // anything but the artwork colours. Unless a choice was
                // recorded after the explicit marker existed, the card
                // takes the automatic source once, at a visible
                // intensity; presets and custom colours stay one tap
                // away in the popup and are preserved from then on.
                if (!gradientExplicit &&
                    expandedStyle.gradientPreset != IslandGradientPreset.AURORA
                ) {
                    expandedStyle = expandedStyle.copy(
                        gradientPreset = IslandGradientPreset.AURORA,
                        gradientIntensity = expandedStyle.gradientIntensity
                            .takeIf { it >= 0.15f } ?: 0.6f,
                    )
                }
                prefs.edit()
                    .putInt(KEY_DEFAULTS_REV, DEFAULTS_REV)
                    .putBoolean(KEY_IDLE_EXPLICIT, idleExplicit)
                    .putBoolean(KEY_GRADIENT_EXPLICIT, gradientExplicit)
                    .putString(KEY_IDLE_TIMEOUT, idleTimeout.name)
                    .putString(
                        PREFIX_EXPANDED + "gradient_preset",
                        expandedStyle.gradientPreset.name,
                    )
                    .putFloat(
                        PREFIX_EXPANDED + "gradient_intensity",
                        expandedStyle.gradientIntensity,
                    )
                    .apply()
            }
            _settings.value = DynamicIslandSettings(
                enabled = prefs.getBoolean(KEY_ENABLED, false),
                preset = enumPref(prefs, KEY_PRESET, DynamicIslandPreset.PILL),
                hostMode = enumPref(prefs, KEY_HOST_MODE, DynamicIslandHostMode.AUTO),
                mini = mini,
                expanded = expandedStyle,
                tapAction = enumPref(prefs, KEY_TAP_ACTION, IslandTapAction.EXPAND_COLLAPSE),
                dragAction = enumPref(prefs, KEY_DRAG_ACTION, IslandDragAction.EXPAND_COLLAPSE),
                flickAction = enumPref(prefs, KEY_FLICK_ACTION, IslandFlickAction.CHANGE_TRACK),
                idleTimeout = idleTimeout,
                sizeScale = prefs.getFloat(KEY_SIZE, 1.0f).coerceIn(MIN_SIZE, MAX_SIZE),
                position = enumPref(prefs, KEY_POSITION, DynamicIslandPosition.TOP_CENTER),
                edgeOffsetDp = edgeOffsetDp,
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
                reduceAnimation = prefs.getBoolean(KEY_REDUCE_ANIMATION, false),
                color = expandedStyle.color,
                showLyrics = expandedStyle.showLyric,
                capsuleWidthDp = prefs.getFloat(
                    KEY_CAPSULE_WIDTH,
                    DynamicIslandSettings.DEFAULT_CAPSULE_WIDTH_DP,
                ).coerceIn(MIN_CAPSULE_WIDTH, MAX_CAPSULE_WIDTH),
                capsuleHeightDp = prefs.getFloat(
                    KEY_CAPSULE_HEIGHT,
                    DynamicIslandSettings.DEFAULT_CAPSULE_HEIGHT_DP,
                ).coerceIn(MIN_CAPSULE_HEIGHT, MAX_CAPSULE_HEIGHT),
                cutoutShape = mini.shape == IslandShape.CUTOUT,
                animationDurationMs = expandedStyle.animationDurationMs,
                animationElasticity = expandedStyle.animationElasticity,
            )
            loaded = true
        }
    }

    /** Applies [transform], publishes the result and persists it. */
    fun update(context: Context, transform: (DynamicIslandSettings) -> DynamicIslandSettings) {
        load(context)
        val previous = _settings.value
        val next = transform(previous).let {
            it.copy(
                sizeScale = it.sizeScale.coerceIn(MIN_SIZE, MAX_SIZE),
                edgeOffsetDp = it.edgeOffsetDp.coerceIn(0, MAX_OFFSET_DP),
                calibrationOffsetXDp = it.calibrationOffsetXDp
                    .coerceIn(MIN_CAL_OFFSET_X, MAX_CAL_OFFSET_X),
                calibrationOffsetYDp = it.calibrationOffsetYDp
                    .coerceIn(MIN_CAL_OFFSET_Y, MAX_CAL_OFFSET_Y),
                mini = it.mini.clamped(),
                expanded = it.expanded.clamped(),
                // Legacy mirrors follow the per-state styles.
                color = it.expanded.color,
                showLyrics = it.expanded.showLyric,
                cutoutShape = it.mini.shape == IslandShape.CUTOUT,
                animationDurationMs = it.expanded.animationDurationMs,
                animationElasticity = it.expanded.animationElasticity,
            )
        }
        _settings.value = next
        // The mini lyric/title toggles actually moving is an explicit
        // choice; record it so the saved value is never mistaken for a
        // default a later build may change.
        if (next.mini.showLyric != previous.mini.showLyric ||
            next.mini.showTitle != previous.mini.showTitle
        ) {
            miniTextExplicit = true
        }
        if (next.idleTimeout != previous.idleTimeout) idleExplicit = true
        if (next.expanded.gradientPreset != previous.expanded.gradientPreset) {
            gradientExplicit = true
        }
        val editor = prefs(context).edit()
            .putInt(KEY_MINI_TEXT_REV, MINI_TEXT_REV)
            .putBoolean(KEY_MINI_TEXT_EXPLICIT, miniTextExplicit)
            .putInt(KEY_DEFAULTS_REV, DEFAULTS_REV)
            .putBoolean(KEY_IDLE_EXPLICIT, idleExplicit)
            .putBoolean(KEY_GRADIENT_EXPLICIT, gradientExplicit)
            .putBoolean(KEY_ENABLED, next.enabled)
            .putString(KEY_PRESET, next.preset.name)
            .putString(KEY_HOST_MODE, next.hostMode.name)
            .putString(KEY_TAP_ACTION, next.tapAction.name)
            .putString(KEY_DRAG_ACTION, next.dragAction.name)
            .putString(KEY_FLICK_ACTION, next.flickAction.name)
            .putString(KEY_IDLE_TIMEOUT, next.idleTimeout.name)
            .putFloat(KEY_SIZE, next.sizeScale)
            .putString(KEY_POSITION, next.position.name)
            .putInt(KEY_OFFSET, next.edgeOffsetDp)
            .putFloat(KEY_CAL_OFFSET_X, next.calibrationOffsetXDp)
            .putFloat(KEY_CAL_OFFSET_Y, next.calibrationOffsetYDp)
            .putBoolean(KEY_REDUCE_ANIMATION, next.reduceAnimation)
            .putString(KEY_COLOR, next.color.name)
            .putBoolean(KEY_LYRICS, next.showLyrics)
            .putFloat(KEY_CAPSULE_WIDTH, next.capsuleWidthDp)
            .putFloat(KEY_CAPSULE_HEIGHT, next.capsuleHeightDp)
            .putBoolean(KEY_CUTOUT_SHAPE, next.cutoutShape)
            .putInt(KEY_ANIMATION_DURATION, next.animationDurationMs)
            .putFloat(KEY_ANIMATION_ELASTICITY, next.animationElasticity)
        saveStyle(editor, PREFIX_MINI, next.mini)
        saveStyle(editor, PREFIX_EXPANDED, next.expanded)
        editor.apply()
    }

    private fun IslandStateStyle.clamped(): IslandStateStyle = copy(
        widthAdjustDp = widthAdjustDp.coerceIn(MIN_WIDTH_ADJUST, MAX_WIDTH_ADJUST),
        heightAdjustDp = heightAdjustDp.coerceIn(MIN_HEIGHT_ADJUST, MAX_HEIGHT_ADJUST),
        radiusDp = radiusDp.coerceIn(-1f, MAX_RADIUS),
        offsetXDp = offsetXDp.coerceIn(MIN_CAL_OFFSET_X, MAX_CAL_OFFSET_X),
        offsetYDp = offsetYDp.coerceIn(MIN_CAL_OFFSET_Y, MAX_CAL_OFFSET_Y),
        opacity = opacity.coerceIn(MIN_OPACITY, 1f),
        gradientIntensity = gradientIntensity.coerceIn(0f, 1f),
        lyricFontSizeSp = lyricFontSizeSp.coerceIn(MIN_LYRIC_FONT_SP, MAX_LYRIC_FONT_SP),
        animationDurationMs = animationDurationMs
            .coerceIn(MIN_ANIMATION_DURATION_MS, MAX_ANIMATION_DURATION_MS),
        animationElasticity = animationElasticity.coerceIn(0f, 1f),
    )

    private fun loadStyle(
        prefs: SharedPreferences,
        prefix: String,
        fallback: IslandStateStyle,
    ): IslandStateStyle {
        if (!prefs.contains(prefix + "color")) return fallback.clamped()
        return IslandStateStyle(
            color = enumPref(prefs, prefix + "color", fallback.color),
            customColorArgb = prefs.getInt(prefix + "custom_color", fallback.customColorArgb),
            widthAdjustDp = prefs.getFloat(prefix + "width_adjust", fallback.widthAdjustDp),
            heightAdjustDp = prefs.getFloat(prefix + "height_adjust", fallback.heightAdjustDp),
            radiusDp = prefs.getFloat(prefix + "radius", fallback.radiusDp),
            offsetXDp = prefs.getFloat(prefix + "offset_x", fallback.offsetXDp),
            offsetYDp = prefs.getFloat(prefix + "offset_y", fallback.offsetYDp),
            opacity = prefs.getFloat(prefix + "opacity", fallback.opacity),
            liquidGlass = prefs.getBoolean(prefix + "liquid_glass", fallback.liquidGlass),
            gradientPreset = enumPref(
                prefs, prefix + "gradient_preset", fallback.gradientPreset,
            ),
            gradientDirection = enumPref(
                prefs, prefix + "gradient_direction", fallback.gradientDirection,
            ),
            gradientIntensity = prefs.getFloat(
                prefix + "gradient_intensity", fallback.gradientIntensity,
            ),
            gradientCustomStartArgb = prefs.getInt(
                prefix + "gradient_custom_start", fallback.gradientCustomStartArgb,
            ),
            gradientCustomEndArgb = prefs.getInt(
                prefix + "gradient_custom_end", fallback.gradientCustomEndArgb,
            ),
            shape = enumPref(prefs, prefix + "shape", fallback.shape),
            showArtwork = prefs.getBoolean(prefix + "show_artwork", fallback.showArtwork),
            showWaveform = prefs.getBoolean(prefix + "show_waveform", fallback.showWaveform),
            waveformStyle = enumPref(prefs, prefix + "waveform_style", fallback.waveformStyle),
            showLyric = prefs.getBoolean(prefix + "show_lyric", fallback.showLyric),
            lyricFont = enumPref(prefs, prefix + "lyric_font", fallback.lyricFont),
            lyricFontSizeSp = prefs.getFloat(prefix + "lyric_font_size", fallback.lyricFontSizeSp),
            showTitle = prefs.getBoolean(prefix + "show_title", fallback.showTitle),
            showArtist = prefs.getBoolean(prefix + "show_artist", fallback.showArtist),
            showTransport = prefs.getBoolean(prefix + "show_transport", fallback.showTransport),
            showProgress = prefs.getBoolean(prefix + "show_progress", fallback.showProgress),
            progressStyle = enumPref(prefs, prefix + "progress_style", fallback.progressStyle),
            animationDurationMs = prefs.getInt(
                prefix + "animation_duration", fallback.animationDurationMs,
            ),
            animationElasticity = prefs.getFloat(
                prefix + "animation_elasticity", fallback.animationElasticity,
            ),
        ).clamped()
    }

    private fun saveStyle(
        editor: SharedPreferences.Editor,
        prefix: String,
        style: IslandStateStyle,
    ) {
        editor
            .putString(prefix + "color", style.color.name)
            .putInt(prefix + "custom_color", style.customColorArgb)
            .putFloat(prefix + "width_adjust", style.widthAdjustDp)
            .putFloat(prefix + "height_adjust", style.heightAdjustDp)
            .putFloat(prefix + "radius", style.radiusDp)
            .putFloat(prefix + "offset_x", style.offsetXDp)
            .putFloat(prefix + "offset_y", style.offsetYDp)
            .putFloat(prefix + "opacity", style.opacity)
            .putBoolean(prefix + "liquid_glass", style.liquidGlass)
            .putString(prefix + "gradient_preset", style.gradientPreset.name)
            .putString(prefix + "gradient_direction", style.gradientDirection.name)
            .putFloat(prefix + "gradient_intensity", style.gradientIntensity)
            .putInt(prefix + "gradient_custom_start", style.gradientCustomStartArgb)
            .putInt(prefix + "gradient_custom_end", style.gradientCustomEndArgb)
            .putString(prefix + "shape", style.shape.name)
            .putBoolean(prefix + "show_artwork", style.showArtwork)
            .putBoolean(prefix + "show_waveform", style.showWaveform)
            .putString(prefix + "waveform_style", style.waveformStyle.name)
            .putBoolean(prefix + "show_lyric", style.showLyric)
            .putString(prefix + "lyric_font", style.lyricFont.name)
            .putFloat(prefix + "lyric_font_size", style.lyricFontSizeSp)
            .putBoolean(prefix + "show_title", style.showTitle)
            .putBoolean(prefix + "show_artist", style.showArtist)
            .putBoolean(prefix + "show_transport", style.showTransport)
            .putBoolean(prefix + "show_progress", style.showProgress)
            .putString(prefix + "progress_style", style.progressStyle.name)
            .putInt(prefix + "animation_duration", style.animationDurationMs)
            .putFloat(prefix + "animation_elasticity", style.animationElasticity)
    }

    private inline fun <reified T : Enum<T>> enumPref(
        prefs: SharedPreferences,
        key: String,
        fallback: T,
    ): T = prefs.getString(key, null)
        ?.let { name -> runCatching { enumValueOf<T>(name) }.getOrNull() }
        ?: fallback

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
    const val MIN_WIDTH_ADJUST = -48f
    const val MAX_WIDTH_ADJUST = 96f
    const val MIN_HEIGHT_ADJUST = -12f
    const val MAX_HEIGHT_ADJUST = 64f
    const val MAX_RADIUS = 48f
    const val MIN_OPACITY = 0.35f
    const val MIN_LYRIC_FONT_SP = 10f
    const val MAX_LYRIC_FONT_SP = 28f

    private const val DESIGN_REV = 4

    /** Precise cutout-centre calibration revision. */
    private const val CALIBRATION_REV = 1

    /** Mini lyric/title default revision; separate from [DESIGN_REV] so
     *  the default change never re-runs the calibration reset. */
    private const val MINI_TEXT_REV = 1

    /** Idle one-minute and automatic artwork gradient revision. */
    private const val DEFAULTS_REV = 2
    private const val LEGACY_DEFAULT_OFFSET_DP = 36
    private const val PREVIOUS_DEFAULT_OFFSET_DP = 2

    private const val PREFIX_MINI = "mini_"
    private const val PREFIX_EXPANDED = "expanded_"

    private const val KEY_DESIGN_REV = "design_rev"
    private const val KEY_CALIBRATION_REV = "calibration_rev"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PRESET = "preset"
    private const val KEY_HOST_MODE = "host_mode"
    private const val KEY_TAP_ACTION = "tap_action"
    private const val KEY_DRAG_ACTION = "drag_action"
    private const val KEY_FLICK_ACTION = "flick_action"
    private const val KEY_IDLE_TIMEOUT = "idle_timeout"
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
    private const val KEY_MINI_TEXT_REV = "mini_text_rev"
    private const val KEY_MINI_TEXT_EXPLICIT = "mini_text_explicit"
    private const val KEY_DEFAULTS_REV = "defaults_rev"
    private const val KEY_IDLE_EXPLICIT = "idle_explicit"
    private const val KEY_GRADIENT_EXPLICIT = "gradient_explicit"
}
