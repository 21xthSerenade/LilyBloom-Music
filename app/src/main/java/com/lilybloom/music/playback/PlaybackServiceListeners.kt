package com.lilybloom.music.playback

import android.os.SystemClock
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.PlaybackTracker
import com.lilybloom.music.data.stats.ListeningRecorder
import com.lilybloom.music.ui.haptics.Haptic
import com.lilybloom.music.ui.player.MusicVideoEngine
import com.lilybloom.music.ui.player.onPlaybackPlayingChanged
import com.lilybloom.music.ui.player.onPlaybackTransition
import com.lilybloom.music.wear.WearBridge
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import java.util.Locale

/** Everything the service books against the player it is currently on. */
internal fun PlaybackService.createPlaybackListener(): Player.Listener = object : Player.Listener {
    override fun onEvents(player: Player, events: Player.Events) {
        val activePlayer = this@createPlaybackListener.player ?: return
        if (player === activePlayer) updateAudioEffectSession(activePlayer)
        if (player === activePlayer) {
            queueUndoMutationSettled?.complete(Unit)
            queueUndoRestoreBatch?.takeIf { it.matches(activePlayer) }?.settled?.complete(Unit)
        }
        checkQueueUndoValidity()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        val exoPlayer = player ?: return
        MusicVideoEngine.onPlaybackPlayingChanged(
            this@createPlaybackListener,
            exoPlayer,
            exoPlayer.currentMediaItem?.toSong(),
            isPlaying,
        )
        if (isPlaying) {
            AudioStartupTelemetry.stage("is-playing", exoPlayer.currentMediaItem?.mediaId)
            trackSelectedAt?.let {
                TrackLog.d(
                    "LilyBloom Music",
                    "TIMING first audio: ${SystemClock.elapsedRealtime() - it}ms since track selected",
                    about = exoPlayer.currentMediaItem?.mediaId,
                )
                trackSelectedAt = null
            }
            audibleMediaId = exoPlayer.currentMediaItem?.mediaId
            consecutiveErrorSkips = 0
        }
        if (isPlaying) registerCurrentPlay()
        if (isPlaying) prefetchAround(exoPlayer) else cancelPrefetch()
        if (isPlaying) lookForBetterCopy(exoPlayer)
        savePlaybackState(exoPlayer)
        publishWidgetState()

        val song = exoPlayer.currentMediaItem?.toSong()
        val durationMs = exoPlayer.duration.takeIf { it > 0 }
        scrobbleManager?.onPlayerStateChanged(isPlaying, song, durationMs)

        if (!isPlaying) ListeningRecorder.onStopped()
        if (!isPlaying) resonanceThresholdJob?.cancel()

        if (isPlaying && song != null) {
            if (listenBrainzSong?.videoId != song.videoId || listenBrainzStartMs == 0L) {
                listenBrainzSong = song
                listenBrainzStartMs = System.currentTimeMillis()
                listenBrainzDurationMs = durationMs
            } else if (listenBrainzDurationMs == null) {
                listenBrainzDurationMs = durationMs
            }
            submitListenBrainzPlayingNow(song, exoPlayer.currentPosition, durationMs)
            submitResonancePlayingNow(song, exoPlayer.currentPosition, durationMs)
        }

        if (isPlaying) {
            pushDiscordPresence(exoPlayer)
            startLyricsTicker()
        } else {
            clearDiscordPresence()
            stopLyricsTicker()
        }
    }

    /** The one callback the home-screen widget can be driven from. `onIsPlayingChanged` is too. */
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            playbackHaptics.playPlayback(if (playWhenReady) Haptic.Resume else Haptic.Pause)
        }
        if (!playWhenReady && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            crossfade?.cancelAutoMixVisual()
        }
        if (playWhenReady) player?.let(speakers::onLocalStartedPlaying)
        publishWidgetState(playing = playWhenReady)
        partySync?.onPlayWhenReadyChanged(playWhenReady, reason)
    }

    /** A seek is the one change to a playing track that no other callback reports. */
    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        val exoPlayer = player ?: return
        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            invalidateQueueUndo()
            lastSeekAt = SystemClock.elapsedRealtime()
            if (exoPlayer.isPlaying) pushDiscordPresence(exoPlayer)
            updateLyricSubtitle()
            publishWidgetState()
            WearBridge.republish(this@createPlaybackListener, exoPlayer)
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        AudioStartupTelemetry.stage("media-item-transition", mediaItem?.mediaId, "reason=$reason")
        invalidateQueueUndo()
        val exoPlayer = player ?: return
        updateLyricSubtitle()
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
            mediaItem?.mediaId != null &&
            mediaItem.mediaId == swappingMediaId
        ) {
            swappingMediaId = null
            // Still point the picture engine at the deck that is
            // actually playing; preparation itself is not restarted.
            MusicVideoEngine.playbackPlayer = exoPlayer
            return
        }

        if (!isQueueUndoRestoring(exoPlayer) &&
            mediaItem != null &&
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
        ) {
            playbackHaptics.playPlayback(Haptic.TrackChange)
        }

        if (!isQueueUndoRestoring(exoPlayer)) speakers.onLocalTransition(mediaItem, reason)

        MusicVideoEngine.onPlaybackTransition(
            this@createPlaybackListener,
            exoPlayer,
            mediaItem?.toSong(),
            reason,
        )
        if (exoPlayer.isPlaying) {
            MusicVideoEngine.onPlaybackPlayingChanged(
                this@createPlaybackListener,
                exoPlayer,
                mediaItem?.toSong(),
                true,
            )
        }
        onTrackBecameCurrent(
            mediaItem,
            previousEnded = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
            reason = reason,
        )
        if (!isQueueUndoRestoring(exoPlayer)) QueueCoordinator.consumePlayedUserQueue(exoPlayer)

        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        ) {
            partySync?.onLocalIntent(userInitiated = false)
        }
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        loadAutoplayForCurrentTrack()
        loadLyricsForCurrentTrack()
        if (exoPlayer.isPlaying) startLyricsTicker()
        refreshCustomLayouts()
    }

    /** A failed stream is not a failed track: nothing else in this service ever calls. */
    override fun onPlayerError(error: PlaybackException) {
        crossfade?.cancelAutoMixVisual()
        val exoPlayer = player ?: return
        AudioStartupTelemetry.fail(
            exoPlayer.currentMediaItem?.mediaId,
            "error=${error.errorCodeName}",
        )
        recoverFrom(error, exoPlayer)
    }

    override fun onPlaybackStateChanged(state: Int) {
        if (state == Player.STATE_IDLE) crossfade?.cancelAutoMixVisual()
        val exoPlayer = player ?: return
        AudioStartupTelemetry.stage(
            when (state) {
                Player.STATE_BUFFERING -> "buffering"
                Player.STATE_READY -> "ready"
                Player.STATE_ENDED -> "ended"
                else -> "idle"
            },
            exoPlayer.currentMediaItem?.mediaId,
            "bufferedMs=${exoPlayer.bufferedPosition} bufferedDurationMs=${exoPlayer.totalBufferedDuration}",
        )
        // Duration is known by READY: a lyrics ask deferred for lack
        // of it retries here; the load itself dedupes when settled.
        if (state == Player.STATE_READY) loadLyricsForCurrentTrack()
        if (state == Player.STATE_ENDED) {
            partySync?.onTrackEnded()
            SleepTimer.cancel()
            PlaybackTracker.onPlaybackFinished(lastPositionSeconds)
            lastPositionSeconds = 0
            val lastSong = listenBrainzSong
            if (lastSong != null && listenBrainzStartMs > 0L) {
                val lastStart = listenBrainzStartMs
                val lastDuration = listenBrainzDurationMs
                    ?: exoPlayer.duration.takeIf { it > 0 }
                submitListenBrainzFinished(lastSong, lastStart, lastDuration)
                if (!resonanceAlreadyCounted(lastStart)) {
                    submitResonanceFinished(lastSong, lastStart, lastDuration)
                }
                resonanceThresholdJob?.cancel()
            }
            listenBrainzSong = null
            listenBrainzStartMs = 0L
            listenBrainzDurationMs = null
            refreshAutoplayIfQueueEmpty()
        }
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        invalidateQueueUndo()
        val previous = lastRepeatMode
        lastRepeatMode = repeatMode
        speakers.onLocalRepeatChanged(repeatMode)
        player?.let { WearBridge.republish(this@createPlaybackListener, it) }
        player?.let { activeLoudness().nextMediaId = nextMediaIdOf(it) }
        when {
            repeatMode == Player.REPEAT_MODE_ALL -> {
                stashAutoplayTracks()
                if (boundedContextWindow != null) scheduleBoundedContextTopUp()
            }
            previous == Player.REPEAT_MODE_ALL -> restoreAutoplayTracks()
        }
        loadAutoplayForCurrentTrack()
    }

    /** AutoPlay appends to the queue after the transition that ran it dry. */
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        val exoPlayer = player ?: return
        checkQueueUndoValidity()
        syncKaraoke()
        convertVideosAround(exoPlayer)
        if (exoPlayer.isPlaying) prefetchAround(exoPlayer)
        activeLoudness().nextMediaId = nextMediaIdOf(exoPlayer)
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
            crossfade?.checkAutoMixVisualTimeline(exoPlayer)
            speakers.onLocalQueueChanged()
            saveQueueSnapshot(exoPlayer)
            refreshCustomLayouts()
            refreshAutoplayIfQueueEmpty()
        }
    }
}

