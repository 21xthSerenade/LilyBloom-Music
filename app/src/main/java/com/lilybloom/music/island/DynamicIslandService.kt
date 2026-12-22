package com.lilybloom.music.island

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.MainActivity
import com.lilybloom.music.R
import com.lilybloom.music.data.ArtworkPrefetch
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.floating.FloatingGuideRequest
import com.lilybloom.music.floating.FloatingLyricsController
import com.lilybloom.music.floating.FloatingToggleResult
import com.lilybloom.music.playback.PlaybackService
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Knowing whether LilyBloom itself is on screen, and whether the island's optional accessibility
 * service is enabled. */
object DynamicIslandController {

    private val _appForeground = MutableStateFlow(false)

    /** True while any LilyBloom activity is started, so the island can step aside. */
    val appForeground: StateFlow<Boolean> = _appForeground.asStateFlow()

    @Volatile
    private var watchingForeground = false

    /** Whether the listener has enabled the island's accessibility service. */
    fun isAccessibilityEnabled(context: Context): Boolean = runCatching {
        val expected = ComponentName(context, DynamicIslandAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return@runCatching false
        enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expected
        }
    }.getOrDefault(false)

    /** The system screen where accessibility services are enabled or disabled. */
    fun accessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    // The system-overlay engine, hosted in the app process (kept alive by
    // the playback service while music plays) when the resolved host is
    // the plain overlay path. The accessibility path is hosted by the
    // accessibility service instead; exactly one engine ever runs.
    @Volatile
    private var overlayEngine: DynamicIslandEngine? = null

    @Volatile
    private var syncingHost = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val permissionRetryToken = Any()

    @Volatile
    private var permissionRetryPending = false

    private val hostScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, _ -> },
    )

    /** Prepares the island on app launch: loads its preferences, starts watching whether LilyBloom
     * is in front, and starts or stops the system-overlay engine to match the resolved host. */
    fun ensureStarted(context: Context) {
        val app = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { ensureStarted(app) }
            return
        }
        prepare(app)
        runCatching { syncOverlayEngine(app) }
    }

    /** The preparation an engine may ask for from its own start: load the preferences and start the
     * foreground and host watchers, without synchronising the overlay engine. That split is
     * load-bearing. */
    internal fun prepare(context: Context) {
        val app = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { prepare(app) }
            return
        }
        runCatching { DynamicIslandPreferences.load(app) }
        runCatching { watchForeground(app) }
        runCatching { watchHost(app) }
    }

    /** The island was turned off in Settings. The accessibility service itself belongs to the
     * system and is left alone; its engine observes the saved choice and removes its windows at
     * once. The overlay engine is stopped here. */
    fun stop(context: Context) {
        val app = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { stop(app) }
            return
        }
        runCatching { DynamicIslandPreferences.load(app) }
        runCatching { syncOverlayEngine(app) }
    }

    /** Reacts to host-mode and enabled changes while the process lives. */
    private fun watchHost(app: Context) {
        if (syncingHost) return
        synchronized(this) {
            if (syncingHost) return
            syncingHost = true
            val launched = runCatching {
                hostScope.launch {
                    try {
                        DynamicIslandPreferences.settings.collect {
                            runCatching { syncOverlayEngine(app) }
                        }
                    } finally {
                        synchronized(this@DynamicIslandController) {
                            syncingHost = false
                        }
                    }
                }
            }.isSuccess
            if (!launched) syncingHost = false
        }
    }

    private fun syncOverlayEngine(app: Context, permissionRetryAttempt: Int = 0) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { syncOverlayEngine(app, permissionRetryAttempt) }
            return
        }
        val settings = DynamicIslandPreferences.settings.value
        val resolvedHost = DynamicIslandHost.resolve(app, settings.hostMode)
        val overlayPermission = DynamicIslandHost.canDrawSystemOverlay(app)
        val wantsOverlay = settings.enabled &&
            resolvedHost == DynamicIslandResolvedHost.SYSTEM_OVERLAY &&
            overlayPermission
        if (wantsOverlay && overlayEngine == null) {
            val engine = runCatching {
                DynamicIslandEngine(
                    app,
                    windowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    shadeSupported = false,
                )
            }.getOrNull() ?: return
            // Publish before start, never `engine.also { it.start() }`
            // assigned afterwards: anything start triggers that looks
            // back at the controller must see this engine already
            // claimed, or it will try to create a second one.
            overlayEngine = engine
            val started = runCatching { engine.start() }.getOrDefault(false)
            if (!started && overlayEngine === engine) {
                overlayEngine = null
                runCatching { engine.destroy() }
            }
        } else if (!wantsOverlay && overlayEngine != null) {
            val engine = overlayEngine
            overlayEngine = null
            if (engine != null) runCatching { engine.destroy() }
        }
        if (!settings.enabled ||
            resolvedHost != DynamicIslandResolvedHost.SYSTEM_OVERLAY ||
            overlayPermission
        ) {
            mainHandler.removeCallbacksAndMessages(permissionRetryToken)
            permissionRetryPending = false
        } else if (permissionRetryAttempt < PERMISSION_RETRY_ATTEMPTS) {
            // Returning from the system overlay screen is normally the moment canDrawOverlays
            // flips, and Settings resumes into ensureStarted then.
            schedulePermissionRetry(app, permissionRetryAttempt + 1)
        }
    }

    private fun schedulePermissionRetry(app: Context, attempt: Int) {
        // A fresh ensureStarted (the Settings resume) restarts the
        // bounded chain from now, rather than inheriting whatever is
        // left of a chain started when the toggle was flipped.
        if (permissionRetryPending) {
            mainHandler.removeCallbacksAndMessages(permissionRetryToken)
        }
        permissionRetryPending = true
        val posted = mainHandler.postDelayed(
            {
                permissionRetryPending = false
                runCatching { syncOverlayEngine(app, attempt) }
            },
            permissionRetryToken,
            PERMISSION_RETRY_MS,
        )
        if (!posted) permissionRetryPending = false
    }

    private const val PERMISSION_RETRY_ATTEMPTS = 2
    private const val PERMISSION_RETRY_MS = 500L

    private fun watchForeground(app: Context) {
        if (watchingForeground) return
        val application = app as? Application ?: return
        synchronized(this) {
            if (watchingForeground) return
            watchingForeground = true
            var started = 0
            val registered = runCatching {
                application.registerActivityLifecycleCallbacks(
                    object : Application.ActivityLifecycleCallbacks {
                        override fun onActivityStarted(activity: Activity) {
                            started++
                            _appForeground.value = true
                        }

                        override fun onActivityStopped(activity: Activity) {
                            started = (started - 1).coerceAtLeast(0)
                            _appForeground.value = started > 0
                        }

                        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
                        override fun onActivityResumed(activity: Activity) = Unit
                        override fun onActivityPaused(activity: Activity) = Unit
                        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
                        override fun onActivityDestroyed(activity: Activity) = Unit
                    },
                )
            }.isSuccess
            if (!registered) watchingForeground = false
        }
    }
}

/** The island's resolved colours for one appearance. */
private data class IslandPalette(
    val background: Int,
    val onBackground: Int,
    val muted: Int,
    val accent: Int,
)

/** LilyBloom's Dynamic Island: one overlay window that draws the island and receives its gestures,
 * seated exactly on the island's current bounds, plus a 1x1 probe window that only reads the
 * display cutout and status bar insets for calibration. */
