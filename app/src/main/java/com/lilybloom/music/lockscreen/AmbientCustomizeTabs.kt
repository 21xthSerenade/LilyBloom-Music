package com.lilybloom.music.lockscreen

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import com.lilybloom.music.R
import java.util.Date

internal fun AmbientCustomizeView.alignOptions(): List<String> = listOf(
    str(R.string.ambient_align_start),
    str(R.string.ambient_align_center),
    str(R.string.ambient_align_end),
)

// ---- tabs content ----

internal fun AmbientCustomizeView.buildTemplatesTab() {
    val panel = panel()
    panel.sectionTitle(R.string.ambient_tab_templates)
    val templates = AmbientTemplates.all
    var index = 0
    while (index < templates.size) {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(12) }
        }
        for (slot in 0 until 2) {
            val template = templates.getOrNull(index + slot)
            if (template == null) {
                row.addView(Space(context), LayoutParams(0, 1, 1f))
            } else {
                row.addView(templateCard(template), LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (slot == 0) marginEnd = dp(12)
                })
            }
        }
        panel.addView(row)
        index += 2
    }
}

internal fun AmbientCustomizeView.templateCard(template: AmbientTemplate): LinearLayout {
    val applied = AmbientTemplates.apply(template, style)
    val selected = style.templateId == template.id
    return LinearLayout(context).apply {
        orientation = VERTICAL
        isClickable = true
        setOnClickListener { applyTemplate(template) }
        val preview = FrameLayout(context).apply {
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(104),
            )
            clipToOutline = true
            outlineProvider = roundedOutline(dp(18))
            background = when (applied.backgroundStyle) {
                AmbientBackgroundStyle.GRADIENT ->
                    AmbientStyleRender.gradientDrawable(
                        AmbientGradients.require(applied.gradientId),
                    )
                AmbientBackgroundStyle.SOLID ->
                    pillDrawable(applied.backgroundColorArgb).apply {
                        cornerRadius = dp(18).toFloat()
                    }
                else -> AmbientStyleRender.gradientDrawable(
                    AmbientGradients.require(applied.gradientId),
                )
            }
            if (selected) {
                foreground = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(3), Color.WHITE)
                }
            }
        }
        val inner = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = AmbientStyleRender.gravityOf(applied.clockAlign)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        inner.addView(TextView(context).apply {
            text = AmbientStyleRender.clockText(context, applied, Date())
            textSize = 24f * applied.scale(applied.clockSizePercent) *
                if (applied.clockStyle == AmbientClockStyle.STACKED) 0.8f else 1f
            setTextColor(applied.resolvedClockColorArgb())
            gravity = AmbientStyleRender.textGravityOf(applied.clockAlign)
            includeFontPadding = false
            setLineSpacing(0f, 0.95f)
            val (face, fakeBold) = AmbientStyleRender.typefaceFor(
                context, applied, clock = true,
                weight = applied.clockWeight.weight,
            )
            typeface = face
            paint.isFakeBoldText = fakeBold
            AmbientStyleRender.applyClockPaint(this, applied)
        })
        inner.addView(Space(context), LayoutParams(1, 0, 1f))
        inner.addView(TextView(context).apply {
            val raw = context.getString(R.string.dynamic_island_preview_lyric)
            text = if (applied.uppercaseLyrics) raw.uppercase() else raw
            textSize = 10f
            setTextColor(applied.accentColorArgb)
            gravity = AmbientStyleRender.textGravityOf(applied.lyricAlign)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            val (face, fakeBold) = AmbientStyleRender.typefaceFor(
                context, applied, clock = false, weight = 500,
            )
            typeface = face
            paint.isFakeBoldText = fakeBold
        })
        preview.addView(inner)
        addView(preview)
        addView(TextView(context).apply {
            text = if (selected) {
                "✓ " + context.getString(template.labelRes)
            } else {
                context.getString(template.labelRes)
            }
            setTextColor(if (selected) Color.WHITE else 0xCCFFFFFF.toInt())
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = Typeface.create(
                if (selected) "sans-serif-medium" else "sans-serif",
                Typeface.NORMAL,
            )
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
        })
    }
}

