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

internal fun posterGifBudgetBytes(durationSeconds: Int): Long {
    val seconds = durationSeconds.coerceAtLeast(1).toDouble()
    return (8_000_000.0 * sqrt(seconds / 10.0)).roundToLong()
        .coerceIn(2_500_000L, 12_000_000L)
}

/** One rung of the GIF plan ladder: the frame's short side, its frame rate. */
internal data class PosterGifPlan(
    val shortSide: Int,
    val fps: Int,
    val colors: Int,
    val ditherAmplitude: Int,
    val diffTolerance: Int,
)

/** The ladder, richest first. */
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

/** Typical diff-frame cost in bytes a pixel at the reference settings (255 colours. */
internal const val GIF_TYPICAL_DIFF_BPP = 0.16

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

/** Modelled finished size of a GIF at [plan] over [durationSeconds]. */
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

/** The richest plan whose modelled size fits inside [GIF_BUDGET_FILL] of the hard budget. */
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

/** Estimated finished GIF size for the number the editor shows beforehand: the modelled size of the
 * plan a typical poster would get, never above the hard budget the export enforces. */
internal fun posterGifEstimateBytes(durationSeconds: Int, ratio: PosterRatio): Long {
    val plan = posterGifChoosePlan(durationSeconds, ratio)
    val (width, height) = ratio.size(plan.shortSide)
    return minOf(
        posterGifBudgetBytes(durationSeconds),
        posterGifModelBytes(plan, width, height, durationSeconds),
    )
}

/** Delay of frame [frame] at [fps] in centiseconds, by cumulative rounding. */
internal fun gifFrameDelayCs(frame: Long, fps: Int): Int =
    (((frame + 1) * 100.0 / fps).roundToLong() -
        (frame * 100.0 / fps).roundToLong()).toInt().coerceAtLeast(2)

/** The writer guard's lean level for the frames still to come. */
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

/** Whether one encoded frame may be written and still leave the reserve that guarantees. */
internal fun posterGifFrameFits(
    bytesWritten: Long,
    frameBytes: Int,
    reserveBytes: Long,
    budget: Long,
): Boolean = bytesWritten + frameBytes + reserveBytes <= budget
