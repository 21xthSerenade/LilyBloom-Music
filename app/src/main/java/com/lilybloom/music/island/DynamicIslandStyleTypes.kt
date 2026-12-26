package com.lilybloom.music.island


/** How the island presents itself while a track plays. */
enum class DynamicIslandPreset { PILL, LYRICS, COMPACT }

/** The island's surface colour presets. */
enum class DynamicIslandColor {
    MONO, THEME, LILY, VIOLET, ROSE, AMBER,
    MIDNIGHT, OCEAN, FOREST, SUNSET, GRAPE, CANDY, SAND, SLATE, CRIMSON, TEAL,
    CUSTOM,
}

/** Where on the screen the island rests. */
enum class DynamicIslandPosition { TOP_CENTER, TOP_LEFT, TOP_RIGHT, BOTTOM_CENTER }

/** Which window hosts the island. */
enum class DynamicIslandHostMode { AUTO, SYSTEM, ACCESSIBILITY }

/** The island's outline shape, chosen per state. */
enum class IslandShape { PILL, CUTOUT, ROUNDED }

/** The expanded card's surface gradient. */
enum class IslandGradientPreset { NONE, AURORA, LILY, VIOLET, SUNSET, OCEAN, ROSE, CUSTOM }

/** Which way the expanded card's gradient falls. */
enum class IslandGradientDirection { DIAGONAL_DOWN, DIAGONAL_UP, HORIZONTAL, VERTICAL }

/** The three colours one gradient preset draws with, as ARGB. */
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

/** How long the island lingers after playback pauses or stops before it leaves the screen. */
enum class IslandIdleTimeout(val minutes: Int) {
    ONE_MINUTE(1),
    FIVE_MINUTES(5),
    FIFTEEN_MINUTES(15),
    THIRTY_MINUTES(30),
    NEVER(0),
}

/** The lyric typeface, chosen per state. */
enum class IslandLyricFont {
    DEFAULT, SERIF, MONOSPACE, CONDENSED, LIGHT, MEDIUM, BOLD, BLACK,
    CASUAL, CURSIVE, SF_PRO, CORMORANT, IMPORTED,
}
