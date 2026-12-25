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
internal const val GLASS_ART_CACHE_EXTRA = "lilybloom_glass_stage_art"

internal fun glassArtCacheKeyExtra(px: Int): String = "glass_stage:$px"

/**
 * A Glass Stage artwork request at [px], cached under Glass Stage's own
 * key. The player's entry may stand in as a read-only placeholder, so
 * entering never blurs, but neither surface writes the other's entry.
 */
@Composable
private fun rememberGlassArtRequest(
    url: String?,
    px: Int,
    playerPlaceholder: Boolean = false,
): ImageRequest {
    val context = LocalContext.current
    return remember(context, url, px, playerPlaceholder) {
        ImageRequest.Builder(context)
            .data(url)
            .size(px)
            .memoryCacheKeyExtra(GLASS_ART_CACHE_EXTRA, glassArtCacheKeyExtra(px))
            .apply {
                if (playerPlaceholder && url != null) {
                    placeholderMemoryCacheKey(
                        MemoryCache.Key(
                            url,
                            mapOf(
                                PLAYER_ART_MEMORY_CACHE_KEY_EXTRA to
                                    PLAYER_ART_PX.toString(),
                            ),
                        ),
                    )
                }
            }
            .build()
    }
}

@Composable
private fun rememberGlassCoverRequest(song: Song): ImageRequest =
    rememberGlassArtRequest(song.artworkAt(PLAYER_ART_PX), PLAYER_ART_PX, true)

/**
 * Glass Stage's local UI state, retained by the host while Portrait is
 * up. Nothing here is shared with the portrait player.
 */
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
): Long {
    // Invert lyricWordPositionMs: word = position - offset + lead.
    val activationPositionMs = nextActivationMs + lyricsOffsetMs - LYRIC_WORD_LEAD_MS
    return (activationPositionMs - positionMs - windowMs).coerceAtLeast(0L)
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
        val sub = listOfNotNull(
            subLine?.text?.takeIf { it.isNotBlank() && it != line.text },
            subLine?.background?.text?.takeIf {
                it.isNotBlank() && it != line.background?.text
            },
        ).joinToString("\n").takeIf { it.isNotBlank() }
        line to sub
    }.filter { it.first.text.isNotBlank() }
}

/** Tap-to-seek target: highlight reads position minus offset, so seek adds it back. */
internal fun glassLyricSeekFraction(timeMs: Long, offsetMs: Int, durationMs: Long): Float =
    if (durationMs <= 0L) {
        0f
    } else {
        ((timeMs + offsetMs).coerceAtLeast(0L).toFloat() / durationMs).coerceIn(0f, 1f)
    }

/** One style for measuring and rendering the active line, Bold included. */
internal fun glassCurrentLyricStyle(base: TextStyle): TextStyle = base.copy(
    lineHeight = 27.sp,
    fontWeight = FontWeight.Bold,
    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
)

internal enum class GlassStageStage { Display, Setup, Framing, Active }
private enum class GlassStageStyle { Default, Liquid, DarkLiquid }
private enum class GlassStageSource { Cover, Photo }
private enum class GlassStageMode { Portrait, Classic, GlassStage }
internal enum class GlassStagePanelTab { Lyrics, UpNext }
private enum class GlassStageDepthState { Idle, Loading, Success, Failed, Cancelled }

