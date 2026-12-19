package com.lilybloom.music.ui.lyricvideo

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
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
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.player.PlayerDrawer
import com.lilybloom.music.ui.player.exportLyricsVideo
import com.lilybloom.music.ui.player.saveVideoToGallery
import com.lilybloom.music.ui.player.shareVideoIntent
import com.lilybloom.music.ui.replay.ShareAction
import com.lilybloom.music.ui.screens.SegmentedControl
import dev.chrisbanes.haze.HazeState
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The lyric video studio: the picked lines, staged four ways, rendered as a
 * short video of the song segment with the words lighting word by word.
 *
 * It opens from the lyrics share sheet, so the favourite lines are already
 * chosen in the player; here they can be trimmed further, and everything else
 * (style, ratio, background, type, quality) is chosen against a live preview
 * running on the song's own clock. Rendering reuses the share video's
 * exporter, audio cut and all, at whatever quality was picked; there is no
 * device or plan gate on any of it. Progress is the encoder's own number, and
 * if the song's audio could not be cut the sheet says the video is silent
 * rather than letting that be discovered in the gallery.
 */
@Composable
internal fun LyricVideoSheet(
    hazeState: HazeState,
    request: LyricsShareRequest,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Which of the request's lines start picked, by index. Null picks them
     * all, as the share flow's already-chosen passage wants; the player's
     * menu hands over the whole song and preselects only the passage being
     * sung, leaving the rest listed for the listener to add.
     */
    initialSelected: Set<Int>? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    // The video follows the app's theme as it is actually shown, which the
    // colour scheme knows even when it differs from the system's.
    val videoDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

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

    // The sleeve, loaded once; every option change repaints from it.
    var cover by remember(request) { mutableStateOf<Bitmap?>(null) }
    var coverLoaded by remember(request) { mutableStateOf(false) }
    LaunchedEffect(request) {
        cover = request.artworkUrl?.let { loadLyricVideoCover(context, it) }
        coverLoaded = true
    }

    // Preview at 720p whatever the export quality: the same painter, fewer
    // pixels to redraw sixty times a second on the studio's clock.
    var painter by remember(request) { mutableStateOf<LyricVideoPainter?>(null) }
    LaunchedEffect(chosenLines, options, videoDark, coverLoaded) {
        if (!coverLoaded || chosenLines.isEmpty()) return@LaunchedEffect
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

    PlayerDrawer(
        hazeState = hazeState,
        title = stringResource(R.string.lyric_video_title),
        onDismiss = onDismiss,
        modifier = modifier,
        titleGap = 2.dp,
        maxHeight = (LocalConfiguration.current.screenHeightDp * 0.94f).dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.lyric_video_description),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
            )

            // Live preview on the song's clock.
            val ratio = options.ratio.widthParts.toFloat() / options.ratio.heightParts
            val preview = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentWidth()
                .height((LocalConfiguration.current.screenHeightDp * 0.30f).dp)
                .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.06f))
            val currentPainter = painter
            if (chosenLines.isEmpty()) {
                Box(modifier = preview, contentAlignment = Alignment.Center) {
                    Note(stringResource(R.string.lyric_video_pick_one))
                }
            } else if (currentPainter == null) {
                Box(modifier = preview, contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
            } else {
                LyricVideoPreview(currentPainter, timeline?.durationMs, timeline, preview)
            }

            if (timeline == null) {
                Note(stringResource(R.string.lyric_video_unsynced_note))
            }
            if (silent) {
                Note(stringResource(R.string.lyric_video_silent_note))
            }
            if (failed) {
                Text(
                    text = stringResource(R.string.lyric_video_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }

            // Favourite lines: trim or extend the player's pick before
            // rendering. Any number can be picked; the staging windows
            // them around the sung line instead of breaking.
            SectionLabel(stringResource(R.string.lyric_video_lines))
            Text(
                text = stringResource(R.string.lyric_video_lines_hint),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f),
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
                    color = Color.White.copy(alpha = 0.72f),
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
                        .background(Color.White.copy(alpha = if (isSelected) 0.14f else 0.05f))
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
                                if (isSelected) Color.White else Color.White.copy(alpha = 0.15f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color(0xFF121212),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Text(
                        text = line.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = if (isSelected) 1f else 0.66f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    line.startMs?.let { start ->
                        Text(
                            text = "%d:%02d".format(start / 60_000, (start / 1000) % 60),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.68f),
                        )
                    }
                }
            }
            if (chosenLines.isEmpty()) {
                Note(stringResource(R.string.lyric_video_pick_one))
            }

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

            SectionLabel(stringResource(R.string.lyric_video_ratio))
            SegmentedControl(
                options = LyricVideoRatio.entries.map { it.label },
                selectedIndex = options.ratio.ordinal,
                onSelect = {
                    haptics.play(Haptic.Tap)
                    options = options.copy(ratio = LyricVideoRatio.entries[it])
                    saved = false
                },
            )

            SectionLabel(stringResource(R.string.lyric_video_background))
            ChipRow(
                labels = listOf(
                    stringResource(R.string.lyric_video_background_glass),
                    stringResource(R.string.lyric_video_background_dominant),
                    stringResource(R.string.lyric_video_background_custom),
                    stringResource(R.string.lyric_video_background_plain),
                    stringResource(R.string.lyric_video_background_gradient),
                ),
                selectedIndex = options.background.ordinal,
                onSelect = {
                    haptics.play(Haptic.Tap)
                    options = options.copy(background = LyricVideoBackground.entries[it])
                    saved = false
                },
            )
            if (options.background == LyricVideoBackground.CUSTOM) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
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
                                        Color.White
                                    } else {
                                        Color.White.copy(alpha = 0.35f)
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
                                        Color(0xFF121212)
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

            SectionLabel(stringResource(R.string.lyric_video_card_style))
            ChipRow(
                labels = listOf(
                    stringResource(R.string.lyric_video_card_glass),
                    stringResource(R.string.lyric_video_card_solid),
                    stringResource(R.string.lyric_video_card_tinted),
                    stringResource(R.string.lyric_video_card_outline),
                ),
                selectedIndex = options.cardStyle.ordinal,
                onSelect = {
                    haptics.play(Haptic.Tap)
                    options = options.copy(cardStyle = LyricVideoCardStyle.entries[it])
                    saved = false
                },
            )

            SectionLabel(stringResource(R.string.lyric_video_effect))
            ChipRow(
                labels = listOf(
                    stringResource(R.string.lyric_video_effect_none),
                    stringResource(R.string.lyric_video_effect_glow),
                    stringResource(R.string.lyric_video_effect_karaoke),
                    stringResource(R.string.lyric_video_effect_wave),
                    stringResource(R.string.lyric_video_effect_pulse),
                ),
                selectedIndex = options.effect.ordinal,
                onSelect = {
                    haptics.play(Haptic.Tap)
                    options = options.copy(effect = LyricVideoEffect.entries[it])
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
                    StepButton(Icons.Rounded.Remove, stringResource(R.string.lyric_video_duration_shorter)) {
                        haptics.play(Haptic.Tap)
                        options = options.copy(
                            customDurationSeconds = (options.customDurationSeconds - 5)
                                .coerceAtLeast(MIN_CUSTOM_SECONDS),
                        )
                        saved = false
                    }
                    Text(
                        text = stringResource(
                            R.string.lyric_video_duration_seconds, options.customDurationSeconds,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    StepButton(Icons.Rounded.Add, stringResource(R.string.lyric_video_duration_longer)) {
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
                    "%d:%02d".format(outputDurationMs / 60_000, (outputDurationMs / 1000) % 60),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f),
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
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.18f),
                        )
                        Text(
                            text = stringResource(R.string.lyric_video_rendering, percent),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.18f),
                        )
                        Text(
                            text = stringResource(R.string.lyric_video_preparing),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                }
                ShareAction(
                    label = stringResource(R.string.cancel),
                    icon = Icons.Rounded.Close,
                    accent = false,
                    enabled = true,
                    plainFill = PlainFill,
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
                    plainFill = PlainFill,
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
 * starts again. A still frame when the lines carry no timing to follow.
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
    var elapsedNanos by remember(painter, timeline) { mutableLongStateOf(0L) }
    LaunchedEffect(painter, timeline) {
        val start = withFrameNanos { it }
        val lengthNanos = ((durationMs + PREVIEW_REST_MS).coerceAtLeast(1L)) * 1_000_000L
        while (true) withFrameNanos { elapsedNanos = (it - start) % lengthNanos }
    }
    val previewBitmap = remember(painter) {
        Bitmap.createBitmap(painter.width, painter.height, Bitmap.Config.ARGB_8888)
    }
    Canvas(modifier) {
        val at = timeline.trackMsAt(elapsedNanos / 1000L)
        painter.render(at, previewBitmap)
        drawImage(
            image = previewBitmap.asImageBitmap(),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.Low,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = Color.White.copy(alpha = 0.85f),
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.8f),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    )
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
                        if (isSelected) Color.White else Color.White.copy(alpha = 0.10f),
                    )
                    .clickable(role = Role.RadioButton) { onSelect(index) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) Color(0xFF121212) else Color.White.copy(alpha = 0.85f),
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
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.9f),
        )
    }
}

/** One step of the custom duration stepper. */
@Composable
private fun StepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

private val PlainFill = Color.White.copy(alpha = 0.10f)

/** A beat on the finished verse before the preview loops back to the start. */
private const val PREVIEW_REST_MS = 1_200L
