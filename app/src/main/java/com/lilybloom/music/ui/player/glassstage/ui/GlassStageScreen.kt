package com.lilybloom.music.ui.player

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lilybloom.music.sharedui.resources.Res as SharedRes
import com.lilybloom.music.sharedui.resources.lyrics_already_in_language
import com.lilybloom.music.sharedui.resources.lyrics_already_romanized
import com.lilybloom.music.sharedui.resources.lyrics_romanization_unavailable
import com.lilybloom.music.sharedui.resources.lyrics_translation_unavailable
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.translationLanguageName
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.model.PLAYER_ART_PX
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
    val prefs = rememberGlassStagePrefs(context)
    var stage by remember {
        mutableStateOf(if (startActive) GlassStageStage.Active else GlassStageStage.Display)
    }
    var lastMode by remember { mutableStateOf(
        runCatching { GlassStageMode.valueOf(prefs.getString("last_mode", null) ?: "") }
            .getOrDefault(GlassStageMode.Portrait)) }
    // Where this sheet was opened from, captured once: dismissal and
    // the sheet's selected option answer to the origin, not to the
    // remembered mode, which the player may not currently be in.
    val configuration = LocalConfiguration.current
    val sheetOrigin = remember {
        playerSheetOrigin(
            sideways = landscapePlayerAvailable(
                configuration.screenWidthDp.dp,
                configuration.screenHeightDp.dp,
            ),
            requestedOrientation = context.findGlassStageActivity()
                ?.requestedOrientation
                ?: android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
        )
    }
    var source by remember { mutableStateOf(
        runCatching { GlassStageSource.valueOf(prefs.getString("source", null) ?: "") }
            .getOrDefault(GlassStageSource.Cover)
            .let { if (it == GlassStageSource.Video) GlassStageSource.Cover else it }) }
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
        videoPath = prefs.getString("video_path", null)
            ?.takeIf { java.io.File(it).isFile }
    } }
    val photoBitmap = photo.bitmap
    // Material follows the app theme, not the photo: a bright cover in
    // dark theme and a dark cover in light theme keep the same frost.
    val style = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        GlassStageStyle.LightFrost
    } else {
        GlassStageStyle.DarkClear
    }
    // last_mode is written only by an explicit mode choice, never by
    // opening or cancelling the sheet.
    LaunchedEffect(source, depth, motion3d, panelTab) {
        prefs.edit().putString("source", source.name)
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
    fun persistVideo() {
        persistGlassStageVideo(photo, context, prefs, scope, persistMutex)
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
    val pickVideo = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        pickGlassStageVideoInto(photo, uri, context, scope) { source = it }
    }
    fun launchVideoPicker() {
        pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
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

    val windowActions = rememberGlassStageWindow(
        context = context, prefs = prefs, stage = stage, sheetOrigin = sheetOrigin,
        showModeMenu = showModeMenu, showModelConfirm = showModelConfirm,
        photo = photo, onClose = onClose, onClassic = onClassic,
        setLastMode = { lastMode = it },
        setShowModeMenu = { showModeMenu = it },
        setShowModelConfirm = { showModelConfirm = it },
        setStage = { stage = it },
        cancelDepthModelDownload = ::cancelDepthModelDownload,
        cancelSetup = ::cancelSetup,
    )
    val exitToPortrait = windowActions.exitToPortrait
    val classicLandscape = windowActions.classicLandscape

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
    val coverReady = coverReadyUrl?.takeIf {
        it == GlassStageArtworkPolicy.coverUrl(song, PLAYER_ART_PX)
    }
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
            onCoverReady = { coverReadyUrl = GlassStageArtworkPolicy.coverUrl(song, PLAYER_ART_PX) },
            originMode = sheetOrigin,
            onUpright = { exitToPortrait() },
            onClassic = { classicLandscape() },
            onGlassStage = {
                val outcome = playerModeSelection(GlassStageMode.GlassStage)
                lastMode = outcome.mode
                prefs.edit().putString("last_mode", outcome.mode.name).apply()
                stage = GlassStageStage.Active
            },
            // Cancelling the sheet stays in the mode it was opened
            // from and leaves the remembered mode untouched; only an
            // explicit choice changes either.
            onDismiss = { windowActions.dismissSheet() },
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
                persistVideo()
                if (newDepth && newSource == GlassStageSource.Photo &&
                    photo.bitmap != null && photo.cutout == null
                ) {
                    startDepth(photo)
                }
                stage = GlassStageStage.Active
            },
            onPickPhoto = { launchPicker() },
            onPickVideo = { launchVideoPicker() },
            onEditFraming = { stage = GlassStageStage.Framing },
            onSkipDepth = { skipDepth(photo) },
            depthModelReady = depthModelReady,
            onDownloadModel = { downloadDepthModel() },
            onRemovePhoto = {
                skipDepth(photo)
                photo.bitmap = null
                photo.id = null
                photo.cutout = null
                photo.fallbackNoticeShownFor = null
                photo.depthStartedFor = null
            },
            onRemoveVideo = { photo.videoPath = null },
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
        onCoverReady = { coverReadyUrl = GlassStageArtworkPolicy.coverUrl(song, PLAYER_ART_PX) },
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
