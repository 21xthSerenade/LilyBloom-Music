package com.lilybloom.music.playback

import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.guava.await
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.discord.DiscordRPC
import com.lilybloom.music.data.discord.discordAudioQualityLine
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.scrobbling.LastFM
import com.lilybloom.music.data.scrobbling.ListenBrainzManager
import com.lilybloom.music.data.scrobbling.ResonanceManager
import com.lilybloom.music.data.scrobbling.ScrobbleRetry
import com.lilybloom.music.data.scrobbling.ScrobbleManager
import com.lilybloom.music.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull


internal data class ScrobblingSnapshot(
    val lastfmEnabled: Boolean,
    val scrobbleEnabled: Boolean,
    val nowPlaying: Boolean,
    val primaryArtistOnly: Boolean,
    val sessionKey: String,
    val apiKey: String,
    val secret: String,
    val endpoint: String,
    val minDuration: Int,
    val delayPercent: Float,
    val delaySeconds: Int,
)

internal fun PlaybackService.observeScrobbling() {
    scope.launch {
        combine<Any, ScrobblingSnapshot>(
            AppSettings.lastfmEnabled,
            AppSettings.lastfmScrobbleEnabled,
            AppSettings.lastfmNowPlaying,
            AppSettings.lastfmPrimaryArtistOnly,
            AppSettings.lastfmSessionKey,
            AppSettings.lastfmApiKey,
            AppSettings.lastfmSecret,
            AppSettings.lastfmEndpoint,
            AppSettings.scrobbleMinDuration,
            AppSettings.scrobbleDelayPercent,
            AppSettings.scrobbleDelaySeconds,
        ) { values ->
            ScrobblingSnapshot(
                lastfmEnabled = values[0] as Boolean,
                scrobbleEnabled = values[1] as Boolean,
                nowPlaying = values[2] as Boolean,
                primaryArtistOnly = values[3] as Boolean,
                sessionKey = values[4] as String,
                apiKey = values[5] as String,
                secret = values[6] as String,
                endpoint = values[7] as String,
                minDuration = values[8] as Int,
                delayPercent = values[9] as Float,
                delaySeconds = values[10] as Int,
            )
        }.collectLatest { snapshot ->
            val shouldEnable = AppSettings.scrobblingAvailable &&
                snapshot.lastfmEnabled &&
                snapshot.scrobbleEnabled &&
                snapshot.sessionKey.isNotBlank() &&
                snapshot.apiKey.isNotBlank() &&
                snapshot.secret.isNotBlank()

            if (!shouldEnable) {
                scrobbleManager?.destroy()
                scrobbleManager = null
                return@collectLatest
            }

            LastFM.configure(
                endpoint = snapshot.endpoint.ifBlank { LastFM.DEFAULT_API_ENDPOINT },
                apiKey = snapshot.apiKey,
                secret = snapshot.secret,
                sessionKey = snapshot.sessionKey,
            )
            val manager = scrobbleManager ?: ScrobbleManager(scope).also {
                scrobbleManager = it
            }
            manager.minSongDuration = snapshot.minDuration
            manager.scrobbleDelayPercent = snapshot.delayPercent
            manager.scrobbleDelaySeconds = snapshot.delaySeconds
            manager.useNowPlaying = snapshot.nowPlaying
            manager.usePrimaryArtistOnly = snapshot.primaryArtistOnly

            player?.let { exoPlayer ->
                if (exoPlayer.isPlaying) {
                    manager.onPlayerStateChanged(
                        isPlaying = true,
                        song = exoPlayer.currentMediaItem?.toSong(),
                        durationMs = exoPlayer.duration.takeIf { it > 0 },
                    )
                }
            }
        }
    }
}

