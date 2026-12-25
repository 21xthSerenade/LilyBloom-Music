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
import com.lilybloom.music.island.DynamicIslandEngine.AutoGeometry
import com.lilybloom.music.island.DynamicIslandEngine.Companion.SIDE_RESERVE_DP
import com.lilybloom.music.island.DynamicIslandEngine.Companion.GLASS_TINT_ALPHA


internal fun DynamicIslandEngine.isDark(): Boolean = when (AppSettings.themeMode.value) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM ->
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
}

/** One state's resolved colours. */
internal fun DynamicIslandEngine.palette(style: IslandStateStyle): IslandPalette {
    val base = when (style.color) {
        DynamicIslandColor.THEME -> if (isDark()) {
            IslandPalette(0xF21C1E24.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF7FE3C3.toInt())
        } else {
            IslandPalette(0xF2FFFFFF.toInt(), 0xFF14181D.toInt(), 0x99000000.toInt(), 0xFF0E7C66.toInt())
        }
        DynamicIslandColor.LILY ->
            IslandPalette(0xF20B3B34.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF7FE3C3.toInt())
        DynamicIslandColor.VIOLET ->
            IslandPalette(0xF22A1B4D.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFC4B5FD.toInt())
        DynamicIslandColor.ROSE ->
            IslandPalette(0xF24A1028.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFFDA4AF.toInt())
        DynamicIslandColor.AMBER ->
            IslandPalette(0xF23D2A08.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFFCD34D.toInt())
        DynamicIslandColor.MIDNIGHT ->
            IslandPalette(0xF20A1128.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF93C5FD.toInt())
        DynamicIslandColor.OCEAN ->
            IslandPalette(0xF2063B4D.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF67E8F9.toInt())
        DynamicIslandColor.FOREST ->
            IslandPalette(0xF2142E1B.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF86EFAC.toInt())
        DynamicIslandColor.SUNSET ->
            IslandPalette(0xF24A1E0B.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFFDBA74.toInt())
        DynamicIslandColor.GRAPE ->
            IslandPalette(0xF2350B4D.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFE9D5FF.toInt())
        DynamicIslandColor.CANDY ->
            IslandPalette(0xF2FCE7F3.toInt(), 0xFF500724.toInt(), 0x99500724.toInt(), 0xFFDB2777.toInt())
        DynamicIslandColor.SAND ->
            IslandPalette(0xF2F5EFE0.toInt(), 0xFF3E2F16.toInt(), 0x993E2F16.toInt(), 0xFFB45309.toInt())
        DynamicIslandColor.SLATE ->
            IslandPalette(0xF2334155.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFCBD5E1.toInt())
        DynamicIslandColor.CRIMSON ->
            IslandPalette(0xF24C0519.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFFDA4AF.toInt())
        DynamicIslandColor.TEAL ->
            IslandPalette(0xF2042F2E.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF5EEAD4.toInt())
        DynamicIslandColor.CUSTOM -> {
            val background = style.customColorArgb or 0xFF000000.toInt()
            val light = ColorUtils.calculateLuminance(background) > 0.45
            if (light) {
                IslandPalette(
                    background, 0xFF14181D.toInt(), 0x9914181D.toInt(),
                    ColorUtils.blendARGB(background, Color.BLACK, 0.45f),
                )
            } else {
                IslandPalette(
                    background, Color.WHITE, 0xB3FFFFFF.toInt(),
                    ColorUtils.blendARGB(background, Color.WHITE, 0.55f),
                )
            }
        }
        DynamicIslandColor.MONO ->
            IslandPalette(Color.BLACK, Color.WHITE, 0xB3FFFFFF.toInt(), Color.WHITE)
    }
    if (!style.liquidGlass) return base
    return base.copy(
        background = ColorUtils.setAlphaComponent(base.background, GLASS_TINT_ALPHA),
    )
}

