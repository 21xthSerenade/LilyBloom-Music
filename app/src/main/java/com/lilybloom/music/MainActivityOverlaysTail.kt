package com.lilybloom.music

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lilybloom.music.auth.DiscordLoginScreen
import com.lilybloom.music.auth.GoogleAccountSession
import com.lilybloom.music.auth.SpotifyLoginScreen
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.auth.YtMusicLoginScreen
import com.lilybloom.music.data.AppUpdateChecker
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import kotlinx.coroutines.CoroutineScope
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.ui.AddonBlockedAlert
import com.lilybloom.music.ui.components.AccountProfileSelector
import com.lilybloom.music.ui.components.DacVolumeHud
import com.lilybloom.music.ui.navigation.AppRoute
import com.lilybloom.music.ui.screens.DriveBackupAlerts
import com.lilybloom.music.ui.screens.DriveBackupAlertsHost
import com.lilybloom.music.ui.screens.DiscordDialog
import com.lilybloom.music.ui.screens.DiscordDialogHost
import com.lilybloom.music.ui.screens.PartyServerEditor
import com.lilybloom.music.ui.screens.SignatureApiEditor
import com.lilybloom.music.ui.components.GlobalProxyEditorAlert
import com.lilybloom.music.ui.components.SourceProxyEditorAlert
import com.lilybloom.music.ui.screens.SourceEditorAlert
import com.lilybloom.music.ui.screens.SpotifyCanvasAuthScreen
import com.lilybloom.music.ui.components.ConfirmationAlert
import com.lilybloom.music.ui.components.InfoAlert
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.navigation.AppNavigator
import com.lilybloom.music.data.sources.SourceConfig
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.ui.components.ChoiceAlert
import com.lilybloom.music.ui.components.ListenBrainzTokenAlert
import com.lilybloom.music.ui.components.ResonanceLoginDialog
import com.lilybloom.music.sharedui.resources.Res as SharedRes
import com.lilybloom.music.ui.components.AppLanguageDialog
import com.lilybloom.music.ui.components.TranslationLanguageDialog
import com.lilybloom.music.ui.components.LyricsSourcesDialog
import com.lilybloom.music.ui.components.ServerEditorHost
import com.lilybloom.music.ui.components.WebDavConflictAlert
import com.lilybloom.music.ui.components.FieldConfig
import androidx.compose.ui.unit.IntOffset
import com.lilybloom.music.data.settings.LibraryViewType
import com.lilybloom.music.data.settings.LocalMusicSort
import com.lilybloom.music.data.settings.SongSort
import com.lilybloom.music.ui.onboarding.OnboardingScreen
import dev.chrisbanes.haze.HazeState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RootOverlaysTail(
    navigator: AppNavigator,
    hazeState: HazeState,
    showSpotifyLogin: Boolean,
    onShowSpotifyLoginChange: (Boolean) -> Unit,
    showSpotifyCanvasAuth: Boolean,
    onShowSpotifyCanvasAuthChange: (Boolean) -> Unit,
    discordDialog: DiscordDialog?,
    onDiscordDialogChange: (DiscordDialog?) -> Unit,
    editingPartyServer: Boolean,
    onEditingPartyServerChange: (Boolean) -> Unit,
    editingSignatureApi: Boolean,
    onEditingSignatureApiChange: (Boolean) -> Unit,
    editingSource: SourceConfig?,
    onEditingSourceChange: (SourceConfig?) -> Unit,
    scope: CoroutineScope,
    showProxyEditor: Boolean,
    onShowProxyEditorChange: (Boolean) -> Unit,
    editingSourceProxy: SourceConfig?,
    onEditingSourceProxyChange: (SourceConfig?) -> Unit,
    choosingSourceQuality: SourceConfig?,
    onChoosingSourceQualityChange: (SourceConfig?) -> Unit,
    confirmJioSaavn: Boolean,
    onConfirmJioSaavnChange: (Boolean) -> Unit,
    confirmBitPerfect: BitPerfectMode?,
    onConfirmBitPerfectChange: (BitPerfectMode?) -> Unit,
    driveAlerts: DriveBackupAlerts,
    confirmFixedVolume: Boolean,
    onConfirmFixedVolumeChange: (Boolean) -> Unit,
    blockedAddonSong: Song?,
    onBlockedAddonSongChange: (Song?) -> Unit,
    addonLeftOutOfDownload: Pair<String, SourceRegistry.DownloadExclusion>?,
    onAddonLeftOutOfDownloadChange: (Pair<String, SourceRegistry.DownloadExclusion>?) -> Unit,
    inOwnWindow: Boolean,
) {
if (showSpotifyLogin) {
    BackHandler { onShowSpotifyLoginChange(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onShowSpotifyLoginChange(false) }) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                Text(
                    stringResource(R.string.spotify_sign_in),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            SpotifyLoginScreen(
                modifier = Modifier.navigationBarsPadding(),
                onConnected = { token ->
                    AppSettings.setSpotifySpdcToken(token)
                    onShowSpotifyLoginChange(false)
                },
            )
        }
    }
}