/** Registered alongside [playbackListener], and moved with it. */
internal fun PlaybackService.createAnalyticsListener(): AnalyticsListener = object : AnalyticsListener {
    override fun onAudioInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) {
        audioFormatFor = eventTime.mediaId()
        val measured = format.measure()
        val khz = measured.sampleRateHz
            ?.let { "%.1fkHz".format(Locale.ROOT, it / 1000.0) } ?: "?kHz"
        val kbps = format.bitrate.takeIf { it > 0 }
            ?.let { "${it / 1000}kbps" } ?: "bitrate n/a"
        val depth = measured.bitDepth?.let { "${it}-bit" } ?: "?-bit"
        val channels = measured.channels?.let { "${it}ch" } ?: "?ch"
        TrackLog.i(
            "DECODE",
            "$audioFormatFor <- ${format.sampleMimeType} $khz $kbps $depth $channels",
            about = audioFormatFor,
        )
        activeTrackIsDolbyAtmos = NerdStats.isDolbyAtmosMime(format.sampleMimeType)
        applySpatialAudioEnabled()
        publishNerdStats()
        currentAudioInputFormat = format
        applyOutputRoute()
    }

    /** The seam, measured rather than described. */
    override fun onAudioPositionAdvancing(
        eventTime: AnalyticsListener.EventTime,
        playoutStartSystemTimeMs: Long,
    ) {
        AudioStartupTelemetry.stage("audio-position-advancing", eventTime.mediaId())
        val cutAt = swapCutAt ?: return
        swapCutAt = null
        TrackLog.d(
            "LilyBloom Music",
            "swap seam: ${SystemClock.elapsedRealtime() - cutAt}ms of silence",
            about = eventTime.mediaId(),
        )
    }

    /** The three legs the seam breaks into, logged separately because they have entirely. */
    override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
        val cutAt = swapCutAt ?: return
        if (state == Player.STATE_READY) {
            TrackLog.d(
                "LilyBloom Music",
                "swap leg: ready ${SystemClock.elapsedRealtime() - cutAt}ms after the cut",
                about = eventTime.mediaId(),
            )
        }
    }

    override fun onAudioUnderrun(
        eventTime: AnalyticsListener.EventTime,
        bufferSize: Int,
        bufferSizeMs: Long,
        elapsedSinceLastFeedMs: Long,
    ) {
        MusicVideoEngine.recordPreparation(
            MusicVideoEngine.preparation.value.readiness,
            "audio-underrun",
            "bufferSize=$bufferSize bufferSizeMs=$bufferSizeMs elapsedSinceLastFeedMs=$elapsedSinceLastFeedMs",
            officialVideoId = MusicVideoEngine.preparation.value.officialVideoId,
            sourceVideoId = eventTime.mediaId(),
        )
    }

    override fun onAudioDecoderInitialized(
        eventTime: AnalyticsListener.EventTime,
        decoderName: String,
        initializedTimestampMs: Long,
        initializationDurationMs: Long,
    ) {
        AudioStartupTelemetry.stage(
            "decoder-initialized",
            eventTime.mediaId(),
            "decoder=$decoderName initMs=$initializationDurationMs",
        )
        AudioOutputStatus.publishDecoder(decoderName)
        TrackLog.i(
            "AUDIO_OUT",
            "decoder=$decoderName initialized in ${initializationDurationMs}ms",
            about = eventTime.mediaId(),
        )
        val cutAt = swapCutAt ?: return
        TrackLog.d(
            "LilyBloom Music",
            "swap leg: $decoderName stood up in ${initializationDurationMs}ms, " +
                "${SystemClock.elapsedRealtime() - cutAt}ms after the cut",
            about = eventTime.mediaId(),
        )
    }

    override fun onAudioTrackInitialized(
        eventTime: AnalyticsListener.EventTime,
        audioTrackConfig: AudioSink.AudioTrackConfig,
    ) {
        AudioStartupTelemetry.stage("audio-track-initialized", eventTime.mediaId())
        AudioOutputStatus.publishAudioTrack(
            encoding = audioTrackConfig.encoding,
            sampleRateHz = audioTrackConfig.sampleRate,
            bufferSize = audioTrackConfig.bufferSize,
        )
        TrackLog.i(
            "AUDIO_OUT",
            "AudioTrack ${audioTrackConfig.sampleRate}Hz encoding=${audioTrackConfig.encoding}",
            about = eventTime.mediaId(),
        )
    }

}

/** Which track an analytics event is about, taken off the event's own window. */
internal fun AnalyticsListener.EventTime.mediaId(): String? = timeline
    .takeIf { windowIndex < it.windowCount }
    ?.getWindow(windowIndex, Timeline.Window())
    ?.mediaItem
    ?.mediaId
