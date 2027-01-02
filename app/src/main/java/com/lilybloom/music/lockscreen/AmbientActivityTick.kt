package com.lilybloom.music.lockscreen

import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.lilybloom.music.widget.MediaWidgetSnapshot
import java.util.Date

import com.lilybloom.music.lockscreen.AmbientActivity.Companion.MAX_CACHED_TRACKS
import com.lilybloom.music.lockscreen.AmbientActivity.Companion.PAUSED_TIMEOUT_MS

internal fun AmbientActivity.trimCacheImpl(cache: LinkedHashMap<String, *>) {
    while (cache.size >= MAX_CACHED_TRACKS) {
        cache.remove(cache.keys.first())
    }
}

/** The notification icons above the song card. */
internal fun AmbientActivity.refreshNotificationsImpl() {
    if (!notificationRowInitialized) return
    val packages = if (
        style.showNotifications &&
        AmbientNotifications.isAccessEnabled(this)
    ) {
        AmbientNotifications.load(this)
    } else {
        emptyList()
    }
    if (packages == notificationKey) return
    notificationKey = packages
    notificationRow.removeAllViews()
    notificationRow.visibility = if (packages.isEmpty()) View.GONE else View.VISIBLE
    for (pkg in packages) {
        val icon = runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull() ?: continue
        val label = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0))
        }.getOrNull()
        notificationRow.addView(FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x40FFFFFF)
            }
            contentDescription = label
            addView(ImageView(this@refreshNotificationsImpl).apply {
                layoutParams = FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
                setImageDrawable(icon)
            })
        })
    }
}

internal fun AmbientActivity.tickImpl() {
    if (!clockInitialized) return
    maybeSwapTrack()
    val nowDate = Date()
    clock.text = AmbientStyleRender.clockText(this, style, nowDate)
    date.text = AmbientStyleRender.dateText(style, nowDate)
    updateBattery(nowDate)
    val now = SystemClock.elapsedRealtime()
    if (!progress.scrubbing) progress.progress = displayed.progressAt(now)
    elapsed.text = if (displayed.durationMs > 0L) {
        MediaWidgetSnapshot.formatTime(displayed.positionAt(now))
    } else {
        ""
    }
    duration.text = AmbientStyleRender.progressEndLabel(
        style, displayed.positionAt(now), displayed.durationMs,
    )
    if (progressInitialized) {
        progress.waveActive = AmbientStyleRender.waveShouldAnimate(
            style,
            isPlaying = snapshot.isPlaying,
            visible = customizeView?.visibility != View.VISIBLE,
        )
        progress.amplitudeScale = if (progress.waveActive) 1f else 0.45f
    }
    updateLyricWindow()
    if (!snapshot.isPlaying && pausedSinceMs > 0L && now - pausedSinceMs > PAUSED_TIMEOUT_MS) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

