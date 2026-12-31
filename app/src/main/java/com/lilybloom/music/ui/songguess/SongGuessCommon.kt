package com.lilybloom.music.ui.songguess

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.replay.LaminatedStoryOverlay
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal data class GuessPalette(
    val dark: Boolean,
    val ink: Color,
    val muted: Color,
    val panel: Color,
    val border: Color,
    val accent: Color,
    val accent2: Color,
    val button: Color,
    val onButton: Color,
    val chip: Color,
    val spectrum: Color,
    val base: List<Color>,
    val clouds: List<Color>,
)

internal fun guessPalette(dark: Boolean): GuessPalette = if (dark) {
    GuessPalette(
        dark = true,
        ink = Color.White,
        muted = Color.White.copy(alpha = 0.72f),
        panel = Color(0xFF0B1018).copy(alpha = 0.58f),
        border = Color.White.copy(alpha = 0.22f),
        accent = Color(0xFF2DD4BF),
        accent2 = Color(0xFF818CF8),
        button = Color.White,
        onButton = Color(0xFF111318),
        chip = Color.White.copy(alpha = 0.14f),
        spectrum = Color.White,
        base = listOf(Color(0xFF05070B), Color(0xFF0A0F16), Color(0xFF070A10)),
        clouds = listOf(
            Color(0xFF0F766E), Color(0xFF4338CA),
            Color(0xFFB45309), Color(0xFF9F1239),
        ),
    )
} else {
    GuessPalette(
        dark = false,
        ink = Color(0xFF16181D),
        muted = Color(0xFF16181D).copy(alpha = 0.68f),
        panel = Color.White.copy(alpha = 0.66f),
        border = Color(0xFF16181D).copy(alpha = 0.16f),
        accent = Color(0xFFBE123C),
        accent2 = Color(0xFF0F766E),
        button = Color(0xFF16181D),
        onButton = Color.White,
        chip = Color.White.copy(alpha = 0.72f),
        spectrum = Color(0xFFBE123C),
        base = listOf(Color(0xFFF8F7F2), Color(0xFFF3F5F7), Color(0xFFF7F3EC)),
        clouds = listOf(
            Color(0xFF5EEAD4), Color(0xFFA5B4FC),
            Color(0xFFFCD34D), Color(0xFFFDA4AF),
        ),
    )
}

internal val LocalGuessPalette = compositionLocalOf { guessPalette(dark = true) }
internal val LocalGuessReduceMotion = compositionLocalOf { false }

internal val GuessInk: Color
    @Composable get() = LocalGuessPalette.current.ink
internal val GuessMuted: Color
    @Composable get() = LocalGuessPalette.current.muted
internal val GuessPanelColor: Color
    @Composable get() = LocalGuessPalette.current.panel
internal val GuessBorder: Color
    @Composable get() = LocalGuessPalette.current.border
internal val GuessAccent: Color
    @Composable get() = LocalGuessPalette.current.accent
internal val GuessAccent2: Color
    @Composable get() = LocalGuessPalette.current.accent2
internal val GuessChipColor: Color
    @Composable get() = LocalGuessPalette.current.chip
internal val GuessButtonColor: Color
    @Composable get() = LocalGuessPalette.current.button
internal val GuessOnButtonColor: Color
    @Composable get() = LocalGuessPalette.current.onButton
internal val GuessErrorColor: Color
    @Composable get() = if (LocalGuessPalette.current.dark) {
        Color(0xFFFDA4AF)
    } else {
        Color(0xFFBE123C)
    }

internal fun formatGuessNumber(value: Int): String =
    NumberFormat.getIntegerInstance().format(value)

@Composable
internal fun SongGuessBackdrop(index: Int, content: @Composable () -> Unit) {
    val palette = LocalGuessPalette.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(palette.base)),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centers = listOf(
                Offset(0f, 0f),
                Offset(size.width, 0f),
                Offset(0f, size.height),
                Offset(size.width, size.height),
            )
            centers.forEachIndexed { corner, center ->
                val radius = size.minDimension * if (palette.dark) 0.92f else 0.82f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.clouds[corner].copy(alpha = if (palette.dark) 0.52f else 0.42f),
                            palette.clouds[corner].copy(alpha = if (palette.dark) 0.20f else 0.16f),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                )
            }
        }
        GuessDecor(index)
        content()
    }
}

