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

/** LilyBloom's Dynamic Island: one overlay window that draws the island and receives its. */
internal class DynamicIslandEngine(
    internal val context: Context,
    /** Opens the notification shade; supplied by the accessibility service. */
    internal val openShade: () -> Unit = {},
    /** The window type both island windows use: the accessibility overlay on the fallback. */
    internal val windowType: Int = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    /** False on the system overlay path, which cannot open the shade. */
    internal val shadeSupported: Boolean = true,
) {

    internal val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate +
            CoroutineExceptionHandler { _, _ -> },
    )
    internal val handler = Handler(Looper.getMainLooper())

    private var started = false
    internal var destroyed = false
    internal val windowManager: WindowManager =
        context.getSystemService(WindowManager::class.java)

    internal var windowRoot: FrameLayout? = null
    internal var windowParams: WindowManager.LayoutParams? = null
    internal var windowAdded = false

    internal var probeView: View? = null
    internal var probeAdded = false

    internal var islandLeft = 0
    internal var islandTop = 0
    internal var islandWidthPx = 0
    internal var islandHeightPx = 0

    internal var islandBox: FrameLayout? = null
    internal var capsuleBox: LinearLayout? = null
    internal var expandedBox: LinearLayout? = null
    internal val islandBackground = IslandBackgroundDrawable()

    /** 0 is the capsule, 1 is the open card. */
    internal var progress = 0f

    internal var expanded = false
    internal var morphRunning = false

    /** Tween endpoints and length; a reversal restarts from [morphFrom]. */
    internal var morphFrom = 0f
    internal var morphTarget = 0f
    internal var morphDurationMs = 0f

    /** When the running morph was asked for, on the frame clock. */
    internal var morphStartNanos = 0L

    /** True while the content boxes ride hardware layers; see [setMorphLayers]. */
    internal var morphLayersActive = false

    /** Cached morph endpoints; see [morphGeometry]. */
    internal var morphGeometryCache: MorphGeometry? = null

    /** Reused every frame so the morph allocates no radii array. */
    internal val morphCornerRadii = FloatArray(8)

    /** Corner radius the island outline (clip and shadow) currently uses. */
    internal var morphOutlineRadiusPx = 0f
    internal val islandOutlineProvider = object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, morphOutlineRadiusPx)
        }
    }

    internal var lastAppliedProgress = Float.NaN
    internal var lastAppliedGeometry: MorphGeometry? = null
    internal var lastAppliedIsland: FrameLayout? = null
    internal var lastAppliedExpanded: Boolean? = null
    internal var lastAppliedWindowAdded: Boolean? = null
    internal var lastAppliedShadeHidden: Boolean? = null
    internal var lastAppliedIdleHidden: Boolean? = null
    internal var lastAppliedForeground: Boolean? = null
    internal var lastAppliedWidthPx = -1
    internal var lastAppliedHeightPx = -1
    internal var lastAppliedOutlineRadiusPx = -1f

    /** Coalesces drag moves onto the frame clock; see [attachTouch]. */
    internal var dragApplyPending = false
    internal val dragApplyCallback = Choreographer.FrameCallback {
        dragApplyPending = false
        if (!destroyed) applyProgress()
    }

    /** One tween step per display frame; see [animateTo]. */
    internal val morphFrameCallback = Choreographer.FrameCallback { frameTimeNanos ->
        onMorphFrame(frameTimeNanos)
    }

    internal var lastPaintedCoverBitmap: Bitmap? = null
    internal var lastElapsedText: String? = null
    internal var lastRemainingText: String? = null

    /** System animator scale, re-read at most twice a second. */
    internal var cachedAnimatorScale = 1f
    internal var cachedAnimatorScaleAtMs = 0L

    /** The expanded card's aurora drift; null while it must not run. */
    internal var auroraAnimator: ValueAnimator? = null

    /** Bumped whenever an animation is superseded or grabbed. */
    internal var animationGeneration = 0
    internal val settleToken = Any()

    internal var controller: MediaController? = null
    internal var controllerFuture:
        com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    internal var lastMediaId: String? = null
    internal var lastTitle = ""
    internal var lastHeaderTitle = ""
    internal var lastSubtitle = ""
    internal var lastLyric = ""
    internal var lastPlaying: Boolean? = null
    internal var coverForMediaId: String? = null
    internal var coverBitmap: Bitmap? = null
    internal var artworkColor = Color.WHITE

    /** Covers already decoded for the tracks around the current one. */
    internal val coverCache =
        object : LinkedHashMap<String, CachedCover>(6, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, CachedCover>,
            ) = size > 6
        }

    /** The playing cover's palette, for the expanded card's aurora. */
    internal var artworkPalette: List<Int> = emptyList()
    internal val coverInFlight = mutableSetOf<String>()
    internal val coverAttemptAtMs = mutableMapOf<String, Long>()

    /** When the current track started, for cover retry priority. */
    internal var lastTrackChangeAtMs = 0L

    /** Neighbour set last prefetched, so polling does not repeat it. */
    internal var lastPrefetchKey: String? = null

    internal var lyrics: List<LyricLine>? = null
    internal var lyricsCheckedFor: String? = null

    /** The last lyric line actually shown. */
    internal var retainedLyricText = ""

    /** One fetch per track, so a slow fetch never blocks the next track. */
    internal val lyricsJobs = mutableMapOf<String, Job>()
    internal val lyricsCache = object : LinkedHashMap<String, List<LyricLine>?>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LyricLine>?>) =
            size > 8
    }

    internal var coverView: ImageView? = null
    internal var capsuleTitleView: TextView? = null
    internal var waveformView: WaveformView? = null
    internal var expandedWaveformView: WaveformView? = null
    internal var headerCover: ImageView? = null
    internal var headerTitle: TextView? = null
    internal var headerArtist: TextView? = null
    internal var closeButton: ImageButton? = null
    internal var floatingButton: ImageButton? = null
    internal var previousButton: ImageButton? = null
    internal var bigPlayPauseButton: ImageButton? = null
    internal var nextButton: ImageButton? = null
    internal var lyricView: TextView? = null
    internal var nextLyricView: TextView? = null
    internal var lastLyricKey = ""
    internal var lastNextLyric = ""

    /** True while the notification shade is open and the island is hidden. */
    internal var shadeHidden = false

    /** Idle auto-hide: when playback paused or stopped (elapsed realtime). */
    internal var idleSinceMs: Long? = null
    internal var idleHidden = false

    /** The track last seen playing or paused on screen. */
    internal var idleEligibleMediaId: String? = null

    /** Automatic capsule geometry, cached until the display changes. */
    internal var autoGeometryCache: AutoGeometry? = null
    internal var seekView: SeekView? = null
    internal var elapsedView: TextView? = null
    internal var remainingView: TextView? = null
    internal var lastBuiltSettings: DynamicIslandSettings? = null

    internal var cachedExpandedHeightPx: Int? = null
    internal var scrubbing = false
    internal var scrubFraction = 0f
    internal var lastDurationMs = 0L

    private val poll = object : Runnable {
        override fun run() {
            if (destroyed) return
            runCatching { refresh() }
            val interval = when {
                shadeHidden -> POLL_MS
                morphRunning -> MORPH_POLL_MS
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

    internal val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (!destroyed) runCatching { refresh() }
        }
    }

    private val notificationCallback: () -> Unit = { collapse() }

    /** Starts the engine once. */
    fun start(): Boolean {
        if (started) return true
        if (destroyed) return false
        started = true
        return runCatching {
            DynamicIslandPreferences.load(context)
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

    /** The only use made of accessibility events. */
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

    /** The capsule's automatic resting geometry: where the camera is. */
    internal data class AutoGeometry(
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

    /** The morph's two resting states, computed once and reused on every frame: bounds. */
    internal class MorphGeometry(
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

    /** Lays the window out into the display cutout. */
    internal fun WindowManager.LayoutParams.applyCutoutMode() {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ->
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    internal var positionAnchorMs = 0L
    internal var positionAnchorAtMs = 0L
    internal var positionAnchorMediaId: String? = null

    internal companion object {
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

        /** Settle at once when this close to the target (sub-pixel). */
        const val MORPH_SETTLE_EPSILON = 0.0015f
        /** Minimum gap between cover fetch attempts for one track. */
        const val COVER_RETRY_MS = 8_000L
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"
        const val ACTION_TOGGLE_EXPANDED = 0x4C49_0001
        const val ACTION_PLAY_PAUSE = 0x4C49_0002
        const val ACTION_PREVIOUS = 0x4C49_0003
        const val ACTION_NEXT = 0x4C49_0004
    }
}
