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

class GlassStageUiState {
    internal val panelTabState = mutableStateOf(GlassStagePanelTab.Lyrics)
    internal var panelTabLoaded = false
    internal val lyricSubModeState = mutableStateOf<String?>(null)
    internal val lyricSubLinesState = mutableStateOf<List<LyricLine>?>(null)
    internal val lyricSubLoadingState = mutableStateOf(false)
    internal val lyricSubForState = mutableStateOf<String?>(null)
    internal val lyricSubJobState = mutableStateOf<Job?>(null)
    internal val lyricSubGenerationState = mutableStateOf(0)
    internal val coverReadyUrlState = mutableStateOf<String?>(null)
    internal val videoControlsState = mutableStateOf(true)
    internal var videoControlsFor: String? = null

    /** An in-flight sub-lyrics fetch does not outlive the surface. */
    internal fun onSurfaceDisposed() {
        if (!lyricSubLoadingState.value) return
        lyricSubJobState.value?.cancel()
        lyricSubJobState.value = null
        lyricSubModeState.value = null
        lyricSubLinesState.value = null
        lyricSubLoadingState.value = false
        lyricSubForState.value = null
    }
}

/** Card/panel widths in dp for the width actually available after insets. */
internal data class GlassStageLayout(
    val cardWidth: Float,
    val panelWidth: Float,
    val gap: Float,
    val compact: Boolean,
)

internal fun glassStageLayout(availableWidth: Float): GlassStageLayout {
    val available = availableWidth.coerceAtLeast(0f)
    if (available >= 560f) {
        val gap = 16f
        val panel = (available * 0.34f).coerceIn(220f, 372f)
        val card = (available * 0.255f).coerceIn(188f, 248f)
            .coerceAtMost((available - gap * 2 - panel).coerceAtLeast(0f))
        return GlassStageLayout(card, panel, gap, compact = false)
    }
    // Compact landscape / split-screen: shrink both, never overflow.
    val gap = 12f
    val card = (available * 0.36f).coerceIn(0f, 188f)
        .let { if (available >= 256f) it.coerceAtLeast(112f) else it }
    val panel = (available - gap * 2 - card).coerceAtLeast(0f)
    return GlassStageLayout(card, panel, gap, compact = true)
}

/** What Back does first: topmost popup, then menu, then the stage. */
internal enum class GlassStageBackAction {
    DismissModelConfirm, CancelModelDownload, DismissModelNotice,
    CloseModeMenu, CancelSetup, ReturnToSetup, Exit,
}

internal fun glassStageBackAction(
    showModeMenu: Boolean,
    showModelConfirm: Boolean,
    modelDownloading: Boolean,
    hasModelNotice: Boolean,
    stage: GlassStageStage,
): GlassStageBackAction = when {
    showModelConfirm && !modelDownloading -> GlassStageBackAction.DismissModelConfirm
    modelDownloading -> GlassStageBackAction.CancelModelDownload
    hasModelNotice -> GlassStageBackAction.DismissModelNotice
    showModeMenu -> GlassStageBackAction.CloseModeMenu
    stage == GlassStageStage.Setup -> GlassStageBackAction.CancelSetup
    stage == GlassStageStage.Framing -> GlassStageBackAction.ReturnToSetup
    else -> GlassStageBackAction.Exit
}


internal enum class GlassStageStage { Display, Setup, Framing, Active }
/**
 * Glass Stage material follows the app theme, never the photo's
 * brightness: dark theme is clear dark glass, light theme is frost.
 */
internal enum class GlassStageStyle { DarkClear, LightFrost }
internal enum class GlassStageSource { Cover, Photo }
internal enum class GlassStageMode { Portrait, Classic, GlassStage }

/**
 * Where a player-mode choice lands: [mode] is what `last_mode`
 * remembers, [landscape] is the orientation the activity is forced
 * to, and [glassStageActive] says the Glass Stage surface itself
 * stays up instead of closing back to the player.
 */
internal data class PlayerModeOutcome(
    val mode: GlassStageMode,
    val landscape: Boolean,
    val glassStageActive: Boolean,
)

/** Selecting a mode in the sheet, from whichever mode it was opened. */
internal fun playerModeSelection(selected: GlassStageMode): PlayerModeOutcome =
    when (selected) {
        GlassStageMode.Portrait ->
            PlayerModeOutcome(GlassStageMode.Portrait, landscape = false, glassStageActive = false)
        GlassStageMode.Classic ->
            PlayerModeOutcome(GlassStageMode.Classic, landscape = true, glassStageActive = false)
        GlassStageMode.GlassStage ->
            PlayerModeOutcome(GlassStageMode.GlassStage, landscape = true, glassStageActive = true)
    }

/**
 * Dismissing the mode sheet without choosing (outside tap or Back)
 * changes nothing: the player stays in [origin], the mode the sheet
 * was opened from. That is not the remembered mode: the two differ
 * whenever the player was rotated by hand, or expanded before the
 * remembered mode was reapplied, and cancelling must neither throw
 * the player into the remembered mode nor overwrite it.
 */
