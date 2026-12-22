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

/**
 * Getting a finished poster out of the app: a still image, a motion photo
 * (a JPEG still with the rendered MP4 appended, described by XMP), an
 * animated GIF, or a video with the song on it. The video path follows the
 * lyrics share's Media3 Transformer pattern: a base sequence (the user's
 * video, or the poster's background held still), the cards and person drawn
 * over every frame by a [BitmapOverlay], and the song's audio clipped to the
 * stretch the user chose. The user picks quality, length and frame rate;
 * nothing here caps them, and progress is the exporter's own.
 */

internal data class PosterExportResult(
    val file: File,
    val mimeType: String,
    /** False when song audio was asked for but could not be had. */
    val audioIncluded: Boolean = true,
    /**
     * The frame rate the video actually encoded at. Lower than requested
     * only when this device's encoder refused the requested rate and the
     * export fell back; the editor says so instead of hiding it.
     */
    val frameRateUsed: Int = 0,
    /**
     * The frame the moving half actually encoded at. The requested
     * size unless this device's encoder refused every budgeted
     * configuration at that size and the ladder stepped the video
     * down; the editor says so instead of hiding it. Zero when the
     * export carries no video.
     */
    val widthUsed: Int = 0,
    val heightUsed: Int = 0,
    /**
     * True for a motion photo, so the gallery save keeps the MP filename
     * pattern readers look for and the JPEG type galleries index.
     */
    val motionPhoto: Boolean = false,
)

private const val SHARE_FOLDER = "shared"
private const val EXPORT_TAG = "PosterExport"

/**
 * The last export failure in plain detail: stage, encoder and cause.
 * Every export path used to swallow its exception into a bare null, so
 * a failed motion photo, image, GIF and video all read as the same
 * unexplained error and the real cause was nowhere to be found. The
 * editor can show this beside its failure message; it is also logged.
 */
@Volatile
private var lastPosterExportError: String? = null

internal fun posterExportLastError(): String? = lastPosterExportError

internal fun recordPosterExportError(detail: String) {
    lastPosterExportError = detail
    Log.e(EXPORT_TAG, detail)
}

private fun clearPosterExportError() {
    lastPosterExportError = null
}

/** JPEG quality of a motion photo's still: gallery grade, not archive grade. */
internal const val MOTION_PHOTO_JPEG_QUALITY = 88

/** AAC bitrate inside a motion photo; the song stays clear at this rate. */
internal const val MOTION_PHOTO_AUDIO_BITRATE = 96_000

/** AAC bitrate inside a plain poster video. */
internal const val POSTER_VIDEO_AUDIO_BITRATE = 128_000

/**
 * A motion photo is budgeted whole, and the budget is hard. A gallery
 * motion photo is a few seconds of gentle motion; a poster the user
 * stretched to thirty seconds at 1080p and 60 fps used to encode at
 * 24 Mbps and land as a 91 MB JPEG no gallery wants. The finished
 * file, still, video, song and container together, stays inside
 * [MOTION_PHOTO_BUDGET_BYTES] however long or fast the chosen stretch
 * is: the video bitrate is derived from what is left after the still
 * and the song are paid for, there is no quality floor that can spend
 * past it, the encoder is handed constant bitrate so it cannot drift
 * over its share, and the wrapped file is measured afterwards and
 * re-encoded leaner if a device encoder still overshot. Duration and
 * frame rate stay the user's choices; only the bits per frame give.
 */
internal const val MOTION_PHOTO_BUDGET_BYTES = 8_000_000L

/** The moving half's own sub-cap inside the whole-file budget. */
internal const val MOTION_PHOTO_VIDEO_BUDGET_BYTES = 6_000_000L

/** Bytes held back for the MP4 container, the XMP packet and slack. */
internal const val MOTION_PHOTO_CONTAINER_RESERVE_BYTES = 64_000L

/**
 * Estimated JPEG still size at [MOTION_PHOTO_JPEG_QUALITY] for a frame
 * of [width] by [height]: a photographic poster with type and card
 * edges lands near a fifth of a byte a pixel. The export itself knows
 * the still's exact size before the video encodes and budgets from
 * that; this estimate is for the number the editor shows beforehand.
 */
internal fun motionPhotoStillEstimateBytes(width: Int, height: Int): Long =
    (width.toLong() * height.toLong() * 0.22f).toLong()

/**
 * H.264 bitrate for a poster frame of [width] by [height] at
 * [frameRate] over [durationSeconds]. The poster is mostly still, the
 * cards bobbing and an effect running over a held ground, so inter
 * frame prediction carries it far below camera footage rates: the
 * budget is bits per pixel, not a fixed ladder. Above 30 fps the
 * effective rate grows with the square root of the frame rate, because
 * neighbouring frames at 60 or 120 fps differ half as much again and
 * the encoder does not need twice the bits to say so.
 *
 * A motion photo additionally caps the whole finished file at
 * [MOTION_PHOTO_BUDGET_BYTES]: [stillBytes] (the exact JPEG size when
 * the export already rendered it, the estimate otherwise) and the
 * song's share at [MOTION_PHOTO_AUDIO_BITRATE] unless [silent] come
 * off the top, and the video gets what remains, never more than
 * [MOTION_PHOTO_VIDEO_BUDGET_BYTES]. No floor spends past the budget;
 * the only floor is the 200 kbps under which encoders refuse, so a
 * stretch so long that even that cannot fit is the one case the
 * estimate honestly shows over budget. A plain video keeps the richer
 * rate the user asked for, still well under the old fixed ladder.
 */
internal fun posterVideoBitrate(
    width: Int,
    height: Int,
    frameRate: Int,
    durationSeconds: Int,
    motionPhoto: Boolean,
    silent: Boolean = false,
    stillBytes: Long = -1L,
): Int {
    val pixels = width.toLong() * height.toLong()
    val fps = frameRate.coerceAtLeast(1).toFloat()
    val effectiveFps = if (fps <= 30f) fps else 30f * sqrt(fps / 30f)
    val bitsPerPixel = if (motionPhoto) 0.06f else 0.10f
    var bitrate = pixels * effectiveFps * bitsPerPixel
    if (motionPhoto) {
        val budgetBitrate = motionPhotoBudgetBitrate(
            width, height, durationSeconds, silent, stillBytes,
        ).toFloat()
        bitrate = minOf(bitrate, budgetBitrate, 6_000_000f)
    } else {
        bitrate = minOf(bitrate, 12_000_000f)
    }
    // Rounded down for a motion photo: rounding up spent two bytes
    // past the budget at exactly the boundary, and hard means hard.
    val rounded = if (motionPhoto) floor(bitrate).toInt() else bitrate.roundToInt()
    return rounded.coerceAtLeast(200_000)
}

/**
 * The most a motion photo's video may spend per second and stay
 * inside the whole-file budget: what is left after the still, the
 * song and the container reserve are paid for, never more than the
 * moving half's own sub-cap. This is the ceiling the encode ladder
 * may raise a reluctant encoder's floor to; the bitrate it starts
 * from is usually leaner, which is the headroom that keeps the
 * estimate honest when an encoder demands more.
 */
internal fun motionPhotoBudgetBitrate(
    width: Int,
    height: Int,
    durationSeconds: Int,
    silent: Boolean = false,
    stillBytes: Long = -1L,
): Int {
    val seconds = durationSeconds.coerceAtLeast(1).toLong()
    val still = if (stillBytes >= 0L) {
        stillBytes
    } else {
        motionPhotoStillEstimateBytes(width, height)
    }
    val audioBytes = if (silent) {
        0L
    } else {
        MOTION_PHOTO_AUDIO_BITRATE.toLong() * seconds / 8L
    }
    val videoBudgetBytes = minOf(
        MOTION_PHOTO_VIDEO_BUDGET_BYTES,
        MOTION_PHOTO_BUDGET_BYTES - still - audioBytes -
            MOTION_PHOTO_CONTAINER_RESERVE_BYTES,
    ).coerceAtLeast(0L)
    return floor(videoBudgetBytes * 8f / seconds).toInt()
}

/**
 * The bitrate a motion photo re-encodes at after landing over budget:
 * the video's share scaled by how far the whole file overshot, with
 * a tenth held back for the encoder's own drift. Pure, so the retry
 * arithmetic is testable without a device encoder.
 */
internal fun motionPhotoRetryBitrate(
    currentBitrate: Int,
    actualFileBytes: Long,
    stillBytes: Long,
    durationSeconds: Int,
    silent: Boolean,
): Int {
    val seconds = durationSeconds.coerceAtLeast(1).toLong()
    val audioBytes = if (silent) {
        0L
    } else {
        MOTION_PHOTO_AUDIO_BITRATE.toLong() * seconds / 8L
    }
    val targetVideoBytes = (MOTION_PHOTO_BUDGET_BYTES - stillBytes -
        audioBytes - MOTION_PHOTO_CONTAINER_RESERVE_BYTES).coerceAtLeast(0L)
    val actualVideoBytes = (actualFileBytes - stillBytes - audioBytes)
        .coerceAtLeast(1L)
    val scaled = currentBitrate.toDouble() * targetVideoBytes /
        actualVideoBytes * 0.90
    return floor(scaled).toInt().coerceIn(200_000, currentBitrate)
}

/** The AAC bitrate an export of this kind carries beside its video. */
internal fun posterAudioBitrate(motionPhoto: Boolean): Int =
    if (motionPhoto) MOTION_PHOTO_AUDIO_BITRATE else POSTER_VIDEO_AUDIO_BITRATE

