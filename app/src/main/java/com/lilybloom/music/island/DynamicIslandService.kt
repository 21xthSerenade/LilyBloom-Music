package com.lilybloom.music.island

import android.app.Activity
import android.app.Application
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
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
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Starting and stopping the island, and knowing whether LilyBloom itself is
 * on screen.
 *
 * The service is only ever started from the foreground (the Settings toggle,
 * or [MainActivity] coming up with the island already enabled): a plain
 * started service cannot be launched from the background, and there is no
 * reason to fight that rule when the island's whole job begins with the
 * listener choosing it in Settings. Once running it stays resident while
 * enabled, binding the media session and showing or hiding its window as
 * playback comes and goes; the playback foreground service keeps the process
 * alive for exactly as long as there is music to show.
 */
object DynamicIslandController {

    private val _appForeground = MutableStateFlow(false)

    /** True while any LilyBloom activity is started, so the island can step aside. */
    val appForeground: StateFlow<Boolean> = _appForeground.asStateFlow()

    @Volatile
    private var watchingForeground = false

    fun canDrawOverlays(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    /** The system screen where the overlay permission is granted or refused. */
    fun overlayPermissionIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            android.net.Uri.parse("package:" + context.packageName),
        )

    /**
     * Starts the island service when it is enabled and permitted. Safe to
     * call on every app launch; a no-op otherwise, and never a gate: refusing
     * the permission simply leaves the island off.
     */
    fun ensureStarted(context: Context) {
        val app = context.applicationContext
        DynamicIslandPreferences.load(app)
        watchForeground(app)
        if (DynamicIslandPreferences.settings.value.enabled && canDrawOverlays(app)) {
            runCatching { app.startService(Intent(app, DynamicIslandService::class.java)) }
        }
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        runCatching { app.stopService(Intent(app, DynamicIslandService::class.java)) }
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
 * LilyBloom's Dynamic Island: a long black pill resting on the status bar's
 * own line, centred between the clock and the status icons, while music
 * plays above other apps. It carries the cover, the title or the line being
 * sung, and play/pause. A tap opens it downward into a black card: cover,
 * title, artist, transport, the running lyric, and the progress bar along
 * the bottom.
 *
 * The expanded card stays open for as long as the listener leaves it open,
 * so the lyric can be read without it folding itself away on a timer. A tap
 * outside it folds it back into the pill, and so does another app's
 * notification when the optional notification access has been granted. It
 * hides while LilyBloom itself is in front, lingers only a few seconds
 * after a pause in its pill form, and vanishes when playback stops.
 * Without the overlay permission it simply never appears.
 */
class DynamicIslandService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private var root: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var windowAdded = false

    private var controller: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    private var expanded = false
    private var pausedSinceMs: Long? = null
    private var lastMediaId: String? = null
    private var lastTitle = ""
    private var lastSubtitle = ""
    private var lastLyric = ""
    private var lastPlaying: Boolean? = null
    private var coverForMediaId: String? = null
    private var coverBitmap: Bitmap? = null

    private var lyrics: List<LyricLine>? = null
    private var lyricsCheckedFor: String? = null
    private var lyricsJob: Job? = null
    private val lyricsCache = object : LinkedHashMap<String, List<LyricLine>?>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LyricLine>?>) =
            size > 8
    }

    // Views of the current build of the island; rebuilt when settings change.
    private var coverView: ImageView? = null
    private var titleView: TextView? = null
    private var lyricView: TextView? = null
    private var playPauseButton: ImageButton? = null
    private var progressBar: ProgressBar? = null
    private var elapsedView: TextView? = null
    private var remainingView: TextView? = null
    private var lastBuiltSettings: DynamicIslandSettings? = null
    private var expandedBox: LinearLayout? = null
    private var collapsedBox: LinearLayout? = null

    private val poll = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, POLL_MS)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh()
        }
    }

    // Another app's notification folds the expanded island back into its
    // pill, so the two never fight for the top of the screen. Only ever
    // invoked when the optional notification access has been granted.
    private val notificationCallback: () -> Unit = {
        if (expanded) setExpanded(false)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DynamicIslandPreferences.load(this)
        windowManager = getSystemService(WindowManager::class.java)
        DynamicIslandNotificationSignal.onNotificationPosted = notificationCallback
        connectController()
        scope.launch {
            DynamicIslandPreferences.settings.collect { settings ->
                if (!settings.enabled) {
                    stopSelf()
                } else if (lastBuiltSettings?.copy(edgeOffsetDp = settings.edgeOffsetDp) == settings) {
                    // A drag only moved the island; rebuilding mid-gesture
                    // would drop the touch that is moving it.
                    updateWindowPosition()
                } else {
                    rebuild()
                    refresh()
                }
            }
        }
        scope.launch {
            DynamicIslandController.appForeground.collect { refresh() }
        }
        scope.launch {
            AppSettings.themeMode.collect { rebuild(); refresh() }
        }
        handler.post(poll)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!DynamicIslandPreferences.settings.value.enabled ||
            !DynamicIslandController.canDrawOverlays(this)
        ) {
            stopSelf()
            return START_NOT_STICKY
        }
        refresh()
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        rebuild()
        refresh()
    }

    override fun onDestroy() {
        if (DynamicIslandNotificationSignal.onNotificationPosted === notificationCallback) {
            DynamicIslandNotificationSignal.onNotificationPosted = null
        }
        handler.removeCallbacks(poll)
        lyricsJob?.cancel()
        scope.cancel()
        removeWindow()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }

    private fun connectController() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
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
            ContextCompat.getMainExecutor(this),
        )
    }

    // ---- Appearance -------------------------------------------------------

    private fun isDark(): Boolean = when (AppSettings.themeMode.value) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM ->
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
    }

    private fun palette(settings: DynamicIslandSettings): IslandPalette = when (settings.color) {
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
        // The default: pure AMOLED black with white text, in light and dark
        // mode alike. Fully opaque, so status icons behind the pill are
        // cleanly covered rather than ghosting through it.
        DynamicIslandColor.MONO ->
            IslandPalette(Color.BLACK, Color.WHITE, 0xB3FFFFFF.toInt(), Color.WHITE)
    }

    private fun dp(value: Float): Int =
        (value * resources.displayMetrics.density).roundToInt()

    // ---- View construction ------------------------------------------------

    private fun rebuild() {
        val settings = DynamicIslandPreferences.settings.value
        lastBuiltSettings = settings
        val palette = palette(settings)
        val scale = settings.sizeScale
        val wasAdded = windowAdded
        if (wasAdded) removeWindow()

        val island = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(if (expanded) 28f else 999f).toFloat()
                setColor(palette.background)
                setStroke(dp(1f), Color.argb(38, 255, 255, 255))
            }
            elevation = dp(10f).toFloat()
            // The pill is slim enough to sit on the status bar's line; the
            // card gets roomier padding as it opens downward.
            if (expanded) {
                setPadding(dp(14f * scale), dp(12f * scale), dp(14f * scale), dp(12f * scale))
            } else {
                setPadding(dp(8f * scale), dp(4f * scale), dp(8f * scale), dp(4f * scale))
            }
            contentDescription = getString(R.string.dynamic_island)
        }
        root = island
        collapsedBox = buildCollapsed(settings, palette, scale)
        expandedBox = buildExpanded(settings, palette, scale)
        island.addView(collapsedBox)
        island.addView(expandedBox)
        applyExpanded()
        attachTouch(island)
        // Force the next refresh to repaint text, cover and glyph.
        lastTitle = ""
        lastSubtitle = ""
        lastLyric = ""
        lastPlaying = null
        if (wasAdded) addWindow()
    }

    /**
     * The pill: a long capsule on the status bar's line, centred so the clock
     * on the left and the signal and battery on the right stay visible as far
     * as an overlay allows. Small cover, the title or the line being sung,
     * and play/pause; a tap anywhere else on it opens the card.
     */
    private fun buildCollapsed(
        settings: DynamicIslandSettings,
        palette: IslandPalette,
        scale: Float,
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            if (settings.preset != DynamicIslandPreset.COMPACT) {
                val screenDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
                // Long, but never so long that it swallows the clock and the
                // status icons whole on a narrow phone.
                val widthDp = minOf(300f * scale, screenDp - 132f).coerceAtLeast(190f)
                layoutParams = LinearLayout.LayoutParams(dp(widthDp), ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }
        coverView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(26f * scale), dp(26f * scale))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(8f * scale).toFloat()
                setColor(COVER_PLACEHOLDER)
            }
            clipToOutline = true
            outlineProvider = roundedOutline(dp(8f * scale).toFloat())
        }
        row.addView(coverView)
        if (settings.preset != DynamicIslandPreset.COMPACT) {
            titleView = TextView(this).apply {
                setTextColor(palette.onBackground)
                textSize = 13.5f * scale
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                ).apply { marginStart = dp(8f * scale) }
            }
            row.addView(titleView)
        } else {
            titleView = null
        }
        playPauseButton = transportButton(R.drawable.ic_widget_pause, palette, 30f * scale) {
            togglePlayPause()
        }.apply {
            contentDescription = getString(R.string.pause)
            layoutParams = LinearLayout.LayoutParams(dp(30f * scale), dp(30f * scale))
                .apply { marginStart = dp(4f * scale) }
        }
        row.addView(playPauseButton)
        return row
    }

    /**
     * The card the pill opens into, top to bottom: cover, title and artist;
     * previous, play/pause and next; the line being sung; and the progress
     * bar along the very bottom. It stays open until a tap outside it folds
     * it back into the pill, so nothing here collapses it on a timer or on a
     * stray tap inside it. Tapping the cover opens the app.
     */
    private fun buildExpanded(
        settings: DynamicIslandSettings,
        palette: IslandPalette,
        scale: Float,
    ): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Capped to the screen, so the largest size on a narrow phone
            // still fits with a margin either side.
            val screenDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
            layoutParams = LinearLayout.LayoutParams(
                dp(minOf(340f * scale, screenDp - 24f)),
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val headerCover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(52f * scale), dp(52f * scale))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12f * scale).toFloat()
                setColor(COVER_PLACEHOLDER)
            }
            clipToOutline = true
            outlineProvider = roundedOutline(dp(12f * scale).toFloat())
            contentDescription = getString(R.string.dynamic_island_open_app)
            setOnClickListener { openApp() }
            tag = TAG_HEADER_COVER
        }
        header.addView(headerCover)
        val headerTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(12f * scale) }
        }
        val headerTitle = TextView(this).apply {
            setTextColor(palette.onBackground)
            textSize = 16f * scale
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            tag = TAG_HEADER_TITLE
        }
        val headerArtist = TextView(this).apply {
            setTextColor(palette.muted)
            textSize = 13f * scale
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            tag = TAG_HEADER_ARTIST
        }
        headerTexts.addView(headerTitle)
        headerTexts.addView(headerArtist)
        header.addView(headerTexts)
        box.addView(header)

        val transport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8f * scale) }
        }
        transport.addView(
            transportButton(R.drawable.ic_widget_previous, palette, 44f * scale) {
                controller?.seekToPreviousMediaItem()
                prepareIfIdle()
            }.apply { contentDescription = getString(R.string.dynamic_island_previous) },
        )
        val bigPlayPause = transportButton(R.drawable.ic_widget_pause, palette, 52f * scale) {
            togglePlayPause()
        }.apply {
            contentDescription = getString(R.string.pause)
            tag = TAG_BIG_PLAY_PAUSE
        }
        transport.addView(bigPlayPause)
        transport.addView(
            transportButton(R.drawable.ic_widget_next, palette, 44f * scale) {
                controller?.seekToNextMediaItem()
                prepareIfIdle()
            }.apply { contentDescription = getString(R.string.dynamic_island_next) },
        )
        box.addView(transport)

        if (settings.showLyrics) {
            lyricView = TextView(this).apply {
                setTextColor(palette.accent)
                textSize = 15f * scale
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(10f * scale) }
            }
            box.addView(lyricView)
        } else {
            lyricView = null
        }

        val times = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12f * scale) }
        }
        elapsedView = TextView(this).apply {
            setTextColor(palette.muted)
            textSize = 11f * scale
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        remainingView = TextView(this).apply {
            setTextColor(palette.muted)
            textSize = 11f * scale
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        times.addView(elapsedView)
        times.addView(remainingView)
        box.addView(times)

        // The progress bar closes the card, along its bottom edge.
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(palette.accent)
            progressBackgroundTintList =
                android.content.res.ColorStateList.valueOf(Color.argb(51, 128, 128, 128))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(5f * scale),
            ).apply { topMargin = dp(4f * scale) }
        }
        box.addView(progressBar)
        return box
    }

    private fun transportButton(
        iconRes: Int,
        palette: IslandPalette,
        sizeDp: Float,
        onClick: () -> Unit,
    ): ImageButton = ImageButton(this).apply {
        setImageResource(iconRes)
        setColorFilter(palette.onBackground)
        background = null
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val pad = dp(sizeDp * 0.22f)
        setPadding(pad, pad, pad, pad)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        setOnClickListener { onClick() }
    }

    private fun roundedOutline(radiusPx: Float) = object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
        }
    }

    /**
     * A tap on the pill opens the card; a tap outside the card folds it back
     * into the pill; a vertical drag moves the island along its edge. Taps
     * inside the open card do nothing, so reading the lyric is never
     * interrupted by the card folding under the finger. The outside tap is
     * delivered by FLAG_WATCH_OUTSIDE_TOUCH and still reaches the app
     * underneath, because the window is not touch-modal: the island never
     * blocks another app, pill or card.
     */
    private fun attachTouch(island: View) {
        var downRawY = 0f
        var downRawX = 0f
        var startOffset = 0
        var dragging = false
        island.setOnTouchListener { _, event ->
            val settings = DynamicIslandPreferences.settings.value
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> {
                    if (expanded) setExpanded(false)
                    true
                }
                MotionEvent.ACTION_DOWN -> {
                    downRawY = event.rawY
                    downRawX = event.rawX
                    startOffset = settings.edgeOffsetDp
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - downRawY
                    if (!dragging && abs(dy) > dp(14f) && abs(dy) > abs(event.rawX - downRawX)) {
                        dragging = true
                    }
                    if (dragging) {
                        val density = resources.displayMetrics.density
                        val signed = if (settings.position == DynamicIslandPosition.BOTTOM_CENTER) -dy else dy
                        val next = (startOffset + (signed / density).roundToInt())
                            .coerceIn(0, DynamicIslandPreferences.MAX_OFFSET_DP)
                        if (next != settings.edgeOffsetDp) {
                            DynamicIslandPreferences.update(this) { it.copy(edgeOffsetDp = next) }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging && !expanded) setExpanded(true)
                    true
                }
                else -> true
            }
        }
    }

    private fun setExpanded(value: Boolean) {
        if (expanded == value) return
        expanded = value
        rebuild()
        refresh()
    }

    private fun applyExpanded() {
        collapsedBox?.visibility = if (expanded) View.GONE else View.VISIBLE
        expandedBox?.visibility = if (expanded) View.VISIBLE else View.GONE
        root?.contentDescription = getString(
            if (expanded) R.string.dynamic_island_collapse else R.string.dynamic_island_expand,
        )
    }

    private fun openApp() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
            )
        }
    }

    // ---- Window -----------------------------------------------------------

    private fun windowParams(settings: DynamicIslandSettings): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                // With NOT_TOUCH_MODAL, this delivers one ACTION_OUTSIDE for
                // a touch beyond the window while the touch itself still
                // reaches the app underneath: how the open card learns to
                // fold without ever blocking another app.
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = when (settings.position) {
                DynamicIslandPosition.TOP_CENTER -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                DynamicIslandPosition.TOP_LEFT -> Gravity.TOP or Gravity.START
                DynamicIslandPosition.TOP_RIGHT -> Gravity.TOP or Gravity.END
                DynamicIslandPosition.BOTTOM_CENTER -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
            x = when (settings.position) {
                DynamicIslandPosition.TOP_LEFT, DynamicIslandPosition.TOP_RIGHT -> dp(12f)
                else -> 0
            }
            y = dp(settings.edgeOffsetDp.toFloat())
        }
    }

    private fun addWindow() {
        val island = root ?: run { rebuild(); root } ?: return
        val params = windowParams(DynamicIslandPreferences.settings.value)
        layoutParams = params
        runCatching { windowManager.addView(island, params) }
            .onSuccess { windowAdded = true }
            .onFailure { windowAdded = false }
    }

    private fun removeWindow() {
        val island = root ?: return
        if (windowAdded) runCatching { windowManager.removeView(island) }
        windowAdded = false
    }

    private fun updateWindowPosition() {
        if (!windowAdded) return
        val island = root ?: return
        val params = windowParams(DynamicIslandPreferences.settings.value)
        layoutParams = params
        runCatching { windowManager.updateViewLayout(island, params) }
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
        if (!settings.enabled || !DynamicIslandController.canDrawOverlays(this)) {
            removeWindow()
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
            pausedSinceMs = null
            lastTitle = ""
            lastSubtitle = ""
            lastLyric = ""
            lastPlaying = null
        }
        val playing = player?.playWhenReady == true &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        if (playing) {
            pausedSinceMs = null
        } else if (song != null && pausedSinceMs == null) {
            pausedSinceMs = System.currentTimeMillis()
        }
        val pausedFor = pausedSinceMs?.let { System.currentTimeMillis() - it } ?: 0L
        val stopped = player?.playbackState == Player.STATE_ENDED ||
            player?.playbackState == Player.STATE_IDLE
        // The pill lingers only a few seconds after a pause, but the open
        // card never folds or vanishes on a timer: it stays in standby for
        // as long as the listener leaves it open, paused or not, so the
        // lyric can be read. It goes when playback stops, when LilyBloom
        // comes to the front, or when a tap outside folds it.
        val shouldShow = song != null &&
            !stopped &&
            !DynamicIslandController.appForeground.value &&
            (playing || expanded || pausedFor < PAUSE_GRACE_MS)
        if (!shouldShow) {
            if (song == null || stopped) expanded = false
            removeWindow()
            return
        }
        if (root == null) rebuild()
        if (!windowAdded) addWindow() else updateWindowPosition()
        applyExpanded()
        song ?: return
        val positionMs = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
        val durationMs = player?.duration?.takeIf { it > 0L } ?: 0L
        if (settings.showLyrics) fetchLyricsIfNeeded(song, durationMs)
        val lyric = currentLyric(positionMs)
        paint(song, playing, lyric, positionMs, durationMs, settings)
        loadCoverIfNeeded(song)
    }

    private fun paint(
        song: Song,
        playing: Boolean,
        lyric: String?,
        positionMs: Long,
        durationMs: Long,
        settings: DynamicIslandSettings,
    ) {
        val title = when (settings.preset) {
            DynamicIslandPreset.LYRICS -> lyric?.takeIf { it.isNotBlank() } ?: song.title
            else -> song.title
        }
        if (title != lastTitle) {
            lastTitle = title
            titleView?.text = title
            expandedBox?.findViewWithTag<TextView>(TAG_HEADER_TITLE)?.text = song.title
        }
        if (song.artist != lastSubtitle) {
            lastSubtitle = song.artist
            expandedBox?.findViewWithTag<TextView>(TAG_HEADER_ARTIST)?.text = song.artist
        }
        val lyricText = lyric?.takeIf { it.isNotBlank() }
            ?: if (lyricsCheckedFor == song.videoId && lyrics.isNullOrEmpty()) {
                getString(R.string.dynamic_island_no_lyrics)
            } else {
                ""
            }
        if (lyricText != lastLyric) {
            lastLyric = lyricText
            lyricView?.text = lyricText
        }
        if (playing != lastPlaying) {
            lastPlaying = playing
            val icon = if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            val label = getString(if (playing) R.string.pause else R.string.play)
            playPauseButton?.setImageResource(icon)
            playPauseButton?.contentDescription = label
            expandedBox?.findViewWithTag<ImageButton>(TAG_BIG_PLAY_PAUSE)?.apply {
                setImageResource(icon)
                contentDescription = label
            }
        }
        coverBitmap?.let { bitmap ->
            coverView?.setImageBitmap(bitmap)
            expandedBox?.findViewWithTag<ImageView>(TAG_HEADER_COVER)?.setImageBitmap(bitmap)
        }
        if (durationMs > 0L) {
            progressBar?.progress = ((positionMs * 1000L) / durationMs).toInt().coerceIn(0, 1000)
            elapsedView?.text = formatTime(positionMs)
            remainingView?.text = "-" + formatTime((durationMs - positionMs).coerceAtLeast(0L))
        } else {
            progressBar?.progress = 0
            elapsedView?.text = formatTime(positionMs)
            remainingView?.text = ""
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = ms / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return "%d:%02d".format(java.util.Locale.ROOT, minutes, seconds)
    }

    private fun loadCoverIfNeeded(song: Song) {
        if (coverForMediaId == song.videoId && coverBitmap != null) return
        if (coverForMediaId == song.videoId) return
        coverForMediaId = song.videoId
        val url = song.thumbnailUrl ?: return
        scope.launch {
            val request = ImageRequest.Builder(this@DynamicIslandService)
                .data(url.artworkAt(COVER_PX) ?: url)
                .size(COVER_PX)
                .allowHardware(false)
                .build()
            val result = runCatching {
                SingletonImageLoader.get(this@DynamicIslandService).execute(request)
            }.getOrNull()
            val bitmap = (result as? SuccessResult)?.image?.toBitmap()
            if (bitmap != null && lastMediaId == song.videoId) {
                coverBitmap = bitmap
                coverView?.setImageBitmap(bitmap)
                expandedBox?.findViewWithTag<ImageView>(TAG_HEADER_COVER)?.setImageBitmap(bitmap)
            }
        }
    }

    // ---- Lyrics -----------------------------------------------------------

    private fun currentLyric(positionMs: Long): String? {
        val lines = lyrics ?: return null
        if (lines.none { it.timeMs > 0L }) return null
        val at = positionMs + AppSettings.lyricsOffsetMs.value
        var current: LyricLine? = null
        for (line in lines) {
            if (line.timeMs <= at) {
                if (line.text.isNotBlank()) current = line
            } else {
                break
            }
        }
        return current?.text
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
                val embedded = song.localUri?.let { EmbeddedLyrics.forUri(this@DynamicIslandService, it) }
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
                refresh()
            }
        }
    }

    private companion object {
        const val POLL_MS = 400L
        const val PAUSE_GRACE_MS = 5_000L
        const val COVER_PLACEHOLDER = 0xFF26262B.toInt()
        const val COVER_PX = 256
        const val TAG_HEADER_COVER = "island_header_cover"
        const val TAG_HEADER_TITLE = "island_header_title"
        const val TAG_HEADER_ARTIST = "island_header_artist"
        const val TAG_BIG_PLAY_PAUSE = "island_big_play_pause"
    }
}
