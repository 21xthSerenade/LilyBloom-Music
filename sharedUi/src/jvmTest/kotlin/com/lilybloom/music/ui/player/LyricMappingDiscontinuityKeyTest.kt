package com.lilybloom.music.ui.player

import com.lilybloom.music.data.lyrics.LyricTimelineMapping
import com.lilybloom.music.data.lyrics.lyricTimelinePositionMs
import com.lilybloom.music.data.model.VersionTimeMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Identity and Unknown are the same timeline; Offset and Segments are jumps. */
class LyricMappingDiscontinuityKeyTest {

    @Test fun identityAndUnknownShareAKey() {
        assertEquals(
            lyricMappingDiscontinuityKey(LyricTimelineMapping.Identity),
            lyricMappingDiscontinuityKey(LyricTimelineMapping.Unknown),
        )
    }

    @Test fun offsetDiffersFromIdentityAndFromOtherOffsets() {
        val identity = lyricMappingDiscontinuityKey(LyricTimelineMapping.Identity)
        assertNotEquals(identity, lyricMappingDiscontinuityKey(LyricTimelineMapping.Offset(0L)))
        assertNotEquals(identity, lyricMappingDiscontinuityKey(LyricTimelineMapping.Offset(-5_000L)))
        assertNotEquals(
            lyricMappingDiscontinuityKey(LyricTimelineMapping.Offset(-5_000L)),
            lyricMappingDiscontinuityKey(LyricTimelineMapping.Offset(3_000L)),
        )
    }

    @Test fun segmentsDifferFromIdentityAndFromOtherTimeMaps() {
        val identity = lyricMappingDiscontinuityKey(LyricTimelineMapping.Identity)
        val first = LyricTimelineMapping.Segments(
            VersionTimeMap(listOf(VersionTimeMap.Segment(0L, 5_000L, 60_000L)))
        )
        val same = LyricTimelineMapping.Segments(
            VersionTimeMap(listOf(VersionTimeMap.Segment(0L, 5_000L, 60_000L)))
        )
        val other = LyricTimelineMapping.Segments(
            VersionTimeMap(listOf(VersionTimeMap.Segment(0L, 8_000L, 60_000L)))
        )
        assertNotEquals(identity, lyricMappingDiscontinuityKey(first))
        assertEquals(lyricMappingDiscontinuityKey(first), lyricMappingDiscontinuityKey(same))
        assertNotEquals(lyricMappingDiscontinuityKey(first), lyricMappingDiscontinuityKey(other))
    }

    @Test fun offsetStillShiftsPositionOntoTheDocumentTimeline() {
        assertEquals(7_000L, lyricTimelinePositionMs(10_000L, LyricTimelineMapping.Offset(-3_000L)))
        assertEquals(10_000L, lyricTimelinePositionMs(10_000L, LyricTimelineMapping.Identity))
        assertEquals(10_000L, lyricTimelinePositionMs(10_000L, LyricTimelineMapping.Unknown))
    }
}