/**
 * Estimated finished size in bytes for a video or motion photo export,
 * from the same bitrate, duration, audio rate and still estimate the
 * encoder is handed, so the number the editor shows before the export
 * is the number the file lands near, and a motion photo's estimate
 * sits inside the same hard budget the export enforces afterwards.
 * The container reserve is counted, not waved at; constant bitrate
 * encoding is what keeps the real file close to this figure.
 */
internal fun posterExportEstimateBytes(
    width: Int,
    height: Int,
    frameRate: Int,
    durationSeconds: Int,
    motionPhoto: Boolean,
    silent: Boolean,
): Long {
    val seconds = durationSeconds.coerceAtLeast(1).toLong()
    val video = posterVideoBitrate(
        width, height, frameRate, durationSeconds, motionPhoto, silent,
    ).toLong() * seconds / 8L
    val audio = if (silent) {
        0L
    } else {
        posterAudioBitrate(motionPhoto).toLong() * seconds / 8L
    }
    val still = if (motionPhoto) {
        motionPhotoStillEstimateBytes(width, height)
    } else {
        0L
    }
    val container = if (motionPhoto) {
        MOTION_PHOTO_CONTAINER_RESERVE_BYTES
    } else {
        (video + audio) / 100L
    }
    return video + audio + still + container
}

/**
 * The still poster at the chosen quality, written to the share folder.
 * JPEG at high quality: the poster is opaque, and PNG compression of a
 * 1080 by 1920 frame took seconds on a weak phone for a file several
 * times larger, with no progress to show for it. Rendering runs on a
 * snapshot of the editor's renderer, so the export never races the
 * preview's per-frame drawing over shared caches.
 */
internal suspend fun exportPosterImage(
    context: Context,
    renderer: PosterRenderer,
    ratio: PosterRatio,
    shortSide: Int,
    onProgress: (Int) -> Unit = {},
): PosterExportResult? = withContext(Dispatchers.Default) {
    clearPosterExportError()
    onProgress(5)
    runCatching {
        val (w, h) = ratio.size(shortSide)
        val bitmap = renderer.snapshot().render(w, h, timeSeconds = 0f)
        onProgress(55)
        val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
        val file = File(folder, "poster.jpg")
        file.outputStream().buffered().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)) {
                "JPEG encode failed"
            }
        }
        check(file.length() > 0L) { "image file is empty" }
        onProgress(100)
        PosterExportResult(file, "image/jpeg")
    }.onFailure { error ->
        if (error is kotlinx.coroutines.CancellationException) throw error
        recordPosterExportError("image: ${error.message ?: error.javaClass.simpleName}")
    }.getOrNull()
}

/**
 * A GIF export is budgeted whole, and the budget is hard. Ten seconds
 * lands inside eight megabytes, the size a chat app will actually
 * send; shorter stretches get less, longer ones more, but only with
 * the square root of the duration and never past twelve megabytes,
 * so a minute of poster cannot grow linearly into the tens of
 * megabytes the per-frame palette export produced. The duration
 * itself stays the user's choice, however long they asked for: the
 * plan below steps resolution, rate, colours and dithering down to
 * fit, and the writer's guard holds the finished file inside this
 * number even when a poster's motion costs more than the plan
 * predicted.
 */
internal fun posterGifBudgetBytes(durationSeconds: Int): Long {
    val seconds = durationSeconds.coerceAtLeast(1).toDouble()
    return (8_000_000.0 * sqrt(seconds / 10.0)).roundToLong()
        .coerceIn(2_500_000L, 12_000_000L)
}

/**
 * One rung of the GIF plan ladder: the frame's short side, its frame
 * rate, how many colours the one global palette may hold (the slot
 * after them is transparency), the ordered dither's peak-to-peak
 * amplitude in channel units, and how far a pixel's colour may drift
 * from what is already displayed before the diff repaints it.
 */
internal data class PosterGifPlan(
    val shortSide: Int,
    val fps: Int,
    val colors: Int,
    val ditherAmplitude: Int,
    val diffTolerance: Int,
)

/**
 * The ladder, richest first. Short stretches keep a 480 to 540 short
 * side at twelve frames a second, which is where the poster stops
 * looking burik; the rungs below trade rate, then frame, then
 * colours and dither, in that order, because a slightly softer frame
 * at a steady rate reads better than a sharp one that stutters, and
 * dither noise is the most expensive thing LZW carries. The leanest
 * rung exists so an arbitrarily long stretch still has a plan: the
 * guard then holds frames rather than letting the file grow.
 */
private val POSTER_GIF_PLANS = listOf(
    PosterGifPlan(540, 12, 255, 14, 6),
    PosterGifPlan(480, 12, 255, 12, 7),
    PosterGifPlan(480, 10, 255, 10, 8),
    PosterGifPlan(432, 10, 255, 10, 9),
    PosterGifPlan(400, 10, 191, 8, 10),
    PosterGifPlan(360, 10, 127, 8, 11),
    PosterGifPlan(360, 8, 127, 6, 12),
    PosterGifPlan(320, 8, 95, 6, 14),
    PosterGifPlan(288, 8, 63, 4, 16),
    PosterGifPlan(256, 6, 63, 0, 20),
)

/**
 * Typical diff-frame cost in bytes a pixel at the reference settings
 * (255 colours, dither amplitude 12, tolerance 7, twelve frames a
 * second), for the estimate the editor shows before anything has
 * rendered. The export itself probes the actual poster and chooses
 * its plan from the measured cost instead; this constant only has to
 * be honest for a typical poster, and the hard budget bounds how far
 * wrong it can be.
 */
private const val GIF_TYPICAL_DIFF_BPP = 0.16

/** Full first frame cost in bytes a pixel at the reference settings. */
private const val GIF_FIRST_FRAME_BPP = 0.34

/** The share of the budget a plan may predict spending; the rest is headroom. */
private const val GIF_BUDGET_FILL = 0.86

/** Bits of colour table [colors] palette entries plus transparency need. */
internal fun gifTableBits(colors: Int): Int {
    var bits = 2
    while ((1 shl bits) < colors + 1) bits++
    return bits
}

/**
 * Modelled finished size of a GIF at [plan] over [durationSeconds],
 * from a diff-frame cost of [diffBytesPerPixel] measured or assumed
 * at the reference settings. Fewer colours, lighter dither and a
 * wider diff tolerance each shrink the LZW stream; a lower frame
 * rate makes each surviving frame differ more from the last, which
 * the square-root term charges for. The header and the global colour
 * table are counted, not waved at.
 */
internal fun posterGifModelBytes(
    plan: PosterGifPlan,
    width: Int,
    height: Int,
    durationSeconds: Int,
    diffBytesPerPixel: Double = GIF_TYPICAL_DIFF_BPP,
): Long {
    val pixels = width.toLong() * height.toLong()
    val frames = durationSeconds.coerceAtLeast(1).toLong() * plan.fps
    val colorFactor = (log2(plan.colors + 1.0) / 8.0).pow(1.5)
    val ditherFactor = 0.82 + 0.015 * plan.ditherAmplitude
    val toleranceFactor = (8.0 / (plan.diffTolerance + 1)).pow(0.35)
    val fpsFactor = sqrt(12.0 / plan.fps)
    val first = pixels * GIF_FIRST_FRAME_BPP * colorFactor * ditherFactor
    val diff = (frames - 1).coerceAtLeast(0L) * pixels * diffBytesPerPixel *
        colorFactor * ditherFactor * toleranceFactor * fpsFactor
    val header = 1024L + (1 shl gifTableBits(plan.colors)) * 3L
    return header + (first + diff).roundToLong()
}

/**
 * The richest plan whose modelled size fits inside
 * [GIF_BUDGET_FILL] of the hard budget for [durationSeconds] at
 * [ratio]. [measuredDiffBpp] is the probe's reading of this poster's
 * actual motion; without it the typical cost stands in, which is
 * what the editor's estimate is built on. A stretch so long that
 * even the leanest rung models over budget still gets that rung:
 * the writer's guard holds frames to keep the file inside the
 * budget, and the duration is never shortened behind the user.
 */
internal fun posterGifChoosePlan(
    durationSeconds: Int,
    ratio: PosterRatio,
    measuredDiffBpp: Double? = null,
): PosterGifPlan {
    val budget = posterGifBudgetBytes(durationSeconds)
    val bpp = (measuredDiffBpp ?: GIF_TYPICAL_DIFF_BPP).coerceIn(0.005, 0.80)
    return POSTER_GIF_PLANS.firstOrNull { plan ->
        val (width, height) = ratio.size(plan.shortSide)
        posterGifModelBytes(plan, width, height, durationSeconds, bpp) <=
            budget * GIF_BUDGET_FILL
    } ?: POSTER_GIF_PLANS.last()
}

/** The GIF's short side and frame rate for a typical poster; see [posterGifChoosePlan]. */
internal fun posterGifPlan(durationSeconds: Int): Pair<Int, Int> =
    posterGifChoosePlan(durationSeconds, PosterRatio.STORY)
        .let { it.shortSide to it.fps }

/**
 * Estimated finished GIF size for the number the editor shows
 * beforehand: the modelled size of the plan a typical poster would
 * get, never above the hard budget the export enforces. The export
 * probes the real poster and re-plans from its measured motion, so
 * a quiet poster lands under this figure at a richer plan and a busy
 * one lands near it at a leaner plan, instead of the old export's
 * silent eighteen megabytes.
 */
internal fun posterGifEstimateBytes(durationSeconds: Int, ratio: PosterRatio): Long {
    val plan = posterGifChoosePlan(durationSeconds, ratio)
    val (width, height) = ratio.size(plan.shortSide)
    return minOf(
        posterGifBudgetBytes(durationSeconds),
        posterGifModelBytes(plan, width, height, durationSeconds),
    )
}

