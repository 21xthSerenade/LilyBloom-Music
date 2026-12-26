package com.lilybloom.music.ui.poster

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.components.IosAlertPopup
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.components.liquidGlassRim
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.artworkAt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** The card style tab edits one song card at a time. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CardStyleTab(
    songs: List<Song>,
    editingCardId: String?,
    design: State<PosterDesign>,
    cardTransforms: State<Map<String, PosterCardTransform>>,
    importedFontPath: String?,
    onFontChange: (PosterFont, String?) -> Unit,
    onImportedFontDeleted: (String) -> Unit,
    onEditingCardChange: (String) -> Unit,
    onCardTransform: (String, PosterCardTransform) -> Unit,
    onDesignChange: (PosterDesign) -> Unit,
    onCardTransformsChange: (Map<String, PosterCardTransform>) -> Unit,
    onCardTransforms: (Map<String, PosterCardTransform>) -> Unit,
    arrangement: PosterArrangement?,
    onApplyArrangement: (PosterArrangement) -> Unit,
    onResetAllCards: () -> Unit,
) {
    var pickerOpen by remember { mutableStateOf(false) }
    val currentOnApplyArrangement by rememberUpdatedState(onApplyArrangement)
    var bulkApplied by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(bulkApplied) {
        if (bulkApplied != null) {
            delay(1300L)
            bulkApplied = null
        }
    }
    var bulkScope by remember { mutableStateOf(PosterBulkScope.THIS_CARD) }
    var bulkSelectedIds by remember(songs.map { it.videoId }) {
        mutableStateOf<Set<String>>(emptySet())
    }
    val designNow = design.value
    val cardStyle = designNow.cardStyle
    val font = designNow.font
    val transforms = cardTransforms.value
    val editing = songs.firstOrNull { it.videoId == editingCardId } ?: songs.firstOrNull()
    if (editing == null) {
        Text(
            stringResource(R.string.poster_need_song),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val transform = transforms[editing.videoId] ?: PosterCardTransform()
    fun bulkTargets(): List<String> = when (bulkScope) {
        PosterBulkScope.THIS_CARD -> listOf(editing.videoId)
        PosterBulkScope.ALL_CARDS -> songs.map { it.videoId }
        PosterBulkScope.SELECTED_CARDS ->
            songs.map { it.videoId }.filter { it in bulkSelectedIds }
                .ifEmpty { listOf(editing.videoId) }
    }
    fun update(change: (PosterCardTransform) -> PosterCardTransform) {
        val targets = bulkTargets()
        if (targets.size == 1) {
            onCardTransform(
                targets.first(),
                change(transforms[targets.first()] ?: PosterCardTransform()),
            )
        } else {
            onCardTransforms(
                targets.associateWith { id ->
                    change(transforms[id] ?: PosterCardTransform())
                },
            )
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .lightweightLiquidGlass(
                    shape = RoundedCornerShape(16.dp),
                    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    glassAlpha = 0.42f,
                )
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(16.dp),
                )
                .clickable { pickerOpen = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = editing.thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    editing.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    editing.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = stringResource(R.string.poster_select_song_card),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        SectionLabel(stringResource(R.string.poster_arrangement))
        Text(
            stringResource(R.string.poster_arrangement_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(PosterArrangement.entries, key = { it.name }) { preset ->
                ArrangementTile(
                    preset = preset,
                    cardCount = songs.size,
                    selected = arrangement == preset,
                    onClick = remember(preset) {
                        { currentOnApplyArrangement(preset) }
                    },
                )
            }
        }
        SectionLabel(stringResource(R.string.poster_bulk_scope))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(
                label = stringResource(R.string.poster_bulk_this),
                selected = bulkScope == PosterBulkScope.THIS_CARD,
                modifier = Modifier.weight(1f),
            ) { bulkScope = PosterBulkScope.THIS_CARD }
            ChoiceChip(
                label = stringResource(R.string.poster_bulk_all),
                selected = bulkScope == PosterBulkScope.ALL_CARDS,
                modifier = Modifier.weight(1f),
            ) { bulkScope = PosterBulkScope.ALL_CARDS }
            ChoiceChip(
                label = stringResource(R.string.poster_bulk_selected),
                selected = bulkScope == PosterBulkScope.SELECTED_CARDS,
                modifier = Modifier.weight(1f),
            ) {
                bulkScope = PosterBulkScope.SELECTED_CARDS
                if (bulkSelectedIds.isEmpty()) {
                    bulkSelectedIds = setOf(editing.videoId)
                }
            }
        }
        if (bulkScope == PosterBulkScope.SELECTED_CARDS) {
            Text(
                stringResource(R.string.poster_bulk_pick_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(songs, key = { it.videoId }) { song ->
                    val picked = song.videoId in bulkSelectedIds
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (picked) 2.dp else 1.dp,
                                color = if (picked) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                bulkSelectedIds = if (picked) {
                                    bulkSelectedIds - song.videoId
                                } else {
                                    bulkSelectedIds + song.videoId
                                }
                            },
                    ) {
                        AsyncImage(
                            model = song.artworkAt(ROW_ART_PX),
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        if (picked) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(PosterSelectedBackground),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = PosterSelectedForeground,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        ChoicePopupRow(
            title = stringResource(R.string.poster_tab_card_style),
            options = remember { listOf(
                PosterCardStyle.PLAYER to R.string.poster_card_style_player,
                PosterCardStyle.GLASS to R.string.poster_card_style_glass,
                PosterCardStyle.SOLID to R.string.poster_card_style_solid,
                PosterCardStyle.OUTLINE to R.string.poster_card_style_outline,
                PosterCardStyle.MINIMAL to R.string.poster_card_style_minimal,
            ) },
            selected = transform.style ?: cardStyle,
        ) { update { t -> t.copy(style = it) } }
        val cardEffect = transform.resolvedEffect(designNow)
        val cardEffectIntensity = transform.resolvedEffectIntensity(designNow)
        val cardEffectSpeed = transform.resolvedEffectSpeed(designNow)
        ChoicePopupRow(
            title = stringResource(R.string.poster_card_effect),
            options = remember { listOf(
                PosterCardEffect.NONE to R.string.poster_effect_none,
                PosterCardEffect.GLASS_SHINE to R.string.poster_card_effect_glass_shine,
                PosterCardEffect.BUBBLES to R.string.poster_card_effect_bubbles,
                PosterCardEffect.HOLOGRAM to R.string.poster_card_effect_hologram,
                PosterCardEffect.RIM to R.string.poster_card_effect_rim,
                PosterCardEffect.MATTE to R.string.poster_card_effect_matte,
            ) },
            selected = cardEffect,
        ) { update { t -> t.copy(effect = it) } }
        if (cardEffect != PosterCardEffect.NONE) {
            SliderRow(
                label = stringResource(R.string.poster_effect_intensity),
                value = cardEffectIntensity,
                valueRange = 0f..1f,
                neutralValue = 0.7f,
            ) { update { t -> t.copy(effectIntensity = it) } }
            SliderRow(
                label = stringResource(R.string.poster_card_effect_speed),
                value = cardEffectSpeed,
                valueRange = 0f..2f,
                neutralValue = 1f,
            ) { update { t -> t.copy(effectSpeed = it) } }
        }
        PosterFontRow(
            font = font,
            importedFontPath = importedFontPath,
            sample = editing.title,
            onFontChange = onFontChange,
            onImportedFontDeleted = onImportedFontDeleted,
        )
        SliderRow(
            label = stringResource(R.string.poster_card_offset_x),
            value = transform.offsetX,
            valueRange = -0.65f..0.65f,
        ) { value -> update { it.copy(offsetX = value) } }
        SliderRow(
            label = stringResource(R.string.poster_card_offset_y),
            value = transform.offsetY,
            valueRange = -0.65f..0.65f,
        ) { value -> update { it.copy(offsetY = value) } }
        SliderRow(
            label = stringResource(R.string.poster_size),
            value = transform.scale,
            valueRange = 0.45f..2.2f,
            neutralValue = 1f,
        ) { value -> update { it.copy(scale = value) } }
        SliderRow(
            label = stringResource(R.string.poster_card_angle),
            value = transform.rotation,
            valueRange = -60f..60f,
        ) { value -> update { it.copy(rotation = value) } }
        SliderRow(
            label = stringResource(R.string.poster_card_angle_3d),
            value = transform.tilt3d,
            valueRange = -45f..45f,
        ) { value -> update { it.copy(tilt3d = value) } }
        SectionLabel(stringResource(R.string.poster_card_layer))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(
                label = stringResource(R.string.poster_card_behind_photo),
                selected = transform.frontOfPhoto == false,
                modifier = Modifier.weight(1f),
            ) { update { it.copy(frontOfPhoto = false) } }
            ChoiceChip(
                label = stringResource(R.string.poster_card_front_photo),
                selected = transform.frontOfPhoto == true,
                modifier = Modifier.weight(1f),
            ) { update { it.copy(frontOfPhoto = true) } }
        }
        SectionLabel(stringResource(R.string.poster_bulk_apply))
        if (songs.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(songs, key = { it.videoId }) { song ->
                    val picked = song.videoId in bulkSelectedIds
                    ChoiceChip(
                        label = song.title.take(18),
                        selected = picked,
                    ) {
                        bulkSelectedIds = if (picked) {
                            bulkSelectedIds - song.videoId
                        } else {
                            bulkSelectedIds + song.videoId
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip(
                icon = Icons.Rounded.Check,
                label = stringResource(R.string.poster_bulk_apply_all),
                modifier = Modifier.weight(1f),
                success = bulkApplied == "all",
            ) {
                bulkApplied = "all"
                onDesignChange(
                    applyCardLookToAll(
                        designNow,
                        transform.resolvedStyle(designNow),
                        cardEffect,
                        cardEffectIntensity,
                        cardEffectSpeed,
                    ),
                )
            }
            ActionChip(
                icon = Icons.Rounded.Check,
                label = stringResource(R.string.poster_bulk_apply_selected),
                modifier = Modifier.weight(1f),
                enabled = bulkSelectedIds.isNotEmpty(),
                success = bulkApplied == "selected",
            ) {
                bulkApplied = "selected"
                onCardTransformsChange(
                    applyCardLookToCards(
                        transforms,
                        bulkSelectedIds,
                        transform.resolvedStyle(designNow),
                        cardEffect,
                        cardEffectIntensity,
                        cardEffectSpeed,
                    ),
                )
            }
        }
        if (transform.style != null || transform.effect != null ||
            transform.effectIntensity != null || transform.effectSpeed != null
        ) {
            ActionChip(
                icon = Icons.Rounded.RestartAlt,
                label = stringResource(R.string.poster_card_follow_shared),
                modifier = Modifier.fillMaxWidth(),
            ) {
                onCardTransformsChange(
                    clearCardLookOverrides(transforms, listOf(editing.videoId)),
                )
            }
        }
        ActionChip(
            icon = Icons.Rounded.RestartAlt,
            label = stringResource(R.string.poster_card_reset),
            modifier = Modifier.fillMaxWidth(),
        ) {
            update { PosterCardTransform() }
        }
        ActionChip(
            icon = Icons.Rounded.RestartAlt,
            label = stringResource(R.string.poster_reset_cards),
            modifier = Modifier.fillMaxWidth(),
            onClick = onResetAllCards,
        )
    }

    if (pickerOpen) {
        IosAlertPopup(onDismiss = { pickerOpen = false }, widthFraction = 0.86f) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.poster_select_song_card),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                )
                songs.forEach { song ->
                    val isEditing = song.videoId == editing.videoId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isEditing) {
                                    PosterSelectedBackground
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                            )
                            .liquidGlassRim(RoundedCornerShape(14.dp))
                            .clickable {
                                onEditingCardChange(song.videoId)
                                pickerOpen = false
                            }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AsyncImage(
                            model = song.artworkAt(ROW_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                song.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isEditing) {
                                    PosterSelectedForeground
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                            Text(
                                song.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isEditing) {
                                    PosterSelectedForeground.copy(alpha = 0.62f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                        }
                        if (isEditing) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = PosterSelectedForeground,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