internal class DynamicIslandEngine(
    private val context: Context,
    /** Opens the notification shade; supplied by the accessibility service. */
    private val openShade: () -> Unit = {},
    /** The window type both island windows use: the accessibility overlay on the fallback path, the
     * plain application overlay when a built-in island system was detected (or forced) and no
     * accessibility service is involved. */
    private val windowType: Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    /** False on the system overlay path, which cannot open the shade. */
    private val shadeSupported: Boolean = true,
) {

    // The exception handler is part of start hardening: a collector failing on its first emission
    // (a rebuild against a window the system has just refused, say) must not become an uncaught
    // exception that force-closes the app.
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, _ -> },
    )
    private val handler = Handler(Looper.getMainLooper())

    private var started = false
    private var destroyed = false
    private val windowManager: WindowManager =
        context.getSystemService(WindowManager::class.java)

    // The one island window: draws the island and receives its gestures,
    // exactly over the island's current bounds.
    private var windowRoot: FrameLayout? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var windowAdded = false

    // The 1x1 insets probe: never touched, only reads cutout and status
    // bar geometry for calibration.
    private var probeView: View? = null
    private var probeAdded = false

    // The island's current screen bounds, kept even while the window is
    // off screen so re-adding it lands in the right place at once.
    private var islandLeft = 0
    private var islandTop = 0
    private var islandWidthPx = 0
    private var islandHeightPx = 0

    private var islandBox: FrameLayout? = null
    private var capsuleBox: LinearLayout? = null
    private var expandedBox: LinearLayout? = null
    private val islandBackground = IslandBackgroundDrawable()

    /** 0 is the capsule, 1 is the open card. One spring drives this single value and every drawn
     * property (bounds, corner radii, surface and content alpha, content scale) is a continuous
     * function of it, so the morph can never move in mismatched pieces. */
    private var progress = 0f

    /** Spring velocity in progress per second; carried across reversals. */
    private var progressVelocity = 0f
    private var expanded = false
    private var morphRunning = false
    private var morphTarget = 0f
    private var morphOmega = 0f
    private var morphZeta = 1f
    private var lastMorphFrameNanos = 0L

    /** When the running morph was asked for, on the frame clock. */
    private var morphStartNanos = 0L

    /** True while the content boxes ride hardware layers; see [setMorphLayers]. */
    private var morphLayersActive = false

    /** Cached morph endpoints; see [morphGeometry]. */
    private var morphGeometryCache: MorphGeometry? = null

    /** Reused every frame so the morph allocates no radii array. */
    private val morphCornerRadii = FloatArray(8)

    /** Corner radius the island outline (clip and shadow) currently uses. */
    private var morphOutlineRadiusPx = 0f
    private val islandOutlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, morphOutlineRadiusPx)
        }
    }

    // Last state applyProgress actually drew, so redundant calls from
    // the poll or a cover landing cost nothing mid-morph.
    private var lastAppliedProgress = Float.NaN
    private var lastAppliedGeometry: MorphGeometry? = null
    private var lastAppliedIsland: FrameLayout? = null
    private var lastAppliedExpanded: Boolean? = null
    private var lastAppliedWindowAdded: Boolean? = null
    private var lastAppliedShadeHidden: Boolean? = null
    private var lastAppliedIdleHidden: Boolean? = null
    private var lastAppliedForeground: Boolean? = null
    private var lastAppliedWidthPx = -1
    private var lastAppliedHeightPx = -1
    private var lastAppliedOutlineRadiusPx = -1f

    /** Coalesces drag moves onto the frame clock; see [attachTouch]. */
    private var dragApplyPending = false
    private val dragApplyCallback = Choreographer.FrameCallback {
        dragApplyPending = false
        if (!destroyed) applyProgress()
    }

    /** One spring step per display frame; see [animateTo]. */
    private val morphFrameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        onMorphFrame(frameTimeNanos)
    }

    // Paint guards: the karaoke poll repaints at frame rate while the
    // card is open, and re-setting the same bitmap or time text each
    // tick invalidated and re-laid-out views in the middle of the morph.
    private var lastPaintedCoverBitmap: Bitmap? = null
    private var lastElapsedText: String? = null
    private var lastRemainingText: String? = null

    /** System animator scale, re-read at most twice a second. */
    private var cachedAnimatorScale = 1f
    private var cachedAnimatorScaleAtMs = 0L

    /** The expanded card's aurora drift; null while it must not run. */
    private var auroraAnimator: ValueAnimator? = null

    /** Bumped whenever an animation is superseded or grabbed, so a stale spring's watchdog can
     * never snap the island to a target the listener has already moved away from. */
    private var animationGeneration = 0
    private val settleToken = Any()

    private var controller: MediaController? = null
    private var controllerFuture:
        com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    private var lastMediaId: String? = null
    private var lastTitle = ""
    private var lastHeaderTitle = ""
    private var lastSubtitle = ""
    private var lastLyric = ""
    private var lastPlaying: Boolean? = null
    private var coverForMediaId: String? = null
    private var coverBitmap: Bitmap? = null
    private var artworkColor = Color.WHITE

    /** Covers already decoded for the tracks around the current one, so a skip swaps the artwork in
     * the same frame instead of waiting on a fetch. Keyed by media id, bitmap with its waveform
     * colour. */
    private val coverCache =
        object : LinkedHashMap<String, CachedCover>(6, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, CachedCover>,
            ) = size > 6
        }

    /** The playing cover's palette, for the expanded card's aurora. */
    private var artworkPalette: List<Int> = emptyList()
    private val coverInFlight = mutableSetOf<String>()
    private val coverAttemptAtMs = mutableMapOf<String, Long>()

    /** When the current track started, for cover retry priority. */
    private var lastTrackChangeAtMs = 0L

    /** Neighbour set last prefetched, so polling does not repeat it. */
    private var lastPrefetchKey: String? = null

    private var lyrics: List<LyricLine>? = null
    private var lyricsCheckedFor: String? = null

    /** The last lyric line actually shown. While the next track's lyrics load, the card keeps
     * showing it rather than blanking; it is swapped the moment the new track's own line (or its
     * honest no-lyrics state) is known. */
    private var retainedLyricText = ""

    /** One fetch per track, so a slow fetch never blocks the next track. */
    private val lyricsJobs = mutableMapOf<String, Job>()
    private val lyricsCache = object : LinkedHashMap<String, List<LyricLine>?>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LyricLine>?>) =
            size > 8
    }

    // Views of the current build of the island; rebuilt when settings change.
    private var coverView: ImageView? = null
    private var capsuleTitleView: TextView? = null
    private var waveformView: WaveformView? = null
    private var expandedWaveformView: WaveformView? = null
    private var headerCover: ImageView? = null
    private var headerTitle: TextView? = null
    private var headerArtist: TextView? = null
    private var closeButton: ImageButton? = null
    private var floatingButton: ImageButton? = null
    private var previousButton: ImageButton? = null
    private var bigPlayPauseButton: ImageButton? = null
    private var nextButton: ImageButton? = null
    private var lyricView: TextView? = null
    private var nextLyricView: TextView? = null
    private var lastLyricKey = ""
    private var lastNextLyric = ""

    /** True while the notification shade is open and the island is hidden. */
    private var shadeHidden = false

    /** Idle auto-hide: when playback paused or stopped (elapsed realtime), or null while music
     * plays or the clock is not running. */
    private var idleSinceMs: Long? = null
    private var idleHidden = false

    /** The track last seen playing or paused on screen. A stopped player (ended or idle) only
     * lingers for the idle timeout when it is this track, so a queue restored after the fact never
     * pops an island up for music nobody was just listening to. */
    private var idleEligibleMediaId: String? = null

    /** Automatic capsule geometry, cached until the display changes. */
    private var autoGeometryCache: AutoGeometry? = null
    private var seekView: SeekView? = null
    private var elapsedView: TextView? = null
    private var remainingView: TextView? = null
    private var lastBuiltSettings: DynamicIslandSettings? = null

    private var cachedExpandedHeightPx: Int? = null
    private var scrubbing = false
    private var scrubFraction = 0f
    private var lastDurationMs = 0L

    private val poll = object : Runnable {
        override fun run() {
            if (destroyed) return
            // A refresh that fails (permission revoked between the
            // check and the window add, a dead window token) retries
            // on the next tick instead of crashing and killing the
            // poll with it.
            runCatching { refresh() }
            // The open card's karaoke and seek bar follow the song closely;
            // the capsule only needs to notice track and state changes.
            val interval = when {
                shadeHidden -> POLL_MS
                // Mid-morph the frame clock owns the main thread: a karaoke repaint on every frame
                // competed with the window resize and chopped the spring, so the word light and
                // seek bar step a few times during the morph and return to frame rate at the
                morphRunning -> MORPH_POLL_MS
                // Frame-rate while the karaoke line is on screen, so the
                // word light travels smoothly instead of jumping.
                expanded && lastPlaying == true -> KARAOKE_POLL_MS
                expanded -> EXPANDED_POLL_MS
                lastPlaying == true &&
                    DynamicIslandPreferences.settings.value.mini.showLyric ->
                    CAPSULE_LYRIC_POLL_MS
                else -> POLL_MS
            }
            if (!destroyed) handler.postDelayed(this, interval)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (!destroyed) runCatching { refresh() }
        }
    }

    // Another app's notification folds the expanded island back into its
    // capsule, so the two never fight for the top of the screen. Only ever
    // invoked when the optional notification access has been granted.
    private val notificationCallback: () -> Unit = { collapse() }

    /** Starts the engine once. Returns false when the start failed, so the host (the controller on
     * the overlay path, the accessibility service on the fallback path) can drop this engine and
     * let the next ensureStarted build a fresh one. */
    fun start(): Boolean {
        if (started) return true
        if (destroyed) return false
        // Claimed before anything that could re-enter, so a second
        // start can never double the collectors, poll or controller.
        started = true
        return runCatching {
            DynamicIslandPreferences.load(context)
            // Prepare only, never ensureStarted: this engine may have
            // been created by the controller's own sync, and asking the
            // controller to sync again from here is what recursed.
            DynamicIslandController.prepare(context)
            DynamicIslandNotificationSignal.onNotificationPosted = notificationCallback
            connectController()
            scope.launch {
                DynamicIslandPreferences.settings.collect { settings ->
                    runCatching {
                        if (!settings.enabled) {
                            expanded = false
                            progress = 0f
                            idleHidden = false
                            idleSinceMs = null
                            removeWindows()
                        } else if (isGeometryOnlyChange(settings)) {
                            lastBuiltSettings = settings
                            applyProgress()
                            refresh()
                        } else {
                            rebuild()
                            refresh()
                        }
                    }
                }
            }
            scope.launch {
                DynamicIslandController.appForeground.collect {
                    runCatching { refresh() }
                }
            }
            scope.launch {
                AppSettings.themeMode.collect {
                    runCatching {
                        rebuild()
                        refresh()
                    }
                }
            }
            handler.post(poll)
        }.onFailure {
            // A partial start leaves nothing behind: no collectors, no
            // windows, no controller future.
            destroy()
        }.isSuccess
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        started = false
        runCatching {
            if (DynamicIslandNotificationSignal.onNotificationPosted === notificationCallback) {
                DynamicIslandNotificationSignal.onNotificationPosted = null
            }
        }
        runCatching {
            handler.removeCallbacks(poll)
            handler.removeCallbacksAndMessages(settleToken)
        }
        runCatching { stopAurora() }
        runCatching { cancelAnimation() }
        runCatching {
            lyricsJobs.values.forEach { it.cancel() }
            lyricsJobs.clear()
        }
        runCatching { scope.cancel() }
        runCatching { removeWindows() }
        runCatching { controller?.removeListener(playerListener) }
        runCatching { controllerFuture?.let { MediaController.releaseFuture(it) } }
        controller = null
        controllerFuture = null
    }

    fun onConfigurationChanged() {
        if (destroyed) return
        runCatching {
            rebuild()
            refresh()
        }.onFailure {
            runCatching { removeWindows() }
        }
    }

    /** The only use made of accessibility events: a click in another app folds the open card back
     * into its capsule, and the system window changing is the notification shade opening or
     * closing, which hides the island and brings it back. */
    fun onAccessibilitySignal(eventType: Int, sourcePackage: String?) {
        when (eventType) {
            android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                if (sourcePackage == null || sourcePackage == SYSTEM_UI_PACKAGE) return
                if (shadeHidden) {
                    restoreFromShade()
                } else if ((expanded || progress > 0.001f) &&
                    sourcePackage != context.packageName
                ) {
                    collapse()
                }
            }
            android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (sourcePackage == SYSTEM_UI_PACKAGE) {
                    hideForShade()
                } else if (shadeHidden && sourcePackage != null) {
                    restoreFromShade()
                }
            }
        }
    }

    /** The shade is opening: the island leaves the screen entirely. Pulling the shade down is also
     * an idle reappear trigger, so an idle-hidden island comes back as the capsule when the shade
     * closes, with a fresh idle clock from that moment. */
    private fun hideForShade() {
        idleHidden = false
        idleSinceMs = null
        if (shadeHidden) return
        shadeHidden = true
        cancelAnimation()
        expanded = false
        progress = 0f
        removeWindows()
    }

    /** The shade closed: the capsule returns, paused or playing. The shade pull is an idle reappear
     * trigger in its own right, so the idle state is cleared here as well as in [hideForShade] — a
     * shade that opened before the idle clock expired. */
    private fun restoreFromShade() {
        if (!shadeHidden) return
        shadeHidden = false
        idleHidden = false
        idleSinceMs = null
        refresh()
    }

    fun collapse() {
        // Keyed on the drawn progress, not only the target flag: a fold
        // whose spring was interrupted leaves expanded=false with the
        // island still drawn wide, and that state must still fold.
        if (expanded || progress > 0.001f) animateTo(0f)
    }

    /** Cancels any running morph without snapping: the generation bump makes the cancelled spring's
     * watchdog a no-op and the frame callback is unposted. */
    private fun cancelAnimation(zeroVelocity: Boolean = true) {
        animationGeneration++
        handler.removeCallbacksAndMessages(settleToken)
        Choreographer.getInstance().removeFrameCallback(morphFrameCallback)
        morphRunning = false
        if (zeroVelocity) progressVelocity = 0f
    }

    /** The system animator duration scale, cached briefly. */
    private fun animatorScale(): Float {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - cachedAnimatorScaleAtMs >= 500L) {
            cachedAnimatorScaleAtMs = now
            cachedAnimatorScale = runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                )
            }.getOrDefault(1f)
        }
        return cachedAnimatorScale
    }

    private fun connectController() {
        // A media session that is not up yet on a fresh install must
        // not fail the engine start; the poll simply sees no track
        // until a later start connects.
        runCatching {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            controllerFuture = future
            future.addListener(
                {
                    if (!destroyed) {
                        runCatching {
                            val connected = runCatching { future.get() }.getOrNull()
                            if (connected != null) {
                                controller = connected
                                connected.addListener(playerListener)
                                refresh()
                            }
                        }
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
        }
    }

    /** True when only placement or animation settings moved, so the drawn views can stay and only
     * the morph geometry is reapplied. */
    private fun isGeometryOnlyChange(settings: DynamicIslandSettings): Boolean {
        val built = lastBuiltSettings ?: return false
        fun IslandStateStyle.placementOnly(other: IslandStateStyle) = copy(
            offsetXDp = other.offsetXDp,
            offsetYDp = other.offsetYDp,
            opacity = other.opacity,
            animationDurationMs = other.animationDurationMs,
            animationElasticity = other.animationElasticity,
        ) == other
        return built.copy(
            calibrationOffsetXDp = settings.calibrationOffsetXDp,
            calibrationOffsetYDp = settings.calibrationOffsetYDp,
            edgeOffsetDp = settings.edgeOffsetDp,
            reduceAnimation = settings.reduceAnimation,
            mini = settings.mini,
            expanded = settings.expanded,
        ) == settings &&
            built.mini.placementOnly(settings.mini) &&
            built.expanded.placementOnly(settings.expanded)
    }

    // ---- Appearance -------------------------------------------------------

    private fun isDark(): Boolean = when (AppSettings.themeMode.value) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM ->
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
    }

    /** One state's resolved colours. Every preset is readable on a light and a dark screen; CUSTOM
     * derives its text and accent from the listener's own colour by luminance. */
    private fun palette(style: IslandStateStyle): IslandPalette {
        val base = when (style.color) {
            DynamicIslandColor.THEME -> if (isDark()) {
                IslandPalette(0xF21C1E24.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF7FE3C3.toInt())
            } else {
                IslandPalette(0xF2FFFFFF.toInt(), 0xFF14181D.toInt(), 0x99000000.toInt(), 0xFF0E7C66.toInt())
            }
            DynamicIslandColor.LILY ->
                IslandPalette(0xF20B3B34.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF7FE3C3.toInt())
            DynamicIslandColor.VIOLET ->
                IslandPalette(0xF22A1B4D.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFC4B5FD.toInt())
            DynamicIslandColor.ROSE ->
                IslandPalette(0xF24A1028.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFFDA4AF.toInt())
            DynamicIslandColor.AMBER ->
                IslandPalette(0xF23D2A08.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFFCD34D.toInt())
            DynamicIslandColor.MIDNIGHT ->
                IslandPalette(0xF20A1128.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF93C5FD.toInt())
            DynamicIslandColor.OCEAN ->
                IslandPalette(0xF2063B4D.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF67E8F9.toInt())
            DynamicIslandColor.FOREST ->
                IslandPalette(0xF2142E1B.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF86EFAC.toInt())
            DynamicIslandColor.SUNSET ->
                IslandPalette(0xF24A1E0B.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFFDBA74.toInt())
            DynamicIslandColor.GRAPE ->
                IslandPalette(0xF2350B4D.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFE9D5FF.toInt())
            DynamicIslandColor.CANDY ->
                IslandPalette(0xF2FCE7F3.toInt(), 0xFF500724.toInt(), 0x99500724.toInt(), 0xFFDB2777.toInt())
            DynamicIslandColor.SAND ->
                IslandPalette(0xF2F5EFE0.toInt(), 0xFF3E2F16.toInt(), 0x993E2F16.toInt(), 0xFFB45309.toInt())
            DynamicIslandColor.SLATE ->
                IslandPalette(0xF2334155.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFCBD5E1.toInt())
            DynamicIslandColor.CRIMSON ->
                IslandPalette(0xF24C0519.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFFFDA4AF.toInt())
            DynamicIslandColor.TEAL ->
                IslandPalette(0xF2042F2E.toInt(), Color.WHITE, 0xB3FFFFFF.toInt(), 0xFF5EEAD4.toInt())
            DynamicIslandColor.CUSTOM -> {
                val background = style.customColorArgb or 0xFF000000.toInt()
                val light = ColorUtils.calculateLuminance(background) > 0.45
                if (light) {
                    IslandPalette(
                        background, 0xFF14181D.toInt(), 0x9914181D.toInt(),
                        ColorUtils.blendARGB(background, Color.BLACK, 0.45f),
                    )
                } else {
                    IslandPalette(
                        background, Color.WHITE, 0xB3FFFFFF.toInt(),
                        ColorUtils.blendARGB(background, Color.WHITE, 0.55f),
                    )
                }
            }
            // The default: pure AMOLED black with white text, in light and
            // dark mode alike, capsule and card both unless restyled.
            DynamicIslandColor.MONO ->
                IslandPalette(Color.BLACK, Color.WHITE, 0xB3FFFFFF.toInt(), Color.WHITE)
        }
        if (!style.liquidGlass) return base
        // Liquid glass keeps a firm tint floor: an overlay cannot blur what is under it, so a thin
        // alpha only read as broken transparency. The glass itself is drawn by
        // IslandBackgroundDrawable (rim highlight, specular gradient, refraction edge) over this
        return base.copy(
            background = ColorUtils.setAlphaComponent(base.background, GLASS_TINT_ALPHA),
        )
    }

    /** The lyric typeface for one state, imported font included. */
    private fun lyricTypeface(style: IslandStateStyle, bold: Boolean): Typeface =
        when (style.lyricFont) {
            IslandLyricFont.DEFAULT ->
                if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            IslandLyricFont.SERIF -> Typeface.create(
                Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
            IslandLyricFont.MONOSPACE -> Typeface.create(
                Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
            IslandLyricFont.CONDENSED -> Typeface.create(
                "sans-serif-condensed", if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
            IslandLyricFont.LIGHT -> Typeface.create(
                "sans-serif-light", if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
            IslandLyricFont.MEDIUM -> Typeface.create(
                "sans-serif-medium", if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
            IslandLyricFont.BOLD -> Typeface.create(
                "sans-serif", Typeface.BOLD,
            )
            IslandLyricFont.BLACK -> Typeface.create(
                "sans-serif-black", if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
            IslandLyricFont.CASUAL -> Typeface.create(
                "casual", if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
            IslandLyricFont.CURSIVE -> Typeface.create(
                "cursive", if (bold) Typeface.BOLD else Typeface.NORMAL,
            )
            // The app's own bundled faces.
            IslandLyricFont.SF_PRO -> runCatching {
                ResourcesCompat.getFont(
                    context,
                    if (bold) R.font.sf_pro_display_bold else R.font.sf_pro_display_regular,
                )
            }.getOrNull() ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            IslandLyricFont.CORMORANT -> runCatching {
                ResourcesCompat.getFont(
                    context,
                    if (bold) {
                        R.font.cormorant_garamond_bold
                    } else {
                        R.font.cormorant_garamond_regular
                    },
                )
            }.getOrNull() ?: Typeface.SERIF
            IslandLyricFont.IMPORTED ->
                IslandImportedFont.selectedTypeface(context)
                    ?.let { imported ->
                        if (bold) Typeface.create(imported, Typeface.BOLD) else imported
                    }
                    ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

    private fun dp(value: Float): Int =
        (value * context.resources.displayMetrics.density).roundToInt()

    private fun screenWidthPx(): Int = context.resources.displayMetrics.widthPixels

    private fun screenWidthDp(): Float =
        screenWidthPx() / context.resources.displayMetrics.density

    /** The capsule's automatic resting geometry: where the camera is, how tall the status bar is,
     * and the capsule size that covers the cutout while staying on the status bar's line. */
    private data class AutoGeometry(
        val centerXPx: Int,
        val topPx: Int,
        val capsuleWidthDp: Float,
        val capsuleHeightDp: Float,
        val statusBarHeightPx: Int,
        /** Bottom of the shade's touchable status bar region, in px. */
        val shadeTouchBottomPx: Int,
        /** Bottom of the camera cutout rect, in px; 0 with no cutout. */
        val cutoutBottomPx: Int,
    )

    /** A framework dimen in px, or [fallbackPx] when the OEM has none. */
    private fun androidDimenPx(name: String, fallbackPx: Int = 0): Int {
        val resId = context.resources.getIdentifier(name, "dimen", "android")
        if (resId == 0) return fallbackPx
        return runCatching {
            context.resources.getDimensionPixelSize(resId)
        }.getOrDefault(fallbackPx)
    }

    private fun autoGeometry(): AutoGeometry =
        autoGeometryCache ?: readAutoGeometry().also { autoGeometryCache = it }

    /** Geometry from the display itself: cutout rects and status bar inset. */
    private fun readAutoGeometry(): AutoGeometry {
        var statusBarPx = 0
        var cutouts: List<Rect> = emptyList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val insets = windowManager.maximumWindowMetrics.windowInsets
                statusBarPx = insets.getInsets(WindowInsets.Type.statusBars()).top
                cutouts = insets.displayCutout?.boundingRects
                    ?.filter { it.width() > 0 && it.height() > 0 }
                    .orEmpty()
            }
        }
        if (statusBarPx <= 0) statusBarPx = androidDimenPx("status_bar_height")
        if (statusBarPx <= 0) statusBarPx = dp(24f)
        return geometryFrom(statusBarPx, cutouts)
    }

    private fun geometryFrom(statusBarPx: Int, cutouts: List<Rect>): AutoGeometry {
        val density = context.resources.displayMetrics.density
        val statusBarDp = statusBarPx / density
        // Only a cutout on the status bar's own line anchors the capsule;
        // a side or bottom cutout is not the camera the pill wraps. With
        // several rects, the one nearest the screen centre is the camera.
        val screenCentreX = screenWidthPx() / 2
        val camera = cutouts
            .filter { it.top <= statusBarPx + dp(8f) }
            .minByOrNull { abs(it.centerX() - screenCentreX) + it.top }
        val cutoutWidthDp = camera?.let { it.width() / density } ?: 0f
        // A punch-hole bounding rect commonly runs from the top edge to the hole's bottom, so its
        // height is not the hole's diameter and its centre sits above the lens.
        val cameraDiameterDp = camera?.let {
            minOf(it.width(), it.height()) / density
        } ?: 0f
        val cameraCentreYPx = camera?.let {
            if (it.top <= dp(2f) && it.height() > it.width()) {
                it.bottom - it.width() / 2
            } else {
                it.centerY()
            }
        }
        // Slim around the camera: just tall enough to wrap the lens and
        // hold the cover, never the status bar's full height and never
        // fattened to buy a touchable strip.
        val heightDp = maxOf(cameraDiameterDp + 8f, minOf(statusBarDp - 6f, 32f))
            .coerceIn(30f, 36f)
        // Room for the cover on one side of the camera and the waveform on
        // the other, and no wider: the clock and status icons keep theirs.
        val widthDp = if (camera != null) {
            (cutoutWidthDp + 116f).coerceIn(144f, 208f)
        } else {
            176f
        }
        val heightPx = dp(heightDp)
        val topPx = if (cameraCentreYPx != null) {
            (cameraCentreYPx - heightPx / 2).coerceAtLeast(0)
        } else {
            ((statusBarPx - heightPx) / 2).coerceAtLeast(0)
        }
        return AutoGeometry(
            centerXPx = camera?.centerX() ?: screenCentreX,
            topPx = topPx,
            capsuleWidthDp = widthDp,
            capsuleHeightDp = heightDp,
            statusBarHeightPx = statusBarPx,
            shadeTouchBottomPx = maxOf(
                statusBarPx,
                androidDimenPx("status_bar_height"),
            ),
            cutoutBottomPx = camera?.bottom ?: 0,
        )
    }

    /** Capsule size in dp: the automatic size, shaped by preset and the listener's size choice, but
     * never so wide that it covers the clock or the status icons, and never much taller than the
     * status bar line it rests on. */
    private fun capsuleSizeDp(settings: DynamicIslandSettings): Pair<Float, Float> {
        val auto = autoGeometry()
        val presetFactor = when (settings.preset) {
            DynamicIslandPreset.PILL -> 1f
            DynamicIslandPreset.LYRICS -> 1.35f
            DynamicIslandPreset.COMPACT -> 0.62f
        }
        val maxWidth = if (settings.position == DynamicIslandPosition.TOP_CENTER) {
            screenWidthDp() - 2f * SIDE_RESERVE_DP
        } else {
            screenWidthDp() - 24f
        }
        val width = (auto.capsuleWidthDp * presetFactor * settings.sizeScale +
            settings.mini.widthAdjustDp)
            .coerceAtMost(maxWidth.coerceAtLeast(120f))
            .coerceAtLeast(72f)
        val density = context.resources.displayMetrics.density
        val maxHeight = maxOf(
            auto.capsuleHeightDp + 4f,
            auto.statusBarHeightPx / density + 4f,
        )
        val height = (auto.capsuleHeightDp * settings.sizeScale +
            settings.mini.heightAdjustDp)
            .coerceIn(20f, maxHeight + settings.mini.heightAdjustDp.coerceAtLeast(0f))
        return width to height
    }

    /** The open card spans the screen, edge to edge but for a slim margin, the way a built-in
     * island expands. The cap only keeps a tablet or a desktop window from stretching one song
     * across the whole display. */
    private fun expandedWidthDp(settings: DynamicIslandSettings): Float =
        (minOf(screenWidthDp() - 16f, 560f) + settings.expanded.widthAdjustDp)
            .coerceIn(240f, screenWidthDp() - 8f)

    /** Measured height of the open card in px, for the morph's end point. */
    private fun expandedHeightPx(settings: DynamicIslandSettings): Int {
        cachedExpandedHeightPx?.let { return it }
        val box = expandedBox ?: return dp(280f)
        val widthPx = dp(expandedWidthDp(settings))
        box.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        return (box.measuredHeight + dp(settings.expanded.heightAdjustDp))
            .coerceAtLeast(dp(120f)).also {
            cachedExpandedHeightPx = it
        }
    }

    // ---- View construction ------------------------------------------------

    private fun rebuild() {
        val settings = DynamicIslandPreferences.settings.value
        lastBuiltSettings = settings
        // A rebuild follows a configuration or appearance change, either
        // of which can move the cutout or the status bar.
        autoGeometryCache = null
        val palette = palette(settings.expanded)
        val wasAdded = windowAdded
        if (wasAdded) removeWindows()

        cachedExpandedHeightPx = null
        morphGeometryCache = null
        capsuleBox = buildCapsule(settings)
        expandedBox = buildExpanded(settings, palette)
        // Both content boxes carry their exact resting size for the whole morph.
        val geometry = morphGeometry(settings)
        val island = FrameLayout(context).apply {
            background = islandBackground
            clipChildren = true
            clipToPadding = true
            clipToOutline = true
            outlineProvider = islandOutlineProvider
            elevation = dp(10f).toFloat()
            addView(
                capsuleBox,
                FrameLayout.LayoutParams(
                    geometry.capsuleWidthPx,
                    geometry.capsuleHeightPx,
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL,
                ),
            )
            addView(
                expandedBox,
                FrameLayout.LayoutParams(
                    geometry.expandedWidthPx,
                    geometry.expandedContentHeightPx,
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL,
                ),
            )
        }
        islandBox = island
        // The island itself is the window: it draws and it is touched.
        // Its controls are not clickable, so every gesture lands here and
        // is forwarded to the drawn controls by position.
        island.isClickable = true
        island.contentDescription = context.getString(R.string.dynamic_island_expand)
        attachTouch(island)
        attachAccessibility(island)
        windowRoot = island
        // The probe's insets are the second source of automatic
        // calibration: if the window reports a cutout or status bar the
        // display metrics did not, the capsule re-seats itself on them.
        val probe = View(context)
        probe.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val statusBarPx = insets.getInsets(WindowInsets.Type.statusBars()).top
                val cutouts = insets.displayCutout?.boundingRects
                    ?.filter { it.width() > 0 && it.height() > 0 }
                    .orEmpty()
                if (statusBarPx > 0 || cutouts.isNotEmpty()) {
                    val measured = geometryFrom(
                        if (statusBarPx > 0) statusBarPx else autoGeometry().statusBarHeightPx,
                        cutouts,
                    )
                    if (measured != autoGeometryCache) {
                        autoGeometryCache = measured
                        applyProgress()
                    }
                }
            }
            insets
        }
        probeView = probe
        // Force the next refresh to repaint text, cover and glyph.
        lastTitle = ""
        lastHeaderTitle = ""
        lastSubtitle = ""
        lastLyric = ""
        lastLyricKey = ""
        lastNextLyric = ""
        lastPlaying = null
        lastPaintedCoverBitmap = null
        lastElapsedText = null
        lastRemainingText = null
        lastAppliedIsland = null
        lastAppliedExpanded = null
        if (coverBitmap != null && coverForMediaId != lastMediaId) {
            setCoverTransitionBlur(true)
        }
        applyProgress()
        if (wasAdded) addWindows()
    }

    /** The capsule: cover left of the camera, waveform coloured from the cover right of it, and the
     * camera's own black between them. The Lyrics preset gives the middle to the line being sung
     * instead, and Compact narrows the whole capsule. */
    private fun buildCapsule(settings: DynamicIslandSettings): LinearLayout {
        val style = settings.mini
        val palette = palette(style)
        val scale = settings.sizeScale
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f * scale), dp(3f * scale), dp(10f * scale), dp(3f * scale))
        }
        if (style.showArtwork) {
            coverView = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                val coverDp = minOf(
                    24f * scale,
                    (autoGeometry().capsuleHeightDp + style.heightAdjustDp - 6f)
                        .coerceAtLeast(14f),
                )
                layoutParams = LinearLayout.LayoutParams(dp(coverDp), dp(coverDp))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(8f * scale).toFloat()
                    setColor(COVER_PLACEHOLDER)
                }
                clipToOutline = true
                outlineProvider = roundedOutline(dp(8f * scale).toFloat())
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            row.addView(coverView)
        } else {
            coverView = null
        }
        // Exactly one line in the pill: the lyric when the mini style (or
        // the Lyrics preset) asks for it, otherwise the title.
        val showText = style.showLyric || style.showTitle ||
            settings.preset == DynamicIslandPreset.LYRICS
        if (showText) {
            capsuleTitleView = TextView(context).apply {
                setTextColor(palette.onBackground)
                textSize = style.lyricFontSizeSp * scale
                typeface = lyricTypeface(style, bold = true)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                ).apply {
                    marginStart = dp(8f * scale)
                    marginEnd = dp(8f * scale)
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            row.addView(capsuleTitleView)
        } else {
            capsuleTitleView = null
            row.addView(
                View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        1f,
                    )
                },
            )
        }
        if (style.showWaveform) {
            waveformView = WaveformView(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36f * scale), dp(20f * scale))
                barColor = artworkColor
                this.style = style.waveformStyle
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            row.addView(waveformView)
        } else {
            waveformView = null
        }
        return row
    }

    /** The card the capsule opens into: cover, title and artist with the close mark; the running
     * synced lyric; the seek bar with its times; and previous, play or pause, and next. */
    private fun buildExpanded(
        settings: DynamicIslandSettings,
        palette: IslandPalette,
    ): LinearLayout {
        val style = settings.expanded
        val scale = settings.sizeScale
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // Shifted down a touch from the capsule's line so the artwork,
            // title and artist clear the camera cutout the pill wraps.
            setPadding(dp(18f * scale), dp(22f * scale), dp(18f * scale), dp(16f * scale))
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (style.showArtwork) {
            headerCover = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(dp(56f * scale), dp(56f * scale))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(12f * scale).toFloat()
                    setColor(COVER_PLACEHOLDER)
                }
                clipToOutline = true
                outlineProvider = roundedOutline(dp(12f * scale).toFloat())
                contentDescription = context.getString(R.string.dynamic_island_open_app)
                isClickable = false
                isFocusable = false
            }
            header.addView(headerCover)
        } else {
            headerCover = null
        }
        val headerTexts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { if (style.showArtwork) marginStart = dp(12f * scale) }
        }
        headerTitle = if (style.showTitle) {
            TextView(context).apply {
                setTextColor(palette.onBackground)
                textSize = 17f * scale
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }.also { headerTexts.addView(it) }
        } else {
            null
        }
        headerArtist = if (style.showArtist) {
            TextView(context).apply {
                setTextColor(palette.muted)
                textSize = 13f * scale
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }.also { headerTexts.addView(it) }
        } else {
            null
        }
        header.addView(headerTexts)
        if (style.showWaveform) {
            expandedWaveformView = WaveformView(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(40f * scale), dp(22f * scale))
                    .apply { marginStart = dp(6f * scale) }
                barColor = artworkColor
                this.style = style.waveformStyle
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            header.addView(expandedWaveformView)
        } else {
            expandedWaveformView = null
        }
        // The floating lyrics door on the expanded card: one tap
        // switches the bubble on or off, beside the close mark. The
        // island itself is otherwise untouched.
        floatingButton = transportButton(
            R.drawable.ic_floating_lyrics, palette, 34f * scale,
        ).apply {
            contentDescription = context.getString(R.string.floating_lyrics)
            layoutParams = LinearLayout.LayoutParams(dp(34f * scale), dp(34f * scale))
                .apply { marginStart = dp(4f * scale) }
        }
        header.addView(floatingButton)
        closeButton = transportButton(R.drawable.ic_island_close, palette, 34f * scale).apply {
            contentDescription = context.getString(R.string.dynamic_island_collapse)
            layoutParams = LinearLayout.LayoutParams(dp(34f * scale), dp(34f * scale))
                .apply { marginStart = dp(4f * scale) }
        }
        header.addView(closeButton)
        box.addView(header)

        if (style.showLyric) {
            // One synced lyric, wrapped over two rows, top and bottom, instead of ending in an
            // ellipsis at the card's edge.
            lyricView = TextView(context).apply {
                setTextColor(palette.onBackground)
                textSize = style.lyricFontSizeSp * scale
                typeface = lyricTypeface(style, bold = true)
                minLines = 2
                maxLines = 2
                ellipsize = null
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                // Exactly two rows at the configured size: the first
                // row's full font box plus one line pitch, which is
                // what the layout measures for two wrapped rows.
                val metrics = paint.fontMetricsInt
                val twoRowsPx = (metrics.bottom - metrics.top) +
                    (metrics.descent - metrics.ascent + metrics.leading)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    twoRowsPx,
                ).apply { topMargin = dp(12f * scale) }
            }
            box.addView(lyricView)
        } else {
            lyricView = null
        }
        nextLyricView = null

        if (style.showProgress) {
            seekView = SeekView(context).apply {
                // Neutral theme ink, never the artwork's colour: a
                // pink cover must not turn the progress pink.
                trackColor = ColorUtils.setAlphaComponent(palette.onBackground, 64)
                progressColor = palette.onBackground
                this.style = style.progressStyle
                contentDescription = context.getString(R.string.dynamic_island_seek)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(24f * scale),
                ).apply { topMargin = dp(8f * scale) }
            }
            box.addView(seekView)

            val times = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            elapsedView = TextView(context).apply {
                setTextColor(palette.muted)
                textSize = 11f * scale
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            remainingView = TextView(context).apply {
                setTextColor(palette.muted)
                textSize = 11f * scale
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            times.addView(elapsedView)
            times.addView(remainingView)
            box.addView(times)
        } else {
            seekView = null
            elapsedView = null
            remainingView = null
        }

        if (style.showTransport) {
            val transport = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(4f * scale) }
            }
            previousButton = transportButton(R.drawable.ic_widget_previous, palette, 44f * scale)
                .apply { contentDescription = context.getString(R.string.dynamic_island_previous) }
            transport.addView(previousButton)
            bigPlayPauseButton = transportButton(R.drawable.ic_widget_pause, palette, 52f * scale)
                .apply { contentDescription = context.getString(R.string.pause) }
            transport.addView(bigPlayPauseButton)
            nextButton = transportButton(R.drawable.ic_widget_next, palette, 44f * scale)
                .apply { contentDescription = context.getString(R.string.dynamic_island_next) }
            transport.addView(nextButton)
            box.addView(transport)
        } else {
            previousButton = null
            bigPlayPauseButton = null
            nextButton = null
        }
        return box
    }

    private fun transportButton(iconRes: Int, palette: IslandPalette, sizeDp: Float): ImageButton =
        ImageButton(context).apply {
            setImageResource(iconRes)
            setColorFilter(palette.onBackground)
            background = null
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(sizeDp * 0.22f)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            // Drawn here, touched through the touch window.
            isClickable = false
            isFocusable = false
        }

    private fun roundedOutline(radiusPx: Float) = object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
        }
    }

    // ---- Morph geometry ---------------------------------------------------

    /** The morph's two resting states, computed once and reused on every frame: bounds, corner
     * radii, palettes, gradient and opacities for the capsule and for the card. */
    private class MorphGeometry(
        val settings: DynamicIslandSettings,
        val auto: AutoGeometry,
        val artworkPalette: List<Int>,
        val expandedBox: LinearLayout?,
        val cachedHeightPx: Int?,
        val screenWidthPx: Int,
        val screenHeightPx: Int,
        val density: Float,
        val capsuleWidthPx: Int,
        val capsuleHeightPx: Int,
        val expandedWidthPx: Int,
        val expandedHeightPx: Int,
        val expandedContentHeightPx: Int,
        val capsuleLeft: Int,
        val capsuleTop: Int,
        val expandedLeft: Int,
        val expandedTop: Int,
        val bottom: Boolean,
        val miniPalette: IslandPalette,
        val expandedPalette: IslandPalette,
        val gradientColors: IntArray,
        val miniGlass: Float,
        val expandedGlass: Float,
        val miniOpacity: Float,
        val expandedOpacity: Float,
        val miniCornerRadii: FloatArray,
        val expandedCornerRadii: FloatArray,
    )

    private fun morphGeometry(settings: DynamicIslandSettings): MorphGeometry {
        val auto = autoGeometry()
        val metrics = context.resources.displayMetrics
        morphGeometryCache?.let { cached ->
            if (cached.settings === settings &&
                cached.auto === auto &&
                cached.artworkPalette === artworkPalette &&
                cached.expandedBox === expandedBox &&
                cached.cachedHeightPx == cachedExpandedHeightPx &&
                cached.screenWidthPx == metrics.widthPixels &&
                cached.screenHeightPx == metrics.heightPixels &&
                cached.density == metrics.density
            ) {
                return cached
            }
        }
        val (capsuleWidthDp, capsuleHeightDp) = capsuleSizeDp(settings)
        val capsuleWidthPx = dp(capsuleWidthDp)
        val capsuleHeightPx = dp(capsuleHeightDp)
        val expandedWidthPx = dp(expandedWidthDp(settings))
        val expandedHeightPx = expandedHeightPx(settings)
        val expandedContentHeightPx =
            (expandedHeightPx - dp(settings.expanded.heightAdjustDp)).coerceAtLeast(1)
        val screenWidthPx = metrics.widthPixels
        val bottom = settings.position == DynamicIslandPosition.BOTTOM_CENTER

        // The capsule anchors on the camera, corrected by the manual offset; the full-width card
        // anchors on the screen itself, so opening never leaves it clipped against one edge by a
        // cutout that sits off centre.
        fun restingLeft(anchorX: Int, widthPx: Int, minLeft: Int): Int {
            val maxLeft = screenWidthPx - widthPx - minLeft
            return if (maxLeft >= minLeft) {
                (anchorX - widthPx / 2).coerceIn(minLeft, maxLeft)
            } else {
                ((screenWidthPx - widthPx) / 2).coerceAtLeast(0)
            }
        }
        val capsuleAnchorX = when (settings.position) {
            DynamicIslandPosition.TOP_LEFT -> dp(12f) + capsuleWidthPx / 2
            DynamicIslandPosition.TOP_RIGHT ->
                screenWidthPx - dp(12f) - capsuleWidthPx / 2
            DynamicIslandPosition.BOTTOM_CENTER ->
                screenWidthPx / 2 + dp(settings.calibrationOffsetXDp)
            DynamicIslandPosition.TOP_CENTER ->
                auto.centerXPx + dp(settings.calibrationOffsetXDp) +
                    dp(settings.mini.offsetXDp)
        }
        val capsuleLeft = restingLeft(
            capsuleAnchorX,
            capsuleWidthPx,
            if (settings.position == DynamicIslandPosition.TOP_CENTER) {
                dp(SIDE_RESERVE_DP)
            } else {
                dp(8f)
            },
        )
        val expandedLeft = restingLeft(
            screenWidthPx / 2 + dp(settings.expanded.offsetXDp),
            expandedWidthPx,
            dp(8f),
        )

        val capsuleTop: Int
        val expandedTop: Int
        if (bottom) {
            // The legacy bottom position rests at the screen's foot.
            capsuleTop = metrics.heightPixels - capsuleHeightPx -
                dp(settings.calibrationOffsetYDp)
            expandedTop = metrics.heightPixels - expandedHeightPx -
                dp(settings.calibrationOffsetYDp)
        } else {
            // Centred on the camera by the automatic calibration. On the plain overlay the shade
            // owns touches on the status bar line, so the capsule's lower edge keeps a small strip
            // below that line: enough to tap, drag and flick.
            val alignedTop = auto.topPx +
                (dp(auto.capsuleHeightDp) - capsuleHeightPx) / 2
            val restingTop = if (
                windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            ) {
                val touchStripTop = auto.shadeTouchBottomPx +
                    dp(TOUCH_STRIP_DP) - capsuleHeightPx
                maxOf(alignedTop, touchStripTop)
            } else {
                alignedTop
            }
            capsuleTop = restingTop +
                dp(settings.calibrationOffsetYDp) + dp(settings.mini.offsetYDp)
            // The open card floats just below the status bar, with a small gap under it: growing
            // from the capsule's own camera line left its top edge flush with the screen's top,
            // the clock, wifi and battery standing over the card.
            expandedTop = expandedCardTopPx(
                statusBarPx = auto.statusBarHeightPx,
                shadeTouchBottomPx = auto.shadeTouchBottomPx,
                cutoutBottomPx = auto.cutoutBottomPx,
                gapPx = dp(8f),
                minGapPx = dp(4f),
                offsetPx = dp(settings.expanded.offsetYDp),
            )
        }

        fun stateCornerRadii(
            style: IslandStateStyle,
            autoRadiusPx: Float,
            cutoutTeardrop: Boolean,
        ): FloatArray {
            val radius = if (style.radiusDp >= 0f) {
                dp(style.radiusDp).toFloat()
            } else {
                autoRadiusPx
            }
            return when {
                style.shape == IslandShape.CUTOUT && cutoutTeardrop -> {
                    // Teardrop: nearly square top corners hugging the
                    // cutout, fully round below.
                    val topRadius = minOf(dp(6f).toFloat(), radius)
                    floatArrayOf(
                        topRadius, topRadius, topRadius, topRadius,
                        radius, radius, radius, radius,
                    )
                }
                style.shape == IslandShape.ROUNDED -> {
                    val rounded = minOf(radius, dp(18f).toFloat())
                    FloatArray(8) { rounded }
                }
                else -> FloatArray(8) { radius }
            }
        }

        return MorphGeometry(
            settings = settings,
            auto = auto,
            artworkPalette = artworkPalette,
            expandedBox = expandedBox,
            cachedHeightPx = cachedExpandedHeightPx,
            screenWidthPx = metrics.widthPixels,
            screenHeightPx = metrics.heightPixels,
            density = metrics.density,
            capsuleWidthPx = capsuleWidthPx,
            capsuleHeightPx = capsuleHeightPx,
            expandedWidthPx = expandedWidthPx,
            expandedHeightPx = expandedHeightPx,
            expandedContentHeightPx = expandedContentHeightPx,
            capsuleLeft = capsuleLeft,
            capsuleTop = capsuleTop.coerceAtLeast(0),
            expandedLeft = expandedLeft,
            expandedTop = expandedTop.coerceAtLeast(0),
            bottom = bottom,
            miniPalette = palette(settings.mini),
            expandedPalette = palette(settings.expanded),
            gradientColors =
                settings.expanded.gradientColors(artworkPalette).toIntArray(),
            miniGlass = if (settings.mini.liquidGlass) 1f else 0f,
            expandedGlass = if (settings.expanded.liquidGlass) 1f else 0f,
            miniOpacity = settings.mini.opacity,
            expandedOpacity = settings.expanded.opacity,
            // The capsule radius comes from the capsule's own resting height.
            miniCornerRadii = stateCornerRadii(
                settings.mini, capsuleHeightPx / 2f, cutoutTeardrop = true,
            ),
            expandedCornerRadii = stateCornerRadii(
                settings.expanded,
                dp(30f * settings.sizeScale).toFloat(),
                cutoutTeardrop = false,
            ),
        ).also { morphGeometryCache = it }
    }

    /** Smoothstep: zero velocity at both ends, one continuous curve. */
    private fun smoothstep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** Places the island for the current [progress] and moves the one window to stay exactly over
     * it. */
    private fun applyProgress() {
        val settings = DynamicIslandPreferences.settings.value
        val island = islandBox ?: return
        val geometry = morphGeometry(settings)
        val foreground = DynamicIslandController.appForeground.value
        if (progress == lastAppliedProgress &&
            geometry === lastAppliedGeometry &&
            island === lastAppliedIsland &&
            expanded == lastAppliedExpanded &&
            windowAdded == lastAppliedWindowAdded &&
            shadeHidden == lastAppliedShadeHidden &&
            idleHidden == lastAppliedIdleHidden &&
            foreground == lastAppliedForeground
        ) {
            return
        }

        // Content boxes keep their exact resting size; only a changed
        // geometry (a probe re-seat, say) ever rewrites these.
        capsuleBox?.let { box ->
            val params = box.layoutParams as? FrameLayout.LayoutParams
            if (params != null &&
                (params.width != geometry.capsuleWidthPx ||
                    params.height != geometry.capsuleHeightPx)
            ) {
                params.width = geometry.capsuleWidthPx
                params.height = geometry.capsuleHeightPx
                box.layoutParams = params
            }
        }
        expandedBox?.let { box ->
            val params = box.layoutParams as? FrameLayout.LayoutParams
            if (params != null &&
                (params.width != geometry.expandedWidthPx ||
                    params.height != geometry.expandedContentHeightPx)
            ) {
                params.width = geometry.expandedWidthPx
                params.height = geometry.expandedContentHeightPx
                box.layoutParams = params
            }
        }

        // Geometry follows the spring past either end; alpha, colour
        // and radii saturate at the resting states.
        val p = progress.coerceIn(-0.08f, 1.08f)
        val q = progress.coerceIn(0f, 1f)
        val widthPx = lerp(
            geometry.capsuleWidthPx.toFloat(), geometry.expandedWidthPx.toFloat(), p,
        ).roundToInt().coerceAtLeast(1)
        val heightPx = lerp(
            geometry.capsuleHeightPx.toFloat(), geometry.expandedHeightPx.toFloat(), p,
        ).roundToInt().coerceAtLeast(1)
        val centreX = lerp(
            geometry.capsuleLeft + geometry.capsuleWidthPx / 2f,
            geometry.expandedLeft + geometry.expandedWidthPx / 2f,
            p,
        )
        val left = (centreX - widthPx / 2f).roundToInt()
        val top = if (geometry.bottom) {
            val bottomEdge = lerp(
                (geometry.capsuleTop + geometry.capsuleHeightPx).toFloat(),
                (geometry.expandedTop + geometry.expandedHeightPx).toFloat(),
                p,
            )
            (bottomEdge - heightPx).roundToInt()
        } else {
            lerp(geometry.capsuleTop.toFloat(), geometry.expandedTop.toFloat(), p)
                .roundToInt()
        }.coerceAtLeast(0)

        islandLeft = left
        islandTop = top
        islandWidthPx = widthPx
        islandHeightPx = heightPx

        // The bounds themselves carry the spring, overshoot included,
        // so the island view is never scaled: a scaled root only
        // clipped its own edges against the window surface.
        island.scaleX = 1f
        island.scaleY = 1f

        islandBackground.fillColor = ColorUtils.blendARGB(
            geometry.miniPalette.background, geometry.expandedPalette.background, q,
        )
        // Glass fades in with the state that carries it; the solid
        // AMOLED default is untouched when neither state uses glass.
        val glassFraction = lerp(geometry.miniGlass, geometry.expandedGlass, q)
        islandBackground.glassFraction = glassFraction
        // Aurora gradient on the expanded card only, fading in with the morph; the mini pill stays
        // solid AMOLED black (its default preset) with no gradient weight at all.
        islandBackground.gradientColors = geometry.gradientColors
        islandBackground.gradientIntensity = settings.expanded.gradientIntensity
        islandBackground.gradientDirection = settings.expanded.gradientDirection
        islandBackground.gradientWeight = q
        islandBackground.auroraReferenceWidthPx = geometry.expandedWidthPx.toFloat()
        islandBackground.auroraReferenceHeightPx = geometry.expandedHeightPx.toFloat()
        // Opacity floor under glass, so the opacity slider can soften
        // the pill but never make the glass broken-transparent.
        island.alpha = maxOf(
            lerp(geometry.miniOpacity, geometry.expandedOpacity, q),
            GLASS_ALPHA_FLOOR * glassFraction,
        )
        var outlineRadius = 0f
        for (index in 0 until 8) {
            val radius = lerp(
                geometry.miniCornerRadii[index], geometry.expandedCornerRadii[index], q,
            )
            morphCornerRadii[index] = radius
            if (radius > outlineRadius) outlineRadius = radius
        }
        islandBackground.cornerRadii = morphCornerRadii
        islandBackground.density = geometry.density
        // The plain rim the solid card always had; glass draws its own
        // brighter rim inside the drawable.
        islandBackground.rimAlpha = if (glassFraction > 0.02f) {
            0
        } else {
            (38 * q).roundToInt()
        }
        morphOutlineRadiusPx = outlineRadius

        // Content crossfade on the same curve, sequential rather than overlapping so the capsule's
        // cover and waveform never ghost over the card's header: the capsule fades as the surface
        // starts to grow, the card fades in as the growing bounds reveal it.
        val capsuleFade = smoothstep(q / 0.26f)
        capsuleBox?.apply {
            alpha = 1f - capsuleFade
            visibility = if (alpha > 0.001f) View.VISIBLE else View.GONE
            val scale = 1f - 0.05f * capsuleFade
            scaleX = scale
            scaleY = scale
            pivotX = geometry.capsuleWidthPx / 2f
            pivotY = geometry.capsuleHeightPx / 2f
            translationX =
                (geometry.capsuleLeft - left -
                    (widthPx - geometry.capsuleWidthPx) / 2).toFloat()
            translationY = (geometry.capsuleTop - top).toFloat()
        }
        val expandedFade = smoothstep((q - 0.14f) / 0.54f)
        expandedBox?.apply {
            alpha = expandedFade
            visibility = if (alpha > 0.001f) View.VISIBLE else View.GONE
            val scale = 0.95f + 0.05f * expandedFade
            scaleX = scale
            scaleY = scale
            pivotX = geometry.expandedWidthPx / 2f
            pivotY = 0f
            translationX =
                (geometry.expandedLeft - left -
                    (widthPx - geometry.expandedWidthPx) / 2).toFloat()
            translationY = (geometry.expandedTop - top).toFloat()
        }
        if (expanded != lastAppliedExpanded) {
            island.contentDescription = context.getString(
                if (expanded) {
                    R.string.dynamic_island_collapse
                } else {
                    R.string.dynamic_island_expand
                },
            )
        }

        val boundsChanged = widthPx != lastAppliedWidthPx ||
            heightPx != lastAppliedHeightPx
        syncIslandWindow()
        // A size change already invalidates the outline, and the
        // provider reads the radius set above; only a radius change
        // at unchanged bounds needs the explicit invalidation the old
        // code paid for on every frame.
        if (!boundsChanged &&
            abs(outlineRadius - lastAppliedOutlineRadiusPx) > 0.5f
        ) {
            island.invalidateOutline()
        }

        lastAppliedProgress = progress
        lastAppliedGeometry = geometry
        lastAppliedIsland = island
        lastAppliedExpanded = expanded
        lastAppliedWindowAdded = windowAdded
        lastAppliedShadeHidden = shadeHidden
        lastAppliedIdleHidden = idleHidden
        lastAppliedForeground = foreground
        lastAppliedWidthPx = widthPx
        lastAppliedHeightPx = heightPx
        lastAppliedOutlineRadiusPx = outlineRadius
        syncAurora(settings)
    }

    /** The expanded aurora's slow drift. It runs only while the card is actually open on screen —
     * never under the mini pill, never while the shade, the app, or the idle hide has the island
     * off screen — and Reduce animation. */
    private fun syncAurora(settings: DynamicIslandSettings) {
        // Cached: this runs on every morph frame, and reading the
        // system setting each time was main-thread work for nothing.
        val systemScale = animatorScale()
        val shouldRun = windowAdded &&
            progress > 0.02f &&
            !shadeHidden &&
            !idleHidden &&
            !DynamicIslandController.appForeground.value &&
            settings.expanded.gradientPreset != IslandGradientPreset.NONE &&
            settings.expanded.gradientIntensity > 0.01f &&
            !settings.reduceAnimation &&
            systemScale > 0f
        if (!shouldRun) {
            stopAurora()
            return
        }
        if (auroraAnimator != null) return
        auroraAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = AURORA_DRIFT_MS
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { animation ->
                // Draw-phase only: the phase setter invalidates the
                // background drawable; no layout, no child redraws.
                islandBackground.gradientPhase = animation.animatedValue as Float
            }
            start()
        }
    }

    /** Stops the aurora drift and rests it at its still phase. */
    private fun stopAurora() {
        auroraAnimator?.cancel()
        auroraAnimator = null
        islandBackground.gradientPhase = 0f
    }

    private fun lerp(from: Float, to: Float, fraction: Float): Float =
        from + (to - from) * fraction

    /** Springs the island open or shut, honouring the animation settings. Opening, folding, a tap
     * outside, the close mark, a notification fold and a drag release all come through here, so
     * every path travels the same curve. */
    private fun animateTo(target: Float, initialVelocity: Float? = null) {
        val generation = ++animationGeneration
        handler.removeCallbacksAndMessages(settleToken)
        Choreographer.getInstance().removeFrameCallback(morphFrameCallback)
        Choreographer.getInstance().removeFrameCallback(dragApplyCallback)
        dragApplyPending = false
        expanded = target > 0.5f
        val settings = DynamicIslandPreferences.settings.value
        // Cached for half a second, so this is a field read on the
        // tap path; forcing it re-queried the system settings
        // provider synchronously before the first frame.
        val systemScale = animatorScale()
        if (settings.reduceAnimation || systemScale == 0f) {
            morphRunning = false
            progress = target
            progressVelocity = 0f
            setMorphLayers(false)
            applyProgress()
            refresh()
            return
        }
        // The spring belongs to the state being entered: opening uses the expanded card's duration
        // and elasticity, folding the pill's.
        val targetStyle = if (target > 0.5f) settings.expanded else settings.mini
        if (initialVelocity != null) {
            progressVelocity = initialVelocity.coerceIn(
                -MORPH_MAX_VELOCITY, MORPH_MAX_VELOCITY,
            )
        }
        val durationSec = (targetStyle.animationDurationMs * systemScale / 1000f)
            .coerceAtLeast(0.05f)
        morphOmega = (MORPH_OMEGA_FACTOR / durationSec).coerceAtMost(160f)
        morphZeta = 1f - 0.30f * targetStyle.animationElasticity.coerceIn(0f, 1f)
        morphTarget = target
        if (abs(progress - target) <= MORPH_SETTLE_EPSILON &&
            abs(progressVelocity) <= MORPH_SETTLE_VELOCITY
        ) {
            morphRunning = false
            progress = target
            progressVelocity = 0f
            setMorphLayers(false)
            applyProgress()
            refresh()
            return
        }
        morphRunning = true
        lastMorphFrameNanos = 0L
        morphStartNanos = System.nanoTime()
        setMorphLayers(true)
        Choreographer.getInstance().postFrameCallback(morphFrameCallback)
        handler.postAtTime(
            { if (morphRunning) settleMorph(generation) },
            settleToken,
            android.os.SystemClock.uptimeMillis() +
                (durationSec * 2200f).toLong().coerceAtLeast(400L) +
                SETTLE_WATCHDOG_MS,
        )
        // No refresh here: the card is already painted, and the
        // settle refreshes once the spring lands. Refreshing now
        // repainted the karaoke, re-ran the neighbour prefetch and
        // delayed the first frame the tap was waiting for.
    }

    /** Snaps a finished spring to its exact target, once. */
    private fun settleMorph(generation: Int) {
        if (generation != animationGeneration) return
        morphRunning = false
        Choreographer.getInstance().removeFrameCallback(morphFrameCallback)
        handler.removeCallbacksAndMessages(settleToken)
        progress = morphTarget
        progressVelocity = 0f
        setMorphLayers(false)
        applyProgress()
        // The refresh the morph deferred: karaoke, seek bar and
        // neighbour prefetch catch up in the settle frame, and the
        // poll returns to frame rate from here.
        refresh()
    }

    /** Borrows hardware layers for the two content boxes while the morph or a drag moves them. */
    private fun setMorphLayers(active: Boolean) {
        if (active == morphLayersActive) return
        morphLayersActive = active
        val type = if (active) {
            View.LAYER_TYPE_HARDWARE
        } else {
            View.LAYER_TYPE_NONE
        }
        capsuleBox?.setLayerType(type, null)
        expandedBox?.setLayerType(type, null)
    }

    /** One spring step per display frame, integrated with RK4 in substeps so the curve is the same
     * at 60 and 120 hertz and a long frame cannot destabilise it. */
    private fun onMorphFrame(frameTimeNanos: Long) {
        if (!morphRunning || destroyed) return
        val generation = animationGeneration
        val dtSec = if (lastMorphFrameNanos == 0L) {
            ((frameTimeNanos - morphStartNanos) / 1_000_000_000f)
                .coerceIn(0.001f, 0.034f)
        } else {
            ((frameTimeNanos - lastMorphFrameNanos) / 1_000_000_000f)
                .coerceIn(0.001f, 0.034f)
        }
        lastMorphFrameNanos = frameTimeNanos
        val omega = morphOmega
        val zeta = morphZeta
        val target = morphTarget
        fun acceleration(x: Float, v: Float): Float =
            omega * omega * (target - x) - 2f * zeta * omega * v
        var x = progress
        var v = progressVelocity
        val steps = (dtSec / 0.008f).toInt().coerceIn(1, 8) + 1
        val h = dtSec / steps
        repeat(steps) {
            val k1x = v
            val k1v = acceleration(x, v)
            val k2x = v + h / 2f * k1v
            val k2v = acceleration(x + h / 2f * k1x, v + h / 2f * k1v)
            val k3x = v + h / 2f * k2v
            val k3v = acceleration(x + h / 2f * k2x, v + h / 2f * k2v)
            val k4x = v + h * k3v
            val k4v = acceleration(x + h * k3x, v + h * k3v)
            x += h / 6f * (k1x + 2f * k2x + 2f * k3x + k4x)
            v += h / 6f * (k1v + 2f * k2v + 2f * k3v + k4v)
        }
        progress = x
        progressVelocity = v.coerceIn(-12f, 12f)
        if (abs(progress - target) <= MORPH_SETTLE_EPSILON &&
            abs(progressVelocity) <= MORPH_SETTLE_VELOCITY
        ) {
            settleMorph(generation)
            return
        }
        applyProgress()
        if (morphRunning && generation == animationGeneration && !destroyed) {
            Choreographer.getInstance().postFrameCallback(morphFrameCallback)
        }
    }

    // ---- Windows ----------------------------------------------------------

    /** Lays the window out into the display cutout, so the capsule can rest whole on the camera
     * line: ALWAYS on Android 11 and later, SHORT_EDGES on Android 9 and 10, nothing before that. */
    private fun WindowManager.LayoutParams.applyCutoutMode() {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ->
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    /** The one island window's parameters: exactly the island's current bounds on the camera line,
     * drawing and touchable in the same view. */
    private fun islandWindowParams(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            islandWidthPx.coerceAtLeast(1),
            islandHeightPx.coerceAtLeast(1),
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_ATTACHED_IN_DECOR or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = islandLeft
            y = islandTop
            title = "LilyBloom island"
            applyCutoutMode()
        }

    /**
     * The 1x1 probe window: touch-through, only there so the system
     * reports the cutout and status bar insets to its listener.
     */
    private fun probeWindowParams(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            1,
            1,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            title = "LilyBloom island probe"
            applyCutoutMode()
        }

    private fun addWindows() {
        if (windowAdded || destroyed) return
        // Re-check at the window itself, not only in the controller's sync: the grant can be
        // revoked, or still be propagating, between that check and this add.
        if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY &&
            !DynamicIslandHost.canDrawSystemOverlay(context)
        ) {
            return
        }
        try {
            val root = windowRoot ?: run { rebuild(); windowRoot } ?: return
            // The probe first, so its insets can re-seat the capsule
            // before the island is seen; a refused probe only loses
            // that second calibration source, never the island.
            probeView?.let { probe ->
                probeAdded = runCatching {
                    windowManager.addView(probe, probeWindowParams())
                }.isSuccess
            }
            val params = islandWindowParams()
            windowParams = params
            windowAdded = runCatching { windowManager.addView(root, params) }.isSuccess
            if (!windowAdded) {
                removeWindows()
                return
            }
            applyProgress()
        } catch (_: Exception) {
            // A failed rebuild, a dead window token, a refused add:
            // leave no half-added window behind and let the next poll
            // or ensureStarted try again from a clean state.
            runCatching { removeWindows() }
        }
    }

    private fun removeWindows() {
        runCatching { stopAurora() }
        // Windows leaving mid-morph settle to the target state, so the
        // island never returns drawn at a stale mid-collapse size.
        if (morphRunning) {
            runCatching { cancelAnimation() }
            progress = if (expanded) 1f else 0f
            progressVelocity = 0f
        }
        setMorphLayers(false)
        Choreographer.getInstance().removeFrameCallback(dragApplyCallback)
        dragApplyPending = false
        // The next add must re-apply in full (aurora restart included),
        // even when progress and geometry are unchanged.
        lastAppliedWindowAdded = null
        windowRoot?.let { if (windowAdded) runCatching { windowManager.removeView(it) } }
        windowAdded = false
        probeView?.let { if (probeAdded) runCatching { windowManager.removeView(it) } }
        probeAdded = false
    }

    /**
     * Moves and resizes the one island window to the island's current
     * bounds. This runs on every animation frame of the morph.
     */
    private fun syncIslandWindow() {
        if (!windowAdded) return
        val root = windowRoot ?: return
        val params = windowParams ?: return
        if (params.x == islandLeft && params.y == islandTop &&
            params.width == islandWidthPx && params.height == islandHeightPx
        ) {
            return
        }
        params.x = islandLeft
        params.y = islandTop
        params.width = islandWidthPx
        params.height = islandHeightPx
        runCatching { windowManager.updateViewLayout(root, params) }
    }

    // ---- Touch ------------------------------------------------------------

    /** The island window's accessibility actions: the drawn controls are not clickable, so the
     * window itself offers expand, play or pause, previous and next to accessibility services. */
    private fun attachAccessibility(view: View) {
        view.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(
                host: View,
                info: android.view.accessibility.AccessibilityNodeInfo,
            ) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.addAction(
                    android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                        ACTION_TOGGLE_EXPANDED,
                        context.getString(
                            if (expanded) {
                                R.string.dynamic_island_collapse
                            } else {
                                R.string.dynamic_island_expand
                            },
                        ),
                    ),
                )
                info.addAction(
                    android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                        ACTION_PLAY_PAUSE,
                        context.getString(
                            if (lastPlaying == true) R.string.pause else R.string.play,
                        ),
                    ),
                )
                info.addAction(
                    android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                        ACTION_PREVIOUS,
                        context.getString(R.string.dynamic_island_previous),
                    ),
                )
                info.addAction(
                    android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                        ACTION_NEXT,
                        context.getString(R.string.dynamic_island_next),
                    ),
                )
            }

            override fun performAccessibilityAction(
                host: View,
                action: Int,
                args: Bundle?,
            ): Boolean = when (action) {
                ACTION_TOGGLE_EXPANDED -> {
                    animateTo(if (expanded) 0f else 1f)
                    true
                }
                ACTION_PLAY_PAUSE -> {
                    togglePlayPause()
                    true
                }
                ACTION_PREVIOUS -> {
                    controller?.seekToPreviousMediaItem()
                    prepareIfIdle()
                    true
                }
                ACTION_NEXT -> {
                    controller?.seekToNextMediaItem()
                    prepareIfIdle()
                    true
                }
                else -> super.performAccessibilityAction(host, action, args)
            }
        }
    }

    /** Bounds of a drawn control in island coordinates, for tap forwarding. */
    private fun controlBounds(view: View?): RectF? {
        val island = islandBox ?: return null
        val target = view ?: return null
        if (target.width == 0 || target.height == 0) return null
        val islandLoc = IntArray(2)
        val targetLoc = IntArray(2)
        island.getLocationInWindow(islandLoc)
        target.getLocationInWindow(targetLoc)
        val left = (targetLoc[0] - islandLoc[0]).toFloat()
        val top = (targetLoc[1] - islandLoc[1]).toFloat()
        return RectF(left, top, left + target.width, top + target.height)
    }

    private fun seekFractionAt(x: Float): Float? {
        val bounds = controlBounds(seekView) ?: return null
        if (bounds.width() <= 0f) return null
        return ((x - bounds.left) / bounds.width()).coerceIn(0f, 1f)
    }

    /** Gestures, all on the island window itself: a tap opens the capsule; a drag down opens it
     * following the finger and a drag up folds it the same way; a horizontal flick changes track;
     * a tap outside. */
    private fun attachTouch(view: View) {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var downTime = 0L
        var startProgress = 0f
        var dragging = false
        var flicked = false
        var shadePulled = false
        var velocityTracker: VelocityTracker? = null
        var lastDragProgress = 0f
        var lastDragTimeMs = 0L
        var dragStartDy = 0f
        var dragStartProgress = 0f

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> {
                    // Tapped anywhere else: fold back into the pill, never
                    // disappear. The status bar either side of the island
                    // was never covered, so pulling the shade from the
                    // clock or the icons works exactly as it always did.
                    if (expanded || progress > 0.001f) animateTo(0f)
                    true
                }
                MotionEvent.ACTION_DOWN -> {
                    // Touching the island is using it: a paused island
                    // being handled starts its idle clock over.
                    if (idleSinceMs != null) {
                        idleSinceMs = android.os.SystemClock.elapsedRealtime()
                    }
                    // Grabbing the island supersedes the morph; the generation guard keeps its
                    // watchdog from snapping the island under the finger. The spring velocity is
                    // kept, so a quick tap that reverses the morph continues at the speed it
                    cancelAnimation(zeroVelocity = false)
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downTime = event.eventTime
                    startProgress = progress
                    lastDragProgress = progress
                    lastDragTimeMs = event.eventTime
                    dragging = false
                    flicked = false
                    shadePulled = false
                    scrubbing = false
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                    if (expanded && progress > 0.9f) {
                        val seekBounds = controlBounds(seekView)
                        if (seekBounds != null &&
                            seekBounds.contains(event.x, event.y)
                        ) {
                            scrubbing = true
                            scrubFraction = seekFractionAt(event.x) ?: 0f
                            seekView?.fraction = scrubFraction
                            paintTimes(scrubFraction)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(event)
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (scrubbing && abs(dy) <= abs(dx) + touchSlop) {
                        scrubFraction = seekFractionAt(event.x) ?: scrubFraction
                        seekView?.fraction = scrubFraction
                        paintTimes(scrubFraction)
                        return@setOnTouchListener true
                    }
                    if (scrubbing && abs(dy) > dp(28f)) {
                        // A clear vertical pull off the seek bar is a fold,
                        // not a scrub; the seek is abandoned unapplied.
                        scrubbing = false
                        refresh()
                    }
                    if (!flicked && abs(dx) > dp(56f) && abs(dx) > abs(dy) * 1.4f) {
                        flicked = true
                        dragging = false
                        when (DynamicIslandPreferences.settings.value.flickAction) {
                            IslandFlickAction.CHANGE_TRACK -> {
                                if (dx < 0) {
                                    controller?.seekToNextMediaItem()
                                } else {
                                    controller?.seekToPreviousMediaItem()
                                }
                                prepareIfIdle()
                            }
                            IslandFlickAction.EXPAND_COLLAPSE -> {
                                val target = if (expanded) 0f else 1f
                                velocityTracker?.computeCurrentVelocity(1000)
                                val flickSpeed = abs(
                                    velocityTracker?.xVelocity ?: 0f,
                                ) / dp(140f)
                                animateTo(
                                    target,
                                    initialVelocity =
                                        if (target > progress) flickSpeed
                                        else -flickSpeed,
                                )
                            }
                            IslandFlickAction.PLAY_PAUSE -> togglePlayPause()
                            IslandFlickAction.NONE -> Unit
                        }
                        view.performHapticFeedback(
                            android.view.HapticFeedbackConstants.KEYBOARD_TAP,
                        )
                        return@setOnTouchListener true
                    }
                    // A pull well past fully open is a pull on the status bar itself: hand it to
                    // the shade, and step aside until the shade closes.
                    val dragAction = DynamicIslandPreferences.settings.value.dragAction
                    if (!shadePulled && !scrubbing && dy > dp(190f) &&
                        abs(dy) > abs(dx) &&
                        dragAction != IslandDragAction.NONE
                    ) {
                        shadePulled = true
                        dragging = false
                        if (shadeSupported) {
                            hideForShade()
                            openShade()
                        } else {
                            // The plain system overlay cannot open the
                            // shade; a long pull folds the island and the
                            // status bar beside it stays free to pull.
                            animateTo(0f)
                        }
                        return@setOnTouchListener true
                    }
                    if (!dragging && abs(dy) > touchSlop && abs(dy) > abs(dx) &&
                        DynamicIslandPreferences.settings.value.dragAction ==
                        IslandDragAction.EXPAND_COLLAPSE
                    ) {
                        dragging = true
                        setMorphLayers(true)
                        // Anchor at the threshold crossing, so the
                        // touch slop is not added to the morph in one
                        // step: the island follows finger movement
                        // from here, one to one, with no initial jump.
                        dragStartDy = dy
                        dragStartProgress = progress
                        lastDragProgress = progress
                        lastDragTimeMs = event.eventTime
                    }
                    if (dragging) {
                        // The island follows the finger: a full drag of about 140dp carries it
                        // from capsule to card.
                        val next = (dragStartProgress +
                            (dy - dragStartDy) / dp(140f)).coerceIn(0f, 1f)
                        val dtMs = event.eventTime - lastDragTimeMs
                        if (dtMs > 0L) {
                            val fingerVelocity =
                                (next - lastDragProgress) / dtMs * 1000f
                            progressVelocity = (progressVelocity * 0.5f +
                                fingerVelocity * 0.5f)
                                .coerceIn(-MORPH_MAX_VELOCITY, MORPH_MAX_VELOCITY)
                        }
                        lastDragProgress = next
                        lastDragTimeMs = event.eventTime
                        progress = next
                        expanded = progress > 0.5f
                        if (!dragApplyPending) {
                            dragApplyPending = true
                            Choreographer.getInstance()
                                .postFrameCallback(dragApplyCallback)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    velocityTracker?.apply {
                        addMovement(event)
                        computeCurrentVelocity(1000)
                    }
                    val velocityY = velocityTracker?.yVelocity ?: 0f
                    velocityTracker?.recycle()
                    velocityTracker = null
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    val isTap = abs(dx) <= touchSlop && abs(dy) <= touchSlop &&
                        event.eventTime - downTime < 500L
                    // Draw the finger's final position before deciding,
                    // so the spring starts from what is on screen.
                    if (dragApplyPending) {
                        Choreographer.getInstance()
                            .removeFrameCallback(dragApplyCallback)
                        dragApplyPending = false
                        applyProgress()
                    }
                    // A held grab bleeds the spring velocity away; a
                    // quick tap keeps it for the reversal.
                    if (!dragging && event.eventTime - downTime > 180L) {
                        progressVelocity = 0f
                    }
                    when {
                        shadePulled -> Unit
                        scrubbing -> {
                            scrubbing = false
                            if (lastDurationMs > 0L) {
                                controller?.seekTo(
                                    (scrubFraction * lastDurationMs).toLong(),
                                )
                            }
                            // Settle fully open: the grab may have
                            // caught the card mid-morph.
                            animateTo(1f, initialVelocity = 0f)
                        }
                        flicked -> {
                            if (DynamicIslandPreferences.settings.value.flickAction !=
                                IslandFlickAction.EXPAND_COLLAPSE
                            ) {
                                animateTo(if (startProgress > 0.5f) 1f else 0f)
                            }
                        }
                        dragging -> {
                            val target = when {
                                velocityY > dp(420f) -> 1f
                                velocityY < -dp(420f) -> 0f
                                progress > 0.45f -> 1f
                                else -> 0f
                            }
                            // The spring inherits the finger's speed,
                            // so the release has no velocity step.
                            animateTo(
                                target,
                                initialVelocity = velocityY / dp(140f),
                            )
                        }
                        isTap && !expanded && progress <= 0.5f -> performTapAction()
                        isTap -> handleCardTap(event.x, event.y)
                        else -> animateTo(if (expanded) 1f else 0f)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.recycle()
                    velocityTracker = null
                    scrubbing = false
                    animateTo(
                        if (startProgress > 0.5f) 1f else 0f,
                        initialVelocity = 0f,
                    )
                    true
                }
                else -> true
            }
        }
    }

    /** The configured tap action, from the capsule. */
    private fun performTapAction() {
        when (DynamicIslandPreferences.settings.value.tapAction) {
            IslandTapAction.EXPAND_COLLAPSE -> animateTo(1f)
            IslandTapAction.PLAY_PAUSE -> togglePlayPause()
            IslandTapAction.NEXT -> {
                controller?.seekToNextMediaItem()
                prepareIfIdle()
            }
            IslandTapAction.PREVIOUS -> {
                controller?.seekToPreviousMediaItem()
                prepareIfIdle()
            }
            IslandTapAction.OPEN_APP -> openApp()
            IslandTapAction.NONE -> Unit
        }
        // A morph this tap started refreshes at its settle; painting
        // synchronously here only delayed its first frame.
        if (!morphRunning) refresh()
    }

    /** Forwards a tap on the open card to the control drawn under it. */
    private fun handleCardTap(x: Float, y: Float) {
        when {
            controlBounds(floatingButton)?.contains(x, y) == true -> {
                val result = FloatingLyricsController.toggle(context)
                if (result == FloatingToggleResult.NEEDS_PERMISSION) {
                    // The island cannot draw the guide; the app can.
                    FloatingGuideRequest.request()
                    openApp()
                }
            }
            controlBounds(closeButton)?.contains(x, y) == true -> animateTo(0f)
            controlBounds(previousButton)?.contains(x, y) == true -> {
                controller?.seekToPreviousMediaItem()
                prepareIfIdle()
            }
            controlBounds(bigPlayPauseButton)?.contains(x, y) == true -> togglePlayPause()
            controlBounds(nextButton)?.contains(x, y) == true -> {
                controller?.seekToNextMediaItem()
                prepareIfIdle()
            }
            controlBounds(headerCover)?.contains(x, y) == true -> openApp()
            // A tap on the card away from its controls follows the tap
            // action; expand/collapse there means fold back into the pill.
            DynamicIslandPreferences.settings.value.tapAction ==
                IslandTapAction.EXPAND_COLLAPSE -> animateTo(0f)
            else -> performTapAction()
        }
        if (!morphRunning) refresh()
    }

    private fun openApp() {
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
            )
        }
    }

    // ---- Playback state ---------------------------------------------------

    private fun togglePlayPause() {
        val player = controller ?: return
        if (player.playWhenReady) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
            prepareIfIdle()
            player.play()
        }
        refresh()
    }

    private fun prepareIfIdle() {
        val player = controller ?: return
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

    private fun refresh() {
        // Layers are borrowed for motion only; a morph interrupted
        // into a resting state hands them back here.
        if (!morphRunning && (progress <= 0f || progress >= 1f)) {
            setMorphLayers(false)
        }
        val settings = DynamicIslandPreferences.settings.value
        if (!settings.enabled) {
            expanded = false
            progress = 0f
            idleHidden = false
            idleSinceMs = null
            removeWindows()
            return
        }
        val player = controller
        val item = player?.currentMediaItem
        val song = item?.toSong()
        val mediaId = item?.mediaId
        if (mediaId != lastMediaId) {
            // A different track chosen while the island was idle-hidden is the listener acting on
            // the music — a headset skip, a queue tap — so it reappears with a fresh idle clock
            // instead of inheriting the old track's expired one and staying gone.
            if (idleHidden && mediaId != null) {
                idleHidden = false
                idleSinceMs = android.os.SystemClock.elapsedRealtime()
            }
            lastMediaId = mediaId
            lastTrackChangeAtMs = android.os.SystemClock.elapsedRealtime()
            // Title and artist come from the queue metadata in paint() and swap in this same
            // frame.
            if (lastLyric.isNotBlank()) retainedLyricText = lastLyric
            lyrics = null
            lyricsCheckedFor = null
            if (mediaId != null && lyricsCache.containsKey(mediaId)) {
                lyrics = lyricsCache[mediaId]
                lyricsCheckedFor = mediaId
            }
            val cachedCover = mediaId?.let { coverCache[it] }
            if (cachedCover != null) {
                coverBitmap = cachedCover.bitmap
                artworkColor = cachedCover.color
                artworkPalette = cachedCover.palette
                coverForMediaId = mediaId
                setCoverTransitionBlur(false)
                applyProgress()
            } else {
                // Keep the old cover drawn, blurred, as the transition placeholder; only its
                // identity is stale.
                coverForMediaId = null
                artworkPalette = emptyList()
                artworkColor = Color.WHITE
                if (coverBitmap != null) setCoverTransitionBlur(true)
                applyProgress()
            }
            // The card's height is not dropped here: every row in it is fixed-height, so a track
            // cannot change it, and dropping it made the next morph frame re-measure the whole
            // card. Only a rebuild, which can restyle it, drops the cached height.
            lastPrefetchKey = null
            lastLyricKey = ""
            lastNextLyric = ""
            lastPlaying = null
        }
        val playing = player?.playWhenReady == true &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        // The press of play itself, before the player is ready: a
        // headset press spends a moment buffering or preparing from
        // idle, and that press is the reappear trigger, not the
        // first audible frame after it.
        val playIntent = player?.playWhenReady == true &&
            player.playbackState != Player.STATE_ENDED
        val stopped = player?.playbackState == Player.STATE_ENDED ||
            player?.playbackState == Player.STATE_IDLE
        // Idle auto-hide. Playing clears it at once; a short pause keeps the island exactly where
        // it was, open card included, and only a pause or stop longer than the listener's idle
        // timeout takes it off screen.
        val foreground = DynamicIslandController.appForeground.value
        if (playing || (song != null && !stopped)) {
            idleEligibleMediaId = mediaId
        }
        if (playIntent || foreground) {
            idleHidden = false
            idleSinceMs = null
        }
        val idleCandidate = song != null && !playIntent &&
            (!stopped || mediaId == idleEligibleMediaId)
        if (idleCandidate && !foreground && !shadeHidden) {
            val timeoutMs = settings.idleTimeout.minutes * 60_000L
            if (timeoutMs <= 0L) {
                // Never: no clock, the island stays as it always did.
                idleHidden = false
                idleSinceMs = null
            } else {
                val now = android.os.SystemClock.elapsedRealtime()
                val since = idleSinceMs ?: now.also { idleSinceMs = it }
                // Recomputed, not latched: lengthening the timeout
                // in Settings brings a hidden island back at once
                // when the pause is no longer past the new limit,
                // and shortening it hides on the next poll.
                idleHidden = now - since >= timeoutMs
            }
        } else if (!idleCandidate) {
            idleSinceMs = null
            if (song == null) {
                idleHidden = false
                idleEligibleMediaId = null
            }
        }
        val shouldShow = song != null &&
            (!stopped || mediaId == idleEligibleMediaId) &&
            !idleHidden &&
            !shadeHidden &&
            !foreground
        if (!shouldShow) {
            if (song == null || idleHidden) {
                // Idle expiry folds deterministically, so the island
                // returns as the capsule, never as a stale open card.
                expanded = false
                progress = 0f
            }
            removeWindows()
            return
        }
        if (windowRoot == null) rebuild()
        if (!windowAdded) addWindows()
        song ?: return
        val positionMs = interpolatedPositionMs(player, playing)
        val durationMs = player?.duration?.takeIf { it > 0L } ?: 0L
        lastDurationMs = durationMs
        if (settings.mini.showLyric || settings.expanded.showLyric) {
            fetchLyricsIfNeeded(song, durationMs)
        }
        val (lyricLine, nextLyricLine) = currentLyricLines(positionMs)
        paint(song, playing, lyricLine, nextLyricLine, positionMs, durationMs, settings)
        loadCoverIfNeeded(song)
        if (player != null) prefetchNeighbours(player, settings)
    }

    /** Warms the next and previous tracks in the queue: their artwork at the exact rung the island
     * draws, and their lyrics, so a skip in either direction swaps everything at once. */
    private fun prefetchNeighbours(player: Player, settings: DynamicIslandSettings) {
        val count = player.mediaItemCount
        if (count <= 1) return
        val current = player.currentMediaItemIndex
        val neighbours = listOf(player.nextMediaItemIndex, player.previousMediaItemIndex)
            .filter { it in 0 until count && it != current }
            .distinct()
            .map { player.getMediaItemAt(it).toSong() }
            .filter { it.videoId != lastMediaId }
        val key = lastMediaId + "|" + neighbours.joinToString(",") { it.videoId }
        if (key == lastPrefetchKey) return
        lastPrefetchKey = key
        for (neighbour in neighbours) {
            // Coil enqueue at the exact rung, through the app's shared
            // artwork prefetch, then decode into the island's own cache
            // for a synchronous swap on arrival.
            ArtworkPrefetch.enqueue(
                context,
                listOf(neighbour.artworkAt(COVER_PX)),
                COVER_PX,
            )
            loadCoverIfNeeded(neighbour)
            if (settings.mini.showLyric || settings.expanded.showLyric) {
                fetchLyrics(neighbour, neighbour.durationMillis(), prefetch = true)
            }
        }
    }

    // Playback position interpolation: the controller's reported position can step in coarse
    // increments, which made the karaoke light jump.
    private var positionAnchorMs = 0L
    private var positionAnchorAtMs = 0L
    private var positionAnchorMediaId: String? = null

    private fun interpolatedPositionMs(player: Player?, playing: Boolean): Long {
        val reported = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
        val now = android.os.SystemClock.elapsedRealtime()
        val speed = player?.playbackParameters?.speed?.takeIf { it > 0f } ?: 1f
        val extrapolated = if (playing && positionAnchorAtMs > 0L &&
            positionAnchorMediaId == lastMediaId
        ) {
            positionAnchorMs + ((now - positionAnchorAtMs) * speed).toLong()
        } else {
            reported
        }
        val drift = abs(extrapolated - reported)
        return if (!playing || drift > 750L || positionAnchorMediaId != lastMediaId) {
            positionAnchorMs = reported
            positionAnchorAtMs = now
            positionAnchorMediaId = lastMediaId
            reported
        } else {
            // Keep the anchor fresh without letting a coarse report pull
            // the light backwards: only ever move the anchor forwards.
            if (reported > positionAnchorMs) {
                positionAnchorMs = reported
                positionAnchorAtMs = now
            }
            extrapolated.coerceAtLeast(reported)
        }
    }

    private fun paint(
        song: Song,
        playing: Boolean,
        lyricLine: LyricLine?,
        nextLyricLine: LyricLine?,
        positionMs: Long,
        durationMs: Long,
        settings: DynamicIslandSettings,
    ) {
        val lyric = lyricLine?.text
        val capsuleText = when {
            settings.mini.showLyric || settings.preset == DynamicIslandPreset.LYRICS ->
                lyric?.takeIf { it.isNotBlank() } ?: song.title
            settings.mini.showTitle -> song.title
            else -> ""
        }
        if (capsuleText != lastTitle) {
            lastTitle = capsuleText
            capsuleTitleView?.text = capsuleText
        }
        // Header title and artist are queue metadata: they swap the
        // moment the track does, independent of the capsule's line.
        if (song.title != lastHeaderTitle) {
            lastHeaderTitle = song.title
            headerTitle?.text = song.title
        }
        if (song.artist != lastSubtitle) {
            lastSubtitle = song.artist
            headerArtist?.text = song.artist
        }
        val lyricText = lyric?.takeIf { it.isNotBlank() }
            ?: if (lyricsCheckedFor == song.videoId && lyrics.isNullOrEmpty()) {
                context.getString(R.string.dynamic_island_no_lyrics)
            } else if (lyricsCheckedFor != song.videoId) {
                // Still loading this track's lyrics: keep the last line
                // shown instead of blanking the card.
                retainedLyricText
            } else {
                ""
            }
        if (lyric != null && lyric.isNotBlank()) retainedLyricText = lyric
        // Fit the size once per sung line, never per karaoke repaint:
        // the sweep below then walks a line whose size and wrapping
        // hold still from its first character to its last.
        if (lyricText != lastLyric) fitExpandedLyric(lyricText, settings)
        val nextLyricText = nextLyricLine?.text?.takeIf { it.isNotBlank() } ?: ""
        // The karaoke repaint is keyed on how much of the line has been
        // sung, so a paused song costs no redraws and a playing one
        // repaints as each character lands.
        val palette = palette(settings.expanded)
        val karaoke = if (lyricLine != null && lyricText == lyricLine.text) {
            karaokeText(lyricLine, nextLyricLine, positionMs, palette)
        } else {
            null
        }
        val lyricKey = lyricText + "|" + (karaoke?.second ?: -1)
        if (lyricKey != lastLyricKey) {
            lastLyricKey = lyricKey
            lastLyric = lyricText
            lyricView?.text = karaoke?.first ?: lyricText
        }
        if (nextLyricText != lastNextLyric) {
            lastNextLyric = nextLyricText
            nextLyricView?.text = nextLyricText
        }
        if (playing != lastPlaying) {
            lastPlaying = playing
            val icon = MediaWidgetSnapshot.toggleIconRes(playing)
            val label = context.getString(if (playing) R.string.pause else R.string.play)
            bigPlayPauseButton?.setImageResource(icon)
            bigPlayPauseButton?.contentDescription = label
            waveformView?.playing = playing
            expandedWaveformView?.playing = playing
        }
        waveformView?.barColor = artworkColor
        expandedWaveformView?.barColor = artworkColor
        // Only a new bitmap touches the image views: re-setting the
        // same one at karaoke poll rate invalidated and re-laid-out
        // both covers on every tick, morph frames included.
        coverBitmap?.let { bitmap ->
            if (bitmap !== lastPaintedCoverBitmap) {
                lastPaintedCoverBitmap = bitmap
                coverView?.setImageBitmap(bitmap)
                headerCover?.setImageBitmap(bitmap)
            }
        }
        if (!scrubbing && seekView != null) {
            val fraction = if (durationMs > 0L) {
                (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            } else {
                0f
            }
            seekView?.playing = playing
            seekView?.fraction = fraction
            val elapsedText = formatTime(positionMs)
            if (elapsedText != lastElapsedText) {
                lastElapsedText = elapsedText
                elapsedView?.text = elapsedText
            }
            val remainingText = if (durationMs > 0L) {
                "-" + formatTime((durationMs - positionMs).coerceAtLeast(0L))
            } else {
                ""
            }
            if (remainingText != lastRemainingText) {
                lastRemainingText = remainingText
                remainingView?.text = remainingText
            }
        }
    }

    /** Sizes the expanded card's lyric so the whole sung line fits its two reserved rows: the
     * configured size when it wraps into both rows there, otherwise a step at a time down toward
     * five eighths of it, never below the smallest lyric size Settings offers. */
    private fun fitExpandedLyric(text: String, settings: DynamicIslandSettings) {
        val view = lyricView ?: return
        val configuredSp = settings.expanded.lyricFontSizeSp * settings.sizeScale
        val availablePx = dp(expandedWidthDp(settings)) -
            2 * dp(18f * settings.sizeScale)
        if (text.isBlank() || availablePx <= 0) {
            view.textSize = configuredSp
            return
        }
        val floorSp = maxOf(10f * settings.sizeScale, configuredSp * 0.625f)
            .coerceAtMost(configuredSp)
        val paint = TextPaint(view.paint)
        var sizeSp = configuredSp
        while (sizeSp > floorSp) {
            paint.textSize = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP, sizeSp,
                context.resources.displayMetrics,
            )
            val rows = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, availablePx)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(view.lineSpacingExtra, view.lineSpacingMultiplier)
                .setIncludePad(view.includeFontPadding)
                .setBreakStrategy(view.breakStrategy)
                .setHyphenationFrequency(view.hyphenationFrequency)
                .build()
                .lineCount
            if (rows <= 2) break
            sizeSp = maxOf(floorSp, sizeSp - 1f)
        }
        view.textSize = sizeSp
    }

    private fun paintTimes(fraction: Float) {
        if (lastDurationMs <= 0L) return
        val positionMs = (fraction * lastDurationMs).toLong()
        val elapsedText = formatTime(positionMs)
        if (elapsedText != lastElapsedText) {
            lastElapsedText = elapsedText
            elapsedView?.text = elapsedText
        }
        val remainingText = "-" + formatTime(lastDurationMs - positionMs)
        if (remainingText != lastRemainingText) {
            lastRemainingText = remainingText
            remainingView?.text = remainingText
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = ms / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return "%d:%02d".format(java.util.Locale.ROOT, minutes, seconds)
    }

    /** Decodes [song]'s cover at the exact rung the island draws, into [coverCache]. */
    private fun loadCoverIfNeeded(song: Song) {
        val cached = coverCache[song.videoId]
        if (cached != null) {
            if (lastMediaId == song.videoId && coverForMediaId != song.videoId) {
                coverBitmap = cached.bitmap
                artworkColor = cached.color
                artworkPalette = cached.palette
                coverForMediaId = song.videoId
                lastPaintedCoverBitmap = cached.bitmap
                coverView?.setImageBitmap(cached.bitmap)
                headerCover?.setImageBitmap(cached.bitmap)
                setCoverTransitionBlur(false)
                applyProgress()
                waveformView?.barColor = artworkColor
                expandedWaveformView?.barColor = artworkColor
            }
            return
        }
        if (song.videoId in coverInFlight) return
        val now = android.os.SystemClock.elapsedRealtime()
        val lastAttempt = coverAttemptAtMs[song.videoId] ?: 0L
        // A failed prefetch never throttles the track once it arrives:
        // only attempts made since it became current count.
        if (now - lastAttempt < COVER_RETRY_MS &&
            lastAttempt >= lastTrackChangeAtMs
        ) {
            return
        }
        val url = song.artworkAt(COVER_PX) ?: song.thumbnailUrl ?: return
        coverAttemptAtMs[song.videoId] = now
        coverInFlight += song.videoId
        scope.launch {
            try {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(COVER_PX)
                    .allowHardware(false)
                    .build()
                val result = runCatching {
                    SingletonImageLoader.get(context).execute(request)
                }.getOrNull()
                val bitmap = (result as? SuccessResult)?.image?.toBitmap()
                if (bitmap != null) {
                    val (colour, palette) = artworkColours(bitmap)
                    coverCache[song.videoId] = CachedCover(bitmap, colour, palette)
                    if (lastMediaId == song.videoId) {
                        coverBitmap = bitmap
                        artworkColor = colour
                        artworkPalette = palette
                        coverForMediaId = song.videoId
                        lastPaintedCoverBitmap = bitmap
                        coverView?.setImageBitmap(bitmap)
                        headerCover?.setImageBitmap(bitmap)
                        setCoverTransitionBlur(false)
                        applyProgress()
                        waveformView?.barColor = colour
                        expandedWaveformView?.barColor = colour
                    }
                }
            } finally {
                coverInFlight -= song.videoId
            }
        }
    }

    /** Blurs the previous track's cover while the new one loads, so the transition reads as a
     * placeholder rather than the wrong song's artwork at full sharpness. Cleared the moment the
     * new cover swaps in. Older platforms without render effects dim it instead. */
    private fun setCoverTransitionBlur(blurred: Boolean) {
        for (view in listOfNotNull(coverView, headerCover)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                view.setRenderEffect(
                    if (blurred) {
                        RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP)
                    } else {
                        null
                    },
                )
            } else {
                view.alpha = if (blurred) 0.55f else 1f
            }
        }
    }

    /** The cover's colours: a representative colour for the waveform and up to three palette
     * colours for the expanded card's automatic artwork gradient, dominant first. */
    private fun artworkColours(bitmap: Bitmap): Pair<Int, List<Int>> {
        val sample = runCatching {
            Bitmap.createScaledBitmap(bitmap, 24, 24, true)
        }.getOrNull() ?: return Color.WHITE to emptyList()
        val sectors = 8
        val vivid = Array(sectors) { LongArray(4) }
        val dominant = Array(sectors) { LongArray(4) }
        val grey = LongArray(4)
        val hsl = FloatArray(3)
        for (x in 0 until sample.width) {
            for (y in 0 until sample.height) {
                val pixel = sample.getPixel(x, y)
                if (Color.alpha(pixel) < 128) continue
                ColorUtils.colorToHSL(pixel, hsl)
                val sector = ((hsl[0] / 360f * sectors).toInt()) % sectors
                fun add(bucket: LongArray) {
                    bucket[0] += Color.red(pixel)
                    bucket[1] += Color.green(pixel)
                    bucket[2] += Color.blue(pixel)
                    bucket[3]++
                }
                if (hsl[1] > 0.25f && hsl[2] in 0.18f..0.85f) add(vivid[sector])
                if (hsl[1] > 0.08f && hsl[2] in 0.03f..0.97f) {
                    add(dominant[sector])
                } else {
                    add(grey)
                }
            }
        }
        if (sample !== bitmap) sample.recycle()
        fun ranked(buckets: Array<LongArray>): List<LongArray> {
            val sorted = buckets.filter { it[3] > 0L }
                .sortedByDescending { it[3] }
            if (sorted.isEmpty()) return emptyList()
            val strongest = sorted.first()[3]
            return sorted.filter { it[3] >= strongest * 0.15f }.take(3)
        }
        val chosen = ranked(vivid).ifEmpty { ranked(dominant) }
            .ifEmpty { listOf(grey).filter { it[3] > 0L } }
        if (chosen.isEmpty()) return Color.WHITE to emptyList()
        val palette = chosen.map { sum ->
            val average = Color.rgb(
                (sum[0] / sum[3]).toInt(),
                (sum[1] / sum[3]).toInt(),
                (sum[2] / sum[3]).toInt(),
            )
            ColorUtils.colorToHSL(average, hsl)
            // Lift the dominant colour so it glows on the AMOLED card
            // without inventing a hue the artwork does not have: a
            // coloured cover keeps its hue at readable saturation and
            // lightness, a grey cover stays grey.
            if (hsl[1] > 0.08f) hsl[1] = hsl[1].coerceAtLeast(0.5f)
            hsl[2] = hsl[2].coerceIn(0.5f, 0.7f)
            ColorUtils.HSLToColor(hsl)
        }
        return palette.first() to palette
    }

    // ---- Lyrics -----------------------------------------------------------

    /** The line being sung at [positionMs] and the next sung line after it. */
    private fun currentLyricLines(positionMs: Long): Pair<LyricLine?, LyricLine?> {
        val lines = lyrics ?: return null to null
        if (lines.none { it.timeMs > 0L }) return null to null
        val at = lyricWordPositionMs(positionMs, AppSettings.lyricsOffsetMs.value)
        val currentIndex = lyricActiveLineIndex(
            lines, at, { it.timeMs }, { it.text.isNotBlank() },
        )
        if (currentIndex < 0) {
            // The vocal has not reached the first line yet; it is the next.
            return null to lines.firstOrNull { it.text.isNotBlank() }
        }
        val next = lines.drop(currentIndex + 1).firstOrNull { it.text.isNotBlank() }
        return lines[currentIndex] to next
    }

    /** [line] as karaoke at [positionMs]: the sung part lit, the rest muted, the word being sung
     * right now bold. */
    private fun karaokeText(
        line: LyricLine,
        nextLine: LyricLine?,
        positionMs: Long,
        palette: IslandPalette,
    ): Pair<CharSequence, Int> {
        val at = lyricWordPositionMs(positionMs, AppSettings.lyricsOffsetMs.value)
        val text = line.text
        val sungChars: Float = if (line.words.isNotEmpty()) {
            line.revealedChars(
                lyricSweepPositionMs(
                    at, line.timeMs,
                    line.words.lastOrNull()?.endMs ?: line.endMs,
                    line.words.lastOrNull()?.startMs ?: line.timeMs,
                    nextLine?.timeMs,
                ),
            )
        } else {
            val start = line.timeMs
            val statedEnd = line.sungUntilMs ?: nextLine?.timeMs ?: (start + 4_000L)
            // A long instrumental gap after the line is not the line being
            // sung slowly; the walk finishes within a sung line's span.
            val end = statedEnd.coerceIn(start + 800L, start + 8_000L)
            val through = (at - start).toFloat() / (end - start).toFloat()
            through.coerceIn(0f, 1f) * text.length
        }
        val sung = sungChars.toInt().coerceIn(0, text.length)
        val spannable = SpannableString(text)
        spannable.setSpan(
            ForegroundColorSpan(palette.muted),
            0, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        if (sung > 0) {
            spannable.setSpan(
                ForegroundColorSpan(palette.accent),
                0, sung, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        // The character under the voice right now lights gradually with
        // the fractional progress, so at frame rate the light travels
        // smoothly through the word instead of jumping character to
        // character.
        val fraction = (sungChars - sung).coerceIn(0f, 1f)
        if (sung < text.length && fraction > 0f) {
            spannable.setSpan(
                ForegroundColorSpan(
                    ColorUtils.blendARGB(palette.muted, palette.accent, fraction),
                ),
                sung, sung + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        // The word under the voice right now, bold as well as lit.
        val currentWord: IntRange? = if (line.words.isNotEmpty()) {
            val index = line.words.indexOfFirst { at in it.startMs until it.endMs }
            if (index >= 0) line.wordSpans.getOrNull(index) else null
        } else if (sung in 1 until text.length) {
            val start = text.lastIndexOf(' ', sung - 1) + 1
            val end = text.indexOf(' ', sung).takeIf { it >= 0 } ?: text.length
            if (end > start) start until end else null
        } else {
            null
        }
        if (currentWord != null && !currentWord.isEmpty()) {
            spannable.setSpan(
                StyleSpan(Typeface.BOLD),
                currentWord.first,
                (currentWord.last + 1).coerceAtMost(text.length),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        // Repaint key at twentieth-of-a-character resolution.
        return spannable to (sungChars * 20f).toInt()
    }

    private fun fetchLyricsIfNeeded(song: Song, durationMs: Long) {
        if (lyricsCheckedFor == song.videoId) return
        if (lyricsCache.containsKey(song.videoId)) {
            lyrics = lyricsCache[song.videoId]
            lyricsCheckedFor = song.videoId
            return
        }
        // The queue metadata's stated duration is enough to start; the
        // island no longer waits for the player to report one.
        fetchLyrics(song, maxOf(durationMs, song.durationMillis()), prefetch = false)
    }

    /** Fetches one track's lyrics into [lyricsCache]. Each track has its own job, so a slow fetch
     * for one track never blocks the next. */
    private fun fetchLyrics(song: Song, durationMs: Long, prefetch: Boolean) {
        val videoId = song.videoId
        if (lyricsCache.containsKey(videoId)) return
        if (lyricsJobs[videoId]?.isActive == true) return
        if (durationMs <= 0L && song.localUri == null) return
        lyricsJobs[videoId] = scope.launch {
            try {
                val found = runCatching {
                    val embedded = song.localUri?.let { EmbeddedLyrics.forUri(context, it) }
                    when {
                        embedded != null && EmbeddedLyrics.isSynced(embedded) -> embedded
                        !AppSettings.syncedLyrics.value -> embedded
                        durationMs <= 0L -> embedded
                        else -> LyricsRepository.lyrics(
                            videoId = videoId,
                            title = song.title,
                            artist = song.artist,
                            durationMs = durationMs,
                            album = song.albumName,
                            sources = AppSettings.lyricsSources.value,
                            order = AppSettings.lyricsSourceOrder.value,
                            prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
                        )?.lines ?: embedded
                    }
                }.getOrNull()
                if (found != null || !prefetch) {
                    lyricsCache[videoId] = found
                }
                if (lastMediaId == videoId && (found != null || !prefetch)) {
                    lyrics = found
                    lyricsCheckedFor = videoId
                    lastLyricKey = ""
                    lastNextLyric = ""
                    refresh()
                }
            } finally {
                lyricsJobs.remove(videoId)
            }
        }
    }

    private companion object {
        /** One full turn of the expanded aurora's drift. */
        const val AURORA_DRIFT_MS = 9_000L
        const val POLL_MS = 400L
        const val EXPANDED_POLL_MS = 200L
        const val KARAOKE_POLL_MS = 16L

        /** Poll step while a morph runs; see the poll's interval. */
        const val MORPH_POLL_MS = 64L
        const val CAPSULE_LYRIC_POLL_MS = 100L
        /** Status bar room kept clear on each side of the capsule, in dp. */
        const val SIDE_RESERVE_DP = 84f
        /** Capsule strip kept below the status bar for touch, in dp. */
        const val TOUCH_STRIP_DP = 8f
        const val COVER_PLACEHOLDER = 0xFF26262B.toInt()
        const val COVER_PX = 256
        /** Liquid-glass tint floor alpha; never broken-transparent. */
        const val GLASS_TINT_ALPHA = 0xDB
        /** Liquid-glass whole-island opacity floor. */
        const val GLASS_ALPHA_FLOOR = 0.92f
        /** Grace past the morph duration before the settle watchdog fires. */
        const val SETTLE_WATCHDOG_MS = 180L

        /** Spring natural frequency per second of configured duration: at the 420ms default the
         * travel is about a third done at 100ms, five sixths at 250ms and whole near the duration. */
        const val MORPH_OMEGA_FACTOR = 5.7f

        /** Fastest velocity a drag release may hand the spring. */
        const val MORPH_MAX_VELOCITY = 7f

        /** Settle when this close to the target (sub-pixel) ... */
        const val MORPH_SETTLE_EPSILON = 0.0015f

        /** ... and this still, in progress per second. */
        const val MORPH_SETTLE_VELOCITY = 0.08f
        /** Minimum gap between cover fetch attempts for one track. */
        const val COVER_RETRY_MS = 8_000L
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val ACTION_TOGGLE_EXPANDED = 0x4C49_0001
        const val ACTION_PLAY_PAUSE = 0x4C49_0002
        const val ACTION_PREVIOUS = 0x4C49_0003
        const val ACTION_NEXT = 0x4C49_0004
    }
}

/** A decoded cover with its waveform colour and aurora palette. */
private data class CachedCover(
    val bitmap: Bitmap,
    val color: Int,
    val palette: List<Int>,
)

/** The capsule's waveform: five bars breathing while music plays, resting low while it is paused,
 * coloured from the cover. It is a suggestion of the music, not a meter; no audio is ever sampled
 * for it. */
private class WaveformView(context: Context) : View(context) {

    var style: IslandWaveformStyle = IslandWaveformStyle.BARS
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var barColor: Int = Color.WHITE
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var playing: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val startedAt = System.currentTimeMillis()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.color = barColor
        val centreY = height / 2f
        val elapsed = (System.currentTimeMillis() - startedAt) / 1000.0
        fun level(index: Int): Double = if (playing) {
            0.35 + 0.65 * abs(sin(elapsed * 4.2 + index * 1.35))
        } else {
            0.22
        }
        when (style) {
            IslandWaveformStyle.BARS -> {
                val bars = 5
                val barWidth = width / (bars * 2f - 1f)
                for (index in 0 until bars) {
                    val halfHeight = (height / 2f * level(index)).toFloat()
                        .coerceAtLeast(barWidth / 2f)
                    val left = index * barWidth * 2f
                    canvas.drawRoundRect(
                        RectF(left, centreY - halfHeight, left + barWidth, centreY + halfHeight),
                        barWidth / 2f,
                        barWidth / 2f,
                        paint,
                    )
                }
            }
            IslandWaveformStyle.DOTS -> {
                val dots = 5
                val step = width / dots.toFloat()
                for (index in 0 until dots) {
                    val radius = (step * 0.16f + step * 0.20f * level(index)).toFloat()
                    canvas.drawCircle(step * index + step / 2f, centreY, radius, paint)
                }
            }
            IslandWaveformStyle.WAVE -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = height * 0.14f
                paint.strokeCap = Paint.Cap.ROUND
                val path = android.graphics.Path()
                val amplitude = if (playing) height * 0.36f else height * 0.08f
                val steps = 48
                for (i in 0..steps) {
                    val x = width * i / steps.toFloat()
                    val y = centreY + sin(elapsed * 6.0 + i * 0.55).toFloat() * amplitude
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                canvas.drawPath(path, paint)
                paint.style = Paint.Style.FILL
            }
            IslandWaveformStyle.LINE -> {
                val lineHeight = height * 0.16f
                val filled = if (playing) {
                    0.55f + 0.45f * abs(sin(elapsed * 2.4)).toFloat()
                } else {
                    0.35f
                }
                paint.alpha = 70
                canvas.drawRoundRect(
                    RectF(0f, centreY - lineHeight / 2f, width.toFloat(), centreY + lineHeight / 2f),
                    lineHeight / 2f, lineHeight / 2f, paint,
                )
                paint.alpha = 255
                canvas.drawRoundRect(
                    RectF(
                        0f, centreY - lineHeight / 2f,
                        width * filled, centreY + lineHeight / 2f,
                    ),
                    lineHeight / 2f, lineHeight / 2f, paint,
                )
            }
        }
        if (playing && isShown) postInvalidateDelayed(33L)
    }
}

/** The open card's seek bar: a slim track, the played portion in the cover's colour, and a thumb.
 * Drawn here and scrubbed through the touch window; it takes no touches itself. */
private class SeekView(context: Context) : View(context) {

    var style: IslandProgressStyle = IslandProgressStyle.THIN
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var fraction: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    var trackColor: Int = Color.GRAY
        set(value) {
            field = value
            invalidate()
        }

    var progressColor: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    /** The wave travels while playing and rests flatter paused. */
    var playing: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val centreY = height / 2f
        when (style) {
            IslandProgressStyle.THIN, IslandProgressStyle.THICK -> {
                // The system media notification's bar, kept clean:
                // a smooth white sine over the played stretch, a
                // straight dim line for the rest, and one slim
                // vertical thumb at the playhead. Nothing else.
                val stroke = (if (style == IslandProgressStyle.THICK) 4f else 3f) * density
                val thumbWidth = 3.5f * density
                val thumbHeight = minOf(height.toFloat(), 16f * density)
                val left = thumbWidth / 2f
                val right = width - thumbWidth / 2f
                val thumbX = left + (right - left) * fraction
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = stroke
                paint.color = trackColor
                if (thumbX < right) {
                    canvas.drawLine(thumbX, centreY, right, centreY, paint)
                }
                if (thumbX > left) {
                    val amplitude = 2.4f * density * if (playing) 1f else 0.45f
                    val wavelength = 34f * density
                    val phase = if (playing) {
                        (android.os.SystemClock.uptimeMillis() % 1600L) /
                            1600f * 2f * PI.toFloat()
                    } else {
                        0f
                    }
                    val path = Path()
                    var x = left
                    path.moveTo(
                        x,
                        centreY + amplitude *
                            sin((x / wavelength) * 2f * PI.toFloat() - phase),
                    )
                    while (x < thumbX) {
                        x = (x + 4f * density).coerceAtMost(thumbX)
                        path.lineTo(
                            x,
                            centreY + amplitude *
                                sin((x / wavelength) * 2f * PI.toFloat() - phase),
                        )
                    }
                    paint.color = progressColor
                    canvas.drawPath(path, paint)
                }
                paint.style = Paint.Style.FILL
                paint.color = progressColor
                canvas.drawRoundRect(
                    RectF(
                        thumbX - thumbWidth / 2f,
                        centreY - thumbHeight / 2f,
                        thumbX + thumbWidth / 2f,
                        centreY + thumbHeight / 2f,
                    ),
                    thumbWidth / 2f,
                    thumbWidth / 2f,
                    paint,
                )
            }
            IslandProgressStyle.DOTS -> {
                val dots = 24
                val step = width / dots.toFloat()
                val radius = minOf(step * 0.28f, 3.5f * density)
                for (index in 0 until dots) {
                    paint.color = if ((index + 0.5f) / dots <= fraction) {
                        progressColor
                    } else {
                        trackColor
                    }
                    canvas.drawCircle(step * index + step / 2f, centreY, radius, paint)
                }
            }
            IslandProgressStyle.SEGMENTED -> {
                val segments = 12
                val gap = 3f * density
                val segmentWidth = (width - gap * (segments - 1)) / segments
                val segmentHeight = 6f * density
                for (index in 0 until segments) {
                    val left = index * (segmentWidth + gap)
                    paint.color = trackColor
                    canvas.drawRoundRect(
                        RectF(
                            left, centreY - segmentHeight / 2f,
                            left + segmentWidth, centreY + segmentHeight / 2f,
                        ),
                        segmentHeight / 2f, segmentHeight / 2f, paint,
                    )
                    val segmentStart = index.toFloat() / segments
                    val segmentFill = ((fraction - segmentStart) * segments)
                        .coerceIn(0f, 1f)
                    if (segmentFill > 0f) {
                        paint.color = progressColor
                        canvas.drawRoundRect(
                            RectF(
                                left, centreY - segmentHeight / 2f,
                                left + segmentWidth * segmentFill,
                                centreY + segmentHeight / 2f,
                            ),
                            segmentHeight / 2f, segmentHeight / 2f, paint,
                        )
                    }
                }
            }
        }
    }
}

/** The island's surface. Solid by default (the AMOLED pill), and with liquid glass an iOS-like fake
 * glass, since an overlay window cannot sample or blur what is under it: a firm tint floor so it
 * never reads as broken transparency. */
private class IslandBackgroundDrawable : Drawable() {

    var fillColor: Int = Color.BLACK
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    /** Corner radii in px, eight values as GradientDrawable takes. */
    var cornerRadii: FloatArray = FloatArray(8)
        set(value) {
            // The morph reuses one array and rewrites it in place, so
            // identity says nothing; compare values, or the settle
            // tail invalidated the whole island every frame for
            // radii that had stopped moving.
            if (field.contentEquals(value)) return
            field = value.copyOf()
            invalidateSelf()
        }

    /** 0 is the solid surface, 1 is full liquid glass. */
    var glassFraction: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidateSelf()
            }
        }

    /** The expanded card's aurora gradient: colours, strength, direction and morph weight. Weight
     * is the morph progress, so the gradient fades in as the card opens and the mini pill stays
     * solid. */
    var gradientColors: IntArray = IntArray(0)
        set(value) {
            if (field === value) return
            if (!field.contentEquals(value)) {
                field = value
                invalidateSelf()
            }
        }

    /**
     * The card's resting size, which the aurora shaders are built at
     * once and mapped from onto the morph's current bounds.
     */
    var auroraReferenceWidthPx: Float = 0f
    var auroraReferenceHeightPx: Float = 0f

    var gradientIntensity: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidateSelf()
            }
        }

    var gradientDirection: IslandGradientDirection =
        IslandGradientDirection.DIAGONAL_DOWN
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    var gradientWeight: Float = 0f
        set(value) {
            val clamped = value.coerceIn(0f, 1f)
            if (field != clamped) {
                field = clamped
                invalidateSelf()
            }
        }

    /** The aurora drift, 0 to 1 over one slow turn. Zero is the resting aurora Reduce animation
     * holds; the engine animates it only while the expanded card is open on screen. */
    var gradientPhase: Float = 0f
        set(value) {
            val wrapped = value - kotlin.math.floor(value)
            if (field != wrapped) {
                field = wrapped
                invalidateSelf()
            }
        }

    /** Alpha of the plain rim on the solid card; glass draws its own. */
    var rimAlpha: Int = 0
        set(value) {
            if (field != value) {
                field = value
                invalidateSelf()
            }
        }

    var density: Float = 1f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val drawRect = RectF()
    private val insetRect = RectF()
    private val insetRadiiArray = FloatArray(8)
    private var drawableAlpha = 255
    private var colorFilterValue: android.graphics.ColorFilter? = null

    // Liquid-glass shaders in unit space, built once and mapped onto the current bounds with a
    // local matrix; the glass fraction rides the paint alpha.
    private val glassMatrix = Matrix()
    private val glassSheen = LinearGradient(
        0f, 0f, 1f, 1f,
        intArrayOf(
            Color.argb(72, 255, 255, 255),
            Color.argb(26, 255, 255, 255),
            Color.TRANSPARENT,
            Color.argb(30, 0, 0, 0),
        ),
        floatArrayOf(0f, 0.35f, 0.62f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val glassBand = LinearGradient(
        0f, 0f, 0f, 0.45f,
        Color.argb(56, 255, 255, 255),
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
    )
    private val glassRim = LinearGradient(
        0f, 0f, 0f, 1f,
        intArrayOf(
            Color.argb(216, 255, 255, 255),
            Color.argb(84, 255, 255, 255),
            Color.argb(140, 255, 255, 255),
        ),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP,
    )
    private val glassInner = LinearGradient(
        0f, 0f, 0f, 1f,
        intArrayOf(
            Color.argb(64, 255, 255, 255),
            Color.TRANSPARENT,
            Color.argb(48, 255, 255, 255),
        ),
        floatArrayOf(0f, 0.5f, 1f),
        Shader.TileMode.CLAMP,
    )

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        drawRect.set(bounds)
        val rect = drawRect
        val glass = glassFraction

        // Tint, with the glass floor: the fill alpha never drops below
        // the floor scaled by how much glass is showing.
        val fillAlpha = maxOf(
            Color.alpha(fillColor),
            (GLASS_TINT_FLOOR * glass).roundToInt(),
        )
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.setAlphaComponent(fillColor, fillAlpha)
        paint.alpha = (paint.alpha * drawableAlpha / 255f).roundToInt()
        paint.colorFilter = colorFilterValue
        path.reset()
        path.addRoundRect(rect, cornerRadii, Path.Direction.CW)
        canvas.drawPath(path, paint)

        drawAurora(canvas, rect, path)

        if (glass > 0.01f) {
            // The cached unit-space shaders carry full-glass alphas;
            // the glass fraction (and the fill alpha it used to be
            // multiplied by) rides the paint alpha, so the resting
            // look is unchanged and the morph only moves a matrix.
            paint.alpha = (fillAlpha * glass * drawableAlpha / 255f).roundToInt()
            glassMatrix.setScale(rect.width(), rect.height())
            glassMatrix.postTranslate(rect.left, rect.top)
            // Specular sheen: light falling diagonally, gathering as a
            // soft shade at the lower edge the way refracted light does.
            glassSheen.setLocalMatrix(glassMatrix)
            paint.shader = glassSheen
            canvas.drawPath(path, paint)
            paint.shader = null

            // Top specular band, brightest at the rim and falling away.
            val bandHeight = rect.height() * 0.45f
            glassBand.setLocalMatrix(glassMatrix)
            paint.shader = glassBand
            canvas.save()
            canvas.clipPath(path)
            canvas.drawRect(rect.left, rect.top, rect.right, rect.top + bandHeight, paint)
            canvas.restore()
            paint.shader = null

            // Rim highlight: bright along the top, quieter down the
            // sides, gathering again at the bottom refraction edge.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f * density
            glassRim.setLocalMatrix(glassMatrix)
            paint.shader = glassRim
            val rimInset = paint.strokeWidth / 2f
            insetRect.set(
                rect.left + rimInset, rect.top + rimInset,
                rect.right - rimInset, rect.bottom - rimInset,
            )
            path.reset()
            path.addRoundRect(insetRect, insetRadii(rimInset), Path.Direction.CW)
            canvas.drawPath(path, paint)

            // Inner refraction edge, one step inside the rim.
            paint.strokeWidth = 1f * density
            glassInner.setLocalMatrix(glassMatrix)
            paint.shader = glassInner
            val innerInset = 2.2f * density
            insetRect.set(
                rect.left + innerInset, rect.top + innerInset,
                rect.right - innerInset, rect.bottom - innerInset,
            )
            path.reset()
            path.addRoundRect(insetRect, insetRadii(innerInset), Path.Direction.CW)
            canvas.drawPath(path, paint)
            paint.shader = null
        } else if (rimAlpha > 0) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f * density
            paint.color = Color.argb(rimAlpha, 255, 255, 255)
            val rimInset = paint.strokeWidth / 2f
            insetRect.set(
                rect.left + rimInset, rect.top + rimInset,
                rect.right - rimInset, rect.bottom - rimInset,
            )
            path.reset()
            path.addRoundRect(insetRect, insetRadii(rimInset), Path.Direction.CW)
            canvas.drawPath(path, paint)
        }
        paint.reset()
    }

    // Cached aurora shaders, built once at the card's resting size per colours and direction.
    private val auroraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val auroraMatrix = Matrix()
    private var auroraKey: Long = Long.MIN_VALUE
    private var auroraWash: LinearGradient? = null
    private var auroraBlobs: Array<RadialGradient?> = arrayOfNulls(AURORA_BLOBS.size / 3)
    private var auroraBlobCentres = FloatArray(AURORA_BLOBS.size)

    /** The Home aurora on the card: a soft linear wash along the chosen direction and large radial
     * colour blobs anchored near the edges, so only their faint tails cross the surface and the
     * text keeps its contrast. */
    private fun drawAurora(canvas: Canvas, rect: RectF, clip: Path) {
        val strength = gradientIntensity * gradientWeight
        if (strength <= 0.01f || gradientColors.isEmpty()) return
        val referenceWidth = auroraReferenceWidthPx.takeIf { it > 0f }
            ?: rect.width()
        val referenceHeight = auroraReferenceHeightPx.takeIf { it > 0f }
            ?: rect.height()
        ensureAuroraShaders(referenceWidth, referenceHeight)
        val wash = auroraWash ?: return
        val scaleX = rect.width() / referenceWidth
        val scaleY = rect.height() / referenceHeight
        canvas.save()
        canvas.clipPath(clip)
        val turn = gradientPhase * 2f * PI.toFloat()
        // Wash drift: a sixth of the card each way, enough to see the
        // colour boundary travel without washing the text. Drift is
        // in resting-card coordinates, then mapped onto the current
        // bounds with the rest of the shader.
        auroraMatrix.setTranslate(
            sin(turn) * 0.16f * referenceWidth,
            cos(turn) * 0.10f * referenceHeight,
        )
        auroraMatrix.postScale(scaleX, scaleY)
        auroraMatrix.postTranslate(rect.left, rect.top)
        wash.setLocalMatrix(auroraMatrix)
        auroraPaint.shader = wash
        auroraPaint.alpha = (strength * drawableAlpha).roundToInt()
            .coerceIn(0, 255)
        canvas.drawRect(rect, auroraPaint)
        var index = 0
        var blob = 0
        while (index < AURORA_BLOBS.size) {
            val shader = auroraBlobs[blob]
            if (shader != null) {
                val phase = turn + blob * 1.7f
                val dx = sin(phase) * 0.14f * referenceWidth
                val dy = cos(phase) * 0.11f * referenceHeight
                auroraMatrix.setTranslate(dx, dy)
                auroraMatrix.postScale(scaleX, scaleY)
                auroraMatrix.postTranslate(rect.left, rect.top)
                shader.setLocalMatrix(auroraMatrix)
                auroraPaint.shader = shader
                // Breathing: each blob swells and settles out of step,
                // through paint alpha so the cached shader is
                // untouched. Strength rides the same alpha, which is
                // what keeps the morph from rebuilding shaders.
                auroraPaint.alpha = ((205f + 50f * sin(phase + 0.9f)) *
                    strength * drawableAlpha / 255f)
                    .roundToInt().coerceIn(0, 255)
                val radius = AURORA_BLOBS[index + 2] *
                    minOf(referenceWidth, referenceHeight) *
                    maxOf(scaleX, scaleY)
                canvas.drawCircle(
                    rect.left + (auroraBlobCentres[index] + dx) * scaleX,
                    rect.top + (auroraBlobCentres[index + 1] + dy) * scaleY,
                    radius,
                    auroraPaint,
                )
            }
            index += 3
            blob++
        }
        auroraPaint.shader = null
        auroraPaint.alpha = 255
        canvas.restore()
    }

    /** Builds the cached shaders at the card's resting size when the colours, direction or resting
     * size change. Strength and the morph's current bounds are deliberately not baked in. */
    private fun ensureAuroraShaders(referenceWidth: Float, referenceHeight: Float) {
        var key = referenceWidth.roundToInt().toLong() * 1_000_003L +
            referenceHeight.roundToInt()
        key = key * 31 + gradientDirection.ordinal
        for (color in gradientColors) key = key * 31 + color
        if (key == auroraKey && auroraWash != null) return
        auroraKey = key
        val (startX, startY, endX, endY) = when (gradientDirection) {
            IslandGradientDirection.DIAGONAL_DOWN ->
                floatArrayOf(0f, 0f, referenceWidth, referenceHeight)
            IslandGradientDirection.DIAGONAL_UP ->
                floatArrayOf(0f, referenceHeight, referenceWidth, 0f)
            IslandGradientDirection.HORIZONTAL ->
                floatArrayOf(0f, referenceHeight / 2f, referenceWidth, referenceHeight / 2f)
            IslandGradientDirection.VERTICAL ->
                floatArrayOf(referenceWidth / 2f, 0f, referenceWidth / 2f, referenceHeight)
        }
        auroraWash = LinearGradient(
            startX, startY, endX, endY,
            intArrayOf(
                ColorUtils.setAlphaComponent(gradientColors.first(), 96),
                Color.TRANSPARENT,
                ColorUtils.setAlphaComponent(gradientColors.last(), 96),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        val minDimension = minOf(referenceWidth, referenceHeight)
        var index = 0
        var blob = 0
        while (index < AURORA_BLOBS.size) {
            var fx = AURORA_BLOBS[index]
            var fy = AURORA_BLOBS[index + 1]
            when (gradientDirection) {
                IslandGradientDirection.DIAGONAL_DOWN -> Unit
                IslandGradientDirection.DIAGONAL_UP -> fy = 1f - fy
                IslandGradientDirection.HORIZONTAL -> fx = 1f - fx
                IslandGradientDirection.VERTICAL -> {
                    fx = 1f - fx
                    fy = 1f - fy
                }
            }
            val centerX = fx * referenceWidth
            val centerY = fy * referenceHeight
            auroraBlobCentres[index] = centerX
            auroraBlobCentres[index + 1] = centerY
            auroraBlobCentres[index + 2] = AURORA_BLOBS[index + 2]
            val radius = AURORA_BLOBS[index + 2] * minDimension
            val color = gradientColors[blob % gradientColors.size]
            auroraBlobs[blob] = RadialGradient(
                centerX, centerY, radius,
                ColorUtils.setAlphaComponent(color, 176),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
            index += 3
            blob++
        }
    }

    private fun insetRadii(inset: Float): FloatArray {
        for (index in 0 until 8) {
            insetRadiiArray[index] =
                (cornerRadii.getOrElse(index) { 0f } - inset).coerceAtLeast(0f)
        }
        return insetRadiiArray
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        colorFilterValue = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        /** Fill alpha floor at full glass, matching the palette tint. */
        const val GLASS_TINT_FLOOR = 0xDB

        /** Aurora blob anchors: x, y, radius as fractions, as on Home. */
        val AURORA_BLOBS = floatArrayOf(
            -0.08f, 0.04f, 0.62f,
            1.06f, 0.22f, 0.58f,
            0.96f, 0.86f, 0.66f,
            0.02f, 0.94f, 0.54f,
            0.52f, -0.14f, 0.48f,
        )
    }
}

/** Where the open card settles, in window px from the screen's top: below the deepest measure of
 * the status bar's bottom (the reported inset, the shade's touchable region, the camera cutout's
 * bottom), plus a small gap. */
internal fun expandedCardTopPx(
    statusBarPx: Int,
    shadeTouchBottomPx: Int,
    cutoutBottomPx: Int,
    gapPx: Int,
    minGapPx: Int,
    offsetPx: Int,
): Int {
    val statusBarBottomPx = maxOf(statusBarPx, shadeTouchBottomPx, cutoutBottomPx)
    return maxOf(statusBarBottomPx + gapPx + offsetPx, statusBarBottomPx + minGapPx)
}
