package com.lilybloom.music.ui.tv.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.screens.MOOD_CARD_ASPECT
import com.lilybloom.music.ui.screens.MoodGenreSleeve
import com.lilybloom.music.ui.tv.theme.TvGlass
import com.lilybloom.music.ui.tv.theme.TvType

@Composable
fun TvListRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
    resting: Color = Color.White.copy(alpha = 0.06f),
    onFocused: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    if (onFocused != null) {
        LaunchedEffect(focused) { if (focused) onFocused() }
    }
    val titleColor = when {
        !enabled -> TvGlass.TextTertiary
        focused && destructive -> TvGlass.Destructive
        focused -> TvGlass.OnPlatter
        destructive -> TvGlass.Destructive
        else -> TvGlass.TextPrimary
    }
    val secondaryColor = if (focused) TvGlass.OnPlatterSecondary else TvGlass.TextSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .tvLift(interaction, RoundedCornerShape(11.dp), focusedScale = 1.03f, elevation = 11.dp)
            .tvPlatter(interaction, resting = resting)
            .tvClick(interaction, enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (focused) TvGlass.OnPlatter else titleColor,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = TvType.Body,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = TvType.Caption,
                    color = secondaryColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!value.isNullOrBlank()) {
            Text(
                text = value,
                style = TvType.Callout,
                color = secondaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = secondaryColor,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** Uppercase-free tvOS group header above a run of [TvListRow]s. */
@Composable
fun TvListHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = TvType.Caption.copy(fontSize = 12.sp),
        color = TvGlass.TextSecondary,
        modifier = modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp),
    )
}

/** A track in an album, playlist or library list: number (or artwork), title and artist. */
@Composable
fun TvSongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    number: Int? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    showArtwork: Boolean = number == null,
    onLongClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val primary = if (focused) TvGlass.OnPlatter else TvGlass.TextPrimary
    val secondary = if (focused) TvGlass.OnPlatterSecondary else TvGlass.TextSecondary

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(if (showArtwork) 48.dp else 42.dp)
            .tvLift(interaction, RoundedCornerShape(10.dp), focusedScale = 1.025f, elevation = 10.dp)
            .tvPlatter(interaction, resting = Color.Transparent)
            .tvClick(interaction, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        if (showArtwork) {
            TvArtwork(
                url = song.thumbnailUrl,
                px = 160,
                shape = RoundedCornerShape(5.dp),
                modifier = Modifier.size(34.dp),
            )
        } else {
            Box(modifier = Modifier.width(21.dp), contentAlignment = Alignment.CenterStart) {
                if (isCurrent) {
                    TvMiniEqualizer(
                        isPlaying = isPlaying,
                        barColor = if (focused) TvGlass.OnPlatter else TvGlass.AppleRed,
                    )
                } else if (number != null) {
                    Text(text = number.toString(), style = TvType.Callout, color = secondary)
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = TvType.Body.copy(fontSize = 13.sp),
                color = if (isCurrent && !focused) TvGlass.AppleRed else primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (song.artist.isNotBlank()) {
                Text(
                    text = song.artist,
                    style = TvType.Caption,
                    color = secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val duration = song.durationText
        if (!duration.isNullOrBlank()) {
            Text(text = duration, style = TvType.Caption, color = secondary)
        }
    }
}

/** A mood or genre card — the phone's own sleeve ([MoodGenreSleeve]: colour stripe. */
@Composable
fun TvMoodCard(
    item: MoodGenre,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    MoodGenreSleeve(
        item = item,
        titleStyle = TvType.Body.copy(fontSize = 14.sp),
        modifier = modifier
            .aspectRatio(MOOD_CARD_ASPECT)
            .tvLift(interaction, RoundedCornerShape(13.dp), focusedScale = 1.07f)
            .tvClick(interaction, onClick = onClick),
    )
}

/** The tvOS activity indicator: eight spokes with a travelling bright head. */
