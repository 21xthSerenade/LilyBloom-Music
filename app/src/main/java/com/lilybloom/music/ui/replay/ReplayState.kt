package com.lilybloom.music.ui.replay

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.lilybloom.music.data.stats.ArtistFacts
import com.lilybloom.music.data.stats.ListeningStats
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.data.stats.ReplaySummary
import com.lilybloom.music.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The Replay's state: which stretch of listening is being shown, and the numbers for it. */
class ReplayState(
    val period: ReplayPeriod,
    val summary: ReplaySummary?,
    val loading: Boolean,
    /** `MM/YY` of the first month this device recorded anything, for the card. */
    val memberSince: String?,
)

@Composable
fun rememberReplayState(active: Boolean, pageOpen: Boolean): Pair<ReplayState, (ReplayPeriod) -> Unit> {
    var picked by rememberSaveable { mutableStateOf(ReplayPeriod.ALL_TIME) }
    LaunchedEffect(pageOpen) { if (!pageOpen) picked = ReplayPeriod.ALL_TIME }
    val period = if (pageOpen) picked else ReplayPeriod.ALL_TIME
    var summary by remember { mutableStateOf<ReplaySummary?>(null) }
    var loading by remember { mutableStateOf(true) }
    var memberSince by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        memberSince = withContext(Dispatchers.IO) {
            ListeningStats.allMonths().firstOrNull()?.let {
                "%02d/%02d".format(Locale.ROOT, it.monthValue, it.year % 100)
            }
        }
    }
    LaunchedEffect(period, active) {
        if (!active) return@LaunchedEffect
        loading = summary == null
        summary = ListeningStats.summary(period)
        loading = false

        merge(ArtistFacts.revision.drop(1), ListeningStats.peerRevision.drop(1)).collectLatest {
            delay(SETTLE_MILLIS)
            summary = ListeningStats.summary(period)
        }
    }
    val shown = summary?.takeIf { pageOpen || it.period == period }
    return ReplayState(period, shown, loading || (summary != null && shown == null), memberSince) to
        { next: ReplayPeriod -> picked = next }
}

/** How long a burst of artist lookups is allowed to settle before a rebuild. */
private const val SETTLE_MILLIS = 1_200L
