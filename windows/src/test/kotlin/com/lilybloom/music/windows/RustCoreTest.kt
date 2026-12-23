package com.lilybloom.music.windows

import kotlin.test.Test
import kotlin.test.assertEquals

class RustCoreTest {
    @Test
    fun parsesTracksFromRustJson() {
        val tracks = RustCore.parseTracks(
            """[{"path":"C:\\Music\\Bloom.flac","title":"Bloom","artist":"Lily","album":"Bloom","durationMs":123000,"extension":"flac"}]""",
        )

        assertEquals(1, tracks.size)
        assertEquals("C:\\Music\\Bloom.flac", tracks.single().path)
        assertEquals("Bloom", tracks.single().title)
        assertEquals("flac", tracks.single().extension)
    }
}
