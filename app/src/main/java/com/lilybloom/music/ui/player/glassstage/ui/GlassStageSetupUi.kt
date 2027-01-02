package com.lilybloom.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

/** Glass Stage's own artwork cache namespace; never the player's key. */

@Composable
internal fun GlassStageDisplaySheet(
    song: Song,
    selectedMode: GlassStageMode,
    onUpright: () -> Unit,
    onClassic: () -> Unit,
    onGlassStage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ink = glassStageSheetInk()
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                onClickLabel = stringResource(R.string.close),
                onClick = onDismiss,
            )
            .statusBarsPadding().navigationBarsPadding().padding(16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.fillMaxWidth().widthIn(max = 720.dp)
                .glassStageSheet(RoundedCornerShape(30.dp))
                // Consume sheet taps; they must not reach onDismiss.
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.glass_stage_player_display),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, color = ink,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                GlassStageDisplayOption(
                    song, stringResource(R.string.glass_stage_upright), selected = selectedMode == GlassStageMode.Portrait,
                    landscape = false, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onUpright,
                )
                GlassStageDisplayOption(
                    song, stringResource(R.string.glass_stage_classic), selected = selectedMode == GlassStageMode.Classic,
                    landscape = true, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onClassic,
                )
                GlassStageDisplayOption(
                    song, stringResource(R.string.glass_stage_name), selected = selectedMode == GlassStageMode.GlassStage,
                    landscape = true, ink = ink, modifier = Modifier.weight(1f),
                    onClick = onGlassStage,
                )
            }
        }
    }
}

