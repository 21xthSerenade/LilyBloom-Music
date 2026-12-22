package com.lilybloom.music.playback

import android.os.SystemClock
import com.lilybloom.music.data.sources.SourceStream
import java.util.concurrent.ConcurrentHashMap

/** Which copy of a track is being served, remembered for as long as the track is being. */
object StreamChoice {

    private class Choice(val stream: SourceStream, val at: Long, val substituted: Boolean)

    private val chosen = ConcurrentHashMap<String, Choice>()

    /** The stream already serving [videoId], or null if this is the first read for it. */
    fun of(videoId: String): SourceStream? {
        val choice = chosen[videoId] ?: return null
        if (SystemClock.elapsedRealtime() - choice.at > TTL_MS) {
            chosen.remove(videoId)
            return null
        }
        return choice.stream
    }

    /** Records [stream] as the one copy of [videoId] this play is reading. */
    fun remember(videoId: String, stream: SourceStream, substituted: Boolean) {
        if (chosen.size >= MAX_REMEMBERED) {
            val now = SystemClock.elapsedRealtime()
            chosen.entries.removeIf { now - it.value.at > TTL_MS }
            if (chosen.size >= MAX_REMEMBERED) {
                chosen.minByOrNull { it.value.at }?.let { chosen.remove(it.key) }
            }
        }
        chosen[videoId] = Choice(stream, SystemClock.elapsedRealtime(), substituted)
    }

    /** Whether the copy currently serving [videoId] came from a source standing in for YouTube. */
    fun isSubstitute(videoId: String): Boolean = chosen[videoId]?.substituted == true

    /** Whether [videoId] has been settled on YouTube's own copy. */
    fun isYouTube(videoId: String): Boolean = chosen[videoId]?.substituted == false

    /** Releases [videoId] to be resolved afresh. */
    fun forget(videoId: String) {
        chosen.remove(videoId)
    }

    /** Releases every choice [drop] says no longer stands. */
    fun forgetWhere(keep: Set<String>, drop: (SourceStream) -> Boolean) {
        chosen.entries.removeIf { (videoId, choice) -> videoId !in keep && drop(choice.stream) }
    }

    /** Tracks whose substituted stream refused to serve its bytes, and when. */
    private val refusedSubstitutes = ConcurrentHashMap<String, Long>()

    /** Stops [videoId] being substituted for [REFUSAL_MS], and sends it to YouTube instead. */
    fun refuseSubstitutes(videoId: String) {
        if (refusedSubstitutes.size >= MAX_REMEMBERED) refusedSubstitutes.clear()
        refusedSubstitutes[videoId] = SystemClock.elapsedRealtime()
    }

    /** Whether a substitution has broken [videoId] recently enough to still count. */
    fun substitutesRefused(videoId: String): Boolean {
        val at = refusedSubstitutes[videoId] ?: return false
        if (SystemClock.elapsedRealtime() - at <= REFUSAL_MS) return true
        refusedSubstitutes.remove(videoId)
        return false
    }

    /** Long enough to outlast any one play, far short of any signed URL's life. */
    private const val TTL_MS = 15 * 60 * 1000L

    /** How long a track stays off substitution after one broke it. */
    private const val REFUSAL_MS = 10 * 60 * 1000L

    private const val MAX_REMEMBERED = 32
}
