/*
 * Copyright (C) 2026 LilyBloom Music Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 */
package com.lilybloom.music.ui.components

import android.view.KeyEvent
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.lilybloom.music.playback.audio.bitperfect.DacVolume
import com.lilybloom.music.playback.cast.CastController
import com.lilybloom.music.wear.WearBridge
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What the volume keys tell [DacVolumeHud]. */
object VolumeHud {
    /** [direction] of a key press, and whether the level was already at that end. */
    data class Pulse(val direction: Int, val atLimit: Boolean)

    private val _pulses = MutableSharedFlow<Pulse>(extraBufferCapacity = 8)
    val pulses: SharedFlow<Pulse> = _pulses.asSharedFlow()

    /** True while the full player is open: its own volume bar already shows the level. */
    @Volatile var suppressed = false

    fun pulse(direction: Int, atLimit: Boolean) {
        _pulses.tryEmit(Pulse(direction, atLimit))
    }
}

/** Turns a volume key into a DAC volume step while direct USB output owns the volume. */
fun handleDacVolumeKey(event: KeyEvent): Boolean {
    val code = event.keyCode
    if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
    if (DacVolume.level.value == null || CastController.state.value.casting || WearBridge.watchOutput.value.active) {
        return false
    }
    if (event.action == KeyEvent.ACTION_DOWN) {
        val direction = if (code == KeyEvent.KEYCODE_VOLUME_UP) 1 else -1
        VolumeHud.pulse(direction, atLimit = !DacVolume.step(direction))
    }
    return true
}

/** [handleDacVolumeKey] for the dialog window this is composed in. */
@Composable
fun DacVolumeKeys() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    DisposableEffect(window) {
        val original = window.callback
        val intercepting = object : Window.Callback by original {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean =
                handleDacVolumeKey(event) || original.dispatchKeyEvent(event)
        }
        window.callback = intercepting
        onDispose {
            if (window.callback === intercepting) window.callback = original
        }
    }
}
