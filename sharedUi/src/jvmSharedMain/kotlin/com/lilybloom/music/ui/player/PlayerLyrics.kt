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


/** Returns true if any character in [text] belongs to a BMP RTL script. */
private fun isRtl(text: String): Boolean {
    var rtlCount = 0
    var ltrCount = 0
    for (ch in text) {
        val code = ch.code
        // Hebrew presentation forms
        if (code in 0xFB1D..0xFB4F) return true
        val dir = Character.getDirectionality(ch)
        when (dir) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtlCount++
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltrCount++
        }
    }
    return rtlCount > ltrCount
}

/** Returns the text direction for [text]: LTR by default, RTL when detected. */
private fun textDirectionFor(text: String): androidx.compose.ui.text.style.TextDirection {
    return if (isRtl(text)) androidx.compose.ui.text.style.TextDirection.Rtl
    else androidx.compose.ui.text.style.TextDirection.Ltr
}

/** Whether [text] carries Arabic-script letters (Persian, Arabic, Urdu…). */
private fun usesArabicScript(text: String): Boolean = text.any { ch ->
    val code = ch.code
    code in 0x0600..0x06FF || code in 0x0750..0x077F ||
        code in 0x08A0..0x08FF || code in 0xFB50..0xFDFF ||
        code in 0xFE70..0xFEFF
}

/** Whether this text should align to the right end of its box. */
private fun alignsRight(text: String, alignEnd: Boolean, laneLocked: Boolean): Boolean =
    if (laneLocked) alignEnd else isRtl(text)

/** Compute per-voice text style with absolute physical alignment based on the voice's own. */
private fun voiceStyle(
    base: TextStyle,
    text: String,
    alignEnd: Boolean,
    laneLocked: Boolean,
): TextStyle = base.copy(
    textAlign = if (alignsRight(text, alignEnd, laneLocked)) TextAlign.Right else TextAlign.Left,
    textDirection = if (isRtl(text)) androidx.compose.ui.text.style.TextDirection.Rtl else androidx.compose.ui.text.style.TextDirection.Ltr,
)

/** How far back the part of the playing line that hasn't been sung yet is held. */
private const val UNSUNG_ALPHA = 0.45f
private const val UNSUNG_ALPHA_STRIP = 0.55f

/** The bloom behind the line being sung, at its very strongest. */
private const val GLOW_ALPHA = 0.62f

/** How far the bloom spreads off a letter. */
private val GLOW_RADIUS = 6.dp

/** Room reserved inside each copy of a line for the halo to spread into. */
private val GLOW_ROOM = 10.dp

/** Applies group alpha while leaving [outset] available for draw overflow. */
private fun Modifier.alphaLayerWithOutset(alpha: () -> Float, outset: Dp): Modifier = drawWithCache {
    val outsetPx = outset.toPx()
    val bounds = Rect(-outsetPx, -outsetPx, size.width + outsetPx, size.height + outsetPx)
    val paint = Paint()
    onDrawWithContent {
        paint.alpha = alpha()
        val canvas = drawContext.canvas
        canvas.saveLayer(bounds, paint)
        try {
            drawContent()
        } finally {
            canvas.restore()
        }
    }
}

/** How the answering vocal is drawn: smaller than the lead and a shade behind it. */
private val BACKING_FONT_SIZE = 23.sp
private val BACKING_LINE_HEIGHT = 29.sp
private const val BACKING_ALPHA = 0.72f

/** How the answering voice comes and goes; see [revealBacking]. am-lyrics opens its. */
private const val BACKING_OPEN_MS = 400

/** Where a lyric line is in its own animation; see [SweptLyricLine]. */
private const val PHASE_BEFORE = 0
private const val PHASE_MOVING = 1
private const val PHASE_AFTER = 2

/** An instrumental break that is playing, so its fill is read off the clock. */
private const val GAP_RUNNING = -1f

/** How far ahead of its first word the answering voice starts to open. */
private const val BACKING_LEAD_MS = 250L
private const val BACKING_CLOSE_MS = 450
private val BACKING_RISE = 6.dp
private const val BACKING_REST_SCALE = 0.94f

/** The words reach full opacity when the room is this far open (1 / 1.6). */
private const val BACKING_FADE_LEAD = 1.6f

/** The romanization or translation hung under each line. */
private val SUB_LYRIC_FONT_SIZE = 20.sp
private val SUB_LYRIC_LINE_HEIGHT = 25.sp
private val SUB_BACKING_FONT_SIZE = 16.sp
private val SUB_BACKING_LINE_HEIGHT = 21.sp
private const val SUB_LYRIC_ALPHA = 0.85f
private val SUB_LYRIC_TUCK = 6.dp
private const val SUB_LYRIC_OPEN_MS = 460
private const val SUB_LYRIC_CLOSE_MS = 260

/** How far the sweep's leading edge fades out instead of ending on a cut. */
private val WIPE_FEATHER = 30.dp

/** How far the word being sung lifts off the line. */
private val WORD_RISE = 2.dp

/** How much further up a row is opened when it holds a word being animated letter by. */
private const val GROW_HEADROOM = 3f

/** The lane kept clear on the far side of a duet line. */
private val DUET_LANE = 44.dp

/** How tall a break stands while it is playing. */
private val GAP_ROW_HEIGHT = 40.dp
private val GAP_ROW_SPACING = 16.dp

/** How the stack falls away either side of the line being sung. */
private val LINE_FALLOFF_ALPHA = floatArrayOf(1f, 0.8f, 0.7f, 0.58f, 0.46f)
private val LINE_FALLOFF_BLUR = arrayOf(0.dp, 1.dp, 1.dp, 1.7.dp, 2.4.dp)

/** The same falloff for a phone, where the sung line is read from the top and the whole. */
private val LINE_FALLOFF_ALPHA_PHONE = floatArrayOf(1f, 0.74f, 0.6f, 0.48f, 0.4f, 0.34f)

/** The shape of the page the lyrics are going to fill. */
private val SKELETON_BLOCKS = listOf(
    floatArrayOf(0.97f, 0.54f),
    floatArrayOf(0.92f, 0.99f, 0.41f),
    floatArrayOf(0.68f),
    floatArrayOf(0.95f, 0.73f),
    floatArrayOf(0.89f, 0.96f, 0.37f),
)

/** Set to the panel's own metrics: a bar stands the cap height of the 34sp the lines are. */
private val SKELETON_BAR = 26.dp
private val SKELETON_LEADING = 15.dp
private val SKELETON_BLOCK_GAP = 35.dp
private const val SKELETON_PERIOD_MS = 1_400

/** What a line reads at while the list is being scrolled by hand. */
private const val BROWSING_ALPHA = 0.8f

/** The playing line sits at 1; the rest sit fractionally back from it. */
private const val INACTIVE_SCALE = 0.98f

/** A line under a finger dips, the way a button does. */
private const val PRESSED_SCALE = 0.96f

/** The break between verses, counted out rather than marked. */
private const val GAP_DOTS = 3
private val GAP_DOT_SIZE = 13.dp
private val GAP_DOT_GAP = 5.dp
private const val GAP_DOT_REST = 0.25f
private const val GAP_REST_SCALE = 0.76f

/** How long the panel takes to settle on a new line, and how far ahead it starts. */
private const val SCROLL_LEAD_MIN_MS = 450L
private const val SCROLL_LEAD_MAX_MS = 600L

/** The curve every handover runs on: away quickly, in slowly and softly. */
private val LYRIC_EASING = CubicBezierEasing(0.41f, 0f, 0.12f, 0.99f)
private const val LYRIC_SETTLE_MS = 400

/** How the rows fan out as the panel moves between lines. */
private const val STAGGER_STEPS = 3
private const val STAGGER_FRACTION = 0.06f

/** One handover: how far the panel is going, and how long it is taking. */
private class ScrollRun(val id: Int, val delta: Float, val durationMs: Int) {
    /** The last row to arrive does so this long after the panel sets off. */
    val spanMs: Float get() = durationMs * (1f + STAGGER_FRACTION * STAGGER_STEPS)
}

/** How long before a line lands the panel starts moving to it. */
private fun scrollLead(lines: List<LyricLine>, positionMs: Long): Long {
    val current = lines.indexOfLast { it.timeMs <= positionMs }
    if (current < 0) return SCROLL_LEAD_MIN_MS
    val next = lines.getOrNull(current + 1) ?: return SCROLL_LEAD_MIN_MS
    val gap = next.timeMs - lines[current].endMs
    return gap.coerceIn(SCROLL_LEAD_MIN_MS, SCROLL_LEAD_MAX_MS)
}

/** How far a finger has to carry the lyric list before the player below it gets out of the. */
private val CONTROLS_SCROLL_SLOP = 20.dp

private const val LYRICS_UNAVAILABLE_HOLD_MS = 5_000L
private const val LYRICS_UNAVAILABLE_FADE_MS = 900
internal sealed interface LyricsTranslationUiState {
    data object Idle : LyricsTranslationUiState
    data object Loading : LyricsTranslationUiState
    data class Ready(val lines: List<LyricLine>) : LyricsTranslationUiState
    data object SameLanguage : LyricsTranslationUiState
}

internal enum class LyricsDisplayMode { Original, Romanized, Translated }

