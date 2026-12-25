package com.lilybloom.music.ui.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.isSpecified
import com.lilybloom.music.data.model.ArtistCredit
import com.lilybloom.music.data.model.CreditSegment
import com.lilybloom.music.data.model.creditSegments
import com.lilybloom.music.sharedui.resources.*
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Shape
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import dev.chrisbanes.haze.HazeState
import com.lilybloom.music.ui.components.liveMenuFrost
import com.lilybloom.music.ui.components.MenuFrostDark
import com.lilybloom.music.playback.ReadOnlyPlaybackPosition
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.animation.AnimatedVisibility

import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.vectorResource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.ui.components.LINE_FADE
import com.lilybloom.music.ui.graphics.fadingEdges
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.icons.LilyBloomIcons
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.listentogether.PartyMember
import com.lilybloom.music.data.settings.TrackAnalysisState
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.playback.AutoMixVisualPhase
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** How long the shuffle glyph ignores further taps after one lands. */
private const val SHUFFLE_TAP_WINDOW_MS = 400L
/** The same gate for AutoPlay, held longer because its work is heavier. */
private const val AUTOPLAY_TAP_WINDOW_MS = 700L

/** "Playing from …", "Played by …" or the radio station. */
@Composable
internal fun playbackOriginText(song: Song, playedBy: String?): String =
    playedBy?.let {
        stringResource(Res.string.played_by, it)
    } ?: song.radioName?.let {
        stringResource(Res.string.playing_radio, it)
    } ?: stringResource(
        Res.string.playing_from,
        song.playbackSource ?: song.albumName ?: stringResource(Res.string.queue),
    )

/** The small caption naming what the player is playing out of — see [playbackOriginText]. */
@Composable
internal fun PlaybackOriginCaption(
    text: String,
    onClick: () -> Unit,
    textAlign: TextAlign,
    /** Inside the touch target, so it widens what a finger can hit. */
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalPlayerChrome.current
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            shadow = Shadow(
                color = Color.Black.copy(alpha = 0.55f),
                offset = Offset(0f, 1f),
                blurRadius = 4f,
            ),
        ),
        color = Color.White.copy(alpha = if (chrome) CHROME_FULL_ALPHA else 1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        modifier = modifier
            .additiveChrome(chrome)
            .clickable(onClick = onClick)
            .padding(contentPadding),
    )
}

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
            idleHeight = if (wavy) 16.dp else 7.dp,
            activeHeight = if (wavy) 18.dp else 12.dp,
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
private const val UPGRADING_PULSE_LOW = 0.4f
private const val UPGRADING_PULSE_MS = 900

/** The label dips only to half between beats: text fading further stops reading as a word. */
private const val MIXING_LABEL_REST = 0.5f

/** Sp over labelMedium for the quality badge and what stands in for it. */
private const val BADGE_SIZE_BUMP = 0.5f

/** The quality badge between the timestamps — "Lossless", "Hi-Res". */
@Composable
internal fun PlaybackQualityLabel(
    song: Song,
    isLoading: Boolean,
    modifier: Modifier = Modifier,
) {
    val wifiQuality by PlayerSettings.audioQualityWifi.collectAsStateWithLifecycle()
    val cellularQuality by PlayerSettings.audioQualityCellular.collectAsStateWithLifecycle()
    val metered by PlayerSettings.meteredConnection.collectAsStateWithLifecycle()
    val ceilingOverride by PlayerSettings.streamCeilingOverride.collectAsStateWithLifecycle()
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    val chosenQuality = if (metered == true) cellularQuality else wifiQuality
    val effectiveQuality = ceilingOverride
        ?.takeIf { it.ordinal < chosenQuality.ordinal }
        ?: chosenQuality
    val racingLossless by NerdStats.racingLossless.collectAsStateWithLifecycle()
    LosslessOrStats(
        isLoading = isLoading,
        stillRacing = song.videoId in racingLossless,
        losslessRequested = effectiveQuality == AudioQuality.LOSSLESS,
        nerdStats = nerdStats,
        modifier = modifier,
    )
}

/** The foot of the sleeve: the Best Part button while there is one to offer. */
@Composable
internal fun SleeveNerdStats(
    song: Song,
    modifier: Modifier = Modifier,
    /** The button under the stats; nothing where the player offers none. */
    bestPart: @Composable () -> Unit = {},
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        bestPart()
    }
}

/** The measured stream line ("Opus · 48.0 kHz · 162 kbps · Stereo"). */
@Composable
internal fun StreamStatsLine(song: Song, modifier: Modifier = Modifier) {
    val showNerdStats by PlayerSettings.showNerdStats.collectAsStateWithLifecycle()
    if (showNerdStats) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            NerdStatsLines(song)
        }
    }
}

/** The measured stream line in small type, for under the artist when volume is hidden. */
@Composable
internal fun CompactStreamStatsLine(song: Song, modifier: Modifier = Modifier) {
    val showNerdStats by PlayerSettings.showNerdStats.collectAsStateWithLifecycle()
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    if (!showNerdStats) return
    nerdStats?.describe()?.let { stats ->
        Text(
            text = stats,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = chromeWhite(0.55f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier.additiveChrome(LocalPlayerChrome.current),
        )
    }
}

/** The player's volume slider, driving the current output route. */
@Composable
internal fun PlayerVolumeBar(modifier: Modifier = Modifier) {
    val volume = rememberPlayerVolume()
    val level = volume.level.value.coerceIn(0f, 1f)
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
        ThinSlider(
            value = level,
            onValueChange = volume::drag,
            onValueChangeFinished = volume::release,
            idleHeight = 6.dp,
            activeHeight = 10.dp,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = null,
            tint = chromeWhite(0.78f),
            modifier = Modifier.size(21.dp),
        )
    }
}

