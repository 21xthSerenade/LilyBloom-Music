package com.lilybloom.music.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.R
import com.lilybloom.music.auth.clearSpotifyWebSession
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.scrobbling.ResonanceManager
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.smb.SmbConfig
import com.lilybloom.music.data.webdav.WebDavConfig
import com.lilybloom.music.sharedui.resources.Res
import com.lilybloom.music.sharedui.resources.spotify_logo
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.icons.SfIcons
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.painterResource

/** The Profile page: who is signed in, the counts that belong to that account. */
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

        if (signedIn) {
            ProfileGroup(header = stringResource(R.string.youtube_music)) {
                ProfileRow(
                    icon = SfIcons.Person,
                    title = stringResource(R.string.listen_as),
                    subtitle = channelName ?: stringResource(R.string.default_youtube_profile),
                    onClick = onSwitchChannel,
                )
                RowDivider()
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
