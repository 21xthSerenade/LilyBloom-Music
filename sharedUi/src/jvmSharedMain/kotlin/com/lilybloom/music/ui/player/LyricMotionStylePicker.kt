package com.lilybloom.music.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.LyricWord
import com.lilybloom.music.sharedui.resources.Res
import com.lilybloom.music.sharedui.resources.lyric_motion_beat_shake
import com.lilybloom.music.sharedui.resources.lyric_motion_blur
import com.lilybloom.music.sharedui.resources.lyric_motion_bounce
import com.lilybloom.music.sharedui.resources.lyric_motion_code_editor
import com.lilybloom.music.sharedui.resources.lyric_motion_done
import com.lilybloom.music.sharedui.resources.lyric_motion_flip
import com.lilybloom.music.sharedui.resources.lyric_motion_float
import com.lilybloom.music.sharedui.resources.lyric_motion_glitch
import com.lilybloom.music.sharedui.resources.lyric_motion_karaoke_sweep
import com.lilybloom.music.sharedui.resources.lyric_motion_particles
import com.lilybloom.music.sharedui.resources.lyric_motion_preview_text
import com.lilybloom.music.sharedui.resources.lyric_motion_save
import com.lilybloom.music.sharedui.resources.lyric_motion_rotate
import com.lilybloom.music.sharedui.resources.lyric_motion_split_letters
import com.lilybloom.music.sharedui.resources.lyric_motion_style
import com.lilybloom.music.sharedui.resources.lyric_motion_style_subtitle
import com.lilybloom.music.sharedui.resources.lyric_motion_typewriter
import com.lilybloom.music.sharedui.resources.lyric_motion_underline
import com.lilybloom.music.sharedui.resources.lyric_motion_wave
import com.lilybloom.music.sharedui.resources.lyric_motion_word_color
import com.lilybloom.music.sharedui.resources.lyric_motion_word_rise
import com.lilybloom.music.sharedui.resources.lyric_motion_word_scale
import com.lilybloom.music.sharedui.resources.lyric_motion_zoom
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The name each motion style is offered under, in the picker's order. */
internal val LyricMotionStyle.labelRes: StringResource
    get() = when (this) {
        LyricMotionStyle.KaraokeSweep ->
            Res.string.lyric_motion_karaoke_sweep
        LyricMotionStyle.WordRise ->
            Res.string.lyric_motion_word_rise
        LyricMotionStyle.Wave ->
            Res.string.lyric_motion_wave
        LyricMotionStyle.Zoom ->
            Res.string.lyric_motion_zoom
        LyricMotionStyle.Blur ->
            Res.string.lyric_motion_blur
        LyricMotionStyle.Glitch ->
            Res.string.lyric_motion_glitch
        LyricMotionStyle.Bounce ->
            Res.string.lyric_motion_bounce
        LyricMotionStyle.Typewriter ->
            Res.string.lyric_motion_typewriter
        LyricMotionStyle.Flip ->
            Res.string.lyric_motion_flip
        LyricMotionStyle.Rotate ->
            Res.string.lyric_motion_rotate
        LyricMotionStyle.WordScale ->
            Res.string.lyric_motion_word_scale
        LyricMotionStyle.WordColor ->
            Res.string.lyric_motion_word_color
        LyricMotionStyle.Underline ->
            Res.string.lyric_motion_underline
        LyricMotionStyle.Float ->
            Res.string.lyric_motion_float
        LyricMotionStyle.Particles ->
            Res.string.lyric_motion_particles
        LyricMotionStyle.BeatShake ->
            Res.string.lyric_motion_beat_shake
        LyricMotionStyle.SplitLetters ->
            Res.string.lyric_motion_split_letters
        LyricMotionStyle.CodeEditor -> Res.string.lyric_motion_code_editor
    }

/** The motion style's disc, sized and lit like the translate disc beside it. */
@Composable
fun LyricMotionStyleButton(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    discSize: Dp = 34.dp,
    iconSize: Dp = 19.dp,
    themeAware: Boolean = false,
    showActiveState: Boolean = true,
    surface: LyricMotionStylePickerSurface = LyricMotionStylePickerSurface.PortraitPlayer,
    onOpenRequest: (() -> Unit)? = null,
) {
    val settings = PlayerSettings
    val selected by settings.lyricMotionStyle.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    var open by rememberSaveable(surface.name) { mutableStateOf(false) }
    val active = showActiveState && selected != LyricMotionStyle.KaraokeSweep
    val chrome = LocalPlayerChrome.current
    val discAlpha by animateFloatAsState(
        targetValue = if (!showActiveState) 0f else if (active) 0.34f else 0.18f,
        label = "lyricMotionDisc",
    )
    val description = stringResource(Res.string.lyric_motion_style)
    Box(
        modifier = modifier
            .size(discSize)
            .clip(CircleShape)
            .additiveChrome(chrome)
            .background(
                if (themeAware) MaterialTheme.colorScheme.onSurface.copy(alpha = discAlpha)
                else Color.White.copy(alpha = discAlpha),
            )
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                if (onOpenRequest != null) onOpenRequest() else open = true
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Animation,
            contentDescription = null,
            tint = if (themeAware) {
                MaterialTheme.colorScheme.onSurface.copy(alpha = if (!enabled) 0.42f else if (active) 1f else 0.78f)
            } else when {
                !enabled -> chromeWhite(0.42f)
                active -> Color.White.copy(
                    alpha = if (chrome) CHROME_FULL_ALPHA else 1f,
                )
                else -> chromeWhite(0.78f)
            },
            modifier = Modifier.size(iconSize),
        )
    }
    if (open && onOpenRequest == null) {
        LyricMotionStylePickerDialog(
            surface = surface,
            selected = selected,
            onSelect = { settings.setLyricMotionStyle(it) },
            onDismiss = { open = false },
        )
    }
}

