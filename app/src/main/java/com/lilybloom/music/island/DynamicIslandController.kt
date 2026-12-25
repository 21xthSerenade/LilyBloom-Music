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

/** Knowing whether LilyBloom itself is on screen. */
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

    /** Prepares the island on app launch: loads its preferences. */
    fun ensureStarted(context: Context) {
        val app = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { ensureStarted(app) }
            return
        }
        prepare(app)
        runCatching { syncOverlayEngine(app) }
    }

    /** The preparation an engine may ask for from its own start. */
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

    /** The island was turned off in Settings. */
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
            schedulePermissionRetry(app, permissionRetryAttempt + 1)
        }
    }

    private fun schedulePermissionRetry(app: Context, attempt: Int) {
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
internal data class IslandPalette(
    val background: Int,
    val onBackground: Int,
    val muted: Int,
    val accent: Int,
)
