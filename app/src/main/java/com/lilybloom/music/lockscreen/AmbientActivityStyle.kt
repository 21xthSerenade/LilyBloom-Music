package com.lilybloom.music.lockscreen

import android.animation.ValueAnimator
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.drawable.LayerDrawable
import android.os.BatteryManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.lilybloom.music.R
import kotlinx.coroutines.cancel
import java.util.Date

/** Which small line, if any, hangs under the ambient window's sung line. */

/** One leg of the artwork drift. */
private const val KEN_BURNS_MS = 24_000L

// ---- style ----

/** Draws the listener's [style] onto the screen already built. */
internal fun AmbientActivity.applyStyle() {
    if (!clockInitialized) return
    val text = style.textColorArgb
    window.attributes = window.attributes.apply {
        screenBrightness = style.brightnessPercent / 100f
    }
    applyColumnPadding()
    column.gravity = AmbientStyleRender.gravityOf(style.clockAlign)

    clockPanel.gravity = AmbientStyleRender.gravityOf(style.clockAlign)
    (clockPanel.layoutParams as LinearLayout.LayoutParams).gravity =
        AmbientStyleRender.gravityOf(style.clockAlign)
    clockPanel.removeAllViews()
    if (style.showDate && style.dateAboveClock) clockPanel.addView(date)
    clockPanel.addView(clock)
    if (style.showDate && !style.dateAboveClock) clockPanel.addView(date)
    clock.visibility = if (style.showClock) View.VISIBLE else View.GONE
    clock.textSize = AmbientStyleRender.clockTextSizeSp(style, 64f, 92f)
    clock.setTextColor(AmbientStyleRender.clockColorArgb(style))
    clock.gravity = AmbientStyleRender.textGravityOf(style.clockAlign)
    val (clockFace, clockFakeBold) = AmbientStyleRender.typefaceFor(
        this, style, clock = true, weight = style.clockWeight.weight,
    )
    clock.typeface = clockFace
    clock.paint.isFakeBoldText = clockFakeBold
    AmbientStyleRender.applyClockPaint(clock, style)
    AmbientStyleRender.applyClockTextEffect(clock, style, 12f)
    if (AmbientStyleRender.isIos(style)) {
        // Liquid-glass clock: translucent glyphs floating on the
        // artwork, held readable by shadow alone, never a box.
        clock.setShadowLayer(18f, 0f, 3f, 0x66000000)
        date.setShadowLayer(10f, 0f, 2f, 0x59000000)
    }
    date.visibility = if (style.showDate) View.VISIBLE else View.GONE
    date.textSize = 15f * style.scale(style.dateSizePercent)
    date.setTextColor(withAlpha(text, 0.90f))
    date.gravity = AmbientStyleRender.textGravityOf(style.clockAlign)
    AmbientStyleRender.applyTextEffect(date, style, 8f)
    batteryView.visibility =
        if (style.showBattery) View.VISIBLE else View.GONE
    lastBatteryMinute = -1L

    title.visibility = if (style.showTitle) View.VISIBLE else View.GONE
    title.setTextColor(text)
    title.gravity = Gravity.CENTER
    AmbientStyleRender.applyTextEffect(title, style, 10f)
    artist.setTextColor(withAlpha(text, 0.80f))
    AmbientStyleRender.applyTextEffect(artist, style, 8f)
    if (!style.showArtist) artist.visibility = View.GONE
    elapsed.setTextColor(withAlpha(text, 0.70f))
    duration.setTextColor(withAlpha(text, 0.70f))
    val ios = AmbientStyleRender.isIos(style)
    val progressShown = style.showProgress &&
        style.progressStyle != AmbientProgressStyle.HIDDEN
    arrangeProgressRow(ios, progressShown)
    progress.wavyEnabled = ios
    progress.activeColorArgb = style.accentColorArgb
    progress.inactiveColorArgb = withAlpha(text, 0.32f)
    progress.strokeDp = when (style.progressStyle) {
        AmbientProgressStyle.THIN -> 2.2f
        AmbientProgressStyle.THICK -> 4f
        else -> 3.2f
    }
    progress.waveActive = AmbientStyleRender.waveShouldAnimate(
        style,
        isPlaying = snapshot.isPlaying,
        visible = customizeView?.visibility != View.VISIBLE,
    )
    progress.amplitudeScale = if (progress.waveActive) 1f else 0.45f
    (progress.progressDrawable as? LayerDrawable)
        ?.findDrawableByLayerId(android.R.id.progress)
        ?.mutate()
        ?.setTint(style.accentColorArgb)

    translate.visibility = if (style.showTranslateButton) View.VISIBLE else View.GONE
    globe.visibility = if (style.showRomanizationButton) View.VISIBLE else View.GONE
    shuffle.visibility = if (style.showShuffleButton) View.VISIBLE else View.GONE
    if (!style.showFavoriteButton) {
        like.visibility = View.GONE
    } else if (like.visibility == View.GONE) {
        like.visibility = if (snapshot.canLike) View.VISIBLE else View.INVISIBLE
    }
    for (button in transportButtons) {
        if (button !== translate && button !== globe && button !== shuffle) {
            button.background = AmbientStyleRender.transportBackground(
                this, style, lit = false,
            )
        }
        button.setColorFilter(text)
    }
    closeButton.visibility =
        if (style.showCloseButton) View.VISIBLE else View.GONE
    closeButton.background = AmbientStyleRender.transportBackground(
        this, style, lit = false,
    )
    closeButton.setColorFilter(text)

    // Clock and lyrics float free in every layout; glass, when it
    // is on, belongs to the song card alone.
    clockPanel.background = null
    clockPanel.setPadding(0, 0, 0, 0)
    lyricWindow.background = null
    lyricWindow.setPadding(0, 0, 0, 0)
    transportPanel.background = null
    transportPanel.setPadding(0, 0, 0, 0)
    if (AmbientStyleRender.songCardGlass(style)) {
        songCard.background = AmbientStyleRender.glassDrawable(this, style)
        songCard.setPadding(dp(16), dp(14), dp(16), dp(12))
    } else {
        songCard.background = null
        songCard.setPadding(0, 0, 0, 0)
    }
    fitTransport()
    scrimView.background = AmbientStyleRender.scrimDrawable(style)
    scrimView.visibility =
        if (style.backgroundStyle == AmbientBackgroundStyle.SOLID) {
            View.GONE
        } else {
            View.VISIBLE
        }
    rootLayout.setBackgroundColor(
        if (style.backgroundStyle == AmbientBackgroundStyle.CARD) {
            style.backgroundColorArgb
        } else {
            Color.BLACK
        },
    )

    rebuildLyricSlots()
    setArtwork(artworkBitmap)
    updateKenBurns()
    refreshNotifications()
    lyricWindowKey = null
    updateLyricWindow()
    updateLyricButtons()
    tick()
}

