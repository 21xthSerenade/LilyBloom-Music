package com.lilybloom.music.ui.tv.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.tv.theme.TvGlass
import com.lilybloom.music.ui.tv.theme.TvType

@Composable
fun TvTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    leading: (@Composable () -> Unit)? = null,
) {
    val focused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = modifier
            .height(29.dp)
            .tvLift(interactionSource, CircleShape, focusedScale = 1f, elevation = 0.dp)
            .tvPlatter(interactionSource, resting = if (selected) TvGlass.FillSelected else Color.Transparent)
            .tvClick(interactionSource, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        leading?.invoke()
        Text(
            text = label,
            style = TvType.Tab,
            color = when {
                focused -> TvGlass.OnPlatter
                selected -> TvGlass.TextPrimary
                else -> TvGlass.TextPrimary.copy(alpha = 0.66f)
            },
            maxLines = 1,
        )
    }
}

/** A round icon segment, for Search and Settings at the end of the tab bar. */
@Composable
fun TvTabIcon(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val focused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .size(29.dp)
            .tvLift(interactionSource, CircleShape, focusedScale = 1f, elevation = 0.dp)
            .tvPlatter(interactionSource, resting = if (selected) TvGlass.FillSelected else Color.Transparent)
            .tvClick(interactionSource, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = when {
                focused -> TvGlass.OnPlatter
                selected -> TvGlass.TextPrimary
                else -> TvGlass.TextPrimary.copy(alpha = 0.66f)
            },
            modifier = Modifier.size(15.dp),
        )
    }
}

/** A capsule of [TvTabPill]s, for filters and two-or-three-way choices. */
@Composable
fun TvSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(TvGlass.Bar)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, label ->
            TvTabPill(
                label = label,
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
            )
        }
    }
}

/** The tvOS list row, as in Settings and in action menus: title on the left. */
