package com.lilybloom.music.data.innertube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The "Remove from history" feedback token on a history row's menu, or null. */
internal fun extractFeedbackToken(renderer: JsonObject): String? {
    val items = renderer.o("menu")?.o("menuRenderer")?.a("items") ?: return null

    for (item in items) {
        val rendererKey = (item as? JsonObject)?.keys?.firstOrNull() ?: continue
        if (rendererKey == "toggleMenuServiceItemRenderer") continue

        val service = item.o("menuServiceItemRenderer") ?: continue

        val iconType = service.o("icon")?.s("iconType")
            ?: service.o("defaultIcon")?.s("iconType")
        if (iconType != "DELETE" && iconType != "REMOVE_FROM_HISTORY") continue

        return findFeedbackTokenInSubtree(service)
    }

    return null
}

/** Search [root]'s subtree for a `feedbackEndpoint.feedbackToken` string at any depth. */
internal fun findFeedbackTokenInSubtree(root: JsonElement?): String? {
    if (root == null) return null
    if (root is JsonObject) {
        val fe = root["feedbackEndpoint"] as? JsonObject ?: let {
            for (value in root.values) {
                findFeedbackTokenInSubtree(value)?.let { return it }
            }
            return null
        }
        val token = fe["feedbackToken"] as? JsonPrimitive ?: return null
        return token.contentOrNull?.takeIf { it.isNotBlank() }
    }
    if (root is JsonArray) {
        for (element in root) {
            findFeedbackTokenInSubtree(element)?.let { return it }
        }
    }
    return null
}


internal fun JsonElement?.feedbackToken(endpoint: String): String? =
    this.o(endpoint).o("feedbackEndpoint").s("feedbackToken")

/** Whether a toggle menu item is the library one. */
internal val JsonElement?.isLibraryToggle: Boolean
    get() = LIBRARY_ICONS.any {
        o("defaultIcon").s("iconType") == it || o("toggledIcon").s("iconType") == it
    }

internal val LIBRARY_ICONS = setOf("LIBRARY_ADD", "LIBRARY_REMOVE", "LIBRARY_SAVED")

/** Whether a header toggle is the save-to-library one rather than the description's. */
internal val JsonElement?.isSaveToggle: Boolean
    get() = o("defaultIcon").s("iconType") == "BOOKMARK_BORDER" ||
        o("toggledIcon").s("iconType") == "BOOKMARK"

/** Header menu icons only the playlist's owner is offered. */
internal val OWNER_ICONS = setOf("DELETE", "EDIT")
