package com.lilybloom.music.floating

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.AppIcon
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.globalTypeface
import kotlin.math.roundToInt
import com.lilybloom.music.floating.FloatingLyricsEngine.FloatingPalette


internal fun FloatingLyricsEngine.isDark(): Boolean = when (AppSettings.themeMode.value) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM ->
        (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
}

/** The popup's resolved colours, neutral like the rest of the app's chrome. */
internal fun FloatingLyricsEngine.palette(style: FloatingStyle): FloatingPalette {
    val background = when (style.background) {
        FloatingBackground.AMOLED -> Color.BLACK
        FloatingBackground.AUTOMATIC_ARTWORK -> {
            val luminance = (
                0.2126f * Color.red(artworkDominant) +
                    0.7152f * Color.green(artworkDominant) +
                    0.0722f * Color.blue(artworkDominant)
                ).roundToInt().coerceIn(0, 255)
            val grey = Color.rgb(luminance, luminance, luminance)
            ColorUtils.blendARGB(grey, Color.BLACK, 0.82f)
        }
        FloatingBackground.ARTWORK_BLUR -> Color.BLACK
        FloatingBackground.PRESET -> style.presetColorArgb or 0xFF000000.toInt()
        FloatingBackground.CUSTOM -> style.customColorArgb or 0xFF000000.toInt()
    }
    val light = FloatingLyricsPreferences.isLight(background) &&
        style.background != FloatingBackground.ARTWORK_BLUR
    val onBackground = if (light) 0xFF14181D.toInt() else Color.WHITE
    return FloatingPalette(
        background = background,
        onBackground = onBackground,
        muted = ColorUtils.setAlphaComponent(onBackground, 166),
    )
}

/** The shared motion style changed, wherever it was picked: the floating settings. */
internal fun FloatingLyricsEngine.onMotionStyleChanged() {
    if (destroyed) return
    sungSpannable = null
    sungSpannableText = null
    sungSpannableStyle = null
    subSpannable = null
    subSpannableText = null
    lyricRenderKey = ""
    if (popupClosing) {
        popupStyleDirty = true
        return
    }
    lyricView?.requestLayout()
    lyricView?.invalidate()
    refresh()
}

/** Applies the saved style, theme and liquid glass to both windows. */
internal fun FloatingLyricsEngine.applyStyle() {
    if (destroyed) return
    val style = FloatingLyricsPreferences.style.value
    if (popupClosing) {
        popupStyleDirty = true
        return
    }
    bubbleIcon?.setImageResource(AppIcon.current(context).iconRes)
    val params = popupParams
    if (params != null && !popupResizing && applyPopupSize(style)) {
        if (!popupOpen) {
            placeByCentre(params, style.popupXFraction, style.popupYFraction)
            clampPopupOnScreen(params)
        } else {
            clampPopupOnScreen(params)
        }
        updateWindow(popupRoot, params, popupAdded)
        if (popupOpen) placeBubbleAtPopupCorner()
    }
    applyPopupBackground()
    applyTouchThrough()
    applyFonts()
    lyricRenderKey = ""
    refresh()
}

/** The cover shrunk until its detail is gone, cached per cover. */
internal fun FloatingLyricsEngine.blurredArtwork(blurPercent: Int): Bitmap? {
    val source = artworkBitmap ?: return null
    if (blurredArtworkFor === source &&
        blurredArtworkPercent == blurPercent
    ) {
        blurredArtwork?.let { return it }
    }
    // Keep enough pixels for a smooth gradient; the blur itself is a
    // RenderEffect, not a 16 px bitmap stretched over the popup.
    val width = minOf(source.width, 192).coerceAtLeast(8)
    val height = (source.height * width / source.width.coerceAtLeast(1)).coerceAtLeast(8)
    val softened = runCatching {
        Bitmap.createScaledBitmap(source, width, height, true)
    }.getOrDefault(source)
    blurredArtwork = softened
    blurredArtworkFor = source
    blurredArtworkPercent = blurPercent
    return softened
}

