package com.lilybloom.music.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource as androidPainterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.auth.clearSpotifyWebSession
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.model.AVATAR_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.scrobbling.ResonanceManager
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.smb.SmbConfig
import com.lilybloom.music.data.webdav.WebDavConfig
import com.lilybloom.music.sharedui.resources.Res
import com.lilybloom.music.sharedui.resources.spotify_logo
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.icons.SfIcons
import java.util.Locale
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource

/**
 * The Profile page: who is signed in, the counts that belong to that
 * account, and every integration hanging off it, in one iOS-style grouped
 * list. The cards follow the Appearance Liquid Glass setting through
 * [lightweightLiquidGlass] — translucent with a bright rim while it is on,
 * a clean flat fill while it is off — with the structure identical in both
 * states and a neutral white accent in either theme.
 *
 * [likedCount] and [playlistCount] are the real account counts, or null
 * while the library behind them is still loading, so the card shows a dash
 * rather than a made-up zero. The streak is read on the page itself, from
 * the same on-device listening record as Home and Library.
 */
@Composable
fun AccountAndScrobblingScreen(
    signedIn: Boolean,
    account: Account?,
    channelName: String?,
    likedCount: Int?,
    playlistCount: Int?,
    onSignIn: () -> Unit,
    onSwitchChannel: () -> Unit,
    onSignOut: () -> Unit,
    onOpenListenBrainzLogin: () -> Unit,
    onOpenLastfmLogin: () -> Unit,
    onOpenResonanceLogin: () -> Unit,
    onOpenDiscord: () -> Unit,
    onOpenSpotify: () -> Unit,
    onOpenWebDav: () -> Unit,
    onOpenSmb: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val lastfmEnabled by AppSettings.lastfmEnabled.collectAsStateWithLifecycle()
    val lastfmUsername by AppSettings.lastfmUsername.collectAsStateWithLifecycle()
    val lastfmSessionKey by AppSettings.lastfmSessionKey.collectAsStateWithLifecycle()
    val lastfmScrobbleEnabled by AppSettings.lastfmScrobbleEnabled.collectAsStateWithLifecycle()
    val lastfmNowPlayingEnabled by AppSettings.lastfmNowPlaying.collectAsStateWithLifecycle()
    val lastfmPrimaryArtistOnly by AppSettings.lastfmPrimaryArtistOnly.collectAsStateWithLifecycle()
    val scrobbleMinDuration by AppSettings.scrobbleMinDuration.collectAsStateWithLifecycle()
    val scrobbleDelayPercent by AppSettings.scrobbleDelayPercent.collectAsStateWithLifecycle()
    val scrobbleDelaySeconds by AppSettings.scrobbleDelaySeconds.collectAsStateWithLifecycle()
    val listenBrainzEnabled by AppSettings.listenBrainzEnabled.collectAsStateWithLifecycle()
    val listenBrainzToken by AppSettings.listenBrainzToken.collectAsStateWithLifecycle()
    val listenBrainzPrimaryArtistOnly by AppSettings.listenBrainzPrimaryArtistOnly.collectAsStateWithLifecycle()
    val resonanceEnabled by AppSettings.resonanceEnabled.collectAsStateWithLifecycle()
    val resonanceServer by AppSettings.resonanceServer.collectAsStateWithLifecycle()
    val resonanceUsername by AppSettings.resonanceUsername.collectAsStateWithLifecycle()
    val resonanceApiKey by AppSettings.resonanceApiKey.collectAsStateWithLifecycle()
    val resonancePrimaryArtistOnly by AppSettings.resonancePrimaryArtistOnly.collectAsStateWithLifecycle()
    val resonanceThresholdPercent by AppSettings.resonanceThresholdPercent.collectAsStateWithLifecycle()
    val resonanceConfigured = ResonanceManager.isConfigured(resonanceServer, resonanceUsername, resonanceApiKey)
    val discordToken by AppSettings.discordToken.collectAsStateWithLifecycle()
    val discordUsername by AppSettings.discordUsername.collectAsStateWithLifecycle()
    val discordRpcEnabled by AppSettings.discordRpcEnabled.collectAsStateWithLifecycle()
    val spotifyConnected by AppSettings.spotifySpdcToken.collectAsStateWithLifecycle()
    val youtubePremiumAudio by AppSettings.youtubePremiumAudio.collectAsStateWithLifecycle()
    val webdavUrl by AppSettings.webdavUrl.collectAsStateWithLifecycle()
    val smbHost by AppSettings.smbHost.collectAsStateWithLifecycle()
    val smbShare by AppSettings.smbShare.collectAsStateWithLifecycle()
    val streak = rememberStreak()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        Text(
            text = stringResource(R.string.profile_title),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp),
        )

        ProfileAccountCard(
            signedIn = signedIn,
            account = account,
            likedCount = likedCount,
            playlistCount = playlistCount,
            streakDays = streak?.current,
            onClick = if (signedIn) onSwitchChannel else onSignIn,
        )

        ProfileGroup(header = stringResource(R.string.account_integrations)) {
            ProfileRow(
                icon = SfIcons.Play,
                title = stringResource(R.string.youtube_music),
                value = stringResource(
                    if (signedIn) R.string.connected else R.string.not_connected,
                ),
                onClick = if (signedIn) onSwitchChannel else onSignIn,
            )
            RowDivider()
            ProfileRow(
                iconPainter = painterResource(Res.drawable.spotify_logo),
                title = stringResource(R.string.spotify),
                // The import action is the status until Spotify is linked;
                // after that the row reports the connection itself.
                value = stringResource(
                    if (spotifyConnected.isNotBlank()) {
                        R.string.connected
                    } else {
                        R.string.profile_spotify_import
                    },
                ),
                onClick = onOpenSpotify,
            )
            if (spotifyConnected.isNotBlank()) {
                RowDivider()
                ProfileRow(
                    icon = SfIcons.Close,
                    title = stringResource(R.string.spotify_disconnect),
                    titleColor = MaterialTheme.colorScheme.error,
                    onClick = {
                        clearSpotifyWebSession()
                        AppSettings.setSpotifySpdcToken("")
                    },
                )
            }
            RowDivider()
            ProfileRow(
                icon = SfIcons.Cloud,
                title = stringResource(R.string.webdav),
                // Configured on this device is the status the app can
                // state without probing the server from this page.
                value = stringResource(
                    if (WebDavConfig.isConfigured(webdavUrl)) {
                        R.string.connected
                    } else {
                        R.string.not_connected
                    },
                ),
                onClick = onOpenWebDav,
            )
            RowDivider()
            ProfileRow(
                icon = SfIcons.Storage,
                title = stringResource(R.string.smb),
                value = stringResource(
                    if (SmbConfig.isConfigured(smbHost, smbShare)) {
                        R.string.connected
                    } else {
                        R.string.not_connected
                    },
                ),
                onClick = onOpenSmb,
            )
        }

        ProfileGroup(
            header = stringResource(R.string.profile_account),
            footer = if (signedIn) stringResource(R.string.account_profiles_help) else null,
        ) {
            if (signedIn) {
                ProfileRow(
                    icon = SfIcons.SwitchAccount,
                    title = stringResource(R.string.switch_account),
                    onClick = onSwitchChannel,
                )
                RowDivider()
                ProfileRow(
                    icon = SfIcons.Logout,
                    title = stringResource(R.string.sign_out),
                    onClick = onSignOut,
                )
            } else {
                ProfileRow(
                    icon = SfIcons.Person,
                    title = stringResource(R.string.sign_in),
                    onClick = onSignIn,
                )
            }
        }

        // Everything below predates this page's redesign and keeps its
        // existing behaviour; it simply wears the same grouped material.
        if (signedIn) {
            ProfileGroup(header = stringResource(R.string.youtube_music)) {
                ProfileRow(
                    icon = SfIcons.Person,
                    title = stringResource(R.string.listen_as),
                    subtitle = channelName ?: stringResource(R.string.default_youtube_profile),
                    onClick = onSwitchChannel,
                )
                RowDivider()
                // With the account because it is a claim about the account:
                // only a signed-in Premium session is offered the higher
                // Opus rung.
                ProfileRow(
                    icon = SfIcons.AutoAwesome,
                    title = stringResource(R.string.youtube_premium_audio),
                    subtitle = stringResource(R.string.youtube_premium_audio_subtitle),
                    trailing = {
                        IosSwitch(
                            checked = youtubePremiumAudio,
                            onCheckedChange = AppSettings::setYoutubePremiumAudio,
                        )
                    },
                    onClick = { AppSettings.setYoutubePremiumAudio(!youtubePremiumAudio) },
                )
            }
        }

        ProfileGroup(
            header = stringResource(R.string.rich_presence),
            footer = stringResource(R.string.rich_presence_footer),
        ) {
            ProfileRow(
                icon = ImageVector.vectorResource(R.drawable.ic_discord),
                title = "Discord",
                subtitle = when {
                    discordToken.isEmpty() -> stringResource(R.string.tap_to_connect)
                    !discordRpcEnabled -> stringResource(R.string.connected_presence_off)
                    discordUsername.isNotEmpty() -> stringResource(R.string.sharing_as, discordUsername)
                    else -> stringResource(R.string.sharing_listens)
                },
                badge = stringResource(R.string.connected)
                    .takeIf { discordToken.isNotEmpty() },
                onClick = onOpenDiscord,
            )
        }

        if (AppSettings.scrobblingAvailable) {
            ProfileGroup(
                header = stringResource(R.string.scrobbling),
                footer = stringResource(R.string.scrobbling_footer),
            ) {
                ProfileRow(
                    icon = SfIcons.Cloud,
                    title = "ListenBrainz",
                    subtitle = if (listenBrainzEnabled && listenBrainzToken.isNotBlank()) {
                        stringResource(R.string.connected)
                    } else {
                        stringResource(R.string.enter_token_to_enable)
                    },
                    trailing = {
                        IosSwitch(
                            checked = listenBrainzEnabled,
                            onCheckedChange = { checked ->
                                if (checked && listenBrainzToken.isBlank()) {
                                    onOpenListenBrainzLogin()
                                } else {
                                    AppSettings.setListenBrainzEnabled(checked)
                                }
                            },
                        )
                    },
                    onClick = onOpenListenBrainzLogin,
                )
                if (listenBrainzEnabled && listenBrainzToken.isNotBlank()) {
                    RowDivider()
                    ProfileRow(
                        icon = SfIcons.GraphicEq,
                        title = stringResource(R.string.scrobble_primary_artist_only),
                        subtitle = stringResource(R.string.scrobble_primary_artist_only_subtitle),
                        trailing = {
                            IosSwitch(
                                checked = listenBrainzPrimaryArtistOnly,
                                onCheckedChange = AppSettings::setListenBrainzPrimaryArtistOnly,
                            )
                        },
                        onClick = { AppSettings.setListenBrainzPrimaryArtistOnly(!listenBrainzPrimaryArtistOnly) },
                    )
                }
                RowDivider()
                ProfileRow(
                    icon = SfIcons.History,
                    title = "Last.fm",
                    subtitle = if (lastfmSessionKey.isNotBlank()) {
                        stringResource(R.string.signed_in_as, lastfmUsername)
                    } else {
                        stringResource(R.string.tap_to_sign_in)
                    },
                    badge = stringResource(R.string.connected)
                        .takeIf { lastfmSessionKey.isNotBlank() },
                    trailing = {
                        IosSwitch(
                            checked = lastfmEnabled,
                            onCheckedChange = { checked ->
                                if (checked && lastfmSessionKey.isBlank()) {
                                    onOpenLastfmLogin()
                                } else {
                                    AppSettings.setLastfmEnabled(checked)
                                }
                            },
                        )
                    },
                    onClick = {
                        if (lastfmSessionKey.isNotBlank()) {
                            AppSettings.setLastfmSessionKey("")
                            AppSettings.setLastfmUsername("")
                            AppSettings.setLastfmEnabled(false)
                            AppSettings.setLastfmScrobbleEnabled(false)
                            AppSettings.setLastfmNowPlaying(false)
                        } else {
                            onOpenLastfmLogin()
                        }
                    },
                )
                if (lastfmEnabled && lastfmSessionKey.isNotBlank()) {
                    RowDivider()
                    ProfileRow(
                        icon = SfIcons.GraphicEq,
                        title = stringResource(R.string.scrobble_tracks),
                        subtitle = stringResource(R.string.scrobble_tracks_subtitle),
                        trailing = {
                            IosSwitch(
                                checked = lastfmScrobbleEnabled,
                                onCheckedChange = AppSettings::setLastfmScrobbleEnabled,
                            )
                        },
                        onClick = { AppSettings.setLastfmScrobbleEnabled(!lastfmScrobbleEnabled) },
                    )
                    RowDivider()
                    ProfileRow(
                        icon = SfIcons.GraphicEq,
                        title = stringResource(R.string.scrobble_primary_artist_only),
                        subtitle = stringResource(R.string.scrobble_primary_artist_only_subtitle),
                        trailing = {
                            IosSwitch(
                                checked = lastfmPrimaryArtistOnly,
                                onCheckedChange = AppSettings::setLastfmPrimaryArtistOnly,
                            )
                        },
                        onClick = { AppSettings.setLastfmPrimaryArtistOnly(!lastfmPrimaryArtistOnly) },
                    )
                    RowDivider()
                    ProfileRow(
                        icon = SfIcons.GraphicEq,
                        title = stringResource(R.string.now_playing),
                        subtitle = stringResource(R.string.lastfm_now_playing_subtitle),
                        trailing = {
                            IosSwitch(
                                checked = lastfmNowPlayingEnabled,
                                onCheckedChange = AppSettings::setLastfmNowPlaying,
                            )
                        },
                        onClick = { AppSettings.setLastfmNowPlaying(!lastfmNowPlayingEnabled) },
                    )
                }
                RowDivider()
                ProfileRow(
                    icon = SfIcons.Cloud,
                    title = stringResource(R.string.resonance),
                    subtitle = if (resonanceConfigured) {
                        stringResource(R.string.signed_in_as, resonanceUsername)
                    } else {
                        stringResource(R.string.resonance_enter_details)
                    },
                    badge = stringResource(R.string.connected)
                        .takeIf { resonanceConfigured },
                    trailing = {
                        IosSwitch(
                            checked = resonanceEnabled,
                            onCheckedChange = { checked ->
                                if (checked && !resonanceConfigured) {
                                    onOpenResonanceLogin()
                                } else {
                                    AppSettings.setResonanceEnabled(checked)
                                }
                            },
                        )
                    },
                    onClick = {
                        if (resonanceConfigured) {
                            AppSettings.clearResonance()
                        } else {
                            onOpenResonanceLogin()
                        }
                    },
                )
                if (resonanceEnabled && resonanceConfigured) {
                    RowDivider()
                    ProfileRow(
                        icon = SfIcons.GraphicEq,
                        title = stringResource(R.string.scrobble_primary_artist_only),
                        subtitle = stringResource(R.string.scrobble_primary_artist_only_subtitle),
                        trailing = {
                            IosSwitch(
                                checked = resonancePrimaryArtistOnly,
                                onCheckedChange = AppSettings::setResonancePrimaryArtistOnly,
                            )
                        },
                        onClick = { AppSettings.setResonancePrimaryArtistOnly(!resonancePrimaryArtistOnly) },
                    )
                    RowDivider()
                    SliderRow(
                        icon = SfIcons.Tune,
                        title = stringResource(R.string.resonance_threshold),
                        subtitle = stringResource(R.string.resonance_threshold_subtitle),
                        value = "$resonanceThresholdPercent%",
                        sliderValue = resonanceThresholdPercent.toFloat(),
                        onSliderValue = { AppSettings.setResonanceThresholdPercent(it.roundToInt()) },
                        valueRange = 10f..100f,
                        steps = 17,
                    )
                }
            }

            if (lastfmEnabled && lastfmSessionKey.isNotBlank()) {
                ProfileGroup(header = stringResource(R.string.scrobble_timing)) {
                    SliderRow(
                        icon = SfIcons.Tune,
                        title = stringResource(R.string.min_song_duration),
                        subtitle = stringResource(R.string.min_song_duration_subtitle),
                        value = "${scrobbleMinDuration}s",
                        sliderValue = scrobbleMinDuration.toFloat(),
                        onSliderValue = { AppSettings.setScrobbleMinDuration(it.roundToInt()) },
                        valueRange = 15f..120f,
                        steps = 20,
                    )
                    RowDivider()
                    SliderRow(
                        icon = SfIcons.Tune,
                        title = stringResource(R.string.scrobble_delay),
                        subtitle = stringResource(R.string.scrobble_delay_subtitle),
                        value = "${(scrobbleDelayPercent * 100).roundToInt()}%",
                        sliderValue = scrobbleDelayPercent,
                        onSliderValue = { AppSettings.setScrobbleDelayPercent(it) },
                        valueRange = 0.1f..1.0f,
                        steps = 8,
                    )
                    RowDivider()
                    SliderRow(
                        icon = SfIcons.Tune,
                        title = stringResource(R.string.max_delay),
                        subtitle = stringResource(R.string.max_delay_subtitle),
                        value = "${scrobbleDelaySeconds}s",
                        sliderValue = scrobbleDelaySeconds.toFloat(),
                        onSliderValue = { AppSettings.setScrobbleDelaySeconds(it.roundToInt()) },
                        valueRange = 30f..300f,
                        steps = 26,
                    )
                }
            }
        } else {
            // Left in place rather than dropped: a section that simply
            // vanishes reads as a feature that never existed, and this one
            // is coming back. The rows are dimmed and inert via
            // `enabled = false`.
            ProfileGroup(
                header = stringResource(R.string.scrobbling),
                footer = stringResource(R.string.scrobbling_paused_footer),
            ) {
                ProfileRow(
                    icon = SfIcons.Cloud,
                    title = "ListenBrainz",
                    subtitle = stringResource(R.string.back_in_future_version),
                    enabled = false,
                )
                RowDivider()
                ProfileRow(
                    icon = SfIcons.History,
                    title = "Last.fm",
                    subtitle = stringResource(R.string.back_in_future_version),
                    enabled = false,
                )
                RowDivider()
                ProfileRow(
                    icon = SfIcons.Cloud,
                    title = stringResource(R.string.resonance),
                    subtitle = stringResource(R.string.back_in_future_version),
                    enabled = false,
                )
            }
        }

        Text(
            text = stringResource(R.string.welcome_app_name),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp, bottom = 24.dp),
        )
    }
}

