package com.lilybloom.music.lockscreen

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.HORIZONTAL
import android.widget.LinearLayout.LayoutParams
import android.widget.LinearLayout.VERTICAL
import android.widget.Space
import android.widget.TextView
import com.lilybloom.music.R
import java.util.Date
import kotlin.math.abs

internal fun AmbientCustomizeView.renderPreviewClock() {
    if (visibility != View.VISIBLE) return
    previewClock?.text = AmbientStyleRender.clockText(context, style, Date())
    previewDate?.text = AmbientStyleRender.dateText(style, Date())
}

internal fun AmbientCustomizeView.renderPreview() {
    previewBox.removeAllViews()
    previewClock = null
    previewDate = null
    val s = style
    previewBox.setBackgroundColor(
        if (s.backgroundStyle == AmbientBackgroundStyle.CARD) {
            s.backgroundColorArgb
        } else {
            Color.BLACK
        },
    )

    val bg = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }
    when (s.backgroundStyle) {
        AmbientBackgroundStyle.ARTWORK, AmbientBackgroundStyle.CARD ->
            setPreviewArtwork(bg, s, blurred = false, mono = false, dim = false)
        AmbientBackgroundStyle.BLUR ->
            setPreviewArtwork(bg, s, blurred = true, mono = false, dim = false)
        AmbientBackgroundStyle.DIM ->
            setPreviewArtwork(bg, s, blurred = false, mono = false, dim = true)
        AmbientBackgroundStyle.MONO ->
            setPreviewArtwork(bg, s, blurred = false, mono = true, dim = false)
        AmbientBackgroundStyle.GRADIENT -> bg.setImageDrawable(
            AmbientStyleRender.gradientDrawable(AmbientGradients.require(s.gradientId)),
        )
        AmbientBackgroundStyle.SOLID -> bg.setBackgroundColor(s.backgroundColorArgb)
    }
    if (s.backgroundStyle == AmbientBackgroundStyle.CARD) {
        bg.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ).apply {
            marginStart = dp(14)
            marginEnd = dp(14)
            topMargin = dp(14)
            bottomMargin = dp(14)
        }
        bg.clipToOutline = true
        bg.outlineProvider = roundedOutline(dp(24))
    }
    previewBox.addView(bg)
    if (s.backgroundStyle != AmbientBackgroundStyle.SOLID) {
        previewBox.addView(View(context).apply {
            background = AmbientStyleRender.scrimDrawable(s)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        })
    }
    if (s.vignette) {
        previewBox.addView(View(context).apply {
            background = AmbientStyleRender.vignetteDrawable()
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        })
    }

    val textColor = s.textColorArgb
    val clockPanel = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = AmbientStyleRender.gravityOf(s.clockAlign)
        if (s.glassEnabled) {
            background = AmbientStyleRender.glassDrawable(context, s)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = AmbientStyleRender.gravityOf(s.clockAlign)
        }
    }
    val clockView = TextView(context).apply {
        textSize = 40f * s.scale(s.clockSizePercent) *
            if (s.clockStyle == AmbientClockStyle.STACKED) 0.82f else 1f
        setTextColor(s.resolvedClockColorArgb())
        gravity = AmbientStyleRender.textGravityOf(s.clockAlign)
        includeFontPadding = false
        setLineSpacing(0f, 0.95f)
        val (face, fakeBold) = AmbientStyleRender.typefaceFor(
            context, s, clock = true, weight = s.clockWeight.weight,
        )
        typeface = face
        paint.isFakeBoldText = fakeBold
        AmbientStyleRender.applyClockPaint(this, s)
        AmbientStyleRender.applyClockTextEffect(this, s, 10f)
    }
    val dateView = TextView(context).apply {
        textSize = 11f * s.scale(s.dateSizePercent)
        setTextColor(AmbientStyleRender.withAlpha(textColor, 0.9f))
        gravity = AmbientStyleRender.textGravityOf(s.clockAlign)
        includeFontPadding = false
        AmbientStyleRender.applyTextEffect(this, s, 6f)
    }
    previewClock = clockView
    previewDate = dateView
    if (s.showClock && s.showDate && s.dateAboveClock) {
        clockPanel.addView(dateView)
        clockPanel.addView(clockView)
    } else {
        if (s.showClock) clockPanel.addView(clockView)
        if (s.showDate) clockPanel.addView(dateView)
    }

    val lyricPanel = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = AmbientStyleRender.gravityOf(s.lyricAlign)
        if (s.glassEnabled) {
            background = AmbientStyleRender.glassDrawable(context, s)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }
    // One sample language in every slot: alternating the font
    // sample with the preview lyric mixed Japanese and English
    // lines in the same window.
    val previewLine =
        context.getString(R.string.dynamic_island_preview_lyric)
    val sample = List(7) { previewLine }
    val centre = s.lineCount / 2
    for (slot in 0 until s.lineCount) {
        val distance = abs(slot - centre)
        val raw = if (distance == 0) {
            lyricLine?.takeIf { it.isNotBlank() } ?: sample[slot]
        } else {
            sample[slot]
        }
        val line = if (s.uppercaseLyrics) raw.uppercase() else raw
        lyricPanel.addView(TextView(context).apply {
            textSize = when (distance) {
                0 -> 16f
                1 -> 12f
                else -> 11f
            } * s.scale(s.lyricSizePercent)
            gravity = AmbientStyleRender.textGravityOf(s.lyricAlign)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            letterSpacing = s.letterSpacingPercent / 500f
            val weight = when {
                distance == 0 && s.lyricBold -> 700
                distance == 0 -> 500
                else -> 400
            }
            val (face, fakeBold) = AmbientStyleRender.typefaceFor(
                context, s, clock = false, weight = weight,
            )
            typeface = face
            paint.isFakeBoldText = fakeBold
            AmbientStyleRender.applyTextEffect(this, s, 8f)
            if (distance == 0 && s.karaoke) {
                val split = (line.length * 3 / 5).coerceIn(0, line.length)
                val spannable = android.text.SpannableString(line)
                spannable.setSpan(
                    android.text.style.ForegroundColorSpan(
                        AmbientStyleRender.withAlpha(textColor, 0.42f),
                    ),
                    0, line.length,
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                if (split > 0) {
                    spannable.setSpan(
                        android.text.style.ForegroundColorSpan(s.accentColorArgb),
                        0, split,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                text = spannable
            } else {
                text = line
                setTextColor(
                    AmbientStyleRender.withAlpha(
                        textColor,
                        when (distance) {
                            0 -> 1f
                            1 -> 0.82f
                            else -> 0.62f
                        },
                    ),
                )
            }
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp((3 * s.scale(s.lyricLineSpacingPercent)).toInt())
                bottomMargin = dp((3 * s.scale(s.lyricLineSpacingPercent)).toInt())
            }
        })
    }

    val column = LinearLayout(context).apply {
        orientation = VERTICAL
        val side = dp((20 * s.scale(s.edgePaddingPercent)).toInt())
        setPadding(side, dp(12), side, dp(10))
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        addView(clockPanel)
        addView(Space(context), LayoutParams(1, 0, 1f))
        addView(lyricPanel)
        addView(Space(context), LayoutParams(1, 0, 1f))
        if (s.showTitle) {
            addView(TextView(context).apply {
                text = trackTitle.ifBlank {
                    context.getString(R.string.dynamic_island_preview_title)
                }
                setTextColor(textColor)
                textSize = 14f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        if (s.showArtist) {
            addView(TextView(context).apply {
                text = trackArtist.ifBlank {
                    context.getString(R.string.dynamic_island_preview_artist)
                }
                setTextColor(AmbientStyleRender.withAlpha(textColor, 0.8f))
                textSize = 11f
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
        if (s.showProgress && s.progressStyle != AmbientProgressStyle.HIDDEN) {
            val track = FrameLayout(context).apply {
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(
                        when (s.progressStyle) {
                            AmbientProgressStyle.THIN -> 2
                            AmbientProgressStyle.THICK -> 7
                            else -> 4
                        },
                    ),
                ).apply { topMargin = dp(10) }
                background = pillDrawable(
                    AmbientStyleRender.withAlpha(textColor, 0.2f),
                )
            }
            track.addView(View(context).apply {
                layoutParams = FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT)
                background = pillDrawable(s.accentColorArgb)
                post {
                    layoutParams = FrameLayout.LayoutParams(
                        (track.width * 0.45f).toInt(),
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            })
            addView(track)
        }
        addView(previewTransport(s))
    }
    previewBox.addView(column)
    renderPreviewClock()
}

internal fun AmbientCustomizeView.setPreviewArtwork(
    bg: ImageView,
    s: AmbientStyle,
    blurred: Boolean,
    mono: Boolean,
    dim: Boolean,
) {
    val bitmap = artwork
    if (bitmap == null) {
        bg.setImageDrawable(
            AmbientStyleRender.gradientDrawable(AmbientGradients.require(s.gradientId)),
        )
        return
    }
    bg.setImageBitmap(if (blurred) softened(bitmap, s.blurPercent) else bitmap)
    bg.drawable?.isFilterBitmap = true
    bg.colorFilter = when {
        mono -> ColorMatrixColorFilter(
            ColorMatrix().apply { setSaturation(0f) },
        )
        dim -> ColorMatrixColorFilter(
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
}

internal fun AmbientCustomizeView.softened(bitmap: Bitmap, percent: Int): Bitmap {
    if (softenedFor === bitmap && softenedPercent == percent) {
        softened?.let { return it }
    }
    val result = AmbientStyleRender.softenedArtwork(bitmap, percent)
    softenedFor = bitmap
    softenedPercent = percent
    softened = result
    return result
}

internal fun AmbientCustomizeView.previewTransport(s: AmbientStyle): LinearLayout {
    // Shrink the row to the preview width instead of letting the
    // fixed button sizes overlap on narrow phones.
    val designDp = (if (s.showTranslateButton) 32 else 0) +
        (if (s.showFavoriteButton) 32 else 0) + 38 + 46 + 38 +
        (if (s.showShuffleButton) 32 else 0) +
        (if (s.showRomanizationButton) 32 else 0)
    val screenDp = (resources.displayMetrics.widthPixels /
        resources.displayMetrics.density).toInt()
    val availableDp = screenDp - 32 -
        (40 * s.scale(s.edgePaddingPercent)).toInt() -
        if (s.glassEnabled) 20 else 0
    val fit = AmbientStyleRender.fittedTransportScale(
        dp(availableDp), dp(designDp),
    )
    fun button(iconRes: Int, sizeDp: Int, lit: Boolean = false): ImageView =
        ImageView(context).apply {
            val fitted = (sizeDp * fit).toInt().coerceAtLeast(24)
            layoutParams = LayoutParams(dp(fitted), dp(fitted))
            setImageResource(iconRes)
            setColorFilter(s.textColorArgb)
            background = AmbientStyleRender.transportBackground(context, s, lit)
            val pad = dp(fitted / 4)
            setPadding(pad, pad, pad, pad)
        }
    return LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) }
        if (s.glassEnabled) {
            background = AmbientStyleRender.glassDrawable(context, s)
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }
        if (s.showTranslateButton) addView(button(R.drawable.ic_widget_translate, 32))
        if (s.showFavoriteButton) addView(button(R.drawable.ic_widget_star, 32))
        addView(Space(context), LayoutParams(0, 1, 1f))
        addView(button(R.drawable.ic_widget_previous, 38))
        addView(button(R.drawable.ic_widget_pause, 46))
        addView(button(R.drawable.ic_widget_next, 38))
        addView(Space(context), LayoutParams(0, 1, 1f))
        if (s.showShuffleButton) addView(button(R.drawable.ic_widget_shuffle, 32))
        if (s.showRomanizationButton) addView(button(R.drawable.ic_widget_globe, 32))
    }
}

