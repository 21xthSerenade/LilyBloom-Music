package com.lilybloom.music.ui.tv.player

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.sharedui.resources.Res
import com.lilybloom.music.sharedui.resources.ic_dolby_atmos
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.tv.components.TvActivityIndicator
import com.lilybloom.music.ui.tv.components.tvClick
import com.lilybloom.music.ui.tv.components.tvLift
import com.lilybloom.music.ui.tv.components.tvPlatter
import com.lilybloom.music.ui.tv.theme.TvGlass
import com.lilybloom.music.ui.tv.theme.TvType
import org.jetbrains.compose.resources.painterResource
import java.util.Locale

private val TransportScrim = Brush.verticalGradient(
    0f to Color.Transparent,
    0.4f to Color.Black.copy(alpha = 0.38f),
    1f to Color.Black.copy(alpha = 0.66f),
)

/** The transport: what's playing and its quality on the left. */
@Composable
internal fun TvTransport(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean,
    position: ReadOnlyPlaybackPosition,
    durationMs: Long,
    scrubTarget: Long?,
    isLiked: Boolean,
    lyricsAvailable: Boolean,
    lyricsOn: Boolean,
    upNextOpen: Boolean,
    scrubberFocus: FocusRequester,
    onScrub: (Long) -> Unit,
    onSelectOnScrubber: () -> Unit,
    onOpenUpNext: () -> Unit,
    onToggleLike: () -> Unit,
    onToggleLyrics: () -> Unit,
    subMode: String? = null,
    subLoading: Boolean = false,
    onToggleSub: (String) -> Unit = {},
    onToggleUpNext: () -> Unit,
    onMore: () -> Unit,
    upNext: @Composable () -> Unit,
) {
    val showStats by AppSettings.showNerdStats.collectAsState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(TransportScrim) }
            .padding(start = 45.dp, end = 45.dp, top = 77.dp, bottom = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = TvType.Title.copy(fontSize = 19.sp, lineHeight = 24.sp),
                    color = TvGlass.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOf(song.artist, song.albumName.orEmpty()).filter { it.isNotBlank() }.joinToString(" — "),
                    style = TvType.Body.copy(fontWeight = FontWeight.W400, fontSize = 14.sp),
                    color = TvGlass.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TvQualityLine(showStats = showStats, modifier = Modifier.padding(top = 6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                TvTransportButton(
                    icon = if (isLiked) LilyBloomIcons.StarFilled else LilyBloomIcons.Star,
                    contentDescription = if (isLiked) "Unfavorite" else "Favorite",
                    onClick = onToggleLike,
                )
                TvTransportButton(
                    icon = LilyBloomIcons.LyricsQuote,
                    contentDescription = "Lyrics",
                    active = lyricsOn,
                    enabled = lyricsAvailable,
                    onClick = onToggleLyrics,
                )
                TvTransportButton(
                    icon = Icons.Rounded.Language,
                    contentDescription = "Romanization",
                    active = subMode == "roman",
                    enabled = lyricsAvailable && !subLoading,
                    onClick = { onToggleSub("roman") },
                )
                TvTransportButton(
                    icon = Icons.Rounded.Translate,
                    contentDescription = "Translation",
                    active = subMode == "translate",
                    enabled = lyricsAvailable && !subLoading,
                    onClick = { onToggleSub("translate") },
                )
                TvTransportButton(
                    icon = LilyBloomIcons.Queue,
                    contentDescription = "Up Next",
                    active = upNextOpen,
                    onClick = onToggleUpNext,
                )
                TvTransportButton(
                    icon = Icons.Rounded.MoreHoriz,
                    contentDescription = "More",
                    onClick = onMore,
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        TvScrubber(
            position = position,
            durationMs = durationMs,
            isPlaying = isPlaying,
            isLoading = isLoading,
            scrubTarget = scrubTarget,
            focusRequester = scrubberFocus,
            onScrub = onScrub,
            onSelect = onSelectOnScrubber,
            onDown = onOpenUpNext,
        )
        AnimatedVisibility(
            visible = upNextOpen,
            enter = expandVertically(tween(300)) + fadeIn(tween(240)),
            exit = shrinkVertically(tween(260)) + fadeOut(tween(180)),
        ) {
            Column {
                Spacer(modifier = Modifier.height(18.dp))
                upNext()
            }
        }
    }
}

/** A round glyph button on the transport; [active] keeps it lit while focus is elsewhere. */
@Composable
internal fun TvTransportButton(
    icon: ImageVector?,
    contentDescription: String,
    onClick: () -> Unit,
    active: Boolean = false,
    enabled: Boolean = true,
    size: androidx.compose.ui.unit.Dp = 37.dp,
    badge: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .tvLift(interaction, CircleShape, focusedScale = 1.1f, elevation = 10.dp)
            .tvPlatter(interaction, resting = if (active) TvGlass.FillSelected else TvGlass.Fill)
            .tvClick(interaction, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (focused) TvGlass.OnPlatter else TvGlass.TextPrimary,
                modifier = Modifier.size(size * 0.46f),
            )
        } else if (badge != null) {
            Text(
                text = badge,
                style = TvType.Body.copy(fontSize = 14.sp, fontWeight = FontWeight.W700),
                color = if (focused) TvGlass.OnPlatter else TvGlass.TextPrimary,
            )
        }
    }
}

