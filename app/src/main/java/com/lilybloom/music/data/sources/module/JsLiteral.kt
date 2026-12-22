package com.lilybloom.music.data.sources.module

import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Turns a Kotlin string into a JavaScript string literal. Modules are called by building
 * JavaScript source — `spine_mod'searchTracks'` — and every one of those values used to be
 * interpolated raw. */
internal object JsLiteral {

    private val json = Json

    fun encode(value: String): String = json
        .encodeToString(String.serializer(), value)
        .replace("\u2028", "\\u2028")
        .replace("\u2029", "\\u2029")
}

/** The `{settings:{…}}` context argument module calls take, with every key and value quoted by
 * [JsLiteral]. */
internal fun settingsContextArg(settings: Map<String, String>): String =
    settings.entries.joinToString(
        separator = ",",
        prefix = "{\"settings\":{",
        postfix = "}}",
    ) { (key, value) -> "${JsLiteral.encode(key)}:{\"value\":${JsLiteral.encode(value)}}" }
