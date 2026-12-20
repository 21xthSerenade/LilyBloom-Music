package com.lilybloom.music.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.RemoteViews
import com.lilybloom.music.R

/**
 * Keeps the widgets' progress bars (and the large widget's elapsed time)
 * moving while a track plays, and turns any vinyl disc with the playhead.
 *
 * A full widget update parcels the artwork bitmap to the launcher, which
 * is far too much to do every second for a hairline. A partial update
 * carries only the views it names, so this sends a RemoteViews holding
 * nothing but the progress bar — and, on the large layout, the elapsed
 * text — once a second, extrapolated from the position the playback
 * service last published ([MediaWidgetSnapshot.positionAt]). The service
 * republishes on every seek, pause and track change, so the extrapolation
 * is re-anchored at exactly the moments it could drift. The disc turns on
 * a faster, still throttled beat: every [ROTATION_TICK_MS] a partial
 * update carries only a rotation float for widgets actually showing
 * vinyl — the disc bitmap is drawn at rest and cached once, and the host
 * rotates the view — so the turn follows the playhead in small steps
 * instead of jumping a bucket on each full redraw, without parcelling a
 * bitmap per angle. The once-a-second beat also re-asserts the toggle
 * glyph from the same snapshot, so it can never sit inverted against
 * the notification while music plays.
 *
 * Runs only while something is playing and at least one widget is placed;
 * [sync] is called from [MediaWidget.refresh], which the service already
 * calls on every change a widget draws. Paused, finished or widgetless,
 * the loop stops itself rather than waking the process to redraw a bar
 * that is not moving. The process is in the foreground for playback
 * anyway while this runs, so the handler costs no extra wakefulness.
 */
internal object MediaWidgetProgress {

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var running = false
    private var beat = 0

    private val tick = object : Runnable {
        override fun run() {
            val context = appContext ?: run {
                running = false
                return
            }
            beat++
            if (!pushProgress(context, fullBeat = beat % BEATS_PER_SECOND == 0)) {
                running = false
                return
            }
            handler.postDelayed(this, ROTATION_TICK_MS)
        }
    }

    /** Starts or stops the loop to match what the snapshot says is playing. */
    fun sync(context: Context) {
        appContext = context.applicationContext
        val snapshot = MediaWidgetSnapshot.load(context)
        if (snapshot.hasTrack && snapshot.isPlaying) {
            if (!running) {
                running = true
                handler.removeCallbacks(tick)
                handler.postDelayed(tick, ROTATION_TICK_MS)
            }
        } else {
            val wasRunning = running
            running = false
            handler.removeCallbacks(tick)
            // The loop only re-asserts the glyph while playing, so the
            // pause itself gets one correction push: paused must read
            // play, never a leftover pause glyph from a stale render.
            if (wasRunning) pushGlyph(context, snapshot)
        }
    }

    /** One glyph-only partial update to every placed widget. */
    private fun pushGlyph(context: Context, snapshot: MediaWidgetSnapshot) {
        val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
        val icon = MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying)
        val label = context.getString(MediaWidgetSnapshot.toggleLabelRes(snapshot.isPlaying))
        for (provider in MediaWidget.PROVIDER_CLASSES) {
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(context, provider))
            }.getOrNull() ?: continue
            for (id in ids) {
                val layout = MediaWidget.layoutOf(id) ?: continue
                val views = RemoteViews(context.packageName, layout)
                views.setImageViewResource(R.id.widget_toggle, icon)
                views.setContentDescription(R.id.widget_toggle, label)
                if (MediaWidget.vinylVisible(id)) {
                    views.setFloat(
                        R.id.widget_vinyl, "setRotation",
                        snapshot.vinylAngleDegrees(SystemClock.elapsedRealtime()),
                    )
                }
                runCatching { manager.partiallyUpdateAppWidget(id, views) }
            }
        }
        val pillIds = runCatching {
            manager.getAppWidgetIds(ComponentName(context, MediaWidgetPill::class.java))
        }.getOrNull() ?: intArrayOf()
        for (id in pillIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_media_pill)
            views.setImageViewResource(R.id.widget_toggle, icon)
            views.setContentDescription(R.id.widget_toggle, label)
            if (MediaWidgetPill.vinylVisible(id)) {
                views.setFloat(
                    R.id.widget_art, "setRotation",
                    snapshot.vinylAngleDegrees(SystemClock.elapsedRealtime()),
                )
            }
            runCatching { manager.partiallyUpdateAppWidget(id, views) }
        }
    }

    /** One partial update to every placed widget. False when the loop should stop. */
    private fun pushProgress(context: Context, fullBeat: Boolean): Boolean {
        val snapshot = MediaWidgetSnapshot.load(context)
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
                // The layout this instance last drew in full. A partial
                // update inflates against a layout, so it has to be the
                // one already on screen or the launcher rebuilds the
                // widget around the progress bar alone.
                val layout = MediaWidget.layoutOf(id) ?: continue
                val vinyl = MediaWidget.vinylVisible(id)
                if (!fullBeat && !vinyl) continue
                val views = RemoteViews(context.packageName, layout)
                if (vinyl) {
                    views.setFloat(
                        R.id.widget_vinyl,
                        "setRotation",
                        snapshot.vinylAngleDegrees(now),
                    )
                }
                if (fullBeat) {
                    views.setProgressBar(
                        R.id.widget_progress,
                        MediaWidgetSnapshot.PROGRESS_MAX,
                        snapshot.progressAt(now),
                        false,
                    )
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
                    if (layout == R.layout.widget_media_large) {
                        views.setTextViewText(
                            R.id.widget_elapsed,
                            MediaWidgetSnapshot.formatTime(snapshot.positionAt(now)),
                        )
                    }
                }
                runCatching { manager.partiallyUpdateAppWidget(id, views) }
            }
        }
        // The 4x1 capsule has no progress bar; its vinyl disc turns on
        // the same beat, and its glyph is re-asserted on the full beat.
        val pillIds = runCatching {
            manager.getAppWidgetIds(ComponentName(context, MediaWidgetPill::class.java))
        }.getOrNull() ?: intArrayOf()
        for (id in pillIds) {
            anyWidget = true
            val vinyl = MediaWidgetPill.vinylVisible(id)
            if (!fullBeat && !vinyl) continue
            val views = RemoteViews(context.packageName, R.layout.widget_media_pill)
            if (vinyl) {
                views.setFloat(
                    R.id.widget_art,
                    "setRotation",
                    snapshot.vinylAngleDegrees(now),
                )
            }
            if (fullBeat) {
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
            runCatching { manager.partiallyUpdateAppWidget(id, views) }
        }
        return anyWidget
    }

    /**
     * Disc rotation beat. Every tick is a binder call into the launcher
     * and a redraw of the whole widget tree there, so 200ms bought
     * smoothness with the home screen's frame budget. At one turn per
     * 16 seconds a 333ms step is 7.5 degrees: still a turning record,
     * at two thirds of the wake-ups.
     */
    private const val ROTATION_TICK_MS = 333L

    /** Progress, elapsed time and glyph move on the one-second beat. */
    private const val BEATS_PER_SECOND = 3
}
