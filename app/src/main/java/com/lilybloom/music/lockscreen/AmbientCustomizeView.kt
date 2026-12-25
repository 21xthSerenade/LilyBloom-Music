package com.lilybloom.music.lockscreen

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Space
import android.widget.Switch
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.lilybloom.music.R
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import java.util.Date
import kotlin.math.abs

/**
 * Ambient's own full-screen customizer: a live preview over tabbed controls.
 * Opened by long-pressing empty space on the ambient screen; every edit
 * persists at once and redraws the preview and the screen behind it.
 */
class AmbientCustomizeView(context: Context) : LinearLayout(context) {

    /** Fired after every persisted edit so the ambient screen redraws live. */
    var onStyleChanged: ((AmbientStyle) -> Unit)? = null

    /** Fired by the Done button. */
    var onDone: (() -> Unit)? = null

    private var style: AmbientStyle = AmbientStyle()
    private var artwork: Bitmap? = null
    private var trackTitle: String = ""
    private var trackArtist: String = ""
    private var lyricLine: String? = null

    private var softenedFor: Bitmap? = null
    private var softenedPercent: Int = Int.MIN_VALUE
    private var softened: Bitmap? = null

    private val handler = Handler(Looper.getMainLooper())
    private val previewTick = object : Runnable {
        override fun run() {
            renderPreviewClock()
            handler.postDelayed(this, if (style.showSeconds) 1_000L else 15_000L)
        }
    }

    private enum class Tab { TEMPLATES, CLOCK, BACKGROUND, EFFECTS, FONT, COLOR, MOTION, LAYOUT }

    private var tab: Tab = Tab.TEMPLATES
    private var expandedColorKey: String? = null

    private val previewBox: FrameLayout
    private val tabBar: LinearLayout
    private val contentScroll: ScrollView
    private val content: LinearLayout

    init {
        orientation = VERTICAL
        setBackgroundColor(0xFF0E0F13.toInt())
        isClickable = true
        isFocusable = true

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(18), dp(16), dp(6))
            addView(TextView(context).apply {
                text = context.getString(R.string.ambient_customize_title)
                setTextColor(Color.WHITE)
                textSize = 20f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(TextView(context).apply {
                text = context.getString(R.string.done)
                setTextColor(Color.BLACK)
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(9), dp(20), dp(9))
                background = pillDrawable(Color.WHITE)
                isClickable = true
                setOnClickListener { onDone?.invoke() }
            })
        }
        addView(header)

