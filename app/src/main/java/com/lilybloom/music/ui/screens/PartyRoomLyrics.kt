package com.lilybloom.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.LocaleTags
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.playback.PlaybackPosition
import com.lilybloom.music.ui.player.LyricMotionStyleButton
import com.lilybloom.music.ui.player.LyricMotionStylePickerSurface
import com.lilybloom.music.ui.player.SyncedLyricsPanel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun roomTranslationTarget(): String {
    val configured = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales()
        .get(0)?.toLanguageTag()?.takeIf { it.isNotBlank() }
        ?: java.util.Locale.getDefault().toLanguageTag()
    return AppSettings.translationLanguage.value.ifBlank {
        if (LocaleTags.isChineseTag(configured)) LocaleTags.translationWireTarget(configured)
        else java.util.Locale.forLanguageTag(configured).language.ifBlank { "en" }
    }
}

@Composable
internal fun RoomLyrics(state: ListenTogether.State) {
    val track = state.playback.track
    var lines by remember(track?.videoId) { mutableStateOf<List<LyricLine>?>(null) }
    var subLines by remember(track?.videoId) { mutableStateOf<List<LyricLine>?>(null) }
    var subMode by remember(track?.videoId) { mutableStateOf<String?>(null) }
    var subJob by remember(track?.videoId) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var subLoading by remember(track?.videoId) { mutableStateOf(false) }
    var looking by remember(track?.videoId) { mutableStateOf(track != null) }
    val position = remember { PlaybackPosition() }
    val scope = rememberCoroutineScope()
    val localDurationMs by ListenTogether.localTrackDurationMs.collectAsStateWithLifecycle()
    LaunchedEffect(track?.videoId) {
        val current = track ?: return@LaunchedEffect
        subLines = null
        subMode = null
        val sources = if (AppSettings.syncedLyrics.value) AppSettings.lyricsSources.value else emptySet()
        val cached = LyricsRepository.cached(
            current.videoId, sources,
            AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
            title = current.title, artist = current.artist,
            durationMs = current.durationMs ?: 0L,
        )
        if (!cached?.lines.isNullOrEmpty()) {
            lines = cached?.lines
            looking = false
            return@LaunchedEffect
        }
        lines = null
        looking = sources.isNotEmpty()
        if (sources.isEmpty()) return@LaunchedEffect
        var duration = 0L
        repeat(8) {
            duration = current.durationMs?.takeIf { it > 0L }
                ?: ListenTogether.localTrackDurationMs.value.takeIf { it > 0L }
                ?: state.queue.items.firstOrNull { it.videoId == current.videoId }?.durationMs ?: 0L
            if (duration > 0L) return@repeat
            delay(400L)
        }
        if (duration <= 0L) {
            looking = false
            return@LaunchedEffect
        }
        val found = runCatching {
            LyricsRepository.lyrics(
                current.videoId, current.title, current.artist,
                duration, null, sources,
                AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
            )
        }.getOrNull()
        lines = found?.lines
        looking = false
    }
    LaunchedEffect(state.queue.index, state.queue.items.map { it.videoId }) {
        val next = state.queue.items.getOrNull(state.queue.index + 1) ?: return@LaunchedEffect
        val sources = if (AppSettings.syncedLyrics.value) AppSettings.lyricsSources.value else emptySet()
        if (sources.isEmpty()) return@LaunchedEffect
        if (LyricsRepository.cached(
                next.videoId, sources,
                AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
                title = next.title, artist = next.artist,
                durationMs = next.durationMs ?: 0L,
            ) != null
        ) return@LaunchedEffect
        val duration = next.durationMs?.takeIf { it > 0L } ?: return@LaunchedEffect
        runCatching {
            LyricsRepository.lyrics(
                next.videoId, next.title, next.artist, duration, null, sources,
                AppSettings.lyricsSourceOrder.value, AppSettings.prioritizeSyllableSync.value,
            )
        }
    }
    LaunchedEffect(state.playback.seq, state.playback.isPlaying) {
        while (true) {
            position.report(
                // The party position as-is: the shared lyric lead in
                // LyricTiming is the only cut, same as every other surface.
                (ListenTogether.partyPositionMs() ?: 0L).coerceAtLeast(0L),
                isPlaying = state.playback.isPlaying,
            )
            delay(if (state.playback.isPlaying) 50L else 250L)
        }
    }
    fun toggleSub(mode: String) {
        val current = track ?: return
        val source = lines.orEmpty()
        if (source.isEmpty()) return
        if (subMode == mode) {
            subJob?.cancel()
            subMode = null
            subLines = null
            subLoading = false
            return
        }
        subMode = mode
        subLines = null
        subLoading = true
        subJob?.cancel()
        subJob = scope.launch {
            val target = roomTranslationTarget()
            val result = when (mode) {
                "roman" -> (LyricsTranslation.romanize(current.videoId, source, target)
                    as? LyricsTranslation.RomanizationResult.Romanized)?.lines
                else -> (LyricsTranslation.translate(current.videoId, source, target)
                    as? LyricsTranslation.Result.Translated)?.lines
            }
            if (track?.videoId == current.videoId && subMode == mode) {
                subLines = result
                subLoading = false
                if (result == null) subMode = null
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (track == null) {
            Text(
                text = stringResource(R.string.listen_together_nothing_playing),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        } else {
            SyncedLyricsPanel(
                lines = lines.orEmpty(),
                subLines = subLines,
                trackKey = track.videoId,
                position = position,
                looking = looking,
                isPlaying = state.playback.isPlaying,
                onSeekToLine = { if (!state.controlsLocked) ListenTogether.seek(it) },
                centerFocus = true,
                focusFraction = 0.38f,
                compact = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Row(
            Modifier.align(Alignment.TopEnd).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(
                    if (subMode == "roman") MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                ).clickable(enabled = track != null && !lines.isNullOrEmpty()) { toggleSub("roman") },
                contentAlignment = Alignment.Center,
            ) {
                if (subLoading && subMode == "roman") CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.surface, strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Language, contentDescription = stringResource(R.string.glass_stage_romanization), tint = if (subMode == "roman") MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(
                    if (subMode == "translate") MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                ).clickable(enabled = track != null && !lines.isNullOrEmpty()) { toggleSub("translate") },
                contentAlignment = Alignment.Center,
            ) {
                if (subLoading && subMode == "translate") CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.surface, strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Translate, contentDescription = stringResource(R.string.glass_stage_translate), tint = if (subMode == "translate") MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
            }
            LyricMotionStyleButton(enabled = track != null, discSize = 40.dp, iconSize = 20.dp, themeAware = true, surface = LyricMotionStylePickerSurface.ListenTogether)
        }
    }
}
