package com.lilybloom.music

import com.lilybloom.music.lockscreen.AMBIENT_BACKGROUND_PRESETS
import com.lilybloom.music.lockscreen.AMBIENT_COLOR_PRESETS
import com.lilybloom.music.lockscreen.AmbientAlign
import com.lilybloom.music.lockscreen.AmbientBackgroundStyle
import com.lilybloom.music.lockscreen.AmbientClockStyle
import com.lilybloom.music.lockscreen.AmbientGradients
import com.lilybloom.music.lockscreen.AmbientLayoutStyle
import com.lilybloom.music.lockscreen.AmbientPerformanceMode
import com.lilybloom.music.lockscreen.AmbientDateStyle
import com.lilybloom.music.lockscreen.AmbientProgressStyle
import com.lilybloom.music.lockscreen.AmbientStyle
import com.lilybloom.music.lockscreen.AmbientStyleRender
import com.lilybloom.music.lockscreen.AmbientTransportStyle
import com.lilybloom.music.lockscreen.AmbientTemplates
import com.lilybloom.music.lockscreen.edited
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The ambient template catalog and style rules behind the customizer. */
class AmbientStyleTest {

    @Test
    fun templates_coverEveryMakerLookPlusBloomAndCustom() {
        val ids = AmbientTemplates.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        val expected = listOf(
            "ios", "pixel", "xiaomi", "hyperos", "oppo", "realme",
            "coloros", "originos", "funtouch", "oxygenos", "oneui",
            "nothing", "magicos", "harmonyos", "stock", "bloom", "custom",
        )
        assertEquals(expected, ids)
    }

    @Test
    fun templates_applyDistinctLooks() {
        val base = AmbientStyle()
        val looks = AmbientTemplates.all
            .filter { it.id != AmbientTemplates.CUSTOM_ID }
            .map { template ->
                val applied = AmbientTemplates.apply(template, base)
                assertEquals(template.id, applied.templateId)
                listOf(
                    applied.clockStyle.name,
                    applied.clockAlign.name,
                    applied.clockWeight.name,
                    applied.backgroundStyle.name,
                    applied.gradientId,
                    applied.transportStyle.name,
                    applied.motionStyle.name,
                    applied.fontChoice,
                    applied.accentColorArgb.toString(),
                    applied.glassEnabled.toString(),
                    applied.layoutStyle.name,
                ).joinToString("|")
            }
        assertEquals(looks.size, looks.toSet().size)
    }

    @Test
    fun templates_keepListenerSwitchesAndGestures() {
        val base = AmbientStyle(
            showTranslateButton = false,
            longPressCustomize = false,
            doubleTapToKeyguard = false,
            brightnessPercent = 55,
            performanceMode = AmbientPerformanceMode.SAVER,
        )
        for (template in AmbientTemplates.all) {
            val applied = AmbientTemplates.apply(template, base)
            assertFalse(applied.showTranslateButton)
            assertFalse(applied.longPressCustomize)
            assertFalse(applied.doubleTapToKeyguard)
            assertEquals(55, applied.brightnessPercent)
            assertEquals(
                AmbientPerformanceMode.SAVER, applied.performanceMode,
            )
        }
    }

    @Test
    fun manualEdit_turnsTemplateCustom() {
        val ios = AmbientTemplates.byId("ios")
        assertNotNull(ios)
        val applied = AmbientTemplates.apply(ios!!, AmbientStyle())
        val edited = applied.edited { it.copy(clockSizePercent = 10) }
        assertEquals(AmbientTemplates.CUSTOM_ID, edited.templateId)
        assertEquals(10, edited.clockSizePercent)
    }

    @Test
    fun defaults_preserveShippedLook() {
        val style = AmbientStyle()
        assertEquals(AmbientTemplates.CUSTOM_ID, style.templateId)
        assertEquals(AmbientBackgroundStyle.ARTWORK, style.backgroundStyle)
        assertEquals(AmbientClockStyle.CLASSIC, style.clockStyle)
        assertEquals(AmbientAlign.CENTER, style.clockAlign)
        assertFalse(style.glassEnabled)
        assertEquals(AmbientLayoutStyle.STANDARD, style.layoutStyle)
        assertFalse(style.vignette)
        assertTrue(style.longPressCustomize)
        assertTrue(style.doubleTapToKeyguard)
        assertEquals(20, style.brightnessPercent)
    }

