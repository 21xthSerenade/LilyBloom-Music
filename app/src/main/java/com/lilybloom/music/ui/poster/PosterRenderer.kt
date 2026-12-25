package com.lilybloom.music.ui.poster

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.ui.replay.Fonts
import com.lilybloom.music.ui.replay.ellipsised
import com.lilybloom.music.ui.replay.loadBitmap
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.ui.watermark.watermarkPillOrigin
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Draws a [PosterScene] to a bitmap, at any size and at any moment of its animation. */
internal class PosterRenderer(
    internal val context: Context,
    scene: PosterScene,
    /** Sleeve bitmaps by song video id; a missing one draws a lettered tile. */
    artwork: Map<String, Bitmap>,
) {
    /** The scene being drawn. */
    @Volatile
    internal var sceneState: PosterScene = scene

    @Volatile
    internal var artworkState: Map<String, Bitmap> = artwork

    internal val activeScene = ThreadLocal<PosterScene>()
    internal val activeArtwork = ThreadLocal<Map<String, Bitmap>>()

    var scene: PosterScene
        get() = activeScene.get() ?: sceneState
        set(value) {
            sceneState = value
        }

    var artwork: Map<String, Bitmap>
        get() = activeArtwork.get() ?: artworkState
        set(value) {
            artworkState = value
        }

    /** One lock for every cache below, held for a whole frame. */
    private val lock = Any()

    /** Guards only the deck jitter roll, which hit tests also read. */
    internal val deckLock = Any()

    /** A renderer over the same scene and sleeves with caches of its own. */
    internal fun snapshot(): PosterRenderer =
        PosterRenderer(context, sceneState, artworkState)

    internal val fonts = Fonts(context)
    internal var palette: List<Int> = emptyList()
    /** The lead sleeve's palette before the hue turn, extracted once. */
    internal var basePalette: List<Int> = emptyList()
    /** The sleeve colour lifted until it reads on a dark card. */
    internal var accent: Int = Color.WHITE
    internal var paletteLead: Bitmap? = null
    internal var paletteHue: Float = Float.NaN
    internal var paletteReady = false

    internal var blurredArtwork: Bitmap? = null
    internal var blurredArtworkFor: Bitmap? = null
    internal var blurredArtworkSmallSide: Int = -1
    internal var blurredArtworkOutW: Int = -1
    internal var blurredArtworkOutH: Int = -1
    internal val cardCache = LinkedHashMap<CardFaceKey, Bitmap>(16, 0.75f, true)
    internal var watermarkCache: Bitmap? = null
    internal var watermarkCacheW: Int = -1
    internal var watermarkCacheH: Int = -1
    internal var watermarkCachePosition: WatermarkPosition? = null
    internal var watermarkCacheLeft: Float = 0f
    internal var watermarkCacheTop: Float = 0f
    internal var personLayer: Bitmap? = null
    internal var personLayerKey: PersonLayerKey? = null
    internal val shadowCache = LinkedHashMap<ShadowKey, Bitmap>(8, 0.75f, true)
    internal var personScaled: Bitmap? = null
    internal var personScaledFor: Bitmap? = null
    internal var personScaledHeight: Int = -1
    internal var splitSubjectScaled: Bitmap? = null
    internal var splitSubjectScaledFor: Bitmap? = null
    internal var splitSubjectScaledWidth: Int = -1
    internal var splitSubjectScaledHeight: Int = -1
    internal var personBlended: Bitmap? = null
    internal var personBlendedFor: Bitmap? = null
    internal var personBlendedAmount: Int = -1
    internal var personBlendedTint: Int = 0
    internal var personBlendedHeight: Int = -1
    internal var sparkleSeed: Long = Long.MIN_VALUE
    internal var sparkles: List<Sparkle> = emptyList()
    internal var bokehSeed: Long = Long.MIN_VALUE
    internal var bokeh: List<BokehLight> = emptyList()
    internal var blurredBackdrop: Bitmap? = null
    internal var blurredBackdropFor: Bitmap? = null
    internal var blurredBackdropAmount: Float = -1f
    internal var blurredSplitPhoto: Bitmap? = null
    internal var blurredSplitPhotoFor: Bitmap? = null
    internal var blurredSplitPhotoAmount: Float = -1f
    internal var grainTile: Bitmap? = null
    // The chosen face, resolved once per choice: building a typeface from
    // an imported file on every frame would stall the preview, and the
    // export must set type in exactly the face the preview showed.
    internal var faceKey: Pair<PosterFont, String?>? = null
    internal var faceRegular: Typeface? = null
    internal var faceBold: Typeface? = null
    internal var watermarkLogo: Bitmap? = null
    internal var watermarkLogoW: Int = -1
    internal var watermarkLogoH: Int = -1
    internal val watermarkLogoPaint = Paint(
        Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG,
    )
    internal val blitPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    internal val facePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    internal val brightnessPaint = Paint()
    internal val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    internal val sparklePath = Path()
    internal val grainPaint = Paint()
    internal var grainShader: BitmapShader? = null
    internal var grainShift: Float = Float.NaN
    internal val cardRect = RectF()
    internal val clipPath = Path()
    internal var glowSprite: Bitmap? = null
    internal var bokehSprite: Bitmap? = null
    internal var shimmerSprite: Bitmap? = null
    internal val spritePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    internal val tintFilters = HashMap<Int, android.graphics.PorterDuffColorFilter>()
    internal var vignetteLayer: Bitmap? = null
    internal var vignetteLayerKey: List<Any?>? = null
    internal val matteCache = LinkedHashMap<List<Any?>, Bitmap>(4, 0.75f, true)
    internal val effectPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    internal val effectPaint2 = Paint(Paint.ANTI_ALIAS_FLAG)
    internal var backdropDrawFor: Bitmap? = null
    internal var backdropDrawCap: Int = -1
    internal var backdropDraw: Bitmap? = null
    internal var splitPhotoDrawFor: Bitmap? = null
    internal var splitPhotoDrawCap: Int = -1
    internal var splitPhotoDraw: Bitmap? = null
    internal var blurCappedFor: Bitmap? = null
    internal var blurCapped: Bitmap? = null
    internal var croppedArtworkFor: Bitmap? = null
    internal var croppedArtworkAspect: Int = -1
    internal var croppedArtwork: Bitmap? = null
    internal var deckSeed: Long = Long.MIN_VALUE
    internal var deckScatter: Float = Float.NaN
    internal var deckJitter: List<FloatArray> = emptyList()

    /** The drawn background at one size, reused frame to frame: it never animates. */
    internal var backgroundCache: Bitmap? = null
    internal var backgroundCacheKey: BackgroundKey? = null

    /** Everything the drawn background reads, compared field by field. */
    internal data class BackgroundKey(
        val width: Int,
        val height: Int,
        val background: PosterBackground,
        val customColor: Int,
        val customGradient: Boolean,
        val customGradientAngleStep: Int,
        val blurStep: Int,
        val hueStep: Int,
        val backdrop: Bitmap?,
        val lead: Bitmap?,
        val personSizeStep: Int,
        val personShiftStep: Int,
        val splitActive: Boolean,
        val splitPhoto: Bitmap?,
        val splitScaleStep: Int,
        val splitOffsetXStep: Int,
        val splitOffsetYStep: Int,
        val splitBrightnessStep: Int,
    )

    internal data class PersonLayerKey(
        val source: Bitmap,
        val width: Int,
        val height: Int,
        val blendStep: Int,
        val accent: Int,
    )

    internal data class ShadowKey(
        val width: Int,
        val height: Int,
        val strengthStep: Int,
    )

    internal data class CardFaceKey(
        val videoId: String,
        val index: Int,
        val width: Int,
        val height: Int,
        val style: PosterCardStyle,
        val tiltStep: Int,
        val sleeve: Bitmap?,
        val title: String,
        val artist: String,
        val durationText: String?,
        val font: PosterFont,
        val importedFontPath: String?,
        val accent: Int,
        val paletteColour: Int,
    )

    init {
        refreshPalette()
    }

    enum class Mode {
        /** Background, cards, person, effect and watermark: the finished poster. */
        FULL,

        /** Only the background, as the still base under a video overlay. */
        BACKGROUND,

        /** Cards, person, effect and watermark on transparency, over a video. */
        OVERLAY,
    }

    fun render(width: Int, height: Int, timeSeconds: Float = 0f, mode: Mode = Mode.FULL): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        renderInto(bitmap, timeSeconds, mode)
        return bitmap
    }

    fun renderInto(bitmap: Bitmap, timeSeconds: Float = 0f, mode: Mode = Mode.FULL) {
        synchronized(lock) { renderIntoLocked(bitmap, timeSeconds, mode) }
    }

    /** One card's place in a frame of [width] by [height]: centre, size and tilt. */
    internal data class CardFrame(
        val videoId: String,
        val centerX: Float,
        val centerY: Float,
        val width: Float,
        val height: Float,
        val rotation: Float,
        /** The card's own turn around its vertical axis, in degrees. */
        val tilt3d: Float = 0f,
    )

    internal fun parseClock(durationText: String?): Int? {
        val parts = durationText?.split(':')?.map { it.trim().toIntOrNull() ?: return null }
            ?: return null
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> null
        }?.takeIf { it > 0 }
    }

    internal fun formatClock(seconds: Int): String =
        "%d:%02d".format(seconds / 60, seconds % 60)

    /** Four-point stars in white and pale gold, twinkling on the poster's clock: a finish. */
    internal data class Sparkle(
        val xShare: Float, val yShare: Float, val baseShare: Float, val gold: Boolean,
    )

    internal data class BokehLight(
        val xShare: Float, val yShare: Float, val radiusShare: Float,
        val colourIndex: Int, val alphaBase: Float,
    )

}
