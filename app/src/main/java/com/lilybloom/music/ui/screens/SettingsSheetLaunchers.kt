package com.lilybloom.music.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.lilybloom.music.AppIcon
import com.lilybloom.music.AppIdentity
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.stats.Backup
import com.lilybloom.music.wear.WatchInstaller
import kotlinx.coroutines.launch
import androidx.activity.compose.ManagedActivityResultLauncher

internal class SettingsSheetLaunchers(
    val exportStatus: MutableState<String?>,
    val importStatus: MutableState<String?>,
    val confirmImport: MutableState<Boolean>,
    val confirmClearSongCache: MutableState<Boolean>,
    val confirmDeleteAutomixModel: MutableState<Boolean>,
    val showPerformanceWarning: MutableState<Boolean>,
    val showPerformanceConfirmation: MutableState<Boolean>,
    val batterySettingsLauncher: ManagedActivityResultLauncher<Intent, ActivityResult>,
    val localMusicFolderPicker: ManagedActivityResultLauncher<Uri?, Uri?>,
    val exportPicker: ManagedActivityResultLauncher<String, Uri?>,
    val importPicker: ManagedActivityResultLauncher<Array<String>, Uri?>,
    val showListenBrainzTokenDialog: MutableState<Boolean>,
    val showAppNameDialog: MutableState<Boolean>,
    val customAppName: MutableState<String?>,
    val selectedAppIcon: MutableState<AppIcon>,
    val usesCustomAppImage: MutableState<Boolean>,
    val customAppImageVersion: MutableState<Int>,
    val appShortcutPinned: MutableState<Boolean>,
    val appImagePicker: ManagedActivityResultLauncher<Array<String>, Uri?>,
    val version: String,
    val appearanceSubPage: MutableState<AppearanceSubPage?>,
    val subPageFromMain: MutableState<Boolean>,
    val watchAvailable: Boolean,
    val activeScrollState: ScrollState,
)

@Composable
internal fun rememberSettingsSheetLaunchers(
    context: Context,
    section: SettingsCategory?,
    searchQuery: String,
): SettingsSheetLaunchers {
    // What the last export or import did, shown on the row that did it rather
    // than as a toast: a backup is the one action here whose outcome nobody can
    // check by looking at the app afterwards. Held per direction, or an import's
    // result reports itself under the word "Export".
    val exportStatusState = remember { mutableStateOf<String?>(null) }
    var exportStatus by exportStatusState
    val importStatusState = remember { mutableStateOf<String?>(null) }
    var importStatus by importStatusState
    val confirmImportState = remember { mutableStateOf(false) }
    var confirmImport by confirmImportState
    val confirmClearSongCacheState = remember { mutableStateOf(false) }
    var confirmClearSongCache by confirmClearSongCacheState
    val confirmDeleteAutomixModelState = remember { mutableStateOf(false) }
    var confirmDeleteAutomixModel by confirmDeleteAutomixModelState
    val showPerformanceWarningState = remember { mutableStateOf(false) }
    var showPerformanceWarning by showPerformanceWarningState
    val showPerformanceConfirmationState = remember { mutableStateOf(false) }
    var showPerformanceConfirmation by showPerformanceConfirmationState
    val backupScope = rememberCoroutineScope()

    val batterySettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        showPerformanceConfirmation = true
    }
    val localMusicFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { folder ->
        if (folder == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                folder,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        AppSettings.setLocalMusicFolderUri(folder.toString())
    }

    /** Both halves go through the system document picker rather than a path of this app's own. */
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { target ->
        if (target == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            exportStatus = Backup.exportTo(context, target).fold(
                onSuccess = { months ->
                    context.getString(R.string.export_succeeded, context.countOfMonths(months))
                },
                onFailure = {
                    context.getString(R.string.export_failed, it.message ?: context.getString(R.string.unknown_error))
                },
            )
        }
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { source ->
        if (source == null) return@rememberLauncherForActivityResult
        backupScope.launch {
            importStatus = Backup.importFrom(context, source).fold(
                onSuccess = {
                    context.getString(R.string.import_succeeded, context.countOfMonths(it.months), it.from)
                },
                onFailure = {
                    context.getString(R.string.import_failed, it.message ?: context.getString(R.string.unknown_error))
                },
            )
        }
    }
    val showListenBrainzTokenDialogState = remember { mutableStateOf(false) }
    var showListenBrainzTokenDialog by showListenBrainzTokenDialogState

    val showAppNameDialogState = remember { mutableStateOf(false) }
    var showAppNameDialog by showAppNameDialogState
    val customAppNameState = remember { mutableStateOf(AppIdentity.customName(context)) }
    var customAppName by customAppNameState
    val selectedAppIconState = remember { mutableStateOf(AppIcon.current(context)) }
    var selectedAppIcon by selectedAppIconState
    val usesCustomAppImageState = remember { mutableStateOf(AppIdentity.usesCustomImage(context)) }
    var usesCustomAppImage by usesCustomAppImageState
    val customAppImageVersionState = remember { mutableStateOf(0) }
    var customAppImageVersion by customAppImageVersionState
    val appShortcutPinnedState = remember { mutableStateOf(AppIdentity.isPinned(context)) }
    var appShortcutPinned by appShortcutPinnedState
    val identityScope = rememberCoroutineScope()
    val appImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        identityScope.launch {
            if (AppIdentity.saveCustomImage(context, uri)) {
                AppIdentity.setUsesCustomImage(context, true)
                usesCustomAppImage = true
                customAppImageVersion++
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.app_identity_image_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0"
    }

    val appearanceSubPageState = rememberSaveable(section) {
        mutableStateOf<AppearanceSubPage?>(null)
    }
    var appearanceSubPage by appearanceSubPageState
    val subPageFromMainState = rememberSaveable(section) { mutableStateOf(false) }
    var subPageFromMain by subPageFromMainState
    val watchAvailable = remember { WatchInstaller.available(context) }

    val scrollState = rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }
    var isFirstSearchComposition by remember { mutableStateOf(true) }
    LaunchedEffect(searchQuery) {
        if (isFirstSearchComposition) {
            isFirstSearchComposition = false
        } else {
            isFirstSearchComposition = false
            scrollState.scrollTo(0)
        }
    }

    val subPageScrollState = remember(appearanceSubPage) { ScrollState(0) }
    val activeScrollState =
        if (appearanceSubPage != null) subPageScrollState else scrollState

    return SettingsSheetLaunchers(
        exportStatus = exportStatusState,
        importStatus = importStatusState,
        confirmImport = confirmImportState,
        confirmClearSongCache = confirmClearSongCacheState,
        confirmDeleteAutomixModel = confirmDeleteAutomixModelState,
        showPerformanceWarning = showPerformanceWarningState,
        showPerformanceConfirmation = showPerformanceConfirmationState,
        batterySettingsLauncher = batterySettingsLauncher,
        localMusicFolderPicker = localMusicFolderPicker,
        exportPicker = exportPicker,
        importPicker = importPicker,
        showListenBrainzTokenDialog = showListenBrainzTokenDialogState,
        showAppNameDialog = showAppNameDialogState,
        customAppName = customAppNameState,
        selectedAppIcon = selectedAppIconState,
        usesCustomAppImage = usesCustomAppImageState,
        customAppImageVersion = customAppImageVersionState,
        appShortcutPinned = appShortcutPinnedState,
        appImagePicker = appImagePicker,
        version = version,
        appearanceSubPage = appearanceSubPageState,
        subPageFromMain = subPageFromMainState,
        watchAvailable = watchAvailable,
        activeScrollState = activeScrollState,
    )
}
