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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.iosMenuColors
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.screens.RowDivider
import com.lilybloom.music.ui.screens.SettingsGroup
import com.lilybloom.music.ui.screens.SettingsRow
import com.lilybloom.music.widget.MediaWidget
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.lilybloom.music.ui.components.AlertAction
import com.lilybloom.music.ui.components.AlertRule
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.LyricFontPickerPopup
import com.lilybloom.music.ui.fonts.builtInFontFamily
import com.lilybloom.music.ui.screens.SegmentedControl
import com.lilybloom.music.ui.screens.SettingsSubRow
import kotlin.math.roundToInt

/** The ambient screen in miniature, drawn from the style being edited. */
@Composable
internal fun AmbientPreview(style: AmbientStyle) {
    val context = LocalContext.current
    val textColor = Color(style.textColorArgb)
    val accent = Color(style.accentColorArgb)
    val fontFamily = remember(style.fontChoice, style.fontImportedPath) {
        if (style.fontChoice == ImportedFonts.CHOICE_IMPORTED) {
            ImportedFonts.fontFamilyFor(style.fontImportedPath)
        } else {
            val font = BuiltInLyricFonts.firstOrNull { it.id == style.fontChoice }
                ?: BuiltInLyricFonts.first()
            builtInFontFamily(context, font)
        }
    }
    val clockFamily = remember(style.clockFontChoice) {
        val font = BuiltInLyricFonts.firstOrNull {
            it.id == style.clockFontChoice
        } ?: BuiltInLyricFonts.first()
        builtInFontFamily(context, font)
    }
    val now = remember(style) { java.util.Date() }
    val clockText = remember(style, now) {
        AmbientStyleRender.clockText(context, style, now)
    }
    val dateText = remember(style, now) {
        AmbientStyleRender.dateText(style, now)
    }
    // One sample language in every slot, never a mixed window.
    val sampleLine = stringResource(R.string.dynamic_island_preview_lyric)
    val sampleLines = List(7) { sampleLine }
    val centre = style.lineCount / 2
    val lyricScale = style.scale(style.lyricSizePercent)
    val glassModifier = if (style.glassEnabled) {
        Modifier
            .clip(
                RoundedCornerShape(
                    (24f * style.scale(style.glassCornerPercent)).dp,
                ),
            )
            .background(
                // Dark fill like the ambient screen's glass: a white
                // wash left white text unreadable over bright art.
                Color.Black.copy(
                    alpha = (0.30f * style.scale(style.glassOpacityPercent))
                        .coerceIn(0.12f, 0.55f),
                ),
            )
            .border(
                1.dp,
                Color.White.copy(alpha = 0.28f),
                RoundedCornerShape(
                    (24f * style.scale(style.glassCornerPercent)).dp,
                ),
            )
            .padding(horizontal = 16.dp, vertical = 10.dp)
    } else {
        Modifier
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(
                when (style.backgroundStyle) {
                    AmbientBackgroundStyle.SOLID,
                    AmbientBackgroundStyle.CARD -> Brush.verticalGradient(
                        listOf(
                            Color(style.backgroundColorArgb),
                            Color(style.backgroundColorArgb),
                        ),
                    )
                    AmbientBackgroundStyle.MONO -> Brush.verticalGradient(
                        listOf(Color(0xFF3A3F47), Color(0xFF101114)),
                    )
                    AmbientBackgroundStyle.DIM -> Brush.verticalGradient(
                        listOf(Color(0xFF2A2440), Color(0xFF0B0D14)),
                    )
                    AmbientBackgroundStyle.BLUR -> Brush.verticalGradient(
                        listOf(Color(0xFF3A4258), Color(0xFF14161D)),
                    )
                    else -> Brush.verticalGradient(
                        AmbientGradients.require(style.gradientId)
                            .colors.map { Color(it) },
                    )
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = (22f * style.scale(style.edgePaddingPercent)).dp,
                    vertical = 20.dp,
                ),
            horizontalAlignment = when (style.clockAlign) {
                AmbientAlign.START -> Alignment.Start
                AmbientAlign.CENTER -> Alignment.CenterHorizontally
                AmbientAlign.END -> Alignment.End
            },
        ) {
            Column(modifier = glassModifier) {
                val clockLine: @Composable () -> Unit = {
                    if (style.showClock) {
                        Text(
                            text = clockText,
                            color = Color(style.resolvedClockColorArgb()),
                            fontFamily = clockFamily,
                            fontSize = (40f * style.scale(style.clockSizePercent) *
                                if (style.clockStyle ==
                                    AmbientClockStyle.STACKED
                                ) {
                                    0.82f
                                } else {
                                    1f
                                }).sp,
                            fontWeight = ambientFontWeight(style.clockWeight),
                            textAlign = ambientTextAlign(style.clockAlign),
                            lineHeight = 42.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                val dateLine: @Composable () -> Unit = {
                    if (style.showDate) {
                        Text(
                            text = dateText,
                            color = textColor.copy(alpha = 0.9f),
                            fontSize = (12f * style.scale(style.dateSizePercent)).sp,
                            textAlign = ambientTextAlign(style.clockAlign),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (style.dateAboveClock) {
                    dateLine()
                    clockLine()
                } else {
                    clockLine()
                    dateLine()
                }
            }
            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(glassModifier),
            ) {
                for (slot in 0 until style.lineCount) {
                    val distance = kotlin.math.abs(slot - centre)
                    val raw = sampleLines[
                        (slot + (sampleLines.size - style.lineCount) / 2)
                            .coerceIn(0, sampleLines.lastIndex)
                    ]
                    val line = if (style.uppercaseLyrics) {
                        raw.uppercase()
                    } else {
                        raw
                    }
                    val weight = when {
                        distance == 0 && style.lyricBold -> FontWeight.Bold
                        distance == 0 -> FontWeight.Medium
                        else -> FontWeight.Normal
                    }
                    if (slot == centre && style.karaoke) {
                        val split = (line.length * 3 / 5)
                            .coerceIn(0, line.length)
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = accent)) {
                                    append(line.substring(0, split))
                                }
                                withStyle(
                                    SpanStyle(
                                        color = textColor.copy(alpha = 0.42f),
                                    ),
                                ) {
                                    append(line.substring(split))
                                }
                            },
                            fontFamily = fontFamily,
                            fontSize = (19f * lyricScale).sp,
                            fontWeight = weight,
                            textAlign = ambientTextAlign(style.lyricAlign),
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            text = line,
                            color = textColor.copy(
                                alpha = when (distance) {
                                    0 -> 1f
                                    1 -> 0.82f
                                    else -> 0.62f
                                },
                            ),
                            fontFamily = fontFamily,
                            fontSize = (
                                when (distance) {
                                    0 -> 19f
                                    1 -> 13f
                                    else -> 12f
                                } * lyricScale
                                ).sp,
                            fontWeight = weight,
                            textAlign = ambientTextAlign(style.lyricAlign),
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (slot < style.lineCount - 1) {
                        Spacer(
                            Modifier.height(
                                (6f * style.scale(
                                    style.lyricLineSpacingPercent,
                                )).dp,
                            ),
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            if (style.showTitle) {
                Text(
                    text = stringResource(R.string.dynamic_island_preview_title),
                    color = textColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (style.showArtist) {
                Text(
                    text = stringResource(R.string.dynamic_island_preview_artist),
                    color = textColor.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (style.showProgress &&
                style.progressStyle != AmbientProgressStyle.HIDDEN
            ) {
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(
                            when (style.progressStyle) {
                                AmbientProgressStyle.THIN -> 2.dp
                                AmbientProgressStyle.THICK -> 7.dp
                                else -> 4.dp
                            },
                        )
                        .clip(RoundedCornerShape(50))
                        .background(textColor.copy(alpha = 0.2f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(
                                when (style.progressStyle) {
                                    AmbientProgressStyle.THIN -> 2.dp
                                    AmbientProgressStyle.THICK -> 7.dp
                                    else -> 4.dp
                                },
                            )
                            .clip(RoundedCornerShape(50))
                            .background(accent),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(glassModifier),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (style.showTranslateButton) {
                    AmbientPreviewButton(
                        SfIcons.Translate, textColor, style, size = 28.dp,
                    )
                }
                if (style.showFavoriteButton) {
                    AmbientPreviewButton(
                        SfIcons.Star, textColor, style, size = 28.dp,
                    )
                }
                Spacer(Modifier.weight(1f))
                AmbientPreviewButton(
                    Icons.Rounded.SkipPrevious, textColor, style, size = 34.dp,
                )
                AmbientPreviewButton(
                    Icons.Rounded.PlayArrow, textColor, style, size = 42.dp,
                )
                AmbientPreviewButton(
                    Icons.Rounded.SkipNext, textColor, style, size = 34.dp,
                )
                Spacer(Modifier.weight(1f))
                if (style.showShuffleButton) {
                    AmbientPreviewButton(
                        SfIcons.Shuffle, textColor, style, size = 28.dp,
                    )
                }
                if (style.showRomanizationButton) {
                    AmbientPreviewButton(
                        SfIcons.Language, textColor, style, size = 28.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun AmbientPreviewButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    style: AmbientStyle,
    size: androidx.compose.ui.unit.Dp = 34.dp,
) {
    val shape = when (style.transportStyle) {
        AmbientTransportStyle.SQUARE -> RoundedCornerShape(10.dp)
        AmbientTransportStyle.PILL -> RoundedCornerShape(50)
        else -> CircleShape
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(
                Color.White.copy(
                    alpha = when (style.transportStyle) {
                        AmbientTransportStyle.PLAIN -> 0f
                        AmbientTransportStyle.GLASS -> 0.16f
                        else -> 0.14f
                    },
                ),
            )
            .then(
                if (style.transportStyle == AmbientTransportStyle.GLASS) {
                    Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), shape)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.52f),
        )
    }
}
