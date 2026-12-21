package com.lilybloom.music.ui.components

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.lilybloom.music.R
import com.lilybloom.music.data.AndroidSpeechSongRecognizer
import com.lilybloom.music.data.SongRecognitionOutcome
import com.lilybloom.music.data.SongRecognizer
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.delay
import kotlin.math.sin

/** How long one listening session runs before it settles on its own. */
private const val LISTEN_SECONDS = 15

private enum class IdentifyState {
    NEEDS_PERMISSION,
    LISTENING,
    SEARCHING,
    NO_MATCH,
    MIC_DENIED,
    UNAVAILABLE,
    FAILED,
}

/**
 * Identify song, inside LilyBloom: the Identify song chip in Search opens
 * this popup — the updater alert's own card, per the popup rule — and
 * the app listens here rather than handing the melody to another app.
 * Words it hears (sung lyrics, a spoken title) become a search query
 * through [onQuery], so results appear in Search and a tap plays. A
 * session it cannot name says so honestly and offers Google's hum
 * search only as the last action. The microphone is optional:
 * refusing it closes nothing else, and the rest of the app is exactly
 * as usable as before.
 */
@Composable
fun IdentifySongPopup(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    onQuery: (String) -> Unit,
    onGoogleFallback: () -> Unit,
) {
    val context = LocalContext.current
    val recognizer: SongRecognizer = remember(context) { AndroidSpeechSongRecognizer(context) }
    var state by remember { mutableStateOf(IdentifyState.NEEDS_PERMISSION) }
    var level by remember { mutableFloatStateOf(0f) }
    var partial by remember { mutableStateOf("") }
    var elapsed by remember { mutableIntStateOf(0) }

    fun startListening() {
        partial = ""
        level = 0f
        elapsed = 0
        state = IdentifyState.LISTENING
        recognizer.start(
            onLevel = { level = it },
            onPartial = { partial = it },
            onSearching = { state = IdentifyState.SEARCHING },
            onOutcome = { outcome ->
                when (outcome) {
                    is SongRecognitionOutcome.Query -> onQuery(outcome.text)
                    SongRecognitionOutcome.NoMatch -> state = IdentifyState.NO_MATCH
                    SongRecognitionOutcome.Unavailable -> state = IdentifyState.UNAVAILABLE
                    SongRecognitionOutcome.Failed -> state = IdentifyState.FAILED
                }
            },
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) startListening() else state = IdentifyState.MIC_DENIED
    }

    // Open straight into listening when the microphone is already
    // granted; otherwise explain first and let the tap ask.
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) startListening()
    }

    // The timer, and the session settling itself at the limit.
    LaunchedEffect(state) {
        if (state != IdentifyState.LISTENING) return@LaunchedEffect
        while (elapsed < LISTEN_SECONDS) {
            delay(1000)
            elapsed++
        }
        recognizer.stop()
    }

    DisposableEffect(recognizer) {
        onDispose { recognizer.destroy() }
    }

    fun dismiss() {
        recognizer.cancel()
        onDismiss()
    }

    AlertScaffold(hazeState = hazeState, onDismiss = ::dismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 19.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(28.dp),
                )
            }
            Text(
                text = stringResource(
                    when (state) {
                        IdentifyState.LISTENING -> R.string.identify_song_listening
                        // The heard words are being matched against the
                        // catalogue; the wait is named, not silent.
                        IdentifyState.SEARCHING -> R.string.identify_song_searching
                        else -> R.string.identify_song
                    },
                ),
                modifier = Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.W600,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(
                    when (state) {
                        IdentifyState.NEEDS_PERMISSION,
                        IdentifyState.LISTENING,
                        IdentifyState.SEARCHING,
                        -> R.string.identify_song_hint
                        IdentifyState.NO_MATCH -> R.string.identify_song_no_match
                        IdentifyState.MIC_DENIED -> R.string.identify_song_mic_denied
                        IdentifyState.UNAVAILABLE -> R.string.identify_song_unavailable
                        IdentifyState.FAILED -> R.string.identify_song_failed
                    },
                ),
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            if (state == IdentifyState.LISTENING ||
                state == IdentifyState.SEARCHING
            ) {
                ListeningBars(level = level)
                if (state == IdentifyState.LISTENING) Text(
                    text = "0:%02d".format(elapsed),
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
                if (partial.isNotBlank()) {
                    Text(
                        text = partial,
                        modifier = Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        AlertRule()
        when (state) {
            IdentifyState.NEEDS_PERMISSION -> {
                AlertAction(
                    label = stringResource(R.string.identify_song_allow_microphone),
                    emphasised = true,
                    onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                )
                AlertRule()
                AlertAction(
                    label = stringResource(R.string.cancel),
                    emphasised = false,
                    onClick = ::dismiss,
                )
            }
            IdentifyState.LISTENING -> {
                AlertAction(
                    label = stringResource(R.string.identify_song_stop),
                    emphasised = true,
                    onClick = { recognizer.stop() },
                )
                AlertRule()
                AlertAction(
                    label = stringResource(R.string.cancel),
                    emphasised = false,
                    onClick = ::dismiss,
                )
            }
            IdentifyState.SEARCHING -> {
                AlertAction(
                    label = stringResource(R.string.cancel),
                    emphasised = false,
                    onClick = ::dismiss,
                )
            }
            IdentifyState.NO_MATCH, IdentifyState.FAILED -> {
                AlertAction(
                    label = stringResource(R.string.try_again),
                    emphasised = true,
                    onClick = ::startListening,
                )
                AlertRule()
                AlertAction(
                    label = stringResource(R.string.cancel),
                    emphasised = false,
                    onClick = ::dismiss,
                )
                AlertRule()
                // Google's hum search is the last door, only after the
                // in-app session has honestly come back empty.
                AlertAction(
                    label = stringResource(R.string.identify_song_google_fallback),
                    emphasised = false,
                    onClick = {
                        recognizer.cancel()
                        onGoogleFallback()
                    },
                )
            }
            IdentifyState.MIC_DENIED -> {
                AlertAction(
                    label = stringResource(R.string.identify_song_allow_microphone),
                    emphasised = true,
                    onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                )
                AlertRule()
                AlertAction(
                    label = stringResource(R.string.cancel),
                    emphasised = false,
                    onClick = ::dismiss,
                )
                AlertRule()
                AlertAction(
                    label = stringResource(R.string.identify_song_google_fallback),
                    emphasised = false,
                    onClick = {
                        recognizer.cancel()
                        onGoogleFallback()
                    },
                )
            }
            IdentifyState.UNAVAILABLE -> {
                AlertAction(
                    label = stringResource(R.string.done),
                    emphasised = true,
                    onClick = ::dismiss,
                )
                AlertRule()
                AlertAction(
                    label = stringResource(R.string.identify_song_google_fallback),
                    emphasised = false,
                    onClick = {
                        recognizer.cancel()
                        onGoogleFallback()
                    },
                )
            }
        }
    }
}

/** The listening animation: bars breathing with the microphone level. */
@Composable
private fun ListeningBars(level: Float) {
    val transition = rememberInfiniteTransition(label = "identify-bars")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "identify-bars-phase",
    )
    Row(
        modifier = Modifier
            .padding(top = 16.dp)
            .height(36.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(9) { index ->
            val wave = 0.5f + 0.5f * sin(phase + index * 0.7f)
            val height = 6.dp + (26.dp * (0.25f + 0.75f * level) * wave)
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(height)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.secondary),
            )
        }
    }
}


/**
 * Hosts the listening popup for the root shell, keeping its wiring out
 * of the already-large root composable.
 */
@Composable
fun IdentifySongHost(
    show: MutableState<Boolean>,
    hazeState: HazeState,
    onQuery: (String) -> Unit,
) {
    if (!show.value) return
    val context = LocalContext.current
    IdentifySongPopup(
        hazeState = hazeState,
        onDismiss = { show.value = false },
        onQuery = { term ->
            show.value = false
            onQuery(term)
        },
        onGoogleFallback = {
            show.value = false
            openSongIdentificationFallback(context)
        },
    )
}

/**
 * The last door for Identify song, reached only after the in-app
 * session has honestly come back empty or the microphone was refused:
 * Google's hum search, which can name a wordless melody LilyBloom
 * cannot yet. Neither YouTube Music nor Google publishes a
 * hum-to-search intent, so this walks the closest real doors in order:
 * YouTube Music's search page, Google's voice search, any other voice
 * search, and finally the search page in a browser.
 */
private fun openSongIdentificationFallback(context: Context) {
    val searchPage = Uri.parse("https://music.youtube.com/search")
    val doors = listOf(
        Intent(Intent.ACTION_VIEW, searchPage)
            .setPackage("com.google.android.apps.youtube.music"),
        Intent(RecognizerIntent.ACTION_WEB_SEARCH)
            .setPackage("com.google.android.googlequicksearchbox"),
        Intent(RecognizerIntent.ACTION_WEB_SEARCH),
        Intent(Intent.ACTION_VIEW, searchPage),
    )
    for (door in doors) {
        try {
            context.startActivity(door)
            return
        } catch (_: ActivityNotFoundException) {
            // That app is not on this device; try the next door.
        } catch (_: SecurityException) {
            // The app is there but will not take the intent from us.
        }
    }
    Toast.makeText(context, R.string.couldnt_open_link, Toast.LENGTH_SHORT).show()
}
