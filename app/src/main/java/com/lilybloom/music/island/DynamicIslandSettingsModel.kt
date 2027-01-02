package com.lilybloom.music.island


/** Everything the listener can adjust about one island state. */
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
    /** Aurora gradient over the expanded card; NONE keeps it solid. */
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
        /** The mini pill as it ships: AMOLED black, artwork and waveform only. */
        val MINI = IslandStateStyle(
            lyricFontSizeSp = 13f,
            showLyric = false,
            showTitle = false,
        )

        /** The expanded card as it ships: AMOLED black under an animated aurora taken from the. */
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
    /** Distance in dp from the chosen edge. */
    val edgeOffsetDp: Int = DEFAULT_OFFSET_DP,
    /** Manual calibration correction only, in dp with a tenth-of-a-dp step. */
    val calibrationOffsetXDp: Float = 0f,
    val calibrationOffsetYDp: Float = 0f,
    /** No spring at all: the island changes form at once. */
    val reduceAnimation: Boolean = false,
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
