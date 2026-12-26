package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.DebugLog as Log
import io.ktor.client.request.get
import com.lilybloom.music.data.model.LikeStatus
import kotlinx.serialization.json.add
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Thumbs up / down / neither, for [videoId]. */
internal suspend fun Innertube.rateImpl(videoId: String, status: LikeStatus) {
    requireSession()
    val endpoint = when (status) {
        LikeStatus.LIKE -> "like/like"
        LikeStatus.DISLIKE -> "like/dislike"
        LikeStatus.INDIFFERENT -> "like/removelike"
    }
    val response = postMusic(endpoint) {
        putJsonObject("target") { put("videoId", videoId) }
    }
    response["error"]?.let { error ->
        val message = error.jsonObject["message"]?.jsonPrimitive?.contentOrNull
        error("YouTube Music refused the rating: ${message ?: error}")
    }
    Log.d(TAG, "$endpoint $videoId -> ${findString(response, "text") ?: "no confirmation"}")
}

/** Saves an album or playlist to the library, or takes it back out. */
internal suspend fun Innertube.ratePlaylistImpl(playlistId: String, saved: Boolean) {
    requireSession()
    val endpoint = if (saved) "like/like" else "like/removelike"
    val response = postMusic(endpoint) {
        putJsonObject("target") { put("playlistId", playlistId) }
    }
    response["error"]?.let { error ->
        val message = error.jsonObject["message"]?.jsonPrimitive?.contentOrNull
        error("YouTube Music refused the change: ${message ?: error}")
    }
    Log.d(TAG, "$endpoint $playlistId -> ${findString(response, "text") ?: "no confirmation"}")
}

/** Subscribes to an artist's channel, or unsubscribes from it. */
internal suspend fun Innertube.setSubscribedImpl(channelId: String, subscribed: Boolean) {
    requireSession()
    val endpoint = if (subscribed) "subscription/subscribe" else "subscription/unsubscribe"
    val response = postMusic(endpoint) {
        putJsonArray("channelIds") { add(channelId) }
    }
    response["error"]?.let { error ->
        val message = error.jsonObject["message"]?.jsonPrimitive?.contentOrNull
        error("YouTube Music refused the change: ${message ?: error}")
    }
    Log.d(TAG, "$endpoint $channelId -> ${findString(response, "text") ?: "no confirmation"}")
}

/** Adds or removes a track from the library, using a token minted by YouTube for exactly. */
internal suspend fun Innertube.sendFeedbackImpl(token: String) {
    requireSession()
    postMusic("feedback") {
        putJsonArray("feedbackTokens") { add(token) }
    }
}