private const val TRANSLATION_MOTION_MS = 540
private const val PARTICLES_PER_VOICE = 18

private data class TranslationParticle(
    val anchor: Offset,
    val drift: Offset,
    val radius: Float,
    val delay: Float,
)

/** Source/status caption, with the provider chooser hung off the caption itself. */
@Composable
internal fun LyricsStatusWithChange(
    status: String,
    /** Present when [status] names something the reader can switch away from. */
    onStatusClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    Row(
        modifier = modifier.additiveChrome(LocalPlayerChrome.current),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.titleMedium,
            color = chromeWhite(0.55f),
            textDecoration = if (onStatusClick != null) TextDecoration.Underline else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .then(
                    if (onStatusClick != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            haptics.play(Haptic.Select)
                            onStatusClick()
                        }
                    } else {
                        Modifier
                    },
                ),
        )
    }
}

internal fun adjustedLyricsPosition(positionMs: Long, offsetMs: Int): Long =
    (positionMs - offsetMs.toLong()).coerceAtLeast(0L)

internal fun adjustedLyricsSeekTarget(lineTimeMs: Long, offsetMs: Int): Long =
    (lineTimeMs + offsetMs.toLong()).coerceAtLeast(0L)

/** The current lyric, one line, directly above the scrubber. */
@Composable
internal fun CurrentLyricStrip(
    lines: List<LyricLine>,
    trackKey: String,
    playhead: LyricPlayhead,
    isPlaying: Boolean,
    durationMs: Long,
    lyricsUnavailable: Boolean,
    loadingText: String,
    onClick: () -> Unit,
) {
    val isSynced = remember(lines) { lines.any { it.timeMs > 0L } }
    var stripRtl by remember { mutableStateOf(false) }
    var activeText by remember { mutableStateOf("") }
    if (isSynced) {
        val clock = rememberLyricClock(trackKey, playhead, isPlaying)
        val index by remember(lines) {
            derivedStateOf { lyricActiveLineIndex(lines, clock.longValue, { it.timeMs }) }
        }
        val current = lines.getOrNull(index)
        val instrumental = current == null || current.isGap
        val firstSung = remember(lines) { lines.indexOfFirst { !it.isGap } }
        val intro = instrumental && firstSung >= 0 && index < firstSung
        val introLines = stringArrayResource(Res.array.lyrics_intro_lines)
        val introLine = remember(trackKey) { introLines.random() }
        activeText = when {
            intro -> introLine
            instrumental -> stringResource(Res.string.instrumental)
            else -> current.text
        }
        stripRtl = isRtl(activeText)
    }

    val align: Alignment = if (stripRtl) Alignment.CenterStart else Alignment.CenterStart

    CompositionLocalProvider(LocalLayoutDirection provides if (stripRtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = 6.dp),
        ) {
            if (lines.isNotEmpty()) {
                CurrentLyricLine(
                    lines = lines,
                    trackKey = trackKey,
                    playhead = playhead,
                    isPlaying = isPlaying,
                    durationMs = durationMs,
                    onClick = onClick,
                    modifier = Modifier
                        .align(align),
                )
            } else if (lyricsUnavailable) {
                LyricsUnavailableLine(
                    trackKey = trackKey,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(align),
                )
            } else {
                LyricsLoadingLine(
                    text = loadingText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(align),
                )
            }
        }
    }
}

/** What the lyrics read the playhead through: the player's latest reading. */
@Stable
internal class LyricPlayhead(
    private val position: ReadOnlyPlaybackPosition,
    private val offsetMs: State<Int>,
) {
    val positionMs: Long get() = lyricWordPositionMs(position.positionMs, offsetMs.value)

    val sampledAtNanos: Long get() = position.sampledAtNanos

    /** Changes whenever the lyrics are meant to jump: the player seeking. */
    val discontinuity: Long
        get() = (position.sampledSeeks.toLong() shl 32) or (offsetMs.value.toLong() and 0xFFFF_FFFFL)

    fun reading(isPlaying: Boolean): LyricClockReading {
        val sampledAt = sampledAtNanos
        return LyricClockReading(
            positionMs = positionMs,
            sampledAtMs = if (sampledAt > 0L) nanosToMs(sampledAt) else Double.NaN,
            discontinuity = discontinuity,
            isPlaying = (position.isPlaying ?: isPlaying) && position.advancing,
        )
    }
}

@Composable
internal fun rememberLyricPlayhead(position: ReadOnlyPlaybackPosition): LyricPlayhead {
    val offset = PlayerSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    return remember(position, offset) { LyricPlayhead(position, offset) }
}

private fun nanosToMs(nanos: Long): Double = nanos / 1_000_000.0

/** The song position, ticking every frame. */
@Composable
private fun rememberLyricClock(
    trackKey: Any,
    playhead: LyricPlayhead,
    isPlaying: Boolean,
    active: Boolean = true,
): MutableLongState {
    val clock = remember(trackKey) {
        mutableLongStateOf(Snapshot.withoutReadObservation { playhead.positionMs })
    }
    val engine = remember(trackKey) { LyricClock(clock.longValue) }

    val foreground = rememberIsForeground()
    LaunchedEffect(engine, playhead, isPlaying, active, foreground) {
        snapshotFlow { playhead.reading(isPlaying) }.collect { reading ->
            engine.observe(reading, nanosToMs(System.nanoTime()), active && foreground)?.let {
                clock.longValue = it
            }
        }
    }

    LaunchedEffect(engine, playhead, isPlaying, active, foreground) {
        if (!isPlaying || !active || !foreground) return@LaunchedEffect
        engine.restart()
        while (true) {
            withFrameNanos { frameNanos ->
                val system = System.nanoTime()
                val now = if (abs(system - frameNanos) < SAME_CLOCK_NANOS) frameNanos else system
                clock.longValue = engine.frame(nanosToMs(now), playhead.reading(isPlaying))
            }
        }
    }
    return clock
}

/** A frame time this close to [System.nanoTime] is on the same clock. */
private const val SAME_CLOCK_NANOS = 250_000_000L

/** The active line staged in the listener's motion style, for other players. */
@Composable
fun MotionLyricLine(
    line: LyricLine,
    position: com.lilybloom.music.playback.ReadOnlyPlaybackPosition,
    isPlaying: Boolean,
    style: TextStyle,
    nextLineStartMs: Long? = null,
    modifier: Modifier = Modifier,
) {
    val offsetMs by PlayerSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    val clock = remember(line.timeMs) {
        mutableLongStateOf(lyricWordPositionMs(position.positionMs, offsetMs))
    }
    LaunchedEffect(line.timeMs, isPlaying, offsetMs) {
        clock.longValue = lyricWordPositionMs(position.positionMs, offsetMs)
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            withFrameNanos { frame ->
                val sampled = position.sampledAtNanos
                val raw = if (sampled > 0L) {
                    position.positionMs + ((frame - sampled) / 1_000_000L).coerceAtLeast(0L)
                } else {
                    position.positionMs
                }
                clock.longValue = lyricWordPositionMs(raw, offsetMs)
            }
        }
    }
    SweptLyricLine(
        line = line,
        clock = clock,
        style = style,
        dimAlpha = 0.35f,
        modifier = modifier,
        maxLines = 3,
        overflow = TextOverflow.Visible,
        nextLineStartMs = nextLineStartMs,
    )
}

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

