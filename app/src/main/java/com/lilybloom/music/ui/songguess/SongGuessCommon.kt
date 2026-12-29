package com.lilybloom.music.ui.songguess

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.lilybloom.music.ui.replay.StoryDecor
import java.text.NumberFormat

internal val GuessInk = Color.White
internal val GuessMuted = Color.White.copy(alpha = 0.72f)
internal val GuessPanelColor = Color(0xFF0A0E18).copy(alpha = 0.46f)
internal val GuessBorder = Color.White.copy(alpha = 0.20f)
internal val GuessAccent = Color(0xFFFF7AA8)
internal val GuessAccent2 = Color(0xFF8B7CFF)
internal val LocalGuessReduceMotion = compositionLocalOf { false }

internal fun formatGuessNumber(value: Int): String =
    NumberFormat.getIntegerInstance().format(value)

@Composable
internal fun SongGuessBackdrop(index: Int, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF24112F), Color(0xFF101827), Color(0xFF071018)),
                ),
            ),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        listOf(GuessAccent.copy(alpha = 0.42f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(900f, 80f),
                        radius = 620f,
                    ),
                ),
        )
        StoryDecor(index = index, accent = GuessAccent, reduceMotion = LocalGuessReduceMotion.current)
        content()
    }
}

@Composable
internal fun SongGuessTopBar(
    title: String,
    subtitle: String,
    onFaq: () -> Unit,
    onExit: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Image(
            painter = painterResource(R.drawable.ic_lily_white),
            contentDescription = null,
            modifier = Modifier.size(30.dp),
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = GuessInk,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = GuessMuted,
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
                .background(Color.White.copy(alpha = 0.13f))
                .border(1.dp, GuessBorder, CircleShape)
                .clickable(onClick = onFaq),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.HelpOutline,
                contentDescription = stringResource(R.string.song_guess_faq),
                tint = GuessInk,
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(7.dp))
        Row(
            Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(Color.White.copy(alpha = 0.13f))
                .border(1.dp, GuessBorder, RoundedCornerShape(percent = 50))
                .clickable(onClick = onExit)
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ExitToApp,
                contentDescription = null,
                tint = GuessInk,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.song_guess_exit),
                color = GuessInk,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

@Composable
internal fun GuessTitle(kicker: String, title: String, subtitle: String? = null) {
    Text(
        text = kicker.uppercase(),
        color = GuessMuted,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.ExtraBold,
    )
    Spacer(Modifier.height(5.dp))
    Text(
        text = title,
        color = GuessInk,
        style = MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Black,
    )
    if (!subtitle.isNullOrBlank()) {
        Spacer(Modifier.height(7.dp))
        Text(
            text = subtitle,
            color = GuessMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
internal fun GuessPanel(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(GuessPanelColor)
            .border(1.dp, GuessBorder, RoundedCornerShape(24.dp)),
    ) {
        content()
        LaminatedStoryOverlay(
            modifier = Modifier.matchParentSize(),
            cornerRadius = 24.dp,
            reduceMotion = LocalGuessReduceMotion.current,
            phaseOffsetMillis = 900,
        )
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
                .background(Color.White.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = GuessInk, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = GuessInk,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = GuessMuted,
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
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(percent = 50))
            .background(
                when {
                    !enabled -> Color.White.copy(alpha = 0.18f)
                    primary -> Color.White
                    else -> Color.White.copy(alpha = 0.14f)
                },
            )
            .then(
                if (primary) Modifier
                else Modifier.border(1.dp, GuessBorder, RoundedCornerShape(percent = 50)),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (primary && enabled) Color(0xFF111111) else GuessInk,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun GuessChip(text: String, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    Box(
        Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.14f))
            .border(1.dp, GuessBorder, RoundedCornerShape(percent = 50))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            color = if (selected) Color(0xFF111111) else GuessInk,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun GuessProgress(progress: Float) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(7.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color.White.copy(alpha = 0.16f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(7.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(Brush.horizontalGradient(listOf(GuessAccent, GuessAccent2, Color(0xFF5EEAD4)))),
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
    val background = when (state) {
        AnswerVisualState.CORRECT -> Color(0xFF34D399).copy(alpha = 0.34f)
        AnswerVisualState.WRONG -> Color(0xFFF43F5E).copy(alpha = 0.34f)
        AnswerVisualState.NORMAL -> GuessPanelColor
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(17.dp))
            .background(background)
            .border(1.dp, GuessBorder, RoundedCornerShape(17.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Text(letter, color = Color.Black, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = GuessInk,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = GuessMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal enum class AnswerVisualState { NORMAL, CORRECT, WRONG }

@Composable
internal fun GuessArtwork(song: Song, modifier: Modifier = Modifier, blurDp: Int = 0) {
    Box(modifier.clip(RoundedCornerShape(28.dp)).background(GuessPanelColor)) {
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
                    .background(Color.White.copy(alpha = (blurDp / 90f).coerceIn(0.08f, 0.34f))),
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
internal fun GuessFaq(onExit: () -> Unit, onFaq: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF24112F), Color(0xFF101827), Color(0xFF071018)),
                ),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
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

@Composable
private fun FaqRow(question: Int, answer: Int) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = stringResource(question),
            color = GuessInk,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(answer),
            color = GuessMuted,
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
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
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
                    color = GuessInk,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    color = GuessMuted,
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
