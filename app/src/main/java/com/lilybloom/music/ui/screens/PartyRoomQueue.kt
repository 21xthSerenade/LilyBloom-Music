package com.lilybloom.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.listentogether.PartyTrack
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.icons.SfIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

private object RoomQueueCache {
    var library: List<Song>? = null
    var playlists: List<UserPlaylist>? = null
    var history: List<Song>? = null
    val playlistSongs = mutableMapOf<String, List<Song>>()
    val searches = mutableMapOf<String, List<Song>>()
    var loadedAtMs: Long = 0L
    fun fresh(): Boolean = System.currentTimeMillis() - loadedAtMs < 120_000L
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RoomQueue(state: ListenTogether.State) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var sourceSongs by remember { mutableStateOf<List<Song>?>(null) }
    var playlists by remember { mutableStateOf<List<UserPlaylist>?>(null) }
    var sourceLoading by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Map<String, Song>>(emptyMap()) }
    val locked = state.controlsLocked
    val context = LocalContext.current
    LaunchedEffect(state.queue.items.map { it.thumbnailUrl }) {
        state.queue.items.mapNotNull { it.thumbnailUrl }.distinct().take(30).forEach { url ->
            context.imageLoader.enqueue(
                ImageRequest.Builder(context).data(url.artworkAt(128)).build(),
            )
        }
    }
    fun songToTrack(song: Song) = PartyTrack(
        videoId = song.videoId,
        title = song.title,
        artist = song.artist,
        thumbnailUrl = song.thumbnailUrl,
        durationMs = song.durationText?.split(':')
            ?.mapNotNull { it.toLongOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?.fold(0L) { acc, part -> acc * 60 + part }
            ?.times(1000L),
    )
    fun closeSource() {
        results = null
        sourceSongs = null
        playlists = null
        query = ""
        selected = emptyMap()
    }
    suspend fun fetchSource(kind: String) {
        when (kind) {
            "library" -> RoomQueueCache.library = YtMusicRepository.library().getOrNull()
                ?.let { (it.librarySongs + it.likedSongs).distinctBy { song -> song.videoId } }
                .orEmpty()
            "playlist" -> RoomQueueCache.playlists =
                YtMusicRepository.userPlaylists().getOrNull().orEmpty()
            else -> RoomQueueCache.history = YtMusicRepository.history().getOrNull().orEmpty()
        }
        RoomQueueCache.loadedAtMs = System.currentTimeMillis()
    }
    LaunchedEffect(Unit) {
        if (!RoomQueueCache.fresh()) {
            coroutineScope {
                listOf("library", "playlist", "history")
                    .map { kind -> async { runCatching { fetchSource(kind) } } }
                    .awaitAll()
            }
        }
    }
    fun loadSource(kind: String) {
        selected = emptyMap()
        val cachedSongs = when (kind) {
            "library" -> RoomQueueCache.library
            "history" -> RoomQueueCache.history
            else -> null
        }
        val cachedPlaylists = if (kind == "playlist") RoomQueueCache.playlists else null
        if (cachedSongs != null || cachedPlaylists != null) {
            playlists = cachedPlaylists
            sourceSongs = cachedSongs
            results = null
            if (RoomQueueCache.fresh()) return
        }
        if (sourceLoading) return
        sourceLoading = true
        scope.launch {
            fetchSource(kind)
            when (kind) {
                "library" -> { playlists = null; sourceSongs = RoomQueueCache.library.orEmpty() }
                "playlist" -> { sourceSongs = null; playlists = RoomQueueCache.playlists.orEmpty() }
                else -> { playlists = null; sourceSongs = RoomQueueCache.history.orEmpty() }
            }
            results = null
            sourceLoading = false
        }
    }
    fun toggleSelect(song: Song) {
        selected = if (song.videoId in selected) {
            selected - song.videoId
        } else {
            selected + (song.videoId to song)
        }
    }
    LaunchedEffect(query) {
        val term = query.trim()
        if (term.length < 2) return@LaunchedEffect
        RoomQueueCache.searches[term.lowercase()]?.let { cached ->
            results = cached
            return@LaunchedEffect
        }
        delay(350L)
        searching = true
        val found = YtMusicRepository.search(term, SearchFilter.SONGS)
            .getOrNull().orEmpty()
            .mapNotNull {
                when (it) {
                    is SearchResult.Track -> it.song
                    is SearchResult.TopTrack -> it.song
                    is SearchResult.Browse -> null
                }
            }
        RoomQueueCache.searches[term.lowercase()] = found
        if (query.trim() == term) results = found
        searching = false
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(percent = 50))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = stringResource(R.string.listen_together_search_song_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        if (query.isNotBlank() && !searching) {
                            searching = true
                            selected = emptyMap()
                            scope.launch {
                                val found = YtMusicRepository.search(query.trim(), SearchFilter.SONGS)
                                    .getOrNull().orEmpty()
                                results = found.mapNotNull {
                                    when (it) {
                                        is SearchResult.Track -> it.song
                                        is SearchResult.TopTrack -> it.song
                                        is SearchResult.Browse -> null
                                    }
                                }
                                searching = false
                            }
                        }
                    }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (searching) {
                Spacer(Modifier.width(10.dp))
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        val browsing = results != null || sourceSongs != null || playlists != null
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                "library" to R.string.listen_together_library,
                "playlist" to R.string.playlists,
                "history" to R.string.history,
            ).forEach { (kind, label) ->
                Box(
                    Modifier.weight(1f)
                        .roomGlass(
                            RoundedCornerShape(percent = 50),
                            fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        .clickable(enabled = !locked && !sourceLoading) { loadSource(kind) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
            if (sourceLoading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface)
            if (browsing && selected.isEmpty()) {
                TextButton(
                    onClick = { closeSource() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
        if (selected.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(MaterialTheme.colorScheme.onSurface)
                        .clickable(enabled = !locked) {
                            ListenTogether.queueAdd(selected.values.map(::songToTrack))
                            closeSource()
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.listen_together_add_selected, selected.size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.surface,
                        maxLines = 1,
                    )
                }
                Box(
                    Modifier.roomGlass(
                        RoundedCornerShape(percent = 50),
                        fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                        .clickable { selected = emptyMap() }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.cancel),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
        val shownPlaylists = playlists
        val shown = results ?: sourceSongs
        if (shownPlaylists != null && results == null && sourceSongs == null) {
            if (shownPlaylists.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.listen_together_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    itemsIndexed(shownPlaylists, key = { _, playlist -> playlist.playlistId }) { _, playlist ->
                        QueueTrackRow(
                            title = playlist.title,
                            artist = playlist.subtitle,
                            thumbnailUrl = com.lilybloom.music.ui.components
                                .rememberPlaylistCoverModel(playlist.browseId, playlist.thumbnailUrl),
                            current = false,
                            onClick = if (locked || sourceLoading) null else {
                                {
                                    val cached = RoomQueueCache.playlistSongs[playlist.browseId]
                                    if (cached != null) {
                                        sourceSongs = cached
                                        playlists = null
                                    } else {
                                        sourceLoading = true
                                        scope.launch {
                                            val songs = YtMusicRepository
                                                .browseSongs(playlist.browseId)
                                                .getOrNull()?.songs.orEmpty()
                                            RoomQueueCache.playlistSongs[playlist.browseId] = songs
                                            sourceSongs = songs
                                            playlists = null
                                            sourceLoading = false
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        } else if (shown != null) {
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.listen_together_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    itemsIndexed(shown, key = { index, song -> "${song.videoId}:$index" }) { _, song ->
                        val isSelected = song.videoId in selected
                        QueueTrackRow(
                            title = song.title,
                            artist = song.artist,
                            thumbnailUrl = song.thumbnailUrl,
                            current = false,
                            selected = isSelected,
                            onClick = if (locked) null else {
                                {
                                    if (selected.isNotEmpty()) {
                                        toggleSelect(song)
                                    } else {
                                        ListenTogether.queueAdd(listOf(songToTrack(song)))
                                        closeSource()
                                    }
                                }
                            },
                            onLongClick = if (locked) null else {
                                { toggleSelect(song) }
                            },
                            trailing = if (locked || selected.isNotEmpty()) null else {
                                {
                                    IconButton(onClick = {
                                        ListenTogether.queueAdd(
                                            listOf(songToTrack(song)),
                                            playNext = true,
                                        )
                                        closeSource()
                                    }) {
                                        Icon(
                                            Icons.Rounded.PlaylistPlay,
                                            contentDescription = stringResource(R.string.listen_together_play_next),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        } else if (state.queue.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.listen_together_queue_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp),
                )
            }
        } else {
            if (!locked && (state.you?.isHost == true || state.you?.isCoHost == true)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { ListenTogether.queueClear() }) {
                        Text(
                            stringResource(R.string.listen_together_clear_queue),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            val playingVideoId = state.playback.track?.videoId
            val currentIndex = state.queue.items.indices
                .filter { state.queue.items[it].videoId == playingVideoId }
                .minByOrNull { kotlin.math.abs(it - state.queue.index) }
                ?: state.queue.index
            var dragOrder by remember(state.queue.items.map { it.videoId }, state.queue.seq) {
                mutableStateOf(state.queue.items.indices.toList())
            }
            var draggingIndex by remember { mutableStateOf<Int?>(null) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }
            val rowHeightPx = with(LocalDensity.current) { 64.dp.toPx() }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
                itemsIndexed(
                    dragOrder,
                    key = { _, originalIndex ->
                        "${state.queue.items[originalIndex].videoId}:$originalIndex"
                    },
                ) { position, index ->
                    val track = state.queue.items[index]
                    var menuOpen by remember(track.videoId, index) { mutableStateOf(false) }
                    val isDragging = draggingIndex == index
                    Box(
                        Modifier
                            .animateItem()
                            .offset { IntOffset(0, if (isDragging) dragOffsetY.roundToInt() else 0) }
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                if (isDragging) {
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                    shadowElevation = 12f
                                    shape = RoundedCornerShape(16.dp)
                                    clip = true
                                }
                            }
                            .then(
                                if (isDragging) {
                                    Modifier.clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                } else {
                                    Modifier
                                },
                            )
                            .then(
                                if (locked) Modifier else Modifier.pointerInput(track.videoId, index) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingIndex = index
                                            dragOffsetY = 0f
                                        },
                                        onDragEnd = {
                                            val target = dragOrder.indexOf(index)
                                            draggingIndex = null
                                            dragOffsetY = 0f
                                            if (target >= 0 && target != index) {
                                                ListenTogether.queueMove(index, target, track.videoId)
                                            }
                                        },
                                        onDragCancel = {
                                            draggingIndex = null
                                            dragOffsetY = 0f
                                            dragOrder = state.queue.items.indices.toList()
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y
                                            val currentPosition = dragOrder.indexOf(index)
                                            if (currentPosition >= 0) {
                                                val steps = (dragOffsetY / rowHeightPx).roundToInt()
                                                val target = (currentPosition + steps)
                                                    .coerceIn(0, dragOrder.lastIndex)
                                                if (target != currentPosition) {
                                                    dragOrder = dragOrder.toMutableList().apply {
                                                        removeAt(currentPosition)
                                                        add(target, index)
                                                    }
                                                    dragOffsetY -= (target - currentPosition) * rowHeightPx
                                                }
                                            }
                                        },
                                    )
                                },
                            ),
                    ) {
                    QueueTrackRow(
                        title = track.title,
                        artist = track.artist,
                        thumbnailUrl = track.thumbnailUrl,
                        current = index == currentIndex,
                        subtitle = track.addedBy?.let {
                            stringResource(R.string.listen_together_added_by, it)
                        },
                        onClick = if (locked) null else {
                            { ListenTogether.setTrack(track, 0L, true) }
                        },
                        trailing = if (locked) null else {
                            {
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(
                                            Icons.Rounded.MoreVert,
                                            contentDescription = stringResource(R.string.more),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.iosMenuPanel(), containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.listen_together_play_now)) },
                                            onClick = {
                                                menuOpen = false
                                                ListenTogether.setTrack(track, 0L, true)
                                            },
                                        )
                                        if (index > 0) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.listen_together_move_up)) },
                                                onClick = {
                                                    menuOpen = false
                                                    ListenTogether.queueMove(index, if (index <= state.queue.index) state.queue.index + 1 else index - 1, track.videoId)
                                                },
                                            )
                                        }
                                        if (index < state.queue.items.lastIndex) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.listen_together_move_down)) },
                                                onClick = {
                                                    menuOpen = false
                                                    ListenTogether.queueMove(index, index + 1, track.videoId)
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.listen_together_remove_from_queue)) },
                                            onClick = {
                                                menuOpen = false
                                                ListenTogether.queueRemove(track.videoId, index)
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QueueTrackRow(
    title: String,
    artist: String,
    thumbnailUrl: String?,
    current: Boolean,
    selected: Boolean = false,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                when {
                    current -> MaterialTheme.colorScheme.onSurface
                    selected -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0f)
                },
            )
            .then(
                when {
                    onLongClick != null -> Modifier.combinedClickable(
                        onClick = { onClick?.invoke() },
                        onLongClick = { onLongClick.invoke() },
                    )
                    onClick != null -> Modifier.clickable { onClick() }
                    else -> Modifier
                },
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (thumbnailUrl != null) {
            AsyncImage(
                model = thumbnailUrl.artworkAt(128),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
            )
        } else {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(SfIcons.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                color = if (current) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (subtitle != null) "$artist · $subtitle" else artist,
                style = MaterialTheme.typography.bodyMedium,
                color = if (current) {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        } else {
            trailing?.invoke()
        }
    }
}
