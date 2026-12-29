package com.lilybloom.music.ui.songguess

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.lilybloom.music.R
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.SearchFilter
import com.lilybloom.music.data.model.SearchResult
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.songguess.GuessException
import com.lilybloom.music.data.songguess.GuessPlayer
import com.lilybloom.music.data.songguess.GuessQuestion
import com.lilybloom.music.data.songguess.GuessRoomState
import com.lilybloom.music.data.songguess.GuessSession
import com.lilybloom.music.data.songguess.ParsedGuessInvite
import com.lilybloom.music.data.songguess.SongGuessClient
import com.lilybloom.music.data.songguess.SongGuessInvite
import com.lilybloom.music.ui.components.QrCode
import com.lilybloom.music.ui.replay.StoryWaveform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private enum class DuelPage { HOME, CREATE, JOIN_CODE, JOIN_LINK, SCAN, SERVER, LOBBY, CONTRIBUTE, RACE, PODIUM }

@Composable
internal fun SongGuessDuel(
    recent: List<Song>,
    library: List<Song>,
    playlists: List<UserPlaylist>,
    nickname: String,
    invite: ParsedGuessInvite?,
    onInviteHandled: () -> Unit,
    onFaq: () -> Unit,
    onExitToMode: () -> Unit,
    backEnabled: Boolean = true,
    onInRoomChange: (Boolean) -> Unit,
    registerLeave: ((suspend () -> Unit)?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audio = remember { SongGuessAudio(context.applicationContext) }
    var page by remember { mutableStateOf(DuelPage.HOME) }
    var server by remember { mutableStateOf(SongGuessClient.server(context)) }
    var session by remember { mutableStateOf<GuessSession?>(null) }
    var state by remember { mutableStateOf<GuessRoomState?>(null) }
    var question by remember { mutableStateOf<GuessQuestion?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    var name by remember(nickname) { mutableStateOf(nickname.ifBlank { "LilyBloom" }) }
    var inviteCode by remember { mutableStateOf("") }

    DisposableEffect(audio) { onDispose { audio.stop() } }
    LaunchedEffect(session) {
        onInRoomChange(session != null)
        val current = session
        registerLeave(
            if (current == null) null else {
                suspend {
                    SongGuessClient.leave(server, current)
                    session = null
                    state = null
                    question = null
                    page = DuelPage.HOME
                }
            },
        )
    }
    LaunchedEffect(invite) {
        val incoming = invite ?: return@LaunchedEffect
        incoming.serverUrl?.let { server = it }
        inviteCode = incoming.code
        page = DuelPage.JOIN_CODE
        onInviteHandled()
    }
    LaunchedEffect(session, server) {
        val current = session ?: return@LaunchedEffect
        while (true) {
            try {
                SongGuessClient.listen(server, current) { next ->
                    if (next.players.none { it.id == current.playerId }) {
                        session = null
                        state = null
                        question = null
                        page = DuelPage.HOME
                        error = context.getString(R.string.song_guess_error)
                        return@listen
                    }
                    state = next
                    if (next.phase == "playing" && page == DuelPage.LOBBY) {
                        page = DuelPage.RACE
                        scope.launch {
                            runCatching { SongGuessClient.state(server, current) }
                                .onSuccess { question = it.question }
                        }
                    }
                    if (next.phase == "finished") page = DuelPage.PODIUM
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                delay(2_000L)
                runCatching { SongGuessClient.state(server, current) }
                    .onSuccess {
                        state = it.state
                        question = it.question
                    }
            }
        }
    }

    fun fail(throwable: Throwable) {
        error = when ((throwable as? GuessException)?.code) {
            "room_full" -> context.getString(R.string.song_guess_room_full)
            "game_started" -> context.getString(R.string.song_guess_game_started)
            "pool_too_small", "not_enough_players" ->
                context.getString(R.string.song_guess_pool_too_small)
            else -> throwable.message ?: context.getString(R.string.song_guess_error)
        }
    }

    fun enter(next: GuessSession) {
        session = next
        state = next.state
        page = DuelPage.LOBBY
        error = null
    }

    fun exit() {
        when {
            session != null && state?.phase == "finished" -> {
                val current = session
                scope.launch {
                    if (current != null) SongGuessClient.leave(server, current)
                    session = null
                    state = null
                    question = null
                    page = DuelPage.HOME
                    onExitToMode()
                }
            }
            session != null -> showLeaveConfirm = true
            page == DuelPage.HOME -> onExitToMode()
            else -> page = DuelPage.HOME
        }
    }

    BackHandler(enabled = backEnabled) { exit() }
    Box(Modifier.fillMaxSize()) {
        when (page) {
            DuelPage.HOME -> DuelHome(
                server = server,
                official = server == SongGuessClient.officialServer,
                onFaq = onFaq,
                onExit = ::exit,
                onPage = { page = it },
            )
            DuelPage.CREATE -> DuelCreate(
                nickname = name,
                onNickname = { name = it },
                busy = busy,
                error = error,
                onFaq = onFaq,
                onExit = ::exit,
                onCreate = { questions, contributions ->
                    if (busy) return@DuelCreate
                    busy = true
                    error = null
                    scope.launch {
                        runCatching {
                            SongGuessClient.create(server, name, questions, contributions)
                        }.onSuccess(::enter).onFailure(::fail)
                        busy = false
                    }
                },
            )
            DuelPage.JOIN_CODE -> DuelJoin(
                initialCode = inviteCode,
                nickname = name,
                onNickname = { name = it },
                busy = busy,
                error = error,
                onFaq = onFaq,
                onExit = ::exit,
                onJoin = { code ->
                    if (busy) return@DuelJoin
                    busy = true
                    error = null
                    scope.launch {
                        runCatching { SongGuessClient.join(server, code, name) }
                            .onSuccess(::enter)
                            .onFailure(::fail)
                        busy = false
                    }
                },
            )
            DuelPage.JOIN_LINK -> DuelJoinLink(
                nickname = name,
                onNickname = { name = it },
                busy = busy,
                error = error,
                onFaq = onFaq,
                onExit = ::exit,
                onJoin = { parsed ->
                    parsed.serverUrl?.let { server = it }
                    if (busy) return@DuelJoinLink
                    busy = true
                    error = null
                    scope.launch {
                        runCatching {
                            SongGuessClient.join(
                                parsed.serverUrl ?: server,
                                parsed.code,
                                name,
                            )
                        }.onSuccess(::enter).onFailure(::fail)
                        busy = false
                    }
                },
            )
            DuelPage.SCAN -> DuelScan(
                onFaq = onFaq,
                onExit = ::exit,
                onScanned = { value ->
                    val parsed = SongGuessInvite.parse(value)
                    if (parsed == null) {
                        error = context.getString(R.string.song_guess_invalid_link)
                        page = DuelPage.JOIN_LINK
                    } else {
                        parsed.serverUrl?.let { server = it }
                        busy = true
                        scope.launch {
                            runCatching {
                                SongGuessClient.join(parsed.serverUrl ?: server, parsed.code, name)
                            }.onSuccess(::enter).onFailure(::fail)
                            busy = false
                        }
                    }
                },
            )
            DuelPage.SERVER -> DuelServer(
                current = server,
                onFaq = onFaq,
                onExit = ::exit,
                onSave = {
                    server = it
                    SongGuessClient.saveCustomServer(
                        context,
                        if (it == SongGuessClient.officialServer) "" else it,
                    )
                    page = DuelPage.HOME
                },
            )
            DuelPage.LOBBY -> {
                val currentSession = session
                val currentState = state
                if (currentSession != null && currentState != null) {
                    DuelLobby(
                        state = currentState,
                        session = currentSession,
                        server = server,
                        busy = busy,
                        error = error,
                        onFaq = onFaq,
                        onExit = ::exit,
                        onQr = { showQr = true },
                        onContribute = { page = DuelPage.CONTRIBUTE },
                        onReady = { ready ->
                            scope.launch {
                                runCatching { SongGuessClient.ready(server, currentSession, ready) }
                                    .onSuccess { state = it.state }
                                    .onFailure(::fail)
                            }
                        },
                        onStart = {
                            if (busy) return@DuelLobby
                            busy = true
                            scope.launch {
                                runCatching { SongGuessClient.start(server, currentSession) }
                                    .onSuccess {
                                        state = it.state
                                        question = it.question
                                        page = DuelPage.RACE
                                    }
                                    .onFailure(::fail)
                                busy = false
                            }
                        },
                        onKick = { playerId ->
                            scope.launch {
                                runCatching { SongGuessClient.kick(server, currentSession, playerId) }
                                    .onSuccess { state = it.state }
                                    .onFailure(::fail)
                            }
                        },
                    )
                }
            }
            DuelPage.CONTRIBUTE -> {
                val currentSession = session
                val currentState = state
                if (currentSession != null && currentState != null) {
                    DuelContribute(
                        recent = recent,
                        library = library,
                        playlists = playlists,
                        max = currentState.maxContributions,
                        busy = busy,
                        error = error,
                        onFaq = onFaq,
                        onExit = { page = DuelPage.LOBBY },
                        onLock = { songs ->
                            if (busy) return@DuelContribute
                            busy = true
                            scope.launch {
                                runCatching {
                                    SongGuessClient.contribute(server, currentSession, songs)
                                }.onSuccess {
                                    state = it.state
                                    page = DuelPage.LOBBY
                                }.onFailure(::fail)
                                busy = false
                            }
                        },
                    )
                }
            }
            DuelPage.RACE -> {
                val currentSession = session
                val currentState = state
                if (currentSession != null && currentState != null) {
                    DuelRace(
                        state = currentState,
                        session = currentSession,
                        question = question,
                        audio = audio,
                        onFaq = onFaq,
                        onExit = ::exit,
                        onHint = {
                            scope.launch {
                                runCatching { SongGuessClient.hint(server, currentSession) }
                                    .onSuccess {
                                        state = it.state
                                        question = it.question
                                    }
                                    .onFailure(::fail)
                            }
                        },
                        onAnswer = { choiceId, done ->
                            scope.launch {
                                runCatching {
                                    SongGuessClient.answer(
                                        server,
                                        currentSession,
                                        question?.index ?: -1,
                                        choiceId,
                                    )
                                }.onSuccess {
                                    state = it.state
                                    done(it.correct, it.correctChoiceId, it.points)
                                    delay(1_400L)
                                    question = it.question
                                    if (it.state.phase == "finished" || it.question == null) {
                                        page = DuelPage.PODIUM
                                    }
                                }.onFailure {
                                    fail(it)
                                    done(false, "", 0)
                                }
                            }
                        },
                    )
                }
            }
            DuelPage.PODIUM -> {
                val currentState = state
                if (currentState != null) {
                    DuelPodium(
                        state = currentState,
                        onFaq = onFaq,
                        onExit = ::exit,
                        onBack = {
                            val current = session
                            scope.launch {
                                if (current != null) SongGuessClient.leave(server, current)
                                session = null
                                state = null
                                question = null
                                page = DuelPage.HOME
                            }
                        },
                    )
                }
            }
        }

        if (showQr && session != null) {
            InviteQrDialog(
                link = SongGuessInvite.inviteUrl(server, session!!.code),
                onDismiss = { showQr = false },
            )
        }
        if (showLeaveConfirm && session != null) {
            GuessConfirmDialog(
                title = stringResource(R.string.song_guess_leave_room_q),
                message = if (state?.phase == "playing") {
                    stringResource(R.string.song_guess_leave_race_a)
                } else {
                    stringResource(R.string.song_guess_leave_room_a, session!!.code)
                },
                confirmText = stringResource(R.string.song_guess_yes_leave),
                stayText = stringResource(R.string.song_guess_stay),
                onConfirm = {
                    val current = session!!
                    showLeaveConfirm = false
                    scope.launch {
                        SongGuessClient.leave(server, current)
                        session = null
                        state = null
                        question = null
                        page = DuelPage.HOME
                    }
                },
                onStay = { showLeaveConfirm = false },
            )
        }
    }
}

@Composable
private fun DuelScaffold(
    title: String,
    subtitle: String,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        SongGuessTopBar(title, subtitle.uppercase(), onFaq, onExit)
        Spacer(Modifier.height(20.dp))
        content()
    }
}

@Composable
private fun DuelHome(
    server: String,
    official: Boolean,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onPage: (DuelPage) -> Unit,
) {
    DuelScaffold(
        title = stringResource(R.string.song_guess_duel),
        subtitle = stringResource(R.string.song_guess_race),
        onFaq = onFaq,
        onExit = onExit,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GuessTitle(
                kicker = stringResource(R.string.song_guess_duel_home_kicker),
                title = stringResource(R.string.song_guess_duel_home_title),
            )
            Spacer(Modifier.height(18.dp))
            GuessPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    GuessRow(
                        Icons.Rounded.Add,
                        stringResource(R.string.song_guess_create_room),
                        stringResource(R.string.song_guess_create_room_subtitle),
                        onClick = { onPage(DuelPage.CREATE) },
                    )
                    GuessRow(
                        Icons.Rounded.Tag,
                        stringResource(R.string.song_guess_join_code),
                        stringResource(R.string.song_guess_join_code_subtitle),
                        onClick = { onPage(DuelPage.JOIN_CODE) },
                    )
                    GuessRow(
                        Icons.Rounded.QrCodeScanner,
                        stringResource(R.string.song_guess_scan_qr),
                        stringResource(R.string.song_guess_scan_qr_subtitle),
                        onClick = { onPage(DuelPage.SCAN) },
                    )
                    GuessRow(
                        Icons.Rounded.Link,
                        stringResource(R.string.song_guess_open_link),
                        stringResource(R.string.song_guess_open_link_subtitle),
                        onClick = { onPage(DuelPage.JOIN_LINK) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            GuessPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    GuessRow(
                        Icons.Rounded.Dns,
                        stringResource(R.string.song_guess_server),
                        if (official) stringResource(R.string.song_guess_official_server) else server,
                        onClick = { onPage(DuelPage.SERVER) },
                    )
                    GuessRow(
                        Icons.Rounded.Group,
                        stringResource(R.string.song_guess_own_server),
                        stringResource(R.string.song_guess_own_server_subtitle),
                        onClick = { onPage(DuelPage.SERVER) },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.song_guess_server_note),
                color = GuessMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun GuessTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(label, color = GuessMuted, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .padding(horizontal = 15.dp, vertical = 14.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = GuessInk),
                cursorBrush = SolidColor(GuessInk),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun DuelCreate(
    nickname: String,
    onNickname: (String) -> Unit,
    busy: Boolean,
    error: String?,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onCreate: (Int, Int) -> Unit,
) {
    var questions by remember { mutableIntStateOf(10) }
    var contributions by remember { mutableIntStateOf(5) }
    DuelScaffold(
        stringResource(R.string.song_guess_create_room),
        stringResource(R.string.song_guess_duel),
        onFaq,
        onExit,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GuessTitle(
                stringResource(R.string.song_guess_duel_home_kicker),
                stringResource(R.string.song_guess_create_room),
            )
            Spacer(Modifier.height(18.dp))
            GuessTextField(nickname, onNickname, stringResource(R.string.song_guess_nickname))
            Spacer(Modifier.height(18.dp))
            Text(stringResource(R.string.song_guess_questions), color = GuessMuted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GuessChip("10", questions == 10) { questions = 10 }
                GuessChip("20", questions == 20) { questions = 20 }
            }
            Spacer(Modifier.height(18.dp))
            Text(stringResource(R.string.song_guess_contributions_each), color = GuessMuted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                (1..5).forEach { value ->
                    GuessChip(value.toString(), contributions == value) { contributions = value }
                }
            }
            error?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, color = Color(0xFFFDA4AF))
            }
            Spacer(Modifier.height(22.dp))
            GuessButton(
                text = if (busy) stringResource(R.string.song_guess_loading_songs)
                else stringResource(R.string.song_guess_create),
                onClick = { onCreate(questions, contributions) },
                enabled = !busy && nickname.isNotBlank(),
            )
        }
    }
}

@Composable
private fun DuelJoin(
    initialCode: String,
    nickname: String,
    onNickname: (String) -> Unit,
    busy: Boolean,
    error: String?,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onJoin: (String) -> Unit,
) {
    var code by remember(initialCode) { mutableStateOf(initialCode) }
    DuelScaffold(
        stringResource(R.string.song_guess_join_code),
        stringResource(R.string.song_guess_duel),
        onFaq,
        onExit,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GuessTitle(
                stringResource(R.string.song_guess_room_code),
                stringResource(R.string.song_guess_enter_code),
            )
            Spacer(Modifier.height(18.dp))
            GuessTextField(
                value = code,
                onValueChange = { code = it.uppercase().filter(Char::isLetterOrDigit).take(6) },
                label = stringResource(R.string.song_guess_room_code),
            )
            Spacer(Modifier.height(14.dp))
            GuessTextField(nickname, onNickname, stringResource(R.string.song_guess_nickname))
            error?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, color = Color(0xFFFDA4AF))
            }
            Spacer(Modifier.height(22.dp))
            GuessButton(
                text = if (busy) stringResource(R.string.song_guess_loading_songs)
                else stringResource(R.string.song_guess_join),
                onClick = { onJoin(code) },
                enabled = !busy && code.length == 6 && nickname.isNotBlank(),
            )
        }
    }
}

@Composable
private fun DuelJoinLink(
    nickname: String,
    onNickname: (String) -> Unit,
    busy: Boolean,
    error: String?,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onJoin: (ParsedGuessInvite) -> Unit,
) {
    val context = LocalContext.current
    var link by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    DuelScaffold(
        stringResource(R.string.song_guess_open_link),
        stringResource(R.string.song_guess_duel),
        onFaq,
        onExit,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GuessTitle(
                stringResource(R.string.song_guess_open_link),
                stringResource(R.string.song_guess_paste_link),
            )
            Spacer(Modifier.height(18.dp))
            GuessTextField(link, { link = it }, stringResource(R.string.song_guess_open_link))
            Spacer(Modifier.height(14.dp))
            GuessTextField(nickname, onNickname, stringResource(R.string.song_guess_nickname))
            (localError ?: error)?.let {
                Spacer(Modifier.height(14.dp))
                Text(it, color = Color(0xFFFDA4AF))
            }
            Spacer(Modifier.height(22.dp))
            GuessButton(
                text = if (busy) stringResource(R.string.song_guess_loading_songs)
                else stringResource(R.string.song_guess_join),
                onClick = {
                    val parsed = SongGuessInvite.parse(link)
                    if (parsed == null) {
                        localError = context.getString(R.string.song_guess_invalid_link)
                    } else {
                        localError = null
                        onJoin(parsed)
                    }
                },
                enabled = !busy && link.isNotBlank() && nickname.isNotBlank(),
            )
        }
    }
}

