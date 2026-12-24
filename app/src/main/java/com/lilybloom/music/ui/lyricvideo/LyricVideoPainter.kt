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

/** A lyric video frame, drawn on a software canvas at the export's own size. */
internal class LyricVideoPainter(
    private val context: Context,
    private val request: LyricsShareRequest,
    /** The sung lines only, in the order they play. */
    unshiftedLines: List<LyricsShareLine>,
    private val options: LyricVideoOptions,
    /** Follows the app's theme, so a light-mode video is not a dark card. */
    private val darkTheme: Boolean,
    cover: Bitmap?,
    /** The stretches of the track that play, for the player card's progress. */
    initialSegments: List<Pair<Long, Long>>,
    /** The studio preview rather than the export: the same painter and the same timing. */
    private val preview: Boolean = false,
    /** The player's lyric offset: positive delays, negative advances. */
    lyricsOffsetMs: Int = 0,
) : ShareFramePainter {

    /** The sung lines on the offset timeline. Only the lyric stamps move; the audio segments,
     * progress and timer keep the song's own clock, so preview and export carry the player's
     * correction without shifting the sound. */
    private val lines: List<LyricsShareLine> =
        shiftedLyricsShareLines(unshiftedLines, lyricsOffsetMs)

    /** The code preview renders at four fifths of its 720p frame. */
    private val renderScale: Float =
        if (preview && options.style == LyricVideoStyle.CODE_EDITOR) {
            CODE_PREVIEW_RENDER_SCALE
        } else {
            1f
        }

    override val width: Int = (options.width * renderScale).roundToInt()
    override val height: Int = (options.height * renderScale).roundToInt()

    /** The effect slider's strength, live: the studio moves this on the preview painter as the. */
    var effectIntensity: Float = options.effectIntensity

    /** The preview while it plays: heavy per-word work (mask blur, resting shadow. */
    var previewLite: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            staticActive = Int.MIN_VALUE
            codeNeighboursActive = Int.MIN_VALUE
        }

    /** The code screen's lean, live like [effectIntensity]. */
    var codeTiltPercent: Int = options.codeTiltPercent
        set(value) {
            val kept = value.coerceIn(-100, 100)
            if (field == kept) return
            field = kept
            chromeStill = null
        }

    /** The code screen's depth, live like [codeTiltPercent]. */
    var codeDepthPercent: Int = options.codeDepthPercent
        set(value) {
            val kept = value.coerceIn(-100, 100)
            if (field == kept) return
            field = kept
            chromeStill = null
        }

    // The blur style's mask filter, kept for the radius it was built
    // at: rebuilding one per word per frame is allocation the export
    // does not owe, and neighbouring words share a radius bucket.
    private var blurFilter: BlurMaskFilter? = null
    private var blurFilterRadius = -1f

    private fun blurFilterFor(radius: Float): BlurMaskFilter {
        val bucket = (radius * 2f).toInt() / 2f
        if (blurFilter == null || blurFilterRadius != bucket) {
            blurFilter = BlurMaskFilter(
                bucket.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL,
            )
            blurFilterRadius = bucket
        }
        return blurFilter!!
    }

    /** The playing stretches, live like [effectIntensity]. */
    var segments: List<Pair<Long, Long>> = initialSegments
        set(value) {
            field = value
            segmentsTotalMs = value.sumOf { it.second - it.first }
            staticActive = Int.MIN_VALUE
            chromeStill = null
        }

    private val unit = min(width, height).toFloat()
    private val margin = width * 0.08f
    private val contentWidth = width - margin * 2

    private val cardRect = RectF(
        width * 0.035f, height * 0.025f, width * 0.965f, height * 0.975f,
    )
    private val cardPad = unit * 0.06f
    private val cardStacked = height >= width * 1.2f
    private val cardArtSize: Float = if (cardStacked) {
        0f
    } else {
        min(cardRect.height() - cardPad * 2 - unit * 0.075f, cardRect.width() * 0.44f)
    }
    private val cardLyricsWidth: Float = if (cardStacked) {
        cardRect.width() - cardPad * 2
    } else {
        cardRect.width() - cardPad * 2 - cardArtSize - unit * 0.05f
    }

    private val codePillPad = unit * 0.026f
    private val codePillArt = unit * 0.092f
    private val codePillTitleSize = unit * 0.033f
    private val codePillArtistSize = unit * 0.028f
    private val codePillTextX =
        unit * 0.045f + codePillPad + codePillArt + unit * 0.026f
    private val codeProgressY = height * 0.028f + codePillPad +
        codePillTitleSize + codePillArtistSize * 1.35f + unit * 0.014f
    private val codePillBottom = maxOf(
        height * 0.028f + codePillPad + codePillArt,
        codeProgressY + unit * 0.009f + unit * 0.026f * 1.45f,
    ) + codePillPad
    private val codePillRect = RectF(
        unit * 0.045f, height * 0.028f, width - unit * 0.045f, codePillBottom,
    )
    private val codeProgressX = codePillTextX
    private val codeProgressWidth =
        codePillRect.right - codePillPad - codePillTextX
    private val codePanelRect = RectF(
        -width * 0.07f, -height * 0.05f,
        width * 1.07f, height * 1.05f,
    )
    private val codeStatusH = unit * 0.046f
    private val codePad = unit * 0.034f
    private val codeGutter = unit * 0.068f
    private val codeX = codePanelRect.left + codePad + codeGutter
    private val codeTextWidth = codePanelRect.right - codePad - codeX
    private val codeAreaTop = codePillBottom + unit * 0.020f
    private val codeSurfaceTop = codePanelRect.top
    private val codeAreaBottom = height - codeStatusH

    private val palette = paletteOf(cover)
    private val accent: Int = run {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(palette.first(), hsl)
        hsl[1] = hsl[1].coerceIn(0.45f, 0.9f)
        hsl[2] = if (darkTheme) hsl[2].coerceIn(0.68f, 0.8f) else hsl[2].coerceIn(0.32f, 0.45f)
        ColorUtils.HSLToColor(hsl)
    }
    private val ink: Int = if (darkTheme) 0xFFF5F5F7.toInt() else 0xFF2B2B30.toInt()

    private val face: Typeface
    private val fakeBold: Boolean

    init {
        val (resolved, fake) = resolveTypeface(context, options)
        face = resolved
        fakeBold = fake
    }

    private val wordPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        isFakeBoldText = fakeBold
    }
    private val plainPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
    }
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val footerLogoPaint = Paint(
        Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG,
    )

    private val coverBitmap: Bitmap? = cover

    private val scratchRect = RectF()
    private val scratchRect2 = RectF()
    private val scratchSrc = Rect()
    private val scratchPath = Path()

    private val codeStagingMatrix = Matrix()
    private val codeCameraMatrix = Matrix()
    private val codeScratchMatrix = Matrix()
    private val codeScratchPoint = FloatArray(2)
    private val codeSrcCorners = FloatArray(8)
    private val codeDstCorners = FloatArray(8)

    private var codeCaretX = Float.NaN
    private var codeCaretY = 0f
    private var codeCaretRowIndex = -1

    // The watermark's type and mark sizes, settled once: the mark is
    // pre-rendered for exactly this painter's frame (the 720p preview
    // painter and the export painter each build their own), so the
    // geometry below and the bitmap can never disagree.
    private val footerTextSize = unit * 0.037f
    private val footerLogoH = footerTextSize * 1.28f
    private val footerLogoW = footerLogoH * FOOTER_LOGO_ASPECT

    /** The footer mark, pre-rendered once at [FOOTER_LOGO_SUPERSAMPLE] times its drawn size. */
    private val footerLogo: Bitmap? by lazy {
        runCatching {
            val source = BitmapFactory.decodeResource(
                context.resources,
                R.drawable.ic_lily_white,
                BitmapFactory.Options().apply {
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return@runCatching null
            val targetW = (footerLogoW * FOOTER_LOGO_SUPERSAMPLE)
                .roundToInt().coerceAtLeast(1)
            val targetH = (footerLogoH * FOOTER_LOGO_SUPERSAMPLE)
                .roundToInt().coerceAtLeast(1)
            var current = source
            while (current.width > targetW * 2 || current.height > targetH * 2) {
                val next = Bitmap.createScaledBitmap(
                    current,
                    (current.width / 2).coerceAtLeast(targetW),
                    (current.height / 2).coerceAtLeast(targetH),
                    true,
                )
                if (current !== source) current.recycle()
                current = next
            }
            if (current.width != targetW || current.height != targetH) {
                val next = Bitmap.createScaledBitmap(current, targetW, targetH, true)
                if (current !== source) current.recycle()
                current = next
            }
            if (current !== source) source.recycle()
            current.apply { setHasMipMap(true) }
        }.getOrNull()
    }

    /** Ellipsised title/artist/sub lines, measured once per size. */
    private val ellipsisedCache = HashMap<Int, String>()

    private fun ellipsisedCached(text: String, paint: Paint, maxWidth: Float): String {
        val key = (text.hashCode() * 31 + paint.textSize.toBits()) * 31 +
            maxWidth.toBits()
        ellipsisedCache[key]?.let { return it }
        if (ellipsisedCache.size > 64) ellipsisedCache.clear()
        return ellipsised(text, paint, maxWidth).also { ellipsisedCache[key] = it }
    }

    /** Word and character widths, measured once per face and size. */
    private val measureCache = HashMap<Int, Float>()

    private fun measureCached(paint: Paint, text: String): Float {
        val key = (text.hashCode() * 31 + paint.textSize.toBits()) * 31 +
            (paint.typeface?.hashCode() ?: 0)
        measureCache[key]?.let { return it }
        if (measureCache.size > 512) measureCache.clear()
        return paint.measureText(text).also { measureCache[key] = it }
    }

    /** The picked stretch's total length, for the progress bars. */
    private var segmentsTotalMs: Long = initialSegments.sumOf { it.second - it.first }

    /** Last formatted clock second, so a frame rarely formats a string. */
    private var clockCacheSecond = Long.MIN_VALUE
    private var clockCacheText = ""

    /** The ground, rendered once; the words' ink is chosen against it. */
    private val base: Bitmap = renderBase()

    /** The ground's own luminance, sampled from the rendered base rather than assumed from the. */
    private val groundLuminance: Double = sampleLuminance(base)

    /** Whether the ground is a picture rather than a colour. */
    private val groundBusy: Boolean = options.background == LyricVideoBackground.ARTWORK_BLUR ||
        options.background == LyricVideoBackground.ARTWORK_SHARP ||
        options.background == LyricVideoBackground.ARTWORK_MONO ||
        (options.background == LyricVideoBackground.CUSTOM_IMAGE &&
            options.customImage != null && options.customImageStyle != null)

    /** Whether white words contrast more than near-black ones here. */
    private val groundDark: Boolean =
        1.05 / (groundLuminance + 0.05) >= (groundLuminance + 0.05) / 0.05

    private val wordInk: Int = if (groundDark) 0xFFF5F5F7.toInt() else 0xFF2B2B30.toInt()

    /** Ink for words inside a card of the chosen style. */
    private fun cardInk(): Int = when (options.cardStyle) {
        LyricVideoCardStyle.SOLID -> ink
        LyricVideoCardStyle.PORCELAIN, LyricVideoCardStyle.FROST -> 0xFF2B2B30.toInt()
        LyricVideoCardStyle.NOIR, LyricVideoCardStyle.SMOKE -> 0xFFF5F5F7.toInt()
        else -> wordInk
    }

    /** Ink inside the full-screen card, by the surface the style lays down. */
    private val fullCardInk: Int
        get() = when (options.cardStyle) {
            LyricVideoCardStyle.SOLID -> ink
            LyricVideoCardStyle.PORCELAIN, LyricVideoCardStyle.FROST -> 0xFF2B2B30.toInt()
            else -> 0xFFF5F5F7.toInt()
        }

    /** Each line's words on the song's clock, word stamps or interpolated. */
    private val timed: List<List<TimedWord>> = lines.map(::timedWords)

    private val focusSize by lazy {
        fittedSize(unit * 0.082f, maxRows = 4, maxBlockHeight = height * 0.34f)
    }
    private val neighbourSize by lazy { focusSize * 0.52f }
    private val lyricsWindow = min(lines.size, LYRICS_WINDOW_LINES).coerceAtLeast(1)
    private val lyricsSize by lazy {
        fittedSize(unit * 0.058f, maxRows = 3, fitWindowLines = lyricsWindow)
    }
    private val cardSize by lazy {
        fittedSize(
            unit * 0.052f, maxRows = 3, width = contentWidth * 0.86f,
            maxBlockHeight = unit * 0.052f * LINE_HEIGHT * 3,
        )
    }
    private val fullCardSize by lazy {
        fittedSize(
            unit * 0.052f, maxRows = 3, width = cardLyricsWidth,
            maxBlockHeight = (if (cardStacked) height * 0.20f else height * 0.42f) * 0.66f,
        )
    }
    private val fullCardNeighbourSize by lazy { fullCardSize * 0.62f }

    /** Wrapped rows per line at the chosen staging's size, laid out once. */
    private val focusRows by lazy { lines.indices.map { wrap(it, focusSize, contentWidth) } }
    private val neighbourRows by lazy {
        lines.indices.map { wrap(it, neighbourSize, contentWidth) }
    }
    private val lyricsRows by lazy { lines.indices.map { wrap(it, lyricsSize, contentWidth) } }
    private val cardRows by lazy {
        lines.indices.map { wrap(it, cardSize, contentWidth * 0.86f) }
    }
    private val cardNextRows by lazy {
        lines.indices.map { wrap(it, cardSize * 0.82f, contentWidth * 0.86f) }
    }
    private val fullCardRows by lazy {
        lines.indices.map { wrap(it, fullCardSize, cardLyricsWidth) }
    }
    private val fullCardNeighbourRows by lazy {
        lines.indices.map { wrap(it, fullCardNeighbourSize, cardLyricsWidth) }
    }

    /** One piece of a generated code line as the painter stages it: its segment (text. */
    private class CodeAtom(
        val segment: CodeSegment,
        val word: TimedWord,
        val lyricWordIndex: Int,
    )

    /** Every line written as syntax in the picked language. */
    private val codeAtoms: List<List<CodeAtom>> by lazy { buildCodeAtoms().first }
    private val codeRowGroups: List<List<List<Int>>> by lazy {
        buildCodeAtoms().second
    }
    private val codeRowIndents: List<List<Int>> by lazy {
        buildCodeAtoms().third
    }

    /** Which file row of each line the lyric itself stands on. */
    private val codeLyricRowIndex: List<Int> by lazy {
        lines.indices.map { lineIndex ->
            codeScaffoldBefore(
                options.codeLanguage, lineIndex,
                timed.getOrElse(lineIndex) { emptyList() }
                    .firstOrNull()?.text ?: "",
            ).size
        }
    }

    /** The file row number each row of each line carries, 0 for blank. */
    private val codeRowNumbers: List<List<Int>> by lazy {
        var next = 1
        codeRowGroups.map { groups ->
            groups.map { group ->
                if (group.isEmpty()) 0 else next++
            }
        }
    }

    private var codeAtomsBuilt:
        Triple<List<List<CodeAtom>>, List<List<List<Int>>>, List<List<Int>>>? = null

    private fun buildCodeAtoms():
        Triple<List<List<CodeAtom>>, List<List<List<Int>>>, List<List<Int>>> {
        codeAtomsBuilt?.let { return it }
        val allAtoms = mutableListOf<List<CodeAtom>>()
        val allGroups = mutableListOf<List<List<Int>>>()
        val allIndents = mutableListOf<List<Int>>()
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
            val scaffoldRows = codeScaffoldBefore(
                options.codeLanguage, lineIndex,
                if (options.codeLanguage == LyricCodeLanguage.TYPESCRIPT) {
                    lyricWords.take(2).joinToString(" ") { it.text }
                } else {
                    lyricWords.firstOrNull()?.text ?: ""
                },
            )
            val prefix = codePrefix(
                options.codeLanguage, lineIndex,
                lyricWords.firstOrNull()?.text ?: "",
            )
            val openingChars = (scaffoldRows.flatMap { it.segments } +
                prefix).sumOf {
                it.text.length + if (it.spaceBefore) 1 else 0
            }
            val openingWindow = if (lineIndex == 0 && timedLine) {
                codeOpeningTypingWindow(
                    segments.firstOrNull()?.first ?: lineStart,
                    lineStart,
                    openingChars,
                )
            } else {
                null
            }
            var openingTypedChars = 0
            fun openingWord(segment: CodeSegment): TimedWord {
                val window = openingWindow
                    ?: return TimedWord(
                        segment.text,
                        if (timedLine) lineStart else 0L,
                        if (timedLine) lineStart + 1L else 0L,
                    )
                val chars = segment.text.length +
                    if (segment.spaceBefore) 1 else 0
                val span = window.second - window.first
                val start = window.first +
                    span * openingTypedChars / openingChars.coerceAtLeast(1)
                openingTypedChars += chars
                val end = window.first +
                    span * openingTypedChars / openingChars.coerceAtLeast(1)
                return TimedWord(
                    segment.text, start, maxOf(end, start + 1L),
                )
            }
            val scaffoldChars = scaffoldRows.flatMap { it.segments }.sumOf {
                it.text.length + if (it.spaceBefore) 1 else 0
            }
            val previousEnd = timed.getOrNull(lineIndex - 1)
                ?.lastOrNull()?.endMs ?: lineStart
            val scaffoldWindowStart = maxOf(
                previousEnd, lineStart - 650L,
            ).coerceAtMost(lineStart - 120L)
            var scaffoldTyped = 0
            fun scaffoldWord(segment: CodeSegment): TimedWord {
                if (!timedLine) return TimedWord(segment.text, 0L, 0L)
                val chars = segment.text.length +
                    if (segment.spaceBefore) 1 else 0
                val span = (lineStart - scaffoldWindowStart).coerceAtLeast(1L)
                val start = scaffoldWindowStart +
                    span * scaffoldTyped / scaffoldChars.coerceAtLeast(1)
                scaffoldTyped += chars
                val end = scaffoldWindowStart +
                    span * scaffoldTyped / scaffoldChars.coerceAtLeast(1)
                return TimedWord(segment.text, start, maxOf(end, start + 1L))
            }
            scaffoldRows.forEach { row ->
                addRow(
                    row.indent,
                    row.segments.map { segment ->
                        CodeAtom(
                            segment,
                            if (lineIndex == 0) {
                                openingWord(segment)
                            } else {
                                scaffoldWord(segment)
                            },
                            lyricWordIndex = -1,
                        )
                    },
                )
            }
            val lyricAtoms = mutableListOf<CodeAtom>()
            prefix.forEachIndexed { index, segment ->
                lyricAtoms += CodeAtom(
                    segment,
                    if (lineIndex == 0) {
                        openingWord(segment)
                    } else {
                        val start = if (timedLine) {
                            lineStart + index * 35L
                        } else {
                            0L
                        }
                        TimedWord(
                            segment.text, start,
                            if (timedLine) start + 140L else 0L,
                        )
                    },
                    lyricWordIndex = -1,
                )
            }
            lyricWords.forEachIndexed { index, word ->
                val typescript =
                    options.codeLanguage == LyricCodeLanguage.TYPESCRIPT
                val text = if (typescript) {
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
                        if (typescript) {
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
            codeSuffix(options.codeLanguage, lineIndex)
                .forEachIndexed { index, segment ->
                    val start = if (timedLine) lineEnd + index * 45L else 0L
                    lyricAtoms += CodeAtom(
                        segment,
                        TimedWord(segment.text, start, if (timedLine) start + 160L else 0L),
                        lyricWordIndex = -1,
                    )
                }
            addRow(
                codeIndentLevel(options.codeLanguage, lineIndex),
                lyricAtoms,
            )
            codeScaffoldAfter(options.codeLanguage, lineIndex, lines.size)
                .forEachIndexed { rowIndex, row ->
                    addRow(
                        row.indent,
                        row.segments.mapIndexed { index, segment ->
                            val start = if (timedLine) {
                                lineEnd + 60L + (rowIndex * 3 + index) * 45L
                            } else {
                                0L
                            }
                            CodeAtom(
                                segment,
                                TimedWord(
                                    segment.text, start,
                                    if (timedLine) start + 160L else 0L,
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
    private val codeWords: List<List<TimedWord>> by lazy {
        codeAtoms.map { atoms -> atoms.map { it.word } }
    }

    private val codeSize: Float = unit * 0.040f
    private val codeRows by lazy {
        lines.indices.map { wrapCode(it, codeSize) }
    }

    /** One indent level's width at [size]: four monospace spaces. */
    private fun codeIndentWidth(size: Float): Float = size * 2.4f

    /** Where line [lineIndex]'s lyric row starts, indent and all. */
    private fun codeLineLeftX(lineIndex: Int): Float = codeX +
        codeIndentLevel(options.codeLanguage, lineIndex) *
        codeIndentWidth(codeSize)

    /** Line [lineIndex]'s file rows as unwrapped rows, scaffold and lyric alike. */
    private fun wrapCode(lineIndex: Int, size: Float): List<Row> {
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
    private fun codeLineHeight(lineIndex: Int): Float =
        codeRows.getOrElse(lineIndex) { emptyList() }.size.coerceAtLeast(1) *
            codeSize * LINE_HEIGHT

    init {
        when (options.style) {
            LyricVideoStyle.FOCUS -> { focusRows; neighbourRows }
            LyricVideoStyle.LYRICS -> lyricsRows
            LyricVideoStyle.PLAYER_CARD -> cardRows
            LyricVideoStyle.CARD -> { fullCardRows; fullCardNeighbourRows }
            LyricVideoStyle.CODE_EDITOR -> codeRows
        }
    }

    /** Which part of a frame is being drawn. */
    private enum class Layer { CHROME, NEIGHBOURS, DYNAMIC }

    private var chromeLayer: Bitmap? = null
    /** The still/playing state [chromeLayer] was built for; null is stale. */
    private var chromeStill: Boolean? = null
    private var staticLayer: Bitmap? = null
    private var staticActive = Int.MIN_VALUE
    private var staticStill = false

    /** The code editor's neighbouring lines, their line numbers. */
    private var codeNeighboursLayer: Bitmap? = null
    private var codeNeighboursActive = Int.MIN_VALUE
    private var codeNeighboursStill = false

    private var codeNeighboursBand = true

    /** The code editor's ground: the picked background. */
    private val codeGroundLayer: Bitmap by lazy {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { ground ->
            val groundCanvas = Canvas(ground)
            groundCanvas.drawBitmap(base, 0f, 0f, bitmapPaint)
            shapePaint.style = Paint.Style.FILL
            shapePaint.shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                0xAD0E131B.toInt(), 0xBD090D12.toInt(),
                Shader.TileMode.CLAMP,
            )
            groundCanvas.drawRect(
                0f, 0f, width.toFloat(), height.toFloat(), shapePaint,
            )
            shapePaint.shader = null
        }
    }

    /** The code header pill's still part — glass, sleeve, title, artist. */
    private var codeHeaderLayer: Bitmap? = null

    /** The watermark pill, cached cropped; it never moves either. */
    private var footerLayer: Bitmap? = null
    private var footerLayerLeft = 0f
    private var footerLayerTop = 0f

    override fun render(positionMs: Long?, into: Bitmap?): Bitmap =
        renderPrecise(positionMs?.toFloat(), into)

    /** The frame at [positionMs] with its sub-millisecond part kept, so a karaoke sweep. */
    override fun renderPrecise(positionMs: Float?, into: Bitmap?): Bitmap {
        val bitmap = into ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val active = if (positionMs == null) 0 else activeLineIndex(lines, positionMs)
        val still = positionMs == null
        val sweepPositionMs = if (positionMs == null) null else {
            val words = timed.getOrElse(active) { emptyList() }
            val lyricWords = words.filter { it.startMs > 0L || it.endMs > 0L }
            lyricSweepPositionMs(
                positionMs,
                lyricWords.firstOrNull()?.startMs ?: 0L,
                lyricWords.lastOrNull()?.endMs ?: 0L,
                lyricWords.lastOrNull()?.startMs ?: 0L,
                lines.getOrNull(active + 1)?.let {
                    it.startMs ?: it.timing?.timeMs
                },
            )
        }
        if (options.style == LyricVideoStyle.CODE_EDITOR) {
            canvas.drawBitmap(codeGroundLayer, 0f, 0f, bitmapPaint)
            drawStaging(canvas, active, positionMs, Layer.NEIGHBOURS)
            drawStaging(
                canvas, active, positionMs, Layer.DYNAMIC,
                sweepPositionMs = sweepPositionMs,
            )
            return bitmap
        }
        if (chromeLayer == null || chromeStill != still) {
            val chrome = chromeLayer
                ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    .also { chromeLayer = it }
            val chromeCanvas = Canvas(chrome)
            chromeCanvas.drawBitmap(base, 0f, 0f, bitmapPaint)
            drawStaging(chromeCanvas, active, positionMs, Layer.CHROME)
            chromeStill = still
            staticActive = Int.MIN_VALUE
        }
        if (staticLayer == null || staticActive != active || staticStill != still) {
            val layer = staticLayer
                ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    .also { staticLayer = it }
            val layerCanvas = Canvas(layer)
            layerCanvas.drawBitmap(chromeLayer!!, 0f, 0f, bitmapPaint)
            drawStaging(layerCanvas, active, positionMs, Layer.NEIGHBOURS)
            staticActive = active
            staticStill = still
        }
        canvas.drawBitmap(staticLayer!!, 0f, 0f, bitmapPaint)
        drawStaging(canvas, active, sweepPositionMs, Layer.DYNAMIC)
        return bitmap
    }

    /** Only the Code header and watermark, transparent elsewhere. */
    fun renderCodeChrome(positionMs: Float?, into: Bitmap): Bitmap {
        into.eraseColor(android.graphics.Color.TRANSPARENT)
        val canvas = Canvas(into)
        drawCodeHeaderPill(canvas, positionMs)
        drawFooter(canvas)
        return into
    }

    private fun drawStaging(
        canvas: Canvas,
        active: Int,
        positionMs: Float?,
        layer: Layer,
        sweepPositionMs: Float? = null,
    ) {
        when (options.style) {
            LyricVideoStyle.FOCUS -> drawFocus(canvas, active, positionMs, layer)
            LyricVideoStyle.LYRICS -> drawLyrics(canvas, active, positionMs, layer)
            LyricVideoStyle.PLAYER_CARD -> drawPlayerCard(canvas, active, positionMs, layer)
            LyricVideoStyle.CARD -> drawFullCard(canvas, active, positionMs, layer)
            LyricVideoStyle.CODE_EDITOR -> drawCodeEditor(
                canvas, active, positionMs, layer, sweepPositionMs,
            )
        }
    }

    /** The code editor staging: the editor is the frame. */
    private fun drawCodeEditor(
        canvas: Canvas,
        active: Int,
        positionMs: Float?,
        layer: Layer,
        sweepPositionMs: Float? = null,
    ) {
        val revealMs = sweepPositionMs ?: positionMs
        if (lines.isEmpty()) return
        val panel = codePanelRect
        val language = options.codeLanguage
        val activeMotion = LyricMotionStyle.CodeEditor
        val windowStart = maxOf(0, active - CODE_WINDOW_LINES)
        val windowEnd = active + 1
        val gap = codeSize * CODE_LINE_GAP
        var activeOffset = 0f
        for (index in windowStart until active) {
            activeOffset += codeLineHeight(index) + gap
        }
        val activeH = codeLineHeight(active)
        val lyricRowH = codeSize * LINE_HEIGHT
        val lyricRowTop = codeAreaTop +
            (codeAreaBottom - codeAreaTop) * 0.34f - lyricRowH / 2f
        val activeTop = lyricRowTop -
            codeLyricRowIndex.getOrElse(active) { 0 } * lyricRowH
        val windowTop = activeTop - activeOffset
        val activeAtoms = codeAtoms.getOrElse(active) { emptyList() }
        val openingStartMs = activeAtoms.firstOrNull()?.word?.startMs
        val lyricRowStartMs = codeRowGroups.getOrElse(active) { emptyList() }
            .getOrNull(codeLyricRowIndex.getOrElse(active) { 0 })
            ?.firstOrNull()
            ?.let { activeAtoms.getOrNull(it)?.word?.startMs }
        val bandVisible = positionMs == null || active > 0 ||
            lyricRowStartMs == null || positionMs >= lyricRowStartMs

        fun lineNumbers(
            target: Canvas,
            index: Int,
            top: Float,
            alpha: Int,
            atMs: Float? = null,
        ) {
            plainPaint.typeface = Typeface.MONOSPACE
            plainPaint.textSize = codeSize * 0.82f
            plainPaint.isFakeBoldText = false
            plainPaint.textAlign = Paint.Align.RIGHT
            plainPaint.color = ColorUtils.setAlphaComponent(0xFF697098.toInt(), alpha)
            val rowGroups = codeRowGroups.getOrElse(index) { emptyList() }
            val rowAtoms = codeAtoms.getOrElse(index) { emptyList() }
            codeRowNumbers.getOrElse(index) { emptyList() }
                .forEachIndexed { rowIndex, number ->
                    if (number <= 0) return@forEachIndexed
                    val rowStartMs = rowGroups.getOrNull(rowIndex)
                        ?.firstOrNull()
                        ?.let { rowAtoms.getOrNull(it)?.word?.startMs }
                    if (atMs != null && rowStartMs != null &&
                        atMs < rowStartMs
                    ) {
                        return@forEachIndexed
                    }
                    target.drawText(
                        number.toString(),
                        codeX - unit * 0.016f,
                        top + rowIndex * lyricRowH + codeSize * 0.82f,
                        plainPaint,
                    )
                }
            plainPaint.textAlign = Paint.Align.LEFT
            plainPaint.typeface = face
        }

        when (layer) {
            Layer.CHROME -> {
            }
            Layer.NEIGHBOURS -> {
                val still = positionMs == null
                if (codeNeighboursLayer == null ||
                    codeNeighboursActive != active ||
                    codeNeighboursStill != still ||
                    codeNeighboursBand != bandVisible
                ) {
                    val bitmap = codeNeighboursLayer
                        ?: Bitmap.createBitmap(
                            if (preview) {
                                (width * 2 * CODE_PREVIEW_NEIGHBOUR_SCALE)
                                    .roundToInt().coerceAtLeast(1)
                            } else {
                                width * 2
                            },
                            if (preview) {
                                (height * CODE_PREVIEW_NEIGHBOUR_SCALE)
                                    .roundToInt().coerceAtLeast(1)
                            } else {
                                height
                            },
                            Bitmap.Config.ARGB_8888,
                        ).also { codeNeighboursLayer = it }
                    val target = Canvas(bitmap)
                    target.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    target.save()
                    if (preview) {
                        target.scale(
                            CODE_PREVIEW_NEIGHBOUR_SCALE,
                            CODE_PREVIEW_NEIGHBOUR_SCALE,
                        )
                    }
                    target.clipRect(
                        panel.left + 2f, codeSurfaceTop,
                        width * 2f, codeAreaBottom,
                    )
                    shapePaint.style = Paint.Style.FILL
                    if (bandVisible) {
                        shapePaint.color = 0xCC161B22.toInt()
                        target.drawRect(
                            panel.left + 2f, lyricRowTop - codeSize * 0.16f,
                            width * 2f, lyricRowTop + lyricRowH - codeSize * 0.10f,
                            shapePaint,
                        )
                        shapePaint.color = codeTokenColor(
                            language, CodeTokenKind.FUNCTION,
                        )
                        target.drawRect(
                            panel.left + 2f, lyricRowTop - codeSize * 0.16f,
                            panel.left + 2f + (unit * 0.004f).coerceAtLeast(2f),
                            lyricRowTop + lyricRowH - codeSize * 0.10f,
                            shapePaint,
                        )
                    }
                    val indentW = codeIndentWidth(codeSize)
                    val guideW = (unit * 0.0016f).coerceAtLeast(1f)
                    shapePaint.color = 0xFF21262D.toInt()
                    target.drawRect(
                        codeX - unit * 0.008f, codeSurfaceTop,
                        codeX - unit * 0.008f + guideW, codeAreaBottom, shapePaint,
                    )
                    shapePaint.color = ColorUtils.setAlphaComponent(
                        0xFF8B949E.toInt(), 30,
                    )
                    target.drawRect(
                        codeX + indentW * 0.5f, codeSurfaceTop,
                        codeX + indentW * 0.5f + guideW, codeAreaBottom, shapePaint,
                    )
                    shapePaint.color = ColorUtils.setAlphaComponent(
                        0xFF8B949E.toInt(), 16,
                    )
                    target.drawRect(
                        codeX + indentW * 1.5f, codeSurfaceTop,
                        codeX + indentW * 1.5f + guideW, codeAreaBottom, shapePaint,
                    )
                    shapePaint.color = ColorUtils.setAlphaComponent(
                        0xFF8B949E.toInt(), 10,
                    )
                    target.drawRect(
                        codeX + indentW * 2.5f, codeSurfaceTop,
                        codeX + indentW * 2.5f + guideW, codeAreaBottom, shapePaint,
                    )
                    if (bandVisible && codeIndentLevel(language, active) > 0) {
                        shapePaint.color = ColorUtils.setAlphaComponent(
                            codeTokenColor(language, CodeTokenKind.FUNCTION), 110,
                        )
                        val guideX = codeX + indentW *
                            (codeIndentLevel(language, active) - 0.5f)
                        target.drawRect(
                            guideX, lyricRowTop - codeSize * 0.16f,
                            guideX + guideW,
                            lyricRowTop + lyricRowH - codeSize * 0.10f, shapePaint,
                        )
                    }
                    var top = windowTop
                    for (index in windowStart until windowEnd) {
                        if (index != active) {
                            val distance = abs(index - active)
                            val alphaScale = when (distance) {
                                1 -> 0.58f
                                2 -> 0.44f
                                3 -> 0.34f
                                4 -> 0.26f
                                else -> 0.20f
                            }
                            val blurRadius = if (preview) {
                                0f
                            } else {
                                codeSize * when (distance) {
                                    1 -> 0.030f
                                    2 -> 0.055f
                                    3 -> 0.080f
                                    else -> 0.105f
                                }
                            }
                            lineNumbers(
                                target, index, top,
                                (alphaScale * 255).roundToInt(),
                            )
                            drawLineRows(
                                target, index,
                                codeRows.getOrElse(index) { emptyList() },
                                codeSize,
                                centreX = width / 2f, bottomY = top,
                                positionMs = null, alphaScale = alphaScale,
                                anchorBottom = false,
                                colourOverride = Color.WHITE,
                                leftX = codeLineLeftX(index),
                                motionOverride = LyricMotionStyle.CodeEditor,
                                mono = true, forceReveal = true,
                                codeAtoms = codeAtoms.getOrElse(index) { emptyList() },
                                codeBlurRadius = blurRadius,
                                codeCaretOverlay = false,
                            )
                        }
                        top += codeLineHeight(index) + gap
                    }
                    target.restore()
                    codeNeighboursActive = active
                    codeNeighboursStill = still
                    codeNeighboursBand = bandVisible
                }
            }
            Layer.DYNAMIC -> {
                // The flexible shot's effect channels for this frame,
                // read once here; staging and camera read the same
                // deterministic shot, so preview and export agree.
                val shot = if (
                    options.codeCamera == LyricCodeCamera.FLEXIBLE &&
                    positionMs != null
                ) {
                    flexShot(active, positionMs).first
                } else {
                    null
                }
                withCodeStaging(canvas, panel, active, positionMs) {
                    canvas.save()
                    canvas.clipRect(
                        -width * 2f, codeSurfaceTop,
                        width * 3f, codeAreaBottom,
                    )
                    val cameraMatrix = codeCameraMatrix(
                        active, activeTop, activeH, positionMs, revealMs,
                    )
                    canvas.concat(cameraMatrix)
                    fun drawNeighbours() {
                        val focus = shot?.focus ?: 0f
                        if (focus > 0f) {
                            bitmapPaint.alpha =
                                (255f - 90f * focus).roundToInt()
                                    .coerceIn(0, 255)
                        }
                        val warp = if (
                            options.codeCamera == LyricCodeCamera.DOLLY_ZOOM
                        ) {
                            val span = codeSpanProgress(active, positionMs)
                            val bell = sin(span * 3.1415927f)
                            1f + 0.38f * bell * bell
                        } else {
                            1f
                        }
                        if (warp != 1f) {
                            canvas.save()
                            canvas.scale(
                                warp, warp,
                                width / 2f, lyricRowTop + lyricRowH / 2f,
                            )
                        }
                        codeNeighboursLayer?.let {
                            if (preview) {
                                canvas.save()
                                val inverse = 1f / CODE_PREVIEW_NEIGHBOUR_SCALE
                                canvas.scale(inverse, inverse)
                                canvas.drawBitmap(it, 0f, 0f, bitmapPaint)
                                canvas.restore()
                            } else {
                                canvas.drawBitmap(it, 0f, 0f, bitmapPaint)
                            }
                        }
                        bitmapPaint.alpha = 255
                        if (warp != 1f) canvas.restore()
                    }
                    fun drawActiveLine() {
                        val soft = -(shot?.focus ?: 0f)
                        val blur = if (soft > 0f) {
                            soft * codeSize * 0.10f
                        } else {
                            0f
                        }
                        drawLineRows(
                            canvas, active,
                            codeRows.getOrElse(active) { emptyList() },
                            codeSize,
                            centreX = width / 2f, bottomY = activeTop,
                            positionMs = revealMs, alphaScale = 1f,
                            anchorBottom = false, colourOverride = Color.WHITE,
                            leftX = codeLineLeftX(active),
                            motionOverride = activeMotion,
                            mono = true,
                            codeAtoms = codeAtoms.getOrElse(active) { emptyList() },
                            codeBlurRadius = if (blur < codeSize * 0.02f) {
                                0f
                            } else {
                                blur
                            },
                        )
                    }
                    fun drawContent() {
                        drawNeighbours()
                        val flipY = lyricRowTop + lyricRowH + codeSize * 0.16f
                        val reflectBottom =
                            min(codeAreaBottom, flipY + lyricRowH * 0.5f)
                        // The reflection is a faint alpha-0.13 echo;
                        // in the preview it cost a second full
                        // active-line draw every frame, so the preview
                        // skips it and the export keeps it.
                        if (!preview && reflectBottom > flipY + codeSize * 0.2f) {
                            canvas.save()
                            canvas.clipRect(
                                -width * 2f, flipY,
                                width * 3f, reflectBottom,
                            )
                            canvas.translate(0f, 2f * flipY)
                            canvas.scale(1f, -1f)
                            drawLineRows(
                                canvas, active,
                                codeRows.getOrElse(active) { emptyList() },
                                codeSize,
                                centreX = width / 2f, bottomY = activeTop,
                                positionMs = revealMs, alphaScale = 0.13f,
                                anchorBottom = false,
                                colourOverride = Color.WHITE,
                                leftX = codeLineLeftX(active),
                                motionOverride = activeMotion,
                                mono = true,
                                codeAtoms = codeAtoms.getOrElse(active) {
                                    emptyList()
                                },
                                codeBlurRadius = if (preview) {
                                    0f
                                } else {
                                    codeSize * 0.055f
                                },
                                codeCaretOverlay = false,
                            )
                            canvas.restore()
                            shapePaint.style = Paint.Style.FILL
                            val strips = 3
                            for (strip in 0 until strips) {
                                val stripTop = flipY +
                                    (reflectBottom - flipY) * strip / strips
                                val stripBottom = flipY +
                                    (reflectBottom - flipY) * (strip + 1) / strips
                                shapePaint.color = ColorUtils.setAlphaComponent(
                                    0xFF0B0F16.toInt(), 60 + strip * 65,
                                )
                                canvas.drawRect(
                                    -width * 2f, stripTop,
                                    width * 3f, stripBottom, shapePaint,
                                )
                            }
                        }
                        lineNumbers(canvas, active, activeTop, 255, revealMs)
                        if (revealMs == null || active > 0 ||
                            openingStartMs == null ||
                            revealMs >= openingStartMs
                        ) {
                            shapePaint.style = Paint.Style.FILL
                            shapePaint.color = 0xFF697098.toInt()
                            val foldX = panel.left + codePad * 0.55f
                            val foldY = lyricRowTop + codeSize * 0.42f
                            val foldHalf = codeSize * 0.14f
                            scratchPath.reset()
                            scratchPath.moveTo(
                                foldX - foldHalf, foldY - foldHalf * 0.7f,
                            )
                            scratchPath.lineTo(
                                foldX + foldHalf, foldY - foldHalf * 0.7f,
                            )
                            scratchPath.lineTo(foldX, foldY + foldHalf * 0.8f)
                            scratchPath.close()
                            canvas.drawPath(scratchPath, shapePaint)
                        }
                        drawActiveLine()
                        drawCodeWavyUnderline(canvas, active, activeTop)
                        drawCodeAutocomplete(canvas, active, revealMs)
                    }
                    val split = shot?.split ?: 0f
                    if (split > 0.01f) {
                        codeScratchPoint[0] = width / 2f
                        codeScratchPoint[1] = lyricRowTop
                        val seamX = if (
                            cameraMatrix.invert(codeScratchMatrix)
                        ) {
                            codeScratchMatrix.mapPoints(codeScratchPoint)
                            codeScratchPoint[0]
                        } else {
                            width / 2f
                        }
                        val shear = split * codeSize * 0.6f
                        canvas.save()
                        canvas.clipRect(
                            -width * 2f, codeSurfaceTop,
                            seamX, codeAreaBottom,
                        )
                        canvas.translate(0f, -shear)
                        drawContent()
                        canvas.restore()
                        canvas.save()
                        canvas.clipRect(
                            seamX, codeSurfaceTop,
                            width * 3f, codeAreaBottom,
                        )
                        canvas.translate(0f, shear)
                        drawContent()
                        canvas.restore()
                        shapePaint.style = Paint.Style.FILL
                        shapePaint.color = ColorUtils.setAlphaComponent(
                            Color.WHITE, (110f * split).roundToInt(),
                        )
                        val seamW = (codeSize * 0.05f).coerceAtLeast(1.5f)
                        canvas.drawRect(
                            seamX - seamW / 2f, codeSurfaceTop,
                            seamX + seamW / 2f, codeAreaBottom, shapePaint,
                        )
                    } else {
                        drawContent()
                    }
                    canvas.restore()
                    drawFlexOverlays(canvas, shot)
                }
                withCodeStaging(canvas, panel, active, positionMs) {
                    drawCodeStatusBar(canvas)
                    drawCodeStatusPosition(canvas, active, positionMs)
                }
                if (!previewLite) {
                    drawCodeHeaderPill(canvas, positionMs)
                    drawFooter(canvas)
                }
            }
        }
    }

    /** One flexible-camera shot state: scale, drift in code-size units. */
    private data class FlexShot(
        val scale: Float,
        val driftX: Float,
        val driftY: Float,
        val tilt: Float,
        val depth: Float,
        val crawl: Float = 0f,
        /** Rack focus pull: negative soft on the line, positive on it. */
        val focus: Float = 0f,
        /** Split-panel shear, 0 whole to 1 fully split. */
        val split: Float = 0f,
        /** Thin flip squeeze, 0 flat to 1 thinnest. */
        val flip: Float = 0f,
        /** Cylinder panel bow and edge shading, 0 flat to 1 fullest. */
        val cylinder: Float = 0f,
    )

    private val flexBounds = listOf(
        FlexShot(1.08f, 0.0f, 0.0f, 0f, 0f),
        FlexShot(1.28f, 0.6f, -0.4f, 6f, 10f),
        FlexShot(1.42f, -0.4f, 0.3f, -5f, 14f),
        FlexShot(1.18f, 0.8f, 0.2f, 8f, -10f),
        FlexShot(1.34f, -0.6f, -0.5f, -8f, -14f),
        FlexShot(1.22f, 0.3f, 0.6f, 4f, 8f),
        FlexShot(1.38f, -0.8f, 0.1f, -10f, 18f),
        FlexShot(1.15f, 0.5f, -0.6f, 7f, -12f),
        FlexShot(1.30f, -0.3f, 0.4f, -6f, 10f),
        FlexShot(1.08f, 0.0f, 0.0f, 0f, 0f),
        FlexShot(1.24f, 0.5f, -0.3f, 5f, 12f),
        FlexShot(1.36f, -0.5f, 0.4f, -7f, 16f),
        FlexShot(1.16f, 0.7f, 0.1f, 9f, -8f),
        FlexShot(1.32f, -0.7f, -0.4f, -4f, -16f),
        FlexShot(1.20f, 0.2f, 0.5f, 6f, 10f),
        FlexShot(1.40f, -0.3f, -0.2f, -9f, 18f),
        FlexShot(1.14f, 0.6f, -0.5f, 8f, -10f),
        FlexShot(1.28f, -0.6f, 0.3f, -6f, 14f),
        FlexShot(1.26f, 0.4f, -0.3f, 5f, 12f),
        FlexShot(1.18f, -0.5f, 0.4f, -6f, -10f),
        FlexShot(1.08f, 0.0f, 0.0f, 0f, 0f),
    )

    private fun lineStartMs(index: Int): Long? =
        lines.getOrNull(index)?.let { it.startMs ?: it.timing?.timeMs }

    /** The flexible shot for [active] at [positionMs]. */
    private fun flexShot(active: Int, positionMs: Float?): Pair<FlexShot, Float> {
        val bounds = flexBounds
        val pattern = ((active % 20) + 20) % 20
        val from = bounds[pattern]
        val to = bounds[pattern + 1]
        val before = bounds[(pattern + 19) % 20]
        val after = bounds[(pattern + 2) % 20]
        val start = lineStartMs(active) ?: 0L
        val prevStart = lineStartMs(active - 1)
        val nextStart = lineStartMs(active + 1)
        val words = timed.getOrElse(active) { emptyList() }
        val spanStart = lyricLineActivationMs(prevStart, start).toFloat()
        val spanEnd = if (nextStart != null) {
            lyricLineActivationMs(start, nextStart).toFloat()
        } else {
            (words.lastOrNull()?.endMs ?: start + 2_000L).toFloat()
        }
        val progress = if (positionMs == null || spanEnd <= spanStart) {
            0.35f
        } else {
            ((positionMs - spanStart) / (spanEnd - spanStart))
                .coerceIn(0f, 1f)
        }
        fun smooth(t: Float): Float {
            val c = t.coerceIn(0f, 1f)
            return c * c * (3f - 2f * c)
        }
        val base = if (pattern == 4) {
            val bellIn = sin(progress * 3.1415927f)
            progress - 0.14f * bellIn * bellIn *
                sin(progress * 6.2831855f)
        } else {
            progress
        }
        val span = (spanEnd - spanStart).coerceAtLeast(1f)
        val prevPrevStart = lineStartMs(active - 2)
        val prevSpan = if (prevStart != null && prevPrevStart != null) {
            spanStart - lyricLineActivationMs(prevPrevStart, prevStart)
        } else {
            0f
        }
        val nextNextStart = lineStartMs(active + 2)
        val nextSpan = if (nextStart != null && nextNextStart != null) {
            lyricLineActivationMs(nextStart, nextNextStart) - spanEnd
        } else {
            0f
        }
        val slopeIn = if (prevSpan > 0f) {
            (span / prevSpan).coerceIn(0.5f, 2f)
        } else {
            1f
        }
        val slopeOut = if (nextSpan > 0f) {
            (span / nextSpan).coerceIn(0.5f, 2f)
        } else {
            1f
        }
        fun chain(
            fromValue: Float,
            toValue: Float,
            beforeValue: Float,
            afterValue: Float,
        ): Float {
            val t = base
            val t2 = t * t
            val t3 = t2 * t
            val m0 = (toValue - beforeValue) / 2f * slopeIn
            val m1 = (afterValue - fromValue) / 2f * slopeOut
            return (2f * t3 - 3f * t2 + 1f) * fromValue +
                (t3 - 2f * t2 + t) * m0 +
                (-2f * t3 + 3f * t2) * toValue +
                (t3 - t2) * m1
        }
        var scale = chain(from.scale, to.scale, before.scale, after.scale)
        var driftX = chain(from.driftX, to.driftX, before.driftX, after.driftX)
        var driftY = chain(from.driftY, to.driftY, before.driftY, after.driftY)
        var tilt = chain(from.tilt, to.tilt, before.tilt, after.tilt)
        var depth = chain(from.depth, to.depth, before.depth, after.depth)
        var crawl = 0f
        var focus = 0f
        var split = 0f
        var flip = 0f
        var cylinder = 0f
        val bell = sin(progress * 3.1415927f).let { it * it }
        val wave = sin(progress * 6.2831855f) * sin(progress * 3.1415927f)
        when (pattern) {
            0 -> {
                driftX += 1.2f * bell
                driftY -= 0.9f * bell
                scale += 0.06f * bell
            }
            1 -> {
                val plateau = smooth(progress / 0.25f) *
                    (1f - smooth((progress - 0.75f) / 0.25f))
                scale += 0.38f * plateau
            }
            2 -> {
                driftX += 1.6f * wave
            }
            3 -> {
                scale += 0.30f * bell
                driftY -= 0.5f * bell
            }
            4 -> {
                scale += 0.10f * bell
            }
            5 -> {
                tilt += 14f * bell
                depth += 24f * bell
                driftX += 0.8f * wave
            }
            6 -> {
                val late = progress * progress
                scale += 0.34f * sin(late * 3.1415927f)
                    .let { it * it }
            }
            7 -> {
                driftX += 1.1f * wave
                driftY += 0.8f * sin(progress * 12.566371f) *
                    sin(progress * 3.1415927f)
            }
            8 -> {
                driftX += 1.9f * wave -
                    0.6f * sin(progress * 12.566371f) *
                    sin(progress * 3.1415927f)
                val speed = sin(progress * 6.2831855f)
                focus = -0.6f * speed * speed * bell
                scale -= 0.04f * bell
            }
            9 -> {
                val enter = smooth(progress / 0.30f)
                val exit = smooth((progress - 0.70f) / 0.30f)
                crawl = enter * (1f - exit)
                driftY += 1.5f * crawl
                scale += -0.16f * enter * (1f - exit) +
                    0.34f * smooth((progress - 0.25f) / 0.45f) *
                    (1f - exit)
            }
            10 -> {
                focus = 1.35f * bell *
                    (2f * smooth((progress - 0.20f) / 0.45f) - 1f)
                scale += 0.08f * bell
                driftY -= 0.3f * bell
            }
            11 -> {
                val dir = if (active % 2 == 0) -1f else 1f
                driftY += 1.7f * dir * bell
                scale += 0.10f * bell
                tilt += 4f * wave
            }
            12 -> {
                split = bell
                driftX += 0.4f * wave
                scale += 0.04f * bell
            }
            13 -> {
                flip = bell
                tilt += 10f * bell
                depth += 20f * bell
                driftX += 0.5f * wave
            }
            14 -> {
                val crash = smooth(progress / 0.16f) *
                    (1f - smooth((progress - 0.72f) / 0.28f))
                scale += 0.48f * crash
                driftY -= 0.35f * crash
            }
            15 -> {
                cylinder = bell
                depth += 16f * bell
                scale += 0.05f * bell
                driftX += 0.3f * wave
            }
            16 -> {
                val envelope = sin(progress * 3.1415927f)
                driftX += (0.32f * sin(progress * 12.566371f) +
                    0.18f * sin(progress * 18.849556f)) * envelope
                driftY += 0.26f *
                    (sin(progress * 18.849556f + 1.3f) - 0.9636f) *
                    envelope
                tilt += 2.5f * sin(progress * 12.566371f) * envelope
            }
            17 -> {
                val enter = smooth(progress / 0.22f)
                val exit = smooth((progress - 0.78f) / 0.22f)
                crawl = 1.45f * enter * (1f - exit)
                driftY += 2.1f * enter * (1f - exit)
                scale += -0.10f * enter * (1f - exit) +
                    0.52f * smooth((progress - 0.20f) / 0.50f) *
                    (1f - exit)
            }
            18 -> {
                driftX += 1.2f * bell
                driftY -= 0.8f * bell
                scale += 0.16f * bell
                tilt += 4f * wave
            }
            19 -> {
                val snap = smooth(progress / 0.15f) *
                    (1f - smooth((progress - 0.75f) / 0.25f))
                scale -= 0.30f * snap
                driftY += 0.45f * snap
            }
        }
        return FlexShot(
            scale, driftX, driftY, tilt, depth, crawl,
            focus, split, flip, cylinder,
        ) to progress
    }

    /** Panel-space cylinder shading over the flexible shot. */
    private fun drawFlexOverlays(canvas: Canvas, shot: FlexShot?) {
        if (shot == null || shot.cylinder <= 0.01f) return
        canvas.save()
        canvas.clipRect(
            -width * 2f, codeSurfaceTop, width * 3f, codeAreaBottom,
        )
        val dark = ColorUtils.setAlphaComponent(
            Color.BLACK, (72f * shot.cylinder).roundToInt(),
        )
        shapePaint.style = Paint.Style.FILL
        shapePaint.shader = LinearGradient(
            0f, 0f, width.toFloat(), 0f,
            intArrayOf(dark, Color.TRANSPARENT, Color.TRANSPARENT, dark),
            floatArrayOf(0f, 0.30f, 0.74f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(
            -width * 2f, codeSurfaceTop, width * 3f, codeAreaBottom,
            shapePaint,
        )
        shapePaint.shader = null
        canvas.restore()
    }

    /** Progress through [active]'s activation span. */
    private fun codeSpanProgress(active: Int, positionMs: Float?): Float {
        val start = lineStartMs(active) ?: 0L
        val prevStart = lineStartMs(active - 1)
        val nextStart = lineStartMs(active + 1)
        val spanStart = lyricLineActivationMs(prevStart, start).toFloat()
        val spanEnd = if (nextStart != null) {
            lyricLineActivationMs(start, nextStart).toFloat()
        } else {
            (timed.getOrElse(active) { emptyList() }
                .lastOrNull()?.endMs ?: start + 2_000L).toFloat()
        }
        if (positionMs == null || spanEnd <= spanStart) return 0.35f
        return ((positionMs - spanStart) / (spanEnd - spanStart))
            .coerceIn(0f, 1f)
    }

    /** Runs [draw] with the code screen staged: the depth perspective at [codeDepthPercent]. */
    private fun withCodeStaging(
        canvas: Canvas,
        panel: RectF,
        active: Int,
        positionMs: Float?,
        draw: () -> Unit,
    ) {
        var tilt = codeTiltPercent.coerceIn(-100, 100).toFloat()
        var depth = codeDepthPercent.coerceIn(-100, 100).toFloat()
        var crawl = 0f
        var flip = 0f
        var cylinder = 0f
        if (options.codeCamera == LyricCodeCamera.FLEXIBLE &&
            positionMs != null
        ) {
            val (shot, _) = flexShot(active, positionMs)
            tilt = (tilt + shot.tilt).coerceIn(-100f, 100f)
            depth = (depth + shot.depth).coerceIn(-100f, 100f)
            crawl = shot.crawl
            flip = shot.flip
            cylinder = shot.cylinder
        }
        if (options.codeCamera == LyricCodeCamera.BULLET_TIME &&
            positionMs != null
        ) {
            val span = codeSpanProgress(active, positionMs)
            val bell = sin(span * 3.1415927f).let { it * it }
            val wave = sin(span * 6.2831855f) *
                sin(span * 3.1415927f)
            tilt = (tilt + 18f * wave).coerceIn(-100f, 100f)
            depth = (depth + 26f * bell).coerceIn(-100f, 100f)
        }
        if (tilt == 0f && depth == 0f && crawl == 0f &&
            flip == 0f && cylinder == 0f
        ) {
            draw()
            return
        }
        val amount = abs(depth) / 100f
        val farX = panel.width() * 0.15f * amount
        val nearX = panel.width() * 0.030f * amount
        val farY = panel.height() * 0.085f * amount
        val nearY = panel.height() * 0.045f * amount
        codeSrcCorners[0] = panel.left; codeSrcCorners[1] = panel.top
        codeSrcCorners[2] = panel.right; codeSrcCorners[3] = panel.top
        codeSrcCorners[4] = panel.right; codeSrcCorners[5] = panel.bottom
        codeSrcCorners[6] = panel.left; codeSrcCorners[7] = panel.bottom
        if (depth >= 0f) {
            codeDstCorners[0] = panel.left - nearX
            codeDstCorners[1] = panel.top - nearY
            codeDstCorners[2] = panel.right - farX
            codeDstCorners[3] = panel.top + farY
            codeDstCorners[4] = panel.right - farX
            codeDstCorners[5] = panel.bottom - farY
            codeDstCorners[6] = panel.left - nearX
            codeDstCorners[7] = panel.bottom + nearY
        } else {
            codeDstCorners[0] = panel.left + farX
            codeDstCorners[1] = panel.top + farY
            codeDstCorners[2] = panel.right + nearX
            codeDstCorners[3] = panel.top - nearY
            codeDstCorners[4] = panel.right + nearX
            codeDstCorners[5] = panel.bottom + nearY
            codeDstCorners[6] = panel.left + farX
            codeDstCorners[7] = panel.bottom - farY
        }
        if (crawl > 0f) {
            val topInset = panel.width() * 0.16f * crawl
            val topDrop = panel.height() * 0.10f * crawl
            val footSpread = panel.width() * 0.03f * crawl
            codeDstCorners[0] += topInset
            codeDstCorners[1] += topDrop
            codeDstCorners[2] -= topInset
            codeDstCorners[3] += topDrop
            codeDstCorners[4] += footSpread
            codeDstCorners[6] -= footSpread
        }
        if (cylinder > 0f) {
            val bowX = panel.width() * 0.045f * cylinder
            val bowY = panel.height() * 0.028f * cylinder
            codeDstCorners[0] += bowX
            codeDstCorners[1] += bowY
            codeDstCorners[2] -= bowX
            codeDstCorners[3] += bowY
            codeDstCorners[4] -= bowX
            codeDstCorners[5] -= bowY
            codeDstCorners[6] += bowX
            codeDstCorners[7] -= bowY
        }
        codeStagingMatrix.reset()
        if (depth != 0f || crawl > 0f || cylinder > 0f) {
            codeStagingMatrix.setPolyToPoly(
                codeSrcCorners, 0, codeDstCorners, 0, 4,
            )
        }
        if (tilt != 0f) {
            codeStagingMatrix.preRotate(
                tilt.coerceIn(-100f, 100f) / 100f * MAX_CODE_TILT_DEGREES,
                panel.centerX(), panel.centerY(),
            )
        }
        if (flip > 0f) {
            codeStagingMatrix.postScale(
                1f - 0.26f * flip, 1f, panel.centerX(), panel.centerY(),
            )
        }
        canvas.save()
        canvas.concat(codeStagingMatrix)
        try {
            draw()
        } finally {
            canvas.restore()
        }
    }

    /** The camera inside the staged screen, deterministic from [positionMs] within the sung. */
    private fun codeCameraMatrix(
        active: Int,
        activeTop: Float,
        activeH: Float,
        positionMs: Float?,
        revealMs: Float? = null,
    ): Matrix {
        val words = timed.getOrElse(active) { emptyList() }
        val lineStart = words.firstOrNull()?.startMs ?: 0L
        val lineEnd = words.lastOrNull()?.endMs ?: 0L
        val progress = if (positionMs == null || lineEnd <= lineStart) {
            0.35f
        } else {
            ((positionMs - lineStart) / (lineEnd - lineStart))
                .coerceIn(0f, 1f)
        }
        val eased = progress * progress * (3f - 2f * progress)
        val camera = options.codeCamera
        val (shot, _) = if (
            camera == LyricCodeCamera.FLEXIBLE
        ) {
            flexShot(active, positionMs)
        } else {
            null to progress
        }
        val spanProgress = if (
            camera == LyricCodeCamera.BULLET_TIME ||
            camera == LyricCodeCamera.DOLLY_ZOOM
        ) {
            codeSpanProgress(active, positionMs)
        } else {
            progress
        }
        val spanBell = sin(spanProgress * 3.1415927f).let { it * it }
        val scale = when (camera) {
            LyricCodeCamera.HORIZONTAL -> 1f + 0.48f * progress
            LyricCodeCamera.ZOOM_CARET -> 1f + 0.78f * eased
            LyricCodeCamera.CINEMATIC -> 1f + 0.22f * eased
            LyricCodeCamera.FLEXIBLE -> shot!!.scale
            LyricCodeCamera.BULLET_TIME -> 1.24f + 0.10f * spanBell
            LyricCodeCamera.DOLLY_ZOOM -> 1.22f
        }
        val activeCentreY = activeTop +
            (codeLyricRowIndex.getOrElse(active) { 0 } + 0.5f) *
            codeSize * LINE_HEIGHT
        val caretMs = revealMs ?: positionMs
        val row = codeRows.getOrElse(active) { emptyList() }
            .getOrNull(codeLyricRowIndex.getOrElse(active) { 0 })
        val atoms = codeAtoms.getOrElse(active) { emptyList() }
        var caretX = codeLineLeftX(active)
        if (row != null && caretMs != null) {
            row.words.forEachIndexed { position, wordIndex ->
                val atom = atoms.getOrNull(wordIndex) ?: return@forEachIndexed
                val word = atom.word
                val x = codeLineLeftX(active) + row.offsets[position]
                when {
                    caretMs >= word.endMs ->
                        caretX = x + row.widths[position]
                    caretMs >= word.startMs -> {
                        val through = ((caretMs - word.startMs) /
                            (word.endMs - word.startMs).coerceAtLeast(1L))
                            .coerceIn(0f, 1f)
                        caretX = x + row.widths[position] * through
                    }
                }
            }
        } else if (row != null) {
            caretX = codeLineLeftX(active) + row.width * progress
        }
        val driftX = when (camera) {
            LyricCodeCamera.FLEXIBLE -> shot!!.driftX * codeSize
            LyricCodeCamera.CINEMATIC ->
                sin(progress * 2.1f + active * 1.7f) * codeSize * 0.55f
            LyricCodeCamera.BULLET_TIME ->
                0.9f * sin(spanProgress * 6.2831855f) *
                    sin(spanProgress * 3.1415927f) * codeSize
            else -> 0f
        }
        val caretHold = if (camera == LyricCodeCamera.ZOOM_CARET) {
            0.50f
        } else {
            0.62f
        }
        var panY = when (camera) {
            LyricCodeCamera.HORIZONTAL -> -progress * codeSize * 0.55f
            LyricCodeCamera.ZOOM_CARET -> -eased * codeSize * 0.45f
            LyricCodeCamera.CINEMATIC -> -eased * codeSize * 0.40f +
                cos(progress * 1.7f + active) * codeSize * 0.45f
            LyricCodeCamera.FLEXIBLE -> shot!!.driftY * codeSize
            LyricCodeCamera.BULLET_TIME -> -0.30f * spanBell * codeSize
            LyricCodeCamera.DOLLY_ZOOM -> -0.30f * eased * codeSize
        }
        var shotScale = scale
        var panX = minOf(0f, width * caretHold - caretX * shotScale) + driftX
        val start = lineStartMs(active)
        val prevStart = lineStartMs(active - 1)
        if (positionMs != null && active > 0 &&
            start != null && prevStart != null
        ) {
            val activation = lyricLineActivationMs(prevStart, start).toFloat()
            val elapsed = positionMs - activation
            if (elapsed >= 0f) {
                val preroll = (words.firstOrNull()?.startMs ?: start) -
                    activation
                val nextStart = lineStartMs(active + 1)
                val spanEnd = if (nextStart != null) {
                    lyricLineActivationMs(start, nextStart).toFloat()
                } else {
                    (words.lastOrNull()?.endMs ?: start + 2_000L).toFloat()
                }
                val span = spanEnd - activation
                var duration = (preroll + 140f).coerceIn(200f, 540f)
                if (span > 0f) {
                    duration = minOf(
                        duration, (span * 0.85f).coerceAtLeast(40f),
                    )
                }
                val t = (elapsed / duration).coerceIn(0f, 1f)
                if (t < 1f) {
                    val blend = -t * t * t + t * t + t
                    val bound = if (camera == LyricCodeCamera.FLEXIBLE) {
                        flexBounds[((active % 20) + 20) % 20]
                    } else {
                        null
                    }
                    val prevScale = when (camera) {
                        LyricCodeCamera.HORIZONTAL -> 1.48f
                        LyricCodeCamera.ZOOM_CARET -> 1.78f
                        LyricCodeCamera.CINEMATIC -> 1.22f
                        LyricCodeCamera.FLEXIBLE -> bound!!.scale
                        LyricCodeCamera.BULLET_TIME -> 1.24f
                        LyricCodeCamera.DOLLY_ZOOM -> 1.22f
                    }
                    if (camera != LyricCodeCamera.FLEXIBLE) {
                        shotScale = prevScale + (scale - prevScale) * blend
                        panX = minOf(
                            0f, width * caretHold - caretX * shotScale,
                        ) + driftX
                    }
                    val prevRow = codeRows.getOrElse(active - 1) {
                        emptyList()
                    }.getOrNull(codeLyricRowIndex.getOrElse(active - 1) { 0 })
                    val prevAtoms = codeAtoms.getOrElse(active - 1) {
                        emptyList()
                    }
                    var prevCaretX = codeLineLeftX(active - 1)
                    prevRow?.words?.forEachIndexed { position, wordIndex ->
                        val atom = prevAtoms.getOrNull(wordIndex)
                        if (atom != null && atom.lyricWordIndex >= 0) {
                            prevCaretX = codeLineLeftX(active - 1) +
                                prevRow.offsets[position] +
                                prevRow.widths[position]
                        }
                    }
                    val prevDriftX = when (camera) {
                        LyricCodeCamera.FLEXIBLE -> bound!!.driftX * codeSize
                        LyricCodeCamera.CINEMATIC ->
                            sin(2.1f + (active - 1) * 1.7f) *
                                codeSize * 0.55f
                        else -> 0f
                    }
                    val prevPanX = minOf(
                        0f, width * caretHold - prevCaretX * prevScale,
                    ) + prevDriftX
                    val prevPanY = when (camera) {
                        LyricCodeCamera.HORIZONTAL -> -codeSize * 0.55f
                        LyricCodeCamera.ZOOM_CARET -> -codeSize * 0.45f
                        LyricCodeCamera.CINEMATIC -> -codeSize * 0.40f +
                            cos(1.7f + (active - 1)) * codeSize * 0.45f
                        LyricCodeCamera.FLEXIBLE -> bound!!.driftY * codeSize
                        LyricCodeCamera.BULLET_TIME -> 0f
                        LyricCodeCamera.DOLLY_ZOOM -> -0.30f * codeSize
                    }
                    val shift = codeLineHeight(active - 1) +
                        codeSize * CODE_LINE_GAP +
                        (codeLyricRowIndex.getOrElse(active) { 0 } -
                            codeLyricRowIndex.getOrElse(active - 1) { 0 }) *
                        codeSize * LINE_HEIGHT
                    val openingPanY = prevPanY + shift * prevScale
                    panX = prevPanX + (panX - prevPanX) * blend
                    panY = openingPanY + (panY - openingPanY) * blend
                }
            }
        }
        codeCameraMatrix.reset()
        codeCameraMatrix.postScale(shotScale, shotScale, 0f, activeCentreY)
        codeCameraMatrix.postTranslate(panX, panY)
        return codeCameraMatrix
    }

    /** The upright header over the staged screen: sleeve, title, artist. */
    private fun drawCodeHeaderPill(canvas: Canvas, positionMs: Float?) {
        val pill = codePillRect
        val layer = codeHeaderLayer ?: Bitmap.createBitmap(
            pill.width().roundToInt().coerceAtLeast(1),
            (pill.height() + unit * 0.012f).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        ).also { bitmap ->
            val layerCanvas = Canvas(bitmap)
            layerCanvas.translate(-pill.left, -pill.top)
            drawCodeHeaderPillStill(layerCanvas)
            codeHeaderLayer = bitmap
        }
        canvas.drawBitmap(layer, pill.left, pill.top, bitmapPaint)
        plainPaint.setShadowLayer(
            unit * 0.006f, 0f, unit * 0.002f, 0x99000000.toInt(),
        )
        drawCardProgress(
            canvas, codeProgressX, codeProgressY, codeProgressWidth,
            positionMs, 0.75f, Layer.DYNAMIC, ink = Color.WHITE,
        )
        plainPaint.clearShadowLayer()
    }

    /** The header without its progress: rounded sleeve and words, no card. */
    private fun drawCodeHeaderPillStill(canvas: Canvas) {
        val pill = codePillRect
        drawCoverArtwork(
            canvas,
            pill.left + codePillPad,
            pill.top + (pill.height() - codePillArt) / 2f,
            codePillArt,
        )
        plainPaint.typeface = face
        plainPaint.textAlign = Paint.Align.LEFT
        plainPaint.setShadowLayer(
            unit * 0.006f, 0f, unit * 0.002f, 0x99000000.toInt(),
        )
        plainPaint.isFakeBoldText = true
        plainPaint.textSize = codePillTitleSize
        plainPaint.color = Color.WHITE
        canvas.drawText(
            ellipsisedCached(request.song.title, plainPaint, codeProgressWidth),
            codePillTextX, pill.top + codePillPad + codePillTitleSize,
            plainPaint,
        )
        plainPaint.isFakeBoldText = false
        plainPaint.textSize = codePillArtistSize
        plainPaint.color = ColorUtils.setAlphaComponent(Color.WHITE, 205)
        canvas.drawText(
            ellipsisedCached(request.song.artist, plainPaint, codeProgressWidth),
            codePillTextX,
            pill.top + codePillPad + codePillTitleSize +
                codePillArtistSize * 1.35f,
            plainPaint,
        )
        plainPaint.clearShadowLayer()
        val barH = (unit * 0.009f * 0.75f).coerceAtLeast(3f)
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = ColorUtils.setAlphaComponent(Color.WHITE, 77)
        scratchRect.set(
            codeProgressX, codeProgressY,
            codeProgressX + codeProgressWidth, codeProgressY + barH,
        )
        canvas.drawRoundRect(scratchRect, barH / 2f, barH / 2f, shapePaint)
    }

    /** The editor's status bar at the frame's foot. */
    private fun drawCodeStatusBar(canvas: Canvas) {
        val language = options.codeLanguage
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = 0x8C11161D.toInt()
        canvas.drawRect(
            -width * 2f, height - codeStatusH,
            width * 3f, height.toFloat(), shapePaint,
        )
        shapePaint.color = 0xFF21262D.toInt()
        val ruleH = (unit * 0.0018f).coerceAtLeast(1.5f)
        canvas.drawRect(
            -width * 2f, height - codeStatusH - ruleH,
            width * 3f, height - codeStatusH, shapePaint,
        )
        plainPaint.typeface = Typeface.MONOSPACE
        plainPaint.isFakeBoldText = false
        plainPaint.textAlign = Paint.Align.LEFT
        shapePaint.color = ColorUtils.setAlphaComponent(
            codeTokenColor(language, CodeTokenKind.FUNCTION), 210,
        )
        canvas.drawRect(
            0f, height - codeStatusH,
            (unit * 0.010f).coerceAtLeast(3f),
            height.toFloat(), shapePaint,
        )
        plainPaint.textSize = unit * 0.023f
        plainPaint.color = 0xFF8B949E.toInt()
        val statusBaseline = height - codeStatusH / 2f + unit * 0.008f
        canvas.drawText(language.label, codePad, statusBaseline, plainPaint)
        val branchX = codePad +
            plainPaint.measureText(language.label) + unit * 0.034f
        plainPaint.color = 0xFF697098.toInt()
        canvas.drawText("main*", branchX, statusBaseline, plainPaint)
        plainPaint.textAlign = Paint.Align.RIGHT
        plainPaint.color = 0xFF8B949E.toInt()
        canvas.drawText("UTF-8", width - codePad, statusBaseline, plainPaint)
        plainPaint.textAlign = Paint.Align.LEFT
        plainPaint.typeface = face
        shapePaint.style = Paint.Style.FILL
    }

    /** The caret's line and column in the status bar, as editors report it. */
    private fun drawCodeStatusPosition(
        canvas: Canvas,
        active: Int,
        positionMs: Float?,
    ) {
        var column = 1 + codeIndentLevel(options.codeLanguage, active) * 4
        for (atom in codeAtoms.getOrElse(active) { emptyList() }) {
            val word = atom.word
            val typed = when {
                positionMs == null || positionMs >= word.endMs -> 1f
                positionMs <= word.startMs -> 0f
                else -> ((positionMs - word.startMs) /
                    (word.endMs - word.startMs).coerceAtLeast(1L))
                    .coerceIn(0f, 1f)
            }
            if (typed <= 0f) break
            if (atom.segment.spaceBefore && column > 1) column += 1
            column += maxOf(
                1,
                (atom.segment.text.length * typed).roundToInt(),
            ).coerceAtMost(atom.segment.text.length)
            if (typed < 1f) break
        }
        plainPaint.typeface = Typeface.MONOSPACE
        plainPaint.textSize = unit * 0.023f
        plainPaint.isFakeBoldText = false
        plainPaint.textAlign = Paint.Align.RIGHT
        plainPaint.color = 0xFF8B949E.toInt()
        canvas.drawText(
            ("Ln " + (codeRowNumbers.getOrElse(active) { emptyList() }
                .getOrElse(codeLyricRowIndex.getOrElse(active) { 0 }) { active + 1 }) +
                ", Col $column"),
            width - codePad - unit * 0.088f,
            height - codeStatusH / 2f + unit * 0.008f,
            plainPaint,
        )
        plainPaint.textAlign = Paint.Align.LEFT
        plainPaint.typeface = face
    }

    /** The editor's red wavy underline under the sung line's lyric string. */
    private fun drawCodeWavyUnderline(canvas: Canvas, active: Int, activeTop: Float) {
        val rows = codeRows.getOrElse(active) { emptyList() }
        val atoms = codeAtoms.getOrElse(active) { emptyList() }
        if (rows.isEmpty() || atoms.isEmpty()) return
        val leftX = codeLineLeftX(active)
        val lineHeight = codeSize * LINE_HEIGHT
        shapePaint.style = Paint.Style.STROKE
        shapePaint.strokeWidth = (codeSize * 0.05f).coerceAtLeast(1.5f)
        shapePaint.strokeCap = Paint.Cap.ROUND
        shapePaint.color = ColorUtils.setAlphaComponent(0xFFE5534B.toInt(), 225)
        rows.forEachIndexed { rowIndex, row ->
            if (codeCaretRowIndex >= 0 && rowIndex > codeCaretRowIndex) {
                return@forEachIndexed
            }
            var startX = Float.NaN
            var endX = Float.NaN
            row.words.forEachIndexed { position, wordIndex ->
                val atom = atoms.getOrNull(wordIndex) ?: return@forEachIndexed
                if (atom.lyricWordIndex < 0) return@forEachIndexed
                val x = leftX + row.offsets[position]
                if (startX.isNaN()) startX = x
                endX = x + row.widths[position]
            }
            if (startX.isNaN()) return@forEachIndexed
            if (rowIndex == codeCaretRowIndex && !codeCaretX.isNaN()) {
                endX = min(endX, codeCaretX)
            }
            if (endX - startX < codeSize * 0.3f) return@forEachIndexed
            val baseline = activeTop + codeSize + rowIndex * lineHeight
            val waveY = baseline + codeSize * 0.20f
            val amplitude = codeSize * 0.045f
            val halfWave = codeSize * 0.17f
            scratchPath.reset()
            scratchPath.moveTo(startX, waveY)
            var x = startX
            var up = true
            while (x < endX) {
                val nextX = min(endX, x + halfWave)
                scratchPath.lineTo(nextX, waveY + if (up) -amplitude else amplitude)
                x = nextX
                up = !up
            }
            canvas.drawPath(scratchPath, shapePaint)
        }
        shapePaint.strokeCap = Paint.Cap.BUTT
        shapePaint.style = Paint.Style.FILL
    }

    /** The autocomplete popup hanging from the caret. */
    private fun drawCodeAutocomplete(
        canvas: Canvas,
        active: Int,
        positionMs: Float?,
    ) {
        if (positionMs == null || codeCaretX.isNaN()) return
        val next = codeAtoms.getOrElse(active) { emptyList() }
            .firstOrNull { it.lyricWordIndex >= 0 && it.word.startMs > positionMs }
            ?: return
        val suggestion = next.segment.text.trim('"')
        if (suggestion.isBlank()) return
        val panel = codePanelRect
        plainPaint.typeface = Typeface.MONOSPACE
        plainPaint.isFakeBoldText = false
        plainPaint.textAlign = Paint.Align.LEFT
        val kind = "lyric"
        plainPaint.textSize = codeSize * 0.68f
        val kindW = measureCached(plainPaint, kind)
        plainPaint.textSize = codeSize * 0.80f
        val maxSuggestionW = (panel.width() - codePad * 2 - kindW -
            codeSize * 1.7f).coerceAtLeast(codeSize)
        val shown = ellipsisedCached(suggestion, plainPaint, maxSuggestionW)
        val popupW = measureCached(plainPaint, shown) + kindW + codeSize * 1.7f
        val popupH = codeSize * 1.6f
        val x = (codeCaretX + codeSize * 0.35f).coerceIn(
            panel.left + codePad,
            maxOf(panel.left + codePad, panel.right - codePad - popupW),
        )
        var y = codeCaretY + codeSize * 0.5f
        if (y + popupH > codeAreaBottom) y = codeCaretY - codeSize * 2.3f
        y = y.coerceAtLeast(codeAreaTop + codeSize * 0.1f)
        val radius = codeSize * 0.18f
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = 0x66000000
        scratchRect.set(x, y + codeSize * 0.08f, x + popupW, y + popupH + codeSize * 0.08f)
        canvas.drawRoundRect(scratchRect, radius, radius, shapePaint)
        shapePaint.color = 0xF21C2128.toInt()
        scratchRect.set(x, y, x + popupW, y + popupH)
        canvas.drawRoundRect(scratchRect, radius, radius, shapePaint)
        shapePaint.style = Paint.Style.STROKE
        shapePaint.strokeWidth = (unit * 0.002f).coerceAtLeast(1f)
        shapePaint.color = 0xFF30363D.toInt()
        canvas.drawRoundRect(scratchRect, radius, radius, shapePaint)
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = codeTokenColor(
            options.codeLanguage, CodeTokenKind.STRING,
        )
        canvas.drawRect(
            x, y + radius * 0.6f,
            x + (codeSize * 0.09f).coerceAtLeast(2f), y + popupH - radius * 0.6f,
            shapePaint,
        )
        plainPaint.textSize = codeSize * 0.80f
        plainPaint.color = codeTokenColor(
            options.codeLanguage, CodeTokenKind.STRING,
        )
        canvas.drawText(
            shown, x + codeSize * 0.45f,
            y + popupH / 2f + codeSize * 0.28f, plainPaint,
        )
        plainPaint.textSize = codeSize * 0.68f
        plainPaint.textAlign = Paint.Align.RIGHT
        plainPaint.color = 0xFF697098.toInt()
        canvas.drawText(
            kind, x + popupW - codeSize * 0.35f,
            y + popupH / 2f + codeSize * 0.24f, plainPaint,
        )
        plainPaint.textAlign = Paint.Align.LEFT
        plainPaint.typeface = face
    }

    private fun drawFocus(
        canvas: Canvas,
        active: Int,
        positionMs: Float?,
        layer: Layer,
    ) {
        val centreY = height * 0.52f
        if (layer == Layer.DYNAMIC) {
            drawLineRows(canvas, active, focusRows.getOrElse(active) { emptyList() }, focusSize,
                centreX = width / 2f, bottomY = centreY, positionMs = positionMs,
                alphaScale = 1f, anchorBottom = false, centreBlock = true,
                colourOverride = cardInk())
            return
        }
        if (layer == Layer.CHROME) {
            drawHeader(canvas)
            val panel = scratchRect.apply {
                set(margin * 0.55f, height * 0.16f, width - margin * 0.55f, height * 0.88f)
            }
            drawCardPanel(canvas, panel)
            return
        }
        val panel = scratchRect.apply {
            set(margin * 0.55f, height * 0.16f, width - margin * 0.55f, height * 0.88f)
        }
        lines.getOrNull(active - 1)?.let {
            val neighbourBottom = centreY - focusBlockHeight(active) / 2f - unit * 0.05f
            val neighbourHeight = neighbourRows[active - 1].size *
                neighbourSize * LINE_HEIGHT
            if (neighbourBottom - neighbourHeight >= panel.top + unit * 0.03f) {
                drawLineRows(canvas, active - 1, neighbourRows[active - 1], neighbourSize,
                    centreX = width / 2f, bottomY = neighbourBottom,
                    positionMs = null, alphaScale = 0.80f, anchorBottom = true,
                    colourOverride = cardInk())
            }
        }
        lines.getOrNull(active)?.subText?.takeIf { it.isNotBlank() }?.let { sub ->
            drawCentredText(canvas, sub, unit * 0.032f,
                centreY + focusBlockHeight(active) / 2f + unit * 0.045f, alpha = 0.62f,
                colour = cardInk())
        }
        lines.getOrNull(active + 1)?.let {
            val neighbourTop = centreY + focusBlockHeight(active) / 2f + unit * 0.11f
            val neighbourHeight = neighbourRows[active + 1].size *
                neighbourSize * LINE_HEIGHT
            if (neighbourTop + neighbourHeight <= panel.bottom - unit * 0.03f) {
                drawLineRows(canvas, active + 1, neighbourRows[active + 1], neighbourSize,
                    centreX = width / 2f, bottomY = neighbourTop,
                    positionMs = null, alphaScale = 0.80f, anchorBottom = false,
                    colourOverride = cardInk())
            }
        }
        drawFooter(canvas)
    }

    private fun drawLyrics(
        canvas: Canvas,
        active: Int,
        positionMs: Float?,
        layer: Layer,
    ) {
        val panel = scratchRect.apply {
            set(margin * 0.55f, height * 0.14f, width - margin * 0.55f, height * 0.90f)
        }
        val windowSize = min(lines.size, LYRICS_WINDOW_LINES)
        val first = (active - windowSize / 2).coerceIn(0, (lines.size - windowSize).coerceAtLeast(0))
        val last = min(lines.size, first + windowSize)
        val gap = lyricsSize * 0.85f
        var total = gap * (last - first - 1).coerceAtLeast(0)
        for (index in first until last) {
            total += lyricsRows[index].size * lyricsSize * LINE_HEIGHT
        }
        var y = panel.centerY() - total / 2f
        if (layer == Layer.CHROME) {
            drawHeader(canvas)
            drawCardPanel(canvas, panel)
            return
        }
        canvas.save()
        canvas.clipRect(
            panel.left + unit * 0.02f, panel.top + unit * 0.02f,
            panel.right - unit * 0.02f, panel.bottom - unit * 0.02f,
        )
        for (index in first until last) {
            val blockHeight = lyricsRows[index].size * lyricsSize * LINE_HEIGHT
            val isActive = index == active
            if ((layer == Layer.DYNAMIC) == isActive) {
                val distance = kotlin.math.abs(index - active)
                val alpha = when {
                    positionMs == null -> 1f
                    isActive -> 1f
                    distance == 1 -> 0.86f
                    else -> 0.70f
                }
                val at = when {
                    isActive || positionMs == null -> positionMs
                    index < active -> Float.POSITIVE_INFINITY
                    else -> Float.NEGATIVE_INFINITY
                }
                drawLineRows(canvas, index, lyricsRows[index], lyricsSize,
                    centreX = width / 2f, bottomY = y, positionMs = at,
                    alphaScale = alpha, anchorBottom = false, colourOverride = cardInk())
            }
            y += blockHeight + gap
        }
        canvas.restore()
        if (layer == Layer.NEIGHBOURS) drawFooter(canvas)
    }

    private fun drawPlayerCard(
        canvas: Canvas,
        active: Int,
        positionMs: Float?,
        layer: Layer,
    ) {
        val cardWidth = min(contentWidth, unit * 0.92f)
        val left = (width - cardWidth) / 2f
        val pad = cardWidth * 0.07f
        val titleSize = unit * 0.042f
        val artistSize = unit * 0.034f
        val lyricsBlock = cardSize * LINE_HEIGHT * 3 + cardSize * 0.7f
        val fixedHeight = pad + titleSize * 1.5f + artistSize * 1.5f +
            unit * 0.055f + lyricsBlock + pad
        val art = min(
            cardWidth - pad * 2,
            (height * 0.92f - fixedHeight).coerceAtLeast(unit * 0.20f),
        )
        val cardHeight = fixedHeight + art
        val top = ((height - cardHeight) / 2f).coerceAtLeast(height * 0.03f)
        val cardInk = cardInk()
        val barLeft = left + pad
        val barRight = left + cardWidth - pad
        val progressY = top + pad + art + titleSize * 1.35f + artistSize * 1.45f +
            unit * 0.045f
        val lyricsTop = progressY + unit * 0.075f
        if (layer == Layer.DYNAMIC) {
            val elapsed = progressElapsedMs(positionMs)
            val through = if (segmentsTotalMs > 0) {
                (elapsed / segmentsTotalMs).coerceIn(0f, 1f)
            } else {
                0f
            }
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = cardInk
            if (through > 0f) {
                scratchRect.set(
                    barLeft, progressY,
                    barLeft + (barRight - barLeft) * through,
                    progressY + unit * 0.008f,
                )
                canvas.drawRoundRect(
                    scratchRect, unit * 0.004f, unit * 0.004f, shapePaint,
                )
            }
            val timeSize = unit * 0.026f
            plainPaint.textSize = timeSize
            plainPaint.color = ColorUtils.setAlphaComponent(cardInk, 150)
            plainPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(
                formatTime(elapsed.roundToLong()), barLeft, progressY + timeSize * 1.5f, plainPaint,
            )
            drawLineRows(canvas, active, cardRows.getOrElse(active) { emptyList() }, cardSize,
                centreX = width / 2f, bottomY = lyricsTop, positionMs = positionMs,
                alphaScale = 1f, anchorBottom = false, colourOverride = cardInk)
            return
        }
        if (layer == Layer.CHROME) {
            val card = scratchRect.apply {
                set(left, top, left + cardWidth, top + cardHeight)
            }
            drawCardPanel(canvas, card, radius = unit * 0.055f)
            val artX = left + (cardWidth - art) / 2f
            drawCoverArtwork(canvas, artX, top + pad, art)
            var y = top + pad + art + titleSize * 1.35f
            drawCentredText(canvas, request.song.title, titleSize, y, alpha = 1f,
                colour = cardInk, maxWidth = cardWidth - pad * 2, bold = true)
            y += artistSize * 1.45f
            drawCentredText(canvas, request.song.artist, artistSize, y, alpha = 0.65f,
                colour = cardInk, maxWidth = cardWidth - pad * 2)
            y += unit * 0.045f
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = ColorUtils.setAlphaComponent(cardInk, 46)
            scratchRect.set(barLeft, y, barRight, y + unit * 0.008f)
            canvas.drawRoundRect(scratchRect, unit * 0.004f, unit * 0.004f, shapePaint)
            val timeSize = unit * 0.026f
            plainPaint.textSize = timeSize
            plainPaint.color = ColorUtils.setAlphaComponent(cardInk, 150)
            plainPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(formatTime(segmentsTotalMs), barRight, y + timeSize * 1.5f, plainPaint)
            plainPaint.textAlign = Paint.Align.LEFT
            return
        }
        lines.getOrNull(active + 1)?.let {
            val nextTop = lyricsTop + cardRows[active].size * cardSize * LINE_HEIGHT + cardSize * 0.55f
            val nextBottom = nextTop + cardNextRows[active + 1].size * cardSize * 0.82f * LINE_HEIGHT
            if (nextBottom > top + cardHeight - pad * 0.5f) return@let
            drawLineRows(canvas, active + 1, cardNextRows[active + 1], cardSize * 0.82f,
                centreX = width / 2f, bottomY = nextTop, positionMs = null,
                alphaScale = 0.76f, anchorBottom = false, colourOverride = cardInk)
        }
        drawFooter(canvas)
    }

    /** One song, one card filling the frame: the pressed control bar opened up. */
    private fun drawFullCard(canvas: Canvas, active: Int, positionMs: Float?, layer: Layer) {
        if (layer != Layer.CHROME) {
            if (cardStacked) {
                drawFullCardStacked(canvas, active, positionMs, layer)
            } else {
                drawFullCardColumns(canvas, active, positionMs, layer)
            }
            if (layer == Layer.NEIGHBOURS) {
                drawFooter(
                    canvas,
                    forcePill = true,
                    inkOverride = fullCardInk,
                    baselineOverride = cardRect.bottom - unit * 0.03f,
                )
            }
            return
        }
        val radius = unit * 0.07f
        shapePaint.style = Paint.Style.FILL
        when (options.cardStyle) {
            LyricVideoCardStyle.SOLID -> {
                shapePaint.color = if (darkTheme) 0xFF17171C.toInt() else 0xFFFFFFFF.toInt()
                canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
            }
            LyricVideoCardStyle.PORCELAIN -> {
                shapePaint.color = 0xFFFBFAF7.toInt()
                canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
            }
            LyricVideoCardStyle.NOIR -> {
                shapePaint.color = 0xFF0C0C0F.toInt()
                canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
            }
            LyricVideoCardStyle.FROST -> {
                shapePaint.color = 0xE6FFFFFF.toInt()
                canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
                drawGlassSheen(canvas, cardRect, radius)
            }
            LyricVideoCardStyle.SMOKE -> {
                shapePaint.color = 0xB80B0B0E.toInt()
                canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
            }
            LyricVideoCardStyle.TINTED -> {
                shapePaint.color = ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(0xFF0B0B12.toInt(), accent, 0.38f), 235,
                )
                canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
            }
            LyricVideoCardStyle.OUTLINE -> {
                shapePaint.color = if (groundBusy) 0x990B0B12.toInt() else 0x660B0B12
                canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
            }
            LyricVideoCardStyle.GLASS -> {
                shapePaint.color = if (darkTheme) 0xE60B0B12.toInt() else 0xD91A1A22.toInt()
                canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
                drawGlassSheen(canvas, cardRect, radius)
            }
        }
        shapePaint.style = Paint.Style.STROKE
        shapePaint.strokeWidth = (unit * 0.0022f).coerceAtLeast(1f)
        shapePaint.color = when (options.cardStyle) {
            LyricVideoCardStyle.PORCELAIN, LyricVideoCardStyle.FROST -> 0x33000000
            LyricVideoCardStyle.SOLID -> if (darkTheme) 0x59FFFFFF else 0x33000000
            else -> 0x59FFFFFF
        }
        canvas.drawRoundRect(cardRect, radius, radius, shapePaint)
        shapePaint.style = Paint.Style.FILL
        val grabberW = unit * 0.11f
        val grabberH = (unit * 0.011f).coerceAtLeast(3f)
        shapePaint.color = ColorUtils.setAlphaComponent(fullCardInk, 102)
        scratchRect.set(
            (width - grabberW) / 2f, cardRect.top + cardRect.height() * 0.02f,
            (width + grabberW) / 2f, cardRect.top + cardRect.height() * 0.02f + grabberH,
        )
        canvas.drawRoundRect(scratchRect, grabberH / 2f, grabberH / 2f, shapePaint)
        if (cardStacked) {
            drawFullCardStacked(canvas, active, positionMs, layer)
        } else {
            drawFullCardColumns(canvas, active, positionMs, layer)
        }
    }

    /** Tall frames: sleeve, title, scrolling words, progress, transport. */
    private fun drawFullCardStacked(canvas: Canvas, active: Int, positionMs: Float?, layer: Layer) {
        val cardH = cardRect.height()
        val scale = min(1f, height / (unit * 1.6f))
        val art = min(
            cardRect.width() - cardPad * 2,
            cardH * if (height >= width * 1.5f) 0.42f else 0.40f,
        )
        val artTop = cardRect.top + cardH * 0.045f
        if (layer == Layer.CHROME) drawCardArtwork(canvas, (width - art) / 2f, artTop, art)
        val left = cardRect.left + cardPad
        val innerW = cardRect.width() - cardPad * 2
        val titleBottom = drawCardTitle(
            canvas, left, artTop + art + cardH * 0.028f, innerW,
            titleSize = unit * 0.046f * scale, artistSize = unit * 0.036f * scale,
            draw = layer == Layer.CHROME,
        )
        val lyricsTop = titleBottom + cardH * 0.018f
        val lyricsH = cardH * if (height >= width * 1.5f) 0.215f else 0.225f
        scratchRect.set(left, lyricsTop, left + innerW, lyricsTop + lyricsH)
        drawCardLyrics(canvas, scratchRect, active, positionMs, layer)
        val progressY = lyricsTop + lyricsH + cardH * 0.022f
        drawCardProgress(canvas, left, progressY, innerW, positionMs, scale, layer)
        if (layer == Layer.CHROME) {
            drawCardControls(
                canvas, width / 2f, progressY + unit * 0.085f * scale + cardH * 0.03f,
                scale, playing = positionMs != null,
            )
        }
    }

    /** Square and wide frames: the sleeve beside the words and transport. */
    private fun drawFullCardColumns(canvas: Canvas, active: Int, positionMs: Float?, layer: Layer) {
        val areaTop = cardRect.top + cardRect.height() * 0.055f
        val areaBottom = cardRect.bottom - unit * 0.085f
        val artY = areaTop + (areaBottom - areaTop - cardArtSize) / 2f
        if (layer == Layer.CHROME) {
            drawCardArtwork(canvas, cardRect.left + cardPad, artY, cardArtSize)
        }
        val rightX = cardRect.left + cardPad + cardArtSize + unit * 0.05f
        val titleBottom = drawCardTitle(
            canvas, rightX, areaTop, cardLyricsWidth,
            titleSize = unit * 0.044f, artistSize = unit * 0.035f,
            draw = layer == Layer.CHROME,
        )
        val progressY = areaBottom - unit * 0.155f
        val lyricsTop = titleBottom + unit * 0.04f
        scratchRect.set(
            rightX, lyricsTop, rightX + cardLyricsWidth, progressY - unit * 0.05f,
        )
        drawCardLyrics(canvas, scratchRect, active, positionMs, layer)
        drawCardProgress(canvas, rightX, progressY, cardLyricsWidth, positionMs, 1f, layer)
        if (layer == Layer.CHROME) {
            drawCardControls(
                canvas, rightX + cardLyricsWidth / 2f, areaBottom - unit * 0.055f,
                1f, playing = positionMs != null,
            )
        }
    }

    /** The sleeve, lifted off the scrim by its own soft shadow. */
    private fun drawCardArtwork(canvas: Canvas, x: Float, y: Float, size: Float) {
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = 0x66000000
        scratchRect.set(x, y + unit * 0.012f, x + size, y + size + unit * 0.012f)
        canvas.drawRoundRect(scratchRect, size * 0.10f, size * 0.10f, shapePaint)
        drawCoverArtwork(canvas, x, y, size)
    }

    /** Title over artist, left aligned as a player sets them; returns the foot. */
    private fun drawCardTitle(
        canvas: Canvas,
        x: Float,
        top: Float,
        maxWidth: Float,
        titleSize: Float,
        artistSize: Float,
        draw: Boolean = true,
    ): Float {
        val artistBaseline = top + titleSize + artistSize * 1.4f
        if (!draw) return artistBaseline + artistSize * 0.35f
        plainPaint.textAlign = Paint.Align.LEFT
        plainPaint.isFakeBoldText = true
        plainPaint.textSize = titleSize
        plainPaint.color = fullCardInk
        canvas.drawText(
            ellipsisedCached(request.song.title, plainPaint, maxWidth),
            x, top + titleSize, plainPaint,
        )
        plainPaint.isFakeBoldText = false
        plainPaint.textSize = artistSize
        plainPaint.color = ColorUtils.setAlphaComponent(ink, 178)
        canvas.drawText(
            ellipsisedCached(request.song.artist, plainPaint, maxWidth),
            x, artistBaseline, plainPaint,
        )
        return artistBaseline + artistSize * 0.35f
    }

    /** The words scrolling inside the card: the sung line centred in [area] and lit word by. */
    private fun drawCardLyrics(
        canvas: Canvas,
        area: RectF,
        active: Int,
        positionMs: Float?,
        layer: Layer,
    ) {
        if (area.height() <= 0f || lines.isEmpty()) return
        val activeH = fullCardRows.getOrElse(active) { emptyList() }.size
            .coerceAtLeast(1) * fullCardSize * LINE_HEIGHT
        val activeTop = area.centerY() - activeH / 2f
        canvas.save()
        canvas.clipRect(area)
        if (layer == Layer.NEIGHBOURS) lines.getOrNull(active - 1)?.let {
            val neighbourH = fullCardNeighbourRows[active - 1].size *
                fullCardNeighbourSize * LINE_HEIGHT
            drawLineRows(
                canvas, active - 1, fullCardNeighbourRows[active - 1],
                fullCardNeighbourSize, centreX = area.centerX(),
                bottomY = activeTop - fullCardSize * 0.45f - neighbourH,
                positionMs = null, alphaScale = 0.76f, anchorBottom = false,
                colourOverride = fullCardInk,
                leftX = area.left,
            )
        }
        if (layer == Layer.DYNAMIC) drawLineRows(
            canvas, active, fullCardRows.getOrElse(active) { emptyList() },
            fullCardSize, centreX = area.centerX(), bottomY = activeTop,
            positionMs = positionMs, alphaScale = 1f, anchorBottom = false,
            colourOverride = fullCardInk,
            leftX = area.left,
        )
        if (layer == Layer.NEIGHBOURS) lines.getOrNull(active + 1)?.let {
            drawLineRows(
                canvas, active + 1, fullCardNeighbourRows[active + 1],
                fullCardNeighbourSize, centreX = area.centerX(),
                bottomY = activeTop + activeH + fullCardSize * 0.45f,
                positionMs = null, alphaScale = 0.76f, anchorBottom = false,
                colourOverride = fullCardInk,
                leftX = area.left,
            )
        }
        canvas.restore()
    }

    /** The picked stretch's progress: bar, knob, elapsed and time remaining. */
    private fun drawCardProgress(
        canvas: Canvas,
        x: Float,
        y: Float,
        barWidth: Float,
        positionMs: Float?,
        scale: Float,
        layer: Layer,
        /** The bar's ink; the code staging's bar stands on the ground. */
        ink: Int = fullCardInk,
    ) {
        val barH = (unit * 0.009f * scale).coerceAtLeast(3f)
        if (layer == Layer.NEIGHBOURS) return
        if (layer == Layer.CHROME) {
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = ColorUtils.setAlphaComponent(ink, 77)
            scratchRect.set(x, y, x + barWidth, y + barH)
            canvas.drawRoundRect(scratchRect, barH / 2f, barH / 2f, shapePaint)
            return
        }
        val elapsed = progressElapsedMs(positionMs)
        val through = if (segmentsTotalMs > 0) {
            (elapsed / segmentsTotalMs).coerceIn(0f, 1f)
        } else {
            0f
        }
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = ink
        if (through > 0f) {
            scratchRect.set(x, y, x + barWidth * through, y + barH)
            canvas.drawRoundRect(scratchRect, barH / 2f, barH / 2f, shapePaint)
        }
        canvas.drawCircle(x + barWidth * through, y + barH / 2f, unit * 0.014f * scale, shapePaint)
        val timeSize = unit * 0.026f * scale
        plainPaint.textSize = timeSize
        plainPaint.isFakeBoldText = false
        plainPaint.color = ColorUtils.setAlphaComponent(ink, 178)
        plainPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(formatTime(elapsed.roundToLong()), x, y + barH + timeSize * 1.45f, plainPaint)
        plainPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(
            "-" + formatTime((segmentsTotalMs - elapsed).roundToLong().coerceAtLeast(0L)),
            x + barWidth, y + barH + timeSize * 1.45f, plainPaint,
        )
        plainPaint.textAlign = Paint.Align.LEFT
    }

    /** Previous, play or pause, next, drawn as glyphs rather than set in type: visual only. */
    private fun drawCardControls(
        canvas: Canvas,
        centreX: Float,
        centreY: Float,
        scale: Float,
        playing: Boolean,
    ) {
        val spacing = unit * 0.17f * scale
        drawSkipGlyph(canvas, centreX - spacing, centreY, unit * 0.058f * scale, forward = false)
        drawSkipGlyph(canvas, centreX + spacing, centreY, unit * 0.058f * scale, forward = true)
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = fullCardInk
        val glyph = unit * 0.075f * scale
        if (playing) {
            val barW = glyph * 0.30f
            val gap = glyph * 0.22f
            scratchRect.set(
                centreX - gap / 2f - barW, centreY - glyph / 2f,
                centreX - gap / 2f, centreY + glyph / 2f,
            )
            canvas.drawRoundRect(scratchRect, barW * 0.35f, barW * 0.35f, shapePaint)
            scratchRect.set(
                centreX + gap / 2f, centreY - glyph / 2f,
                centreX + gap / 2f + barW, centreY + glyph / 2f,
            )
            canvas.drawRoundRect(scratchRect, barW * 0.35f, barW * 0.35f, shapePaint)
        } else {
            scratchPath.reset()
            scratchPath.moveTo(centreX - glyph * 0.36f, centreY - glyph / 2f)
            scratchPath.lineTo(centreX + glyph * 0.46f, centreY)
            scratchPath.lineTo(centreX - glyph * 0.36f, centreY + glyph / 2f)
            scratchPath.close()
            canvas.drawPath(scratchPath, shapePaint)
        }
    }

    /** A skip glyph: a bar and a triangle pointing the way it skips. */
    private fun drawSkipGlyph(
        canvas: Canvas,
        centreX: Float,
        centreY: Float,
        glyph: Float,
        forward: Boolean,
    ) {
        val direction = if (forward) 1f else -1f
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = ColorUtils.setAlphaComponent(fullCardInk, 230)
        val barW = glyph * 0.20f
        val barX = centreX + direction * glyph * 0.34f
        scratchRect.set(
            barX - barW / 2f, centreY - glyph / 2f, barX + barW / 2f, centreY + glyph / 2f,
        )
        canvas.drawRoundRect(scratchRect, barW * 0.35f, barW * 0.35f, shapePaint)
        scratchPath.reset()
        scratchPath.moveTo(centreX - direction * glyph * 0.42f, centreY - glyph / 2f)
        scratchPath.lineTo(centreX + direction * glyph * 0.16f, centreY)
        scratchPath.lineTo(centreX - direction * glyph * 0.42f, centreY + glyph / 2f)
        scratchPath.close()
        canvas.drawPath(scratchPath, shapePaint)
    }

    /** One wrapped row: word indices into the line. */
    private class Row(
        val words: List<Int>,
        val offsets: List<Float>,
        val widths: List<Float>,
        val width: Float,
    )

    private fun wrap(
        lineIndex: Int,
        size: Float,
        maxWidth: Float,
        mono: Boolean = false,
        /** Words other than the lyric's own: the generated code line. */
        wordsOverride: List<TimedWord>? = null,
        /** Whether a space stands before each word, for generated code whose brackets close. */
        spaceBefore: List<Boolean>? = null,
        /** The indent wrapped continuation rows start at, code only. */
        continuationIndent: Float = 0f,
        /** Token spacing multiplier; code breathes wider than prose. */
        spaceScale: Float = 1f,
    ): List<Row> {
        val maxWidth = maxWidth * 0.96f
        val words = wordsOverride ?: timed.getOrElse(lineIndex) { emptyList() }
        if (words.isEmpty()) return emptyList()
        if (mono) wordPaint.typeface = Typeface.MONOSPACE
        wordPaint.textSize = size
        val space = (wordPaint.measureText("x x") -
            wordPaint.measureText("xx")).coerceAtLeast(size * 0.18f) *
            spaceScale
        val rows = mutableListOf<Row>()
        var current = mutableListOf<Int>()
        var offsets = mutableListOf<Float>()
        var widths = mutableListOf<Float>()
        var x = 0f
        words.forEachIndexed { index, word ->
            val w = wordPaint.measureText(word.text)
            val spaced = spaceBefore?.getOrNull(index) ?: true
            var gapBefore = if (current.isEmpty() || !spaced) 0f else space
            if (current.isNotEmpty() && spaced && x + gapBefore + w > maxWidth) {
                rows += Row(current, offsets, widths, x)
                current = mutableListOf()
                offsets = mutableListOf()
                widths = mutableListOf()
                x = continuationIndent
                gapBefore = 0f
            }
            current += index
            offsets += x + gapBefore
            widths += w
            x += gapBefore + w
        }
        if (current.isNotEmpty()) rows += Row(current, offsets, widths, x)
        if (mono) wordPaint.typeface = face
        return rows
    }

    /** The largest size at or under [start] where every line wraps inside [width] in at most. */
    private fun fittedSize(
        start: Float,
        maxRows: Int,
        fitWindowLines: Int = 0,
        width: Float = contentWidth,
        maxBlockHeight: Float = Float.MAX_VALUE,
        mono: Boolean = false,
    ): Float {
        var size = start
        val floor = start * 0.16f
        while (size > floor) {
            val rowsPerLine = lines.indices.map { wrap(it, size, width, mono) }
            val fits = rowsPerLine.all { rows ->
                rows.size <= maxRows &&
                    rows.all { it.width <= width * 0.96f } &&
                    rows.size * size * LINE_HEIGHT <= maxBlockHeight
            }
            val heightFits = fitWindowLines <= 0 || run {
                val rows = rowsPerLine.map { it.size }
                val tallest = (0..(rows.size - fitWindowLines).coerceAtLeast(0)).maxOf { from ->
                    rows.subList(from, min(rows.size, from + fitWindowLines)).sum()
                }
                tallest * size * LINE_HEIGHT +
                    (fitWindowLines - 1).coerceAtLeast(0) * size * 0.85f <= height * 0.66f
            }
            if (fits && heightFits) return size
            size *= 0.92f
        }
        return floor
    }

    private fun focusBlockHeight(active: Int): Float =
        (focusRows.getOrElse(active) { emptyList() }.size.coerceAtLeast(1)) * focusSize * LINE_HEIGHT

    /** [lineIndex]'s rows centred on [centreX]. */
    private fun drawLineRows(
        canvas: Canvas,
        lineIndex: Int,
        rows: List<Row>,
        size: Float,
        centreX: Float,
        bottomY: Float,
        positionMs: Float?,
        alphaScale: Float,
        anchorBottom: Boolean,
        centreBlock: Boolean = false,
        colourOverride: Int? = null,
        leftX: Float? = null,
        /** The motion style for this line, or null for the options' shared choice. */
        motionOverride: LyricMotionStyle? = null,
        /** Set in monospace with syntax colours, the code editor's type. */
        mono: Boolean = false,
        /** Typed styles reveal this line whole whatever the clock says. */
        forceReveal: Boolean = false,
        /** The generated code line's atoms, parallel to its rows' indices. */
        codeAtoms: List<CodeAtom>? = null,
        /** A soft blur over the whole line, the code editor's depth of field for its neighbouring. */
        codeBlurRadius: Float = 0f,
        /** Whether this draw owns the caret: the sung code line does. */
        codeCaretOverlay: Boolean = true,
    ) {
        if (codeAtoms != null && codeCaretOverlay) {
            codeCaretX = Float.NaN
            codeCaretRowIndex = -1
        }
        if (rows.isEmpty()) return
        val motion = motionOverride ?: options.motionStyle
        val syntax = mono || motion == LyricMotionStyle.CodeEditor
        val lineHeight = size * LINE_HEIGHT
        val blockHeight = rows.size * lineHeight
        var baseline = when {
            anchorBottom -> bottomY - blockHeight + size
            centreBlock -> bottomY - blockHeight / 2f + size
            else -> bottomY + size
        }
        val words = if (codeAtoms != null) {
            codeWords.getOrElse(lineIndex) { emptyList() }
        } else {
            timed.getOrElse(lineIndex) { emptyList() }
        }
        val rowScale = if (options.motionStyle == LyricMotionStyle.CodeEditor &&
            codeAtoms == null
        ) {
            0.82f
        } else {
            1f
        }
        val drawSize = if (syntax && !mono) size * 0.82f else size
        if (syntax) wordPaint.typeface = Typeface.MONOSPACE
        wordPaint.textSize = drawSize
        val strength = effectIntensity.coerceIn(0f, 2f)
        val colour = colourOverride ?: wordInk
        val colourIsLight = ColorUtils.calculateLuminance(colour) > 0.4
        val dim = if (options.effect == LyricVideoEffect.SPOTLIGHT) {
            SPOTLIGHT_DIM_ALPHA
        } else {
            DIM_ALPHA
        }
        var lyricStart: Long? = null
        var lyricEnd: Long? = null
        codeAtoms?.forEach { atom ->
            if (atom.lyricWordIndex >= 0) {
                if (lyricStart == null) lyricStart = atom.word.startMs
                lyricEnd = atom.word.endMs
            }
        }
        val lineStart = lyricStart ?: words.firstOrNull()?.startMs ?: 0L
        val lineEnd = lyricEnd ?: words.lastOrNull()?.endMs ?: 0L
        val lineSung = positionMs != null && lineEnd > lineStart &&
            positionMs >= lineStart && positionMs < lineEnd
        val codeStart = codeAtoms?.minOfOrNull { it.word.startMs }
        val motionFloor = minOf(lineStart - 1_000L, codeStart ?: lineStart)
        val motionPosition = when {
            positionMs == null || forceReveal -> lineEnd.toFloat()
            else -> positionMs.coerceIn(
                motionFloor.toFloat(), (lineEnd + 1_000L).toFloat(),
            )
        }
        var shadowMode = -1
        fun restingShadow() {
            if (shadowMode == 0) return
            shadowMode = 0
            if (syntax) {
                wordPaint.clearShadowLayer()
                return
            }
            if (previewLite) {
                wordPaint.clearShadowLayer()
                return
            }
            wordPaint.setShadowLayer(
                size * 0.025f, 0f, size * 0.012f,
                if (colourIsLight) 0x40000000 else 0x33FFFFFF,
            )
        }
        var currentSyntaxColour: Int? = null
        fun drawWord(
            text: String,
            x: Float,
            y: Float,
            wordAlpha: Int,
            inkColour: Int = colour,
        ) {
            if (syntax) {
                currentSyntaxColour?.let { syntaxColour ->
                    wordPaint.color = syntaxColour
                    wordPaint.alpha = wordAlpha
                    canvas.drawText(text, x, y, wordPaint)
                    return
                }
                val tokens = rustTokens(text)
                if (tokens.isEmpty()) {
                    wordPaint.color = inkColour
                    wordPaint.alpha = wordAlpha
                    canvas.drawText(text, x, y, wordPaint)
                    return
                }
                for (token in tokens) {
                    wordPaint.color = rustTokenColor(token.kind)
                    wordPaint.alpha = wordAlpha
                    canvas.drawText(
                        text.substring(token.start, token.end),
                        x + measureCached(wordPaint, text.substring(0, token.start)),
                        y, wordPaint,
                    )
                }
                return
            }
            wordPaint.color = inkColour
            wordPaint.alpha = wordAlpha
            canvas.drawText(text, x, y, wordPaint)
        }
        var caretX = Float.NaN
        var caretY = 0f
        rows.forEachIndexed { rowIndex, row ->
            val startX = leftX ?: (centreX - row.width * rowScale / 2f)
            row.words.forEachIndexed { position, wordIndex ->
                val word = words[wordIndex]
                val atom = codeAtoms?.getOrNull(wordIndex)
                val scaffold = atom != null && atom.lyricWordIndex < 0
                var alpha = 1f
                var rise = 0f
                if (!scaffold && positionMs != null &&
                    !(word.startMs == 0L && word.endMs == 0L)
                ) {
                    when {
                        positionMs < word.startMs -> alpha = dim
                        positionMs >= word.endMs -> alpha =
                            if (options.effect == LyricVideoEffect.SPOTLIGHT) 0.62f else 1f
                        else -> {
                            val span = (word.endMs - word.startMs).coerceAtLeast(1L)
                            val through = ((positionMs - word.startMs) / span)
                                .coerceIn(0f, 1f)
                            val easedThrough = ((positionMs - word.startMs) /
                                span.coerceIn(150L, 250L)).coerceIn(0f, 1f)
                            val eased = easedThrough * easedThrough *
                                (3f - 2f * easedThrough)
                            alpha = dim + (1f - dim) * eased
                            rise = when (options.effect) {
                                LyricVideoEffect.GLOW -> sin(through * Math.PI.toFloat())
                                LyricVideoEffect.RISE -> -(1f - eased) * 2.2f
                                else -> 0f
                            }
                        }
                    }
                }
                if (codeAtoms != null && motion.isReveal) alpha = 1f
                val x = startX + row.offsets[position] * rowScale
                val wordWidth = row.widths[position] * rowScale
                var y = baseline - rise * size * 0.05f * strength
                if (!scaffold && options.effect == LyricVideoEffect.WAVE && lineSung) {
                    y += sin(positionMs!! / 170f + wordIndex * 0.85f) *
                        size * 0.055f * strength
                }
                val singing = positionMs != null && word.endMs > word.startMs &&
                    positionMs >= word.startMs && positionMs < word.endMs
                val through = if (singing) {
                    ((positionMs!! - word.startMs) /
                        (word.endMs - word.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val motionWordIndex = atom?.lyricWordIndex?.takeIf { it >= 0 }
                    ?: wordIndex
                val sample = if (scaffold &&
                    (!motion.isReveal || forceReveal || positionMs == null)
                ) {
                    LyricMotionSample()
                } else {
                    sampleLyricMotion(
                        motion, motionWordIndex, word.startMs, word.endMs,
                        lineStart, lineEnd, motionPosition, strength,
                        wordCharCount = word.text.length,
                    )
                }
                currentSyntaxColour = atom?.let {
                    if (!scaffold && sample.colorArgb != null) {
                        sample.colorArgb
                    } else {
                        codeTokenColor(options.codeLanguage, it.segment.kind)
                    }
                }
                val reveal = if (forceReveal || positionMs == null) {
                    1f
                } else {
                    sample.reveal
                }
                if (motion.isReveal && reveal <= 0f) {
                    return@forEachIndexed
                }
                if ((motion.isReveal || codeAtoms != null) &&
                    codeCaretOverlay && !forceReveal && positionMs != null
                ) {
                    when {
                        singing -> {
                            val chars = (floor(through * word.text.length).toInt() + 1)
                                .coerceAtMost(word.text.length)
                            caretX = x + wordWidth *
                                (chars / word.text.length.coerceAtLeast(1))
                            caretY = y
                            codeCaretRowIndex = rowIndex
                        }
                        positionMs >= word.endMs &&
                            (words.getOrNull(wordIndex + 1)?.startMs
                                ?: Long.MAX_VALUE) > positionMs &&
                            positionMs < lineEnd + 600L -> {
                            caretX = x + wordWidth
                            caretY = y
                            codeCaretRowIndex = rowIndex
                        }
                    }
                }
                wordPaint.isFakeBoldText = fakeBold || singing
                when {
                    !scaffold && singing && options.effect == LyricVideoEffect.GLOW -> {
                        shadowMode = 1
                        wordPaint.setShadowLayer(size * 0.16f * strength, 0f, 0f,
                            ColorUtils.setAlphaComponent(
                                colour,
                                (175f * strength).roundToInt().coerceIn(0, 255),
                            ))
                    }
                    !scaffold && singing && options.effect == LyricVideoEffect.SHIMMER -> {
                        shadowMode = 2
                        val sheen = 0.5f + 0.5f * sin(positionMs!! / 90f + wordIndex)
                        wordPaint.setShadowLayer(
                            size * (0.08f + 0.09f * sheen) * strength, 0f, 0f,
                            ColorUtils.setAlphaComponent(
                                colour,
                                ((110f + 90f * sheen) * strength).roundToInt()
                                    .coerceIn(0, 255),
                            ),
                        )
                    }
                    else -> restingShadow()
                }
                val motionAlpha = if (motion == LyricMotionStyle.Blur) {
                    sample.alpha
                } else {
                    alpha * sample.alpha
                }
                val wordAlpha = (motionAlpha * alphaScale * 255).roundToInt()
                    .coerceIn(0, 255)
                val inkColour = sample.colorArgb ?: colour
                // The blur style's unsung tail, blurred in the paint
                // itself; the radius is capped, because a mask filter
                // over a whole line at export size is the one motion
                // cost that is not a handful of multiplies.
                wordPaint.maskFilter = when {
                    sample.blurEm > 0.001f -> blurFilterFor(
                        (drawSize * sample.blurEm).coerceIn(
                            1f,
                            drawSize * if (previewLite) 0.07f else 0.12f,
                        ),
                    )
                    codeBlurRadius > 0.001f -> blurFilterFor(
                        codeBlurRadius.coerceIn(1f, drawSize * 0.16f),
                    )
                    else -> null
                }
                canvas.save()
                val pivotX = x + wordWidth / 2f
                val pivotY = y - drawSize * 0.35f
                canvas.translate(sample.dxEm * drawSize, sample.dyEm * drawSize)
                if (sample.rotationDeg != 0f) {
                    canvas.rotate(sample.rotationDeg, pivotX, pivotY)
                }
                if (sample.scaleX != 1f || sample.scaleY != 1f) {
                    canvas.scale(sample.scaleX, sample.scaleY, pivotX, pivotY)
                }
                if (motion.isReveal && reveal < 1f) {
                    val chars = floor(reveal * word.text.length)
                    val shown = chars / word.text.length.coerceAtLeast(1)
                    canvas.clipRect(
                        x - drawSize * 0.04f, y - drawSize * 1.15f,
                        x + wordWidth * shown, y + drawSize * 0.35f,
                    )
                }
                if (!scaffold && sample.glitch > 0.001f && singing) {
                    val split = drawSize * 0.055f * sample.glitch
                    val ghostAlpha = (wordAlpha * 0.55f).roundToInt()
                        .coerceIn(0, 255)
                    wordPaint.color = 0xFFFF3B5C.toInt()
                    wordPaint.alpha = ghostAlpha
                    canvas.drawText(word.text, x - split, y, wordPaint)
                    wordPaint.color = 0xFF2DD4FF.toInt()
                    canvas.drawText(word.text, x + split, y, wordPaint)
                }
                when {
                    !scaffold && motion == LyricMotionStyle.SplitLetters && singing -> {
                        var charX = x
                        word.text.forEachIndexed { charIndex, char ->
                            val piece = char.toString()
                            val charWidth = measureCached(wordPaint, piece)
                            val charSample = sampleLyricMotionChar(
                                motion, wordIndex, charIndex,
                                word.text.length.coerceAtLeast(1),
                                word.startMs, word.endMs,
                                motionPosition, strength,
                            )
                            canvas.save()
                            canvas.translate(
                                charSample.dxEm * drawSize,
                                charSample.dyEm * drawSize,
                            )
                            canvas.scale(
                                charSample.scaleX, charSample.scaleY,
                                charX + charWidth / 2f, pivotY,
                            )
                            drawWord(
                                piece, charX, y,
                                (wordAlpha * charSample.alpha).roundToInt()
                                    .coerceIn(0, 255),
                                inkColour,
                            )
                            canvas.restore()
                            charX += charWidth
                        }
                    }
                    !scaffold && options.effect == LyricVideoEffect.KARAOKE && singing -> {
                        drawWord(
                            word.text, x, y,
                            (DIM_ALPHA * alphaScale * 255).roundToInt()
                                .coerceIn(0, 255),
                            inkColour,
                        )
                        canvas.save()
                        val sweepAge = ((positionMs!! - word.startMs) / 200f)
                            .coerceIn(0f, 1f)
                        val sweep = (sweepAge * (0.5f + 0.5f * strength))
                            .coerceIn(0f, 1f)
                        canvas.clipRect(
                            x - size * 0.04f, y - size * 1.15f,
                            x + wordWidth * sweep, y + size * 0.35f,
                        )
                        drawWord(
                            word.text, x, y,
                            (alphaScale * (0.6f + 0.4f * strength)
                                .coerceAtMost(1f) * 255).roundToInt()
                                .coerceIn(0, 255),
                            inkColour,
                        )
                        canvas.restore()
                    }
                    !scaffold && options.effect == LyricVideoEffect.PULSE && singing -> {
                        val swell = 1f + 0.16f * strength *
                            sin(through * Math.PI.toFloat())
                        canvas.save()
                        canvas.scale(swell, swell, x + wordWidth / 2f, y - size * 0.35f)
                        drawWord(word.text, x, y, wordAlpha, inkColour)
                        canvas.restore()
                    }
                    !scaffold && options.effect == LyricVideoEffect.HIGHLIGHT && singing -> {
                        val padX = size * 0.10f * strength.coerceAtLeast(0.4f)
                        shapePaint.style = Paint.Style.FILL
                        shapePaint.color = ColorUtils.setAlphaComponent(
                            colour,
                            (88f * strength).roundToInt().coerceIn(0, 200),
                        )
                        scratchRect2.set(
                            x - padX, y - size * 0.92f,
                            x + wordWidth + padX, y + size * 0.30f,
                        )
                        canvas.drawRoundRect(
                            scratchRect2, size * 0.20f, size * 0.20f, shapePaint,
                        )
                        drawWord(word.text, x, y, wordAlpha, inkColour)
                    }
                    !scaffold && options.effect == LyricVideoEffect.UNDERLINE && singing -> {
                        drawWord(word.text, x, y, wordAlpha, inkColour)
                        val ruleH = (size * 0.055f * strength).coerceAtLeast(2f)
                        shapePaint.style = Paint.Style.FILL
                        shapePaint.color = ColorUtils.setAlphaComponent(
                            colour,
                            (alphaScale * 255).roundToInt().coerceIn(0, 255),
                        )
                        scratchRect2.set(
                            x, y + size * 0.16f,
                            x + wordWidth * through, y + size * 0.16f + ruleH,
                        )
                        canvas.drawRoundRect(
                            scratchRect2, ruleH / 2f, ruleH / 2f, shapePaint,
                        )
                    }
                    else -> drawWord(word.text, x, y, wordAlpha, inkColour)
                }
                if (!scaffold && sample.underline > 0.001f && singing) {
                    val ruleH = (drawSize * 0.055f * strength).coerceAtLeast(2f)
                    shapePaint.style = Paint.Style.FILL
                    shapePaint.color = ColorUtils.setAlphaComponent(
                        inkColour,
                        (alphaScale * 255).roundToInt().coerceIn(0, 255),
                    )
                    scratchRect2.set(
                        x, y + drawSize * 0.16f,
                        x + wordWidth * sample.underline,
                        y + drawSize * 0.16f + ruleH,
                    )
                    canvas.drawRoundRect(
                        scratchRect2, ruleH / 2f, ruleH / 2f, shapePaint,
                    )
                }
                if (!scaffold && motion == LyricMotionStyle.Particles && singing) {
                    // Capped, deterministic sparks off the sung word:
                    // the same field in the preview, the export and a
                    // seek back to this moment.
                    val seed = (lineStart / 1000L).toInt() + wordIndex * 131
                    shapePaint.style = Paint.Style.FILL
                    for (particle in lyricMotionParticles(seed, motionPosition - word.startMs, count = if (previewLite) 6 else 18)) {
                        shapePaint.color = ColorUtils.setAlphaComponent(
                            particle.colorArgb,
                            (particle.alpha * alphaScale * 255).roundToInt()
                                .coerceIn(0, 255),
                        )
                        canvas.drawCircle(
                            pivotX + particle.dxEm * drawSize,
                            y - drawSize * 0.65f + particle.dyEm * drawSize,
                            (particle.radiusEm * drawSize).coerceAtLeast(1.5f),
                            shapePaint,
                        )
                    }
                }
                canvas.restore()
                wordPaint.maskFilter = null
            }
            baseline += lineHeight
        }
        if (codeAtoms != null && codeCaretOverlay) {
            codeCaretX = caretX
            codeCaretY = caretY
            if (caretX.isNaN()) codeCaretRowIndex = -1
        }
        if (!caretX.isNaN() && positionMs != null) {
            val blink = (positionMs / 530f).toLong() % 2L == 0L
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = ColorUtils.setAlphaComponent(
                when {
                    codeAtoms != null -> codeTokenColor(
                        options.codeLanguage, CodeTokenKind.FUNCTION,
                    )
                    syntax -> 0xFF6EE7B7.toInt()
                    else -> colour
                },
                if (codeAtoms != null) {
                    if (blink) 205 else 46
                } else {
                    if (blink) 242 else 64
                },
            )
            val caretWidth = if (codeAtoms != null) {
                drawSize * 0.58f
            } else {
                (drawSize * 0.065f).coerceAtLeast(2f)
            }
            scratchRect2.set(
                caretX + drawSize * 0.03f, caretY - drawSize * 0.92f,
                caretX + drawSize * 0.03f + caretWidth,
                caretY + drawSize * 0.12f,
            )
            canvas.drawRect(scratchRect2, shapePaint)
        }
        wordPaint.clearShadowLayer()
        wordPaint.maskFilter = null
        wordPaint.alpha = 255
        wordPaint.isFakeBoldText = fakeBold
        if (syntax) wordPaint.typeface = face
    }


    private fun drawHeader(canvas: Canvas) {
        val artSize = unit * 0.105f
        val top = height * 0.045f
        drawCoverArtwork(canvas, margin, top, artSize)
        val titleSize = unit * 0.034f
        val artistSize = unit * 0.029f
        val textX = margin + artSize + unit * 0.03f
        val maxWidth = width - textX - margin
        plainPaint.textAlign = Paint.Align.LEFT
        plainPaint.isFakeBoldText = true
        plainPaint.textSize = titleSize
        plainPaint.color = ColorUtils.setAlphaComponent(wordInk, 255)
        plainPaint.setShadowLayer(
            titleSize * 0.14f, 0f, titleSize * 0.05f,
            if (groundDark) 0x73000000 else 0x59FFFFFF,
        )
        canvas.drawText(ellipsisedCached(request.song.title, plainPaint, maxWidth),
            textX, top + titleSize, plainPaint)
        plainPaint.isFakeBoldText = false
        plainPaint.textSize = artistSize
        plainPaint.color = ColorUtils.setAlphaComponent(wordInk, 220)
        canvas.drawText(ellipsisedCached(request.song.artist, plainPaint, maxWidth),
            textX, top + titleSize + artistSize * 1.35f, plainPaint)
        plainPaint.clearShadowLayer()
    }

    /** The LilyBloom mark, mandatory on every lyric video and large enough to read after a. */
    private fun drawFooter(
        target: Canvas,
        forcePill: Boolean = false,
        inkOverride: Int? = null,
        baselineOverride: Float? = null,
    ) {
        var canvas = target
        val footerInk = Color.WHITE
        val textSize = footerTextSize
        plainPaint.textSize = textSize
        plainPaint.isFakeBoldText = true
        plainPaint.textAlign = Paint.Align.LEFT
        val label = "LilyBloom Music"
        val textW = plainPaint.measureText(label)
        val logoW = footerLogoW
        val logoH = footerLogoH
        val gap = textSize * 0.42f
        val padX = textSize * 0.78f
        val padY = textSize * 0.48f
        val pillW = padX * 2f + logoW + gap + textW
        val pillH = logoH + padY * 2f
        val (pillLeft, pillTop) = watermarkPillOrigin(
            frameWidth = width.toFloat(),
            frameHeight = height.toFloat(),
            pillWidth = pillW,
            pillHeight = pillH,
            position = options.watermarkPosition,
            bottomCenterBottom =
                (baselineOverride ?: (height - height * 0.032f)) + padY,
        )
        val left = pillLeft + padX
        val pillBottom = pillTop + pillH
        val centreY = (pillTop + pillBottom) / 2f
        val cacheable = !forcePill && inkOverride == null &&
            baselineOverride == null
        var caching: Bitmap? = null
        if (cacheable) {
            footerLayer?.let { layer ->
                target.drawBitmap(
                    layer, footerLayerLeft, footerLayerTop, bitmapPaint,
                )
                return
            }
            caching = Bitmap.createBitmap(
                pillW.roundToInt().coerceAtLeast(1),
                pillH.roundToInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
            canvas = Canvas(caching).apply {
                translate(-pillLeft, -pillTop)
            }
            footerLayerLeft = pillLeft
            footerLayerTop = pillTop
        }
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = 0x8C0B0B12.toInt()
        scratchRect2.set(
            left - padX, pillTop,
            left + logoW + gap + textW + padX, pillBottom,
        )
        val pillRadius = scratchRect2.height() / 2f
        canvas.drawRoundRect(scratchRect2, pillRadius, pillRadius, shapePaint)
        shapePaint.style = Paint.Style.STROKE
        shapePaint.strokeWidth = (textSize * 0.045f).coerceAtLeast(1f)
        shapePaint.color = 0x40FFFFFF
        canvas.drawRoundRect(scratchRect2, pillRadius, pillRadius, shapePaint)
        shapePaint.style = Paint.Style.FILL
        footerLogo?.let { logo ->
            scratchRect.set(
                left, centreY - logoH / 2f,
                left + logoW, centreY + logoH / 2f,
            )
            canvas.drawBitmap(logo, null, scratchRect, footerLogoPaint)
        }
        plainPaint.color = ColorUtils.setAlphaComponent(footerInk, 242)
        plainPaint.clearShadowLayer()
        val metrics = plainPaint.fontMetrics
        val baseline = centreY - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(label, left + logoW + gap, baseline, plainPaint)
        plainPaint.isFakeBoldText = false
        caching?.let { layer ->
            footerLayer = layer
            target.drawBitmap(
                layer, footerLayerLeft, footerLayerTop, bitmapPaint,
            )
        }
    }

    private fun drawCentredText(
        canvas: Canvas,
        text: String,
        size: Float,
        baseline: Float,
        alpha: Float,
        colour: Int = wordInk,
        maxWidth: Float = contentWidth,
        bold: Boolean = false,
    ) {
        plainPaint.textSize = size
        plainPaint.isFakeBoldText = bold
        plainPaint.color = ColorUtils.setAlphaComponent(colour, (alpha * 255).roundToInt())
        plainPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(ellipsisedCached(text, plainPaint, maxWidth), width / 2f, baseline, plainPaint)
        plainPaint.textAlign = Paint.Align.LEFT
        plainPaint.isFakeBoldText = false
    }

    /** The card or panel the words sit in, surfaced as the chosen card style says. */
    private fun drawCardPanel(canvas: Canvas, panel: RectF, radius: Float = unit * 0.05f) {
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = 0x38000000
        scratchRect2.set(
            panel.left, panel.top + unit * 0.014f,
            panel.right, panel.bottom + unit * 0.014f,
        )
        canvas.drawRoundRect(scratchRect2, radius, radius, shapePaint)
        val translucent = options.cardStyle == LyricVideoCardStyle.GLASS ||
            options.cardStyle == LyricVideoCardStyle.TINTED ||
            options.cardStyle == LyricVideoCardStyle.OUTLINE ||
            options.cardStyle == LyricVideoCardStyle.FROST ||
            options.cardStyle == LyricVideoCardStyle.SMOKE
        if (groundBusy && translucent) {
            shapePaint.color = if (groundDark) 0x59000000 else 0x59FFFFFF
            canvas.drawRoundRect(panel, radius, radius, shapePaint)
        }
        shapePaint.color = when (options.cardStyle) {
            LyricVideoCardStyle.GLASS ->
                if (groundDark) 0x33FFFFFF else 0x59FFFFFF
            LyricVideoCardStyle.SOLID ->
                if (darkTheme) 0xFF1C1C1E.toInt() else 0xFFFFFFFF.toInt()
            LyricVideoCardStyle.PORCELAIN -> 0xFFFBFAF7.toInt()
            LyricVideoCardStyle.NOIR -> 0xFF0C0C0F.toInt()
            LyricVideoCardStyle.FROST -> 0xD9FFFFFF.toInt()
            LyricVideoCardStyle.SMOKE -> 0xA60B0B0E.toInt()
            LyricVideoCardStyle.TINTED ->
                ColorUtils.setAlphaComponent(accent, if (groundDark) 92 else 70)
            LyricVideoCardStyle.OUTLINE ->
                if (groundDark) 0x14FFFFFF else 0x14000000
        }
        canvas.drawRoundRect(panel, radius, radius, shapePaint)
        if (options.cardStyle == LyricVideoCardStyle.GLASS ||
            options.cardStyle == LyricVideoCardStyle.FROST
        ) {
            drawGlassSheen(canvas, panel, radius)
        }
        shapePaint.style = Paint.Style.STROKE
        shapePaint.strokeWidth = (unit * 0.0024f).coerceAtLeast(1f)
        shapePaint.color = when (options.cardStyle) {
            LyricVideoCardStyle.OUTLINE ->
                ColorUtils.setAlphaComponent(wordInk, 150)
            LyricVideoCardStyle.PORCELAIN, LyricVideoCardStyle.FROST -> 0x1F000000
            LyricVideoCardStyle.NOIR, LyricVideoCardStyle.SMOKE -> 0x33FFFFFF
            LyricVideoCardStyle.SOLID ->
                if (darkTheme) 0x33FFFFFF else 0x1F000000
            else -> if (groundDark) 0x66FFFFFF else 0x59FFFFFF
        }
        canvas.drawRoundRect(panel, radius, radius, shapePaint)
        shapePaint.style = Paint.Style.FILL
    }

    /** The diagonal light liquid glass catches, clipped to [panel]. */
    private fun drawGlassSheen(canvas: Canvas, panel: RectF, radius: Float) {
        canvas.save()
        scratchPath.reset()
        scratchPath.addRoundRect(panel, radius, radius, Path.Direction.CW)
        canvas.clipPath(scratchPath)
        shapePaint.shader = LinearGradient(
            panel.left, panel.top, panel.right, panel.bottom,
            intArrayOf(0x2EFFFFFF, 0x0AFFFFFF, Color.TRANSPARENT),
            floatArrayOf(0f, 0.42f, 0.72f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(panel, shapePaint)
        shapePaint.shader = null
        shapePaint.color = 0x59FFFFFF
        canvas.drawRect(
            panel.left + radius * 0.6f, panel.top,
            panel.right - radius * 0.6f, panel.top + (unit * 0.0028f).coerceAtLeast(1.5f),
            shapePaint,
        )
        canvas.restore()
    }

    /** The sleeve inside the card, centre-cropped and filtered. */
    private fun drawCoverArtwork(canvas: Canvas, x: Float, y: Float, size: Float) {
        val bounds = scratchRect2.apply { set(x, y, x + size, y + size) }
        val radius = size * 0.10f
        val cover = coverBitmap
        if (cover == null || cover.width <= 0 || cover.height <= 0) {
            shapePaint.style = Paint.Style.FILL
            shapePaint.color = ColorUtils.setAlphaComponent(accent, 200)
            canvas.drawRoundRect(bounds, radius, radius, shapePaint)
            return
        }
        val side = min(cover.width, cover.height)
        scratchSrc.set(
            (cover.width - side) / 2, (cover.height - side) / 2,
            (cover.width + side) / 2, (cover.height + side) / 2,
        )
        canvas.save()
        scratchPath.reset()
        scratchPath.addRoundRect(bounds, radius, radius, Path.Direction.CW)
        canvas.clipPath(scratchPath)
        canvas.drawBitmap(cover, scratchSrc, bounds, bitmapPaint)
        canvas.restore()
        shapePaint.style = Paint.Style.STROKE
        shapePaint.strokeWidth = (unit * 0.0018f).coerceAtLeast(1f)
        shapePaint.color = 0x2EFFFFFF
        canvas.drawRoundRect(bounds, radius, radius, shapePaint)
        shapePaint.style = Paint.Style.FILL
    }

    /** Elapsed output milliseconds at [positionMs] on the track clock. */
    private fun progressElapsedMs(positionMs: Float?): Float {
        if (positionMs == null) return 0f
        var elapsed = 0f
        for ((start, end) in segments) {
            when {
                positionMs >= end -> elapsed += (end - start).toFloat()
                positionMs > start -> return elapsed + positionMs - start
                else -> return elapsed
            }
        }
        return elapsed
    }

    private fun formatTime(ms: Long): String {
        val seconds = (ms / 1000).coerceAtLeast(0)
        if (seconds == clockCacheSecond) return clockCacheText
        clockCacheSecond = seconds
        clockCacheText = "%d:%02d".format(seconds / 60, seconds % 60)
        return clockCacheText
    }

    /** The ground outside the card. */
    private fun renderBase(): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        when (options.background) {
            LyricVideoBackground.GLASS -> {
                canvas.drawColor(tuned(palette.first(), dark = darkTheme, deep = true))
                drawPalettePools(canvas, alpha = if (darkTheme) 165 else 120)
                drawVignette(canvas)
            }
            LyricVideoBackground.DOMINANT -> {
                val dominant = tuned(palette.first(), dark = darkTheme, deep = false)
                shapePaint.shader = LinearGradient(
                    0f, 0f, 0f, height.toFloat(),
                    intArrayOf(
                        dominant,
                        ColorUtils.blendARGB(dominant, Color.BLACK, if (darkTheme) 0.34f else 0.10f),
                    ),
                    null, Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
                shapePaint.shader = null
                drawVignette(canvas)
            }
            LyricVideoBackground.CUSTOM -> {
                shapePaint.shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    intArrayOf(
                        options.customColor,
                        ColorUtils.blendARGB(options.customColor, Color.BLACK, 0.30f),
                    ),
                    null, Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
                shapePaint.shader = null
                drawVignette(canvas)
            }
            LyricVideoBackground.PLAIN -> {
                canvas.drawColor(if (darkTheme) 0xFF0B0B0D.toInt() else 0xFFF4F4F6.toInt())
                shapePaint.shader = LinearGradient(0f, height * 0.55f, 0f, height.toFloat(),
                    intArrayOf(Color.TRANSPARENT, ColorUtils.setAlphaComponent(accent, 38)),
                    null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
                shapePaint.shader = null
            }
            LyricVideoBackground.GRADIENT -> drawGradient(canvas)
            LyricVideoBackground.ARTWORK_BLUR ->
                drawArtworkGround(canvas, blur = true, mono = false)
            LyricVideoBackground.ARTWORK_SHARP ->
                drawArtworkGround(canvas, blur = false, mono = false)
            LyricVideoBackground.ARTWORK_MONO ->
                drawArtworkGround(canvas, blur = false, mono = true)
            LyricVideoBackground.CUSTOM_IMAGE -> when (options.customImageStyle) {
                LyricVideoCustomImageStyle.BLUR ->
                    drawImageGround(canvas, options.customImage, blur = true, mono = false)
                LyricVideoCustomImageStyle.SHARP ->
                    drawImageGround(canvas, options.customImage, blur = false, mono = false)
                LyricVideoCustomImageStyle.MONO ->
                    drawImageGround(canvas, options.customImage, blur = false, mono = true)
                null -> drawImageGround(canvas, null, blur = false, mono = false)
            }
            LyricVideoBackground.NOIR -> {
                canvas.drawColor(0xFF0A0A0C.toInt())
                drawPalettePools(canvas, alpha = 52)
                drawVignette(canvas)
            }
            LyricVideoBackground.PORCELAIN -> {
                canvas.drawColor(0xFFF7F5F0.toInt())
                shapePaint.shader = LinearGradient(0f, height * 0.55f, 0f, height.toFloat(),
                    intArrayOf(Color.TRANSPARENT, ColorUtils.setAlphaComponent(accent, 26)),
                    null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
                shapePaint.shader = null
            }
            LyricVideoBackground.MESH -> {
                canvas.drawColor(0xFFF2F0EB.toInt())
                val anchors = listOf(0.16f to 0.12f, 0.88f to 0.30f, 0.24f to 0.88f, 0.84f to 0.92f)
                anchors.forEachIndexed { index, (fx, fy) ->
                    val colour = tuned(palette[index % palette.size], dark = false, deep = false)
                    shapePaint.shader = RadialGradient(
                        width * fx, height * fy, unit * 0.78f,
                        intArrayOf(ColorUtils.setAlphaComponent(colour, 120), Color.TRANSPARENT),
                        null, Shader.TileMode.CLAMP,
                    )
                    canvas.drawCircle(width * fx, height * fy, unit * 0.78f, shapePaint)
                }
                shapePaint.shader = null
            }
        }
        return bitmap
    }

    /** The sleeve across the whole frame, centre-cropped to the frame's shape. */
    private fun drawArtworkGround(canvas: Canvas, blur: Boolean, mono: Boolean) =
        drawImageGround(canvas, coverBitmap, blur, mono)

    private fun drawImageGround(
        canvas: Canvas,
        image: Bitmap?,
        blur: Boolean,
        mono: Boolean,
    ) {
        val cover = image
        if (cover == null || cover.width <= 0 || cover.height <= 0) {
            val dominant = tuned(palette.first(), dark = darkTheme, deep = false)
            canvas.drawColor(dominant)
            drawPalettePools(canvas, alpha = if (darkTheme) 140 else 110)
            drawVignette(canvas)
            return
        }
        val frameAspect = width.toFloat() / height.toFloat()
        val coverAspect = cover.width.toFloat() / cover.height.toFloat()
        val src = if (coverAspect > frameAspect) {
            val cropWidth = (cover.height * frameAspect).toInt().coerceAtLeast(1)
            Rect((cover.width - cropWidth) / 2, 0, (cover.width + cropWidth) / 2, cover.height)
        } else {
            val cropHeight = (cover.width / frameAspect).toInt().coerceAtLeast(1)
            Rect(0, (cover.height - cropHeight) / 2, cover.width, (cover.height + cropHeight) / 2)
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (mono) {
            paint.colorFilter = ColorMatrixColorFilter(
                ColorMatrix().apply { setSaturation(0f) },
            )
        } else if (blur) {
            paint.colorFilter = ColorMatrixColorFilter(
                ColorMatrix().apply { setSaturation(1.18f) },
            )
        }
        scratchRect.set(0f, 0f, width.toFloat(), height.toFloat())
        if (blur) {
            val softened = smoothBlurredCrop(cover, src, width, height)
            canvas.drawBitmap(softened, null, scratchRect, paint)
            softened.recycle()
        } else {
            canvas.drawBitmap(cover, src, scratchRect, paint)
        }
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = if (blur) 0x2E000000 else 0x40000000
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
        shapePaint.shader = LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            intArrayOf(0x59000000, Color.TRANSPARENT, Color.TRANSPARENT, 0x73000000),
            floatArrayOf(0f, 0.30f, 0.68f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
        shapePaint.shader = null
    }

    /** The mean luminance of [bitmap], sampled on a grid. */
    private fun sampleLuminance(bitmap: Bitmap): Double {
        val steps = 24
        var total = 0.0
        var count = 0
        for (iy in 0 until steps) {
            val y = (bitmap.height * (iy + 0.5f) / steps).toInt()
                .coerceIn(0, bitmap.height - 1)
            for (ix in 0 until steps) {
                val x = (bitmap.width * (ix + 0.5f) / steps).toInt()
                    .coerceIn(0, bitmap.width - 1)
                total += ColorUtils.calculateLuminance(bitmap.getPixel(x, y))
                count++
            }
        }
        return if (count == 0) 0.0 else total / count
    }

    /** [colour] at a lightness that reads as a ground in the theme. */
    private fun tuned(colour: Int, dark: Boolean, deep: Boolean): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(colour, hsl)
        hsl[1] = hsl[1].coerceIn(0.28f, 0.85f)
        hsl[2] = when {
            dark && deep -> hsl[2].coerceIn(0.07f, 0.16f)
            dark -> hsl[2].coerceIn(0.14f, 0.26f)
            deep -> hsl[2].coerceIn(0.84f, 0.92f)
            else -> hsl[2].coerceIn(0.78f, 0.88f)
        }
        return ColorUtils.HSLToColor(hsl)
    }

    /** Soft pools of the palette colours, for the liquid glass ground. */
    private fun drawPalettePools(canvas: Canvas, alpha: Int) {
        val anchors = listOf(0.16f to 0.12f, 0.88f to 0.30f, 0.24f to 0.88f, 0.84f to 0.92f)
        anchors.forEachIndexed { index, (fx, fy) ->
            val colour = tuned(palette[index % palette.size], dark = darkTheme, deep = false)
            shapePaint.shader = RadialGradient(
                width * fx, height * fy, unit * 0.78f,
                intArrayOf(ColorUtils.setAlphaComponent(colour, alpha), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(width * fx, height * fy, unit * 0.78f, shapePaint)
        }
        shapePaint.shader = null
    }

    /** A gentle darkening at the foot, where the watermark sits. */
    private fun drawVignette(canvas: Canvas) {
        shapePaint.shader = LinearGradient(
            0f, height * 0.72f, 0f, height.toFloat(),
            intArrayOf(Color.TRANSPARENT, 0x38000000),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
        shapePaint.shader = null
    }

    private fun drawGradient(canvas: Canvas) {
        val colours = palette.map { colour ->
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(colour, hsl)
            hsl[2] = if (darkTheme) hsl[2].coerceIn(0.10f, 0.30f) else hsl[2].coerceIn(0.72f, 0.88f)
            ColorUtils.HSLToColor(hsl)
        }
        shapePaint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(colours[0], colours[2], colours[1]), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shapePaint)
        shapePaint.shader = null
        drawPalettePools(canvas, alpha = 130)
    }

    private companion object {
        const val LINE_HEIGHT = 1.28f
        const val DIM_ALPHA = 0.62f
        const val SPOTLIGHT_DIM_ALPHA = 0.30f
        const val LYRICS_WINDOW_LINES = 7

        /** Lyric lines the code editor window holds around the sung one. */
        const val CODE_WINDOW_LINES = 6

        /** The breath between code statements, in code sizes. */
        const val CODE_LINE_GAP = 0.42f
        const val CODE_SPACE_SCALE = 1.55f

        /** The preview neighbours layer's render scale: dim depth of field behind the sung line,
         * warped in software every frame, so it renders well under half resolution and the
         * downscale itself is its blur. The export renders it full. */
        const val CODE_PREVIEW_NEIGHBOUR_SCALE = 0.35f

        /** The code preview's frame scale; the export renders full. */
        const val CODE_PREVIEW_RENDER_SCALE = 0.8f

        /** The lily mark's own aspect: ic_lily_white is 512x440. */
        const val FOOTER_LOGO_ASPECT = 512f / 440f

        /** How far above its drawn size the watermark mark is rendered. */
        const val FOOTER_LOGO_SUPERSAMPLE = 4
    }
}

/** The face for the options at [weight], with whether bold must be faked because the. */
private fun resolveTypeface(
    context: Context,
    options: LyricVideoOptions,
): Pair<Typeface, Boolean> {
    if (options.font == LyricVideoFont.IMPORTED) {
        ImportedFonts.typefaceFor(options.importedFontPath, options.weight.cssWeight)
            ?.let { return it }
    }
    val font = BuiltInLyricFonts.firstOrNull { it.id == options.font.catalogId }
        ?: BuiltInLyricFonts.first()
    return builtInTypeface(context, font, options.weight.cssWeight)
}

/** A painter ready to draw, sleeve loaded. */
internal suspend fun lyricVideoPainter(
    context: Context,
    request: LyricsShareRequest,
    lines: List<LyricsShareLine>,
    options: LyricVideoOptions,
    darkTheme: Boolean,
    segments: List<Pair<Long, Long>>,
    cover: Bitmap? = null,
    coverLoaded: Boolean = false,
    preview: Boolean = false,
): LyricVideoPainter = withContext(Dispatchers.Default) {
    val sleeve = if (coverLoaded) cover else request.artworkUrl?.let {
        loadLyricVideoCover(context, it)
    }
    LyricVideoPainter(
        context, request, lines, options, darkTheme, sleeve, segments, preview,
        lyricsOffsetMs = AppSettings.lyricsOffsetMs.value,
    )
}

/** The sleeve for the lyric video, sharp first. */
internal suspend fun loadLyricVideoCover(context: Context, url: String): Bitmap? {
    val large = runCatching {
        val request = ImageRequest.Builder(context)
            .data(url.artworkAt(COVER_PX) ?: url)
            .size(COVER_PX)
            .allowHardware(false)
            .memoryCachePolicy(coil3.request.CachePolicy.ENABLED)
            .diskCachePolicy(coil3.request.CachePolicy.ENABLED)
            .build()
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)
            ?.image?.toBitmap()
    }.getOrNull()
    return large ?: loadBitmap(context, url, COVER_PX)
}

/** The sleeve size asked for: covers the card at 1080p and gives the full-frame grounds a. */
internal const val COVER_PX = 1600

/** [src] of [cover], softened for a [frameWidth]x[frameHeight] ground. */
private fun smoothBlurredCrop(
    cover: Bitmap,
    src: Rect,
    frameWidth: Int,
    frameHeight: Int,
): Bitmap {
    val targetWidth = (frameWidth / 4).coerceIn(160, 384)
    val targetHeight = (targetWidth.toFloat() * frameHeight / frameWidth)
        .roundToInt().coerceAtLeast(1)
    var current = Bitmap.createBitmap(cover, src.left, src.top, src.width(), src.height())
    while (current.width > targetWidth * 2 || current.height > targetHeight * 2) {
        val nextWidth = (current.width / 2).coerceAtLeast(targetWidth)
        val nextHeight = (current.height / 2).coerceAtLeast(targetHeight)
        val next = Bitmap.createScaledBitmap(current, nextWidth, nextHeight, true)
        if (current !== cover) current.recycle()
        current = next
    }
    if (current.width != targetWidth || current.height != targetHeight) {
        val next = Bitmap.createScaledBitmap(current, targetWidth, targetHeight, true)
        if (current !== cover) current.recycle()
        current = next
    }
    val radius = (targetWidth / 18).coerceIn(6, 24)
    val mutable = if (current.isMutable) {
        current
    } else {
        current.copy(Bitmap.Config.ARGB_8888, true).also {
            if (current !== cover) current.recycle()
        }
    }
    boxBlur(mutable, radius)
    return mutable
}

/** Three in-place separable box-blur passes over [bitmap] (which must be mutable). */
internal fun boxBlur(bitmap: Bitmap, radius: Int) {
    val width = bitmap.width
    val height = bitmap.height
    if (width < 2 || height < 2 || radius < 1) return
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val scratch = IntArray(width * height)
    repeat(3) {
        blurRows(pixels, scratch, width, height, radius)
        blurColumns(scratch, pixels, width, height, radius)
    }
    bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
}

private fun blurRows(
    from: IntArray,
    into: IntArray,
    width: Int,
    height: Int,
    radius: Int,
) {
    val window = radius * 2 + 1
    for (y in 0 until height) {
        val row = y * width
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val pixel = from[row + i.coerceIn(0, width - 1)]
            r += Color.red(pixel); g += Color.green(pixel); b += Color.blue(pixel)
        }
        for (x in 0 until width) {
            into[row + x] = Color.rgb(r / window, g / window, b / window)
            val leaving = from[row + (x - radius).coerceIn(0, width - 1)]
            val entering = from[row + (x + radius + 1).coerceIn(0, width - 1)]
            r += Color.red(entering) - Color.red(leaving)
            g += Color.green(entering) - Color.green(leaving)
            b += Color.blue(entering) - Color.blue(leaving)
        }
    }
}

private fun blurColumns(
    from: IntArray,
    into: IntArray,
    width: Int,
    height: Int,
    radius: Int,
) {
    val window = radius * 2 + 1
    for (x in 0 until width) {
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val pixel = from[i.coerceIn(0, height - 1) * width + x]
            r += Color.red(pixel); g += Color.green(pixel); b += Color.blue(pixel)
        }
        for (y in 0 until height) {
            into[y * width + x] = Color.rgb(r / window, g / window, b / window)
            val leaving = from[(y - radius).coerceIn(0, height - 1) * width + x]
            val entering = from[(y + radius + 1).coerceIn(0, height - 1) * width + x]
            r += Color.red(entering) - Color.red(leaving)
            g += Color.green(entering) - Color.green(leaving)
            b += Color.blue(entering) - Color.blue(leaving)
        }
    }
}
