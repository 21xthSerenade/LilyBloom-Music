package com.lilybloom.music.island

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** The optional accessibility service that hosts the Dynamic Island on the fallback path. */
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
