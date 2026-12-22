package com.lilybloom.music.data.sources

import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song

/** YouTube Music, wrapped so it can be ordered alongside everything else. */
class YouTubeSource(
    override val config: SourceConfig,
) : MusicSource, SourceRegistry.ConfigBacked {

    override val configId: String get() = config.id
    override val kind: SourceKind get() = SourceKind.YOUTUBE
    override val displayName: String get() = config.label.ifBlank { SourceKind.YOUTUBE.label }

    /** Always Ok. There is no cheap probe worth making here: the endpoints that would answer are
     * the same ones a search is about to hit anyway. */
    override suspend fun health(): SourceHealth = SourceHealth.Ok()

    /** [waitForAll] is moot: there is one endpoint here, and it is always waited for. So is
     * [request] — YouTube publishes one set of rows and the tier is decided per stream, long after
     * this. */
    override suspend fun search(
        query: String,
        limit: Int,
        waitForAll: Boolean,
        request: StreamRequest?,
        target: TrackMatcher.Target?,
    ): List<Song> =
        YtMusicRepository.search(query, SearchFilter.SONGS)
            .getOrDefault(emptyList())
            .filterIsInstance<SearchResult.Track>()
            .map { it.song }
            .take(limit)

    /** [request] is not honoured here, and cannot be. [StreamRequest.Lossless] has no answer on
     * this source — YouTube publishes no lossless rendition of anything. */
    override suspend fun stream(trackId: String, request: StreamRequest): SourceStream? {
        val url = StreamResolver.resolve(trackId)
        return SourceStream(url = url, format = StreamFormat(codec = "opus"))
    }
}
