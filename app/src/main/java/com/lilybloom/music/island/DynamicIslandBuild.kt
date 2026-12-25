package com.lilybloom.music.island

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.MainActivity
import com.lilybloom.music.R
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.floating.FloatingToggleResult
import com.lilybloom.music.playback.PlaybackService
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import com.lilybloom.music.island.DynamicIslandEngine.Companion.COVER_PLACEHOLDER


internal fun DynamicIslandEngine.rebuild() {
    val settings = DynamicIslandPreferences.settings.value
    lastBuiltSettings = settings
    autoGeometryCache = null
    val palette = palette(settings.expanded)
    val wasAdded = windowAdded
    if (wasAdded) removeWindows()

    cachedExpandedHeightPx = null
    morphGeometryCache = null
    capsuleBox = buildCapsule(settings)
    expandedBox = buildExpanded(settings, palette)
    val geometry = morphGeometry(settings)
    val island = FrameLayout(context).apply {
        background = islandBackground
        clipChildren = true
        clipToPadding = true
        clipToOutline = true
        outlineProvider = islandOutlineProvider
        elevation = dp(10f).toFloat()
        addView(
            capsuleBox,
            FrameLayout.LayoutParams(
                geometry.capsuleWidthPx,
                geometry.capsuleHeightPx,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            ),
        )
        addView(
            expandedBox,
            FrameLayout.LayoutParams(
                geometry.expandedWidthPx,
                geometry.expandedContentHeightPx,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            ),
        )
    }
    islandBox = island
    island.isClickable = true
    island.contentDescription = context.getString(R.string.dynamic_island_expand)
    attachTouch(island)
    attachAccessibility(island)
    windowRoot = island
    val probe = View(context)
    probe.setOnApplyWindowInsetsListener { _, insets ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val statusBarPx = insets.getInsets(WindowInsets.Type.statusBars()).top
            val cutouts = insets.displayCutout?.boundingRects
                ?.filter { it.width() > 0 && it.height() > 0 }
                .orEmpty()
            if (statusBarPx > 0 || cutouts.isNotEmpty()) {
                val measured = geometryFrom(
                    if (statusBarPx > 0) statusBarPx else autoGeometry().statusBarHeightPx,
                    cutouts,
                )
                if (measured != autoGeometryCache) {
                    autoGeometryCache = measured
                    applyProgress()
                }
            }
        }
        insets
    }
    probeView = probe
    lastTitle = ""
    lastHeaderTitle = ""
    lastSubtitle = ""
    lastLyric = ""
    lastLyricKey = ""
    lastNextLyric = ""
    lastPlaying = null
    lastPaintedCoverBitmap = null
    lastElapsedText = null
    lastRemainingText = null
    lastAppliedIsland = null
    lastAppliedExpanded = null
    if (coverBitmap != null && coverForMediaId != lastMediaId) {
        setCoverTransitionBlur(true)
    }
    applyProgress()
    if (wasAdded) addWindows()
}

/** The capsule: cover left of the camera, waveform coloured from the cover right of it. */
internal fun DynamicIslandEngine.buildCapsule(settings: DynamicIslandSettings): LinearLayout {
    val style = settings.mini
    val palette = palette(style)
    val scale = settings.sizeScale
    val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8f * scale), dp(3f * scale), dp(10f * scale), dp(3f * scale))
    }
    if (style.showArtwork) {
        coverView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            val coverDp = minOf(
                24f * scale,
                (autoGeometry().capsuleHeightDp + style.heightAdjustDp - 6f)
                    .coerceAtLeast(14f),
            )
            layoutParams = LinearLayout.LayoutParams(dp(coverDp), dp(coverDp))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(8f * scale).toFloat()
                setColor(COVER_PLACEHOLDER)
            }
            clipToOutline = true
            outlineProvider = roundedOutline(dp(8f * scale).toFloat())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(coverView)
    } else {
        coverView = null
    }
    val showText = style.showLyric || style.showTitle ||
        settings.preset == DynamicIslandPreset.LYRICS
    if (showText) {
        capsuleTitleView = TextView(context).apply {
            setTextColor(palette.onBackground)
            textSize = style.lyricFontSizeSp * scale
            typeface = lyricTypeface(style, bold = true)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            ).apply {
                marginStart = dp(8f * scale)
                marginEnd = dp(8f * scale)
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(capsuleTitleView)
    } else {
        capsuleTitleView = null
        row.addView(
            View(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    1f,
                )
            },
        )
    }
    if (style.showWaveform) {
        waveformView = WaveformView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(36f * scale), dp(20f * scale))
            barColor = artworkColor
            this.style = style.waveformStyle
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(waveformView)
    } else {
        waveformView = null
    }
    return row
}

