package com.lilybloom.music.ui.poster

import android.content.Context
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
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

internal class PosterMediaPickers(
    val photo: ManagedActivityResultLauncher<PickVisualMediaRequest, Uri?>,
    val video: ManagedActivityResultLauncher<PickVisualMediaRequest, Uri?>,
    val background: ManagedActivityResultLauncher<PickVisualMediaRequest, Uri?>,
)

@Composable
internal fun rememberPosterMediaPickers(
    context: Context,
    scope: CoroutineScope,
    videoUriState: MutableState<Uri?>,
    videoInfoState: MutableState<PosterVideoInfo?>,
    photoUriState: MutableState<Uri?>,
    cutoutOnState: MutableState<Boolean>,
    splitLayersState: MutableState<Boolean>,
    subjectBoundsState: MutableState<PosterSubjectBounds?>,
    personState: MutableState<Bitmap?>,
    personSizeState: MutableFloatState,
    personShiftState: MutableFloatState,
    cutoutFailedState: MutableState<Boolean>,
    cuttingState: MutableState<Boolean>,
    photoState: MutableState<Bitmap?>,
    backgroundPhotoState: MutableState<Bitmap?>,
    designState: MutableState<PosterDesign>,
    resetSplitPhotoTransform: () -> Unit,
): PosterMediaPickers {
    var videoUri by videoUriState
    var videoInfo by videoInfoState
    var photoUri by photoUriState
    var cutoutOn by cutoutOnState
    var splitLayers by splitLayersState
    var subjectBounds by subjectBoundsState
    var person by personState
    var personSize by personSizeState
    var personShift by personShiftState
    var cutoutFailed by cutoutFailedState
    var cutting by cuttingState
    var photo by photoState
    var backgroundPhoto by backgroundPhotoState
    var design by designState

    val mediaTokenState = remember { mutableIntStateOf(0) }
    var mediaToken by mediaTokenState
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val token = ++mediaToken
        videoUri = null
        videoInfo = null
        photoUri = uri
        cutoutOn = false
        splitLayers = false
        subjectBounds = null
        person = null
        personSize = 1f
        personShift = 0f
        resetSplitPhotoTransform()
        cutoutFailed = false
        cutting = true
        scope.launch {
            val loaded = loadPosterPhoto(context, uri)
            if (token != mediaToken) return@launch
            photo = loaded
            if (loaded == null) {
                cutting = false
                cutoutFailed = true
                return@launch
            }
            val cut = cutOutPerson(loaded)
            if (token != mediaToken) return@launch
            person = cut?.person
            subjectBounds = cut?.bounds
            cutoutOn = cut != null
            cutoutFailed = cut == null
            cutting = false
        }
    }
    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val token = ++mediaToken
        photoUri = null
        photo = null
        person = null
        subjectBounds = null
        splitLayers = false
        cutoutOn = false
        resetSplitPhotoTransform()
        cutting = false
        cutoutFailed = false
        videoUri = uri
        scope.launch {
            val info = loadPosterVideo(context, uri)
            if (token == mediaToken) videoInfo = info
        }
    }

    var backgroundToken by remember { mutableIntStateOf(0) }
    val backgroundPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val token = ++backgroundToken
        scope.launch {
            val loaded = loadPosterPhoto(context, uri, MAX_BACKGROUND_PHOTO_SIDE)
            if (token != backgroundToken) return@launch
            if (loaded != null) {
                backgroundPhoto = loaded
                design = design.copy(background = PosterBackground.PHOTO)
            }
        }
    }

    return PosterMediaPickers(photoPicker, videoPicker, backgroundPhotoPicker)
}