@Composable
private fun GuessDecor(index: Int) {
    val palette = LocalGuessPalette.current
    val icons = listOf(
        Icons.Rounded.AutoAwesome,
        Icons.Rounded.GraphicEq,
        Icons.Rounded.FavoriteBorder,
        Icons.Rounded.NightlightRound,
        Icons.Rounded.PlayArrow,
        Icons.Rounded.MusicNote,
    )
    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(
                if (palette.dark) R.drawable.ic_lily_white else R.drawable.ic_lily_black,
            ),
            contentDescription = null,
            modifier = Modifier
                .align(if (index % 2 == 0) Alignment.TopEnd else Alignment.BottomStart)
                .offset(
                    x = if (index % 2 == 0) 54.dp else (-58).dp,
                    y = if (index % 2 == 0) 86.dp else (-92).dp,
                )
                .size(190.dp)
                .graphicsLayer {
                    alpha = if (palette.dark) 0.20f else 0.13f
                    rotationZ = if (index % 2 == 0) 14f else -16f
                },
        )
        Icon(
            imageVector = icons[index % icons.size],
            contentDescription = null,
            tint = palette.ink.copy(alpha = if (palette.dark) 0.18f else 0.12f),
            modifier = Modifier
                .align(if (index % 2 == 0) Alignment.BottomStart else Alignment.TopEnd)
                .offset(
                    x = if (index % 2 == 0) (-24).dp else 28.dp,
                    y = if (index % 2 == 0) (-104).dp else 118.dp,
                )
                .size(112.dp)
                .graphicsLayer { rotationZ = -10f },
        )
        listOf(
            Alignment.TopStart to (24.dp to 132.dp),
            Alignment.TopEnd to ((-36).dp to 196.dp),
            Alignment.BottomStart to (42.dp to (-142).dp),
            Alignment.BottomEnd to ((-48).dp to (-104).dp),
        ).forEachIndexed { sparkle, (alignment, offset) ->
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = palette.clouds[sparkle % palette.clouds.size]
                    .copy(alpha = if (palette.dark) 0.72f else 0.58f),
                modifier = Modifier
                    .align(alignment)
                    .offset(x = offset.first, y = offset.second)
                    .size((14 + sparkle * 3).dp),
            )
        }
    }
}

@Composable
internal fun SongGuessTopBar(
    title: String,
    subtitle: String,
    onFaq: () -> Unit,
    onExit: () -> Unit,
) {
    val palette = LocalGuessPalette.current
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(
                if (palette.dark) R.drawable.ic_lily_white else R.drawable.ic_lily_black,
            ),
            contentDescription = null,
            modifier = Modifier.size(30.dp),
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.ink,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = palette.muted,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(palette.chip)
                .border(1.dp, palette.border, CircleShape)
                .clickable(onClick = onFaq),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.HelpOutline,
                contentDescription = stringResource(R.string.song_guess_faq),
                tint = palette.ink,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(7.dp))
        Row(
            Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(palette.chip)
                .border(1.dp, palette.border, RoundedCornerShape(percent = 50))
                .clickable(onClick = onExit)
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ExitToApp,
                contentDescription = null,
                tint = palette.ink,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.song_guess_exit),
                color = palette.ink,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