/**
 * Delay of frame [frame] at [fps] in centiseconds, by cumulative
 * rounding, so twelve frames a second alternates eight and nine
 * centiseconds and a ten second GIF lasts ten seconds rather than
 * the eight and a third a flat eight would give it.
 */
internal fun gifFrameDelayCs(frame: Long, fps: Int): Int =
    (((frame + 1) * 100.0 / fps).roundToLong() -
        (frame * 100.0 / fps).roundToLong()).toInt().coerceAtLeast(2)

/**
 * The writer guard's lean level for the frames still to come, from
 * what the file has spent so far. The projection charges the first
 * frame as roughly three diff frames, so an expensive opening does
 * not trigger a panic; past that, a projection over budget steps
 * the level up, and levels never step back down, because the
 * catch-up burst a wider tolerance was holding back would cost
 * more than the calm it bought. Level one halves the dither and
 * doubles the diff tolerance, level two drops dither and quadruples
 * the tolerance, level three also holds every second frame.
 */
internal fun posterGifGuardLevel(
    level: Int,
    bytesWritten: Long,
    frame: Long,
    frames: Long,
    budget: Long,
): Int {
    if (frame <= 0L || frames <= 0L) return level
    val projected = bytesWritten.toDouble() * (frames + 2) / (frame + 2)
    return when {
        projected > budget * 1.45 -> maxOf(level, 3)
        projected > budget * 1.18 -> maxOf(level, 2)
        projected > budget * 1.02 -> maxOf(level, 1)
        else -> level
    }.coerceAtMost(4)
}

/** Bytes held back so the remaining stretch can always be held frames plus trailer. */
internal fun posterGifHeldReserveBytes(remainingDelayCs: Long): Long =
    ((remainingDelayCs + 999L) / 1000L).coerceAtLeast(1L) * 40L + 16L

/**
 * Whether one encoded frame may be written and still leave the
 * reserve that guarantees the rest of the stretch fits. This check,
 * run before every frame after the first, is what makes the budget
 * hard rather than a target: a frame that would break it is held
 * instead, and the displayed image simply stays where it was.
 */
internal fun posterGifFrameFits(
    bytesWritten: Long,
    frameBytes: Int,
    reserveBytes: Long,
    budget: Long,
): Boolean = bytesWritten + frameBytes + reserveBytes <= budget

/** What the probe measured and chose: the plan, its global palette, the motion cost. */
private class GifProbe(
    val plan: PosterGifPlan,
    val palette: IntArray,
    val measuredDiffBpp: Double,
)

/**
 * Renders a handful of sample frames across the stretch, cuts the
 * one global palette from them, and encodes three real diff frames
 * at the reference settings to measure what this poster's motion
 * actually costs a pixel. The plan is then chosen from that
 * measurement, so a still poster earns the rich rung and a busy one
 * steps down before a byte is written, instead of both being sized
 * by a guess. Eight extra renders against a hundred or more for the
 * export itself is a fair price for landing near the estimate.
 */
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

/**
 * The animated GIF of the poster's own animation. GIF is what every
 * gallery and chat app plays inline; its frame, rate, colours and
 * dithering follow the plan the probe chose inside the hard budget,
 * and one global palette serves every frame, so colours cannot
 * flicker between frames and the LZW stream spends its dictionary
 * on the picture instead of on a new palette's noise every frame.
 * The motion photo choice beside it carries the full quality video.
 *
 * Frames render into two reused bitmaps on a renderer snapshot, in a
 * pipeline: the next frame renders while the writer compresses the
 * current one. Each frame is diffed against what is already
 * displayed and only its changed rectangle is written, unchanged
 * pixels inside the rectangle going down as transparency under
 * disposal one, so the held background of a poster costs almost
 * nothing per frame. The guard watches the bytes against the budget
 * and leans the remaining frames out if this poster's motion costs
 * more than the probe saw; a frame that would break the budget is
 * held, never written, so the finished file is inside the budget
 * by construction.
 */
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
        // A custom duration can be long; count frames in Long so the loop
        // itself never overflows, however long the user asked for.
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
                        // The budget is spent: hold the displayed frame
                        // for the rest of the stretch. The duration the
                        // user chose is kept whole; only the motion
                        // stops, and the file stays inside the budget.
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

/**
 * The poster as a video. [userVideo] plays behind the cards when given;
 * otherwise the poster's own scene is encoded frame by frame through
 * the hardware MediaCodec encoder on a background thread. [song]
 * supplies the audio from [audioStartMs] unless [silent]; a song whose
 * audio cannot be reached exports silent and says so in the result
 * instead of failing the whole export.
 *
 * Failure is classified, not retried blindly. The old path tried every
 * frame rate, both portrait modes and both audio choices in sequence,
 * up to twenty full encodes, discarding each error, so a failure that
 * could never succeed took minutes and still said nothing. Now the
 * direct encoder steps its rate down only when an encoder refuses a
 * configuration, the Transformer fallback runs once, and the detail of
 * the last failure is kept for the editor to show.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun exportPosterVideo(
    context: Context,
    renderer: PosterRenderer,
    ratio: PosterRatio,
    shortSide: Int,
    durationSeconds: Int,
    frameRate: Int,
    userVideo: Uri?,
    userVideoDurationMs: Long,
    song: Song?,
    silent: Boolean,
    audioStartMs: Long,
    onProgress: (Int) -> Unit,
    motionPhoto: Boolean = false,
    // A motion photo budgets from its still's exact size, and a retry
    // after an overshoot names the leaner bitrate outright.
    stillBytes: Long = -1L,
    videoBitrateOverride: Int? = null,
): PosterExportResult? {
    clearPosterExportError()
    val (width, height) = ratio.size(shortSide)
    val videoBitrate = videoBitrateOverride ?: posterVideoBitrate(
        width, height, frameRate, durationSeconds, motionPhoto,
        silent = silent || song == null,
        stillBytes = stillBytes,
    )
    val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
    val out = File(folder, "poster.mp4")
    val audio = if (!silent && song != null) posterAudioFor(song) else null
    if (userVideo == null) {
        try {
            val direct = encodePosterVideoDirect(
                context = context,
                renderer = renderer.snapshot(),
                width = width,
                height = height,
                durationSeconds = durationSeconds,
                frameRate = frameRate,
                videoBitrate = videoBitrate,
                audioBitrate = posterAudioBitrate(motionPhoto),
                // Constant bitrate for a motion photo: the budget is
                // a hard file size, and variable bitrate is exactly
                // the freedom to drift past it. A plain video keeps
                // variable bitrate and spends where the motion is.
                constantBitrate = motionPhoto,
                iFrameIntervalSeconds = if (motionPhoto) 2 else 1,
                audio = audio,
                audioStartMs = audioStartMs,
                out = out,
                onProgress = onProgress,
                // The ladder may raise a reluctant encoder's floor
                // as far as the budget ceiling, and no further on
                // its budgeted rungs.
                bitrateCeiling = if (motionPhoto) {
                    maxOf(
                        videoBitrate,
                        motionPhotoBudgetBitrate(
                            width, height, durationSeconds,
                            silent = silent || song == null,
                            stillBytes = stillBytes,
                        ),
                    )
                } else {
                    videoBitrate
                },
            )
            return PosterExportResult(
                out, "video/mp4",
                audioIncluded = direct.audioIncluded || silent || song == null,
                frameRateUsed = direct.frameRateUsed,
                widthUsed = direct.widthUsed,
                heightUsed = direct.heightUsed,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            recordPosterExportError(
                "direct encoder: ${e.message ?: e.javaClass.simpleName}; trying fallback",
            )
        }
    }
    return exportPosterVideoViaTransformer(
        context, renderer.snapshot(), width, height, durationSeconds,
        frameRate, userVideo, userVideoDurationMs, audio, silent || song == null,
        audioStartMs, out, onProgress, videoBitrate, posterAudioBitrate(motionPhoto),
        if (motionPhoto) 2f else 1f,
        constantBitrate = motionPhoto,
    )
}

/**
 * The Transformer path: the user's clip behind the cards, or the
 * fallback when the direct encoder cannot run on this device. One
 * attempt with the song, one silent attempt if the audio is what
 * failed, and a frame rate step-down only on an encoder refusal.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun exportPosterVideoViaTransformer(
    context: Context,
    renderer: PosterRenderer,
    width: Int,
    height: Int,
    durationSeconds: Int,
    frameRate: Int,
    userVideo: Uri?,
    userVideoDurationMs: Long,
    audio: PosterAudio?,
    silentExpected: Boolean,
    audioStartMs: Long,
    out: File,
    onProgress: (Int) -> Unit,
    videoBitrate: Int,
    audioBitrate: Int,
    iFrameIntervalSeconds: Float,
    constantBitrate: Boolean = false,
): PosterExportResult? {
    val durationMs = durationSeconds * 1000L
    val folder = out.parentFile ?: context.cacheDir
    // The still backdrop is written once as JPEG, which the decoder
    // opens far faster than the PNG this used to be.
    val backdropFile: File? = if (userVideo == null) {
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(folder, "poster-backdrop.jpg")
                val picture = renderer.render(
                    width, height, mode = PosterRenderer.Mode.BACKGROUND,
                )
                file.outputStream().buffered().use { sink ->
                    check(picture.compress(Bitmap.CompressFormat.JPEG, 92, sink)) {
                        "backdrop JPEG encode failed"
                    }
                }
                file
            }.onFailure { error ->
                recordPosterExportError("backdrop: ${error.message}")
            }.getOrNull()
        } ?: return null
    } else {
        null
    }

    fun baseSequence(fps: Int): EditedMediaItemSequence = if (userVideo != null) {
        // The user's clip, cut or repeated to the chosen length, muted: the
        // song (or silence) is the poster's sound, never the clip's own.
        val clipMs = if (userVideoDurationMs > 0) minOf(userVideoDurationMs, durationMs) else durationMs
        val repeats = if (userVideoDurationMs > 0 && userVideoDurationMs < durationMs) {
            ((durationMs + userVideoDurationMs - 1) / userVideoDurationMs).toInt()
        } else {
            1
        }
        val items = List(repeats) { index ->
            val end = if (index == repeats - 1) {
                minOf(clipMs, durationMs - userVideoDurationMs * (repeats - 1))
            } else {
                clipMs
            }
            EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(userVideo)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(0L)
                            .setEndPositionMs(end.coerceAtLeast(1L))
                            .build(),
                    )
                    .build(),
            )
                .setFrameRate(fps)
                .setRemoveAudio(true)
                .build()
        }
        EditedMediaItemSequence.Builder(items).build()
    } else {
        val still = EditedMediaItem.Builder(
            MediaItem.Builder()
                .setUri(Uri.fromFile(backdropFile!!))
                .setMimeType(MimeTypes.IMAGE_JPEG)
                .setImageDurationMs(durationMs)
                .build(),
        )
            .setFrameRate(fps)
            .build()
        EditedMediaItemSequence.Builder(still).build()
    }

    suspend fun attempt(
        withAudio: Boolean,
        config: PosterEncodeConfig,
    ): TransformOutcome {
        val sequences = mutableListOf(baseSequence(config.frameRate))
        var songFactory: MediaSource.Factory = DefaultMediaSourceFactory(context)
        if (withAudio) {
            val source = audio ?: return TransformOutcome(false, "no audio source", false)
            val item = EditedMediaItem.Builder(
                MediaItem.Builder()
                    .setUri(source.uri)
                    .setTag(PosterSongAudio)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(audioStartMs)
                            .setEndPositionMs(audioStartMs + durationMs)
                            .build(),
                    )
                    .build(),
            )
                .setRemoveVideo(true)
                .build()
            sequences += EditedMediaItemSequence.Builder(item).build()
            source.factory?.let { songFactory = DefaultMediaSourceFactory(it) }
        }
        // One presentation at exactly the picked ratio, after the
        // overlay. The base sequence used to carry its own presentation
        // as well, so every frame was scaled twice through the effect
        // chain before it reached the encoder.
        val composition = Composition.Builder(sequences)
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(
                        OverlayEffect(
                            listOf(
                                PosterOverlay(
                                    renderer, config.width, config.height,
                                    config.frameRate,
                                ),
                            ),
                        ),
                        Presentation.createForWidthAndHeight(
                            config.width, config.height,
                            Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
                        ),
                    ),
                ),
            )
            .build()
        // Portrait frames encoded as portrait, upright in the file itself.
        // A device whose encoder refuses true portrait falls back to the
        // rotation-flag default rather than failing the export.
        // A stepped down rung keeps the same total budget: the
        // bitrate was chosen for the duration and frame, and fewer
        // frames or a smaller frame only spend it more richly each.
        val portrait = transformPoster(
            context, composition, songFactory, out, config.bitrate, audioBitrate,
            iFrameIntervalSeconds, true, onProgress, config.mode,
        )
        if (portrait.success || config.height <= config.width ||
            !portrait.encoderRefusal
        ) {
            return portrait
        }
        return transformPoster(
            context, composition, songFactory, out, config.bitrate, audioBitrate,
            iFrameIntervalSeconds, false, onProgress, config.mode,
        )
    }

    var withAudio = audio != null
    // The same ladder the direct encoder walks, minus constant
    // quality, which Transformer cannot be handed a quality for.
    // This path is the only one a user video behind the cards takes,
    // so a motion photo over a clip needs the mode and frame steps
    // here too: stepping the frame rate alone carried the rejected
    // constant-bitrate format into every attempt and all of them
    // died at the last rate with the same codec exception.
    val ladder = posterEncodeLadder(
        width, height, frameRate, videoBitrate, constantBitrate,
    ).filter { it.mode != PosterBitrateMode.CQ }
    for (config in ladder) {
        var outcome = attempt(withAudio, config)
        if (!outcome.success && withAudio && !outcome.encoderRefusal) {
            // The audio is what failed; the same rung silent is the
            // one retry that can change the answer.
            recordPosterExportError("video audio: ${outcome.error}; exporting silent")
            withAudio = false
            outcome = attempt(false, config)
        }
        if (outcome.success) {
            return PosterExportResult(
                out, "video/mp4",
                audioIncluded = withAudio || silentExpected,
                frameRateUsed = config.frameRate,
                widthUsed = config.width,
                heightUsed = config.height,
            )
        }
        recordPosterExportError(
            "video at ${config.frameRate} fps ${config.width}x${config.height} " +
                "${config.mode}: ${outcome.error}",
        )
        if (!outcome.encoderRefusal) return null
    }
    return null
}

/** One Transformer run: success, or the failure with its kind. */
private data class TransformOutcome(
    val success: Boolean,
    val error: String?,
    /** True when an encoder refused, so a lower rate may succeed. */
    val encoderRefusal: Boolean,
)