@Composable
internal fun GlassStageSetup(
    source: GlassStageSource,
    depth: Boolean,
    motion3d: Boolean,
    photo: GlassStagePhoto,
    onApply: (GlassStageSource, Boolean, Boolean, Boolean) -> Unit,
    onSkipDepth: () -> Unit,
    depthModelReady: Boolean,
    onDownloadModel: () -> Unit,
    onPickPhoto: () -> Unit,
    onPickVideo: () -> Unit,
    onEditFraming: () -> Unit,
    onRemovePhoto: () -> Unit,
    onRemoveVideo: () -> Unit,
    onCancel: () -> Unit,
) {
    val ink = glassStageSheetInk()
    var pendingSource by remember(source) {
        mutableStateOf(if (source == GlassStageSource.Video) GlassStageSource.Cover else source)
    }
    var pendingDepth by remember(depth) { mutableStateOf(depth) }
    var pendingMotion by remember(motion3d) { mutableStateOf(motion3d) }
    var pendingCalibrate by remember { mutableStateOf(false) }
    val consumeOverscroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = available
            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity = available
        }
    }
    var dragDown by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .nestedScroll(consumeOverscroll)
            .statusBarsPadding().navigationBarsPadding().padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 580.dp).fillMaxWidth(0.82f)
                .glassStageSheet(RoundedCornerShape(28.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().pointerInput(onCancel) {
                    detectVerticalDragGestures(
                        onDragEnd = { dragDown = 0f },
                        onDragCancel = { dragDown = 0f },
                    ) { _, amount ->
                        dragDown += amount
                        if (dragDown > 90f) {
                            dragDown = 0f
                            onCancel()
                        }
                    }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onCancel) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.close), tint = ink)
                }
                Text(
                    stringResource(R.string.glass_stage_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold, color = ink,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    onApply(pendingSource, pendingDepth, pendingMotion, pendingCalibrate)
                }) {
                    Icon(Icons.Rounded.Check, stringResource(R.string.done), tint = ink)
                }
            }
            Row(
                Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = 430.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(50))
                    .background(ink.copy(alpha = 0.08f)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GlassStageSegment(
                    stringResource(R.string.glass_stage_cover),
                    pendingSource == GlassStageSource.Cover, ink, Modifier.weight(1f),
                ) { pendingSource = GlassStageSource.Cover }
                GlassStageSegment(
                    stringResource(R.string.glass_stage_own_photo),
                    pendingSource == GlassStageSource.Photo, ink, Modifier.weight(1f),
                ) { pendingSource = GlassStageSource.Photo }
            }
            Row(
                Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = 450.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (pendingSource == GlassStageSource.Video) {
                    GlassStageSetupButton(
                        stringResource(R.string.glass_stage_change_video),
                        ink, filled = true, enabled = true,
                        modifier = Modifier.weight(1.15f),
                        onClick = onPickVideo,
                    )
                    GlassStageSetupButton(
                        stringResource(R.string.glass_stage_remove_video),
                        ink, filled = false, enabled = photo.videoPath != null,
                        modifier = Modifier.weight(1f),
                        onClick = onRemoveVideo,
                    )
                    GlassStageSetupButton(
                        stringResource(R.string.glass_stage_edit_framing),
                        ink, filled = false, enabled = false,
                        modifier = Modifier.weight(1.15f),
                        onClick = {},
                    )
                } else if (pendingSource == GlassStageSource.Photo) {
                    GlassStageSetupButton(
                        stringResource(R.string.glass_stage_change_photo),
                        ink, filled = true, enabled = true,
                        modifier = Modifier.weight(1.15f),
                        onClick = {
                            pendingSource = GlassStageSource.Photo
                            onPickPhoto()
                        },
                    )
                    GlassStageSetupButton(
                        stringResource(R.string.glass_stage_remove_photo),
                        ink, filled = false, enabled = photo.bitmap != null,
                        modifier = Modifier.weight(1f),
                        onClick = onRemovePhoto,
                    )
                    GlassStageSetupButton(
                        stringResource(R.string.glass_stage_edit_framing),
                        ink, filled = false, enabled = photo.bitmap != null,
                        modifier = Modifier.weight(1.15f),
                        onClick = onEditFraming,
                    )
                }
            }
            if (pendingSource == GlassStageSource.Cover) {
                Text(
                    stringResource(R.string.glass_stage_cover_note),
                    color = ink.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (photo.processing) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(
                            R.string.glass_stage_separating_subject,
                            (photo.progress * 100).roundToInt(),
                        ),
                        color = ink, style = MaterialTheme.typography.bodyMedium,
                    )
                    LinearProgressIndicator(
                        progress = { photo.progress },
                        modifier = Modifier.weight(1f),
                        color = ink,
                        trackColor = ink.copy(alpha = 0.18f),
                    )
                    Text(
                        stringResource(R.string.glass_stage_skip),
                        color = ink, style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.clickable(onClick = onSkipDepth)
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(Modifier.weight(1f)) {
                    if (pendingSource == GlassStageSource.Photo) GlassStageToggleRow(
                        stringResource(R.string.glass_stage_depth_effect),
                        pendingDepth, ink,
                    ) { pendingDepth = it }
                }
                Box(Modifier.weight(1f)) {
                    // Without models the photo still moves as one
                    // gyro window, so 3D stays available.
                    GlassStageToggleRow(
                        stringResource(R.string.glass_stage_motion_3d),
                        pendingMotion, ink,
                        enabled = glassStageMotionEnabled(
                            motion3d = true,
                            photoSource =
                                pendingSource == GlassStageSource.Photo,
                            modelReady = depthModelReady,
                            hasCutout = photo.cutout?.background != null,
                        ),
                    ) { pendingMotion = it }
                }
            }
            if (!depthModelReady && pendingSource == GlassStageSource.Photo) {
                GlassStageSetupButton(
                    stringResource(R.string.glass_stage_download_model),
                    ink, filled = false, enabled = !photo.modelDownloading,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                        .widthIn(max = 220.dp).fillMaxWidth(),
                    onClick = onDownloadModel,
                )
            }
            val videoBackground by
                AppSettings.glassStageVideoBackground.collectAsStateWithLifecycle()
            GlassStageToggleRow(
                stringResource(R.string.glass_stage_video_background),
                videoBackground, ink,
            ) { AppSettings.setGlassStageVideoBackground(it) }
            val liquidPanels by
                AppSettings.glassStageLiquidPanels.collectAsStateWithLifecycle()
            GlassStageToggleRow(
                stringResource(R.string.glass_stage_liquid_panels),
                liquidPanels, ink,
            ) { AppSettings.setGlassStageLiquidPanels(it) }
            GlassStageSetupButton(
                stringResource(
                    if (pendingCalibrate) R.string.glass_stage_gyro_calibrated
                    else R.string.glass_stage_calibrate_gyro,
                ),
                ink, filled = pendingCalibrate, enabled = pendingMotion,
                modifier = Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = 220.dp).fillMaxWidth(),
                onClick = { pendingCalibrate = true },
            )
        }
    }
}

@Composable
internal fun GlassStageSetupButton(
    label: String,
    ink: Color,
    filled: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.height(48.dp)
            .clip(RoundedCornerShape(50))
            .then(
                if (filled) Modifier.background(ink.copy(alpha = if (enabled) 1f else 0.35f))
                else Modifier.border(
                    1.dp, ink.copy(alpha = if (enabled) 0.35f else 0.15f),
                    RoundedCornerShape(50),
                ),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = when {
                filled && ink == Color.White -> Color.Black
                filled -> MaterialTheme.colorScheme.surface
                else -> ink.copy(alpha = if (enabled) 1f else 0.4f)
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

