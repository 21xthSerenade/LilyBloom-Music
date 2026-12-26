package com.lilybloom.music.data.innertube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal fun findVisitorData(element: JsonElement): String? = when (element) {
    is JsonArray -> element.firstNotNullOfOrNull { findVisitorData(it) }
    is JsonPrimitive -> element.contentOrNull?.takeIf { VISITOR_DATA.matches(it) }
    else -> null
}

/** Protobuf-in-base64; always this shape, and nothing else in there is. */
internal val VISITOR_DATA = Regex("""Cg[A-Za-z0-9_%-]{40,}""")

/** Who the session cookie actually acts as, and which client version it acts with. */
internal class SessionScope(
    val dataSyncId: String?,
    val pageId: String?,
    val authUser: String,
    val clientVersion: String?,
)

internal val CONFIG_LOGGED_IN = Regex(""""LOGGED_IN"\s*:\s*(true|false)""")
internal val CONFIG_DATASYNC_ID = Regex(""""DATASYNC_ID"\s*:\s*"([^"]+)"""")
internal val CONFIG_PAGE_ID = Regex(""""DELEGATED_SESSION_ID"\s*:\s*"([^"]+)"""")
internal val CONFIG_SESSION_INDEX = Regex(""""SESSION_INDEX"\s*:\s*"?(\d+)""")
internal val CONFIG_VISITOR_DATA = Regex(""""VISITOR_DATA"\s*:\s*"([^"]+)"""")
internal val CONFIG_CLIENT_VERSION = Regex(""""INNERTUBE_CLIENT_VERSION"\s*:\s*"([^"]+)"""")
