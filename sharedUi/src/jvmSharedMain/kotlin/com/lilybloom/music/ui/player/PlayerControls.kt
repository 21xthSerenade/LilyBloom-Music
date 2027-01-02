package com.lilybloom.music.ui.player

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import com.lilybloom.music.sharedui.resources.*

import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.data.settings.VolumeBarStyle
import com.lilybloom.music.ui.haptics.Haptic
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** How long the shuffle glyph ignores further taps after one lands. */
internal const val SHUFFLE_TAP_WINDOW_MS = 400L
/** The same gate for AutoPlay, held longer because its work is heavier. */
internal const val AUTOPLAY_TAP_WINDOW_MS = 700L

/** How far [PlayerScrubber] draws its times above the slot they are laid out in. */
internal val SCRUBBER_LABEL_LIFT = 9.dp

/** The seek bar, with elapsed and remaining either side under it and [centerLabel]. */
@Composable
fun PlayerScrubber(
    /** Where the handle is, read in here so the playhead's tick recomposes the bar and its two. */
    shown: () -> Float,
    durationMs: Long,
    /** A version switch's wait, drawn along the bar — see [ThinSlider.loading]. */
    loading: Boolean,
    /** An analysed Automix handoff, drawn as a travelling sheen. */
    mixing: Boolean,
    transitionWindow: ClosedFloatingPointRange<Float>?,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    /** The media-notification wave on the played stretch; see [ThinSlider.wavy]. */
    wavy: Boolean = false,
    /** A straight bar drawn heavier than the thin style. */
    thick: Boolean = false,
    isPlaying: Boolean = false,
    activeColor: Color? = null,
    inactiveColor: Color? = null,
    labelColor: Color? = null,
    centerLabel: @Composable BoxScope.() -> Unit = {},
) {
    val shown = shown()
    val showTotalDuration by PlayerSettings.showTotalDuration.collectAsStateWithLifecycle()
    val totalDuration = durationMs.takeIf { it > 0L }
    val mixBlend = PlayerSettings.smartMixBlend.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val mixPulse = rememberMixPulse({ mixBlend.value }, enabled = !reduceAnimation)
    Column(Modifier.fillMaxWidth()) {
        val ink = sliderInk()
        ThinSlider(
            value = shown,
            onValueChange = onScrub,
            onValueChangeFinished = onScrubFinished,
            loading = loading,
            mixing = mixing,
            mixPulse = mixPulse,
            transitionWindow = transitionWindow,
            vibrant = ink != null,
            activeColor = activeColor ?: ink?.active ?: Color.White.copy(alpha = 0.92f),
            inactiveColor = inactiveColor ?: ink?.inactive ?: Color.White.copy(alpha = 0.26f),
            markerColor = activeColor?.copy(alpha = 0.5f) ?: ink?.marker ?: Color.White.copy(alpha = 0.5f),
            idleHeight = if (wavy) 16.dp else if (thick) 12.dp else 7.dp,
            activeHeight = if (wavy) 18.dp else if (thick) 16.dp else 12.dp,
            wavy = wavy,
            wavyPlaying = isPlaying,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = -SCRUBBER_LABEL_LIFT),
        ) {
            val chrome = LocalPlayerChrome.current
            val dodged = chrome && SCRUBBER_LABELS_DODGED
            val timeColor = labelColor ?: if (dodged) brightRowInk() else chromeWhite(0.55f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (dodged) Modifier.brightRowChrome(true) else Modifier.additiveChrome(chrome)),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatTime((shown * durationMs).toLong()),
                    style = MaterialTheme.typography.labelMedium,
                    color = timeColor,
                )
                Text(
                    text = if (showTotalDuration && totalDuration != null) {
                        formatTime(totalDuration)
                    } else {
                        "-" + formatTime(durationMs - (shown * durationMs).toLong())
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = timeColor,
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = 1f - mixPulse.cover },
            ) {
                centerLabel()
            }
            val mixingShown by remember { derivedStateOf { mixPulse.cover > 0f } }
            if (mixingShown) {
                MixingLabel(mixPulse, Modifier.align(Alignment.Center))
            }
        }
    }
}

/** "Mixing", in the quality badge's place while an Automix blend runs. */
@Composable
private fun MixingLabel(pulse: MixPulse, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(Res.string.mixing),
        modifier = modifier
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { MixViewRequest.open = true }
            .graphicsLayer {
                alpha = pulse.cover * pulse.alpha(1f, restShare = MIXING_LABEL_REST)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .additiveChrome(LocalPlayerChrome.current),
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.Medium,
            fontSize = (MaterialTheme.typography.labelMedium.fontSize.value + BADGE_SIZE_BUMP).sp,
        ),
        color = chromeWhite(0.85f),
        maxLines = 1,
    )
}

