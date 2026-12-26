package com.lilybloom.music.ui.poster

import java.io.OutputStream
import kotlin.math.abs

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