internal fun AmbientCustomizeView.buildClockTab() {
    val panel = panel()
    panel.sectionTitle(R.string.ambient_tab_clock)
    panel.switchRow(R.string.ambient_show_clock, style.showClock) { value ->
        update { it.copy(showClock = value) }
    }
    if (style.showClock) {
        panel.chipsRow(
            R.string.ambient_clock_style,
            listOf(
                str(R.string.ambient_clock_style_classic),
                str(R.string.ambient_clock_style_stacked),
                str(R.string.ambient_clock_style_outline),
                str(R.string.ambient_clock_style_mono),
                str(R.string.ambient_clock_style_rounded),
                str(R.string.ambient_clock_style_minimal),
            ),
            AmbientClockStyle.entries.indexOf(style.clockStyle),
        ) { index ->
            update { it.copy(clockStyle = AmbientClockStyle.entries[index]) }
        }
        panel.chipsRow(
            R.string.ambient_align, alignOptions(),
            AmbientAlign.entries.indexOf(style.clockAlign),
        ) { index ->
            update { it.copy(clockAlign = AmbientAlign.entries[index]) }
        }
        panel.chipsRow(
            R.string.ambient_clock_weight,
            listOf(
                str(R.string.ambient_weight_light),
                str(R.string.ambient_weight_regular),
                str(R.string.ambient_weight_medium),
                str(R.string.ambient_weight_bold),
                str(R.string.ambient_weight_black),
            ),
            AmbientClockWeight.entries.indexOf(style.clockWeight),
        ) { index ->
            update { it.copy(clockWeight = AmbientClockWeight.entries[index]) }
        }
        panel.chipsRow(
            R.string.ambient_clock_format,
            listOf(
                str(R.string.ambient_format_auto),
                str(R.string.ambient_format_24),
                str(R.string.ambient_format_12),
            ),
            AmbientClockFormat.entries.indexOf(style.clockFormat),
        ) { index ->
            update { it.copy(clockFormat = AmbientClockFormat.entries[index]) }
        }
        panel.sliderRow(R.string.ambient_clock_size, style.clockSizePercent) { value ->
            update(rebuildContent = false) { it.copy(clockSizePercent = value) }
        }
        panel.switchRow(R.string.ambient_show_seconds, style.showSeconds) { value ->
            update { it.copy(showSeconds = value) }
        }
        panel.switchRow(R.string.ambient_show_ampm, style.showAmPm) { value ->
            update { it.copy(showAmPm = value) }
        }
    }
    panel.switchRow(R.string.ambient_show_date, style.showDate) { value ->
        update { it.copy(showDate = value) }
    }
    if (style.showDate) {
        panel.chipsRow(
            R.string.ambient_date_style,
            listOf(
                str(R.string.ambient_date_full),
                str(R.string.ambient_date_short),
                str(R.string.ambient_date_numeric),
                str(R.string.ambient_date_weekday),
            ),
            AmbientDateStyle.entries.indexOf(style.dateStyle),
        ) { index ->
            update { it.copy(dateStyle = AmbientDateStyle.entries[index]) }
        }
        panel.switchRow(
            R.string.ambient_date_above_clock, style.dateAboveClock,
        ) { value -> update { it.copy(dateAboveClock = value) } }
        panel.sliderRow(R.string.ambient_date_size, style.dateSizePercent) { value ->
            update(rebuildContent = false) { it.copy(dateSizePercent = value) }
        }
    }
    panel.switchRow(R.string.ambient_show_battery, style.showBattery) { value ->
        update { it.copy(showBattery = value) }
    }
}

