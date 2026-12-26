package com.lilybloom.music.ui.lyricvideo

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.coerceAtLeast
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.TopBarContentHeight
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.player.exportLyricsVideo
import com.lilybloom.music.ui.poster.MAX_BACKGROUND_PHOTO_SIDE
import com.lilybloom.music.ui.poster.loadPosterPhoto
import com.lilybloom.music.ui.screens.SegmentedControl
import com.lilybloom.music.ui.watermark.WatermarkPreference
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The studio's pill entries, in the order they are worked through. */
internal enum class LyricVideoTab { LYRICS, CARD_STYLE, BACKGROUND, EFFECTS, EXPORT }

/** The chosen state: white with near-black type in both themes. */
internal val StudioSelectedBackground = Color.White
internal val StudioSelectedForeground = Color(0xFF111114)

/** The lyric video studio itself: the picked lines, staged four ways. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricVideoStudio(
    request: LyricsShareRequest,
    modifier: Modifier = Modifier,
    /** Which of the request's lines start picked, by index. */
    initialSelected: Set<Int>? = null,
    /** The sleeve, where the caller already loaded it behind the popup. */
    initialCover: Bitmap? = null,
    /** Whether the preview's song segment starts on its own. */
    autoPlayAudio: Boolean = true,
    coverPreloaded: Boolean = false,
    onFirstFrameReady: () -> Unit = {},
    /** The shell's padding on the full-screen route. */
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val videoDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val firstFrameReady by rememberUpdatedState(onFirstFrameReady)

    val sungLines = remember(request) {
        request.lines.filter { !it.isGap && it.text.isNotBlank() }
    }
    val selectedState = remember(request) {
        mutableStateOf(initialSelected?.filter { it in sungLines.indices }?.toSet()
            ?: sungLines.indices.toSet())
    }
    var selected by selectedState
    val chosenLines = remember(sungLines, selected) {
        sungLines.filterIndexed { index, _ -> index in selected }
    }
    val optionsState = remember(request) {
        mutableStateOf(
            LyricVideoOptions(
                font = lyricVideoFontForCatalogId(ImportedFonts.refreshChoice(context)),
                importedFontPath = ImportedFonts.refreshSelected(context),
                watermarkPosition = WatermarkPreference.read(context),
                motionStyle = LyricMotionStyle.KaraokeSweep,
                codeTiltPercent = 0,
                codeDepthPercent = 0,
                effectIntensity = 1f,
                codeCamera = AppSettings.lyricCodeCamera.value,
            ),
        )
    }
    var options by optionsState
    val tabState = remember(request) { mutableStateOf(LyricVideoTab.LYRICS) }
    var tab by tabState
    // The export choices and Save/Share live in a bottom sheet opened
    // from the Export pill, so the setup below the preview is only
    // editing and Save/Share can never end up stuck under the pill bar.
    val exportSheetOpenState = remember(request) { mutableStateOf(false) }
    var exportSheetOpen by exportSheetOpenState
    val timeline = remember(chosenLines, options.duration, options.customDurationSeconds) {
        lyricVideoTimeline(
            chosenLines,
            options.targetDurationMs,
            songDurationMs(request.song.durationText),
        )
    }
    val outputDurationMs = timeline?.durationMs ?: options.targetDurationMs ?: 10_000L

    var cover by remember(request) { mutableStateOf(initialCover) }
    var coverLoaded by remember(request) { mutableStateOf(coverPreloaded) }
    LaunchedEffect(request) {
        if (coverLoaded) return@LaunchedEffect
        cover = request.artworkUrl?.let { loadLyricVideoCover(context, it) }
        coverLoaded = true
    }

    // Preview at 720p whatever the export quality: the same painter, fewer pixels to redraw sixty
    // times a second on the studio's clock. Built on a background dispatcher, so entering the
    // studio and changing an option never block the interface.
    val previewOptions = remember(options) {
        options.copy(
            quality = LyricVideoQuality.P720,
            effectIntensity = 1f,
            codeTiltPercent = DEFAULT_CODE_TILT_PERCENT,
            codeDepthPercent = DEFAULT_CODE_DEPTH_PERCENT,
            duration = LyricVideoDuration.AUTO,
            customDurationSeconds = 20,
            frameRate = LyricVideoFrameRate.FPS60,
        )
    }
    val previewTick = remember(request) { mutableIntStateOf(0) }
    val effectIntensityNow by rememberUpdatedState(options.effectIntensity)
    val codeTiltNow by rememberUpdatedState(options.codeTiltPercent)
    val codeDepthNow by rememberUpdatedState(options.codeDepthPercent)
    val painterState = remember(request) { mutableStateOf<LyricVideoPainter?>(null) }
    var painter by painterState
    val sharpPainterState = remember(request) { mutableStateOf<LyricVideoPainter?>(null) }
    var sharpPainter by sharpPainterState
    var painterFailed by remember(request) { mutableStateOf(false) }
    var painterAttempt by remember(request) { mutableIntStateOf(0) }
    var firstFrameReported by remember(request) { mutableStateOf(false) }
    LaunchedEffect(chosenLines, previewOptions, videoDark, coverLoaded, painterAttempt) {
        if (!coverLoaded) return@LaunchedEffect
        if (chosenLines.isEmpty()) {
            if (!firstFrameReported) {
                firstFrameReported = true
                firstFrameReady()
            }
            return@LaunchedEffect
        }
        try {
            val built = lyricVideoPainter(
                context = context,
                request = request,
                lines = chosenLines,
                options = previewOptions,
                darkTheme = videoDark,
                segments = timeline?.segments.orEmpty(),
                cover = cover,
                coverLoaded = true,
                preview = true,
            ).also {
                it.effectIntensity = effectIntensityNow
                it.codeTiltPercent = codeTiltNow
                it.codeDepthPercent = codeDepthNow
            }
            val builtSharp = if (
                previewOptions.style == LyricVideoStyle.CODE_EDITOR
            ) {
                lyricVideoPainter(
                    context = context,
                    request = request,
                    lines = chosenLines,
                    options = previewOptions,
                    darkTheme = videoDark,
                    segments = timeline?.segments.orEmpty(),
                    cover = cover,
                    coverLoaded = true,
                    preview = false,
                ).also {
                    it.effectIntensity = effectIntensityNow
                    it.codeTiltPercent = codeTiltNow
                    it.codeDepthPercent = codeDepthNow
                }
            } else {
                null
            }
            painter = built
            sharpPainter = builtSharp
            painterFailed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            painterFailed = true
        }
        if (!firstFrameReported) {
            firstFrameReported = true
            firstFrameReady()
        }
    }

    LaunchedEffect(timeline, painter, sharpPainter) {
        painter?.let {
            it.segments = timeline?.segments.orEmpty()
            previewTick.intValue++
        }
        sharpPainter?.segments = timeline?.segments.orEmpty()
    }

    var exporting by remember(request) { mutableStateOf(false) }
    var progress by remember(request) { mutableStateOf<Int?>(null) }
    val savingState = remember(request) { mutableStateOf(false) }
    var saving by savingState
    val savedState = remember(request) { mutableStateOf(false) }
    var saved by savedState
    val failedState = remember(request) { mutableStateOf(false) }
    var failed by failedState
    var silent by remember(request) { mutableStateOf(false) }
    var exported by remember(request) { mutableStateOf<Pair<Any, File>?>(null) }
    val exportJobState = remember(request) { mutableStateOf<Job?>(null) }
    var exportJob by exportJobState
    val customImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val loaded = loadPosterPhoto(context, uri, MAX_BACKGROUND_PHOTO_SIDE)
            if (loaded != null) {
                options = options.copy(
                    background = LyricVideoBackground.CUSTOM_IMAGE,
                    customImage = loaded,
                    customImageStyle = options.customImageStyle
                        ?: LyricVideoCustomImageStyle.BLUR,
                )
                saved = false
            }
        }
    }

    suspend fun videoFile(): File? {
        val look = listOf(options, selected, videoDark)
        exported?.takeIf { it.first == look && it.second.exists() }?.let { return it.second }
        exporting = true
        progress = null
        failed = false
        silent = false
        return try {
            val exportPainter = lyricVideoPainter(
                context = context,
                request = request,
                lines = chosenLines,
                options = options,
                darkTheme = videoDark,
                segments = timeline?.segments.orEmpty(),
                cover = cover,
                coverLoaded = coverLoaded,
            )
            var audioUsed = false
            exportLyricsVideo(
                context = context,
                request = request.copy(lines = chosenLines),
                clip = null,
                painter = exportPainter,
                portrait = options.ratio.heightParts >= options.ratio.widthParts,
                onProgress = { progress = it },
                bitrate = options.bitrate,
                frameRate = options.frameRate.fps,
                timelineOverride = timeline,
                lengthOverrideMs = options.targetDurationMs,
                backdropBitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888),
                fileName = "lyric-video.mp4",
                onAudioUsed = { audioUsed = it },
            )?.also {
                exported = look to it
                silent = !audioUsed
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            failed = true
            null
        } finally {
            exporting = false
            progress = null
        }
    }

    val setupScroll = rememberScrollState()
    val configuration = LocalConfiguration.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = contentPadding.calculateStartPadding(
                    LocalLayoutDirection.current,
                ),
                end = contentPadding.calculateEndPadding(
                    LocalLayoutDirection.current,
                ),
                top = (contentPadding.calculateTopPadding() - TopBarContentHeight)
                    .coerceAtLeast(0.dp),
                bottom = contentPadding.calculateBottomPadding(),
            ),
    ) {
    Column(Modifier.fillMaxSize()) {
        StickyPreviewFrame(
            scrollState = setupScroll,
            ratio = options.ratio,
            screenWidthDp = configuration.screenWidthDp,
            screenHeightDp = configuration.screenHeightDp,
        ) { preview ->
            val currentPainter = painter
            when {
                chosenLines.isEmpty() -> Box(
                    modifier = preview,
                    contentAlignment = Alignment.Center,
                ) {
                    Note(stringResource(R.string.lyric_video_pick_one))
                }
                painterFailed -> Box(modifier = preview, contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        Note(stringResource(R.string.lyric_video_load_failed))
                        SmallAction(stringResource(R.string.try_again)) {
                            haptics.play(Haptic.Tap)
                            painterFailed = false
                            painterAttempt++
                        }
                    }
                }
                currentPainter == null -> Box(
                    modifier = preview,
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> LyricVideoPreview(
                    painter = currentPainter,
                    sharpPainter = sharpPainter,
                    song = request.song,
                    timeline = timeline,
                    autoPlayAudio = autoPlayAudio,
                    previewTick = previewTick,
                    frameModifier = preview,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(setupScroll)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Spacer(Modifier.height(2.dp))
            SegmentedControl(
                options = LyricVideoRatio.entries.map { it.label },
                selectedIndex = options.ratio.ordinal,
                onSelect = {
                    haptics.play(Haptic.Tap)
                    options = options.copy(ratio = LyricVideoRatio.entries[it])
                    saved = false
                },
            )
            if (timeline == null && chosenLines.isNotEmpty()) {
                Note(stringResource(R.string.lyric_video_unsynced_note))
            }
            if (silent) {
                Note(stringResource(R.string.lyric_video_silent_note))
            }
            when (tab) {
                LyricVideoTab.LYRICS -> LyricVideoLyricsTab(
                    haptics = haptics, sungLines = sungLines, chosenLines = chosenLines,
                    selectedState = selectedState, savedState = savedState,
                )

                LyricVideoTab.CARD_STYLE -> LyricVideoCardStyleTab(
                    haptics = haptics, optionsState = optionsState, savedState = savedState,
                    painterState = painterState, sharpPainterState = sharpPainterState, previewTick = previewTick,
                )

                LyricVideoTab.BACKGROUND -> LyricVideoBackgroundTab(
                    haptics = haptics, optionsState = optionsState, savedState = savedState,
                    customImagePicker = customImagePicker,
                )

                LyricVideoTab.EFFECTS -> LyricVideoEffectsTab(
                    context = context, haptics = haptics, optionsState = optionsState, savedState = savedState,
                    painterState = painterState, sharpPainterState = sharpPainterState, previewTick = previewTick,
                )
                // Never the selected tab: the Export pill opens the
                // bottom sheet and leaves the editing tab in place.
                LyricVideoTab.EXPORT -> Unit
            }
            Spacer(Modifier.height(120.dp))
        }

    }
        LyricVideoStudioPillTabs(
            haptics = haptics,
            tabState = tabState,
            exportSheetOpenState = exportSheetOpenState,
        )
    }
    LyricVideoExportSheet(
        context = context,
        haptics = haptics,
        request = request,
        chosenLines = chosenLines,
        outputDurationMs = outputDurationMs,
        scope = scope,
        videoFile = ::videoFile,
        exporting = exporting,
        progress = progress,
        optionsState = optionsState,
        exportSheetOpenState = exportSheetOpenState,
        savedState = savedState,
        failedState = failedState,
        savingState = savingState,
        exportJobState = exportJobState,
    )
}
