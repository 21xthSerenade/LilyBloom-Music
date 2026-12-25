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
import com.lilybloom.music.sharedui.resources.Res as SharedRes
import com.lilybloom.music.sharedui.resources.lyrics_already_in_language
import com.lilybloom.music.sharedui.resources.lyrics_already_romanized
import com.lilybloom.music.sharedui.resources.lyrics_romanization_unavailable
import com.lilybloom.music.sharedui.resources.lyrics_translation_unavailable
import com.lilybloom.music.data.LocaleTags
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.lyrics.translationLanguageName
import com.lilybloom.music.data.lyrics.LYRIC_WORD_LEAD_MS
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import android.util.Log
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
import com.lilybloom.music.ui.poster.hasSubject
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
    // Distinct sub-lyrics notices, worded by the shared strings the
    // portrait player uses; resolved here so the tap handler can toast.
    val lyricSubTranslationLanguage by AppSettings.translationLanguage
        .collectAsStateWithLifecycle()
    val lyricSubTargetName = remember(lyricSubTranslationLanguage) {
        translationLanguageName(
            translationTarget(),
            androidx.appcompat.app.AppCompatDelegate.getApplicationLocales().get(0)
                ?: java.util.Locale.getDefault(),
        )
    }
    val lyricSubAlreadyInLanguage = org.jetbrains.compose.resources.stringResource(
        SharedRes.string.lyrics_already_in_language,
        lyricSubTargetName,
    )
    val lyricSubAlreadyRomanized = org.jetbrains.compose.resources.stringResource(
        SharedRes.string.lyrics_already_romanized,
    )
    val lyricSubTranslationUnavailable = org.jetbrains.compose.resources.stringResource(
        SharedRes.string.lyrics_translation_unavailable,
    )
    val lyricSubRomanizationUnavailable = org.jetbrains.compose.resources.stringResource(
        SharedRes.string.lyrics_romanization_unavailable,
    )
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
            val outcome = if (mode == "roman") {
                glassLyricSubOutcome(
                    mode,
                    translated = null,
                    romanized = LyricsTranslation.romanize(identity, sourceLines, target),
                )
            } else {
                glassLyricSubOutcome(
                    mode,
                    translated = LyricsTranslation.translate(identity, sourceLines, target),
                    romanized = null,
                )
            }
            if (lyricSubMode == mode && generation == lyricSubGeneration &&
                lyricSubFor == identity
            ) {
                lyricSubLines = outcome.lines; lyricSubLoading = false
                if (outcome.lines == null) {
                    lyricSubMode = null; lyricSubFor = null
                    val notice = when (outcome.notice) {
                        GlassLyricSubNotice.SameLanguage -> lyricSubAlreadyInLanguage
                        GlassLyricSubNotice.AlreadyRomanized -> lyricSubAlreadyRomanized
                        GlassLyricSubNotice.TranslationUnavailable ->
                            lyricSubTranslationUnavailable
                        GlassLyricSubNotice.RomanizationUnavailable ->
                            lyricSubRomanizationUnavailable
                        GlassLyricSubNotice.None -> null
                    }
                    if (notice != null) {
                        Toast.makeText(context, notice, Toast.LENGTH_SHORT).show()
                    }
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
                // v12: CPU-only models and the hole-cover guard; a v11
                // background may hold the poisoned GPU-alpha fill.
                val personFile = File(dir, "$key-v12-person.png")
                val miganBackgroundFile = File(dir, "$key-v12-migan-background.png")
                val blurBackgroundFile = File(dir, "$key-v12-blur-background.png")
                val boundsFile = File(dir, "$key-v12-bounds.txt")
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
                val subject = if (!OrmbgSegmenter.isSessionDisabled()) {
                    runCatching { OrmbgSegmenter.segment(context, bitmap) }.getOrNull()
                } else {
                    null
                }
                if (generation != target.generation || !isActive) return@launch
                // MI-GAN only ever sees ORMBG alpha. A missing or
                // implausible subject keeps the blur fill and notice;
                // ML Kit / flood-fill alpha is never inpainted.
                val ormbgUsable = subject != null &&
                    subject.width == bitmap.width &&
                    subject.height == bitmap.height && hasSubject(subject)
                if (!ormbgUsable) {
                    Log.w(
                        "GlassStageDepth",
                        "depth alpha=none delegate=cpu cover=- " +
                            "bounds=- hole=- tiles=[] blur-fallback",
                    )
                }
                var usedModel = false
                val cleaner: (suspend (Bitmap, Bitmap) -> Bitmap?)? =
                    if (ormbgUsable && !MiGanInpainter.isSessionDisabled()) {
                    { photo, separated ->
                        MiGanInpainter.inpaint(
                            context, photo, separated, alphaSource = "ormbg",
                        ).also { cleaned ->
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
                            rotationY = 11f + tilt.value.x * 4.224f
                            rotationX = -tilt.value.y * 3.696f
                            translationX = tilt.value.x * 17.16f
                            translationY = tilt.value.y * 13.2f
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
                            rotationY = -11f + tilt.value.x * 4.752f
                            rotationX = -tilt.value.y * 3.96f
                            translationX = tilt.value.x * 18.48f
                            translationY = tilt.value.y * 13.86f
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
