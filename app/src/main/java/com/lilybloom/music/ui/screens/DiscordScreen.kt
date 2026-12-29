package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.LilyMotion
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import com.lilybloom.music.ui.icons.SfIcons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material.icons.rounded.Tune
import com.lilybloom.music.ui.components.IosSwitch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.auth.clearDiscordWebSession
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.discord.DiscordRPC
import com.lilybloom.music.data.discord.SuperProperties
import com.lilybloom.music.data.discord.discordAudioQualityLine
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.my.kizzy.rpc.KizzyRPC
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Which dot Discord draws on the avatar, and what it tells other people. */
enum class DiscordPresenceStatus(val value: String, val label: String, val detail: String) {
    ONLINE("online", "Online", "Green dot"),
    IDLE("idle", "Idle", "Amber crescent — as if away"),
    DND("dnd", "Do not disturb", "Red dash — suppresses their notifications too"),
}

/** The verb on the profile. */
enum class DiscordActivityKind(val value: String, val verb: String, val label: String) {
    LISTENING("listening", "Listening to", "Listening"),
    PLAYING("playing", "Playing", "Playing"),
    WATCHING("watching", "Watching", "Watching"),
    COMPETING("competing", "Competing in", "Competing"),
}

/** The dialogs the Discord screen opens. */
enum class DiscordDialog { TOKEN, STATUS, ACTIVITY_TYPE, ACTIVITY_NAME, BUTTON_1, BUTTON_2 }

internal fun statusOf(value: String) =
    DiscordPresenceStatus.entries.firstOrNull { it.value == value } ?: DiscordPresenceStatus.ONLINE

internal fun kindOf(value: String) =
    DiscordActivityKind.entries.firstOrNull { it.value == value } ?: DiscordActivityKind.LISTENING

@Composable
internal fun localizedStatusCopy(): Map<DiscordPresenceStatus, Pair<String, String>> = mapOf(
    DiscordPresenceStatus.ONLINE to (
        stringResource(R.string.status_online) to stringResource(R.string.status_online_detail)
        ),
    DiscordPresenceStatus.IDLE to (
        stringResource(R.string.status_idle) to stringResource(R.string.status_idle_detail)
        ),
    DiscordPresenceStatus.DND to (
        stringResource(R.string.status_dnd) to stringResource(R.string.status_dnd_detail)
        ),
)

@Composable
internal fun localizedActivityCopy(): Map<DiscordActivityKind, Pair<String, String>> = mapOf(
    DiscordActivityKind.LISTENING to (
        stringResource(R.string.activity_listening) to stringResource(R.string.verb_listening)
        ),
    DiscordActivityKind.PLAYING to (
        stringResource(R.string.activity_playing) to stringResource(R.string.verb_playing)
        ),
    DiscordActivityKind.WATCHING to (
        stringResource(R.string.activity_watching) to stringResource(R.string.verb_watching)
        ),
    DiscordActivityKind.COMPETING to (
        stringResource(R.string.activity_competing) to stringResource(R.string.verb_competing)
        ),
)

@Composable
private fun DiscordPresenceStatus.localizedLabel(): String =
    localizedStatusCopy().getValue(this).first

@Composable
private fun DiscordActivityKind.localizedLabel(): String =
    localizedActivityCopy().getValue(this).first

@Composable
private fun DiscordActivityKind.localizedVerb(): String =
    localizedActivityCopy().getValue(this).second

