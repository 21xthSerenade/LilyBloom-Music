package com.lilybloom.music.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.stats.ListeningStats
import com.lilybloom.music.ui.components.PAGE_GUTTER
import com.lilybloom.music.ui.icons.SfIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Listening streak: consecutive days with music, kept on this device.
 *
 * The tiers bloom rather than burn. LilyBloom grows its own flower, so the
 * stages are a seed opening into a full bloom and the colour follows, on
 * LilyBloom's own day thresholds.
 *
 * Gentle by design: a missed day ends the current run and nothing else. No
 * penalty, no locked feature, no nagging. The longest run is kept as a
 * keepsake, and today not yet listened to still shows yesterday's run as
 * alive, because the day is not over.
 */
private data class StreakTier(
    val days: Int,
    val nameRes: Int,
    val color: Color,
    val stage: Int,
)

/**
 * LilyBloom's own thresholds and marks: a golden seed, green sprout, pink
 * bud, bright bloom, white and gold lily, emerald garden, purple meadow,
 * orange sunrise and a violet galaxy lily. Each stage is drawn as its own
 * clean vector mark in [StreakTierIcon], coloured, never an emoji and
 * never one flat flower recoloured.
 */
private val STREAK_TIERS = listOf(
    StreakTier(1, R.string.streak_tier_seed, Color(0xFFC98A4B), 0),
    StreakTier(3, R.string.streak_tier_sprout, Color(0xFF58B368), 1),
    StreakTier(7, R.string.streak_tier_bud, Color(0xFFF2A7BB), 2),
    StreakTier(14, R.string.streak_tier_bloom, Color(0xFFF06292), 3),
    StreakTier(30, R.string.streak_tier_lily, Color(0xFFF5C86B), 4),
    StreakTier(60, R.string.streak_tier_garden, Color(0xFF2FA37C), 5),
    StreakTier(100, R.string.streak_tier_meadow, Color(0xFF9D6BD8), 6),
    StreakTier(200, R.string.streak_tier_sunrise, Color(0xFFF59A4B), 7),
    StreakTier(365, R.string.streak_tier_galaxy, Color(0xFF8B7CF0), 8),
)

internal data class StreakState(
    val current: Int,
    val longest: Int,
    val listenedToday: Boolean,
    val days: Set<LocalDate>,
)

private fun computeStreak(days: Set<LocalDate>, today: LocalDate): StreakState {
    if (days.isEmpty()) return StreakState(0, 0, false, days)
    var longest = 0
    var run = 0
    var previous: LocalDate? = null
    for (day in days.sorted()) {
        run = if (previous != null && day == previous.plusDays(1)) run + 1 else 1
        if (run > longest) longest = run
        previous = day
    }
    val listenedToday = today in days
    var current = 0
    var cursor = if (listenedToday) today else today.minusDays(1)
    while (cursor in days) {
        current++
        cursor = cursor.minusDays(1)
    }
    return StreakState(current, longest, listenedToday, days)
}

@Composable
internal fun rememberStreak(): StreakState? {
    var state by remember { mutableStateOf<StreakState?>(null) }
    LaunchedEffect(Unit) {
        state = withContext(Dispatchers.IO) {
            computeStreak(ListeningStats.listeningDays(), LocalDate.now())
        }
    }
    return state
}

private fun tierFor(current: Int): StreakTier =
    STREAK_TIERS.lastOrNull { current >= it.days } ?: STREAK_TIERS.first()

/** The slim one-line streak at the head of Home; tapping opens Library. */
@Composable
fun HomeStreakCard(
    modifier: Modifier = Modifier,
    onOpenLibrary: () -> Unit = {},
) {
    val streak = rememberStreak() ?: return
    val tier = tierFor(streak.current)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 6.dp, bottom = 14.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable { onOpenLibrary() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StreakTierIcon(
            stage = tier.stage,
            color = tier.color,
            size = 38.dp,
            dimmed = !streak.listenedToday,
        )
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = pluralStringResource(
                    R.plurals.streak_days_count, streak.current, streak.current,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(tier.nameRes) + " · " + stringResource(
                    if (streak.listenedToday) R.string.streak_keep_blooming
                    else R.string.streak_listen_today
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = SfIcons.ChevronRight,
            contentDescription = stringResource(R.string.streak_title),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * The streak in Library: slim by default, expandable to the full panel.
 *
 * Collapsed it is one row, the stage mark, the title, the running streak
 * and a chevron. Tapping anywhere on the card expands longest run, every
 * tier and the recent days, and tapping again folds it away. The choice
 * is saveable, so rotation keeps it as the listener left it; a fresh
 * visit starts slim again.
 */
@Composable
fun LibraryStreakPanel(modifier: Modifier = Modifier) {
    val streak = rememberStreak() ?: return
    val tier = tierFor(streak.current)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevronTurn by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "streakChevron",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable { expanded = !expanded }
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StreakTierIcon(
                stage = tier.stage,
                color = tier.color,
                size = 42.dp,
                dimmed = !streak.listenedToday,
            )
            Spacer(Modifier.size(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.streak_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.streak_current, streak.current),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = stringResource(
                    if (expanded) R.string.streak_collapse else R.string.streak_expand
                ),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(28.dp)
                    .rotate(chevronTurn),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
        Column {
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.streak_longest, streak.longest),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.streak_tiers),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = stringResource(R.string.streak_tiers_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        STREAK_TIERS.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { entry ->
                    val reached = streak.current >= entry.days
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (entry == tier && streak.current > 0)
                                    MaterialTheme.colorScheme.surfaceVariant
                                else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                            )
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        StreakTierIcon(
                            stage = entry.stage,
                            color = entry.color,
                            size = 40.dp,
                            dimmed = !reached,
                        )
                        Text(
                            text = stringResource(entry.nameRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.streak_tier_days, entry.days),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!reached) {
                            Text(
                                text = stringResource(
                                    R.string.streak_tier_remaining,
                                    entry.days - streak.current,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(10.dp))
        }
        Text(
            text = stringResource(R.string.streak_recent_days),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        val today = LocalDate.now()
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (27 downTo 0).forEach { back ->
                val day = today.minusDays(back.toLong())
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (day in streak.days) tier.color
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                        ),
                )
            }
        }
        }
        }
    }
}
