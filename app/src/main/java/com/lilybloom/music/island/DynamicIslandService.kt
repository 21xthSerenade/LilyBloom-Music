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
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Spannable
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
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
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.playback.PlaybackService
import com.lilybloom.music.playback.toSong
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
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Knowing whether LilyBloom itself is on screen, and whether the island's
 * optional accessibility service is enabled.
 *
 * The island is hosted by [DynamicIslandAccessibilityService], which only the
 * system can start, and only after the listener enables it. Nothing here
 * starts or stops that service; the toggle in Settings saves the choice, and
 * the engine inside the service shows or hides its windows to match. With the
 * service disabled the island simply never appears, and no part of the app
 * is gated on it.
 */
object DynamicIslandController {

    private val _appForeground = MutableStateFlow(false)

    /** True while any LilyBloom activity is started, so the island can step aside. */
    val appForeground: StateFlow<Boolean> = _appForeground.asStateFlow()

    @Volatile
    private var watchingForeground = false

    /** Whether the listener has enabled the island's accessibility service. */
    fun isAccessibilityEnabled(context: Context): Boolean {
        val expected = ComponentName(context, DynamicIslandAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expected
        }
    }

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

    private val hostScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * Prepares the island on app launch: loads its preferences, starts
     * watching whether LilyBloom is in front, and starts or stops the
     * system-overlay engine to match the resolved host. The accessibility
     * service, if that is the resolved host and the listener enabled it,
     * is already running under the system's care. A no-op when the island
     * is off or its permission is missing, and never a gate.
     */
    fun ensureStarted(context: Context) {
        val app = context.applicationContext
        DynamicIslandPreferences.load(app)
        watchForeground(app)
        watchHost(app)
        syncOverlayEngine(app)
    }

    /**
     * The island was turned off in Settings. The accessibility service
     * itself belongs to the system and is left alone; its engine observes
     * the saved choice and removes its windows at once. The overlay
     * engine is stopped here.
     */
    fun stop(context: Context) {
        DynamicIslandPreferences.load(context.applicationContext)
        syncOverlayEngine(context.applicationContext)
    }

    /** Reacts to host-mode and enabled changes while the process lives. */
    private fun watchHost(app: Context) {
        if (syncingHost) return
        synchronized(this) {
            if (syncingHost) return
            syncingHost = true
            hostScope.launch {
                DynamicIslandPreferences.settings.collect { syncOverlayEngine(app) }
            }
        }
    }

    private fun syncOverlayEngine(app: Context) {
        val settings = DynamicIslandPreferences.settings.value
        val wantsOverlay = settings.enabled &&
            DynamicIslandHost.resolve(app, settings.hostMode) ==
            DynamicIslandResolvedHost.SYSTEM_OVERLAY &&
            DynamicIslandHost.canDrawSystemOverlay(app)
        if (wantsOverlay && overlayEngine == null) {
            overlayEngine = DynamicIslandEngine(
                app,
                windowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                shadeSupported = false,
            ).also { it.start() }
        } else if (!wantsOverlay && overlayEngine != null) {
            overlayEngine?.destroy()
            overlayEngine = null
        }
    }