/** The lyric typeface for one state, imported font included. */
internal fun DynamicIslandEngine.lyricTypeface(style: IslandStateStyle, bold: Boolean): Typeface =
    when (style.lyricFont) {
        IslandLyricFont.DEFAULT ->
            if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        IslandLyricFont.SERIF -> Typeface.create(
            Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL,
        )
        IslandLyricFont.MONOSPACE -> Typeface.create(
            Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL,
        )
        IslandLyricFont.CONDENSED -> Typeface.create(
            "sans-serif-condensed", if (bold) Typeface.BOLD else Typeface.NORMAL,
        )
        IslandLyricFont.LIGHT -> Typeface.create(
            "sans-serif-light", if (bold) Typeface.BOLD else Typeface.NORMAL,
        )
        IslandLyricFont.MEDIUM -> Typeface.create(
            "sans-serif-medium", if (bold) Typeface.BOLD else Typeface.NORMAL,
        )
        IslandLyricFont.BOLD -> Typeface.create(
            "sans-serif", Typeface.BOLD,
        )
        IslandLyricFont.BLACK -> Typeface.create(
            "sans-serif-black", if (bold) Typeface.BOLD else Typeface.NORMAL,
        )
        IslandLyricFont.CASUAL -> Typeface.create(
            "casual", if (bold) Typeface.BOLD else Typeface.NORMAL,
        )
        IslandLyricFont.CURSIVE -> Typeface.create(
            "cursive", if (bold) Typeface.BOLD else Typeface.NORMAL,
        )
        IslandLyricFont.SF_PRO -> runCatching {
            ResourcesCompat.getFont(
                context,
                if (bold) R.font.sf_pro_display_bold else R.font.sf_pro_display_regular,
            )
        }.getOrNull() ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        IslandLyricFont.CORMORANT -> runCatching {
            ResourcesCompat.getFont(
                context,
                if (bold) {
                    R.font.cormorant_garamond_bold
                } else {
                    R.font.cormorant_garamond_regular
                },
            )
        }.getOrNull() ?: Typeface.SERIF
        IslandLyricFont.IMPORTED ->
            IslandImportedFont.selectedTypeface(context)
                ?.let { imported ->
                    if (bold) Typeface.create(imported, Typeface.BOLD) else imported
                }
                ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

internal fun DynamicIslandEngine.dp(value: Float): Int =
    (value * context.resources.displayMetrics.density).roundToInt()

internal fun DynamicIslandEngine.screenWidthPx(): Int = context.resources.displayMetrics.widthPixels

internal fun DynamicIslandEngine.screenWidthDp(): Float =
    screenWidthPx() / context.resources.displayMetrics.density

/** A framework dimen in px, or [fallbackPx] when the OEM has none. */
internal fun DynamicIslandEngine.androidDimenPx(name: String, fallbackPx: Int = 0): Int {
    val resId = context.resources.getIdentifier(name, "dimen", "android")
    if (resId == 0) return fallbackPx
    return runCatching {
        context.resources.getDimensionPixelSize(resId)
    }.getOrDefault(fallbackPx)
}

internal fun DynamicIslandEngine.autoGeometry(): AutoGeometry =
    autoGeometryCache ?: readAutoGeometry().also { autoGeometryCache = it }

/** Geometry from the display itself: cutout rects and status bar inset. */
internal fun DynamicIslandEngine.readAutoGeometry(): AutoGeometry {
    var statusBarPx = 0
    var cutouts: List<Rect> = emptyList()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            val insets = windowManager.maximumWindowMetrics.windowInsets
            statusBarPx = insets.getInsets(WindowInsets.Type.statusBars()).top
            cutouts = insets.displayCutout?.boundingRects
                ?.filter { it.width() > 0 && it.height() > 0 }
                .orEmpty()
        }
    }
    if (statusBarPx <= 0) statusBarPx = androidDimenPx("status_bar_height")
    if (statusBarPx <= 0) statusBarPx = dp(24f)
    return geometryFrom(statusBarPx, cutouts)
}

