package com.lilybloom.music.ui.poster

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidGlassRim
import com.lilybloom.music.ui.components.StudioPillTab
import com.lilybloom.music.ui.components.StudioPillTabs
import com.lilybloom.music.ui.components.floatingBarInsets
import com.lilybloom.music.ui.watermark.WatermarkPosition
import com.lilybloom.music.ui.watermark.WatermarkPreference
import java.io.File
import kotlinx.coroutines.launch
import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState

@Composable
internal fun PosterControlsContent(
    context: Context,
    seed: Song?,
    recent: List<Song>,
    library: List<Song>,
    tab: PosterTab,
    selectedIds: List<String>,
    shrinkReserveDp: Float,
    ratioState: MutableState<PosterRatio>,
    designState: MutableState<PosterDesign>,
    cardTransformsState: MutableState<Map<String, PosterCardTransform>>,
    personSizeState: MutableFloatState,
    personShiftState: MutableFloatState,
    splitPhotoScaleState: MutableFloatState,
    splitPhotoOffsetXState: MutableFloatState,
    splitPhotoOffsetYState: MutableFloatState,
    activeCardIdState: MutableState<String?>,
    selectedState: MutableState<List<Song>>,
    importedFontPathState: MutableState<String?>,
    arrangementState: MutableState<PosterArrangement?>,
    photoUriState: MutableState<Uri?>,
    photoState: MutableState<Bitmap?>,
    personState: MutableState<Bitmap?>,
    cutoutOnState: MutableState<Boolean>,
    splitLayersState: MutableState<Boolean>,
    subjectBoundsState: MutableState<PosterSubjectBounds?>,
    cuttingState: MutableState<Boolean>,
    cutoutFailedState: MutableState<Boolean>,
    enhanceState: MutableState<PosterEnhance>,
    splitTransformSeededState: MutableState<Boolean>,
    watermarkPositionState: MutableState<WatermarkPosition>,
    backgroundPhotoState: MutableState<Bitmap?>,
    editingCardIdState: MutableState<String?>,
    videoUriState: MutableState<Uri?>,
    videoInfoState: MutableState<PosterVideoInfo?>,
    mediaTokenState: MutableIntState,
    photoPicker: ActivityResultLauncher<PickVisualMediaRequest>,
    videoPicker: ActivityResultLauncher<PickVisualMediaRequest>,
    backgroundPhotoPicker: ActivityResultLauncher<PickVisualMediaRequest>,
    resetSplitPhotoTransform: () -> Unit,
    animateCardTransforms: (Map<String, PosterCardTransform>) -> Unit,
) {
    var ratio by ratioState
    var design by designState
    var cardTransforms by cardTransformsState
    var personSize by personSizeState
    var personShift by personShiftState
    var splitPhotoScale by splitPhotoScaleState
    var splitPhotoOffsetX by splitPhotoOffsetXState
    var splitPhotoOffsetY by splitPhotoOffsetYState
    var activeCardId by activeCardIdState
    var selected by selectedState
    var importedFontPath by importedFontPathState
    var arrangement by arrangementState
    var photoUri by photoUriState
    var photo by photoState
    var person by personState
    var cutoutOn by cutoutOnState
    var splitLayers by splitLayersState
    var subjectBounds by subjectBoundsState
    var cutting by cuttingState
    var cutoutFailed by cutoutFailedState
    var enhance by enhanceState
    var splitTransformSeeded by splitTransformSeededState
    var watermarkPosition by watermarkPositionState
    var backgroundPhoto by backgroundPhotoState
    var editingCardId by editingCardIdState
    var videoUri by videoUriState
    var videoInfo by videoInfoState
    var mediaToken by mediaTokenState
    Spacer(Modifier.height(12.dp))
    Text(
        stringResource(R.string.poster_drag_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterRatio.entries.forEach { option ->
            ChoiceChip(
                label = option.label,
                selected = ratio == option,
                modifier = Modifier.weight(1f),
            ) { ratio = option }
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .lightweightLiquidGlass(
                    shape = CircleShape,
                    fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
                    glassAlpha = 0.50f,
                )
                .clickable {
                    design = PosterDesign.random().copy(
                        customColor = design.customColor,
                        customGradient = design.customGradient,
                        backgroundBlur = design.backgroundBlur,
                        backgroundBrightness = design.backgroundBrightness,
                        customGradientAngle = design.customGradientAngle,
                        effectIntensity = design.effectIntensity,
                        cardEffect = design.cardEffect,
                        cardEffectIntensity = design.cardEffectIntensity,
                        cardEffectSpeed = design.cardEffectSpeed,
                        subjectBlend = design.subjectBlend,
                        subjectBlendAmount = design.subjectBlendAmount,
                        font = design.font,
                    )
                    animateCardTransforms(
                        resetPosterPlacementKeepingLayer(cardTransforms),
                    )
                    arrangement = null
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Shuffle,
                contentDescription = stringResource(R.string.poster_randomize),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }

    when (tab) {
        PosterTab.PHOTO -> PhotoTab(
            hasPhoto = photoUri != null,
            hasVideo = videoUri != null,
            cutoutOn = cutoutOn,
            splitLayers = splitLayers,
            cutoutAvailable = person != null,
            cutoutFailed = cutoutFailed,
            cutting = cutting,
            enhance = enhance,
            personSize = personSizeState,
            personShift = personShiftState,
            splitPhotoScale = splitPhotoScaleState,
            splitPhotoOffsetX = splitPhotoOffsetXState,
            splitPhotoOffsetY = splitPhotoOffsetYState,
            onChangePhoto = {
                photoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onChooseVideo = {
                videoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                )
            },
            onRemoveMedia = {
                mediaToken++
                photoUri = null
                photo = null
                person = null
                subjectBounds = null
                splitLayers = false
                cutoutOn = false
                cutting = false
                personSize = 1f
                personShift = 0f
                resetSplitPhotoTransform()
                videoUri = null
                videoInfo = null
                cutoutFailed = false
            },
            onCutoutChange = { wanted ->
                if (wanted) splitLayers = false
                cutoutOn = wanted && person != null
            },
            onSplitLayersChange = { wanted ->
                splitLayers = wanted && person != null && subjectBounds != null
                cutoutOn = !splitLayers && person != null
                if (splitLayers && !splitTransformSeeded) {
                    val seededScale = personSize.coerceIn(1f, SPLIT_PHOTO_MAX_SCALE)
                    splitPhotoScale = seededScale
                    splitPhotoOffsetX = photo?.let { held ->
                        val frameWidth = ratio.widthRatio.toFloat()
                        val frameHeight = ratio.heightRatio.toFloat()
                        val resting = posterCoverFrame(
                            frameWidth, frameHeight,
                            held.width, held.height, seededScale,
                        )
                        val shifted = posterCoverFrame(
                            frameWidth, frameHeight,
                            held.width, held.height, seededScale, personShift,
                        )
                        ((shifted[0] - resting[0]) / frameWidth).coerceIn(
                            -SPLIT_PHOTO_MAX_OFFSET, SPLIT_PHOTO_MAX_OFFSET,
                        )
                    } ?: 0f
                    splitPhotoOffsetY = 0f
                    splitTransformSeeded = true
                }
            },
            onRestoreBackground = { cutoutOn = false },
            design = designState,
            onDesignChange = remember { { design = it } },
            onEnhanceChange = { enhance = it },
            onPersonSizeChange = { personSize = it },
            onPersonShiftChange = { personShift = it },
            onSplitPhotoChange = { offsetX, offsetY, scale ->
                splitPhotoOffsetX = offsetX
                splitPhotoOffsetY = offsetY
                splitPhotoScale = scale
            },
        )
        PosterTab.CARDS -> CardsTab(
            seed = seed,
            recent = recent,
            library = library,
            selected = selected,
            onToggle = { song ->
                selected = when {
                    selected.any { it.videoId == song.videoId } -> {
                        cardTransforms = cardTransforms - song.videoId
                        selected.filterNot { it.videoId == song.videoId }
                    }
                    selected.size >= POSTER_MAX_SONGS -> {
                        Toast.makeText(
                            context, R.string.poster_max_songs, Toast.LENGTH_SHORT,
                        ).show()
                        selected
                    }
                    else -> {
                        cardTransforms = cardTransforms - song.videoId
                        selected + song
                    }
                }
            },
        )
        PosterTab.CARD_STYLE -> CardStyleTab(
            songs = selected,
            editingCardId = editingCardId,
            design = designState,
            cardTransforms = cardTransformsState,
            importedFontPath = importedFontPath,
            onFontChange = { picked, path ->
                design = design.copy(font = picked)
                if (picked == PosterFont.IMPORTED && path != null) {
                    importedFontPath = path
                    selectImportedFont(context, File(path))
                }
            },
            onImportedFontDeleted = { deletedPath ->
                if (importedFontPath == deletedPath) {
                    importedFontPath = null
                    selectImportedFont(context, null)
                    if (design.font == PosterFont.IMPORTED) {
                        design = design.copy(font = PosterFont.APP)
                    }
                }
            },
            onEditingCardChange = { editingCardId = it; activeCardId = it },
            onCardTransform = { videoId, transform ->
                cardTransforms = cardTransforms + (videoId to transform)
            },
            onDesignChange = { design = it },
            onCardTransformsChange = { cardTransforms = it },
            onCardTransforms = { updates ->
                cardTransforms = cardTransforms + updates
            },
            arrangement = arrangement,
            onApplyArrangement = { picked ->
                arrangement = picked
                design = design.copy(scatter = 0f)
                val wide = ratio.widthRatio > ratio.heightRatio * 1.05f
                val personInFront = !splitLayers && cutoutOn && person != null && videoUri == null
                val hasBackdrop = photo != null || backgroundPhoto != null ||
                    videoInfo?.frame != null
                animateCardTransforms(picked.applyTo(
                    songIds = selectedIds,
                    existing = cardTransforms,
                    ratio = ratio,
                    anchorX = if (wide && personInFront) 0.40f else 0.50f,
                    anchorY = when {
                        wide -> 0.50f
                        personInFront || hasBackdrop -> 0.40f
                        else -> 0.47f
                    },
                    seed = System.currentTimeMillis(),
                ))
            },
            onResetAllCards = {
                animateCardTransforms(emptyMap())
                arrangement = null
            },
        )
        PosterTab.BACKGROUND -> BackgroundTab(
            designState = designState,
            hasBackgroundPhoto = backgroundPhoto != null,
            onDesignChange = remember { { design = it } },
            onPickBackgroundPhoto = remember {
                {
                    backgroundPhotoPicker.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly,
                        ),
                    )
                }
            },
            onRemoveBackgroundPhoto = remember { { backgroundPhoto = null } },
        )
        PosterTab.EFFECTS -> EffectsTab(
            design = designState,
            onDesignChange = remember { { design = it } },
            watermarkPosition = watermarkPosition,
            onWatermarkPositionChange = { picked ->
                watermarkPosition = picked
                WatermarkPreference.write(context, picked)
            },
        )
    }

    Spacer(Modifier.height((120f + shrinkReserveDp).dp))
}

@Composable
internal fun BoxScope.PosterScreenChrome(
    contentPadding: PaddingValues,
    tabState: MutableState<PosterTab>,
    exportSheetOpenState: MutableState<Boolean>,
) {
    var tab by tabState
    var exportSheetOpen by exportSheetOpenState
    // The check at the top right, level with the back button: it
    // opens the export sheet, the studio's one finishing action.
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(end = 18.dp)
            .size(44.dp)
            .shadow(10.dp, CircleShape, clip = false)
            .clip(CircleShape)
            .background(PosterSelectedBackground)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape,
            )
            .liquidGlassRim(CircleShape)
            .clickable { exportSheetOpen = true },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Check,
            contentDescription = stringResource(R.string.poster_export_options),
            tint = PosterSelectedForeground,
            modifier = Modifier.size(24.dp),
        )
    }
    val pillFloorTopUp = (
        floatingBarInsets.asPaddingValues().calculateBottomPadding() -
            contentPadding.calculateBottomPadding()
        ).coerceAtLeast(0.dp)
    StudioPillTabs(
        tabs = listOf(
            StudioPillTab(
                PosterTab.PHOTO,
                stringResource(R.string.poster_pill_photo),
                Icons.Rounded.PhotoLibrary,
            ),
            StudioPillTab(
                PosterTab.CARDS,
                stringResource(R.string.poster_pill_songs),
                Icons.Rounded.MusicNote,
            ),
            StudioPillTab(
                PosterTab.CARD_STYLE,
                stringResource(R.string.poster_pill_cards),
                Icons.Rounded.Style,
            ),
            StudioPillTab(
                PosterTab.BACKGROUND,
                stringResource(R.string.poster_pill_backdrop),
                Icons.Rounded.Wallpaper,
            ),
            StudioPillTab(
                PosterTab.EFFECTS,
                stringResource(R.string.poster_pill_effects),
                Icons.Rounded.AutoAwesome,
            ),
        ),
        selected = tab,
        onSelect = { tab = it },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 19.dp)
            .padding(bottom = 10.dp + pillFloorTopUp),
    )
}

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

