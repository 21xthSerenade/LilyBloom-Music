package com.lilybloom.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.lilybloom.music.MainActivity
import com.lilybloom.music.R
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.floating.FloatingLyricsPreferences
import com.lilybloom.music.lockscreen.AmbientPreferences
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
 * The 4×1 widget: a capsule with the cover in a circle, the track, and Like /
 * previous / play / next / Shuffle.
 *
 * Its own provider rather than a third size of [MediaWidget]: a different
 * shape with a different picture. It reads the same [MediaWidgetSnapshot],
 * shares the same [MediaWidgetActions], and draws two bitmaps through
 * [MediaWidgetArt] — the round cover, and the capsule's body, which is the cover
 * blurred to colour at the capsule's exact size.
 */
class MediaWidgetPill : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        renderAsync(context, ids)
    }

    /**
     * A resize changes the capsule's width (and, on launchers that
     * allow it, its row height), and its body is drawn to size. The
     * announced bundle travels with the render, as in [MediaWidget].
     */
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
            lastBody.remove(id)
            lastSizeKey.remove(id)
            lastDiscFor.remove(id)
            lastConfig.remove(id)
            lastFingerprint.remove(id)
            MediaWidgetProgress.forgetGlyph(id)
            MediaWidgetConfig.delete(context, id)
        }
    }

    private fun renderAsync(
        context: Context,
        ids: IntArray,
        optionsById: Map<Int, Bundle>? = null,
    ) {
        val generation = renderGeneration.incrementAndGet()
        val pending = goAsync()
        val app = context.applicationContext
        scope.launch {
            try {
                render(app, ids, generation, optionsById)
            } finally {
                runCatching { pending.finish() }
            }
        }
    }

    companion object {

        /** Redraws every placed 4×1 widget. Called from [MediaWidget.refresh]. */
        internal fun refresh(context: Context) {
            val generation = renderGeneration.incrementAndGet()
            val app = context.applicationContext
            scope.launch {
                val manager = runCatching { AppWidgetManager.getInstance(app) }.getOrNull() ?: return@launch
                val ids = runCatching {
                    manager.getAppWidgetIds(ComponentName(app, MediaWidgetPill::class.java))
                }.getOrNull()
                if (ids == null || ids.isEmpty()) return@launch
                render(app, ids, generation)
            }
        }

        /**
         * Pushes the controls at once when either picture still has to be drawn,
         * for the same reason [MediaWidget] does: a tap should be answered in a
         * frame, not after a cover fetch. The disc is one size and shared; the
         * body is per instance, because each can be a different width.
         */
        private suspend fun render(
            context: Context,
            ids: IntArray,
            generation: Long,
            optionsById: Map<Int, Bundle>? = null,
        ) {
            val manager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
            val snapshot = MediaWidgetSnapshot.loadForWidget(context)
            val key = snapshot.artworkUrl
            val resources = context.resources
            for (id in ids) {
                // The size bucket: the capsule fits the row it was
                // given instead of standing 78dp tall in a shorter
                // cell with its buttons clipped, and at narrow
                // widths Like and Shuffle yield to the transport.
                val size = measure(context, manager, id, optionsById?.get(id))
                val discPx = (size.artDp * resources.displayMetrics.density)
                    .roundToInt().coerceAtLeast(1)
                val heightPx = (size.capsuleDp * resources.displayMetrics.density)
                    .roundToInt().coerceAtLeast(1)
                val config = MediaWidgetConfig.load(context, id, pill = true)
                val minimal = config.style == WidgetStyle.MINIMAL
                val clearGlass = config.glass == WidgetGlass.CLEAR
                val systemDark = (context.resources.configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                val darkMode = when {
                    config.style == WidgetStyle.POSTER || config.style == WidgetStyle.AMBIENT ||
                        config.style == WidgetStyle.VINYL -> true
                    config.glass == WidgetGlass.DARK -> true
                    config.glass == WidgetGlass.LIGHT -> false
                    else -> systemDark
                }
                val sameShape = lastConfig[id] == config && lastFingerprint[id] != null &&
                    lastSizeKey[id] == size.sizeKey
                val widthPx = size.widthPx
                // The disc: the round cover as shipped, the vinyl record
                // when the style asks for it, the placeholder when minimal.
                val cachedDisc = if (minimal) {
                    null
                } else {
                    key?.let {
                        if (config.style == WidgetStyle.VINYL) {
                            MediaWidgetArt.peekVinyl(it, discPx)
                        } else {
                            MediaWidgetArt.peekCircle(it, discPx)
                        }
                    }
                }
                val cachedBody = key?.let {
                    MediaWidgetArt.peekPill(it, widthPx, heightPx, minimal, darkMode, clearGlass, config.style)
                }
                var earlyPushed = false
                if ((cachedDisc == null || cachedBody == null) &&
                    generation == renderGeneration.get()
                ) {
                    // With what this widget last drew, not with nothing: a
                    // RemoteViews replaces the whole tree. See MediaWidget.render.
                    // And read fresh for the push, early one included: a
                    // glyph pushed from the render-start copy is the one
                    // that then sits stuck on play.
                    val early = MediaWidgetSnapshot.loadForWidget(context)
                    if (sameShape && lastBody[id] != null) {
                        runCatching {
                            manager.partiallyUpdateAppWidget(
                                id,
                                views(
                                    context, id, early, config, darkMode, size,
                                    null, null, partial = true,
                                ),
                            )
                        }.onSuccess { MediaWidgetProgress.noteGlyph(id, early.isPlaying) }
                    } else {
                        manager.push(
                            id,
                            views(
                                context, id, early, config, darkMode, size,
                                cachedDisc ?: lastDisc.takeUnless { minimal },
                                cachedBody ?: lastBody[id],
                            ),
                        )
                        MediaWidgetProgress.noteGlyph(id, early.isPlaying)
                        lastConfig[id] = config
                        lastSizeKey[id] = size.sizeKey
                    }
                    earlyPushed = true
                }
                val drawn = withTimeoutOrNull(RENDER_TIMEOUT_MS) {
                    val disc = cachedDisc ?: if (minimal) {
                        null
                    } else {
                        key?.let {
                            if (config.style == WidgetStyle.VINYL) {
                                MediaWidgetArt.vinyl(context, snapshot.artworkUrl, discPx, it)
                            } else {
                                MediaWidgetArt.circle(context, snapshot.artworkUrl, discPx, it)
                            }
                        }
                    }
                    disc to (cachedBody ?: MediaWidgetArt.pill(
                        context, snapshot.artworkUrl, widthPx, heightPx, key, minimal, darkMode, clearGlass, config.style,
                    ))
                } ?: continue
                val (disc, body) = drawn
                // A track with no cover, or one that failed, shows the
                // placeholder disc rather than the previous track's picture.
                if (generation == renderGeneration.get()) {
                    val fresh = MediaWidgetSnapshot.loadForWidget(context)
                    val fingerprint = listOf(
                        fresh.mediaId, fresh.title, fresh.artist, fresh.artworkUrl,
                        fresh.isPlaying, fresh.hasPrevious, fresh.hasNext, fresh.isLiked,
                        fresh.canLike, fresh.shuffleEnabled, fresh.lyricLine,
                        // No raw playhead: the capsule draws neither
                        // progress nor elapsed, and every publish
                        // re-anchors the position, so keying on it
                        // repainted the capsule for confirms that
                        // changed nothing it shows.
                        fresh.durationMs, config, darkMode, size.sizeKey,
                        System.identityHashCode(disc), System.identityHashCode(body),
                    ).joinToString("|")
                    // An early push may have put an older glyph on
                    // screen without touching the fingerprint; only a
                    // render that pushed nothing early may dedup away,
                    // or that glyph stays stuck. See MediaWidget.render.
                    if (earlyPushed || fingerprint != lastFingerprint[id]) {
                        val partial = sameShape && lastBody[id] === body && lastDiscFor[id] === disc
                        lastDisc = disc
                        if (disc != null) lastDiscFor[id] = disc else lastDiscFor.remove(id)
                        lastBody[id] = body
                        lastSizeKey[id] = size.sizeKey
                        lastConfig[id] = config
                        lastFingerprint[id] = fingerprint
                        if (partial) {
                            runCatching {
                                manager.partiallyUpdateAppWidget(
                                    id,
                                    views(context, id, fresh, config, darkMode, size, null, null, partial = true),
                                )
                            }.onSuccess { MediaWidgetProgress.noteGlyph(id, fresh.isPlaying) }
                        } else {
                            manager.push(
                                id,
                                views(context, id, fresh, config, darkMode, size, disc, body),
                            )
                            MediaWidgetProgress.noteGlyph(id, fresh.isPlaying)
                        }
                    }
                }
            }
        }

        /** One measured capsule size and what fits inside it. */
        private class PillSize(
            val widthPx: Int,
            val capsuleDp: Int,
            val artDp: Int,
            val buttonDp: Int,
            val showTitle: Boolean,
            val showLikeButton: Boolean,
            val showShuffleButton: Boolean,
            val showAmbientButton: Boolean,
            val showArt: Boolean,
            val showPrevNext: Boolean,
        ) {
            val sizeKey: String = "${widthPx}|capsule$capsuleDp|btn$buttonDp"
        }

        /**
         * The capsule's size, as [MediaWidget.measure] reads it: the
         * host's range read for the orientation in force. Height is
         * the row the launcher actually gave — a one-row cell runs
         * from about 56dp to over 100dp — and the capsule shrinks
         * to it (cover and buttons with it, title dropped at the
         * shortest) rather than clipping its transport. Width
         * buckets drop Like, then Shuffle, then the ambient door,
         * so previous / play / next always fit.
         */
        private fun measure(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            optionsOverride: Bundle?,
        ): PillSize {
            val options = optionsOverride
                ?: runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
            val landscape =
                context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val widthDp = options?.getInt(
                if (landscape) {
                    AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
                } else {
                    AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
                },
            )?.takeIf { it > 0 } ?: FALLBACK_WIDTH_DP
            val heightDp = options?.getInt(
                if (landscape) {
                    AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
                } else {
                    AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
                },
            )?.takeIf { it > 0 } ?: CAPSULE_DP
            // Free resize: a tall span grows the capsule a step, a
            // short one shrinks it to the row; never past either.
            val capsuleDp = heightDp.coerceIn(CAPSULE_MIN_DP, CAPSULE_HUGE_DP)
                .let { if (heightDp > CAPSULE_DP) it else minOf(CAPSULE_DP, it) }
            val artDp = (capsuleDp - ART_INSET_DP).coerceAtLeast(ART_MIN_DP)
            val buttonDp = when {
                widthDp < PREV_NEXT_MIN_WIDTH_DP -> BUTTON_TINY_DP
                widthDp < ART_MIN_WIDTH_DP -> BUTTON_NARROW_DP
                capsuleDp >= CAPSULE_HUGE_DP -> BUTTON_HUGE_DP
                capsuleDp < 64 || widthDp < 230 -> BUTTON_SMALL_DP
                else -> BUTTON_DP
            }
            return PillSize(
                widthPx = (widthDp * context.resources.displayMetrics.density)
                    .roundToInt().coerceIn(1, MAX_WIDTH_PX),
                capsuleDp = capsuleDp,
                artDp = artDp,
                buttonDp = buttonDp,
                showTitle = capsuleDp >= TITLE_MIN_CAPSULE_DP &&
                    widthDp >= TITLE_MIN_WIDTH_DP,
                showArt = widthDp >= ART_MIN_WIDTH_DP,
                showPrevNext = widthDp >= PREV_NEXT_MIN_WIDTH_DP,
                showLikeButton = widthDp >= LIKE_MIN_WIDTH_DP,
                showShuffleButton = widthDp >= SHUFFLE_MIN_WIDTH_DP,
                showAmbientButton = widthDp >= AMBIENT_MIN_WIDTH_DP,
            )
        }

        private fun views(
            context: Context,
            id: Int,
            snapshot: MediaWidgetSnapshot,
            config: MediaWidgetConfig,
            darkMode: Boolean,
            size: PillSize,
            disc: Bitmap?,
            body: Bitmap?,
            partial: Boolean = false,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_media_pill)
            // The bucket's geometry on every push, as in
            // MediaWidget.views: capsule, cover and buttons fit the
            // cell the host gave. API 31+ only; below that the
            // layout's shipped sizes stand and the button-hiding
            // below still keeps the transport reachable.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutHeight(
                    R.id.widget_pill, size.capsuleDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
                )
                views.setViewLayoutWidth(
                    R.id.widget_art, size.artDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
                )
                views.setViewLayoutHeight(
                    R.id.widget_art, size.artDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
                )
                for ((button, _) in ACTIONS) {
                    views.setViewLayoutWidth(
                        button, size.buttonDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
                    )
                    views.setViewLayoutHeight(
                        button, size.buttonDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
                    )
                }
                views.setViewLayoutWidth(
                    R.id.widget_ambient, size.buttonDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
                )
                views.setViewLayoutHeight(
                    R.id.widget_ambient, size.buttonDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
                )
                views.setViewLayoutWidth(
                    R.id.widget_floating, size.buttonDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
                )
                views.setViewLayoutHeight(
                    R.id.widget_floating, size.buttonDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
                )
            }
            views.setViewVisibility(
                R.id.widget_title,
                if (size.showTitle) View.VISIBLE else View.GONE,
            )
            views.setViewVisibility(
                R.id.widget_art,
                if (size.showArt) View.VISIBLE else View.GONE,
            )
            val prevNextVisibility =
                if (size.showPrevNext) View.VISIBLE else View.GONE
            views.setViewVisibility(R.id.widget_previous, prevNextVisibility)
            views.setViewVisibility(R.id.widget_next, prevNextVisibility)
            if (!partial) disc?.let { views.setImageViewBitmap(R.id.widget_art, it) }
            // The disc rests upright and still, vinyl or round cover
            // alike — see MediaWidget.views. Set outright so a disc
            // an older build left turned comes back upright.
            views.setFloat(R.id.widget_art, "setRotation", 0f)
            views.setFloat(
                R.id.widget_pill_bg, "setAlpha",
                when (config.style) {
                    WidgetStyle.LIQUID_GLASS -> 0.88f
                    WidgetStyle.MINIMAL -> 0.96f
                    else -> 1f
                },
            )
            if (!partial) body?.let {
                views.setImageViewBitmap(R.id.widget_pill_bg, it)
                // The translucent stand-in capsule would show through the
                // body's own transparency and darken it unevenly.
                views.setInt(R.id.widget_pill_bg, "setBackgroundResource", 0)
            }

            views.setTextViewText(
                R.id.widget_title,
                when {
                    !snapshot.hasTrack -> context.getString(R.string.widget_nothing_played)
                    // The lyric line in place of the track, when this
                    // instance asked for lyrics and one is running.
                    config.showLyrics && snapshot.lyricLine.isNotBlank() -> "♪ ${snapshot.lyricLine}"
                    snapshot.artist.isBlank() -> snapshot.title
                    else -> "${snapshot.title} - ${snapshot.artist}"
                },
            )
            // Ink follows the glass: dark text and glyphs on a light
            // capsule, white on the shipped dark one.
            val ink = if (darkMode) 0xFFFFFFFF.toInt() else 0xFF111318.toInt()
            views.setTextColor(R.id.widget_title, ink)
            for (button in intArrayOf(
                R.id.widget_like, R.id.widget_previous, R.id.widget_toggle,
                R.id.widget_next, R.id.widget_shuffle, R.id.widget_ambient,
                R.id.widget_floating,
            )) {
                views.setInt(button, "setColorFilter", if (darkMode) 0 else ink)
            }

            // Left unnamed in a partial update when already
            // showing, as in MediaWidget.views: re-setting the
            // same image resource is a repaint with nothing to say.
            if (!partial || !MediaWidgetProgress.glyphMatches(id, snapshot.isPlaying)) {
                views.setImageViewResource(
                    R.id.widget_toggle,
                    MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying),
                )
                views.setContentDescription(
                    R.id.widget_toggle,
                    context.getString(MediaWidgetSnapshot.toggleLabelRes(snapshot.isPlaying)),
                )
            }
            // Hidden rather than greyed, like the player's: the spacers either
            // side of the transport share the room out evenly without it.
            views.setViewVisibility(R.id.widget_like, if (config.showLike && snapshot.canLike && size.showLikeButton && config.style != WidgetStyle.POSTER && config.style != WidgetStyle.AMBIENT) View.VISIBLE else View.GONE)
            views.setImageViewResource(
                R.id.widget_like,
                if (snapshot.isLiked) R.drawable.ic_widget_star_filled else R.drawable.ic_widget_star,
            )
            views.setContentDescription(
                R.id.widget_like,
                context.getString(if (snapshot.isLiked) R.string.remove_from_liked else R.string.like),
            )
            views.setInt(
                R.id.widget_shuffle,
                "setBackgroundResource",
                if (snapshot.shuffleEnabled) R.drawable.widget_toggle_on else R.drawable.widget_transport_button,
            )
            views.setContentDescription(
                R.id.widget_shuffle,
                context.getString(if (snapshot.shuffleEnabled) R.string.shuffle_on else R.string.shuffle_off),
            )
            views.setViewVisibility(
                R.id.widget_shuffle,
                if (config.showShuffle && size.showShuffleButton &&
                    config.style != WidgetStyle.POSTER &&
                    config.style != WidgetStyle.AMBIENT
                ) View.VISIBLE else View.GONE,
            )
            // The ambient door, opt-in on the capsule. See MediaWidget.
            val ambientOn = config.configured && config.showAmbient && size.showAmbientButton &&
                config.style != WidgetStyle.AMBIENT && config.style != WidgetStyle.POSTER &&
                AmbientPreferences.isEnabled(context)
            views.setViewVisibility(R.id.widget_ambient, if (ambientOn) View.VISIBLE else View.GONE)
            if (ambientOn) {
                views.setOnClickPendingIntent(R.id.widget_ambient, openAmbient(context))
            }
            // The floating lyrics door beside ambient; shows while
            // switched off too, as a way back on. See MediaWidget.
            val floatingShown = size.showAmbientButton &&
                config.style != WidgetStyle.AMBIENT &&
                config.style != WidgetStyle.POSTER
            views.setViewVisibility(
                R.id.widget_floating,
                if (floatingShown) View.VISIBLE else View.GONE,
            )
            if (floatingShown) {
                views.setInt(
                    R.id.widget_floating,
                    "setBackgroundResource",
                    if (FloatingLyricsPreferences.isEnabled(context)) {
                        R.drawable.widget_toggle_on
                    } else {
                        R.drawable.widget_transport_button
                    },
                )
                views.setOnClickPendingIntent(
                    R.id.widget_floating,
                    MediaWidgetActions.floatingPendingIntent(context),
                )
            }

            val open = openPlayer(context)
            views.setOnClickPendingIntent(R.id.widget_pill, open)

            if (snapshot.hasTrack) {
                views.setImageAlpha(R.id.widget_toggle, ALPHA_ENABLED)
                views.setImageAlpha(R.id.widget_like, ALPHA_ENABLED)
                views.setImageAlpha(R.id.widget_shuffle, ALPHA_ENABLED)
                views.setImageAlpha(
                    R.id.widget_previous,
                    if (snapshot.hasPrevious) ALPHA_ENABLED else ALPHA_DISABLED,
                )
                views.setImageAlpha(
                    R.id.widget_next,
                    if (snapshot.hasNext) ALPHA_ENABLED else ALPHA_DISABLED,
                )
                for ((button, action) in ACTIONS) {
                    views.setOnClickPendingIntent(button, MediaWidgetActions.pendingIntent(context, action))
                }
            } else {
                // Nothing to control yet; every button opens the app instead.
                // See MediaWidget.views.
                for ((button, _) in ACTIONS) {
                    views.setImageAlpha(button, ALPHA_DISABLED)
                    views.setOnClickPendingIntent(button, open)
                }
            }
            return views
        }

        private fun RemoteViews.setImageAlpha(viewId: Int, alpha: Int) =
            setInt(viewId, "setImageAlpha", alpha)

        /** Same intent as [MediaWidget]'s, and why it has no action is explained there. */
        private fun openPlayer(context: Context): PendingIntent {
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

        /** Opens the ambient always-on display. See AmbientActivity. */
        private fun openAmbient(context: Context): PendingIntent {
            val intent = AmbientFullScreen.activityIntent(context)
            return PendingIntent.getActivity(
                context,
                REQUEST_OPEN_AMBIENT,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun AppWidgetManager.push(id: Int, views: RemoteViews) {
            runCatching { updateAppWidget(id, views) }
        }

        private val ACTIONS = listOf(
            R.id.widget_like to MediaWidgetActions.ACTION_LIKE,
            R.id.widget_previous to MediaWidgetActions.ACTION_PREVIOUS,
            R.id.widget_toggle to MediaWidgetActions.ACTION_TOGGLE,
            R.id.widget_next to MediaWidgetActions.ACTION_NEXT,
            R.id.widget_shuffle to MediaWidgetActions.ACTION_SHUFFLE,
        )

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** The disc all instances currently show. @see render */
        @Volatile
        private var lastDisc: Bitmap? = null

        /** The body each instance currently shows. @see render */
        private val lastBody = ConcurrentHashMap<Int, Bitmap>()

        private val lastDiscFor = ConcurrentHashMap<Int, Bitmap>()
        private val lastSizeKey = ConcurrentHashMap<Int, String>()
        private val lastConfig = ConcurrentHashMap<Int, MediaWidgetConfig>()
        private val lastFingerprint = ConcurrentHashMap<Int, String>()

        /** Newest render wins; a stale finish must not resurrect its glyph. */
        private val renderGeneration = AtomicLong(0L)

        /** Four cells by the launcher's 70n − 30 arithmetic, for a host that hasn't said. */
        private const val FALLBACK_WIDTH_DP = 250

        /** Bounds the bitmap parcelled to the host on a tablet-wide instance. */
        private const val MAX_WIDTH_PX = 960

        private const val RENDER_TIMEOUT_MS = 8_000L

        // Size buckets; see measure. The shipped capsule is 78dp
        // with a 64dp cover and 38dp buttons (@dimen/widget_pill_*).
        private const val CAPSULE_DP = 78
        private const val CAPSULE_MIN_DP = 40
        private const val ART_INSET_DP = 14
        private const val ART_MIN_DP = 36
        private const val BUTTON_DP = 38
        private const val BUTTON_SMALL_DP = 34
        private const val TITLE_MIN_CAPSULE_DP = 60
        private const val LIKE_MIN_WIDTH_DP = 215
        private const val SHUFFLE_MIN_WIDTH_DP = 235
        private const val AMBIENT_MIN_WIDTH_DP = 270
        private const val CAPSULE_HUGE_DP = 110
        private const val BUTTON_HUGE_DP = 44
        private const val BUTTON_NARROW_DP = 28
        private const val BUTTON_TINY_DP = 32
        private const val ART_MIN_WIDTH_DP = 150
        private const val TITLE_MIN_WIDTH_DP = 170
        private const val PREV_NEXT_MIN_WIDTH_DP = 110

        private const val ALPHA_ENABLED = 255
        private const val ALPHA_DISABLED = 90

        private const val REQUEST_OPEN_PLAYER = 0
        private const val REQUEST_OPEN_AMBIENT = 1
    }
}
