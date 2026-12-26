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

    /** Whether [style] uses the iOS lock-screen layout. */
    fun isIos(style: AmbientStyle): Boolean =
        style.layoutStyle == AmbientLayoutStyle.IOS

    /** Gap between neighbouring visible transport buttons, every layout. */
    const val TRANSPORT_GAP_DP = 6

    /** Column side padding: the iOS card sits 16dp off each edge. */
    fun sidePaddingDp(style: AmbientStyle): Int =
        if (isIos(style)) {
            16
        } else {
            (28 * style.scale(style.edgePaddingPercent)).toInt()
        }

    /**
     * Bottom padding from the navigation-bar inset read ignoring
     * visibility, so hiding the bars never moves the card: button
     * navigation clears its bar by 10dp, gesture navigation keeps
     * at least 16dp under the iOS card.
     */
    fun bottomPaddingDp(style: AmbientStyle, navInsetDp: Int): Int =
        if (isIos(style)) {
            if (navInsetDp >= BUTTON_NAV_MIN_DP) {
                navInsetDp + 10
            } else {
                maxOf(navInsetDp, 16)
            }
        } else {
            navInsetDp + 26
        }

    private const val BUTTON_NAV_MIN_DP = 32

    /** Clock size: a giant free clock on iOS, the standard size elsewhere. */
    fun clockTextSizeSp(
        style: AmbientStyle,
        standardBaseSp: Float,
        iosBaseSp: Float,
    ): Float {
        val base = if (isIos(style)) iosBaseSp else standardBaseSp
        return base * style.scale(style.clockSizePercent) *
            if (style.clockStyle == AmbientClockStyle.STACKED) 0.82f else 1f
    }

    /** Clock colour: translucent liquid white on iOS, resolved elsewhere. */
    fun clockColorArgb(style: AmbientStyle): Int =
        if (isIos(style)) {
            withAlpha(style.resolvedClockColorArgb(), 0.86f)
        } else {
            style.resolvedClockColorArgb()
        }

    /** Whether the song card wears glass: the iOS card, or glass opted into. */
    fun songCardGlass(style: AmbientStyle): Boolean = style.glassEnabled

    /** Horizontal padding inside a glass song card, zero when transparent. */
    fun songCardSidePaddingDp(style: AmbientStyle): Int =
        if (songCardGlass(style)) 16 else 0

    /** The progress row's end label: remaining on iOS, total elsewhere. */
    fun progressEndLabel(
        style: AmbientStyle,
        positionMs: Long,
        durationMs: Long,
    ): String {
        if (durationMs <= 0L) return ""
        return if (isIos(style)) {
            "-" + formatClockTime(durationMs - positionMs)
        } else {
            formatClockTime(durationMs)
        }
    }

    private fun formatClockTime(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
        val seconds = totalSeconds % 60
        val minutes = (totalSeconds / 60) % 60
        val hours = totalSeconds / 3600
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    /** The wavy played stretch animates only while playing, extras on, on screen. */
    fun waveShouldAnimate(
        style: AmbientStyle,
        isPlaying: Boolean,
        visible: Boolean,
    ): Boolean = isIos(style) && isPlaying && visible && style.extrasAllowed()

    /** Sine offset of the wavy played stretch at [xPx]. */
    fun waveOffsetY(
        xPx: Float,
        wavelengthPx: Float,
        amplitudePx: Float,
        phase: Float,
    ): Float = amplitudePx * kotlin.math.sin(
        (xPx / wavelengthPx) * 2f * kotlin.math.PI.toFloat() - phase,
    )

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
            AmbientDateStyle.SHORT -> "EEE d MMM"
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

    /** Box-blur radius for the backdrop at a signed percent. */
    fun blurRadius(percent: Int): Int =
        (9f + percent.coerceIn(
            AmbientStyle.MIN_PERCENT, AmbientStyle.MAX_PERCENT,
        ) * 0.12f).toInt().coerceIn(3, 15)

    /**
     * The cover blurred smooth. Downscale alone is not blur: the
     * old path shrank the cover and scaled it back up, so the
     * bilinear facets of the tiny grid showed as pixel blocks.
     * Three box passes at working size approximate a Gaussian;
     * the filtered upscale then has no grid left to reveal.
     */
    fun softenedArtwork(bitmap: Bitmap, percent: Int): Bitmap {
        return runCatching {
            val source = if (bitmap.config == Bitmap.Config.HARDWARE) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                bitmap
            }
            val workScale = minOf(
                1f,
                BLUR_WORK_PX.toFloat() / maxOf(source.width, source.height),
            )
            val workWidth = (source.width * workScale).toInt().coerceAtLeast(8)
            val workHeight = (source.height * workScale).toInt().coerceAtLeast(8)
            val work = Bitmap.createScaledBitmap(
                source, workWidth, workHeight, true,
            )
            val pixels = IntArray(workWidth * workHeight)
            work.getPixels(pixels, 0, workWidth, 0, 0, workWidth, workHeight)
            val scratch = IntArray(pixels.size)
            val radius = blurRadius(percent)
            repeat(BLUR_PASSES) {
                boxBlurPass(pixels, scratch, workWidth, workHeight, radius, true)
                boxBlurPass(scratch, pixels, workWidth, workHeight, radius, false)
            }
            val blurred = Bitmap.createBitmap(
                pixels, workWidth, workHeight, Bitmap.Config.ARGB_8888,
            )
            val targetScale = minOf(
                BLUR_TARGET_PX.toFloat() / maxOf(workWidth, workHeight),
                maxOf(1f, bitmap.width.toFloat() / workWidth),
            )
            val softened = Bitmap.createScaledBitmap(
                blurred,
                (workWidth * targetScale).toInt().coerceAtLeast(8),
                (workHeight * targetScale).toInt().coerceAtLeast(8),
                true,
            )
            if (work !== bitmap && work !== softened) work.recycle()
            if (blurred !== softened) blurred.recycle()
            if (source !== bitmap && source !== softened) source.recycle()
            softened
        }.getOrDefault(bitmap)
    }

    /** One running-sum box pass along rows or columns, edges clamped. */
    private fun boxBlurPass(
        source: IntArray,
        target: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        horizontal: Boolean,
    ) {
        val major = if (horizontal) width else height
        val minor = if (horizontal) height else width
        val window = radius * 2 + 1
        val half = window / 2
        repeat(minor) { fixed ->
            fun pixel(at: Int): Int {
                val position = at.coerceIn(0, major - 1)
                return if (horizontal) {
                    source[fixed * width + position]
                } else {
                    source[position * width + fixed]
                }
            }
            var alpha = 0
            var red = 0
            var green = 0
            var blue = 0
            for (offset in -radius..radius) {
                val color = pixel(offset)
                alpha += color ushr 24 and 0xFF
                red += color shr 16 and 0xFF
                green += color shr 8 and 0xFF
                blue += color and 0xFF
            }
            repeat(major) { moving ->
                val index = if (horizontal) {
                    fixed * width + moving
                } else {
                    moving * width + fixed
                }
                target[index] = ((alpha + half) / window shl 24) or
                    ((red + half) / window shl 16) or
                    ((green + half) / window shl 8) or
                    ((blue + half) / window)
                val leaving = pixel(moving - radius)
                val entering = pixel(moving + radius + 1)
                alpha += (entering ushr 24 and 0xFF) -
                    (leaving ushr 24 and 0xFF)
                red += (entering shr 16 and 0xFF) -
                    (leaving shr 16 and 0xFF)
                green += (entering shr 8 and 0xFF) -
                    (leaving shr 8 and 0xFF)
                blue += (entering and 0xFF) - (leaving and 0xFF)
            }
        }
    }

    private const val BLUR_WORK_PX = 192
    private const val BLUR_TARGET_PX = 768
    private const val BLUR_PASSES = 3

    /**
     * Transport button scale so the row fits [availablePx] without
     * overlap. The fixed gaps between visible buttons are budgeted
     * first; only the buttons themselves shrink.
     */
    fun fittedTransportScale(
        availablePx: Int,
        designPx: Int,
        gapPx: Int = 0,
        visibleCount: Int = 1,
    ): Float {
        if (designPx <= 0 || availablePx <= 0) return 1f
        val gapsPx = gapPx * (visibleCount - 1).coerceAtLeast(0)
        val forButtons = (availablePx - gapsPx).coerceAtLeast(1)
        return (forButtons.toFloat() / designPx).coerceIn(0.68f, 1f)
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
        if (isIos(style)) {
            // Artwork stays itself up top; the lower stretch darkens
            // under the lyrics and the glass song card.
            return GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    alpha(0.16f), alpha(0.04f), alpha(0.30f), alpha(0.66f),
                ),
            ).apply { setGradientCenter(0.5f, 0.62f) }
        }
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                alpha(0.55f), alpha(0.20f), alpha(0.35f), alpha(0.85f),
            ),
        ).apply { setGradientCenter(0.5f, 0.45f) }
    }

    fun gradientDrawable(gradient: AmbientGradient): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            gradient.colors.toIntArray(),
        )

    /**
     * Liquid glass for the song card: a translucent white-to-clear
     * gradient with a soft dark foot and a bright hairline edge, so
     * the artwork shows through instead of a dark bordered box.
     */
    fun glassDrawable(
        context: Context,
        style: AmbientStyle,
        cornerBaseDp: Int = 28,
    ): GradientDrawable {
        val strength = style.scale(style.glassOpacityPercent)
        fun tint(argb: Int, baseAlpha: Float): Int =
            withAlpha(argb, (baseAlpha * strength).coerceIn(0.02f, 0.65f))
        val corner = dp(context, cornerBaseDp) *
            style.scale(style.glassCornerPercent)
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                tint(Color.WHITE, 0.34f),
                tint(Color.WHITE, 0.17f),
                tint(Color.WHITE, 0.08f),
                tint(Color.BLACK, 0.24f),
            ),
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = corner
            setStroke(
                dp(context, 1).coerceAtLeast(1),
                withAlpha(Color.WHITE, 0.48f),
            )
        }
    }

    /** The shape behind a transport glyph; [lit] marks an active toggle. */
    fun transportBackground(
        context: Context,
        style: AmbientStyle,
        lit: Boolean,
    ): Drawable {
        // iOS transport is plain glyphs on the card, no button shapes.
        val style = if (isIos(style)) {
            style.copy(transportStyle = AmbientTransportStyle.PLAIN)
        } else {
            style
        }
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
