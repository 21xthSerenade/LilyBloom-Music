package com.lilybloom.music.ui.screens

import com.lilybloom.music.data.lyrics.LyricsSource

import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.floating.FloatingLyricsSettingsSection
import com.lilybloom.music.island.DynamicIslandSettingsSection
import com.lilybloom.music.lockscreen.AmbientSettingsSection
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Draw
import androidx.appcompat.app.AppCompatDelegate
import com.lilybloom.music.data.lyrics.translationLanguageName
import androidx.compose.material3.MaterialTheme
import com.lilybloom.music.ui.components.IosSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.data.settings.AppFont
import com.lilybloom.music.data.settings.PlayerTheme
import com.lilybloom.music.ui.player.fullBleedArtworkAvailable
import java.util.Locale


@Composable
internal fun SettingsAppearanceArtworkSections(
    context: Context,
    search: SettingsSearch,
    shows: (SettingsCategory) -> Boolean,
    windowWidth: Dp,
    appearanceSubPage: AppearanceSubPage?,
    reduceAnimation: Boolean,
    reduceDynamicBlur: Boolean,
    disableBlendEffects: Boolean,
    liquidGlass: Boolean,
    glassPerformance: Boolean,
    progressiveBlur: Boolean,
    liquidGlassSupported: Boolean,
    lyricsBlur: Boolean,
    animatedCanvas: Boolean,
    disableArtistVideo: Boolean,
    canvasOverCellular: Boolean,
    signatureApiEnabled: Boolean,
    signatureApiUrl: String,
    fullBleedArtwork: Boolean,
    vinylArtwork: Boolean,
    vinylBeatPulse: Boolean,
    vinylRingShine: Boolean,
    vinylArtworkGlow: Boolean,
    vinylRippleRings: Boolean,
    fullBleedDetailArtwork: Boolean,
    showTotalDuration: Boolean,
    playerTheme: PlayerTheme,
    syncedLyrics: Boolean,
    hideLyricsPreview: Boolean,
    lyricsSources: Set<LyricsSource>,
    translationLanguage: String,
    theme: ThemeMode,
    appFont: AppFont,
    showLyricsFontPicker: Boolean,
    onShowLyricsFontPickerChange: (Boolean) -> Unit,
    lyricsFontChoice: String,
    onLyricsFontChoiceChange: (String) -> Unit,
    lyricsFontPath: String?,
    onLyricsFontPathChange: (String?) -> Unit,
    preferMusicOnly: Boolean,
    squareVideoThumbnails: Boolean,
    hideRecents: Boolean,
    hideHomeVideos: Boolean,
    hideTopPicks: Boolean,
    homeSpeedDial: Boolean,
    hideHomeChips: Boolean,
    hideHomeMoods: Boolean,
    onLyricsSources: () -> Unit,
    onCustomizeHome: () -> Unit,
    onTranslationLanguage: () -> Unit,
    onSpotifyCanvasAuth: () -> Unit,
    onEditSignatureApi: () -> Unit,
    onOpenChoice: (SettingsChoiceKind) -> Unit,
) {
    if (shows(SettingsCategory.APPEARANCE)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_vinyl),
        category = stringResource(R.string.appearance), subgroup = true,
    ) {
        val vinylArtworkTitle = stringResource(R.string.vinyl_artwork)
        row(vinylArtworkTitle, "vinyl", "record", "disc", "artwork", "player", "cover") {
            SettingsRow(
                icon = SfIcons.Album,
                title = vinylArtworkTitle,
                subtitle = stringResource(R.string.vinyl_artwork_subtitle),
                trailing = {
                    IosSwitch(
                        checked = vinylArtwork,
                        onCheckedChange = AppSettings::setVinylArtwork,
                    )
                },
                onClick = { AppSettings.setVinylArtwork(!vinylArtwork) },
            )
        }
        val vinylBeatPulseTitle = stringResource(R.string.vinyl_beat_pulse)
        row(vinylBeatPulseTitle, "vinyl", "beat", "pulse", "record", divided = false) {
            SettingsSubRow(
                title = vinylBeatPulseTitle,
                subtitle = stringResource(R.string.vinyl_beat_pulse_subtitle),
                checked = vinylBeatPulse,
                onCheckedChange = AppSettings::setVinylBeatPulse,
            )
        }
        val vinylRingShineTitle = stringResource(R.string.vinyl_ring_shine)
        row(vinylRingShineTitle, "vinyl", "shine", "ring", "glossy", "record", divided = false) {
            SettingsSubRow(
                title = vinylRingShineTitle,
                subtitle = stringResource(R.string.vinyl_ring_shine_subtitle),
                checked = vinylRingShine,
                onCheckedChange = AppSettings::setVinylRingShine,
            )
        }
        val vinylArtworkGlowTitle = stringResource(R.string.vinyl_artwork_glow)
        row(vinylArtworkGlowTitle, "vinyl", "glow", "colour", "color", "record", divided = false) {
            SettingsSubRow(
                title = vinylArtworkGlowTitle,
                subtitle = stringResource(R.string.vinyl_artwork_glow_subtitle),
                checked = vinylArtworkGlow,
                onCheckedChange = AppSettings::setVinylArtworkGlow,
            )
        }
        val vinylRippleRingsTitle = stringResource(R.string.vinyl_ripple_rings)
        row(vinylRippleRingsTitle, "vinyl", "ripple", "rings", "record", divided = false) {
            SettingsSubRow(
                title = vinylRippleRingsTitle,
                subtitle = stringResource(R.string.vinyl_ripple_rings_subtitle),
                checked = vinylRippleRings,
                onCheckedChange = AppSettings::setVinylRippleRings,
            )
        }
    }

    if (shows(SettingsCategory.APPEARANCE)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_player_artwork),
        category = stringResource(R.string.appearance), subgroup = true,
    ) {
        if (fullBleedArtworkAvailable(windowWidth)) {
            val fullScreenCoverArtTitle = stringResource(R.string.full_screen_cover_art)
            row(fullScreenCoverArtTitle, "artwork", "player") {
                SettingsRow(
                    icon = SfIcons.Fullscreen,
                    title = fullScreenCoverArtTitle,
                    subtitle = stringResource(R.string.full_screen_cover_art_subtitle),
                    trailing = {
                        IosSwitch(
                            checked = fullBleedArtwork,
                            onCheckedChange = AppSettings::setFullBleedArtwork,
                        )
                    },
                    onClick = { AppSettings.setFullBleedArtwork(!fullBleedArtwork) },
                )
            }
        }
        val fullScreenDetailCoverTitle = stringResource(R.string.full_screen_detail_cover)
        row(fullScreenDetailCoverTitle, "artwork", "album", "playlist", "cover") {
            SettingsRow(
                icon = SfIcons.Fullscreen,
                title = fullScreenDetailCoverTitle,
                subtitle = stringResource(R.string.full_screen_detail_cover_subtitle),
                trailing = {
                    IosSwitch(
                        checked = fullBleedDetailArtwork,
                        onCheckedChange = AppSettings::setFullBleedDetailArtwork,
                    )
                },
                onClick = { AppSettings.setFullBleedDetailArtwork(!fullBleedDetailArtwork) },
            )
        }
        val showTotalDurationTitle = stringResource(R.string.show_total_duration)
        row(showTotalDurationTitle, "seek bar", "remaining time", "duration", "song length") {
            SettingsRow(
                icon = SfIcons.Clock,
                title = showTotalDurationTitle,
                subtitle = stringResource(R.string.show_total_duration_subtitle),
                trailing = {
                    IosSwitch(
                        checked = showTotalDuration,
                        onCheckedChange = AppSettings::setShowTotalDuration,
                    )
                },
                onClick = { AppSettings.setShowTotalDuration(!showTotalDuration) },
            )
        }
        val playerThemeTitle = stringResource(R.string.player_theme)
        row(playerThemeTitle, "background", "player", "mesh", "gradient", "legacy", "simple", "blur") {
            SettingsRow(
                icon = SfIcons.Gradient,
                title = playerThemeTitle,
                subtitle = playerTheme.description(),
            )
            SegmentedControl(
                options = PlayerTheme.entries.map { it.localizedLabel() },
                selectedIndex = PlayerTheme.entries.indexOf(playerTheme),
                onSelect = { AppSettings.setPlayerTheme(PlayerTheme.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
    }

    if (shows(SettingsCategory.APPEARANCE)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_animated_artwork),
        category = stringResource(R.string.appearance), subgroup = true,
    ) {
        val animatedCoverArtTitle = stringResource(R.string.animated_cover_art)
        row(animatedCoverArtTitle, "canvas", "video", "spotify") {
            SettingsRow(
                icon = SfIcons.Animation,
                title = animatedCoverArtTitle,
                subtitle = stringResource(R.string.animated_cover_art_subtitle),
                trailing = {
                    IosSwitch(
                        checked = animatedCanvas,
                        onCheckedChange = AppSettings::setAnimatedCanvas,
                    )
                },
                onClick = { AppSettings.setAnimatedCanvas(!animatedCanvas) },
            )
        }
        val disableArtistVideoTitle = stringResource(R.string.disable_artist_video)
        row(disableArtistVideoTitle, "artist", "video", "motion") {
            SettingsRow(
                icon = SfIcons.Video,
                title = disableArtistVideoTitle,
                subtitle = stringResource(R.string.disable_artist_video_subtitle),
                trailing = {
                    IosSwitch(
                        checked = disableArtistVideo,
                        onCheckedChange = AppSettings::setDisableArtistVideo,
                    )
                },
                onClick = { AppSettings.setDisableArtistVideo(!disableArtistVideo) },
            )
        }
        if (animatedCanvas) {
            val coverCellularTitle = stringResource(R.string.animated_cover_cellular)
            row(coverCellularTitle, "canvas", "cellular", divided = false) {
                SettingsSubRow(
                    title = coverCellularTitle,
                    checked = canvasOverCellular,
                    onCheckedChange = AppSettings::setCanvasOverCellular,
                )
            }
        }
        if (animatedCanvas) {
            val spotifyCanvasTitle = stringResource(R.string.integrate_spotify_canvas)
            row(spotifyCanvasTitle, "spotify", "canvas", divided = false) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onSpotifyCanvasAuth)
                        .padding(start = ROW_INSET, end = ROW_INSET, top = 4.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = spotifyCanvasTitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Chevron()
                }
            }
        }
        val artistSignaturesTitle = stringResource(R.string.artist_signatures)
        row(artistSignaturesTitle, "signature", "artist", "logo") {
            SettingsRow(
                icon = SfIcons.Draw,
                title = artistSignaturesTitle,
                subtitle = stringResource(R.string.artist_signatures_subtitle),
                trailing = {
                    IosSwitch(
                        checked = signatureApiEnabled,
                        onCheckedChange = AppSettings::setSignatureApiEnabled,
                    )
                },
                onClick = { AppSettings.setSignatureApiEnabled(!signatureApiEnabled) },
            )
        }
        if (signatureApiEnabled) {
            val signatureUrlTitle = stringResource(R.string.artist_signatures_url)
            row(signatureUrlTitle, "signature", "api", "url", divided = false) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onEditSignatureApi)
                        .padding(start = ROW_INSET, end = ROW_INSET, top = 4.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = signatureApiUrl.ifBlank {
                            stringResource(R.string.artist_signatures_unconfigured)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Chevron()
                }
            }
        }
    }

    if (shows(SettingsCategory.APPEARANCE)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_lyrics),
        category = stringResource(R.string.appearance), subgroup = true,
    ) {
        val lyricsHidden = hideLyricsPreview || !syncedLyrics
        val setLyricsHidden: (Boolean) -> Unit = { hide ->
            AppSettings.setHideLyricsPreview(hide)
            if (!hide && !syncedLyrics) AppSettings.setSyncedLyrics(true)
        }
        val hideLyricsTitle = stringResource(R.string.hide_lyrics_preview)
        row(hideLyricsTitle, "lyrics", "hide", "preview", "synced", "translation", "lrclib") {
            SettingsRow(
                icon = SfIcons.VisibilityOff,
                title = hideLyricsTitle,
                subtitle = stringResource(R.string.hide_lyrics_preview_subtitle),
                trailing = {
                    IosSwitch(
                        checked = lyricsHidden,
                        onCheckedChange = setLyricsHidden,
                    )
                },
                onClick = { setLyricsHidden(!lyricsHidden) },
            )
        }
        if (syncedLyrics) {
            val lyricsBlurTitle = stringResource(R.string.blur_unfocused_lyrics)
            row(lyricsBlurTitle, "lyrics", "blur") {
                SettingsRow(
                    icon = SfIcons.BlurOn,
                    title = lyricsBlurTitle,
                    subtitle = stringResource(R.string.blur_unfocused_lyrics_subtitle),
                    trailing = {
                        IosSwitch(
                            checked = lyricsBlur,
                            onCheckedChange = AppSettings::setLyricsBlur,
                        )
                    },
                    onClick = { AppSettings.setLyricsBlur(!lyricsBlur) },
                )
            }
            val lyricsSourcesTitle = stringResource(R.string.lyrics_sources)
            row(lyricsSourcesTitle, "lyrics", "lrclib") {
                SettingsRow(
                    icon = SfIcons.Language,
                    title = lyricsSourcesTitle,
                    subtitle = lyricsSources
                        .sortedBy { it.ordinal }
                        .joinToString(", ") { it.label }
                        .ifEmpty { stringResource(R.string.no_lyrics_sources_enabled) },
                    trailing = { Chevron() },
                    onClick = onLyricsSources,
                )
            }
            val translationLanguageTitle = stringResource(R.string.translation_language)
            row(translationLanguageTitle, "lyrics", "translate") {
                SettingsRow(
                    icon = SfIcons.Translate,
                    title = translationLanguageTitle,
                    subtitle = if (translationLanguage.isBlank()) {
                        stringResource(R.string.translation_language_subtitle)
                    } else {
                        translationLanguageName(
                            translationLanguage,
                            AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault(),
                        )
                    },
                    trailing = { Chevron() },
                    onClick = onTranslationLanguage,
                )
            }
        }
    }

    when (appearanceSubPage) {
        AppearanceSubPage.DYNAMIC_ISLAND -> DynamicIslandSettingsSection()
        AppearanceSubPage.AMBIENT -> AmbientSettingsSection()
        AppearanceSubPage.FLOATING -> FloatingLyricsSettingsSection()
        null -> Unit
    }
}