@Composable
private fun DuelScan(onFaq: () -> Unit, onExit: () -> Unit, onScanned: (String) -> Unit) {
    DuelScaffold(
        stringResource(R.string.song_guess_scan_qr),
        stringResource(R.string.song_guess_duel),
        onFaq,
        onExit,
    ) {
        SongGuessQrScanner(onScanned)
    }
}

@Composable
private fun DuelServer(
    current: String,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onSave: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var address by remember(current) {
        mutableStateOf(if (current == SongGuessClient.officialServer) "" else current)
    }
    var status by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    DuelScaffold(
        stringResource(R.string.song_guess_server),
        stringResource(R.string.song_guess_duel),
        onFaq,
        onExit,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GuessTitle(
                stringResource(R.string.song_guess_own_server),
                stringResource(R.string.song_guess_server_address),
                stringResource(R.string.song_guess_server_note),
            )
            Spacer(Modifier.height(18.dp))
            GuessTextField(address, { address = it }, stringResource(R.string.song_guess_server_address))
            status?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = GuessMuted)
            }
            Spacer(Modifier.height(18.dp))
            GuessButton(
                text = stringResource(R.string.song_guess_test_server),
                onClick = {
                    val server = SongGuessInvite.normaliseServer(address)
                    if (server == null) {
                        status = context.getString(R.string.song_guess_server_offline)
                    } else {
                        checking = true
                        scope.launch {
                            status = context.getString(
                                if (SongGuessClient.health(server)) {
                                    R.string.song_guess_server_online
                                } else {
                                    R.string.song_guess_server_offline
                                },
                            )
                            checking = false
                        }
                    }
                },
                primary = false,
                enabled = !checking && address.isNotBlank(),
            )
            Spacer(Modifier.height(9.dp))
            GuessButton(
                text = stringResource(R.string.song_guess_save_server),
                onClick = {
                    SongGuessInvite.normaliseServer(address)?.let(onSave)
                        ?: run { status = context.getString(R.string.song_guess_server_offline) }
                },
                enabled = address.isNotBlank(),
            )
            Spacer(Modifier.height(9.dp))
            GuessButton(
                text = stringResource(R.string.song_guess_use_official),
                onClick = { onSave(SongGuessClient.officialServer) },
                primary = false,
            )
        }
    }
}

