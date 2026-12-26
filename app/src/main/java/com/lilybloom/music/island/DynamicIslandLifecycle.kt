package com.lilybloom.music.island

import android.content.ComponentName
import android.provider.Settings
import android.view.Choreographer
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.lilybloom.music.playback.PlaybackService

/** The shade is opening: the island leaves the screen entirely. */
internal fun DynamicIslandEngine.hideForShade() {
    idleHidden = false
    idleSinceMs = null
    if (shadeHidden) return
    shadeHidden = true
    cancelAnimation()
    expanded = false
    progress = 0f
    removeWindows()
}

/** The shade closed: the capsule returns, paused or playing. */
internal fun DynamicIslandEngine.restoreFromShade() {
    if (!shadeHidden) return
    shadeHidden = false
    idleHidden = false
    idleSinceMs = null
    refresh()
}

internal fun DynamicIslandEngine.collapse() {
    if (expanded || progress > 0.001f) animateTo(0f)
}

/** Cancels any running morph without snapping. */
internal fun DynamicIslandEngine.cancelAnimation() {
    animationGeneration++
    handler.removeCallbacksAndMessages(settleToken)
    Choreographer.getInstance().removeFrameCallback(morphFrameCallback)
    morphRunning = false
}

/** The system animator duration scale, cached briefly. */
internal fun DynamicIslandEngine.animatorScale(): Float {
    val now = android.os.SystemClock.elapsedRealtime()
    if (now - cachedAnimatorScaleAtMs >= 500L) {
        cachedAnimatorScaleAtMs = now
        cachedAnimatorScale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
    }
    return cachedAnimatorScale
}

internal fun DynamicIslandEngine.connectController() {
    runCatching {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                if (!destroyed) {
                    runCatching {
                        val connected = runCatching { future.get() }.getOrNull()
                        if (connected != null) {
                            controller = connected
                            connected.addListener(playerListener)
                            refresh()
                        }
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }
}

/** True when only placement or animation settings moved. */
internal fun DynamicIslandEngine.isGeometryOnlyChange(settings: DynamicIslandSettings): Boolean {
    val built = lastBuiltSettings ?: return false
    fun IslandStateStyle.placementOnly(other: IslandStateStyle) = copy(
        offsetXDp = other.offsetXDp,
        offsetYDp = other.offsetYDp,
        opacity = other.opacity,
        animationDurationMs = other.animationDurationMs,
        animationElasticity = other.animationElasticity,
    ) == other
    return built.copy(
        calibrationOffsetXDp = settings.calibrationOffsetXDp,
        calibrationOffsetYDp = settings.calibrationOffsetYDp,
        edgeOffsetDp = settings.edgeOffsetDp,
        reduceAnimation = settings.reduceAnimation,
        mini = settings.mini,
        expanded = settings.expanded,
    ) == settings &&
        built.mini.placementOnly(settings.mini) &&
        built.expanded.placementOnly(settings.expanded)
}
