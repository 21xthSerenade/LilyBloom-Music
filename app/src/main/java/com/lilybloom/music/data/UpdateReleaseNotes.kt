package com.lilybloom.music.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/**
 * Localized "what's new" text for the built-in updater.
 *
 * A release may carry a small [ASSET_NAME] asset so the GitHub release body
 * stays readable instead of holding every translation:
 *
 * ```json
 * {
 *   "version": 1,
 *   "notes": {
 *     "en": "- Faster startup",
 *     "id": "- Startup lebih cepat",
 *     "zh-TW": "- 啟動更快"
 *   }
 * }
 * ```
 *
 * A bare locale map at the top level is accepted too, and each value may be a
 * Markdown string, an object with a `notes`/`body`/`markdown` string, or an
 * array of lines. When the asset is absent, the release body may carry
 * language sections instead, either with invisible markers
 * (`<!-- lilybloom-notes:id -->` … `<!-- /lilybloom-notes -->`) or with a
 * tagged heading (`## [id]`). Anything unparsable yields no localized notes
 * and the caller falls back to the plain release body.
 */
internal object UpdateReleaseNotes {

    const val ASSET_NAME = "LilyBloom-Music-update-notes.json"

    /** Hard cap so a broken or hostile asset can never bloat the prompt. */
    const val MAX_ASSET_BYTES = 512 * 1024
    private const val MAX_LOCALES = 64
    private const val MAX_NOTE_CHARS = 20_000

    private val json = Json { ignoreUnknownKeys = true }

    data class NotesAsset(val url: String, val cacheKey: String)

