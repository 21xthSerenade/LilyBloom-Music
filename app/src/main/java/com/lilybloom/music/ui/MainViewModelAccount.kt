package com.lilybloom.music.ui

import androidx.lifecycle.viewModelScope
import com.lilybloom.music.auth.AuthStore
import com.lilybloom.music.auth.GoogleAccountSession
import com.lilybloom.music.auth.YouTubeProfile
import com.lilybloom.music.auth.profileId
import com.lilybloom.music.auth.sessionId
import com.lilybloom.music.auth.adjacentProfile
import com.lilybloom.music.data.LikeState
import com.lilybloom.music.data.YtMusicRepository
import android.util.Log
import kotlinx.coroutines.flow.first
import com.lilybloom.music.data.innertube.Innertube
import com.lilybloom.music.data.innertube.StreamResolver
import com.lilybloom.music.auth.CapturedSession
import com.lilybloom.music.auth.WebSessionMode
import com.lilybloom.music.auth.BrowserSession
import com.lilybloom.music.data.model.AccountChannel
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.UiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch

/** Sets (or clears) the thumbs rating on [videoId]. */
internal fun MainViewModel.setLikeImpl(videoId: String, status: LikeStatus) {
    if (!requireSignIn()) return
    val previous = likeStatusOf(videoId)
    if (previous == status) return
    LikeState.set(videoId, status)
    viewModelScope.launch {
        YtMusicRepository.rate(videoId, status).fold(
            onSuccess = {
                libraryStale = true
                if (status != LikeStatus.LIKE) dropFromLikedLists(videoId)
                val unliked = previous == LikeStatus.LIKE &&
                    status == LikeStatus.INDIFFERENT
                if (unliked) forgetFromLibrary(videoId)
            },
            onFailure = {
                LikeState.set(videoId, previous)
            },
        )
    }
}

/** Takes an un-liked track out of the library as well, and reports whether it did. */
internal suspend fun MainViewModel.forgetFromLibrary(videoId: String): Boolean {
    val menu = YtMusicRepository.songMenu(videoId).getOrNull() ?: return false
    val token = menu.removeFromLibraryToken?.takeIf { menu.inLibrary } ?: return false
    if (YtMusicRepository.setLibraryStatus(token).isFailure) return false
    _songMenu.value = _songMenu.value?.copy(inLibrary = false)
    return true
}

/** Takes an un-liked track out of the lists that exist *because* it was liked. */
internal fun MainViewModel.dropFromLikedLists(videoId: String) {
    val library = (_library.value as? UiState.Success)?.data
    if (library != null && library.likedSongs.any { it.videoId == videoId }) {
        _library.value = UiState.Success(
            library.copy(likedSongs = library.likedSongs.filterNot { it.videoId == videoId }),
        )
    }
    _detailStack.value = _detailStack.value.map { page ->
        val songs = (page.songs as? UiState.Success)?.data
        if (page.browseId != YtMusicRepository.LIKED_MUSIC || songs == null) {
            page
        } else {
            page.copy(songs = UiState.Success(songs.filterNot { it.videoId == videoId }))
        }
    }
}

/** The heart: liked becomes neutral, anything else becomes liked. */
internal fun MainViewModel.toggleLikeImpl(videoId: String) = setLike(
    videoId,
    if (likeStatusOf(videoId) == LikeStatus.LIKE) LikeStatus.INDIFFERENT else LikeStatus.LIKE,
)

/** As [toggleLike], for the thumb-down. */
internal fun MainViewModel.toggleDislikeImpl(videoId: String): LikeStatus? {
    if (!requireSignIn()) return null
    val previous = likeStatusOf(videoId)
    setLike(
        videoId,
        if (previous == LikeStatus.DISLIKE) {
            LikeStatus.INDIFFERENT
        } else {
            LikeStatus.DISLIKE
        },
    )
    return previous
}

/** Saves the album or playlist [browseId] to the library, or takes it out. */
internal fun MainViewModel.toggleLibraryImpl(browseId: String) {
    if (!requireSignIn()) return
    val current = _detailStack.value.firstOrNull { it.browseId == browseId }?.library ?: return
    val target = !current.saved
    setSavedOnPage(browseId, target)
    viewModelScope.launch {
        if (YtMusicRepository.setSaved(current.playlistId, target).isSuccess) {
            libraryStale = true
        } else {
            setSavedOnPage(browseId, current.saved)
        }
    }
}

