package com.lilybloom.music

import com.lilybloom.music.data.settings.DownloadLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadLocationTest {

    @Test
    fun existingUsersKeepTheirDownloadDestination() {
        assertEquals(
            DownloadLocation.PRIVATE,
            DownloadLocation.fromPersisted(stored = null, legacyExport = false),
        )
        assertEquals(
            DownloadLocation.MUSIC,
            DownloadLocation.fromPersisted(stored = null, legacyExport = true),
        )
    }

    @Test
    fun storedCustomFolderWinsOverLegacyExportFlag() {
        assertEquals(
            DownloadLocation.CUSTOM_FOLDER,
            DownloadLocation.fromPersisted(stored = "CUSTOM_FOLDER", legacyExport = false),
        )
        assertEquals(
            DownloadLocation.PRIVATE,
            DownloadLocation.fromPersisted(stored = "PRIVATE", legacyExport = true),
        )
    }

    @Test
    fun visibleDestinationsUseExportCompatibleFormats() {
        assertFalse(DownloadLocation.PRIVATE.exportCompatible)
        assertTrue(DownloadLocation.MUSIC.exportCompatible)
        assertTrue(DownloadLocation.CUSTOM_FOLDER.exportCompatible)
    }

    @Test
    fun unknownStoredLocationFallsBackToLegacySetting() {
        assertEquals(
            DownloadLocation.MUSIC,
            DownloadLocation.fromPersisted(stored = "REMOVED", legacyExport = true),
        )
        assertEquals(
            DownloadLocation.PRIVATE,
            DownloadLocation.fromPersisted(stored = "REMOVED", legacyExport = false),
        )
    }
}
