package com.lilybloom.music.playback

import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.playback.dsd.DsdExtractorsFactory
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.R
import com.lilybloom.music.data.OfflinePlaylists
import com.lilybloom.music.data.sources.SourceRegistry
import com.lilybloom.music.data.Http
import com.lilybloom.music.auth.SignedIn
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.NerdStats
import com.lilybloom.music.data.TrackLog
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.permits
import com.lilybloom.music.data.sources.SourceKind
import com.lilybloom.music.data.sources.SourceResolver
import com.lilybloom.music.data.sources.SourceStream
import com.lilybloom.music.data.sources.StreamFormat
import com.lilybloom.music.playback.smart.AutomixAnalysisSource
import com.lilybloom.music.ui.player.KaraokeStatus
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.widget.MediaWidget
import com.lilybloom.music.widget.MediaWidgetSnapshot
import com.lilybloom.music.wear.WearBridge
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException

internal fun PlaybackService.createService() {
    if (com.lilybloom.music.data.innertube.Innertube.cookie == null) {
        com.lilybloom.music.data.innertube.Innertube.cookie = com.lilybloom.music.auth.AuthStore(this).cookie
    }

    NerdStats.forgetLastSession()
    localBitrateCache.clear()
    measuredBitrateCache.clear()
    QualityUpgrade.forgetLastSession()

    ensurePlaybackChannel()
    setMediaNotificationProvider(
        ambientNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.playback_channel_name)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notification_logo) },
        ),
    )
    if (com.lilybloom.music.lockscreen.AmbientPreferences.isEnabled(this)) {
        AmbientFullScreen.ensureChannel(this)
    }
    androidx.core.content.ContextCompat.registerReceiver(
        this,
        ambientScreenReceiver,
        android.content.IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        },
        androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
    )

    scope.launch {
        QueueShuffle.enabled
            .collectLatest { enabled ->
                refreshCustomLayouts()
                publishWidgetState()
                activeSessionPlayer?.onShuffleChanged(enabled)
            }
    }
    scope.launch {
        WearBridge.watchSession.collect { onWatch ->
            setForegroundServiceTimeoutMs(
                if (onWatch) WATCH_SESSION_FOREGROUND_MS else DEFAULT_FOREGROUND_SERVICE_TIMEOUT_MS,
            )
        }
    }
    scope.launch {
        combine(AppSettings.karaokeEnabled, AppSettings.karaokeMix) { _, _ -> }.collectLatest {
            syncKaraoke()
            while (AppSettings.karaokeEnabled.value) {
                publishKaraoke()
                delay(KARAOKE_TICK_MS)
            }
            AppSettings.karaokeStatus.value = KaraokeStatus.Off
        }
    }
    scope.launch {
        SignedIn.state(this)
            .drop(1)
            .collectLatest {
                refreshCustomLayouts()
                publishWidgetState()
            }
    }
    scope.launch {
        LikeState.overrides
            .map { it[player?.currentMediaItem?.mediaId] }
            .distinctUntilChanged()
            .collectLatest {
                refreshCustomLayouts()
                publishWidgetState()
            }
    }
    scope.launch {
        OfflinePlaylists.liked
            .map { liked -> player?.currentMediaItem?.toSong()?.localUri?.let { it in liked } }
            .distinctUntilChanged()
            .collectLatest {
                refreshCustomLayouts()
                publishWidgetState()
            }
    }

    bluetoothTracker.start()
    scope.launch {
        bluetoothTracker.telemetry
            .map { it.copy(lastUpdatedMs = 0L, selectableCodecs = emptyList()) }
            .distinctUntilChanged()
            .collect { requestOutputReconfiguration() }
    }
    scope.launch {
        var previous = AppSettings.effectiveAudioQuality
        combine(
            AppSettings.audioQualityWifi,
            AppSettings.audioQualityCellular,
            AppSettings.meteredConnection,
            AppSettings.streamCeilingOverride,
        ) { _, _, _, _ -> AppSettings.effectiveAudioQuality }
            .distinctUntilChanged()
            .collect { ceiling ->
                val lost = SourceKind.entries.filter { previous.permits(it) && !ceiling.permits(it) }
                previous = ceiling
                if (lost.isNotEmpty()) onCeilingLowered(ceiling, lost)
            }
    }

    val streamResolver = ResolvingDataSource.Resolver { dataSpec ->
        val about = TrackLog.about(mediaIdIn(dataSpec.uri))
        if (dataSpec.uri.authority == "source") {
            mediaIdIn(dataSpec.uri)?.let { id -> runBlocking(about) { DirectSourceGate.awaitOpen(id) } }
            val directYouTube =
                dataSpec.uri.getQueryParameter(DIRECT_YOUTUBE_PARAMETER) == "1"
            val stream = runBlocking(about) {
                withTimeout(RESOLVE_TIMEOUT_MS) {
                    if (directYouTube) {
                        SourceResolver.youtubeFallback(SourceResolver.targetIn(dataSpec.uri))
                    } else {
                        SourceResolver.resolve(dataSpec.uri)
                    }
                }
            } ?: throw java.io.IOException(
                if (directYouTube) {
                    "No YouTube audio fallback matched ${dataSpec.uri.getQueryParameter("n")}"
                } else {
                    "No enabled source could serve ${dataSpec.uri.getQueryParameter("n")}"
                },
            )
            val configId = dataSpec.uri.getQueryParameter("s")
            val sourceName = if (directYouTube) {
                "YouTube"
            } else {
                stream.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
                    ?: configId?.let { SourceRegistry.config(it)?.displayName }
                    ?: "Source"
            }
            val trackParam = dataSpec.uri.getQueryParameter("t")
            val fullMediaId = mediaIdIn(dataSpec.uri)
            NerdStats.onSourceStream(fullMediaId ?: trackParam, stream.format, sourceName)
            if (fullMediaId != null) {
                NerdStats.recordSource(fullMediaId, sourceName)
            }
            NerdStats.recordSource(trackParam, sourceName)
            return@Resolver dataSpec.buildUpon()
                .setUri(Uri.parse(stream.url))
                .setHttpRequestHeaders(
                    if (directYouTube) StreamResolver.mediaHeadersFor(stream.url)
                    else stream.headers,
                )
                .build()
        }
        val videoId = dataSpec.uri.getQueryParameter("v")
            ?: return@Resolver dataSpec
        val analysisRead = AutomixAnalysisSource.requestsYouTubeOpus(
            dataSpec.uri.getQueryParameter(AutomixAnalysisSource.OPUS_QUERY_PARAMETER),
        )
        if (!analysisRead) runBlocking(about) { DirectSourceGate.awaitOpen(videoId) }
        if (dataSpec.uri.getQueryParameter(DIRECT_YOUTUBE_PARAMETER) == "1") {
            QualityUpgrade.forget(videoId)
            StreamChoice.forget(videoId)
            NerdStats.clearDeclared(videoId)
            NerdStats.recordSource(videoId, "YouTube")
            val streamUrl = try {
                runBlocking(about) {
                    withTimeout(RESOLVE_TIMEOUT_MS) { StreamResolver.resolve(videoId) }
                }
            } catch (e: TimeoutCancellationException) {
                throw java.io.IOException("Direct YouTube resolution timed out for $videoId", e)
            }
            val headers = StreamResolver.mediaHeadersFor(streamUrl)
            TrackLog.d("LilyBloom Music", "serving original YouTube version for $videoId", about = videoId)
            return@Resolver dataSpec.buildUpon()
                .setUri(Uri.parse(streamUrl))
                .setHttpRequestHeaders(headers)
                .build()
        }
        if (analysisRead) {
            NerdStats.recordSource(videoId, "YouTube")
            val streamUrl = try {
                runBlocking(about) {
                    withTimeout(RESOLVE_TIMEOUT_MS) { StreamResolver.resolve(videoId) }
                }
            } catch (e: TimeoutCancellationException) {
                throw java.io.IOException("Automix Opus resolution timed out for $videoId", e)
            }
            val headers = StreamResolver.mediaHeadersFor(streamUrl)
            return@Resolver dataSpec.buildUpon()
                .setUri(Uri.parse(streamUrl))
                .setHttpRequestHeaders(headers)
                .build()
        }
        QualityUpgrade.forcedStream(dataSpec.uri)?.let { upgraded ->
            val proving = QualityUpgrade.isAuditioning(videoId)
            val sourceName = upgraded.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
                ?: "Upgrade"
            if (!proving) {
                NerdStats.onSourceStream(videoId, upgraded.format, sourceName)
                NerdStats.recordSource(videoId, sourceName)
            }
            TrackLog.d(
                "LilyBloom Music",
                "${if (proving) "auditioning" else "serving"} upgraded $videoId " +
                    "from ${Uri.parse(upgraded.url).host} " +
                    "at ${dataSpec.position} (${upgraded.format.summary})",
                about = videoId,
            )
            return@Resolver dataSpec.buildUpon()
                .setUri(Uri.parse(upgraded.url))
                .setHttpRequestHeaders(upgraded.headers)
                .build()
        }
        StreamChoice.of(videoId)?.let { serving ->
            val sourceName = serving.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
                ?: if (StreamChoice.isSubstitute(videoId)) "Module" else "YouTube"
            if (serving.format != StreamFormat()) {
                NerdStats.onSourceStream(videoId, serving.format, sourceName)
            }
            NerdStats.recordSource(videoId, sourceName)
            if (!DirectSourceGate.isActive() &&
                StreamChoice.isSubstitute(videoId) &&
                serving.format.isLossless != true &&
                QualityUpgrade.couldStillUpgrade(videoId, dataSpec.uri)
            ) {
                val pending = QualityUpgrade.settledForLess(
                    mediaId = videoId,
                    target = SourceResolver.targetIn(dataSpec.uri),
                    playing = serving.format,
                    servedBy = serving.sourceConfigId,
                )
                if (!pending) NerdStats.onLosslessRaceEnd(videoId)
            }
            return@Resolver dataSpec.buildUpon()
                .setUri(Uri.parse(serving.url))
                .setHttpRequestHeaders(serving.headers)
                .build()
        }
        if (!SourceResolver.canSubstituteForYouTube()) {
            val streamUrl = try {
                runBlocking(about) {
                    withTimeout(RESOLVE_TIMEOUT_MS) { StreamResolver.resolve(videoId) }
                }
            } catch (e: TimeoutCancellationException) {
                throw java.io.IOException("Stream resolution timed out for $videoId", e)
            }
            val headers = StreamResolver.mediaHeadersFor(streamUrl)
            NerdStats.recordSource(videoId, "YouTube")
            StreamChoice.remember(videoId, SourceStream(streamUrl, headers = headers), substituted = false)
            return@Resolver dataSpec.buildUpon()
                .setUri(Uri.parse(streamUrl))
                .setHttpRequestHeaders(headers)
                .build()
        }
        if (AudioCache.heldByYouTube(dataSpec.key ?: AudioCache.cacheKeyOf(dataSpec.uri))) {
            val streamUrl = try {
                runBlocking(about) {
                    withTimeout(RESOLVE_TIMEOUT_MS) { StreamResolver.resolve(videoId) }
                }
            } catch (e: TimeoutCancellationException) {
                throw java.io.IOException("Stream resolution timed out for $videoId", e)
            }
            val headers = StreamResolver.mediaHeadersFor(streamUrl)
            NerdStats.recordSource(videoId, "YouTube")
            StreamChoice.remember(videoId, SourceStream(streamUrl, headers = headers), substituted = false)
            if (QualityUpgrade.couldStillUpgrade(videoId, dataSpec.uri)) {
                val pending = QualityUpgrade.settledForLess(
                    mediaId = videoId,
                    target = SourceResolver.targetIn(dataSpec.uri),
                    playing = NerdStats.pickedBitrateKbps(videoId)?.let { StreamFormat(kbps = it) },
                )
                if (!pending) NerdStats.onLosslessRaceEnd(videoId)
            }
            return@Resolver dataSpec.buildUpon()
                .setUri(Uri.parse(streamUrl))
                .setHttpRequestHeaders(headers)
                .build()
        }
        val won = runBlocking(about) {
            resolveWithModulePriority(
                videoId = videoId,
                target = SourceResolver.targetIn(dataSpec.uri),
            )
        }
        when (won) {
            is Resolved.Module -> {
                val sourceName = won.stream.sourceConfigId?.let { SourceRegistry.config(it)?.displayName }
                    ?: "Module"
                NerdStats.onSourceStream(videoId, won.stream.format, sourceName)
                NerdStats.recordSource(videoId, sourceName)
                StreamChoice.remember(videoId, won.stream, substituted = true)
                dataSpec.buildUpon()
                    .setUri(Uri.parse(won.stream.url))
                    .setHttpRequestHeaders(won.stream.headers)
                    .build()
            }
            is Resolved.YouTube -> {
                NerdStats.recordSource(videoId, "YouTube")
                val headers = StreamResolver.mediaHeadersFor(won.url)
                StreamChoice.remember(videoId, SourceStream(won.url, headers = headers), substituted = false)
                dataSpec.buildUpon()
                    .setUri(Uri.parse(won.url))
                    .setHttpRequestHeaders(headers)
                    .build()
            }
        }
    }

    this.streamResolver = streamResolver

    val resolvingFactory = ResolvingDataSource.Factory(
        ChunkedDataSource.Factory(OkHttpDataSource.Factory(Http.client), STREAM_CHUNK_BYTES),
    ) { dataSpec ->
        streamResolver.resolveDataSpec(dataSpec).also { resolved ->
            mediaIdIn(dataSpec.uri)?.let { StreamContainer.served(it, resolved.uri.toString()) }
            AudioCache.recordServed(dataSpec, resolved.uri.toString())
        }
    }
    val defaultDataSourceFactory = SmbDataSource.RoutingFactory(
        DefaultDataSource.Factory(this, resolvingFactory),
    )
    AudioCache.setUpstream(defaultDataSourceFactory)
    mediaSourceFactory = DefaultMediaSourceFactory(
        MusicOnlyPlayback.holdingFactory(AudioCache.playbackFactory(defaultDataSourceFactory)),
        DsdExtractorsFactory(),
    )
        .setLoadErrorHandlingPolicy(PermanentAwareLoadErrorPolicy())
    WearBridge.attachStreams(AudioCache.playbackFactory(defaultDataSourceFactory))

    configuredFloatOutput = shouldEnableFloatOutput()
    val exoPlayer = buildPlayer(
        spatialAudioProcessorA,
        equalizerProcessorA,
        transitionFilterA,
        loudnessA,
        karaokeA,
        ownsSession = true,
    )
    val sparePlayer = buildPlayer(
        spatialAudioProcessorB,
        equalizerProcessorB,
        transitionFilterB,
        loudnessB,
        karaokeB,
        ownsSession = false,
    )
    player = exoPlayer
    spare = sparePlayer
    sparePlayer.audioSessionId = exoPlayer.audioSessionId
    audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        ?.filter({ isBluetoothAudioOutput(it) })
        ?.mapTo(connectedBluetoothSinks) { it.id }
    audioManager?.registerAudioDeviceCallback(outputDeviceCallback, null)
    applyOutputRoute()

    AppSettings.audioSessionId.value = exoPlayer.audioSessionId
    applySettings(exoPlayer)
    applySettings(sparePlayer)
    observeSettings()
    observeScrobbling()
    observeDiscord()
    watchSleepTimer()
    val restored = if (PartyPersonalQueueStash.hasStash()) {
        val stashed = PartyPersonalQueueStash.load()
        PartyPersonalQueueStash.clear()
        if (stashed != null && stashed.songs.isNotEmpty()) {
            persistedQueueStart = 0
            exoPlayer.setMediaItems(stashed.songs.map { it.toMediaItem() }, stashed.index, stashed.positionMs)
            true
        } else {
            restoreLastQueue(exoPlayer)
        }
    } else {
        restoreBoundedQueueOrLast(exoPlayer)
    }
    if (restored) {
        publishWidgetState()
    } else {
        MediaWidgetSnapshot.save(this, MediaWidgetSnapshot.EMPTY)
        MediaWidget.refresh(this)
    }
    lastRepeatMode = exoPlayer.repeatMode
    exoPlayer.addListener(playbackListener)
    partySync = PartySync(scope) { player }.also { it.start() }
    scope.launch {
        ListenTogether.state
            .map { state -> Triple(state.code, state.playback.autoplayEnabled, autoplaySupplierId(state)) }
            .distinctUntilChanged()
            .collectLatest { (code, enabled, supplierId) ->
                if (code != null && enabled && supplierId == ListenTogether.state.value.you?.memberId) {
                    autoplayLoadJob?.cancel()
                    autoplayLoadJob = null
                    autoplaySeed = null
                    loadAutoplayForCurrentTrack()
                }
            }
    }
    androidx.core.content.ContextCompat.registerReceiver(
        this,
        carConnectionReceiver,
        android.content.IntentFilter(CAR_CONNECTION_UPDATED),
        androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
    )
    refreshCarConnection()
    scope.launch {
        ListenTogether.state
            .map { s ->
                listOf(s.code, s.maxMembers, s.connection == ListenTogether.Connection.LIVE) +
                    s.members.map { listOf(it.memberId, it.displayName, it.connected, it.isHost, it.avatarUrl) }
            }
            .distinctUntilChanged()
            .collect {
                mediaSession?.notifyChildrenChanged(MEDIA_MORE_ID, Int.MAX_VALUE, null)
                mediaSession?.notifyChildrenChanged(MEDIA_PARTY_ID, Int.MAX_VALUE, null)
                mediaSession?.notifyChildrenChanged(MEDIA_PARTY_LISTENERS_ID, Int.MAX_VALUE, null)
            }
    }
    scope.launch {
        var wasInParty = ListenTogether.state.value.inParty
        ListenTogether.state
            .map { it.inParty }
            .distinctUntilChanged()
            .collect { inParty ->
                if (wasInParty && !inParty) rebuildBoundedContextAfterParty()
                partyLeaveArmedUntil = 0L
                refreshCustomLayouts()
                mediaSession?.notifyChildrenChanged(MEDIA_MORE_ID, Int.MAX_VALUE, null)
                wasInParty = inParty
            }
    }
    loadAutoplayForCurrentTrack()

    exoPlayer.addAnalyticsListener(formatListener)

    reportProgress()
    watchDirectWindow()

    val controller = createCrossfadeController()
    crossfade = controller
    QueueShuffle.isCrossfadeTransitioning = { crossfade?.isTransitioning() == true }
    controller.start()

    val initialSessionPlayer = newSessionPlayer(exoPlayer, controller)
    val facade = StableSessionPlayer(initialSessionPlayer, artwork = { squareStills(it) }, shownParameters = { carSpeed(it) }, reportOwnJumps = { !inCar })
    sessionFacade = facade
    StableSessionPlayer.running = facade
    mediaSession = MediaLibrarySession.Builder(
        this,
        facade,
        createMediaLibraryCallback(),
    )
        .setId(SESSION_ID)
        .setSessionActivity(sessionActivity())
        .setSessionExtras(transportSlotReservations())
        .setPeriodicPositionUpdateEnabled(false)
        .build()
    refreshCustomLayouts()

    CastController.ensureStarted(this)
    com.lilybloom.music.floating.FloatingLyricsController.ensureStarted(this)
    CastController.attach(castPlayback)
}

