package com.lilybloom.music.widget

import android.content.Context
import android.os.SystemClock
import com.lilybloom.music.R

/** Everything a home-screen widget needs to know about playback. Persisted rather than read live,
 * because a widget outlives the app. */
internal data class MediaWidgetSnapshot(
    val mediaId: String?,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    /** Whether the transport should show a pause glyph. This tracks `player.playWhenReady`, not
     * `player.isPlaying`. */
    val isPlaying: Boolean,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    /** Whether the track is liked. Drawn by the 4×1 widget's star. */
    val isLiked: Boolean = false,
    /** Whether Like is offered for this track at all — the player's own rule: signed in, and not a
     * local file or a download. The star is hidden, not disabled, when it is false, as it is in
     * the player. */
    val canLike: Boolean = false,
    /** Whether shuffle is on. Drawn by the 4×1 widget's Shuffle. */
    val shuffleEnabled: Boolean = false,
    /** The synced lyric line at the playhead, without the lock screen's "♪" prefix, or empty when
     * there is none to show (no synced lyrics, a gap between lines, synced lyrics switched off, a
     * car connected). */
    val lyricLine: String = "",
    /** Where the playhead was when this snapshot was published, and when that was on the
     * elapsed-realtime clock. */
    val positionMs: Long = 0L,
    val positionAtElapsedMs: Long = 0L,
    /** The track's length, or 0 while the player doesn't know it yet. */
    val durationMs: Long = 0L,
    /** The rest of the song the ambient player asks lyrics with, the same fields the player, island
     * and floating popup hand the shared lookup: album for the recording match, the file itself
     * for embedded words. */
    val albumName: String? = null,
    val localUri: String? = null,
    val catalogueDurationMs: Long = 0L,
) {
    /** The length a lyrics lookup is matched under: player first, catalogue until then. */
    val lyricsDurationMs: Long get() = maxOf(durationMs, catalogueDurationMs)

    /** Whether there is a track to draw at all. */
    val hasTrack: Boolean get() = mediaId != null

    /** The playhead at [elapsedMs] (elapsed realtime), extrapolated from the published position
     * while playing and frozen at it while paused. */
    fun positionAt(elapsedMs: Long): Long {
        val advanced = if (isPlaying && positionAtElapsedMs > 0L) {
            positionMs + (elapsedMs - positionAtElapsedMs).coerceAtLeast(0L)
        } else {
            positionMs
        }
        return if (durationMs > 0L) advanced.coerceIn(0L, durationMs) else advanced.coerceAtLeast(0L)
    }

    /** Progress as a 0..[PROGRESS_MAX] fraction for a RemoteViews progress bar. */
    fun progressAt(elapsedMs: Long): Int =
        if (durationMs <= 0L) 0 else (positionAt(elapsedMs) * PROGRESS_MAX / durationMs).toInt()

    companion object {

        /** The progress bar's range: fine enough that a second of a long track still moves it. */
        const val PROGRESS_MAX = 1000

        /** The one play/pause glyph rule, shared by the widgets, the capsule, the setup preview,
         * the ambient player and the island: playing shows pause (the action a tap performs),
         * paused shows play. */
        fun toggleIconRes(isPlaying: Boolean): Int =
            if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play

        /** [toggleIconRes]'s spoken label, under the same rule. */
        fun toggleLabelRes(isPlaying: Boolean): Int =
            if (isPlaying) R.string.widget_pause else R.string.widget_play

        /** `m:ss`, or `h:mm:ss` past the hour — the player's own time format. */
        fun formatTime(ms: Long): String {
            val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
            val seconds = totalSeconds % 60
            val minutes = (totalSeconds / 60) % 60
            val hours = totalSeconds / 3600
            return if (hours > 0) {
                "%d:%02d:%02d".format(hours, minutes, seconds)
            } else {
                "%d:%02d".format(minutes, seconds)
            }
        }

        val EMPTY = MediaWidgetSnapshot(
            mediaId = null,
            title = "",
            artist = "",
            artworkUrl = null,
            isPlaying = false,
            hasPrevious = false,
            hasNext = false,
        )

        fun save(context: Context, snapshot: MediaWidgetSnapshot) {
            // An authoritative publish confirms or supersedes the optimistic glyph a widget tap
            // put up (see [setOptimisticPlaying]): the same track reporting the same state is the
            // command landing, and a different track makes the override meaningless.
            val store = prefs(context)
            val optimisticMedia = store.getString(KEY_OPTIMISTIC_MEDIA, null)
            if (optimisticMedia != null &&
                (optimisticMedia != snapshot.mediaId ||
                    store.getInt(KEY_OPTIMISTIC_PLAYING, -1) ==
                    if (snapshot.isPlaying) 1 else 0)
            ) {
                store.edit()
                    .remove(KEY_OPTIMISTIC_MEDIA)
                    .remove(KEY_OPTIMISTIC_PLAYING)
                    .remove(KEY_OPTIMISTIC_AT)
                    .apply()
            }
            store.edit()
                .putString(KEY_MEDIA_ID, snapshot.mediaId)
                .putString(KEY_TITLE, snapshot.title)
                .putString(KEY_ARTIST, snapshot.artist)
                .putString(KEY_ARTWORK, snapshot.artworkUrl)
                .putBoolean(KEY_PLAYING, snapshot.isPlaying)
                .putBoolean(KEY_HAS_PREVIOUS, snapshot.hasPrevious)
                .putBoolean(KEY_HAS_NEXT, snapshot.hasNext)
                .putBoolean(KEY_LIKED, snapshot.isLiked)
                .putBoolean(KEY_CAN_LIKE, snapshot.canLike)
                .putBoolean(KEY_SHUFFLE, snapshot.shuffleEnabled)
                .putString(KEY_LYRIC, snapshot.lyricLine)
                .putLong(KEY_POSITION, snapshot.positionMs)
                .putLong(KEY_POSITION_AT, snapshot.positionAtElapsedMs)
                .putLong(KEY_DURATION, snapshot.durationMs)
                .putString(KEY_ALBUM, snapshot.albumName)
                .putString(KEY_LOCAL_URI, snapshot.localUri)
                .putLong(KEY_CATALOGUE_DURATION, snapshot.catalogueDurationMs)
                .apply()
        }

        /** The last state published by the live playback service. */
        fun load(context: Context): MediaWidgetSnapshot {
            val prefs = prefs(context)
            val mediaId = prefs.getString(KEY_MEDIA_ID, null)
            if (mediaId != null) {
                return MediaWidgetSnapshot(
                    mediaId = mediaId,
                    title = prefs.getString(KEY_TITLE, "").orEmpty(),
                    artist = prefs.getString(KEY_ARTIST, "").orEmpty(),
                    artworkUrl = prefs.getString(KEY_ARTWORK, null),
                    isPlaying = prefs.getBoolean(KEY_PLAYING, false),
                    hasPrevious = prefs.getBoolean(KEY_HAS_PREVIOUS, false),
                    hasNext = prefs.getBoolean(KEY_HAS_NEXT, false),
                    isLiked = prefs.getBoolean(KEY_LIKED, false),
                    canLike = prefs.getBoolean(KEY_CAN_LIKE, false),
                    shuffleEnabled = prefs.getBoolean(KEY_SHUFFLE, false),
                    lyricLine = prefs.getString(KEY_LYRIC, "").orEmpty(),
                    positionMs = prefs.getLong(KEY_POSITION, 0L),
                    positionAtElapsedMs = prefs.getLong(KEY_POSITION_AT, 0L),
                    durationMs = prefs.getLong(KEY_DURATION, 0L),
                    albumName = prefs.getString(KEY_ALBUM, null),
                    localUri = prefs.getString(KEY_LOCAL_URI, null),
                    catalogueDurationMs = prefs.getLong(KEY_CATALOGUE_DURATION, 0L),
                )
            }
            return EMPTY
        }

        /** The snapshot as a widget should draw it: the published state, with a just-tapped
         * toggle's optimistic state laid over it while the command is still travelling to the
         * session. */
        fun loadForWidget(context: Context): MediaWidgetSnapshot {
            val snapshot = load(context)
            val prefs = prefs(context)
            val mediaId = prefs.getString(KEY_OPTIMISTIC_MEDIA, null) ?: return snapshot
            if (mediaId != snapshot.mediaId) return snapshot
            val playing = when (prefs.getInt(KEY_OPTIMISTIC_PLAYING, -1)) {
                1 -> true
                0 -> false
                else -> return snapshot
            }
            val at = prefs.getLong(KEY_OPTIMISTIC_AT, 0L)
            val age = SystemClock.elapsedRealtime() - at
            if (at <= 0L || age !in 0..OPTIMISTIC_TTL_MS) return snapshot
            if (playing == snapshot.isPlaying) return snapshot
            // Re-anchor the playhead at the tap, so progress
            // extrapolates (or freezes) from the moment the
            // listener acted, not from the last publish.
            return snapshot.copy(
                isPlaying = playing,
                positionMs = snapshot.positionAt(at),
                positionAtElapsedMs = at,
            )
        }

        /** Puts [playing] up as the widget glyph until the session confirms it. */
        fun setOptimisticPlaying(context: Context, mediaId: String, playing: Boolean) {
            prefs(context).edit()
                .putString(KEY_OPTIMISTIC_MEDIA, mediaId)
                .putInt(KEY_OPTIMISTIC_PLAYING, if (playing) 1 else 0)
                .putLong(KEY_OPTIMISTIC_AT, SystemClock.elapsedRealtime())
                .apply()
        }

        /** Drops the optimistic glyph; the published state speaks again. */
        fun clearOptimisticPlaying(context: Context) {
            prefs(context).edit()
                .remove(KEY_OPTIMISTIC_MEDIA)
                .remove(KEY_OPTIMISTIC_PLAYING)
                .remove(KEY_OPTIMISTIC_AT)
                .apply()
        }

        /** Writes the playing state the session itself reported after a widget command ran, so the
         * glyph is right even if the service's next publish is late or never comes. The next
         * authoritative [save] overwrites it with the same truth. */
        fun confirmPlaying(context: Context, mediaId: String?, playing: Boolean): Boolean {
            // Through the widget view, so the playhead anchor carries
            // the optimistic extrapolation from the tap.
            val snapshot = loadForWidget(context)
            if (mediaId == null || snapshot.mediaId != mediaId) return false
            val store = prefs(context)
            // A read-back that still reports the pre-tap state inside the override window is
            // stale, not authoritative: the controller's connect-time sync and the first delayed
            // read both race the command they are meant to confirm.
            if (store.getString(KEY_OPTIMISTIC_MEDIA, null) == mediaId) {
                val optimistic = when (store.getInt(KEY_OPTIMISTIC_PLAYING, -1)) {
                    1 -> true
                    0 -> false
                    else -> null
                }
                val at = store.getLong(KEY_OPTIMISTIC_AT, 0L)
                val age = SystemClock.elapsedRealtime() - at
                if (optimistic != null && optimistic != playing &&
                    at > 0L && age in 0 until OVERRIDE_SETTLE_MS
                ) {
                    return false
                }
            }
            val now = SystemClock.elapsedRealtime()
            store.edit()
                .putBoolean(KEY_PLAYING, playing)
                .putLong(KEY_POSITION, snapshot.positionAt(now))
                .putLong(KEY_POSITION_AT, now)
                .remove(KEY_OPTIMISTIC_MEDIA)
                .remove(KEY_OPTIMISTIC_PLAYING)
                .remove(KEY_OPTIMISTIC_AT)
                .apply()
            return true
        }

        /** How long a disagreeing read-back is treated as stale after a toggle tap. Long enough for
         * the controller connect, the command and the session's answer; short enough that a
         * refused command settles back promptly. See [confirmPlaying]. */
        const val OVERRIDE_SETTLE_MS = 1_500L

        /** How long an unconfirmed optimistic glyph may stand. */
        const val OPTIMISTIC_TTL_MS = 3_000L

        /** Where the snapshot lives; the Quick Settings tile watches it for changes. */
        fun prefs(context: Context) =
            context.getSharedPreferences("lilybloom_widget", Context.MODE_PRIVATE)

        private const val KEY_MEDIA_ID = "media_id"
        private const val KEY_TITLE = "title"
        private const val KEY_ARTIST = "artist"
        private const val KEY_ARTWORK = "artwork"
        private const val KEY_PLAYING = "playing"
        private const val KEY_HAS_PREVIOUS = "has_previous"
        private const val KEY_HAS_NEXT = "has_next"
        private const val KEY_LIKED = "liked"
        private const val KEY_CAN_LIKE = "can_like"
        private const val KEY_SHUFFLE = "shuffle"
        private const val KEY_LYRIC = "lyric"
        private const val KEY_POSITION = "position"
        private const val KEY_POSITION_AT = "position_at"
        private const val KEY_DURATION = "duration"
        private const val KEY_ALBUM = "album"
        private const val KEY_LOCAL_URI = "local_uri"
        private const val KEY_CATALOGUE_DURATION = "catalogue_duration"
        private const val KEY_OPTIMISTIC_MEDIA = "optimistic_media"
        private const val KEY_OPTIMISTIC_PLAYING = "optimistic_playing"
        private const val KEY_OPTIMISTIC_AT = "optimistic_at"
    }
}
