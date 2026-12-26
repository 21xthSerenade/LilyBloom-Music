package com.lilybloom.music.lockscreen

import com.lilybloom.music.R

internal val ambientTemplatesTail: List<AmbientTemplate> = listOf(
    AmbientTemplate(AmbientTemplates.BLOOM_ID, R.string.ambient_template_bloom) { base ->
        base.copy(
                layoutStyle = AmbientLayoutStyle.STANDARD,
            fontChoice = "serif",
            clockFontChoice = "serif",
            lyricSizePercent = 6,
            lineCount = 5,
            lyricAlign = AmbientAlign.CENTER,
            lyricBold = false,
            uppercaseLyrics = false,
            backgroundStyle = AmbientBackgroundStyle.GRADIENT,
            gradientId = "bloom",
            scrimPercent = -5,
            vignette = false,
            kenBurns = true,
            clockStyle = AmbientClockStyle.CLASSIC,
            clockAlign = AmbientAlign.CENTER,
            clockWeight = AmbientClockWeight.MEDIUM,
            clockSizePercent = 14,
            dateStyle = AmbientDateStyle.FULL,
            dateAboveClock = true,
            dateSizePercent = 0,
            glassEnabled = false,
            glassOpacityPercent = 0,
            glassCornerPercent = 35,
            textEffect = AmbientTextEffect.GLOW,
            motionStyle = AmbientMotionStyle.ROLL,
            entranceStyle = AmbientEntranceStyle.RISE,
            transportStyle = AmbientTransportStyle.GLASS,
            progressStyle = AmbientProgressStyle.BAR,
            textColorArgb = 0xFFFFF4F8.toInt(),
            accentColorArgb = 0xFFFFC7D6.toInt(),
            clockColorArgb = 0,
        )
    },
    AmbientTemplate(AmbientTemplates.CUSTOM_ID, R.string.ambient_template_custom) { base -> base },
)