/**
 * Progress and its times: flanking the wavy bar on iOS (elapsed,
 * bar, remaining), stacked under the bar elsewhere. Reparenting is
 * idempotent so style reapplies never duplicate a view.
 */
internal fun AmbientActivity.arrangeProgressRow(ios: Boolean, shown: Boolean) {
    listOf(elapsed, duration, progress).forEach { view ->
        (view.parent as? ViewGroup)?.removeView(view)
    }
    val progressHeight = dp(
        if (ios) {
            18
        } else {
            when (style.progressStyle) {
                AmbientProgressStyle.THIN -> 2
                AmbientProgressStyle.THICK -> 7
                else -> 4
            }
        },
    )
    (progressRow.layoutParams as LinearLayout.LayoutParams).topMargin =
        dp(if (ios) 10 else 18)
    progressRow.visibility = if (shown) View.VISIBLE else View.GONE
    if (ios) {
        elapsed.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        duration.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        progress.layoutParams = LinearLayout.LayoutParams(
            0, progressHeight, 1f,
        ).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        }
        progressRow.addView(elapsed)
        progressRow.addView(progress)
        progressRow.addView(duration)
        timesRow.visibility = View.GONE
    } else {
        progress.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, progressHeight,
        )
        progressRow.addView(progress)
        elapsed.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
        )
        duration.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
        )
        timesRow.addView(elapsed)
        timesRow.addView(duration)
        timesRow.visibility = if (shown) View.VISIBLE else View.GONE
    }
    progress.visibility = if (shown) View.VISIBLE else View.GONE
}

