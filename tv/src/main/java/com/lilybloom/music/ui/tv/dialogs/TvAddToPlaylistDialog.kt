package com.lilybloom.music.ui.tv.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.model.PlaylistPrivacy
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.tv.components.TvActivityIndicator
import com.lilybloom.music.ui.tv.components.TvDialog
import com.lilybloom.music.ui.tv.components.TvDialogButton
import com.lilybloom.music.ui.tv.components.TvListRow
import com.lilybloom.music.ui.tv.components.TvTextField
import com.lilybloom.music.ui.tv.components.tvInitialFocus

/** Picks one of the account's playlists for the song, or names a new one for it. */
@Composable
fun TvAddToPlaylistDialog(
    song: Song,
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
) {
    val playlists by viewModel.playlists.collectAsState()
    val loading by viewModel.playlistsLoading.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (playlists.isEmpty()) viewModel.loadPlaylists() }

    val done = result
    when {
        done != null -> TvDialog(title = done, onDismissRequest = onDismiss) {
            TvDialogButton(text = "OK", onClick = onDismiss, initialFocus = true)
        }
        creating -> TvDialog(
            title = "New Playlist",
            message = "It will be private, with this song in it.",
            onDismissRequest = { creating = false },
        ) {
            val create = {
                if (name.isNotBlank()) {
                    viewModel.createPlaylist(name.trim(), PlaylistPrivacy.PRIVATE, song)
                    result = "Added to “${name.trim()}”"
                }
            }
            TvTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "Playlist Name",
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done,
                onImeAction = create,
                modifier = Modifier.tvInitialFocus(),
            )
            Spacer(modifier = Modifier.size(16.dp))
            TvDialogButton(text = "Create", enabled = name.isNotBlank(), onClick = create)
            Spacer(modifier = Modifier.size(6.dp))
            TvDialogButton(text = "Cancel", onClick = { creating = false })
        }
        else -> TvDialog(title = "Add to Playlist", message = song.title, onDismissRequest = onDismiss) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 272.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                item {
                    TvListRow(
                        title = "New Playlist…",
                        trailingIcon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        modifier = Modifier.tvInitialFocus(),
                        onClick = { creating = true },
                    )
                }
                if (loading && playlists.isEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                            TvActivityIndicator(size = 21.dp)
                        }
                    }
                }
                items(playlists, key = { it.playlistId }) { playlist ->
                    TvListRow(
                        title = playlist.title,
                        value = playlist.subtitle.takeIf { it.isNotBlank() },
                        onClick = {
                            viewModel.addToPlaylists(listOf(playlist), song) { added, already, _ ->
                                result = when {
                                    added > 0 -> "Added to “${playlist.title}”"
                                    already > 0 -> "Already in “${playlist.title}”"
                                    else -> "Couldn't add to “${playlist.title}”"
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}
