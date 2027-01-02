package com.lilybloom.music.data.innertube

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal fun JsonObject.trackingUrl(key: String): String? =
    this[key]?.jsonObject?.get("baseUrl")?.jsonPrimitive?.content
