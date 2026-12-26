package com.lilybloom.music.lockscreen

import android.animation.ValueAnimator
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date

import com.lilybloom.music.lockscreen.AmbientActivity.Companion.MAX_CACHED_TRACKS
import com.lilybloom.music.lockscreen.AmbientActivity.Companion.PAUSED_TIMEOUT_MS

internal fun AmbientActivity.trimCacheImpl(cache: LinkedHashMap<String, *>) {
    while (cache.size >= MAX_CACHED_TRACKS) {
        cache.remove(cache.keys.first())
    }
}

/** The notification icons at the foot of the screen. */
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
            addView(ImageView(this@AmbientActivity).apply {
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
    progress.progress = displayed.progressAt(now)
    elapsed.text = if (displayed.durationMs > 0L) {
        MediaWidgetSnapshot.formatTime(displayed.positionAt(now))
    } else {
        ""
    }
    duration.text = if (displayed.durationMs > 0L) {
        MediaWidgetSnapshot.formatTime(displayed.durationMs)
    } else {
        ""
    }
    updateLyricWindow()
    if (!snapshot.isPlaying && pausedSinceMs > 0L && now - pausedSinceMs > PAUSED_TIMEOUT_MS) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