    @Test
    fun sanitized_clampsPercentsAndBrightness() {
        val style = AmbientStyle(
            lyricSizePercent = 400,
            clockSizePercent = -400,
            scrimPercent = 999,
            brightnessPercent = 900,
            lineCount = 4,
            templateId = "no-such-template",
            gradientId = "no-such-gradient",
        ).sanitized()
        assertEquals(AmbientStyle.MAX_PERCENT, style.lyricSizePercent)
        assertEquals(AmbientStyle.MIN_PERCENT, style.clockSizePercent)
        assertEquals(AmbientStyle.MAX_PERCENT, style.scrimPercent)
        assertEquals(
            AmbientStyle.MAX_BRIGHTNESS_PERCENT, style.brightnessPercent,
        )
        assertTrue(style.lineCount in AmbientStyle.LINE_COUNTS)
        assertEquals(AmbientTemplates.CUSTOM_ID, style.templateId)
        assertEquals(AmbientGradients.DEFAULT_ID, style.gradientId)
    }

    @Test
    fun sanitized_keepsLegacyArtworkStyleInStep() {
        val blurred = AmbientStyle(
            backgroundStyle = AmbientBackgroundStyle.BLUR,
        ).sanitized()
        assertEquals(
            com.lilybloom.music.lockscreen.AmbientArtworkStyle.BLUR,
            blurred.artworkStyle,
        )
        val gradient = AmbientStyle(
            backgroundStyle = AmbientBackgroundStyle.GRADIENT,
        ).sanitized()
        assertEquals(
            com.lilybloom.music.lockscreen.AmbientArtworkStyle.FULL,
            gradient.artworkStyle,
        )
    }

    @Test
    fun clockColour_followsTextUntilPinned() {
        val following = AmbientStyle(textColorArgb = 0xFF112233.toInt())
        assertEquals(0xFF112233.toInt(), following.resolvedClockColorArgb())
        val pinned = following.copy(clockColorArgb = 0xFF445566.toInt())
        assertEquals(0xFF445566.toInt(), pinned.resolvedClockColorArgb())
    }

    @Test
    fun gradientsAndPresets_areWellFormed() {
        assertTrue(AmbientGradients.all.size >= 6)
        for (gradient in AmbientGradients.all) {
            assertTrue(gradient.colors.size >= 2)
        }
        assertNotNull(AmbientGradients.byId(AmbientGradients.DEFAULT_ID))
        assertTrue(AMBIENT_COLOR_PRESETS.isNotEmpty())
        assertTrue(AMBIENT_BACKGROUND_PRESETS.isNotEmpty())
    }

    @Test
    fun saverMode_disablesExtras() {
        assertFalse(
            AmbientStyle(performanceMode = AmbientPerformanceMode.SAVER)
                .extrasAllowed(),
        )
        assertTrue(
            AmbientStyle(performanceMode = AmbientPerformanceMode.QUALITY)
                .extrasAllowed(),
        )
    }

    @Test
    fun ambientScreen_wiresLongPressCustomizerAndDoubleTapKeyguard() {
        val source = ambientSource("AmbientActivity.kt")
        assertTrue(source.contains("onLongPress"))
        assertTrue(source.contains("openCustomize()"))
        assertTrue(source.contains("onDoubleTap"))
        assertTrue(source.contains("doubleTapToKeyguard"))
        assertTrue(source.contains("AmbientCustomizeView"))
    }

    @Test
    fun customizer_isFullScreenNotPopupOrSheet() {
        val source = ambientSource("AmbientCustomizeView.kt")
        assertFalse(source.contains("Dialog"))
        assertFalse(source.contains("BottomSheet"))
        assertFalse(source.contains("Popup"))
        assertTrue(source.contains("AmbientTemplates.all"))
    }

    @Test
    fun blurRadius_mapsAbsoluteAmount() {
        assertEquals(3, AmbientStyleRender.blurRadius(-50))
        assertEquals(9, AmbientStyleRender.blurRadius(0))
        assertEquals(15, AmbientStyleRender.blurRadius(50))
    }

