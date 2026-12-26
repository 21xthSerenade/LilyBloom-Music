package com.lilybloom.music.ui.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lilybloom.music.R
import com.lilybloom.music.ui.poster.MiGanInpainter
import com.lilybloom.music.ui.poster.OrmbgSegmenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope

internal fun downloadGlassStageDepthModel(
    photo: GlassStagePhoto,
    setShowModelConfirm: (Boolean) -> Unit,
) {
    // Settings entry still asks first; nothing downloads unconfirmed.
    if (!photo.modelDownloading) setShowModelConfirm(true)
}

internal fun declineGlassStageModelConfirm(
    prefs: SharedPreferences,
    photo: GlassStagePhoto,
    setShowModelConfirm: (Boolean) -> Unit,
    setDepth: (Boolean) -> Unit,
) {
    setShowModelConfirm(false)
    prefs.edit().putBoolean("depth_models_declined", true).apply()
    // Cancel means static photo only: no depth effect. Motion 3D
    // stays as set: it needs no models for the cover source, and
    // glassStageMotionEnabled already holds it for a photo
    // without depth layers.
    setDepth(false)
    skipGlassStageDepth(photo)
}

internal fun confirmGlassStageModelDownload(
    context: Context,
    scope: CoroutineScope,
    prefs: SharedPreferences,
    photo: GlassStagePhoto,
    source: () -> GlassStageSource,
    setShowModelConfirm: (Boolean) -> Unit,
    setDepthModelReady: (Boolean) -> Unit,
    setDepth: (Boolean) -> Unit,
    startDepth: (GlassStagePhoto) -> Unit,
) {
    setShowModelConfirm(false)
    if (photo.modelDownloading) return
    prefs.edit().putBoolean("depth_models_declined", false).apply()
    photo.modelNotice = null
    photo.downloadCancelExplicit = false
    photo.modelDownloading = true
    photo.modelDownloaded = 0L
    val download = scope.async {
        // One bundle, one progress bar: ormbg then MI-GAN.
        val ormbgReady = OrmbgSegmenter.download(context) { downloaded, _ ->
            photo.modelDownloaded = downloaded
        }
        if (!ormbgReady) {
            false
        } else {
            MiGanInpainter.download(context) { downloaded, _ ->
                photo.modelDownloaded = OrmbgSegmenter.MODEL_BYTES + downloaded
            }
        }
    }
    photo.downloadJob = download
    scope.launch {
        var cancelled = false
        val ready = try {
            download.await()
        } catch (e: CancellationException) {
            cancelled = true
            false
        } catch (e: Throwable) {
            false
        } finally {
            photo.modelDownloading = false
            photo.downloadJob = null
        }
        setDepthModelReady(ready)
        if (ready) {
            setDepth(true)
            if (source() == GlassStageSource.Photo && photo.bitmap != null) {
                startDepth(photo)
            }
        } else if (cancelled && photo.downloadCancelExplicit) {
            // Only the Cancel button is a refusal. Leaving Glass
            // Stage cancels this scope too, and that used to be
            // stored as declining the download forever.
            prefs.edit().putBoolean("depth_models_declined", true).apply()
            setDepth(false)
            skipGlassStageDepth(photo)
            photo.modelNotice = R.string.glass_stage_depth_model_cancelled
        } else if (cancelled) {
            // Scope left mid-download: no refusal, no state change;
            // the popup can ask again next entry.
            photo.modelDownloading = false
            photo.downloadJob = null
        } else {
            photo.modelNotice = R.string.glass_stage_depth_model_fallback
        }
    }
}

internal fun cancelGlassStageDepthModelDownload(
    photo: GlassStagePhoto,
    explicit: Boolean = true,
) {
    photo.downloadCancelExplicit = explicit
    photo.downloadJob?.cancel()
}
