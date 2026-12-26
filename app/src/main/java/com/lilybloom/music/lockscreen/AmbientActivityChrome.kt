package com.lilybloom.music.lockscreen

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.cancel

/** The full-screen customizer over the ambient screen, built once. */
internal fun AmbientActivity.openCustomize() {
    val view = customizeView ?: AmbientCustomizeView(this).also { created ->
        created.visibility = View.GONE
        created.onDone = { closeCustomize() }
        created.onStyleChanged = { next -> style = next }
        rootLayout.addView(
            created,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        customizeView = created
    }
    hintView.visibility = View.GONE
    if (progressInitialized) progress.waveActive = false
    view.show(
        current = style,
        artworkBitmap = artworkBitmap,
        title = displayed.title,
        artist = displayed.artist,
        currentLyricLine = snapshot.lyricLine,
    )
    view.alpha = 0f
    view.translationY = dp(28).toFloat()
    view.animate().alpha(1f).translationY(0f).setDuration(260L).start()
}

internal fun AmbientActivity.closeCustomize() {
    val view = customizeView ?: return
    applyStyle()
    updateKenBurns()
    view.animate().alpha(0f).translationY(dp(28).toFloat())
        .setDuration(200L)
        .withEndAction { view.hide() }
        .start()
}

/** How ambient arrives, when the style asks for an entrance. */
internal fun AmbientActivity.playEntrance() {
    when (style.entranceStyle) {
        AmbientEntranceStyle.NONE -> Unit
        AmbientEntranceStyle.FADE -> {
            rootLayout.alpha = 0f
            rootLayout.animate().alpha(1f).setDuration(420L).start()
        }
        AmbientEntranceStyle.RISE -> {
            rootLayout.alpha = 0f
            rootLayout.translationY = dp(36).toFloat()
            rootLayout.animate().alpha(1f).translationY(0f)
                .setDuration(460L).start()
        }
    }
}

/** The gesture hint, shown on the first few appearances only. */
internal fun AmbientActivity.showGestureHint() {
    if (!style.longPressCustomize ||
        AmbientPreferences.hintShownCount(this) >= AmbientActivity.HINT_MAX_SHOWS
    ) {
        hintView.visibility = View.GONE
        return
    }
    AmbientPreferences.markHintShown(this)
    hintView.visibility = View.VISIBLE
    hintView.alpha = 0f
    hintView.animate().alpha(1f).setDuration(400L).start()
    handler.postDelayed({
        if (!isFinishing && !isDestroyed) {
            hintView.animate().alpha(0f).setDuration(600L)
                .withEndAction { hintView.visibility = View.GONE }
                .start()
        }
    }, AmbientActivity.HINT_VISIBLE_MS)
}

/** Leaves without a trace: the alert is cancelled and the whole ambient task removed. */
internal fun AmbientActivity.closeCleanly() {
    AmbientFullScreen.isShowing = false
    AmbientFullScreen.cancel(this)
    if (android.os.Build.VERSION.SDK_INT >= 21) {
        finishAndRemoveTask()
    } else {
        finish()
    }
}

// ---- layout ----

internal fun AmbientActivity.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

/**
 * Ambient is the whole display: the status bar's clock and battery
 * duplicated the ambient clock and battery readout and collided
 * with the date and close button. Bars hide; a swipe reveals them
 * transiently, and the insets listener keeps content clear then.
 */
internal fun AmbientActivity.hideSystemBars() {
    WindowCompat.getInsetsController(window, window.decorView).apply {
        systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}

/** Column padding that always clears the bars and the cutout. */
internal fun AmbientActivity.applyColumnPadding() {
    if (!columnInitialized) return
    val side = dp(AmbientStyleRender.sidePaddingDp(style))
    val navInsetDp = (navBottomInsetPx /
        resources.displayMetrics.density).toInt()
    val bottom = dp(AmbientStyleRender.bottomPaddingDp(style, navInsetDp))
    column.setPadding(
        side, topInsetPx + dp(28), side, bottom,
    )
    if (closeButtonInitialized) {
        (closeButton.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = topInsetPx + dp(12)
        }
        closeButton.requestLayout()
    }
    if (batteryViewInitialized) {
        (batteryView.layoutParams as FrameLayout.LayoutParams).apply {
            topMargin = topInsetPx + dp(16)
        }
        batteryView.requestLayout()
    }
}

/**
 * Sizes the transport row to the screen: seven fixed buttons at
 * design size plus the 6dp gaps between visible neighbours total
 * more than a phone width, so buttons shrink together while the
 * gaps stay 6dp. The budget is what the column and the song card
 * leave inside the screen.
 */
internal fun AmbientActivity.fitTransport() {
    if (!transportPanelInitialized) return
    // Visual order, so the first visible button carries no left gap.
    val visible = (0 until transportRow.childCount)
        .mapNotNull { transportRow.getChildAt(it) as? android.widget.ImageButton }
        .filter { it.visibility != View.GONE }
    if (visible.isEmpty()) return
    val designPx = visible.sumOf { dp((it.tag as? Int) ?: 44) }
    val sidePx = dp(AmbientStyleRender.sidePaddingDp(style))
    val cardPadPx = dp(AmbientStyleRender.songCardSidePaddingDp(style) * 2)
    val availablePx = resources.displayMetrics.widthPixels -
        sidePx * 2 - cardPadPx
    val gapPx = dp(AmbientStyleRender.TRANSPORT_GAP_DP)
    val fit = AmbientStyleRender.fittedTransportScale(
        availablePx, designPx, gapPx, visible.size,
    )
    visible.forEachIndexed { index, button ->
        val designDp = (button.tag as? Int) ?: 44
        val fittedDp = (designDp * fit).toInt().coerceAtLeast(32)
        button.layoutParams = LinearLayout.LayoutParams(
            dp(fittedDp), dp(fittedDp),
        ).apply {
            if (index > 0) marginStart = gapPx
        }
        val pad = dp(fittedDp / 4)
        button.setPadding(pad, pad, pad, pad)
    }
}
