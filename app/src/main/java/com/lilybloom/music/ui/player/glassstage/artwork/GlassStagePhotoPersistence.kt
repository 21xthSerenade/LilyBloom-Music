package com.lilybloom.music.ui.player

import android.content.Context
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