/** Battery percent in the corner, refreshed once a minute. */
internal fun AmbientActivity.updateBattery(nowDate: Date) {
    if (!batteryViewInitialized || !style.showBattery) return
    val minute = nowDate.time / 60_000L
    if (minute == lastBatteryMinute) return
    lastBatteryMinute = minute
    val intent = registerReceiver(
        null, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
    )
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    if (level < 0 || scale <= 0) {
        batteryView.text = ""
        return
    }
    val percent = level * 100 / scale
    batteryView.text = "$percent%"
    batteryView.contentDescription =
        getString(R.string.ambient_battery, percent)
}

/** The slow artwork drift, only where the style and mode allow it. */
internal fun AmbientActivity.updateKenBurns() {
    if (!backgroundInitialized) return
    val wanted = style.kenBurns && style.extrasAllowed() &&
        artworkBitmap != null &&
        style.backgroundStyle != AmbientBackgroundStyle.GRADIENT &&
        style.backgroundStyle != AmbientBackgroundStyle.SOLID &&
        customizeView?.visibility != View.VISIBLE
    if (!wanted) {
        kenBurnsAnimator?.cancel()
        kenBurnsAnimator = null
        background.scaleX = 1f
        background.scaleY = 1f
        return
    }
    if (kenBurnsAnimator?.isRunning == true) return
    kenBurnsAnimator?.cancel()
    kenBurnsAnimator = ValueAnimator.ofFloat(1f, 1.08f).apply {
        duration = KEN_BURNS_MS
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { animator ->
            val scale = animator.animatedValue as Float
            background.scaleX = scale
            background.scaleY = scale
        }
        start()
    }
}

/** The lyric slots at the style's line count, face and size. */
internal fun AmbientActivity.rebuildLyricSlots() {
    val count = style.lineCount
    val centre = count / 2
    val scale = style.scale(style.lyricSizePercent)
    cancelLyricLineTransition()
    lyricWindow.removeAllViews()
    subLyricShown = false
    lyricViews = (0 until count).map { slot ->
        val distance = kotlin.math.abs(slot - centre)
        TextView(this).apply {
            setTextColor(
                withAlpha(
                    style.textColorArgb,
                    when (distance) {
                        0 -> 1f
                        1 -> 0.82f
                        else -> 0.62f
                    },
                ),
            )
            textSize = when (distance) {
                0 -> 25f
                1 -> 17f
                else -> 15f
            } * scale
            val weight = when {
                distance == 0 && style.lyricBold -> 700
                distance == 0 -> 500
                else -> 400
            }
            val (face, fakeBold) = lyricTypeface(weight)
            typeface = face
            paint.isFakeBoldText = fakeBold
            gravity = AmbientStyleRender.textGravityOf(style.lyricAlign)
            letterSpacing = style.letterSpacingPercent / 500f
            maxLines = if (distance == 0) 2 else 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            if (distance == 0) {
                // A long sung line shrinks to fit instead of
                // wrapping one orphan character onto line two.
                setAutoSizeTextTypeUniformWithConfiguration(
                    (15f * scale).toInt().coerceAtLeast(12),
                    (25f * scale).toInt().coerceAtLeast(16),
                    1,
                    android.util.TypedValue.COMPLEX_UNIT_SP,
                )
            }
            AmbientStyleRender.applyTextEffect(this, style, 14f)
            if (distance > 0 && style.unfocusedLyricBlur &&
                style.extrasAllowed() &&
                android.os.Build.VERSION.SDK_INT >= 31
            ) {
                // 6px at these sizes erased the neighbouring
                // lines; 2.5px softens without deleting them.
                setRenderEffect(
                    android.graphics.RenderEffect.createBlurEffect(
                        2.5f, 2.5f, android.graphics.Shader.TileMode.CLAMP,
                    ),
                )
            }
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(
                    (
                        when (distance) {
                            0 -> 64
                            1 -> 34
                            else -> 28
                        } * scale *
                            style.scale(style.lyricLineSpacingPercent)
                        ).toInt().coerceAtLeast(24),
                ),
            )
        }
    }
    centreSlotBaseHeightPx =
        (lyricViews[centre].layoutParams as LinearLayout.LayoutParams).height
    centreSubHeightPx = dp((38 * scale).toInt().coerceAtLeast(28))
    subLyricView = TextView(this).apply {
        setTextColor(withAlpha(style.textColorArgb, 0.85f))
        textSize = 15f * scale
        val (face, fakeBold) = lyricTypeface(400)
        typeface = face
        paint.isFakeBoldText = fakeBold
        gravity = Gravity.TOP or
            AmbientStyleRender.gravityOf(style.lyricAlign)
        letterSpacing = style.letterSpacingPercent / 500f
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        AmbientStyleRender.applyTextEffect(this, style, 12f)
        setPadding(0, dp(2), 0, 0)
        visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            centreSubHeightPx,
        )
    }
    lyricViews.forEachIndexed { slot, view ->
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = AmbientStyleRender.gravityOf(style.lyricAlign)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (view.layoutParams as LinearLayout.LayoutParams).height,
            )
            addView(view)
            if (slot == centre) addView(subLyricView)
        }
        if (slot == centre) centreLyricSlot = container
        lyricWindow.addView(container)
    }
}

