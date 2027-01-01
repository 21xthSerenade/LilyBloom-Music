package com.lilybloom.music.ui.lyricvideo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Layer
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
    sungActive: Int,
    positionMs: Float?,
    layer: Layer,
    sweepPositionMs: Float? = null,
) {
    val revealMs = sweepPositionMs ?: positionMs
    if (lines.isEmpty()) return
    // During an instrumental the screen already belongs to the next
    // line, so its non-lyric code is typed through the gap. The
    // previous line is drawn dynamically below, not from the cached
    // neighbours, because its closing code is still being typed.
    val active = codeDisplayLineIndex(sungActive, timed, positionMs)
    val instrumentalBridge = active != sungActive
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
    val bandVisible = !instrumentalBridge &&
        (positionMs == null || active > 0 ||
            lyricRowStartMs == null || positionMs >= lyricRowStartMs)
    // The first half of an instrumental types the previous line's
    // closing; the opening of this line follows in the same window.
    val bridgeClosingPhase = instrumentalBridge &&
        revealMs != null &&
        (openingStartMs == null || revealMs < openingStartMs)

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
                codeNeighboursBand != bandVisible ||
                codeNeighboursBridge != instrumentalBridge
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
                    shapePaint.color = 0x59161B22.toInt()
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
                    if (index != active &&
                        !(instrumentalBridge && index == active - 1)
                    ) {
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
                codeNeighboursBridge = instrumentalBridge
            }
        }
        Layer.DYNAMIC -> {
            // The flexible shot's effect channels for this frame, read once here;
            // staging and camera read the same deterministic shot, so preview and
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
                fun drawBridgePreviousLine() {
                    if (!instrumentalBridge) return
                    val index = active - 1
                    if (index !in lines.indices) return
                    val top = activeTop - gap - codeLineHeight(index)
                    lineNumbers(
                        canvas, index, top,
                        (0.58f * 255).roundToInt(), revealMs,
                    )
                    drawLineRows(
                        canvas, index,
                        codeRows.getOrElse(index) { emptyList() },
                        codeSize,
                        centreX = width / 2f, bottomY = top,
                        positionMs = revealMs, alphaScale = 0.58f,
                        anchorBottom = false,
                        colourOverride = Color.WHITE,
                        leftX = codeLineLeftX(index),
                        motionOverride = LyricMotionStyle.CodeEditor,
                        mono = true,
                        codeAtoms = codeAtoms.getOrElse(index) {
                            emptyList()
                        },
                        codeBlurRadius = if (preview) {
                            0f
                        } else {
                            codeSize * 0.030f
                        },
                        codeCaretOverlay = true,
                        codeCaretVisible = bridgeClosingPhase,
                    )
                }
                fun drawContent() {
                    drawNeighbours()
                    drawBridgePreviousLine()
                    val flipY = lyricRowTop + lyricRowH + codeSize * 0.16f
                    val reflectBottom =
                        min(codeAreaBottom, flipY + lyricRowH * 0.5f)
                    // The reflection is a faint alpha-0.13 echo; in the preview it cost
                    // a second full active-line draw every frame.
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
                    if (!instrumentalBridge) {
                        drawCodeWavyUnderline(canvas, active, activeTop)
                        drawCodeAutocomplete(canvas, active, revealMs)
                    }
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
                drawCodeStatusPosition(
                    canvas,
                    if (bridgeClosingPhase) sungActive else active,
                    positionMs,
                )
            }
            if (!previewLite) {
                drawCodeHeaderPill(canvas, positionMs)
                drawFooter(canvas)
            }
        }
    }
}
