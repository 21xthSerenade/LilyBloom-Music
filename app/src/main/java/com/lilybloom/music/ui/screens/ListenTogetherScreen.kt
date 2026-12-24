package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.icons.SfIcons
import android.content.Intent
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Build
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Download
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image as ComposeImage
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.lilybloom.music.ui.components.IosSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyActivity
import com.lilybloom.music.data.listentogether.PartyChatMessage
import com.lilybloom.music.data.listentogether.PartyMember
import com.lilybloom.music.data.listentogether.ServerConnectionState
import com.lilybloom.music.data.listentogether.ServerUrlError
import com.lilybloom.music.data.model.AVATAR_ART_PX
import com.lilybloom.music.data.model.artworkAt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun ServerUrlError.toMessageRes(): Int = when (this) {
    ServerUrlError.Whitespace -> R.string.listen_together_err_whitespace
    ServerUrlError.InvalidScheme -> R.string.listen_together_invalid_server_url
    ServerUrlError.InvalidHost -> R.string.listen_together_invalid_server_url
    ServerUrlError.InvalidPort -> R.string.listen_together_err_invalid_port
    ServerUrlError.InvalidPath -> R.string.listen_together_err_invalid_path
    ServerUrlError.HasPath -> R.string.listen_together_err_no_path
    ServerUrlError.HasQuery -> R.string.listen_together_err_no_query
    ServerUrlError.HasFragment -> R.string.listen_together_err_no_fragment
    ServerUrlError.Malformed -> R.string.listen_together_invalid_server_url
}