/** The translate control, sized and lit like every other disc in the player. */
@Composable
internal fun TranslationToggleButton(
    state: LyricsTranslationUiState,
    showingTranslation: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val active = showingTranslation || state is LyricsTranslationUiState.Loading
    val chrome = LocalPlayerChrome.current
    val tint = when {
        !enabled || state is LyricsTranslationUiState.SameLanguage -> chromeWhite(0.42f)
        active -> Color.White.copy(alpha = if (chrome) CHROME_FULL_ALPHA else 1f)
        else -> chromeWhite(0.78f)
    }
    val discAlpha by animateFloatAsState(
        targetValue = if (active) 0.34f else 0.18f,
        label = "translateDisc",
    )
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .additiveChrome(chrome)
            .background(Color.White.copy(alpha = discAlpha))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (state is LyricsTranslationUiState.Loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = tint,
                strokeWidth = 1.7.dp,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Translate,
                contentDescription = stringResource(
                    if (showingTranslation) Res.string.show_original_lyrics
                    else Res.string.translate_lyrics,
                ),
                tint = tint,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/** The left-hand companion to [TranslationToggleButton], producing Latin script. */
@Composable
internal fun RomanizationToggleButton(
    state: LyricsTranslationUiState,
    showingRomanization: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val active = showingRomanization || state is LyricsTranslationUiState.Loading
    val chrome = LocalPlayerChrome.current
    val tint = when {
        !enabled || state is LyricsTranslationUiState.SameLanguage -> chromeWhite(0.42f)
        active -> Color.White.copy(alpha = if (chrome) CHROME_FULL_ALPHA else 1f)
        else -> chromeWhite(0.78f)
    }
    val discAlpha by animateFloatAsState(
        targetValue = if (active) 0.34f else 0.18f,
        label = "romanizeDisc",
    )
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .additiveChrome(chrome)
            .background(Color.White.copy(alpha = discAlpha))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (state is LyricsTranslationUiState.Loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                color = tint,
                strokeWidth = 1.7.dp,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = stringResource(
                    if (showingRomanization) Res.string.show_original_lyrics
                    else Res.string.romanize_lyrics,
                ),
                tint = tint,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/** A short text-material transition: the list and its playback clock stay in place while a. */
@Composable
internal fun LyricsTranslationMotion(
    trigger: Int,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (State<Float>?) -> Unit,
) {
    val progress = remember { Animatable(1f) }
    val foreground = rememberIsForeground()
    var consumedTrigger by remember { mutableIntStateOf(trigger) }
    LaunchedEffect(trigger, reduceMotion, foreground) {
        val changed = trigger != consumedTrigger
        consumedTrigger = trigger
        if (!changed || trigger <= 0 || reduceMotion || !foreground) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = TRANSLATION_MOTION_MS, easing = LinearEasing),
            )
        }
    }

    Box(modifier = modifier) {
        content(progress.asState().takeIf { !reduceMotion && foreground && trigger > 0 })
    }
}

/** Glyph positions are cached at layout time; the shared clock is draw-only. */
private fun Modifier.lyricParticles(
    layout: TextLayoutResult?,
    progress: State<Float>?,
    room: Dp,
): Modifier {
    if (layout == null || progress == null) return this
    return drawWithCache {
        val text = layout.layoutInput.text.text
        val candidates = text.indices.filter { text[it].isLetterOrDigit() }
        val random = Random(text.hashCode())
        val inset = room.toPx()
        val particles = candidates.shuffled(random).take(PARTICLES_PER_VOICE).map { index ->
            val glyph = layout.getBoundingBox(index)
            TranslationParticle(
                anchor = glyph.center + Offset(inset, inset),
                drift = Offset((random.nextFloat() - 0.5f) * 12.dp.toPx(),
                    -(5f + random.nextFloat() * 11f).dp.toPx()),
                radius = (0.65f + random.nextFloat() * 0.65f).dp.toPx(),
                delay = 0.16f * index / text.length.coerceAtLeast(1),
            )
        }
        onDrawWithContent {
            drawContent()
            val value = progress.value
            if (value > 0f && value < 1f) {
                particles.forEach { particle ->
                    val t = ((value - particle.delay) / 0.84f).coerceIn(0f, 1f)
                    val envelope = sin(PI * t).toFloat()
                    val ease = 1f - (1f - t) * (1f - t)
                    val center = particle.anchor + Offset(
                        particle.drift.x * ease,
                        particle.drift.y * ease + 3.dp.toPx() * t * t,
                    )
                    drawCircle(Color.White, particle.radius * 2.7f, center, alpha = envelope * 0.07f)
                    drawCircle(Color.White, particle.radius, center, alpha = envelope * 0.58f)
                }
            }
        }
    }
}

/** Stands in for the lyrics while the lookup is still out. */
@Composable
private fun LyricsSkeleton(modifier: Modifier = Modifier) {
    val sweep = rememberInfiniteTransition(label = "lyricsSkeleton").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(SKELETON_PERIOD_MS, easing = LinearEasing),
        ),
        label = "sweep",
    )
    BoxWithConstraints(
        modifier.padding(top = 40.dp),
    ) {
        val column = maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(SKELETON_BLOCK_GAP)) {
            SKELETON_BLOCKS.forEach { rows ->
                Column(verticalArrangement = Arrangement.spacedBy(SKELETON_LEADING)) {
                    rows.forEach { fraction ->
                        Box(
                            Modifier
                                .fillMaxWidth(fraction)
                                .height(SKELETON_BAR)
                                .clip(RoundedCornerShape(4.dp))
                                .drawWithCache {
                                    val full = column.toPx()
                                    val band = full * 0.45f
                                    val startX = -band + sweep.value * (full + band * 2)
                                    val brush = Brush.horizontalGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.10f),
                                            Color.White.copy(alpha = 0.26f),
                                            Color.White.copy(alpha = 0.10f),
                                        ),
                                        startX = startX,
                                        endX = startX + band,
                                    )
                                    onDrawBehind { drawRect(brush) }
                                },
                        )
                    }
                }
            }
        }
    }
}

/** Shared phone-panel gesture: moving forward through content hides the half player. */
@Composable
internal fun rememberPlayerControlsOnScroll(
    enabled: Boolean = true,
    onReveal: () -> Unit,
    onHide: () -> Unit,
): NestedScrollConnection {
    val controlsSlopPx = with(LocalDensity.current) { CONTROLS_SCROLL_SLOP.toPx() }
    val revealControls by rememberUpdatedState(onReveal)
    val hideControls by rememberUpdatedState(onHide)
    return remember(enabled, controlsSlopPx) {
        object : NestedScrollConnection {
            private var travel = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (enabled && source == NestedScrollSource.UserInput && available.y != 0f) {
                    if (travel != 0f && (travel > 0f) != (available.y > 0f)) travel = 0f
                    travel += available.y
                    if (travel <= -controlsSlopPx) {
                        travel = 0f
                        hideControls()
                    } else if (travel >= controlsSlopPx) {
                        travel = 0f
                        revealControls()
                    }
                }
                return Offset.Zero
            }
        }
    }
}

