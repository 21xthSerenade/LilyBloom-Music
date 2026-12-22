package com.lilybloom.music.playback.smart

/** Keeps Automix analysis on the canonical YouTube Opus rendition. Playback may deliberately use a
 * source substitute (including JioSaavn), but its cache entry is not interchangeable with the
 * YouTube recording that the analysis fetcher owns. */
 object AutomixAnalysisSource {
    const val OPUS_QUERY_PARAMETER = "automix_opus"

    fun isCanonicalYouTubeRendition(videoId: String?, cacheKey: String): Boolean =
        videoId == null || cacheKey == videoId

    /** A private playback URI for analysis-only reads. A normal `watch?v=` URI is allowed to reuse
     * the source race already pinned for audible playback. */
    fun opusUri(videoId: String): String = "lilybloom://watch?v=$videoId&$OPUS_QUERY_PARAMETER=1"

    fun requestsYouTubeOpus(marker: String?): Boolean = marker == "1"
}