/** Listen together: one unlimited party room, one code, shared playback and chat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenTogetherScreen(
    signedIn: Boolean,
    inviteCode: String? = null,
    inviteServer: String? = null,
    onInviteHandled: () -> Unit = {},
    onSignIn: () -> Unit,
    onBack: () -> Unit = {},
    contentPadding: PaddingValues,
    /** Opens the server editor, which is mounted at the root rather than here. */
    onEditServer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val state by ListenTogether.state.collectAsStateWithLifecycle()
    val customServer by ListenTogether.customServerUrl.collectAsStateWithLifecycle()
    val connectionState by ListenTogether.serverConnectionState.collectAsStateWithLifecycle()
    val activity by ListenTogether.activity.collectAsStateWithLifecycle()
    val chatMessages by ListenTogether.chatMessages.collectAsStateWithLifecycle()
    val pinnedChatMessageId by ListenTogether.pinnedChatMessageId.collectAsStateWithLifecycle()
    val typingNames by ListenTogether.typingNames.collectAsStateWithLifecycle()

    var codeInput by remember(inviteCode) { mutableStateOf(inviteCode.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var nickname by remember { mutableStateOf(ListenTogether.nickname()) }
    var pendingServerSwitchInvite by remember { mutableStateOf<Pair<String, String>?>(null) }
    var sheet by remember { mutableStateOf<PartySheet?>(null) }

    val sheetState = rememberModalBottomSheetState()

    /** Hands the create sheet over to the invite sheet, with the party page visible in between. */
    val showInviteAfterCreate: suspend () -> Unit = {
        runCatching { sheetState.hide() }
        sheet = null
        delay(INVITE_SHEET_DELAY_MS)
        if (sheet == null) sheet = PartySheet.Invite
    }

    /** The invite URL for a code, pointing at whichever server holds the party. */
    val inviteLinkFor: (String) -> String = ListenTogether::inviteLink

    /** The system chooser, with the link and the spoken-aloud code together. */
    val shareInvite: () -> Unit = {
        state.code?.let { partyCode ->
            val message = inviteLinkFor(partyCode) +
                System.lineSeparator() + System.lineSeparator() +
                context.getString(R.string.listen_together_share_text, partyCode)
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, message)
                    },
                    null,
                ),
            )
        }
    }

    /** Looks a party up and puts its faces on screen, rather than joining it. */
    val openPartyPreview: (String, String?) -> Unit = { previewCode, previewServer ->
        busy = true
        failure = null
        scope.launch {
            ListenTogether.previewParty(previewCode, previewServer)
                .onSuccess { sheet = PartySheet.Confirm(it, previewServer) }
                .onFailure { failure = it.message }
            busy = false
        }
    }

    LaunchedEffect(Unit) { ListenTogether.ensureConnected() }
    DisposableEffect(Unit) {
        ListenTogether.setScreenActive(true)
        onDispose {
            ListenTogether.setScreenActive(false)
        }
    }

    LaunchedEffect(inviteCode, inviteServer, signedIn) {
        val code = inviteCode ?: return@LaunchedEffect
        if (!signedIn || busy) return@LaunchedEffect

        val activeServer = (ListenTogether.activePartyServerBase() ?: ListenTogether.effectiveIdleServerBase()).trim().trimEnd('/')
        val targetServer = inviteServer?.trim()?.trimEnd('/')

        if (!targetServer.isNullOrBlank()) {
            if (!targetServer.equals(activeServer, ignoreCase = true)) {
                pendingServerSwitchInvite = code to targetServer
                return@LaunchedEffect
            }
        } else if (customServer.isNotBlank()) {
            pendingServerSwitchInvite = code to ""
            return@LaunchedEffect
        }

        if (state.code.equals(code, ignoreCase = true)) {
            onInviteHandled()
            return@LaunchedEffect
        }

        openPartyPreview(code, targetServer)
        onInviteHandled()
    }

    pendingServerSwitchInvite?.let { (codeToJoin, serverToSet) ->
        val isSwitchToOfficial = serverToSet.isBlank()
        AlertDialog(
            onDismissRequest = {
                pendingServerSwitchInvite = null
                onInviteHandled()
            },
            title = {
                Text(
                    stringResource(
                        if (isSwitchToOfficial) {
                            R.string.listen_together_official_server_dialog_title
                        } else {
                            R.string.listen_together_custom_server_dialog_title
                        }
                    ),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    if (isSwitchToOfficial) {
                        stringResource(R.string.listen_together_official_server_dialog_message, codeToJoin)
                    } else {
                        stringResource(
                            R.string.listen_together_custom_server_dialog_message,
                            serverToSet,
                            codeToJoin,
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toJoin = codeToJoin
                        val toSet = serverToSet
                        pendingServerSwitchInvite = null
                        openPartyPreview(toJoin, toSet.ifBlank { null })
                        onInviteHandled()
                    },
                ) {
                    Text(
                        stringResource(R.string.listen_together_custom_server_switch_and_join),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingServerSwitchInvite = null
                        onInviteHandled()
                    },
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    sheet?.let { open ->
        ModalBottomSheet(
            onDismissRequest = {
                sheet = null
                failure = null
            },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background,
        ) {
            when (open) {
                PartySheet.Create -> CreatePartySheet(
                    avatarUrl = ListenTogether.myAvatarUrl(),
                    nickname = nickname,
                    onNicknameChange = {
                        nickname = it.take(80)
                        ListenTogether.setNickname(nickname)
                    },
                    busy = busy,
                    enabled = signedIn && ListenTogether.hasServer,
                    error = failure,
                    onCreate = {
                        busy = true
                        failure = null
                        scope.launch {
                            failure = ListenTogether.createParty(nickname)
                                .exceptionOrNull()?.message
                            busy = false
                            if (failure == null) showInviteAfterCreate()
                        }
                    },
                )

                PartySheet.JoinCode -> JoinPartySheet(
                    code = codeInput,
                    onCodeChange = { typed ->
                        codeInput = typed.filter(Char::isLetterOrDigit)
                            .uppercase()
                            .take(ListenTogether.CODE_LENGTH)
                        failure = null
                    },
                    busy = busy,
                    enabled = signedIn && ListenTogether.hasServer,
                    error = failure,
                    onSubmit = { openPartyPreview(codeInput, null) },
                )

                is PartySheet.Confirm -> JoinConfirmSheet(
                    preview = open.preview,
                    avatarUrl = ListenTogether.myAvatarUrl(),
                    nickname = nickname,
                    onNicknameChange = {
                        nickname = it.take(80)
                        ListenTogether.setNickname(nickname)
                    },
                    busy = busy,
                    error = failure,
                    onDismiss = {
                        sheet = null
                        failure = null
                    },
                    onJoin = {
                        busy = true
                        failure = null
                        scope.launch {
                            val problem = if (open.server != null || state.inParty) {
                                val target = ListenTogether.resolveSwitchTarget(open.server, customServer)
                                when (
                                    val switched = ListenTogether.switchPartyWithRecovery(
                                        target,
                                        open.preview.code,
                                        nickname,
                                    )
                                ) {
                                    is ListenTogether.SwitchPartyResult.Success -> null
                                    is ListenTogether.SwitchPartyResult.TargetFailedRecovered ->
                                        switched.targetError
                                    is ListenTogether.SwitchPartyResult.TargetFailedNoParty ->
                                        switched.targetError
                                }
                            } else {
                                ListenTogether.joinParty(open.preview.code, nickname)
                                    .exceptionOrNull()?.message
                            }
                            failure = problem
                            busy = false
                            if (problem == null) {
                                codeInput = ""
                                sheet = null
                            }
                        }
                    },
                )

                PartySheet.Invite -> InviteSheet(
                    code = state.code.orEmpty(),
                    link = inviteLinkFor(state.code.orEmpty()),
                    onShareLink = {
                        sheet = null
                        shareInvite()
                    },
                    onCopyCode = {
                        clipboard.setText(AnnotatedString(state.code.orEmpty()))
                        Toast.makeText(
                            context,
                            context.getString(R.string.copy_code),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                )
            }
        }
    }

    if (state.inParty) {
        PartyRoomScreen(
            state = state,
            chatMessages = chatMessages,
            pinnedMessageId = pinnedChatMessageId,
            activity = activity,
            typingNames = typingNames,
            onBack = onBack,
            onShareInvite = { sheet = PartySheet.Invite },
            onLeave = { scope.launch { ListenTogether.leaveParty() } },
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle(stringResource(R.string.listen_together))

        if (!signedIn) {
            SettingsGroup(footer = stringResource(R.string.listen_together_sign_in_footer), topSpacing = 0.dp) {
                SettingsRow(
                    icon = SfIcons.Login,
                    title = stringResource(R.string.sign_in),
                    subtitle = stringResource(R.string.not_signed_in),
                    onClick = onSignIn,
                )
            }
        }

        if (!state.inParty) {
            PartyLanding(
                avatarUrl = ListenTogether.myAvatarUrl(),
                enabled = signedIn && ListenTogether.hasServer && !busy,
                onCreate = {
                    failure = null
                    sheet = PartySheet.Create
                },
                onJoin = {
                    failure = null
                    sheet = PartySheet.JoinCode
                },
            )
        }
        if (sheet == null) {
            (failure ?: state.error)?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = GROUP_INSET + 4.dp, end = GROUP_INSET + 4.dp, top = 12.dp),
                )
            }
        }

        SettingsGroup(
            header = stringResource(R.string.listen_together_custom_server),
            footer = stringResource(R.string.listen_together_custom_server_footer),
        ) {
            SettingsRow(
                icon = SfIcons.Dns,
                title = stringResource(R.string.listen_together_custom_server),
                subtitleContent = {
                    Text(
                        text = customServer.ifBlank {
                            stringResource(R.string.listen_together_using_default)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (customServer.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        ServerConnectionLine(connectionState)
                    }
                },
                enabled = !state.inParty && !busy,
                onClick = onEditServer,
                trailing = if (busy) ({ Spinner() }) else null,
            )
        }

        Spacer(Modifier.height(32.dp))
    }
}

/** Whether the party server is answering, before anything else on the screen. */
@Composable
private fun ServerHealthRow(
    status: ListenTogether.ServerStatus,
    onRecheck: () -> Unit,
) {
    SettingsGroup {
        SettingsRow(
            icon = when (status.health) {
                ListenTogether.Health.ONLINE -> SfIcons.CloudDone
                ListenTogether.Health.OFFLINE -> SfIcons.CloudOff
                else -> SfIcons.Cloud
            },
            title = stringResource(R.string.listen_together_server),
            subtitle = when (status.health) {
                ListenTogether.Health.ONLINE ->
                    if (status.isFallback) {
                        stringResource(R.string.listen_together_server_online_fallback, status.latencyMs)
                    } else {
                        stringResource(R.string.listen_together_server_online, status.latencyMs)
                    }
                ListenTogether.Health.OFFLINE ->
                    stringResource(R.string.listen_together_server_offline)
                ListenTogether.Health.CHECKING ->
                    stringResource(R.string.listen_together_server_checking)
                ListenTogether.Health.UNKNOWN ->
                    stringResource(R.string.listen_together_server_unknown)
            },
            trailing = if (status.health == ListenTogether.Health.CHECKING) ({ Spinner() }) else null,
            onClick = onRecheck,
        )
    }
}

/** Whether the address that was typed is actually answering. */
@Composable
private fun ServerConnectionLine(connection: ServerConnectionState) {
    val (icon, tint, label) = when (connection) {
        ServerConnectionState.Checking -> Triple(
            null,
            MaterialTheme.colorScheme.onSurfaceVariant,
            stringResource(R.string.listen_together_server_checking),
        )
        is ServerConnectionState.CustomOnline -> Triple(
            SfIcons.CloudDone,
            MaterialTheme.colorScheme.onSurface,
            stringResource(R.string.listen_together_status_custom_online, connection.latencyMs),
        )
        is ServerConnectionState.CustomFallback -> Triple(
            SfIcons.CloudOff,
            MaterialTheme.colorScheme.error,
            stringResource(R.string.listen_together_status_custom_fallback, connection.latencyMs),
        )
        ServerConnectionState.Offline -> Triple(
            SfIcons.CloudOff,
            MaterialTheme.colorScheme.error,
            stringResource(R.string.listen_together_status_all_offline),
        )
        is ServerConnectionState.DefaultOnline -> return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon == null) {
            Spinner(modifier = Modifier.size(14.dp))
        } else {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How long the newly made party sits on screen before the invite rises over it. */
private const val INVITE_SHEET_DELAY_MS = 1_000L

/** The six cells of [PartyCodeField], and the Join button under them. */
internal val CODE_CELL_SHAPE = RoundedCornerShape(12.dp)

/** The party code, entered as six cells rather than one box. */
@Composable
internal fun PartyCodeField(
    code: String,
    onCodeChange: (String) -> Unit,
    enabled: Boolean,
    onSubmit: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val field = remember(code) { TextFieldValue(code, TextRange(code.length)) }

    Box(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(ListenTogether.CODE_LENGTH) { index ->
                CodeCell(
                    char = code.getOrNull(index),
                    active = focused && index == code.length.coerceAtMost(ListenTogether.CODE_LENGTH - 1),
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        BasicTextField(
            value = field,
            onValueChange = { onCodeChange(it.text) },
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(color = Color.Transparent),
            cursorBrush = SolidColor(Color.Transparent),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = { if (code.length == ListenTogether.CODE_LENGTH) onSubmit() },
            ),
            modifier = Modifier
                .matchParentSize()
                .onFocusChanged { focused = it.isFocused },
        )
    }
}

/** One character's worth of [PartyCodeField]. */
@Composable
private fun CodeCell(
    char: Char?,
    active: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val ring by animateColorAsState(
        targetValue = when {
            !enabled -> MaterialTheme.colorScheme.outline
            active -> MaterialTheme.colorScheme.onSurface
            else -> MaterialTheme.colorScheme.outline
        },
        label = "party code cell ring",
    )
    Box(
        modifier = modifier
            .height(52.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, CODE_CELL_SHAPE)
            .border(1.5.dp, ring, CODE_CELL_SHAPE),
        contentAlignment = Alignment.Center,
    ) {
        if (char != null) {
            Text(
                text = char.toString(),
                style = MaterialTheme.typography.titleLarge,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        } else if (active) {
            val blink = rememberInfiniteTransition(label = "party code caret")
            val alpha by blink.animateFloat(
                initialValue = 1f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 600, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "party code caret alpha",
            )
            Box(
                Modifier
                    .size(width = 2.dp, height = 22.dp)
                    .background(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                        RoundedCornerShape(1.dp),
                    ),
            )
        }
    }
}

private sealed interface PartyChatEntry {
    val atMs: Long
    val key: String

    data class Message(val message: PartyChatMessage) : PartyChatEntry {
        override val atMs: Long get() = message.atMs
        override val key: String get() = "message:${message.id}"
    }

    data class Activity(val activity: PartyActivity) : PartyChatEntry {
        override val atMs: Long get() = activity.atMs
        override val key: String get() = "activity:${activity.atMs}:${activity.by}:${activity.action}:${activity.detail}"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PartyAvatar(url: String?, size: Dp = ICON_SIZE) {
    if (url != null) {
        AsyncImage(
            model = url.artworkAt(AVATAR_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape),
        )
    } else {
        Icon(
            SfIcons.Person,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(size),
        )
    }
}

@Composable
internal fun PartyChat(
    state: ListenTogether.State,
    messages: List<PartyChatMessage>,
    pinnedMessageId: String?,
    activity: List<PartyActivity>,
    typingNames: List<String>,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<PartyChatMessage?>(null) }
    var lastTypingAtMs by remember { mutableLongStateOf(0L) }
    var emojiOpen by remember { mutableStateOf(false) }
    var pendingImage by remember { mutableStateOf<String?>(null) }
    // Popup windows (message menu, custom emoji dialog, image viewer) take
    // window focus and hand it back on dismiss; if the composer still holds
    // focus from an earlier tap, the IME resurrects with it, so reacting or
    // deleting popped the keyboard up. Every chat action except reply
    // clears composer focus and hides the keyboard first; reply is the one
    // action that is typing, so it focuses the composer on purpose.
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val composerFocus = remember { FocusRequester() }
    fun dismissComposerKeyboard() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    fun focusComposer() {
        composerFocus.requestFocus()
        keyboardController?.show()
    }
    val listState = rememberLazyListState()
    var dismissedActivity by remember { mutableStateOf<Set<String>>(emptySet()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activity.isNotEmpty()) {
        while (activity.isNotEmpty()) {
            nowMs = System.currentTimeMillis()
            kotlinx.coroutines.delay(250L)
        }
    }
    DisposableEffect(Unit) {
        ListenTogether.setChatVisible(true)
        onDispose { ListenTogether.setChatVisible(false) }
    }
    // A vote notice stays for the whole 30 second vote, not the usual
    // 3 seconds. The end is remembered past the state resetting it (track
    // skipped, vote expired) so the line can burst out at expiry instead of
    // vanishing mid-frame; the dismissed set then keeps it from reviving,
    // and returning to the tab after expiry finds no live vote to revive.
    val voteEndsAtMs = state.playback.skipVoteEndsAtMs
    var lastVoteEndsAtMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(voteEndsAtMs) {
        if (voteEndsAtMs > 0L) lastVoteEndsAtMs = voteEndsAtMs
    }
    val voteHoldEndMs = maxOf(voteEndsAtMs, lastVoteEndsAtMs)
    fun PartyActivity.voteHoldUntilMs(): Long =
        if (action == "voteSkip" &&
            voteHoldEndMs > 0L &&
            atMs >= voteHoldEndMs - 32_000L &&
            atMs <= voteHoldEndMs + 5_000L
        ) {
            voteHoldEndMs
        } else {
            0L
        }
    val entries = remember(messages, activity, dismissedActivity, nowMs, voteHoldEndMs) {
        (messages.map(PartyChatEntry::Message) + activity
            .filter { entry ->
                val holdUntilMs = entry.voteHoldUntilMs()
                if (holdUntilMs > 0L) {
                    // Kept through the burst grace after the timer ends;
                    // PartyActivityLine dismisses itself when it finishes.
                    nowMs <= holdUntilMs + 3_650L
                } else {
                    entry.atMs > nowMs - 3_650L
                }
            }
            .map(PartyChatEntry::Activity))
            .filter { it.key !in dismissedActivity }
            .distinctBy { it.key }
            .sortedBy { it.atMs }
    }
    val muted = state.you?.chatMuted == true
    // Reply is typing: focus again once the menu popup has actually gone,
    // in case the first request landed while it still held window focus.
    LaunchedEffect(replyTo?.id) {
        if (replyTo != null && !muted) {
            // Let the menu popup finish handing window focus back and the
            // room re-pin soft input before the IME opens, or the window
            // resizes under the inset and the composer floats far away.
            kotlinx.coroutines.delay(160L)
            focusComposer()
        }
    }
    val pinnedMessage = messages.firstOrNull { it.id == pinnedMessageId && !it.deleted }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Emoji panel, gallery return and draft edits recompose the chat, not
    // the room around it, so the room's soft-input pin is reapplied here
    // too. No-op while the pin already holds.
    SideEffect {
        var ctx: android.content.Context? = context
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) {
            ctx = ctx.baseContext
        }
        RoomSoftInputPin.apply((ctx as? android.app.Activity)?.window)
    }
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val dataUrl = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: return@runCatching null
                        var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            ?: return@runCatching null
                        val maxSide = 1600
                        if (bitmap.width > maxSide || bitmap.height > maxSide) {
                            val scale = maxSide.toFloat() / maxOf(bitmap.width, bitmap.height)
                            bitmap = Bitmap.createScaledBitmap(
                                bitmap,
                                (bitmap.width * scale).toInt().coerceAtLeast(1),
                                (bitmap.height * scale).toInt().coerceAtLeast(1),
                                true,
                            )
                        }
                        var quality = 88
                        var out = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                        while (out.size() > 700_000 && quality > 55) {
                            quality -= 8
                            out = ByteArrayOutputStream()
                            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                        }
                        "data:image/jpeg;base64," +
                            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    }.getOrNull()
                }
                if (dataUrl != null) pendingImage = dataUrl
            }
        }
    }


    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) listState.animateScrollToItem(entries.lastIndex)
    }
    LaunchedEffect(Unit) { ListenTogether.markChatRead() }

    Column(modifier.fillMaxWidth()) {
            pinnedMessage?.let { pinned ->
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = ROW_INSET, vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.onSurface)
                        .combinedClickable(onClick = {
                            val index = entries.indexOfFirst {
                                it is PartyChatEntry.Message && it.message.id == pinned.id
                            }
                            if (index >= 0) scope.launch {
                                val distance = index - listState.firstVisibleItemIndex
                                if (distance > 8 || distance < -8) {
                                    listState.scrollToItem((index - 4).coerceAtLeast(0))
                                }
                                listState.animateScrollToItem(index)
                            }
                        })
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.listen_together_chat_pinned),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.surface,
                        )
                        Text(
                            text = "${pinned.displayName}: ${pinned.text}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.surface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (state.you?.isHost == true || state.you?.isCoHost == true) {
                        IconButton(
                            onClick = { ListenTogether.pinChat(pinned.id, false) },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.listen_together_chat_unpin),
                                tint = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            if (entries.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().weight(1f).padding(horizontal = ROW_INSET),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.listen_together_chat_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(horizontal = ROW_INSET, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(entries, key = { it.key }) { entry ->
                        when (entry) {
                            is PartyChatEntry.Activity -> PartyActivityLine(
                                entry.activity,
                                holdUntilMs = entry.activity.voteHoldUntilMs(),
                            ) {
                                dismissedActivity = dismissedActivity + entry.key
                            }
                            is PartyChatEntry.Message -> PartyChatBubble(
                                message = entry.message,
                                own = entry.message.memberId == state.you?.memberId,
                                canDelete = entry.message.memberId == state.you?.memberId || state.you?.isHost == true || state.you?.isCoHost == true,
                                canPin = state.you?.isHost == true || state.you?.isCoHost == true,
                                pinned = entry.message.id == pinnedMessageId,
                                replied = messages.firstOrNull { it.id == entry.message.replyToId },
                                youMemberId = state.you?.memberId,
                                onReply = {
                                    replyTo = entry.message
                                    if (!muted) focusComposer()
                                },
                                onPopupAction = { dismissComposerKeyboard() },
                            )
                        }
                    }
                }
            }
            val mutedOthers = if (state.you?.isHost == true || state.you?.isCoHost == true) {
                state.members.filter { it.chatMuted && it.memberId != state.you?.memberId }
            } else {
                emptyList()
            }
            if (mutedOthers.isNotEmpty()) {
                Text(
                    text = if (mutedOthers.size == 1) {
                        stringResource(
                            R.string.listen_together_chat_muted_other,
                            mutedOthers.first().displayName,
                        )
                    } else {
                        stringResource(R.string.listen_together_muted_many, mutedOthers.size)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 2.dp),
                )
            }
            if (muted) {
                Text(
                    text = stringResource(R.string.listen_together_chat_muted),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 2.dp),
                )
            }
            if (typingNames.isNotEmpty()) {
                Text(
                    text = if (typingNames.size == 1) {
                        stringResource(R.string.listen_together_chat_typing, typingNames.first())
                    } else {
                        stringResource(R.string.listen_together_chat_typing_many)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 4.dp),
                )
            }
            replyTo?.let { target ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = ROW_INSET, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.listen_together_chat_replying_to, target.displayName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { replyTo = null }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cancel), modifier = Modifier.size(18.dp))
                    }
                }
            }
            pendingImage?.let { imageData ->
                val previewBitmap = remember(imageData) {
                    runCatching {
                        val raw = Base64.decode(imageData.substringAfter("base64,"), Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(raw, 0, raw.size)
                    }.getOrNull()
                }
                if (previewBitmap != null) {
                    Box(
                        Modifier.padding(horizontal = ROW_INSET, vertical = 4.dp)
                            .size(96.dp),
                    ) {
                        ComposeImage(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)),
                        )
                        IconButton(
                            onClick = { pendingImage = null },
                            modifier = Modifier.align(Alignment.TopEnd).size(26.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface),
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cancel),
                                tint = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = ROW_INSET, vertical = 10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Row(
                    Modifier.clip(RoundedCornerShape(percent = 50))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            dismissComposerKeyboard()
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        enabled = !muted,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Image,
                            contentDescription = stringResource(R.string.listen_together_send_image),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            emojiOpen = !emojiOpen
                            if (emojiOpen) dismissComposerKeyboard() else focusComposer()
                        },
                        enabled = !muted,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            if (emojiOpen) Icons.Rounded.Keyboard else Icons.Rounded.EmojiEmotions,
                            contentDescription = stringResource(R.string.listen_together_emoji),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            text = stringResource(
                                if (muted) R.string.listen_together_chat_muted else R.string.listen_together_chat_hint,
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { value ->
                            draft = value.take(1000)
                            val now = System.currentTimeMillis()
                            if (value.isNotBlank() && now - lastTypingAtMs > 2_000L) {
                                lastTypingAtMs = now
                                ListenTogether.sendChatTyping()
                            }
                        },
                        enabled = !muted,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        // Enter is a newline, never send: the send button is
                        // the only way out. The field grows to five lines,
                        // then scrolls inside its own cap.
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Default,
                        ),
                        keyboardActions = KeyboardActions(),
                        singleLine = false,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth().focusRequester(composerFocus),
                    )
                }
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        val image = pendingImage
                        if (image != null) {
                            ListenTogether.sendChatImage(image, draft, replyTo?.id)
                        } else {
                            ListenTogether.sendChat(draft, replyTo?.id)
                        }
                        draft = ""
                        replyTo = null
                        pendingImage = null
                    },
                    enabled = (draft.isNotBlank() || pendingImage != null) && !muted,
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(
                        if ((draft.isNotBlank() || pendingImage != null) && !muted) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.listen_together_chat_send),
                        tint = if ((draft.isNotBlank() || pendingImage != null) && !muted) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (emojiOpen && !muted) {
                PartyEmojiPanel(
                    onEmoji = { emoji -> draft = (draft + emoji).take(1000) },
                )
            }
    }
}

