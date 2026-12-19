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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.Grass
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Yard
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.stats.ListeningStats
import com.lilybloom.music.ui.components.PAGE_GUTTER
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Listening streak: consecutive days with music, kept on this device.
 *
 * The tiers bloom rather than burn. Auvalys, whose streak this answers, grows
 * a flame; LilyBloom grows its own flower, so the stages are a seed opening
 * into a full bloom and the colour follows. Same day thresholds, own skin.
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
    val icon: ImageVector,
)

/**
 * Each stage has its own mark as well as its own colour, so the grid reads
 * as growth rather than one flat flower recoloured: a seed leaf, grass, a
 * bud, an open bloom, the lily itself, then garden, meadow, sunrise and
 * galaxy widening the world around the flower.
 */
private val STREAK_TIERS = listOf(
    StreakTier(1, R.string.streak_tier_seed, Color(0xFF8FAE94), Icons.Rounded.Eco),
    StreakTier(7, R.string.streak_tier_sprout, Color(0xFF6FA85C), Icons.Rounded.Grass),
    StreakTier(14, R.string.streak_tier_bud, Color(0xFFD98CB3), Icons.Rounded.Spa),
    StreakTier(30, R.string.streak_tier_bloom, Color(0xFFE87AA1), Icons.Rounded.FilterVintage),
    StreakTier(61, R.string.streak_tier_lily, Color(0xFFF0B7C8), Icons.Rounded.LocalFlorist),
    StreakTier(91, R.string.streak_tier_garden, Color(0xFFA58FD6), Icons.Rounded.Yard),
    StreakTier(183, R.string.streak_tier_meadow, Color(0xFF6FA8C9), Icons.Rounded.Park),
    StreakTier(365, R.string.streak_tier_sunrise, Color(0xFFE8B84B), Icons.Rounded.WbSunny),
    StreakTier(730, R.string.streak_tier_galaxy, Color(0xFF8B7BD8), Icons.Rounded.AutoAwesome),
)

private data class StreakState(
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
private fun rememberStreak(): StreakState? {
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

/** The compact card at the head of Home: the running streak and nothing else. */
@Composable
fun HomeStreakCard(modifier: Modifier = Modifier) {
    val streak = rememberStreak() ?: return
    val tier = tierFor(streak.current)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER, top = 6.dp, bottom = 14.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = tier.icon,
            contentDescription = null,
            tint = if (streak.listenedToday) tier.color
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.size(16.dp))
        Column {
            Text(
                text = streak.current.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.streak_days_in_a_row),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(
                    if (streak.listenedToday) R.string.streak_keep_blooming
                    else R.string.streak_listen_today
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
            Icon(
                imageVector = tier.icon,
                contentDescription = null,
                tint = if (streak.listenedToday) tier.color
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp),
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
                        Icon(
                            imageVector = entry.icon,
                            contentDescription = null,
                            tint = if (reached) entry.color
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(32.dp),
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
