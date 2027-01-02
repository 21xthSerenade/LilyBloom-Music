package com.lilybloom.music.ui.player

import kotlin.math.sqrt
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import com.lilybloom.music.ui.components.LilyMotion
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.playback.SOUND_PITCH_SEMITONES
import com.lilybloom.music.playback.SOUND_SPEED_MAX
import com.lilybloom.music.playback.SOUND_SPEED_MIN
import com.lilybloom.music.playback.SOUND_SPEED_STEP
import com.lilybloom.music.playback.SoundOctave
import com.lilybloom.music.playback.SoundRoom
import com.lilybloom.music.data.settings.CoverSize
import com.lilybloom.music.playback.SoundStyle
import com.lilybloom.music.playback.clampSoundSpeed
import com.lilybloom.music.playback.soundEffectsActive
import com.lilybloom.music.sharedui.resources.*
import com.lilybloom.music.ui.utils.containSheetGestures
import com.lilybloom.music.ui.components.MenuFrostDark
import com.lilybloom.music.ui.components.translucentMask
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState
import java.util.Locale
import kotlin.math.roundToInt

private val DrawerShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
private val ControlShape = RoundedCornerShape(16.dp)
private val ChipShape = RoundedCornerShape(50)
private val ScrimColor = Color.Black.copy(alpha = 0.5f)
private val DrawerMaxWidth = 640.dp
private val AccentGreen = Color(0xFF34C759)
private const val LyricStepMs = 100

