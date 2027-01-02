package com.lilybloom.music.floating

import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.cancel
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.BUBBLE_SIZE_DP
import com.lilybloom.music.floating.FloatingLyricsEngine.Companion.WRAP

/** Dragging the header moves the popup; the place is remembered. */
internal fun FloatingLyricsEngine.attachPopupDrag(header: LinearLayout) {
    val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    var downRawX = 0f
    var downRawY = 0f
    var startX = 0
    var startY = 0
    var dragging = false
    header.setOnTouchListener { _, event ->
        val params = popupParams ?: return@setOnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (popupClosing) return@setOnTouchListener false
                downRawX = event.rawX
                downRawY = event.rawY
                startX = params.x
                startY = params.y
                dragging = false
                true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && abs(dx) + abs(dy) > touchSlop) dragging = true
                if (dragging) {
                    params.x = (startX + dx).roundToInt()
                    params.y = (startY + dy).roundToInt()
                    clampPopupOnScreen(params)
                    updateWindow(popupRoot, params, popupAdded)
                    placeBubbleAtPopupCorner()
                }
                dragging
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    val (xFraction, yFraction) = centreFraction(params)
                    val bubble = bubbleParams
                    val (bubbleX, bubbleY) = if (bubble != null) {
                        centreFraction(bubble)
                    } else {
                        xFraction to yFraction
                    }
                    FloatingLyricsPreferences.updateStyle(context) {
                        it.copy(
                            popupXFraction = xFraction,
                            popupYFraction = yFraction,
                            bubbleXFraction = bubbleX,
                            bubbleYFraction = bubbleY,
                        )
                    }
                }
                dragging = false
                true
            }
            else -> false
        }
    }
}

/** Sizes the popup window from the saved style and switches the inside between wrapping. */
internal fun FloatingLyricsEngine.applyPopupSize(style: FloatingStyle): Boolean {
    val params = popupParams ?: return false
    val maxWidthPx = (screenWidthPx() - dp(38f)).coerceAtLeast(dp(200f))
    val widthPx = dp(style.widthDp.toFloat()).coerceAtMost(maxWidthPx)
    val heightPx = if (style.heightDp > 0) {
        dp(style.heightDp.toFloat())
            .coerceAtMost((screenHeightPx() - dp(38f)).coerceAtLeast(dp(200f)))
    } else {
        WRAP
    }
    val widthChanged = abs(params.width - widthPx) > 1
    val heightChanged = if (heightPx == WRAP || params.height == WRAP) {
        params.height != heightPx
    } else {
        abs(params.height - heightPx) > 1
    }
    if (widthChanged) params.width = widthPx
    if (heightChanged) params.height = heightPx
    val changed = widthChanged || heightChanged
    applyPopupLayoutMode(explicitHeight = heightPx != WRAP)
    return changed
}

