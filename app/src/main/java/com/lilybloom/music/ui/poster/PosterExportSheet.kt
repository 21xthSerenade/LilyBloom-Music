package com.lilybloom.music.ui.poster

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import android.content.Context
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PosterExportSheet(
    context: Context,
    ratio: PosterRatio,
    recent: List<Song>,
    library: List<Song>,
    selected: List<Song>,
    audioPreview: PosterAudioPreview,
    previewPositionState: MutableFloatState,
    exportProgressState: MutableIntState,
    runExportAction: (ExportAction) -> Unit,
    exportSheetOpenState: MutableState<Boolean>,
    exportKindState: MutableState<PosterExportKind>,
    durationSecondsState: MutableIntState,
    silentState: MutableState<Boolean>,
    audioSongState: MutableState<Song?>,
    previewingAudioState: MutableState<Boolean>,
    audioStartSecondsState: MutableFloatState,
    shortSideState: MutableIntState,
    frameRateState: MutableIntState,
    exportingState: MutableState<Boolean>,
) {
    var exportSheetOpen by exportSheetOpenState
    var exportKind by exportKindState
    var durationSeconds by durationSecondsState
    var silent by silentState
    var audioSong by audioSongState
    var previewingAudio by previewingAudioState
    var audioStartSeconds by audioStartSecondsState
    var shortSide by shortSideState
    var frameRate by frameRateState
    var exporting by exportingState
    var previewPositionSeconds by previewPositionState
    fun runExport(action: ExportAction) = runExportAction(action)
    if (exportSheetOpen) {
        // The elegant sheet: rounded top, the app's own surface, every
        // export choice (format, quality, duration, sound) and the save
        // and share actions, wired to the same export as before.
        ModalBottomSheet(
            onDismissRequest = { exportSheetOpen = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface.copy(
                alpha = if (posterGlassOn()) 0.86f else 1f,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
            ) {
            ExportSection(
                ratio = ratio,
                kind = exportKind,
                onKindChange = { exportKind = it },
                durationSeconds = durationSeconds,
                onDurationChange = { durationSeconds = it },
                silent = silent,
                onSilentChange = { silent = it },
                audioSong = audioSong,
                onAudioSongChange = { audioSong = it },
                selectedSongs = selected,
                recent = recent,
                library = library,
                previewingAudio = previewingAudio,
                onToggleAudioPreview = {
                    if (previewingAudio) {
                        audioPreview.stop()
                        previewingAudio = false
                        previewPositionSeconds = audioStartSeconds
                    } else {
                        val song = audioSong ?: selected.firstOrNull()
                        val started = song != null && audioPreview.play(
                            song = song,
                            startMs = (audioStartSeconds * 1000).toLong(),
                            durationMs = durationSeconds * 1000L,
                        )
                        if (started) {
                            previewPositionSeconds = audioStartSeconds
                            previewingAudio = true
                        } else {
                            Toast.makeText(
                                context,
                                R.string.poster_audio_unavailable,
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                },
                audioStartSeconds = audioStartSeconds,
                onAudioStartChange = { audioStartSeconds = it },
                previewPositionSeconds = previewPositionState,
                onAudioSeek = { targetSeconds ->
                    audioStartSeconds = targetSeconds
                    previewPositionSeconds = targetSeconds
                    val song = audioSong ?: selected.firstOrNull()
                    val started = song != null && audioPreview.play(
                        song = song,
                        startMs = (targetSeconds * 1000).toLong(),
                        durationMs = durationSeconds * 1000L,
                    )
                    if (!started) {
                        previewingAudio = false
                        Toast.makeText(
                            context,
                            R.string.poster_audio_unavailable,
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                },
                shortSide = shortSide,
                onShortSideChange = { shortSide = it },
                frameRate = frameRate,
                onFrameRateChange = { frameRate = it },
                exporting = exporting,
                exportProgress = exportProgressState,
                onExport = ::runExport,
            )
            }
        }
    }
}