/** The card the capsule opens into: cover, title and artist with the close mark. */
internal fun DynamicIslandEngine.buildExpanded(
    settings: DynamicIslandSettings,
    palette: IslandPalette,
): LinearLayout {
    val style = settings.expanded
    val scale = settings.sizeScale
    val box = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18f * scale), dp(22f * scale), dp(18f * scale), dp(16f * scale))
    }
    val header = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    if (style.showArtwork) {
        headerCover = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(56f * scale), dp(56f * scale))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12f * scale).toFloat()
                setColor(COVER_PLACEHOLDER)
            }
            clipToOutline = true
            outlineProvider = roundedOutline(dp(12f * scale).toFloat())
            contentDescription = context.getString(R.string.dynamic_island_open_app)
            isClickable = false
            isFocusable = false
        }
        header.addView(headerCover)
    } else {
        headerCover = null
    }
    val headerTexts = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            .apply { if (style.showArtwork) marginStart = dp(12f * scale) }
    }
    headerTitle = if (style.showTitle) {
        TextView(context).apply {
            setTextColor(palette.onBackground)
            textSize = 17f * scale
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }.also { headerTexts.addView(it) }
    } else {
        null
    }
    headerArtist = if (style.showArtist) {
        TextView(context).apply {
            setTextColor(palette.muted)
            textSize = 13f * scale
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }.also { headerTexts.addView(it) }
    } else {
        null
    }
    header.addView(headerTexts)
    if (style.showWaveform) {
        expandedWaveformView = WaveformView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40f * scale), dp(22f * scale))
                .apply { marginStart = dp(6f * scale) }
            barColor = artworkColor
            this.style = style.waveformStyle
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        header.addView(expandedWaveformView)
    } else {
        expandedWaveformView = null
    }
    floatingButton = transportButton(
        R.drawable.ic_floating_lyrics, palette, 34f * scale,
    ).apply {
        contentDescription = context.getString(R.string.floating_lyrics)
        layoutParams = LinearLayout.LayoutParams(dp(34f * scale), dp(34f * scale))
            .apply { marginStart = dp(4f * scale) }
    }
    header.addView(floatingButton)
    closeButton = transportButton(R.drawable.ic_island_close, palette, 34f * scale).apply {
        contentDescription = context.getString(R.string.dynamic_island_collapse)
        layoutParams = LinearLayout.LayoutParams(dp(34f * scale), dp(34f * scale))
            .apply { marginStart = dp(4f * scale) }
    }
    header.addView(closeButton)
    box.addView(header)

    if (style.showLyric) {
        lyricView = TextView(context).apply {
            setTextColor(palette.onBackground)
            textSize = style.lyricFontSizeSp * scale
            typeface = lyricTypeface(style, bold = true)
            minLines = 2
            maxLines = 2
            ellipsize = null
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            val metrics = paint.fontMetricsInt
            val twoRowsPx = (metrics.bottom - metrics.top) +
                (metrics.descent - metrics.ascent + metrics.leading)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                twoRowsPx,
            ).apply { topMargin = dp(12f * scale) }
        }
        box.addView(lyricView)
    } else {
        lyricView = null
    }
    nextLyricView = null

    if (style.showProgress) {
        seekView = SeekView(context).apply {
            trackColor = ColorUtils.setAlphaComponent(palette.onBackground, 64)
            progressColor = palette.onBackground
            this.style = style.progressStyle
            contentDescription = context.getString(R.string.dynamic_island_seek)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(24f * scale),
            ).apply { topMargin = dp(8f * scale) }
        }
        box.addView(seekView)

        val times = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        elapsedView = TextView(context).apply {
            setTextColor(palette.muted)
            textSize = 11f * scale
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        remainingView = TextView(context).apply {
            setTextColor(palette.muted)
            textSize = 11f * scale
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        times.addView(elapsedView)
        times.addView(remainingView)
        box.addView(times)
    } else {
        seekView = null
        elapsedView = null
        remainingView = null
    }

    if (style.showTransport) {
        val transport = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4f * scale) }
        }
        previousButton = transportButton(R.drawable.ic_widget_previous, palette, 44f * scale)
            .apply { contentDescription = context.getString(R.string.dynamic_island_previous) }
        transport.addView(previousButton)
        bigPlayPauseButton = transportButton(R.drawable.ic_widget_pause, palette, 52f * scale)
            .apply { contentDescription = context.getString(R.string.pause) }
        transport.addView(bigPlayPauseButton)
        nextButton = transportButton(R.drawable.ic_widget_next, palette, 44f * scale)
            .apply { contentDescription = context.getString(R.string.dynamic_island_next) }
        transport.addView(nextButton)
        box.addView(transport)
    } else {
        previousButton = null
        bigPlayPauseButton = null
        nextButton = null
    }
    return box
}

internal fun DynamicIslandEngine.transportButton(iconRes: Int, palette: IslandPalette, sizeDp: Float): ImageButton =
    ImageButton(context).apply {
        setImageResource(iconRes)
        setColorFilter(palette.onBackground)
        background = null
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val pad = dp(sizeDp * 0.22f)
        setPadding(pad, pad, pad, pad)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        isClickable = false
        isFocusable = false
    }

internal fun DynamicIslandEngine.roundedOutline(radiusPx: Float) = object : android.view.ViewOutlineProvider() {
    override fun getOutline(view: View, outline: android.graphics.Outline) {
        outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
    }
}
