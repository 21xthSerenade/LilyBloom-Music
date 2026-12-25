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
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.lyricPlayingPositionMs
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

internal object GlassStageLyricTimeline {
    val mapping = kotlinx.coroutines.flow.MutableStateFlow<LyricTimelineMapping>(
        LyricTimelineMapping.Identity,
    )
}

/** Why a Glass sub-lyrics tap produced no sublines, kept distinct. */
internal enum class GlassLyricSubNotice {
    None, SameLanguage, AlreadyRomanized,
    TranslationUnavailable, RomanizationUnavailable,
}

internal data class GlassLyricSubOutcome(
    val lines: List<LyricLine>?,
    val notice: GlassLyricSubNotice,
)

/** One sub-lyrics result, lines and notice kept apart per mode. */
internal fun glassLyricSubOutcome(
    mode: String,
    translated: LyricsTranslation.Result?,
    romanized: LyricsTranslation.RomanizationResult?,
): GlassLyricSubOutcome = if (mode == "roman") {
    when (romanized) {
        is LyricsTranslation.RomanizationResult.Romanized ->
            GlassLyricSubOutcome(romanized.lines, GlassLyricSubNotice.None)
        LyricsTranslation.RomanizationResult.AlreadyRomanized ->
            GlassLyricSubOutcome(null, GlassLyricSubNotice.AlreadyRomanized)
        else -> GlassLyricSubOutcome(null, GlassLyricSubNotice.RomanizationUnavailable)
    }
} else {
    when (translated) {
        is LyricsTranslation.Result.Translated ->
            GlassLyricSubOutcome(translated.lines, GlassLyricSubNotice.None)
        is LyricsTranslation.Result.SameLanguage ->
            GlassLyricSubOutcome(null, GlassLyricSubNotice.SameLanguage)
        else -> GlassLyricSubOutcome(null, GlassLyricSubNotice.TranslationUnavailable)
    }
}

/**
 * Glass Stage's local UI state, retained by the host while Portrait is
 * up. Nothing here is shared with the portrait player.
 */
/** Word-clock activation of the next line, or null on the last line. */
internal fun glassNextLyricActivationMs(
    startTimesMs: List<Long>,
    currentIndex: Int,
): Long? = if (currentIndex in startTimesMs.indices &&
    currentIndex < startTimesMs.lastIndex
) {
    lyricLineActivationMs(startTimesMs[currentIndex], startTimesMs[currentIndex + 1])
} else {
    null
}

/** Sleep before the frame clock is needed near the next line. */
internal fun glassLyricFrameDelayMs(
    nextActivationMs: Long,
    positionMs: Long,
    lyricsOffsetMs: Int,
    windowMs: Long = 750L,
    mapping: LyricTimelineMapping = LyricTimelineMapping.Identity,
    speed: Float = 1f,
): Long {
    // Lyric activation back into the playing cut, then wall-clock wait.
    val activationPositionMs = lyricPlayingPositionMs(
        nextActivationMs + lyricsOffsetMs, mapping,
    )
    val waitMs = activationPositionMs - positionMs - windowMs
    if (waitMs <= 0L) return 0L
    return (waitMs / speed.coerceAtLeast(0.1f)).toLong()
}

/** Artwork height in dp; short cards give height back to controls. */
internal fun glassStageArtworkHeightDp(cardHeightDp: Float, fontScale: Float): Float =
    if (cardHeightDp < 400f || fontScale > 1.2f) {
        (cardHeightDp * 0.38f).coerceIn(72f, 140f)
    } else {
        (cardHeightDp * 0.46f).coerceIn(116f, 184f)
    }

/** Index of the last line starting at or before [positionMs], or 0. */
internal fun activeLyricIndex(startTimesMs: List<Long>, positionMs: Long): Int {
    var low = 0
    var high = startTimesMs.lastIndex
    var result = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (startTimesMs[mid] <= positionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}

/** Active line on the word clock, same activation rule as Portrait. */
internal fun glassActiveLyricIndex(startTimesMs: List<Long>, wordPositionMs: Long): Int {
    var result = 0
    for (index in startTimesMs.indices) {
        val activation = lyricLineActivationMs(
            startTimesMs.getOrNull(index - 1), startTimesMs[index],
        )
        if (wordPositionMs >= activation) result = index else break
    }
    return result
}

/** Every input that changes a measured lyric row height. */
internal data class LyricMeasureKey(
    val index: Int,
    val mainText: String,
    val subText: String?,
    val current: Boolean,
    val textWidthPx: Int,
    val density: Float,
    val fontScale: Float,
    val mainStyle: TextStyle,
    val subStyle: TextStyle,
)

/**
 * Original lines with their romanized/translated subline. Equal counts pair
 * by index (duplicate timestamps stay distinct); unequal counts pair by
 * timestamp only, so another document's lines never land by position.
 */
internal fun glassLyricPairs(
    lyrics: List<LyricLine>?,
    subLines: List<LyricLine>?,
): List<Pair<LyricLine, String?>> {
    val subByTime = subLines.orEmpty().associateBy { it.timeMs }
    val sameCount = subLines != null && subLines.size == lyrics?.size
    return lyrics.orEmpty().mapIndexed { index, line ->
        val subLine = if (sameCount) subLines?.getOrNull(index) else subByTime[line.timeMs]
        // Identical sublines stay: hiding them makes a working mode
        // look like a dead tap.
        val sub = listOfNotNull(
            subLine?.text?.takeIf { it.isNotBlank() },
            subLine?.background?.text?.takeIf { it.isNotBlank() },
        ).joinToString("\n").takeIf { it.isNotBlank() }
        line to sub
    }.filter { it.first.text.isNotBlank() }
}

/** Tap-to-seek target: offset back on, then inverse-map into the playing cut. */
internal fun glassLyricSeekFraction(
    timeMs: Long,
    offsetMs: Int,
    durationMs: Long,
    mapping: LyricTimelineMapping = LyricTimelineMapping.Identity,
): Float = if (durationMs <= 0L) {
    0f
} else {
    (lyricPlayingPositionMs(timeMs + offsetMs, mapping).toFloat() / durationMs)
        .coerceIn(0f, 1f)
}

/** One style for measuring and rendering the active line, Bold included. */
internal fun glassCurrentLyricStyle(base: TextStyle): TextStyle = base.copy(
    lineHeight = 27.sp,
    fontWeight = FontWeight.Bold,
    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
)