/**
 * The poster as a motion photo, in the Android Motion Photo format 1.0:
 * the video is rendered first by the same path the plain video export
 * uses, then wrapped behind a JPEG still of the poster's first frame.
 * The still carries Camera and Container XMP naming the presentation
 * timestamp of the frame it matches and the exact byte length of the
 * appended MP4, and the file keeps the MP filename pattern, so a
 * gallery that knows the format plays the motion on a long press while
 * every other viewer simply shows the still. Duration, frame rate,
 * quality and the song are the user's choices, exactly as for video;
 * the one cap is the file itself, budgeted by [posterVideoBitrate] so
 * a long, fast motion photo stays a few megabytes a gallery will
 * actually play instead of a 91 MB JPEG.
 *
 * [stillRenderer] draws the JPEG: over the user's own video that is the
 * scene with the video's first frame as its backdrop, while
 * [videoRenderer] draws the moving overlay. Without a user video both
 * are the same renderer.
 */
internal suspend fun exportPosterMotionPhoto(
    context: Context,
    stillRenderer: PosterRenderer,
    videoRenderer: PosterRenderer,
    ratio: PosterRatio,
    shortSide: Int,
    durationSeconds: Int,
    frameRate: Int,
    userVideo: Uri?,
    userVideoDurationMs: Long,
    song: Song?,
    silent: Boolean,
    audioStartMs: Long,
    onProgress: (Int) -> Unit,
): PosterExportResult? {
    clearPosterExportError()
    val (width, height) = ratio.size(shortSide)
    // The still first, on a background thread through a snapshot: one
    // frame, quick, and a still that cannot render fails before the
    // long video encode starts instead of after it.
    onProgress(2)
    val jpeg = withContext(Dispatchers.Default) {
        runCatching {
            val still = stillRenderer.snapshot().render(width, height, timeSeconds = 0f)
            ByteArrayOutputStream().use { sink ->
                // Quality 88, not the still image export's 95: the
                // still shares the file with a whole video, and at
                // 1080 by 1920 the last seven points roughly double
                // the JPEG for a difference a gallery preview never
                // shows.
                check(
                    still.compress(
                        Bitmap.CompressFormat.JPEG, MOTION_PHOTO_JPEG_QUALITY, sink,
                    ),
                ) {
                    "JPEG encode failed"
                }
                sink.toByteArray()
            }
        }.onFailure { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            recordPosterExportError("motion still: ${error.message}")
        }.getOrNull()
    } ?: return null
    onProgress(8)
    // The video through the plain video export whole: user clip behind
    // the cards, song or silence, hardware encoder and all, budgeted
    // from the still's exact size so the whole file lands inside
    // [MOTION_PHOTO_BUDGET_BYTES]. The wrapped file is then measured,
    // not assumed: a device encoder that still overshot its constant
    // bitrate share is re-encoded once at the leaner rate the
    // overshoot arithmetic names, and only a file that fits, or the
    // leanest attempt the encoder floor allows, leaves here.
    var bitrateOverride: Int? = null
    var attempt = 0
    while (true) {
        attempt++
        val video = exportPosterVideo(
            context = context,
            renderer = videoRenderer,
            ratio = ratio,
            shortSide = shortSide,
            durationSeconds = durationSeconds,
            frameRate = frameRate,
            userVideo = userVideo,
            userVideoDurationMs = userVideoDurationMs,
            song = song,
            silent = silent,
            audioStartMs = audioStartMs,
            motionPhoto = true,
            stillBytes = jpeg.size.toLong(),
            videoBitrateOverride = bitrateOverride,
            onProgress = { progress ->
                // A retry holds the bar near the top instead of
                // rewinding it; the first pass owns most of the bar.
                if (attempt == 1) {
                    onProgress(8 + (progress * 84) / 100)
                } else {
                    onProgress(92 + (progress * 7) / 100)
                }
            },
        ) ?: return null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                check(video.file.length() > 0L) { "empty video" }
                val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
                val file = File(folder, "poster.MP.jpg")
                // Streamed wrap: the MP4 is copied through a buffer,
                // never held whole in memory beside a second wrapped
                // copy. A long or high-rate motion photo used to need
                // both, which is where weak phones ran out of heap.
                file.outputStream().buffered().use { out ->
                    writeMotionPhoto(out, jpeg, video.file, presentationTimestampUs = 0L)
                }
                check(file.length() > video.file.length()) { "wrapped file is short" }
                // The plain MP4 was only the motion photo's moving
                // half; it does not linger beside the finished file.
                runCatching { video.file.delete() }
                PosterExportResult(
                    file = file,
                    mimeType = "image/jpeg",
                    audioIncluded = video.audioIncluded,
                    frameRateUsed = video.frameRateUsed,
                    widthUsed = video.widthUsed,
                    heightUsed = video.heightUsed,
                    motionPhoto = true,
                )
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                recordPosterExportError("motion wrap: ${error.message}")
            }.getOrNull()
        } ?: return null
        val actualBytes = result.file.length()
        if (actualBytes <= MOTION_PHOTO_BUDGET_BYTES || attempt >= 2) {
            if (actualBytes > MOTION_PHOTO_BUDGET_BYTES) {
                // The encoder floor was reached and the device still
                // overshot: say so in the log rather than pretending
                // the budget held, and hand over the leanest attempt.
                recordPosterExportError(
                    "motion photo $actualBytes bytes over the " +
                        "$MOTION_PHOTO_BUDGET_BYTES budget after retry",
                )
            }
            if (attempt > 1 && actualBytes <= MOTION_PHOTO_BUDGET_BYTES) {
                clearPosterExportError()
            }
            onProgress(100)
            return result
        }
        val currentBitrate = bitrateOverride ?: posterVideoBitrate(
            width, height, frameRate, durationSeconds, motionPhoto = true,
            silent = silent || song == null,
            stillBytes = jpeg.size.toLong(),
        )
        val leaner = motionPhotoRetryBitrate(
            currentBitrate = currentBitrate,
            actualFileBytes = actualBytes,
            stillBytes = jpeg.size.toLong(),
            durationSeconds = durationSeconds,
            silent = silent || song == null,
        )
        recordPosterExportError(
            "motion photo $actualBytes bytes over budget; " +
                "re-encoding at $leaner bps",
        )
        if (leaner >= currentBitrate) {
            onProgress(100)
            return result
        }
        bitrateOverride = leaner
    }
}

