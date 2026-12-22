package com.lilybloom.music.ui.haptics

import androidx.compose.runtime.Composable

/** What a touch *meant*, not what it should feel like. */
enum class Haptic {
    /** The lightest single beat, for something that repeats while a finger is still down. */
    Tick,

    /** A plain button press with no state behind it: More, Download, Menu. */
    Tap,

    /** A discrete choice landing: a tab, a filter pill, the end of a scrub. */
    Select,

    /** Switching something on — a light lead-in *rising* into a firm beat. */
    ToggleOn,

    /** Switching it back off — the same pair mirrored, so it falls away. */
    ToggleOff,

    /** Forward through the queue: an accelerating triplet. */
    SkipNext,

    /** Backward: [SkipNext] reversed, which is what makes the pair legible. */
    SkipPrevious,

    /** Playback starting — swells into the beat that lands. */
    Resume,

    /** Playback stopping — lands first, then releases. */
    Pause,

    /** Something growing to fill the screen, e.g. the mini player opening. */
    Expand,

    /** Something heavy landing on the screen: a full-strength beat with a low one under it. */
    Slam,

    /** The track changed from outside the app's own controls: a headset button. */
    TrackChange,
}

/** The app-level haptic switch, kept in step with LilyBloom Music's own setting. */
object HapticsSettings {
    @Volatile var enabled: Boolean = true
}

/** A handle on the device's motor, obtained with [rememberHaptics]. */
expect class Haptics {
    fun play(haptic: Haptic)

    /** Plays a haptic for a playback state change. */
    fun playPlayback(haptic: Haptic)
}

/** `val haptics = rememberHaptics()`, then `haptics.play(Haptic.Select)`. */
@Composable
expect fun rememberHaptics(): Haptics