/** Apple Music's lyrics view: big tight type. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LyricsPanel(
    lines: List<LyricLine>,
    /** Romanized or translated copies of [lines], index for index. */
    subLines: List<LyricLine>? = null,
    trackKey: String,
    playhead: LyricPlayhead,
    /** Whether a lookup for this track is still in flight. */
    looking: Boolean,
    isPlaying: Boolean,
    /** False while the panel is retained offscreen solely as a warm layout. */
    active: Boolean = true,
    onSeekToLine: (Long) -> Unit,
    controlsOpen: Boolean,
    onRevealControls: () -> Unit,
    onHideControls: () -> Unit,
    translationProgress: State<Float>? = null,
    /** Reports whether the lyric list is mid-scroll. */
    onScrollingChange: (Boolean) -> Unit = {},
    /** Whether this platform can turn picked lines into a card at all. */
    canPick: Boolean = false,
    /** Whether the reader is choosing lines to put on a share card. */
    picking: Boolean = false,
    /** Which lines are chosen, as indices into [lines]. */
    picked: Set<Int> = emptySet(),
    /** Long-press on a line: start picking, or fold that line into the pick. */
    onPickLine: (Int) -> Unit = {},
    /** Tap while picking: add or drop that line. */
    onTogglePick: (Int) -> Unit = {},
    /** Holds the sung line in the middle of the panel rather than at its top. */
    centerFocus: Boolean = false,
    focusFraction: Float = 0.5f,
    /** Room panel: smaller type, theme colours, no horizontal bleed. */
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val lyricColor = if (compact) MaterialTheme.colorScheme.onSurface else Color.White
    val panelPlaying = isPlaying && active
    val clock = rememberLyricClock(trackKey, playhead, isPlaying, active)
    val subReveal = rememberSubLyricsReveal(subLines, trackKey)

    val isSynced = remember(lines) { lines.any { it.timeMs > 0L } }
    val duet = remember(lines) { lines.any { it.alignment == LyricAlignment.End } }

    val activeRows by remember(lines, isSynced) {
        derivedStateOf {
            if (!isSynced) emptyList() else activeLyricRows(lines, clock.longValue)
        }
    }
    val scrollLine = activeRows.firstOrNull() ?: -1
    val leadLine by remember(lines, isSynced) {
        derivedStateOf {
            if (!isSynced) {
                -1
            } else {
                activeLyricRows(lines, clock.longValue).firstOrNull() ?: -1
            }
        }
    }
    val focusLine = if (leadLine >= 0) leadLine else scrollLine
    val listState = rememberLazyListState()
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect(onScrollingChange)
    }
    val viewportHeight by remember(listState) {
        derivedStateOf { listState.layoutInfo.viewportSize.height }
    }
    val keepScroll = remember(listState) { keepScrollInList(listState) }
    var browsingByDrag by remember { mutableStateOf(false) }
    val browsing = browsingByDrag || picking
    val onBottomHalfTap: () -> Unit = {
        if (!picking && !listState.isScrollInProgress) {
            onRevealControls()
        }
    }

    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val lyricsBlur by PlayerSettings.lyricsBlur.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()

    val glowing = !reduceAnimation && !reduceDynamicBlur && lyricsBlur &&
        renderEffectBlurSupported

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                browsingByDrag = true
            }
        }
    }

    val controlsOnScroll = rememberPlayerControlsOnScroll(
        onReveal = { if (!picking) onRevealControls() },
        onHide = onHideControls,
    )

    val currentLine by rememberUpdatedState(focusLine)
    val activeOnScreen by remember(listState) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.any { it.index == currentLine }
        }
    }
    LaunchedEffect(browsingByDrag, activeOnScreen, listState.isScrollInProgress, panelPlaying) {
        if (panelPlaying && browsingByDrag && activeOnScreen && !listState.isScrollInProgress) {
            delay(600)
            browsingByDrag = false
        }
    }

    LaunchedEffect(browsingByDrag, listState.isScrollInProgress, panelPlaying) {
        if (panelPlaying && browsingByDrag && !listState.isScrollInProgress) {
            delay(5_000)
            browsingByDrag = false
        }
    }

    var run by remember(lines) { mutableStateOf(ScrollRun(0, 0f, LYRIC_SETTLE_MS)) }
    val since = remember(lines) { mutableFloatStateOf(0f) }
    LaunchedEffect(run.id) {
        if (run.id == 0) return@LaunchedEffect
        animate(
            initialValue = 0f,
            targetValue = run.spanMs,
            animationSpec = tween(run.spanMs.toInt(), easing = LinearEasing),
        ) { value, _ -> since.floatValue = value }
    }
    var placed by remember(trackKey) { mutableStateOf(false) }
    val centered = centerFocus && isSynced
    val focusOffset: (Int) -> Int = { size ->
        if (!centered) {
            0
        } else {
            val info = listState.layoutInfo
            (info.viewportStartOffset + (info.viewportEndOffset - info.viewportStartOffset) * focusFraction).toInt() - size / 2
        }
    }
    LaunchedEffect(focusLine, browsing, controlsOpen, active) {
        if (active && isSynced && !browsing &&
            focusLine >= 0 && focusLine in lines.indices
        ) {
            snapshotFlow { listState.layoutInfo }.first {
                it.viewportSize.height > 0 && (!centered || it.beforeContentPadding > 0)
            }
            val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == focusLine }
            when {
                !placed -> {
                    listState.scrollToItem(focusLine, scrollOffset = -focusOffset(0))
                    if (centered) {
                        listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == focusLine }
                            ?.let { listState.scrollBy((it.offset - focusOffset(it.size)).toFloat()) }
                    }
                    placed = true
                }
                visible != null -> {
                    val span = scrollLead(lines, clock.longValue + LYRIC_LINE_LEAD_BEYOND_WORD_MS).toInt()
                    val distance = (visible.offset - focusOffset(visible.size)).toFloat()
                    run = ScrollRun(run.id + 1, distance, span)
                    listState.animateScrollBy(
                        value = distance,
                        animationSpec = tween(durationMillis = span, easing = LYRIC_EASING),
                    )
                }
                else -> {
                    listState.animateScrollToItem(focusLine, scrollOffset = -focusOffset(0))
                    if (centered) {
                        listState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == focusLine }
                            ?.let {
                                listState.animateScrollBy(
                                    value = (it.offset - focusOffset(it.size)).toFloat(),
                                    animationSpec = tween(LYRIC_SETTLE_MS, easing = LYRIC_EASING),
                                )
                            }
                    }
                }
            }
        }
    }

    if (lines.isEmpty()) {
        val empty = modifier.revealLyricsControlsOnTap(!controlsOpen, onBottomHalfTap)
        if (looking) {
            LyricsSkeleton(empty)
        } else {
            Box(empty, contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(Res.string.no_lyrics_for_track),
                    style = MaterialTheme.typography.titleMedium,
                    color = lyricColor.copy(alpha = 0.6f),
                )
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .then(if (compact) Modifier else Modifier.bleedHorizontally(PLAYER_GUTTER))
            .nestedScroll(controlsOnScroll)
            .nestedScroll(keepScroll)
            .revealLyricsControlsOnTap(!controlsOpen && !picking, onBottomHalfTap)
            .fadingEdges(),
        contentPadding = PaddingValues(
            top = if (centered) {
                with(LocalDensity.current) { viewportHeight.toDp() } * focusFraction
            } else {
                40.dp - GLOW_ROOM
            },
            bottom = with(LocalDensity.current) { viewportHeight.toDp() } * 0.8f,
            start = if (compact) 20.dp else PLAYER_GUTTER - GLOW_ROOM,
            end = if (compact) 20.dp else PLAYER_GUTTER - GLOW_ROOM,
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        itemsIndexed(lines) { index, line ->
            if (!isSynced && isGeniusSectionHeader(line.text)) {
                val sectionTitle = line.text.removePrefix("[").removeSuffix("]").trim()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (index == 0) 6.dp else 24.dp, bottom = 8.dp)
                        .padding(horizontal = GLOW_ROOM),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(lyricColor.copy(alpha = 0.14f))
                            .padding(horizontal = 11.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = sectionTitle.uppercase(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                letterSpacing = 1.3.sp,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                            ),
                            color = lyricColor.copy(alpha = 0.9f),
                        )
                    }
                }
                return@itemsIndexed
            }

            if (!isSynced && line.isGap) {
                Spacer(Modifier.height(14.dp))
                return@itemsIndexed
            }

            val offset = if (scrollLine < 0) 0 else index - scrollLine
            val distance = abs(offset)
            val isActive = isSynced && index in activeRows
            val falloff = if (centerFocus) LINE_FALLOFF_ALPHA else LINE_FALLOFF_ALPHA_PHONE
            val step = distance.coerceAtMost(falloff.lastIndex)
            val blur by animateDpAsState(
                targetValue = when {
                    !isSynced || reduceDynamicBlur || !lyricsBlur || browsing || isActive -> 0.dp
                    else -> LINE_FALLOFF_BLUR[step.coerceAtMost(LINE_FALLOFF_BLUR.lastIndex)]
                },
                animationSpec = tween(LYRIC_SETTLE_MS, easing = LYRIC_EASING),
                label = "lyricBlur",
            )
            val lineAlpha by animateFloatAsState(
                targetValue = when {
                    !isSynced -> 0.95f
                    isActive -> 1f
                    browsing -> BROWSING_ALPHA
                    else -> falloff[step]
                },
                animationSpec = tween(LYRIC_SETTLE_MS, easing = LYRIC_EASING),
                label = "lyricAlpha",
            )
            if (line.isGap) {
                val until = lines.getOrNull(index + 1)?.timeMs ?: line.endMs
                val gapFill = remember(line, until, clock) {
                    derivedStateOf(structuralEqualityPolicy()) {
                        val now = clock.longValue
                        when {
                            now <= line.timeMs -> 0f
                            now >= until -> 1f
                            else -> GAP_RUNNING
                        }
                    }
                }
                val swell by animateFloatAsState(
                    targetValue = if (isActive) 1f else 0f,
                    animationSpec = tween(
                        durationMillis = if (isActive) 400 else 350,
                        easing = LYRIC_EASING,
                    ),
                    label = "gapSwell",
                )
                val instrumental = stringResource(Res.string.instrumental)
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .height((GAP_ROW_HEIGHT + GAP_ROW_SPACING) * swell)
                        .clipToBounds(),
                ) {
                Box(
                    modifier = Modifier
                        .blur(blur, BlurredEdgeTreatment.Unbounded)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = isSynced && !picking) { onSeekToLine(line.timeMs) }
                        .padding(GLOW_ROOM)
                        .size(
                            width = GAP_DOT_SIZE * 3 + GAP_DOT_GAP * 2,
                            height = GAP_DOT_SIZE,
                        )
                        .graphicsLayer {
                            val grow = GAP_REST_SCALE + (1f - GAP_REST_SCALE) * swell
                            scaleX = grow
                            scaleY = grow
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            alpha = lineAlpha * swell
                        }
                        .drawBehind {
                            val span = (until - line.timeMs).coerceAtLeast(1L)
                            val through = gapFill.value.takeUnless { it == GAP_RUNNING }
                                ?: ((clock.longValue - line.timeMs).toFloat() / span).coerceIn(0f, 1f)
                            val radius = GAP_DOT_SIZE.toPx() / 2f
                            val stride = (GAP_DOT_SIZE + GAP_DOT_GAP).toPx()
                            repeat(GAP_DOTS) { dot ->
                                val lit = (through * GAP_DOTS - dot).coerceIn(0f, 1f)
                                drawCircle(
                                    color = lyricColor.copy(
                                        alpha = GAP_DOT_REST + (1f - GAP_DOT_REST) * lit,
                                    ),
                                    radius = radius,
                                    center = Offset(radius + dot * stride, size.height / 2f),
                                )
                            }
                        }
                        .semantics { contentDescription = instrumental },
                )
                }
            } else {
                val alignEnd = duet && line.alignment == LyricAlignment.End
                val lyricsFont = PlayerPlatform.host.rememberLyricsFontFamily()
                val style = if (isSynced) {
                    MaterialTheme.typography.headlineLarge.copy(
                        fontSize = if (compact) 24.sp else 34.sp,
                        lineHeight = if (compact) 31.sp else 41.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = lyricsFont
                            ?: MaterialTheme.typography.headlineLarge.fontFamily,
                        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
                    )
                } else {
                    MaterialTheme.typography.headlineMedium.copy(
                        fontSize = if (compact) 22.sp else 30.sp,
                        lineHeight = if (compact) 29.sp else 38.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = lyricsFont
                            ?: MaterialTheme.typography.headlineMedium.fontFamily,
                        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
                    )
                }
                val sung = offset < 0
                val behind = if (run.delta >= 0f) index - focusLine else focusLine - index
                val staggerDelay = behind.coerceIn(0, STAGGER_STEPS) *
                    STAGGER_FRACTION * run.durationMs
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = when {
                        pressed -> PRESSED_SCALE
                        isActive -> 1f
                        else -> INACTIVE_SCALE
                    },
                    animationSpec = tween(
                        durationMillis = if (pressed) 120 else LYRIC_SETTLE_MS,
                        easing = LYRIC_EASING,
                    ),
                    label = "lyricScale",
                )
                val glow by animateFloatAsState(
                    targetValue = if (isActive && glowing) GLOW_ALPHA else 0f,
                    animationSpec = tween(durationMillis = 420),
                    label = "lyricGlow",
                )
                val shape = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (duet && alignEnd) DUET_LANE else 0.dp,
                        end = if (duet && !alignEnd) DUET_LANE else 0.dp,
                    )
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, 0.5f)
                        alpha = lineAlpha
                        translationY = if (staggerDelay <= 0f) {
                            0f
                        } else {
                            val elapsed = since.floatValue
                            run.delta * (
                                LYRIC_EASING.transform(
                                    (elapsed / run.durationMs).coerceIn(0f, 1f),
                                ) - LYRIC_EASING.transform(
                                    ((elapsed - staggerDelay) / run.durationMs)
                                        .coerceIn(0f, 1f),
                                )
                                )
                        }
                    }
                    .blur(blur, BlurredEdgeTreatment.Unbounded)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        when {
                            index in picked -> lyricColor.copy(alpha = 0.16f)
                            picking -> lyricColor.copy(alpha = 0.05f)
                            else -> Color.Transparent
                        },
                    )
                    .then(
                        if (canPick) {
                            Modifier.combinedClickable(
                                enabled = picking || isSynced,
                                interactionSource = interaction,
                                indication = LocalIndication.current,
                                onLongClick = { onPickLine(index) },
                                onClick = {
                                    if (picking) {
                                        onTogglePick(index)
                                    } else {
                                        onSeekToLine(line.timeMs)
                                    }
                                },
                            )
                        } else {
                            Modifier.clickable(
                                enabled = isSynced,
                                interactionSource = interaction,
                                indication = LocalIndication.current,
                            ) { onSeekToLine(line.timeMs) }
                        },
                    )
                val sub = subReveal.lines?.getOrNull(index)
                val subStyle = style.copy(
                    fontSize = SUB_LYRIC_FONT_SIZE,
                    lineHeight = SUB_LYRIC_LINE_HEIGHT,
                    fontWeight = FontWeight.Bold,
                )
                val backingOpen = line.background?.let { backing ->
                    val due by remember(backing, clock) {
                        derivedStateOf {
                            val now = clock.longValue
                            now >= backing.timeMs - BACKING_LEAD_MS && now < backing.endMs
                        }
                    }
                    val wanted = !isSynced || picking || if (backing.isWordSynced) {
                        due
                    } else {
                        isActive || index == focusLine
                    }
                    animateFloatAsState(
                        targetValue = if (wanted) 1f else 0f,
                        animationSpec = when {
                            reduceAnimation -> tween(0)
                            wanted -> tween(BACKING_OPEN_MS, easing = LYRIC_EASING)
                            else -> tween(
                                BACKING_CLOSE_MS,
                                delayMillis = if (index < focusLine) run.durationMs else 0,
                                easing = FastOutSlowInEasing,
                            )
                        },
                        label = "backingOpen",
                    )
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(modifier = shape) {
                    PanelVoice(
                        line = line,
                        clock = clock,
                        nextLineStartMs = lines.drop(index + 1)
                            .firstOrNull { !it.isGap }?.timeMs,
                        style = voiceStyle(style, line.text, alignEnd, duet),
                        isActive = isActive,
                        sung = sung,
                        synced = isSynced,
                        browsing = browsing,
                        picking = picking,
                        glowAlpha = glow,
                        room = GLOW_ROOM,
                        alignEnd = alignEnd,
                        laneLocked = duet,
                        color = lyricColor,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    sub?.takeIf { it.text.differsFrom(line.text) }?.let { subLine ->
                        PanelVoice(
                            line = subLine,
                            clock = clock,
                            nextLineStartMs = lines.drop(index + 1)
                                .firstOrNull { !it.isGap }?.timeMs,
                            style = voiceStyle(subStyle, subLine.text, alignEnd, laneLocked = true),
                            isActive = isActive,
                            sung = sung,
                            synced = isSynced,
                            browsing = browsing,
                            glowAlpha = 0f,
                            room = 0.dp,
                            alignEnd = alignEnd,
                            laneLocked = true,
                            rise = false,
                            color = lyricColor,
                            translationProgress = translationProgress.takeIf {
                                if (isSynced) abs(index - focusLine) <= 1 else index < 4
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .revealBelow(subReveal.progress)
                                .padding(start = GLOW_ROOM, end = GLOW_ROOM, bottom = GLOW_ROOM)
                                .offset(y = -SUB_LYRIC_TUCK)
                                .graphicsLayer { alpha = SUB_LYRIC_ALPHA },
                        )
                    }
                    line.background?.let { backing ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .then(backingOpen?.let { Modifier.revealBacking(it, alignEnd) } ?: Modifier),
                        ) {
                            PanelVoice(
                                line = backing.withoutBracketPunctuation(),
                                clock = clock,
                                style = voiceStyle(style.copy(
                                    fontSize = BACKING_FONT_SIZE,
                                    lineHeight = BACKING_LINE_HEIGHT,
                                ), backing.text, alignEnd, duet),
                                isActive = isActive,
                                sung = sung,
                                synced = isSynced,
                                browsing = browsing,
                                glowAlpha = 0f,
                                room = 0.dp,
                                alignEnd = alignEnd,
                                laneLocked = duet,
                                rise = false,
                                color = lyricColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = GLOW_ROOM, end = GLOW_ROOM, bottom = GLOW_ROOM)
                                    .graphicsLayer { alpha = BACKING_ALPHA },
                            )
                            sub?.background
                                ?.takeIf { it.text.differsFrom(backing.text) }
                                ?.let { subBacking ->
                                    PanelVoice(
                                        line = subBacking.withoutBracketPunctuation(),
                                        clock = clock,
                                        style = voiceStyle(subStyle.copy(
                                            fontSize = SUB_BACKING_FONT_SIZE,
                                            lineHeight = SUB_BACKING_LINE_HEIGHT,
                                        ), subBacking.text, alignEnd, duet),
                                        isActive = isActive,
                                        sung = sung,
                                        synced = isSynced,
                                        browsing = browsing,
                                        glowAlpha = 0f,
                                        room = 0.dp,
                                        alignEnd = alignEnd,
                                        laneLocked = duet,
                                        rise = false,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .revealBelow(subReveal.progress)
                                            .padding(start = GLOW_ROOM, end = GLOW_ROOM, bottom = GLOW_ROOM)
                                            .offset(y = -SUB_LYRIC_TUCK)
                                            .graphicsLayer { alpha = BACKING_ALPHA * SUB_LYRIC_ALPHA },
                                    )
                                }
                        }
                    }
                }
                }
            }
        }
    }
}

