package com.lilybloom.music.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.data.LocaleTags
import com.lilybloom.music.data.lyrics.CharGrowth
import com.lilybloom.music.data.lyrics.isGeniusSectionHeader
import com.lilybloom.music.data.lyrics.GrowingWord
import com.lilybloom.music.data.lyrics.LyricAlignment
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.lyricPlayingPositionMs
import com.lilybloom.music.data.lyrics.lyricTimelinePositionMs
import com.lilybloom.music.data.lyrics.LYRIC_LINE_LEAD_BEYOND_WORD_MS
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.LyricsSource
import com.lilybloom.music.data.lyrics.lyricMotionParticles
import com.lilybloom.music.data.lyrics.lyricMotionWordColor
import com.lilybloom.music.data.lyrics.rustTokenColor
import com.lilybloom.music.data.lyrics.rustTokens
import com.lilybloom.music.data.lyrics.sampleLyricMotion
import com.lilybloom.music.data.lyrics.sampleLyricMotionChar
import com.lilybloom.music.data.lyrics.syntheticLyricLineEndMs
import com.lilybloom.music.data.lyrics.syntheticLyricWords
import com.lilybloom.music.data.lyrics.translationLanguageName
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.Haptics
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.rememberIsForeground
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch


/** A lyric line with the sung part of it lit, the rest dimmed. */
@Composable
internal fun SweptLyricLine(
    line: LyricLine,
    clock: MutableLongState,
    style: TextStyle,
    dimAlpha: Float,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    glowAlpha: Float = 0f,
    glowRadius: Dp = GLOW_RADIUS,
    glowRoom: Dp = 0.dp,
    glowLayerOutset: Dp = 0.dp,
    feather: Boolean = false,
    rise: Boolean = true,
    alignEnd: Boolean = false,
    laneLocked: Boolean = false,
    translationProgress: State<Float>? = null,
    /** What the words are set in — see [PanelVoice] for which lines differ. */
    color: Color = Color.White,
    /** The motion style to stage this line in, or null for the listener's shared choice. */
    motionStyleOverride: LyricMotionStyle? = null,
    motionEnabled: Boolean = true,
    nextLineStartMs: Long? = null,
) {
    val chosenMotion by PlayerSettings.lyricMotionStyle.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val motionStyle = when {
        !motionEnabled -> LyricMotionStyle.KaraokeSweep
        motionStyleOverride != null -> motionStyleOverride
        reduceAnimation -> LyricMotionStyle.KaraokeSweep
        else -> chosenMotion
    }
    val effectiveLine = remember(line, motionStyle) {
        if (motionStyle == LyricMotionStyle.KaraokeSweep || line.words.isNotEmpty()) {
            line
        } else {
            val end = syntheticLyricLineEndMs(
                line.text, line.timeMs,
                line.sungUntilMs ?: line.endMs.takeIf { it > line.timeMs },
            )
            line.copy(words = syntheticLyricWords(line.text, line.timeMs, end))
        }
    }
    val effectiveStyle = remember(style, motionStyle) {
        if (motionStyle == LyricMotionStyle.CodeEditor) {
            style.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = style.fontSize * 0.88f,
            )
        } else {
            style
        }
    }
    val displayText: AnnotatedString = remember(effectiveLine, motionStyle) {
        when (motionStyle) {
            LyricMotionStyle.WordColor -> AnnotatedString.Builder(effectiveLine.text).apply {
                effectiveLine.wordSpans.forEachIndexed { index, span ->
                    if (span.first < span.last + 1) {
                        addStyle(
                            SpanStyle(color = Color(lyricMotionWordColor(index))),
                            span.first,
                            (span.last + 1).coerceAtMost(effectiveLine.text.length),
                        )
                    }
                }
            }.toAnnotatedString()
            LyricMotionStyle.CodeEditor -> AnnotatedString.Builder(effectiveLine.text).apply {
                for (token in rustTokens(effectiveLine.text)) {
                    addStyle(
                        SpanStyle(color = Color(rustTokenColor(token.kind))),
                        token.start,
                        token.end,
                    )
                }
            }.toAnnotatedString()
            else -> AnnotatedString(effectiveLine.text)
        }
    }
    val annotated = motionStyle == LyricMotionStyle.WordColor ||
        motionStyle == LyricMotionStyle.CodeEditor
    var layout by remember(line, motionStyle) { mutableStateOf<TextLayoutResult?>(null) }

    val growth = remember { CharGrowth() }

    val phase = remember(effectiveLine, clock) {
        derivedStateOf(structuralEqualityPolicy()) {
            val now = clock.longValue
            when {
                now < effectiveLine.animatesFromMs -> PHASE_BEFORE
                now > effectiveLine.animatesUntilMs -> PHASE_AFTER
                else -> PHASE_MOVING
            }
        }
    }
    val drawnAt: () -> Long = {
        when (phase.value) {
            PHASE_MOVING -> clock.longValue
            PHASE_BEFORE -> effectiveLine.animatesFromMs - 1
            else -> effectiveLine.animatesUntilMs + 1
        }
    }
    val sweepAt: () -> Long = {
        lyricSweepPositionMs(
            drawnAt(),
            effectiveLine.timeMs,
            effectiveLine.words.lastOrNull()?.endMs ?: effectiveLine.endMs,
            effectiveLine.words.lastOrNull()?.startMs ?: effectiveLine.timeMs,
            nextLineStartMs,
        )
    }

    val room = if (glowRoom > 0.dp) Modifier.padding(glowRoom) else Modifier

    val riseAgainst: (Modifier) -> Modifier = { inner ->
        when {
            motionStyle != LyricMotionStyle.KaraokeSweep -> Modifier
                .drawWithContent {
                    val measured = layout
                    if (measured == null || effectiveLine.words.isEmpty()) {
                        drawContent()
                    } else {
                        motionWith(
                            layout = measured,
                            line = effectiveLine,
                            style = motionStyle,
                            positionMs = sweepAt(),
                            inset = glowRoom.toPx(),
                        )
                    }
                }
                .then(inner)
            !rise -> inner
            else -> Modifier
                .drawWithContent {
                    val measured = layout
                    if (measured == null || line.words.isEmpty()) {
                        drawContent()
                    } else {
                        riseWith(
                            layout = measured,
                            line = line,
                            positionMs = sweepAt(),
                            inset = glowRoom.toPx(),
                            peak = WORD_RISE.toPx(),
                            growth = growth,
                        )
                    }
                }
                .then(inner)
        }
    }

    val sweep = Modifier.drawWithContent {
        val position = sweepAt()
        when {
            position >= effectiveLine.endMs -> drawContent()
            position <= effectiveLine.timeMs -> Unit
            else -> layout?.let {
                val revealed = effectiveLine.revealedChars(position)
                sweepTo(
                    it,
                    if (motionStyle.isReveal) ceil(revealed) else revealed,
                    effectiveLine.sweepSpans,
                    feather && !motionStyle.isReveal,
                )
            }
        }
    }

    val dimModifier = when {
        motionStyle.isReveal -> riseAgainst(room).drawWithContent {
            val position = sweepAt()
            when {
                position >= effectiveLine.endMs -> drawContent()
                position <= effectiveLine.timeMs -> Unit
                else -> layout?.let {
                    sweepTo(
                        it,
                        ceil(effectiveLine.revealedChars(position)),
                        effectiveLine.sweepSpans,
                        feather = false,
                    )
                }
            }
        }
        motionStyle == LyricMotionStyle.Blur && renderEffectBlurSupported ->
            room.blur(
                (style.fontSize.value * 0.10f).dp,
                BlurredEdgeTreatment.Unbounded,
            )
        else -> riseAgainst(room)
    }

    val motionOverlay = if (
        motionStyle == LyricMotionStyle.KaraokeSweep ||
        motionStyle == LyricMotionStyle.WordRise ||
        motionStyle == LyricMotionStyle.Wave ||
        motionStyle == LyricMotionStyle.Zoom ||
        motionStyle == LyricMotionStyle.Blur ||
        motionStyle == LyricMotionStyle.Bounce ||
        motionStyle == LyricMotionStyle.Flip ||
        motionStyle == LyricMotionStyle.Rotate ||
        motionStyle == LyricMotionStyle.WordScale ||
        motionStyle == LyricMotionStyle.WordColor ||
        motionStyle == LyricMotionStyle.Float ||
        motionStyle == LyricMotionStyle.BeatShake ||
        motionStyle == LyricMotionStyle.SplitLetters
    ) {
        Modifier
    } else {
        Modifier.drawWithContent {
            val measured = layout
            if (measured == null || phase.value != PHASE_MOVING) {
                drawContent()
            } else {
                motionOverlay(
                    layout = measured,
                    line = effectiveLine,
                    style = motionStyle,
                    positionMs = sweepAt(),
                    inset = glowRoom.toPx(),
                    ink = color,
                )
            }
        }
    }

    val right = alignsRight(line.text, alignEnd, laneLocked)
    Box(
        modifier.lyricParticles(layout, translationProgress, glowRoom)
            .then(motionOverlay),
        contentAlignment = if (right) AbsoluteAlignment.TopRight else AbsoluteAlignment.TopLeft,
    ) {
        Text(
            text = displayText,
            style = effectiveStyle,
            color = if (annotated) color else color.copy(alpha = dimAlpha),
            maxLines = maxLines,
            overflow = overflow,
            onTextLayout = { layout = it },
            modifier = if (annotated) {
                Modifier.graphicsLayer { alpha = dimAlpha }.then(dimModifier)
            } else {
                dimModifier
            },
        )
        if (glowAlpha > 0.01f) {
            val glowAlphaLayer = if (glowLayerOutset > 0.dp) {
                Modifier.alphaLayerWithOutset(alpha = { glowAlpha }, outset = glowLayerOutset)
            } else {
                Modifier.graphicsLayer { alpha = glowAlpha }
            }
            Text(
                text = displayText,
                style = effectiveStyle,
                color = color,
                maxLines = maxLines,
                overflow = overflow,
                modifier = glowAlphaLayer
                    .blur(glowRadius, BlurredEdgeTreatment.Unbounded)
                    .then(room)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        val measured = layout ?: return@drawWithContent
                        glowGrown(
                            layout = measured,
                            line = line,
                            positionMs = sweepAt(),
                            inset = glowRoom.toPx(),
                            peak = WORD_RISE.toPx(),
                            growth = growth,
                        )
                    },
            )
        }
        Text(
            text = displayText,
            style = effectiveStyle,
            color = color,
            maxLines = maxLines,
            overflow = overflow,
            modifier = riseAgainst(
                Modifier
                    .graphicsLayer {
                        compositingStrategy = if (feather) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                    }
                    .then(room)
                    .then(sweep),
            ),
        )
    }
}

