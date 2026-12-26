package com.lilybloom.music.ui.poster

import android.content.Context
import kotlinx.coroutines.CoroutineScope

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.components.TopBarContentHeight
import com.lilybloom.music.ui.watermark.WatermarkPreference
import com.lilybloom.music.data.model.POSTER_ART_PX
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