/** Keeps the gateway connection in step with the settings that decide whether there should. */
internal fun PlaybackService.observeDiscord() {
    scope.launch {
        combine(
            AppSettings.discordToken,
            AppSettings.discordRpcEnabled,
        ) { token, enabled -> token.takeIf { enabled && it.isNotBlank() } }
            .distinctUntilChanged()
            .collectLatest { token ->
                discordUpdateJob?.cancel()
                discordRpc?.let { rpc ->
                    val wasUp = discordPresenceUp
                    discordPresenceUp = false
                    withContext(Dispatchers.IO + NonCancellable) {
                        withTimeoutOrNull(DISCORD_TEARDOWN_TIMEOUT_MS) {
                            if (wasUp) runCatching { rpc.close() }
                        }
                        runCatching { rpc.closeRPC() }
                    }
                }
                discordRpc = null

                if (token == null) return@collectLatest
                discordRpc = DiscordRPC(this@observeDiscord, token)
                player?.takeIf { it.isPlaying }?.let({ pushDiscordPresence(it) })
            }
    }

    scope.launch {
        combine<Any, List<Any>>(
            AppSettings.discordUseDetails,
            AppSettings.discordStatus,
            AppSettings.discordActivityType,
            AppSettings.discordActivityName,
            AppSettings.discordButton1Text,
            AppSettings.discordButton1Visible,
            AppSettings.discordButton2Text,
            AppSettings.discordButton2Visible,
            AppSettings.playbackSpeed,
        ) { it.toList() }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                player?.takeIf { p -> p.isPlaying }?.let({ pushDiscordPresence(it) })
            }
    }

    scope.launch {
        combine(
            NerdStats.current,
            AppSettings.discordShowAudioQuality,
        ) { stats, enabled ->
            discordAudioQualityLine(stats).takeIf { enabled }
        }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                player?.takeIf { p -> p.isPlaying }?.let({ pushDiscordPresence(it) })
            }
    }

    scope.launch {
        AppSettings.meteredConnection
            .drop(1)
            .collect { metered ->
                if (metered == null) return@collect
                val rpc = discordRpc ?: return@collect
                withContext(Dispatchers.IO) { runCatching { rpc.wakeUp() } }
                if (discordPresenceUp) {
                    player?.takeIf { p -> p.isPlaying }?.let({ pushDiscordPresence(it) })
                }
            }
    }
}

/** Publishes the track [exoPlayer] is on as the user's Discord presence. */
internal fun PlaybackService.pushDiscordPresence(exoPlayer: ExoPlayer) {
    val rpc = discordRpc ?: return
    val song = exoPlayer.currentMediaItem?.toSong() ?: return
    val positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
    val durationMs = exoPlayer.duration.takeIf { it > 0 } ?: 0L
    val speed = AppSettings.playbackSpeed.value
    val audioQuality = discordAudioQualityLine(NerdStats.current.value)
        .takeIf { AppSettings.discordShowAudioQuality.value }

    discordUpdateJob?.cancel()
    discordPresenceUp = true
    discordUpdateJob = scope.launch(Dispatchers.IO) {
        rpc.updateSong(
            song = song,
            currentPlaybackTimeMillis = positionMs,
            durationMillis = durationMs,
            playbackSpeed = speed,
            useDetails = AppSettings.discordUseDetails.value,
            status = AppSettings.discordStatus.value,
            button1Text = AppSettings.discordButton1Text.value,
            button1Visible = AppSettings.discordButton1Visible.value,
            button2Text = AppSettings.discordButton2Text.value,
            button2Visible = AppSettings.discordButton2Visible.value,
            activityType = AppSettings.discordActivityType.value,
            activityName = AppSettings.discordActivityName.value,
            audioQuality = audioQuality,
        ).onFailure {
            TrackLog.d("LilyBloom Music", "Discord presence failed: ${it.message}", about = song.videoId)
        }
    }
}

/** Takes the presence down but leaves the socket up. */
internal fun PlaybackService.clearDiscordPresence() {
    val rpc = discordRpc ?: return
    if (!discordPresenceUp) return
    discordPresenceUp = false
    discordUpdateJob?.cancel()
    discordUpdateJob = scope.launch(Dispatchers.IO) {
        runCatching { rpc.close() }
    }
}

/** Submits a finished ListenBrainz listen, but only if the service is actually scrobbling. */
internal fun PlaybackService.submitListenBrainzFinished(song: Song, startMs: Long, durationMs: Long?) {
    val lbEnabled = AppSettings.scrobblingAvailable && AppSettings.listenBrainzEnabled.value
    val lbToken = AppSettings.listenBrainzToken.value
    if (!lbEnabled || lbToken.isBlank()) return
    val endMs = System.currentTimeMillis()
    scope.launch {
        ScrobbleRetry.submitListenBrainz(
            song = song,
            startMs = startMs,
            endMs = endMs,
            durationMs = durationMs,
            primaryArtistOnly = AppSettings.listenBrainzPrimaryArtistOnly.value,
        )
    }
}

