package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.icons.LilyBloomIcons
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.wear.WatchInstaller
import com.lilybloom.music.floating.FloatingLyricsSettingsSection
import com.lilybloom.music.floating.FloatingSettingsRequest
import com.lilybloom.music.island.DynamicIslandSettingsSection
import com.lilybloom.music.lockscreen.AmbientSettingsSection
import android.content.Context
import androidx.annotation.StringRes
import android.content.Intent
import android.media.AudioFormat
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.WebAssetOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.Wifi
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import com.lilybloom.music.data.lyrics.translationLanguageName
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.LyricFontPickerPopup
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import kotlin.math.abs
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import com.lilybloom.music.ui.haptics.HapticsSettings
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import com.lilybloom.music.AppIcon
import com.lilybloom.music.AppIdentity
import com.lilybloom.music.ui.components.IosAlertPopup
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.PillSegmentedControl
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidGlassRim
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.text.font.FontFamily
import com.lilybloom.music.ui.components.languageDisplayNameRes
import com.lilybloom.music.ui.components.MessageState
import com.lilybloom.music.ui.components.SearchField
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.ui.performance.resolvePerformanceRefreshRate
import com.lilybloom.music.ui.performance.supportedPerformanceRefreshRates
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.LocalProfileAvatarStore
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.OutputPcmMode
import com.lilybloom.music.data.settings.BitPerfectMode
import com.lilybloom.music.playback.AudioOutputStatus
import com.lilybloom.music.playback.audio.bitperfect.BitPerfectOutput
import com.lilybloom.music.data.settings.AutomixPerformanceMode
import com.lilybloom.music.playback.smart.AutomixModels
import com.lilybloom.music.R
import com.lilybloom.music.data.sources.DeviceCodecs
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.settings.DownloadQuality
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.data.settings.AppFont
import com.lilybloom.music.data.settings.PlayerTheme
import com.lilybloom.music.data.stats.Backup
import com.lilybloom.music.playback.AudioCache
import com.lilybloom.music.ui.components.iosPressScale
import com.lilybloom.music.ui.player.fullBleedArtworkAvailable
import com.lilybloom.music.data.model.artworkAt
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.util.Locale

/** The large heading a Settings page leads with, under the bar's own small one. */
@Composable
internal fun SettingsPageTitle(text: String) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Row(
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(if (dark) R.drawable.ic_lily_white else R.drawable.ic_lily_black),
            contentDescription = null,
            modifier = Modifier.size(34.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** Big profile card at the head of Settings: avatar, name, account line. */
@Composable
internal fun SettingsProfileCard(
    signedIn: Boolean,
    account: Account?,
    onClick: () -> Unit,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val context = LocalContext.current
    val nickname by ListenTogether.nicknameFlow.collectAsStateWithLifecycle()
    val localAvatarVersion by LocalProfileAvatarStore.version.collectAsStateWithLifecycle()
    val interaction = remember { MutableInteractionSource() }
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET, vertical = 8.dp)
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(28.dp),
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f),
            )
            .iosPressScale(interaction, 0.985f, reduceAnimation)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val avatarModel = remember(localAvatarVersion, signedIn, account?.thumbnailUrl) {
            LocalProfileAvatarStore.model(context)
                ?: account?.thumbnailUrl?.takeIf { signedIn }?.artworkAt(512)
        }
        if (avatarModel != null) {
            AsyncImage(
                model = avatarModel,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(72.dp).clip(CircleShape).thumbnailBorder(CircleShape),
            )
        } else {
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
                Image(
                    painter = painterResource(
                        if (dark) R.drawable.ic_lily_white else R.drawable.ic_lily_black,
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(46.dp),
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = nickname.takeIf { it.isNotBlank() }
                    ?: account?.name?.takeIf { signedIn && it.isNotBlank() }
                    ?: "LilyBloom Music",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = account?.email?.takeIf { signedIn && it.isNotBlank() }
                    ?: if (signedIn) {
                        stringResource(R.string.signed_in)
                    } else {
                        stringResource(R.string.not_signed_in)
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (signedIn) "YouTube Music" else stringResource(R.string.profile_tagline),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (dark) Color.Black else Color.White,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (dark) Color.White else Color.Black)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center,
        ) {
            Chevron()
        }
    }
}

/** About LilyBloom Music: banner, developer, socials, license and credits. */
@Composable
internal fun SettingsAboutCard(version: String) {
    val context = LocalContext.current
    fun open(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }
    SettingsGroup(header = stringResource(R.string.settings_group_about)) {
        Column {
            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(
                        if (dark) R.drawable.ic_lily_white else R.drawable.ic_lily_black
                    ),
                    contentDescription = stringResource(R.string.welcome_app_name),
                    modifier = Modifier.size(104.dp),
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ROW_INSET, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.welcome_app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.about_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.about_version, version),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RowDivider()
            SettingsRow(
                icon = SfIcons.Person,
                title = stringResource(R.string.about_developer),
                subtitle = "Arief Rahmansyah (21xthSerenade)",
                onClick = { open("https://github.com/21xthSerenade") },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Language,
                title = stringResource(R.string.about_website),
                subtitle = "lilybloom-music.vercel.app",
                onClick = { open("https://lilybloom-music.vercel.app/") },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Extension,
                title = stringResource(R.string.about_github_repositories),
                subtitle = stringResource(R.string.welcome_app_name) + " • " + stringResource(R.string.welcome_slogan),
                onClick = { open("https://github.com/21xthSerenade/LilyBloom-Music") },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.Info,
                title = stringResource(R.string.about_license),
                subtitle = "GNU General Public License v3.0",
                onClick = { open("https://www.gnu.org/licenses/gpl-3.0.html") },
            )
            RowDivider()
            SettingsRow(
                icon = SfIcons.LibraryMusic,
                title = stringResource(R.string.about_credits),
                subtitle = stringResource(R.string.about_based_on),
                onClick = { open("https://github.com/kushagrasinghx/BitChord") },
            )
            RowDivider()
            Column(
                modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.about_social_media),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                val socials = listOf(
                    Triple("GitHub", "https://github.com/21xthSerenade", SfIcons.Extension),
                    Triple("Instagram", "https://www.instagram.com/takayuki_404", null),
                    Triple("Threads", "https://www.threads.net/@takayuki_404", SfIcons.Translate),
                    Triple("TikTok", "https://www.tiktok.com/@sixth.serenade", SfIcons.MusicNote),
                    Triple("LinkedIn", "https://www.linkedin.com/in/0xyuki", SfIcons.Person),
                    Triple("Discord", "https://discord.com/users/789863859330351124", null),
                )
                socials.chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { (label, url, icon) ->
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                                    .clickable { open(url) }
                                    .padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                when (label) {
                                    "Instagram" -> Icon(
                                        painter = painterResource(R.drawable.ic_instagram),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    "Discord" -> Icon(
                                        painter = painterResource(R.drawable.ic_discord),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    else -> Icon(
                                        imageVector = icon!!,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.onBackground)
                        .clickable { open("https://trakteer.id/21xthserenade") },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = SfIcons.HeartFill,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.background,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Trakteer",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.background,
                    )
                }
            }
            Text(
                text = stringResource(R.string.about_copyright),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = ROW_INSET, vertical = 14.dp),
            )
        }
    }
}
