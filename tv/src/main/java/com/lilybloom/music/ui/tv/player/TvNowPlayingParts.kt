package com.lilybloom.music.ui.tv.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasRepository
import com.lilybloom.music.data.canvas.CanvasSource
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.data.settings.TvPlayerStyle
import com.lilybloom.music.ui.player.ArtworkMeshBackdrop
import com.lilybloom.music.ui.player.CanvasArtworkPlayer
import com.lilybloom.music.ui.player.SyncedLyricsPanel
import com.lilybloom.music.ui.player.rememberArtworkMesh
import com.lilybloom.music.ui.tv.components.TvArtwork
import com.lilybloom.music.ui.tv.theme.TvGlass
import com.lilybloom.music.ui.tv.theme.TvType

/** The artwork's colours, smeared into the phone's moving mesh. */
@Composable
fun TvPlayerBackground(
    artworkUrl: String?,
    style: TvPlayerStyle,
    modifier: Modifier = Modifier,
) {
    if (style == TvPlayerStyle.AMOLED) {
        Box(modifier = modifier.fillMaxSize().background(Color.Black))
        return
    }
    val mesh = rememberArtworkMesh(imageUrl = artworkUrl)
    Box(modifier = modifier.fillMaxSize()) {
        ArtworkMeshBackdrop(
            mesh = mesh,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.22f)),
        )
    }
}

/** The cover, and the lyrics beside it when the song has them. */
@Composable
internal fun TvNowPlayingStage(
    song: Song,
    isPlaying: Boolean,
    position: ReadOnlyPlaybackPosition,
    lyrics: List<LyricLine>,
    subLines: List<LyricLine>? = null,
    showLyrics: Boolean,
    lyricsLoading: Boolean,
    controlsVisible: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val underControls by animateFloatAsState(if (controlsVisible) 1f else 0f, tween(320), label = "lyricsFade")
    val canvasEnabled by AppSettings.animatedCanvas.collectAsState()
    val disableSpotifyCanvas by AppSettings.disableSpotifyCanvas.collectAsState()
    var canvas by remember(song.videoId) { mutableStateOf<CanvasArtwork?>(null) }
    LaunchedEffect(song.videoId, canvasEnabled, disableSpotifyCanvas) {
        canvas = null
        canvas = if (canvasEnabled) CanvasRepository.canvasFor(song) else null
    }
    val side by animateFloatAsState(if (showLyrics) 1f else 0f, tween(520), label = "artToSide")

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val centredSize = (maxHeight * 0.62f).coerceAtMost(320.dp)
        val sideSize = (maxHeight * 0.54f).coerceAtMost(272.dp)
        val sideStart = 51.dp
        val lift = 21.dp
        val centredX = (maxWidth - centredSize) / 2
        val centredY = (maxHeight - centredSize) / 2 - lift
        val sideY = (maxHeight - sideSize) / 2 - lift
        val shape = RoundedCornerShape(11.dp)

        Box(
            modifier = Modifier
                .offset(x = centredX, y = centredY)
                .size(centredSize)
                .graphicsLayer {
                    val scale = lerp(1f, sideSize / centredSize, side)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = lerp(0f, (sideStart - centredX).toPx(), side)
                    translationY = lerp(0f, (sideY - centredY).toPx(), side)
                    shadowElevation = 29.dp.toPx()
                    this.shape = shape
                    clip = true
                },
        ) {
            TvArtwork(url = song.thumbnailUrl, px = 720, shape = RectangleShape, modifier = Modifier.fillMaxSize())
            canvas?.takeIf { !disableSpotifyCanvas || it.source != CanvasSource.SPOTIFY }?.let {
                CanvasArtworkPlayer(canvas = it, isPlaying = isPlaying, modifier = Modifier.fillMaxSize())
            }
        }

        val captionShown by animateFloatAsState(if (controlsVisible) 0f else 1f, tween(320), label = "captionFade")
        if (captionShown > 0f) {
            val captionGap = 14.dp
            val sideCaptionY = sideY + sideSize + captionGap
            Column(
                modifier = Modifier
                    .offset(x = centredX, y = centredY + centredSize + captionGap)
                    .width(centredSize)
                    .graphicsLayer {
                        val scale = lerp(1f, sideSize / centredSize, side)
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = scale
                        scaleY = scale
                        translationX = lerp(0f, (sideStart - centredX).toPx(), side)
                        translationY = lerp(0f, (sideCaptionY - (centredY + centredSize + captionGap)).toPx(), side)
                        alpha = captionShown
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = song.title,
                    style = TvType.Title.copy(fontSize = 19.sp, lineHeight = 24.sp),
                    color = TvGlass.TextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (song.artist.isNotBlank()) {
                    Text(
                        text = song.artist,
                        style = TvType.Body.copy(fontWeight = FontWeight.W400, fontSize = 14.sp),
                        color = TvGlass.TextSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (showLyrics || side > 0f) {
            Box(
                modifier = Modifier
                    .padding(start = sideStart + sideSize + 51.dp, end = 38.dp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        alpha = side
                        compositingStrategy = if (underControls > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                    }
                    .drawWithContent {
                        drawContent()
                        if (underControls > 0f) {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Black,
                                    0.56f to Color.Black,
                                    0.74f to Color.Black.copy(alpha = 1f - underControls),
                                    1f to Color.Black.copy(alpha = 1f - underControls),
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    },
            ) {
                val density = LocalDensity.current
                val lyricDensity = remember(density) {
                    Density(density = density.density, fontScale = density.fontScale * LYRIC_FONT_SCALE)
                }
                CompositionLocalProvider(LocalDensity provides lyricDensity) {
                    SyncedLyricsPanel(
                        lines = lyrics,
                        subLines = subLines,
                        trackKey = song.videoId,
                        position = position,
                        looking = lyricsLoading,
                        isPlaying = isPlaying,
                        onSeekToLine = onSeek,
                        centerFocus = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

private const val LYRIC_FONT_SCALE = 0.8f
