package com.lilybloom.music.lockscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.iosMenuColors
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.ui.icons.SfIcons

/** A missing permission, explained in the app's own material. */
@Composable
internal fun AmbientPermissionPopup(
    blocked: AmbientFullScreen.Blocked,
    fullScreenGranted: Boolean,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val alertsGranted = blocked == AmbientFullScreen.Blocked.NONE ||
        blocked == AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
    val stepsDone = listOf(
        alertsGranted,
        fullScreenGranted,
    )
    val currentStep = stepsDone.indexOfFirst { !it }
    val allDone = currentStep < 0
    val colors = iosMenuColors()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .iosMenuPanel(colors = colors)
                .padding(horizontal = 24.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(
                        if (dark) Color.White.copy(alpha = 0.10f)
                        else Color.Black.copy(alpha = 0.06f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SfIcons.Lock,
                    contentDescription = null,
                    tint = colors.label,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(
                    if (allDone) {
                        R.string.ambient_guide_done_title
                    } else {
                        R.string.ambient_blocked_title
                    },
                ),
                color = colors.label,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    if (allDone) {
                        R.string.ambient_guide_done_body
                    } else {
                        R.string.ambient_blocked_body
                    },
                ),
                color = colors.secondaryLabel,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
            )
            if (!allDone) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(
                        R.string.ambient_guide_step_of,
                        currentStep + 1,
                        stepsDone.size,
                    ),
                    color = colors.secondaryLabel,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
            AmbientGuideStep(
                text = if (
                    blocked == AmbientFullScreen.Blocked.NONE ||
                    blocked == AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED
                ) {
                    stringResource(R.string.ambient_alerts_title) +
                        ": " + stringResource(R.string.ambient_step_ready)
                } else {
                    stringResource(
                        when (blocked) {
                            AmbientFullScreen.Blocked.NOTIFICATIONS_OFF ->
                                R.string.ambient_step_notifications_off
                            AmbientFullScreen.Blocked.CHANNEL_BLOCKED ->
                                R.string.ambient_step_channel_blocked
                            AmbientFullScreen.Blocked.CHANNEL_TOO_QUIET ->
                                R.string.ambient_step_channel_quiet
                            AmbientFullScreen.Blocked.CHANNEL_MISSING ->
                                R.string.ambient_step_channel_missing
                            else -> R.string.ambient_alerts_body
                        },
                    )
                },
                done = blocked == AmbientFullScreen.Blocked.NONE ||
                    blocked == AmbientFullScreen.Blocked.FULL_SCREEN_NOT_ALLOWED,
                colors = colors,
            )
            Spacer(Modifier.height(10.dp))
            AmbientGuideStep(
                text = if (fullScreenGranted) {
                    stringResource(R.string.ambient_fullscreen_title) +
                        ": " + stringResource(R.string.ambient_step_ready)
                } else {
                    stringResource(R.string.ambient_step_fullscreen)
                },
                done = fullScreenGranted,
                colors = colors,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(AmbientFullScreen.oemGuidanceRes()),
                color = colors.secondaryLabel,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(22.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(if (dark) Color.White else Color(0xFF111318))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenSettings,
                    )
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (allDone) {
                            R.string.done
                        } else {
                            R.string.ambient_guide_continue
                        },
                    ),
                    color = if (dark) Color.Black else Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (!allDone) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        )
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.later),
                        color = colors.secondaryLabel,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/** One guide step: a filled dot when done, a ring while it blocks. */
@Composable
private fun AmbientGuideStep(
    text: String,
    done: Boolean,
    colors: com.lilybloom.music.ui.components.IosMenuColors,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(10.dp)
                .clip(CircleShape)
                .background(
                    if (done) {
                        colors.label
                    } else {
                        colors.secondaryLabel.copy(alpha = 0.35f)
                    },
                ),
        )
        Spacer(Modifier.size(12.dp))
        Text(
            text = text,
            color = if (done) colors.secondaryLabel else colors.label,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f),
        )
    }
}
