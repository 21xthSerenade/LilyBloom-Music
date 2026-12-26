package com.lilybloom.music.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.UiState

/** The playlist whose cover is being changed, as the menu handed it over. */
data class PlaylistCoverTarget(
    /** Any id [PlaylistCoverStore.normalizedKey] accepts — a browse id. */
    val rawId: String,
    val title: String,
    /** The artwork the playlist shows without a custom cover. */
    val fallbackThumbnailUrl: String?,
    val heading: String? = null,
)

/**
 * The image model for the playlist [rawId] names, recomposing whenever any
 * cover changes so a save or reset shows on this surface immediately.
 */
@Composable
fun rememberPlaylistCoverModel(rawId: String?, fallback: String?): String? {
    val context = LocalContext.current
    remember(context) { PlaylistCoverStore.init(context) }
    val versions by PlaylistCoverStore.versions.collectAsStateWithLifecycle()
    return remember(rawId, fallback, versions) {
        PlaylistCoverStore.modelFor(rawId, fallback)
    }
}

/** This card with its playlist's custom cover, when it has one. */
fun ShelfItem.withPlaylistCover(): ShelfItem {
    val model = PlaylistCoverStore.modelFor(browseId, thumbnailUrl)
    return if (model == thumbnailUrl) this else copy(thumbnailUrl = model)
}

/** This shelf with every card's custom playlist cover applied. */
fun HomeShelf.withPlaylistCovers(): HomeShelf =
    copy(items = items.map { it.withPlaylistCover() })

/** The library page with every shelf's custom playlist covers applied. */
fun UiState<LibraryPage>.withPlaylistCovers(): UiState<LibraryPage> =
    if (this is UiState.Success) {
        UiState.Success(data.copy(shelves = data.shelves.map { it.withPlaylistCovers() }))
    } else {
        this
    }