/** Subscribes to the artist page [browseId]'s channel, or unsubscribes. */
internal fun MainViewModel.toggleSubscriptionImpl(browseId: String) {
    if (!requireSignIn()) return
    val current = _detailStack.value
        .firstOrNull { it.browseId == browseId }?.subscription ?: return
    val target = !current.subscribed
    setSubscribedOnPage(browseId, target)
    viewModelScope.launch {
        if (YtMusicRepository.setSubscribed(current.channelId, target).isSuccess) {
            libraryStale = true
        } else {
            setSubscribedOnPage(browseId, current.subscribed)
        }
    }
}

/** As [setSavedOnPage], for the artist header's subscribe button. */
internal fun MainViewModel.setSubscribedOnPage(browseId: String, subscribed: Boolean) {
    _detailStack.value = _detailStack.value.map { page ->
        val subscription = page.subscription
        if (page.browseId != browseId || subscription == null) {
            page
        } else {
            page.copy(subscription = subscription.copy(subscribed = subscribed))
        }
    }
}

/** Restates whether a page is saved. */
internal fun MainViewModel.setSavedOnPage(browseId: String, saved: Boolean) {
    _detailStack.value = _detailStack.value.map { page ->
        val library = page.library
        if (page.browseId != browseId || library == null) {
            page
        } else {
            page.copy(library = library.copy(saved = saved))
        }
    }
}

/** Loads the account state behind an opening track menu. */
internal fun MainViewModel.loadSongMenuImpl(videoId: String?) {
    songMenuJob?.cancel()
    _songMenu.value = null
    if (videoId == null || !_signedIn.value) return
    songMenuJob = viewModelScope.launch {
        val menu = YtMusicRepository.songMenu(videoId).getOrNull() ?: return@launch
        _songMenu.value = menu
        LikeState.rememberStated(videoId, menu.likeStatus)
    }
}

internal fun MainViewModel.loadAccount() {
    val identity = listenerKey()
    viewModelScope.launch {
        val account = YtMusicRepository.account().getOrNull()
        if (identity != listenerKey()) return@launch
        _account.value = account
        if (account != null && _selectedChannelKey.value != null) {
            _selectedChannelName.value = account.name
            val accountId = _activeAccountId.value
            val profileId = _activeProfileId.value
            val session = accountId?.let { id -> authStore.sessions.firstOrNull { it.accountId == id } }
            val updated = session?.let { saved -> saved.copy(
                name = account.name, email = account.email,
                profiles = saved.profiles.map { profile ->
                    if (profile.profileId == profileId) profile.copy(
                        name = account.name, handle = account.email, avatar = account.thumbnailUrl,
                    ) else profile
                },
            ) }
            if (updated != null) {
                authStore.upsertSession(updated, activate = false)
                _googleAccounts.value = authStore.sessions
            }
        }
    }
}

/** Loads the channel list, unless it is already in hand. */
internal fun MainViewModel.loadChannelsImpl(force: Boolean = false) {
    if (!_signedIn.value) return
    if (_channelsLoading.value) return
    if (!force && _channels.value.isNotEmpty()) return
    viewModelScope.launch {
        _channelsLoading.value = true
        YtMusicRepository.accountChannels()
            .onSuccess {
                _channels.value = it
                persistDetectedProfiles(it)
            }
        _channelsLoading.value = false
    }
}

/** Acts as [channel] from here on. */
internal fun MainViewModel.selectChannelImpl(channel: AccountChannel) {
    val accountId = _activeAccountId.value ?: return
    val profile = YouTubeProfile(
        profileId = profileId(channel.pageId, channel.dataSyncId, channel.name),
        name = channel.name, handle = channel.subtitle, avatar = channel.thumbnailUrl,
        pageId = channel.pageId, dataSyncId = channel.dataSyncId,
        isBrandAccount = channel.pageId != null,
    )
    selectProfile(accountId, profile.profileId, profile)
}

