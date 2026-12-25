package com.lilybloom.music.ui.screens

import com.lilybloom.music.data.lyrics.LyricsSource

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
import com.lilybloom.music.data.remoteconfig.RemoteConfig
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
import com.lilybloom.music.ui.player.fullBleedArtworkAvailable
import com.lilybloom.music.data.model.AVATAR_ART_PX
import com.lilybloom.music.data.model.artworkAt
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.util.Locale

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
