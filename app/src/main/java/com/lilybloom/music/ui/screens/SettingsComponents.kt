package com.lilybloom.music.ui.screens

import com.lilybloom.music.data.settings.AppSettings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lilybloom.music.ui.components.iosPressScale
import com.lilybloom.music.ui.components.LilyMotion
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.animateFloatAsState
import android.provider.Settings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lilybloom.music.ui.components.lightweightLiquidGlass
import java.util.Locale

internal val GroupShape = RoundedCornerShape(24.dp)
internal val GROUP_INSET = 16.dp
internal val ROW_INSET = 16.dp
internal val ICON_SIZE = 22.dp
internal val ICON_GAP = 14.dp

/** The rounded tile a row's glyph sits in. */
internal val ICON_TILE = 38.dp

/** Where a row's text starts — dividers are inset to match, as on iOS. */
internal val TEXT_INSET = ROW_INSET + ICON_TILE + ICON_GAP

/** What is typed into the field under the Settings title. */
internal class SettingsSearch(
    query: String,
    /** Drawing one category's page rather than the main one: its top bar names it. */
    val inPage: Boolean = false,
) {
    private val needle = query.trim()

    var anyMatch = false
        private set

    fun matches(vararg keywords: String?): Boolean {
        val hit = needle.isEmpty() ||
            keywords.any { it?.contains(needle, ignoreCase = true) == true }
        if (hit) anyMatch = true
        return hit
    }
}

/** Collects the rows of one group that survived the search. */
internal class SettingsGroupScope(
    private val search: SettingsSearch,
    private val header: String?,
    /** The category this group sits in, so searching its name finds the group whole. */
    private val category: String? = null,
) {
    class Entry(val divided: Boolean, val content: @Composable () -> Unit)

    val entries = mutableListOf<Entry>()

    /** One searchable setting. */
    fun row(
        vararg keywords: String?,
        divided: Boolean = true,
        content: @Composable () -> Unit,
    ) {
        if (search.matches(header, category, *keywords)) entries += Entry(divided, content)
    }
}

/** A [SettingsGroup] whose rows are filtered by the search field. */
@Composable
internal inline fun SearchableSettingsGroup(
    search: SettingsSearch,
    header: String? = null,
    footer: String? = null,
    topSpacing: Dp = 26.dp,
    /** The category this group sits in, matched by search like [header]. */
    category: String? = null,
    /** One of the small titled groups a category page is split into. */
    subgroup: Boolean = false,
    /** Larger section title above this subgroup, shown only with its rows. */
    sectionHeader: String? = null,
    content: @Composable SettingsGroupScope.() -> Unit,
) {
    val scope = SettingsGroupScope(search, header, category)
    scope.content()
    if (scope.entries.isEmpty()) return
    val inPageHeader = header != null && search.inPage && !subgroup
    SettingsGroup(
        sectionHeader = sectionHeader,
        header = header.takeUnless { inPageHeader },
        footer = footer,
        topSpacing = if (inPageHeader) 0.dp else topSpacing,
        headerTopSpacing = if (subgroup) 18.dp else 26.dp,
    ) {
        scope.entries.forEachIndexed { index, entry ->
            when {
                index > 0 && entry.divided -> RowDivider()
                index == 0 && !entry.divided -> Spacer(Modifier.height(10.dp))
            }
            CompositionLocalProvider(LocalSubRowStandalone provides entry.divided) {
                entry.content()
            }
        }
    }
}

@Composable
internal fun SettingsSectionHeader(text: String, topSpacing: Dp) {
    Row(
        modifier = Modifier.padding(
            start = GROUP_INSET + 4.dp,
            end = GROUP_INSET,
            top = topSpacing,
            bottom = 8.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF39C5BB), Color(0xFF7C4DFF)),
                    ),
                ),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text.uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One inset card of rows, with an uppercase header above and an optional plain-language. */
@Composable
internal fun SettingsGroup(
    header: String? = null,
    sectionHeader: String? = null,
    footer: String? = null,
    /** Room above the card, where there is no [header] to provide it. */
    topSpacing: Dp = 26.dp,
    /** Room above the [header] itself; subgroups sit closer together. */
    headerTopSpacing: Dp = 26.dp,
    content: @Composable () -> Unit,
) {
    if (sectionHeader != null) {
        SettingsSectionHeader(sectionHeader, topSpacing = 26.dp)
    }
    if (header != null) {
        SettingsSectionHeader(
            header,
            topSpacing = if (sectionHeader != null) 18.dp else headerTopSpacing,
        )
    } else if (sectionHeader == null) {
        Spacer(Modifier.height(topSpacing))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET)
            .lightweightLiquidGlass(
                shape = GroupShape,
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f),
            ),
    ) {
        content()
    }
    if (footer != null) {
        Text(
            text = footer,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = GROUP_INSET + 4.dp,
                end = GROUP_INSET + 4.dp,
                top = 8.dp,
            ),
        )
    }
}

@Composable
internal fun RowDivider(fullWidth: Boolean = false) {
    HorizontalDivider(
        modifier = if (fullWidth) Modifier else Modifier.padding(start = TEXT_INSET),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline,
    )
}

/** A row's description with what tapping the row does set under it in [actionColor]. */
@Composable
internal fun SubtitleWithAction(
    subtitle: String,
    action: String,
    actionColor: Color = MaterialTheme.colorScheme.primary,
) {
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 5,
    )
    Text(
        text = action,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = actionColor,
        modifier = Modifier.padding(top = 6.dp),
    )
}

/** The standard row: glyph, title, optional subtitle. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SettingsRow(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    subtitleContent: (@Composable () -> Unit)? = null,
    value: String? = null,
    badge: String? = null,
    enabled: Boolean = true,
    iconPainter: Painter? = null,
    iconContent: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed && enabled && onClick != null) 0.07f else 0f,
        animationSpec = LilyMotion.press(),
        label = "settings row press",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .iosPressScale(interactionSource, 0.99f, reduceAnimation)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = pressAlpha))
            .then(
                if (onClick != null && enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .alpha(if (enabled) 1f else 0.45f)
            .heightIn(min = 52.dp)
            .padding(horizontal = ROW_INSET, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconContent != null) {
            Box(
                modifier = Modifier.size(ICON_TILE),
                contentAlignment = Alignment.Center,
            ) { iconContent() }
        } else if (iconPainter != null || icon != null) {
            Box(
                modifier = Modifier
                    .size(ICON_TILE)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (iconPainter != null) {
                    Icon(
                        painter = iconPainter,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(ICON_SIZE),
                    )
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(ICON_SIZE),
                    )
                }
            }
        }
        Spacer(Modifier.width(ICON_GAP))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).basicMarquee(),
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Badge(badge)
                }
            }
            if (subtitleContent != null) {
                subtitleContent()
            } else if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        if (trailing != null) {
            trailing()
        } else if (value != null || onClick != null) {
            if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(Modifier.width(4.dp))
            }
            Chevron()
        }
    }
}
