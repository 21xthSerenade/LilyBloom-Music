package com.lilybloom.music.ui

import androidx.lifecycle.viewModelScope
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.UiState
import kotlinx.coroutines.launch

/** Sets (or clears) the thumbs rating on [videoId]. */
internal fun MainViewModel.setLikeImpl(videoId: String, status: LikeStatus) {
    if (!requireSignIn()) return
    val previous = likeStatusOf(videoId)
    if (previous == status) return
    LikeState.set(videoId, status)
    viewModelScope.launch {
        YtMusicRepository.rate(videoId, status).fold(
            onSuccess = {
                libraryStale = true
                if (status != LikeStatus.LIKE) dropFromLikedLists(videoId)
                val unliked = previous == LikeStatus.LIKE &&
                    status == LikeStatus.INDIFFERENT
                if (unliked) forgetFromLibrary(videoId)
            },
            onFailure = {
                LikeState.set(videoId, previous)
            },
        )
    }
}

/** Takes an un-liked track out of the library as well, and reports whether it did. */
internal suspend fun MainViewModel.forgetFromLibrary(videoId: String): Boolean {
    val menu = YtMusicRepository.songMenu(videoId).getOrNull() ?: return false
    val token = menu.removeFromLibraryToken?.takeIf { menu.inLibrary } ?: return false
    if (YtMusicRepository.setLibraryStatus(token).isFailure) return false
    _songMenu.value = _songMenu.value?.copy(inLibrary = false)
    return true
}

/** Takes an un-liked track out of the lists that exist *because* it was liked. */
internal fun MainViewModel.dropFromLikedLists(videoId: String) {
    val library = (_library.value as? UiState.Success)?.data
    if (library != null && library.likedSongs.any { it.videoId == videoId }) {
        _library.value = UiState.Success(
            library.copy(likedSongs = library.likedSongs.filterNot { it.videoId == videoId }),
        )
    }
    _detailStack.value = _detailStack.value.map { page ->
        val songs = (page.songs as? UiState.Success)?.data
        if (page.browseId != YtMusicRepository.LIKED_MUSIC || songs == null) {
            page
        } else {
            page.copy(songs = UiState.Success(songs.filterNot { it.videoId == videoId }))
        }
    }
}

/** The heart: liked becomes neutral, anything else becomes liked. */
internal fun MainViewModel.toggleLikeImpl(videoId: String) = setLike(
    videoId,
    if (likeStatusOf(videoId) == LikeStatus.LIKE) LikeStatus.INDIFFERENT else LikeStatus.LIKE,
)

/** As [toggleLike], for the thumb-down. */
internal fun MainViewModel.toggleDislikeImpl(videoId: String): LikeStatus? {
    if (!requireSignIn()) return null
    val previous = likeStatusOf(videoId)
    setLike(
        videoId,
        if (previous == LikeStatus.DISLIKE) {
            LikeStatus.INDIFFERENT
        } else {
            LikeStatus.DISLIKE
        },
    )
    return previous
}

/** Saves the album or playlist [browseId] to the library, or takes it out. */
internal fun MainViewModel.toggleLibraryImpl(browseId: String) {
    if (!requireSignIn()) return
    val current = _detailStack.value.firstOrNull { it.browseId == browseId }?.library ?: return
    val target = !current.saved
    setSavedOnPage(browseId, target)
    viewModelScope.launch {
        if (YtMusicRepository.setSaved(current.playlistId, target).isSuccess) {
            libraryStale = true
        } else {
            setSavedOnPage(browseId, current.saved)
        }
    }
}

/** Subscribes to the artist page [browseId]'s channel, or unsubscribes. */
internal fun MainViewModel.toggleSubscriptionImpl(browseId: String) {
    if (!requireSignIn()) return
    val current = _detailStack.value
        .firstOrNull { it.browseId == browseId }?.subscription ?: return
    val target = !current.subscribed
    setSubscribedOnPage(browseId, target)
    viewModelScope.launch {
        if (YtMusicRepository.setSubscribed(current.channelId, target).isSuccess) {
            libraryStale = true
        } else {
            setSubscribedOnPage(browseId, current.subscribed)
        }
    }
}

/** As [setSavedOnPage], for the artist header's subscribe button. */
internal fun MainViewModel.setSubscribedOnPage(browseId: String, subscribed: Boolean) {
    _detailStack.value = _detailStack.value.map { page ->
        val subscription = page.subscription
        if (page.browseId != browseId || subscription == null) {
            page
        } else {
            page.copy(subscription = subscription.copy(subscribed = subscribed))
        }
    }
}

/** Restates whether a page is saved. */
internal fun MainViewModel.setSavedOnPage(browseId: String, saved: Boolean) {
    _detailStack.value = _detailStack.value.map { page ->
        val library = page.library
        if (page.browseId != browseId || library == null) {
            page
        } else {
            page.copy(library = library.copy(saved = saved))
        }
    }
}

/** Loads the account state behind an opening track menu. */
internal fun MainViewModel.loadSongMenuImpl(videoId: String?) {
    songMenuJob?.cancel()
    _songMenu.value = null
    if (videoId == null || !_signedIn.value) return
    songMenuJob = viewModelScope.launch {
        val menu = YtMusicRepository.songMenu(videoId).getOrNull() ?: return@launch
        _songMenu.value = menu
        LikeState.rememberStated(videoId, menu.likeStatus)
    }
}
