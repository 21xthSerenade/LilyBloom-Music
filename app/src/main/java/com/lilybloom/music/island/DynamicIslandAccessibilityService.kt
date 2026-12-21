package com.lilybloom.music.island

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The optional accessibility service that hosts the Dynamic Island on the
 * fallback path. When a built-in island system is detected (or the
 * listener forces System in Settings) the island runs in the plain system
 * overlay instead and this service hosts nothing, even if it is still
 * enabled; switching the host mode back starts the engine here again
 * without re-enabling anything.
 *
 * An accessibility overlay window is the one window type an ordinary app may
 * place on the status bar's own line, over the camera cutout, and still
 * receive its touches there; a plain application overlay sits below the
 * status bar and reads as dead exactly where the capsule rests.
 *
 * This service exists for the Dynamic Island alone. Ambient is not served
 * by it and keeps running on its full-screen intent, and no notification
 * listener is declared.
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
 * Nothing depends on it. The service is off until the listener enables
 * it on the system screen, from the Dynamic Island settings; with it off,
 * refused, or later disabled, the island never appears on this host and
 * every other part of LilyBloom Music works as before.
 */
class DynamicIslandAccessibilityService : AccessibilityService() {

    private var engine: DynamicIslandEngine? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onServiceConnected() {
        super.onServiceConnected()
        DynamicIslandPreferences.load(this)
        DynamicIslandController.ensureStarted(this)
        scope.launch {
            DynamicIslandPreferences.settings.collect {
                runCatching { syncEngine() }
            }
        }
        syncEngine()
    }

    /** Starts or stops the engine to match the resolved host. */
    private fun syncEngine() {
        val settings = DynamicIslandPreferences.settings.value
        val wantsAccessibility = settings.enabled &&
            DynamicIslandHost.resolve(this, settings.hostMode) ==
            DynamicIslandResolvedHost.ACCESSIBILITY
        if (wantsAccessibility && engine == null) {
            val created = runCatching {
                DynamicIslandEngine(this, openShade = {
                    // A long pull down on the island is a pull on the status
                    // bar: open the shade the way the system would, and the
                    // engine hides itself until the shade closes.
                    performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                })
            }.getOrNull() ?: return
            // Publish before start, as the overlay controller does, so
            // nothing start triggers can create a second engine, and a
            // failed start is dropped instead of force-closing.
            engine = created
            val started = runCatching { created.start() }.getOrDefault(false)
            if (!started && engine === created) {
                engine = null
                runCatching { created.destroy() }
            }
        } else if (!wantsAccessibility && engine != null) {
            val running = engine
            engine = null
            if (running != null) runCatching { running.destroy() }
        }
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
        scope.cancel()
        engine?.destroy()
        engine = null
        super.onDestroy()
    }
}
