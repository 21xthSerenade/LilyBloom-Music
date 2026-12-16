package com.lilytunes.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.lilytunes.app.R
import com.lilytunes.app.data.settings.AppSettings
import com.lilytunes.app.ui.components.ConfirmationAlert
import com.lilytunes.app.ui.components.InfoAlert
import dev.chrisbanes.haze.HazeState

/**
 * Settings' question before Karaoke (beta) goes on: Automix stops, the phone may run hot,
 * and a slower phone may not manage it. Raised from Settings, drawn at the app's root where
 * the frosted alerts are; an object rather than state in the root composable, which is as
 * large as the JVM lets a method be.
 */
object KaraokeAlert {
    var asking by mutableStateOf(false)
}

@Composable
fun KaraokeAlertHost(hazeState: HazeState) {
    val failure by AppSettings.karaokeFailureNotice.collectAsStateWithLifecycle()
    if (failure) {
        InfoAlert(
            hazeState = hazeState,
            title = stringResource(R.string.karaoke_failed_title),
            description = stringResource(R.string.karaoke_failed_body),
            onDismiss = { AppSettings.karaokeFailureNotice.value = false },
        )
        return
    }
    if (!KaraokeAlert.asking) return
    ConfirmationAlert(
        hazeState = hazeState,
        title = stringResource(R.string.karaoke_enable_title),
        description = stringResource(R.string.karaoke_enable_warning),
        confirmLabel = stringResource(R.string.karaoke_enable),
        onConfirm = {
            KaraokeAlert.asking = false
            AppSettings.setKaraokeFeature(true)
        },
        onDismiss = { KaraokeAlert.asking = false },
    )
}