/** A session lifted out of the in-app browser. */
internal fun MainViewModel.onWebSessionImpl(
    session: CapturedSession,
    mode: WebSessionMode,
    onComplete: (Boolean) -> Unit = {},
) {
    if (!session.loggedIn) {
        onComplete(false)
        return
    }
    val oldAccountId = _activeAccountId.value
    val oldProfileId = _activeProfileId.value
    viewModelScope.launch {
        Innertube.cookie = session.cookie
        Innertube.adoptSessionScope(
            pageId = session.pageId,
            dataSyncId = session.dataSyncId,
            authUser = session.authUser,
            visitorData = session.visitorData,
            clientVersion = session.clientVersion,
            loggedIn = true,
        )
        Innertube.selectChannel(session.pageId, session.dataSyncId, session.authUser)

        val account = withTimeoutOrNull(20_000L) {
            var result = YtMusicRepository.account()
            if (result.isFailure) {
                delay(750L)
                result = YtMusicRepository.account()
            }
            result.getOrNull()
        }
        if (account == null) {
            restoreActiveSession(oldAccountId, oldProfileId)
            onComplete(false)
            return@launch
        }

        val accountId = when (mode) {
            WebSessionMode.SWITCH_CHANNEL -> oldAccountId
            WebSessionMode.SIGN_IN -> authStore.sessions.firstOrNull {
                account.email.isNotBlank() && it.email.equals(account.email, ignoreCase = true)
            }?.accountId ?: sessionId(session.cookie, null)
        }
        if (accountId == null) {
            restoreActiveSession(oldAccountId, oldProfileId)
            onComplete(false)
            return@launch
        }
        val previous = authStore.sessions.firstOrNull { it.accountId == accountId }
        val selectedProfileId = profileId(session.pageId, session.dataSyncId, account.name)
        val profile = YouTubeProfile(
            profileId = selectedProfileId,
            name = account.name,
            handle = account.email,
            avatar = account.thumbnailUrl,
            pageId = session.pageId,
            dataSyncId = session.dataSyncId,
            authUser = session.authUser,
            isBrandAccount = session.pageId != null,
        )
        val hasRealIdentity = profile.pageId != null || profile.dataSyncId != null
        val profiles = previous?.profiles.orEmpty().filterNot { known ->
            known.profileId == profile.profileId ||
                (hasRealIdentity && known.profileId.startsWith("profile:"))
        } + profile
        val stored = GoogleAccountSession(
            accountId = accountId,
            cookie = session.cookie,
            name = account.name,
            email = account.email,
            profiles = profiles,
            activeProfileId = profile.profileId,
        )

        val wasSignedIn = _signedIn.value
        if (wasSignedIn) cacheCurrentListener()
        authStore.upsertSession(stored)
        authStore.cookie = session.cookie
        _googleAccounts.value = authStore.sessions
        _activeAccountId.value = accountId
        _activeProfileId.value = profile.profileId
        _selectedChannelKey.value = profile.profileId
        _selectedChannelName.value = account.name
        _account.value = account
        _channels.value = emptyList()
        _signedIn.value = true

        StreamResolver.onSessionChanged()
        if (wasSignedIn) clearListenerState()
        reloadForAccount()
        loadChannels(force = true)
        onComplete(true)
    }
}

/** Put request signing back exactly as it was after a rejected candidate. */
internal fun MainViewModel.restoreActiveSession(accountId: String?, selectedProfileId: String?) {
    val account = authStore.sessions.firstOrNull { it.accountId == accountId }
    val profile = account?.profiles?.firstOrNull { it.profileId == selectedProfileId }
    Innertube.cookie = account?.cookie
    Innertube.selectChannel(profile?.pageId, profile?.dataSyncId, profile?.authUser)
}

