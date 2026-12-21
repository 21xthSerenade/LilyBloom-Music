package com.lilybloom.music.floating

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Spannable
import android.text.SpannableString
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.AppIcon
import com.lilybloom.music.AppLocale
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricsRepository
import com.lilybloom.music.data.lyrics.LyricsTranslation
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.data.model.artworkAt
import com.lilybloom.music.data.model.durationMillis
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.ThemeMode
import com.lilybloom.music.lockscreen.AmbientLyricMode
import com.lilybloom.music.lockscreen.AmbientPreferences
import com.lilybloom.music.playback.PlaybackService
import com.lilybloom.music.playback.StableSessionPlayer
import com.lilybloom.music.playback.toSong
import com.lilybloom.music.ui.fonts.ImportedFonts
import com.lilybloom.music.ui.fonts.globalTypeface
import com.lilybloom.music.widget.MediaWidgetSnapshot
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * LilyBloom's floating lyrics: a round bubble wearing the listener's
 * chosen app icon, and the player popup it opens, drawn in plain
 * application overlay windows over whatever app is in front.
 *
 * The bubble drags anywhere and remembers where it was left, snapping
 * to the nearer edge on release the way chat heads rest. Dragging it
 * onto the dismiss target at the foot of the screen switches floating
 * lyrics off completely; Settings, the player menu, the Dynamic
 * Island card and the widget button all switch it back on through
 * [FloatingLyricsController]. A tap opens the popup and the bubble
 * travels to sit attached on the popup's top-left corner, outside
 * the card, the way Musixmatch rests its icon there; while the popup
 * is open the two move as one and a tap on the bubble folds the card
 * back into it. The popup holds artwork, title and artist with
 * previous, play or pause and next at the far right, a seek bar
 * under the header, and the karaoke window with the translated or
 * romanized line swept underneath the original. A small card shows
 * three lines; a taller card shows as many more as its height
 * holds, with no fixed cap, the sung line resting above the
 * middle of the window (about two rows up on a tall card, so
 * more of what is coming than of what has passed) and the lines
 * before and after it blurred. The cross at the bottom-left
 * closes the popup only and leaves the bubble
 * resting on the corner to reopen it; switching floating lyrics
 * off completely stays with the drag-to-dismiss target and the
 * settings and entry points. Translate, Romanization, Settings
 * and the resize handle share one aligned row at the bottom-right
 * corner. Settings opens inside the same popup, back at the
 * top-left.
 *
 * Everything musical is the app's own machinery, shared rather than
 * copied: the media session for transport and position, and for
 * the words the player's own lookup exactly, embedded file first
 * and then [LyricsRepository] asked with the same track, album,
 * duration, sources, order and syllable preference, so the shared
 * repository cache hands both surfaces the one answer instead of
 * each racing its own, and [LyricsTranslation] for the
 * conversion, the ambient player's persisted lyric mode so the
 * buttons agree everywhere, the global lyric font, the theme and
 * liquid glass appearance settings, and the chosen app language.
 * Nothing here touches the island, ambient, the widgets, the poster
 * studio or playback itself, and no part of the app waits on the
 * draw-over-other-apps permission this needs.
 */
internal class FloatingLyricsEngine(appContext: Context) {

    // Strings resolve in the chosen app language even though the
    // overlay outlives any one activity.
    private val context: Context = AppLocale.wrap(appContext.applicationContext)
    private val windowManager: WindowManager =
        context.getSystemService(WindowManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private var controller: MediaController? = null
    private var controllerFuture:
        com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    // Windows. Each is added only while it should be on screen.
    private var bubbleRoot: FrameLayout? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleAdded = false
    private var bubbleIcon: ImageView? = null

    private var popupRoot: FrameLayout? = null
    private var popupParams: WindowManager.LayoutParams? = null
    private var popupAdded = false
    // The popup's target state: true while opening or open, false
    // while closing or closed. [popupClosing] tells a collapse still
    // in flight apart from a card already gone, so a tap mid-collapse
    // reopens instead of being read as another close.
    private var popupOpen = false
    private var popupClosing = false
    // Bumped on every open and close. An animator end action only
    // acts when its generation is still current, so a collapse that
    // was reversed can never remove the reopened window.
    private var popupTransition = 0
    private var popupResizing = false
    // A style, font or artwork change that landed while a collapse
    // was in flight. It is applied on the next open, before the card
    // is seen or, on a mid-collapse reopen, in one repaint, instead
    // of relayouting the fading card.
    private var popupStyleDirty = false
    // The one transition animator: the card's alpha and scale and
    // the bubble's travel to or from the popup corner all ride this
    // single clock, so the two windows can never start a frame
    // apart or ease on different curves and read as a jitter.
    private var popupAnimator: ValueAnimator? = null
    private var settingsOpen = false

    private var dismissRoot: FrameLayout? = null
    private var dismissParams: WindowManager.LayoutParams? = null
    private var dismissAdded = false
    private var dismissHot = false

    // Popup views, rebuilt when the look changes.
    private var backgroundArt: ImageView? = null
    private var coverView: ImageView? = null
    private var titleView: TextView? = null
    private var artistView: TextView? = null
    private var previousButton: ImageButton? = null
    private var playPauseButton: ImageButton? = null
    private var nextButton: ImageButton? = null
    private var seekView: FloatingSeekView? = null
    private var elapsedView: TextView? = null
    private var remainingView: TextView? = null
    private var lyricContainer: LinearLayout? = null
    private var lyricView: TextView? = null
    private var subLyricView: TextView? = null
    // The context lines, pooled on both sides of the sung line and
    // grown on demand as a taller card earns more rows: there is no
    // fixed pool size and so no line cap. Previous views are kept
    // in display order, farthest first, so the nearest line is the
    // last of them, directly above the sung line.
    private val previousLyricViews = mutableListOf<TextView>()
    private val nextLyricViews = mutableListOf<TextView>()
    private var closeButton: ImageButton? = null
    private var translateButton: ImageButton? = null
    private var romanizeButton: ImageButton? = null
    private var settingsButton: ImageButton? = null
    private var settingsBackButton: ImageButton? = null
    private var settingsTitleView: TextView? = null
    private var playerPanel: LinearLayout? = null
    private var settingsPanel: LinearLayout? = null
    private var popupContent: LinearLayout? = null
    private var settingsScroll: ScrollView? = null
    private var resizeHandle: FloatingResizeHandleView? = null

    // Playback and lyric state.
    private var song: Song? = null
    private var playing = false
    private var durationMs = 0L
    private var scrubbing = false
    private var scrubFraction = 0f
    private var artworkBitmap: Bitmap? = null
    private var artworkForMediaId: String? = null
    private var artworkDominant = Color.BLACK
    private var lyricMode: AmbientLyricMode = AmbientLyricMode.ORIGINAL
    private var modeLoading = false
    private var lyricRenderKey = ""
    private var lyricButtonsKey = ""
    private var lastLyricLineCount = 3
    // Manual lyric browsing: how many lines the window is shifted
    // from the sung line while a finger scrolls it. Zero at rest,
    // so the sung line stands in its resting row above centre; a
    // drag moves it, and a short idle after the finger lifts
    // animates it back to zero
    // and the window follows the sung line again.
    private var lyricScrollOffsetLines = 0f
    // A finger resting on the window, even before it drags, so
    // no line roll starts under it.
    private var lyricTouchDown = false
    private var lyricScrollAnimator: ValueAnimator? = null
    private val lyricScrollReturn = Runnable { animateLyricScrollHome() }
    // The line change itself: the last sung line painted, by ask
    // and index, so a natural step to the next line can roll the
    // window up into place while a seek, a track change, a fresh
    // lookup or a browsed window never does. The roll is centred
    // on the next line's own timestamp, not started by it: the
    // window eases up in anticipation and settles the short rest
    // of the way after the words swap, so the new line lands on
    // its timestamp already near its resting row and near full
    // strength instead of starting dim and displaced there and
    // arriving a quarter of a second later, which is what read
    // as late however exact the swap itself was. One frame clock
    // drives the whole motion from the boundary time, so a frame
    // that lands late joins the trajectory where it should
    // already be rather than restarting it.
    private var lastSungAskKey: String? = null
    private var lastSungIndex = -1
    private var lyricBoundaryKey: String? = null
    private var lyricBoundaryAskKey: String? = null
    private var lyricBoundaryNextIndex = -1
    private var lyricBoundaryUptimeMs = 0L
    private var lyricBoundaryPreMs = 0L
    private val lyricBoundary = Runnable {
        lyricBoundaryKey = null
        refresh()
    }
    private val lyricAnticipation = Runnable { startLyricRoll() }
    private var lyricRollPhase = LYRIC_ROLL_NONE
    private var lyricRollKey: String? = null
    private var lyricRollAskKey: String? = null
    private var lyricRollNextIndex = -1
    private var lyricRollBoundaryUptimeMs = 0L
    private var lyricRollPreMs = LYRIC_ROLL_PRE_MS
    private var lyricRollPreProgress = 0f
    private var lyricRollStartY = 0f
    private var lyricRollStartAlpha = 1f
    private var lyricRollPostStartAlpha = 1f
    private var lyricRollReturnStartUptimeMs = 0L
    private var lyricRollReturnFromY = 0f
    private var lyricRollReturnFromAlpha = 1f
    private var lyricRollFramePosted = false
    private val lyricRollFrame = Choreographer.FrameCallback {
        onLyricRollFrame()
    }
    // The last position sample and when it was taken, so the
    // boundary is computed from the playhead extrapolated to now
    // instead of from a sample already ageing while the refresh
    // paints. Re-anchored on every poll, and the boundary timer
    // re-armed from it, so a stall, a speed change or a sample
    // that was off is corrected within one poll instead of
    // standing until the line changes.
    private var lyricAnchorPositionMs = -1L
    private var lyricAnchorUptimeMs = 0L
    private var lyricAnchorMediaId: String? = null

    // The karaoke sweep's own frame clock. The poll only samples
    // the playhead every KARAOKE_POLL_MS, so a sweep painted from
    // the poll alone steps at 20fps in uneven handler-sized hops
    // and its render key quantised the lit fraction to a quarter
    // of a character on top of that: that pair is the jitter. The
    // sweep instead runs on Choreographer frames between samples,
    // interpolating the anchored playhead to each frame, while
    // the poll stays the authority that re-anchors it, swaps the
    // line on its timestamp and starts or stops the clock. Only
    // the sung line and its conversion are repainted per frame,
    // by moving spans inside the text already laid out, so no
    // frame relayouts the card or redraws a blurred context row.
    private var karaokeLine: LyricLine? = null
    private var karaokeSubLine: LyricLine? = null
    private var karaokePalette: FloatingPalette? = null
    // Where the sweep believes the song is, in sung time (the
    // playhead plus the lyric offset). It advances by the real
    // frame delta and is eased toward the anchored playhead, so
    // a sample that lands a few milliseconds off the trajectory
    // bends the sweep's pace instead of stepping it, and it never
    // runs backwards or past the anchored playhead: a stall or a
    // sample pulled back holds the light where it stands until
    // the song catches up, rather than un-singing a character.
    private var karaokeDisplayedSungAtMs = Double.NaN
    private var karaokeLastFrameNanos = 0L
    private var karaokeFramePosted = false
    private var karaokePaintedLine: LyricLine? = null
    private var karaokePaintedSubLine: LyricLine? = null
    private var karaokePaintedRevealed = -1f
    private var karaokePaintedSubRevealed = -1f
    private val karaokeFrame = Choreographer.FrameCallback { frameTimeNanos ->
        onKaraokeFrame(frameTimeNanos)
    }

    // Lyrics are kept by the whole ask, never by track alone: the
    // track and the settings that chose its answer, exactly the
    // player's lookup key. Keyed by track alone, a fetch made
    // under yesterday's source order (or with a stale duration,
    // below) stood for ever while the player, re-asking under the
    // new settings, showed different words for the same song,
    // which is how a Chinese track could be right in the player
    // and wrong here. Conversions key off the same ask plus the
    // target language, so a conversion of superseded words can
    // never be served under the words that replaced them.
    private val linesByAsk = boundedCache<List<LyricLine>>()
    private val translatedByAsk = boundedCache<List<LyricLine>>()
    private val romanizedByAsk = boundedCache<List<LyricLine>>()
    private val lyricsInFlight = mutableSetOf<String>()
    // Asks that came back with nothing timed, and the duration
    // they were asked under. A miss is not an answer worth
    // keeping the way a hit is: the repository does not cache
    // misses, so re-asking is how this surface lands on the hit
    // the player found after it (its duration landing late, say).
    // The duration is kept so the re-ask waits for something to
    // have changed, a new duration or the popup reopening, rather
    // than racing the sources again on every poll.
    private val lyricsMissedUnder = mutableMapOf<String, Long>()
    private val modeAttempted = mutableSetOf<String>()
    private var lyricsJob: Job? = null
    private var modeJob: Job? = null
    private var artworkJob: Job? = null

    private var snapAnimator: ValueAnimator? = null
    private var destroyed = false

    private val poll = object : Runnable {
        override fun run() {
            refresh()
            val interval = when {
                popupOpen && playing -> KARAOKE_POLL_MS
                popupOpen -> POPUP_POLL_MS
                else -> IDLE_POLL_MS
            }
            handler.postDelayed(this, interval)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh()
        }
    }

    fun start() {
        FloatingLyricsPreferences.style(context)
        lyricMode = AmbientPreferences.lyricMode(context)
        connectController()
        buildBubble()
        buildPopup()
        buildDismissTarget()
        scope.launch {
            FloatingLyricsPreferences.style.collect { applyStyle() }
        }
        scope.launch { AppSettings.themeMode.collect { applyStyle() } }
        scope.launch { AppSettings.liquidGlass.collect { applyStyle() } }
        scope.launch { ImportedFonts.selectedChoice.collect { applyFonts() } }
        scope.launch {
            AppSettings.translationLanguage.collect {
                // A new target language is a new conversion.
                translatedByAsk.clear()
                modeAttempted.removeAll { it.startsWith("TRANSLATED|") }
                ensureModeLines()
            }
        }
        // The lyric settings are part of the ask, so changing any
        // of them re-asks for the track already playing, the way
        // the player's effect is keyed on the same four values.
        // Without this the popup kept the answer the old settings
        // chose until the next track, while the player moved on.
        scope.launch {
            AppSettings.syncedLyrics.collect { onLyricsSettingsChanged() }
        }
        scope.launch {
            AppSettings.lyricsSources.collect { onLyricsSettingsChanged() }
        }
        scope.launch {
            AppSettings.lyricsSourceOrder.collect { onLyricsSettingsChanged() }
        }
        scope.launch {
            AppSettings.prioritizeSyllableSync.collect {
                onLyricsSettingsChanged()
            }
        }
        handler.post(poll)
        refresh()
    }

    fun destroy() {
        destroyed = true
        handler.removeCallbacks(poll)
        handler.removeCallbacks(lyricBoundary)
        stopKaraokeSweep()
        cancelLyricLineTransition()
        popupTransition++
        cancelPopupAnimator()
        resetLyricScroll()
        snapAnimator?.cancel()
        lyricsJob?.cancel()
        modeJob?.cancel()
        artworkJob?.cancel()
        scope.cancel()
        removeWindow(bubbleRoot, bubbleAdded, immediate = true)
        removeWindow(popupRoot, popupAdded, immediate = true)
        removeWindow(dismissRoot, dismissAdded, immediate = true)
        bubbleAdded = false
        popupAdded = false
        dismissAdded = false
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
    }

    private fun connectController() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val connected = runCatching { future.get() }.getOrNull()
                if (connected != null && !destroyed) {
                    controller = connected
                    connected.addListener(playerListener)
                    refresh()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    // ---- Windows ----------------------------------------------------------

    private fun overlayParams(width: Int, height: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // Hardware acceleration is asked for on the window
            // itself: an overlay added straight through the
            // window manager does not inherit the activity's, and
            // without it the fade redraws the whole card in
            // software on every frame, blurred rows and all,
            // which is frame judder no animator curve can hide.
            // With it the card's alpha is a render-node property
            // the compositor applies to the standing picture.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun addWindow(view: View?, params: WindowManager.LayoutParams?): Boolean {
        if (view == null || params == null) return false
        return runCatching { windowManager.addView(view, params) }.isSuccess
    }

    private fun removeWindow(
        view: View?,
        added: Boolean,
        immediate: Boolean = false,
    ) {
        if (view != null && added) {
            runCatching {
                if (immediate) {
                    windowManager.removeViewImmediate(view)
                } else {
                    windowManager.removeView(view)
                }
            }
        }
    }

    private fun updateWindow(view: View?, params: WindowManager.LayoutParams?, added: Boolean) {
        if (view != null && params != null && added) {
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun screenWidthPx(): Int = context.resources.displayMetrics.widthPixels

    private fun screenHeightPx(): Int = context.resources.displayMetrics.heightPixels

    private fun dp(value: Float): Int =
        (value * context.resources.displayMetrics.density).roundToInt()

    /** A window's height for placement; the popup may wrap its content. */
    private fun effectiveHeight(params: WindowManager.LayoutParams): Int = when {
        params.height > 0 -> params.height
        // A wrapped popup keeps its last measured height after the
        // window is removed, which places it more honestly than an
        // estimate when it reopens.
        (popupRoot?.height ?: 0) > 0 -> popupRoot!!.height
        else -> dp(430f)
    }

    private fun pxToDp(px: Int): Int =
        (px / context.resources.displayMetrics.density).roundToInt()

    /** Places a window by its centre fraction, kept wholly on screen. */
    private fun placeByCentre(
        params: WindowManager.LayoutParams,
        xFraction: Float,
        yFraction: Float,
    ) {
        val height = effectiveHeight(params)
        val maxX = (screenWidthPx() - params.width).coerceAtLeast(0)
        val maxY = (screenHeightPx() - height).coerceAtLeast(0)
        params.x = (xFraction * screenWidthPx() - params.width / 2f)
            .roundToInt().coerceIn(0, maxX)
        params.y = (yFraction * screenHeightPx() - height / 2f)
            .roundToInt().coerceIn(0, maxY)
    }

    private fun centreFraction(params: WindowManager.LayoutParams): Pair<Float, Float> =
        (params.x + params.width / 2f) / screenWidthPx().coerceAtLeast(1) to
            (params.y + effectiveHeight(params) / 2f) /
            screenHeightPx().coerceAtLeast(1)

    // ---- Bubble -----------------------------------------------------------

    private fun buildBubble() {
        val size = dp(BUBBLE_SIZE_DP)
        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            // The bubble wears the app icon the listener chose in the
            // icon picker, exactly as the launcher shows it.
            setImageResource(AppIcon.current(context).iconRes)
            clipToOutline = true
            outlineProvider = circleOutline()
            contentDescription = context.getString(R.string.floating_lyrics)
            layoutParams = FrameLayout.LayoutParams(dp(48f), dp(48f), Gravity.CENTER)
        }
        bubbleIcon = icon
        val root = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xE61C1E24.toInt())
                setStroke(dp(1f), 0x33FFFFFF)
            }
            elevation = dp(6f).toFloat()
            addView(icon)
        }
        bubbleRoot = root
        val params = overlayParams(size, size)
        val style = FloatingLyricsPreferences.style.value
        placeByCentre(params, style.bubbleXFraction, style.bubbleYFraction)
        bubbleParams = params
        attachBubbleTouch(root)
    }