internal fun DynamicIslandEngine.geometryFrom(statusBarPx: Int, cutouts: List<Rect>): AutoGeometry {
    val density = context.resources.displayMetrics.density
    val statusBarDp = statusBarPx / density
    val screenCentreX = screenWidthPx() / 2
    val camera = cutouts
        .filter { it.top <= statusBarPx + dp(8f) }
        .minByOrNull { abs(it.centerX() - screenCentreX) + it.top }
    val cutoutWidthDp = camera?.let { it.width() / density } ?: 0f
    val cameraDiameterDp = camera?.let {
        minOf(it.width(), it.height()) / density
    } ?: 0f
    val cameraCentreYPx = camera?.let {
        if (it.top <= dp(2f) && it.height() > it.width()) {
            it.bottom - it.width() / 2
        } else {
            it.centerY()
        }
    }
    val heightDp = maxOf(cameraDiameterDp + 8f, minOf(statusBarDp - 6f, 32f))
        .coerceIn(30f, 36f)
    val widthDp = if (camera != null) {
        (cutoutWidthDp + 116f).coerceIn(144f, 208f)
    } else {
        176f
    }
    val heightPx = dp(heightDp)
    val topPx = if (cameraCentreYPx != null) {
        (cameraCentreYPx - heightPx / 2).coerceAtLeast(0)
    } else {
        ((statusBarPx - heightPx) / 2).coerceAtLeast(0)
    }
    return AutoGeometry(
        centerXPx = camera?.centerX() ?: screenCentreX,
        topPx = topPx,
        capsuleWidthDp = widthDp,
        capsuleHeightDp = heightDp,
        statusBarHeightPx = statusBarPx,
        shadeTouchBottomPx = maxOf(
            statusBarPx,
            androidDimenPx("status_bar_height"),
        ),
        cutoutBottomPx = camera?.bottom ?: 0,
    )
}

/** Capsule size in dp: the automatic size, shaped by preset and the listener's size. */
internal fun DynamicIslandEngine.capsuleSizeDp(settings: DynamicIslandSettings): Pair<Float, Float> {
    val auto = autoGeometry()
    val presetFactor = when (settings.preset) {
        DynamicIslandPreset.PILL -> 1f
        DynamicIslandPreset.LYRICS -> 1.35f
        DynamicIslandPreset.COMPACT -> 0.62f
    }
    val maxWidth = if (settings.position == DynamicIslandPosition.TOP_CENTER) {
        screenWidthDp() - 2f * SIDE_RESERVE_DP
    } else {
        screenWidthDp() - 24f
    }
    val width = (auto.capsuleWidthDp * presetFactor * settings.sizeScale +
        settings.mini.widthAdjustDp)
        .coerceAtMost(maxWidth.coerceAtLeast(120f))
        .coerceAtLeast(72f)
    val density = context.resources.displayMetrics.density
    val maxHeight = maxOf(
        auto.capsuleHeightDp + 4f,
        auto.statusBarHeightPx / density + 4f,
    )
    val height = (auto.capsuleHeightDp * settings.sizeScale +
        settings.mini.heightAdjustDp)
        .coerceIn(20f, maxHeight + settings.mini.heightAdjustDp.coerceAtLeast(0f))
    return width to height
}

/** The open card spans the screen, edge to edge but for a slim margin. */
internal fun DynamicIslandEngine.expandedWidthDp(settings: DynamicIslandSettings): Float =
    (minOf(screenWidthDp() - 16f, 560f) + settings.expanded.widthAdjustDp)
        .coerceIn(240f, screenWidthDp() - 8f)

/** Measured height of the open card in px, for the morph's end point. */
internal fun DynamicIslandEngine.expandedHeightPx(settings: DynamicIslandSettings): Int {
    cachedExpandedHeightPx?.let { return it }
    val box = expandedBox ?: return dp(280f)
    val widthPx = dp(expandedWidthDp(settings))
    box.measure(
        View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    return (box.measuredHeight + dp(settings.expanded.heightAdjustDp))
        .coerceAtLeast(dp(120f)).also {
        cachedExpandedHeightPx = it
    }
}