/** How far "Upgrading quality" fades between breaths, and how long each half takes. */
internal const val UPGRADING_PULSE_LOW = 0.4f
internal const val UPGRADING_PULSE_MS = 900

/** The label dips only to half between beats: text fading further stops reading as a word. */
private const val MIXING_LABEL_REST = 0.5f

/** Sp over labelMedium for the quality badge and what stands in for it. */
internal const val BADGE_SIZE_BUMP = 0.5f

/** The player's volume slider, driving the current output route. */
@Composable
internal fun PlayerVolumeBar(modifier: Modifier = Modifier) {
    val volumeBarStyle by PlayerSettings.volumeBarStyle.collectAsStateWithLifecycle()
    val volume = rememberPlayerVolume()
    val level = volume.level.value.coerceIn(0f, 1f)
    val ink = sliderInk()
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (level <= 0f) {
                Icons.AutoMirrored.Rounded.VolumeOff
            } else {
                Icons.AutoMirrored.Rounded.VolumeDown
            },
            contentDescription = null,
            tint = chromeWhite(0.62f),
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(10.dp))
        val volumeRenderer = LocalVolumeGlassSliderRenderer.current
        if (volumeRenderer != null && volumeBarStyle == VolumeBarStyle.GLASS) {
            volumeRenderer(
                level,
                volume::drag,
                volume::release,
                Color.White,
                ink?.inactive?.copy(alpha = 0.30f) ?: Color.White.copy(alpha = 0.26f),
                ink != null,
                Modifier.weight(1f),
                false,
            )
        } else {
            ThinSlider(
                value = level,
                onValueChange = volume::drag,
                onValueChangeFinished = volume::release,
                idleHeight = if (volumeBarStyle == VolumeBarStyle.COMPACT) 4.dp else 6.dp,
                activeHeight = if (volumeBarStyle == VolumeBarStyle.COMPACT) 7.dp else 10.dp,
                activeColor = Color.White.copy(alpha = 0.92f),
                inactiveColor = ink?.inactive?.copy(alpha = 0.30f)
                    ?: Color.White.copy(alpha = 0.26f),
                vibrantInactiveOnly = ink != null,
                showThumb = false,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.width(10.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = null,
            tint = chromeWhite(0.78f),
            modifier = Modifier.size(21.dp),
        )
    }
}

/** Previous, play/pause, next. */
@Composable
internal fun TransportRow(
    isPlaying: Boolean,
    /** While the stream resolves and buffers, the play glyph would be a lie. */
    isLoading: Boolean,
    /** Lit whenever back has something to do — a track to step to. */
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    compact: Boolean = false,
    animationsActive: Boolean = true,
) {
    val playSize = if (compact) 58.dp else 74.dp
    val playTouch = if (compact) 76.dp else 92.dp
    val skipSize = if (compact) 44.dp else PLAYER_SKIP_ICON_SIZE
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val previousMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceAnimation)
    val nextMotion = rememberPlayerSkipMotion(active = animationsActive, reduceMotion = reduceAnimation)
    val playVector = vectorResource(Res.drawable.ic_player_play)
    val pauseVector = vectorResource(Res.drawable.ic_player_pause)
    val playPauseMotion = rememberExpandedPlayPauseMotion(
        isPlaying = isPlaying,
        active = animationsActive && !isLoading && playVector.root.size > 0 && pauseVector.root.size > 0,
        reduceMotion = reduceAnimation,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TransportGlyph(
            icon = Res.drawable.ic_player_previous,
            contentDescription = stringResource(Res.string.widget_previous),
            size = skipSize,
            touchSize = PLAYER_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            onClick = onPrevious,
            enabled = previousEnabled,
            haptic = Haptic.SkipPrevious,
            skipMotion = previousMotion,
            skipPrevious = true,
        )
        if (isLoading) {
            Box(Modifier.size(playTouch), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(if (compact) 30.dp else 38.dp),
                )
            }
        } else {
            TransportGlyph(
                icon = if (isPlaying) Res.drawable.ic_player_pause else Res.drawable.ic_player_play,
                contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                size = playSize,
                touchSize = playTouch,
                onClick = onPlayPause,
                haptic = if (isPlaying) Haptic.Pause else Haptic.Resume,
                playPauseMotion = playPauseMotion,
            )
        }
        TransportGlyph(
            icon = Res.drawable.ic_player_next,
            contentDescription = stringResource(Res.string.widget_next),
            size = skipSize,
            touchSize = PLAYER_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            onClick = onNext,
            enabled = nextEnabled,
            haptic = Haptic.SkipNext,
            skipMotion = nextMotion,
        )
    }
}
