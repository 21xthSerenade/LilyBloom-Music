package com.lilybloom.music.windows

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Windows Settings, composition following the mobile SettingsSheet
 * (app/src/main/java/com/lilybloom/music/ui/screens/SettingsSheet.kt):
 * account profile card first (28dp radius, lightweight liquid glass), then
 * grouped cards (GroupShape 24dp, GROUP_INSET 16dp, ROW_INSET 16dp, gradient
 * dot group headers, 38dp icon tiles at 12dp radius, hairline row dividers
 * inset to the row text). Liquid Glass lives under Appearance, as on mobile,
 * and is off by default.
 *
 * Integration: [youtubeSession] is only whether a session exists, so Main.kt
 * passes `youtubeSession != null` and keeps its YouTubeSession type private.
 * [memoryText] is preformatted by the caller, for example "128 MB".
 */
@Composable
fun WindowsSettings(
    youtubeSession: Boolean,
    loginStatus: String,
    isSigningIn: Boolean,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    liquidGlass: Boolean,
    onLiquidGlass: (Boolean) -> Unit,
    lyricLeadMs: Int,
    onLyricLead: (Int) -> Unit,
    memoryText: String,
    modifier: Modifier = Modifier,
    backdrop: LiquidGlassBackdrop? = null,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 42.dp, vertical = 38.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text("Settings", fontFamily = FontFamily.Serif, fontSize = 42.sp)

        // Account header, following the mobile SettingsProfileCard.
        LiquidGlassSurface(
            enabled = liquidGlass,
            shape = RoundedCornerShape(28.dp),
            backdrop = backdrop,
            fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.07f))
                        .border(
                            0.5.dp,
                            MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f),
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.MusicNote,
                        contentDescription = null,
                        modifier = Modifier.size(46.dp),
                    )
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "LilyBloom Music",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = loginStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "YouTube Music",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.Black,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Sign-in opens Edge, Chrome, or Brave in a dedicated LilyBloom profile. " +
                        "The session is encrypted with Windows DPAPI and never leaves this PC.",
                    color = Color(0xFF8E8E8E),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onSignIn,
                        enabled = !isSigningIn,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black,
                        ),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            when {
                                isSigningIn -> "Waiting for sign-in..."
                                youtubeSession -> "Sign in again"
                                else -> "Sign in with browser"
                            },
                        )
                    }
                    if (youtubeSession) {
                        Button(
                            onClick = onSignOut,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF2A2A2A),
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text("Sign out")
                        }
                    }
                }
            }
        }

        // Appearance, where mobile keeps the Liquid Glass toggle.
        SettingsGroupCard(
            header = "Appearance",
            liquidGlass = liquidGlass,
            backdrop = backdrop,
        ) {
            SettingsToggleRow(
                icon = Icons.Filled.AutoAwesome,
                title = "Liquid Glass",
                subtitle = "Glass surfaces over a blurred backdrop. Off is flat and clean.",
                checked = liquidGlass,
                onCheckedChange = onLiquidGlass,
            )
        }

        // Synced lyrics lead. Mobile bounds the lyrics offset to -5000..5000ms;
        // the Windows lead defaults to 600ms from the caller.
        SettingsGroupCard(
            header = "Lyrics",
            liquidGlass = liquidGlass,
            backdrop = backdrop,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SettingsIconTile(Icons.Filled.LibraryMusic)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Lyric lead", fontWeight = FontWeight.Medium)
                        Text(
                            "Show each synced line this early.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(
                        "$lyricLeadMs ms",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Slider(
                    value = lyricLeadMs.toFloat(),
                    onValueChange = { onLyricLead((it / 100f).roundToInt() * 100) },
                    valueRange = -5_000f..5_000f,
                    steps = 99,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color(0xFF333333),
                    ),
                )
            }
        }

        SettingsGroupCard(
            header = "Memory",
            liquidGlass = liquidGlass,
            backdrop = backdrop,
        ) {
            SettingsTextRow(
                title = "Memory guard",
                subtitle = "Cover art, library rows, and heavy pages stay bounded. " +
                    "The player core keeps running without keeping the whole interface alive.",
                value = memoryText,
            )
        }

        SettingsGroupCard(
            header = "Beta",
            liquidGlass = liquidGlass,
            backdrop = backdrop,
        ) {
            SettingsTextRow(
                title = "Beta channel",
                subtitle = "Windows builds stay in private beta until Arief approves " +
                    "a public release. No merge to main before then.",
                value = null,
            )
        }
    }
}

/** Mobile SettingsGroup: gradient dot header over a 24dp grouped card. */
@Composable
private fun SettingsGroupCard(
    header: String,
    liquidGlass: Boolean,
    backdrop: LiquidGlassBackdrop?,
    content: @Composable () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF39C5BB), Color(0xFF7C4DFF)),
                        ),
                    ),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = header.uppercase(Locale.ROOT),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LiquidGlassSurface(
            enabled = liquidGlass,
            shape = RoundedCornerShape(24.dp),
            backdrop = backdrop,
            fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column { content() }
        }
    }
}

/** Mobile ICON_TILE: 38dp rounded tile at 12dp radius holding the row glyph. */
@Composable
private fun SettingsIconTile(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.07f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconTile(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = Color.White,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFF333333),
            ),
        )
    }
}

@Composable
private fun SettingsTextRow(
    title: String,
    subtitle: String,
    value: String?,
) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (value != null) {
            Spacer(Modifier.width(14.dp))
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

