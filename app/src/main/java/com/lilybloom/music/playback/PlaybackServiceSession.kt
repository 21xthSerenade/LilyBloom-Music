package com.lilybloom.music.playback

import android.os.Bundle
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.core.net.toUri
import androidx.media3.datasource.DataSpec
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaConstants
import com.lilybloom.music.playback.cast.CastPlayback
import com.lilybloom.music.playback.cast.CastStream
import com.lilybloom.music.R
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.canvas.CanvasRepository
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.auth.SignedIn
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.remote.RemoteArtworkStore
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.player.prefetchAutoMixArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException


/** Keeps Previous and Next in their places even while there is nowhere to go. */
internal fun PlaybackService.transportSlotReservations() = Bundle().apply {
    putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)
    putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)
}

internal fun PlaybackService.newSessionPlayer(player: Player, crossfade: CrossfadeController) = SessionPlayer(
    player,
    crossfade,
    onUserIntent = { invalidateQueueUndo(); partySync?.onLocalIntent() },
    onQueueUndoRouteChanged = { queueUndoRouteRevision++; invalidateQueueUndo() },
    onManualPlaybackState = { playing -> manuallyPaused = !playing },
    deferPlayToParty = { partySync?.shouldDeferPlay() == true },
    lockedTransport = { playing -> partySync?.onLockedTransport(playing) == true },
    cast = speakers,
    onShuffleRequest = { toggleShuffleFromSession() },
    onLockedRefusal = { reportPartyLocked() },
) { lastPublishedSubtitle }

/** Moves the controller-visible facade to the new deck. */
internal fun PlaybackService.switchSessionPlayer(player: Player, crossfade: CrossfadeController) {
    val next = newSessionPlayer(player, crossfade)
    updateLyricSubtitle()
    val facade = sessionFacade
    if (facade != null) {
        facade.switchTo(next)
    } else {
        val replacement = StableSessionPlayer(next, artwork = { squareStills(it) }, shownParameters = { carSpeed(it) }, reportOwnJumps = { !inCar })
        sessionFacade = replacement
        StableSessionPlayer.running = replacement
        mediaSession?.player = replacement
    }
}

/** The stream a Cast receiver can open for [item]. */
internal suspend fun PlaybackService.resolveForCast(item: MediaItem): CastStream? = withContext(Dispatchers.IO) {
    val uri = item.localConfiguration?.uri ?: return@withContext null
    val resolver = streamResolver ?: return@withContext null
    val resolved = DirectSourceGate.ungated { resolver.resolveDataSpec(DataSpec(uri)) }.uri
    if (resolved.scheme == "http" || resolved.scheme == "https") {
        CastStream(resolved.toString(), CastPlayback.mimeTypeOf(resolved))
    } else {
        val fallback = if (uri.scheme == "content" || uri.scheme == "file") {
            item.mediaId.takeIf { it.isNotBlank() }?.let { vid ->
                if (Downloads.saved.value.containsKey(vid)) "lilybloom://watch?v=$vid" else null
            }
        } else null
        if (fallback != null) {
            runCatching {
                DirectSourceGate.ungated { resolver.resolveDataSpec(DataSpec(fallback.toUri())) }.uri
                    .takeIf { it.scheme == "http" || it.scheme == "https" }
            }.getOrNull()?.let { url ->
                CastStream(url.toString(), CastPlayback.mimeTypeOf(url))
            }
        } else null
    }
}

internal fun PlaybackService.allowsAutoMixArtwork(generation: Long, mini: Boolean = false): Boolean =
    AppSettings.autoMixArtwork.value.allows(AppSettings.smartFadeEnabled.value, generation, mini)

internal fun PlaybackService.allowsAnyAutoMixArtwork(generation: Long): Boolean =
    allowsAutoMixArtwork(generation) || allowsAutoMixArtwork(generation, mini = true)

