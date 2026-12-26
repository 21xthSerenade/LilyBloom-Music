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
import androidx.compose.runtime.MutableFloatState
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

/** One row of [LyricsPanel]: a section header, a gap, or a sung line. */
@Composable
internal fun LyricsPanelLine(
    index: Int,
    line: LyricLine,
    lines: List<LyricLine>,
    onSeekToLine: (Long) -> Unit,
    translationProgress: State<Float>?,
    canPick: Boolean,
    picking: Boolean,
    picked: Set<Int>,
    onPickLine: (Int) -> Unit,
    onTogglePick: (Int) -> Unit,
    centerFocus: Boolean,
    compact: Boolean,
    lyricColor: Color,
    clock: MutableLongState,
    subReveal: SubLyricsReveal,
    isSynced: Boolean,
    duet: Boolean,
    activeRows: List<Int>,
    scrollLine: Int,
    focusLine: Int,
    browsing: Boolean,
    reduceDynamicBlur: Boolean,
    lyricsBlur: Boolean,
    reduceAnimation: Boolean,
    glowing: Boolean,
    run: ScrollRun,
    since: MutableFloatState,
) {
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
        return
    }

    if (!isSynced && line.isGap) {
        Spacer(Modifier.height(14.dp))
        return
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
