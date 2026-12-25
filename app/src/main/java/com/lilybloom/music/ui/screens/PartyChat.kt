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
            // Let the menu popup hand window focus back first.
            kotlinx.coroutines.delay(160L)
            focusComposer()
        }
    }
    val pinnedMessage = messages.firstOrNull { it.id == pinnedMessageId && !it.deleted }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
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


    val lastEntryKey = entries.lastOrNull()?.key
    LaunchedEffect(lastEntryKey) {
        if (lastEntryKey != null) listState.animateScrollToItem(0)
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
                                val revIndex = entries.lastIndex - index
                                val distance = revIndex - listState.firstVisibleItemIndex
                                if (distance > 8 || distance < -8) {
                                    listState.scrollToItem((revIndex - 4).coerceAtLeast(0))
                                }
                                listState.animateScrollToItem(revIndex)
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
                    reverseLayout = true,
                ) {
                    items(entries.asReversed(), key = { it.key }) { entry ->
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