enum class LyricMotionStylePickerSurface {
    PortraitPlayer,
    GlassStage,
    ListenTogether,
    FloatingLyrics,
}

internal data class LyricMotionStylePickerPolicy(
    val surface: LyricMotionStylePickerSurface,
    val maxWidth: Dp = 560.dp,
    val maxHeight: Dp = 694.dp,
    val gridMaxHeight: Dp = 520.dp,
) {
    val sessionKey: String get() = "lyric-motion-picker-${surface.name}"

    fun glassAlpha(light: Boolean): Float = if (light) 0.72f else 0.42f

    companion object {
        fun forSurface(surface: LyricMotionStylePickerSurface) =
            LyricMotionStylePickerPolicy(surface)
    }
}

internal data class LyricMotionStylePickerSession(
    val surface: LyricMotionStylePickerSurface,
    val selected: LyricMotionStyle,
    val pending: LyricMotionStyle = selected,
    val open: Boolean = true,
) {
    fun select(style: LyricMotionStyle) = copy(pending = style)
    fun save(): Pair<LyricMotionStyle, LyricMotionStylePickerSession> =
        pending to copy(selected = pending, open = false)
    fun cancel() = copy(pending = selected, open = false)
    fun reopen() = copy(pending = selected, open = true)
}

@Composable
fun PortraitLyricMotionStylePickerDialog(
    selected: LyricMotionStyle,
    onSelect: (LyricMotionStyle) -> Unit,
    onDismiss: () -> Unit,
) = LyricMotionStylePickerDialog(
    LyricMotionStylePickerSurface.PortraitPlayer, selected, onSelect, onDismiss,
)

@Composable
fun GlassStageLyricMotionStylePickerDialog(
    selected: LyricMotionStyle,
    onSelect: (LyricMotionStyle) -> Unit,
    onDismiss: () -> Unit,
) = LyricMotionStylePickerDialog(
    LyricMotionStylePickerSurface.GlassStage, selected, onSelect, onDismiss,
)

@Composable
fun ListenTogetherLyricMotionStylePickerDialog(
    selected: LyricMotionStyle,
    onSelect: (LyricMotionStyle) -> Unit,
    onDismiss: () -> Unit,
) = LyricMotionStylePickerDialog(
    LyricMotionStylePickerSurface.ListenTogether, selected, onSelect, onDismiss,
)

@Composable
fun FloatingLyricMotionStylePickerDialog(
    selected: LyricMotionStyle,
    onSelect: (LyricMotionStyle) -> Unit,
    onDismiss: () -> Unit,
) = LyricMotionStylePickerDialog(
    LyricMotionStylePickerSurface.FloatingLyrics, selected, onSelect, onDismiss,
)

