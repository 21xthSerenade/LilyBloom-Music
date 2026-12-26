package com.lilybloom.music.ui.components

import com.lilybloom.music.ui.icons.BrokenHeart
import com.lilybloom.music.ui.icons.SfIcons
import com.lilybloom.music.ui.components.trackArtSize
import androidx.compose.ui.layout.ContentScale
import com.lilybloom.music.R

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.lilybloom.music.ui.player.ThinSlider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.lilybloom.music.data.model.ArtistRef
import com.lilybloom.music.data.model.LikeStatus
import com.lilybloom.music.data.model.ROW_ART_PX
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.openableArtists
import com.lilybloom.music.data.webdav.WebDavUploads
import com.lilybloom.music.download.DownloadState
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.playback.SleepTimer
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.components.thumbnailBorder
import com.lilybloom.music.ui.theme.ArtworkPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/** Long-press menu for a track, in the shape music apps normally use. */
@Composable
fun SongActionsMenu(
    song: Song,
    signedIn: Boolean,
    likeStatus: LikeStatus,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onStartRadio: () -> Unit,
    onDownload: () -> Unit,
    /** Copies this track to the WebDAV server. */
    onUploadToWebDav: (() -> Unit)? = null,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    /** Every credited artist whose own page can be opened, in byline order. */
    onOpenArtist: (List<ArtistRef>) -> Unit,
    modifier: Modifier = Modifier,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    /** Takes this track out of the song cache. */
    onRemoveFromCache: (() -> Unit)? = null,
    /** Removes this track from the account's listening history. */
    onRemoveFromHistory: (() -> Unit)? = null,
    showSleepTimer: Boolean = false,
    /** Sends the playing track back to YouTube's own upload, and keeps it there. */
    onRollbackToOriginal: (() -> Unit)? = null,
    /** The way back from a revert: available only for a player item the listener has pinned to. */
    onUpgradeQuality: (() -> Unit)? = null,
    /** Keeps the upgrade row visible but untappable while its lookup is running. */
    upgradeQualityInProgress: Boolean = false,
    /** Switches the playing track between its video and audio-only cuts. */
    onToggleAudioVersion: (() -> Unit)? = null,
    /** Which cut is playing now, so the row can offer the other one. */
    isAudioVersion: Boolean = false,
    /** A switch already looked for the other cut and found none: the row says so, greyed out. */
    audioVersionMissing: Boolean = false,
    onShare: (() -> Unit)? = null,
    /** Copies what the app logged while starting this track. */
    onCopyLog: (() -> Unit)? = null,
    /** Opens the timing control offered only by the main player's menu. */
    onLyricsOffset: (() -> Unit)? = null,
    /** Opens the equaliser screen. */
    onOpenEqualizer: (() -> Unit)? = null,
    /** Opens the song poster editor seeded with this song. */
    onOpenPoster: (() -> Unit)? = null,
    /** Opens the lyric video studio for the playing track, beside the poster row. */
    onOpenLyricVideo: (() -> Unit)? = null,
    /** Opens the Automix mix popup on the next transition. */
    onAutomixOverview: (() -> Unit)? = null,
    /** The ambient lock-screen player's switch, as a tile in the top quick-actions row beside. */
    ambientEnabled: Boolean? = null,
    onToggleAmbient: (() -> Unit)? = null,
    /** The floating lyrics switch, as a tile in the same top quick-actions row. */
    floatingEnabled: Boolean? = null,
    onToggleFloating: (() -> Unit)? = null,
    /** True while a lookup for this track's album/artist ids is still in flight. */
    resolvingLinks: Boolean = false,
    /** Queue rows already belong to the queue, so hide its insertion actions. */
    fromQueue: Boolean = false,
) {
    var showingSongInfo by remember(song.videoId) { mutableStateOf(false) }
    var pickingSleepTimer by remember { mutableStateOf(false) }
    if (showingSongInfo) SongInfoDialog(song) { showingSongInfo = false }
    val palette = neutralMenuPalette()
    val liked = likeStatus == LikeStatus.LIKE
    val disliked = likeStatus == LikeStatus.DISLIKE
    val isOffline = song.localUri != null

    val rows: @Composable ColumnScope.() -> Unit = {
        var drawnAny = false
        fun startsGroup(): Boolean = drawnAny.also { drawnAny = true }
        val canRate = isOffline || signedIn
        val shareAction = onShare?.takeIf { !isOffline }

        if (canRate || shareAction != null || onToggleAmbient != null ||
            onToggleFloating != null
        ) {
            if (startsGroup()) IosMenuSeparator()
            IosMenuQuickActions {
                if (canRate) {
                    IosMenuQuickAction(
                        icon = if (liked) SfIcons.StarFill else SfIcons.Star,
                        label = stringResource(R.string.like),
                        tint = if (liked) palette.accent else null,
                        onClick = onToggleLike,
                    )
                }
                if (signedIn && !isOffline) {
                    IosMenuQuickAction(
                        icon = if (disliked) BrokenHeart.Fill else BrokenHeart.Outline,
                        label = stringResource(R.string.dislike),
                        tint = if (disliked) palette.accent else null,
                        onClick = onToggleDislike,
                    )
                }
                shareAction?.let {
                    IosMenuQuickAction(icon = SfIcons.Share, label = stringResource(R.string.share), onClick = it)
                }
                onToggleAmbient?.let {
                    IosMenuQuickAction(
                        icon = SfIcons.Lock,
                        label = stringResource(R.string.ambient_menu),
                        tint = if (ambientEnabled == true) palette.accent else null,
                        onClick = it,
                    )
                }
                onToggleFloating?.let {
                    IosMenuQuickAction(
                        icon = SfIcons.Translate,
                        label = stringResource(R.string.floating_menu),
                        tint = if (floatingEnabled == true) palette.accent else null,
                        onClick = it,
                    )
                }
            }
        }

        onRemoveFromHistory?.let {
            if (startsGroup()) IosMenuSeparator()
            ActionRow(
                icon = SfIcons.History,
                label = stringResource(R.string.remove_from_history),
                accent = palette.accent,
                onClick = it,
            )
        }

        if (onRollbackToOriginal != null || onUpgradeQuality != null || onToggleAudioVersion != null) {
            if (startsGroup()) IosMenuSeparator()
            (onRollbackToOriginal ?: onUpgradeQuality)?.let {
                ActionRow(
                    icon = if (onRollbackToOriginal != null) SfIcons.Revert else SfIcons.Upgrade,
                    label = stringResource(
                        if (onRollbackToOriginal != null) {
                            R.string.revert_to_original
                        } else {
                            R.string.upgrade_quality
                        },
                    ),
                    accent = palette.accent,
                    enabled = onRollbackToOriginal != null || !upgradeQualityInProgress,
                    onClick = it,
                )
            }
            onToggleAudioVersion?.let {
                ActionRow(
                    icon = if (isAudioVersion) SfIcons.Video else SfIcons.MusicNote,
                    label = stringResource(
                        when {
                            audioVersionMissing && isAudioVersion -> R.string.no_video_version
                            audioVersionMissing -> R.string.no_audio_version
                            isAudioVersion -> R.string.convert_to_video
                            else -> R.string.convert_to_audio
                        },
                    ),
                    accent = palette.accent,
                    enabled = !audioVersionMissing,
                    onClick = it,
                )
            }
        }

        if (canRate || onRemoveFromPlaylist != null) {
            if (startsGroup()) IosMenuSeparator()
            if (canRate) {
                ActionRow(
                    icon = SfIcons.AddToPlaylist,
                    label = stringResource(R.string.add_to_playlist),
                    accent = palette.accent,
                    onClick = onAddToPlaylist,
                )
            }
            onRemoveFromPlaylist?.let {
                ActionRow(
                    icon = SfIcons.RemoveFromPlaylist,
                    label = stringResource(R.string.remove_from_playlist),
                    accent = palette.accent,
                    onClick = it,
                )
            }
        }

        if (startsGroup()) IosMenuSeparator()
        ActionRow(
            icon = SfIcons.Radio,
            label = stringResource(R.string.start_radio),
            accent = palette.accent,
            onClick = onStartRadio,
        )
        if (!fromQueue) {
            ActionRow(
                icon = SfIcons.PlayNext,
                label = stringResource(R.string.play_next),
                accent = palette.accent,
                onClick = onPlayNext,
            )
            ActionRow(
                icon = SfIcons.PlayLast,
                label = stringResource(R.string.add_to_queue),
                accent = palette.accent,
                onClick = onAddToQueue,
            )
        }
        DownloadRow(song, palette, isOffline, onDownload)
        onRemoveFromCache?.let {
            ActionRow(
                icon = SfIcons.Trash,
                label = stringResource(R.string.remove_from_cache),
                accent = palette.accent,
                onClick = it,
            )
        }
        WebDavUploadRow(song, palette, isOffline, onUploadToWebDav)

        if (startsGroup()) IosMenuSeparator()
        when (val id = song.albumId) {
            null -> if (resolvingLinks) {
                LoadingActionRow(SfIcons.Album, stringResource(R.string.open_album), palette)
            }
            else -> ActionRow(
                SfIcons.Album,
                stringResource(R.string.open_album),
                accent = palette.accent,
                description = song.albumName,
            ) { onOpenAlbum(id) }
        }
        val creditedArtists = song.openableArtists()
        if (creditedArtists.isEmpty()) {
            if (resolvingLinks) {
                LoadingActionRow(SfIcons.Artist, stringResource(R.string.open_artist), palette)
            }
        } else {
            ActionRow(
                SfIcons.Artist,
                stringResource(R.string.open_artist),
                accent = palette.accent,
                description = song.artist.takeIf { it.isNotBlank() },
            ) { onOpenArtist(creditedArtists) }
        }
        ActionRow(SfIcons.Info, stringResource(R.string.song_info), accent = palette.accent) {
            showingSongInfo = true
        }

        if (showSleepTimer || onLyricsOffset != null || onAutomixOverview != null || onCopyLog != null || onOpenEqualizer != null || onOpenPoster != null || onOpenLyricVideo != null) {
            if (startsGroup()) IosMenuSeparator()
            if (showSleepTimer) {
                ActionRow(
                    icon = SfIcons.SleepTimer,
                    label = stringResource(R.string.sleep_timer),
                    value = sleepTimerStatus(),
                    accent = palette.accent,
                ) { pickingSleepTimer = true }
            }
            onAutomixOverview?.let {
                ActionRow(
                    icon = SfIcons.GraphicEq,
                    label = stringResource(R.string.automix_overview),
                    accent = palette.accent,
                    onClick = it,
                )
            }
            onLyricsOffset?.let {
                ActionRow(
                    icon = SfIcons.Sliders,
                    label = stringResource(R.string.lyrics_offset),
                    accent = palette.accent,
                    onClick = it,
                )
            }
            onOpenEqualizer?.let {
                ActionRow(
                    icon = SfIcons.Tune,
                    label = stringResource(R.string.equalizer),
                    accent = palette.accent,
                    onClick = it,
                )
            }
            onOpenPoster?.let {
                ActionRow(
                    icon = SfIcons.Appearance,
                    label = stringResource(R.string.poster_title),
                    accent = palette.accent,
                    onClick = it,
                )
            }
            onOpenLyricVideo?.let {
                ActionRow(
                    icon = SfIcons.Video,
                    label = stringResource(R.string.lyric_video_title),
                    accent = palette.accent,
                    onClick = it,
                )
            }
            onCopyLog?.let {
                ActionRow(SfIcons.Bug, stringResource(R.string.copy_log), accent = palette.accent, onClick = it)
            }
        }
    }

    CompositionLocalProvider(LocalActionRowStyle provides ActionRowStyle.Menu) {
        Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (pickingSleepTimer) {
                SleepTimerPicker(palette = palette, onBack = { pickingSleepTimer = false })
            } else {
                rows()
            }
        }
    }
}
