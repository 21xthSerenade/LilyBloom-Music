package com.lilybloom.music.ui.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.components.LocalAppBackdrop
import com.lilybloom.music.ui.components.backdrop.backdrops.layerBackdrop
import com.lilybloom.music.ui.components.LocalLiquidGlassStaticCache
import com.lilybloom.music.ui.components.VisualPerformancePolicy
import com.lilybloom.music.ui.components.backdrop.backdrops.LayerBackdrop

@Composable
internal fun GlassStageSheet(
    stage: GlassStageStage,
    source: GlassStageSource,
    song: Song,
    photo: GlassStagePhoto,
    sheetBackdrop: LayerBackdrop,
    coverRequest: ImageRequest,
    coverReady: String?,
    visualPolicy: VisualPerformancePolicy,
    onCoverReady: () -> Unit,
    originMode: GlassStageMode,
    onUpright: () -> Unit,
    onClassic: () -> Unit,
    onGlassStage: () -> Unit,
    onDismiss: () -> Unit,
    depth: Boolean,
    motion3d: Boolean,
    onApplySetup: (GlassStageSource, Boolean, Boolean, Boolean) -> Unit,
    onPickPhoto: () -> Unit,
    onPickVideo: () -> Unit,
    onEditFraming: () -> Unit,
    onSkipDepth: () -> Unit,
    depthModelReady: Boolean,
    onDownloadModel: () -> Unit,
    onRemovePhoto: () -> Unit,
    onRemoveVideo: () -> Unit,
    onCancelSetup: () -> Unit,
    onCancelFraming: () -> Unit,
    onFramingDone: (Float, Float, Float) -> Unit,
    showModelConfirm: Boolean,
    onConfirmDownload: () -> Unit,
    onDeclineDownload: () -> Unit,
    onCancelDownload: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Box(
            Modifier.fillMaxSize().layerBackdrop(
                sheetBackdrop,
                listOf(stage, source, song.videoId, photo.bitmap,
                    visualPolicy.fullscreenBlurScale, coverReady),
            ),
        ) {
            val sheetBitmap = if (source == GlassStageSource.Photo) photo.bitmap else null
            if (sheetBitmap != null) {
                Image(sheetBitmap.asImageBitmap(), null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur((28f * visualPolicy.fullscreenBlurScale).dp))
            } else {
                AsyncImage(coverRequest, null, contentScale = ContentScale.Crop,
                    onSuccess = { onCoverReady() },
                    modifier = Modifier.fillMaxSize().blur((28f * visualPolicy.fullscreenBlurScale).dp))
            }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
        }
        CompositionLocalProvider(LocalAppBackdrop provides sheetBackdrop, LocalLiquidGlassStaticCache provides true) {
        when (stage) {
            GlassStageStage.Display -> {
                GlassStageDisplaySheet(
                    song = song,
                    selectedMode = originMode,
                    onUpright = onUpright,
                    onClassic = onClassic,
                    onGlassStage = onGlassStage,
                    onDismiss = onDismiss,
                )
            }
            GlassStageStage.Setup -> {
                GlassStageSetup(
                    source = source,
                    depth = depth,
                    motion3d = motion3d,
                    photo = photo,
                    onApply = onApplySetup,
                    onPickPhoto = onPickPhoto,
                    onPickVideo = onPickVideo,
                    onEditFraming = onEditFraming,
                    onSkipDepth = onSkipDepth,
                    depthModelReady = depthModelReady,
                    onDownloadModel = onDownloadModel,
                    onRemovePhoto = onRemovePhoto,
                    onRemoveVideo = onRemoveVideo,
                    onCancel = onCancelSetup,
                )
            }
            GlassStageStage.Framing -> {
                GlassStageFraming(
                    photo = photo,
                    onCancel = onCancelFraming,
                    onDone = onFramingDone,
                )
            }
            GlassStageStage.Active -> Unit
        }
        GlassStageDepthModelOverlay(
            photo, showModelConfirm,
            onConfirmDownload, onDeclineDownload,
            onCancelDownload,
        )
        }
    }
}
