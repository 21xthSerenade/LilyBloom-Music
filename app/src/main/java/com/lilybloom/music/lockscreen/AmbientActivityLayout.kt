package com.lilybloom.music.lockscreen

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.lilybloom.music.R
import com.lilybloom.music.widget.MediaWidgetActions
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.cancel

internal fun AmbientActivity.buildLayout(): View {
    background = ImageView(this).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        scaleType = ImageView.ScaleType.CENTER_CROP
        contentDescription = getString(R.string.widget_artwork)
    }
    scrimView = View(this).apply {
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }
    clock = TextView(this).apply {
        setTextColor(Color.WHITE)
        textSize = 64f
        includeFontPadding = false
        setLineSpacing(0f, 0.95f)
    }
    date = TextView(this).apply {
        setTextColor(0xE6FFFFFF.toInt())
        textSize = 15f
        includeFontPadding = false
    }
    clockPanel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }
    lyricViews = emptyList()
    lyricWindow = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }
    title = TextView(this).apply {
        setTextColor(Color.WHITE)
        textSize = 19f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setShadowLayer(10f, 0f, 1f, 0x66000000)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }
    artist = TextView(this).apply {
        setTextColor(0xCCFFFFFF.toInt())
        textSize = 15f
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        setShadowLayer(8f, 0f, 1f, 0x66000000)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(2) }
    }
    progress = AmbientWavyProgress(this).apply {
        max = MediaWidgetSnapshot.PROGRESS_MAX
        progressDrawable = getDrawable(R.drawable.widget_progress_ambient)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(28),
        )
        onSeekFraction = { fraction -> transport.seekFraction(fraction) }
    }
    elapsed = timeLabel(Gravity.START)
    duration = timeLabel(Gravity.END)
    progressRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(18) }
        addView(progress)
    }
    timesRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(6) }
        addView(elapsed, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(duration, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    translate = ImageButton(this).apply {
        tag = 44
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        setImageResource(R.drawable.ic_widget_translate)
        background = AmbientStyleRender.transportBackground(
            this@buildLayout, style, lit = false,
        )
        val pad = dp(11)
        setPadding(pad, pad, pad, pad)
        setOnClickListener { toggleLyricMode(AmbientLyricMode.TRANSLATED) }
    }
    like = transportButton(R.drawable.ic_widget_star, R.string.like, MediaWidgetActions.ACTION_LIKE, 44)
    shuffle = transportButton(
        R.drawable.ic_widget_shuffle, R.string.shuffle_off, MediaWidgetActions.ACTION_SHUFFLE, 44,
    )
    toggle = transportButton(R.drawable.ic_widget_play, R.string.widget_play, MediaWidgetActions.ACTION_TOGGLE, 64)
    globe = ImageButton(this).apply {
        tag = 44
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        setImageResource(R.drawable.ic_widget_globe)
        background = AmbientStyleRender.transportBackground(
            this@buildLayout, style, lit = false,
        )
        val pad = dp(11)
        setPadding(pad, pad, pad, pad)
        setOnClickListener { toggleLyricMode(AmbientLyricMode.ROMANIZED) }
    }
    transportRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        addView(translate)
        addView(like)
        addView(Space(this@buildLayout), LinearLayout.LayoutParams(0, 1, 1f))
        addView(transportButton(R.drawable.ic_widget_previous, R.string.widget_previous, MediaWidgetActions.ACTION_PREVIOUS, 52))
        addView(toggle)
        addView(transportButton(R.drawable.ic_widget_next, R.string.widget_next, MediaWidgetActions.ACTION_NEXT, 52))
        addView(Space(this@buildLayout), LinearLayout.LayoutParams(0, 1, 1f))
        addView(shuffle)
        addView(globe)
    }
    transportPanel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(8) }
        addView(transportRow)
    }
    transportButtons.clear()
    transportButtons.addAll(
        listOf(translate, like, toggle, shuffle, globe),
    )
    for (index in 0 until transportRow.childCount) {
        (transportRow.getChildAt(index) as? ImageButton)?.let { button ->
            if (button !in transportButtons) transportButtons += button
        }
    }

    notificationRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(10) }
    }

    songCard = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        addView(title)
        addView(artist)
        addView(progressRow)
        addView(timesRow)
        addView(transportPanel)
    }

    column = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(28), dp(28), dp(28), dp(26))
        addView(clockPanel)
        addView(Space(this@buildLayout), LinearLayout.LayoutParams(1, 0, 1f))
        addView(lyricWindow)
        addView(Space(this@buildLayout), LinearLayout.LayoutParams(1, 0, 1f))
        addView(notificationRow)
        addView(songCard)
    }

    closeButton = ImageButton(this).apply {
        setImageResource(R.drawable.ic_island_close)
        background = AmbientStyleRender.transportBackground(
            this@buildLayout, style, lit = false,
        )
        contentDescription = getString(R.string.cancel)
        layoutParams = FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.END).apply {
            topMargin = dp(12)
            marginEnd = dp(16)
        }
        val pad = dp(14)
        setPadding(pad, pad, pad, pad)
        setOnClickListener { closeCleanly() }
    }

    batteryView = TextView(this).apply {
        setTextColor(0xE6FFFFFF.toInt())
        textSize = 13f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setShadowLayer(8f, 0f, 1f, 0x66000000)
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START,
        ).apply {
            topMargin = dp(16)
            marginStart = dp(22)
        }
    }
    hintView = TextView(this).apply {
        text = getString(R.string.ambient_customize_hint)
        setTextColor(Color.WHITE)
        textSize = 13f
        gravity = Gravity.CENTER
        setPadding(dp(18), dp(10), dp(18), dp(10))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(28).toFloat()
            setColor(0x59000000)
            setStroke(dp(1).coerceAtLeast(1), 0x40FFFFFF)
        }
        visibility = View.GONE
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        ).apply {
            bottomMargin = dp(110)
            marginStart = dp(32)
            marginEnd = dp(32)
        }
    }

    rootLayout = FrameLayout(this).apply {
        setBackgroundColor(Color.BLACK)
        addView(this@buildLayout.background)
        addView(scrimView)
        addView(
            column,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        addView(batteryView)
        addView(closeButton)
        addView(hintView)
        val gestures = View.OnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            true
        }
        setOnTouchListener(gestures)
        column.setOnTouchListener(gestures)
    }
    ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout(),
        )
        topInsetPx = bars.top
        navBottomInsetPx = insets.getInsetsIgnoringVisibility(
            WindowInsetsCompat.Type.navigationBars(),
        ).bottom
        applyColumnPadding()
        insets
    }
    return rootLayout
}

internal fun AmbientActivity.timeLabel(gravity: Int): TextView = TextView(this).apply {
    setTextColor(0xB3FFFFFF.toInt())
    textSize = 12f
    this.gravity = gravity
    includeFontPadding = false
}

internal fun AmbientActivity.transportButton(icon: Int, description: Int, action: String, sizeDp: Int): ImageButton =
    ImageButton(this).apply {
        tag = sizeDp
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        setImageResource(icon)
        background = AmbientStyleRender.transportBackground(
            this@transportButton, style, lit = false,
        )
        contentDescription = getString(description)
        val pad = dp(sizeDp / 4)
        setPadding(pad, pad, pad, pad)
        setOnClickListener {
            onTransport(action)
        }
    }
