package com.lilybloom.music.widget

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.lilybloom.music.R
import com.lilybloom.music.ui.components.IosSwitch
import com.lilybloom.music.ui.components.iosMenuColors
import com.lilybloom.music.ui.components.iosMenuPanel
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import com.lilybloom.music.ui.icons.SfIcons

/** One staggered rise-and-fade as the screen arrives. */
@Composable
internal fun Entrance(appeared: Boolean, step: Int, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = appeared,
        enter = fadeIn(tween(420, delayMillis = step * 55)) +
            slideInVertically(tween(420, delayMillis = step * 55)) { it / 5 },
    ) {
        content()
    }
}

@Composable
internal fun SectionHeader(text: String, palette: ConfigPalette) {
    Text(
        text = text.uppercase(java.util.Locale.ROOT),
        color = palette.inkSoft,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
    )
}

@Composable
internal fun GlassCard(palette: ConfigPalette, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 18.dp,
                shape = RoundedCornerShape(26.dp),
                ambientColor = Color.Black.copy(alpha = 0.18f),
                spotColor = Color.Black.copy(alpha = 0.18f),
            )
            .lightweightLiquidGlass(
                shape = RoundedCornerShape(26.dp),
                fallbackColor = palette.cardFallback,
            )
            .padding(vertical = 4.dp),
    ) {
        content()
    }
}

@Composable
internal fun CardDivider(palette: ConfigPalette) {
    HorizontalDivider(
        modifier = Modifier.padding(start = 18.dp),
        thickness = 0.5.dp,
        color = palette.hairline,
    )
}

@Composable
internal fun ToggleRow(
    palette: ConfigPalette,
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onChange(!checked) }
            .heightIn(min = 54.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = palette.ink,
            fontSize = 16.sp,
            modifier = Modifier.weight(1f),
        )
        IosSwitch(checked = checked, onCheckedChange = onChange)
    }
}

/** A settings row whose value opens the app's dropdown popup. */
@Composable
internal fun <T> DropdownRow(
    palette: ConfigPalette,
    title: String,
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "dropdownChevron",
    )
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = !expanded }
                .heightIn(min = 54.dp)
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = palette.ink,
                fontSize = 16.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    options.firstOrNull { it.first == selected }?.second
                        ?: R.string.system,
                ),
                color = palette.inkSoft,
                fontSize = 16.sp,
                maxLines = 1,
            )
            Spacer(Modifier.width(5.dp))
            Icon(
                imageVector = SfIcons.ChevronRight,
                contentDescription = null,
                tint = palette.inkSoft,
                modifier = Modifier
                    .size(15.dp)
                    .rotate(chevron),
            )
        }
        if (expanded) {
            val density = LocalDensity.current
            val colors = iosMenuColors()
            val transition = remember { MutableTransitionState(false) }
            transition.targetState = true
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(0, with(density) { 56.dp.roundToPx() }),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true),
            ) {
                AnimatedVisibility(
                    visibleState = transition,
                    enter = fadeIn(tween(180)) + scaleIn(
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
                        initialScale = 0.86f,
                        transformOrigin = TransformOrigin(0.92f, 0f),
                    ),
                    exit = fadeOut(tween(120)),
                ) {
                    Column(
                        modifier = Modifier
                            .width(248.dp)
                            .iosMenuPanel(colors = colors)
                            .padding(vertical = 6.dp),
                    ) {
                        options.forEachIndexed { index, (value, labelRes) ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 46.dp, end = 16.dp),
                                    thickness = 0.5.dp,
                                    color = colors.separator,
                                )
                            }
                            val isSelected = value == selected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(
                                        interactionSource = remember {
                                            MutableInteractionSource()
                                        },
                                        indication = null,
                                    ) {
                                        onSelect(value)
                                        expanded = false
                                    }
                                    .heightIn(min = 46.dp)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.width(26.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = SfIcons.Check,
                                            contentDescription = null,
                                            tint = colors.label,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(labelRes),
                                    color = colors.label,
                                    fontSize = 16.sp,
                                    fontWeight = if (isSelected) {
                                        FontWeight.SemiBold
                                    } else {
                                        FontWeight.Normal
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PillButton(
    text: String,
    fill: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 600f),
        label = "pillPress",
    )
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(
                elevation = 10.dp,
                shape = RoundedCornerShape(50),
                ambientColor = Color.Black.copy(alpha = 0.16f),
                spotColor = Color.Black.copy(alpha = 0.16f),
            )
            .clip(RoundedCornerShape(50))
            .background(fill)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