internal fun AmbientCustomizeView.buildBackgroundTab() {
    val panel = panel()
    panel.sectionTitle(R.string.ambient_tab_background)
    panel.chipsRow(
        R.string.ambient_background_style,
        listOf(
            str(R.string.ambient_bg_artwork),
            str(R.string.ambient_bg_blur),
            str(R.string.ambient_bg_dim),
            str(R.string.ambient_bg_mono),
            str(R.string.ambient_bg_gradient),
            str(R.string.ambient_bg_solid),
            str(R.string.ambient_bg_card),
        ),
        AmbientBackgroundStyle.entries.indexOf(style.backgroundStyle),
    ) { index ->
        update {
            it.copy(backgroundStyle = AmbientBackgroundStyle.entries[index])
        }
    }
    if (style.backgroundStyle == AmbientBackgroundStyle.BLUR) {
        // Amounts read as absolute percents: thumb position and
        // label agree (50% at the designed strength).
        panel.sliderRow(
            R.string.ambient_blur_amount, style.blurPercent + 50,
            range = 0..100, format = { "$it%" },
        ) { value ->
            update(rebuildContent = false) {
                it.copy(blurPercent = value - 50)
            }
        }
    }
    if (style.backgroundStyle == AmbientBackgroundStyle.GRADIENT) {
        panel.addView(TextView(context).apply {
            text = str(R.string.ambient_gradient)
            setTextColor(Color.WHITE)
            textSize = 15f
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(8)
            }
        })
        val row = LinearLayout(context).apply { orientation = HORIZONTAL }
        for (gradient in AmbientGradients.all) {
            val selected = gradient.id == style.gradientId
            row.addView(FrameLayout(context).apply {
                layoutParams = LayoutParams(dp(52), dp(52)).apply { marginEnd = dp(10) }
                background = AmbientStyleRender.gradientDrawable(gradient).apply {
                    cornerRadius = dp(16).toFloat()
                    if (selected) setStroke(dp(3), Color.WHITE)
                }
                contentDescription = str(gradient.labelRes)
                isClickable = true
                setOnClickListener {
                    if (!selected) update { it.copy(gradientId = gradient.id) }
                }
            })
        }
        panel.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, 0, dp(18), 0)
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(24))
            addView(row)
        })
    }
    if (style.backgroundStyle == AmbientBackgroundStyle.SOLID ||
        style.backgroundStyle == AmbientBackgroundStyle.CARD
    ) {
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
    panel.sliderRow(
        R.string.ambient_scrim, style.scrimPercent + 50,
        range = 0..100, format = { "$it%" },
    ) { value ->
        update(rebuildContent = false) { it.copy(scrimPercent = value - 50) }
    }
    panel.switchRow(R.string.ambient_vignette, style.vignette) { value ->
        update { it.copy(vignette = value) }
    }
    panel.switchRow(
        R.string.ambient_ken_burns, style.kenBurns,
        subtitleRes = R.string.ambient_ken_burns_subtitle,
    ) { value -> update { it.copy(kenBurns = value) } }
    panel.sliderRow(
        R.string.ambient_brightness, style.brightnessPercent,
        // 0..100 so the thumb sits at the labelled percent; the
        // stored value still floors at the minimum brightness.
        range = 0..AmbientStyle.MAX_BRIGHTNESS_PERCENT,
        format = {
            "${it.coerceAtLeast(AmbientStyle.MIN_BRIGHTNESS_PERCENT)}%"
        },
    ) { value ->
        update(rebuildContent = false) {
            it.copy(
                brightnessPercent = value.coerceAtLeast(
                    AmbientStyle.MIN_BRIGHTNESS_PERCENT,
                ),
            )
        }
    }
}

internal fun AmbientCustomizeView.buildEffectsTab() {
    val panel = panel()
    panel.sectionTitle(R.string.ambient_tab_effects)
    panel.switchRow(
        R.string.ambient_glass, style.glassEnabled,
        subtitleRes = R.string.ambient_glass_subtitle,
    ) { value -> update { it.copy(glassEnabled = value) } }
    if (style.glassEnabled) {
        panel.sliderRow(
            R.string.ambient_glass_opacity, style.glassOpacityPercent,
        ) { value ->
            update(rebuildContent = false) { it.copy(glassOpacityPercent = value) }
        }
        panel.sliderRow(
            R.string.ambient_glass_corner, style.glassCornerPercent,
        ) { value ->
            update(rebuildContent = false) { it.copy(glassCornerPercent = value) }
        }
    }
    panel.chipsRow(
        R.string.ambient_text_effect,
        listOf(
            str(R.string.ambient_effect_none),
            str(R.string.ambient_effect_shadow),
            str(R.string.ambient_effect_glow),
        ),
        AmbientTextEffect.entries.indexOf(style.textEffect),
    ) { index ->
        update { it.copy(textEffect = AmbientTextEffect.entries[index]) }
    }
    panel.switchRow(
        R.string.ambient_unfocused_blur, style.unfocusedLyricBlur,
        subtitleRes = R.string.ambient_unfocused_blur_subtitle,
    ) { value -> update { it.copy(unfocusedLyricBlur = value) } }
    panel.chipsRow(
        R.string.ambient_performance,
        listOf(
            str(R.string.ambient_performance_quality),
            str(R.string.ambient_performance_balanced),
            str(R.string.ambient_performance_saver),
        ),
        AmbientPerformanceMode.entries.indexOf(style.performanceMode),
    ) { index ->
        update {
            it.copy(performanceMode = AmbientPerformanceMode.entries[index])
        }
    }
    panel.addView(TextView(context).apply {
        text = str(R.string.ambient_performance_subtitle)
        setTextColor(0x99FFFFFF.toInt())
        textSize = 12f
    })
}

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
