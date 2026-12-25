package com.lilybloom.music.ui.lyricvideo

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.coerceAtLeast
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidGlassRim
import com.lilybloom.music.ui.components.StudioPillTab
import com.lilybloom.music.ui.components.StudioPillTabs
import com.lilybloom.music.ui.components.TopBarContentHeight
import com.lilybloom.music.ui.components.floatingBarInsets
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.LyricFontPickerPopup
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.player.exportLyricsVideo
import com.lilybloom.music.ui.player.saveVideoToGallery
import com.lilybloom.music.ui.player.shareVideoIntent
import com.lilybloom.music.ui.poster.MAX_BACKGROUND_PHOTO_SIDE
import com.lilybloom.music.ui.poster.loadPosterPhoto
import com.lilybloom.music.ui.replay.ShareAction
import com.lilybloom.music.ui.screens.SegmentedControl
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.ui.watermark.WatermarkPreference
import com.lilybloom.music.ui.watermark.labelRes
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The studio's pill entries, in the order they are worked through. */
private enum class LyricVideoTab { LYRICS, CARD_STYLE, BACKGROUND, EFFECTS, EXPORT }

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
    var selected by remember(request) {
        mutableStateOf(initialSelected?.filter { it in sungLines.indices }?.toSet()
            ?: sungLines.indices.toSet())
    }
    val chosenLines = remember(sungLines, selected) {
        sungLines.filterIndexed { index, _ -> index in selected }
    }
    var options by remember(request) {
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
    var tab by remember(request) { mutableStateOf(LyricVideoTab.LYRICS) }
    // The export choices and Save/Share live in a bottom sheet opened
    // from the Export pill, so the setup below the preview is only
    // editing and Save/Share can never end up stuck under the pill bar.
    var exportSheetOpen by remember(request) { mutableStateOf(false) }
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
    var painter by remember(request) { mutableStateOf<LyricVideoPainter?>(null) }
    var sharpPainter by remember(request) { mutableStateOf<LyricVideoPainter?>(null) }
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
    var saving by remember(request) { mutableStateOf(false) }
    var saved by remember(request) { mutableStateOf(false) }
    var failed by remember(request) { mutableStateOf(false) }
    var silent by remember(request) { mutableStateOf(false) }
    var exported by remember(request) { mutableStateOf<Pair<Any, File>?>(null) }
    var exportJob by remember(request) { mutableStateOf<Job?>(null) }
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
                LyricVideoTab.LYRICS -> {
                    Text(
                        text = stringResource(R.string.lyric_video_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                    )
                    SectionLabel(stringResource(R.string.lyric_video_lines))
                    Text(
                        text = stringResource(R.string.lyric_video_lines_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.lyric_video_lines_selected, selected.size, sungLines.size,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        SmallAction(stringResource(R.string.lyric_video_select_all)) {
                            haptics.play(Haptic.Select)
                            selected = sungLines.indices.toSet()
                            saved = false
                        }
                        SmallAction(stringResource(R.string.lyric_video_clear_selection)) {
                            haptics.play(Haptic.Select)
                            selected = emptySet()
                            saved = false
                        }
                    }
                    val glassOn = lyricGlassOn()
                    sungLines.forEachIndexed { index, line ->
                        val isSelected = index in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(
                                            alpha = if (glassOn) 0.24f else 0.35f,
                                        )
                                    },
                                )
                                .liquidGlassRim(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Checkbox) {
                                    haptics.play(Haptic.Select)
                                    selected = if (isSelected) selected - index else selected + index
                                    saved = false
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) {
                                            StudioSelectedBackground
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = StudioSelectedForeground,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            Text(
                                text = line.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface.copy(
                                    alpha = if (isSelected) 1f else 0.66f,
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            line.startMs?.let { start ->
                                Text(
                                    text = "%d:%02d".format(start / 60_000, (start / 1000) % 60),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (chosenLines.isEmpty()) {
                        Note(stringResource(R.string.lyric_video_pick_one))
                    }
                }

                LyricVideoTab.CARD_STYLE -> {
                    SectionLabel(stringResource(R.string.lyric_video_style))
                    StyleChipRow(
                        labels = listOf(
                            stringResource(R.string.lyric_video_style_focus),
                            stringResource(R.string.lyric_video_style_lyrics),
                            stringResource(R.string.lyric_video_style_player_card),
                            stringResource(R.string.lyric_video_style_card),
                            stringResource(R.string.lyric_video_style_code),
                        ),
                        selectedIndex = options.style.ordinal,
                        onSelect = {
                            haptics.play(Haptic.Tap)
                            options = options.copy(style = LyricVideoStyle.entries[it])
                            saved = false
                        },
                    )
                    if (options.style == LyricVideoStyle.CODE_EDITOR) {
                        CodePercentSliderRow(
                            label = stringResource(R.string.lyric_video_code_tilt),
                            value = options.codeTiltPercent,
                            onPreview = {
                                painter?.codeTiltPercent = it
                                sharpPainter?.codeTiltPercent = it
                                previewTick.intValue++
                            },
                            onCommit = {
                                options = options.copy(codeTiltPercent = it)
                                saved = false
                            },
                        )
                        CodePercentSliderRow(
                            label = stringResource(R.string.lyric_video_code_depth),
                            value = options.codeDepthPercent,
                            onPreview = {
                                painter?.codeDepthPercent = it
                                sharpPainter?.codeDepthPercent = it
                                previewTick.intValue++
                            },
                            onCommit = {
                                options = options.copy(codeDepthPercent = it)
                                saved = false
                            },
                        )
                    }
                    if (options.style == LyricVideoStyle.CODE_EDITOR) {
                        val languageTitle = stringResource(
                            R.string.lyric_video_style_code,
                        ) + " \u00b7 " + stringResource(R.string.language)
                        SectionLabel(languageTitle)
                        val languageChoices = LyricCodeLanguage.entries
                            .map { it to it.label }
                        StylePickerRow(
                            title = languageTitle,
                            choices = languageChoices,
                            selectedIndex = options.codeLanguage.ordinal,
                            onSelect = { index ->
                                haptics.play(Haptic.Tap)
                                options = options.copy(
                                    codeLanguage = languageChoices[index].first,
                                )
                                saved = false
                            },
                        )
                        // How the code camera travels, under the
                        // language: persisted, and the one value
                        // preview and export both read.
                        SectionLabel(
                            stringResource(R.string.lyric_video_code_camera),
                        )
                        val cameraChoices = listOf(
                            LyricCodeCamera.FLEXIBLE to stringResource(
                                R.string.lyric_video_code_camera_flexible,
                            ),
                            LyricCodeCamera.HORIZONTAL to stringResource(
                                R.string.lyric_video_code_camera_horizontal,
                            ),
                            LyricCodeCamera.ZOOM_CARET to stringResource(
                                R.string.lyric_video_code_camera_zoom,
                            ),
                            LyricCodeCamera.CINEMATIC to stringResource(
                                R.string.lyric_video_code_camera_cinematic,
                            ),
                            LyricCodeCamera.BULLET_TIME to stringResource(
                                R.string.lyric_video_code_camera_bullet_time,
                            ),
                            LyricCodeCamera.DOLLY_ZOOM to stringResource(
                                R.string.lyric_video_code_camera_dolly_zoom,
                            ),
                        )
                        StylePickerRow(
                            title = stringResource(
                                R.string.lyric_video_code_camera,
                            ),
                            choices = cameraChoices,
                            selectedIndex = cameraChoices
                                .indexOfFirst { it.first == options.codeCamera },
                            onSelect = { index ->
                                haptics.play(Haptic.Tap)
                                val picked = cameraChoices[index].first
                                options = options.copy(codeCamera = picked)
                                AppSettings.setLyricCodeCamera(picked)
                                saved = false
                            },
                        )
                    } else {
                        SectionLabel(stringResource(R.string.lyric_video_card_style))
                        val cardChoices = cardStyleChoices()
                        StylePickerRow(
                            title = stringResource(R.string.lyric_video_card_style),
                            choices = cardChoices,
                            selectedIndex = cardChoices
                                .indexOfFirst { it.first == options.cardStyle },
                            onSelect = { index ->
                                haptics.play(Haptic.Tap)
                                options = options.copy(
                                    cardStyle = cardChoices[index].first,
                                )
                                saved = false
                            },
                        )
                    }
                    if (options.style != LyricVideoStyle.CODE_EDITOR) {
                        SectionLabel(stringResource(R.string.lyric_motion_style))
                        MotionStyleDropdown(
                            selected = options.motionStyle,
                            onSelect = { picked ->
                                haptics.play(Haptic.Tap)
                                options = options.copy(motionStyle = picked)
                                saved = false
                            },
                        )
                    }
                    SectionLabel(stringResource(R.string.lyric_video_font))
                    FontPickerRow(
                        options = options,
                        onSelect = { font, path ->
                            haptics.play(Haptic.Tap)
                            options = options.copy(font = font, importedFontPath = path)
                            saved = false
                        },
                    )
                    SectionLabel(stringResource(R.string.lyric_video_weight))
                    ChipRow(
                        labels = listOf(
                            stringResource(R.string.lyric_video_weight_regular),
                            stringResource(R.string.lyric_video_weight_medium),
                            stringResource(R.string.lyric_video_weight_semibold),
                            stringResource(R.string.lyric_video_weight_bold),
                            stringResource(R.string.lyric_video_weight_heavy),
                        ),
                        selectedIndex = options.weight.ordinal,
                        onSelect = {
                            haptics.play(Haptic.Tap)
                            options = options.copy(weight = LyricVideoWeight.entries[it])
                            saved = false
                        },
                    )
                }

                LyricVideoTab.BACKGROUND -> {
                    SectionLabel(stringResource(R.string.lyric_video_background))
                    val bgChoices = backgroundChoices()
                    StylePickerRow(
                        title = stringResource(R.string.lyric_video_background),
                        choices = bgChoices,
                        selectedIndex = bgChoices
                            .indexOfFirst { it.first == options.background },
                        onSelect = { index ->
                            haptics.play(Haptic.Tap)
                            options = options.copy(
                                background = bgChoices[index].first,
                            )
                            saved = false
                        },
                    )
                    if (options.background == LyricVideoBackground.CUSTOM) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(start = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LYRIC_VIDEO_CUSTOM_COLORS.forEach { colour ->
                                val isSelected = options.customColor == colour
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(colour))
                                        .border(
                                            width = if (isSelected) 3.dp else 1.dp,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant
                                            },
                                            shape = CircleShape,
                                        )
                                        .clickable(role = Role.RadioButton) {
                                            haptics.play(Haptic.Select)
                                            options = options.copy(customColor = colour)
                                            saved = false
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = if (Color(colour).luminance() > 0.5f) {
                                                StudioSelectedForeground
                                            } else {
                                                Color.White
                                            },
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (options.background == LyricVideoBackground.CUSTOM_IMAGE) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .lightweightLiquidGlass(
                                    shape = RoundedCornerShape(14.dp),
                                    fallbackColor = MaterialTheme.colorScheme
                                        .surfaceVariant.copy(alpha = 0.55f),
                                    glassAlpha = 0.42f,
                                )
                                .clickable(role = Role.Button) {
                                    haptics.play(Haptic.Tap)
                                    customImagePicker.launch(
                                        PickVisualMediaRequest(
                                            ActivityResultContracts
                                                .PickVisualMedia.ImageOnly,
                                        ),
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    if (options.customImage == null) {
                                        R.string.lyric_video_custom_image_pick
                                    } else {
                                        R.string.lyric_video_custom_image_change
                                    },
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        val imageChoices = listOf(
                            LyricVideoCustomImageStyle.BLUR to
                                stringResource(R.string.lyric_video_custom_image_blur),
                            LyricVideoCustomImageStyle.SHARP to
                                stringResource(R.string.lyric_video_custom_image_sharp),
                            LyricVideoCustomImageStyle.MONO to
                                stringResource(R.string.lyric_video_custom_image_mono),
                        )
                        StylePickerRow(
                            title = stringResource(
                                R.string.lyric_video_custom_image_style,
                            ),
                            choices = imageChoices,
                            selectedIndex = imageChoices.indexOfFirst {
                                it.first == options.customImageStyle
                            },
                            placeholder = stringResource(
                                R.string.lyric_video_custom_image_style_hint,
                            ),
                            onSelect = { index ->
                                haptics.play(Haptic.Tap)
                                options = options.copy(
                                    customImageStyle = imageChoices[index].first,
                                )
                                saved = false
                            },
                        )
                    }
                }

                LyricVideoTab.EFFECTS -> {
                    SectionLabel(stringResource(R.string.lyric_video_effect))
                    val fxChoices = effectChoices()
                    StylePickerRow(
                        title = stringResource(R.string.lyric_video_effect),
                        choices = fxChoices,
                        selectedIndex = fxChoices
                            .indexOfFirst { it.first == options.effect },
                        onSelect = { index ->
                            haptics.play(Haptic.Tap)
                            options = options.copy(effect = fxChoices[index].first)
                            saved = false
                        },
                    )
                    if (options.effect != LyricVideoEffect.NONE) {
                        SignedPercentSliderRow(
                            label = stringResource(R.string.poster_effect_intensity),
                            value = options.effectIntensity,
                            valueRange = 0f..2f,
                            onValueChange = {
                                painter?.effectIntensity = it
                                sharpPainter?.effectIntensity = it
                                previewTick.intValue++
                            },
                            onValueChangeFinished = {
                                options = options.copy(effectIntensity = it)
                                saved = false
                            },
                        )
                    }
                    SectionLabel(stringResource(R.string.watermark_position))
                    val watermarkChoices = watermarkChoices()
                    StylePickerRow(
                        title = stringResource(R.string.watermark_position),
                        choices = watermarkChoices,
                        selectedIndex = watermarkChoices
                            .indexOfFirst { it.first == options.watermarkPosition },
                        onSelect = { index ->
                            haptics.play(Haptic.Tap)
                            val picked = watermarkChoices[index].first
                            options = options.copy(watermarkPosition = picked)
                            WatermarkPreference.write(context, picked)
                            saved = false
                        },
                    )
                }
                // Never the selected tab: the Export pill opens the
                // bottom sheet and leaves the editing tab in place.
                LyricVideoTab.EXPORT -> Unit
            }
            Spacer(Modifier.height(120.dp))
        }

    }
        StudioPillTabs(
            tabs = listOf(
                StudioPillTab(
                    LyricVideoTab.LYRICS,
                    stringResource(R.string.lyric_video_tab_lyrics),
                    Icons.Rounded.MusicNote,
                ),
                StudioPillTab(
                    LyricVideoTab.CARD_STYLE,
                    stringResource(R.string.poster_pill_cards),
                    Icons.Rounded.Style,
                ),
                StudioPillTab(
                    LyricVideoTab.BACKGROUND,
                    stringResource(R.string.poster_pill_backdrop),
                    Icons.Rounded.Wallpaper,
                ),
                StudioPillTab(
                    LyricVideoTab.EFFECTS,
                    stringResource(R.string.poster_pill_effects),
                    Icons.Rounded.AutoAwesome,
                ),
                StudioPillTab(
                    LyricVideoTab.EXPORT,
                    stringResource(R.string.lyric_video_tab_export),
                    Icons.Rounded.IosShare,
                ),
            ),
            selected = tab,
            onSelect = {
                haptics.play(Haptic.Tap)
                if (it == LyricVideoTab.EXPORT) {
                    exportSheetOpen = true
                } else {
                    tab = it
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(floatingBarInsets)
                .padding(horizontal = 19.dp)
                .padding(bottom = 10.dp),
        )
    }
    if (exportSheetOpen) {
        // The elegant sheet, the poster studio's own: rounded top, the
        // app's surface, every export choice (quality, duration, frame
        // rate) and Save and Share with their progress and cancel.
        ModalBottomSheet(
            onDismissRequest = { exportSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface.copy(
                alpha = if (lyricGlassOn()) 0.86f else 1f,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.lyric_video_tab_export),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                    SectionLabel(stringResource(R.string.lyric_video_quality))
                    SegmentedControl(
                        options = LyricVideoQuality.entries.map { it.label },
                        selectedIndex = options.quality.ordinal,
                        onSelect = {
                            haptics.play(Haptic.Tap)
                            options = options.copy(quality = LyricVideoQuality.entries[it])
                            saved = false
                        },
                    )
                    SectionLabel(stringResource(R.string.lyric_video_duration))
                    ChipRow(
                        labels = listOf(
                            stringResource(R.string.lyric_video_duration_auto),
                            stringResource(R.string.lyric_video_duration_seconds, 10),
                            stringResource(R.string.lyric_video_duration_seconds, 15),
                            stringResource(R.string.lyric_video_duration_seconds, 30),
                            stringResource(R.string.lyric_video_duration_custom),
                        ),
                        selectedIndex = options.duration.ordinal,
                        onSelect = {
                            haptics.play(Haptic.Tap)
                            options = options.copy(duration = LyricVideoDuration.entries[it])
                            saved = false
                        },
                    )
                    if (options.duration == LyricVideoDuration.CUSTOM) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            StepButton(
                                Icons.Rounded.Remove,
                                stringResource(R.string.lyric_video_duration_shorter),
                            ) {
                                haptics.play(Haptic.Tap)
                                options = options.copy(
                                    customDurationSeconds = (options.customDurationSeconds - 5)
                                        .coerceAtLeast(MIN_CUSTOM_SECONDS),
                                )
                                saved = false
                            }
                            Text(
                                text = stringResource(
                                    R.string.lyric_video_duration_seconds,
                                    options.customDurationSeconds,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            StepButton(
                                Icons.Rounded.Add,
                                stringResource(R.string.lyric_video_duration_longer),
                            ) {
                                haptics.play(Haptic.Tap)
                                options = options.copy(
                                    customDurationSeconds = options.customDurationSeconds + 5,
                                )
                                saved = false
                            }
                        }
                    }
                    Text(
                        text = stringResource(
                            R.string.lyric_video_output_duration,
                            "%d:%02d".format(
                                outputDurationMs / 60_000, (outputDurationMs / 1000) % 60,
                            ),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                    )
                    SectionLabel(stringResource(R.string.lyric_video_frame_rate))
                    ChipRow(
                        labels = LyricVideoFrameRate.entries.map {
                            stringResource(R.string.lyric_video_frame_rate_value, it.fps)
                        },
                        selectedIndex = options.frameRate.ordinal,
                        onSelect = {
                            haptics.play(Haptic.Tap)
                            options = options.copy(frameRate = LyricVideoFrameRate.entries[it])
                            saved = false
                        },
                    )
            if (failed) {
                Text(
                    text = stringResource(R.string.lyric_video_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (exporting) {
                val percent = progress
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (percent != null && percent > 0) {
                        LinearProgressIndicator(
                            progress = { percent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.onSurface,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.lyric_video_rendering, percent),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.onSurface,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Text(
                            text = stringResource(R.string.lyric_video_preparing),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ShareAction(
                    label = stringResource(R.string.cancel),
                    icon = Icons.Rounded.Close,
                    accent = false,
                    enabled = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        haptics.play(Haptic.Tap)
                        exportJob?.cancel()
                    },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShareAction(
                    label = stringResource(R.string.save),
                    icon = Icons.Rounded.Download,
                    accent = false,
                    enabled = chosenLines.isNotEmpty() && !exporting && !saving,
                    modifier = Modifier.weight(1f),
                    saved = saved,
                    savedLabel = stringResource(R.string.saved_bang),
                    busy = saving,
                    busyLabel = stringResource(R.string.lyrics_share_saving),
                    progress = if (saving) progress else null,
                    onClick = {
                        haptics.play(Haptic.Tap)
                        saved = false
                        saving = true
                        exportJob = scope.launch {
                            var wasCancelled = false
                            val done = try {
                                val video = videoFile()
                                video != null &&
                                    saveVideoToGallery(context, video, request.song.title)
                            } catch (cancelled: CancellationException) {
                                wasCancelled = true
                                false
                            } finally {
                                saving = false
                            }
                            if (!done && !wasCancelled) failed = true
                            saved = done
                        }
                    },
                )
                ShareAction(
                    label = stringResource(R.string.share),
                    icon = Icons.Rounded.IosShare,
                    accent = true,
                    enabled = chosenLines.isNotEmpty() && !exporting && !saving,
                    modifier = Modifier.weight(1f),
                    busy = exporting && !saving,
                    busyLabel = stringResource(R.string.lyrics_share_saving),
                    progress = if (exporting && !saving) progress else null,
                    onClick = {
                        haptics.play(Haptic.Tap)
                        exportJob = scope.launch {
                            var wasCancelled = false
                            val video = try {
                                videoFile()
                            } catch (cancelled: CancellationException) {
                                wasCancelled = true
                                null
                            }
                            val send = video?.let { shareVideoIntent(context, it) }
                            if (send == null) {
                                if (!wasCancelled) failed = true
                            } else {
                                context.startActivity(
                                    Intent.createChooser(
                                        send,
                                        context.getString(R.string.lyric_video_title),
                                    ),
                                )
                            }
                        }
                    },
                )
            }
            }
        }
    }
}
