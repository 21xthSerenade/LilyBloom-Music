package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.LilyMotion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.model.BrowseType
import com.lilybloom.music.data.model.DetailPage
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.isUnresolvedSpotify
import com.lilybloom.music.data.model.LibraryState
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.playingRowMatcher
import com.lilybloom.music.ui.components.MessageState
import com.lilybloom.music.ui.components.NUMBERED_ROW_DIVIDER_INSET
import com.lilybloom.music.ui.components.ROW_DIVIDER_INSET
import com.lilybloom.music.ui.components.SongRow
import com.lilybloom.music.ui.components.trackColumnWidth
import com.lilybloom.music.ui.theme.ArtworkPalette

internal fun LazyListScope.detailArtistTopSongs(
    songs: List<Song>,
    palette: ArtworkPalette,
    currentSong: Song?,
    isPlaying: Boolean,
    downloadedTint: Color?,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
) {
    item {
        val top = songs.take(MAX_ARTIST_SONGS)
        val isCurrentRow = playingRowMatcher(top, currentSong)
        SectionHeading(
            title = stringResource(R.string.top_songs),
            palette = palette,
            horizontalPadding = ARTIST_CONTENT_GUTTER,
        )
        BoxWithConstraints {
            val columnWidth = trackColumnWidth(maxWidth)
            val topSongsState = rememberLazyListState()
            LazyRow(
                state = topSongsState,
                contentPadding = PaddingValues(horizontal = ARTIST_CONTENT_GUTTER),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                flingBehavior = rememberSnapFlingBehavior(lazyListState = topSongsState),
            ) {
                itemsIndexed(
                    top.chunked(SONGS_PER_COLUMN),
                    key = { index, column ->
                        "${column.firstOrNull()?.videoId}#$index"
                    },
                ) { _, column ->
                    Column(Modifier.width(columnWidth)) {
                        column.forEach { song ->
                            CompactSongRow(
                                song = song,
                                palette = palette,
                                onClick = { onSongClick(top, top.indexOf(song)) },
                                onLongPress = { onSongLongPress(song) },
                                downloadedTint = downloadedTint,
                                isCurrent = isCurrentRow(song),
                                isPlaying = isCurrentRow(song) && isPlaying,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.detailTrackItems(
    matches: List<IndexedValue<Song>>,
    page: DetailPage,
    query: String,
    stateSongs: List<Song>,
    palette: ArtworkPalette,
    currentSong: Song?,
    isPlaying: Boolean,
    downloadedTint: Color?,
    shortcutMode: PlaylistShortcutMode?,
    shortcutPickedIds: List<String>,
    originalTrackNumbers: Map<String, Int>,
    queue: List<Song>,
    toggleShortcutSong: (Song) -> Unit,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
) {
    val numbered = page.type == BrowseType.ALBUM
    val isCurrentRow = playingRowMatcher(matches.map { it.value }, currentSong)
    if (matches.isEmpty() && stateSongs.isNotEmpty()) {
        item(key = "no-matches") {
            MessageState(stringResource(R.string.nothing_matches, query))
        }
    }
    itemsIndexed(
        items = matches,
        key = { _, entry -> "${entry.index}_${entry.value.videoId}" },
    ) { position, entry ->
        val song = entry.value
        val isCurrent = isCurrentRow(song)
        val picking = shortcutMode != null
        val picked = song.videoId in shortcutPickedIds
        val pickable = !song.isUnresolvedSpotify &&
            (picked || shortcutMode == PlaylistShortcutMode.LYRIC_VIDEO ||
                shortcutPickedIds.size < (shortcutMode?.maxSongs ?: 0))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedVisibility(
                visible = picking,
                enter = expandHorizontally(LilyMotion.smooth()) + fadeIn(tween(220)),
                exit = shrinkHorizontally(LilyMotion.smooth()) + fadeOut(tween(180)),
            ) {
                Checkbox(
                    checked = picked,
                    onCheckedChange = { toggleShortcutSong(song) },
                    enabled = pickable,
                    colors = CheckboxDefaults.colors(
                        checkedColor = palette.accent,
                        checkmarkColor = palette.background,
                        uncheckedColor = palette.onBackgroundVariant,
                        disabledCheckedColor = palette.accent.copy(alpha = 0.5f),
                        disabledUncheckedColor = palette.onBackgroundVariant.copy(alpha = 0.4f),
                    ),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            val rowSong = remember(song, numbered, page.thumbnailUrl) {
                if (numbered || song.thumbnailUrl != null) {
                    song
                } else {
                    song.copy(thumbnailUrl = page.thumbnailUrl)
                }
            }
            SongRow(
                modifier = Modifier.weight(1f),
                song = rowSong,
                onClick = {
                    if (picking) toggleShortcutSong(song) else onSongClick(queue, position)
                },
                onLongPress = if (picking) null else ({ onSongLongPress(song) }),
                onSwipeToQueue = if (picking) null else ({ onSongSwipe(song) }),
                rowBackground = Color.Transparent,
                trackNumber = originalTrackNumbers[song.videoId].takeIf { numbered },
                subtitleColor = palette.onBackgroundVariant,
                downloadedTint = downloadedTint,
                isCurrent = isCurrent,
                isPlaying = isCurrent && isPlaying,
                activeTint = palette.accent,
                searchPlayingStyle = true,
            )
        }
        if (position < matches.lastIndex) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    start = if (numbered) NUMBERED_ROW_DIVIDER_INSET else ROW_DIVIDER_INSET,
                ),
                thickness = 0.5.dp,
                color = palette.divider,
            )
        }
    }
}

internal fun LazyListScope.detailTopReleaseItem(
    isArtist: Boolean,
    page: DetailPage,
    palette: ArtworkPalette,
    releaseLibrary: Map<String, LibraryState>,
    onSectionItemClick: (ShelfItem) -> Unit,
    onSectionItemLongPress: ((ShelfItem) -> Unit)?,
    onToggleReleaseLibrary: ((String) -> Unit)?,
) {
val topRelease = if (isArtist) page.sections.topRelease() else null
if (topRelease != null) {
    item(key = "top-release") {
        TopReleaseCard(
            item = topRelease,
            palette = palette,
            onClick = { onSectionItemClick(topRelease) },
            onLongPress = onSectionItemLongPress?.let { { it(topRelease) } },
            saved = topRelease.browseId?.let { releaseLibrary[it]?.saved },
            onToggleSaved = onToggleReleaseLibrary?.let { toggle ->
                topRelease.browseId?.let { id -> { toggle(id) } }
            },
        )
    }
}

}
