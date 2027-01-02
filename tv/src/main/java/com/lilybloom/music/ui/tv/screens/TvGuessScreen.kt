package com.lilybloom.music.ui.tv.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lilybloom.music.data.listentogether.ListenTogether
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UiState
import com.lilybloom.music.data.songguess.GuessQuestion
import com.lilybloom.music.data.songguess.GuessRoomState
import com.lilybloom.music.data.songguess.GuessSession
import com.lilybloom.music.data.songguess.SongGuessAvatar
import com.lilybloom.music.data.songguess.SongGuessClient
import com.lilybloom.music.data.songguess.SongGuessInvite
import com.lilybloom.music.data.songguess.toSong
import com.lilybloom.music.ui.MainViewModel
import com.lilybloom.music.ui.songguess.GuessSnippetSeconds
import com.lilybloom.music.ui.songguess.SongGuessAudio
import com.lilybloom.music.ui.songguess.guessSongIdentity
import com.lilybloom.music.ui.songguess.isGuessMusic
import com.lilybloom.music.ui.songguess.representativeGuessSnippetStart
import com.lilybloom.music.ui.tv.auth.TvQrCodeView
import com.lilybloom.music.ui.tv.components.TvArtwork
import com.lilybloom.music.ui.tv.components.TvButton
import com.lilybloom.music.ui.tv.components.TvChromePinned
import com.lilybloom.music.ui.tv.components.TvListHeader
import com.lilybloom.music.ui.tv.components.TvListRow
import com.lilybloom.music.ui.tv.components.TvTextField
import com.lilybloom.music.ui.tv.theme.TvGlass
import com.lilybloom.music.ui.tv.theme.TvType
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class TvGuessPage { MODE, SOLO, DUEL }

private data class TvSoloQuestion(
    val song: Song,
    val choices: List<Song>,
)

/**
 * Guess the Song on TV: Solo from this account's own listening, and the Duel
 * rooms phones play in, with A to E choices sized for a remote.
 */
@Composable
fun TvGuessScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
) {
    TvChromePinned()
    val context = LocalContext.current
    val audio = remember { SongGuessAudio(context.applicationContext) }
    DisposableEffect(audio) { onDispose { audio.stop() } }

    val historyState by viewModel.history.collectAsState()
    val libraryState by viewModel.library.collectAsState()
    val recent = (historyState as? UiState.Success)?.data.orEmpty()
    val libraryPage = (libraryState as? UiState.Success)?.data
    val pool = remember(recent, libraryPage) {
        (recent + libraryPage?.likedSongs.orEmpty() + libraryPage?.librarySongs.orEmpty())
            .filter { it.isGuessMusic() && it.title.isNotBlank() && it.artist.isNotBlank() }
            .distinctBy { guessSongIdentity(it.title, it.artist) }
            .distinctBy { it.videoId }
    }

    var page by remember { mutableStateOf(TvGuessPage.MODE) }
    LaunchedEffect(Unit) {
        viewModel.loadHistory()
        viewModel.loadPlaylists()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(start = 48.dp, end = 48.dp, top = 86.dp, bottom = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Guess the Song",
                    style = TvType.LargeTitle,
                    color = TvGlass.TextPrimary,
                )
                Text(
                    text = when (page) {
                        TvGuessPage.MODE -> "Hear a snippet, pick the song."
                        TvGuessPage.SOLO -> "Ten songs from your own listening."
                        TvGuessPage.DUEL -> "Race the room: everyone brings songs, nobody hears their own."
                    },
                    style = TvType.Callout,
                    color = TvGlass.TextSecondary,
                )
            }
            if (page != TvGuessPage.MODE) {
                TvButton(
                    text = "Modes",
                    onClick = {
                        audio.stop()
                        page = TvGuessPage.MODE
                    },
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))

        when (page) {
            TvGuessPage.MODE -> Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvGuessModeCard(
                    title = "Solo",
                    subtitle = "Ten questions from your history, liked songs and library. " +
                        "Hints stretch the snippet, five per game.",
                    icon = Icons.Rounded.Person,
                    action = "Play Solo",
                    enabled = pool.size >= 10,
                    modifier = Modifier.weight(1f),
                    onClick = { page = TvGuessPage.SOLO },
                )
                TvGuessModeCard(
                    title = "Duel",
                    subtitle = "Create a room or join with a code. Contribute up to five " +
                        "songs, then race everyone else to name theirs.",
                    icon = Icons.Rounded.Groups,
                    action = "Play Duel",
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    onClick = { page = TvGuessPage.DUEL },
                )
            }
            TvGuessPage.SOLO -> TvGuessSolo(pool = pool, audio = audio)
            TvGuessPage.DUEL -> TvGuessDuel(pool = pool, audio = audio)
        }
        if (page == TvGuessPage.MODE && pool.size < 10) {
            Text(
                text = "Solo needs at least ten songs in your history or library first.",
                style = TvType.Callout,
                color = TvGlass.TextTertiary,
            )
        }
    }
}

