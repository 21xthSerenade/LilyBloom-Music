package com.lilybloom.music.data.lyrics

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.encodeToString

internal fun LyricsTranslation.rebuild(
    original: List<LyricLine>,
    slots: List<LyricsTranslation.TextSlot>,
    translated: List<String>,
): List<LyricLine> {
    val byLine = slots.zip(translated).groupBy { it.first.lineIndex }
    return original.mapIndexed { index, line ->
        val entries = byLine[index].orEmpty()
        val lead = entries.firstOrNull { !it.first.background }
        val backing = entries.firstOrNull { it.first.background }
        val leadText = lead?.let { (slot, text) ->
            val filled = text.ifBlank { slot.text }
            if (slot.sectionHeader) "[$filled]" else filled
        } ?: line.text
        line.copy(
            text = leadText,
            words = retimeWords(line, leadText),
            timingSource = line.takeIf { it.isWordSynced },
            background = line.background?.let { source ->
                val text = backing?.let { (slot, value) -> value.ifBlank { slot.text } }
                    ?: source.text
                source.copy(
                    text = text,
                    words = retimeWords(source, text),
                    timingSource = source.takeIf { it.isWordSynced },
                )
            },
        )
    }
}

/** Keep the source vocal bounds without inventing translated word timings. */
internal fun LyricsTranslation.retimeWords(source: LyricLine, translated: String): List<LyricWord> {
    if (source.words.isEmpty()) return emptyList()
    if (translated.isEmpty()) return emptyList()
    val start = source.words.first().startMs
    return listOf(LyricWord(start, source.words.last().endMs, translated))
}

internal fun LyricsTranslation.canonicalLanguage(tag: String): String = when (
    Locale.forLanguageTag(tag.replace('_', '-')).language.lowercase(Locale.ROOT)
) {
    "in" -> "id"
    "ji" -> "yi"
    else -> Locale.forLanguageTag(tag.replace('_', '-')).language.lowercase(Locale.ROOT)
}

internal fun LyricsTranslation.sameLanguage(first: String, second: String): Boolean =
    canonicalLanguage(first) == canonicalLanguage(second)

internal fun LyricsTranslation.cacheKey(trackId: String, target: String, slots: List<LyricsTranslation.TextSlot>): String {
    val source = buildString {
        append(trackId).append('\u0000').append(target)
        slots.forEach { append('\u0000').append(it.text) }
    }
    return MessageDigest.getInstance("SHA-256")
        .digest(source.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

/**
 * An entry that can never produce a usable translation: wrong shape, leaked
 * markers, or the original text handed back as its own translation. Such an
 * entry is evicted and retried, never replayed as unavailable.
 */
internal fun LyricsTranslation.isPoisonedTranslationCache(
    slots: List<LyricsTranslation.TextSlot>,
    cached: LyricsTranslation.CachedTranslation,
    target: String,
): Boolean {
    if (cached.version != CACHE_VERSION ||
        cached.texts.size != slots.size ||
        cached.sourceLanguage.isBlank() ||
        !cached.targetLanguage.equals(target, ignoreCase = true) ||
        cached.texts.all { it.isBlank() } ||
        cached.texts.any { it.contains('\uE000') || it.contains('\uE001') }
    ) {
        return true
    }
    if (sameLanguage(cached.sourceLanguage, target)) {
        val hint = scriptLanguageHint(slots)
        return hint != null && !sameLanguage(hint, target) &&
            isUnchangedTranslation(slots, cached.texts)
    }
    return isUnchangedTranslation(slots, cached.texts) ||
        hasSubstantialUnchangedNonLatin(slots, cached.texts, cached.sourceLanguage, target)
}

internal fun LyricsTranslation.isPoisonedRomanizationCache(
    slots: List<LyricsTranslation.TextSlot>,
    cached: LyricsTranslation.CachedTranslation,
): Boolean =
    cached.version != CACHE_VERSION ||
        cached.texts.size != slots.size ||
        cached.sourceLanguage.isBlank() ||
        cached.targetLanguage != "Latn" ||
        cached.texts.all { it.isBlank() } ||
        cached.texts.any { it.contains('\uE000') || it.contains('\uE001') } ||
        unchangedWeight(slots, cached.texts) == slots.sumOf { it.text.length }

internal suspend fun LyricsTranslation.evictCache(key: String) {
    forgetCached(key)
    withContext(Dispatchers.IO) {
        diskMutex.withLock {
            val root = cacheDir ?: return@withLock
            File(File(root, CACHE_DIRECTORY), "$key.json.gz").delete()
        }
    }
}

internal suspend fun LyricsTranslation.readCache(key: String): LyricsTranslation.CachedTranslation? =
    withContext(Dispatchers.IO) {
        diskMutex.withLock {
            val root = cacheDir ?: return@withLock null
            val file = File(File(root, CACHE_DIRECTORY), "$key.json.gz")
            if (!file.isFile) return@withLock null
            val value = runCatching {
                GZIPInputStream(FileInputStream(file)).bufferedReader().use {
                    json.decodeFromString<LyricsTranslation.CachedTranslation>(it.readText())
                }
            }.getOrNull()
            if (value == null || value.version != CACHE_VERSION) {
                file.delete()
                return@withLock null
            }
            file.setLastModified(System.currentTimeMillis())
            value
        }
    }

internal suspend fun LyricsTranslation.writeCache(key: String, value: LyricsTranslation.CachedTranslation) =
    withContext(Dispatchers.IO) {
        diskMutex.withLock {
            val root = cacheDir ?: return@withLock
            val directory = File(root, CACHE_DIRECTORY)
            if (!directory.exists() && !directory.mkdirs()) return@withLock
            val destination = File(directory, "$key.json.gz")
            val temporary = File(directory, "$key.tmp")
            runCatching {
                GZIPOutputStream(FileOutputStream(temporary)).bufferedWriter().use {
                    it.write(json.encodeToString(value))
                }
                if (!temporary.renameTo(destination)) {
                    temporary.copyTo(destination, overwrite = true)
                    temporary.delete()
                }
                trimCache(directory)
            }.onFailure { temporary.delete() }
        }
    }

internal fun LyricsTranslation.trimCache(directory: File) {
    val files = directory.listFiles { file -> file.extension == "gz" }
        ?.sortedByDescending(File::lastModified)
        .orEmpty()
    var kept = 0L
    files.forEach { file ->
        kept += file.length()
        if (kept > MAX_CACHE_BYTES) file.delete()
    }
}
