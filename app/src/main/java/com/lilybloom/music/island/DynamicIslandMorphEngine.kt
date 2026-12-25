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
import com.lilybloom.music.island.DynamicIslandEngine.MorphGeometry
import com.lilybloom.music.island.DynamicIslandEngine.Companion.AURORA_DRIFT_MS
import com.lilybloom.music.island.DynamicIslandEngine.Companion.SIDE_RESERVE_DP
import com.lilybloom.music.island.DynamicIslandEngine.Companion.TOUCH_STRIP_DP
import com.lilybloom.music.island.DynamicIslandEngine.Companion.GLASS_ALPHA_FLOOR
import com.lilybloom.music.island.DynamicIslandEngine.Companion.SETTLE_WATCHDOG_MS
import com.lilybloom.music.island.DynamicIslandEngine.Companion.MORPH_SETTLE_EPSILON


internal fun DynamicIslandEngine.morphGeometry(settings: DynamicIslandSettings): MorphGeometry {
    val auto = autoGeometry()
    val metrics = context.resources.displayMetrics
    morphGeometryCache?.let { cached ->
        if (cached.settings === settings &&
            cached.auto === auto &&
            cached.artworkPalette === artworkPalette &&
            cached.expandedBox === expandedBox &&
            cached.cachedHeightPx == cachedExpandedHeightPx &&
            cached.screenWidthPx == metrics.widthPixels &&
            cached.screenHeightPx == metrics.heightPixels &&
            cached.density == metrics.density
        ) {
            return cached
        }
    }
    val (capsuleWidthDp, capsuleHeightDp) = capsuleSizeDp(settings)
    val capsuleWidthPx = dp(capsuleWidthDp)
    val capsuleHeightPx = dp(capsuleHeightDp)
    val expandedWidthPx = dp(expandedWidthDp(settings))
    val expandedHeightPx = expandedHeightPx(settings)
    val expandedContentHeightPx =
        (expandedHeightPx - dp(settings.expanded.heightAdjustDp)).coerceAtLeast(1)
    val screenWidthPx = metrics.widthPixels
    val bottom = settings.position == DynamicIslandPosition.BOTTOM_CENTER

    fun restingLeft(anchorX: Int, widthPx: Int, minLeft: Int): Int {
        val maxLeft = screenWidthPx - widthPx - minLeft
        return if (maxLeft >= minLeft) {
            (anchorX - widthPx / 2).coerceIn(minLeft, maxLeft)
        } else {
            ((screenWidthPx - widthPx) / 2).coerceAtLeast(0)
        }
    }
    val capsuleAnchorX = when (settings.position) {
        DynamicIslandPosition.TOP_LEFT -> dp(12f) + capsuleWidthPx / 2
        DynamicIslandPosition.TOP_RIGHT ->
            screenWidthPx - dp(12f) - capsuleWidthPx / 2
        DynamicIslandPosition.BOTTOM_CENTER ->
            screenWidthPx / 2 + dp(settings.calibrationOffsetXDp)
        DynamicIslandPosition.TOP_CENTER ->
            auto.centerXPx + dp(settings.calibrationOffsetXDp) +
                dp(settings.mini.offsetXDp)
    }
    val capsuleLeft = restingLeft(
        capsuleAnchorX,
        capsuleWidthPx,
        if (settings.position == DynamicIslandPosition.TOP_CENTER) {
            dp(SIDE_RESERVE_DP)
        } else {
            dp(8f)
        },
    )
    val expandedLeft = restingLeft(
        screenWidthPx / 2 + dp(settings.expanded.offsetXDp),
        expandedWidthPx,
        dp(8f),
    )

    val capsuleTop: Int
    val expandedTop: Int
    if (bottom) {
        capsuleTop = metrics.heightPixels - capsuleHeightPx -
            dp(settings.calibrationOffsetYDp)
        expandedTop = metrics.heightPixels - expandedHeightPx -
            dp(settings.calibrationOffsetYDp)
    } else {
        val alignedTop = auto.topPx +
            (dp(auto.capsuleHeightDp) - capsuleHeightPx) / 2
        val restingTop = if (
            windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        ) {
            val touchStripTop = auto.shadeTouchBottomPx +
                dp(TOUCH_STRIP_DP) - capsuleHeightPx
            maxOf(alignedTop, touchStripTop)
        } else {
            alignedTop
        }
        capsuleTop = restingTop +
            dp(settings.calibrationOffsetYDp) + dp(settings.mini.offsetYDp)
        expandedTop = expandedCardTopPx(
            statusBarPx = auto.statusBarHeightPx,
            shadeTouchBottomPx = auto.shadeTouchBottomPx,
            cutoutBottomPx = auto.cutoutBottomPx,
            gapPx = dp(8f),
            minGapPx = dp(4f),
            offsetPx = dp(settings.expanded.offsetYDp),
        )
    }

    fun stateCornerRadii(
        style: IslandStateStyle,
        autoRadiusPx: Float,
        cutoutTeardrop: Boolean,
    ): FloatArray {
        val radius = if (style.radiusDp >= 0f) {
            dp(style.radiusDp).toFloat()
        } else {
            autoRadiusPx
        }
        return when {
            style.shape == IslandShape.CUTOUT && cutoutTeardrop -> {
                val topRadius = minOf(dp(6f).toFloat(), radius)
                floatArrayOf(
                    topRadius, topRadius, topRadius, topRadius,
                    radius, radius, radius, radius,
                )
            }
            style.shape == IslandShape.ROUNDED -> {
                val rounded = minOf(radius, dp(18f).toFloat())
                FloatArray(8) { rounded }
            }
            else -> FloatArray(8) { radius }
        }
    }

    return MorphGeometry(
        settings = settings,
        auto = auto,
        artworkPalette = artworkPalette,
        expandedBox = expandedBox,
        cachedHeightPx = cachedExpandedHeightPx,
        screenWidthPx = metrics.widthPixels,
        screenHeightPx = metrics.heightPixels,
        density = metrics.density,
        capsuleWidthPx = capsuleWidthPx,
        capsuleHeightPx = capsuleHeightPx,
        expandedWidthPx = expandedWidthPx,
        expandedHeightPx = expandedHeightPx,
        expandedContentHeightPx = expandedContentHeightPx,
        capsuleLeft = capsuleLeft,
        capsuleTop = capsuleTop.coerceAtLeast(0),
        expandedLeft = expandedLeft,
        expandedTop = expandedTop.coerceAtLeast(0),
        bottom = bottom,
        miniPalette = palette(settings.mini),
        expandedPalette = palette(settings.expanded),
        gradientColors =
            settings.expanded.gradientColors(artworkPalette).toIntArray(),
        miniGlass = if (settings.mini.liquidGlass) 1f else 0f,
        expandedGlass = if (settings.expanded.liquidGlass) 1f else 0f,
        miniOpacity = settings.mini.opacity,
        expandedOpacity = settings.expanded.opacity,
        miniCornerRadii = stateCornerRadii(
            settings.mini, capsuleHeightPx / 2f, cutoutTeardrop = true,
        ),
        expandedCornerRadii = stateCornerRadii(
            settings.expanded,
            dp(30f * settings.sizeScale).toFloat(),
            cutoutTeardrop = false,
        ),
    ).also { morphGeometryCache = it }
}

