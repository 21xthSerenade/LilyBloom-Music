package com.lilybloom.music.ui.songguess

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lilybloom.music.R
import com.lilybloom.music.data.LocalMediaRepository
import com.lilybloom.music.data.YtMusicRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.UserPlaylist
import com.lilybloom.music.download.Downloads
import com.lilybloom.music.ui.replay.StoryVinyl
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

internal enum class SoloSource { MOST_PLAYED, HISTORY, LIKED, DOWNLOADS, PLAYLIST, LOCAL, MIXED }
internal enum class GuessType { INTRO, LYRICS, ARTWORK }

internal data class SoloChoice(
    val id: String,
    val title: String,
    val subtitle: String,
    val titleRomanized: String? = null,
)

internal data class SoloQuestion(
    val song: Song,
    val type: GuessType,
    val choices: List<SoloChoice>,
    val correctChoiceId: String,
    val lyricPrompt: String? = null,
    val lyricPromptRomanized: String? = null,
    val snippetStartMs: Long = 0L,
)

internal data class SoloResult(
    val score: Int,
    val correct: Int,
    val total: Int,
    val longestStreak: Int,
    val hintsUsed: Int,
    val fastestMs: Long?,
    val typeCorrect: Map<GuessType, Int>,
)

@Composable
internal fun SongGuessSolo(
    recent: List<Song>,
    library: List<Song>,
    likedSongs: List<Song>,
    playlists: List<UserPlaylist>,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onPlayingChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audio = remember { SongGuessAudio(context.applicationContext) }
    var source by remember { mutableStateOf(SoloSource.MIXED) }
    var downloads by remember { mutableStateOf<List<Song>?>(null) }
    var local by remember { mutableStateOf<List<Song>?>(null) }
    var playlistSongs by remember { mutableStateOf<Map<String, List<Song>>>(emptyMap()) }
    var selectedPlaylist by remember { mutableStateOf<UserPlaylist?>(null) }
    var loadingPlaylist by remember { mutableStateOf(false) }
    var questions by remember { mutableStateOf<List<SoloQuestion>?>(null) }
    var building by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SoloResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(audio) {
        onDispose { audio.stop() }
    }
    LaunchedEffect(Unit) {
        downloads = runCatching { Downloads.getDownloadedSongs(context) }.getOrDefault(emptyList())
        local = runCatching { LocalMediaRepository.getLocalMusic(context) }.getOrDefault(emptyList())
    }
    LaunchedEffect(questions, result) {
        onPlayingChange(questions != null && result == null)
    }

    val liked = remember(likedSongs) { likedSongs }
    val mostPlayed = remember(recent) {
        recent.groupBy { it.videoId }
            .values
            .sortedByDescending { it.size }
            .map { it.first() }
    }
    val mixed = remember(recent, library, downloads, local) {
        (recent + library + downloads.orEmpty() + local.orEmpty())
            .distinctBy { guessSongIdentity(it.title, it.artist) }
    }
    val sourceSongs = when (source) {
        SoloSource.MOST_PLAYED -> mostPlayed
        SoloSource.HISTORY -> recent.distinctBy { guessSongIdentity(it.title, it.artist) }
        SoloSource.LIKED -> liked.distinctBy { guessSongIdentity(it.title, it.artist) }
        SoloSource.DOWNLOADS -> downloads.orEmpty()
        SoloSource.PLAYLIST -> selectedPlaylist?.let { playlistSongs[it.browseId] }.orEmpty()
        SoloSource.LOCAL -> local.orEmpty()
        SoloSource.MIXED -> mixed
    }

    fun start() {
        if (building) return
        building = true
        error = null
        scope.launch {
            val built = buildSoloQuestions(context, sourceSongs)
            building = false
            if (built == null) {
                error = context.getString(R.string.song_guess_need_songs)
            } else {
                result = null
                questions = built
            }
        }
    }

    when {
        building -> GuessLoadingScreen()
        result != null -> SoloResultScreen(
            result = result!!,
            onFaq = onFaq,
            onExit = onExit,
            onPlayAgain = {
                result = null
                questions = null
            },
        )
        questions != null -> SoloGame(
            questions = questions!!,
            audio = audio,
            onFaq = onFaq,
            onExit = onExit,
            onFinished = { result = it },
        )
        else -> Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            SongGuessTopBar(
                title = stringResource(R.string.song_guess_title),
                subtitle = stringResource(R.string.song_guess_solo).uppercase(),
                onFaq = onFaq,
                onExit = onExit,
            )
            Spacer(Modifier.height(22.dp))
            GuessTitle(
                kicker = stringResource(R.string.song_guess_source),
                title = stringResource(R.string.song_guess_source_title),
            )
            Spacer(Modifier.height(16.dp))
            GuessPanel(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(150.dp)) {
                    StoryVinyl(
                        accent = GuessAccent,
                        reduceMotion = LocalGuessReduceMotion.current,
                        modifier = Modifier.align(Alignment.CenterEnd).size(150.dp),
                    )
                    Column(Modifier.padding(18.dp)) {
                        Text(
                            text = stringResource(R.string.song_guess_mixed_rounds),
                            color = GuessInk,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.song_guess_mixed_rounds_subtitle),
                            color = GuessMuted,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            SourceChips(source) { source = it }
            if (source == SoloSource.PLAYLIST) {
                Spacer(Modifier.height(12.dp))
                if (playlists.isEmpty()) {
                    Text(
                        text = stringResource(R.string.song_guess_need_songs),
                        color = GuessMuted,
                    )
                } else {
                    GuessPanel(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            playlists.take(12).forEach { playlist ->
                                GuessRow(
                                    icon = Icons.Rounded.PlaylistPlay,
                                    title = playlist.title,
                                    subtitle = playlist.subtitle,
                                    onClick = {
                                        selectedPlaylist = playlist
                                        if (playlist.browseId !in playlistSongs) {
                                            loadingPlaylist = true
                                            scope.launch {
                                                val songs = YtMusicRepository
                                                    .browseSongs(playlist.browseId)
                                                    .getOrNull()?.songs.orEmpty()
                                                playlistSongs = playlistSongs + (playlist.browseId to songs)
                                                loadingPlaylist = false
                                            }
                                        }
                                    },
                                    trailing = {
                                        if (selectedPlaylist?.browseId == playlist.browseId) {
                                            GuessChip(stringResource(R.string.song_guess_selected_count, sourceSongs.size), true)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            GuessPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    GuessRow(
                        icon = Icons.Rounded.Shuffle,
                        title = stringResource(R.string.song_guess_mixed),
                        subtitle = stringResource(R.string.song_guess_mixed_rounds_subtitle),
                    )
                    GuessRow(
                        icon = Icons.Rounded.History,
                        title = stringResource(R.string.song_guess_intro),
                        subtitle = stringResource(R.string.song_guess_seconds, 5),
                    )
                }
            }
            error?.let {
                Spacer(Modifier.height(12.dp))
                Text(it, color = GuessAccent, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(16.dp))
            GuessButton(
                text = if (building || loadingPlaylist) {
                    stringResource(R.string.song_guess_loading_songs)
                } else {
                    stringResource(R.string.song_guess_start)
                },
                onClick = ::start,
                enabled = !building && !loadingPlaylist,
            )
        }
    }
}

@Composable
private fun SourceChips(selected: SoloSource, onSelect: (SoloSource) -> Unit) {
    val items = listOf(
        SoloSource.MIXED to R.string.song_guess_mixed,
        SoloSource.MOST_PLAYED to R.string.song_guess_most_played,
        SoloSource.HISTORY to R.string.history,
        SoloSource.LIKED to R.string.auto_liked,
        SoloSource.DOWNLOADS to R.string.downloads,
        SoloSource.PLAYLIST to R.string.playlists,
        SoloSource.LOCAL to R.string.local_music,
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { (source, label) ->
                    GuessChip(
                        text = stringResource(label),
                        selected = selected == source,
                        onClick = { onSelect(source) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SoloGame(
    questions: List<SoloQuestion>,
    audio: SongGuessAudio,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onFinished: (SoloResult) -> Unit,
) {
    var index by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var correctCount by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var longestStreak by remember { mutableIntStateOf(0) }
    var hintsUsed by remember { mutableIntStateOf(0) }
    var fastestMs by remember { mutableStateOf<Long?>(null) }
    var typeCorrect by remember { mutableStateOf<Map<GuessType, Int>>(emptyMap()) }
    var hintLevel by remember(index) { mutableIntStateOf(0) }
    var selected by remember(index) { mutableStateOf<String?>(null) }
    var lastPoints by remember(index) { mutableIntStateOf(0) }
    var startedAt by remember(index) { mutableStateOf<Long?>(null) }
    var loadedAudioKey by remember(index) { mutableStateOf<String?>(null) }
    val audioState by audio.state.collectAsStateWithLifecycle()
    val firstPlayingAt by audio.firstPlayingAtMs.collectAsStateWithLifecycle()
    val question = questions[index]
    val snippetDurations = GuessSnippetDurationsMs

    fun playSnippet(level: Int = hintLevel) {
        loadedAudioKey = "snippet:$index:$level"
        audio.playSnippet(question.song, snippetDurations[level], question.snippetStartMs)
    }

    LaunchedEffect(index) {
        // Listening stages start paused; their score clock starts when
        // audio first truly plays. Other stages start when shown.
        startedAt = if (question.type == GuessType.INTRO) null else System.currentTimeMillis()
        loadedAudioKey = null
        audio.stop()
        if (question.type != GuessType.LYRICS) {
            audio.prepare(question.song, question.snippetStartMs)
        }
    }
    LaunchedEffect(firstPlayingAt, index) {
        if (question.type == GuessType.INTRO && startedAt == null) {
            startedAt = firstPlayingAt
        }
    }
    DisposableEffect(Unit) {
        onDispose { audio.stop() }
    }

    fun hint() {
        if (selected != null || hintLevel >= 3) return
        hintLevel += 1
        hintsUsed += 1
        when (question.type) {
            GuessType.INTRO -> if (startedAt != null) playSnippet(hintLevel)
            GuessType.ARTWORK -> Unit
            GuessType.LYRICS -> Unit
        }
    }

    fun answer(choice: SoloChoice) {
        if (selected != null) return
        selected = choice.id
        audio.stop()
        val elapsed = startedAt?.let { System.currentTimeMillis() - it } ?: 0L
        val correct = choice.id == question.correctChoiceId
        lastPoints = if (correct) {
            val base = listOf(1000, 700, 450, 250)[hintLevel]
            val speed = (500f * max(0f, 1f - elapsed / 20_000f)).toInt()
            base + speed + min(250, streak * 50)
        } else {
            0
        }
        score += lastPoints
        if (correct) {
            correctCount += 1
            streak += 1
            longestStreak = max(longestStreak, streak)
            fastestMs = min(fastestMs ?: elapsed, elapsed)
            typeCorrect = typeCorrect + (question.type to ((typeCorrect[question.type] ?: 0) + 1))
        } else {
            streak = 0
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        SongGuessTopBar(
            title = stringResource(R.string.song_guess_round, index + 1, questions.size),
            subtitle = when (question.type) {
                GuessType.INTRO -> stringResource(R.string.song_guess_intro)
                GuessType.LYRICS -> stringResource(R.string.song_guess_lyrics)
                GuessType.ARTWORK -> stringResource(R.string.song_guess_artwork)
            }.uppercase(),
            onFaq = onFaq,
            onExit = onExit,
        )
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                stringResource(R.string.song_guess_score, formatGuessNumber(score)),
                color = GuessMuted,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.song_guess_streak, streak),
                color = GuessMuted,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(8.dp))
        GuessProgress((index + 1).toFloat() / questions.size)
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(
                when (question.type) {
                    GuessType.INTRO -> R.string.song_guess_question_song
                    GuessType.LYRICS -> R.string.song_guess_question_lyric_song
                    GuessType.ARTWORK -> R.string.song_guess_question_album
                },
            ),
            color = GuessInk,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
        )
        Spacer(Modifier.height(10.dp))

        when (question.type) {
            GuessType.INTRO -> GuessPanel(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    GuessSnippetButton(
                        state = audioState,
                        loaded = loadedAudioKey == "snippet:$index:$hintLevel",
                        onClick = {
                            val key = "snippet:$index:$hintLevel"
                            when {
                                loadedAudioKey == key && audioState == GuessAudioState.PLAYING ->
                                    audio.pause()
                                loadedAudioKey == key && audioState == GuessAudioState.PAUSED ->
                                    audio.resume()
                                else -> playSnippet(hintLevel)
                            }
                        },
                    )
                    GuessSpectrum(
                        playing = audioState == GuessAudioState.PLAYING &&
                            loadedAudioKey == "snippet:$index:$hintLevel",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.song_guess_listen),
                        color = GuessInk,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        stringResource(
                            R.string.song_guess_seconds,
                            GuessSnippetSeconds[hintLevel],
                        ),
                        color = GuessMuted,
                    )
                }
            }
            GuessType.LYRICS -> GuessPanel(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = question.lyricPrompt.orEmpty(),
                        color = GuessInk,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                    )
                    question.lyricPromptRomanized?.takeIf { it.isNotBlank() }?.let { romanized ->
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = romanized,
                            color = GuessMuted,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = when (hintLevel) {
                            0 -> "？？？"
                            1 -> question.song.artist
                            else -> {
                                val correctLine = question.choices
                                    .firstOrNull { it.id == question.correctChoiceId }?.title.orEmpty()
                                val words = correctLine.split(Regex("\\s+")).filter { it.isNotBlank() }
                                val shown = if (hintLevel == 2) {
                                    words.take(2).joinToString(" ")
                                } else {
                                    words.take((words.size + 1) / 2).joinToString(" ")
                                }
                                listOf(question.song.artist, shown).filter { it.isNotBlank() }
                                    .joinToString(" · ")
                            }
                        },
                        color = GuessAccent,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            GuessType.ARTWORK -> Box(Modifier.fillMaxWidth()) {
                GuessArtwork(
                    song = question.song,
                    modifier = Modifier.fillMaxWidth().height(250.dp),
                    blurDp = if (selected != null) 0 else listOf(10, 6, 3, 0)[hintLevel],
                )
                GuessChip(
                    text = stringResource(R.string.song_guess_blur_level, hintLevel + 1),
                    selected = true,
                    onClick = null,
                )
                if (hintLevel == 3 && selected == null) {
                    Box(
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
                    ) {
                        GuessSnippetButton(
                            state = audioState,
                            loaded = loadedAudioKey == "snippet:$index:0",
                            onClick = {
                                when {
                                    loadedAudioKey == "snippet:$index:0" &&
                                        audioState == GuessAudioState.PLAYING -> audio.pause()
                                    loadedAudioKey == "snippet:$index:0" &&
                                        audioState == GuessAudioState.PAUSED -> audio.resume()
                                    else -> playSnippet(0)
                                }
                            },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            question.choices.forEachIndexed { choiceIndex, choice ->
                val state = when {
                    selected == null -> AnswerVisualState.NORMAL
                    choice.id == question.correctChoiceId -> AnswerVisualState.CORRECT
                    choice.id == selected -> AnswerVisualState.WRONG
                    else -> AnswerVisualState.NORMAL
                }
                GuessAnswer(
                    letter = "ABCDE"[choiceIndex].toString(),
                    title = choice.title,
                    subtitle = listOfNotNull(choice.titleRomanized, choice.subtitle)
                        .joinToString(" · "),
                    state = state,
                    onClick = { answer(choice) },
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        if (selected == null) {
            GuessButton(
                text = "${stringResource(R.string.song_guess_hint)} · ${hintLevel}/3",
                onClick = ::hint,
                primary = false,
                enabled = hintLevel < 3,
            )
        } else {
            GuessPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = if (selected == question.correctChoiceId) {
                            stringResource(R.string.song_guess_correct)
                        } else {
                            stringResource(R.string.song_guess_wrong)
                        },
                        color = GuessInk,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                    )
                    Text(
                        text = "${question.song.title} · ${question.song.artist}",
                        color = GuessMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (lastPoints > 0) {
                            stringResource(R.string.song_guess_points, formatGuessNumber(lastPoints))
                        } else {
                            stringResource(R.string.song_guess_zero_points)
                        },
                        color = GuessAccent,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                GuessButton(
                    text = stringResource(
                        when {
                            loadedAudioKey == "preview:$index" &&
                                audioState == GuessAudioState.PLAYING -> R.string.pause
                            loadedAudioKey == "preview:$index" &&
                                audioState == GuessAudioState.LOADING -> R.string.song_guess_loading_songs
                            loadedAudioKey == "preview:$index" &&
                                audioState == GuessAudioState.ERROR -> R.string.song_guess_audio_failed
                            else -> R.string.song_guess_play_song
                        },
                    ),
                    onClick = {
                        val key = "preview:$index"
                        when {
                            loadedAudioKey == key && audioState == GuessAudioState.LOADING -> Unit
                            loadedAudioKey == key && audioState == GuessAudioState.PLAYING ->
                                audio.pause()
                            loadedAudioKey == key && audioState == GuessAudioState.PAUSED ->
                                audio.resume()
                            else -> {
                                loadedAudioKey = key
                                audio.preview(question.song)
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    primary = false,
                )
                GuessButton(
                    text = if (index == questions.lastIndex) {
                        stringResource(R.string.song_guess_see_result)
                    } else {
                        stringResource(R.string.song_guess_next)
                    },
                    onClick = {
                        audio.stop()
                        loadedAudioKey = null
                        if (index == questions.lastIndex) {
                            onFinished(
                                SoloResult(
                                    score = score,
                                    correct = correctCount,
                                    total = questions.size,
                                    longestStreak = longestStreak,
                                    hintsUsed = hintsUsed,
                                    fastestMs = fastestMs,
                                    typeCorrect = typeCorrect,
                                ),
                            )
                        } else {
                            index += 1
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SoloResultScreen(
    result: SoloResult,
    onFaq: () -> Unit,
    onExit: () -> Unit,
    onPlayAgain: () -> Unit,
) {
    val context = LocalContext.current
    val title = when {
        (result.typeCorrect[GuessType.INTRO] ?: 0) >= 3 -> R.string.song_guess_title_two_second
        (result.typeCorrect[GuessType.LYRICS] ?: 0) >= 2 -> R.string.song_guess_title_lyric
        (result.typeCorrect[GuessType.ARTWORK] ?: 0) >= 2 -> R.string.song_guess_title_artwork
        else -> R.string.song_guess_title_bloom
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        SongGuessTopBar(
            title = stringResource(R.string.song_guess_result),
            subtitle = stringResource(R.string.song_guess_title).uppercase(),
            onFaq = onFaq,
            onExit = onExit,
        )
        Spacer(Modifier.height(24.dp))
        GuessTitle(
            kicker = stringResource(R.string.song_guess_your_title),
            title = stringResource(title),
            subtitle = stringResource(
                R.string.song_guess_correct_count,
                result.correct,
                result.total,
            ),
        )
        Spacer(Modifier.height(18.dp))
        GuessPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = formatGuessNumber(result.score),
                    color = GuessInk,
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Black,
                )
                Text(stringResource(R.string.song_guess_total_score), color = GuessMuted)
                result.fastestMs?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(
                            R.string.song_guess_fastest,
                            "%.1f".format(it / 1000f),
                        ),
                        color = GuessAccent,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ResultStat(
                "×${result.longestStreak}",
                stringResource(R.string.song_guess_longest_streak),
                Modifier.weight(1f),
            )
            ResultStat(
                result.hintsUsed.toString(),
                stringResource(R.string.song_guess_hints_used),
                Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        ResultStat(
            "${if (result.total == 0) 0 else result.correct * 100 / result.total}%",
            stringResource(R.string.song_guess_accuracy),
            Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(18.dp))
        GuessButton(stringResource(R.string.song_guess_play_again), onPlayAgain)
        Spacer(Modifier.height(9.dp))
        GuessButton(
            text = stringResource(R.string.song_guess_share_result),
            onClick = {
                val text = context.getString(
                    R.string.song_guess_share_text,
                    formatGuessNumber(result.score),
                    result.correct,
                    result.total,
                )
                context.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        },
                        null,
                    ),
                )
            },
            primary = false,
        )
    }
}

@Composable
private fun ResultStat(value: String, label: String, modifier: Modifier) {
    GuessPanel(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(
                value,
                color = GuessInk,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
            )
            Text(label, color = GuessMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private suspend fun buildSoloQuestions(
    context: android.content.Context,
    source: List<Song>,
): List<SoloQuestion>? {
    val pool = source
        .filter { it.isGuessMusic() && it.title.isNotBlank() && it.artist.isNotBlank() }
        .distinctBy { guessSongIdentity(it.title, it.artist) }
    if (pool.size < 5) return null
    val total = min(10, pool.size)
    val songs = pool.shuffled().take(total)
    val types = List(total) { index ->
        when (index % 10) {
            0, 1, 2, 3 -> GuessType.INTRO
            4, 5, 6 -> GuessType.LYRICS
            else -> GuessType.ARTWORK
        }
    }.shuffled()
    // Prepare every stage, including romanization and snippet starts, before
    // SoloGame is composed. The loading screen covers this work and the score
    // timer cannot start early.
    return coroutineScope {
        songs.mapIndexed { index, song ->
            async {
                when (types[index]) {
                    GuessType.LYRICS -> lyricQuestion(context, song, pool)
                        ?: introQuestion(context, song, pool)
                    GuessType.ARTWORK -> albumQuestion(context, song, pool)
                        ?: introQuestion(context, song, pool)
                    GuessType.INTRO -> introQuestion(context, song, pool)
                }
            }
        }.awaitAll()
    }
}

private suspend fun introQuestion(
    context: android.content.Context,
    song: Song,
    pool: List<Song>,
): SoloQuestion {
    val lines = fetchGuessSyncedLines(context, song)
    return songQuestion(
        song = song,
        pool = pool,
        type = GuessType.INTRO,
        snippetStartMs = representativeGuessSnippetStart(song, lines),
    )
}

private suspend fun lyricQuestion(
    context: android.content.Context,
    song: Song,
    pool: List<Song>,
): SoloQuestion? {
    val lines = fetchGuessSyncedLines(context, song)
    val texts = lines.map { it.text.trim() }.distinct()
    if (texts.size < 2) return null
    val prompt = texts[texts.size / 3]
    val base = songQuestion(
        song = song,
        pool = pool,
        type = GuessType.LYRICS,
        snippetStartMs = representativeGuessSnippetStart(song, lines),
    )
    val romanized = romanizeGuessStage(
        song = song,
        prompt = prompt,
        choices = base.choices.map { it.title },
    ) ?: return null
    return base.copy(
        choices = base.choices.mapIndexed { index, choice ->
            choice.copy(titleRomanized = romanized.choices[index])
        },
        lyricPrompt = prompt,
        lyricPromptRomanized = romanized.prompt,
    )
}

private suspend fun albumQuestion(
    context: android.content.Context,
    song: Song,
    pool: List<Song>,
): SoloQuestion? {
    val album = song.albumName?.trim().orEmpty()
    if (album.isBlank()) return null
    val distractors = pool
        .filter {
            it.videoId != song.videoId &&
                !it.albumName.isNullOrBlank() &&
                !it.albumName.equals(album, ignoreCase = true)
        }
        .distinctBy { it.albumName!!.trim().lowercase(Locale.ROOT) }
        .shuffled()
        .sortedByDescending {
            if (it.artist.equals(song.artist, true)) 1 else 0
        }
        .take(4)
    if (distractors.size < 4) return null
    val choices = (distractors + song).shuffled().map {
        SoloChoice(
            id = "album:${it.albumId ?: it.albumName}",
            title = it.albumName!!.trim(),
            subtitle = it.artist,
        )
    }
    val lines = fetchGuessSyncedLines(context, song)
    return SoloQuestion(
        song = song,
        type = GuessType.ARTWORK,
        choices = choices,
        correctChoiceId = "album:${song.albumId ?: song.albumName}",
        snippetStartMs = representativeGuessSnippetStart(song, lines),
    )
}

private fun songQuestion(
    song: Song,
    pool: List<Song>,
    type: GuessType,
    snippetStartMs: Long = 0L,
): SoloQuestion {
    val correctIdentity = guessSongIdentity(song.title, song.artist)
    val distractors = pool
        .filter { guessSongIdentity(it.title, it.artist) != correctIdentity }
        .distinctBy { guessSongIdentity(it.title, it.artist) }
        .shuffled()
        .sortedByDescending {
            (if (it.artist.equals(song.artist, true)) 2 else 0) +
                (if (scriptOf(it.title) == scriptOf(song.title)) 1 else 0)
        }
        .take(4)
    val choices = (distractors + song).shuffled().map {
        SoloChoice(it.videoId, it.title, it.artist)
    }
    return SoloQuestion(song, type, choices, song.videoId, snippetStartMs = snippetStartMs)
}

private fun scriptOf(text: String): String = when {
    text.any { it in '\u3040'..'\u30ff' || it in '\u3400'..'\u9fff' } -> "cjk"
    text.any { it in '\uac00'..'\ud7af' } -> "hangul"
    text.any { it in '\u0600'..'\u06ff' } -> "arabic"
    text.any { it in '\u0e00'..'\u0e7f' } -> "thai"
    text.any { it in '\u0400'..'\u04ff' } -> "cyrillic"
    else -> "latin"
}
