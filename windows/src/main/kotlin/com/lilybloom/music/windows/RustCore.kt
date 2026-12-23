package com.lilybloom.music.windows

import java.io.File
import java.nio.file.Files

data class LocalTrack(
    val path: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0,
    val extension: String,
)

data class PlayerState(
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val path: String = "",
)

object RustCore {
    private val loaded: Boolean = loadNativeLibrary()

    val isAvailable: Boolean
        get() = loaded

    fun version(): String = if (loaded) nativeVersion() else "unavailable"

    fun scanLibrary(root: File): List<LocalTrack> {
        if (!loaded || !root.isDirectory) return emptyList()
        return parseTracks(nativeScanLibrary(root.absolutePath))
    }

    fun play(track: LocalTrack): Boolean = loaded && nativePlay(track.path)
    fun pause() { if (loaded) nativePause() }
    fun resume() { if (loaded) nativeResume() }
    fun stop() { if (loaded) nativeStop() }
    fun seek(positionMs: Long): Boolean = loaded && nativeSeek(positionMs)
    fun setVolume(volume: Float) { if (loaded) nativeSetVolume(volume.coerceIn(0f, 1f)) }

    fun playerState(): PlayerState {
        if (!loaded) return PlayerState()
        val json = nativePlayerState()
        fun longField(name: String): Long =
            Regex(""""$name":(\d+)""").find(json)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        val path = Regex(""""path":"((?:\\.|[^"\\])*)"""")
            .find(json)?.groupValues?.get(1)?.let(::unescapeJson).orEmpty()
        return PlayerState(
            playing = json.contains(""""playing":true"""),
            positionMs = longField("positionMs"),
            durationMs = longField("durationMs"),
            path = path,
        )
    }

    @JvmStatic
    private external fun nativeVersion(): String

    @JvmStatic
    private external fun nativeScanLibrary(root: String): String

    @JvmStatic private external fun nativePlay(path: String): Boolean
    @JvmStatic private external fun nativePause()
    @JvmStatic private external fun nativeResume()
    @JvmStatic private external fun nativeStop()
    @JvmStatic private external fun nativeSeek(positionMs: Long): Boolean
    @JvmStatic private external fun nativeSetVolume(volume: Float)
    @JvmStatic private external fun nativePlayerState(): String

    private fun loadNativeLibrary(): Boolean {
        val libraryName = when {
            System.getProperty("os.name").contains("Windows", ignoreCase = true) ->
                "lilybloom_core.dll"
            System.getProperty("os.name").contains("Mac", ignoreCase = true) ->
                "liblilybloom_core.dylib"
            else -> "liblilybloom_core.so"
        }

        runCatching {
            System.loadLibrary("lilybloom_core")
            return true
        }

        val resource = RustCore::class.java.getResourceAsStream("/native/$libraryName")
            ?: return false

        return runCatching {
            val directory = Files.createTempDirectory("lilybloom-core").toFile()
            val library = File(directory, libraryName)
            resource.use { input ->
                library.outputStream().use { output -> input.copyTo(output) }
            }
            System.load(library.absolutePath)
            true
        }.getOrDefault(false)
    }

    internal fun parseTracks(json: String): List<LocalTrack> {
        val pattern = Regex(
            """\{"path":"((?:\\.|[^"\\])*)","title":"((?:\\.|[^"\\])*)","artist":"((?:\\.|[^"\\])*)","album":"((?:\\.|[^"\\])*)","durationMs":(\d+),"extension":"((?:\\.|[^"\\])*)"\}""",
        )
        return pattern.findAll(json).map { match ->
            LocalTrack(
                path = unescapeJson(match.groupValues[1]),
                title = unescapeJson(match.groupValues[2]),
                artist = unescapeJson(match.groupValues[3]),
                album = unescapeJson(match.groupValues[4]),
                durationMs = match.groupValues[5].toLongOrNull() ?: 0,
                extension = unescapeJson(match.groupValues[6]),
            )
        }.toList()
    }

    private fun unescapeJson(value: String): String {
        val result = StringBuilder(value.length)
        var index = 0
        while (index < value.length) {
            val character = value[index]
            if (character != '\\' || index == value.lastIndex) {
                result.append(character)
                index++
                continue
            }
            when (val escaped = value[index + 1]) {
                '"', '\\', '/' -> result.append(escaped)
                'n' -> result.append('\n')
                'r' -> result.append('\r')
                't' -> result.append('\t')
                'u' -> {
                    val hex = value.substring(index + 2, minOf(index + 6, value.length))
                    result.append(hex.toIntOrNull(16)?.toChar() ?: '?')
                    index += 4
                }
                else -> result.append(escaped)
            }
            index += 2
        }
        return result.toString()
    }
}
