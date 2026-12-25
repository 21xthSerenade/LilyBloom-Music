package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import android.graphics.Typeface
import android.widget.TextView
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GifBox
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MotionPhotosOn
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidGlassRim
import com.lilybloom.music.ui.components.StudioPillTab
import com.lilybloom.music.ui.components.StudioPillTabs
import com.lilybloom.music.ui.components.TopBarContentHeight
import com.lilybloom.music.ui.components.floatingBarInsets
import com.lilybloom.music.ui.replay.year.BestParts
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.ui.watermark.WatermarkPreference
import com.lilybloom.music.ui.watermark.labelRes
import com.lilybloom.music.data.model.POSTER_ART_PX
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import java.io.File
import java.util.Locale
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ExportSection(
    ratio: PosterRatio,
    kind: PosterExportKind,
    onKindChange: (PosterExportKind) -> Unit,
    durationSeconds: Int,
    onDurationChange: (Int) -> Unit,
    silent: Boolean,
    onSilentChange: (Boolean) -> Unit,
    audioSong: Song?,
    onAudioSongChange: (Song) -> Unit,
    selectedSongs: List<Song>,
    recent: List<Song>,
    library: List<Song>,
    previewingAudio: Boolean,
    onToggleAudioPreview: () -> Unit,
    audioStartSeconds: Float,
    onAudioStartChange: (Float) -> Unit,
    previewPositionSeconds: State<Float>,
    onAudioSeek: (Float) -> Unit,
    shortSide: Int,
    onShortSideChange: (Int) -> Unit,
    frameRate: Int,
    onFrameRateChange: (Int) -> Unit,
    exporting: Boolean,
    exportProgress: State<Int>,
    onExport: (ExportAction) -> Unit,
) {
    val context = LocalContext.current
    var customDurationOpen by remember { mutableStateOf(false) }
    var customDurationText by remember(durationSeconds) {
        mutableStateOf(durationSeconds.toString())
    }
    var audioPickerOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel(stringResource(R.string.poster_export))
        // The export format as an even 2x2 grid: image, motion photo,
        // GIF, video, every cell the same width whatever its label.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip(
                label = stringResource(R.string.poster_export_image),
                selected = kind == PosterExportKind.IMAGE,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.IMAGE) }
            ChoiceChip(
                label = stringResource(R.string.poster_export_motion_photo),
                selected = kind == PosterExportKind.MOTION,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.MOTION) }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip(
                label = stringResource(R.string.poster_export_gif),
                selected = kind == PosterExportKind.GIF,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.GIF) }
            ChoiceChip(
                label = stringResource(R.string.poster_export_video),
                selected = kind == PosterExportKind.VIDEO,
                modifier = Modifier.weight(1f),
            ) { onKindChange(PosterExportKind.VIDEO) }
        }
        if (kind == PosterExportKind.MOTION) {
            Text(
                stringResource(R.string.poster_export_motion_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (kind != PosterExportKind.IMAGE) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(stringResource(R.string.poster_duration))
                Text(
                    formatClock(durationSeconds.toFloat()),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                POSTER_DURATIONS.forEach { seconds ->
                    ChoiceChip(
                        label = stringResource(R.string.poster_seconds, seconds),
                        selected = durationSeconds == seconds && !customDurationOpen,
                        modifier = Modifier.weight(1f),
                    ) {
                        customDurationOpen = false
                        onDurationChange(seconds)
                    }
                }
                ChoiceChip(
                    label = stringResource(R.string.poster_duration_custom),
                    selected = customDurationOpen || durationSeconds !in POSTER_DURATIONS,
                    modifier = Modifier.weight(1f),
                ) { customDurationOpen = true }
            }
            if (customDurationOpen) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customDurationText,
                        onValueChange = { input ->
                            customDurationText = input.filter { it.isDigit() }.take(9)
                        },
                        placeholder = {
                            Text(stringResource(R.string.poster_duration_custom_hint))
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    ChoiceChip(
                        label = stringResource(R.string.done),
                        selected = true,
                        modifier = Modifier.weight(0.45f),
                    ) {
                        val seconds = customDurationText.toIntOrNull()
                        if (seconds == null || seconds <= 0) {
                            Toast.makeText(
                                context,
                                R.string.poster_duration_invalid,
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            onDurationChange(seconds)
                        }
                    }
                }
            }
        }
        if (kind == PosterExportKind.VIDEO || kind == PosterExportKind.MOTION) {
            SectionLabel(stringResource(R.string.poster_sound))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    label = stringResource(R.string.poster_sound_song),
                    selected = !silent,
                    modifier = Modifier.weight(1f),
                ) { onSilentChange(false) }
                ChoiceChip(
                    label = stringResource(R.string.poster_sound_silent),
                    selected = silent,
                    modifier = Modifier.weight(1f),
                ) { onSilentChange(true) }
            }
            if (!silent) {
                val song = audioSong ?: selectedSongs.firstOrNull()
                if (song != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .clickable { audioPickerOpen = true }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AsyncImage(
                            model = song.artworkAt(ROW_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                            Text(
                                song.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                        }
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(
                                R.string.poster_sound_choose_song,
                            ),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                val songDurationSeconds = parseDurationSeconds(song?.durationText)
                val songSeconds = (songDurationSeconds ?: 240).toFloat()
                val maxStart = (songSeconds - durationSeconds).coerceAtLeast(0f)
                var findingBestPart by remember { mutableStateOf(false) }
                val exportScope = rememberCoroutineScope()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionChip(
                        icon = if (previewingAudio) {
                            Icons.Rounded.Stop
                        } else {
                            Icons.Rounded.PlayArrow
                        },
                        label = stringResource(
                            if (previewingAudio) {
                                R.string.poster_sound_stop_preview
                            } else {
                                R.string.poster_sound_preview
                            },
                        ),
                        modifier = Modifier.weight(1f),
                    ) { onToggleAudioPreview() }
                    ActionChip(
                        icon = Icons.Rounded.Star,
                        label = if (findingBestPart) stringResource(R.string.poster_best_part) + "…" else stringResource(R.string.poster_best_part),
                        modifier = Modifier.weight(1f),
                        enabled = !findingBestPart && song != null,
                    ) {
                        val target = song ?: return@ActionChip
                        findingBestPart = true
                        exportScope.launch {
                            val best = runCatching {
                                BestParts.startFor(context, target)
                            }.getOrNull()
                            findingBestPart = false
                            if (best != null) {
                                val start = (best.startMs / 1000f)
                                    .roundToInt()
                                    .toFloat()
                                    .coerceIn(0f, maxStart)
                                if (previewingAudio) {
                                    onAudioSeek(start)
                                } else {
                                    onAudioStartChange(start)
                                }
                            }
                        }
                    }
                }
                var dragSeconds by remember { mutableStateOf<Float?>(null) }
                LaunchedEffect(previewingAudio) { dragSeconds = null }
                val shownStart = dragSeconds ?: audioStartSeconds
                val currentSeconds = dragSeconds
                    ?: if (previewingAudio) {
                        previewPositionSeconds.value.coerceIn(
                            audioStartSeconds,
                            audioStartSeconds + durationSeconds,
                        )
                    } else {
                        audioStartSeconds
                    }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.poster_start_point),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        stringResource(
                            R.string.poster_sound_range,
                            formatClock(shownStart),
                            formatClock(shownStart + durationSeconds),
                        ),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                PosterIosSlider(
                    value = currentSeconds.coerceIn(0f, songSeconds.coerceAtLeast(1f)),
                    onValueChange = { raw ->
                        val target = raw.roundToInt().toFloat()
                            .coerceIn(0f, maxStart)
                        dragSeconds = target
                        if (!previewingAudio) onAudioStartChange(target)
                    },
                    onValueChangeFinished = {
                        val target = dragSeconds
                        dragSeconds = null
                        if (previewingAudio && target != null) onAudioSeek(target)
                    },
                    valueRange = 0f..songSeconds.coerceAtLeast(1f),
                    bubbleLabel = formatClock(shownStart),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        formatClock(currentSeconds),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        formatClock(shownStart + durationSeconds),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SectionLabel(stringResource(R.string.poster_fps))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                POSTER_FRAME_RATES.forEach { fps ->
                    ChoiceChip(
                        label = "$fps",
                        selected = frameRate == fps,
                        modifier = Modifier.weight(1f),
                    ) { onFrameRateChange(fps) }
                }
            }
        }
        if (kind != PosterExportKind.GIF) {
            SectionLabel(stringResource(R.string.poster_quality))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(
                    label = "720p",
                    selected = shortSide == 720,
                    modifier = Modifier.weight(1f),
                ) { onShortSideChange(720) }
                ChoiceChip(
                    label = "1080p",
                    selected = shortSide == 1080,
                    modifier = Modifier.weight(1f),
                ) { onShortSideChange(1080) }
            }
        }
        if (kind != PosterExportKind.IMAGE) {
            val estimateMb = if (kind == PosterExportKind.GIF) {
                posterGifEstimateBytes(durationSeconds, ratio) / 1_000_000f
            } else {
                val (estimateW, estimateH) = ratio.size(shortSide)
                posterExportEstimateBytes(
                    width = estimateW,
                    height = estimateH,
                    frameRate = frameRate,
                    durationSeconds = durationSeconds,
                    motionPhoto = kind == PosterExportKind.MOTION,
                    silent = silent,
                ) / 1_000_000f
            }
            Text(
                stringResource(
                    R.string.poster_export_estimate,
                    String.format(Locale.getDefault(), "%.1f", estimateMb),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (exporting) {
            LinearProgressIndicator(
                progress = { exportProgress.value / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                stringResource(R.string.poster_exporting, exportProgress.value),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ActionChip(
            icon = Icons.Rounded.Download,
            label = stringResource(R.string.poster_save_gallery),
            modifier = Modifier.fillMaxWidth(),
            enabled = !exporting,
            primary = true,
        ) { onExport(ExportAction.SAVE) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(
                icon = ImageVector.vectorResource(R.drawable.ic_instagram),
                label = stringResource(R.string.poster_share_instagram),
                modifier = Modifier.weight(1f),
                enabled = !exporting,
            ) { onExport(ExportAction.INSTAGRAM) }
            ActionChip(
                icon = Icons.Rounded.IosShare,
                label = stringResource(R.string.poster_share_other),
                modifier = Modifier.weight(1f),
                enabled = !exporting,
            ) { onExport(ExportAction.SHARE) }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                when (kind) {
                    PosterExportKind.IMAGE -> Icons.Rounded.Image
                    PosterExportKind.MOTION -> Icons.Rounded.MotionPhotosOn
                    PosterExportKind.GIF -> Icons.Rounded.GifBox
                    PosterExportKind.VIDEO -> Icons.Rounded.Movie
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                "LilyBloom Music",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (audioPickerOpen) {
        AudioSongPickerDialog(
            selectedSongs = selectedSongs,
            recent = recent,
            library = library,
            current = audioSong ?: selectedSongs.firstOrNull(),
            onPick = { song ->
                onAudioSongChange(song)
                audioPickerOpen = false
            },
            onDismiss = { audioPickerOpen = false },
        )
    }
}
