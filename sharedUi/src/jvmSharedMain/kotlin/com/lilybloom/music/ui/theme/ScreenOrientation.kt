package com.lilybloom.music.ui.theme

import androidx.compose.runtime.Composable

/** Turns the screen for a music video, as YouTube does: the full-screen button asks for landscape,
 * leaving full screen asks for portrait. */
interface ScreenOrientation {
    fun landscape()
    fun portrait()
}

@Composable
expect fun rememberScreenOrientation(): ScreenOrientation
