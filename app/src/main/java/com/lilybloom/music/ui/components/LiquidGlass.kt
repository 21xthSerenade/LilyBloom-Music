package com.lilybloom.music.ui.components

import android.app.ActivityManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Surface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.rememberIsForeground
import com.lilybloom.music.ui.components.backdrop.Backdrop
import com.lilybloom.music.ui.components.backdrop.BackdropEffectScope
import com.lilybloom.music.ui.components.backdrop.SharedBlurSpec
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop
import com.lilybloom.music.ui.components.backdrop.drawBackdrop
import com.lilybloom.music.ui.components.backdrop.effects.blur
import com.lilybloom.music.ui.components.backdrop.effects.colorControls
import com.lilybloom.music.ui.components.backdrop.effects.lens
import com.lilybloom.music.ui.components.backdrop.effects.qwea0Lens
import com.lilybloom.music.ui.components.backdrop.highlight.Highlight
import com.lilybloom.music.ui.components.backdrop.highlight.HighlightElement
import com.lilybloom.music.ui.components.backdrop.highlight.HighlightStyle
import com.lilybloom.music.ui.components.backdrop.internal.ShapeProvider
import com.lilybloom.music.ui.components.backdrop.shadow.Shadow
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.atan2
import kotlin.math.sqrt

/** Whether the liquid glass nav bar is turned on — see [AppSettings.liquidGlass]. */
val LocalLiquidGlassEnabled = staticCompositionLocalOf { false }

/** The backdrop content (app UI) that a liquid glass surface samples from. */
val LocalAppBackdrop = staticCompositionLocalOf<Backdrop> { error("No AppBackdrop provided") }

/** Where a [liquidGlass] surface composed under it also records the glass it draws. */
internal val LocalGlassExport = compositionLocalOf<LayerBackdrop?> { null }

/** Static scenes record the shared blur once and reuse it. */
val LocalLiquidGlassStaticCache = staticCompositionLocalOf { false }

/** Live export while the selection pill moves: no governor or shared blur. */
internal val LocalGlassLiveExport = compositionLocalOf { false }

/** The backdrop blur pipeline requires [android.graphics.RenderEffect] on a. */
fun isGlassSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= Build.VERSION_CODES.S

/** Apple-matched defaults (Echo's GlassEffectConfig()), fixed rather than user sliders. */
internal const val VIBRANCY = 1f
internal const val BLUR_RADIUS_DP = 8f
internal const val LENS_HEIGHT = 0.5f
internal const val LENS_AMOUNT = 0.5f
internal const val LENS_MAX_DP = 48f
internal const val SURFACE_OPACITY = 0.4f

/** Resolution fraction the glass surface records and processes its backdrop at. */
internal const val GLASS_RESOLUTION_SCALE = 0.12f

/** The blur and resolution under [AppSettings.glassPerformance]. */
internal const val FROST_BLUR_RADIUS_DP = 16f
internal const val FROST_RESOLUTION_SCALE = 0.10f

/** The weak-phone tier: same glass, same choices. */
internal const val WEAK_BLUR_RADIUS_DP = 6f
internal const val WEAK_RESOLUTION_SCALE = 0.06f
internal const val WEAK_FROST_BLUR_RADIUS_DP = 12f
internal const val WEAK_FROST_RESOLUTION_SCALE = 0.05f
