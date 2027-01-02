package com.lilybloom.music.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.guava.await
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.audioArtworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.data.stats.ListeningRecorder
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.TrackMatcher
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.data.model.PLAYER_ART_PX
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** Hands the cache the queue ahead of the one playing. */
internal fun PlaybackService.prefetchAround(player: ExoPlayer) {
    prefetchNeighbourArtwork(player)
    if (DirectSourceGate.isActive()) {
        driveDirectWindow()
        if (preferredPrefetchRequest != null) cancelPrefetch()
        return
    }
    val nextIndex = player.nextMediaItemIndex
    val upcomingSongs = if (nextIndex != C.INDEX_UNSET) {
        val end = (nextIndex + AudioCache.QUEUE_DEPTH - 1).coerceAtMost(player.mediaItemCount - 1)
        (nextIndex..end).map(player::getMediaItemAt)
            .filterNot(MusicOnlyPlayback::wants)
            .map { it.toSong() }
    } else {
        emptyList()
    }
    AudioCache.noteSongs(upcomingSongs)
    val request = upcomingSongs.map { it.videoId }
    if (request == preferredPrefetchRequest) return
    preferredPrefetchRequest = request

    fun warm(songs: List<Song>) {
        AudioCache.prefetchQueue(
            songs.map { song ->
                AudioCache.Upcoming(
                    mediaId = song.videoId,
                    target = TrackMatcher.targetOf(song),
                )
            },
        )
    }

    warm(upcomingSongs)
}

/** Turns the playing row and the next one into their audio versions. */
internal fun PlaybackService.convertVideosAround(exoPlayer: ExoPlayer) {
    if (!MusicOnlyPlayback.isActive()) return
    if (crossfade?.isTransitioning() == true || versionSwapJob?.isActive == true) return
    val rows = listOf(exoPlayer.currentMediaItemIndex, exoPlayer.nextMediaItemIndex)
        .filter { it in 0 until exoPlayer.mediaItemCount }
        .distinct()
    MusicOnlyPlayback.forgetExcept(rows.map { exoPlayer.getMediaItemAt(it).mediaId }.toSet())
    for (index in rows) {
        val item = exoPlayer.getMediaItemAt(index)
        if (!MusicOnlyPlayback.wants(item)) continue
        val video = item.toSong()
        val audio = YtMusicRepository.cachedAudioVersion(video.videoId)
        when {
            audio == null -> lookUpMusicOnly(video)
            audio.videoId == video.videoId || audio.isVideo -> MusicOnlyPlayback.settle(video.videoId)
            else -> {
                applyMusicOnly(exoPlayer, index, item, video, audio)
                convertVideosAround(exoPlayer)
                return
            }
        }
    }
}

internal fun PlaybackService.lookUpMusicOnly(video: Song) {
    if (musicOnlyLookups[video.videoId]?.isActive == true) return
    musicOnlyLookups[video.videoId] = scope.launch {
        val audio = withTimeoutOrNull(MusicOnlyPlayback.ANSWER_TIMEOUT_MS) {
            resolveMusicOnly(video)
        }
        musicOnlyLookups.remove(video.videoId)
        if (audio == null || audio.videoId == video.videoId || audio.isVideo) {
            TrackLog.d("LilyBloom Music", "music-only: no audio version, playing the original video", about = video.videoId)
            MusicOnlyPlayback.settle(video.videoId)
        } else if (audio != YtMusicRepository.cachedAudioVersion(video.videoId)) {
            YtMusicRepository.rememberAudioVersion(video.videoId, audio)
        }
        val live = player ?: return@launch
        convertVideosAround(live)
        if (live.isPlaying) prefetchAround(live)
    }
}

