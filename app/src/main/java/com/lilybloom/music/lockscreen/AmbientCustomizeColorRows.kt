package com.lilybloom.music.lockscreen

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.LinearLayout.HORIZONTAL
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import com.lilybloom.music.R

internal fun AmbientCustomizeView.colorRowImpl(
    layout: LinearLayout,
    key: String,
    labelRes: Int,
    selectedArgb: Int,
    presets: List<Int>,
    followLabelRes: Int? = null,
    onSelect: (Int) -> Unit,
) {
    with(layout) {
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
}

internal fun AmbientCustomizeView.customColorPanelImpl(
    layout: LinearLayout,
    initialArgb: Int,
    onPick: (Int) -> Unit,
) {
    with(layout) {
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
}
