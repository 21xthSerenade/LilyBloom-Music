package com.lilybloom.music.ui.lyricvideo

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.ALERT_CORNER
import com.lilybloom.music.ui.components.ALERT_WIDTH
import com.lilybloom.music.ui.components.AlertAction
import com.lilybloom.music.ui.components.AlertRule
import com.lilybloom.music.ui.components.SCRIM_COLOR
import com.lilybloom.music.ui.components.optimizedHazeEffect
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.replay.loadBitmap
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * The lyric video studio as its own full-screen page, the way the poster
 * editor is one: pushed the moment it is asked for, with the lyrics and
 * the sleeve loading behind a centred popup while the page settles, so
 * opening it from the Library, a playlist or the player never leaves a
 * frozen screen waiting on the network. The popup dismisses itself when
 * the first preview frame is ready; where the lyrics cannot be loaded it
 * says so plainly and offers a retry or a way out.
 *
 * The shell hides its bottom and mini bars while this route is up (see
 * the route check beside the bars in the main activity), and the song is
 * paused for the visit there too, resuming on the way out if it was
 * playing — the export cuts its audio from the file, so neither touches
 * the rendered video.
 */
@Composable
internal fun LyricVideoScreen(
    song: Song,
    durationMs: Long,
    positionMs: Long,
    hazeState: HazeState,
    contentPadding: PaddingValues,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Back closes the studio, loading popup and all, the same step the
    // top bar's back button takes; the preview's audio stops with it.
    BackHandler(onBack = onClose)
    var attempt by remember(song.videoId) { mutableIntStateOf(0) }
    var load by remember(song.videoId) { mutableStateOf<LyricVideoLoad?>(null) }
    var cover by remember(song.videoId) { mutableStateOf<Bitmap?>(null) }
    // The small sleeve rung the list or player already cached, asked
    // for beside the full cover: it lands first and stands as the
    // loading placeholder, so the wait is this song's colours from
    // the first frame instead of a blank page until the large
    // rendition arrives.
    var placeholderCover by remember(song.videoId) { mutableStateOf<Bitmap?>(null) }
    var studioReady by remember(song.videoId) { mutableStateOf(false) }
    // Which lyrics source the fetch is asking right now, named in the
    // loading popup so opening from a playlist shows the sources being
    // worked through in the listener's order, not a bare spinner that
    // ends in "no lyrics" with no sign anything was tried.
    var fetchingSource by remember(song.videoId) { mutableStateOf<String?>(null) }

    LaunchedEffect(song.videoId, attempt) {
        load = null
        studioReady = false
        fetchingSource = null
        cover = null
        placeholderCover = null
        // Artwork and lyrics together, at the same priority, the way
        // the player asks for them: the sleeve used to wait for the
        // lyrics race to finish before it was even requested, so the
        // studio's first frame paid both waits end to end. Whichever
        // lands first is kept — the sleeve becomes the loading
        // placeholder below — and the studio opens when both have,
        // so its first frame is still the one with the artwork in it.
        // A sleeve that cannot be fetched leaves the painter its
        // plain ground, as before. Both halves are per-song cached,
        // so a reopened studio usually finds them already here.
        coroutineScope {
            val coverJob = async {
                song.thumbnailUrl?.let { loadLyricVideoCover(context, it) }
            }
            val loadJob = async {
                loadLyricVideo(
                    context, song, durationMs, positionMs,
                    onSource = { fetchingSource = it },
                )
            }
            launch {
                placeholderCover = song.thumbnailUrl?.let {
                    loadBitmap(context, it, CARD_ART_PX)
                }
            }
            launch { cover = coverJob.await() }
            val result = loadJob.await()
            fetchingSource = null
            cover = coverJob.await()
            load = result
        }
    }

    // Opaque from the first frame: without its own ground the page
    // underneath — list, profile photo and all — showed through the
    // loading state until the sleeve landed.
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val loaded = load as? LyricVideoLoad.Loaded
        // While the first frame is still being fetched, the sleeve
        // sits blurred behind the popup, so the wait already looks
        // like this song rather than a blank page: the small cached
        // rung first, the full cover in its place when it lands.
        // The blur is drawn once — stepped down, then the painter's
        // own box blur — and stretched with bilinear filtering, so
        // it reads as soft colour, never as pixel blocks. No effect
        // runs per frame for it.
        val placeholder = cover ?: placeholderCover
        if (placeholder != null && (load == null || !studioReady)) {
            val blurred = remember(placeholder) {
                smoothPlaceholder(placeholder).asImageBitmap()
            }
            Image(
                bitmap = blurred,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
            )
            // A quiet scrim over the colours, so the popup and the
            // top bar keep their contrast on a bright sleeve.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SCRIM_COLOR),
            )
        }
        if (loaded != null) {
            key(attempt) {
                LyricVideoStudio(
                    request = loaded.request,
                    initialSelected = loaded.selected,
                    initialCover = cover,
                    coverPreloaded = true,
                    onFirstFrameReady = { studioReady = true },
                    contentPadding = contentPadding,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        when {
            load == null || (loaded != null && !studioReady) ->
                LyricVideoLoadingPopup(hazeState = hazeState, source = fetchingSource)
            load is LyricVideoLoad.NoLyrics -> LyricVideoLoadingPopup(
                hazeState = hazeState,
                error = stringResource(R.string.lyric_video_no_lyrics),
                onRetry = { attempt++ },
                onClose = onClose,
            )
            load is LyricVideoLoad.Failed -> LyricVideoLoadingPopup(
                hazeState = hazeState,
                error = stringResource(R.string.lyric_video_load_failed),
                onRetry = { attempt++ },
                onClose = onClose,
            )
        }
    }
}

/**
 * The studio over the player, for the lyrics share flow: the same
 * full-screen page, with its own title row and close button where the
 * route's top bar would be, and the same loading popup until the first
 * frame is ready. The request is already in hand here, so only the
 * sleeve and the first frame are waited on.
 */
@Composable
internal fun LyricVideoSheet(
    hazeState: HazeState,
    request: LyricsShareRequest,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialSelected: Set<Int>? = null,
) {
    val haptics = rememberHaptics()
    val context = LocalContext.current
    var studioReady by remember(request) { mutableStateOf(false) }
    BackHandler(onBack = onDismiss)
    // The sleeve is asked for the moment the sheet opens, in parallel
    // with the studio composing, so the studio's own load lands on
    // the cache entry this started instead of beginning after it.
    LaunchedEffect(request.artworkUrl) {
        request.artworkUrl?.let { loadLyricVideoCover(context, it) }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.lyric_video_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        )
                        .clickable(role = Role.Button) {
                            haptics.play(Haptic.Tap)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            LyricVideoStudio(
                request = request,
                initialSelected = initialSelected,
                // The track is still sounding under the player sheet, so
                // the segment waits for its play button here.
                autoPlayAudio = false,
                onFirstFrameReady = { studioReady = true },
                modifier = Modifier.weight(1f),
            )
        }
        if (!studioReady) {
            LyricVideoLoadingPopup(hazeState = hazeState)
        }
    }
}

