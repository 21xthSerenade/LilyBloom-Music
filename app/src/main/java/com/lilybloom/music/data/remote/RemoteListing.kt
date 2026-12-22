package com.lilybloom.music.data.remote

import com.lilybloom.music.data.model.UiState

/** What a remote library page shows for a listing. */
object RemoteListing {

    fun <T> state(listing: Result<List<T>>, emptyMessage: String): UiState<List<T>> =
        listing.fold(
            onSuccess = { items -> if (items.isEmpty()) UiState.Error(emptyMessage) else UiState.Success(items) },
            onFailure = { UiState.Error(it.message?.takeIf(String::isNotBlank) ?: it.javaClass.simpleName) },
        )
}