/** The style grid: every style staging the same short line, live. */
@Composable
fun LyricMotionStylePickerDialog(
    surface: LyricMotionStylePickerSurface,
    selected: LyricMotionStyle,
    onSelect: (LyricMotionStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    val policy = LyricMotionStylePickerPolicy.forSurface(surface)
    val haptics = rememberHaptics()
    val previewText = stringResource(Res.string.lyric_motion_preview_text)
    val clock = rememberPreviewClock()
    val previewLine = remember(previewText) { previewLine(previewText) }
    val codeLine = remember { codePreviewLine() }
    var session by rememberSaveable(
        policy.sessionKey,
        selected,
        saver = listSaver(
            save = { state ->
                with(state.value) {
                    listOf(surface.name, selected.name, pending.name, open.toString())
                }
            },
            restore = {
                mutableStateOf(
                    LyricMotionStylePickerSession(
                        surface = LyricMotionStylePickerSurface.valueOf(it[0]),
                        selected = LyricMotionStyle.valueOf(it[1]),
                        pending = LyricMotionStyle.valueOf(it[2]),
                        open = it[3].toBoolean(),
                    ),
                )
            },
        ),
    ) { mutableStateOf(LyricMotionStylePickerSession(surface, selected)) }
    val pending = session.pending
    val shape = RoundedCornerShape(28.dp)
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
        Surface(
            shape = shape,
            color = Color.Transparent,
            tonalElevation = 0.dp,
            modifier = Modifier
                .widthIn(max = policy.maxWidth)
                .fillMaxWidth()
                .heightIn(max = policy.maxHeight)
                .then(
                    with(PlayerPlatform.host) {
                        Modifier.liquidGlassSurface(
                            shape = shape,
                            fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            glassAlpha = policy.glassAlpha(light),
                        )
                    },
                ),
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(Res.string.lyric_motion_style),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(
                                Res.string.lyric_motion_style_subtitle,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant
                                    .copy(alpha = 0.65f),
                            )
                            .clickable(
                                interactionSource = remember {
                                    MutableInteractionSource()
                                },
                                indication = null,
                                onClick = onDismiss,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(
                                Res.string.lyric_motion_done,
                            ),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = policy.gridMaxHeight),
                ) {
                    items(LyricMotionStyle.entries) { style ->
                        MotionStyleCell(
                            style = style,
                            line = if (style == LyricMotionStyle.CodeEditor) {
                                codeLine
                            } else {
                                previewLine
                            },
                            clock = clock,
                            selected = style == pending,
                            onSelect = {
                                haptics.play(Haptic.Select)
                                session = session.select(style)
                            },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onSurface)
                        .clickable(
                            interactionSource = remember {
                                MutableInteractionSource()
                            },
                            indication = null,
                            onClick = {
                                val (style, saved) = session.save()
                                session = saved
                                onSelect(style)
                                onDismiss()
                            },
                        )
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(Res.string.lyric_motion_save),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.surface,
                    )
                }
            }
        }
        }
    }
}

/** One style, staging the preview line live over a quiet stage. */
@Composable
private fun MotionStyleCell(
    style: LyricMotionStyle,
    line: LyricLine,
    clock: MutableLongState,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = shape,
            )
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .padding(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (style == LyricMotionStyle.CodeEditor) {
                        Brush.verticalGradient(
                            listOf(Color(0xFF0D1117), Color(0xFF161B22)),
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(Color(0xFF23232B), Color(0xFF111114)),
                        )
                    },
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (style == LyricMotionStyle.CodeEditor) {
                Row(
                    modifier = Modifier.align(Alignment.TopStart),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (dot in listOf(
                        Color(0xFFFF5F57), Color(0xFFFEBC2E), Color(0xFF28C840),
                    )) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dot),
                        )
                    }
                }
            }
            SweptLyricLine(
                line = line,
                clock = clock,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                ),
                dimAlpha = 0.45f,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                feather = true,
                motionStyleOverride = style,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        top = if (style == LyricMotionStyle.CodeEditor) {
                            12.dp
                        } else {
                            0.dp
                        },
                    ),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(style.labelRes),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

/** The grid's one clock: a looping line position. */
@Composable
private fun rememberPreviewClock(): MutableLongState {
    val clock = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        var startNanos = -1L
        var lastWriteMs = -1L
        while (true) {
            withFrameNanos { frameNanos ->
                if (startNanos < 0L) startNanos = frameNanos
                val elapsedMs = (frameNanos - startNanos) / 1_000_000L
                if (elapsedMs - lastWriteMs >= 33L) {
                    lastWriteMs = elapsedMs
                    clock.longValue = elapsedMs % PREVIEW_PERIOD_MS
                }
            }
        }
    }
    return clock
}

/** The preview line, its words spread over the first stretch of the loop. */
private fun previewLine(text: String): LyricLine {
    val pieces = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        .ifEmpty { listOf(text) }
    val span = PREVIEW_SUNG_MS / pieces.size.coerceAtLeast(1)
    return LyricLine(
        timeMs = 0L,
        text = pieces.joinToString(" "),
        words = pieces.mapIndexed { index, piece ->
            LyricWord(index * span, (index + 1) * span, piece)
        },
        sungUntilMs = PREVIEW_SUNG_MS,
    )
}

/** The code cell's line: a breath of Rust, typed on the same clock. */
private fun codePreviewLine(): LyricLine = LyricLine(
    timeMs = 0L,
    text = "fn bloom() { sing(); }",
    words = listOf(
        LyricWord(0L, 450L, "fn"),
        LyricWord(450L, 1_250L, "bloom()"),
        LyricWord(1_250L, 1_550L, "{"),
        LyricWord(1_550L, 2_350L, "sing();"),
        LyricWord(2_350L, PREVIEW_SUNG_MS, "}"),
    ),
    sungUntilMs = PREVIEW_SUNG_MS,
)

/** How long the preview line is sung for, within its loop. */
private const val PREVIEW_SUNG_MS = 2_700L

/** The whole loop: the line, then a rest before it types again. */
private const val PREVIEW_PERIOD_MS = 3_600L
