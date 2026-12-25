package com.lilybloom.music.lockscreen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.widget.TextView
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.builtInTypeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Shared drawing rules for the ambient screen and its previews. */
object AmbientStyleRender {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun withAlpha(argb: Int, alpha: Float): Int =
        Color.argb(
            (alpha.coerceIn(0f, 1f) * 255f).toInt(),
            Color.red(argb),
            Color.green(argb),
            Color.blue(argb),
        )

    /** [from] moved [fraction] of the way to [to], channel by channel. */
    fun blendColors(from: Int, to: Int, fraction: Float): Int {
        fun channel(a: Int, b: Int): Int =
            (a + (b - a) * fraction.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return Color.argb(
            channel(Color.alpha(from), Color.alpha(to)),
            channel(Color.red(from), Color.red(to)),
            channel(Color.green(from), Color.green(to)),
            channel(Color.blue(from), Color.blue(to)),
        )
    }

    fun gravityOf(align: AmbientAlign): Int = when (align) {
        AmbientAlign.START -> Gravity.START
        AmbientAlign.CENTER -> Gravity.CENTER_HORIZONTAL
        AmbientAlign.END -> Gravity.END
    }

    fun textGravityOf(align: AmbientAlign): Int = when (align) {
        AmbientAlign.START -> Gravity.START
        AmbientAlign.CENTER -> Gravity.CENTER
        AmbientAlign.END -> Gravity.END
    }

    /** The chosen face at [weight]; the imported file only ever serves lyrics. */
    fun typefaceFor(
        context: Context,
        style: AmbientStyle,
        clock: Boolean,
        weight: Int,
    ): Pair<Typeface, Boolean> {
        val choice = if (clock) style.clockFontChoice else style.fontChoice
        if (!clock && choice == ImportedFonts.CHOICE_IMPORTED) {
            ImportedFonts.typefaceFor(style.fontImportedPath, weight)
                ?.let { return it }
        }
        val fallbackId = if (clock) {
            AmbientStyle.DEFAULT_CLOCK_FONT_CHOICE
        } else {
            AmbientStyle.DEFAULT_FONT_CHOICE
        }
        val font = BuiltInLyricFonts.firstOrNull { it.id == choice }
            ?: BuiltInLyricFonts.firstOrNull { it.id == fallbackId }
            ?: BuiltInLyricFonts.first()
        return builtInTypeface(context, font, weight)
    }

    /** Whether the phone's own hour cycle is 24-hour. */
    fun is24Hour(context: Context, style: AmbientStyle): Boolean =
        when (style.clockFormat) {
            AmbientClockFormat.H24 -> true
            AmbientClockFormat.H12 -> false
            AmbientClockFormat.AUTO ->
                android.text.format.DateFormat.is24HourFormat(context)
        }

    /** The clock line (or two, stacked) for [date] in the style's format. */
    fun clockText(context: Context, style: AmbientStyle, date: Date): String {
        val h24 = is24Hour(context, style)
        val locale = Locale.getDefault()
        if (style.clockStyle == AmbientClockStyle.STACKED) {
            val hour = SimpleDateFormat(if (h24) "HH" else "h", locale)
                .format(date)
            val minute = SimpleDateFormat("mm", locale).format(date)
            val tail = when {
                style.showSeconds ->
                    ":" + SimpleDateFormat("ss", locale).format(date)
                !h24 && style.showAmPm ->
                    " " + SimpleDateFormat("a", locale).format(date)
                else -> ""
            }
            return "$hour\n$minute$tail"
        }
        val pattern = buildString {
            append(if (h24) "HH:mm" else "h:mm")
            if (style.showSeconds) append(":ss")
            if (!h24 && style.showAmPm) append(" a")
        }
        return SimpleDateFormat(pattern, locale).format(date)
    }

    /** The date line for [date] in the style's shape. */
    fun dateText(style: AmbientStyle, date: Date): String {
        val pattern = when (style.dateStyle) {
            AmbientDateStyle.FULL -> "EEEE, d MMMM"
            AmbientDateStyle.SHORT -> "EEE, d MMM"
            AmbientDateStyle.NUMERIC -> "yyyy-MM-dd"
            AmbientDateStyle.WEEKDAY -> "EEEE"
        }
        return SimpleDateFormat(pattern, Locale.getDefault()).format(date)
    }

    /** Clock paint for the style: outline strokes, mono spacing, minimal air. */
    fun applyClockPaint(view: TextView, style: AmbientStyle) {
        when (style.clockStyle) {
            AmbientClockStyle.OUTLINE -> {
                view.paint.style = Paint.Style.STROKE
                // 0.035 of the text size washed out under any glow or
                // bright artwork; the outline needs a real stroke.
                view.paint.strokeWidth = view.textSize * 0.055f
            }
            else -> view.paint.style = Paint.Style.FILL
        }
        view.letterSpacing = when (style.clockStyle) {
            AmbientClockStyle.MONO -> 0.04f
            AmbientClockStyle.MINIMAL -> 0.18f
            AmbientClockStyle.OUTLINE -> 0.02f
            else -> 0f
        } + style.letterSpacingPercent / 500f
    }

    /** Shadow, glow or nothing on a text view, in the style's colours. */
    fun applyTextEffect(view: TextView, style: AmbientStyle, radius: Float) {
        when (style.textEffect) {
            AmbientTextEffect.NONE -> view.setShadowLayer(0f, 0f, 0f, 0)
            AmbientTextEffect.SHADOW ->
                view.setShadowLayer(radius, 0f, 2f, 0x59000000)
            // A 1.8x radius at 85% accent turned white lyrics into an
            // unreadable halo over bright artwork; keep the glow a
            // tint around the glyphs, not a fog over them.
            AmbientTextEffect.GLOW -> view.setShadowLayer(
                radius * 1.15f, 0f, 0f, withAlpha(style.accentColorArgb, 0.5f),
            )
        }
    }

    /** Clock text effect: glow never sits on an outline clock. */
    fun applyClockTextEffect(view: TextView, style: AmbientStyle, radius: Float) {
        if (style.clockStyle == AmbientClockStyle.OUTLINE &&
            style.textEffect == AmbientTextEffect.GLOW
        ) {
            view.setShadowLayer(radius, 0f, 2f, 0x59000000)
        } else {
            applyTextEffect(view, style, radius)
        }
    }

    /** Downscale factor for the blur backdrop at a signed percent. */
    fun blurDivisor(percent: Int): Int =
        (10f + percent.coerceIn(
            AmbientStyle.MIN_PERCENT, AmbientStyle.MAX_PERCENT,
        ) * 0.16f).toInt().coerceIn(2, 18)

    /**
     * The cover blurred smooth: shrunk, then scaled back up with
     * filtering so the result is soft, never a mosaic of square
     * pixels. The old path handed the tiny bitmap straight to the
     * ImageView, which upscaled it into visible blocks.
     */
    fun softenedArtwork(bitmap: Bitmap, percent: Int): Bitmap {
        val divisor = blurDivisor(percent)
        if (divisor <= 1) return bitmap
        return runCatching {
            val small = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width / divisor).coerceAtLeast(8),
                (bitmap.height / divisor).coerceAtLeast(8),
                true,
            )
            val targetWidth = minOf(bitmap.width, 512)
            val targetHeight = (bitmap.height.toFloat() *
                targetWidth / bitmap.width).toInt().coerceAtLeast(8)
            val softened = Bitmap.createScaledBitmap(
                small, targetWidth, targetHeight, true,
            )
            if (small !== softened && small !== bitmap) small.recycle()
            softened
        }.getOrDefault(bitmap)
    }

    /** Transport button scale so the row fits [availablePx] without overlap. */
    fun fittedTransportScale(availablePx: Int, designPx: Int): Float =
        if (designPx <= 0 || availablePx <= 0) {
            1f
        } else {
            (availablePx.toFloat() / designPx).coerceIn(0.68f, 1f)
        }

    /** A signed adjustment percent, signed at zero too: "+0%". */
    fun signedPercentLabel(value: Int): String =
        if (value >= 0) "+$value%" else "$value%"

    /** A signed percent shown as an absolute amount: -50..50 -> 0..100. */
    fun absolutePercentLabel(signedPercent: Int): String =
        "${signedPercent + 50}%"

    /** The dark gradient over the backdrop, strengthened or eased by the style. */
    fun scrimDrawable(style: AmbientStyle): GradientDrawable {
        val lift = style.scrimPercent / 100f
        fun alpha(base: Float): Int =
            ((base + lift).coerceIn(0f, 1f) * 255f).toInt() shl 24
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                alpha(0.55f), alpha(0.20f), alpha(0.35f), alpha(0.85f),
            ),
        ).apply { setGradientCenter(0.5f, 0.45f) }
    }

    /** The radial darkening at the edges, when the style asks for it. */
    fun vignetteDrawable(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        gradientType = GradientDrawable.RADIAL_GRADIENT
        gradientRadius = 900f
        colors = intArrayOf(0x00000000, 0x00000000, 0x8C000000.toInt())
    }

    fun gradientDrawable(gradient: AmbientGradient): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            gradient.colors.toIntArray(),
        )

    /** A glass panel: dark translucent fill, hairline edge, style corners. */
    fun glassDrawable(context: Context, style: AmbientStyle): GradientDrawable {
        val opacity = (0.14f * style.scale(style.glassOpacityPercent))
            .coerceIn(0.03f, 0.45f)
        val corner = dp(context, 24) * style.scale(style.glassCornerPercent)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = corner
            // Dark fill, not white: a white wash over bright artwork
            // left white clock and lyric text unreadable inside the
            // card. The hairline edge keeps the glass read.
            setColor(withAlpha(Color.BLACK, (opacity + 0.16f).coerceAtMost(0.55f)))
            setStroke(
                dp(context, 1).coerceAtLeast(1),
                withAlpha(Color.WHITE, 0.28f),
            )
        }
    }

    /** The shape behind a transport glyph; [lit] marks an active toggle. */
    fun transportBackground(
        context: Context,
        style: AmbientStyle,
        lit: Boolean,
    ): Drawable {
        if (style.transportStyle == AmbientTransportStyle.PLAIN && !lit) {
            return StateListDrawable().apply {
                addState(
                    intArrayOf(android.R.attr.state_pressed),
                    shapeDrawable(context, style, pressed = true, lit = false),
                )
                addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
            }
        }
        return StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_pressed),
                shapeDrawable(context, style, pressed = true, lit = lit),
            )
            addState(
                intArrayOf(),
                shapeDrawable(context, style, pressed = false, lit = lit),
            )
        }
    }

    private fun shapeDrawable(
        context: Context,
        style: AmbientStyle,
        pressed: Boolean,
        lit: Boolean,
    ): GradientDrawable {
        val fillAlpha = when {
            pressed -> 0.34f
            lit -> 0.30f
            style.transportStyle == AmbientTransportStyle.GLASS -> 0.16f
            style.transportStyle == AmbientTransportStyle.PLAIN -> 0.18f
            else -> 0.10f
        }
        return GradientDrawable().apply {
            when (style.transportStyle) {
                AmbientTransportStyle.CIRCLE,
                AmbientTransportStyle.GLASS,
                AmbientTransportStyle.PLAIN -> shape = GradientDrawable.OVAL
                AmbientTransportStyle.SQUARE -> {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(context, 10).toFloat()
                }
                AmbientTransportStyle.PILL -> {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(context, 28).toFloat()
                }
            }
            setColor(withAlpha(Color.WHITE, fillAlpha))
            if (style.transportStyle == AmbientTransportStyle.GLASS || lit) {
                setStroke(
                    dp(context, 1).coerceAtLeast(1),
                    withAlpha(Color.WHITE, 0.35f),
                )
            }
        }
    }
}