/** Stats for nerds: the measured stream, and under it what Automix's analysis is doing. */
@Composable
private fun NerdStatsLines(song: Song) {
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()
    val smartFadeOn by PlayerSettings.smartFadeEnabled.collectAsStateWithLifecycle()
    val smartAnalysis by PlayerSettings.smartAnalysis.collectAsStateWithLifecycle()
    val automixDetail by PlayerSettings.automixDetail.collectAsStateWithLifecycle()
    val inParty by remember {
        PlayerPlatform.host.party.map { it.inParty }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = PlayerPlatform.host.party.value.inParty)
    val karaokeOn by PlayerSettings.karaokeEnabled.collectAsStateWithLifecycle()
    val cooling by PlayerSettings.automixCooling.collectAsStateWithLifecycle()
    val nerdStyle = MaterialTheme.typography.labelSmall.copy(
        shadow = Shadow(
            color = Color.Black.copy(alpha = 0.55f),
            offset = Offset(0f, 1f),
            blurRadius = 4f,
        ),
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        nerdStats?.describe()?.let { stats ->
            Text(
                text = stats,
                style = nerdStyle,
                color = Color.White.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        if (smartFadeOn) {
            Text(
                text = when {
                    inParty -> stringResource(Res.string.automix_stopped_in_party)
                    karaokeOn -> stringResource(Res.string.automix_stopped_karaoke)
                    song.isVideoOrigin ->
                        stringResource(Res.string.automix_not_supported_video)
                    cooling && (
                        smartAnalysis.current == TrackAnalysisState.WAITING ||
                            smartAnalysis.next == TrackAnalysisState.WAITING
                        ) -> stringResource(Res.string.automix_waiting_cool)
                    automixDetail != null -> automixDetail!!
                    else -> stringResource(
                        Res.string.automix_analysis_status,
                        smartAnalysis.current.localizedLabel(),
                        smartAnalysis.next.localizedLabel(),
                    )
                },
                style = nerdStyle,
                color = Color.White.copy(alpha = 0.5f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** "Best Part": a glass pill on the artwork that skips to the part of the song people. */
@Composable
internal fun BestPartPill(
    song: Song,
    position: ReadOnlyPlaybackPosition,
    /** Blurred under the pill: the player's own haze. */
    hazeState: HazeState?,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** Whether a drawer or the ⋯ menu is up over the player. */
    overlayOpen: () -> Boolean = { false },
    /** False while the pill is faded out with the rest of the Canvas chrome. */
    enabled: Boolean = true,
) {
    val showBestPart by PlayerSettings.showBestPart.collectAsStateWithLifecycle()
    if (!showBestPart) return
    val start by produceState<Long?>(null, song.videoId) {
        value = runCatching { PlayerPlatform.host.bestPartMs(song) }.getOrNull()
    }
    var heard by remember(song.videoId) { mutableStateOf(false) }
    val at = start
    val ahead by remember(at, position) {
        derivedStateOf { at != null && position.positionMs < at - AHEAD_SLACK_MS }
    }
    val reaching by remember(at, position) {
        derivedStateOf { at != null && position.positionMs in (at - AHEAD_SLACK_MS)..(at + HEARD_WINDOW_MS) }
    }
    LaunchedEffect(reaching) { if (reaching) heard = true }

    val mixing by PlayerSettings.smartMixInProgress.collectAsStateWithLifecycle()

    val haptics = rememberHaptics()
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val autoMixHold = rememberAutoMixFrostHold()
    AnimatedVisibility(
        visible = at != null && ahead && !heard && !mixing,
        enter = expandVertically(tween(BEST_PART_FADE_MS)) +
            fadeIn(tween(BEST_PART_FADE_MS, delayMillis = BEST_PART_FADE_MS / 2)),
        exit = fadeOut(tween(BEST_PART_FADE_MS)) +
            shrinkVertically(tween(BEST_PART_FADE_MS, delayMillis = BEST_PART_FADE_MS / 2)),
        modifier = modifier,
    ) {
        val shape = CircleShape
        val label = stringResource(Res.string.best_part)
        val description = stringResource(Res.string.best_part_description)
        val chrome = LocalPlayerChrome.current
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .clip(shape)
                .glassFrost(hazeState, flat = reduceDynamicBlur || overlayOpen() || autoMixHold())
                .clickable(enabled = enabled, role = Role.Button) {
                    val target = at ?: return@clickable
                    haptics.play(Haptic.Tap)
                    heard = true
                    onSeek(target)
                }
                .semantics { contentDescription = description },
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .vibrantChrome(chrome)
                    .background(discFill(chrome)),
            )
            Box(Modifier.matchParentSize().glassRim(shape))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 12.dp, end = 15.dp, top = 7.dp, bottom = 7.dp),
            ) {
                Icon(
                    imageVector = LilyBloomIcons.MusicNote,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.W700,
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Just short of the best part already counts as there. */
private const val AHEAD_SLACK_MS = 400L

/** How far into the best part a playhead still counts as having heard it. */
private const val HEARD_WINDOW_MS = 20_000L

private const val BEST_PART_FADE_MS = 280

/** Thinner than the menu's slab, so the glass reads as glass over the artwork. */
private const val GLASS_SLAB_ALPHA = 0.38f

/** The slab alone, with no blur under it, thick enough to hold the glyph on any cover. */
private const val GLASS_FLAT_ALPHA = 0.72f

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

/** The plain transport row's height, kept from the dock it replaced. */
private val DOCK_HEIGHT = 72.dp

/** The play/pause touch target, the row's largest. */
private val DOCK_PLAY_DISC_SIZE = 68.dp

/** Previous/next in the transport row, between the mode glyphs and play/pause. */
private val DOCK_SKIP_GLYPH_SIZE = 36.dp
private val DOCK_SKIP_TOUCH_SIZE = 54.dp

/** Shuffle and repeat in the transport row, drawn smaller than the skips. */
private val DOCK_MODE_GLYPH_SIZE = 25.dp

/** Press circles in the transport row, held to its height so they never spill out. */
private val DOCK_PRESS_CIRCLE_DIAMETER = 60.dp

/** The top-right pill's surface: the app's base liquid-glass material. */
@Composable
private fun Modifier.playerGlassSurface(): Modifier =
    with(PlayerPlatform.host) {
        liquidGlassSurface(
            shape = RoundedCornerShape(percent = 50),
            fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            glassAlpha = 0.40f,
        )
    }

/** The portrait player's transport over the progress bar: shuffle, previous, play/pause. */
@Composable
internal fun TransportDock(
    isPlaying: Boolean,
    /** While the stream resolves and buffers, the play glyph would be a lie. */
    isLoading: Boolean,
    /** Lit whenever back has something to do — a track to step to. */
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    animationsActive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val ink = Color.White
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
    Box(modifier = modifier.fillMaxWidth()) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(DOCK_HEIGHT)
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockModeGlyph(
            icon = LilyBloomIcons.Shuffle,
            contentDescription = stringResource(Res.string.queue_shuffle),
            stateDescription = stringResource(
                if (shuffleEnabled) Res.string.shuffle_on else Res.string.shuffle_off,
            ),
            active = shuffleEnabled,
            ink = ink,
            haptic = if (shuffleEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
            tapWindowMs = SHUFFLE_TAP_WINDOW_MS,
            onClick = onToggleShuffle,
            modifier = Modifier.size(DOCK_HEIGHT),
        )
        TransportGlyph(
            icon = Res.drawable.ic_player_previous,
            contentDescription = stringResource(Res.string.widget_previous),
            size = DOCK_SKIP_GLYPH_SIZE,
            touchSize = DOCK_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            onClick = onPrevious,
            enabled = previousEnabled,
            haptic = Haptic.SkipPrevious,
            skipMotion = previousMotion,
            skipPrevious = true,
            tint = ink,
            pressCircleDiameter = DOCK_PRESS_CIRCLE_DIAMETER,
        )
        if (isLoading) {
            Box(Modifier.size(DOCK_PLAY_DISC_SIZE), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = ink,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(30.dp),
                )
            }
        } else {
            TransportGlyph(
                icon = if (isPlaying) Res.drawable.ic_player_pause else Res.drawable.ic_player_play,
                contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                size = 56.dp,
                touchSize = DOCK_PLAY_DISC_SIZE,
                onClick = onPlayPause,
                haptic = if (isPlaying) Haptic.Pause else Haptic.Resume,
                playPauseMotion = playPauseMotion,
                tint = ink,
                pressCircleDiameter = DOCK_PRESS_CIRCLE_DIAMETER,
            )
        }
        TransportGlyph(
            icon = Res.drawable.ic_player_next,
            contentDescription = stringResource(Res.string.widget_next),
            size = DOCK_SKIP_GLYPH_SIZE,
            touchSize = DOCK_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            onClick = onNext,
            enabled = nextEnabled,
            haptic = Haptic.SkipNext,
            skipMotion = nextMotion,
            tint = ink,
            pressCircleDiameter = DOCK_PRESS_CIRCLE_DIAMETER,
        )
        DockModeGlyph(
            icon = if (repeatMode == RepeatModes.ONE) {
                LilyBloomIcons.QueueRepeatOne
            } else {
                LilyBloomIcons.QueueRepeat
            },
            contentDescription = stringResource(Res.string.queue_repeat),
            stateDescription = when (repeatMode) {
                RepeatModes.ONE -> stringResource(Res.string.repeat_one)
                RepeatModes.ALL -> stringResource(Res.string.repeat_all)
                else -> stringResource(Res.string.repeat_off)
            },
            active = repeatMode != RepeatModes.OFF,
            ink = ink,
            haptic = when (repeatMode) {
                RepeatModes.OFF -> Haptic.ToggleOn
                RepeatModes.ONE -> Haptic.ToggleOff
                else -> Haptic.Select
            },
            onClick = onCycleRepeat,
            modifier = Modifier.size(DOCK_HEIGHT),
        )
    }
    }
}

/** Shuffle or repeat in the plain transport row. */
@Composable
private fun DockModeGlyph(
    icon: ImageVector,
    contentDescription: String,
    stateDescription: String,
    active: Boolean,
    ink: Color,
    haptic: Haptic,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Taps inside this window of the last accepted one are dropped. */
    tapWindowMs: Long = 0L,
) {
    val haptics = rememberHaptics()
    val lastTap = remember { mutableLongStateOf(-tapWindowMs) }
    val dotAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        label = "dockModeDot",
    )
    val glyphAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0.55f,
        label = "dockModeGlyph",
    )
    Box(
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
            ) {
                val now = uptimeMillis()
                if (now - lastTap.longValue >= tapWindowMs) {
                    lastTap.longValue = now
                    haptics.play(haptic)
                    onClick()
                }
            }
            .semantics {
                this.contentDescription = contentDescription
                this.stateDescription = stateDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(
            targetState = icon,
            animationSpec = tween(durationMillis = 180),
            label = "dockModeIcon",
        ) { glyph ->
            Icon(
                imageVector = glyph,
                contentDescription = null,
                tint = ink.copy(alpha = glyphAlpha),
                modifier = Modifier.size(DOCK_MODE_GLYPH_SIZE),
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 9.dp)
                .size(4.dp)
                .clip(CircleShape)
                .background(ink.copy(alpha = dotAlpha), CircleShape),
        )
    }
}

/** Lyrics, output (and party when shown), and queue in every player pane. */
@Composable
internal fun PlayerActionRow(
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    repeatMode: Int,
    shuffleEnabled: Boolean,
    queueRepeatBadgePresence: State<Float>,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onOpenOutput: () -> Unit,
    onListenTogether: () -> Unit,
    /** Opens [ListenTogetherMembersSheet] rather than settings directly. */
    onOpenListenTogetherMembers: () -> Unit,
) {
    val showPartyButton by PlayerSettings.showListenTogetherButton.collectAsStateWithLifecycle()
    val inParty = rememberPartyBadge().inParty
    val compact = !showPartyButton && !inParty
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val edgeInset = ((maxWidth - BOTTOM_ACTION_SIZE * 2 - pillWidth(3)) / 4).coerceAtLeast(0.dp)
        val compactInset = ((maxWidth - BOTTOM_ACTION_SIZE * 2 - pillWidth(2)) / 4).coerceAtLeast(0.dp)
        val closeIn = compactInset - edgeInset
        val compactness = animateFloatAsState(
            targetValue = if (compact) 1f else 0f,
            animationSpec = tween(220),
            label = "actionRowCompact",
        )
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = edgeInset),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset((closeIn.toPx() * compactness.value).roundToInt(), 0) },
            ) {
                BottomGlyph(
                    icon = LilyBloomIcons.LyricsQuote,
                    contentDescription = stringResource(if (lyricsOpen) Res.string.close_lyrics else Res.string.open_lyrics),
                    onClick = onToggleLyrics,
                    highlighted = lyricsOpen,
                    vibrant = true,
                )
            }
            OutputPartyPill(
                onOutput = onOpenOutput,
                onParty = onListenTogether,
                onOpenMembers = onOpenListenTogetherMembers,
            )
            val (badgeIcon, badgeStatus) = when {
                repeatMode == RepeatModes.ONE -> LilyBloomIcons.QueueRepeatOne to Res.string.repeat_one
                shuffleEnabled -> LilyBloomIcons.Shuffle to Res.string.shuffle_on
                repeatMode == RepeatModes.ALL -> LilyBloomIcons.QueueRepeat to Res.string.repeat_all
                else -> null to null
            }
            val blendInParent = badgeIcon != null && LocalPlayerChrome.current
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .offset { IntOffset(-(closeIn.toPx() * compactness.value).roundToInt(), 0) }
                    .then(if (badgeIcon != null) Modifier.queueRepeatDisc(queueRepeatBadgePresence) else Modifier)
                    .then(
                        when {
                            blendInParent && queueOpen && !BOTTOM_ROW_BRIGHT -> Modifier.additiveChrome(true)
                            blendInParent -> Modifier.brightRowChrome(blendInParent)
                            badgeIcon != null -> Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            else -> Modifier
                        },
                    ),
            ) {
                BottomGlyph(
                    icon = LilyBloomIcons.Queue,
                    contentDescription = stringResource(Res.string.up_next),
                    onClick = onToggleQueue,
                    highlighted = queueOpen,
                    haptic = if (queueOpen) Haptic.Tap else Haptic.Expand,
                    vibrant = true,
                    statusDescription = if (!queueOpen && badgeStatus != null) stringResource(badgeStatus) else null,
                    blendInParent = blendInParent,
                )
                if (badgeIcon != null) {
                    QueueRepeatBadge(badgeIcon, queueRepeatBadgePresence, blendInParent, Modifier.matchParentSize())
                }
            }
        }
    }
}

