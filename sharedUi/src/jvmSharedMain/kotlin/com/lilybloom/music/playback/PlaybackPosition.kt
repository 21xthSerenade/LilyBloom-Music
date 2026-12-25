package com.lilybloom.music.playback

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot

/** What a surface may read of the playhead; only its owner writes. */
@Stable
interface ReadOnlyPlaybackPosition {
    val positionMs: Long
    val sampledAtNanos: Long
    val isPlaying: Boolean?
    val sampledSeeks: Int
    val seeks: Int
    val advancing: Boolean
}

/** The playhead, deliberately kept out of [PlayerState]. */
@Stable
class PlaybackPosition : ReadOnlyPlaybackPosition {
    /** The latest reading of the playhead. */
    override var positionMs by mutableLongStateOf(0L)
        private set

    /** When [positionMs] was read off the player, on the [System.nanoTime] clock. */
    override var sampledAtNanos by mutableLongStateOf(0L)
        private set

    /** Transport state captured with this reading. */
    override var isPlaying by mutableStateOf<Boolean?>(null)
        private set

    /** Only publish a new seek identity together with its landing position. */
    override var sampledSeeks by mutableIntStateOf(0)
        private set

    /** Bumped by the owner every time the playhead jumps on purpose. */
    override var seeks by mutableIntStateOf(0)

    /** False while playback is meant to be running but the playhead is not moving yet. */
    override var advancing by mutableStateOf(true)

    /** Records a reading of the playhead and when it was taken. */
    fun report(positionMs: Long, sampledAtNanos: Long = System.nanoTime(), isPlaying: Boolean? = null) {
        Snapshot.withMutableSnapshot {
            this.positionMs = positionMs
            this.sampledAtNanos = sampledAtNanos
            this.isPlaying = isPlaying
            sampledSeeks = seeks
        }
    }
}