/** The chosen lyric face at [weight]: the imported TTF/OTF when that is the choice. */
internal fun AmbientActivity.lyricTypeface(weight: Int): Pair<Typeface, Boolean> =
    AmbientStyleRender.typefaceFor(this, style, clock = false, weight = weight)

/** The backdrop on screen, in whichever style the listener chose. */
internal fun AmbientActivity.setArtwork(bitmap: Bitmap?) {
    artworkBitmap = bitmap
    if (!backgroundInitialized) return
    if (android.os.Build.VERSION.SDK_INT >= 31) {
        background.setRenderEffect(null)
    }
    val card = style.backgroundStyle == AmbientBackgroundStyle.CARD
    background.layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    ).apply {
        if (card) {
            marginStart = dp(16)
            marginEnd = dp(16)
            topMargin = dp(72)
            bottomMargin = dp(16)
        }
    }
    background.clipToOutline = card
    background.outlineProvider = if (card) {
        object : android.view.ViewOutlineProvider() {
            override fun getOutline(
                view: View,
                outline: android.graphics.Outline,
            ) {
                outline.setRoundRect(
                    0, 0, view.width, view.height, dp(32).toFloat(),
                )
            }
        }
    } else {
        android.view.ViewOutlineProvider.BACKGROUND
    }
    background.colorFilter = when (style.backgroundStyle) {
        AmbientBackgroundStyle.MONO -> ColorMatrixColorFilter(
            ColorMatrix().apply { setSaturation(0f) },
        )
        AmbientBackgroundStyle.DIM -> ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0.55f, 0f, 0f, 0f, 0f,
                    0f, 0.55f, 0f, 0f, 0f,
                    0f, 0f, 0.55f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
        else -> null
    }
    when (style.backgroundStyle) {
        AmbientBackgroundStyle.GRADIENT -> background.setImageDrawable(
            AmbientStyleRender.gradientDrawable(
                AmbientGradients.require(style.gradientId),
            ),
        )
        AmbientBackgroundStyle.SOLID -> {
            background.setImageDrawable(null)
            background.setBackgroundColor(style.backgroundColorArgb)
        }
        else -> {
            background.setBackgroundColor(Color.TRANSPARENT)
            if (bitmap == null) {
                background.setImageDrawable(
                    AmbientStyleRender.gradientDrawable(
                        AmbientGradients.require(style.gradientId),
                    ),
                )
            } else {
                val blurred =
                    style.backgroundStyle == AmbientBackgroundStyle.BLUR
                background.setImageBitmap(
                    if (blurred) softened(bitmap) else bitmap,
                )
                background.drawable?.isFilterBitmap = true
            }
        }
    }
    updateKenBurns()
}

/** A cover shrunk until its detail is gone, cached per cover. */
internal fun AmbientActivity.softened(bitmap: Bitmap): Bitmap {
    if (blurredArtworkFor === bitmap &&
        blurredArtworkPercent == style.blurPercent
    ) {
        blurredArtwork?.let { return it }
    }
    val softened = AmbientStyleRender.softenedArtwork(
        bitmap, style.blurPercent,
    )
    blurredArtwork = softened
    blurredArtworkFor = bitmap
    blurredArtworkPercent = style.blurPercent
    return softened
}

internal fun AmbientActivity.withAlpha(argb: Int, alpha: Float): Int =
    Color.argb(
        (alpha.coerceIn(0f, 1f) * 255f).toInt(),
        Color.red(argb),
        Color.green(argb),
        Color.blue(argb),
    )
