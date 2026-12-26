package com.lilybloom.music.ui.poster

import android.content.Context
import kotlinx.coroutines.CoroutineScope

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.POSTER_ART_PX
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

@Composable
internal fun PosterArtworkPrefetchEffect(
    selectedIds: List<String>,
    selected: List<Song>,
    scope: CoroutineScope,
    context: Context,
    publishArtwork: () -> Unit,
    prefetchArtwork: (List<Song>) -> List<Job>,
    neighbourSongs: () -> List<Song>,
) {
    LaunchedEffect(selectedIds) {
        publishArtwork()
        val pickedJobs = prefetchArtwork(selected)
        if (pickedJobs.isNotEmpty()) {
            scope.launch {
                pickedJobs.joinAll()
                neighbourSongs().chunked(2).forEach { pair ->
                    pair.map { neighbour ->
                        scope.launch {
                            loadPosterArtwork(
                                context, listOf(neighbour), POSTER_ART_PX,
                            )
                        }
                    }.joinAll()
                }
            }
        }
    }
}

