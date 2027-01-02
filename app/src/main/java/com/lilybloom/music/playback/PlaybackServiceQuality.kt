package com.lilybloom.music.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.lilybloom.music.MainActivity
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.data.stats.ListeningRecorder
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal fun PlaybackService.toggleFavoriteFromNotification(videoId: String) {
    favoriteActionJob?.cancel()
    val previous = LikeState.overrides.value[videoId] ?: LikeStatus.INDIFFERENT
    val target = if (previous == LikeStatus.LIKE) {
        LikeStatus.INDIFFERENT
    } else {
        LikeStatus.LIKE
    }

    LikeState.set(videoId, target)
    refreshCustomLayouts()
    favoriteActionJob = scope.launch {
        YtMusicRepository.rate(videoId, target)
            .onFailure {
                LikeState.set(videoId, previous)
                refreshCustomLayouts()
                TrackLog.w("LilyBloom Music", "notification favorite failed: ${it.message}", about = videoId)
            }
    }
}

/** Both players, built identically. */
internal fun PlaybackService.buildPlayer(
    spatial: SpatialAudioProcessor,
    equalizer: EqualizerProcessor,
    filter: TransitionFilterProcessor,
    loudness: LoudnessProcessor,
    karaoke: KaraokeProcessor,
    room: RoomReverbProcessor,
    ownsSession: Boolean,
): ExoPlayer = ExoPlayer.Builder(this)
    .experimentalSetDynamicSchedulingEnabled(false)
    .setRenderersFactory(silenceSkippingRenderers(spatial, equalizer, filter, loudness, karaoke, room))
    .setMediaSourceFactory(requireNotNull(mediaSourceFactory))
    .setLoadControl(farBufferingLoadControl())
    .setAudioAttributes(AUDIO_ATTRIBUTES, ownsSession)
    .setHandleAudioBecomingNoisy(ownsSession)
    .setWakeMode(C.WAKE_MODE_LOCAL)
    .setMaxSeekToPreviousPositionMs(BACK_RESTARTS_AFTER_MS)
    .build()

/** Moves the session onto the player the crossfade has just started the incoming track on. */
internal fun PlaybackService.adoptPlayer(outgoing: ExoPlayer, incoming: ExoPlayer) {
    setSessionOwner(outgoing, owns = false)
    setSessionOwner(incoming, owns = true)

    outgoing.removeListener(playbackListener)
    outgoing.removeAnalyticsListener(formatListener)
    player = incoming
    spare = outgoing
    val heldFilter = activeFilter
    activeFilter = spareFilter
    spareFilter = heldFilter
    incoming.addListener(playbackListener)
    incoming.addAnalyticsListener(formatListener)
    adoptFormatOf(incoming)

    switchSessionPlayer(incoming, requireNotNull(crossfade))

    onTrackBecameCurrent(
        incoming.currentMediaItem,
        previousEnded = true,
        reason = Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
        alreadyAudible = true,
    )
    QueueCoordinator.consumePlayedUserQueue(incoming)

    autoplayLoadJob?.cancel()
    autoplayLoadJob = null
    autoplaySeed = null
    loadAutoplayForCurrentTrack()
}

/** Only one player may handle audio focus at a time. */
internal fun PlaybackService.setSessionOwner(target: ExoPlayer, owns: Boolean) {
    target.setAudioAttributes(AUDIO_ATTRIBUTES, owns)
    target.setHandleAudioBecomingNoisy(owns)
}

/** Publishes the standard music-session lifecycle used by system and third-party audio. */
internal fun PlaybackService.updateAudioEffectSession(activePlayer: ExoPlayer) {
    val sessionId = activePlayer.audioSessionId
    val shouldAdvertise = activePlayer.playWhenReady &&
        (activePlayer.playbackState == Player.STATE_BUFFERING ||
            activePlayer.playbackState == Player.STATE_READY) &&
        sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0

    if (!shouldAdvertise) {
        closeAudioEffectSession()
        return
    }
    if (advertisedAudioEffectSessionId == sessionId) return

    closeAudioEffectSession()
    advertisedAudioEffectSessionId = sessionId
    sendBroadcast(
        Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        },
    )
}

internal fun PlaybackService.closeAudioEffectSession() {
    val sessionId = advertisedAudioEffectSessionId
    if (sessionId == C.AUDIO_SESSION_ID_UNSET) return

    advertisedAudioEffectSessionId = C.AUDIO_SESSION_ID_UNSET
    sendBroadcast(
        Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
        },
    )
}

