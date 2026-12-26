package com.lilybloom.music.floating

import android.content.ComponentName
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.lilybloom.music.playback.PlaybackService
import kotlin.math.roundToInt


internal fun FloatingLyricsEngine.connectController() {
    val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
    val future = MediaController.Builder(context, token).buildAsync()
    controllerFuture = future
    future.addListener(
        {
            val connected = runCatching { future.get() }.getOrNull()
            if (connected != null && !destroyed) {
                controller = connected
                connected.addListener(playerListener)
                refresh()
            }
        },
        ContextCompat.getMainExecutor(context),
    )
}

internal fun FloatingLyricsEngine.overlayParams(width: Int, height: Int): WindowManager.LayoutParams =
    WindowManager.LayoutParams(
        width,
        height,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

internal fun FloatingLyricsEngine.addWindow(view: View?, params: WindowManager.LayoutParams?): Boolean {
    if (view == null || params == null) return false
    return runCatching { windowManager.addView(view, params) }.isSuccess
}

internal fun FloatingLyricsEngine.removeWindow(
    view: View?,
    added: Boolean,
    immediate: Boolean = false,
) {
    if (view != null && added) {
        runCatching {
            if (immediate) {
                windowManager.removeViewImmediate(view)
            } else {
                windowManager.removeView(view)
            }
        }
    }
}

internal fun FloatingLyricsEngine.updateWindow(view: View?, params: WindowManager.LayoutParams?, added: Boolean) {
    if (view != null && params != null && added) {
        runCatching { windowManager.updateViewLayout(view, params) }
    }
}

internal fun FloatingLyricsEngine.screenWidthPx(): Int = context.resources.displayMetrics.widthPixels

internal fun FloatingLyricsEngine.screenHeightPx(): Int = context.resources.displayMetrics.heightPixels

internal fun FloatingLyricsEngine.dp(value: Float): Int =
    (value * context.resources.displayMetrics.density).roundToInt()

/** A window's height for placement; the popup may wrap its content. */
internal fun FloatingLyricsEngine.effectiveHeight(params: WindowManager.LayoutParams): Int = when {
    params.height > 0 -> params.height
    (popupRoot?.height ?: 0) > 0 -> popupRoot!!.height
    else -> dp(430f)
}

internal fun FloatingLyricsEngine.pxToDp(px: Int): Int =
    (px / context.resources.displayMetrics.density).roundToInt()

/** Places a window by its centre fraction, kept wholly on screen. */
internal fun FloatingLyricsEngine.placeByCentre(
    params: WindowManager.LayoutParams,
    xFraction: Float,
    yFraction: Float,
) {
    val height = effectiveHeight(params)
    val maxX = (screenWidthPx() - params.width).coerceAtLeast(0)
    val maxY = (screenHeightPx() - height).coerceAtLeast(0)
    params.x = (xFraction * screenWidthPx() - params.width / 2f)
        .roundToInt().coerceIn(0, maxX)
    params.y = (yFraction * screenHeightPx() - height / 2f)
        .roundToInt().coerceIn(0, maxY)
}

internal fun FloatingLyricsEngine.centreFraction(params: WindowManager.LayoutParams): Pair<Float, Float> =
    (params.x + params.width / 2f) / screenWidthPx().coerceAtLeast(1) to
        (params.y + effectiveHeight(params) / 2f) /
        screenHeightPx().coerceAtLeast(1)
