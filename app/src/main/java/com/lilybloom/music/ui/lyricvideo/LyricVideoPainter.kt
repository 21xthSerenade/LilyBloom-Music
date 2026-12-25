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
    internal val request: LyricsShareRequest,
    /** The sung lines only, in the order they play. */
    unshiftedLines: List<LyricsShareLine>,
    internal val options: LyricVideoOptions,
    /** Follows the app's theme, so a light-mode video is not a dark card. */
    internal val darkTheme: Boolean,
    cover: Bitmap?,
    /** The stretches of the track that play, for the player card's progress. */
    initialSegments: List<Pair<Long, Long>>,
    /** The studio preview rather than the export: the same painter and the same timing. */
    internal val preview: Boolean = false,
    /** The player's lyric offset: positive delays, negative advances. */
    lyricsOffsetMs: Int = 0,
) : ShareFramePainter {

    /** The sung lines on the offset timeline. Only the lyric stamps move; the audio segments,
     * progress and timer keep the song's own clock, so preview and export carry the player's
     * correction without shifting the sound. */
    internal val lines: List<LyricsShareLine> =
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

    internal fun blurFilterFor(radius: Float): BlurMaskFilter {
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

    internal val unit = min(width, height).toFloat()
    internal val margin = width * 0.08f
    internal val contentWidth = width - margin * 2

    internal val cardRect = RectF(
        width * 0.035f, height * 0.025f, width * 0.965f, height * 0.975f,
    )
    internal val cardPad = unit * 0.06f
    internal val cardStacked = height >= width * 1.2f
    internal val cardArtSize: Float = if (cardStacked) {
        0f
    } else {
        min(cardRect.height() - cardPad * 2 - unit * 0.075f, cardRect.width() * 0.44f)
    }
    internal val cardLyricsWidth: Float = if (cardStacked) {
        cardRect.width() - cardPad * 2
    } else {
        cardRect.width() - cardPad * 2 - cardArtSize - unit * 0.05f
    }

    internal val codePillPad = unit * 0.026f
    internal val codePillArt = unit * 0.092f
    internal val codePillTitleSize = unit * 0.033f
    internal val codePillArtistSize = unit * 0.028f
    internal val codePillTextX =
        unit * 0.045f + codePillPad + codePillArt + unit * 0.026f
    internal val codeProgressY = height * 0.028f + codePillPad +
        codePillTitleSize + codePillArtistSize * 1.35f + unit * 0.014f
    private val codePillBottom = maxOf(
        height * 0.028f + codePillPad + codePillArt,
        codeProgressY + unit * 0.009f + unit * 0.026f * 1.45f,
    ) + codePillPad
    internal val codePillRect = RectF(
        unit * 0.045f, height * 0.028f, width - unit * 0.045f, codePillBottom,
    )
    internal val codeProgressX = codePillTextX
    internal val codeProgressWidth =
        codePillRect.right - codePillPad - codePillTextX
    internal val codePanelRect = RectF(
        -width * 0.07f, -height * 0.05f,
        width * 1.07f, height * 1.05f,
    )
    internal val codeStatusH = unit * 0.046f
    internal val codePad = unit * 0.034f
    private val codeGutter = unit * 0.068f
    internal val codeX = codePanelRect.left + codePad + codeGutter
    private val codeTextWidth = codePanelRect.right - codePad - codeX
    internal val codeAreaTop = codePillBottom + unit * 0.020f
    internal val codeSurfaceTop = codePanelRect.top
    internal val codeAreaBottom = height - codeStatusH

    internal val palette = paletteOf(cover)
    internal val accent: Int = run {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(palette.first(), hsl)
        hsl[1] = hsl[1].coerceIn(0.45f, 0.9f)
        hsl[2] = if (darkTheme) hsl[2].coerceIn(0.68f, 0.8f) else hsl[2].coerceIn(0.32f, 0.45f)
        ColorUtils.HSLToColor(hsl)
    }
    internal val ink: Int = if (darkTheme) 0xFFF5F5F7.toInt() else 0xFF2B2B30.toInt()

    internal val face: Typeface
    internal val fakeBold: Boolean

    init {
        val (resolved, fake) = resolveTypeface(context, options)
        face = resolved
        fakeBold = fake
    }

    internal val wordPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        isFakeBoldText = fakeBold
    }
    internal val plainPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
    }
    internal val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    internal val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    internal val footerLogoPaint = Paint(
        Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG,
    )

    internal val coverBitmap: Bitmap? = cover

    internal val scratchRect = RectF()
    internal val scratchRect2 = RectF()
    internal val scratchSrc = Rect()
    internal val scratchPath = Path()

    internal val codeStagingMatrix = Matrix()
    internal val codeCameraMatrix = Matrix()
    internal val codeScratchMatrix = Matrix()
    internal val codeScratchPoint = FloatArray(2)
    internal val codeSrcCorners = FloatArray(8)
    internal val codeDstCorners = FloatArray(8)

    internal var codeCaretX = Float.NaN
    internal var codeCaretY = 0f
    internal var codeCaretRowIndex = -1

    // The watermark's type and mark sizes, settled once: the mark is
    // pre-rendered for exactly this painter's frame (the 720p preview
    // painter and the export painter each build their own), so the
    // geometry below and the bitmap can never disagree.
    internal val footerTextSize = unit * 0.037f
    internal val footerLogoH = footerTextSize * 1.28f
    internal val footerLogoW = footerLogoH * FOOTER_LOGO_ASPECT

    /** The footer mark, pre-rendered once at [FOOTER_LOGO_SUPERSAMPLE] times its drawn size. */
    internal val footerLogo: Bitmap? by lazy {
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

    internal fun ellipsisedCached(text: String, paint: Paint, maxWidth: Float): String {
        val key = (text.hashCode() * 31 + paint.textSize.toBits()) * 31 +
            maxWidth.toBits()
        ellipsisedCache[key]?.let { return it }
        if (ellipsisedCache.size > 64) ellipsisedCache.clear()
        return ellipsised(text, paint, maxWidth).also { ellipsisedCache[key] = it }
    }

    /** Word and character widths, measured once per face and size. */
    private val measureCache = HashMap<Int, Float>()

    internal fun measureCached(paint: Paint, text: String): Float {
        val key = (text.hashCode() * 31 + paint.textSize.toBits()) * 31 +
            (paint.typeface?.hashCode() ?: 0)
        measureCache[key]?.let { return it }
        if (measureCache.size > 512) measureCache.clear()
        return paint.measureText(text).also { measureCache[key] = it }
    }

    /** The picked stretch's total length, for the progress bars. */
    internal var segmentsTotalMs: Long = initialSegments.sumOf { it.second - it.first }

    /** Last formatted clock second, so a frame rarely formats a string. */
    internal var clockCacheSecond = Long.MIN_VALUE
    internal var clockCacheText = ""

    /** The ground, rendered once; the words' ink is chosen against it. */
    internal val base: Bitmap = renderBase()

    /** The ground's own luminance, sampled from the rendered base rather than assumed from the. */
    private val groundLuminance: Double = sampleLuminance(base)

    /** Whether the ground is a picture rather than a colour. */
    internal val groundBusy: Boolean = options.background == LyricVideoBackground.ARTWORK_BLUR ||
        options.background == LyricVideoBackground.ARTWORK_SHARP ||
        options.background == LyricVideoBackground.ARTWORK_MONO ||
        (options.background == LyricVideoBackground.CUSTOM_IMAGE &&
            options.customImage != null && options.customImageStyle != null)

    /** Whether white words contrast more than near-black ones here. */
    internal val groundDark: Boolean =
        1.05 / (groundLuminance + 0.05) >= (groundLuminance + 0.05) / 0.05

    internal val wordInk: Int = if (groundDark) 0xFFF5F5F7.toInt() else 0xFF2B2B30.toInt()

    /** Ink for words inside a card of the chosen style. */
    internal fun cardInk(): Int = when (options.cardStyle) {
        LyricVideoCardStyle.SOLID -> ink
        LyricVideoCardStyle.PORCELAIN, LyricVideoCardStyle.FROST -> 0xFF2B2B30.toInt()
        LyricVideoCardStyle.NOIR, LyricVideoCardStyle.SMOKE -> 0xFFF5F5F7.toInt()
        else -> wordInk
    }

    /** Ink inside the full-screen card, by the surface the style lays down. */
    internal val fullCardInk: Int
        get() = when (options.cardStyle) {
            LyricVideoCardStyle.SOLID -> ink
            LyricVideoCardStyle.PORCELAIN, LyricVideoCardStyle.FROST -> 0xFF2B2B30.toInt()
            else -> 0xFFF5F5F7.toInt()
        }

    /** Each line's words on the song's clock, word stamps or interpolated. */
    internal val timed: List<List<TimedWord>> = lines.map(::timedWords)

    internal val focusSize by lazy {
        fittedSize(unit * 0.082f, maxRows = 4, maxBlockHeight = height * 0.34f)
    }
    internal val neighbourSize by lazy { focusSize * 0.52f }
    private val lyricsWindow = min(lines.size, LYRICS_WINDOW_LINES).coerceAtLeast(1)
    internal val lyricsSize by lazy {
        fittedSize(unit * 0.058f, maxRows = 3, fitWindowLines = lyricsWindow)
    }
    internal val cardSize by lazy {
        fittedSize(
            unit * 0.052f, maxRows = 3, width = contentWidth * 0.86f,
            maxBlockHeight = unit * 0.052f * LINE_HEIGHT * 3,
        )
    }
    internal val fullCardSize by lazy {
        fittedSize(
            unit * 0.052f, maxRows = 3, width = cardLyricsWidth,
            maxBlockHeight = (if (cardStacked) height * 0.20f else height * 0.42f) * 0.66f,
        )
    }
    internal val fullCardNeighbourSize by lazy { fullCardSize * 0.62f }

    /** Wrapped rows per line at the chosen staging's size, laid out once. */
    internal val focusRows by lazy { lines.indices.map { wrap(it, focusSize, contentWidth) } }
    internal val neighbourRows by lazy {
        lines.indices.map { wrap(it, neighbourSize, contentWidth) }
    }
    internal val lyricsRows by lazy { lines.indices.map { wrap(it, lyricsSize, contentWidth) } }
    internal val cardRows by lazy {
        lines.indices.map { wrap(it, cardSize, contentWidth * 0.86f) }
    }
    internal val cardNextRows by lazy {
        lines.indices.map { wrap(it, cardSize * 0.82f, contentWidth * 0.86f) }
    }
    internal val fullCardRows by lazy {
        lines.indices.map { wrap(it, fullCardSize, cardLyricsWidth) }
    }
    internal val fullCardNeighbourRows by lazy {
        lines.indices.map { wrap(it, fullCardNeighbourSize, cardLyricsWidth) }
    }

    /** One piece of a generated code line as the painter stages it: its segment (text. */
    internal class CodeAtom(
        val segment: CodeSegment,
        val word: TimedWord,
        val lyricWordIndex: Int,
    )

    /** Every line written as syntax in the picked language. */
    internal val codeAtoms: List<List<CodeAtom>> by lazy { buildCodeAtoms().first }
    internal val codeRowGroups: List<List<List<Int>>> by lazy {
        buildCodeAtoms().second
    }
    internal val codeRowIndents: List<List<Int>> by lazy {
        buildCodeAtoms().third
    }

    /** Which file row of each line the lyric itself stands on. */
    internal val codeLyricRowIndex: List<Int> by lazy {
        lines.indices.map { lineIndex ->
            codeScaffoldBefore(
                options.codeLanguage, lineIndex,
                timed.getOrElse(lineIndex) { emptyList() }
                    .firstOrNull()?.text ?: "",
            ).size
        }
    }

    /** The file row number each row of each line carries, 0 for blank. */
    internal val codeRowNumbers: List<List<Int>> by lazy {
        var next = 1
        codeRowGroups.map { groups ->
            groups.map { group ->
                if (group.isEmpty()) 0 else next++
            }
        }
    }

    internal var codeAtomsBuilt:
        Triple<List<List<CodeAtom>>, List<List<List<Int>>>, List<List<Int>>>? = null

    internal val codeWords: List<List<TimedWord>> by lazy {
        codeAtoms.map { atoms -> atoms.map { it.word } }
    }

    internal val codeSize: Float = unit * 0.040f
    internal val codeRows by lazy {
        lines.indices.map { wrapCode(it, codeSize) }
    }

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
    internal enum class Layer { CHROME, NEIGHBOURS, DYNAMIC }

    private var chromeLayer: Bitmap? = null
    /** The still/playing state [chromeLayer] was built for; null is stale. */
    private var chromeStill: Boolean? = null
    private var staticLayer: Bitmap? = null
    private var staticActive = Int.MIN_VALUE
    private var staticStill = false

    /** The code editor's neighbouring lines, their line numbers. */
    internal var codeNeighboursLayer: Bitmap? = null
    internal var codeNeighboursActive = Int.MIN_VALUE
    internal var codeNeighboursStill = false

    internal var codeNeighboursBand = true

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
    internal var codeHeaderLayer: Bitmap? = null

    /** The watermark pill, cached cropped; it never moves either. */
    internal var footerLayer: Bitmap? = null
    internal var footerLayerLeft = 0f
    internal var footerLayerTop = 0f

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

    /** One flexible-camera shot state: scale, drift in code-size units. */
    internal data class FlexShot(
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

    internal val flexBounds = listOf(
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

    /** One wrapped row: word indices into the line. */
    internal class Row(
        val words: List<Int>,
        val offsets: List<Float>,
        val widths: List<Float>,
        val width: Float,
    )

    internal companion object {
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
