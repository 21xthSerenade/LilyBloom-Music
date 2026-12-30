package com.lilybloom.music.ui.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lilybloom.music.R
import com.lilybloom.music.ui.poster.loadPosterPhoto
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope

internal fun persistGlassStagePhoto(
    target: GlassStagePhoto,
    context: Context,
    prefs: SharedPreferences,
    scope: CoroutineScope,
    persistMutex: Mutex,
) {
    val bitmap = target.bitmap ?: return
    // Capture now: reading scale/offset inside the IO launch raced
    // with whatever the user did next.
    val id = glassStagePhotoCacheKey(target)
    val scale = target.scale
    val offsetX = target.offsetX
    val offsetY = target.offsetY
    scope.launch(Dispatchers.IO) {
        persistMutex.withLock {
            runCatching {
                val file = File(context.filesDir, "glass-stage-photo.jpg")
                writeFileAtomically(file) {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it)
                }
                prefs.edit().putString("photo_path", file.absolutePath)
                    .putString("photo_id", id)
                    .putFloat("photo_scale", scale)
                    .putFloat("photo_offset_x", offsetX)
                    .putFloat("photo_offset_y", offsetY).apply()
            }
        }
    }
}

internal fun deletePersistedGlassStagePhoto(
    context: Context,
    prefs: SharedPreferences,
    scope: CoroutineScope,
    persistMutex: Mutex,
) {
    prefs.edit().remove("photo_path").remove("photo_id").apply()
    scope.launch(Dispatchers.IO) {
        persistMutex.withLock {
            runCatching {
                File(context.filesDir, "glass-stage-photo.jpg").delete()
            }
        }
    }
}

internal fun pickGlassStagePhotoInto(
    target: GlassStagePhoto,
    uri: android.net.Uri?,
    context: Context,
    scope: CoroutineScope,
    setSource: (GlassStageSource) -> Unit,
    setStage: (GlassStageStage) -> Unit,
) {
    if (uri == null) return
    // Load first, disturb nothing yet: cancelling the old job and
    // bumping the generation before the new photo was known to
    // decode left the spinner stuck when loading failed.
    val pick = ++target.pickGeneration
    scope.launch {
        val bitmap = loadPosterPhoto(context, uri, 2048)
        if (pick != target.pickGeneration) return@launch
        if (bitmap == null) {
            target.modelNotice = R.string.glass_stage_photo_load_failed
            return@launch
        }
        target.generation++
        target.job?.cancel()
        target.job = null
        target.bitmap = bitmap
        target.id = UUID.randomUUID().toString().replace("-", "")
        target.cutout = null
        target.fallbackNoticeShownFor = null
        target.depthStartedFor = null
        target.depthState = GlassStageDepthState.Idle
        target.progress = 0f
        target.scale = 1f
        target.offsetX = 0f
        target.offsetY = 0f
        setSource(GlassStageSource.Photo)
        // Persisted on Apply, not here: a cancelled pick must not
        // become the stored photo.
        setStage(GlassStageStage.Framing)
    }
}


internal fun pickGlassStageVideoInto(
    target: GlassStagePhoto,
    uri: android.net.Uri?,
    context: Context,
    scope: CoroutineScope,
    setSource: (GlassStageSource) -> Unit,
) {
    if (uri == null) return
    val pick = ++target.pickGeneration
    scope.launch(Dispatchers.IO) {
        val pending = File(context.cacheDir, "glass-stage-video-pending-${UUID.randomUUID()}")
        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                pending.outputStream().use { output -> input.copyTo(output) }
            } ?: error("No video stream")
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(pending.absolutePath)
                val hasVideo = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO,
                ) == "yes"
                val duration = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION,
                )?.toLongOrNull() ?: 0L
                check(hasVideo && duration > 0L)
            } finally {
                retriever.release()
            }
            pending
        }.getOrElse {
            pending.delete()
            null
        }
        if (pick != target.pickGeneration) {
            copied?.delete()
            return@launch
        }
        if (copied == null) {
            target.modelNotice = R.string.glass_stage_video_load_failed
            return@launch
        }
        val previous = target.videoPath
        target.videoPath = copied.absolutePath
        if (previous != null && previous != copied.absolutePath &&
            previous.startsWith(context.cacheDir.absolutePath)
        ) {
            File(previous).delete()
        }
        setSource(GlassStageSource.Video)
    }
}

internal fun persistGlassStageVideo(
    target: GlassStagePhoto,
    context: Context,
    prefs: SharedPreferences,
    scope: CoroutineScope,
    persistMutex: Mutex,
) {
    val path = target.videoPath
    scope.launch(Dispatchers.IO) {
        persistMutex.withLock {
            runCatching {
                val stored = File(context.filesDir, "glass-stage-video")
                if (path == null) {
                    stored.delete()
                    prefs.edit().remove("video_path").apply()
                } else if (path != stored.absolutePath) {
                    val pending = File(path)
                    val temp = File(context.filesDir, "glass-stage-video.tmp")
                    pending.copyTo(temp, overwrite = true)
                    if (!temp.renameTo(stored)) {
                        temp.copyTo(stored, overwrite = true)
                        temp.delete()
                    }
                    if (path.startsWith(context.cacheDir.absolutePath)) pending.delete()
                    target.videoPath = stored.absolutePath
                    prefs.edit().putString("video_path", stored.absolutePath).apply()
                } else {
                    prefs.edit().putString("video_path", stored.absolutePath).apply()
                }
            }
        }
    }
}
