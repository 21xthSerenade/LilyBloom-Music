package com.lilybloom.music.windows

import java.io.File
import java.nio.file.Files

data class LocalTrack(
    val path: String,
    val title: String,
    val extension: String,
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

    @JvmStatic
    private external fun nativeVersion(): String

    @JvmStatic
    private external fun nativeScanLibrary(root: String): String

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
            """\{"path":"((?:\\.|[^"\\])*)","title":"((?:\\.|[^"\\])*)","extension":"((?:\\.|[^"\\])*)"\}""",
        )
        return pattern.findAll(json).map { match ->
            LocalTrack(
                path = unescapeJson(match.groupValues[1]),
                title = unescapeJson(match.groupValues[2]),
                extension = unescapeJson(match.groupValues[3]),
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
