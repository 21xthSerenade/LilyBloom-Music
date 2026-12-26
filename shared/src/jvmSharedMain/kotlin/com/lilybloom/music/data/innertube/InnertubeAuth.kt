package com.lilybloom.music.data.innertube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonObject
import java.security.MessageDigest
import java.util.Locale

/** First string value under [key] anywhere in [element], depth-first. */
internal fun findString(element: JsonElement, key: String): String? = when (element) {
    is JsonObject -> (element[key] as? JsonPrimitive)?.contentOrNull
        ?: element.values.firstNotNullOfOrNull { findString(it, key) }
    is JsonArray -> element.firstNotNullOfOrNull { findString(it, key) }
    else -> null
}

/** The API-signing secret out of a cookie header. */
internal fun sapisidFrom(cookieHeader: String): String? {
    val jar = cookieHeader.split(';')
        .mapNotNull { entry ->
            val name = entry.substringBefore('=').trim()
            val value = entry.substringAfter('=', "").trim()
            if (name.isEmpty() || value.isEmpty()) null else name to value
        }
        .toMap()
    return SAPISID_NAMES.firstNotNullOfOrNull { jar[it] }
}

internal val SAPISID_NAMES =
    listOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")

internal fun sapisidHash(sapisid: String, origin: String = MUSIC_ORIGIN): String {
    val timestamp = System.currentTimeMillis() / 1000
    val digest = MessageDigest.getInstance("SHA-1")
        .digest("$timestamp $sapisid $origin".toByteArray())
        .joinToString("") { "%02x".format(Locale.ROOT, it) }
    return "SAPISIDHASH ${timestamp}_$digest"
}