@Composable
internal fun rememberQueueRepeatBadgePresence(queueOpen: Boolean, repeatMode: Int, shuffleEnabled: Boolean): State<Float> {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val showBadge = !queueOpen && (shuffleEnabled || repeatMode == RepeatModes.ALL || repeatMode == RepeatModes.ONE)
    val target = if (showBadge) 1f else 0f
    if (reduceAnimation) return rememberUpdatedState(target)
    return animateFloatAsState(
        targetValue = target,
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "queueRepeatBadge",
    )
}

@Composable
private fun QueueRepeatBadge(icon: ImageVector, presence: State<Float>, chrome: Boolean, modifier: Modifier) {
    val ink = if (chrome) brightRowInk() else chromeWhite(0.95f)
    Box(
        modifier = modifier.queueRepeatDisc(presence, cutout = true)
            .absolutePadding(top = QueueRepeatBadgeInset, right = QueueRepeatBadgeInset),
        contentAlignment = AbsoluteAlignment.TopRight,
    ) {
        Box(
            modifier = Modifier.size(QueueRepeatBadgeSize)
                .graphicsLayer {
                    val shown = presence.value
                    alpha = shown
                    val scale = queueRepeatBadgeScale(shown)
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
        }
    }
}

private val QueueRepeatBadgeInset = 4.dp
private val QueueRepeatBadgeSize = 17.dp
private fun queueRepeatBadgeScale(shown: Float) = 0.8f + 0.2f * shown

private fun Modifier.queueRepeatDisc(presence: State<Float>, cutout: Boolean = false): Modifier = drawWithCache {
    val radius = QueueRepeatBadgeSize.roundToPx() / 2f
    val inset = QueueRepeatBadgeInset.roundToPx()
    val center = Offset(size.width - inset - radius, inset + radius)
    val brush = if (cutout) playerPressCircleBrush(Color.Black, center, radius, alpha = 1f)
    else playerPressCircleBrush(Color.White, center, radius)
    val blendMode = if (cutout) BlendMode.DstOut else BlendMode.SrcOver
    onDrawBehind {
        val shown = presence.value
        if (shown > 0f) {
            scale(queueRepeatBadgeScale(shown), pivot = center) {
                drawCircle(brush, radius, center, alpha = shown, blendMode = blendMode)
            }
        }
    }
}

/** The queue's playback modes; the caller keeps this above the list viewport. */
@Composable
internal fun QueuePlaybackControls(
    shuffleEnabled: Boolean,
    repeatMode: Int,
    autoplayEnabled: Boolean,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    autoMixControl: (@Composable (Modifier) -> Unit)?,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QueuePlaybackPill(
                icon = LilyBloomIcons.Shuffle,
                label = stringResource(Res.string.queue_shuffle),
                state = stringResource(if (shuffleEnabled) Res.string.shuffle_on else Res.string.shuffle_off),
                active = shuffleEnabled,
                haptic = if (shuffleEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
                onClick = onToggleShuffle,
                modifier = Modifier.weight(1f),
                tapWindowMs = SHUFFLE_TAP_WINDOW_MS,
            )
            QueuePlaybackPill(
                icon = if (repeatMode == RepeatModes.ONE) LilyBloomIcons.QueueRepeatOne else LilyBloomIcons.QueueRepeat,
                label = stringResource(Res.string.queue_repeat),
                state = when (repeatMode) {
                    RepeatModes.ONE -> stringResource(Res.string.repeat_one)
                    RepeatModes.ALL -> stringResource(Res.string.repeat_all)
                    else -> stringResource(Res.string.repeat_off)
                },
                active = repeatMode != RepeatModes.OFF,
                haptic = when (repeatMode) {
                    RepeatModes.OFF -> Haptic.ToggleOn
                    RepeatModes.ONE -> Haptic.ToggleOff
                    else -> Haptic.Select
                },
                onClick = onCycleRepeat,
                modifier = Modifier.weight(1f),
            )
            QueuePlaybackPill(
                icon = LilyBloomIcons.Infinity,
                label = stringResource(Res.string.autoplay),
                state = stringResource(if (autoplayEnabled) Res.string.autoplay_on else Res.string.autoplay_off),
                active = autoplayEnabled,
                haptic = if (autoplayEnabled) Haptic.ToggleOff else Haptic.ToggleOn,
                onClick = onToggleAutoplay,
                modifier = Modifier.weight(1f),
                tapWindowMs = AUTOPLAY_TAP_WINDOW_MS,
            )
            autoMixControl?.invoke(Modifier.weight(1f))
        }
    }
}