    private fun circleOutline() = object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setOval(0, 0, view.width, view.height)
        }
    }

    private fun roundedOutline(radiusPx: Float) =
        object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
            }
        }

    private fun attachBubbleTouch(root: FrameLayout) {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var startPopupX = 0
        var startPopupY = 0
        var downAtMs = 0L
        var dragging = false
        var longPressed = false
        val longPress = Runnable {
            longPressed = true
            // The way out of touch-through lock without opening
            // anything: the bubble itself always stays touchable.
            if (FloatingLyricsPreferences.style.value.lockTouchThrough) {
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(lockTouchThrough = false)
                }
                root.animate().scaleX(1.12f).scaleY(1.12f).setDuration(120L)
                    .withEndAction {
                        root.animate().scaleX(1f).scaleY(1f).setDuration(160L).start()
                    }.start()
            }
        }
        root.setOnTouchListener { _, event ->
            val params = bubbleParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    // A popup transition in flight is deliberately
                    // left running under the finger: cancelling the
                    // bubble's travel here froze it mid-path, and
                    // the fold then restarted it, which read as a
                    // hitch. A tap reverses the one animator from
                    // wherever it has reached; a drag moves the
                    // card and the bubble's corner offset simply
                    // decays to rest on the corner.
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    startPopupX = popupParams?.x ?: params.x
                    startPopupY = popupParams?.y ?: params.y
                    downAtMs = SystemClock.elapsedRealtime()
                    dragging = false
                    longPressed = false
                    handler.postDelayed(longPress, LONG_PRESS_MS)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && abs(dx) + abs(dy) > touchSlop) {
                        dragging = true
                        handler.removeCallbacks(longPress)
                        // Attached to the open popup, the bubble is
                        // the card's handle, not a free chat head:
                        // no dismiss target, no edge snap, the two
                        // move as one.
                        if (!popupAdded) showDismissTarget()
                    }
                    if (dragging && popupAdded) {
                        val popup = popupParams
                        if (popup != null) {
                            popup.x = (startPopupX + dx).roundToInt()
                            popup.y = (startPopupY + dy).roundToInt()
                            clampPopupOnScreen(popup)
                            updateWindow(popupRoot, popup, popupAdded)
                            // The bubble rests exactly on the corner
                            // the clamped card ended at, so it can
                            // never detach at a screen edge.
                            placeBubbleAtPopupCorner()
                        }
                    } else if (dragging) {
                        params.x = (startX + dx).roundToInt()
                            .coerceIn(0, (screenWidthPx() - params.width).coerceAtLeast(0))
                        params.y = (startY + dy).roundToInt()
                            .coerceIn(0, (screenHeightPx() - params.height).coerceAtLeast(0))
                        updateWindow(bubbleRoot, params, bubbleAdded)
                        updateDismissHot()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    val wasDragging = dragging
                    dragging = false
                    hideDismissTarget()
                    when {
                        wasDragging && popupAdded -> {
                            // The card and its corner bubble rest
                            // where they were dropped, remembered
                            // together.
                            val popup = popupParams
                            if (popup != null) {
                                val (xFraction, yFraction) = centreFraction(popup)
                                val (bubbleX, bubbleY) = centreFraction(params)
                                FloatingLyricsPreferences.updateStyle(context) {
                                    it.copy(
                                        popupXFraction = xFraction,
                                        popupYFraction = yFraction,
                                        bubbleXFraction = bubbleX,
                                        bubbleYFraction = bubbleY,
                                    )
                                }
                            }
                        }
                        wasDragging && dismissHot -> {
                            // Dropped on the target: floating lyrics off,
                            // completely, until an entry point asks again.
                            dismissHot = false
                            FloatingLyricsController.setEnabled(context, false)
                        }
                        wasDragging -> snapBubbleToEdge()
                        longPressed -> Unit
                        SystemClock.elapsedRealtime() - downAtMs < TAP_MAX_MS ->
                            togglePopup()
                    }
                    dismissHot = false
                    true
                }
                else -> false
            }
        }
    }

    /** Rests the bubble against the nearer edge and remembers the place. */
    private fun snapBubbleToEdge() {
        val params = bubbleParams ?: return
        val maxX = (screenWidthPx() - params.width).coerceAtLeast(0)
        val targetX = if (params.x + params.width / 2 < screenWidthPx() / 2) {
            dp(6f)
        } else {
            (maxX - dp(6f)).coerceAtLeast(0)
        }
        val fromX = params.x
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val fraction = animator.animatedValue as Float
                params.x = (fromX + (targetX - fromX) * fraction).roundToInt()
                updateWindow(bubbleRoot, params, bubbleAdded)
            }
            start()
        }
        val (_, yFraction) = centreFraction(params)
        val xFraction = (targetX + params.width / 2f) / screenWidthPx().coerceAtLeast(1)
        FloatingLyricsPreferences.updateStyle(context) {
            it.copy(bubbleXFraction = xFraction, bubbleYFraction = yFraction)
        }
    }

    // ---- Dismiss target ---------------------------------------------------

    private fun buildDismissTarget() {
        val size = dp(DISMISS_SIZE_DP)
        val label = TextView(context).apply {
            text = "×"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        val root = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xCC1C1E24.toInt())
                setStroke(dp(1f), 0x55FFFFFF)
            }
            elevation = dp(8f).toFloat()
            contentDescription = context.getString(R.string.floating_turn_off)
            addView(label)
        }
        dismissRoot = root
        val params = overlayParams(size, size)
        params.x = (screenWidthPx() - size) / 2
        params.y = screenHeightPx() - size - dp(72f)
        dismissParams = params
    }

    private fun showDismissTarget() {
        val params = dismissParams ?: return
        params.x = (screenWidthPx() - params.width) / 2
        params.y = screenHeightPx() - params.height - dp(72f)
        if (!dismissAdded) {
            dismissAdded = addWindow(dismissRoot, params)
        } else {
            updateWindow(dismissRoot, params, dismissAdded)
        }
        dismissRoot?.apply {
            alpha = 0f
            scaleX = 0.7f
            scaleY = 0.7f
            animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(180L).start()
        }
    }

    private fun hideDismissTarget() {
        if (!dismissAdded) return
        removeWindow(dismissRoot, dismissAdded)
        dismissAdded = false
    }

    /** Lights the target while the bubble's centre is over it. */
    private fun updateDismissHot() {
        val bubble = bubbleParams ?: return
        val dismiss = dismissParams ?: return
        val bubbleCentreX = bubble.x + bubble.width / 2f
        val bubbleCentreY = bubble.y + bubble.height / 2f
        val dismissCentreX = dismiss.x + dismiss.width / 2f
        val dismissCentreY = dismiss.y + dismiss.height / 2f
        val dx = bubbleCentreX - dismissCentreX
        val dy = bubbleCentreY - dismissCentreY
        val reach = dismiss.width * 0.85f
        val hot = dx * dx + dy * dy < reach * reach
        if (hot == dismissHot) return
        dismissHot = hot
        dismissRoot?.apply {
            (background as? GradientDrawable)?.setColor(
                if (hot) 0xE6C62828.toInt() else 0xCC1C1E24.toInt(),
            )
            animate().scaleX(if (hot) 1.18f else 1f)
                .scaleY(if (hot) 1.18f else 1f).setDuration(140L).start()
        }
    }

    // ---- Popup ------------------------------------------------------------

    private fun buildPopup() {
        val style = FloatingLyricsPreferences.style.value
        val palette = palette(style)

        val art = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        backgroundArt = art

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(12f))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        popupContent = content
        val player = buildPlayerPanel(palette)
        playerPanel = player
        content.addView(player)

        val settings = buildSettingsPanel(palette)
        settingsPanel = settings
        settings.visibility = View.GONE
        content.addView(settings)

        // The resize handle closes the bottom row: the same 40dp
        // square on the same baseline as Translate, Romanization
        // and Settings, whose row keeps a margin for it. It floats
        // over the card's foot so it stays reachable from the
        // settings panel too. Its margins are exactly the content
        // padding (16dp end, 12dp bottom), which is what puts its
        // box level with the buttons' boxes in the row beneath,
        // and its dots are centred in that box like their glyphs,
        // with no disc or ring around them.
        val handle = FloatingResizeHandleView(context).apply {
            contentDescription = context.getString(R.string.floating_resize)
            layoutParams = FrameLayout.LayoutParams(
                dp(40f), dp(40f), Gravity.BOTTOM or Gravity.END,
            ).apply {
                marginEnd = dp(16f)
                bottomMargin = dp(12f)
            }
        }
        resizeHandle = handle
        attachResizeHandle(handle)

        val root = FrameLayout(context).apply {
            // No elevation: the window is exactly the card, so the
            // shadow was clipped away at rest and only showed up as
            // an edge that did not fade or shrink with the card
            // while it collapsed.
            // A hardware layer from birth, never toggled: the
            // card rasterises into it once and the open and close
            // fades composite that standing picture at a changing
            // alpha, so no frame of a fold redraws the blurred
            // rows, the blurred cover or the words. Toggling the
            // layer at the start of a fold would pay the raster
            // in the fold's first frame instead, which is the
            // hitch this exists to remove.
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            clipToOutline = true
            outlineProvider = roundedOutline(dp(26f).toFloat())
            addView(art)
            addView(content)
            addView(handle)
        }
        popupRoot = root
        val params = overlayParams(dp(style.widthDp.toFloat()), WRAP)
        popupParams = params
        applyPopupSize(style)
        placeByCentre(params, style.popupXFraction, style.popupYFraction)
        applyPopupBackground()
        applyFonts()
        updateLyricButtons()
    }

    /**
     * The player half of the popup, in the order the listener laid
     * out: header with artwork left, title and artist beside it and
     * the transport at the far right; the seek bar centred under it;
     * the karaoke window, sung line above centre, context blurred; the
     * cross alone at the bottom-left, closing the popup only; and
     * Translate, Romanization, Settings and the resize handle in
     * that order, one aligned row, at the bottom-right corner.
     */
    private fun buildPlayerPanel(palette: FloatingPalette): LinearLayout {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        coverView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12f).toFloat()
                setColor(0xFF2A2D34.toInt())
            }
            clipToOutline = true
            outlineProvider = roundedOutline(dp(12f).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(52f), dp(52f))
        }
        header.addView(coverView)

        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
            ).apply { marginStart = dp(12f) }
        }
        titleView = TextView(context).apply {
            setTextColor(palette.onBackground)
            textSize = 16f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        artistView = TextView(context).apply {
            setTextColor(palette.muted)
            textSize = 13f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        texts.addView(titleView)
        texts.addView(artistView)
        header.addView(texts)

        previousButton = iconButton(
            R.drawable.ic_widget_previous, palette, 40f,
            R.string.floating_previous,
        ) { controller?.seekToPreviousMediaItem(); prepareIfIdle() }
        playPauseButton = iconButton(
            R.drawable.ic_widget_play, palette, 46f, R.string.widget_play,
        ) { togglePlayPause() }
        nextButton = iconButton(
            R.drawable.ic_widget_next, palette, 40f, R.string.floating_next,
        ) { controller?.seekToNextMediaItem(); prepareIfIdle() }
        header.addView(previousButton)
        header.addView(playPauseButton)
        header.addView(nextButton)
        attachPopupDrag(header)
        panel.addView(header)

        seekView = FloatingSeekView(context).apply {
            trackColor = ColorUtils.setAlphaComponent(palette.onBackground, 64)
            progressColor = palette.onBackground
            contentDescription = context.getString(R.string.floating_seek)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(28f),
            ).apply { topMargin = dp(8f) }
            onScrub = { fraction, finished ->
                scrubbing = !finished
                scrubFraction = fraction
                if (finished && durationMs > 0L) {
                    controller?.seekTo((fraction * durationMs).toLong())
                }
                paintTimes()
            }
        }
        panel.addView(seekView)

        val times = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        elapsedView = TextView(context).apply {
            setTextColor(palette.muted)
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
            )
        }
        remainingView = TextView(context).apply {
            setTextColor(palette.muted)
            textSize = 11f
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
            )
        }
        times.addView(elapsedView)
        times.addView(remainingView)
        panel.addView(times)

        // The karaoke window is its own column so an explicitly
        // tall card can give it every spare pixel (weight in
        // applyPopupLayoutMode) and centre the whole block of
        // lines in that area; the split of rows around the sung
        // line, fewer before than after, is what rests it above
        // the middle. While the card wraps it wraps too, and the
        // resting card is the shipped three lines.
        val lyrics = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            // Manual browsing is a plain touch drag on this column,
            // never a scrolling view: no scrollbar, ever, in any
            // state of the drag or the return home.
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10f) }
        }
        lyricContainer = lyrics
        // The sung line's row is fixed at two lines tall whether the
        // line wraps or not, and the conversion row at one, so the
        // sung line's place never moves as lines come and go. The
        // sung line is 24sp against the context rows' 18sp, with a
        // touch of extra leading when it wraps to two lines; the
        // fixed row heights are budgeted for both in
        // activeRowHeightDp and lyricRowHeightDp.
        lyricView = lyricText(palette, 24f, muted = false).apply {
            setLineSpacing(0f, 1.18f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(activeRowHeightDp()),
            )
        }
        subLyricView = lyricText(palette, 13f, muted = true, maxLines = 1).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(subRowHeightDp()),
            )
        }
        lyrics.addView(lyricView)
        lyrics.addView(subLyricView)
        panel.addView(lyrics)
        // The resting three: one blurred line before, the sung
        // line, one blurred line after. Taller cards grow both
        // pools from here, the extra rows landing mostly after
        // the sung line so it rests above the middle.
        previousLyricViews.clear()
        nextLyricViews.clear()
        layoutLyricRows(3)
        attachLyricScroll(lyrics)

        // One row along the foot, every control the same 40dp
        // square on the same baseline with its glyph centred the
        // same way: the cross alone at the bottom-left, then the
        // spacer, then Translate, Romanization and Settings at
        // the bottom-right, with the resize handle closing the
        // row in the extreme corner.
        val corner = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(8f)
                // Room for the resize handle, the row's last
                // square, clear of Settings by a small gap.
                marginEnd = dp(44f)
            }
        }
        closeButton = iconButton(
            R.drawable.ic_island_close, palette, 40f,
            R.string.floating_close_popup,
        ) {
            // Close the popup only. The bubble stays on the
            // corner, floating lyrics stay switched on, and a tap
            // on the bubble reopens the card. Switching off
            // completely remains the drag-to-dismiss target,
            // Settings and the other entry points.
            closePopup()
        }
        corner.addView(closeButton)
        corner.addView(
            View(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, dp(1f), 1f,
                )
            },
        )
        translateButton = iconButton(
            R.drawable.ic_widget_translate, palette, 40f,
            R.string.floating_translate_off,
        ) { toggleLyricMode(AmbientLyricMode.TRANSLATED) }
        romanizeButton = iconButton(
            R.drawable.ic_widget_globe, palette, 40f,
            R.string.floating_romanize_off,
        ) { toggleLyricMode(AmbientLyricMode.ROMANIZED) }
        settingsButton = iconButton(
            R.drawable.ic_floating_settings, palette, 40f,
            R.string.floating_settings,
        ) { showSettingsPanel(true) }
        corner.addView(translateButton)
        corner.addView(romanizeButton)
        corner.addView(settingsButton)
        panel.addView(corner)
        return panel
    }

    /**
     * Scrolling the lyric window by hand: a vertical drag shifts
     * the window line by line away from the sung line so other
     * lines can be read, and once the finger has been off it for a
     * short idle the window animates home and follows the sung
     * line in its resting row again. The drag lives on the lyric column
     * alone; the header still moves the card and the corner handle
     * still resizes it.
     */
    private fun attachLyricScroll(container: LinearLayout) {
        var downY = 0f
        var startOffset = 0f
        var dragging = false
        container.setOnTouchListener { _, event ->
            if (!popupOpen || popupClosing) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lyricTouchDown = true
                    handler.removeCallbacks(lyricScrollReturn)
                    cancelLyricLineTransition()
                    lyricScrollAnimator?.cancel()
                    lyricScrollAnimator = null
                    downY = event.rawY
                    startOffset = lyricScrollOffsetLines
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val rowPx = dp(lyricRowHeightDp()).toFloat().coerceAtLeast(1f)
                    val deltaLines = (downY - event.rawY) / rowPx
                    if (!dragging && abs(deltaLines) < 0.35f) {
                        return@setOnTouchListener true
                    }
                    dragging = true
                    lyricScrollOffsetLines = (startOffset + deltaLines)
                        .coerceIn(-120f, 120f)
                    lyricRenderKey = ""
                    refresh()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    lyricTouchDown = false
                    if (dragging || lyricScrollOffsetLines != 0f) {
                        handler.removeCallbacks(lyricScrollReturn)
                        handler.postDelayed(
                            lyricScrollReturn,
                            LYRIC_SCROLL_IDLE_MS,
                        )
                    }
                    dragging = false
                    true
                }
                else -> false
            }
        }
    }

    /** Eases a browsed lyric window back onto the sung line. */
    private fun animateLyricScrollHome() {
        val from = lyricScrollOffsetLines
        if (from == 0f) return
        lyricScrollAnimator?.cancel()
        lyricScrollAnimator = ValueAnimator.ofFloat(from, 0f).apply {
            duration = 380L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                lyricScrollOffsetLines = animator.animatedValue as Float
                lyricRenderKey = ""
                refresh()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    lyricScrollOffsetLines = 0f
                    lyricScrollAnimator = null
                    lyricRenderKey = ""
                    refresh()
                }
            })
            start()
        }
    }

    /** Browsing never survives the card closing or the engine dying. */
    private fun resetLyricScroll() {
        handler.removeCallbacks(lyricScrollReturn)
        lyricScrollAnimator?.cancel()
        lyricScrollAnimator = null
        lyricScrollOffsetLines = 0f
        lyricTouchDown = false
    }

    private fun lyricText(
        palette: FloatingPalette,
        sizeSp: Float,
        muted: Boolean,
        maxLines: Int = 2,
    ): TextView = TextView(context).apply {
        setTextColor(if (muted) palette.muted else palette.onBackground)
        textSize = sizeSp
        // Rows are fixed-height (see layoutLyricRows); the glyphs
        // centre in the row instead of the row growing around the
        // font's own padding, which is what used to make every row
        // taller than the line count had budgeted for.
        includeFontPadding = false
        gravity = Gravity.CENTER
        minLines = 1
        this.maxLines = maxLines
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
    }

    /**
     * One blurred context row, before or after the sung line, at
     * 18sp against the sung line's 24sp. A single line always, so
     * every row is exactly the row height the line count divides
     * the card by and the sung line keeps its resting row. On API
     * 31 and up the blur is a real [RenderEffect] on the row
     * itself, set once here and never rebuilt per repaint; below
     * that, where RenderEffect does not exist, the row falls back
     * to a low alpha over the muted colour. The sung line and its
     * conversion stay sharp.
     */
    private fun contextLyricText(palette: FloatingPalette): TextView =
        lyricText(palette, 18f, muted = true, maxLines = 1).apply {
            // Exactly the row height the line count divides by, so
            // the block of lines can never overflow the lyric area
            // and shove the sung line out of its resting row.
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(lyricRowHeightDp()),
            )
            // Room at the ends so the blur is not clipped flat
            // against the card's edge on a full-width line.
            setPadding(dp(8f), 0, dp(8f), 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // A thin blur only: the lines around the sung one
                // stay faintly readable, softened rather than
                // smeared out. The heavier radius read as fog.
                val radius = dp(1.2f).toFloat()
                setRenderEffect(
                    RenderEffect.createBlurEffect(
                        radius, radius, Shader.TileMode.CLAMP,
                    ),
                )
            } else {
                alpha = 0.55f
            }
        }

    /**
     * Grows the context pools to hold [before] rows above the sung
     * line and [after] below it. Pools only ever grow and are
     * never capped; rows a smaller card does not need are hidden
     * by [layoutLyricRows], not destroyed, so shrinking and
     * regrowing never rebuilds views mid-drag. New previous rows
     * enter at the top, farthest from the sung line.
     */
    private fun ensureLyricPools(before: Int, after: Int) {
        val container = lyricContainer ?: return
        val palette = palette(FloatingLyricsPreferences.style.value)
        val (bodyFace, _) = ImportedFonts.globalTypeface(context, 400)
        while (previousLyricViews.size < before) {
            val view = contextLyricText(palette).apply { typeface = bodyFace }
            container.addView(view, 0)
            previousLyricViews.add(0, view)
        }
        while (nextLyricViews.size < after) {
            val view = contextLyricText(palette).apply { typeface = bodyFace }
            container.addView(view)
            nextLyricViews += view
        }
    }

    /**
     * Splits [totalLines] around the sung line with four more
     * rows after it than before it once the card is tall enough
     * to hold them, so the sung line rests about two rows above
     * the middle of the lyric area and the eye is given what is
     * coming rather than what has passed: eleven lines rest at
     * three before, sung, seven after, seven at one, sung, five.
     * A small card cannot pay for the shift and does not pretend
     * to: three lines rest at one, sung, one, and a card too
     * short for even that shows the sung line with what fits
     * under it rather than rows clipped by the foot. Rows keep
     * their height even past the ends of the song, empty, so the
     * sung line's row never shifts at the first or last line and
     * nothing jumps as lines arrive or run out. Returns the
     * before and after counts for the caller to fill.
     */
    private fun layoutLyricRows(totalLines: Int): Pair<Int, Int> {
        val context = (totalLines - 1).coerceAtLeast(0)
        val before = when {
            // One or two context rows: split what there is, the
            // spare row under the sung line.
            context <= 2 -> context / 2
            // Half the context, less the two rows the sung line
            // rises by, and never less than the one line directly
            // before it once the card holds three or more.
            else -> (context / 2 - 2).coerceAtLeast(1)
        }
        val after = context - before
        ensureLyricPools(before, after)
        val firstShown = previousLyricViews.size - before
        for ((index, view) in previousLyricViews.withIndex()) {
            view.visibility = if (index >= firstShown) {
                View.VISIBLE
            } else {
                View.GONE
            }
        }
        for ((index, view) in nextLyricViews.withIndex()) {
            view.visibility = if (index < after) View.VISIBLE else View.GONE
        }
        return before to after
    }

    /**
     * Sets a context row's words only when they change. The
     * karaoke sweep repaints the sung line many times a second,
     * and re-setting the same text on a blurred row would
     * invalidate it and redraw its blur layer every frame for
     * words that have not moved.
     */
    private fun TextView.setContextText(value: String) {
        if (text?.toString() != value) text = value
    }

    private fun iconButton(
        iconRes: Int,
        palette: FloatingPalette,
        sizeDp: Float,
        labelRes: Int,
        onClick: () -> Unit,
    ): ImageButton = ImageButton(context).apply {
        setImageResource(iconRes)
        setColorFilter(palette.onBackground)
        background = null
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        val pad = dp(sizeDp * 0.24f)
        setPadding(pad, pad, pad, pad)
        contentDescription = context.getString(labelRes)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        setOnClickListener { onClick() }
    }

    /** Dragging the header moves the popup; the place is remembered. */
    private fun attachPopupDrag(header: LinearLayout) {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        header.setOnTouchListener { _, event ->
            val params = popupParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (popupClosing) return@setOnTouchListener false
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    // Consumed, or the moves that follow never arrive;
                    // the header's buttons are children and still win
                    // their own touches first.
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && abs(dx) + abs(dy) > touchSlop) dragging = true
                    if (dragging) {
                        params.x = (startX + dx).roundToInt()
                        params.y = (startY + dy).roundToInt()
                        clampPopupOnScreen(params)
                        updateWindow(popupRoot, params, popupAdded)
                        placeBubbleAtPopupCorner()
                    }
                    dragging
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        val (xFraction, yFraction) = centreFraction(params)
                        val bubble = bubbleParams
                        val (bubbleX, bubbleY) = if (bubble != null) {
                            centreFraction(bubble)
                        } else {
                            xFraction to yFraction
                        }
                        FloatingLyricsPreferences.updateStyle(context) {
                            it.copy(
                                popupXFraction = xFraction,
                                popupYFraction = yFraction,
                                bubbleXFraction = bubbleX,
                                bubbleYFraction = bubbleY,
                            )
                        }
                    }
                    dragging = false
                    true
                }
                else -> false
            }
        }
    }

    /**
     * Sizes the popup window from the saved style and switches the
     * inside between wrapping its words and filling an explicit
     * height. Returns whether the window geometry changed. The
     * caller decides about [updateWindow]: during a collapse the
     * geometry stays frozen, so nothing relayouts mid-fade.
     */
    private fun applyPopupSize(style: FloatingStyle): Boolean {
        val params = popupParams ?: return false
        // Room on the left and top for the bubble resting on the
        // corner outside the card, and a small margin beyond the
        // card's far edges.
        val maxWidthPx = (screenWidthPx() - dp(38f)).coerceAtLeast(dp(200f))
        val widthPx = dp(style.widthDp.toFloat()).coerceAtMost(maxWidthPx)
        val heightPx = if (style.heightDp > 0) {
            // The saved height is the height: the lyric rows are
            // counted from it, never the other way round, so the
            // window is never grown or shrunk behind the
            // listener's back to fit a line count.
            dp(style.heightDp.toFloat())
                .coerceAtMost((screenHeightPx() - dp(38f)).coerceAtLeast(dp(200f)))
        } else {
            WRAP
        }
        // A pixel of rounding between the dragged size and its
        // persisted dp value is not a resize; applying it would
        // nudge the card on release.
        val widthChanged = abs(params.width - widthPx) > 1
        val heightChanged = if (heightPx == WRAP || params.height == WRAP) {
            params.height != heightPx
        } else {
            abs(params.height - heightPx) > 1
        }
        if (widthChanged) params.width = widthPx
        if (heightChanged) params.height = heightPx
        val changed = widthChanged || heightChanged
        applyPopupLayoutMode(explicitHeight = heightPx != WRAP)
        return changed
    }

    /**
     * Explicit height: content and panels fill the window, the
     * lyric column and the settings scroll absorb the slack, so
     * the lines centre in whatever height the card was given.
     * Wrapped: the shipped card, lyric column wrapping its three
     * lines, settings at its resting height. Only real changes
     * request a layout.
     */
    private fun applyPopupLayoutMode(explicitHeight: Boolean) {
        popupContent?.let { content ->
            val target = if (explicitHeight) {
                ViewGroup.LayoutParams.MATCH_PARENT
            } else {
                ViewGroup.LayoutParams.WRAP_CONTENT
            }
            val params = content.layoutParams as? FrameLayout.LayoutParams
            if (params != null && params.height != target) {
                params.height = target
                content.requestLayout()
            }
        }
        for (panel in listOf(playerPanel, settingsPanel)) {
            val params = panel?.layoutParams as? LinearLayout.LayoutParams
                ?: continue
            val target = if (explicitHeight) {
                ViewGroup.LayoutParams.MATCH_PARENT
            } else {
                ViewGroup.LayoutParams.WRAP_CONTENT
            }
            if (params.height != target) {
                params.height = target
                panel.requestLayout()
            }
        }
        lyricContainer?.let { lyrics ->
            val params = lyrics.layoutParams as? LinearLayout.LayoutParams
            val targetHeight = if (explicitHeight) {
                0
            } else {
                ViewGroup.LayoutParams.WRAP_CONTENT
            }
            val weight = if (explicitHeight) 1f else 0f
            if (params != null &&
                (params.height != targetHeight || params.weight != weight)
            ) {
                params.height = targetHeight
                params.weight = weight
                lyrics.requestLayout()
            }
        }
        settingsScroll?.let { scroll ->
            val params = scroll.layoutParams as? LinearLayout.LayoutParams
            val targetHeight = if (explicitHeight) 0 else dp(380f)
            val weight = if (explicitHeight) 1f else 0f
            if (params != null &&
                (params.height != targetHeight || params.weight != weight)
            ) {
                params.height = targetHeight
                params.weight = weight
                scroll.requestLayout()
            }
        }
    }

    /**
     * Dragging the corner handle resizes the card. The window follows
     * the finger directly and the saved style is written once, on
     * release: persisting per move would run the style collector,
     * background and fonts on every frame of the drag. Growing past
     * the right or bottom edge shifts the card back on screen, so
     * the handle keeps tracking the finger instead of sticking.
     */
    private fun attachResizeHandle(handle: FloatingResizeHandleView) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var startWidth = 0
        var startHeight = 0
        var moved = false
        handle.setOnTouchListener { _, event ->
            val params = popupParams ?: return@setOnTouchListener false
            val root = popupRoot ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (!popupOpen || popupClosing) {
                        return@setOnTouchListener false
                    }
                    popupResizing = true
                    moved = false
                    handle.dragging = true
                    handle.parent?.requestDisallowInterceptTouchEvent(true)
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    startWidth = params.width
                    // A wrapped card starts from the height it is
                    // actually showing; the first move makes it
                    // explicit.
                    startHeight = if (params.height > 0) {
                        params.height
                    } else {
                        root.height
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!popupResizing) return@setOnTouchListener false
                    val margin = dp(6f)
                    // The bubble's half on the corner outside the
                    // card is the closest the card's left and top
                    // edges may come to the screen's.
                    val cornerRoom = dp(BUBBLE_SIZE_DP / 2f)
                    val maxWidth = minOf(
                        dp(FloatingStyle.MAX_WIDTH_DP.toFloat()),
                        (screenWidthPx() - cornerRoom - margin)
                            .coerceAtLeast(dp(200f)),
                    )
                    val minWidth = dp(FloatingStyle.MIN_WIDTH_DP.toFloat())
                        .coerceAtMost(maxWidth)
                    val maxHeight = minOf(
                        dp(FloatingStyle.MAX_HEIGHT_DP.toFloat()),
                        (screenHeightPx() - cornerRoom - margin)
                            .coerceAtLeast(dp(200f)),
                    )
                    val targetRight = startX + startWidth +
                        (event.rawX - downRawX)
                    val width = (targetRight - startX).roundToInt()
                        .coerceIn(minWidth, maxWidth)
                    val x = (targetRight - width).roundToInt().coerceIn(
                        cornerRoom,
                        (screenWidthPx() - margin - width)
                            .coerceAtLeast(cornerRoom),
                    )
                    // Height alone earns lines, counted from the
                    // height the finger sets; the floor is just
                    // the smallest card that holds the resting
                    // three lines and the bottom row.
                    val minHeight = dp(FloatingStyle.MIN_HEIGHT_DP.toFloat())
                        .coerceAtMost(maxHeight)
                    val targetBottom = startY + startHeight +
                        (event.rawY - downRawY)
                    val height = (targetBottom - startY).roundToInt()
                        .coerceIn(minHeight, maxHeight)
                    val y = (targetBottom - height).roundToInt().coerceIn(
                        cornerRoom,
                        (screenHeightPx() - margin - height)
                            .coerceAtLeast(cornerRoom),
                    )
                    if (x != params.x || y != params.y ||
                        width != params.width || height != params.height
                    ) {
                        if (!moved) {
                            // Same frame as the first explicit window
                            // height, so the inside never fills a
                            // still-wrapping window.
                            applyPopupLayoutMode(explicitHeight = true)
                        }
                        moved = true
                        params.x = x
                        params.y = y
                        params.width = width
                        params.height = height
                        updateWindow(root, params, popupAdded)
                        placeBubbleAtPopupCorner()
                        // The lyric window answers the new size in
                        // the same drag, not on release.
                        refreshLyricsForSize()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasResizing = popupResizing
                    popupResizing = false
                    handle.dragging = false
                    if (wasResizing && moved) {
                        // Size and place are remembered together;
                        // a cancelled drag keeps the size already on
                        // screen rather than snapping back.
                        val (xFraction, yFraction) = centreFraction(params)
                        val bubble = bubbleParams
                        val (bubbleX, bubbleY) = if (bubble != null) {
                            centreFraction(bubble)
                        } else {
                            xFraction to yFraction
                        }
                        FloatingLyricsPreferences.updateStyle(context) {
                            it.copy(
                                widthDp = pxToDp(params.width),
                                heightDp = pxToDp(params.height),
                                popupXFraction = xFraction,
                                popupYFraction = yFraction,
                                bubbleXFraction = bubbleX,
                                bubbleYFraction = bubbleY,
                            )
                        }
                    }
                    moved = false
                    true
                }
                else -> false
            }
        }
    }

    private fun togglePopup() {
        if (popupOpen && !popupClosing) closePopup() else openPopup()
    }

    /**
     * Keeps the card where its corner bubble stays whole on screen:
     * the bubble's centre rests on the card's top-left corner, half
     * of it outside the card, so the card's left and top edges keep
     * half a bubble from the screen's edges.
     */
    private fun clampPopupOnScreen(params: WindowManager.LayoutParams) {
        val cornerRoom = dp(BUBBLE_SIZE_DP / 2f)
        val maxX = (screenWidthPx() - params.width - dp(6f))
            .coerceAtLeast(cornerRoom)
        params.x = params.x.coerceIn(cornerRoom, maxX)
        val maxY = (screenHeightPx() - dp(120f)).coerceAtLeast(cornerRoom)
        params.y = params.y.coerceIn(cornerRoom, maxY)
    }

    /** Rests the bubble with its centre on the popup's top-left corner. */
    private fun placeBubbleAtPopupCorner() {
        val bubble = bubbleParams ?: return
        val popup = popupParams ?: return
        val targetX = (popup.x - bubble.width / 2).coerceIn(
            0, (screenWidthPx() - bubble.width).coerceAtLeast(0),
        )
        val targetY = (popup.y - bubble.height / 2).coerceIn(
            0, (screenHeightPx() - bubble.height).coerceAtLeast(0),
        )
        if (bubble.x == targetX && bubble.y == targetY) return
        bubble.x = targetX
        bubble.y = targetY
        updateWindow(bubbleRoot, bubble, bubbleAdded)
    }

    /**
     * Stops the transition animator without letting its end
     * listener act: listeners come off before the cancel, because
     * cancelling an animator fires its end callback, and a stale
     * fold must never remove a window a reopen is showing.
     */
    private fun cancelPopupAnimator() {
        popupAnimator?.apply {
            removeAllUpdateListeners()
            removeAllListeners()
            cancel()
        }
        popupAnimator = null
    }

    /**
     * The one smooth motion, opening or folding: the card's alpha
     * and the bubble's travel to the popup corner ride this
     * single animator, one clock, starting from exactly the alpha
     * and bubble place the card is in now, so a reversal simply
     * runs it back from the current values over a duration
     * proportional to the distance left. The bubble is placed
     * each frame at the corner plus its starting offset from that
     * corner decayed by an ease-in-out of the same fraction, so a
     * bubble already resting on the corner, which is every fold
     * from rest, never moves at all and its window is never
     * touched. The alpha itself runs linear on the fraction: an
     * ease-in-out alpha spends its middle frames stepping half
     * again as far as its ends, and on a twelve-frame fade that
     * unevenness is itself a judder. The bubble keeps the ease,
     * where unevenness is motion rather than brightness.
     *
     * While the card folds nothing else touches it. Refresh
     * returns at once while closing, so the poll and the player
     * listener cannot repaint, relayout or re-ask anything under
     * the fade; the style, font, artwork and lyric-button paths
     * defer to the next open; no window layout update is issued
     * for the popup, so its geometry, wrapped height included,
     * is frozen; and the card carries a hardware layer from
     * birth inside a hardware-accelerated window, so each frame
     * composites the standing picture at a new alpha instead of
     * redrawing blurred rows and cover in software. The fade
     * carries no scale, no elevation change (the card has none)
     * and no layer toggle. The window is removed immediately in
     * the end listener, after the final frame has set alpha to
     * exactly zero, and nothing is reset around the removal:
     * resetting alpha in that same frame can present one last
     * full-opacity frame before the surface goes, and an
     * asynchronous removal can land after a fast reopen has
     * re-added the window and take the reopened card with it.
     * The next open resets everything before re-adding the
     * window, unseen.
     */
    private fun animatePopupTransition(opening: Boolean, generation: Int) {
        val root = popupRoot ?: return
        val bubble = bubbleParams
        val popup = popupParams
        val startAlpha = root.alpha
        val targetAlpha = if (opening) 1f else 0f
        // The bubble's offset from the corner it must rest on;
        // zero at rest, so a fold from rest never moves it.
        val cornerX = if (bubble != null && popup != null) {
            (popup.x - bubble.width / 2).coerceIn(
                0, (screenWidthPx() - bubble.width).coerceAtLeast(0),
            )
        } else {
            0
        }
        val cornerY = if (bubble != null && popup != null) {
            (popup.y - bubble.height / 2).coerceIn(
                0, (screenHeightPx() - bubble.height).coerceAtLeast(0),
            )
        } else {
            0
        }
        val offsetX = if (bubble != null) bubble.x - cornerX else 0
        val offsetY = if (bubble != null) bubble.y - cornerY else 0
        val baseDurationMs = 240L
        val distance = abs(targetAlpha - startAlpha).coerceIn(0f, 1f)
        cancelPopupAnimator()
        popupAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = (baseDurationMs * distance).roundToInt()
                .toLong().coerceIn(100L, baseDurationMs)
            // Linear on purpose; the bubble's ease is applied to
            // its offset below, not to the alpha. See above.
            interpolator = LinearInterpolator()
            addUpdateListener { animator ->
                if (generation != popupTransition) return@addUpdateListener
                val fraction = animator.animatedValue as Float
                root.alpha = startAlpha + (targetAlpha - startAlpha) * fraction
                if (bubble != null && popup != null && bubbleAdded &&
                    (offsetX != 0 || offsetY != 0)
                ) {
                    // The corner is read fresh each frame, so if
                    // the card itself is dragged mid-transition
                    // the bubble tracks it with only its starting
                    // offset decaying, never fighting the drag.
                    val eased = (cos((fraction + 1f) * PI.toFloat()) / 2f + 0.5f)
                    val nowCornerX = (popup.x - bubble.width / 2).coerceIn(
                        0, (screenWidthPx() - bubble.width).coerceAtLeast(0),
                    )
                    val nowCornerY = (popup.y - bubble.height / 2).coerceIn(
                        0, (screenHeightPx() - bubble.height).coerceAtLeast(0),
                    )
                    val x = (nowCornerX + offsetX * (1f - eased))
                        .roundToInt()
                    val y = (nowCornerY + offsetY * (1f - eased))
                        .roundToInt()
                    if (x != bubble.x || y != bubble.y) {
                        bubble.x = x
                        bubble.y = y
                        updateWindow(bubbleRoot, bubble, bubbleAdded)
                    }
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (generation != popupTransition) return
                    popupAnimator = null
                    root.alpha = targetAlpha
                    if (!opening) {
                        // The surface goes first, in this frame,
                        // at alpha zero. Only then is the bubble
                        // settled on the corner, which after a
                        // fold from rest is where it already sits
                        // and issues no window update at all, and
                        // anything deferred during the fold lands
                        // on the unseen card.
                        removeWindow(popupRoot, popupAdded, immediate = true)
                        popupAdded = false
                        popupClosing = false
                        placeBubbleAtPopupCorner()
                        if (popupStyleDirty) {
                            popupStyleDirty = false
                            applyStyle()
                        }
                    }
                }
            })
            start()
        }
    }

    /**
     * Overlay windows stack in the order they were added, and the
     * bubble was added first, so without this the card would cover
     * the half of the bubble that overlaps its corner and swallow
     * its taps. Removed immediately and re-added in the same
     * frame the card is added, before either is presented, so
     * nothing blinks and no asynchronous removal can land after
     * the re-add.
     */
    private fun raiseBubbleAbovePopup() {
        if (!bubbleAdded) return
        removeWindow(bubbleRoot, bubbleAdded, immediate = true)
        bubbleAdded = addWindow(bubbleRoot, bubbleParams)
    }

    private fun openPopup() {
        val root = popupRoot ?: return
        val params = popupParams ?: return
        val generation = ++popupTransition
        val reopening = popupAdded
        popupClosing = false
        // Stop the fold where it stands; its end listener comes
        // off first, so it can never remove the window this open
        // is about to show, and the grow-back starts from the
        // alpha and scale the fold had reached.
        cancelPopupAnimator()
        val style = FloatingLyricsPreferences.style.value
        if (reopening) {
            // Reversed mid-collapse: the window never left, and its
            // geometry, pivot, panel, alpha and scale are exactly
            // where the fold had reached. Grow back from there.
            // Nothing is reset and nothing repaints unless a change
            // was deferred during the fold, which lands in one
            // repaint now rather than mid-fade.
            if (popupStyleDirty) {
                popupStyleDirty = false
                if (applyPopupSize(style)) {
                    clampPopupOnScreen(params)
                    updateWindow(root, params, popupAdded)
                    placeBubbleAtPopupCorner()
                }
                artworkBitmap?.let { coverView?.setImageBitmap(it) }
                applyPopupBackground()
                applyFonts()
                lyricRenderKey = ""
            }
            applyTouchThrough()
        } else {
            // Everything the last fold left behind is reset here,
            // before the window is added, where none of it can be
            // seen: the player panel, the saved size and place, the
            // background and fonts, and the starting transform. A
            // lyric roll the fold interrupted is put back to rest
            // here too, while nothing of it can be seen.
            cancelLyricLineTransition()
            settingsOpen = false
            playerPanel?.visibility = View.VISIBLE
            settingsPanel?.visibility = View.GONE
            applyPopupSize(style)
            placeByCentre(params, style.popupXFraction, style.popupYFraction)
            clampPopupOnScreen(params)
            popupStyleDirty = false
            artworkBitmap?.let { coverView?.setImageBitmap(it) }
            applyPopupBackground()
            applyFonts()
            applyTouchThrough()
            // Fade in where it stands; the fold back is the same
            // motion reversed, geometry never moving either way.
            root.alpha = 0f
            root.scaleX = 1f
            root.scaleY = 1f
            popupAdded = addWindow(root, params)
            if (popupAdded) raiseBubbleAbovePopup()
        }
        popupOpen = popupAdded
        if (!popupOpen) return
        // The bubble follows the icon picker if the choice changed
        // while the card was folding, when applyStyle defers it.
        bubbleIcon?.setImageResource(AppIcon.current(context).iconRes)
        animatePopupTransition(opening = true, generation = generation)
        if (!reopening) lyricRenderKey = ""
        // Opening is a fresh ask for a track whose last lookup
        // missed: the player may have found the words since, in
        // which case the shared repository cache answers at once
        // with the player's own lines. A hit already in hand is
        // not re-asked.
        fetchLyricsIfNeeded(song, forceRetry = true)
        refresh()
    }

    private fun closePopup() {
        if (!popupAdded) {
            popupOpen = false
            popupClosing = false
            return
        }
        if (popupClosing) return
        val generation = ++popupTransition
        popupOpen = false
        popupClosing = true
        stopKaraokeSweep()
        resetLyricScroll()
        scrubbing = false
        popupResizing = false
        resizeHandle?.dragging = false
        // Closing the popup only, whoever asked: the cross, or a
        // tap on the bubble. The bubble stays where it rests on
        // the corner and floating lyrics stay switched on, ready
        // to reopen on the next tap.
        animatePopupTransition(opening = false, generation = generation)
    }

    /** Removes the popup at once, leaving no transition behind. */
    private fun finishPopupImmediately() {
        popupTransition++
        popupOpen = false
        popupClosing = false
        popupResizing = false
        resizeHandle?.dragging = false
        cancelPopupAnimator()
        stopKaraokeSweep()
        cancelLyricLineTransition()
        // No transform or panel reset around the removal, for the
        // same reason as the fold's end: the next open resets
        // everything before the window is added again. Immediate,
        // so a reopen in the next frame cannot add a window whose
        // asynchronous removal is still queued behind it.
        removeWindow(popupRoot, popupAdded, immediate = true)
        popupAdded = false
    }

    private fun showSettingsPanel(show: Boolean) {
        settingsOpen = show
        playerPanel?.visibility = if (show) View.GONE else View.VISIBLE
        settingsPanel?.visibility = if (show) View.VISIBLE else View.GONE
        if (show) rebuildSettingsPanel()
    }

    /** Touch-through lock rides the window flags, nothing else moves. */
    private fun applyTouchThrough() {
        val params = popupParams ?: return
        val locked = FloatingLyricsPreferences.style.value.lockTouchThrough
        val target = if (locked) {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        // An unchanged flag set still relayouts the window if it is
        // pushed through updateViewLayout, and a relayout in the
        // first frame of an open or a mid-collapse reopen is a
        // visible hitch. Only a real change is pushed.
        if (target == params.flags) return
        params.flags = target
        updateWindow(popupRoot, params, popupAdded)
    }

    // ---- In-popup settings ------------------------------------------------

    /**
     * Settings inside the same floating popup: back at the top-left
     * returns to the lyrics, and every control edits the one saved
     * style the Settings sub-page edits, live on the popup itself.
     */
    private fun buildSettingsPanel(palette: FloatingPalette): LinearLayout {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = iconButton(
            R.drawable.ic_floating_back, palette, 40f,
            R.string.floating_back_to_lyrics,
        ) { showSettingsPanel(false) }
        settingsBackButton = back
        header.addView(back)
        header.addView(
            TextView(context).apply {
                settingsTitleView = this
                text = context.getString(R.string.floating_settings)
                setTextColor(palette.onBackground)
                textSize = 17f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
                )
            },
        )
        attachPopupDrag(header)
        panel.addView(header)
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(380f),
            )
        }
        settingsScroll = scroll
        scroll.addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                tag = SETTINGS_BODY_TAG
                // The last row scrolls clear of the resize handle.
                setPadding(0, 0, 0, dp(60f))
            },
        )
        panel.addView(scroll)
        return panel
    }

    private fun settingsBody(): LinearLayout? =
        settingsPanel?.findViewWithTag(SETTINGS_BODY_TAG)

    /** Rebuilds the settings rows from the saved style. */
    private fun rebuildSettingsPanel() {
        val body = settingsBody() ?: return
        val style = FloatingLyricsPreferences.style.value
        val palette = palette(style)
        body.removeAllViews()

        // Width: a slider for the exact size, a toggle for the two
        // resting widths either side of it.
        body.addView(settingsLabel(palette, R.string.floating_width))
        body.addView(
            settingsSlider(
                palette = palette,
                value = style.widthDp.toFloat(),
                min = FloatingStyle.MIN_WIDTH_DP.toFloat(),
                max = FloatingStyle.MAX_WIDTH_DP.toFloat(),
            ) { value ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(widthDp = value.roundToInt())
                }
            },
        )
        body.addView(
            settingsToggle(
                palette = palette,
                labelRes = R.string.floating_wide,
                checked = style.widthDp >= WIDE_WIDTH_DP,
            ) { wide ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(
                        widthDp = if (wide) {
                            FloatingStyle.MAX_WIDTH_DP
                        } else {
                            FloatingStyle.DEFAULT_WIDTH_DP
                        },
                    )
                }
                rebuildSettingsPanel()
            },
        )

        // Background: the five fills, presets and custom under them.
        body.addView(settingsLabel(palette, R.string.floating_background))
        val backgrounds = listOf(
            FloatingBackground.AMOLED to R.string.floating_background_amoled,
            FloatingBackground.AUTOMATIC_ARTWORK to
                R.string.floating_background_automatic,
            FloatingBackground.ARTWORK_BLUR to R.string.floating_background_blur,
            FloatingBackground.PRESET to R.string.floating_background_preset,
            FloatingBackground.CUSTOM to R.string.floating_background_custom,
        )
        for ((background, labelRes) in backgrounds) {
            body.addView(
                settingsChoice(
                    palette = palette,
                    labelRes = labelRes,
                    selected = style.background == background,
                ) {
                    FloatingLyricsPreferences.updateStyle(context) {
                        it.copy(background = background)
                    }
                    rebuildSettingsPanel()
                },
            )
        }
        if (style.background == FloatingBackground.PRESET) {
            body.addView(presetSwatches(palette, style))
        }
        if (style.background == FloatingBackground.CUSTOM) {
            body.addView(customColorSliders(palette, style))
        }

        body.addView(settingsLabel(palette, R.string.floating_opacity))
        body.addView(
            settingsSlider(
                palette = palette,
                value = style.opacityPercent.toFloat(),
                min = FloatingStyle.MIN_OPACITY_PERCENT.toFloat(),
                max = 100f,
            ) { value ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(opacityPercent = value.roundToInt())
                }
            },
        )
        if (style.background == FloatingBackground.ARTWORK_BLUR) {
            body.addView(settingsLabel(palette, R.string.floating_blur))
            body.addView(
                settingsSlider(
                    palette = palette,
                    value = style.blurPercent.toFloat(),
                    min = 0f,
                    max = 100f,
                ) { value ->
                    FloatingLyricsPreferences.updateStyle(context) {
                        it.copy(blurPercent = value.roundToInt())
                    }
                },
            )
        }

        body.addView(
            settingsToggle(
                palette = palette,
                labelRes = R.string.floating_lock_touch_through,
                checked = style.lockTouchThrough,
            ) { locked ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(lockTouchThrough = locked)
                }
                rebuildSettingsPanel()
            },
        )
        body.addView(
            settingsNote(palette, R.string.floating_lock_touch_through_subtitle),
        )
        body.addView(
            settingsToggle(
                palette = palette,
                labelRes = R.string.floating_hide_when_paused,
                checked = style.hideWhenPaused,
            ) { hide ->
                FloatingLyricsPreferences.updateStyle(context) {
                    it.copy(hideWhenPaused = hide)
                }
                rebuildSettingsPanel()
            },
        )
        body.addView(
            settingsChoice(
                palette = palette,
                labelRes = R.string.floating_reset_style,
                selected = false,
            ) {
                FloatingLyricsPreferences.resetStyle(context)
                rebuildSettingsPanel()
            },
        )
    }

    private fun settingsLabel(palette: FloatingPalette, labelRes: Int): TextView =
        TextView(context).apply {
            text = context.getString(labelRes)
            setTextColor(palette.muted)
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(14f); bottomMargin = dp(4f) }
        }

    private fun settingsNote(palette: FloatingPalette, labelRes: Int): TextView =
        TextView(context).apply {
            text = context.getString(labelRes)
            setTextColor(palette.muted)
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6f) }
        }

    private fun settingsSlider(
        palette: FloatingPalette,
        value: Float,
        min: Float,
        max: Float,
        onValue: (Float) -> Unit,
    ): SeekBar = SeekBar(context).apply {
        this.max = 100
        progress = ((value - min) / (max - min) * 100f).roundToInt().coerceIn(0, 100)
        progressTintList = android.content.res.ColorStateList.valueOf(palette.onBackground)
        thumbTintList = android.content.res.ColorStateList.valueOf(palette.onBackground)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(36f),
        )
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) onValue(min + (max - min) * progress / 100f)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
    }

    private fun settingsToggle(
        palette: FloatingPalette,
        labelRes: Int,
        checked: Boolean,
        onChecked: (Boolean) -> Unit,
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48f),
            )
        }
        row.addView(
            TextView(context).apply {
                text = context.getString(labelRes)
                setTextColor(palette.onBackground)
                textSize = 15f
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
                )
            },
        )
        row.addView(FloatingToggleView(context, palette.onBackground, palette.background).apply {
            isChecked = checked
            contentDescription = context.getString(labelRes)
            layoutParams = LinearLayout.LayoutParams(dp(52f), dp(32f))
            onToggle = onChecked
        })
        return row
    }

    private fun settingsChoice(
        palette: FloatingPalette,
        labelRes: Int,
        selected: Boolean,
        onClick: () -> Unit,
    ): TextView = TextView(context).apply {
        text = context.getString(labelRes)
        setTextColor(palette.onBackground)
        textSize = 15f
        typeface = Typeface.create(
            Typeface.DEFAULT,
            if (selected) Typeface.BOLD else Typeface.NORMAL,
        )
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12f), 0, dp(12f), 0)
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14f).toFloat()
            setColor(
                if (selected) {
                    ColorUtils.setAlphaComponent(palette.onBackground, 36)
                } else {
                    ColorUtils.setAlphaComponent(palette.onBackground, 14)
                },
            )
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(44f),
        ).apply { bottomMargin = dp(6f) }
        setOnClickListener { onClick() }
    }

    private fun presetSwatches(
        palette: FloatingPalette,
        style: FloatingStyle,
    ): HorizontalScrollView {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4f), 0, dp(8f))
        }
        for (color in FloatingStyle.PRESETS) {
            val selected = style.presetColorArgb == color
            row.addView(
                View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(color)
                        setStroke(
                            dp(if (selected) 3f else 1f),
                            if (selected) palette.onBackground else 0x44FFFFFF,
                        )
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f))
                        .apply { marginEnd = dp(10f) }
                    setOnClickListener {
                        FloatingLyricsPreferences.updateStyle(context) {
                            it.copy(presetColorArgb = color)
                        }
                        rebuildSettingsPanel()
                    }
                },
            )
        }
        return HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun customColorSliders(
        palette: FloatingPalette,
        style: FloatingStyle,
    ): LinearLayout {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val channels = listOf(
            R.string.floating_color_red to Color.red(style.customColorArgb),
            R.string.floating_color_green to Color.green(style.customColorArgb),
            R.string.floating_color_blue to Color.blue(style.customColorArgb),
        )
        channels.forEachIndexed { index, (labelRes, channelValue) ->
            column.addView(settingsNote(palette, labelRes))
            column.addView(
                settingsSlider(
                    palette = palette,
                    value = channelValue.toFloat(),
                    min = 0f,
                    max = 255f,
                ) { value ->
                    val current = FloatingLyricsPreferences.style.value.customColorArgb
                    val red = if (index == 0) value.roundToInt() else Color.red(current)
                    val green = if (index == 1) value.roundToInt() else Color.green(current)
                    val blue = if (index == 2) value.roundToInt() else Color.blue(current)
                    FloatingLyricsPreferences.updateStyle(context) {
                        it.copy(customColorArgb = Color.rgb(red, green, blue))
                    }
                },
            )
        }
        return column
    }

    // ---- Appearance -------------------------------------------------------

    private data class FloatingPalette(
        val background: Int,
        val onBackground: Int,
        val muted: Int,
    )

    private fun isDark(): Boolean = when (AppSettings.themeMode.value) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM ->
            (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
    }

    /**
     * The popup's resolved colours, neutral like the rest of the
     * app's chrome. AMOLED rests black in either theme, the way the
     * island pill does, and words, progress and controls are white
     * on it. The artwork never tints the interface: automatic
     * artwork borrows only the cover's brightness, as a neutral
     * charcoal, so a pink or blue cover cannot turn the lyrics,
     * seek bar or buttons pink or blue. A preset or custom colour
     * is the listener's own explicit choice and carries dark words
     * when it is light enough to need them.
     */
    private fun palette(style: FloatingStyle): FloatingPalette {
        val background = when (style.background) {
            FloatingBackground.AMOLED -> Color.BLACK
            FloatingBackground.AUTOMATIC_ARTWORK -> {
                val luminance = (
                    0.2126f * Color.red(artworkDominant) +
                        0.7152f * Color.green(artworkDominant) +
                        0.0722f * Color.blue(artworkDominant)
                    ).roundToInt().coerceIn(0, 255)
                val grey = Color.rgb(luminance, luminance, luminance)
                ColorUtils.blendARGB(grey, Color.BLACK, 0.82f)
            }
            FloatingBackground.ARTWORK_BLUR -> Color.BLACK
            FloatingBackground.PRESET -> style.presetColorArgb or 0xFF000000.toInt()
            FloatingBackground.CUSTOM -> style.customColorArgb or 0xFF000000.toInt()
        }
        val light = FloatingLyricsPreferences.isLight(background) &&
            style.background != FloatingBackground.ARTWORK_BLUR
        val onBackground = if (light) 0xFF14181D.toInt() else Color.WHITE
        return FloatingPalette(
            background = background,
            onBackground = onBackground,
            muted = ColorUtils.setAlphaComponent(onBackground, 166),
        )
    }

    /** Applies the saved style, theme and liquid glass to both windows. */
    private fun applyStyle() {
        if (destroyed) return
        val style = FloatingLyricsPreferences.style.value
        // A collapse in flight keeps everything frozen, the bubble
        // included: re-setting its icon here, even to the same
        // resource, invalidates the bubble window for a redraw in
        // the middle of the fade. The fold's end applies whatever
        // changed, on the unseen card, and openPopup refreshes
        // the bubble icon. Relayouting here is what made the fold
        // blink.
        if (popupClosing) {
            popupStyleDirty = true
            return
        }
        // The bubble follows the icon picker if the choice changed
        // while the engine was running.
        bubbleIcon?.setImageResource(AppIcon.current(context).iconRes)
        val params = popupParams
        // While the handle is being dragged the window already
        // follows the finger; the saved size lands on release.
        if (params != null && !popupResizing && applyPopupSize(style)) {
            if (!popupOpen) {
                placeByCentre(params, style.popupXFraction, style.popupYFraction)
                clampPopupOnScreen(params)
            } else {
                clampPopupOnScreen(params)
            }
            updateWindow(popupRoot, params, popupAdded)
            if (popupOpen) placeBubbleAtPopupCorner()
        }
        applyPopupBackground()
        applyTouchThrough()
        applyFonts()
        lyricRenderKey = ""
        refresh()
    }

    private fun applyPopupBackground() {
        // Frozen during a collapse; openPopup reapplies before the
        // card is seen again.
        if (popupClosing) {
            popupStyleDirty = true
            return
        }
        val root = popupRoot ?: return
        val style = FloatingLyricsPreferences.style.value
        val palette = palette(style)
        val glass = AppSettings.liquidGlass.value
        // Liquid glass on an overlay cannot sample the screen beneath
        // it, so it reads as a surface with a bright rim and a top
        // highlight, the island's honest version of the effect. The
        // surface itself stays near opaque: thinning it let chat
        // bubbles behind the card bleed through the lyrics. Only the
        // user's own opacity slider makes the card see through, and
        // the AMOLED default is fully opaque at the default 100%.
        val opacity = style.opacityPercent / 100f
        val glassFactor = when {
            !glass -> 1f
            style.background == FloatingBackground.AMOLED -> 1f
            else -> 0.96f
        }
        val surfaceAlpha = (opacity * glassFactor * 255f)
            .roundToInt().coerceIn(0, 255)
        val blurred = style.background == FloatingBackground.ARTWORK_BLUR &&
            artworkBitmap != null
        backgroundArt?.apply {
            visibility = if (blurred) View.VISIBLE else View.GONE
            if (blurred) {
                setImageBitmap(artworkBitmap)
                alpha = opacity
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val radius = 4f + style.blurPercent / 100f * 44f
                    setRenderEffect(
                        RenderEffect.createBlurEffect(
                            radius, radius, Shader.TileMode.CLAMP,
                        ),
                    )
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRenderEffect(null)
            }
        }
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (blurred) {
                // A dark veil over the blurred cover, heavier at the
                // foot where the words sit.
                intArrayOf(
                    ColorUtils.setAlphaComponent(
                        Color.BLACK, (surfaceAlpha * 0.45f).roundToInt(),
                    ),
                    ColorUtils.setAlphaComponent(
                        Color.BLACK, (surfaceAlpha * 0.78f).roundToInt(),
                    ),
                )
            } else if (style.background == FloatingBackground.AUTOMATIC_ARTWORK) {
                intArrayOf(
                    ColorUtils.setAlphaComponent(palette.background, surfaceAlpha),
                    ColorUtils.setAlphaComponent(
                        ColorUtils.blendARGB(palette.background, Color.BLACK, 0.45f),
                        surfaceAlpha,
                    ),
                )
            } else {
                intArrayOf(
                    ColorUtils.setAlphaComponent(palette.background, surfaceAlpha),
                    ColorUtils.setAlphaComponent(palette.background, surfaceAlpha),
                )
            },
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(26f).toFloat()
            if (glass) {
                setStroke(
                    dp(1f),
                    ColorUtils.setAlphaComponent(palette.onBackground, 90),
                )
            }
        }
        // Words and controls take the resolved palette at once.
        titleView?.setTextColor(palette.onBackground)
        artistView?.setTextColor(palette.muted)
        for (view in previousLyricViews) view.setTextColor(palette.muted)
        for (view in nextLyricViews) view.setTextColor(palette.muted)
        elapsedView?.setTextColor(palette.muted)
        remainingView?.setTextColor(palette.muted)
        seekView?.apply {
            trackColor = ColorUtils.setAlphaComponent(palette.onBackground, 64)
            progressColor = palette.onBackground
            invalidate()
        }
        for (button in listOf(
            previousButton, playPauseButton, nextButton,
            closeButton, settingsButton, settingsBackButton,
        )) {
            button?.setColorFilter(palette.onBackground)
        }
        settingsTitleView?.setTextColor(palette.onBackground)
        resizeHandle?.apply {
            dotColor = ColorUtils.setAlphaComponent(palette.onBackground, 150)
            activeDotColor = palette.onBackground
            invalidate()
        }
        updateLyricButtons()
    }

    /** The global lyric face, shared with the player and the studios. */
    private fun applyFonts() {
        if (destroyed) return
        if (popupClosing) {
            popupStyleDirty = true
            return
        }
        val (lyricFace, lyricFakeBold) =
            ImportedFonts.globalTypeface(context, 600)
        val (titleFace, _) = ImportedFonts.globalTypeface(context, 700)
        val (bodyFace, _) = ImportedFonts.globalTypeface(context, 400)
        lyricView?.apply {
            typeface = lyricFace
            paint.isFakeBoldText = lyricFakeBold
        }
        for (view in previousLyricViews) view.typeface = bodyFace
        for (view in nextLyricViews) view.typeface = bodyFace
        subLyricView?.typeface = bodyFace
        titleView?.typeface = titleFace
        artistView?.typeface = bodyFace
    }

    // ---- Playback ---------------------------------------------------------

    private fun prepareIfIdle() {
        val player = controller ?: return
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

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

    private fun refresh() {
        if (destroyed) return
        // A fold in flight is left entirely alone: the poll and
        // the player listener both land here, and anything they
        // repaint, relayout, remove or re-ask under the fade is a
        // frame the fade did not plan. A track change or a pause
        // during the fold is picked up by the first refresh after
        // it, a quarter of a second later at most.
        if (popupClosing) return
        val player = controller
        val item = player?.currentMediaItem
        val currentSong = item?.toSong()
        val mediaId = item?.mediaId
        playing = player?.playWhenReady == true &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        // The duration is settled before anything asks for lyrics
        // under it. Asked the other way round, a new track was
        // looked up under the previous track's length, which the
        // duration-matching sources rightly refused or matched to
        // a different recording, while the player asked under the
        // right one. The player's own length first and the
        // catalogue's where it has none yet, as the player asks.
        durationMs = player?.duration?.takeIf { it > 0L }
            ?: currentSong?.durationMillis()?.takeIf { it > 0L }
            ?: 0L
        val trackChanged = mediaId != song?.videoId
        if (trackChanged) {
            song = currentSong
            lyricRenderKey = ""
            if (mediaId != artworkForMediaId) {
                // The old cover stays until the new one lands, rather
                // than the popup blanking on every skip.
                loadArtworkIfNeeded(currentSong)
            }
        }
        // Asked on every refresh, guarded inside: a hit or a
        // lookup already running costs a key check, and a track
        // whose duration lands a beat after it, or whose last
        // lookup missed under a shorter length, is asked again
        // under the length now known instead of waiting for the
        // next track to be looked up at all.
        fetchLyricsIfNeeded(currentSong)
        if (trackChanged) ensureModeLines()

        val style = FloatingLyricsPreferences.style.value
        val hideForPause = style.hideWhenPaused && !playing
        if (hideForPause) {
            if (bubbleAdded) {
                removeWindow(bubbleRoot, bubbleAdded)
                bubbleAdded = false
            }
            if (popupAdded) {
                finishPopupImmediately()
            }
            return
        }
        if (!bubbleAdded) {
            bubbleAdded = addWindow(bubbleRoot, bubbleParams)
        }
        if (!popupOpen) return

        val palette = palette(style)
        titleView?.text = currentSong?.title
            ?: context.getString(R.string.widget_nothing_played)
        artistView?.text = currentSong?.artist.orEmpty()
        artistView?.visibility =
            if (currentSong?.artist.isNullOrBlank()) View.GONE else View.VISIBLE
        playPauseButton?.apply {
            setImageResource(MediaWidgetSnapshot.toggleIconRes(playing))
            contentDescription = context.getString(
                MediaWidgetSnapshot.toggleLabelRes(playing),
            )
            setColorFilter(palette.onBackground)
        }
        val positionMs = if (scrubbing && durationMs > 0L) {
            (scrubFraction * durationMs).toLong()
        } else {
            livePositionMs()
        }
        if (!scrubbing) anchorLyricPosition(positionMs, mediaId)
        if (!scrubbing) {
            seekView?.fraction = if (durationMs > 0L) {
                (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            } else {
                0f
            }
        }
        paintTimes(positionMs)
        updateLyricWindow(positionMs, palette)
    }

    /**
     * The playhead the player's own lyrics read. The controller
     * extrapolates from the last session state it was sent, and
     * periodic position updates are off, so through a tempo ease,
     * a stall or a crossfade its reading drifts from the song
     * and a boundary computed from it lands off the timestamp.
     * The service runs in this process, so its facade hands over
     * the delegate's live position, exactly as the player polls
     * it. The controller stays the fallback for the moments the
     * facade is absent or on another track.
     */
    private fun livePositionMs(): Long {
        val controllerPosition =
            controller?.currentPosition?.coerceAtLeast(0L) ?: 0L
        val live = StableSessionPlayer.running ?: return controllerPosition
        val expectedId = controller?.currentMediaItem?.mediaId
            ?: song?.videoId
            ?: return controllerPosition
        if (live.currentMediaItem?.mediaId != expectedId) {
            return controllerPosition
        }
        return live.currentPosition.coerceAtLeast(0L)
    }

    private fun anchorLyricPosition(positionMs: Long, mediaId: String?) {
        lyricAnchorPositionMs = positionMs
        lyricAnchorUptimeMs = SystemClock.uptimeMillis()
        lyricAnchorMediaId = mediaId
    }

    private fun playbackSpeed(): Float =
        controller?.playbackParameters?.speed?.takeIf { it > 0f } ?: 1f

    private fun paintTimes(positionMs: Long? = null) {
        val position = positionMs ?: if (scrubbing && durationMs > 0L) {
            (scrubFraction * durationMs).toLong()
        } else {
            livePositionMs()
        }
        elapsedView?.text = formatTime(position)
        remainingView?.text = if (durationMs > 0L) {
            "-" + formatTime((durationMs - position).coerceAtLeast(0L))
        } else {
            ""
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = ms / 1000L
        return "%d:%02d".format(Locale.ROOT, totalSeconds / 60L, totalSeconds % 60L)
    }

    private fun loadArtworkIfNeeded(forSong: Song?) {
        val id = forSong?.videoId ?: return
        val url = forSong.artworkAt(ARTWORK_PX) ?: forSong.thumbnailUrl ?: return
        artworkJob?.cancel()
        artworkJob = scope.launch {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(ARTWORK_PX)
                .allowHardware(false)
                .build()
            val result = runCatching {
                SingletonImageLoader.get(context).execute(request)
            }.getOrNull()
            val bitmap = (result as? SuccessResult)?.image?.toBitmap()
                ?: return@launch
            if (song?.videoId != id) return@launch
            artworkBitmap = bitmap
            artworkForMediaId = id
            artworkDominant = dominantColour(bitmap)
            if (popupClosing) {
                // Stored, not shown: swapping the cover inside a
                // fading card is a visible content change mid-fold.
                // The next open puts it on before the card is seen.
                popupStyleDirty = true
                return@launch
            }
            coverView?.setImageBitmap(bitmap)
            applyPopupBackground()
        }
    }

    /** The cover's average saturated colour, deepened by the palette. */
    private fun dominantColour(bitmap: Bitmap): Int {
        val sample = runCatching {
            Bitmap.createScaledBitmap(bitmap, 16, 16, true)
        }.getOrNull() ?: return Color.BLACK
        var red = 0L
        var green = 0L
        var blue = 0L
        var count = 0L
        for (x in 0 until sample.width) {
            for (y in 0 until sample.height) {
                val pixel = sample.getPixel(x, y)
                val max = maxOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
                val min = minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
                // Near-grey pixels say nothing about the cover's hue.
                if (max - min < 24) continue
                red += Color.red(pixel)
                green += Color.green(pixel)
                blue += Color.blue(pixel)
                count++
            }
        }
        if (count == 0L) return 0xFF1C1E24.toInt()
        return Color.rgb(
            (red / count).toInt(),
            (green / count).toInt(),
            (blue / count).toInt(),
        )
    }

    // ---- Lyrics -----------------------------------------------------------

    /**
     * What one lyrics lookup for [videoId] is made under: the
     * track and the settings that chose its answer, the player's
     * own lookup key in string form. The order and the syllable
     * preference pick a different answer from the same providers,
     * so a change in either is a new ask, as switching a source
     * on or off is, and switching synced lyrics off empties the
     * source set the way the player's lookup does.
     */
    private fun lyricsAskKey(videoId: String): String {
        val sources = if (AppSettings.syncedLyrics.value) {
            AppSettings.lyricsSources.value
        } else {
            emptySet()
        }
        return listOf(
            videoId,
            sources.map { it.name }.sorted().joinToString(","),
            AppSettings.lyricsSourceOrder.value.joinToString(",") { it.name },
            AppSettings.prioritizeSyllableSync.value.toString(),
        ).joinToString("|")
    }

    /** The ask the playing track's words are currently made under. */
    private fun currentAskKey(): String? = song?.videoId?.let(::lyricsAskKey)

    /** The playing track's words under the current ask, if landed. */
    private fun currentLines(): List<LyricLine>? =
        currentAskKey()?.let { linesByAsk[it] }

    /** Where a conversion is going, the player's target rule. */
    private fun conversionTarget(): String =
        AppSettings.translationLanguage.value
            .ifBlank { Locale.getDefault().toLanguageTag() }

    /**
     * A conversion's cache key: the ask its original was made
     * under, plus the target. The same original the player holds
     * converts through the same [LyricsTranslation] caches to the
     * same lines, timing included; a superseded original's
     * conversion is keyed away from its replacement.
     */
    private fun conversionKey(askKey: String): String =
        "$askKey|${conversionTarget()}"

    /** A lyric setting changed: the playing track is re-asked. */
    private fun onLyricsSettingsChanged() {
        if (destroyed) return
        lyricRenderKey = ""
        fetchLyricsIfNeeded(song)
        ensureModeLines()
        refresh()
    }

    /**
     * The player's lookup, asked from here only when the player
     * has not already answered it into the shared caches. The ask
     * is the player's exactly, field for field: the file's own
     * embedded words first, synced ones standing outright and
     * plain ones standing in until a source answers with timing;
     * then [LyricsRepository] with the same video id, title,
     * artist, album, duration, sources, order and syllable
     * preference. Same ask, same shared repository cache, same
     * lines, word timing and backing vocals included, whichever
     * surface asked first. Asking with anything less, no album, a
     * stale duration, no embedded pass, is a different question
     * and can earn a different recording's words, which is how
     * this popup once disagreed with the player on a Chinese
     * track the player had right.
     *
     * A hit is kept under its ask. A miss is not: it is retried
     * when the duration it was asked under changes or the popup
     * reopens ([forceRetry]), landing on the repository cache if
     * the player has since found the words, and otherwise racing
     * the same sources in the same order the player would.
     */
    private fun fetchLyricsIfNeeded(forSong: Song?, forceRetry: Boolean = false) {
        val id = forSong?.videoId ?: return
        val sources = if (AppSettings.syncedLyrics.value) {
            AppSettings.lyricsSources.value
        } else {
            emptySet()
        }
        // Switched off, or every source unticked: nothing to look
        // up, embedded words included, exactly as the player
        // drops its lyric strip rather than reporting no lyrics.
        // The ask key carries the empty set, so words landed
        // under the old settings stop showing at once.
        if (sources.isEmpty()) return
        val askKey = lyricsAskKey(id)
        if (askKey in lyricsInFlight) return
        // The player's duration rule: the player's own length for
        // the track it is playing, the catalogue's where it has
        // none yet. Never a length left over from another track.
        val duration = (if (song?.videoId == id) {
            controller?.duration?.takeIf { it > 0L }
        } else {
            null
        }) ?: forSong.durationMillis().takeIf { it > 0L } ?: 0L
        val missedUnder = lyricsMissedUnder[askKey]
        if (missedUnder == null && linesByAsk.containsKey(askKey)) return
        if (!forceRetry && missedUnder != null &&
            (duration <= 0L || duration == missedUnder)
        ) {
            return
        }
        // The duration lands a beat after the track, and a
        // database match needs it. With no file to read either,
        // wait for it rather than claiming the lookup: refresh
        // asks again on every poll, so the ask goes out under the
        // real length the moment it lands, as the player's does.
        if (duration <= 0L && forSong.localUri == null) return
        lyricsInFlight += askKey
        val localUri = forSong.localUri
        lyricsJob = scope.launch {
            var embeddedPlain: List<LyricLine>? = null
            if (localUri != null) {
                EmbeddedLyrics.forUri(context, localUri)
                    ?.let { embedded ->
                        // Shown at once, as the player shows them.
                        // Synced words from the file are the
                        // answer outright; plain words stand in
                        // until a source answers with timing,
                        // because ending the lookup on them would
                        // cost the file the synced lyrics it had.
                        linesByAsk[askKey] = embedded
                        if (EmbeddedLyrics.isSynced(embedded)) {
                            lyricsInFlight -= askKey
                            lyricsMissedUnder.remove(askKey)
                            if (song?.videoId == id) {
                                lyricRenderKey = ""
                                ensureModeLines()
                                refresh()
                            }
                            return@launch
                        }
                        embeddedPlain = embedded
                    }
                // The plain words stand in from this frame, not
                // from whenever the network half answers.
                if (embeddedPlain != null && song?.videoId == id) {
                    lyricRenderKey = ""
                    refresh()
                }
            }
            if (duration <= 0L) {
                // The file's plain words are showing; the network
                // half waits for a length to match under, and the
                // miss record is what lets refresh re-ask then.
                lyricsInFlight -= askKey
                lyricsMissedUnder[askKey] = duration
                if (song?.videoId == id) {
                    lyricRenderKey = ""
                    ensureModeLines()
                    refresh()
                }
                return@launch
            }
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    LyricsRepository.lyrics(
                        videoId = id,
                        title = forSong.title,
                        artist = forSong.artist,
                        durationMs = duration,
                        album = forSong.albumName,
                        sources = sources,
                        order = AppSettings.lyricsSourceOrder.value,
                        prioritizeSyllableSync =
                            AppSettings.prioritizeSyllableSync.value,
                    )?.lines
                }.getOrNull()
            }
            lyricsInFlight -= askKey
            // The file's own words beat a stranger's untimed copy;
            // only timing displaces them. The player's rule.
            val selected = found?.takeIf {
                embeddedPlain == null || EmbeddedLyrics.isSynced(it)
            } ?: embeddedPlain
            when {
                selected == null -> {
                    linesByAsk.remove(askKey)
                    lyricsMissedUnder[askKey] = duration
                }
                // Plain words alone, from the file or a source,
                // are shown but not settled: a timed answer may
                // still land in the shared cache from the player,
                // and reopening or a new duration re-asks for it.
                !EmbeddedLyrics.isSynced(selected) -> {
                    linesByAsk[askKey] = selected
                    lyricsMissedUnder[askKey] = duration
                }
                else -> {
                    linesByAsk[askKey] = selected
                    lyricsMissedUnder.remove(askKey)
                }
            }
            if (song?.videoId == id) {
                lyricRenderKey = ""
                ensureModeLines()
                refresh()
            }
        }
    }

    private fun toggleLyricMode(mode: AmbientLyricMode) {
        lyricMode = if (lyricMode == mode) AmbientLyricMode.ORIGINAL else mode
        AmbientPreferences.setLyricMode(context, lyricMode)
        // A fresh tap is a fresh ask: a conversion that failed before
        // may succeed now.
        val askKey = currentAskKey()
        if (askKey != null) {
            modeAttempted.removeAll { it.contains("|$askKey|") }
        }
        lyricRenderKey = ""
        // The converted line's room is reserved in the line
        // count's chrome while a conversion mode is on, so the
        // card keeps the height the listener set and simply
        // shows one context row fewer if it must, the sung line
        // keeping its row and the foot never clipped.
        updateLyricButtons()
        ensureModeLines()
        refresh()
    }

    /**
     * Translated or romanized lines for the playing track, from the
     * same engine and caches the player and ambient use, over the
     * same original lines the player holds. The original always
     * stands; the conversion hangs underneath it, swept in
     * proportion. A lyric already in Latin script, one already in the
     * target language, or a failed fetch leaves the original alone
     * and puts the button out rather than leaving it lit over a line
     * that never arrives.
     */
    private fun ensureModeLines() {
        if (lyricMode == AmbientLyricMode.ORIGINAL) {
            modeLoading = false
            updateLyricButtons()
            return
        }
        val id = song?.videoId ?: return
        val askKey = lyricsAskKey(id)
        val key = conversionKey(askKey)
        val cache = if (lyricMode == AmbientLyricMode.ROMANIZED) {
            romanizedByAsk
        } else {
            translatedByAsk
        }
        if (cache.containsKey(key)) {
            modeLoading = false
            lyricRenderKey = ""
            updateLyricButtons()
            return
        }
        val original = linesByAsk[askKey]
        if (original.isNullOrEmpty()) {
            modeLoading = false
            fetchLyricsIfNeeded(song)
            updateLyricButtons()
            return
        }
        // Plain words standing in for a timed answer still to
        // land are not converted: the conversion is keyed by the
        // ask, and one made over the plain copy would be served
        // under the timed lines that replace it, indexed against
        // words it was never made from. The fetch's completion
        // asks again once timing lands.
        if (!EmbeddedLyrics.isSynced(original)) {
            modeLoading = false
            updateLyricButtons()
            return
        }
        val attemptKey = "$lyricMode|$key"
        if (attemptKey in modeAttempted) {
            modeLoading = false
            updateLyricButtons()
            return
        }
        modeAttempted += attemptKey
        modeLoading = true
        updateLyricButtons()
        val mode = lyricMode
        val target = conversionTarget()
        modeJob?.cancel()
        modeJob = scope.launch {
            val converted: List<LyricLine>? = withContext(Dispatchers.IO) {
                runCatching {
                    when (mode) {
                        AmbientLyricMode.ROMANIZED ->
                            when (val result =
                                LyricsTranslation.romanize(id, original, target)) {
                                is LyricsTranslation.RomanizationResult.Romanized ->
                                    result.lines
                                else -> null
                            }
                        AmbientLyricMode.TRANSLATED ->
                            when (val result =
                                LyricsTranslation.translate(id, original, target)) {
                                is LyricsTranslation.Result.Translated -> result.lines
                                else -> null
                            }
                        AmbientLyricMode.ORIGINAL -> null
                    }
                }.getOrNull()
            }
            if (converted != null) cache[key] = converted
            // A settings change mid-conversion keys the result
            // away from the words now showing; it is kept under
            // its own ask and never repainted over them.
            if (song?.videoId != id || lyricMode != mode ||
                currentAskKey() != askKey
            ) {
                return@launch
            }
            modeLoading = false
            if (converted == null) {
                lyricMode = AmbientLyricMode.ORIGINAL
                AmbientPreferences.setLyricMode(context, lyricMode)
            }
            lyricRenderKey = ""
            updateLyricButtons()
            refresh()
        }
    }

    /** Both lyric buttons' lit state and spoken labels follow the mode. */
    private fun updateLyricButtons() {
        if (popupClosing) {
            // A conversion landing mid-fold must not repaint the
            // buttons inside the fading card.
            popupStyleDirty = true
            return
        }
        val palette = palette(FloatingLyricsPreferences.style.value)
        val key = "$lyricMode|$modeLoading|" +
            "${palette.onBackground}|${palette.muted}"
        if (key == lyricButtonsKey) return
        lyricButtonsKey = key
        translateButton?.apply {
            setColorFilter(
                if (lyricMode == AmbientLyricMode.TRANSLATED) {
                    palette.onBackground
                } else {
                    palette.muted
                },
            )
            alpha = if (modeLoading &&
                lyricMode == AmbientLyricMode.TRANSLATED
            ) {
                0.55f
            } else {
                1f
            }
            contentDescription = context.getString(
                when {
                    modeLoading && lyricMode == AmbientLyricMode.TRANSLATED ->
                        R.string.floating_lyrics_loading
                    lyricMode == AmbientLyricMode.TRANSLATED ->
                        R.string.floating_translate_on
                    else -> R.string.floating_translate_off
                },
            )
        }
        romanizeButton?.apply {
            setColorFilter(
                if (lyricMode == AmbientLyricMode.ROMANIZED) {
                    palette.onBackground
                } else {
                    palette.muted
                },
            )
            alpha = if (modeLoading &&
                lyricMode == AmbientLyricMode.ROMANIZED
            ) {
                0.55f
            } else {
                1f
            }
            contentDescription = context.getString(
                when {
                    modeLoading && lyricMode == AmbientLyricMode.ROMANIZED ->
                        R.string.floating_lyrics_loading
                    lyricMode == AmbientLyricMode.ROMANIZED ->
                        R.string.floating_romanize_on
                    else -> R.string.floating_romanize_off
                },
            )
        }
    }

    /** System font scale, bounded the way the card's measure is. */
    private fun lyricFontScale(): Float {
        val metrics = context.resources.displayMetrics
        return if (metrics.density > 0f) {
            (metrics.scaledDensity / metrics.density).coerceIn(0.85f, 1.6f)
        } else {
            1f
        }
    }

    /**
     * Height of one context row, scaled by the system font size:
     * 31dp for the 18sp words, a pitch of about one and three
     * quarter times the type size, roomy without drifting apart. The
     * glyphs centre in the row, so the pitch is the row height
     * itself and the line count divides by exactly this.
     */
    private fun lyricRowHeightDp(): Float = 31f * lyricFontScale()

    /**
     * The sung line's fixed row: two lines of 24sp at the 1.18
     * leading the view is set with need about 57dp font-scaled,
     * so 72 holds a wrapped line whole with the same breathing
     * room the context rows get, and a single line centres in it
     * without the row shrinking around it.
     */
    private fun activeRowHeightDp(): Float = 72f * lyricFontScale()

    /** The conversion line's fixed row under the sung line. */
    private fun subRowHeightDp(): Float = 20f * lyricFontScale()

    /**
     * Everything in the card that is not a context row, in dp,
     * measured from the layout itself: content padding 14 + 12,
     * header 52, seek bar 28 with its 8 top margin, the times row
     * about 15, the lyric column's 10 top margin, the bottom row
     * 40 with its 8 top margin, then the sung line's fixed row
     * and, while a conversion mode is on, the conversion row and
     * the matching top padding that keeps the pair from pushing
     * the sung line down its resting row. The fixed part is
     * rounded up a little past the layout's own sum, so the
     * division below always leaves slack rather than borrowing
     * it: the context rows are fixed-height at exactly
     * [lyricRowHeightDp], the block of lines always fits the
     * lyric area whole, and the sung line keeps the row
     * [layoutLyricRows] split for it at the start, middle and
     * end of the song.
     */
    private fun lyricChromeHeightDp(): Float {
        val conversion = if (lyricMode == AmbientLyricMode.ORIGINAL) {
            0f
        } else {
            2f * subRowHeightDp()
        }
        return 197f + activeRowHeightDp() + conversion
    }

    /**
     * How many original lines the card shows at its current
     * height: the height available to context rows, which is the
     * popup's height less the chrome around them, divided by one
     * fixed row's height and rounded down, so every row shown
     * fits whole and none is clipped by the foot or the header.
     * Rows are earned one at a time as the card grows; the split
     * around the sung line is [layoutLyricRows]'s, not this
     * count's. There is no cap; the rows keep coming for as tall
     * as the card is dragged, and the pools grow to hold them. A
     * wrapping card, one that has never been resized, rests at
     * three and wraps to fit them. An explicit height too short
     * for three, a large system font on a card sized under a
     * smaller one, shows the sung line and what fits rather than
     * three rows overflowing. Width earns nothing: dragging
     * wider alone does not add lines or force the card taller
     * behind the listener's back.
     */
    private fun lyricLineCount(): Int {
        val params = popupParams
        val heightDp = if (params != null && params.height > 0) {
            pxToDp(params.height)
        } else {
            FloatingLyricsPreferences.style.value.heightDp
        }
        if (heightDp <= 0) return 3
        val availableDp = heightDp - lyricChromeHeightDp()
        val contextRows = floor(availableDp / lyricRowHeightDp()).toInt()
        return (contextRows + 1).coerceAtLeast(1)
    }

    /** Repaints the lyric window for the size the drag just set. */
    private fun refreshLyricsForSize() {
        if (!popupOpen || popupClosing) return
        // Only a count change repaints; repainting every lyric row
        // on every move of the drag would thrash the layout the
        // finger is resizing.
        val count = lyricLineCount()
        if (count == lastLyricLineCount) return
        lastLyricLineCount = count
        lyricRenderKey = ""
        val positionMs = livePositionMs()
        anchorLyricPosition(positionMs, song?.videoId)
        updateLyricWindow(
            positionMs,
            palette(FloatingLyricsPreferences.style.value),
        )
    }

    /**
     * While a conversion hangs under the sung line, the lyric
     * column takes the same height as top padding, so the sung
     * line itself, not the pair, keeps its resting row.
     */
    private fun applyLyricConversionPadding() {
        val top = if (lyricMode == AmbientLyricMode.ORIGINAL) {
            0
        } else {
            dp(subRowHeightDp())
        }
        lyricContainer?.let { container ->
            if (container.paddingTop != top) {
                container.setPadding(0, top, 0, 0)
            }
        }
    }

    /**
     * The karaoke window: the card's rows split around the sung
     * line by [layoutLyricRows], fewer blurred lines before it
     * than after it so it rests above the middle, lit word by
     * word where the provider timed the words, the converted
     * line swept underneath it in proportion. Without synced
     * lines the session's own current line stands in the same
     * resting row, and without that the popup says so plainly.
     */
    private fun updateLyricWindow(positionMs: Long, palette: FloatingPalette) {
        // Frozen while folding; the next open repaints.
        if (popupClosing) return
        val id = song?.videoId
        val askKey = currentAskKey()
        val lines = currentLines()
            ?.withIndex()
            ?.filter { it.value.text.isNotBlank() }
            .orEmpty()
        if (lines.isEmpty() || lines.none { it.value.timeMs > 0L }) {
            stopKaraokeSweep()
            cancelLyricLineTransition()
            lastSungAskKey = null
            lastSungIndex = -1
            val snapshotLine = MediaWidgetSnapshot.load(context)
                .takeIf { it.mediaId == id }
                ?.lyricLine
                .orEmpty()
            val text = snapshotLine.ifBlank {
                context.getString(
                    if (askKey != null && askKey in lyricsInFlight) {
                        R.string.floating_lyrics_loading
                    } else {
                        R.string.floating_no_lyrics
                    },
                )
            }
            val totalLines = lyricLineCount()
            lastLyricLineCount = totalLines
            val key = "single|$askKey|$text|$totalLines"
            if (key == lyricRenderKey) return
            lyricRenderKey = key
            layoutLyricRows(totalLines)
            for (view in previousLyricViews) view.setContextText("")
            lyricView?.apply {
                setTextColor(palette.onBackground)
                this.text = text
            }
            subLyricView?.visibility = if (
                lyricMode == AmbientLyricMode.ORIGINAL
            ) {
                View.GONE
            } else {
                View.VISIBLE
            }
            if (lyricMode != AmbientLyricMode.ORIGINAL) {
                subLyricView?.text = ""
            }
            applyLyricConversionPadding()
            for (view in nextLyricViews) view.setContextText("")
            return
        }
        val sungAtMs = positionMs + AppSettings.lyricsOffsetMs.value
        var current = lines.indexOfLast { it.value.timeMs <= sungAtMs }
        if (current < 0) current = 0
        val sung = lines[current].value
        scheduleLyricBoundary(
            askKey,
            lines,
            current,
            sungAtMs,
            eligible = lyricScrollOffsetLines == 0f && !lyricTouchDown,
        )
        val subLines = when (lyricMode) {
            AmbientLyricMode.ORIGINAL -> null
            AmbientLyricMode.ROMANIZED ->
                askKey?.let { romanizedByAsk[conversionKey(it)] }
            AmbientLyricMode.TRANSLATED ->
                askKey?.let { translatedByAsk[conversionKey(it)] }
        }
        val sub = subLines
            ?.getOrNull(lines[current].index)
            ?.takeIf { it.text.isNotBlank() && it.text.differsFrom(sung.text) }
            ?.takeIf {
                (current + lyricScrollOffsetLines.roundToInt())
                    .coerceIn(0, lines.lastIndex) == current
            }
        val sweep = sung.isWordSynced || sung.timingSource?.isWordSynced == true
        val revealed = if (sweep) sung.revealedChars(sungAtMs) else -1f
        val subRevealed = if (sweep && sub != null) {
            sub.revealedChars(sungAtMs)
        } else {
            -1f
        }
        val totalLines = lyricLineCount()
        lastLyricLineCount = totalLines
        // The browsed centre: the sung line shifted by the manual
        // scroll, clamped to the song. At rest the offset is zero
        // and the sung line itself stands in the resting row.
        val centre = (current + lyricScrollOffsetLines.roundToInt())
            .coerceIn(0, lines.lastIndex)
        val centreLine = lines[centre].value
        // The frame clock owns the sweep while the sung line rests
        // in its row and the song is playing. Synced here, before
        // the render key can return early, so closing the settings
        // panel or coming home from a browse restarts it on the
        // next poll even when nothing else about the window moved.
        val sweepOnFrameClock = sweep && playing && popupOpen &&
            !popupClosing && !scrubbing && !settingsOpen &&
            centre == current && lyricScrollOffsetLines == 0f
        syncKaraokeSweep(
            line = if (sweepOnFrameClock) sung else null,
            subLine = if (sweepOnFrameClock) sub else null,
            palette = palette,
            sungAtMs = sungAtMs,
        )
        // While the frame clock sweeps, the lit fraction stays out
        // of the key: the poll repainting it at sample precision
        // would step the light back to the sample between frames,
        // which is the jitter itself. The key still carries the
        // line, the centre, the row count and the conversion, so
        // every structural change repaints here exactly as before,
        // and off the frame clock (paused, scrubbing, browsed,
        // settings open) the fraction returns to the key so those
        // paints still track the playhead at poll precision.
        val key = if (sweepOnFrameClock) {
            "window|$askKey|$lyricMode|$current|$centre|$totalLines|" +
                "${sung.text}|${sub?.text}"
        } else {
            "window|$askKey|$lyricMode|$current|$centre|$totalLines|${sung.text}|" +
                "${revealed.toInt()}|${((revealed % 1f) * 4f).toInt()}|" +
                "${sub?.text}|${subRevealed.toInt()}|" +
                "${((subRevealed % 1f) * 4f).toInt()}"
        }
        if (key == lyricRenderKey) return
        lyricRenderKey = key
        val (beforeCount, afterCount) = layoutLyricRows(totalLines)
        // Above the resting row, oldest first, ending with the
        // line directly before it. Rows past the song's start
        // stay empty and keep their height, so the resting row
        // holds from the first line on and the window does not
        // jump as the song gets under way.
        val firstShown = previousLyricViews.size - beforeCount
        for (index in 0 until beforeCount) {
            previousLyricViews[firstShown + index].setContextText(
                lines.getOrNull(centre - beforeCount + index)
                    ?.value?.text.orEmpty(),
            )
        }
        // The resting row carries the karaoke sweep only while it
        // is the sung line; browsed away, it shows the line the
        // finger brought there, plain, until the window comes home.
        // On the frame clock this structural repaint paints where
        // the sweep already stands, not back at the poll's sample,
        // so a resize or a conversion landing mid-line cannot step
        // the light backwards for a frame.
        val paintedSungAtMs = if (sweepOnFrameClock &&
            !karaokeDisplayedSungAtMs.isNaN()
        ) {
            karaokeDisplayedSungAtMs.roundToLong()
        } else {
            sungAtMs
        }
        lyricView?.text = when {
            centre != current -> centreLine.text
            sweep -> karaokeText(
                sung,
                if (sweepOnFrameClock) {
                    sung.revealedChars(paintedSungAtMs)
                } else {
                    revealed
                },
                palette,
            )
            else -> sung.text
        }
        lyricView?.setTextColor(palette.onBackground)
        applyLyricConversionPadding()
        subLyricView?.apply {
            // Reserved while a conversion mode is on, empty or not,
            // so the sung line never shifts as conversions land.
            visibility = if (lyricMode == AmbientLyricMode.ORIGINAL) {
                View.GONE
            } else {
                View.VISIBLE
            }
            text = when {
                sub == null -> ""
                sweep -> karaokeText(
                    sub,
                    if (sweepOnFrameClock) {
                        sub.revealedChars(paintedSungAtMs)
                    } else {
                        subRevealed
                    },
                    palette,
                )
                else -> sub.text
            }
            setTextColor(palette.muted)
        }
        // Below the sung line and its conversion, in order. Rows
        // past the song's end stay empty and keep their height,
        // so the resting row never shifts as lines run out at
        // the end of the song either.
        for (index in 0 until afterCount) {
            nextLyricViews[index].setContextText(
                lines.getOrNull(centre + 1 + index)?.value?.text.orEmpty(),
            )
        }
        // A natural step to the next line completes the roll the
        // anticipation began; anything else (a seek, a track
        // change, a fresh lookup, browsing by hand) lands plain,
        // exactly where it should be, with no motion invented
        // for a jump the listener made. The new line is already
        // painted above, at its own timestamp, and the settle is
        // applied in this same frame, never held back to the
        // next one.
        val naturalStep = playing && !scrubbing && popupOpen &&
            centre == current && lyricScrollOffsetLines == 0f &&
            !lyricTouchDown &&
            sungAtMs >= sung.timeMs &&
            lastSungAskKey == askKey && current == lastSungIndex + 1
        lastSungAskKey = askKey
        lastSungIndex = if (sungAtMs < lines.first().value.timeMs) {
            -1
        } else {
            current
        }
        if (naturalStep) onNaturalLyricStep(askKey, current, sung, sungAtMs)
    }

    /**
     * Arms the next line change on its own timestamp. The
     * karaoke poll alone quantises a change to its interval, so
     * the boundary and the anticipation that leads into it are
     * posted at exact uptime instants computed from the anchored
     * playhead extrapolated to now, and re-armed on every poll:
     * a stall, a speed change or an ageing sample moves the
     * boundary within one poll instead of leaving a timer set
     * seconds earlier to fire where the line no longer is. The
     * poll stays the fallback for seeks and pauses. The
     * anticipation only runs for the natural step it belongs
     * to, at rest in the window; a browsed window, a seek or a
     * fresh lookup gets the exact swap with no motion invented
     * for it, and the first line, already standing in the
     * resting row before its timestamp, gets no anticipation.
     */
    private fun scheduleLyricBoundary(
        askKey: String?,
        lines: List<IndexedValue<LyricLine>>,
        current: Int,
        sungAtMs: Long,
        eligible: Boolean,
    ) {
        val nextIndex = if (sungAtMs < lines.first().value.timeMs) {
            0
        } else {
            current + 1
        }
        val next = lines.getOrNull(nextIndex)?.value
        if (!playing || !popupOpen || scrubbing || next == null) {
            val paused = !playing && popupOpen && !scrubbing && next != null
            cancelLyricBoundary()
            when {
                // A pause mid-anticipation eases the window back
                // to rest; anything else that ends the step, a
                // scrub, the card going away, lands plain. A
                // settle already under way finishes through a
                // pause, as it should, and only a scrub or the
                // card going away cuts it.
                lyricRollPhase == LYRIC_ROLL_PRE && paused ->
                    startLyricRollReturn()
                lyricRollPhase == LYRIC_ROLL_PRE ->
                    cancelLyricLineTransition()
                lyricRollPhase == LYRIC_ROLL_POST &&
                    (scrubbing || !popupOpen) ->
                    cancelLyricLineTransition()
            }
            return
        }
        val speed = playbackSpeed()
        val now = SystemClock.uptimeMillis()
        val sungAtNow = extrapolatedSungAtMs(sungAtMs, now, speed)
        val remainingMs = ((next.timeMs - sungAtNow) / speed).roundToLong()
        if (remainingMs <= 0L) {
            // At or past the boundary in extrapolated time while
            // the painted line has not stepped yet, a rounding
            // sample or a stall the anchor has not caught. The
            // roll frame, if one is running, refreshes until the
            // live playhead crosses; otherwise the poll does,
            // and the settle is anchored to the timestamp either
            // way, so no timer is armed into the past here.
            cancelLyricBoundary()
            return
        }
        val key = "$askKey|$nextIndex|${next.timeMs}"
        if (lyricRollPhase == LYRIC_ROLL_PRE &&
            (lyricRollAskKey != askKey || lyricRollKey != key || !eligible)
        ) {
            // The step this anticipation belonged to is gone, a
            // seek, a skip, new words or a finger browsing away.
            cancelLyricLineTransition()
        }
        val boundaryUptimeMs = now + remainingMs
        val intervalMs = if (nextIndex > current) {
            ((next.timeMs - lines[current].value.timeMs) / speed)
                .roundToLong()
        } else {
            0L
        }
        // Anticipation takes at most the last two fifths of the
        // line being sung, so a fast line is not still settling
        // from the last change when the next one starts to lean
        // in, and never more than its full span on a slow one.
        val preMs = when {
            nextIndex == 0 -> 0L
            intervalMs <= 0L -> LYRIC_ROLL_PRE_MS
            else -> minOf(LYRIC_ROLL_PRE_MS, (intervalMs * 2L / 5L)
                .coerceAtLeast(1L))
        }
        lyricBoundaryKey = key
        lyricBoundaryAskKey = askKey
        lyricBoundaryNextIndex = nextIndex
        lyricBoundaryUptimeMs = boundaryUptimeMs
        lyricBoundaryPreMs = preMs
        if (lyricRollPhase == LYRIC_ROLL_PRE && lyricRollKey == key) {
            if (abs(boundaryUptimeMs - lyricRollBoundaryUptimeMs) > 2L) {
                lyricRollBoundaryUptimeMs = boundaryUptimeMs
            }
            if (remainingMs > lyricRollPreMs + LYRIC_ROLL_RETURN_LEAD_MS) {
                // The boundary has moved well away again, a
                // stall or a seek back inside the same line. The
                // window eases home and anticipates afresh when
                // the timestamp is truly near.
                startLyricRollReturn()
            }
        }
        handler.removeCallbacks(lyricBoundary)
        handler.removeCallbacks(lyricAnticipation)
        handler.postAtTime(lyricBoundary, boundaryUptimeMs)
        val natural = eligible && preMs > 0L &&
            lastSungAskKey == askKey && lastSungIndex == current
        if (natural &&
            !(lyricRollPhase == LYRIC_ROLL_PRE && lyricRollKey == key)
        ) {
            val anticipationAtMs = boundaryUptimeMs - preMs
            if (anticipationAtMs <= now) {
                handler.post(lyricAnticipation)
            } else {
                handler.postAtTime(lyricAnticipation, anticipationAtMs)
            }
        }
    }

    /** The sung time extrapolated from the anchored sample to now. */
    private fun extrapolatedSungAtMs(
        sungAtMs: Long,
        nowUptimeMs: Long,
        speed: Float,
    ): Long {
        if (lyricAnchorPositionMs < 0L ||
            lyricAnchorMediaId != song?.videoId
        ) {
            return sungAtMs
        }
        val ageMs = nowUptimeMs - lyricAnchorUptimeMs
        if (ageMs < 0L || ageMs > 1_500L) return sungAtMs
        return lyricAnchorPositionMs + AppSettings.lyricsOffsetMs.value +
            (ageMs * speed).roundToLong()
    }

    private fun cancelLyricBoundary() {
        handler.removeCallbacks(lyricBoundary)
        handler.removeCallbacks(lyricAnticipation)
        lyricBoundaryKey = null
        lyricBoundaryAskKey = null
        lyricBoundaryNextIndex = -1
        lyricBoundaryUptimeMs = 0L
        lyricBoundaryPreMs = 0L
    }

    /**
     * Begins the anticipation: from wherever the window stands,
     * at rest or still settling from a fast previous line, it
     * eases up toward the boundary with a cubic ease in, slow
     * off the mark and gathering pace, while the sung line
     * yields a little of its strength. The span is whatever is
     * truly left before the timestamp, scaled down on a short
     * line or a late discovery, so the motion always starts
     * from rest and always lands on the boundary rather than
     * jumping to where a fixed duration says it should be.
     */
    private fun startLyricRoll() {
        if (destroyed || !popupOpen || popupClosing || !playing ||
            scrubbing || lyricScrollOffsetLines != 0f || lyricTouchDown
        ) {
            return
        }
        val key = lyricBoundaryKey ?: return
        if (lyricRollPhase == LYRIC_ROLL_PRE && lyricRollKey == key) return
        if (lyricBoundaryNextIndex <= 0) return
        val container = lyricContainer ?: return
        val remainingMs = lyricBoundaryUptimeMs - SystemClock.uptimeMillis()
        if (remainingMs <= 0L) return
        lyricRollPhase = LYRIC_ROLL_PRE
        lyricRollKey = key
        lyricRollAskKey = lyricBoundaryAskKey
        lyricRollNextIndex = lyricBoundaryNextIndex
        lyricRollBoundaryUptimeMs = lyricBoundaryUptimeMs
        lyricRollPreMs = minOf(lyricBoundaryPreMs, remainingMs)
            .coerceAtLeast(1L)
        lyricRollPreProgress = 0f
        lyricRollStartY = container.translationY
        lyricRollStartAlpha = (lyricView?.alpha ?: 1f)
            .coerceIn(LYRIC_ROLL_MIN_ALPHA, 1f)
        postLyricRollFrame()
    }

    /**
     * The words have swapped on their timestamp. The settle is
     * applied in this same frame from the boundary clock: the
     * window stands only the short post span below its resting
     * rows, the new line near full strength, easing out to rest
     * with the pace the anticipation arrived with, so the
     * velocity carries through the swap instead of starting
     * from a standstill at full pace the way a roll begun on
     * the timestamp does. A step discovered late, the first
     * line or a boundary the poll reached first, settles from
     * where the timestamp says it already is, and one reached
     * after the settle would have ended lands at rest.
     */
    private fun onNaturalLyricStep(
        askKey: String?,
        current: Int,
        sung: LyricLine,
        sungAtMs: Long,
    ) {
        val now = SystemClock.uptimeMillis()
        if (lyricRollAskKey == askKey && lyricRollNextIndex == current &&
            (lyricRollPhase == LYRIC_ROLL_PRE ||
                lyricRollPhase == LYRIC_ROLL_POST)
        ) {
            if (lyricRollPhase == LYRIC_ROLL_PRE) {
                lyricRollPhase = LYRIC_ROLL_POST
                lyricRollPostStartAlpha = (lyricView?.alpha
                    ?: LYRIC_ROLL_MIN_ALPHA)
                    .coerceIn(LYRIC_ROLL_MIN_ALPHA, 1f)
                // A swap the live playhead made ahead of the
                // estimate settles from now, not from a boundary
                // still in the future.
                if (lyricRollBoundaryUptimeMs > now) {
                    lyricRollBoundaryUptimeMs = now
                }
            }
            applyLyricRollPost(now)
            postLyricRollFrame()
            return
        }
        val elapsedMs = ((sungAtMs - sung.timeMs) / playbackSpeed())
            .roundToLong()
        if (elapsedMs < 0L || elapsedMs >= LYRIC_ROLL_POST_MS) {
            // Land at rest without touching the next boundary,
            // which this same refresh has just armed.
            lyricRollPhase = LYRIC_ROLL_NONE
            lyricRollKey = null
            restLyricWindow()
            return
        }
        lyricRollPhase = LYRIC_ROLL_POST
        lyricRollKey = "$askKey|$current|${sung.timeMs}"
        lyricRollAskKey = askKey
        lyricRollNextIndex = current
        lyricRollBoundaryUptimeMs = now - elapsedMs
        lyricRollPostStartAlpha = (lyricView?.alpha ?: 1f)
            .coerceIn(LYRIC_ROLL_MIN_ALPHA, 1f)
        applyLyricRollPost(now)
        postLyricRollFrame()
    }

    /**
     * One frame of the roll, read off the boundary clock. In
     * anticipation the progress never runs backwards: a
     * boundary pushed later by a stall holds the window where
     * it leaned to until the timestamp catches up, instead of
     * sinking back and leaning in twice. At the boundary the
     * refresh swaps the words and the settle takes over in the
     * same frame; while the card folds the trajectory simply
     * runs out by the clock, touching nothing else, and the
     * first refresh after the fold paints wherever the song is.
     */
    private fun onLyricRollFrame() {
        lyricRollFramePosted = false
        if (destroyed || lyricRollPhase == LYRIC_ROLL_NONE) return
        if (lyricContainer == null) {
            lyricRollPhase = LYRIC_ROLL_NONE
            return
        }
        val now = SystemClock.uptimeMillis()
        when (lyricRollPhase) {
            LYRIC_ROLL_PRE -> {
                val remainingMs = lyricRollBoundaryUptimeMs - now
                if (remainingMs > 0L) {
                    applyLyricRollPre(remainingMs)
                } else if (popupOpen && !popupClosing) {
                    refresh()
                    when (lyricRollPhase) {
                        LYRIC_ROLL_POST -> applyLyricRollPost(now)
                        LYRIC_ROLL_PRE -> {
                            val pushedMs = lyricRollBoundaryUptimeMs - now
                            if (pushedMs > 0L) {
                                applyLyricRollPre(pushedMs)
                            } else if (now - lyricRollBoundaryUptimeMs >
                                LYRIC_ROLL_SWAP_WAIT_MS
                            ) {
                                startLyricRollReturn()
                            } else {
                                // The live playhead has not crossed
                                // yet. Hold the lean and ask again
                                // next frame rather than swapping
                                // the words ahead of the song.
                                lyricRollPreProgress = 1f
                                applyLyricRollPre(0L)
                            }
                        }
                        LYRIC_ROLL_RETURN -> applyLyricRollReturn(now)
                    }
                } else if (popupClosing) {
                    lyricRollPhase = LYRIC_ROLL_POST
                    lyricRollPostStartAlpha = (lyricView?.alpha
                        ?: LYRIC_ROLL_MIN_ALPHA)
                        .coerceIn(LYRIC_ROLL_MIN_ALPHA, 1f)
                    applyLyricRollPost(now)
                } else {
                    cancelLyricLineTransition()
                    return
                }
            }
            LYRIC_ROLL_POST -> applyLyricRollPost(now)
            LYRIC_ROLL_RETURN -> applyLyricRollReturn(now)
        }
        postLyricRollFrame()
    }

    private fun applyLyricRollPre(remainingMs: Long) {
        val container = lyricContainer ?: return
        val computed = (1f - remainingMs.toFloat() /
            lyricRollPreMs.toFloat()).coerceIn(0f, 1f)
        if (computed > lyricRollPreProgress) {
            lyricRollPreProgress = computed
        }
        val eased = easeInCubic(lyricRollPreProgress)
        // The lean is scaled with the span it runs over, so the
        // pace at the boundary is the same however short the
        // anticipation was, and matches the settle that follows.
        val lean = lyricRollShiftPx() * LYRIC_ROLL_PRE_FRACTION *
            (lyricRollPreMs.toFloat() / LYRIC_ROLL_PRE_MS.toFloat())
        container.translationY = lyricRollStartY +
            (-lean - lyricRollStartY) * eased
        val alpha = lyricRollStartAlpha +
            (LYRIC_ROLL_MIN_ALPHA - lyricRollStartAlpha) * eased
        lyricView?.alpha = alpha
        subLyricView?.alpha = alpha
    }

    private fun applyLyricRollPost(nowUptimeMs: Long) {
        val container = lyricContainer ?: return
        val elapsedMs = nowUptimeMs - lyricRollBoundaryUptimeMs
        if (elapsedMs >= LYRIC_ROLL_POST_MS) {
            lyricRollPhase = LYRIC_ROLL_NONE
            lyricRollKey = null
            restLyricWindow()
            return
        }
        val progress = (elapsedMs.coerceAtLeast(0L).toFloat() /
            LYRIC_ROLL_POST_MS.toFloat()).coerceIn(0f, 1f)
        val eased = easeOutCubic(progress)
        container.translationY = lyricRollShiftPx() *
            LYRIC_ROLL_POST_FRACTION * (1f - eased)
        val alpha = lyricRollPostStartAlpha +
            (1f - lyricRollPostStartAlpha) * eased
        lyricView?.alpha = alpha
        subLyricView?.alpha = alpha
    }

    /** Eases an anticipation that will not land back to rest. */
    private fun startLyricRollReturn() {
        if (lyricRollPhase == LYRIC_ROLL_NONE ||
            lyricRollPhase == LYRIC_ROLL_RETURN
        ) {
            return
        }
        lyricRollPhase = LYRIC_ROLL_RETURN
        lyricRollReturnStartUptimeMs = SystemClock.uptimeMillis()
        lyricRollReturnFromY = lyricContainer?.translationY ?: 0f
        lyricRollReturnFromAlpha = (lyricView?.alpha ?: 1f)
            .coerceIn(LYRIC_ROLL_MIN_ALPHA, 1f)
        postLyricRollFrame()
    }

    private fun applyLyricRollReturn(nowUptimeMs: Long) {
        val container = lyricContainer ?: return
        val elapsedMs = nowUptimeMs - lyricRollReturnStartUptimeMs
        if (elapsedMs >= LYRIC_ROLL_RETURN_MS) {
            lyricRollPhase = LYRIC_ROLL_NONE
            lyricRollKey = null
            restLyricWindow()
            return
        }
        val progress = (elapsedMs.coerceAtLeast(0L).toFloat() /
            LYRIC_ROLL_RETURN_MS.toFloat()).coerceIn(0f, 1f)
        val eased = easeInOutCubic(progress)
        container.translationY = lyricRollReturnFromY * (1f - eased)
        val alpha = lyricRollReturnFromAlpha +
            (1f - lyricRollReturnFromAlpha) * eased
        lyricView?.alpha = alpha
        subLyricView?.alpha = alpha
    }

    private fun postLyricRollFrame() {
        if (lyricRollPhase == LYRIC_ROLL_NONE || lyricRollFramePosted) {
            return
        }
        lyricRollFramePosted = true
        Choreographer.getInstance().postFrameCallback(lyricRollFrame)
    }

    private fun restLyricWindow() {
        lyricContainer?.translationY = 0f
        lyricView?.alpha = 1f
        subLyricView?.alpha = 1f
    }

    /** The whole travel of one line change, as it always was. */
    private fun lyricRollShiftPx(): Float =
        dp(lyricRowHeightDp() * 0.7f).toFloat()

    private fun easeInCubic(t: Float): Float = t * t * t

    private fun easeOutCubic(t: Float): Float {
        val rest = 1f - t
        return 1f - rest * rest * rest
    }

    private fun easeInOutCubic(t: Float): Float =
        if (t < 0.5f) {
            4f * t * t * t
        } else {
            val rest = -2f * t + 2f
            1f - rest * rest * rest / 2f
        }

    /**
     * Stops a line roll and its timers and leaves the window at
     * rest. Layout never moves in any of this, only translation
     * and alpha, and the resting rows, the font sizes and the
     * manual scroll are exactly as they were once it lands.
     */
    private fun cancelLyricLineTransition() {
        cancelLyricBoundary()
        lyricRollPhase = LYRIC_ROLL_NONE
        lyricRollKey = null
        lyricRollAskKey = null
        lyricRollNextIndex = -1
        lyricRollPreProgress = 0f
        if (lyricRollFramePosted) {
            Choreographer.getInstance().removeFrameCallback(lyricRollFrame)
            lyricRollFramePosted = false
        }
        restLyricWindow()
    }

    /**
     * Hands the sweep to the frame clock, or takes it back. Called
     * from every lyric-window paint with the line that should be
     * sweeping, or null when the sweep belongs to the poll: paused,
     * scrubbing, browsed away from the sung line, settings open,
     * or a line with no word timing to sweep. A displayed position
     * far from the fresh sample is a seek, a skip, a resume or a
     * return from browsing, and snaps to the sample; a natural
     * line step keeps the displayed position, so the light crosses
     * the boundary on the same trajectory the roll settles on.
     */
    private fun syncKaraokeSweep(
        line: LyricLine?,
        subLine: LyricLine?,
        palette: FloatingPalette,
        sungAtMs: Long,
    ) {
        if (line == null) {
            stopKaraokeSweep()
            return
        }
        karaokeLine = line
        karaokeSubLine = subLine
        karaokePalette = palette
        if (karaokeDisplayedSungAtMs.isNaN() ||
            abs(karaokeDisplayedSungAtMs - sungAtMs) >
            KARAOKE_SNAP_MS
        ) {
            karaokeDisplayedSungAtMs = sungAtMs.toDouble()
            karaokeLastFrameNanos = 0L
        }
        if (!karaokeFramePosted) {
            karaokeFramePosted = true
            Choreographer.getInstance().postFrameCallback(karaokeFrame)
        }
    }

    /** Stops the sweep's frame clock; the next sync restarts it. */
    private fun stopKaraokeSweep() {
        if (karaokeFramePosted) {
            Choreographer.getInstance().removeFrameCallback(karaokeFrame)
            karaokeFramePosted = false
        }
        karaokeLastFrameNanos = 0L
    }

    /**
     * One frame of the sweep. The target is the anchored playhead
     * extrapolated to now, the same anchor the line boundary is
     * armed from, re-anchored by every poll; the displayed
     * position advances by the frame's real delta at the playback
     * speed and eases the remaining error out over
     * [KARAOKE_CORRECTION_MS], so it tracks the word timestamps
     * with no steady lag (the feed-forward advance carries the
     * pace, the correction only absorbs sample error) and no
     * step when a sample lands off the trajectory. It is clamped
     * monotonic and never past the target, so the light cannot
     * un-sing a character or run past a word's end ahead of the
     * song: [LyricLine.revealedChars] already caps the lit
     * fraction inside the word being sung at the position it is
     * handed, and the position handed to it never exceeds the
     * anchored playhead. The roll is untouched by all of this:
     * it owns translation and alpha, the sweep owns spans.
     */
    private fun onKaraokeFrame(frameTimeNanos: Long) {
        karaokeFramePosted = false
        val line = karaokeLine ?: return
        val palette = karaokePalette ?: return
        if (destroyed || !popupOpen || popupClosing || !playing ||
            scrubbing || settingsOpen
        ) {
            // The poll's next sync restarts the clock when the
            // sweep is wanted again, snapping if the song moved on.
            karaokeLastFrameNanos = 0L
            return
        }
        val speed = playbackSpeed().toDouble()
        val target = karaokeTargetSungAtMs(speed)
        val rawDeltaMs = if (karaokeLastFrameNanos == 0L) {
            0.0
        } else {
            (frameTimeNanos - karaokeLastFrameNanos) / 1_000_000.0
        }
        karaokeLastFrameNanos = frameTimeNanos
        val displayed = karaokeDisplayedSungAtMs
        karaokeDisplayedSungAtMs = when {
            displayed.isNaN() || rawDeltaMs > KARAOKE_SNAP_MS ||
                target - displayed < -KARAOKE_SNAP_MS ||
                target - displayed > KARAOKE_SNAP_FORWARD_MS ->
                target
            else -> {
                val deltaMs = rawDeltaMs.coerceIn(0.0, 50.0)
                val advanced = displayed + deltaMs * speed
                val correction = 1.0 - exp(-deltaMs / KARAOKE_CORRECTION_MS)
                val corrected = advanced + (target - advanced) * correction
                when {
                    corrected <= displayed -> displayed
                    target > displayed -> minOf(corrected, target)
                    else -> displayed
                }
            }
        }
        paintKaraokeFrame(line, palette)
        if (!destroyed && karaokeLine === line) {
            karaokeFramePosted = true
            Choreographer.getInstance().postFrameCallback(karaokeFrame)
        }
    }

    /**
     * The anchored playhead extrapolated to now in sung time, at
     * sub-millisecond precision so the frame delta is not
     * quantised back to whole milliseconds. An anchor gone stale
     * or belonging to another track falls back to a live sample,
     * which the correction in [onKaraokeFrame] still smooths.
     */
    private fun karaokeTargetSungAtMs(speed: Double): Double {
        val now = SystemClock.uptimeMillis()
        val ageMs = now - lyricAnchorUptimeMs
        if (lyricAnchorPositionMs < 0L ||
            lyricAnchorMediaId != song?.videoId ||
            ageMs < 0L || ageMs > 1_500L
        ) {
            return (livePositionMs() +
                AppSettings.lyricsOffsetMs.value).toDouble()
        }
        return lyricAnchorPositionMs + AppSettings.lyricsOffsetMs.value +
            ageMs * speed
    }

    /**
     * Paints the sweep at the displayed position, only when the
     * lit fraction has moved enough to change a character's alpha
     * (the partial character spans 148 alpha steps, so half a step
     * is the smallest move worth a redraw) or the line itself
     * changed under the clock.
     */
    private fun paintKaraokeFrame(line: LyricLine, palette: FloatingPalette) {
        val atMs = karaokeDisplayedSungAtMs.roundToLong()
        val revealed = line.revealedChars(atMs)
        val subLine = karaokeSubLine
        val subRevealed = subLine?.revealedChars(atMs) ?: -1f
        if (karaokePaintedLine === line &&
            karaokePaintedSubLine === subLine &&
            abs(revealed - karaokePaintedRevealed) <
            KARAOKE_PAINT_EPSILON_CHARS &&
            abs(subRevealed - karaokePaintedSubRevealed) <
            KARAOKE_PAINT_EPSILON_CHARS
        ) {
            return
        }
        karaokePaintedLine = line
        karaokePaintedSubLine = subLine
        karaokePaintedRevealed = revealed
        karaokePaintedSubRevealed = subRevealed
        lyricView?.let { paintKaraokeSpans(it, line, revealed, palette) }
        if (subLine != null) {
            subLyricView?.let {
                paintKaraokeSpans(it, subLine, subRevealed, palette)
            }
        }
    }

    /**
     * Moves the sweep spans inside the text the row already shows.
     * Re-setting the text every frame would relayout the row and
     * invalidate its neighbours; span changes on the laid-out
     * text invalidate only this row's glyphs, so the blurred
     * context rows and the card's hardware layer are never
     * redrawn by the sweep. A row showing anything else (a fresh
     * line the poll has not painted yet, a plain browsed line)
     * takes the full text once and is span-painted from there.
     */
    private fun paintKaraokeSpans(
        view: TextView,
        line: LyricLine,
        revealed: Float,
        palette: FloatingPalette,
    ) {
        val current = view.text
        if (current !is Spannable || current.toString() != line.text) {
            view.text = karaokeText(line, revealed, palette)
            return
        }
        for (span in current.getSpans(
            0,
            current.length,
            ForegroundColorSpan::class.java,
        )) {
            current.removeSpan(span)
        }
        applyKaraokeSpans(current, line.text.length, revealed, palette)
        view.invalidate()
    }

    /**
     * A line mid-sweep: sung characters in full white, the rest held
     * back, the character being sung between the two, so the light
     * travels through the line instead of jumping word to word.
     */
    private fun karaokeText(
        line: LyricLine,
        revealed: Float,
        palette: FloatingPalette,
    ): CharSequence {
        val spannable = SpannableString(line.text)
        applyKaraokeSpans(spannable, line.text.length, revealed, palette)
        return spannable
    }

    /** The sweep's three spans, shared by the poll and frame paints. */
    private fun applyKaraokeSpans(
        spannable: Spannable,
        textLength: Int,
        revealed: Float,
        palette: FloatingPalette,
    ) {
        val sung = revealed.coerceIn(0f, textLength.toFloat())
        val whole = sung.toInt()
        spannable.setSpan(
            ForegroundColorSpan(
                ColorUtils.setAlphaComponent(palette.onBackground, 107),
            ),
            0,
            textLength,
            SpannedFlag,
        )
        if (whole > 0) {
            spannable.setSpan(
                ForegroundColorSpan(palette.onBackground),
                0,
                whole,
                SpannedFlag,
            )
        }
        val partial = sung - whole
        if (partial > 0f && whole < textLength) {
            val alpha = (107 + (255 - 107) * partial).roundToInt()
            spannable.setSpan(
                ForegroundColorSpan(
                    ColorUtils.setAlphaComponent(palette.onBackground, alpha),
                ),
                whole,
                whole + 1,
                SpannedFlag,
            )
        }
    }

    private fun String.differsFrom(original: String): Boolean =
        trim().lowercase(Locale.ROOT) != original.trim().lowercase(Locale.ROOT)

    private fun <T> boundedCache(): LinkedHashMap<String, T> =
        object : LinkedHashMap<String, T>(8, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, T>,
            ): Boolean = size > MAX_CACHED_TRACKS
        }

    companion object {
        private const val BUBBLE_SIZE_DP = 56f
        private const val DISMISS_SIZE_DP = 72f
        private const val WIDE_WIDTH_DP = 400
        private const val ARTWORK_PX = 384
        private const val MAX_CACHED_TRACKS = 8
        private const val LONG_PRESS_MS = 450L
        private const val TAP_MAX_MS = 400L
        private const val KARAOKE_POLL_MS = 50L
        // The sweep's frame clock: sample error is eased out over
        // this span, a displayed position further than the snap
        // span from the sample is a seek or a resume and lands on
        // the sample at once (forward errors get the wider span,
        // so a stall recovering does not jump the light), and a
        // frame paints only once the lit fraction has moved half
        // an alpha step of the character being sung.
        private const val KARAOKE_CORRECTION_MS = 110.0
        private const val KARAOKE_SNAP_MS = 180.0
        private const val KARAOKE_SNAP_FORWARD_MS = 450.0
        private const val KARAOKE_PAINT_EPSILON_CHARS = 0.0035f
        // The roll centred on a line timestamp: anticipation
        // before it, settle after it. The travel is split in
        // the same ratio as the spans, so the cubic ease in
        // arrives at the swap with exactly the pace the cubic
        // ease out leaves with and the velocity carries through
        // the change instead of jumping. The sung line never
        // drops below the floor alpha, where the old roll
        // started it at 0.4 on the timestamp itself.
        private const val LYRIC_ROLL_NONE = 0
        private const val LYRIC_ROLL_PRE = 1
        private const val LYRIC_ROLL_POST = 2
        private const val LYRIC_ROLL_RETURN = 3
        private const val LYRIC_ROLL_PRE_MS = 240L
        private const val LYRIC_ROLL_POST_MS = 180L
        private const val LYRIC_ROLL_RETURN_MS = 180L
        private const val LYRIC_ROLL_PRE_FRACTION = 0.5714286f
        private const val LYRIC_ROLL_POST_FRACTION = 0.4285714f
        private const val LYRIC_ROLL_MIN_ALPHA = 0.86f
        private const val LYRIC_ROLL_RETURN_LEAD_MS = 250L
        private const val LYRIC_ROLL_SWAP_WAIT_MS = 400L
        private const val LYRIC_SCROLL_IDLE_MS = 2_500L
        private const val POPUP_POLL_MS = 250L
        private const val IDLE_POLL_MS = 600L
        private const val SETTINGS_BODY_TAG = "floating-settings-body"
        private const val WRAP = WindowManager.LayoutParams.WRAP_CONTENT
        private const val SpannedFlag = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
    }
}

