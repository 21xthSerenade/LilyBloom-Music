package com.lilybloom.music.ui.components

import androidx.compose.animation.core.EaseInOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

/** How far below the top bar's controls the blur runs out — enough that it reaches nothing with no
 * edge the eye can find, and no further. The blur belongs to the top of the screen, not to the
 * page under it. */
private val FADE_RUN = 16.dp

/**
 * The blur along the very top edge, where it is at its strongest: enough that
 * whatever scrolls under the status bar reads as frosted rather than legible.
 */
private val BLUR_MAX = 24.dp

/**
 * Where down the strip it starts handing over to the page beneath, as a
 * fraction of its height. By here the blur is under half strength.
 */
private const val FOOT_FADE_START = 0.6f

/** Enough stops that the eased fade does not band across a near-flat colour. */
private const val FOOT_FADE_STOPS = 8

/** The strip's opacity: whole down to [FOOT_FADE_START], then eased out to none at its foot. */
private val FootFade = Brush.verticalGradient(
    colorStops = Array(FOOT_FADE_STOPS + 1) { i ->
        val t = i / FOOT_FADE_STOPS.toFloat()
        val at = FOOT_FADE_START + (1f - FOOT_FADE_START) * t
        at to Color.Black.copy(alpha = 1f - EaseInOut.transform(t))
    },
)

/** Apple's scroll edge at the top of the screen: whatever scrolls up under the status bar and the
 * floating controls is blurred, hardest along the top edge and easing out to none just below the
 * controls. */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun TopFadeBlur(
    hazeState: HazeState,
    pageColor: Color,
    modifier: Modifier = Modifier,
) {
    // Weak tier samples less; the progressive blur hides the upscale either way.
    val samplingScale = if (rememberWeakGlassTier()) WEAK_HAZE_INPUT_SCALE else HAZE_INPUT_SCALE
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(topBarHeight() + FADE_RUN)
            // The strip is a low-resolution copy of the page, softer than the
            // page itself even where the blur has run out, so ending it outright
            // left a line across whatever text it ended on. Its last stretch
            // fades out instead, handing over to the page underneath.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(FootFade, blendMode = BlendMode.DstIn)
            }
            .hazeEffect(state = hazeState) {
                backgroundColor = pageColor
                tints = emptyList()
                blurRadius = BLUR_MAX
                noiseFactor = 0f
                inputScale = HazeInputScale.Fixed(samplingScale)
                progressive = HazeProgressive.verticalGradient(
                    easing = EaseInOut,
                    startIntensity = 1f,
                    endIntensity = 0f,
                )
            },
    )
}

/** The uniform glass used by ordinary top bars. Unlike [TopFadeBlur], this occupies only the
 * status-bar inset and the 52dp bar itself. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun TopBarBlur(
    hazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val samplingScale = if (rememberWeakGlassTier()) WEAK_HAZE_INPUT_SCALE else HAZE_INPUT_SCALE
    // FrostedTopBar supplies the solid surface when dynamic blur is reduced.
    if (reduceDynamicBlur) return

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(topBarHeight())
            .optimizedHazeEffect(
                state = hazeState,
                style = HazeMaterials.regular(MaterialTheme.colorScheme.surface),
                inputScale = samplingScale,
            ),
    )
}