    @Test
    fun percentLabels_matchThumbPositions() {
        assertEquals("+0%", AmbientStyleRender.signedPercentLabel(0))
        assertEquals("-20%", AmbientStyleRender.signedPercentLabel(-20))
        assertEquals("0%", AmbientStyleRender.absolutePercentLabel(-50))
        assertEquals("50%", AmbientStyleRender.absolutePercentLabel(0))
        assertEquals("100%", AmbientStyleRender.absolutePercentLabel(50))
    }

    @Test
    fun transportFit_shrinksSevenButtonsIntoPhoneWidth() {
        // 344dp of buttons in a 360dp phone minus padding and pill.
        val scale = AmbientStyleRender.fittedTransportScale(276, 344)
        assertTrue(scale < 0.85f)
        assertTrue(344 * scale <= 276f)
        assertEquals(
            1f, AmbientStyleRender.fittedTransportScale(500, 344), 0.001f,
        )
    }

    @Test
    fun nothingTemplate_isCentredNeutralAndFilled() {
        val applied = AmbientTemplates.apply(
            AmbientTemplates.byId("nothing")!!, AmbientStyle(),
        )
        assertEquals(AmbientAlign.CENTER, applied.clockAlign)
        assertEquals(AmbientAlign.CENTER, applied.lyricAlign)
        assertEquals(AmbientDateStyle.FULL, applied.dateStyle)
        assertTrue(applied.dateAboveClock)
        assertEquals(5, applied.lineCount)
        assertEquals(AmbientTransportStyle.CIRCLE, applied.transportStyle)
        assertEquals(AmbientProgressStyle.BAR, applied.progressStyle)
        assertEquals(0xFFFFFFFF.toInt(), applied.accentColorArgb)
    }

    @Test
    fun ambientScreen_hidesSystemBarsAndCustomizerIsNeutral() {
        val activity = ambientSource("AmbientActivity.kt")
        assertTrue(activity.contains("hideSystemBars()"))
        assertTrue(activity.contains("BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE"))
        assertTrue(activity.contains("fitTransport()"))
        val customize = ambientSource("AmbientCustomizeView.kt")
        assertTrue(customize.contains("PlainSeekBarTrackDrawable"))
        assertFalse(customize.contains("font_preview_sample"))
        assertTrue(customize.contains("WindowInsetsCompat"))
        val settings = ambientSource("AmbientSettings.kt")
        assertFalse(settings.contains("font_preview_sample"))
    }


    @Test
    fun iosTemplate_isIosLayoutCardAndPlainGlyphs() {
        val applied = AmbientTemplates.apply(
            AmbientTemplates.byId("ios")!!, AmbientStyle(),
        )
        assertEquals(AmbientLayoutStyle.IOS, applied.layoutStyle)
        assertTrue(applied.glassEnabled)
        assertTrue(AmbientStyleRender.songCardGlass(applied))
        assertEquals(AmbientTransportStyle.PLAIN, applied.transportStyle)
        assertEquals(AmbientDateStyle.SHORT, applied.dateStyle)
        assertTrue(applied.dateAboveClock)
        assertEquals(AmbientAlign.CENTER, applied.lyricAlign)
        assertEquals(AmbientBackgroundStyle.ARTWORK, applied.backgroundStyle)
        assertFalse(applied.vignette)
    }

    @Test
    fun otherTemplates_areStandardTransparentAndVignetteFree() {
        for (template in AmbientTemplates.all) {
            if (template.id == "ios" ||
                template.id == AmbientTemplates.CUSTOM_ID
            ) {
                continue
            }
            val applied = AmbientTemplates.apply(
                template,
                AmbientStyle(layoutStyle = AmbientLayoutStyle.IOS),
            )
            assertEquals(template.id, AmbientLayoutStyle.STANDARD, applied.layoutStyle)
            assertFalse(template.id, applied.glassEnabled)
            assertFalse(template.id, AmbientStyleRender.songCardGlass(applied))
            assertFalse(template.id, applied.vignette)
        }
    }