/**
 * The popup's corner resize grip: a small triangle of dots, quiet
 * at rest and full white under the finger, with nothing around
 * them. No disc, no ring, no circle, whatever the liquid glass
 * setting says; the dots alone are the icon, centred in the same
 * 40dp square and at the same glyph size as Translate,
 * Romanization and Settings beside it, so the four read as one
 * aligned row.
 */
private class FloatingResizeHandleView(context: Context) : View(context) {

    var dotColor: Int = Color.WHITE
    var activeDotColor: Int = Color.WHITE

    var dragging: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        paint.style = Paint.Style.FILL
        paint.color = if (dragging) activeDotColor else dotColor
        // The triangle's bounding box is centred in the view, the
        // way the neighbouring buttons centre their glyphs: two
        // steps across, about the 21dp their icons occupy inside
        // the shared 40dp square, right angle at its bottom-right.
        val step = 8f * density
        val dotRadius = 1.8f * density
        val right = width / 2f + step
        val bottom = height / 2f + step
        for (row in 0..2) {
            for (column in 0..(2 - row)) {
                canvas.drawCircle(
                    right - column * step,
                    bottom - row * step,
                    dotRadius,
                    paint,
                )
            }
        }
    }
}

/** The popup's seek bar: a hairline track, a filled run and a thumb. */
private class FloatingSeekView(context: Context) : View(context) {