private tailrec fun Context.findGlassStageActivity(): Activity? = when (this) {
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

private class GlassStagePhoto {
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

@Composable
fun GlassStageHost(
    snapshot: SurfacePlaybackSnapshot,
    lyrics: List<LyricLine>?,
    lyricsChecked: Boolean = true,
    lyricsIdentity: String? = null,
    commands: PlaybackCommands,
    uiState: GlassStageUiState,
    onClose: () -> Unit,
    onClassic: () -> Unit = onClose,
    startActive: Boolean = false,
) {
    val song = snapshot.song
    val queue = snapshot.queue
    val queueIndex = snapshot.queueIndex
    val isPlaying = snapshot.isPlaying
    val position = snapshot.position
    val durationMs = snapshot.durationMs
    val liked = snapshot.liked
    val isVideo = song.isVideo
    val versionPending = snapshot.version.pending
    val versionChecking = snapshot.version.checking
    val pendingIsVideo = snapshot.version.pendingIsVideo
    val videoBuffering = snapshot.version.buffering
    val bufferedPercentage = snapshot.version.bufferedPercentage
    val onPlayPause = commands.playPause
    val onNext = commands.next
    val onPrevious = commands.previous
    val onSeekFraction = commands.seekFraction
    val onJumpTo = commands.jumpTo
    DisposableEffect(uiState) {
        onDispose { uiState.onSurfaceDisposed() }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember {
        val current = context.getSharedPreferences("glass_stage", Context.MODE_PRIVATE)
        if (!current.contains("source")) {
            val old = context.getSharedPreferences("glass_card", Context.MODE_PRIVATE)
            if (old.all.isNotEmpty()) {
                val editor = current.edit()
                old.all.forEach { (key, value) ->
                    when (value) {
                        is String -> editor.putString(key, value)
                        is Boolean -> editor.putBoolean(key, value)
                        is Float -> editor.putFloat(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                    }
                }
                editor.apply()
            }
        }
        current
    }
    var stage by remember {
        mutableStateOf(if (startActive) GlassStageStage.Active else GlassStageStage.Display)
    }
    var lastMode by remember { mutableStateOf(
        runCatching { GlassStageMode.valueOf(prefs.getString("last_mode", null) ?: "") }
            .getOrDefault(GlassStageMode.Portrait)) }
    var style = GlassStageStyle.Liquid
    var source by remember { mutableStateOf(
        runCatching { GlassStageSource.valueOf(prefs.getString("source", null) ?: "") }
            .getOrDefault(GlassStageSource.Cover)) }
    var depth by remember { mutableStateOf(prefs.getBoolean("depth", true)) }
    var motion3d by remember { mutableStateOf(prefs.getBoolean("motion3d", true)) }
    var calibrateRequest by remember { mutableStateOf(0) }
    var panelTab by remember(prefs, uiState) {
        if (!uiState.panelTabLoaded) {
            uiState.panelTabLoaded = true
            uiState.panelTabState.value =
                runCatching { GlassStagePanelTab.valueOf(prefs.getString("panel_tab", null) ?: "") }
                    .getOrDefault(GlassStagePanelTab.Lyrics)
        }
        uiState.panelTabState
    }
    var showModeMenu by remember { mutableStateOf(false) }
    var setupSnapshot by remember { mutableStateOf<GlassStagePhoto?>(null) }
    var setupSource by remember { mutableStateOf(GlassStageSource.Cover) }
    var setupDepth by remember { mutableStateOf(true) }
    var setupMotion by remember { mutableStateOf(true) }
    var lyricSubMode by uiState.lyricSubModeState
    var lyricSubLines by uiState.lyricSubLinesState
    var lyricSubLoading by uiState.lyricSubLoadingState
    // Which lyric document the sub state belongs to; render gates on it, so
    // a previous song's romanization can never draw under this song's lines.
    var lyricSubFor by uiState.lyricSubForState
    var lyricSubJob by uiState.lyricSubJobState
    var depthModelReady by remember { mutableStateOf(false) }
    var showModelConfirm by remember { mutableStateOf(false) }
    val photo = remember { GlassStagePhoto().apply {
        id = prefs.getString("photo_id", null)
        scale = prefs.getFloat("photo_scale", 1f)
        offsetX = prefs.getFloat("photo_offset_x", 0f)
        offsetY = prefs.getFloat("photo_offset_y", 0f)
    } }
    val photoBitmap = photo.bitmap
    style = if (remember(photoBitmap) {
            photoBitmap?.let { photoLuminance(it, rightRegion = true) > 0.72f } == true
        }) {
        GlassStageStyle.DarkLiquid
    } else {
        GlassStageStyle.Liquid
    }
    LaunchedEffect(lastMode, source, depth, motion3d, panelTab) {
        prefs.edit().putString("last_mode", lastMode.name).putString("source", source.name)
            .putBoolean("depth", depth).putBoolean("motion3d", motion3d)
            .putString("panel_tab", panelTab.name).apply()
    }
    fun translationTarget(): String {
        val configured = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales()
            .get(0)?.toLanguageTag()?.takeIf { it.isNotBlank() }
            ?: java.util.Locale.getDefault().toLanguageTag()
        return AppSettings.translationLanguage.value.ifBlank {
            if (LocaleTags.isChineseTag(configured)) LocaleTags.translationWireTarget(configured)
            else java.util.Locale.forLanguageTag(configured).language.ifBlank { "en" }
        }
    }
    var lyricSubGeneration by uiState.lyricSubGenerationState
    // Document identity only: swapping Audio/Video keeps the same lyrics,
    // so romanization/translation must not reset with it. Computed during
    // composition so the render gate below never waits on an effect pass.
    val lyricIdentity = lyricsIdentity
    LaunchedEffect(lyricIdentity) {
        if (lyricSubFor != null && lyricSubFor != lyricIdentity) {
            lyricSubGeneration++
            lyricSubJob?.cancel()
            lyricSubMode = null; lyricSubLines = null; lyricSubLoading = false
            lyricSubFor = null
        }
    }
    // Sub state draws only for the document it was made from.
    val shownSubLines = lyricSubLines.takeIf { lyricSubFor == lyricIdentity }
    val shownSubMode = lyricSubMode.takeIf { lyricSubFor == lyricIdentity }
    val shownSubLoading = lyricSubLoading && lyricSubFor == lyricIdentity
    fun toggleLyricSub(mode: String) {
        val sourceLines = lyrics.orEmpty()
        val identity = lyricIdentity ?: return
        if (sourceLines.isEmpty()) return
        if (lyricSubMode == mode && lyricSubFor == identity) {
            lyricSubJob?.cancel(); lyricSubMode = null; lyricSubLines = null
            lyricSubLoading = false; lyricSubFor = null; return
        }
        lyricSubMode = mode; lyricSubLines = null; lyricSubLoading = true
        lyricSubFor = identity
        lyricSubJob?.cancel()
        val generation = ++lyricSubGeneration
        lyricSubJob = scope.launch {
            val target = translationTarget()
            val result = when (mode) {
                "roman" -> (LyricsTranslation.romanize(identity, sourceLines, target)
                    as? LyricsTranslation.RomanizationResult.Romanized)?.lines
                else -> (LyricsTranslation.translate(identity, sourceLines, target)
                    as? LyricsTranslation.Result.Translated)?.lines
            }
            if (lyricSubMode == mode && generation == lyricSubGeneration &&
                lyricSubFor == identity
            ) {
                lyricSubLines = result; lyricSubLoading = false
                if (result == null) {
                    lyricSubMode = null; lyricSubFor = null
                    Toast.makeText(
                        context,
                        R.string.glass_stage_lyrics_sub_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            } else if (generation == lyricSubGeneration) {
                lyricSubLoading = false
            }
        }
    }

    fun photoCacheKey(target: GlassStagePhoto): String {
        // Legacy photos predate the stored id; mint one once. The id is
        // persisted with the photo, so the key survives the JPEG
        // re-encode and the cutout cache hits after a restart.
        val existing = target.id
        if (existing != null) return existing
        val minted = UUID.randomUUID().toString().replace("-", "")
        target.id = minted
        return minted
    }
    fun startDepth(target: GlassStagePhoto) {
        val bitmap = target.bitmap ?: return
        target.job?.cancel()
        target.downloadJob?.cancel()
        val generation = ++target.generation
        target.depthState = GlassStageDepthState.Loading
        target.progress = 0f
        target.modelNotice = null
        target.job = scope.launch {
            val ticker = launch {
                while (isActive && target.progress < 0.92f) {
                    delay(160)
                    target.progress = (target.progress + 0.04f).coerceAtMost(0.92f)
                }
            }
            try {
                val dir = File(context.cacheDir, "glass-stage").apply { mkdirs() }
                val key = photoCacheKey(target)
                // v11: alpha sanitation, near-strong hole seed and the
                // thresholded blur fill change the background; a v10
                // background (the grey tile texture) must not be reused.
                val personFile = File(dir, "$key-v11-person.png")
                val miganBackgroundFile = File(dir, "$key-v11-migan-background.png")
                val blurBackgroundFile = File(dir, "$key-v11-blur-background.png")
                val boundsFile = File(dir, "$key-v11-bounds.txt")
                withContext(Dispatchers.IO) { pruneGlassStageCache(dir, key) }
                suspend fun readCached(backgroundFile: File): PosterSubjectCutout? =
                    withContext(Dispatchers.IO) {
                        if (!personFile.exists() || !backgroundFile.exists() ||
                            !boundsFile.exists()
                        ) {
                            return@withContext null
                        }
                        val parts = runCatching {
                            boundsFile.readText().split(",").map { it.toFloat() }
                        }.getOrNull()
                        val person = BitmapFactory.decodeFile(personFile.path)
                        val background = BitmapFactory.decodeFile(backgroundFile.path)
                        if (parts?.size == 4 && person != null && background != null &&
                            background.width == bitmap.width &&
                            background.height == bitmap.height
                        ) {
                            PosterSubjectCutout(
                                person,
                                com.lilybloom.music.ui.poster.PosterSubjectBounds(
                                    parts[0], parts[1], parts[2], parts[3],
                                ),
                                background,
                            )
                        } else {
                            null
                        }
                    }
                val cachedMigan = readCached(miganBackgroundFile)
                if (cachedMigan != null) {
                    if (generation != target.generation || !isActive) return@launch
                    target.cutout = cachedMigan
                    target.progress = 1f
                    target.depthState = GlassStageDepthState.Success
                    return@launch
                }
                // No download without the confirmation popup. Until the
                // bundle is on device the photo stays static: no depth,
                // no 3D layers.
                val bundleReady = OrmbgSegmenter.isModelReady(context) &&
                    MiGanInpainter.isModelReady(context)
                depthModelReady = bundleReady
                if (!bundleReady || MiGanInpainter.isSessionDisabled()) {
                    // A blur-fill background from an earlier fallback is
                    // still a working depth layer; read it instead of
                    // writing it every time and never using it. When the
                    // models are ready this is skipped so MI-GAN can
                    // replace the blur fill.
                    val cachedBlur = readCached(blurBackgroundFile)
                    if (cachedBlur != null) {
                        if (generation != target.generation || !isActive) {
                            return@launch
                        }
                        target.cutout = cachedBlur
                        target.progress = 1f
                        target.depthState = GlassStageDepthState.Success
                        return@launch
                    }
                }
                if (!bundleReady) {
                    if (generation != target.generation || !isActive) return@launch
                    target.depthState = GlassStageDepthState.Idle
                    target.progress = 0f
                    // Depth only affects the photo source; never prompt
                    // for a download while the cover is showing.
                    if (source == GlassStageSource.Photo) {
                        showModelConfirm = true
                    }
                    return@launch
                }
                if (generation != target.generation || !isActive) return@launch
                var usedModel = false
                val cleaner: (suspend (Bitmap, Bitmap) -> Bitmap?)? =
                    if (!MiGanInpainter.isSessionDisabled()) {
                    { photo, subject ->
                        MiGanInpainter.inpaint(context, photo, subject).also { cleaned ->
                            usedModel = cleaned != null
                            if (cleaned == null) {
                                // Depth stays on with the blur fill;
                                // the old notice claimed a static photo.
                                target.modelNotice =
                                    R.string.glass_stage_depth_blur_fallback
                            }
                        }
                    }
                    } else {
                        null
                    }
                val subject = if (!OrmbgSegmenter.isSessionDisabled()) {
                    runCatching { OrmbgSegmenter.segment(context, bitmap) }.getOrNull()
                } else {
                    null
                }
                if (generation != target.generation || !isActive) return@launch
                val result = runCatching {
                    cutOutPerson(bitmap, cleaner, precomputedSubject = subject)
                }.getOrNull()
                if (generation != target.generation || !isActive) return@launch
                if (result != null) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            writeFileAtomically(personFile) {
                                result.person.compress(Bitmap.CompressFormat.PNG, 100, it)
                            }
                            val backgroundFile = if (usedModel) {
                                miganBackgroundFile
                            } else {
                                blurBackgroundFile
                            }
                            if (result.background == null) {
                                miganBackgroundFile.delete()
                                blurBackgroundFile.delete()
                            } else {
                                val stale = if (usedModel) {
                                    blurBackgroundFile
                                } else {
                                    miganBackgroundFile
                                }
                                stale.delete()
                                writeFileAtomically(backgroundFile) {
                                    result.background.compress(
                                        Bitmap.CompressFormat.PNG, 100, it,
                                    )
                                }
                            }
                            val b = result.bounds
                            // Bounds last: readCached requires it, so it
                            // is the commit marker for the whole set.
                            writeFileAtomically(boundsFile) {
                                it.write(
                                    "${b.left},${b.top},${b.right},${b.bottom}"
                                        .toByteArray(),
                                )
                            }
                            pruneGlassStageCache(dir, key)
                        }
                    }
                }
                if (generation != target.generation || !isActive) return@launch
                target.cutout = result
                if (result != null) {
                    if (!usedModel && result.background != null &&
                        target.modelNotice == null
                    ) {
                        target.modelNotice =
                            R.string.glass_stage_depth_blur_fallback
                    }
                    target.progress = 1f
                    target.depthState = GlassStageDepthState.Success
                } else {
                    target.progress = 0f
                    target.depthState = GlassStageDepthState.Failed
                }
            } finally {
                ticker.cancel()
                target.modelDownloading = false
                target.downloadJob = null
                if (generation == target.generation &&
                    target.depthState == GlassStageDepthState.Loading) {
                    target.depthState = GlassStageDepthState.Cancelled
                    target.progress = 0f
                }
            }
        }
    }
    fun skipDepth(target: GlassStagePhoto) {
        target.generation++
        target.downloadJob?.cancel()
        target.modelDownloading = false
        target.job?.cancel()
        target.job = null
        target.depthState = GlassStageDepthState.Cancelled
        target.progress = 0f
        target.cutout = null
    }
    fun downloadDepthModel() {
        // Settings entry still asks first; nothing downloads unconfirmed.
        if (!photo.modelDownloading) showModelConfirm = true
    }
    fun declineModelConfirm() {
        showModelConfirm = false
        prefs.edit().putBoolean("depth_models_declined", true).apply()
        // Cancel means static photo only: no depth effect. Motion 3D
        // stays as set: it needs no models for the cover source, and
        // glassStageMotionEnabled already holds it for a photo
        // without depth layers.
        depth = false
        skipDepth(photo)
    }
    fun confirmModelDownload() {
        showModelConfirm = false
        if (photo.modelDownloading) return
        prefs.edit().putBoolean("depth_models_declined", false).apply()
        photo.modelNotice = null
        photo.downloadCancelExplicit = false
        photo.modelDownloading = true
        photo.modelDownloaded = 0L
        val download = scope.async {
            // One bundle, one progress bar: ormbg then MI-GAN.
            val ormbgReady = OrmbgSegmenter.download(context) { downloaded, _ ->
                photo.modelDownloaded = downloaded
            }
            if (!ormbgReady) {
                false
            } else {
                MiGanInpainter.download(context) { downloaded, _ ->
                    photo.modelDownloaded = OrmbgSegmenter.MODEL_BYTES + downloaded
                }
            }
        }
        photo.downloadJob = download
        scope.launch {
            var cancelled = false
            val ready = try {
                download.await()
            } catch (e: CancellationException) {
                cancelled = true
                false
            } catch (e: Throwable) {
                false
            } finally {
                photo.modelDownloading = false
                photo.downloadJob = null
            }
            depthModelReady = ready
            if (ready) {
                depth = true
                if (source == GlassStageSource.Photo && photo.bitmap != null) {
                    startDepth(photo)
                }
            } else if (cancelled && photo.downloadCancelExplicit) {
                // Only the Cancel button is a refusal. Leaving Glass
                // Stage cancels this scope too, and that used to be
                // stored as declining the download forever.
                prefs.edit().putBoolean("depth_models_declined", true).apply()
                depth = false
                skipDepth(photo)
                photo.modelNotice = R.string.glass_stage_depth_model_cancelled
            } else if (cancelled) {
                // Scope left mid-download: no refusal, no state change;
                // the popup can ask again next entry.
                photo.modelDownloading = false
                photo.downloadJob = null
            } else {
                photo.modelNotice = R.string.glass_stage_depth_model_fallback
            }
        }
    }
    fun cancelDepthModelDownload(explicit: Boolean = true) {
        photo.downloadCancelExplicit = explicit
        photo.downloadJob?.cancel()
    }
    LaunchedEffect(stage, photo.modelDownloading) {
        if (!photo.modelDownloading) {
            val ready = OrmbgSegmenter.isModelReady(context) &&
                MiGanInpainter.isModelReady(context)
            depthModelReady = ready
            // Entering Glass Stage asks once before any download, and
            // only for the photo source depth actually affects.
            if (stage == GlassStageStage.Active && !ready && depth &&
                source == GlassStageSource.Photo &&
                !prefs.getBoolean("depth_models_declined", false)
            ) {
                showModelConfirm = true
            }
        }
    }
    // Serialized: overlapping persists used to write the same file
    // concurrently and could leave a torn JPEG behind.
    val persistMutex = remember { Mutex() }
    fun persistPhoto(target: GlassStagePhoto = photo) {
        val bitmap = target.bitmap ?: return
        // Capture now: reading scale/offset inside the IO launch raced
        // with whatever the user did next.
        val id = photoCacheKey(target)
        val scale = target.scale
        val offsetX = target.offsetX
        val offsetY = target.offsetY
        scope.launch(Dispatchers.IO) {
            persistMutex.withLock {
                runCatching {
                    val file = File(context.filesDir, "glass-stage-photo.jpg")
                    writeFileAtomically(file) {
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)
                    }
                    prefs.edit().putString("photo_path", file.absolutePath)
                        .putString("photo_id", id)
                        .putFloat("photo_scale", scale)
                        .putFloat("photo_offset_x", offsetX)
                        .putFloat("photo_offset_y", offsetY).apply()
                }
            }
        }
    }
    fun deletePersistedPhoto() {
        prefs.edit().remove("photo_path").remove("photo_id").apply()
        scope.launch(Dispatchers.IO) {
            persistMutex.withLock {
                runCatching {
                    File(context.filesDir, "glass-stage-photo.jpg").delete()
                }
            }
        }
    }
    fun openSetup() {
        setupSource = source; setupDepth = depth; setupMotion = motion3d
        setupSnapshot = GlassStagePhoto().apply {
            bitmap = photo.bitmap; cutout = photo.cutout; id = photo.id
            depthState = photo.depthState; progress = photo.progress
            scale = photo.scale; offsetX = photo.offsetX; offsetY = photo.offsetY
        }
        stage = GlassStageStage.Setup
    }
    fun cancelSetup() {
        // Invalidate and stop any processing for the unapplied photo
        // first: its result used to land on the restored old photo.
        photo.generation++
        photo.pickGeneration++
        photo.job?.cancel()
        photo.job = null
        source = setupSource; depth = setupDepth; motion3d = setupMotion
        val saved = setupSnapshot
        var restartDepth = false
        if (saved != null) {
            photo.bitmap = saved.bitmap; photo.cutout = saved.cutout
            photo.id = saved.id
            // A snapshot taken mid-processing has no job anymore.
            val wasProcessing =
                saved.depthState == GlassStageDepthState.Loading &&
                    saved.bitmap != null && saved.cutout == null
            restartDepth = wasProcessing
            photo.depthState = if (wasProcessing) {
                GlassStageDepthState.Cancelled
            } else {
                saved.depthState
            }
            photo.progress = if (wasProcessing) 0f else saved.progress
            photo.scale = saved.scale; photo.offsetX = saved.offsetX
            photo.offsetY = saved.offsetY
            if (saved.bitmap != null) {
                persistPhoto(photo)
            } else {
                // Nothing was applied, so nothing may stay persisted:
                // a picked-then-cancelled photo used to reappear.
                deletePersistedPhoto()
            }
        }
        setupSnapshot = null
        stage = GlassStageStage.Active
        if (restartDepth && depth && source == GlassStageSource.Photo) {
            startDepth(photo)
        }
    }
    fun pickInto(target: GlassStagePhoto, uri: android.net.Uri?) {
        if (uri == null) return
        // Load first, disturb nothing yet: cancelling the old job and
        // bumping the generation before the new photo was known to
        // decode left the spinner stuck when loading failed.
        val pick = ++target.pickGeneration
        scope.launch {
            val bitmap = loadPosterPhoto(context, uri, 2048)
            if (pick != target.pickGeneration) return@launch
            if (bitmap == null) {
                target.modelNotice = R.string.glass_stage_photo_load_failed
                return@launch
            }
            target.generation++
            target.job?.cancel()
            target.job = null
            target.bitmap = bitmap
            target.id = UUID.randomUUID().toString().replace("-", "")
            target.cutout = null
            target.depthState = GlassStageDepthState.Idle
            target.progress = 0f
            target.scale = 1f
            target.offsetX = 0f
            target.offsetY = 0f
            source = GlassStageSource.Photo
            // Persisted on Apply, not here: a cancelled pick must not
            // become the stored photo.
            stage = GlassStageStage.Framing
        }
    }
    val pickPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { pickInto(photo, it) }
    fun launchPicker() {
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    LaunchedEffect(Unit) {
        if (photo.bitmap == null) {
            val path = prefs.getString("photo_path", null)
            val bitmap = withContext(Dispatchers.IO) {
                path?.let { BitmapFactory.decodeFile(it) }
            }
            if (bitmap != null && photo.bitmap == null) {
                photo.bitmap = bitmap
                if (depth && source == GlassStageSource.Photo) startDepth(photo)
            }
        }
    }

    val activity = remember(context) { context.findGlassStageActivity() }
    val originalOrientation = remember(activity) { activity?.requestedOrientation }
    var exiting by remember { mutableStateOf(false) }
    fun forceOrientation(landscape: Boolean) {
        activity?.requestedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }
    fun exitToPortrait() {
        lastMode = GlassStageMode.Portrait
        // Persist before unmount, or the next expand reopens Glass Stage.
        prefs.edit().putString("last_mode", GlassStageMode.Portrait.name).apply()
        exiting = true
        forceOrientation(landscape = false)
        onClose()
    }
    fun classicLandscape() {
        lastMode = GlassStageMode.Classic
        prefs.edit().putString("last_mode", GlassStageMode.Classic.name).apply()
        exiting = true
        forceOrientation(landscape = true)
        onClassic()
    }
    DisposableEffect(stage) {
        if (stage != GlassStageStage.Display) forceOrientation(landscape = true)
        onDispose { }
    }
    val hostView = LocalView.current
    DisposableEffect(activity, hostView, stage) {
        // The player lives in a bottom-sheet dialog window; hiding only the
        // activity bars leaves that window's status bar visible.
        val windows = listOfNotNull(
            activity?.window,
            (hostView.parent as? DialogWindowProvider)?.window,
        ).distinct()
        val controllers = windows.map {
            WindowCompat.getInsetsController(it, it.decorView).apply {
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            controllers.forEach { it.show(WindowInsetsCompat.Type.systemBars()) }
        }
    }
    DisposableEffect(activity) {
        onDispose {
            if (!exiting) {
                originalOrientation?.let { activity?.requestedOrientation = it }
            }
        }
    }

    BackHandler {
        // Popup and menu close first; Back never exits past them.
        when (glassStageBackAction(
            showModeMenu = showModeMenu,
            showModelConfirm = showModelConfirm,
            modelDownloading = photo.modelDownloading,
            hasModelNotice = photo.modelNotice != null,
            stage = stage,
        )) {
            // Dismiss only: declining is the Cancel button's meaning.
            GlassStageBackAction.DismissModelConfirm -> showModelConfirm = false
            // Back stops the download without refusing it for good.
            GlassStageBackAction.CancelModelDownload ->
                cancelDepthModelDownload(explicit = false)
            GlassStageBackAction.DismissModelNotice -> photo.modelNotice = null
            GlassStageBackAction.CloseModeMenu -> showModeMenu = false
            GlassStageBackAction.CancelSetup -> cancelSetup()
            GlassStageBackAction.ReturnToSetup -> stage = GlassStageStage.Setup
            GlassStageBackAction.Exit -> exitToPortrait()
        }
    }

    val positionState = rememberUpdatedState(position)
    val stableQueue = remember(queue) { queue }
    val stableLyrics = remember(lyrics) { lyrics }
    val playPauseState = rememberUpdatedState(onPlayPause)
    val nextState = rememberUpdatedState(onNext)
    val previousState = rememberUpdatedState(onPrevious)
    val seekState = rememberUpdatedState(onSeekFraction)
    val jumpState = rememberUpdatedState(onJumpTo)
    val likeState = rememberUpdatedState { commands.toggleLike(song) }
    val selectAudioState = rememberUpdatedState {
        commands.selectVersion(PlayerSurface.GlassStage, song, false)
    }
    val selectVideoState = rememberUpdatedState {
        commands.selectVersion(PlayerSurface.GlassStage, song, true)
    }
    val stablePlayPause = remember { { playPauseState.value() } }
    val stableNext = remember { { nextState.value() } }
    val stablePrevious = remember { { previousState.value() } }
    val stableSeek = remember { { fraction: Float -> seekState.value(fraction) } }
    val stableJump = remember { { index: Int -> jumpState.value(index) } }
    val stableLike = remember { { likeState.value() } }
    val stableSelectAudio = remember { { selectAudioState.value() } }
    val stableSelectVideo = remember { { selectVideoState.value() } }
    val sheetBackdrop = rememberLayerBackdrop()
    val coverRequest = rememberGlassCoverRequest(song)
    var coverReadyUrl by uiState.coverReadyUrlState
    val coverReady = coverReadyUrl?.takeIf { it == song.artworkAt(PLAYER_ART_PX) }
    val visualPolicy = rememberVisualPerformancePolicy()
    if (stage != GlassStageStage.Active) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Box(
                Modifier.fillMaxSize().layerBackdrop(
                    sheetBackdrop,
                    listOf(stage, source, song.videoId, photo.bitmap,
                        visualPolicy.fullscreenBlurScale, coverReady),
                ),
            ) {
                val sheetBitmap = if (source == GlassStageSource.Photo) photo.bitmap else null
                if (sheetBitmap != null) {
                    Image(sheetBitmap.asImageBitmap(), null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur((28f * visualPolicy.fullscreenBlurScale).dp))
                } else {
                    AsyncImage(coverRequest, null, contentScale = ContentScale.Crop,
                        onSuccess = { coverReadyUrl = song.artworkAt(PLAYER_ART_PX) },
                        modifier = Modifier.fillMaxSize().blur((28f * visualPolicy.fullscreenBlurScale).dp))
                }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            }
            CompositionLocalProvider(LocalAppBackdrop provides sheetBackdrop, LocalLiquidGlassStaticCache provides true) {
    when (stage) {
        GlassStageStage.Display -> {
            GlassStageDisplaySheet(
                song = song,
                selectedMode = lastMode,
                onUpright = { exitToPortrait() },
                onClassic = { classicLandscape() },
                onGlassStage = {
                    lastMode = GlassStageMode.GlassStage
                    prefs.edit().putString("last_mode", GlassStageMode.GlassStage.name).apply()
                    stage = GlassStageStage.Active
                },
                onDismiss = { exitToPortrait() },
            )
        }
        GlassStageStage.Setup -> {
            GlassStageSetup(
                source = source,
                depth = depth,
                motion3d = motion3d,
                photo = photo,
                onApply = { newSource, newDepth, newMotion, calibrate ->
                    source = newSource; depth = newDepth; motion3d = newMotion
                    if (calibrate) calibrateRequest++
                    setupSnapshot = null
                    if (photo.bitmap == null) {
                        photo.id = null
                        deletePersistedPhoto()
                    } else {
                        persistPhoto(photo)
                    }
                    if (newDepth && newSource == GlassStageSource.Photo &&
                        photo.bitmap != null && photo.cutout == null
                    ) {
                        startDepth(photo)
                    }
                    stage = GlassStageStage.Active
                },
                onPickPhoto = { launchPicker() },
                onEditFraming = { stage = GlassStageStage.Framing },
                onSkipDepth = { skipDepth(photo) },
                depthModelReady = depthModelReady,
                onDownloadModel = { downloadDepthModel() },
                onRemovePhoto = {
                    skipDepth(photo)
                    photo.bitmap = null
                    photo.id = null
                    photo.cutout = null
                },
                onCancel = { cancelSetup() },
            )
        }
        GlassStageStage.Framing -> {
            GlassStageFraming(
                photo = photo,
                onCancel = { stage = GlassStageStage.Setup },
                onDone = { scale, offsetX, offsetY ->
                    photo.scale = scale; photo.offsetX = offsetX; photo.offsetY = offsetY
                    // No persist yet: Setup can still be cancelled, and
                    // Apply is what stores the photo and its framing.
                    if (depth && photo.bitmap != null && photo.cutout == null) {
                        startDepth(photo)
                    }
                    stage = GlassStageStage.Setup
                },
            )
        }
        GlassStageStage.Active -> Unit
    }
            GlassStageDepthModelOverlay(
                photo, showModelConfirm,
                ::confirmModelDownload, ::declineModelConfirm,
                { cancelDepthModelDownload() },
            )
            }
        }
        return
    }

    // Photo without depth layers stays static even if the motion
    // preference is on; the preference itself is kept for the cover
    // source and for when the models arrive.
    val tilt = rememberGlassStageTilt(
        glassStageMotionEnabled(
            motion3d = motion3d,
            photoSource = source == GlassStageSource.Photo,
            modelReady = depthModelReady,
            hasCutout = photo.cutout?.background != null,
        ),
        calibrateRequest,
    )
    val backdrop = rememberLayerBackdrop()
    val usePhoto = source == GlassStageSource.Photo && photo.bitmap != null
    val depthOn = usePhoto && depth && photo.cutout?.background != null

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier.fillMaxSize().layerBackdrop(
                backdrop,
                listOf(
                    song.artworkAt(PLAYER_ART_PX), usePhoto, depthOn, photo.bitmap,
                    photo.cutout?.background, photo.scale, photo.offsetX, photo.offsetY,
                    visualPolicy.fullscreenBlurScale, coverReady,
                ),
            ),
        ) {
            GlassStageBase(song, photo, usePhoto, depthOn, tilt) { coverReadyUrl = song.artworkAt(PLAYER_ART_PX) }
        }
        CompositionLocalProvider(LocalAppBackdrop provides backdrop, LocalLiquidGlassStaticCache provides true) {
            BoxWithConstraints(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                    .padding(start = 54.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
            ) {
                // Breakpoints from the width left after insets and padding.
                val layout = glassStageLayout(maxWidth.value)
                val cardWidth = layout.cardWidth.dp
                val panelWidth = layout.panelWidth.dp
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(layout.gap.dp),
                ) {
                    GlassStageSongCard(
                        song, style, isPlaying, positionState, durationMs,
                        stablePlayPause, stableNext, stablePrevious, stableSeek,
                        liked, stableLike, isVideo, stableSelectAudio, stableSelectVideo,
                        versionPending, versionChecking, pendingIsVideo,
                        videoBuffering, bufferedPercentage,
                        uiState = uiState,
                        onModeMenu = { showModeMenu = true },
                        modifier = Modifier.width(cardWidth).fillMaxHeight().graphicsLayer {
                            rotationY = 11f + tilt.value.x * 3.52f
                            rotationX = -tilt.value.y * 3.08f
                            translationX = tilt.value.x * 14.3f
                            translationY = tilt.value.y * 11f
                            cameraDistance = 12f * density
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    GlassStagePanel(
                        stableQueue, queueIndex, stableLyrics, shownSubLines, positionState,
                        durationMs, isPlaying, lyricsChecked,
                        stableJump, stableSeek, style, panelTab,
                        { panelTab = it },
                        shownSubMode, shownSubLoading, ::toggleLyricSub,
                        onSettings = { openSetup() },
                        modifier = Modifier.width(panelWidth).fillMaxHeight().graphicsLayer {
                            rotationY = -11f + tilt.value.x * 3.96f
                            rotationX = -tilt.value.y * 3.3f
                            translationX = tilt.value.x * 15.4f
                            translationY = tilt.value.y * 11.55f
                            cameraDistance = 12f * density
                        },
                    )
                }
            }
            // 48 dp touch target around the same visual pill.
            Box(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(16.dp)
                    .heightIn(min = 48.dp).clip(RoundedCornerShape(50))
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .clickable { exitToPortrait() },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.glassStageSurface(style, RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ExitToApp,
                        stringResource(R.string.glass_stage_exit),
                        tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            if (showModeMenu) {
                GlassStageDisplaySheet(
                    song = song,
                    selectedMode = GlassStageMode.GlassStage,
                    onUpright = { showModeMenu = false; exitToPortrait() },
                    onClassic = { showModeMenu = false; classicLandscape() },
                    onGlassStage = { showModeMenu = false },
                    onDismiss = { showModeMenu = false },
                )
            }
            GlassStageDepthModelOverlay(
                photo, showModelConfirm,
                ::confirmModelDownload, ::declineModelConfirm,
                { cancelDepthModelDownload() },
            )
        }
    }
}

/** Elegant one-time model download and honest fallback notice. */
@Composable
private fun GlassStageDepthModelOverlay(
    photo: GlassStagePhoto,
    showConfirm: Boolean,
    onConfirmDownload: () -> Unit,
    onDeclineDownload: () -> Unit,
    onCancelDownload: () -> Unit,
) {
    val notice = photo.modelNotice
    if (!showConfirm && !photo.modelDownloading && notice == null) return
    val ink = glassStageSheetInk()
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth(0.72f)
                .glassStageSheet(RoundedCornerShape(28.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showConfirm && !photo.modelDownloading) {
                Text(
                    stringResource(R.string.glass_stage_depth_model_confirm_title),
                    color = ink,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Text(
                    stringResource(R.string.glass_stage_depth_model_confirm_body),
                    color = ink.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Text(
                    "ORMBG \u00b7 Apache-2.0 \u00b7 MI-GAN \u00b7 MIT",
                    color = ink.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.labelSmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .border(1.dp, ink.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .clickable(onClick = onDeclineDownload)
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                    ) {
                        Text(
                            stringResource(R.string.cancel),
                            color = ink,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(ink)
                            .clickable(onClick = onConfirmDownload)
                            .padding(horizontal = 22.dp, vertical = 14.dp),
                    ) {
                        Text(
                            stringResource(R.string.glass_stage_download_model),
                            color = if (ink == Color.White) Color.Black
                            else MaterialTheme.colorScheme.surface,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            } else if (photo.modelDownloading) {
                val total = OrmbgSegmenter.MODEL_BYTES + MiGanInpainter.MODEL_BYTES
                val downloaded = photo.modelDownloaded.coerceIn(0L, total)
                val percent = (downloaded * 100 / total).toInt()
                Text(
                    stringResource(R.string.glass_stage_depth_model_title),
                    color = ink,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.glass_stage_depth_model_body),
                    color = ink.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                LinearProgressIndicator(
                    progress = { downloaded.toFloat() / total.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = ink,
                    trackColor = ink.copy(alpha = 0.18f),
                )
                Text(
                    stringResource(
                        R.string.glass_stage_depth_model_progress,
                        percent,
                        "%.1f".format(downloaded / 1_000_000f),
                        "%.1f".format(total / 1_000_000f),
                    ),
                    color = ink.copy(alpha = 0.82f),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    "ORMBG \u00b7 Apache-2.0 \u00b7 MI-GAN \u00b7 MIT",
                    color = ink.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.labelSmall,
                )
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .border(1.dp, ink.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .clickable(onClick = onCancelDownload)
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                ) {
                    Text(
                        stringResource(R.string.cancel),
                        color = ink,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else if (notice != null) {
                Text(
                    stringResource(notice),
                    color = ink,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(ink)
                        .clickable { photo.modelNotice = null }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                ) {
                    Text(
                        stringResource(R.string.got_it),
                        color = if (ink == Color.White) Color.Black
                        else MaterialTheme.colorScheme.surface,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberGlassStageTilt(enabled: Boolean, calibrateRequest: Int = 0): State<Offset> {
    val context = LocalContext.current
    val policyState = rememberUpdatedState(rememberVisualPerformancePolicy())
    val foreground = rememberIsForeground()
    val tiltState = remember { mutableStateOf(Offset.Zero) }
    var tilt by tiltState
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
            if (!enabled) tilt = Offset.Zero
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
        var lastWriteMs = 0L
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
                    val value = (delta / 0.2545f).coerceIn(-1f, 1f)
                    return if (kotlin.math.abs(value) < 0.012f) 0f else value
                }
                val target = Offset(
                    axis(roll - (baseRoll ?: roll)) * policyState.value.parallaxScale,
                    axis(pitch - (basePitch ?: pitch)) * policyState.value.parallaxScale,
                )
                // Low-pass smoothing: responsive, no jitter at rest.
                val next = Offset(
                    tilt.x + (target.x - tilt.x) * 0.308f,
                    tilt.y + (target.y - tilt.y) * 0.308f,
                )
                val nowMs = android.os.SystemClock.uptimeMillis()
                if ((kotlin.math.abs(next.x - tilt.x) > 0.002f ||
                    kotlin.math.abs(next.y - tilt.y) > 0.002f) &&
                    nowMs - lastWriteMs >= policyState.value.sensorMinIntervalMs
                ) {
                    lastWriteMs = nowMs
                    tilt = next
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (manager != null && sensor != null) {
            manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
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

/** Mean luminance from a coarse sample, for adaptive contrast only. */
private fun photoLuminance(bitmap: Bitmap, rightRegion: Boolean = false): Float {
    val stepX = (bitmap.width / 32).coerceAtLeast(1)
    val stepY = (bitmap.height / 32).coerceAtLeast(1)
    var total = 0f
    var count = 0
    var y = 0
    val startX = if (rightRegion) (bitmap.width * 0.58f).toInt() else 0
    while (y < bitmap.height) {
        var x = startX
        while (x < bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            total += 0.2126f * android.graphics.Color.red(pixel) / 255f +
                0.7152f * android.graphics.Color.green(pixel) / 255f +
                0.0722f * android.graphics.Color.blue(pixel) / 255f
            count++
            x += stepX
        }
        y += stepY
    }
    return if (count == 0) 0f else total / count
}

/** Landscape photos cover the scene; portrait photos stay whole in the centre. */
private data class FitRect(val left: Float, val top: Float, val width: Float, val height: Float)

private fun isLandscapePhoto(bitmap: Bitmap): Boolean =
    bitmap.width >= bitmap.height * 1.2f

private fun fitRect(bitmap: Bitmap, boxW: Float, boxH: Float): FitRect {
    val scale = if (isLandscapePhoto(bitmap)) {
        maxOf(boxW / bitmap.width, boxH / bitmap.height)
    } else {
        minOf(boxW / bitmap.width, boxH / bitmap.height)
    }
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    return FitRect((boxW - w) / 2f, (boxH - h) / 2f, w, h)
}

/** Gradient alpha on every edge, so the fitted photo blends into the fill. */
private fun Modifier.featherEdges(fraction: Float = 0.14f): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val fx = size.width * fraction
            val fy = size.height * fraction
            // Edge strips only: same pixels, a fraction of the DstIn area.
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = fx,
                ),
                size = androidx.compose.ui.geometry.Size(fx, size.height),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Black, 1f to Color.Transparent,
                    startX = size.width - fx, endX = size.width,
                ),
                topLeft = Offset(size.width - fx, 0f),
                size = androidx.compose.ui.geometry.Size(fx, size.height),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fy,
                ),
                size = androidx.compose.ui.geometry.Size(size.width, fy),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black, 1f to Color.Transparent,
                    startY = size.height - fy, endY = size.height,
                ),
                topLeft = Offset(0f, size.height - fy),
                size = androidx.compose.ui.geometry.Size(size.width, fy),
                blendMode = BlendMode.DstIn,
            )
        }

@Composable
private fun GlassStageBase(
    song: Song,
    photo: GlassStagePhoto,
    usePhoto: Boolean,
    depthOn: Boolean,
    tilt: State<Offset>,
    onCoverLoaded: () -> Unit = {},
) {
    val policy = rememberVisualPerformancePolicy()
    val coverRequest = rememberGlassCoverRequest(song)
    val bitmap = photo.bitmap
    if (!usePhoto || bitmap == null) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            AsyncImage(
                model = coverRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { onCoverLoaded() },
                modifier = Modifier.fillMaxSize().blur((30f * policy.fullscreenBlurScale).dp)
                    .graphicsLayer {
                        scaleX = 1.08f
                        scaleY = 1.08f
                    },
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            val artSize = minOf(maxHeight * 0.78f, maxWidth * 0.40f)
            AsyncImage(
                model = coverRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.Center).offset(x = (-24).dp)
                    .size(artSize).clip(RoundedCornerShape(20.dp))
                    .graphicsLayer {
                        translationX = tilt.value.x * -20.9f
                        translationY = tilt.value.y * -14.3f
                    },
            )
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val dens = LocalDensity.current
        val boxW = with(dens) { maxWidth.toPx() }
        val boxH = with(dens) { maxHeight.toPx() }
        val landscapeCover = isLandscapePhoto(bitmap)
        if (!landscapeCover) {
            // Portrait only: blurred fill covers the leftover sides.
            // Cleaned background when depth is on: the original here
            // leaves a blurred subject ghost around the sharp photo.
            Image(
                bitmap = (if (depthOn) photo.cutout?.background ?: bitmap else bitmap)
                    .asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur((34f * policy.fullscreenBlurScale).dp)
                    .graphicsLayer { scaleX = 1.10f; scaleY = 1.10f },
            )
        }
        val fitted = if (depthOn) photo.cutout?.background ?: bitmap else bitmap
        val base = fitRect(bitmap, boxW, boxH)
        val effectiveScale = if (landscapeCover) maxOf(photo.scale, 1f) else photo.scale
        val rectWidth = base.width * effectiveScale
        val rectHeight = base.height * effectiveScale
        val rawLeft = boxW / 2f - rectWidth / 2f + photo.offsetX * boxW
        val rawTop = boxH / 2f - rectHeight / 2f + photo.offsetY * boxH
        val rect = FitRect(
            left = if (landscapeCover) {
                rawLeft.coerceIn(minOf(0f, boxW - rectWidth), maxOf(0f, boxW - rectWidth))
            } else {
                rawLeft
            },
            top = if (landscapeCover) {
                rawTop.coerceIn(minOf(0f, boxH - rectHeight), maxOf(0f, boxH - rectHeight))
            } else {
                rawTop
            },
            width = rectWidth,
            height = rectHeight,
        )
        // Zoom is a layer transform over the fitted size, so the feather
        // offscreen layer stays viewport-sized instead of growing to 3x.
        Image(
            bitmap = fitted.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .offset { IntOffset(base.left.roundToInt(), base.top.roundToInt()) }
                .requiredSize(with(dens) { base.width.toDp() }, with(dens) { base.height.toDp() })
                .then(if (landscapeCover) Modifier else Modifier.featherEdges(0.08f))
                .graphicsLayer {
                    val zoom = effectiveScale * if (landscapeCover) 1.04f else 1f
                    scaleX = zoom
                    scaleY = zoom
                    translationX = rect.left + rect.width / 2f -
                        (base.left + base.width / 2f) + tilt.value.x * -4.4f
                    translationY = rect.top + rect.height / 2f -
                        (base.top + base.height / 2f) + tilt.value.y * -3.3f
                },
        )
        val cutout = photo.cutout
        if (depthOn && cutout != null) {
            // Subject at its original place and size on the same photo canvas.
            val b = cutout.bounds
            // Same scale about the photo centre as the background, so the
            // subject stays registered over its inpainted hole at rest.
            val baseScale = if (landscapeCover) 1.04f else 1f
            val personLeft = rect.left + rect.width / 2f +
                (b.left * rect.width - rect.width / 2f) * baseScale
            val personTop = rect.top + rect.height / 2f +
                (b.top * rect.height - rect.height / 2f) * baseScale
            Image(
                bitmap = cutout.person.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .offset {
                        IntOffset(personLeft.roundToInt(), personTop.roundToInt())
                    }
                    .requiredSize(
                        with(dens) {
                            (rect.width * (b.right - b.left) * baseScale).toDp()
                        },
                        with(dens) {
                            (rect.height * (b.bottom - b.top) * baseScale).toDp()
                        },
                    )
                    .graphicsLayer {
                        rotationY = tilt.value.x * 3.08f
                        rotationX = -tilt.value.y * 2.64f
                        translationX = tilt.value.x * 13.2f
                        translationY = tilt.value.y * 9.9f
                        cameraDistance = 14f * density
                    },
            )
        }
        val luminance = remember(bitmap) { photoLuminance(bitmap) }
        val brightShare = ((luminance - 0.72f) / 0.23f).coerceIn(0f, 1f)
        val scrimAlpha = 0.18f + brightShare * 0.28f
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = scrimAlpha),
                    0.42f to Color.Black.copy(alpha = scrimAlpha * 0.55f),
                    0.68f to Color.Black.copy(alpha = scrimAlpha * 0.72f),
                    1f to Color.Black.copy(alpha = scrimAlpha),
                ),
            ),
        )
    }
}

@Composable
private fun Modifier.glassStageSurface(style: GlassStageStyle, shape: RoundedCornerShape): Modifier {
    val glassOn = LocalLiquidGlassEnabled.current
    return when {
        style == GlassStageStyle.Liquid && glassOn ->
            liquidGlass(shape, surfaceTint = Color.White.copy(alpha = 0.16f))
        style == GlassStageStyle.DarkLiquid && glassOn ->
            liquidGlass(
                shape,
                surfaceTint = Color.Black.copy(alpha = 0.46f),
                material = GlassMaterial.StrongDark,
            )
        style == GlassStageStyle.DarkLiquid ->
            background(Color.Black.copy(alpha = 0.78f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
        style == GlassStageStyle.Liquid ->
            background(Color.White.copy(alpha = 0.20f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.30f), shape)
        else ->
            background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f), shape)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
    }
}

@Composable
private fun glassStageInk(style: GlassStageStyle): Color =
    if (style == GlassStageStyle.Default) MaterialTheme.colorScheme.onSurface else Color.White

/** Sheet glass follows Appearance; off is flat surface. */
@Composable
private fun Modifier.glassStageSheet(shape: RoundedCornerShape): Modifier {
    val glassOn = LocalLiquidGlassEnabled.current
    return if (glassOn) {
        liquidGlass(shape, surfaceTint = Color.Black.copy(alpha = 0.38f))
    } else {
        background(MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), shape)
    }
}

@Composable
private fun glassStageSheetInk(): Color =
    if (LocalLiquidGlassEnabled.current) Color.White else MaterialTheme.colorScheme.onSurface

/**
 * Isolated artwork media: Audio/Video fetching, loading and rendering live
 * here only. Timer, lyrics, progress, volume and playback state stay outside.
 */
/** Audio/Video choice: 48 dp touch, compact visual label. */
@Composable
private fun GlassStageArtworkOption(
    label: String,
    selected: Boolean,
    ink: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50))
            .semantics(mergeDescendants = true) {
                role = Role.Button
                this.selected = selected
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = ink),
                onClick = onClick,
            )
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = ink, style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.clip(RoundedCornerShape(50))
                .background(if (selected) ink.copy(alpha = 0.22f) else Color.Transparent)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun GlassStageArtwork(
    thumbnailUrl: String?,
    videoId: String,
    isVideo: Boolean,
    shownIsVideo: Boolean,
    versionPending: Boolean,
    versionChecking: Boolean,
    pendingIsVideo: Boolean?,
    videoBuffering: Boolean,
    bufferedPercentage: Int,
    ink: Color,
    style: GlassStageStyle,
    videoControls: Boolean,
    onVideoControlsChange: (Boolean) -> Unit,
    onSelectAudio: () -> Unit,
    onSelectVideo: () -> Unit,
    onModeMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
        Box(
            modifier
                .clip(RoundedCornerShape(18.dp)),
        ) {
            AsyncImage(
                model = rememberGlassArtRequest(thumbnailUrl, 720),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            var videoRendered by remember(videoId) { mutableStateOf(false) }
            val videoUnavailable by MusicVideoEngine.unavailable.collectAsStateWithLifecycle()
            // The picture rule every other surface follows: a held music
            // video shows artwork, never a loading spinner for a frame
            // that is not allowed to come.
            val pictureAllowed = !isVideo || MusicOnlyPlayback.showsPicture(videoId)
            if (isVideo) {
                AndroidMusicVideo(
                    videoId = videoId,
                    fit = false,
                    onRenderedChanged = { videoRendered = it },
                    modifier = Modifier.fillMaxSize(),
                    priority = 2,
                )
                Box(Modifier.fillMaxSize().clickable { onVideoControlsChange(!videoControls) })
            }
            val videoLoading = isVideo && pictureAllowed && !videoRendered &&
                videoId !in videoUnavailable
            if (versionPending || videoLoading) {
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                        if (!versionChecking && (pendingIsVideo == true || videoLoading) &&
                            videoBuffering && bufferedPercentage >= 0
                        ) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "$bufferedPercentage%",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            // 48 dp touch target; the visual disc stays 30 dp.
            if (!isVideo || videoControls) Box(
                Modifier.align(Alignment.TopEnd).size(48.dp).clip(CircleShape)
                    .semantics(mergeDescendants = true) { role = Role.Button }
                    .clickable(onClick = onModeMenu),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(30.dp).glassStageSurface(style, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MoreVert,
                        stringResource(R.string.glass_stage_player_display),
                        tint = ink, modifier = Modifier.size(17.dp))
                }
            }
            if (!isVideo || videoControls) Box(
                Modifier.align(Alignment.BottomCenter),
            ) {
                // Visual pill inset inside the 48 dp touch row.
                Box(
                    Modifier.matchParentSize().padding(vertical = 8.dp)
                        .glassStageSurface(style, RoundedCornerShape(50)),
                )
                Row(
                    Modifier.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassStageArtworkOption(
                        stringResource(R.string.glass_stage_audio),
                        selected = !shownIsVideo, ink = ink,
                    ) { onVideoControlsChange(true); onSelectAudio() }
                    Text("|", color = ink.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelMedium)
                    GlassStageArtworkOption(
                        stringResource(R.string.glass_stage_video),
                        selected = shownIsVideo, ink = ink,
                    ) { onVideoControlsChange(true); onSelectVideo() }
                }
            }
        }
}

@Composable
private fun GlassStageSongCard(
    song: Song,
    style: GlassStageStyle,
    isPlaying: Boolean,
    position: State<ReadOnlyPlaybackPosition>,
    durationMs: Long,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    liked: Boolean = false,
    onToggleLike: () -> Unit = {},
    isVideo: Boolean = false,
    onSelectAudio: () -> Unit = {},
    onSelectVideo: () -> Unit = {},
    versionPending: Boolean = false,
    versionChecking: Boolean = false,
    pendingIsVideo: Boolean? = null,
    videoBuffering: Boolean = false,
    bufferedPercentage: Int = 0,
    uiState: GlassStageUiState,
    onModeMenu: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val ink = glassStageInk(style)
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    // Progress keeps its own duration while only the artwork swaps mode.
    var stableDurationMs by remember { mutableLongStateOf(durationMs) }
    LaunchedEffect(durationMs, versionPending) {
        if (!versionPending && durationMs > 0L) stableDurationMs = durationMs
    }
    var videoControls by uiState.videoControlsState
    LaunchedEffect(song.videoId) {
        if (uiState.videoControlsFor != song.videoId) {
            uiState.videoControlsFor = song.videoId
            videoControls = !isVideo
        }
    }
    val shownIsVideo = if (versionPending) pendingIsVideo ?: isVideo else isVideo
    LaunchedEffect(versionPending, isVideo) {
        if (versionPending || !isVideo) videoControls = true
    }
    // Video rule: pill and dots hide once the picture is the show; a tap
    // on the video brings them back for a few seconds.
    LaunchedEffect(isVideo, versionPending, videoControls) {
        if (isVideo && !versionPending && videoControls) {
            delay(2_600)
            videoControls = false
        }
    }
    BoxWithConstraints(
        modifier.glassStageSurface(style, RoundedCornerShape(26.dp)),
    ) {
        val density = LocalDensity.current
        val compactHeight = maxHeight < 400.dp || density.fontScale > 1.2f
        val artworkHeight = glassStageArtworkHeightDp(
            maxHeight.value, density.fontScale,
        ).dp
        // 48 dp transport targets when the card width allows them.
        val roomyWidth = maxWidth >= 168.dp
        val sideButton = if (roomyWidth) 48.dp
            else ((maxWidth - 24.dp) / 3.4f).coerceIn(30.dp, 42.dp)
        val playButton = if (roomyWidth) 48.dp
            else ((maxWidth - 24.dp) / 2.9f).coerceIn(36.dp, 50.dp)
        val favoriteButton = if (maxWidth >= 160.dp) 48.dp else 40.dp
        val cardPadding = if (compactHeight) 10.dp else 12.dp
        val cardHeight = maxHeight
        // Short screens scroll instead of clipping the volume row;
        // the inner min height keeps controls at the bottom when it fits.
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(cardPadding),
        ) {
            Column(
                Modifier.heightIn(min = (cardHeight - cardPadding * 2).coerceAtLeast(0.dp)),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
            GlassStageArtwork(
                thumbnailUrl = song.artworkAt(720),
                videoId = song.videoId,
                isVideo = isVideo,
                shownIsVideo = shownIsVideo,
                versionPending = versionPending,
                versionChecking = versionChecking,
                pendingIsVideo = pendingIsVideo,
                videoBuffering = videoBuffering,
                bufferedPercentage = bufferedPercentage,
                ink = ink,
                style = style,
                videoControls = videoControls,
                onVideoControlsChange = { videoControls = it },
                onSelectAudio = onSelectAudio,
                onSelectVideo = onSelectVideo,
                onModeMenu = onModeMenu,
                modifier = Modifier.fillMaxWidth().height(artworkHeight),
            )
            Spacer(Modifier.height(8.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(
                    if (compactHeight) 2.dp else 4.dp,
                ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(song.title, style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(song.artist, style = MaterialTheme.typography.bodySmall,
                            color = ink.copy(alpha = 0.75f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onToggleLike, modifier = Modifier.size(favoriteButton)) {
                        Icon(
                            if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            stringResource(R.string.glass_stage_favorite),
                            tint = ink, modifier = Modifier.size(24.dp),
                        )
                    }
                }
                PlayerScrubber(
                    shown = {
                        scrubbing ?: if (stableDurationMs > 0L) {
                            (position.value.positionMs.toFloat() / stableDurationMs).coerceIn(0f, 1f)
                        } else 0f
                    },
                    durationMs = stableDurationMs,
                    loading = false,
                    mixing = false,
                    transitionWindow = null,
                    onScrub = { scrubbing = it },
                    onScrubFinished = {
                        scrubbing?.let(onSeekFraction)
                        scrubbing = null
                    },
                    wavy = true,
                    isPlaying = isPlaying,
                    activeColor = ink,
                    inactiveColor = ink.copy(alpha = 0.3f),
                    labelColor = ink.copy(alpha = 0.75f),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onPrevious, modifier = Modifier.size(sideButton)) {
                        Icon(Icons.Rounded.SkipPrevious,
                            stringResource(R.string.widget_previous),
                            tint = ink, modifier = Modifier.size(28.dp))
                    }
                    IconButton(onClick = onPlayPause, modifier = Modifier.size(playButton)) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            stringResource(if (isPlaying) R.string.pause else R.string.play),
                            tint = ink, modifier = Modifier.size(36.dp),
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(sideButton)) {
                        Icon(Icons.Rounded.SkipNext,
                            stringResource(R.string.widget_next),
                            tint = ink, modifier = Modifier.size(28.dp))
                    }
                }
                GlassStageVolume(ink)
            }
            }
        }
    }
}

@Composable
private fun GlassStageVolume(ink: Color) {
    val context = LocalContext.current
    val audio = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    var level by remember {
        mutableFloatStateOf(
            audio?.let {
                val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
            } ?: 0.5f,
        )
    }
    var dragging by remember { mutableStateOf(false) }
    val foreground = rememberIsForeground()
    // No public stream-volume callback exists; poll only in foreground.
    LaunchedEffect(audio, foreground) {
        if (!foreground) return@LaunchedEffect
        while (isActive) {
            if (!dragging) {
                audio?.let {
                    val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val next = it.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                    if (next != level) level = next
                }
            }
            delay(500)
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.VolumeDown, null, tint = ink, modifier = Modifier.size(18.dp))
        ThinSlider(
            value = level,
            onValueChange = { value ->
                dragging = true
                level = value
                audio?.let {
                    val max = it.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    it.setStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        (value * max).roundToInt().coerceIn(0, max),
                        0,
                    )
                }
            },
            onValueChangeFinished = { dragging = false },
            idleHeight = 10.dp,
            activeHeight = 10.dp,
            activeColor = ink,
            inactiveColor = ink.copy(alpha = 0.30f),
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Rounded.VolumeUp, null, tint = ink, modifier = Modifier.size(20.dp))
    }
}

/** No card: lyrics and queue sit on the photo with a thin shadow. */
@Composable
private fun GlassStagePanel(
    queue: List<Song>,
    queueIndex: Int,
    lyrics: List<LyricLine>?,
    lyricSubLines: List<LyricLine>?,
    position: State<ReadOnlyPlaybackPosition>,
    durationMs: Long,
    isPlaying: Boolean,
    lyricsChecked: Boolean,
    onJumpTo: (Int) -> Unit,
    onSeekFraction: (Float) -> Unit,
    style: GlassStageStyle,
    tab: GlassStagePanelTab,
    onTab: (GlassStagePanelTab) -> Unit,
    lyricSubMode: String?,
    lyricSubLoading: Boolean,
    onToggleLyricSub: (String) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ink = Color.White
    val brightPanel = style == GlassStageStyle.DarkLiquid
    BoxWithConstraints(
        modifier
            .then(
                if (brightPanel) {
                    // Bright photo: blur like the song card, no flat box.
                    Modifier.glassStageSurface(style, RoundedCornerShape(28.dp))
                } else {
                    Modifier
                },
            )
            .padding(top = 8.dp, start = 10.dp, end = 10.dp, bottom = 8.dp),
    ) {
        val endPad = if (maxWidth < 300.dp) 36.dp else 52.dp
        val segmentWidth = ((maxWidth - endPad - 12.dp) / 2).coerceIn(48.dp, 104.dp)
        val buttonSize = if (maxWidth < 210.dp) 34.dp else 40.dp
        // 48 dp touch around the same disc when the panel is wide enough.
        val buttonTouch = if (maxWidth >= 240.dp) 48.dp else buttonSize
        val buttonIcon = if (maxWidth < 210.dp) 18.dp else 20.dp
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Row(
            Modifier.padding(end = endPad).glassStageSurface(style, RoundedCornerShape(50)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            GlassStageSegment(
                stringResource(R.string.glass_stage_lyrics),
                tab == GlassStagePanelTab.Lyrics, ink, Modifier.width(segmentWidth),
            ) { onTab(GlassStagePanelTab.Lyrics) }
            GlassStageSegment(
                stringResource(R.string.glass_stage_queue),
                tab == GlassStagePanelTab.UpNext, ink, Modifier.width(segmentWidth),
            ) { onTab(GlassStagePanelTab.UpNext) }
        }
        }
        AnimatedContent(
            targetState = tab,
            modifier = Modifier.fillMaxWidth().weight(1f),
            transitionSpec = {
                val direction = if (targetState == GlassStagePanelTab.UpNext) 1 else -1
                (slideInHorizontally(tween(300)) { direction * it / 3 } + fadeIn(tween(300)))
                    .togetherWith(
                        slideOutHorizontally(tween(300)) { -direction * it / 3 } +
                            fadeOut(tween(220)),
                    )
            },
            label = "glassStageTab",
        ) { currentTab ->
            when (currentTab) {
                GlassStagePanelTab.Lyrics -> GlassStageLyricsColumn(
                    lyrics, lyricSubLines, position, durationMs, isPlaying, lyricsChecked,
                    onSeekFraction, style, Modifier.fillMaxSize(),
                )
                GlassStagePanelTab.UpNext -> GlassStageQueueColumn(
                    queue, queueIndex, onJumpTo, style,
                    Modifier.fillMaxSize(),
                )
            }
        }
        Row(
            Modifier.offset(x = (-10).dp).glassStageSurface(style, RoundedCornerShape(50))
                .padding(
                    horizontal = 10.dp,
                    vertical = if (buttonTouch > buttonSize) 2.dp else 6.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassStageIconButton(
                size = buttonSize,
                touchSize = buttonTouch,
                active = lyricSubMode == "roman",
                loading = lyricSubLoading && lyricSubMode == "roman",
                description = stringResource(R.string.glass_stage_romanization),
                onClick = { onToggleLyricSub("roman") },
            ) { Icon(Icons.Rounded.Language, null, tint = ink, modifier = Modifier.size(buttonIcon)) }
            GlassStageIconButton(
                size = buttonSize,
                touchSize = buttonTouch,
                active = lyricSubMode == "translate",
                loading = lyricSubLoading && lyricSubMode == "translate",
                description = stringResource(R.string.glass_stage_translate),
                onClick = { onToggleLyricSub("translate") },
            ) { Icon(Icons.Rounded.Translate, null, tint = ink, modifier = Modifier.size(buttonIcon)) }
            LyricMotionStyleButton(enabled = true, discSize = buttonSize, iconSize = buttonIcon, showActiveState = false)
            GlassStageIconButton(
                size = buttonSize,
                touchSize = buttonTouch,
                active = false,
                loading = false,
                description = stringResource(R.string.settings),
                onClick = onSettings,
            ) { Icon(Icons.Rounded.Settings, null, tint = ink, modifier = Modifier.size(buttonIcon)) }
        }
    }
    }
}

@Composable
private fun GlassStageIconButton(
    size: Dp = 40.dp,
    touchSize: Dp = size,
    active: Boolean,
    loading: Boolean,
    description: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    Box(
        Modifier.size(touchSize).clip(CircleShape)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(
                    if (active) Color.White.copy(alpha = 0.30f) else Color.Transparent,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp,
                )
            } else icon()
        }
    }
}

private val glassStageTextShadow = Shadow(Color.Black.copy(alpha = 0.38f), Offset(0f, 1f), 5f)

/** The only lyrics-column consumer of per-tick playback position. */
@Composable
private fun GlassStageCurrentLyricLine(
    line: LyricLine,
    positionState: State<ReadOnlyPlaybackPosition>,
    isPlaying: Boolean,
    textShadow: Shadow,
    nextLineStartMs: Long?,
) {
    MotionLyricLine(
        line = line,
        position = positionState.value,
        isPlaying = isPlaying,
        style = glassCurrentLyricStyle(MaterialTheme.typography.titleLarge)
            .copy(shadow = textShadow),
        nextLineStartMs = nextLineStartMs,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun GlassStageLyricsColumn(
    lyrics: List<LyricLine>?,
    lyricSubLines: List<LyricLine>?,
    positionState: State<ReadOnlyPlaybackPosition>,
    durationMs: Long,
    isPlaying: Boolean,
    lyricsChecked: Boolean,
    onSeekFraction: (Float) -> Unit,
    style: GlassStageStyle = GlassStageStyle.Liquid,
    modifier: Modifier = Modifier,
) {
    val policy = rememberVisualPerformancePolicy()
    val textShadow = if (style == GlassStageStyle.DarkLiquid) {
        Shadow(Color.Black.copy(alpha = 0.74f), Offset(0f, 2f), 9f)
    } else {
        glassStageTextShadow
    }
    val pairs = remember(lyrics, lyricSubLines) { glassLyricPairs(lyrics, lyricSubLines) }
    if (pairs.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            if (!lyricsChecked) {
                // Still looking: loading, not "no lyrics".
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.floating_lyrics_loading),
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyLarge.copy(shadow = textShadow),
                    )
                }
            } else {
                Text(
                    stringResource(R.string.glass_stage_no_lyrics),
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyLarge.copy(shadow = textShadow),
                )
            }
        }
        return
    }
    // No position read here: the parent must not subscribe to ticks.
    val startTimes = remember(pairs) { pairs.map { it.first.timeMs } }
    val lyricsOffsetMs by AppSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    // Frame clock only near the next line: extrapolate the 500 ms poll
    // sample there so the highlight is not late, sleep otherwise.
    var frameNanos by remember { mutableLongStateOf(0L) }
    val currentIndex by remember(startTimes, isPlaying, lyricsOffsetMs) {
        derivedStateOf {
            val reading = positionState.value
            val extrapolated = if (isPlaying && reading.sampledAtNanos > 0L && frameNanos > 0L) {
                reading.positionMs +
                    ((frameNanos - reading.sampledAtNanos) / 1_000_000L).coerceAtLeast(0L)
            } else {
                reading.positionMs
            }
            glassActiveLyricIndex(
                startTimes, lyricWordPositionMs(extrapolated, lyricsOffsetMs),
            )
        }
    }
    val foreground = rememberIsForeground()
    LaunchedEffect(isPlaying, foreground, currentIndex, startTimes, lyricsOffsetMs) {
        if (!isPlaying || !foreground) return@LaunchedEffect
        val activation = glassNextLyricActivationMs(startTimes, currentIndex)
            ?: return@LaunchedEffect
        fun extrapolatedNow(): Long {
            val reading = positionState.value
            if (reading.sampledAtNanos <= 0L) return reading.positionMs
            val ageMs = ((System.nanoTime() - reading.sampledAtNanos) / 1_000_000L)
                .coerceIn(0L, 1_000L)
            return reading.positionMs + ageMs
        }
        while (isActive) {
            if (!positionState.value.advancing) {
                delay(250L)
                continue
            }
            val waitMs = glassLyricFrameDelayMs(
                activation, extrapolatedNow(), lyricsOffsetMs,
            )
            if (waitMs > 0L) {
                // Recheck often enough that a seek is not slept through.
                delay(minOf(waitMs, 250L))
                continue
            }
            while (isActive && positionState.value.advancing) {
                withFrameNanos { frameNanos = it }
                // The index flip restarts this effect; this only guards
                // a boundary the derived index somehow did not take.
                if (lyricWordPositionMs(extrapolatedNow(), lyricsOffsetMs) >=
                    activation + 1_000L
                ) {
                    break
                }
            }
        }
    }
    // Highlight is locked to the second row; no slide offset.
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val currentStyle = glassCurrentLyricStyle(MaterialTheme.typography.titleLarge)
    val lineStyle = MaterialTheme.typography.bodyLarge.copy(lineHeight = 23.sp)
    val subStyle = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp)
    // Spring the column up one row on each line change; highlight stays row two.
    val lineShift = remember { Animatable(0f) }
    var shownIndex by remember { mutableStateOf(currentIndex) }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(12.dp))) {
        val textWidthPx = with(density) { (maxWidth - 16.dp).toPx() }.toInt().coerceAtLeast(1)
        fun measured(text: String, style: TextStyle, max: Int): Float =
            with(density) {
                textMeasurer.measure(
                    text = text,
                    style = style,
                    maxLines = max,
                    constraints = Constraints(maxWidth = textWidthPx),
                ).size.height.toDp().value
            }
        // Cache survives line changes; key covers density and font scale.
        val heightCache = remember(pairs) { mutableMapOf<LyricMeasureKey, Float>() }
        fun cachedHeight(index: Int): Float {
            val current = index == currentIndex
            val key = LyricMeasureKey(
                index = index,
                mainText = pairs[index].first.text,
                subText = pairs[index].second,
                current = current,
                textWidthPx = textWidthPx,
                density = density.density,
                fontScale = density.fontScale,
                mainStyle = if (current) currentStyle else lineStyle,
                subStyle = subStyle,
            )
            if (heightCache.size > 512) heightCache.clear()
            return heightCache.getOrPut(key) {
                val (line, sub) = pairs[index]
                val main = measured(line.text, key.mainStyle, 3)
                val subHeight = sub?.let { measured(it, subStyle, 2) } ?: 0f
                main + subHeight + 6f
            }
        }
        val first = (currentIndex - 1).coerceAtLeast(0)
        var last = currentIndex
        var used = (if (currentIndex > 0) cachedHeight(first) else 34f) +
            cachedHeight(currentIndex)
        while (last + 1 <= pairs.lastIndex &&
            used + 5f + cachedHeight(last + 1) <= maxHeight.value
        ) {
            last++
            used += 5f + cachedHeight(last)
        }
        LaunchedEffect(currentIndex) {
            if (currentIndex == shownIndex + 1) {
                lineShift.snapTo(cachedHeight(first) + 5f)
                lineShift.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 210f))
            } else if (currentIndex != shownIndex) {
                lineShift.snapTo(0f)
            }
            shownIndex = currentIndex
        }
        Column(
            Modifier.fillMaxWidth().graphicsLayer {
                translationY = with(density) { lineShift.value.dp.toPx() }
            },
            verticalArrangement = Arrangement.spacedBy(5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (currentIndex == 0) Spacer(Modifier.height(34.dp))
            for (index in first..last) {
                val (line, sub) = pairs[index]
                val current = index == currentIndex
                val edge = (index == first && currentIndex > 0) || index == last
                val rowAlphaState = animateFloatAsState(
                    when {
                        edge -> 0.34f
                        !current -> 0.42f
                        else -> 1f
                    },
                    spring(dampingRatio = 0.9f, stiffness = 260f),
                    label = "lyricAlpha",
                )
                val rowBlurState = animateFloatAsState(
                    when {
                        policy.lyricBlurScale <= 0.35f -> 0f
                        edge -> 2.8f * policy.lyricBlurScale
                        !current -> 1.6f * policy.lyricBlurScale
                        else -> 0f
                    },
                    spring(dampingRatio = 0.9f, stiffness = 260f),
                    label = "lyricBlur",
                )
                Column(
                    Modifier.fillMaxWidth()
                        .graphicsLayer {
                            // Deferred read: spring frames stay in the layer.
                            alpha = rowAlphaState.value
                            val blurPx = rowBlurState.value * density.density
                            renderEffect = if (blurPx > 0.05f) {
                                BlurEffect(blurPx, blurPx, TileMode.Decal)
                            } else {
                                null
                            }
                        }
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            if (durationMs > 0L) {
                                onSeekFraction(
                                    glassLyricSeekFraction(
                                        line.timeMs, lyricsOffsetMs, durationMs,
                                    ),
                                )
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (current) {
                        // Smallest consumer: only this line reads position ticks.
                        GlassStageCurrentLyricLine(
                            line = line,
                            positionState = positionState,
                            isPlaying = isPlaying,
                            textShadow = textShadow,
                            nextLineStartMs = pairs.getOrNull(index + 1)?.first?.timeMs,
                        )
                    } else {
                        Text(
                            line.text,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                shadow = textShadow,
                                lineHeight = 23.sp,
                            ),
                            maxLines = 3,
                            softWrap = true,
                            overflow = TextOverflow.Visible,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    if (sub != null) {
                        Text(
                            sub,
                            color = Color.White.copy(alpha = if (current) 0.85f else 0.55f),
                            style = MaterialTheme.typography.bodySmall.copy(
                                shadow = textShadow, lineHeight = 18.sp,
                            ),
                            maxLines = 2,
                            softWrap = true,
                            overflow = TextOverflow.Visible,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassStageQueueColumn(
    queue: List<Song>,
    queueIndex: Int,
    onJumpTo: (Int) -> Unit,
    style: GlassStageStyle = GlassStageStyle.Liquid,
    modifier: Modifier = Modifier,
) {
    val textShadow = if (style == GlassStageStyle.DarkLiquid) {
        Shadow(Color.Black.copy(alpha = 0.74f), Offset(0f, 2f), 9f)
    } else {
        glassStageTextShadow
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val listState = rememberLazyListState()
        LaunchedEffect(queueIndex) {
            if (queueIndex in queue.indices && !listState.isScrollInProgress) {
                listState.scrollToItem(queueIndex)
            }
        }
        val rowKeys = remember(queue) {
            val seen = mutableMapOf<String, Int>()
            queue.map { item ->
                val base = item.queueEntryId ?: item.videoId
                val occurrence = seen.getOrDefault(base, 0)
                seen[base] = occurrence + 1
                "$base#$occurrence"
            }
        }
        // Autoplay radio refills this queue in the playback service when it runs out.
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(queue, key = { index, _ -> rowKeys[index] }) { index, item ->
                val current = index == queueIndex
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(if (current) Color.White.copy(alpha = 0.20f) else Color.Transparent)
                        .clickable { onJumpTo(index) }
                        .padding(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AsyncImage(rememberGlassArtRequest(item.artworkAt(192), 192), null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(42.dp).clip(RoundedCornerShape(9.dp)))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = Color.White, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                        Text(item.artist, color = Color.White.copy(alpha = 0.72f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassStageDisplaySheet(
    song: Song,
    selectedMode: GlassStageMode,
    onUpright: () -> Unit,
    onClassic: () -> Unit,
    onGlassStage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ink = glassStageSheetInk()
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                onClickLabel = stringResource(R.string.close),
                onClick = onDismiss,
            )
            .statusBarsPadding().navigationBarsPadding().padding(16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth().widthIn(max = 720.dp)
                .glassStageSheet(RoundedCornerShape(30.dp))
                // Consume sheet taps; they must not reach onDismiss.
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.glass_stage_player_display),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, color = ink,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                GlassStageDisplayOption(
                    song, stringResource(R.string.glass_stage_upright), selected = selectedMode == GlassStageMode.Portrait,
                    landscape = false, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onUpright,
                )
                GlassStageDisplayOption(
                    song, stringResource(R.string.glass_stage_classic), selected = selectedMode == GlassStageMode.Classic,
                    landscape = true, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onClassic,
                )
                GlassStageDisplayOption(
                    song, stringResource(R.string.glass_stage_name), selected = selectedMode == GlassStageMode.GlassStage,
                    landscape = true, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onGlassStage,
                )
            }
        }
    }
}

@Composable
private fun GlassStageDisplayOption(
    song: Song,
    label: String,
    selected: Boolean,
    landscape: Boolean,
    ink: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier.semantics(mergeDescendants = true) {
            role = Role.RadioButton
            this.selected = selected
        }.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(if (landscape) 74.dp else 104.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) ink else ink.copy(alpha = 0.25f),
                    RoundedCornerShape(14.dp),
                ),
        ) {
            AsyncImage(rememberGlassArtRequest(song.artworkAt(720), 720), null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
            if (landscape) {
                Row(
                    Modifier.fillMaxSize().padding(7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.weight(0.8f).fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.35f), RoundedCornerShape(9.dp)))
                    Spacer(Modifier.weight(0.5f))
                    Box(Modifier.weight(1f).fillMaxHeight()
                        .background(Color.White.copy(alpha = 0.20f), RoundedCornerShape(9.dp)))
                }
            }
        }
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
        Box(
            Modifier.size(20.dp).clip(CircleShape)
                .border(2.dp, ink.copy(alpha = if (selected) 1f else 0.4f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(ink))
            }
        }
    }
}

@Composable
private fun GlassStageSetup(
    source: GlassStageSource,
    depth: Boolean,
    motion3d: Boolean,
    photo: GlassStagePhoto,
    onApply: (GlassStageSource, Boolean, Boolean, Boolean) -> Unit,
    onSkipDepth: () -> Unit,
    depthModelReady: Boolean,
    onDownloadModel: () -> Unit,
    onPickPhoto: () -> Unit,
    onEditFraming: () -> Unit,
    onRemovePhoto: () -> Unit,
    onCancel: () -> Unit,
) {
    val ink = glassStageSheetInk()
    var pendingSource by remember(source) { mutableStateOf(source) }
    var pendingDepth by remember(depth) { mutableStateOf(depth) }
    var pendingMotion by remember(motion3d) { mutableStateOf(motion3d) }
    var pendingCalibrate by remember { mutableStateOf(false) }
    val consumeOverscroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = available
            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity = available
        }
    }
    var dragDown by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .nestedScroll(consumeOverscroll)
            .statusBarsPadding().navigationBarsPadding().padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 580.dp).fillMaxWidth(0.82f)
                .glassStageSheet(RoundedCornerShape(28.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().pointerInput(onCancel) {
                    detectVerticalDragGestures(
                        onDragEnd = { dragDown = 0f },
                        onDragCancel = { dragDown = 0f },
                    ) { _, amount ->
                        dragDown += amount
                        if (dragDown > 90f) {
                            dragDown = 0f
                            onCancel()
                        }
                    }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onCancel) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.close), tint = ink)
                }
                Text(
                    stringResource(R.string.glass_stage_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, color = ink,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    onApply(pendingSource, pendingDepth, pendingMotion, pendingCalibrate)
                }) {
                    Icon(Icons.Rounded.Check, stringResource(R.string.done), tint = ink)
                }
            }
            Row(
                Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = 340.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(ink.copy(alpha = 0.08f)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GlassStageSegment(
                    stringResource(R.string.glass_stage_cover),
                    pendingSource == GlassStageSource.Cover, ink, Modifier.weight(1f),
                ) { pendingSource = GlassStageSource.Cover }
                GlassStageSegment(
                    stringResource(R.string.glass_stage_own_photo),
                    pendingSource == GlassStageSource.Photo, ink, Modifier.weight(1f),
                ) { pendingSource = GlassStageSource.Photo }
            }
            Row(
                Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = 450.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlassStageSetupButton(
                    stringResource(R.string.glass_stage_change_photo),
                    ink, filled = true, enabled = true,
                    modifier = Modifier.weight(1.15f),
                    onClick = {
                        pendingSource = GlassStageSource.Photo
                        onPickPhoto()
                    },
                )
                GlassStageSetupButton(
                    stringResource(R.string.glass_stage_remove_photo),
                    ink, filled = false, enabled = photo.bitmap != null,
                    modifier = Modifier.weight(1f),
                    onClick = onRemovePhoto,
                )
                GlassStageSetupButton(
                    stringResource(R.string.glass_stage_edit_framing),
                    ink, filled = false, enabled = photo.bitmap != null,
                    modifier = Modifier.weight(1.15f),
                    onClick = onEditFraming,
                )
            }
            if (photo.processing) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(
                            R.string.glass_stage_separating_subject,
                            (photo.progress * 100).roundToInt(),
                        ),
                        color = ink, style = MaterialTheme.typography.bodyMedium,
                    )
                    LinearProgressIndicator(
                        progress = { photo.progress },
                        modifier = Modifier.weight(1f),
                        color = ink,
                        trackColor = ink.copy(alpha = 0.18f),
                    )
                    Text(
                        stringResource(R.string.glass_stage_skip),
                        color = ink, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.clickable(onClick = onSkipDepth)
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    GlassStageToggleRow(
                        stringResource(R.string.glass_stage_depth_effect),
                        pendingDepth, ink,
                    ) { pendingDepth = it }
                }
                Box(Modifier.weight(1f)) {
                    // No models and no cached cutout: a photo has no
                    // depth layers to move, so the toggle is held.
                    // The stored preference is not overwritten.
                    GlassStageToggleRow(
                        stringResource(R.string.glass_stage_motion_3d),
                        pendingMotion, ink,
                        enabled = glassStageMotionEnabled(
                            motion3d = true,
                            photoSource =
                                pendingSource == GlassStageSource.Photo,
                            modelReady = depthModelReady,
                            hasCutout = photo.cutout?.background != null,
                        ),
                    ) { pendingMotion = it }
                }
            }
            if (!depthModelReady) {
                GlassStageSetupButton(
                    stringResource(R.string.glass_stage_download_model),
                    ink, filled = false, enabled = !photo.modelDownloading,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                        .widthIn(max = 220.dp).fillMaxWidth(),
                    onClick = onDownloadModel,
                )
            }
            GlassStageSetupButton(
                stringResource(
                    if (pendingCalibrate) R.string.glass_stage_gyro_calibrated
                    else R.string.glass_stage_calibrate_gyro,
                ),
                ink, filled = pendingCalibrate, enabled = pendingMotion,
                modifier = Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = 220.dp).fillMaxWidth(),
                onClick = { pendingCalibrate = true },
            )
        }
    }
}

