package com.lilybloom.music.ui.components

import com.lilybloom.music.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.audioArtworkAt
import com.lilybloom.music.ui.player.PlayerDock
import com.lilybloom.music.ui.player.PlayerSkipGlyph
import com.lilybloom.music.ui.player.PlayerSkipMotion
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween

@Composable
internal fun MiniPlayerArtwork(
    song: Song,
    autoMixArtwork: (@Composable (String?, Modifier) -> Unit)?,
    videoPicture: Boolean = false,
) {
    val remote = rememberRemoteArtworkUrl(song)
    // The remote fallback only fills a missing cover; it must not
    // reintroduce a stated still the hierarchy just rejected.
    val model = if (videoPicture) song.artworkAt(ROW_ART_PX)
        else song.audioArtworkAt(ROW_ART_PX)
            ?: remote?.takeIf { it != song.thumbnailUrl && !song.isVideo }
                ?.artworkAt(ROW_ART_PX)
    val modifier = Modifier.fillMaxSize()
    key(song.videoId, song.queueEntryId, song.isVideo) {
        if (autoMixArtwork != null) {
            autoMixArtwork(model, modifier)
        } else {
            AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
        }
    }
}

/** The full player's skip-forward glyph, at the mini player's scale. */
@Composable
internal fun MiniPlayerNextGlyph(tint: Color, motion: PlayerSkipMotion) {
    PlayerSkipGlyph(
        motion = motion,
        contentDescription = stringResource(R.string.widget_next),
        tint = tint,
        modifier = Modifier
            .size(NEXT_GLYPH_SIZE)
            .graphicsLayer { scaleY = 0.85f },
    )
}

private val NEXT_GLYPH_SIZE = 25.dp

/** The vinyl's glossy groove ring; constant, so built once. */
private val VinylGrooveBrush = Brush.sweepGradient(
    listOf(
        Color.Black,
        Color(0xFF3A3A3A),
        Color.Black,
        Color(0xFF222222),
        Color.Black,
    ),
)

/** The mini player's cover as a vinyl record: solid black centre (10% of the diameter). */
@Composable
internal fun MiniPlayerVinylArt(
    song: Song,
    autoMixArtwork: (@Composable (String?, Modifier) -> Unit)?,
    isPlaying: Boolean,
    animationsActive: Boolean,
    reduceMotion: Boolean,
    dock: PlayerDock? = null,
) {
    val rotation = remember { Animatable(dock?.vinylAngle ?: 0f) }
    LaunchedEffect(isPlaying, animationsActive, reduceMotion) {
        if (animationsActive && dock != null) rotation.snapTo(dock.vinylAngle)
        if (isPlaying && animationsActive && !reduceMotion) {
            while (true) {
                rotation.animateTo(
                    targetValue = rotation.value + 360f,
                    animationSpec = tween(durationMillis = 8_000, easing = LinearEasing),
                )
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(CircleShape)
            .background(Color.Black),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = rotation.value
                    dock?.vinylAngle = rotation.value
                },
        ) {
            MiniPlayerArtwork(song, autoMixArtwork)
            Canvas(Modifier.fillMaxSize()) {
                val diameter = size.minDimension
                val radius = diameter / 2f
                drawCircle(
                    brush = VinylGrooveBrush,
                    radius = radius * 0.85f,
                    style = Stroke(width = diameter * 0.15f),
                )
                drawCircle(color = Color.Black, radius = radius * 0.10f)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape),
        )
    }
}

/** The skip-back glyph, [MiniPlayerNextGlyph]'s mirror. */
@Composable
internal fun MiniPlayerPreviousGlyph(tint: Color, motion: PlayerSkipMotion) {
    PlayerSkipGlyph(
        motion = motion,
        contentDescription = stringResource(R.string.widget_previous),
        tint = tint,
        previous = true,
        modifier = Modifier
            .size(NEXT_GLYPH_SIZE)
            .graphicsLayer { scaleY = 0.85f },
    )
}
