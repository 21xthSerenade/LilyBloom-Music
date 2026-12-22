package com.lilybloom.music.data.sources

import com.lilybloom.music.data.model.Song
import java.util.Locale

/** A URL the player can open, and what is expected to come back out of it. */
data class SourceStream(
    val url: String,
    val format: StreamFormat = StreamFormat(),
    val headers: Map<String, String> = emptyMap(),
    /** Whether this is less than was asked for, taken because nothing better turned up in time. */
    val belowRequest: Boolean = false,
    /** How long the catalogue says this recording is, when it says. */
    val durationSec: Int? = null,
    /** Which [MusicSource.configId] this came from, when the caller knows. */
    val sourceConfigId: String? = null,
)

/** How much of the stream the caller is willing to pay for. */
sealed interface StreamRequest {
    /** Bit-exact, whatever it costs. */
    data object Lossless : StreamRequest

    /** A transcode at or below [maxKbps]. */
    data class Capped(val maxKbps: Int) : StreamRequest

    /** Whatever the source considers its best lossy rendition. */
    data object Best : StreamRequest
}

/** Whether a source is reachable and usable, asked before it is trusted with a track. */
sealed interface SourceHealth {
    data class Ok(val detail: String? = null) : SourceHealth
    data class Unreachable(val reason: String) : SourceHealth
    data class Rejected(val reason: String) : SourceHealth

    val isOk: Boolean get() = this is Ok
}

/** One place tracks can come from. */
interface MusicSource {

    /** The configured instance this was built from — unique across the registry. */
    val configId: String

    val kind: SourceKind

    /** What the user named it, falling back to the server's own hostname. */
    val displayName: String

    /** Reachability and credentials, for the sources screen and for skipping dead sources. */
    suspend fun health(): SourceHealth

    /** Tracks matching [query], as [Song]s already tagged with this source's id so that. */
    suspend fun search(
        query: String,
        limit: Int = 25,
        waitForAll: Boolean = false,
        request: StreamRequest? = null,
        target: TrackMatcher.Target? = null,
    ): List<Song>

    suspend fun stream(trackId: String, request: StreamRequest): SourceStream?
}
