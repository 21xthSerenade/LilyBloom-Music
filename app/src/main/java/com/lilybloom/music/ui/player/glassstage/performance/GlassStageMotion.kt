package com.lilybloom.music.ui.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.ripple
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.State
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import com.lilybloom.music.R
import com.lilybloom.music.data.LocaleTags
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.lyrics.LYRIC_WORD_LEAD_MS
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import android.widget.Toast
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.ui.player.MotionLyricLine
import com.lilybloom.music.ui.components.GlassMaterial
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.components.LocalLiquidGlassStaticCache
import com.lilybloom.music.ui.components.rememberVisualPerformancePolicy
import com.lilybloom.music.ui.poster.MiGanInpainter
import com.lilybloom.music.ui.poster.OrmbgSegmenter
import com.lilybloom.music.ui.rememberIsForeground
import com.lilybloom.music.ui.poster.PosterSubjectCutout
import com.lilybloom.music.ui.poster.cutOutPerson
import com.lilybloom.music.ui.poster.loadPosterPhoto
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

/** Glass Stage's own artwork cache namespace; never the player's key. */

@Composable
internal fun rememberGlassStageTilt(enabled: Boolean, calibrateRequest: Int = 0): State<Offset> {
    val context = LocalContext.current
    val policyState = rememberUpdatedState(rememberVisualPerformancePolicy())
    val foreground = rememberIsForeground()
    val tiltState = remember { mutableStateOf(Offset.Zero) }
    var tilt by tiltState
    val targetState = remember { mutableStateOf(Offset.Zero) }
    var target by targetState
    LaunchedEffect(enabled, foreground) {
        if (!enabled || !foreground) return@LaunchedEffect
        // Strict 60 fps pacing: one tilt update per 16.67 ms deadline,
        // never a catch-up burst after a late frame.
        val frameNanos = 1_000_000_000L / 60L
        val alpha = 1f - kotlin.math.exp(-(1f / 60f) * 7f)
        var deadline = withFrameNanos { it } + frameNanos
        while (true) {
            val now = withFrameNanos { it }
            if (now < deadline) continue
            deadline = if (now - deadline >= frameNanos) now + frameNanos else deadline + frameNanos
            val next = Offset(
                tilt.x + (target.x - tilt.x) * alpha,
                tilt.y + (target.y - tilt.y) * alpha,
            )
            if (kotlin.math.abs(next.x - tilt.x) > 0.0005f ||
                kotlin.math.abs(next.y - tilt.y) > 0.0005f
            ) {
                tilt = next
            }
        }
    }
    // Calibration survives foreground and tier changes; only a new
    // calibrate request resets it.
    val calibration = remember {
        object {
            var request = -1
            var baseRoll: Float? = null
            var basePitch: Float? = null
            var samples = 0
        }
    }
    DisposableEffect(enabled, calibrateRequest, foreground) {
        if (!enabled || !foreground) {
            if (!enabled) { tilt = Offset.Zero; target = Offset.Zero }
            return@DisposableEffect onDispose { }
        }
        if (calibration.request != calibrateRequest) {
            calibration.request = calibrateRequest
            calibration.baseRoll = null
            calibration.basePitch = null
            calibration.samples = 0
        }
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: manager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var baseRoll = calibration.baseRoll
        var basePitch = calibration.basePitch
        var calibrationSamples = calibration.samples
        val rotationMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                // Roll drives horizontal parallax, pitch vertical. In
                // landscape the device axes swap, so map pitch and roll
                // onto the screen axes of the current orientation.
                val (roll, pitch) = if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                    SensorManager.getOrientation(rotationMatrix, orientationAngles)
                    val devicePitch = orientationAngles[1]
                    val deviceRoll = orientationAngles[2]
-devicePitch to deviceRoll
                } else {
                    val gx = event.values.getOrNull(0) ?: return
                    val gy = event.values.getOrNull(1) ?: return
(-gy / 9.81f) to (gx / 9.81f)
                }
                if (calibrationSamples < 16) {
                    // Neutral calibration from the first stable samples.
                    baseRoll = if (baseRoll == null) roll else
                        (baseRoll!! * calibrationSamples + roll) / (calibrationSamples + 1)
                    basePitch = if (basePitch == null) pitch else
                        (basePitch!! * calibrationSamples + pitch) / (calibrationSamples + 1)
                    calibrationSamples++
                    return
                }
                baseRoll = (baseRoll ?: roll) + (roll - (baseRoll ?: roll)) * 0.0002f
                basePitch = (basePitch ?: pitch) + (pitch - (basePitch ?: pitch)) * 0.0002f
                fun axis(delta: Float): Float {
                    val value = (delta / 0.3743f).coerceIn(-1f, 1f)
                    if (kotlin.math.abs(value) < 0.03f) return 0f
                    return kotlin.math.sign(value) *
                        Math.pow(kotlin.math.abs(value).toDouble(), 1.35).toFloat()
                }
                target = Offset(
                    axis(roll - (baseRoll ?: roll)) * policyState.value.parallaxScale * 0.98f,
                    axis(pitch - (basePitch ?: pitch)) * policyState.value.parallaxScale * 0.98f,
                )
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (manager != null && sensor != null) {
            manager.registerListener(listener, sensor, 1_000_000 / 60, 0)
        }
        onDispose {
            manager?.unregisterListener(listener)
            calibration.baseRoll = baseRoll
            calibration.basePitch = basePitch
            calibration.samples = calibrationSamples
        }
    }
    return tiltState
}

