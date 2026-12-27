package com.lilybloom.music

import com.lilybloom.music.ui.components.shouldShowVideoQualityPrompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQualityPromptTest {
    @Test
    fun `prompt shows only on first metered play before a choice`() {
        assertTrue(
            shouldShowVideoQualityPrompt(
                chosen = false,
                onboardingComplete = true,
                metered = true,
                isPlaying = true,
                hasSong = true,
                updateDialogShown = false,
            ),
        )
        // Already chosen: never again.
        assertFalse(
            shouldShowVideoQualityPrompt(true, true, true, true, true, false),
        )
        // Wi-Fi and unknown networks do not prompt.
        assertFalse(
            shouldShowVideoQualityPrompt(false, true, false, true, true, false),
        )
        assertFalse(
            shouldShowVideoQualityPrompt(false, true, null, true, true, false),
        )
        // Not playing, no song, onboarding, or the updater card defers it.
        assertFalse(
            shouldShowVideoQualityPrompt(false, true, true, false, true, false),
        )
        assertFalse(
            shouldShowVideoQualityPrompt(false, true, true, true, false, false),
        )
        assertFalse(
            shouldShowVideoQualityPrompt(false, false, true, true, true, false),
        )
        assertFalse(
            shouldShowVideoQualityPrompt(false, true, true, true, true, true),
        )
    }
}