@Composable
private fun DuelLobby(
    state: GuessRoomState,
    session: GuessSession,
    server: String,
    busy: Boolean,
    error: String?,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onQr: () -> Unit,
    onContribute: () -> Unit,
    onReady: (Boolean) -> Unit,
    onStart: () -> Unit,
    onKick: (String) -> Unit,
) {
    val context = LocalContext.current
    val me = state.players.firstOrNull { it.id == session.playerId }
    val readyCount = state.players.count { it.ready && !it.left }
    val activeCount = state.players.count { !it.left }
    val canStart = me?.isHost == true && me.ready && readyCount >= 2 && state.uniquePoolSize >= 5
    DuelScaffold(
        stringResource(R.string.song_guess_lobby),
        stringResource(R.string.song_guess_race),
        onFaq,
        onExit,
    ) {
        Text(
            stringResource(R.string.song_guess_room_code).uppercase(),
            color = GuessMuted,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.ExtraBold,
        )
        Text(
            state.code,
            color = GuessInk,
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Black,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GuessChip(stringResource(R.string.song_guess_invite_qr), onClick = onQr)
            GuessChip(stringResource(R.string.song_guess_copy_link)) {
                val link = SongGuessInvite.inviteUrl(server, state.code)
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("LilyBloom", link))
                Toast.makeText(context, R.string.song_guess_copied, Toast.LENGTH_SHORT).show()
            }
            GuessChip(stringResource(R.string.song_guess_share_invite)) {
                val link = SongGuessInvite.inviteUrl(server, state.code)
                context.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, link)
                        },
                        null,
                    ),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                stringResource(R.string.song_guess_players_ready, readyCount, activeCount),
                color = GuessMuted,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(
                    R.string.song_guess_pool_count,
                    state.poolSize,
                    state.uniquePoolSize,
                ),
                color = GuessMuted,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(state.players.filter { !it.left }, key = { it.id }) { player ->
                PlayerRow(
                    player = player,
                    canKick = me?.isHost == true && player.id != me.id,
                    onKick = { onKick(player.id) },
                )
            }
        }
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Color(0xFFFDA4AF))
        }
        Spacer(Modifier.height(12.dp))
        GuessButton(
            text = if ((me?.contributionCount ?: 0) > 0) {
                stringResource(R.string.song_guess_change_contribution)
            } else {
                stringResource(R.string.song_guess_contribute)
            },
            onClick = onContribute,
            primary = false,
        )
        Spacer(Modifier.height(9.dp))
        if (me?.isHost == true) {
            GuessButton(
                text = stringResource(R.string.song_guess_start_race),
                onClick = onStart,
                enabled = canStart && !busy,
            )
            if (!canStart) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.song_guess_waiting_players),
                    color = GuessMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            GuessButton(
                text = if (me?.ready == true) {
                    stringResource(R.string.song_guess_not_ready)
                } else {
                    stringResource(R.string.song_guess_ready_button)
                },
                onClick = { onReady(me?.ready != true) },
                enabled = (me?.contributionCount ?: 0) > 0,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.song_guess_waiting_host),
                color = GuessMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (me?.isHost == true) {
            Spacer(Modifier.height(9.dp))
            GuessButton(
                text = if (me.ready) {
                    stringResource(R.string.song_guess_not_ready)
                } else {
                    stringResource(R.string.song_guess_ready_button)
                },
                onClick = { onReady(!me.ready) },
                primary = false,
                enabled = me.contributionCount > 0,
            )
        }
    }
}