/** Selects an identity without ever allowing a response to replace it. */
internal fun MainViewModel.selectProfileImpl(accountId: String, selectedProfileId: String, supplied: YouTubeProfile? = null) {
    val source = _googleAccounts.value.firstOrNull { it.accountId == accountId } ?: return
    val profile = supplied ?: source.profiles.firstOrNull { it.profileId == selectedProfileId } ?: return
    if (accountId == _activeAccountId.value && profile.profileId == _activeProfileId.value) return
    cacheCurrentListener()
    val index = source.profiles.indexOfFirst { it.profileId == profile.profileId }
    val updatedProfiles = if (index >= 0) {
        source.profiles.toMutableList().apply { set(index, profile) }
    } else {
        source.profiles + profile
    }
    val updated = source.copy(
        profiles = updatedProfiles,
        activeProfileId = profile.profileId,
    )
    authStore.upsertSession(updated)
    authStore.select(accountId, profile.profileId)
    _googleAccounts.value = authStore.sessions
    _activeAccountId.value = accountId
    _activeProfileId.value = profile.profileId
    authStore.cookie = updated.cookie
    Innertube.cookie = updated.cookie
    Innertube.selectChannel(profile.pageId, profile.dataSyncId, profile.authUser)
    _selectedChannelKey.value = profile.profileId
    _selectedChannelName.value = profile.name
    StreamResolver.onSessionChanged()
    clearListenerState(restoreCached = true)
    reloadForAccount()
}

/** Returns false at an edge, allowing the avatar to play its elastic cue. */
internal fun MainViewModel.stepProfileImpl(forward: Boolean): Boolean {
    val target = adjacentProfile(_googleAccounts.value, _activeAccountId.value, _activeProfileId.value, forward)
        ?: return false
    selectProfile(target.first, target.second)
    return true
}

internal fun MainViewModel.removeAccountImpl(accountId: String) {
    val fallback = authStore.removeAccount(accountId)
    forgetListenerCache(accountId)
    _googleAccounts.value = authStore.sessions
    if (fallback == null) { signOut(); return }
    selectProfile(fallback.accountId, fallback.activeProfileId ?: fallback.profiles.firstOrNull()?.profileId ?: return)
}

/** Switches the active account without deleting the one being left. */
internal fun MainViewModel.switchAccountImpl(targetAccountId: String) {
    if (targetAccountId.isBlank() || targetAccountId == _activeAccountId.value) return
    val target = authStore.sessions.firstOrNull { it.accountId == targetAccountId } ?: return
    if (target.profiles.isEmpty()) return
    viewModelScope.launch {
        _accountSwitching.value = true
        val from = _activeAccountId.value
        authStore.beginTransition(from, targetAccountId)
        try {
            if (from != null) {
                runCatching { com.lilybloom.music.data.listentogether.ListenTogether.leaveParty() }
                cacheCurrentListener()
                clearListenerState()
                BrowserSession.clearGoogleCookies()
            }
            val session = authStore.sessions.first { it.accountId == targetAccountId }
            val profile = session.profiles.firstOrNull { it.profileId == session.activeProfileId }
                ?: session.profiles.firstOrNull()
            if (profile == null) {
                return@launch
            }
            authStore.upsertSession(session.copy(activeProfileId = profile.profileId), activate = false)
            authStore.select(targetAccountId, profile.profileId)
            _googleAccounts.value = authStore.sessions
            _activeAccountId.value = targetAccountId
            _activeProfileId.value = profile.profileId
            authStore.cookie = session.cookie
            Innertube.cookie = session.cookie
            Innertube.selectChannel(profile.pageId, profile.dataSyncId, profile.authUser)
            _selectedChannelKey.value = profile.profileId
            _selectedChannelName.value = profile.name
            _signedIn.value = AuthStore.hasApiSid(session.cookie)
            StreamResolver.onSessionChanged()
            clearListenerState(restoreCached = true)
            reloadForAccount()
            authStore.clearTransition()
        } catch (e: Throwable) {
            android.util.Log.e("LilyBloom Music", "account switch to $targetAccountId failed: ${e.message}")
        } finally {
            _accountSwitching.value = false
        }
    }
}

internal fun MainViewModel.recoverPendingAccountTransition() {
    val transition = authStore.pendingTransition() ?: return
    if (com.lilybloom.music.auth.AccountTransitionRules.shouldClear(transition, _activeAccountId.value)) {
        authStore.clearTransition()
        return
    }
    val available = authStore.sessions.map { it.accountId }.toSet()
    viewModelScope.launch {
        when {
            com.lilybloom.music.auth.AccountTransitionRules.isRecoverable(transition, available) -> {
                switchAccount(transition.to)
            }
            com.lilybloom.music.auth.AccountTransitionRules.rollbackTarget(transition, available) != null -> {
                val source = transition.from
                authStore.clearTransition()
                if (source != null && source in available) switchAccount(source)
            }
            else -> authStore.clearTransition()
        }
    }
}