    private fun watchForeground(app: Context) {
        if (watchingForeground) return
        val application = app as? Application ?: return
        synchronized(this) {
            if (watchingForeground) return
            watchingForeground = true
            var started = 0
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

/**
 * LilyBloom's Dynamic Island, rebuilt on the two-window technique: a
 * full-width draw window that touches pass straight through, and an
 * invisible touch window exactly over the island that receives its gestures.
 *
 * Why two windows: resizing a window mid-animation makes Android show the
 * previous frame at the new size for a beat, and the island visibly jumps.
 * Here the draw window never changes size while the island morphs; the
 * island is a view inside it whose bounds are animated, and the touch window
 * is moved to stay exactly over those bounds. The technique is adapted from
 * Arusaky's Dynamic Island for Android; see NOTICE.md for the credit.
 *
 * The capsule is AMOLED black in light and dark mode alike, resting on the
 * status bar's own line over the camera cutout. Its place and size are
 * calibrated automatically from the display cutout's bounding rect and the
 * status bar height; Settings holds only a small manual offset correction
 * for a phone that reports its cutout imprecisely. The cover sits left of
 * the camera and a waveform coloured from the cover sits right of it, and
 * the capsule is kept narrow enough to leave the clock and the status
 * icons their corners. A tap, or a drag down that the capsule follows,
 * springs it open across the full width of the screen into a card: cover,
 * title, artist, exactly one synced lyric line sung word by word, a seek bar, and previous, play or pause, and next. A drag up,
 * a tap outside, or the close mark folds it back into the capsule; a
 * horizontal flick changes track; a long pull down opens the notification
 * shade. While the shade is open the island hides entirely, as a built-in
 * island does, and returns as the capsule when the shade closes. Folding
 * never dismisses the island: it goes only when playback stops, when the
 * toggle is turned off, or while LilyBloom itself is in front.
 */
internal class DynamicIslandEngine(
    private val context: Context,
    /** Opens the notification shade; supplied by the accessibility service. */
    private val openShade: () -> Unit = {},
    /**
     * The window type both island windows use: the accessibility overlay
     * on the fallback path, the plain application overlay when a built-in
     * island system was detected (or forced) and no accessibility service
     * is involved.
     */
    private val windowType: Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    /** False on the system overlay path, which cannot open the shade. */
    private val shadeSupported: Boolean = true,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val windowManager: WindowManager =
        context.getSystemService(WindowManager::class.java)

    // The draw window: full width, fixed height, touches pass through it.
    private var drawRoot: FrameLayout? = null
    private var drawAdded = false

    // The touch window: invisible, exactly over the island's current bounds.
    private var touchView: View? = null
    private var touchParams: WindowManager.LayoutParams? = null
    private var touchAdded = false

    private var islandBox: FrameLayout? = null
    private var capsuleBox: LinearLayout? = null
    private var expandedBox: LinearLayout? = null
    private val islandBackground = GradientDrawable()

    /** 0 is the capsule, 1 is the open card; a spring may overshoot briefly. */
    private var progress = 0f
    private var expanded = false
    private var animator: ValueAnimator? = null

    private var controller: MediaController? = null
    private var controllerFuture:
        com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    private var lastMediaId: String? = null
    private var lastTitle = ""
    private var lastSubtitle = ""
    private var lastLyric = ""
    private var lastPlaying: Boolean? = null
    private var coverForMediaId: String? = null
    private var coverBitmap: Bitmap? = null
    private var artworkColor = Color.WHITE

    private var lyrics: List<LyricLine>? = null
    private var lyricsCheckedFor: String? = null
    private var lyricsJob: Job? = null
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
    private var previousButton: ImageButton? = null
    private var bigPlayPauseButton: ImageButton? = null
    private var nextButton: ImageButton? = null
    private var lyricView: TextView? = null
    private var nextLyricView: TextView? = null
    private var lastLyricKey = ""
    private var lastNextLyric = ""

    /** True while the notification shade is open and the island is hidden. */
    private var shadeHidden = false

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
            refresh()
            // The open card's karaoke and seek bar follow the song closely;
            // the capsule only needs to notice track and state changes.
            val interval = when {
                shadeHidden -> POLL_MS
                // Frame-rate while the karaoke line is on screen, so the
                // word light travels smoothly instead of jumping.
                expanded && lastPlaying == true -> KARAOKE_POLL_MS
                expanded -> EXPANDED_POLL_MS
                lastPlaying == true &&
                    DynamicIslandPreferences.settings.value.mini.showLyric ->
                    CAPSULE_LYRIC_POLL_MS
                else -> POLL_MS
            }
            handler.postDelayed(this, interval)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh()
        }
    }

    // Another app's notification folds the expanded island back into its
    // capsule, so the two never fight for the top of the screen. Only ever
    // invoked when the optional notification access has been granted.
    private val notificationCallback: () -> Unit = { collapse() }

    fun start() {
        DynamicIslandPreferences.load(context)
        DynamicIslandController.ensureStarted(context)
        DynamicIslandNotificationSignal.onNotificationPosted = notificationCallback
        connectController()
        scope.launch {
            DynamicIslandPreferences.settings.collect { settings ->
                if (!settings.enabled) {
                    expanded = false
                    progress = 0f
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
        scope.launch { DynamicIslandController.appForeground.collect { refresh() } }
        scope.launch { AppSettings.themeMode.collect { rebuild(); refresh() } }
        handler.post(poll)
    }

    fun destroy() {
        if (DynamicIslandNotificationSignal.onNotificationPosted === notificationCallback) {
            DynamicIslandNotificationSignal.onNotificationPosted = null
        }
        handler.removeCallbacks(poll)
        animator?.cancel()
        lyricsJob?.cancel()
        scope.cancel()
        removeWindows()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
    }

    fun onConfigurationChanged() {
        rebuild()
        refresh()
    }

    /**
     * The only use made of accessibility events: a click in another app
     * folds the open card back into its capsule, and the system window
     * changing is the notification shade opening or closing, which hides
     * the island and brings it back. Nothing about the event's content is
     * read; the service cannot retrieve window content at all.
     *
     * The shade heuristic, honestly: SystemUI becoming the window means
     * the shade (or another system panel) opened, and the next window
     * change to an ordinary app, or a click in one, means it closed.
     * Interactions inside the shade itself keep the island hidden. If a
     * phone closes its shade without either signal, the next tap in any
     * app brings the capsule back.
     */
    fun onAccessibilitySignal(eventType: Int, sourcePackage: String?) {
        when (eventType) {
            android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                if (sourcePackage == null || sourcePackage == SYSTEM_UI_PACKAGE) return
                if (shadeHidden) {
                    restoreFromShade()
                } else if (expanded && sourcePackage != context.packageName) {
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

    /** The shade is opening: the island leaves the screen entirely. */
    private fun hideForShade() {
        if (shadeHidden) return
        shadeHidden = true
        expanded = false
        progress = 0f
        removeWindows()
    }

    /** The shade closed: the capsule returns if a track is playing. */
    private fun restoreFromShade() {
        if (!shadeHidden) return
        shadeHidden = false
        refresh()
    }

    fun collapse() {
        if (expanded) animateTo(0f)
    }

    private fun connectController() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val connected = runCatching { future.get() }.getOrNull()
                if (connected != null) {
                    controller = connected
                    connected.addListener(playerListener)
                    refresh()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    /**
     * True when only placement or animation settings moved, so the drawn
     * views can stay and only the morph geometry is reapplied. Anything
     * that changes what is drawn (either state's style, preset, gestures)
     * rebuilds; that happens from Settings while the island is stepped
     * aside in-app, so it never flickers on screen.
     */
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

    /**
     * One state's resolved colours. Every preset is readable on a light
     * and a dark screen; CUSTOM derives its text and accent from the
     * listener's own colour by luminance, and liquid glass makes the
     * surface translucent so the rim and the screen behind it carry the
     * effect (an overlay window cannot sample what is under it, so there
     * is no true backdrop blur to offer honestly).
     */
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
        val glassAlpha = 0xB8
        return base.copy(
            background = ColorUtils.setAlphaComponent(base.background, glassAlpha),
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

    /**
     * The capsule's automatic resting geometry: where the camera is, how
     * tall the status bar is, and the capsule size that covers the cutout
     * while staying on the status bar's line.
     */
    private data class AutoGeometry(
        val centerXPx: Int,
        val topPx: Int,
        val capsuleWidthDp: Float,
        val capsuleHeightDp: Float,
        val statusBarHeightPx: Int,
    )

    private fun autoGeometry(): AutoGeometry =
        autoGeometryCache ?: readAutoGeometry().also { autoGeometryCache = it }

    /** Geometry from the display itself: cutout rects and status bar inset. */
    private fun readAutoGeometry(): AutoGeometry {
        var statusBarPx = 0
        var cutout: Rect? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val insets = windowManager.maximumWindowMetrics.windowInsets
                statusBarPx = insets.getInsets(WindowInsets.Type.statusBars()).top
                cutout = insets.displayCutout?.boundingRects
                    ?.filter { it.width() > 0 && it.height() > 0 }
                    ?.minByOrNull { it.top }
            }
        }
        if (statusBarPx <= 0) {
            val resId = context.resources.getIdentifier(
                "status_bar_height", "dimen", "android",
            )
            if (resId != 0) {
                statusBarPx = context.resources.getDimensionPixelSize(resId)
            }
        }
        if (statusBarPx <= 0) statusBarPx = dp(24f)
        return geometryFrom(statusBarPx, cutout)
    }

    private fun geometryFrom(statusBarPx: Int, cutout: Rect?): AutoGeometry {
        val density = context.resources.displayMetrics.density
        val statusBarDp = statusBarPx / density
        // Only a cutout on the status bar's own line anchors the capsule;
        // a side or bottom cutout is not the camera the pill wraps.
        val camera = cutout?.takeIf { it.top <= statusBarPx + dp(8f) }
        val cutoutWidthDp = camera?.let { it.width() / density } ?: 0f
        val cutoutHeightDp = camera?.let { it.height() / density } ?: 0f
        val heightDp = maxOf(statusBarDp - 2f, cutoutHeightDp + 6f)
            .coerceIn(28f, 44f)
        // Room for the cover on one side of the camera and the waveform on
        // the other, and no wider: the clock and status icons keep theirs.
        val widthDp = if (camera != null) {
            (cutoutWidthDp + 132f).coerceIn(156f, 224f)
        } else {
            190f
        }
        val heightPx = dp(heightDp)
        val topPx = if (camera != null) {
            (camera.centerY() - heightPx / 2)
                .coerceIn(0, maxOf(0, statusBarPx - dp(6f)))
        } else {
            ((statusBarPx - heightPx) / 2).coerceAtLeast(0)
        }
        return AutoGeometry(
            centerXPx = camera?.centerX() ?: screenWidthPx() / 2,
            topPx = topPx,
            capsuleWidthDp = widthDp,
            capsuleHeightDp = heightDp,
            statusBarHeightPx = statusBarPx,
        )
    }

    /**
     * Capsule size in dp: the automatic size, shaped by preset and the
     * listener's size choice, but never so wide that it covers the clock
     * or the status icons, and never much taller than the status bar line
     * it rests on.
     */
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

    /**
     * The open card spans the screen, edge to edge but for a slim margin,
     * the way a built-in island expands. The cap only keeps a tablet or a
     * desktop window from stretching one song across the whole display.
     */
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
        val wasAdded = drawAdded
        if (wasAdded) removeWindows()

        cachedExpandedHeightPx = null
        capsuleBox = buildCapsule(settings)
        expandedBox = buildExpanded(settings, palette)
        val island = FrameLayout(context).apply {
            background = islandBackground
            clipChildren = true
            clipToPadding = true
            elevation = dp(10f).toFloat()
            addView(
                capsuleBox,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            addView(
                expandedBox,
                FrameLayout.LayoutParams(
                    dp(expandedWidthDp(settings)),
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL,
                ),
            )
        }
        islandBox = island
        val root = FrameLayout(context).apply {
            addView(
                island,
                FrameLayout.LayoutParams(
                    dp(capsuleSizeDp(settings).first),
                    dp(capsuleSizeDp(settings).second),
                    Gravity.TOP or Gravity.START,
                ),
            )
        }
        // The overlay's own insets are the second source of automatic
        // calibration: if the window reports a cutout or status bar the
        // display metrics did not, the capsule re-seats itself on them.
        root.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val statusBarPx = insets.getInsets(WindowInsets.Type.statusBars()).top
                val cutout = insets.displayCutout?.boundingRects
                    ?.filter { it.width() > 0 && it.height() > 0 }
                    ?.minByOrNull { it.top }
                if (statusBarPx > 0 || cutout != null) {
                    val measured = geometryFrom(
                        if (statusBarPx > 0) statusBarPx else autoGeometry().statusBarHeightPx,
                        cutout,
                    )
                    if (measured != autoGeometryCache) {
                        autoGeometryCache = measured
                        applyProgress()
                    }
                }
            }
            insets
        }
        drawRoot = root
        touchView = buildTouchView()
        // Force the next refresh to repaint text, cover and glyph.
        lastTitle = ""
        lastSubtitle = ""
        lastLyric = ""
        lastLyricKey = ""
        lastNextLyric = ""
        lastPlaying = null
        applyProgress()
        if (wasAdded) addWindows()
    }

    /**
     * The capsule: cover left of the camera, waveform coloured from the
     * cover right of it, and the camera's own black between them. The
     * Lyrics preset gives the middle to the line being sung instead, and
     * Compact narrows the whole capsule. White on AMOLED black in either
     * appearance.
     */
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

    /**
     * The card the capsule opens into: cover, title and artist with the
     * close mark; the running synced lyric; the seek bar with its times;
     * and previous, play or pause, and next. It stays open until a drag up,
     * a tap outside, the close mark, or another app's notification folds it
     * back. The close mark never dismisses the island. Tapping the cover
     * opens the app. The controls are drawn here but touched through the
     * touch window, which forwards taps by position; see [handleTouch].
     */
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
        closeButton = transportButton(R.drawable.ic_island_close, palette, 34f * scale).apply {
            contentDescription = context.getString(R.string.dynamic_island_collapse)
            layoutParams = LinearLayout.LayoutParams(dp(34f * scale), dp(34f * scale))
                .apply { marginStart = dp(4f * scale) }
        }
        header.addView(closeButton)
        box.addView(header)

        if (style.showLyric) {
            // Exactly one lyric line, reserved whether the sung line needs
            // it or not, so the card is never taller than its content and
            // its height never jumps as lines change under the karaoke.
            lyricView = TextView(context).apply {
                setTextColor(palette.onBackground)
                textSize = style.lyricFontSizeSp * scale
                typeface = lyricTypeface(style, bold = true)
                minLines = 1
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(12f * scale) }
            }
            box.addView(lyricView)
        } else {
            lyricView = null
        }
        nextLyricView = null

        if (style.showProgress) {
            seekView = SeekView(context).apply {
                trackColor = Color.argb(51, 128, 128, 128)
                progressColor = palette.accent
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

    /**
     * Places the island for the current [progress] and moves the touch
     * window to stay exactly over it. The draw window itself is never
     * resized, so no frame is ever shown at the wrong size: the centre of
     * the island stays anchored over the camera while its bounds grow.
     */
    private fun applyProgress() {
        val settings = DynamicIslandPreferences.settings.value
        val island = islandBox ?: return
        val p = progress.coerceIn(0f, 1f)
        val (capsuleWidthDp, capsuleHeightDp) = capsuleSizeDp(settings)
        val widthPx = lerp(dp(capsuleWidthDp), dp(expandedWidthDp(settings)), p)
        val heightPx = lerp(dp(capsuleHeightDp), expandedHeightPx(settings), p)

        val bottom = settings.position == DynamicIslandPosition.BOTTOM_CENTER
        val auto = autoGeometry()
        // The capsule anchors on the camera, corrected by the manual
        // offset; the full-width card anchors on the screen itself, so
        // opening never leaves it clipped against one edge by a cutout
        // that sits off centre.
        val capsuleAnchorX = when (settings.position) {
            DynamicIslandPosition.TOP_LEFT -> dp(12f) + widthPx / 2
            DynamicIslandPosition.TOP_RIGHT -> screenWidthPx() - dp(12f) - widthPx / 2
            DynamicIslandPosition.BOTTOM_CENTER ->
                screenWidthPx() / 2 + dp(settings.calibrationOffsetXDp)
            DynamicIslandPosition.TOP_CENTER ->
                auto.centerXPx + dp(settings.calibrationOffsetXDp) +
                    dp(settings.mini.offsetXDp)
        }
        val anchorX = lerp(
            capsuleAnchorX,
            screenWidthPx() / 2 + dp(settings.expanded.offsetXDp),
            p,
        )
        // At rest the capsule keeps the clock's and the status icons'
        // corners clear even if the camera sits off centre; as it opens
        // into the full-width card that reserve relaxes to the card's own
        // slim margin.
        val minLeft = if (settings.position == DynamicIslandPosition.TOP_CENTER) {
            lerp(dp(SIDE_RESERVE_DP), dp(8f), p)
        } else {
            dp(8f)
        }
        val maxLeft = screenWidthPx() - widthPx - minLeft
        val left = if (maxLeft >= minLeft) {
            (anchorX - widthPx / 2).coerceIn(minLeft, maxLeft)
        } else {
            ((screenWidthPx() - widthPx) / 2).coerceAtLeast(0)
        }
        val capsuleTop = auto.topPx + dp(settings.calibrationOffsetYDp) +
            dp(settings.mini.offsetYDp)
        val top = if (bottom) {
            // The draw window is anchored to the bottom for this legacy
            // position, so the island rests at its lower edge.
            drawWindowHeightPx(settings) - heightPx - dp(settings.calibrationOffsetYDp)
        } else {
            // The card grows down from the capsule's own line, settling a
            // touch below the screen's top edge as it reaches full width.
            lerp(
                capsuleTop,
                maxOf(capsuleTop, dp(6f)) + dp(settings.expanded.offsetYDp),
                p,
            )
        }.coerceAtLeast(0)

        val params = island.layoutParams as FrameLayout.LayoutParams
        if (params.width != widthPx || params.height != heightPx ||
            params.leftMargin != left || params.topMargin != top
        ) {
            params.width = widthPx
            params.height = heightPx
            params.leftMargin = left
            params.topMargin = top
            island.layoutParams = params
        }

        // Jelly: a spring overshoot stretches the island a little past its
        // resting form, then settles. Layout stays clamped; only the
        // drawing scales.
        val overshoot = progress - p
        island.scaleX = 1f + overshoot * 0.05f
        island.scaleY = 1f + overshoot * 0.08f
        island.pivotX = widthPx / 2f
        island.pivotY = 0f

        val miniPalette = palette(settings.mini)
        val expandedPalette = palette(settings.expanded)
        islandBackground.shape = GradientDrawable.RECTANGLE
        islandBackground.setColor(
            ColorUtils.blendARGB(miniPalette.background, expandedPalette.background, p),
        )
        island.alpha = lerp(settings.mini.opacity, settings.expanded.opacity, p)
        fun stateRadius(style: IslandStateStyle, autoRadius: Float): Float =
            if (style.radiusDp >= 0f) dp(style.radiusDp).toFloat() else autoRadius
        val capsuleRadius = stateRadius(settings.mini, heightPx / 2f)
        val expandedRadius = stateRadius(
            settings.expanded, dp(30f * settings.sizeScale).toFloat(),
        )
        val radius = lerp(capsuleRadius, expandedRadius, p)
        val shape = if (p < 0.5f) settings.mini.shape else settings.expanded.shape
        islandBackground.cornerRadii = when {
            shape == IslandShape.CUTOUT && p < 0.5f -> {
                // Teardrop: nearly square top corners hugging the cutout,
                // fully round below. It relaxes into the card's radius as
                // the island opens.
                val topRadius = lerp(dp(6f).toFloat(), radius, p * 2f)
                floatArrayOf(
                    topRadius, topRadius, topRadius, topRadius,
                    radius, radius, radius, radius,
                )
            }
            shape == IslandShape.ROUNDED -> {
                val rounded = minOf(radius, dp(18f).toFloat())
                FloatArray(8) { rounded }
            }
            else -> FloatArray(8) { radius }
        }
        val glass = settings.mini.liquidGlass || settings.expanded.liquidGlass
        if (glass || p > 0.02f) {
            val strokeAlpha = if (glass) 90 else (38 * p).roundToInt()
            islandBackground.setStroke(
                dp(1f),
                Color.argb(strokeAlpha, 255, 255, 255),
            )
        } else {
            islandBackground.setStroke(0, Color.TRANSPARENT)
        }
        island.clipToOutline = true
        island.outlineProvider = roundedOutline(radius)
        island.invalidateOutline()

        capsuleBox?.apply {
            alpha = (1f - p * 1.6f).coerceIn(0f, 1f)
            visibility = if (p > 0.98f) View.GONE else View.VISIBLE
        }
        expandedBox?.apply {
            alpha = ((p - 0.25f) / 0.6f).coerceIn(0f, 1f)
            visibility = if (p < 0.02f) View.GONE else View.VISIBLE
            scaleX = 0.94f + 0.06f * p
            scaleY = 0.94f + 0.06f * p
            pivotX = widthPx / 2f
            pivotY = 0f
        }
        syncDrawWindowHeight(settings)
        syncTouchWindow(left, top, widthPx, heightPx, settings)
        touchView?.contentDescription = context.getString(
            if (expanded) R.string.dynamic_island_collapse else R.string.dynamic_island_expand,
        )
    }

    private fun lerp(from: Int, to: Int, fraction: Float): Int =
        (from + (to - from) * fraction).roundToInt()

    private fun lerp(from: Float, to: Float, fraction: Float): Float =
        from + (to - from) * fraction

    /** Springs the island open or shut, honouring the animation settings. */
    private fun animateTo(target: Float) {
        animator?.cancel()
        expanded = target > 0.5f
        val settings = DynamicIslandPreferences.settings.value
        val systemScale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        if (settings.reduceAnimation || systemScale == 0f) {
            progress = target
            applyProgress()
            refresh()
            return
        }
        // The spring belongs to the state being entered: opening uses the
        // expanded card's duration and elasticity, folding the pill's.
        val targetStyle = if (target > 0.5f) settings.expanded else settings.mini
        val distance = abs(target - progress).coerceIn(0.15f, 1f)
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = (targetStyle.animationDurationMs * distance * systemScale)
                .roundToInt().coerceAtLeast(60).toLong()
            interpolator = if (targetStyle.animationElasticity > 0.03f) {
                OvershootInterpolator(targetStyle.animationElasticity * 2.6f)
            } else {
                DecelerateInterpolator(1.6f)
            }
            addUpdateListener { animation ->
                progress = animation.animatedValue as Float
                applyProgress()
            }
            start()
        }
        refresh()
    }

    // ---- Windows ----------------------------------------------------------

    /**
     * Fixed height of the draw window: tall enough for the open card at its
     * calibrated resting place, and never changed while the island morphs.
     */
    private fun drawWindowHeightPx(settings: DynamicIslandSettings): Int =
        autoGeometry().topPx +
            dp(settings.calibrationOffsetYDp.coerceAtLeast(0f)) +
            dp(settings.mini.offsetYDp.coerceAtLeast(0f)) +
            dp(settings.expanded.offsetYDp.coerceAtLeast(0f)) +
            expandedHeightPx(settings) + dp(48f)

    private fun drawWindowParams(settings: DynamicIslandSettings): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            drawWindowHeightPx(settings),
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                // Touches pass straight through to the app underneath; the
                // touch window over the island is the only thing touched.
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = if (settings.position == DynamicIslandPosition.BOTTOM_CENTER) {
                Gravity.BOTTOM or Gravity.START
            } else {
                Gravity.TOP or Gravity.START
            }
            x = 0
            y = 0
        }

    private fun touchWindowParams(
        settings: DynamicIslandSettings,
    ): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            dp(capsuleSizeDp(settings).first),
            dp(capsuleSizeDp(settings).second),
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                // A touch anywhere else folds the open card back into its
                // pill on both host paths; the accessibility signal is
                // only a second witness on the fallback path.
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

    private fun syncDrawWindowHeight(settings: DynamicIslandSettings) {
        if (!drawAdded) return
        val root = drawRoot ?: return
        val params = root.layoutParams as? WindowManager.LayoutParams ?: return
        val needed = drawWindowHeightPx(settings)
        if (params.height != needed) {
            params.height = needed
            runCatching { windowManager.updateViewLayout(root, params) }
        }
    }

    private fun addWindows() {
        if (drawAdded) return
        val settings = DynamicIslandPreferences.settings.value
        val root = drawRoot ?: run { rebuild(); drawRoot } ?: return
        val touch = touchView ?: return
        val drawOk = runCatching {
            windowManager.addView(root, drawWindowParams(settings))
        }.isSuccess
        if (!drawOk) return
        drawAdded = true
        val params = touchWindowParams(settings)
        touchParams = params
        touchAdded = runCatching { windowManager.addView(touch, params) }.isSuccess
        if (!touchAdded) {
            // Without its touch window the island would be a picture the
            // listener cannot fold; take both down rather than strand it.
            removeWindows()
            return
        }
        applyProgress()
    }

    private fun removeWindows() {
        animator?.cancel()
        touchView?.let { if (touchAdded) runCatching { windowManager.removeView(it) } }
        touchAdded = false
        drawRoot?.let { if (drawAdded) runCatching { windowManager.removeView(it) } }
        drawAdded = false
    }

    /**
     * Moves the invisible touch window to sit exactly over the island. This
     * runs on every animation frame; the draw window is untouched, which is
     * what keeps the morph free of jumps.
     */
    private fun syncTouchWindow(
        left: Int,
        top: Int,
        widthPx: Int,
        heightPx: Int,
        settings: DynamicIslandSettings,
    ) {
        if (!touchAdded) return
        val touch = touchView ?: return
        val params = touchParams ?: return
        // For the legacy bottom position the draw window is bottom-anchored,
        // so the island's screen top is measured from the screen's foot.
        val screenTop = if (settings.position == DynamicIslandPosition.BOTTOM_CENTER) {
            context.resources.displayMetrics.heightPixels -
                drawWindowHeightPx(settings) + top
        } else {
            top
        }
        if (params.x == left && params.y == screenTop &&
            params.width == widthPx && params.height == heightPx
        ) {
            return
        }
        params.x = left
        params.y = screenTop
        params.width = widthPx
        params.height = heightPx
        runCatching { windowManager.updateViewLayout(touch, params) }
    }

    // ---- Touch ------------------------------------------------------------

    /**
     * The invisible touch window's view. It carries every gesture, forwards
     * taps on the open card's controls by position, and offers the same
     * actions to accessibility services, since the drawn controls sit in a
     * touch-through window.
     */
    private fun buildTouchView(): View {
        val view = View(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = true
            contentDescription = context.getString(R.string.dynamic_island_expand)
        }
        attachTouch(view)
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
        return view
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

    /**
     * Gestures, all on the touch window: a tap opens the capsule; a drag
     * down opens it following the finger and a drag up folds it the same
     * way; a horizontal flick changes track; a tap outside, heard through
     * the accessibility service, or the close mark folds it back. Folding
     * never dismisses the island. On the open card, taps are forwarded to
     * the drawn controls by position and the seek bar scrubs under the
     * finger.
     */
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

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> {
                    // Tapped anywhere else: fold back into the pill, never
                    // disappear. The status bar either side of the island
                    // was never covered, so pulling the shade from the
                    // clock or the icons works exactly as it always did.
                    if (expanded) animateTo(0f)
                    true
                }
                MotionEvent.ACTION_DOWN -> {
                    animator?.cancel()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downTime = event.eventTime
                    startProgress = progress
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
                            IslandFlickAction.EXPAND_COLLAPSE ->
                                animateTo(if (expanded) 0f else 1f)
                            IslandFlickAction.PLAY_PAUSE -> togglePlayPause()
                            IslandFlickAction.NONE -> Unit
                        }
                        view.performHapticFeedback(
                            android.view.HapticFeedbackConstants.KEYBOARD_TAP,
                        )
                        return@setOnTouchListener true
                    }
                    // A pull well past fully open is a pull on the status
                    // bar itself: hand it to the shade, and step aside
                    // until the shade closes. The status bar either side
                    // of the capsule was never covered, so an ordinary
                    // shade pull from the clock or the icons works as it
                    // always did; this only covers the capsule's own span.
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
                    }
                    if (dragging) {
                        // The island follows the finger: a full drag of
                        // about 140dp carries it from capsule to card.
                        progress = (startProgress + dy / dp(140f)).coerceIn(0f, 1f)
                        expanded = progress > 0.5f
                        applyProgress()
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
                    when {
                        shadePulled -> Unit
                        scrubbing -> {
                            scrubbing = false
                            if (lastDurationMs > 0L) {
                                controller?.seekTo(
                                    (scrubFraction * lastDurationMs).toLong(),
                                )
                            }
                            refresh()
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
                            animateTo(target)
                        }
                        isTap && !expanded -> performTapAction()
                        isTap -> handleCardTap(event.x, event.y)
                        else -> animateTo(if (expanded) 1f else 0f)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.recycle()
                    velocityTracker = null
                    scrubbing = false
                    animateTo(if (startProgress > 0.5f) 1f else 0f)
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
        refresh()
    }

    /** Forwards a tap on the open card to the control drawn under it. */
    private fun handleCardTap(x: Float, y: Float) {
        when {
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
        refresh()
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
        val settings = DynamicIslandPreferences.settings.value
        if (!settings.enabled) {
            expanded = false
            progress = 0f
            removeWindows()
            return
        }
        val player = controller
        val item = player?.currentMediaItem
        val song = item?.toSong()
        val mediaId = item?.mediaId
        if (mediaId != lastMediaId) {
            lastMediaId = mediaId
            lyrics = null
            lyricsCheckedFor = null
            coverBitmap = null
            coverForMediaId = null
            artworkColor = Color.WHITE
            lastTitle = ""
            lastSubtitle = ""
            lastLyric = ""
            lastLyricKey = ""
            lastNextLyric = ""
            lastPlaying = null
        }
        val playing = player?.playWhenReady == true &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        val stopped = player?.playbackState == Player.STATE_ENDED ||
            player?.playbackState == Player.STATE_IDLE
        // Nothing here runs on a timer. The open card stays open for as long
        // as the listener leaves it open, paused or not, so the lyric can be
        // read; folding it always lands on the capsule. The island goes only
        // when playback stops, when the toggle is turned off, or while
        // LilyBloom itself is in front.
        val shouldShow = song != null &&
            !stopped &&
            !shadeHidden &&
            !DynamicIslandController.appForeground.value
        if (!shouldShow) {
            if (song == null || stopped) {
                expanded = false
                progress = 0f
            }
            removeWindows()
            return
        }
        if (drawRoot == null) rebuild()
        if (!drawAdded) addWindows()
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
    }

    // Playback position interpolation: the controller's reported position
    // can step in coarse increments, which made the karaoke light jump.
    // Between reports the position is extrapolated on the frame clock at
    // the player's own speed, and re-anchored whenever a report disagrees
    // by more than a beat (a seek, a stall, a track change).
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
            headerTitle?.text = song.title
        }
        if (song.artist != lastSubtitle) {
            lastSubtitle = song.artist
            headerArtist?.text = song.artist
        }
        val lyricText = lyric?.takeIf { it.isNotBlank() }
            ?: if (lyricsCheckedFor == song.videoId && lyrics.isNullOrEmpty()) {
                context.getString(R.string.dynamic_island_no_lyrics)
            } else {
                ""
            }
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
            val icon = if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            val label = context.getString(if (playing) R.string.pause else R.string.play)
            bigPlayPauseButton?.setImageResource(icon)
            bigPlayPauseButton?.contentDescription = label
            waveformView?.playing = playing
            expandedWaveformView?.playing = playing
        }
        waveformView?.barColor = artworkColor
        expandedWaveformView?.barColor = artworkColor
        coverBitmap?.let { bitmap ->
            coverView?.setImageBitmap(bitmap)
            headerCover?.setImageBitmap(bitmap)
        }
        if (!scrubbing && seekView != null) {
            val fraction = if (durationMs > 0L) {
                (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            } else {
                0f
            }
            seekView?.fraction = fraction
            elapsedView?.text = formatTime(positionMs)
            remainingView?.text = if (durationMs > 0L) {
                "-" + formatTime((durationMs - positionMs).coerceAtLeast(0L))
            } else {
                ""
            }
        }
    }

    private fun paintTimes(fraction: Float) {
        if (lastDurationMs <= 0L) return
        val positionMs = (fraction * lastDurationMs).toLong()
        elapsedView?.text = formatTime(positionMs)
        remainingView?.text = "-" + formatTime(lastDurationMs - positionMs)
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = ms / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return "%d:%02d".format(java.util.Locale.ROOT, minutes, seconds)
    }

    private fun loadCoverIfNeeded(song: Song) {
        if (coverForMediaId == song.videoId) return
        coverForMediaId = song.videoId
        val url = song.thumbnailUrl ?: return
        scope.launch {
            val request = ImageRequest.Builder(context)
                .data(url.artworkAt(COVER_PX) ?: url)
                .size(COVER_PX)
                .allowHardware(false)
                .build()
            val result = runCatching {
                SingletonImageLoader.get(context).execute(request)
            }.getOrNull()
            val bitmap = (result as? SuccessResult)?.image?.toBitmap()
            if (bitmap != null && lastMediaId == song.videoId) {
                coverBitmap = bitmap
                artworkColor = dominantArtworkColor(bitmap)
                coverView?.setImageBitmap(bitmap)
                headerCover?.setImageBitmap(bitmap)
                waveformView?.barColor = artworkColor
                expandedWaveformView?.barColor = artworkColor
                seekView?.progressColor = artworkColor
            }
        }
    }

    /**
     * A representative colour from the cover for the waveform: the average
     * of its saturated, mid-bright pixels, lifted so it reads on black.
     * Falls back to white for a monochrome cover.
     */
    private fun dominantArtworkColor(bitmap: Bitmap): Int {
        val sample = runCatching {
            Bitmap.createScaledBitmap(bitmap, 24, 24, true)
        }.getOrNull() ?: return Color.WHITE
        var red = 0L
        var green = 0L
        var blue = 0L
        var count = 0L
        val hsl = FloatArray(3)
        for (x in 0 until sample.width) {
            for (y in 0 until sample.height) {
                val pixel = sample.getPixel(x, y)
                ColorUtils.colorToHSL(pixel, hsl)
                if (hsl[1] > 0.25f && hsl[2] in 0.18f..0.85f) {
                    red += Color.red(pixel)
                    green += Color.green(pixel)
                    blue += Color.blue(pixel)
                    count++
                }
            }
        }
        if (count == 0L) return Color.WHITE
        val average = Color.rgb(
            (red / count).toInt(),
            (green / count).toInt(),
            (blue / count).toInt(),
        )
        ColorUtils.colorToHSL(average, hsl)
        hsl[1] = hsl[1].coerceAtLeast(0.55f)
        hsl[2] = hsl[2].coerceIn(0.55f, 0.72f)
        return ColorUtils.HSLToColor(hsl)
    }

    // ---- Lyrics -----------------------------------------------------------

    /** The line being sung at [positionMs] and the next sung line after it. */
    private fun currentLyricLines(positionMs: Long): Pair<LyricLine?, LyricLine?> {
        val lines = lyrics ?: return null to null
        if (lines.none { it.timeMs > 0L }) return null to null
        val at = positionMs + AppSettings.lyricsOffsetMs.value
        var currentIndex = -1
        for ((index, line) in lines.withIndex()) {
            if (line.timeMs <= at) {
                if (line.text.isNotBlank()) currentIndex = index
            } else {
                break
            }
        }
        if (currentIndex < 0) {
            // The vocal has not reached the first line yet; it is the next.
            return null to lines.firstOrNull { it.text.isNotBlank() }
        }
        val next = lines.drop(currentIndex + 1).firstOrNull { it.text.isNotBlank() }
        return lines[currentIndex] to next
    }

    /**
     * [line] as karaoke at [positionMs]: the sung part lit, the rest
     * muted, the word being sung right now bold. Word-timed providers
     * (rich sync, TTML) drive it through [LyricLine.revealedChars], so the
     * light travels word by word and syllable by syllable on the song's
     * own clock; a line-timed source shares the line's span between its
     * characters, which still walks the line in time with the singing
     * rather than sitting static until the next line lands. The second
     * value is how many characters are sung, the repaint key.
     */
    private fun karaokeText(
        line: LyricLine,
        nextLine: LyricLine?,
        positionMs: Long,
        palette: IslandPalette,
    ): Pair<CharSequence, Int> {
        val at = positionMs + AppSettings.lyricsOffsetMs.value
        val text = line.text
        val sungChars: Float = if (line.words.isNotEmpty()) {
            line.revealedChars(at)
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
        if (lyricsCheckedFor == song.videoId || lyricsJob?.isActive == true) return
        if (durationMs <= 0L && song.localUri == null) return
        lyricsCache[song.videoId]?.let { cached ->
            lyrics = cached
            lyricsCheckedFor = song.videoId
            return
        }
        if (lyricsCache.containsKey(song.videoId)) {
            lyrics = null
            lyricsCheckedFor = song.videoId
            return
        }
        val videoId = song.videoId
        lyricsJob = scope.launch {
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
            lyricsCache[videoId] = found
            if (lastMediaId == videoId) {
                lyrics = found
                lyricsCheckedFor = videoId
                lastLyric = ""
                lastLyricKey = ""
                lastNextLyric = ""
                refresh()
            }
        }
    }

    private companion object {
        const val POLL_MS = 400L
        const val EXPANDED_POLL_MS = 200L
        const val KARAOKE_POLL_MS = 16L
        const val CAPSULE_LYRIC_POLL_MS = 100L
        /** Status bar room kept clear on each side of the capsule, in dp. */
        const val SIDE_RESERVE_DP = 84f
        const val COVER_PLACEHOLDER = 0xFF26262B.toInt()
        const val COVER_PX = 256
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val ACTION_TOGGLE_EXPANDED = 0x4C49_0001
        const val ACTION_PLAY_PAUSE = 0x4C49_0002
        const val ACTION_PREVIOUS = 0x4C49_0003
        const val ACTION_NEXT = 0x4C49_0004
    }
}

/**
 * The capsule's waveform: five bars breathing while music plays, resting
 * low while it is paused, coloured from the cover. It is a suggestion of
 * the music, not a meter; no audio is ever sampled for it.
 */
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

/**
 * The open card's seek bar: a slim track, the played portion in the
 * cover's colour, and a thumb. Drawn here and scrubbed through the touch
 * window; it takes no touches itself.
 */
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

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val centreY = height / 2f
        when (style) {
            IslandProgressStyle.THIN, IslandProgressStyle.THICK -> {
                val trackHeight = (if (style == IslandProgressStyle.THICK) 8f else 4f) * density
                val thumbRadius = (if (style == IslandProgressStyle.THICK) 9f else 7f) * density
                val left = thumbRadius
                val right = width - thumbRadius
                paint.color = trackColor
                canvas.drawRoundRect(
                    RectF(left, centreY - trackHeight / 2f, right, centreY + trackHeight / 2f),
                    trackHeight / 2f,
                    trackHeight / 2f,
                    paint,
                )
                val thumbX = left + (right - left) * fraction
                paint.color = progressColor
                if (thumbX > left) {
                    canvas.drawRoundRect(
                        RectF(left, centreY - trackHeight / 2f, thumbX, centreY + trackHeight / 2f),
                        trackHeight / 2f,
                        trackHeight / 2f,
                        paint,
                    )
                }
                canvas.drawCircle(thumbX, centreY, thumbRadius, paint)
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
