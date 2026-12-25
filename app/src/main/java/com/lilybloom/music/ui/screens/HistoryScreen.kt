package com.lilybloom.music.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.lilybloom.music.R
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.ui.components.rememberPlaylistCoverModel

/**
 * Listening history, laid out like Downloads, Local Music and Cached
 * Songs: big artwork header with the three-dot custom image pill in
 * its top-right corner.
 */
@Composable
fun HistoryScreen(
    state: UiState<List<Song>>,
    listState: LazyListState,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    onPlay: (List<Song>) -> Unit,
    onShuffle: (List<Song>) -> Unit,
    onArtistClick: (String, String) -> Unit,
    onCollectionImageMenu: () -> Unit,
    contentPadding: PaddingValues,
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val cover = rememberPlaylistCoverModel(HISTORY_BROWSE_ID, null)
    DetailScreen(
        page = DetailPage(
            browseId = HISTORY_BROWSE_ID,
            title = stringResource(R.string.history),
            subtitle = stringResource(R.string.listening_history),
            thumbnailUrl = cover,
            songs = state,
            type = BrowseType.PLAYLIST,
        ),
        currentSong = currentSong,
        isPlaying = isPlaying,
        listState = listState,
        onSongClick = onSongClick,
        onSongLongPress = onSongLongPress,
        onSongSwipe = onSongSwipe,
        onPlay = onPlay,
        onShuffle = onShuffle,
        onSectionItemClick = {},
        onArtistClick = onArtistClick,
        onAddSuggested = {},
        onCollectionImageMenu = onCollectionImageMenu,
        contentPadding = contentPadding,
        modifier = modifier,
    )
}