/** The audio row for [video] under "Replace music videos with tracks". */
internal suspend fun PlaybackService.resolveMusicOnly(video: Song): Song? {
    val hasAddons = SourceRegistry.activeForPlayback().any { it.kind == SourceKind.ADDON }
    if (!hasAddons) {
        return runCatching { YtMusicRepository.resolveAudio(video) }.getOrNull()
    }
    return coroutineScope {
        val target = TrackMatcher.targetOf(video)
        val addon = async(Dispatchers.IO + TrackLog.about(video.videoId)) {
            runCatching { SourceResolver.addonAudioFor(target) }.getOrNull()
        }
        val youtube = async(Dispatchers.IO + TrackLog.about(video.videoId)) {
            runCatching { YtMusicRepository.resolveAudio(video) }.getOrNull()
        }
        val addonFirst = select<Boolean> {
            addon.onAwait { true }
            youtube.onAwait { false }
        }
        if (addonFirst) {
            val found = addon.await()
            if (found != null) {
                youtube.cancel()
                TrackLog.d(
                    "LilyBloom Music",
                    "music-only: addon track '${found.title}' (${found.videoId})",
                    about = video.videoId,
                )
                return@coroutineScope found
            }
            return@coroutineScope youtube.await()
        }
        val fromYouTube = youtube.await()
        if (fromYouTube == null || fromYouTube.videoId == video.videoId || fromYouTube.isVideo) {
            return@coroutineScope addon.await()
        }
        val nearby = withTimeoutOrNull(MusicOnlyPlayback.ADDON_PREFERENCE_WINDOW_MS) { addon.await() }
        addon.cancel()
        nearby
            ?.also {
                TrackLog.d(
                    "LilyBloom Music",
                    "music-only: addon track '${it.title}' (${it.videoId})",
                    about = video.videoId,
                )
            }
            ?: fromYouTube
    }
}

internal fun PlaybackService.applyMusicOnly(exoPlayer: ExoPlayer, index: Int, item: MediaItem, video: Song, audio: Song) {
    TrackLog.d("LilyBloom Music", "music-only: playing '${audio.title}' (${audio.videoId})", about = video.videoId)
    YtMusicRepository.rememberAutomaticVersionPair(video, audio.videoId)
    val replacement = QueueShuffle.withQueueMetadata(
        audio.asMusicOnlyOf(video).toMediaItem(),
        newEntryId = item.queueEntryId,
        newCanonicalIndex = item.canonicalIndex,
        newTier = item.queueTier,
        newContextCycleId = item.contextCycleId,
        newSetVideoId = video.setVideoId,
        newFeedbackToken = video.feedbackToken,
    )
    val isCurrent = index == exoPlayer.currentMediaItemIndex
    if (isCurrent && exoPlayer.isPlaying) {
        smoothSwapCurrentTrackVersion(replacement)
        return
    }
    val position = if (isCurrent) exoPlayer.currentPosition else 0L
    exoPlayer.replaceMediaItem(index, replacement)
    if (position > 0L) {
        val mapped = YtMusicRepository.versionTimeMap(video.videoId, audio.videoId)?.map(position) ?: position
        exoPlayer.seekTo(exoPlayer.currentMediaItemIndex, mapped.coerceAtLeast(0L))
    }
}

/** Puts a YouTube-queued track back on YouTube when the addon copy it started on decodes. */
internal fun PlaybackService.checkSubstituteLength(exoPlayer: ExoPlayer) {
    val item = exoPlayer.currentMediaItem ?: return
    val uri = item.localConfiguration?.uri ?: return
    if (uri.scheme != "lilybloom" || uri.authority == "source") return
    if (QualityUpgrade.cacheTag(uri) != null) return
    val key = uri.toString()
    if (key == lengthCheckedUri) return
    if (exoPlayer.playbackState != Player.STATE_READY) return
    val decodedMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
    lengthCheckedUri = key
    val videoId = uri.getQueryParameter("v") ?: return
    val expectedSec = SourceResolver.targetIn(uri).durationSec
        ?: DirectSourceGate.knownLength(videoId)
        ?: return
    val expectedMs = expectedSec * 1_000L
    val substituted = StreamChoice.isSubstitute(videoId)
    val unattributed = StreamChoice.of(videoId) == null && SourceResolver.canSubstituteForYouTube()
    val wrong = when {
        substituted -> abs(decodedMs - expectedMs) > upgradeLengthSlackMs + 1_000L
        unattributed -> decodedMs < expectedMs / 2
        else -> false
    }
    if (!wrong) return
    TrackLog.w(
        "LilyBloom Music",
        "'${item.mediaMetadata.title}' decodes to ${decodedMs}ms against ${expectedSec}s listed " +
            "(tolerance ±${AppSettings.upgradeLengthSlackSeconds.value}s) on " +
            if (substituted) "an addon copy" else "a cached copy of unknown origin",
        about = item.mediaId,
    )
    replaceWithYouTube(
        item = item,
        playbackUri = uri,
        position = 0L,
        keepComplete = false,
        why = "is the wrong length on the copy it started on",
    )
}

