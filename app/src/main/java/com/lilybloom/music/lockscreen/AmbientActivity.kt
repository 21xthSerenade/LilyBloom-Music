package com.lilybloom.music.lockscreen

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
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
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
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
import com.lilybloom.music.playback.ACTION_TOGGLE_FAVORITE
import com.lilybloom.music.playback.ACTION_TOGGLE_SHUFFLE
import com.lilybloom.music.playback.PlaybackService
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

/** One transport tap on the ambient row. */
private enum class AmbientTransport { TOGGLE, PREVIOUS, NEXT, LIKE, SHUFFLE, REPEAT }

/**
 * The ambient lock screen: the whole display becomes a compact music
 * player over the artwork, full-bleed.
 *
 * Not floating lyrics, and not a takeover of the phone's real
 * always-on display — that surface belongs to the system and the OEM,
 * and the media card there is LilyBloom's presence on it. This is the
 * player a listener opens from a widget's ambient button and leaves
 * over the lock screen ([android.R.attr.showWhenLocked] in the
 * manifest): clock and date at the top the way a lock screen carries
 * them, a window of lyric lines in the centre with the line being
 * sung always in the middle slot and lit, title and artist, progress
 * with times, and one transport row in the player's order: translate
 * and favourite on the left, previous, play-pause and next in the
 * centre, shuffle, repeat and the romanization globe on the right. Translate
 * and the globe work the way the player's do: the original words
 * always stay, and the translation or romanization (romaji, pinyin,
 * hangul romanization and the rest) hangs under the sung line in
 * small type, from the same engine the player uses; lighting one
 * puts the other out, since only one small line hangs there at a
 * time. Where the provider timed the words, the centre line lights
 * word by word in a karaoke sweep and the small line sweeps with
 * it, its light projected proportionally from the original's own
 * timing; a line-synced provider falls back to the plain window
 * with the sung line lit whole and the small line lit with it.
 * How all of it looks — lyric face and size, how many lines, karaoke, artwork full or blurred,
 * clock and date, which side buttons show, text and accent colours —
 * is the listener's, in [AmbientStyle], read live so a settings
 * change lands on the screen already up. At the very foot sits the row
 * of notification icons — other apps' live notifications as their
 * app icons, when the optional notification access is granted
 * ([AmbientNotifications]). Without that access the row is simply
 * absent and everything else works the same; it is an extra, never a
 * gate.
 *
 * A track change swaps as one piece: artwork, title, artist and
 * lyrics appear together, never the new title over the old cover.
 * The incoming cover is read from the player's own memory-cache slot
 * (the one neighbour prefetch warms) and the incoming lyrics from the
 * shared repository cache; while either is still loading the old
 * track stays drawn whole, and a short timeout swaps the words in
 * anyway so a dead network cannot pin a finished song on screen.
 *
 * Leaving is deliberate: a double tap anywhere that is not a button
 * returns to the keyguard, a single tap does nothing, and unlocking
 * closes ambient cleanly — its own task is removed, so the listener
 * lands back where they were before locking instead of being thrown
 * at the app's home or the launcher by a stacked ambient task.
 *
 * The artwork is the background, drawn at the player's own rung and
 * dimmed by a gradient scrim rather than shrunk to a thumbnail on
 * black. The window still runs dim and the screen is kept on only
 * while something is playing; paused, it lets go after
 * [PAUSED_TIMEOUT_MS] and the phone sleeps as usual.
 *
 * State comes from [MediaWidgetSnapshot], the same file the widgets
 * read, watched for changes — the playback service already publishes
 * every track change, lyric line and play/pause there, so this screen
 * needs no media controller of its own to stay current. Transport taps
 * run on a controller bound for this screen's lifetime, the island and
 * floating popup's own path: the widget PendingIntent round trip left
 * every button rippling over a command that could arrive late or not
 * at all from over the keyguard, with no state coming back to show for
 * the tap. The PendingIntent stays only as the fallback for a session
 * that never connects.
 */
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
    private lateinit var repeat: ImageButton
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

    /**
     * The track actually drawn — title, artist, artwork, lyrics and
     * progress all belong to it, and they only move to the next track
     * together (see [maybeSwapTrack]).
     */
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

    // The session, bound while this screen is up. Commands tapped
    // before it connects queue in order and run on connect, so a tap
    // in the first frame is never dropped.
    private var controller: MediaController? = null
    private var controllerFuture:
        com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private val pendingTransport = mutableListOf<AmbientTransport>()
    private var controllerFailed = false

    // What a tap just asked for, held over the snapshot until the
    // service publishes it back (or it expires unconfirmed), so a
    // lyric-line publish racing the command cannot repaint the
    // pre-tap glyph and make the button read as dead.
    private var optimisticAtMs: Long = 0L
    private var optimisticMediaId: String? = null
    private var optimisticPlaying: Boolean? = null
    private var optimisticShuffle: Boolean? = null
    private var optimisticRepeat: Int? = null
    private var optimisticLiked: Boolean? = null

    /** When a button last took a tap, so it cannot count toward leaving. */
    private var lastButtonTapMs: Long = 0L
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
    // The line change itself, as on the floating card: the last
    // sung line painted, so a natural step rolls the window up
    // into place, and a timer that wakes the window at the next
    // line's own timestamp instead of the tick's next landing
    // (half a second late off the karaoke pace).
    private var lyricLineAnimator: ValueAnimator? = null
    private var lastSungMediaId: String? = null
    private var lastSungIndex = -1
    private var lyricBoundaryKey: String? = null
    private val lyricBoundary = Runnable {
        lyricBoundaryKey = null
        if (!isFinishing && !isDestroyed) updateLyricWindow()
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        // The listener runs on whichever thread published the snapshot —
        // the playback service's, not the main thread — and refresh()
        // touches views. Post it, or the screen can die on the first
        // track change instead of following it.
        handler.post { if (!isFinishing && !isDestroyed) refresh() }
    }

    // Unlocking ends ambient: it is a lock-screen surface, and the
    // listener who just unlocked means to use the phone, not land in
    // a dim player over their home screen. Turning ambient off while
    // it is up ends it the same way. Both close cleanly: the ambient
    // task is removed outright, revealing whatever was in front
    // before the phone locked.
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
                // A style edit in Settings lands on the screen
                // already up: re-read it and redraw in place.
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
            // The karaoke sweep wants a frame's pace; everything
            // else on this screen changes by the second.
            handler.postDelayed(this, if (karaokeActive) KARAOKE_TICK_MS else TICK_MS)
        }
    }

    /**
     * Double tap returns to the keyguard; a single tap is nothing.
     * Buttons consume their own touches before this ever sees them,
     * so transport taps cannot double as an exit.
     */
    private val doubleTapDetector by lazy {
        GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(event: MotionEvent): Boolean = true

                override fun onDoubleTap(event: MotionEvent): Boolean {
                    // A button tap is never half of the way out: two
                    // quick skips must skip twice, not leave.
                    if (SystemClock.elapsedRealtime() - lastButtonTapMs <
                        DOUBLE_TAP_BUTTON_GUARD_MS
                    ) {
                        return false
                    }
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
        // Dimmer than the room, brighter than invisible. A window
        // attribute, not the system setting: leaving restores whatever
        // the listener had. Full-bleed artwork wants more light than
        // the old glyphs-on-black screen did, and 4% read as the screen
        // not having opened at all.
        window.attributes = window.attributes.apply { screenBrightness = BRIGHTNESS }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Over the lock screen, and waking the panel when opened from a
        // widget tap on a sleeping phone. The manifest carries
        // showWhenLocked; these are the same ask made at runtime, which
        // some OEM lock screens honour where the attribute alone does
        // not. No keyguard dismissal: leaving returns to the lock.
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
        connectController()
        refresh()
        refreshNotifications()
    }

    /**
     * Every touch is offered to the double-tap detector here, and
     * nothing in the layout intercepts or consumes touches on its
     * way to a button: the frame and column listeners this replaced
     * sat over the whole screen returning true, one OEM dispatch
     * quirk away from eating the buttons' own taps. Buttons mark
     * their taps (see [noteButtonTap]) so the detector can tell a
     * double skip from a double tap on empty screen.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        doubleTapDetector.onTouchEvent(event)
        return super.dispatchTouchEvent(event)
    }

    private fun noteButtonTap() {
        lastButtonTapMs = SystemClock.elapsedRealtime()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (!isFinishing && !isDestroyed) refresh()
    }

    override fun onResume() {
        super.onResume()
        // Up and resumed: the alert that launched this screen has
        // done its job, and no second one should stack behind it.
        AmbientFullScreen.isShowing = true
        AmbientFullScreen.cancel(this)
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        // Back on screen is a fresh ask for a track whose lookup
        // missed: the player or a neighbour prefetch may have found
        // the words since, and the shared cache then answers at once.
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

    /**
     * The manifest carries the full configChanges set (uiMode,
     * density, font scale, locale and friends), so a dark-mode
     * flip, a fold, or a font-size change while ambient is up
     * neither recreates the screen nor drops it back to the lock
     * screen. The layout is programmatic and the clock re-reads
     * its format every tick; a refresh is all a change needs.
     */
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
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Leaves without a trace: the alert is cancelled and the whole
     * ambient task removed, so neither the keyguard nor an unlock
     * reveals a stacked player, and the listener is never thrown at
     * the app's home screen by a finish() landing on MainActivity.
     * The manifest gives ambient its own empty task affinity, which
     * is what makes removing the task remove only ambient.
     */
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
        // The scrim that makes white type read over any sleeve: heavier
        // where the clock and the player sit, lighter through the
        // middle where the artwork and the lyric are.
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
        // The lyric window owns the centre of the screen: fixed
        // slots, the line being sung always in the middle one, lit
        // and larger, its neighbours dimming with distance. Fixed
        // slot heights are what keep the highlight centred — a line
        // wrapping to two rows grows inside its own slot instead of
        // pushing the window around. How many slots there are is the
        // listener's line count; applyStyle rebuilds them.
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

        // One row, in the player's own order: translate and
        // favourite grouped on the left, previous, play-pause and
        // next centred, shuffle, repeat and the romanization globe
        // grouped on the right. The weighted spaces keep the
        // transport centred whatever side buttons the listener has
        // hidden. Sizes come off the screen width: eight fixed
        // buttons at the shipped sizes summed wider than a narrow
        // phone inside the column padding, so the row laid out past
        // its bounds and the end buttons were clipped where they
        // could ripple but never take a whole tap.
        val widthDp = resources.displayMetrics.widthPixels /
            resources.displayMetrics.density
        val sideDp = ((widthDp - 56f) / 9.2f).coerceIn(32f, 44f)
        val skipDp = sideDp * 1.18f
        val toggleDp = sideDp * 1.45f
        translate = lyricModeButton(
            R.drawable.ic_widget_translate, sideDp, AmbientLyricMode.TRANSLATED,
        )
        like = transportButton(
            R.drawable.ic_widget_star, R.string.like, AmbientTransport.LIKE, sideDp,
        )
        shuffle = transportButton(
            R.drawable.ic_widget_shuffle, R.string.shuffle_off,
            AmbientTransport.SHUFFLE, sideDp,
        )
        repeat = transportButton(
            R.drawable.ic_widget_repeat, R.string.repeat_off,
            AmbientTransport.REPEAT, sideDp,
        )
        toggle = transportButton(
            R.drawable.ic_widget_play, R.string.widget_play,
            AmbientTransport.TOGGLE, toggleDp,
        )
        globe = lyricModeButton(
            R.drawable.ic_widget_globe, sideDp, AmbientLyricMode.ROMANIZED,
        )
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
            addView(
                transportButton(
                    R.drawable.ic_widget_previous, R.string.widget_previous,
                    AmbientTransport.PREVIOUS, skipDp,
                ),
            )
            addView(toggle)
            addView(
                transportButton(
                    R.drawable.ic_widget_next, R.string.widget_next,
                    AmbientTransport.NEXT, skipDp,
                ),
            )
            addView(Space(this@AmbientActivity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(shuffle)
            addView(repeat)
            addView(globe)
        }

        // Other apps' notification icons, at the very foot of the lock
        // screen where a lock screen keeps them. Empty without the
        // optional access; see AmbientNotifications.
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
            setOnClickListener { noteButtonTap(); closeCleanly() }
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
            // Double tap leaves, single tap does nothing, fed from
            // dispatchTouchEvent: no listener sits over the buttons.
        }
    }

    private fun timeLabel(gravity: Int): TextView = TextView(this).apply {
        setTextColor(0xB3FFFFFF.toInt())
        textSize = 12f
        this.gravity = gravity
        includeFontPadding = false
    }

    private fun dp(value: Float): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun transportButton(
        icon: Int,
        description: Int,
        action: AmbientTransport,
        sizeDp: Float,
    ): ImageButton = ImageButton(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        setImageResource(icon)
        setBackgroundResource(R.drawable.widget_transport_button)
        contentDescription = getString(description)
        val pad = dp(sizeDp / 4f)
        setPadding(pad, pad, pad, pad)
        isClickable = true
        isFocusable = true
        setOnClickListener {
            noteButtonTap()
            executeTransport(action)
        }
    }

    private fun lyricModeButton(
        icon: Int,
        sizeDp: Float,
        mode: AmbientLyricMode,
    ): ImageButton = ImageButton(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        setImageResource(icon)
        setBackgroundResource(R.drawable.widget_transport_button)
        val pad = dp(sizeDp / 4f)
        setPadding(pad, pad, pad, pad)
        isClickable = true
        isFocusable = true
        setOnClickListener {
            noteButtonTap()
            toggleLyricMode(mode)
        }
    }

    // ---- transport ----

    /**
     * Binds the session for this screen's lifetime and runs whatever
     * was tapped while it connected. A session that never comes up
     * hands the queued taps to the widget PendingIntents instead, so
     * a tap is answered by one path or the other, never neither.
     */
    private fun connectController() {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                if (isFinishing || isDestroyed) return@addListener
                val connected = runCatching { future.get() }.getOrNull()
                if (connected == null) {
                    controllerFailed = true
                    val queued = pendingTransport.toList()
                    pendingTransport.clear()
                    queued.forEach(::sendFallback)
                } else {
                    controller = connected
                    connected.addListener(object : Player.Listener {
                        override fun onPlayWhenReadyChanged(
                            playWhenReady: Boolean,
                            reason: Int,
                        ) {
                            handler.post {
                                if (!isFinishing && !isDestroyed) refresh()
                            }
                        }

                        override fun onRepeatModeChanged(repeatMode: Int) {
                            handler.post {
                                if (!isFinishing && !isDestroyed) refresh()
                            }
                        }

                        override fun onMediaItemTransition(
                            mediaItem: androidx.media3.common.MediaItem?,
                            reason: Int,
                        ) {
                            handler.post {
                                if (!isFinishing && !isDestroyed) refresh()
                            }
                        }
                    })
                    val queued = pendingTransport.toList()
                    pendingTransport.clear()
                    queued.forEach { runTransport(connected, it) }
                    refresh()
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    /**
     * One transport tap: the glyph answers in this frame, then the
     * command runs on the bound session (or queues for it). Shuffle
     * and favourite are the session commands the notification sends;
     * repeat cycles off, all, one and persists, the player's own
     * button exactly.
     */
    private fun executeTransport(action: AmbientTransport) {
        if (!snapshot.hasTrack) return
        optimisticMediaId = snapshot.mediaId
        optimisticAtMs = SystemClock.elapsedRealtime()
        when (action) {
            AmbientTransport.TOGGLE ->
                optimisticPlaying = !(optimisticPlaying ?: snapshot.isPlaying)
            AmbientTransport.SHUFFLE ->
                optimisticShuffle = !(optimisticShuffle ?: snapshot.shuffleEnabled)
            AmbientTransport.LIKE ->
                optimisticLiked = !(optimisticLiked ?: snapshot.isLiked)
            AmbientTransport.REPEAT -> optimisticRepeat = nextRepeatMode(
                optimisticRepeat ?: controller?.repeatMode ?: snapshot.repeatMode,
            )
            AmbientTransport.PREVIOUS, AmbientTransport.NEXT -> Unit
        }
        applyTransportState()
        val connected = controller
        when {
            connected != null -> runTransport(connected, action)
            controllerFailed -> sendFallback(action)
            else -> pendingTransport += action
        }
    }

    private fun nextRepeatMode(current: Int): Int = when (current) {
        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
        else -> Player.REPEAT_MODE_OFF
    }

    private fun runTransport(player: MediaController, action: AmbientTransport) {
        runCatching {
            if (player.mediaItemCount == 0) return@runCatching
            when (action) {
                AmbientTransport.TOGGLE -> if (player.playWhenReady) {
                    player.pause()
                } else {
                    if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    player.play()
                }
                AmbientTransport.NEXT -> {
                    player.seekToNextMediaItem()
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                }
                AmbientTransport.PREVIOUS -> {
                    player.seekToPreviousMediaItem()
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                }
                AmbientTransport.LIKE -> player.sendCustomCommand(
                    SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY),
                    Bundle.EMPTY,
                )
                AmbientTransport.SHUFFLE -> player.sendCustomCommand(
                    SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY),
                    Bundle.EMPTY,
                )
                AmbientTransport.REPEAT -> {
                    val next = optimisticRepeat ?: nextRepeatMode(player.repeatMode)
                    AppSettings.setRepeatMode(next)
                    player.repeatMode = next
                }
            }
        }
    }

    /** The widget path, only where the session never connected. */
    private fun sendFallback(action: AmbientTransport) {
        val widgetAction = when (action) {
            AmbientTransport.TOGGLE -> MediaWidgetActions.ACTION_TOGGLE
            AmbientTransport.PREVIOUS -> MediaWidgetActions.ACTION_PREVIOUS
            AmbientTransport.NEXT -> MediaWidgetActions.ACTION_NEXT
            AmbientTransport.LIKE -> MediaWidgetActions.ACTION_LIKE
            AmbientTransport.SHUFFLE -> MediaWidgetActions.ACTION_SHUFFLE
            AmbientTransport.REPEAT -> {
                // No widget repeat exists; persisting the cycle is
                // still the listener's answer, taken up when the
                // service next reads it.
                optimisticRepeat?.let { AppSettings.setRepeatMode(it) }
                return
            }
        }
        runCatching { MediaWidgetActions.pendingIntent(this, widgetAction).send() }
    }

    /**
     * The transport row as the listener last asked for it: the
     * snapshot, with a just-tapped state held over it until the
     * service publishes that state back or the hold expires.
     */
    private fun applyTransportState() {
        if (!::toggle.isInitialized) return
        val fresh = optimisticMediaId == snapshot.mediaId &&
            SystemClock.elapsedRealtime() - optimisticAtMs < OPTIMISTIC_HOLD_MS
        if (!fresh) {
            optimisticPlaying = null
            optimisticShuffle = null
            optimisticRepeat = null
            optimisticLiked = null
        } else {
            // Confirmed halves let go; unconfirmed ones keep holding.
            if (optimisticPlaying == snapshot.isPlaying) optimisticPlaying = null
            if (optimisticShuffle == snapshot.shuffleEnabled) optimisticShuffle = null
            if (optimisticRepeat == snapshot.repeatMode) optimisticRepeat = null
            if (optimisticLiked == snapshot.isLiked) optimisticLiked = null
        }
        val playing = optimisticPlaying ?: snapshot.isPlaying
        toggle.setImageResource(MediaWidgetSnapshot.toggleIconRes(playing))
        toggle.contentDescription = getString(
            MediaWidgetSnapshot.toggleLabelRes(playing),
        )
        like.visibility = when {
            !style.showFavoriteButton -> View.GONE
            snapshot.canLike -> View.VISIBLE
            else -> View.INVISIBLE
        }
        val liked = optimisticLiked ?: snapshot.isLiked
        like.setImageResource(
            if (liked) R.drawable.ic_widget_star_filled else R.drawable.ic_widget_star,
        )
        like.contentDescription = getString(
            if (liked) R.string.remove_from_liked else R.string.like,
        )
        val shuffleOn = optimisticShuffle ?: snapshot.shuffleEnabled
        shuffle.setBackgroundResource(
            if (shuffleOn) R.drawable.widget_toggle_on
            else R.drawable.widget_transport_button,
        )
        shuffle.contentDescription = getString(
            if (shuffleOn) R.string.shuffle_on else R.string.shuffle_off,
        )
        val repeatMode = optimisticRepeat ?: snapshot.repeatMode
        repeat.setImageResource(
            if (repeatMode == Player.REPEAT_MODE_ONE) {
                R.drawable.ic_widget_repeat_one
            } else {
                R.drawable.ic_widget_repeat
            },
        )
        repeat.setBackgroundResource(
            if (repeatMode != Player.REPEAT_MODE_OFF) {
                R.drawable.widget_toggle_on
            } else {
                R.drawable.widget_transport_button
            },
        )
        repeat.contentDescription = getString(
            when (repeatMode) {
                Player.REPEAT_MODE_ALL -> R.string.repeat_all
                Player.REPEAT_MODE_ONE -> R.string.repeat_one
                else -> R.string.repeat_off
            },
        )
    }

    // ---- state ----

    private fun refresh() {
        if (!::title.isInitialized) return
        snapshot = MediaWidgetSnapshot.load(this)
        // Transport follows the live snapshot at once; the drawn
        // track (artwork, title, artist, lyrics, progress) moves
        // only as one piece.
        applyTransportState()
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

    /**
     * Holds the incoming track back while its artwork and lyrics are
     * fetched — from the caches first. The cover request names the
     * player's own memory-cache slot, the one neighbour prefetch
     * warms while the previous track plays, and asking
     * [ArtworkPrefetch] for it here covers a skip the prefetch had
     * not reached. The lyrics come from the shared repository, whose
     * cache neighbour prefetch also warms, so a prefetched skip
     * usually swaps in the same frame it is asked for.
     */
    private fun startPendingTrack(incoming: MediaWidgetSnapshot) {
        pendingMediaId = incoming.mediaId
        pendingSinceMs = SystemClock.elapsedRealtime()
        pendingArtwork = null
        val url = incoming.artworkUrl?.takeIf { it.isNotBlank() }
        pendingArtworkSettled = url == null
        val id = incoming.mediaId
        // A shared-cache hit settles here, in this frame, before the
        // swap is even considered: no coroutine round trip stands
        // between a prefetched track and its words.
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

    /**
     * The one moment the drawn track changes: artwork, title, artist
     * and lyrics land in the same frame. Waits for the cover and the
     * lyrics to settle, but never longer than [SWAP_TIMEOUT_MS] — a
     * slow fetch then joins the already-swapped words when it lands
     * instead of pinning the previous song on screen.
     */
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
            // Timed out with the cover still loading: the old cover
            // stays as the backdrop until the new one lands, rather
            // than flashing black under the new title.
        }
        applyDisplayedText()
        lyricWindowKey = null
        updateLyricWindow()
        ensureModeLines()
    }

    /**
     * The incoming cover at the player's rung. A memory-cache hit —
     * the prefetched neighbour — settles synchronously, so the swap
     * needs no frame of waiting at all. Ambient is one of the three
     * surfaces allowed the sharp treatment (with the poster and the
     * lyric video): the full rung, and an unsharp pass when the
     * source itself is smaller than the screen.
     */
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

    /**
     * The shared cache's settled answer for this track, taken
     * synchronously where a neighbour prefetch, the player or the
     * island already found the words. True where timed lines are in
     * hand for the track, from here or from before.
     */
    private fun primeCachedLyrics(forSnapshot: MediaWidgetSnapshot): Boolean {
        val id = forSnapshot.mediaId ?: return false
        if (!AppSettings.syncedLyrics.value) return false
        linesByTrack[id]?.let { return it.any { line -> line.timeMs > 0L } }
        val cached = LyricsRepository.cached(
            videoId = id,
            sources = AppSettings.lyricsSources.value,
            order = AppSettings.lyricsSourceOrder.value,
            prioritizeSyllableSync = AppSettings.prioritizeSyllableSync.value,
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

    /**
     * The drawn (or incoming) track's synced lines, asked exactly
     * as the player asks: the file's own embedded words first, then
     * the shared repository with the whole song — title, artist,
     * album, and the catalogue length until the player reports its
     * own, so the race starts at the track change rather than
     * whenever a duration lands. Asking with less was a different
     * question: no album matched a recording by title alone, no
     * file meant local tracks waited on the network for words they
     * already carried, and a zero duration was never asked at all.
     *
     * A miss is not settled for the screen's lifetime. It is kept
     * against the length it was asked under and re-asked when that
     * length changes, when the screen returns, or when a lyric
     * button is tapped — and every refresh first re-reads the
     * shared cache, so words the player lands meanwhile join in the
     * frame they are noticed.
     */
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
            // Only timing displaces the file's own plain words, the
            // player's rule; plain words alone stand in but stay
            // re-askable, so a timed answer can still land.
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

    /**
     * Draws the listener's [style] onto the screen already built:
     * clock and date shown or not, at their sizes; the lyric window
     * rebuilt at its line count, face and size; artwork full or
     * blurred; side buttons shown or hidden; text and accent colours
     * through the type, the sweep and the progress bar. Called once
     * after the layout and again on every settings edit, so nothing
     * here may assume a fresh screen.
     */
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

    /**
     * The lyric slots at the style's line count, face and size. The
     * centre slot is the sung line: larger, medium weight, full
     * colour (or the karaoke sweep's canvas). Neighbours step down
     * in size and alpha with distance, the way the five-line window
     * always read, whatever count the listener chose.
     */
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
        // Each slot is its own column so the centre one can carry the
        // small translated or romanized line under the sung line,
        // the way the player hangs it under the original. The small
        // line starts hidden and its room unreserved; showing it
        // grows the centre slot by exactly that room (see
        // setSubLyric), and the window's spacers absorb the growth.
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

    /**
     * The chosen lyric face at [weight]: the imported TTF/OTF when
     * that is the choice, a built-in or system family otherwise, the
     * platform sans where a file has gone missing. The same shared
     * store and faces the player's font picker offers.
     */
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

    /**
     * The cover on screen, full or blurred as the style asks. The
     * blur is precomputed once per cover and blur setting — a small
     * copy stretched back over the screen — rather than a
     * full-screen RenderEffect the compositor re-ran over every
     * karaoke frame for a picture that never changes. The sharp
     * bitmap is kept either way, so switching back costs no refetch.
     */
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

    /**
     * The displayed track's original lines. These are what the
     * window always draws, whatever the lyric buttons say — the
     * translation or romanization is a second, smaller line under
     * the sung one, never a replacement for the words themselves,
     * exactly as the player keeps the original and hangs the
     * conversion underneath.
     */
    private fun originalLines(): List<LyricLine>? =
        displayedMediaId?.let { linesByTrack[it] }

    /**
     * The converted lines for the chosen mode, index-aligned with
     * [originalLines] by the conversion engine, or null while the
     * conversion is still loading, has failed, or no mode is lit —
     * in every one of those cases the original simply stands alone.
     */
    private fun subLines(): List<LyricLine>? {
        val id = displayedMediaId ?: return null
        return when (lyricMode) {
            AmbientLyricMode.ORIGINAL -> null
            AmbientLyricMode.ROMANIZED -> romanizedByTrack[id]
            AmbientLyricMode.TRANSLATED -> translatedByTrack[id]
        }
    }

    /**
     * Fills the slots around the line being sung. The sung line is
     * always the centre slot — before the first line the first line
     * sits there lit, and past the last line the last one does — so
     * the eye never has to hunt for the highlight. Without synced
     * lines the snapshot's own current line takes the centre alone.
     *
     * Where the centre line carries word timing and karaoke is on,
     * it lights word by word as it is sung ([karaokeText]), and the
     * small line under it sweeps in proportion — the converted line
     * carries the original as its timing source, so its revealed
     * character count is the original's sweep projected onto the
     * conversion's own length. A provider that only timed the line
     * leaves the plain window, the sung line and its small line lit
     * whole, which is the fallback rather than a lesser mode the
     * listener has to ask for.
     */
    private fun updateLyricWindow() {
        if (!::lyricViews.isInitialized || lyricViews.isEmpty()) return
        val centre = lyricViews.size / 2
        val now = SystemClock.elapsedRealtime()
        // Blank lines are gaps, not slots; the original index rides
        // along so the converted line under the sung one is looked
        // up in the unfiltered list it was aligned against.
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
            // No synced lines, nothing to convert against: the
            // snapshot's line stands alone, with no small line.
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
        // A converted line the service handed back unchanged gets
        // no second copy of itself in small type, the player's own
        // rule for its sub-lines.
        val sub = subLines()
            ?.getOrNull(lines[current].index)
            ?.takeIf { it.text.isNotBlank() && it.text.differsFrom(sung.text) }
        val sweep = style.karaoke &&
            (sung.isWordSynced || sung.timingSource?.isWordSynced == true)
        karaokeActive = sweep && snapshot.isPlaying
        // The sweep moves every tick, so its key carries how far
        // through the line the singing has got, bucketed to the
        // character it has reached; the plain window keys on the
        // line alone and redraws only when the line changes. The
        // small line's own revealed count rides in the key too, so
        // its proportional sweep redraws on the same ticks.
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
            // How long this line has before the next one, so a
            // fast passage settles faster instead of trailing
            // into the line after it.
            val nextGapMs = lines.getOrNull(current + 1)?.value?.timeMs
                ?.minus(lineAtMs)
            animateLyricLineChange(nextGapMs)
        }
    }

    /**
     * Wakes the lyric window at the next line's own timestamp.
     * The tick alone quantises a line change to its interval,
     * half a second off the karaoke pace, so the words landed
     * late against the player. The tick stays the fallback for
     * seeks and pauses; this only asks sooner, at the exact
     * boundary, never before it.
     */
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
        // The wake is the next line's activation on the word clock,
        // dense cap included, not its stamp.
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

    /**
     * The line change as one continuous roll, precise rather than
     * approximate. The old block roll shifted the whole window by
     * a fixed 26dp, but the slots are not one pitch apart — the
     * centre slot is taller than its neighbours — so every line
     * jumped to a new row and then slid as a rigid block, centre
     * fading from an arbitrary 0.4. Here each slot starts exactly
     * where its line was drawn in the previous frame: the slot
     * above the centre starts at the centre's own position, the
     * centre starts where the incoming line sat below it, and so
     * on up the window, measured from the laid-out slot geometry
     * rather than a guessed shift. Scale and alpha start from the
     * size and strength the line already had in its old slot, so
     * the incoming line grows from neighbour size to sung size
     * instead of swapping sizes in one frame, and the outgoing
     * line shrinks back the same way. The entering line at the
     * foot starts one pitch below its slot, transparent.
     *
     * All of it rides the player's own lyric curve
     * (CubicBezier 0.41, 0, 0.12, 0.99 over a 400ms settle), so
     * ambient hands a line over with the same movement as the
     * player, and rows fan out from the centre by a short stagger
     * the way the player's rows do — spacing opens as the window
     * leaves and closes as it arrives, instead of a rigid block.
     * A short gap to the next line shortens the settle, so fast
     * lines never trail into their successor; and a step that
     * lands mid-roll captures the rows where they actually are,
     * translation, scale and alpha, and rolls on from there with
     * no snap back. Layout never moves, only transforms, and the
     * resting rows are exactly as they were once it lands. The
     * new line is already painted at its own timestamp; the roll
     * starts from that frame and never holds the words back.
     */
    private fun animateLyricLineChange(nextGapMs: Long?) {
        if (!::lyricWindow.isInitialized || lyricViews.isEmpty()) return
        val containers = (0 until lyricWindow.childCount)
            .map { lyricWindow.getChildAt(it) }
        if (containers.size != lyricViews.size) return
        val centre = lyricViews.size / 2

        // Each slot's text centre, from the real layout when it
        // has run, from the slot heights when it has not.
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

        // Where every row actually is right now, captured before
        // the previous roll is stopped — stopping it must not
        // snap the rows to rest on the way into the next roll.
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
            // The line now in this slot sat one slot below it a
            // frame ago; the foot slot's line is entering.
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
                    // A single slot: the new line rises into it
                    // from just below, not a full slot away.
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
        // Alpha and scale live on the slot containers now; the
        // centre text and its small line ride inside theirs.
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
        // The player's lyric curve, so the handover reads as the
        // same movement on both screens.
        val easing = PathInterpolator(0.41f, 0f, 0.12f, 0.99f)
        lyricLineAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = totalMs
            // Time itself runs straight; each row applies the
            // curve to its own staggered share of it.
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

    /**
     * The small line under the sung one: shown only while a
     * conversion for the sung line is in hand, swept in proportion
     * where the original carries word timing and lit whole where
     * it does not. Showing or hiding it grows or shrinks the centre
     * slot by exactly its room and tucks the sung line down against
     * it, so the pair reads as one line in two scripts rather than
     * two rows with a gap pooled between them.
     */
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

    /**
     * A line mid-sweep — the sung line, or the small converted line
     * under it at its proportional count: the words already sung in the
     * accent colour at full strength, the words still to come in
     * the text colour held back, and the character being sung right
     * now between the two, so the light travels through the line
     * instead of jumping word to word. [revealed] is how many of
     * the line's characters have been sung, from the provider's own
     * word and syllable timing.
     */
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

    /**
     * One of the two lyric buttons tapped: translate or the
     * romanization globe. Each toggles its own small line the way
     * the player's buttons do — on lights it and puts the other
     * out, since one small line hangs under the sung line at a
     * time; tapping the lit one takes the small line away and
     * leaves the original words standing alone.
     */
    private fun toggleLyricMode(mode: AmbientLyricMode) {
        lyricMode = if (lyricMode == mode) AmbientLyricMode.ORIGINAL else mode
        AmbientPreferences.setLyricMode(this, lyricMode)
        // A fresh tap is a fresh ask: a conversion that failed
        // before (a dead network on the lock screen) may succeed now.
        modeAttempted.removeAll { it.endsWith("|$displayedMediaId") }
        lyricWindowKey = null
        updateLyricWindow()
        ensureModeLines()
        updateLyricButtons()
    }

    /**
     * Romanized or translated lines for the displayed track, from
     * the same engine and caches the player uses — romaji, pinyin
     * and hangul romanization are the romanizer's own work, and the
     * translation target is the listener's chosen language. A lyric
     * already in Latin script, one already in the target language,
     * or a failed fetch leaves the original words standing alone
     * and puts the button out, rather than leaving it lit over a
     * small line that never arrives or lighting the other button
     * unasked. The chosen mode is kept across tracks, so the next
     * song's lines are prepared the same way without another tap.
     */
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
            // No synced lines to convert; the snapshot line stands.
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
                // Unconvertible here: the original words stand
                // alone, with neither button lit.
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

    /**
     * The notification icons at the foot of the screen: each live
     * notification's app icon in a frosted circle, the way a lock
     * screen stacks them. No access, no notifications, or an app that
     * has since gone — the row is just shorter, never an error.
     */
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
        // Progress belongs to the drawn track, so it swaps with the
        // title and cover instead of jumping ahead of them.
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
        // Paused long enough: let the phone sleep. The flag is dropped
        // rather than finishing, so a resume from a headset or the
        // notification finds this screen still here when the listener
        // wakes the phone — and refresh() takes the flag back on play.
        if (!snapshot.isPlaying && pausedSinceMs > 0L && now - pausedSinceMs > PAUSED_TIMEOUT_MS) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private companion object {
        /**
         * Window brightness while ambient is up. Full-bleed artwork at
         * the old 4% was a black screen; a fifth is a dim lock screen
         * that still reads as ambient beside a bed.
         */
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

        /**
         * Longest a track change waits for its artwork and lyrics to
         * land together before the words swap anyway.
         */
        const val SWAP_TIMEOUT_MS = 1_400L

        /** Tracks whose lines are kept while ambient is up. */
        const val MAX_CACHED_TRACKS = 6

        /** A button tap this recent is never half of a double tap out. */
        const val DOUBLE_TAP_BUTTON_GUARD_MS = 450L

        /** How long a tapped transport state holds over the snapshot. */
        const val OPTIMISTIC_HOLD_MS = 3_000L
    }
}

/** Whether a converted line says anything the original did not already say. */
private fun String.differsFrom(original: String): Boolean =
    trim().lowercase(Locale.ROOT) != original.trim().lowercase(Locale.ROOT)
