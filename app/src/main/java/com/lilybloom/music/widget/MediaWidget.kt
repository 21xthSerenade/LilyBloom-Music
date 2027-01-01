package com.lilybloom.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.lilybloom.music.MainActivity
import com.lilybloom.music.R
import com.lilybloom.music.playback.PlayerDeepLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * The home-screen widgets: five designs over one engine.
 *
 * The large lyric widget follows the system light and dark mode. The other
 * four are the cover edge to edge with white type over a bottom scrim, so
 * they read the same in either mode. There is no per-instance setup: the
 * design is chosen in the launcher picker.
 */
abstract class MediaWidget : AppWidgetProvider() {

    protected abstract val variant: WidgetVariant
    protected abstract val fallbackWidthDp: Int
    protected open val fallbackHeightDp: Int = FALLBACK_HEIGHT_DP

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        renderAsync(context, ids)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        newOptions: Bundle?,
    ) {
        renderAsync(context, intArrayOf(id), newOptions?.let { mapOf(id to it) })
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        for (id in ids) {
            lastArt.remove(id)
            lastLayout.remove(id)
            lastFingerprint.remove(id)
            MediaWidgetProgress.forgetGlyph(id)
        }
    }

    override fun onDisabled(context: Context) {
        MediaWidgetArt.clear()
        lastArt.clear()
        lastLayout.clear()
        lastFingerprint.clear()
        MediaWidgetProgress.forgetAllGlyphs()
    }

    private fun renderAsync(
        context: Context,
        ids: IntArray,
        optionsById: Map<Int, Bundle>? = null,
    ) {
        val generation = nextGeneration()
        val pending = goAsync()
        val app = context.applicationContext
        val variant = variant
        val fallbackWidth = fallbackWidthDp
        val fallbackHeight = fallbackHeightDp
        scope.launch {
            try {
                render(
                    app, variant, ids, fallbackWidth, fallbackHeight,
                    SystemClock.elapsedRealtime() + BROADCAST_BUDGET_MS,
                    generation, optionsById,
                )
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {

        /** Every provider this widget ships as, with its design and fallback size. */
        internal val PROVIDERS = listOf(
            Provider(MediaWidgetLyric::class.java, WidgetVariant.LYRIC, WIDE_WIDTH_DP, LARGE_HEIGHT_DP),
            Provider(MediaWidgetSquare::class.java, WidgetVariant.SQUARE, SQUARE_WIDTH_DP, FALLBACK_HEIGHT_DP),
            Provider(MediaWidgetWide::class.java, WidgetVariant.WIDE, WIDE_WIDTH_DP, FALLBACK_HEIGHT_DP),
            Provider(MediaWidgetCircle::class.java, WidgetVariant.CIRCLE, SQUARE_WIDTH_DP, FALLBACK_HEIGHT_DP),
            Provider(MediaWidgetVertical::class.java, WidgetVariant.VERTICAL, SQUARE_WIDTH_DP, LARGE_HEIGHT_DP),
        )

        internal val PROVIDER_CLASSES = PROVIDERS.map { it.clazz }

        internal class Provider(
            val clazz: Class<out MediaWidget>,
            val variant: WidgetVariant,
            val fallbackWidthDp: Int,
            val fallbackHeightDp: Int,
        )

        /** The layout [id] last drew in full, for partial progress updates. */
        internal fun layoutOf(id: Int): Int? = lastLayout[id]

        /** Redraws every placed widget of any kind. */
        fun refresh(context: Context) {
            val generation = nextGeneration()
            val app = context.applicationContext
            MediaWidgetProgress.sync(app)
            scope.launch {
                val manager = runCatching { AppWidgetManager.getInstance(app) }.getOrNull()
                    ?: return@launch
                for (provider in PROVIDERS) {
                    val ids = runCatching {
                        manager.getAppWidgetIds(ComponentName(app, provider.clazz))
                    }.getOrNull()
                    if (ids == null || ids.isEmpty()) continue
                    render(
                        app, provider.variant, ids,
                        provider.fallbackWidthDp, provider.fallbackHeightDp,
                        deadline = null, generation = generation,
                    )
                }
            }
        }

        private suspend fun render(
            context: Context,
            variant: WidgetVariant,
            ids: IntArray,
            fallbackWidthDp: Int,
            fallbackHeightDp: Int,
            deadline: Long?,
            generation: Long,
            optionsById: Map<Int, Bundle>? = null,
        ) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull()
                ?: return
            val snapshot = MediaWidgetSnapshot.loadForWidget(context)
            for (id in ids) {
                val budget = when (deadline) {
                    null -> RENDER_TIMEOUT_MS
                    else -> minOf(RENDER_TIMEOUT_MS, deadline - SystemClock.elapsedRealtime())
                }
                if (budget <= 0L) return
                val done = withTimeoutOrNull(budget) {
                    renderOne(
                        context, manager, variant, id, snapshot,
                        fallbackWidthDp, fallbackHeightDp, generation,
                        optionsById?.get(id),
                    )
                }
                if (done == null && generation == renderGeneration.get()) {
                    scheduleRetry(context, id)
                }
            }
        }

        private suspend fun renderOne(
            context: Context,
            manager: AppWidgetManager,
            variant: WidgetVariant,
            id: Int,
            snapshot: MediaWidgetSnapshot,
            fallbackWidthDp: Int,
            fallbackHeightDp: Int,
            generation: Long,
            optionsOverride: Bundle?,
        ) {
            val size = measure(context, manager, id, fallbackWidthDp, fallbackHeightDp, optionsOverride)
            val layout = layoutOf(variant)
            val key = snapshot.artworkUrl ?: KEY_NO_ARTWORK
            val art = artFor(context, variant, snapshot, size, key)
            if (generation != renderGeneration.get()) return
            val fresh = MediaWidgetSnapshot.loadForWidget(context)
            val fingerprint = fingerprint(variant, fresh, size, art)
            if (lastFingerprint[id] == fingerprint && lastLayout[id] == layout) return
            manager.push(id, views(context, variant, fresh, size, art))
            MediaWidgetProgress.noteGlyph(id, fresh.isPlaying)
            lastArt[id] = art
            lastLayout[id] = layout
            lastFingerprint[id] = fingerprint
        }

        private suspend fun artFor(
            context: Context,
            variant: WidgetVariant,
            snapshot: MediaWidgetSnapshot,
            size: Size,
            key: String,
        ): Bitmap {
            val density = context.resources.displayMetrics.density
            return when (variant) {
                WidgetVariant.LYRIC -> {
                    val px = (56 * density).roundToInt().coerceAtLeast(1)
                    MediaWidgetArt.render(
                        context, snapshot.artworkUrl, px, px, key,
                        cornerRadiusPx = 14 * density, scrim = false,
                    )
                }
                WidgetVariant.CIRCLE -> {
                    val px = minOf(size.widthPx, size.heightPx).coerceAtLeast(1)
                    MediaWidgetArt.circle(context, snapshot.artworkUrl, px, key)
                        ?: MediaWidgetArt.render(
                            context, null, px, px, KEY_NO_ARTWORK,
                            cornerRadiusPx = px / 2f, scrim = false,
                        )
                }
                else -> MediaWidgetArt.render(
                    context, snapshot.artworkUrl, size.widthPx, size.heightPx, key,
                    cornerRadiusPx = context.resources.getDimension(R.dimen.widget_corner_radius),
                    scrim = true,
                )
            }
        }

        internal fun layoutOf(variant: WidgetVariant): Int = when (variant) {
            WidgetVariant.LYRIC -> R.layout.widget_lyric_large
            WidgetVariant.SQUARE -> R.layout.widget_art_square
            WidgetVariant.WIDE -> R.layout.widget_art_wide
            WidgetVariant.CIRCLE -> R.layout.widget_art_circle
            WidgetVariant.VERTICAL -> R.layout.widget_art_vertical
        }

        internal class Size(val widthDp: Int, val heightDp: Int, val widthPx: Int, val heightPx: Int) {
            val sizeKey: String = "${widthDp}x$heightDp"
        }

        private fun measure(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            fallbackWidthDp: Int,
            fallbackHeightDp: Int,
            optionsOverride: Bundle?,
        ): Size {
            val options = optionsOverride ?: runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
            val portrait = context.resources.configuration.orientation !=
                Configuration.ORIENTATION_LANDSCAPE
            fun dim(minKey: String, maxKey: String, fallback: Int): Int {
                val min = options?.getInt(minKey, 0) ?: 0
                val max = options?.getInt(maxKey, 0) ?: 0
                val value = if (portrait) min else max
                return if (value > 0) value else fallback
            }
            val widthDp = dim(
                AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
                AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,
                fallbackWidthDp,
            )
            val heightDp = dim(
                AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,
                AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,
                fallbackHeightDp,
            )
            val density = context.resources.displayMetrics.density
            fun px(dp: Int): Int =
                (dp * density).roundToInt().coerceIn(1, MAX_BITMAP_PX.toInt())
            return Size(widthDp, heightDp, px(widthDp), px(heightDp))
        }

        private fun fingerprint(
            variant: WidgetVariant,
            snapshot: MediaWidgetSnapshot,
            size: Size,
            art: Bitmap,
        ): String {
            val now = SystemClock.elapsedRealtime()
            return listOf(
                variant, snapshot.mediaId, snapshot.title, snapshot.artist,
                snapshot.artworkUrl, snapshot.isPlaying, snapshot.hasPrevious,
                snapshot.hasNext, snapshot.isLiked, snapshot.canLike,
                snapshot.lyricLine, snapshot.progressAt(now) / PROGRESS_FINGERPRINT_STEP,
                if (variant == WidgetVariant.LYRIC) snapshot.positionAt(now) / 1_000L else 0L,
                snapshot.durationMs, size.sizeKey, System.identityHashCode(art),
            ).joinToString("|")
        }

        private fun views(
            context: Context,
            variant: WidgetVariant,
            snapshot: MediaWidgetSnapshot,
            size: Size,
            art: Bitmap,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, layoutOf(variant))
            val dark = (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val now = SystemClock.elapsedRealtime()
            val open = openPlayer(context)
            views.setOnClickPendingIntent(R.id.widget_root, open)
            views.setImageViewBitmap(R.id.widget_art, art)

            if (variant != WidgetVariant.CIRCLE) {
                views.setTextViewText(
                    R.id.widget_title,
                    snapshot.title.ifBlank {
                        context.getString(R.string.widget_nothing_played)
                    },
                )
                views.setTextViewText(R.id.widget_artist, snapshot.artist)
            }
            if (variant == WidgetVariant.LYRIC) {
                val primary = if (dark) TEXT_PRIMARY_DARK else TEXT_PRIMARY_LIGHT
                val secondary = if (dark) TEXT_SECONDARY_DARK else TEXT_SECONDARY_LIGHT
                views.setTextColor(R.id.widget_title, primary)
                views.setTextColor(R.id.widget_artist, secondary)
                views.setTextColor(R.id.widget_lyric, primary)
                views.setTextColor(R.id.widget_elapsed, secondary)
                views.setTextColor(R.id.widget_duration, secondary)
                views.setTextViewText(R.id.widget_lyric, snapshot.lyricLine)
                views.setViewVisibility(
                    R.id.widget_lyric,
                    if (snapshot.lyricLine.isBlank()) View.INVISIBLE else View.VISIBLE,
                )
                views.setTextViewText(
                    R.id.widget_elapsed,
                    MediaWidgetSnapshot.formatTime(snapshot.positionAt(now)),
                )
                views.setTextViewText(
                    R.id.widget_duration,
                    if (snapshot.durationMs > 0L) {
                        MediaWidgetSnapshot.formatTime(snapshot.durationMs)
                    } else {
                        ""
                    },
                )
            }
            if (variant != WidgetVariant.CIRCLE) {
                views.setProgressBar(
                    R.id.widget_progress,
                    MediaWidgetSnapshot.PROGRESS_MAX,
                    snapshot.progressAt(now),
                    false,
                )
                views.setViewVisibility(
                    R.id.widget_progress,
                    if (snapshot.hasTrack && snapshot.durationMs > 0L) {
                        View.VISIBLE
                    } else {
                        View.INVISIBLE
                    },
                )
            }

            views.setImageViewResource(
                R.id.widget_toggle,
                MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying),
            )
            views.setContentDescription(
                R.id.widget_toggle,
                context.getString(MediaWidgetSnapshot.toggleLabelRes(snapshot.isPlaying)),
            )
            // The pause disc is solid white, so its glyph is ink. The lyric
            // widget's primary squircle inverts with the theme instead.
            val toggleTint = when (variant) {
                WidgetVariant.LYRIC -> if (dark) TEXT_PRIMARY_LIGHT else TEXT_PRIMARY_DARK
                else -> TEXT_PRIMARY_LIGHT
            }
            views.setInt(R.id.widget_toggle, "setColorFilter", toggleTint)
            val sideTint = when (variant) {
                WidgetVariant.LYRIC -> if (dark) TEXT_PRIMARY_DARK else TEXT_PRIMARY_LIGHT
                else -> TEXT_PRIMARY_DARK
            }
            views.setInt(R.id.widget_previous, "setColorFilter", sideTint)
            views.setInt(R.id.widget_next, "setColorFilter", sideTint)

            if (variant == WidgetVariant.WIDE) {
                views.setViewVisibility(
                    R.id.widget_like,
                    if (snapshot.canLike) View.VISIBLE else View.GONE,
                )
                views.setImageViewResource(
                    R.id.widget_like,
                    if (snapshot.isLiked) {
                        R.drawable.ic_widget_star_filled
                    } else {
                        R.drawable.ic_widget_star
                    },
                )
                views.setInt(R.id.widget_like, "setColorFilter", TEXT_PRIMARY_DARK)
                views.setContentDescription(
                    R.id.widget_like,
                    context.getString(
                        if (snapshot.isLiked) R.string.remove_from_liked else R.string.like,
                    ),
                )
            }

            if (snapshot.hasTrack) {
                views.setImageAlpha(R.id.widget_toggle, ALPHA_ENABLED)
                views.setImageAlpha(
                    R.id.widget_previous,
                    if (snapshot.hasPrevious) ALPHA_ENABLED else ALPHA_DISABLED,
                )
                views.setImageAlpha(
                    R.id.widget_next,
                    if (snapshot.hasNext) ALPHA_ENABLED else ALPHA_DISABLED,
                )
                views.setOnClickPendingIntent(
                    R.id.widget_toggle,
                    MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_TOGGLE),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_previous,
                    MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_PREVIOUS),
                )
                views.setOnClickPendingIntent(
                    R.id.widget_next,
                    MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_NEXT),
                )
                if (variant == WidgetVariant.WIDE) {
                    views.setImageAlpha(R.id.widget_like, ALPHA_ENABLED)
                    views.setOnClickPendingIntent(
                        R.id.widget_like,
                        MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_LIKE),
                    )
                }
            } else {
                for (button in intArrayOf(
                    R.id.widget_previous, R.id.widget_toggle, R.id.widget_next,
                )) {
                    views.setImageAlpha(button, ALPHA_DISABLED)
                    views.setOnClickPendingIntent(button, open)
                }
                if (variant == WidgetVariant.WIDE) {
                    views.setImageAlpha(R.id.widget_like, ALPHA_DISABLED)
                    views.setOnClickPendingIntent(R.id.widget_like, open)
                }
            }
            return views
        }

        internal fun RemoteViews.setImageAlpha(viewId: Int, alpha: Int) =
            setInt(viewId, "setImageAlpha", alpha)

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

        internal fun AppWidgetManager.push(id: Int, views: RemoteViews) {
            runCatching { updateAppWidget(id, views) }
        }

        internal fun scheduleRetry(context: Context, id: Int) {
            val count = (retryCounts[id] ?: 0) + 1
            if (count > MAX_RENDER_RETRIES) return
            retryCounts[id] = count
            val app = context.applicationContext
            Handler(Looper.getMainLooper()).postDelayed({ refresh(app) }, RETRY_DELAY_MS)
        }

        internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        internal val lastArt = ConcurrentHashMap<Int, Bitmap>()
        internal val lastLayout = ConcurrentHashMap<Int, Int>()
        internal val lastFingerprint = ConcurrentHashMap<Int, String>()
        internal val retryCounts = ConcurrentHashMap<Int, Int>()
        internal val renderGeneration = AtomicLong(0L)
        internal fun nextGeneration(): Long = renderGeneration.incrementAndGet()

        internal const val RENDER_TIMEOUT_MS = 8_000L
        internal const val BROADCAST_BUDGET_MS = 8_000L
        internal const val MAX_BITMAP_PX = 1024f
        internal const val PROGRESS_FINGERPRINT_STEP = 5
        internal const val MAX_RENDER_RETRIES = 2
        internal const val RETRY_DELAY_MS = 1_500L
        internal const val ALPHA_ENABLED = 255
        internal const val ALPHA_DISABLED = 90
        internal const val TEXT_PRIMARY_DARK = 0xFFFFFFFF.toInt()
        internal const val TEXT_SECONDARY_DARK = 0xB3FFFFFF.toInt()
        internal const val TEXT_PRIMARY_LIGHT = 0xFF111318.toInt()
        internal const val TEXT_SECONDARY_LIGHT = 0xB3111318.toInt()
        internal const val KEY_NO_ARTWORK = "no-artwork"
        internal const val REQUEST_OPEN_PLAYER = 0
    }
}