        previewBox = FrameLayout(context).apply {
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(332),
            ).apply {
                marginStart = dp(16)
                marginEnd = dp(16)
                topMargin = dp(8)
                bottomMargin = dp(4)
            }
            clipToOutline = true
            outlineProvider = roundedOutline(dp(28))
        }
        addView(previewBox)

        tabBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            setPadding(0, dp(10), 0, dp(4))
        }
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            // End padding lives on the scroller, not the row, so the
            // first and last tabs are never clipped by the screen edge;
            // the fading edge shows there is more to scroll.
            clipToPadding = false
            setPadding(dp(16), 0, dp(16), 0)
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(24))
            addView(tabBar)
        })

        content = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(16), dp(6), dp(16), dp(36))
        }
        contentScroll = ScrollView(context).apply {
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            )
            addView(content)
        }
        addView(contentScroll)

        // Edge-to-edge window: the header and Done button sit below
        // the status bar (and clear it again when a swipe reveals it
        // transiently), and the controls clear the navigation bar.
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout(),
            )
            header.setPadding(dp(20), dp(18) + bars.top, dp(16), dp(6))
            content.setPadding(dp(16), dp(6), dp(16), dp(36) + bars.bottom)
            insets
        }
    }

    /** Shows the customizer over the ambient screen with its current look. */
    fun show(
        current: AmbientStyle,
        artworkBitmap: Bitmap?,
        title: String,
        artist: String,
        currentLyricLine: String?,
    ) {
        style = current
        artwork = artworkBitmap
        trackTitle = title
        trackArtist = artist
        lyricLine = currentLyricLine
        visibility = View.VISIBLE
        renderPreview()
        renderTabs()
        renderContent()
        handler.removeCallbacks(previewTick)
        handler.postDelayed(previewTick, 15_000L)
    }

    fun hide() {
        visibility = View.GONE
        handler.removeCallbacks(previewTick)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(previewTick)
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int): Int = AmbientStyleRender.dp(context, value)

    private fun pillDrawable(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(28).toFloat()
            setColor(color)
        }

    private fun roundedOutline(radiusPx: Int): android.view.ViewOutlineProvider =
        object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radiusPx.toFloat())
            }
        }

    /** One edit: persist, redraw preview, tell the ambient screen. */
    private fun update(
        rebuildContent: Boolean = true,
        transform: (AmbientStyle) -> AmbientStyle,
    ) {
        style = style.edited(transform)
        AmbientPreferences.setStyle(context, style)
        renderPreview()
        if (rebuildContent) renderContent()
        onStyleChanged?.invoke(style)
    }

    private fun applyTemplate(template: AmbientTemplate) {
        style = AmbientTemplates.apply(template, style)
        AmbientPreferences.setStyle(context, style)
        renderPreview()
        renderContent()
        onStyleChanged?.invoke(style)
    }

    // ---- tabs ----

    private fun renderTabs() {
        tabBar.removeAllViews()
        val labels = listOf(
            Tab.TEMPLATES to R.string.ambient_tab_templates,
            Tab.CLOCK to R.string.ambient_tab_clock,
            Tab.BACKGROUND to R.string.ambient_tab_background,
            Tab.EFFECTS to R.string.ambient_tab_effects,
            Tab.FONT to R.string.ambient_tab_font,
            Tab.COLOR to R.string.ambient_tab_color,
            Tab.MOTION to R.string.ambient_tab_motion,
            Tab.LAYOUT to R.string.ambient_tab_layout,
        )
        var selectedTab: View? = null
        for ((value, labelRes) in labels) {
            val selected = value == tab
            val chip = TextView(context).apply {
                text = context.getString(labelRes)
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(if (selected) Color.BLACK else 0xCCFFFFFF.toInt())
                typeface = Typeface.create(
                    if (selected) "sans-serif-medium" else "sans-serif",
                    Typeface.NORMAL,
                )
                setPadding(dp(16), dp(8), dp(16), dp(8))
                background = pillDrawable(
                    if (selected) Color.WHITE else 0x1FFFFFFF,
                )
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(8) }
                isClickable = true
                setOnClickListener {
                    if (tab != value) {
                        tab = value
                        expandedColorKey = null
                        renderTabs()
                        renderContent()
                        contentScroll.scrollTo(0, 0)
                    }
                }
            }
            if (selected) selectedTab = chip
            tabBar.addView(chip)
        }
        // The selected tab is always fully on screen, never half
        // clipped at either edge.
        selectedTab?.let { chip ->
            (tabBar.parent as? HorizontalScrollView)?.let { scroller ->
                scrollChipIntoView(scroller, chip)
            }
        }
    }

    /** Scrolls [chip] fully into [scroller]'s viewport. */
    private fun scrollChipIntoView(scroller: HorizontalScrollView, chip: View) {
        scroller.post {
            val target = (chip.left - dp(16)).coerceAtLeast(0)
            if (scroller.scrollX != target) scroller.smoothScrollTo(target, 0)
        }
    }

    private fun renderContent() {
        content.removeAllViews()
        when (tab) {
            Tab.TEMPLATES -> buildTemplatesTab()
            Tab.CLOCK -> buildClockTab()
            Tab.BACKGROUND -> buildBackgroundTab()
            Tab.EFFECTS -> buildEffectsTab()
            Tab.FONT -> buildFontTab()
            Tab.COLOR -> buildColorTab()
            Tab.MOTION -> buildMotionTab()
            Tab.LAYOUT -> buildLayoutTab()
        }
    }

    // ---- preview ----

    private var previewClock: TextView? = null
    private var previewDate: TextView? = null

    private fun renderPreviewClock() {
        if (visibility != View.VISIBLE) return
        previewClock?.text = AmbientStyleRender.clockText(context, style, Date())
        previewDate?.text = AmbientStyleRender.dateText(style, Date())
    }

    private fun renderPreview() {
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

    private fun setPreviewArtwork(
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

    private fun softened(bitmap: Bitmap, percent: Int): Bitmap {
        if (softenedFor === bitmap && softenedPercent == percent) {
            softened?.let { return it }
        }
        val result = AmbientStyleRender.softenedArtwork(bitmap, percent)
        softenedFor = bitmap
        softenedPercent = percent
        softened = result
        return result
    }

    private fun previewTransport(s: AmbientStyle): LinearLayout {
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

    // ---- control builders ----

    private fun panel(): LinearLayout = LinearLayout(context).apply {
        orientation = VERTICAL
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(22).toFloat()
            setColor(0x14FFFFFF)
        }
        setPadding(dp(18), dp(14), dp(18), dp(14))
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(14) }
        content.addView(this)
    }

    private fun LinearLayout.sectionTitle(labelRes: Int) {
        addView(TextView(context).apply {
            text = context.getString(labelRes)
            setTextColor(0x99FFFFFF.toInt())
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.08f
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) }
        })
    }

    private fun LinearLayout.switchRow(
        labelRes: Int,
        checked: Boolean,
        subtitleRes: Int? = null,
        onChange: (Boolean) -> Unit,
    ) {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(6)
                bottomMargin = dp(6)
            }
        }
        row.addView(LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(context).apply {
                text = context.getString(labelRes)
                setTextColor(Color.WHITE)
                textSize = 15f
            })
            if (subtitleRes != null) {
                addView(TextView(context).apply {
                    text = context.getString(subtitleRes)
                    setTextColor(0x99FFFFFF.toInt())
                    textSize = 12f
                })
            }
        })
        row.addView(Switch(context).apply {
            isChecked = checked
            showText = false
            // Neutral iOS-style toggle on the dark panel: white track
            // with a dark thumb when on, quiet grey when off. No green.
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(0xFF111318.toInt(), Color.WHITE),
            )
            trackTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Color.WHITE, 0x40FFFFFF),
            )
            setOnCheckedChangeListener { _, value -> onChange(value) }
        })
        row.isClickable = true
        row.setOnClickListener {
            val toggle = row.getChildAt(1) as Switch
            toggle.isChecked = !toggle.isChecked
        }
        addView(row)
    }

    private fun LinearLayout.chipsRow(
        labelRes: Int,
        options: List<String>,
        selectedIndex: Int,
        onSelect: (Int) -> Unit,
    ) {
        addView(TextView(context).apply {
            text = context.getString(labelRes)
            setTextColor(Color.WHITE)
            textSize = 15f
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
        })
        val row = LinearLayout(context).apply { orientation = HORIZONTAL }
        var selectedChip: View? = null
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val chip = TextView(context).apply {
                text = label
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(if (selected) Color.BLACK else 0xCCFFFFFF.toInt())
                typeface = Typeface.create(
                    if (selected) "sans-serif-medium" else "sans-serif",
                    Typeface.NORMAL,
                )
                setPadding(dp(14), dp(7), dp(14), dp(7))
                background = pillDrawable(if (selected) Color.WHITE else 0x1FFFFFFF)
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(8) }
                isClickable = true
                setOnClickListener { if (!selected) onSelect(index) }
            }
            if (selected) selectedChip = chip
            row.addView(chip)
        }
        val scroller = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, 0, dp(18), 0)
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(24))
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
            addView(row)
        }
        addView(scroller)
        selectedChip?.let { scrollChipIntoView(scroller, it) }
    }

    private fun LinearLayout.sliderRow(
        labelRes: Int,
        value: Int,
        range: IntRange = AmbientStyle.MIN_PERCENT..AmbientStyle.MAX_PERCENT,
        format: (Int) -> String = { AmbientStyleRender.signedPercentLabel(it) },
        onChange: (Int) -> Unit,
    ) {
        val head = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        head.addView(TextView(context).apply {
            text = context.getString(labelRes)
            setTextColor(Color.WHITE)
            textSize = 15f
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        val valueLabel = TextView(context).apply {
            text = format(value)
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 14f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        head.addView(valueLabel)
        addView(head)
        addView(SeekBar(context).apply {
            max = range.last - range.first
            progress = value - range.first
            progressTintList = ColorStateList.valueOf(Color.WHITE)
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(4) }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val next = progress + range.first
                    valueLabel.text = format(next)
                    onChange(next)
                }

                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        })
    }

    private fun LinearLayout.colorRow(
        key: String,
        labelRes: Int,
        selectedArgb: Int,
        presets: List<Int>,
        followLabelRes: Int? = null,
        onSelect: (Int) -> Unit,
    ) {
        addView(TextView(context).apply {
            text = context.getString(labelRes)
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
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (followLabelRes != null) {
            val selected = selectedArgb == 0
            row.addView(TextView(context).apply {
                text = context.getString(followLabelRes)
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(if (selected) Color.BLACK else 0xCCFFFFFF.toInt())
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = pillDrawable(if (selected) Color.WHITE else 0x1FFFFFFF)
                layoutParams = LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginEnd = dp(10) }
                isClickable = true
                setOnClickListener { if (!selected) onSelect(0) }
            })
        }
        for (argb in presets) {
            val selected = argb == selectedArgb
            row.addView(FrameLayout(context).apply {
                layoutParams = LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(10) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(argb)
                    setStroke(
                        if (selected) dp(3) else dp(1),
                        if (selected) Color.WHITE else 0x40FFFFFF,
                    )
                }
                isClickable = true
                setOnClickListener { if (!selected) onSelect(argb) }
                if (selected) {
                    addView(TextView(context).apply {
                        text = "✓"
                        gravity = Gravity.CENTER
                        textSize = 16f
                        setTextColor(
                            if (android.graphics.Color.luminance(argb) > 0.5f) {
                                Color.BLACK
                            } else {
                                Color.WHITE
                            },
                        )
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    })
                }
            })
        }
        val customSelected = selectedArgb != 0 && selectedArgb !in presets
        row.addView(FrameLayout(context).apply {
            layoutParams = LayoutParams(dp(38), dp(38))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (customSelected) selectedArgb else 0x33FFFFFF)
                setStroke(
                    if (customSelected) dp(3) else dp(1),
                    if (customSelected) Color.WHITE else 0x40FFFFFF,
                )
            }
            contentDescription = context.getString(R.string.dynamic_island_custom_color)
            isClickable = true
            setOnClickListener {
                expandedColorKey = if (expandedColorKey == key) null else key
                renderContent()
            }
            addView(TextView(context).apply {
                text = "+"
                gravity = Gravity.CENTER
                textSize = 18f
                setTextColor(Color.WHITE)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            })
        })
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, 0, dp(18), 0)
            isHorizontalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(24))
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6) }
            addView(row)
        })
        if (expandedColorKey == key) {
            customColorPanel(
                initialArgb = if (selectedArgb == 0) style.textColorArgb else selectedArgb,
                onPick = onSelect,
            )
        }
    }

    private fun LinearLayout.customColorPanel(
        initialArgb: Int,
        onPick: (Int) -> Unit,
    ) {
        val hsv = FloatArray(3).also { Color.colorToHSV(initialArgb, it) }
        val swatch = View(context).apply {
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40),
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
            background = pillDrawable(initialArgb)
        }
        addView(swatch)
        fun applyHsv() {
            val argb = Color.HSVToColor(hsv)
            swatch.background = pillDrawable(argb)
            onPick(argb)
        }
        sliderRow(
            R.string.dynamic_island_custom_hue, hsv[0].toInt(), 0..360,
            format = { "$it°" },
        ) { hsv[0] = it.toFloat(); applyHsv() }
        sliderRow(
            R.string.dynamic_island_custom_saturation, (hsv[1] * 100).toInt(), 0..100,
            format = { "$it%" },
        ) { hsv[1] = it / 100f; applyHsv() }
        sliderRow(
            R.string.dynamic_island_custom_brightness, (hsv[2] * 100).toInt(), 0..100,
            format = { "$it%" },
        ) { hsv[2] = it / 100f; applyHsv() }
    }

    private fun str(res: Int): String = context.getString(res)

    private fun alignOptions(): List<String> = listOf(
        str(R.string.ambient_align_start),
        str(R.string.ambient_align_center),
        str(R.string.ambient_align_end),
    )

    // ---- tabs content ----

    private fun buildTemplatesTab() {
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

    private fun templateCard(template: AmbientTemplate): LinearLayout {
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

    private fun buildClockTab() {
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

    private fun buildBackgroundTab() {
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

    private fun buildEffectsTab() {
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

    private fun LinearLayout.fontRows(
        labelRes: Int,
        selectedChoice: String,
        includeImported: Boolean,
        onSelect: (String) -> Unit,
    ) {
        addView(TextView(context).apply {
            text = str(labelRes)
            setTextColor(Color.WHITE)
            textSize = 15f
            layoutParams = LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(6)
            }
        })
        if (includeImported && style.fontImportedPath != null) {
            val selected = selectedChoice == ImportedFonts.CHOICE_IMPORTED
            addView(fontRow(
                label = str(R.string.dynamic_island_font_imported),
                choiceId = ImportedFonts.CHOICE_IMPORTED,
                selected = selected,
                onSelect = onSelect,
            ))
        }
        for (font in BuiltInLyricFonts) {
            addView(fontRow(
                label = str(font.labelRes),
                choiceId = font.id,
                selected = font.id == selectedChoice,
                onSelect = onSelect,
            ))
        }
    }

    private fun fontRow(
        label: String,
        choiceId: String,
        selected: Boolean,
        onSelect: (String) -> Unit,
    ): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(if (selected) 0x2EFFFFFF else 0x0FFFFFFF)
            if (selected) setStroke(dp(1), 0x66FFFFFF)
        }
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(8) }
        isClickable = true
        setOnClickListener { if (!selected) onSelect(choiceId) }
        addView(TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 15f
            val previewStyle = style.copy(
                fontChoice = choiceId,
                clockFontChoice = choiceId,
            )
            val (face, fakeBold) = AmbientStyleRender.typefaceFor(
                context, previewStyle, clock = false, weight = 500,
            )
            typeface = face
            paint.isFakeBoldText = fakeBold
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (selected) {
            addView(TextView(context).apply {
                text = "✓"
                setTextColor(Color.WHITE)
                textSize = 16f
            })
        }
    }

    private fun buildFontTab() {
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

    private fun buildColorTab() {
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

    private fun buildMotionTab() {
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

    private fun buildLayoutTab() {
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
}