/** Smoothstep: zero velocity at both ends, one continuous curve. */
internal fun DynamicIslandEngine.smoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/** Places the island for the current [progress] and moves the one window to stay exactly. */
internal fun DynamicIslandEngine.applyProgress() {
    val settings = DynamicIslandPreferences.settings.value
    val island = islandBox ?: return
    val geometry = morphGeometry(settings)
    val foreground = DynamicIslandController.appForeground.value
    if (progress == lastAppliedProgress &&
        geometry === lastAppliedGeometry &&
        island === lastAppliedIsland &&
        expanded == lastAppliedExpanded &&
        windowAdded == lastAppliedWindowAdded &&
        shadeHidden == lastAppliedShadeHidden &&
        idleHidden == lastAppliedIdleHidden &&
        foreground == lastAppliedForeground
    ) {
        return
    }

    capsuleBox?.let { box ->
        val params = box.layoutParams as? FrameLayout.LayoutParams
        if (params != null &&
            (params.width != geometry.capsuleWidthPx ||
                params.height != geometry.capsuleHeightPx)
        ) {
            params.width = geometry.capsuleWidthPx
            params.height = geometry.capsuleHeightPx
            box.layoutParams = params
        }
    }
    expandedBox?.let { box ->
        val params = box.layoutParams as? FrameLayout.LayoutParams
        if (params != null &&
            (params.width != geometry.expandedWidthPx ||
                params.height != geometry.expandedContentHeightPx)
        ) {
            params.width = geometry.expandedWidthPx
            params.height = geometry.expandedContentHeightPx
            box.layoutParams = params
        }
    }

    // Centre-anchored: both edges round from the same centre, so the
    // width grows symmetrically and never overshoots either state.
    val q = progress.coerceIn(0f, 1f)
    val widthFloat = lerp(
        geometry.capsuleWidthPx.toFloat(), geometry.expandedWidthPx.toFloat(), q,
    )
    val centreX = lerp(
        geometry.capsuleLeft + geometry.capsuleWidthPx / 2f,
        geometry.expandedLeft + geometry.expandedWidthPx / 2f,
        q,
    )
    val left = (centreX - widthFloat / 2f).roundToInt()
    val widthPx = ((centreX + widthFloat / 2f).roundToInt() - left)
        .coerceAtLeast(1)
    val heightFloat = lerp(
        geometry.capsuleHeightPx.toFloat(), geometry.expandedHeightPx.toFloat(), q,
    )
    val topFloat = if (geometry.bottom) {
        lerp(
            (geometry.capsuleTop + geometry.capsuleHeightPx).toFloat(),
            (geometry.expandedTop + geometry.expandedHeightPx).toFloat(),
            q,
        ) - heightFloat
    } else {
        lerp(geometry.capsuleTop.toFloat(), geometry.expandedTop.toFloat(), q)
    }
    val top = topFloat.roundToInt().coerceAtLeast(0)
    val heightPx = ((topFloat + heightFloat).roundToInt() - top)
        .coerceAtLeast(1)

    islandLeft = left
    islandTop = top
    islandWidthPx = widthPx
    islandHeightPx = heightPx

    island.scaleX = 1f
    island.scaleY = 1f

    islandBackground.fillColor = ColorUtils.blendARGB(
        geometry.miniPalette.background, geometry.expandedPalette.background, q,
    )
    val glassFraction = lerp(geometry.miniGlass, geometry.expandedGlass, q)
    islandBackground.glassFraction = glassFraction
    islandBackground.gradientColors = geometry.gradientColors
    islandBackground.gradientIntensity = settings.expanded.gradientIntensity
    islandBackground.gradientDirection = settings.expanded.gradientDirection
    islandBackground.gradientWeight = q
    islandBackground.auroraReferenceWidthPx = geometry.expandedWidthPx.toFloat()
    islandBackground.auroraReferenceHeightPx = geometry.expandedHeightPx.toFloat()
    island.alpha = maxOf(
        lerp(geometry.miniOpacity, geometry.expandedOpacity, q),
        GLASS_ALPHA_FLOOR * glassFraction,
    )
    var outlineRadius = 0f
    for (index in 0 until 8) {
        val radius = lerp(
            geometry.miniCornerRadii[index], geometry.expandedCornerRadii[index], q,
        )
        morphCornerRadii[index] = radius
        if (radius > outlineRadius) outlineRadius = radius
    }
    islandBackground.cornerRadii = morphCornerRadii
    islandBackground.density = geometry.density
    islandBackground.rimAlpha = if (glassFraction > 0.02f) {
        0
    } else {
        (38 * q).roundToInt()
    }
    morphOutlineRadiusPx = outlineRadius

    val capsuleFade = smoothstep(q / 0.26f)
    capsuleBox?.apply {
        alpha = 1f - capsuleFade
        visibility = if (alpha > 0.001f) View.VISIBLE else View.GONE
        val scale = 1f - 0.05f * capsuleFade
        scaleX = scale
        scaleY = scale
        pivotX = geometry.capsuleWidthPx / 2f
        pivotY = geometry.capsuleHeightPx / 2f
        translationX =
            (geometry.capsuleLeft - left -
                (widthPx - geometry.capsuleWidthPx) / 2).toFloat()
        translationY = (geometry.capsuleTop - top).toFloat()
    }
    val expandedFade = smoothstep((q - 0.14f) / 0.54f)
    expandedBox?.apply {
        alpha = expandedFade
        visibility = if (alpha > 0.001f) View.VISIBLE else View.GONE
        val scale = 0.95f + 0.05f * expandedFade
        scaleX = scale
        scaleY = scale
        pivotX = geometry.expandedWidthPx / 2f
        pivotY = 0f
        translationX =
            (geometry.expandedLeft - left -
                (widthPx - geometry.expandedWidthPx) / 2).toFloat()
        translationY = (geometry.expandedTop - top).toFloat()
    }
    if (expanded != lastAppliedExpanded) {
        island.contentDescription = context.getString(
            if (expanded) {
                R.string.dynamic_island_collapse
            } else {
                R.string.dynamic_island_expand
            },
        )
    }

    val boundsChanged = widthPx != lastAppliedWidthPx ||
        heightPx != lastAppliedHeightPx
    syncIslandWindow()
    if (!boundsChanged &&
        abs(outlineRadius - lastAppliedOutlineRadiusPx) > 0.5f
    ) {
        island.invalidateOutline()
    }

    lastAppliedProgress = progress
    lastAppliedGeometry = geometry
    lastAppliedIsland = island
    lastAppliedExpanded = expanded
    lastAppliedWindowAdded = windowAdded
    lastAppliedShadeHidden = shadeHidden
    lastAppliedIdleHidden = idleHidden
    lastAppliedForeground = foreground
    lastAppliedWidthPx = widthPx
    lastAppliedHeightPx = heightPx
    lastAppliedOutlineRadiusPx = outlineRadius
    syncAurora(settings)
}