/** Ticks [driveDirectWindow] for as long as the service runs. */
internal fun PlaybackService.watchDirectWindow() {
    scope.launch {
        while (isActive) {
            driveDirectWindow()
            delay(DIRECT_WINDOW_STEP_MS)
        }
    }
}

/** Direct Source Stream's read-ahead, and the only one it has. */
internal fun PlaybackService.driveDirectWindow() {
    val exoPlayer = player ?: return
    checkSubstituteLength(exoPlayer)
    val audible = buildSet {
        exoPlayer.currentMediaItem?.mediaId?.let(::add)
        if (crossfade?.isTransitioning() == true) spare?.currentMediaItem?.mediaId?.let(::add)
    }
    if (DirectSourceGate.onPlaying(audible)) AudioCache.cancelDirect()
    if (!DirectSourceGate.isActive() || !exoPlayer.isPlaying) return
    if (SystemClock.elapsedRealtime() - lastSeekAt < SEEK_SETTLE_MS) return
    val current = exoPlayer.currentMediaItem ?: return
    val nextIndex = exoPlayer.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET) return
    val next = exoPlayer.getMediaItemAt(nextIndex)
    if (MusicOnlyPlayback.wants(next)) return
    val duration = exoPlayer.duration
    if (duration == C.TIME_UNSET || duration <= 0L) return
    val boundary = crossfade?.plannedTransitionFor(current.mediaId) ?: duration
    val speed = exoPlayer.playbackParameters.speed.coerceAtLeast(MIN_WINDOW_SPEED)
    val remaining = ((boundary - exoPlayer.currentPosition) / speed).toLong()
    if (remaining > DirectSourceGate.WINDOW_MS) return
    if (!DirectSourceGate.openNext(next.mediaId)) return
    TrackLog.d(
        "LilyBloom Music",
        "direct window open: ${next.mediaId} with ${remaining}ms to the transition",
        about = next.mediaId,
    )
    val song = next.toSong()
    AudioCache.noteSongs(listOf(song))
    AudioCache.prefetchDirect(AudioCache.Upcoming(song.videoId, TrackMatcher.targetOf(song)))
}

/** Stops both rendition selection and byte read-ahead, and makes resume retry. */
internal fun PlaybackService.cancelPrefetch() {
    preferredPrefetchRequest = null
    artworkPrefetchJob?.cancel()
    artworkPrefetchJob = null
    artworkPrefetchKey = null
    AudioCache.cancel()
}

/** The next and previous covers, warmed at the player's rung while this track plays. */
internal fun PlaybackService.prefetchNeighbourArtwork(player: ExoPlayer) {
    val neighbours = listOf(player.nextMediaItemIndex, player.previousMediaItemIndex)
        .filter { it in 0 until player.mediaItemCount }
        .distinct()
        .map { player.getMediaItemAt(it).toSong() }
    // On a metered link the previous cover is a luxury: warm only the
    // next track's, at prefetch class, so it never competes with rows.
    val metered = AppSettings.meteredConnection.value == true
    val warmed = if (metered) neighbours.take(1) else neighbours
    val key = neighbours.joinToString("|") { it.videoId } + if (metered) "|metered" else ""
    if (key == artworkPrefetchKey) return
    artworkPrefetchKey = key
    artworkPrefetchJob?.cancel()
    lyricsPrefetchJob?.cancel()
    if (neighbours.isEmpty()) return
    artworkPrefetchJob = ArtworkPrefetch.enqueue(
        this,
        warmed.map { neighbourArtworkUrl(it, PLAYER_ART_PX) },
        PLAYER_ART_PX,
    )
    if (AppSettings.syncedLyrics.value) {
        lyricsPrefetchJob = scope.launch(Dispatchers.IO) {
            for (song in neighbours) {
                if (song.localUri != null) continue
                val durationMs = song.durationMillis()
                if (durationMs <= 0L) continue
                runCatching {
                    LyricsRepository.lyrics(
                        videoId = song.videoId,
                        title = song.title,
                        artist = song.artist,
                        durationMs = durationMs,
                        album = song.albumName,
                        sources = AppSettings.lyricsSources.value,
                        order = AppSettings.lyricsSourceOrder.value,
                        prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
                    )
                }
            }
        }
    }
}

