package com.lilybloom.music.ui.lyricvideo

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.coerceAtLeast
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.LiquidBubbleSlider
import com.lilybloom.music.ui.components.LocalLiquidGlassEnabled
import com.lilybloom.music.ui.components.isGlassSupported
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidGlassRim
import com.lilybloom.music.ui.components.StudioPillTab
import com.lilybloom.music.ui.components.StudioPillTabs
import com.lilybloom.music.ui.components.TopBarContentHeight
import com.lilybloom.music.ui.components.floatingBarInsets
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.LyricFontPickerPopup
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.rememberHaptics
import com.lilybloom.music.ui.player.LyricsShareRequest
import com.lilybloom.music.ui.player.exportLyricsVideo
import com.lilybloom.music.ui.player.saveVideoToGallery
import com.lilybloom.music.ui.player.shareVideoIntent
import com.lilybloom.music.ui.poster.MAX_BACKGROUND_PHOTO_SIDE
import com.lilybloom.music.ui.poster.loadPosterPhoto
import com.lilybloom.music.ui.replay.ShareAction
import com.lilybloom.music.ui.screens.SegmentedControl
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.ui.watermark.WatermarkPreference
import com.lilybloom.music.ui.watermark.labelRes
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The card styles on offer, in the order the picker lists them: the glass family first. */
@Composable
internal fun cardStyleChoices(): List<Pair<LyricVideoCardStyle, String>> = listOf(
    LyricVideoCardStyle.GLASS to stringResource(R.string.lyric_video_card_glass),
    LyricVideoCardStyle.FROST to stringResource(R.string.lyric_video_card_frost),
    LyricVideoCardStyle.SMOKE to stringResource(R.string.lyric_video_card_smoke),
    LyricVideoCardStyle.PORCELAIN to stringResource(R.string.lyric_video_card_porcelain),
    LyricVideoCardStyle.NOIR to stringResource(R.string.poster_bg_noir),
    LyricVideoCardStyle.SOLID to stringResource(R.string.lyric_video_card_solid),
    LyricVideoCardStyle.TINTED to stringResource(R.string.lyric_video_card_tinted),
    LyricVideoCardStyle.OUTLINE to stringResource(R.string.lyric_video_card_outline),
)

/** The backgrounds on offer: artwork first, then colour, then neutrals. */
@Composable
internal fun backgroundChoices(): List<Pair<LyricVideoBackground, String>> = listOf(
    LyricVideoBackground.GLASS to stringResource(R.string.lyric_video_background_glass),
    LyricVideoBackground.ARTWORK_BLUR to stringResource(R.string.poster_bg_blur),
    LyricVideoBackground.ARTWORK_SHARP to stringResource(R.string.lyric_video_background_artwork_sharp),
    LyricVideoBackground.ARTWORK_MONO to stringResource(R.string.lyric_video_background_artwork_mono),
    LyricVideoBackground.DOMINANT to
        stringResource(R.string.lyric_video_background_dominant),
    LyricVideoBackground.GRADIENT to
        stringResource(R.string.lyric_video_background_gradient),
    LyricVideoBackground.MESH to stringResource(R.string.poster_bg_mesh),
    LyricVideoBackground.PORCELAIN to stringResource(R.string.lyric_video_background_porcelain),
    LyricVideoBackground.NOIR to stringResource(R.string.poster_bg_noir),
    LyricVideoBackground.PLAIN to stringResource(R.string.lyric_video_background_plain),
    LyricVideoBackground.CUSTOM to stringResource(R.string.lyric_video_background_custom),
    LyricVideoBackground.CUSTOM_IMAGE to
        stringResource(R.string.lyric_video_background_custom_image),
)