internal fun playerModeSheetDismiss(origin: GlassStageMode): PlayerModeOutcome =
    playerModeSelection(origin)

/**
 * The mode the mode sheet is being opened from, captured when it
 * opens. [sideways] is the player already in its landscape shape;
 * a forced landscape request counts too, because Classic chosen a
 * moment ago may still be rotating when the sheet opens.
 */
internal fun playerSheetOrigin(sideways: Boolean, requestedOrientation: Int): GlassStageMode =
    if (sideways || requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE ||
        requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE ||
        requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
    ) {
        GlassStageMode.Classic
    } else {
        GlassStageMode.Portrait
    }

/**
 * The remembered player mode to reapply when the player expands, or
 * null when none was ever chosen: an untouched player keeps following
 * the sensor instead of being locked to the default Portrait.
 */
internal fun storedPlayerMode(raw: String?): GlassStageMode? =
    GlassStageMode.entries.firstOrNull { it.name == raw }

internal enum class GlassStagePanelTab { Lyrics, UpNext }
internal enum class GlassStageDepthState { Idle, Loading, Success, Failed, Cancelled }

internal tailrec fun Context.findGlassStageActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findGlassStageActivity()
    else -> null
}

/**
 * 3D motion needs depth layers for a photo: without the models (and
 * without a cached cutout) the photo stays static. Cover never needs
 * the models, so declining the download must not kill its motion.
 */
internal fun glassStageMotionEnabled(
    motion3d: Boolean,
    photoSource: Boolean,
    modelReady: Boolean,
    hasCutout: Boolean,
): Boolean = motion3d && (!photoSource || modelReady || hasCutout)

/**
 * Keeps the newest [maxSets] cutout cache sets in [dir] (always
 * including [keepKey]) and deletes the rest, stale temp files
 * included. Old cache versions otherwise accumulated forever, and a
 * bad background from an older pipeline could outlive its fix.
 */
internal fun pruneGlassStageCache(dir: File, keepKey: String, maxSets: Int = 3) {
    val files = dir.listFiles()?.filter { it.isFile } ?: return
    val pattern = Regex("""^(.+)-v\d+-.*$""")
    val sets = files.groupBy { pattern.matchEntire(it.name)?.groupValues?.get(1) }
    val keep = sets.keys.filterNotNull()
        .sortedByDescending { key ->
            sets[key]?.maxOfOrNull { it.lastModified() } ?: 0L
        }
        .take(maxSets)
        .toMutableSet()
    keep += keepKey
    for (file in files) {
        val key = pattern.matchEntire(file.name)?.groupValues?.get(1)
        if (key == null || key !in keep || file.name.endsWith(".tmp")) {
            file.delete()
        }
    }
}

/** Writes via a temp file and rename, so a killed process never
 *  leaves a truncated file under the final name. */
internal fun writeFileAtomically(file: File, write: (FileOutputStream) -> Unit) {
    val tmp = File(file.parentFile, file.name + ".tmp")
    FileOutputStream(tmp).use(write)
    if (!tmp.renameTo(file)) {
        tmp.copyTo(file, overwrite = true)
        tmp.delete()
    }
}

internal class GlassStagePhoto {
    var bitmap by mutableStateOf<Bitmap?>(null)
    /** Stable identity assigned when the photo is picked and persisted
     *  with it: the cutout cache key. A pixel hash changed after the
     *  JPEG re-encode, so the cache never hit after a restart. */
    var id: String? = null
    var cutout by mutableStateOf<PosterSubjectCutout?>(null)
    var depthState by mutableStateOf(GlassStageDepthState.Idle)
    val processing: Boolean get() = depthState == GlassStageDepthState.Loading
    var progress by mutableFloatStateOf(0f)
    var modelDownloading by mutableStateOf(false)
    var modelDownloaded by mutableLongStateOf(0L)
    var modelNotice by mutableStateOf<Int?>(null)
    var fallbackNoticeShownFor: String? = null
    var depthStartedFor: String? = null
    var downloadJob: Job? = null
    var job: Job? = null
    var generation = 0
    var pickGeneration = 0
    /** True only when the user tapped Cancel on the download itself;
     *  leaving Glass Stage mid-download is not a refusal. */
    var downloadCancelExplicit = false
    var scale by mutableFloatStateOf(1f)
    var offsetX by mutableFloatStateOf(0f)
    var offsetY by mutableFloatStateOf(0f)
}

internal const val GLASS_STAGE_FALLBACK_NOTICE_KEY = "depth_fallback_notice_photo_id"

internal fun shouldShowGlassStageFallbackNotice(
    photoId: String?,
    shownFor: String?,
    acknowledgedFor: String?,
): Boolean = photoId != null && photoId != shownFor && photoId != acknowledgedFor

internal fun acknowledgeGlassStageFallbackNotice(context: Context, photo: GlassStagePhoto) {
    val photoId = photo.id ?: return
    photo.fallbackNoticeShownFor = photoId
    context.getSharedPreferences("glass_stage", Context.MODE_PRIVATE)
        .edit().putString(GLASS_STAGE_FALLBACK_NOTICE_KEY, photoId).apply()
}

