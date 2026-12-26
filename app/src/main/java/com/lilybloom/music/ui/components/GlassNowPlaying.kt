@file:OptIn(ExperimentalSharedTransitionApi::class)
package com.lilybloom.music.ui.components

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.playback.MusicOnlyPlayback
import com.lilybloom.music.ui.player.MusicVideoEngine
import com.lilybloom.music.ui.player.PlayerDock
import com.lilybloom.music.ui.player.rememberPlayerSkipMotion
import com.lilybloom.music.ui.player.PlayerPlayPauseGlyph
import com.lilybloom.music.ui.player.rememberPlayerPlayPauseMotion
import com.lilybloom.music.ui.player.AndroidMusicVideo
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.fillMaxSize

/** The now playing controls docked into [GlassNavBar] as its accessory. */
@Composable
internal fun GlassNowPlaying(
    song: Song,
    isInline: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
    animationsActive: Boolean,
    contentColor: Color,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    controlsLocked: Boolean,
    onBlockedControl: () -> Unit,
    dock: PlayerDock?,
    pull: MiniPlayerPull?,
    modifier: Modifier = Modifier,
    pillSurface: @Composable () -> Modifier = { Modifier },
    autoMixArtwork: (@Composable (String?, Modifier) -> Unit)?,
) {
    val haptics = rememberHaptics()
    val pressSource = remember { MutableInteractionSource() }
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val nextMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceAnimation)
    val previousMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceAnimation)
    val playPauseMotion = rememberPlayerPlayPauseMotion(
        isPlaying = isPlaying,
        active = animationsActive && !isLoading,
        reduceMotion = reduceAnimation,
    )
    val isPressed by pressSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 1.04f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "accessoryPressScale",
    )

    val titleStyle = MaterialTheme.typography.titleMedium.copy(
        fontSize = ACCESSORY_TITLE_SIZE,
        fontWeight = ACCESSORY_TITLE_WEIGHT,
        letterSpacing = ACCESSORY_TITLE_TRACKING,
    )
    val artistStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = ACCESSORY_ARTIST_SIZE,
        letterSpacing = ACCESSORY_ARTIST_TRACKING,
    )
    val glyphSlot = if (isInline) 32.dp else 40.dp
    val glyphSize = if (isInline) 24.dp else EXPANDED_GLYPH_SIZE

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .miniPlayerGestures(
                pull = pull,
                onNext = {
                    haptics.play(Haptic.SkipNext)
                    onNext()
                },
                onPrevious = {
                    haptics.play(Haptic.SkipPrevious)
                    onPrevious()
                },
                locked = controlsLocked,
                onBlocked = onBlockedControl,
            )
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(modifier)
            .clickable(
                interactionSource = pressSource,
                indication = null,
                onClick = onExpand,
            ),
    ) {
        val videoUnavailable by MusicVideoEngine.unavailable.collectAsStateWithLifecycle()
        val showsPicture = song.isVideo && MusicOnlyPlayback.showsPicture(song.videoId) && song.videoId !in videoUnavailable
        val artWidth by animateDpAsState(
            targetValue = if (showsPicture && !VideoThumbnails.square) ACCESSORY_ART_SIZE * (16f / 9f) else ACCESSORY_ART_SIZE,
            label = "glassMiniArtWidth",
        )
        val artwork: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .size(width = artWidth, height = ACCESSORY_ART_SIZE)
                    .playerDockArt(
                        dock,
                        if (showsPicture) ACCESSORY_ART_CORNER else ACCESSORY_ART_SIZE / 2,
                    )
                    .clip(
                        if (showsPicture) RoundedCornerShape(ACCESSORY_ART_CORNER)
                        else CircleShape
                    )
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (showsPicture) {
                    MiniPlayerArtwork(song, autoMixArtwork, videoPicture = true)
                } else {
                    MiniPlayerVinylArt(
                        song = song,
                        autoMixArtwork = autoMixArtwork,
                        isPlaying = isPlaying,
                        animationsActive = animationsActive,
                        reduceMotion = reduceAnimation,
                        dock = dock,
                    )
                }
                if (showsPicture) {
                    AndroidMusicVideo(
                        videoId = song.videoId,
                        fit = false,
                        onRenderedChanged = {},
                        modifier = Modifier.fillMaxSize(),
                        priority = 0,
                    )
                }
            }
        }
        val titles: @Composable (Modifier) -> Unit = { titleModifier ->
            Column(titleModifier) {
                val secondary = contentColor.copy(alpha = 0.7f)
                ExplicitSongTitle(
                    song = song,
                    style = titleStyle,
                    color = contentColor,
                    badgeColor = secondary,
                    fadeOverflow = true,
                )
                FadingLine(
                    text = song.artist,
                    style = artistStyle,
                    color = secondary,
                )
            }
        }
        val transport: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        haptics.play(Haptic.SkipPrevious)
                        previousMotion.onTap()
                        onPrevious()
                    },
                    enabled = !controlsLocked,
                    modifier = Modifier.size(glyphSlot),
                ) {
                    MiniPlayerPreviousGlyph(
                        motion = previousMotion,
                        tint = contentColor.copy(alpha = if (controlsLocked) 0.3f else 1f),
                    )
                }
                Spacer(Modifier.width(4.dp))
                if (isLoading) {
                    Box(Modifier.size(glyphSlot), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = contentColor,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                            playPauseMotion.onTap()
                            onPlayPause()
                        },
                        modifier = Modifier.size(glyphSlot),
                    ) {
                        PlayerPlayPauseGlyph(
                            motion = playPauseMotion,
                            play = Icons.Rounded.PlayArrow,
                            pause = Icons.Rounded.Pause,
                            playPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
                            pausePainter = rememberVectorPainter(Icons.Rounded.Pause),
                            contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                            tint = contentColor,
                            modifier = Modifier.size(glyphSize),
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = {
                        haptics.play(Haptic.SkipNext)
                        nextMotion.onTap()
                        onNext()
                    },
                    enabled = !controlsLocked,
                    modifier = Modifier.size(glyphSlot),
                ) {
                    MiniPlayerNextGlyph(
                        motion = nextMotion,
                        tint = contentColor.copy(alpha = if (controlsLocked) 0.3f else 1f),
                    )
                }
            }
        }
        if (isInline) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
            ) {
                artwork()
                Spacer(Modifier.width(8.dp))
                titles(Modifier.weight(1f))
                Spacer(Modifier.width(2.dp))
                if (isLoading) {
                    Box(Modifier.size(glyphSlot), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = contentColor,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            haptics.play(if (isPlaying) Haptic.Pause else Haptic.Resume)
                            playPauseMotion.onTap()
                            onPlayPause()
                        },
                        modifier = Modifier.size(glyphSlot),
                    ) {
                        PlayerPlayPauseGlyph(
                            motion = playPauseMotion,
                            play = Icons.Rounded.PlayArrow,
                            pause = Icons.Rounded.Pause,
                            playPainter = rememberVectorPainter(Icons.Rounded.PlayArrow),
                            pausePainter = rememberVectorPainter(Icons.Rounded.Pause),
                            contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                            tint = contentColor,
                            modifier = Modifier.size(glyphSize),
                        )
                    }
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .then(pillSurface())
                        .padding(start = 16.dp, end = 12.dp),
                ) {
                    artwork()
                    Spacer(Modifier.width(9.dp))
                    titles(Modifier.weight(1f))
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(140.dp)
                        .height(48.dp)
                        .then(pillSurface()),
                ) {
                    transport()
                }
            }
        }
    }
}

/** The collapsed row's margin at either side of the screen, and its items' spacing. */
internal val INLINE_GUTTER = 28.dp
internal val INLINE_SPACING = 14.dp

/** Half the difference between the expanded tab row, 62dp, and the collapsed one, 48. */
internal val INLINE_LIFT = 7.dp

/** The accessory's type, measured off Apple's. */
private val ACCESSORY_TITLE_SIZE = 13.sp

/** W700, which in this app's family draws the Semibold cut (see SFProDisplay). */
private val ACCESSORY_TITLE_WEIGHT = FontWeight.W700
private val ACCESSORY_TITLE_TRACKING = 0.15.sp
private val ACCESSORY_ARTIST_SIZE = 12.sp
private val ACCESSORY_ARTIST_TRACKING = 0.35.sp

/** The accessory's artwork, about Apple's 30pt at both densities, and its corner. */
private val ACCESSORY_ART_SIZE = 30.4.dp
private val ACCESSORY_ART_CORNER = 5.7.dp

/** The expanded play glyph: its triangle about Apple's 15pt tall. */
private val EXPANDED_GLYPH_SIZE = 29.dp
