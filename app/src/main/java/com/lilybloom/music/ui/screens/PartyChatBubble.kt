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
internal fun PartyActivityLine(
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
internal fun PartyChatBubble(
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
internal fun Spinner(modifier: Modifier = Modifier.size(18.dp)) {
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
