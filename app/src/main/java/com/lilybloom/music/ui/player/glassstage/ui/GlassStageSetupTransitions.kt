package com.lilybloom.music.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

internal fun openGlassStageSetup(
    photo: GlassStagePhoto,
    source: GlassStageSource,
    depth: Boolean,
    motion3d: Boolean,
    setSetupSource: (GlassStageSource) -> Unit,
    setSetupDepth: (Boolean) -> Unit,
    setSetupMotion: (Boolean) -> Unit,
    setSetupSnapshot: (GlassStagePhoto?) -> Unit,
    setStage: (GlassStageStage) -> Unit,
) {
    setSetupSource(source); setSetupDepth(depth); setSetupMotion(motion3d)
    setSetupSnapshot(GlassStagePhoto().apply {
        bitmap = photo.bitmap; cutout = photo.cutout; id = photo.id; videoPath = photo.videoPath
        depthState = photo.depthState; progress = photo.progress
        scale = photo.scale; offsetX = photo.offsetX; offsetY = photo.offsetY
    })
    setStage(GlassStageStage.Setup)
}

internal fun cancelGlassStageSetup(
    photo: GlassStagePhoto,
    setupSource: GlassStageSource,
    setupDepth: Boolean,
    setupMotion: Boolean,
    setupSnapshot: GlassStagePhoto?,
    source: () -> GlassStageSource,
    depth: () -> Boolean,
    setSource: (GlassStageSource) -> Unit,
    setDepth: (Boolean) -> Unit,
    setMotion3d: (Boolean) -> Unit,
    setSetupSnapshot: (GlassStagePhoto?) -> Unit,
    setStage: (GlassStageStage) -> Unit,
    persistPhoto: (GlassStagePhoto) -> Unit,
    deletePersistedPhoto: () -> Unit,
    startDepth: (GlassStagePhoto) -> Unit,
) {
    // Invalidate and stop any processing for the unapplied photo
    // first: its result used to land on the restored old photo.
    photo.generation++
    photo.pickGeneration++
    photo.job?.cancel()
    photo.job = null
    setSource(setupSource); setDepth(setupDepth); setMotion3d(setupMotion)
    val saved = setupSnapshot
    var restartDepth = false
    if (saved != null) {
        val pendingVideo = photo.videoPath
        photo.bitmap = saved.bitmap; photo.cutout = saved.cutout
        photo.id = saved.id; photo.videoPath = saved.videoPath
        if (pendingVideo != null && pendingVideo != saved.videoPath &&
            pendingVideo.contains("glass-stage-video-pending-")
        ) {
            java.io.File(pendingVideo).delete()
        }
        // A snapshot taken mid-processing has no job anymore.
        val wasProcessing =
            saved.depthState == GlassStageDepthState.Loading &&
                saved.bitmap != null && saved.cutout == null
        restartDepth = wasProcessing
        photo.depthState = if (wasProcessing) {
            GlassStageDepthState.Cancelled
        } else {
            saved.depthState
        }
        photo.progress = if (wasProcessing) 0f else saved.progress
        photo.scale = saved.scale; photo.offsetX = saved.offsetX
        photo.offsetY = saved.offsetY
        if (saved.bitmap != null) {
            persistPhoto(photo)
        } else {
            // Nothing was applied, so nothing may stay persisted:
            // a picked-then-cancelled photo used to reappear.
            deletePersistedPhoto()
        }
    }
    setSetupSnapshot(null)
    setStage(GlassStageStage.Active)
    if (restartDepth && depth() && source() == GlassStageSource.Photo) {
        startDepth(photo)
    }
}
