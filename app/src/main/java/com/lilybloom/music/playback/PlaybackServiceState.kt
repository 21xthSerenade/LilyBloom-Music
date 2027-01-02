package com.lilybloom.music.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.ShelfItem
import com.lilybloom.music.data.model.Song
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex

/** Android Auto browse caches, held off [PlaybackService] so its file stays readable. */
internal class PlaybackBrowseCacheState {
    internal val searchRanked = ConcurrentHashMap<String, List<SearchResult>>()

    internal val searchEmptyAt = ConcurrentHashMap<String, Long>()

    internal val songCache = ConcurrentHashMap<String, Song>()

    /** [YtMusicRepository.home] cached briefly for Android Auto's browse tree. */
    /** [YtMusicRepository.recents] cached for Android Auto's browse tree. */
    internal var cachedRecents: Pair<Long, List<Song>>? = null

    internal var cachedRecentsCookie: String? = null

    internal val recentsMutex = Mutex()

    internal val RECENTS_CACHE_TTL_MS = 30_000L

    /** [YtMusicRepository.quickPicks] cached for Android Auto's browse tree. */
    internal var cachedQuickPicks: Pair<Long, List<Song>>? = null

    internal var cachedQuickPicksCookie: String? = null

    internal val quickPicksMutex = Mutex()

    internal val QUICK_PICKS_CACHE_TTL_MS = 60_000L

    @Volatile internal var quickPicksFailedAt = Long.MIN_VALUE / 2

    /** [YtMusicRepository.browseSongs] for Liked Music cached for Android Auto's browse tree. */
    internal var cachedLiked: Pair<Long, List<Song>>? = null

    internal var cachedLikedCookie: String? = null

    internal var cachedLikedPage: YtMusicRepository.SongPage? = null

    internal val autoBrowseContexts = LinkedHashMap<String, AutoBrowseContext>()

    /** Explore's categories, per account; YouTube changes them rarely. */
    @Volatile internal var cachedExplore: Pair<String?, List<com.lilybloom.music.data.model.MoodGenreSection>>? = null

    internal val likedMutex = Mutex()

    internal val LIKED_CACHE_TTL_MS = 60_000L

    internal var cachedHome: Pair<Long, com.lilybloom.music.data.model.HomeFeed>? = null

    internal var cachedHomeCookie: String? = null

    internal val homeMutex = Mutex()

    internal val HOME_CACHE_TTL_MS = 60_000L

    internal val HOME_NETWORK_TIMEOUT_MS = 2_500L

    internal var cachedPlaylistCards: Pair<Long, List<ShelfItem>>? = null

    internal var cachedPlaylistCookie: String? = null

    internal val playlistsMutex = Mutex()

    internal val PLAYLISTS_CACHE_TTL_MS = 60_000L
}

internal val PlaybackService.searchRanked: ConcurrentHashMap<String, List<SearchResult>> get() = browseCacheState.searchRanked
internal val PlaybackService.searchEmptyAt: ConcurrentHashMap<String, Long> get() = browseCacheState.searchEmptyAt
internal val PlaybackService.songCache: ConcurrentHashMap<String, Song> get() = browseCacheState.songCache
internal var PlaybackService.cachedRecents: Pair<Long, List<Song>>?
    get() = browseCacheState.cachedRecents
    set(value) { browseCacheState.cachedRecents = value }
internal var PlaybackService.cachedRecentsCookie: String?
    get() = browseCacheState.cachedRecentsCookie
    set(value) { browseCacheState.cachedRecentsCookie = value }
internal val PlaybackService.recentsMutex: Mutex get() = browseCacheState.recentsMutex
internal val PlaybackService.RECENTS_CACHE_TTL_MS: Long get() = browseCacheState.RECENTS_CACHE_TTL_MS
internal var PlaybackService.cachedQuickPicks: Pair<Long, List<Song>>?
    get() = browseCacheState.cachedQuickPicks
    set(value) { browseCacheState.cachedQuickPicks = value }
internal var PlaybackService.cachedQuickPicksCookie: String?
    get() = browseCacheState.cachedQuickPicksCookie
    set(value) { browseCacheState.cachedQuickPicksCookie = value }
