package com.lilybloom.music.ui.lyricvideo

import android.content.Intent
import android.graphics.Bitmap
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

/**
 * The studio's pill entries, in the order they are worked through. The
 * first four are editing tabs; [EXPORT] is the finishing action, opening
 * the export bottom sheet instead of switching the setup below, so the
 * editing tab underneath stays where it was when the sheet closes.
 */
private enum class LyricVideoTab { LYRICS, CARD_STYLE, BACKGROUND, EFFECTS, EXPORT }

/**
 * The chosen state: white with near-black type in both themes, outlined so
 * it still reads on a light surface — the poster studio's own convention,
 * kept so the two studios read as one place.
 */
private val StudioSelectedBackground = Color.White
private val StudioSelectedForeground = Color(0xFF111114)

/**
 * The lyric video studio itself: the picked lines, staged four ways,
 * rendered as a short video of the song segment with the words lighting
 * word by word. A full-screen page in the poster studio's shape — the live
 * preview stays put at the top with its top edge level with the back
 * button, the ratio sits under it, and the choices are tabbed below
 * (lyrics, card style, background, effects). Export is the fifth pill
 * in the bottom bar; it opens a bottom sheet carrying the quality,
 * duration and frame rate with Save and Share. There is no check at
 * the top right: that corner is the shell's own, and a second icon
 * there sat over the profile and the preview's corner.
 *
 * Rendering reuses the share video's exporter, audio cut and all, at
 * whatever quality was picked; there is no device or plan gate on any of
 * it. Progress is the encoder's own number, and if the song's audio could
 * not be cut the studio says the video is silent rather than letting that
 * be discovered in the gallery.
 *
 * [onFirstFrameReady] fires once the first preview frame can be drawn (or
 * honestly cannot), which is what dismisses the loading popup the route
 * opened with; later option changes repaint in place without it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricVideoStudio(
    request: LyricsShareRequest,
    modifier: Modifier = Modifier,
    /**
     * Which of the request's lines start picked, by index. Null picks them
     * all, as the share flow's already-chosen passage wants; the player's
     * menu hands over the whole song and preselects only the passage being
     * sung, leaving the rest listed for the listener to add.
     */
    initialSelected: Set<Int>? = null,
    /** The sleeve, where the caller already loaded it behind the popup. */
    initialCover: Bitmap? = null,
    /**
     * Whether the preview's song segment starts on its own. The route
     * pauses the playing track for the visit, so it does; the sheet over
     * the player leaves the first play to the listener, whose track is
     * still sounding underneath.
     */
    autoPlayAudio: Boolean = true,
    coverPreloaded: Boolean = false,
    onFirstFrameReady: () -> Unit = {},
    /**
     * The shell's padding on the full-screen route, so the preview can
     * lift level with the back button the way the poster studio's does.
     * Zero in the player sheet, whose own title row already sits above.
     */
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    // The video follows the app's theme as it is actually shown, which the
    // colour scheme knows even when it differs from the system's.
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
    // The studio opens in the global lyric font; its own dropdown can
    // then override it for this video without rewriting the global one.
    // The watermark position opens at the one preference the poster
    // studio shares, bottom centre until picked otherwise; the mark
    // itself is mandatory and has no switch anywhere.
    var options by remember(request) {
        mutableStateOf(
            LyricVideoOptions(
                font = lyricVideoFontForCatalogId(ImportedFonts.refreshChoice(context)),
                importedFontPath = ImportedFonts.refreshSelected(context),
                watermarkPosition = WatermarkPreference.read(context),
                // Every visit starts clean: the Default lyric style
                // and every studio slider at 0%, never carried over
                // from the player, the floating lyrics or the last
                // visit. The choices made here stay in this studio
                // and are not written back to the shared settings.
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
    // The passage at the length asked for: trimmed, held, or as sung. The
    // preview, the painter's progress and the exporter all run on this
    // one timeline, so the length shown is the length rendered.
    val timeline = remember(chosenLines, options.duration, options.customDurationSeconds) {
        lyricVideoTimeline(
            chosenLines,
            options.targetDurationMs,
            songDurationMs(request.song.durationText),
        )
    }
    val outputDurationMs = timeline?.durationMs ?: options.targetDurationMs ?: 10_000L

    // The sleeve, loaded once off the interface thread; every option
    // change repaints from it. The route loads it behind the popup and
    // hands it over; the share flow lets it arrive here.
    var cover by remember(request) { mutableStateOf(initialCover) }
    var coverLoaded by remember(request) { mutableStateOf(coverPreloaded) }
    LaunchedEffect(request) {
        if (coverLoaded) return@LaunchedEffect
        cover = request.artworkUrl?.let { loadLyricVideoCover(context, it) }
        coverLoaded = true
    }

    // Preview at 720p whatever the export quality: the same painter, fewer
    // pixels to redraw sixty times a second on the studio's clock. Built
    // on a background dispatcher, so entering the studio and changing an
    // option never block the interface. Only the options the preview
    // frame actually shows rebuild it: the effect slider, duration,
    // frame rate and export quality used to rebuild the whole painter
    // (base picture, palette, wrapped rows) on every slider tick,
    // which was the studio's worst jank. Those now update the live
    // painter in place, and [previewTick] — read only in the canvas's
    // draw phase — asks for the repaint.
    val previewOptions = remember(options) {
        options.copy(
            quality = LyricVideoQuality.P720,
            effectIntensity = 1f,
            // The tilt and depth sliders ride the live painter like
            // the effect slider, so dragging them never rebuilds it.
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
    // The Code staging's still painter: the same preview frame with the
    // export's full treatment (render scale 1.0, full neighbours layer,
    // baked blur, reflection), built beside the lite playing painter.
    // Playing keeps the lite painter's 0.8 frame and 0.35 neighbours at
    // 30fps; pause, scrub and rest swap to this one, so the frame being
    // judged is sharp instead of a permanently softened preview. Only
    // Code pays for a second painter; the other stagings already render
    // their preview frame full size.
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
                    // Not a preview painter: full render scale, full
                    // neighbours, baked blur and reflection, exactly
                    // the export's treatment at the preview's 720p.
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

    // A duration change re-cuts the timeline; the painter's progress
    // follows it in place rather than through a rebuild.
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
                // The painter draws its own opaque background; the still
                // underneath only sets the video's length.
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

    // The setup scrolls under a preview that starts large and normal at
    // the top, aligned under the back button, and settles into a mini
    // preview stuck to the top as the choices move, so the frame being
    // changed never leaves sight and the setup gets the room the frame
    // gives up. The shrink is one-to-one with the scroll, the poster
    // studio's own pattern; the size is set outright in both dimensions
    // from the ratio, never left to aspect constraints that could squash
    // a wide frame into the tall one's box. The scroll value is read
    // inside [StickyPreviewFrame] alone: reading it here recomposed
    // the whole studio — every lyric row included — on every scrolled
    // pixel, which is what made scrolling the setup stutter.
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
                // The preview's top edge stands level with the back
                // button, as in the poster studio: the shell reserves
                // the whole top bar above, and lifting by its content
                // height puts the frame's top on the button's top.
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
                    // The stagings in their order, code editor last, on
                    // one row that never wraps: Code stands beside Card,
                    // not dropped below Focus. The row shares its width
                    // by label, Player card taking the wider share.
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
                    // The dropdown under the stagings: the card style
                    // for every staging but Code, whose panel is an
                    // editor and takes a language instead. Only Code
                    // changes this dropdown; the other stagings keep
                    // the card-style picker exactly as it was, and the
                    // picked card style waits untouched underneath.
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
                    // The lyric motion style, under that dropdown:
                    // how the sung line travels in this video. The
                    // Code staging has no such choice — its typed
                    // syntax is the staging — so the dropdown stands
                    // only for the other stagings, and picking one
                    // here never rewrites the player's or the
                    // floating lyrics' shared setting.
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
                            // Live on the painter while dragging, so the
                            // preview answers the finger; committed to
                            // the options (and the export) on release,
                            // so a drag does not recompose the studio
                            // or rebuild anything per tick.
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
        // The tabs as a floating pill, in the Home pill's shape and the
        // poster studio's: Lirik, Kartu, Latar, Efek, Ekspor. The first
        // four switch the setup; Ekspor opens the export bottom sheet
        // with Save and Share inside it, and the editing tab stays
        // selected underneath. No icon floats at the top right any
        // more, so nothing overlaps the shell's profile or the
        // preview's corner. The pill rides the same inset as the Home
        // bar — the navigation bars, floored at a gesture bar's height
        // when the hint is switched off — plus its own 10dp lift, so
        // it never crowds the gesture bar at any size; the shell
        // reserves no bottom room for this studio, unlike the poster
        // studio's, so the inset is the pill's own to carry.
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
            // Liquid Glass thins the sheet to a translucent tint over its
            // scrim; the controls inside carry the rim. Off, the plain
            // surface it always was.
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
                                // No upper limit: the song itself is the only end.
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

/**
 * The sticky preview's frame: large at the top of the setup scroll,
 * settling into a mini preview stuck to the top as the choices move.
 * This is the one place the scroll value is read, so scrolling
 * recomposes this frame and the preview inside it — never the tabs,
 * the lyric rows or the rest of the studio. The height is quantized
 * to whole dp so a slow scroll does not relayout and repaint the
 * frame for sub-pixel steps.
 */
@Composable
private fun StickyPreviewFrame(
    scrollState: ScrollState,
    ratio: LyricVideoRatio,
    screenWidthDp: Int,
    screenHeightDp: Int,
    content: @Composable (Modifier) -> Unit,
) {
    val density = LocalDensity.current
    val availableWidthDp = (screenWidthDp - 36).coerceAtLeast(1).toFloat()
    val heightByWidthDp = availableWidthDp * ratio.heightParts / ratio.widthParts
    val expandedHeightDp = minOf(screenHeightDp * 0.48f, heightByWidthDp)
    val collapsedHeightDp = minOf(screenHeightDp * 0.24f, heightByWidthDp)
    val shrinkDistanceDp = (expandedHeightDp - collapsedHeightDp).coerceAtLeast(0f)
    val shrinkFraction = if (shrinkDistanceDp > 0f) {
        val shrinkDistancePx = with(density) { shrinkDistanceDp.dp.toPx() }
        (scrollState.value / shrinkDistancePx).coerceIn(0f, 1f)
    } else {
        0f
    }
    val previewHeightDp = (expandedHeightDp - shrinkDistanceDp * shrinkFraction)
        .roundToInt().toFloat()
    val previewWidthDp = previewHeightDp * ratio.widthParts / ratio.heightParts
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        content(
            Modifier
                .size(previewWidthDp.dp, previewHeightDp.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        )
    }
}

/**
 * The preview loop, on the song's own clock: the segment the export
 * will cut plays under the frame, the seek slider and timer follow it,
 * and dragging the slider seeks the song itself, the frame showing the
 * dragged moment at once and playback carrying on from there. Changing
 * the picked lines hands this a new timeline and the segment is re-cut
 * from its new start; an empty pick never reaches here, so no selection
 * is no song audio. At the end the finished verse rests a beat, then
 * the segment starts again.
 *
 * Where the song's audio cannot be had, the same loop runs on a silent
 * clock and says so under the timer, rather than pretending. Unsynced
 * lines have no segment to play: a still frame, no slider.
 *
 * The clock's position lives in a state holder read only in the
 * canvas's draw phase and, quantized, in the transport below it, so a
 * frame of playback redraws the sung line and nothing else. It used
 * to be read in this composable's body, which recomposed the canvas,
 * the slider, the timer and both rows sixty times a second — the
 * preview's lag, and the highlight stuttering behind it.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun LyricVideoPreview(
    painter: LyricVideoPainter,
    sharpPainter: LyricVideoPainter? = null,
    song: com.lilybloom.music.data.model.Song,
    timeline: com.lilybloom.music.ui.player.ShareTimeline?,
    autoPlayAudio: Boolean,
    previewTick: State<Int>,
    frameModifier: Modifier,
) {
    val context = LocalContext.current
    if (timeline == null) {
        val stillPainter = sharpPainter ?: painter
        val still = remember(stillPainter) { stillPainter.render(null, null) }
        val stillImage = remember(still) { still.asImageBitmap() }
        Canvas(frameModifier) {
            previewTick.value
            // Repaint in place: an effect-slider drag on the still frame
            // answers at once instead of waiting for a rebuild.
            stillPainter.render(null, still)
            drawImage(
                image = stillImage,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                // Bilinear with mipmaps, as the poster preview
                // draws: Low alone aliases the downscale to the
                // canvas and the watermark mark goes burik.
                filterQuality = FilterQuality.Medium,
            )
        }
        return
    }
    val lengthMs = timeline.durationMs.coerceAtLeast(1L)
    val audio = remember(song.videoId) { LyricVideoAudio(context) }
    val playingState = remember(song.videoId) { mutableStateOf(autoPlayAudio) }
    val positionState = remember(timeline) { mutableLongStateOf(0L) }
    // The frame clock's own position, sub-millisecond, read only in the
    // canvas's draw phase. The transport keeps the whole-millisecond
    // holder above; the words follow this one.
    val displayedState = remember(timeline) { mutableFloatStateOf(0f) }
    val dragState = remember(timeline) { mutableStateOf<Long?>(null) }
    val audioUnavailableState = remember(timeline) { mutableStateOf(false) }
    var audioReady by remember(timeline) { mutableStateOf(false) }
    var resting by remember(timeline) { mutableStateOf(false) }
    val playingNow by rememberUpdatedState(playingState.value)

    DisposableEffect(audio) {
        onDispose { audio.release() }
    }
    // A new timeline is a new segment: load it from its start and play
    // it if the preview was playing, so the heard start and end always
    // match the picked lines. The old segment never sounds past this.
    LaunchedEffect(timeline) {
        positionState.longValue = 0L
        displayedState.floatValue = 0f
        dragState.value = null
        resting = false
        audioReady = false
        audioUnavailableState.value = false
        audio.onEnded = { resting = true }
        audio.onUnavailable = {
            audioReady = false
            audioUnavailableState.value = true
        }
        val loaded = audio.load(song, timeline, fromOutputMs = 0L, play = playingNow)
        audioReady = loaded
        audioUnavailableState.value = !loaded
    }
    // The clock. The audio's reported position is the authority, but
    // it arrives in whole milliseconds and, on many devices, in steps:
    // the same value for several frames, then a jump. Painting the
    // words straight off it made the karaoke sweep stutter and lag
    // behind the vocal. So the displayed position is extrapolated at
    // the frame's own pace between samples and pulled gently toward
    // each sample — never backwards, and snapped only on a real jump
    // (a seek, a segment change, a stall the sample has left behind).
    // While the audio buffers, the words hold with it instead of
    // running ahead. Where the audio could not be had, the same
    // extrapolation runs on a silent clock and says so under the
    // timer. The rest at the end holds the finished verse at the
    // total, then loops to the start. Paused, it sleeps instead of
    // asking for frames nobody needs.
    LaunchedEffect(timeline) {
        var displayedMs = 0f
        var lastFrame = 0L
        var lastWrittenMs = 0L
        var anchorStale = true
        var seeking = false
        var seekWaitMs = 0f
        var restStartFrame: Long? = null
        var lastPublishFrame = 0L
        fun publish(force: Boolean = false, frame: Long = 0L) {
            // Thirty frames a second while playing: the painter is
            // software on the interface thread, and a 90 or 120 Hz
            // phone asking it for every vsync was the preview lag.
            // Pause, seek, rest and scrub publish at once.
            if (!force && frame != 0L && playingNow && !resting &&
                lastPublishFrame != 0L &&
                frame - lastPublishFrame < 33_333_333L
            ) {
                return
            }
            if (frame != 0L) lastPublishFrame = frame
            displayedMs = displayedMs.coerceIn(0f, lengthMs.toFloat())
            if (displayedState.floatValue != displayedMs) {
                displayedState.floatValue = displayedMs
            }
            val rounded = displayedMs.roundToLong()
            if (positionState.longValue != rounded) {
                positionState.longValue = rounded
            }
            lastWrittenMs = rounded
        }
        while (true) {
            if (!playingNow && !resting) {
                // A seek while paused lands at once, not on resume.
                if (positionState.longValue != lastWrittenMs) {
                    displayedMs = positionState.longValue.toFloat()
                    publish()
                }
                anchorStale = true
                lastFrame = 0L
                delay(120L)
                continue
            }
            withFrameNanos { frame ->
                val dtMs = if (lastFrame == 0L) {
                    0f
                } else {
                    ((frame - lastFrame) / 1_000_000f).coerceIn(0f, 50f)
                }
                lastFrame = frame
                // A seek or restart written from outside the clock:
                // show the target now and let the audio catch up,
                // rather than flashing the old position until the
                // player's seek lands.
                if (positionState.longValue != lastWrittenMs) {
                    displayedMs = positionState.longValue.toFloat()
                    seeking = true
                    seekWaitMs = 0f
                    anchorStale = false
                }
                when {
                    resting -> {
                        displayedMs = lengthMs.toFloat()
                        publish()
                        val since = restStartFrame ?: frame.also { restStartFrame = it }
                        if ((frame - since) / 1_000_000L >= PREVIEW_REST_MS) {
                            restStartFrame = null
                            resting = false
                            displayedMs = 0f
                            publish()
                            seeking = true
                            seekWaitMs = 0f
                            if (audioReady) {
                                audio.seekToOutput(0L)
                                if (playingNow) audio.play()
                            }
                        }
                    }
                    !audioReady && !audioUnavailableState.value -> {
                        // The segment is still loading: hold the frame
                        // where it is rather than running a silent clock
                        // the audio would then jump back.
                        publish()
                    }
                    audioReady -> {
                        val sample = audio.outputPositionMs()
                            .coerceIn(0L, lengthMs)
                        when {
                            seeking -> {
                                if (playingNow) displayedMs += dtMs
                                seekWaitMs += dtMs
                                val error = sample - displayedMs
                                if (error in -240f..240f) {
                                    seeking = false
                                } else if (seekWaitMs > 600f) {
                                    // The seek never landed where it was
                                    // sent; the audio is the authority.
                                    seeking = false
                                    displayedMs = sample.toFloat()
                                }
                            }
                            anchorStale -> {
                                // Resuming: never step the words back
                                // to a sample the extrapolation had
                                // already passed; hold and let the
                                // audio catch up. A sample far away
                                // is a seek the clock did not write.
                                val error = sample - displayedMs
                                displayedMs = if (error in -240f..240f) {
                                    maxOf(displayedMs, sample.toFloat())
                                } else {
                                    sample.toFloat()
                                }
                                anchorStale = false
                            }
                            audio.isPlaying -> {
                                // Extrapolate at the frame's pace
                                // and pull toward the sample: the
                                // sample arrives stepped, and
                                // painting it raw held the words
                                // then jumped them. A sample far
                                // ahead is a jump; a sample far
                                // behind holds the frame until the
                                // audio catches up, never backwards.
                                val predicted = displayedMs + dtMs
                                val error = sample - predicted
                                displayedMs = when {
                                    error > 240f -> sample.toFloat()
                                    error < -240f -> displayedMs
                                    else -> maxOf(
                                        displayedMs,
                                        predicted + error * 0.25f,
                                    )
                                }
                            }
                            else -> {
                                // Buffering: hold with the audio.
                            }
                        }
                        publish(frame = frame)
                        if (sample >= lengthMs && !seeking) resting = true
                    }
                    else -> {
                        // The silent clock: the same frame-paced
                        // extrapolation, with no sample to answer to.
                        if (anchorStale) {
                            anchorStale = false
                        } else {
                            displayedMs += dtMs
                        }
                        if (displayedMs >= lengthMs) {
                            displayedMs = lengthMs.toFloat()
                            publish(force = true)
                            resting = true
                        } else {
                            publish(frame = frame)
                        }
                    }
                }
            }
        }
    }
    val previewBitmap = remember(painter) {
        Bitmap.createBitmap(painter.width, painter.height, Bitmap.Config.ARGB_8888)
    }
    val previewImage = remember(previewBitmap) { previewBitmap.asImageBitmap() }
    val sharpBitmap = remember(sharpPainter) {
        sharpPainter?.let {
            Bitmap.createBitmap(it.width, it.height, Bitmap.Config.ARGB_8888)
        }
    }
    val sharpImage = remember(sharpBitmap) { sharpBitmap?.asImageBitmap() }
    val chromeBitmap = remember(sharpPainter) {
        sharpPainter?.let {
            Bitmap.createBitmap(it.width, it.height, Bitmap.Config.ARGB_8888)
        }
    }
    val chromeImage = remember(chromeBitmap) { chromeBitmap?.asImageBitmap() }
    val onTogglePlay = remember(audio, timeline) {
        {
            if (playingState.value) {
                playingState.value = false
                audio.pause()
            } else {
                if (resting || positionState.longValue >= lengthMs) {
                    resting = false
                    positionState.longValue = 0L
                    displayedState.floatValue = 0f
                    if (audioReady) audio.seekToOutput(0L)
                }
                playingState.value = true
                if (audioReady) audio.play()
            }
            Unit
        }
    }
    val onSeekFinished = remember(audio, timeline) {
        { target: Long ->
            resting = false
            positionState.longValue = target.coerceIn(0L, lengthMs)
            displayedState.floatValue = positionState.longValue.toFloat()
            if (audioReady) {
                audio.seekToOutput(positionState.longValue)
                if (playingState.value) audio.play() else audio.pause()
            }
            Unit
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(frameModifier) {
            // Read in the draw phase only: a new position or an effect
            // tick redraws this canvas, recomposing nothing.
            previewTick.value
            val shownMs = (dragState.value?.toFloat() ?: displayedState.floatValue)
                .coerceIn(0f, lengthMs.toFloat())
            // Playing runs the lite painter; pause, scrub and the rest
            // at the end swap to the sharp painter where one stands
            // (Code), so the still frame is full sharp, neighbours and
            // all, while motion keeps its light 30fps frame.
            val lite = playingState.value && dragState.value == null && !resting
            val activePainter = if (lite) painter else sharpPainter ?: painter
            val activeBitmap = if (activePainter === painter) {
                previewBitmap
            } else {
                sharpBitmap ?: previewBitmap
            }
            val activeImage = if (activePainter === painter) {
                previewImage
            } else {
                sharpImage ?: previewImage
            }
            painter.previewLite = lite
            activePainter.renderPrecise(
                timeline.trackMsAtFloat((shownMs * 1000f).roundToLong()),
                activeBitmap,
            )
            drawImage(
                image = activeImage,
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                // Bilinear with mipmaps, as the poster preview
                // draws: Low alone aliases the downscale to the
                // canvas and the watermark mark goes burik.
                filterQuality = FilterQuality.Medium,
            )
            // Playing Code: the lite frame carries no header or
            // watermark; the sharp painter's chrome lays over it at
            // full frame size, so small type stays tajam in motion.
            if (lite && sharpPainter != null && chromeBitmap != null &&
                chromeImage != null
            ) {
                sharpPainter.renderCodeChrome(
                    timeline.trackMsAtFloat((shownMs * 1000f).roundToLong()),
                    chromeBitmap,
                )
                drawImage(
                    image = chromeImage,
                    dstSize = IntSize(
                        size.width.roundToInt(), size.height.roundToInt(),
                    ),
                    filterQuality = FilterQuality.Medium,
                )
            }
        }
        PreviewTransport(
            positionState = positionState,
            dragState = dragState,
            playingState = playingState,
            audioUnavailableState = audioUnavailableState,
            lengthMs = lengthMs,
            timeline = timeline,
            onTogglePlay = onTogglePlay,
            onSeekFinished = onSeekFinished,
        )
    }
}

/**
 * The preview's play button, seek slider and timers. The position is
 * read here quantized to a tenth of a second, so this row recomposes
 * ten times a second while the sung line above it still moves every
 * frame; its parameters are stable holders and remembered callbacks,
 * so the sticky frame's scroll recomposition skips it entirely.
 */
@Composable
private fun PreviewTransport(
    positionState: State<Long>,
    dragState: MutableState<Long?>,
    playingState: State<Boolean>,
    audioUnavailableState: State<Boolean>,
    lengthMs: Long,
    timeline: com.lilybloom.music.ui.player.ShareTimeline,
    onTogglePlay: () -> Unit,
    onSeekFinished: (Long) -> Unit,
) {
    val shownMs by remember(positionState, dragState, lengthMs) {
        derivedStateOf {
            val raw = (dragState.value ?: positionState.value).coerceIn(0L, lengthMs)
            // The end itself is shown exactly, not rounded down from it.
            if (raw >= lengthMs) lengthMs else (raw / 100L) * 100L
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    )
                    .clickable(role = Role.Button, onClick = onTogglePlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (playingState.value) {
                        Icons.Rounded.Pause
                    } else {
                        Icons.Rounded.PlayArrow
                    },
                    contentDescription = stringResource(
                        if (playingState.value) R.string.pause else R.string.play,
                    ),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
            LiquidBubbleSlider(
                value = shownMs.toFloat(),
                onValueChange = { raw ->
                    // The frame follows the finger to the millisecond;
                    // only the timer row below quantizes its reading.
                    dragState.value = raw.roundToInt().toLong()
                },
                onValueChangeFinished = {
                    dragState.value?.let(onSeekFinished)
                    dragState.value = null
                },
                valueRange = 0f..lengthMs.toFloat(),
                bubbleLabel = formatClockMs(shownMs),
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${formatClockMs(shownMs)} / ${formatClockMs(lengthMs)}",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            // The stretch of the song itself the video carries, in
            // song time, beside the elapsed timer. It moves with the
            // picked lines, because the timeline does.
            val segmentStart = timeline.segments.firstOrNull()?.first
            val segmentEnd = timeline.segments.lastOrNull()?.second
            if (segmentStart != null && segmentEnd != null) {
                Text(
                    text = stringResource(
                        R.string.poster_sound_range,
                        formatClockMs(segmentStart),
                        formatClockMs(segmentEnd),
                    ),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (audioUnavailableState.value) {
            Note(stringResource(R.string.lyric_video_preview_silent))
        }
    }
}

/**
 * This mode's font dropdown: the current face named on a row, opening
 * the shared elegant popup — search, built-in and system faces with a
 * lyric preview in each, imported files, and import right in the popup.
 * The pick is this video's own; the global Settings font is untouched,
 * except that an imported file joins the shared store for every mode.
 */
@Composable
private fun FontPickerRow(
    options: LyricVideoOptions,
    onSelect: (LyricVideoFont, String?) -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var open by remember { mutableStateOf(false) }
    val label = if (options.font == LyricVideoFont.IMPORTED) {
        remember(options.importedFontPath) {
            ImportedFonts.list(context)
                .firstOrNull { it.path == options.importedFontPath }?.name
        } ?: stringResource(R.string.imported_font_title)
    } else {
        val builtIn = BuiltInLyricFonts.firstOrNull { it.id == options.font.catalogId }
        if (builtIn != null) {
            stringResource(builtIn.labelRes)
        } else {
            stringResource(R.string.lyric_video_font_app)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(14.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                glassAlpha = 0.42f,
            )
            .clickable(role = Role.Button) {
                haptics.play(Haptic.Tap)
                open = true
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = stringResource(R.string.lyric_video_font),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
    if (open) {
        LyricFontPickerPopup(
            title = stringResource(R.string.lyric_video_font),
            selectedChoice = options.font.catalogId,
            selectedImportedPath = options.importedFontPath,
            onSelect = { choiceId, path ->
                onSelect(lyricVideoFontForCatalogId(choiceId), path)
            },
            onDismiss = { open = false },
        )
    }
}

/** "1:23" (or "1:02:03") for a moment in milliseconds. */
private fun formatClockMs(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return if (total >= 3600L) {
        "%d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
    } else {
        "%d:%02d".format(total / 60, total % 60)
    }
}

/**
 * One non-time slider with its signed percent beside the label: the
 * middle of the track is 0%, the left end -100% and the right end +100%,
 * so left always reads minus and right always reads plus. The preview's
 * time slider above keeps its mm:ss timer instead.
 */
@Composable
private fun SignedPercentSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit = onValueChange,
) {
    // The drag lives here until it is released: the label and thumb
    // follow the finger from local state, [onValueChange] previews
    // the value where it is shown, and only the release commits it
    // to the caller's state.
    var local by remember(value) { mutableStateOf(value) }
    val centre = (valueRange.start + valueRange.endInclusive) / 2f
    val half = (valueRange.endInclusive - valueRange.start) / 2f
    val percent = if (half > 0f) {
        ((local - centre) / half * 100f).roundToInt().coerceIn(-100, 100)
    } else {
        0
    }
    Column(modifier = Modifier.fillMaxWidth().padding(start = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (percent > 0) "+$percent%" else "$percent%",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LiquidBubbleSlider(
            value = local,
            onValueChange = {
                local = it
                onValueChange(it)
            },
            onValueChangeFinished = { onValueChangeFinished(local) },
            valueRange = valueRange,
            centreMark = true,
            bubbleLabel = if (percent > 0) "+$percent%" else "$percent%",
        )
    }
}

/**
 * Whether the Appearance Liquid Glass setting is on and this device can
 * draw it. The studio's control surfaces read it to thin their fills and
 * wear the glass rim (see [liquidGlassRim]); the selected white state is
 * untouched either way, and nothing here samples the backdrop, so the
 * preview's frame budget is spent on the preview.
 */
@Composable
private fun lyricGlassOn(): Boolean =
    LocalLiquidGlassEnabled.current && isGlassSupported()

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    )
}

/**
 * The card styles on offer, in the order the picker lists them: the
 * glass family first, then the neutrals. Labels without a string
 * resource yet are marked for the strings pass; the rest reuse the
 * lyric video and poster strings that already say the same thing.
 */
@Composable
private fun cardStyleChoices(): List<Pair<LyricVideoCardStyle, String>> = listOf(
    LyricVideoCardStyle.GLASS to stringResource(R.string.lyric_video_card_glass),
    LyricVideoCardStyle.FROST to stringResource(R.string.lyric_video_card_frost),
    LyricVideoCardStyle.SMOKE to stringResource(R.string.lyric_video_card_smoke),
    LyricVideoCardStyle.PORCELAIN to stringResource(R.string.lyric_video_card_porcelain),
    LyricVideoCardStyle.NOIR to stringResource(R.string.poster_bg_noir),
    LyricVideoCardStyle.SOLID to stringResource(R.string.lyric_video_card_solid),
    LyricVideoCardStyle.TINTED to stringResource(R.string.lyric_video_card_tinted),
    LyricVideoCardStyle.OUTLINE to stringResource(R.string.lyric_video_card_outline),
)

/** The backgrounds on offer: artwork first, then colour, then neutrals. */
@Composable
private fun backgroundChoices(): List<Pair<LyricVideoBackground, String>> = listOf(
    LyricVideoBackground.GLASS to stringResource(R.string.lyric_video_background_glass),
    LyricVideoBackground.ARTWORK_BLUR to stringResource(R.string.poster_bg_blur),
    LyricVideoBackground.ARTWORK_SHARP to stringResource(R.string.lyric_video_background_artwork_sharp),
    LyricVideoBackground.ARTWORK_MONO to stringResource(R.string.lyric_video_background_artwork_mono),
    LyricVideoBackground.DOMINANT to
        stringResource(R.string.lyric_video_background_dominant),
    LyricVideoBackground.GRADIENT to
        stringResource(R.string.lyric_video_background_gradient),
    LyricVideoBackground.MESH to stringResource(R.string.poster_bg_mesh),
    LyricVideoBackground.PORCELAIN to stringResource(R.string.lyric_video_background_porcelain),
    LyricVideoBackground.NOIR to stringResource(R.string.poster_bg_noir),
    LyricVideoBackground.PLAIN to stringResource(R.string.lyric_video_background_plain),
    LyricVideoBackground.CUSTOM to stringResource(R.string.lyric_video_background_custom),
)

/** The sung-word effects on offer. */
@Composable
private fun effectChoices(): List<Pair<LyricVideoEffect, String>> = listOf(
    LyricVideoEffect.NONE to stringResource(R.string.lyric_video_effect_none),
    LyricVideoEffect.GLOW to stringResource(R.string.lyric_video_effect_glow),
    LyricVideoEffect.KARAOKE to stringResource(R.string.lyric_video_effect_karaoke),
    LyricVideoEffect.UNDERLINE to stringResource(R.string.lyric_video_effect_underline),
    LyricVideoEffect.HIGHLIGHT to stringResource(R.string.lyric_video_effect_highlight),
    LyricVideoEffect.RISE to stringResource(R.string.lyric_video_effect_rise),
    LyricVideoEffect.SPOTLIGHT to stringResource(R.string.lyric_video_effect_spotlight),
    LyricVideoEffect.SHIMMER to stringResource(R.string.poster_effect_shimmer),
    LyricVideoEffect.WAVE to stringResource(R.string.lyric_video_effect_wave),
    LyricVideoEffect.PULSE to stringResource(R.string.lyric_video_effect_pulse),
)

/** The motion styles on offer, in the shared picker's order. */
@Composable
private fun motionStyleChoices(): List<Pair<LyricMotionStyle, String>> = listOf(
    LyricMotionStyle.KaraokeSweep to stringResource(R.string.lyric_motion_karaoke_sweep),
    LyricMotionStyle.WordRise to stringResource(R.string.lyric_motion_word_rise),
    LyricMotionStyle.Wave to stringResource(R.string.lyric_motion_wave),
    LyricMotionStyle.Zoom to stringResource(R.string.lyric_motion_zoom),
    LyricMotionStyle.Blur to stringResource(R.string.lyric_motion_blur),
    LyricMotionStyle.Glitch to stringResource(R.string.lyric_motion_glitch),
    LyricMotionStyle.Bounce to stringResource(R.string.lyric_motion_bounce),
    LyricMotionStyle.Typewriter to stringResource(R.string.lyric_motion_typewriter),
    LyricMotionStyle.Flip to stringResource(R.string.lyric_motion_flip),
    LyricMotionStyle.Rotate to stringResource(R.string.lyric_motion_rotate),
    LyricMotionStyle.WordScale to stringResource(R.string.lyric_motion_word_scale),
    LyricMotionStyle.WordColor to stringResource(R.string.lyric_motion_word_color),
    LyricMotionStyle.Underline to stringResource(R.string.lyric_motion_underline),
    LyricMotionStyle.Float to stringResource(R.string.lyric_motion_float),
    LyricMotionStyle.Particles to stringResource(R.string.lyric_motion_particles),
    LyricMotionStyle.BeatShake to stringResource(R.string.lyric_motion_beat_shake),
    LyricMotionStyle.SplitLetters to stringResource(R.string.lyric_motion_split_letters),
    LyricMotionStyle.CodeEditor to stringResource(R.string.lyric_motion_code_editor),
)

/**
 * The shared lyric motion style as a dropdown, the one picker both
 * the Kartu and Efek tabs show. It only reports the pick; the caller
 * writes it to the options and the shared setting, so the two tabs
 * can never disagree about what was chosen.
 */
@Composable
private fun MotionStyleDropdown(
    selected: LyricMotionStyle,
    onSelect: (LyricMotionStyle) -> Unit,
) {
    val choices = motionStyleChoices()
    StylePickerRow(
        title = stringResource(R.string.lyric_motion_style),
        choices = choices,
        selectedIndex = choices.indexOfFirst { it.first == selected },
        onSelect = { index -> onSelect(choices[index].first) },
    )
}

/**
 * One staging axis of the code screen as a signed percent: the
 * middle of the track is 0 (upright for the lean, flat for the
 * depth), the ends stage it fully either way. Both open as
 * persisted, and only the code screen moves; the header pill and
 * watermark stay upright. Dragging previews on the live painter;
 * releasing commits to the options, the export and the persisted
 * value, so preview and export stage by the same percent.
 */
@Composable
private fun CodePercentSliderRow(
    label: String,
    value: Int,
    onPreview: (Int) -> Unit,
    onCommit: (Int) -> Unit,
) {
    SignedPercentSliderRow(
        label = label,
        value = value.toFloat(),
        valueRange = -100f..100f,
        onValueChange = { onPreview(it.roundToInt().coerceIn(-100, 100)) },
        onValueChangeFinished = { onCommit(it.roundToInt().coerceIn(-100, 100)) },
    )
}

/**
 * The watermark template positions on offer, in the shared order both
 * studios list them: bottom centre first, the default. Every option
 * still draws the mandatory mark; there is no off choice.
 */
@Composable
private fun watermarkChoices(): List<Pair<WatermarkPosition, String>> =
    WatermarkPosition.entries.map { it to stringResource(it.labelRes) }

/**
 * One style choice as a row that opens the app's elegant popup — the
 * updater alert's card, wide like the poster studio's song picker —
 * with every variation listed and the chosen one in white with its
 * check. A dozen backgrounds as chips would wrap into a wall; the popup
 * keeps the tab calm and the preview in sight behind it.
 */
@Composable
private fun <T> StylePickerRow(
    title: String,
    choices: List<Pair<T, String>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val haptics = rememberHaptics()
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(14.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                glassAlpha = 0.42f,
            )
            .clickable(role = Role.Button) {
                haptics.play(Haptic.Tap)
                open = true
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = choices.getOrNull(selectedIndex)?.second.orEmpty(),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
    if (open) {
        IosAlertPopup(onDismiss = { open = false }, widthFraction = 0.86f) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                )
                choices.forEachIndexed { index, choice ->
                    val isSelected = index == selectedIndex
                    val rowBackground by animateColorAsState(
                        targetValue = if (isSelected) {
                            StudioSelectedBackground
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        },
                        animationSpec = tween(220),
                        label = "stylePickerRowBackground",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(rowBackground)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.outlineVariant
                                } else {
                                    Color.Transparent
                                },
                                shape = RoundedCornerShape(14.dp),
                            )
                            .liquidGlassRim(RoundedCornerShape(14.dp))
                            .clickable(role = Role.RadioButton) {
                                haptics.play(Haptic.Select)
                                onSelect(index)
                                open = false
                            }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = choice.second,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected) {
                                FontWeight.Bold
                            } else {
                                FontWeight.Normal
                            },
                            color = if (isSelected) {
                                StudioSelectedForeground
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = StudioSelectedForeground,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The five stagings on one row that never wraps, Code beside Card.
 * The row is shared out by label length (Player card is the long name
 * and takes the wider share) at a smaller label size, so all five
 * stand visible on a phone instead of the last one dropping to a
 * second row under Focus.
 */
@Composable
private fun StyleChipRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    // Shares by position, matching the staging order: Focus, Lyrics,
    // Player card, Card, Code.
    val shares = listOf(1f, 1.05f, 1.55f, 0.85f, 0.85f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            val glassOn = lyricGlassOn()
            val chipBackground by animateColorAsState(
                targetValue = if (isSelected) {
                    StudioSelectedBackground
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(
                        alpha = if (glassOn) 0.40f else 0.65f,
                    )
                },
                animationSpec = tween(220),
                label = "lyricStyleChipBackground",
            )
            val chipForeground by animateColorAsState(
                targetValue = if (isSelected) {
                    StudioSelectedForeground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = tween(220),
                label = "lyricStyleChipForeground",
            )
            Box(
                modifier = Modifier
                    .weight(shares.getOrElse(index) { 1f })
                    .clip(RoundedCornerShape(50))
                    .background(chipBackground)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.outlineVariant
                        } else {
                            Color.Transparent
                        },
                        shape = RoundedCornerShape(50),
                    )
                    .liquidGlassRim(RoundedCornerShape(50))
                    .clickable(role = Role.RadioButton) { onSelect(index) }
                    .padding(horizontal = 4.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = chipForeground,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Choice chips that wrap, for the five weights a segmented row would crush. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            val glassOn = lyricGlassOn()
            val chipBackground by animateColorAsState(
                targetValue = if (isSelected) {
                    StudioSelectedBackground
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(
                        alpha = if (glassOn) 0.40f else 0.65f,
                    )
                },
                animationSpec = tween(220),
                label = "lyricChipBackground",
            )
            val chipForeground by animateColorAsState(
                targetValue = if (isSelected) {
                    StudioSelectedForeground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = tween(220),
                label = "lyricChipForeground",
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(chipBackground)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.outlineVariant
                        } else {
                            Color.Transparent
                        },
                        shape = RoundedCornerShape(50),
                    )
                    .liquidGlassRim(RoundedCornerShape(50))
                    .clickable(role = Role.RadioButton) { onSelect(index) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = chipForeground,
                )
            }
        }
    }
}

/** A small text action beside a section, such as select all. */
@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(50),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                glassAlpha = 0.45f,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** One step of the custom duration stepper. */
@Composable
private fun StepButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .lightweightLiquidGlass(
                shape = CircleShape,
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                glassAlpha = 0.45f,
            )
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A beat on the finished verse before the preview loops back to the start. */
private const val PREVIEW_REST_MS = 1_200L
