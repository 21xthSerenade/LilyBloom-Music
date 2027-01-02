package com.lilybloom.music.ui.performance

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How far the liquid glass is degraded for heat right now.
 *
 * Runtime only: this is never persisted and never writes a user setting, so
 * the listener's own reduce-blur / glass-performance choices are exactly as
 * they left them once the phone cools down.
 */
internal enum class GlassThermalLevel {
    /** Below [PowerManager.THERMAL_STATUS_MODERATE]: glass renders as configured. */
    Cool,

    /** [PowerManager.THERMAL_STATUS_MODERATE] and up: cheaper blur and refraction. */
    Warm,

    /** [PowerManager.THERMAL_STATUS_SEVERE] and up: solid surfaces, no refraction, no aurora drift. */
    Hot,
}

/** The level a raw thermal status asks for, before hysteresis is applied. */
internal fun glassThermalTarget(status: Int): GlassThermalLevel = when {
    status >= PowerManager.THERMAL_STATUS_SEVERE -> GlassThermalLevel.Hot
    status >= PowerManager.THERMAL_STATUS_MODERATE -> GlassThermalLevel.Warm
    else -> GlassThermalLevel.Cool
}

/**
 * One hysteresis step from [current] toward [target].
 *
 * Escalation is immediate and may skip a level (a phone already severe when
 * the app opens goes straight to [GlassThermalLevel.Hot]). De-escalation
 * moves a single level at a time, so a status hovering on a threshold cannot
 * flap the glass between full and solid on every callback; the governor
 * re-checks after a dwell before stepping down again.
 */
internal fun glassThermalStep(
    current: GlassThermalLevel,
    target: GlassThermalLevel,
): GlassThermalLevel = when {
    target.ordinal >= current.ordinal -> target
    else -> GlassThermalLevel.entries[current.ordinal - 1]
}

/** How long a degraded level is held before it may step down toward cool. */
private const val COOL_DOWN_DWELL_MS = 20_000L

/**
 * Feeds [GlassThermalLevel] from the system thermal status.
 *
 * Independent of Automix's cooling listener in TrackAnalyzer, which only
 * registers when analysis first asks: the glass needs the status even when
 * nothing is being analysed. Started lazily by the first glass surface that
 * composes (see rememberGlassThermalLevel), then kept for the process; the
 * listener is cheap and the level simply stays [GlassThermalLevel.Cool] on
 * devices below API 29, which have no thermal status API.
 */
internal object GlassThermalGovernor {

    private val mutableLevel = MutableStateFlow(GlassThermalLevel.Cool)

    /** The current degradation level; collect it, never write it. */
    val level: StateFlow<GlassThermalLevel> = mutableLevel.asStateFlow()

    @Volatile
    private var started = false

    private val handler = Handler(Looper.getMainLooper())

    /** Retained so the system does not drop the weakly held listener. */
    private var listener: PowerManager.OnThermalStatusChangedListener? = null

    private var lastStatus = PowerManager.THERMAL_STATUS_NONE
    private var lastChangeElapsedMs = 0L
    private var coolDownPending = false

    private val coolDownRecheck = Runnable {
        synchronized(this) {
            coolDownPending = false
            applyStatusLocked(lastStatus)
        }
    }

    /** Registers the thermal listener once; later calls are a volatile read. */
    fun ensureStarted(context: Context) {
        if (started) return
        synchronized(this) {
            if (started) return
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                started = true
                return
            }
            val power = context.applicationContext
                .getSystemService(PowerManager::class.java) ?: return
            val thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
                synchronized(this) { applyStatusLocked(status) }
            }
            listener = thermalListener
            // Seed before registering so a phone that is already hot starts
            // degraded instead of flashing full glass for one callback.
            applyStatusLocked(power.currentThermalStatus)
            power.addThermalStatusListener({ command -> handler.post(command) }, thermalListener)
            started = true
        }
    }

    /** Applies one status reading; callers hold this object's monitor. */
    private fun applyStatusLocked(status: Int) {
        lastStatus = status
        val current = mutableLevel.value
        val target = glassThermalTarget(status)
        val now = SystemClock.elapsedRealtime()
        when {
            target.ordinal >= current.ordinal -> {
                handler.removeCallbacks(coolDownRecheck)
                coolDownPending = false
                if (target != current) {
                    mutableLevel.value = target
                    lastChangeElapsedMs = now
                }
            }
            now - lastChangeElapsedMs >= COOL_DOWN_DWELL_MS -> {
                val next = glassThermalStep(current, target)
                mutableLevel.value = next
                lastChangeElapsedMs = now
                if (target.ordinal < next.ordinal) scheduleCoolDownLocked(COOL_DOWN_DWELL_MS)
            }
            else -> scheduleCoolDownLocked(
                COOL_DOWN_DWELL_MS - (now - lastChangeElapsedMs),
            )
        }
    }

    private fun scheduleCoolDownLocked(delayMs: Long) {
        if (coolDownPending) return
        coolDownPending = true
        handler.postDelayed(coolDownRecheck, delayMs.coerceAtLeast(0L))
    }
}
