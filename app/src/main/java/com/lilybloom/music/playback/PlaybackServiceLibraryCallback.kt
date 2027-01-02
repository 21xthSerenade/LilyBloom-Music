package com.lilybloom.music.playback

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.guava.future
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.R
import com.lilybloom.music.data.model.NOTIFICATION_ART_PX
import com.lilybloom.music.data.model.isUnresolvedSpotify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

/** Handles browsing and content resolution for Android Auto and other MediaBrowser clients. */
internal fun PlaybackService.createMediaLibraryCallback(): MediaLibrarySession.Callback = object : MediaLibrarySession.Callback {

    /** A song tapped in the car's queue plays, as it does in every other car music app. */
    override fun onPlayerInteractionFinished(
        session: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        playerCommands: Player.Commands,
    ) {
        if (playerCommands.contains(Player.COMMAND_SEEK_TO_MEDIA_ITEM) &&
            (session.isAutoCompanionController(controllerInfo) || session.isAutomotiveController(controllerInfo)) &&
            !session.player.playWhenReady
        ) {
            session.player.play()
        }
    }

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        if (!isControllerAllowed(
                packageName = controller.packageName,
                ownPackage = packageName,
                trusted = controller.isTrusted,
                automotive = session.isAutomotiveController(controller),
                autoCompanion = session.isAutoCompanionController(controller),
                mediaControlGranted = holdsMediaControlGrant(controller),
            )
        ) {
            return MediaSession.ConnectionResult.reject()
        }
        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
            .buildUpon()
            .add(favoriteCommand)
            .add(boundedContextCommand)
            .add(clearBoundedContextCommand)
            .add(autoplayCommand)
            .add(shuffleCommand)
            .add(startStationCommand)
            .add(partyStartCommand)
            .add(partyLeaveCommand)
            .add(revertToOriginalCommand)
            .add(swapToVersionCommand)
            .add(beginRadioQueueCommand)
            .add(commitRadioQueueCommand)
            .add(upgradeQualityCommand)
            .add(swapVersionCommand)
            .add(cancelVersionSwapCommand)
            .add(queueDragCommand)
            .add(queueMoveToUserCommand)
            .add(queueReplayHistoryCommand)
            .add(queueRemoveUndoCommand)
            .add(queueRemoveEntriesUndoCommand)
            .add(queueClearUndoCommand)
            .add(queueUndoCommand)
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
            .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
            .setAvailableSessionCommands(sessionCommands)
            .build()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        return libraryCustomCommand(session, controller, customCommand, args)
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val isRecent = params?.isRecent == true ||
            params?.extras?.getBoolean("android.service.media.extra.RECENT") == true ||
            params?.extras?.getBoolean("androidx.media.MediaBrowserCompat.EXTRA_RECENT") == true

        val rootId = if (isRecent) MEDIA_RESUME_ID else MEDIA_ROOT_ID
        (params?.extras?.getInt(MEDIA_ART_SIZE_HINT, 0)?.takeIf { it > 0 }
            ?: params?.extras?.getInt(AUTO_BROWSER_ICON_SIZE, 0)?.takeIf { it > 0 })?.let {
            CarArtwork.sizePx = it.coerceIn(NOTIFICATION_ART_PX, CarArtwork.MAX_SIZE_PX)
        }
        val rootExtras = buildContentStyleBundle(
            CONTENT_STYLE_GRID_ITEM_HINT_VALUE,
            CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
        )
        val rootItem = MediaItem.Builder()
            .setMediaId(rootId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(getString(R.string.app_name))
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .setExtras(rootExtras)
                    .build(),
            )
            .build()
        val rootParams = LibraryParams.Builder()
            .setExtras(rootExtras)
            .setRecent(isRecent)
            .build()
        if (!isRecent) scope.launch(Dispatchers.IO) {
            try {
                cachedHomeFeed()
                cachedQuickPicksSongs()
            } catch (_: Exception) {}
        }

        return Futures.immediateFuture(LibraryResult.ofItem(rootItem, rootParams))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = libraryGetChildren(session, browser, parentId, page, pageSize, params)

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = libraryGetItem(session, browser, mediaId)

    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = libraryPlaybackResumption(mediaSession, controller, isForPlayback)

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = librarySearch(session, browser, query, params)

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = libraryGetSearchResult(session, browser, query, page, pageSize, params)

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
        try {
            setMediaItemsFor(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: PlayedInPlaceException) {
            throw e
        } catch (e: Exception) {
            if (e is PartyLockedException) {
                reportPartyLocked()
                throw e
            }
            reportCarError(
                getString(
                    when (e) {
                        is ExpiredBrowseContextException -> R.string.auto_unavailable_subtitle
                        is NothingToPlayException -> R.string.no_results
                        else -> R.string.auto_unavailable_title
                    },
                ),
            )
            throw e
        }
    }

    private suspend fun setMediaItemsFor(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): MediaSession.MediaItemsWithStartPosition {
        val selected = (if (startIndex in mediaItems.indices) mediaItems[startIndex] else null)
            ?: mediaItems.singleOrNull()
            ?: mediaItems.firstOrNull { it.mediaId.startsWith("auto-browse:") || it.mediaId.startsWith(AUTO_SHUFFLE_PREFIX) }
        if (selected?.mediaId == MEDIA_RESUME_ID ||
            (
                mediaItems.size == 1 && selected?.mediaId.isNullOrEmpty() &&
                    selected?.requestMetadata?.searchQuery.isNullOrBlank() &&
                    selected?.requestMetadata?.mediaUri == null && selected?.localConfiguration == null
                )
        ) {
            val restarted = withContext(Dispatchers.Main) {
                val active = mediaSession.player
                if (active.mediaItemCount == 0) return@withContext null
                if (active.playbackState == Player.STATE_ENDED && selected?.mediaId != MEDIA_RESUME_ID) {
                    restartEndedContext()?.let { return@withContext it }
                    active.seekToDefaultPosition(0)
                }
                androidx.media3.common.util.Util.handlePlayButtonAction(active)
                throw PlayedInPlaceException()
            }
            if (restarted != null) return restarted
            return onPlaybackResumption(mediaSession, controller, isForPlayback = true).await()
                .also { if (it.mediaItems.isEmpty()) throw NothingToPlayException() }
        }
        if (controller.packageName != packageName && ListenTogether.state.value.controlsLocked) {
            throw PartyLockedException()
        }
        val shuffleAll = selected?.mediaId?.startsWith(AUTO_SHUFFLE_PREFIX) == true
        if (selected?.mediaId?.startsWith("auto-browse:") == true || shuffleAll) {
            val (context, index) = try {
                if (shuffleAll) autoShuffleSelection(selected!!.mediaId) else autoBrowseSelection(selected!!.mediaId)
            } catch (expired: ExpiredBrowseContextException) {
                val fresh = refreshedRow(mediaSession, controller, selected!!.mediaId) ?: throw expired
                return setMediaItemsFor(mediaSession, controller, listOf(fresh), 0, startPositionMs)
            }
            require(!context.page.songs[index].isUnresolvedSpotify) { "Selected track is unavailable" }
            val bounded = withContext(Dispatchers.Main) {
                if (context.cookie != null && context.cookie != com.lilybloom.music.data.innertube.Innertube.identity) throw ExpiredBrowseContextException()
                if (shuffleAll) QueueShuffle.enableForNextQueue()
                if (CastController.state.value.casting || castPlayback.active) return@withContext null
                val token = BoundedContextRequests.put(
                    BoundedContextRequests.Request(
                        songs = context.page.songs,
                        startIndex = index,
                        source = context.source,
                        continuationToken = context.page.continuation,
                        shuffle = QueueShuffle.enabled.value,
                    ),
                )
                val request = checkNotNull(BoundedContextRequests.take(token))
                val result = prepareBoundedContext(request)
                if (result == null) {
                    BoundedContextRequests.discard(token)
                    error("Player unavailable or browse context contains no playable tracks")
                }
                MediaSession.MediaItemsWithStartPosition(
                    result.mediaItems, result.startIndex, startPositionMs.coerceAtLeast(0L),
                )
            }
            if (bounded != null) return bounded
            val songs = context.page.songs
            val castIndex = if (shuffleAll) 0 else (0 until index).count { !songs[it].isUnresolvedSpotify }
            val items = songs.filterNot { it.isUnresolvedSpotify }.map { it.toMediaItem() }
                .let { if (shuffleAll) it.shuffled() else it }
            withContext(Dispatchers.Main) { clearBoundedContext() }
            return MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(items), castIndex, startPositionMs.coerceAtLeast(0L),
            )
        }
        val resolved = resolveMediaItems(mediaItems)
        if (resolved.isEmpty()) throw NothingToPlayException()
        if (controller.packageName != packageName) {
            withContext(Dispatchers.Main) { clearBoundedContext() }
        }
        val validIndex = startIndex.coerceIn(0, (resolved.size - 1).coerceAtLeast(0))
        return MediaSession.MediaItemsWithStartPosition(
            ImmutableList.copyOf(resolved),
            validIndex,
            startPositionMs.coerceAtLeast(0L),
        )
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> = scope.future(Dispatchers.IO) {
        resolveMediaItems(mediaItems).also {
            if (it.isEmpty() && mediaItems.isNotEmpty()) {
                val first = mediaItems.first()
                reportCarError(
                    getString(
                        when {
                            !first.requestMetadata.searchQuery.isNullOrBlank() -> R.string.no_results
                            first.mediaId.startsWith("playlist:") || first.mediaId.startsWith("browse:") ->
                                R.string.auto_empty_playlists_subtitle
                            else -> R.string.auto_unavailable_subtitle
                        },
                    ),
                )
            }
        }
    }

    /** [mediaId]'s row again, from its list loaded afresh under the account signed in now. */
    private suspend fun refreshedRow(session: MediaSession, controller: MediaSession.ControllerInfo, mediaId: String): MediaItem? {
        val library = session as? MediaLibrarySession ?: return null
        val shuffle = parseAutoShuffleId(mediaId)
        val row = parseAutoBrowseRowId(mediaId)
        val rows = (shuffle?.second ?: row?.parentId)?.let { parent ->
            runCatching { onGetChildren(library, controller, parent, 0, Int.MAX_VALUE, null).await().value }.getOrNull()
        }.orEmpty()
        if (shuffle != null) return rows.firstOrNull { parseAutoShuffleId(it.mediaId) != null }
        val videoId = row?.videoId ?: return null
        return rows.firstOrNull { parseAutoBrowseRowId(it.mediaId)?.videoId == videoId }
            ?: songCache[videoId]?.toMediaItem()
    }

}