/** Feeds played-seconds to [PlaybackTracker]. */
internal fun PlaybackService.reportProgress() {
    scope.launch {
        var remoteSampling = false
        while (isActive) {
            val player = this@reportProgress.player
            if (player != null && player.isPlaying) {
                lastPositionSeconds = player.currentPosition / 1000
                player.currentMediaItem?.mediaId?.let {
                    PlaybackTracker.onProgress(it, lastPositionSeconds)
                }
                player.currentMediaItem?.toSong()?.let {
                    ListeningRecorder.onSample(it, player.duration)
                }
                savePlaybackState(player)
                publishNerdStats()
                lookForBetterCopy(player)
            } else if (speakers.active) {
                val playingRemotely = speakers.isPlaying
                if (playingRemotely) {
                    player?.currentMediaItem?.toSong()?.let {
                        val length = speakers.durationMs.takeIf { d -> d != C.TIME_UNSET && d > 0 }
                            ?: (player?.duration ?: 0L)
                        ListeningRecorder.onSample(it, length)
                    }
                } else if (remoteSampling) {
                    ListeningRecorder.onStopped()
                }
                remoteSampling = playingRemotely
            } else if (remoteSampling) {
                remoteSampling = false
                ListeningRecorder.onStopped()
            }
            delay(PROGRESS_SAMPLE_MS)
        }
    }
}

/** Pause when the sleep timer runs out. `collectLatest` is what makes re-setting the timer. */
/** Pauses through the session wrapper, so a sleep timer stops whichever destination is. */
internal fun PlaybackService.pauseActiveForSleep() {
    sleepPauseTarget(mediaSession?.player, player)?.pause()
}

internal fun PlaybackService.watchSleepTimer() {
    scope.launch {
        SleepTimer.deadline.collectLatest { deadline ->
            if (deadline == null) return@collectLatest
            var faded: ExoPlayer? = null
            try {
                val fadeDurationMs = if (AppSettings.sleepTimerFadeOut.value) SleepTimer.FADE_OUT_DURATION_MS else 0L
                val totalRemaining = deadline - SystemClock.elapsedRealtime()
                val waitBeforeFade = (totalRemaining - fadeDurationMs).coerceAtLeast(0L)
                if (waitBeforeFade > 0) delay(waitBeforeFade)

                val remainingBeforeFade = deadline - SystemClock.elapsedRealtime()
                if (fadeDurationMs > 0 && remainingBeforeFade > 0) {
                    val fadeStart = SystemClock.elapsedRealtime()
                    val actualDuration = remainingBeforeFade.coerceAtMost(fadeDurationMs)
                    while (true) {
                        val elapsed = SystemClock.elapsedRealtime() - fadeStart
                        val remaining = (actualDuration - elapsed).coerceAtLeast(0L)
                        player?.let {
                            it.volume = SleepTimer.calculateFadeVolume(remaining, actualDuration, true)
                            faded = it
                        }
                        if (elapsed >= actualDuration) break
                        delay(100L)
                    }
                }

                pauseActiveForSleep()
                SleepTimer.cancel()
            } finally {
                faded?.volume = 1f
            }
        }
    }
}

/** Buffers as far ahead as a whole track rather than a rolling window. */
internal fun PlaybackService.farBufferingLoadControl() = DefaultLoadControl.Builder()
    .setBufferDurationsMs(
        DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
        FAR_BUFFER_MS,
        START_PLAYBACK_MS,
        RESUME_PLAYBACK_MS,
    )
    .setTargetBufferBytes(FAR_BUFFER_BYTES)
    .setBackBuffer( BACK_BUFFER_MS, true)
    .build()


/** Prefetch the same artwork identity the player will draw for this row. */
internal fun neighbourArtworkUrl(song: Song, px: Int): String? =
    if (song.isVideo) song.artworkAt(px) else song.audioArtworkAt(px)