    @Test
    fun customAndEdited_preserveLayout() {
        val ios = AmbientTemplates.apply(
            AmbientTemplates.byId("ios")!!, AmbientStyle(),
        )
        val editedIos = ios.edited { it.copy(clockSizePercent = 10) }
        assertEquals(AmbientTemplates.CUSTOM_ID, editedIos.templateId)
        assertEquals(AmbientLayoutStyle.IOS, editedIos.layoutStyle)
        val customFromIos = AmbientTemplates.apply(
            AmbientTemplates.byId(AmbientTemplates.CUSTOM_ID)!!, editedIos,
        )
        assertEquals(AmbientLayoutStyle.IOS, customFromIos.layoutStyle)

        val standard = AmbientTemplates.apply(
            AmbientTemplates.byId("pixel")!!, ios,
        )
        assertEquals(AmbientLayoutStyle.STANDARD, standard.layoutStyle)
        val editedStandard = standard.edited { it.copy(lyricBold = true) }
        assertEquals(AmbientLayoutStyle.STANDARD, editedStandard.layoutStyle)
    }

    @Test
    fun sanitized_migratesSavedIosAndKillsVignette() {
        // A saved iOS template from before the layout field existed.
        val migrated = AmbientStyle(
            templateId = "ios",
            layoutStyle = AmbientLayoutStyle.STANDARD,
            vignette = true,
        ).sanitized()
        assertEquals(AmbientLayoutStyle.IOS, migrated.layoutStyle)
        assertFalse(migrated.vignette)
        val named = AmbientStyle(
            templateId = "pixel",
            layoutStyle = AmbientLayoutStyle.IOS,
            vignette = true,
        ).sanitized()
        assertEquals(AmbientLayoutStyle.STANDARD, named.layoutStyle)
        assertFalse(named.vignette)
        val custom = AmbientStyle(
            templateId = AmbientTemplates.CUSTOM_ID,
            layoutStyle = AmbientLayoutStyle.IOS,
            vignette = true,
        ).sanitized()
        assertEquals(AmbientLayoutStyle.IOS, custom.layoutStyle)
        assertFalse(custom.vignette)
    }

    @Test
    fun iosInsets_cardClearsNavAndSits16FromEdges() {
        val ios = AmbientStyle(layoutStyle = AmbientLayoutStyle.IOS)
        assertEquals(16, AmbientStyleRender.sidePaddingDp(ios))
        // Gesture navigation: at least 16 under the card.
        assertEquals(16, AmbientStyleRender.bottomPaddingDp(ios, 0))
        assertEquals(20, AmbientStyleRender.bottomPaddingDp(ios, 20))
        // Button navigation: the bar plus 10.
        assertEquals(58, AmbientStyleRender.bottomPaddingDp(ios, 48))
        val standard = AmbientStyle()
        assertEquals(28, AmbientStyleRender.sidePaddingDp(standard))
        assertEquals(26, AmbientStyleRender.bottomPaddingDp(standard, 0))
        assertEquals(74, AmbientStyleRender.bottomPaddingDp(standard, 48))
    }

    @Test
    fun iosClock_isGiantAndTranslucent() {
        val ios = AmbientTemplates.apply(
            AmbientTemplates.byId("ios")!!, AmbientStyle(),
        )
        assertEquals(
            92f, AmbientStyleRender.clockTextSizeSp(ios, 64f, 92f), 0.001f,
        )
        assertEquals(
            64f,
            AmbientStyleRender.clockTextSizeSp(AmbientStyle(), 64f, 92f),
            0.001f,
        )
        val alpha = AmbientStyleRender.clockColorArgb(ios) ushr 24
        assertTrue(alpha in 200..235)
        val short = AmbientStyleRender.dateText(
            ios, java.util.Date(1766793600000L),
        )
        assertFalse(short.contains(","))
    }