/** One voice of a row in [LyricsPanel] — the lead, or the answering line drawn under it. */
@Composable
private fun PanelVoice(
    line: LyricLine,
    clock: MutableLongState,
    style: TextStyle,
    isActive: Boolean,
    /** Whether the panel has already left this line behind. */
    sung: Boolean,
    /** Whether the source stamps its lines at all. */
    synced: Boolean,
    browsing: Boolean,
    picking: Boolean = false,
    glowAlpha: Float,
    room: Dp,
    /** Whether this line is one of the right-hand voice's; see [LyricAlignment]. */
    alignEnd: Boolean,
    /** When true, alignment is driven by lane (duet) not text direction. */
    laneLocked: Boolean = false,
    translationProgress: State<Float>? = null,
    /** Whether words lift off the line as they are sung. */
    rise: Boolean = true,
    nextLineStartMs: Long? = null,
    color: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    val arabicScript = remember(line.text) { usesArabicScript(line.text) }
    val lyricStyle = if (arabicScript) {
        val vazirmatn = Font(Res.font.vazirmatn_regular)
        remember(style, vazirmatn) { style.copy(fontFamily = FontFamily(vazirmatn)) }
    } else style
    val motionStyle by PlayerSettings.lyricMotionStyle.collectAsStateWithLifecycle()
    val motionLead = rise && motionStyle != LyricMotionStyle.KaraokeSweep
    if ((line.isWordSynced || (motionLead && synced)) && !browsing) {
        val tail by animateFloatAsState(
            targetValue = if (sung) 1f else UNSUNG_ALPHA,
            label = "lyricTail",
        )
        SweptLyricLine(
            line = line,
            clock = clock,
            style = lyricStyle,
            dimAlpha = tail,
            modifier = modifier,
            glowAlpha = glowAlpha,
            glowRoom = room,
            feather = isActive,
            rise = rise,
            alignEnd = alignEnd,
            laneLocked = laneLocked,
            translationProgress = translationProgress,
            color = color,
            motionEnabled = rise,
            nextLineStartMs = nextLineStartMs,
        )
    } else if (line.isWordSynced || (motionLead && synced)) {
        val tail by animateFloatAsState(
            targetValue = if (sung) 1f else UNSUNG_ALPHA,
            label = "lyricTail",
        )
        SweptLyricLine(
            line = line,
            clock = clock,
            style = lyricStyle,
            dimAlpha = tail,
            modifier = modifier,
            glowAlpha = glowAlpha,
            glowRoom = room,
            feather = isActive,
            rise = rise,
            alignEnd = alignEnd,
            laneLocked = laneLocked,
            translationProgress = translationProgress,
            color = color,
            motionEnabled = rise,
            nextLineStartMs = nextLineStartMs,
        )
    } else {
        val lit by animateFloatAsState(
            targetValue = if (!synced || sung || isActive) 1f else UNSUNG_ALPHA,
            label = "lyricLit",
        )
        var layout by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }
        Text(
            text = line.text,
            style = lyricStyle,
            color = color.copy(alpha = lit),
            onTextLayout = { layout = it },
            modifier = modifier.lyricParticles(layout, translationProgress, room).padding(room),
        )
    }
}

