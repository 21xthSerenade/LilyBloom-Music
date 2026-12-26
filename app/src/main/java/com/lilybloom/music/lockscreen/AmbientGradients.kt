package com.lilybloom.music.lockscreen

import com.lilybloom.music.R

/** One gradient backdrop preset, top colour first. */
data class AmbientGradient(
    val id: String,
    val labelRes: Int,
    val colors: List<Int>,
)

/** The gradient backdrops on offer. */
object AmbientGradients {

    const val DEFAULT_ID = "dusk"

    val all: List<AmbientGradient> = listOf(
        AmbientGradient(
            "dusk", R.string.ambient_gradient_dusk,
            listOf(0xFF5B4A8A.toInt(), 0xFF1B2A4A.toInt(), 0xFF0B0D14.toInt()),
        ),
        AmbientGradient(
            "ocean", R.string.ambient_gradient_ocean,
            listOf(0xFF0E4D64.toInt(), 0xFF0A2E4F.toInt(), 0xFF050B16.toInt()),
        ),
        AmbientGradient(
            "forest", R.string.ambient_gradient_forest,
            listOf(0xFF1E4D3B.toInt(), 0xFF10281F.toInt(), 0xFF060D0A.toInt()),
        ),
        AmbientGradient(
            "sunset", R.string.ambient_gradient_sunset,
            listOf(0xFF8A3B4F.toInt(), 0xFF4A1E3C.toInt(), 0xFF14060F.toInt()),
        ),
        AmbientGradient(
            "bloom", R.string.ambient_gradient_bloom,
            listOf(0xFF7A4A7E.toInt(), 0xFF3C2350.toInt(), 0xFF120A1C.toInt()),
        ),
        AmbientGradient(
            "mono", R.string.ambient_gradient_mono,
            listOf(0xFF3A3F47.toInt(), 0xFF17191D.toInt(), 0xFF000000.toInt()),
        ),
        AmbientGradient(
            "ember", R.string.ambient_gradient_ember,
            listOf(0xFF7A3B1E.toInt(), 0xFF3C1A10.toInt(), 0xFF120604.toInt()),
        ),
        AmbientGradient(
            "arctic", R.string.ambient_gradient_arctic,
            listOf(0xFF4A6B8A.toInt(), 0xFF22364A.toInt(), 0xFF0A121C.toInt()),
        ),
    )

    fun byId(id: String): AmbientGradient? = all.firstOrNull { it.id == id }

    fun require(id: String): AmbientGradient = byId(id) ?: all.first()
}

/** Colour presets both colour rows offer, white first as shipped. */
val AMBIENT_COLOR_PRESETS = listOf(
    0xFFFFFFFF.toInt(),
    0xFFFFE3B3.toInt(),
    0xFFFFC7D6.toInt(),
    0xFFFF9E9E.toInt(),
    0xFFB8F1CC.toInt(),
    0xFFA8E6E0.toInt(),
    0xFFA9D6FF.toInt(),
    0xFFC9B8FF.toInt(),
    0xFFF5C6FF.toInt(),
    0xFFD8DEE9.toInt(),
    0xFF111318.toInt(),
)

/** Solid backdrop presets, black first as shipped. */
val AMBIENT_BACKGROUND_PRESETS = listOf(
    0xFF000000.toInt(),
    0xFF0B0D14.toInt(),
    0xFF14161D.toInt(),
    0xFF1B2A4A.toInt(),
    0xFF10281F.toInt(),
    0xFF2A1530.toInt(),
    0xFF33151F.toInt(),
    0xFF26221C.toInt(),
    0xFFF2F0EB.toInt(),
    0xFFFFFFFF.toInt(),
)

/**
 * One lock-screen look, in the spirit of the phone makers' own.
 * Applying one rewrites the style's look fields and keeps the listener's
 * switches, gestures, brightness and performance mode.
 */
data class AmbientTemplate(
    val id: String,
    val labelRes: Int,
    val apply: (AmbientStyle) -> AmbientStyle,
)
