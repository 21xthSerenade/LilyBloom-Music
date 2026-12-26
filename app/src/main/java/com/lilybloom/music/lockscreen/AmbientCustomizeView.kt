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

    internal var style: AmbientStyle = AmbientStyle()
    internal var artwork: Bitmap? = null
    internal var trackTitle: String = ""
    internal var trackArtist: String = ""
    internal var lyricLine: String? = null

    internal var softenedFor: Bitmap? = null
    internal var softenedPercent: Int = Int.MIN_VALUE
    internal var softened: Bitmap? = null

    private val handler = Handler(Looper.getMainLooper())
    private val previewTick = object : Runnable {
        override fun run() {
            renderPreviewClock()
            handler.postDelayed(this, if (style.showSeconds) 1_000L else 15_000L)
        }
    }

    private enum class Tab { TEMPLATES, CLOCK, BACKGROUND, EFFECTS, FONT, COLOR, MOTION, LAYOUT }

    private var tab: Tab = Tab.TEMPLATES
    internal var expandedColorKey: String? = null

    internal val previewBox: FrameLayout
    private val tabBar: LinearLayout
    private val contentScroll: ScrollView
    internal val content: LinearLayout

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

    internal fun dp(value: Int): Int = AmbientStyleRender.dp(context, value)

    internal fun pillDrawable(color: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(28).toFloat()
            setColor(color)
        }

    internal fun roundedOutline(radiusPx: Int): android.view.ViewOutlineProvider =
        object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radiusPx.toFloat())
            }
        }

    /** One edit: persist, redraw preview, tell the ambient screen. */
    internal fun update(
        rebuildContent: Boolean = true,
        transform: (AmbientStyle) -> AmbientStyle,
    ) {
        style = style.edited(transform)
        AmbientPreferences.setStyle(context, style)
        renderPreview()
        if (rebuildContent) renderContent()
        onStyleChanged?.invoke(style)
    }

    internal fun applyTemplate(template: AmbientTemplate) {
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

    internal fun renderContent() {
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

    internal var previewClock: TextView? = null
    internal var previewDate: TextView? = null

    internal fun panel(): LinearLayout = LinearLayout(context).apply {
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

    internal fun LinearLayout.sectionTitle(labelRes: Int) {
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

    internal fun LinearLayout.switchRow(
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

    internal fun LinearLayout.chipsRow(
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

    internal fun LinearLayout.sliderRow(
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

    internal fun LinearLayout.colorRow(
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

    internal fun str(res: Int): String = context.getString(res)

    internal fun LinearLayout.fontRows(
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

    internal fun fontRow(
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

}
