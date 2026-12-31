package com.lilybloom.music.ui.player

import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.audioArtworkAt

/** Pure Audio and Video artwork identity decisions. */
internal object GlassStageArtworkPolicy {
    fun videoShown(isVideo: Boolean, rendered: Boolean): Boolean = isVideo && rendered

    fun artworkShown(isVideo: Boolean, rendered: Boolean): Boolean =
        !videoShown(isVideo, rendered)

    fun identity(videoId: String, isVideo: Boolean, artworkUrl: String?): String =
        "$videoId|${if (isVideo) "video" else "audio"}|${artworkUrl.orEmpty()}"

    /** The cover Glass Stage draws for [song] in the shown mode. */
    fun coverUrl(song: Song, px: Int, isVideo: Boolean = song.isVideo): String? =
        if (isVideo) song.artworkAt(px) else song.audioArtworkAt(px)
}