if (showSpotifyCanvasAuth) {
    BackHandler { onShowSpotifyCanvasAuthChange(false) }
    SpotifyCanvasAuthScreen(
        onNavigateUp = { onShowSpotifyCanvasAuthChange(false) }
    )
}

discordDialog?.let { which ->
    DiscordDialogHost(
        which = which,
        hazeState = hazeState,
        onDismiss = { onDiscordDialogChange(null) },
    )
}

if (editingPartyServer) {
    PartyServerEditor(
        hazeState = hazeState,
        onDismiss = { onEditingPartyServerChange(false) },
    )
}

if (editingSignatureApi) {
    SignatureApiEditor(
        hazeState = hazeState,
        onDismiss = { onEditingSignatureApiChange(false) },
    )
}

editingSource?.let { config ->
    SourceEditorAlert(
        hazeState = hazeState,
        config = config,
        onDismiss = { onEditingSourceChange(null) },
        onSaved = { onEditingSourceChange(null) },
        onDelete = {
            SourceRegistry.remove(config.id)
            onEditingSourceChange(null)
        },
        scope = scope,
    )
}

if (showProxyEditor) {
    GlobalProxyEditorAlert(
        hazeState = hazeState,
        onDismiss = { onShowProxyEditorChange(false) },
    )
}

editingSourceProxy?.let { config ->
    SourceProxyEditorAlert(
        hazeState = hazeState,
        config = config,
        onDismiss = { onEditingSourceProxyChange(null) },
        onSaved = { onEditingSourceProxyChange(null) },
    )
}

choosingSourceQuality?.let { config ->
    ChoiceAlert(
        hazeState = hazeState,
        title = stringResource(R.string.audio_quality),
        message = null,
        options = config.qualityOptions,
        selected = config.activeQuality,
        label = { it?.label.orEmpty() },
        onSelect = { option ->
            SourceRegistry.config(config.id)?.let {
                SourceRegistry.update(it.copy(pickedQuality = option?.value))
            }
            onChoosingSourceQualityChange(null)
        },
        onDismiss = { onChoosingSourceQualityChange(null) },
    )
}

if (confirmJioSaavn) {
    ConfirmationAlert(
        hazeState = hazeState,
        title = stringResource(R.string.enable_jiosaavn),
        description = stringResource(R.string.jiosaavn_mismatch_warning),
        confirmLabel = stringResource(R.string.enable_anyway),
        onConfirm = {
            SourceRegistry.configs.value
                .firstOrNull { it.kind == SourceKind.JIOSAAVN }
                ?.let { SourceRegistry.setEnabled(it.id, true) }
            onConfirmJioSaavnChange(false)
        },
        onDismiss = { onConfirmJioSaavnChange(false) },
    )
}

confirmBitPerfect?.let { mode ->
    ConfirmationAlert(
        hazeState = hazeState,
        title = stringResource(R.string.bit_perfect_confirm_title),
        description = stringResource(R.string.bit_perfect_confirm_message),
        confirmLabel = stringResource(R.string.enable),
        onConfirm = {
            AppSettings.setBitPerfectMode(mode)
            onConfirmBitPerfectChange(null)
        },
        onDismiss = { onConfirmBitPerfectChange(null) },
    )
}

DriveBackupAlertsHost(
    alerts = driveAlerts,
    hazeState = hazeState,
    onRestoreStarted = { if (navigator.visibleRoute() == AppRoute.DriveDevices) navigator.pop() },
)

if (confirmFixedVolume) {
    ConfirmationAlert(
        hazeState = hazeState,
        title = stringResource(R.string.usb_allow_fixed_volume_confirm_title),
        description = stringResource(R.string.usb_allow_fixed_volume_confirm_message),
        confirmLabel = stringResource(R.string.enable),
        onConfirm = {
            AppSettings.setUsbAllowFixedVolume(true)
            onConfirmFixedVolumeChange(false)
        },
        onDismiss = { onConfirmFixedVolumeChange(false) },
    )
}

DacVolumeHud(hazeState)

blockedAddonSong?.let { song ->
    AddonBlockedAlert(
        hazeState = hazeState,
        song = song,
        onDismiss = { onBlockedAddonSongChange(null) },
    )
}

addonLeftOutOfDownload?.let { (addon, why) ->
    InfoAlert(
        hazeState = hazeState,
        title = stringResource(R.string.download_addon_left_out_title, addon),
        description = when (why) {
            SourceRegistry.DownloadExclusion.DOWNLOADS_NOT_ALLOWED ->
                stringResource(R.string.download_addon_not_allowed, addon)
            SourceRegistry.DownloadExclusion.NEEDS_LOSSLESS_OUTPUT ->
                stringResource(R.string.download_addon_needs_lossless_output, addon)
        },
        onDismiss = { onAddonLeftOutOfDownloadChange(null) },
        inOwnWindow = inOwnWindow,
    )
}
}
