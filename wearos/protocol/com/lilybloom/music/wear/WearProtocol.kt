package com.lilybloom.music.wear

/** The wire between the phone app and the watch app. */
object WearProtocol {

    /** Advertised by the phone app (res/values/wear.xml) so the watch can find it. */
    const val CAPABILITY_PHONE = "lilybloom_phone"

    /** Advertised by the watch app, so the phone only does the work with one around. */
    const val CAPABILITY_WATCH = "lilybloom_watch"

    const val PATH_NOW_PLAYING = "/lilybloom/now_playing"
    const val PATH_QUEUE = "/lilybloom/queue"
    const val PATH_COMMAND = "/lilybloom/command"
    const val PATH_OUTPUTS = "/lilybloom/outputs"

    /** Listen Together room + the sung lyric line; small strings only, no assets. */
    const val PATH_PARTY = "/lilybloom/party"

    /** Phone → watch messages driving the watch as the speaker. */
    const val PATH_SPEAKER = "/lilybloom/speaker"

    /** DataMap: [KEY_TRACKS] (the playing one first), [KEY_POSITION_MS], [KEY_PLAYING]. */
    const val SPEAKER_LOAD = "load"

    /** DataMap: [KEY_TRACKS], what follows the playing track. */
    const val SPEAKER_AHEAD = "ahead"

    /** UTF-8 media id of a track the watch already holds. */
    const val SPEAKER_JUMP = "jump"
    const val SPEAKER_PLAY = "play"
    const val SPEAKER_PAUSE = "pause"

    /** UTF-8 position in ms. */
    const val SPEAKER_SEEK = "seek"

    /** UTF-8 Player.REPEAT_MODE_*. */
    const val SPEAKER_REPEAT = "repeat"

    /** UTF-8 "+n"/"-n" for steps, or "=n" for an absolute level. */
    const val SPEAKER_VOLUME = "volume"
    const val SPEAKER_STOP = "stop"

    /** A ChannelClient channel the watch's player reads a track through. */
    const val PATH_STREAM = "/lilybloom/stream"
    /** Phone → watch message: say what is installed. */
    const val PATH_WATCH_INFO_REQUEST = "/lilybloom/watch/info_request"
    const val PATH_WATCH_INFO = "/lilybloom/watch/info"
    const val KEY_VERSION_CODE = "version_code"
    const val KEY_VERSION_NAME = "version_name"

    /** Of the installed APK, so two builds sharing a version number are still told apart. */
    const val KEY_APK_SHA256 = "apk_sha256"

    /** Phone → watch channel carrying a newer watch APK. */
    const val PATH_APK = "/lilybloom/watch/apk"

    const val STREAM_OK: Int = 0
    const val STREAM_FAILED: Int = 1

    /** Ask for a fresh [PATH_NOW_PLAYING]. */
    const val CMD_SYNC = "sync"
    const val CMD_TOGGLE = "toggle"
    const val CMD_NEXT = "next"
    const val CMD_PREVIOUS = "previous"
    const val CMD_LIKE = "like"
    const val CMD_SHUFFLE = "shuffle"
    const val CMD_REPEAT = "repeat"

    /** Payload: signed number of volume steps, e.g. "2" or "-1". */
    const val CMD_VOLUME = "volume"

    /** Ask for a fresh [PATH_QUEUE]. */
    const val CMD_QUEUE = "queue"

    /** Payload: position to seek to in the current track, in ms. */
    const val CMD_SEEK = "seek"

    /** Payload: absolute queue index to jump to. */
    const val CMD_SKIP_TO = "skip_to"

    /** Ask for a fresh [PATH_OUTPUTS]. */
    const val CMD_OUTPUTS = "outputs"

    /** Payload: an [KEY_OUTPUT_ID] from [PATH_OUTPUTS]. */
    const val CMD_SELECT_OUTPUT = "select_output"

    /** Make the watch the speaker. */
    const val CMD_SPEAKER_WATCH = "speaker_watch"

    /** Leave the Listen Together room. */
    const val CMD_PARTY_LEAVE = "party_leave"

    /** Vote to skip the party's current track. */
    const val CMD_PARTY_VOTE_SKIP = "party_vote_skip"

    /** Payload: one preset reaction emoji, sent as a short chat message. */
    const val CMD_PARTY_REACT = "party_react"

    /** Watch → phone, payload a DataMap: the watch speaker's player state ([KEY_STATE] and. */
    const val CMD_SPEAKER_STATUS = "speaker_status"

    // ---- PATH_NOW_PLAYING keys ----

