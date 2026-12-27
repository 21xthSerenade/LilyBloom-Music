package com.lilybloom.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.VideoQualityMode
import com.lilybloom.music.ui.screens.localizedLabel

/** One-time prompt gate: first metered play, before any explicit choice. */
internal fun shouldShowVideoQualityPrompt(
    chosen: Boolean,
    onboardingComplete: Boolean,
    metered: Boolean?,
    isPlaying: Boolean,
    hasSong: Boolean,
    updateDialogShown: Boolean,
): Boolean = !chosen && onboardingComplete && metered == true &&
    isPlaying && hasSong && !updateDialogShown

private val PROMPT_OPTIONS = listOf(
    VideoQualityMode.OFF,
    VideoQualityMode.DATA_SAVER,
    VideoQualityMode.MEDIUM,
    VideoQualityMode.HIGH,
)

@Composable
private fun VideoQualityMode.promptDetail(): String = stringResource(
    when (this) {
        VideoQualityMode.OFF -> R.string.video_quality_prompt_off_detail
        VideoQualityMode.DATA_SAVER -> R.string.video_quality_prompt_data_saver_detail
        VideoQualityMode.MEDIUM -> R.string.video_quality_prompt_medium_detail
        VideoQualityMode.HIGH -> R.string.video_quality_prompt_high_detail
    },
)

/**
 * Updater-style dark card for the one-time metered Video choice, in its
 * own dialog window so it centres over whichever screen is active:
 * Home, Search, Library, the mini player, or the full player sheet,
 * which lives in a separate window above the root. Playback is
 * untouched, and either button dismisses the prompt permanently.
 */
@Composable
fun VideoQualityPromptDialog(
    current: VideoQualityMode,
    onSetUpNow: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(ALERT_CORNER)
    val cardColor = Color(0xFF1C1C1E)

    Dialog(
        onDismissRequest = onLater,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(SCRIM_COLOR)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onLater,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides Color.White,
        ) {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color.White,
                    onSurface = Color.White,
                    surface = cardColor,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 24.dp, vertical = 16.dp)
                        // Short landscape windows and large fonts scroll
                        // the explanation instead of clipping the actions.
                        .heightIn(max = (maxHeight - 32.dp).coerceAtLeast(0.dp))
                        .widthIn(max = 320.dp)
                        .fillMaxWidth()
                        .clip(shape)
                        .background(cardColor.copy(alpha = 0.96f))
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() },
                            onClick = {},
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 19.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.video_quality_prompt_title),
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 20.sp,
                                lineHeight = 24.sp,
                                fontWeight = FontWeight.W700,
                            ),
                            color = Color.White,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = stringResource(R.string.video_quality_prompt_subtitle),
                            modifier = Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                            ),
                            color = Color.White.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center,
                        )
                        AlertRule(modifier = Modifier.padding(top = 14.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        ) {
                            PROMPT_OPTIONS.forEach { option ->
                                val isCurrent = option == current
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isCurrent) {
                                                Color.White.copy(alpha = 0.09f)
                                            } else {
                                                Color.Transparent
                                            },
                                        )
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                ) {
                                    Text(
                                        text = option.localizedLabel(),
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 16.sp,
                                            lineHeight = 20.sp,
                                            fontWeight = FontWeight.W600,
                                        ),
                                        color = Color.White,
                                    )
                                    Text(
                                        text = option.promptDetail(),
                                        modifier = Modifier.padding(top = 2.dp),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 12.5.sp,
                                            lineHeight = 16.sp,
                                        ),
                                        color = Color.White.copy(alpha = 0.62f),
                                    )
                                }
                            }
                        }
                    }
                    AlertRule()
                    AlertAction(
                        label = stringResource(R.string.video_quality_prompt_set_now),
                        emphasised = true,
                        onClick = onSetUpNow,
                    )
                    AlertRule()
                    AlertAction(
                        label = stringResource(R.string.video_quality_prompt_later),
                        emphasised = false,
                        onClick = onLater,
                    )
                }
            }
        }
    }
    }
}