/**
 * [jpeg] and the MP4 in [mp4File] written to [out] as one motion
 * photo: the XMP APP1 segment after the start-of-image marker, the
 * still whole, then the MP4 streamed directly behind its end marker.
 * The declared video length is the file's exact length.
 */
internal fun writeMotionPhoto(
    out: OutputStream,
    jpeg: ByteArray,
    mp4File: File,
    presentationTimestampUs: Long,
) {
    val header = motionPhotoHeader(jpeg, mp4File.length(), presentationTimestampUs)
    out.write(header)
    mp4File.inputStream().buffered().use { it.copyTo(out) }
    out.flush()
}

/** The JPEG still with its XMP segment, ready for the MP4 to follow. */
internal fun motionPhotoHeader(
    jpeg: ByteArray,
    videoLength: Long,
    presentationTimestampUs: Long,
): ByteArray {
    require(jpeg.size > 4) { "jpeg too small" }
    require(videoLength > 0L) { "mp4 empty" }
    require(
        jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte(),
    ) { "not a jpeg" }
    var eoi = -1
    for (i in jpeg.size - 2 downTo 2) {
        if (jpeg[i] == 0xFF.toByte() && jpeg[i + 1] == 0xD9.toByte()) {
            eoi = i
            break
        }
    }
    require(eoi > 0) { "jpeg has no end marker" }
    val stillLength = eoi + 2
    val xmp = motionPhotoXmp(videoLength, presentationTimestampUs)
        .toByteArray(Charsets.UTF_8)
    val identifier = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.US_ASCII)
    val segmentLength = 2 + identifier.size + xmp.size
    require(segmentLength <= 0xFFFF) { "xmp too large for one APP1 segment" }
    val out = ByteArrayOutputStream(stillLength + segmentLength + 2)
    out.write(jpeg, 0, 2)
    out.write(0xFF)
    out.write(0xE1)
    out.write((segmentLength shr 8) and 0xFF)
    out.write(segmentLength and 0xFF)
    out.write(identifier)
    out.write(xmp)
    out.write(jpeg, 2, stillLength - 2)
    return out.toByteArray()
}

/**
 * The Motion Photo XMP packet for a video of [videoLength] bytes whose
 * still matches the frame at [presentationTimestampUs]. Camera metadata
 * marks the file as a motion photo at format version 1; the container
 * directory lists the primary JPEG first with length zero (its length
 * is read from the JPEG itself) and the MP4 second with its exact byte
 * length, tightly packed behind the still with no padding. Namespace
 * URIs are the specification's; the GCamera prefix is the form Google
 * Camera writes and gallery readers look for.
 */
internal fun motionPhotoXmp(videoLength: Long, presentationTimestampUs: Long): String =
    """<?xpacket begin="﻿" id="W5M0MpCehiHzreSzNTczkc9d"?>
<x:xmpmeta xmlns:x="adobe:ns:meta/" x:xmptk="LilyBloom Music">
 <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
  <rdf:Description rdf:about=""
    xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
    xmlns:Container="http://ns.google.com/photos/1.0/container/"
    xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
    GCamera:MotionPhoto="1"
    GCamera:MotionPhotoVersion="1"
    GCamera:MotionPhotoPresentationTimestampUs="$presentationTimestampUs">
   <Container:Directory>
    <rdf:Seq>
     <rdf:li rdf:parseType="Resource">
      <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="0" Item:Padding="0"/>
     </rdf:li>
     <rdf:li rdf:parseType="Resource">
      <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="$videoLength" Item:Padding="0"/>
     </rdf:li>
    </rdf:Seq>
   </Container:Directory>
  </rdf:Description>
 </rdf:RDF>
</x:xmpmeta>
<?xpacket end="w"?>"""

/**
 * [jpeg] and [mp4] as one motion photo file: the XMP packet inserted as
 * an APP1 segment immediately after the JPEG start-of-image marker,
 * then the MP4 appended directly behind the JPEG end-of-image marker
 * with nothing between them, exactly as the container directory
 * describes. Anything trailing the JPEG's end marker is dropped, so
 * the declared video length and the file size always agree.
 */
internal fun wrapMotionPhoto(
    jpeg: ByteArray,
    mp4: ByteArray,
    presentationTimestampUs: Long,
): ByteArray {
    require(mp4.isNotEmpty()) { "mp4 empty" }
    val header = motionPhotoHeader(jpeg, mp4.size.toLong(), presentationTimestampUs)
    val out = ByteArrayOutputStream(header.size + mp4.size)
    out.write(header)
    out.write(mp4)
    return out.toByteArray()
}

/** The cards and person over every frame, on the video's own clock. */
@androidx.annotation.OptIn(UnstableApi::class)
private class PosterOverlay(
    private val renderer: PosterRenderer,
    width: Int,
    height: Int,
    frameRate: Int,
) : BitmapOverlay() {
    private val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private var drawnAtUs = Long.MIN_VALUE

    // Redrawn once per encoded frame at the chosen rate, so a 90 or 120 fps
    // export really moves at that rate; the overlay uploads on generation
    // change, so an unchanged bitmap costs nothing.
    private val redrawIntervalUs = (900_000L / frameRate.coerceAtLeast(1)).coerceAtLeast(1L)

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        if (presentationTimeUs - drawnAtUs >= redrawIntervalUs || drawnAtUs == Long.MIN_VALUE) {
            renderer.renderInto(bitmap, presentationTimeUs / 1_000_000f, PosterRenderer.Mode.OVERLAY)
            drawnAtUs = presentationTimeUs
        }
        return bitmap
    }
}

/** Marks the song's own items for [PosterRoutingSourceFactory]. */
private object PosterSongAudio

internal class PosterAudio(val factory: DataSource.Factory?, val uri: Uri)

/**
 * Where the first song's audio is read from: a device file directly, a
 * YouTube track through the same Opus share source the lyrics video cuts
 * from. Addon and JioSaavn rows carry no plain YouTube id and get no audio
 * here rather than a wrong recording; the export then says it is silent.
 */
internal fun posterAudioFor(song: Song): PosterAudio? {
    song.localUri?.let { return PosterAudio(null, Uri.parse(it)) }
    val id = song.videoId
    if (id.isBlank() || id.contains("://") || id.contains(':')) return null
    val (factory, uri) = AudioCache.opusShareSource(id) ?: return null
    return PosterAudio(factory, uri)
}

/** The song's items through its own chain, everything else through a plain one. */
@androidx.annotation.OptIn(UnstableApi::class)
private class PosterRoutingSourceFactory(
    private val plain: MediaSource.Factory,
    private val song: MediaSource.Factory,
) : MediaSource.Factory {
    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider): MediaSource.Factory = apply {
        plain.setDrmSessionManagerProvider(provider)
        song.setDrmSessionManagerProvider(provider)
    }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy): MediaSource.Factory = apply {
        plain.setLoadErrorHandlingPolicy(policy)
        song.setLoadErrorHandlingPolicy(policy)
    }

    override fun getSupportedTypes(): IntArray = plain.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        if (mediaItem.localConfiguration?.tag === PosterSongAudio) song.createMediaSource(mediaItem)
        else plain.createMediaSource(mediaItem)
}

