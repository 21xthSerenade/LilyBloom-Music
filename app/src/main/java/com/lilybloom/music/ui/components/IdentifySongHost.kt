package com.lilybloom.music.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.lilybloom.music.R
import dev.chrisbanes.haze.HazeState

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