/** Uses the queue treatment without taking ownership of the platform setting. */
@Composable
fun QueueAutoMixPill(checked: Boolean, enabled: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    QueuePlaybackPill(
        icon = LilyBloomIcons.QueueAutoMix,
        label = stringResource(Res.string.queue_automix),
        state = stringResource(if (checked) Res.string.queue_automix_on else Res.string.queue_automix_off),
        active = checked,
        haptic = if (checked) Haptic.ToggleOff else Haptic.ToggleOn,
        onClick = onToggle,
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
private fun QueuePlaybackPill(
    icon: ImageVector,
    label: String,
    state: String,
    active: Boolean,
    haptic: Haptic,
    onClick: () -> Unit,
    modifier: Modifier,
    tapWindowMs: Long = 0L,
    enabled: Boolean = true,
) {
    val fill by animateColorAsState(Color.White.copy(alpha = if (active) 0.76f else 0.14f), label = "queuePillFill")
    val ink by animateColorAsState(if (active) Color.Black.copy(alpha = 0.9f) else Color.White, label = "queuePillInk")
    val haptics = rememberHaptics()
    val lastTap = remember { mutableLongStateOf(-tapWindowMs) }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
            ) {
                val now = uptimeMillis()
                if (now - lastTap.longValue >= tapWindowMs) {
                    lastTap.longValue = now
                    haptics.play(haptic)
                    onClick()
                }
            }
            .semantics {
                contentDescription = label
                stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth()
                .height(36.dp)
                .clip(CircleShape)
                .background(fill)
                .indication(interaction, ripple(bounded = false, color = ink)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
        }
    }
}

/** How much more of the ink [CircleGlyph]'s disc takes than its plain white. */
private const val CIRCLE_DISC_DODGE_GAIN = 2.5f

/** The star and ⋯ discs' fill at rest. */
private const val CIRCLE_DISC_ALPHA = 0.18f

/** The lyrics, output and queue glyphs, and the volume bar's speakers. */
private const val BOTTOM_ROW_BRIGHT = true

/** The bottom row's ink: solid, and a lighter grey than [VibrantChromeInk] for a dodge of. */
private val BrightChromeInk = Color(0xFFAAAAAA)

/** The timestamps and the quality badge between them dodged as the bottom row's glyphs. */
private const val SCRUBBER_LABELS_DODGED = true

/** The volume bar's two speakers, drawn as the bottom row's glyphs are. */
@Composable
@ReadOnlyComposable
private fun brightRowInk(): Color = when {
    !BOTTOM_ROW_BRIGHT -> VibrantChromeInk
    LocalChromeSoftened.current -> SoftenedChromeInk
    else -> BrightChromeInk
}

/** [BrightChromeInk] a touch down, about 2.75x, for [LocalChromeSoftened]. */
private val SoftenedChromeInk = Color(0xFFA2A2A2)

private fun Modifier.brightRowChrome(chrome: Boolean): Modifier = vibrantChrome(chrome)

/** The seek and volume bars dodged as the bottom row's glyphs are. */
private const val SLIDERS_DODGED = true

/** The bars' ink: a shade lighter than the bottom row's, for about 3.2x. */
private val SliderChromeInk = Color(0xFFB0B0B0)

/** [SliderChromeInk] a touch down, about 2.9x, for [LocalChromeSoftened]. */
private val SoftenedSliderInk = Color(0xFFA8A8A8)

@Composable
@ReadOnlyComposable
private fun sliderChromeInk(): Color =
    if (LocalChromeSoftened.current) SoftenedSliderInk else SliderChromeInk

/** The unplayed track's share of [SliderChromeInk]. */
private const val SLIDER_TRACK_ALPHA = 0.6f

/** Played, unplayed and the Automix window, in the bars' ink. */
private data class SliderInk(val active: Color, val inactive: Color, val marker: Color)

/** Null where the bars are drawn as they always were. */
@Composable
private fun sliderInk(): SliderInk? =
    if (LocalPlayerChrome.current && SLIDERS_DODGED) {
        SliderInk(
            active = sliderChromeInk(),
            inactive = sliderChromeInk().copy(alpha = SLIDER_TRACK_ALPHA),
            marker = sliderChromeInk().copy(alpha = 0.75f),
        )
    } else {
        null
    }

/** Circular hit target used for the track menu and the like control. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CircleGlyph(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    /** A hold that does the same as the tap, for the ⋯ menu's drag-select. */
    onLongClick: (() -> Unit)? = null,
    active: Boolean = false,
    haptic: Haptic = Haptic.Tap,
    modifier: Modifier = Modifier,
    showDisc: Boolean = true,
    iconSize: androidx.compose.ui.unit.Dp = 19.dp,
    /** The glyph's ink. */
    tint: Color = Color.White,
) {
    val haptics = rememberHaptics()
    val discAlpha by animateFloatAsState(
        targetValue = if (active) 0.34f else CIRCLE_DISC_ALPHA,
        label = "glyphDisc",
    )
    val chrome = LocalPlayerChrome.current
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    haptics.play(haptic)
                    onClick()
                },
                onLongClick = onLongClick?.let { longClick ->
                    {
                        haptics.play(haptic)
                        longClick()
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (showDisc) {
            if (tint.luminance() > 0.5f) {
                Box(
                    Modifier
                        .matchParentSize()
                        .vibrantChrome(chrome)
                        .background(discFill(chrome, discAlpha)),
                )
                Box(Modifier.matchParentSize().glassRim(CircleShape))
            } else {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = discAlpha * 0.45f), CircleShape)
                        .border(0.5.dp, Color.Black.copy(alpha = 0.08f), CircleShape),
                )
            }
        }
        Crossfade(
            targetState = icon,
            animationSpec = tween(durationMillis = 180),
            label = "playerMenuGlyph",
        ) { glyph ->
            Icon(
                imageVector = glyph,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/** The star and ⋯ discs' fill at [alpha]: under the blend. */
private fun discFill(chrome: Boolean, alpha: Float = CIRCLE_DISC_ALPHA): Color =
    if (chrome) {
        VibrantChromeInk.copy(alpha = (alpha * CIRCLE_DISC_DODGE_GAIN).coerceAtMost(1f))
    } else {
        Color.White.copy(alpha = alpha)
    }

/** The floating pill that holds the player's top-right actions — the star and the ⋯ menu. */
@Composable
internal fun PlayerActionPill(
    modifier: Modifier = Modifier,
    content: @Composable (contentColor: Color) -> Unit,
) {
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val pillShape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .shadow(elevation = 14.dp, shape = pillShape, clip = false)
            .playerGlassSurface()
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        content(if (light) Color.Black else Color.White)
    }
}

/** Whether an AutoMix transition is armed or mixing. */
@Composable
internal fun rememberAutoMixFrostHold(): () -> Boolean {
    val feed = PlayerPlatform.host.autoMixVisualState ?: return { false }
    val visual = feed.collectAsStateWithLifecycle()
    val hold = remember(visual) {
        derivedStateOf { visual.value?.let { it.mixActive || it.phase == AutoMixVisualPhase.ARMED } == true }
    }
    return { hold.value }
}

/** Glass's body: the ⋯ menu's frost, blurring the player live under a thin charcoal slab. */
internal fun Modifier.glassFrost(hazeState: HazeState?, flat: Boolean): Modifier =
    if (flat || hazeState == null) {
        background(MenuFrostDark.copy(alpha = GLASS_FLAT_ALPHA))
    } else {
        liveMenuFrost(hazeState, MenuFrostDark, alpha = GLASS_SLAB_ALPHA)
    }

/** Glass's edge: a hairline rim, brighter along the top where the light would catch it. */
internal fun Modifier.glassRim(shape: Shape): Modifier = border(
    width = 1.dp,
    brush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.42f),
        1f to Color.White.copy(alpha = 0.14f),
    ),
    shape = shape,
)