internal val PlaybackService.quickPicksMutex: Mutex get() = browseCacheState.quickPicksMutex
internal val PlaybackService.QUICK_PICKS_CACHE_TTL_MS: Long get() = browseCacheState.QUICK_PICKS_CACHE_TTL_MS
internal var PlaybackService.quickPicksFailedAt: Long
    get() = browseCacheState.quickPicksFailedAt
    set(value) { browseCacheState.quickPicksFailedAt = value }
internal var PlaybackService.cachedLiked: Pair<Long, List<Song>>?
    get() = browseCacheState.cachedLiked
    set(value) { browseCacheState.cachedLiked = value }
internal var PlaybackService.cachedLikedCookie: String?
    get() = browseCacheState.cachedLikedCookie
    set(value) { browseCacheState.cachedLikedCookie = value }
internal var PlaybackService.cachedLikedPage: YtMusicRepository.SongPage?
    get() = browseCacheState.cachedLikedPage
    set(value) { browseCacheState.cachedLikedPage = value }
internal val PlaybackService.autoBrowseContexts: LinkedHashMap<String, AutoBrowseContext> get() = browseCacheState.autoBrowseContexts
internal var PlaybackService.cachedExplore: Pair<String?, List<com.lilybloom.music.data.model.MoodGenreSection>>?
    get() = browseCacheState.cachedExplore
    set(value) { browseCacheState.cachedExplore = value }
internal val PlaybackService.likedMutex: Mutex get() = browseCacheState.likedMutex
internal val PlaybackService.LIKED_CACHE_TTL_MS: Long get() = browseCacheState.LIKED_CACHE_TTL_MS
internal var PlaybackService.cachedHome: Pair<Long, com.lilybloom.music.data.model.HomeFeed>?
    get() = browseCacheState.cachedHome
    set(value) { browseCacheState.cachedHome = value }
internal var PlaybackService.cachedHomeCookie: String?
    get() = browseCacheState.cachedHomeCookie
    set(value) { browseCacheState.cachedHomeCookie = value }
internal val PlaybackService.homeMutex: Mutex get() = browseCacheState.homeMutex
internal val PlaybackService.HOME_CACHE_TTL_MS: Long get() = browseCacheState.HOME_CACHE_TTL_MS
internal val PlaybackService.HOME_NETWORK_TIMEOUT_MS: Long get() = browseCacheState.HOME_NETWORK_TIMEOUT_MS
internal var PlaybackService.cachedPlaylistCards: Pair<Long, List<ShelfItem>>?
    get() = browseCacheState.cachedPlaylistCards
    set(value) { browseCacheState.cachedPlaylistCards = value }
internal var PlaybackService.cachedPlaylistCookie: String?
    get() = browseCacheState.cachedPlaylistCookie
    set(value) { browseCacheState.cachedPlaylistCookie = value }
internal val PlaybackService.playlistsMutex: Mutex get() = browseCacheState.playlistsMutex
internal val PlaybackService.PLAYLISTS_CACHE_TTL_MS: Long get() = browseCacheState.PLAYLISTS_CACHE_TTL_MS

/** Commands exposed as the secondary buttons on the media notification. */
internal class PlaybackSessionCommandsState {
    internal val boundedContextCommand = SessionCommand(ACTION_START_BOUNDED_CONTEXT, Bundle.EMPTY)

    internal val clearBoundedContextCommand = SessionCommand(ACTION_CLEAR_BOUNDED_CONTEXT, Bundle.EMPTY)