/**
 * The large account card at the head of Profile: avatar, name, email and
 * the YouTube Music connection state, with the liked, playlist and streak
 * counts along the foot. Tapping it switches account while signed in and
 * starts sign-in while signed out, as the account card it replaces did.
 */
@Composable
private fun ProfileAccountCard(
    signedIn: Boolean,
    account: Account?,
    likedCount: Int?,
    playlistCount: Int?,
    streakDays: Int?,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET)
            .lightweightLiquidGlass(
                shape = shape,
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(signedIn = signedIn, account = account)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = account?.name?.takeIf { signedIn && it.isNotBlank() }
                        ?: stringResource(
                            if (signedIn) R.string.signed_in else R.string.not_signed_in,
                        ),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = account?.email?.takeIf { signedIn && it.isNotBlank() }
                        ?: stringResource(
                            if (signedIn) {
                                R.string.youtube_music_account
                            } else {
                                R.string.tap_to_sign_in_google
                            },
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        if (signedIn) {
                            R.string.profile_youtube_music_connected
                        } else {
                            R.string.profile_youtube_music_not_connected
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            ProfileStat(
                value = likedCount?.toString() ?: "—",
                label = stringResource(R.string.profile_liked),
                modifier = Modifier.weight(1f),
            )
            ProfileStat(
                value = playlistCount?.toString() ?: "—",
                label = stringResource(R.string.playlists),
                modifier = Modifier.weight(1f),
            )
            ProfileStat(
                value = streakDays?.let { stringResource(R.string.streak_tier_days, it) } ?: "—",
                label = stringResource(R.string.profile_streak),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ProfileAvatar(signedIn: Boolean, account: Account?) {
    val avatarUrl = account?.thumbnailUrl?.takeIf { signedIn }
    val initial = account?.name?.trim()?.firstOrNull()?.uppercase(Locale.ROOT)
    when {
        avatarUrl != null -> AsyncImage(
            model = avatarUrl.artworkAt(AVATAR_ART_PX),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .border(
                    0.5.dp,
                    MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
                    CircleShape,
                ),
        )
        // No photo on the account: the initial on a neutral inverted disc,
        // white on dark and black on light, never a tinted gradient.
        signedIn && initial != null -> Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.background,
            )
        }
        else -> {
            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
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
                    painter = androidPainterResource(
                        if (dark) R.drawable.ic_lily_white else R.drawable.ic_lily_black,
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(46.dp),
                )
            }
        }
    }
}

@Composable
private fun ProfileStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * One inset group of Profile rows: an uppercase neutral header, the glass
 * or flat card under it, and an optional plain-language [footer]. Unlike
 * the Settings group it carries no coloured dot, so the page accent stays
 * neutral white in both Liquid Glass states.
 */
@Composable
private fun ProfileGroup(
    header: String,
    footer: String? = null,
    content: @Composable () -> Unit,
) {
    Text(
        text = header.uppercase(Locale.ROOT),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = GROUP_INSET + 4.dp,
            end = GROUP_INSET,
            top = 26.dp,
            bottom = 8.dp,
        ),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET)
            .lightweightLiquidGlass(
                shape = GroupShape,
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f),
            ),
    ) {
        content()
    }
    if (footer != null) {
        Text(
            text = footer,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = GROUP_INSET + 4.dp,
                end = GROUP_INSET + 4.dp,
                top = 8.dp,
            ),
        )
    }
}

/**
 * A Profile row: a glyph in a neutral circle, the title (and optional
 * subtitle or badge), then on the right either [trailing], the status
 * [value], and a chevron where the row leads somewhere.
 */
@Composable
private fun ProfileRow(
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    badge: String? = null,
    titleColor: Color? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null && enabled) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                },
            )
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 56.dp)
            .padding(horizontal = ROW_INSET, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(ICON_TILE)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                .border(
                    0.5.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (iconPainter != null) {
                Icon(
                    painter = iconPainter,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(20.dp),
                )
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(ICON_GAP))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = titleColor ?: MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Badge(badge)
                }
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        if (trailing != null) {
            trailing()
        } else if (value != null || onClick != null) {
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(Modifier.width(4.dp))
            }
            Icon(
                SfIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