/** What [LyricsPanel] draws under each line, and how far it has opened. */
private class SubLyricsReveal(
    val progress: State<Float>,
    lines: State<List<LyricLine>?>,
) {
    /** Held through the collapse, so the words fold away rather than vanish. */
    val lines: List<LyricLine>? by lines
}

@Composable
private fun rememberSubLyricsReveal(target: List<LyricLine>?, trackKey: String): SubLyricsReveal {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val shown = remember(trackKey) { mutableStateOf(target) }
    val progress = remember(trackKey) { Animatable(if (target != null) 1f else 0f) }
    LaunchedEffect(target, trackKey, reduceAnimation) {
        if (reduceAnimation) {
            shown.value = target
            progress.snapTo(if (target != null) 1f else 0f)
            return@LaunchedEffect
        }
        if (shown.value != null && shown.value !== target && progress.value > 0f) {
            progress.animateTo(0f, tween(SUB_LYRIC_CLOSE_MS, easing = FastOutSlowInEasing))
        }
        if (target != null) {
            shown.value = target
            progress.animateTo(1f, tween(SUB_LYRIC_OPEN_MS, easing = LYRIC_EASING))
        } else {
            shown.value = null
        }
    }
    return remember(trackKey) { SubLyricsReveal(progress.asState(), shown) }
}

/** Opens downward out of the line above: the height grows from nothing while the words. */
private fun Modifier.revealBelow(progress: State<Float>): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val open = progress.value
        val height = (placeable.height * open).roundToInt()
        layout(placeable.width, height) {
            placeable.placeWithLayer(0, 0) {
                translationY = -placeable.height * (1f - open) * 0.6f
                alpha = open * open
            }
        }
    }

/** Opens the answering voice under its lead as [progress] runs from 0 to 1. */
private fun Modifier.revealBacking(progress: State<Float>, alignEnd: Boolean): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val open = progress.value
        val rise = BACKING_RISE.toPx()
        layout(placeable.width, (placeable.height * open).roundToInt()) {
            placeable.placeWithLayer(0, 0) {
                alpha = (open * BACKING_FADE_LEAD).coerceAtMost(1f)
                translationY = rise * (1f - open)
                val grow = BACKING_REST_SCALE + (1f - BACKING_REST_SCALE) * open
                scaleX = grow
                scaleY = grow
                transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, 0f)
            }
        }
    }

private fun String.differsFrom(original: String): Boolean =
    trim().lowercase(Locale.ROOT) != original.trim().lowercase(Locale.ROOT)

/** The answering vocal without the parentheses every text-only source wraps it in. */
private fun LyricLine.withoutBracketPunctuation(): LyricLine = copy(
    text = text.stripParens(),
    words = words.mapNotNull { word -> word.withoutChars { it == '(' || it == ')' } },
)

private fun String.stripParens(): String = replace("(", "").replace(")", "").trim()

/** The strip's fixed line box — about what Latin type at 16sp makes of itself. */
private val STRIP_LINE_HEIGHT = 24.sp

/** How much of a line's own length it spends fading out at the end, clamped to this range. */
private const val LYRIC_FADE_FRACTION = 0.28f
private const val LYRIC_FADE_MIN_MS = 160f
private const val LYRIC_FADE_MAX_MS = 700f

private const val STRIP_SCROLL_START = 0.12f
private const val STRIP_SCROLL_END = 0.82f
private val STRIP_EDGE_FADE = 22.dp

/** Zenith's eased travel, with a hold at each end of the scroll window. */
private fun stripScrollAmount(positionMs: Long, startMs: Long, endMs: Long): Float {
    if (endMs <= startMs) return 0f
    val progress = (positionMs - startMs).toFloat() / (endMs - startMs)
    val t = ((progress - STRIP_SCROLL_START) / (STRIP_SCROLL_END - STRIP_SCROLL_START)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Measures the actual text before clipping it to the row's available width. */
@Composable
private fun Modifier.lyricStripScroll(
    rtl: Boolean,
    rasterizeText: Boolean,
    amount: () -> Float,
): Modifier {
    val overflow = remember { mutableFloatStateOf(0f) }
    return this
        .drawWithCache {
            val outset = GLOW_ROOM.toPx()
            val bounds = Rect(0f, -outset, size.width, size.height + outset)
            val paint = Paint()
            val fadeWidth = minOf(STRIP_EDGE_FADE.toPx(), size.width / 3f)
            onDrawWithContent {
                val range = overflow.floatValue
                if (range <= 0f) {
                    drawContent()
                } else if (fadeWidth > 0f) {
                    val consumed = range * amount()
                    val startFade = (consumed / fadeWidth).coerceIn(0f, 1f)
                    val endFade = ((range - consumed) / fadeWidth).coerceIn(0f, 1f)
                    val leftFade = if (rtl) endFade else startFade
                    val rightFade = if (rtl) startFade else endFade
                    val edge = fadeWidth / size.width
                    clipRect(top = bounds.top, bottom = bounds.bottom) {
                        drawContext.canvas.withSaveLayer(bounds, paint) {
                            this@onDrawWithContent.drawContent()
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to Color.White.copy(alpha = 1f - leftFade),
                                    edge to Color.White,
                                    (1f - edge) to Color.White,
                                    1f to Color.White.copy(alpha = 1f - rightFade),
                                ),
                                topLeft = bounds.topLeft,
                                size = bounds.size,
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }
                }
            }
        }
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
            val width = constraints.constrainWidth(placeable.width)
            val range = (placeable.width - width).coerceAtLeast(0).toFloat()
            overflow.floatValue = range
            layout(width, placeable.height) {
                if (range <= 0f || width == 0) {
                    placeable.place(0, 0)
                } else {
                    placeable.placeWithLayer(0, 0) {
                        if (rasterizeText) compositingStrategy = CompositingStrategy.Offscreen
                        val consumed = range * amount()
                        translationX = if (rtl) consumed - range else -consumed
                    }
                }
            }
        }
}

/** The single lyric line above the scrubber. */
@Composable
private fun CurrentLyricLine(
    lines: List<LyricLine>,
    trackKey: Any,
    playhead: LyricPlayhead,
    isPlaying: Boolean,
    durationMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSynced = remember(lines) { lines.any { it.timeMs > 0L } }
    val lyricsFont = PlayerPlatform.host.rememberLyricsFontFamily()
    val stripStyle = MaterialTheme.typography.titleMedium.copy(
        fontFamily = lyricsFont ?: MaterialTheme.typography.titleMedium.fontFamily,
        fontSize = 19.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = STRIP_LINE_HEIGHT,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        ),
    )
    if (!isSynced) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 4.dp),
        ) {
            Icon(
                imageVector = LilyBloomIcons.Instrumental,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(Res.string.open_lyrics),
                style = stripStyle,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = LilyBloomIcons.ChevronRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.size(14.dp),
            )
        }
        return
    }

    val clock = rememberLyricClock(trackKey, playhead, isPlaying)

    val index by remember(lines) {
        derivedStateOf { lyricActiveLineIndex(lines, clock.longValue, { it.timeMs }) }
    }
    val current = lines.getOrNull(index)
    val instrumental = current == null || current.isGap
    val firstSung = remember(lines) { lines.indexOfFirst { !it.isGap } }
    val intro = instrumental && firstSung >= 0 && index < firstSung
    val introLines = stringArrayResource(Res.array.lyrics_intro_lines)
    val introLine = remember(trackKey) { introLines.random() }
    val text = when {
        intro -> introLine
        instrumental -> stringResource(Res.string.instrumental)
        else -> current.text
    }

    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()

    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val lyricsBlur by PlayerSettings.lyricsBlur.collectAsStateWithLifecycle()
    val glowing = !reduceAnimation && !reduceDynamicBlur && lyricsBlur &&
        renderEffectBlurSupported
    val glow by animateFloatAsState(
        targetValue = if (glowing) GLOW_ALPHA else 0f,
        animationSpec = tween(durationMillis = 420),
        label = "stripLyricGlow",
    )
    val stripRtl = isRtl(text)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (stripRtl) Arrangement.End else Arrangement.Start,
        modifier = modifier
            .then(if (glow > 0.01f) Modifier else Modifier.clip(RoundedCornerShape(8.dp)))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        if (instrumental) {
            Icon(
                imageVector = LilyBloomIcons.Instrumental,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        AnimatedContent(
            targetState = Triple(index, current, text),
            transitionSpec = {
                val duration = if (reduceAnimation) 0 else 340
                if (reduceAnimation) {
                    (fadeIn(snap()) togetherWith fadeOut(snap())).using(
                        SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> snap() })
                    )
                } else {
                    slideInVertically(animationSpec = tween(duration, easing = FastOutSlowInEasing)) { height -> (height * 0.35f).toInt() }
                        .togetherWith(
                            fadeOut(animationSpec = tween(duration, easing = FastOutSlowInEasing)) +
                                slideOutVertically(animationSpec = tween(duration, easing = FastOutSlowInEasing)) { height -> -(height * 0.35f).toInt() }
                        ).using(
                            SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> tween(duration, easing = FastOutSlowInEasing) })
                        )
                }
            },
            label = "currentLyricTransition",
            modifier = Modifier.weight(1f, fill = false),
        ) { (itemIndex, lineItem, lineText) ->
            val itemInstrumental = lineItem == null || lineItem.isGap
            val stripMotion by PlayerSettings.lyricMotionStyle
                .collectAsStateWithLifecycle()
            val swept = lineItem?.takeIf {
                !itemInstrumental &&
                    (it.isWordSynced || stripMotion != LyricMotionStyle.KaraokeSweep)
            }
            val lineAlpha: () -> Float = {
                val start = lines.getOrNull(itemIndex)?.timeMs ?: 0L
                val end = lines.getOrNull(itemIndex + 1)?.timeMs
                    ?: durationMs.takeIf { it > start }
                    ?: (start + 4_000L)
                val fade = ((end - start) * LYRIC_FADE_FRACTION)
                    .coerceIn(LYRIC_FADE_MIN_MS, LYRIC_FADE_MAX_MS)
                val remaining = (end - clock.longValue).toFloat()
                0.78f * (remaining / fade).coerceIn(0f, 1f)
            }
            val fading = if (!itemInstrumental && swept != null && itemIndex == index && glow > 0.01f) {
                Modifier.alphaLayerWithOutset(alpha = lineAlpha, outset = GLOW_ROOM)
            } else {
                Modifier.graphicsLayer {
                    if (!itemInstrumental) alpha = lineAlpha()
                }
            }
            val scrolling = if (supportsLyricStripMarquee && lineItem != null && !lineItem.isGap) {
                val start = lineItem.timeMs
                val displayEnd = lines.getOrNull(itemIndex + 1)?.timeMs
                    ?: durationMs.takeIf { it > start }
                    ?: (start + 4_000L)
                val sungEnd = swept?.words?.lastOrNull()?.endMs
                val end = if (sungEnd != null && sungEnd > start) minOf(sungEnd, displayEnd) else displayEnd
                val amount = remember(clock, start, end) {
                    derivedStateOf(structuralEqualityPolicy()) {
                        stripScrollAmount(clock.longValue, start, end)
                    }
                }
                fading.lyricStripScroll(rtl = isRtl(lineText), rasterizeText = swept == null) { amount.value }
            } else {
                fading
            }
            if (swept != null) {
                SweptLyricLine(
                    line = swept,
                    clock = clock,
                    nextLineStartMs = lines.drop(itemIndex + 1)
                        .firstOrNull { !it.isGap }?.timeMs,
                    style = voiceStyle(
                        stripStyle,
                        if (supportsLyricStripMarquee) lineText else text,
                        alignEnd = false,
                        laneLocked = false,
                    ),
                    dimAlpha = UNSUNG_ALPHA_STRIP,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    glowAlpha = if (itemIndex == index) glow else 0f,
                    glowLayerOutset = GLOW_ROOM,
                    feather = itemIndex == index,
                    rise = false,
                    modifier = scrolling,
                )
            } else {
                Text(
                    modifier = scrolling,
                    text = lineText,
                    style = voiceStyle(
                        stripStyle.copy(
                            color = if (itemInstrumental) Color.White.copy(alpha = 0.5f) else Color.White
                        ),
                        lineText,
                        alignEnd = false,
                        laneLocked = false,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (!stripRtl) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = LilyBloomIcons.ChevronRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.size(14.dp),
            )
        } else {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = LilyBloomIcons.ChevronRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer { scaleX = -1f },
            )
        }
    }
}