/** The player's "Offset suara & lirik" drawer: sound style, speed, pitch, lyric offset, octave and room, with the equaliser one tap away. */
@Composable
internal fun SoundLyricSheet(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val speed by PlayerSettings.playbackSpeed.collectAsStateWithLifecycle()
    val style by PlayerSettings.soundStyle.collectAsStateWithLifecycle()
    val semitones by PlayerSettings.soundPitchSemitones.collectAsStateWithLifecycle()
    val octave by PlayerSettings.soundOctave.collectAsStateWithLifecycle()
    val room by PlayerSettings.soundRoom.collectAsStateWithLifecycle()
    val offsetMs by PlayerSettings.lyricsOffsetMs.collectAsStateWithLifecycle()
    val coverSize by PlayerSettings.coverSize.collectAsStateWithLifecycle()
    val fullBleedArtwork by PlayerSettings.fullBleedArtwork.collectAsStateWithLifecycle()
    val customArtworkEnabled by PlayerSettings.customArtworkEnabled.collectAsStateWithLifecycle()
    val customArtworkPath by PlayerSettings.customArtworkPath.collectAsStateWithLifecycle()
    val bitPerfectEnabled by PlayerSettings.bitPerfectEnabled.collectAsStateWithLifecycle()
    val party by PlayerPlatform.host.party.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()

    val active = soundEffectsActive(speed, style, semitones, octave, room)
    var pendingEffect by remember { mutableStateOf<(() -> Unit)?>(null) }
    var bitPerfectConfirmed by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (!active) bitPerfectConfirmed = false
    }

    /** Applies [apply], asking first when it would pause bit-perfect output. */
    fun requestEffect(activeAfter: Boolean, apply: () -> Unit) {
        if (!active && activeAfter && bitPerfectEnabled && !bitPerfectConfirmed) {
            pendingEffect = apply
        } else {
            apply()
        }
    }

    fun activeWith(
        nextSpeed: Float = speed,
        nextStyle: SoundStyle = style,
        nextSemitones: Int = semitones,
        nextOctave: SoundOctave = octave,
        nextRoom: SoundRoom = room,
    ): Boolean = soundEffectsActive(nextSpeed, nextStyle, nextSemitones, nextOctave, nextRoom)

    var drag by remember { mutableFloatStateOf(0f) }
    var rawDrag by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(0) }
    var dismissing by remember { mutableStateOf(false) }
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val entrance = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val velocityTracker = remember { VelocityTracker() }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(reduceAnimation) {
        if (reduceAnimation) entrance.snapTo(0f) else entrance.animateTo(0f, LilyMotion.sheet())
    }
    val sheetHeight = if (height > 0) height.toFloat() else 900f
    val drawerOffset = entrance.value * sheetHeight + drag
    val scrimAlpha = (1f - drawerOffset / sheetHeight).coerceIn(0f, 1f)
    fun dismissSheet(velocity: Float = 0f) {
        if (dismissing) return
        dismissing = true
        settleJob?.cancel()
        if (reduceAnimation) {
            onDismiss()
            return
        }
        settleJob = scope.launch {
            val settle = Animatable(drag)
            settle.animateTo(
                targetValue = sheetHeight * (1f - entrance.value),
                animationSpec = spring(dampingRatio = 1f, stiffness = 300f),
                initialVelocity = velocity,
            ) { drag = value }
            onDismiss()
        }
    }
    fun returnSheet(velocity: Float = 0f) {
        settleJob?.cancel()
        if (reduceAnimation) {
            drag = 0f
            rawDrag = 0f
            return
        }
        settleJob = scope.launch {
            val settle = Animatable(drag)
            settle.animateTo(0f, LilyMotion.sheet(), initialVelocity = velocity) { drag = value }
            rawDrag = 0f
        }
    }
    fun dismissOnRelease(velocity: Float = 0f) {
        val projected = drag + velocity * 0.18f
        if (projected > sheetHeight * 0.32f || velocity > 1_400f) {
            dismissSheet(velocity)
        } else {
            returnSheet(velocity)
        }
    }
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()

    Box(
        modifier = modifier
            .fillMaxSize()
            .containSheetGestures()
            .background(ScrimColor.copy(alpha = ScrimColor.alpha * scrimAlpha))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = { dismissSheet() },
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = DrawerMaxWidth)
                .fillMaxWidth()
                .heightIn(max = 780.dp)
                .onSizeChanged { height = it.height }
                .offset { IntOffset(0, drawerOffset.roundToInt()) }
                .clip(DrawerShape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(MenuFrostDark)
                    } else {
                        Modifier.translucentMask(MenuFrostDark, alpha = 0.88f)
                    },
                )
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                )
                .pointerInput(height, reduceAnimation) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            settleJob?.cancel()
                            velocityTracker.resetTracking()
                            rawDrag = if (drag < 0f) -(drag * drag) / 24f else drag
                        },
                        onDragEnd = { dismissOnRelease(velocityTracker.calculateVelocity().y) },
                        onDragCancel = { returnSheet() },
                    ) { change, delta ->
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        rawDrag += delta
                        drag = if (rawDrag >= 0f) rawDrag else -sqrt(-rawDrag * 24f)
                    }
                }
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .padding(bottom = 10.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.25f)),
            )
            Text(
                text = stringResource(Res.string.sound_lyric_offset),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = Color.White,
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().height(36.dp).padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (active) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(AccentGreen))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = stringResource(
                            when {
                                party.inParty -> Res.string.sound_effects_active_party
                                bitPerfectEnabled -> Res.string.sound_effects_bit_perfect_paused
                                else -> Res.string.sound_effects_active
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(Res.string.sound_effects_reset),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = if (active) 0.85f else 0.3f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = active) {
                            haptics.play(Haptic.Tap)
                            PlayerSettings.resetSoundEffects()
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                SectionLabel(stringResource(Res.string.sound_style), null)
                ChipRow {
                    SoundStyle.entries.forEach { entry ->
                        SoundChip(
                            label = stringResource(
                                when (entry) {
                                    SoundStyle.ORIGINAL -> Res.string.sound_style_original
                                    SoundStyle.WARM -> Res.string.sound_style_warm
                                    SoundStyle.BRIGHT -> Res.string.sound_style_bright
                                    SoundStyle.VOCAL -> Res.string.sound_style_vocal
                                    SoundStyle.BASS -> Res.string.sound_style_bass
                                    SoundStyle.ACOUSTIC -> Res.string.sound_style_acoustic
                                },
                            ),
                            selected = style == entry,
                        ) {
                            haptics.play(Haptic.Select)
                            requestEffect(activeWith(nextStyle = entry)) {
                                PlayerSettings.setSoundStyle(entry)
                            }
                        }
                    }
                }

                SectionLabel(stringResource(Res.string.sound_speed), formatSpeed(speed))
                SheetSlider(
                    value = speedToFraction(speed),
                    onValueChange = { fraction ->
                        val next = fractionToSpeed(fraction)
                        if (next != speed) {
                            requestEffect(activeWith(nextSpeed = next)) {
                                PlayerSettings.setPlaybackSpeed(next)
                            }
                        }
                    },
                    idleHeight = 5.dp,
                    activeHeight = 8.dp,
                    activeColor = AccentGreen,
                    modifier = Modifier.fillMaxWidth(),
                )
                TickLabels(listOf(0.5f, 1f, 1.5f, 2f).map { String.format(Locale.getDefault(), "%.1f×", it) })

                SectionLabel(
                    stringResource(Res.string.sound_pitch),
                    if (semitones == 0) "0" else String.format(Locale.getDefault(), "%+d", semitones),
                )
                SheetSlider(
                    value = pitchToFraction(semitones),
                    onValueChange = { fraction ->
                        val next = fractionToPitch(fraction)
                        if (next != semitones) {
                            haptics.play(Haptic.Select)
                            requestEffect(activeWith(nextSemitones = next)) {
                                PlayerSettings.setSoundPitchSemitones(next)
                            }
                        }
                    },
                    idleHeight = 5.dp,
                    activeHeight = 8.dp,
                    activeColor = AccentGreen,
                    modifier = Modifier.fillMaxWidth(),
                )
                TickLabels(listOf("-6", "0", "+6"))

                // Offset lirik, directly below Nada.
                SectionLabel(stringResource(Res.string.lyrics_offset), formatOffset(offsetMs))
                Text(
                    text = stringResource(Res.string.lyrics_offset_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OffsetButton(
                        label = "−",
                        contentDescription = stringResource(Res.string.decrease_lyrics_offset),
                        enabled = offsetMs > MIN_LYRICS_OFFSET_MS,
                    ) {
                        haptics.play(Haptic.Select)
                        PlayerSettings.setLyricsOffsetMs(offsetMs - LyricStepMs)
                    }
                    SheetSlider(
                        value = offsetToFraction(offsetMs),
                        onValueChange = { PlayerSettings.setLyricsOffsetMs(fractionToOffset(it)) },
                        idleHeight = 5.dp,
                        activeHeight = 8.dp,
                        activeColor = AccentGreen,
                        modifier = Modifier.weight(1f),
                    )
                    OffsetButton(
                        label = "+",
                        contentDescription = stringResource(Res.string.increase_lyrics_offset),
                        enabled = offsetMs < MAX_LYRICS_OFFSET_MS,
                    ) {
                        haptics.play(Haptic.Select)
                        PlayerSettings.setLyricsOffsetMs(offsetMs + LyricStepMs)
                    }
                }

                SectionLabel(stringResource(Res.string.sound_octave), null)
                ChipRow {
                    SoundOctave.entries.forEach { entry ->
                        SoundChip(
                            label = stringResource(
                                when (entry) {
                                    SoundOctave.LOWER -> Res.string.sound_octave_lower
                                    SoundOctave.ORIGINAL -> Res.string.sound_octave_original
                                    SoundOctave.HIGHER -> Res.string.sound_octave_higher
                                },
                            ),
                            selected = octave == entry,
                        ) {
                            haptics.play(Haptic.Select)
                            requestEffect(activeWith(nextOctave = entry)) {
                                PlayerSettings.setSoundOctave(entry)
                            }
                        }
                    }
                }

                SectionLabel(stringResource(Res.string.sound_room), null)
                ChipRow {
                    SoundRoom.entries.forEach { entry ->
                        SoundChip(
                            label = stringResource(
                                when (entry) {
                                    SoundRoom.HENING -> Res.string.sound_room_hening
                                    SoundRoom.BILIK -> Res.string.sound_room_bilik
                                    SoundRoom.KAMAR -> Res.string.sound_room_kamar
                                    SoundRoom.AULA -> Res.string.sound_room_aula
                                    SoundRoom.LANGIT -> Res.string.sound_room_langit
                                },
                            ),
                            selected = room == entry,
                        ) {
                            haptics.play(Haptic.Select)
                            requestEffect(activeWith(nextRoom = entry)) {
                                PlayerSettings.setSoundRoom(entry)
                            }
                        }
                    }
                }

                if (PlayerPlatform.host.equalizerAvailable) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ControlShape)
                            .background(Color.White.copy(alpha = 0.05f))
                            .clickable {
                                haptics.play(Haptic.Tap)
                                PlayerPlatform.host.openEqualizer()
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(Res.string.sound_equalizer),
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "›",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White.copy(alpha = 0.45f),
                        )
                    }
                }
                SectionLabel(stringResource(Res.string.cover_size), null)
                ChipRow {
                    CoverSize.entries.forEach { entry ->
                        SoundChip(
                            label = stringResource(
                                when (entry) {
                                    CoverSize.SMALL -> Res.string.cover_size_small
                                    CoverSize.MEDIUM -> Res.string.cover_size_medium
                                    CoverSize.LARGE -> Res.string.cover_size_large
                                },
                            ),
                            selected = coverSize == entry,
                        ) {
                            haptics.play(Haptic.Select)
                            PlayerSettings.setCoverSize(entry)
                        }
                    }
                }

                SectionLabel(stringResource(Res.string.full_screen_cover_art), null)
                ChipRow {
                    SoundChip(
                        label = stringResource(Res.string.toggle_off),
                        selected = !fullBleedArtwork,
                    ) {
                        haptics.play(Haptic.Select)
                        PlayerSettings.setFullBleedArtwork(false)
                    }
                    SoundChip(
                        label = stringResource(Res.string.toggle_on),
                        selected = fullBleedArtwork,
                    ) {
                        haptics.play(Haptic.Select)
                        PlayerSettings.setFullBleedArtwork(true)
                    }
                }

                SectionLabel(stringResource(Res.string.custom_artwork), null)
                Text(
                    text = stringResource(Res.string.custom_artwork_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                )
                ChipRow {
                    SoundChip(
                        label = stringResource(Res.string.toggle_off),
                        selected = !customArtworkEnabled,
                    ) {
                        haptics.play(Haptic.Select)
                        PlayerSettings.setCustomArtworkEnabled(false)
                    }
                    SoundChip(
                        label = stringResource(Res.string.toggle_on),
                        selected = customArtworkEnabled,
                    ) {
                        haptics.play(Haptic.Select)
                        if (customArtworkPath.isNotBlank()) {
                            PlayerSettings.setCustomArtworkEnabled(true)
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    pendingEffect?.let { apply ->
        AlertDialog(
            onDismissRequest = { pendingEffect = null },
            containerColor = MenuFrostDark,
            title = {
                Text(text = stringResource(Res.string.sound_bit_perfect_title), color = Color.White)
            },
            text = {
                Text(
                    text = stringResource(Res.string.sound_bit_perfect_message),
                    color = Color.White.copy(alpha = 0.75f),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        bitPerfectConfirmed = true
                        pendingEffect = null
                        apply()
                    },
                ) {
                    Text(
                        text = stringResource(Res.string.sound_bit_perfect_continue),
                        color = AccentGreen,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingEffect = null }) {
                    Text(
                        text = stringResource(Res.string.cancel),
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
            },
        )
    }
}

@Composable
private fun SectionLabel(label: String, value: String?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        content()
    }
}

@Composable
private fun SoundChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) Color.Black else Color.White.copy(alpha = 0.8f),
        modifier = Modifier
            .clip(ChipShape)
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun TickLabels(labels: List<String>) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        labels.forEach { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.4f),
            )
        }
    }
}

