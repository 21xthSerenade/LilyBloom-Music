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

/** A small GIF89a writer around one global colour table. */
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
        writeByte(0xF0 or (minCodeSize - 1))
        writeByte(0)
        writeByte(0)
        for (i in 0 until tableSize) {
            val colour = if (i < palette.size) palette[i] else 0
            writeByte((colour shr 16) and 0xFF)
            writeByte((colour shr 8) and 0xFF)
            writeByte(colour and 0xFF)
        }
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

    /** Holds the displayed frame for [delayCentiseconds] with a single transparent pixel. */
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
        writeByte(0)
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

/** Encodes [current] as a diff against the [displayed] indices. */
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

/** The global palette and the ordered dithering for one GIF frame width. */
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

    /** The adaptive palette for [pixels] as packed RGB ints, at most [maxColors] entries. */
    fun palette(pixels: IntArray, maxColors: Int = 256): IntArray =
        palette(listOf(pixels), maxColors, stride = 1)

    /** The adaptive palette cut from every sample in [samples] together. */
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

    /** [pixels] of [height] rows mapped onto [palette] into [indices] with ordered Bayer. */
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

/** [pixels] mapped onto [palette] with ordered dithering. */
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

/** GIF LZW over palette indices. */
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
