package com.lilybloom.music.ui.lyricvideo

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.player.exportLyricsVideo
import com.lilybloom.music.ui.player.saveVideoToGallery
import com.lilybloom.music.ui.player.shareVideoIntent
import com.lilybloom.music.ui.replay.ShareAction
import com.lilybloom.music.ui.screens.SegmentedControl
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The studio's tabs, in the order they are worked through. */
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
 * preview stays put at the top, the ratio sits under it, and the choices
 * are tabbed below (lyrics, card style, background, effects, export) with
 * Save and Share pinned at the foot, so no choice is a long scroll away
 * from the frame it changes.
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
    coverPreloaded: Boolean = false,
    onFirstFrameReady: () -> Unit = {},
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
    var options by remember(request) { mutableStateOf(LyricVideoOptions()) }
    var tab by remember(request) { mutableStateOf(LyricVideoTab.LYRICS) }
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
    // option never block the interface.
    var painter by remember(request) { mutableStateOf<LyricVideoPainter?>(null) }
    var painterFailed by remember(request) { mutableStateOf(false) }
    var painterAttempt by remember(request) { mutableIntStateOf(0) }
    var firstFrameReported by remember(request) { mutableStateOf(false) }
    LaunchedEffect(chosenLines, options, videoDark, coverLoaded, painterAttempt) {
        if (!coverLoaded) return@LaunchedEffect
        if (chosenLines.isEmpty()) {
            if (!firstFrameReported) {
                firstFrameReported = true
                firstFrameReady()
            }
            return@LaunchedEffect
        }
        try {
            painter = lyricVideoPainter(
                context = context,
                request = request,
                lines = chosenLines,
                options = options.copy(quality = LyricVideoQuality.P720),
                darkTheme = videoDark,
                segments = timeline?.segments.orEmpty(),
                cover = cover,
                coverLoaded = true,
            )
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

    Column(modifier = modifier.fillMaxSize()) {
        // Live preview on the song's clock, held at the top while the
        // choices scroll under it.
        val ratio = options.ratio.widthParts.toFloat() / options.ratio.heightParts
        val preview = Modifier
            .fillMaxWidth(0.92f)
            .wrapContentWidth()
            .height((LocalConfiguration.current.screenHeightDp * 0.30f).dp)
            .aspectRatio(ratio, matchHeightConstraintsFirst = true)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            val currentPainter = painter
            when {
                chosenLines.isEmpty() -> Box(modifier = preview, contentAlignment = Alignment.Center) {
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
                currentPainter == null -> Box(modifier = preview, contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> LyricVideoPreview(currentPainter, timeline?.durationMs, timeline, preview)
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val tabs = listOf(
                    LyricVideoTab.LYRICS to R.string.lyric_video_tab_lyrics,
                    LyricVideoTab.CARD_STYLE to R.string.poster_tab_card_style,
                    LyricVideoTab.BACKGROUND to R.string.poster_tab_background,
                    LyricVideoTab.EFFECTS to R.string.poster_tab_effects,
                    LyricVideoTab.EXPORT to R.string.lyric_video_tab_export,
                )
                tabs.forEach { (option, label) ->
                    TabChip(
                        label = stringResource(label),
                        selected = tab == option,
                    ) {
                        haptics.play(Haptic.Tap)
                        tab = option
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(2.dp))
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
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    },
                                )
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
                    SegmentedControl(
                        options = listOf(
                            stringResource(R.string.lyric_video_style_focus),
                            stringResource(R.string.lyric_video_style_lyrics),
                            stringResource(R.string.lyric_video_style_player_card),
                            stringResource(R.string.lyric_video_style_card),
                        ),
                        selectedIndex = options.style.ordinal,
                        onSelect = {
                            haptics.play(Haptic.Tap)
                            options = options.copy(style = LyricVideoStyle.entries[it])
                            saved = false
                        },
                    )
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
                    SectionLabel(stringResource(R.string.lyric_video_font))
                    SegmentedControl(
                        options = listOf(
                            stringResource(R.string.lyric_video_font_app),
                            stringResource(R.string.lyric_video_font_serif),
                            stringResource(R.string.lyric_video_font_system),
                        ),
                        selectedIndex = options.font.ordinal,
                        onSelect = {
                            haptics.play(Haptic.Tap)
                            options = options.copy(font = LyricVideoFont.entries[it])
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
                        ) {
                            options = options.copy(effectIntensity = it)
                            saved = false
                        }
                    }
                }

                LyricVideoTab.EXPORT -> {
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
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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

/**
 * The preview loop: the painter drawn every frame at the moment of the song
 * the loop has reached, resting a beat on the finished verse before it
 * starts again, with a seek slider and running timer under the frame.
 * Dragging the slider shows the frame at the dragged moment at once and
 * the loop carries on from there on release. A still frame, with no
 * slider, when the lines carry no timing to follow.
 */
@Composable
private fun LyricVideoPreview(
    painter: LyricVideoPainter,
    durationMs: Long?,
    timeline: com.lilybloom.music.ui.player.ShareTimeline?,
    modifier: Modifier,
) {
    if (timeline == null || durationMs == null) {
        val still = remember(painter) { painter.render(null, null) }
        Image(bitmap = still.asImageBitmap(), contentDescription = null, modifier = modifier)
        return
    }
    val lengthMs = durationMs.coerceAtLeast(1L)
    // The loop's clock: an anchor moment in the video and the frame it was
    // anchored on. A seek moves the anchor; the loop runs on from there.
    // Keyed on the timeline alone, so changing an option (which rebuilds
    // the painter) never sends the preview back to the start mid-drag.
    var anchorMs by remember(timeline) { mutableLongStateOf(0L) }
    var positionMs by remember(timeline) { mutableLongStateOf(0L) }
    var dragMs by remember(timeline) { mutableStateOf<Long?>(null) }
    LaunchedEffect(timeline, anchorMs) {
        val startFrame = withFrameNanos { it }
        val cycleMs = lengthMs + PREVIEW_REST_MS
        while (true) {
            withFrameNanos { frame ->
                val elapsed = anchorMs + (frame - startFrame) / 1_000_000L
                // The rest at the end holds the finished verse: the
                // thumb and timer sit at the total until the loop wraps.
                positionMs = (elapsed % cycleMs).coerceAtMost(lengthMs)
            }
        }
    }
    val shownMs = (dragMs ?: positionMs).coerceIn(0L, lengthMs)
    val previewBitmap = remember(painter) {
        Bitmap.createBitmap(painter.width, painter.height, Bitmap.Config.ARGB_8888)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(modifier) {
            val at = timeline.trackMsAt(shownMs * 1000L)
            painter.render(at, previewBitmap)
            drawImage(
                image = previewBitmap.asImageBitmap(),
                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                filterQuality = FilterQuality.Low,
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Slider(
                value = shownMs.toFloat(),
                onValueChange = { raw ->
                    // Land on the nearest tenth of a second; the frame
                    // above already renders the dragged moment.
                    dragMs = (raw / 100f).roundToInt() * 100L
                },
                onValueChangeFinished = {
                    dragMs?.let {
                        anchorMs = it
                        positionMs = it
                    }
                    dragMs = null
                },
                valueRange = 0f..lengthMs.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.onSurface,
                    activeTrackColor = MaterialTheme.colorScheme.onSurface,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                // song time, beside the elapsed timer.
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
        }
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
) {
    val centre = (valueRange.start + valueRange.endInclusive) / 2f
    val half = (valueRange.endInclusive - valueRange.start) / 2f
    val percent = if (half > 0f) {
        ((value - centre) / half * 100f).roundToInt().coerceIn(-100, 100)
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
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onSurface,
                activeTrackColor = MaterialTheme.colorScheme.onSurface,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        )
    }
}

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

/** A studio tab, in the poster studio's chip shape. */
@Composable
private fun TabChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) {
                    StudioSelectedBackground
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                },
            )
            .border(
                width = 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.outlineVariant
                } else {
                    Color.Transparent
                },
                shape = RoundedCornerShape(50),
            )
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) {
                StudioSelectedForeground
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
        )
    }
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
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) {
                                    StudioSelectedBackground
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                        .copy(alpha = 0.55f)
                                },
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.outlineVariant
                                } else {
                                    Color.Transparent
                                },
                                shape = RoundedCornerShape(14.dp),
                            )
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
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isSelected) {
                            StudioSelectedBackground
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.outlineVariant
                        } else {
                            Color.Transparent
                        },
                        shape = RoundedCornerShape(50),
                    )
                    .clickable(role = Role.RadioButton) { onSelect(index) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) {
                        StudioSelectedForeground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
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
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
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
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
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
