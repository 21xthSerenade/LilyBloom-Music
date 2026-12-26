package com.lilybloom.music.ui.poster

import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/** Getting a finished poster out of the app: a still image. */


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
