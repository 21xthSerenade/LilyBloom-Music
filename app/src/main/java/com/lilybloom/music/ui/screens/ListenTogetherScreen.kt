package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.IosAlertDialog
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.QrScanner
import com.lilybloom.music.ui.icons.SfIcons
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.lilybloom.music.ui.components.IosBottomSheetDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.data.listentogether.JamInviteLink
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.ServerUrlError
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

/** Listen together: one party room with a server-set member limit, one code, shared playback and chat. */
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
    var overlayGeneration by remember { mutableIntStateOf(0) }

    fun closeSheet() {
        overlayGeneration++
        sheet = null
        failure = null
        busy = false
    }

    var sheetDismiss by remember { mutableStateOf<((() -> Unit) -> Unit)?>(null) }

    /** Hands the create sheet over to the invite sheet, with the party page visible in between. */
    val showInviteAfterCreate: () -> Unit = {
        val createdCode = ListenTogether.state.value.code
        val generation = overlayGeneration
        val dismiss = sheetDismiss
        val openInvite = {
            scope.launch {
                delay(INVITE_SHEET_DELAY_MS)
                val current = ListenTogether.state.value
                if (
                    generation == overlayGeneration &&
                    sheet == null &&
                    pendingServerSwitchInvite == null &&
                    current.inParty &&
                    createdCode != null &&
                    current.code.equals(createdCode, ignoreCase = true)
                ) {
                    sheet = PartySheet.Invite
                }
            }
        }
        if (dismiss == null) {
            sheet = null
            openInvite()
        } else {
            dismiss { openInvite() }
        }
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
        val generation = overlayGeneration
        busy = true
        failure = null
        scope.launch {
            val result = ListenTogether.previewParty(previewCode, previewServer)
            if (generation == overlayGeneration && pendingServerSwitchInvite == null) {
                result
                    .onSuccess { sheet = PartySheet.Confirm(it, previewServer) }
                    .onFailure { failure = it.message }
                busy = false
            }
        }
    }

    /** A scanned invite follows the same server-switch guard as a tapped link. */
    val handleScannedInvite: (String) -> Unit = { raw ->
        val parsed = JamInviteLink.parseInvite(raw)
        if (parsed == null) {
            failure = context.getString(R.string.song_guess_invalid_link)
        } else {
            val activeServer = (ListenTogether.activePartyServerBase()
                ?: ListenTogether.effectiveIdleServerBase()).trim().trimEnd('/')
            val targetServer = parsed.serverUrl?.trim()?.trimEnd('/')
            when {
                state.code.equals(parsed.code, ignoreCase = true) -> {
                    sheet = null
                    failure = null
                }
                !targetServer.isNullOrBlank() &&
                    !targetServer.equals(activeServer, ignoreCase = true) -> {
                    sheet = null
                    pendingServerSwitchInvite = parsed.code to targetServer
                }
                targetServer.isNullOrBlank() && customServer.isNotBlank() -> {
                    sheet = null
                    pendingServerSwitchInvite = parsed.code to ""
                }
                else -> openPartyPreview(parsed.code, targetServer)
            }
        }
    }

    LaunchedEffect(Unit) { ListenTogether.ensureConnected() }
    DisposableEffect(Unit) {
        ListenTogether.setScreenActive(true)
        onDispose {
            ListenTogether.setScreenActive(false)
        }
    }

    LaunchedEffect(state.inParty, state.code) {
        if (sheet == PartySheet.Invite && (!state.inParty || state.code.isNullOrBlank())) {
            closeSheet()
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

    pendingServerSwitchInvite?.takeIf { sheet == null }?.let { (codeToJoin, serverToSet) ->
        val isSwitchToOfficial = serverToSet.isBlank()
        IosAlertDialog(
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
        if (open == PartySheet.Invite && state.inParty && !state.code.isNullOrBlank()) {
            IosBottomSheetDialog(
                onDismiss = { closeSheet() },
                containerColor = MaterialTheme.colorScheme.background,
            ) { dismiss ->
                SideEffect { sheetDismiss = dismiss }
                InviteSheet(
                    code = state.code.orEmpty(),
                    link = inviteLinkFor(state.code.orEmpty()),
                    onShareLink = { dismiss { shareInvite() } },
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
        } else if (open != PartySheet.Invite) {
            // Create/join are centered popup windows, above the mini
            // player and bottom bar, on the opaque frosted popup card.
            // The custom-server editor is mounted elsewhere and is
            // deliberately not part of this change.
            SideEffect { sheetDismiss = null }
            IosAlertPopup(
                onDismiss = { closeSheet() },
                widthFraction = 0.92f,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 320f),
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 24.dp),
                ) {
                    AnimatedContent(
                        targetState = open,
                        transitionSpec = {
                            (fadeIn(tween(220)) + scaleIn(initialScale = 0.97f, animationSpec = tween(220)))
                                .togetherWith(fadeOut(tween(160)))
                        },
                        label = "partyPopupSheet",
                    ) { current ->
                    when (current) {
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
                                val generation = overlayGeneration
                                busy = true
                                failure = null
                                scope.launch {
                                    val problem = ListenTogether.createParty(nickname)
                                        .exceptionOrNull()?.message
                                    if (generation == overlayGeneration && sheet == PartySheet.Create) {
                                        failure = problem
                                        busy = false
                                        if (problem == null) showInviteAfterCreate()
                                    }
                                }
                            },
                        )

                        PartySheet.JoinCode -> JoinPartySheet(
                            code = codeInput,
                            onCodeChange = { typed ->
                                codeInput = typed.filter(Char::isLetterOrDigit)
                                    .uppercase(java.util.Locale.ROOT)
                                    .take(ListenTogether.CODE_LENGTH)
                                failure = null
                            },
                            busy = busy,
                            enabled = signedIn && ListenTogether.hasServer,
                            error = failure,
                            onSubmit = { openPartyPreview(codeInput, null) },
                            onScanQr = {
                                failure = null
                                sheet = PartySheet.ScanQr
                            },
                        )

                        PartySheet.ScanQr -> Column(
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                        ) {
                            SheetHeader(
                                title = stringResource(R.string.listen_together_scan_qr),
                                subtitle = stringResource(R.string.listen_together_scan_qr_join_subtitle),
                            )
                            Spacer(Modifier.height(18.dp))
                            QrScanner(
                                onScanned = handleScannedInvite,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                            SheetError(failure)
                            Spacer(Modifier.height(8.dp))
                            TextButton(
                                onClick = {
                                    failure = null
                                    sheet = PartySheet.JoinCode
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.listen_together_join_existing),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        is PartySheet.Confirm -> JoinConfirmSheet(
                            preview = current.preview,
                            avatarUrl = ListenTogether.myAvatarUrl(),
                            nickname = nickname,
                            onNicknameChange = {
                                nickname = it.take(80)
                                ListenTogether.setNickname(nickname)
                            },
                            busy = busy,
                            error = failure,
                            onDismiss = { closeSheet() },
                            onJoin = {
                                val generation = overlayGeneration
                                busy = true
                                failure = null
                                scope.launch {
                                    val problem = if (current.server != null || state.inParty) {
                                        val target = ListenTogether.resolveSwitchTarget(current.server, customServer)
                                        when (
                                            val switched = ListenTogether.switchPartyWithRecovery(
                                                target,
                                                current.preview.code,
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
                                        ListenTogether.joinParty(current.preview.code, nickname)
                                            .exceptionOrNull()?.message
                                    }
                                    if (generation == overlayGeneration && sheet is PartySheet.Confirm) {
                                        failure = problem
                                        busy = false
                                        if (problem == null) {
                                            codeInput = ""
                                            sheet = null
                                        }
                                    }
                                }
                            },
                        )

                        PartySheet.Invite -> Unit
                    }
                    }
                }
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
            onLeave = { closeSheet(); scope.launch { ListenTogether.leaveParty() } },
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

/** How long the newly made party sits on screen before the invite rises over it. */
private const val INVITE_SHEET_DELAY_MS = 1_000L
