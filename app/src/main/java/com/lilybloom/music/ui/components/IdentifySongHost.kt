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

/** Hosts the listening popup for the root shell. */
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

/** The last door for Identify song, reached only after the in-app session has honestly. */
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
        } catch (_: SecurityException) {
        }
    }
    Toast.makeText(context, R.string.couldnt_open_link, Toast.LENGTH_SHORT).show()
}
