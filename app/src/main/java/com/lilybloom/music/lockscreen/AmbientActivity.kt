package com.lilybloom.music.lockscreen

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Space
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.R
import com.lilybloom.music.data.ArtworkSharpen
import com.lilybloom.music.data.lyrics.LYRIC_LINE_LEAD_BEYOND_WORD_MS
import com.lilybloom.music.data.lyrics.lyricActiveLineIndex
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.model.PLAYER_ART_MEMORY_CACHE_KEY_EXTRA
import com.lilybloom.music.data.model.PLAYER_ART_PX
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.widget.MediaWidgetActions
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.Locale

/** Which small line, if any, hangs under the ambient window's sung line. */
enum class AmbientLyricMode { ORIGINAL, ROMANIZED, TRANSLATED }

/** The ambient lock screen: the whole display becomes a compact music player over the. */
class AmbientActivity : Activity() {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    internal val handler = Handler(Looper.getMainLooper())

    internal lateinit var background: ImageView
    internal lateinit var clock: TextView
    internal lateinit var date: TextView
    internal lateinit var lyricViews: List<TextView>

    /** The small translated or romanized line under the sung line. */
    internal lateinit var subLyricView: TextView

    /** The centre slot's container, grown by the small line's room. */
    internal lateinit var centreLyricSlot: LinearLayout
    internal var centreSlotBaseHeightPx: Int = 0
    internal var centreSubHeightPx: Int = 0
    internal var subLyricShown: Boolean = false
    internal lateinit var title: TextView
    internal lateinit var artist: TextView
    internal lateinit var progress: ProgressBar
    internal lateinit var elapsed: TextView
    internal lateinit var duration: TextView
    internal lateinit var lyricWindow: LinearLayout
    private lateinit var toggle: ImageButton
    internal lateinit var like: ImageButton
    internal lateinit var shuffle: ImageButton
    internal lateinit var translate: ImageButton
    internal lateinit var globe: ImageButton
    private lateinit var notificationRow: LinearLayout
    internal lateinit var rootLayout: FrameLayout
    internal lateinit var column: LinearLayout
    internal lateinit var scrimView: View
    internal lateinit var vignetteView: View
    internal lateinit var clockPanel: LinearLayout
    internal lateinit var transportPanel: LinearLayout
    internal lateinit var timesRow: LinearLayout
    internal lateinit var closeButton: ImageButton
    internal lateinit var batteryView: TextView
    private lateinit var hintView: TextView

    internal val backgroundInitialized: Boolean get() = ::background.isInitialized
    internal val clockInitialized: Boolean get() = ::clock.isInitialized
    internal val lyricViewsInitialized: Boolean get() = ::lyricViews.isInitialized
    internal val subLyricViewInitialized: Boolean get() = ::subLyricView.isInitialized
    internal val centreLyricSlotInitialized: Boolean get() = ::centreLyricSlot.isInitialized
    internal val lyricWindowInitialized: Boolean get() = ::lyricWindow.isInitialized
    internal val translateInitialized: Boolean get() = ::translate.isInitialized
    internal val globeInitialized: Boolean get() = ::globe.isInitialized
    internal val batteryViewInitialized: Boolean get() = ::batteryView.isInitialized
    internal var customizeView: AmbientCustomizeView? = null

    /** System-bar insets, for padding when a swipe reveals the bars. */
    private var topInsetPx = 0
    private var bottomInsetPx = 0
    internal var kenBurnsAnimator: ValueAnimator? = null
    internal var lastBatteryMinute: Long = -1L
    internal val transportButtons = mutableListOf<ImageButton>()

    /** The listener's ambient style, re-read whenever it changes. */
    internal var style: AmbientStyle = AmbientStyle()

    /** The cover as loaded, before any blur the style asks for. */
    internal var artworkBitmap: Bitmap? = null

    /** The precomputed blurred cover, and the blur it was made at. */
    internal var blurredArtwork: Bitmap? = null
    internal var blurredArtworkFor: Bitmap? = null
    internal var blurredArtworkPercent: Int = Int.MIN_VALUE

    /** Whether the centre line is mid-sweep, for the tick's pace. */
    internal var karaokeActive = false

    /** The live snapshot: transport state always follows this one. */
    internal var snapshot: MediaWidgetSnapshot = MediaWidgetSnapshot.EMPTY

