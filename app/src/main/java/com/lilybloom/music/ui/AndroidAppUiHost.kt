package com.lilybloom.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.lilybloom.music.data.AppleCatalogue
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.canvas.AppleArtistArtRepository
import com.lilybloom.music.data.canvas.CanvasArtwork
import com.lilybloom.music.data.canvas.CanvasRepository
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.download.Downloads

/** The shared pages' settings and downloads, answered from the phone's own stores. */
object AndroidAppUiHost : AppUiHost {
    override val swipeToPlayNext = AppSettings.swipeToPlayNext
    override val pinnedPlaylists = AppSettings.pinnedPlaylists
    override val librarySort = AppSettings.librarySort

    /** The downloaded ids as one snapshot state, bridged from [Downloads.saved] by a single
     * process-lifetime collector. */
    private val downloadedIdState = mutableStateOf<Set<String>>(emptySet())

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            Downloads.saved.collect { downloadedIdState.value = it.keys }
        }
    }

    @Composable
    override fun downloadedIds(): Set<String> = downloadedIdState.value

    override suspend fun releaseMotion(album: String, artist: String): CanvasArtwork? {
        if (!AppSettings.animatedCanvas.value || album.isBlank() || artist.isBlank()) return null
        return CanvasRepository.canvasForAlbum(album, artist)
    }

    /** The clip the artist page plays, off the same proven Apple lookup — so opening the artist
     * from the card costs nothing more, and a card never moves with somebody else's face. */
    override suspend fun artistMotion(browseId: String, artistName: String): CanvasArtwork? {
        if (!AppSettings.animatedCanvas.value || AppSettings.disableArtistVideo.value) return null
        val art = AppleArtistArtRepository.artFor(browseId, artistName) {
            YtMusicRepository.artistLanding(browseId).getOrNull()?.let(AppleCatalogue::titlesOf).orEmpty()
        }
        return art?.videoUrl?.takeUnless { AppSettings.disableArtistVideo.value }?.let { CanvasArtwork(url = it) }
    }
}
