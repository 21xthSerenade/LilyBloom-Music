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
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.audioArtworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.ALERT_CORNER
import com.lilybloom.music.ui.components.ALERT_WIDTH
import com.lilybloom.music.ui.components.AlertAction
import com.lilybloom.music.ui.components.AlertRule
import com.lilybloom.music.ui.components.SCRIM_COLOR
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.replay.loadBitmap
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.liquidGlass
import com.lilybloom.music.ui.theme.effectiveDarkTheme
import com.lilybloom.music.ui.theme.lilyGradientBackground
import androidx.compose.foundation.isSystemInDarkTheme
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** The lyric video studio as its own full-screen page. */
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
    BackHandler(onBack = onClose)
    var attempt by remember(song.videoId) { mutableIntStateOf(0) }
    var load by remember(song.videoId) { mutableStateOf<LyricVideoLoad?>(null) }
    var cover by remember(song.videoId) { mutableStateOf<Bitmap?>(null) }
    var placeholderCover by remember(song.videoId) { mutableStateOf<Bitmap?>(null) }
    var studioReady by remember(song.videoId) { mutableStateOf(false) }
    var fetchingSource by remember(song.videoId) { mutableStateOf<String?>(null) }

    LaunchedEffect(song.videoId, attempt) {
        load = null
        studioReady = false
        fetchingSource = null
        cover = null
        placeholderCover = null
        coroutineScope {
            val coverJob = async {
                (song.audioArtworkAt(COVER_PX) ?: song.artworkAt(COVER_PX))?.let {
                    loadLyricVideoCover(context, it)
                }
            }
            val loadJob = async {
                loadLyricVideo(
                    context, song, durationMs, positionMs,
                    onSource = { fetchingSource = it },
                )
            }
            launch {
                placeholderCover = (song.audioArtworkAt(CARD_ART_PX) ?: song.artworkAt(CARD_ART_PX))?.let {
                    loadBitmap(context, it, CARD_ART_PX)
                }
            }
            launch { cover = coverJob.await() }
            val result = loadJob.await()
            // The loading popup is the cover fetch window: the studio
            // opens only once the sleeve is in, or it paints without one.
            cover = coverJob.await()
            fetchingSource = null
            load = result
        }
    }

    val reduceBlurAurora by AppSettings.reduceBlurAurora.collectAsStateWithLifecycle()
    val themeMode by AppSettings.themeMode.collectAsStateWithLifecycle()
    Box(
        modifier = modifier
            .fillMaxSize()
            .lilyGradientBackground(
                darkTheme = effectiveDarkTheme(themeMode, isSystemInDarkTheme()),
                animated = !reduceBlurAurora,
            ),
    ) {
        val loaded = load as? LyricVideoLoad.Loaded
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

/** The studio over the player, for the lyrics share flow: the same full-screen page. */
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

/** The wait, in the updater's own shape: a centred frosted card over a flat scrim. */
@Composable
private fun LyricVideoLoadingPopup(
    hazeState: HazeState,
    error: String? = null,
    onRetry: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    /** The lyrics source being asked, while the fetch is running. */
    source: String? = null,
) {
    val reduceBlurPopup by AppSettings.reduceBlurPopup.collectAsStateWithLifecycle()
    val glassOn = LocalLiquidGlassEnabled.current && isGlassSupported()
    val shape = RoundedCornerShape(ALERT_CORNER)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SCRIM_COLOR)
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
                    if (glassOn && !reduceBlurPopup) {
                        // Own empty source: the popup sits inside the recorded
                        // page, so sampling the page layer would cycle.
                        Modifier.liquidGlass(
                            shape,
                            surface = com.lilybloom.music.ui.components.GlassSurface.POPUP,
                            backdropOverride = com.styropyr0.prismal.sources.emptyGlassSource(),
                        )
                    } else {
                        Modifier.background(MaterialTheme.colorScheme.surface)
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

/** [cover] softened for the loading ground: halved down to a small intermediate. */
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
