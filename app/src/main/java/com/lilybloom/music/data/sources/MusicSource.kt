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
    /** Which [MusicSource.configId] this came from, when the caller knows. Set by [SourceResolver]
     * once a source has actually answered — never by a source itself, since it has no reason to
     * know its own id. */
    val sourceConfigId: String? = null,
)

/** How much of the stream the caller is willing to pay for. Not a quality *setting* — the setting
 * lives in [AppSettings][com.lilybloom.music.data.settings.AppSettings] and is turned into one of
 * these per request. */
sealed interface StreamRequest {
    /** Bit-exact, whatever it costs. Sources that can't do it should say so rather than substitute. */
    data object Lossless : StreamRequest

    /** A transcode at or below [maxKbps]. What a metered connection asks for. */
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

/** One place tracks can come from. Deliberately small: a source is asked to search its own
 * catalogue and to turn one of its own track ids into something openable. */
interface MusicSource {

    /** The configured instance this was built from — unique across the registry. */
    val configId: String

    val kind: SourceKind

    /** What the user named it, falling back to the server's own hostname. */
    val displayName: String

    /** Reachability and credentials, for the sources screen and for skipping dead sources. */
    suspend fun health(): SourceHealth

    /** Tracks matching [query], as [Song]s already tagged with this source's id so that playing one
     * comes back here — see [SourceRegistry.trackUri]. */
    suspend fun search(
        query: String,
        limit: Int = 25,
        waitForAll: Boolean = false,
        request: StreamRequest? = null,
        target: TrackMatcher.Target? = null,
    ): List<Song>

    /**
     * @param trackId this source's own id for the track, as issued by [search].
     * @return an openable stream, or null when this source turns out not to
     *   have the track after all — which is a miss, not an error, and lets
     *   [SourceResolver] move to the next source without logging a failure.
     */
    suspend fun stream(trackId: String, request: StreamRequest): SourceStream?
}
