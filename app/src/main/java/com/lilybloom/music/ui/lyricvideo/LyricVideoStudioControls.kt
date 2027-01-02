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
import com.lilybloom.music.ui.haptics.Haptics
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

/** This mode's font dropdown: the current face named on a row. */
@Composable
internal fun FontPickerRow(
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
internal fun formatClockMs(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return if (total >= 3600L) {
        "%d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
    } else {
        "%d:%02d".format(total / 60, total % 60)
    }
}

/** "+1.2 s", "-0.3 s", "+0.0 s": the offset the way the player's sheet shows it. */
internal fun formatLyricVideoOffset(offsetMs: Int): String {
    val sign = if (offsetMs < 0) "-" else "+"
    val abs = kotlin.math.abs(offsetMs)
    return "$sign${abs / 1000}.${(abs % 1000) / 100} s"
}

/**
 * The video's own lyric offset, slider only. Dragging moves the label;
 * the value lands on release, when the preview rebuilds on the new
 * timing. The player's global offset is never touched.
 */
@Composable
internal fun LyricOffsetSliderRow(
    haptics: Haptics,
    offsetMs: Int,
    onOffsetChange: (Int) -> Unit,
) {
    var local by remember(offsetMs) { mutableStateOf(offsetMs.toFloat()) }
    val shownMs = (local / 100f).roundToInt() * 100
    Column(modifier = Modifier.fillMaxWidth().padding(start = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.lyrics_offset),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatLyricVideoOffset(shownMs),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFeatureSettings = "tnum",
                ),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StepButton(
                Icons.Rounded.Remove,
                stringResource(R.string.decrease_lyrics_offset),
            ) {
                haptics.play(Haptic.Tap)
                val next = (shownMs - 100).coerceAtLeast(
                    MIN_LYRIC_VIDEO_OFFSET_MS,
                )
                local = next.toFloat()
                onOffsetChange(next)
            }
            LiquidBubbleSlider(
                prismal = true,
                value = local,
                onValueChange = { local = it },
                onValueChangeFinished = {
                    onOffsetChange(
                        ((local / 100f).roundToInt() * 100).coerceIn(
                            MIN_LYRIC_VIDEO_OFFSET_MS,
                            MAX_LYRIC_VIDEO_OFFSET_MS,
                        ),
                    )
                },
                valueRange = MIN_LYRIC_VIDEO_OFFSET_MS.toFloat()..
                    MAX_LYRIC_VIDEO_OFFSET_MS.toFloat(),
                zeroValue = 0f,
                bubbleLabel = formatLyricVideoOffset(shownMs),
                modifier = Modifier.weight(1f),
            )
            StepButton(
                Icons.Rounded.Add,
                stringResource(R.string.increase_lyrics_offset),
            ) {
                haptics.play(Haptic.Tap)
                val next = (shownMs + 100).coerceAtMost(
                    MAX_LYRIC_VIDEO_OFFSET_MS,
                )
                local = next.toFloat()
                onOffsetChange(next)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("-5 s", "0", "+5 s").forEach { tick ->
                Text(
                    text = tick,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** One non-time slider with its signed percent beside the label. */
@Composable
internal fun SignedPercentSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit = onValueChange,
) {
    var local by remember { mutableStateOf(value) }
    var dragging by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(value) {
        if (!dragging && kotlin.math.abs(local - value) > 0.0001f) local = value
    }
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
        prismal = true,
            value = local,
            onValueChange = {
                dragging = true
                local = it
                onValueChange(it)
            },
            onValueChangeFinished = {
                dragging = false
                onValueChangeFinished(local)
            },
            valueRange = valueRange,
            zeroValue = if (valueRange.start < 0f && valueRange.endInclusive > 0f) 0f else null,
            bubbleLabel = if (percent > 0) "+$percent%" else "$percent%",
        )
    }
}

/** Whether the Appearance Liquid Glass setting is on and this device can draw it. */
@Composable
internal fun lyricGlassOn(): Boolean =
    LocalLiquidGlassEnabled.current && isGlassSupported()

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp),
    )
}

@Composable
internal fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    )
}
