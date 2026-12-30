package com.lilybloom.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.playback.MusicOnlyPlayback

/**
 * Optional Glass Stage motion background. A currently selected music
 * video wins; otherwise Canvas is tried. The selected cover/photo/video
 * remains underneath until a frame actually renders.
 */
@Composable
internal fun GlassStageDynamicBackground(
    song: Song,
    isVideo: Boolean,
    tilt: State<Offset>,
) {
    val enabled by AppSettings.glassStageVideoBackground.collectAsStateWithLifecycle()
    if (!enabled) return

    val animatedCanvas by AppSettings.animatedCanvas.collectAsStateWithLifecycle()
    val canvasOverCellular by AppSettings.canvasOverCellular.collectAsStateWithLifecycle()
    val metered by AppSettings.meteredConnection.collectAsStateWithLifecycle()
    val unavailable by MusicVideoEngine.unavailable.collectAsStateWithLifecycle()
    val mvEligible = isVideo && song.videoId.isNotBlank() &&
        song.videoId !in unavailable && MusicOnlyPlayback.showsPicture(song.videoId)
    var mvRendered by remember(song.videoId) { mutableStateOf(false) }
    var canvas by remember(song.videoId) { mutableStateOf<CanvasArtwork?>(null) }
    var canvasRendered by remember(song.videoId) { mutableStateOf(false) }
    val canvasAllowed = animatedCanvas && (metered != true || canvasOverCellular)

    LaunchedEffect(song.videoId, mvEligible, canvasAllowed) {
        canvas = null
        canvasRendered = false
        if (!mvEligible && canvasAllowed) {
            canvas = CanvasRepository.cached(song) ?: CanvasRepository.canvasFor(song)
        }
    }

    val motionModifier = Modifier.fillMaxSize().graphicsLayer {
        scaleX = 1.06f
        scaleY = 1.06f
        translationX = tilt.value.x * -18f
        translationY = tilt.value.y * -12f
    }
    Box(Modifier.fillMaxSize()) {
        if (mvEligible) {
            AndroidMusicVideo(
                videoId = song.videoId,
                fit = false,
                onRenderedChanged = { mvRendered = it },
                modifier = motionModifier,
                // Background owns the one MV decoder while Glass Stage is
                // active; the song card keeps its still artwork.
                priority = 3,
            )
        } else if (canvasAllowed) {
            canvas?.let { artwork ->
                AndroidCanvasArtworkPlayer(
                    canvas = artwork,
                    isPlaying = true,
                    modifier = motionModifier,
                    contentMode = CanvasContentMode.CROP,
                    onRenderedChanged = { canvasRendered = it },
                )
            }
        }
        if (mvRendered || canvasRendered) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.10f),
                        0.42f to Color.Black.copy(alpha = 0.055f),
                        0.68f to Color.Black.copy(alpha = 0.072f),
                        1f to Color.Black.copy(alpha = 0.10f),
                    ),
                ),
            )
        }
    }
}
