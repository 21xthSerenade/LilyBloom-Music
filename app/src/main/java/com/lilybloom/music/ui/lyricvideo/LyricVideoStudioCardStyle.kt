package com.lilybloom.music.ui.lyricvideo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.haptics.Haptics

@Composable
internal fun LyricVideoCardStyleTab(
    haptics: Haptics,
    optionsState: MutableState<LyricVideoOptions>,
    savedState: MutableState<Boolean>,
    painterState: MutableState<LyricVideoPainter?>,
    sharpPainterState: MutableState<LyricVideoPainter?>,
    previewTick: MutableIntState,
) {
    var options by optionsState
    var saved by savedState
    var painter by painterState
    var sharpPainter by sharpPainterState
    SectionLabel(stringResource(R.string.lyric_video_style))
    StyleChipRow(
        labels = listOf(
            stringResource(R.string.lyric_video_style_focus),
            stringResource(R.string.lyric_video_style_lyrics),
            stringResource(R.string.lyric_video_style_player_card),
            stringResource(R.string.lyric_video_style_card),
            stringResource(R.string.lyric_video_style_code),
        ),
        selectedIndex = options.style.ordinal,
        onSelect = {
            haptics.play(Haptic.Tap)
            options = options.copy(style = LyricVideoStyle.entries[it])
            saved = false
        },
    )
    if (options.style == LyricVideoStyle.CODE_EDITOR) {
        CodePercentSliderRow(
            label = stringResource(R.string.lyric_video_code_tilt),
            value = options.codeTiltPercent,
            onPreview = {
                painter?.codeTiltPercent = it
                sharpPainter?.codeTiltPercent = it
                previewTick.intValue++
            },
            onCommit = {
                options = options.copy(codeTiltPercent = it)
                saved = false
            },
        )
        CodePercentSliderRow(
            label = stringResource(R.string.lyric_video_code_depth),
            value = options.codeDepthPercent,
            onPreview = {
                painter?.codeDepthPercent = it
                sharpPainter?.codeDepthPercent = it
                previewTick.intValue++
            },
            onCommit = {
                options = options.copy(codeDepthPercent = it)
                saved = false
            },
        )
    }
    if (options.style == LyricVideoStyle.CODE_EDITOR) {
        val languageTitle = stringResource(
            R.string.lyric_video_style_code,
        ) + " \u00b7 " + stringResource(R.string.language)
        SectionLabel(languageTitle)
        val languageChoices = LyricCodeLanguage.entries
            .map { it to it.label }
        StylePickerRow(
            title = languageTitle,
            choices = languageChoices,
            selectedIndex = options.codeLanguage.ordinal,
            onSelect = { index ->
                haptics.play(Haptic.Tap)
                options = options.copy(
                    codeLanguage = languageChoices[index].first,
                )
                saved = false
            },
        )
        // How the code camera travels, under the
        // language: persisted, and the one value
        // preview and export both read.
        SectionLabel(
            stringResource(R.string.lyric_video_code_camera),
        )
        val cameraChoices = listOf(
            LyricCodeCamera.FLEXIBLE to stringResource(
                R.string.lyric_video_code_camera_flexible,
            ),
            LyricCodeCamera.HORIZONTAL to stringResource(
                R.string.lyric_video_code_camera_horizontal,
            ),
            LyricCodeCamera.ZOOM_CARET to stringResource(
                R.string.lyric_video_code_camera_zoom,
            ),
            LyricCodeCamera.CINEMATIC to stringResource(
                R.string.lyric_video_code_camera_cinematic,
            ),
            LyricCodeCamera.BULLET_TIME to stringResource(
                R.string.lyric_video_code_camera_bullet_time,
            ),
            LyricCodeCamera.DOLLY_ZOOM to stringResource(
                R.string.lyric_video_code_camera_dolly_zoom,
            ),
        )
        StylePickerRow(
            title = stringResource(
                R.string.lyric_video_code_camera,
            ),
            choices = cameraChoices,
            selectedIndex = cameraChoices
                .indexOfFirst { it.first == options.codeCamera },
            onSelect = { index ->
                haptics.play(Haptic.Tap)
                val picked = cameraChoices[index].first
                options = options.copy(codeCamera = picked)
                AppSettings.setLyricCodeCamera(picked)
                saved = false
            },
        )
    } else {
        SectionLabel(stringResource(R.string.lyric_video_card_style))
        val cardChoices = cardStyleChoices()
        StylePickerRow(
            title = stringResource(R.string.lyric_video_card_style),
            choices = cardChoices,
            selectedIndex = cardChoices
                .indexOfFirst { it.first == options.cardStyle },
            onSelect = { index ->
                haptics.play(Haptic.Tap)
                options = options.copy(
                    cardStyle = cardChoices[index].first,
                )
                saved = false
            },
        )
    }
    if (options.style != LyricVideoStyle.CODE_EDITOR) {
        SectionLabel(stringResource(R.string.lyric_motion_style))
        MotionStyleDropdown(
            selected = options.motionStyle,
            onSelect = { picked ->
                haptics.play(Haptic.Tap)
                options = options.copy(motionStyle = picked)
                saved = false
            },
        )
    }
    SectionLabel(stringResource(R.string.lyric_video_font))
    FontPickerRow(
        options = options,
        onSelect = { font, path ->
            haptics.play(Haptic.Tap)
            options = options.copy(font = font, importedFontPath = path)
            saved = false
        },
    )
    SectionLabel(stringResource(R.string.lyric_video_weight))
    ChipRow(
        labels = listOf(
            stringResource(R.string.lyric_video_weight_regular),
            stringResource(R.string.lyric_video_weight_medium),
            stringResource(R.string.lyric_video_weight_semibold),
            stringResource(R.string.lyric_video_weight_bold),
            stringResource(R.string.lyric_video_weight_heavy),
        ),
        selectedIndex = options.weight.ordinal,
        onSelect = {
            haptics.play(Haptic.Tap)
            options = options.copy(weight = LyricVideoWeight.entries[it])
            saved = false
        },
    )
}
