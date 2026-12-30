package com.lilybloom.music.ui.screens

import com.lilybloom.music.data.lyrics.LyricsSource

import com.lilybloom.music.ui.icons.SfIcons
import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOff
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.MotionPhotosOff
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.LyricFontPickerPopup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.data.settings.AppFont
import com.lilybloom.music.data.settings.PlayerTheme

@Composable
internal fun SettingsContentAppearanceSections(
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
    if (shows(SettingsCategory.CONTENT_PREFERENCES)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_home_layout),
        category = stringResource(R.string.content_preferences), subgroup = true,
    ) {
        val customizeHomeTitle = stringResource(R.string.customize_home)
        row(customizeHomeTitle, "home", "feed", "sections", "reorder", "layout") {
            SettingsRow(
                icon = SfIcons.Apps,
                title = customizeHomeTitle,
                subtitle = stringResource(R.string.customize_home_subtitle),
                onClick = onCustomizeHome,
            )
        }
        val speedDialTitle = stringResource(R.string.speed_dial)
        row(speedDialTitle, "speed dial", "listen again", "most played", "grid", "home", "feed") {
            SettingsRow(
                icon = SfIcons.Apps,
                title = speedDialTitle,
                subtitle = stringResource(R.string.speed_dial_subtitle),
                trailing = {
                    IosSwitch(
                        checked = homeSpeedDial,
                        onCheckedChange = AppSettings::setHomeSpeedDial,
                    )
                },
                onClick = { AppSettings.setHomeSpeedDial(!homeSpeedDial) },
            )
        }
    }

    if (shows(SettingsCategory.CONTENT_PREFERENCES)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_video_versions),
        category = stringResource(R.string.content_preferences), subgroup = true,
    ) {
        val replaceVideosTitle = stringResource(R.string.prefer_music_only)
        row(replaceVideosTitle, "video", "audio", "music video", "convert", "song", "replace", "track") {
            SettingsRow(
                icon = SfIcons.Video,
                title = replaceVideosTitle,
                subtitle = stringResource(R.string.prefer_music_only_subtitle),
                trailing = {
                    IosSwitch(
                        checked = preferMusicOnly,
                        onCheckedChange = AppSettings::setPreferMusicOnly,
                    )
                },
                onClick = { AppSettings.setPreferMusicOnly(!preferMusicOnly) },
            )
        }
    }

    if (shows(SettingsCategory.CONTENT_PREFERENCES)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_hide_from_home),
        category = stringResource(R.string.content_preferences), subgroup = true,
    ) {
        val hideRecentsTitle = stringResource(R.string.hide_recents)
        row(hideRecentsTitle, "recents", "recent", "history", "feed", "home") {
            SettingsRow(
                icon = SfIcons.VisibilityOff,
                title = hideRecentsTitle,
                trailing = {
                    IosSwitch(
                        checked = hideRecents,
                        onCheckedChange = AppSettings::setHideRecents,
                    )
                },
                onClick = { AppSettings.setHideRecents(!hideRecents) },
            )
        }
        val hideHomeVideosTitle = stringResource(R.string.hide_home_videos)
        row(hideHomeVideosTitle, "video", "music video", "feed", "home") {
            SettingsRow(
                icon = SfIcons.VisibilityOff,
                title = hideHomeVideosTitle,
                subtitle = stringResource(R.string.hide_home_videos_subtitle),
                trailing = {
                    IosSwitch(
                        checked = hideHomeVideos,
                        onCheckedChange = AppSettings::setHideHomeVideos,
                    )
                },
                onClick = { AppSettings.setHideHomeVideos(!hideHomeVideos) },
            )
        }
        val hideTopPicksTitle = stringResource(R.string.hide_top_picks)
        row(hideTopPicksTitle, "top picks", "recommendations", "feed", "home") {
            SettingsRow(
                icon = SfIcons.AutoAwesome,
                title = hideTopPicksTitle,
                trailing = {
                    IosSwitch(
                        checked = hideTopPicks,
                        onCheckedChange = AppSettings::setHideTopPicks,
                    )
                },
                onClick = { AppSettings.setHideTopPicks(!hideTopPicks) },
            )
        }
        val hideHomeMoodsTitle = stringResource(R.string.hide_home_moods)
        row(hideHomeMoodsTitle, "mood", "moods", "find your mood", "feed", "home") {
            SettingsRow(
                icon = SfIcons.Star,
                title = hideHomeMoodsTitle,
                trailing = {
                    IosSwitch(
                        checked = hideHomeMoods,
                        onCheckedChange = AppSettings::setHideHomeMoods,
                    )
                },
                onClick = { AppSettings.setHideHomeMoods(!hideHomeMoods) },
            )
        }
        val hideHomeChipsTitle = stringResource(R.string.hide_home_chips)
        row(hideHomeChipsTitle, "chips", "categories", "tabs", "podcasts", "relax", "feed", "home") {
            SettingsRow(
                icon = SfIcons.VisibilityOff,
                title = hideHomeChipsTitle,
                trailing = {
                    IosSwitch(
                        checked = hideHomeChips,
                        onCheckedChange = AppSettings::setHideHomeChips,
                    )
                },
                onClick = { AppSettings.setHideHomeChips(!hideHomeChips) },
            )
        }
    }

    if (shows(SettingsCategory.CONTENT_PREFERENCES)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_thumbnails),
        category = stringResource(R.string.content_preferences), subgroup = true,
    ) {
        val squareVideoThumbnailsTitle = stringResource(R.string.square_video_thumbnails)
        row(squareVideoThumbnailsTitle, "video", "thumbnail", "cover", "artwork", "player") {
            SettingsRow(
                icon = SfIcons.Apps,
                title = squareVideoThumbnailsTitle,
                subtitle = stringResource(R.string.square_video_thumbnails_subtitle),
                trailing = {
                    IosSwitch(
                        checked = squareVideoThumbnails,
                        onCheckedChange = AppSettings::setSquareVideoThumbnails,
                    )
                },
                onClick = { AppSettings.setSquareVideoThumbnails(!squareVideoThumbnails) },
            )
        }
    }

    if (shows(SettingsCategory.APPEARANCE)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_theme_font),
        category = stringResource(R.string.appearance), subgroup = true,
    ) {
        val themeTitle = stringResource(R.string.theme)
        row(themeTitle, "dark mode", "light mode") {
            SettingsRow(icon = Icons.Rounded.Brightness4, title = themeTitle)
            SegmentedControl(
                options = ThemeMode.entries.map { it.localizedLabel() },
                selectedIndex = ThemeMode.entries.indexOf(theme),
                onSelect = { AppSettings.setThemeMode(ThemeMode.entries[it]) },
                modifier = Modifier.padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp),
            )
        }
        val fontTitle = stringResource(R.string.font)
        row(fontTitle, "typeface", "sf pro", "legacy") {
            SettingsRow(
                icon = SfIcons.Font,
                title = fontTitle,
                subtitle = appFont.description(),
                value = appFont.localizedLabel(),
                onClick = { onOpenChoice(SettingsChoiceKind.FONT) },
            )
        }
        val lyricsFontTitle = stringResource(R.string.lyrics_font_title)
        row(lyricsFontTitle, "lyrics", "font", "typeface", "ttf", "otf", "import") {
            val lyricsFontLabel = if (
                lyricsFontChoice == ImportedFonts.CHOICE_IMPORTED
            ) {
                remember(lyricsFontPath) {
                    ImportedFonts.list(context)
                        .firstOrNull { it.path == lyricsFontPath }?.name
                } ?: stringResource(R.string.imported_font_title)
            } else {
                val builtIn = BuiltInLyricFonts
                    .firstOrNull { it.id == lyricsFontChoice }
                if (builtIn != null) {
                    stringResource(builtIn.labelRes)
                } else {
                    stringResource(R.string.lyric_video_font_app)
                }
            }
            SettingsRow(
                icon = SfIcons.Font,
                title = lyricsFontTitle,
                subtitle = stringResource(R.string.lyrics_font_subtitle),
                value = lyricsFontLabel,
                onClick = { onShowLyricsFontPickerChange(true) },
            )
        }
        if (showLyricsFontPicker) {
            LyricFontPickerPopup(
                title = stringResource(R.string.lyrics_font_title),
                selectedChoice = lyricsFontChoice,
                selectedImportedPath = lyricsFontPath,
                onSelect = { choiceId, path ->
                    ImportedFonts.selectChoice(context, choiceId, path)
                    onLyricsFontChoiceChange(choiceId)
                    onLyricsFontPathChange(path ?: lyricsFontPath)
                },
                onDismiss = { onShowLyricsFontPickerChange(false) },
            )
        }
    }

    if (shows(SettingsCategory.APPEARANCE)) SearchableSettingsGroup(
        search, header = stringResource(R.string.settings_group_motion_glass),
        category = stringResource(R.string.appearance), subgroup = true,
    ) {
        val reduceAnimationTitle = stringResource(R.string.reduce_animation)
        row(reduceAnimationTitle, "motion") {
            SettingsRow(
                icon = SfIcons.MotionPhotosOff,
                title = reduceAnimationTitle,
                subtitle = stringResource(R.string.reduce_animation_subtitle),
                trailing = {
                    IosSwitch(
                        checked = reduceAnimation,
                        onCheckedChange = AppSettings::setReduceAnimation,
                    )
                },
                onClick = { AppSettings.setReduceAnimation(!reduceAnimation) },
            )
        }
        val reduceDynamicBlurTitle = stringResource(R.string.reduce_dynamic_blur)
        row(reduceDynamicBlurTitle, "blur", "performance") {
            SettingsRow(
                icon = SfIcons.BlurOff,
                title = reduceDynamicBlurTitle,
                subtitle = stringResource(R.string.reduce_dynamic_blur_subtitle),
                trailing = {
                    IosSwitch(
                        checked = reduceDynamicBlur,
                        onCheckedChange = AppSettings::setReduceDynamicBlur,
                    )
                },
                onClick = { AppSettings.setReduceDynamicBlur(!reduceDynamicBlur) },
            )
        }
        val disableBlendEffectsTitle = stringResource(R.string.disable_blend_effects)
        row(disableBlendEffectsTitle, "blend", "blending", "colour", "color", "tint", "player", "menu") {
            SettingsRow(
                icon = SfIcons.Gradient,
                title = disableBlendEffectsTitle,
                subtitle = stringResource(R.string.disable_blend_effects_subtitle),
                trailing = {
                    IosSwitch(
                        checked = disableBlendEffects,
                        onCheckedChange = AppSettings::setDisableBlendEffects,
                    )
                },
                onClick = { AppSettings.setDisableBlendEffects(!disableBlendEffects) },
            )
        }
        val liquidGlassTitle = stringResource(R.string.liquid_glass)
        row(liquidGlassTitle, "glass", "blur") {
            SettingsRow(
                icon = SfIcons.AutoAwesome,
                title = liquidGlassTitle,
                subtitle = stringResource(
                    if (liquidGlassSupported) {
                        R.string.liquid_glass_subtitle
                    } else {
                        R.string.liquid_glass_unavailable
                    },
                ),
                enabled = liquidGlassSupported,
                trailing = {
                    IosSwitch(
                        checked = liquidGlass,
                        onCheckedChange = AppSettings::setLiquidGlass,
                        enabled = liquidGlassSupported,
                    )
                },
                onClick = { AppSettings.setLiquidGlass(!liquidGlass) },
            )
        }
        val glassStageVideoBackground by
            AppSettings.glassStageVideoBackground.collectAsStateWithLifecycle()
        val glassStageVideoTitle = stringResource(R.string.glass_stage_video_background)
        row(glassStageVideoTitle, "glass stage", "video", "canvas", "background") {
            SettingsRow(
                icon = SfIcons.AutoAwesome,
                title = glassStageVideoTitle,
                subtitle = stringResource(R.string.glass_stage_video_background_subtitle),
                trailing = {
                    IosSwitch(
                        checked = glassStageVideoBackground,
                        onCheckedChange = AppSettings::setGlassStageVideoBackground,
                    )
                },
                onClick = {
                    AppSettings.setGlassStageVideoBackground(!glassStageVideoBackground)
                },
            )
        }
        if (liquidGlass && liquidGlassSupported) {
            val glassPerformanceTitle = stringResource(R.string.glass_performance)
            row(glassPerformanceTitle, "glass", "performance", "refraction", "frosted", "lag", divided = false) {
                SettingsSubRow(
                    title = glassPerformanceTitle,
                    checked = glassPerformance,
                    onCheckedChange = AppSettings::setGlassPerformance,
                )
            }
            val progressiveBlurTitle = stringResource(R.string.progressive_blur)
            row(progressiveBlurTitle, "blur", "status bar", "top", divided = false) {
                SettingsSubRow(
                    title = progressiveBlurTitle,
                    checked = progressiveBlur,
                    onCheckedChange = AppSettings::setProgressiveBlur,
                )
            }
        }
    }

    SettingsAppearanceArtworkSections(
        context = context,
        search = search,
        shows = shows,
        windowWidth = windowWidth,
        appearanceSubPage = appearanceSubPage,
        reduceAnimation = reduceAnimation,
        reduceDynamicBlur = reduceDynamicBlur,
        disableBlendEffects = disableBlendEffects,
        liquidGlass = liquidGlass,
        glassPerformance = glassPerformance,
        progressiveBlur = progressiveBlur,
        liquidGlassSupported = liquidGlassSupported,
        lyricsBlur = lyricsBlur,
        animatedCanvas = animatedCanvas,
        disableArtistVideo = disableArtistVideo,
        canvasOverCellular = canvasOverCellular,
        signatureApiEnabled = signatureApiEnabled,
        signatureApiUrl = signatureApiUrl,
        fullBleedArtwork = fullBleedArtwork,
        vinylArtwork = vinylArtwork,
        vinylBeatPulse = vinylBeatPulse,
        vinylRingShine = vinylRingShine,
        vinylArtworkGlow = vinylArtworkGlow,
        vinylRippleRings = vinylRippleRings,
        fullBleedDetailArtwork = fullBleedDetailArtwork,
        showTotalDuration = showTotalDuration,
        playerTheme = playerTheme,
        syncedLyrics = syncedLyrics,
        hideLyricsPreview = hideLyricsPreview,
        lyricsSources = lyricsSources,
        translationLanguage = translationLanguage,
        theme = theme,
        appFont = appFont,
        showLyricsFontPicker = showLyricsFontPicker,
        onShowLyricsFontPickerChange = onShowLyricsFontPickerChange,
        lyricsFontChoice = lyricsFontChoice,
        onLyricsFontChoiceChange = onLyricsFontChoiceChange,
        lyricsFontPath = lyricsFontPath,
        onLyricsFontPathChange = onLyricsFontPathChange,
        preferMusicOnly = preferMusicOnly,
        squareVideoThumbnails = squareVideoThumbnails,
        hideRecents = hideRecents,
        hideHomeVideos = hideHomeVideos,
        hideTopPicks = hideTopPicks,
        homeSpeedDial = homeSpeedDial,
        hideHomeChips = hideHomeChips,
        hideHomeMoods = hideHomeMoods,
        onLyricsSources = onLyricsSources,
        onCustomizeHome = onCustomizeHome,
        onTranslationLanguage = onTranslationLanguage,
        onSpotifyCanvasAuth = onSpotifyCanvasAuth,
        onEditSignatureApi = onEditSignatureApi,
        onOpenChoice = onOpenChoice,
    )
}