/** Draws this text clipped to the letters of the words being held. */
private fun ContentDrawScope.glowGrown(
    layout: TextLayoutResult,
    line: LyricLine,
    positionMs: Long,
    inset: Float,
    peak: Float,
    growth: CharGrowth,
) {
    if (!line.isGrowing(positionMs)) return
    val em = layout.layoutInput.style.fontSize.toPx()
    val length = layout.layoutInput.text.length
    for (word in line.growingWords) {
        if (positionMs < word.startMs || positionMs > word.restsAtMs) continue
        val span = line.wordSpans[word.index]
        val fall = line.wordFall(word.index, positionMs)
        for (char in span.first..minOf(span.last, length - 1)) {
            word.sampleInto(char - span.first, positionMs, growth)
            if (growth.bloom <= 0.01f) continue
            val visualLine = layout.getLineForOffset(char)
            val from = layout.xOn(char, visualLine, inset)
            val to = layout.xOn(char + 1, visualLine, inset)
            if (to <= from) continue
            val dx = growth.shift * em
            val dy = -growth.rise * peak * fall
            val rowTop = layout.getLineTop(visualLine) + inset
            val bottom = layout.getLineBottom(visualLine) + inset
            val overhang = (to - from) * (growth.scale - 1f) / 2f
            clipRect(
                left = from - overhang + dx,
                top = rowTop - peak * GROW_HEADROOM,
                right = to + overhang + dx,
                bottom = bottom,
            ) {
                translate(left = dx, top = dy) {
                    scale(
                        growth.scale,
                        growth.scale,
                        Offset((from + to) / 2f, (rowTop + bottom) / 2f),
                    ) {
                        this@glowGrown.drawContent()
                    }
                }
                drawRect(
                    color = Color.White.copy(alpha = growth.bloom),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }
}

/** Redraws this row with the word being sung lifted off the line. */
private fun ContentDrawScope.riseWith(
    layout: TextLayoutResult,
    line: LyricLine,
    positionMs: Long,
    inset: Float,
    peak: Float,
    growth: CharGrowth,
) {
    if (!line.isLifted(positionMs)) {
        drawContent()
        return
    }
    val em = layout.layoutInput.style.fontSize.toPx()
    for (visualLine in 0 until layout.lineCount) {
        val lineStart = layout.getLineStart(visualLine)
        val lineEnd = layout.getLineEnd(visualLine, visibleEnd = true)
        val top = layout.getLineTop(visualLine) + inset
        val bottom = layout.getLineBottom(visualLine) + inset
        var at = lineStart
        var edge = layout.getLineLeft(visualLine) + inset
        for (index in line.words.indices) {
            val span = line.wordSpans[index]
            val start = maxOf(span.first, lineStart)
            val end = minOf(span.last + 1, lineEnd)
            if (start >= end) continue
            val held = line.growingAt(index)?.takeIf { positionMs in it.startMs..it.restsAtMs }
            val lift = line.wordLift(index, positionMs)
            if (held == null && lift <= 0.01f) continue
            val from = layout.xOn(start, visualLine, inset)
            val to = layout.xOn(end, visualLine, inset)
            if (to <= from) continue
            if (start > at) sliceRisen(edge, top, from, bottom, 0f)
            if (held != null) {
                growEach(
                    layout, held, line, positionMs, visualLine,
                    start, end, top, bottom, inset, peak, em, growth,
                )
            } else {
                sliceRisen(from, top - peak, to, bottom, -lift * peak)
            }
            at = end
            edge = to
        }
        if (at < lineEnd) {
            sliceRisen(edge, top, layout.getLineRight(visualLine) + inset, bottom, 0f)
        }
    }
}

/** Redraws one held word a letter at a time, each at its own swell and height. */
@Suppress("LongParameterList")
private fun ContentDrawScope.growEach(
    layout: TextLayoutResult,
    word: GrowingWord,
    line: LyricLine,
    positionMs: Long,
    visualLine: Int,
    start: Int,
    end: Int,
    top: Float,
    bottom: Float,
    inset: Float,
    peak: Float,
    em: Float,
    growth: CharGrowth,
) {
    val fall = line.wordFall(word.index, positionMs)
    val first = line.wordSpans[word.index].first
    val ceiling = top - peak * GROW_HEADROOM
    val middle = (top + bottom) / 2f
    for (char in start until end) {
        word.sampleInto(char - first, positionMs, growth)
        val from = layout.xOn(char, visualLine, inset)
        val to = layout.xOn(char + 1, visualLine, inset)
        if (to <= from) continue
        val dx = growth.shift * em
        val dy = -growth.rise * peak * fall
        val overhang = (to - from) * (growth.scale - 1f) / 2f
        clipShiftedDown(
            left = from - overhang + dx,
            top = ceiling,
            right = to + overhang + dx,
            bottom = bottom,
            dy = dy,
        ) {
            translate(left = dx) {
                scale(growth.scale, growth.scale, Offset((from + to) / 2f, middle)) {
                    this@growEach.drawContent()
                }
            }
        }
    }
}


/** Redraws this row with every word staged by [style] at [positionMs]: the rise's slicing. */
private fun ContentDrawScope.motionWith(
    layout: TextLayoutResult,
    line: LyricLine,
    style: LyricMotionStyle,
    positionMs: Long,
    inset: Float,
) {
    val em = layout.layoutInput.style.fontSize.toPx()
    val lineStart = line.words.firstOrNull()?.startMs ?: line.timeMs
    val lineEnd = line.words.lastOrNull()?.endMs ?: line.endMs
    val position = positionMs.toFloat()
    for (visualLine in 0 until layout.lineCount) {
        val lineStartOffset = layout.getLineStart(visualLine)
        val lineEndOffset = layout.getLineEnd(visualLine, visibleEnd = true)
        val top = layout.getLineTop(visualLine) + inset
        val bottom = layout.getLineBottom(visualLine) + inset
        var at = lineStartOffset
        var edge = layout.getLineLeft(visualLine) + inset
        for (index in line.words.indices) {
            val word = line.words[index]
            val span = line.wordSpans[index]
            val start = maxOf(span.first, lineStartOffset)
            val end = minOf(span.last + 1, lineEndOffset)
            if (start >= end) continue
            val sample = sampleLyricMotion(
                style, index, word.startMs, word.endMs,
                lineStart, lineEnd, position,
                wordCharCount = (span.last + 1 - span.first).coerceAtLeast(1),
            )
            val alpha = if (style == LyricMotionStyle.Blur || style.isReveal) {
                1f
            } else {
                sample.alpha
            }
            val splitActive = style == LyricMotionStyle.SplitLetters &&
                positionMs >= word.startMs &&
                positionMs <= word.endMs + 700L
            val resting = !splitActive &&
                abs(sample.dxEm) < 0.001f && abs(sample.dyEm) < 0.001f &&
                abs(sample.scaleX - 1f) < 0.001f &&
                abs(sample.scaleY - 1f) < 0.001f &&
                abs(sample.rotationDeg) < 0.01f && alpha > 0.999f
            if (resting) continue
            val from = layout.xOn(start, visualLine, inset)
            val to = layout.xOn(end, visualLine, inset)
            if (to <= from && !splitActive) continue
            if (start > at) sliceRisen(edge, top, from, bottom, 0f)
            if (splitActive) {
                for (char in start until end) {
                    val charSample = sampleLyricMotionChar(
                        style, index, char - span.first,
                        (span.last + 1 - span.first).coerceAtLeast(1),
                        word.startMs, word.endMs, position,
                    )
                    val charFrom = layout.xOn(char, visualLine, inset)
                    val charTo = layout.xOn(char + 1, visualLine, inset)
                    if (charTo <= charFrom) continue
                    sliceMotion(
                        from = charFrom, to = charTo, top = top, bottom = bottom,
                        em = em,
                        dxEm = charSample.dxEm, dyEm = charSample.dyEm,
                        scaleX = charSample.scaleX, scaleY = charSample.scaleY,
                        rotationDeg = charSample.rotationDeg,
                        alpha = charSample.alpha,
                    )
                }
            } else {
                sliceMotion(
                    from = from, to = to, top = top, bottom = bottom, em = em,
                    dxEm = sample.dxEm, dyEm = sample.dyEm,
                    scaleX = sample.scaleX, scaleY = sample.scaleY,
                    rotationDeg = sample.rotationDeg, alpha = alpha,
                )
            }
            at = end
            edge = to
        }
        if (at < lineEndOffset) {
            sliceRisen(edge, top, layout.getLineRight(visualLine) + inset, bottom, 0f)
        }
    }
}

/** One word's slice, clipped to its room and drawn staged. */
@Suppress("LongParameterList")
private fun ContentDrawScope.sliceMotion(
    from: Float,
    to: Float,
    top: Float,
    bottom: Float,
    em: Float,
    dxEm: Float,
    dyEm: Float,
    scaleX: Float,
    scaleY: Float,
    rotationDeg: Float,
    alpha: Float,
) {
    if (to <= from) return
    val expandX = if (abs(scaleX - 1f) > 0.02f || abs(rotationDeg) > 0.5f ||
        abs(dxEm) > 0.01f
    ) {
        em * 0.20f
    } else {
        0f
    }
    val left = from - expandX
    val right = to + expandX
    val ceiling = top - em * 0.42f
    val floorY = bottom + em * 0.24f
    val pivot = Offset((from + to) / 2f, (top + bottom) / 2f)
    clipRect(left = left, top = ceiling, right = right, bottom = floorY) {
        translate(left = dxEm * em, top = dyEm * em) {
            rotate(rotationDeg, pivot) {
                scale(scaleX, scaleY, pivot) {
                    if (alpha > 0.999f) {
                        this@sliceMotion.drawContent()
                    } else {
                        val paint = Paint()
                        paint.alpha = alpha.coerceIn(0f, 1f)
                        val canvas = drawContext.canvas
                        canvas.saveLayer(
                            Rect(left, ceiling, right, floorY), paint,
                        )
                        try {
                            this@sliceMotion.drawContent()
                        } finally {
                            canvas.restore()
                        }
                    }
                }
            }
        }
    }
}

/** What the staged words cannot carry themselves. */
private fun ContentDrawScope.motionOverlay(
    layout: TextLayoutResult,
    line: LyricLine,
    style: LyricMotionStyle,
    positionMs: Long,
    inset: Float,
    ink: Color,
) {
    val em = layout.layoutInput.style.fontSize.toPx()
    val position = positionMs.toFloat()
    val activeIndex = line.words.indexOfLast { positionMs >= it.startMs }
        .takeIf { it >= 0 && positionMs < line.words[it].endMs }
    val activeBounds: Rect? = activeIndex?.let { index ->
        val span = line.wordSpans[index]
        val visualLine = layout.getLineForOffset(
            span.first.coerceIn(0, (line.text.length - 1).coerceAtLeast(0)),
        )
        val from = layout.xOn(span.first, visualLine, inset)
        val to = layout.xOn(
            (span.last + 1).coerceAtMost(layout.getLineEnd(visualLine, visibleEnd = true)),
            visualLine, inset,
        )
        Rect(
            minOf(from, to),
            layout.getLineTop(visualLine) + inset,
            maxOf(from, to),
            layout.getLineBottom(visualLine) + inset,
        )
    }
    if (style == LyricMotionStyle.Glitch && activeIndex != null &&
        activeBounds != null
    ) {
        val word = line.words[activeIndex]
        val sample = sampleLyricMotion(
            style, activeIndex, word.startMs, word.endMs,
            line.words.first().startMs, line.words.last().endMs, position,
            wordCharCount = word.text.length,
        )
        val split = em * 0.055f * sample.glitch
        drawRect(
            color = Color(0xFFFF3B5C).copy(alpha = 0.34f * sample.glitch),
            topLeft = Offset(activeBounds.left - split, activeBounds.top + em * 0.08f),
            size = androidx.compose.ui.geometry.Size(
                activeBounds.width, activeBounds.height - em * 0.16f,
            ),
        )
        drawRect(
            color = Color(0xFF2DD4FF).copy(alpha = 0.34f * sample.glitch),
            topLeft = Offset(activeBounds.left + split, activeBounds.top + em * 0.08f),
            size = androidx.compose.ui.geometry.Size(
                activeBounds.width, activeBounds.height - em * 0.16f,
            ),
        )
    }
    drawContent()
    if (activeIndex != null && activeBounds != null) {
        val word = line.words[activeIndex]
        when (style) {
            LyricMotionStyle.Underline -> {
                val sample = sampleLyricMotion(
                    style, activeIndex, word.startMs, word.endMs,
                    line.words.first().startMs, line.words.last().endMs, position,
                    wordCharCount = word.text.length,
                )
                if (sample.underline > 0.001f) {
                    val ruleH = (em * 0.055f).coerceAtLeast(2f)
                    drawRect(
                        color = ink.copy(alpha = 0.92f),
                        topLeft = Offset(
                            activeBounds.left,
                            activeBounds.bottom + em * 0.06f,
                        ),
                        size = androidx.compose.ui.geometry.Size(
                            activeBounds.width * sample.underline, ruleH,
                        ),
                    )
                }
            }
            LyricMotionStyle.Particles -> {
                val centre = Offset(
                    activeBounds.center.x,
                    activeBounds.top + em * 0.30f,
                )
                val seed = (line.timeMs / 1000L).toInt() + activeIndex * 131
                val ageMs = position - word.startMs
                for (particle in lyricMotionParticles(seed, ageMs)) {
                    drawCircle(
                        color = Color(particle.colorArgb)
                            .copy(alpha = particle.alpha),
                        radius = (particle.radiusEm * em).coerceAtLeast(1f),
                        center = Offset(
                            centre.x + particle.dxEm * em,
                            centre.y + particle.dyEm * em,
                        ),
                    )
                }
            }
            else -> Unit
        }
    }
    if (style.isReveal && line.text.isNotEmpty()) {
        val revealed = ceil(line.revealedChars(positionMs))
            .coerceIn(0f, line.text.length.toFloat())
        val offset = revealed.toInt()
            .coerceIn(0, (line.text.length - 1).coerceAtLeast(0))
        val visualLine = layout.getLineForOffset(offset)
        val x = horizontalAt(layout, revealed, visualLine, line.sweepSpans) + inset
        val top = layout.getLineTop(visualLine) + inset
        val blink = (positionMs / 530L) % 2L == 0L
        drawRect(
            color = if (style == LyricMotionStyle.CodeEditor) {
                Color(0xFF6EE7B7)
            } else {
                ink
            }.copy(alpha = if (blink) 0.95f else 0.25f),
            topLeft = Offset(x + em * 0.03f, top + em * 0.10f),
            size = androidx.compose.ui.geometry.Size(
                (em * 0.065f).coerceAtLeast(2f), em * 0.92f,
            ),
        )
    }
}

/** Where an offset sits horizontally *on the row it was cut out of*. */
/** Where a character offset sits across a visual line, in pixels. */
private fun TextLayoutResult.xOn(offset: Int, visualLine: Int, inset: Float): Float {
    val lineStart = getLineStart(visualLine)
    val lineEndVisible = getLineEnd(visualLine, visibleEnd = true)
    val lineLeft = getLineLeft(visualLine) + inset
    val lineRight = getLineRight(visualLine) + inset

    val rtl = getParagraphDirection(lineStart.coerceIn(0, (layoutInput.text.length - 1).coerceAtLeast(0))) ==
              androidx.compose.ui.text.style.ResolvedTextDirection.Rtl

    return when {
        offset <= lineStart -> if (rtl) lineRight else lineLeft
        offset >= lineEndVisible -> if (rtl) lineLeft else lineRight
        else -> (getHorizontalPosition(offset, usePrimaryDirection = true) + inset)
            .coerceIn(lineLeft, lineRight)
    }
}

/** One piece of a line, clipped to its own width and drawn at its own height. */
private fun ContentDrawScope.sliceRisen(
    from: Float,
    top: Float,
    to: Float,
    bottom: Float,
    dy: Float,
) {
    if (to <= from) return
    clipShiftedDown(left = from, top = top, right = to, bottom = bottom, dy = dy) {
        this@sliceRisen.drawContent()
    }
}

/** Where a fractional character index sits across a visual line, in pixels. */
private fun horizontalAt(
    layout: TextLayoutResult,
    chars: Float,
    visualLine: Int,
    spans: List<IntRange>,
): Float {
    val lineStart = layout.getLineStart(visualLine)
    val lineEndVisible = layout.getLineEnd(visualLine, visibleEnd = true)
    val lineEndAll = layout.getLineEnd(visualLine, visibleEnd = false)
    val word = spans.firstOrNull { chars >= it.first && chars < it.last + 1 }
    if (word != null && word.first >= lineStart && word.last + 1 <= lineEndVisible) {
        val from = layout.xOn(word.first, visualLine, 0f)
        val to = layout.xOn(word.last + 1, visualLine, 0f)
        return from + (to - from) * (chars - word.first) / (word.last + 1 - word.first)
    }
    val index = chars.toInt().coerceIn(lineStart, lineEndAll)
    val here = layout.xOn(index, visualLine, 0f)
    val rawNext = index + 1
    val textLen = layout.layoutInput.text.length
    val spills: Boolean = layout.getLineForOffset(rawNext.coerceIn(0, textLen)) != visualLine
    val next: Float = if (spills) {
        if (rawNext > lineEndVisible) {
            val rtl = layout.getParagraphDirection(
                visualLine.coerceAtMost(lineEndAll).coerceIn(0, textLen - 1)
            ) == androidx.compose.ui.text.style.ResolvedTextDirection.Rtl
            val farLeft = layout.getLineLeft(visualLine)
            val farRight = layout.getLineRight(visualLine)
            if (rtl) farLeft else farRight
        } else {
            layout.xOn(rawNext.coerceAtMost(lineEndVisible), visualLine, 0f)
        }
    } else {
        layout.xOn(rawNext, visualLine, 0f)
    }
    return here + (next - here) * (chars - index)
}

/** Draws this text clipped to its first [revealedChars] characters. */
private fun ContentDrawScope.sweepTo(
    layout: TextLayoutResult,
    revealedChars: Float,
    spans: List<IntRange>,
    feather: Boolean,
) {
    if (revealedChars <= 0f) return
    val textLen = layout.layoutInput.text.length
    if (revealedChars >= textLen) {
        drawContent()
        return
    }
    val offset = layout.getLineStart(0).coerceIn(0, (layout.layoutInput.text.length - 1).coerceAtLeast(0))
    val rtl = layout.getParagraphDirection(offset) == androidx.compose.ui.text.style.ResolvedTextDirection.Rtl

    for (visualLine in 0 until layout.lineCount) {
        val lineStart = layout.getLineStart(visualLine)
        val lineEndVisible = layout.getLineEnd(visualLine, visibleEnd = true)
        val lineEndAll = layout.getLineEnd(visualLine, visibleEnd = false)

        if (revealedChars <= lineStart) return

        val cut = revealedChars < lineEndAll
        val charPos = if (cut) {
            horizontalAt(layout, revealedChars, visualLine, spans)
        } else {
            if (rtl) layout.getLineLeft(visualLine) else layout.getLineRight(visualLine)
        }

        val lineLeft = layout.getLineLeft(visualLine)
        val lineRight = layout.getLineRight(visualLine)

        val safeCharPos = charPos.coerceIn(lineLeft, lineRight)

        val featherPx = if (feather && cut) {
            minOf(
                WIPE_FEATHER.toPx(),
                if (rtl) lineRight - safeCharPos else safeCharPos - lineLeft,
            )
        } else {
            0f
        }
        val lead = if (rtl) {
            (safeCharPos - featherPx).coerceAtLeast(lineLeft)
        } else {
            (safeCharPos + featherPx).coerceAtMost(lineRight)
        }

        val (clipLeft, clipRight) = if (rtl) {
            lead to lineRight
        } else {
            lineLeft to lead
        }

        if (clipLeft >= clipRight) continue

        val top = layout.getLineTop(visualLine)
        val bottom = layout.getLineBottom(visualLine)
        clipRect(
            left = clipLeft,
            top = top,
            right = clipRight,
            bottom = bottom,
        ) {
            this@sweepTo.drawContent()
        }

        if (featherPx < 0.5f) continue

        clipRect(top = top, bottom = bottom) {
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.White,
                    1f to Color.Transparent,
                    startX = safeCharPos,
                    endX = if (rtl) safeCharPos - featherPx else safeCharPos + featherPx,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }
}
