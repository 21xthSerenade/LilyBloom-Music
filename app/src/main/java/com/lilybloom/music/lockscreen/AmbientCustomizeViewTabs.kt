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

internal fun AmbientCustomizeView.dp(value: Int): Int = AmbientStyleRender.dp(context, value)

internal fun AmbientCustomizeView.pillDrawable(color: Int): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(28).toFloat()
        setColor(color)
    }

internal fun AmbientCustomizeView.roundedOutline(radiusPx: Int): android.view.ViewOutlineProvider =
    object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx.toFloat())
        }
    }

internal fun AmbientCustomizeView.applyTemplate(template: AmbientTemplate) {
    style = AmbientTemplates.apply(template, style)
    AmbientPreferences.setStyle(context, style)
    renderPreview()
    renderContent()
    onStyleChanged?.invoke(style)
}

// ---- tabs ----

internal fun AmbientCustomizeView.renderTabs() {
    tabBar.removeAllViews()
    val labels = listOf(
        AmbientCustomizeView.Tab.TEMPLATES to R.string.ambient_tab_templates,
        AmbientCustomizeView.Tab.CLOCK to R.string.ambient_tab_clock,
        AmbientCustomizeView.Tab.BACKGROUND to R.string.ambient_tab_background,
        AmbientCustomizeView.Tab.EFFECTS to R.string.ambient_tab_effects,
        AmbientCustomizeView.Tab.FONT to R.string.ambient_tab_font,
        AmbientCustomizeView.Tab.COLOR to R.string.ambient_tab_color,
        AmbientCustomizeView.Tab.MOTION to R.string.ambient_tab_motion,
        AmbientCustomizeView.Tab.LAYOUT to R.string.ambient_tab_layout,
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
            layoutParams = LinearLayout.LayoutParams(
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
internal fun AmbientCustomizeView.scrollChipIntoView(scroller: HorizontalScrollView, chip: View) {
    scroller.post {
        val target = (chip.left - dp(16)).coerceAtLeast(0)
        if (scroller.scrollX != target) scroller.smoothScrollTo(target, 0)
    }
}

internal fun AmbientCustomizeView.renderContent() {
    content.removeAllViews()
    when (tab) {
        AmbientCustomizeView.Tab.TEMPLATES -> buildTemplatesTab()
        AmbientCustomizeView.Tab.CLOCK -> buildClockTab()
        AmbientCustomizeView.Tab.BACKGROUND -> buildBackgroundTab()
        AmbientCustomizeView.Tab.EFFECTS -> buildEffectsTab()
        AmbientCustomizeView.Tab.FONT -> buildFontTab()
        AmbientCustomizeView.Tab.COLOR -> buildColorTab()
        AmbientCustomizeView.Tab.MOTION -> buildMotionTab()
        AmbientCustomizeView.Tab.LAYOUT -> buildLayoutTab()
    }
}

internal fun AmbientCustomizeView.str(res: Int): String = context.getString(res)

internal fun AmbientCustomizeView.fontRow(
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
    layoutParams = LinearLayout.LayoutParams(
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
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    if (selected) {
        addView(TextView(context).apply {
            text = "✓"
            setTextColor(Color.WHITE)
            textSize = 16f
        })
    }
}
