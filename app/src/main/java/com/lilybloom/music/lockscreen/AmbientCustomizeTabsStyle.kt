package com.lilybloom.music.lockscreen

import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import com.lilybloom.music.R

internal fun AmbientCustomizeView.buildFontTab() {
    val panel = panel()
    panel.sectionTitle(R.string.ambient_tab_font)
    panel.fontRows(
        labelRes = R.string.dynamic_island_lyric_font,
        selectedChoice = style.fontChoice,
        includeImported = true,
    ) { choice -> update { it.copy(fontChoice = choice) } }
    panel.addView(TextView(context).apply {
        text = str(R.string.ambient_font_import_note)
        setTextColor(0x99FFFFFF.toInt())
        textSize = 12f
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(8) }
    })
    panel.fontRows(
        labelRes = R.string.ambient_clock_font,
        selectedChoice = style.clockFontChoice,
        includeImported = false,
    ) { choice -> update { it.copy(clockFontChoice = choice) } }
    panel.sliderRow(
        R.string.dynamic_island_lyric_font_size, style.lyricSizePercent,
    ) { value ->
        update(rebuildContent = false) { it.copy(lyricSizePercent = value) }
    }
    panel.chipsRow(
        R.string.ambient_line_count,
        AmbientStyle.LINE_COUNTS.map { it.toString() },
        AmbientStyle.LINE_COUNTS.indexOf(style.lineCount).coerceAtLeast(0),
    ) { index ->
        update { it.copy(lineCount = AmbientStyle.LINE_COUNTS[index]) }
    }
    panel.sliderRow(R.string.ambient_line_spacing, style.lyricLineSpacingPercent) { value ->
        update(rebuildContent = false) { it.copy(lyricLineSpacingPercent = value) }
    }
    panel.sliderRow(R.string.ambient_letter_spacing, style.letterSpacingPercent) { value ->
        update(rebuildContent = false) { it.copy(letterSpacingPercent = value) }
    }
    panel.chipsRow(
        R.string.ambient_lyric_align, alignOptions(),
        AmbientAlign.entries.indexOf(style.lyricAlign),
    ) { index ->
        update { it.copy(lyricAlign = AmbientAlign.entries[index]) }
    }
    panel.switchRow(R.string.ambient_lyric_bold, style.lyricBold) { value ->
        update { it.copy(lyricBold = value) }
    }
    panel.switchRow(R.string.ambient_uppercase_lyrics, style.uppercaseLyrics) { value ->
        update { it.copy(uppercaseLyrics = value) }
    }
    panel.switchRow(
        R.string.ambient_karaoke, style.karaoke,
        subtitleRes = R.string.ambient_karaoke_subtitle,
    ) { value -> update { it.copy(karaoke = value) } }
}

internal fun AmbientCustomizeView.buildColorTab() {
    val panel = panel()
    panel.sectionTitle(R.string.ambient_tab_color)
    panel.colorRow(
        key = "text",
        labelRes = R.string.ambient_text_colour,
        selectedArgb = style.textColorArgb,
        presets = AMBIENT_COLOR_PRESETS,
    ) { argb ->
        update(rebuildContent = expandedColorKey == null) {
            it.copy(textColorArgb = argb)
        }
    }
    panel.colorRow(
        key = "accent",
        labelRes = R.string.ambient_accent_colour,
        selectedArgb = style.accentColorArgb,
        presets = AMBIENT_COLOR_PRESETS,
    ) { argb ->
        update(rebuildContent = expandedColorKey == null) {
            it.copy(accentColorArgb = argb)
        }
    }
    panel.colorRow(
        key = "clock",
        labelRes = R.string.ambient_clock_colour,
        selectedArgb = style.clockColorArgb,
        presets = AMBIENT_COLOR_PRESETS,
        followLabelRes = R.string.ambient_clock_colour_follow,
    ) { argb ->
        update(rebuildContent = expandedColorKey == null) {
            it.copy(clockColorArgb = argb)
        }
    }
    panel.colorRow(
        key = "background",
        labelRes = R.string.ambient_background_colour,
        selectedArgb = style.backgroundColorArgb,
        presets = AMBIENT_BACKGROUND_PRESETS,
    ) { argb ->
        update(rebuildContent = expandedColorKey == null) {
            it.copy(backgroundColorArgb = argb)
        }
    }
}