/** Stands in for [CurrentLyricLine] once a lookup has come back empty. */
@Composable
private fun LyricsUnavailableLine(trackKey: Any, modifier: Modifier = Modifier) {
    var visible by remember(trackKey) { mutableStateOf(true) }
    LaunchedEffect(trackKey) {
        delay(LYRICS_UNAVAILABLE_HOLD_MS)
        visible = false
    }
    val alpha by animateFloatAsState(
        targetValue = if (visible) 0.55f else 0f,
        animationSpec = tween(durationMillis = LYRICS_UNAVAILABLE_FADE_MS),
        label = "lyricsUnavailableAlpha",
    )
    Text(
        text = stringResource(Res.string.lyrics_not_available),
        style = MaterialTheme.typography.titleMedium,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .padding(vertical = 4.dp)
            .graphicsLayer { this.alpha = alpha },
    )
}

/** Stands in for [CurrentLyricLine] while a lookup is still in flight. */
@Composable
private fun LyricsLoadingLine(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = Color.White.copy(alpha = 0.55f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(vertical = 4.dp),
    )
}

/** Everything the player shows about a lyric translation or romanization. */
internal class LyricsTranslationUi(
    /** The lines the one-line strip reads: the originals, or their translation. */
    val displayedLyrics: List<LyricLine>,
    /** Drawn small under each original line in the panel; null for none. */
    val subLines: List<LyricLine>?,
    val translationState: LyricsTranslationUiState,
    val romanizationState: LyricsTranslationUiState,
    val showingTranslation: Boolean,
    val showingRomanization: Boolean,
    /** Bumped on every switch between versions — the particle motion's trigger. */
    val transition: Int,
    val reduceMotion: Boolean,
    /** The line naming the lyrics' source, or what the translation is doing. */
    val status: String,
    val toggleTranslation: () -> Unit,
    val toggleRomanization: () -> Unit,
)

/**
 * Portrait's local sub-lyrics state, retained by the host while Glass
 * Stage is up. Bound to one lyric document identity and language.
 */
class LyricsTranslationStateHolder {
    internal var boundIdentity: String? = null
        private set
    internal var boundLanguage: String? = null
        private set
    internal val translationState =
        mutableStateOf<LyricsTranslationUiState>(LyricsTranslationUiState.Idle)
    internal val romanizationState =
        mutableStateOf<LyricsTranslationUiState>(LyricsTranslationUiState.Idle)
    internal val displayMode = mutableStateOf(LyricsDisplayMode.Original)
    internal val transition = mutableIntStateOf(0)
    internal val translationJob = mutableStateOf<Job?>(null)
    internal val romanizationJob = mutableStateOf<Job?>(null)

    internal fun isBoundTo(identity: String, language: String): Boolean =
        boundIdentity == identity && boundLanguage == language

    internal fun bind(identity: String, language: String) {
        if (isBoundTo(identity, language)) return
        boundIdentity = identity
        boundLanguage = language
        translationJob.value?.cancel(); translationJob.value = null
        romanizationJob.value?.cancel(); romanizationJob.value = null
        translationState.value = LyricsTranslationUiState.Idle
        romanizationState.value = LyricsTranslationUiState.Idle
        displayMode.value = LyricsDisplayMode.Original
    }

    /** Ready lines and mode survive; an in-flight fetch does not. */
    internal fun onSurfaceDisposed() {
        translationJob.value?.cancel(); translationJob.value = null
        romanizationJob.value?.cancel(); romanizationJob.value = null
        if (translationState.value is LyricsTranslationUiState.Loading) {
            translationState.value = LyricsTranslationUiState.Idle
        }
        if (romanizationState.value is LyricsTranslationUiState.Loading) {
            romanizationState.value = LyricsTranslationUiState.Idle
        }
        val modeReady = when (displayMode.value) {
            LyricsDisplayMode.Translated ->
                translationState.value is LyricsTranslationUiState.Ready
            LyricsDisplayMode.Romanized ->
                romanizationState.value is LyricsTranslationUiState.Ready
            LyricsDisplayMode.Original -> true
        }
        if (!modeReady) displayMode.value = LyricsDisplayMode.Original
    }
}

