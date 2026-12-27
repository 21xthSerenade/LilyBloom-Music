package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.icons.SfIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.lilybloom.music.ui.components.IosSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.components.languageDisplayNameRes
import com.lilybloom.music.ui.components.MessageState
import com.lilybloom.music.ui.components.SearchField
import com.lilybloom.music.data.model.Account
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AudioQuality
import com.lilybloom.music.data.settings.VideoQualityMode
import java.util.Locale


@Composable
internal fun SettingsSheetTopAndMain(
    appearanceSubPage: AppearanceSubPage?,
    section: SettingsCategory?,
    subPageFromMain: Boolean,
    onCloseAppearanceSubPage: () -> Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    search: SettingsSearch,
    signedIn: Boolean,
    account: Account?,
    onAccountScrobbling: () -> Unit,
    party: ListenTogether.State,
    onListenTogether: () -> Unit,
    directSourceStream: Boolean,
    metered: Boolean?,
    wifiQuality: AudioQuality,
    cellularQuality: AudioQuality,
    videoQualityWifi: VideoQualityMode,
    videoQualityCellular: VideoQualityMode,
    dolbyAtmos: Boolean,
    dolbyAtmosSupported: Boolean,
    bitPerfectReady: Boolean,
    onSources: () -> Unit,
    onOpenChoice: (SettingsChoiceKind) -> Unit,
    onOpenAppearanceSubPage: (AppearanceSubPage, Boolean) -> Unit,
    searching: Boolean,
    watchAvailable: Boolean,
    onWearOs: () -> Unit,
    onOpenSection: (SettingsCategory) -> Unit,
) {
    fun closeAppearanceSubPage(): Boolean = onCloseAppearanceSubPage()
    fun openAppearanceSubPage(page: AppearanceSubPage, fromMain: Boolean = false) {
        onOpenAppearanceSubPage(page, fromMain)
    }
        SettingsPageTitle(
            stringResource(
                when (appearanceSubPage) {
                    AppearanceSubPage.DYNAMIC_ISLAND -> R.string.dynamic_island
                    AppearanceSubPage.AMBIENT -> R.string.ambient_display
                    AppearanceSubPage.FLOATING -> R.string.floating_lyrics
                    null -> section?.title ?: R.string.settings
                },
            ),
        )
        if (appearanceSubPage != null) {
            Row(
                modifier = Modifier
                    .padding(start = GROUP_INSET, end = GROUP_INSET, bottom = 4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f),
                    )
                    .clickable { closeAppearanceSubPage() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    SfIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(16.dp).scale(scaleX = -1f, scaleY = 1f),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(
                        if (subPageFromMain) {
                            R.string.settings
                        } else {
                            R.string.appearance
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
        if (section == null && appearanceSubPage == null) {
            SearchField(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                onSubmit = {},
                placeholder = stringResource(R.string.settings_search_hint),
                modifier = Modifier.padding(start = GROUP_INSET, end = GROUP_INSET),
                neutral = true,
            )
            Spacer(Modifier.height(12.dp))
            search.matches(
                stringResource(R.string.account_integrations),
                "scrobbling", "last.fm", "listenbrainz",
                stringResource(R.string.listen_together),
                "jam", "party", "sync", "friends",
            )
            SettingsProfileCard(
                signedIn = signedIn,
                account = account,
                onClick = onAccountScrobbling,
            )
            SettingsGroup(topSpacing = 4.dp) {
                SettingsRow(
                    icon = SfIcons.Groups,
                    title = stringResource(R.string.listen_together),
                    subtitle = party.code?.let {
                        stringResource(R.string.listen_together_in_party, it)
                    } ?: stringResource(R.string.listen_together_subtitle),
                    badge = party.members.size
                        .takeIf { party.inParty && it > 1 }?.toString(),
                    onClick = onListenTogether,
                )
            }

            val audioVideoQualityTitle = stringResource(R.string.audio_video_quality)
            SearchableSettingsGroup(
                search,
                header = stringResource(R.string.audio_quality),
                category = audioVideoQualityTitle,
                subgroup = true,
                sectionHeader = audioVideoQualityTitle,
            ) {
                val sourceTitle = stringResource(R.string.source)
                val sourceSubtitle = stringResource(R.string.sources_subtitle)
                row(sourceTitle, sourceSubtitle, "addon", "lossless") {
                    SettingsRow(
                        icon = SfIcons.Extension,
                        title = sourceTitle,
                        subtitle = sourceSubtitle,
                        onClick = onSources,
                    )
                }
                val directSourceTitle = stringResource(R.string.direct_source_stream)
                row(directSourceTitle, "addon", "direct", "prefetch", "read-ahead", divided = false) {
                    SettingsSubRow(
                        title = directSourceTitle,
                        checked = directSourceStream && !party.inParty,
                        onCheckedChange = AppSettings::setDirectSourceStream,
                        subtitle = stringResource(R.string.direct_source_stream_in_party).takeIf { party.inParty },
                        enabled = !party.inParty,
                    )
                }
                val onWifiTitle = stringResource(R.string.on_wifi)
                row(onWifiTitle, "wi-fi", "streaming quality") {
                    SettingsRow(
                        icon = SfIcons.Wifi,
                        title = onWifiTitle,
                        badge = stringResource(R.string.in_use).takeIf { metered == false },
                        value = wifiQuality.localizedLabel(),
                        onClick = { onOpenChoice(SettingsChoiceKind.AUDIO_QUALITY_WIFI) },
                    )
                }
                val onMobileDataTitle = stringResource(R.string.on_mobile_data)
                row(onMobileDataTitle, "cellular", "streaming quality") {
                    SettingsRow(
                        icon = SfIcons.SignalCellularAlt,
                        title = onMobileDataTitle,
                        badge = stringResource(R.string.in_use).takeIf { metered == true },
                        value = cellularQuality.localizedLabel(),
                        onClick = { onOpenChoice(SettingsChoiceKind.AUDIO_QUALITY_CELLULAR) },
                    )
                }
                val dolbyAtmosTitle = stringResource(R.string.dolby_atmos)
                row(dolbyAtmosTitle, "surround", "e-ac-3") {
                    BypassedByBitPerfect(bitPerfectReady) {
                        SettingsRow(
                            iconPainter = painterResource(R.drawable.ic_dolby_atmos),
                            title = dolbyAtmosTitle,
                            subtitle = stringResource(
                                if (dolbyAtmosSupported) {
                                    R.string.dolby_atmos_subtitle
                                } else {
                                    R.string.dolby_atmos_unavailable
                                },
                            ),
                            enabled = dolbyAtmosSupported,
                            trailing = {
                                IosSwitch(
                                    checked = dolbyAtmos && dolbyAtmosSupported,
                                    onCheckedChange = AppSettings::setDolbyAtmos,
                                    enabled = dolbyAtmosSupported,
                                )
                            },
                            onClick = { AppSettings.setDolbyAtmos(!dolbyAtmos) },
                        )
                    }
                }
            }

            SearchableSettingsGroup(
                search,
                header = stringResource(R.string.video_quality),
                category = audioVideoQualityTitle,
                subgroup = true,
            ) {
                // Wi-Fi and mobile data offer the same fixed modes.
                val videoWifiTitle = stringResource(R.string.on_wifi)
                val videoWifiSubtitle = stringResource(R.string.video_quality_wifi_subtitle)
                row(
                    videoWifiTitle,
                    videoWifiSubtitle,
                    stringResource(R.string.video_quality),
                    "video", "buffer", "wi-fi", "wifi", "high",
                ) {
                    SettingsRow(
                        icon = SfIcons.Wifi,
                        title = videoWifiTitle,
                        subtitle = videoWifiSubtitle,
                        badge = stringResource(R.string.in_use).takeIf { metered == false },
                        value = "${videoQualityWifi.localizedLabel()} · " +
                            videoQualityWifi.capLabel(),
                        onClick = { onOpenChoice(SettingsChoiceKind.VIDEO_QUALITY_WIFI) },
                    )
                }
                val videoMobileTitle = stringResource(R.string.on_mobile_data)
                val videoMobileSubtitle = stringResource(R.string.video_quality_mobile_subtitle)
                row(
                    videoMobileTitle,
                    videoMobileSubtitle,
                    stringResource(R.string.video_quality),
                    "video", "buffer", "cellular", "mobile data", "data saver",
                ) {
                    SettingsRow(
                        icon = SfIcons.SignalCellularAlt,
                        title = videoMobileTitle,
                        subtitle = videoMobileSubtitle,
                        badge = stringResource(R.string.in_use).takeIf { metered == true },
                        value = "${videoQualityCellular.localizedLabel()} · " +
                            videoQualityCellular.capLabel(),
                        onClick = { onOpenChoice(SettingsChoiceKind.VIDEO_QUALITY_CELLULAR) },
                    )
                }
            }

            SearchableSettingsGroup(search) {
                val islandTitle = stringResource(R.string.dynamic_island)
                val islandSubtitle =
                    stringResource(R.string.dynamic_island_subtitle)
                row(
                    islandTitle, islandSubtitle, "island", "capsule",
                    "gradient", "aurora", "artwork gradient",
                    "automatic artwork", "expanded card", "mini pill",
                ) {
                    SettingsRow(
                        icon = SfIcons.Gradient,
                        title = islandTitle,
                        subtitle = islandSubtitle,
                        trailing = { Chevron() },
                        onClick = {
                            openAppearanceSubPage(
                                AppearanceSubPage.DYNAMIC_ISLAND,
                                fromMain = true,
                            )
                        },
                    )
                }
                val ambientTitle = stringResource(R.string.ambient_display)
                val ambientSubtitle =
                    stringResource(R.string.ambient_display_subtitle)
                row(
                    ambientTitle, ambientSubtitle, "ambient",
                    "ambient mode", "lock screen", "lockscreen",
                ) {
                    SettingsRow(
                        icon = SfIcons.Lock,
                        title = ambientTitle,
                        subtitle = ambientSubtitle,
                        trailing = { Chevron() },
                        onClick = {
                            openAppearanceSubPage(
                                AppearanceSubPage.AMBIENT,
                                fromMain = true,
                            )
                        },
                    )
                }
                val floatingTitle = stringResource(R.string.floating_lyrics)
                val floatingSubtitle =
                    stringResource(R.string.floating_lyrics_subtitle)
                row(
                    floatingTitle, floatingSubtitle, "floating",
                    "floating lyrics", "bubble", "overlay",
                    "draw over other apps",
                ) {
                    SettingsRow(
                        icon = SfIcons.Translate,
                        title = floatingTitle,
                        subtitle = floatingSubtitle,
                        trailing = { Chevron() },
                        onClick = {
                            openAppearanceSubPage(
                                AppearanceSubPage.FLOATING,
                                fromMain = true,
                            )
                        },
                    )
                }
            }

            if (!searching) {
                SettingsCategoryList(
                    onOpen = onOpenSection,
                    wearRow = if (watchAvailable) {
                        { WearOsSettingsRow(onClick = onWearOs) }
                    } else {
                        null
                    },
                )
            }
        }
}

@Composable
internal fun SettingsSheetFooter(
    shows: (SettingsCategory) -> Boolean,
    search: SettingsSearch,
    onAppLanguage: () -> Unit,
    searching: Boolean,
    searchQuery: String,
    section: SettingsCategory?,
    appearanceSubPage: AppearanceSubPage?,
    version: String,
) {
        if (shows(SettingsCategory.LANGUAGE)) SearchableSettingsGroup(
            search, header = "App",
            category = stringResource(R.string.language), subgroup = true,
        ) {
            val appLanguageTitle = stringResource(R.string.app_language)
            row(appLanguageTitle, "locale", "translate") {
                val context = androidx.compose.ui.platform.LocalContext.current
                val storedTag = com.lilybloom.music.AppLocale.storedTag(context)
                val selectedLanguage = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
                    ?: Locale.getDefault().toLanguageTag()
                val followSystem = storedTag ==
                    com.lilybloom.music.data.LocaleTags.FOLLOW_SYSTEM ||
                    (storedTag == null &&
                        AppCompatDelegate.getApplicationLocales().get(0) == null)
                SettingsRow(
                    icon = SfIcons.Language,
                    title = appLanguageTitle,
                    subtitle = if (followSystem) {
                        stringResource(R.string.follow_system)
                    } else {
                        stringResource(languageDisplayNameRes(selectedLanguage))
                    },
                    onClick = onAppLanguage,
                )
            }
        }

        if (searching && !search.anyMatch) {
            MessageState(stringResource(R.string.settings_search_empty, searchQuery))
        }

        if (section == null && appearanceSubPage == null && searchQuery.isBlank()) {
        SettingsAboutCard(version)
        Text(
            text = buildAnnotatedString {
                append("LilyBloom Music $version  ")
                val linkStyles = TextLinkStyles(
                    style = SpanStyle(
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                    ),
                )
                withLink(LinkAnnotation.Url("https://github.com/21xthSerenade", linkStyles)) {
                    append("GitHub")
                }
                append("  ")
                withLink(LinkAnnotation.Url("https://21xthserenade.github.io/", linkStyles)) {
                    append("Developer")
                }
                append("  Discord  Website")
                append("\nYour sound in bloom · Based on BitChord (GPL-3.0)")
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp, bottom = 8.dp),
        )
        }
}