internal fun AmbientCustomizeView.buildMotionTab() {
    val panel = panel()
    panel.sectionTitle(R.string.ambient_tab_motion)
    panel.chipsRow(
        R.string.ambient_motion_style,
        listOf(
            str(R.string.ambient_motion_roll),
            str(R.string.ambient_motion_fade),
            str(R.string.ambient_motion_slide),
            str(R.string.ambient_motion_scale),
            str(R.string.ambient_motion_none),
        ),
        AmbientMotionStyle.entries.indexOf(style.motionStyle),
    ) { index ->
        update { it.copy(motionStyle = AmbientMotionStyle.entries[index]) }
    }
    panel.sliderRow(R.string.ambient_motion_speed, style.motionSpeedPercent) { value ->
        update(rebuildContent = false) { it.copy(motionSpeedPercent = value) }
    }
    panel.chipsRow(
        R.string.ambient_entrance,
        listOf(
            str(R.string.ambient_entrance_none),
            str(R.string.ambient_entrance_fade),
            str(R.string.ambient_entrance_rise),
        ),
        AmbientEntranceStyle.entries.indexOf(style.entranceStyle),
    ) { index ->
        update { it.copy(entranceStyle = AmbientEntranceStyle.entries[index]) }
    }
    panel.switchRow(
        R.string.ambient_ken_burns, style.kenBurns,
        subtitleRes = R.string.ambient_ken_burns_subtitle,
    ) { value -> update { it.copy(kenBurns = value) } }
    panel.switchRow(
        R.string.ambient_karaoke, style.karaoke,
        subtitleRes = R.string.ambient_karaoke_subtitle,
    ) { value -> update { it.copy(karaoke = value) } }
}

internal fun AmbientCustomizeView.buildLayoutTab() {
    val panel = panel()
    panel.sectionTitle(R.string.ambient_tab_layout)
    panel.chipsRow(
        R.string.ambient_transport_style,
        listOf(
            str(R.string.ambient_transport_circle),
            str(R.string.ambient_transport_glass),
            str(R.string.ambient_transport_plain),
            str(R.string.ambient_transport_square),
            str(R.string.ambient_transport_pill),
        ),
        AmbientTransportStyle.entries.indexOf(style.transportStyle),
    ) { index ->
        update { it.copy(transportStyle = AmbientTransportStyle.entries[index]) }
    }
    panel.switchRow(R.string.ambient_show_progress, style.showProgress) { value ->
        update { it.copy(showProgress = value) }
    }
    if (style.showProgress) {
        panel.chipsRow(
            R.string.ambient_progress_style,
            listOf(
                str(R.string.ambient_progress_bar),
                str(R.string.ambient_progress_thin),
                str(R.string.ambient_progress_thick),
                str(R.string.ambient_progress_hidden),
            ),
            AmbientProgressStyle.entries.indexOf(style.progressStyle),
        ) { index ->
            update { it.copy(progressStyle = AmbientProgressStyle.entries[index]) }
        }
    }
    panel.sliderRow(R.string.ambient_edge_padding, style.edgePaddingPercent) { value ->
        update(rebuildContent = false) { it.copy(edgePaddingPercent = value) }
    }
    panel.switchRow(R.string.ambient_show_title, style.showTitle) { value ->
        update { it.copy(showTitle = value) }
    }
    panel.switchRow(R.string.ambient_show_artist, style.showArtist) { value ->
        update { it.copy(showArtist = value) }
    }
    panel.switchRow(
        R.string.ambient_show_notifications, style.showNotifications,
    ) { value -> update { it.copy(showNotifications = value) } }
    panel.switchRow(
        R.string.ambient_show_close_button, style.showCloseButton,
    ) { value -> update { it.copy(showCloseButton = value) } }
    panel.switchRow(
        R.string.ambient_show_translate_button, style.showTranslateButton,
    ) { value -> update { it.copy(showTranslateButton = value) } }
    panel.switchRow(
        R.string.ambient_show_favorite_button, style.showFavoriteButton,
    ) { value -> update { it.copy(showFavoriteButton = value) } }
    panel.switchRow(
        R.string.ambient_show_shuffle_button, style.showShuffleButton,
    ) { value -> update { it.copy(showShuffleButton = value) } }
    panel.switchRow(
        R.string.ambient_show_romanization_button,
        style.showRomanizationButton,
    ) { value -> update { it.copy(showRomanizationButton = value) } }

    val gestures = panel()
    gestures.sectionTitle(R.string.ambient_gestures_group)
    gestures.switchRow(
        R.string.ambient_long_press_customize, style.longPressCustomize,
        subtitleRes = R.string.ambient_long_press_customize_subtitle,
    ) { value -> update { it.copy(longPressCustomize = value) } }
    gestures.switchRow(
        R.string.ambient_double_tap_keyguard, style.doubleTapToKeyguard,
        subtitleRes = R.string.ambient_double_tap_keyguard_subtitle,
    ) { value -> update { it.copy(doubleTapToKeyguard = value) } }
    gestures.switchRow(R.string.ambient_haptics, style.haptics) { value ->
        update { it.copy(haptics = value) }
    }
    gestures.addView(TextView(context).apply {
        text = str(R.string.ambient_reset_style)
        setTextColor(0xFFFF9E9E.toInt())
        textSize = 15f
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = pillDrawable(0x1FFFFFFF)
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(14) }
        isClickable = true
        setOnClickListener {
            style = AmbientStyle()
            AmbientPreferences.setStyle(context, style)
            renderPreview()
            renderContent()
            onStyleChanged?.invoke(style)
        }
    })
}
