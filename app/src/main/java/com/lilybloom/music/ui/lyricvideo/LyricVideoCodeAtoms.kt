package com.lilybloom.music.ui.lyricvideo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LyricMotionSample
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricMotionParticles
import com.lilybloom.music.data.lyrics.lyricMotionWordColor
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.rustTokenColor
import com.lilybloom.music.data.lyrics.rustTokens
import com.lilybloom.music.data.lyrics.sampleLyricMotion
import com.lilybloom.music.data.lyrics.sampleLyricMotionChar
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.builtInTypeface
import com.lilybloom.music.ui.player.LyricsShareLine
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.player.ShareFramePainter
import com.lilybloom.music.ui.replay.ellipsised
import com.lilybloom.music.ui.replay.loadBitmap
import com.lilybloom.music.ui.replay.paletteOf
import com.lilybloom.music.ui.watermark.watermarkPillOrigin
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.CodeAtom
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Row
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.LINE_HEIGHT
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.CODE_SPACE_SCALE


internal fun LyricVideoPainter.buildCodeAtoms():
    Triple<List<List<CodeAtom>>, List<List<List<Int>>>, List<List<Int>>> {
    codeAtomsBuilt?.let { return it }
    val allAtoms = mutableListOf<List<CodeAtom>>()
    val allGroups = mutableListOf<List<List<Int>>>()
    val allIndents = mutableListOf<List<Int>>()

    // Every line's non-lyric code, settled before timing: the opening
    // before its lyric and the closing after it. An instrumental gap
    // types the previous line's closing and the next line's opening as
    // one continuous stretch, in file order.
    val scaffoldBeforeRows = lines.indices.map { lineIndex ->
        val lyricWords = timed.getOrElse(lineIndex) { emptyList() }
        codeScaffoldBefore(
            options.codeLanguage, lineIndex,
            if (options.codeLanguage == LyricCodeLanguage.TYPESCRIPT) {
                lyricWords.take(2).joinToString(" ") { it.text }
            } else {
                lyricWords.firstOrNull()?.text ?: ""
            },
        )
    }
    val prefixes = lines.indices.map { lineIndex ->
        codePrefix(
            options.codeLanguage, lineIndex,
            timed.getOrElse(lineIndex) { emptyList() }
                .firstOrNull()?.text ?: "",
        )
    }
    val suffixes = lines.indices.map { lineIndex ->
        codeSuffix(options.codeLanguage, lineIndex)
    }
    val scaffoldAfterRows = lines.indices.map { lineIndex ->
        codeScaffoldAfter(options.codeLanguage, lineIndex, lines.size)
    }
    fun segmentChars(segments: List<CodeSegment>): Int =
        segments.sumOf {
            it.text.length + if (it.spaceBefore) 1 else 0
        }
    val openingCharsByLine = lines.indices.map { lineIndex ->
        segmentChars(
            scaffoldBeforeRows[lineIndex].flatMap { it.segments } +
                prefixes[lineIndex],
        )
    }
    val closingCharsByLine = lines.indices.map { lineIndex ->
        segmentChars(
            suffixes[lineIndex] +
                scaffoldAfterRows[lineIndex].flatMap { it.segments },
        )
    }
    // bridgeWindows[i] is the instrumental before line i, if there is
    // one: previous lyric end to just before this line's first lyric.
    val bridgeWindows = lines.indices.map { lineIndex ->
        if (lineIndex == 0) {
            null
        } else {
            val previousEnd = timed.getOrNull(lineIndex - 1)
                ?.lastOrNull()?.endMs
            val lineStart = timed.getOrNull(lineIndex)
                ?.firstOrNull()?.startMs
            if (previousEnd == null || lineStart == null) {
                null
            } else {
                codeInstrumentalTypingWindow(
                    previousEnd,
                    lineStart,
                    closingCharsByLine[lineIndex - 1] +
                        openingCharsByLine[lineIndex],
                )
            }
        }
    }

    lines.indices.forEach { lineIndex ->
        val lyricWords = timed.getOrElse(lineIndex) { emptyList() }
        val lineStart = lyricWords.firstOrNull()?.startMs ?: 0L
        val lineEnd = lyricWords.lastOrNull()?.endMs ?: 0L
        val timedLine = lineEnd > lineStart
        val atoms = mutableListOf<CodeAtom>()
        val groups = mutableListOf<List<Int>>()
        val indents = mutableListOf<Int>()
        fun addRow(indent: Int, rowAtoms: List<CodeAtom>) {
            val start = atoms.size
            atoms += rowAtoms
            groups += (start until atoms.size).toList()
            indents += indent
        }
        val scaffoldRows = scaffoldBeforeRows[lineIndex]
        val prefix = prefixes[lineIndex]
        val openingChars = openingCharsByLine[lineIndex]
        val bridgeWindow = bridgeWindows[lineIndex]
        val openingWindow = when {
            !timedLine -> null
            lineIndex == 0 -> codeOpeningTypingWindow(
                segments.firstOrNull()?.first ?: lineStart,
                lineStart,
                openingChars,
            )
            bridgeWindow != null -> bridgeWindow
            else -> {
                val previousEnd = timed.getOrNull(lineIndex - 1)
                    ?.lastOrNull()?.endMs ?: lineStart
                val windowStart = maxOf(
                    previousEnd, lineStart - 650L,
                ).coerceAtMost(lineStart - 120L)
                windowStart to lineStart
            }
        }
        // In an instrumental the opening follows the previous line's
        // closing in the same window, so its first character is offset
        // by everything already typed there.
        val openingTotalChars = if (bridgeWindow != null) {
            closingCharsByLine[lineIndex - 1] + openingChars
        } else {
            openingChars
        }
        var openingTyped = if (bridgeWindow != null) {
            closingCharsByLine[lineIndex - 1]
        } else {
            0
        }
        fun openingSegmentWord(segment: CodeSegment): TimedWord {
            val window = openingWindow
                ?: return TimedWord(
                    segment.text,
                    if (timedLine) lineStart else 0L,
                    if (timedLine) lineStart + 1L else 0L,
                )
            val chars = segment.text.length +
                if (segment.spaceBefore) 1 else 0
            val span = (window.second - window.first).coerceAtLeast(1L)
            val total = openingTotalChars.coerceAtLeast(1)
            val start = window.first + span * openingTyped / total
            openingTyped += chars
            val end = window.first + span * openingTyped / total
            return TimedWord(
                segment.text, start, maxOf(end, start + 1L),
            )
        }
        scaffoldRows.forEach { row ->
            addRow(
                row.indent,
                row.segments.map { segment ->
                    CodeAtom(
                        segment,
                        openingSegmentWord(segment),
                        lyricWordIndex = -1,
                    )
                },
            )
        }
        val lyricAtoms = mutableListOf<CodeAtom>()
        prefix.forEach { segment ->
            lyricAtoms += CodeAtom(
                segment,
                openingSegmentWord(segment),
                lyricWordIndex = -1,
            )
        }
        lyricWords.forEachIndexed { index, word ->
            val typescript =
                options.codeLanguage == LyricCodeLanguage.TYPESCRIPT
            val html = options.codeLanguage == LyricCodeLanguage.HTML
            val text = if (html) {
                word.text
            } else if (typescript) {
                codeTypescriptWordText(
                    word.text, index,
                    last = index == lyricWords.lastIndex,
                    lineIndex = lineIndex,
                )
            } else {
                codeLyricWordText(
                    word.text,
                    first = index == 0,
                    last = index == lyricWords.lastIndex,
                )
            }
            lyricAtoms += CodeAtom(
                CodeSegment(
                    text,
                    if (html) {
                        CodeTokenKind.VARIABLE
                    } else if (typescript) {
                        codeTypescriptWordKind(index, lineIndex)
                    } else {
                        CodeTokenKind.STRING
                    },
                    spaceBefore = if (typescript) {
                        index == 0 && prefix.isNotEmpty()
                    } else {
                        index > 0 ||
                            (prefix.lastOrNull()?.let {
                                !it.text.endsWith("(") && it.text != "f"
                            } ?: false)
                    },
                ),
                TimedWord(text, word.startMs, word.endMs),
                lyricWordIndex = index,
            )
        }
        // The closing is the first half of the next instrumental's
        // typing when there is one; otherwise it lands quickly after
        // the lyric, as before.
        val nextBridgeWindow = bridgeWindows.getOrNull(lineIndex + 1)
        val closingTotalChars = if (nextBridgeWindow != null) {
            closingCharsByLine[lineIndex] +
                openingCharsByLine[lineIndex + 1]
        } else {
            closingCharsByLine[lineIndex]
        }
        var closingTyped = 0
        fun closingSegmentWord(
            segment: CodeSegment,
            fallbackStartMs: Long,
        ): TimedWord {
            if (!timedLine) return TimedWord(segment.text, 0L, 0L)
            val window = nextBridgeWindow
                ?: return TimedWord(
                    segment.text,
                    fallbackStartMs,
                    fallbackStartMs + 160L,
                )
            val chars = segment.text.length +
                if (segment.spaceBefore) 1 else 0
            val span = (window.second - window.first).coerceAtLeast(1L)
            val total = closingTotalChars.coerceAtLeast(1)
            val start = window.first + span * closingTyped / total
            closingTyped += chars
            val end = window.first + span * closingTyped / total
            return TimedWord(
                segment.text, start, maxOf(end, start + 1L),
            )
        }
        suffixes[lineIndex].forEachIndexed { index, segment ->
            lyricAtoms += CodeAtom(
                segment,
                closingSegmentWord(segment, lineEnd + index * 45L),
                lyricWordIndex = -1,
            )
        }
        addRow(
            codeIndentLevel(options.codeLanguage, lineIndex),
            lyricAtoms,
        )
        scaffoldAfterRows[lineIndex].forEachIndexed { rowIndex, row ->
            addRow(
                row.indent,
                row.segments.mapIndexed { index, segment ->
                    CodeAtom(
                        segment,
                        closingSegmentWord(
                            segment,
                            lineEnd + 60L + (rowIndex * 3 + index) * 45L,
                        ),
                        lyricWordIndex = -1,
                    )
                },
            )
        }
        allAtoms += atoms
        allGroups += groups
        allIndents += indents
    }
    return Triple(allAtoms, allGroups, allIndents).also {
        codeAtomsBuilt = it
    }
}
/** One indent level's width at [size]: four monospace spaces. */
internal fun LyricVideoPainter.codeIndentWidth(size: Float): Float = size * 2.4f