/**
 * The song's chosen stretch as an AAC file, cut through the same
 * source chain the video export reads, for the direct encoder to
 * remux beside its video. True only when a non-empty file stands.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun transformPosterAudio(
    context: Context,
    audio: PosterAudio,
    audioStartMs: Long,
    durationMs: Long,
    out: File,
    onProgress: (Int) -> Unit,
    audioBitrate: Int = POSTER_VIDEO_AUDIO_BITRATE,
): Boolean {
    val item = EditedMediaItem.Builder(
        MediaItem.Builder()
            .setUri(audio.uri)
            .setTag(PosterSongAudio)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(audioStartMs)
                    .setEndPositionMs(audioStartMs + durationMs)
                    .build(),
            )
            .build(),
    )
        .setRemoveVideo(true)
        .build()
    val composition = Composition.Builder(
        listOf(EditedMediaItemSequence.Builder(item).build()),
    ).build()
    val songFactory: MediaSource.Factory = audio.factory
        ?.let { DefaultMediaSourceFactory(it) }
        ?: DefaultMediaSourceFactory(context)
    val outcome = transformPoster(
        context, composition, songFactory, out, 0, audioBitrate, 1f, true,
        onProgress,
    )
    if (!outcome.success) {
        recordPosterExportError("audio cut: ${outcome.error}")
        return false
    }
    return out.length() > 0L
}

@androidx.annotation.OptIn(UnstableApi::class)
private suspend fun transformPoster(
    context: Context,
    composition: Composition,
    songFactory: MediaSource.Factory,
    out: File,
    videoBitrate: Int,
    audioBitrate: Int,
    iFrameIntervalSeconds: Float,
    portraitEncoding: Boolean,
    onProgress: (Int) -> Unit,
    mode: PosterBitrateMode = PosterBitrateMode.VBR,
): TransformOutcome = withContext(Dispatchers.Main) {
    suspendCancellableCoroutine { continuation ->
        val progressHolder = ProgressHolder()
        val handler = Handler(Looper.getMainLooper())
        var lastProgress = -1
        var transformerRef: Transformer? = null
        val progressRunnable = object : Runnable {
            override fun run() {
                if (!continuation.isActive) return
                val transformer = transformerRef
                if (transformer != null) {
                    val state = transformer.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        val progress = progressHolder.progress
                        if (progress != lastProgress) {
                            lastProgress = progress
                            onProgress(progress)
                        }
                    }
                }
                handler.postDelayed(this, 120)
            }
        }
        val transformer = Transformer.Builder(context)
            .setPortraitEncodingEnabled(portraitEncoding)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setAssetLoaderFactory(
                DefaultAssetLoaderFactory(
                    context,
                    DefaultDecoderFactory.Builder(context).build(),
                    Clock.DEFAULT,
                    PosterRoutingSourceFactory(DefaultMediaSourceFactory(context), songFactory),
                    DataSourceBitmapLoader(context),
                ),
            )
            .setEncoderFactory(
                DefaultEncoderFactory.Builder(context)
                    // Encoder fallback on, so a refused format steps to
                    // one the device accepts instead of failing whole.
                    .setEnableFallback(true)
                    // The bitrate [posterVideoBitrate] chose for this
                    // frame, rate and duration; the encoder still has
                    // the last word. The audio rate is named too, so
                    // a motion photo's song cannot quietly take a
                    // camera sized share of a budgeted file.
                    .setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder()
                            .setBitrate(videoBitrate.coerceAtLeast(200_000))
                            .setBitrateMode(
                                when (mode) {
                                    PosterBitrateMode.CBR ->
                                        android.media.MediaCodecInfo
                                            .EncoderCapabilities.BITRATE_MODE_CBR
                                    PosterBitrateMode.CQ ->
                                        android.media.MediaCodecInfo
                                            .EncoderCapabilities.BITRATE_MODE_CQ
                                    PosterBitrateMode.VBR ->
                                        android.media.MediaCodecInfo
                                            .EncoderCapabilities.BITRATE_MODE_VBR
                                },
                            )
                            .setiFrameIntervalSeconds(iFrameIntervalSeconds)
                            .build(),
                    )
                    .setRequestedAudioEncoderSettings(
                        AudioEncoderSettings.Builder()
                            .setBitrate(audioBitrate)
                            .build(),
                    )
                    .build(),
            )
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    handler.removeCallbacks(progressRunnable)
                    onProgress(100)
                    if (continuation.isActive) {
                        continuation.resume(TransformOutcome(true, null, false))
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    handler.removeCallbacks(progressRunnable)
                    if (continuation.isActive) {
                        // The error code and cause are the difference
                        // between an encoder refusal a lower rate can
                        // fix and a source failure it cannot; both are
                        // kept instead of discarded into a bare false.
                        val detail = buildString {
                            append("code ")
                            append(exportException.errorCode)
                            exportException.message?.let { append(": ").append(it) }
                            exportException.cause?.message?.let {
                                append(" (").append(it).append(')')
                            }
                        }
                        val encoderRefusal =
                            exportException.errorCode == ExportException.ERROR_CODE_ENCODER_INIT_FAILED ||
                                exportException.errorCode == ExportException.ERROR_CODE_ENCODING_FAILED ||
                                exportException.errorCode == ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED
                        continuation.resume(
                            TransformOutcome(false, detail, encoderRefusal),
                        )
                    }
                }
            })
            .build()
        transformerRef = transformer
        out.delete()
        transformer.start(composition, out.path)
        handler.post(progressRunnable)
        continuation.invokeOnCancellation {
            handler.removeCallbacks(progressRunnable)
            Handler(Looper.getMainLooper()).post { transformer.cancel() }
        }
    }
}

// ---- Handing the file out ---------------------------------------------------

/** Copies an exported poster into Pictures or Movies, where galleries look. */
internal suspend fun savePosterToGallery(
    context: Context,
    result: PosterExportResult,
    label: String,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val isVideo = result.mimeType.startsWith("video/")
        val extension = when (result.mimeType) {
            "image/gif" -> "gif"
            "video/mp4" -> "mp4"
            "image/jpeg" -> "jpg"
            else -> "png"
        }
        // A motion photo keeps the MP filename pattern the format
        // specification asks writers for; readers may ignore the
        // appended video when the name does not carry it. The label is
        // a song title, so anything a filename cannot carry is folded
        // away, and a timestamp keeps a second save of the same poster
        // from colliding with the first in the same folder, which some
        // gallery providers refuse outright.
        val cleanLabel = label.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(48)
            .ifEmpty { "poster" }
        val stamp = System.currentTimeMillis()
        val stem = "lilybloom-poster-$cleanLabel-$stamp"
        val name = if (result.motionPhoto) "${stem}MP.$extension" else "$stem.$extension"
        val collection = if (isVideo) {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val resolver = context.contentResolver
        // Dated now, explicitly, and the MP4 header boxes restamped
        // to match: the muxer stamps its file with a fixed old
        // date and the gallery believes the file over the row,
        // filing a fresh poster export under that old month. The
        // lyric video export learned this first; a poster video
        // and a motion photo's appended MP4 carry the same boxes.
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, result.mimeType)
            put(MediaStore.Images.Media.DATE_TAKEN, stamp)
            put(MediaStore.Images.Media.DATE_ADDED, stamp / 1000)
            put(MediaStore.Images.Media.DATE_MODIFIED, stamp / 1000)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val folder = if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                put(MediaStore.Images.Media.RELATIVE_PATH, "$folder/LilyBloom Music")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(collection, values) ?: error("no row")
        try {
            val written = resolver.openOutputStream(uri)?.use { sink ->
                if (isVideo || result.motionPhoto) {
                    val bytes = mp4Restamped(result.file.readBytes(), stamp)
                    sink.write(bytes)
                    bytes.size.toLong()
                } else {
                    result.file.inputStream().use { it.copyTo(sink) }
                }
            } ?: error("no stream")
            check(written == result.file.length()) { "short write" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolver.update(
                    uri,
                    ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                        // Restated at publish: the copy above can
                        // restamp the row from the file it read.
                        put(MediaStore.Images.Media.DATE_TAKEN, stamp)
                        put(MediaStore.Images.Media.DATE_ADDED, stamp / 1000)
                        put(MediaStore.Images.Media.DATE_MODIFIED, stamp / 1000)
                    },
                    null,
                    null,
                )
            }
        } catch (e: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        true
    }.onFailure { error ->
        recordPosterExportError("save to gallery: ${error.message ?: error.javaClass.simpleName}")
    }.getOrDefault(false)
}

private fun posterShareUri(context: Context, result: PosterExportResult): Uri? = runCatching {
    check(result.file.exists() && result.file.length() > 0L) { "export file is missing" }
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", result.file)
}.onFailure { error ->
    recordPosterExportError("share: ${error.message ?: error.javaClass.simpleName}")
}.getOrNull()

/** The system share sheet, for any app that takes the poster's type. */
internal fun sharePoster(context: Context, result: PosterExportResult, chooserTitle: String): Boolean {
    val uri = posterShareUri(context, result) ?: return false
    val send = Intent(Intent.ACTION_SEND)
        .setType(result.mimeType)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return runCatching {
        context.startActivity(Intent.createChooser(send, chooserTitle))
        true
    }.getOrDefault(false)
}

/**
 * Straight into Instagram's story composer when Instagram is installed;
 * the plain share sheet when it is not, so the button never dead-ends.
 */
internal fun sharePosterToInstagramStory(
    context: Context,
    result: PosterExportResult,
    chooserTitle: String,
): Boolean {
    val uri = posterShareUri(context, result) ?: return false
    val story = Intent("com.instagram.share.ADD_TO_STORY")
        .setType(result.mimeType)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val resolved = runCatching {
        context.packageManager.resolveActivity(story, 0)
    }.getOrNull()
    if (resolved == null) return sharePoster(context, result, chooserTitle)
    return runCatching {
        context.startActivity(story)
        true
    }.getOrDefault(false) || sharePoster(context, result, chooserTitle)
}

// ---- Animated GIF -----------------------------------------------------------