/** The expanded aurora's slow drift. */
internal fun DynamicIslandEngine.syncAurora(settings: DynamicIslandSettings) {
    val systemScale = animatorScale()
    val shouldRun = windowAdded &&
        progress > 0.02f &&
        !shadeHidden &&
        !idleHidden &&
        !DynamicIslandController.appForeground.value &&
        settings.expanded.gradientPreset != IslandGradientPreset.NONE &&
        settings.expanded.gradientIntensity > 0.01f &&
        !settings.reduceAnimation &&
        systemScale > 0f
    if (!shouldRun) {
        stopAurora()
        return
    }
    if (auroraAnimator != null) return
    auroraAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = AURORA_DRIFT_MS
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.RESTART
        interpolator = LinearInterpolator()
        addUpdateListener { animation ->
            islandBackground.gradientPhase = animation.animatedValue as Float
        }
        start()
    }
}

/** Stops the aurora drift and rests it at its still phase. */
internal fun DynamicIslandEngine.stopAurora() {
    auroraAnimator?.cancel()
    auroraAnimator = null
    islandBackground.gradientPhase = 0f
}

internal fun DynamicIslandEngine.lerp(from: Float, to: Float, fraction: Float): Float =
    from + (to - from) * fraction

/** Tweens the island open or shut from wherever it currently sits. */
internal fun DynamicIslandEngine.animateTo(target: Float) {
    val generation = ++animationGeneration
    handler.removeCallbacksAndMessages(settleToken)
    Choreographer.getInstance().removeFrameCallback(morphFrameCallback)
    Choreographer.getInstance().removeFrameCallback(dragApplyCallback)
    dragApplyPending = false
    expanded = target > 0.5f
    val settings = DynamicIslandPreferences.settings.value
    val systemScale = animatorScale()
    val from = progress.coerceIn(0f, 1f)
    if (settings.reduceAnimation || systemScale == 0f ||
        abs(from - target) <= MORPH_SETTLE_EPSILON
    ) {
        morphRunning = false
        progress = target
        setMorphLayers(false)
        applyProgress()
        refresh()
        return
    }
    morphFrom = from
    morphTarget = target
    morphDurationMs = islandMorphDurationMs(from, target, systemScale)
    morphRunning = true
    morphStartNanos = System.nanoTime()
    setMorphLayers(true)
    Choreographer.getInstance().postFrameCallback(morphFrameCallback)
    handler.postAtTime(
        { if (morphRunning) settleMorph(generation) },
        settleToken,
        android.os.SystemClock.uptimeMillis() +
            morphDurationMs.toLong() + SETTLE_WATCHDOG_MS,
    )
}

