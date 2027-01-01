package com.lilybloom.music.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.RemoteViews
import com.lilybloom.music.R
import java.util.concurrent.ConcurrentHashMap

/** Keeps the widgets' progress bars (and the large widget's elapsed time) moving while a. */
internal object MediaWidgetProgress {

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var running = false

    private val tick = object : Runnable {
        override fun run() {
            val context = appContext ?: run {
                running = false
                return
            }
            if (!pushProgress(context)) {
                running = false
                return
            }
            handler.postDelayed(this, TICK_MS)
        }
    }

    /** Starts or stops the loop to match what the snapshot says is playing. */
    fun sync(context: Context) {
        appContext = context.applicationContext
        val snapshot = MediaWidgetSnapshot.loadForWidget(context)
        if (snapshot.hasTrack && snapshot.isPlaying) {
            if (!running) {
                running = true
                handler.removeCallbacks(tick)
                handler.postDelayed(tick, TICK_MS)
            }
        } else {
            val wasRunning = running
            running = false
            handler.removeCallbacks(tick)
            if (wasRunning) pushGlyph(context)
        }
    }

    /** One glyph-only partial update to every placed widget. */
    private fun pushGlyph(context: Context) {
        pushGlyph(context, MediaWidgetSnapshot.loadForWidget(context).isPlaying)
    }

    /** The same glyph-only push for a state the caller already knows. */
    internal fun pushGlyph(context: Context, isPlaying: Boolean) {
        val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
        val icon = MediaWidgetSnapshot.toggleIconRes(isPlaying)
        val label = context.getString(MediaWidgetSnapshot.toggleLabelRes(isPlaying))
        for (provider in MediaWidget.PROVIDER_CLASSES) {
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(context, provider))
            }.getOrNull() ?: continue
            for (id in ids) {
                if (glyphMatches(id, isPlaying)) continue
                val layout = MediaWidget.layoutOf(id) ?: continue
                val views = RemoteViews(context.packageName, layout)
                views.setImageViewResource(R.id.widget_toggle, icon)
                views.setContentDescription(R.id.widget_toggle, label)
                runCatching { manager.partiallyUpdateAppWidget(id, views) }
                    .onSuccess { noteGlyph(id, isPlaying) }
            }
        }
        val pillIds = runCatching {
            manager.getAppWidgetIds(ComponentName(context, MediaWidgetPill::class.java))
        }.getOrNull() ?: intArrayOf()
        for (id in pillIds) {
            if (glyphMatches(id, isPlaying)) continue
            val views = RemoteViews(context.packageName, R.layout.widget_media_pill)
            views.setImageViewResource(R.id.widget_toggle, icon)
            views.setContentDescription(R.id.widget_toggle, label)
            runCatching { manager.partiallyUpdateAppWidget(id, views) }
                .onSuccess { noteGlyph(id, isPlaying) }
        }
    }

    // ---- the glyph gate ----

    /** The toggle icon each widget instance is already showing. */
    private val glyphOnScreen = ConcurrentHashMap<Int, Int>()

    /** True when [id] already shows the glyph for [isPlaying]. */
    internal fun glyphMatches(id: Int, isPlaying: Boolean): Boolean =
        glyphOnScreen[id] == MediaWidgetSnapshot.toggleIconRes(isPlaying)

    /** Records the glyph a push just put on [id]. */
    internal fun noteGlyph(id: Int, isPlaying: Boolean) {
        glyphOnScreen[id] = MediaWidgetSnapshot.toggleIconRes(isPlaying)
    }

    /** A removed widget has no glyph to remember. */
    internal fun forgetGlyph(id: Int) {
        glyphOnScreen.remove(id)
    }

    /** The last widget went away; forget every glyph. */
    internal fun forgetAllGlyphs() {
        glyphOnScreen.clear()
    }

    /** One partial update to every placed widget. */
    private fun pushProgress(context: Context): Boolean {
        val snapshot = MediaWidgetSnapshot.loadForWidget(context)
        if (!snapshot.hasTrack || !snapshot.isPlaying) return false
        val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return false
        val now = SystemClock.elapsedRealtime()
        var anyWidget = false
        for (provider in MediaWidget.PROVIDER_CLASSES) {
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(context, provider))
            }.getOrNull() ?: continue
            for (id in ids) {
                anyWidget = true
                val layout = MediaWidget.layoutOf(id) ?: continue
                val views = RemoteViews(context.packageName, layout)
                val night = context.resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
                views.setImageViewBitmap(
                    R.id.widget_progress,
                    MediaWidgetSeek.bitmap(
                        snapshot.progressAt(now).toFloat() /
                            MediaWidgetSnapshot.PROGRESS_MAX,
                        night,
                    ),
                )
                val glyphChanged = !glyphMatches(id, snapshot.isPlaying)
                if (glyphChanged) {
                    views.setImageViewResource(
                        R.id.widget_toggle,
                        MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying),
                    )
                    views.setContentDescription(
                        R.id.widget_toggle,
                        context.getString(
                            MediaWidgetSnapshot.toggleLabelRes(snapshot.isPlaying),
                        ),
                    )
                }
                if (layout == R.layout.widget_media_large) {
                    views.setTextViewText(
                        R.id.widget_elapsed,
                        MediaWidgetSnapshot.formatTime(snapshot.positionAt(now)),
                    )
                }
                runCatching { manager.partiallyUpdateAppWidget(id, views) }
                    .onSuccess { if (glyphChanged) noteGlyph(id, snapshot.isPlaying) }
            }
        }
        val pillIds = runCatching {
            manager.getAppWidgetIds(ComponentName(context, MediaWidgetPill::class.java))
        }.getOrNull() ?: intArrayOf()
        for (id in pillIds) {
            anyWidget = true
            if (glyphMatches(id, snapshot.isPlaying)) continue
            val views = RemoteViews(context.packageName, R.layout.widget_media_pill)
            views.setImageViewResource(
                R.id.widget_toggle,
                MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying),
            )
            views.setContentDescription(
                R.id.widget_toggle,
                context.getString(
                    MediaWidgetSnapshot.toggleLabelRes(snapshot.isPlaying),
                ),
            )
            runCatching { manager.partiallyUpdateAppWidget(id, views) }
                .onSuccess { noteGlyph(id, snapshot.isPlaying) }
        }
        return anyWidget
    }

    /** Progress, elapsed time and glyph move on the one-second beat. */
    private const val TICK_MS = 1_000L
}
