package com.lilybloom.music

import com.lilybloom.music.ui.poster.GifLzw
import com.lilybloom.music.ui.poster.GifQuantizer
import com.lilybloom.music.ui.poster.GifWriter
import com.lilybloom.music.ui.poster.PosterRatio
import com.lilybloom.music.ui.poster.gifApplyDiffFrame
import com.lilybloom.music.ui.poster.gifDitherFrame
import com.lilybloom.music.ui.poster.gifEncodeDiffFrame
import com.lilybloom.music.ui.poster.gifFrameDelayCs
import com.lilybloom.music.ui.poster.gifTableBits
import com.lilybloom.music.ui.poster.posterGifBudgetBytes
import com.lilybloom.music.ui.poster.posterGifChoosePlan
import com.lilybloom.music.ui.poster.posterGifEstimateBytes
import com.lilybloom.music.ui.poster.posterGifFrameFits
import com.lilybloom.music.ui.poster.posterGifGuardLevel
import com.lilybloom.music.ui.poster.posterGifHeldReserveBytes
import com.lilybloom.music.ui.poster.posterGifModelBytes
import com.lilybloom.music.ui.poster.posterGifPlan
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The final16 GIF rules: a hard size budget scaled by duration, a
 * plan chosen from the poster's measured motion inside that budget,
 * one global palette for the whole stretch, ordered dithering that
 * stands still, diff frames that repaint only what moved, and a
 * guard that holds frames rather than letting the file grow past
 * the budget. Ten seconds used to land at eighteen megabytes.
 */
class PosterFinal16GifTest {

    @Test
    fun budgetIsHardAndScalesSublinearly() {
        assertEquals(8_000_000L, posterGifBudgetBytes(10))
        assertTrue(posterGifBudgetBytes(5) in 5_000_000L..6_000_000L)
        assertEquals(12_000_000L, posterGifBudgetBytes(60))
        assertEquals(12_000_000L, posterGifBudgetBytes(600))
        val budgets = listOf(1, 3, 5, 10, 15, 20, 30, 60).map {
            posterGifBudgetBytes(it)
        }
        assertTrue(budgets.zipWithNext().all { (a, b) -> b >= a })
        // Doubling the duration never doubles the budget.
        assertTrue(posterGifBudgetBytes(20) < posterGifBudgetBytes(10) * 2)
    }

    @Test
    fun typicalPlanKeepsResolutionShortAndStepsDownLong() {
        assertEquals(540 to 12, posterGifPlan(3))
        assertEquals(480 to 12, posterGifPlan(5))
        val ten = posterGifChoosePlan(10, PosterRatio.STORY)
        assertTrue("10s short side ${ten.shortSide}", ten.shortSide >= 432)
        assertTrue("10s fps ${ten.fps}", ten.fps >= 10)
        val plans = listOf(1, 3, 5, 10, 20, 60).map {
            posterGifChoosePlan(it, PosterRatio.STORY)
        }
        assertTrue(plans.zipWithNext().all { (a, b) -> b.shortSide <= a.shortSide })
        assertTrue(plans.zipWithNext().all { (a, b) -> b.fps <= a.fps })
        // Every typical plan models inside the hard budget.
        for (seconds in listOf(1, 3, 5, 10, 15, 20, 30)) {
            val plan = posterGifChoosePlan(seconds, PosterRatio.STORY)
            val (width, height) = PosterRatio.STORY.size(plan.shortSide)
            val model = posterGifModelBytes(plan, width, height, seconds)
            assertTrue(
                "${seconds}s model $model over budget ${posterGifBudgetBytes(seconds)}",
                model <= posterGifBudgetBytes(seconds),
            )
        }
    }

