package com.lilybloom.music.ui.player

import androidx.compose.ui.unit.offset
import com.lilybloom.music.sharedui.resources.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.lilybloom.music.ui.components.menuAnchor
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.ui.theme.rememberArtworkTopBandLuminance
import androidx.compose.foundation.layout.BoxScope


/** The handle and playback-origin caption strip above the artwork. */
@Composable
internal fun NowPlayingPortraitTopStrip(state: NowPlayingPortraitState, topScrimBrush: Brush) {
    with(state) {
        Box(
            modifier = Modifier
                .zIndex(1f)
                .fillMaxWidth()
                .height(topStrip)
                // The two-line caption is taller than the strip; let it
                // overflow downward over the artwork instead of clipping.
                .wrapContentHeight(unbounded = true, align = Alignment.Top)
                .drawBehind {
                    val above = statusBarTop.toPx()
                    translate(top = -above) {
                        drawRect(
                            brush = topScrimBrush,
                            size = Size(size.width, size.height + above),
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (!hidePlayerHandle) Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .offset {
                        IntOffset(
                            x = 0,
                            y = lerp(
                                6.dp,
                                (topStrip - 5.dp).coerceAtLeast(0.dp) / 2,
                                p(),
                            ).roundToPx(),
                        )
                    }
                    .width(38.dp)
                    .height(5.dp)
                    .graphicsLayer { alpha = spotifyChromeAlpha }
                    .shadow(2.dp, RoundedCornerShape(3.dp), clip = false)
                    .clip(RoundedCornerShape(3.dp))
                    .additiveChrome(LocalPlayerChrome.current)
                    .background(chromeWhite(0.70f)),
            )
            if (!hideSongStatus) {
                WhileShown({ !collapseAlmostDone }) {
                    PlaybackOriginCaption(
                        parts = playbackOriginParts(song, playedBy),
                        onClick = openPlaybackOrigin,
                        artworkTopLuminance = rememberArtworkTopBandLuminance(remoteArt, ART_PX),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = PLAYER_GUTTER - 8.dp)
                            .offset(y = (-3).dp)
                            .graphicsLayer { alpha = (1f - p()) * spotifyChromeAlpha },
                    )
                }
            }
        }
    }
}

/** The like/menu pill floating over the top end of the portrait player. */
@Composable
internal fun BoxScope.NowPlayingPortraitActionPill(state: NowPlayingPortraitState) {
    with(state) {
        var lyricsControlsOpen by lyricsControlsOpenState
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .zIndex(2f)
                .padding(
                    top = statusBarTop,
                    end = PLAYER_GUTTER - 8.dp,
                )
                .offset(y = (-4).dp)
                .graphicsLayer { alpha = spotifyChromeAlpha },
        ) {
                PlayerActionPill { pillInk ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (signedIn || song.localUri != null) {
                        val liked = likeStatus == LikeStatus.LIKE
                        CircleGlyph(
                            icon = if (liked) LilyBloomIcons.StarFilled else LilyBloomIcons.Star,
                            contentDescription = stringResource(
                                if (liked) Res.string.remove_from_liked else Res.string.like,
                            ),
                            onClick = onToggleLike,
                            active = liked,
                            haptic = if (liked) Haptic.ToggleOff else Haptic.ToggleOn,
                            showDisc = liked,
                            iconSize = 22.dp,
                            tint = pillInk,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    if (showRevertCue || (lyricsOpen && collapseDone && lyricsShareEnabled &&
                            !lyrics.isNullOrEmpty() && (!lyricsControlsOpen || lyricPicker.picking))
                    ) {
                        Spacer(Modifier.width(8.dp))
                    }
                    val lyricsShareGlyphVisible = lyricsOpen && collapseDone && lyricsShareEnabled &&
                        !lyrics.isNullOrEmpty() && (!lyricsControlsOpen || lyricPicker.picking)
                    // The menu moved beside the title; this glyph now only
                    // carries share picking and the revert cue.
                    if (showRevertCue || lyricsShareGlyphVisible) CircleGlyph(
                        icon = when {
                            showRevertCue -> Icons.AutoMirrored.Rounded.Undo
                            lyricsShareGlyphVisible && lyricPicker.picking -> Icons.Rounded.Close
                            lyricsShareGlyphVisible -> Icons.Rounded.IosShare
                            else -> Icons.Rounded.MoreHoriz
                        },
                        contentDescription = stringResource(
                            when {
                                showRevertCue -> Res.string.more
                                lyricsShareGlyphVisible && lyricPicker.picking -> Res.string.cancel
                                lyricsShareGlyphVisible -> Res.string.share
                                else -> Res.string.more
                            },
                        ),
                        onClick = when {
                            showRevertCue -> onOpenMenu
                            lyricsShareGlyphVisible && lyricPicker.picking -> lyricPicker.cancel
                            lyricsShareGlyphVisible -> lyricPicker.beginPicking
                            else -> onOpenMenu
                        },
                        haptic = if (lyricsShareGlyphVisible && !showRevertCue) {
                            Haptic.Select
                        } else {
                            Haptic.Tap
                        },
                        onLongClick = if (!showRevertCue &&
                            !lyricsShareGlyphVisible
                        ) {
                            onOpenMenu
                        } else {
                            null
                        },
                        modifier = Modifier.size(34.dp).menuAnchor(),
                        showDisc = false,
                        iconSize = 22.dp,
                        tint = pillInk,
                    )
                }
                }
        }
    }
}