@Composable
private fun OffsetButton(
    label: String,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { this.contentDescription = contentDescription },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            color = Color.White.copy(alpha = if (enabled) 0.85f else 0.25f),
        )
    }
}

private fun speedToFraction(speed: Float): Float =
    (clampSoundSpeed(speed) - SOUND_SPEED_MIN) / (SOUND_SPEED_MAX - SOUND_SPEED_MIN)

private fun fractionToSpeed(fraction: Float): Float {
    val raw = SOUND_SPEED_MIN + fraction.coerceIn(0f, 1f) * (SOUND_SPEED_MAX - SOUND_SPEED_MIN)
    return clampSoundSpeed((raw / SOUND_SPEED_STEP).roundToInt() * SOUND_SPEED_STEP)
}

private fun pitchToFraction(semitones: Int): Float =
    (semitones.coerceIn(-SOUND_PITCH_SEMITONES, SOUND_PITCH_SEMITONES) + SOUND_PITCH_SEMITONES)
        .toFloat() / (SOUND_PITCH_SEMITONES * 2)

private fun fractionToPitch(fraction: Float): Int =
    (fraction.coerceIn(0f, 1f) * SOUND_PITCH_SEMITONES * 2).roundToInt() - SOUND_PITCH_SEMITONES

private fun offsetToFraction(offsetMs: Int): Float =
    (offsetMs - MIN_LYRICS_OFFSET_MS).toFloat() / (MAX_LYRICS_OFFSET_MS - MIN_LYRICS_OFFSET_MS)