    @Test
    fun measuredMotionMovesThePlan() {
        // A quiet poster earns the rich rung even at ten seconds.
        val quiet = posterGifChoosePlan(10, PosterRatio.STORY, measuredDiffBpp = 0.04)
        assertEquals(540, quiet.shortSide)
        assertEquals(12, quiet.fps)
        // A busy one steps down before a byte is written, and its
        // modelled size at the measured cost fits the budget fill.
        val busy = posterGifChoosePlan(10, PosterRatio.STORY, measuredDiffBpp = 0.35)
        val typical = posterGifChoosePlan(10, PosterRatio.STORY)
        assertTrue(busy.shortSide < typical.shortSide || busy.fps < typical.fps)
        val (width, height) = PosterRatio.STORY.size(busy.shortSide)
        val model = posterGifModelBytes(busy, width, height, 10, 0.35)
        assertTrue(
            "busy model $model budget ${posterGifBudgetBytes(10)}",
            model <= posterGifBudgetBytes(10),
        )
        // Even a pathological measurement still gets a plan; the
        // guard, not a shortened duration, absorbs the rest.
        val wild = posterGifChoosePlan(30, PosterRatio.STORY, measuredDiffBpp = 0.80)
        assertTrue(wild.shortSide <= 320)
    }

    @Test
    fun estimateNeverPromisesPastTheBudget() {
        for (ratio in PosterRatio.entries) {
            for (seconds in listOf(1, 5, 10, 20, 60, 300)) {
                val estimate = posterGifEstimateBytes(seconds, ratio)
                assertTrue(
                    "$ratio ${seconds}s estimate $estimate",
                    estimate in 1..posterGifBudgetBytes(seconds),
                )
            }
        }
        // The ten second figure the editor shows is a few megabytes,
        // not the eighteen the old export silently produced.
        val ten = posterGifEstimateBytes(10, PosterRatio.STORY)
        assertTrue("10s estimate $ten", ten in 3_000_000L..8_000_000L)
    }

    @Test
    fun globalPaletteCoversTheWholeStretch() {
        // Two sample frames of disjoint hues: a palette cut from
        // either alone would miss the other entirely.
        val reds = IntArray(64 * 64) { i ->
            ((120 + i % 64) shl 16) or (40 shl 8) or 40
        }
        val blues = IntArray(64 * 64) { i ->
            (40 shl 16) or (40 shl 8) or (120 + i % 64)
        }
        val palette = GifQuantizer(64).palette(
            listOf(reds, blues), maxColors = 255, stride = 1,
        )
        assertTrue(palette.size <= 255)
        assertTrue(palette.any { ((it shr 16) and 0xFF) > 140 && (it and 0xFF) < 80 })
        assertTrue(palette.any { (it and 0xFF) > 140 && ((it shr 16) and 0xFF) < 80 })
        // A leaner colour budget is honoured exactly.
        val lean = GifQuantizer(64).palette(
            listOf(reds, blues), maxColors = 63, stride = 1,
        )
        assertTrue(lean.size <= 63)
        assertEquals(8, gifTableBits(255))
        assertEquals(7, gifTableBits(127))
        assertEquals(6, gifTableBits(63))
    }

    @Test
    fun orderedDitherStandsStillAndLeavesFlatsFlat() {
        val width = 128
        val height = 128
        val gradient = IntArray(width * height) { i ->
            val x = i % width
            ((60 + x) shl 16) or ((80 + x / 2) shl 8) or 160
        }
        val palette = GifQuantizer(width).palette(gradient, maxColors = 63)
        val first = gifDitherFrame(gradient, width, height, palette, amplitude = 12)
        val second = gifDitherFrame(gradient, width, height, palette, amplitude = 12)
        // Same frame in, same indices out: the pattern is fixed to
        // the frame, so a held background diffs to nothing.
        assertTrue(first.contentEquals(second))
        // A flat colour the palette holds exactly stays one index,
        // with no dither grain for LZW to carry.
        val flat = IntArray(width * height) { palette[3] }
        val flatIndices = gifDitherFrame(flat, width, height, palette, amplitude = 14)
        assertTrue(flatIndices.all { it == flatIndices[0] })
    }

