package com.lilybloom.music.ui.components

/** Material reach declared by a surface, from tint to full refraction. */
enum class LiquidGlassReach {
    TINT,
    BACKDROP_BLUR,
    LIGHT_REFRACTION,
    FULL_REFRACTION,
    PRESS_LENS,
}

enum class LiquidGlassMaterialMode {
    SOLID,
    BLURRED,
    LIGHT_LENS,
    FULL_LENS,
}

/** Explicit pane inputs; shape supplies the rounded-rectangle SDF radii. */
data class LiquidGlassPaneParams(
    val edgeWidthDp: Float = 12f,
    val refractionAmount: Float = 1f,
    val tintAlpha: Float = 0.40f,
    val surfaceAlpha: Float = 0.40f,
    val highlightStrength: Float = 1f,
    val darkMode: Boolean = false,
)

object LiquidGlassMaterialPolicy {
    fun resolve(
        requested: LiquidGlassMaterialMode,
        reach: LiquidGlassReach,
        glassEnabled: Boolean,
        sdkInt: Int,
        reduceDynamicBlur: Boolean,
        glassPerformance: Boolean,
        weakTier: Boolean,
        governorQuality: Int,
        hasBackdrop: Boolean,
        pressLensClaimedByOther: Boolean,
    ): LiquidGlassMaterialMode {
        if (!glassEnabled || sdkInt < 31 || reduceDynamicBlur || reach == LiquidGlassReach.TINT) {
            return LiquidGlassMaterialMode.SOLID
        }
        if (!hasBackdrop) return LiquidGlassMaterialMode.SOLID
        if (requested == LiquidGlassMaterialMode.SOLID) return LiquidGlassMaterialMode.SOLID
        if (requested == LiquidGlassMaterialMode.BLURRED || reach == LiquidGlassReach.BACKDROP_BLUR) {
            return LiquidGlassMaterialMode.BLURRED
        }
        if (sdkInt < 33 || glassPerformance || governorQuality <= 0) {
            return LiquidGlassMaterialMode.BLURRED
        }
        if (requested == LiquidGlassMaterialMode.LIGHT_LENS ||
            reach == LiquidGlassReach.LIGHT_REFRACTION
        ) {
            return LiquidGlassMaterialMode.LIGHT_LENS
        }
        if (weakTier || pressLensClaimedByOther) {
            return LiquidGlassMaterialMode.LIGHT_LENS
        }
        return LiquidGlassMaterialMode.FULL_LENS
    }
}

/** Only one pressed full lens bends the backdrop at a time. */
internal object LiquidGlassLensClaims {
    private val owners = mutableSetOf<Any>()

    @Synchronized
    fun claim(owner: Any): Boolean = owners.add(owner)

    @Synchronized
    fun release(owner: Any) {
        owners.remove(owner)
    }

    @Synchronized
    fun claimedByOther(owner: Any): Boolean = owners.any { it !== owner }
}
