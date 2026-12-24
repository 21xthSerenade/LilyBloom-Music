package com.lilybloom.music.ui.components

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.glass.GlassBackdrop
import com.lilybloom.music.ui.components.glass.LayerGlassBackdrop
import com.lilybloom.music.ui.components.glass.drawRainbowRim
import com.lilybloom.music.ui.components.glass.lilyGlass

/** Whether liquid glass is turned on in Appearance. */
val LocalLiquidGlassEnabled = staticCompositionLocalOf { false }

/** The recorded page a liquid glass surface samples. */
val LocalAppBackdrop = staticCompositionLocalOf<GlassBackdrop> {
    error("No AppBackdrop provided")
}

/** Where a glass surface also records the glass it draws, for the selection pill. */
internal val LocalGlassExport = compositionLocalOf<LayerGlassBackdrop?> { null }

/** The AGSL stage needs Android 13; below it surfaces render flat and clean. */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
    sdkInt >= Build.VERSION_CODES.TIRAMISU

private const val SURFACE_OPACITY = 0.4f

private var weakGlassTierCache: Boolean? = null

/** Whether this phone starts from the lighter glass tier; decided once per process. */
internal fun isWeakGlassTier(context: Context): Boolean {
    weakGlassTierCache?.let { return it }
    val weak = runCatching {
        val activityManager =
            context.getSystemService(ActivityManager::class.java) ?: return@runCatching false
        if (activityManager.isLowRamDevice) return@runCatching true
        val totalMem = ActivityManager.MemoryInfo()
            .also { activityManager.getMemoryInfo(it) }.totalMem
        val gib = 1024L * 1024 * 1024
        val performanceClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.VERSION.MEDIA_PERFORMANCE_CLASS
        } else {
            0
        }
        when {
            totalMem <= 4.5 * gib -> true
            totalMem > 6.5 * gib -> false
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> true
            else -> performanceClass == 0
        }
    }.getOrDefault(false)
    weakGlassTierCache = weak
    return weak
}

@Composable
internal fun rememberWeakGlassTier(): Boolean {
    val context = LocalContext.current
    return remember(context) { isWeakGlassTier(context) }
}

internal val GLASS_EDGE_WIDTH = 0.5.dp
internal val GLASS_EDGE_COLOR = Color.White.copy(alpha = 0.10f)

/** Icon and label colour for content sitting on a glass surface. */
@Composable
fun glassContentColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) Color.Black else Color.White

/** Selected-tab indicator colour for a glass surface: white in both themes. */
@Composable
fun glassIndicatorColor(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color.White.copy(alpha = 0.5f)
    } else {
        Color.White.copy(alpha = DARK_INDICATOR_OPACITY)
    }

private const val DARK_INDICATOR_OPACITY = 0.14f

/** A lightweight visual match for liquid glass over a stable background. */
@Composable
fun Modifier.lightweightLiquidGlass(
    shape: CornerBasedShape,
    fallbackColor: Color,
    glassAlpha: Float = SURFACE_OPACITY,
): Modifier {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val useGlass = LocalLiquidGlassEnabled.current && !reduceDynamicBlur
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val glassTint = if (light) Color(0xFFFAFAFA) else Color(0xFF121212)
    val edgeColor = if (light) Color.Black.copy(alpha = 0.10f) else GLASS_EDGE_COLOR
    return clip(shape)
        .background(
            color = if (useGlass) {
                glassTint.copy(alpha = glassAlpha.coerceIn(0f, 1f))
            } else {
                fallbackColor
            },
            shape = shape,
        )
        .then(if (useGlass) Modifier.liquidGlassRim(shape) else Modifier)
        .border(GLASS_EDGE_WIDTH, edgeColor, shape)
}

/** Just the rim of liquid glass: a directional sheen with a chromatic edge. */
@Composable
fun Modifier.liquidGlassRim(shape: CornerBasedShape): Modifier {
    if (!LocalLiquidGlassEnabled.current) return this
    val layoutDirection = LocalLayoutDirection.current
    return drawWithContent {
        drawContent()
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = Path().apply {
            when (outline) {
                is Outline.Rounded -> addRoundRect(outline.roundRect)
                is Outline.Rectangle -> addRect(outline.rect)
                is Outline.Generic -> addPath(outline.path)
            }
        }
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.04f),
                    Color.Black.copy(alpha = 0.10f),
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
            style = Stroke(width = 1f),
        )
        drawRainbowRim(path, alpha = 0.14f, widthPx = 1f)
    }
}

/** Renders this composable as liquid glass sampling [LocalAppBackdrop]. */
@Composable
fun Modifier.liquidGlass(
    shape: CornerBasedShape,
    surfaceTint: Color? = null,
): Modifier {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    if (reduceDynamicBlur || !LocalLiquidGlassEnabled.current) {
        return background(MaterialTheme.colorScheme.surface, shape)
            .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, shape)
    }
    val glassPerformance by AppSettings.glassPerformance.collectAsStateWithLifecycle()
    val weakTier = rememberWeakGlassTier()
    val backdrop = LocalAppBackdrop.current
    val exported = LocalGlassExport.current
    val themeTint = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFFFAFAFA)
    } else {
        Color(0xFF121212)
    }
    return lilyGlass(
        backdrop = backdrop,
        shape = shape,
        surfaceTint = surfaceTint ?: themeTint.copy(alpha = SURFACE_OPACITY),
        weakTier = weakTier,
        frost = glassPerformance,
        exported = exported,
    )
}

/**
 * Convex bubble press: the surface grows under the finger and carries the
 * chromatic edge while held, then settles back on release.
 */
@Composable
fun Modifier.liquidBubblePress(
    held: Boolean,
    shape: CornerBasedShape,
    grow: Float = 1.045f,
): Modifier {
    val scale by animateFloatAsState(
        targetValue = if (held) grow else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "liquidBubblePress",
    )
    val layoutDirection = LocalLayoutDirection.current
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.drawWithContent {
        drawContent()
        if (held) {
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = Path().apply {
                when (outline) {
                    is Outline.Rounded -> addRoundRect(outline.roundRect)
                    is Outline.Rectangle -> addRect(outline.rect)
                    is Outline.Generic -> addPath(outline.path)
                }
            }
            drawRainbowRim(path, alpha = 0.55f, widthPx = 1.6f)
        }
    }
}
