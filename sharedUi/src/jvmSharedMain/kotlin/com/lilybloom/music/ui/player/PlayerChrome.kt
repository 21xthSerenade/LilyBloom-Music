package com.lilybloom.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSupported
import androidx.compose.ui.graphics.layer.drawLayer

/** Whether the player's glyphs and secondary text are blended into the backdrop rather. */
internal val LocalPlayerChrome = compositionLocalOf { false }

/** Whether the boosted chrome (the bottom row, the bars. */
internal val LocalChromeSoftened = compositionLocalOf { false }

/** How strong a control's "full" white is while the blend is on. */
internal const val CHROME_FULL_ALPHA = 0.73f

/** How far below its plain strength blended content is drawn. */
private const val CHROME_ALPHA_DROP = 0.15f

/** White at [alpha], or that less [CHROME_ALPHA_DROP] while the blend is on. */
@Composable
@ReadOnlyComposable
internal fun chromeWhite(alpha: Float): Color =
    Color.White.copy(alpha = if (LocalPlayerChrome.current) alpha - CHROME_ALPHA_DROP else alpha)

/** What [vibrantChrome] content is drawn in: a neutral ink. */
internal val VibrantChromeInk = Color(0xFF999999).copy(alpha = 1f - CHROME_ALPHA_DROP)

/** Dodge multiplies, and nothing times black is still black. */
private const val VIBRANT_CHROME_FLOOR = 0.12f

/** Adds the content onto the backdrop, so the artwork's colour comes through the glyph as. */
fun Modifier.additiveChrome(enabled: Boolean): Modifier =
    if (!enabled) {
        this
    } else {
        drawWithCache {
            val layer = obtainGraphicsLayer().apply { blendMode = BlendMode.Plus }
            onDrawWithContent {
                layer.record { this@onDrawWithContent.drawContent() }
                drawLayer(layer)
            }
        }
    }

/** Colour-dodges content drawn in [VibrantChromeInk], about 2.5x the backdrop. */
internal fun Modifier.vibrantChrome(enabled: Boolean): Modifier =
    if (!enabled || !BlendMode.ColorDodge.isSupported()) {
        additiveChrome(enabled)
    } else {
        drawWithCache {
            val floor = obtainGraphicsLayer().apply {
                blendMode = BlendMode.Plus
                alpha = VIBRANT_CHROME_FLOOR
            }
            val dodge = obtainGraphicsLayer().apply { blendMode = BlendMode.ColorDodge }
            onDrawWithContent {
                floor.record { this@onDrawWithContent.drawContent() }
                dodge.record { this@onDrawWithContent.drawContent() }
                drawLayer(floor)
                drawLayer(dodge)
            }
        }
    }
