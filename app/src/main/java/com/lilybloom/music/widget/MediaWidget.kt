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
import android.widget.RemoteViews
import com.lilybloom.music.MainActivity
import com.lilybloom.music.R
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.playback.PlayerDeepLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt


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
        ) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
            val snapshot = MediaWidgetSnapshot.loadForWidget(context)
            val key = snapshot.artworkUrl ?: KEY_NO_ARTWORK
            for (id in ids) {
                val budget = when (deadline) {
                    null -> RENDER_TIMEOUT_MS
                    else -> minOf(RENDER_TIMEOUT_MS, deadline - SystemClock.elapsedRealtime())
                }
                if (budget <= 0L) return
                val done = withTimeoutOrNull(budget) {
                    render(
                        context, manager, id, snapshot, key,
                        fallbackWidthDp, fallbackHeightDp, generation,
                        optionsById?.get(id),
                    )
                }
                if (done == null && generation == renderGeneration.get()) {
                    scheduleRetry(context, id)
                }
            }
        }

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
        ) {
            val config = MediaWidgetConfig.load(context, id)
            val size = measure(
                context, manager, id, fallbackWidthDp, fallbackHeightDp, config, optionsOverride,
            )
            val prevLayout = lastLayout[id]
            val sameShape = prevLayout == size.layout && lastConfig[id] == config &&
                lastSizeKey[id] == size.sizeKey
            val minimal = config.style == WidgetStyle.MINIMAL
            val clearGlass = config.glass == WidgetGlass.CLEAR
            val cached = MediaWidgetArt.peek(
                key, size.widthPx, size.heightPx, size.bandPx, size.darkMode, minimal, clearGlass,
                config.style,
            )
            val needsVinyl = snapshot.artworkUrl != null && when (config.style) {
                WidgetStyle.VINYL -> true
                WidgetStyle.AUTO -> size.layout == R.layout.widget_media_large
                WidgetStyle.ARTWORK, WidgetStyle.MINIMAL, WidgetStyle.LIQUID_GLASS,
                WidgetStyle.POSTER, WidgetStyle.AMBIENT -> false
            }
            val cachedVinyl = if (needsVinyl) {
                MediaWidgetArt.peekVinyl(key, size.vinylPx)
            } else {
                null
            }
            var earlyPushed = false
            if (cached == null || (needsVinyl && cachedVinyl == null)) {
                if (generation == renderGeneration.get()) {
                    val early = MediaWidgetSnapshot.loadForWidget(context)
                    if (sameShape && lastArt[id] != null) {
                        runCatching {
                            manager.partiallyUpdateAppWidget(
                                id,
                                views(context, id, early, size, config, null, null, partial = true),
                            )
                        }.onSuccess { MediaWidgetProgress.noteGlyph(id, early.isPlaying) }
                    } else {
                        manager.push(id, views(context, id, early, size, config, lastArt[id], lastVinyl[id]))
                        MediaWidgetProgress.noteGlyph(id, early.isPlaying)
                        lastLayout[id] = size.layout
                        lastSizeKey[id] = size.sizeKey
                        lastConfig[id] = config
                    }
                    earlyPushed = true
                }
            }
            val art = cached ?: MediaWidgetArt.render(
                context = context,
                artworkUrl = snapshot.artworkUrl,
                widthPx = size.widthPx,
                heightPx = size.heightPx,
                bandPx = size.bandPx,
                key = key,
                cornerRadiusPx = size.cornerRadiusPx,
                darkMode = size.darkMode,
                minimal = minimal,
                clearGlass = clearGlass,
                style = config.style,
            )
            val vinyl = cachedVinyl ?: if (needsVinyl) {
                MediaWidgetArt.vinyl(context, snapshot.artworkUrl, size.vinylPx, key)
            } else {
                null
            }
            if (generation != renderGeneration.get()) return
            val fresh = MediaWidgetSnapshot.loadForWidget(context)
            val fingerprint = fingerprint(fresh, config, size.layout, art, vinyl, size.sizeKey)
            if (!earlyPushed && fingerprint == lastFingerprint[id]) return
            val partial = sameShape && lastArt[id] === art &&
                (vinyl == null || lastVinyl[id] === vinyl) && lastFingerprint[id] != null
            lastArt[id] = art
            if (vinyl != null) lastVinyl[id] = vinyl else lastVinyl.remove(id)
            lastLayout[id] = size.layout
            lastSizeKey[id] = size.sizeKey
            lastConfig[id] = config
            lastFingerprint[id] = fingerprint
            retryCounts.remove(id)
            if (partial) {
                runCatching {
                    manager.partiallyUpdateAppWidget(
                        id,
                        views(context, id, fresh, size, config, null, null, partial = true),
                    )
                }.onSuccess { MediaWidgetProgress.noteGlyph(id, fresh.isPlaying) }
            } else {
                manager.push(id, views(context, id, fresh, size, config, art, vinyl))
                MediaWidgetProgress.noteGlyph(id, fresh.isPlaying)
            }
        }

        // ---- views ----

        private fun views(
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
        private fun fingerprint(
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
        private fun scheduleRetry(context: Context, id: Int) {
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
        private fun AppWidgetManager.push(id: Int, views: RemoteViews) {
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
        ): WidgetSize {
            val options = optionsOverride
                ?: runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
            val configuration = context.resources.configuration
            val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val widthDp = options?.getInt(
                if (landscape) {
                    AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                } else {
                    AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
                },
            )?.takeIf { it > 0 } ?: fallbackWidthDp
            val heightDp = options?.getInt(
                if (landscape) {
                    AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                } else {
                    AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
                },
            )?.takeIf { it > 0 } ?: fallbackHeightDp

            val tinyHeight = heightDp < TINY_HEIGHT_DP
            val tinyWidth = widthDp < TINY_WIDTH_DP
            val layout = if (tinyHeight || tinyWidth) {
                R.layout.widget_media_compact
            } else when (config.variant) {
                WidgetVariant.COMPACT -> R.layout.widget_media_compact
                WidgetVariant.WIDE ->
                    if (widthDp >= 180) R.layout.widget_media_wide else R.layout.widget_media_compact
                WidgetVariant.LARGE -> when {
                    widthDp >= 180 && heightDp >= 180 -> R.layout.widget_media_large
                    widthDp >= WIDE_LAYOUT_MIN_DP -> R.layout.widget_media_wide
                    else -> R.layout.widget_media_compact
                }
                WidgetVariant.AUTO -> when {
                    widthDp >= WIDE_LAYOUT_MIN_DP && heightDp >= LARGE_LAYOUT_MIN_HEIGHT_DP ->
                        R.layout.widget_media_large
                    widthDp >= WIDE_LAYOUT_MIN_DP -> R.layout.widget_media_wide
                    else -> R.layout.widget_media_compact
                }
            }
            val resources = context.resources
            val density = resources.displayMetrics.density
            val rawWidth = widthDp * density
            val rawHeight = heightDp * density
            val longest = maxOf(rawWidth, rawHeight)
            val scale = if (longest > MAX_BITMAP_PX) MAX_BITMAP_PX / longest else 1f
            val short = heightDp < SHORT_HEIGHT_DP
            val fontScale = configuration.fontScale
            val fontExtraDp = if (fontScale > 1f) {
                ((fontScale - 1f) * FONT_EXTRA_BASE_DP).roundToInt()
            } else {
                0
            }
            val bandDp = (when {
                tinyHeight -> heightDp.coerceIn(TINY_BAND_MIN_DP, BAND_SHORT_DP)
                layout == R.layout.widget_media_large && heightDp >= HUGE_HEIGHT_DP ->
                    BAND_HUGE_DP
                layout == R.layout.widget_media_large ->
                    if (heightDp >= LARGE_FULL_HEIGHT_DP) BAND_LARGE_DP else BAND_LARGE_SHORT_DP
                heightDp >= HUGE_HEIGHT_DP -> BAND_TALL_DP
                short -> BAND_SHORT_DP
                else -> BAND_DP
            } + if (tinyHeight) 0 else fontExtraDp)
                .coerceAtMost(heightDp.coerceAtLeast(TINY_BAND_MIN_DP))
            val band = (bandDp * density).roundToInt()
            val buttonDp = when {
                tinyHeight -> (heightDp - TINY_BUTTON_INSET_DP)
                    .coerceIn(BUTTON_TINY_DP, BUTTON_SHORT_DP)
                widthDp >= HUGE_WIDTH_DP || heightDp >= HUGE_HEIGHT_DP -> BUTTON_HUGE_DP
                widthDp >= TALL_WIDTH_DP || heightDp >= TALL_HEIGHT_DP -> BUTTON_TALL_DP
                short -> BUTTON_SHORT_DP
                layout == R.layout.widget_media_compact -> BUTTON_COMPACT_DP
                widthDp >= BUTTON_FULL_MIN_WIDTH_DP -> BUTTON_WIDE_DP
                widthDp >= BUTTON_MID_MIN_WIDTH_DP -> BUTTON_MID_DP
                else -> BUTTON_SHORT_DP
            }
            val vinylRoomDp = minOf(
                heightDp - bandDp - VINYL_MARGIN_DP,
                widthDp - VINYL_SIDE_MARGIN_DP,
            )
            val vinylDp = when (layout) {
                R.layout.widget_media_large -> maxOf(
                    VINYL_LARGE_DP, vinylRoomDp.coerceAtMost(VINYL_HUGE_DP),
                )
                R.layout.widget_media_wide -> maxOf(
                    VINYL_WIDE_DP, vinylRoomDp.coerceAtMost(VINYL_WIDE_HUGE_DP),
                )
                else -> if (short) {
                    VINYL_COMPACT_SHORT_DP
                } else {
                    maxOf(
                        VINYL_COMPACT_DP,
                        vinylRoomDp.coerceAtMost(VINYL_COMPACT_HUGE_DP),
                    )
                }
            }
            val vinylPx = (vinylDp * density).roundToInt().coerceAtMost(MAX_VINYL_PX)
            val systemDark = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val darkMode = when {
                config.style == WidgetStyle.POSTER || config.style == WidgetStyle.AMBIENT ||
                    config.style == WidgetStyle.VINYL -> true
                config.glass == WidgetGlass.DARK -> true
                config.glass == WidgetGlass.LIGHT -> false
                else -> systemDark
            }
            val titleSp = when {
                widthDp >= HUGE_WIDTH_DP && heightDp >= HUGE_HEIGHT_DP -> 20f
                widthDp >= TALL_WIDTH_DP && heightDp >= TALL_HEIGHT_DP -> 18f
                short -> 14f
                config.style == WidgetStyle.POSTER -> 21f
                config.style == WidgetStyle.AMBIENT || config.style == WidgetStyle.MINIMAL -> 15f
                layout == R.layout.widget_media_compact && widthDp < 140 -> 15f
                else -> 16f
            }
            return WidgetSize(
                layout = layout,
                widthDp = widthDp,
                heightDp = heightDp,
                widthPx = (rawWidth * scale).roundToInt().coerceAtLeast(1),
                heightPx = (rawHeight * scale).roundToInt().coerceAtLeast(1),
                bandDp = bandDp,
                bandPx = (band * scale).roundToInt().coerceAtLeast(1),
                vinylDp = vinylDp,
                vinylPx = vinylPx,
                buttonDp = buttonDp,
                titleSp = titleSp,
                lyricSp = when {
                    widthDp >= HUGE_WIDTH_DP && heightDp >= HUGE_HEIGHT_DP -> 14f
                    short -> 11f
                    config.style == WidgetStyle.AMBIENT -> 14f
                    else -> 12f
                },
                showArtist = when (layout) {
                    R.layout.widget_media_large -> heightDp >= LARGE_FULL_HEIGHT_DP
                    R.layout.widget_media_wide -> heightDp >= ARTIST_MIN_HEIGHT_DP
                    else -> false
                },
                showLyric = !tinyHeight && (layout == R.layout.widget_media_large ||
                    (!short && fontScale <= FONT_LYRIC_MAX_SCALE)),
                showTimes = layout == R.layout.widget_media_large &&
                    heightDp >= LARGE_FULL_HEIGHT_DP,
                showLikeButton = widthDp >= LIKE_MIN_WIDTH_DP,
                showAmbientButton = when (layout) {
                    R.layout.widget_media_compact -> widthDp >= AMBIENT_COMPACT_MIN_WIDTH_DP
                    else -> widthDp >= AMBIENT_MIN_WIDTH_DP
                },
                showShuffleButton = when (layout) {
                    R.layout.widget_media_compact -> widthDp >= SHUFFLE_COMPACT_MIN_WIDTH_DP
                    else -> widthDp >= SHUFFLE_MIN_WIDTH_DP
                },
                showTitle = !tinyHeight,
                showPrevNext = !tinyWidth,
                cornerRadiusPx = (
                    resources.getDimension(R.dimen.widget_corner_radius) * scale -
                        CORNER_INSET_PX
                    ).coerceAtLeast(0f),
                darkMode = darkMode,
            )
        }

        // ---- constants ----

        private val PROVIDERS = listOf(
            Triple(MediaWidgetSquare::class.java, SQUARE_WIDTH_DP, FALLBACK_HEIGHT_DP),
            Triple(MediaWidgetWide::class.java, WIDE_WIDTH_DP, FALLBACK_HEIGHT_DP),
            Triple(MediaWidgetLarge::class.java, WIDE_WIDTH_DP, LARGE_HEIGHT_DP),
        )

        private val TRANSPORT =
            intArrayOf(R.id.widget_previous, R.id.widget_toggle, R.id.widget_next)

        private val TRANSPORT_WITH_LIKE =
            intArrayOf(R.id.widget_like, R.id.widget_previous, R.id.widget_toggle, R.id.widget_next)

        /** Renders run on a process-wide scope rather than one tied to a receiver. */
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** How long any one widget's artwork may take before it is given up on. */
        private const val RENDER_TIMEOUT_MS = 8_000L

        /** How long all of a broadcast's widgets together may take. */
        private const val BROADCAST_BUDGET_MS = 8_000L

        /** The cover each widget is currently showing. */
        private val lastArt = ConcurrentHashMap<Int, Bitmap>()

        /** The disc each large widget is currently showing. @see lastArt */
        private val lastVinyl = ConcurrentHashMap<Int, Bitmap>()

        /** The layout each widget last drew, for partial progress updates. */
        private val lastLayout = ConcurrentHashMap<Int, Int>()

        /** Config each widget last pushed in full, for partial updates. */
        private val lastConfig = ConcurrentHashMap<Int, MediaWidgetConfig>()

        /** Measured size each widget last drew, for resize shape checks. */
        private val lastSizeKey = ConcurrentHashMap<Int, String>()

        /** Consecutive timed-out renders per widget, capping [scheduleRetry]. */
        private val retryCounts = ConcurrentHashMap<Int, Int>()

        /** Fingerprint of the last push per widget; see [fingerprint]. */
        private val lastFingerprint = ConcurrentHashMap<Int, String>()

        /** Render generation: every refresh or host update takes the next number. */
        private val renderGeneration = AtomicLong(0L)

        private fun nextGeneration(): Long = renderGeneration.incrementAndGet()

        private const val MAX_BITMAP_PX = 1024f

        /** How far inside the launcher's corner mask the artwork arc is baked. */
        private const val CORNER_INSET_PX = 1f

        /** Progress quantization for [fingerprint], in PROGRESS_MAX units. */
        private const val PROGRESS_FINGERPRINT_STEP = 5

        /** The disc's bitmap cap, whatever the density asks for. */
        private const val MAX_VINYL_PX = 512

        internal const val ALPHA_ENABLED = 255
        internal const val ALPHA_DISABLED = 90

        internal const val TEXT_PRIMARY_DARK = 0xFFFFFFFF.toInt()
        internal const val TEXT_SECONDARY_DARK = 0xB3FFFFFF.toInt()
        internal const val TEXT_LYRIC_DARK = 0xCCFFFFFF.toInt()
        internal const val TEXT_PRIMARY_LIGHT = 0xFF111318.toInt()
        internal const val TEXT_SECONDARY_LIGHT = 0xB3111318.toInt()
        internal const val TEXT_LYRIC_LIGHT = 0xCC111318.toInt()

        /** What the placeholder composite is remembered under. */
        private const val KEY_NO_ARTWORK = "no-artwork"

        private const val REQUEST_OPEN_PLAYER = 0
        private const val REQUEST_OPEN_AMBIENT = 1

        private const val BAND_DP = 86
        private const val BAND_SHORT_DP = 68
        private const val BAND_LARGE_DP = 144
        private const val BAND_LARGE_SHORT_DP = 118
        private const val SHORT_HEIGHT_DP = 100
        private const val LARGE_FULL_HEIGHT_DP = 250
        private const val ARTIST_MIN_HEIGHT_DP = 120
        private const val BUTTON_WIDE_DP = 44
        private const val BUTTON_MID_DP = 40
        private const val BUTTON_COMPACT_DP = 40
        private const val BUTTON_SHORT_DP = 36
        private const val BUTTON_FULL_MIN_WIDTH_DP = 270
        private const val BUTTON_MID_MIN_WIDTH_DP = 235
        private const val LIKE_MIN_WIDTH_DP = 228
        private const val AMBIENT_MIN_WIDTH_DP = 250
        private const val AMBIENT_COMPACT_MIN_WIDTH_DP = 150
        private const val SHUFFLE_MIN_WIDTH_DP = 262
        private const val SHUFFLE_COMPACT_MIN_WIDTH_DP = 132
        private const val VINYL_LARGE_DP = 124
        private const val VINYL_WIDE_DP = 72
        private const val VINYL_COMPACT_DP = 64
        private const val VINYL_COMPACT_SHORT_DP = 48
        private const val VINYL_MIN_DP = 56
        private const val VINYL_MARGIN_DP = 18
        private const val FONT_EXTRA_BASE_DP = 30f
        private const val TINY_HEIGHT_DP = 72
        private const val TINY_WIDTH_DP = 96
        private const val TINY_BAND_MIN_DP = 36
        private const val TINY_BUTTON_INSET_DP = 14
        private const val BUTTON_TINY_DP = 24
        private const val TALL_WIDTH_DP = 340
        private const val TALL_HEIGHT_DP = 340
        private const val HUGE_WIDTH_DP = 440
        private const val HUGE_HEIGHT_DP = 440
        private const val BAND_TALL_DP = 104
        private const val BAND_HUGE_DP = 168
        private const val BUTTON_TALL_DP = 48
        private const val BUTTON_HUGE_DP = 52
        private const val VINYL_HUGE_DP = 240
        private const val VINYL_WIDE_HUGE_DP = 140
        private const val VINYL_COMPACT_HUGE_DP = 160
        private const val VINYL_SIDE_MARGIN_DP = 24
        private const val FONT_LYRIC_MAX_SCALE = 1.3f
        private const val MAX_RENDER_RETRIES = 2
        private const val RETRY_DELAY_MS = 1_500L
    }
}
