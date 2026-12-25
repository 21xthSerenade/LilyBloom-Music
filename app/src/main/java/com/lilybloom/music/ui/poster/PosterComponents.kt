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

/** The song poster editor: up to five songs as floating cards, the user's own photo cut out in
 * front of them (or their video playing behind), and an export as image, moving photo or video
 * with the song on it. */


@Composable
internal fun posterGlassOn(): Boolean =
    LocalLiquidGlassEnabled.current && isGlassSupported()

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun ChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val glassOn = posterGlassOn()
    val background by animateColorAsState(
        targetValue = if (selected) {
            PosterSelectedBackground
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (glassOn) 0.40f else 0.65f)
        },
        animationSpec = tween(220),
        label = "choiceChipBackground",
    )
    val foreground by animateColorAsState(
        targetValue = if (selected) {
            PosterSelectedForeground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(220),
        label = "choiceChipForeground",
    )
    val pop by animateFloatAsState(
        targetValue = if (selected) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "choiceChipPop",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pop
                scaleY = pop
            }
            .clip(RoundedCornerShape(50))
            .background(background)
            .border(
                width = 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.outlineVariant
                } else {
                    Color.Transparent
                },
                shape = RoundedCornerShape(50),
            )
            .liquidGlassRim(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = foreground,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ActionChip(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    /** Just landed: white with its check for a beat, then back dark. */
    success: Boolean = false,
    onClick: () -> Unit,
) {
    val lit = primary || success
    val glassOn = posterGlassOn()
    val background by animateColorAsState(
        targetValue = if (lit) {
            PosterSelectedBackground
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (glassOn) 0.40f else 0.65f)
        },
        animationSpec = tween(240),
        label = "actionChipBackground",
    )
    val foreground by animateColorAsState(
        targetValue = if (lit) {
            PosterSelectedForeground
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(240),
        label = "actionChipForeground",
    )
    val iconTint by animateColorAsState(
        targetValue = if (lit) {
            PosterSelectedForeground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(240),
        label = "actionChipIcon",
    )
    val pop by animateFloatAsState(
        targetValue = if (success) 1.05f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "actionChipPop",
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = pop
                scaleY = pop
            }
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .border(
                width = 1.dp,
                color = if (lit) {
                    MaterialTheme.colorScheme.outlineVariant
                } else {
                    Color.Transparent
                },
                shape = RoundedCornerShape(14.dp),
            )
            .liquidGlassRim(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(14.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                glassAlpha = 0.42f,
            )
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        IosSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** The poster's slider: the shared liquid bubble slider. */
@Composable
internal fun PosterIosSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChangeFinished: (() -> Unit)? = null,
    centreMark: Boolean = false,
    bubbleLabel: String? = null,
) {
    LiquidBubbleSlider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished,
        centreMark = centreMark,
        bubbleLabel = bubbleLabel,
    )
}

/** One non-time slider with its signed percent beside the label. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    neutralValue: Float = (valueRange.start + valueRange.endInclusive) / 2f,
    onValueChange: (Float) -> Unit,
) {
    val start = valueRange.start
    val end = valueRange.endInclusive
    val neutral = neutralValue.coerceIn(start, end)
    fun toNormalised(raw: Float): Float = when {
        raw < neutral && neutral > start -> (raw - neutral) / (neutral - start)
        raw > neutral && end > neutral -> (raw - neutral) / (end - neutral)
        else -> 0f
    }
    fun fromNormalised(normalised: Float): Float = when {
        normalised < 0f -> neutral + normalised * (neutral - start)
        normalised > 0f -> neutral + normalised * (end - neutral)
        else -> neutral
    }
    val normalised = toNormalised(value.coerceIn(start, end))
    val percent = (normalised * 100f).roundToInt().coerceIn(-100, 100)
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (percent > 0) "+$percent%" else "$percent%",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        PosterIosSlider(
            value = normalised,
            onValueChange = { raw ->
                val caught = if (neutral > start && kotlin.math.abs(raw) < 0.02f) {
                    0f
                } else {
                    raw
                }
                onValueChange(fromNormalised(caught))
            },
            valueRange = if (neutral <= start) 0f..1f else -1f..1f,
            centreMark = neutral > start,
            bubbleLabel = if (percent > 0) "+$percent%" else "$percent%",
        )
    }
}

/** One choice among a few, picked from the app's own elegant popup. */
@Composable
internal fun <T> ChoicePopupRow(
    title: String,
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(16.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                glassAlpha = 0.42f,
            )
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable { open = true }
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (selectedLabel != null) {
                Text(
                    stringResource(selectedLabel),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            Icons.Rounded.KeyboardArrowDown,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
    if (open) {
        IosAlertPopup(onDismiss = { open = false }, widthFraction = 0.86f) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                )
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEach { (option, label) ->
                        val isSelected = option == selected
                        val rowBackground by animateColorAsState(
                            targetValue = if (isSelected) {
                                PosterSelectedBackground
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                                    .copy(alpha = 0.55f)
                            },
                            animationSpec = tween(220),
                            label = "choicePopupRowBackground",
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(rowBackground)
                                .liquidGlassRim(RoundedCornerShape(14.dp))
                                .clickable {
                                    onSelect(option)
                                    open = false
                                }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(label),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                                color = if (isSelected) {
                                    PosterSelectedForeground
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = PosterSelectedForeground,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Hears the exported video's song before exporting: the chosen stretch. */
@androidx.annotation.OptIn(UnstableApi::class)
internal class PosterAudioPreview(private val context: android.content.Context) {
    var onEnded: (() -> Unit)? = null

    /** Where the current clip starts in the song, in milliseconds. */
    private var clipStartMs = 0L

    private val playerDelegate = lazy {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            repeatMode = Player.REPEAT_MODE_OFF
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) onEnded?.invoke()
                }
            })
        }
    }
    private val player: ExoPlayer by playerDelegate

    /** True when [song]'s audio could be opened and the preview started. */
    fun play(song: Song, startMs: Long, durationMs: Long): Boolean {
        val source = posterAudioFor(song) ?: return false
        val item = MediaItem.Builder()
            .setUri(source.uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs.coerceAtLeast(0L))
                    .setEndPositionMs(startMs.coerceAtLeast(0L) + durationMs.coerceAtLeast(1L))
                    .build(),
            )
            .build()
        val mediaSource = if (source.factory != null) {
            DefaultMediaSourceFactory(source.factory).createMediaSource(item)
        } else {
            DefaultMediaSourceFactory(context).createMediaSource(item)
        }
        clipStartMs = startMs.coerceAtLeast(0L)
        player.setMediaSource(mediaSource)
        player.prepare()
        player.play()
        return true
    }

    /** Where the preview has reached in the song, in milliseconds. */
    fun positionMs(): Long {
        if (!playerDelegate.isInitialized()) return clipStartMs
        return clipStartMs + player.currentPosition.coerceAtLeast(0L)
    }

    fun stop() {
        if (!playerDelegate.isInitialized()) return
        runCatching {
            player.pause()
            player.stop()
        }
    }

    fun release() {
        if (playerDelegate.isInitialized()) {
            runCatching { player.release() }
        }
    }
}
