package com.lilybloom.music.ui.poster

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.ui.player.mp4Restamped
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Getting a finished poster out of the app: a still image. */

/** What the probe measured and chose: the plan, its global palette, the motion cost. */
private class GifProbe(
    val plan: PosterGifPlan,
    val palette: IntArray,
    val measuredDiffBpp: Double,
)

/** Renders a handful of sample frames across the stretch. */
private fun probePosterGif(
    snapshot: PosterRenderer,
    ratio: PosterRatio,
    durationSeconds: Int,
): GifProbe {
    val probeFps = 12
    val (probeWidth, probeHeight) = ratio.size(480)
    val bitmap = Bitmap.createBitmap(probeWidth, probeHeight, Bitmap.Config.ARGB_8888)
    try {
        val lastTime = (durationSeconds - 1.0 / probeFps).coerceAtLeast(0.0)
        val fractions = listOf(0.0, 0.25, 0.5, 0.75, 1.0)
        val samples = ArrayList<IntArray>(fractions.size)
        for (fraction in fractions) {
            val time = minOf(fraction * durationSeconds, lastTime)
            snapshot.renderInto(bitmap, timeSeconds = time.toFloat())
            val pixels = IntArray(probeWidth * probeHeight)
            bitmap.getPixels(pixels, 0, probeWidth, 0, 0, probeWidth, probeHeight)
            samples += pixels
        }
        val quantizer = GifQuantizer(probeWidth)
        val palette255 = quantizer.palette(samples, maxColors = 255, stride = 3)
        val lzw = GifLzw()
        val scratch = ByteArray(probeWidth * probeHeight)
        val changed = IntArray(probeWidth * probeHeight)
        var diffBytes = 0L
        var diffCount = 0
        for (index in 1..3) {
            val baseIndices = ByteArray(probeWidth * probeHeight)
            quantizer.quantizeOrdered(
                samples[index], probeHeight, palette255,
                amplitude = 12, indices = baseIndices,
            )
            val time = minOf(
                fractions[index] * durationSeconds + 1.0 / probeFps, lastTime,
            )
            snapshot.renderInto(bitmap, timeSeconds = time.toFloat())
            val partner = IntArray(probeWidth * probeHeight)
            bitmap.getPixels(partner, 0, probeWidth, 0, 0, probeWidth, probeHeight)
            val partnerIndices = ByteArray(probeWidth * probeHeight)
            quantizer.quantizeOrdered(
                partner, probeHeight, palette255,
                amplitude = 12, indices = partnerIndices,
            )
            val diff = gifEncodeDiffFrame(
                current = partnerIndices,
                displayed = baseIndices,
                hasDisplayed = true,
                source = partner,
                palette = palette255,
                frameWidth = probeWidth,
                frameHeight = probeHeight,
                transparentIndex = palette255.size,
                tolerance = 7,
                lzw = lzw,
                minCodeSize = gifTableBits(255),
                scratch = scratch,
                changedPositions = changed,
            )
            diffBytes += (diff?.encoded?.size ?: 24) + 24
            diffCount++
        }
        val measured = if (diffCount > 0) {
            diffBytes.toDouble() / diffCount / (probeWidth * probeHeight)
        } else {
            GIF_TYPICAL_DIFF_BPP
        }
        val plan = posterGifChoosePlan(durationSeconds, ratio, measured)
        val palette = if (plan.colors >= 255) {
            palette255
        } else {
            quantizer.palette(samples, maxColors = plan.colors, stride = 3)
        }
        return GifProbe(plan, palette, measured)
    } finally {
        bitmap.recycle()
    }
}

