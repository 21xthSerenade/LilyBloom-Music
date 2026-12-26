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

/** Listening streak: consecutive days with music, kept on this device. */
internal data class StreakTier(
    val days: Int,
    val nameRes: Int,
    val color: Color,
    val stage: Int,
)

/** LilyBloom's own thresholds and marks: a golden seed, green sprout, pink bud. */
internal val STREAK_TIERS = listOf(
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

internal fun tierFor(current: Int): StreakTier =
    STREAK_TIERS.lastOrNull { current >= it.days } ?: STREAK_TIERS.first()
