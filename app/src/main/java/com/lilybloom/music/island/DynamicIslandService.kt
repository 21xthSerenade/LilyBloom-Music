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
 * outside it folds it back into the pill, and so does its close mark, and
 * so does another app's notification when the optional notification access
 * has been granted; none of those ever dismisses the island. It hides while
 * LilyBloom itself is in front, rests as a pill while playback is paused,
 * and vanishes only when playback stops or the toggle is turned off.
 * Without the overlay permission it simply never appears.
 */
class DynamicIslandService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private var root: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var windowAdded = false

    // A transparent full-screen window that exists only while the card is
    // open, underneath the island itself. ACTION_OUTSIDE alone proved
    // unreliable for an overlay window on a real phone, so the first tap
    // beyond the card lands here instead and folds it back into the pill.
    // It consumes that one tap and is removed with the collapse, so the app
    // underneath is never blocked beyond it; in pill form there is no
    // catcher at all and every outside tap passes straight through.
    private var catcherView: View? = null
    private var catcherAdded = false
    private var lastWindowSignature: Int? = null

    private var controller: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    private var expanded = false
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
    private var touchApron: View? = null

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
                // The pill is always pure AMOLED black, in light and dark
                // mode alike, so it rests on the status bar's own black
                // line as one piece; the chosen colour dresses only the
                // open card, and the default there is the same black.
                setColor(if (expanded) palette.background else Color.BLACK)
                // No outline and no shadow on the pill: either one lifts it
                // off the status bar line it is meant to sit on.
                if (expanded) setStroke(dp(1f), Color.argb(38, 255, 255, 255))
            }
            elevation = if (expanded) dp(10f).toFloat() else 0f
            // The pill is slim enough to sit on the status bar's line; the
            // card gets roomier padding as it opens downward.
            if (expanded) {
                setPadding(dp(14f * scale), dp(12f * scale), dp(14f * scale), dp(12f * scale))
            } else {
                val unit = pillUnit(scale)
                setPadding(dp(10f * unit), dp(4f * unit), dp(10f * unit), dp(4f * unit))
            }
        }
        collapsedBox = buildCollapsed(settings, scale)
        expandedBox = buildExpanded(settings, palette, scale)
        island.addView(collapsedBox)
        island.addView(expandedBox)
        // The touch apron: a transparent strip under the pill, inside the
        // same window. An application overlay window sits below the status
        // bar's own window in the layer order, so while the pill rests on
        // the status bar's line the bar itself takes the touches that land
        // on that strip and the pill reads as dead; no overlay type an
        // ordinary app may use rises above the status bar. The pill keeps
        // its place on the line, with the clock and the status icons drawn
        // over its black by the bar itself rather than covered by it, and
        // the apron just below the line is where the tap lands. It exists
        // only under the pill at the top of the screen: the open card sits
        // below the bar and is touched directly, and a bottom island needs
        // no help. It blocks nothing beyond its own slim strip.
        val apron = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(TOUCH_APRON_DP),
            )
            setBackgroundColor(Color.TRANSPARENT)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        touchApron = apron
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            contentDescription = getString(R.string.dynamic_island)
            addView(island)
            addView(apron)
        }
        root = outer
        applyExpanded()
        attachTouch(outer)
        // Force the next refresh to repaint text, cover and glyph.
        lastTitle = ""
        lastSubtitle = ""
        lastLyric = ""
        lastPlaying = null
        if (wasAdded) addWindow()
    }

    /** The status bar's own height in dp, or a sane stand-in without one. */
    private fun statusBarHeightDp(): Float {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        if (id <= 0) return 36f
        return resources.getDimensionPixelSize(id) / resources.displayMetrics.density
    }

    /**
     * One unit of pill geometry: the pill is exactly as tall as the status
     * bar it rests on (clamped so a very short or tall bar still reads as a
     * pill: a 24dp bar gets a 28dp pill straddling its line rather than a
     * taller one hanging below it), and every part inside it scales from
     * that height.
     */
    private fun pillUnit(scale: Float): Float =
        statusBarHeightDp().coerceIn(28f, 40f) * scale / 36f

    /**
     * The pill: a long AMOLED black capsule on the status bar's own line,
     * centred whole between the clock on the left and the signal and
     * battery on the right, reserving room for both so neither is covered
     * as far as the screen allows. Small cover, the title or the line being
     * sung, and play/pause, all in white on the black in either appearance;
     * a tap anywhere else on it opens the card.
     */
    private fun buildCollapsed(
        settings: DynamicIslandSettings,
        scale: Float,
    ): LinearLayout {
        val unit = pillUnit(scale)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            if (settings.preset != DynamicIslandPreset.COMPACT) {
                val screenDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
                // Long, but the clock keeps its corner and the signal,
                // wifi and battery keep theirs: the pill is centred, so
                // reserving their room means holding back roughly 88dp on
                // each side, the wider right-hand cluster included, rather
                // than letting the black run under the icons.
                val widthDp = minOf(300f * scale, screenDp - 176f)
                    .coerceAtLeast(168f)
                    .coerceAtMost(screenDp - 32f)
                layoutParams = LinearLayout.LayoutParams(
                    dp(widthDp - 20f * unit),
                    dp(28f * unit),
                )
            }
        }
        coverView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(dp(24f * unit), dp(24f * unit))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(8f * unit).toFloat()
                setColor(COVER_PLACEHOLDER)
            }
            clipToOutline = true
            outlineProvider = roundedOutline(dp(8f * unit).toFloat())
        }
        row.addView(coverView)
        if (settings.preset != DynamicIslandPreset.COMPACT) {
            titleView = TextView(this).apply {
                setTextColor(Color.WHITE)
                textSize = 13f * unit
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                ).apply { marginStart = dp(8f * unit) }
            }
            row.addView(titleView)
        } else {
            titleView = null
        }
        playPauseButton = transportButton(R.drawable.ic_widget_pause, PILL_PALETTE, 28f * unit) {
            togglePlayPause()
        }.apply {
            contentDescription = getString(R.string.pause)
            layoutParams = LinearLayout.LayoutParams(dp(28f * unit), dp(28f * unit))
                .apply { marginStart = dp(4f * unit) }
        }
        row.addView(playPauseButton)
        return row
    }

    /**
     * The card the pill opens into, top to bottom: cover, title and artist;
     * previous, play/pause and next; the line being sung; and the progress
     * bar along the very bottom. It stays open until a tap outside it, or
     * its close mark, folds it back into the pill, so nothing here
     * collapses it on a timer or on a stray tap inside it. Tapping the
     * cover opens the app.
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
        // The close mark folds the card back into its pill, exactly like a
        // tap outside it. It never dismisses the island: the pill stays
        // until playback stops or the toggle is turned off.
        header.addView(
            transportButton(R.drawable.ic_island_close, palette, 34f * scale) {
                setExpanded(false)
            }.apply {
                contentDescription = getString(R.string.dynamic_island_collapse)
                layoutParams = LinearLayout.LayoutParams(dp(34f * scale), dp(34f * scale))
                    .apply { marginStart = dp(4f * scale) }
            },
        )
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
     * caught two ways: FLAG_WATCH_OUTSIDE_TOUCH delivers ACTION_OUTSIDE
     * while the tap still reaches the app underneath, and the transparent
     * catcher window under the open card takes the first outside tap where
     * that delivery does not arrive. Either way the card folds into the
     * pill, never away, and no app is blocked beyond that single tap.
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
        val settings = DynamicIslandPreferences.settings.value
        touchApron?.visibility = if (
            !expanded && settings.position != DynamicIslandPosition.BOTTOM_CENTER
        ) {
            View.VISIBLE
        } else {
            View.GONE
        }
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
                // reaches the app underneath. It is the first of the two
                // ways the open card learns to fold; the catcher window
                // below is the second, for phones where it never arrives.
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                // A top island rests on the status bar's own line, inside
                // the bar's strip, so its window must not be inset below
                // it. The bottom position keeps the usual limits and stays
                // clear of the navigation bar.
                (if (settings.position == DynamicIslandPosition.BOTTOM_CENTER) {
                    0
                } else {
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                }),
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
            // The pill rests flush on the status bar's line; the open card
            // drops below the bar instead, so the clock and the status
            // icons stay visible and usable while the lyric is read.
            y = dp(settings.edgeOffsetDp.toFloat()) +
                if (expanded && settings.position != DynamicIslandPosition.BOTTOM_CENTER) {
                    dp(statusBarHeightDp() + 6f)
                } else {
                    0
                }
        }
    }

    /**
     * The transparent catcher that exists only under the open card. It is
     * added before the island so the island stays on top of it and its own
     * buttons keep working; a touch anywhere else lands here, folds the
     * card back into the pill, and the catcher is removed with the fold.
     * That one tap is consumed; the next reaches the app underneath.
     */
    private fun catcherParams(): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
    }

    private fun addCatcher() {
        if (catcherAdded) return
        val catcher = catcherView ?: View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN ||
                    event.actionMasked == MotionEvent.ACTION_OUTSIDE
                ) {
                    if (expanded) setExpanded(false)
                }
                true
            }
        }.also { catcherView = it }
        runCatching { windowManager.addView(catcher, catcherParams()) }
            .onSuccess { catcherAdded = true }
            .onFailure { catcherAdded = false }
    }

    private fun removeCatcher() {
        val catcher = catcherView ?: return
        if (catcherAdded) runCatching { windowManager.removeView(catcher) }
        catcherAdded = false
    }

    private fun addWindow() {
        val island = root ?: run { rebuild(); root } ?: return
        // The catcher goes in first so the island window sits above it.
        if (expanded) addCatcher() else removeCatcher()
        val params = windowParams(DynamicIslandPreferences.settings.value)
        layoutParams = params
        lastWindowSignature = windowSignature(DynamicIslandPreferences.settings.value)
        runCatching { windowManager.addView(island, params) }
            .onSuccess { windowAdded = true }
            .onFailure {
                windowAdded = false
                removeCatcher()
            }
    }

    private fun removeWindow() {
        val island = root
        if (windowAdded && island != null) {
            runCatching { windowManager.removeView(island) }
        }
        windowAdded = false
        lastWindowSignature = null
        removeCatcher()
    }

    private fun windowSignature(settings: DynamicIslandSettings): Int =
        listOf(
            settings.position.ordinal,
            settings.edgeOffsetDp,
            if (expanded) 1 else 0,
        ).hashCode()

    private fun updateWindowPosition() {
        if (!windowAdded) return
        val island = root ?: return
        // The poll refreshes several times a second; only a real move or a
        // fold reaches the window manager, so the window is never churned
        // under the finger or between an outside tap and its delivery.
        val settings = DynamicIslandPreferences.settings.value
        val signature = windowSignature(settings)
        if (signature == lastWindowSignature) return
        lastWindowSignature = signature
        val params = windowParams(settings)
        layoutParams = params
        runCatching { windowManager.updateViewLayout(island, params) }
    }

    /**
     * Keeps the catcher exactly where it belongs: present under the open
     * card, absent under the pill. Re-adding the island after the catcher
     * restores the stacking if some path opened the card without a rebuild.
     */
    private fun syncCatcher() {
        if (!windowAdded) {
            removeCatcher()
            return
        }
        if (!expanded) {
            removeCatcher()
            return
        }
        if (catcherAdded) return
        val island = root ?: return
        runCatching { windowManager.removeView(island) }
        windowAdded = false
        addWindow()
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
            lastTitle = ""
            lastSubtitle = ""
            lastLyric = ""
            lastPlaying = null
        }
        val playing = player?.playWhenReady == true &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        val stopped = player?.playbackState == Player.STATE_ENDED ||
            player?.playbackState == Player.STATE_IDLE
        // Nothing here runs on a timer. The open card stays in standby for
        // as long as the listener leaves it open, paused or not, so the
        // lyric can be read; folding it, by an outside tap or the close
        // mark, always lands on the pill, paused or not. The island goes
        // only when playback stops, when the toggle is turned off, or
        // while LilyBloom itself is in front.
        val shouldShow = song != null &&
            !stopped &&
            !DynamicIslandController.appForeground.value
        if (!shouldShow) {
            if (song == null || stopped) expanded = false
            removeWindow()
            return
        }
        if (root == null) rebuild()
        if (!windowAdded) addWindow() else updateWindowPosition()
        syncCatcher()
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
        // The transparent strip under the pill that takes its tap; see
        // the apron in rebuild(). Tall enough for a fingertip aimed at
        // the pill, slim enough to leave the app underneath alone.
        const val TOUCH_APRON_DP = 20f
        // White on pure black, whatever the card's chosen colour: the pill
        // on the status bar line never changes with the appearance.
        val PILL_PALETTE = IslandPalette(Color.BLACK, Color.WHITE, 0xB3FFFFFF.toInt(), Color.WHITE)
        const val COVER_PLACEHOLDER = 0xFF26262B.toInt()
        const val COVER_PX = 256
        const val TAG_HEADER_COVER = "island_header_cover"
        const val TAG_HEADER_TITLE = "island_header_title"
        const val TAG_HEADER_ARTIST = "island_header_artist"
        const val TAG_BIG_PLAY_PAUSE = "island_big_play_pause"
    }
}
