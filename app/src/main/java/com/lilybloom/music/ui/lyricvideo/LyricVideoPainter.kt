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
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A lyric video frame, drawn on a software canvas at the export's own size.
 *
 * The same reasoning as the lyrics share card: a bitmap canvas draws
 * identically on every device from API 26 up, and the preview and the export
 * run this very painter, so what is seen in the studio is what lands in the
 * MP4. Everything that never moves (the background, the sleeve's colours) is
 * rendered once into a base picture; each frame then only lays the words over
 * it, lit word by word on the song's clock.
 *
 * Not thread-safe: it reuses its paints. One instance per thread that draws,
 * exactly like the share card painter it sits beside.
 */
internal class LyricVideoPainter(
    private val context: Context,
    private val request: LyricsShareRequest,
    /** The sung lines only, in the order they play. Gap markers never reach here. */
    unshiftedLines: List<LyricsShareLine>,
    private val options: LyricVideoOptions,
    /** Follows the app's theme, so a light-mode video is not a dark card. */
    private val darkTheme: Boolean,
    cover: Bitmap?,
    /** The stretches of the track that play, for the player card's progress. */
    initialSegments: List<Pair<Long, Long>>,
    /**
     * The studio preview rather than the export: the same painter and
     * the same timing, but the soft layers (the neighbouring code
     * lines, the sung line's reflection) are rendered at half
     * resolution without mask-filter blur. On a weak phone the
     * full-resolution perspective warp of the neighbours bitmap plus
     * a blurred reflection, redrawn in software every frame on the
     * interface thread, was the preview lag; the export, rendered
     * offline, never felt it and keeps the full treatment.
     */
    private val preview: Boolean = false,
    /** The player's lyric offset: positive delays, negative advances. */
    lyricsOffsetMs: Int = 0,
) : ShareFramePainter {

    /**
     * The sung lines on the offset timeline. Only the lyric stamps
     * move; the audio segments, progress and timer keep the song's
     * own clock, so preview and export carry the player's correction
     * without shifting the sound.
     */
    private val lines: List<LyricsShareLine> =
        shiftedLyricsShareLines(unshiftedLines, lyricsOffsetMs)

    /**
     * The code preview renders at four fifths of its 720p frame: the
     * editor staging redraws a warped neighbours layer and the typed
     * line in software every frame, and on a weak phone those pixels
     * were the remaining preview lag. Every geometry in here derives
     * from [width] and [height], so the smaller frame is the same
     * staging with fewer pixels, and the studio upscales it into the
     * preview box. The export painter is never a preview and always
     * renders the full frame.
     */
    private val renderScale: Float =
        if (preview && options.style == LyricVideoStyle.CODE_EDITOR) {
            CODE_PREVIEW_RENDER_SCALE
        } else {
            1f
        }

    override val width: Int = (options.width * renderScale).roundToInt()
    override val height: Int = (options.height * renderScale).roundToInt()

    /**
     * The effect slider's strength, live: the studio moves this on the
     * preview painter as the slider drags, so a drag repaints the sung
     * word instead of rebuilding the whole painter (base, palette and
     * every wrapped row) on every tick. The exporter builds its painter
     * from the committed options, whose value this starts at.
     */
    var effectIntensity: Float = options.effectIntensity

    /**
     * The preview while it plays: heavy per-word work (mask blur,
     * resting shadow, the full particle field) is thinned so a
     * software frame lands inside its budget on any phone. Paused
     * or scrubbing the studio clears it and the frame is full
     * quality again; the export painter never sets it.
     */
    var previewLite: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            staticActive = Int.MIN_VALUE
            codeNeighboursActive = Int.MIN_VALUE
        }

    /**
     * The code screen's lean, live like [effectIntensity]: the studio's
     * slider moves this on the preview painter while it drags, and the
     * exporter builds its painter from the committed options, so the
     * preview and the MP4 lean by the same percent. Only the code
     * screen turns; the header artwork, title and artist and the
     * watermark are drawn outside the lean and stay upright. Moving it
     * drops the cached layers, whose tilted panel it decides.
     */
    var codeTiltPercent: Int = options.codeTiltPercent
        set(value) {
            val kept = value.coerceIn(-100, 100)
            if (field == kept) return
            field = kept
            // Only the chrome carries the staging transform baked
            // in; the neighbours bitmap is transform-free and is
            // warped by the new staging when it is blitted, so a
            // slider drag never rebuilds the file around the caret.
            chromeStill = null
        }

    /**
     * The code screen's depth, live like [codeTiltPercent]: the
     * studio's slider moves this on the preview painter while it
     * drags, and the exporter builds its painter from the committed
     * options, so preview and MP4 stage by the same percent. Depth
     * and tilt both at 0 stand the full-frame editor exactly upright
     * and flat; negative depth mirrors the perspective.
     */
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

    /**
     * The playing stretches, live like [effectIntensity]: a duration
     * change re-cuts the timeline without rebuilding the painter, so
     * the studio hands the new stretches over and drops the static
     * layer (whose player-card total time they decide).
     */
    var segments: List<Pair<Long, Long>> = initialSegments
        set(value) {
            field = value
            segmentsTotalMs = value.sumOf { it.second - it.first }
            staticActive = Int.MIN_VALUE
            // The player card's total time stands in the chrome layer.
            chromeStill = null
        }

    private val unit = min(width, height).toFloat()
    private val margin = width * 0.08f
    private val contentWidth = width - margin * 2

    // The full-screen card's geometry, settled once so its wrapped rows and
    // its drawing agree. Tall frames stack sleeve over words over transport,
    // as an opened control bar does; square and wide frames put the sleeve
    // beside the words instead, so the sleeve stays large in every ratio.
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

    // The code editor's geometry, settled once so its wrapped rows and
    // its drawing agree. The editor is the frame: the panel takes the
    // full width and every bit of height below the upright glass
    // header pill to the very bottom edge, square corners, no side or
    // bottom margin and no watermark strip reserved under it (the
    // watermark pill overlays the panel's foot instead). Only the
    // panel and its code are staged in depth and lean; the header
    // pill, its timer and progress, and the watermark are drawn
    // upright over it in every ratio.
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
        // The progress row and the timer labels under it.
        codeProgressY + unit * 0.009f + unit * 0.026f * 1.45f,
    ) + codePillPad
    private val codePillRect = RectF(
        unit * 0.045f, height * 0.028f, width - unit * 0.045f, codePillBottom,
    )
    private val codeProgressX = codePillTextX
    private val codeProgressWidth =
        codePillRect.right - codePillPad - codePillTextX
    // The editor bleeds past every edge of the frame, so the depth
    // staging and lean can never pull a corner inside the frame and
    // leave the ground showing around a shrunken panel: full screen
    // means the code is the frame, top to bottom, and the glass
    // header pill floats inside it over code that runs behind it.
    private val codePanelRect = RectF(
        -width * 0.07f, -height * 0.05f,
        width * 1.07f, height * 1.05f,
    )
    private val codeStatusH = unit * 0.046f
    private val codePad = unit * 0.034f
    private val codeGutter = unit * 0.068f
    private val codeX = codePanelRect.left + codePad + codeGutter
    private val codeTextWidth = codePanelRect.right - codePad - codeX
    // No title bar and no file tab: the code runs full screen under
    // the transparent header, which is the only chrome above it.
    // The sung line anchors below the header, but the code surface
    // itself starts at the panel's bled top edge, above the frame:
    // lines already sung scroll up behind the header's artwork,
    // title, artist, progress and timer, visible through it, never
    // clipped at the header's foot as if a card still stood there.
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

    // Scratch geometry reused by every frame: render() runs on the
    // preview's frame clock and the exporter's, so it allocates nothing
    // it can keep. Each use is finished before the next begins.
    private val scratchRect = RectF()
    private val scratchRect2 = RectF()
    private val scratchSrc = Rect()
    private val scratchPath = Path()

    // The code staging's transforms, reused every frame: the staging
    // matrix (depth perspective and lean) and the camera matrix (the
    // caret-following scale and pan inside it), with the corner
    // arrays the perspective is built from.
    private val codeStagingMatrix = Matrix()
    private val codeCameraMatrix = Matrix()
    private val codeScratchMatrix = Matrix()
    private val codeScratchPoint = FloatArray(2)
    private val codeSrcCorners = FloatArray(8)
    private val codeDstCorners = FloatArray(8)

    // Where the active code line's caret stands, in panel space, as
    // the last active-line draw left it: the wavy underline stops at
    // it and the autocomplete popup hangs from it. NaN when no caret
    // is showing (the still frame, or between lines).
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

    /**
     * The footer mark, pre-rendered once at [FOOTER_LOGO_SUPERSAMPLE]
     * times its drawn size rather than on every frame.
     *
     * The source is a 512x440 line drawing whose strokes are a few
     * pixels wide; drawn straight into the pill it shrinks roughly
     * thirteenfold in the preview and ninefold at 1080p, and a single
     * bilinear step over that range samples a handful of source pixels
     * per output pixel, so the fine lines broke up into grey mush and
     * moire (burik/pecah) however correct the bounds were. Stepping
     * down by halves to a 4x supersample averages every stroke's true
     * coverage, and mipmaps carry that averaging into the final draw.
     */
    private val footerLogo: Bitmap? by lazy {
        runCatching {
            val source = BitmapFactory.decodeResource(
                context.resources,
                R.drawable.ic_lily_white,
                BitmapFactory.Options().apply {
                    // The drawable is nodpi; say so outright, so no
                    // density scaling ever reshapes the mark.
                    inScaled = false
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                },
            ) ?: return@runCatching null
            val targetW = (footerLogoW * FOOTER_LOGO_SUPERSAMPLE)
                .roundToInt().coerceAtLeast(1)
            val targetH = (footerLogoH * FOOTER_LOGO_SUPERSAMPLE)
                .roundToInt().coerceAtLeast(1)
            var current = source
            // Halve until within twice the supersampled size, then land
            // exactly on it, the same stepped downscale the blurred
            // ground uses: each filtered step averages its
            // neighbourhood, so no aliasing survives into the pill.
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

    /**
     * The ground's own luminance, sampled from the rendered base rather
     * than assumed from the theme. A picked mid-grey, a porcelain ground
     * in dark mode, a bright sleeve laid across the frame — none of those
     * follow the theme, and ink chosen by theme is how words used to melt
     * into their background. The sample is the frame's mean, so the ink
     * is whichever of white or near black contrasts more with what is
     * actually behind the words.
     */
    private val groundLuminance: Double = sampleLuminance(base)

    /**
     * Whether the ground is a picture rather than a colour: artwork
     * grounds vary under every word, so the words get an outline and the
     * panel an extra scrim, whatever the mean luminance says.
     */
    private val groundBusy: Boolean = options.background == LyricVideoBackground.ARTWORK_BLUR ||
        options.background == LyricVideoBackground.ARTWORK_SHARP ||
        options.background == LyricVideoBackground.ARTWORK_MONO

    /** Whether white words contrast more than near-black ones here. */
    private val groundDark: Boolean =
        1.05 / (groundLuminance + 0.05) >= (groundLuminance + 0.05) / 0.05

    private val wordInk: Int = if (groundDark) 0xFFF5F5F7.toInt() else 0xFF2B2B30.toInt()

    /** Ink for words inside a card of the chosen style. */
    private fun cardInk(): Int = when (options.cardStyle) {
        // Opaque surfaces carry their own ink whatever the ground is.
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

    // Type sizes per staging, shrunk on a ladder until the longest line
    // fits the rows, width and block height its staging allows, however
    // far down the ladder that takes.
    // Sizes and wrapped rows are lazy and warmed for the chosen staging
    // only (see init below): laying out all four stagings on every
    // option change was most of the cost of rebuilding this painter.
    private val focusSize by lazy {
        fittedSize(unit * 0.082f, maxRows = 4, maxBlockHeight = height * 0.34f)
    }
    private val neighbourSize by lazy { focusSize * 0.52f }
    // The lyrics staging shows a window of lines around the sung one, so
    // picking many lines never shrinks the type to nothing or spills the
    // block off the frame; the window is what the size is fitted to.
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
    // The player card's next line is drawn smaller than the sung
    // one, so it wraps at its own size: rows measured at the sung
    // size and drawn smaller leave every word gap too wide.
    private val cardNextRows by lazy {
        lines.indices.map { wrap(it, cardSize * 0.82f, contentWidth * 0.86f) }
    }
    private val fullCardRows by lazy {
        lines.indices.map { wrap(it, fullCardSize, cardLyricsWidth) }
    }
    private val fullCardNeighbourRows by lazy {
        lines.indices.map { wrap(it, fullCardNeighbourSize, cardLyricsWidth) }
    }

    /**
     * One piece of a generated code line as the painter stages it: its
     * segment (text, token kind, spacing), the timing it reveals on,
     * and which lyric word it is, or -1 for the syntax around the
     * words. The scaffold reveals on its own short clock at the line's
     * edges; the lyric words keep the vocal's stamps, so the typed
     * reveal follows the singing and a picked motion style stages the
     * words over a scaffold that stands still.
     */
    private class CodeAtom(
        val segment: CodeSegment,
        val word: TimedWord,
        val lyricWordIndex: Int,
    )

    /**
     * Every line written as syntax in the picked language, built once
     * per painter: changing the language rebuilds the painter from the
     * new options, so these atoms, the wrapped rows measured from them
     * and the cached layers are all rebuilt together and can never
     * show the previous language's file.
     *
     * Each lyric line carries its scaffold rows with it: the wrapping
     * function's opener before its first line, the inner block's
     * opener before the third, the closers and the blank row after
     * the lines that close them (see codeScaffoldBefore/After). The
     * atoms stay one flat list per line for timing and colouring;
     * [codeRowGroups] says which atoms stand on which file row and
     * [codeRowIndents] how deep each row stands, so the file reads
     * nested, widening right as blocks open and dedenting back level
     * with their openers as they close.
     */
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
            // The first line's opening syntax — the wrapping
            // function's opener and the statement's prefix — types
            // across an empty intro when the song gives it one,
            // landing flush on the first word; the file used to
            // stand as blank numbered rows for the whole gap and
            // then show opener and lyric together. With no gap it
            // appears whole with the first word, never typed ahead
            // of a lyric that is already landing. Later lines keep
            // their breath typing as before: their openers stand
            // written as the line lands, the file built
            // progressively, nothing shown before its line.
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
            // Later openers type in the breath before their line,
            // faster the tighter the tempo, instead of standing
            // whole the frame the line lands. The window ends flush
            // on the first word and never reaches back into the
            // previous line's singing.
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
            // The opening syntax types in quickly as the line lands,
            // staggered piece by piece inside the first word's span —
            // except the first line's, which the intro window above
            // already scheduled, or which stands whole with the
            // first word when there was no intro to type it in.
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
                        // The string breathes after an operator or a
                        // colon (`= "..."`, `content: "..."`) and
                        // closes up inside a call (`sing("..."`,
                        // `print(f"..."`).
                        // TypeScript connectors carry their own
                        // spacing; only the first word may breathe
                        // after a staging prefix.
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
            // The closing syntax types after the last word, in the
            // breath before the next line; a line that runs straight
            // into its neighbour shows it whole as a neighbour instead.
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
            // The closers dedent back level with their openers and
            // type in the breath after the line; the blank row after
            // a function is the file breathing between functions.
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

    // The code editor's type: monospace whatever face was picked.
    // One row per file row, never wrapped: a long statement runs
    // off the right edge exactly as it does in the reference editor,
    // and the camera pans after the caret instead of the type
    // shrinking to fit. The size is fixed against the frame, so a
    // long line can never make the whole file small and cramped.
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

    /**
     * Line [lineIndex]'s file rows as unwrapped rows, scaffold and
     * lyric alike, each row's indent baked into its offsets against
     * the lyric row's left edge. Token spacing is widened past a bare
     * monospace space so the statement breathes the way written code
     * does. A blank row measures nothing and simply stands tall.
     */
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
        // Warm the chosen staging's layout here, on the building thread,
        // so the first preview frame never pays for it on the interface.
        when (options.style) {
            LyricVideoStyle.FOCUS -> { focusRows; neighbourRows }
            LyricVideoStyle.LYRICS -> lyricsRows
            LyricVideoStyle.PLAYER_CARD -> cardRows
            LyricVideoStyle.CARD -> { fullCardRows; fullCardNeighbourRows }
            LyricVideoStyle.CODE_EDITOR -> codeRows
        }
    }

    /**
     * Which part of a frame is being drawn. [Layer.CHROME] is everything
     * the sung line cannot change — ground, panel or card, sleeve,
     * header, title, progress track, transport — rendered once into
     * [chromeLayer]. [Layer.NEIGHBOURS] is what a line change alone
     * moves — the neighbouring lines and the watermark over them —
     * rendered into [staticLayer] over a blit of the chrome, so the
     * frame the vocal crosses into a new line no longer pays for the
     * panel's gradients, the sleeve's resample and the header's
     * shadowed type in software on the interface thread; that rebuild
     * was the hitch at every line change. Each frame then blits the
     * static layer and draws only [Layer.DYNAMIC], the sung line and
     * the progress, which is what actually moves.
     */
    private enum class Layer { CHROME, NEIGHBOURS, DYNAMIC }

    private var chromeLayer: Bitmap? = null
    /** The still/playing state [chromeLayer] was built for; null is stale. */
    private var chromeStill: Boolean? = null
    private var staticLayer: Bitmap? = null
    private var staticActive = Int.MIN_VALUE
    private var staticStill = false

    /**
     * The code editor's neighbouring lines, their line numbers, the
     * current-line band and the indent guides, cached on their own
     * transparent bitmap in panel space with no transform baked in.
     * The camera moves every frame, so the neighbours cannot live in
     * the static layer the way other stagings' do; instead each frame
     * blits this bitmap through the staging and camera transforms
     * while the panel chrome under it stays put, and the bitmap is
     * rebuilt only when the sung line changes. The slight resampling
     * the warp gives the neighbours reads as depth of field beside
     * the vector-crisp sung line, which is drawn over it.
     */
    private var codeNeighboursLayer: Bitmap? = null
    private var codeNeighboursActive = Int.MIN_VALUE
    private var codeNeighboursStill = false

    // Whether the cached neighbours carry the current-line band:
    // before the first line's own row starts typing — a long intro
    // still waiting for its opener — the editor stands clean, with
    // no band highlighting a row nothing has been written on.
    private var codeNeighboursBand = true

    /**
     * The code editor's ground: the picked background — artwork
     * blurred, sharp or mono, a preset, a custom colour — settled
     * under the editor's translucent dark wash, rendered once. The
     * wash is what the code reads against; because it is translucent
     * and covers the whole frame with no edge of its own, the picked
     * background shows through everywhere and no panel boundary can
     * ever appear, however the camera swings. It used to be an
     * opaque editor surface redrawn far past every frame edge on
     * every flexible-camera frame, which both hid the picked
     * background entirely and cost a gradient fill several times
     * the frame's area per preview frame.
     */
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

    /**
     * The code header pill's still part — glass, sleeve, title,
     * artist — cached cropped to the pill. It never moves, but it
     * was redrawn every frame, sleeve downscale from the full cover
     * included; only the progress over it is per-frame work. The
     * bitmap keeps its alpha, so the glass stays translucent over
     * the code running behind it.
     */
    private var codeHeaderLayer: Bitmap? = null

    /** The watermark pill, cached cropped; it never moves either. */
    private var footerLayer: Bitmap? = null
    private var footerLayerLeft = 0f
    private var footerLayerTop = 0f

    override fun render(positionMs: Long?, into: Bitmap?): Bitmap =
        renderPrecise(positionMs?.toFloat(), into)

    /**
     * The frame at [positionMs] with its sub-millisecond part kept, so
     * a karaoke sweep, a word's fade and the progress fill move at the
     * frame's own pace — the preview's vsync and the export's frame
     * timestamps alike — instead of stepping whole milliseconds, which
     * at 60 fps alternated 16 and 17 ms steps and read as jitter.
     */
    override fun renderPrecise(positionMs: Float?, into: Bitmap?): Bitmap {
        val bitmap = into ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val active = if (positionMs == null) 0 else activeLineIndex(lines, positionMs)
        val still = positionMs == null
        // The dynamic layer reads the sweep clock: the active line's
        // tail compresses so its last word finishes before the next
        // line takes over. Chrome, timer and progress keep the real
        // position; only the sung words accelerate.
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
            // The editor's ground — the picked background under its
            // translucent wash — is cached whole, the neighbours on
            // their own transform-free bitmap, and the frame is the
            // ground plus the dynamic line. Nothing here rebuilds
            // per frame: the flexible camera used to force a chrome
            // rebuild whose opaque surface fill covered several
            // times the frame's area, which was both the preview
            // lag and the picked background never showing.
            canvas.drawBitmap(codeGroundLayer, 0f, 0f, bitmapPaint)
            drawStaging(canvas, active, positionMs, Layer.NEIGHBOURS)
            // The camera and staging ride the real position; only
            // the typing reads the sweep clock. Feeding the camera
            // the accelerated tail made it hold, then jump, at
            // every line change.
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

    /**
     * Only the Code header and watermark, transparent elsewhere, at
     * this painter's full frame size. The lite playing preview skips
     * its own chrome (its 0.8 frame upscales small type burik) and
     * the studio lays this sharp chrome over it instead.
     */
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

    // ── Stagings ─────────────────────────────────────────────────────────────

    /**
     * The code editor staging: the editor is the frame. The panel
     * fills the full width from below the upright glass header pill
     * to the bottom edge, staged in depth at [codeDepthPercent] and
     * leaning at [codeTiltPercent], each lyric line written as real
     * syntax in the picked language and typed with a block caret as
     * it is sung. The file is built progressively inside its nested
     * functions: lines already sung stand above, dimmer and blurred
     * with distance, the sung line types at the frame's upper third,
     * and below it the screen is empty — a line that has not
     * been sung has not been written yet. A gentle camera scales and
     * pans with the typing so the caret stays in shot. The screen
     * itself is a translucent wash over the picked background
     * (artwork blurred, sharp or mono, a preset, a custom colour),
     * so the background shows through the whole editor with no
     * panel edge anywhere; there is no title bar and no file tab.
     *
     * The layers divide by what moves. The ground is cached whole
     * in [codeGroundLayer]; CHROME draws nothing for this staging.
     * NEIGHBOURS rebuilds the transform-free neighbours bitmap only
     * when the sung line changes. DYNAMIC blits that bitmap and
     * draws the sung line through the identical staging transform
     * plus the camera, so panel, neighbours and sung line can never
     * disagree about where the screen stands, then lays the upright
     * header pill (sleeve, title, artist, timer, progress) and the
     * mandatory watermark over the top, untransformed, in the
     * preview and the export alike.
     */
    private fun drawCodeEditor(
        canvas: Canvas,
        active: Int,
        positionMs: Float?,
        layer: Layer,
        sweepPositionMs: Float? = null,
    ) {
        // The typing reveal reads the sweep clock so the last word
        // lands whole; camera, staging, header and timer keep the
        // real position and never hold or jump with the tail.
        val revealMs = sweepPositionMs ?: positionMs
        if (lines.isEmpty()) return
        val panel = codePanelRect
        val language = options.codeLanguage
        // The sung line is always typed: the Code staging takes no
        // lyric motion choice, so a style picked for another staging
        // (or in the player) never stages its words over the syntax.
        val activeMotion = LyricMotionStyle.CodeEditor
        // The window is the file as written so far: up to six sung
        // lines above the active one, and nothing below it. The
        // lyric row stands at the code area's upper third whatever
        // stands above it, the way the reference camera holds it;
        // earlier lines scroll up behind the header pill.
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
        // Where the active line's writing begins: its first atom
        // (the opener, typed across an intro) and its lyric row's
        // first atom (the prefix, or the first word itself). Before
        // the lyric row starts, no current-line band highlights the
        // empty row it will stand on.
        val activeAtoms = codeAtoms.getOrElse(active) { emptyList() }
        val openingStartMs = activeAtoms.firstOrNull()?.word?.startMs
        val lyricRowStartMs = codeRowGroups.getOrElse(active) { emptyList() }
            .getOrNull(codeLyricRowIndex.getOrElse(active) { 0 })
            ?.firstOrNull()
            ?.let { activeAtoms.getOrNull(it)?.word?.startMs }
        val bandVisible = positionMs == null || active > 0 ||
            lyricRowStartMs == null || positionMs >= lyricRowStartMs

        // The gutter numbers are file rows, scaffold and lyric alike;
        // the blank row between functions carries none. A row's
        // number arrives with its first keystroke, so an intro never
        // stands as blank numbered rows waiting for the lyric.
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
                // Nothing: the editor's ground is the cached
                // codeGroundLayer — the picked background under a
                // translucent wash, no panel surface and no edge —
                // and the status bar rides the dynamic layer with
                // the panel staging it belongs to.
            }
            Layer.NEIGHBOURS -> {
                // Nothing is drawn into the static layer: the file
                // around the caret is cached transform-free and
                // blitted per frame under the camera (see
                // [codeNeighboursLayer]), rebuilt only when the sung
                // line or the still/playing state changes.
                val still = positionMs == null
                if (codeNeighboursLayer == null ||
                    codeNeighboursActive != active ||
                    codeNeighboursStill != still ||
                    codeNeighboursBand != bandVisible
                ) {
                    // The preview caches this layer at half
                    // resolution: it is dim, blurred depth of field
                    // behind the sung line, and warping the
                    // full-resolution bitmap in software every frame
                    // was the preview lag on a weak phone. The
                    // downscale itself softens it, so the preview
                    // also skips the mask-filter blur below. The
                    // export keeps the full layer.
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
                    // The sung line's band, the editor's current-line
                    // highlight, with the language's accent at its
                    // edge — once the line's own row starts writing;
                    // before that the editor stands clean rather
                    // than highlighting an empty row through an intro.
                    shapePaint.style = Paint.Style.FILL
                    if (bandVisible) {
                        // Translucent, so the picked background glows
                        // through the current-line band as it does
                        // through the rest of the editor screen.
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
                    // The indent guides and the gutter rule, in the
                    // content's own space so the camera carries them
                    // with the code they guide. The sung line's own
                    // guide burns brighter across its band.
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
                    // The file as written so far: sung lines only,
                    // dimmer and softer the farther they stand above
                    // the sung line. Lines not yet sung are not
                    // written and never drawn. The blur is baked
                    // into this cached bitmap, so it costs once per
                    // line change, never per frame; the preview's
                    // half-resolution layer is soft without it.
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
                    // Clipped to the panel's code surface in staging
                    // space, before the camera moves the content
                    // inside it: the surface reaches the frame's top
                    // edge, so sung lines run behind the transparent
                    // header, while the foot still stops at the
                    // status bar.
                    canvas.clipRect(
                        -width * 2f, codeSurfaceTop,
                        width * 3f, codeAreaBottom,
                    )
                    val cameraMatrix = codeCameraMatrix(
                        active, activeTop, activeH, positionMs, revealMs,
                    )
                    canvas.concat(cameraMatrix)
                    // The file around the caret, warped by the same
                    // staging and camera the sung line is drawn with.
                    // Rack focus dims it as the pull lands on the
                    // sung line; the alpha rides the shot and is
                    // always handed back whole.
                    fun drawNeighbours() {
                        val focus = shot?.focus ?: 0f
                        if (focus > 0f) {
                            bitmapPaint.alpha =
                                (255f - 90f * focus).roundToInt()
                                    .coerceIn(0, 255)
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
                    }
                    fun drawActiveLine() {
                        // Rack focus opens soft on the sung line and
                        // pulls sharp; every other pattern is crisp.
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
                        // The sung line's faint reflection below its
                        // band, flipped and softened, fading into the
                        // panel.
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
                        // The fold marker in the gutter beside the
                        // sung line, pointing down its block, once
                        // the line's writing has begun.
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
                        // Split panel: the two halves shear apart
                        // vertically along a centre seam and settle
                        // back together, the same content drawn into
                        // each half so nothing is lost at the seam.
                        // The seam stands at the frame's centre, so
                        // its content position is the camera matrix
                        // inverted, wherever the follow has panned.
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
                    val magnifier = shot?.magnifier ?: 0f
                    if (magnifier > 0.01f) {
                        // The lens rides the sweep itself, read
                        // continuously through each word on the
                        // reveal clock rather than stepping with the
                        // block caret, so it glides along the lyric
                        // row and is already standing at its start
                        // before the first keystroke: the same
                        // neighbours and sung line redrawn magnified
                        // inside its circle, glass tint and ring
                        // over the top.
                        var sweepX = codeLineLeftX(active)
                        val lyricRow = codeRows.getOrElse(active) {
                            emptyList()
                        }.getOrNull(codeLyricRowIndex.getOrElse(active) { 0 })
                        if (lyricRow != null && revealMs != null) {
                            lyricRow.words.forEachIndexed { position, wordIndex ->
                                val atom = activeAtoms.getOrNull(wordIndex)
                                    ?: return@forEachIndexed
                                val word = atom.word
                                val x = codeLineLeftX(active) +
                                    lyricRow.offsets[position]
                                when {
                                    revealMs >= word.endMs ->
                                        sweepX = x + lyricRow.widths[position]
                                    revealMs >= word.startMs -> {
                                        val through = (
                                            (revealMs - word.startMs) /
                                                (word.endMs - word.startMs)
                                                    .coerceAtLeast(1L)
                                            ).coerceIn(0f, 1f)
                                        sweepX = x +
                                            lyricRow.widths[position] * through
                                    }
                                }
                            }
                        }
                        val centreX = sweepX + codeSize * 0.3f
                        val centreY = lyricRowTop + lyricRowH * 0.5f
                        val radius = codeSize * 2.5f *
                            (0.72f + 0.28f * magnifier)
                        val zoom = 1f + 0.55f * magnifier
                        canvas.save()
                        scratchPath.reset()
                        scratchPath.addCircle(
                            centreX, centreY, radius, Path.Direction.CW,
                        )
                        canvas.clipPath(scratchPath)
                        canvas.scale(zoom, zoom, centreX, centreY)
                        drawNeighbours()
                        drawActiveLine()
                        drawCodeWavyUnderline(canvas, active, activeTop)
                        canvas.restore()
                        shapePaint.style = Paint.Style.FILL
                        shapePaint.color = ColorUtils.setAlphaComponent(
                            Color.WHITE, (16f * magnifier).roundToInt(),
                        )
                        canvas.drawCircle(centreX, centreY, radius, shapePaint)
                        shapePaint.style = Paint.Style.STROKE
                        shapePaint.strokeCap = Paint.Cap.ROUND
                        shapePaint.strokeWidth =
                            (codeSize * 0.16f).coerceAtLeast(2f)
                        shapePaint.color = ColorUtils.setAlphaComponent(
                            0xFF8B949E.toInt(), (200f * magnifier).roundToInt(),
                        )
                        val handleFrom = radius * 0.72f
                        canvas.drawLine(
                            centreX + handleFrom, centreY + handleFrom,
                            centreX + handleFrom + codeSize * 1.1f,
                            centreY + handleFrom + codeSize * 1.1f,
                            shapePaint,
                        )
                        shapePaint.strokeWidth =
                            (codeSize * 0.09f).coerceAtLeast(1.5f)
                        shapePaint.color = ColorUtils.setAlphaComponent(
                            Color.WHITE, (215f * magnifier).roundToInt(),
                        )
                        canvas.drawCircle(centreX, centreY, radius, shapePaint)
                        shapePaint.strokeWidth =
                            (codeSize * 0.05f).coerceAtLeast(1f)
                        shapePaint.color = ColorUtils.setAlphaComponent(
                            Color.WHITE, (95f * magnifier).roundToInt(),
                        )
                        scratchRect.set(
                            centreX - radius * 0.82f, centreY - radius * 0.82f,
                            centreX + radius * 0.82f, centreY + radius * 0.82f,
                        )
                        canvas.drawArc(
                            scratchRect, 195f, 95f, false, shapePaint,
                        )
                        shapePaint.strokeCap = Paint.Cap.BUTT
                        shapePaint.style = Paint.Style.FILL
                    }
                    canvas.restore()
                    // Panel-space glass over the camera's content:
                    // cylinder shading, the light sweep and the
                    // crack live on the screen, not in the file, so
                    // they stand still while the camera travels.
                    drawFlexOverlays(canvas, shot, active, lyricRowTop, lyricRowH)
                }
                // The status bar and the caret's place in the file,
                // staged with the panel but not carried by the
                // camera, as a status bar is.
                withCodeStaging(canvas, panel, active, positionMs) {
                    drawCodeStatusBar(canvas)
                    drawCodeStatusPosition(canvas, active, positionMs)
                }
                // Upright, always, over wherever the staged screen
                // reaches: the glass header pill and the watermark.
                if (!previewLite) {
                    drawCodeHeaderPill(canvas, positionMs)
                    drawFooter(canvas)
                }
            }
        }
    }

    /**
     * One flexible-camera shot state: scale, drift in code-size
     * units, panel lean and depth added around the manual sliders,
     * the crawl pitch, and the effect channels the newer patterns
     * ride. Boundary states chain end to start across the eighteen
     * patterns, and every effect channel is zero at a boundary, so
     * the shot at the end of a line is exactly the shot the next
     * line opens with: one unbroken move for the whole song, no
     * hold, blink, snap or reset at a line change, whichever
     * pattern follows whichever.
     */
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
        /** Cylinder panel bow and shading, 0 flat to 1 fullest. */
        val cylinder: Float = 0f,
        /** Light sweep strength; [lightX] is its centre across the frame. */
        val light: Float = 0f,
        val lightX: Float = -0.25f,
        /** Thin glass crack growth and strength, 0 whole to 1 fullest. */
        val crack: Float = 0f,
        /** Magnifier lens over the caret, 0 gone to 1 fullest. */
        val magnifier: Float = 0f,
    )

    // The chained boundary states, last back to first: scale,
    // drift, lean, depth. Neighbouring lines never open on the
    // same shot, and the cycle never repeats inside eighteen. The
    // first ten are the original nine patterns' bounds, untouched.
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
        FlexShot(1.08f, 0.0f, 0.0f, 0f, 0f),
    )

    private fun lineStartMs(index: Int): Long? =
        lines.getOrNull(index)?.let { it.startMs ?: it.timing?.timeMs }

    /**
     * The flexible shot for [active] at [positionMs], and how far
     * through the line's activation span it stands. The span runs
     * activation to activation, the same boundary the sung line
     * changes on, so progress reaches one exactly as the next line
     * takes over and its pattern opens on the chained state.
     * Patterns turn by line through eighteen: diagonal, fast zoom
     * and hold, pan left and right, dolly, hold on the keyword,
     * thin orbit, push to the last word and pull to the next,
     * curved drift, the shallow crawl, then rack focus, split
     * panel, thin flip, zoom punch on the keyword, cylinder panel,
     * light sweep, thin glass crack, the bolder crawl and the
     * magnifier lens following the sweep.
     *
     * The boundary states are joined by a cubic whose slope at
     * each boundary is the average of the states either side,
     * scaled by the neighbouring spans, so the camera's speed in
     * real time is the same leaving a line as entering the next:
     * no momentary stop at the join, the thin delay a smoothstep
     * between states used to leave at every line change. Every
     * pattern excursion still starts and ends at zero with zero
     * slope, so excursions never kink the join either. The panel
     * itself stays near stable; the travel is the camera's, so
     * nothing swings enough to make a viewer queasy and the lyric
     * stays readable.
     */
    private fun flexShot(active: Int, positionMs: Float?): Pair<FlexShot, Float> {
        val bounds = flexBounds
        val pattern = ((active % 18) + 18) % 18
        val from = bounds[pattern]
        val to = bounds[pattern + 1]
        val before = bounds[(pattern + 17) % 18]
        val after = bounds[(pattern + 2) % 18]
        val start = lineStartMs(active) ?: 0L
        val prevStart = lineStartMs(active - 1)
        val nextStart = lineStartMs(active + 1)
        val words = timed.getOrElse(active) { emptyList() }
        // Activation to activation exactly, even when a word stamp
        // lands before its line's: the pattern must stand on its
        // chained boundary state in the takeover frame, or the
        // join jumps by however far the excursion had travelled.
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
        // The hold pattern dawdles mid-line, on the keyword, then
        // catches up. The warp's slope is one at both boundaries,
        // so it neither stalls nor lurches at the join.
        val base = if (pattern == 4) {
            val bellIn = sin(progress * 3.1415927f)
            progress - 0.14f * bellIn * bellIn *
                sin(progress * 6.2831855f)
        } else {
            progress
        }
        // Boundary slopes in real time: a state change spread over
        // a short line moves faster than the same change over a
        // long one, and the join keeps the speed it arrived with.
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
        var light = 0f
        var lightX = -0.25f
        var crack = 0f
        var magnifier = 0f
        val bell = sin(progress * 3.1415927f).let { it * it }
        val wave = sin(progress * 6.2831855f) * sin(progress * 3.1415927f)
        // A plateau window with zero slope at both boundaries, for
        // effects that stand full through the middle of the line.
        fun window(enter: Float, exit: Float): Float =
            smooth(progress / enter) *
                (1f - smooth((progress - exit) / (1f - exit)))
        when (pattern) {
            0 -> { // Diagonal travel across the line.
                driftX += 1.2f * bell
                driftY -= 0.9f * bell
                scale += 0.06f * bell
            }
            1 -> { // Fast zoom in, hold, ease back out.
                val plateau = smooth(progress / 0.25f) *
                    (1f - smooth((progress - 0.75f) / 0.25f))
                scale += 0.38f * plateau
            }
            2 -> { // Pan left, then right, home by the boundary.
                driftX += 1.6f * wave
            }
            3 -> { // Dolly in and back.
                scale += 0.30f * bell
                driftY -= 0.5f * bell
            }
            4 -> { // Hold on the keyword, a gentle push.
                scale += 0.10f * bell
            }
            5 -> { // Thin orbit around the panel.
                tilt += 14f * bell
                depth += 24f * bell
                driftX += 0.8f * wave
            }
            6 -> { // Push to the last word, pull to the next line.
                val late = progress * progress
                scale += 0.34f * sin(late * 3.1415927f)
                    .let { it * it }
            }
            7 -> { // Curved drift, a flat lissajous.
                driftX += 1.1f * wave
                driftY += 0.8f * sin(progress * 12.566371f) *
                    sin(progress * 3.1415927f)
            }
            8 -> { // The crawl: pitch in, follow, pitch out.
                val enter = smooth(progress / 0.30f)
                val exit = smooth((progress - 0.70f) / 0.30f)
                crawl = enter * (1f - exit)
                // Drop below the panel and widen on the way in,
                // zoom in after the lyric while pitched, rise
                // back to the chained state on the way out.
                driftY += 1.5f * crawl
                scale += -0.16f * enter * (1f - exit) +
                    0.34f * smooth((progress - 0.25f) / 0.45f) *
                    (1f - exit)
            }
            9 -> { // Rack focus: soft on the line, pull sharp.
                focus = 1.35f * bell *
                    (2f * smooth((progress - 0.20f) / 0.45f) - 1f)
                scale += 0.08f * bell
                driftY -= 0.3f * bell
            }
            10 -> { // Split panel, halves shearing and rejoining.
                split = bell
                driftX += 0.4f * wave
                scale += 0.04f * bell
            }
            11 -> { // Thin flip: the panel turns edge-on and back.
                flip = bell
                tilt += 10f * bell
                depth += 20f * bell
                driftX += 0.5f * wave
            }
            12 -> { // Zoom punch on the keyword, the longest word.
                val keyword = words.maxByOrNull { it.text.length }
                val keywordAt = if (keyword != null && spanEnd > spanStart) {
                    (((keyword.startMs + keyword.endMs) / 2f - spanStart) /
                        (spanEnd - spanStart)).coerceIn(0.25f, 0.75f)
                } else {
                    0.5f
                }
                val away = (progress - keywordAt) / 0.12f
                val punch = exp(-away * away) * window(0.18f, 0.82f)
                scale += 0.42f * punch
                driftY -= 0.3f * punch
            }
            13 -> { // Cylinder panel: bowed, shaded, near stable.
                cylinder = bell
                depth += 16f * bell
                scale += 0.05f * bell
                driftX += 0.3f * wave
            }
            14 -> { // Light sweep across the glass.
                light = bell
                lightX = -0.25f + 1.5f * progress
                driftX += 0.6f * wave
                scale += 0.06f * bell
            }
            15 -> { // Thin glass crack, growing then healing.
                crack = smooth(progress / 0.30f) *
                    (1f - smooth((progress - 0.78f) / 0.22f))
                scale += 0.04f * bell
                driftY -= 0.2f * bell
            }
            16 -> { // The bolder crawl, pitched harder, still read.
                val enter = smooth(progress / 0.22f)
                val exit = smooth((progress - 0.78f) / 0.22f)
                crawl = 1.45f * enter * (1f - exit)
                // Drop lower and push in further than the shallow
                // crawl, so the pitched lyric stays large enough
                // to read all the way through the pitch.
                driftY += 2.1f * enter * (1f - exit)
                scale += -0.10f * enter * (1f - exit) +
                    0.52f * smooth((progress - 0.20f) / 0.50f) *
                    (1f - exit)
            }
            else -> { // Magnifier lens following the sweep.
                magnifier = window(0.15f, 0.85f)
                scale += 0.06f * bell
                driftY -= 0.2f * bell
            }
        }
        return FlexShot(
            scale, driftX, driftY, tilt, depth, crawl,
            focus, split, flip, cylinder, light, lightX, crack, magnifier,
        ) to progress
    }

    /**
     * The panel-space glass over the flexible shot: cylinder
     * shading, the light sweep and the thin crack. Drawn in
     * staging space after the camera's content, clipped to the
     * code surface, so the effects stand on the screen while the
     * file travels under them. Every channel is zero at a line
     * boundary, so the glass joins the chain without a blink.
     */
    private fun drawFlexOverlays(
        canvas: Canvas,
        shot: FlexShot?,
        active: Int,
        lyricRowTop: Float,
        lyricRowH: Float,
    ) {
        if (shot == null) return
        if (shot.cylinder <= 0.01f && shot.light <= 0.01f &&
            shot.crack <= 0.01f
        ) {
            return
        }
        canvas.save()
        canvas.clipRect(
            -width * 2f, codeSurfaceTop, width * 3f, codeAreaBottom,
        )
        if (shot.cylinder > 0.01f) {
            // Dark at the curved edges, a soft sheen down the
            // middle: the shading a cylinder would catch.
            val dark = ColorUtils.setAlphaComponent(
                Color.BLACK, (72f * shot.cylinder).roundToInt(),
            )
            val sheen = ColorUtils.setAlphaComponent(
                Color.WHITE, (44f * shot.cylinder).roundToInt(),
            )
            shapePaint.style = Paint.Style.FILL
            shapePaint.shader = LinearGradient(
                0f, 0f, width.toFloat(), 0f,
                intArrayOf(dark, Color.TRANSPARENT, sheen, Color.TRANSPARENT, dark),
                floatArrayOf(0f, 0.30f, 0.52f, 0.74f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(
                -width * 2f, codeSurfaceTop, width * 3f, codeAreaBottom,
                shapePaint,
            )
            shapePaint.shader = null
        }
        if (shot.light > 0.01f) {
            // A slanted band of light crossing the glass, soft at
            // both edges, gone by the boundary it entered on.
            val centreX = shot.lightX * width
            val bandW = width * 0.36f
            val slant = height * 0.16f
            shapePaint.style = Paint.Style.FILL
            shapePaint.shader = LinearGradient(
                centreX - bandW / 2f, 0f, centreX + bandW / 2f, 0f,
                intArrayOf(
                    Color.TRANSPARENT,
                    ColorUtils.setAlphaComponent(
                        Color.WHITE, (62f * shot.light).roundToInt(),
                    ),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            scratchPath.reset()
            scratchPath.moveTo(centreX - bandW / 2f + slant, codeSurfaceTop)
            scratchPath.lineTo(centreX + bandW / 2f + slant, codeSurfaceTop)
            scratchPath.lineTo(centreX + bandW / 2f - slant, codeAreaBottom)
            scratchPath.lineTo(centreX - bandW / 2f - slant, codeAreaBottom)
            scratchPath.close()
            canvas.drawPath(scratchPath, shapePaint)
            shapePaint.shader = null
        }
        if (shot.crack > 0.01f) {
            // Thin branches from one impact point beside the lyric
            // row, kinked deterministically per line so preview,
            // export and a seek back all crack the same way. The
            // branches grow with the channel and heal as it falls.
            val impactX = width * (0.34f + 0.32f * ((active * 37) % 10) / 9f)
            val impactY = lyricRowTop + lyricRowH * 0.5f
            val growth = sqrt(shot.crack)
            shapePaint.style = Paint.Style.STROKE
            shapePaint.strokeCap = Paint.Cap.ROUND
            shapePaint.strokeWidth = (codeSize * 0.035f).coerceAtLeast(1f)
            shapePaint.color = ColorUtils.setAlphaComponent(
                Color.WHITE, (150f * shot.crack).roundToInt(),
            )
            for (branch in 0 until 7) {
                val angle = branch * 0.8976f + (active % 5) * 0.31f
                val length = codeSize *
                    (2.1f + ((branch * 53 + active * 29) % 10) / 10f * 2.0f) *
                    growth
                var x = impactX
                var y = impactY
                scratchPath.reset()
                scratchPath.moveTo(x, y)
                for (segment in 1..3) {
                    val kink = sin(
                        (active * 17 + branch * 41 + segment * 23).toFloat(),
                    ) * 0.22f
                    val stepAngle = angle + kink
                    x += cos(stepAngle) * length / 3f
                    y += sin(stepAngle) * length / 3f
                    scratchPath.lineTo(x, y)
                }
                canvas.drawPath(scratchPath, shapePaint)
            }
            // Two broken rings around the impact, the glass's own
            // memory of the hit, thinner than the branches.
            shapePaint.strokeWidth = (codeSize * 0.025f).coerceAtLeast(1f)
            shapePaint.color = ColorUtils.setAlphaComponent(
                Color.WHITE, (85f * shot.crack).roundToInt(),
            )
            for (ring in 1..2) {
                val ringR = codeSize * (0.75f * ring + 0.35f) * growth
                scratchRect.set(
                    impactX - ringR, impactY - ringR,
                    impactX + ringR, impactY + ringR,
                )
                canvas.drawArc(
                    scratchRect,
                    (active * 47 + ring * 130) % 360f,
                    150f, false, shapePaint,
                )
            }
            shapePaint.strokeCap = Paint.Cap.BUTT
            shapePaint.style = Paint.Style.FILL
        }
        canvas.restore()
    }

    /**
     * Runs [draw] with the code screen staged: the depth perspective
     * at [codeDepthPercent] (the far edge drawn in by up to 15% of
     * the panel's width at full depth, mirrored when the percent is
     * negative) composed with the lean at [codeTiltPercent], both
     * about the panel's centre so the full-frame screen stays where
     * the layout put it. Both percents at 0 is exactly upright and
     * flat. Every layer runs through this one matrix, so chrome,
     * neighbours and sung line always agree; the header pill and
     * watermark are drawn outside it and never move.
     */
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
            // The flexible shot's lean, depth, crawl pitch, flip
            // and cylinder bow ride around the manual sliders'
            // base, chained line to line so the panel never snaps
            // at a boundary. The sliders stay the base; at their
            // extremes it clamps.
            val (shot, _) = flexShot(active, positionMs)
            tilt = (tilt + shot.tilt).coerceIn(-100f, 100f)
            depth = (depth + shot.depth).coerceIn(-100f, 100f)
            crawl = shot.crawl
            flip = shot.flip
            cylinder = shot.cylinder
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
            // The right edge recedes: drawn in and shortened, while
            // the left edge stands near and tall, past the frame.
            codeDstCorners[0] = panel.left - nearX
            codeDstCorners[1] = panel.top - nearY
            codeDstCorners[2] = panel.right - farX
            codeDstCorners[3] = panel.top + farY
            codeDstCorners[4] = panel.right - farX
            codeDstCorners[5] = panel.bottom - farY
            codeDstCorners[6] = panel.left - nearX
            codeDstCorners[7] = panel.bottom + nearY
        } else {
            // Mirrored: the left edge recedes, the right stands near.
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
            // The crawl pitch: the panel's top edge recedes and
            // narrows, its foot stands near and wide, a credit
            // crawl kept shallow enough that the lyric reads
            // normally all the way through it.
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
            // The cylinder bow: top and foot edges draw in and
            // toward the middle, so the panel reads curved around
            // its vertical axis under its shading. Kept shallow;
            // the lyric row stands near the bow's widest part.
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
            // The thin flip: the staged panel squeezes toward
            // edge-on in screen space and opens back out, never
            // far enough to mirror or lose the lyric.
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

    /**
     * The camera inside the staged screen, deterministic from
     * [positionMs] within the sung line, staged the way the
     * reference editor video stages it: the shot starts wide at the
     * line's first character, then pushes in gradually while panning
     * horizontally after the caret, so the typing grows and the
     * caret stays in frame as the unwrapped statement runs off the
     * right edge. The camera stays with the caret to the last word
     * complete, and only once the next line has taken over does it
     * travel home across that line's preroll, settling from the
     * previous line's closing shot in one chained move. Progress
     * is read off the lyric words' own stamps, never eased, so the
     * camera is at the caret in the same frame the character lands.
     */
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
        // A real push-in, not a nudge: the sung line ends about half
        // again as large as it starts. The push eases in and out and
        // breathes a little on the way, the organic settle of a hand
        // held shot rather than a ruler-straight ramp, all read off
        // the line's own progress so preview and export agree frame
        // for frame and the caret is never chased late.
        val eased = progress * progress * (3f - 2f * progress)
        val camera = options.codeCamera
        // The flexible shot is the chained eighteen-pattern move;
        // its progress runs activation to activation. The other
        // shots keep their word-span progress.
        val (shot, _) = if (
            camera == LyricCodeCamera.FLEXIBLE
        ) {
            flexShot(active, positionMs)
        } else {
            null to progress
        }
        val scale = when (camera) {
            LyricCodeCamera.HORIZONTAL -> 1f + 0.48f * progress
            LyricCodeCamera.ZOOM_CARET -> 1f + 0.78f * eased
            LyricCodeCamera.CINEMATIC -> 1f + 0.22f * eased
            LyricCodeCamera.FLEXIBLE -> shot!!.scale
        }
        val activeCentreY = activeTop +
            (codeLyricRowIndex.getOrElse(active) { 0 } + 0.5f) *
            codeSize * LINE_HEIGHT
        // Where the caret stands in content space right now, read
        // from the atoms' own timing and the row's measured offsets,
        // on the reveal clock the typing itself reads, so the
        // camera is at the caret in the frame the character lands.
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
        // Pan only once the caret would leave the shot: early in the
        // line the frame rests at the statement's start, then the
        // camera follows with the caret held near three fifths of
        // the width. The flexible drift rides on the follow.
        val driftX = when (camera) {
            LyricCodeCamera.FLEXIBLE -> shot!!.driftX * codeSize
            LyricCodeCamera.CINEMATIC ->
                sin(progress * 2.1f + active * 1.7f) * codeSize * 0.55f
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
        }
        // The spotlight stays with the sweep and the caret to the
        // last word complete: nothing here anticipates the next
        // line. The move to it happens after the takeover, across
        // the new line's preroll, settling from the previous
        // line's exact closing pan, scale and file position onto
        // this line's live follow. At the boundary itself the new
        // layout lands where the camera already stands, because
        // the opening pan carries the layout shift the boundary
        // just made; the settle then travels it out, so the file
        // scrolls and the pan comes home in one chained move that
        // starts moving in the first frame, with no hold before
        // it and no jump inside it. It is done well before this
        // line's own last word, which the camera then follows
        // pure, exactly as the previous line's was followed.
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
                    // Slope one at the takeover, so the move starts
                    // at once, and zero at the arrival, so it lands
                    // on the follow without a kink or overshoot.
                    val blend = -t * t * t + t * t + t
                    val bound = if (camera == LyricCodeCamera.FLEXIBLE) {
                        flexBounds[((active % 18) + 18) % 18]
                    } else {
                        null
                    }
                    val prevScale = when (camera) {
                        LyricCodeCamera.HORIZONTAL -> 1.48f
                        LyricCodeCamera.ZOOM_CARET -> 1.78f
                        LyricCodeCamera.CINEMATIC -> 1.22f
                        LyricCodeCamera.FLEXIBLE -> bound!!.scale
                    }
                    // Scale already chains on the flexible shot;
                    // the fixed shots settle back to their opening
                    // scale inside the same move.
                    if (camera != LyricCodeCamera.FLEXIBLE) {
                        shotScale = prevScale + (scale - prevScale) * blend
                        panX = minOf(
                            0f, width * caretHold - caretX * shotScale,
                        ) + driftX
                    }
                    val prevRow = codeRows.getOrElse(active - 1) {
                        emptyList()
                    }.getOrNull(codeLyricRowIndex.getOrElse(active - 1) { 0 })
                    // Where the caret actually stood as the last
                    // word completed: the last lyric atom's end,
                    // not the row's whole width, whose closing
                    // scaffold had not typed yet at the takeover.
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
                    }
                    // The layout shifted up by the previous line's
                    // height and the lyric-row difference at the
                    // boundary; carrying that shift in the opening
                    // pan keeps every fixed point of the file fixed
                    // on screen across the join, and the settle
                    // travels it out as the file scroll.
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

    /**
     * The upright header over the staged screen: sleeve, title,
     * artist, and the timer and thin progress under them, floating
     * transparent with no card behind them, so the code runs
     * straight behind the words. White with a soft shadow whatever
     * the ground or theme, so it reads over the editor. Drawn per
     * frame over the code, never transformed.
     */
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
        // Only the fill, knob and timer are per-frame work; the
        // track under them is baked into the cached still above.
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
        // No card behind the words now, so a soft shadow alone keeps
        // them readable over whatever code runs behind the header.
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
        // The progress track, exactly as the per-frame chrome pass
        // drew it, baked into the cached still: the header is
        // untransformed, so the cached track is pixel-identical
        // and only the fill, knob and timer redraw per frame.
        val barH = (unit * 0.009f * 0.75f).coerceAtLeast(3f)
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = ColorUtils.setAlphaComponent(Color.WHITE, 77)
        scratchRect.set(
            codeProgressX, codeProgressY,
            codeProgressX + codeProgressWidth, codeProgressY + barH,
        )
        canvas.drawRoundRect(scratchRect, barH / 2f, barH / 2f, shapePaint)
    }

    /**
     * The editor's status bar at the frame's foot, translucent over
     * the picked background like the rest of the screen: the
     * language's accent segment, the language and branch at the
     * left, the encoding at the right. The caret's Ln/Col is drawn
     * over the middle of it per frame. No title bar, no file tab,
     * no window dots: the code is the full screen under the glass
     * header pill.
     */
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
            // The character in progress counts from its onset, as
            // the caret and the reveal already credit it.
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

    /**
     * The editor's red wavy underline under the sung line's lyric
     * string, as far as it has been typed: the spellchecker has
     * opinions about every lyric ever written.
     */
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

    /**
     * The autocomplete popup hanging from the caret, suggesting the
     * next lyric word before it is sung, the way an editor would.
     */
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
        // The line before, small above; the line after, small below. Both dim,
        // so the eye stays on the line being sung.
        lines.getOrNull(active - 1)?.let {
            val neighbourBottom = centreY - focusBlockHeight(active) / 2f - unit * 0.05f
            val neighbourHeight = neighbourRows[active - 1].size *
                neighbourSize * LINE_HEIGHT
            // On a wide frame the panel is short: a neighbour that would
            // stand outside it is left out rather than spilling over the
            // header or the card's edge.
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
        // A window of lines around the sung one, clamped at both ends, so
        // however many lines were picked the block stays inside the panel
        // and the sung line is always on screen.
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
            // The header's sleeve stands in scratchRect2, so the panel
            // rectangle above survives it whole.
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
                // Neighbours are settled states — sung lines fully lit,
                // waiting lines dim — so the static layer draws them at
                // a sentinel moment rather than the moving clock; only
                // the sung line follows the clock, in the dynamic layer.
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
        // The sleeve is the card's centrepiece, as large as the frame
        // leaves room for once title, artist, progress and the words
        // below it are accounted for, in every ratio.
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
            // Only the progress fill, its elapsed time and the sung line
            // move; the rest is already in the static layer under this.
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
            // Progress over the picked stretch: the track and the total time
            // are settled; the fill and elapsed time ride the dynamic layer.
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
        // The next line waiting underneath the sung one.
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

    /**
     * One song, one card filling the frame: the pressed control bar opened
     * up. The card is a dark scrim in both themes (a shade lighter in light
     * mode, where it sits on a pale ground), so its white words read the same
     * whatever sleeve or background is behind it; the chosen background still
     * shows around its edges. Inside, top to bottom or side to side by
     * ratio: the sleeve large, title and artist, the words scrolling through
     * the middle lit word by word, the picked stretch's progress with its
     * times, and the transport glyphs. The watermark pill sits bottom
     * centre inside the card by default; another template position
     * places it against the frame instead. Preview and export run this
     * same painter, so the studio shows exactly the frame the MP4 gets.
     */
    private fun drawFullCard(canvas: Canvas, active: Int, positionMs: Float?, layer: Layer) {
        if (layer != Layer.CHROME) {
            // The neighbours and the sung line over the chrome card;
            // the watermark rides with the neighbours so it stays over
            // everything, exactly where the old static layer put it.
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
        // The full card keeps its dark scrim in the glass, tinted, smoke
        // and outline styles so its white words read on any ground —
        // outline deepens over artwork, where a faint scrim let bright
        // sleeves swallow the words. Porcelain and frost are the light
        // surfaces, noir and solid the opaque ones; the words follow the
        // surface in [fullCardInk].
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
        // The grabber an opened sheet carries, centred at the card's head.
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
        // Type and transport shrink a little on the shorter tall ratio, so
        // 4:5 keeps every block the 9:16 frame has room for.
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

    /**
     * The words scrolling inside the card: the sung line centred in [area]
     * and lit word by word on the song's clock (word stamps where the
     * provider gave them, the line's span shared out where it did not), the
     * line before and the line after small and dim above and below it.
     * Clipped to [area], so a long line never spills into the progress bar.
     */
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

    /**
     * Previous, play or pause, next, drawn as glyphs rather than set in type:
     * visual only, since the video itself is what plays. Pause while the
     * song runs, play on the still frame.
     */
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

    // ── Words ────────────────────────────────────────────────────────────────

    /**
     * One wrapped row: word indices into the line, with each word's x
     * offset and measured width, so a frame never re-measures type it
     * laid out once.
     */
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
        /**
         * Whether a space stands before each word, for generated code
         * whose brackets close against their neighbours. Null spaces
         * every word, as lyric lines are set.
         */
        spaceBefore: List<Boolean>? = null,
        /** The indent wrapped continuation rows start at, code only. */
        continuationIndent: Float = 0f,
        /** Token spacing multiplier; code breathes wider than prose. */
        spaceScale: Float = 1f,
    ): List<Row> {
        // Broken a little inside the true width: the sung word is set
        // bold, wider than the measure taken here, and a row packed to
        // the edge would spill past the card when it lands.
        val maxWidth = maxWidth * 0.96f
        val words = wordsOverride ?: timed.getOrElse(lineIndex) { emptyList() }
        if (words.isEmpty()) return emptyList()
        // Measured in the face it will be drawn in: monospace rows laid
        // out in the picked face would spill past the editor's edge.
        if (mono) wordPaint.typeface = Typeface.MONOSPACE
        wordPaint.textSize = size
        // One natural space, measured between letters: a bare " "
        // measure in a display face can carry side bearings that
        // stack with the words' own and read as a double space
        // between every word of the motion styles.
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
            // Never break before a piece that closes against the one
            // before it (`);`, `}`): it rides the row it closes, a
            // few pixels past the measure if it must.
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

    /**
     * The largest size at or under [start] where every line wraps inside
     * [width] in at most [maxRows] rows and one line's block stands no
     * taller than [maxBlockHeight]. The ladder keeps going well past the
     * old floor: a very long line, or one very long word, shrinks until
     * it truly fits the card instead of overflowing it, because a small
     * line inside the frame reads better than a large one cut off by it.
     */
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
            // The tallest window of [fitWindowLines] consecutive lines, at
            // this size, must sit inside the frame with room for the
            // header and the watermark.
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

    /**
     * [lineIndex]'s rows centred on [centreX]. [bottomY] is the block's top
     * unless [anchorBottom] (then its bottom) or [centreBlock] (then its
     * middle). Words light in turn at [positionMs]; with no position the whole
     * line is lit, which is the still frame and the neighbours' treatment.
     */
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
        /**
         * The motion style for this line, or null for the options' shared
         * choice. The code editor staging passes its own: typed syntax by
         * default, the listener's motion over it when one is picked.
         */
        motionOverride: LyricMotionStyle? = null,
        /** Set in monospace with syntax colours, the code editor's type. */
        mono: Boolean = false,
        /**
         * Typed styles reveal this line whole whatever the clock says:
         * the code editor's neighbouring lines are the file around the
         * caret, already written.
         */
        forceReveal: Boolean = false,
        /**
         * The generated code line's atoms, parallel to its rows'
         * indices, when this is the code editor staging: the syntax
         * scaffold around the lyric words, coloured per language and
         * standing still while a motion style stages the words over
         * it. Null everywhere else.
         */
        codeAtoms: List<CodeAtom>? = null,
        /**
         * A soft blur over the whole line, the code editor's depth of
         * field for its neighbouring lines and the sung line's
         * reflection. Baked into cached bitmaps or one reflected
         * line, never a per-frame cost over the whole file.
         */
        codeBlurRadius: Float = 0f,
        /**
         * Whether this draw owns the caret: the sung code line does,
         * its reflection and the neighbours do not, so they never
         * move the caret the autocomplete popup hangs from.
         */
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
        // Code motion in another staging draws monospace at 0.82 of
        // the measured size; the row offsets must shrink with it or
        // every word gap stands double.
        val rowScale = if (options.motionStyle == LyricMotionStyle.CodeEditor &&
            codeAtoms == null
        ) {
            0.82f
        } else {
            1f
        }
        // Code motion in another staging sets the words in monospace a
        // shade smaller, inside rows measured for the picked face, so a
        // line that fit its card still fits it as code. The code staging
        // itself measures mono rows at the full size.
        val drawSize = if (syntax && !mono) size * 0.82f else size
        if (syntax) wordPaint.typeface = Typeface.MONOSPACE
        wordPaint.textSize = drawSize
        // The effect slider's strength: 1 is the tuned default, toward
        // 0 the staging fades, toward 2 it doubles. It scales the motion
        // travel by the same amount, so one slider stages both.
        val strength = effectIntensity.coerceIn(0f, 2f)
        // The sung word is bold ink — white on a dark card, black on a
        // light one, never a sleeve accent — whatever weight the rest
        // of the line is set in. Its tone is settled for the whole line,
        // so the outline and shadow tones are too, not per word.
        val colour = colourOverride ?: wordInk
        val colourIsLight = ColorUtils.calculateLuminance(colour) > 0.4
        // No outline: a stroked copy in the opposite tone read as a
        // sticker on light cards. Charcoal or soft white ink, chosen
        // against the surface, with a hair of shadow carries it.
        // The spotlight dims everything but the sung word further than
        // the other effects do; that dimming is its whole staging.
        val dim = if (options.effect == LyricVideoEffect.SPOTLIGHT) {
            SPOTLIGHT_DIM_ALPHA
        } else {
            DIM_ALPHA
        }
        // The wave rides only the line being sung, never the whole block.
        // A code line's clock is its lyric words' clock: the scaffold
        // types at the edges and must not stretch the sung span.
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
        // Where the motion arithmetic reads the clock: the still frame
        // rests sung, the neighbours' sentinels rest at their ends, and
        // nothing samples at infinity.
        // The code line's own clock reaches back to its first atom:
        // the opening syntax may type across a long intro, and
        // clamping the sample to a second before the lyric would
        // show the early opener whole from the first frame.
        val codeStart = codeAtoms?.minOfOrNull { it.word.startMs }
        val motionFloor = minOf(lineStart - 1_000L, codeStart ?: lineStart)
        val motionPosition = when {
            positionMs == null || forceReveal -> lineEnd.toFloat()
            else -> positionMs.coerceIn(
                motionFloor.toFloat(), (lineEnd + 1_000L).toFloat(),
            )
        }
        // Which shadow the paint currently carries, so it is only reset
        // when it changes: 0 the resting edge, 1 glow, 2 shimmer (whose
        // radius moves, so it is set whenever it is the sung word).
        var shadowMode = -1
        fun restingShadow() {
            if (shadowMode == 0) return
            shadowMode = 0
            if (syntax) {
                wordPaint.clearShadowLayer()
                return
            }
            // The word's edge: a soft shadow in the ink's opposite,
            // always, so no pool of colour or patch of sleeve can
            // swallow a letter; the glow and shimmer stage their own.
            if (previewLite) {
                wordPaint.clearShadowLayer()
                return
            }
            wordPaint.setShadowLayer(
                size * 0.025f, 0f, size * 0.012f,
                if (colourIsLight) 0x40000000 else 0x33FFFFFF,
            )
        }
        // The code atom being drawn and its syntax colour, set per
        // word below: a generated line colours each piece by its token
        // kind in the picked language, while code motion in another
        // staging still tokenises the lyric words themselves.
        var currentSyntaxColour: Int? = null
        // One word in a given ink. Syntax words are drawn in their
        // token colours; the rest carry a hairline outline in
        // the opposite tone where the ground is a picture or a mid tone.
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
        // The typed caret, tracked across the rows and drawn last so it
        // stands over the word it is writing.
        var caretX = Float.NaN
        var caretY = 0f
        rows.forEachIndexed { rowIndex, row ->
            val startX = leftX ?: (centreX - row.width * rowScale / 2f)
            row.words.forEachIndexed { position, wordIndex ->
                val word = words[wordIndex]
                val atom = codeAtoms?.getOrNull(wordIndex)
                // The syntax around the words: it stands whole while
                // the words are staged over it, and only a typed
                // reveal writes it in piece by piece.
                val scaffold = atom != null && atom.lyricWordIndex < 0
                // A word's alpha and lift at this moment: dim ink before
                // it is sung, bold full ink while it is, full ink once
                // it has landed. The alpha eases across the word's own
                // span, so lines appear word by word rather than
                // switching on whole.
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
                            // Ink lands inside the first slice of the
                            // word, not across its whole span: easing
                            // over a held word read as late however
                            // exact the stamp was.
                            val easedThrough = ((positionMs - word.startMs) /
                                span.coerceIn(150L, 250L)).coerceIn(0f, 1f)
                            val eased = easedThrough * easedThrough *
                                (3f - 2f * easedThrough)
                            alpha = dim + (1f - dim) * eased
                            rise = when (options.effect) {
                                // The glow lifts the word and lets it settle.
                                LyricVideoEffect.GLOW -> sin(through * Math.PI.toFloat())
                                // The rise starts the word below its place
                                // and brings it up as it fades in: a
                                // negative lift early, none once landed.
                                LyricVideoEffect.RISE -> -(1f - eased) * 2.2f
                                else -> 0f
                            }
                        }
                    }
                }
                // A typed glyph lands at full ink on its onset. The
                // dim-to-full ease above is karaoke staging; over a
                // typewriter reveal it made every character read as
                // arriving late, brightening across its whole word.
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
                // The motion staging for this word, from the shared
                // arithmetic the player reads, at the slider's strength.
                // Lyric words stage by their own index in the line, so
                // the scaffold before them does not shift their phase;
                // the scaffold itself only ever reveals, never travels.
                val motionWordIndex = atom?.lyricWordIndex?.takeIf { it >= 0 }
                    ?: wordIndex
                // Neighbours and the still frame rest whole: the
                // scaffold's closing pieces type after the lyric ends,
                // so sampling them at the line's end would rest them
                // invisible instead of written.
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
                    // A word-colour motion inks the lyric words its own
                    // way over the code; the scaffold keeps its syntax
                    // colours, and every other motion leaves the string
                    // its language's colour.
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
                // The caret tracks the typing in the code staging
                // whatever motion stages the words over it; other
                // stagings show it only for typed reveals.
                if ((motion.isReveal || codeAtoms != null) &&
                    codeCaretOverlay && !forceReveal && positionMs != null
                ) {
                    when {
                        singing -> {
                            // The character in progress is already
                            // revealed from its onset, so the caret
                            // stands past it from the onset too: a
                            // plain ceil left the caret one glyph
                            // behind the typing at every word start.
                            val chars = (floor(through * word.text.length).toInt() + 1)
                                .coerceAtMost(word.text.length)
                            caretX = x + wordWidth *
                                (chars / word.text.length.coerceAtLeast(1))
                            caretY = y
                            codeCaretRowIndex = rowIndex
                        }
                        // Between words the caret rests where the last
                        // keystroke landed, blinking, until the next
                        // word starts typing.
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
                // The word's travel, tilt and swell about its own centre,
                // composing with whatever the effect stages inside it.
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
                    // Whole characters only: a half-typed glyph is a
                    // sweep, not a keystroke.
                    val chars = floor(reveal * word.text.length)
                    val shown = chars / word.text.length.coerceAtLeast(1)
                    canvas.clipRect(
                        x - drawSize * 0.04f, y - drawSize * 1.15f,
                        x + wordWidth * shown, y + drawSize * 0.35f,
                    )
                }
                if (!scaffold && sample.glitch > 0.001f && singing) {
                    // The chromatic split: the word in red and cyan,
                    // offset either way under its own ink.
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
                        // Letter by letter, staggered, only on the word
                        // being sung; the rest of the line rests whole.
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
                        // The word fills with bold ink as it is sung: the
                        // dim word first, then the ink clipped to how
                        // far through the word the vocal has reached.
                        drawWord(
                            word.text, x, y,
                            (DIM_ALPHA * alphaScale * 255).roundToInt()
                                .coerceIn(0, 255),
                            inkColour,
                        )
                        canvas.save()
                        // Stronger sweeps the fill ahead of the vocal and
                        // lays it on fuller; weaker trails it, thinner.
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
                        // The marker pill behind the word, in the accent
                        // laid translucent so the ink on it stays ink.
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
                        // The rule draws itself across the word as it is
                        // sung, thicker with the slider's strength.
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
                // The code editor's block caret blinks softer than a
                // bar: it covers a whole character cell, so a hard
                // blink would strobe the word it is writing.
                if (codeAtoms != null) {
                    if (blink) 205 else 46
                } else {
                    if (blink) 242 else 64
                },
            )
            // A block over the next character cell in the code
            // editor, a thin bar everywhere else.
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


    // ── Chrome ───────────────────────────────────────────────────────────────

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
        // The header sits on the ground itself, artwork included: the
        // same opposite-tone edge the words carry.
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

    /**
     * The LilyBloom mark, mandatory on every lyric video and large
     * enough to read after a social app recompresses it. It sits on a
     * dark pill, so it reads the same on a bright sleeve as on a dark
     * one. Its template position comes from the options; bottom centre
     * is the default and lands exactly where it always has, inside the
     * full card when [baselineOverride] names that card's foot.
     */
    private fun drawFooter(
        target: Canvas,
        forcePill: Boolean = false,
        inkOverride: Int? = null,
        baselineOverride: Float? = null,
    ) {
        var canvas = target
        // The pill is dark on every ground, so the mark on it is white.
        val footerInk = Color.WHITE
        val textSize = footerTextSize
        plainPaint.textSize = textSize
        plainPaint.isFakeBoldText = true
        plainPaint.textAlign = Paint.Align.LEFT
        val label = "LilyBloom Music"
        val textW = plainPaint.measureText(label)
        // The mark keeps its own aspect (512x440, in [footerLogoW]): a
        // guessed wider box stretched the lily flat (gepeng).
        val logoW = footerLogoW
        val logoH = footerLogoH
        val gap = textSize * 0.42f
        val padX = textSize * 0.78f
        val padY = textSize * 0.48f
        val pillW = padX * 2f + logoW + gap + textW
        val pillH = logoH + padY * 2f
        // Everything hangs off the pill's own centre. The old geometry
        // hung off the text baseline instead: the mark's box ended
        // 0.36 text sizes below the baseline, but the pill's bottom
        // was only padY below it, leaving 0.48 of padding over the
        // mark and 0.12 under it. The true-aspect box from the
        // previous fix therefore still sat sunk against the pill's
        // foot, its lower petals riding the pill's curve. Here the
        // pill is logoH + 2*padY tall and the mark and the words are
        // both centred in it, so the padding matches top and bottom.
        // The shared placement moves only the pill's origin: bottom
        // centre keeps the pill's bottom edge where it always sat
        // (padY below the caller's baseline, inside the full card
        // there), and every other template hugs the frame with the
        // same safe margin in every ratio. Preview and export run
        // this painter, so they place the pill identically.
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
        // The standard pill never moves: cache it cropped and blit
        // it, rather than redrawing pill, mark and words over the
        // code staging every preview frame. Calls with their own
        // ink or baseline draw straight through.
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
            // A float destination rect at the mark's true aspect, not
            // integer drawable bounds: rounding each edge on its own
            // could shave a pixel off one side of a ~40px-wide mark.
            scratchRect.set(
                left, centreY - logoH / 2f,
                left + logoW, centreY + logoH / 2f,
            )
            canvas.drawBitmap(logo, null, scratchRect, footerLogoPaint)
        }
        plainPaint.color = ColorUtils.setAlphaComponent(footerInk, 242)
        plainPaint.clearShadowLayer()
        // The words centred on the same line as the mark, by the
        // face's own ascent and descent rather than a guessed offset.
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

    /**
     * The card or panel the words sit in, surfaced as the chosen card
     * style says. Liquid glass is translucent with a lit top edge and a
     * diagonal sheen, so the ground's colour glows through it; solid is
     * an opaque theme surface; tinted carries the sleeve's accent;
     * outline is nearly clear inside its border.
     */
    private fun drawCardPanel(canvas: Canvas, panel: RectF, radius: Float = unit * 0.05f) {
        // A soft shadow lifts the card off the ground in every style.
        shapePaint.style = Paint.Style.FILL
        shapePaint.color = 0x38000000
        scratchRect2.set(
            panel.left, panel.top + unit * 0.014f,
            panel.right, panel.bottom + unit * 0.014f,
        )
        canvas.drawRoundRect(scratchRect2, radius, radius, shapePaint)
        // Over artwork, a translucent panel first lays a scrim in the
        // ink's opposite, so a bright patch of sleeve behind one line
        // cannot swallow it; the chosen surface then sits on that.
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
        // The lit top edge.
        shapePaint.color = 0x59FFFFFF
        canvas.drawRect(
            panel.left + radius * 0.6f, panel.top,
            panel.right - radius * 0.6f, panel.top + (unit * 0.0028f).coerceAtLeast(1.5f),
            shapePaint,
        )
        canvas.restore()
    }

    /**
     * The sleeve inside the card, centre-cropped and filtered, so a large
     * cover stays sharp at the size it is drawn. The bitmap is loaded at
     * card resolution (see [loadLyricVideoCover]); it is never stretched
     * across the frame as a backdrop.
     */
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

    /**
     * Elapsed output milliseconds at [positionMs] on the track clock,
     * sub-millisecond and all, so the progress fill and knob travel at
     * the frame's own pace instead of stepping whole milliseconds.
     */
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

    // ── Background ───────────────────────────────────────────────────────────

    /**
     * The ground outside the card. The colour grounds are the sleeve's
     * dominant colours, a picked colour, or a neutral; the artwork
     * grounds lay the sleeve itself across the frame under a scrim. The
     * sleeve is loaded large, so even the sharp artwork ground is clean
     * at export size, and the ink is sampled from whatever was laid
     * down here (see [groundLuminance]).
     */
    private fun renderBase(): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        when (options.background) {
            LyricVideoBackground.GLASS -> {
                // Deep (or pale) dominant colour with soft pools of the
                // rest of the palette glowing through the glass card.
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
                // The picked colour as picked, falling to a deeper shade
                // of itself at the foot.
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
                // A whisper of the sleeve's accent at the foot, so plain is
                // still this song's plain rather than a blank sheet.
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
            // Mono is the sleeve itself in black and white, sharp as
            // photographed — it used to take the blur path too, which
            // is what made it read as a smudge rather than a photograph.
            LyricVideoBackground.ARTWORK_MONO ->
                drawArtworkGround(canvas, blur = false, mono = true)
            LyricVideoBackground.NOIR -> {
                canvas.drawColor(0xFF0A0A0C.toInt())
                // The palette kept to a whisper, desaturated by the low
                // alpha over near black.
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
                // Pale pools of the palette on porcelain: light and
                // neutral in both themes, the words near black on it.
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

    /**
     * The sleeve across the whole frame, centre-cropped to the frame's
     * shape. Sharp and mono lay the high-resolution sleeve down as
     * photographed (mono only loses its colour); blur starts from that
     * same sharp crop and softens it properly — stepped downscale,
     * then repeated box blur at a radius proportional to the frame —
     * rather than shrinking it to a thumbnail and stretching that back
     * up, which is what made the blurred ground read as blocks. The
     * intermediate size and radius scale with the frame, so the 720p
     * preview and the 1080p export blur by the same relative amount
     * and the preview honestly shows the export's ground. A scrim
     * settles over it, deeper at the head and foot where the header
     * and watermark sit; the ink is then sampled from the result, so
     * a bright sleeve gets near-black words and a dark one white.
     * With no sleeve to lay down, the dominant colour ground stands in.
     * This runs once into the base picture, never per frame.
     */
    private fun drawArtworkGround(canvas: Canvas, blur: Boolean, mono: Boolean) {
        val cover = coverBitmap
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
            // Blurred colour goes grey at the edges; a little saturation
            // back keeps the sleeve's own mood.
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
        // The settling scrim: a wash over the whole frame, deeper where
        // the header and the watermark sit.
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

    /**
     * The mean luminance of [bitmap], sampled on a grid: the ground as
     * the words will meet it, scrim and all. A grid rather than every
     * pixel, because the mean is the same and this runs per painter.
     */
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

        /**
         * The preview neighbours layer's render scale: dim depth of
         * field behind the sung line, warped in software every
         * frame, so it renders well under half resolution and the
         * downscale itself is its blur. The export renders it full.
         */
        const val CODE_PREVIEW_NEIGHBOUR_SCALE = 0.35f

        /** The code preview's frame scale; the export renders full. */
        const val CODE_PREVIEW_RENDER_SCALE = 0.8f

        /** The lily mark's own aspect: ic_lily_white is 512x440. */
        const val FOOTER_LOGO_ASPECT = 512f / 440f

        /** How far above its drawn size the watermark mark is rendered. */
        const val FOOTER_LOGO_SUPERSAMPLE = 4
    }
}

/**
 * The face for the options at [weight], with whether bold must be faked
 * because the family has no true cut that heavy. Built-ins resolve
 * through the shared lyric font catalog; an imported file through the
 * shared store, falling back to the app face if the file has gone or
 * stopped being a font since it was picked, so the export never fails
 * over a font.
 */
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

/**
 * A painter ready to draw, sleeve loaded. [cover] may be handed in when the
 * caller already has it (the studio loads it once and repaints on every
 * option change); otherwise it is fetched the way the share card fetches it.
 */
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

/**
 * The sleeve for the lyric video, sharp first: asked for at
 * [COVER_PX] so the full-frame sharp and mono grounds and the blur's
 * source crop all start from a high-resolution copy, and decoded at
 * no more than that — the request used to name no size at all, so a
 * large source decoded whole and every draw scaled it back down.
 * Memory and disk caching are Coil's, keyed by this same URL and
 * size, so a prefetched sleeve and the studio's own load are one
 * entry and a reopened studio paints from cache instead of the
 * network. The smaller poster load is only the fallback when the
 * large rendition cannot be had. Preview and export share this
 * bitmap, so they cannot disagree about the sleeve either.
 */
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

/**
 * The sleeve size asked for: covers the card at 1080p and gives the
 * full-frame grounds a sharp source to crop or blur from.
 */
internal const val COVER_PX = 1600

/**
 * [src] of [cover], softened for a [frameWidth]x[frameHeight] ground:
 * stepped downscale from the sharp crop (halving keeps detail the
 * blur then spreads, instead of one jump to a thumbnail), then three
 * separable box-blur passes, which together read as a smooth gaussian
 * with no block edges. The intermediate is a quarter of the frame
 * wide, so the radius — and therefore the look — is the same
 * fraction of the frame in preview and export.
 */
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
    // Halve until within twice the target, then land exactly on it:
    // each filtered step averages its neighbourhood, so no aliasing
    // survives into the blur.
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

/**
 * Three in-place separable box-blur passes over [bitmap] (which must
 * be mutable), edges clamped. Sliding-window sums keep each pass
 * linear in the pixel count whatever the radius, and this only ever
 * runs on the quarter-frame intermediate, once per painter. Shared
 * with the loading placeholder, which softens its small sleeve the
 * same way instead of stretching a thumbnail into blocks.
 */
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