    @Test
    fun diffRepaintsOnlyWhatMoved() {
        val width = 64
        val height = 64
        val palette = intArrayOf(0x102030, 0xE0C0A0, 0x204060)
        val background = IntArray(width * height) { palette[0] }
        val displayed = ByteArray(width * height)
        val scratch = ByteArray(width * height)
        val changed = IntArray(width * height)
        val lzw = GifLzw()
        fun encode(
            current: ByteArray,
            source: IntArray,
            hasDisplayed: Boolean,
            tolerance: Int = 7,
        ) = gifEncodeDiffFrame(
            current, displayed, hasDisplayed, source, palette,
            width, height, transparentIndex = 3, tolerance = tolerance,
            lzw = lzw, minCodeSize = 2, scratch = scratch,
            changedPositions = changed,
        )
        // First frame paints everything.
        val first = encode(ByteArray(width * height), background, false)!!
        assertEquals(width, first.width)
        assertEquals(height, first.height)
        assertEquals(width * height, first.changedCount)
        gifApplyDiffFrame(ByteArray(width * height), displayed, changed, first.changedCount)
        // An identical frame repaints nothing.
        assertNull(encode(ByteArray(width * height), background, true))
        // A small square moves in: the rectangle hugs it, and the
        // unchanged pixels inside the rectangle are transparency.
        val withSquare = background.copyOf()
        val squareIndices = ByteArray(width * height)
        for (y in 20 until 30) {
            for (x in 10 until 26) {
                withSquare[y * width + x] = palette[1]
                squareIndices[y * width + x] = 1
            }
        }
        val diff = encode(squareIndices, withSquare, true)!!
        assertEquals(10, diff.left)
        assertEquals(20, diff.top)
        assertEquals(16, diff.width)
        assertEquals(10, diff.height)
        assertEquals(160, diff.changedCount)
        val decoded = decodeLzw(diff.encoded, minCodeSize = 2)
        assertEquals(160, decoded.size)
        assertTrue(decoded.all { it == 1 })
        // The displayed state only moves when the caller applies it:
        // a held-back frame leaves the next diff honest.
        val again = encode(squareIndices, withSquare, true)!!
        assertEquals(160, again.changedCount)
        gifApplyDiffFrame(squareIndices, displayed, changed, again.changedCount)
        assertNull(encode(squareIndices, withSquare, true))
    }

    @Test
    fun diffToleranceHoldsSlowDrift() {
        val width = 32
        val height = 32
        val palette = intArrayOf(0x646464, 0x6E6E6E)
        val displayed = ByteArray(width * height)
        val scratch = ByteArray(width * height)
        val changed = IntArray(width * height)
        // Source drifted five units from the displayed colour and
        // quantizes to the next index, but the tolerance holds it.
        val drifted = IntArray(width * height) { 0x696969 }
        val driftedIndices = ByteArray(width * height) { 1 }
        val held = gifEncodeDiffFrame(
            driftedIndices, displayed, true, drifted, palette,
            width, height, transparentIndex = 2, tolerance = 7,
            lzw = GifLzw(), minCodeSize = 2, scratch = scratch,
            changedPositions = changed,
        )
        assertNull(held)
        // Past the tolerance the repaint happens, bounded error kept.
        val jumped = IntArray(width * height) { 0x787878 }
        val repainted = gifEncodeDiffFrame(
            driftedIndices, displayed, true, jumped, palette,
            width, height, transparentIndex = 2, tolerance = 7,
            lzw = GifLzw(), minCodeSize = 2, scratch = scratch,
            changedPositions = changed,
        )
        assertEquals(width * height, repainted!!.changedCount)
    }

    @Test
    fun lzwRoundTripsAtEveryTableSize() {
        val random = Random(7)
        for ((minCodeSize, alphabet) in listOf(6 to 64, 7 to 128, 8 to 256)) {
            val indices = ByteArray(60_000) {
                val value = if (random.nextFloat() < 0.7f) {
                    random.nextInt(alphabet / 4)
                } else {
                    random.nextInt(alphabet)
                }
                value.toByte()
            }
            val encoded = GifLzw().compress(indices, indices.size, minCodeSize)
            val decoded = decodeLzw(encoded, minCodeSize)
            assertEquals(indices.size, decoded.size)
            assertTrue(
                "minCodeSize $minCodeSize",
                indices.indices.all { (indices[it].toInt() and 0xFF) == decoded[it] },
            )
        }
        // A single transparent pixel, the held frame's whole payload.
        val held = GifLzw().compress(byteArrayOf(255.toByte()), 1, 8)
        assertEquals(listOf(255), decodeLzw(held, 8).toList())
    }

