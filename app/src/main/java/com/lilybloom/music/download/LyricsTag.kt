package com.lilybloom.music.download

import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.toEnhancedLrc
import com.lilybloom.music.data.lyrics.toLrc
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** The lyrics to write into a track [Downloads] is about to save, as LRC text. */
internal object LyricsTag {

    private const val TAG = "LilyBloom Music"

    /** An LRC document for [track], or null when there is nothing worth writing. */
    /** The two forms of one track's lyrics. [plain] is what goes in the container's own lyrics
     * field, where every other player looks. */
    internal class Embeddable(val plain: String, val enhanced: String?)

    suspend fun forTrack(track: Song): Embeddable? {
        val sources = if (AppSettings.syncedLyrics.value) {
            AppSettings.lyricsSources.value
        } else {
            emptySet()
        }
        if (sources.isEmpty()) return null

        // Album and playlist rows do not always carry a duration. That must not make bulk
        // downloads the one path that never saves lyrics: the title, artist and album still give
        // the providers a useful match.
        val durationMs = track.durationMillis()
        if (durationMs <= 0L) {
            Log.d(TAG, "no duration for ${track.videoId}; looking up lyrics by title and artist")
        }

        val found = try {
            withTimeoutOrNull(LOOKUP_MS) {
                LyricsRepository.lyrics(
                    videoId = track.videoId,
                    title = track.title,
                    artist = track.artist,
                    durationMs = durationMs,
                    album = track.albumName,
                    sources = sources,
                    order = AppSettings.lyricsSourceOrder.value,
                    prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "no lyrics for ${track.videoId}: ${e.message}")
            return null
        } ?: return null

        // A result made only of blank lines is what an instrumental, or a
        // provider that answered with timing and no words, comes back as. Those
        // convert to a column of bare timestamps, which is not lyrics — and is
        // not blank either, so the length check below would let it through.
        if (found.lines.none { it.text.isNotBlank() }) return null

        val lrc = found.lines.toLrc()
        if (lrc.length > MAX_LRC_CHARS) {
            // Every byte of this is about to be copied into a file the user
            // keeps, and the size is decided by a third party's response body.
            // A cap is the difference between a bad answer costing the lyrics
            // and one costing the download's file size.
            Log.w(TAG, "lyrics for ${track.videoId} are ${lrc.length} chars; not embedding")
            return null
        }
        if (lrc.isBlank()) return null
        // Capped the same way and for the same reason as the plain form; the
        // word stamps roughly double it, so it gets its own headroom rather
        // than sharing the budget and pushing the portable field out.
        val enhanced = found.lines.toEnhancedLrc().takeIf {
            it.isNotBlank() && it.length <= MAX_LRC_CHARS * 2
        }
        Log.d(
            TAG,
            "embedding ${found.source.label} lyrics for ${track.videoId}" +
                if (enhanced != null) " (word-synced)" else "",
        )
        return Embeddable(plain = lrc, enhanced = enhanced)
    }

    /** The most LRC one track may contribute to its own file. A long song's stamped sheet runs to a
     * few thousand characters, so this is an order of magnitude clear of anything genuine — it is
     * a ceiling on a malformed or hostile response. */
    private const val MAX_LRC_CHARS = 64_000

    /** How long the lookup may hold a finished download up. Usually nothing: [Downloads] starts
     * this before the transfer, so by the time there are bytes to tag the answer has normally been
     * waiting a while. */
    private const val LOOKUP_MS = 30_000L
}