/** The animated GIF of the poster's own animation. */
internal suspend fun exportPosterGif(
    context: Context,
    renderer: PosterRenderer,
    ratio: PosterRatio,
    durationSeconds: Int,
    onProgress: (Int) -> Unit,
): PosterExportResult? = withContext(Dispatchers.Default) {
    clearPosterExportError()
    runCatching {
        val budget = posterGifBudgetBytes(durationSeconds)
        val snapshot = renderer.snapshot()
        onProgress(2)
        val probe = probePosterGif(snapshot, ratio, durationSeconds)
        val plan = probe.plan
        val (w, h) = ratio.size(plan.shortSide)
        val fps = plan.fps
        val frames = durationSeconds.toLong() * fps
        require(frames > 0L) { "duration must be positive" }
        val totalDelayCs = (frames * 100.0 / fps).roundToLong()
        fun elapsedCs(frame: Long): Long = (frame * 100.0 / fps).roundToLong()
        val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
        val file = File(folder, "poster.gif")
        val bitmaps = List(2) {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }
        var guardLevel = 0
        file.outputStream().buffered().use { out ->
            val gif = GifWriter(out, w, h, probe.palette)
            gif.writeHeader()
            val quantizer = GifQuantizer(w)
            val lzw = GifLzw()
            val pixels = IntArray(w * h)
            val indices = ByteArray(w * h)
            val displayed = ByteArray(w * h)
            var hasDisplayed = false
            val scratch = ByteArray(w * h)
            val changed = IntArray(w * h)
            coroutineScope {
                fun renderAsync(frame: Long): Deferred<Bitmap> =
                    async(Dispatchers.Default) {
                        val bitmap = bitmaps[(frame % 2L).toInt()]
                        snapshot.renderInto(
                            bitmap, timeSeconds = frame.toFloat() / fps,
                        )
                        bitmap
                    }
                var pending = renderAsync(0L)
                var frame = 0L
                var lastProgress = -1
                while (frame < frames) {
                    currentCoroutineContext().ensureActive()
                    guardLevel = posterGifGuardLevel(
                        guardLevel, gif.bytesWritten, frame, frames, budget,
                    )
                    val remainingDelay = totalDelayCs - elapsedCs(frame)
                    if (hasDisplayed &&
                        gif.bytesWritten +
                        posterGifHeldReserveBytes(remainingDelay) >= budget
                    ) {
                        pending.await()
                        gif.writeHeld(remainingDelay)
                        onProgress(95)
                        frame = frames
                        break
                    }
                    val bitmap = pending.await()
                    if (frame + 1L < frames) pending = renderAsync(frame + 1L)
                    val delay = gifFrameDelayCs(frame, fps)
                    val skip = guardLevel >= 3 && hasDisplayed && frame % 2L == 1L
                    if (skip) {
                        gif.writeHeld(delay.toLong())
                    } else {
                        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                        val amplitude = when (guardLevel) {
                            0 -> plan.ditherAmplitude
                            1 -> plan.ditherAmplitude / 2
                            else -> 0
                        }
                        val tolerance = plan.diffTolerance *
                            (1 shl minOf(guardLevel, 2))
                        quantizer.quantizeOrdered(
                            pixels, h, probe.palette, amplitude, indices,
                        )
                        val diff = gifEncodeDiffFrame(
                            current = indices,
                            displayed = displayed,
                            hasDisplayed = hasDisplayed,
                            source = pixels,
                            palette = probe.palette,
                            frameWidth = w,
                            frameHeight = h,
                            transparentIndex = gif.transparentIndex,
                            tolerance = tolerance,
                            lzw = lzw,
                            minCodeSize = gif.minCodeSize,
                            scratch = scratch,
                            changedPositions = changed,
                        )
                        if (diff == null) {
                            gif.writeHeld(delay.toLong())
                        } else {
                            val reserve = posterGifHeldReserveBytes(
                                totalDelayCs - elapsedCs(frame + 1L),
                            )
                            if (hasDisplayed && !posterGifFrameFits(
                                    gif.bytesWritten,
                                    diff.encoded.size + 24,
                                    reserve,
                                    budget,
                                )
                            ) {
                                gif.writeHeld(delay.toLong())
                                guardLevel = maxOf(guardLevel, 3)
                            } else {
                                gif.writeFrame(diff, delay)
                                gifApplyDiffFrame(
                                    indices, displayed, changed, diff.changedCount,
                                )
                                hasDisplayed = true
                            }
                        }
                    }
                    val progress = 5 + (((frame + 1) * 90) / frames).toInt()
                    if (progress != lastProgress) {
                        lastProgress = progress
                        onProgress(progress)
                    }
                    frame++
                }
            }
            gif.writeTrailer()
            Log.i(
                EXPORT_TAG,
                "gif plan=${plan.shortSide}x${plan.fps}fps colors=${plan.colors} " +
                    "measuredBpp=${probe.measuredDiffBpp} guard=$guardLevel " +
                    "bytes=${gif.bytesWritten} budget=$budget",
            )
        }
        check(file.length() > 0L) { "GIF file is empty" }
        onProgress(100)
        PosterExportResult(file, "image/gif")
    }.onFailure { error ->
        if (error is kotlinx.coroutines.CancellationException) throw error
        recordPosterExportError("gif: ${error.message ?: error.javaClass.simpleName}")
    }.getOrNull()
}