/** The playhead. */
@Composable
private fun TvScrubber(
    position: ReadOnlyPlaybackPosition,
    durationMs: Long,
    isPlaying: Boolean,
    isLoading: Boolean,
    scrubTarget: Long?,
    focusRequester: FocusRequester,
    onScrub: (Long) -> Unit,
    onSelect: () -> Unit,
    onDown: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val frame = remember { mutableLongStateOf(0L) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) while (true) withFrameNanos { frame.longValue = it }
    }
    val thickness by animateDpAsState(if (focused) 6.dp else 4.dp, tween(160), label = "scrubThickness")

    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .focusRequester(focusRequester)
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> { onScrub(-10_000L); true }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> { onScrub(10_000L); true }
                        KeyEvent.KEYCODE_DPAD_DOWN -> { onDown(); true }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            onSelect(); true
                        }
                        else -> false
                    }
                }
                .focusable(interactionSource = interaction)
                .drawBehind {
                    val now = frame.longValue
                    val shown = scrubTarget ?: livePosition(position, isPlaying, now, durationMs)
                    val fraction = if (durationMs > 0) (shown.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
                    val h = thickness.toPx()
                    val top = (size.height - h) / 2f
                    val radius = CornerRadius(h / 2f)
                    drawRoundRect(
                        color = Color.White.copy(alpha = if (focused) 0.30f else 0.22f),
                        topLeft = Offset(0f, top),
                        size = Size(size.width, h),
                        cornerRadius = radius,
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = if (focused) 1f else 0.88f),
                        topLeft = Offset(0f, top),
                        size = Size(size.width * fraction, h),
                        cornerRadius = radius,
                    )
                    if (focused) {
                        val x = (size.width * fraction).coerceIn(h, size.width - h)
                        drawCircle(Color.White, radius = h * 1.15f, center = Offset(x, size.height / 2f))
                    }
                },
        )
        TvScrubTimes(
            position = position,
            durationMs = durationMs,
            scrubTarget = scrubTarget,
            isLoading = isLoading,
        )
    }
}

private fun livePosition(position: ReadOnlyPlaybackPosition, isPlaying: Boolean, frameNanos: Long, durationMs: Long): Long {
    val read = position.positionMs
    if (!isPlaying || !position.advancing || position.sampledAtNanos == 0L || frameNanos == 0L) return read
    val carried = (frameNanos - position.sampledAtNanos) / 1_000_000L
    return (read + carried.coerceIn(0L, 1_500L)).coerceAtMost(durationMs.coerceAtLeast(read))
}

/** Elapsed on the left, remaining on the right. */
@Composable
private fun TvScrubTimes(
    position: ReadOnlyPlaybackPosition,
    durationMs: Long,
    scrubTarget: Long?,
    isLoading: Boolean,
) {
    val second by remember(position) { derivedStateOf { position.positionMs / 1000L } }
    val shownMs = scrubTarget ?: (second * 1000L)
    Box(modifier = Modifier.fillMaxWidth().padding(top = 3.dp)) {
        Text(
            text = formatClock(shownMs),
            style = TvType.Caption,
            color = if (scrubTarget != null) TvGlass.TextPrimary else TvGlass.TextSecondary,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        if (isLoading) {
            TvActivityIndicator(size = 13.dp, modifier = Modifier.align(Alignment.Center))
        }
        Text(
            text = if (durationMs > 0) "-" + formatClock((durationMs - shownMs).coerceAtLeast(0L)) else "",
            style = TvType.Caption,
            color = TvGlass.TextSecondary,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

internal fun formatClock(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
}

/** Apple Music's quality badge — Dolby Atmos, Hi-Res Lossless or Lossless. */
@Composable
private fun TvQualityLine(showStats: Boolean, modifier: Modifier = Modifier) {
    val snapshot by NerdStats.current.collectAsState()
    val stats = snapshot ?: return
    val label = when {
        stats.isDolbyAtmos -> "Dolby Atmos"
        stats.isHiRes -> "Hi-Res Lossless"
        stats.isLossless -> "Lossless"
        else -> null
    }
    val detail = if (showStats) streamDetail(stats) else null
    if (label == null && detail.isNullOrBlank()) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (label != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (stats.isDolbyAtmos) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_dolby_atmos),
                        contentDescription = null,
                        tint = TvGlass.TextPrimary.copy(alpha = 0.85f),
                        modifier = Modifier.height(9.dp),
                    )
                }
                Text(
                    text = label,
                    style = TvType.Caption.copy(fontSize = 11.sp, fontWeight = FontWeight.W600),
                    color = TvGlass.TextPrimary.copy(alpha = 0.85f),
                )
            }
        }
        if (!detail.isNullOrBlank()) {
            Text(text = detail, style = TvType.Caption, color = TvGlass.TextTertiary, maxLines = 1)
        }
    }
}

private fun streamDetail(s: NerdStats.Snapshot): String {
    val codec = when (val mime = s.mimeType?.lowercase()) {
        null -> null
        "audio/flac" -> "FLAC"
        "audio/alac" -> "ALAC"
        "audio/mp4a-latm", "audio/aac" -> "AAC"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/mpeg" -> "MP3"
        "audio/eac3", "audio/eac3-joc" -> "Dolby Digital Plus"
        "audio/ac3" -> "Dolby Digital"
        "audio/ac4" -> "Dolby AC-4"
        "audio/raw" -> "PCM"
        else -> mime.substringAfter('/').uppercase()
    }
    val rate = s.sampleRateHz
    val depth = s.bitDepth
    val format = when {
        depth != null && rate != null -> "$depth-bit/${khz(rate)}"
        rate != null -> khz(rate)
        else -> null
    }
    val bitrate = s.bitrateKbps?.takeIf { it > 0 }?.let { "$it kbps" }
    return listOfNotNull(codec, format, bitrate, s.sourceName).joinToString(" · ")
}

private fun khz(hz: Int): String {
    val k = hz / 1000f
    return if (k % 1f == 0f) "${k.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", k)
}