/**
 * A small GIF89a writer around one global colour table: the palette
 * is cut once from sample frames across the whole stretch and every
 * frame shares it, with the slot after the palette reserved for
 * transparency. Written here rather than pulled in as a dependency,
 * since the poster is the only place the app encodes a GIF.
 *
 * The palette used to be cut fresh from each frame with
 * Floyd-Steinberg dithering onto it. That read well frame by frame
 * and cost dearly as a file: a new palette every frame makes the
 * same held background quantize to different indices every frame,
 * the error diffusion fills gradients with high-frequency grain,
 * and LZW, which compresses repetition, was handed noise to carry
 * at full frame size every time, eighteen megabytes for ten
 * seconds. One palette for the stretch, ordered dithering whose
 * pattern stands still, and diff frames that only repaint what
 * moved are what bring the same poster inside its budget without
 * giving the colours back to a fixed cube.
 */
internal class GifWriter(
    private val out: OutputStream,
    private val width: Int,
    private val height: Int,
    private val palette: IntArray,
) {
    /** Index of the transparent slot, directly after the palette. */
    val transparentIndex: Int = palette.size

    /** LZW minimum code size: the colour table's bits, palette plus transparency. */
    val minCodeSize: Int = gifTableBits(palette.size)

    private val tableSize: Int = 1 shl minCodeSize

    /** Bytes written so far; the export's budget guard reads this. */
    var bytesWritten: Long = 0L
        private set

    /** One transparent pixel, encoded once; every held frame reuses it. */
    private val heldEncoded: ByteArray = GifLzw().compress(
        byteArrayOf(transparentIndex.toByte()), length = 1, minCodeSize = minCodeSize,
    )

    init {
        require(palette.size in 1..255) { "palette must leave a transparent slot" }
    }

    fun writeHeader() {
        writeBytes("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(width)
        writeShort(height)
        // Global colour table present, eight-bit colour resolution,
        // table size in the low bits. No local tables follow: every
        // frame draws from this one palette.
        writeByte(0xF0 or (minCodeSize - 1))
        writeByte(0) // background colour index
        writeByte(0) // pixel aspect ratio
        for (i in 0 until tableSize) {
            val colour = if (i < palette.size) palette[i] else 0
            writeByte((colour shr 16) and 0xFF)
            writeByte((colour shr 8) and 0xFF)
            writeByte(colour and 0xFF)
        }
        // NETSCAPE2.0 loop extension, forever.
        writeByte(0x21)
        writeByte(0xFF)
        writeByte(11)
        writeBytes("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        writeByte(3)
        writeByte(1)
        writeShort(0)
        writeByte(0)
    }

    /** One diff frame: its changed rectangle, transparency elsewhere in it. */
    fun writeFrame(frame: GifDiffFrame, delayCentiseconds: Int) {
        writeGraphicsControl(delayCentiseconds)
        writeDescriptor(frame.left, frame.top, frame.width, frame.height)
        writeSubBlocks(frame.encoded)
    }

    /**
     * Holds the displayed frame for [delayCentiseconds] with a single
     * transparent pixel, split into chunks no decoder has to guess
     * at. Unchanged frames, guard-skipped frames and the tail of a
     * spent budget all go down this way, so the stretch keeps its
     * full duration whatever the budget forced.
     */
    fun writeHeld(delayCentiseconds: Long) {
        var remaining = delayCentiseconds
        while (remaining > 0L) {
            val chunk = minOf(remaining, 1000L).toInt()
            writeGraphicsControl(chunk)
            writeDescriptor(0, 0, 1, 1)
            writeSubBlocks(heldEncoded)
            remaining -= chunk
        }
    }

    fun writeTrailer() {
        writeByte(0x3B)
        out.flush()
    }

    private fun writeGraphicsControl(delayCentiseconds: Int) {
        writeByte(0x21)
        writeByte(0xF9)
        writeByte(4)
        // Disposal one, leave the frame in place, with transparency:
        // the next diff paints over what this one left, and the
        // transparent pixels inside a diff rectangle let the held
        // background show through untouched.
        writeByte(0x05)
        writeShort(delayCentiseconds)
        writeByte(transparentIndex)
        writeByte(0)
    }

    private fun writeDescriptor(left: Int, top: Int, width: Int, height: Int) {
        writeByte(0x2C)
        writeShort(left)
        writeShort(top)
        writeShort(width)
        writeShort(height)
        writeByte(0) // no local colour table, not interlaced
        writeByte(minCodeSize)
    }

    private fun writeSubBlocks(data: ByteArray) {
        var offset = 0
        while (offset < data.size) {
            val block = minOf(255, data.size - offset)
            writeByte(block)
            writeBytes(data, offset, block)
            offset += block
        }
        writeByte(0)
    }

    private fun writeByte(value: Int) {
        out.write(value and 0xFF)
        bytesWritten++
    }

    private fun writeBytes(data: ByteArray, offset: Int = 0, length: Int = data.size) {
        out.write(data, offset, length)
        bytesWritten += length
    }

    private fun writeShort(value: Int) {
        writeByte(value and 0xFF)
        writeByte((value shr 8) and 0xFF)
    }
}

/** One encoded diff frame: where its rectangle sits, its LZW bytes, its changed count. */
internal class GifDiffFrame(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
    val encoded: ByteArray,
    val changedCount: Int,
)

/**
 * Encodes [current] as a diff against the [displayed] indices: a
 * pixel is repainted only when its new index differs from the shown
 * one and the shown colour is farther than [tolerance] from the
 * source pixel, so a slow gradient holds its pixels until the drift
 * is worth a repaint and then catches up in one step, with the
 * displayed error bounded by the tolerance throughout. The written
 * rectangle is the bounding box of the repainted pixels, unchanged
 * pixels inside it encoded as [transparentIndex]; under disposal
 * one they leave the held image exactly as it was. Returns null
 * when nothing needs repainting. The displayed indices are not
 * touched here: the caller applies the change with
 * [gifApplyDiffFrame] only once the frame is actually written, so a
 * frame the budget guard holds back leaves the diff state honest.
 * [scratch] and [changedPositions] are caller-held buffers of frame
 * size, reused across frames.
 */
internal fun gifEncodeDiffFrame(
    current: ByteArray,
    displayed: ByteArray,
    hasDisplayed: Boolean,
    source: IntArray,
    palette: IntArray,
    frameWidth: Int,
    frameHeight: Int,
    transparentIndex: Int,
    tolerance: Int,
    lzw: GifLzw,
    minCodeSize: Int,
    scratch: ByteArray,
    changedPositions: IntArray,
): GifDiffFrame? {
    var left = frameWidth
    var top = frameHeight
    var right = -1
    var bottom = -1
    var changedCount = 0
    for (y in 0 until frameHeight) {
        val row = y * frameWidth
        for (x in 0 until frameWidth) {
            val position = row + x
            val index = current[position].toInt() and 0xFF
            val unchanged = hasDisplayed && run {
                val shown = displayed[position].toInt() and 0xFF
                if (index == shown) {
                    true
                } else {
                    val shownColour = palette[shown]
                    val pixel = source[position]
                    maxOf(
                        abs(((pixel shr 16) and 0xFF) - ((shownColour shr 16) and 0xFF)),
                        abs(((pixel shr 8) and 0xFF) - ((shownColour shr 8) and 0xFF)),
                        abs((pixel and 0xFF) - (shownColour and 0xFF)),
                    ) <= tolerance
                }
            }
            if (!unchanged) {
                changedPositions[changedCount++] = position
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
    }
    if (changedCount == 0) return null
    val rectWidth = right - left + 1
    val rectHeight = bottom - top + 1
    scratch.fill(transparentIndex.toByte(), 0, rectWidth * rectHeight)
    for (i in 0 until changedCount) {
        val position = changedPositions[i]
        val x = position % frameWidth
        val y = position / frameWidth
        scratch[(y - top) * rectWidth + (x - left)] = current[position]
    }
    val encoded = lzw.compress(scratch, rectWidth * rectHeight, minCodeSize)
    return GifDiffFrame(left, top, rectWidth, rectHeight, encoded, changedCount)
}

/** Marks a written diff frame's changed pixels as displayed. */
internal fun gifApplyDiffFrame(
    current: ByteArray,
    displayed: ByteArray,
    changedPositions: IntArray,
    changedCount: Int,
) {
    for (i in 0 until changedCount) {
        val position = changedPositions[i]
        displayed[position] = current[position]
    }
}

/**
 * The global palette and the ordered dithering for one GIF frame
 * width, with every buffer held across frames. The palette is a
 * median cut over a 15-bit histogram of the sample frames: boxes of
 * colour space split at their population median along their widest
 * channel until the colour budget stands, and each box contributes
 * its population-weighted centroid, so the colours the poster
 * actually shows across the whole stretch are the colours it gets,
 * in one table every frame shares.
 */
internal class GifQuantizer(private val width: Int) {
    private val counts = IntArray(1 shl 15)
    private val sums = IntArray((1 shl 15) * 3)
    private val cache = IntArray(1 shl 15)
    private var cachePalette: IntArray? = null

    /** One median-cut box: histogram bins, their population, channel ranges. */
    private class Box(val bins: IntArray, val population: Int) {
        var rMin = 31
        var rMax = 0
        var gMin = 31
        var gMax = 0
        var bMin = 31
        var bMax = 0

        init {
            for (bin in bins) {
                val r = (bin shr 10) and 31
                val g = (bin shr 5) and 31
                val b = bin and 31
                if (r < rMin) rMin = r
                if (r > rMax) rMax = r
                if (g < gMin) gMin = g
                if (g > gMax) gMax = g
                if (b < bMin) bMin = b
                if (b > bMax) bMax = b
            }
        }

        val widestRange: Int
            get() = maxOf(rMax - rMin, gMax - gMin, bMax - bMin)

        /** Split worth: population weighted by spread, so busy wide boxes go first. */
        val score: Long
            get() = population.toLong() * widestRange
    }

    /**
     * The adaptive palette for [pixels] as packed RGB ints, at most
     * [maxColors] entries. A frame with fewer distinct colours than
     * that keeps every one of them exactly.
     */
    fun palette(pixels: IntArray, maxColors: Int = 256): IntArray =
        palette(listOf(pixels), maxColors, stride = 1)

    /**
     * The adaptive palette cut from every sample in [samples]
     * together, taking every [stride]th pixel of each: the global
     * palette for a whole stretch, spent where the stretch's
     * colours are rather than where its first frame's were.
     */
    fun palette(samples: List<IntArray>, maxColors: Int, stride: Int): IntArray {
        val distinct = IntArray(1 shl 15)
        var distinctCount = 0
        var population = 0
        for (pixels in samples) {
            var i = 0
            while (i < pixels.size) {
                val pixel = pixels[i]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val bin = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
                if (counts[bin] == 0) distinct[distinctCount++] = bin
                counts[bin]++
                val base = bin * 3
                sums[base] += r
                sums[base + 1] += g
                sums[base + 2] += b
                population++
                i += stride
            }
        }
        val bins = distinct.copyOf(distinctCount)
        val boxes = mutableListOf(Box(bins, population))
        while (boxes.size < maxColors) {
            var bestIndex = -1
            var bestScore = 0L
            for (i in boxes.indices) {
                val box = boxes[i]
                if (box.bins.size > 1 && box.score > bestScore) {
                    bestScore = box.score
                    bestIndex = i
                }
            }
            if (bestIndex < 0) break
            val (first, second) = split(boxes.removeAt(bestIndex))
            boxes += first
            boxes += second
        }
        val palette = IntArray(boxes.size)
        for (i in boxes.indices) {
            var boxPopulation = 0
            var r = 0L
            var g = 0L
            var b = 0L
            for (bin in boxes[i].bins) {
                boxPopulation += counts[bin]
                val base = bin * 3
                r += sums[base]
                g += sums[base + 1]
                b += sums[base + 2]
            }
            val count = maxOf(boxPopulation, 1)
            palette[i] = (((r / count).toInt()) shl 16) or
                (((g / count).toInt()) shl 8) or (b / count).toInt()
        }
        // The histogram is scratch for the next palette: only the
        // bins these samples touched need clearing.
        for (bin in bins) {
            counts[bin] = 0
            val base = bin * 3
            sums[base] = 0
            sums[base + 1] = 0
            sums[base + 2] = 0
        }
        return palette
    }

    /** [box] cut in two at its population median along its widest channel. */
    private fun split(box: Box): Pair<Box, Box> {
        val channel = when (box.widestRange) {
            box.rMax - box.rMin -> 10
            box.gMax - box.gMin -> 5
            else -> 0
        }
        // Counting sort by the channel's 5-bit value: linear in the
        // box, no comparator, no boxing, however many bins it holds.
        val buckets = IntArray(32)
        for (bin in box.bins) buckets[(bin shr channel) and 31]++
        var offset = 0
        for (i in buckets.indices) {
            val size = buckets[i]
            buckets[i] = offset
            offset += size
        }
        val sorted = IntArray(box.bins.size)
        for (bin in box.bins) {
            sorted[buckets[(bin shr channel) and 31]++] = bin
        }
        var cumulative = 0
        var cut = sorted.size - 1
        for (i in sorted.indices) {
            cumulative += counts[sorted[i]]
            if (cumulative >= box.population / 2) {
                cut = (i + 1).coerceIn(1, sorted.size - 1)
                break
            }
        }
        val firstBins = sorted.copyOfRange(0, cut)
        val secondBins = sorted.copyOfRange(cut, sorted.size)
        return Box(firstBins, firstBins.sumOf { counts[it] }) to
            Box(secondBins, secondBins.sumOf { counts[it] })
    }

    /**
     * [pixels] of [height] rows mapped onto [palette] into [indices]
     * with ordered Bayer dithering of the given peak-to-peak
     * [amplitude]. The pattern is fixed to the frame, so a held
     * background quantizes to the same indices every frame and the
     * diff leaves it alone, where error diffusion re-rolled its
     * grain whenever the source breathed. A pixel already within a
     * whisker of a palette colour takes it undithered, so flat
     * areas stay flat and cheap; only tones the palette steps
     * through get the pattern, at an amplitude small enough that
     * LZW can learn the pattern instead of carrying noise. The
     * nearest-colour cache survives across frames of the same
     * palette, which is most of the mapping cost gone after the
     * first frame.
     */
    fun quantizeOrdered(
        pixels: IntArray,
        height: Int,
        palette: IntArray,
        amplitude: Int,
        indices: ByteArray,
    ) {
        if (cachePalette !== palette) {
            cache.fill(-1)
            cachePalette = palette
        }
        for (y in 0 until height) {
            val row = y * width
            val bayerRow = (y and 3) shl 2
            for (x in 0 until width) {
                val pixel = pixels[row + x]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                var index = lookup(palette, r, g, b)
                if (amplitude > 0) {
                    val chosen = palette[index]
                    val dr = r - ((chosen shr 16) and 0xFF)
                    val dg = g - ((chosen shr 8) and 0xFF)
                    val db = b - (chosen and 0xFF)
                    if (dr * dr * 3 + dg * dg * 4 + db * db * 2 > 48) {
                        val offset = ((BAYER_4X4[bayerRow + (x and 3)] + 0.5f) /
                            16f - 0.5f) * amplitude
                        index = lookup(
                            palette,
                            (r + offset).roundToInt().coerceIn(0, 255),
                            (g + offset).roundToInt().coerceIn(0, 255),
                            (b + offset).roundToInt().coerceIn(0, 255),
                        )
                    }
                }
                indices[row + x] = index.toByte()
            }
        }
    }

    private fun lookup(palette: IntArray, r: Int, g: Int, b: Int): Int {
        val key = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
        var index = cache[key]
        if (index < 0) {
            index = nearest(palette, r, g, b)
            cache[key] = index
        }
        return index
    }

    /** The palette entry nearest [r], [g], [b], green weighted as the eye weights it. */
    private fun nearest(palette: IntArray, r: Int, g: Int, b: Int): Int {
        var best = 0
        var bestDistance = Int.MAX_VALUE
        for (i in palette.indices) {
            val colour = palette[i]
            val dr = r - ((colour shr 16) and 0xFF)
            val dg = g - ((colour shr 8) and 0xFF)
            val db = b - (colour and 0xFF)
            val distance = dr * dr * 3 + dg * dg * 4 + db * db * 2
            if (distance < bestDistance) {
                bestDistance = distance
                best = i
                if (distance == 0) break
            }
        }
        return best
    }

    private companion object {
        /** The classic 4 by 4 Bayer threshold matrix, values nought to fifteen. */
        val BAYER_4X4 = intArrayOf(
            0, 8, 2, 10,
            12, 4, 14, 6,
            3, 11, 1, 9,
            15, 7, 13, 5,
        )
    }
}

/** The adaptive palette for [pixels]; see [GifQuantizer.palette]. */
internal fun gifAdaptivePalette(pixels: IntArray, maxColors: Int = 256): IntArray =
    GifQuantizer(1).palette(pixels, maxColors)

/** [pixels] mapped onto [palette] with ordered dithering; see [GifQuantizer.quantizeOrdered]. */
internal fun gifDitherFrame(
    pixels: IntArray,
    width: Int,
    height: Int,
    palette: IntArray,
    amplitude: Int = 12,
): ByteArray {
    val indices = ByteArray(width * height)
    GifQuantizer(width).quantizeOrdered(pixels, height, palette, amplitude, indices)
    return indices
}

/**
 * GIF LZW over palette indices. The dictionary is a flat array indexed
 * by (prefix, next) with a generation stamp per entry, so clearing it
 * between frames is one increment instead of a hash map rebuilt from
 * empty. The minimum code size follows the colour table, so a lean
 * plan's smaller palette also starts from shorter codes.
 */
internal class GifLzw {
    private val table = IntArray(4096 * 256)
    private val stamps = IntArray(4096 * 256)
    private var generation = 0

    fun compress(
        indices: ByteArray,
        length: Int = indices.size,
        minCodeSize: Int = 8,
    ): ByteArray {
        val clearCode = 1 shl minCodeSize
        val endCode = clearCode + 1
        val output = ByteArrayOutputStream(length / 2 + 64)
        var bitBuffer = 0
        var bitCount = 0
        var codeSize = minCodeSize + 1
        var nextCode = endCode + 1
        generation++
        if (generation == Int.MAX_VALUE) {
            stamps.fill(0)
            generation = 1
        }
        fun emit(code: Int) {
            bitBuffer = bitBuffer or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                output.write(bitBuffer and 0xFF)
                bitBuffer = bitBuffer ushr 8
                bitCount -= 8
            }
        }
        emit(clearCode)
        if (length == 0) {
            emit(endCode)
        } else {
            var prefix = indices[0].toInt() and 0xFF
            for (i in 1 until length) {
                val next = indices[i].toInt() and 0xFF
                val key = (prefix shl 8) or next
                if (stamps[key] == generation) {
                    prefix = table[key]
                } else {
                    emit(prefix)
                    if (nextCode < 4096) {
                        stamps[key] = generation
                        table[key] = nextCode++
                        if (nextCode > (1 shl codeSize) && codeSize < 12) codeSize++
                    } else {
                        emit(clearCode)
                        generation++
                        codeSize = minCodeSize + 1
                        nextCode = endCode + 1
                    }
                    prefix = next
                }
            }
            emit(prefix)
            emit(endCode)
        }
        if (bitCount > 0) output.write(bitBuffer and 0xFF)
        return output.toByteArray()
    }
}
