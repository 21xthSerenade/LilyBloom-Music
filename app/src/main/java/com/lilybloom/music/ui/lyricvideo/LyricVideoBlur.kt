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

/** [src] of [cover], softened for a [frameWidth]x[frameHeight] ground. */
internal fun smoothBlurredCrop(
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