internal fun FloatingLyricsEngine.applyPopupBackground() {
    if (popupClosing) {
        popupStyleDirty = true
        return
    }
    val root = popupRoot ?: return
    val style = FloatingLyricsPreferences.style.value
    val palette = palette(style)
    val glass = AppSettings.liquidGlass.value
    val opacity = style.opacityPercent / 100f
    val glassFactor = when {
        !glass -> 1f
        style.background == FloatingBackground.AMOLED -> 1f
        else -> 0.96f
    }
    val surfaceAlpha = (opacity * glassFactor * 255f)
        .roundToInt().coerceIn(0, 255)
    val blurred = style.background == FloatingBackground.ARTWORK_BLUR &&
        artworkBitmap != null
    backgroundArt?.apply {
        visibility = if (blurred) View.VISIBLE else View.GONE
        if (blurred) {
            setImageBitmap(blurredArtwork(style.blurPercent))
            alpha = opacity
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val radius = 4f + style.blurPercent / 100f * 36f
                setRenderEffect(
                    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP),
                )
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(null)
        }
    }
    root.background = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        if (blurred) {
            intArrayOf(
                ColorUtils.setAlphaComponent(
                    Color.BLACK, (surfaceAlpha * 0.45f).roundToInt(),
                ),
                ColorUtils.setAlphaComponent(
                    Color.BLACK, (surfaceAlpha * 0.78f).roundToInt(),
                ),
            )
        } else if (style.background == FloatingBackground.AUTOMATIC_ARTWORK) {
            intArrayOf(
                ColorUtils.setAlphaComponent(palette.background, surfaceAlpha),
                ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(palette.background, Color.BLACK, 0.45f),
                    surfaceAlpha,
                ),
            )
        } else {
            intArrayOf(
                ColorUtils.setAlphaComponent(palette.background, surfaceAlpha),
                ColorUtils.setAlphaComponent(palette.background, surfaceAlpha),
            )
        },
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(26f).toFloat()
        if (glass) {
            setStroke(
                dp(1f),
                ColorUtils.setAlphaComponent(palette.onBackground, 90),
            )
        }
    }
    titleView?.setTextColor(palette.onBackground)
    artistView?.setTextColor(palette.muted)
    for (view in previousLyricViews) view.setTextColor(palette.muted)
    for (view in nextLyricViews) view.setTextColor(palette.muted)
    elapsedView?.setTextColor(palette.muted)
    remainingView?.setTextColor(palette.muted)
    seekView?.apply {
        trackColor = ColorUtils.setAlphaComponent(palette.onBackground, 64)
        progressColor = palette.onBackground
        thumbColor = palette.onBackground
        invalidate()
    }
    for (button in listOf(
        previousButton, playPauseButton, nextButton,
        closeButton, settingsButton,
    )) {
        button?.setColorFilter(palette.onBackground)
    }
    resizeHandle?.apply {
        dotColor = ColorUtils.setAlphaComponent(palette.onBackground, 150)
        activeDotColor = palette.onBackground
        invalidate()
    }
    updateLyricButtons()
}

/** The global lyric face, shared with the player and the studios. */
internal fun FloatingLyricsEngine.applyFonts() {
    if (destroyed) return
    if (popupClosing) {
        popupStyleDirty = true
        return
    }
    val (lyricFace, lyricFakeBold) =
        ImportedFonts.globalTypeface(context, 600)
    val (titleFace, _) = ImportedFonts.globalTypeface(context, 700)
    val (bodyFace, _) = ImportedFonts.globalTypeface(context, 400)
    lyricView?.apply {
        typeface = lyricFace
        paint.isFakeBoldText = lyricFakeBold
    }
    for (view in previousLyricViews) view.typeface = bodyFace
    for (view in nextLyricViews) view.typeface = bodyFace
    subLyricView?.typeface = bodyFace
    titleView?.typeface = titleFace
    artistView?.typeface = bodyFace
}