internal fun PlaybackService.prefetchAutoMixIncoming(item: MediaItem) {
    autoMixArtworkJob?.cancel()
    val uiVisible = androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState
        .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    val coverGeneration = AutoMixVisualFeed.state.value?.takeIf {
        uiVisible && it.phase == AutoMixVisualPhase.ARMED && allowsAnyAutoMixArtwork(it.generation)
    }?.generation
    autoMixArtworkGeneration = coverGeneration
    if (coverGeneration == null) return
    autoMixArtworkJob = scope.launch {
        val song = item.toSong()
        launch {
            if (allowsAutoMixArtwork(coverGeneration) &&
                AppSettings.animatedCanvas.value &&
                (AppSettings.meteredConnection.value != true || AppSettings.canvasOverCellular.value)
            ) {
                CanvasRepository.canvasFor(song)
            }
        }

        try {
            val artUrl = song.thumbnailUrl ?: if (
                song.videoId.startsWith("webdav:") || song.videoId.startsWith("smb:")
            ) {
                withContext(Dispatchers.IO) { RemoteArtworkStore.resolveArt(this@prefetchAutoMixIncoming, song) }
            } else {
                null
            }
            if (artUrl != null) {
                prefetchAutoMixArtwork(
                    this@prefetchAutoMixIncoming, artUrl, coverGeneration,
                    prepareCover = { allowsAutoMixArtwork(it) },
                    prepareMiniCover = { allowsAutoMixArtwork(it, mini = true) },
                ) { generation ->
                    AutoMixVisualFeed.pending(generation)?.phase == AutoMixVisualPhase.ARMED
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("LilyBloom Music", "AutoMix artwork prefetch failed", e)
        }
    }
}

internal fun PlaybackService.createCrossfadeController() = CrossfadeController(
        scope,
        active = { requireNotNull(player) },
        standby = { requireNotNull(spare) },
        onHandoff = { a, b -> adoptPlayer(a, b) },
        analysisFor = { item -> trackAnalyzer.analysisFor(item.mediaId) },
        requestAnalysis = { item, durationMs ->
            item.localConfiguration?.uri?.let { uri ->
                trackAnalyzer.request(item.mediaId, uri, durationMs / 1000.0)
            }
        },
        filters = object : TransitionFilters {
            override fun incoming(lowPassHz: Float, highPassHz: Float) =
                activeFilter.setCutoffs(lowPassHz, highPassHz)

            override fun outgoing(lowPassHz: Float, highPassHz: Float) =
                spareFilter.setCutoffs(lowPassHz, highPassHz)

            override fun incomingLeadMs(): Long = activeFilter.leadUs / 1000

            override fun outgoingLeadMs(): Long = spareFilter.leadUs / 1000

            override fun incomingEcho(delaySeconds: Float, send: Float, dry: Float) =
                activeFilter.setEcho(delaySeconds, send, dry)

            override fun outgoingEcho(delaySeconds: Float, send: Float, dry: Float) =
                spareFilter.setEcho(delaySeconds, send, dry)

            override fun parkEchoes() {
                transitionFilterA.parkEcho()
                transitionFilterB.parkEcho()
            }
        },
        analysisRunningFor = { item -> trackAnalyzer.isAnalysing(item.mediaId) },
        onArmIncoming = { item, nextId -> spareLoudness().track(item.mediaId, nextId) },
        onArmAutoMixIncoming = { prefetchAutoMixIncoming(it) },
        onBlendHeadroom = { trim ->
            loudnessA.setBlendTrim(trim)
            loudnessB.setBlendTrim(trim)
        },
        onSettled = {
            if (boundedEditState.hasPendingEdits) {
                scope.launch {
                    applyDeferredBoundedQueueEdit()
                }
            }
        },
        versionSwapActive = { versionSwapJob?.isActive == true },
        nextStreamReady = { item ->
            !MusicOnlyPlayback.wants(item) &&
                (!DirectSourceGate.isActive() || DirectSourceGate.isStreamReady(item))
        },
        mixWaveform = { item, durationMs, from, to, bins ->
            item.localConfiguration?.uri?.let { uri ->
                trackAnalyzer.mixWaveform(item.mediaId, uri, durationMs / 1000.0, from, to, bins)
            }
        },
        loopPortOf = { target ->
            when {
                target === player -> activeFilter.loop
                target === spare -> spareFilter.loop
                else -> null
            }
        },
        loopRegion = { item, durationMs, from, to, rate ->
            item.localConfiguration?.uri?.let { uri ->
                trackAnalyzer.loopRegion(item.mediaId, uri, durationMs / 1000.0, from, to, rate)
            }
        },
        syncedLines = { a, b -> loopMixLyrics(a, b) },
        loudnessGain = { loudnessGainFor(it) },
        onMixPositionJump = { wrapped -> activeSessionPlayer?.announceMixPosition(wrapped) },
    )

/** A track's synced lyrics for the loop mix, which lets a loop be vouched instrumental by. */
internal suspend fun PlaybackService.loopMixLyrics(item: MediaItem, durationMs: Long): List<LyricLine>? {
    if (!AppSettings.syncedLyrics.value) return null
    val song = item.toSong()
    return kotlinx.coroutines.withTimeoutOrNull(LOOP_MIX_LYRICS_TIMEOUT_MS) {
        song.localUri?.let { EmbeddedLyrics.forUri(this@loopMixLyrics, it) }
            ?.takeIf(EmbeddedLyrics::isSynced)
            ?: LyricsRepository.lyrics(
                videoId = song.videoId,
                title = song.title,
                artist = song.artist,
                durationMs = durationMs,
                album = song.albumName,
                sources = AppSettings.lyricsSources.value,
                order = AppSettings.lyricsSourceOrder.value,
            )?.lines
    }
}

/** Whether Like is offered for [item] — the player's own rule. */
internal fun PlaybackService.canLike(item: MediaItem?): Boolean =
    item != null && (item.toSong().localUri != null || SignedIn.state(this).value)

/** Whether [item] is liked, by whichever of the two records owns it. */
internal fun PlaybackService.isLiked(item: MediaItem?): Boolean {
    val song = item?.toSong() ?: return false
    return if (song.localUri != null) {
        OfflinePlaylists.isLiked(song)
    } else {
        LikeState.overrides.value[song.videoId] == LikeStatus.LIKE
    }
}

/** Favorite and Shuffle: the only actions shown on the phone notification. */
internal fun PlaybackService.notificationButtons(forCar: Boolean = false): List<CommandButton> {
    val liked = isLiked(player?.currentMediaItem)
    val favorite = if (!canLike(player?.currentMediaItem)) null else CommandButton.Builder(
        if (liked) CommandButton.ICON_STAR_FILLED else CommandButton.ICON_STAR_UNFILLED,
    )
        .setCustomIconResId(if (liked) R.drawable.ic_notification_star_filled else R.drawable.ic_notification_star)
        .setSessionCommand(favoriteCommand)
        .setSlots(CommandButton.SLOT_OVERFLOW)
        .setDisplayName(getString(if (liked) R.string.remove_from_liked else R.string.like))
        .build()
    val shuffleEnabled = QueueShuffle.enabled.value
    val shuffle = CommandButton.Builder(
        if (shuffleEnabled) {
            CommandButton.ICON_SHUFFLE_ON
        } else {
            CommandButton.ICON_SHUFFLE_OFF
        },
    )
        .setCustomIconResId(
            when {
                forCar && shuffleEnabled -> R.drawable.ic_auto_shuffle_on
                forCar || shuffleEnabled -> R.drawable.ic_notification_shuffle
                else -> R.drawable.ic_notification_shuffle_off
            },
        )
        .setSessionCommand(shuffleCommand)
        .setSlots(CommandButton.SLOT_OVERFLOW)
        .setDisplayName(getString(if (shuffleEnabled) R.string.shuffle_off else R.string.shuffle_on))
        .build()
    return listOfNotNull(favorite, shuffle)
}