    @Test
    fun writerEmitsGlobalTableTransparencyAndDisposal() {
        val palette = IntArray(255) { it shl 8 }
        val out = ByteArrayOutputStream()
        val writer = GifWriter(out, 64, 48, palette)
        assertEquals(255, writer.transparentIndex)
        assertEquals(8, writer.minCodeSize)
        writer.writeHeader()
        writer.writeHeld(25)
        writer.writeTrailer()
        val bytes = out.toByteArray()
        assertEquals(writer.bytesWritten, bytes.size.toLong())
        assertEquals("GIF89a", String(bytes, 0, 6, Charsets.US_ASCII))
        // Global table flag with a 256-entry table.
        assertEquals(0xF7, bytes[10].toInt() and 0xFF)
        val afterTable = 13 + 256 * 3
        assertEquals(
            "NETSCAPE2.0",
            String(bytes, afterTable + 3, 11, Charsets.US_ASCII),
        )
        // Graphics control: disposal one plus transparency, the
        // transparent index named, then a 1 by 1 descriptor.
        val gce = afterTable + 19
        assertEquals(0x21, bytes[gce].toInt() and 0xFF)
        assertEquals(0xF9, bytes[gce + 1].toInt() and 0xFF)
        assertEquals(0x05, bytes[gce + 3].toInt() and 0xFF)
        assertEquals(25, bytes[gce + 4].toInt() and 0xFF)
        assertEquals(255, bytes[gce + 6].toInt() and 0xFF)
        assertEquals(0x2C, bytes[gce + 8].toInt() and 0xFF)
        assertEquals(0x3B, bytes[bytes.size - 1].toInt() and 0xFF)
    }

    @Test
    fun guardLeansOutAndNeverStepsBack() {
        val budget = posterGifBudgetBytes(10)
        // On plan: no leaning.
        assertEquals(0, posterGifGuardLevel(0, budget / 4, 30, 120, budget))
        // Projected just over: level one. Well over: level three.
        assertEquals(1, posterGifGuardLevel(0, budget / 2, 50, 120, budget))
        assertEquals(3, posterGifGuardLevel(0, budget / 2, 20, 120, budget))
        // Once leaned, a calm stretch does not step back down.
        assertEquals(2, posterGifGuardLevel(2, budget / 4, 90, 120, budget))
        // The frame check is the hard edge of the budget.
        val reserve = posterGifHeldReserveBytes(500)
        assertTrue(posterGifFrameFits(budget - reserve - 1000, 1000, reserve, budget))
        assertTrue(!posterGifFrameFits(budget - reserve - 999, 1000, reserve, budget))
        assertTrue(reserve < 1000)
    }

    @Test
    fun delaysAddUpToTheChosenDuration() {
        for (fps in listOf(12, 10, 8, 6)) {
            val frames = 10L * fps
            val total = (0 until frames).sumOf { gifFrameDelayCs(it, fps) }
            assertEquals("fps $fps", 1000, total)
        }
    }

    /** A plain GIF LZW decoder, the reader every gallery runs. */
    private fun decodeLzw(data: ByteArray, minCodeSize: Int): IntArray {
        val clearCode = 1 shl minCodeSize
        val endCode = clearCode + 1
        var bitPosition = 0
        fun readCode(codeSize: Int): Int {
            var value = 0
            for (i in 0 until codeSize) {
                val byte = data[bitPosition / 8].toInt() and 0xFF
                value = value or (((byte shr (bitPosition % 8)) and 1) shl i)
                bitPosition++
            }
            return value
        }
        fun freshTable(): MutableList<IntArray?> {
            val table = ArrayList<IntArray?>(4096)
            for (i in 0 until clearCode) table += intArrayOf(i)
            table += null
            table += null
            return table
        }
        var table = freshTable()
        var codeSize = minCodeSize + 1
        var previous: IntArray? = null
        val output = ArrayList<Int>()
        while (true) {
            val code = readCode(codeSize)
            if (code == endCode) break
            if (code == clearCode) {
                table = freshTable()
                codeSize = minCodeSize + 1
                previous = null
                continue
            }
            val prev = previous
            if (prev == null) {
                val entry = table[code]!!
                entry.forEach { output += it }
                previous = entry
                continue
            }
            val entry = if (code < table.size && table[code] != null) {
                table[code]!!
            } else {
                prev + prev[0]
            }
            entry.forEach { output += it }
            if (table.size < 4096) {
                table += prev + entry[0]
                if (table.size == (1 shl codeSize) && codeSize < 12) codeSize++
            }
            previous = entry
        }
        return output.toIntArray()
    }
}
