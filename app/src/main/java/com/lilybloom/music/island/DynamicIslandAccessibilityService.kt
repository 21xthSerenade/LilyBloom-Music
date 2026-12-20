package com.lilybloom.music.island

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.view.accessibility.AccessibilityEvent

/**
 * The optional accessibility service that hosts the Dynamic Island.
 *
 * An accessibility overlay window is the one window type an ordinary app may
 * place on the status bar's own line, over the camera cutout, and still
 * receive its touches there; a plain application overlay sits below the
 * status bar and reads as dead exactly where the capsule rests. That window
 * is the only reason this service exists.
 *
 * It is deliberately minimal and privacy-respecting. The configuration in
 * `res/xml/dynamic_island_accessibility.xml` asks for two event types only,
 * window state changes and view clicks, and declares that it cannot retrieve
 * window content. The handler below reads nothing from an event beyond its
 * type and the package it came from: never its text, never its source node,
 * never anything on screen. Those two facts are enough to fold the expanded
 * island back into its capsule when the listener taps elsewhere or opens the
 * notification shade, which the touch window over the island cannot see.
 *
 * Nothing depends on it. The service is off until the listener turns the
 * Dynamic Island on in Settings and enables it on the system screen; with it
 * off, refused, or later disabled, the island simply never appears and every
 * other part of LilyBloom Music works exactly as before.
 */
class DynamicIslandAccessibilityService : AccessibilityService() {

    private var engine: DynamicIslandEngine? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        DynamicIslandPreferences.load(this)
        engine = DynamicIslandEngine(this) {
            // A long pull down on the island is a pull on the status bar:
            // open the shade the way the system would, and the engine
            // hides itself until the shade closes.
            performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        }.also { it.start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Only the event type and its package are ever read; see the class
        // documentation. Content retrieval is disabled in the configuration.
        val type = event?.eventType ?: return
        val sourcePackage = event.packageName?.toString()
        engine?.onAccessibilitySignal(type, sourcePackage)
    }

    override fun onInterrupt() {
        engine?.collapse()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        engine?.onConfigurationChanged()
    }

    override fun onDestroy() {
        engine?.destroy()
        engine = null
        super.onDestroy()
    }
}
