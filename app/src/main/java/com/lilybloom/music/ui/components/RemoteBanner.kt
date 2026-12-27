package com.lilybloom.music.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.remoteconfig.RemoteConfig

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
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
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
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { open = false },
            title = {
                Text(androidx.compose.ui.res.stringResource(
                    com.lilybloom.music.R.string.notifications_title,
                ))
            },
            text = {
                if (state.inbox.isEmpty()) {
                    Text(androidx.compose.ui.res.stringResource(
                        com.lilybloom.music.R.string.notifications_empty,
                    ))
                } else {
                    Column(
                        Modifier.fillMaxWidth()
                            .androidx.compose.foundation.verticalScroll(
                                androidx.compose.foundation.rememberScrollState(),
                            ),
                    ) {
                        state.inbox.forEach { item ->
                            val context = LocalContext.current
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                    .clickable(enabled = item.notice.url.isNotBlank()) {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(item.notice.url)),
                                            )
                                        }
                                    }
                                    .padding(14.dp),
                            ) {
                                if (item.notice.title.isNotBlank()) {
                                    Text(
                                        item.notice.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                if (item.notice.body.isNotBlank()) {
                                    Text(
                                        item.notice.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Box(Modifier.padding(4.dp))
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { open = false }) {
                    Text(androidx.compose.ui.res.stringResource(com.lilybloom.music.R.string.close))
                }
            },
        )
    }
}
