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
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.GestureDetector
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
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.R
import com.lilybloom.music.data.ArtworkPrefetch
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
import com.lilybloom.music.ui.fonts.BuiltInLyricFonts
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.builtInTypeface
import com.lilybloom.music.widget.MediaWidgetActions
import com.lilybloom.music.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Which small line, if any, hangs under the ambient window's sung line. */
enum class AmbientLyricMode { ORIGINAL, ROMANIZED, TRANSLATED }

/** The ambient lock screen: the whole display becomes a compact music player over the. */
class AmbientActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var background: ImageView
    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var lyricViews: List<TextView>

    /** The small translated or romanized line under the sung line. */
    private lateinit var subLyricView: TextView

    /** The centre slot's container, grown by the small line's room. */
    private lateinit var centreLyricSlot: LinearLayout
    private var centreSlotBaseHeightPx: Int = 0
    private var centreSubHeightPx: Int = 0
    private var subLyricShown: Boolean = false
    private lateinit var title: TextView
    private lateinit var artist: TextView
    private lateinit var progress: ProgressBar
    private lateinit var elapsed: TextView
    private lateinit var duration: TextView
    private lateinit var lyricWindow: LinearLayout
    private lateinit var toggle: ImageButton
    private lateinit var like: ImageButton
    private lateinit var shuffle: ImageButton
    private lateinit var translate: ImageButton
    private lateinit var globe: ImageButton
    private lateinit var notificationRow: LinearLayout

    /** The listener's ambient style, re-read whenever it changes. */
    private var style: AmbientStyle = AmbientStyle()

    /** The cover as loaded, before any blur the style asks for. */
    private var artworkBitmap: Bitmap? = null

    /** The precomputed blurred cover, and the blur it was made at. */
    private var blurredArtwork: Bitmap? = null
    private var blurredArtworkFor: Bitmap? = null
    private var blurredArtworkPercent: Int = Int.MIN_VALUE

    /** Whether the centre line is mid-sweep, for the tick's pace. */
    private var karaokeActive = false

    /** The live snapshot: transport state always follows this one. */
    private var snapshot: MediaWidgetSnapshot = MediaWidgetSnapshot.EMPTY

    /** The track actually drawn — title, artist, artwork. */
    private var displayed: MediaWidgetSnapshot = MediaWidgetSnapshot.EMPTY
    private var displayedMediaId: String? = null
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
    private val linesByTrack = LinkedHashMap<String, List<LyricLine>?>()
    private val romanizedByTrack = LinkedHashMap<String, List<LyricLine>>()
    private val translatedByTrack = LinkedHashMap<String, List<LyricLine>>()
    private val lyricsInFlight = mutableSetOf<String>()
    /** Duration each track's lookup last missed under; a new length re-asks. */
    private val lyricsMissedUnder = mutableMapOf<String, Long>()
    private val modeAttempted = mutableSetOf<String>()

    private var lyricMode: AmbientLyricMode = AmbientLyricMode.ORIGINAL
    private var modeLoading = false
    private var lyricWindowKey: String? = null
    private var lyricLineAnimator: ValueAnimator? = null
    private var lastSungMediaId: String? = null
    private var lastSungIndex = -1
    private var lyricBoundaryKey: String? = null
    private val lyricBoundary = Runnable {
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
                    applyStyle()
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
            handler.postDelayed(this, if (karaokeActive) KARAOKE_TICK_MS else TICK_MS)
        }
    }

    /** Double tap returns to the keyguard; a single tap is nothing. */
    private val doubleTapDetector by lazy {
        GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(event: MotionEvent): Boolean = true

                override fun onDoubleTap(event: MotionEvent): Boolean {
                    closeCleanly()
                    return true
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
        window.attributes = window.attributes.apply { screenBrightness = BRIGHTNESS }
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
        applyStyle()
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
        AmbientFullScreen.isShowing = true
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun buildLayout(): View {
        background = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = getString(R.string.widget_artwork)
        }
        val scrim = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x8C000000.toInt(), 0x33000000, 0x59000000, 0xD9000000.toInt()),
            ).apply {
                setGradientCenter(0.5f, 0.45f)
            }
        }

        clock = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 64f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setShadowLayer(12f, 0f, 2f, 0x66000000)
        }
        date = TextView(this).apply {
            setTextColor(0xE6FFFFFF.toInt())
            textSize = 15f
            gravity = Gravity.CENTER
            includeFontPadding = false
            setShadowLayer(8f, 0f, 1f, 0x66000000)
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
        val times = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
            addView(elapsed, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(duration, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

        translate = ImageButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setImageResource(R.drawable.ic_widget_translate)
            setBackgroundResource(R.drawable.widget_transport_button)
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
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setImageResource(R.drawable.ic_widget_globe)
            setBackgroundResource(R.drawable.widget_transport_button)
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
            ).apply { topMargin = dp(10) }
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

        notificationRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(22) }
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(44), dp(28), dp(26))
            addView(clock)
            addView(date)
            addView(Space(this@AmbientActivity), LinearLayout.LayoutParams(1, 0, 1f))
            addView(lyricWindow)
            addView(Space(this@AmbientActivity), LinearLayout.LayoutParams(1, 0, 1f))
            addView(title)
            addView(artist)
            addView(progress)
            addView(times)
            addView(transport)
            addView(notificationRow)
        }

        val close = ImageButton(this).apply {
            setImageResource(R.drawable.ic_island_close)
            setBackgroundResource(R.drawable.widget_transport_button)
            contentDescription = getString(R.string.cancel)
            layoutParams = FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(20)
                marginEnd = dp(16)
            }
            val pad = dp(14)
            setPadding(pad, pad, pad, pad)
            setOnClickListener { closeCleanly() }
        }

        return FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(this@AmbientActivity.background)
            addView(scrim)
            addView(
                column,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            addView(close)
            val doubleTap = View.OnTouchListener { _, event ->
                doubleTapDetector.onTouchEvent(event)
                true
            }
            setOnTouchListener(doubleTap)
            column.setOnTouchListener(doubleTap)
        }
    }

    private fun timeLabel(gravity: Int): TextView = TextView(this).apply {
        setTextColor(0xB3FFFFFF.toInt())
        textSize = 12f
        this.gravity = gravity
        includeFontPadding = false
    }

    private fun transportButton(icon: Int, description: Int, action: String, sizeDp: Int): ImageButton =
        ImageButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            setImageResource(icon)
            setBackgroundResource(R.drawable.widget_transport_button)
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
        shuffle.setBackgroundResource(
            if (snapshot.shuffleEnabled) R.drawable.widget_toggle_on else R.drawable.widget_transport_button,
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
        artist.visibility = if (displayed.artist.isBlank()) View.GONE else View.VISIBLE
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
            val sized = url.artworkAt(PLAYER_ART_PX) ?: url
            ArtworkPrefetch.enqueue(this, listOf(sized), PLAYER_ART_PX)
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
    private fun fetchLyricsIfNeeded(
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

    private fun trimCache(cache: LinkedHashMap<String, *>) {
        while (cache.size >= MAX_CACHED_TRACKS) {
            cache.remove(cache.keys.first())
        }
    }

    // ---- style ----

    /** Draws the listener's [style] onto the screen already built. */
    private fun applyStyle() {
        if (!::clock.isInitialized) return
        val text = style.textColorArgb
        clock.visibility = if (style.showClock) View.VISIBLE else View.GONE
        clock.textSize = 64f * style.scale(style.clockSizePercent)
        clock.setTextColor(text)
        date.visibility = if (style.showDate) View.VISIBLE else View.GONE
        date.textSize = 15f * style.scale(style.dateSizePercent)
        date.setTextColor(withAlpha(text, 0.90f))
        title.setTextColor(text)
        artist.setTextColor(withAlpha(text, 0.80f))
        elapsed.setTextColor(withAlpha(text, 0.70f))
        duration.setTextColor(withAlpha(text, 0.70f))
        (progress.progressDrawable as? LayerDrawable)
            ?.findDrawableByLayerId(android.R.id.progress)
            ?.mutate()
            ?.setTint(style.accentColorArgb)
        translate.visibility = if (style.showTranslateButton) View.VISIBLE else View.GONE
        globe.visibility = if (style.showRomanizationButton) View.VISIBLE else View.GONE
        shuffle.visibility = if (style.showShuffleButton) View.VISIBLE else View.GONE
        if (!style.showFavoriteButton) {
            like.visibility = View.GONE
        } else if (like.visibility == View.GONE) {
            like.visibility = if (snapshot.canLike) View.VISIBLE else View.INVISIBLE
        }
        rebuildLyricSlots()
        setArtwork(artworkBitmap)
        lyricWindowKey = null
        updateLyricWindow()
        updateLyricButtons()
    }

    /** The lyric slots at the style's line count, face and size. */
    private fun rebuildLyricSlots() {
        val count = style.lineCount
        val centre = count / 2
        val scale = style.scale(style.lyricSizePercent)
        cancelLyricLineTransition()
        lyricWindow.removeAllViews()
        subLyricShown = false
        lyricViews = (0 until count).map { slot ->
            val distance = kotlin.math.abs(slot - centre)
            TextView(this).apply {
                setTextColor(
                    withAlpha(
                        style.textColorArgb,
                        when (distance) {
                            0 -> 1f
                            1 -> 0.70f
                            else -> 0.45f
                        },
                    ),
                )
                textSize = when (distance) {
                    0 -> 25f
                    1 -> 17f
                    else -> 15f
                } * scale
                val (face, fakeBold) = lyricTypeface(if (distance == 0) 500 else 400)
                typeface = face
                paint.isFakeBoldText = fakeBold
                gravity = Gravity.CENTER
                maxLines = if (distance == 0) 2 else 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setShadowLayer(14f, 0f, 2f, 0x80000000.toInt())
                setPadding(dp(8), 0, dp(8), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(
                        (
                            when (distance) {
                                0 -> 72
                                1 -> 38
                                else -> 32
                            } * scale
                            ).toInt().coerceAtLeast(24),
                    ),
                )
            }
        }
        centreSlotBaseHeightPx =
            (lyricViews[centre].layoutParams as LinearLayout.LayoutParams).height
        centreSubHeightPx = dp((42 * scale).toInt().coerceAtLeast(28))
        subLyricView = TextView(this).apply {
            setTextColor(withAlpha(style.textColorArgb, 0.85f))
            textSize = 15f * scale
            val (face, fakeBold) = lyricTypeface(400)
            typeface = face
            paint.isFakeBoldText = fakeBold
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(12f, 0f, 2f, 0x80000000.toInt())
            setPadding(dp(8), dp(2), dp(8), 0)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                centreSubHeightPx,
            )
        }
        lyricViews.forEachIndexed { slot, view ->
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (view.layoutParams as LinearLayout.LayoutParams).height,
                )
                addView(view)
                if (slot == centre) addView(subLyricView)
            }
            if (slot == centre) centreLyricSlot = container
            lyricWindow.addView(container)
        }
    }

    /** The chosen lyric face at [weight]: the imported TTF/OTF when that is the choice. */
    private fun lyricTypeface(weight: Int): Pair<Typeface, Boolean> {
        if (style.fontChoice == ImportedFonts.CHOICE_IMPORTED) {
            ImportedFonts.typefaceFor(style.fontImportedPath, weight)?.let { return it }
        }
        val font = BuiltInLyricFonts.firstOrNull { it.id == style.fontChoice }
            ?: BuiltInLyricFonts.firstOrNull {
                it.id == AmbientStyle.DEFAULT_FONT_CHOICE
            }
            ?: BuiltInLyricFonts.first()
        return builtInTypeface(this, font, weight)
    }

    /** The cover on screen, full or blurred as the style asks. */
    private fun setArtwork(bitmap: Bitmap?) {
        artworkBitmap = bitmap
        if (!::background.isInitialized) return
        if (bitmap == null) {
            background.setImageDrawable(null)
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            background.setRenderEffect(null)
        }
        val blurred = style.artworkStyle == AmbientArtworkStyle.BLUR
        background.setImageBitmap(if (blurred) softened(bitmap) else bitmap)
    }

    /** A cover shrunk until its detail is gone, cached per cover. */
    private fun softened(bitmap: Bitmap): Bitmap {
        if (blurredArtworkFor === bitmap &&
            blurredArtworkPercent == style.blurPercent
        ) {
            blurredArtwork?.let { return it }
        }
        val divisor = (24f * style.scale(style.blurPercent)).toInt().coerceIn(6, 48)
        val width = (bitmap.width / divisor).coerceAtLeast(8)
        val height = (bitmap.height / divisor).coerceAtLeast(8)
        val softened = runCatching {
            Bitmap.createScaledBitmap(bitmap, width, height, true)
        }.getOrDefault(bitmap)
        blurredArtwork = softened
        blurredArtworkFor = bitmap
        blurredArtworkPercent = style.blurPercent
        return softened
    }

    private fun withAlpha(argb: Int, alpha: Float): Int =
        Color.argb(
            (alpha.coerceIn(0f, 1f) * 255f).toInt(),
            Color.red(argb),
            Color.green(argb),
            Color.blue(argb),
        )

    // ---- lyric window, translate and the globe ----

    /** The displayed track's original lines. */
    private fun originalLines(): List<LyricLine>? =
        displayedMediaId?.let { linesByTrack[it] }

    /** The converted lines for the chosen mode, index-aligned with [originalLines] by the. */
    private fun subLines(): List<LyricLine>? {
        val id = displayedMediaId ?: return null
        return when (lyricMode) {
            AmbientLyricMode.ORIGINAL -> null
            AmbientLyricMode.ROMANIZED -> romanizedByTrack[id]
            AmbientLyricMode.TRANSLATED -> translatedByTrack[id]
        }
    }

    /** Fills the slots around the line being sung. */
    private fun updateLyricWindow() {
        if (!::lyricViews.isInitialized || lyricViews.isEmpty()) return
        val centre = lyricViews.size / 2
        val now = SystemClock.elapsedRealtime()
        val lines = originalLines()
            ?.withIndex()
            ?.filter { it.value.text.isNotBlank() }
            .orEmpty()
        if (lines.isEmpty() || lines.none { it.value.timeMs > 0L }) {
            cancelLyricBoundary()
            lastSungMediaId = null
            lastSungIndex = -1
            karaokeActive = false
            val line = if (displayedMediaId == snapshot.mediaId) {
                snapshot.lyricLine
            } else {
                displayed.lyricLine
            }
            val key = "single|$displayedMediaId|${lyricViews.size}|$line"
            if (key == lyricWindowKey) return
            lyricWindowKey = key
            lyricViews.forEachIndexed { slot, view ->
                view.text = if (slot == centre) line else ""
            }
            setSubLyric(null, sweep = false, revealed = -1f)
            return
        }
        val positionMs = lyricWordPositionMs(
            displayed.positionAt(now), AppSettings.lyricsOffsetMs.value,
        )
        val lineAtMs = positionMs + LYRIC_LINE_LEAD_BEYOND_WORD_MS
        var current = lyricActiveLineIndex(lines, positionMs, { it.value.timeMs })
        if (current < 0) current = 0
        val sung = lines[current].value
        scheduleLyricBoundary(lines, current, positionMs)
        val sub = subLines()
            ?.getOrNull(lines[current].index)
            ?.takeIf { it.text.isNotBlank() && it.text.differsFrom(sung.text) }
        val sweep = style.karaoke &&
            (sung.isWordSynced || sung.timingSource?.isWordSynced == true)
        karaokeActive = sweep && snapshot.isPlaying
        val sweepAtMs = lyricSweepPositionMs(
            positionMs, sung.timeMs,
            sung.words.lastOrNull()?.endMs ?: sung.endMs,
            sung.words.lastOrNull()?.startMs ?: sung.timeMs,
            lines.getOrNull(current + 1)?.value?.timeMs,
        )
        val revealed = if (sweep) sung.revealedChars(sweepAtMs) else -1f
        val subRevealed = if (sweep && sub != null) {
            sub.revealedChars(sweepAtMs)
        } else {
            -1f
        }
        val key = "window|$displayedMediaId|$lyricMode|$current|" +
            "${lyricViews.size}|${sung.text}|${revealed.toInt()}|" +
            "${((revealed % 1f) * 4f).toInt()}|${sub?.text}|" +
            "${subRevealed.toInt()}|${((subRevealed % 1f) * 4f).toInt()}"
        if (key == lyricWindowKey) return
        lyricWindowKey = key
        lyricViews.forEachIndexed { slot, view ->
            val index = current + (slot - centre)
            val line = lines.getOrNull(index)?.value
            view.text = when {
                line == null -> ""
                slot == centre && sweep -> karaokeText(line, revealed)
                else -> line.text
            }
        }
        setSubLyric(sub, sweep, subRevealed)
        val naturalStep = displayed.isPlaying &&
            lineAtMs >= sung.timeMs &&
            lastSungMediaId == displayedMediaId &&
            current == lastSungIndex + 1
        lastSungMediaId = displayedMediaId
        lastSungIndex = if (lineAtMs < lines.first().value.timeMs) {
            -1
        } else {
            current
        }
        if (naturalStep) {
            val nextGapMs = lines.getOrNull(current + 1)?.value?.timeMs
                ?.minus(lineAtMs)
            animateLyricLineChange(nextGapMs)
        }
    }

    /** Wakes the lyric window at the next line's own timestamp. */
    private fun scheduleLyricBoundary(
        lines: List<IndexedValue<LyricLine>>,
        current: Int,
        positionMs: Long,
    ) {
        val nextIndex = if (
            positionMs < lyricLineActivationMs(null, lines.first().value.timeMs)
        ) {
            0
        } else {
            current + 1
        }
        val next = lines.getOrNull(nextIndex)?.value
        if (!displayed.isPlaying || next == null) {
            cancelLyricBoundary()
            return
        }
        val key = "$displayedMediaId|$nextIndex|${next.timeMs}"
        if (key == lyricBoundaryKey) return
        val delayMs = lyricLineActivationMs(
            lines.getOrNull(nextIndex - 1)?.value?.timeMs, next.timeMs,
        ) - positionMs
        if (delayMs <= 0L) {
            cancelLyricBoundary()
            return
        }
        handler.removeCallbacks(lyricBoundary)
        lyricBoundaryKey = key
        val wakeMs = if (delayMs > LYRIC_BOUNDARY_LEAD_MS * 2) {
            delayMs - LYRIC_BOUNDARY_LEAD_MS
        } else {
            delayMs
        }
        handler.postDelayed(lyricBoundary, wakeMs)
    }

    private fun cancelLyricBoundary() {
        handler.removeCallbacks(lyricBoundary)
        lyricBoundaryKey = null
    }

    /** The line change as one continuous roll, precise rather than approximate. */
    private fun animateLyricLineChange(nextGapMs: Long?) {
        if (!::lyricWindow.isInitialized || lyricViews.isEmpty()) return
        val containers = (0 until lyricWindow.childCount)
            .map { lyricWindow.getChildAt(it) }
        if (containers.size != lyricViews.size) return
        val centre = lyricViews.size / 2

        val laidOut = containers.all { it.height > 0 } &&
            lyricViews.all { it.height > 0 }
        val centres = if (laidOut) {
            containers.mapIndexed { slot, container ->
                container.top + lyricViews[slot].top +
                    lyricViews[slot].height / 2f
            }
        } else {
            var top = 0f
            containers.map { container ->
                val height = container.layoutParams?.height
                    ?.takeIf { it > 0 }?.toFloat() ?: dp(38).toFloat()
                (top + height / 2f).also { top += height }
            }
        }

        val prevTranslation = containers.map { it.translationY }
        val prevScale = containers.map { it.scaleX }
        val prevAlpha = containers.map { it.alpha }
        lyricLineAnimator?.let { previous ->
            previous.removeAllUpdateListeners()
            previous.removeAllListeners()
            previous.cancel()
        }
        lyricLineAnimator = null
        lyricWindow.translationY = 0f

        fun colourAlpha(slot: Int): Float =
            when (kotlin.math.abs(slot - centre)) {
                0 -> 1f
                1 -> 0.70f
                else -> 0.45f
            }

        val count = containers.size
        val startY = FloatArray(count)
        val startScale = FloatArray(count)
        val startAlpha = FloatArray(count)
        val delays = LongArray(count)
        for (slot in 0 until count) {
            val source = slot + 1
            if (source < count) {
                startY[slot] = centres[source] +
                    prevTranslation[source] - centres[slot]
                startScale[slot] = (
                    lyricViews[source].textSize * prevScale[source] /
                        lyricViews[slot].textSize
                    ).coerceIn(0.55f, 1.55f)
                startAlpha[slot] = (
                    colourAlpha(source) * prevAlpha[source] /
                        colourAlpha(slot)
                    ).coerceIn(0f, 1f)
            } else {
                val pitch = if (count > 1) {
                    centres[count - 1] - centres[count - 2]
                } else {
                    (containers[slot].height.takeIf { it > 0 }
                        ?: dp(72)) * 0.55f
                }
                startY[slot] = pitch + prevTranslation[slot]
                startScale[slot] = 1f
                startAlpha[slot] = 0f
            }
            delays[slot] = kotlin.math.abs(slot - centre) *
                LYRIC_FAN_STEP_MS
            val container = containers[slot]
            container.pivotX = container.width / 2f
            container.pivotY = if (laidOut) {
                lyricViews[slot].top + lyricViews[slot].height / 2f
            } else {
                container.height / 2f
            }
            container.translationY = startY[slot]
            container.scaleX = startScale[slot]
            container.scaleY = startScale[slot]
            container.alpha = startAlpha[slot]
        }
        lyricViews.getOrNull(centre)?.alpha = 1f
        if (::subLyricView.isInitialized) subLyricView.alpha = 1f

        val settleMs = if (nextGapMs == null) {
            LYRIC_LINE_CHANGE_MS
        } else {
            (nextGapMs * 0.45f).toLong().coerceIn(
                LYRIC_LINE_CHANGE_MIN_MS,
                LYRIC_LINE_CHANGE_MS,
            )
        }
        val totalMs = settleMs + (delays.maxOrNull() ?: 0L)
        val easing = PathInterpolator(0.41f, 0f, 0.12f, 0.99f)
        lyricLineAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = totalMs
            interpolator = LinearInterpolator()
            addUpdateListener { animator ->
                val elapsedMs = animator.currentPlayTime.toFloat()
                for (slot in 0 until count) {
                    val local = (
                        (elapsedMs - delays[slot]) / settleMs
                        ).coerceIn(0f, 1f)
                    val fraction = easing.getInterpolation(local)
                    val container = containers[slot]
                    container.translationY = startY[slot] * (1f - fraction)
                    val scale = startScale[slot] +
                        (1f - startScale[slot]) * fraction
                    container.scaleX = scale
                    container.scaleY = scale
                    container.alpha = startAlpha[slot] +
                        (1f - startAlpha[slot]) * fraction
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    resetLyricSlotTransforms()
                    if (lyricLineAnimator === animation) {
                        lyricLineAnimator = null
                    }
                }
            })
            start()
        }
    }

    /** Every lyric slot back at rest: no offset, scale or fade. */
    private fun resetLyricSlotTransforms() {
        if (::lyricWindow.isInitialized) {
            lyricWindow.translationY = 0f
            for (slot in 0 until lyricWindow.childCount) {
                lyricWindow.getChildAt(slot).apply {
                    translationY = 0f
                    scaleX = 1f
                    scaleY = 1f
                    alpha = 1f
                }
            }
        }
        if (::lyricViews.isInitialized) {
            lyricViews.getOrNull(lyricViews.size / 2)?.alpha = 1f
        }
        if (::subLyricView.isInitialized) subLyricView.alpha = 1f
    }

    /** Stops a line roll and leaves the window at rest. */
    private fun cancelLyricLineTransition() {
        lyricLineAnimator?.cancel()
        lyricLineAnimator = null
        resetLyricSlotTransforms()
    }

    /** The small line under the sung one: shown only while a conversion for the sung line is. */
    private fun setSubLyric(sub: LyricLine?, sweep: Boolean, revealed: Float) {
        if (!::subLyricView.isInitialized || !::centreLyricSlot.isInitialized) return
        val shown = sub != null
        if (shown != subLyricShown) {
            subLyricShown = shown
            subLyricView.visibility = if (shown) View.VISIBLE else View.GONE
            centreLyricSlot.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                centreSlotBaseHeightPx + if (shown) centreSubHeightPx else 0,
            )
            lyricViews.getOrNull(lyricViews.size / 2)?.gravity = if (shown) {
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            } else {
                Gravity.CENTER
            }
        }
        subLyricView.text = when {
            sub == null -> ""
            sweep -> karaokeText(sub, revealed)
            else -> sub.text
        }
    }

    /** A line mid-sweep — the sung line, or the small converted line under it at its. */
    private fun karaokeText(line: LyricLine, revealed: Float): CharSequence {
        val text = line.text
        val sung = revealed.coerceIn(0f, text.length.toFloat())
        val whole = sung.toInt()
        val spannable = SpannableString(text)
        spannable.setSpan(
            ForegroundColorSpan(withAlpha(style.textColorArgb, 0.42f)),
            0,
            text.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        if (whole > 0) {
            spannable.setSpan(
                ForegroundColorSpan(style.accentColorArgb),
                0,
                whole,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        val partial = sung - whole
        if (partial > 0f && whole < text.length) {
            spannable.setSpan(
                ForegroundColorSpan(
                    blendColors(
                        withAlpha(style.textColorArgb, 0.42f),
                        style.accentColorArgb,
                        partial,
                    ),
                ),
                whole,
                whole + 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return spannable
    }

    /** [from] moved [fraction] of the way to [to], channel by channel. */
    private fun blendColors(from: Int, to: Int, fraction: Float): Int {
        fun channel(a: Int, b: Int): Int =
            (a + (b - a) * fraction.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return Color.argb(
            channel(Color.alpha(from), Color.alpha(to)),
            channel(Color.red(from), Color.red(to)),
            channel(Color.green(from), Color.green(to)),
            channel(Color.blue(from), Color.blue(to)),
        )
    }

    /** One of the two lyric buttons tapped: translate or the romanization globe. */
    private fun toggleLyricMode(mode: AmbientLyricMode) {
        lyricMode = if (lyricMode == mode) AmbientLyricMode.ORIGINAL else mode
        AmbientPreferences.setLyricMode(this, lyricMode)
        modeAttempted.removeAll { it.endsWith("|$displayedMediaId") }
        lyricWindowKey = null
        updateLyricWindow()
        ensureModeLines()
        updateLyricButtons()
    }

    /** Romanized or translated lines for the displayed track. */
    private fun ensureModeLines() {
        if (lyricMode == AmbientLyricMode.ORIGINAL) {
            modeLoading = false
            updateLyricButtons()
            return
        }
        val id = displayedMediaId ?: return
        val cache = if (lyricMode == AmbientLyricMode.ROMANIZED) {
            romanizedByTrack
        } else {
            translatedByTrack
        }
        if (cache.containsKey(id)) {
            modeLoading = false
            lyricWindowKey = null
            updateLyricWindow()
            updateLyricButtons()
            return
        }
        val original = linesByTrack[id]
        if (original.isNullOrEmpty()) {
            modeLoading = false
            fetchLyricsIfNeeded(displayed, forceRetry = true)
            updateLyricButtons()
            return
        }
        val attemptKey = "$lyricMode|$id"
        if (attemptKey in modeAttempted) {
            modeLoading = false
            updateLyricButtons()
            return
        }
        modeAttempted += attemptKey
        modeLoading = true
        updateLyricButtons()
        val mode = lyricMode
        val target = AppSettings.translationLanguage.value
            .ifBlank { Locale.getDefault().toLanguageTag() }
        scope.launch {
            val converted: List<LyricLine>? = withContext(Dispatchers.IO) {
                runCatching {
                    when (mode) {
                        AmbientLyricMode.ROMANIZED ->
                            when (val result = LyricsTranslation.romanize(id, original, target)) {
                                is LyricsTranslation.RomanizationResult.Romanized -> result.lines
                                LyricsTranslation.RomanizationResult.AlreadyRomanized -> null
                                LyricsTranslation.RomanizationResult.Unavailable -> null
                            }
                        AmbientLyricMode.TRANSLATED ->
                            when (val result = LyricsTranslation.translate(id, original, target)) {
                                is LyricsTranslation.Result.Translated -> result.lines
                                is LyricsTranslation.Result.SameLanguage -> null
                                LyricsTranslation.Result.Unavailable -> null
                            }
                        AmbientLyricMode.ORIGINAL -> null
                    }
                }.getOrNull()
            }
            if (converted != null) {
                trimCache(cache)
                cache[id] = converted
            }
            if (displayedMediaId != id || lyricMode != mode) return@launch
            modeLoading = false
            if (converted == null) {
                lyricMode = AmbientLyricMode.ORIGINAL
                AmbientPreferences.setLyricMode(this@AmbientActivity, lyricMode)
            }
            lyricWindowKey = null
            updateLyricWindow()
            ensureModeLines()
            updateLyricButtons()
        }
    }

    /** Both lyric buttons' lit state and spoken labels follow the mode. */
    private fun updateLyricButtons() {
        if (!::globe.isInitialized || !::translate.isInitialized) return
        val loading = modeLoading
        translate.setBackgroundResource(
            if (lyricMode == AmbientLyricMode.TRANSLATED) {
                R.drawable.widget_toggle_on
            } else {
                R.drawable.widget_transport_button
            },
        )
        translate.alpha = if (loading && lyricMode == AmbientLyricMode.TRANSLATED) {
            0.55f
        } else {
            1f
        }
        translate.contentDescription = getString(
            when {
                loading && lyricMode == AmbientLyricMode.TRANSLATED ->
                    R.string.ambient_lyrics_loading
                lyricMode == AmbientLyricMode.TRANSLATED ->
                    R.string.ambient_lyrics_translated_on
                else -> R.string.ambient_lyrics_translated_off
            },
        )
        globe.setBackgroundResource(
            if (lyricMode == AmbientLyricMode.ROMANIZED) {
                R.drawable.widget_toggle_on
            } else {
                R.drawable.widget_transport_button
            },
        )
        globe.alpha = if (loading && lyricMode == AmbientLyricMode.ROMANIZED) {
            0.55f
        } else {
            1f
        }
        globe.contentDescription = getString(
            when {
                loading && lyricMode == AmbientLyricMode.ROMANIZED ->
                    R.string.ambient_lyrics_loading
                lyricMode == AmbientLyricMode.ROMANIZED ->
                    R.string.ambient_lyrics_romanized_on
                else -> R.string.ambient_lyrics_romanized_off
            },
        )
    }

    /** The notification icons at the foot of the screen. */
    private fun refreshNotifications() {
        if (!::notificationRow.isInitialized) return
        val packages = if (AmbientNotifications.isAccessEnabled(this)) {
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

    private fun tick() {
        if (!::clock.isInitialized) return
        maybeSwapTrack()
        val nowDate = Date()
        clock.text = SimpleDateFormat(
            if (android.text.format.DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm",
            Locale.getDefault(),
        ).format(nowDate)
        date.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(nowDate)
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
        /** Window brightness while ambient is up. */
        const val BRIGHTNESS = 0.20f

        const val TICK_MS = 500L

        /** The karaoke sweep's pace while a word-timed line is sung. */
        const val KARAOKE_TICK_MS = 50L

        /** The player's lyric settle, shared by the ambient roll. */
        const val LYRIC_LINE_CHANGE_MS = 400L

        /** Fastest settle, for lines that follow each other closely. */
        const val LYRIC_LINE_CHANGE_MIN_MS = 240L

        /** How far each row from the centre trails the roll. */
        const val LYRIC_FAN_STEP_MS = 16L
        const val LYRIC_BOUNDARY_LEAD_MS = 8L

        /** How long a paused ambient screen holds the display awake. */
        const val PAUSED_TIMEOUT_MS = 60_000L

        /** Longest a track change waits for its artwork and lyrics to land together before the. */
        const val SWAP_TIMEOUT_MS = 1_400L

        /** Tracks whose lines are kept while ambient is up. */
        const val MAX_CACHED_TRACKS = 6
    }
}

/** Whether a converted line says anything the original did not already say. */
private fun String.differsFrom(original: String): Boolean =
    trim().lowercase(Locale.ROOT) != original.trim().lowercase(Locale.ROOT)