@Composable
private fun GlassStageSetupButton(
    label: String,
    ink: Color,
    filled: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.height(48.dp)
            .clip(RoundedCornerShape(50))
            .then(
                if (filled) Modifier.background(ink.copy(alpha = if (enabled) 1f else 0.35f))
                else Modifier.border(
                    1.dp, ink.copy(alpha = if (enabled) 0.35f else 0.15f),
                    RoundedCornerShape(50),
                ),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = when {
                filled && ink == Color.White -> Color.Black
                filled -> MaterialTheme.colorScheme.surface
                else -> ink.copy(alpha = if (enabled) 1f else 0.4f)
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GlassStageFraming(
    photo: GlassStagePhoto,
    onCancel: () -> Unit,
    onDone: (Float, Float, Float) -> Unit,
) {
    val ink = Color.White
    val policy = rememberVisualPerformancePolicy()
    val bitmap = photo.bitmap
    val landscape = bitmap?.let(::isLandscapePhoto) == true
    var scale by remember(photo) {
        mutableFloatStateOf(if (landscape) maxOf(photo.scale, 1f) else photo.scale)
    }
    var offsetX by remember(photo) { mutableFloatStateOf(photo.offsetX) }
    var offsetY by remember(photo) { mutableFloatStateOf(photo.offsetY) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.fillMaxSize()) {
            if (bitmap != null) {
                if (!landscape) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().blur((34f * policy.fullscreenBlurScale).dp),
                    )
                }
                BoxWithConstraints(
                    Modifier.fillMaxSize().pointerInput(photo, landscape) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val minScale = if (landscape) 1f else 0.5f
                            scale = (scale * zoom).coerceIn(minScale, 3f)
                            offsetX = (offsetX + pan.x / size.width).coerceIn(-0.6f, 0.6f)
                            offsetY = (offsetY + pan.y / size.height).coerceIn(-0.6f, 0.6f)
                        }
                    },
                ) {
                    val density = LocalDensity.current
                    val boxW = with(density) { maxWidth.toPx() }
                    val boxH = with(density) { maxHeight.toPx() }
                    val base = fitRect(bitmap, boxW, boxH)
                    // Pinch reads stay in the layer: no relayout, and the
                    // feather layer is bounded by the fitted size.
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .offset {
                                IntOffset(base.left.roundToInt(), base.top.roundToInt())
                            }
                            .requiredSize(
                                with(density) { base.width.toDp() },
                                with(density) { base.height.toDp() },
                            )
                            .then(
                                if (landscape) Modifier
                                else Modifier.featherEdges(0.08f),
                            )
                            .graphicsLayer {
                                val rectWidth = base.width * scale
                                val rectHeight = base.height * scale
                                val rawLeft = boxW / 2f - rectWidth / 2f + offsetX * boxW
                                val rawTop = boxH / 2f - rectHeight / 2f + offsetY * boxH
                                val left = if (landscape) {
                                    rawLeft.coerceIn(
                                        minOf(0f, boxW - rectWidth),
                                        maxOf(0f, boxW - rectWidth),
                                    )
                                } else rawLeft
                                val top = if (landscape) {
                                    rawTop.coerceIn(
                                        minOf(0f, boxH - rectHeight),
                                        maxOf(0f, boxH - rectHeight),
                                    )
                                } else rawTop
                                scaleX = scale
                                scaleY = scale
                                translationX = left + rectWidth / 2f -
                                    (base.left + base.width / 2f)
                                translationY = top + rectHeight / 2f -
                                    (base.top + base.height / 2f)
                            },
                    )
                }
            }
        }
        Column(
            Modifier.align(Alignment.CenterStart).width(288.dp).fillMaxHeight()
                .background(Color.Black.copy(alpha = 0.58f), RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp))
                .statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(R.string.glass_stage_edit_framing), color = ink,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            GlassStageFramingSlider(
                stringResource(R.string.glass_stage_zoom), scale,
                if (landscape) 1f..3f else 0.5f..3f, ink,
            ) { scale = it }
            GlassStageFramingSlider(
                stringResource(R.string.glass_stage_move_horizontal),
                offsetX, -0.6f..0.6f, ink,
            ) { offsetX = it }
            GlassStageFramingSlider(
                stringResource(R.string.glass_stage_move_vertical),
                offsetY, -0.6f..0.6f, ink,
            ) { offsetY = it }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.cancel), color = ink,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clickable(onClick = onCancel)
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                )
                Text(
                    stringResource(R.string.done), color = ink,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onDone(scale, offsetX, offsetY) }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                )
            }
        }
    }
}

@Composable
private fun GlassStageFramingSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    ink: Color,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label, color = ink, style = MaterialTheme.typography.labelLarge,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        ThinSlider(
            value = ((value - range.start) / (range.endInclusive - range.start))
                .coerceIn(0f, 1f),
            onValueChange = { fraction ->
                onValueChange(
                    range.start + fraction.coerceIn(0f, 1f) *
                        (range.endInclusive - range.start),
                )
            },
            idleHeight = 10.dp,
            activeHeight = 10.dp,
            activeColor = ink,
            inactiveColor = ink.copy(alpha = 0.30f),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun GlassStageSegment(
    label: String,
    selected: Boolean,
    ink: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val segmentColor by animateColorAsState(
        if (selected) ink.copy(alpha = 0.22f) else Color.Transparent,
        animationSpec = tween(280),
        label = "glassStageSegment",
    )
    Box(
        modifier.clip(RoundedCornerShape(50))
            .background(segmentColor)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                this.selected = selected
            }
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun GlassStageToggleRow(
    label: String,
    checked: Boolean,
    ink: Color,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = ink.copy(alpha = if (enabled) 1f else 0.4f),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        IosSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}
