package com.lilybloom.music.ui.poster

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R

@Composable
internal fun PosterExportKindGrid(
    kind: PosterExportKind,
    onKindChange: (PosterExportKind) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    // The export format as an even 2x2 grid: image, motion photo,
    // GIF, video, every cell the same width whatever its label.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ChoiceChip(
            label = stringResource(R.string.poster_export_image),
            selected = kind == PosterExportKind.IMAGE,
            modifier = Modifier.weight(1f),
        ) { onKindChange(PosterExportKind.IMAGE) }
        ChoiceChip(
            label = stringResource(R.string.poster_export_motion_photo),
            selected = kind == PosterExportKind.MOTION,
            modifier = Modifier.weight(1f),
        ) { onKindChange(PosterExportKind.MOTION) }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ChoiceChip(
            label = stringResource(R.string.poster_export_gif),
            selected = kind == PosterExportKind.GIF,
            modifier = Modifier.weight(1f),
        ) { onKindChange(PosterExportKind.GIF) }
        ChoiceChip(
            label = stringResource(R.string.poster_export_video),
            selected = kind == PosterExportKind.VIDEO,
            modifier = Modifier.weight(1f),
        ) { onKindChange(PosterExportKind.VIDEO) }
    }
    if (kind == PosterExportKind.MOTION) {
        Text(
            stringResource(R.string.poster_export_motion_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    }
}

