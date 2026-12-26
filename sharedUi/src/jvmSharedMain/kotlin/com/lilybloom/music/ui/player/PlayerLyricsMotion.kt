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
