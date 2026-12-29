package com.lilybloom.music.data.songguess

import android.content.Context
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DuelHistoryPlayer(
    val playerId: String,
    val nickname: String,
    val avatarFile: String? = null,
    val score: Int,
    val correct: Int,
    val answered: Int,
    val rank: Int,
    val isMe: Boolean = false,
)

@Serializable
data class DuelHistoryEntry(
    val id: String,
    val roomCode: String,
    val finishedAtMs: Long,
    val rank: Int,
    val totalPlayers: Int,
    val score: Int,
    val correct: Int,
    val questionCount: Int,
    /** Stable key such as win_1, second_2, middle_3, last_1, or tie_1. */
    val variationKey: String,
    val players: List<DuelHistoryPlayer>,
) {
    val won: Boolean get() = rank == 1
    val tied: Boolean get() = variationKey.startsWith("tie_")
}

object DuelOutcome {
    fun rankedPlayers(state: GuessRoomState): List<GuessPlayer> = state.players
        .filter { !it.left || it.answered > 0 }
        .sortedWith(
            compareByDescending<GuessPlayer> { it.score }
                .thenByDescending { it.correct }
                .thenBy { it.answered }
                .thenBy { it.nickname.lowercase() },
        )

    fun rankOf(ranked: List<GuessPlayer>, playerId: String): Int {
        val me = ranked.firstOrNull { it.id == playerId } ?: return ranked.size.coerceAtLeast(1)
        return 1 + ranked.count { other ->
            other.score > me.score || (other.score == me.score && other.correct > me.correct)
        }
    }

    fun variationKey(state: GuessRoomState, playerId: String): String {
        val ranked = rankedPlayers(state)
        val me = ranked.firstOrNull { it.id == playerId }
        val rank = rankOf(ranked, playerId)
        val tiedFirst = rank == 1 && me != null && ranked.any {
            it.id != playerId && it.score == me.score && it.correct == me.correct
        }
        val group = when {
            tiedFirst -> "tie"
            rank == 1 -> "win"
            rank == ranked.size && ranked.size > 2 -> "last"
            rank == 2 -> "second"
            rank == 3 -> "third"
            rank == ranked.size -> "last"
            else -> "middle"
        }
        val seed = "${state.code}:$playerId:${state.finishedAtMs}:$rank:${ranked.size}"
            .fold(0) { acc, char -> acc * 31 + char.code }
        return "${group}_${(seed and Int.MAX_VALUE) % 3 + 1}"
    }
}

/**
 * Local-only duel history. Other players' nicknames and small avatar copies are
 * captured from the final room state, so history and share posters keep working
 * after the Cloudflare room expires.
 */
object SongGuessDuelHistory {
    private const val MAX_ENTRIES = 50
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    suspend fun load(context: Context): List<DuelHistoryEntry> = withContext(Dispatchers.IO) {
        mutex.withLock { read(context) }
    }

    suspend fun saveFinal(
        context: Context,
        server: String,
        session: GuessSession,
        state: GuessRoomState,
    ): DuelHistoryEntry? {
        if (state.phase != "finished") return null
        val ranked = DuelOutcome.rankedPlayers(state)
        val me = ranked.firstOrNull { it.id == session.playerId } ?: return null
        val finishedAt = state.finishedAtMs.takeIf { it > 0 } ?: System.currentTimeMillis()
        val id = "${state.code}-${session.playerId}-$finishedAt"
        val existing = load(context).firstOrNull { it.id == id }
        if (existing != null) return existing

        val avatarFiles = ranked.associate { player ->
            player.id to SongGuessClient.fetchAvatarBytes(server, player.avatarUrl)
                ?.let { bytes -> storeAvatar(context, bytes) }
        }
        val entry = DuelHistoryEntry(
            id = id,
            roomCode = state.code,
            finishedAtMs = finishedAt,
            rank = DuelOutcome.rankOf(ranked, session.playerId),
            totalPlayers = ranked.size,
            score = me.score,
            correct = me.correct,
            questionCount = state.effectiveQuestionCount,
            variationKey = DuelOutcome.variationKey(state, session.playerId),
            players = ranked.map { player ->
                DuelHistoryPlayer(
                    playerId = player.id,
                    nickname = player.nickname,
                    avatarFile = avatarFiles[player.id],
                    score = player.score,
                    correct = player.correct,
                    answered = player.answered,
                    rank = DuelOutcome.rankOf(ranked, player.id),
                    isMe = player.id == session.playerId,
                )
            },
        )
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = read(context)
                current.firstOrNull { it.id == id } ?: run {
                    val next = (listOf(entry) + current.filterNot { it.id == id })
                        .sortedByDescending { it.finishedAtMs }
                        .take(MAX_ENTRIES)
                    write(context, next)
                    pruneAvatars(context, next)
                    entry
                }
            }
        }
    }

    fun avatarFile(context: Context, entryPlayer: DuelHistoryPlayer): File? =
        entryPlayer.avatarFile
            ?.takeIf { it.matches(Regex("[a-f0-9]{64}\\.jpg")) }
            ?.let { File(avatarDir(context), it) }
            ?.takeIf { it.isFile }

    private suspend fun storeAvatar(context: Context, bytes: ByteArray): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val name = MessageDigest.getInstance("SHA-256")
                    .digest(bytes)
                    .joinToString("") { "%02x".format(it) } + ".jpg"
                val dir = avatarDir(context).apply { mkdirs() }
                val file = File(dir, name)
                if (!file.isFile) {
                    val temp = File(dir, "$name.tmp")
                    temp.writeBytes(bytes)
                    if (!temp.renameTo(file)) temp.delete()
                }
                name.takeIf { file.isFile }
            }.getOrNull()
        }

    private fun root(context: Context): File =
        File(context.applicationContext.filesDir, "song_guess").apply { mkdirs() }

    private fun avatarDir(context: Context): File = File(root(context), "duel_history_avatars")

    private fun historyFile(context: Context): File = File(root(context), "duel_history.json")

    private fun read(context: Context): List<DuelHistoryEntry> {
        val file = historyFile(context)
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<DuelHistoryEntry>>(file.readText())
        }.getOrDefault(emptyList())
            .sortedByDescending { it.finishedAtMs }
    }

    private fun write(context: Context, entries: List<DuelHistoryEntry>) {
        val file = historyFile(context)
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(json.encodeToString(entries))
        if (!temp.renameTo(file)) {
            file.writeText(temp.readText())
            temp.delete()
        }
    }

    private fun pruneAvatars(context: Context, entries: List<DuelHistoryEntry>) {
        val keep = entries.flatMap { it.players }.mapNotNull { it.avatarFile }.toSet()
        avatarDir(context).listFiles()
            ?.filter { it.isFile && it.name !in keep }
            ?.forEach { it.delete() }
    }
}