/** The sung-word effects on offer. */
@Composable
internal fun effectChoices(): List<Pair<LyricVideoEffect, String>> = listOf(
    LyricVideoEffect.NONE to stringResource(R.string.lyric_video_effect_none),
    LyricVideoEffect.GLOW to stringResource(R.string.lyric_video_effect_glow),
    LyricVideoEffect.KARAOKE to stringResource(R.string.lyric_video_effect_karaoke),
    LyricVideoEffect.UNDERLINE to stringResource(R.string.lyric_video_effect_underline),
    LyricVideoEffect.HIGHLIGHT to stringResource(R.string.lyric_video_effect_highlight),
    LyricVideoEffect.RISE to stringResource(R.string.lyric_video_effect_rise),
    LyricVideoEffect.SPOTLIGHT to stringResource(R.string.lyric_video_effect_spotlight),
    LyricVideoEffect.SHIMMER to stringResource(R.string.poster_effect_shimmer),
    LyricVideoEffect.WAVE to stringResource(R.string.lyric_video_effect_wave),
    LyricVideoEffect.PULSE to stringResource(R.string.lyric_video_effect_pulse),
)

/** The motion styles on offer, in the shared picker's order. */
@Composable
private fun motionStyleChoices(): List<Pair<LyricMotionStyle, String>> = listOf(
    LyricMotionStyle.KaraokeSweep to stringResource(R.string.lyric_motion_karaoke_sweep),
    LyricMotionStyle.WordRise to stringResource(R.string.lyric_motion_word_rise),
    LyricMotionStyle.Wave to stringResource(R.string.lyric_motion_wave),
    LyricMotionStyle.Zoom to stringResource(R.string.lyric_motion_zoom),
    LyricMotionStyle.Blur to stringResource(R.string.lyric_motion_blur),
    LyricMotionStyle.Glitch to stringResource(R.string.lyric_motion_glitch),
    LyricMotionStyle.Bounce to stringResource(R.string.lyric_motion_bounce),
    LyricMotionStyle.Typewriter to stringResource(R.string.lyric_motion_typewriter),
    LyricMotionStyle.Flip to stringResource(R.string.lyric_motion_flip),
    LyricMotionStyle.Rotate to stringResource(R.string.lyric_motion_rotate),
    LyricMotionStyle.WordScale to stringResource(R.string.lyric_motion_word_scale),
    LyricMotionStyle.WordColor to stringResource(R.string.lyric_motion_word_color),
    LyricMotionStyle.Underline to stringResource(R.string.lyric_motion_underline),
    LyricMotionStyle.Float to stringResource(R.string.lyric_motion_float),
    LyricMotionStyle.Particles to stringResource(R.string.lyric_motion_particles),
    LyricMotionStyle.BeatShake to stringResource(R.string.lyric_motion_beat_shake),
    LyricMotionStyle.SplitLetters to stringResource(R.string.lyric_motion_split_letters),
    LyricMotionStyle.CodeEditor to stringResource(R.string.lyric_motion_code_editor),
)

/** The shared lyric motion style as a dropdown. */
@Composable
internal fun MotionStyleDropdown(
    selected: LyricMotionStyle,
    onSelect: (LyricMotionStyle) -> Unit,
) {
    val choices = motionStyleChoices()
    StylePickerRow(
        title = stringResource(R.string.lyric_motion_style),
        choices = choices,
        selectedIndex = choices.indexOfFirst { it.first == selected },
        onSelect = { index -> onSelect(choices[index].first) },
    )
}

/** One staging axis of the code screen as a signed percent. */
@Composable
internal fun CodePercentSliderRow(
    label: String,
    value: Int,
    onPreview: (Int) -> Unit,
    onCommit: (Int) -> Unit,
) {
    SignedPercentSliderRow(
        label = label,
        value = value.toFloat(),
        valueRange = -100f..100f,
        onValueChange = { onPreview(it.roundToInt().coerceIn(-100, 100)) },
        onValueChangeFinished = { onCommit(it.roundToInt().coerceIn(-100, 100)) },
    )
}

/** The watermark template positions on offer. */
@Composable
internal fun watermarkChoices(): List<Pair<WatermarkPosition, String>> =
    WatermarkPosition.entries.map { it to stringResource(it.labelRes) }
