package com.lilybloom.music.playback

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A request from outside the app to open the full player. */
object PlayerDeepLink {

    /** Set on the widget's artwork intent. */
    const val EXTRA_OPEN_PLAYER = "lilybloom.openPlayer"

    private val _pending = MutableStateFlow(false)

    /** Whether a request is outstanding. */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    /** Reads an incoming intent, and reports whether it asked for the player. */
    fun consume(intent: Intent?): Boolean {
        if (intent == null || !intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) return false
        intent.removeExtra(EXTRA_OPEN_PLAYER)
        _pending.value = true
        return true
    }

    /** Called once the player has actually been opened. */
    fun handled() {
        _pending.value = false
    }
}
