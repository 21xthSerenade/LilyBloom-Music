package com.lilybloom.music.ui.poster

import com.lilybloom.music.ui.components.artworkPulse

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.components.liquidGlassRim
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import kotlinx.coroutines.delay

/** The name a preset tile carries. */
internal fun arrangementLabelRes(preset: PosterArrangement): Int = when (preset) {
    PosterArrangement.GRID -> R.string.poster_arrange_grid
    PosterArrangement.SHELF -> R.string.poster_arrange_shelf
    PosterArrangement.TOWER -> R.string.poster_arrange_tower
    PosterArrangement.HERO -> R.string.poster_arrange_hero
    PosterArrangement.RING -> R.string.poster_arrange_ring
    PosterArrangement.CAROUSEL -> R.string.poster_arrange_carousel
    PosterArrangement.STACK -> R.string.poster_arrange_stack
    PosterArrangement.STAIRS -> R.string.poster_arrange_stairs
    PosterArrangement.DIAGONAL -> R.string.poster_arrange_diagonal
    PosterArrangement.FAN -> R.string.poster_arrange_fan
    PosterArrangement.VORTEX -> R.string.poster_arrange_vortex
    PosterArrangement.GALLERY -> R.string.poster_arrange_gallery
    PosterArrangement.POLAROID -> R.string.poster_arrange_polaroid
    PosterArrangement.MAGAZINE -> R.string.poster_arrange_magazine
    PosterArrangement.CONCERT -> R.string.poster_arrange_concert
    PosterArrangement.RANDOM -> R.string.poster_arrange_random
}

/** One arrangement preset as a tile: a mini preview of where the current cards would. */
@Composable
internal fun ArrangementTile(
    preset: PosterArrangement,
    cardCount: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val cardColor by animateColorAsState(
        targetValue = if (selected) {
            PosterSelectedForeground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(240),
        label = "arrangementCard",
    )
    val leadColor by animateColorAsState(
        targetValue = if (selected) {
            PosterSelectedForeground.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
        },
        animationSpec = tween(240),
        label = "arrangementLead",
    )
    val glassOn = posterGlassOn()
    val tileBackground by animateColorAsState(
        targetValue = if (selected) {
            PosterSelectedBackground
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (glassOn) 0.36f else 0.55f)
        },
        animationSpec = tween(240),
        label = "arrangementBackground",
    )
    val pop by animateFloatAsState(
        targetValue = if (selected) 1.05f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "arrangementPop",
    )
    val places = remember(preset, cardCount) {
        preset.slots(cardCount.coerceAtLeast(1))
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(72.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 72.dp, height = 96.dp)
                .graphicsLayer {
                    scaleX = pop
                    scaleY = pop
                }
                .clip(RoundedCornerShape(16.dp))
                .background(tileBackground)
                .border(
                    width = 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.outlineVariant
                    } else {
                        Color.Transparent
                    },
                    shape = RoundedCornerShape(16.dp),
                )
                .liquidGlassRim(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                for (index in places.indices.reversed()) {
                    val place = places[index]
                    val cardW = place.widthShare * size.width * 0.92f
                    val cardH = cardW * 1.42f * 0.72f
                    val center = Offset(
                        place.centerX * size.width,
                        place.centerY * size.height,
                    )
                    rotate(place.rotation, center) {
                        drawRoundRect(
                            color = if (index == 0) leadColor else cardColor.copy(alpha = 0.45f),
                            topLeft = Offset(center.x - cardW / 2f, center.y - cardH / 2f),
                            size = Size(cardW, cardH),
                            cornerRadius = CornerRadius(cardW * 0.14f, cardW * 0.14f),
                        )
                    }
                }
            }
        }
        Text(
            stringResource(arrangementLabelRes(preset)),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun CardsTab(
    seed: Song?,
    recent: List<Song>,
    library: List<Song>,
    selected: List<Song>,
    onToggle: (Song) -> Unit,
) {
    var source by remember { mutableStateOf(if (seed != null) SongSource.CURRENT else SongSource.RECENT) }
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(query, source) {
        if (source != SongSource.SEARCH || query.isBlank()) {
            searchResults = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(400)
        val results = runCatching {
            YtMusicRepository.search(query.trim(), SearchFilter.SONGS).getOrNull()
        }.getOrNull().orEmpty()
        searchResults = results.mapNotNull { result ->
            when (result) {
                is SearchResult.Track -> result.song
                is SearchResult.TopTrack -> result.song
                is SearchResult.Browse -> null
            }
        }
        searching = false
    }

    val songs = remember(source, seed, recent, library, searchResults) {
        when (source) {
            SongSource.CURRENT -> listOfNotNull(seed)
            SongSource.RECENT -> recent
            SongSource.LIBRARY -> library
            SongSource.SEARCH -> searchResults
        }.distinctBy { it.videoId }.take(40)
    }
    val selectedIds = remember(selected) { selected.map { it.videoId }.toSet() }
    val currentOnToggle by rememberUpdatedState(onToggle)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.poster_choose_songs),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.poster_songs_selected, selected.size, POSTER_MAX_SONGS),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip(stringResource(R.string.poster_current), source == SongSource.CURRENT) {
                source = SongSource.CURRENT
            }
            ChoiceChip(stringResource(R.string.poster_recent), source == SongSource.RECENT) {
                source = SongSource.RECENT
            }
            ChoiceChip(stringResource(R.string.library), source == SongSource.LIBRARY) {
                source = SongSource.LIBRARY
            }
            ChoiceChip(stringResource(R.string.poster_search_songs), source == SongSource.SEARCH) {
                source = SongSource.SEARCH
            }
        }
        if (source == SongSource.SEARCH) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.poster_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (searching) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        } else if (songs.isEmpty()) {
            Text(
                stringResource(R.string.poster_no_songs),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        songs.forEach { song ->
            key(song.videoId) {
                PosterSongRow(
                    song = song,
                    isSelected = song.videoId in selectedIds,
                    onToggle = remember(song.videoId) {
                        { currentOnToggle(song) }
                    },
                )
            }
        }
    }
}

/** One pickable song in the cards tab. */
@Composable
internal fun PosterSongRow(
    song: Song,
    isSelected: Boolean,
    onToggle: () -> Unit,
) {
    val glassOn = posterGlassOn()
    val background by animateColorAsState(
        targetValue = if (isSelected) {
            PosterSelectedBackground
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (glassOn) 0.36f else 0.55f)
        },
        animationSpec = tween(220),
        label = "posterSongRowBackground",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .liquidGlassRim(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = remember(song.videoId) { song.artworkAt(ROW_ART_PX) },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(9.dp))
                .artworkPulse(),
        )
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (isSelected) {
                    PosterSelectedForeground
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isSelected) {
                    PosterSelectedForeground.copy(alpha = 0.62f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isSelected) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(PosterSelectedForeground),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = PosterSelectedBackground,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
