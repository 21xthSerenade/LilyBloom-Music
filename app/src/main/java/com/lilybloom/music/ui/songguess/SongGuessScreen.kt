package com.lilybloom.music.ui.songguess

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.ui.theme.effectiveDarkTheme
import com.lilybloom.music.data.songguess.ParsedGuessInvite
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

private enum class GuessPage { MODE, SOLO, DUEL, FAQ }

@Composable
internal fun SongGuessScreen(
    recent: List<Song>,
    library: List<Song>,
    liked: List<Song>,
    playlists: List<UserPlaylist>,
    nickname: String,
    invite: ParsedGuessInvite?,
    onInviteHandled: () -> Unit,
    onClose: () -> Unit,
    onPlaySong: (Song) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var page by remember(invite) {
        mutableStateOf(if (invite != null) GuessPage.DUEL else GuessPage.MODE)
    }
    var faqReturn by remember { mutableStateOf(GuessPage.MODE) }
    var soloPlaying by remember { mutableStateOf(false) }
    var duelInRoom by remember { mutableStateOf(false) }
    var leaveDuel by remember { mutableStateOf<(suspend () -> Unit)?>(null) }
    var confirmExit by remember { mutableStateOf<GuessPage?>(null) }
    var pendingInvite by remember(invite) { mutableStateOf(invite) }
    val reduceMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val themeMode by AppSettings.themeMode.collectAsStateWithLifecycle()
    val darkTheme = effectiveDarkTheme(themeMode, isSystemInDarkTheme())

    fun openFaq() {
        faqReturn = page
        page = GuessPage.FAQ
    }

    fun requestExit() {
        when (page) {
            GuessPage.FAQ -> page = faqReturn
            GuessPage.MODE -> onClose()
            GuessPage.SOLO -> if (soloPlaying) confirmExit = GuessPage.SOLO else page = GuessPage.MODE
            GuessPage.DUEL -> if (duelInRoom) confirmExit = GuessPage.DUEL else page = GuessPage.MODE
        }
    }

    BackHandler(onBack = ::requestExit)

    CompositionLocalProvider(
        LocalGuessReduceMotion provides reduceMotion,
        LocalGuessPalette provides guessPalette(darkTheme),
    ) {
    SongGuessBackdrop(
        index = when (page) {
            GuessPage.MODE -> 0
            GuessPage.SOLO -> 3
            GuessPage.DUEL -> 7
            GuessPage.FAQ -> 10
        },
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            when (if (page == GuessPage.FAQ) faqReturn else page) {
                GuessPage.MODE -> GuessModeScreen(
                    onSolo = { page = GuessPage.SOLO },
                    onDuel = { page = GuessPage.DUEL },
                    onFaq = ::openFaq,
                    onExit = ::requestExit,
                )
                GuessPage.SOLO -> SongGuessSolo(
                    recent = recent,
                    library = library,
                    likedSongs = liked,
                    playlists = playlists,
                    onFaq = ::openFaq,
                    onExit = ::requestExit,
                    onPlayingChange = { soloPlaying = it },
                )
                GuessPage.DUEL -> SongGuessDuel(
                    recent = recent,
                    library = library,
                    playlists = playlists,
                    nickname = nickname,
                    invite = pendingInvite,
                    onInviteHandled = {
                        pendingInvite = null
                        onInviteHandled()
                    },
                    backEnabled = page != GuessPage.FAQ,
                    onFaq = ::openFaq,
                    onExitToMode = { page = GuessPage.MODE },
                    onInRoomChange = { duelInRoom = it },
                    registerLeave = { leaveDuel = it },
                )
                GuessPage.FAQ -> Unit
            }
        }
        if (page == GuessPage.FAQ) {
                GuessFaq(
                    onExit = { page = faqReturn },
                    onFaq = { page = faqReturn },
                )
            }

            confirmExit?.let { target ->
                GuessConfirmDialog(
                    title = stringResource(
                        if (target == GuessPage.DUEL) {
                            R.string.song_guess_leave_room_q
                        } else {
                            R.string.song_guess_exit
                        },
                    ),
                    message = stringResource(
                        if (target == GuessPage.DUEL) {
                            R.string.song_guess_leave_race_a
                        } else {
                            R.string.song_guess_leave_solo_a
                        },
                    ),
                    confirmText = stringResource(R.string.song_guess_yes_leave),
                    stayText = stringResource(R.string.song_guess_stay),
                    onConfirm = {
                        confirmExit = null
                        if (target == GuessPage.DUEL) {
                            scope.launch {
                                leaveDuel?.invoke()
                                duelInRoom = false
                                page = GuessPage.MODE
                            }
                        } else {
                            soloPlaying = false
                            page = GuessPage.MODE
                        }
                    },
                    onStay = { confirmExit = null },
                )
            }
    }
    }
}

@Composable
private fun GuessModeScreen(
    onSolo: () -> Unit,
    onDuel: () -> Unit,
    onFaq: () -> Unit,
    onExit: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        SongGuessTopBar(
            title = stringResource(R.string.song_guess_title),
            subtitle = stringResource(R.string.song_guess_choose_mode).uppercase(),
            onFaq = onFaq,
            onExit = onExit,
        )
        Spacer(Modifier.height(24.dp))
        GuessTitle(
            kicker = stringResource(R.string.song_guess_choose_mode),
            title = stringResource(R.string.song_guess_how_play),
        )
        Spacer(Modifier.height(20.dp))
        GuessPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                GuessRow(
                    icon = Icons.Rounded.Person,
                    title = stringResource(R.string.song_guess_solo),
                    subtitle = stringResource(R.string.song_guess_solo_subtitle),
                )
                Spacer(Modifier.height(10.dp))
                RowChips(
                    listOf(
                        stringResource(R.string.song_guess_mixed_rounds),
                        stringResource(R.string.song_guess_intro),
                        stringResource(R.string.song_guess_lyrics),
                        stringResource(R.string.song_guess_artwork),
                    ),
                )
                Spacer(Modifier.height(16.dp))
                GuessButton(stringResource(R.string.song_guess_play_solo), onSolo)
            }
        }
        Spacer(Modifier.height(14.dp))
        GuessPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                GuessRow(
                    icon = Icons.Rounded.Group,
                    title = stringResource(R.string.song_guess_duel),
                    subtitle = stringResource(R.string.song_guess_duel_subtitle),
                )
                Spacer(Modifier.height(10.dp))
                RowChips(
                    listOf(
                        stringResource(R.string.song_guess_room_code),
                        stringResource(R.string.song_guess_invite_qr),
                        stringResource(R.string.song_guess_open_link),
                    ),
                )
                Spacer(Modifier.height(16.dp))
                GuessButton(
                    text = stringResource(R.string.song_guess_play_duel),
                    onClick = onDuel,
                    primary = false,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.song_guess_faq_choices_a),
            color = GuessMuted,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun RowChips(labels: List<String>) {
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(7.dp)) {
        labels.chunked(2).forEach { row ->
            androidx.compose.foundation.layout.Row(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(7.dp),
            ) {
                row.forEach { GuessChip(it) }
            }
        }
    }
}
