package com.lilybloom.music.ui.player

import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.lilybloom.music.sharedui.resources.Res as SharedRes
import com.lilybloom.music.sharedui.resources.lyrics_already_in_language
import com.lilybloom.music.sharedui.resources.lyrics_already_romanized
import com.lilybloom.music.sharedui.resources.lyrics_romanization_unavailable
import com.lilybloom.music.sharedui.resources.lyrics_translation_unavailable
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.translationLanguageName
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.lilybloom.music.ui.components.rememberVisualPerformancePolicy
import com.lilybloom.music.ui.poster.MiGanInpainter
import com.lilybloom.music.ui.poster.OrmbgSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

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
    fun translationTarget(): String = glassStageTranslationTarget()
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
        toggleGlassStageLyricSub(
            mode = mode,
            lyrics = lyrics,
            lyricIdentity = lyricIdentity,
            uiState = uiState,
            context = context,
            scope = scope,
            alreadyInLanguage = lyricSubAlreadyInLanguage,
            alreadyRomanized = lyricSubAlreadyRomanized,
            translationUnavailable = lyricSubTranslationUnavailable,
            romanizationUnavailable = lyricSubRomanizationUnavailable,
        )
    }

    fun startDepth(target: GlassStagePhoto) {
        startGlassStageDepth(
            target = target,
            context = context,
            scope = scope,
            source = { source },
            setDepthModelReady = { depthModelReady = it },
            setShowModelConfirm = { showModelConfirm = it },
        )
    }
    fun skipDepth(target: GlassStagePhoto) = skipGlassStageDepth(target)
    fun downloadDepthModel() {
        downloadGlassStageDepthModel(photo) { showModelConfirm = it }
    }
    fun declineModelConfirm() {
        declineGlassStageModelConfirm(
            prefs = prefs,
            photo = photo,
            setShowModelConfirm = { showModelConfirm = it },
            setDepth = { depth = it },
        )
    }
    fun confirmModelDownload() {
        confirmGlassStageModelDownload(
            context = context,
            scope = scope,
            prefs = prefs,
            photo = photo,
            source = { source },
            setShowModelConfirm = { showModelConfirm = it },
            setDepthModelReady = { depthModelReady = it },
            setDepth = { depth = it },
            startDepth = ::startDepth,
        )
    }
    fun cancelDepthModelDownload(explicit: Boolean = true) {
        cancelGlassStageDepthModelDownload(photo, explicit)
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
        persistGlassStagePhoto(target, context, prefs, scope, persistMutex)
    }
    fun deletePersistedPhoto() {
        deletePersistedGlassStagePhoto(context, prefs, scope, persistMutex)
    }
    fun openSetup() {
        openGlassStageSetup(
            photo = photo,
            source = source,
            depth = depth,
            motion3d = motion3d,
            setSetupSource = { setupSource = it },
            setSetupDepth = { setupDepth = it },
            setSetupMotion = { setupMotion = it },
            setSetupSnapshot = { setupSnapshot = it },
            setStage = { stage = it },
        )
    }
    fun cancelSetup() {
        cancelGlassStageSetup(
            photo = photo,
            setupSource = setupSource,
            setupDepth = setupDepth,
            setupMotion = setupMotion,
            setupSnapshot = setupSnapshot,
            source = { source },
            depth = { depth },
            setSource = { source = it },
            setDepth = { depth = it },
            setMotion3d = { motion3d = it },
            setSetupSnapshot = { setupSnapshot = it },
            setStage = { stage = it },
            persistPhoto = ::persistPhoto,
            deletePersistedPhoto = ::deletePersistedPhoto,
            startDepth = ::startDepth,
        )
    }
    fun pickInto(target: GlassStagePhoto, uri: android.net.Uri?) {
        pickGlassStagePhotoInto(
            target = target,
            uri = uri,
            context = context,
            scope = scope,
            setSource = { source = it },
            setStage = { stage = it },
        )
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
        GlassStageSheet(
            stage = stage,
            source = source,
            song = song,
            photo = photo,
            sheetBackdrop = sheetBackdrop,
            coverRequest = coverRequest,
            coverReady = coverReady,
            visualPolicy = visualPolicy,
            onCoverReady = { coverReadyUrl = song.artworkAt(PLAYER_ART_PX) },
            lastMode = lastMode,
            onUpright = { exitToPortrait() },
            onClassic = { classicLandscape() },
            onGlassStage = {
                lastMode = GlassStageMode.GlassStage
                prefs.edit().putString("last_mode", GlassStageMode.GlassStage.name).apply()
                stage = GlassStageStage.Active
            },
            onDismiss = { exitToPortrait() },
            depth = depth,
            motion3d = motion3d,
            onApplySetup = { newSource, newDepth, newMotion, calibrate ->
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
            onCancelSetup = { cancelSetup() },
            onCancelFraming = { stage = GlassStageStage.Setup },
            onFramingDone = { scale, offsetX, offsetY ->
                photo.scale = scale; photo.offsetX = offsetX; photo.offsetY = offsetY
                // No persist yet: Setup can still be cancelled, and
                // Apply is what stores the photo and its framing.
                if (depth && photo.bitmap != null && photo.cutout == null) {
                    startDepth(photo)
                }
                stage = GlassStageStage.Setup
            },
            showModelConfirm = showModelConfirm,
            onConfirmDownload = ::confirmModelDownload,
            onDeclineDownload = ::declineModelConfirm,
            onCancelDownload = { cancelDepthModelDownload() },
        )
        return
    }

    GlassStageActive(
        song = song,
        photo = photo,
        source = source,
        depth = depth,
        motion3d = motion3d,
        depthModelReady = depthModelReady,
        calibrateRequest = calibrateRequest,
        visualPolicy = visualPolicy,
        coverReady = coverReady,
        onCoverReady = { coverReadyUrl = song.artworkAt(PLAYER_ART_PX) },
        style = style,
        isPlaying = isPlaying,
        positionState = positionState,
        durationMs = durationMs,
        stablePlayPause = stablePlayPause,
        stableNext = stableNext,
        stablePrevious = stablePrevious,
        stableSeek = stableSeek,
        liked = liked,
        stableLike = stableLike,
        isVideo = isVideo,
        stableSelectAudio = stableSelectAudio,
        stableSelectVideo = stableSelectVideo,
        versionPending = versionPending,
        versionChecking = versionChecking,
        pendingIsVideo = pendingIsVideo,
        videoBuffering = videoBuffering,
        bufferedPercentage = bufferedPercentage,
        uiState = uiState,
        onModeMenu = { showModeMenu = true },
        stableQueue = stableQueue,
        queueIndex = queueIndex,
        stableLyrics = stableLyrics,
        shownSubLines = shownSubLines,
        lyricsChecked = lyricsChecked,
        stableJump = stableJump,
        panelTab = panelTab,
        onPanelTab = { panelTab = it },
        shownSubMode = shownSubMode,
        shownSubLoading = shownSubLoading,
        onToggleLyricSub = ::toggleLyricSub,
        onSettings = { openSetup() },
        onExit = { exitToPortrait() },
        showModeMenu = showModeMenu,
        onDismissModeMenu = { showModeMenu = false },
        onClassic = { classicLandscape() },
        showModelConfirm = showModelConfirm,
        onConfirmDownload = ::confirmModelDownload,
        onDeclineDownload = ::declineModelConfirm,
        onCancelDownload = { cancelDepthModelDownload() },
    )
}

/** Elegant one-time model download and honest fallback notice. */