    /** The localized-notes asset of a release, or null when it carries none. */
    fun findAsset(release: JsonObject): NotesAsset? {
        val assets = runCatching { release["assets"]?.jsonArray }.getOrNull().orEmpty()
        for (entry in assets) {
            val asset = entry as? JsonObject ?: continue
            val name = asset["name"]?.jsonPrimitive?.contentOrNull ?: continue
            if (!name.equals(ASSET_NAME, ignoreCase = true)) continue
            if (asset["state"]?.jsonPrimitive?.contentOrNull != "uploaded") continue
            val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.startsWith("https://", ignoreCase = true) } ?: continue
            val size = asset["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
            if (size != null && size > MAX_ASSET_BYTES) continue
            val digest = asset["digest"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val updated = asset["updated_at"]?.jsonPrimitive?.contentOrNull.orEmpty()
            return NotesAsset(url = url, cacheKey = "$url|$digest|$updated|${size ?: -1}")
        }
        return null
    }

    /** Locale map from the JSON asset; empty when missing or malformed. */
    fun parseAsset(text: String?): Map<String, String> {
        if (text.isNullOrBlank() || text.length > MAX_ASSET_BYTES) return emptyMap()
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return emptyMap()
        val map = (root["notes"] as? JsonObject) ?: root
        val out = LinkedHashMap<String, String>()
        for ((rawTag, value) in map) {
            if (out.size >= MAX_LOCALES) break
            if (rawTag == "version" || rawTag == "notes") continue
            val tag = normalizeTag(rawTag) ?: continue
            val notes = noteText(value)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            // First spelling of a locale wins, so an exact tag listed before
            // an alias (zh-TW before zh-Hant) keeps priority.
            if (tag !in out) out[tag] = notes.take(MAX_NOTE_CHARS)
        }
        return out
    }

    private fun noteText(value: kotlinx.serialization.json.JsonElement): String? = when (value) {
        is JsonPrimitive -> value.contentOrNull
        is JsonObject -> listOf("notes", "body", "markdown")
            .firstNotNullOfOrNull { key -> (value[key] as? JsonPrimitive)?.contentOrNull }
        is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .joinToString("\n") { line -> if (line.startsWith("-")) line else "- $line" }
            .takeIf { it.isNotBlank() }
        else -> null
    }

    private val markerStart = Regex(
        """<!--\s*lilybloom-notes\s*:\s*([A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8})*)\s*-->""",
        RegexOption.IGNORE_CASE,
    )
    private val markerEnd = Regex("""<!--\s*/\s*lilybloom-notes\s*-->""", RegexOption.IGNORE_CASE)
    private val taggedHeading = Regex(
        """(?m)^#{1,6}\s*(?:\[\s*([A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8})*)\s*\]|locale\s*:\s*([A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8})*))\s*$""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Locale map from language sections in the release body; empty when the
     * body is a plain single-language note.
     */
    fun parseBodySections(body: String?): Map<String, String> {
        if (body.isNullOrBlank()) return emptyMap()
        val marked = parseMarkedSections(body)
        if (marked.isNotEmpty()) return marked
        return parseHeadingSections(body)
    }

    private fun parseMarkedSections(body: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var searchFrom = 0
        while (searchFrom < body.length && out.size < MAX_LOCALES) {
            val start = markerStart.find(body, searchFrom) ?: break
            val contentStart = start.range.last + 1
            val end = markerEnd.find(body, contentStart)
            val nextStart = markerStart.find(body, contentStart)
            val contentEnd = when {
                end != null && (nextStart == null || end.range.first < nextStart.range.first) ->
                    end.range.first
                nextStart != null -> nextStart.range.first
                else -> body.length
            }
            val tag = normalizeTag(start.groupValues[1])
            val notes = body.substring(contentStart, contentEnd).trim()
            if (tag != null && notes.isNotEmpty() && tag !in out) {
                out[tag] = notes.take(MAX_NOTE_CHARS)
            }
            searchFrom = if (end != null && end.range.first < contentEnd + 1) {
                end.range.last + 1
            } else {
                contentEnd
            }
            if (searchFrom <= start.range.first) break
        }
        return out
    }

    private fun parseHeadingSections(body: String): Map<String, String> {
        val headings = taggedHeading.findAll(body).toList()
        if (headings.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        headings.forEachIndexed { index, heading ->
            if (out.size >= MAX_LOCALES) return@forEachIndexed
            val rawTag = heading.groupValues[1].ifBlank { heading.groupValues[2] }
            val tag = normalizeTag(rawTag) ?: return@forEachIndexed
            val contentStart = heading.range.last + 1
            val contentEnd = headings.getOrNull(index + 1)?.range?.first ?: body.length
            val notes = body.substring(contentStart, contentEnd).trim()
            if (notes.isNotEmpty() && tag !in out) out[tag] = notes.take(MAX_NOTE_CHARS)
        }
        return out
    }

    /**
     * Pick notes for the app language first, then the system languages in
     * order, then English. [appTag] is the stored app-language choice; null
     * or "system" means the app itself follows the system.
     */
    fun select(
        notesByLocale: Map<String, String>,
        appTag: String?,
        systemTags: List<String>,
    ): String? {
        if (notesByLocale.isEmpty()) return null
        val candidates = buildList {
            if (!appTag.isNullOrBlank() &&
                !appTag.equals(LocaleTags.FOLLOW_SYSTEM, ignoreCase = true)
            ) {
                add(appTag)
            }
            addAll(systemTags)
            add("en")
        }
        for (candidate in candidates) {
            val tag = normalizeTag(candidate) ?: continue
            notesByLocale[tag]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    /**
     * Canonical notes key for a language tag, or null when the tag names no
     * usable language. Regional variants collapse to their language, Chinese
     * keeps Hong Kong / Taiwan / mainland distinct, and the legacy Indonesian
     * code `in` resolves to `id`.
     */
    fun normalizeTag(raw: String?): String? {
        val tag = raw?.trim()?.replace('_', '-')?.takeIf { it.isNotBlank() } ?: return null
        val language = tag.substringBefore('-').lowercase(Locale.ROOT)
        if (language.length !in 2..3 || !language.all { it.isLetter() }) return null
        // Hebrew is not an app language; never resurrect it through a tag.
        if (language == "he" || language == "iw") return null
        return LocaleTags.canonicalAppTag(tag)
    }
}