/** The translation and romanization state machine behind the lyric panel: which language. */
@Composable
internal fun rememberLyricsTranslation(
    trackId: String,
    lyrics: List<LyricLine>?,
    lyricsSource: LyricsSource?,
    lyricsUnavailable: Boolean,
    /** What the status line says while the lyrics are still being looked up. */
    loadingText: String,
    haptics: Haptics,
    stateHolder: LyricsTranslationStateHolder? = null,
): LyricsTranslationUi {
    val reduceTranslationMotion by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val configuredLocale = appLanguageTag()
    val preferredTranslation by PlayerSettings.translationLanguage.collectAsStateWithLifecycle()
    val translationLanguage = remember(configuredLocale, preferredTranslation) {
        preferredTranslation.ifBlank {
            if (LocaleTags.isChineseTag(configuredLocale)) {
                LocaleTags.translationWireTarget(configuredLocale)
            } else {
                Locale.forLanguageTag(configuredLocale).language.ifBlank { "en" }
            }
        }
    }
    val translationLanguageName = remember(configuredLocale, translationLanguage) {
        translationLanguageName(translationLanguage, Locale.forLanguageTag(configuredLocale))
    }
    val alreadyInLanguageMessage = stringResource(Res.string.lyrics_already_in_language, translationLanguageName)
    val translationUnavailableMessage = stringResource(Res.string.lyrics_translation_unavailable)
    val alreadyRomanizedMessage = stringResource(Res.string.lyrics_already_romanized)
    val romanizationUnavailableMessage = stringResource(Res.string.lyrics_romanization_unavailable)
    // Retained holder, bound to this document identity: an Audio/Video
    // swap keeps it, a new document resets it, Glass Stage never sees it.
    val holder = remember(stateHolder) { stateHolder ?: LyricsTranslationStateHolder() }
    val bound = holder.isBoundTo(trackId, translationLanguage)
    LaunchedEffect(holder, trackId, translationLanguage) {
        holder.bind(trackId, translationLanguage)
    }
    val translationStateHolder = holder.translationState
    var translationState by translationStateHolder
    val romanizationStateHolder = holder.romanizationState
    var romanizationState by romanizationStateHolder
    val lyricsDisplayModeHolder = holder.displayMode
    var lyricsDisplayMode by lyricsDisplayModeHolder
    val showingTranslation = bound && lyricsDisplayMode == LyricsDisplayMode.Translated
    val showingRomanization = bound && lyricsDisplayMode == LyricsDisplayMode.Romanized
    val translationTransitionHolder = holder.transition
    var translationTransition by translationTransitionHolder
    val translationJobHolder = holder.translationJob
    var translationJob by translationJobHolder
    val romanizationJobHolder = holder.romanizationJob
    var romanizationJob by romanizationJobHolder
    DisposableEffect(holder) {
        onDispose { holder.onSurfaceDisposed() }
    }
    val displayedLyrics = when (if (bound) lyricsDisplayMode else LyricsDisplayMode.Original) {
        LyricsDisplayMode.Translated ->
            (translationState as? LyricsTranslationUiState.Ready)?.lines ?: lyrics.orEmpty()
        LyricsDisplayMode.Romanized ->
            (romanizationState as? LyricsTranslationUiState.Ready)?.lines ?: lyrics.orEmpty()
        LyricsDisplayMode.Original -> lyrics.orEmpty()
    }
    val lyricsSubLines = when (if (bound) lyricsDisplayMode else LyricsDisplayMode.Original) {
        LyricsDisplayMode.Translated -> (translationState as? LyricsTranslationUiState.Ready)?.lines
        LyricsDisplayMode.Romanized -> (romanizationState as? LyricsTranslationUiState.Ready)?.lines
        LyricsDisplayMode.Original -> null
    }
    val translationScope = rememberCoroutineScope()
    val toggleTranslation: () -> Unit = toggleTranslation@{
        if (!bound) return@toggleTranslation
        when (val state = translationState) {
            is LyricsTranslationUiState.Ready -> {
                lyricsDisplayMode = if (showingTranslation) {
                    LyricsDisplayMode.Original
                } else {
                    LyricsDisplayMode.Translated
                }
                translationTransition++
                haptics.play(Haptic.Select)
            }
            LyricsTranslationUiState.Loading -> Unit
            LyricsTranslationUiState.SameLanguage -> {
                haptics.play(Haptic.Tap)
                PlayerPlatform.host.showMessage(alreadyInLanguageMessage)
            }
            LyricsTranslationUiState.Idle -> {
                val source = lyrics.orEmpty()
                if (source.isEmpty()) return@toggleTranslation
                haptics.play(Haptic.Tap)
                translationState = LyricsTranslationUiState.Loading
                romanizationJob?.cancel()
                if (romanizationState is LyricsTranslationUiState.Loading) {
                    romanizationState = LyricsTranslationUiState.Idle
                }
                translationJob?.cancel()
                val stateHolder = translationStateHolder
                val modeHolder = lyricsDisplayModeHolder
                val transitionHolder = translationTransitionHolder
                translationJob = translationScope.launch {
                    val result = PlayerPlatform.host.translateLyrics(
                        trackId = trackId,
                        lines = source,
                        targetLanguageTag = translationLanguage,
                    )
                    // A stale flight never writes into a new document.
                    if (!holder.isBoundTo(trackId, translationLanguage)) return@launch
                    when (result) {
                        is LyricsTranslationResult.Translated -> {
                            stateHolder.value = LyricsTranslationUiState.Ready(result.lines)
                            modeHolder.value = LyricsDisplayMode.Translated
                            transitionHolder.intValue++
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                haptics.play(Haptic.ToggleOn)
                            }
                        }
                        is LyricsTranslationResult.SameLanguage -> {
                            stateHolder.value = LyricsTranslationUiState.SameLanguage
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                PlayerPlatform.host.showMessage(alreadyInLanguageMessage)
                            }
                        }
                        LyricsTranslationResult.Unavailable -> {
                            stateHolder.value = LyricsTranslationUiState.Idle
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                PlayerPlatform.host.showMessage(translationUnavailableMessage)
                            }
                        }
                    }
                }
            }
        }
    }
    val toggleRomanization: () -> Unit = toggleRomanization@{
        if (!bound) return@toggleRomanization
        when (val state = romanizationState) {
            is LyricsTranslationUiState.Ready -> {
                lyricsDisplayMode = if (showingRomanization) {
                    LyricsDisplayMode.Original
                } else {
                    LyricsDisplayMode.Romanized
                }
                translationTransition++
                haptics.play(Haptic.Select)
            }
            LyricsTranslationUiState.Loading -> Unit
            LyricsTranslationUiState.SameLanguage -> {
                haptics.play(Haptic.Tap)
                PlayerPlatform.host.showMessage(alreadyRomanizedMessage)
            }
            LyricsTranslationUiState.Idle -> {
                val source = lyrics.orEmpty()
                if (source.isEmpty()) return@toggleRomanization
                haptics.play(Haptic.Tap)
                romanizationState = LyricsTranslationUiState.Loading
                translationJob?.cancel()
                if (translationState is LyricsTranslationUiState.Loading) {
                    translationState = LyricsTranslationUiState.Idle
                }
                romanizationJob?.cancel()
                val stateHolder = romanizationStateHolder
                val modeHolder = lyricsDisplayModeHolder
                val transitionHolder = translationTransitionHolder
                romanizationJob = translationScope.launch {
                    val result = PlayerPlatform.host.romanizeLyrics(
                        trackId = trackId,
                        lines = source,
                        targetLanguageTag = translationLanguage,
                    )
                    // A stale flight never writes into a new document.
                    if (!holder.isBoundTo(trackId, translationLanguage)) return@launch
                    when (result) {
                        is LyricsRomanizationResult.Romanized -> {
                            stateHolder.value = LyricsTranslationUiState.Ready(result.lines)
                            modeHolder.value = LyricsDisplayMode.Romanized
                            transitionHolder.intValue++
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                haptics.play(Haptic.ToggleOn)
                            }
                        }
                        LyricsRomanizationResult.AlreadyRomanized -> {
                            stateHolder.value = LyricsTranslationUiState.SameLanguage
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                PlayerPlatform.host.showMessage(alreadyRomanizedMessage)
                            }
                        }
                        LyricsRomanizationResult.Unavailable -> {
                            stateHolder.value = LyricsTranslationUiState.Idle
                            if (holder.isBoundTo(trackId, translationLanguage)) {
                                PlayerPlatform.host.showMessage(romanizationUnavailableMessage)
                            }
                        }
                    }
                }
            }
        }
    }
    val status = when {
        bound && translationState is LyricsTranslationUiState.Loading ->
            stringResource(Res.string.translating_lyrics_to, translationLanguageName)
        bound && romanizationState is LyricsTranslationUiState.Loading ->
            stringResource(Res.string.romanizing_lyrics)
        showingTranslation ->
            stringResource(Res.string.lyrics_translated_to, translationLanguageName)
        showingRomanization ->
            stringResource(Res.string.lyrics_romanized)
        bound && translationState is LyricsTranslationUiState.SameLanguage ->
            stringResource(Res.string.lyrics_already_in_language, translationLanguageName)
        bound && romanizationState is LyricsTranslationUiState.SameLanguage ->
            stringResource(Res.string.lyrics_already_romanized)
        lyricsSource != null -> stringResource(Res.string.lyrics_by, lyricsSource.label)
        lyricsUnavailable -> stringResource(Res.string.no_lyrics_found)
        lyrics.isNullOrEmpty() -> loadingText
        else -> stringResource(Res.string.lyrics_saved_with_download)
    }

    return LyricsTranslationUi(
        displayedLyrics = displayedLyrics,
        subLines = lyricsSubLines,
        translationState = if (bound) translationState else LyricsTranslationUiState.Idle,
        romanizationState = if (bound) romanizationState else LyricsTranslationUiState.Idle,
        showingTranslation = showingTranslation,
        showingRomanization = showingRomanization,
        transition = translationTransition,
        reduceMotion = reduceTranslationMotion,
        status = status,
        toggleTranslation = toggleTranslation,
        toggleRomanization = toggleRomanization,
    )
}