    var fraction: Float = 0f
        set(value) {
            val kept = value.coerceIn(0f, 1f)
            if (field != kept) {
                field = kept
                invalidate()
            }
        }

    var trackColor: Int = Color.GRAY
    var progressColor: Int = Color.WHITE

    /** Fraction under the finger, and whether the finger has lifted. */
    var onScrub: ((Float, Boolean) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val centreY = height / 2f
        val inset = 8f * density
        val left = inset
        val right = width - inset
        if (right <= left) return
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f * density
        paint.color = trackColor
        canvas.drawLine(left, centreY, right, centreY, paint)
        val progressX = left + (right - left) * fraction
        paint.color = progressColor
        canvas.drawLine(left, centreY, progressX, centreY, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(progressX, centreY, 7f * density, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val density = resources.displayMetrics.density
        val inset = 8f * density
        val usable = (width - inset * 2f).coerceAtLeast(1f)
        val touched = ((event.x - inset) / usable).coerceIn(0f, 1f)
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                fraction = touched
                onScrub?.invoke(touched, false)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                fraction = touched
                onScrub?.invoke(touched, false)
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                fraction = touched
                onScrub?.invoke(touched, true)
                performClick()
                true
            }
            else -> super.onTouchEvent(event)
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

/** A small pill toggle in the popup's own colours. */
private class FloatingToggleView(
    context: Context,
    private val checkedTrack: Int,
    private val checkedThumb: Int,
) : View(context) {

    var isChecked: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var onToggle: ((Boolean) -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        isClickable = true
        setOnClickListener {
            isChecked = !isChecked
            onToggle?.invoke(isChecked)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val track = RectF(0f, 0f, width.toFloat(), height.toFloat())
        paint.style = Paint.Style.FILL
        paint.color = if (isChecked) checkedTrack else 0xFF3A3D45.toInt()
        canvas.drawRoundRect(track, height / 2f, height / 2f, paint)
        val thumbRadius = height / 2f - 3f * density
        val thumbX = if (isChecked) {
            width - height / 2f
        } else {
            height / 2f
        }
        // The checked track is the neutral foreground itself, so
        // its thumb takes the card colour to stay visible on it.
        paint.color = if (isChecked) checkedThumb else Color.WHITE
        canvas.drawCircle(thumbX, height / 2f, thumbRadius, paint)
    }
}