/** Snaps a finished tween to its exact target, once. */
internal fun DynamicIslandEngine.settleMorph(generation: Int) {
    if (generation != animationGeneration) return
    morphRunning = false
    Choreographer.getInstance().removeFrameCallback(morphFrameCallback)
    handler.removeCallbacksAndMessages(settleToken)
    progress = morphTarget
    setMorphLayers(false)
    applyProgress()
    refresh()
}

/** Borrows hardware layers for the two content boxes while the morph or a drag moves them. */
internal fun DynamicIslandEngine.setMorphLayers(active: Boolean) {
    if (active == morphLayersActive) return
    morphLayersActive = active
    val type = if (active) {
        View.LAYER_TYPE_HARDWARE
    } else {
        View.LAYER_TYPE_NONE
    }
    capsuleBox?.setLayerType(type, null)
    expandedBox?.setLayerType(type, null)
}

/** One tween step per display frame, eased on elapsed time only. */
internal fun DynamicIslandEngine.onMorphFrame(frameTimeNanos: Long) {
    if (!morphRunning || destroyed) return
    val generation = animationGeneration
    val elapsedMs = (frameTimeNanos - morphStartNanos) / 1_000_000f
    if (elapsedMs >= morphDurationMs) {
        settleMorph(generation)
        return
    }
    val fraction = islandMorphEasing(elapsedMs / morphDurationMs)
    progress = lerp(morphFrom, morphTarget, fraction).coerceIn(0f, 1f)
    applyProgress()
    if (morphRunning && generation == animationGeneration && !destroyed) {
        Choreographer.getInstance().postFrameCallback(morphFrameCallback)
    }
}
