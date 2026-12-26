package com.lilybloom.music.ui.screens

import com.lilybloom.music.ui.components.contextClick
import com.lilybloom.music.sharedui.resources.*
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.DrawableResource
import androidx.compose.foundation.Image
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.lilybloom.music.ui.components.longPressMenuClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.lilybloom.music.ui.components.ShelfRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Storage
import com.lilybloom.music.ui.icons.LilyBloomIcons
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.HEADER_ART_PX
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.ShelfLayout
import com.lilybloom.music.data.model.Song
import java.util.Locale
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.components.SHELF_CARD_WIDTH
import com.lilybloom.music.ui.components.VideoThumbnails
import com.lilybloom.music.ui.components.SearchPlayingBars
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.ui.player.MeshGradientBackground
import com.lilybloom.music.ui.player.MeshPalette

/** Featured hero card at the head of Home, from the lead shelf's first item. */
@Composable
internal fun HomeHero(item: ShelfItem, onClick: () -> Unit) {
    val heroContext = LocalPlatformContext.current
    val heroArt = remember(item.thumbnailUrl) {
        ImageRequest.Builder(heroContext)
            .data(item.thumbnailUrl.artworkAt(HEADER_ART_PX))
            .placeholderMemoryCacheKey(item.thumbnailUrl.artworkAt(ROW_ART_PX))
            .build()
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 8.dp)
            .aspectRatio(4f / 3f)
            .clip(HeroShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
    ) {
        AsyncImage(
            model = heroArt,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            Modifier.matchParentSize().background(HeroScrimBrush),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            Text(
                "FEATURED",
                style = MaterialTheme.typography.labelMedium,
                color = Color.Black,
                modifier = Modifier
                    .clip(ChipShape)
                    .background(Color.White)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(item.title, style = MaterialTheme.typography.headlineMedium, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotBlank()) {
                Text(item.subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Listen now's large heading, with the wordmark stacked above it. */
@Composable
internal fun HomeTitle(
    title: String,
    replayYear: ReplayYearBadge? = null,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.displayLarge
    val logoHeight = with(LocalDensity.current) { (style.fontSize * LOGO_TO_FONT).toDp() }
    Column(modifier = modifier.padding(horizontal = PAGE_GUTTER, vertical = 8.dp)) {
        Row(
            modifier = Modifier.padding(bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(
                    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
                        Res.drawable.ic_lily_white
                    } else {
                        Res.drawable.ic_lily_black
                    },
                ),
                contentDescription = null,
                modifier = Modifier
                    .height(logoHeight)
                    .aspectRatio(LOGO_ASPECT),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("LilyBloom Music", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                Text(stringResource(Res.string.your_sound_in_bloom), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (replayYear != null) {
                Spacer(Modifier.width(14.dp))
                ReplayYearButton(replayYear, height = logoHeight * 0.68f)
            }
        }
    }
}

/** The wordmark's height against the heading's font size. */
private const val LOGO_TO_FONT = 0.9f

/** Transparent lily mark, 512 x 440. */
private const val LOGO_ASPECT = 512f / 440f

/** Home's section headings, big and bold as on Apple Music's Home. */
@Composable
internal fun largeSectionTitleStyle(): TextStyle =
    MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp)

/** Whether Home's section headings show the feed's subtitle line under them. */
internal const val SHOW_HOME_SECTION_SUBTITLES = false

/** Shared by the home feed, Explore and Library so headings line up across tabs. */
/** The heading's chevron: its stroke about the title's cap height. */
private val HEADER_CHEVRON_SIZE = 28.dp
private val HEADER_CHEVRON_PULL = (-2).dp

@Composable
internal fun SectionHeader(
    title: String,
    subtitle: String = "",
    onShowAll: (() -> Unit)? = null,
    large: Boolean = false,
) {
    val displayTitle = localizeShelfTitle(title)
    val displaySubtitle = localizeShelfSubtitle(subtitle)
    Row(
        modifier = Modifier
            .padding(horizontal = PAGE_GUTTER, vertical = 10.dp)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 4.dp, height = 22.dp)
                .clip(ChipShape)
                .background(MaterialTheme.colorScheme.onBackground),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            val chevron = large && onShowAll != null
            Row(
                modifier = if (chevron) Modifier.clickable(onClick = onShowAll!!) else Modifier,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayTitle,
                    style = if (large) largeSectionTitleStyle() else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (chevron) {
                    Icon(
                        imageVector = LilyBloomIcons.ChevronRight,
                        contentDescription = stringResource(Res.string.show_all),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .offset(x = HEADER_CHEVRON_PULL)
                            .size(HEADER_CHEVRON_SIZE),
                    )
                }
            }
            if (displaySubtitle.isNotBlank() && (SHOW_HOME_SECTION_SUBTITLES || !large)) {
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onShowAll != null && !large) {
            Text(
                text = stringResource(Res.string.show_all),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onShowAll)
                    .padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}