    /** False when the phone has nothing queued; nothing below is set then. */
    const val KEY_HAS_TRACK = "has_track"
    const val KEY_MEDIA_ID = "media_id"
    const val KEY_TITLE = "title"
    const val KEY_ARTIST = "artist"
    const val KEY_ALBUM = "album"

    /** playWhenReady: what the play/pause glyph shows. */
    const val KEY_PLAYING = "playing"

    /** isPlaying: whether the playhead is actually moving, i.e. whether to extrapolate it. */
    const val KEY_ADVANCING = "advancing"
    const val KEY_POSITION_MS = "position_ms"

    /** Wall-clock millis [KEY_POSITION_MS] was read at. */
    const val KEY_POSITION_AT = "position_at"
    const val KEY_DURATION_MS = "duration_ms"
    const val KEY_SPEED = "speed"
    const val KEY_HAS_PREVIOUS = "has_previous"
    const val KEY_HAS_NEXT = "has_next"
    const val KEY_LIKED = "liked"

    /** Whether the phone's player offers Like for this track at all. */
    const val KEY_CAN_LIKE = "can_like"
    const val KEY_SHUFFLE = "shuffle"

    /** Media3's Player.REPEAT_MODE_* (0 off, 1 one, 2 all). */
    const val KEY_REPEAT = "repeat"

    /** The phone player's own mesh colours, ARGB, so the watch never runs Palette. */
    const val KEY_COLORS = "colors"

    /** A small JPEG of the cover, as an Asset. */
    const val KEY_ART = "art"

    /** Identifies [KEY_ART], so the watch only decodes a cover it has not got. */
    const val KEY_ART_ID = "art_id"
    const val KEY_VOLUME = "volume"
    const val KEY_VOLUME_MAX = "volume_max"

    /** The phone's in-app haptic feedback switch, mirrored so the watch can honour it. */
    const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"

    // ---- PATH_OUTPUTS keys ----

    /** DataMap list: [KEY_OUTPUT_ID], [KEY_OUTPUT_NAME], [KEY_OUTPUT_KIND]. */
    const val KEY_OUTPUTS = "outputs"
    const val KEY_OUTPUT_ID = "output_id"

    /** Blank for the phone's built-in outputs, which the watch names by [KEY_OUTPUT_KIND]. */
    const val KEY_OUTPUT_NAME = "output_name"

    /** The phone's AudioRouting.Kind name: PHONE, WIRED, USB, BLUETOOTH, HDMI, OTHER. */
    const val KEY_OUTPUT_KIND = "output_kind"
    const val KEY_OUTPUT_ACTIVE = "output_active"

    // ---- Watch speaker ----

    /** On [PATH_NOW_PLAYING] and [PATH_OUTPUTS]: the watch is the speaker. */
    const val KEY_WATCH_SPEAKER = "watch_speaker"

    /** DataMap list: [KEY_MEDIA_ID], [KEY_TITLE], [KEY_ARTIST], [KEY_URI]. */
    const val KEY_TRACKS = "tracks"

    /** The phone's own media URI for a track, which the watch streams it by. */
    const val KEY_URI = "uri"

    /** Status: Player.STATE_*. */
    const val KEY_STATE = "state"

    // ---- PATH_PARTY keys ----

    /** Room code; absent or blank when the phone is in no party. */
    const val KEY_PARTY_CODE = "party_code"
    const val KEY_PARTY_MEMBERS = "party_members"

    /** Zero means the room has no member limit. */
    const val KEY_PARTY_MAX_MEMBERS = "party_max_members"
    const val KEY_PARTY_IS_HOST = "party_is_host"
    const val KEY_PARTY_IS_COHOST = "party_is_cohost"

    /** Only the host and co-host may drive the music. */
    const val KEY_PARTY_HOST_ONLY = "party_host_only"
    const val KEY_PARTY_SKIP_VOTES = "party_skip_votes"

    /** The lyric line being sung, and the next one; either may be blank. */
    const val KEY_LYRIC_LINE = "lyric_line"
    const val KEY_LYRIC_NEXT = "lyric_next"

    // ---- PATH_QUEUE keys ----

    /** DataMap list, one per row: [KEY_TITLE], [KEY_ARTIST], [KEY_INDEX], [KEY_ART]. */
    const val KEY_ITEMS = "items"
    const val KEY_INDEX = "index"

    /** Absolute index of the playing item. */
    const val KEY_CURRENT_INDEX = "current_index"

    /** The playing item's id when the queue was read, to tell a stale list from a live one. */
    const val KEY_QUEUE_MEDIA_ID = "queue_media_id"

    /** Side of the cover JPEG on [PATH_NOW_PLAYING]. */
    const val ART_PX = 240

    /** Side of each row's thumbnail on [PATH_QUEUE]. */
    const val ROW_ART_PX = 96
}