internal fun GuessTitle(kicker: String, title: String, subtitle: String? = null) {
    val palette = LocalGuessPalette.current
    Text(
        text = kicker.uppercase(),
        color = palette.muted,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.ExtraBold,
    )
    Spacer(Modifier.height(5.dp))
    Text(
        text = title,
        color = palette.ink,
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Black,
    )
    if (!subtitle.isNullOrBlank()) {
        Spacer(Modifier.height(7.dp))
        Text(
            text = subtitle,
            color = palette.muted,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun GuessPanel(
    modifier: Modifier = Modifier,
    glare: Boolean = false,
    opaque: Boolean = false,
    blurred: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = LocalGuessPalette.current
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .clip(shape)
            .then(
                if (blurred) {
                    Modifier.background(palette.panel.copy(alpha = 0.34f))
                } else {
                    Modifier.background(
                        if (opaque) palette.panel.copy(alpha = 1f) else palette.panel,
                    )
                },
            )
            .border(1.dp, palette.border, shape),
    ) {
        if (blurred) {
            // Static frosted copy of the guess palette: no extra backdrop
            // capture for one dialog panel.
            Canvas(
                Modifier
                    .matchParentSize()
                    .blur(28.dp),
            ) {
                drawRect(Brush.linearGradient(palette.base))
                val centers = listOf(
                    Offset(0f, 0f),
                    Offset(size.width, 0f),
                    Offset(0f, size.height),
                    Offset(size.width, size.height),
                )
                centers.forEachIndexed { corner, center ->
                    val radius = size.minDimension * 0.9f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                palette.clouds[corner].copy(alpha = 0.5f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = radius,
                        ),
                        radius = radius,
                        center = center,
                    )
                }
            }
            Box(
                Modifier
                    .matchParentSize()
                    .background(palette.panel.copy(alpha = 0.42f)),
            )
        }
        content()
        if (glare) {
            LaminatedStoryOverlay(
                modifier = Modifier.matchParentSize(),
                cornerRadius = 24.dp,
                reduceMotion = LocalGuessReduceMotion.current,
                phaseOffsetMillis = 900,
            )
        }
    }
}

@Composable
internal fun GuessRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val palette = LocalGuessPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.chip),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = palette.ink, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.ink,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = palette.muted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing?.invoke()
    }
}