    internal val favoriteCommand = SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)

    internal val autoplayCommand = SessionCommand(ACTION_TOGGLE_AUTOPLAY, Bundle.EMPTY)

    internal val shuffleCommand = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)

    internal val startStationCommand = SessionCommand(ACTION_START_STATION, Bundle.EMPTY)

    internal val partyStartCommand = SessionCommand(ACTION_PARTY_START, Bundle.EMPTY)

    internal val partyLeaveCommand = SessionCommand(ACTION_PARTY_LEAVE, Bundle.EMPTY)

    internal val revertToOriginalCommand = SessionCommand(ACTION_REVERT_TO_ORIGINAL, Bundle.EMPTY)

    internal val swapToVersionCommand = SessionCommand(ACTION_SWAP_TO_VERSION, Bundle.EMPTY)

    internal val beginRadioQueueCommand = SessionCommand(ACTION_BEGIN_RADIO_QUEUE, Bundle.EMPTY)

    internal val commitRadioQueueCommand = SessionCommand(ACTION_COMMIT_RADIO_QUEUE, Bundle.EMPTY)

    internal val upgradeQualityCommand = SessionCommand(ACTION_UPGRADE_QUALITY, Bundle.EMPTY)

    internal val swapVersionCommand = SessionCommand(ACTION_SWAP_VERSION, Bundle.EMPTY)

    internal val cancelVersionSwapCommand =
        SessionCommand(ACTION_CANCEL_VERSION_SWAP, Bundle.EMPTY)

    internal val queueDragCommand = SessionCommand(ACTION_QUEUE_DRAG, Bundle.EMPTY)

    internal val queueMoveToUserCommand = SessionCommand(ACTION_QUEUE_MOVE_TO_USER, Bundle.EMPTY)

    internal val queueReplayHistoryCommand = SessionCommand(ACTION_QUEUE_REPLAY_HISTORY, Bundle.EMPTY)

    internal val queueMoveMutex = Mutex()

    internal val queueRemoveUndoCommand = SessionCommand(ACTION_QUEUE_REMOVE_WITH_UNDO, Bundle.EMPTY)

    internal val queueRemoveEntriesUndoCommand = SessionCommand(ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO, Bundle.EMPTY)

    internal val queueClearUndoCommand = SessionCommand(ACTION_QUEUE_CLEAR_WITH_UNDO, Bundle.EMPTY)

    internal val queueUndoCommand = SessionCommand(ACTION_QUEUE_UNDO, Bundle.EMPTY)
}

internal val PlaybackService.boundedContextCommand: SessionCommand get() = sessionCommandsState.boundedContextCommand
internal val PlaybackService.clearBoundedContextCommand: SessionCommand get() = sessionCommandsState.clearBoundedContextCommand
internal val PlaybackService.favoriteCommand: SessionCommand get() = sessionCommandsState.favoriteCommand
internal val PlaybackService.autoplayCommand: SessionCommand get() = sessionCommandsState.autoplayCommand
internal val PlaybackService.shuffleCommand: SessionCommand get() = sessionCommandsState.shuffleCommand
internal val PlaybackService.startStationCommand: SessionCommand get() = sessionCommandsState.startStationCommand
internal val PlaybackService.partyStartCommand: SessionCommand get() = sessionCommandsState.partyStartCommand
internal val PlaybackService.partyLeaveCommand: SessionCommand get() = sessionCommandsState.partyLeaveCommand
internal val PlaybackService.revertToOriginalCommand: SessionCommand get() = sessionCommandsState.revertToOriginalCommand
internal val PlaybackService.swapToVersionCommand: SessionCommand get() = sessionCommandsState.swapToVersionCommand
internal val PlaybackService.beginRadioQueueCommand: SessionCommand get() = sessionCommandsState.beginRadioQueueCommand
internal val PlaybackService.commitRadioQueueCommand: SessionCommand get() = sessionCommandsState.commitRadioQueueCommand
internal val PlaybackService.upgradeQualityCommand: SessionCommand get() = sessionCommandsState.upgradeQualityCommand
internal val PlaybackService.swapVersionCommand: SessionCommand get() = sessionCommandsState.swapVersionCommand
internal val PlaybackService.cancelVersionSwapCommand: SessionCommand
    get() = sessionCommandsState.cancelVersionSwapCommand
internal val PlaybackService.queueDragCommand: SessionCommand get() = sessionCommandsState.queueDragCommand
internal val PlaybackService.queueMoveToUserCommand: SessionCommand get() = sessionCommandsState.queueMoveToUserCommand
internal val PlaybackService.queueReplayHistoryCommand: SessionCommand get() = sessionCommandsState.queueReplayHistoryCommand
internal val PlaybackService.queueMoveMutex: Mutex get() = sessionCommandsState.queueMoveMutex
internal val PlaybackService.queueRemoveUndoCommand: SessionCommand get() = sessionCommandsState.queueRemoveUndoCommand
internal val PlaybackService.queueRemoveEntriesUndoCommand: SessionCommand get() = sessionCommandsState.queueRemoveEntriesUndoCommand
internal val PlaybackService.queueClearUndoCommand: SessionCommand get() = sessionCommandsState.queueClearUndoCommand
internal val PlaybackService.queueUndoCommand: SessionCommand get() = sessionCommandsState.queueUndoCommand
