package com.lilybloom.music.floating

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import com.lilybloom.music.AppIcon
import android.content.Intent
import com.lilybloom.music.MainActivity
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/** The one smooth motion, opening or folding. */
internal fun FloatingLyricsEngine.animatePopupTransition(opening: Boolean, generation: Int) {
    val root = popupRoot ?: return
    val bubble = bubbleParams
    val popup = popupParams
    val startAlpha = root.alpha
    val targetAlpha = if (opening) 1f else 0f
    val cornerX = if (bubble != null && popup != null) {
        (popup.x - bubble.width / 2).coerceIn(
            0, (screenWidthPx() - bubble.width).coerceAtLeast(0),
        )
    } else {
        0
    }
    val cornerY = if (bubble != null && popup != null) {
        (popup.y - bubble.height / 2).coerceIn(
            0, (screenHeightPx() - bubble.height).coerceAtLeast(0),
        )
    } else {
        0
    }
    val offsetX = if (bubble != null) bubble.x - cornerX else 0
    val offsetY = if (bubble != null) bubble.y - cornerY else 0
    root.setLayerType(View.LAYER_TYPE_HARDWARE, null)
    val baseDurationMs = 240L
    val distance = abs(targetAlpha - startAlpha).coerceIn(0f, 1f)
    cancelPopupAnimator()
    popupAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = (baseDurationMs * distance).roundToInt()
            .toLong().coerceIn(100L, baseDurationMs)
        interpolator = LinearInterpolator()
        addUpdateListener { animator ->
            if (generation != popupTransition) return@addUpdateListener
            val fraction = animator.animatedValue as Float
            root.alpha = startAlpha + (targetAlpha - startAlpha) * fraction
            if (bubble != null && popup != null && bubbleAdded &&
                (offsetX != 0 || offsetY != 0)
            ) {
                val eased = (cos((fraction + 1f) * PI.toFloat()) / 2f + 0.5f)
                val nowCornerX = (popup.x - bubble.width / 2).coerceIn(
                    0, (screenWidthPx() - bubble.width).coerceAtLeast(0),
                )
                val nowCornerY = (popup.y - bubble.height / 2).coerceIn(
                    0, (screenHeightPx() - bubble.height).coerceAtLeast(0),
                )
                val x = (nowCornerX + offsetX * (1f - eased))
                    .roundToInt()
                val y = (nowCornerY + offsetY * (1f - eased))
                    .roundToInt()
                if (x != bubble.x || y != bubble.y) {
                    bubble.x = x
                    bubble.y = y
                    updateWindow(bubbleRoot, bubble, bubbleAdded)
                }
            }
        }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (generation != popupTransition) return
                popupAnimator = null
                root.alpha = targetAlpha
                if (opening) {
                    root.setLayerType(View.LAYER_TYPE_NONE, null)
                }
                if (!opening) {
                    removeWindow(popupRoot, popupAdded, immediate = true)
                    popupAdded = false
                    popupClosing = false
                    root.setLayerType(View.LAYER_TYPE_NONE, null)
                    placeBubbleAtPopupCorner()
                    if (popupStyleDirty) {
                        popupStyleDirty = false
                        applyStyle()
                    }
                }
            }
        })
        start()
    }
}

/** Overlay windows stack in the order they were added, and the bubble was added first. */
internal fun FloatingLyricsEngine.raiseBubbleAbovePopup() {
    if (!bubbleAdded) return
    removeWindow(bubbleRoot, bubbleAdded, immediate = true)
    bubbleAdded = addWindow(bubbleRoot, bubbleParams)
}

internal fun FloatingLyricsEngine.openPopup() {
    val root = popupRoot ?: return
    val params = popupParams ?: return
    val generation = ++popupTransition
    val reopening = popupAdded
    popupClosing = false
    cancelPopupAnimator()
    val style = FloatingLyricsPreferences.style.value
    if (reopening) {
        if (popupStyleDirty) {
            popupStyleDirty = false
            if (applyPopupSize(style)) {
                clampPopupOnScreen(params)
                updateWindow(root, params, popupAdded)
                placeBubbleAtPopupCorner()
            }
            artworkBitmap?.let { coverView?.setImageBitmap(it) }
            applyPopupBackground()
            applyFonts()
            lyricRenderKey = ""
        }
        applyTouchThrough()
    } else {
        cancelLyricLineTransition()
        playerPanel?.visibility = View.VISIBLE
        applyPopupSize(style)
        placeByCentre(params, style.popupXFraction, style.popupYFraction)
        clampPopupOnScreen(params)
        popupStyleDirty = false
        artworkBitmap?.let { coverView?.setImageBitmap(it) }
        applyPopupBackground()
        applyFonts()
        applyTouchThrough()
        root.alpha = 0f
        root.scaleX = 1f
        root.scaleY = 1f
        popupAdded = addWindow(root, params)
        if (popupAdded) raiseBubbleAbovePopup()
    }
    popupOpen = popupAdded
    if (!popupOpen) return
    bubbleIcon?.setImageResource(AppIcon.current(context).iconRes)
    animatePopupTransition(opening = true, generation = generation)
    if (!reopening) lyricRenderKey = ""
    fetchLyricsIfNeeded(song, forceRetry = true)
    refresh()
}

internal fun FloatingLyricsEngine.closePopup() {
    if (!popupAdded) {
        popupOpen = false
        popupClosing = false
        return
    }
    if (popupClosing) return
    val generation = ++popupTransition
    popupOpen = false
    popupClosing = true
    resetLyricScroll()
    scrubbing = false
    popupResizing = false
    resizeHandle?.dragging = false
    animatePopupTransition(opening = false, generation = generation)
}

/** Removes the popup at once, leaving no transition behind. */
internal fun FloatingLyricsEngine.finishPopupImmediately() {
    popupTransition++
    popupOpen = false
    popupClosing = false
    popupResizing = false
    resizeHandle?.dragging = false
    cancelPopupAnimator()
    cancelLyricLineTransition()
    removeWindow(popupRoot, popupAdded, immediate = true)
    popupAdded = false
    popupRoot?.setLayerType(View.LAYER_TYPE_NONE, null)
}

/** The gear: Floating lyrics settings live in the app's Settings page alone. */
internal fun FloatingLyricsEngine.openFloatingSettings() {
    FloatingSettingsRequest.request()
    closePopup()
    runCatching {
        context.startActivity(
            Intent(context, MainActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
                .putExtra(FloatingSettingsRequest.EXTRA_OPEN_SETTINGS, true),
        )
    }
}

/** Touch-through lock rides the window flags, nothing else moves. */
internal fun FloatingLyricsEngine.applyTouchThrough() {
    val params = popupParams ?: return
    val locked = FloatingLyricsPreferences.style.value.lockTouchThrough
    val target = if (locked) {
        params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    } else {
        params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
    }
    if (target == params.flags) return
    params.flags = target
    updateWindow(popupRoot, params, popupAdded)
}