/** Where a tap on the session lands. */
internal fun PlaybackService.sessionActivity(): PendingIntent = PendingIntent.getActivity(
    this,
    0,
    Intent(this, MainActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

internal fun PlaybackService.registerCurrentPlay() {
    player?.currentMediaItem?.mediaId?.let(PlaybackTracker::onPlaying)
}

/** Everything that has to happen when a different song becomes the one playing: history. */
internal fun PlaybackService.onTrackBecameCurrent(
    mediaItem: MediaItem?,
    previousEnded: Boolean,
    reason: Int,
    alreadyAudible: Boolean = false,
) {
    val exoPlayer = player ?: return
    if (AppSettings.karaokeEnabled.value && karaokeSongId != null && mediaItem?.mediaId != karaokeSongId) {
        AppSettings.karaokeEnabled.value = false
    }
    syncKaraoke()
    syncBoundedContextCursor(exoPlayer, mediaItem)
    if (boundedContextWindow != null && !ListenTogether.state.value.inParty) {
        saveBoundedContextSnapshot(exoPlayer)
    }
    currentAudioInputFormat = null
    NerdStats.onTrackTransition(mediaItem?.mediaId)
    measuredBitrateCache.clear()
    AudioOutputStatus.onTrackTransition()
    mediaItem?.let { AudioCache.notePlayed(it.toSong(), it.localConfiguration?.uri) }
    scheduleForeignCachePurge()
    mediaItem?.mediaId?.let { id ->
        resolveLocalBitrate(id, mediaItem)
    }

    activeTrackIsDolbyAtmos = NerdStats.declaredFormat(mediaItem?.mediaId)?.isDolbyAtmos == true
    applySpatialAudioEnabled()

    versionPairLoudness?.let { pair ->
        if (mediaItem?.mediaId != pair.anchorId && mediaItem?.mediaId != pair.otherId) {
            versionPairLoudness = null
        }
    }
    setupLoudness(mediaItem?.mediaId)
    scheduleLoudnessRetry(mediaItem?.mediaId)

    val expiredHistory = queueHistoryTrimCount(exoPlayer.currentMediaItemIndex)
    if (expiredHistory > 0 && !isQueueUndoRestoring(exoPlayer)) {
        if (boundedContextWindow != null) {
            exoPlayer.removeMediaItems(0, expiredHistory)
        } else if (exoPlayer.repeatMode == Player.REPEAT_MODE_ALL) {
            exoPlayer.rotateExpiredHistory(expiredHistory)
        } else {
            exoPlayer.removeMediaItems(0, expiredHistory)
        }
    }
    scheduleBoundedContextTopUp()
    val becameCurrent = mediaItem?.mediaId
    if (becameCurrent == null || becameCurrent != retryingMediaId) {
        recoveries.clear()
    }
    retryingMediaId = null

    trackSelectedAt = if (alreadyAudible) null else SystemClock.elapsedRealtime()
    if (alreadyAudible) {
        TrackLog.d(
            "LilyBloom Music",
            "TIMING first audio: 0ms, the crossfade covered it",
            about = mediaItem?.mediaId,
        )
        audibleMediaId = mediaItem?.mediaId
        consecutiveErrorSkips = 0
    }
    mediaItem?.mediaId?.let(TrackLog::onTrackStarted)
    mediaItem?.mediaId?.let {
        QualityUpgrade.onPlaybackStarted(
            it,
            mediaItem.localConfiguration?.uri?.let(QualityUpgrade::cacheTag),
        )
    }
    TrackLog.d(
        "LilyBloom Music",
        "TIMING track selected: ${mediaItem?.mediaId} (reason=$reason)",
        about = mediaItem?.mediaId,
    )

    PlaybackTracker.onTrackChanged(lastPositionSeconds)
    lastPositionSeconds = 0

    // Scrobbling: stop old song, start new song
    scrobbleManager?.onSongStop()
    ListeningRecorder.onStopped()
    val newSong = mediaItem?.toSong()
    val durationMs = exoPlayer.duration.takeIf { it > 0 }
    if (exoPlayer.isPlaying) {
        scrobbleManager?.onSongStart(newSong, durationMs)
    }

    val ended = previousEnded
    val prevSong = listenBrainzSong
    val prevStart = listenBrainzStartMs
    if (prevSong != null && ended && prevStart > 0L) {
        submitListenBrainzFinished(prevSong, prevStart, listenBrainzDurationMs)
        if (!resonanceAlreadyCounted(prevStart)) {
            submitResonanceFinished(prevSong, prevStart, listenBrainzDurationMs)
        }
    }
    listenBrainzSong = newSong
    listenBrainzStartMs = if (exoPlayer.isPlaying) System.currentTimeMillis() else 0L
    listenBrainzDurationMs = durationMs
    resonanceThresholdJob?.cancel()
    if (newSong != null && exoPlayer.isPlaying) {
        submitListenBrainzPlayingNow(newSong, 0L, durationMs)
        submitResonancePlayingNow(newSong, 0L, durationMs)
    }

    NerdStats.current.value = null

    if (exoPlayer.isPlaying) pushDiscordPresence(exoPlayer)

    if (ended && SleepTimer.afterTrack.value) {
        pauseActiveForSleep()
        SleepTimer.cancel()
    }
    if (exoPlayer.isPlaying) registerCurrentPlay()
    savePlaybackState(exoPlayer)
    convertVideosAround(exoPlayer)
    prefetchAround(exoPlayer)
    cancelStaleUpgradeJob()
    lookForBetterCopy(exoPlayer)
    publishWidgetState()
    loadLyricsForCurrentTrack()
    if (exoPlayer.isPlaying) startLyricsTicker()
}

