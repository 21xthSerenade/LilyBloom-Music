package com.lilybloom.music.ui.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.PlaylistCoverStore
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.LibraryPage
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.ui.poster.loadPosterPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
