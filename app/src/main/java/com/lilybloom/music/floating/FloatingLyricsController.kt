package com.lilybloom.music.floating

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.lilybloom.music.widget.MediaWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What a request to switch floating lyrics on actually did. */
enum class FloatingToggleResult {
    /** The bubble is on screen, or will be as soon as music plays. */
    TURNED_ON,

    /** The overlay was removed and the switch saved off. */
    TURNED_OFF,

    /** The switch is saved on, but the draw-over-other-apps permission is still missing. */
    NEEDS_PERMISSION,
}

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

/** The one door every entry point uses: Settings, the player menu. */
object FloatingLyricsController {

    @Volatile
    private var engine: FloatingLyricsEngine? = null

    /** Whether the draw-over-other-apps permission is granted. */
    fun canDrawOverlays(context: Context): Boolean =
        Settings.canDrawOverlays(context)

    /** The system screen where draw-over-other-apps is granted. */
    fun overlaySettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:" + context.packageName),
        )

    /** Whether the overlay engine is running in this process. */
    fun isRunning(): Boolean = engine != null

    /** Prepares floating lyrics on app or playback start: loads the saved switch and style. */
    fun ensureStarted(context: Context) {
        val app = context.applicationContext
        FloatingLyricsPreferences.style(app)
        syncEngine(app)
    }

    /** Switches floating lyrics on or off and saves the choice. */
    fun setEnabled(context: Context, value: Boolean): FloatingToggleResult {
        val app = context.applicationContext
        FloatingLyricsPreferences.setEnabled(app, value)
        syncEngine(app)
        MediaWidget.refresh(app)
        return when {
            !value -> FloatingToggleResult.TURNED_OFF
            canDrawOverlays(app) -> FloatingToggleResult.TURNED_ON
            else -> FloatingToggleResult.NEEDS_PERMISSION
        }
    }

    /** The entry points' tap: on becomes off, off becomes on. */
    fun toggle(context: Context): FloatingToggleResult {
        val app = context.applicationContext
        val on = FloatingLyricsPreferences.isEnabled(app)
        return if (on && engine != null) {
            setEnabled(app, false)
        } else {
            setEnabled(app, true)
        }
    }

    /** Re-reads the permission after the guide's system screen. */
    fun onPermissionMaybeGranted(context: Context): Boolean {
        val app = context.applicationContext
        syncEngine(app)
        MediaWidget.refresh(app)
        return canDrawOverlays(app)
    }

    private fun syncEngine(app: Context) {
        val wantsEngine = FloatingLyricsPreferences.isEnabled(app) &&
            canDrawOverlays(app)
        if (wantsEngine && engine == null) {
            engine = FloatingLyricsEngine(app).also { it.start() }
        } else if (!wantsEngine && engine != null) {
            engine?.destroy()
            engine = null
        }
    }
}
