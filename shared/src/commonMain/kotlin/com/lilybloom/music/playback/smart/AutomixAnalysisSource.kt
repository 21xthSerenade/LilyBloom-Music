package com.lilybloom.music.playback.smart

/** Keeps Automix analysis on the canonical YouTube Opus rendition. */
 object AutomixAnalysisSource {
    const val OPUS_QUERY_PARAMETER = "automix_opus"

    fun isCanonicalYouTubeRendition(videoId: String?, cacheKey: String): Boolean =
        videoId == null || cacheKey == videoId

    /** A private playback URI for analysis-only reads. */
    fun opusUri(videoId: String): String = "lilybloom://watch?v=$videoId&$OPUS_QUERY_PARAMETER=1"

    fun requestsYouTubeOpus(marker: String?): Boolean = marker == "1"
}