@Composable
private fun PlayerRow(player: GuessPlayer, canKick: Boolean, onKick: () -> Unit) {
    GuessPanel(Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.88f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    player.nickname.take(1).uppercase(),
                    color = Color.Black,
                    fontWeight = FontWeight.Black,
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    player.nickname,
                    color = GuessInk,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(
                        stringResource(R.string.song_guess_host).takeIf { player.isHost },
                        stringResource(R.string.song_guess_songs_count, player.contributionCount),
                    ).joinToString(" · "),
                    color = GuessMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            GuessChip(
                text = stringResource(
                    if (player.ready) R.string.song_guess_ready else R.string.song_guess_waiting,
                ),
                selected = player.ready,
            )
            if (canKick) {
                IconButton(onClick = onKick) {
                    Icon(
                        Icons.Rounded.PersonRemove,
                        contentDescription = stringResource(R.string.song_guess_remove_player),
                        tint = GuessMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun DuelContribute(
    recent: List<Song>,
    library: List<Song>,
    playlists: List<UserPlaylist>,
    max: Int,
    busy: Boolean,
    error: String?,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onLock: (List<Song>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Map<String, Song>>(emptyMap()) }
    var sourceSongs by remember { mutableStateOf<List<Song>?>(null) }
    var showingPlaylists by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        val term = query.trim()
        if (term.length < 2) {
            results = null
            return@LaunchedEffect
        }
        delay(350L)
        searching = true
        results = YtMusicRepository.search(term, SearchFilter.SONGS)
            .getOrNull().orEmpty()
            .mapNotNull {
                when (it) {
                    is SearchResult.Track -> it.song
                    is SearchResult.TopTrack -> it.song
                    is SearchResult.Browse -> null
                }
            }
            .filter { Regex("[A-Za-z0-9_-]{11}").matches(it.videoId) }
        searching = false
    }

    fun toggle(song: Song) {
        selected = if (song.videoId in selected) {
            selected - song.videoId
        } else if (selected.size < max) {
            selected + (song.videoId to song)
        } else {
            selected
        }
    }

    DuelScaffold(
        stringResource(R.string.song_guess_contribute),
        stringResource(R.string.song_guess_lobby),
        onFaq,
        onExit,
    ) {
        GuessTitle(
            kicker = stringResource(R.string.song_guess_contribute),
            title = stringResource(R.string.song_guess_contribute_title),
            subtitle = stringResource(R.string.song_guess_contribute_subtitle, max),
        )
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(percent = 50))
                .background(Color.White.copy(alpha = 0.12f))
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = GuessMuted)
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(stringResource(R.string.song_guess_search_songs), color = GuessMuted)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = GuessInk),
                    cursorBrush = SolidColor(GuessInk),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (searching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            GuessChip(stringResource(R.string.song_guess_mixed)) {
                showingPlaylists = false
                sourceSongs = (recent + library).distinctBy { it.videoId }
                    .filter { Regex("[A-Za-z0-9_-]{11}").matches(it.videoId) }
            }
            GuessChip(stringResource(R.string.history)) {
                showingPlaylists = false
                sourceSongs = recent.distinctBy { it.videoId }
                    .filter { Regex("[A-Za-z0-9_-]{11}").matches(it.videoId) }
            }
            GuessChip(stringResource(R.string.playlists)) {
                showingPlaylists = true
                sourceSongs = null
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.song_guess_selected_count, selected.size),
            color = GuessMuted,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (showingPlaylists && results == null) {
                items(playlists, key = { it.playlistId }) { playlist ->
                    GuessPanel(Modifier.fillMaxWidth()) {
                        GuessRow(
                            icon = Icons.Rounded.Group,
                            title = playlist.title,
                            subtitle = playlist.subtitle,
                            onClick = {
                                scope.launch {
                                    sourceSongs = YtMusicRepository.browseSongs(playlist.browseId)
                                        .getOrNull()?.songs.orEmpty()
                                        .filter { Regex("[A-Za-z0-9_-]{11}").matches(it.videoId) }
                                    showingPlaylists = false
                                }
                            },
                        )
                    }
                }
            } else {
                val shown = results ?: sourceSongs ?: (recent + library)
                    .distinctBy { it.videoId }
                    .filter { Regex("[A-Za-z0-9_-]{11}").matches(it.videoId) }
                items(shown, key = { it.videoId }) { song ->
                    SongPickRow(song, song.videoId in selected) { toggle(song) }
                }
            }
        }
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Color(0xFFFDA4AF))
        }
        Spacer(Modifier.height(12.dp))
        GuessButton(
            text = if (busy) stringResource(R.string.song_guess_loading_songs)
            else stringResource(R.string.song_guess_lock_contribution),
            onClick = { onLock(selected.values.toList()) },
            enabled = !busy && selected.isNotEmpty(),
        )
    }
}