@Composable
internal fun GuessButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val palette = LocalGuessPalette.current
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(percent = 50))
            .background(
                when {
                    !enabled -> palette.ink.copy(alpha = 0.18f)
                    primary -> palette.button
                    else -> palette.chip
                },
            )
            .then(
                if (primary) Modifier
                else Modifier.border(1.dp, palette.border, RoundedCornerShape(percent = 50)),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (primary && enabled) palette.onButton else palette.ink,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun GuessChip(
    text: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val palette = LocalGuessPalette.current
    Box(
        modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(if (selected) palette.button else palette.chip)
            .border(1.dp, palette.border, RoundedCornerShape(percent = 50))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = if (selected) palette.onButton else palette.ink,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun GuessProgress(progress: Float) {
    val palette = LocalGuessPalette.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(7.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(palette.ink.copy(alpha = 0.16f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(7.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(
                    Brush.horizontalGradient(
                        listOf(palette.accent, palette.accent2, palette.clouds[2]),
                    ),
                ),
        )
    }
}

@Composable
internal fun GuessAnswer(
    letter: String,
    title: String,
    subtitle: String,
    state: AnswerVisualState,
    onClick: () -> Unit,
) {
    val palette = LocalGuessPalette.current
    val correct = Color(0xFF16A34A)
    val wrong = Color(0xFFDC2626)
    val background = when (state) {
        AnswerVisualState.CORRECT -> correct.copy(alpha = if (palette.dark) 0.38f else 0.22f)
        AnswerVisualState.WRONG -> wrong.copy(alpha = if (palette.dark) 0.38f else 0.20f)
        AnswerVisualState.SELECTED -> palette.accent.copy(alpha = 0.24f)
        AnswerVisualState.NORMAL -> palette.panel
    }
    val border = when (state) {
        AnswerVisualState.CORRECT -> correct
        AnswerVisualState.WRONG -> wrong
        AnswerVisualState.SELECTED -> palette.accent
        AnswerVisualState.NORMAL -> palette.border
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(17.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(17.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    when (state) {
                        AnswerVisualState.CORRECT -> correct
                        AnswerVisualState.WRONG -> wrong
                        else -> palette.button
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                letter,
                color = if (state == AnswerVisualState.NORMAL ||
                    state == AnswerVisualState.SELECTED
                ) {
                    palette.onButton
                } else {
                    Color.White
                },
                fontWeight = FontWeight.Black,
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.ink,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = palette.muted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal enum class AnswerVisualState { NORMAL, SELECTED, CORRECT, WRONG }

@Composable
internal fun GuessArtwork(song: Song, modifier: Modifier = Modifier, blurDp: Int = 0) {
    val palette = LocalGuessPalette.current
    Box(modifier.clip(RoundedCornerShape(28.dp)).background(palette.panel)) {
        AsyncImage(
            model = song.artworkAt(720),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .then(if (blurDp > 0) Modifier.blur(blurDp.dp) else Modifier),
        )
        if (blurDp > 0) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(palette.ink.copy(alpha = (blurDp / 180f).coerceIn(0.03f, 0.08f))),
            )
        }
        LaminatedStoryOverlay(
            modifier = Modifier.matchParentSize(),
            cornerRadius = 28.dp,
            reduceMotion = LocalGuessReduceMotion.current,
            phaseOffsetMillis = 360,
        )
    }
}

@Composable
internal fun GuessSnippetButton(
    state: GuessAudioState,
    loaded: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalGuessPalette.current
    val playing = loaded && state == GuessAudioState.PLAYING
    val loading = loaded && state == GuessAudioState.LOADING
    val failed = loaded && state == GuessAudioState.ERROR
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(palette.chip)
                .border(1.dp, palette.border, CircleShape)
                .clickable(enabled = !loading, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            when {
                loading -> CircularProgressIndicator(
                    modifier = Modifier.size(34.dp),
                    color = palette.ink,
                    strokeWidth = 3.dp,
                )
                failed -> Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.retry),
                    tint = palette.ink,
                    modifier = Modifier.size(36.dp),
                )
                else -> Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(
                        if (playing) R.string.pause else R.string.song_guess_listen,
                    ),
                    tint = palette.ink,
                    modifier = Modifier.size(38.dp),
                )
            }
        }
        if (failed) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.song_guess_audio_failed),
                color = palette.accent,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Catalogue audio only; video uploads never enter a guess pool. */
internal fun Song.isGuessMusic(): Boolean =
    !isVideo && !isVideoOrigin && !isOfficialMusicVideo && !isPodcast

/** Song identity for choices: packaging variants of one song are one answer. */
internal fun guessSongIdentity(title: String, artist: String): String {
    val packaging = Regex(
        "(?i)\\b(official|music video|video|audio|lyric|lyrics|visualizer|mv|m/v|hd|4k)\\b",
    )
    fun clean(value: String, stripPackaging: Boolean): String {
        var text = value.lowercase()
        if (stripPackaging) {
            text = text.replace(Regex("\\([^)]*\\)|\\[[^]]*]")) { match ->
                if (packaging.containsMatchIn(match.value)) " " else match.value
            }
            text = text.replace(
                Regex("(?i)\\s*[-–—|:]\\s*(official\\s+)?(music\\s+video|video|audio|lyric\\s+video|visualizer|mv)\\s*$"),
                " ",
            )
        }
        text = text.replace(Regex("(?i)\\b(feat|ft|featuring)\\b.*$"), " ")
        return text.filter { it.isLetterOrDigit() }
    }
    val artistKey = clean(artist, false)
    val segments = title.split(Regex("\\s+[-–—|]\\s+"))
        .map { clean(it, true) }
        .filter { it.isNotBlank() && it != artistKey }
    val nonLatin = segments.firstOrNull { segment ->
        segment.any { it.code > 0x024F }
    }
    val titleKey = when {
        segments.isEmpty() -> clean(title, true)
        nonLatin != null && segments.any { segment ->
            segment != nonLatin && segment.all { it.code <= 0x024F }
        } -> nonLatin
        else -> segments.joinToString("")
    }
    return titleKey + "|" + artistKey
}

@Composable
internal fun GuessSpectrum(
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalGuessPalette.current
    val reduceMotion = LocalGuessReduceMotion.current
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, reduceMotion) {
        if (!playing || reduceMotion) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            val now = withFrameMillis { it }
            phase += ((now - last).coerceIn(0L, 50L) / 1000f) * 7.5f
            last = now
        }
    }
    Canvas(modifier.height(64.dp)) {
        val bars = 56
        val gap = 2.dp.toPx()
        val barWidth = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(1.5.dp.toPx())
        repeat(bars) { index ->
            val seed = sin(index * 12.9898f) * 43758.5453f
            val base = 0.28f + ((seed - kotlin.math.floor(seed)) * 0.58f)
            val dance = if (playing && !reduceMotion) {
                0.72f + 0.28f * sin(phase + index * 0.58f)
            } else {
                0.82f
            }
            val height = size.height * (base * dance).coerceIn(0.12f, 1f)
            val x = index * (barWidth + gap)
            drawRoundRect(
                color = palette.spectrum.copy(alpha = if (playing) 0.96f else 0.62f),
                topLeft = Offset(x, (size.height - height) / 2f),
                size = androidx.compose.ui.geometry.Size(barWidth, height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f),
            )
        }
    }
}

@Composable
internal fun GuessLoadingScreen() {
    val reduceMotion = LocalGuessReduceMotion.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            WavyLiquidCircle(reduceMotion)
            Spacer(Modifier.height(24.dp))
            BouncingLoadingText(reduceMotion)
        }
    }
}

@Composable
private fun WavyLiquidCircle(reduceMotion: Boolean) {
    val palette = LocalGuessPalette.current
    val transition = rememberInfiniteTransition(label = "guessLoadingWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(2_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "guessLoadingWavePhase",
    )
    Canvas(Modifier.size(112.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = size.minDimension * 0.34f
        val path = Path()
        repeat(96) { index ->
            val angle = (index / 96f) * (2f * PI).toFloat()
            val wave = if (reduceMotion) {
                0f
            } else {
                sin(angle * 5f + phase) * size.minDimension * 0.045f +
                    cos(angle * 3f - phase * 0.7f) * size.minDimension * 0.025f
            }
            val radius = baseRadius + wave
            val point = Offset(
                center.x + cos(angle) * radius,
                center.y + sin(angle) * radius,
            )
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()
        drawPath(
            path = path,
            brush = Brush.sweepGradient(
                colors = palette.clouds + palette.clouds.first(),
                center = center,
            ),
            alpha = if (palette.dark) 0.92f else 0.78f,
        )
        drawCircle(
            color = palette.panel.copy(alpha = 0.72f),
            radius = baseRadius * 0.58f,
            center = center,
        )
    }
}

@Composable
private fun BouncingLoadingText(reduceMotion: Boolean) {
    val palette = LocalGuessPalette.current
    val text = stringResource(R.string.song_guess_loading)
    val transition = rememberInfiniteTransition(label = "guessLoadingText")
    val step by transition.animateFloat(
        initialValue = 0f,
        targetValue = text.length.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (text.length * 170).coerceAtLeast(1_200),
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "guessLoadingTextStep",
    )
    Row {
        text.forEachIndexed { index, char ->
            val distance = kotlin.math.abs(step - index)
            val lift = if (reduceMotion || distance >= 1f) {
                0f
            } else {
                sin((1f - distance) * PI.toFloat()) * 10f
            }
            Text(
                text = char.toString(),
                color = palette.ink,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                modifier = Modifier.offset(y = (-lift).dp),
            )
        }
    }
}

@Composable
internal fun GuessFaq(onExit: () -> Unit, onFaq: () -> Unit) {
    SongGuessBackdrop(index = 10) {
    Column(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        SongGuessTopBar(
            title = stringResource(R.string.song_guess_faq),
            subtitle = stringResource(R.string.song_guess_title).uppercase(),
            onFaq = onFaq,
            onExit = onExit,
        )
        Spacer(Modifier.height(22.dp))
        GuessTitle(
            kicker = stringResource(R.string.song_guess_faq_kicker),
            title = stringResource(R.string.song_guess_faq_title),
        )
        Spacer(Modifier.height(18.dp))
        GuessPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 6.dp)) {
                FaqRow(R.string.song_guess_faq_snippet_q, R.string.song_guess_faq_snippet_a)
                FaqRow(R.string.song_guess_faq_choices_q, R.string.song_guess_faq_choices_a)
                FaqRow(R.string.song_guess_faq_pool_q, R.string.song_guess_faq_pool_a)
                FaqRow(R.string.song_guess_faq_wrong_q, R.string.song_guess_faq_wrong_a)
                FaqRow(R.string.song_guess_faq_exit_q, R.string.song_guess_faq_exit_a)
            }
        }
    }
    }
}

@Composable
private fun FaqRow(question: Int, answer: Int) {
    val palette = LocalGuessPalette.current
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = stringResource(question),
            color = palette.ink,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(answer),
            color = palette.muted,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun GuessConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    stayText: String,
    onConfirm: () -> Unit,
    onStay: () -> Unit,
) {
    val palette = LocalGuessPalette.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (palette.dark) 0.58f else 0.36f))
            .padding(22.dp),
        contentAlignment = Alignment.Center,
    ) {
        GuessPanel(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = title,
                    color = palette.ink,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    color = palette.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(18.dp))
                GuessButton(confirmText, onConfirm)
                Spacer(Modifier.height(9.dp))
                GuessButton(stayText, onStay, primary = false)
            }
        }
    }
}

@Composable
internal fun GuessChipsRow(content: @Composable () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}
