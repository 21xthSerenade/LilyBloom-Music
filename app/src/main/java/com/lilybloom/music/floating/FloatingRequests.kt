package com.lilybloom.music.floating

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.lilybloom.music.widget.MediaWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A request, from outside the composition, to show the floating lyrics permission guide. */
object FloatingGuideRequest {

    /** Set on the widget's floating button intent when permission is missing. */
    const val EXTRA_SHOW_GUIDE = "lilybloom.floatingGuide"

    /** Reads an incoming intent: the widget button asks for floating lyrics on and the guide. */
    fun consume(intent: Intent?): Boolean {
        if (intent == null ||
            !intent.getBooleanExtra(EXTRA_SHOW_GUIDE, false)
        ) {
            return false
        }
        intent.removeExtra(EXTRA_SHOW_GUIDE)
        request()
        return true
    }

    private val _pending = MutableStateFlow(false)

    /** Whether a guide request is outstanding. */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    fun request() {
        _pending.value = true
    }

    /** Called once the guide has actually been shown. */
    fun handled() {
        _pending.value = false
    }
}

/** A request, from the floating popup's gear, to open the Floating lyrics page in Settings. */
object FloatingSettingsRequest {

    /** Set on the gear's intent so a cold start lands the same way. */
    const val EXTRA_OPEN_SETTINGS = "lilybloom.floatingSettings"

    fun consume(intent: Intent?): Boolean {
        if (intent == null ||
            !intent.getBooleanExtra(EXTRA_OPEN_SETTINGS, false)
        ) {
            return false
        }
        intent.removeExtra(EXTRA_OPEN_SETTINGS)
        request()
        return true
    }

    private val _pending = MutableStateFlow(false)

    /** Whether a settings request is outstanding. */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    fun request() {
        _pending.value = true
    }

    /** Called once the Floating lyrics page has actually opened. */
    fun handled() {
        _pending.value = false
    }
}