/** Transport / bottom glyphs. */
@Composable
private fun TransportGlyph(
    icon: DrawableResource,
    contentDescription: String,
    size: androidx.compose.ui.unit.Dp,
    touchSize: androidx.compose.ui.unit.Dp = size,
    onClick: () -> Unit,
    enabled: Boolean = true,
    haptic: Haptic = Haptic.Tap,
    /** Vertical squash of the glyph alone; its width and touch box are untouched. */
    heightScale: Float = 1f,
    skipMotion: PlayerSkipMotion? = null,
    skipPrevious: Boolean = false,
    playPauseMotion: ExpandedPlayPauseMotion? = null,
    /** The glyph's ink. */
    tint: Color = Color.White,
    /** Draw-only press circle; the dock asks for one that fits its height. */
    pressCircleDiameter: Dp = PLAYER_PRESS_CIRCLE_DIAMETER,
) {
    val haptics = rememberHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val alpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.3f,
        label = "transportAlpha",
    )
    Box(
        modifier = Modifier
            .size(touchSize)
            .then(
                if (skipMotion != null) Modifier.playerSkipPressCircle(
                    motion = skipMotion,
                    interactionSource = interactionSource,
                    enabled = enabled,
                    tint = tint.copy(alpha = alpha),
                    glyphSize = size,
                    diameter = pressCircleDiameter,
                ) else if (playPauseMotion != null) Modifier.expandedPlayPausePressCircle(
                    motion = playPauseMotion,
                    interactionSource = interactionSource,
                    tint = tint.copy(alpha = alpha),
                    glyphSize = size,
                    diameter = pressCircleDiameter,
                ) else Modifier,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
            ) {
                haptics.play(haptic)
                skipMotion?.onTap()
                playPauseMotion?.onTap()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (skipMotion != null) {
            PlayerSkipGlyph(
                motion = skipMotion,
                contentDescription = contentDescription,
                tint = tint.copy(alpha = alpha),
                modifier = Modifier
                    .size(size)
                    .then(if (heightScale != 1f) Modifier.graphicsLayer { scaleY = heightScale } else Modifier),
                previous = skipPrevious,
            )
        } else if (playPauseMotion != null) {
            ExpandedPlayPauseGlyph(
                motion = playPauseMotion,
                interactionSource = interactionSource,
                playPainter = painterResource(Res.drawable.ic_player_play),
                pausePainter = painterResource(Res.drawable.ic_player_pause),
                contentDescription = contentDescription,
                tint = tint.copy(alpha = alpha),
                modifier = Modifier.size(size),
            )
        } else {
            Icon(
                painter = painterResource(icon),
                contentDescription = contentDescription,
                tint = tint.copy(alpha = alpha),
                modifier = Modifier
                    .size(size)
                    .then(if (heightScale != 1f) Modifier.graphicsLayer { scaleY = heightScale } else Modifier),
            )
        }
    }
}

/** The skip glyphs' width, and their touch box, beside the larger play button. */
private val PLAYER_SKIP_ICON_SIZE = 53.dp
private val PLAYER_SKIP_TOUCH_SIZE = 53.dp

/** Draw-only diameter shared by expanded playback controls; hit targets stay unchanged. */
private val PLAYER_PRESS_CIRCLE_DIAMETER = 60.dp

/** The skip glyphs are drawn a little flatter than they are wide. */
private const val PLAYER_SKIP_HEIGHT_SCALE = 0.85f

private val BOTTOM_ACTION_SIZE = 44.dp

/** What the lyrics and queue glyphs are drawn at inside [BOTTOM_ACTION_SIZE]. */
private val BOTTOM_ICON_SIZE = 26.dp

/** The lit lyrics/queue disc: the glyph fills about three quarters of it. */
private val BOTTOM_ACTIVE_TILE_SIZE = 35.dp
private const val BOTTOM_ACTIVE_TILE_ALPHA = 0.62f

/** One half of the output capsule — wider than it is tall. */
private val PILL_SEGMENT_WIDTH = 64.dp

/** Optical sizes, not equal ones. */
private val PILL_OUTPUT_SIZE = 23.dp
private val PILL_PARTY_SIZE = 22.dp

/** Cast and Tv run 92% of their box wide; at 23dp they read bigger than the rest. */
private val PILL_OUTPUT_WIDE_SIZE = 21.dp

/** AirPlay fills its whole box, where the Material glyphs either side leave a margin in. */
private val PILL_OUTPUT_AIRPLAY_SIZE = 19.5.dp

/** Watch is drawn the full height of its box. */
private val PILL_OUTPUT_TALL_SIZE = 17.dp

/** The earphones are half again as wide as they are tall. */
private val PILL_OUTPUT_BUDS_SIZE = 29.dp

/** What a segment's glyph is drawn at when it has no optical quirk to correct. */
private val PILL_ICON_SIZE = 24.dp

/** How wide a capsule of [segments] comes out, dividers included. */
private fun pillWidth(segments: Int): Dp =
    PILL_SEGMENT_WIDTH * segments + 1.dp * (segments - 1)

