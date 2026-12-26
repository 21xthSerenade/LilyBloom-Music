package com.lilybloom.music.playback

import com.lilybloom.music.data.model.ArtistRef
import com.lilybloom.music.data.model.PlaybackSourceType
import com.lilybloom.music.data.model.QueueTier
import com.lilybloom.music.data.model.Song
import kotlinx.serialization.Serializable

@Serializable
internal data class StoredArtist(
    val name: String,
    val browseId: String?,
)

@Serializable
internal data class StoredSong(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationText: String? = null,
    val artistId: String? = null,
    val artists: List<StoredArtist> = emptyList(),
    val albumId: String? = null,
    val albumName: String? = null,
    val isVideo: Boolean = false,
    val isVideoOrigin: Boolean = false,
    val setVideoId: String? = null,
    val queueTier: String = QueueTier.CONTEXT.name,
    val queueEntryId: String? = null,
    val radioName: String? = null,
    val localUri: String? = null,
    val downloadFormat: String? = null,
    val localPath: String? = null,
    val localDateAddedSeconds: Long? = null,
    val localDateModifiedSeconds: Long? = null,
    val sourceQuality: String? = null,
    val isExplicit: Boolean? = null,
    val playbackSource: String? = null,
    val playbackSourceType: String? = null,
    val playbackSourceId: String? = null,
    val thumbnailFromOriginalVideo: Boolean = false,
    val isOfficialMusicVideo: Boolean = false,
) {
    fun toSong(): Song? {
        if (videoId.isBlank()) return null
        val tier = runCatching { QueueTier.valueOf(queueTier) }.getOrNull() ?: return null
        val sourceType = playbackSourceType?.let {
            runCatching { PlaybackSourceType.valueOf(it) }.getOrNull()
        }
        if (playbackSourceType != null && sourceType == null) return null
        return Song(
            videoId = videoId,
            title = title,
            artist = artist,
            thumbnailUrl = thumbnailUrl,
            durationText = durationText,
            artistId = artistId,
            artists = artists.map { ArtistRef(it.name, it.browseId) },
            albumId = albumId,
            albumName = albumName,
            isVideo = isVideo,
            isVideoOrigin = isVideoOrigin,
            setVideoId = setVideoId,
            queueTier = tier,
            queueEntryId = queueEntryId,
            radioName = radioName,
            localUri = localUri,
            downloadFormat = downloadFormat,
            localPath = localPath,
            localDateAddedSeconds = localDateAddedSeconds,
            localDateModifiedSeconds = localDateModifiedSeconds,
            sourceQuality = sourceQuality,
            isExplicit = isExplicit,
            playbackSource = playbackSource,
            playbackSourceType = sourceType,
            playbackSourceId = playbackSourceId,
            thumbnailFromOriginalVideo = thumbnailFromOriginalVideo,
            isOfficialMusicVideo = isOfficialMusicVideo,
        )
    }

    companion object {
        fun from(song: Song) = StoredSong(
            videoId = song.videoId,
            title = song.title,
            artist = song.artist,
            thumbnailUrl = song.thumbnailUrl,
            durationText = song.durationText,
            artistId = song.artistId,
            artists = song.artists.map { StoredArtist(it.name, it.browseId) },
            albumId = song.albumId,
            albumName = song.albumName,
            isVideo = song.isVideo,
            isVideoOrigin = song.isVideoOrigin,
            setVideoId = song.setVideoId,
            queueTier = song.queueTier.name,
            queueEntryId = song.queueEntryId,
            radioName = song.radioName,
            localUri = song.localUri,
            downloadFormat = song.downloadFormat,
            localPath = song.localPath,
            localDateAddedSeconds = song.localDateAddedSeconds,
            localDateModifiedSeconds = song.localDateModifiedSeconds,
            sourceQuality = song.sourceQuality,
            isExplicit = song.isExplicit,
            playbackSource = song.playbackSource,
            playbackSourceType = song.playbackSourceType?.name,
            playbackSourceId = song.playbackSourceId,
            thumbnailFromOriginalVideo = song.thumbnailFromOriginalVideo,
            isOfficialMusicVideo = song.isOfficialMusicVideo,
        )
    }
}