    @Test
    fun transportFit_budgetsSixDpGapsBetweenVisibleButtons() {
        // iOS card on a 360dp phone: 16 side + 16 card padding a side.
        val available = 360 - 16 * 2 - 16 * 2
        val design = 44 + 44 + 52 + 64 + 52 + 44 + 44
        val scale = AmbientStyleRender.fittedTransportScale(
            available, design,
            gapPx = AmbientStyleRender.TRANSPORT_GAP_DP,
            visibleCount = 7,
        )
        val gaps = AmbientStyleRender.TRANSPORT_GAP_DP * 6
        assertTrue(design * scale + gaps <= available + 0.001f)
        assertEquals(6, AmbientStyleRender.TRANSPORT_GAP_DP)
        // Fewer visible buttons budget fewer gaps.
        val fewer = AmbientStyleRender.fittedTransportScale(
            available, design,
            gapPx = AmbientStyleRender.TRANSPORT_GAP_DP,
            visibleCount = 3,
        )
        assertTrue(fewer > scale)
    }

    @Test
    fun wave_animatesOnlyPlayingExtrasVisibleOnIos() {
        val ios = AmbientStyle(layoutStyle = AmbientLayoutStyle.IOS)
        assertTrue(AmbientStyleRender.waveShouldAnimate(ios, true, true))
        assertFalse(AmbientStyleRender.waveShouldAnimate(ios, false, true))
        assertFalse(AmbientStyleRender.waveShouldAnimate(ios, true, false))
        val saver = ios.copy(
            performanceMode = AmbientPerformanceMode.SAVER,
        )
        assertFalse(AmbientStyleRender.waveShouldAnimate(saver, true, true))
        // The wavy seek is on every layout now, not only iOS.
        assertTrue(
            AmbientStyleRender.waveShouldAnimate(AmbientStyle(), true, true),
        )
        // Sine geometry: zero at the start, peak a quarter wave in.
        assertEquals(
            0f, AmbientStyleRender.waveOffsetY(0f, 100f, 5f, 0f), 0.001f,
        )
        assertEquals(
            5f, AmbientStyleRender.waveOffsetY(25f, 100f, 5f, 0f), 0.001f,
        )
        assertEquals(
            0f,
            AmbientStyleRender.waveOffsetY(
                0f, 100f, 5f, kotlin.math.PI.toFloat(),
            ),
            0.001f,
        )
    }

    @Test
    fun progressEndLabel_remainingOnIosTotalElsewhere() {
        val ios = AmbientStyle(layoutStyle = AmbientLayoutStyle.IOS)
        assertEquals(
            "-2:41",
            AmbientStyleRender.progressEndLabel(ios, 18_000L, 179_000L),
        )
        assertEquals(
            "2:59",
            AmbientStyleRender.progressEndLabel(
                AmbientStyle(), 18_000L, 179_000L,
            ),
        )
        assertEquals(
            "", AmbientStyleRender.progressEndLabel(ios, 0L, 0L),
        )
    }

    @Test
    fun ambientSurfaces_haveNoVignetteOvalOrToggle() {
        val lockscreen = listOf(
            File("app/src/main/java/com/lilybloom/music/lockscreen"),
            File("src/main/java/com/lilybloom/music/lockscreen"),
        ).first { it.exists() }
        val sources = lockscreen.listFiles().orEmpty()
            .filter { it.extension == "kt" }
            .joinToString("\n") { it.readText() }
        assertFalse(sources.contains("vignetteDrawable"))
        assertFalse(sources.contains("ambient_vignette"))
        assertFalse(sources.contains("vignetteView"))
        assertTrue(sources.contains("songCard"))
        assertTrue(sources.contains("AmbientWavyProgress"))
        assertTrue(sources.contains("getInsetsIgnoringVisibility"))
    }

    private fun ambientSource(name: String): String {
        val roots = listOf(
            File("app/src/main/java/com/lilybloom/music/lockscreen"),
            File("src/main/java/com/lilybloom/music/lockscreen"),
        )
        val file = roots.map { File(it, name) }.firstOrNull { it.exists() }
        assertNotNull("missing $name", file)
        val prefix = when (name) {
            "AmbientCustomizeView.kt" -> "AmbientCustomize"
            else -> name.removeSuffix(".kt")
        }
        return file!!.parentFile.listFiles()
            .orEmpty()
            .filter { it.name.startsWith(prefix) && it.extension == "kt" }
            .sortedBy { it.name }
            .joinToString("\n") { it.readText() }
    }
}
