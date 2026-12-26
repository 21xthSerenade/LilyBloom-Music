package com.lilybloom.music.ui.lyricvideo

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.coerceAtLeast
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.StudioPillTab
import com.lilybloom.music.ui.components.StudioPillTabs
import com.lilybloom.music.ui.components.floatingBarInsets
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.player.saveVideoToGallery
import com.lilybloom.music.ui.player.shareVideoIntent
import com.lilybloom.music.ui.replay.ShareAction
import com.lilybloom.music.ui.screens.SegmentedControl
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.content.Context
import com.lilybloom.music.ui.haptics.Haptics
import com.lilybloom.music.ui.player.LyricsShareLine
import androidx.compose.foundation.layout.BoxScope
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun BoxScope.LyricVideoStudioPillTabs(
    haptics: Haptics,
    tabState: MutableState<LyricVideoTab>,
    exportSheetOpenState: MutableState<Boolean>,
) {
    var tab by tabState
    var exportSheetOpen by exportSheetOpenState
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricVideoExportSheet(
    context: Context,
    haptics: Haptics,
    request: LyricsShareRequest,
    chosenLines: List<LyricsShareLine>,
    outputDurationMs: Long,
    scope: CoroutineScope,
    videoFile: suspend () -> File?,
    exporting: Boolean,
    progress: Int?,
    optionsState: MutableState<LyricVideoOptions>,
    exportSheetOpenState: MutableState<Boolean>,
    savedState: MutableState<Boolean>,
    failedState: MutableState<Boolean>,
    savingState: MutableState<Boolean>,
    exportJobState: MutableState<Job?>,
) {
    var options by optionsState
    var exportSheetOpen by exportSheetOpenState
    var saved by savedState
    var failed by failedState
    var saving by savingState
    var exportJob by exportJobState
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