    /** The track actually drawn — title, artist, artwork. */
    internal var displayed: MediaWidgetSnapshot = MediaWidgetSnapshot.EMPTY
    internal var displayedMediaId: String? = null
    private var hasDisplayedTrack = false

    /** The incoming track being held back until its pieces are ready. */
    private var pendingMediaId: String? = null
    private var pendingSinceMs: Long = 0L
    private var pendingArtwork: Bitmap? = null
    private var pendingArtworkSettled = false
    private var pendingLyricsSettled = false

    private var pausedSinceMs: Long = 0L
    private var notificationKey: List<String> = emptyList()

    /** Synced lines per track; a null value is a settled no-lyrics. */
    internal val linesByTrack = LinkedHashMap<String, List<LyricLine>?>()
    internal val romanizedByTrack = LinkedHashMap<String, List<LyricLine>>()
    internal val translatedByTrack = LinkedHashMap<String, List<LyricLine>>()
    private val lyricsInFlight = mutableSetOf<String>()
    /** Duration each track's lookup last missed under; a new length re-asks. */
    private val lyricsMissedUnder = mutableMapOf<String, Long>()
    internal val modeAttempted = mutableSetOf<String>()

    internal var lyricMode: AmbientLyricMode = AmbientLyricMode.ORIGINAL
    internal var modeLoading = false
    internal var lyricWindowKey: String? = null
    internal var lyricLineAnimator: ValueAnimator? = null
    internal var lastSungMediaId: String? = null
    internal var lastSungIndex = -1
    internal var lyricBoundaryKey: String? = null
    internal val lyricBoundary = Runnable {
        lyricBoundaryKey = null
        if (!isFinishing && !isDestroyed) updateLyricWindow()
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        handler.post { if (!isFinishing && !isDestroyed) refresh() }
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) closeCleanly()
        }
    }

    private val ambientPrefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            handler.post {
                if (isFinishing || isDestroyed) return@post
                if (!AmbientPreferences.isEnabled(this)) {
                    closeCleanly()
                    return@post
                }
                val next = AmbientPreferences.style(this)
                if (next != style) {
                    style = next
                    // The customizer covers the screen and previews live;
                    // the screen behind redraws once when it closes.
                    if (customizeView?.visibility != View.VISIBLE) {
                        applyStyle()
                    }
                }
                lyricMode = AmbientPreferences.lyricMode(this)
                lyricWindowKey = null
                updateLyricWindow()
                ensureModeLines()
                updateLyricButtons()
            }
        }

    private val notificationsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            handler.post { if (!isFinishing && !isDestroyed) refreshNotifications() }
        }

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            val delay = when {
                karaokeActive &&
                    style.performanceMode == AmbientPerformanceMode.QUALITY ->
                    KARAOKE_TICK_QUALITY_MS
                karaokeActive -> KARAOKE_TICK_MS
                style.showSeconds -> 250L
                style.performanceMode == AmbientPerformanceMode.SAVER ->
                    TICK_SAVER_MS
                else -> TICK_MS
            }
            handler.postDelayed(this, delay)
        }
    }

    /**
     * Empty-area gestures: long-press opens the full-screen customizer,
     * double tap hands the phone back to the keyguard. Buttons consume
     * their own touches, so neither gesture fires from a control.
     */
    private val gestureDetector by lazy {
        GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(event: MotionEvent): Boolean = true

                override fun onDoubleTap(event: MotionEvent): Boolean {
                    if (customizeView?.visibility == View.VISIBLE) return true
                    if (style.doubleTapToKeyguard) closeCleanly()
                    return true
                }

                override fun onLongPress(event: MotionEvent) {
                    if (customizeView?.visibility == View.VISIBLE) return
                    if (!style.longPressCustomize) return
                    if (style.haptics) {
                        rootLayout.performHapticFeedback(
                            HapticFeedbackConstants.LONG_PRESS,
                        )
                    }
                    openCustomize()
                }
            },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!AmbientPreferences.isEnabled(this)) {
            closeCleanly()
            return
        }
        lyricMode = AmbientPreferences.lyricMode(this)
        style = AmbientPreferences.style(this)
        window.attributes = window.attributes.apply {
            screenBrightness = style.brightnessPercent / 100f
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        setContentView(buildLayout())
        hideSystemBars()
        applyStyle()
        playEntrance()
        showGestureHint()
        MediaWidgetSnapshot.prefs(this).registerOnSharedPreferenceChangeListener(prefsListener)
        AmbientNotifications.prefs(this)
            .registerOnSharedPreferenceChangeListener(notificationsListener)
        AmbientPreferences.prefs(this)
            .registerOnSharedPreferenceChangeListener(ambientPrefsListener)
        androidx.core.content.ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            IntentFilter(Intent.ACTION_USER_PRESENT),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        refresh()
        refreshNotifications()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!isFinishing && !isDestroyed) refresh()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        AmbientFullScreen.isShowing = true
        updateKenBurns()
        AmbientFullScreen.cancel(this)
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        if (::title.isInitialized && snapshot.mediaId != null) {
            snapshot.mediaId?.let { lyricsMissedUnder.remove(it) }
            fetchLyricsIfNeeded(snapshot, forceRetry = true)
        }
    }

    override fun onPause() {
        AmbientFullScreen.isShowing = false
        kenBurnsAnimator?.cancel()
        kenBurnsAnimator = null
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(lyricBoundary)
        lyricBoundaryKey = null
        cancelLyricLineTransition()
        super.onPause()
    }

    /** The manifest carries the full configChanges set (uiMode, density, font scale. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!isFinishing && !isDestroyed) {
            applyColumnPadding()
            fitTransport()
            refresh()
            refreshNotifications()
        }
    }

    override fun onDestroy() {
        AmbientFullScreen.isShowing = false
        handler.removeCallbacks(lyricBoundary)
        cancelLyricLineTransition()
        MediaWidgetSnapshot.prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener)
        AmbientNotifications.prefs(this)
            .unregisterOnSharedPreferenceChangeListener(notificationsListener)
        AmbientPreferences.prefs(this)
            .unregisterOnSharedPreferenceChangeListener(ambientPrefsListener)
        runCatching { unregisterReceiver(unlockReceiver) }
        scope.cancel()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (customizeView?.visibility == View.VISIBLE) {
            closeCustomize()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    /** The full-screen customizer over the ambient screen, built once. */
    private fun openCustomize() {
        val view = customizeView ?: AmbientCustomizeView(this).also { created ->
            created.visibility = View.GONE
            created.onDone = { closeCustomize() }
            created.onStyleChanged = { next -> style = next }
            rootLayout.addView(
                created,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            customizeView = created
        }
        hintView.visibility = View.GONE
        view.show(
            current = style,
            artworkBitmap = artworkBitmap,
            title = displayed.title,
            artist = displayed.artist,
            currentLyricLine = snapshot.lyricLine,
        )
        view.alpha = 0f
        view.translationY = dp(28).toFloat()
        view.animate().alpha(1f).translationY(0f).setDuration(260L).start()
    }

    private fun closeCustomize() {
        val view = customizeView ?: return
        applyStyle()
        updateKenBurns()
        view.animate().alpha(0f).translationY(dp(28).toFloat())
            .setDuration(200L)
            .withEndAction { view.hide() }
            .start()
    }

    /** How ambient arrives, when the style asks for an entrance. */
    private fun playEntrance() {
        when (style.entranceStyle) {
            AmbientEntranceStyle.NONE -> Unit
            AmbientEntranceStyle.FADE -> {
                rootLayout.alpha = 0f
                rootLayout.animate().alpha(1f).setDuration(420L).start()
            }
            AmbientEntranceStyle.RISE -> {
                rootLayout.alpha = 0f
                rootLayout.translationY = dp(36).toFloat()
                rootLayout.animate().alpha(1f).translationY(0f)
                    .setDuration(460L).start()
            }
        }
    }

    /** The gesture hint, shown on the first few appearances only. */
    private fun showGestureHint() {
        if (!style.longPressCustomize ||
            AmbientPreferences.hintShownCount(this) >= HINT_MAX_SHOWS
        ) {
            hintView.visibility = View.GONE
            return
        }
        AmbientPreferences.markHintShown(this)
        hintView.visibility = View.VISIBLE
        hintView.alpha = 0f
        hintView.animate().alpha(1f).setDuration(400L).start()
        handler.postDelayed({
            if (!isFinishing && !isDestroyed) {
                hintView.animate().alpha(0f).setDuration(600L)
                    .withEndAction { hintView.visibility = View.GONE }
                    .start()
            }
        }, HINT_VISIBLE_MS)
    }

    /** Leaves without a trace: the alert is cancelled and the whole ambient task removed. */
    private fun closeCleanly() {
        AmbientFullScreen.isShowing = false
        AmbientFullScreen.cancel(this)
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            finishAndRemoveTask()
        } else {
            finish()
        }
    }

    // ---- layout ----

    internal fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    /**
     * Ambient is the whole display: the status bar's clock and battery
     * duplicated the ambient clock and battery readout and collided
     * with the date and close button. Bars hide; a swipe reveals them
     * transiently, and the insets listener keeps content clear then.
     */
    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    /** Column padding that always clears the bars and the cutout. */
    internal fun applyColumnPadding() {
        if (!::column.isInitialized) return
        val side = dp((28 * style.scale(style.edgePaddingPercent)).toInt())
        column.setPadding(
            side, topInsetPx + dp(28), side, bottomInsetPx + dp(26),
        )
        if (::closeButton.isInitialized) {
            (closeButton.layoutParams as FrameLayout.LayoutParams).apply {
                topMargin = topInsetPx + dp(12)
            }
            closeButton.requestLayout()
        }
        if (::batteryView.isInitialized) {
            (batteryView.layoutParams as FrameLayout.LayoutParams).apply {
                topMargin = topInsetPx + dp(16)
            }
            batteryView.requestLayout()
        }
    }

    /**
     * Sizes the transport row to the screen: seven fixed buttons at
     * design size total 344dp and overlapped each other inside the
     * glass pill on a 360dp phone. Buttons shrink together instead.
     */
    internal fun fitTransport() {
        if (!::transportPanel.isInitialized) return
        val visible = transportButtons.filter { it.visibility != View.GONE }
        if (visible.isEmpty()) return
        val designPx = visible.sumOf { dp((it.tag as? Int) ?: 44) }
        val sidePx = dp((28 * style.scale(style.edgePaddingPercent)).toInt())
        val panelPadPx = if (style.glassEnabled) dp(28) else 0
        val availablePx = resources.displayMetrics.widthPixels -
            sidePx * 2 - panelPadPx
        val fit = AmbientStyleRender.fittedTransportScale(availablePx, designPx)
        for (button in visible) {
            val designDp = (button.tag as? Int) ?: 44
            val fittedDp = (designDp * fit).toInt().coerceAtLeast(32)
            button.layoutParams = LinearLayout.LayoutParams(
                dp(fittedDp), dp(fittedDp),
            )
            val pad = dp(fittedDp / 4)
            button.setPadding(pad, pad, pad, pad)
        }
    }

    private fun buildLayout(): View {
        background = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = getString(R.string.widget_artwork)
        }
        scrimView = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        vignetteView = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            background = AmbientStyleRender.vignetteDrawable()
            visibility = View.GONE
        }

        clock = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 64f
            includeFontPadding = false
            setLineSpacing(0f, 0.95f)
        }
        date = TextView(this).apply {
            setTextColor(0xE6FFFFFF.toInt())
            textSize = 15f
            includeFontPadding = false
        }
        clockPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        lyricViews = emptyList()
        lyricWindow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        title = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(10f, 0f, 1f, 0x66000000)
        }
        artist = TextView(this).apply {
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 15f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(8f, 0f, 1f, 0x66000000)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(2) }
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = MediaWidgetSnapshot.PROGRESS_MAX
            progressDrawable = getDrawable(R.drawable.widget_progress_ambient)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(4),
            ).apply { topMargin = dp(18) }
        }
        elapsed = timeLabel(Gravity.START)
        duration = timeLabel(Gravity.END)
        timesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
            addView(elapsed, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(duration, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

        translate = ImageButton(this).apply {
            tag = 44
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setImageResource(R.drawable.ic_widget_translate)
            background = AmbientStyleRender.transportBackground(
                this@AmbientActivity, style, lit = false,
            )
            val pad = dp(11)
            setPadding(pad, pad, pad, pad)
            setOnClickListener { toggleLyricMode(AmbientLyricMode.TRANSLATED) }
        }
        like = transportButton(R.drawable.ic_widget_star, R.string.like, MediaWidgetActions.ACTION_LIKE, 44)
        shuffle = transportButton(
            R.drawable.ic_widget_shuffle, R.string.shuffle_off, MediaWidgetActions.ACTION_SHUFFLE, 44,
        )
        toggle = transportButton(R.drawable.ic_widget_play, R.string.widget_play, MediaWidgetActions.ACTION_TOGGLE, 64)
        globe = ImageButton(this).apply {
            tag = 44
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setImageResource(R.drawable.ic_widget_globe)
            background = AmbientStyleRender.transportBackground(
                this@AmbientActivity, style, lit = false,
            )
            val pad = dp(11)
            setPadding(pad, pad, pad, pad)
            setOnClickListener { toggleLyricMode(AmbientLyricMode.ROMANIZED) }
        }
        val transport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            addView(translate)
            addView(like)
            addView(Space(this@AmbientActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(transportButton(R.drawable.ic_widget_previous, R.string.widget_previous, MediaWidgetActions.ACTION_PREVIOUS, 52))
            addView(toggle)
            addView(transportButton(R.drawable.ic_widget_next, R.string.widget_next, MediaWidgetActions.ACTION_NEXT, 52))
            addView(Space(this@AmbientActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(shuffle)
            addView(globe)
        }
        transportPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
            addView(transport)
        }
        transportButtons.clear()
        transportButtons.addAll(
            listOf(translate, like, toggle, shuffle, globe),
        )
        for (index in 0 until transport.childCount) {
            (transport.getChildAt(index) as? ImageButton)?.let { button ->
                if (button !in transportButtons) transportButtons += button
            }
        }

        notificationRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(22) }
        }

        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(28), dp(28), dp(26))
            addView(clockPanel)
            addView(Space(this@AmbientActivity), LinearLayout.LayoutParams(1, 0, 1f))
            addView(lyricWindow)
            addView(Space(this@AmbientActivity), LinearLayout.LayoutParams(1, 0, 1f))
            addView(title)
            addView(artist)
            addView(progress)
            addView(timesRow)
            addView(transportPanel)
            addView(notificationRow)
        }

        closeButton = ImageButton(this).apply {
            setImageResource(R.drawable.ic_island_close)
            background = AmbientStyleRender.transportBackground(
                this@AmbientActivity, style, lit = false,
            )
            contentDescription = getString(R.string.cancel)
            layoutParams = FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(12)
                marginEnd = dp(16)
            }
            val pad = dp(14)
            setPadding(pad, pad, pad, pad)
            setOnClickListener { closeCleanly() }
        }

        batteryView = TextView(this).apply {
            setTextColor(0xE6FFFFFF.toInt())
            textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setShadowLayer(8f, 0f, 1f, 0x66000000)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START,
            ).apply {
                topMargin = dp(16)
                marginStart = dp(22)
            }
        }
        hintView = TextView(this).apply {
            text = getString(R.string.ambient_customize_hint)
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(0x59000000)
                setStroke(dp(1).coerceAtLeast(1), 0x40FFFFFF)
            }
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            ).apply {
                bottomMargin = dp(110)
                marginStart = dp(32)
                marginEnd = dp(32)
            }
        }

        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(this@AmbientActivity.background)
            addView(scrimView)
            addView(vignetteView)
            addView(
                column,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            addView(batteryView)
            addView(closeButton)
            addView(hintView)
            val gestures = View.OnTouchListener { _, event ->
                gestureDetector.onTouchEvent(event)
                true
            }
            setOnTouchListener(gestures)
            column.setOnTouchListener(gestures)
        }
        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout(),
            )
            topInsetPx = bars.top
            bottomInsetPx = bars.bottom
            applyColumnPadding()
            insets
        }
        return rootLayout
    }

    private fun timeLabel(gravity: Int): TextView = TextView(this).apply {
        setTextColor(0xB3FFFFFF.toInt())
        textSize = 12f
        this.gravity = gravity
        includeFontPadding = false
    }

    private fun transportButton(icon: Int, description: Int, action: String, sizeDp: Int): ImageButton =
        ImageButton(this).apply {
            tag = sizeDp
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            setImageResource(icon)
            background = AmbientStyleRender.transportBackground(
                this@AmbientActivity, style, lit = false,
            )
            contentDescription = getString(description)
            val pad = dp(sizeDp / 4)
            setPadding(pad, pad, pad, pad)
            setOnClickListener {
                runCatching { MediaWidgetActions.pendingIntent(this@AmbientActivity, action).send() }
            }
        }

    // ---- state ----

    private fun refresh() {
        if (!::title.isInitialized) return
        snapshot = MediaWidgetSnapshot.load(this)
        toggle.setImageResource(MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying))
        toggle.contentDescription = getString(
            MediaWidgetSnapshot.toggleLabelRes(snapshot.isPlaying),
        )
        like.visibility = when {
            !style.showFavoriteButton -> View.GONE
            snapshot.canLike -> View.VISIBLE
            else -> View.INVISIBLE
        }
        like.setImageResource(
            if (snapshot.isLiked) R.drawable.ic_widget_star_filled else R.drawable.ic_widget_star,
        )
        like.contentDescription = getString(
            if (snapshot.isLiked) R.string.remove_from_liked else R.string.like,
        )
        shuffle.background = AmbientStyleRender.transportBackground(
            this, style, lit = snapshot.shuffleEnabled,
        )
        shuffle.contentDescription = getString(
            if (snapshot.shuffleEnabled) R.string.shuffle_on else R.string.shuffle_off,
        )
        if (snapshot.isPlaying) {
            pausedSinceMs = 0L
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else if (pausedSinceMs == 0L) {
            pausedSinceMs = SystemClock.elapsedRealtime()
        }
        when {
            !hasDisplayedTrack && snapshot.mediaId == null && pendingMediaId == null -> {
                displayed = snapshot
                hasDisplayedTrack = true
                applyDisplayedText()
            }
            snapshot.mediaId == displayedMediaId && hasDisplayedTrack -> {
                displayed = snapshot
                applyDisplayedText()
                fetchLyricsIfNeeded(snapshot)
                ensureModeLines()
            }
            snapshot.mediaId != pendingMediaId -> startPendingTrack(snapshot)
            else -> fetchLyricsIfNeeded(snapshot)
        }
        updateLyricButtons()
        tick()
    }

    /** Title and artist of the drawn track, and nothing else's. */
    private fun applyDisplayedText() {
        val hasTrack = displayed.hasTrack
        title.text = if (hasTrack) displayed.title else getString(R.string.widget_nothing_played)
        artist.text = displayed.artist
        artist.visibility = if (
            displayed.artist.isBlank() || !style.showArtist
        ) {
            View.GONE
        } else {
            View.VISIBLE
        }
    }

    /** Holds the incoming track back while its artwork and lyrics are fetched. */
    private fun startPendingTrack(incoming: MediaWidgetSnapshot) {
        pendingMediaId = incoming.mediaId
        pendingSinceMs = SystemClock.elapsedRealtime()
        pendingArtwork = null
        val url = incoming.artworkUrl?.takeIf { it.isNotBlank() }
        pendingArtworkSettled = url == null
        val id = incoming.mediaId
        pendingLyricsSettled = id == null ||
            primeCachedLyrics(incoming) ||
            !AppSettings.syncedLyrics.value ||
            AppSettings.lyricsSources.value.isEmpty()
        if (url != null) {
            // One load only: it warms the same cache entry a prefetch would.
            val sized = url.artworkAt(PLAYER_ART_PX) ?: url
            loadPendingArtwork(incoming, sized)
        }
        fetchLyricsIfNeeded(incoming)
        maybeSwapTrack()
    }

    /** The one moment the drawn track changes: artwork, title. */
    private fun maybeSwapTrack() {
        val pending = pendingMediaId ?: return
        if (snapshot.mediaId != pending) return
        val timedOut = SystemClock.elapsedRealtime() - pendingSinceMs >= SWAP_TIMEOUT_MS
        if (!timedOut && !(pendingArtworkSettled && pendingLyricsSettled)) return
        displayed = snapshot
        displayedMediaId = pending
        hasDisplayedTrack = true
        pendingMediaId = null
        val artwork = pendingArtwork
        pendingArtwork = null
        when {
            artwork != null -> setArtwork(artwork)
            displayed.artworkUrl.isNullOrBlank() -> setArtwork(null)
        }
        applyDisplayedText()
        lyricWindowKey = null
        updateLyricWindow()
        ensureModeLines()
    }

    /** The incoming cover at the player's rung. */
    private fun loadPendingArtwork(incoming: MediaWidgetSnapshot, sizedUrl: String) {
        val id = incoming.mediaId
        val loader = SingletonImageLoader.get(this)
        val cached = runCatching {
            loader.memoryCache?.get(
                MemoryCache.Key(
                    sizedUrl,
                    mapOf(PLAYER_ART_MEMORY_CACHE_KEY_EXTRA to PLAYER_ART_PX.toString()),
                ),
            )?.image?.toBitmap()
        }.getOrNull()
        if (cached != null) {
            pendingArtwork = sharpenIfSmall(cached)
            pendingArtworkSettled = true
            return
        }
        scope.launch {
            val request = ImageRequest.Builder(this@AmbientActivity)
                .data(sizedUrl)
                .size(PLAYER_ART_PX)
                .memoryCacheKeyExtra(
                    PLAYER_ART_MEMORY_CACHE_KEY_EXTRA,
                    PLAYER_ART_PX.toString(),
                )
                .allowHardware(false)
                .build()
            val bitmap = withContext(Dispatchers.IO) {
                val result = runCatching { loader.execute(request) }.getOrNull()
                (result as? SuccessResult)?.image?.toBitmap()
                    ?.let { sharpenIfSmall(it) }
            }
            when {
                pendingMediaId == id && snapshot.mediaId == id -> {
                    pendingArtwork = bitmap
                    pendingArtworkSettled = true
                    maybeSwapTrack()
                }
                displayedMediaId == id && bitmap != null -> setArtwork(bitmap)
            }
        }
    }

    /** A small embedded cover stretched full-bleed gets its edge contrast back. */
    private fun sharpenIfSmall(bitmap: Bitmap): Bitmap {
        val drawnPx = maxOf(
            resources.displayMetrics.widthPixels,
            resources.displayMetrics.heightPixels,
        )
        return if (bitmap.width < drawnPx && bitmap.height < drawnPx) {
            ArtworkSharpen.sharpen(bitmap)
        } else {
            bitmap
        }
    }

    /** The shared cache's settled answer for this track. */
    private fun primeCachedLyrics(forSnapshot: MediaWidgetSnapshot): Boolean {
        val id = forSnapshot.mediaId ?: return false
        if (!AppSettings.syncedLyrics.value) return false
        linesByTrack[id]?.let { return it.any { line -> line.timeMs > 0L } }
        val cached = LyricsRepository.cached(
            videoId = id,
            sources = AppSettings.lyricsSources.value,
            order = AppSettings.lyricsSourceOrder.value,
            prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
            title = forSnapshot.title,
            artist = forSnapshot.artist,
            durationMs = forSnapshot.lyricsDurationMs,
        )?.lines?.takeIf { lines ->
            lines.any { it.text.isNotBlank() && it.timeMs > 0L }
        } ?: return false
        trimCache(linesByTrack)
        linesByTrack[id] = cached
        lyricsMissedUnder.remove(id)
        return true
    }

    /** Lyrics for [id] settled one way or another: swap and redraw. */
    private fun onLyricsSettled(id: String) {
        if (pendingMediaId == id) {
            pendingLyricsSettled = true
            maybeSwapTrack()
        }
        if (displayedMediaId == id) {
            lyricWindowKey = null
            updateLyricWindow()
            ensureModeLines()
        }
    }

    /** The drawn (or incoming) track's synced lines. */
    internal fun fetchLyricsIfNeeded(
        forSnapshot: MediaWidgetSnapshot,
        forceRetry: Boolean = false,
    ) {
        val id = forSnapshot.mediaId ?: return
        if (!AppSettings.syncedLyrics.value ||
            AppSettings.lyricsSources.value.isEmpty()
        ) {
            return
        }
        if (primeCachedLyrics(forSnapshot)) {
            onLyricsSettled(id)
            return
        }
        if (id in lyricsInFlight) return
        val durationMs = forSnapshot.lyricsDurationMs
        val localUri = forSnapshot.localUri
        if (durationMs <= 0L && localUri == null) return
        if (!forceRetry && lyricsMissedUnder[id] == durationMs &&
            linesByTrack[id] == null
        ) {
            return
        }
        lyricsInFlight += id
        scope.launch {
            var embeddedPlain: List<LyricLine>? = null
            if (localUri != null) {
                val embedded = runCatching {
                    EmbeddedLyrics.forUri(this@AmbientActivity, localUri)
                }.getOrNull()
                if (embedded != null && EmbeddedLyrics.isSynced(embedded)) {
                    lyricsInFlight -= id
                    trimCache(linesByTrack)
                    linesByTrack[id] = embedded
                    lyricsMissedUnder.remove(id)
                    onLyricsSettled(id)
                    return@launch
                }
                embeddedPlain = embedded
            }
            val found = if (durationMs > 0L) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        LyricsRepository.lyrics(
                            videoId = id,
                            title = forSnapshot.title,
                            artist = forSnapshot.artist,
                            durationMs = durationMs,
                            album = forSnapshot.albumName,
                            sources = AppSettings.lyricsSources.value,
                            order = AppSettings.lyricsSourceOrder.value,
                            prioritizeSyllableSync =
                                AppSettings.prioritizeSyllableSync.value,
                        )?.lines
                    }.getOrNull()
                }
            } else {
                null
            }
            lyricsInFlight -= id
            val timed = found?.takeIf { lines ->
                lines.any { it.text.isNotBlank() && it.timeMs > 0L }
            }
            trimCache(linesByTrack)
            when {
                timed != null -> {
                    linesByTrack[id] = timed
                    lyricsMissedUnder.remove(id)
                }
                embeddedPlain != null -> {
                    linesByTrack[id] = embeddedPlain
                    lyricsMissedUnder[id] = durationMs
                }
                else -> {
                    linesByTrack.remove(id)
                    lyricsMissedUnder[id] = durationMs
                }
            }
            onLyricsSettled(id)
        }
    }

    internal fun trimCache(cache: LinkedHashMap<String, *>) {
        while (cache.size >= MAX_CACHED_TRACKS) {
            cache.remove(cache.keys.first())
        }
    }


    /** The notification icons at the foot of the screen. */
    internal fun refreshNotifications() {
        if (!::notificationRow.isInitialized) return
        val packages = if (
            style.showNotifications &&
            AmbientNotifications.isAccessEnabled(this)
        ) {
            AmbientNotifications.load(this)
        } else {
            emptyList()
        }
        if (packages == notificationKey) return
        notificationKey = packages
        notificationRow.removeAllViews()
        notificationRow.visibility = if (packages.isEmpty()) View.GONE else View.VISIBLE
        for (pkg in packages) {
            val icon = runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull() ?: continue
            val label = runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0))
            }.getOrNull()
            notificationRow.addView(FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0x40FFFFFF)
                }
                contentDescription = label
                addView(ImageView(this@AmbientActivity).apply {
                    layoutParams = FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
                    setImageDrawable(icon)
                })
            })
        }
    }

    internal fun tick() {
        if (!::clock.isInitialized) return
        maybeSwapTrack()
        val nowDate = Date()
        clock.text = AmbientStyleRender.clockText(this, style, nowDate)
        date.text = AmbientStyleRender.dateText(style, nowDate)
        updateBattery(nowDate)
        val now = SystemClock.elapsedRealtime()
        progress.progress = displayed.progressAt(now)
        elapsed.text = if (displayed.durationMs > 0L) {
            MediaWidgetSnapshot.formatTime(displayed.positionAt(now))
        } else {
            ""
        }
        duration.text = if (displayed.durationMs > 0L) {
            MediaWidgetSnapshot.formatTime(displayed.durationMs)
        } else {
            ""
        }
        updateLyricWindow()
        if (!snapshot.isPlaying && pausedSinceMs > 0L && now - pausedSinceMs > PAUSED_TIMEOUT_MS) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private companion object {
        const val TICK_MS = 500L

        /** Saver pace when no karaoke sweep is running. */
        const val TICK_SAVER_MS = 1_000L

        /** Quality pace while a word-timed line is sung. */
        const val KARAOKE_TICK_QUALITY_MS = 33L

        /** Appearances the gesture hint is shown for. */
        const val HINT_MAX_SHOWS = 3

        const val HINT_VISIBLE_MS = 4_500L

        /** The karaoke sweep's pace while a word-timed line is sung. */
        const val KARAOKE_TICK_MS = 50L

        /** How long a paused ambient screen holds the display awake. */
        const val PAUSED_TIMEOUT_MS = 60_000L

        /** Longest a track change waits for its artwork and lyrics to land together before the. */
        const val SWAP_TIMEOUT_MS = 1_400L

        /** Tracks whose lines are kept while ambient is up. */
        const val MAX_CACHED_TRACKS = 6
    }
}