private fun fractionToOffset(fraction: Float): Int {
    val raw = MIN_LYRICS_OFFSET_MS +
        fraction.coerceIn(0f, 1f) * (MAX_LYRICS_OFFSET_MS - MIN_LYRICS_OFFSET_MS)
    return (raw / LyricStepMs).roundToInt() * LyricStepMs
}

private fun formatSpeed(speed: Float): String =
    String.format(Locale.getDefault(), "%.2f×", clampSoundSpeed(speed))

private fun formatOffset(offsetMs: Int): String =
    String.format(Locale.getDefault(), "%+.1f s", offsetMs / 1_000f)

/** Prismal when the host provides it, the plain thin slider otherwise. */
@Composable
private fun SheetSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    idleHeight: androidx.compose.ui.unit.Dp,
    activeHeight: androidx.compose.ui.unit.Dp,
    activeColor: Color,
    modifier: Modifier = Modifier,
) {
    val renderer = LocalSheetGlassSliderRenderer.current
    if (renderer != null) {
        renderer(value, onValueChange, activeColor, modifier)
    } else {
        ThinSlider(
            value = value,
            onValueChange = onValueChange,
            idleHeight = idleHeight,
            activeHeight = activeHeight,
            activeColor = activeColor,
            modifier = modifier,
        )
    }
}