/** Full-screen chat image viewer with pinch zoom, save, and back. */
@Composable
private fun PartyImageViewer(imageData: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val bitmap = remember(imageData) {
        runCatching {
            val raw = Base64.decode(imageData.substringAfter("base64,"), Base64.DEFAULT)
            BitmapFactory.decodeByteArray(raw, 0, raw.size)
        }.getOrNull()
    } ?: return
    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier.fillMaxSize().background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            ComposeImage(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(48.dp),
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
            ComposeImage(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 6f)
                            if (scale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    },
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopStart).padding(16.dp).size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f)),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = Color.White,
                )
            }
            IconButton(
                onClick = {
                    val name = "LilyBloom-room-${System.currentTimeMillis()}.jpg"
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, name)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/LilyBloom Music")
                        }
                    }
                    val uri = context.contentResolver.insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values,
                    )
                    val saved = uri != null && runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                        } != null
                    }.getOrDefault(false)
                    Toast.makeText(
                        context,
                        context.getString(
                            if (saved) R.string.listen_together_saved_gallery
                            else R.string.listen_together_save_failed,
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp).size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f)),
            ) {
                Icon(
                    Icons.Rounded.Download,
                    contentDescription = stringResource(R.string.listen_together_save_gallery),
                    tint = Color.White,
                )
            }
        }
    }
}