/**
 * The wait, in the updater's own shape: a centred frosted card over a
 * flat scrim, a spinner and a formal "Please wait…" while the lyrics and
 * artwork load, dismissing itself the moment the studio's first frame is
 * ready. Where the load ends without lyrics, the same card says so and
 * stacks its actions under the message — Try Again, then Close — rather
 * than leaving a spinner turning over a dead end. Nothing here is a
 * system dialog; the card samples the same haze as the rest of the app.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun LyricVideoLoadingPopup(
    hazeState: HazeState,
    error: String? = null,
    onRetry: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    /** The lyrics source being asked, while the fetch is running. */
    source: String? = null,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(ALERT_CORNER)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SCRIM_COLOR)
            // The card is the whole of this state; taps behind it do
            // nothing rather than falling through to the page under it.
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(ALERT_WIDTH)
                .clip(shape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = HazeMaterials.regular(MaterialTheme.colorScheme.surface),
                        )
                    },
                )
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 19.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (error == null) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.lyric_video_please_wait),
                        modifier = Modifier.padding(top = 14.dp),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.W600,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    // The source being asked, in its own name: the fetch
                    // working through the listener's order is the proof
                    // the wait is doing something.
                    if (source != null) {
                        Text(
                            text = source,
                            modifier = Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.lyric_video_title),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.W600,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = error,
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (error != null && onRetry != null && onClose != null) {
                AlertRule()
                AlertAction(
                    label = stringResource(R.string.try_again),
                    emphasised = true,
                    onClick = onRetry,
                )
                AlertRule()
                AlertAction(
                    label = stringResource(R.string.close),
                    emphasised = false,
                    onClick = onClose,
                )
            }
        }
    }
}

/**
 * [cover] softened for the loading ground: halved down to a small
 * intermediate — each step keeps the detail the next spreads, where
 * one jump to a thumbnail threw it into blocks — then the painter's
 * box blur over it. Drawn once per sleeve, on a bitmap small enough
 * that the passes cost nothing; the stretch to full screen is
 * bilinear, so the result is a smooth wash of the sleeve's colours.
 */
private fun smoothPlaceholder(cover: Bitmap): Bitmap {
    var current = cover
    while (current.width > PLACEHOLDER_PX * 2 || current.height > PLACEHOLDER_PX * 2) {
        current = Bitmap.createScaledBitmap(
            current,
            (current.width / 2).coerceAtLeast(1),
            (current.height / 2).coerceAtLeast(1),
            true,
        )
    }
    val scale = PLACEHOLDER_PX.toFloat() / maxOf(current.width, current.height)
    val small = Bitmap.createScaledBitmap(
        current,
        (current.width * scale).toInt().coerceAtLeast(1),
        (current.height * scale).toInt().coerceAtLeast(1),
        true,
    )
    val mutable = if (small.isMutable) {
        small
    } else {
        small.copy(Bitmap.Config.ARGB_8888, true) ?: small
    }
    if (mutable.isMutable) boxBlur(mutable, PLACEHOLDER_BLUR_RADIUS)
    return mutable
}

/** The loading ground's intermediate: large enough to stay smooth stretched. */
private const val PLACEHOLDER_PX = 128

/** Blur radius on that intermediate, about a tenth of its width. */
private const val PLACEHOLDER_BLUR_RADIUS = 12
