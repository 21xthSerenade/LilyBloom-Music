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

/**
 * Keeps the widgets' progress bars (and the large widget's elapsed time)
 * moving while a track plays.
 *
 * A full widget update parcels the artwork bitmap to the launcher, which
 * is far too much to do every second for a hairline. A partial update
 * carries only the views it names, so this sends a RemoteViews holding
 * nothing but the progress bar — and, on the large layout, the elapsed
 * text — once a second, extrapolated from the position the playback
 * service last published ([MediaWidgetSnapshot.positionAt]). The service
 * republishes on every seek, pause and track change, so the extrapolation
 * is re-anchored at exactly the moments it could drift.
 *
 * Every beat also re-asserts the toggle glyph, read fresh from the
 * snapshot at push time, so it can never sit stuck on play — or
 * inverted against the notification — while music plays. Only when
 * it changed, though: this object keeps the one record of which
 * glyph each instance already shows (see the glyph gate below),
 * and re-setting the same image resource is a repaint the launcher
 * can blink. The vinyl
 * disc does not turn out here: it rests upright and still, and the
 * mini player's disc is the one that keeps turning in the app.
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
            // The loop only re-asserts the glyph while playing, so the
            // pause itself gets one correction push: paused must read
            // play, never a leftover pause glyph from a stale render.
            if (wasRunning) pushGlyph(context)
        }
    }

    /**
     * One glyph-only partial update to every placed widget, from a
     * snapshot read at push time — never one captured earlier, which
     * is how a glyph ended up stuck against the real state.
     */
    private fun pushGlyph(context: Context) {
        pushGlyph(context, MediaWidgetSnapshot.loadForWidget(context).isPlaying)
    }

    /**
     * The same glyph-only push for a state the caller already knows:
     * the optimistic flip the instant a toggle tap lands, and the
     * authoritative state the session reports once the command has
     * run. Neither waits for a render, an artwork fetch or the
     * service's next publish — waiting on any of those is what left
     * the icon a press behind. An instance whose layout this process
     * has not drawn yet is skipped here and covered by the full
     * refresh the caller also triggers.
     */
    internal fun pushGlyph(context: Context, isPlaying: Boolean) {
        val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
        val icon = MediaWidgetSnapshot.toggleIconRes(isPlaying)
        val label = context.getString(MediaWidgetSnapshot.toggleLabelRes(isPlaying))
        for (provider in MediaWidget.PROVIDER_CLASSES) {
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(context, provider))
            }.getOrNull() ?: continue
            for (id in ids) {
                // Already showing this glyph: a partial update that
                // sets the same image resource again is a repaint
                // the launcher may blink, and the confirm reads
                // after a tap used to send three of them.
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

    /**
     * The toggle icon each widget instance is already showing, by
     * widget id across every provider and the capsule (ids are
     * unique across providers). Every push path records here —
     * glyph-only pushes, the progress beat, and the full and
     * partial renders in [MediaWidget] and [MediaWidgetPill] via
     * [noteGlyph] — so "already showing it" is one fact with one
     * keeper, and no path repaints a glyph that is already up.
     * Empty after a process restart, which costs one repaint.
     */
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

    /** One partial update to every placed widget. False when the loop should stop. */
    private fun pushProgress(context: Context): Boolean {
        // Read fresh on every beat: progress, elapsed time and the
        // glyph all answer the state at push time.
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
                // The layout this instance last drew in full. A partial
                // update inflates against a layout, so it has to be the
                // one already on screen or the launcher rebuilds the
                // widget around the progress bar alone.
                val layout = MediaWidget.layoutOf(id) ?: continue
                val views = RemoteViews(context.packageName, layout)
                views.setProgressBar(
                    R.id.widget_progress,
                    MediaWidgetSnapshot.PROGRESS_MAX,
                    snapshot.progressAt(now),
                    false,
                )
                // The glyph rides the beat only when it actually
                // changed; setting the same image resource every
                // second is a repaint with nothing to say.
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
        // The 4x1 capsule has no progress bar; its glyph is still
        // re-asserted on the same beat, from the same fresh read.
        val pillIds = runCatching {
            manager.getAppWidgetIds(ComponentName(context, MediaWidgetPill::class.java))
        }.getOrNull() ?: intArrayOf()
        for (id in pillIds) {
            anyWidget = true
            // No progress bar to move here, so a beat whose glyph
            // already matches sends nothing at all.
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