/** Where line [lineIndex]'s lyric row starts, indent and all. */
internal fun LyricVideoPainter.codeLineLeftX(lineIndex: Int): Float = codeX +
    codeIndentLevel(options.codeLanguage, lineIndex) *
    codeIndentWidth(codeSize)

/** Line [lineIndex]'s file rows as unwrapped rows, scaffold and lyric alike. */
internal fun LyricVideoPainter.wrapCode(lineIndex: Int, size: Float): List<Row> {
    val atoms = codeAtoms.getOrElse(lineIndex) { emptyList() }
    val groups = codeRowGroups.getOrElse(lineIndex) { emptyList() }
    val indents = codeRowIndents.getOrElse(lineIndex) { emptyList() }
    val lyricIndent = codeIndentLevel(options.codeLanguage, lineIndex)
    wordPaint.typeface = Typeface.MONOSPACE
    wordPaint.textSize = size
    val space = wordPaint.measureText(" ") * CODE_SPACE_SCALE
    val rows = groups.mapIndexed { rowIndex, group ->
        val offsets = mutableListOf<Float>()
        val widths = mutableListOf<Float>()
        var x = ((indents.getOrElse(rowIndex) { lyricIndent }) -
            lyricIndent) * codeIndentWidth(size)
        group.forEachIndexed { position, atomIndex ->
            val atom = atoms[atomIndex]
            val w = wordPaint.measureText(atom.segment.text)
            val gap = if (position == 0 || !atom.segment.spaceBefore) {
                0f
            } else {
                space
            }
            offsets += x + gap
            widths += w
            x += gap + w
        }
        Row(group, offsets, widths, x)
    }
    wordPaint.typeface = face
    return rows
}

/** One code line's drawn height at the fitted size, rows and all. */
internal fun LyricVideoPainter.codeLineHeight(lineIndex: Int): Float =
    codeRows.getOrElse(lineIndex) { emptyList() }.size.coerceAtLeast(1) *
        codeSize * LINE_HEIGHT
