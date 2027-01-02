package com.lilybloom.music.refactor

import com.lilybloom.music.download.alreadyDownloaded
import com.lilybloom.music.download.isOwnedDownload
import com.lilybloom.music.download.offlinePackageBadge
import com.lilybloom.music.download.resolvedDownloadDates
import com.lilybloom.music.download.shouldSkipRecovery
import com.lilybloom.music.download.storageFailureMessage
import com.lilybloom.music.download.youtubeDownloadBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Characterization of the pure helpers moved out of Downloads.kt in lane B. */
class LaneBDownloadsMetadataTest {

    @Test
    fun offlinePackageBadgeIsHlsEitherWay() {
        assertEquals("HLS", offlinePackageBadge(dash = false))
        assertEquals("HLS", offlinePackageBadge(dash = true))
    }

    @Test
    fun alreadyDownloadedNeedsRecordAndExistingFile() {
        val saved = mapOf("song-1" to "file:///Music/song-1.flac")
        assertTrue(alreadyDownloaded(saved, "song-1") { true })
        assertFalse(alreadyDownloaded(saved, "song-1") { false })
        assertFalse(alreadyDownloaded(saved, "other") { true })
        assertFalse(alreadyDownloaded(emptyMap(), "song-1") { true })
    }

    @Test
    fun isOwnedDownloadMatchesOnlyTheRecordedUriForThatId() {
        val saved = mapOf("song-a" to "file:///Music/LilyBloomMusic/A.flac")
        assertTrue(isOwnedDownload("song-a", "file:///Music/LilyBloomMusic/A.flac", saved))
        assertFalse(isOwnedDownload("song-b", "file:///Music/LilyBloomMusic/A.flac", saved))
        assertFalse(isOwnedDownload("song-a", "file:///Music/LilyBloomMusic/B.flac", saved))
    }

    @Test
    fun youtubeDownloadBadgeNamesCodecByExtension() {
        assertEquals("AAC · 128 kbps", youtubeDownloadBadge("m4a", 128))
        assertEquals("AAC · 128 kbps", youtubeDownloadBadge("M4A", 128))
        assertEquals("OPUS · 160 kbps", youtubeDownloadBadge("webm", 160))
        assertNull(youtubeDownloadBadge("webm", 0))
        assertNull(youtubeDownloadBadge("m4a", -1))
    }

    @Test
    fun resolvedDownloadDatesPreferPersistedAddedTime() {
        assertEquals(100L to 200L, resolvedDownloadDates(100L, 200_000L))
        assertEquals(200L to 200L, resolvedDownloadDates(null, 200_999L))
        assertEquals(100L to null, resolvedDownloadDates(100L, null))
        assertEquals(null to null, resolvedDownloadDates(null, 0L))
        assertEquals(null to null, resolvedDownloadDates(null, -5L))
    }

    @Test
    fun storageFailureMessageOnlyForOutOfSpace() {
        assertNull(storageFailureMessage(IOException("timeout")))
        assertTrue(storageFailureMessage(IOException("ENOSPC")) != null)
        assertTrue(storageFailureMessage(IOException("No space left on device")) != null)
    }

    @Test
    fun shouldSkipRecoveryWhileServiceAliveOrJustStarted() {
        val now = 1_000_000L
        assertTrue(shouldSkipRecovery(serviceAlive = true, requestedAtMs = 0L, nowMs = now))
        assertTrue(shouldSkipRecovery(serviceAlive = false, requestedAtMs = now - 1L, nowMs = now))
        assertFalse(shouldSkipRecovery(serviceAlive = false, requestedAtMs = 0L, nowMs = now))
    }
}
