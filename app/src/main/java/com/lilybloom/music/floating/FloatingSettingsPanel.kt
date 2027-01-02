package com.lilybloom.music.floating

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.lilybloom.music.R
import com.lilybloom.music.floating.FloatingLyricsEngine.FloatingPalette

/** Settings inside the floating popup itself. */
internal fun FloatingLyricsEngine.toggleFloatingSettings() {
    floatingSettingsOpen = !floatingSettingsOpen
    if (floatingSettingsOpen) rebuildFloatingSettingsPanel()
    playerPanel?.visibility = if (floatingSettingsOpen) View.GONE else View.VISIBLE
    floatingSettingsPanel?.visibility = if (floatingSettingsOpen) View.VISIBLE else View.GONE
    resizeHandle?.visibility = if (floatingSettingsOpen) View.GONE else View.VISIBLE
}

internal fun FloatingLyricsEngine.buildFloatingSettingsPanel(
    palette: FloatingPalette,
): LinearLayout = LinearLayout(context).apply {
    orientation = LinearLayout.VERTICAL
    visibility = View.GONE
}

internal fun FloatingLyricsEngine.rebuildFloatingSettingsPanel() {
    val panel = floatingSettingsPanel ?: return
    val style = FloatingLyricsPreferences.style.value
    val palette = palette(style)
    panel.removeAllViews()

    fun label(text: String, size: Float = 15f, muted: Boolean = false) = TextView(context).apply {
        this.text = text
        textSize = size
        setTextColor(if (muted) palette.muted else palette.onBackground)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(14f) }
    }

    val header = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    header.addView(iconButton(
        R.drawable.ic_widget_previous, palette, 40f, R.string.floating_close_popup,
    ) { toggleFloatingSettings() })
    header.addView(TextView(context).apply {
        text = context.getString(R.string.floating_settings)
        textSize = 18f
        setTextColor(palette.onBackground)
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    })
    panel.addView(header)

    val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    val scroll = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        layoutParams = if (style.heightDp > 0) {
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            )
        } else {
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(430f),
            )
        }
        addView(body)
    }
    panel.addView(scroll)

    fun slider(
        titleRes: Int,
        value: Int,
        min: Int,
        max: Int,
        suffix: String,
        onChange: (Int) -> Unit,
    ) {
        val title = label("", 15f)
        fun paint(current: Int) {
            title.text = "${context.getString(titleRes)} · $current$suffix"
        }
        paint(value)
        body.addView(title)
        body.addView(SeekBar(context).apply {
            this.max = max - min
            progress = value - min
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42f),
            )
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val current = min + progress
                    paint(current)
                    onChange(current)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        })
    }

    slider(
        R.string.floating_width, style.widthDp,
        FloatingStyle.MIN_WIDTH_DP, FloatingStyle.MAX_WIDTH_DP, " dp",
    ) { value ->
        FloatingLyricsPreferences.updateStyle(context) { it.copy(widthDp = value) }
    }

    body.addView(label(context.getString(R.string.floating_background)))
    val backgrounds = listOf(
        FloatingBackground.AMOLED to R.string.floating_background_amoled,
        FloatingBackground.AUTOMATIC_ARTWORK to R.string.floating_background_automatic,
        FloatingBackground.ARTWORK_BLUR to R.string.floating_background_blur,
        FloatingBackground.PRESET to R.string.floating_background_preset,
        FloatingBackground.CUSTOM to R.string.floating_background_custom,
    )
    backgrounds.forEach { (selectedBackground, titleRes) ->
        body.addView(TextView(context).apply {
            text = (if (style.background == selectedBackground) "✓ " else "○ ") +
                context.getString(titleRes)
            textSize = 15f
            setTextColor(palette.onBackground)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), 0, dp(12f), 0)
            background = GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(ColorUtils.setAlphaComponent(palette.onBackground, 18))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44f),
            ).apply { topMargin = dp(6f) }
            setOnClickListener {
                FloatingLyricsPreferences.updateStyle(context) { it.copy(background = selectedBackground) }
                rebuildFloatingSettingsPanel()
            }
        })
    }

    if (style.background == FloatingBackground.PRESET) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48f),
            ).apply { topMargin = dp(8f) }
        }
        FloatingStyle.PRESETS.forEach { color ->
            row.addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    if (color == style.presetColorArgb) {
                        setStroke(dp(3f), palette.onBackground)
                    }
                }
                layoutParams = LinearLayout.LayoutParams(dp(30f), dp(30f)).apply {
                    marginEnd = dp(8f)
                }
                setOnClickListener {
                    FloatingLyricsPreferences.updateStyle(context) {
                        it.copy(presetColorArgb = color)
                    }
                    rebuildFloatingSettingsPanel()
                }
            })
        }
        body.addView(row)
    }

    slider(
        R.string.floating_opacity, style.opacityPercent,
        FloatingStyle.MIN_OPACITY_PERCENT, 100, "%",
    ) { value ->
        FloatingLyricsPreferences.updateStyle(context) { it.copy(opacityPercent = value) }
    }
    if (style.background == FloatingBackground.ARTWORK_BLUR) {
        slider(R.string.floating_blur, style.blurPercent, 0, 100, "%") { value ->
            FloatingLyricsPreferences.updateStyle(context) { it.copy(blurPercent = value) }
        }
    }

    fun toggle(titleRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52f),
            ).apply { topMargin = dp(8f) }
        }
        row.addView(TextView(context).apply {
            text = context.getString(titleRes)
            textSize = 15f
            setTextColor(palette.onBackground)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(Switch(context).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        })
        body.addView(row)
    }
    toggle(R.string.floating_lock_touch_through, style.lockTouchThrough) { value ->
        FloatingLyricsPreferences.updateStyle(context) { it.copy(lockTouchThrough = value) }
    }
    toggle(R.string.floating_hide_when_paused, style.hideWhenPaused) { value ->
        FloatingLyricsPreferences.updateStyle(context) { it.copy(hideWhenPaused = value) }
    }

    body.addView(TextView(context).apply {
        text = context.getString(R.string.floating_reset_style)
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(palette.onBackground)
        background = GradientDrawable().apply {
            cornerRadius = dp(999f).toFloat()
            setColor(ColorUtils.setAlphaComponent(palette.onBackground, 24))
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48f),
        ).apply { topMargin = dp(18f); bottomMargin = dp(8f) }
        setOnClickListener {
            FloatingLyricsPreferences.resetStyle(context)
            rebuildFloatingSettingsPanel()
        }
    })
}