/** Sends a ListenBrainz "now playing" update for the current track. */
internal fun PlaybackService.submitListenBrainzPlayingNow(song: Song, positionMs: Long, durationMs: Long?) {
    val lbEnabled = AppSettings.scrobblingAvailable && AppSettings.listenBrainzEnabled.value
    val lbToken = AppSettings.listenBrainzToken.value
    if (!lbEnabled || lbToken.isBlank()) return
    scope.launch {
        ListenBrainzManager.submitPlayingNow(lbToken, song, positionMs, durationMs, AppSettings.listenBrainzPrimaryArtistOnly.value)
    }
}

/** Queues a finished Resonance listen, but only if the service is actually scrobbling to a. */
internal fun PlaybackService.submitResonanceFinished(song: Song, startMs: Long, durationMs: Long?) {
    if (!isResonanceScrobbling()) return
    val endMs = System.currentTimeMillis()
    scope.launch {
        ScrobbleRetry.submitResonance(
            song = song,
            startMs = startMs,
            endMs = endMs,
            durationMs = durationMs,
            primaryArtistOnly = AppSettings.resonancePrimaryArtistOnly.value,
        )
    }
}

/** Sends a Resonance "now playing" update for the current track. */
internal fun PlaybackService.submitResonancePlayingNow(song: Song, positionMs: Long, durationMs: Long?) {
    if (!isResonanceScrobbling()) return
    val server = AppSettings.resonanceServer.value
    val username = AppSettings.resonanceUsername.value
    val apiKey = AppSettings.resonanceApiKey.value
    scope.launch {
        ResonanceManager.submitPlayingNow(
            server,
            username,
            apiKey,
            song,
            positionMs,
            durationMs,
            AppSettings.resonancePrimaryArtistOnly.value,
        )
    }
    scheduleResonanceThreshold(song, positionMs, durationMs)
}

/** Arms the percentage-threshold scrobble: once [AppSettings.resonanceThresholdPercent] of. */
internal fun PlaybackService.scheduleResonanceThreshold(song: Song, positionMs: Long, durationMs: Long?) {
    if (!isResonanceScrobbling()) return
    if (resonanceAlreadyCounted(listenBrainzStartMs)) return
    resonanceThresholdJob?.cancel()
    val thresholdMs =
        ResonanceManager.thresholdMs(
            durationMs ?: 0L,
            AppSettings.resonanceThresholdPercent.value,
        )
    if (thresholdMs < 0) {
        resonanceThresholdJob =
            scope.launch {
                delay(RESONANCE_THRESHOLD_RETRY_MS)
                val current = player?.currentMediaItem?.toSong() ?: return@launch
                if (current.videoId != song.videoId) return@launch
                scheduleResonanceThreshold(
                    current,
                    player?.currentPosition ?: 0L,
                    player?.duration?.takeIf { it > 0 },
                )
            }
        return
    }
    val remaining = thresholdMs - positionMs.coerceAtLeast(0L)
    if (remaining <= 0) {
        fireResonanceThreshold(song)
        return
    }
    resonanceThresholdJob =
        scope.launch {
            delay(remaining)
            val current = player?.currentMediaItem?.toSong()
            val pos = player?.currentPosition ?: 0L
            if (current?.videoId == song.videoId && pos >= thresholdMs) {
                fireResonanceThreshold(song)
            } else if (current?.videoId == song.videoId) {
                scheduleResonanceThreshold(song, pos, player?.duration?.takeIf { it > 0 })
            }
        }
}

internal fun PlaybackService.fireResonanceThreshold(song: Song) {
    val startMs = listenBrainzStartMs
    if (startMs <= 0L || resonanceAlreadyCounted(startMs)) return
    resonanceCountedStartMs = startMs
    submitResonanceFinished(song, startMs, listenBrainzDurationMs)
}

internal fun PlaybackService.isResonanceScrobbling(): Boolean =
    AppSettings.scrobblingAvailable &&
        AppSettings.resonanceEnabled.value &&
        ResonanceManager.isConfigured(
            AppSettings.resonanceServer.value,
            AppSettings.resonanceUsername.value,
            AppSettings.resonanceApiKey.value,
        )