/** A row of controls joined into one capsule. */
@Composable
private fun Pill(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .height(BOTTOM_ACTION_SIZE)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun PillDivider() {
    Box(
        Modifier
            .width(1.dp)
            .fillMaxHeight()
            .background(Color.White.copy(alpha = 0.20f)),
    )
}

/** The two ends of "where is this playing": the output capsule. */
@Composable
private fun OutputPartyPill(
    onOutput: () -> Unit,
    onParty: () -> Unit,
    /** Who's in it, before the settings page — see [ListenTogetherMembersSheet]. */
    onOpenMembers: () -> Unit,
) {
    val badge = rememberPartyBadge()
    val shown by PlayerSettings.showListenTogetherButton.collectAsStateWithLifecycle()
    val output = rememberOutputGlyph()
    if (!shown && !badge.inParty) {
        BottomGlyph(
            icon = output.icon,
            iconSize = output.size * (BOTTOM_ICON_SIZE / PILL_OUTPUT_SIZE),
            contentDescription = stringResource(Res.string.audio_output),
            onClick = onOutput,
            vibrant = true,
        )
        return
    }
    Pill {
        PillSegment(
            icon = output.icon,
            iconSize = output.size,
            contentDescription = stringResource(Res.string.audio_output),
            onClick = onOutput,
            vibrant = true,
        )
        PillDivider()
        PillSegment(
            icon = Icons.Rounded.Person,
            iconSize = PILL_PARTY_SIZE,
            contentDescription = if (badge.inParty) {
                stringResource(Res.string.listen_together_open_count, badge.members)
            } else {
                stringResource(Res.string.listen_together_open)
            },
            onClick = if (badge.inParty) onOpenMembers else onParty,
            highlighted = badge.inParty,
            trailingLabel = when {
                !badge.inParty -> null
                badge.unreadChatCount > 0 -> badge.unreadChatCount.toString()
                else -> badge.members.toString()
            },
        )
    }
}

/** What the output segment shows: the thing the music is coming out of. */
@Composable
private fun rememberOutputGlyph(): OutputGlyph {
    val cast by PlayerPlatform.host.castState.collectAsStateWithLifecycle()
    val watch by PlayerPlatform.host.watchOutput.collectAsStateWithLifecycle()
    val active = rememberAudioOutputs().firstOrNull { it.isActive }
    return when {
        cast.connectedName != null -> OutputGlyph(Icons.Rounded.CastConnected, PILL_OUTPUT_WIDE_SIZE)
        watch.active -> OutputGlyph(Icons.Rounded.Watch, PILL_OUTPUT_TALL_SIZE)
        else -> when (active?.kind) {
            null, AudioOutputKind.PHONE -> OutputGlyph(LilyBloomIcons.AirPlay, PILL_OUTPUT_AIRPLAY_SIZE)
            AudioOutputKind.BLUETOOTH -> when (active.form) {
                BluetoothForm.BUDS -> OutputGlyph(vectorResource(Res.drawable.ic_output_buds), PILL_OUTPUT_BUDS_SIZE)
                BluetoothForm.SPEAKER -> OutputGlyph(vectorResource(Res.drawable.ic_output_speaker))
                BluetoothForm.CAR -> OutputGlyph(Icons.Rounded.DirectionsCar)
                BluetoothForm.HEADPHONES, BluetoothForm.UNKNOWN -> OutputGlyph(Icons.Rounded.Headphones)
            }
            AudioOutputKind.WIRED, AudioOutputKind.USB -> OutputGlyph(Icons.Rounded.Headphones)
            AudioOutputKind.HDMI -> OutputGlyph(Icons.Rounded.Tv, PILL_OUTPUT_WIDE_SIZE)
            AudioOutputKind.OTHER -> OutputGlyph(vectorResource(Res.drawable.ic_output_speaker))
        }
    }
}

/** An output glyph and the size that makes it match the others — see [PILL_OUTPUT_SIZE]. */
private data class OutputGlyph(val icon: ImageVector, val size: Dp = PILL_OUTPUT_SIZE)

/** One control inside a [Pill] — [BottomGlyph]'s twin, squared off. */
@Composable
private fun PillSegment(
    contentDescription: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    iconSize: Dp = PILL_ICON_SIZE,
    label: String? = null,
    trailingLabel: String? = null,
    highlighted: Boolean = false,
    haptic: Haptic = Haptic.Tap,
    loading: Boolean = false,
    /** See [BottomGlyph], where the same window means the same thing. */
    tapWindowMs: Long = 0L,
    /** Per-segment override — see [OutputPartyPill]'s three-up capsule. */
    width: Dp = PILL_SEGMENT_WIDTH,
    /** See [BottomGlyph], where the same flag means the same thing. */
    vibrant: Boolean = false,
) {
    val haptics = rememberHaptics()
    val lastTap = remember { mutableLongStateOf(-tapWindowMs) }
    val chrome = LocalPlayerChrome.current
    Box(
        modifier = Modifier
            .width(width)
            .height(BOTTOM_ACTION_SIZE)
            .additiveChrome(chrome && !vibrant)
            .background(if (highlighted) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = !loading,
            ) {
                val now = uptimeMillis()
                if (now - lastTap.longValue >= tapWindowMs) {
                    lastTap.longValue = now
                    haptics.play(haptic)
                    onClick()
                }
            }
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        val tint = when {
            vibrant && chrome -> brightRowInk()
            !highlighted -> chromeWhite(0.75f)
            chrome -> Color.White.copy(alpha = CHROME_FULL_ALPHA)
            else -> Color.White
        }
        Crossfade(
            targetState = loading,
            modifier = Modifier.vibrantChrome(chrome && vibrant),
            animationSpec = tween(durationMillis = 200),
            label = "pillSegmentLoading",
        ) { isLoading ->
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(17.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
            } else if (icon != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Crossfade(
                        targetState = icon to iconSize,
                        animationSpec = tween(durationMillis = 200),
                        label = "pillSegmentIcon",
                    ) { (currentIcon, currentSize) ->
                        Icon(
                            imageVector = currentIcon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(currentSize),
                        )
                    }
                    if (trailingLabel != null) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = trailingLabel,
                            color = tint,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else if (label != null) {
                Text(
                    text = label,
                    color = tint,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** The line under the transport: normally the output. */
@Composable
internal fun OutputCaption(
    accountName: String?,
    onOpenOutput: () -> Unit,
    /** Who's in it, before the settings page — see [ListenTogetherMembersSheet]. */
    onOpenMembers: () -> Unit,
) {
    val badge = rememberPartyBadge()
    val outputName = rememberAudioOutputName(accountName)
    val outputFormat by PlayerPlatform.host.outputFormat.collectAsStateWithLifecycle()
    val jamName = badge.hostFirstName
        ?.let { stringResource(Res.string.listen_together_jam, it) }
        ?: stringResource(Res.string.listen_together_jam_unnamed)
    val captionModifier = Modifier
        .fillMaxWidth(0.65f)
        .additiveChrome(LocalPlayerChrome.current)
        .clickable { if (badge.inParty) onOpenMembers() else onOpenOutput() }
    if (!badge.inParty && (outputFormat.bitPerfect || outputFormat.dacLimited)) {
        ShimmerText(
            text = outputName,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            ),
            modifier = captionModifier,
        )
    } else {
        Text(
            text = if (badge.inParty) jamName else outputName,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = chromeWhite(0.55f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = captionModifier,
        )
    }
}

/** The three fields of a party the player draws — see [OutputPartyPill]. */
private data class PartyBadge(
    val inParty: Boolean,
    val members: Int,
    val hostFirstName: String?,
    val unreadChatCount: Int,
)

private fun PartyUi.badge(): PartyBadge = PartyBadge(
    inParty = inParty,
    members = members.size,
    hostFirstName = members.firstOrNull(PartyMember::isHost)
        ?.displayName
        ?.trim()
        ?.split(Regex("\\s+"))
        ?.firstOrNull()
        ?.takeIf { it.isNotBlank() },
    unreadChatCount = unreadChatCount,
)

/** Whether the host has taken control of the party this device is listening in. */
@Composable
internal fun rememberControlsLocked(): Boolean {
    val locked = remember {
        PlayerPlatform.host.party.map { it.controlsLocked }.distinctUntilChanged()
    }
    return locked
        .collectAsStateWithLifecycle(initialValue = PlayerPlatform.host.party.value.controlsLocked)
        .value
}

/** [PartyBadge] as it changes, and only when it actually does. `distinctUntilChanged` is. */
@Composable
private fun rememberPartyBadge(): PartyBadge {
    val badges = remember {
        PlayerPlatform.host.party.map { it.badge() }.distinctUntilChanged()
    }
    return badges
        .collectAsStateWithLifecycle(initialValue = PlayerPlatform.host.party.value.badge())
        .value
}

@Composable
private fun BottomGlyph(
    icon: ImageVector?,
    contentDescription: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    haptic: Haptic = Haptic.Tap,
    label: String? = null,
    iconSize: Dp = BOTTOM_ICON_SIZE,
    /** Shortest gap between taps that both reach [onClick]. */
    tapWindowMs: Long = 0L,
    /** Dodged rather than added, for the bottom row's glyphs — see [vibrantChrome]. */
    vibrant: Boolean = false,
    statusDescription: String? = null,
    blendInParent: Boolean = false,
) {
    val haptics = rememberHaptics()
    val lastTap = remember { mutableLongStateOf(-tapWindowMs) }
    val tileChrome = LocalPlayerChrome.current
    val tileDodged = tileChrome && vibrant && BOTTOM_ROW_BRIGHT
    val tileColor = if (tileDodged) brightRowInk() else chromeWhite(BOTTOM_ACTIVE_TILE_ALPHA)
    Box(
        modifier = Modifier
            .size(BOTTOM_ACTION_SIZE)
            .then(
                if (highlighted) {
                    (
                        when {
                            !blendInParent && tileDodged -> Modifier.vibrantChrome(true)
                            !blendInParent && tileChrome -> Modifier.additiveChrome(true)
                            else -> Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        }
                    )
                        .drawWithContent {
                            drawContent()
                            drawCircle(
                                color = tileColor,
                                radius = BOTTOM_ACTIVE_TILE_SIZE.toPx() / 2f,
                                blendMode = BlendMode.SrcOut,
                            )
                        }
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                val now = uptimeMillis()
                if (now - lastTap.longValue >= tapWindowMs) {
                    lastTap.longValue = now
                    haptics.play(haptic)
                    onClick()
                }
            }
            .semantics {
                this.contentDescription = contentDescription
                if (statusDescription != null) stateDescription = statusDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        val chrome = LocalPlayerChrome.current && !highlighted
        val tint = when {
            vibrant && chrome -> brightRowInk()
            highlighted -> Color.White
            else -> chromeWhite(0.75f)
        }
        val glyphChrome = when {
            blendInParent -> Modifier
            vibrant -> Modifier.vibrantChrome(chrome)
            else -> Modifier.additiveChrome(chrome)
        }
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(iconSize).then(glyphChrome),
            )
        } else if (label != null) {
            Text(
                text = label,
                color = tint,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                modifier = glyphChrome,
            )
        }
    }
}

/** A credit that links somewhere, when [browseId] is known. */
internal fun Modifier.opensPage(browseId: String?, onOpen: (String) -> Unit): Modifier =
    if (browseId == null) {
        this
    } else {
        clip(LinkPressShape).clickable { onOpen(browseId) }
    }

/** The press shape of anything in the player that links somewhere. */
private val LinkPressShape = RoundedCornerShape(6.dp)

/** How fast the title/artist marquee crawls — unhurried, not a ticker. */
private const val MARQUEE_DP_PER_SEC = 26f

/** Clear air between the tail of the line and the copy chasing it round. */
private val MARQUEE_GAP = 48.dp

/** How long a line sits back at its start before the next pass — the "5 seconds" rest. */
private const val MARQUEE_REST_MS = 5_000L

/** Artist's head start is ceded to the title when both are scrolling. */
internal const val MARQUEE_ARTIST_STAGGER_MS = 3_000L

/** A single line of text that scrolls in place. */
@Composable
internal fun MarqueeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    startDelayMillis: Long = 0L,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onOverflowChange: (Boolean) -> Unit = {},
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(6.dp))
        }
        BoxWithConstraints(Modifier.weight(1f, fill = false).clipToBounds()) {
            val maxWidthPx = constraints.maxWidth
            val layout = remember(text, style, maxWidthPx) {
                textMeasurer.measure(text = text, style = style, maxLines = 1, softWrap = false)
            }
            val overflowing = layout.size.width > maxWidthPx
            val crawls = enabled && overflowing
            LaunchedEffect(crawls) { onOverflowChange(crawls) }

            val travelPx = if (crawls) {
                layout.size.width + with(density) { MARQUEE_GAP.roundToPx() }
            } else {
                0
            }

            val offsetX = remember { Animatable(0f) }
            LaunchedEffect(text, travelPx, startDelayMillis) {
                offsetX.snapTo(0f)
                if (travelPx <= 0) return@LaunchedEffect
                val pxPerMs = with(density) { MARQUEE_DP_PER_SEC.dp.toPx() } / 1000f
                val scrollMs = (travelPx / pxPerMs).roundToInt().coerceAtLeast(400)
                delay(startDelayMillis)
                while (true) {
                    offsetX.animateTo(-travelPx.toFloat(), tween(scrollMs, easing = LinearEasing))
                    offsetX.snapTo(0f)
                    delay(MARQUEE_REST_MS)
                }
            }

            Row(
                modifier = Modifier
                    .marqueeFade(overflowing, travelPx) { offsetX.value }
                    .wrapContentWidth(align = Alignment.Start, unbounded = true)
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MarqueeLine(text = text, style = style, color = color)
                if (crawls) {
                    Spacer(Modifier.width(MARQUEE_GAP))
                    MarqueeLine(text = text, style = style, color = color)
                }
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

/** A marquee line's fades, where it [overflows] its box: out at its end always. */
private fun Modifier.marqueeFade(overflows: Boolean, travelPx: Int, offset: () -> Float): Modifier =
    if (!overflows) {
        this
    } else {
        composed {
            val fadePx = with(LocalDensity.current) { LINE_FADE.toPx() }
            fadingEdges(
                LINE_FADE,
                start = {
                    val moved = -offset()
                    minOf(moved, travelPx - moved) / fadePx
                },
                end = { 1f },
            )
        }
    }

/** One copy of a marquee's line, laid out at its full width rather than clipped. */
@Composable
private fun MarqueeLine(text: String, style: TextStyle, color: Color) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
    )
}

/** The artist line: [MarqueeText] again, with every credited name in it tappable. */
@Composable
internal fun ArtistCreditsMarquee(
    /** The credit line as the source spelled it — this is what gets drawn. */
    text: String,
    credits: List<ArtistCredit>,
    style: TextStyle,
    color: Color,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    startDelayMillis: Long = 0L,
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val segments = remember(text, credits) { creditSegments(text, credits) }

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(Modifier.weight(1f, fill = false).clipToBounds()) {
            val maxWidthPx = constraints.maxWidth
            val layout = remember(text, style, maxWidthPx) {
                textMeasurer.measure(text = text, style = style, maxLines = 1, softWrap = false)
            }
            val overflowing = layout.size.width > maxWidthPx
            val crawls = enabled && overflowing
            val travelPx = if (crawls) {
                layout.size.width + with(density) { MARQUEE_GAP.roundToPx() }
            } else {
                0
            }

            val offsetX = remember { Animatable(0f) }
            LaunchedEffect(text, travelPx, startDelayMillis) {
                offsetX.snapTo(0f)
                if (travelPx <= 0) return@LaunchedEffect
                val pxPerMs = with(density) { MARQUEE_DP_PER_SEC.dp.toPx() } / 1000f
                val scrollMs = (travelPx / pxPerMs).roundToInt().coerceAtLeast(400)
                delay(startDelayMillis)
                while (true) {
                    offsetX.animateTo(-travelPx.toFloat(), tween(scrollMs, easing = LinearEasing))
                    offsetX.snapTo(0f)
                    delay(MARQUEE_REST_MS)
                }
            }

            Row(
                modifier = Modifier
                    .marqueeFade(overflowing, travelPx) { offsetX.value }
                    .wrapContentWidth(align = Alignment.Start, unbounded = true)
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CreditLine(segments = segments, style = style, color = color, onOpenArtist = onOpenArtist)
                if (crawls) {
                    Spacer(Modifier.width(MARQUEE_GAP))
                    CreditLine(segments = segments, style = style, color = color, onOpenArtist = onOpenArtist)
                }
            }
        }
    }
}

/** One copy of the credit line: its stretches laid end to end, each credited one tappable. */
@Composable
private fun CreditLine(
    segments: List<CreditSegment>,
    style: TextStyle,
    color: Color,
    onOpenArtist: (browseId: String?, name: String) -> Unit,
) {
    segments.forEach { segment ->
        val credit = segment.credit
        Text(
            text = segment.text,
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = if (credit == null) {
                Modifier
            } else {
                Modifier
                    .clip(LinkPressShape)
                    .clickable { onOpenArtist(credit.browseId, credit.name) }
            },
        )
    }
}

/** Measure a child wider than its slot by [gutter] on each side and place it back over. */
internal fun Modifier.bleedHorizontally(gutter: Dp): Modifier = layout { measurable, constraints ->
    val extra = gutter.roundToPx() * 2
    val widened = if (constraints.hasBoundedWidth) {
        constraints.copy(
            minWidth = constraints.minWidth + extra,
            maxWidth = constraints.maxWidth + extra,
        )
    } else {
        constraints
    }
    val placeable = measurable.measure(widened)
    val width = (placeable.width - extra).coerceAtLeast(0)
    layout(width, placeable.height) {
        placeable.place(-(placeable.width - width) / 2, 0)
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val minutes = TimeUnit.MILLISECONDS.toMinutes(ms)
    val seconds = TimeUnit.MILLISECONDS.toSeconds(ms) % 60
    return "%d:%02d".format(Locale.ROOT, minutes, seconds)
}

/** The gap between the two timestamps under the seek bar. */
@Composable
private fun LosslessOrStats(
    isLoading: Boolean,
    stillRacing: Boolean,
    losslessRequested: Boolean,
    nerdStats: NerdStats.Snapshot?,
    modifier: Modifier = Modifier,
) {
    when {
        (stillRacing && nerdStats?.isLossless != true) ||
            (isLoading && losslessRequested && nerdStats == null) -> LosslessLabel(
            text = stringResource(Res.string.upgrading_quality),
            iconPainter = painterResource(Res.drawable.ic_lossless),
            pulsing = true,
            animated = false,
            modifier = modifier,
        )
        nerdStats?.isLossless == true -> LosslessLabel(
            text = stringResource(if (nerdStats.isHiRes) Res.string.hi_res_lossless else Res.string.lossless),
            iconPainter = painterResource(Res.drawable.ic_lossless),
            animated = true,
            modifier = modifier,
        )
        nerdStats?.isDolbyAtmos == true -> LosslessLabel(
            text = "Dolby Atmos",
            animated = true,
            iconPainter = painterResource(Res.drawable.ic_dolby_atmos),
            modifier = modifier,
        )
        nerdStats?.isHiQuality == true -> LosslessLabel(
            text = stringResource(Res.string.high_quality),
            animated = false,
            iconPainter = rememberVectorPainter(Icons.Rounded.Headphones),
            iconSize = 13.dp,
            modifier = modifier,
        )
        else -> {}
    }
}

/** A quality glyph ahead of the status label. */
@Composable
private fun LosslessLabel(
    text: String,
    animated: Boolean,
    iconPainter: Painter,
    modifier: Modifier = Modifier,
    /** Fades the whole label in and out, for a state that is still in progress. */
    pulsing: Boolean = false,
    /** Unspecified draws [iconPainter] at its own size. */
    iconSize: Dp = Dp.Unspecified,
) {
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val pulse = if (pulsing && !reduceAnimation) {
        rememberInfiniteTransition(label = "upgradingPulse").animateFloat(
            initialValue = 1f,
            targetValue = UPGRADING_PULSE_LOW,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = UPGRADING_PULSE_MS, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "upgradingPulseAlpha",
        )
    } else {
        null
    }
    val chrome = LocalPlayerChrome.current
    val dodged = chrome && SCRUBBER_LABELS_DODGED && !animated
    Row(
        modifier = modifier
            .graphicsLayer {
                alpha = pulse?.value ?: 1f
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .then(if (dodged) Modifier.brightRowChrome(true) else Modifier.additiveChrome(chrome)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (dodged) brightRowInk() else chromeWhite(if (animated) 0.7f else 0.45f)
        Icon(
            painter = iconPainter,
            contentDescription = null,
            tint = tint,
            modifier = if (iconSize.isSpecified) Modifier.size(iconSize) else Modifier,
        )
        Spacer(Modifier.width(4.dp))
        if (animated) {
            ShimmerText(text = text)
        } else {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = (MaterialTheme.typography.labelMedium.fontSize.value + BADGE_SIZE_BUMP).sp,
                ),
                color = if (dodged) brightRowInk() else chromeWhite(0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "Lossless", with a highlight band sweeping left to right across it every three seconds. */
@Composable
private fun ShimmerText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Medium,
        fontSize = (MaterialTheme.typography.labelMedium.fontSize.value + BADGE_SIZE_BUMP).sp,
    ),
    baseAlpha: Float = 0.55f,
) {
    val transition = rememberInfiniteTransition(label = "lossless-shimmer")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "lossless-shimmer-progress",
    )
    val tint = Color.White.copy(alpha = if (LocalPlayerChrome.current) CHROME_FULL_ALPHA else 1f)
    val baseColor = chromeWhite(baseAlpha)
    Text(
        text = text,
        style = style,
        color = tint,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val width = size.width
                val band = width * 0.6f
                val center = -band + progress.value * (width + 2 * band)
                drawRect(
                    brush = Brush.linearGradient(
                        colorStops = arrayOf(0f to baseColor, 0.5f to tint, 1f to baseColor),
                        start = Offset(center - band, 0f),
                        end = Offset(center + band, 0f),
                    ),
                    blendMode = BlendMode.SrcIn,
                )
            },
    )
}

/** "FLAC · 24-bit · 96.0 kHz · 4608 kbps · Stereo". */
@Composable
private fun NerdStats.Snapshot.describe(): String? {
    val parts = buildList {
        val codec = NerdStats.codecLabel(mimeType)
        when {
            container == null -> codec
            codec == null || codec == "PCM" -> container
            else -> "$codec ($container)"
        }?.let(::add)
        if (isLossless) bitDepth?.let { add(stringResource(Res.string.bit_depth, it)) }
        sampleRateHz?.let { add(NerdStats.megahertzLabel(it) ?: "%.1f kHz".format(Locale.ROOT, it / 1000f)) }
        bitrateKbps?.let { add("$it kbps") }
        channels?.let {
            add(
                when (it) {
                    1 -> stringResource(Res.string.mono)
                    2 -> stringResource(Res.string.stereo)
                    else -> stringResource(Res.string.channel_count, it)
                },
            )
        }
    }
    return parts.joinToString(" · ").takeIf { it.isNotEmpty() }
}

/** Wording for the stats line; see [TrackAnalysisState]. */
@Composable
private fun TrackAnalysisState.localizedLabel(): String = when (this) {
    TrackAnalysisState.ANALYSED -> stringResource(Res.string.analysis_complete)
    TrackAnalysisState.REFINING -> stringResource(Res.string.analysis_refining)
    TrackAnalysisState.ANALYSING -> stringResource(Res.string.analysis_in_progress)
    TrackAnalysisState.WAITING -> stringResource(Res.string.waiting)
    TrackAnalysisState.FAILED -> stringResource(Res.string.failed)
}