/**
 * Activity line that bursts into particles and disappears once stale.
 * [holdUntilMs] keeps a vote notice up until the vote timer ends; other
 * activity bursts after 3 seconds.
 */
@Composable
private fun PartyActivityLine(
    activity: PartyActivity,
    holdUntilMs: Long = 0L,
    onGone: () -> Unit = {},
) {
    var visible by remember(activity.atMs, activity.by, activity.action) { mutableStateOf(true) }
    var bursting by remember(activity.atMs, activity.by, activity.action) { mutableStateOf(false) }
    LaunchedEffect(activity.atMs, holdUntilMs) {
        val goneAtMs = maxOf(activity.atMs + 3_000L, holdUntilMs)
        val wait = (goneAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
        if (wait > 0L) {
            // The vote end can land after the line first composed; a hold
            // that arrives mid-burst calls the burst off instead of
            // letting the notice die before the timer does.
            visible = true
            bursting = false
            kotlinx.coroutines.delay(wait)
        }
        bursting = true
        kotlinx.coroutines.delay(650L)
        visible = false
        onGone()
    }
    if (!visible) return
    val burst = androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (bursting) 1f else 0f,
        animationSpec = tween(650),
        label = "activityBurst",
    ).value
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (burst > 0f) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(28.dp)) {
                val random = kotlin.random.Random(activity.atMs)
                repeat(26) {
                    val angle = random.nextFloat() * 6.283f
                    val distance = (18f + random.nextFloat() * 90f) * burst
                    drawCircle(
                        color = Color.Gray.copy(alpha = (1f - burst) * 0.8f),
                        radius = 2.5f * (1f - burst) + 0.5f,
                        center = androidx.compose.ui.geometry.Offset(
                            size.width / 2f + kotlin.math.cos(angle) * distance,
                            size.height / 2f + kotlin.math.sin(angle) * distance * 0.35f,
                        ),
                    )
                }
            }
        }
        Text(
            text = "${activity.by} · ${activity.detail.ifBlank { activity.action }}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 1f - burst),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PartyChatBubble(
    message: PartyChatMessage,
    own: Boolean,
    canDelete: Boolean,
    canPin: Boolean,
    pinned: Boolean,
    replied: PartyChatMessage?,
    youMemberId: String?,
    onReply: () -> Unit,
    onPopupAction: () -> Unit,
) {
    var menuOpen by remember(message.id) { mutableStateOf(false) }
    var customEmojiOpen by remember(message.id) { mutableStateOf(false) }
    var imageViewerOpen by remember(message.id) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (own) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!own) {
            PartyAvatar(message.avatarUrl, size = 32.dp)
            Spacer(Modifier.width(8.dp))
        }
        Column(
            Modifier.fillMaxWidth(if (own) 0.82f else 0.88f),
            horizontalAlignment = if (own) Alignment.End else Alignment.Start,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = message.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = DateFormat.format("HH:mm", message.atMs).toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(3.dp))
            Box {
                Column(
                    Modifier
                        .clip(
                            RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (own) 18.dp else 6.dp,
                                bottomEnd = if (own) 6.dp else 18.dp,
                            ),
                        )
                        .background(
                            if (own) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                if (!message.deleted) {
                                    onPopupAction()
                                    menuOpen = true
                                }
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    if (replied != null && !message.deleted) {
                        Text(
                            text = "${replied.displayName}: ${replied.text}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    val imageData = message.image
                    if (!message.deleted && imageData != null) {
                        val bitmap = remember(message.id) {
                            runCatching {
                                val raw = Base64.decode(
                                    imageData.substringAfter("base64,"),
                                    Base64.DEFAULT,
                                )
                                BitmapFactory.decodeByteArray(raw, 0, raw.size)
                            }.getOrNull()
                        }
                        if (bitmap != null) {
                            ComposeImage(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 220.dp, height = 220.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onPopupAction()
                                        imageViewerOpen = true
                                    },
                            )
                            if (message.text.isNotBlank()) Spacer(Modifier.height(6.dp))
                        }
                    }
                    if (message.deleted || message.text.isNotBlank()) Text(
                        text = if (message.deleted) {
                            stringResource(R.string.listen_together_chat_deleted)
                        } else {
                            message.text
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (message.deleted) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else if (own) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = {
                    menuOpen = false
                    onPopupAction()
                }, modifier = Modifier.iosMenuPanel(), containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp) {
                    DropdownMenuItem(
                        text = {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                (PARTY_EMOJIS.take(7) + "+").forEach { emoji ->
                                    Box(
                                        Modifier.size(40.dp).clip(CircleShape)
                                            .clickable {
                                                onPopupAction()
                                                menuOpen = false
                                                if (emoji == "+") {
                                                    customEmojiOpen = true
                                                } else {
                                                    ListenTogether.reactToChat(message.id, emoji)
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(emoji, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }
                        },
                        onClick = {},
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.listen_together_chat_reply)) },
                        onClick = {
                            menuOpen = false
                            onReply()
                        },
                    )
                    if (canPin) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (pinned) R.string.listen_together_chat_unpin
                                        else R.string.listen_together_chat_pin,
                                    ),
                                )
                            },
                            onClick = {
                                onPopupAction()
                                menuOpen = false
                                ListenTogether.pinChat(message.id, !pinned)
                            },
                        )
                    }
                    if (canDelete) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.listen_together_chat_delete)) },
                            onClick = {
                                onPopupAction()
                                menuOpen = false
                                ListenTogether.deleteChat(message.id)
                            },
                        )
                    }
                }
            }
            val viewerImage = message.image
            if (imageViewerOpen && !message.deleted && viewerImage != null) {
                PartyImageViewer(
                    imageData = viewerImage,
                    onDismiss = {
                        imageViewerOpen = false
                        onPopupAction()
                    },
                )
            }
            if (customEmojiOpen) {
                Dialog(onDismissRequest = {
                    customEmojiOpen = false
                    onPopupAction()
                }) {
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.listen_together_emoji),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    customEmojiOpen = false
                                    onPopupAction()
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cancel),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        PartyEmojiPanel(onEmoji = { emoji ->
                            onPopupAction()
                            ListenTogether.reactToChat(message.id, emoji)
                            customEmojiOpen = false
                        })
                    }
                }
            }
            if (message.reactions.isNotEmpty()) {
                // One combined pill overlapping the bubble's lower edge,
                // WhatsApp style, in a colour distinct from the bubble.
                Row(
                    Modifier
                        .offset(y = (-10).dp)
                        .padding(start = if (own) 0.dp else 10.dp, end = if (own) 10.dp else 0.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(
                            if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
                                Color(0xFFE4E4E4)
                            } else {
                                Color(0xFF3A3A3A)
                            },
                        )
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                            RoundedCornerShape(percent = 50),
                        )
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    message.reactions.entries.sortedBy { it.key }.forEach { (emoji, memberIds) ->
                        val selected = youMemberId != null && memberIds.contains(youMemberId)
                        Text(
                            text = if (memberIds.size > 1) "$emoji ${memberIds.size}" else emoji,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .clip(RoundedCornerShape(percent = 50))
                                .background(
                                    if (selected) {
                                        if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
                                            Color(0xFFC9C9C9)
                                        } else {
                                            Color(0xFF555555)
                                        }
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .combinedClickable(onClick = {
                                    onPopupAction()
                                    ListenTogether.reactToChat(message.id, emoji)
                                })
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Spinner(modifier: Modifier = Modifier.size(18.dp)) {
    CircularProgressIndicator(
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

private fun elapsed(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val minutes = total / 60
    val seconds = total % 60
    return "%d:%02d".format(minutes, seconds)
}

private val PARTY_EMOJIS = listOf(
    "😀", "😁", "😂", "🤣", "😊", "😍", "😘", "😎",
    "🤔", "😴", "😭", "😱", "🥺", "😤", "🙄", "😏",
    "❤️", "🔥", "👏", "👍", "👎", "🙏", "💯", "✨",
    "🎵", "🎶", "🎧", "🎤", "🎸", "🥁", "🎹", "🎺",
    "🌸", "🌙", "⭐", "☀️", "🌧️", "❄️", "🍀", "🦋",
    "🐱", "🐶", "🐰", "🦊", "🐼", "🐸", "🦄", "🐳",
)

private val PARTY_KAOMOJI = listOf(
    "(≧▽≦)", "(◕‿◕)", "(¬‿¬)", "(╯°□°)╯", "¯\\_(ツ)_/¯", "(；￣Д￣)",
    "(´；ω；`)", "(≧ω≦)", "(☆▽☆)", "(￣▽￣)ノ", "(ง •̀_•́)ง", "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧",
)

private val PARTY_EMOJI_CATEGORIES: List<Pair<Int, List<String>>> = listOf(
    R.string.listen_together_emoji_smileys to listOf(
        "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣",
        "😊", "😇", "🙂", "🙃", "😉", "😌", "😍", "🥰",
        "😘", "😗", "😙", "😚", "😋", "😛", "😝", "😜",
        "🤪", "🤨", "🧐", "🤓", "😎", "🥸", "🤩", "🥳",
        "😏", "😒", "😞", "😔", "😟", "😕", "🙁", "☹️",
        "😣", "😖", "😫", "😩", "🥺", "😢", "😭", "😤",
        "😠", "😡", "🤬", "🤯", "😳", "🥵", "🥶", "😱",
        "😨", "😰", "😥", "😓", "🤗", "🤔", "🤭", "🤫",
        "🤥", "😶", "😐", "😑", "😬", "🙄", "😯", "😦",
        "😧", "😮", "😲", "🥱", "😴", "🤤", "😪", "😵",
        "🤐", "🥴", "🤢", "🤮", "🤧", "😷", "🤒", "🤕",
        "🤑", "🤠", "😈", "👿", "👹", "👺", "🤡", "💩",
        "👻", "💀", "☠️", "👽", "👾", "🤖", "🎃", "😺",
        "😸", "😹", "😻", "😼", "😽", "🙀", "😿", "😾",
    ),
    R.string.listen_together_emoji_people to listOf(
        "👋", "🤚", "🖐️", "✋", "🖖", "👌", "🤌", "🤏",
        "✌️", "🤞", "🫰", "🤟", "🤘", "🤙", "👈", "👉",
        "👆", "🖕", "👇", "☝️", "🫵", "👍", "👎", "✊",
        "👊", "🤛", "🤜", "👏", "🙌", "🫶", "👐", "🤲",
        "🤝", "🙏", "✍️", "💅", "🤳", "💪", "🦾", "🦿",
        "🦵", "🦶", "👂", "🦻", "👃", "🧠", "🫀", "🫁",
        "🦷", "🦴", "👀", "👁️", "👅", "👄", "🫦", "👶",
        "🧒", "👦", "👧", "🧑", "👱", "👨", "🧔", "👩",
        "🧓", "👴", "👵", "🙍", "🙎", "🙅", "🙆", "💁",
        "🙋", "🧏", "🙇", "🤦", "🤷", "👮", "🕵️", "💂",
        "🥷", "👷", "🫅", "🤴", "👸", "👳", "👲", "🧕",
        "🤵", "👰", "🤰", "🤱", "👼", "🎅", "🤶", "🦸",
        "🦹", "🧙", "🧚", "🧛", "🧜", "🧝", "🧞", "🧟",
        "🧌", "💆", "💇", "🚶", "🧍", "🧎", "🏃", "💃",
        "🕺", "🕴️", "👯", "🧖", "🧗", "🤺", "🏇", "⛷️",
        "🏂", "🏌️", "🏄", "🚣", "🏊", "⛹️", "🏋️", "🚴",
        "🚵", "🤸", "🤼", "🤽", "🤾", "🤹", "🧘", "🛀",
        "🛌",
    ),
    R.string.listen_together_emoji_animals to listOf(
        "🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼",
        "🐻‍❄️", "🐨", "🐯", "🦁", "🐮", "🐷", "🐽", "🐸",
        "🐵", "🙈", "🙉", "🙊", "🐒", "🐔", "🐧", "🐦",
        "🐤", "🐣", "🐥", "🦆", "🦅", "🦉", "🦇", "🐺",
        "🐗", "🐴", "🦄", "🐝", "🪱", "🐛", "🦋", "🐌",
        "🐞", "🐜", "🪰", "🪲", "🪳", "🦟", "🦗", "🕷️",
        "🕸️", "🦂", "🐢", "🐍", "🦎", "🦖", "🦕", "🐙",
        "🦑", "🦐", "🦞", "🦀", "🐡", "🐠", "🐟", "🐬",
        "🐳", "🐋", "🦈", "🦭", "🐊", "🐅", "🐆", "🦓",
        "🦍", "🦧", "🦣", "🐘", "🦛", "🦏", "🐪", "🐫",
        "🦒", "🦘", "🦬", "🐃", "🐂", "🐄", "🐎", "🐖",
        "🐏", "🐑", "🦙", "🐐", "🦌", "🐕", "🐩", "🦮",
        "🐕‍🦺", "🐈", "🐈‍⬛", "🪶", "🐓", "🦃", "🦤", "🦚",
        "🦜", "🦢", "🦩", "🕊️", "🐇", "🦝", "🦨", "🦡",
        "🦫", "🦦", "🦥", "🐁", "🐀", "🐿️", "🦔", "🌵",
        "🎄", "🌲", "🌳", "🌴", "🪵", "🌱", "🌿", "☘️",
        "🍀", "🎍", "🪴", "🎋", "🍃", "🍂", "🍁", "🍄",
        "🐚", "🪨", "🌾", "💐", "🌷", "🌹", "🥀", "🌺",
        "🌸", "🌼", "🌻",
    ),
    R.string.listen_together_emoji_food to listOf(
        "🍏", "🍎", "🍐", "🍊", "🍋", "🍌", "🍉", "🍇",
        "🍓", "🫐", "🍈", "🍒", "🍑", "🥭", "🍍", "🥥",
        "🥝", "🍅", "🍆", "🥑", "🥦", "🥬", "🥒", "🌶️",
        "🫑", "🌽", "🥕", "🫒", "🧄", "🧅", "🥔", "🍠",
        "🫘", "🥐", "🥯", "🍞", "🥖", "🥨", "🧀", "🥚",
        "🍳", "🧈", "🥞", "🧇", "🥓", "🥩", "🍗", "🍖",
        "🦴", "🌭", "🍔", "🍟", "🍕", "🫓", "🥪", "🥙",
        "🧆", "🌮", "🌯", "🫔", "🥗", "🥘", "🫕", "🥫",
        "🍝", "🍜", "🍲", "🍛", "🍣", "🍱", "🥟", "🦪",
        "🍤", "🍙", "🍚", "🍘", "🍥", "🥠", "🥮", "🍢",
        "🍡", "🍧", "🍨", "🍦", "🥧", "🧁", "🍰", "🎂",
        "🍮", "🍭", "🍬", "🍫", "🍿", "🍩", "🍪", "🌰",
        "🥜", "🍯", "🥛", "🍼", "🫖", "☕", "🍵", "🧃",
        "🥤", "🧋", "🍶", "🍺", "🍻", "🥂", "🍷", "🥃",
        "🍸", "🍹", "🧉", "🍾", "🧊", "🥄", "🍴", "🍽️",
        "🥣", "🥡", "🥢", "🧂",
    ),
    R.string.listen_together_emoji_activity to listOf(
        "⚽", "🏀", "🏈", "⚾", "🥎", "🎾", "🏐", "🏉",
        "🥏", "🎱", "🪀", "🏓", "🏸", "🏒", "🏑", "🥍",
        "🏏", "🪃", "🥅", "⛳", "🪁", "🏹", "🎣", "🤿",
        "🥊", "🥋", "🎽", "🛹", "🛼", "🛷", "⛸️", "🥌",
        "🎿", "⛷️", "🏂", "🪂", "🏋️", "🤼", "🤸", "⛹️",
        "🤺", "🤾", "🏌️", "🏇", "🧘", "🏄", "🏊", "🚣",
        "🧗", "🚵", "🚴", "🏆", "🥇", "🥈", "🥉", "🏅",
        "🎖️", "🏵️", "🎗️", "🎫", "🎟️", "🎪", "🤹", "🎭",
        "🩰", "🎨", "🎬", "🎤", "🎧", "🎼", "🎹", "🥁",
        "🪘", "🎷", "🎺", "🪗", "🎸", "🪕", "🎻", "🎲",
        "♟️", "🎯", "🎳", "🎮", "🎰", "🧩",
    ),
    R.string.listen_together_emoji_objects to listOf(
        "⌚", "📱", "📲", "💻", "⌨️", "🖥️", "🖨️", "🖱️",
        "🖲️", "🕹️", "🗜️", "💽", "💾", "💿", "📀", "📼",
        "📷", "📸", "📹", "🎥", "📽️", "🎞️", "📞", "☎️",
        "📟", "📠", "📺", "📻", "🎙️", "🎚️", "🎛️", "🧭",
        "⏱️", "⏲️", "⏰", "🕰️", "⌛", "⏳", "📡", "🔋",
        "🪫", "🔌", "💡", "🔦", "🕯️", "🪔", "🧯", "🛢️",
        "💸", "💵", "💴", "💶", "💷", "🪙", "💰", "💳",
        "💎", "⚖️", "🪜", "🧰", "🔧", "🔨", "⚒️", "🛠️",
        "⛏️", "🪚", "🔩", "⚙️", "🪤", "🧱", "⛓️", "🧲",
        "🔫", "💣", "🧨", "🪓", "🔪", "🗡️", "⚔️", "🛡️",
        "🚬", "⚰️", "🪦", "⚱️", "🏺", "🔮", "📿", "🧿",
        "💈", "⚗️", "🔭", "🔬", "🕳️", "🩹", "🩺", "💊",
        "💉", "🩸", "🧬", "🦠", "🧫", "🧪", "🌡️", "🧹",
        "🪠", "🧺", "🧻", "🚽", "🚰", "🚿", "🛁", "🛀",
        "🧼", "🪥", "🪒", "🧽", "🪣", "🧴", "🛎️", "🔑",
        "🗝️", "🚪", "🪑", "🛋️", "🛏️", "🧸", "🪆", "🖼️",
        "🪞", "🪟", "🛍️", "🛒", "🎁", "🎈", "🎏", "🎀",
        "🪄", "🪅", "🎊", "🎉", "🎎", "🏮", "🎐", "🧧",
        "✉️", "📩", "📨", "📧", "💌", "📥", "📤", "📦",
        "🏷️", "🪧", "📪", "📫", "📬", "📭", "📮", "📯",
        "📜", "📃", "📄", "📑", "🧾", "📊", "📈", "📉",
        "🗒️", "🗓️", "📆", "📅", "🗑️", "📇", "🗃️", "🗳️",
        "🗄️", "📋", "📁", "📂", "🗂️", "🗞️", "📰", "📓",
        "📔", "📒", "📕", "📗", "📘", "📙", "📚", "📖",
        "🔖", "🧷", "🔗", "📎", "🖇️", "📐", "📏", "🧮",
        "📌", "📍", "✂️", "🖊️", "🖋️", "✒️", "🖌️", "🖍️",
        "📝", "✏️", "🔍", "🔎", "🔏", "🔐", "🔒", "🔓",
    ),
    R.string.listen_together_emoji_symbols to listOf(
        "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
        "🤎", "💔", "❣️", "💕", "💞", "💓", "💗", "💖",
        "💘", "💝", "💟", "☮️", "✝️", "☪️", "🕉️", "☸️",
        "✡️", "🔯", "🕎", "☯️", "☦️", "🛐", "⛎", "♈",
        "♉", "♊", "♋", "♌", "♍", "♎", "♏", "♐",
        "♑", "♒", "♓", "🆔", "⚛️", "🉑", "☢️", "☣️",
        "📴", "📳", "🈶", "🈚", "🈸", "🈺", "🈷️", "✴️",
        "🆚", "💮", "🉐", "㊙️", "㊗️", "🈴", "🈵", "🈹",
        "🈲", "🅰️", "🅱️", "🆎", "🆑", "🅾️", "🆘", "❌",
        "⭕", "🛑", "⛔", "📛", "🚫", "💯", "💢", "♨️",
        "🚷", "🚯", "🚳", "🚱", "🔞", "📵", "🚭", "❗",
        "❕", "❓", "❔", "‼️", "⁉️", "🔅", "🔆", "〽️",
        "⚠️", "🚸", "🔱", "⚜️", "🔰", "♻️", "✅", "🈯",
        "💹", "❇️", "✳️", "❎", "🌐", "💠", "Ⓜ️", "🌀",
        "💤", "🏧", "🚾", "♿", "🅿️", "🛗", "🈳", "🈂️",
        "🛂", "🛃", "🛄", "🛅", "🚹", "🚺", "🚼", "⚧️",
        "🚻", "🚮", "🎦", "📶", "🈁", "🔣", "ℹ️", "🔤",
        "🔡", "🔠", "🆖", "🆗", "🆙", "🆒", "🆕", "🆓",
        "0️⃣", "1️⃣", "2️⃣", "3️⃣", "4️⃣", "5️⃣", "6️⃣", "7️⃣",
        "8️⃣", "9️⃣", "🔟", "🔢", "#️⃣", "*️⃣", "⏏️", "▶️",
        "⏸️", "⏯️", "⏹️", "⏺️", "⏭️", "⏮️", "⏩", "⏪",
        "⏫", "⏬", "◀️", "🔼", "🔽", "➡️", "⬅️", "⬆️",
        "⬇️", "↗️", "↘️", "↙️", "↖️", "↕️", "↔️", "↪️",
        "↩️", "⤴️", "⤵️", "🔀", "🔁", "🔂", "🔄", "🔃",
        "🎵", "🎶", "➕", "➖", "➗", "✖️", "♾️", "💲",
        "💱", "™️", "©️", "®️", "👁️‍🗨️", "🔚", "🔙", "🔛",
        "🔝", "🔜", "〰️", "➰", "➿", "✔️", "☑️", "🔘",
        "🔴", "🟠", "🟡", "🟢", "🔵", "🟣", "⚫", "⚪",
        "🟤", "🔺", "🔻", "🔸", "🔹", "🔶", "🔷", "🔳",
        "🔲", "▪️", "▫️", "◾", "◽", "◼️", "◻️", "🟥",
        "🟧", "🟨", "🟩", "🟦", "🟪", "⬛", "⬜", "🟫",
        "🔈", "🔇", "🔉", "🔊", "🔔", "🔕", "📣", "📢",
        "💬", "💭", "🗯️", "♠️", "♣️", "♥️", "♦️", "🃏",
        "🀄", "🕐", "🕑", "🕒", "🕓", "🕔", "🕕", "🕖",
        "🕗", "🕘", "🕙", "🕚", "🕛", "🕜", "🕝", "🕞",
        "🕟", "🕠", "🕡", "🕢", "🕣", "🕤", "🕥",
    ),
    R.string.listen_together_emoji_flags to listOf(
        "🏁", "🚩", "🎌", "🏴", "🏳️", "🏳️‍🌈", "🏳️‍⚧️", "🏴‍☠️",
        "🇦🇨", "🇦🇩", "🇦🇪", "🇦🇫", "🇦🇬", "🇦🇮", "🇦🇱", "🇦🇲",
        "🇦🇴", "🇦🇶", "🇦🇷", "🇦🇸", "🇦🇹", "🇦🇺", "🇦🇼", "🇦🇽",
        "🇦🇿", "🇧🇦", "🇧🇧", "🇧🇩", "🇧🇪", "🇧🇫", "🇧🇬", "🇧🇭",
        "🇧🇮", "🇧🇯", "🇧🇱", "🇧🇲", "🇧🇳", "🇧🇴", "🇧🇶", "🇧🇷",
        "🇧🇸", "🇧🇹", "🇧🇻", "🇧🇼", "🇧🇾", "🇧🇿", "🇨🇦", "🇨🇨",
        "🇨🇩", "🇨🇫", "🇨🇬", "🇨🇭", "🇨🇮", "🇨🇰", "🇨🇱", "🇨🇲",
        "🇨🇳", "🇨🇴", "🇨🇵", "🇨🇷", "🇨🇺", "🇨🇻", "🇨🇼", "🇨🇽",
        "🇨🇾", "🇨🇿", "🇩🇪", "🇩🇬", "🇩🇯", "🇩🇰", "🇩🇲", "🇩🇴",
        "🇩🇿", "🇪🇦", "🇪🇨", "🇪🇪", "🇪🇬", "🇪🇭", "🇪🇷", "🇪🇸",
        "🇪🇹", "🇪🇺", "🇫🇮", "🇫🇯", "🇫🇰", "🇫🇲", "🇫🇴", "🇫🇷",
        "🇬🇦", "🇬🇧", "🇬🇩", "🇬🇪", "🇬🇫", "🇬🇬", "🇬🇭", "🇬🇮",
        "🇬🇱", "🇬🇲", "🇬🇳", "🇬🇵", "🇬🇶", "🇬🇷", "🇬🇸", "🇬🇹",
        "🇬🇺", "🇬🇼", "🇬🇾", "🇭🇰", "🇭🇲", "🇭🇳", "🇭🇷", "🇭🇹",
        "🇭🇺", "🇮🇨", "🇮🇩", "🇮🇪", "🇮🇱", "🇮🇲", "🇮🇳", "🇮🇴",
        "🇮🇶", "🇮🇷", "🇮🇸", "🇮🇹", "🇯🇪", "🇯🇲", "🇯🇴", "🇯🇵",
        "🇰🇪", "🇰🇬", "🇰🇭", "🇰🇮", "🇰🇲", "🇰🇳", "🇰🇵", "🇰🇷",
        "🇰🇼", "🇰🇾", "🇰🇿", "🇱🇦", "🇱🇧", "🇱🇨", "🇱🇮", "🇱🇰",
        "🇱🇷", "🇱🇸", "🇱🇹", "🇱🇺", "🇱🇻", "🇱🇾", "🇲🇦", "🇲🇨",
        "🇲🇩", "🇲🇪", "🇲🇫", "🇲🇬", "🇲🇭", "🇲🇰", "🇲🇱", "🇲🇲",
        "🇲🇳", "🇲🇴", "🇲🇵", "🇲🇶", "🇲🇷", "🇲🇸", "🇲🇹", "🇲🇺",
        "🇲🇻", "🇲🇼", "🇲🇽", "🇲🇾", "🇲🇿", "🇳🇦", "🇳🇨", "🇳🇪",
        "🇳🇫", "🇳🇬", "🇳🇮", "🇳🇱", "🇳🇴", "🇳🇵", "🇳🇷", "🇳🇺",
        "🇳🇿", "🇴🇲", "🇵🇦", "🇵🇪", "🇵🇫", "🇵🇬", "🇵🇭", "🇵🇰",
        "🇵🇱", "🇵🇲", "🇵🇳", "🇵🇷", "🇵🇸", "🇵🇹", "🇵🇼", "🇵🇾",
        "🇶🇦", "🇷🇪", "🇷🇴", "🇷🇸", "🇷🇺", "🇷🇼", "🇸🇦", "🇸🇧",
        "🇸🇨", "🇸🇩", "🇸🇪", "🇸🇬", "🇸🇭", "🇸🇮", "🇸🇯", "🇸🇰",
        "🇸🇱", "🇸🇲", "🇸🇳", "🇸🇴", "🇸🇷", "🇸🇸", "🇸🇹", "🇸🇻",
        "🇸🇽", "🇸🇾", "🇸🇿", "🇹🇦", "🇹🇨", "🇹🇩", "🇹🇫", "🇹🇬",
        "🇹🇭", "🇹🇯", "🇹🇰", "🇹🇱", "🇹🇲", "🇹🇳", "🇹🇴", "🇹🇷",
        "🇹🇹", "🇹🇻", "🇹🇼", "🇹🇿", "🇺🇦", "🇺🇬", "🇺🇲", "🇺🇳",
        "🇺🇸", "🇺🇾", "🇺🇿", "🇻🇦", "🇻🇨", "🇻🇪", "🇻🇬", "🇻🇮",
        "🇻🇳", "🇻🇺", "🇼🇫", "🇼🇸", "🇽🇰", "🇾🇪", "🇾🇹", "🇿🇦",
        "🇿🇲", "🇿🇼", "🏴󠁧󠁢󠁥󠁮󠁧󠁿", "🏴󠁧󠁢󠁳󠁣󠁴󠁿", "🏴󠁧󠁢󠁷󠁬󠁳󠁿",
    ),
)

/** Categorised emoji and kaomoji picker under the room composer. */
@Composable
private fun PartyEmojiPanel(onEmoji: (String) -> Unit) {
    var tab by remember { mutableStateOf(0) }
    var category by remember { mutableStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.listen_together_emoji),
        stringResource(R.string.listen_together_kaomoji),
    )
    Column(
        Modifier.fillMaxWidth().height(248.dp)
            .padding(horizontal = ROW_INSET, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tabs.forEachIndexed { index, label ->
                Box(
                    Modifier.clip(RoundedCornerShape(percent = 50))
                        .background(
                            if (tab == index) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                Color.Transparent
                            },
                        )
                        .clickable { tab = index }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (tab == index) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (tab == 1) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(PARTY_KAOMOJI.chunked(2)) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { kaomoji ->
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .clickable { onEmoji(kaomoji) }
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(kaomoji, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PARTY_EMOJI_CATEGORIES.forEachIndexed { index, (labelRes, _) ->
                    Box(
                        Modifier.clip(RoundedCornerShape(percent = 50))
                            .background(
                                if (category == index) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    Color.Transparent
                                },
                            )
                            .clickable { category = index }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (category == index) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(PARTY_EMOJI_CATEGORIES[category].second.chunked(8)) { row ->
                    Row {
                        row.forEach { emoji ->
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .clickable { onEmoji(emoji) }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    emoji,
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontSize = 26.sp,
                                    ),
                                )
                            }
                        }
                        repeat(8 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
