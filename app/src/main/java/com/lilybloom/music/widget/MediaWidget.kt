package com.lilybloom.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.RemoteViews
import com.lilybloom.music.MainActivity
import com.lilybloom.music.R
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.playback.PlayerDeepLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** The home-screen widget: the cover of what's playing, with the track. */
abstract class MediaWidget : AppWidgetProvider() {

    /** The size to assume when the host hasn't said. */
    protected abstract val fallbackWidthDp: Int
    protected open val fallbackHeightDp: Int = FALLBACK_HEIGHT_DP

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        renderAsync(context, ids)
    }

    /** Fires on every resize, which is a re-render. */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        newOptions: Bundle?,
    ) {
        renderAsync(context, intArrayOf(id), newOptions?.let { mapOf(id to it) })
    }

    /** A widget that has been dragged off the home screen has no last cover. */
    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) {
            lastArt.remove(id)
            lastVinyl.remove(id)
            lastLayout.remove(id)
            lastSizeKey.remove(id)
            lastConfig.remove(id)
            lastFingerprint.remove(id)
            MediaWidgetProgress.forgetGlyph(id)
            MediaWidgetConfig.delete(context, id)
        }
    }

    override fun onDisabled(context: Context) {
        MediaWidgetArt.clear()
        lastArt.clear()
        lastVinyl.clear()
        lastLayout.clear()
        lastSizeKey.clear()
        lastConfig.clear()
        lastFingerprint.clear()
        MediaWidgetProgress.forgetAllGlyphs()
    }

    /** Renders off the broadcast thread, holding the broadcast open while it runs. */
    private fun renderAsync(
        context: Context,
        ids: IntArray,
        optionsById: Map<Int, Bundle>? = null,
    ) {
        val generation = nextGeneration()
        val pending = goAsync()
        val app = context.applicationContext
        val fallbackWidth = fallbackWidthDp
        val fallbackHeight = fallbackHeightDp
        scope.launch {
            try {
                render(
                    app,
                    ids,
                    fallbackWidth,
                    fallbackHeight,
                    SystemClock.elapsedRealtime() + BROADCAST_BUDGET_MS,
                    generation,
                    optionsById,
                )
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {

        /** The measured width at which the track is worth setting beside the transport rather than. */
        const val WIDE_LAYOUT_MIN_DP = 215

        /** The measured height at which the large layout earns its disc. */
        const val LARGE_LAYOUT_MIN_HEIGHT_DP = 215

        /** Every provider this widget ships as, for id lookups. */
        internal val PROVIDER_CLASSES = listOf(
            MediaWidgetSquare::class.java,
            MediaWidgetWide::class.java,
            MediaWidgetLarge::class.java,
        )

        /** The layout [id] last drew in full, for partial progress updates. */
        internal fun layoutOf(id: Int): Int? = lastLayout[id]

        /** Redraws every placed widget of any kind, the 4×1 included. */
        fun refresh(context: Context) {
            val generation = nextGeneration()
            val app = context.applicationContext
            MediaWidgetPill.refresh(app)
            MediaWidgetProgress.sync(app)
            scope.launch {
                val manager = runCatching { AppWidgetManager.getInstance(app) }.getOrNull() ?: return@launch
                for ((provider, fallbackWidthDp, fallbackHeightDp) in PROVIDERS) {
                    val ids = runCatching {
                        manager.getAppWidgetIds(ComponentName(app, provider))
                    }.getOrNull()
                    if (ids == null || ids.isEmpty()) continue
                    render(app, ids, fallbackWidthDp, fallbackHeightDp, deadline = null, generation)
                }
            }
        }

        /** Redraws [ids], each within its own [RENDER_TIMEOUT_MS]. */
        private suspend fun render(
            context: Context,
            ids: IntArray,
            fallbackWidthDp: Int,
            fallbackHeightDp: Int,
            deadline: Long?,
            generation: Long,
            optionsById: Map<Int, Bundle>? = null,
        ) = renderImpl(context, ids, fallbackWidthDp, fallbackHeightDp, deadline, generation, optionsById)

        private suspend fun render(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            snapshot: MediaWidgetSnapshot,
            key: String,
            fallbackWidthDp: Int,
            fallbackHeightDp: Int,
            generation: Long,
            optionsOverride: Bundle? = null,
        ) = renderImpl(context, manager, id, snapshot, key, fallbackWidthDp, fallbackHeightDp, generation, optionsOverride)

        // ---- views ----

        internal fun views(
            context: Context,
            id: Int,
            snapshot: MediaWidgetSnapshot,
            size: WidgetSize,
            config: MediaWidgetConfig,
            art: Bitmap?,
            vinyl: Bitmap?,
            partial: Boolean = false,
        ): RemoteViews = viewsImpl(context, id, snapshot, size, config, art, vinyl, partial)

        /** Everything a push draws, so an unchanged state pushes nothing. */
        internal fun fingerprint(
            snapshot: MediaWidgetSnapshot,
            config: MediaWidgetConfig,
            layout: Int,
            art: Bitmap?,
            vinyl: Bitmap?,
            sizeKey: String,
        ): String {
            val now = SystemClock.elapsedRealtime()
            return listOf(
                snapshot.mediaId, snapshot.title, snapshot.artist, snapshot.artworkUrl,
                snapshot.isPlaying, snapshot.hasPrevious, snapshot.hasNext,
                snapshot.isLiked, snapshot.canLike, snapshot.shuffleEnabled,
                snapshot.lyricLine, snapshot.progressAt(now) / PROGRESS_FINGERPRINT_STEP,
                if (layout == R.layout.widget_media_large) {
                    snapshot.positionAt(now) / 1_000L
                } else {
                    0L
                },
                snapshot.durationMs,
                config, layout, sizeKey,
                System.identityHashCode(art), System.identityHashCode(vinyl),
            ).joinToString("|")
        }

        /** One capped delayed refresh for a render that timed out. */
        internal fun scheduleRetry(context: Context, id: Int) {
            val count = (retryCounts[id] ?: 0) + 1
            if (count > MAX_RENDER_RETRIES) return
            retryCounts[id] = count
            val app = context.applicationContext
            Handler(Looper.getMainLooper()).postDelayed(
                { refresh(app) },
                RETRY_DELAY_MS,
            )
        }

        internal fun transportButtons(layout: Int): IntArray =
            if (layout == R.layout.widget_media_compact) {
                TRANSPORT
            } else {
                TRANSPORT_WITH_LIKE
            }

        internal fun glyphButtons(layout: Int): IntArray =
            (if (layout == R.layout.widget_media_compact) TRANSPORT else TRANSPORT_WITH_LIKE) +
                intArrayOf(R.id.widget_shuffle, R.id.widget_ambient, R.id.widget_floating)

        /** `setImageAlpha` has no dedicated `RemoteViews` helper. */
        internal fun RemoteViews.setImageAlpha(viewId: Int, alpha: Int) =
            setInt(viewId, "setImageAlpha", alpha)

        /** Opens the app on the full player. */
        internal fun openPlayer(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(PlayerDeepLink.EXTRA_OPEN_PLAYER, true)
            return PendingIntent.getActivity(
                context,
                REQUEST_OPEN_PLAYER,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /** Opens the ambient always-on display. */
        internal fun openAmbient(context: Context): PendingIntent {
            val intent = AmbientFullScreen.activityIntent(context)
            return PendingIntent.getActivity(
                context,
                REQUEST_OPEN_AMBIENT,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /** A host that has gone away, or one that rejects the bitmap. */
        internal fun AppWidgetManager.push(id: Int, views: RemoteViews) {
            runCatching { updateAppWidget(id, views) }
        }

        // ---- measuring ----

        /** One measured size and the bucket it falls in. */
        internal class WidgetSize(
            val layout: Int,
            val widthDp: Int,
            val heightDp: Int,
            val widthPx: Int,
            val heightPx: Int,
            val bandDp: Int,
            val bandPx: Int,
            val vinylDp: Int,
            val vinylPx: Int,
            val buttonDp: Int,
            val titleSp: Float,
            val lyricSp: Float,
            val showArtist: Boolean,
            val showLyric: Boolean,
            val showTimes: Boolean,
            val showLikeButton: Boolean,
            val showAmbientButton: Boolean,
            val showShuffleButton: Boolean,
            val showTitle: Boolean,
            val showPrevNext: Boolean,
            val cornerRadiusPx: Float,
            val darkMode: Boolean,
        ) {
            /** Identity of this size for shape and fingerprint checks. */
            val sizeKey: String =
                "$layout|${widthDp}x$heightDp|band$bandDp|btn$buttonDp|vinyl$vinylDp"
        }

        /** The size to draw this instance at, in bitmap pixels. */
        private fun measure(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            fallbackWidthDp: Int,
            fallbackHeightDp: Int,
            config: MediaWidgetConfig,
            optionsOverride: Bundle? = null,
        ): WidgetSize = measureImpl(context, manager, id, fallbackWidthDp, fallbackHeightDp, config, optionsOverride)

        // ---- constants ----

        internal val PROVIDERS = listOf(
            Triple(MediaWidgetSquare::class.java, SQUARE_WIDTH_DP, FALLBACK_HEIGHT_DP),
            Triple(MediaWidgetWide::class.java, WIDE_WIDTH_DP, FALLBACK_HEIGHT_DP),
            Triple(MediaWidgetLarge::class.java, WIDE_WIDTH_DP, LARGE_HEIGHT_DP),
        )

        internal val TRANSPORT =
            intArrayOf(R.id.widget_previous, R.id.widget_toggle, R.id.widget_next)

        internal val TRANSPORT_WITH_LIKE =
            intArrayOf(R.id.widget_like, R.id.widget_previous, R.id.widget_toggle, R.id.widget_next)

        /** Renders run on a process-wide scope rather than one tied to a receiver. */
        internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** How long any one widget's artwork may take before it is given up on. */
        internal const val RENDER_TIMEOUT_MS = 8_000L

        /** How long all of a broadcast's widgets together may take. */
        internal const val BROADCAST_BUDGET_MS = 8_000L

        /** The cover each widget is currently showing. */
        internal val lastArt = ConcurrentHashMap<Int, Bitmap>()

        /** The disc each large widget is currently showing. @see lastArt */
        internal val lastVinyl = ConcurrentHashMap<Int, Bitmap>()

        /** The layout each widget last drew, for partial progress updates. */
        internal val lastLayout = ConcurrentHashMap<Int, Int>()

        /** Config each widget last pushed in full, for partial updates. */
        internal val lastConfig = ConcurrentHashMap<Int, MediaWidgetConfig>()

        /** Measured size each widget last drew, for resize shape checks. */
        internal val lastSizeKey = ConcurrentHashMap<Int, String>()

        /** Consecutive timed-out renders per widget, capping [scheduleRetry]. */
        internal val retryCounts = ConcurrentHashMap<Int, Int>()

        /** Fingerprint of the last push per widget; see [fingerprint]. */
        internal val lastFingerprint = ConcurrentHashMap<Int, String>()

        /** Render generation: every refresh or host update takes the next number. */
        internal val renderGeneration = AtomicLong(0L)

        internal fun nextGeneration(): Long = renderGeneration.incrementAndGet()

        internal const val MAX_BITMAP_PX = 1024f

        /** How far inside the launcher's corner mask the artwork arc is baked. */
        internal const val CORNER_INSET_PX = 1f

        /** Progress quantization for [fingerprint], in PROGRESS_MAX units. */
        internal const val PROGRESS_FINGERPRINT_STEP = 5

        /** The disc's bitmap cap, whatever the density asks for. */
        internal const val MAX_VINYL_PX = 512

        internal const val ALPHA_ENABLED = 255
        internal const val ALPHA_DISABLED = 90

        internal const val TEXT_PRIMARY_DARK = 0xFFFFFFFF.toInt()
        internal const val TEXT_SECONDARY_DARK = 0xB3FFFFFF.toInt()
        internal const val TEXT_LYRIC_DARK = 0xCCFFFFFF.toInt()
        internal const val TEXT_PRIMARY_LIGHT = 0xFF111318.toInt()
        internal const val TEXT_SECONDARY_LIGHT = 0xB3111318.toInt()
        internal const val TEXT_LYRIC_LIGHT = 0xCC111318.toInt()

        /** What the placeholder composite is remembered under. */
        internal const val KEY_NO_ARTWORK = "no-artwork"

        internal const val REQUEST_OPEN_PLAYER = 0
        internal const val REQUEST_OPEN_AMBIENT = 1

        internal const val BAND_DP = 86
        internal const val BAND_SHORT_DP = 68
        internal const val BAND_LARGE_DP = 144
        internal const val BAND_LARGE_SHORT_DP = 118
        internal const val SHORT_HEIGHT_DP = 100
        internal const val LARGE_FULL_HEIGHT_DP = 250
        internal const val ARTIST_MIN_HEIGHT_DP = 120
        internal const val BUTTON_WIDE_DP = 44
        internal const val BUTTON_MID_DP = 40
        internal const val BUTTON_COMPACT_DP = 40
        internal const val BUTTON_SHORT_DP = 36
        internal const val BUTTON_FULL_MIN_WIDTH_DP = 270
        internal const val BUTTON_MID_MIN_WIDTH_DP = 235
        internal const val LIKE_MIN_WIDTH_DP = 228
        internal const val AMBIENT_MIN_WIDTH_DP = 250
        internal const val AMBIENT_COMPACT_MIN_WIDTH_DP = 150
        internal const val SHUFFLE_MIN_WIDTH_DP = 262
        internal const val SHUFFLE_COMPACT_MIN_WIDTH_DP = 132
        internal const val VINYL_LARGE_DP = 124
        internal const val VINYL_WIDE_DP = 72
        internal const val VINYL_COMPACT_DP = 64
        internal const val VINYL_COMPACT_SHORT_DP = 48
        internal const val VINYL_MIN_DP = 56
        internal const val VINYL_MARGIN_DP = 18
        internal const val FONT_EXTRA_BASE_DP = 30f
        internal const val TINY_HEIGHT_DP = 72
        internal const val TINY_WIDTH_DP = 96
        internal const val TINY_BAND_MIN_DP = 36
        internal const val TINY_BUTTON_INSET_DP = 14
        internal const val BUTTON_TINY_DP = 24
        internal const val TALL_WIDTH_DP = 340
        internal const val TALL_HEIGHT_DP = 340
        internal const val HUGE_WIDTH_DP = 440
        internal const val HUGE_HEIGHT_DP = 440
        internal const val BAND_TALL_DP = 104
        internal const val BAND_HUGE_DP = 168
        internal const val BUTTON_TALL_DP = 48
        internal const val BUTTON_HUGE_DP = 52
        internal const val VINYL_HUGE_DP = 240
        internal const val VINYL_WIDE_HUGE_DP = 140
        internal const val VINYL_COMPACT_HUGE_DP = 160
        internal const val VINYL_SIDE_MARGIN_DP = 24
        internal const val FONT_LYRIC_MAX_SCALE = 1.3f
        internal const val MAX_RENDER_RETRIES = 2
        internal const val RETRY_DELAY_MS = 1_500L
    }
}