@Composable
private fun TvGuessModeCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    action: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(28.dp),
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Icon(
                imageVector = icon,
                contentDescription = null,
                tint = TvGlass.TextPrimary,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(text = title, style = TvType.Title, color = TvGlass.TextPrimary)
        Spacer(modifier = Modifier.height(7.dp))
        Text(text = subtitle, style = TvType.Callout, color = TvGlass.TextSecondary)
        Spacer(modifier = Modifier.height(20.dp))
        TvButton(text = action, isPrimary = true, enabled = enabled, onClick = onClick)
    }
}

/** A to E choices, one focusable row each. */
@Composable
private fun TvGuessChoices(
    choices: List<Pair<String, String>>,
    selectedId: String?,
    correctId: String?,
    enabled: Boolean,
    onPick: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEachIndexed { index, (id, label) ->
            val letter = ('A' + index).toString()
            TvListRow(
                title = "$letter.  $label",
                value = when {
                    correctId != null && id == correctId -> "Correct"
                    correctId != null && id == selectedId -> "Your pick"
                    else -> null
                },
                enabled = enabled,
                resting = when {
                    correctId != null && id == correctId -> Color(0xFF1E5B34)
                    correctId != null && id == selectedId -> Color(0xFF6E2430)
                    else -> Color.White.copy(alpha = 0.06f)
                },
                onClick = { onPick(id) },
            )
        }
    }
}