/** Discord Rich Presence: the account it posts as, what the card says. */
@Composable
fun DiscordScreen(
    song: Song?,
    positionMs: Long,
    durationMs: Long,
    onOpenLogin: () -> Unit,
    onOpenDialog: (DiscordDialog) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val token by AppSettings.discordToken.collectAsStateWithLifecycle()
    val username by AppSettings.discordUsername.collectAsStateWithLifecycle()
    val name by AppSettings.discordName.collectAsStateWithLifecycle()
    val avatar by AppSettings.discordAvatar.collectAsStateWithLifecycle()
    val rpcEnabled by AppSettings.discordRpcEnabled.collectAsStateWithLifecycle()
    val useDetails by AppSettings.discordUseDetails.collectAsStateWithLifecycle()
    val showAudioQuality by AppSettings.discordShowAudioQuality.collectAsStateWithLifecycle()
    val advancedMode by AppSettings.discordAdvancedMode.collectAsStateWithLifecycle()
    val status by AppSettings.discordStatus.collectAsStateWithLifecycle()
    val activityType by AppSettings.discordActivityType.collectAsStateWithLifecycle()
    val activityName by AppSettings.discordActivityName.collectAsStateWithLifecycle()
    val button1Text by AppSettings.discordButton1Text.collectAsStateWithLifecycle()
    val button1Visible by AppSettings.discordButton1Visible.collectAsStateWithLifecycle()
    val button2Text by AppSettings.discordButton2Text.collectAsStateWithLifecycle()
    val button2Visible by AppSettings.discordButton2Visible.collectAsStateWithLifecycle()
    val infoDismissed by AppSettings.discordInfoDismissed.collectAsStateWithLifecycle()
    val nerdStats by NerdStats.current.collectAsStateWithLifecycle()

    val connected = token.isNotEmpty()
    val discordIcon = ImageVector.vectorResource(R.drawable.ic_discord)

    LaunchedEffect(token) {
        if (token.isEmpty()) {
            AppSettings.setDiscordAccount("", "", null)
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            KizzyRPC.getUserInfo(
                token,
                SuperProperties.userAgent,
                SuperProperties.superPropertiesBase64,
            ).onSuccess {
                AppSettings.setDiscordAccount(it.username, it.name, it.avatar)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle(stringResource(R.string.discord))

        DiscordAccountCard(
            connected = connected,
            name = name,
            username = username,
            avatar = avatar,
            status = statusOf(status),
            icon = discordIcon,
            onConnect = onOpenLogin,
        )

        if (!connected) {
            SettingsGroup(
                footer = stringResource(R.string.discord_sign_in_footer),
            ) {
                SettingsRow(
                    icon = SfIcons.Key,
                    title = stringResource(R.string.enter_token_instead),
                    subtitle = stringResource(R.string.enter_token_instead_subtitle),
                    onClick = { onOpenDialog(DiscordDialog.TOKEN) },
                )
            }
        }

        AnimatedVisibility(
            visible = !infoDismissed,
            enter = expandVertically(LilyMotion.smooth()) + fadeIn(),
            exit = shrinkVertically(LilyMotion.smooth()) + fadeOut(),
        ) {
            NoticeCard(
                text = stringResource(R.string.discord_token_warning),
                onDismiss = { AppSettings.setDiscordInfoDismissed(true) },
            )
        }

        SettingsGroup(
            header = stringResource(R.string.rich_presence),
            footer = stringResource(R.string.discord_presence_footer),
        ) {
            SettingsRow(
                icon = discordIcon,
                title = stringResource(R.string.show_what_playing),
                subtitle = if (connected) null else stringResource(R.string.connect_account_first),
                enabled = connected,
                trailing = {
                    IosSwitch(
                        checked = rpcEnabled && connected,
                        onCheckedChange = AppSettings::setDiscordRpcEnabled,
                        enabled = connected,
                    )
                },
                onClick = { AppSettings.setDiscordRpcEnabled(!rpcEnabled) },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Label,
                title = stringResource(R.string.lead_with_song),
                subtitle = stringResource(R.string.lead_with_song_subtitle),
                enabled = connected && rpcEnabled,
                trailing = {
                    IosSwitch(
                        checked = useDetails,
                        onCheckedChange = AppSettings::setDiscordUseDetails,
                        enabled = connected && rpcEnabled,
                    )
                },
                onClick = { AppSettings.setDiscordUseDetails(!useDetails) },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.GraphicEq,
                title = stringResource(R.string.discord_show_audio_quality),
                subtitle = stringResource(R.string.discord_show_audio_quality_subtitle),
                enabled = connected && rpcEnabled,
                trailing = {
                    IosSwitch(
                        checked = showAudioQuality,
                        onCheckedChange = AppSettings::setDiscordShowAudioQuality,
                        enabled = connected && rpcEnabled,
                    )
                },
                onClick = { AppSettings.setDiscordShowAudioQuality(!showAudioQuality) },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Tune,
                title = stringResource(R.string.customize_card),
                subtitle = stringResource(R.string.customize_card_subtitle),
                enabled = connected && rpcEnabled,
                trailing = {
                    IosSwitch(
                        checked = advancedMode,
                        onCheckedChange = AppSettings::setDiscordAdvancedMode,
                        enabled = connected && rpcEnabled,
                    )
                },
                onClick = { AppSettings.setDiscordAdvancedMode(!advancedMode) },
            )
        }

        AnimatedVisibility(
            visible = connected && rpcEnabled && advancedMode,
            enter = expandVertically(LilyMotion.smooth()) + fadeIn(),
            exit = shrinkVertically(LilyMotion.smooth()) + fadeOut(),
        ) {
            Column(Modifier.fillMaxWidth()) {
                SettingsGroup(header = stringResource(R.string.presence)) {
                    SettingsRow(
                        icon = SfIcons.RadioButtonChecked,
                        title = stringResource(R.string.status),
                        value = statusOf(status).localizedLabel(),
                        onClick = { onOpenDialog(DiscordDialog.STATUS) },
                    )
                    RowDivider()
                    SettingsRow(
                        icon = SfIcons.Tune,
                        title = stringResource(R.string.activity),
                        value = kindOf(activityType).localizedLabel(),
                        onClick = { onOpenDialog(DiscordDialog.ACTIVITY_TYPE) },
                    )
                    RowDivider()
                    SettingsRow(
                        icon = SfIcons.Label,
                        title = stringResource(R.string.name),
                        subtitle = activityName.ifEmpty { appName() },
                        onClick = { onOpenDialog(DiscordDialog.ACTIVITY_NAME) },
                    )
                }

                SettingsGroup(
                    header = stringResource(R.string.buttons),
                    footer = stringResource(R.string.discord_buttons_footer),
                ) {
                    SettingsRow(
                        icon = SfIcons.SmartButton,
                        title = stringResource(R.string.first_button),
                        subtitle = button1Text.ifEmpty { DiscordRPC.DEFAULT_BUTTON_1 },
                        trailing = {
                            IosSwitch(
                                checked = button1Visible,
                                onCheckedChange = AppSettings::setDiscordButton1Visible,
                            )
                        },
                        onClick = { onOpenDialog(DiscordDialog.BUTTON_1) },
                    )
                    RowDivider()
                    SettingsRow(
                        icon = SfIcons.SmartButton,
                        title = stringResource(R.string.second_button),
                        subtitle = button2Text.ifEmpty { DiscordRPC.DEFAULT_BUTTON_2 },
                        trailing = {
                            IosSwitch(
                                checked = button2Visible,
                                onCheckedChange = AppSettings::setDiscordButton2Visible,
                            )
                        },
                        onClick = { onOpenDialog(DiscordDialog.BUTTON_2) },
                    )
                }
            }
        }

        SettingsGroup(
            header = stringResource(R.string.preview),
            footer = if (song == null) stringResource(R.string.play_to_preview) else null,
        ) {
            RichPresencePreview(
                song = song,
                positionMs = positionMs,
                durationMs = durationMs,
                heading = activityName.ifEmpty { appName() },
                verb = kindOf(activityType).localizedVerb(),
                useDetails = useDetails,
                audioQuality = discordAudioQualityLine(nerdStats).takeIf { showAudioQuality },
                button1Text = button1Text,
                button1Visible = button1Visible,
                button2Text = button2Text,
                button2Visible = button2Visible,
            )
        }

        if (connected) {
            SettingsGroup {
                DestructiveRow(
                    label = stringResource(R.string.disconnect),
                    onClick = {
                        AppSettings.clearDiscordAccount()
                        clearDiscordWebSession()
                    },
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}
