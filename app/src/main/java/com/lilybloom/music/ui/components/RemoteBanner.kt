package com.lilybloom.music.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.remoteconfig.RemoteConfig
import com.lilybloom.music.data.remoteconfig.RemoteInboxNotice

/** Remote announcement, banner or event notice, dismissible per id. */
@Composable
fun RemoteBannerHost(modifier: Modifier = Modifier, enabled: Boolean = true) {
    val state by RemoteConfig.state.collectAsStateWithLifecycle()
    if (!enabled) return
    val notice = state.visibleNotice ?: return
    val context = LocalContext.current
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .shadow(12.dp, shape, clip = false)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
                .border(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), shape)
                .clickable(enabled = notice.url.isNotBlank()) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(notice.url)))
                    }
                }
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                if (notice.title.isNotBlank()) {
                    Text(
                        text = notice.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (notice.body.isNotBlank()) {
                    Text(
                        text = notice.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { RemoteConfig.dismiss(notice.id) }
                    .padding(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Bell beside the profile, with a red unread badge. */
@Composable
fun NotificationBellButton(modifier: Modifier = Modifier) {
    val state by RemoteConfig.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<RemoteInboxNotice?>(null) }
    val context = LocalContext.current
    Box(modifier = modifier) {
        androidx.compose.material3.IconButton(onClick = {
            open = true
            RemoteConfig.markInboxRead()
        }) {
            Icon(
                imageVector = Icons.Rounded.Notifications,
                contentDescription = androidx.compose.ui.res.stringResource(
                    com.lilybloom.music.R.string.notifications_title,
                ),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (state.unreadInboxCount > 0) {
            Box(
                Modifier.align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Red)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = state.unreadInboxCount.coerceAtMost(99).toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }
    }
    if (open) {
        IosAlertPopup(onDismiss = { open = false }, widthFraction = 0.86f) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 19.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = androidx.compose.ui.res.stringResource(
                        com.lilybloom.music.R.string.notifications_title,
                    ),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.W600,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                if (state.inbox.isEmpty()) {
                    Text(
                        text = androidx.compose.ui.res.stringResource(
                            com.lilybloom.music.R.string.notifications_empty,
                        ),
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 14.dp)
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        state.inbox.forEach { item ->
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant
                                            .copy(alpha = 0.92f),
                                    )
                                    .clickable { selected = item }
                                    .padding(14.dp),
                            ) {
                                if (item.notice.title.isNotBlank()) {
                                    Text(
                                        item.notice.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (item.notice.body.isNotBlank()) {
                                    Text(
                                        item.notice.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                            .copy(alpha = 0.85f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Box(Modifier.padding(4.dp))
                        }
                    }
                }
            }
            AlertRule()
            AlertAction(
                label = androidx.compose.ui.res.stringResource(
                    com.lilybloom.music.R.string.close,
                ),
                emphasised = false,
                onClick = { open = false },
            )
        }
    }
    selected?.let { item ->
        IosAlertPopup(onDismiss = { selected = null }) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 19.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (item.notice.title.isNotBlank()) {
                    Text(
                        text = item.notice.title,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.W600,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
                if (item.notice.body.isNotBlank()) {
                    Box(
                        Modifier.padding(top = 8.dp).heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = item.notice.body,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            if (item.notice.url.startsWith("https://") ||
                item.notice.url.startsWith("http://")
            ) {
                AlertRule()
                AlertAction(
                    label = androidx.compose.ui.res.stringResource(
                        com.lilybloom.music.R.string.open,
                    ),
                    emphasised = true,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(item.notice.url)),
                            )
                        }
                        selected = null
                    },
                )
            }
            AlertRule()
            AlertAction(
                label = androidx.compose.ui.res.stringResource(
                    com.lilybloom.music.R.string.close,
                ),
                emphasised = false,
                onClick = { selected = null },
            )
        }
    }
}
