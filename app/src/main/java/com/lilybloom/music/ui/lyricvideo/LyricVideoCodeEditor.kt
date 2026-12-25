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
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Layer
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.FlexShot
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.LINE_HEIGHT
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.CODE_WINDOW_LINES
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.CODE_LINE_GAP
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.CODE_PREVIEW_NEIGHBOUR_SCALE


internal fun LyricVideoPainter.drawStaging(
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
internal fun LyricVideoPainter.drawCodeEditor(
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

internal fun LyricVideoPainter.lineStartMs(index: Int): Long? =
    lines.getOrNull(index)?.let { it.startMs ?: it.timing?.timeMs }

/** The flexible shot for [active] at [positionMs]. */
internal fun LyricVideoPainter.flexShot(active: Int, positionMs: Float?): Pair<FlexShot, Float> {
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
internal fun LyricVideoPainter.drawFlexOverlays(canvas: Canvas, shot: FlexShot?) {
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
internal fun LyricVideoPainter.codeSpanProgress(active: Int, positionMs: Float?): Float {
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
internal fun LyricVideoPainter.withCodeStaging(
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
internal fun LyricVideoPainter.codeCameraMatrix(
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
internal fun LyricVideoPainter.drawCodeHeaderPill(canvas: Canvas, positionMs: Float?) {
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
internal fun LyricVideoPainter.drawCodeHeaderPillStill(canvas: Canvas) {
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
internal fun LyricVideoPainter.drawCodeStatusBar(canvas: Canvas) {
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
internal fun LyricVideoPainter.drawCodeStatusPosition(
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
internal fun LyricVideoPainter.drawCodeWavyUnderline(canvas: Canvas, active: Int, activeTop: Float) {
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
internal fun LyricVideoPainter.drawCodeAutocomplete(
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
