package com.lilybloom.music.ui.player

/** Pure Audio and Video artwork identity decisions. */
internal object GlassStageArtworkPolicy {
    fun videoShown(isVideo: Boolean, rendered: Boolean): Boolean = isVideo && rendered

    fun artworkShown(isVideo: Boolean, rendered: Boolean): Boolean =
        !videoShown(isVideo, rendered)

    fun identity(videoId: String, isVideo: Boolean, artworkUrl: String?): String =
        "$videoId|${if (isVideo) "video" else "audio"}|${artworkUrl.orEmpty()}"
}
