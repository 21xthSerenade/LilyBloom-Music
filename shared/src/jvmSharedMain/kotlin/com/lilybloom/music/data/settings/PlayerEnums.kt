package com.lilybloom.music.data.settings

/** Stream bitrate ceiling on the YouTube fallback path. */
enum class AudioQuality(
    val maxKbps: Int,
    val label: String,
    val detail: String,
    val hourly: String,
) {
    LOW(64, "Low", "~64 kbps · smallest download", "29 MB/hr"),
    MEDIUM(Int.MAX_VALUE, "Medium", "Best available · ~171 kbps Opus", "77 MB/hr"),
    HIGH(Int.MAX_VALUE, "High", "JioSaavn up to 320kbps, YouTube fallback", "144 MB/hr"),
    LOSSLESS(Int.MAX_VALUE, "Lossless", "Your addons + JioSaavn, bit-exact where available", "300+ MB/hr"),
    ;
}

/** What the phone's main player stands on, below the artwork. */
enum class PlayerTheme {
    /** The artwork's own colours hung off its bottom edge, as a mesh. */
    DEFAULT,

    /** v1.5's four quantised blobs, drifting behind the whole screen. */
    LEGACY,

    /** The cover blurred across the whole screen, as the lyrics and queue are. */
    SIMPLE,
}

/** How much of the portrait player the cover takes. */
enum class CoverSize {
    /** Small cover beside the title, the top area given to full lyrics. */
    SMALL,
    /** The standard square sleeve. */
    MEDIUM,
    /** A much larger sleeve, nearly touching the player edges. */
    LARGE,
}

/** The portrait player's seek bar drawing. */
enum class SeekBarStyle { WAVY, STRAIGHT, THICK }

/** The portrait player's volume bar drawing. */
enum class VolumeBarStyle { GLASS, THIN, COMPACT }

/** The portrait transport glyph scale. */
enum class TransportIconStyle { DEFAULT, COMPACT, LARGE }

/** Where the portrait title block sits. */
enum class PlayerTitleAlignment { START, CENTER }

/** The portrait title type scale. */
enum class PlayerTitleSize { SMALL, NORMAL, LARGE }

/** The sleeve corner treatment. */
enum class ArtworkCornerStyle { ROUNDED, SQUARE, SOFT }

/** The surface that was last open inside the expanded player. */
enum class LastPlayerScreen {
    MAIN,
    LYRICS,
    QUEUE,
}
