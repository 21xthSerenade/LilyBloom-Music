package com.lilybloom.music.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lilybloom.music.sharedui.resources.*
import org.jetbrains.compose.resources.stringResource

/** Direct Audio and Video choice on the portrait artwork. */
@Composable
internal fun PortraitVersionPill(
    videoMode: Boolean,
    onSelectVersion: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .playerGlassSurface()
            .background(Color.Black.copy(alpha = 0.42f), RoundedCornerShape(percent = 50))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(percent = 50))
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PortraitVersionOption(
            label = stringResource(Res.string.version_audio),
            selected = !videoMode,
        ) { onSelectVersion(false) }
        Text(
            "|",
            color = Color.White.copy(alpha = 0.6f),
            style = MaterialTheme.typography.labelMedium,
        )
        PortraitVersionOption(
            label = stringResource(Res.string.version_video),
            selected = videoMode,
        ) { onSelectVersion(true) }
    }
}

@Composable
private fun PortraitVersionOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(percent = 50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = Color.White.copy(alpha = if (selected) 1f else 0.65f),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
