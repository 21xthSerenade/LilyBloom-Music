package com.lilybloom.music.ui.lyricvideo

import android.graphics.Matrix
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import kotlin.math.cos
import kotlin.math.sin
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.LINE_HEIGHT
import com.lilybloom.music.ui.lyricvideo.LyricVideoPainter.Companion.CODE_LINE_GAP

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
        val activation = codeLineDisplayStartMs(
            active, timed, lyricLineActivationMs(prevStart, start),
        ).toFloat()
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