@Composable
private fun TvGuessSolo(pool: List<Song>, audio: SongGuessAudio) {
    var questions by remember { mutableStateOf<List<TvSoloQuestion>?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var correct by remember { mutableIntStateOf(0) }
    var hintsLeft by remember { mutableIntStateOf(5) }
    var hintLevel by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<String?>(null) }
    var finished by remember { mutableStateOf(false) }

    fun start() {
        val shuffled = pool.shuffled()
        questions = shuffled.take(10).map { song ->
            val decoys = shuffled
                .filter { guessSongIdentity(it.title, it.artist) != guessSongIdentity(song.title, song.artist) }
                .shuffled()
                .take(4)
            TvSoloQuestion(song, (decoys + song).shuffled())
        }
        index = 0
        score = 0
        correct = 0
        hintsLeft = 5
        hintLevel = 0
        selected = null
        finished = false
    }

    val current = questions?.getOrNull(index)
    fun playSnippet(level: Int) {
        val song = current?.song ?: return
        audio.playSnippet(
            song,
            GuessSnippetSeconds[level.coerceIn(0, 3)] * 1_000L,
            representativeGuessSnippetStart(song, emptyList()),
        )
    }

    when {
        questions == null -> Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "Ten snippets, five choices each.",
                style = TvType.Title,
                color = TvGlass.TextPrimary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "A snippet starts at ${GuessSnippetSeconds[0]} seconds. " +
                    "Each hint stretches it, and you have five hints for the game.",
                style = TvType.Callout,
                color = TvGlass.TextSecondary,
            )
            Spacer(modifier = Modifier.height(22.dp))
            TvButton(text = "Start", isPrimary = true, onClick = { start() })
        }
        finished || current == null -> Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "$correct of ${questions?.size ?: 10} correct",
                style = TvType.LargeTitle,
                color = TvGlass.TextPrimary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Score $score",
                style = TvType.Headline,
                color = TvGlass.TextSecondary,
            )
            Spacer(modifier = Modifier.height(22.dp))
            TvButton(text = "Play again", isPrimary = true, onClick = { start() })
        }
        else -> Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(30.dp),
        ) {
            Column(modifier = Modifier.width(330.dp)) {
                Text(
                    text = "Question ${index + 1} of ${questions?.size}",
                    style = TvType.Headline,
                    color = TvGlass.TextPrimary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Score $score · $correct correct · $hintsLeft hints left",
                    style = TvType.Callout,
                    color = TvGlass.TextSecondary,
                )
                Spacer(modifier = Modifier.height(22.dp))
                if (selected == null) {
                    Box(
                        modifier = Modifier
                            .size(150.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.09f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "?",
                            style = TvType.LargeTitle.copy(fontSize = 64.sp),
                            color = TvGlass.TextSecondary,
                        )
                    }
                } else {
                    TvArtwork(
                        url = current.song.thumbnailUrl,
                        px = 512,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.size(150.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = current.song.title,
                        style = TvType.Headline,
                        color = TvGlass.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = current.song.artist,
                        style = TvType.Callout,
                        color = TvGlass.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    TvButton(
                        text = "Play snippet",
                        icon = Icons.Rounded.PlayArrow,
                        isPrimary = true,
                        onClick = { playSnippet(hintLevel) },
                    )
                    TvButton(
                        text = "Hint · ${GuessSnippetSeconds[(hintLevel + 1).coerceAtMost(3)]}s",
                        enabled = selected == null && hintLevel < 3 && hintsLeft > 0,
                        onClick = {
                            hintLevel++
                            hintsLeft--
                            playSnippet(hintLevel)
                        },
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                TvGuessChoices(
                    choices = current.choices.map { it.videoId to "${it.title} — ${it.artist}" },
                    selectedId = selected,
                    correctId = if (selected == null) null else current.song.videoId,
                    enabled = selected == null,
                    onPick = { id ->
                        selected = id
                        audio.stop()
                        if (id == current.song.videoId) {
                            correct++
                            score += listOf(100, 80, 60, 40)[hintLevel.coerceIn(0, 3)]
                        }
                    },
                )
                if (selected != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    TvButton(
                        text = if (index + 1 >= (questions?.size ?: 0)) "See result" else "Next question",
                        isPrimary = true,
                        onClick = {
                            if (index + 1 >= (questions?.size ?: 0)) {
                                finished = true
                            } else {
                                index++
                                hintLevel = 0
                                selected = null
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvGuessDuel(pool: List<Song>, audio: SongGuessAudio) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf(SongGuessClient.server(context)) }
    var session by remember { mutableStateOf<GuessSession?>(null) }
    var state by remember { mutableStateOf<GuessRoomState?>(null) }
    var question by remember { mutableStateOf<GuessQuestion?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf(ListenTogether.nickname().ifBlank { "LilyBloom TV" }) }
    var codeInput by remember { mutableStateOf("") }
    var questionCount by remember { mutableIntStateOf(10) }
    val picked = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    var contributed by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    var correctId by remember { mutableStateOf<String?>(null) }
    var lastPoints by remember { mutableIntStateOf(0) }

    val invite by SongGuessInvite.pending.collectAsState()
    LaunchedEffect(invite) {
        val incoming = invite ?: return@LaunchedEffect
        SongGuessInvite.handled()
        incoming.serverUrl?.let { server = it }
        codeInput = incoming.code
    }

    // Live room state over the socket, with a poll behind it so a dropped
    // socket never strands the TV in a stale lobby.
    LaunchedEffect(session, server) {
        val current = session ?: return@LaunchedEffect
        launch {
            while (true) {
                try {
                    SongGuessClient.listen(server, current) { next ->
                        state = next
                        if (next.phase == "playing") {
                            scope.launch {
                                runCatching { SongGuessClient.state(server, current) }
                                    .onSuccess { question = it.question }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    delay(2_000L)
                }
            }
        }
        while (true) {
            delay(3_000L)
            runCatching { SongGuessClient.state(server, current) }
                .onSuccess {
                    state = it.state
                    if (it.state.phase == "playing") question = it.question
                }
        }
    }

    fun enter(next: GuessSession) {
        session = next
        state = next.state
        question = null
        contributed = false
        picked.clear()
        selected = null
        correctId = null
        failure = null
    }

    fun leave() {
        val current = session
        scope.launch {
            if (current != null) SongGuessClient.leave(server, current)
            session = null
            state = null
            question = null
            audio.stop()
        }
    }

    if (!failure.isNullOrBlank()) {
        Text(text = failure.orEmpty(), style = TvType.Callout, color = TvGlass.Destructive)
        Spacer(modifier = Modifier.height(10.dp))
    }

    val currentSession = session
    val currentState = state
    if (currentSession == null || currentState == null) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Bring songs, name everyone else's.",
                    style = TvType.Title,
                    color = TvGlass.TextPrimary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Each player contributes up to five songs to the pool. " +
                        "Your own songs never come up for you.",
                    style = TvType.Callout,
                    color = TvGlass.TextSecondary,
                )
                Spacer(modifier = Modifier.height(18.dp))
                TvTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    placeholder = "Your name in the room",
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    listOf(10, 20).forEach { count ->
                        TvButton(
                            text = "$count questions",
                            isPrimary = questionCount == count,
                            onClick = { questionCount = count },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                TvButton(
                    text = if (busy) "Working…" else "Create a room",
                    isPrimary = true,
                    enabled = !busy,
                    onClick = {
                        busy = true
                        failure = null
                        scope.launch {
                            runCatching {
                                SongGuessClient.create(
                                    server,
                                    name.ifBlank { "LilyBloom TV" },
                                    questionCount,
                                    5,
                                    SongGuessAvatar.payload(context),
                                )
                            }.onSuccess(::enter)
                                .onFailure { failure = it.message ?: "Could not create the room." }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Column(modifier = Modifier.width(400.dp)) {
                TvTextField(
                    value = codeInput,
                    onValueChange = {
                        codeInput = it.filter(Char::isLetterOrDigit)
                            .uppercase(Locale.ROOT)
                            .take(6)
                    },
                    placeholder = "Room code",
                    capitalization = KeyboardCapitalization.Characters,
                )
                Spacer(modifier = Modifier.height(14.dp))
                TvButton(
                    text = if (busy) "Working…" else "Join with code",
                    enabled = !busy && codeInput.length == 6,
                    onClick = {
                        busy = true
                        failure = null
                        scope.launch {
                            runCatching {
                                SongGuessClient.join(
                                    server,
                                    codeInput,
                                    name.ifBlank { "LilyBloom TV" },
                                    SongGuessAvatar.payload(context),
                                )
                            }.onSuccess(::enter)
                                .onFailure { failure = it.message ?: "Could not join that room." }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        return
    }

    val you = currentState.players.firstOrNull { it.id == currentSession.playerId }
    val isHost = currentState.hostId == currentSession.playerId

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(modifier = Modifier.width(320.dp).fillMaxHeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TvQrCodeView(
                    content = SongGuessInvite.inviteUrl(server, currentState.code),
                    size = 104.dp,
                )
                Spacer(modifier = Modifier.width(13.dp))
                Column {
                    Text(
                        text = currentState.code,
                        style = TvType.LargeTitle.copy(fontSize = 30.sp, letterSpacing = 3.sp),
                        color = TvGlass.TextPrimary,
                    )
                    Text(
                        text = "${currentState.players.size} players · pool ${currentState.poolSize}",
                        style = TvType.Caption,
                        color = TvGlass.TextSecondary,
                    )
                }
            }
            TvListHeader(title = "Players")
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(
                    currentState.players.sortedByDescending { it.score },
                    key = { it.id },
                ) { player ->
                    TvListRow(
                        title = player.nickname.ifBlank { "Player" } +
                            if (player.id == currentSession.playerId) " (you)" else "",
                        subtitle = when {
                            player.left -> "Left"
                            currentState.phase == "lobby" ->
                                "${player.contributionCount} songs" +
                                    if (player.ready) " · ready" else ""
                            else -> "${player.correct} correct"
                        } + if (player.isHost) " · host" else "",
                        value = if (currentState.phase == "lobby") null else "${player.score}",
                        enabled = isHost && player.id != currentSession.playerId &&
                            currentState.phase == "lobby",
                        onClick = {
                            scope.launch {
                                runCatching { SongGuessClient.kick(server, currentSession, player.id) }
                                    .onSuccess { state = it.state }
                            }
                        },
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            TvButton(text = "Leave room", destructive = true, onClick = { leave() })
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            when (currentState.phase) {
                "lobby" -> {
                    Text(
                        text = if (contributed) {
                            "Your songs are in. Ready up when the room is set."
                        } else {
                            "Pick up to five songs to contribute."
                        },
                        style = TvType.Headline,
                        color = TvGlass.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (!contributed) {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(pool.take(40), key = { it.videoId }) { song ->
                                val isPicked = song.videoId in picked
                                TvListRow(
                                    title = song.title,
                                    subtitle = song.artist,
                                    value = if (isPicked) "Picked ✓" else null,
                                    onClick = {
                                        if (isPicked) picked.remove(song.videoId)
                                        else if (picked.size < currentState.maxContributions) {
                                            picked.add(song.videoId)
                                        }
                                    },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        TvButton(
                            text = "Contribute ${picked.size} song${if (picked.size == 1) "" else "s"}",
                            isPrimary = true,
                            enabled = picked.isNotEmpty() && !busy,
                            onClick = {
                                busy = true
                                scope.launch {
                                    runCatching {
                                        SongGuessClient.contribute(
                                            server,
                                            currentSession,
                                            pool.filter { it.videoId in picked },
                                        )
                                    }.onSuccess {
                                        state = it.state
                                        contributed = true
                                    }.onFailure {
                                        failure = it.message ?: "Could not contribute those songs."
                                    }
                                    busy = false
                                }
                            },
                        )
                    } else {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            TvButton(
                                text = if (you?.ready == true) "Ready ✓" else "Ready",
                                isPrimary = you?.ready != true,
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            SongGuessClient.ready(
                                                server,
                                                currentSession,
                                                you?.ready != true,
                                            )
                                        }.onSuccess { state = it.state }
                                    }
                                },
                            )
                            if (isHost) {
                                TvButton(
                                    text = "Start the race",
                                    isPrimary = true,
                                    enabled = !busy,
                                    onClick = {
                                        busy = true
                                        scope.launch {
                                            runCatching { SongGuessClient.start(server, currentSession) }
                                                .onSuccess {
                                                    state = it.state
                                                    question = it.question
                                                    selected = null
                                                    correctId = null
                                                }
                                                .onFailure {
                                                    failure = it.message
                                                        ?: "The pool needs more songs or players."
                                                }
                                            busy = false
                                        }
                                    },
                                )
                            }
                        }
                        Text(
                            text = if (isHost) {
                                "Start when everyone has contributed and readied up."
                            } else {
                                "Waiting for the host to start."
                            },
                            style = TvType.Callout,
                            color = TvGlass.TextSecondary,
                            modifier = Modifier.padding(top = 14.dp),
                        )
                    }
                }
                "playing" -> {
                    val current = question
                    if (current == null) {
                        Text(
                            text = "Loading your next question…",
                            style = TvType.Headline,
                            color = TvGlass.TextPrimary,
                        )
                        LaunchedEffect(currentState.phase) {
                            runCatching { SongGuessClient.state(server, currentSession) }
                                .onSuccess { question = it.question }
                        }
                    } else {
                        Text(
                            text = "Question ${current.index + 1} of ${current.total}",
                            style = TvType.Headline,
                            color = TvGlass.TextPrimary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Your score ${you?.score ?: 0} · ${current.hintsLeft} hints left",
                            style = TvType.Callout,
                            color = TvGlass.TextSecondary,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            TvButton(
                                text = "Play snippet · ${GuessSnippetSeconds[current.hintLevel.coerceIn(0, 3)]}s",
                                icon = Icons.Rounded.PlayArrow,
                                isPrimary = true,
                                onClick = {
                                    val song = current.song.toSong()
                                    val started = audio.playSnippet(
                                        song,
                                        GuessSnippetSeconds[current.hintLevel.coerceIn(0, 3)] * 1_000L,
                                        representativeGuessSnippetStart(song, emptyList()),
                                    )
                                    scope.launch {
                                        runCatching {
                                            SongGuessClient.questionReady(
                                                server,
                                                currentSession,
                                                current.index,
                                                audioRequired = true,
                                            )
                                        }
                                        if (started) {
                                            runCatching {
                                                SongGuessClient.audioStarted(
                                                    server,
                                                    currentSession,
                                                    current.index,
                                                )
                                            }
                                        }
                                    }
                                },
                            )
                            TvButton(
                                text = "Hint",
                                enabled = selected == null && current.hintLevel < 3 &&
                                    current.hintsLeft > 0,
                                onClick = {
                                    scope.launch {
                                        runCatching { SongGuessClient.hint(server, currentSession) }
                                            .onSuccess {
                                                state = it.state
                                                question = it.question
                                            }
                                    }
                                },
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        TvGuessChoices(
                            choices = current.choices.map {
                                it.videoId to "${it.title} — ${it.artist}"
                            },
                            selectedId = selected,
                            correctId = correctId,
                            enabled = selected == null,
                            onPick = { id ->
                                selected = id
                                audio.stop()
                                scope.launch {
                                    runCatching {
                                        SongGuessClient.answer(
                                            server,
                                            currentSession,
                                            current.index,
                                            id,
                                        )
                                    }.onSuccess { answer ->
                                        state = answer.state
                                        correctId = answer.correctChoiceId
                                        lastPoints = answer.points
                                        delay(1_600L)
                                        question = answer.question
                                        selected = null
                                        correctId = null
                                        if (answer.state.phase == "finished") question = null
                                    }.onFailure {
                                        failure = it.message ?: "That answer did not land."
                                        selected = null
                                    }
                                }
                            },
                        )
                        if (correctId != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (lastPoints > 0) "+$lastPoints points" else "Not that one.",
                                style = TvType.Headline,
                                color = TvGlass.TextPrimary,
                            )
                        }
                    }
                }
                else -> {
                    val ranked = currentState.players.sortedByDescending { it.score }
                    Text(
                        text = "Final scores",
                        style = TvType.Title,
                        color = TvGlass.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        items(ranked, key = { it.id }) { player ->
                            TvListRow(
                                title = "${ranked.indexOf(player) + 1}.  ${player.nickname}",
                                subtitle = "${player.correct} correct",
                                value = "${player.score}",
                                enabled = false,
                                onClick = {},
                            )
                        }
                    }
                    if (isHost) {
                        Spacer(modifier = Modifier.height(12.dp))
                        TvButton(
                            text = "Rematch",
                            isPrimary = true,
                            onClick = {
                                scope.launch {
                                    runCatching { SongGuessClient.rematch(server, currentSession) }
                                        .onSuccess {
                                            state = it.state
                                            question = null
                                            contributed = false
                                            picked.clear()
                                        }
                                        .onFailure { failure = it.message }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