@Composable
private fun SongPickRow(song: Song, selected: Boolean, onClick: () -> Unit) {
    GuessPanel(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .clickable(onClick = onClick)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = song.artworkAt(160),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song.title,
                    color = GuessInk,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song.artist,
                    color = GuessMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color.White else Color.White.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun DuelRace(
    state: GuessRoomState,
    session: GuessSession,
    question: GuessQuestion?,
    audio: SongGuessAudio,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onHint: () -> Unit,
    onAnswer: (String, (Boolean, String, Int) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    var selected by remember(question?.index) { mutableStateOf<String?>(null) }
    var correctChoice by remember(question?.index) { mutableStateOf<String?>(null) }
    var points by remember(question?.index) { mutableIntStateOf(0) }
    var lyricPrompt by remember(question?.index) { mutableStateOf<String?>(null) }
    var lyricFailed by remember(question?.index) { mutableStateOf(false) }
    val me = state.players.firstOrNull { it.id == session.playerId }
    val rank = state.players
        .filter { !it.left }
        .sortedWith(compareByDescending<GuessPlayer> { it.score }.thenBy { it.answered })
        .indexOfFirst { it.id == session.playerId } + 1

    LaunchedEffect(question?.index, question?.type) {
        val current = question ?: return@LaunchedEffect
        lyricPrompt = null
        lyricFailed = false
        when (current.type) {
            "intro" -> audio.play(current.song.toSong(), 2_000L)
            "lyrics" -> {
                val song = current.song.toSong()
                val lines = withTimeoutOrNull(5_000L) {
                    runCatching {
                        LyricsRepository.lyrics(
                            videoId = song.videoId,
                            title = song.title,
                            artist = song.artist,
                            durationMs = song.durationMillis(),
                            album = song.albumName,
                            sources = AppSettings.lyricsSources.value,
                            order = AppSettings.lyricsSourceOrder.value,
                        )?.lines?.takeIf { EmbeddedLyrics.isSynced(it) }
                    }.getOrNull()
                }?.map { it.text.trim() }?.filter { it.length in 3..90 }.orEmpty()
                if (lines.size >= 2) {
                    lyricPrompt = lines[lines.size / 3]
                    audio.stop()
                } else {
                    lyricFailed = true
                    audio.play(song, 2_000L)
                }
            }
            else -> audio.stop()
        }
    }

    DuelScaffold(
        title = stringResource(R.string.song_guess_race),
        subtitle = question?.let {
            stringResource(R.string.song_guess_question, it.index + 1, it.total)
        } ?: stringResource(R.string.song_guess_race),
        onFaq = onFaq,
        onExit = onExit,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    stringResource(R.string.song_guess_score, formatGuessNumber(me?.score ?: 0)),
                    color = GuessMuted,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(R.string.song_guess_rank, rank.coerceAtLeast(1)),
                    color = GuessMuted,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(8.dp))
            GuessProgress(
                if (question == null || question.total == 0) 0f
                else (question.index + 1).toFloat() / question.total,
            )
            Spacer(Modifier.height(16.dp))
            if (question == null) {
                Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = GuessInk)
                }
            } else {
                when (question.type) {
                    "artwork" -> GuessArtwork(
                        song = question.song.toSong(),
                        modifier = Modifier.fillMaxWidth().height(250.dp),
                        blurDp = if (selected != null) 0 else listOf(30, 20, 11, 0)[question.hintLevel],
                    )
                    "lyrics" -> if (lyricFailed) {
                        GuessPanel(Modifier.fillMaxWidth()) {
                            Column(
                                Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                StoryWaveform(GuessAccent, LocalGuessReduceMotion.current, Modifier.fillMaxWidth().height(72.dp))
                                Text(stringResource(R.string.song_guess_listen), color = GuessInk, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else GuessPanel(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                lyricPrompt ?: stringResource(R.string.song_guess_listen),
                                color = GuessInk,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Black,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.song_guess_choose_answer),
                                color = GuessMuted,
                            )
                        }
                    }
                    else -> GuessPanel(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                Modifier
                                    .size(70.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .clickable {
                                        audio.play(
                                            question.song.toSong(),
                                            listOf(2_000L, 4_000L, 7_000L, 12_000L)[question.hintLevel],
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(R.string.song_guess_listen),
                                    tint = GuessInk,
                                    modifier = Modifier.size(36.dp),
                                )
                            }
                            StoryWaveform(GuessAccent, LocalGuessReduceMotion.current, Modifier.fillMaxWidth().height(72.dp))
                            Text(
                                stringResource(
                                    R.string.song_guess_seconds,
                                    listOf(2, 4, 7, 12)[question.hintLevel],
                                ),
                                color = GuessMuted,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    question.choices.forEachIndexed { index, choice ->
                        val visual = when {
                            selected == null -> AnswerVisualState.NORMAL
                            choice.videoId == correctChoice -> AnswerVisualState.CORRECT
                            choice.videoId == selected -> AnswerVisualState.WRONG
                            else -> AnswerVisualState.NORMAL
                        }
                        GuessAnswer(
                            letter = "ABCDE"[index].toString(),
                            title = choice.title,
                            subtitle = choice.artist,
                            state = visual,
                            onClick = {
                                if (selected == null) {
                                    selected = choice.videoId
                                    audio.stop()
                                    onAnswer(choice.videoId) { _, correctId, earned ->
                                        correctChoice = correctId
                                        points = earned
                                    }
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (selected == null) {
                    GuessButton(
                        text = "${stringResource(R.string.song_guess_hint)} · ${question.hintLevel}/3",
                        onClick = {
                            onHint()
                            if (question.type == "intro") {
                                val next = minOf(3, question.hintLevel + 1)
                                audio.play(
                                    question.song.toSong(),
                                    listOf(2_000L, 4_000L, 7_000L, 12_000L)[next],
                                )
                            }
                        },
                        primary = false,
                        enabled = question.hintLevel < 3,
                    )
                } else {
                    Text(
                        text = if (points > 0) {
                            stringResource(R.string.song_guess_points, formatGuessNumber(points))
                        } else {
                            stringResource(R.string.song_guess_zero_points)
                        },
                        color = GuessAccent,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.players.filter { !it.left }
                    .sortedWith(compareByDescending<GuessPlayer> { it.score }.thenBy { it.answered })
                    .take(5)
                    .forEach { player ->
                        GuessPanel(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(player.nickname, color = GuessInk, fontWeight = FontWeight.Bold)
                                    Text(
                                        stringResource(
                                            R.string.song_guess_progress,
                                            player.answered,
                                            state.effectiveQuestionCount,
                                        ),
                                        color = GuessMuted,
                                    )
                                }
                                Spacer(Modifier.height(7.dp))
                                GuessProgress(
                                    if (state.effectiveQuestionCount == 0) 0f
                                    else player.answered.toFloat() / state.effectiveQuestionCount,
                                )
                            }
                        }
                    }
            }
        }
    }
}

@Composable
private fun DuelPodium(
    state: GuessRoomState,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onBack: () -> Unit,
) {
    val ranked = state.players
        .sortedWith(
            compareByDescending<GuessPlayer> { it.score }
                .thenByDescending { it.correct }
                .thenBy { it.answered },
        )
    DuelScaffold(
        stringResource(R.string.song_guess_podium),
        stringResource(R.string.song_guess_duel_finished),
        onFaq,
        onExit,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            GuessTitle(
                kicker = stringResource(R.string.song_guess_duel_finished),
                title = ranked.firstOrNull()?.let {
                    stringResource(R.string.song_guess_winner, it.nickname)
                } ?: stringResource(R.string.song_guess_podium),
            )
            Spacer(Modifier.height(22.dp))
            if (ranked.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    PodiumBlock(ranked.getOrNull(1), 2, 96, Modifier.weight(1f))
                    PodiumBlock(ranked.getOrNull(0), 1, 132, Modifier.weight(1f))
                    PodiumBlock(ranked.getOrNull(2), 3, 74, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ranked.forEachIndexed { index, player ->
                    GuessPanel(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${index + 1}",
                                color = GuessAccent,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Black,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(player.nickname, color = GuessInk, fontWeight = FontWeight.Bold)
                                Text(
                                    stringResource(
                                        R.string.song_guess_correct_count,
                                        player.correct,
                                        state.effectiveQuestionCount,
                                    ),
                                    color = GuessMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Text(
                                stringResource(
                                    R.string.song_guess_points_label,
                                    formatGuessNumber(player.score),
                                ),
                                color = GuessInk,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            GuessButton(stringResource(R.string.song_guess_back_lobby), onBack)
        }
    }
}

@Composable
private fun PodiumBlock(player: GuessPlayer?, rank: Int, height: Int, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (player != null) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    player.nickname.take(1).uppercase(),
                    color = Color.Black,
                    fontWeight = FontWeight.Black,
                )
            }
            Spacer(Modifier.height(7.dp))
            Text(
                player.nickname,
                color = GuessInk,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatGuessNumber(player.score),
                color = GuessMuted,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(8.dp))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(height.dp)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 8.dp, bottomEnd = 8.dp))
                .background(
                    if (rank == 1) GuessAccent.copy(alpha = 0.78f)
                    else Color.White.copy(alpha = 0.16f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                rank.toString(),
                color = GuessInk,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Black,
            )
        }
    }
}

@Composable
private fun InviteQrDialog(link: String, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(onClick = onDismiss)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        GuessPanel(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Rounded.QrCode2,
                    contentDescription = null,
                    tint = GuessInk,
                    modifier = Modifier.size(30.dp),
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.song_guess_invite_qr),
                    color = GuessInk,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                )
                Spacer(Modifier.height(16.dp))
                QrCode(content = link, size = 230.dp)
                Spacer(Modifier.height(14.dp))
                Text(
                    link,
                    color = GuessMuted,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                GuessButton(stringResource(R.string.song_guess_stay), onDismiss, primary = false)
            }
        }
    }
}