/** Explicit height: content and panel fill the window and the lyric column absorbs the. */
internal fun FloatingLyricsEngine.applyPopupLayoutMode(explicitHeight: Boolean) {
    popupContent?.let { content ->
        val target = if (explicitHeight) {
            ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        val params = content.layoutParams as? FrameLayout.LayoutParams
        if (params != null && params.height != target) {
            params.height = target
            content.requestLayout()
        }
    }
    for (panel in listOf(playerPanel, floatingSettingsPanel)) {
        val params = panel?.layoutParams as? LinearLayout.LayoutParams
            ?: continue
        val target = if (explicitHeight) {
            ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        if (params.height != target) {
            params.height = target
            panel.requestLayout()
        }
    }
    lyricContainer?.let { lyrics ->
        val params = lyrics.layoutParams as? LinearLayout.LayoutParams
        val targetHeight = if (explicitHeight) {
            0
        } else {
            ViewGroup.LayoutParams.WRAP_CONTENT
        }
        val weight = if (explicitHeight) 1f else 0f
        if (params != null &&
            (params.height != targetHeight || params.weight != weight)
        ) {
            params.height = targetHeight
            params.weight = weight
            lyrics.requestLayout()
        }
    }
}

/** Dragging the corner handle resizes the card. */
internal fun FloatingLyricsEngine.attachResizeHandle(handle: FloatingResizeHandleView) {
    var downRawX = 0f
    var downRawY = 0f
    var startX = 0
    var startY = 0
    var startWidth = 0
    var startHeight = 0
    var moved = false
    handle.setOnTouchListener { _, event ->
        val params = popupParams ?: return@setOnTouchListener false
        val root = popupRoot ?: return@setOnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!popupOpen || popupClosing) {
                    return@setOnTouchListener false
                }
                popupResizing = true
                moved = false
                handle.dragging = true
                handle.parent?.requestDisallowInterceptTouchEvent(true)
                downRawX = event.rawX
                downRawY = event.rawY
                startX = params.x
                startY = params.y
                startWidth = params.width
                startHeight = if (params.height > 0) {
                    params.height
                } else {
                    root.height
                }
                true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!popupResizing) return@setOnTouchListener false
                val margin = dp(6f)
                val cornerRoom = dp(BUBBLE_SIZE_DP / 2f)
                val maxWidth = minOf(
                    dp(FloatingStyle.MAX_WIDTH_DP.toFloat()),
                    (screenWidthPx() - cornerRoom - margin)
                        .coerceAtLeast(dp(200f)),
                )
                val minWidth = dp(FloatingStyle.MIN_WIDTH_DP.toFloat())
                    .coerceAtMost(maxWidth)
                val maxHeight = minOf(
                    dp(FloatingStyle.MAX_HEIGHT_DP.toFloat()),
                    (screenHeightPx() - cornerRoom - margin)
                        .coerceAtLeast(dp(200f)),
                )
                val targetRight = startX + startWidth +
                    (event.rawX - downRawX)
                val width = (targetRight - startX).roundToInt()
                    .coerceIn(minWidth, maxWidth)
                val x = (targetRight - width).roundToInt().coerceIn(
                    cornerRoom,
                    (screenWidthPx() - margin - width)
                        .coerceAtLeast(cornerRoom),
                )
                val minHeight = dp(FloatingStyle.MIN_HEIGHT_DP.toFloat())
                    .coerceAtMost(maxHeight)
                val targetBottom = startY + startHeight +
                    (event.rawY - downRawY)
                val height = (targetBottom - startY).roundToInt()
                    .coerceIn(minHeight, maxHeight)
                val y = (targetBottom - height).roundToInt().coerceIn(
                    cornerRoom,
                    (screenHeightPx() - margin - height)
                        .coerceAtLeast(cornerRoom),
                )
                if (x != params.x || y != params.y ||
                    width != params.width || height != params.height
                ) {
                    if (!moved) {
                        applyPopupLayoutMode(explicitHeight = true)
                    }
                    moved = true
                    params.x = x
                    params.y = y
                    params.width = width
                    params.height = height
                    updateWindow(root, params, popupAdded)
                    placeBubbleAtPopupCorner()
                    refreshLyricsForSize()
                }
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasResizing = popupResizing
                popupResizing = false
                handle.dragging = false
                if (wasResizing && moved) {
                    val (xFraction, yFraction) = centreFraction(params)
                    val bubble = bubbleParams
                    val (bubbleX, bubbleY) = if (bubble != null) {
                        centreFraction(bubble)
                    } else {
                        xFraction to yFraction
                    }
                    FloatingLyricsPreferences.updateStyle(context) {
                        it.copy(
                            widthDp = pxToDp(params.width),
                            heightDp = pxToDp(params.height),
                            popupXFraction = xFraction,
                            popupYFraction = yFraction,
                            bubbleXFraction = bubbleX,
                            bubbleYFraction = bubbleY,
                        )
                    }
                }
                moved = false
                true
            }
            else -> false
        }
    }
}

internal fun FloatingLyricsEngine.togglePopup() {
    if (popupOpen && !popupClosing) closePopup() else openPopup()
}

/** Keeps the card where its corner bubble stays whole on screen. */
internal fun FloatingLyricsEngine.clampPopupOnScreen(params: WindowManager.LayoutParams) {
    val cornerRoom = dp(BUBBLE_SIZE_DP / 2f)
    val maxX = (screenWidthPx() - params.width - dp(6f))
        .coerceAtLeast(cornerRoom)
    params.x = params.x.coerceIn(cornerRoom, maxX)
    val maxY = (screenHeightPx() - dp(120f)).coerceAtLeast(cornerRoom)
    params.y = params.y.coerceIn(cornerRoom, maxY)
}

/** Rests the bubble with its centre on the popup's top-left corner. */
internal fun FloatingLyricsEngine.placeBubbleAtPopupCorner() {
    val bubble = bubbleParams ?: return
    val popup = popupParams ?: return
    val targetX = (popup.x - bubble.width / 2).coerceIn(
        0, (screenWidthPx() - bubble.width).coerceAtLeast(0),
    )
    val targetY = (popup.y - bubble.height / 2).coerceIn(
        0, (screenHeightPx() - bubble.height).coerceAtLeast(0),
    )
    if (bubble.x == targetX && bubble.y == targetY) return
    bubble.x = targetX
    bubble.y = targetY
    updateWindow(bubbleRoot, bubble, bubbleAdded)
}

/** Stops the transition animator without letting its end listener act. */
internal fun FloatingLyricsEngine.cancelPopupAnimator() {
    popupAnimator?.apply {
        removeAllUpdateListeners()
        removeAllListeners()
        cancel()
    }
    popupAnimator = null
}

