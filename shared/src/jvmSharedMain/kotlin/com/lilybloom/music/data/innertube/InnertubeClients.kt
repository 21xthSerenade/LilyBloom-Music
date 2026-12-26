package com.lilybloom.music.data.innertube


internal const val MUSIC_BASE = "https://music.youtube.com/youtubei/v1"
internal const val MUSIC_ORIGIN = "https://music.youtube.com"
internal const val YOUTUBE_ORIGIN = "https://www.youtube.com"

/** Fallback WEB_REMIX version, used until [SessionScope] reads the live one out of the. */
internal const val WEB_REMIX_VERSION = "1.20250101.01.00"
internal const val WEB_REMIX_CLIENT_ID = "67"

/** The plain youtube.com client, for [webNext] only. */
internal const val WEB_CLIENT_VERSION = "2.20260708.00.00"
internal const val WEB_CLIENT_ID = "1"

/** The Android Music client, which is the only one YouTube serves its timed lyrics to. */
internal const val ANDROID_MUSIC_CLIENT_ID = "21"
internal const val ANDROID_MUSIC_VERSION = "7.21.50"

internal const val TAG = "LilyBloom Music"

internal const val WEB_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

/** What YouTube Music itself schedules `atr` for, when it doesn't say. */
internal const val DEFAULT_ATR_SECONDS = 5L

internal const val CPN_ALPHABET =
    "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"
