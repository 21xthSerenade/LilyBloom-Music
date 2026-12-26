package com.lilybloom.music.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.data.discord.DiscordRPC
import com.lilybloom.music.data.discord.SuperProperties
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.ChoiceAlert
import com.lilybloom.music.ui.components.DiscordTokenAlert
import com.lilybloom.music.ui.components.TextValueAlert
import com.my.kizzy.rpc.KizzyRPC
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/** The Discord screen's dialogs, rendered by the activity so their scrim covers the tab. */
@Composable
fun DiscordDialogHost(
    which: DiscordDialog,
    hazeState: HazeState,
    onDismiss: () -> Unit,
) {
    val rejectedToken = stringResource(R.string.discord_token_rejected)
    when (which) {
        DiscordDialog.TOKEN -> {
            val scope = rememberCoroutineScope()
            var input by remember { mutableStateOf("") }
            var error by remember { mutableStateOf<String?>(null) }
            var checking by remember { mutableStateOf(false) }
            DiscordTokenAlert(
                hazeState = hazeState,
                tokenInput = input,
                onTokenInputChange = { input = it },
                error = error,
                loading = checking,
                onSave = {
                    checking = true
                    error = null
                    scope.launch {
                        val trimmed = input.trim()
                        val info = withContext(Dispatchers.IO) {
                            KizzyRPC.getUserInfo(
                                trimmed,
                                SuperProperties.userAgent,
                                SuperProperties.superPropertiesBase64,
                            )
                        }
                        info.onSuccess {
                            AppSettings.setDiscordAccount(it.username, it.name, it.avatar)
                            AppSettings.setDiscordToken(trimmed)
                            onDismiss()
                        }.onFailure {
                            error = rejectedToken
                            checking = false
                        }
                    }
                },
                onDismiss = onDismiss,
            )
        }

        DiscordDialog.STATUS -> {
            val current by AppSettings.discordStatus.collectAsStateWithLifecycle()
            val copy = localizedStatusCopy()
            ChoiceAlert(
                hazeState = hazeState,
                title = stringResource(R.string.status),
                message = stringResource(R.string.status_dialog_message),
                options = DiscordPresenceStatus.entries,
                selected = statusOf(current),
                label = { copy.getValue(it).first },
                detail = { copy.getValue(it).second },
                onSelect = {
                    AppSettings.setDiscordStatus(it.value)
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }

        DiscordDialog.ACTIVITY_TYPE -> {
            val current by AppSettings.discordActivityType.collectAsStateWithLifecycle()
            val name = AppSettings.discordActivityName.value.ifEmpty { appName() }
            val copy = localizedActivityCopy()
            ChoiceAlert(
                hazeState = hazeState,
                title = stringResource(R.string.activity),
                message = stringResource(R.string.activity_dialog_message),
                options = DiscordActivityKind.entries,
                selected = kindOf(current),
                label = { copy.getValue(it).first },
                detail = { "\"${copy.getValue(it).second} $name\"" },
                onSelect = {
                    AppSettings.setDiscordActivityType(it.value)
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }

        DiscordDialog.ACTIVITY_NAME -> {
            val current by AppSettings.discordActivityName.collectAsStateWithLifecycle()
            var input by remember { mutableStateOf(current) }
            TextValueAlert(
                hazeState = hazeState,
                title = stringResource(R.string.name),
                message = stringResource(R.string.activity_name_message, appName()),
                placeholder = appName(),
                value = input,
                onValueChange = { input = it },
                onSave = {
                    AppSettings.setDiscordActivityName(input.trim())
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }

        DiscordDialog.BUTTON_1, DiscordDialog.BUTTON_2 -> {
            val first = which == DiscordDialog.BUTTON_1
            val flow = if (first) AppSettings.discordButton1Text else AppSettings.discordButton2Text
            val current by flow.collectAsStateWithLifecycle()
            var input by remember { mutableStateOf(current) }
            TextValueAlert(
                hazeState = hazeState,
                title = if (first) stringResource(R.string.first_button)
                else stringResource(R.string.second_button),
                message = stringResource(R.string.discord_button_variables),
                placeholder = if (first) DiscordRPC.DEFAULT_BUTTON_1 else DiscordRPC.DEFAULT_BUTTON_2,
                value = input,
                onValueChange = { input = it },
                onSave = {
                    if (first) {
                        AppSettings.setDiscordButton1Text(input.trim())
                    } else {
                        AppSettings.setDiscordButton2Text(input.trim())
                    }
                    onDismiss()
                },
                onDismiss = onDismiss,
            )
        }
    }
}

/** The app's own label, minus the dev flavor's suffix. */
@Composable
internal fun appName(): String =
    LocalContext.current.getString(R.string.app_name).removeSuffix(" Dev")