internal fun MainViewModel.persistDetectedProfiles(channels: List<AccountChannel>) {
    val accountId = _activeAccountId.value ?: return
    val current = authStore.sessions.firstOrNull { it.accountId == accountId } ?: return
    val detected = channels.map { channel -> YouTubeProfile(
        profileId(channel.pageId, channel.dataSyncId, channel.name), channel.name, channel.subtitle,
        channel.thumbnailUrl, channel.pageId, channel.dataSyncId,
        isBrandAccount = channel.pageId != null,
    ) }
    val stalePlaceholder = if (detected.isEmpty()) emptySet() else current.profiles
        .filter { it.profileId.startsWith("profile:") }
        .map { it.profileId }
        .toSet()
    val profiles = (current.profiles.filter { known ->
        known.profileId !in stalePlaceholder && detected.none { it.profileId == known.profileId }
    } + detected)
    val selected = when {
        current.activeProfileId != null && current.activeProfileId !in stalePlaceholder -> current.activeProfileId
        current.activeProfileId in stalePlaceholder -> detected.singleOrNull()?.profileId
        else -> null
    } ?: profiles.firstOrNull()?.profileId
    authStore.upsertSession(current.copy(profiles = profiles, activeProfileId = selected), activate = false)
    _googleAccounts.value = authStore.sessions
}

/** Drops everything on screen that belongs to the identity being left. */
internal fun MainViewModel.cacheCurrentListener() {
    val key = listenerKey() ?: return
    listenerCache[key] = MainViewModel.ListenerSnapshot(
        _account.value, _library.value, _history.value, _playlists.value, _playlistOwned.value,
    )
}

internal fun MainViewModel.listenerKey(): String? = _activeAccountId.value?.let { accountId ->
    _activeProfileId.value?.let { profileId -> listenerCacheKey(accountId, profileId) }
}

/** Drops what is cached for an account that is no longer signed in. */
internal fun MainViewModel.forgetListenerCache(accountId: String) {
    listenerCache.keys -= listenerCacheKeysOf(listenerCache.keys, accountId)
}

internal fun MainViewModel.clearListenerState(restoreCached: Boolean = false) {
    _account.value = null
    likedSyncJob?.cancel()
    LikeState.clear()
    _playlistsLoading.value = false
    _playlists.value = emptyList()
    _playlistOwned.value = emptyMap()
    ownershipInFlight.clear()
    _songMenu.value = null
    _library.value = UiState.Loading
    _history.value = UiState.Loading
    if (restoreCached) listenerCache[listenerKey()]?.let { cached ->
        _account.value = cached.account
        _library.value = cached.library
        _history.value = cached.history
        _playlists.value = cached.playlists
        _playlistOwned.value = cached.owned
    }
}

/** Everything that is "the signed-in listener's", refetched. */
internal fun MainViewModel.reloadForAccount() {
    viewModelScope.launch {
        Innertube.ensureSessionScope()
        loadHome()
        loadLibrary()
        loadAccount()
        loadPlaylists()
    }
}

internal fun MainViewModel.signOutImpl() {
    val current = _activeAccountId.value
    if (current != null && authStore.sessions.size > 1) {
        removeAccount(current)
        return
    }
    viewModelScope.launch { runCatching { com.lilybloom.music.data.listentogether.ListenTogether.leaveParty() } }
    authStore.signOut()
    listenerCache.clear()
    Innertube.cookie = null
    StreamResolver.onSessionChanged()
    _signedIn.value = false
    _account.value = null
    Innertube.selectChannel(null, null)
    _channels.value = emptyList()
    _selectedChannelKey.value = null
    _selectedChannelName.value = null
    _googleAccounts.value = emptyList()
    _activeAccountId.value = null
    _activeProfileId.value = null
    _library.value = UiState.Loading
    likedSyncJob?.cancel()
    LikeState.clear()
    _playlists.value = emptyList()
    _playlistOwned.value = emptyMap()
    ownershipInFlight.clear()
    _songMenu.value = null
    loadHome()
}
