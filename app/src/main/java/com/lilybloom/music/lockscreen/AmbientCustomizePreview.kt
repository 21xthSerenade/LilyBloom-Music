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
    val textColor = s.textColorArgb
    // Clock and lyrics float free; glass belongs to the song card.
    val clockPanel = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = AmbientStyleRender.gravityOf(s.clockAlign)
        background = null
        setPadding(0, 0, 0, 0)
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = AmbientStyleRender.gravityOf(s.clockAlign)
        }
    }
    val clockView = TextView(context).apply {
        textSize = AmbientStyleRender.clockTextSizeSp(s, 40f, 56f)
        setTextColor(AmbientStyleRender.clockColorArgb(s))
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
        if (AmbientStyleRender.isIos(s)) {
            setShadowLayer(14f, 0f, 2f, 0x66000000)
        }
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
        background = null
        setPadding(0, 0, 0, 0)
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
        val line = if (s.uppercaseLyrics) raw.uppercase(java.util.Locale.getDefault()) else raw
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

    val ios = AmbientStyleRender.isIos(s)
    val songCard = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        if (AmbientStyleRender.songCardGlass(s)) {
            background = AmbientStyleRender.glassDrawable(
                context, s, cornerBaseDp = 20,
            )
            setPadding(dp(12), dp(10), dp(12), dp(8))
        } else {
            background = null
            setPadding(0, 0, 0, 0)
        }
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
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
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
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            })
        }
        if (s.showProgress && s.progressStyle != AmbientProgressStyle.HIDDEN) {
            val bar = AmbientWavyProgress(context).apply {
                max = 1000
                progress = 450
                wavyEnabled = ios
                waveActive = false
                amplitudeScale = 0.45f
                activeColorArgb = s.accentColorArgb
                inactiveColorArgb =
                    AmbientStyleRender.withAlpha(textColor, 0.32f)
                strokeDp = when (s.progressStyle) {
                    AmbientProgressStyle.THIN -> 2.2f
                    AmbientProgressStyle.THICK -> 4f
                    else -> 3.2f
                }
                progressDrawable =
                    context.getDrawable(R.drawable.widget_progress_ambient)
            }
            fun timeLabel(text: String, gravity: Int) = TextView(context).apply {
                this.text = text
                setTextColor(AmbientStyleRender.withAlpha(textColor, 0.7f))
                textSize = 10f
                this.gravity = gravity
                includeFontPadding = false
            }
            if (ios) {
                addView(LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(8) }
                    addView(timeLabel("0:18", Gravity.START))
                    bar.layoutParams = LayoutParams(0, dp(14), 1f).apply {
                        marginStart = dp(8)
                        marginEnd = dp(8)
                    }
                    addView(bar)
                    addView(timeLabel("-2:41", Gravity.END))
                })
            } else {
                bar.layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(
                        when (s.progressStyle) {
                            AmbientProgressStyle.THIN -> 2
                            AmbientProgressStyle.THICK -> 7
                            else -> 4
                        },
                    ),
                ).apply { topMargin = dp(10) }
                addView(bar)
                addView(LinearLayout(context).apply {
                    orientation = HORIZONTAL
                    layoutParams = LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(4) }
                    addView(
                        timeLabel("0:18", Gravity.START),
                        LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                    )
                    addView(
                        timeLabel("2:59", Gravity.END),
                        LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
                    )
                })
            }
        }
        addView(previewTransport(s))
    }
    val column = LinearLayout(context).apply {
        orientation = VERTICAL
        val side = if (ios) {
            dp(12)
        } else {
            dp((20 * s.scale(s.edgePaddingPercent)).toInt())
        }
        setPadding(side, dp(12), side, dp(10))
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        addView(clockPanel)
        addView(Space(context), LayoutParams(1, 0, 1f))
        addView(lyricPanel)
        addView(Space(context), LayoutParams(1, 0, 1f))
        addView(songCard)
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
    // fixed button sizes overlap on narrow phones. The 6dp gaps
    // between visible buttons are budgeted, never shrunk.
    val ios = AmbientStyleRender.isIos(s)
    val entries = mutableListOf<Pair<Int, Int>?>()
    if (s.showTranslateButton) entries += R.drawable.ic_widget_translate to 32
    if (s.showFavoriteButton) entries += R.drawable.ic_widget_star to 32
    entries += null
    entries += R.drawable.ic_widget_previous to 38
    entries += R.drawable.ic_widget_pause to 46
    entries += R.drawable.ic_widget_next to 38
    entries += null
    if (s.showShuffleButton) entries += R.drawable.ic_widget_shuffle to 32
    if (s.showRomanizationButton) entries += R.drawable.ic_widget_globe to 32
    val visibleCount = entries.count { it != null }
    val designDp = entries.sumOf { it?.second ?: 0 }
    val screenDp = (resources.displayMetrics.widthPixels /
        resources.displayMetrics.density).toInt()
    val columnSideDp = if (ios) {
        12
    } else {
        (20 * s.scale(s.edgePaddingPercent)).toInt()
    }
    val cardPadDp = if (AmbientStyleRender.songCardGlass(s)) 24 else 0
    val availableDp = screenDp - 32 - columnSideDp * 2 - cardPadDp
    val fit = AmbientStyleRender.fittedTransportScale(
        dp(availableDp), dp(designDp),
        dp(AmbientStyleRender.TRANSPORT_GAP_DP), visibleCount,
    )
    fun button(iconRes: Int, sizeDp: Int): ImageView =
        ImageView(context).apply {
            val fitted = (sizeDp * fit).toInt().coerceAtLeast(24)
            layoutParams = LayoutParams(dp(fitted), dp(fitted))
            setImageResource(iconRes)
            setColorFilter(s.textColorArgb)
            background = AmbientStyleRender.transportBackground(
                context, s, lit = false,
            )
            val pad = dp(fitted / 4)
            setPadding(pad, pad, pad, pad)
        }
    return LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        background = null
        setPadding(0, 0, 0, 0)
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(6) }
        var firstButton = true
        for (entry in entries) {
            if (entry == null) {
                addView(Space(context), LayoutParams(0, 1, 1f))
            } else {
                val view = button(entry.first, entry.second)
                if (!firstButton) {
                    (view.layoutParams as LayoutParams).marginStart =
                        dp(AmbientStyleRender.TRANSPORT_GAP_DP)
                }
                firstButton = false
                addView(view)
            }
        }
    }
}
