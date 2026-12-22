package com.lilybloom.music.playback

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot

/** The playhead, deliberately kept out of [PlayerState]. It moves twice a second; everything else
 * on [PlayerState] moves on a track change. */
@Stable
class PlaybackPosition {
    /** The latest reading of the playhead. Written through [report], with the time it was taken. */
    var positionMs by mutableLongStateOf(0L)
        private set

    /** When [positionMs] was read off the player, on the [System.nanoTime] clock. The lyrics run a
     * clock of their own between readings, and the only thing that lets them use a reading is
     * knowing *when* it was true. */
    var sampledAtNanos by mutableLongStateOf(0L)
        private set

    /** Transport state captured with this reading; null for producers using the UI-state fallback. */
    var isPlaying by mutableStateOf<Boolean?>(null)
        private set

    /** Only publish a new seek identity together with its landing position, never the old reading. */
    internal var sampledSeeks by mutableIntStateOf(0)
        private set

    /** Bumped by the owner every time the playhead jumps on purpose — a seek, a skip, a repeat
     * starting over — so the lyrics can tell a real jump from a reading that is merely late or
     * early. Nothing else is allowed to move them backwards. */
    var seeks by mutableIntStateOf(0)

    /** False while playback is meant to be running but the playhead is not moving yet: a seek still
     * waiting on its audio. */
    var advancing by mutableStateOf(true)

    /** Records a reading of the playhead and when it was taken. Pass [sampledAtNanos] when the
     * reading was made somewhere else and handed over — the desktop's audio thread — so it carries
     * the moment it was true and not the moment it arrived. */
    fun report(positionMs: Long, sampledAtNanos: Long = System.nanoTime(), isPlaying: Boolean? = null) {
        // An observer still running in paused UI state must see that a new sample is already playing.
        Snapshot.withMutableSnapshot {
            this.positionMs = positionMs
            this.sampledAtNanos = sampledAtNanos
            this.isPlaying = isPlaying
            sampledSeeks = seeks
        }
    }
}
