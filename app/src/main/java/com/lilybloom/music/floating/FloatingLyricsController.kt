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

    /**
     * The switch is saved on, but the draw-over-other-apps permission
     * is still missing, so the caller should walk the listener through
     * the elegant in-app guide instead of failing silently. The rest
     * of the app is never gated on granting it.
     */
    NEEDS_PERMISSION,
}

/**
 * A request, from outside the composition, to show the floating lyrics
 * permission guide: the island card and the widget button can both be
 * tapped while LilyBloom is not on screen, and neither can draw the
 * guide itself. They save the switch on, raise this, and bring the app
 * forward; the composition watches it and shows the popup, the same
 * relay the widget's open-player tap uses.
 */
object FloatingGuideRequest {

    /** Set on the widget's floating button intent when permission is missing. */
    const val EXTRA_SHOW_GUIDE = "lilybloom.floatingGuide"

    /**
     * Reads an incoming intent: the widget button asks for floating
     * lyrics on and the guide shown, because a widget tap cannot draw
     * the popup itself. Cleared off the intent so a configuration
     * change never replays it.
     */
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

    /** Whether a guide request is outstanding. Cleared by [handled]. */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    fun request() {
        _pending.value = true
    }

    /** Called once the guide has actually been shown. */
    fun handled() {
        _pending.value = false
    }
}

/**
 * A request, from the floating popup's gear, to open the Floating
 * lyrics page in Settings. That page is the one place floating
 * style is edited; the popup carried a second copy of every control
 * and the two drifted in reach and look. The gear raises this and
 * brings the app forward, the shell navigates to Settings, and the
 * Settings page opens its Floating lyrics sub-page and clears it.
 */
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

    /** Whether a settings request is outstanding. Cleared by [handled]. */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    fun request() {
        _pending.value = true
    }

    /** Called once the Floating lyrics page has actually opened. */
    fun handled() {
        _pending.value = false
    }
}

/**
 * The one door every entry point uses: Settings, the player menu, the
 * Dynamic Island card, the widget button and the drag-to-dismiss
 * target all land here, so the saved switch, the overlay engine and
 * the widget button's lit state can never disagree.
 *
 * The engine lives in the app process, hosted the way the island's
 * system-overlay path is: kept alive by the playback service while
 * music plays, restored by [ensureStarted] when the app or playback
 * next starts. There is no extra foreground service and no second
 * notification for a bubble. If the system reclaims the process while
 * playback is stopped, the saved switch stays on and the bubble
 * returns with the next launch, playback or widget tap.
 */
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

    /**
     * Prepares floating lyrics on app or playback start: loads the
     * saved switch and style, and starts the engine when both the
     * switch and the permission allow it. A no-op otherwise, and
     * never a gate on anything else starting.
     */
    fun ensureStarted(context: Context) {
        val app = context.applicationContext
        FloatingLyricsPreferences.style(app)
        syncEngine(app)
    }

    /**
     * Switches floating lyrics on or off and saves the choice. Turning
     * on without the permission still saves the switch, so granting it
     * in the guide brings the bubble up without a second tap; the
     * result tells the caller to show that guide.
     */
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

    /**
     * The entry points' tap: on becomes off, off becomes on. A switch
     * saved on whose engine is not running, because the process was
     * reclaimed or the permission was only just granted, starts the
     * engine instead of turning off, so the tap always answers with a
     * bubble where one is missing.
     */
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
