package com.lilybloom.music.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lilybloom.music.R
import android.util.Log
import com.lilybloom.music.ui.poster.MiGanInpainter
import com.lilybloom.music.ui.poster.OrmbgSegmenter
import com.lilybloom.music.ui.poster.PosterSubjectCutout
import com.lilybloom.music.ui.poster.cutOutPerson
import com.lilybloom.music.ui.poster.hasSubject
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlinx.coroutines.CoroutineScope

internal fun glassStagePhotoCacheKey(target: GlassStagePhoto): String {
    // Legacy photos predate the stored id; mint one once. The id is
    // persisted with the photo, so the key survives the JPEG
    // re-encode and the cutout cache hits after a restart.
    val existing = target.id
    if (existing != null) return existing
    val minted = UUID.randomUUID().toString().replace("-", "")
    target.id = minted
    return minted
}

internal fun startGlassStageDepth(
    target: GlassStagePhoto,
    context: Context,
    scope: CoroutineScope,
    source: () -> GlassStageSource,
    setDepthModelReady: (Boolean) -> Unit,
    setShowModelConfirm: (Boolean) -> Unit,
) {
    val bitmap = target.bitmap ?: return
    val startKey = glassStagePhotoCacheKey(target)
    if (target.depthStartedFor == startKey &&
        (target.job?.isActive == true || target.cutout != null)
    ) return
    target.depthStartedFor = startKey
    target.job?.cancel()
    target.downloadJob?.cancel()
    val generation = ++target.generation
    target.depthState = GlassStageDepthState.Loading
    target.progress = 0f
    if (target.modelNotice == R.string.glass_stage_depth_blur_fallback) {
        target.modelNotice = null
    }
    fun showFallbackNotice() {
        val acknowledged = context.getSharedPreferences(
            "glass_stage", Context.MODE_PRIVATE,
        ).getString(GLASS_STAGE_FALLBACK_NOTICE_KEY, null)
        if (shouldShowGlassStageFallbackNotice(
                startKey, target.fallbackNoticeShownFor, acknowledged,
            )
        ) {
            target.fallbackNoticeShownFor = startKey
            target.modelNotice = R.string.glass_stage_depth_blur_fallback
        }
    }
    target.job = scope.launch {
        val ticker = launch {
            while (isActive && target.progress < 0.92f) {
                delay(160)
                target.progress = (target.progress + 0.04f).coerceAtMost(0.92f)
            }
        }
        try {
            val dir = File(context.cacheDir, "glass-stage").apply { mkdirs() }
            val key = glassStagePhotoCacheKey(target)
            // v12: CPU-only models and the hole-cover guard; a v11
            // background may hold the poisoned GPU-alpha fill.
            val personFile = File(dir, "$key-v12-person.png")
            val miganBackgroundFile = File(dir, "$key-v12-migan-background.png")
            val blurBackgroundFile = File(dir, "$key-v12-blur-background.png")
            val boundsFile = File(dir, "$key-v12-bounds.txt")
            withContext(Dispatchers.IO) { pruneGlassStageCache(dir, key) }
            suspend fun readCached(backgroundFile: File): PosterSubjectCutout? =
                withContext(Dispatchers.IO) {
                    if (!personFile.exists() || !backgroundFile.exists() ||
                        !boundsFile.exists()
                    ) {
                        return@withContext null
                    }
                    val parts = runCatching {
                        boundsFile.readText().split(",").map { it.toFloat() }
                    }.getOrNull()
                    val person = BitmapFactory.decodeFile(personFile.path)
                    val background = BitmapFactory.decodeFile(backgroundFile.path)
                    if (parts?.size == 4 && person != null && background != null &&
                        background.width == bitmap.width &&
                        background.height == bitmap.height
                    ) {
                        PosterSubjectCutout(
                            person,
                            com.lilybloom.music.ui.poster.PosterSubjectBounds(
                                parts[0], parts[1], parts[2], parts[3],
                            ),
                            background,
                        )
                    } else {
                        null
                    }
                }
            val cachedMigan = readCached(miganBackgroundFile)
            if (cachedMigan != null) {
                if (generation != target.generation || !isActive) return@launch
                target.cutout = cachedMigan
                target.progress = 1f
                target.depthState = GlassStageDepthState.Success
                return@launch
            }
            // No download without the confirmation popup. Until the
            // bundle is on device the photo stays static: no depth,
            // no 3D layers.
            val bundleReady = OrmbgSegmenter.isModelReady(context) &&
                MiGanInpainter.isModelReady(context)
            setDepthModelReady(bundleReady)
            val fallbackAcknowledged = context.getSharedPreferences(
                "glass_stage", Context.MODE_PRIVATE,
            ).getString(GLASS_STAGE_FALLBACK_NOTICE_KEY, null) == key
            if (!bundleReady || MiGanInpainter.isSessionDisabled() ||
                fallbackAcknowledged
            ) {
                // A blur-fill background from an earlier fallback is
                // still a working depth layer; read it instead of
                // writing it every time and never using it. When the
                // models are ready this is skipped so MI-GAN can
                // replace the blur fill.
                val cachedBlur = readCached(blurBackgroundFile)
                if (cachedBlur != null) {
                    if (generation != target.generation || !isActive) {
                        return@launch
                    }
                    target.cutout = cachedBlur
                    target.progress = 1f
                    target.depthState = GlassStageDepthState.Success
                    return@launch
                }
            }
            if (!bundleReady) {
                if (generation != target.generation || !isActive) return@launch
                target.depthState = GlassStageDepthState.Idle
                target.progress = 0f
                // Depth only affects the photo source; never prompt
                // for a download while the cover is showing.
                if (source() == GlassStageSource.Photo) {
                    setShowModelConfirm(true)
                }
                return@launch
            }
            if (generation != target.generation || !isActive) return@launch
            val subject = if (!OrmbgSegmenter.isSessionDisabled()) {
                runCatching { OrmbgSegmenter.segment(context, bitmap) }.getOrNull()
            } else {
                null
            }
            if (generation != target.generation || !isActive) return@launch
            // MI-GAN only ever sees ORMBG alpha. A missing or
            // implausible subject keeps the blur fill and notice;
            // ML Kit / flood-fill alpha is never inpainted.
            val ormbgUsable = subject != null &&
                subject.width == bitmap.width &&
                subject.height == bitmap.height && hasSubject(subject)
            if (!ormbgUsable) {
                Log.w(
                    "GlassStageDepth",
                    "depth alpha=none delegate=cpu cover=- " +
                        "bounds=- hole=- tiles=[] blur-fallback",
                )
            }
            var usedModel = false
            val cleaner: (suspend (Bitmap, Bitmap) -> Bitmap?)? =
                if (ormbgUsable && !MiGanInpainter.isSessionDisabled()) {
                { photo, separated ->
                    MiGanInpainter.inpaint(
                        context, photo, separated, alphaSource = "ormbg",
                    ).also { cleaned ->
                        usedModel = cleaned != null
                        if (cleaned == null) {
                            // Depth stays on with the blur fill;
                            // the old notice claimed a static photo.
                            showFallbackNotice()
                        }
                    }
                }
                } else {
                    null
                }
            val result = runCatching {
                cutOutPerson(bitmap, cleaner, precomputedSubject = subject)
            }.getOrNull()
            if (generation != target.generation || !isActive) return@launch
            if (result != null) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        writeFileAtomically(personFile) {
                            result.person.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                        val backgroundFile = if (usedModel) {
                            miganBackgroundFile
                        } else {
                            blurBackgroundFile
                        }
                        if (result.background == null) {
                            miganBackgroundFile.delete()
                            blurBackgroundFile.delete()
                        } else {
                            val stale = if (usedModel) {
                                blurBackgroundFile
                            } else {
                                miganBackgroundFile
                            }
                            stale.delete()
                            writeFileAtomically(backgroundFile) {
                                result.background.compress(
                                    Bitmap.CompressFormat.PNG, 100, it,
                                )
                            }
                        }
                        val b = result.bounds
                        // Bounds last: readCached requires it, so it
                        // is the commit marker for the whole set.
                        writeFileAtomically(boundsFile) {
                            it.write(
                                "${b.left},${b.top},${b.right},${b.bottom}"
                                    .toByteArray(),
                            )
                        }
                        pruneGlassStageCache(dir, key)
                    }
                }
            }
            if (generation != target.generation || !isActive) return@launch
            target.cutout = result
            if (result != null) {
                if (!usedModel && result.background != null &&
                    target.modelNotice == null
                ) {
                    showFallbackNotice()
                }
                target.progress = 1f
                target.depthState = GlassStageDepthState.Success
            } else {
                target.progress = 0f
                target.depthState = GlassStageDepthState.Failed
            }
        } finally {
            ticker.cancel()
            target.modelDownloading = false
            target.downloadJob = null
            if (generation == target.generation &&
                target.depthState == GlassStageDepthState.Loading) {
                target.depthState = GlassStageDepthState.Cancelled
                target.progress = 0f
            }
        }
    }
}

internal fun skipGlassStageDepth(target: GlassStagePhoto) {
    target.generation++
    target.downloadJob?.cancel()
    target.modelDownloading = false
    target.job?.cancel()
    target.job = null
    target.depthState = GlassStageDepthState.Cancelled
    target.progress = 0f
    target.cutout = null
}
