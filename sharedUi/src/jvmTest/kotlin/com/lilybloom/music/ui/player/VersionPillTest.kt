package com.lilybloom.music.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionPillTest {
    @Test
    fun `settled selection marks only the shown version`() {
        assertEquals(
            VersionPillOptionState.Selected,
            versionPillOptionState(false, selectedIsVideo = false, pending = false, pendingIsVideo = null),
        )
        assertEquals(
            VersionPillOptionState.Unselected,
            versionPillOptionState(true, selectedIsVideo = false, pending = false, pendingIsVideo = null),
        )
        assertEquals(
            VersionPillOptionState.Selected,
            versionPillOptionState(true, selectedIsVideo = true, pending = false, pendingIsVideo = null),
        )
    }

    @Test
    fun `pending target is distinct while the old version stays selected`() {
        // Checking or resolving toward Video: Audio is still what plays.
        assertEquals(
            VersionPillOptionState.Selected,
            versionPillOptionState(false, selectedIsVideo = false, pending = true, pendingIsVideo = true),
        )
        assertEquals(
            VersionPillOptionState.Pending,
            versionPillOptionState(true, selectedIsVideo = false, pending = true, pendingIsVideo = true),
        )
        // And back toward Audio while Video still plays.
        assertEquals(
            VersionPillOptionState.Pending,
            versionPillOptionState(false, selectedIsVideo = true, pending = true, pendingIsVideo = false),
        )
        assertEquals(
            VersionPillOptionState.Selected,
            versionPillOptionState(true, selectedIsVideo = true, pending = true, pendingIsVideo = false),
        )
    }

    @Test
    fun `pending wins over an optimistic selection so it never reads as landed`() {
        assertEquals(
            VersionPillOptionState.Pending,
            versionPillOptionState(true, selectedIsVideo = true, pending = true, pendingIsVideo = true),
        )
        // The opposite side is a plain tappable choice: the reversal tap.
        assertEquals(
            VersionPillOptionState.Unselected,
            versionPillOptionState(false, selectedIsVideo = true, pending = true, pendingIsVideo = true),
        )
        assertEquals(
            VersionPillOptionState.Pending,
            versionPillOptionState(false, selectedIsVideo = false, pending = true, pendingIsVideo = false),
        )
        assertEquals(
            VersionPillOptionState.Unselected,
            versionPillOptionState(true, selectedIsVideo = false, pending = true, pendingIsVideo = false),
        )
    }

    @Test
    fun `stale pending direction without pending shows no pending option`() {
        assertEquals(
            VersionPillOptionState.Unselected,
            versionPillOptionState(true, selectedIsVideo = false, pending = false, pendingIsVideo = true),
        )
        assertEquals(
            VersionPillOptionState.Selected,
            versionPillOptionState(false, selectedIsVideo = false, pending = true, pendingIsVideo = null),
        )
    }

    @Test
    fun `pill rests hidden in settled audio and video and returns on tap or pending`() {
        assertFalse(versionPillVisible(videoMode = false, controlsShown = false, pending = false))
        assertTrue(versionPillVisible(videoMode = false, controlsShown = true, pending = false))
        assertTrue(versionPillVisible(videoMode = true, controlsShown = true, pending = false))
        assertFalse(versionPillVisible(videoMode = true, controlsShown = false, pending = false))
        // Pending holds it up even after the controls rested, for reversal.
        assertTrue(versionPillVisible(videoMode = true, controlsShown = false, pending = true))
    }

    @Test
    fun `artwork tap toggles unless pending or panel holds the pill`() {
        assertFalse(versionPillTapShown(controlsShown = true, pending = false, panelOpen = false))
        assertTrue(versionPillTapShown(controlsShown = false, pending = false, panelOpen = false))
        assertTrue(versionPillTapShown(controlsShown = true, pending = true, panelOpen = false))
        assertTrue(versionPillTapShown(controlsShown = true, pending = false, panelOpen = true))
    }

    @Test
    fun `auto-hide runs for settled audio and video without a panel`() {
        assertTrue(
            versionPillAutoHides(
                videoMode = true, controlsShown = true, pending = false, panelOpen = false,
            ),
        )
        assertTrue(
            versionPillAutoHides(
                videoMode = false, controlsShown = true, pending = false, panelOpen = false,
            ),
        )
        assertFalse(
            versionPillAutoHides(
                videoMode = true, controlsShown = false, pending = false, panelOpen = false,
            ),
        )
        assertFalse(
            versionPillAutoHides(
                videoMode = true, controlsShown = true, pending = true, panelOpen = false,
            ),
        )
        assertFalse(
            versionPillAutoHides(
                videoMode = true, controlsShown = true, pending = false, panelOpen = true,
            ),
        )
    }
}
