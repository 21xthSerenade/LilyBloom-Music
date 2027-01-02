package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.artworkPulse

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.discord.DiscordRPC
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.AVATAR_ART_PX
import java.util.Locale


/** Who this posts as. */
@Composable
internal fun DiscordAccountCard(
    connected: Boolean,
    name: String,
    username: String,
    avatar: String,
    status: DiscordPresenceStatus,
    icon: ImageVector,
    onConnect: () -> Unit,
) {
    val cardColor = MaterialTheme.colorScheme.surfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET)
            .clip(GroupShape)
            .background(cardColor)
            .then(if (connected) Modifier else Modifier.clickable(onClick = onConnect))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp)) {
            if (avatar.isNotEmpty()) {
                AsyncImage(
                    model = avatar.artworkAt(AVATAR_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(52.dp).clip(CircleShape).thumbnailBorder(CircleShape),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outline),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            if (connected) {
                Box(
                    modifier = Modifier
                        .size(15.dp)
                        .align(Alignment.BottomEnd)
                        .border(2.5.dp, cardColor, CircleShape)
                        .padding(2.5.dp)
                        .clip(CircleShape)
                        .background(
                            when (status) {
                                DiscordPresenceStatus.IDLE -> MaterialTheme.colorScheme.tertiary
                                DiscordPresenceStatus.DND -> MaterialTheme.colorScheme.error
                                DiscordPresenceStatus.ONLINE -> MaterialTheme.colorScheme.primary
                            },
                        ),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = if (connected) name.ifEmpty { stringResource(R.string.connected) }
                else stringResource(R.string.not_connected),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = when {
                    username.isNotEmpty() -> "@$username"
                    connected -> stringResource(R.string.discord_account)
                    else -> stringResource(R.string.tap_to_sign_in_discord)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!connected) {
            Spacer(Modifier.width(8.dp))
            Chevron()
        }
    }
}

/** A one-off explanation with its own dismiss, shaped like a settings group. */
@Composable
internal fun NoticeCard(text: String, onDismiss: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = GROUP_INSET, end = GROUP_INSET, top = 26.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(GroupShape)
                .artworkPulse()
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.got_it),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            )
        }
    }
}

/** The card as Discord will draw it: heading, sleeve, an optional quality line. */
@Composable
internal fun RichPresencePreview(
    song: Song?,
    positionMs: Long,
    durationMs: Long,
    heading: String,
    verb: String,
    useDetails: Boolean,
    audioQuality: String?,
    button1Text: String,
    button1Visible: Boolean,
    button2Text: String,
    button2Visible: Boolean,
) {
    val context = LocalContext.current
    val title = song?.title ?: stringResource(R.string.widget_preview_title)
    val artist = song?.artist ?: stringResource(R.string.widget_preview_artist)

    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            text = "$verb $heading".uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.W700,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.Top) {
            val artShape = RoundedCornerShape(6.dp)
            if (song?.thumbnailUrl != null) {
                AsyncImage(
                    model = song.artworkAt(ROW_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(84.dp).clip(artShape).thumbnailBorder(artShape),
                )
            } else {
                Box(
                    Modifier
                        .size(84.dp)
                        .clip(artShape)
                        .background(MaterialTheme.colorScheme.outline),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    fontWeight = if (useDetails) FontWeight.W700 else FontWeight.W400,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = artist,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    fontWeight = if (useDetails) FontWeight.W400 else FontWeight.W700,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                audioQuality?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(8.dp))
                ProgressLine(positionMs = positionMs, durationMs = durationMs)
            }
        }

        val resolved = { text: String, fallback: String ->
            if (song != null) DiscordRPC.buttonLabel(text, fallback, song) else text.ifEmpty { fallback }
        }
        if (button1Visible) {
            Spacer(Modifier.height(12.dp))
            PresenceButton(
                label = resolved(button1Text, DiscordRPC.DEFAULT_BUTTON_1),
                enabled = song != null,
                onClick = {
                    song?.let {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, DiscordRPC.watchUrl(it).toUri()),
                        )
                    }
                },
            )
        }
        if (button2Visible) {
            Spacer(Modifier.height(8.dp))
            PresenceButton(
                label = resolved(button2Text, DiscordRPC.DEFAULT_BUTTON_2),
                enabled = true,
                onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, DiscordRPC.PROJECT_URL.toUri()),
                    )
                },
            )
        }
    }
}

/** Discord's flat, full-width secondary button. */
@Composable
private fun PresenceButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.outline.copy(alpha = if (enabled) 0.9f else 0.4f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (enabled) 1f else 0.5f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Elapsed and total, either side of a plain track. */
@Composable
private fun ProgressLine(positionMs: Long, durationMs: Long) {
    val fraction = if (durationMs > 0) {
        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.outline),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatClock(positionMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatClock(durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(Locale.ROOT, total / 60, total % 60)
}
