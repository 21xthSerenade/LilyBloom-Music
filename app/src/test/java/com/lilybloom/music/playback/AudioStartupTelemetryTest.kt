package com.lilybloom.music.playback

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AudioStartupTelemetryTest {
    @After fun tearDown() = AudioStartupTelemetry.resetForTest()

    @Test
    fun `stale media cannot complete newer startup request`() {
        var now = 1_000L
        AudioStartupTelemetry.clock = { now }
        AudioStartupTelemetry.begin("song-a", "tap")
        now += 100L
        AudioStartupTelemetry.begin("song-b", "tap")
        now += 50L
        AudioStartupTelemetry.stage("audio-position-advancing", "song-a")
        assertEquals("song-b", AudioStartupTelemetry.snapshotForTest().second)
        assertFalse("audio-position-advancing" in AudioStartupTelemetry.snapshotForTest().third)
        now += 25L
        AudioStartupTelemetry.stage("ready", "song-b")
        AudioStartupTelemetry.stage("audio-position-advancing", "song-b")
        assertEquals(
            mapOf("tap" to 1_100L, "ready" to 1_175L, "audio-position-advancing" to 1_175L),
            AudioStartupTelemetry.snapshotForTest().third,
        )
    }

    @Test
    fun `duplicate stage does not overwrite first timing`() {
        var now = 0L
        AudioStartupTelemetry.clock = { now }
        AudioStartupTelemetry.begin("song", "resume")
        now = 10L
        AudioStartupTelemetry.stage("resolver-enter", "song")
        now = 900L
        AudioStartupTelemetry.stage("resolver-enter", "song")
        assertEquals(10L, AudioStartupTelemetry.snapshotForTest().third["resolver-enter"])
    }
}
